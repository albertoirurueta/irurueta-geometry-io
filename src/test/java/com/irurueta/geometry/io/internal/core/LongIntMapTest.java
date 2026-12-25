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

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link LongIntMap}.
 */
class LongIntMapTest {

    /**
     * Seed of the random operations.
     */
    private static final long SEED = 85L;

    /**
     * Number of random operations.
     */
    private static final int OPERATIONS = 100_000;

    /**
     * Range of the keys of the random operations, small so that keys are repeated.
     */
    private static final int KEY_RANGE = 5_000;

    /**
     * One out of this number of random operations clears the map.
     */
    private static final int CLEAR_PERIOD = 10_000;

    /**
     * Capacity of a new map.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Number of entries that make the map grow several times.
     */
    private static final int MANY_ENTRIES = 10_000;

    /**
     * Number of entries of a small chunk.
     */
    private static final int FEW_ENTRIES = 20;

    /**
     * Smallest capacity that holds {@link #FEW_ENTRIES} at less than half load.
     */
    private static final int FEW_ENTRIES_CAPACITY = 64;

    /**
     * Number of colliding keys, lower than half of the initial capacity so that the map does not grow.
     */
    private static final int COLLIDING_KEYS = 7;

    /**
     * Multiplier used by the hash of the map.
     */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    /**
     * Inverse of {@link #HASH_MULTIPLIER} modulo 2^64, used to choose keys by their hash.
     */
    private static final long HASH_INVERSE = 0xF1DE83E19937733DL;

    /**
     * Value returned for a missing key.
     */
    private static final int MISSING = -1;

    /**
     * A value.
     */
    private static final int VALUE = 7;

    /**
     * Another value.
     */
    private static final int OTHER_VALUE = 11;

    /**
     * A new map has no entries and the initial capacity.
     */
    @Test
    void constructor_whenCalled_createsEmptyMap() {
        final var map = new LongIntMap();

        assertEquals(0, map.size());
        assertEquals(INITIAL_CAPACITY, map.capacity());
        assertEquals(MISSING, map.get(0L));
    }

    /**
     * Zero, negative and extreme keys are ordinary keys, and zero is an ordinary value.
     */
    @Test
    void put_whenKeyIsSpecial_storesIt() {
        final var keys = new long[]{0L, -1L, -1000L, Long.MIN_VALUE, Long.MAX_VALUE};
        final var map = new LongIntMap();

        for (var i = 0; i < keys.length; i++) {
            map.put(keys[i], i);
        }

        assertEquals(keys.length, map.size());
        for (var i = 0; i < keys.length; i++) {
            assertEquals(i, map.get(keys[i]));
        }
    }

    /**
     * Putting an existing key replaces its value without adding an entry.
     */
    @Test
    void put_whenKeyExists_replacesValue() {
        final var map = new LongIntMap();
        map.put(1L, VALUE);

        map.put(1L, OTHER_VALUE);

        assertEquals(OTHER_VALUE, map.get(1L));
        assertEquals(1, map.size());
    }

    /**
     * A negative value is rejected and the map does not change.
     */
    @Test
    void put_whenValueIsNegative_throwsIllegalArgumentException() {
        final var map = new LongIntMap();

        assertThrows(IllegalArgumentException.class, () -> map.put(1L, MISSING));
        assertEquals(0, map.size());
    }

    /**
     * Keys of the same slot, both at the start and at the end of the arrays, are all found.
     */
    @Test
    void put_whenKeysCollide_storesAllOfThem() {
        assertEquals(1L, HASH_MULTIPLIER * HASH_INVERSE);

        // a hash of i goes to the first slot and a hash of -1 - i goes to the last one
        for (final var sign : new long[]{0L, -1L}) {
            final var map = new LongIntMap();
            for (var i = 0; i < COLLIDING_KEYS; i++) {
                map.put((i ^ sign) * HASH_INVERSE, i);
            }

            assertEquals(INITIAL_CAPACITY, map.capacity());
            assertEquals(COLLIDING_KEYS, map.size());
            for (var i = 0; i < COLLIDING_KEYS; i++) {
                assertEquals(i, map.get((i ^ sign) * HASH_INVERSE));
            }
            assertEquals(MISSING, map.get((COLLIDING_KEYS ^ sign) * HASH_INVERSE));
        }
    }

    /**
     * The map grows keeping its entries, and at least half of it is free.
     */
    @Test
    void put_whenHalfFull_growsKeepingEntries() {
        final var map = new LongIntMap();

        for (var i = 0; i < MANY_ENTRIES; i++) {
            map.put(i, i);
            assertEquals(i + 1, map.size());
        }

        assertEquals(Integer.highestOneBit(MANY_ENTRIES) * 4, map.capacity());
        for (var i = 0; i < MANY_ENTRIES; i++) {
            assertEquals(i, map.get(i));
        }
        assertEquals(MISSING, map.get(MANY_ENTRIES));
    }

    /**
     * Clearing a map that was well used removes the entries and keeps the capacity.
     */
    @Test
    void clear_whenMapWasWellUsed_keepsCapacity() {
        final var map = new LongIntMap();
        for (var i = 0; i < MANY_ENTRIES; i++) {
            map.put(i, i);
        }
        final var capacity = map.capacity();

        map.clear();

        assertEquals(0, map.size());
        assertEquals(capacity, map.capacity());
        assertEquals(MISSING, map.get(0L));
        map.put(0L, VALUE);
        assertEquals(VALUE, map.get(0L));
        assertEquals(1, map.size());
    }

    /**
     * Clearing a large map that was little used shrinks it to fit what was used.
     */
    @Test
    void clear_whenMapIsMuchLargerThanUsed_shrinks() {
        final var map = new LongIntMap();
        for (var i = 0; i < MANY_ENTRIES; i++) {
            map.put(i, i);
        }
        map.clear();
        for (var i = 0; i < FEW_ENTRIES; i++) {
            map.put(i, i);
        }

        map.clear();

        assertEquals(FEW_ENTRIES_CAPACITY, map.capacity());
        assertEquals(0, map.size());
        assertEquals(MISSING, map.get(0L));
        map.clear();
        assertEquals(INITIAL_CAPACITY, map.capacity());
    }

    /**
     * Random puts, gets and clears give the same results as a {@link HashMap}.
     */
    @Test
    void get_whenRandomOperations_matchesHashMap() {
        final var random = new Random(SEED);
        final var expected = new HashMap<Long, Integer>();
        final var map = new LongIntMap();

        for (var i = 0; i < OPERATIONS; i++) {
            final long key = random.nextInt(KEY_RANGE) - KEY_RANGE / 2;
            if (random.nextInt(CLEAR_PERIOD) == 0) {
                expected.clear();
                map.clear();
            } else if (random.nextBoolean()) {
                final var value = random.nextInt(Integer.MAX_VALUE);
                expected.put(key, value);
                map.put(key, value);
            }

            assertEquals(expected.getOrDefault(key, MISSING), map.get(key));
            assertEquals(expected.size(), map.size());
        }
    }
}
