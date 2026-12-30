/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.AnimatableReader;
import com.irurueta.geometry.io.DataChunk;

/**
 * Settings of animated reading of an {@link AnimatableReader}: whether it is enabled, the number of joint influences of
 * each vertex of a skinned chunk and the maximum number of joints of a chunk, with the defaults and the checks that
 * {@link AnimatableReader} describes.
 * <p>
 * It does not know about the reader, so a reader has to reject changes while it is locked before calling a setter. A
 * setter that rejects a value leaves the settings unchanged. It is not thread safe.
 */
public final class AnimationSettings {

    /**
     * Indicates whether animated reading is enabled.
     */
    private boolean enabled;

    /**
     * Number of influences of each vertex of a skinned chunk.
     */
    private int influencesPerVertex = DataChunk.DEFAULT_INFLUENCES_PER_VERTEX;

    /**
     * Maximum number of joints of a skinned chunk.
     */
    private int maxJointsInChunk = AnimatableReader.UNLIMITED_JOINTS;

    /**
     * Indicates whether animated reading is enabled. It is false by default.
     *
     * @return true if animated reading is enabled, false otherwise.
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Enables or disables animated reading.
     *
     * @param enabled true to enable animated reading, false to disable it.
     */
    public void setEnabled(final boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Gets the number of joint influences of each vertex of a skinned chunk. It is
     * {@link DataChunk#DEFAULT_INFLUENCES_PER_VERTEX} by default.
     *
     * @return number of influences of each vertex, at least {@link DataChunk#MIN_INFLUENCES_PER_VERTEX}.
     */
    public int getInfluencesPerVertex() {
        return influencesPerVertex;
    }

    /**
     * Sets the number of joint influences of each vertex of a skinned chunk.
     *
     * @param influences number of influences of each vertex, at least {@link DataChunk#MIN_INFLUENCES_PER_VERTEX}.
     * @throws IllegalArgumentException if the number is less than 1, or if there is a limit of joints and it is less
     *                                  than 3 times the number.
     */
    public void setInfluencesPerVertex(final int influences) {
        if (influences < DataChunk.MIN_INFLUENCES_PER_VERTEX) {
            throw new IllegalArgumentException("A vertex needs at least one influence: " + influences);
        }
        checkJointLimit(maxJointsInChunk, influences);
        influencesPerVertex = influences;
    }

    /**
     * Gets the maximum number of joints of a skinned chunk. It is {@link AnimatableReader#UNLIMITED_JOINTS} by default.
     *
     * @return maximum number of joints of a chunk, or {@link AnimatableReader#UNLIMITED_JOINTS}.
     */
    public int getMaxJointsInChunk() {
        return maxJointsInChunk;
    }

    /**
     * Sets the maximum number of joints of a skinned chunk.
     *
     * @param maxJoints maximum number of joints of a chunk, or {@link AnimatableReader#UNLIMITED_JOINTS}.
     * @throws IllegalArgumentException if the limit is less than 3 times the number of influences of each vertex.
     */
    public void setMaxJointsInChunk(final int maxJoints) {
        checkJointLimit(maxJoints, influencesPerVertex);
        maxJointsInChunk = maxJoints;
    }

    /**
     * Checks that a limit of joints can hold the joints of a triangle.
     *
     * @param maxJoints  limit of joints, or {@link AnimatableReader#UNLIMITED_JOINTS}, which is always valid.
     * @param influences number of influences of each vertex.
     * @throws IllegalArgumentException if the limit is less than 3 times the number of influences.
     */
    private static void checkJointLimit(final int maxJoints, final int influences) {
        if (maxJoints != AnimatableReader.UNLIMITED_JOINTS
                && maxJoints < (long) ChunkSplitter.TRIANGLE_SIZE * influences) {
            throw new IllegalArgumentException(
                    "A triangle with " + influences + " influences per vertex does not fit in joints: " + maxJoints);
        }
    }
}
