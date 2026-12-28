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

/**
 * Skin of a {@link Scene}: the joints that deform a mesh and, for each of them, its inverse bind matrix. Instances
 * are immutable.
 * <p>
 * A joint is a node of the scene, referred to by its index. The position of a joint inside the skin (from 0 to
 * {@link #getJointCount()} - 1) is the value that the joint indices of the vertices refer to.
 * <p>
 * The inverse bind matrix of a joint is a 4 x 4 matrix, stored in column-major order, that goes from the space of the
 * mesh to the space of that joint in the bind pose, which is the pose in which the mesh was bound to the joints.
 * <p>
 * The skeleton root is only information about the hierarchy of the joints: it does not change any matrix.
 */
public final class SceneSkin {

    /**
     * Value of the skeleton root of a skin that does not declare one.
     */
    public static final int NO_SKELETON_ROOT = -1;

    /**
     * Maximum number of joints of a skin, because joint indices are unsigned shorts.
     */
    public static final int MAX_JOINTS = 65536;

    /**
     * Number of values of a 4 x 4 matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Distance between two consecutive diagonal elements of a column-major 4 x 4 matrix.
     */
    private static final int DIAGONAL_STEP = 5;

    /**
     * Name of the skin, or {@code null} if it has none.
     */
    private final String name;

    /**
     * Index of the node of each joint.
     */
    private final int[] joints;

    /**
     * Inverse bind matrices of all joints, one after another, each with 16 values in column-major order.
     */
    private final double[] inverseBindMatrices;

    /**
     * Index of the node that is the root of the skeleton, or {@link #NO_SKELETON_ROOT}.
     */
    private final int skeletonRoot;

    /**
     * Constructor. Arrays are copied.
     *
     * @param name                name of the skin, or {@code null} if it has none.
     * @param joints              index of the node of each joint in the scene; neither {@code null} nor empty, with
     *                            at most {@link #MAX_JOINTS} non-negative values.
     * @param inverseBindMatrices 16 values per joint, in column-major order, each matrix going from the space of the
     *                            mesh to that of its joint in the bind pose; {@code null} if all of them are the
     *                            identity.
     * @param skeletonRoot        index of the node that is the root of the skeleton, or {@link #NO_SKELETON_ROOT}.
     * @throws IllegalArgumentException if joints is {@code null} or empty, has more than {@link #MAX_JOINTS} values
     *                                  or a negative one, the number of matrix values is not 16 per joint, a matrix
     *                                  value is not finite, or the skeleton root is less than
     *                                  {@link #NO_SKELETON_ROOT}.
     */
    public SceneSkin(final String name, final int[] joints, final double[] inverseBindMatrices,
            final int skeletonRoot) {
        checkJoints(joints);
        if (inverseBindMatrices != null) {
            checkMatrices(inverseBindMatrices, joints.length);
        }
        if (skeletonRoot < NO_SKELETON_ROOT) {
            throw new IllegalArgumentException("invalid skeleton root: " + skeletonRoot);
        }
        this.name = name;
        this.joints = joints.clone();
        this.inverseBindMatrices = inverseBindMatrices != null ? inverseBindMatrices.clone()
                : identities(joints.length);
        this.skeletonRoot = skeletonRoot;
    }

    /**
     * Gets the name of this skin.
     *
     * @return name of the skin, or {@code null} if it has none.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the number of joints of this skin.
     *
     * @return number of joints, at least 1.
     */
    public int getJointCount() {
        return joints.length;
    }

    /**
     * Gets the node of a joint.
     *
     * @param joint index of the joint in this skin.
     * @return index of the node of the joint in the scene.
     * @throws IllegalArgumentException if the joint is out of range.
     */
    public int getJoint(final int joint) {
        checkJointIndex(joint);
        return joints[joint];
    }

    /**
     * Copies the inverse bind matrix of a joint, which goes from the space of the mesh to that of the joint in the
     * bind pose.
     *
     * @param joint  index of the joint in this skin.
     * @param result array where the 16 values are stored, in column-major order.
     * @param offset position of the array where the first value is stored.
     * @throws IllegalArgumentException if the joint is out of range, or the 16 values do not fit in the array at the
     *                                  given offset.
     */
    public void getInverseBindMatrix(final int joint, final double[] result, final int offset) {
        checkJointIndex(joint);
        if (result == null || offset < 0 || offset > result.length - MATRIX_SIZE) {
            throw new IllegalArgumentException("16 values do not fit in the result at offset " + offset);
        }
        System.arraycopy(inverseBindMatrices, joint * MATRIX_SIZE, result, offset, MATRIX_SIZE);
    }

    /**
     * Gets the root of the skeleton, which is only information and does not change any matrix.
     *
     * @return index of the node that is the root of the skeleton, or {@link #NO_SKELETON_ROOT}.
     */
    public int getSkeletonRoot() {
        return skeletonRoot;
    }

    /**
     * Checks that a joint belongs to this skin.
     *
     * @param joint index of the joint in this skin.
     * @throws IllegalArgumentException if the joint is out of range.
     */
    private void checkJointIndex(final int joint) {
        if (joint < 0 || joint >= joints.length) {
            throw new IllegalArgumentException("joint out of range: " + joint);
        }
    }

    /**
     * Checks the nodes of the joints.
     *
     * @param joints index of the node of each joint.
     * @throws IllegalArgumentException if the array is {@code null} or empty, has more than {@link #MAX_JOINTS}
     *                                  values or a negative one.
     */
    private static void checkJoints(final int[] joints) {
        if (joints == null || joints.length == 0 || joints.length > MAX_JOINTS) {
            throw new IllegalArgumentException("a skin must have between 1 and " + MAX_JOINTS + " joints");
        }
        for (final var node : joints) {
            if (node < 0) {
                throw new IllegalArgumentException("node of a joint must not be negative: " + node);
            }
        }
    }

    /**
     * Checks the values of the inverse bind matrices.
     *
     * @param matrices   values of the matrices.
     * @param jointCount number of joints.
     * @throws IllegalArgumentException if there are not 16 values per joint or any value is not finite.
     */
    private static void checkMatrices(final double[] matrices, final int jointCount) {
        if (matrices.length != jointCount * MATRIX_SIZE) {
            throw new IllegalArgumentException("there must be 16 values per joint, but the joint count is "
                    + jointCount + " and the number of values is " + matrices.length);
        }
        for (final var value : matrices) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException("values of the matrices must be finite: " + value);
            }
        }
    }

    /**
     * Creates the identity matrices of all joints.
     *
     * @param jointCount number of joints.
     * @return values of one identity matrix per joint.
     */
    private static double[] identities(final int jointCount) {
        final var result = new double[jointCount * MATRIX_SIZE];
        for (var start = 0; start < result.length; start += MATRIX_SIZE) {
            for (var diagonal = 0; diagonal < MATRIX_SIZE; diagonal += DIAGONAL_STEP) {
                result[start + diagonal] = 1.0;
            }
        }
        return result;
    }
}
