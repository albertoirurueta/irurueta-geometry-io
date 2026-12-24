/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.irurueta.geometry.io.internal.threemf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.ThreeMFUnit;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.TriangleBlocks;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.Component;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.Item;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.MeshData;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.BaseMaterials;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.ColorGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.CompositeMaterials;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.MultiProperties;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.Stagings;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TextureGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TriangleGroup;
import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Reads the model of a 3MF package, and the parts that it refers to with the production extension ({@code p:path}),
 * with StAX. Each part is read once, and nothing that grows with the mesh stays in the heap: positions, colors, texture
 * coordinates, multiproperties and triangles are staged in temporary files with {@link ChunkStaging} (see
 * {@link ThreeMFStagedModel} for the formats), and the triangles are distributed by material while they are read, by
 * {@link TriangleBlocks}.
 * <p>
 * Rules:
 * <ul>
 *     <li>A triangle uses its {@code pid}, or that of its object. {@code p2} and {@code p3} default to {@code p1}, and
 *     {@code p1} to the {@code pindex} of the object. A base material uses {@code p1}.</li>
 *     <li>Multiproperties give the base material, the first texture and the first colors. Other layers are ignored
 *     and reported in {@link ThreeMFStagedModel#getRepairedFeatures()}: {@link GeometryFeature#MATERIALS},
 *     {@link GeometryFeature#TEXTURES} or {@link GeometryFeature#VERTEX_COLORS}. Composite materials use the first of
 *     their base materials.</li>
 *     <li>{@code requiredextensions} can name the materials, production and triangle sets extensions. Any other is an
 *     error. Elements of other namespaces (beam lattices, slices, triangle sets...) are skipped.</li>
 *     <li>Errors are {@link GeometryDataException}s with the line of the file and the part: an index out of range, a
 *         value
 *     that is not finite, a repeated identifier, a missing resource, an unknown unit and malformed XML.</li>
 * </ul>
 * Coordinates are never scaled: the unit is given in {@link ThreeMFStagedModel#getUnit()}. Only the build of the
 * root model is read. An object without mesh or components (for example one with only a beam lattice) is an empty mesh.
 * Instances are single use.
 */
public final class ThreeMFModelReader {

    /**
     * Default limit of the memory of the blocks of triangles of a mesh, in integers (4 MiB).
     */
    static final long DEFAULT_MAX_BUFFERED_INTS = 1_048_576L;

    /**
     * Namespace of the triangle sets extension, which is accepted and ignored.
     */
    static final String NS_TRIANGLE_SETS = "http://schemas.microsoft.com/3dmanufacturing/trianglesets/2021/07";

    /**
     * Namespaces that {@code requiredextensions} can name.
     */
    private static final Set<String> SUPPORTED_EXTENSIONS = Set.of(ThreeMFFormat.NS_CORE,
            ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.NS_PRODUCTION, NS_TRIANGLE_SETS);

    /**
     * Separator of the values of a list.
     */
    private static final String SPACES = "\\s+";

    /**
     * Start of the messages of a triangle that refers to a resource.
     */
    private static final String TRIANGLE_REFERS_TO = "The triangle refers to ";

    /**
     * Index in a staged triangle of the property of its first corner.
     */
    private static final int P1 = 3;

    /**
     * Index in a staged triangle of the property of its second corner.
     */
    private static final int P2 = 4;

    /**
     * Index in a staged triangle of the property of its third corner.
     */
    private static final int P3 = 5;

    /**
     * Package.
     */
    private final ThreeMFPackage pkg;

    /**
     * Stagings of the data.
     */
    private final Stagings stagings = new Stagings(new ChunkStaging(), new ChunkStaging(), new ChunkStaging(),
            new ChunkStaging());

    /**
     * Features whose data is ignored.
     */
    private final Set<GeometryFeature> repairedFeatures = EnumSet.noneOf(GeometryFeature.class);

    /**
     * Reader of the property resources.
     */
    private final ThreeMFPropertyReader propertyReader;

    /**
     * Distribution of the triangles of the mesh being read.
     */
    private final TriangleBlocks<GroupKey> blocks;

    /**
     * Meshes by object.
     */
    private final Map<ObjectKey, MeshData> meshes = new LinkedHashMap<>();

    /**
     * Groups of triangles by mesh.
     */
    private final Map<ObjectKey, List<TriangleGroup>> triangleGroups = new HashMap<>();

    /**
     * Components of the assemblies by object.
     */
    private final Map<ObjectKey, List<Component>> assemblies = new LinkedHashMap<>();

    /**
     * Names of the assemblies.
     */
    private final Map<ObjectKey, String> assemblyNames = new HashMap<>();

    /**
     * Build items.
     */
    private final List<Item> items = new ArrayList<>();

    /**
     * Parts known, by name in lower case. The value is the key of the part, which is the name of its entry as it was
     * first found.
     */
    private final Map<String, String> knownParts = new HashMap<>();

    /**
     * Parts that have not been read, by key and with the name of their entry.
     */
    private final Map<String, String> pendingParts = new LinkedHashMap<>();

    /**
     * Unit of the coordinates.
     */
    private ThreeMFUnit unit = ThreeMFUnit.MILLIMETER;

    /**
     * Constructor.
     *
     * @param pkg             package.
     * @param maxBufferedInts limit of the memory of the blocks of triangles, in integers.
     */
    private ThreeMFModelReader(final ThreeMFPackage pkg, final long maxBufferedInts) {
        this.pkg = pkg;
        propertyReader = new ThreeMFPropertyReader(pkg, stagings.colors(), stagings.textureCoordinates(),
                repairedFeatures);
        blocks = new TriangleBlocks<>(stagings.triangles(), ThreeMFStagedModel.TRIANGLE_INTS, maxBufferedInts);
    }

    /**
     * Reads the model of a package.
     *
     * @param pkg package, which is not closed.
     * @return the staged model, whose {@link ThreeMFStagedModel#close()} deletes the temporary files.
     * @throws IOException           if the data cannot be staged.
     * @throws GeometryDataException if the package or any of its parts is invalid.
     */
    public static ThreeMFStagedModel read(final ThreeMFPackage pkg) throws IOException, GeometryDataException {
        return read(pkg, DEFAULT_MAX_BUFFERED_INTS);
    }

    /**
     * Reads the model of a package.
     *
     * @param pkg             package, which is not closed.
     * @param maxBufferedInts limit of the memory of the blocks of triangles of a mesh, in integers of 4 bytes.
     * @return the staged model, whose {@link ThreeMFStagedModel#close()} deletes the temporary files.
     * @throws IOException              if the data cannot be staged.
     * @throws GeometryDataException    if the package or any of its parts is invalid.
     * @throws IllegalArgumentException if the limit is not positive.
     */
    static ThreeMFStagedModel read(final ThreeMFPackage pkg, final long maxBufferedInts)
            throws IOException, GeometryDataException {
        return new ThreeMFModelReader(pkg, maxBufferedInts).run();
    }

    /**
     * Reads all the parts.
     *
     * @return the staged model.
     * @throws IOException           if the data cannot be staged.
     * @throws GeometryDataException if the package or any of its parts is invalid.
     */
    private ThreeMFStagedModel run() throws IOException, GeometryDataException {
        try {
            stagings.vertices().begin();
            stagings.colors().begin();
            stagings.textureCoordinates().begin();
            stagings.triangles().begin();

            final var root = pkg.getModelEntryName();
            knownParts.put(root.toLowerCase(Locale.ROOT), root);
            pendingParts.put(root, root);
            while (!pendingParts.isEmpty()) {
                final var next = pendingParts.entrySet().iterator().next();
                pendingParts.remove(next.getKey());
                readPart(next.getValue(), next.getKey(), next.getKey().equals(root));
            }

            stagings.vertices().end();
            stagings.colors().end();
            stagings.textureCoordinates().end();
            stagings.triangles().end();
            final var scene = new ThreeMFScene(meshes, assemblies, assemblyNames, items);
            return new ThreeMFStagedModel(scene, unit, propertyReader.getProperties(), triangleGroups, stagings,
                    repairedFeatures);
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            stagings.close();
            for (final var property : propertyReader.getProperties().values()) {
                if (property instanceof MultiProperties multi) {
                    multi.staging().close();
                }
            }
            throw e;
        }
    }

    /**
     * Reads a part.
     *
     * @param entryName name of the entry of the part.
     * @param partKey   key of the part.
     * @param root      whether it is the root model, which has the unit and the build.
     * @throws IOException           if the data cannot be staged.
     * @throws GeometryDataException if the part is invalid.
     */
    private void readPart(final String entryName, final String partKey, final boolean root)
            throws IOException, GeometryDataException {
        try (var xml = ThreeMFXml.open(pkg, entryName, partKey)) {
            xml.nextRoot();
            if (!xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_MODEL)) {
                throw xml.fail("The root element is not a 3MF model");
            }
            checkRequiredExtensions(xml);
            if (root) {
                readUnit(xml);
            }
            while (xml.nextChild()) {
                if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_RESOURCES)) {
                    readResources(xml);
                } else if (root && xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_BUILD)) {
                    readBuild(xml);
                } else {
                    xml.skip();
                }
            }
        }
    }

    /**
     * Checks that the required extensions are supported.
     *
     * @param xml cursor, at the model element.
     * @throws GeometryDataException if an extension is not supported.
     */
    private static void checkRequiredExtensions(final ThreeMFXml xml) throws GeometryDataException {
        final var required = xml.attribute(ThreeMFFormat.ATTR_REQUIRED_EXTENSIONS);
        if (required == null) {
            return;
        }
        for (final var prefix : required.strip().split(SPACES)) {
            if (prefix.isEmpty()) {
                continue;
            }
            final var namespace = xml.namespaceOf(prefix);
            if (namespace == null || !SUPPORTED_EXTENSIONS.contains(namespace)) {
                throw xml.fail("The required extension '" + prefix + "' (namespace "
                        + (namespace == null ? "not declared" : namespace) + ") is not supported");
            }
        }
    }

    /**
     * Reads the unit.
     *
     * @param xml cursor, at the model element.
     * @throws GeometryDataException if the unit is unknown.
     */
    private void readUnit(final ThreeMFXml xml) throws GeometryDataException {
        final var name = xml.attribute(ThreeMFFormat.ATTR_UNIT);
        if (name != null) {
            final var found = ThreeMFFormat.unitOf(name.strip());
            if (found == null) {
                throw xml.fail("Unknown unit '" + name + "'");
            }
            unit = found;
        }
    }

    /**
     * Reads the resources.
     *
     * @param xml cursor, at the {@code resources} element.
     * @throws IOException           if the data cannot be staged.
     * @throws GeometryDataException if a resource is invalid.
     */
    private void readResources(final ThreeMFXml xml) throws IOException, GeometryDataException {
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_OBJECT)) {
                readObject(xml);
            } else if (!propertyReader.parse(xml)) {
                xml.skip();
            }
        }
    }

    /**
     * Reads an object.
     *
     * @param xml cursor, at the {@code object} element.
     * @throws IOException           if the data cannot be staged.
     * @throws GeometryDataException if the object is invalid.
     */
    private void readObject(final ThreeMFXml xml) throws IOException, GeometryDataException {
        final var id = xml.requiredId(ThreeMFFormat.ATTR_ID);
        xml.registerId(id);
        final var key = new ObjectKey(xml.getPartKey(), id);
        final var name = xml.attribute(ThreeMFFormat.ATTR_NAME);
        final var pid = xml.optionalInt(ThreeMFFormat.ATTR_PID, ThreeMFModel.NO_PROPERTY);
        final var pindex = xml.optionalInt(ThreeMFFormat.ATTR_PINDEX, ThreeMFModel.NO_PROPERTY);

        MeshData mesh = null;
        List<Component> components = null;
        while (xml.nextChild()) {
            if (mesh == null && xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_MESH)) {
                mesh = readMesh(xml, key, name, pid, pindex);
            } else if (components == null && xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_COMPONENTS)) {
                components = readComponents(xml);
            } else {
                xml.skip();
            }
        }

        if (components != null && !components.isEmpty()) {
            if (mesh != null) {
                throw xml.fail("The object " + id + " has a mesh and components");
            }
            assemblies.put(key, components);
            if (name != null) {
                assemblyNames.put(key, name);
            }
        } else if (mesh != null) {
            meshes.put(key, mesh);
        } else {
            meshes.put(key, new MeshData(name, 0, stagings.vertices().position(), 0,
                    stagings.triangles().position(), pid, pindex));
        }
    }

    /**
     * Reads a mesh.
     *
     * @param xml    cursor, at the {@code mesh} element.
     * @param key    key of its object.
     * @param name   name of its object.
     * @param pid    default property resource of its object.
     * @param pindex default property index of its object.
     * @return the mesh.
     * @throws IOException           if the data cannot be staged.
     * @throws GeometryDataException if the mesh is invalid.
     */
    private MeshData readMesh(final ThreeMFXml xml, final ObjectKey key, final String name, final int pid,
                              final int pindex) throws IOException, GeometryDataException {
        final var vertexPosition = stagings.vertices().position();
        final var trianglePosition = stagings.triangles().position();
        var vertexCount = 0L;
        var triangleCount = 0L;
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_VERTICES)) {
                vertexCount += readVertices(xml);
            } else if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_TRIANGLES)) {
                triangleCount += readTriangles(xml, vertexCount, pid, pindex);
            } else {
                xml.skip();
            }
        }
        triangleGroups.put(key, toTriangleGroups(blocks.finish()));
        return new MeshData(name, vertexCount, vertexPosition, triangleCount, trianglePosition, pid, pindex);
    }

    /**
     * Reads and stages the vertices.
     *
     * @param xml cursor, at the {@code vertices} element.
     * @return number of vertices.
     * @throws IOException           if the vertices cannot be staged.
     * @throws GeometryDataException if a vertex is invalid.
     */
    private long readVertices(final ThreeMFXml xml) throws IOException, GeometryDataException {
        var count = 0L;
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_VERTEX)) {
                stagings.vertices().putFloat(xml.requiredFloat(ThreeMFFormat.ATTR_X));
                stagings.vertices().putFloat(xml.requiredFloat(ThreeMFFormat.ATTR_Y));
                stagings.vertices().putFloat(xml.requiredFloat(ThreeMFFormat.ATTR_Z));
                count++;
            }
            xml.skip();
        }
        return count;
    }

    /**
     * Reads the triangles and distributes them by material.
     *
     * @param xml         cursor, at the {@code triangles} element.
     * @param vertexCount number of vertices of the mesh.
     * @param pid         default property resource of the object.
     * @param pindex      default property index of the object.
     * @return number of triangles.
     * @throws IOException           if a block cannot be staged.
     * @throws GeometryDataException if a triangle is invalid.
     */
    private long readTriangles(final ThreeMFXml xml, final long vertexCount, final int pid, final int pindex)
            throws IOException, GeometryDataException {
        final var triangle = new int[ThreeMFStagedModel.TRIANGLE_INTS];
        var count = 0L;
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_TRIANGLE)) {
                triangle[0] = vertexIndex(xml, ThreeMFFormat.ATTR_V1, vertexCount);
                triangle[1] = vertexIndex(xml, ThreeMFFormat.ATTR_V2, vertexCount);
                triangle[2] = vertexIndex(xml, ThreeMFFormat.ATTR_V3, vertexCount);
                addTriangle(xml, triangle, pid, pindex);
                count++;
            }
            xml.skip();
        }
        return count;
    }

    /**
     * Reads the index of a vertex.
     *
     * @param xml         cursor, at a {@code triangle} element.
     * @param name        name of the attribute.
     * @param vertexCount number of vertices of the mesh.
     * @return index.
     * @throws GeometryDataException if it is missing or out of range.
     */
    private static int vertexIndex(final ThreeMFXml xml, final String name, final long vertexCount)
            throws GeometryDataException {
        final var index = xml.optionalInt(name, ThreeMFModel.NO_PROPERTY);
        if (index < 0 || index >= vertexCount) {
            throw xml.fail("Vertex index " + xml.required(name) + " of the triangle is out of range, the mesh has "
                    + vertexCount + " vertices");
        }
        return index;
    }

    /**
     * Resolves the properties of a triangle and adds it to the block of its material.
     *
     * @param xml      cursor, at the {@code triangle} element.
     * @param triangle the vertices of the triangle, in its first 3 values. The others are written.
     * @param pid      default property resource of the object.
     * @param pindex   default property index of the object.
     * @throws IOException           if a block cannot be staged.
     * @throws GeometryDataException if the properties are invalid.
     */
    private void addTriangle(final ThreeMFXml xml, final int[] triangle, final int pid, final int pindex)
            throws IOException, GeometryDataException {
        final var ownPid = xml.optionalInt(ThreeMFFormat.ATTR_PID, ThreeMFModel.NO_PROPERTY);
        // a triangle without p1 has the default property of the object, even if it has a pid
        final var hasP1 = xml.attribute(ThreeMFFormat.ATTR_P1) != null;
        final var usesObject = ownPid == ThreeMFModel.NO_PROPERTY || !hasP1 && pid != ThreeMFModel.NO_PROPERTY;
        final var usedPid = usesObject ? pid : ownPid;
        if (usedPid == ThreeMFModel.NO_PROPERTY) {
            triangle[P1] = ThreeMFModel.NO_PROPERTY;
            triangle[P2] = ThreeMFModel.NO_PROPERTY;
            triangle[P3] = ThreeMFModel.NO_PROPERTY;
            blocks.add(new GroupKey(null, ThreeMFModel.NO_PROPERTY), triangle);
            return;
        }

        final var defaultIndex = usesObject && pindex != ThreeMFModel.NO_PROPERTY ? pindex : 0;
        final var p1 = xml.optionalInt(ThreeMFFormat.ATTR_P1, defaultIndex);
        // p1 is used for the whole triangle unless the three corners have their own property
        final var hasAll = hasP1 && xml.attribute(ThreeMFFormat.ATTR_P2) != null
                && xml.attribute(ThreeMFFormat.ATTR_P3) != null;
        triangle[P1] = p1;
        triangle[P2] = hasAll ? xml.optionalInt(ThreeMFFormat.ATTR_P2, p1) : p1;
        triangle[P3] = hasAll ? xml.optionalInt(ThreeMFFormat.ATTR_P3, p1) : p1;

        final var key = new ObjectKey(xml.getPartKey(), usedPid);
        final var property = propertyReader.getProperties().get(key);
        switch (property) {
            case null -> throw xml.fail(TRIANGLE_REFERS_TO + "the missing resource " + usedPid);
            case BaseMaterials base -> {
                checkIndex(xml, p1, base.materials().size());
                triangle[P2] = p1;
                triangle[P3] = p1;
                blocks.add(new GroupKey(key, p1), triangle);
            }
            case CompositeMaterials composite -> {
                checkIndex(xml, p1, composite.count());
                triangle[P2] = p1;
                triangle[P3] = p1;
                blocks.add(new GroupKey(composite.baseMaterials(), composite.baseIndex()), triangle);
            }
            case ColorGroup group -> {
                checkIndices(xml, triangle, group.count());
                blocks.add(new GroupKey(key, ThreeMFModel.NO_PROPERTY), triangle);
            }
            case TextureGroup group -> {
                checkIndices(xml, triangle, group.count());
                blocks.add(new GroupKey(key, ThreeMFModel.NO_PROPERTY), triangle);
            }
            case MultiProperties multi -> {
                checkIndices(xml, triangle, multi.count());
                blocks.add(new GroupKey(key, propertyReader.getBaseIndex(multi, p1)), triangle);
            }
            default -> throw xml.fail(TRIANGLE_REFERS_TO + "the resource " + usedPid
                    + ", which is not a group of properties");
        }
    }

    /**
     * Checks the 3 property indices of a triangle.
     *
     * @param xml      cursor, for the errors.
     * @param triangle triangle, with the indices in its last 3 values.
     * @param count    number of properties.
     * @throws GeometryDataException if an index is out of range.
     */
    private static void checkIndices(final ThreeMFXml xml, final int[] triangle, final long count)
            throws GeometryDataException {
        checkIndex(xml, triangle[P1], count);
        checkIndex(xml, triangle[P2], count);
        checkIndex(xml, triangle[P3], count);
    }

    /**
     * Checks a property index.
     *
     * @param xml   cursor, for the errors.
     * @param index index.
     * @param count number of properties.
     * @throws GeometryDataException if the index is out of range.
     */
    private static void checkIndex(final ThreeMFXml xml, final int index, final long count)
            throws GeometryDataException {
        if (index < 0 || index >= count) {
            throw xml.fail("Property index " + index + " of the triangle is out of range, the resource has " + count
                    + " properties");
        }
    }

    /**
     * Reads the components of an assembly.
     *
     * @param xml cursor, at the {@code components} element.
     * @return components.
     * @throws GeometryDataException if a component is invalid.
     */
    private List<Component> readComponents(final ThreeMFXml xml) throws GeometryDataException {
        final var result = new ArrayList<Component>();
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_COMPONENT)) {
                result.add(new Component(readReference(xml), readTransform(xml)));
            }
            xml.skip();
        }
        return result;
    }

    /**
     * Reads the build.
     *
     * @param xml cursor, at the {@code build} element.
     * @throws GeometryDataException if an item is invalid.
     */
    private void readBuild(final ThreeMFXml xml) throws GeometryDataException {
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_ITEM)) {
                items.add(new Item(readReference(xml), readTransform(xml)));
            }
            xml.skip();
        }
    }

    /**
     * Reads the reference to an object of a component or an item, and queues its part if it has not been read.
     *
     * @param xml cursor, at a {@code component} or {@code item} element.
     * @return key of the object.
     * @throws GeometryDataException if the identifier is invalid or the part does not exist.
     */
    private ObjectKey readReference(final ThreeMFXml xml) throws GeometryDataException {
        final var id = xml.requiredId(ThreeMFFormat.ATTR_OBJECT_ID);
        final var path = xml.attribute(ThreeMFFormat.NS_PRODUCTION, ThreeMFFormat.ATTR_PATH);
        if (path == null) {
            return new ObjectKey(xml.getPartKey(), id);
        }
        final var entry = pkg.resolve(xml.getEntryName(), path);
        if (!pkg.hasPart(entry)) {
            throw xml.fail("Missing part " + entry);
        }
        final var known = knownParts.get(entry.toLowerCase(Locale.ROOT));
        if (known != null) {
            return new ObjectKey(known, id);
        }
        knownParts.put(entry.toLowerCase(Locale.ROOT), entry);
        pendingParts.put(entry, entry);
        return new ObjectKey(entry, id);
    }

    /**
     * Reads the transform of a component or an item.
     *
     * @param xml cursor, at a {@code component} or {@code item} element.
     * @return transform, the identity if there is none.
     * @throws GeometryDataException if it is invalid.
     */
    private static double[] readTransform(final ThreeMFXml xml) throws GeometryDataException {
        final var text = xml.attribute(ThreeMFFormat.ATTR_TRANSFORM);
        if (text == null) {
            return ThreeMFModel.identity();
        }
        try {
            return ThreeMFModel.parseTransform(text);
        } catch (final IllegalArgumentException e) {
            throw xml.fail("Invalid transform: " + e.getMessage(), e);
        }
    }

    /**
     * Converts the groups of blocks to groups of triangles.
     *
     * @param groups groups of blocks.
     * @return groups of triangles, in the same order.
     */
    private static List<TriangleGroup> toTriangleGroups(final List<TriangleBlocks.Group<GroupKey>> groups) {
        final var result = new ArrayList<TriangleGroup>(groups.size());
        for (final var group : groups) {
            result.add(new TriangleGroup(group.key().property(), group.key().baseIndex(), group.positions(),
                    group.counts()));
        }
        return result;
    }

    /**
     * Material of a group of triangles.
     *
     * @param property  key of the property resource, or {@code null}.
     * @param baseIndex index of the base material, or {@link ThreeMFModel#NO_PROPERTY}.
     */
    private record GroupKey(ObjectKey property, int baseIndex) {
    }
}
