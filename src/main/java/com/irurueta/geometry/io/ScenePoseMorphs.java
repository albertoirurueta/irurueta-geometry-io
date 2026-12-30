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

import com.irurueta.geometry.GeometryInterpolator;

/**
 * State of the morph weights of a {@link ScenePose}. The weights of all the nodes are contiguous in one array.
 * <p>
 * All arrays are created by the constructor, and no other method allocates memory, except to report an error.
 */
final class ScenePoseMorphs {

    /**
     * Scene of the pose.
     */
    private final Scene scene;

    /**
     * Position of the first weight of each node in {@link #weights}, followed by the total number of weights.
     */
    private final int[] offsets;

    /**
     * Weights of the rest pose.
     */
    private final double[] restWeights;

    /**
     * Weights of the pose.
     */
    private final double[] weights;

    /**
     * Creates the weights of a pose, which are zeros until {@link #reset()} is called.
     *
     * @param scene scene of the pose.
     * @throws ArithmeticException if the scene has so many morph targets that their weights do not fit in an array.
     */
    ScenePoseMorphs(final Scene scene) {
        this.scene = scene;

        final var count = scene.getNodeCount();
        offsets = new int[count + 1];
        for (var i = 0; i < count; i++) {
            offsets[i + 1] = Math.addExact(offsets[i], scene.getNode(i).getMorphTargetCount());
        }
        restWeights = new double[offsets[count]];
        weights = new double[restWeights.length];
        for (var i = 0; i < count; i++) {
            final var rest = scene.getNode(i).getMorphWeights();
            System.arraycopy(rest, 0, restWeights, offsets[i], rest.length);
        }
    }

    /**
     * Restores the weights of the rest pose.
     */
    void reset() {
        System.arraycopy(restWeights, 0, weights, 0, weights.length);
    }

    /**
     * Gets the number of morph targets of a node.
     *
     * @param node index of the node.
     * @return number of morph targets.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    int getCount(final int node) {
        return scene.getNode(node).getMorphTargetCount();
    }

    /**
     * Sets the weights of a node.
     *
     * @param node   index of the node.
     * @param values array containing one value per morph target of the node, which are copied.
     * @param offset position of the values.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null, the range does
     *                                  not fit in it or a value is not finite. Nothing is changed in that case.
     */
    void set(final int node, final double[] values, final int offset) {
        set(node, 0, getCount(node), values, offset);
    }

    /**
     * Sets some consecutive weights of a node and keeps the others.
     *
     * @param node        index of the node.
     * @param firstWeight first weight that is set.
     * @param weightCount number of weights that are set.
     * @param values      array containing the values, which are copied.
     * @param offset      position of the values.
     * @throws IllegalArgumentException if there is no node with the given index, the weights are not in the node, the
     *                                  array is null, the range does not fit in it or a value is not finite. Nothing
     *                                  is changed in that case.
     */
    void set(final int node, final int firstWeight, final int weightCount, final double[] values, final int offset) {
        final var count = getCount(node);
        if (firstWeight < 0 || weightCount < 0 || weightCount > count - firstWeight) {
            throw new IllegalArgumentException("the node " + node + " does not have " + weightCount
                    + " weights from " + firstWeight);
        }
        ScenePose.checkRange(values, offset, weightCount, "weights");
        for (var i = 0; i < weightCount; i++) {
            if (!Double.isFinite(values[offset + i])) {
                throw new IllegalArgumentException("weights must be finite");
            }
        }
        System.arraycopy(values, offset, weights, offsets[node] + firstWeight, weightCount);
    }

    /**
     * Writes the weights of a node. Those out of the range of {@code float} are replaced by its largest finite values.
     *
     * @param node   index of the node.
     * @param result array where one value per morph target of the node is stored.
     * @param offset position of the values.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the values do
     *                                  not fit in it. Nothing is written in that case.
     */
    void get(final int node, final float[] result, final int offset) {
        final var count = getCount(node);
        ScenePose.checkResult(result, offset, count);
        final var position = offsets[node];
        for (var i = 0; i < count; i++) {
            // an infinite weight would give NaN when it multiplies a delta of 0
            result[offset + i] = (float) Math.clamp(weights[position + i], -Float.MAX_VALUE, Float.MAX_VALUE);
        }
    }

    /**
     * Makes these weights the blend of those of two poses, which can include this one.
     *
     * @param a      weights obtained with a factor of 0.
     * @param b      weights obtained with a factor of 1.
     * @param factor blending factor, between 0 and 1.
     */
    void blend(final ScenePoseMorphs a, final ScenePoseMorphs b, final double factor) {
        if (factor == 0.0) {
            System.arraycopy(a.weights, 0, weights, 0, weights.length);
        } else if (factor == 1.0) {
            System.arraycopy(b.weights, 0, weights, 0, weights.length);
        } else {
            GeometryInterpolator.interpolate(a.weights, 0, b.weights, 0, weights.length, factor, weights, 0);
        }
    }
}
