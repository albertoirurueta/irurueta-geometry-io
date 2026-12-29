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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link MorphTarget}.
 */
class MorphTargetTest {

    /**
     * Name of a target.
     */
    private static final String NAME = "smile";

    /**
     * Default weight of a target.
     */
    private static final double WEIGHT = 0.25;

    /**
     * Length of the deltas of two vertices.
     */
    private static final int LENGTH = 6;

    /**
     * Length that is not a multiple of 3.
     */
    private static final int INVALID_LENGTH = 4;

    /**
     * Verifies that the values are stored and the arrays are kept by reference.
     */
    @Test
    void constructor_whenValid_storesValuesByReference() {
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        final var target = new MorphTarget(NAME, WEIGHT, positions, normals);

        assertEquals(NAME, target.getName());
        assertEquals(WEIGHT, target.getDefaultWeight());
        assertSame(positions, target.getPositionDeltas());
        assertSame(normals, target.getNormalDeltas());
    }

    /**
     * Verifies that the name and both arrays are optional.
     */
    @Test
    void constructor_whenNullNameAndArrays_storesNulls() {
        final var target = new MorphTarget(null, 0.0, null, null);

        assertNull(target.getName());
        assertEquals(0.0, target.getDefaultWeight());
        assertNull(target.getPositionDeltas());
        assertNull(target.getNormalDeltas());
    }

    /**
     * Verifies that a default weight that is not finite is rejected.
     *
     * @param weight invalid weight.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void constructor_whenWeightNotFinite_throwsIllegalArgumentException(final double weight) {
        assertThrows(IllegalArgumentException.class, () -> new MorphTarget(NAME, weight, null, null));
    }

    /**
     * Verifies that position deltas must have 3 values per vertex.
     */
    @Test
    void constructor_whenPositionDeltasNotMultipleOfThree_throwsIllegalArgumentException() {
        final var positions = new float[INVALID_LENGTH];

        assertThrows(IllegalArgumentException.class, () -> new MorphTarget(NAME, WEIGHT, positions, null));
    }

    /**
     * Verifies that normal deltas must have 3 values per vertex.
     */
    @Test
    void constructor_whenNormalDeltasNotMultipleOfThree_throwsIllegalArgumentException() {
        final var normals = new float[INVALID_LENGTH];

        assertThrows(IllegalArgumentException.class, () -> new MorphTarget(NAME, WEIGHT, null, normals));
    }
}
