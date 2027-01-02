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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
     * Elements of the last, partial page of the frames of several pages.
     */
    private static final int LAST_ELEMENTS = 800;

    /**
     * Elements of a frame of several pages: two whole pages and a partial one.
     */
    private static final int SPARSE_ELEMENTS = 2 * PAGE_ELEMENTS + LAST_ELEMENTS;

    /**
     * Frames of several pages in the files of the tests of sparse reads.
     */
    private static final int SPARSE_FRAMES = 2;

    /**
     * Elements read in the tests of sparse reads: first, last, around the ends of pages and in the middle.
     */
    private static final int[] SPARSE_READ = {
            0, 1000, PAGE_ELEMENTS - 1, PAGE_ELEMENTS, 2 * PAGE_ELEMENTS - 1, 2 * PAGE_ELEMENTS,
            SPARSE_ELEMENTS - 1
    };

    /**
     * Number of pages of a cache that holds two frames of several pages.
     */
    private static final int TWO_FRAMES_PAGES = 8;

    /**
     * Elements of several pages in an order that goes forwards and back between them.
     */
    private static final int[] UNSORTED_READ = {
            2 * PAGE_ELEMENTS + 5, 3, PAGE_ELEMENTS + 1, 2, 2 * PAGE_ELEMENTS - 1, PAGE_ELEMENTS - 1,
            SPARSE_ELEMENTS - 1, 0
    };

    /**
     * Number of elements of a whole page that are read from it, as they are not fewer than one eighth.
     */
    private static final int DENSE_COUNT = PAGE_ELEMENTS / VertexFrameStore.SPARSE_FACTOR + 1;

    /**
     * Value written over a file to tell whether it is read again.
     */
    private static final float OTHER_VALUE = -1.0f;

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
     * Sections whose size is not a positive multiple of a page are rejected.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void constructor_whenSectionSizeIsWrong_throwsIllegalArgumentException() throws IOException {
        final var staging = write(1);
        try {
            assertThrows(IllegalArgumentException.class,
                    () -> sectionStore(staging, 0));
            assertThrows(IllegalArgumentException.class,
                    () -> sectionStore(staging, VertexFrameStore.PAGE_SIZE + 1));
        } finally {
            staging.close();
        }
    }

    /**
     * A few elements of frames of several pages are read from the map, without loading pages.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void copy_whenPagesAreSparse_readsValuesWithoutLoadingPages() throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            for (var frame = 0; frame < SPARSE_FRAMES; frame++) {
                readSparse(frames, frame, SPARSE_READ);
            }

            assertEquals(0L, store.getReadCount());
            assertEquals(0L, store.getAllocatedBytes());
        }
    }

    /**
     * A page is loaded when at least one eighth of the elements that the frame has in it are read, also in its last,
     * partial page.
     *
     * @param first first element of the page.
     * @param count number of consecutive elements to be read.
     * @param reads expected number of pages read.
     * @throws IOException if the staging cannot be written.
     */
    @ParameterizedTest
    @CsvSource({"0, 682, 0", "0, 683, 1", "10922, 99, 0", "10922, 100, 1"})
    @DisabledOnOs(OS.WINDOWS)
    void copy_whenRunIsAroundThreshold_loadsOnlyDensePages(final int first, final int count, final long reads)
            throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            readSparse(frames, 0, IntStream.range(first, first + count).toArray());

            assertEquals(reads, store.getReadCount());
        }
    }

    /**
     * The threshold is that of the elements in the order in which they are visited, not as they are given.
     *
     * @param count number of elements of the first page to be read.
     * @param reads expected number of pages read.
     * @throws IOException if the staging cannot be written.
     */
    @ParameterizedTest
    @CsvSource({"682, 0", "683, 1"})
    @DisabledOnOs(OS.WINDOWS)
    void copy_whenSortedOrderIsGiven_loadsOnlyDensePages(final int count, final long reads) throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);
            // elements are given backwards, followed by one of another page, and visited sorted
            final var elements = new int[count + 1];
            final var order = new int[count + 1];
            final var expected = new float[elements.length * COMPONENTS];
            for (var i = 0; i < count; i++) {
                elements[i] = count - 1 - i;
                order[i] = count - 1 - i;
            }
            elements[count] = PAGE_ELEMENTS;
            order[count] = count;
            for (var i = 0; i < expected.length; i++) {
                expected[i] = elements[i / COMPONENTS];
            }
            final var result = new float[expected.length];

            frames.read(0, elements, order, result);

            assertArrayEquals(expected, result);
            assertEquals(reads, store.getReadCount());
        }
    }

    /**
     * A cache that holds two frames loads pages, even to read one element.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenCacheHoldsTwoSparseFrames_loadsPages() throws IOException {
        final var frameBytes = (long) SPARSE_ELEMENTS * VertexFrameStore.ELEMENT_BYTES;
        final var cacheSize = (SPARSE_FRAMES * frameBytes / VertexFrameStore.PAGE_SIZE + 1)
                * VertexFrameStore.PAGE_SIZE;
        try (final var store = new VertexFrameStore(writeSparse(), cacheSize)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            readSparse(frames, 0, 0);

            assertEquals(1L, store.getReadCount());
        }
    }

    /**
     * A page that is in the cache is used to read a few elements, and reading others from the map does not replace it.
     *
     * @throws IOException if the staging cannot be written or the file cannot be modified.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void copy_whenSparsePageIsCached_usesCache() throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);
            readSparse(frames, 0, IntStream.range(0, DENSE_COUNT).toArray());
            try (final var file = new RandomAccessFile(store.getPath().toFile(), "rw")) {
                file.writeFloat(OTHER_VALUE);
            }

            readSparse(frames, 0, PAGE_ELEMENTS);
            readSparse(frames, 0, 0);

            assertEquals(1L, store.getReadCount());
        }
    }

    /**
     * A file mapped in several sections gives the values of the elements at the ends of the sections.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenFileHasSeveralSections_readsValues() throws IOException {
        try (final var store = sectionStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            for (var frame = SPARSE_FRAMES - 1; frame >= 0; frame--) {
                readSparse(frames, frame, SPARSE_READ);
            }

            assertEquals(0L, store.getReadCount());
        }
    }

    /**
     * An interrupted thread still maps the file and stays interrupted.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenThreadIsInterrupted_mapsAndStaysInterrupted() throws IOException {
        try (final var store = sectionStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);
            final boolean interrupted;
            try {
                Thread.currentThread().interrupt();
                readSparse(frames, 0, SPARSE_READ);
            } finally {
                // also clears the interruption, which must not reach the rest of the tests
                interrupted = Thread.interrupted();
            }

            assertTrue(interrupted);
            readSparse(frames, 1, SPARSE_READ);
            assertEquals(0L, store.getReadCount());
        }
    }

    /**
     * An element beyond the end of the file cannot be read from the map, whether it is in the last section or after it.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenSparseElementIsBeyondEndOfFile_throwsUncheckedIOException() throws IOException {
        try (final var store = sectionStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var elementCount = SPARSE_FRAMES * SPARSE_ELEMENTS;
            final var frames = sparseFrames(store, 2 * elementCount);
            final var result = new float[COMPONENTS];
            // the first element after the end of the file is read from the second frame
            final var inLastSection = new int[] {SPARSE_ELEMENTS};
            final var afterLastSection = new int[] {elementCount};

            assertThrows(UncheckedIOException.class, () -> frames.read(1, inLastSection, null, result));
            assertThrows(UncheckedIOException.class, () -> frames.read(1, afterLastSection, null, result));
        }
    }

    /**
     * Pages are loaded when the file cannot be mapped, which is only tried once.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenFileCannotBeMapped_loadsPages() throws IOException {
        final var mapper = mock(VertexFrameStore.SectionMapper.class);
        when(mapper.map(any(), anyLong(), anyLong())).thenThrow(new IOException());
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE,
                VertexFrameStore.MAP_SECTION_SIZE, mapper)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            readSparse(frames, 0, SPARSE_READ);
            readSparse(frames, 1, SPARSE_READ);

            assertTrue(store.getReadCount() > 0L);
            verify(mapper).map(any(), anyLong(), anyLong());
        }
    }

    /**
     * A store without mapper never maps the file: pages are loaded.
     *
     * @throws IOException if the staging cannot be written.
     */
    @Test
    void copy_whenThereIsNoMapper_loadsPages() throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE,
                VertexFrameStore.MAP_SECTION_SIZE, null)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            readSparse(frames, 0, SPARSE_READ);

            assertTrue(store.getReadCount() > 0L);
        }
    }

    /**
     * A mapped file that cannot be read, because it has been truncated, is reported as an I/O error and not as the error
     * of the virtual machine.
     *
     * @throws IOException if the staging cannot be written or the file cannot be truncated.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void copy_whenMappedFileCannotBeRead_throwsUncheckedIOException() throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);
            readSparse(frames, 0, 0);
            try (final var file = new RandomAccessFile(store.getPath().toFile(), "rw")) {
                file.setLength(0L);
            }
            final var result = new float[COMPONENTS];
            final var elements = new int[] {PAGE_ELEMENTS};

            final var e = assertThrows(UncheckedIOException.class, () -> frames.read(1, elements, null, result));

            assertInstanceOf(InternalError.class, e.getCause().getCause());
        }
    }

    /**
     * Files are mapped in all operating systems but Windows, where a mapped file cannot be deleted.
     */
    @Test
    void mapperOf_whenOsIsWindows_returnsNull() {
        assertNull(VertexFrameStore.mapperOf("Windows 11"));
        assertNotNull(VertexFrameStore.mapperOf("Linux"));
        assertNotNull(VertexFrameStore.mapperOf("Mac OS X"));
    }

    /**
     * Elements that are visited without order, going back to earlier pages, have their values, both when they are read
     * from the map and from the cached pages.
     *
     * @param cachePages number of pages of the cache: one, so that sparse pages are read from the map, or enough to
     *                   hold two frames, so that pages are loaded.
     * @throws IOException if the staging cannot be written.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, TWO_FRAMES_PAGES})
    @DisabledOnOs(OS.WINDOWS)
    void copy_whenElementsGoBackToEarlierPages_readsValues(final int cachePages) throws IOException {
        try (final var store = new VertexFrameStore(writeSparse(), (long) cachePages * VertexFrameStore.PAGE_SIZE)) {
            final var frames = sparseFrames(store, SPARSE_ELEMENTS);

            for (var frame = 0; frame < SPARSE_FRAMES; frame++) {
                readSparse(frames, frame, UNSORTED_READ);
            }

            assertEquals(cachePages == 1, store.getReadCount() == 0L);
        }
    }

    /**
     * Closing after mapping truncates and deletes the file, and frames cannot be read afterwards.
     *
     * @throws IOException if the staging cannot be written or the link cannot be created.
     */
    @Test
    @DisabledOnOs(OS.WINDOWS)
    void close_whenFileIsMapped_truncatesAndDeletesFile() throws IOException {
        final var store = new VertexFrameStore(writeSparse(), VertexFrameStore.PAGE_SIZE);
        final var frames = sparseFrames(store, SPARSE_ELEMENTS);
        final var path = store.getPath();
        readSparse(frames, 0, 0);
        assertEquals(0L, store.getReadCount());
        final var link = Files.createLink(directory.resolve("link"), path);

        store.close();

        assertFalse(Files.exists(path));
        assertEquals(0L, Files.size(link));
        assertThrows(IllegalStateException.class, () -> readSparse(frames, 0, 0));
    }

    /**
     * Creates a store with a cache of one page that maps the file by sections of a given size.
     *
     * @param staging     staging with the frames.
     * @param sectionSize size of the sections.
     * @return the store.
     * @throws IOException if the file cannot be opened.
     */
    private static VertexFrameStore sectionStore(final ChunkStaging staging, final int sectionSize)
            throws IOException {
        return new VertexFrameStore(staging, VertexFrameStore.PAGE_SIZE, sectionSize,
                (channel, position, size) -> channel.map(FileChannel.MapMode.READ_ONLY, position, size));
    }

    /**
     * Writes a staging with frames of several pages.
     *
     * @return the staging.
     * @throws IOException if the file cannot be written.
     */
    private static ChunkStaging writeSparse() throws IOException {
        final var staging = new ChunkStaging();
        staging.begin();
        for (var i = 0; i < SPARSE_FRAMES * SPARSE_ELEMENTS; i++) {
            for (var c = 0; c < COMPONENTS; c++) {
                staging.putFloat(i);
            }
        }
        return staging;
    }

    /**
     * Creates the frames of a staging of {@link #writeSparse()}.
     *
     * @param store        store of the staging.
     * @param elementCount number of elements declared for each frame.
     * @return the frames.
     */
    private static StagedVertexFrames sparseFrames(final VertexFrameStore store, final int elementCount) {
        final var offsets = new long[SPARSE_FRAMES];
        for (var i = 0; i < SPARSE_FRAMES; i++) {
            offsets[i] = (long) i * SPARSE_ELEMENTS * VertexFrameStore.ELEMENT_BYTES;
        }
        return new StagedVertexFrames(store, elementCount, offsets);
    }

    /**
     * Reads some elements of a frame of a staging of {@link #writeSparse()} and checks their values.
     *
     * @param frames   frames.
     * @param frame    frame to be read.
     * @param elements elements to be read, sorted.
     */
    private static void readSparse(final StagedVertexFrames frames, final int frame, final int... elements) {
        final var expected = new float[elements.length * COMPONENTS];
        for (var i = 0; i < expected.length; i++) {
            expected[i] = (float) frame * SPARSE_ELEMENTS + elements[i / COMPONENTS];
        }
        final var result = new float[expected.length];

        frames.read(frame, elements, null, result);

        assertArrayEquals(expected, result);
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
