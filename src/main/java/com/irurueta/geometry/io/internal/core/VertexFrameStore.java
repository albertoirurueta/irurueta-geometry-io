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
import java.io.UncheckedIOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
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
        if (staging == null) {
            throw new IllegalArgumentException("staging must not be null");
        }
        if (cacheSize < PAGE_SIZE) {
            throw new IllegalArgumentException("the cache must have at least " + PAGE_SIZE + " bytes");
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
        final var filePages = (file.size() + PAGE_SIZE - 1) / PAGE_SIZE;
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
     * frames of this store cannot be read.
     */
    @Override
    public synchronized void close() {
        if (closed) {
            return;
        }
        closed = true;
        Arrays.fill(buffers, null);
        try {
            file.close();
        } catch (final IOException ignored) {
            // best effort: the file is deleted anyway
        }
        staging.close();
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
     * Copies the elements of a frame that are in the same page, starting at a position of the visiting order.
     *
     * @param frameOffsets offset of each frame of the animation.
     * @param frame        frame to be read.
     * @param elements     elements to be read.
     * @param order        order in which elements are visited, or null to visit them as given.
     * @param from         first position of the order to be visited.
     * @param result       array where the values of {@code elements[i]} are stored at {@code 3 * i}.
     * @return the first position of the order that has not been copied.
     * @throws IllegalStateException if the store is closed.
     * @throws UncheckedIOException  if the file cannot be read or ends before an element.
     */
    synchronized int copy(final long[] frameOffsets, final int frame, final int[] elements, final int[] order,
                          final int from, final float[] result) {
        checkOpen();
        final var frameOffset = frameOffsets[frame];
        var i = from;
        var position = order == null ? i : order[i];
        var offset = frameOffset + (long) elements[position] * ELEMENT_BYTES;
        final var page = offset / PAGE_SIZE;
        final var pageStart = page * PAGE_SIZE;
        final var relative = offset - frameOffset;

        var slot = find(page);
        final var missed = slot == NONE;
        if (missed) {
            slot = load(page);
        } else {
            moveToNewest(slot);
        }
        final var buffer = buffers[slot];
        final var length = lengths[slot];
        do {
            final var index = (int) (offset - pageStart);
            if (index + ELEMENT_BYTES > length) {
                throw new UncheckedIOException(new EOFException("Unexpected end of the file of vertex frames"));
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
                    // clears the interruption, which would close the new channel too
                    interrupted |= Thread.interrupted();
                    file = FileChannel.open(path, StandardOpenOption.READ);
                }
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
        }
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
}
