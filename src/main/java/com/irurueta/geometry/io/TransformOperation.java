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

import com.irurueta.geometry.Transform4x4;

/**
 * One operation of a local transform that is defined as a list of operations, such as a {@code translate} or a
 * {@code rotate} element of COLLADA, or an {@code xformOp} of USD.
 * <p>
 * Instances are immutable, hence they can be shared by several threads.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, and quaternions are (a, b, c, d), scalar first.
 */
public final class TransformOperation {

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a quaternion, or of an axis and an angle.
     */
    private static final int ROTATION_LENGTH = 4;

    /**
     * Type of this operation.
     */
    private final Type type;

    /**
     * Name of this operation, or null.
     */
    private final String name;

    /**
     * Values that define this operation, as they were given. A quaternion is (a, b, c, d), scalar first, and a
     * matrix has its 16 values in column-major order.
     */
    private final double[] values;

    /**
     * Matrix of this operation, in column-major order.
     */
    private final double[] matrix;

    /**
     * Constructor.
     *
     * @param type   type of the operation.
     * @param name   name of the operation, or null.
     * @param values values that define the operation, with the length that corresponds to the type. They are kept
     *               by reference. A quaternion is (a, b, c, d), scalar first, and a matrix is in
     *               column-major order.
     * @throws IllegalArgumentException if the norm of the axis or of the quaternion is zero or not finite.
     */
    private TransformOperation(final Type type, final String name, final double[] values) {
        this.type = type;
        this.name = name;
        this.values = values;
        matrix = computeMatrix(type, values);
    }

    /**
     * Creates a translation.
     *
     * @param name name of the operation (the SID of COLLADA or the name of a USD {@code xformOp}), or null.
     * @param x    translation along the x axis.
     * @param y    translation along the y axis.
     * @param z    translation along the z axis.
     * @return the operation.
     */
    public static TransformOperation translation(final String name, final double x, final double y, final double z) {
        return new TransformOperation(Type.TRANSLATION, name, new double[]{x, y, z});
    }

    /**
     * Creates a rotation around an axis that goes through the origin, following the right hand rule.
     *
     * @param name  name of the operation, or null.
     * @param x     x coordinate of the axis. The axis does not need to be normalised.
     * @param y     y coordinate of the axis.
     * @param z     z coordinate of the axis.
     * @param angle angle of the rotation in radians.
     * @return the operation.
     * @throws IllegalArgumentException if the norm of the axis is zero or not finite.
     */
    public static TransformOperation axisRotation(
            final String name, final double x, final double y, final double z, final double angle) {
        return new TransformOperation(Type.AXIS_ROTATION, name, new double[]{x, y, z, angle});
    }

    /**
     * Creates a rotation given as a quaternion.
     *
     * @param name name of the operation, or null.
     * @param a    scalar part of the quaternion (a, b, c, d). The quaternion does not need to be normalised.
     * @param b    first imaginary part.
     * @param c    second imaginary part.
     * @param d    third imaginary part.
     * @return the operation.
     * @throws IllegalArgumentException if the norm of the quaternion is zero or not finite.
     */
    public static TransformOperation quaternionRotation(
            final String name, final double a, final double b, final double c, final double d) {
        return new TransformOperation(Type.QUATERNION_ROTATION, name, new double[]{a, b, c, d});
    }

    /**
     * Creates a scale along the axes.
     *
     * @param name name of the operation, or null.
     * @param x    scale factor along the x axis.
     * @param y    scale factor along the y axis.
     * @param z    scale factor along the z axis.
     * @return the operation.
     */
    public static TransformOperation scale(final String name, final double x, final double y, final double z) {
        return new TransformOperation(Type.SCALE, name, new double[]{x, y, z});
    }

    /**
     * Creates an operation given by any matrix, such as a shear.
     *
     * @param name   name of the operation, or null.
     * @param values 16 values of the matrix in column-major order. They are copied.
     * @return the operation.
     * @throws IllegalArgumentException if the array is null or does not have 16 values.
     */
    public static TransformOperation matrix(final String name, final double[] values) {
        if (values == null || values.length != Transform4x4.MATRIX_LENGTH) {
            throw new IllegalArgumentException("values must have 16 elements");
        }
        return new TransformOperation(Type.MATRIX, name, values.clone());
    }

    /**
     * Gets the type of this operation.
     *
     * @return type of this operation.
     */
    public Type getType() {
        return type;
    }

    /**
     * Gets the name of this operation.
     *
     * @return name of this operation, or null if it has none.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the values that define this operation, as they were given:
     * <ul>
     * <li>{@link Type#TRANSLATION}: x, y, z.</li>
     * <li>{@link Type#AXIS_ROTATION}: x, y, z of the axis and the angle in radians.</li>
     * <li>{@link Type#QUATERNION_ROTATION}: a, b, c, d, scalar first.</li>
     * <li>{@link Type#SCALE}: x, y, z.</li>
     * <li>{@link Type#MATRIX}: 16 values in column-major order.</li>
     * </ul>
     *
     * @return a copy of the values.
     */
    public double[] getValues() {
        return values.clone();
    }

    /**
     * Writes the matrix of this operation, without allocating memory.
     *
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @throws IllegalArgumentException if the matrix does not fit in the array. Nothing is written in that case.
     */
    public void getMatrix(final double[] result, final int offset) {
        copyMatrix(matrix, result, offset);
    }

    /**
     * Copies a 4x4 matrix into an array of the caller. It is shared with {@link NodeTransform}.
     *
     * @param source 16 values of the matrix in column-major order.
     * @param result array where the matrix is copied, keeping the column-major order.
     * @param offset position of the matrix in the result.
     * @throws IllegalArgumentException if the matrix does not fit in the result. Nothing is written in that case.
     */
    static void copyMatrix(final double[] source, final double[] result, final int offset) {
        if (result == null || offset < 0 || offset > result.length - Transform4x4.MATRIX_LENGTH) {
            throw new IllegalArgumentException("the matrix does not fit in the result at offset " + offset);
        }
        System.arraycopy(source, 0, result, offset, Transform4x4.MATRIX_LENGTH);
    }

    /**
     * Computes the matrix of an operation.
     *
     * @param type   type of the operation.
     * @param values values that define it: a quaternion is (a, b, c, d), scalar first, and a matrix is in
     *               column-major order.
     * @return 16 values in column-major order.
     * @throws IllegalArgumentException if the norm of the axis or of the quaternion is zero or not finite.
     */
    private static double[] computeMatrix(final Type type, final double[] values) {
        if (type == Type.MATRIX) {
            return values;
        }

        final var translation = new double[VECTOR_LENGTH];
        final var rotation = new double[]{1.0, 0.0, 0.0, 0.0};
        final var scale = new double[]{1.0, 1.0, 1.0};
        switch (type) {
            case TRANSLATION -> System.arraycopy(values, 0, translation, 0, VECTOR_LENGTH);
            case AXIS_ROTATION -> {
                final var norm = checkNorm(Math.sqrt(values[0] * values[0] + values[1] * values[1]
                        + values[2] * values[2]), "axis");
                final var halfAngle = values[VECTOR_LENGTH] / 2.0;
                final var factor = Math.sin(halfAngle) / norm;
                rotation[0] = Math.cos(halfAngle);
                for (var i = 0; i < VECTOR_LENGTH; i++) {
                    rotation[i + 1] = values[i] * factor;
                }
            }
            case QUATERNION_ROTATION -> {
                checkNorm(Math.sqrt(values[0] * values[0] + values[1] * values[1] + values[2] * values[2]
                        + values[VECTOR_LENGTH] * values[VECTOR_LENGTH]), "quaternion");
                System.arraycopy(values, 0, rotation, 0, ROTATION_LENGTH);
            }
            default -> System.arraycopy(values, 0, scale, 0, VECTOR_LENGTH);
        }

        final var result = new double[Transform4x4.MATRIX_LENGTH];
        Transform4x4.compose(translation, 0, rotation, 0, scale, 0, result, 0);
        return result;
    }

    /**
     * Checks that a norm can be used to normalise a rotation.
     *
     * @param norm norm to check.
     * @param what what the norm belongs to, for the message of the exception.
     * @return the norm.
     * @throws IllegalArgumentException if the norm is zero or not finite.
     */
    private static double checkNorm(final double norm, final String what) {
        if (norm == 0.0 || !Double.isFinite(norm)) {
            throw new IllegalArgumentException("the norm of the " + what + " must be finite and not zero");
        }
        return norm;
    }

    /**
     * Type of an operation.
     * <p>
     * New values can be added in later versions, so a {@code switch} on this type needs a {@code default}.
     */
    public enum Type {

        /**
         * Translation.
         */
        TRANSLATION,

        /**
         * Rotation around an axis.
         */
        AXIS_ROTATION,

        /**
         * Rotation given as a quaternion.
         */
        QUATERNION_ROTATION,

        /**
         * Scale along the axes.
         */
        SCALE,

        /**
         * Any 4x4 matrix.
         */
        MATRIX
    }
}
