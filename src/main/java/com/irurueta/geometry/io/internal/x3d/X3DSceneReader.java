/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;

/**
 * Reads the scene of VRML 2.0 and X3D from the events of {@link X3DClassicParser} or {@link X3DXmlParser} into a
 * {@link StagedScene}: a mesh for each {@code Shape}, with the transforms of its ancestors applied to its instance.
 * <p>
 * The nodes of the mapping are {@code Group}, {@code Transform} ({@code translation}, {@code rotation},
 * {@code scale}, {@code scaleOrientation}, {@code center}), {@code Anchor}, {@code Billboard}, {@code Collision}
 * (without its {@code proxy}), {@code StaticGroup}, {@code Switch} ({@code whichChoice}), {@code LOD} (its first
 * level), {@code Shape}, {@code IndexedFaceSet}, {@code IndexedLineSet}, {@code PointSet}, {@code TriangleSet},
 * {@code IndexedTriangleSet}, {@code Coordinate}, {@code Normal}, {@code TextureCoordinate}, {@code Color},
 * {@code ColorRGBA}, {@code Appearance}, {@code Material} ({@code diffuseColor}, {@code ambientIntensity} times the
 * diffuse color, {@code specularColor}, {@code emissiveColor}, {@code shininess} times 128, {@code transparency}),
 * {@code ImageTexture} (the first {@code url} that is not a remote address, {@code repeatS}, {@code repeatT}) and
 * {@code TextureTransform} ({@code scale}, {@code translation}). Any other node is skipped, whole, with everything
 * inside. The name of the chunks of a shape is its {@code DEF} or that of its nearest named ancestor.
 * <p>
 * Every node has a record. A {@code DEF} is registered when it begins and a {@code USE} resolves to that record: a used
 * group or shape gives again the instances it produced (so the file is not read twice), and a used array, appearance
 * or geometry is shared. A {@code USE} of a name that was not defined (for instance, inside a skipped node) is ignored,
 * and one of a node that is still open is a cycle and a {@link GeometryDataException}. The arrays and indices of the
 * geometries are kept in temporary files and the meshes are built when the geometry ends, so that they can come in any
 * order; only the records of the nodes are in memory. Nesting is limited to {@link #MAX_DEPTH} levels and the instances
 * to {@link #MAX_INSTANCES}.
 * <p>
 * After {@link #endDocument()}, {@link #getScene()} gives the scene, which the caller closes. Until then, and when a
 * failure happens, {@link #close()} deletes everything. Instances are not thread safe.
 */
public final class X3DSceneReader implements X3DHandler, AutoCloseable {

    /**
     * Maximum number of levels of nested nodes that are read.
     */
    static final int MAX_DEPTH = 64;

    /**
     * Maximum number of instances of meshes that a scene can have.
     */
    static final int MAX_INSTANCES = 1_000_000;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Number of values of an axis and an angle.
     */
    private static final int AXIS_ANGLE = 4;

    /**
     * Number of floats of a matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Maximum value of a component of a color of a material.
     */
    private static final double COLOR_SCALE = 255.0;

    /**
     * Factor of the shininess of X3D (0 to 1) to the specular coefficient.
     */
    private static final double SHININESS_SCALE = 128.0;

    /**
     * Factor of the transparency (0 to 1) to a percentage.
     */
    private static final double PERCENT = 100.0;

    /**
     * Name of the field {@code diffuseColor}.
     */
    private static final String DIFFUSE_COLOR = "diffuseColor";

    /**
     * Name of the field {@code specularColor}.
     */
    private static final String SPECULAR_COLOR = "specularColor";

    /**
     * Name of the field {@code emissiveColor}.
     */
    private static final String EMISSIVE_COLOR = "emissiveColor";

    /**
     * Name of the field {@code ambientIntensity}.
     */
    private static final String AMBIENT_INTENSITY = "ambientIntensity";

    /**
     * Name of the field {@code shininess}.
     */
    private static final String SHININESS = "shininess";

    /**
     * Name of the field {@code transparency}.
     */
    private static final String TRANSPARENCY = "transparency";

    /**
     * Name of the field {@code scale}.
     */
    private static final String SCALE = "scale";

    /**
     * Name of the field {@code translation}.
     */
    private static final String TRANSLATION = "translation";

    /**
     * Name of the field {@code rotation}.
     */
    private static final String ROTATION = "rotation";

    /**
     * Name of the field {@code scaleOrientation}.
     */
    private static final String SCALE_ORIENTATION = "scaleOrientation";

    /**
     * Name of the field {@code center}.
     */
    private static final String CENTER = "center";

    /**
     * Name of the field of the points of a coordinate and a texture coordinate.
     */
    private static final String POINT = "point";

    /**
     * Prefix of the urls of files.
     */
    private static final String FILE_SCHEME = "file:";

    /**
     * Prefix of the urls of files with an authority.
     */
    private static final String FILE_AUTHORITY_SCHEME = "file://";

    /**
     * Type of node {@code IndexedLineSet}.
     */
    private static final String INDEXED_LINE_SET = "IndexedLineSet";

    /**
     * Type of node {@code PointSet}.
     */
    private static final String POINT_SET = "PointSet";

    /**
     * Type of node {@code TriangleSet}.
     */
    private static final String TRIANGLE_SET = "TriangleSet";

    /**
     * Type of node {@code IndexedTriangleSet}.
     */
    private static final String INDEXED_TRIANGLE_SET = "IndexedTriangleSet";

    /**
     * Default diffuse color of a material.
     */
    private static final double DEFAULT_DIFFUSE = 0.8;

    /**
     * Default value of the ambient intensity and the shininess of a material.
     */
    private static final double DEFAULT_INTENSITY = 0.2;

    /**
     * Stager of the meshes.
     */
    private final MeshStager<Integer> stager;

    /**
     * Scene that is read.
     */
    private final StagedScene scene = new StagedScene();

    /**
     * Nodes with a {@code DEF}, by name.
     */
    private final Map<String, Node> definitions = new HashMap<>();

    /**
     * All the meshes that were built.
     */
    private final List<StagedMesh<Integer>> meshes = new ArrayList<>();

    /**
     * Node that holds the top level nodes.
     */
    private final Node root = new Node(Kind.GROUP, null);

    /**
     * Node that is being read.
     */
    private Node top = root;

    /**
     * Number of levels of nodes that are skipped, whole.
     */
    private int skipDepth;

    /**
     * Number of nodes that are open.
     */
    private int depth;

    /**
     * Number of instances of meshes.
     */
    private int instances;

    /**
     * Identifier of the last material.
     */
    private int materialId;

    /**
     * Indicates whether the document ended and the scene was handed over.
     */
    private boolean finished;

    /**
     * Constructor.
     *
     * @param stager stager of the meshes, which the caller closes. It must not have a mesh in progress.
     */
    public X3DSceneReader(final MeshStager<Integer> stager) {
        this.stager = stager;
    }

    @Override
    public void beginNode(final String type) throws IOException, GeometryDataException {
        if (skipDepth > 0) {
            skipDepth++;
            return;
        }
        final var kind = Kind.of(type);
        if (kind == null || "proxy".equals(top.field)) {
            skipDepth = 1;
            return;
        }
        if (depth >= MAX_DEPTH) {
            throw new GeometryDataException("Nodes are nested deeper than " + MAX_DEPTH + " levels");
        }
        final var node = new Node(kind, top);
        if (kind == Kind.GEOMETRY) {
            node.data = new X3DGeometryData(geometryType(type));
            node.arrays = new ArrayList<>();
        } else if (kind.isArray()) {
            node.store = new X3DStore();
        }
        top = node;
        depth++;
    }

    @Override
    public void nodeName(final String name) {
        if (skipDepth > 0 || top == root) {
            return;
        }
        top.def = name;
        definitions.put(name, top);
    }

    @Override
    public void useNode(final String name) throws GeometryDataException {
        if (skipDepth > 0) {
            return;
        }
        final var node = definitions.get(name);
        if (node == null) {
            return;
        }
        if (node.open) {
            throw new GeometryDataException("The node " + name + " uses itself");
        }
        if (node.exported != null) {
            countInstances(node.exported.size());
        }
        attach(top, node);
    }

    @Override
    public void endNode() throws IOException, GeometryDataException {
        if (skipDepth > 0) {
            skipDepth--;
            return;
        }
        final var node = top;
        top = node.parent;
        depth--;
        node.open = false;
        finish(node);
        if (!attach(top, node) && node.store != null && node.def == null) {
            node.store.close();
        }
    }

    @Override
    public void beginField(final String name) {
        if (skipDepth == 0) {
            top.field = name;
            top.fieldIndex = 0;
        }
    }

    @Override
    public void number(final double value) throws IOException {
        if (skipDepth > 0 || top.field == null) {
            return;
        }
        final var field = top.field;
        switch (top.kind) {
            case GEOMETRY -> {
                final var store = top.data.indexFor(field);
                if (store != null) {
                    store.addInt((int) value);
                }
            }
            case COORDINATE -> addFloat(POINT, value);
            case NORMAL -> addFloat("vector", value);
            case TEXTURE_COORDINATE -> addFloat(POINT, value);
            case COLOR, COLOR_RGBA -> addFloat("color", value);
            case SWITCH -> {
                if ("whichChoice".equals(field)) {
                    top.whichChoice = (int) value;
                }
            }
            default -> {
                final var target = top.values == null ? null : top.values.get(field);
                if (target != null && top.fieldIndex < target.length) {
                    target[top.fieldIndex] = value;
                }
            }
        }
        top.fieldIndex++;
    }

    @Override
    public void string(final String value) {
        if (skipDepth == 0 && top.kind == Kind.IMAGE_TEXTURE && "url".equals(top.field) && top.url == null
                && isLocal(value)) {
            top.url = withoutScheme(value);
        }
    }

    @Override
    public void bool(final boolean value) {
        if (skipDepth > 0 || top.field == null) {
            return;
        }
        if (top.kind == Kind.GEOMETRY) {
            top.data.setFlag(top.field, value);
        } else if (top.kind == Kind.IMAGE_TEXTURE) {
            if ("repeatS".equals(top.field)) {
                top.repeatS = value;
            } else if ("repeatT".equals(top.field)) {
                top.repeatT = value;
            }
        }
    }

    @Override
    public void endField() {
        if (skipDepth == 0) {
            top.field = null;
        }
    }

    @Override
    public void endDocument() throws IOException, GeometryDataException {
        final var placedMeshes = new IdentityHashMap<StagedMesh<Integer>, Boolean>();
        for (final var placed : root.placed) {
            placedMeshes.put(placed.mesh, Boolean.TRUE);
            final var material = placed.material;
            final Function<Integer, Material> materials = material == null ? null : key -> material;
            scene.add(placed.mesh, placed.matrix, placed.name, materials);
            if (material != null && material.isDiffuseTextureMapAvailable()
                    && material.getDiffuseTextureMap().isFileNameAvailable()) {
                scene.addTextureMaterial(material);
            }
        }
        for (final var mesh : meshes) {
            if (!placedMeshes.containsKey(mesh)) {
                mesh.close();
            }
        }
        meshes.clear();
        releaseNodes();
        finished = true;
    }

    /**
     * Deletes the temporary files of the nodes. If the document did not end, also the meshes and the scene.
     */
    @Override
    public void close() {
        releaseNodes();
        if (!finished) {
            scene.close();
            for (final var mesh : meshes) {
                mesh.close();
            }
            meshes.clear();
        }
    }

    /**
     * Gets the scene.
     *
     * @return the scene, complete after {@link #endDocument()}. After that it belongs to the caller.
     */
    public StagedScene getScene() {
        return scene;
    }

    /**
     * Adds a value to the array of the node that is being read, if the field is the one that holds it.
     *
     * @param field name of the field of the values.
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    private void addFloat(final String field, final double value) throws IOException {
        if (field.equals(top.field)) {
            top.store.addFloat((float) value);
        }
    }

    /**
     * Deletes the temporary files of the defined nodes and of the nodes that are open.
     */
    private void releaseNodes() {
        for (final var node : definitions.values()) {
            node.release();
        }
        definitions.clear();
        var node = top;
        while (node != null) {
            node.release();
            node = node.parent;
        }
    }

    /**
     * Counts instances of meshes.
     *
     * @param count number of instances that are added.
     * @throws GeometryDataException if there are too many.
     */
    private void countInstances(final int count) throws GeometryDataException {
        instances += count;
        if (instances > MAX_INSTANCES) {
            throw new GeometryDataException("The scene has more than " + MAX_INSTANCES + " instances of meshes");
        }
    }

    /**
     * Completes a node that has ended.
     *
     * @param node node.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the node is not valid.
     */
    private void finish(final Node node) throws IOException, GeometryDataException {
        switch (node.kind) {
            case GROUP, TRANSFORM, SWITCH, LOD -> finishGroup(node);
            case SHAPE -> finishShape(node);
            case APPEARANCE -> node.material = buildMaterial(node);
            case GEOMETRY -> finishGeometry(node);
            default -> {
                if (node.store != null) {
                    node.store.finish();
                }
            }
        }
    }

    /**
     * Computes the instances of a group, in the space of its parent.
     *
     * @param node group.
     */
    private void finishGroup(final Node node) {
        final List<Placed> children;
        if (node.kind == Kind.SWITCH) {
            final var chosen = node.choices.get(node.whichChoice);
            children = chosen == null ? List.of() : chosen;
        } else {
            children = node.placed;
        }
        final var local = node.kind == Kind.TRANSFORM ? transformOf(node) : null;
        if (local == null) {
            node.exported = children;
            return;
        }
        final var result = new ArrayList<Placed>(children.size());
        for (final var placed : children) {
            result.add(new Placed(placed.mesh, placed.matrix == null ? local : multiply(local, placed.matrix),
                    placed.name, placed.material));
        }
        node.exported = result;
    }

    /**
     * Computes the instance of a shape.
     *
     * @param node shape.
     * @throws GeometryDataException if there are too many instances.
     */
    private void finishShape(final Node node) throws GeometryDataException {
        final var mesh = node.geometry == null ? null : node.geometry.mesh;
        if (mesh == null) {
            node.exported = List.of();
            return;
        }
        countInstances(1);
        final var material = node.appearance == null ? null : node.appearance.material;
        node.exported = List.of(new Placed(mesh, null, nameOf(node), material));
    }

    /**
     * Builds the mesh of a geometry.
     *
     * @param node geometry.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is not valid.
     */
    private void finishGeometry(final Node node) throws IOException, GeometryDataException {
        try {
            node.mesh = node.data.build(stager);
            if (node.mesh != null) {
                meshes.add(node.mesh);
            }
        } finally {
            node.data.close();
            for (final var array : node.arrays) {
                if (array.def == null) {
                    array.store.close();
                }
            }
        }
    }

    /**
     * Attaches a node that ended, or is used, to the node that contains it.
     *
     * @param parent node that contains it.
     * @param child  node.
     * @return true if the parent uses it.
     */
    private boolean attach(final Node parent, final Node child) {
        switch (parent.kind) {
            case GROUP, TRANSFORM, SWITCH, LOD -> {
                if (child.exported == null) {
                    return false;
                }
                parent.accept(parent.children++, child.exported);
                return true;
            }
            case SHAPE -> {
                if (child.kind == Kind.APPEARANCE) {
                    parent.appearance = child;
                } else if (child.kind == Kind.GEOMETRY) {
                    parent.geometry = child;
                } else {
                    return false;
                }
                return true;
            }
            case APPEARANCE -> {
                return attachToAppearance(parent, child);
            }
            case GEOMETRY -> {
                return attachToGeometry(parent, child);
            }
            default -> {
                return false;
            }
        }
    }

    /**
     * Attaches a material or a texture to an appearance.
     *
     * @param parent appearance.
     * @param child  node.
     * @return true if the appearance uses it.
     */
    private static boolean attachToAppearance(final Node parent, final Node child) {
        switch (child.kind) {
            case MATERIAL -> parent.materialNode = child;
            case IMAGE_TEXTURE -> parent.texture = child;
            case TEXTURE_TRANSFORM -> parent.textureTransform = child;
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Attaches an array to a geometry.
     *
     * @param parent geometry.
     * @param child  node.
     * @return true if the geometry uses it.
     */
    private static boolean attachToGeometry(final Node parent, final Node child) {
        switch (child.kind) {
            case COORDINATE -> parent.data.setCoordinates(child.store);
            case NORMAL -> parent.data.setNormals(child.store);
            case TEXTURE_COORDINATE -> parent.data.setTextureCoordinates(child.store);
            case COLOR -> parent.data.setColors(child.store, VECTOR);
            case COLOR_RGBA -> parent.data.setColors(child.store, AXIS_ANGLE);
            default -> {
                return false;
            }
        }
        parent.arrays.add(child);
        return true;
    }

    /**
     * Builds the material of an appearance.
     *
     * @param appearance appearance.
     * @return material, or {@code null} if the appearance has no material and no texture.
     */
    private Material buildMaterial(final Node appearance) {
        final var node = appearance.materialNode;
        final var textureNode = appearance.texture;
        final var hasTexture = textureNode != null && textureNode.url != null;
        if (node == null && !hasTexture) {
            return null;
        }
        final var material = new Material();
        material.setId(++materialId);
        if (node != null) {
            final var diffuse = node.values.get(DIFFUSE_COLOR);
            final var specular = node.values.get(SPECULAR_COLOR);
            final var emissive = node.values.get(EMISSIVE_COLOR);
            final var ambientIntensity = node.values.get(AMBIENT_INTENSITY)[0];
            material.setDiffuseColor(toShort(diffuse[0]), toShort(diffuse[1]), toShort(diffuse[2]));
            material.setAmbientColor(toShort(ambientIntensity * diffuse[0]), toShort(ambientIntensity * diffuse[1]),
                    toShort(ambientIntensity * diffuse[2]));
            material.setSpecularColor(toShort(specular[0]), toShort(specular[1]), toShort(specular[2]));
            if (emissive[0] != 0.0 || emissive[1] != 0.0 || emissive[2] != 0.0) {
                // a black emissive colour is the default of VRML and X3D: it is not stored, because it
                // would make the material a PBR one
                material.setEmissiveColor((float) emissive[0], (float) emissive[1], (float) emissive[2]);
            }
            material.setSpecularCoefficient((float) (node.values.get(SHININESS)[0] * SHININESS_SCALE));
            material.setTransparency((short) Math.round(clamp(node.values.get(TRANSPARENCY)[0]) * PERCENT));
        }
        if (hasTexture) {
            final var texture = new Texture(textureNode.url, material.getId());
            texture.setWrapModeU(textureNode.repeatS ? TextureWrapMode.REPEAT : TextureWrapMode.CLAMP_TO_EDGE);
            texture.setWrapModeV(textureNode.repeatT ? TextureWrapMode.REPEAT : TextureWrapMode.CLAMP_TO_EDGE);
            final var transform = appearance.textureTransform;
            if (transform != null) {
                final var scale = transform.values.get(SCALE);
                final var translation = transform.values.get(TRANSLATION);
                texture.setScaleU((float) scale[0]);
                texture.setScaleV((float) scale[1]);
                texture.setOffsetU((float) translation[0]);
                texture.setOffsetV((float) translation[1]);
            }
            material.setDiffuseTextureMap(texture);
        }
        return material;
    }

    /**
     * Gets the name of the chunks of a shape: its {@code DEF} or that of its nearest named ancestor.
     *
     * @param shape shape.
     * @return name, or {@code null}.
     */
    private static String nameOf(final Node shape) {
        var node = shape;
        while (node != null) {
            if (node.def != null) {
                return node.def;
            }
            node = node.parent;
        }
        return null;
    }

    /**
     * Computes the matrix of a {@code Transform}: {@code T * C * R * SR * S * SR^-1 * C^-1}.
     *
     * @param node transform.
     * @return column-major matrix, or {@code null} if it is the identity.
     */
    private static double[] transformOf(final Node node) {
        final var translation = node.values.get(TRANSLATION);
        final var rotation = node.values.get(ROTATION);
        final var scale = node.values.get(SCALE);
        final var orientation = node.values.get(SCALE_ORIENTATION);
        final var center = node.values.get(CENTER);
        final var hasCenter = !isZero(center);
        final var hasScale = scale[0] != 1.0 || scale[1] != 1.0 || scale[2] != 1.0;
        double[] result = null;
        result = times(result, translated(translation));
        if (hasCenter) {
            result = times(result, translated(center));
        }
        result = times(result, rotated(rotation, 1.0));
        if (hasScale) {
            result = times(result, rotated(orientation, 1.0));
            result = times(result, scaled(scale));
            result = times(result, rotated(orientation, -1.0));
        }
        if (hasCenter) {
            result = times(result, translated(new double[]{-center[0], -center[1], -center[2]}));
        }
        return result;
    }

    /**
     * Multiplies matrices, where {@code null} is the identity.
     *
     * @param a left matrix, or {@code null}.
     * @param b right matrix, or {@code null}.
     * @return product, or {@code null} if both are the identity.
     */
    private static double[] times(final double[] a, final double[] b) {
        if (a == null) {
            return b;
        }
        return b == null ? a : multiply(a, b);
    }

    /**
     * Multiplies two matrices.
     *
     * @param a left matrix, column-major.
     * @param b right matrix, column-major.
     * @return product.
     */
    private static double[] multiply(final double[] a, final double[] b) {
        return GLTFScene.multiply(a, b);
    }

    /**
     * Creates a translation.
     * <p>
     * It is written here instead of using {@code ProjectiveTransformation3D} (irurueta-geometry) because matrices are
     * composed as column-major {@code double[]} with {@link GLTFScene#multiply}, and setting three elements avoids
     * building a transformation and copying its matrix out.
     *
     * @param t translation.
     * @return column-major matrix, or {@code null} if it is the identity.
     */
    private static double[] translated(final double[] t) {
        if (isZero(t)) {
            return null;
        }
        final var m = identity();
        m[MATRIX_SIZE - AXIS_ANGLE] = t[0];
        m[MATRIX_SIZE - AXIS_ANGLE + 1] = t[1];
        m[MATRIX_SIZE - AXIS_ANGLE + 2] = t[2];
        return m;
    }

    /**
     * Creates a scale.
     * <p>
     * It is written here instead of using {@code ProjectiveTransformation3D} (irurueta-geometry) for the same reason
     * as {@link #translated(double[])}; a different factor per axis would also need {@code AffineParameters3D}.
     *
     * @param s scale.
     * @return column-major matrix.
     */
    private static double[] scaled(final double[] s) {
        final var m = identity();
        m[0] = s[0];
        m[AXIS_ANGLE + 1] = s[1];
        m[2 * AXIS_ANGLE + 2] = s[2];
        return m;
    }

    /**
     * Creates a rotation.
     *
     * @param axisAngle axis and angle in radians.
     * @param sign      1 for the rotation, -1 for its inverse.
     * @return column-major matrix, or {@code null} if it is the identity.
     */
    private static double[] rotated(final double[] axisAngle, final double sign) {
        final var length = Math.sqrt(axisAngle[0] * axisAngle[0] + axisAngle[1] * axisAngle[1]
                + axisAngle[2] * axisAngle[2]);
        final var angle = axisAngle[VECTOR] * sign;
        if (length == 0.0 || angle == 0.0) {
            return null;
        }
        final var axis = new double[]{axisAngle[0] / length, axisAngle[1] / length, axisAngle[2] / length};
        return new Quaternion(axis, angle).asHomogeneousMatrix().toArray(true);
    }

    /**
     * Creates an identity matrix.
     *
     * @return column-major matrix.
     */
    private static double[] identity() {
        final var m = new double[MATRIX_SIZE];
        for (var i = 0; i < AXIS_ANGLE; i++) {
            m[i * AXIS_ANGLE + i] = 1.0;
        }
        return m;
    }

    /**
     * Checks whether a vector is zero.
     *
     * @param v vector.
     * @return true if it is.
     */
    private static boolean isZero(final double[] v) {
        return v[0] == 0.0 && v[1] == 0.0 && v[2] == 0.0;
    }

    /**
     * Clamps a value to the range 0 to 1.
     *
     * @param value value.
     * @return clamped value.
     */
    private static double clamp(final double value) {
        return Math.min(1.0, Math.max(0.0, value));
    }

    /**
     * Converts a color component from 0 to 1 to a short from 0 to 255.
     *
     * @param value component.
     * @return converted value.
     */
    private static short toShort(final double value) {
        return (short) Math.round(clamp(value) * COLOR_SCALE);
    }

    /**
     * Checks whether the url of a texture is a file and not a remote address.
     *
     * @param url url.
     * @return true if it is a file.
     */
    private static boolean isLocal(final String url) {
        if (url.isEmpty()) {
            return false;
        }
        final var lower = url.toLowerCase(Locale.ROOT);
        return !lower.startsWith("http:") && !lower.startsWith("https:") && !lower.startsWith("ftp:")
                && !lower.startsWith("data:");
    }

    /**
     * Removes the scheme of a file url.
     *
     * @param url url.
     * @return path.
     */
    private static String withoutScheme(final String url) {
        if (url.regionMatches(true, 0, FILE_AUTHORITY_SCHEME, 0, FILE_AUTHORITY_SCHEME.length())) {
            return url.substring(FILE_AUTHORITY_SCHEME.length());
        }
        if (url.regionMatches(true, 0, FILE_SCHEME, 0, FILE_SCHEME.length())) {
            return url.substring(FILE_SCHEME.length());
        }
        return url;
    }

    /**
     * Gets the type of geometry of a node.
     *
     * @param type type of the node.
     * @return type of geometry.
     */
    private static X3DGeometryData.Type geometryType(final String type) {
        return switch (type) {
            case INDEXED_LINE_SET -> X3DGeometryData.Type.LINE_SET;
            case POINT_SET -> X3DGeometryData.Type.POINT_SET;
            case TRIANGLE_SET -> X3DGeometryData.Type.TRIANGLE_SET;
            case INDEXED_TRIANGLE_SET -> X3DGeometryData.Type.INDEXED_TRIANGLE_SET;
            default -> X3DGeometryData.Type.FACE_SET;
        };
    }

    /**
     * Kind of node of the mapping.
     */
    private enum Kind {
        /**
         * Group of nodes without transform.
         */
        GROUP,
        /**
         * {@code Transform}.
         */
        TRANSFORM,
        /**
         * {@code Switch}.
         */
        SWITCH,
        /**
         * {@code LOD}.
         */
        LOD,
        /**
         * {@code Shape}.
         */
        SHAPE,
        /**
         * {@code Appearance}.
         */
        APPEARANCE,
        /**
         * {@code Material}.
         */
        MATERIAL,
        /**
         * {@code ImageTexture}.
         */
        IMAGE_TEXTURE,
        /**
         * {@code TextureTransform}.
         */
        TEXTURE_TRANSFORM,
        /**
         * Any of the geometries.
         */
        GEOMETRY,
        /**
         * {@code Coordinate}.
         */
        COORDINATE,
        /**
         * {@code Normal}.
         */
        NORMAL,
        /**
         * {@code TextureCoordinate}.
         */
        TEXTURE_COORDINATE,
        /**
         * {@code Color}.
         */
        COLOR,
        /**
         * {@code ColorRGBA}.
         */
        COLOR_RGBA;

        /**
         * Gets the kind of a type of node.
         *
         * @param type type of node.
         * @return kind, or {@code null} if the node is skipped.
         */
        private static Kind of(final String type) {
            return switch (type) {
                case "Group", "Anchor", "Billboard", "Collision", "StaticGroup" -> GROUP;
                case "Transform" -> TRANSFORM;
                case "Switch" -> SWITCH;
                case "LOD" -> LOD;
                case "Shape" -> SHAPE;
                case "Appearance" -> APPEARANCE;
                case "Material" -> MATERIAL;
                case "ImageTexture" -> IMAGE_TEXTURE;
                case "TextureTransform" -> TEXTURE_TRANSFORM;
                case "IndexedFaceSet", INDEXED_LINE_SET, POINT_SET, TRIANGLE_SET, INDEXED_TRIANGLE_SET -> GEOMETRY;
                case "Coordinate" -> COORDINATE;
                case "Normal" -> NORMAL;
                case "TextureCoordinate" -> TEXTURE_COORDINATE;
                case "Color" -> COLOR;
                case "ColorRGBA" -> COLOR_RGBA;
                default -> null;
            };
        }

        /**
         * Indicates whether the nodes of this kind hold an array of values.
         *
         * @return true if they do.
         */
        private boolean isArray() {
            return this == COORDINATE || this == NORMAL || this == TEXTURE_COORDINATE || this == COLOR
                    || this == COLOR_RGBA;
        }
    }

    /**
     * Instance of a mesh, relative to the node that contains it.
     *
     * @param mesh     mesh.
     * @param matrix   column-major matrix, or {@code null} for the identity.
     * @param name     name of the chunks, or {@code null}.
     * @param material material, or {@code null}.
     */
    private record Placed(StagedMesh<Integer> mesh, double[] matrix, String name, Material material) {
    }

    /**
     * Record of a node.
     */
    private static final class Node {

        /**
         * Kind of node.
         */
        private final Kind kind;

        /**
         * Node that contains it, or {@code null} for the root.
         */
        private final Node parent;

        /**
         * Values of its numeric fields by name, with their defaults, for the kinds that have any.
         */
        private final Map<String, double[]> values;

        /**
         * Instances produced by the children of a group, in its space.
         */
        private final List<Placed> placed;

        /**
         * Instances produced by the children of a {@code Switch}, by index of the child.
         */
        private final Map<Integer, List<Placed>> choices;

        /**
         * Name of the node.
         */
        private String def;

        /**
         * Indicates whether the node has not ended.
         */
        private boolean open = true;

        /**
         * Field that is being read.
         */
        private String field;

        /**
         * Number of values of the field that have been read.
         */
        private int fieldIndex;

        /**
         * Number of children that are groups or shapes.
         */
        private int children;

        /**
         * Value of {@code whichChoice}.
         */
        private int whichChoice = -1;

        /**
         * Instances of a group or a shape, in the space of its parent, once it has ended.
         */
        private List<Placed> exported;

        /**
         * Appearance of a shape.
         */
        private Node appearance;

        /**
         * Geometry of a shape.
         */
        private Node geometry;

        /**
         * Material node of an appearance.
         */
        private Node materialNode;

        /**
         * Texture of an appearance.
         */
        private Node texture;

        /**
         * Texture transform of an appearance.
         */
        private Node textureTransform;

        /**
         * Material that an appearance builds.
         */
        private Material material;

        /**
         * First url of a texture that is a file.
         */
        private String url;

        /**
         * Value of {@code repeatS}.
         */
        private boolean repeatS = true;

        /**
         * Value of {@code repeatT}.
         */
        private boolean repeatT = true;

        /**
         * Data of a geometry.
         */
        private X3DGeometryData data;

        /**
         * Arrays that a geometry uses.
         */
        private List<Node> arrays;

        /**
         * Mesh of a geometry.
         */
        private StagedMesh<Integer> mesh;

        /**
         * Values of an array.
         */
        private X3DStore store;

        /**
         * Constructor.
         *
         * @param kind   kind of node.
         * @param parent node that contains it.
         */
        private Node(final Kind kind, final Node parent) {
            this.kind = kind;
            this.parent = parent;
            this.values = defaults(kind);
            final var group = kind == Kind.GROUP || kind == Kind.TRANSFORM || kind == Kind.LOD;
            this.placed = group ? new ArrayList<>() : null;
            this.choices = kind == Kind.SWITCH ? new HashMap<>() : null;
        }

        /**
         * Receives the instances of a child.
         *
         * @param index index of the child.
         * @param list  instances, in the space of this node.
         */
        private void accept(final int index, final List<Placed> list) {
            switch (kind) {
                case SWITCH -> choices.computeIfAbsent(index, i -> new ArrayList<>()).addAll(list);
                case LOD -> {
                    if (index == 0) {
                        placed.addAll(list);
                    }
                }
                default -> placed.addAll(list);
            }
        }

        /**
         * Deletes the temporary files of the node.
         */
        private void release() {
            if (store != null) {
                store.close();
            }
            if (data != null) {
                data.close();
            }
        }

        /**
         * Creates the numeric fields of a kind of node with their default values.
         *
         * @param kind kind of node.
         * @return fields, or {@code null} if the kind has none.
         */
        private static Map<String, double[]> defaults(final Kind kind) {
            if (kind != Kind.TRANSFORM && kind != Kind.MATERIAL && kind != Kind.TEXTURE_TRANSFORM) {
                return null;
            }
            final var map = new HashMap<String, double[]>();
            switch (kind) {
                case TRANSFORM -> {
                    map.put(TRANSLATION, new double[]{0, 0, 0});
                    map.put(ROTATION, new double[]{0, 0, 1, 0});
                    map.put(SCALE, new double[]{1, 1, 1});
                    map.put(SCALE_ORIENTATION, new double[]{0, 0, 1, 0});
                    map.put(CENTER, new double[]{0, 0, 0});
                }
                case MATERIAL -> {
                    map.put(DIFFUSE_COLOR, new double[]{DEFAULT_DIFFUSE, DEFAULT_DIFFUSE, DEFAULT_DIFFUSE});
                    map.put(SPECULAR_COLOR, new double[]{0, 0, 0});
                    map.put(EMISSIVE_COLOR, new double[]{0, 0, 0});
                    map.put(AMBIENT_INTENSITY, new double[]{DEFAULT_INTENSITY});
                    map.put(SHININESS, new double[]{DEFAULT_INTENSITY});
                    map.put(TRANSPARENCY, new double[]{0});
                }
                default -> {
                    map.put(SCALE, new double[]{1, 1});
                    map.put(TRANSLATION, new double[]{0, 0});
                }
            }
            return map;
        }
    }
}
