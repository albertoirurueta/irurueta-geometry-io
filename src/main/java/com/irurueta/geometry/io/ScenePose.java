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
 * Pose of a {@link Scene}: the local transform that each node has at a given moment, and the global matrices and
 * normal matrices that result from them.
 * <p>
 * A new pose is the rest pose, that is, every node has the local transform defined in the scene. Changing a pose
 * changes neither its scene nor other poses of the same scene.
 * <p>
 * The global matrix of a node transforms from the space of the node to the space of the scene: it is the product of
 * the global matrix of its parent and its local matrix, or its local matrix if it is a root. Matrices are computed
 * in {@code double} precision, and rounded to {@code float} only when they are written to the arrays of the caller.
 * <p>
 * Global matrices are computed when they are first read after a change, in a single pass over all the nodes of the
 * scene. Hence, set all the nodes first and read the matrices afterwards, because reading between changes makes a
 * pass over the scene after each one.
 * <p>
 * All arrays are created by the constructor, and no other method allocates memory, except to report an error.
 * <p>
 * Instances are not safe for several threads, not even to read them: use one pose for each thread. The scene can be
 * shared by all of them.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, normal matrices are 3x3 with their 9 values in
 * column-major order, and quaternions are (a, b, c, d), scalar first.
 */
public final class ScenePose {

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Scene of this pose.
     */
    private final Scene scene;

    /**
     * Index of the parent of each node, or {@link Scene#NO_PARENT} for a root.
     */
    private final int[] parents;

    /**
     * Local matrices of all the nodes, 16 values per node in column-major order.
     */
    private final double[] localMatrices;

    /**
     * Global matrices of all the nodes, 16 values per node in column-major order. Only valid if {@link #changed}
     * is false.
     */
    private final double[] globalMatrices;

    /**
     * Scratch array where a normal matrix is computed before rounding it.
     */
    private final double[] normalMatrix = new double[Transform4x4.NORMAL_MATRIX_LENGTH];

    /**
     * Indicates that a local matrix has changed since the global matrices were computed.
     */
    private boolean changed;

    /**
     * Creates the rest pose of a scene.
     *
     * @param scene scene of the pose.
     * @throws IllegalArgumentException if the scene is null.
     * @throws ArithmeticException      if the scene has so many nodes that their matrices do not fit in an array.
     */
    public ScenePose(final Scene scene) {
        if (scene == null) {
            throw new IllegalArgumentException("scene must not be null");
        }
        this.scene = scene;

        final var count = scene.getNodeCount();
        parents = new int[count];
        localMatrices = new double[Math.multiplyExact(count, Transform4x4.MATRIX_LENGTH)];
        globalMatrices = new double[localMatrices.length];
        for (final var node : scene.getNodes()) {
            final var parent = node.getParent();
            parents[node.getIndex()] = parent != null ? parent.getIndex() : Scene.NO_PARENT;
        }
        reset();
    }

    /**
     * Gets the scene of this pose.
     *
     * @return scene of this pose.
     */
    public Scene getScene() {
        return scene;
    }

    /**
     * Sets the local transform of a node, relative to its parent.
     *
     * @param node      index of the node.
     * @param transform local transform.
     * @throws IllegalArgumentException if there is no node with the given index or the transform is null. The pose
     *                                  is not changed in that case.
     */
    public void setLocalTransform(final int node, final NodeTransform transform) {
        checkNode(node);
        if (transform == null) {
            throw new IllegalArgumentException("transform must not be null");
        }
        transform.getMatrix(localMatrices, node * Transform4x4.MATRIX_LENGTH);
        changed = true;
    }

    /**
     * Sets the local transform of a node as a scale, followed by a rotation and a translation: its local matrix is
     * {@code T * R * S}. Values are read from the arrays, which are not kept.
     *
     * @param node              index of the node.
     * @param translation       array containing the translation (x, y, z).
     * @param translationOffset position of the translation.
     * @param rotation          array containing the rotation quaternion (a, b, c, d), scalar first. It does not
     *                          need to be normalised.
     * @param rotationOffset    position of the quaternion.
     * @param scale             array containing the scale factors (x, y, z).
     * @param scaleOffset       position of the scale factors.
     * @throws IllegalArgumentException if there is no node with the given index, an array is null, a range does not
     *                                  fit in its array or the norm of the quaternion is zero or not finite. The
     *                                  pose is not changed in that case.
     */
    public void setLocalTransform(final int node, final double[] translation, final int translationOffset,
                                  final double[] rotation, final int rotationOffset, final double[] scale,
                                  final int scaleOffset) {
        checkNode(node);
        checkRange(translation, translationOffset, Transform4x4.VECTOR_LENGTH, "translation");
        checkRange(rotation, rotationOffset, QUATERNION_LENGTH, "rotation");
        checkRange(scale, scaleOffset, Transform4x4.VECTOR_LENGTH, "scale");
        checkQuaternion(rotation, rotationOffset);

        Transform4x4.compose(translation, translationOffset, rotation, rotationOffset, scale, scaleOffset,
                localMatrices, node * Transform4x4.MATRIX_LENGTH);
        changed = true;
    }

    /**
     * Sets the local matrix of a node, relative to its parent.
     *
     * @param node   index of the node.
     * @param matrix array containing the 16 values of the matrix in column-major order. They are copied.
     * @param offset position of the matrix.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the matrix
     *                                  does not fit in it. The pose is not changed in that case.
     */
    public void setLocalMatrix(final int node, final double[] matrix, final int offset) {
        checkNode(node);
        checkRange(matrix, offset, Transform4x4.MATRIX_LENGTH, "matrix");
        System.arraycopy(matrix, offset, localMatrices, node * Transform4x4.MATRIX_LENGTH,
                Transform4x4.MATRIX_LENGTH);
        changed = true;
    }

    /**
     * Restores the local transform that a node has in the scene.
     *
     * @param node index of the node.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public void resetLocalTransform(final int node) {
        scene.getNode(node).getLocalTransform().getMatrix(localMatrices, node * Transform4x4.MATRIX_LENGTH);
        changed = true;
    }

    /**
     * Restores the rest pose: every node gets the local transform that it has in the scene.
     */
    public void reset() {
        for (var i = 0; i < parents.length; i++) {
            resetLocalTransform(i);
        }
    }

    /**
     * Writes the local matrix of a node, relative to its parent.
     *
     * @param node   index of the node.
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the matrix
     *                                  does not fit in it. Nothing is written in that case.
     */
    public void getLocalMatrix(final int node, final float[] result, final int offset) {
        checkNode(node);
        checkResult(result, offset, Transform4x4.MATRIX_LENGTH);
        round(localMatrices, node * Transform4x4.MATRIX_LENGTH, result, offset, Transform4x4.MATRIX_LENGTH);
    }

    /**
     * Writes the global matrix of a node, which transforms from the space of the node to the space of the scene.
     *
     * @param node   index of the node.
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the matrix
     *                                  does not fit in it. Nothing is written in that case.
     */
    public void getGlobalMatrix(final int node, final float[] result, final int offset) {
        checkNode(node);
        checkResult(result, offset, Transform4x4.MATRIX_LENGTH);
        evaluate();
        round(globalMatrices, node * Transform4x4.MATRIX_LENGTH, result, offset, Transform4x4.MATRIX_LENGTH);
    }

    /**
     * Writes the global matrices of all the nodes, one after another in order of index.
     *
     * @param result array where 16 values per node are stored, each matrix in column-major order.
     * @param offset position of the matrix of the first node in the array.
     * @throws IllegalArgumentException if the array is null or the matrices do not fit in it. Nothing is written in
     *                                  that case.
     */
    public void getGlobalMatrices(final float[] result, final int offset) {
        checkResult(result, offset, globalMatrices.length);
        evaluate();
        round(globalMatrices, 0, result, offset, globalMatrices.length);
    }

    /**
     * Writes the normal matrix of a node: the inverse transpose of the upper 3x3 part of its global matrix. A normal
     * must be normalised after applying it.
     * <p>
     * A node whose global matrix cannot be inverted (for example, because a scale is 0) has no normal matrix: zeros
     * are written, so that the values of a previous pose are never used.
     *
     * @param node   index of the node.
     * @param result array where the 9 values of the normal matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @return true if the normal matrix was computed, false if it does not exist and zeros were written.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the matrix
     *                                  does not fit in it. Nothing is written in that case.
     */
    public boolean getNormalMatrix(final int node, final float[] result, final int offset) {
        checkNode(node);
        checkResult(result, offset, Transform4x4.NORMAL_MATRIX_LENGTH);
        evaluate();
        return writeNormalMatrix(node, result, offset);
    }

    /**
     * Writes the normal matrices of all the nodes, one after another in order of index, as
     * {@link #getNormalMatrix(int, float[], int)} does: zeros are written for the nodes that have none.
     *
     * @param result array where 9 values per node are stored, each matrix in column-major order.
     * @param offset position of the matrix of the first node in the array.
     * @throws IllegalArgumentException if the array is null or the matrices do not fit in it. Nothing is written in
     *                                  that case.
     */
    public void getNormalMatrices(final float[] result, final int offset) {
        checkResult(result, offset, parents.length * Transform4x4.NORMAL_MATRIX_LENGTH);
        evaluate();
        for (var i = 0; i < parents.length; i++) {
            writeNormalMatrix(i, result, offset + i * Transform4x4.NORMAL_MATRIX_LENGTH);
        }
    }

    /**
     * Computes all the global matrices if a local one has changed. Parents have lower indices than their children,
     * so one pass in order of index is enough.
     */
    private void evaluate() {
        if (!changed) {
            return;
        }
        for (var i = 0; i < parents.length; i++) {
            final var position = i * Transform4x4.MATRIX_LENGTH;
            final var parent = parents[i];
            if (parent == Scene.NO_PARENT) {
                System.arraycopy(localMatrices, position, globalMatrices, position, Transform4x4.MATRIX_LENGTH);
            } else {
                Transform4x4.multiply(globalMatrices, parent * Transform4x4.MATRIX_LENGTH, localMatrices, position,
                        globalMatrices, position);
            }
        }
        changed = false;
    }

    /**
     * Writes the normal matrix of a node, or zeros if it has none. Global matrices must be up to date.
     *
     * @param node   index of the node.
     * @param result array where the 9 values are stored.
     * @param offset position of the matrix in the array.
     * @return true if the normal matrix exists.
     */
    private boolean writeNormalMatrix(final int node, final float[] result, final int offset) {
        final var exists = Transform4x4.normalMatrix(globalMatrices, node * Transform4x4.MATRIX_LENGTH,
                normalMatrix, 0);
        if (exists) {
            round(normalMatrix, 0, result, offset, Transform4x4.NORMAL_MATRIX_LENGTH);
        } else {
            Arrays.fill(result, offset, offset + Transform4x4.NORMAL_MATRIX_LENGTH, 0.0f);
        }
        return exists;
    }

    /**
     * Checks that there is a node with an index.
     *
     * @param node index of the node.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    private void checkNode(final int node) {
        scene.getNode(node);
    }

    /**
     * Checks that a quaternion gives a rotation.
     *
     * @param rotation array containing the quaternion, where its range fits.
     * @param offset   position of the quaternion.
     * @throws IllegalArgumentException if the norm of the quaternion is zero or not finite.
     */
    private static void checkQuaternion(final double[] rotation, final int offset) {
        var squaredNorm = 0.0;
        for (var i = 0; i < QUATERNION_LENGTH; i++) {
            squaredNorm += rotation[offset + i] * rotation[offset + i];
        }
        // the same condition as NodeTransform: the square root of the sum must be a positive finite value
        if (squaredNorm == 0.0 || !Double.isFinite(squaredNorm)) {
            throw new IllegalArgumentException("the norm of the rotation must be finite and not zero");
        }
    }

    /**
     * Checks that a range fits in an array of values given by the caller.
     *
     * @param values array, which can be null.
     * @param offset position of the range.
     * @param length number of values of the range.
     * @param name   name of the array, for the message of the exception.
     * @throws IllegalArgumentException if the array is null or the range does not fit in it.
     */
    private static void checkRange(final double[] values, final int offset, final int length, final String name) {
        if (values == null || offset < 0 || offset > values.length - length) {
            throw new IllegalArgumentException(name + " does not have " + length + " values at offset " + offset);
        }
    }

    /**
     * Checks that a range fits in the array where results are written.
     *
     * @param result array, which can be null.
     * @param offset position of the range.
     * @param length number of values of the range.
     * @throws IllegalArgumentException if the array is null or the range does not fit in it.
     */
    private static void checkResult(final float[] result, final int offset, final int length) {
        if (result == null || offset < 0 || offset > result.length - length) {
            throw new IllegalArgumentException(length + " values do not fit in the result at offset " + offset);
        }
    }

    /**
     * Rounds values to {@code float}.
     *
     * @param source       values to round.
     * @param sourceOffset position of the first value.
     * @param result       array where the rounded values are stored.
     * @param resultOffset position of the first result.
     * @param length       number of values.
     */
    private static void round(final double[] source, final int sourceOffset, final float[] result,
                              final int resultOffset, final int length) {
        for (var i = 0; i < length; i++) {
            result[resultOffset + i] = (float) source[sourceOffset + i];
        }
    }
}
