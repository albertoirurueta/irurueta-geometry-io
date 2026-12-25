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
package com.irurueta.geometry.io.internal.core;

import java.util.Arrays;

/**
 * Map from {@code long} keys to non-negative {@code int} values, meant to be cleared and reused between chunks, such
 * as the map from the index of a vertex in a file to its index in a chunk.
 * <p>
 * It exists because a {@link java.util.Map} of {@link Long} and {@link Integer} boxes every key and value and creates
 * a node for each entry, which is most of the time and garbage of readers that look up every corner of every face, and
 * no dependency of the library has a map of primitives.
 * <p>
 * It uses open addressing with linear probing over two arrays. Their capacity starts small and doubles when half of
 * it is used, so {@link #put(long, int)} only allocates when the map grows. The cost of {@link #clear()} depends on the
 * capacity, not on the number of entries, so when {@link #clear()} finds that less than an eighth of the capacity was
 * used, it replaces the arrays with smaller ones: a chunk that needed a large map does not make later small chunks
 * slower nor keep its memory.
 * <p>
 * This class is not thread safe.
 */
public final class LongIntMap {

    /**
     * Value returned by {@link #get(long)} for a missing key, which also marks a free slot.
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
     * Odd multiplier (2^64 divided by the golden ratio) that spreads consecutive keys over the slots.
     */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    /**
     * Key of each slot. It is only meaningful if the slot is used.
     */
    private long[] keys;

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
    public LongIntMap() {
        allocate(INITIAL_CAPACITY);
    }

    /**
     * Gets the value of a key.
     *
     * @param key key to look up.
     * @return the value of the key, or -1 if the map does not contain it.
     */
    public int get(final long key) {
        return values[slot(key)];
    }

    /**
     * Sets the value of a key, replacing its previous value if it had one.
     *
     * @param key   key to add or update.
     * @param value value of the key, from 0.
     * @throws IllegalArgumentException if the value is negative.
     */
    public void put(final long key, final int value) {
        if (value < 0) {
            throw new IllegalArgumentException("value must not be negative: " + value);
        }

        final var slot = slot(key);
        final var isNew = values[slot] == MISSING;
        keys[slot] = key;
        values[slot] = value;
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

    /**
     * Replaces the arrays with empty ones.
     *
     * @param capacity number of slots, which is a power of two.
     */
    private void allocate(final int capacity) {
        keys = new long[capacity];
        values = new int[capacity];
        Arrays.fill(values, MISSING);
    }

    /**
     * Finds the slot of a key, which always exists because at least half of the slots are free.
     *
     * @param key key to look up.
     * @return the slot that holds the key, or the free slot where it must be added.
     */
    private int slot(final long key) {
        final var mask = values.length - 1;
        // the highest bits of the product are the best mixed ones
        var slot = (int) ((key * HASH_MULTIPLIER) >>> Long.numberOfLeadingZeros(mask));
        while (values[slot] != MISSING && keys[slot] != key) {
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
        final var oldKeys = keys;
        final var oldValues = values;
        if (oldValues.length >= MAX_CAPACITY) {
            throw new IllegalStateException("too many entries");
        }
        allocate(oldValues.length * 2);
        for (var i = 0; i < oldValues.length; i++) {
            if (oldValues[i] != MISSING) {
                final var slot = slot(oldKeys[i]);
                keys[slot] = oldKeys[i];
                values[slot] = oldValues[i];
            }
        }
    }
}
