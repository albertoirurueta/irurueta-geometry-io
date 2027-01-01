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
package com.irurueta.geometry.io;

/**
 * Values of the frames of a {@link VertexAnimation}: the positions, or the normals, of the elements of a mesh at each
 * frame. An element is a point of the mesh, or a normal, and each frame has the x, y and z of all of them.
 * <p>
 * Implementations hold the frames in the heap or read them from somewhere else, such as a file. Applications can
 * provide their own. A {@link Scene} can be shared by several threads, so {@link #read(int, int[], int[], float[])}
 * must be safe for several threads. Implementations must not keep or change the arrays that are given to it.
 */
public interface VertexFrames extends AutoCloseable {

    /**
     * Gets the number of frames.
     *
     * @return number of frames.
     */
    int getFrameCount();

    /**
     * Gets the number of elements of each frame, which are points or normals. It can exceed the length of an array.
     *
     * @return number of elements.
     */
    long getElementCount();

    /**
     * Indicates whether the frames are held in the heap.
     *
     * @return true if reading them does not need any input, false otherwise.
     */
    boolean isInMemory();

    /**
     * Reads some elements of a frame. The x, y and z of {@code elements[i]} are stored at {@code 3 * i} of the result.
     * The same element can be asked for more than once.
     *
     * @param frame    index of the frame, from 0 to {@link #getFrameCount()} - 1.
     * @param elements indices of the elements to read, each one from 0 to {@link #getElementCount()} - 1.
     * @param order    positions of {@code elements} sorted by their element, so that
     *                 {@code elements[order[0]] <= elements[order[1]]} and so on, which implementations can use to
     *                 read forwards. It is null if it is not known.
     * @param result   array where the values are stored, with at least {@code 3 * elements.length} values.
     * @throws IllegalArgumentException      if the frame or an element does not exist, or the result is too short.
     * @throws IllegalStateException         if these frames have been closed.
     * @throws java.io.UncheckedIOException if the frames cannot be read.
     */
    void read(int frame, int[] elements, int[] order, float[] result);

    /**
     * Releases the frames. Calling it more than once has no effect. Afterwards
     * {@link #read(int, int[], int[], float[])} fails with {@link IllegalStateException}.
     */
    @Override
    void close();
}
