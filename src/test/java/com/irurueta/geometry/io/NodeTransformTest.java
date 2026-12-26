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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.Quaternion;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link NodeTransform}.
 */
class NodeTransformTest {

    /**
     * Largest difference accepted between matrix values.
     */
    private static final double ERROR = 1e-12;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Position at which matrices are written.
     */
    private static final int OFFSET = 3;

    /**
     * Value used to change arrays.
     */
    private static final double OTHER_VALUE = 7.0;

    /**
     * Length that is longer than that of any component.
     */
    private static final int TOO_LONG = 5;

    /**
     * Value out of the diagonal of a matrix.
     */
    private static final double SHEAR = 0.5;

    /**
     * Matrix of the identity.
     */
    private static final double[] IDENTITY_MATRIX = {
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            0.0, 0.0, 0.0, 1.0};

    /**
     * The identity is a translation, rotation and scale with neutral values.
     */
    @Test
    void identity_whenRead_isNeutral() {
        final var transform = NodeTransform.IDENTITY;

        assertEquals(NodeTransform.Type.TRANSLATION_ROTATION_SCALE, transform.getType());
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, transform.getTranslation());
        assertArrayEquals(new double[]{1.0, 0.0, 0.0, 0.0}, transform.getRotation());
        assertArrayEquals(new double[]{1.0, 1.0, 1.0}, transform.getScale());
        assertEquals(List.of(), transform.getOperations());
        assertArrayEquals(IDENTITY_MATRIX, matrixOf(transform), ERROR);
    }

    /**
     * Null components are the neutral ones.
     */
    @Test
    void ofTranslationRotationScale_whenComponentsAreNull_isIdentity() {
        final var transform = NodeTransform.ofTranslationRotationScale(null, null, null);

        assertArrayEquals(IDENTITY_MATRIX, matrixOf(transform), ERROR);
    }

    /**
     * The matrix scales, then rotates and then translates.
     */
    @Test
    void ofTranslationRotationScale_whenAllComponents_returnsMatrix() {
        // quarter of turn around z, not normalised
        final var transform = NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 2.0, 3.0}, new double[]{2.0, 0.0, 0.0, 2.0}, new double[]{4.0, 5.0, 6.0});

        assertArrayEquals(new double[]{
                0.0, 4.0, 0.0, 0.0,
                -5.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 6.0, 0.0,
                1.0, 2.0, 3.0, 1.0}, matrixOf(transform), ERROR);
    }

    /**
     * The rotation is stored normalised.
     */
    @Test
    void getRotation_whenGivenNotNormalised_returnsNormalised() {
        final var transform = NodeTransform.ofTranslationRotationScale(
                null, new double[]{0.0, 0.0, 3.0, 4.0}, null);

        assertArrayEquals(new double[]{0.0, 0.0, 0.6, 0.8}, transform.getRotation(), ERROR);
    }

    /**
     * Changing the given or returned arrays does not change a translation, rotation and scale.
     */
    @Test
    void ofTranslationRotationScale_whenArraysChange_keepsValues() {
        final var translation = new double[]{1.0, 2.0, 3.0};
        final var rotation = new double[]{1.0, 0.0, 0.0, 0.0};
        final var scale = new double[]{4.0, 5.0, 6.0};
        final var transform = NodeTransform.ofTranslationRotationScale(translation, rotation, scale);
        final var expected = matrixOf(transform);

        translation[0] = OTHER_VALUE;
        rotation[0] = OTHER_VALUE;
        scale[0] = OTHER_VALUE;
        transform.getTranslation()[1] = OTHER_VALUE;
        transform.getRotation()[1] = OTHER_VALUE;
        transform.getScale()[1] = OTHER_VALUE;

        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, transform.getTranslation());
        assertArrayEquals(new double[]{1.0, 0.0, 0.0, 0.0}, transform.getRotation());
        assertArrayEquals(new double[]{4.0, 5.0, 6.0}, transform.getScale());
        assertArrayEquals(expected, matrixOf(transform));
    }

    /**
     * An array with a wrong length is rejected.
     *
     * @param length wrong length of the translation, rotation or scale.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 2, TOO_LONG})
    void ofTranslationRotationScale_whenWrongLength_throwsIllegalArgumentException(final int length) {
        final var values = new double[length];

        assertThrows(IllegalArgumentException.class,
                () -> NodeTransform.ofTranslationRotationScale(values, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> NodeTransform.ofTranslationRotationScale(null, values, null));
        assertThrows(IllegalArgumentException.class,
                () -> NodeTransform.ofTranslationRotationScale(null, null, values));
    }

    /**
     * A rotation whose norm is zero or not finite is rejected.
     *
     * @param a scalar part of the quaternion.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.NaN, Double.POSITIVE_INFINITY})
    void ofTranslationRotationScale_whenInvalidRotation_throwsIllegalArgumentException(final double a) {
        final var rotation = new double[]{a, 0.0, 0.0, 0.0};

        assertThrows(IllegalArgumentException.class,
                () -> NodeTransform.ofTranslationRotationScale(null, rotation, null));
    }

    /**
     * A matrix transform keeps its matrix and has no components or operations.
     */
    @Test
    void ofMatrix_whenCreated_returnsMatrixWithoutComponents() {
        final var matrix = IDENTITY_MATRIX.clone();
        matrix[MATRIX_SIZE] = SHEAR;

        final var transform = NodeTransform.ofMatrix(matrix);

        assertEquals(NodeTransform.Type.MATRIX, transform.getType());
        assertNull(transform.getTranslation());
        assertNull(transform.getRotation());
        assertNull(transform.getScale());
        assertEquals(List.of(), transform.getOperations());
        assertArrayEquals(matrix, matrixOf(transform));
    }

    /**
     * Changing the given array does not change a matrix transform.
     */
    @Test
    void ofMatrix_whenGivenArrayChanges_keepsMatrix() {
        final var matrix = IDENTITY_MATRIX.clone();
        final var transform = NodeTransform.ofMatrix(matrix);

        matrix[0] = OTHER_VALUE;

        assertArrayEquals(IDENTITY_MATRIX, matrixOf(transform));
    }

    /**
     * A null matrix or one with a wrong length is rejected.
     */
    @Test
    void ofMatrix_whenNullOrWrongLength_throwsIllegalArgumentException() {
        final var shortMatrix = new double[MATRIX_LENGTH - 1];

        assertThrows(IllegalArgumentException.class, () -> NodeTransform.ofMatrix(null));
        assertThrows(IllegalArgumentException.class, () -> NodeTransform.ofMatrix(shortMatrix));
    }

    /**
     * The matrix of the operations is their product in order.
     *
     * @throws WrongSizeException never.
     */
    @Test
    void ofOperations_whenSeveral_returnsProductInOrder() throws WrongSizeException {
        final var operations = List.of(
                TransformOperation.translation(null, 1.0, 2.0, 3.0),
                TransformOperation.quaternionRotation(null, 1.0, 2.0, 3.0, 4.0),
                TransformOperation.scale(null, 4.0, 5.0, 6.0));

        final var transform = NodeTransform.ofOperations(operations);

        var expected = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        final var values = new double[MATRIX_LENGTH];
        for (final var operation : operations) {
            operation.getMatrix(values, 0);
            final var matrix = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            matrix.fromArray(values, true);
            expected = expected.multiplyAndReturnNew(matrix);
        }
        assertEquals(NodeTransform.Type.OPERATIONS, transform.getType());
        assertEquals(operations, transform.getOperations());
        assertNull(transform.getTranslation());
        assertNull(transform.getRotation());
        assertNull(transform.getScale());
        assertArrayEquals(expected.toArray(true), matrixOf(transform), ERROR);
    }

    /**
     * A translation followed by a rotation is not the rotation followed by the translation.
     */
    @Test
    void ofOperations_whenOrderChanges_matrixChanges() {
        final var translation = TransformOperation.translation(null, 1.0, 0.0, 0.0);
        final var rotation = TransformOperation.axisRotation(null, 0.0, 0.0, 1.0, Math.PI / 2.0);

        final var first = NodeTransform.ofOperations(List.of(translation, rotation));
        final var second = NodeTransform.ofOperations(List.of(rotation, translation));

        assertArrayEquals(new double[]{
                0.0, 1.0, 0.0, 0.0,
                -1.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0,
                1.0, 0.0, 0.0, 1.0}, matrixOf(first), ERROR);
        assertArrayEquals(new double[]{
                0.0, 1.0, 0.0, 0.0,
                -1.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0,
                0.0, 1.0, 0.0, 1.0}, matrixOf(second), ERROR);
    }

    /**
     * An empty list of operations is the identity.
     */
    @Test
    void ofOperations_whenEmpty_isIdentity() {
        final var transform = NodeTransform.ofOperations(List.of());

        assertEquals(NodeTransform.Type.OPERATIONS, transform.getType());
        assertArrayEquals(IDENTITY_MATRIX, matrixOf(transform));
    }

    /**
     * The list of operations is copied and cannot be modified.
     */
    @Test
    void getOperations_whenGivenListChanges_keepsUnmodifiableCopy() {
        final var operation = TransformOperation.scale(null, 2.0, 2.0, 2.0);
        final var operations = new ArrayList<TransformOperation>();
        operations.add(operation);
        final var transform = NodeTransform.ofOperations(operations);

        operations.clear();

        final var result = transform.getOperations();
        assertEquals(List.of(operation), result);
        assertThrows(UnsupportedOperationException.class, result::clear);
    }

    /**
     * A null list or a null operation is rejected.
     */
    @Test
    void ofOperations_whenNull_throwsIllegalArgumentException() {
        final var operations = Collections.<TransformOperation>singletonList(null);

        assertThrows(IllegalArgumentException.class, () -> NodeTransform.ofOperations(null));
        assertThrows(IllegalArgumentException.class, () -> NodeTransform.ofOperations(operations));
    }

    /**
     * The same transform built in the three ways gives the same matrix.
     */
    @Test
    void getMatrix_whenSameTransformBuiltThreeWays_returnsSameMatrix() {
        final var translation = new double[]{1.0, 2.0, 3.0};
        final var rotation = new double[]{1.0, 2.0, 3.0, 4.0};
        final var scale = new double[]{4.0, 5.0, 6.0};
        final var components = NodeTransform.ofTranslationRotationScale(translation, rotation, scale);
        final var quaternion = new Quaternion(rotation[0], rotation[1], rotation[2], rotation[3]);
        quaternion.normalize();
        final var rotationMatrix = quaternion.asHomogeneousMatrix().toArray(true);
        for (var column = 0; column < scale.length; column++) {
            for (var row = 0; row < scale.length; row++) {
                rotationMatrix[column * MATRIX_SIZE + row] *= scale[column];
            }
            rotationMatrix[scale.length * MATRIX_SIZE + column] = translation[column];
        }

        final var matrix = NodeTransform.ofMatrix(rotationMatrix);
        final var operations = NodeTransform.ofOperations(List.of(
                TransformOperation.translation(null, translation[0], translation[1], translation[2]),
                TransformOperation.quaternionRotation(null, rotation[0], rotation[1], rotation[2], rotation[3]),
                TransformOperation.scale(null, scale[0], scale[1], scale[2])));

        assertArrayEquals(matrixOf(components), matrixOf(matrix), ERROR);
        assertArrayEquals(matrixOf(components), matrixOf(operations), ERROR);
    }

    /**
     * The matrix is written at the offset and the rest of the array is not touched.
     */
    @Test
    void getMatrix_whenOffset_writesOnlyItsRange() {
        final var result = new double[MATRIX_LENGTH + 2 * OFFSET];

        NodeTransform.IDENTITY.getMatrix(result, OFFSET);

        final var expected = new double[result.length];
        System.arraycopy(IDENTITY_MATRIX, 0, expected, OFFSET, MATRIX_LENGTH);
        assertArrayEquals(expected, result);
    }

    /**
     * A matrix that does not fit in the array is rejected without writing.
     *
     * @param offset offset that does not leave room for the matrix.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void getMatrix_whenDoesNotFit_throwsIllegalArgumentException(final int offset) {
        final var result = new double[MATRIX_LENGTH];

        assertThrows(IllegalArgumentException.class, () -> NodeTransform.IDENTITY.getMatrix(result, offset));
        assertFalse(Arrays.stream(result).anyMatch(value -> value != 0.0));
    }

    /**
     * Gets the matrix of a transform.
     *
     * @param transform transform.
     * @return its matrix.
     */
    private static double[] matrixOf(final NodeTransform transform) {
        final var result = new double[MATRIX_LENGTH];
        transform.getMatrix(result, 0);
        return result;
    }
}
