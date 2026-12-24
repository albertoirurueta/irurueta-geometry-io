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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.TriangleBlocks.Group;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link TriangleBlocks}.
 */
class TriangleBlocksTest {

    /**
     * Number of integers of the triangles of most tests.
     */
    private static final int INTS = 4;

    /**
     * Shift that gives the memory limit that does not force any early write.
     */
    private static final int MEMORY_SHIFT = 30;

    /**
     * Number of triangles of the interleaved keys test.
     */
    private static final int INTERLEAVED = 10;

    /**
     * Number of triangles of each key in the interleaved keys test.
     */
    private static final int PER_KEY = INTERLEAVED / 2;

    /**
     * Memory limit that does not force any early write.
     */
    private static final long BIG_LIMIT = 1L << MEMORY_SHIFT;

    /**
     * Number of triangles that need several blocks.
     */
    private static final int MANY_TRIANGLES = TriangleBlocks.MAX_BLOCK_TRIANGLES * 2 + 5;

    /**
     * Number of keys of the test with a small memory limit.
     */
    private static final int KEYS = 50;

    /**
     * Triangles of each key of the test with a small memory limit.
     */
    private static final int TRIANGLES_PER_KEY = 40;

    /**
     * Small memory limit, in integers.
     */
    private static final long SMALL_LIMIT = 200;

    /**
     * Checks that a limit that is not positive is rejected.
     */
    @Test
    void constructor_whenLimitNotPositive_throwsIllegalArgumentException() {
        final var staging = new ChunkStaging();
        assertThrows(IllegalArgumentException.class, () -> new TriangleBlocks<String>(staging, INTS, 0));
    }

    /**
     * Checks that a number of integers that is not positive is rejected.
     */
    @Test
    void constructor_whenIntsNotPositive_throwsIllegalArgumentException() {
        final var staging = new ChunkStaging();
        assertThrows(IllegalArgumentException.class, () -> new TriangleBlocks<String>(staging, 0, BIG_LIMIT));
    }

    /**
     * Checks that without triangles there are no groups.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void finish_whenNoTriangles_returnsNoGroups() throws IOException {
        final var staging = started();
        try {
            final var blocks = new TriangleBlocks<String>(staging, INTS, BIG_LIMIT);
            assertTrue(blocks.finish().isEmpty());
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that triangles of interleaved keys are separated, keeping their order and the order of the keys.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void add_whenKeysInterleaved_groupsTrianglesByKeyInOrder() throws IOException, GeometryDataException {
        final var staging = started();
        try {
            final var blocks = new TriangleBlocks<String>(staging, INTS, BIG_LIMIT);
            for (var i = 0; i < INTERLEAVED; i++) {
                blocks.add(i % 2 == 0 ? "even" : "odd", new int[]{i, i + 1, i + 2, i + 3});
            }
            final var groups = blocks.finish();
            staging.end();

            assertEquals(2, groups.size());
            assertEquals("even", groups.get(0).key());
            assertEquals("odd", groups.get(1).key());
            final var even = read(staging, groups.get(0));
            assertEquals(PER_KEY * INTS, even.length);
            for (var i = 0; i < PER_KEY; i++) {
                assertEquals(2 * i, even[i * INTS]);
                assertEquals(2 * i + 3, even[i * INTS + 3]);
            }
            assertEquals(1, read(staging, groups.get(1))[0]);
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that no block exceeds its maximum and that all the triangles are kept, in order.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void add_whenManyTriangles_splitsInBoundedBlocks() throws IOException, GeometryDataException {
        final var staging = started();
        try {
            final var blocks = new TriangleBlocks<Integer>(staging, INTS, BIG_LIMIT);
            for (var i = 0; i < MANY_TRIANGLES; i++) {
                blocks.add(0, new int[]{i, 0, 0, 0});
            }
            final var groups = blocks.finish();
            staging.end();

            assertEquals(1, groups.size());
            final var group = groups.get(0);
            assertTrue(group.counts().length > 1);
            for (final var count : group.counts()) {
                assertTrue(count <= TriangleBlocks.MAX_BLOCK_TRIANGLES);
            }
            final var values = read(staging, group);
            assertEquals(MANY_TRIANGLES * INTS, values.length);
            for (var i = 0; i < MANY_TRIANGLES; i++) {
                assertEquals(i, values[i * INTS]);
            }
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that a small memory limit does not lose triangles with many keys.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void add_whenSmallMemoryLimitAndManyKeys_keepsAllTriangles() throws IOException, GeometryDataException {
        final var staging = started();
        try {
            final var blocks = new TriangleBlocks<Integer>(staging, INTS, SMALL_LIMIT);
            for (var t = 0; t < TRIANGLES_PER_KEY; t++) {
                for (var k = 0; k < KEYS; k++) {
                    blocks.add(k, new int[]{k, t, 0, 0});
                }
            }
            final var groups = blocks.finish();
            staging.end();

            assertEquals(KEYS, groups.size());
            for (final var group : groups) {
                final var values = read(staging, group);
                assertEquals(TRIANGLES_PER_KEY * INTS, values.length);
                for (var t = 0; t < TRIANGLES_PER_KEY; t++) {
                    assertEquals(group.key(), values[t * INTS]);
                    assertEquals(t, values[t * INTS + 1]);
                }
            }
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that the instance can be used for another mesh after finishing.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void finish_whenCalledTwice_secondResultIsEmptyUntilMoreTrianglesAreAdded() throws IOException {
        final var staging = started();
        try {
            final var blocks = new TriangleBlocks<String>(staging, INTS, BIG_LIMIT);
            blocks.add("a", new int[INTS]);
            assertEquals(1, blocks.finish().size());
            assertTrue(blocks.finish().isEmpty());
            blocks.add("b", new int[INTS]);
            final var groups = blocks.finish();
            assertEquals(1, groups.size());
            assertEquals("b", groups.get(0).key());
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that the temporary file is deleted when the staging is closed.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void finish_whenStagingClosed_deletesTemporaryFile() throws IOException {
        final var staging = started();
        final var blocks = new TriangleBlocks<String>(staging, INTS, BIG_LIMIT);
        blocks.add("a", new int[INTS]);
        blocks.finish();
        staging.end();
        final var path = staging.getPath();
        assertTrue(Files.exists(path));
        staging.close();
        assertFalse(Files.exists(path));
    }

    /**
     * Starts a staging.
     *
     * @return staging.
     * @throws IOException if it cannot be started.
     */
    private static ChunkStaging started() throws IOException {
        final var staging = new ChunkStaging();
        staging.begin();
        return staging;
    }

    /**
     * Reads all the integers of a group.
     *
     * @param staging staging that was ended.
     * @param group   group.
     * @param <K>     type of the key.
     * @return integers, in order.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is too short.
     */
    private static <K> int[] read(final ChunkStaging staging, final Group<K> group)
            throws IOException, GeometryDataException {
        staging.openFileAccess();
        final var result = new ArrayList<Integer>();
        for (var b = 0; b < group.positions().length; b++) {
            for (final var value : staging.readInts(group.positions()[b], Integer.BYTES, group.counts()[b] * INTS)) {
                result.add(value);
            }
        }
        return result.stream().mapToInt(Integer::intValue).toArray();
    }
}
