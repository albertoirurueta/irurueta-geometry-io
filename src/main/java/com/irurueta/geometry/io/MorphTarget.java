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
package com.irurueta.geometry.io;

/**
 * Morph target (also known as blend shape or shape key) of the vertices of a {@link DataChunk}. It holds, for each
 * vertex of the chunk, the difference (delta) between the target shape and the base shape.
 *
 * <p>The morphed shape of a chunk is obtained by adding to the base shape the deltas of every target multiplied by
 * its weight:
 * <pre>
 * position = base + sum(weight[i] * delta[i])
 * </pre>
 * Normals are computed in the same way, adding the weighted normal deltas to the base normals, and are normalised
 * afterwards. Morphing is applied before skinning. The index {@code i} of a weight is the position of its target in
 * {@link DataChunk#getMorphTargets()}.
 *
 * <p>This is a local type because no irurueta dependency has morph targets. Arrays are kept by reference, as in
 * {@link DataChunk}, so that they can be uploaded as they are.
 */
public final class MorphTarget {

    /**
     * Number of values of a delta.
     */
    private static final int XYZ = 3;

    /**
     * Name of the target, or null.
     */
    private final String name;

    /**
     * Weight of the target in the rest pose.
     */
    private final double defaultWeight;

    /**
     * Deltas of the positions, as x, y, z per vertex, or null.
     */
    private final float[] positionDeltas;

    /**
     * Deltas of the normals, as x, y, z per vertex, or null.
     */
    private final float[] normalDeltas;

    /**
     * Constructor.
     *
     * @param name           name of the target, or null.
     * @param defaultWeight  weight of the target in the rest pose.
     * @param positionDeltas x, y, z per vertex, kept by reference, or null if the target does not move positions.
     * @param normalDeltas   x, y, z per vertex, kept by reference, or null if it does not change normals.
     * @throws IllegalArgumentException if the default weight is not finite, or the length of an array is not a
     *                                  multiple of 3.
     */
    public MorphTarget(final String name, final double defaultWeight, final float[] positionDeltas,
                       final float[] normalDeltas) {
        if (!Double.isFinite(defaultWeight)) {
            throw new IllegalArgumentException("defaultWeight must be finite");
        }
        requireTriplets(positionDeltas, "positionDeltas");
        requireTriplets(normalDeltas, "normalDeltas");
        this.name = name;
        this.defaultWeight = defaultWeight;
        this.positionDeltas = positionDeltas;
        this.normalDeltas = normalDeltas;
    }

    /**
     * Returns the name of the target.
     *
     * @return name of the target, or null.
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the weight of the target in the rest pose.
     *
     * @return default weight, which is finite.
     */
    public double getDefaultWeight() {
        return defaultWeight;
    }

    /**
     * Returns the deltas of the positions, stored consecutively as x, y, z per vertex, without copying them.
     *
     * @return position deltas, or null if the target does not move positions.
     */
    public float[] getPositionDeltas() {
        return positionDeltas;
    }

    /**
     * Returns the deltas of the normals, stored consecutively as x, y, z per vertex, without copying them.
     *
     * @return normal deltas, or null if the target does not change normals.
     */
    public float[] getNormalDeltas() {
        return normalDeltas;
    }

    /**
     * Checks that the length of an array of deltas is a multiple of 3.
     *
     * @param deltas    deltas, or null.
     * @param arrayName name of the array for the message.
     * @throws IllegalArgumentException if the length is not a multiple of 3.
     */
    private static void requireTriplets(final float[] deltas, final String arrayName) {
        if (deltas != null && deltas.length % XYZ != 0) {
            throw new IllegalArgumentException(arrayName + " length must be a multiple of " + XYZ);
        }
    }
}
