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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link ChunkArrays}.
 */
class ChunkArraysTest {

    /**
     * Initial capacity cap.
     */
    private static final int INITIAL_CAP = 65535;

    /**
     * A limit below the initial capacity.
     */
    private static final int SMALL_LIMIT = 10;

    /**
     * A current capacity.
     */
    private static final int CAPACITY = 100;

    /**
     * Capacity after growing by 1.5.
     */
    private static final int GROWN_CAPACITY = 150;

    /**
     * Required number of elements above the grown capacity.
     */
    private static final long LARGE_REQUIRED = 1000L;

    /**
     * Required number of elements below the grown capacity.
     */
    private static final long SMALL_REQUIRED = 101L;

    /**
     * Maximum capacity used in tests.
     */
    private static final int MAX = 120;

    /**
     * Maximum capacity much larger than the current one.
     */
    private static final int BIG_MAX = 100000;

    /**
     * Checks the value of the maximum array length.
     */
    @Test
    void maxArrayLength_whenRead_returnsExpectedValue() {
        assertEquals(Integer.MAX_VALUE - 8, ChunkArrays.MAX_ARRAY_LENGTH);
    }

    /**
     * Checks that a small limit is used as the initial capacity.
     */
    @Test
    void initialCapacity_whenLimitBelowCap_returnsLimit() {
        assertEquals(SMALL_LIMIT, ChunkArrays.initialCapacity(SMALL_LIMIT));
    }

    /**
     * Checks that a high limit is capped.
     */
    @Test
    void initialCapacity_whenLimitAboveCap_returnsCap() {
        assertEquals(INITIAL_CAP, ChunkArrays.initialCapacity(GeometryReader.UNLIMITED_VERTICES));
        assertEquals(INITIAL_CAP, ChunkArrays.initialCapacity(INITIAL_CAP));
    }

    /**
     * Checks growth by 1.5 times when it covers the required size.
     *
     * @throws GeometryDataException if an unexpected error occurs.
     */
    @Test
    void grow_whenRequiredBelowGrown_returnsOneAndAHalfTimes() throws GeometryDataException {
        assertEquals(GROWN_CAPACITY, ChunkArrays.grow(CAPACITY, SMALL_REQUIRED, BIG_MAX));
    }

    /**
     * Checks that the required size wins when above the grown capacity.
     *
     * @throws GeometryDataException if an unexpected error occurs.
     */
    @Test
    void grow_whenRequiredAboveGrown_returnsRequired() throws GeometryDataException {
        assertEquals(LARGE_REQUIRED, ChunkArrays.grow(CAPACITY, LARGE_REQUIRED, BIG_MAX));
    }

    /**
     * Checks that growth never exceeds the maximum.
     *
     * @throws GeometryDataException if an unexpected error occurs.
     */
    @Test
    void grow_whenGrownAboveMax_returnsMax() throws GeometryDataException {
        assertEquals(MAX, ChunkArrays.grow(CAPACITY, SMALL_REQUIRED, MAX));
    }

    /**
     * Checks that growth is computed without int overflow.
     *
     * @throws GeometryDataException if an unexpected error occurs.
     */
    @Test
    void grow_whenCapacityNearIntMax_doesNotOverflow() throws GeometryDataException {
        assertEquals(ChunkArrays.MAX_ARRAY_LENGTH,
                ChunkArrays.grow(Integer.MAX_VALUE - 100, Integer.MAX_VALUE - 99L, ChunkArrays.MAX_ARRAY_LENGTH));
    }

    /**
     * Checks that requiring more than the maximum fails.
     */
    @Test
    void grow_whenRequiredAboveMax_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> ChunkArrays.grow(CAPACITY, MAX + 1L, MAX));
    }
}
