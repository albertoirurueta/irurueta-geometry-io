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

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TransformOperation;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Transform of a prim: its {@code xformOp} attributes and its {@code xformOpOrder}, which can be received in any order.
 * <p>
 * USD matrices have row vectors, so the values of a {@code matrix4d} in the order of the file are already the
 * column-major order of the matrix with column vectors. With column vectors, the order {@code [A, B, C]} is the product
 * {@code A * B * C}, and a rotation such as {@code rotateXYZ}, which applies X first, is {@code Rz * Ry * Rx}.
 * <p>
 * Values are checked when they are received, even those of operations that are not in the order. The order is checked
 * when the matrix is asked for. Operations that are not in the order are ignored, as USD does.
 */
final class USDATransform {

    /**
     * Prefix of the name of a transform operation.
     */
    private static final String PREFIX = "xformOp:";

    /**
     * Prefix of an operation of the order that is applied inverted.
     */
    private static final String INVERT = "!invert!";

    /**
     * Element of the order that ignores the transform of the ancestors.
     */
    private static final String RESET = "!resetXformStack!";

    /**
     * Separator of the parts of the name of an attribute.
     */
    private static final char NAMESPACE_SEPARATOR = ':';

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR_VALUES = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_VALUES = 4;

    /**
     * Creates the exception of an error from its message, so that the caller can add where it happened.
     */
    private final Function<String, GeometryDataException> errors;

    /**
     * Matrices of the operations by full name. It is null for an operation without value (the identity) and for one
     * whose type is not supported.
     */
    private final Map<String, double[]> operations = new HashMap<>();

    /**
     * Elements of {@code xformOpOrder}.
     */
    private List<?> order = List.of();

    /**
     * Creates the transform of a prim.
     *
     * @param errors creates the exception of an error from its message; it is expected to add the path of the prim.
     */
    USDATransform(final Function<String, GeometryDataException> errors) {
        this.errors = errors;
    }

    /**
     * Keeps a transform operation of the prim.
     *
     * @param name  full name of the attribute, such as {@code xformOp:translate:pivot}.
     * @param value value as given by the parser (a number or nested lists of numbers), or null if it has none.
     * @throws GeometryDataException if the operation is supported and its value is not valid.
     */
    void put(final String name, final Object value) throws GeometryDataException {
        final var type = typeOf(name);
        operations.put(name, type == null || value == null ? null : matrixOf(type, name, value));
    }

    /**
     * Keeps the value of {@code xformOpOrder}. A value that is not a list is ignored.
     *
     * @param value value as given by the parser, or null.
     */
    void setOrder(final Object value) {
        if (value instanceof List<?> list) {
            order = list;
        }
    }

    /**
     * Tells whether the transform of the ancestors of the prim is ignored.
     *
     * @return true if the order has {@code !resetXformStack!}.
     */
    boolean resetsStack() {
        return order.contains(RESET);
    }

    /**
     * Composes the operations of the order. What comes before the last {@code !resetXformStack!} is ignored.
     *
     * @return 4x4 matrix with column vectors, in column-major order, or null if no operation applies.
     * @throws GeometryDataException if an operation of the order is missing, is not supported, or has to be inverted
     *                               and has no inverse.
     */
    double[] matrix() throws GeometryDataException {
        double[] result = null;
        for (var i = order.lastIndexOf(RESET) + 1; i < order.size(); i++) {
            final var operation = evaluate(String.valueOf(order.get(i)));
            if (result == null) {
                // the first matrix is kept as it is, so that a single operation is exact
                result = operation;
            } else {
                Transform4x4.multiply(result, 0, operation, 0, result, 0);
            }
        }
        return result;
    }

    /**
     * Gets the matrix of an element of the order.
     *
     * @param element element, which can be an inverted operation.
     * @return a new matrix.
     * @throws GeometryDataException if the operation is missing, is not supported or has no inverse.
     */
    private double[] evaluate(final String element) throws GeometryDataException {
        final var inverted = element.startsWith(INVERT);
        final var name = inverted ? element.substring(INVERT.length()) : element;
        if (typeOf(name) == null) {
            throw errors.apply("Unsupported transform operation '" + name + "'");
        }
        if (!operations.containsKey(name)) {
            throw errors.apply("Missing transform operation '" + name + "' of " + USDFormat.ATTR_XFORM_OP_ORDER);
        }
        final var matrix = operations.get(name);
        if (matrix == null) {
            return identity();
        }
        if (!inverted) {
            return matrix.clone();
        }
        final var inverse = new double[Transform4x4.MATRIX_LENGTH];
        if (!Transform4x4.invert(matrix, 0, inverse, 0)) {
            throw errors.apply("Cannot invert the transform operation '" + name + "': it has no inverse");
        }
        return inverse;
    }

    /**
     * Computes the matrix of the value of an operation.
     *
     * @param type  type of the operation.
     * @param name  full name of the operation.
     * @param value value.
     * @return the matrix in column-major order.
     * @throws GeometryDataException if the value is not valid.
     */
    private double[] matrixOf(final Type type, final String name, final Object value) throws GeometryDataException {
        final var values = valuesOf(type, name, value);
        return switch (type) {
            case TRANSFORM -> values;
            case TRANSLATE -> matrixFrom(TransformOperation.translation(name, values[0], values[1], values[2]));
            case SCALE -> matrixFrom(TransformOperation.scale(name, values[0], values[1], values[2]));
            case ORIENT -> {
                final var norm = Math.sqrt(Arrays.stream(values).map(v -> v * v).sum());
                if (norm == 0.0 || !Double.isFinite(norm)) {
                    throw errors.apply(name + " must be a quaternion that is not zero and has a finite norm");
                }
                yield matrixFrom(TransformOperation.quaternionRotation(name, values[0], values[1], values[2],
                        values[QUATERNION_VALUES - 1]));
            }
            case ROTATE_X, ROTATE_Y, ROTATE_Z -> rotation(name, type.axes.charAt(0), values[0]);
            default -> eulerRotation(type, name, values);
        };
    }

    /**
     * Reads the numbers of the value of an operation.
     *
     * @param type  type of the operation.
     * @param name  full name of the operation.
     * @param value number or nested lists of numbers.
     * @return as many finite numbers as the type needs, in the order of the file.
     * @throws GeometryDataException if there is another number of them, or some is not a number or is not finite.
     */
    private double[] valuesOf(final Type type, final String name, final Object value) throws GeometryDataException {
        final var numbers = new ArrayList<Double>(type.valueCount);
        flatten(type, name, value, numbers);
        if (numbers.size() != type.valueCount) {
            throw errors.apply(name + " must have " + type.valueCount + " numbers");
        }
        final var result = numbers.stream().mapToDouble(Double::doubleValue).toArray();
        if (!Arrays.stream(result).allMatch(Double::isFinite)) {
            throw errors.apply(name + " has a value that is not finite");
        }
        return result;
    }

    /**
     * Adds the numbers of nested lists, stopping after one more than needed so that large values are not copied.
     *
     * @param type    type of the operation.
     * @param name    full name of the operation.
     * @param value   number or list.
     * @param numbers list where the numbers are added.
     * @throws GeometryDataException if there is something that is not a number.
     */
    private void flatten(final Type type, final String name, final Object value, final List<Double> numbers)
            throws GeometryDataException {
        if (value instanceof Number number) {
            if (numbers.size() <= type.valueCount) {
                numbers.add(number.doubleValue());
            }
        } else if (value instanceof List<?> list) {
            for (final var element : list) {
                flatten(type, name, element, numbers);
            }
        } else {
            throw errors.apply(name + (type == Type.TRANSFORM ? " must be a matrix of numbers" : " must be numeric"));
        }
    }

    /**
     * Gets the type of an operation from its name, such as {@code translate} in {@code xformOp:translate:pivot}.
     *
     * @param name full name of the operation.
     * @return the type, or null if it is not supported.
     */
    private static Type typeOf(final String name) {
        if (!name.startsWith(PREFIX)) {
            return null;
        }
        final var end = name.indexOf(NAMESPACE_SEPARATOR, PREFIX.length());
        final var type = name.substring(PREFIX.length(), end < 0 ? name.length() : end);
        return Arrays.stream(Type.values()).filter(candidate -> candidate.token.equals(type)).findFirst().orElse(null);
    }

    /**
     * Composes the three rotations of an operation such as {@code rotateXYZ}.
     *
     * @param type    type of the operation, whose axes give the order in which the rotations are applied.
     * @param name    full name of the operation.
     * @param degrees angles around X, Y and Z, whatever the order.
     * @return the matrix in column-major order.
     */
    private static double[] eulerRotation(final Type type, final String name, final double[] degrees) {
        final var result = identity();
        for (var i = 0; i < VECTOR_VALUES; i++) {
            final var axis = type.axes.charAt(i);
            // each rotation is applied after the previous ones, hence it multiplies on the left
            Transform4x4.multiply(rotation(name, axis, degrees[axis - 'X']), 0, result, 0, result, 0);
        }
        return result;
    }

    /**
     * Computes a rotation around an axis of the coordinate system.
     *
     * @param name    full name of the operation.
     * @param axis    {@code X}, {@code Y} or {@code Z}.
     * @param degrees angle.
     * @return the matrix in column-major order.
     */
    private static double[] rotation(final String name, final char axis, final double degrees) {
        return matrixFrom(TransformOperation.axisRotation(name, axis == 'X' ? 1.0 : 0.0, axis == 'Y' ? 1.0 : 0.0,
                axis == 'Z' ? 1.0 : 0.0, Math.toRadians(degrees)));
    }

    /**
     * Gets the matrix of an operation.
     *
     * @param operation operation.
     * @return a new matrix in column-major order.
     */
    private static double[] matrixFrom(final TransformOperation operation) {
        final var result = new double[Transform4x4.MATRIX_LENGTH];
        operation.getMatrix(result, 0);
        return result;
    }

    /**
     * Creates the identity.
     *
     * @return a new identity matrix.
     */
    private static double[] identity() {
        return matrixFrom(TransformOperation.translation(null, 0.0, 0.0, 0.0));
    }

    /**
     * Supported types of operation.
     */
    private enum Type {
        /**
         * Translation.
         */
        TRANSLATE("translate", VECTOR_VALUES, ""),

        /**
         * Scale.
         */
        SCALE("scale", VECTOR_VALUES, ""),

        /**
         * Rotation around X.
         */
        ROTATE_X("rotateX", 1, "X"),

        /**
         * Rotation around Y.
         */
        ROTATE_Y("rotateY", 1, "Y"),

        /**
         * Rotation around Z.
         */
        ROTATE_Z("rotateZ", 1, "Z"),

        /**
         * Rotation around X, then Y, then Z.
         */
        ROTATE_XYZ("rotateXYZ", VECTOR_VALUES, "XYZ"),

        /**
         * Rotation around X, then Z, then Y.
         */
        ROTATE_XZY("rotateXZY", VECTOR_VALUES, "XZY"),

        /**
         * Rotation around Y, then X, then Z.
         */
        ROTATE_YXZ("rotateYXZ", VECTOR_VALUES, "YXZ"),

        /**
         * Rotation around Y, then Z, then X.
         */
        ROTATE_YZX("rotateYZX", VECTOR_VALUES, "YZX"),

        /**
         * Rotation around Z, then X, then Y.
         */
        ROTATE_ZXY("rotateZXY", VECTOR_VALUES, "ZXY"),

        /**
         * Rotation around Z, then Y, then X.
         */
        ROTATE_ZYX("rotateZYX", VECTOR_VALUES, "ZYX"),

        /**
         * Quaternion, with the scalar first.
         */
        ORIENT("orient", QUATERNION_VALUES, ""),

        /**
         * Whole matrix.
         */
        TRANSFORM("transform", Transform4x4.MATRIX_LENGTH, "");

        /**
         * Name of the type in the name of an attribute.
         */
        private final String token;

        /**
         * Number of values.
         */
        private final int valueCount;

        /**
         * Axes of the rotations in the order in which they are applied, empty if it is not a rotation around them.
         */
        private final String axes;

        /**
         * Creates a type.
         *
         * @param token  name in the name of an attribute.
         * @param valueCount number of values.
         * @param axes   axes of the rotations.
         */
        Type(final String token, final int valueCount, final String axes) {
            this.token = token;
            this.valueCount = valueCount;
            this.axes = axes;
        }
    }
}
