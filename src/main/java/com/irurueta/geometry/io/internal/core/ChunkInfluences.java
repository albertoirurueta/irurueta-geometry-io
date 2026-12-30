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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;

/**
 * Converts the joint influences read from a file into those that a reader returns: joint indices that are positions in
 * a stored joint palette are resolved to joints of the skin, and the number of influences of each vertex is changed
 * with {@link InfluenceSelector} when it differs from the requested one. {@link ChunkSplitter} uses the same
 * conversion for the chunks that it divides.
 */
public final class ChunkInfluences {

    /**
     * Mask to read a joint as unsigned.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private ChunkInfluences() {
    }

    /**
     * Converts the influences of a chunk held in the heap. If the chunk has a joint palette, its joint indices are
     * replaced in place with joints of the skin (a place whose weight is not over 0 gets joint 0) and the palette is
     * removed. Then, if the chunk does not have the requested number of influences per vertex, new arrays are set
     * with the influences selected or padded by {@link InfluenceSelector}; otherwise weights do not change. A chunk
     * without joint indices or weights only loses its palette, which has nothing to resolve.
     *
     * @param chunk      chunk to be converted.
     * @param influences requested number of influences per vertex.
     * @throws IllegalArgumentException if the number of influences is less than 1.
     * @throws GeometryDataException    if a joint index with a weight over 0 is not a position of the palette, or the
     *                                  palette has a joint that does not fit in an unsigned short. The chunk may
     *                                  have been partially changed.
     */
    public static void adapt(final DataChunk chunk, final int influences) throws GeometryDataException {
        if (influences < 1) {
            throw new IllegalArgumentException("influences must be at least 1");
        }
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        if (joints == null || weights == null) {
            chunk.setJointPalette(null);
            return;
        }

        resolve(joints, weights, chunk.getJointPalette());
        chunk.setJointPalette(null);

        final var from = chunk.getInfluencesPerVertex();
        if (from != influences) {
            final var length = joints.length / from * influences;
            final var target = new InfluenceSelector.Target(new short[length], new float[length], influences);
            select(joints, weights, new int[joints.length], from, target, 0);
            chunk.setInfluencesPerVertex(influences);
            chunk.setJointIndicesData(target.joints());
            chunk.setJointWeightsData(target.weights());
        }
    }

    /**
     * Replaces in place positions in a stored palette with joints of the skin. Places whose weight is not over 0 get
     * joint 0. Weights do not change.
     *
     * @param joints  unsigned positions in the palette.
     * @param weights weight of each joint.
     * @param palette joints of the skin, or null, in which case nothing changes.
     * @throws GeometryDataException if a position with a weight over 0 is out of range, or its joint does not fit in
     *                               an unsigned short.
     */
    static void resolve(final short[] joints, final float[] weights, final int[] palette)
            throws GeometryDataException {
        if (palette == null) {
            return;
        }
        for (var i = 0; i < joints.length; i++) {
            if (weights[i] > 0.0f) {
                final var position = joints[i] & UNSIGNED_SHORT_MASK;
                if (position >= palette.length) {
                    throw new GeometryDataException("Joint " + position + " is out of the palette");
                }
                final var joint = palette[position];
                if (joint < 0 || joint > UNSIGNED_SHORT_MASK) {
                    throw new GeometryDataException("Invalid joint in the palette: " + joint);
                }
                joints[i] = (short) joint;
            } else {
                joints[i] = 0;
            }
        }
    }

    /**
     * Selects or pads the influences of consecutive vertices.
     *
     * @param joints      unsigned joints of the skin, with {@code from} values for each vertex. Not modified.
     * @param weights     weight of each joint. Not modified.
     * @param candidates  work array at least as long as the joints.
     * @param from        number of influences of each vertex of the source arrays.
     * @param target      where the influences are written.
     * @param firstVertex vertex of the target where the first vertex is written.
     */
    static void select(final short[] joints, final float[] weights, final int[] candidates, final int from,
                       final InfluenceSelector.Target target, final int firstVertex) {
        for (var i = 0; i < joints.length; i++) {
            candidates[i] = joints[i] & UNSIGNED_SHORT_MASK;
        }
        final var vertices = joints.length / from;
        for (var vertex = 0; vertex < vertices; vertex++) {
            InfluenceSelector.select(candidates, weights, vertex * from, from, target, firstVertex + vertex);
        }
    }
}
