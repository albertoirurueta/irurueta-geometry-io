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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link SceneSkin}.
 */
class SceneSkinTest {

    /**
     * Name of the skins.
     */
    private static final String NAME = "skin";

    /**
     * Node of the first joint.
     */
    private static final int FIRST_NODE = 3;

    /**
     * Node of the second joint.
     */
    private static final int SECOND_NODE = 1;

    /**
     * Node that is the root of the skeleton.
     */
    private static final int ROOT = 2;

    /**
     * Number of joints of the skins.
     */
    private static final int JOINT_COUNT = 2;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Position of the result where matrices are copied.
     */
    private static final int OFFSET = 2;

    /**
     * Value that replaces a matrix value to check that arrays are copied.
     */
    private static final double CHANGED_VALUE = -7.0;

    /**
     * Values of the identity matrix.
     */
    private static final double[] IDENTITY = {
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            0.0, 0.0, 0.0, 1.0
    };

    /**
     * A skin keeps its name, joints and skeleton root.
     */
    @Test
    void constructor_whenValuesAreValid_keepsValues() {
        final var skin = new SceneSkin(NAME, joints(), matrices(), ROOT);

        assertEquals(NAME, skin.getName());
        assertEquals(JOINT_COUNT, skin.getJointCount());
        assertEquals(FIRST_NODE, skin.getJoint(0));
        assertEquals(SECOND_NODE, skin.getJoint(1));
        assertEquals(ROOT, skin.getSkeletonRoot());
    }

    /**
     * A skin can have neither a name nor a skeleton root, and without matrices they are all the identity.
     */
    @Test
    void constructor_whenOptionalValuesAreMissing_usesDefaults() {
        final var skin = new SceneSkin(null, joints(), null, SceneSkin.NO_SKELETON_ROOT);
        final var result = new double[MATRIX_SIZE];

        assertNull(skin.getName());
        assertEquals(SceneSkin.NO_SKELETON_ROOT, skin.getSkeletonRoot());
        for (var joint = 0; joint < JOINT_COUNT; joint++) {
            skin.getInverseBindMatrix(joint, result, 0);
            assertArrayEquals(IDENTITY, result);
        }
    }

    /**
     * Changing the arrays given to the constructor does not change the skin.
     */
    @Test
    void constructor_whenArraysAreChangedLater_keepsOriginalValues() {
        final var joints = joints();
        final var matrices = matrices();
        final var skin = new SceneSkin(NAME, joints, matrices, ROOT);
        joints[0] = SECOND_NODE;
        matrices[0] = CHANGED_VALUE;

        final var result = new double[MATRIX_SIZE];
        skin.getInverseBindMatrix(0, result, 0);

        assertEquals(FIRST_NODE, skin.getJoint(0));
        assertArrayEquals(Arrays.copyOf(matrices(), MATRIX_SIZE), result);
    }

    /**
     * The maximum number of joints is accepted.
     */
    @Test
    void constructor_whenJointCountIsMaximum_keepsAllJoints() {
        final var skin = new SceneSkin(NAME, new int[SceneSkin.MAX_JOINTS], null, SceneSkin.NO_SKELETON_ROOT);

        assertEquals(SceneSkin.MAX_JOINTS, skin.getJointCount());
    }

    /**
     * Joints are required.
     */
    @Test
    void constructor_whenJointsAreNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new SceneSkin(NAME, null, null, ROOT));
    }

    /**
     * A skin without joints or with more than the maximum is rejected.
     *
     * @param jointCount number of joints.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, SceneSkin.MAX_JOINTS + 1})
    void constructor_whenJointCountIsOutOfRange_throwsIllegalArgumentException(final int jointCount) {
        final var joints = new int[jointCount];

        assertThrows(IllegalArgumentException.class, () -> new SceneSkin(NAME, joints, null, ROOT));
    }

    /**
     * A negative node of a joint is rejected.
     */
    @Test
    void constructor_whenJointIsNegative_throwsIllegalArgumentException() {
        final var joints = new int[] {FIRST_NODE, -1};

        assertThrows(IllegalArgumentException.class, () -> new SceneSkin(NAME, joints, null, ROOT));
    }

    /**
     * A skeleton root under the value that means there is none is rejected.
     */
    @Test
    void constructor_whenSkeletonRootIsInvalid_throwsIllegalArgumentException() {
        final var joints = joints();

        assertThrows(IllegalArgumentException.class,
                () -> new SceneSkin(NAME, joints, null, SceneSkin.NO_SKELETON_ROOT - 1));
    }

    /**
     * The number of matrix values must be 16 per joint.
     *
     * @param length number of matrix values.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, MATRIX_SIZE, JOINT_COUNT * MATRIX_SIZE - 1, JOINT_COUNT * MATRIX_SIZE + 1})
    void constructor_whenMatricesLengthIsWrong_throwsIllegalArgumentException(final int length) {
        final var joints = joints();
        final var matrices = new double[length];

        assertThrows(IllegalArgumentException.class, () -> new SceneSkin(NAME, joints, matrices, ROOT));
    }

    /**
     * Matrix values must be finite.
     *
     * @param value value that is not finite.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void constructor_whenMatrixValueIsNotFinite_throwsIllegalArgumentException(final double value) {
        final var joints = joints();
        final var matrices = matrices();
        matrices[matrices.length - 1] = value;

        assertThrows(IllegalArgumentException.class, () -> new SceneSkin(NAME, joints, matrices, ROOT));
    }

    /**
     * A joint out of range is rejected.
     *
     * @param joint index of the joint.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, JOINT_COUNT})
    void getJoint_whenJointIsOutOfRange_throwsIllegalArgumentException(final int joint) {
        final var skin = new SceneSkin(NAME, joints(), matrices(), ROOT);

        assertThrows(IllegalArgumentException.class, () -> skin.getJoint(joint));
    }

    /**
     * The matrix of a joint is copied at the given offset without changing other values.
     */
    @Test
    void getInverseBindMatrix_whenOffsetIsGiven_copiesMatrixAtOffset() {
        final var matrices = matrices();
        final var skin = new SceneSkin(NAME, joints(), matrices, ROOT);
        final var result = new double[OFFSET + MATRIX_SIZE + OFFSET];

        skin.getInverseBindMatrix(1, result, OFFSET);

        final var expected = new double[result.length];
        System.arraycopy(matrices, MATRIX_SIZE, expected, OFFSET, MATRIX_SIZE);
        assertArrayEquals(expected, result);
    }

    /**
     * A joint out of range is rejected.
     *
     * @param joint index of the joint.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, JOINT_COUNT})
    void getInverseBindMatrix_whenJointIsOutOfRange_throwsIllegalArgumentException(final int joint) {
        final var skin = new SceneSkin(NAME, joints(), matrices(), ROOT);
        final var result = new double[MATRIX_SIZE];

        assertThrows(IllegalArgumentException.class, () -> skin.getInverseBindMatrix(joint, result, 0));
    }

    /**
     * An offset at which the matrix does not fit is rejected.
     *
     * @param offset position of the result.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void getInverseBindMatrix_whenOffsetIsOutOfRange_throwsIllegalArgumentException(final int offset) {
        final var skin = new SceneSkin(NAME, joints(), matrices(), ROOT);
        final var result = new double[MATRIX_SIZE];

        assertThrows(IllegalArgumentException.class, () -> skin.getInverseBindMatrix(0, result, offset));
    }

    /**
     * A result array is required.
     */
    @Test
    void getInverseBindMatrix_whenResultIsNull_throwsIllegalArgumentException() {
        final var skin = new SceneSkin(NAME, joints(), matrices(), ROOT);

        assertThrows(IllegalArgumentException.class, () -> skin.getInverseBindMatrix(0, null, 0));
    }

    /**
     * Creates the nodes of the joints.
     *
     * @return a new array with the node of each joint.
     */
    private static int[] joints() {
        return new int[] {FIRST_NODE, SECOND_NODE};
    }

    /**
     * Creates matrices whose values are all different.
     *
     * @return a new array with the values of one matrix per joint.
     */
    private static double[] matrices() {
        final var result = new double[JOINT_COUNT * MATRIX_SIZE];
        Arrays.setAll(result, i -> i);
        return result;
    }
}
