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
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.Transform4x4;
import com.irurueta.statistics.UniformRandomizer;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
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
     * Angle of a skew whose tangent is 1.
     */
    private static final double SKEW_ANGLE = Math.PI / 4.0;

    /**
     * Number of values of a skew.
     */
    private static final int SKEW_LENGTH = 7;

    /**
     * Number of values of a look-at.
     */
    private static final int LOOK_AT_LENGTH = 9;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a rotation.
     */
    private static final int ROTATION_LENGTH = 4;

    /**
     * Number of values of the scratch array.
     */
    private static final int SCRATCH_LENGTH = 16;

    /**
     * Number of evaluations before measuring allocations.
     */
    private static final int WARM_UP = 20000;

    /**
     * Number of evaluations whose allocations are measured.
     */
    private static final int ITERATIONS = 100000;

    /**
     * Identity matrix.
     */
    private static final double[] IDENTITY = {
            1.0, 0.0, 0.0, 0.0,
            0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0, 0.0,
            0.0, 0.0, 0.0, 1.0};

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
     * An axis of zero gives no rotation and keeps the angle.
     */
    @Test
    void axisRotation_whenAxisIsZero_returnsIdentityAndKeepsValues() {
        final var operation = TransformOperation.axisRotation(NAME, 0.0, 0.0, 0.0, Math.PI / 2.0);

        assertArrayEquals(IDENTITY, matrixOf(operation));
        assertArrayEquals(new double[]{0.0, 0.0, 0.0, Math.PI / 2.0}, operation.getValues());
    }

    /**
     * An axis whose norm is not finite is rejected.
     *
     * @param x x coordinate of the axis.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY})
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
     * A skew of 45 degrees that moves along x what is far along y.
     */
    @Test
    void skew_whenCreated_returnsTypeNameValuesAndMatrix() {
        final var operation = TransformOperation.skew(NAME, SKEW_ANGLE, new double[]{0.0, 2.0, 0.0},
                new double[]{3.0, 0.0, 0.0});

        assertEquals(TransformOperation.Type.SKEW, operation.getType());
        assertEquals(NAME, operation.getName());
        assertArrayEquals(new double[]{SKEW_ANGLE, 0.0, 2.0, 0.0, 3.0, 0.0, 0.0}, operation.getValues());
        assertArrayEquals(new double[]{
                1.0, 0.0, 0.0, 0.0,
                1.0, 1.0, 0.0, 0.0,
                0.0, 0.0, 1.0, 0.0,
                0.0, 0.0, 0.0, 1.0}, matrixOf(operation), ERROR);
    }

    /**
     * A skew with a zero axis is the identity.
     */
    @Test
    void skew_whenAxisIsZero_returnsIdentity() {
        final var zero = new double[VECTOR_LENGTH];
        final var axis = new double[]{1.0, 0.0, 0.0};

        assertArrayEquals(IDENTITY, matrixOf(TransformOperation.skew(NAME, SKEW_ANGLE, zero, axis)));
        assertArrayEquals(IDENTITY, matrixOf(TransformOperation.skew(NAME, SKEW_ANGLE, axis, zero)));
    }

    /**
     * Null arrays, wrong lengths and values that are not finite are rejected.
     */
    @Test
    void skew_whenInvalidArguments_throwsIllegalArgumentException() {
        final var axis = new double[]{1.0, 0.0, 0.0};
        final var wrong = new double[ROTATION_LENGTH];
        final var notFinite = new double[]{1.0, Double.NaN, 0.0};

        assertThrows(IllegalArgumentException.class, () -> TransformOperation.skew(NAME, Double.NaN, axis, axis));
        assertThrows(IllegalArgumentException.class, () -> TransformOperation.skew(NAME, 1.0, null, axis));
        assertThrows(IllegalArgumentException.class, () -> TransformOperation.skew(NAME, 1.0, wrong, axis));
        assertThrows(IllegalArgumentException.class, () -> TransformOperation.skew(NAME, 1.0, axis, null));
        assertThrows(IllegalArgumentException.class, () -> TransformOperation.skew(NAME, 1.0, axis, notFinite));
    }

    /**
     * An object placed on the x axis that looks at the origin with y up has its -Z axis towards -x.
     */
    @Test
    void lookAt_whenCreated_returnsTypeNameValuesAndMatrix() {
        final var operation = TransformOperation.lookAt(NAME, new double[]{5.0, 0.0, 0.0},
                new double[VECTOR_LENGTH], new double[]{0.0, 2.0, 0.0});

        assertEquals(TransformOperation.Type.LOOK_AT, operation.getType());
        assertEquals(NAME, operation.getName());
        assertArrayEquals(new double[]{5.0, 0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 2.0, 0.0}, operation.getValues());
        assertArrayEquals(new double[]{
                0.0, 0.0, -1.0, 0.0,
                0.0, 1.0, 0.0, 0.0,
                1.0, 0.0, 0.0, 0.0,
                5.0, 0.0, 0.0, 1.0}, matrixOf(operation), ERROR);
    }

    /**
     * The inverse of a look-at maps the eye to the origin and the interest point to the -Z axis, with the up vector
     * in the half plane of positive y.
     */
    @Test
    void lookAt_whenInverted_mapsEyeToOriginAndInterestToMinusZ() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var eye = randomVector(randomizer);
        final var interest = randomVector(randomizer);
        final var up = randomVector(randomizer);
        final var distance = Math.sqrt(Math.pow(interest[0] - eye[0], 2) + Math.pow(interest[1] - eye[1], 2)
                + Math.pow(interest[2] - eye[2], 2));

        final var matrix = matrixOf(TransformOperation.lookAt(NAME, eye, interest, up));
        final var inverse = new double[MATRIX_LENGTH];

        assertTrue(Transform4x4.invert(matrix, 0, inverse, 0));
        assertArrayEquals(new double[VECTOR_LENGTH], transform(inverse, eye, 1.0), ERROR);
        assertArrayEquals(new double[]{0.0, 0.0, -distance}, transform(inverse, interest, 1.0), ERROR);
        final var localUp = transform(inverse, up, 0.0);
        assertEquals(0.0, localUp[0], ERROR);
        assertTrue(localUp[1] > 0.0);
    }

    /**
     * A look-at whose eye is the interest point, or whose up vector is zero or parallel to the direction, is the
     * identity.
     */
    @Test
    void lookAt_whenDegenerate_returnsIdentity() {
        final var eye = new double[]{1.0, 2.0, 3.0};
        final var interest = new double[]{1.0, 2.0, -3.0};
        final var up = new double[]{0.0, 1.0, 0.0};
        final var parallel = new double[]{0.0, 0.0, 2.0};

        assertArrayEquals(IDENTITY, matrixOf(TransformOperation.lookAt(NAME, eye, eye, up)));
        assertArrayEquals(IDENTITY,
                matrixOf(TransformOperation.lookAt(NAME, eye, interest, new double[VECTOR_LENGTH])));
        assertArrayEquals(IDENTITY, matrixOf(TransformOperation.lookAt(NAME, eye, interest, parallel)));
    }

    /**
     * Null arrays, wrong lengths and values that are not finite are rejected.
     */
    @Test
    void lookAt_whenInvalidArguments_throwsIllegalArgumentException() {
        final var vector = new double[]{1.0, 0.0, 0.0};
        final var wrong = new double[ROTATION_LENGTH];
        final var notFinite = new double[]{Double.POSITIVE_INFINITY, 0.0, 0.0};

        assertThrows(IllegalArgumentException.class,
                () -> TransformOperation.lookAt(NAME, null, vector, vector));
        assertThrows(IllegalArgumentException.class,
                () -> TransformOperation.lookAt(NAME, vector, wrong, vector));
        assertThrows(IllegalArgumentException.class,
                () -> TransformOperation.lookAt(NAME, vector, vector, notFinite));
    }

    /**
     * Changing the arrays given to a skew or a look-at does not change them.
     */
    @Test
    void getValues_whenGivenArraysOfSkewAndLookAtChange_keepsValues() {
        final var eye = new double[]{5.0, 0.0, 0.0};
        final var interest = new double[VECTOR_LENGTH];
        final var up = new double[]{0.0, 1.0, 0.0};
        final var skew = TransformOperation.skew(NAME, SKEW_ANGLE, eye, up);
        final var lookAt = TransformOperation.lookAt(NAME, eye, interest, up);
        final var skewValues = skew.getValues();
        final var lookAtValues = lookAt.getValues();

        eye[0] = FILL;
        interest[0] = FILL;
        up[0] = FILL;

        assertArrayEquals(skewValues, skew.getValues());
        assertArrayEquals(lookAtValues, lookAt.getValues());
    }

    /**
     * A node transform multiplies the matrices of a look-at and a skew in order.
     */
    @Test
    void getMatrix_whenNodeTransformOfSkewAndLookAt_returnsProduct() {
        final var lookAt = TransformOperation.lookAt(NAME, new double[]{5.0, 0.0, 0.0},
                new double[VECTOR_LENGTH], new double[]{0.0, 1.0, 0.0});
        final var skew = TransformOperation.skew(NAME, SKEW_ANGLE, new double[]{0.0, 1.0, 0.0},
                new double[]{1.0, 0.0, 0.0});

        final var transform = NodeTransform.ofOperations(List.of(lookAt, skew));

        final var expected = new double[MATRIX_LENGTH];
        Transform4x4.multiply(matrixOf(lookAt), 0, matrixOf(skew), 0, expected, 0);
        final var result = new double[MATRIX_LENGTH];
        transform.getMatrix(result, 0);
        assertArrayEquals(expected, result, ERROR);
    }

    /**
     * Every type computes from its values, at any offset, the matrix of the operation.
     *
     * @param type type of the operation.
     */
    @ParameterizedTest
    @EnumSource(TransformOperation.Type.class)
    void computeMatrix_whenOffsets_matchesOperation(final TransformOperation.Type type) {
        final var operation = sampleOperation(type);
        final var count = TransformOperation.getValueCount(type);
        final var values = new double[count + 2 * OFFSET];
        Arrays.fill(values, FILL);
        operation.copyValues(values, OFFSET);
        final var result = new double[MATRIX_LENGTH + 2 * OFFSET];
        Arrays.fill(result, FILL);
        final var scratch = new double[SCRATCH_LENGTH];
        Arrays.fill(scratch, FILL);

        TransformOperation.computeMatrix(type, values, OFFSET, result, OFFSET, scratch);

        assertEquals(operation.getValues().length, count);
        assertArrayEquals(operation.getValues(), Arrays.copyOfRange(values, OFFSET, OFFSET + count));
        assertArrayEquals(matrixOf(operation), Arrays.copyOfRange(result, OFFSET, OFFSET + MATRIX_LENGTH));
        assertArrayEquals(new double[]{FILL, FILL}, Arrays.copyOfRange(result, 0, OFFSET));
        assertArrayEquals(new double[]{FILL, FILL},
                Arrays.copyOfRange(result, OFFSET + MATRIX_LENGTH, result.length));
    }

    /**
     * A rotation, a skew or a look-at whose values are all zero is the identity.
     *
     * @param type type of the operation.
     */
    @ParameterizedTest
    @EnumSource(value = TransformOperation.Type.class,
            names = {"AXIS_ROTATION", "QUATERNION_ROTATION", "SKEW", "LOOK_AT"})
    void computeMatrix_whenAxisIsZero_returnsIdentity(final TransformOperation.Type type) {
        final var result = new double[MATRIX_LENGTH];
        Arrays.fill(result, FILL);

        TransformOperation.computeMatrix(type, new double[TransformOperation.getValueCount(type)], 0, result, 0,
                new double[SCRATCH_LENGTH]);

        assertArrayEquals(IDENTITY, result, ERROR);
    }

    /**
     * A rotation, a skew or a look-at whose values are not numbers, except the angle, is the identity.
     *
     * @param type type of the operation.
     */
    @ParameterizedTest
    @EnumSource(value = TransformOperation.Type.class,
            names = {"AXIS_ROTATION", "QUATERNION_ROTATION", "SKEW", "LOOK_AT"})
    void computeMatrix_whenAxisIsNotFinite_returnsIdentity(final TransformOperation.Type type) {
        final var values = new double[TransformOperation.getValueCount(type)];
        Arrays.fill(values, Double.NaN);
        final var result = new double[MATRIX_LENGTH];

        TransformOperation.computeMatrix(type, values, 0, result, 0, new double[SCRATCH_LENGTH]);

        assertArrayEquals(IDENTITY, result, ERROR);
    }

    /**
     * Computing matrices repeatedly allocates no memory.
     */
    @Test
    void computeMatrix_whenEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var types = TransformOperation.Type.values();
        final var values = new double[types.length][];
        for (var i = 0; i < types.length; i++) {
            values[i] = sampleOperation(types[i]).getValues();
        }
        final var result = new double[MATRIX_LENGTH];
        final var scratch = new double[SCRATCH_LENGTH];
        final var threadId = Thread.currentThread().threadId();
        computeRepeatedly(types, values, WARM_UP, result, scratch);

        final var before = threads.getThreadAllocatedBytes(threadId);
        computeRepeatedly(types, values, ITERATIONS, result, scratch);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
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

    /**
     * Creates a random vector.
     *
     * @param randomizer randomizer.
     * @return vector.
     */
    private static double[] randomVector(final UniformRandomizer randomizer) {
        final var result = new double[VECTOR_LENGTH];
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            result[i] = randomizer.nextDouble(MIN_VALUE, MAX_VALUE);
        }
        return result;
    }

    /**
     * Applies a matrix to a point or a direction.
     *
     * @param matrix matrix in column-major order.
     * @param vector x, y and z.
     * @param w      1 for a point and 0 for a direction.
     * @return transformed x, y and z.
     */
    private static double[] transform(final double[] matrix, final double[] vector, final double w) {
        final var result = new double[VECTOR_LENGTH];
        for (var row = 0; row < VECTOR_LENGTH; row++) {
            result[row] = matrix[row] * vector[0] + matrix[MATRIX_SIZE + row] * vector[1]
                    + matrix[2 * MATRIX_SIZE + row] * vector[2] + matrix[VECTOR_LENGTH * MATRIX_SIZE + row] * w;
        }
        return result;
    }

    /**
     * Creates an operation of a type with random values.
     *
     * @param type type of the operation.
     * @return operation.
     */
    private static TransformOperation sampleOperation(final TransformOperation.Type type) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var first = randomVector(randomizer);
        final var second = randomVector(randomizer);
        final var third = randomVector(randomizer);
        final var angle = randomizer.nextDouble(-1.0, 1.0);
        return switch (type) {
            case TRANSLATION -> TransformOperation.translation(NAME, first[0], first[1], first[2]);
            case AXIS_ROTATION -> TransformOperation.axisRotation(NAME, first[0], first[1], first[2], angle);
            case QUATERNION_ROTATION ->
                    TransformOperation.quaternionRotation(NAME, first[0], first[1], first[2], angle);
            case SCALE -> TransformOperation.scale(NAME, first[0], first[1], first[2]);
            case MATRIX -> {
                final var values = IDENTITY.clone();
                System.arraycopy(first, 0, values, VECTOR_LENGTH * MATRIX_SIZE, VECTOR_LENGTH);
                yield TransformOperation.matrix(NAME, values);
            }
            case SKEW -> TransformOperation.skew(NAME, angle, first, second);
            case LOOK_AT -> TransformOperation.lookAt(NAME, first, second, third);
        };
    }

    /**
     * Computes the matrices of operations many times.
     *
     * @param types      types of the operations.
     * @param values     values of each operation.
     * @param iterations number of matrices to compute.
     * @param result     array where matrices are stored.
     * @param scratch    working array.
     */
    private static void computeRepeatedly(final TransformOperation.Type[] types, final double[][] values,
                                          final int iterations, final double[] result, final double[] scratch) {
        for (var i = 0; i < iterations; i++) {
            final var index = i % types.length;
            TransformOperation.computeMatrix(types[index], values[index], 0, result, 0, scratch);
        }
    }
}
