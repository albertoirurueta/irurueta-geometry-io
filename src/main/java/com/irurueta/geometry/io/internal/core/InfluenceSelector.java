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

/**
 * Selects the joint influences of a vertex of a skinned mesh.
 * <p>
 * Out of a set of candidate pairs of joint and weight, the ones with the
 * largest weights are kept, as many as the {@link Target} has places for each
 * vertex, and their weights are divided by their sum, so that they add up to
 * one. No objects are allocated, so it can be called for every vertex of very
 * large meshes.
 */
public final class InfluenceSelector {

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private InfluenceSelector() {
    }

    /**
     * Writes the influences of a vertex.
     * <p>
     * Candidates whose weight is negative, zero or not finite are dropped. The
     * largest weights of the remaining ones are written, divided by their sum
     * (added in {@code double}). If all the remaining candidates fit in the
     * places of the vertex, they keep their order; otherwise they are written
     * from the largest weight to the smallest one, and with equal weights the
     * first candidate wins. Free places get joint 0 and weight 0. If there is
     * no positive weight, the first place gets joint 0 and weight 1.
     * <p>
     * Only the {@link Target#influences()} values starting at
     * {@code vertex * influences} are written in the arrays of the target.
     *
     * @param candidateJoints  joint index of each candidate, as an unsigned
     *                         short (from 0 to 65535). Not modified.
     * @param candidateWeights weight of each candidate. Not modified.
     * @param candidateOffset  position of the first candidate in both candidate
     *                         arrays.
     * @param candidateCount   number of candidates, which may be zero.
     * @param target           where the influences are written. Its arrays
     *                         must have room for the vertex, and it must have
     *                         at least one influence per vertex.
     * @param vertex           index of the vertex in the target.
     * @throws IndexOutOfBoundsException if the candidates or the vertex are
     *                                   outside of the arrays.
     */
    public static void select(final int[] candidateJoints, final float[] candidateWeights, final int candidateOffset,
                              final int candidateCount, final Target target, final int vertex) {
        final var influences = target.influences();
        final var start = vertex * influences;
        final var end = candidateOffset + candidateCount;

        var valid = 0;
        for (var i = candidateOffset; i < end; i++) {
            if (isValid(candidateWeights[i])) {
                valid++;
            }
        }

        final var sorted = valid > influences;
        var filled = 0;
        for (var i = candidateOffset; i < end; i++) {
            final var weight = candidateWeights[i];
            if (!isValid(weight)) {
                continue;
            }

            var position = filled;
            if (sorted) {
                // strict comparison, so that the first candidate wins a tie
                while (position > 0 && target.weights()[start + position - 1] < weight) {
                    position--;
                }
            }
            if (position < influences) {
                // make room, losing the smallest weight when all places are used
                final var moved = Math.min(filled, influences - 1) - position;
                System.arraycopy(target.joints(), start + position, target.joints(), start + position + 1, moved);
                System.arraycopy(target.weights(), start + position, target.weights(), start + position + 1, moved);
                target.joints()[start + position] = (short) candidateJoints[i];
                target.weights()[start + position] = weight;
                filled = Math.min(filled + 1, influences);
            }
        }

        for (var i = start + filled; i < start + influences; i++) {
            target.joints()[i] = 0;
            target.weights()[i] = 0.0f;
        }

        normalize(target.weights(), start, filled);
    }

    /**
     * Indicates whether a candidate with a given weight influences a vertex.
     *
     * @param weight weight of the candidate.
     * @return true if the weight is positive and finite.
     */
    private static boolean isValid(final float weight) {
        return weight > 0.0f && Float.isFinite(weight);
    }

    /**
     * Divides the weights of a vertex by their sum. If the vertex has no
     * weights, its first place gets weight 1.
     *
     * @param weights weights of the target.
     * @param start   position of the first weight of the vertex.
     * @param filled  number of positive weights of the vertex.
     */
    private static void normalize(final float[] weights, final int start, final int filled) {
        if (filled == 0) {
            weights[start] = 1.0f;
            return;
        }

        var sum = 0.0;
        for (var i = start; i < start + filled; i++) {
            sum += weights[i];
        }
        for (var i = start; i < start + filled; i++) {
            weights[i] = (float) (weights[i] / sum);
        }
    }

    /**
     * Arrays where the influences of the vertices are written, with
     * {@code influences} consecutive values for each vertex. The arrays are
     * kept by reference.
     *
     * @param joints     joint index of each influence, as an unsigned short.
     * @param weights    weight of each influence.
     * @param influences number of influences of each vertex, at least one.
     */
    public record Target(short[] joints, float[] weights, int influences) {
    }
}
