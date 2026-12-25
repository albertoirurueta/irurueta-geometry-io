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
 * It uses open addressing with linear probing. Its capacity starts small and doubles when half of it is used. When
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
     * Number of indices of a corner.
     */
    private static final int KEY_SIZE = 3;

    /**
     * Odd multiplier (2^64 divided by the golden ratio) that spreads consecutive indices over the slots.
     */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    /**
     * Vertex, texture and normal indices of each slot. They are only meaningful if the slot is used.
     */
    private int[] keys;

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
        keys = new int[capacity * KEY_SIZE];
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
        final var pos = slot * KEY_SIZE;
        keys[pos] = vertex;
        keys[pos + 1] = texture;
        keys[pos + 2] = normal;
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
        while (values[slot] != MISSING) {
            final var pos = slot * KEY_SIZE;
            if (keys[pos] == vertex && keys[pos + 1] == texture && keys[pos + 2] == normal) {
                break;
            }
            slot = (slot + 1) & mask;
        }
        return slot;
    }

    /**
     * Doubles the capacity, keeping the entries.
     */
    private void grow() {
        final var oldKeys = keys;
        final var oldValues = values;
        allocate(oldValues.length * 2);
        for (var i = 0; i < oldValues.length; i++) {
            if (oldValues[i] != MISSING) {
                final var pos = i * KEY_SIZE;
                final var vertex = oldKeys[pos];
                final var texture = oldKeys[pos + 1];
                final var normal = oldKeys[pos + 2];
                store(slot(vertex, texture, normal), vertex, texture, normal, oldValues[i]);
            }
        }
    }
}
