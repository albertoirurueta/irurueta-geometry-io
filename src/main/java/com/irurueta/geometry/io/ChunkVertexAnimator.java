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

import com.irurueta.geometry.GeometryInterpolator;
import com.irurueta.geometry.Transform4x4;

/**
 * Computes on the CPU the positions and normals that the vertices of a {@link DataChunk} with a vertex animation
 * ({@link VertexAnimationBinding}) have at a time.
 * <p>
 * Times are in seconds. A time before the first frame gives the first frame, and a time after the last one gives the
 * last frame. Between two frames, {@link AnimationChannel.Interpolation#LINEAR} interpolates them and
 * {@link AnimationChannel.Interpolation#STEP} holds the first one. Positions and normals have their own frames and
 * times. The values of a frame are given as they are, without normalising its normals, while normals interpolated
 * between two frames are normalised, unless their length is 0.
 * <p>
 * Positions or normals that are not animated are copied from the chunk, and a chunk without a vertex animation gives
 * a copy of its data. The results are in the space of the mesh, as the data of the chunk, so the matrix of the node of
 * the chunk still has to be applied. The bounding box of the chunk is not that of an animated shape.
 * <p>
 * Positions are interpolated with {@link GeometryInterpolator}, which computes in double precision and rounds once, so
 * that frames held in the heap or read from a file give identical results. Normals are not, because it would round
 * them to float before they are normalised.
 * <p>
 * The only memory that {@link #animate} allocates, except to report an error, is a buffer kept by the instance that
 * only grows, when a chunk has more vertices than any chunk before. The frames that {@link USDZReader} gives allocate
 * nothing when they are read, in the heap or from disk, apart from the pages of the cache of those on disk and the
 * memory map of their file, which are created once. Other implementations of {@link VertexFrames} can allocate memory
 * of their own.
 * <p>
 * Instances are not safe for several threads: use one instance for each thread. The chunk and the scene can be shared
 * by all of them.
 */
public final class ChunkVertexAnimator {

    /**
     * Number of values of a position or a normal.
     */
    private static final int VECTOR_LENGTH = Transform4x4.VECTOR_LENGTH;

    /**
     * Interpolation between frames.
     */
    private AnimationChannel.Interpolation interpolation = AnimationChannel.Interpolation.LINEAR;

    /**
     * Values of one frame for the vertices of a chunk. It can be longer than needed.
     */
    private float[] buffer = new float[0];

    /**
     * Index of the frame found by the last call to {@link #locate}.
     */
    private int frame;

    /**
     * Interpolation factor between {@link #frame} and the next one, found by the last call to {@link #locate}. It is 0
     * if only {@link #frame} has to be read.
     */
    private double factor;

    /**
     * Creates an animator with linear interpolation.
     */
    public ChunkVertexAnimator() {
    }

    /**
     * Sets how values between two frames are obtained. It is {@link AnimationChannel.Interpolation#LINEAR} by default.
     *
     * @param interpolation {@link AnimationChannel.Interpolation#LINEAR} or {@link AnimationChannel.Interpolation#STEP}.
     * @throws IllegalArgumentException if the interpolation is null or any other one.
     */
    public void setInterpolation(final AnimationChannel.Interpolation interpolation) {
        if (interpolation != AnimationChannel.Interpolation.LINEAR
                && interpolation != AnimationChannel.Interpolation.STEP) {
            throw new IllegalArgumentException("interpolation must be LINEAR or STEP");
        }
        this.interpolation = interpolation;
    }

    /**
     * Computes the positions, and optionally the normals, that the vertices of a chunk have at a time.
     * <p>
     * The chunk is not changed, unless its own arrays are given as destination, which is only advisable if the caller
     * accepts losing its data. In that case the offset must be 0. Otherwise destinations must not overlap the arrays
     * of the chunk, nor each other.
     *
     * @param chunk           chunk with positions.
     * @param time            time in seconds.
     * @param positions       array where the (x, y, z) positions of all the vertices are stored consecutively.
     * @param positionsOffset position of the first value in the array of positions.
     * @param normals         array where the (x, y, z) normals of all the vertices are stored consecutively, or null to
     *                        not compute them.
     * @param normalsOffset   position of the first value in the array of normals. Ignored if normals is null.
     * @throws IllegalArgumentException     if the chunk is null or has no positions; the time is not a number; the
     *                                      binding of the chunk does not have one element for each vertex; normals
     *                                      are requested, are not animated and the chunk does not have one for each
     *                                      vertex; or a destination array is null (positions) or too short. Nothing is
     *                                      written in that case.
     * @throws IllegalStateException        if the vertex animation has been closed, as when its scene is closed.
     * @throws java.io.UncheckedIOException if the frames cannot be read. Destinations can be partially written.
     */
    public void animate(final DataChunk chunk, final double time, final float[] positions, final int positionsOffset,
                        final float[] normals, final int normalsOffset) {
        if (chunk == null) {
            throw new IllegalArgumentException("chunk must not be null");
        }
        final var coords = chunk.getVerticesCoordinatesData();
        if (coords == null) {
            throw new IllegalArgumentException("chunk must have positions");
        }
        if (Double.isNaN(time)) {
            throw new IllegalArgumentException("time must be a number");
        }
        final var vertexCount = coords.length / VECTOR_LENGTH;
        final var length = vertexCount * VECTOR_LENGTH;
        final var binding = chunk.getVertexAnimation();
        final var positionElements = binding == null ? null : binding.getPositionElements();
        final var normalElements = binding == null ? null : binding.getNormalElements();
        checkElements(positionElements, vertexCount);
        checkElements(normalElements, vertexCount);
        ScenePose.checkResult(positions, positionsOffset, length);
        final var chunkNormals = chunk.getNormalsData();
        if (normals != null) {
            if (normalElements == null && (chunkNormals == null || chunkNormals.length < length)) {
                throw new IllegalArgumentException("chunk must have a normal for each vertex");
            }
            ScenePose.checkResult(normals, normalsOffset, length);
        }

        if (buffer.length < length && (positionElements != null || normals != null && normalElements != null)) {
            buffer = new float[length];
        }
        // what is animated goes first, so that nothing is written if the animation has been closed
        if (positionElements != null) {
            animatePositions(binding, time, positions, positionsOffset, length);
        }
        if (normals != null) {
            if (normalElements != null) {
                animateNormals(binding, time, normals, normalsOffset, length);
            } else {
                System.arraycopy(chunkNormals, 0, normals, normalsOffset, length);
            }
        }
        if (positionElements == null) {
            System.arraycopy(coords, 0, positions, positionsOffset, length);
        }
    }

    /**
     * Writes the animated positions of the vertices of a chunk.
     *
     * @param binding binding with animated positions.
     * @param time    time in seconds.
     * @param result  array of positions.
     * @param offset  position of the first value in the array.
     * @param length  number of values to write.
     */
    private void animatePositions(final VertexAnimationBinding binding, final double time, final float[] result,
                                  final int offset, final int length) {
        final var animation = binding.getAnimation();
        final var frames = animation.getPositionFrames();
        final var elements = binding.getPositionElements();
        final var order = binding.getPositionOrder();

        locate(animation, false, time);

        frames.read(frame, elements, order, buffer);
        System.arraycopy(buffer, 0, result, offset, length);
        if (factor > 0.0) {
            frames.read(frame + 1, elements, order, buffer);
            GeometryInterpolator.interpolate(result, offset, buffer, 0, length, factor, result, offset);
        }
    }

    /**
     * Writes the animated normals of the vertices of a chunk.
     *
     * @param binding binding with animated normals.
     * @param time    time in seconds.
     * @param result  array of normals.
     * @param offset  position of the first value in the array.
     * @param length  number of values to write.
     */
    private void animateNormals(final VertexAnimationBinding binding, final double time, final float[] result,
                                final int offset, final int length) {
        final var animation = binding.getAnimation();
        final var frames = animation.getNormalFrames();
        final var elements = binding.getNormalElements();
        final var order = binding.getNormalOrder();

        locate(animation, true, time);

        frames.read(frame, elements, order, buffer);
        System.arraycopy(buffer, 0, result, offset, length);
        if (factor > 0.0) {
            frames.read(frame + 1, elements, order, buffer);
            blendNormals(result, offset, length);
        }
    }

    /**
     * Finds the frames of a time, and stores them in {@link #frame} and {@link #factor}.
     *
     * @param animation vertex animation.
     * @param normals   true to search the frames of the normals, false for those of the positions.
     * @param time      time in seconds, which is a number.
     */
    private void locate(final VertexAnimation animation, final boolean normals, final double time) {
        final var count = normals ? animation.getNormalFrameCount() : animation.getPositionFrameCount();

        // index of the first frame after the time
        var low = 0;
        var high = count;
        while (low < high) {
            final var middle = (low + high) >>> 1;
            if (getTime(animation, normals, middle) <= time) {
                low = middle + 1;
            } else {
                high = middle;
            }
        }
        frame = Math.max(low - 1, 0);
        factor = 0.0;
        if (interpolation == AnimationChannel.Interpolation.LINEAR && low > 0 && low < count) {
            final var start = getTime(animation, normals, frame);
            factor = (time - start) / (getTime(animation, normals, low) - start);
        }
    }

    /**
     * Interpolates the normals of a frame, stored in the result, with those of the next one, stored in
     * {@link #buffer}, and normalises them.
     *
     * @param result array of normals.
     * @param offset position of the first value in the array.
     * @param length number of values.
     */
    private void blendNormals(final float[] result, final int offset, final int length) {
        final var complement = 1.0 - factor;
        for (var i = 0; i < length; i += VECTOR_LENGTH) {
            final var position = offset + i;
            var x = complement * result[position] + factor * buffer[i];
            var y = complement * result[position + 1] + factor * buffer[i + 1];
            var z = complement * result[position + 2] + factor * buffer[i + 2];
            final var norm = Math.sqrt(x * x + y * y + z * z);
            if (norm > 0.0) {
                x /= norm;
                y /= norm;
                z /= norm;
            }
            result[position] = (float) x;
            result[position + 1] = (float) y;
            result[position + 2] = (float) z;
        }
    }

    /**
     * Gets the time of a frame of the positions or the normals.
     *
     * @param animation vertex animation.
     * @param normals   true for the times of the normals, false for those of the positions.
     * @param index     index of the frame.
     * @return time in seconds.
     */
    private static double getTime(final VertexAnimation animation, final boolean normals, final int index) {
        return normals ? animation.getNormalTime(index) : animation.getPositionTime(index);
    }

    /**
     * Checks that a binding has one element for each vertex of a chunk.
     *
     * @param elements    elements of the binding, or null if they are not animated.
     * @param vertexCount number of vertices of the chunk.
     * @throws IllegalArgumentException if the number of elements is not that of vertices.
     */
    private static void checkElements(final int[] elements, final int vertexCount) {
        if (elements != null && elements.length != vertexCount) {
            throw new IllegalArgumentException("the vertex animation of the chunk must have one element per vertex");
        }
    }
}
