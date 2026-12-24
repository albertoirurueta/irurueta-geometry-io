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

import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.ThreeMFUnit;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.BaseMaterial;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.TextureResource;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.SortedMap;
import java.util.TreeMap;

/**
 * What {@link ThreeMFModelReader} found in a 3MF file: its structure ({@link #getScene()}), its property resources and,
 * for each mesh, its triangles distributed in groups by material. The data that grows with the mesh (positions, colours,
 * texture coordinates, multiproperties and triangles) is never held in the heap: it was staged in temporary files, and
 * only their positions are kept here.
 * <p>
 * Formats of the staged data, all in little-endian:
 * <ul>
 *     <li>{@link #getVertices()}: 3 floats (x, y, z) for each vertex, {@link #VERTEX_BYTES} bytes.</li>
 *     <li>{@link #getColors()}: 4 bytes (red, green, blue, alpha) for each color, {@link #COLOR_BYTES} bytes.</li>
 *     <li>{@link #getTextureCoordinates()}: 2 floats (u, v) for each coordinate, {@link #TEXTURE_COORDINATE_BYTES}
 *     bytes.</li>
 *     <li>{@link #getTriangles()}: 6 integers for each triangle, {@link #TRIANGLE_BYTES} bytes: the 3 indices of its
 *     vertices (relative to the first vertex of the mesh) and the 3 property indices of its corners, which are
 *     relative to the group of properties of the {@link TriangleGroup}, or {@link ThreeMFModel#NO_PROPERTY}. Triangles
 *     of a base material repeat its index in the 3 corners.</li>
 *     <li>{@link MultiProperties#staging()}: 3 integers for each entry, {@link #MULTI_BYTES} bytes: the index of
 *     the base material, of the texture coordinates and of the color, or {@link ThreeMFModel#NO_PROPERTY}.</li>
 * </ul>
 * The stagings have been finished: use {@link ChunkStaging#openFileAccess()} to read them. Instances own the temporary
 * files, which are deleted by {@link #close()}.
 */
public final class ThreeMFStagedModel implements AutoCloseable {

    /**
     * Number of bytes of a staged vertex.
     */
    static final int VERTEX_BYTES = 3 * Float.BYTES;

    /**
     * Number of bytes of a staged color.
     */
    static final int COLOR_BYTES = 4;

    /**
     * Number of bytes of a staged texture coordinate.
     */
    static final int TEXTURE_COORDINATE_BYTES = 2 * Float.BYTES;

    /**
     * Number of integers of a staged triangle.
     */
    static final int TRIANGLE_INTS = 6;

    /**
     * Number of bytes of a staged triangle.
     */
    static final int TRIANGLE_BYTES = TRIANGLE_INTS * Integer.BYTES;

    /**
     * Number of integers of a staged entry of multiproperties.
     */
    static final int MULTI_INTS = 3;

    /**
     * Number of bytes of a staged entry of multiproperties.
     */
    static final int MULTI_BYTES = MULTI_INTS * Integer.BYTES;

    /**
     * Structure of the file.
     */
    private final ThreeMFScene scene;

    /**
     * Unit of the coordinates.
     */
    private final ThreeMFUnit unit;

    /**
     * Property resources by key.
     */
    private final Map<ObjectKey, Property> properties;

    /**
     * Groups of triangles by mesh.
     */
    private final Map<ObjectKey, List<TriangleGroup>> triangleGroups;

    /**
     * Stagings of the data.
     */
    private final Stagings stagings;

    /**
     * Features whose data had to be ignored.
     */
    private final EnumSet<GeometryFeature> repairedFeatures = EnumSet.noneOf(GeometryFeature.class);

    /**
     * Identifier of each image used by a group of texture coordinates, by the name of its part.
     */
    private final SortedMap<String, Integer> imageIds;

    /**
     * Constructor.
     *
     * @param scene              structure of the file.
     * @param unit               unit of the coordinates.
     * @param properties         property resources by key.
     * @param triangleGroups     groups of triangles by mesh.
     * @param stagings           stagings of the data.
     * @param repairedFeatures   features whose data had to be ignored.
     * @throws NullPointerException if any argument is {@code null}.
     */
    ThreeMFStagedModel(final ThreeMFScene scene, final ThreeMFUnit unit, final Map<ObjectKey, Property> properties,
                       final Map<ObjectKey, List<TriangleGroup>> triangleGroups, final Stagings stagings,
                       final Set<GeometryFeature> repairedFeatures) {
        this.scene = Objects.requireNonNull(scene, "scene is required");
        this.unit = Objects.requireNonNull(unit, "unit is required");
        this.properties = Map.copyOf(properties);
        this.triangleGroups = Map.copyOf(triangleGroups);
        this.stagings = Objects.requireNonNull(stagings, "stagings is required");
        this.repairedFeatures.addAll(repairedFeatures);
        imageIds = Collections.unmodifiableSortedMap(imageIdsOf(this.properties));
    }

    /**
     * Deletes all the temporary files. It can be called any number of times.
     */
    @Override
    public void close() {
        stagings.close();
        for (final var property : properties.values()) {
            if (property instanceof MultiProperties multi) {
                multi.staging().close();
            }
        }
    }

    /**
     * Gets the structure of the file: its meshes, assemblies and build items.
     *
     * @return the scene.
     */
    public ThreeMFScene getScene() {
        return scene;
    }

    /**
     * Gets the unit of the coordinates, which are never scaled.
     *
     * @return the unit.
     */
    public ThreeMFUnit getUnit() {
        return unit;
    }

    /**
     * Gets the images used by the groups of texture coordinates. The identifier of an image is its position among the
     * names of the parts in order. It is both the one given to the listener that receives the image and the one of the
     * textures of the chunks, so that they can be matched.
     *
     * @return identifier of each image by the name of its part, sorted by name. It cannot be modified.
     */
    public SortedMap<String, Integer> getImageIds() {
        return imageIds;
    }

    /**
     * Gets the features whose data was found but had to be ignored (layers of multiproperties that cannot be
     * represented).
     *
     * @return features, as a copy.
     */
    public Set<GeometryFeature> getRepairedFeatures() {
        return EnumSet.copyOf(repairedFeatures);
    }

    /**
     * Gets the property resources of all the parts: base materials, colors, textures, texture coordinates,
     * multiproperties and composite materials.
     *
     * @return resources by key, not modifiable.
     */
    Map<ObjectKey, Property> getProperties() {
        return properties;
    }

    /**
     * Gets the images that the file refers to.
     *
     * @return resources of the textures, in no particular order.
     */
    Collection<TextureResource> getTextureResources() {
        final var result = new ArrayList<TextureResource>();
        for (final var property : properties.values()) {
            if (property instanceof Texture texture) {
                result.add(texture.resource());
            }
        }
        return result;
    }

    /**
     * Gets the groups of triangles of a mesh, one for each distinct material, in order of appearance.
     *
     * @param mesh key of the mesh.
     * @return groups, which are empty if the mesh has no triangles or the key is not a mesh.
     */
    List<TriangleGroup> getTriangleGroups(final ObjectKey mesh) {
        return triangleGroups.getOrDefault(mesh, List.of());
    }

    /**
     * Gets the staging of the positions.
     *
     * @return staging of the vertices.
     */
    ChunkStaging getVertices() {
        return stagings.vertices();
    }

    /**
     * Gets the staging of the colors.
     *
     * @return staging of the colors.
     */
    ChunkStaging getColors() {
        return stagings.colors();
    }

    /**
     * Gets the staging of the texture coordinates.
     *
     * @return staging of the texture coordinates.
     */
    ChunkStaging getTextureCoordinates() {
        return stagings.textureCoordinates();
    }

    /**
     * Gets the staging of the triangles.
     *
     * @return staging of the triangles.
     */
    ChunkStaging getTriangles() {
        return stagings.triangles();
    }

    /**
     * Numbers the images used by the groups of texture coordinates, sorted by the name of their part.
     *
     * @param properties property resources.
     * @return identifier of each image by the name of its part.
     */
    private static SortedMap<String, Integer> imageIdsOf(final Map<ObjectKey, Property> properties) {
        final var result = new TreeMap<String, Integer>();
        for (final var property : properties.values()) {
            if (property instanceof TextureGroup group && properties.get(group.texture()) instanceof Texture texture) {
                result.put(texture.resource().path(), 0);
            }
        }
        var id = 0;
        for (final var entry : result.entrySet()) {
            entry.setValue(id++);
        }
        return result;
    }

    /**
     * Temporary files with the data that grows with the meshes.
     *
     * @param vertices           positions.
     * @param colors             colors.
     * @param textureCoordinates texture coordinates.
     * @param triangles          triangles, in blocks.
     */
    record Stagings(ChunkStaging vertices, ChunkStaging colors, ChunkStaging textureCoordinates,
                    ChunkStaging triangles) {

        /**
         * Constructor.
         */
        Stagings {
            Objects.requireNonNull(vertices, "vertices is required");
            Objects.requireNonNull(colors, "colors is required");
            Objects.requireNonNull(textureCoordinates, "textureCoordinates is required");
            Objects.requireNonNull(triangles, "triangles is required");
        }

        /**
         * Deletes the temporary files.
         */
        void close() {
            vertices.close();
            colors.close();
            textureCoordinates.close();
            triangles.close();
        }
    }

    /**
     * Resource that triangles can use as property.
     */
    sealed interface Property permits BaseMaterials, ColorGroup, TextureGroup, Texture, MultiProperties,
            CompositeMaterials {
    }

    /**
     * Group of base materials.
     *
     * @param materials materials, by index.
     */
    record BaseMaterials(List<BaseMaterial> materials) implements Property {

        /**
         * Constructor.
         */
        BaseMaterials {
            materials = List.copyOf(materials);
        }
    }

    /**
     * Group of colors, staged in {@link #getColors()}.
     *
     * @param count    number of colors.
     * @param position position of the first color in the staging, in bytes.
     */
    record ColorGroup(long count, long position) implements Property {
    }

    /**
     * Group of texture coordinates, staged in {@link #getTextureCoordinates()}.
     *
     * @param texture  key of the {@link Texture} that the coordinates refer to.
     * @param count    number of coordinates.
     * @param position position of the first coordinate in the staging, in bytes.
     */
    record TextureGroup(ObjectKey texture, long count, long position) implements Property {

        /**
         * Constructor.
         */
        TextureGroup {
            Objects.requireNonNull(texture, "texture is required");
        }
    }

    /**
     * Image.
     *
     * @param resource description of the image, whose path is the name of its part in the package.
     */
    record Texture(TextureResource resource) implements Property {

        /**
         * Constructor.
         */
        Texture {
            Objects.requireNonNull(resource, "resource is required");
        }
    }

    /**
     * Composite materials, which are read as the first of their base materials.
     *
     * @param baseMaterials key of the {@link BaseMaterials}.
     * @param baseIndex     index of the first of the materials of the composite.
     * @param count         number of composite materials.
     */
    record CompositeMaterials(ObjectKey baseMaterials, int baseIndex, long count) implements Property {

        /**
         * Constructor.
         */
        CompositeMaterials {
            Objects.requireNonNull(baseMaterials, "baseMaterials is required");
        }
    }

    /**
     * Multiproperties: each entry gives a base material, texture coordinates and a color. Only the first layer of each
     * kind is kept.
     *
     * @param baseMaterials key of the {@link BaseMaterials} of the entries, or {@code null} if it has no such layer.
     * @param textureGroup  key of the {@link TextureGroup}, or {@code null} if it has no such layer.
     * @param colorGroup    key of the {@link ColorGroup}, or {@code null} if it has no such layer.
     * @param count         number of entries.
     * @param staging       staging of the entries, {@link #MULTI_BYTES} bytes each, starting at position 0.
     */
    record MultiProperties(ObjectKey baseMaterials, ObjectKey textureGroup, ObjectKey colorGroup, long count,
                           ChunkStaging staging) implements Property {

        /**
         * Constructor.
         */
        MultiProperties {
            Objects.requireNonNull(staging, "staging is required");
        }
    }

    /**
     * Triangles of a mesh that share the material, stored in blocks of the triangle staging.
     */
    static final class TriangleGroup {

        /**
         * Key of the property resource, or {@code null} for triangles without property.
         */
        private final ObjectKey property;

        /**
         * Index of the base material, or {@link ThreeMFModel#NO_PROPERTY}.
         */
        private final int baseIndex;

        /**
         * Position of each block in the staging, in bytes.
         */
        private final long[] positions;

        /**
         * Number of triangles of each block.
         */
        private final int[] counts;

        /**
         * Total number of triangles.
         */
        private final long triangleCount;

        /**
         * Constructor.
         *
         * @param property  key of the property resource, or {@code null} for triangles without property.
         * @param baseIndex index of the base material in the {@link BaseMaterials} that {@code property} is or refers
         *                  to, or {@link ThreeMFModel#NO_PROPERTY} if the property is not a base material.
         * @param positions position of each block in the staging, in bytes. It is not copied.
         * @param counts    number of triangles of each block. It is not copied.
         */
        TriangleGroup(final ObjectKey property, final int baseIndex, final long[] positions, final int[] counts) {
            this.property = property;
            this.baseIndex = baseIndex;
            this.positions = positions;
            this.counts = counts;
            var total = 0L;
            for (final var count : counts) {
                total += count;
            }
            triangleCount = total;
        }

        /**
         * Gets the key of the resource that gives the colors or the texture coordinates (a {@link ColorGroup},
         * {@link TextureGroup} or {@link MultiProperties}), or the base materials.
         *
         * @return key of the property, or {@code null} for triangles without property.
         */
        ObjectKey getProperty() {
            return property;
        }

        /**
         * Gets the index of the base material.
         *
         * @return index in the {@link BaseMaterials} that the property is or refers to (also for multiproperties), or
         * {@link ThreeMFModel#NO_PROPERTY}.
         */
        int getBaseIndex() {
            return baseIndex;
        }

        /**
         * Gets the number of blocks.
         *
         * @return number of blocks.
         */
        int getBlockCount() {
            return positions.length;
        }

        /**
         * Gets the position of a block.
         *
         * @param block index of the block.
         * @return position of its first triangle in the staging, in bytes.
         */
        long getBlockPosition(final int block) {
            return positions[block];
        }

        /**
         * Gets the size of a block.
         *
         * @param block index of the block.
         * @return number of triangles of the block.
         */
        int getBlockTriangles(final int block) {
            return counts[block];
        }

        /**
         * Gets the total number of triangles.
         *
         * @return number of triangles of all the blocks.
         */
        long getTriangleCount() {
            return triangleCount;
        }
    }
}
