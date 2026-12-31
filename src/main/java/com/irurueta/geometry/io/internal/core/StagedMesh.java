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
import java.util.Set;

/**
 * Mesh whose data has been staged in temporary files by a {@link MeshStager}, so that it never has to be held in
 * the heap. Each array (positions, normals, texture coordinates, colors and named attributes) has its own
 * {@link ChunkStaging}, and the primitives (triangles, lines and points) are in one more, in groups of the same type
 * and key (for example a material), each one a list of blocks.
 * <p>
 * A primitive is written as its corners, each one {@link #getCornerInts()} integers. The first integer of a corner is
 * the index of its position, and the others are the indices that arrays with that slot (see
 * {@link StagedArray#slot()}) use. An array with the slot {@link #BY_VERTEX} is indexed by the index of the position.
 * An array with the slot {@link #CONSTANT} has no index in the corners: every corner uses its element 0.
 * All the indices have been checked to be in the range of their array. The stagings have been finished: use
 * {@link ChunkStaging#openFileAccess()} to read them. Instances own the temporary files, which are deleted by
 * {@link #close()}, except those of the arrays that were borrowed from whoever wrote them (see
 * {@link MeshStager}), which must stay available while the mesh is read and which several arrays can share, each one
 * at its own offset.
 *
 * @param <K> type of the key of the groups of primitives.
 */
public final class StagedMesh<K> implements AutoCloseable {

    /**
     * Slot of the arrays that are indexed by the index of the position.
     */
    public static final int BY_VERTEX = 0;

    /**
     * Slot of the arrays whose element 0 is used by every corner.
     */
    public static final int CONSTANT = -1;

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
     * Stagings of arrays that are not owned by the mesh, and so are not deleted by it.
     */
    private final Set<ChunkStaging> borrowed;

    /**
     * Constructor of a mesh that owns the stagings of all its arrays.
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
        this(name, cornerInts, arrays, primitives, groups, Set.of());
    }

    /**
     * Constructor.
     *
     * @param name       name of the mesh, or {@code null}.
     * @param cornerInts number of integers of each corner.
     * @param arrays     arrays of the mesh.
     * @param primitives staging of the primitives.
     * @param groups     groups of primitives.
     * @param borrowed   stagings of arrays that are not deleted when the mesh is closed.
     */
    StagedMesh(final String name, final int cornerInts, final List<StagedArray> arrays,
               final ChunkStaging primitives, final List<PrimitiveGroup<K>> groups,
               final Set<ChunkStaging> borrowed) {
        this.name = name;
        this.cornerInts = cornerInts;
        this.arrays = List.copyOf(arrays);
        this.primitives = primitives;
        this.groups = List.copyOf(groups);
        this.borrowed = Set.copyOf(borrowed);
    }

    /**
     * Deletes all the temporary files that the mesh owns. It can be called any number of times.
     */
    @Override
    public void close() {
        for (final var array : arrays) {
            if (!borrowed.contains(array.staging())) {
                array.staging().close();
            }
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
     * @return number of integers, from 1 to 32.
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
     * Gets the colors stored as floats, 3 floats each.
     *
     * @return colors, or {@code null} if there are none.
     */
    public StagedArray getFloatColors() {
        return find(ArrayKind.FLOAT_COLORS);
    }

    /**
     * Gets the opacities, 1 float each.
     *
     * @return opacities, or {@code null} if there are none.
     */
    public StagedArray getOpacities() {
        return find(ArrayKind.OPACITIES);
    }

    /**
     * Gets the second texture coordinates, 2 floats each.
     *
     * @return second texture coordinates, or {@code null} if there are none.
     */
    public StagedArray getSecondTextureCoordinates() {
        return find(ArrayKind.SECOND_TEXTURE_COORDINATES);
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
    public enum ArrayKind {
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
         * Colors, 3 floats each.
         */
        FLOAT_COLORS,
        /**
         * Opacities, 1 float each.
         */
        OPACITIES,
        /**
         * Second texture coordinates, 2 floats each.
         */
        SECOND_TEXTURE_COORDINATES,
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
     * @param components number of components of each element: bytes (colors) or floats (the other arrays).
     * @param slot       which integer of a corner is the index of the array: {@link #BY_VERTEX} if it is the index of
     *                   the position, or {@link #CONSTANT} if every corner uses the element 0.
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
