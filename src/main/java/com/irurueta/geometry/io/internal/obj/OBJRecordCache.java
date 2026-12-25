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
package com.irurueta.geometry.io.internal.obj;

import java.util.Arrays;

/**
 * Direct-mapped cache of the parsed values of the latest records (vertices, texture coordinates or normals) of an
 * OBJ file, so that a record used by several faces is not parsed again. Its size is bounded: record {@code i} can
 * only be at entry {@code i % entries}, where it replaces the previous one.
 * <p>
 * It is implemented here because no irurueta dependency has a cache of primitive values.
 * <p>
 * Instances are not thread safe.
 */
public final class OBJRecordCache {

    /**
     * Maximum number of entries of a cache.
     */
    public static final int MAX_ENTRIES = 0x10000;

    /**
     * Value of an entry without a record.
     */
    private static final int EMPTY = -1;

    /**
     * Index of the record of each entry.
     */
    private final int[] indices;

    /**
     * Values of the records.
     */
    private final float[] values;

    /**
     * Number of values of each record.
     */
    private final int components;

    /**
     * Constructor.
     *
     * @param records    number of records of the file. The number of entries is the lowest power of two that is not
     *                   lower than it, up to {@link #MAX_ENTRIES}.
     * @param components number of values of each record.
     * @throws IllegalArgumentException if the number of components is lower than 1.
     */
    public OBJRecordCache(final long records, final int components) {
        if (components < 1) {
            throw new IllegalArgumentException();
        }
        final var needed = (int) Math.clamp(records, 1, MAX_ENTRIES);
        final var entries = Integer.highestOneBit(needed) == needed ? needed : Integer.highestOneBit(needed) << 1;
        indices = new int[entries];
        Arrays.fill(indices, EMPTY);
        values = new float[entries * components];
        this.components = components;
    }

    /**
     * Gets the number of entries of this cache.
     *
     * @return number of entries.
     */
    public int entries() {
        return indices.length;
    }

    /**
     * Finds a record.
     *
     * @param index zero-based index of the record, which must not be negative.
     * @return position in {@link #values()} of the first value of the record, or -1 if it is not in the cache.
     */
    public int find(final int index) {
        final var entry = index & (indices.length - 1);
        return indices[entry] == index ? entry * components : EMPTY;
    }

    /**
     * Assigns an entry to a record, replacing the one it had. Its values must be stored right after calling this
     * method.
     *
     * @param index zero-based index of the record, which must not be negative.
     * @return position in {@link #values()} where the first value of the record must be stored.
     */
    public int put(final int index) {
        final var entry = index & (indices.length - 1);
        indices[entry] = index;
        return entry * components;
    }

    /**
     * Gets the array holding the values of all the records, without copying it.
     *
     * @return values of the records.
     */
    public float[] values() {
        return values;
    }
}
