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
import java.util.List;
import java.util.Objects;

/**
 * Local transform of a node of a scene, relative to its parent, kept in the way it was defined: as a translation,
 * a rotation and a scale, as a matrix or as a list of operations.
 * <p>
 * Instances are immutable, hence they can be shared by several threads.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, and quaternions are (a, b, c, d), scalar first.
 */
public final class NodeTransform {

    /**
     * Transform that does nothing: no translation, no rotation and unit scale.
     */
    public static final NodeTransform IDENTITY = ofTranslationRotationScale(null, null, null);

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Type of this transform.
     */
    private final Type type;

    /**
     * Translation, or null if the type is not {@link Type#TRANSLATION_ROTATION_SCALE}.
     */
    private final double[] translation;

    /**
     * Normalised rotation quaternion, or null if the type is not {@link Type#TRANSLATION_ROTATION_SCALE}.
     */
    private final double[] rotation;

    /**
     * Scale, or null if the type is not {@link Type#TRANSLATION_ROTATION_SCALE}.
     */
    private final double[] scale;

    /**
     * Operations, empty if the type is not {@link Type#OPERATIONS}.
     */
    private final List<TransformOperation> operations;

    /**
     * Local matrix, in column-major order.
     */
    private final double[] matrix;

    /**
     * Constructor. Arrays and the list are kept by reference.
     *
     * @param type        type of the transform.
     * @param translation translation, or null.
     * @param rotation    normalised quaternion (a, b, c, d), scalar first, or null.
     * @param scale       scale, or null.
     * @param operations  unmodifiable list of operations.
     * @param matrix      local matrix, 16 values in column-major order.
     */
    private NodeTransform(final Type type, final double[] translation, final double[] rotation, final double[] scale,
                          final List<TransformOperation> operations, final double[] matrix) {
        this.type = type;
        this.translation = translation;
        this.rotation = rotation;
        this.scale = scale;
        this.operations = operations;
        this.matrix = matrix;
    }

    /**
     * Creates a transform that scales, then rotates and then translates: its matrix is {@code T * R * S}.
     *
     * @param translation translation (x, y, z), or null for no translation. It is copied.
     * @param rotation    rotation quaternion (a, b, c, d), scalar first, or null for no rotation. It is copied and
     *                    normalised.
     * @param scale       scale factors (x, y, z), or null for unit scale. It is copied.
     * @return the transform.
     * @throws IllegalArgumentException if an array has a wrong length or the norm of the quaternion is zero or not
     *                                  finite.
     */
    public static NodeTransform ofTranslationRotationScale(
            final double[] translation, final double[] rotation, final double[] scale) {
        final var t = copyOrDefault(translation, new double[VECTOR_LENGTH], "translation");
        final var q = copyOrDefault(rotation, new double[]{1.0, 0.0, 0.0, 0.0}, "rotation");
        final var s = copyOrDefault(scale, new double[]{1.0, 1.0, 1.0}, "scale");

        var squaredNorm = 0.0;
        for (final var value : q) {
            squaredNorm += value * value;
        }
        final var norm = Math.sqrt(squaredNorm);
        if (norm == 0.0 || !Double.isFinite(norm)) {
            throw new IllegalArgumentException("the norm of the rotation must be finite and not zero");
        }

        // composed before normalising, so that the quaternion is normalised only once
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        Transform4x4.compose(t, 0, q, 0, s, 0, matrix, 0);
        for (var i = 0; i < QUATERNION_LENGTH; i++) {
            q[i] /= norm;
        }

        return new NodeTransform(Type.TRANSLATION_ROTATION_SCALE, t, q, s, List.of(), matrix);
    }

    /**
     * Creates a transform given by its matrix.
     *
     * @param matrix 16 values of the matrix in column-major order. They are copied.
     * @return the transform.
     * @throws IllegalArgumentException if the array is null or does not have 16 values.
     */
    public static NodeTransform ofMatrix(final double[] matrix) {
        if (matrix == null || matrix.length != Transform4x4.MATRIX_LENGTH) {
            throw new IllegalArgumentException("matrix must have 16 elements");
        }
        return new NodeTransform(Type.MATRIX, null, null, null, List.of(), matrix.clone());
    }

    /**
     * Creates a transform given by a list of operations, applied as in COLLADA and USD: the matrix is
     * {@code op0 * op1 * ... * opN}, so the last operation is the first one that acts on the points. An empty list
     * is the identity.
     *
     * @param operations operations. The list is copied.
     * @return the transform.
     * @throws IllegalArgumentException if the list or any of its elements is null.
     */
    public static NodeTransform ofOperations(final List<TransformOperation> operations) {
        if (operations == null || operations.stream().anyMatch(Objects::isNull)) {
            throw new IllegalArgumentException("operations and its elements must not be null");
        }
        final var copy = List.copyOf(operations);

        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        IDENTITY.getMatrix(matrix, 0);
        final var operationMatrix = new double[Transform4x4.MATRIX_LENGTH];
        for (final var operation : copy) {
            operation.getMatrix(operationMatrix, 0);
            Transform4x4.multiply(matrix, 0, operationMatrix, 0, matrix, 0);
        }

        return new NodeTransform(Type.OPERATIONS, null, null, null, copy, matrix);
    }

    /**
     * Gets the way this transform is defined.
     *
     * @return type of this transform.
     */
    public Type getType() {
        return type;
    }

    /**
     * Gets the translation.
     *
     * @return a copy of the translation (x, y, z), or null if the type is not
     * {@link Type#TRANSLATION_ROTATION_SCALE}.
     */
    public double[] getTranslation() {
        return copy(translation);
    }

    /**
     * Gets the rotation.
     *
     * @return a copy of the normalised rotation quaternion (a, b, c, d), scalar first, or null if the type is not
     * {@link Type#TRANSLATION_ROTATION_SCALE}.
     */
    public double[] getRotation() {
        return copy(rotation);
    }

    /**
     * Gets the scale.
     *
     * @return a copy of the scale factors (x, y, z), or null if the type is not
     * {@link Type#TRANSLATION_ROTATION_SCALE}.
     */
    public double[] getScale() {
        return copy(scale);
    }

    /**
     * Gets the operations.
     *
     * @return unmodifiable list of operations, empty if the type is not {@link Type#OPERATIONS}.
     */
    public List<TransformOperation> getOperations() {
        return operations;
    }

    /**
     * Writes the local matrix, without allocating memory.
     *
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @throws IllegalArgumentException if the matrix does not fit in the array. Nothing is written in that case.
     */
    public void getMatrix(final double[] result, final int offset) {
        TransformOperation.copyMatrix(matrix, result, offset);
    }

    /**
     * Writes the translation (x, y, z), the normalised rotation quaternion (a, b, c, d), scalar first, and the scale
     * (x, y, z), one after another, without allocating memory.
     *
     * @param result array where the 10 values are stored.
     * @param offset position of the translation in the array, where the 10 values must fit.
     * @return true if the values were written, false if the type is not
     * {@link Type#TRANSLATION_ROTATION_SCALE}, in which case nothing is written.
     */
    boolean getComponents(final double[] result, final int offset) {
        if (type != Type.TRANSLATION_ROTATION_SCALE) {
            return false;
        }
        System.arraycopy(translation, 0, result, offset, VECTOR_LENGTH);
        System.arraycopy(rotation, 0, result, offset + VECTOR_LENGTH, QUATERNION_LENGTH);
        System.arraycopy(scale, 0, result, offset + VECTOR_LENGTH + QUATERNION_LENGTH, VECTOR_LENGTH);
        return true;
    }

    /**
     * Copies an array that can be null.
     *
     * @param values array to copy, or null.
     * @return the copy, or null.
     */
    private static double[] copy(final double[] values) {
        return values != null ? values.clone() : null;
    }

    /**
     * Copies a component of a transform, or uses its neutral value.
     *
     * @param values       values given by the caller, or null.
     * @param defaultValue neutral value, which also gives the expected length.
     * @param name         name of the component, for the message of the exception.
     * @return a copy of the values, or the neutral value if they are null.
     * @throws IllegalArgumentException if the values have a wrong length.
     */
    private static double[] copyOrDefault(final double[] values, final double[] defaultValue, final String name) {
        if (values == null) {
            return defaultValue;
        }
        if (values.length != defaultValue.length) {
            throw new IllegalArgumentException(name + " must have " + defaultValue.length + " elements");
        }
        return values.clone();
    }

    /**
     * Way in which a transform is defined.
     * <p>
     * New values can be added in later versions, so a {@code switch} on this type needs a {@code default}.
     */
    public enum Type {

        /**
         * A translation, a rotation and a scale.
         */
        TRANSLATION_ROTATION_SCALE,

        /**
         * A matrix.
         */
        MATRIX,

        /**
         * A list of operations.
         */
        OPERATIONS
    }
}
