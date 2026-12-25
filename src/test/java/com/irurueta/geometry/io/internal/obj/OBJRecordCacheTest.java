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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link OBJRecordCache}.
 */
class OBJRecordCacheTest {

    /**
     * Number of values of each record.
     */
    private static final int COMPONENTS = 3;

    /**
     * Number of records of a cache.
     */
    private static final int RECORDS = 4;

    /**
     * Index of a record.
     */
    private static final int INDEX = 1;

    /**
     * Value returned for a missing record.
     */
    private static final int MISSING = -1;

    /**
     * Tests that the number of entries is a bounded power of two.
     *
     * @param records  number of records of the file.
     * @param expected expected number of entries.
     */
    @ParameterizedTest
    @CsvSource({"0,1", "1,1", "3,4", "4,4", "5,8", "65536,65536", "65537,65536", "10000000000,65536"})
    void constructor_whenRecordsAreGiven_setsBoundedEntries(final long records, final int expected) {
        final var cache = new OBJRecordCache(records, COMPONENTS);

        assertEquals(expected, cache.entries());
        assertEquals(expected * COMPONENTS, cache.values().length);
    }

    /**
     * Tests that a cache needs values.
     */
    @Test
    void constructor_whenComponentsAreZero_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new OBJRecordCache(RECORDS, 0));
    }

    /**
     * Tests that an empty cache has no record.
     */
    @Test
    void find_whenCacheIsEmpty_returnsMissing() {
        assertEquals(MISSING, new OBJRecordCache(RECORDS, COMPONENTS).find(0));
    }

    /**
     * Tests that a record is found where it was put.
     */
    @Test
    void find_whenRecordWasPut_returnsItsPosition() {
        final var cache = new OBJRecordCache(RECORDS, COMPONENTS);

        final var position = cache.put(INDEX);

        assertEquals(position, cache.find(INDEX));
    }

    /**
     * Tests that a record that shares the entry of another one is not found.
     */
    @Test
    void find_whenIndexCollides_returnsMissing() {
        final var cache = new OBJRecordCache(RECORDS, COMPONENTS);
        cache.put(INDEX);

        assertEquals(MISSING, cache.find(INDEX + RECORDS));
    }

    /**
     * Tests that a record replaces the one of its entry.
     */
    @Test
    void put_whenEntryIsUsed_replacesPreviousRecord() {
        final var cache = new OBJRecordCache(RECORDS, COMPONENTS);
        final var position = cache.put(INDEX);

        assertEquals(position, cache.put(INDEX + RECORDS));

        assertEquals(MISSING, cache.find(INDEX));
        assertEquals(position, cache.find(INDEX + RECORDS));
    }
}
