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
 * Map from the corner of a face, given by its vertex, texture and normal indices in an OBJ file, to the index of the
 * vertex that was added to a chunk for it. It is meant to be cleared and reused between chunks.
 * <p>
 * It is implemented here because a {@link java.util.HashMap} creates a key, a boxed value and a node for each vertex,
 * {@code LongIntMap} cannot hold keys of three indices, and no irurueta dependency has such a map.
 * <p>
 * It uses open addressing with linear probing. Its capacity starts small and doubles when half of it is used, up to
 * 2^30 slots, which is enough for the 536,870,909 vertices that a chunk can hold at most. When
 * {@link #clear()} finds that less than an eighth of the capacity was used, it replaces the arrays with smaller ones.
 * <p>
 * Instances are not thread safe.
 */
public final class OBJCornerMap {

    /**
     * Value returned for a missing corner, which also marks a free slot.
     */
    private static final int MISSING = -1;

    /**
     * Capacity of a new map. Capacities are powers of two.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * The capacity is shrunk when the number of entries is lower than the capacity divided by this value.
     */
    private static final int SHRINK_DIVISOR = 8;

    /**
     * Largest capacity, which is the largest power of two that is a valid length of an array.
     */
    private static final int MAX_CAPACITY = 0x40000000;

    /**
     * Mask of the texture index in a packed pair.
     */
    private static final long TEXTURE_MASK = 0xFFFFFFFFL;

    /**
     * Odd multiplier (2^64 divided by the golden ratio) that spreads consecutive indices over the slots.
     */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    /**
     * Vertex index (high 32 bits) and texture index (low 32 bits) of each slot. They are only meaningful if the slot
     * is used. Arrays have one element for each slot, so that their length never exceeds the capacity.
     */
    private long[] pairs;

    /**
     * Normal index of each slot. It is only meaningful if the slot is used.
     */
    private int[] normals;

    /**
     * Value of each slot, or {@link #MISSING} if the slot is free.
     */
    private int[] values;

    /**
     * Number of entries.
     */
    private int size;

    /**
     * Creates an empty map.
     */
    public OBJCornerMap() {
        allocate(INITIAL_CAPACITY);
    }

    /**
     * Gets the value of a corner.
     *
     * @param vertex  vertex index.
     * @param texture texture index.
     * @param normal  normal index.
     * @return the value of the corner, or -1 if the map does not contain it.
     */
    public int get(final int vertex, final int texture, final int normal) {
        return values[slot(vertex, texture, normal)];
    }

    // CPD-OFF: same table management as LongIntMap, not shared to keep the lookups free of virtual calls
    /**
     * Sets the value of a corner, replacing its previous value if it had one.
     *
     * @param vertex  vertex index.
     * @param texture texture index.
     * @param normal  normal index.
     * @param value   value of the corner, from 0.
     * @throws IllegalArgumentException if the value is negative.
     */
    public void put(final int vertex, final int texture, final int normal, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException("value must not be negative: " + value);
        }

        final var slot = slot(vertex, texture, normal);
        final var isNew = values[slot] == MISSING;
        store(slot, vertex, texture, normal, value);
        if (isNew) {
            size++;
            if (size >= values.length / 2) {
                grow();
            }
        }
    }

    /**
     * Removes all the entries, shrinking the capacity if it is much larger than the number of entries removed.
     */
    public void clear() {
        if (values.length > INITIAL_CAPACITY && size < values.length / SHRINK_DIVISOR) {
            var capacity = INITIAL_CAPACITY;
            while (capacity / 2 <= size) {
                capacity *= 2;
            }
            allocate(capacity);
        } else {
            Arrays.fill(values, MISSING);
        }
        size = 0;
    }

    /**
     * Gets the number of entries.
     *
     * @return the number of entries.
     */
    public int size() {
        return size;
    }

    /**
     * Gets the number of slots of the map.
     *
     * @return the capacity.
     */
    int capacity() {
        return values.length;
    }
    // CPD-ON

    /**
     * Replaces the arrays with empty ones.
     *
     * @param capacity number of slots, which is a power of two.
     */
    private void allocate(final int capacity) {
        pairs = new long[capacity];
        normals = new int[capacity];
        values = new int[capacity];
        Arrays.fill(values, MISSING);
    }

    /**
     * Stores a corner into a slot.
     *
     * @param slot    slot.
     * @param vertex  vertex index.
     * @param texture texture index.
     * @param normal  normal index.
     * @param value   value of the corner.
     */
    private void store(final int slot, final int vertex, final int texture, final int normal, final int value) {
        pairs[slot] = pair(vertex, texture);
        normals[slot] = normal;
        values[slot] = value;
    }

    /**
     * Finds the slot of a corner, which always exists because at least half of the slots are free.
     *
     * @param vertex  vertex index.
     * @param texture texture index.
     * @param normal  normal index.
     * @return the slot that holds the corner, or the free slot where it must be added.
     */
    private int slot(final int vertex, final int texture, final int normal) {
        final var mask = values.length - 1;
        final var hash = ((vertex * HASH_MULTIPLIER + texture) * HASH_MULTIPLIER + normal) * HASH_MULTIPLIER;
        // the highest bits of the product are the best mixed ones
        var slot = (int) (hash >>> Long.numberOfLeadingZeros(mask));
        final var pair = pair(vertex, texture);
        while (values[slot] != MISSING && (pairs[slot] != pair || normals[slot] != normal)) {
            slot = (slot + 1) & mask;
        }
        return slot;
    }

    /**
     * Doubles the capacity, keeping the entries.
     *
     * @throws IllegalStateException if the capacity cannot grow any more.
     */
    private void grow() {
        final var oldPairs = pairs;
        final var oldNormals = normals;
        final var oldValues = values;
        if (oldValues.length >= MAX_CAPACITY) {
            throw new IllegalStateException("too many corners");
        }
        allocate(oldValues.length * 2);
        for (var i = 0; i < oldValues.length; i++) {
            if (oldValues[i] != MISSING) {
                final var vertex = (int) (oldPairs[i] >> Integer.SIZE);
                final var texture = (int) oldPairs[i];
                store(slot(vertex, texture, oldNormals[i]), vertex, texture, oldNormals[i], oldValues[i]);
            }
        }
    }

    /**
     * Packs a vertex index and a texture index.
     *
     * @param vertex  vertex index.
     * @param texture texture index.
     * @return both indices in a single value.
     */
    private static long pair(final int vertex, final int texture) {
        return ((long) vertex << Integer.SIZE) | (texture & TEXTURE_MASK);
    }
}
