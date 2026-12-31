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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.NodeTransform;
import java.util.Set;

/**
 * A transform as glTF writes it for a node: a translation, a rotation given as a quaternion (a, b, c, d), scalar first,
 * and a scale, applied in the order {@code T * R * S}.
 * <p>
 * A matrix is decomposed with {@link Transform4x4#decompose}. That method of {@code irurueta-geometry} rejects
 * matrices with shear or with a scale of 0, which are decomposed here instead, orthogonalising the columns of the matrix
 * one after the other (Gram-Schmidt): a column of zeros gives a scale of 0, which is exact, and shear is removed, which
 * gives the closest transform and is indicated by {@link #isExact()}. The axes of a scale of 0 do not say how they are
 * rotated, so they are taken from the other axes and from a reference transform.
 * <p>
 * Several rotations and scales give the same matrix, since changing the signs of two scales is the same as rotating half
 * a turn around the third axis. With a reference transform, the rotation and scale that are closest to it are chosen, so
 * that consecutive transforms of an animation can be interpolated: a large turn stays a rotation, while scales that go
 * through 0 change their sign. Without a reference, only the X scale of a mirrored matrix is negative.
 * <p>
 * Instances are immutable.
 */
final class GLTFTransforms {

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Length of a column, as a fraction of the longest one, below which its scale is 0.
     */
    private static final double ZERO_TOLERANCE = 1e-12;

    /**
     * Largest error of an exact decomposition, as a fraction of the norm of the matrix. It is the precision of the
     * values that glTF stores, so matrices rounded to {@code float} are not reported as having shear.
     */
    private static final double EXACT_TOLERANCE = 1e-5;

    /**
     * Smallest length of the part of a reference axis that is perpendicular to a known axis for it to be used.
     */
    private static final double MIN_REFERENCE_LENGTH = 0.1;

    /**
     * Signs of the axes that keep a rotation right handed.
     */
    private static final int[][] PROPER_SIGNS = {{1, 1, 1}, {1, -1, -1}, {-1, 1, -1}, {-1, -1, 1}};

    /**
     * Translation (x, y, z).
     */
    private final double[] translation;

    /**
     * Rotation (a, b, c, d), scalar first.
     */
    private final double[] rotation;

    /**
     * Scale (x, y, z).
     */
    private final double[] scale;

    /**
     * Whether the composition of the three gives the matrix that was decomposed.
     */
    private final boolean exact;

    /**
     * Constructor. Arrays are kept by reference.
     *
     * @param translation translation.
     * @param rotation    rotation.
     * @param scale       scale.
     * @param exact       whether nothing was lost.
     */
    private GLTFTransforms(final double[] translation, final double[] rotation, final double[] scale,
                           final boolean exact) {
        this.translation = translation;
        this.rotation = rotation;
        this.scale = scale;
        this.exact = exact;
    }

    /**
     * Gets the translation.
     *
     * @return a copy of (x, y, z).
     */
    double[] getTranslation() {
        return translation.clone();
    }

    /**
     * Gets the rotation.
     *
     * @return a copy of the unit quaternion (a, b, c, d), scalar first.
     */
    double[] getRotation() {
        return rotation.clone();
    }

    /**
     * Gets the scale.
     *
     * @return a copy of (x, y, z).
     */
    double[] getScale() {
        return scale.clone();
    }

    /**
     * Indicates whether the composition of translation, rotation and scale gives the original transform. It does not if
     * the matrix has shear, a last row that is not (0, 0, 0, 1) or values that are not finite.
     *
     * @return true if nothing was lost.
     */
    boolean isExact() {
        return exact;
    }

    /**
     * Indicates whether a scale is 0, so that the rotation is not fully given by the matrix.
     *
     * @return true if one is.
     */
    boolean isDegenerate() {
        return scale[0] == 0.0 || scale[1] == 0.0 || scale[2] == 0.0;
    }

    /**
     * Writes the matrix {@code T * R * S}.
     *
     * @param result array of at least 16 values where the matrix is stored in column-major order.
     */
    void getMatrix(final double[] result) {
        Transform4x4.compose(translation, 0, rotation, 0, scale, 0, result, 0);
    }

    /**
     * Gets the rest transform of a node. Translation, rotation and scale that were given as such are not changed.
     *
     * @param transform local transform of the node.
     * @return the transform.
     * @throws IllegalArgumentException if the argument is null.
     */
    static GLTFTransforms rest(final NodeTransform transform) {
        if (transform == null) {
            throw new IllegalArgumentException("transform must not be null");
        }
        if (transform.getType() == NodeTransform.Type.TRANSLATION_ROTATION_SCALE) {
            return new GLTFTransforms(transform.getTranslation(), transform.getRotation(), transform.getScale(), true);
        }
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        transform.getMatrix(matrix, 0);
        return decompose(matrix, null);
    }

    /**
     * Gets the rest transform of a node that is written without animation, reporting what is lost.
     *
     * @param transform local transform of the node.
     * @param lost      set where {@link GeometryFeature#SCENE_HIERARCHY} is added if the result is not exact.
     * @return the transform.
     * @throws IllegalArgumentException if an argument is null.
     */
    static GLTFTransforms rest(final NodeTransform transform, final Set<GeometryFeature> lost) {
        if (lost == null) {
            throw new IllegalArgumentException("lost must not be null");
        }
        final var result = rest(transform);
        if (!result.exact) {
            lost.add(GeometryFeature.SCENE_HIERARCHY);
        }
        return result;
    }

    /**
     * Decomposes a matrix.
     *
     * @param matrix    16 values in column-major order.
     * @param reference transform that the result must be close to, or null.
     * @return the transform.
     * @throws IllegalArgumentException if the matrix is null or has less than 16 values.
     */
    static GLTFTransforms decompose(final double[] matrix, final GLTFTransforms reference) {
        if (matrix == null || matrix.length < Transform4x4.MATRIX_LENGTH) {
            throw new IllegalArgumentException("matrix must have 16 values");
        }
        final var translation = new double[VECTOR_LENGTH];
        final var rotation = new double[QUATERNION_LENGTH];
        final var scale = new double[VECTOR_LENGTH];
        final var decomposed = Transform4x4.decompose(matrix, 0, translation, 0, rotation, 0, scale, 0);
        if (decomposed && reference == null) {
            return new GLTFTransforms(translation, rotation, scale, true);
        }

        final var axes = new double[VECTOR_LENGTH][];
        final var lengths = new double[VECTOR_LENGTH];
        if (decomposed) {
            final var columns = axesOf(rotation);
            for (var i = 0; i < VECTOR_LENGTH; i++) {
                lengths[i] = Math.abs(scale[i]);
                axes[i] = times(columns[i], Math.signum(scale[i]));
            }
        } else {
            orthogonalise(matrix, axes, lengths);
            complete(axes, axesOf(reference == null ? null : reference.rotation));
            for (var i = 0; i < VECTOR_LENGTH; i++) {
                translation[i] = finite(matrix[MATRIX_SIZE * VECTOR_LENGTH + i]);
            }
        }

        final var signs = signs(axes, lengths, reference);
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            axes[i] = times(axes[i], signs[i]);
            // adding 0 avoids negative zeros
            scale[i] = signs[i] * lengths[i] + 0.0;
        }
        quaternionOf(axes, rotation);
        return new GLTFTransforms(translation, rotation, scale,
                decomposed || isComposedBy(matrix, translation, rotation, scale));
    }

    /**
     * Orthogonalises the columns of the 3x3 block of a matrix, one after the other.
     *
     * @param matrix  the matrix.
     * @param axes    array where the unit axes are stored, null for the columns that are 0 once orthogonalised.
     * @param lengths array where the lengths of the orthogonalised columns are stored.
     */
    private static void orthogonalise(final double[] matrix, final double[][] axes, final double[] lengths) {
        final var columns = new double[VECTOR_LENGTH][VECTOR_LENGTH];
        var longest = 0.0;
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            for (var j = 0; j < VECTOR_LENGTH; j++) {
                columns[i][j] = finite(matrix[i * MATRIX_SIZE + j]);
            }
            longest = Math.max(longest, norm(columns[i]));
        }
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            final var column = columns[i];
            for (var j = 0; j < i; j++) {
                if (axes[j] != null) {
                    remove(column, axes[j]);
                }
            }
            final var length = norm(column);
            if (length > ZERO_TOLERANCE * longest) {
                axes[i] = times(column, 1.0 / length);
                lengths[i] = length;
            }
        }
    }

    /**
     * Gives a direction to the axes that do not have one, so that the three of them are a rotation.
     *
     * @param axes      unit axes, orthogonal to each other, or null.
     * @param reference axes of the reference rotation.
     */
    private static void complete(final double[][] axes, final double[][] reference) {
        var known = -1;
        var count = 0;
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            if (axes[i] != null) {
                known = i;
                count++;
            }
        }
        if (count == 0) {
            System.arraycopy(reference, 0, axes, 0, VECTOR_LENGTH);
            return;
        }
        if (count == 1) {
            // the next axis is taken from the reference, or from another of its axes if it is along the known one
            final var next = (known + 1) % VECTOR_LENGTH;
            for (var i = 0; i < VECTOR_LENGTH && axes[next] == null; i++) {
                final var candidate = reference[(next + i) % VECTOR_LENGTH].clone();
                remove(candidate, axes[known]);
                final var length = norm(candidate);
                if (length > MIN_REFERENCE_LENGTH) {
                    axes[next] = times(candidate, 1.0 / length);
                }
            }
        }
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            if (axes[i] == null) {
                axes[i] = cross(axes[(i + 1) % VECTOR_LENGTH], axes[(i + 2) % VECTOR_LENGTH]);
            }
        }
    }

    /**
     * Chooses the signs of the axes that make them a rotation. With a reference, the cost of each choice is the sum of
     * the squared differences of the axes and of the scales, the latter relative to the largest scale.
     *
     * @param axes      unit axes, orthogonal to each other.
     * @param lengths   absolute values of the scales.
     * @param reference transform that the result must be close to, or null to change only the X axis.
     * @return the sign of each axis.
     */
    private static int[] signs(final double[][] axes, final double[] lengths, final GLTFTransforms reference) {
        final var handedness = dot(cross(axes[0], axes[1]), axes[2]) < 0.0 ? -1 : 1;
        if (reference == null) {
            return new int[]{handedness, 1, 1};
        }
        final var referenceAxes = axesOf(reference.rotation);
        var largest = 0.0;
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            largest = Math.max(largest, Math.max(lengths[i], Math.abs(reference.scale[i])));
        }
        final var unit = largest > 0.0 ? largest : 1.0;

        var result = new int[VECTOR_LENGTH];
        var best = Double.POSITIVE_INFINITY;
        for (final var proper : PROPER_SIGNS) {
            final var signs = new int[]{handedness * proper[0], proper[1], proper[2]};
            var cost = 0.0;
            for (var i = 0; i < VECTOR_LENGTH; i++) {
                final var difference = (signs[i] * lengths[i] - reference.scale[i]) / unit;
                // the squared distance between unit vectors is twice 1 minus their dot product
                cost += 2.0 * (1.0 - signs[i] * dot(axes[i], referenceAxes[i])) + difference * difference;
            }
            if (cost < best) {
                best = cost;
                result = signs;
            }
        }
        return result;
    }

    /**
     * Gets the axes of a rotation, which are the columns of its matrix.
     *
     * @param rotation quaternion, or null for the identity.
     * @return the three axes.
     */
    private static double[][] axesOf(final double[] rotation) {
        final var result = new double[][]{{1.0, 0.0, 0.0}, {0.0, 1.0, 0.0}, {0.0, 0.0, 1.0}};
        if (rotation != null) {
            final var matrix = new double[Transform4x4.MATRIX_LENGTH];
            Transform4x4.compose(new double[VECTOR_LENGTH], 0, rotation, 0, new double[]{1.0, 1.0, 1.0}, 0,
                    matrix, 0);
            for (var i = 0; i < VECTOR_LENGTH; i++) {
                System.arraycopy(matrix, i * MATRIX_SIZE, result[i], 0, VECTOR_LENGTH);
            }
        }
        return result;
    }

    /**
     * Gets the quaternion of a rotation given by its axes.
     *
     * @param axes   unit axes, orthogonal and right handed.
     * @param result array where the quaternion is stored.
     */
    private static void quaternionOf(final double[][] axes, final double[] result) {
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            System.arraycopy(axes[i], 0, matrix, i * MATRIX_SIZE, VECTOR_LENGTH);
        }
        matrix[Transform4x4.MATRIX_LENGTH - 1] = 1.0;
        // the matrix is a rotation, which can always be decomposed
        Transform4x4.decompose(matrix, 0, new double[VECTOR_LENGTH], 0, result, 0, new double[VECTOR_LENGTH], 0);
    }

    /**
     * Indicates whether a translation, a rotation and a scale give a matrix.
     *
     * @param matrix      the matrix.
     * @param translation translation.
     * @param rotation    rotation.
     * @param scale       scale.
     * @return true if all the values are within the tolerance.
     */
    private static boolean isComposedBy(final double[] matrix, final double[] translation, final double[] rotation,
                                        final double[] scale) {
        final var composed = new double[Transform4x4.MATRIX_LENGTH];
        Transform4x4.compose(translation, 0, rotation, 0, scale, 0, composed, 0);
        final var tolerance = EXACT_TOLERANCE * norm(scale);
        for (var i = 0; i < Transform4x4.MATRIX_LENGTH; i++) {
            // the translation and the last row are copied or constant, so they must be the same
            final var linear = i / MATRIX_SIZE < VECTOR_LENGTH && i % MATRIX_SIZE < VECTOR_LENGTH;
            // written so that values that are not finite are not accepted
            if (!(Math.abs(matrix[i] - composed[i]) <= (linear ? tolerance : 0.0))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Replaces a value that is not finite by 0.
     *
     * @param value the value.
     * @return a finite value.
     */
    private static double finite(final double value) {
        return Double.isFinite(value) ? value : 0.0;
    }

    /**
     * Removes from a vector its component along a unit axis.
     *
     * @param vector vector that is modified.
     * @param axis   unit axis.
     */
    private static void remove(final double[] vector, final double[] axis) {
        final var projection = dot(vector, axis);
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            vector[i] -= projection * axis[i];
        }
    }

    /**
     * Multiplies a vector by a factor.
     *
     * @param vector the vector.
     * @param factor the factor.
     * @return a new vector.
     */
    private static double[] times(final double[] vector, final double factor) {
        return new double[]{vector[0] * factor, vector[1] * factor, vector[2] * factor};
    }

    /**
     * Computes a dot product.
     *
     * @param first  a vector.
     * @param second another vector.
     * @return the product.
     */
    private static double dot(final double[] first, final double[] second) {
        return first[0] * second[0] + first[1] * second[1] + first[2] * second[2];
    }

    /**
     * Computes the norm of a vector.
     *
     * @param vector the vector.
     * @return the norm.
     */
    private static double norm(final double[] vector) {
        return Math.sqrt(dot(vector, vector));
    }

    /**
     * Computes a cross product.
     *
     * @param first  a vector.
     * @param second another vector.
     * @return the product.
     */
    private static double[] cross(final double[] first, final double[] second) {
        return new double[]{first[1] * second[2] - first[2] * second[1],
            first[2] * second[0] - first[0] * second[2],
            first[0] * second[1] - first[1] * second[0]};
    }
}
