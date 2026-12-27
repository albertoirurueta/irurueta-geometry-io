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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.Quaternion;
import com.irurueta.statistics.UniformRandomizer;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link TransformOperation}.
 */
class TransformOperationTest {

    /**
     * Seed of the random values.
     */
    private static final long SEED = 89L;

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
    private static final int OFFSET = 2;

    /**
     * Value that fills the arrays where matrices are written.
     */
    private static final double FILL = 7.0;

    /**
     * Name of the operations.
     */
    private static final String NAME = "operation";

    /**
     * Smallest random value.
     */
    private static final double MIN_VALUE = -10.0;

    /**
     * Largest random value.
     */
    private static final double MAX_VALUE = 10.0;

    /**
     * Translation along the z axis of the operation without name.
     */
    private static final double NAMELESS_Z = 3.0;

    /**
     * Value out of the diagonal of a matrix.
     */
    private static final double SHEAR = 0.5;

    /**
     * A translation gives its type, name, values and matrix.
     */
    @Test
    void translation_whenCreated_returnsTypeNameValuesAndMatrix() {
        final var operation = TransformOperation.translation(NAME, 1.0, 2.0, 3.0);

        assertEquals(TransformOperation.Type.TRANSLATION, operation.getType());
        assertEquals(NAME, operation.getName());
        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, operation.getValues());
        assertArrayEquals(new double[]{
                1.0, 0.0, 0.0, 0.0,
                0.0, 1.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0,
                1.0, 2.0, 3.0, 1.0}, matrixOf(operation), ERROR);
    }

    /**
     * The name of an operation is optional.
     */
    @Test
    void getName_whenNameIsNull_returnsNull() {
        assertNull(TransformOperation.translation(null, 1.0, 2.0, NAMELESS_Z).getName());
    }

    /**
     * A quarter of turn around z moves the x axis to the y axis, whatever the length of the axis.
     */
    @Test
    void axisRotation_whenQuarterTurnAroundZ_returnsMatrix() {
        final var operation = TransformOperation.axisRotation(NAME, 0.0, 0.0, 5.0, Math.PI / 2.0);

        assertEquals(TransformOperation.Type.AXIS_ROTATION, operation.getType());
        assertArrayEquals(new double[]{0.0, 0.0, 5.0, Math.PI / 2.0}, operation.getValues());
        assertArrayEquals(new double[]{
                0.0, 1.0, 0.0, 0.0,
                -1.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0,
                0.0, 0.0, 0.0, 1.0}, matrixOf(operation), ERROR);
    }

    /**
     * A rotation around any axis has the matrix of the equivalent quaternion.
     */
    @Test
    void axisRotation_whenRandomAxis_matchesQuaternion() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var x = randomizer.nextDouble(MIN_VALUE, MAX_VALUE);
        final var y = randomizer.nextDouble(MIN_VALUE, MAX_VALUE);
        final var z = randomizer.nextDouble(MIN_VALUE, MAX_VALUE);
        final var angle = randomizer.nextDouble(-Math.PI, Math.PI);
        final var norm = Math.sqrt(x * x + y * y + z * z);

        final var operation = TransformOperation.axisRotation(NAME, x, y, z, angle);

        final var quaternion = new Quaternion(new double[]{x / norm, y / norm, z / norm}, angle);
        assertArrayEquals(quaternion.asHomogeneousMatrix().toArray(true), matrixOf(operation), ERROR);
    }

    /**
     * A quaternion rotation has the matrix of the quaternion, and keeps the values as given.
     */
    @Test
    void quaternionRotation_whenNotNormalised_matchesNormalisedQuaternion() {
        final var operation = TransformOperation.quaternionRotation(NAME, 2.0, 4.0, 6.0, 8.0);

        final var quaternion = new Quaternion(2.0, 4.0, 6.0, 8.0);
        quaternion.normalize();
        assertEquals(TransformOperation.Type.QUATERNION_ROTATION, operation.getType());
        assertArrayEquals(new double[]{2.0, 4.0, 6.0, 8.0}, operation.getValues());
        assertArrayEquals(quaternion.asHomogeneousMatrix().toArray(true), matrixOf(operation), ERROR);
    }

    /**
     * A scale gives a diagonal matrix.
     */
    @Test
    void scale_whenCreated_returnsDiagonalMatrix() {
        final var operation = TransformOperation.scale(NAME, 2.0, -3.0, 0.0);

        assertEquals(TransformOperation.Type.SCALE, operation.getType());
        assertArrayEquals(new double[]{2.0, -3.0, 0.0}, operation.getValues());
        assertArrayEquals(new double[]{
                2.0, 0.0, 0.0, 0.0,
                0.0, -3.0, 0.0, 0.0,
                0.0, 0.0, 0.0, 0.0,
                0.0, 0.0, 0.0, 1.0}, matrixOf(operation), ERROR);
    }

    /**
     * A matrix operation returns the given values.
     *
     * @throws WrongSizeException never.
     */
    @Test
    void matrix_whenCreated_returnsValuesAsMatrix() throws WrongSizeException {
        final var values = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE).toArray(true);
        values[MATRIX_SIZE] = SHEAR;

        final var operation = TransformOperation.matrix(NAME, values);

        assertEquals(TransformOperation.Type.MATRIX, operation.getType());
        assertArrayEquals(values, operation.getValues());
        assertArrayEquals(values, matrixOf(operation));
    }

    /**
     * Changing the array given to a matrix operation does not change it.
     */
    @Test
    void matrix_whenGivenArrayChanges_keepsValues() {
        final var values = new double[MATRIX_LENGTH];
        final var operation = TransformOperation.matrix(NAME, values);

        values[0] = FILL;

        assertArrayEquals(new double[MATRIX_LENGTH], operation.getValues());
        assertArrayEquals(new double[MATRIX_LENGTH], matrixOf(operation));
    }

    /**
     * Changing the returned values does not change the operation.
     */
    @Test
    void getValues_whenReturnedArrayChanges_keepsValues() {
        final var operation = TransformOperation.translation(NAME, 1.0, 2.0, 3.0);

        operation.getValues()[0] = FILL;

        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, operation.getValues());
    }

    /**
     * The matrix is written at the offset and the rest of the array is not touched.
     */
    @Test
    void getMatrix_whenOffset_writesOnlyItsRange() {
        final var operation = TransformOperation.scale(NAME, 2.0, 3.0, 4.0);
        final var result = new double[MATRIX_LENGTH + 2 * OFFSET];
        Arrays.fill(result, FILL);

        operation.getMatrix(result, OFFSET);

        assertArrayEquals(matrixOf(operation), Arrays.copyOfRange(result, OFFSET, OFFSET + MATRIX_LENGTH));
        assertArrayEquals(new double[]{FILL, FILL}, Arrays.copyOfRange(result, 0, OFFSET));
        assertArrayEquals(new double[]{FILL, FILL},
                Arrays.copyOfRange(result, OFFSET + MATRIX_LENGTH, result.length));
    }

    /**
     * A matrix that does not fit in the array is rejected without writing.
     *
     * @param offset offset that does not leave room for the matrix.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void getMatrix_whenDoesNotFit_throwsIllegalArgumentException(final int offset) {
        final var operation = TransformOperation.scale(NAME, 2.0, 3.0, 4.0);
        final var result = new double[MATRIX_LENGTH];

        assertThrows(IllegalArgumentException.class, () -> operation.getMatrix(result, offset));
        assertArrayEquals(new double[MATRIX_LENGTH], result);
    }

    /**
     * A null result is rejected.
     */
    @Test
    void getMatrix_whenResultIsNull_throwsIllegalArgumentException() {
        final var operation = TransformOperation.scale(NAME, 2.0, 3.0, 4.0);

        assertThrows(IllegalArgumentException.class, () -> operation.getMatrix(null, 0));
    }

    /**
     * An axis whose norm is zero or not finite is rejected.
     *
     * @param x x coordinate of the axis.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.NaN, Double.POSITIVE_INFINITY})
    void axisRotation_whenInvalidAxis_throwsIllegalArgumentException(final double x) {
        assertThrows(IllegalArgumentException.class,
                () -> TransformOperation.axisRotation(NAME, x, 0.0, 0.0, 1.0));
    }

    /**
     * A quaternion whose norm is zero or not finite is rejected.
     *
     * @param a scalar part of the quaternion.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.NaN, Double.NEGATIVE_INFINITY})
    void quaternionRotation_whenInvalidQuaternion_throwsIllegalArgumentException(final double a) {
        assertThrows(IllegalArgumentException.class,
                () -> TransformOperation.quaternionRotation(NAME, a, 0.0, 0.0, 0.0));
    }

    /**
     * A matrix array with a wrong length is rejected.
     *
     * @param length wrong length.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, MATRIX_LENGTH - 1, MATRIX_LENGTH + 1})
    void matrix_whenWrongLength_throwsIllegalArgumentException(final int length) {
        final var values = new double[length];

        assertThrows(IllegalArgumentException.class, () -> TransformOperation.matrix(NAME, values));
    }

    /**
     * A null matrix is rejected.
     */
    @Test
    void matrix_whenNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> TransformOperation.matrix(NAME, null));
    }

    /**
     * Gets the matrix of an operation.
     *
     * @param operation operation.
     * @return its matrix.
     */
    private static double[] matrixOf(final TransformOperation operation) {
        final var result = new double[MATRIX_LENGTH];
        operation.getMatrix(result, 0);
        return result;
    }
}
