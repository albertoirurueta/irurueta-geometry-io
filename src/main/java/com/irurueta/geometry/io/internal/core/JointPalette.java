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
import java.util.Arrays;
import java.util.BitSet;

/**
 * Joints of the skin that a chunk uses, which form its joint palette: the positions in it are what the joint indices of
 * the chunk refer to. Joints are unsigned, and only those with a weight over 0 belong to the palette, so the free
 * places of a vertex do not take a position in it.
 * <p>
 * An instance can be reused from one chunk to the next by clearing it. Its memory only depends on the number of joints
 * and on the largest joint, never on the number of vertices. It is not thread safe.
 */
public final class JointPalette {

    /**
     * Initial length of the array of members.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Mask to read a joint as unsigned.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * Maximum number of joints of the palette.
     */
    private final int maxJoints;

    /**
     * Joints of the palette, whose iteration gives their ascending order.
     */
    private final BitSet members = new BitSet();

    /**
     * Joints of the palette in the order they were added, to be able to remove those of a rejected addition.
     */
    private int[] added = new int[INITIAL_CAPACITY];

    /**
     * Position in the palette of each joint of the skin, only filled for the members while remapping.
     */
    private int[] positions = new int[0];

    /**
     * Number of joints of the palette.
     */
    private int size;

    /**
     * Constructor.
     *
     * @param maxJoints maximum number of joints of the palette.
     * @throws IllegalArgumentException if the maximum is less than 1.
     */
    JointPalette(final int maxJoints) {
        if (maxJoints < 1) {
            throw new IllegalArgumentException();
        }
        this.maxJoints = maxJoints;
    }

    /**
     * Gives a chunk its joint palette, if the joints that it uses fit in the limit: the palette is set and the joint
     * indices are replaced in place with positions in it. Weights and the order of the influences of each vertex do not
     * change. A chunk without joint indices or weights is left as it is.
     *
     * @param chunk     chunk whose joint indices are joints of the skin, without a palette.
     * @param maxJoints maximum number of joints of the palette.
     * @return false if the chunk needs more joints than the limit, in which case it does not change; true otherwise.
     * @throws IllegalArgumentException if the maximum is less than 1.
     */
    public static boolean compact(final DataChunk chunk, final int maxJoints) {
        final var palette = new JointPalette(maxJoints);
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        if (joints == null || weights == null) {
            return true;
        }
        if (!palette.add(joints, weights, 0, joints.length)) {
            return false;
        }
        palette.remap(joints, weights);
        chunk.setJointPalette(palette.toArray());
        return true;
    }

    /**
     * Adds the joints with a weight over 0 of a range of influences. Either all of them are added or none is.
     *
     * @param joints  unsigned joints of the skin.
     * @param weights weight of each joint.
     * @param offset  position of the first influence.
     * @param count   number of influences.
     * @return true if they were added, false if they do not fit, in which case the palette does not change.
     */
    boolean add(final short[] joints, final float[] weights, final int offset, final int count) {
        final var previousSize = size;
        final var end = offset + count;
        for (var i = offset; i < end; i++) {
            final var joint = joints[i] & UNSIGNED_SHORT_MASK;
            if (weights[i] > 0.0f && !members.get(joint)) {
                if (size == maxJoints) {
                    removeFrom(previousSize);
                    return false;
                }
                append(joint);
            }
        }
        return true;
    }

    /**
     * Removes every joint from the palette.
     */
    void clear() {
        members.clear();
        size = 0;
    }

    /**
     * Returns the number of joints of the palette.
     *
     * @return number of joints.
     */
    int size() {
        return size;
    }

    /**
     * Returns the palette.
     *
     * @return a new array with the joints of the skin in ascending order.
     */
    int[] toArray() {
        final var result = Arrays.copyOf(added, size);
        Arrays.sort(result);
        return result;
    }

    /**
     * Replaces in place joints of the skin with their positions in the palette, as given by {@link #toArray()}.
     * Influences whose weight is not over 0 get position 0. Every joint with a weight over 0 must have been added.
     *
     * @param joints  unsigned joints of the skin, which are replaced with positions in the palette.
     * @param weights weight of each joint, which does not change.
     */
    void remap(final short[] joints, final float[] weights) {
        if (positions.length < members.length()) {
            positions = new int[members.length()];
        }
        var position = 0;
        for (var joint = members.nextSetBit(0); joint >= 0; joint = members.nextSetBit(joint + 1)) {
            positions[joint] = position++;
        }

        for (var i = 0; i < joints.length; i++) {
            joints[i] = weights[i] > 0.0f ? (short) positions[joints[i] & UNSIGNED_SHORT_MASK] : 0;
        }
    }

    /**
     * Appends a joint that is not in the palette yet.
     *
     * @param joint joint of the skin.
     */
    private void append(final int joint) {
        if (size == added.length) {
            added = Arrays.copyOf(added, 2 * size);
        }
        added[size++] = joint;
        members.set(joint);
    }

    /**
     * Removes the joints added after the palette had a given size.
     *
     * @param previousSize size to go back to.
     */
    private void removeFrom(final int previousSize) {
        while (size > previousSize) {
            members.clear(added[--size]);
        }
    }
}
