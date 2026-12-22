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

import java.util.Arrays;

/**
 * Keeps the stream positions of the items of a given kind (e.g. vertices) of a text file, so an item can be found
 * without reading the file from the first one.
 * Memory is bounded, so not all the positions of a large file are kept:
 * <ul>
 * <li>Positions of items that are evenly spaced along the whole file. When there are too many, half of them are
 * discarded and the spacing is doubled. Hence, the number of items to be read to reach any item is bounded, whatever
 * the order in which items are requested.</li>
 * <li>Positions of the latest items, since faces usually refer to vertices close to the ones of the previous faces.
 * </li>
 * </ul>
 * Items are expected to be added consecutively the first time that they are found.
 */
public final class StreamPositionIndex {

    /**
     * Maximum number of positions of latest items.
     */
    static final int MAX_RECENT_POSITIONS = 0x40000;

    /**
     * Maximum number of evenly spaced positions.
     */
    static final int MAX_SPACED_POSITIONS = 0x100000;

    /**
     * Initial number of evenly spaced positions that can be stored.
     */
    private static final int INITIAL_CAPACITY = 1024;

    /**
     * Minimum number of evenly spaced positions.
     */
    private static final int MIN_SPACED_POSITIONS = 2;

    /**
     * Maximum number of evenly spaced positions of this instance.
     */
    private final int maxSpacedPositions;

    /**
     * Maximum number of positions of latest items of this instance.
     */
    private final int maxRecentPositions;

    /**
     * Evenly spaced positions. The position of item {@code i * spacing} is stored at {@code i}.
     */
    private long[] spacedPositions;

    /**
     * Number of evenly spaced positions being used.
     */
    private int spacedCount;

    /**
     * Number of items between two evenly spaced positions.
     */
    private long spacing = 1;

    /**
     * Items whose positions are stored in {@link #recentPositions}, or null while all positions are kept. Item
     * {@code i} is always stored at {@code i % maxRecentPositions}.
     */
    private long[] recentItems;

    /**
     * Positions of the latest items.
     */
    private long[] recentPositions;

    /**
     * Item found in the last search.
     */
    private long foundItem;

    /**
     * Position of the item found in the last search.
     */
    private long foundPosition;

    /**
     * Constructor.
     *
     * @param maxPositions maximum number of positions to be kept of each type. It is limited to
     *                     {@link #MAX_SPACED_POSITIONS} and {@link #MAX_RECENT_POSITIONS}.
     */
    public StreamPositionIndex(final long maxPositions) {
        maxSpacedPositions = (int) Math.clamp(maxPositions, MIN_SPACED_POSITIONS, MAX_SPACED_POSITIONS);
        maxRecentPositions = (int) Math.clamp(maxPositions, 1, MAX_RECENT_POSITIONS);
        spacedPositions = new long[Math.min(INITIAL_CAPACITY, maxSpacedPositions)];
    }

    /**
     * Adds the position of an item.
     *
     * @param item     zero-based index of the item in the file.
     * @param position stream position of the item.
     */
    public void add(final long item, final long position) {
        if (item == spacedCount * spacing) {
            addSpaced(item, position);
        }
        if (spacing > 1) {
            if (recentItems == null) {
                recentItems = new long[maxRecentPositions];
                recentPositions = new long[maxRecentPositions];
                Arrays.fill(recentItems, -1L);
            }
            final var slot = (int) (item % maxRecentPositions);
            recentItems[slot] = item;
            recentPositions[slot] = position;
        }
    }

    /**
     * Finds the closest known item that is not after provided one. Result is obtained with {@link #getFoundItem()} and
     * {@link #getFoundPosition()}.
     *
     * @param item zero-based index of the item in the file.
     * @return true if an item was found, false if no position is known.
     */
    public boolean find(final long item) {
        if (spacedCount == 0) {
            return false;
        }

        final var spacedIndex = (int) Math.min(item / spacing, spacedCount - 1L);
        foundItem = spacedIndex * spacing;
        foundPosition = spacedPositions[spacedIndex];

        if (recentItems != null) {
            // items that are not in the index would have to be read from the file, which is slower than checking them
            final var first = Math.max(foundItem + 1, item - maxRecentPositions + 1);
            for (var i = item; i >= first; i--) {
                final var slot = (int) (i % maxRecentPositions);
                if (recentItems[slot] == i) {
                    foundItem = i;
                    foundPosition = recentPositions[slot];
                    break;
                }
            }
        }
        return true;
    }

    /**
     * Gets the item found in the last search.
     *
     * @return zero-based index of the item in the file.
     */
    public long getFoundItem() {
        return foundItem;
    }

    /**
     * Gets the position of the item found in the last search.
     *
     * @return stream position.
     */
    public long getFoundPosition() {
        return foundPosition;
    }

    /**
     * Adds the next evenly spaced position. If there is no room for it, half of the positions are discarded first.
     *
     * @param item     zero-based index of the item in the file.
     * @param position stream position of the item.
     */
    private void addSpaced(final long item, final long position) {
        if (spacedCount == maxSpacedPositions) {
            final var kept = (spacedCount + 1) / 2;
            for (var i = 1; i < kept; i++) {
                spacedPositions[i] = spacedPositions[2 * i];
            }
            spacedCount = kept;
            spacing *= 2;
            if (item != spacedCount * spacing) {
                return;
            }
        } else if (spacedCount == spacedPositions.length) {
            spacedPositions = Arrays.copyOf(spacedPositions, Math.min(2 * spacedCount, maxSpacedPositions));
        }
        spacedPositions[spacedCount] = position;
        spacedCount++;
    }
}
