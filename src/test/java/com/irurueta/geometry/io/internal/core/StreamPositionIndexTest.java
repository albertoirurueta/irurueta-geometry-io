/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link StreamPositionIndex}.
 */
class StreamPositionIndexTest {

    /**
     * Maximum number of positions to be kept.
     */
    private static final int MAX_POSITIONS = 10;

    /**
     * Number of items, much larger than the positions to be kept.
     */
    private static final int ITEMS = 1000;

    /**
     * Spacing needed to keep {@link #ITEMS} in {@link #MAX_POSITIONS}.
     */
    private static final int SPACING = 128;

    /**
     * Bytes of each item.
     */
    private static final long ITEM_SIZE = 7L;

    /**
     * An item far from the last ones.
     */
    private static final int EARLY_ITEM = SPACING + 5;

    /**
     * Checks that nothing is found when no positions have been added.
     */
    @Test
    void find_whenEmpty_returnsFalse() {
        assertFalse(new StreamPositionIndex(MAX_POSITIONS).find(0));
    }

    /**
     * Checks that the exact positions are found when all of them can be kept.
     */
    @Test
    void find_whenAllPositionsFit_returnsExactItem() {
        final var index = createIndex(MAX_POSITIONS, MAX_POSITIONS);

        for (var i = 0; i < MAX_POSITIONS; i++) {
            assertFound(index, i, i);
        }
    }

    /**
     * Checks that an item after the last known one finds the last known one.
     */
    @Test
    void find_whenItemNotAddedYet_returnsLastItem() {
        assertFound(createIndex(MAX_POSITIONS, MAX_POSITIONS), ITEMS, MAX_POSITIONS - 1);
    }

    /**
     * Checks that the distance to the found item is bounded for any item when there are too many to be kept.
     */
    @Test
    void find_whenMoreItemsThanPositions_distanceIsBounded() {
        final var index = createIndex(MAX_POSITIONS, ITEMS);

        for (var i = 0; i < ITEMS; i++) {
            assertTrue(index.find(i));
            final var found = index.getFoundItem();
            assertTrue(found <= i && i - found < SPACING);
            assertEquals(found * ITEM_SIZE, index.getFoundPosition());
        }
    }

    /**
     * Checks that the latest items are found exactly when there are too many to be kept.
     */
    @Test
    void find_whenLatestItems_returnsExactItem() {
        final var index = createIndex(MAX_POSITIONS, ITEMS);

        for (var i = ITEMS - MAX_POSITIONS; i < ITEMS; i++) {
            assertFound(index, i, i);
        }
    }

    /**
     * Checks that an early item that is added again is found exactly, also from the following one.
     */
    @Test
    void find_whenEarlyItemAddedAgain_returnsExactItem() {
        final var index = createIndex(MAX_POSITIONS, ITEMS);
        assertFound(index, EARLY_ITEM, SPACING);

        index.add(EARLY_ITEM, EARLY_ITEM * ITEM_SIZE);

        assertFound(index, EARLY_ITEM, EARLY_ITEM);
        assertFound(index, EARLY_ITEM + 1, EARLY_ITEM);
    }

    /**
     * Checks that the minimum number of positions is enough to find items.
     */
    @Test
    void find_whenOnePosition_returnsPreviousItem() {
        final var index = createIndex(1, ITEMS);

        assertFound(index, 1, 0);
        assertFound(index, ITEMS - 1, ITEMS - 1);
    }

    /**
     * Creates an index with consecutive items.
     *
     * @param maxPositions maximum number of positions.
     * @param items        number of items to be added.
     * @return a new index.
     */
    private static StreamPositionIndex createIndex(final int maxPositions, final int items) {
        final var index = new StreamPositionIndex(maxPositions);
        for (var i = 0; i < items; i++) {
            index.add(i, i * ITEM_SIZE);
        }
        return index;
    }

    /**
     * Asserts the item found by a search.
     *
     * @param index    index to search in.
     * @param item     item to be searched.
     * @param expected item expected to be found.
     */
    private static void assertFound(final StreamPositionIndex index, final long item, final long expected) {
        assertTrue(index.find(item));
        assertEquals(expected, index.getFoundItem());
        assertEquals(expected * ITEM_SIZE, index.getFoundPosition());
    }
}
