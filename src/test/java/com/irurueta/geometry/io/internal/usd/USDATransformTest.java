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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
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
     * A translation goes to the last column.
     */
    @Test
    void matrix_whenTranslate_returnsTranslation() throws GeometryDataException {
        final var result = single(TRANSLATE, List.of(1L, 2.0, 3L));

        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 3, 1}, result, TOLERANCE);
    }

    /**
     * A scale goes to the diagonal.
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
     */
    @Test
    void matrix_whenOnlyOneAngle_takesItByAxis() throws GeometryDataException {
        final var result = single("xformOp:rotateZYX", List.of(RIGHT_ANGLE, 0L, 0L));

        assertArrayEquals(rotation("1 0 0  0 0 1  0 -1 0"), result, TOLERANCE);
    }

    /**
     * A quaternion has the scalar first and does not need to be normalized.
     */
    @Test
    void matrix_whenOrient_readsScalarFirst() throws GeometryDataException {
        final var result = single(ORIENT, List.of(1L, 0L, 0L, 1L));

        assertArrayEquals(rotation("0 1 0  -1 0 0  0 0 1"), result, TOLERANCE);
    }

    /**
     * A single matrix gives exactly the values of the file.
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
