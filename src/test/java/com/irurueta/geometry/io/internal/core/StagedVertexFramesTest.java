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
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.statistics.UniformRandomizer;
import com.sun.management.ThreadMXBean;
import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Random;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;

/**
 * Tests for {@link StagedVertexFrames}.
 */
class StagedVertexFramesTest {

    /**
     * Seed of the random values.
     */
    private static final long SEED = 102L;

    /**
     * Number of elements of each frame, so that a frame has more than two pages and is not a multiple of one.
     */
    private static final int ELEMENTS = 12_000;

    /**
     * Number of values of each element.
     */
    private static final int COMPONENTS = 3;

    /**
     * Number of frames.
     */
    private static final int FRAMES = 7;

    /**
     * Number of vertices that are read.
     */
    private static final int VERTICES = 3000;

    /**
     * Number of random frames that are read.
     */
    private static final int READS = 50;

    /**
     * Number of threads.
     */
    private static final int THREADS = 4;

    /**
     * Largest value of a coordinate.
     */
    private static final float RANGE = 100.0f;

    /**
     * Bytes that the measure of allocated memory may take by itself.
     */
    private static final long ALLOCATION_TOLERANCE = 1024L;

    /**
     * Number of rounds of reads in which allocated memory is measured. The first ones may include the memory of the
     * compilation of the code.
     */
    private static final int ROUNDS = 20;

    /**
     * Sizes of the cache in pages: one, fewer than a frame, some frames and everything.
     */
    private static final int[] CACHE_PAGES = {1, 2, 10, 100};

    /**
     * Number of elements of each of the large frames, of which the vertices that are read use about 2.5%, so that
     * their pages are sparse.
     */
    private static final int LARGE_ELEMENTS = 120_000;

    /**
     * Number of large frames.
     */
    private static final int LARGE_FRAMES = 3;

    /**
     * Sizes of the cache in pages that do not hold two large frames: one and a few.
     */
    private static final int[] LARGE_CACHE_PAGES = {1, 4};

    /**
     * The getters describe the frames, which are not in memory.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void constructor_whenFramesAreValid_describesThem() throws IOException {
        final var values = values();
        try (final var store = store(values, 1)) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());

            assertEquals(FRAMES, frames.getFrameCount());
            assertEquals(ELEMENTS, frames.getElementCount());
            assertFalse(frames.isInMemory());
        }
    }

    /**
     * Wrong arguments are rejected.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void constructor_whenArgumentsAreWrong_throwsIllegalArgumentException() throws IOException {
        try (final var store = store(values(), 1)) {
            final var offsets = offsets();

            assertThrows(IllegalArgumentException.class, () -> new StagedVertexFrames(null, 1L, offsets));
            assertThrows(IllegalArgumentException.class, () -> new StagedVertexFrames(store, -1L, offsets));
            assertThrows(IllegalArgumentException.class,
                    () -> new StagedVertexFrames(store, Long.MAX_VALUE, offsets));
            assertThrows(IllegalArgumentException.class, () -> new StagedVertexFrames(store, 1L, null));
            assertThrows(IllegalArgumentException.class, () -> new StagedVertexFrames(store, 1L, new long[0]));
            assertThrows(IllegalArgumentException.class,
                    () -> new StagedVertexFrames(store, 1L, new long[] {-12L}));
            assertThrows(IllegalArgumentException.class,
                    () -> new StagedVertexFrames(store, 1L, new long[] {4L}));
        }
    }

    /**
     * Frames read in random order have the same values as those in the heap, with caches of several sizes, which are
     * never exceeded, with and without order.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void read_whenFramesAreReadInRandomOrder_givesSameValuesAsHeap() throws IOException {
        final var values = values();
        final var heap = new HeapVertexFrames(values);
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = elements(randomizer);
        final var order = order(elements);
        final var expected = new float[VERTICES * COMPONENTS];
        final var result = new float[VERTICES * COMPONENTS];
        for (final var pages : CACHE_PAGES) {
            try (final var store = store(values, pages)) {
                final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());
                for (var i = 0; i < READS; i++) {
                    final var frame = randomizer.nextInt(0, FRAMES);
                    heap.read(frame, elements, null, expected);

                    frames.read(frame, elements, i % 2 == 0 ? order : null, result);

                    assertArrayEquals(expected, result);
                    assertTrue(store.getAllocatedBytes() <= (long) pages * VertexFrameStore.PAGE_SIZE);
                }
            }
        }
    }

    /**
     * With a cache of one page, following the order reads each page of the frame once.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void read_whenCacheIsOnePageAndOrderIsGiven_readsEachPageOnce() throws IOException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = elements(randomizer);
        try (final var store = store(values(), 1)) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());
            final var pages = Arrays.stream(elements)
                    .map(element -> element * VertexFrameStore.ELEMENT_BYTES / VertexFrameStore.PAGE_SIZE)
                    .distinct()
                    .count();

            frames.read(0, elements, order(elements), new float[VERTICES * COMPONENTS]);

            assertEquals(pages, store.getReadCount());
        }
    }

    /**
     * Several threads reading the same frames get the right values.
     *
     * @throws IOException          if the staging cannot be written.
     * @throws InterruptedException if the test is interrupted.
     * @throws ExecutionException   if a thread fails.
     */
    @Test
    void read_whenSeveralThreadsRead_givesRightValues() throws IOException, InterruptedException, ExecutionException {
        final var values = values();
        final var heap = new HeapVertexFrames(values);
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = elements(randomizer);
        final var order = order(elements);
        try (final var store = store(values, 2);
             final var executor = Executors.newFixedThreadPool(THREADS)) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());
            final var futures = new ArrayList<Future<?>>();
            for (var t = 0; t < THREADS; t++) {
                final var first = t;
                futures.add(executor.submit(() -> {
                    final var expected = new float[VERTICES * COMPONENTS];
                    final var result = new float[VERTICES * COMPONENTS];
                    for (var i = 0; i < READS; i++) {
                        final var frame = (first + i) % FRAMES;
                        heap.read(frame, elements, null, expected);
                        frames.read(frame, elements, order, result);
                        assertArrayEquals(expected, result);
                    }
                }));
            }

            for (final var future : futures) {
                future.get();
            }
        }
    }

    /**
     * Once the pages exist, reading does not allocate memory, even if pages are replaced and read again from the
     * file.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void read_whenCalledAgain_doesNotAllocate() throws IOException {
        final var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = elements(randomizer);
        final var order = order(elements);
        final var result = new float[VERTICES * COMPONENTS];
        try (final var store = store(values(), 2)) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());
            var excess = Long.MAX_VALUE;
            for (var round = 0; round < ROUNDS; round++) {
                final var pages = store.getReadCount();
                final var before = bean.getCurrentThreadAllocatedBytes();
                for (var i = 0; i < READS; i++) {
                    frames.read(i % FRAMES, elements, order, result);
                }
                final var allocated = bean.getCurrentThreadAllocatedBytes() - before;
                assertTrue(store.getReadCount() > pages);
                excess = Math.min(excess, allocated);
            }

            assertTrue(excess < ALLOCATION_TOLERANCE, "allocated " + excess);
        }
    }

    /**
     * With a cache that holds all the frames, reading does not allocate memory.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void read_whenEverythingIsCached_doesNotAllocate() throws IOException {
        final var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = elements(randomizer);
        final var order = order(elements);
        final var result = new float[VERTICES * COMPONENTS];
        try (final var store = store(values(), CACHE_PAGES[CACHE_PAGES.length - 1])) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());

            var allocated = Long.MAX_VALUE;
            for (var round = 0; round < ROUNDS; round++) {
                final var before = bean.getCurrentThreadAllocatedBytes();
                for (var i = 0; i < READS; i++) {
                    frames.read(i % FRAMES, elements, order, result);
                }
                allocated = Math.min(allocated, bean.getCurrentThreadAllocatedBytes() - before);
            }

            assertTrue(allocated < ALLOCATION_TOLERANCE, "allocated " + allocated);
        }
    }

    /**
     * Sparse pages read in random order of frames give the same values as the heap, with and without order, with caches
     * of one page and of a few pages. No page is loaded, so all values come from the map of the file.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void read_whenPagesAreSparse_givesSameValuesAsHeapWithoutLoadingPages() throws IOException {
        final var values = largeValues();
        final var heap = new HeapVertexFrames(values);
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = largeElements(randomizer);
        final var order = order(elements);
        final var expected = new float[VERTICES * COMPONENTS];
        final var result = new float[VERTICES * COMPONENTS];
        for (final var pages : LARGE_CACHE_PAGES) {
            try (final var store = store(values, pages)) {
                final var frames = new StagedVertexFrames(store, LARGE_ELEMENTS, largeOffsets());
                for (var i = 0; i < READS; i++) {
                    final var frame = randomizer.nextInt(0, LARGE_FRAMES);
                    heap.read(frame, elements, null, expected);

                    frames.read(frame, elements, i % 2 == 0 ? order : null, result);

                    assertArrayEquals(expected, result);
                }

                assertEquals(0L, store.getReadCount());
                assertEquals(0L, store.getAllocatedBytes());
            }
        }
    }

    /**
     * Several threads reading sparse pages get the right values, with and without order, without loading pages.
     *
     * @throws IOException          if the staging cannot be written.
     * @throws InterruptedException if the test is interrupted.
     * @throws ExecutionException   if a thread fails.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void read_whenSeveralThreadsReadSparsePages_givesRightValues()
            throws IOException, InterruptedException, ExecutionException {
        final var values = largeValues();
        final var heap = new HeapVertexFrames(values);
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = largeElements(randomizer);
        final var order = order(elements);
        for (final var pages : LARGE_CACHE_PAGES) {
            try (final var store = store(values, pages);
                 final var executor = Executors.newFixedThreadPool(THREADS)) {
                final var frames = new StagedVertexFrames(store, LARGE_ELEMENTS, largeOffsets());
                final var futures = new ArrayList<Future<?>>();
                for (var t = 0; t < THREADS; t++) {
                    final var first = t;
                    futures.add(executor.submit(() -> {
                        final var expected = new float[VERTICES * COMPONENTS];
                        final var result = new float[VERTICES * COMPONENTS];
                        for (var i = 0; i < READS; i++) {
                            final var frame = (first + i) % LARGE_FRAMES;
                            heap.read(frame, elements, null, expected);
                            frames.read(frame, elements, (first + i) % 2 == 0 ? order : null, result);
                            assertArrayEquals(expected, result);
                        }
                    }));
                }

                for (final var future : futures) {
                    future.get();
                }
                assertEquals(0L, store.getReadCount());
            }
        }
    }

    /**
     * Once the file is mapped, reading sparse pages does not allocate memory, with and without order.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void read_whenSparsePagesAreReadAgain_doesNotAllocate() throws IOException {
        final var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        final var values = largeValues();
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var elements = largeElements(randomizer);
        final var order = order(elements);
        final var result = new float[VERTICES * COMPONENTS];
        for (final var pages : LARGE_CACHE_PAGES) {
            try (final var store = store(values, pages)) {
                final var frames = new StagedVertexFrames(store, LARGE_ELEMENTS, largeOffsets());
                var excess = Long.MAX_VALUE;
                for (var round = 0; round < ROUNDS; round++) {
                    final var before = bean.getCurrentThreadAllocatedBytes();
                    for (var i = 0; i < READS; i++) {
                        frames.read(i % LARGE_FRAMES, elements, i % 2 == 0 ? order : null, result);
                    }
                    final var allocated = bean.getCurrentThreadAllocatedBytes() - before;
                    // the first round maps the file
                    if (round > 0) {
                        excess = Math.min(excess, allocated);
                    }
                }

                assertEquals(0L, store.getReadCount());
                assertTrue(excess < ALLOCATION_TOLERANCE, "allocated " + excess);
            }
        }
    }

    /**
     * Wrong arguments are rejected.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void read_whenArgumentsAreWrong_throwsIllegalArgumentException() throws IOException {
        try (final var store = store(values(), 1)) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());
            final var elements = new int[] {0};
            final var result = new float[COMPONENTS];

            assertThrows(IllegalArgumentException.class, () -> frames.read(-1, elements, null, result));
            assertThrows(IllegalArgumentException.class, () -> frames.read(FRAMES, elements, null, result));
            assertThrows(IllegalArgumentException.class, () -> frames.read(0, null, null, result));
            assertThrows(IllegalArgumentException.class, () -> frames.read(0, elements, null, null));
            assertThrows(IllegalArgumentException.class, () -> frames.read(0, elements, null, new float[2]));
            assertThrows(IllegalArgumentException.class, () -> frames.read(0, elements, new int[2], result));
            assertThrows(IllegalArgumentException.class, () -> frames.read(0, new int[] {-1}, null, result));
            assertThrows(IllegalArgumentException.class,
                    () -> frames.read(0, new int[] {ELEMENTS}, null, result));
        }
    }

    /**
     * Reading closed frames fails, although their store is still open for other frames.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void read_whenClosed_throwsIllegalStateException() throws IOException {
        try (final var store = store(values(), 1)) {
            final var frames = new StagedVertexFrames(store, ELEMENTS, offsets());
            new StagedVertexFrames(store, ELEMENTS, offsets());

            frames.close();

            assertThrows(IllegalStateException.class, () -> frames.read(0, new int[] {0}, null, new float[COMPONENTS]));
        }
    }

    /**
     * Creates random values of all the frames.
     *
     * @return values of each frame.
     */
    private static float[][] values() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var values = new float[FRAMES][ELEMENTS * COMPONENTS];
        for (final var frame : values) {
            for (var i = 0; i < frame.length; i++) {
                frame[i] = randomizer.nextFloat(-RANGE, RANGE);
            }
        }
        return values;
    }

    /**
     * Creates random values of all the large frames.
     *
     * @return values of each frame.
     */
    private static float[][] largeValues() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var values = new float[LARGE_FRAMES][LARGE_ELEMENTS * COMPONENTS];
        for (final var frame : values) {
            for (var i = 0; i < frame.length; i++) {
                frame[i] = randomizer.nextFloat(-RANGE, RANGE);
            }
        }
        return values;
    }

    /**
     * Writes frames one after another and creates a store for them.
     *
     * @param values values of each frame.
     * @param pages  size of the cache in pages.
     * @return the store.
     * @throws IOException if the file cannot be written.
     */
    private static VertexFrameStore store(final float[][] values, final int pages) throws IOException {
        final var staging = new ChunkStaging();
        staging.begin();
        for (final var frame : values) {
            for (final var value : frame) {
                staging.putFloat(value);
            }
        }
        return new VertexFrameStore(staging, (long) pages * VertexFrameStore.PAGE_SIZE);
    }

    /**
     * Gets the offsets of the frames written by {@link #store(float[][], int)}.
     *
     * @return offsets in bytes.
     */
    private static long[] offsets() {
        final var offsets = new long[FRAMES];
        for (var i = 0; i < FRAMES; i++) {
            offsets[i] = (long) i * ELEMENTS * VertexFrameStore.ELEMENT_BYTES;
        }
        return offsets;
    }

    /**
     * Gets the offsets of the large frames written by {@link #store(float[][], int)}.
     *
     * @return offsets in bytes.
     */
    private static long[] largeOffsets() {
        final var offsets = new long[LARGE_FRAMES];
        for (var i = 0; i < LARGE_FRAMES; i++) {
            offsets[i] = (long) i * LARGE_ELEMENTS * VertexFrameStore.ELEMENT_BYTES;
        }
        return offsets;
    }

    /**
     * Creates random elements of the vertices in the large frames.
     *
     * @param randomizer source of random values.
     * @return the elements.
     */
    private static int[] largeElements(final UniformRandomizer randomizer) {
        return IntStream.range(0, VERTICES).map(i -> randomizer.nextInt(0, LARGE_ELEMENTS)).toArray();
    }

    /**
     * Creates random elements of the vertices.
     *
     * @param randomizer source of random values.
     * @return the elements.
     */
    private static int[] elements(final UniformRandomizer randomizer) {
        final var elements = new int[VERTICES];
        for (var i = 0; i < elements.length; i++) {
            elements[i] = randomizer.nextInt(0, ELEMENTS);
        }
        return elements;
    }

    /**
     * Gets the positions of some elements sorted by element.
     *
     * @param elements elements.
     * @return the order.
     */
    private static int[] order(final int[] elements) {
        return IntStream.range(0, elements.length)
                .boxed()
                .sorted(Comparator.comparingInt(i -> elements[i]))
                .mapToInt(Integer::intValue)
                .toArray();
    }
}
