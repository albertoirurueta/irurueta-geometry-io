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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;

/**
 * Tests {@link InfluenceSelector}.
 */
class InfluenceSelectorTest {

    /**
     * Number of places for each vertex.
     */
    private static final int INFLUENCES = 4;

    /**
     * Number of candidates of the tests that give three of them.
     */
    private static final int THREE_CANDIDATES = 3;

    /**
     * Number of candidates of the tests that give four of them.
     */
    private static final int FOUR_CANDIDATES = 4;

    /**
     * Number of candidates of the tests that give six of them.
     */
    private static final int SIX_CANDIDATES = 6;

    /**
     * Weight of zero with a negative sign.
     */
    private static final float NEGATIVE_ZERO = -0.0f;

    /**
     * Number of vertices of the target used to check that neighbours are not
     * modified.
     */
    private static final int VERTICES = 3;

    /**
     * Vertex written when the neighbours are checked.
     */
    private static final int MIDDLE_VERTEX = 1;

    /**
     * Joint of the values that must not be modified.
     */
    private static final short UNTOUCHED_JOINT = 77;

    /**
     * Weight of the values that must not be modified.
     */
    private static final float UNTOUCHED_WEIGHT = 0.125f;

    /**
     * Largest joint index of an unsigned short.
     */
    private static final int MAX_JOINT = 65_535;

    /**
     * Weight so large that the sum of two of them overflows a float.
     */
    private static final float HUGE_WEIGHT = Float.MAX_VALUE;

    /**
     * Fewer candidates than places keep their order and the free places are
     * empty.
     */
    @Test
    void select_whenFewerCandidatesThanPlaces_keepsOrderAndClearsFreePlaces() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{5, 9}, new float[]{0.25f, 0.75f}, 0, 2, target, 0);

        assertArrayEquals(new short[]{5, 9, 0, 0}, target.joints());
        assertArrayEquals(new float[]{0.25f, 0.75f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * As many candidates as places keep their order.
     */
    @Test
    void select_whenAsManyCandidatesAsPlaces_keepsOrder() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2, 3, 4}, new float[]{0.125f, 0.5f, 0.125f, 0.25f}, 0, FOUR_CANDIDATES,
                target, 0);

        assertArrayEquals(new short[]{1, 2, 3, 4}, target.joints());
        assertArrayEquals(new float[]{0.125f, 0.5f, 0.125f, 0.25f}, target.weights());
    }

    /**
     * With more candidates than places, the largest weights are written from
     * the largest to the smallest, divided by the sum of the kept ones.
     */
    @Test
    void select_whenMoreCandidatesThanPlaces_keepsLargestWeightsSorted() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2, 3, 4, 5, 6},
                new float[]{0.0625f, 0.125f, 0.5f, 0.03125f, 0.25f, 0.125f}, 0, SIX_CANDIDATES, target, 0);

        assertArrayEquals(new short[]{3, 5, 2, 6}, target.joints());
        assertArrayEquals(new float[]{0.5f, 0.25f, 0.125f, 0.125f}, target.weights());
    }

    /**
     * With equal weights the first candidates win and stay first.
     */
    @Test
    void select_whenWeightsAreTied_firstCandidatesWin() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2, 3, 4, 5, 6},
                new float[]{1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f}, 0, SIX_CANDIDATES, target, 0);

        assertArrayEquals(new short[]{1, 2, 3, 4}, target.joints());
        assertArrayEquals(new float[]{0.25f, 0.25f, 0.25f, 0.25f}, target.weights());
    }

    /**
     * With one place, the largest weight gets weight 1.
     */
    @Test
    void select_whenOneInfluence_writesLargestWithWeightOne() {
        final var target = dirtyTarget(1, 1);

        InfluenceSelector.select(new int[]{1, 2, 3}, new float[]{0.25f, 0.5f, 0.25f}, 0, THREE_CANDIDATES, target, 0);

        assertArrayEquals(new short[]{2}, target.joints());
        assertArrayEquals(new float[]{1.0f}, target.weights());
    }

    /**
     * Weights that do not add up to 1 are divided by their sum.
     */
    @Test
    void select_whenWeightsDoNotAddUpToOne_dividesThemByTheirSum() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2}, new float[]{2.0f, 6.0f}, 0, 2, target, 0);

        assertArrayEquals(new float[]{0.25f, 0.75f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * Only the candidates of the given range are read.
     */
    @Test
    void select_whenCandidateOffsetIsNotZero_readsOnlyTheRange() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2, 3, 4}, new float[]{8.0f, 1.0f, 3.0f, 8.0f}, 1, 2, target, 0);

        assertArrayEquals(new short[]{2, 3, 0, 0}, target.joints());
        assertArrayEquals(new float[]{0.25f, 0.75f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * A candidate whose weight is not a positive finite number is dropped.
     *
     * @param weight invalid weight.
     */
    @ParameterizedTest
    @ValueSource(floats = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY, -1.0f, 0.0f, NEGATIVE_ZERO})
    void select_whenWeightIsNotPositiveAndFinite_dropsCandidate(final float weight) {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2, 3}, new float[]{1.0f, weight, 3.0f}, 0, THREE_CANDIDATES, target, 0);

        assertArrayEquals(new short[]{1, 3, 0, 0}, target.joints());
        assertArrayEquals(new float[]{0.25f, 0.75f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * Dropped candidates do not count, so the remaining ones keep their order
     * if they fit.
     */
    @Test
    void select_whenValidCandidatesFitAfterDroppingOthers_keepsOrder() {
        final var target = dirtyTarget(1, 2);

        InfluenceSelector.select(new int[]{1, 2, 3, 4}, new float[]{0.0f, 0.25f, Float.NaN, 0.75f}, 0, FOUR_CANDIDATES,
                target, 0);

        assertArrayEquals(new short[]{2, 4}, target.joints());
        assertArrayEquals(new float[]{0.25f, 0.75f}, target.weights());
    }

    /**
     * Without any positive weight, the first place gets joint 0 and weight 1.
     */
    @Test
    void select_whenAllWeightsAreZero_writesJointZeroWithWeightOne() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{5, 9}, new float[]{0.0f, 0.0f}, 0, 2, target, 0);

        assertArrayEquals(new short[]{0, 0, 0, 0}, target.joints());
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * Without candidates, the first place gets joint 0 and weight 1.
     */
    @Test
    void select_whenNoCandidates_writesJointZeroWithWeightOne() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[0], new float[0], 0, 0, target, 0);

        assertArrayEquals(new short[]{0, 0, 0, 0}, target.joints());
        assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * Weights whose float sum overflows are still divided by their sum.
     */
    @Test
    void select_whenFloatSumOverflows_addsInDouble() {
        final var target = dirtyTarget(1, INFLUENCES);

        InfluenceSelector.select(new int[]{1, 2}, new float[]{HUGE_WEIGHT, HUGE_WEIGHT}, 0, 2, target, 0);

        assertArrayEquals(new float[]{0.5f, 0.5f, 0.0f, 0.0f}, target.weights());
    }

    /**
     * The largest joint of an unsigned short is kept.
     */
    @Test
    void select_whenJointIsLargestUnsignedShort_keepsIt() {
        final var target = dirtyTarget(1, 1);

        InfluenceSelector.select(new int[]{MAX_JOINT}, new float[]{1.0f}, 0, 1, target, 0);

        assertArrayEquals(new short[]{(short) MAX_JOINT}, target.joints());
    }

    /**
     * Only the places of the given vertex are written, even when candidates are
     * moved and discarded.
     */
    @Test
    void select_whenTargetHasSeveralVertices_leavesNeighboursUntouched() {
        final var target = dirtyTarget(VERTICES, 2);

        InfluenceSelector.select(new int[]{1, 2, 3, 4}, new float[]{1.0f, 2.0f, 3.0f, 9.0f}, 0, FOUR_CANDIDATES, target,
                MIDDLE_VERTEX);

        assertArrayEquals(new short[]{UNTOUCHED_JOINT, UNTOUCHED_JOINT, 4, 3, UNTOUCHED_JOINT, UNTOUCHED_JOINT},
                target.joints());
        assertArrayEquals(new float[]{UNTOUCHED_WEIGHT, UNTOUCHED_WEIGHT, 0.75f, 0.25f, UNTOUCHED_WEIGHT,
                UNTOUCHED_WEIGHT}, target.weights());
    }

    /**
     * Creates a target filled with values that are not zero.
     *
     * @param vertices   number of vertices.
     * @param influences number of places of each vertex.
     * @return the target.
     */
    private static InfluenceSelector.Target dirtyTarget(final int vertices, final int influences) {
        final var joints = new short[vertices * influences];
        final var weights = new float[vertices * influences];
        Arrays.fill(joints, UNTOUCHED_JOINT);
        Arrays.fill(weights, UNTOUCHED_WEIGHT);
        return new InfluenceSelector.Target(joints, weights, influences);
    }
}
