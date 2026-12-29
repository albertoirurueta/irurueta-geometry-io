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
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link JointPalette}.
 */
class JointPaletteTest {

    /**
     * Limit of joints larger than the joints of most tests.
     */
    private static final int MAX_JOINTS = 8;

    /**
     * Limit of joints that the tests reach.
     */
    private static final int SMALL_LIMIT = 3;

    /**
     * Number of influences of the additions of several tests.
     */
    private static final int INFLUENCES = 3;

    /**
     * Largest unsigned joint.
     */
    private static final int LARGEST_JOINT = 65535;

    /**
     * Number of joints that makes the palette grow several times.
     */
    private static final int MANY_JOINTS = 100;

    /**
     * A limit under 1 is rejected.
     */
    @Test
    void constructor_whenMaximumIsZero_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new JointPalette(0));
    }

    /**
     * A new palette has no joints.
     */
    @Test
    void constructor_whenMaximumIsValid_createsEmptyPalette() {
        final var palette = new JointPalette(1);

        assertEquals(0, palette.size());
        assertArrayEquals(new int[0], palette.toArray());
    }

    /**
     * Joints are given in ascending order, whatever the order they are added in.
     */
    @Test
    void add_whenJointsAreNotInOrder_returnsThemInAscendingOrder() {
        final var palette = new JointPalette(MAX_JOINTS);

        assertTrue(palette.add(new short[]{7, 2, 5}, new float[]{0.5f, 0.3f, 0.2f}, 0, INFLUENCES));

        assertEquals(INFLUENCES, palette.size());
        assertArrayEquals(new int[]{2, 5, 7}, palette.toArray());
    }

    /**
     * A repeated joint takes one position, also over several additions.
     */
    @Test
    void add_whenJointsAreRepeated_addsThemOnce() {
        final var palette = new JointPalette(SMALL_LIMIT);
        final var joints = new short[]{4, 4, 1, 1};
        final var weights = new float[]{0.5f, 0.5f, 0.5f, 0.5f};

        assertTrue(palette.add(joints, weights, 0, joints.length));
        assertTrue(palette.add(joints, weights, 0, joints.length));

        assertArrayEquals(new int[]{1, 4}, palette.toArray());
    }

    /**
     * Joints whose weight is 0 are not added.
     */
    @Test
    void add_whenWeightIsZero_ignoresJoint() {
        final var palette = new JointPalette(1);

        assertTrue(palette.add(new short[]{3, 0}, new float[]{1.0f, 0.0f}, 0, 2));

        assertArrayEquals(new int[]{3}, palette.toArray());
    }

    /**
     * Only the influences of the range are added.
     */
    @Test
    void add_whenRangeIsPartOfTheArrays_addsOnlyTheRange() {
        final var palette = new JointPalette(MAX_JOINTS);

        assertTrue(palette.add(new short[]{1, 2, 3, 4}, new float[]{1.0f, 1.0f, 1.0f, 1.0f}, 1, 2));

        assertArrayEquals(new int[]{2, 3}, palette.toArray());
    }

    /**
     * Exactly as many joints as the limit fit, and joints already present still fit in a full palette.
     */
    @Test
    void add_whenLimitIsReached_returnsTrue() {
        final var palette = new JointPalette(SMALL_LIMIT);
        final var weights = new float[]{0.5f, 0.3f, 0.2f};

        assertTrue(palette.add(new short[]{3, 1, 2}, weights, 0, INFLUENCES));
        assertTrue(palette.add(new short[]{2, 3, 1}, weights, 0, INFLUENCES));

        assertEquals(SMALL_LIMIT, palette.size());
    }

    /**
     * When the joints of an addition do not fit, none of them is added.
     */
    @Test
    void add_whenLimitIsExceeded_addsNothing() {
        final var palette = new JointPalette(SMALL_LIMIT);
        final var weights = new float[]{0.5f, 0.5f, 0.5f};
        assertTrue(palette.add(new short[]{6, 2}, weights, 0, 2));

        assertFalse(palette.add(new short[]{1, 2, 9}, weights, 0, INFLUENCES));

        assertEquals(2, palette.size());
        assertArrayEquals(new int[]{2, 6}, palette.toArray());
        assertTrue(palette.add(new short[]{9}, weights, 0, 1));
        assertArrayEquals(new int[]{2, 6, 9}, palette.toArray());
    }

    /**
     * Joints over 32767 are read as unsigned.
     */
    @Test
    void add_whenJointIsTheLargestOne_keepsItUnsigned() {
        final var palette = new JointPalette(MAX_JOINTS);
        final var joints = new short[]{(short) LARGEST_JOINT, 1};
        final var weights = new float[]{0.5f, 0.5f};

        assertTrue(palette.add(joints, weights, 0, 2));
        assertArrayEquals(new int[]{1, LARGEST_JOINT}, palette.toArray());

        palette.remap(joints, weights);

        assertArrayEquals(new short[]{1, 0}, joints);
    }

    /**
     * The palette grows to hold many joints.
     */
    @Test
    void add_whenThereAreManyJoints_keepsAllOfThem() {
        final var palette = new JointPalette(MANY_JOINTS);
        final var joints = new short[MANY_JOINTS];
        final var weights = new float[MANY_JOINTS];
        final var expected = new int[MANY_JOINTS];
        for (var i = 0; i < MANY_JOINTS; i++) {
            joints[i] = (short) (MANY_JOINTS - 1 - i);
            weights[i] = 1.0f;
            expected[i] = i;
        }

        assertTrue(palette.add(joints, weights, 0, MANY_JOINTS));

        assertArrayEquals(expected, palette.toArray());
    }

    /**
     * A cleared palette is empty and can be filled again.
     */
    @Test
    void clear_whenPaletteHasJoints_removesThem() {
        final var palette = new JointPalette(1);
        final var weights = new float[]{1.0f};
        assertTrue(palette.add(new short[]{5}, weights, 0, 1));

        palette.clear();

        assertEquals(0, palette.size());
        assertArrayEquals(new int[0], palette.toArray());
        assertTrue(palette.add(new short[]{2}, weights, 0, 1));
        assertArrayEquals(new int[]{2}, palette.toArray());
    }

    /**
     * Joints become positions in the palette, and free places get position 0.
     */
    @Test
    void remap_whenVerticesHaveFreePlaces_givesThemPositionZero() {
        final var palette = new JointPalette(MAX_JOINTS);
        final var joints = new short[]{7, 4, 0, 4, 9, 0};
        final var weights = new float[]{0.6f, 0.4f, 0.0f, 0.7f, 0.3f, 0.0f};
        assertTrue(palette.add(joints, weights, 0, joints.length));

        palette.remap(joints, weights);

        assertArrayEquals(new short[]{1, 0, 0, 0, 2, 0}, joints);
        assertArrayEquals(new float[]{0.6f, 0.4f, 0.0f, 0.7f, 0.3f, 0.0f}, weights);
    }

    /**
     * A reused palette gives the positions of its current joints.
     */
    @Test
    void remap_whenPaletteIsReused_usesTheNewPositions() {
        final var palette = new JointPalette(MAX_JOINTS);
        final var weights = new float[]{0.5f, 0.5f};
        final var first = new short[]{8, 9};
        assertTrue(palette.add(first, weights, 0, 2));
        palette.remap(first, weights);
        palette.clear();
        final var second = new short[]{9, 3};
        assertTrue(palette.add(second, weights, 0, 2));

        palette.remap(second, weights);

        assertArrayEquals(new short[]{1, 0}, second);
    }

    /**
     * A chunk whose joints fit gets its palette and indices that refer to it.
     */
    @Test
    void compact_whenJointsFit_setsPaletteAndIndices() {
        final var joints = new short[]{5, 2, 9, 5};
        final var weights = new float[]{0.5f, 0.5f, 0.25f, 0.75f};
        final var chunk = chunk(joints, weights);

        assertTrue(JointPalette.compact(chunk, SMALL_LIMIT));

        assertArrayEquals(new int[]{2, 5, 9}, chunk.getJointPalette());
        assertArrayEquals(new short[]{1, 0, 2, 1}, chunk.getJointIndicesData());
        assertSame(weights, chunk.getJointWeightsData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.25f, 0.75f}, weights);
    }

    /**
     * A chunk that needs more joints than the limit does not change.
     */
    @Test
    void compact_whenJointsDoNotFit_leavesChunkUntouched() {
        final var chunk = chunk(new short[]{5, 2, 9, 7}, new float[]{0.5f, 0.5f, 0.5f, 0.5f});

        assertFalse(JointPalette.compact(chunk, SMALL_LIMIT));

        assertNull(chunk.getJointPalette());
        assertArrayEquals(new short[]{5, 2, 9, 7}, chunk.getJointIndicesData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f, 0.5f}, chunk.getJointWeightsData());
    }

    /**
     * A joint without weight does not count for the limit.
     */
    @Test
    void compact_whenJointWithoutWeightIsOverTheLimit_fits() {
        final var chunk = chunk(new short[]{4, 6, 8, 11}, new float[]{0.5f, 0.3f, 0.2f, 0.0f});

        assertTrue(JointPalette.compact(chunk, SMALL_LIMIT));

        assertArrayEquals(new int[]{4, 6, 8}, chunk.getJointPalette());
        assertArrayEquals(new short[]{0, 1, 2, 0}, chunk.getJointIndicesData());
    }

    /**
     * A chunk without joint data gets no palette.
     */
    @Test
    void compact_whenChunkHasNoJoints_leavesItWithoutPalette() {
        final var chunk = new DataChunk();

        assertTrue(JointPalette.compact(chunk, 1));

        assertNull(chunk.getJointPalette());
    }

    /**
     * A chunk with joint indices but no weights does not change.
     */
    @Test
    void compact_whenChunkHasNoWeights_leavesItUntouched() {
        final var chunk = chunk(new short[]{3}, null);

        assertTrue(JointPalette.compact(chunk, 1));

        assertNull(chunk.getJointPalette());
        assertArrayEquals(new short[]{3}, chunk.getJointIndicesData());
    }

    /**
     * Builds a chunk with joint data.
     *
     * @param joints  joint indices.
     * @param weights joint weights.
     * @return the chunk.
     */
    private static DataChunk chunk(final short[] joints, final float[] weights) {
        final var chunk = new DataChunk();
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        return chunk;
    }
}
