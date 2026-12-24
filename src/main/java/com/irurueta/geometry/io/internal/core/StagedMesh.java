/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.core;

import java.util.List;

/**
 * Mesh whose data has been staged in temporary files by a {@link MeshStager}, so that it never has to be held in
 * the heap. Each array (positions, normals, texture coordinates, colors and named attributes) has its own
 * {@link ChunkStaging}, and the primitives (triangles, lines and points) are in one more, in groups of the same type
 * and key (for example a material), each one a list of blocks.
 * <p>
 * A primitive is written as its corners, each one {@link #getCornerInts()} integers. The first integer of a corner is
 * the index of its position, and the others are the indices that arrays with that slot (see
 * {@link StagedArray#slot()}) use. An array with the slot {@link #BY_VERTEX} is indexed by the index of the position.
 * All the indices have been checked to be in the range of their array. The stagings have been finished: use
 * {@link ChunkStaging#openFileAccess()} to read them. Instances own the temporary files, which are deleted by
 * {@link #close()}.
 *
 * @param <K> type of the key of the groups of primitives.
 */
public final class StagedMesh<K> implements AutoCloseable {

    /**
     * Slot of the arrays that are indexed by the index of the position.
     */
    public static final int BY_VERTEX = 0;

    /**
     * Name of the mesh, or {@code null}.
     */
    private final String name;

    /**
     * Number of integers of each corner.
     */
    private final int cornerInts;

    /**
     * Arrays of the mesh.
     */
    private final List<StagedArray> arrays;

    /**
     * Staging of the primitives.
     */
    private final ChunkStaging primitives;

    /**
     * Groups of primitives, in order of appearance by type.
     */
    private final List<PrimitiveGroup<K>> groups;

    /**
     * Constructor.
     *
     * @param name       name of the mesh, or {@code null}.
     * @param cornerInts number of integers of each corner.
     * @param arrays     arrays of the mesh: the positions, and optionally one of normals, texture coordinates and
     *                   colors, and any number of attributes.
     * @param primitives staging of the primitives.
     * @param groups     groups of primitives.
     */
    StagedMesh(final String name, final int cornerInts, final List<StagedArray> arrays,
               final ChunkStaging primitives, final List<PrimitiveGroup<K>> groups) {
        this.name = name;
        this.cornerInts = cornerInts;
        this.arrays = List.copyOf(arrays);
        this.primitives = primitives;
        this.groups = List.copyOf(groups);
    }

    /**
     * Deletes all the temporary files. It can be called any number of times.
     */
    @Override
    public void close() {
        for (final var array : arrays) {
            array.staging().close();
        }
        primitives.close();
    }

    /**
     * Gets the name of the mesh.
     *
     * @return name, or {@code null}.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the number of integers of each corner of a primitive.
     *
     * @return number of integers, from 1 to 4.
     */
    public int getCornerInts() {
        return cornerInts;
    }

    /**
     * Gets the positions, 3 floats each.
     *
     * @return positions.
     */
    public StagedArray getPositions() {
        return find(ArrayKind.POSITIONS);
    }

    /**
     * Gets the normals, 3 floats each.
     *
     * @return normals, or {@code null} if there are none.
     */
    public StagedArray getNormals() {
        return find(ArrayKind.NORMALS);
    }

    /**
     * Gets the texture coordinates, 2 floats each.
     *
     * @return texture coordinates, or {@code null} if there are none.
     */
    public StagedArray getTextureCoordinates() {
        return find(ArrayKind.TEXTURE_COORDINATES);
    }

    /**
     * Gets the colors, 3 or 4 bytes each.
     *
     * @return colors, or {@code null} if there are none.
     */
    public StagedArray getColors() {
        return find(ArrayKind.COLORS);
    }

    /**
     * Gets the named attributes, floats.
     *
     * @return attributes, not modifiable.
     */
    public List<StagedArray> getAttributes() {
        return arrays.stream().filter(array -> array.kind() == ArrayKind.ATTRIBUTE).toList();
    }

    /**
     * Gets the staging of the primitives, whose blocks are described by the groups.
     *
     * @return staging.
     */
    public ChunkStaging getPrimitives() {
        return primitives;
    }

    /**
     * Gets the groups of primitives.
     *
     * @return groups, not modifiable; empty if the mesh has no primitives.
     */
    public List<PrimitiveGroup<K>> getGroups() {
        return groups;
    }

    /**
     * Finds the first array of a kind.
     *
     * @param kind kind.
     * @return array, or {@code null}.
     */
    private StagedArray find(final ArrayKind kind) {
        for (final var array : arrays) {
            if (array.kind() == kind) {
                return array;
            }
        }
        return null;
    }

    /**
     * Kind of array.
     */
    enum ArrayKind {
        /**
         * Positions, 3 floats each.
         */
        POSITIONS,
        /**
         * Normals, 3 floats each.
         */
        NORMALS,
        /**
         * Texture coordinates, 2 floats each.
         */
        TEXTURE_COORDINATES,
        /**
         * Colors, 3 or 4 bytes each.
         */
        COLORS,
        /**
         * Named attribute, floats.
         */
        ATTRIBUTE
    }

    /**
     * Type of primitive.
     */
    public enum PrimitiveType {

        /**
         * One corner.
         */
        POINT(1),

        /**
         * Two corners.
         */
        LINE(2),

        /**
         * Three corners.
         */
        TRIANGLE(3);

        /**
         * Number of corners.
         */
        private final int corners;

        /**
         * Constructor.
         *
         * @param corners number of corners.
         */
        PrimitiveType(final int corners) {
            this.corners = corners;
        }

        /**
         * Gets the number of corners of a primitive of this type.
         *
         * @return number of corners.
         */
        public int getCorners() {
            return corners;
        }
    }

    /**
     * Array of values that is staged.
     *
     * @param kind       kind of array.
     * @param name       name of an attribute, or {@code null} for the other arrays.
     * @param staging    staging where the values are.
     * @param offset     position of the first value in the staging, in bytes.
     * @param count      number of elements.
     * @param components number of components of each element: floats (positions, normals, texture coordinates and
     *                   attributes) or bytes (colors).
     * @param slot       which integer of a corner is the index of the array: {@link #BY_VERTEX} if it is the index of
     *                   the position.
     */
    public record StagedArray(ArrayKind kind, String name, ChunkStaging staging, long offset,
                              long count, int components, int slot) {
    }

    /**
     * Primitives of the same type and key.
     *
     * @param type      type of the primitives.
     * @param key       key of the group, such as the material.
     * @param positions position of each block in the staging of the primitives, in bytes.
     * @param counts    number of primitives of each block.
     * @param <K>       type of the key.
     */
    public record PrimitiveGroup<K>(PrimitiveType type, K key, long[] positions, int[] counts) {
    }
}
