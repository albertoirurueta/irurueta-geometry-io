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
 * Animation of the vertices of a mesh: their positions, their normals, or both, at a sequence of times. Each one has
 * its own times, in seconds, and its own frames, one per time.
 * <p>
 * It belongs to a {@link Scene}, which closes it. Chunks refer to it through a {@link VertexAnimationBinding}. Its
 * getters also work after it has been closed, but its frames cannot be read anymore.
 * <p>
 * Instances are immutable, apart from being closed, hence they can be shared by several threads. Times are held in
 * the heap; frames are where their {@link VertexFrames} keep them.
 * <p>
 * This is a local type because no irurueta dependency has vertex animations.
 */
public final class VertexAnimation {

    /**
     * Name, or null.
     */
    private final String name;

    /**
     * Times of the frames of the positions, empty if they are not animated.
     */
    private final double[] positionTimes;

    /**
     * Frames of the positions, or null.
     */
    private final VertexFrames positionFrames;

    /**
     * Times of the frames of the normals, empty if they are not animated.
     */
    private final double[] normalTimes;

    /**
     * Frames of the normals, or null.
     */
    private final VertexFrames normalFrames;

    /**
     * Constructor. This instance takes the ownership of the frames, which are closed with its scene.
     *
     * @param name           name of the animation, or null.
     * @param positionTimes  times in seconds of the frames of the positions, or null if they are not animated. It is
     *                       copied.
     * @param positionFrames frames of the positions, or null if they are not animated.
     * @param normalTimes    times in seconds of the frames of the normals, or null if they are not animated. It is
     *                       copied.
     * @param normalFrames   frames of the normals, or null if they are not animated.
     * @throws IllegalArgumentException if neither positions nor normals are animated, only one of the times and the
     *                                  frames of positions or normals is null, times are empty, not finite or not
     *                                  strictly ascending, or their number is not the number of frames.
     */
    public VertexAnimation(final String name, final double[] positionTimes, final VertexFrames positionFrames,
                           final double[] normalTimes, final VertexFrames normalFrames) {
        if (positionFrames == null && normalFrames == null) {
            throw new IllegalArgumentException("positions or normals must be animated");
        }
        this.name = name;
        this.positionTimes = checkTimes(positionTimes, positionFrames, "position");
        this.positionFrames = positionFrames;
        this.normalTimes = checkTimes(normalTimes, normalFrames, "normal");
        this.normalFrames = normalFrames;
    }

    /**
     * Gets the name of this animation.
     *
     * @return name, or null.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the number of frames of the positions.
     *
     * @return number of frames, or 0 if positions are not animated.
     */
    public int getPositionFrameCount() {
        return positionTimes.length;
    }

    /**
     * Gets the time of a frame of the positions.
     *
     * @param frame index of the frame.
     * @return time in seconds.
     * @throws IllegalArgumentException if there is no such frame.
     */
    public double getPositionTime(final int frame) {
        return getTime(positionTimes, frame);
    }

    /**
     * Gets the number of points of each frame of the positions.
     *
     * @return number of points, or 0 if positions are not animated.
     */
    public long getPositionElementCount() {
        return positionFrames == null ? 0L : positionFrames.getElementCount();
    }

    /**
     * Gets the number of frames of the normals.
     *
     * @return number of frames, or 0 if normals are not animated.
     */
    public int getNormalFrameCount() {
        return normalTimes.length;
    }

    /**
     * Gets the time of a frame of the normals.
     *
     * @param frame index of the frame.
     * @return time in seconds.
     * @throws IllegalArgumentException if there is no such frame.
     */
    public double getNormalTime(final int frame) {
        return getTime(normalTimes, frame);
    }

    /**
     * Gets the number of normals of each frame of the normals.
     *
     * @return number of normals, or 0 if normals are not animated.
     */
    public long getNormalElementCount() {
        return normalFrames == null ? 0L : normalFrames.getElementCount();
    }

    /**
     * Indicates whether all the frames of this animation are held in the heap.
     *
     * @return true if no frame needs any input to be read, false otherwise.
     */
    public boolean isInMemory() {
        return (positionFrames == null || positionFrames.isInMemory())
                && (normalFrames == null || normalFrames.isInMemory());
    }

    /**
     * Gets the frames of the positions.
     *
     * @return frames, or null if positions are not animated.
     */
    VertexFrames getPositionFrames() {
        return positionFrames;
    }

    /**
     * Gets the frames of the normals.
     *
     * @return frames, or null if normals are not animated.
     */
    VertexFrames getNormalFrames() {
        return normalFrames;
    }

    /**
     * Closes the frames of the positions and of the normals. The frames of the normals are closed even if closing
     * those of the positions fails.
     */
    void close() {
        try {
            if (positionFrames != null) {
                positionFrames.close();
            }
        } finally {
            if (normalFrames != null) {
                normalFrames.close();
            }
        }
    }

    /**
     * Checks the times of some frames.
     *
     * @param times  times, or null.
     * @param frames frames, or null.
     * @param kind   what is animated, for the message.
     * @return a copy of the times, empty if there are neither times nor frames.
     * @throws IllegalArgumentException if only one of them is null, times are empty, not finite or not strictly
     *                                  ascending, or their number is not the number of frames.
     */
    private static double[] checkTimes(final double[] times, final VertexFrames frames, final String kind) {
        if (times == null && frames == null) {
            return new double[0];
        }
        if (times == null || frames == null) {
            throw new IllegalArgumentException("both " + kind + " times and frames are needed");
        }
        if (times.length == 0 || times.length != frames.getFrameCount()) {
            throw new IllegalArgumentException("there must be at least one frame and one " + kind
                    + " time for each one");
        }
        final var copy = times.clone();
        for (var i = 0; i < copy.length; i++) {
            if (!Double.isFinite(copy[i]) || i > 0 && copy[i] <= copy[i - 1]) {
                throw new IllegalArgumentException(kind + " times must be finite and strictly ascending");
            }
        }
        return copy;
    }

    /**
     * Gets one of some times.
     *
     * @param times times.
     * @param frame index of the frame.
     * @return the time.
     * @throws IllegalArgumentException if there is no such frame.
     */
    private static double getTime(final double[] times, final int frame) {
        if (frame < 0 || frame >= times.length) {
            throw new IllegalArgumentException("there is no frame " + frame);
        }
        return times[frame];
    }
}
