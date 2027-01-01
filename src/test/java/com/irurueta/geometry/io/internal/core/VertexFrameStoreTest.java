/*
 * Copyright (C) 2027 Alberto Irurueta Carro (alberto@irurueta.com)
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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Tests for {@link VertexFrameStore}.
 */
class VertexFrameStoreTest {

    /**
     * Elements of a frame that has exactly one page.
     */
    private static final int PAGE_ELEMENTS = VertexFrameStore.PAGE_SIZE / VertexFrameStore.ELEMENT_BYTES;

    /**
     * Number of values of each element.
     */
    private static final int COMPONENTS = 3;

    /**
     * Values of the element of the sparse file.
     */
    private static final float[] ELEMENT = {1.0f, 2.0f, 3.0f};

    /**
     * Number of frames of the tests of reading ahead.
     */
    private static final int FRAMES = 10;

    /**
     * Number of pages of a cache that reads three frames ahead.
     */
    private static final int AHEAD_PAGES = 5;

    /**
     * Number of pages read by a miss that reads three frames ahead.
     */
    private static final int AHEAD_READS = 4;

    /**
     * Number of pages of a cache that is too small to read ahead.
     */
    private static final int SMALL_PAGES = 2;

    /**
     * Number of pages of a cache that reads the largest number of frames ahead.
     */
    private static final int LARGE_PAGES = 8;

    /**
     * Number of pages read by a miss that reads the largest number of frames ahead.
     */
    private static final int LARGE_READS = 5;

    /**
     * Number of frames that fit in a large cache when playing twice.
     */
    private static final int LOOPS = 3;

    /**
     * Number of pages read by the test of an interrupted thread.
     */
    private static final long INTERRUPTED_TEST_READS = 3L;

    /**
     * Number of pages of the cache of the test of the hash table.
     */
    private static final int SHARED_PAGES = 4;

    /**
     * Frames whose pages are in the same bucket of a hash table of four buckets.
     */
    private static final int[] SAME_BUCKET = {0, 2, 5};

    /**
     * Frame whose page is in another bucket.
     */
    private static final int OTHER_FRAME = 3;

    /**
     * Offset over 2 GB, multiple of the size of an element.
     */
    private static final long LARGE_OFFSET = 12L * 200_000_000L;

    /**
     * Directory of temporary files.
     */
    @TempDir
    private Path directory;

    /**
     * Wrong arguments are rejected and the staging keeps its file.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void constructor_whenArgumentsAreWrong_throwsIllegalArgumentException() throws IOException {
        final var empty = new ChunkStaging();
        final var staging = write(1);
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> new VertexFrameStore(null, VertexFrameStore.PAGE_SIZE));
            assertThrows(IllegalArgumentException.class,
                    () -> new VertexFrameStore(empty, VertexFrameStore.PAGE_SIZE));
            assertThrows(IllegalArgumentException.class,
                    () -> new VertexFrameStore(staging, VertexFrameStore.PAGE_SIZE - 1L));
            assertTrue(Files.exists(staging.getPath()));
        } finally {
            staging.close();
        }
    }

    /**
     * The file is deleted by closing the store, also twice, and frames cannot be read afterwards.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void close_whenCalledTwice_deletesFileAndFramesCannotBeRead() throws IOException {
        final var store = new VertexFrameStore(write(1), Long.MAX_VALUE);
        final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(1));
        final var path = store.getPath();
        read(frames, 0);

        store.close();
        store.close();

        assertFalse(Files.exists(path));
        assertNull(store.getPath());
        assertEquals(0L, store.getAllocatedBytes());
        assertThrows(IllegalStateException.class, () -> read(frames, 0));
        final var offsets = offsets(1);
        assertThrows(IllegalStateException.class, () -> new StagedVertexFrames(store, 1L, offsets));
        assertDoesNotThrow(frames::close);
    }

    /**
     * The file is deleted only when all the frames of the store have been closed.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void release_whenLastFramesAreClosed_deletesFile() throws IOException {
        final var store = new VertexFrameStore(write(1), Long.MAX_VALUE);
        final var first = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(1));
        final var second = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(1));
        final var path = store.getPath();

        first.close();
        first.close();

        assertTrue(Files.exists(path));
        read(second, 0);

        second.close();

        assertFalse(Files.exists(path));
    }

    /**
     * An interrupted thread still reads pages and stays interrupted, and the store can be read afterwards.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenThreadIsInterrupted_readsPagesAndStaysInterrupted() throws IOException {
        try (final var store = new VertexFrameStore(write(FRAMES), VertexFrameStore.PAGE_SIZE)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));
            final boolean interrupted;
            try {
                Thread.currentThread().interrupt();
                read(frames, 0);
                read(frames, 1);
            } finally {
                // also clears the interruption, which must not reach the rest of the tests
                interrupted = Thread.interrupted();
            }

            assertTrue(interrupted);
            read(frames, 2);
            assertEquals(INTERRUPTED_TEST_READS, store.getReadCount());
        }
    }

    /**
     * A cache that holds all the frames reads each page once, whatever the number of loops.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenCacheHoldsEverything_readsEachPageOnce() throws IOException {
        try (final var store = new VertexFrameStore(write(FRAMES), Long.MAX_VALUE)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));
            for (var i = 0; i < LOOPS * FRAMES; i++) {
                read(frames, i % FRAMES);
            }

            assertEquals(FRAMES, store.getReadCount());
            assertEquals((long) FRAMES * VertexFrameStore.PAGE_SIZE, store.getAllocatedBytes());
        }
    }

    /**
     * A miss reads the page of the following frames, and jumping does the same from the new frame, wrapping to the
     * first one.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenCacheHoldsSomeFrames_readsAheadAndWraps() throws IOException {
        final var cacheSize = (long) AHEAD_PAGES * VertexFrameStore.PAGE_SIZE;
        try (final var store = new VertexFrameStore(write(FRAMES), cacheSize)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));

            read(frames, 0);
            assertEquals(AHEAD_READS, store.getReadCount());
            for (var i = 1; i < AHEAD_READS; i++) {
                read(frames, i);
            }
            assertEquals(AHEAD_READS, store.getReadCount());

            // jump to the last frame, which reads the three first ones again or finds them
            read(frames, FRAMES - 1);
            final var afterJump = store.getReadCount();
            for (var i = 0; i < AHEAD_READS - 1; i++) {
                read(frames, i);
            }

            assertEquals(afterJump, store.getReadCount());
            assertTrue(store.getAllocatedBytes() <= cacheSize);
        }
    }

    /**
     * At most four frames are read ahead.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenCacheHoldsManyFrames_readsFourAhead() throws IOException {
        final var cacheSize = (long) LARGE_PAGES * VertexFrameStore.PAGE_SIZE;
        try (final var store = new VertexFrameStore(write(FRAMES), cacheSize)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));

            read(frames, 0);

            assertEquals(LARGE_READS, store.getReadCount());
        }
    }

    /**
     * Nothing is read ahead when the cache holds fewer than three frames, and each frame is read again when jumping.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenCacheHoldsTwoFrames_readsOnlyWhatIsAskedFor() throws IOException {
        final var cacheSize = (long) SMALL_PAGES * VertexFrameStore.PAGE_SIZE;
        try (final var store = new VertexFrameStore(write(FRAMES), cacheSize)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));

            for (var i = 0; i < FRAMES; i++) {
                read(frames, i);
            }
            assertEquals(FRAMES, store.getReadCount());
            read(frames, FRAMES - 1);
            read(frames, FRAMES - SMALL_PAGES);
            assertEquals(FRAMES, store.getReadCount());
            read(frames, 0);

            assertEquals(FRAMES + 1L, store.getReadCount());
            assertEquals(cacheSize, store.getAllocatedBytes());
        }
    }

    /**
     * Replacing a page keeps the other ones of the cache, also when they share a bucket of the hash table.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenReplacedPageSharesBucket_keepsTheOthers() throws IOException {
        final var cacheSize = (long) SHARED_PAGES * VertexFrameStore.PAGE_SIZE;
        try (final var store = new VertexFrameStore(write(FRAMES), cacheSize)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));
            // other frames, so that nothing is read ahead
            new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));
            for (final var frame : SAME_BUCKET) {
                read(frames, frame);
            }
            read(frames, 1);

            // replaces the page of the first frame, which is the last one of its bucket
            read(frames, OTHER_FRAME);
            for (var i = 1; i < SAME_BUCKET.length; i++) {
                read(frames, SAME_BUCKET[i]);
            }
            assertEquals(SHARED_PAGES + 1L, store.getReadCount());
            read(frames, SAME_BUCKET[0]);

            assertEquals(SHARED_PAGES + 2L, store.getReadCount());
        }
    }

    /**
     * The frames of two animations count together to decide whether to read ahead.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenTwoAnimationsDoNotFit_doesNotReadAhead() throws IOException {
        final var cacheSize = (long) AHEAD_PAGES * VertexFrameStore.PAGE_SIZE;
        try (final var store = new VertexFrameStore(write(FRAMES), cacheSize)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));
            new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(FRAMES));

            read(frames, 0);

            assertEquals(1L, store.getReadCount());
        }
    }

    /**
     * Offsets over 2 GB are read from a sparse file.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void copy_whenOffsetIsOverTwoGigabytes_readsValues() throws IOException {
        final var path = directory.resolve("sparse.bin");
        final var values = ByteBuffer.allocate(VertexFrameStore.ELEMENT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : ELEMENT) {
            values.putFloat(value);
        }
        try (final var file = new RandomAccessFile(path.toFile(), "rw")) {
            file.seek(LARGE_OFFSET);
            file.write(values.array());
        }
        final var staging = mock(ChunkStaging.class);
        when(staging.getPath()).thenReturn(path);

        try (final var store = new VertexFrameStore(staging, VertexFrameStore.PAGE_SIZE)) {
            final var frames = new StagedVertexFrames(store, 1L, new long[] {LARGE_OFFSET});
            final var result = new float[COMPONENTS];

            frames.read(0, new int[] {0}, null, result);

            assertArrayEquals(ELEMENT, result);
        }
    }

    /**
     * A file that ends before an element cannot be read.
     *
     * @throws IOException if the file cannot be truncated.
     */
    @Test
    void copy_whenFileIsTruncated_throwsUncheckedIOException() throws IOException {
        try (final var store = new VertexFrameStore(write(1), Long.MAX_VALUE)) {
            final var frames = new StagedVertexFrames(store, PAGE_ELEMENTS, offsets(1));
            try (final var file = new RandomAccessFile(store.getPath().toFile(), "rw")) {
                file.setLength(VertexFrameStore.ELEMENT_BYTES);
            }

            assertThrows(UncheckedIOException.class, () -> read(frames, 0));
            assertThrows(UncheckedIOException.class, () -> read(frames, 0));
        }
    }

    /**
     * Writes a staging with frames of one page each, whose values are all the number of the frame.
     *
     * @param count number of frames.
     * @return the staging.
     * @throws IOException if the file cannot be written.
     */
    private static ChunkStaging write(final int count) throws IOException {
        final var staging = new ChunkStaging();
        staging.begin();
        for (var frame = 0; frame < count; frame++) {
            for (var i = 0; i < PAGE_ELEMENTS * COMPONENTS; i++) {
                staging.putFloat(frame);
            }
        }
        return staging;
    }

    /**
     * Gets the offsets of frames of one page each.
     *
     * @param count number of frames.
     * @return offsets in bytes.
     */
    private static long[] offsets(final int count) {
        final var offsets = new long[count];
        for (var i = 0; i < count; i++) {
            offsets[i] = (long) i * VertexFrameStore.PAGE_SIZE;
        }
        return offsets;
    }

    /**
     * Reads the last element of a frame and checks its value.
     *
     * @param frames frames.
     * @param frame  frame to be read.
     */
    private static void read(final StagedVertexFrames frames, final int frame) {
        final var result = new float[COMPONENTS];
        frames.read(frame, new int[] {PAGE_ELEMENTS - 1}, null, result);
        assertArrayEquals(new float[] {frame, frame, frame}, result);
    }
}
