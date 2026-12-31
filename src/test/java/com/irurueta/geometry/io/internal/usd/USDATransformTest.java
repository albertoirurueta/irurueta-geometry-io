/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.ScenePose;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * Tests of {@link USDATransform}.
 */
class USDATransformTest {

    /**
     * Tolerance of computed values.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Name of a translation.
     */
    private static final String TRANSLATE = "xformOp:translate";

    /**
     * Name of the translation of a pivot.
     */
    private static final String PIVOT = "xformOp:translate:pivot";

    /**
     * Name of a scale.
     */
    private static final String SCALE = "xformOp:scale";

    /**
     * Name of a matrix.
     */
    private static final String TRANSFORM = "xformOp:transform";

    /**
     * Name of a quaternion.
     */
    private static final String ORIENT = "xformOp:orient";

    /**
     * Element of the order that resets the stack.
     */
    private static final String RESET = "!resetXformStack!";

    /**
     * Prefix of an inverted operation.
     */
    private static final String INVERT = "!invert!";

    /**
     * Right angle in degrees.
     */
    private static final long RIGHT_ANGLE = 90L;

    /**
     * Values of a translation.
     */
    private static final List<Long> VECTOR = List.of(1L, 2L, 3L);

    /**
     * Values of a scale.
     */
    private static final List<Long> FACTORS = List.of(2L, 3L, 4L);

    /**
     * Tolerance of values of an evaluated pose, which are floats and can be resampled.
     */
    private static final double POSE_TOLERANCE = 1e-5;

    /**
     * Time code of the first sample.
     */
    private static final double FIRST_TIME = 2.0;

    /**
     * Time code of the last sample.
     */
    private static final double LAST_TIME = 6.0;

    /**
     * Times before, at, between, at and after the samples.
     */
    private static final double[] TIMES = {0.0, FIRST_TIME, 3.0, 5.0, LAST_TIME, 9.0};

    /**
     * Name of a rotation around X.
     */
    private static final String ROTATE_X = "xformOp:rotateX";

    /**
     * Name of a rotation around Z.
     */
    private static final String ROTATE_Z = "xformOp:rotateZ";

    /**
     * Name of a rotation of three axes.
     */
    private static final String ROTATE_XYZ = "xformOp:rotateXYZ";

    /**
     * First quaternion, not normalized.
     */
    private static final double[] FIRST_QUATERNION = {2.0, 0.0, 0.0, 0.0};

    /**
     * Last quaternion, in the other hemisphere and not normalized.
     */
    private static final double[] LAST_QUATERNION = {-1.0, -2.0, -0.5, -1.5};

    /**
     * Values of the first sample of a translation.
     */
    private static final double[] FIRST_VECTOR = {1, 2, 3};

    /**
     * Values of the last sample of a translation.
     */
    private static final double[] LAST_VECTOR = {-3, 6, 11};

    /**
     * Values of the first sample of a matrix.
     */
    private static final double[] FIRST_MATRIX = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1};

    /**
     * Values of the last sample of a matrix.
     */
    private static final double[] LAST_MATRIX = {0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 2, 0, -3, 0, 5, 1};

    /**
     * Default values of an animated translation.
     */
    private static final List<Long> DEFAULT_VECTOR = List.of(7L, 8L, 9L);

    /**
     * Time between the samples.
     */
    private static final double MIDDLE_TIME = 3.0;

    /**
     * Time between the samples, halfway.
     */
    private static final double HALF_TIME = 4.0;

    /**
     * Time after the samples.
     */
    private static final double AFTER_TIME = 9.0;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Number of rotations of an operation of three axes, and position of the angle of an axis rotation.
     */
    private static final int AXES = 3;

    /**
     * A translation goes to the last column.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenTranslate_returnsTranslation() throws GeometryDataException {
        final var result = single(TRANSLATE, List.of(1L, 2.0, 3L));

        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1}, result, TOLERANCE);
    }

    /**
     * A scale goes to the diagonal.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenScale_returnsScale() throws GeometryDataException {
        final var result = single(SCALE, FACTORS);

        assertArrayEquals(new double[]{2, 0, 0, 0, 0, 3, 0, 0, 0, 0, 4, 0, 0, 0, 0, 1}, result, TOLERANCE);
    }

    /**
     * A rotation around one axis is given in degrees.
     *
     * @param name    name of the operation.
     * @param columns expected columns of the rotation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({
            "xformOp:rotateX, 1 0 0  0 0 1  0 -1 0",
            "xformOp:rotateY, 0 0 -1  0 1 0  1 0 0",
            "xformOp:rotateZ, 0 1 0  -1 0 0  0 0 1"
    })
    void matrix_whenAxisRotation_returnsRotation(final String name, final String columns)
            throws GeometryDataException {
        final var result = single(name, RIGHT_ANGLE);

        assertArrayEquals(rotation(columns), result, TOLERANCE);
    }

    /**
     * The letters of a rotation give the order in which the rotations are applied.
     *
     * @param name    name of the operation.
     * @param columns expected columns of the rotation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({
            "xformOp:rotateXYZ, 0 0 -1  0 1 0  1 0 0",
            "xformOp:rotateXZY, 0 1 0  1 0 0  0 0 -1",
            "xformOp:rotateYXZ, -1 0 0  0 0 1  0 1 0",
            "xformOp:rotateYZX, 0 1 0  -1 0 0  0 0 1",
            "xformOp:rotateZXY, 1 0 0  0 0 1  0 -1 0",
            "xformOp:rotateZYX, 0 0 1  0 -1 0  1 0 0"
    })
    void matrix_whenEulerRotation_appliesAxesInOrder(final String name, final String columns)
            throws GeometryDataException {
        final var result = single(name, List.of(RIGHT_ANGLE, RIGHT_ANGLE, RIGHT_ANGLE));

        assertArrayEquals(rotation(columns), result, TOLERANCE);
    }

    /**
     * The values of a rotation are the angles of X, Y and Z whatever the order.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenOnlyOneAngle_takesItByAxis() throws GeometryDataException {
        final var result = single("xformOp:rotateZYX", List.of(RIGHT_ANGLE, 0L, 0L));

        assertArrayEquals(rotation("1 0 0  0 0 1  0 -1 0"), result, TOLERANCE);
    }

    /**
     * A quaternion has the scalar first and does not need to be normalized.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenOrient_readsScalarFirst() throws GeometryDataException {
        final var result = single(ORIENT, List.of(1L, 0L, 0L, 1L));

        assertArrayEquals(rotation("0 1 0  -1 0 0  0 0 1"), result, TOLERANCE);
    }

    /**
     * A single matrix gives exactly the values of the file.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenSingleTransform_returnsExactValues() throws GeometryDataException {
        final var rows = List.of(List.of(0.1, 0.2, 0.3, 0.4), List.of(0.5, 0.6, 0.7, 0.8),
                List.of(0.9, 1.1, 1.2, 1.3), List.of(1.4, 1.5, 1.6, 1.7));

        final var result = single(TRANSFORM, rows);

        assertArrayEquals(new double[]{0.1, 0.2, 0.3, 0.4, 0.5, 0.6, 0.7, 0.8, 0.9, 1.1, 1.2, 1.3, 1.4, 1.5, 1.6,
                1.7}, result, 0.0);
    }

    /**
     * The first operation of the order is the outermost one.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenSeveralOperations_multipliesInOrder() throws GeometryDataException {
        final var transform = create();
        transform.put(TRANSLATE, VECTOR);
        transform.put(SCALE, FACTORS);

        transform.setOrder(List.of(TRANSLATE, SCALE));
        final var translated = transform.matrix();
        transform.setOrder(List.of(SCALE, TRANSLATE));
        final var scaled = transform.matrix();

        assertArrayEquals(new double[]{2, 0, 0, 0, 0, 3, 0, 0, 0, 0, 4, 0, 1, 2, 3, 1}, translated, TOLERANCE);
        assertArrayEquals(new double[]{2, 0, 0, 0, 0, 3, 0, 0, 0, 0, 4, 0, 2, 6, 12, 1}, scaled, TOLERANCE);
    }

    /**
     * A rotation around a pivot uses the inverse of the translation of the pivot, and the order can come first.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenPivot_rotatesAroundIt() throws GeometryDataException {
        final var transform = create();
        transform.setOrder(List.of(PIVOT, "xformOp:rotateXYZ", INVERT + PIVOT));
        transform.put(PIVOT, List.of(1L, 0L, 0L));
        transform.put("xformOp:rotateXYZ", List.of(0L, 0L, RIGHT_ANGLE));

        final var result = transform.matrix();

        assertArrayEquals(new double[]{0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 1, -1, 0, 1}, result, TOLERANCE);
    }

    /**
     * Operations that are not in the order are ignored, also those of a type that is not supported.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenOperationNotInOrder_ignoresIt() throws GeometryDataException {
        final var transform = create();
        transform.put(TRANSLATE, VECTOR);
        transform.put("xformOp:shear", "anything");

        assertNull(transform.matrix());
        assertFalse(transform.resetsStack());
    }

    /**
     * An operation without value is the identity, even inverted.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenOperationWithoutValue_isIdentity() throws GeometryDataException {
        final var transform = create();
        transform.put(SCALE, null);
        transform.setOrder(List.of(SCALE, INVERT + SCALE));

        assertArrayEquals(rotation("1 0 0  0 1 0  0 0 1"), transform.matrix(), 0.0);
    }

    /**
     * What comes before the reset of the stack is ignored, even if it is missing.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenReset_ignoresWhatIsBefore() throws GeometryDataException {
        final var transform = create();
        transform.put(TRANSLATE, VECTOR);
        transform.setOrder(List.of("xformOp:missing", RESET, TRANSLATE));

        final var result = transform.matrix();

        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1}, result, TOLERANCE);
        assertTrue(transform.resetsStack());
    }

    /**
     * A reset alone applies no operation.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenOnlyReset_returnsNull() throws GeometryDataException {
        final var transform = create();
        transform.setOrder(List.of(RESET));

        assertNull(transform.matrix());
        assertTrue(transform.resetsStack());
    }

    /**
     * An order that is not a list is ignored.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void setOrder_whenNotList_isIgnored() throws GeometryDataException {
        final var transform = create();
        transform.setOrder(null);

        assertNull(transform.matrix());
    }

    /**
     * An operation of the order that was not received fails, naming it.
     */
    @Test
    void matrix_whenMissingOperation_throwsGeometryDataException() {
        final var transform = create();
        transform.setOrder(List.of(TRANSLATE));

        final var message = assertThrows(GeometryDataException.class, transform::matrix).getMessage();

        assertTrue(message.contains("Missing"));
        assertTrue(message.contains(TRANSLATE));
    }

    /**
     * An operation of the order whose type is not supported fails, naming it.
     *
     * @param name name of the operation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:shear", "xformOp:translateX", "translate"})
    void matrix_whenUnknownOperation_throwsGeometryDataException(final String name) throws GeometryDataException {
        final var transform = create();
        transform.put(name, VECTOR);
        transform.setOrder(List.of(name));

        final var message = assertThrows(GeometryDataException.class, transform::matrix).getMessage();

        assertTrue(message.contains("Unsupported"));
        assertTrue(message.contains(name));
    }

    /**
     * Inverting an operation without inverse fails, naming it.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenSingularInverted_throwsGeometryDataException() throws GeometryDataException {
        final var transform = create();
        transform.put(SCALE, List.of(0L, 1L, 1L));
        transform.setOrder(List.of(INVERT + SCALE));

        final var message = assertThrows(GeometryDataException.class, transform::matrix).getMessage();

        assertTrue(message.contains("invert"));
        assertTrue(message.contains(SCALE));
    }

    /**
     * A wrong number of values fails, naming the operation and the expected number.
     *
     * @param name     name of the operation.
     * @param expected number of values it needs.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:translate, 3", "xformOp:rotateX, 1", "xformOp:orient, 4", "xformOp:transform, 16"})
    void put_whenWrongNumberOfValues_throwsGeometryDataException(final String name, final int expected) {
        final var transform = create();
        final var values = Collections.nCopies(expected + 1, 1L);

        final var message = assertThrows(GeometryDataException.class, () -> transform.put(name, values))
                .getMessage();

        assertTrue(message.contains(name));
        assertTrue(message.contains(Integer.toString(expected)));
    }

    /**
     * A value that is not a number fails, naming the operation.
     */
    @Test
    void put_whenNotNumbers_throwsGeometryDataException() {
        final var transform = create();

        final var matrix = assertThrows(GeometryDataException.class, () -> transform.put(TRANSFORM, "x"))
                .getMessage();
        final var vector = assertThrows(GeometryDataException.class, () -> transform.put(TRANSLATE, "x"))
                .getMessage();

        assertTrue(matrix.contains("matrix"));
        assertTrue(vector.contains(TRANSLATE));
    }

    /**
     * A value that is not finite fails, naming the operation.
     */
    @Test
    void put_whenNotFinite_throwsGeometryDataException() {
        final var transform = create();
        final var values = List.of(1.0, Double.POSITIVE_INFINITY, Double.NaN);

        final var message = assertThrows(GeometryDataException.class, () -> transform.put(TRANSLATE, values))
                .getMessage();

        assertTrue(message.contains(TRANSLATE));
        assertTrue(message.contains("not finite"));
    }

    /**
     * A quaternion that is zero, or too large to have a norm, fails.
     *
     * @param value value of the four components.
     */
    @ParameterizedTest
    @CsvSource({"0.0", "1e200"})
    void put_whenInvalidQuaternion_throwsGeometryDataException(final double value) {
        final var transform = create();
        final var values = Arrays.asList(value, value, value, value);

        final var message = assertThrows(GeometryDataException.class, () -> transform.put(ORIENT, values))
                .getMessage();

        assertTrue(message.contains(ORIENT));
    }

    /**
     * Without samples the node has exactly the matrix of the static reading and no curves.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenNoSamples_returnsMatrixWithoutCurves() throws GeometryDataException {
        final var transform = create();
        transform.put(TRANSLATE, VECTOR);
        transform.setOrder(List.of(TRANSLATE));

        final var result = transform.animate(null);

        assertEquals(NodeTransform.Type.MATRIX, result.transform().getType());
        assertArrayEquals(transform.matrix(), matrixOf(result.transform()), 0.0);
        assertTrue(result.curves().isEmpty());
    }

    /**
     * A prim whose applied operations have no samples and no values has the identity.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenNoAppliedSamples_returnsIdentity() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.putSamples(SCALE, new USDASamples(SCALE, GeometryDataException::new));
        transform.setOrder(List.of(TRANSLATE, RESET, SCALE));
        final var empty = create();

        final var result = transform.animate(timeline());

        assertArrayEquals(rotation("1 0 0  0 1 0  0 0 1"), matrixOf(result.transform()), 0.0);
        assertTrue(result.curves().isEmpty());
        assertArrayEquals(rotation("1 0 0  0 1 0  0 0 1"), transform.matrix(), 0.0);
        assertArrayEquals(rotation("1 0 0  0 1 0  0 0 1"), matrixOf(empty.animate(null).transform()), 0.0);
    }

    /**
     * The static matrix uses the default value, and the earliest sample without one.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void matrix_whenSamples_usesDefaultOrEarliestSample() throws GeometryDataException {
        final var samples = samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR);
        final var sampled = create();
        sampled.putSamples(TRANSLATE, samples);
        sampled.setOrder(List.of(TRANSLATE));
        final var both = create();
        both.putSamples(TRANSLATE, samples);
        both.put(TRANSLATE, DEFAULT_VECTOR);
        both.setOrder(List.of(TRANSLATE));

        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1}, sampled.matrix(), TOLERANCE);
        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 7, 8, 9, 1}, both.matrix(), TOLERANCE);
    }

    /**
     * The rest transform has the default value, and the channels have the samples.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenDefaultAndSamples_restsAtDefault() throws GeometryDataException {
        final var transform = create();
        transform.put(TRANSLATE, DEFAULT_VECTOR);
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.setOrder(List.of(TRANSLATE));

        final var result = transform.animate(timeline());

        assertArrayEquals(transform.matrix(), matrixOf(result.transform()), TOLERANCE);
        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 3, 5, 1}, evaluate(result, MIDDLE_TIME),
                POSE_TOLERANCE);
    }

    /**
     * Translations, inverted or not, are linear between samples and held outside them.
     *
     * @param element element of the order.
     * @param sign    sign of the translation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:translate, 1", "!invert!xformOp:translate, -1"})
    void animate_whenTranslate_interpolatesLinearly(final String element, final double sign)
            throws GeometryDataException {
        assertAnimation(TRANSLATE, element, FIRST_VECTOR, LAST_VECTOR);
        final var transform = create();
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.setOrder(List.of(element));

        final var result = evaluate(transform.animate(timeline()), MIDDLE_TIME);

        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, sign * 3, sign * 5, 1}, result,
                POSE_TOLERANCE);
    }

    /**
     * Scales and matrices are linearly interpolated, value by value.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenScaleOrTransform_interpolatesLinearly() throws GeometryDataException {
        assertAnimation(SCALE, SCALE, FIRST_VECTOR, LAST_VECTOR);
        assertAnimation(TRANSFORM, TRANSFORM, FIRST_MATRIX, LAST_MATRIX);
    }

    /**
     * Angles of rotations around one axis are interpolated, also inverted ones.
     *
     * @param name name of the operation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:rotateX", "xformOp:rotateY", "xformOp:rotateZ"})
    void animate_whenAxisRotation_interpolatesAngle(final String name) throws GeometryDataException {
        assertAnimation(name, name, new double[]{10}, new double[]{300});
        assertAnimation(name, INVERT + name, new double[]{10}, new double[]{300});
    }

    /**
     * The three angles of a rotation are interpolated on their own, in the order of the rotation, also inverted.
     *
     * @param name name of the operation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:rotateXYZ", "xformOp:rotateXZY", "xformOp:rotateYXZ", "xformOp:rotateYZX",
            "xformOp:rotateZXY", "xformOp:rotateZYX"})
    void animate_whenEulerRotation_interpolatesEachAngle(final String name) throws GeometryDataException {
        final var first = new double[]{10, -20, 30};
        final var last = new double[]{200, 80, -90};

        assertAnimation(name, name, first, last);
        assertAnimation(name, INVERT + name, first, last);
    }

    /**
     * A rotation of three axes gives three operations whose angle in radians is animated.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenEulerRotation_createsThreeRadianChannels() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(ROTATE_XYZ, samples(ROTATE_XYZ, new double[]{10, 20, 30}, new double[]{40, 50, 60}));
        transform.setOrder(List.of(ROTATE_XYZ));

        final var result = transform.animate(timeline());

        assertEquals(AXES, result.curves().size());
        final var first = result.curves().get(0);
        assertEquals(AnimationChannel.Property.OPERATION, first.property());
        assertEquals(0, first.operation());
        assertEquals(AXES, first.firstComponent());
        assertArrayEquals(new double[]{Math.toRadians(30), Math.toRadians(60)}, first.curve().values(), TOLERANCE);
        assertEquals(AnimationTarget.ofOperation(1, 0, AXES, 1), first.target(1));
    }

    /**
     * An animated pivot moves the translation and its inverse, so that the rotation is around it.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenAnimatedPivot_rotatesAroundIt() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(PIVOT, samples(PIVOT, new double[]{1, 0, 0}, new double[]{3, 0, 0}));
        transform.put(ROTATE_Z, RIGHT_ANGLE);
        transform.setOrder(List.of(PIVOT, ROTATE_Z, INVERT + PIVOT));

        final var result = transform.animate(timeline());

        assertEquals(2, result.curves().size());
        assertArrayEquals(new double[]{0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 1, -1, 0, 1},
                evaluate(result, 0.0), POSE_TOLERANCE);
        assertArrayEquals(new double[]{0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 2, -2, 0, 1},
                evaluate(result, HALF_TIME), POSE_TOLERANCE);
        assertArrayEquals(new double[]{0, 1, 0, 0, -1, 0, 0, 0, 0, 0, 1, 0, 3, -3, 0, 1},
                evaluate(result, AFTER_TIME), POSE_TOLERANCE);
    }

    /**
     * In the plain order translate, orient, scale an animated orient gives translation, rotation and scale, and it
     * follows the spherical interpolation.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenPlainOrient_usesTranslationRotationScale() throws GeometryDataException {
        final var order = List.of(TRANSLATE, ORIENT, SCALE);
        final var transform = create();
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.putSamples(ORIENT, samples(ORIENT, FIRST_QUATERNION, LAST_QUATERNION));
        transform.put(SCALE, FACTORS);
        transform.setOrder(order);

        final var result = transform.animate(timeline());

        assertEquals(NodeTransform.Type.TRANSLATION_ROTATION_SCALE, result.transform().getType());
        assertArrayEquals(transform.matrix(), matrixOf(result.transform()), TOLERANCE);
        assertEquals(List.of(AnimationChannel.Property.TRANSLATION, AnimationChannel.Property.ROTATION),
                result.curves().stream().map(USDATransform.Curve::property).toList());
        assertEquals(AnimationTarget.of(AnimationChannel.Property.ROTATION, 0), result.curves().get(1).target(0));
        for (final var time : TIMES) {
            final var fraction = fraction(time);
            final var expected = create();
            expected.put(TRANSLATE, toList(interpolate(FIRST_VECTOR, LAST_VECTOR, fraction)));
            expected.put(ORIENT, toList(slerp(fraction)));
            expected.put(SCALE, FACTORS);
            expected.setOrder(order);
            assertArrayEquals(expected.matrix(), evaluate(result, time), POSE_TOLERANCE);
        }
    }

    /**
     * Operations can be missing from the plain order.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenOrientAndScale_animatesBoth() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(ORIENT, samples(ORIENT, FIRST_QUATERNION, LAST_QUATERNION));
        transform.putSamples(SCALE, samples(SCALE, FIRST_VECTOR, LAST_VECTOR));
        transform.setOrder(List.of(ORIENT, SCALE));

        final var result = transform.animate(timeline());

        assertEquals(List.of(AnimationChannel.Property.ROTATION, AnimationChannel.Property.SCALE),
                result.curves().stream().map(USDATransform.Curve::property).toList());
    }

    /**
     * Out of the plain order, or inverted, the orient is an operation resampled to follow the spherical
     * interpolation.
     *
     * @param order order of the operations, separated by spaces.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({
            "xformOp:scale xformOp:orient",
            "xformOp:orient xformOp:translate",
            "!invert!xformOp:orient",
            "xformOp:translate xformOp:orient !invert!xformOp:translate",
            "xformOp:rotateX xformOp:orient"
    })
    void animate_whenOrientNotPlain_resamplesOperation(final String order) throws GeometryDataException {
        final var elements = List.of(order.split(" "));
        final var transform = create();
        transform.put(TRANSLATE, VECTOR);
        transform.put(SCALE, FACTORS);
        transform.put(ROTATE_X, RIGHT_ANGLE);
        transform.putSamples(ORIENT, samples(ORIENT, FIRST_QUATERNION, LAST_QUATERNION));
        transform.setOrder(elements);

        final var result = transform.animate(timeline());

        assertEquals(NodeTransform.Type.OPERATIONS, result.transform().getType());
        assertArrayEquals(transform.matrix(), matrixOf(result.transform()), TOLERANCE);
        for (final var time : TIMES) {
            final var expected = create();
            expected.put(TRANSLATE, VECTOR);
            expected.put(SCALE, FACTORS);
            expected.put(ROTATE_X, RIGHT_ANGLE);
            expected.put(ORIENT, toList(slerp(fraction(time))));
            expected.setOrder(elements);
            assertArrayEquals(expected.matrix(), evaluate(result, time), POSE_TOLERANCE);
        }
    }

    /**
     * An orient that is not animated in the plain order keeps the list of operations.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenOrientNotAnimated_usesOperations() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.put(ORIENT, List.of(1L, 0L, 0L, 1L));
        transform.setOrder(List.of(TRANSLATE, ORIENT));

        final var result = transform.animate(timeline());

        assertEquals(NodeTransform.Type.OPERATIONS, result.transform().getType());
        assertEquals(1, result.curves().size());
    }

    /**
     * Operations before the reset of the stack are not animated.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenReset_ignoresWhatIsBefore() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(SCALE, samples(SCALE, FIRST_VECTOR, LAST_VECTOR));
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.setOrder(List.of(SCALE, RESET, TRANSLATE));

        final var result = transform.animate(timeline());

        assertEquals(1, result.curves().size());
        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, -3, 6, 11, 1},
                evaluate(result, LAST_TIME), POSE_TOLERANCE);
    }

    /**
     * An animated inverted scale or matrix fails, but its static matrix does not.
     *
     * @param name name of the operation.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:scale", "xformOp:transform"})
    void animate_whenInvertedScaleOrTransform_throwsGeometryDataException(final String name)
            throws GeometryDataException {
        final var values = SCALE.equals(name) ? FIRST_VECTOR : FIRST_MATRIX;
        final var transform = create();
        transform.putSamples(name, samples(name, values, values));
        transform.setOrder(List.of(INVERT + name));

        final var message = animationError(transform);

        assertTrue(message.contains("not linear"));
        assertTrue(message.contains(name));
        assertEquals(MATRIX_LENGTH, transform.matrix().length);
    }

    /**
     * A blocked sample fails with animation. If it is the earliest one and there is no default, the static operation
     * is the identity.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenBlockedSample_throwsGeometryDataException() throws GeometryDataException {
        final var samples = new USDASamples(TRANSLATE, GeometryDataException::new);
        samples.begin(FIRST_TIME);
        samples.addToken(null);
        samples.end();
        final var transform = create();
        transform.putSamples(TRANSLATE, samples);
        transform.setOrder(List.of(TRANSLATE));

        assertTrue(animationError(transform).contains("blocked"));
        assertArrayEquals(rotation("1 0 0  0 1 0  0 0 1"), transform.matrix(), 0.0);
    }

    /**
     * Samples that are tokens fail in both readings.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenTokenSample_throwsGeometryDataException() throws GeometryDataException {
        final var samples = new USDASamples(TRANSLATE, GeometryDataException::new);
        samples.begin(FIRST_TIME);
        samples.addToken("x");
        samples.end();
        final var transform = create();
        transform.putSamples(TRANSLATE, samples);
        transform.setOrder(List.of(TRANSLATE));

        assertTrue(animationError(transform).contains("numeric"));
        assertTrue(assertThrows(GeometryDataException.class, transform::matrix).getMessage().contains("numeric"));
    }

    /**
     * Samples with a wrong number of values fail in both readings, naming the operation.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenWrongNumberOfValues_throwsGeometryDataException() throws GeometryDataException {
        final var transform = create();
        transform.putSamples(TRANSLATE, samples(TRANSLATE, new double[]{1, 2}, new double[]{3, 4}));
        transform.setOrder(List.of(TRANSLATE));

        final var animated = animationError(transform);
        final var still = assertThrows(GeometryDataException.class, transform::matrix).getMessage();

        assertTrue(animated.contains(TRANSLATE));
        assertTrue(animated.contains("3 numbers"));
        assertTrue(still.contains("3 numbers"));
    }

    /**
     * A sample with a zero quaternion fails, in the plain order and out of it.
     *
     * @param order order of the operations.
     * @throws GeometryDataException never.
     */
    @ParameterizedTest
    @CsvSource({"xformOp:orient", "!invert!xformOp:orient"})
    void animate_whenZeroQuaternion_throwsGeometryDataException(final String order) throws GeometryDataException {
        final var transform = create();
        transform.putSamples(ORIENT, samples(ORIENT, FIRST_QUATERNION, new double[QUATERNION_LENGTH]));
        transform.setOrder(List.of(order));

        assertTrue(animationError(transform).contains("quaternion"));
    }

    /**
     * Unsupported and missing operations fail with animation too.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenUnsupportedOrMissingOperation_throwsGeometryDataException() throws GeometryDataException {
        final var samples = samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR);
        final var unsupported = create();
        unsupported.putSamples("xformOp:shear", samples);
        unsupported.setOrder(List.of("xformOp:shear"));
        final var missing = create();
        missing.putSamples(TRANSLATE, samples);
        missing.setOrder(List.of(TRANSLATE, SCALE));

        assertTrue(animationError(unsupported).contains("Unsupported"));
        assertTrue(animationError(missing).contains("Missing"));
    }

    /**
     * A singular operation that is not animated and has to be inverted fails.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void animate_whenSingularInverted_throwsGeometryDataException() throws GeometryDataException {
        final var transform = create();
        transform.put(SCALE, List.of(0L, 1L, 1L));
        transform.putSamples(TRANSLATE, samples(TRANSLATE, FIRST_VECTOR, LAST_VECTOR));
        transform.setOrder(List.of(TRANSLATE, INVERT + SCALE));

        assertTrue(animationError(transform).contains("invert"));
    }

    /**
     * Creates a transform whose errors only have their message.
     *
     * @return the transform.
     */
    private static USDATransform create() {
        return new USDATransform(GeometryDataException::new);
    }

    /**
     * Evaluates a prim with one operation.
     *
     * @param name  name of the operation.
     * @param value its value.
     * @return the matrix.
     * @throws GeometryDataException if it is not valid.
     */
    private static double[] single(final String name, final Object value) throws GeometryDataException {
        final var transform = create();
        transform.put(name, value);
        transform.setOrder(List.of(name));
        return transform.matrix();
    }

    /**
     * Creates times where one time code is one second.
     *
     * @return the times.
     * @throws GeometryDataException never.
     */
    private static USDATimeline timeline() throws GeometryDataException {
        return USDATimeline.of(1.0, null, 0.0, LAST_TIME, FIRST_TIME, LAST_TIME, GeometryDataException::new);
    }

    /**
     * Creates samples at the first and last times.
     *
     * @param name  name of the attribute.
     * @param first values of the first sample.
     * @param last  values of the last sample.
     * @return the samples.
     * @throws GeometryDataException if they are not valid.
     */
    private static USDASamples samples(final String name, final double[] first, final double[] last)
            throws GeometryDataException {
        final var result = new USDASamples(name, GeometryDataException::new);
        result.begin(FIRST_TIME);
        for (final var value : first) {
            result.add(value);
        }
        result.end();
        result.begin(LAST_TIME);
        for (final var value : last) {
            result.add(value);
        }
        result.end();
        return result;
    }

    /**
     * Evaluates the local matrix of an animated node.
     *
     * @param animated node and curves.
     * @param time     time in seconds.
     * @return the matrix.
     * @throws GeometryDataException if a channel cannot be created.
     */
    private static double[] evaluate(final USDATransform.Animated animated, final double time)
            throws GeometryDataException {
        final var builder = new Scene.Builder();
        final var node = builder.addNode(null, Scene.NO_PARENT, animated.transform());
        final var channels = new ArrayList<AnimationChannel>();
        for (final var curve : animated.curves()) {
            channels.add(curve.curve().toChannel(curve.target(node)));
        }
        final var animation = new Animation(null, channels);
        builder.addAnimation(animation);
        final var scene = builder.build();
        final var pose = new ScenePose(scene);
        new AnimationSampler(scene, animation).sample(time, pose);
        final var matrix = new float[MATRIX_LENGTH];
        pose.getLocalMatrix(node, matrix, 0);
        final var result = new double[matrix.length];
        for (var i = 0; i < matrix.length; i++) {
            result[i] = matrix[i];
        }
        return result;
    }

    /**
     * Checks an animated operation against the static matrix of the linearly interpolated values.
     *
     * @param name    name of the operation.
     * @param element element of the order.
     * @param first   values of the first sample.
     * @param last    values of the last sample.
     * @throws GeometryDataException if it is not valid.
     */
    private static void assertAnimation(final String name, final String element, final double[] first,
                                        final double[] last) throws GeometryDataException {
        final var transform = create();
        transform.putSamples(name, samples(name, first, last));
        transform.setOrder(List.of(element));
        final var animated = transform.animate(timeline());

        assertArrayEquals(transform.matrix(), matrixOf(animated.transform()), TOLERANCE);
        for (final var time : TIMES) {
            final var values = interpolate(first, last, fraction(time));
            final var expected = create();
            expected.put(name, toList(values));
            expected.setOrder(List.of(element));
            assertArrayEquals(expected.matrix(), evaluate(animated, time), POSE_TOLERANCE);
        }
    }

    /**
     * Gets the error of the animation of a transform.
     *
     * @param transform transform.
     * @return the message.
     * @throws GeometryDataException if the times cannot be created.
     */
    private static String animationError(final USDATransform transform) throws GeometryDataException {
        final var timeline = timeline();
        return assertThrows(GeometryDataException.class, () -> transform.animate(timeline)).getMessage();
    }

    /**
     * Gets the fraction between the samples at a time, held outside them.
     *
     * @param time time.
     * @return the fraction, from 0 to 1.
     */
    private static double fraction(final double time) {
        return Math.max(0.0, Math.min(1.0, (time - FIRST_TIME) / (LAST_TIME - FIRST_TIME)));
    }

    /**
     * Interpolates linearly two arrays.
     *
     * @param first    values at 0.
     * @param last     values at 1.
     * @param fraction fraction.
     * @return the values.
     */
    private static double[] interpolate(final double[] first, final double[] last, final double fraction) {
        final var result = new double[first.length];
        for (var i = 0; i < first.length; i++) {
            result[i] = (1.0 - fraction) * first[i] + fraction * last[i];
        }
        return result;
    }

    /**
     * Interpolates spherically the test quaternions.
     *
     * @param fraction fraction.
     * @return the quaternion.
     */
    private static double[] slerp(final double fraction) {
        final var result = new double[QUATERNION_LENGTH];
        Quaternion.slerp(normalized(FIRST_QUATERNION), 0, normalized(LAST_QUATERNION), 0, fraction, result, 0);
        return result;
    }

    /**
     * Normalizes a quaternion.
     *
     * @param values quaternion.
     * @return a new unit quaternion.
     */
    private static double[] normalized(final double[] values) {
        final var norm = Math.sqrt(Arrays.stream(values).map(v -> v * v).sum());
        return Arrays.stream(values).map(v -> v / norm).toArray();
    }

    /**
     * Converts an array into the list that the parser gives.
     *
     * @param values values.
     * @return the list.
     */
    private static List<Double> toList(final double[] values) {
        return Arrays.stream(values).boxed().toList();
    }

    /**
     * Gets the matrix of a transform of a node.
     *
     * @param transform transform.
     * @return the matrix.
     */
    private static double[] matrixOf(final NodeTransform transform) {
        final var result = new double[MATRIX_LENGTH];
        transform.getMatrix(result, 0);
        return result;
    }

    /**
     * Builds the 4x4 matrix of a rotation.
     *
     * @param columns the nine values of its three columns, separated by spaces.
     * @return the matrix in column-major order.
     */
    private static double[] rotation(final String columns) {
        final var values = Arrays.stream(columns.trim().split("\\s+")).mapToDouble(Double::parseDouble).toArray();
        return new double[]{values[0], values[1], values[2], 0, values[3], values[4], values[5], 0, values[6],
                values[7], values[8], 0, 0, 0, 0, 1};
    }
}
