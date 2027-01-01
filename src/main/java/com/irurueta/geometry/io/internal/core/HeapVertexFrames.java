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

/**
 * Frames of a vertex animation that are held in the heap, one array of {@code float} for each frame with the x, y and
 * z of every element.
 * <p>
 * Reading does not allocate memory and is safe for several threads. The arrays are kept by reference and must not be
 * changed.
 */
public final class HeapVertexFrames implements VertexFrames {

    /**
     * Number of values of each element.
     */
    private static final int COMPONENTS = 3;

    /**
     * Number of frames.
     */
    private final int frameCount;

    /**
     * Number of elements of each frame.
     */
    private final int elementCount;

    /**
     * Values of each frame, or null once closed.
     */
    private volatile float[][] frames;

    /**
     * Constructor.
     *
     * @param frames values of each frame, with the x, y and z of each element. The outer array is copied, and the ones
     *               of each frame are kept by reference.
     * @throws IllegalArgumentException if there are no frames, a frame is null, their lengths differ, or their length
     *                                  is not a multiple of 3.
     */
    public HeapVertexFrames(final float[][] frames) {
        if (frames == null || frames.length == 0) {
            throw new IllegalArgumentException("there must be at least one frame");
        }
        final var copy = frames.clone();
        for (final var values : copy) {
            if (values == null || values.length != copy[0].length || values.length % COMPONENTS != 0) {
                throw new IllegalArgumentException("all frames must have the x, y and z of the same elements");
            }
        }
        this.frames = copy;
        frameCount = copy.length;
        elementCount = copy[0].length / COMPONENTS;
    }

    @Override
    public int getFrameCount() {
        return frameCount;
    }

    @Override
    public long getElementCount() {
        return elementCount;
    }

    @Override
    public boolean isInMemory() {
        return true;
    }

    @Override
    public void read(final int frame, final int[] elements, final int[] order, final float[] result) {
        final var current = frames;
        if (current == null) {
            throw new IllegalStateException("frames are closed");
        }
        if (frame < 0 || frame >= frameCount) {
            throw new IllegalArgumentException("there is no frame " + frame);
        }
        if (elements == null || result == null || result.length / COMPONENTS < elements.length) {
            throw new IllegalArgumentException("elements and a result with room for them are needed");
        }
        final var values = current[frame];
        for (var i = 0; i < elements.length; i++) {
            final var element = elements[i];
            if (element < 0 || element >= elementCount) {
                throw new IllegalArgumentException("there is no element " + element);
            }
            System.arraycopy(values, element * COMPONENTS, result, i * COMPONENTS, COMPONENTS);
        }
    }

    @Override
    public void close() {
        frames = null;
    }
}
