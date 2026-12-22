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
package com.irurueta.geometry.io.internal.dxf;

import java.util.Arrays;

/**
 * Table of fixed size, shared by all the meshes of a file, that remembers the index of the last positions that were
 * added to each mesh (the owner), so that the equal
 * corners of consecutive faces (a {@code 3DFACE} repeats every one of its vertices) share one position. It is a
 * direct mapped table: a position that is not found or that was replaced by another one with the same slot is
 * simply added again, so memory does not depend on the size of the file.
 */
final class DXFVertexCache {

    /**
     * Number of slots. It must be a power of 2.
     */
    static final int SIZE = 1 << Short.SIZE;

    /**
     * Mask that gives the slot of a hash.
     */
    private static final int MASK = SIZE - 1;

    /**
     * Multiplier that mixes the bits of the x coordinate.
     */
    private static final int MIX_X = 0x9E3779B1;

    /**
     * Multiplier that mixes the bits of the y coordinate.
     */
    private static final int MIX_Y = 0x85EBCA6B;

    /**
     * Multiplier that mixes the bits of the z coordinate.
     */
    private static final int MIX_Z = 0xC2B2AE35;

    /**
     * Multiplier that mixes the bits of the owner.
     */
    private static final int MIX_OWNER = 0x27D4EB2F;

    /**
     * Shift of the mixing of the bits.
     */
    private static final int SHIFT = 15;

    /**
     * Owner of the position of each slot.
     */
    private final int[] owners = new int[SIZE];

    /**
     * Bits of the x coordinates.
     */
    private final int[] xs = new int[SIZE];

    /**
     * Bits of the y coordinates.
     */
    private final int[] ys = new int[SIZE];

    /**
     * Bits of the z coordinates.
     */
    private final int[] zs = new int[SIZE];

    /**
     * Index of the position of each slot, or -1 if the slot is empty.
     */
    private final int[] indices = new int[SIZE];

    /**
     * Constructor.
     */
    DXFVertexCache() {
        Arrays.fill(indices, -1);
    }

    /**
     * Finds a position.
     *
     * @param owner identifier of the mesh of the position.
     * @param x     x coordinate.
     * @param y     y coordinate.
     * @param z     z coordinate.
     * @return index that was stored for the position, or -1 if it is not in the table.
     */
    int find(final int owner, final float x, final float y, final float z) {
        final var bx = Float.floatToRawIntBits(x);
        final var by = Float.floatToRawIntBits(y);
        final var bz = Float.floatToRawIntBits(z);
        final var slot = slotOf(owner, bx, by, bz);
        if (indices[slot] >= 0 && owners[slot] == owner && xs[slot] == bx && ys[slot] == by && zs[slot] == bz) {
            return indices[slot];
        }
        return -1;
    }

    /**
     * Stores the index of a position, replacing the one that has its slot.
     *
     * @param owner identifier of the mesh of the position.
     * @param x     x coordinate.
     * @param y     y coordinate.
     * @param z     z coordinate.
     * @param index index of the position.
     */
    void store(final int owner, final float x, final float y, final float z, final int index) {
        final var bx = Float.floatToRawIntBits(x);
        final var by = Float.floatToRawIntBits(y);
        final var bz = Float.floatToRawIntBits(z);
        final var slot = slotOf(owner, bx, by, bz);
        owners[slot] = owner;
        xs[slot] = bx;
        ys[slot] = by;
        zs[slot] = bz;
        indices[slot] = index;
    }

    /**
     * Gets the slot of a position.
     *
     * @param owner identifier of the mesh of the position.
     * @param bx    bits of the x coordinate.
     * @param by    bits of the y coordinate.
     * @param bz    bits of the z coordinate.
     * @return slot.
     */
    private static int slotOf(final int owner, final int bx, final int by, final int bz) {
        var hash = bx * MIX_X + owner * MIX_OWNER;
        hash = (hash ^ (hash >>> SHIFT)) + by;
        hash *= MIX_Y;
        hash = (hash ^ (hash >>> SHIFT)) + bz;
        hash *= MIX_Z;
        hash ^= hash >>> Short.SIZE;
        return hash & MASK;
    }
}
