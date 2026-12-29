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
import java.util.Arrays;

/**
 * One operation of a local transform that is defined as a list of operations, such as a {@code translate},
 * {@code rotate}, {@code skew} or {@code lookat} element of COLLADA, or an {@code xformOp} of USD.
 * <p>
 * Instances are immutable, hence they can be shared by several threads.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, and quaternions are (a, b, c, d), scalar first.
 */
public final class TransformOperation {

    /**
     * Number of values of the scratch array needed by
     * {@link #computeMatrix(Type, double[], int, double[], int, double[])}.
     */
    static final int SCRATCH_LENGTH = 16;

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a quaternion, or of an axis and an angle.
     */
    private static final int ROTATION_LENGTH = 4;

    /**
     * Number of values of a skew: an angle and two axes.
     */
    private static final int SKEW_LENGTH = 7;

    /**
     * Number of values of a look-at: three points or vectors.
     */
    private static final int LOOK_AT_LENGTH = 9;

    /**
     * Rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Position of the rotation quaternion in the scratch array, after the translation.
     */
    private static final int SCRATCH_ROTATION = VECTOR_LENGTH;

    /**
     * Position of the scale in the scratch array, after the rotation.
     */
    private static final int SCRATCH_SCALE = SCRATCH_ROTATION + ROTATION_LENGTH;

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
     *               by reference, in the order described in {@link #getValues()}.
     * @throws IllegalArgumentException if the norm of the axis is not finite, or that of the quaternion is zero or
     *                                  not finite.
     */
    private TransformOperation(final Type type, final String name, final double[] values) {
        this.type = type;
        this.name = name;
        this.values = values;
        checkRotationNorm(type, values);
        matrix = new double[Transform4x4.MATRIX_LENGTH];
        computeMatrix(type, values, 0, matrix, 0, new double[SCRATCH_LENGTH]);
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
     * <p>
     * An axis of zero is accepted and gives no rotation, which is also what an animated axis gives while it is zero:
     * the angle is kept, so that animating the axis rotates by it.
     *
     * @param name  name of the operation, or null.
     * @param x     x coordinate of the axis. The axis does not need to be normalised.
     * @param y     y coordinate of the axis.
     * @param z     z coordinate of the axis.
     * @param angle angle of the rotation in radians.
     * @return the operation.
     * @throws IllegalArgumentException if the norm of the axis is not finite.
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
     * Creates a skew, as the {@code skew} element of COLLADA: a shear that moves points along the translation axis
     * proportionally to their distance along the rotation axis. With both axes normalised, its matrix is
     * {@code I + tan(angle) * translationAxis * rotationAxis^T}.
     * <p>
     * If the norm of an axis is zero or too large to be computed, the matrix is the identity.
     *
     * @param name            name of the operation, or null.
     * @param angle           angle of the skew in radians.
     * @param rotationAxis    axis (x, y, z) along which distances are measured. It does not need to be normalised.
     *                        It is copied.
     * @param translationAxis axis (x, y, z) along which points are moved. It does not need to be normalised. It is
     *                        copied.
     * @return the operation.
     * @throws IllegalArgumentException if an axis is null or does not have 3 values, or a value is not finite.
     */
    public static TransformOperation skew(
            final String name, final double angle, final double[] rotationAxis, final double[] translationAxis) {
        checkVector(rotationAxis, "rotationAxis");
        checkVector(translationAxis, "translationAxis");
        if (!Double.isFinite(angle)) {
            throw new IllegalArgumentException("angle must be finite");
        }
        final var values = new double[SKEW_LENGTH];
        values[0] = angle;
        System.arraycopy(rotationAxis, 0, values, 1, VECTOR_LENGTH);
        System.arraycopy(translationAxis, 0, values, 1 + VECTOR_LENGTH, VECTOR_LENGTH);
        return new TransformOperation(Type.SKEW, name, values);
    }

    /**
     * Creates the placement of an object that looks at a point, such as a camera with a {@code lookat} element of
     * COLLADA. It goes from the space of the object, which looks along -Z towards the interest point with +Y up, to
     * that of its parent: the columns of the matrix are the right, up and backward (minus the direction) axes, and
     * the eye as translation. Its inverse is the viewing matrix.
     * <p>
     * The up vector does not need to be normalised or perpendicular to the direction. If the eye and the interest
     * point are the same, the up vector is zero or parallel to the direction, or a norm is too large to be
     * computed, the matrix is the identity.
     *
     * @param name     name of the operation, or null.
     * @param eye      position (x, y, z) of the object. It is copied.
     * @param interest point (x, y, z) that is looked at. It is copied.
     * @param up       up vector (x, y, z). It is copied.
     * @return the operation.
     * @throws IllegalArgumentException if an array is null or does not have 3 values, or a value is not finite.
     */
    public static TransformOperation lookAt(
            final String name, final double[] eye, final double[] interest, final double[] up) {
        checkVector(eye, "eye");
        checkVector(interest, "interest");
        checkVector(up, "up");
        final var values = new double[LOOK_AT_LENGTH];
        System.arraycopy(eye, 0, values, 0, VECTOR_LENGTH);
        System.arraycopy(interest, 0, values, VECTOR_LENGTH, VECTOR_LENGTH);
        System.arraycopy(up, 0, values, 2 * VECTOR_LENGTH, VECTOR_LENGTH);
        return new TransformOperation(Type.LOOK_AT, name, values);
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
     * <li>{@link Type#SKEW}: the angle in radians, x, y, z of the rotation axis and x, y, z of the translation
     * axis.</li>
     * <li>{@link Type#LOOK_AT}: x, y, z of the eye, of the interest point and of the up vector.</li>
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
     * Gets the number of values that define an operation of a type.
     *
     * @param type type of the operation.
     * @return number of values.
     */
    static int getValueCount(final Type type) {
        return switch (type) {
            case TRANSLATION, SCALE -> VECTOR_LENGTH;
            case AXIS_ROTATION, QUATERNION_ROTATION -> ROTATION_LENGTH;
            case MATRIX -> Transform4x4.MATRIX_LENGTH;
            case SKEW -> SKEW_LENGTH;
            case LOOK_AT -> LOOK_AT_LENGTH;
        };
    }

    /**
     * Copies the values that define this operation, without allocating memory.
     *
     * @param result array where the values are stored, in the order described in {@link #getValues()}.
     * @param offset position of the first value in the array.
     * @throws IndexOutOfBoundsException if the values do not fit in the array. Nothing is written in that case.
     */
    void copyValues(final double[] result, final int offset) {
        System.arraycopy(values, 0, result, offset, values.length);
    }

    /**
     * Computes the matrix of an operation from its values, such as interpolated ones, without allocating memory.
     * <p>
     * It never fails because of the values: a rotation whose axis or quaternion has a norm that is zero or not
     * finite is the identity, and so is a skew or a look-at with degenerate axes.
     * <p>
     * The skew and the look-at are computed here because {@code Transform4x4} (irurueta-geometry) only composes
     * translations, rotations and scales.
     *
     * @param type         type of the operation.
     * @param values       array containing the values that define it, in the order described in
     *                     {@link #getValues()}.
     * @param offset       position of the first value.
     * @param result       array where the 16 values of the matrix are stored in column-major order. It must not
     *                     overlap the values.
     * @param resultOffset position of the matrix in the result.
     * @param scratch      working array of at least {@link #SCRATCH_LENGTH} values, whose contents are overwritten.
     */
    static void computeMatrix(final Type type, final double[] values, final int offset, final double[] result,
                              final int resultOffset, final double[] scratch) {
        switch (type) {
            case MATRIX -> System.arraycopy(values, offset, result, resultOffset, Transform4x4.MATRIX_LENGTH);
            case SKEW -> computeSkew(values, offset, result, resultOffset);
            case LOOK_AT -> computeLookAt(values, offset, result, resultOffset);
            default -> composeMatrix(type, values, offset, result, resultOffset, scratch);
        }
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
     * Computes the matrix of a translation, a rotation or a scale.
     *
     * @param type         type of the operation.
     * @param values       array containing the values of the operation.
     * @param offset       position of the first value.
     * @param result       array where the matrix is stored.
     * @param resultOffset position of the matrix in the result.
     * @param scratch      working array where the translation, the rotation and the scale are stored.
     */
    private static void composeMatrix(final Type type, final double[] values, final int offset,
                                      final double[] result, final int resultOffset, final double[] scratch) {
        // no translation, identity rotation and unit scale
        Arrays.fill(scratch, 0, SCRATCH_SCALE, 0.0);
        scratch[SCRATCH_ROTATION] = 1.0;
        Arrays.fill(scratch, SCRATCH_SCALE, SCRATCH_SCALE + VECTOR_LENGTH, 1.0);

        switch (type) {
            case TRANSLATION -> System.arraycopy(values, offset, scratch, 0, VECTOR_LENGTH);
            case AXIS_ROTATION -> {
                final var norm = norm(values[offset], values[offset + 1], values[offset + 2]);
                if (isValidNorm(norm)) {
                    final var halfAngle = values[offset + VECTOR_LENGTH] / 2.0;
                    final var factor = Math.sin(halfAngle) / norm;
                    scratch[SCRATCH_ROTATION] = Math.cos(halfAngle);
                    for (var i = 0; i < VECTOR_LENGTH; i++) {
                        scratch[SCRATCH_ROTATION + i + 1] = values[offset + i] * factor;
                    }
                }
            }
            case QUATERNION_ROTATION -> {
                if (isValidNorm(quaternionNorm(values, offset))) {
                    System.arraycopy(values, offset, scratch, SCRATCH_ROTATION, ROTATION_LENGTH);
                }
            }
            default -> System.arraycopy(values, offset, scratch, SCRATCH_SCALE, VECTOR_LENGTH);
        }

        Transform4x4.compose(scratch, 0, scratch, SCRATCH_ROTATION, scratch, SCRATCH_SCALE, result, resultOffset);
    }

    /**
     * Computes the matrix of a skew.
     *
     * @param values       array containing the angle, the rotation axis and the translation axis.
     * @param offset       position of the angle.
     * @param result       array where the matrix is stored.
     * @param resultOffset position of the matrix in the result.
     */
    private static void computeSkew(final double[] values, final int offset, final double[] result,
                                    final int resultOffset) {
        setIdentity(result, resultOffset);

        final var rotation = offset + 1;
        final var translation = rotation + VECTOR_LENGTH;
        final var rotationNorm = norm(values[rotation], values[rotation + 1], values[rotation + 2]);
        final var translationNorm = norm(values[translation], values[translation + 1], values[translation + 2]);
        if (!isValidNorm(rotationNorm) || !isValidNorm(translationNorm)) {
            return;
        }

        final var factor = Math.tan(values[offset]);
        for (var column = 0; column < VECTOR_LENGTH; column++) {
            final var scaled = factor * (values[rotation + column] / rotationNorm);
            for (var row = 0; row < VECTOR_LENGTH; row++) {
                result[resultOffset + column * MATRIX_SIZE + row] +=
                        scaled * (values[translation + row] / translationNorm);
            }
        }
    }

    /**
     * Computes the matrix of a look-at.
     *
     * @param values       array containing the eye, the interest point and the up vector.
     * @param offset       position of the eye.
     * @param result       array where the matrix is stored.
     * @param resultOffset position of the matrix in the result.
     */
    private static void computeLookAt(final double[] values, final int offset, final double[] result,
                                      final int resultOffset) {
        setIdentity(result, resultOffset);

        final var interest = offset + VECTOR_LENGTH;
        var dx = values[interest] - values[offset];
        var dy = values[interest + 1] - values[offset + 1];
        var dz = values[interest + 2] - values[offset + 2];
        final var directionNorm = norm(dx, dy, dz);
        if (!isValidNorm(directionNorm)) {
            return;
        }
        dx /= directionNorm;
        dy /= directionNorm;
        dz /= directionNorm;

        // right = direction x up
        final var up = interest + VECTOR_LENGTH;
        var rx = dy * values[up + 2] - dz * values[up + 1];
        var ry = dz * values[up] - dx * values[up + 2];
        var rz = dx * values[up + 1] - dy * values[up];
        final var rightNorm = norm(rx, ry, rz);
        if (!isValidNorm(rightNorm)) {
            return;
        }
        rx /= rightNorm;
        ry /= rightNorm;
        rz /= rightNorm;

        var column = resultOffset;
        result[column] = rx;
        result[column + 1] = ry;
        result[column + 2] = rz;

        // actual up = right x direction
        column += MATRIX_SIZE;
        result[column] = ry * dz - rz * dy;
        result[column + 1] = rz * dx - rx * dz;
        result[column + 2] = rx * dy - ry * dx;

        column += MATRIX_SIZE;
        result[column] = -dx;
        result[column + 1] = -dy;
        result[column + 2] = -dz;

        column += MATRIX_SIZE;
        System.arraycopy(values, offset, result, column, VECTOR_LENGTH);
    }

    /**
     * Writes the identity matrix.
     *
     * @param result array where the matrix is stored.
     * @param offset position of the matrix.
     */
    private static void setIdentity(final double[] result, final int offset) {
        Arrays.fill(result, offset, offset + Transform4x4.MATRIX_LENGTH, 0.0);
        for (var i = 0; i < MATRIX_SIZE; i++) {
            result[offset + i * MATRIX_SIZE + i] = 1.0;
        }
    }

    /**
     * Checks the axis or the quaternion of a rotation given by the user. A quaternion must be one that can be
     * normalised. An axis may also be zero, which gives no rotation.
     *
     * @param type   type of the operation.
     * @param values values that define it.
     * @throws IllegalArgumentException if the operation is a rotation and the norm of its axis is not finite, or
     *                                  that of its quaternion is zero or not finite.
     */
    private static void checkRotationNorm(final Type type, final double[] values) {
        if (type == Type.AXIS_ROTATION) {
            if (!Double.isFinite(norm(values[0], values[1], values[2]))) {
                throw new IllegalArgumentException("the norm of the axis must be finite");
            }
        } else if (type == Type.QUATERNION_ROTATION) {
            checkNorm(quaternionNorm(values, 0), "quaternion");
        }
    }

    /**
     * Checks that a vector given by the user has 3 finite values.
     *
     * @param vector vector to check.
     * @param name   name of the vector, for the message of the exception.
     * @throws IllegalArgumentException if the vector is null, does not have 3 values or a value is not finite.
     */
    private static void checkVector(final double[] vector, final String name) {
        if (vector == null || vector.length != VECTOR_LENGTH
                || !Arrays.stream(vector).allMatch(Double::isFinite)) {
            throw new IllegalArgumentException(name + " must have 3 finite elements");
        }
    }

    /**
     * Computes the norm of a vector.
     *
     * @param x x coordinate.
     * @param y y coordinate.
     * @param z z coordinate.
     * @return the norm.
     */
    private static double norm(final double x, final double y, final double z) {
        return Math.sqrt(x * x + y * y + z * z);
    }

    /**
     * Computes the norm of a quaternion.
     *
     * @param values array containing the quaternion.
     * @param offset position of the quaternion.
     * @return the norm.
     */
    private static double quaternionNorm(final double[] values, final int offset) {
        return Math.sqrt(values[offset] * values[offset] + values[offset + 1] * values[offset + 1]
                + values[offset + 2] * values[offset + 2]
                + values[offset + VECTOR_LENGTH] * values[offset + VECTOR_LENGTH]);
    }

    /**
     * Indicates whether a norm can be used to normalise.
     *
     * @param norm norm to check.
     * @return true if the norm is finite and not zero.
     */
    private static boolean isValidNorm(final double norm) {
        return norm != 0.0 && Double.isFinite(norm);
    }

    /**
     * Checks that a norm can be used to normalise a rotation.
     *
     * @param norm norm to check.
     * @param what what the norm belongs to, for the message of the exception.
     * @throws IllegalArgumentException if the norm is zero or not finite.
     */
    private static void checkNorm(final double norm, final String what) {
        if (!isValidNorm(norm)) {
            throw new IllegalArgumentException("the norm of the " + what + " must be finite and not zero");
        }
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
        MATRIX,

        /**
         * Shear along an axis proportional to the distance along another one.
         */
        SKEW,

        /**
         * Placement of an object that looks at a point.
         */
        LOOK_AT
    }
}
