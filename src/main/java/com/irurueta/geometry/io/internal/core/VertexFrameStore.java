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

import java.io.EOFException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.MappedByteBuffer;
import java.nio.channels.ClosedByInterruptException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;

/**
 * Temporary file with the frames of the vertex animations that do not fit in the heap, and the cache of its pages that
 * is shared by all of them.
 * <p>
 * Frames are written to a {@link ChunkStaging}, which is handed over to this class. Each {@link StagedVertexFrames}
 * holds a reference to the store until it is closed, and the file is closed and deleted when the last one is released,
 * or by {@link #close()}, whatever happens first. A store without frames is only closed by {@link #close()}. The file
 * is also marked to be deleted when the virtual machine ends.
 * <p>
 * Pages have {@link #PAGE_SIZE} bytes, a multiple of the 12 bytes of an element, so no element is in two pages if
 * frames start at a multiple of 12. Page buffers are created when first needed, never more than the size of the cache
 * allows, and reused, replacing the least recently used one. Reading does not create objects once they exist, also when
 * a page is loaded: the file is read through a {@link FileChannel}, as reading a {@code RandomAccessFile} allocates
 * memory in each call. A channel is closed when the thread that reads it is interrupted, so it is then opened again and
 * the page is read, and the thread stays interrupted: an interrupted thread can still play. When the
 * cache can hold {@code n} whole frames of all the animations, with {@code n} of 3 or more, a miss also loads the page
 * of the same element of the next {@code min(4, n - 2)} frames of the animation, wrapping to the first one. Each
 * access to a page is synchronized, so the store can be used by several threads.
 * <p>
 * Loading a whole page to use a few of its elements makes the time of a frame grow with the square of its size when
 * elements are read in small groups and the cache does not hold the frames in use. So, when a page is not in the cache,
 * its elements are read from a memory map of the file if all of these are true: the cache does not hold two frames of
 * all the animations, a frame of the animation has more than {@link #PAGE_SIZE} bytes, and the elements that are going
 * to be read from the page are fewer than one in {@value #SPARSE_FACTOR} of those that the frame has in it. Such a read
 * does not load, replace or read ahead any page, and it is not counted as a page read. Otherwise the page is loaded.
 * <p>
 * The size of the cache is the largest amount of heap that is used for pages. The map is not in the heap: its pages
 * are read and released by the operating system. It is created by sections when the first such element is read, so a
 * cache that holds two frames, or frames of at most one page, never map the file. If the file cannot be mapped, pages
 * are loaded instead. A map cannot be released explicitly, and the space of a deleted file is not released while it
 * is mapped, so {@link #close()} truncates a mapped file before deleting it. In Windows a mapped file can be neither
 * truncated nor deleted until the map is garbage collected, which could leave it in the disk, so there the file is never
 * mapped and pages are always loaded.
 * <p>
 * This is a local type because no irurueta dependency has a page cache.
 */
public final class VertexFrameStore implements AutoCloseable {

    /**
     * Number of bytes of each page of the cache, which is the smallest size that a cache can have.
     */
    public static final int PAGE_SIZE = 65532;

    /**
     * Number of bytes of an element: its x, y and z.
     */
    static final int ELEMENT_BYTES = 3 * Float.BYTES;

    /**
     * A page is read from the map when fewer than one in this number of the elements that a frame has in it are read.
     */
    static final int SPARSE_FACTOR = 8;

    /**
     * Number of bytes of each section of the map: the largest multiple of {@link #PAGE_SIZE} up to 1 GB, so that no
     * page or element is in two sections.
     */
    static final int MAP_SECTION_SIZE = Integer.highestOneBit(Integer.MAX_VALUE) / PAGE_SIZE * PAGE_SIZE;

    /**
     * Largest number of frames that are read ahead.
     */
    private static final int MAX_READ_AHEAD = 4;

    /**
     * Number of whole frames that the cache must hold to read one ahead.
     */
    private static final int MIN_FRAMES_TO_READ_AHEAD = 3;

    /**
     * Number of frames of the capacity of the cache that are not used to read ahead.
     */
    private static final int FRAMES_IN_USE = 2;

    /**
     * Largest number of pages, so that the size of the hash table fits in an {@code int}.
     */
    private static final int MAX_PAGES = Integer.MIN_VALUE >>> 2;

    /**
     * Multiplier of the hash of page numbers (2^64 divided by the golden ratio).
     */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    /**
     * Mark of no slot, and of a slot without page.
     */
    private static final int NONE = -1;

    /**
     * Staging that owns the file.
     */
    private final ChunkStaging staging;

    /**
     * Path of the file.
     */
    private final Path path;

    /**
     * The file, open for reading. It is opened again if an interruption closes it.
     */
    private FileChannel file;

    /**
     * Size of the cache in bytes, rounded down to whole pages.
     */
    private final long capacity;

    /**
     * Number of bits of the index of a bucket of the hash table.
     */
    private final int hashBits;

    /**
     * First slot of each bucket of the hash table, or {@link #NONE}.
     */
    private final int[] buckets;

    /**
     * Buffer of each slot, or null if it has not been needed yet.
     */
    private final ByteBuffer[] buffers;

    /**
     * Page of each slot, or {@link #NONE}.
     */
    private final long[] slotPages;

    /**
     * Number of bytes of the page of each slot that the file has.
     */
    private final int[] lengths;

    /**
     * Next slot in the same bucket of the hash table, or {@link #NONE}.
     */
    private final int[] chain;

    /**
     * Slot that was used after each one, or {@link #NONE}.
     */
    private final int[] newer;

    /**
     * Slot that was used before each one, or {@link #NONE}.
     */
    private final int[] older;

    /**
     * Most recently used slot, or {@link #NONE}.
     */
    private int newest = NONE;

    /**
     * Least recently used slot, or {@link #NONE}.
     */
    private int oldest = NONE;

    /**
     * Maps the sections of the file.
     */
    private final SectionMapper mapper;

    /**
     * Number of bytes of each section of the map.
     */
    private final int sectionSize;

    /**
     * Map of each section of the file, or null if it has not been needed yet.
     */
    private final MappedByteBuffer[] sections;

    /**
     * Whether any section has been mapped.
     */
    private boolean mapped;

    /**
     * Whether the file must not be mapped, or mapping it has failed.
     */
    private boolean unmappable;

    /**
     * Number of slots that have a buffer.
     */
    private int slots;

    /**
     * Number of frames that hold a reference to this store.
     */
    private int references;

    /**
     * Sum of the sizes of one frame of each of the referencing frames.
     */
    private long frameBytes;

    /**
     * Number of pages read from the file.
     */
    private long readCount;

    /**
     * Whether the store has been closed.
     */
    private boolean closed;

    /**
     * Takes the ownership of a staging where the frames have been written. The staging is ended if it was still being
     * written, and it must not be used afterwards, unless this constructor fails.
     *
     * @param staging   staging with the frames.
     * @param cacheSize largest size of the cache in bytes, of at least {@link #PAGE_SIZE}.
     * @throws IOException              if the file cannot be ended or opened.
     * @throws IllegalArgumentException if the staging is null or has no file, or the cache is smaller than a page.
     */
    public VertexFrameStore(final ChunkStaging staging, final long cacheSize) throws IOException {
        this(staging, cacheSize, MAP_SECTION_SIZE, mapperOf(System.getProperty("os.name")));
    }

    /**
     * Takes the ownership of a staging like {@link #VertexFrameStore(ChunkStaging, long)}, mapping the file by sections
     * of a given size with a given mapper.
     *
     * @param staging     staging with the frames.
     * @param cacheSize   largest size of the cache in bytes, of at least {@link #PAGE_SIZE}.
     * @param sectionSize number of bytes of each section of the map, a positive multiple of {@link #PAGE_SIZE}.
     * @param mapper      maps the sections of the file, or null to never map it.
     * @throws IOException              if the file cannot be ended or opened.
     * @throws IllegalArgumentException if the staging is null or has no file, the cache is smaller than a page, or the
     *                                  size of the sections is wrong.
     */
    VertexFrameStore(final ChunkStaging staging, final long cacheSize, final int sectionSize,
                     final SectionMapper mapper) throws IOException {
        if (staging == null) {
            throw new IllegalArgumentException("staging must not be null");
        }
        if (cacheSize < PAGE_SIZE) {
            throw new IllegalArgumentException("the cache must have at least " + PAGE_SIZE + " bytes");
        }
        if (sectionSize <= 0 || sectionSize % PAGE_SIZE != 0) {
            throw new IllegalArgumentException("wrong size of the sections: " + sectionSize);
        }
        staging.end();
        path = staging.getPath();
        if (path == null) {
            throw new IllegalArgumentException("the staging has no file");
        }
        this.staging = staging;
        file = FileChannel.open(path, StandardOpenOption.READ);
        path.toFile().deleteOnExit();
        capacity = cacheSize / PAGE_SIZE * PAGE_SIZE;

        // no more slots than pages of the file are ever needed
        final var fileSize = file.size();
        final var filePages = (fileSize + PAGE_SIZE - 1) / PAGE_SIZE;
        this.sectionSize = sectionSize;
        this.mapper = mapper;
        unmappable = mapper == null;
        sections = new MappedByteBuffer[(int) ((fileSize + sectionSize - 1) / sectionSize)];
        final var maxSlots = (int) Math.max(1L, Math.min(MAX_PAGES, Math.min(cacheSize / PAGE_SIZE, filePages)));
        hashBits = Math.max(1, Integer.SIZE - Integer.numberOfLeadingZeros(maxSlots - 1));
        buckets = new int[1 << hashBits];
        Arrays.fill(buckets, NONE);
        buffers = new ByteBuffer[maxSlots];
        slotPages = new long[maxSlots];
        lengths = new int[maxSlots];
        chain = new int[maxSlots];
        newer = new int[maxSlots];
        older = new int[maxSlots];
    }

    /**
     * Closes and deletes the file, and releases the cache. Calling it more than once has no effect. Afterwards the
     * frames of this store cannot be read. A file that has been mapped is truncated before deleting it.
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        Arrays.fill(buffers, null);
        Arrays.fill(sections, null);
        try {
            file.close();
        } catch (final IOException ignored) {
            // best effort: the file is deleted anyway
        }
        if (mapped) {
            truncate();
        }
        staging.close();
    }

    /**
     * Gets the way to map files in an operating system.
     *
     * @param osName name of the operating system, as in the {@code os.name} property.
     * @return the mapper, or null in Windows, where a mapped file cannot be deleted.
     */
    static SectionMapper mapperOf(final String osName) {
        return osName.startsWith("Windows") ? null
                : (channel, position, size) -> channel.map(FileChannel.MapMode.READ_ONLY, position, size);
    }

    /**
     * Adds a reference of some frames.
     *
     * @param bytes size of one of those frames.
     * @throws IllegalStateException if the store is closed.
     */
    synchronized void retain(final long bytes) {
        checkOpen();
        references++;
        frameBytes += bytes;
    }

    /**
     * Removes a reference of some frames, and closes the store if it was the last one.
     *
     * @param bytes size of one of those frames, as given to {@link #retain(long)}.
     */
    synchronized void release(final long bytes) {
        references--;
        frameBytes -= bytes;
        if (references == 0) {
            close();
        }
    }

    /**
     * Copies the elements of a frame that are in the same page, starting at a position of the visiting order. They are
     * copied from the page in the cache, from the map of the file, or from the page once it is loaded.
     *
     * @param frameOffsets offset of each frame of the animation.
     * @param elementCount number of elements of each frame of the animation.
     * @param frame        frame to be read.
     * @param elements     elements to be read.
     * @param order        order in which elements are visited, or null to visit them as given.
     * @param from         first position of the order to be visited.
     * @param result       array where the values of {@code elements[i]} are stored at {@code 3 * i}.
     * @return the first position of the order that has not been copied.
     * @throws IllegalStateException if the store is closed.
     * @throws UncheckedIOException  if the file cannot be read or ends before an element.
     * @throws InternalError         if the map of the file cannot be read. The virtual machine can throw it when this
     *                               method returns, so it is the caller who has to catch it.
     */
    synchronized int copy(final long[] frameOffsets, final long elementCount, final int frame, final int[] elements,
                          final int[] order, final int from, final float[] result) {
        checkOpen();
        final var frameOffset = frameOffsets[frame];
        final var relative = (long) elements[order == null ? from : order[from]] * ELEMENT_BYTES;
        final var page = (frameOffset + relative) / PAGE_SIZE;
        final var pageStart = page * PAGE_SIZE;

        var slot = find(page);
        final var missed = slot == NONE;
        if (missed) {
            if (isSparse(elementCount, frameOffset, page, elements, order, from)) {
                final var index = pageStart / sectionSize;
                final var section = section(index);
                if (section != null) {
                    return copyMapped(section, frameOffset - index * sectionSize, pageStart - index * sectionSize,
                            elements, order, from, result);
                }
            }
            slot = load(page);
        } else {
            moveToNewest(slot);
        }

        // cached pages and the map have their own loops on purpose: the virtual machine compiles a loop that is shared
        // by both kinds of buffer into much slower code, for cached pages too
        // CPD-OFF
        final var buffer = buffers[slot];
        final var length = lengths[slot];
        var i = from;
        var position = order == null ? i : order[i];
        var offset = frameOffset + relative;
        do {
            final var index = (int) (offset - pageStart);
            if (index + ELEMENT_BYTES > length) {
                throw endOfFile();
            }
            final var target = position * (ELEMENT_BYTES / Float.BYTES);
            result[target] = buffer.getFloat(index);
            result[target + 1] = buffer.getFloat(index + Float.BYTES);
            result[target + 2] = buffer.getFloat(index + 2 * Float.BYTES);
            i++;
            if (i == elements.length) {
                break;
            }
            position = order == null ? i : order[i];
            offset = frameOffset + (long) elements[position] * ELEMENT_BYTES;
        } while (offset / PAGE_SIZE == page);
        // CPD-ON

        if (missed) {
            readAhead(frameOffsets, frame, relative);
        }
        return i;
    }

    /**
     * Gets the number of pages read from the file.
     *
     * @return number of pages read.
     */
    synchronized long getReadCount() {
        return readCount;
    }

    /**
     * Gets the memory of the buffers of the cache.
     *
     * @return number of bytes allocated, 0 once closed.
     */
    synchronized long getAllocatedBytes() {
        return closed ? 0L : (long) slots * PAGE_SIZE;
    }

    /**
     * Gets the file.
     *
     * @return path of the file, or null if it has been deleted.
     */
    synchronized Path getPath() {
        return staging.getPath();
    }

    /**
     * Checks that the store has not been closed.
     *
     * @throws IllegalStateException if it has.
     */
    private void checkOpen() {
        if (closed) {
            throw new IllegalStateException("vertex frames are closed");
        }
    }

    /**
     * Decides whether the elements of a page that is not in the cache are read from the map of the file.
     *
     * @param elementCount number of elements of each frame of the animation.
     * @param frameOffset  offset of the frame being read.
     * @param page         page of the element at the first position to be visited.
     * @param elements     elements to be read.
     * @param order        positions of the elements sorted by element, or null to visit them as given.
     * @param from         first position of the order to be visited.
     * @return true if the map must be used, false if the page must be loaded.
     */
    private boolean isSparse(final long elementCount, final long frameOffset, final long page, final int[] elements,
                             final int[] order, final int from) {
        final var frameSize = elementCount * ELEMENT_BYTES;
        // the cache does not hold two frames when half of it is smaller than one
        if (unmappable || capacity / FRAMES_IN_USE >= frameBytes || frameSize <= PAGE_SIZE) {
            return false;
        }
        final var pageStart = page * PAGE_SIZE;
        // the first and last pages of a frame are shared with other data
        final var inPage = (Math.min(frameOffset + frameSize, pageStart + PAGE_SIZE)
                - Math.max(frameOffset, pageStart)) / ELEMENT_BYTES;
        if (order != null) {
            // elements are visited sorted, so the run reaches the threshold if the element that would complete it is
            // in the page: counting the ones before it would make reading dense pages measurably slower
            final var last = from + (inPage + SPARSE_FACTOR - 1) / SPARSE_FACTOR - 1;
            if (last >= elements.length) {
                return true;
            }
            final var offset = frameOffset + (long) elements[order[(int) last]] * ELEMENT_BYTES;
            return Long.compareUnsigned(offset - pageStart, PAGE_SIZE) >= 0;
        }
        // the run is only counted until it is known not to be sparse
        var i = from + 1;
        while ((long) (i - from) * SPARSE_FACTOR < inPage && i < elements.length
                && (frameOffset + (long) elements[i] * ELEMENT_BYTES) / PAGE_SIZE == page) {
            i++;
        }
        return (long) (i - from) * SPARSE_FACTOR < inPage;
    }

    /**
     * Copies from the map the elements that are in the same page as the one at the first position to be visited.
     *
     * @param section    section of the map that has that page.
     * @param frameStart position of the frame relative to the start of the section, which may be negative.
     * @param pageStart  position of the page relative to the start of the section.
     * @param elements   elements to be read.
     * @param order      order in which elements are visited, or null to visit them as given.
     * @param from       first position of the order to be visited.
     * @param result     array where the values of {@code elements[i]} are stored at {@code 3 * i}.
     * @return the first position of the order that has not been copied.
     * @throws UncheckedIOException if the section ends before an element.
     */
    private static int copyMapped(final ByteBuffer section, final long frameStart, final long pageStart,
                                  final int[] elements, final int[] order, final int from, final float[] result) {
        // CPD-OFF: see the loop of the cached pages in copy
        final var limit = section.capacity();
        var i = from;
        var position = order == null ? i : order[i];
        var offset = frameStart + (long) elements[position] * ELEMENT_BYTES;
        do {
            if (offset + ELEMENT_BYTES > limit) {
                throw endOfFile();
            }
            final var index = (int) offset;
            final var target = position * (ELEMENT_BYTES / Float.BYTES);
            result[target] = section.getFloat(index);
            result[target + 1] = section.getFloat(index + Float.BYTES);
            result[target + 2] = section.getFloat(index + 2 * Float.BYTES);
            i++;
            if (i == elements.length) {
                break;
            }
            position = order == null ? i : order[i];
            offset = frameStart + (long) elements[position] * ELEMENT_BYTES;
        } while (Long.compareUnsigned(offset - pageStart, PAGE_SIZE) < 0);
        return i;
        // CPD-ON
    }

    /**
     * Gets a section of the map, mapping it if needed.
     *
     * @param index index of the section.
     * @return the section, or null if the file cannot be mapped.
     * @throws UncheckedIOException if the section is beyond the end of the file.
     */
    private MappedByteBuffer section(final long index) {
        if (index >= sections.length) {
            throw endOfFile();
        }
        final var i = (int) index;
        if (sections[i] == null) {
            try {
                sections[i] = map(index * sectionSize);
                mapped = true;
            } catch (final IOException e) {
                // mapping is only an optimisation: pages are loaded from now on
                unmappable = true;
            }
        }
        return sections[i];
    }

    /**
     * Maps a section of the file, up to its end. If the thread is interrupted, which closes the channel, the file is
     * opened again and the section is mapped, and the thread is left interrupted.
     *
     * @param position position of the section in the file.
     * @return the map of the section, in little-endian.
     * @throws IOException if the file cannot be mapped or opened again.
     */
    private MappedByteBuffer map(final long position) throws IOException {
        var interrupted = false;
        try {
            while (true) {
                try {
                    final var size = Math.max(0L, Math.min(sectionSize, file.size() - position));
                    final var section = mapper.map(file, position, size);
                    section.order(ByteOrder.LITTLE_ENDIAN);
                    return section;
                } catch (final ClosedByInterruptException e) {
                    interrupted |= reopen();
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Truncates the file. The space of a deleted file is not released while it is mapped, and a map cannot be released
     * explicitly, but truncating the file releases it. It is safe because every read is synchronized and checks first
     * that the store is not closed, so the map is not accessed anymore.
     */
    private void truncate() {
        // a RandomAccessFile also truncates in an interrupted thread
        try (var randomAccessFile = new RandomAccessFile(path.toFile(), "rw")) {
            randomAccessFile.setLength(0L);
        } catch (final IOException ignored) {
            // best effort: the file is deleted anyway
        }
    }

    /**
     * Creates the exception of a file that ends before an element.
     *
     * @return the exception.
     */
    private static UncheckedIOException endOfFile() {
        return new UncheckedIOException(new EOFException("Unexpected end of the file of vertex frames"));
    }

    /**
     * Loads the pages of an element of the frames that follow one, if the cache is large enough for that.
     *
     * @param frameOffsets offset of each frame of the animation.
     * @param frame        frame that has been read.
     * @param relative     position of the element inside a frame.
     */
    private void readAhead(final long[] frameOffsets, final int frame, final long relative) {
        // frames without elements have no size, and they are never read
        final var wholeFrames = capacity / Math.max(1L, frameBytes);
        if (wholeFrames < MIN_FRAMES_TO_READ_AHEAD) {
            return;
        }
        final var count = (int) Math.min(Math.min(MAX_READ_AHEAD, wholeFrames - FRAMES_IN_USE),
                frameOffsets.length - 1L);
        for (var i = 1; i <= count; i++) {
            final var next = (int) (((long) frame + i) % frameOffsets.length);
            final var page = (frameOffsets[next] + relative) / PAGE_SIZE;
            if (find(page) == NONE) {
                load(page);
            }
        }
    }

    /**
     * Finds the slot of a page.
     *
     * @param page number of the page.
     * @return the slot, or {@link #NONE}.
     */
    private int find(final long page) {
        var slot = buckets[bucket(page)];
        while (slot != NONE && slotPages[slot] != page) {
            slot = chain[slot];
        }
        return slot;
    }

    /**
     * Reads a page that is not in the cache into a new slot, or into the least recently used one.
     *
     * @param page number of the page.
     * @return the slot, which becomes the most recently used one.
     * @throws UncheckedIOException if the file cannot be read.
     */
    private int load(final long page) {
        final int slot;
        if (slots < buffers.length) {
            buffers[slots] = ByteBuffer.allocate(PAGE_SIZE).order(ByteOrder.LITTLE_ENDIAN);
            slot = slots++;
            slotPages[slot] = NONE;
            addAsNewest(slot);
        } else {
            slot = oldest;
            evict(slot);
            moveToNewest(slot);
        }

        // the slot has no page until it has been read, so a failure leaves nothing wrong in the cache
        final int length;
        try {
            length = readPage(page * PAGE_SIZE, buffers[slot]);
        } catch (final IOException e) {
            throw new UncheckedIOException(e);
        }
        readCount++;
        lengths[slot] = length;
        slotPages[slot] = page;
        final var bucket = bucket(page);
        chain[slot] = buckets[bucket];
        buckets[bucket] = slot;
        return slot;
    }

    /**
     * Reads a page of the file without creating objects. If the thread is interrupted, which closes the channel, the
     * file is opened again and the page is read, and the thread is left interrupted.
     *
     * @param position position of the page in the file.
     * @param buffer   buffer of the page.
     * @return number of bytes read, which is less than a page at the end of the file.
     * @throws IOException if the file cannot be read or opened again.
     */
    private int readPage(final long position, final ByteBuffer buffer) throws IOException {
        var interrupted = false;
        try {
            while (true) {
                try {
                    buffer.clear();
                    while (buffer.hasRemaining()) {
                        if (file.read(buffer, position + buffer.position()) < 0) {
                            break;
                        }
                    }
                    return buffer.position();
                } catch (final ClosedByInterruptException e) {
                    interrupted |= reopen();
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Opens the file again after an interruption has closed its channel. The interruption is cleared, as it would close
     * the new channel too, and the caller must restore it.
     *
     * @return true if the thread was interrupted.
     * @throws IOException if the file cannot be opened, in which case the thread is left interrupted.
     */
    private boolean reopen() throws IOException {
        final var interrupted = Thread.interrupted();
        try {
            file = FileChannel.open(path, StandardOpenOption.READ);
        } catch (final IOException e) {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            throw e;
        }
        return interrupted;
    }

    /**
     * Removes the page of a slot from the hash table.
     *
     * @param slot the slot.
     */
    private void evict(final int slot) {
        final var page = slotPages[slot];
        if (page == NONE) {
            return;
        }
        final var bucket = bucket(page);
        if (buckets[bucket] == slot) {
            buckets[bucket] = chain[slot];
        } else {
            var previous = buckets[bucket];
            while (chain[previous] != slot) {
                previous = chain[previous];
            }
            chain[previous] = chain[slot];
        }
        slotPages[slot] = NONE;
    }

    /**
     * Gets the bucket of a page in the hash table.
     *
     * @param page number of the page.
     * @return index of the bucket.
     */
    private int bucket(final long page) {
        return (int) (page * HASH_MULTIPLIER >>> (Long.SIZE - hashBits));
    }

    /**
     * Makes a slot of the list of use the most recently used one.
     *
     * @param slot the slot.
     */
    private void moveToNewest(final int slot) {
        if (slot == newest) {
            return;
        }
        // it is not the newest one, so there is a newer slot
        older[newer[slot]] = older[slot];
        if (slot == oldest) {
            oldest = newer[slot];
        } else {
            newer[older[slot]] = newer[slot];
        }
        addAsNewest(slot);
    }

    /**
     * Puts a slot that is not in the list of use at its most recently used end.
     *
     * @param slot the slot.
     */
    private void addAsNewest(final int slot) {
        older[slot] = newest;
        newer[slot] = NONE;
        if (newest == NONE) {
            oldest = slot;
        } else {
            newer[newest] = slot;
        }
        newest = slot;
    }

    /**
     * Maps part of a file for reading. It is only replaced by tests.
     */
    @FunctionalInterface
    interface SectionMapper {

        /**
         * Maps part of a file.
         *
         * @param channel  the file.
         * @param position position of the part.
         * @param size     number of bytes of the part.
         * @return the map.
         * @throws IOException if the file cannot be mapped.
         */
        MappedByteBuffer map(FileChannel channel, long position, long size) throws IOException;
    }
}
