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

import com.irurueta.geometry.io.VertexFrames;
import java.io.IOException;
import java.io.UncheckedIOException;

/**
 * Frames of a vertex animation that are in the file of a {@link VertexFrameStore}, read through its cache or, when only
 * a few elements of a page are needed and the cache does not hold two frames, through a memory map of the file. Each
 * frame is an offset of the file, where the x, y and z of every element are stored as little-endian
 * {@code float} values.
 * <p>
 * Elements are visited in the order that is given, so that the elements of each page of the file are read together, and
 * the page is loaded at most once for each frame that is read, even if the cache is smaller than the frame. The heap
 * used is never larger than the cache, as the map is not in the heap. Reading does not allocate memory once the pages
 * of the cache and the sections of the map have been created, and it is safe for several threads.
 * <p>
 * Closing these frames releases its reference to the store, which deletes its file when all its frames are closed.
 */
public final class StagedVertexFrames implements VertexFrames {

    /**
     * Number of values of each element.
     */
    private static final int COMPONENTS = 3;

    /**
     * Store that has the frames.
     */
    private final VertexFrameStore store;

    /**
     * Number of elements of each frame.
     */
    private final long elementCount;

    /**
     * Offset of each frame in the file of the store.
     */
    private final long[] frameOffsets;

    /**
     * Whether these frames have been closed.
     */
    private volatile boolean closed;

    /**
     * Constructor. The new instance holds a reference to the store until it is closed.
     *
     * @param store        store with the file that has the frames.
     * @param elementCount number of elements of each frame.
     * @param frameOffsets offset in bytes of each frame in the file, which must be multiples of 12. It is copied.
     * @throws IllegalArgumentException if the store is null, the number of elements is negative or too large, there
     *                                  are no frames, or an offset is negative or not a multiple of 12.
     * @throws IllegalStateException    if the store is closed.
     */
    public StagedVertexFrames(final VertexFrameStore store, final long elementCount, final long[] frameOffsets) {
        if (store == null) {
            throw new IllegalArgumentException("store must not be null");
        }
        if (elementCount < 0 || elementCount > Long.MAX_VALUE / VertexFrameStore.ELEMENT_BYTES) {
            throw new IllegalArgumentException("wrong number of elements: " + elementCount);
        }
        if (frameOffsets == null || frameOffsets.length == 0) {
            throw new IllegalArgumentException("there must be at least one frame");
        }
        final var copy = frameOffsets.clone();
        for (final var offset : copy) {
            if (offset < 0 || offset % VertexFrameStore.ELEMENT_BYTES != 0) {
                throw new IllegalArgumentException("wrong offset of a frame: " + offset);
            }
        }
        this.store = store;
        this.elementCount = elementCount;
        this.frameOffsets = copy;
        store.retain(getFrameBytes());
    }

    @Override
    public int getFrameCount() {
        return frameOffsets.length;
    }

    @Override
    public long getElementCount() {
        return elementCount;
    }

    @Override
    public boolean isInMemory() {
        return false;
    }

    @Override
    public void read(final int frame, final int[] elements, final int[] order, final float[] result) {
        if (closed) {
            throw new IllegalStateException("frames are closed");
        }
        if (frame < 0 || frame >= frameOffsets.length) {
            throw new IllegalArgumentException("there is no frame " + frame);
        }
        if (elements == null || result == null || result.length / COMPONENTS < elements.length) {
            throw new IllegalArgumentException("elements and a result with room for them are needed");
        }
        if (order != null && order.length != elements.length) {
            throw new IllegalArgumentException("order must have one position for each element");
        }
        for (final var element : elements) {
            if (element < 0 || element >= elementCount) {
                throw new IllegalArgumentException("there is no element " + element);
            }
        }
        try {
            var from = 0;
            while (from < elements.length) {
                from = store.copy(frameOffsets, elementCount, frame, elements, order, from, result);
            }
        } catch (final InternalError e) {
            // this is how the virtual machine reports that a mapped file cannot be read. It can do it after the read,
            // when the method of the store returns, so catching it there is not enough
            throw new UncheckedIOException(new IOException("Cannot read the file of vertex frames", e));
        }
    }

    @Override
    public synchronized void close() {
        if (!closed) {
            closed = true;
            store.release(getFrameBytes());
        }
    }

    /**
     * Gets the size of each frame.
     *
     * @return size in bytes.
     */
    private long getFrameBytes() {
        return elementCount * VertexFrameStore.ELEMENT_BYTES;
    }
}
