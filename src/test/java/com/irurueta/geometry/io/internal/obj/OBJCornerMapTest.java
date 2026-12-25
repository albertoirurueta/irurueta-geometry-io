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

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link OBJCornerMap}.
 */
class OBJCornerMapTest {

    /**
     * Seed of the random operations.
     */
    private static final long SEED = 85L;

    /**
     * Number of random operations.
     */
    private static final int OPERATIONS = 100_000;

    /**
     * Range of the indices of the random operations, small so that corners are repeated.
     */
    private static final int INDEX_RANGE = 20;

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
     * Value returned for a missing corner.
     */
    private static final int MISSING = -1;

    /**
     * Tests that random operations give the same results as a map of the JDK.
     */
    @Test
    void get_whenRandomOperations_matchesMapOfTheJdk() {
        final var random = new Random(SEED);
        final var map = new OBJCornerMap();
        final var expected = new HashMap<List<Integer>, Integer>();

        for (var i = 0; i < OPERATIONS; i++) {
            final var vertex = random.nextInt(INDEX_RANGE) - 1;
            final var texture = random.nextInt(INDEX_RANGE) - 1;
            final var normal = random.nextInt(INDEX_RANGE) - 1;
            final var key = List.of(vertex, texture, normal);
            if (random.nextInt(CLEAR_PERIOD) == 0) {
                map.clear();
                expected.clear();
            } else if (random.nextBoolean()) {
                map.put(vertex, texture, normal, i);
                expected.put(key, i);
            }

            assertEquals(expected.getOrDefault(key, MISSING), map.get(vertex, texture, normal));
            assertEquals(expected.size(), map.size());
        }
    }

    /**
     * Tests that a negative value is rejected.
     */
    @Test
    void put_whenValueIsNegative_throwsIllegalArgumentException() {
        final var map = new OBJCornerMap();

        assertThrows(IllegalArgumentException.class, () -> map.put(0, 0, 0, MISSING));
    }

    /**
     * Tests that corners that differ in a single index are different entries, also when indices are missing (-1) or
     * are the largest ones, and that they are kept when the map grows.
     */
    @Test
    void get_whenCornersDifferInOneIndex_returnsValueOfEachCorner() {
        final var map = new OBJCornerMap();
        final int[] indices = {MISSING, 0, 1, Integer.MAX_VALUE};
        var value = 0;
        for (final var vertex : indices) {
            for (final var texture : indices) {
                for (final var normal : indices) {
                    map.put(vertex, texture, normal, value++);
                }
            }
        }

        var expected = 0;
        for (final var vertex : indices) {
            for (final var texture : indices) {
                for (final var normal : indices) {
                    assertEquals(expected++, map.get(vertex, texture, normal));
                }
            }
        }
        assertEquals(expected, map.size());
    }

    /**
     * Tests that a large map shrinks when it is cleared after being used with few entries.
     */
    @Test
    void clear_whenFewEntriesInLargeMap_shrinksCapacity() {
        final var map = new OBJCornerMap();
        for (var i = 0; i < MANY_ENTRIES; i++) {
            map.put(i, i, i, i);
        }
        map.clear();
        map.put(0, 0, 0, 0);

        map.clear();

        assertEquals(INITIAL_CAPACITY, map.capacity());
        assertEquals(0, map.size());
    }
}
