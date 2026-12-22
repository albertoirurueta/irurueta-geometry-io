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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link DXFVertexCache}.
 */
class DXFVertexCacheTest {

    /**
     * Number of positions stored to overflow the table.
     */
    private static final int OVERFLOW = 3 * DXFVertexCache.SIZE;

    /**
     * Owner of the positions stored by the tests.
     */
    private static final int OWNER = 1;

    /**
     * Number of other owners that look for a stored position, several for each slot.
     */
    private static final int OTHER_OWNERS = 8 * DXFVertexCache.SIZE;

    /**
     * Index stored by the tests.
     */
    private static final int INDEX = 7;

    /**
     * Negative zero.
     */
    private static final float NEGATIVE_ZERO = -0.0f;

    /**
     * Position stored by the tests.
     */
    private static final float[] POSITION = {1.0f, 2.0f, 3.0f};

    /**
     * Checks that an empty table finds nothing.
     */
    @Test
    void find_whenEmpty_returnsMinusOne() {
        assertEquals(-1, new DXFVertexCache().find(OWNER, 0.0f, 0.0f, 0.0f));
    }

    /**
     * Checks that a stored position is found, and only it.
     */
    @Test
    void find_whenStored_returnsTheIndex() {
        final var cache = new DXFVertexCache();
        cache.store(OWNER, POSITION[0], POSITION[1], POSITION[2], INDEX);

        assertEquals(INDEX, cache.find(OWNER, POSITION[0], POSITION[1], POSITION[2]));
        assertEquals(-1, cache.find(OWNER, POSITION[0], POSITION[1], POSITION[2] + 1.0f));
        assertEquals(-1, cache.find(OWNER, POSITION[0], POSITION[1] + 1.0f, POSITION[2]));
        assertEquals(-1, cache.find(OWNER, POSITION[0] + 1.0f, POSITION[1], POSITION[2]));
    }

    /**
     * Checks that positive and negative zero are different positions, as their bits are.
     */
    @Test
    void find_whenSignedZeros_distinguishesThem() {
        final var cache = new DXFVertexCache();
        cache.store(OWNER, 0.0f, 0.0f, 0.0f, INDEX);

        assertEquals(-1, cache.find(OWNER, NEGATIVE_ZERO, 0.0f, 0.0f));
    }

    /**
     * Checks that the table forgets old positions: its size is fixed.
     */
    @Test
    void store_whenMoreThanTheSize_forgetsOldPositions() {
        final var cache = new DXFVertexCache();
        for (var i = 0; i < OVERFLOW; i++) {
            cache.store(OWNER, i, -i, i * 0.5f, i);
        }

        var found = 0;
        for (var i = 0; i < OVERFLOW; i++) {
            if (cache.find(OWNER, i, -i, i * 0.5f) == i) {
                found++;
            }
        }
        assertTrue(found <= DXFVertexCache.SIZE);
        assertEquals(OVERFLOW - 1, cache.find(OWNER, OVERFLOW - 1, -(OVERFLOW - 1), (OVERFLOW - 1) * 0.5f));
    }

    /**
     * Checks that meshes do not find the positions of each other.
     */
    @Test
    void find_whenStoredByAnotherOwner_returnsMinusOne() {
        final var cache = new DXFVertexCache();
        cache.store(OWNER, POSITION[0], POSITION[1], POSITION[2], INDEX);

        // among so many owners, some share the slot of the stored position
        for (var owner = OWNER + 1; owner <= OTHER_OWNERS; owner++) {
            assertEquals(-1, cache.find(owner, POSITION[0], POSITION[1], POSITION[2]));
        }
    }
}
