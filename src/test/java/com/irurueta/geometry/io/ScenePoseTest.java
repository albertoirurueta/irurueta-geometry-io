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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.irurueta.algebra.AlgebraException;
import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.Transform4x4;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link ScenePose}.
 */
class ScenePoseTest {

    /**
     * Tolerance of the values of the matrices.
     */
    private static final float TOLERANCE = 1e-5f;

    /**
     * Index of the root of the sample scene.
     */
    private static final int ROOT = 0;

    /**
     * Index of the node that is changed, a child of the root.
     */
    private static final int ARM = 1;

    /**
     * Index of the child of {@link #ARM}.
     */
    private static final int HAND = 2;

    /**
     * Index of the child of {@link #HAND}.
     */
    private static final int FINGER = 3;

    /**
     * Index of the sibling of {@link #ARM}.
     */
    private static final int SIBLING = 4;

    /**
     * Index of the second root.
     */
    private static final int OTHER_ROOT = 5;

    /**
     * Number of nodes of the sample scene.
     */
    private static final int NODE_COUNT = 6;

    /**
     * Number of values of a matrix.
     */
    private static final int LENGTH = Transform4x4.MATRIX_LENGTH;

    /**
     * Number of values of a normal matrix.
     */
    private static final int NORMAL_LENGTH = Transform4x4.NORMAL_MATRIX_LENGTH;

    /**
     * Number of rows of a matrix.
     */
    private static final int SIZE = 4;

    /**
     * Offset used in the arrays given to the pose.
     */
    private static final int OFFSET = 3;

    /**
     * Value of the elements of an array that must not be written.
     */
    private static final float UNTOUCHED = -7.0f;

    /**
     * Number of nodes of the long chain.
     */
    private static final int CHAIN_LENGTH = 100_000;

    /**
     * Iterations run before the allocated memory is measured.
     */
    private static final int WARM_UP = 20_000;

    /**
     * Iterations whose allocated memory is measured.
     */
    private static final int ITERATIONS = 100_000;

    /**
     * Blending factor halfway between two poses.
     */
    private static final double HALF = 0.5;

    /**
     * Number of blending factors used when blending repeatedly: 0, 0.5 and 1.
     */
    private static final int BLEND_FACTORS = 3;

    /**
     * Angle in radians of the rotation of one of the blended poses.
     */
    private static final double ANGLE = 1.2;

    /**
     * Value of the matrix that adds shear: row 0 of column 1.
     */
    private static final double SHEAR = 0.7;

    /**
     * Scale factors that are not uniform.
     */
    private static final double[] NON_UNIFORM_SCALE = {2.0, 3.0, 0.5};

    /**
     * Quaternion (a, b, c, d) of a rotation that is not around a coordinate axis, not normalised.
     */
    private static final double[] ROTATION = {2.0, 0.4, -0.6, 0.8};

    /**
     * Translation used to change a node.
     */
    private static final double[] TRANSLATION = {5.0, -2.0, 1.5};

    /**
     * The constructor rejects a null scene.
     */
    @Test
    void constructor_whenSceneIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ScenePose(null));
    }

    /**
     * The scene of the pose is the one given.
     */
    @Test
    void getScene_whenPoseIsCreated_returnsItsScene() {
        final var scene = sampleScene();

        assertSame(scene, new ScenePose(scene).getScene());
    }

    /**
     * A new pose has the matrices of the scene multiplied along the hierarchy.
     *
     * @throws AlgebraException never.
     */
    @Test
    void getGlobalMatrix_whenPoseIsNew_returnsProductOfTheRestTransforms() throws AlgebraException {
        final var scene = sampleScene();
        final var pose = new ScenePose(scene);

        for (final var node : scene.getNodes()) {
            var expected = restMatrix(node);
            for (var parent = node.getParent(); parent != null; parent = parent.getParent()) {
                expected = restMatrix(parent).multiplyAndReturnNew(expected);
            }
            assertArrayEquals(toFloats(expected), global(pose, node.getIndex()), TOLERANCE);
            assertArrayEquals(toFloats(restMatrix(node)), local(pose, node.getIndex()), TOLERANCE);
        }
    }

    /**
     * Changing a node moves it and its descendants and not the other nodes.
     *
     * @throws AlgebraException never.
     */
    @Test
    void setLocalTransform_whenNodeChanges_movesOnlyItAndItsDescendants() throws AlgebraException {
        final var scene = sampleScene();
        final var pose = new ScenePose(scene);
        final var before = allGlobals(pose);
        final var transform = NodeTransform.ofTranslationRotationScale(TRANSLATION, ROTATION, null);

        pose.setLocalTransform(ARM, transform);

        final var arm = restMatrix(scene.getNode(ROOT)).multiplyAndReturnNew(matrixOf(transform));
        final var hand = arm.multiplyAndReturnNew(restMatrix(scene.getNode(HAND)));
        final var finger = hand.multiplyAndReturnNew(restMatrix(scene.getNode(FINGER)));
        assertAll(
                () -> assertArrayEquals(toFloats(arm), global(pose, ARM), TOLERANCE),
                () -> assertArrayEquals(toFloats(hand), global(pose, HAND), TOLERANCE),
                () -> assertArrayEquals(toFloats(finger), global(pose, FINGER), TOLERANCE),
                () -> assertArrayEquals(nodeMatrix(before, ROOT), global(pose, ROOT)),
                () -> assertArrayEquals(nodeMatrix(before, SIBLING), global(pose, SIBLING)),
                () -> assertArrayEquals(nodeMatrix(before, OTHER_ROOT), global(pose, OTHER_ROOT)));
    }

    /**
     * Changing a pose changes neither the scene nor another pose of it.
     */
    @Test
    void setLocalTransform_whenNodeChanges_doesNotChangeSceneNorOtherPoses() {
        final var scene = sampleScene();
        final var pose = new ScenePose(scene);
        final var other = new ScenePose(scene);
        final var rest = allGlobals(other);
        final var restTransform = scene.getNode(ARM).getLocalTransform();

        pose.setLocalTransform(ARM, NodeTransform.IDENTITY);
        pose.getGlobalMatrix(ARM, new float[LENGTH], 0);

        assertAll(
                () -> assertSame(restTransform, scene.getNode(ARM).getLocalTransform()),
                () -> assertArrayEquals(rest, allGlobals(other)),
                () -> assertArrayEquals(rest, allGlobals(new ScenePose(scene))));
    }

    /**
     * A change made after the matrices have been read is seen by the next reading.
     */
    @Test
    void getGlobalMatrix_whenNodeChangesAfterReading_returnsNewMatrix() {
        final var pose = new ScenePose(sampleScene());
        final var before = global(pose, HAND);

        pose.setLocalTransform(ARM, NodeTransform.IDENTITY);

        assertFalse(Arrays.equals(before, global(pose, HAND)));
    }

    /**
     * The setter that takes arrays gives the same matrices as an equivalent transform.
     */
    @Test
    void setLocalTransform_whenValuesAreInArrays_composesThem() {
        final var expected = new ScenePose(sampleScene());
        expected.setLocalTransform(ARM,
                NodeTransform.ofTranslationRotationScale(TRANSLATION, ROTATION, NON_UNIFORM_SCALE));
        final var pose = new ScenePose(sampleScene());

        pose.setLocalTransform(ARM, shifted(TRANSLATION), OFFSET, shifted(ROTATION), OFFSET,
                shifted(NON_UNIFORM_SCALE), OFFSET);

        assertArrayEquals(allGlobals(expected), allGlobals(pose), TOLERANCE);
    }

    /**
     * The local matrix is copied from its position in the array.
     */
    @Test
    void setLocalMatrix_whenMatrixHasOffset_copiesIt() {
        final var matrix = new double[LENGTH];
        NodeTransform.ofTranslationRotationScale(TRANSLATION, ROTATION, NON_UNIFORM_SCALE).getMatrix(matrix, 0);
        final var values = shifted(matrix);
        final var pose = new ScenePose(sampleScene());

        pose.setLocalMatrix(ARM, values, OFFSET);
        Arrays.fill(values, 0.0);

        assertArrayEquals(toFloats(matrix), local(pose, ARM), TOLERANCE);
    }

    /**
     * Resetting a node restores only that node.
     */
    @Test
    void resetLocalTransform_whenNodeWasChanged_restoresOnlyThatNode() {
        final var pose = new ScenePose(sampleScene());
        final var rest = local(pose, ARM);
        pose.setLocalTransform(ARM, NodeTransform.IDENTITY);
        pose.setLocalTransform(HAND, NodeTransform.IDENTITY);
        final var identity = local(pose, HAND);
        pose.getGlobalMatrix(ARM, new float[LENGTH], 0);

        pose.resetLocalTransform(ARM);

        assertAll(
                () -> assertArrayEquals(rest, local(pose, ARM)),
                () -> assertArrayEquals(identity, local(pose, HAND)));
    }

    /**
     * Resetting the pose restores the rest pose.
     */
    @Test
    void reset_whenNodesWereChanged_restoresRestPose() {
        final var pose = new ScenePose(sampleScene());
        final var rest = allGlobals(pose);
        pose.setLocalTransform(ROOT, NodeTransform.IDENTITY);
        pose.setLocalTransform(FINGER, NodeTransform.IDENTITY);
        allGlobals(pose);

        pose.reset();

        assertArrayEquals(rest, allGlobals(pose));
    }

    /**
     * All the global matrices are written in order of index, and nothing else.
     */
    @Test
    void getGlobalMatrices_whenResultHasOffset_writesMatricesInOrderOfIndex() {
        final var pose = new ScenePose(sampleScene());
        final var result = untouched(OFFSET + NODE_COUNT * LENGTH + OFFSET);

        pose.getGlobalMatrices(result, OFFSET);

        final var expected = untouched(result.length);
        for (var i = 0; i < NODE_COUNT; i++) {
            pose.getGlobalMatrix(i, expected, OFFSET + i * LENGTH);
        }
        assertArrayEquals(expected, result);
    }

    /**
     * Matrices of one node are written only in their range.
     */
    @Test
    void getGlobalMatrix_whenResultHasOffset_leavesRestOfArrayUntouched() {
        final var pose = new ScenePose(sampleScene());
        final var global = untouched(OFFSET + LENGTH + OFFSET);
        final var local = untouched(OFFSET + LENGTH + OFFSET);
        final var normal = untouched(OFFSET + NORMAL_LENGTH + OFFSET);

        pose.getGlobalMatrix(HAND, global, OFFSET);
        pose.getLocalMatrix(HAND, local, OFFSET);
        pose.getNormalMatrix(HAND, normal, OFFSET);

        assertAll(
                () -> assertUntouchedOutside(global, LENGTH),
                () -> assertUntouchedOutside(local, LENGTH),
                () -> assertUntouchedOutside(normal, NORMAL_LENGTH));
    }

    /**
     * Normals transformed with the normal matrix stay perpendicular to the transformed surface.
     */
    @Test
    void getNormalMatrix_whenScaleIsNotUniform_keepsNormalsPerpendicular() {
        final var pose = new ScenePose(sampleScene());
        pose.setLocalTransform(ARM,
                NodeTransform.ofTranslationRotationScale(TRANSLATION, ROTATION, NON_UNIFORM_SCALE));
        final var matrix = global(pose, ARM);
        final var normalMatrix = new float[NORMAL_LENGTH];
        final var tangent = new float[]{1.0f, -1.0f, 0.0f};
        final var bitangent = new float[]{1.0f, 1.0f, -2.0f};
        final var normal = new float[]{1.0f, 1.0f, 1.0f};

        assertTrue(pose.getNormalMatrix(ARM, normalMatrix, 0));

        final var transformed = multiply(normalMatrix, 3, normal);
        assertAll(
                () -> assertEquals(0.0f, dot(transformed, multiply(matrix, SIZE, tangent)), TOLERANCE),
                () -> assertEquals(0.0f, dot(transformed, multiply(matrix, SIZE, bitangent)), TOLERANCE));
    }

    /**
     * A node that cannot be inverted gives zeros and false, also for its descendants and replacing previous values.
     */
    @Test
    void getNormalMatrix_whenScaleIsZero_writesZerosAndReturnsFalse() {
        final var pose = new ScenePose(sampleScene());
        final var result = untouched(NORMAL_LENGTH);
        assertTrue(pose.getNormalMatrix(ARM, result, 0));

        pose.setLocalTransform(ARM, NodeTransform.ofTranslationRotationScale(null, null, new double[]{1.0, 0.0, 1.0}));

        assertAll(
                () -> assertFalse(pose.getNormalMatrix(ARM, result, 0)),
                () -> assertArrayEquals(new float[NORMAL_LENGTH], result),
                () -> assertFalse(pose.getNormalMatrix(FINGER, new float[NORMAL_LENGTH], 0)),
                () -> assertTrue(pose.getNormalMatrix(SIBLING, new float[NORMAL_LENGTH], 0)));
    }

    /**
     * All the normal matrices are written in order of index, with zeros for the nodes that have none.
     */
    @Test
    void getNormalMatrices_whenANodeCannotBeInverted_writesZerosForItAndItsDescendants() {
        final var pose = new ScenePose(sampleScene());
        pose.setLocalTransform(HAND, NodeTransform.ofTranslationRotationScale(null, null, new double[]{0.0, 1.0, 1.0}));
        final var result = untouched(OFFSET + NODE_COUNT * NORMAL_LENGTH + OFFSET);

        pose.getNormalMatrices(result, OFFSET);

        final var expected = untouched(result.length);
        for (var i = 0; i < NODE_COUNT; i++) {
            pose.getNormalMatrix(i, expected, OFFSET + i * NORMAL_LENGTH);
        }
        final var handStart = OFFSET + HAND * NORMAL_LENGTH;
        assertAll(
                () -> assertArrayEquals(expected, result),
                () -> assertArrayEquals(new float[2 * NORMAL_LENGTH],
                        Arrays.copyOfRange(result, handStart, handStart + 2 * NORMAL_LENGTH)));
    }

    /**
     * A scene without nodes has a pose without matrices.
     */
    @Test
    void getGlobalMatrices_whenSceneIsEmpty_writesNothing() {
        final var pose = new ScenePose(new Scene.Builder().build());
        final var result = untouched(OFFSET);

        pose.reset();
        pose.getGlobalMatrices(result, OFFSET);
        pose.getNormalMatrices(result, 0);

        assertArrayEquals(untouched(OFFSET), result);
    }

    /**
     * A very deep hierarchy is evaluated without recursion.
     */
    @Test
    void getGlobalMatrix_whenHierarchyIsAVeryLongChain_accumulatesAllTransforms() {
        final var builder = new Scene.Builder();
        final var step = NodeTransform.ofTranslationRotationScale(new double[]{1.0, 0.0, 0.0}, null, null);
        var parent = Scene.NO_PARENT;
        for (var i = 0; i < CHAIN_LENGTH; i++) {
            parent = builder.addNode(null, parent, step);
        }
        final var pose = new ScenePose(builder.build());

        final var matrix = global(pose, parent);

        assertEquals(CHAIN_LENGTH, matrix[LENGTH - SIZE], TOLERANCE);
    }

    /**
     * Methods that take a node reject indices that do not exist, without changing the pose.
     *
     * @param node index that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, NODE_COUNT})
    void setLocalTransform_whenNodeDoesNotExist_throwsIllegalArgumentException(final int node) {
        final var pose = new ScenePose(sampleScene());
        final var rest = allGlobals(pose);
        final var values = new double[LENGTH];
        Arrays.fill(values, 1.0);
        final var result = new float[LENGTH];

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setLocalTransform(node, NodeTransform.IDENTITY)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setLocalTransform(node, values, 0, values, 0, values, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setLocalMatrix(node, values, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.resetLocalTransform(node)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getLocalMatrix(node, result, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getGlobalMatrix(node, result, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getNormalMatrix(node, result, 0)),
                () -> assertArrayEquals(rest, allGlobals(pose)));
    }

    /**
     * Invalid transforms and arrays are rejected without changing the pose.
     */
    @Test
    void setLocalTransform_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var pose = new ScenePose(sampleScene());
        final var rest = allGlobals(pose);
        final var values = new double[LENGTH];
        Arrays.fill(values, 1.0);
        final var last = LENGTH - 1;

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setLocalTransform(ARM, null)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setLocalTransform(ARM, null, 0, values, 0, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setLocalTransform(ARM, values, last, values, 0, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setLocalTransform(ARM, values, 0, values, -1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setLocalTransform(ARM, values, 0, values, 0, values, last)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setLocalMatrix(ARM, null, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setLocalMatrix(ARM, values, 1)),
                () -> assertArrayEquals(rest, allGlobals(pose)));
    }

    /**
     * A quaternion whose norm is zero or not finite is rejected without changing the pose.
     *
     * @param value value of the four components of the quaternion.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.NaN, Double.POSITIVE_INFINITY})
    void setLocalTransform_whenQuaternionNormIsInvalid_leavesPoseUnchanged(final double value) {
        final var pose = new ScenePose(sampleScene());
        final var rest = allGlobals(pose);
        final var rotation = new double[]{value, value, value, value};

        assertThrows(IllegalArgumentException.class,
                () -> pose.setLocalTransform(ARM, TRANSLATION, 0, rotation, 0, NON_UNIFORM_SCALE, 0));

        assertArrayEquals(rest, allGlobals(pose));
    }

    /**
     * Results that do not fit are rejected without writing anything.
     */
    @Test
    void getGlobalMatrix_whenResultDoesNotFit_throwsIllegalArgumentException() {
        final var pose = new ScenePose(sampleScene());
        final var result = untouched(LENGTH);
        final var all = untouched(NODE_COUNT * LENGTH);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getLocalMatrix(ARM, result, 1)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getGlobalMatrix(ARM, result, -1)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getGlobalMatrix(ARM, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getNormalMatrix(ARM, result, LENGTH - NORMAL_LENGTH + 1)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getGlobalMatrices(all, 1)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getNormalMatrices(result, 0)),
                () -> assertArrayEquals(untouched(LENGTH), result),
                () -> assertArrayEquals(untouched(NODE_COUNT * LENGTH), all));
    }

    /**
     * Changing nodes with the setters that take arrays and reading the matrices allocates no memory.
     */
    @Test
    void getGlobalMatrices_whenPoseIsEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var pose = new ScenePose(sampleScene());
        final var translation = TRANSLATION.clone();
        final var rotation = ROTATION.clone();
        final var scale = NON_UNIFORM_SCALE.clone();
        final var matrix = new double[LENGTH];
        NodeTransform.IDENTITY.getMatrix(matrix, 0);
        final var one = new float[LENGTH];
        final var globals = new float[NODE_COUNT * LENGTH];
        final var normals = new float[NODE_COUNT * NORMAL_LENGTH];
        final var threadId = Thread.currentThread().threadId();
        evaluateRepeatedly(pose, WARM_UP, translation, rotation, scale, matrix, one, globals, normals);

        final var before = threads.getThreadAllocatedBytes(threadId);
        evaluateRepeatedly(pose, ITERATIONS, translation, rotation, scale, matrix, one, globals, normals);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * A factor of 0 gives exactly the matrices of the first pose and a factor of 1 those of the second one.
     */
    @Test
    void blend_whenFactorIsZeroOrOne_returnsExactlyThatPose() {
        final var scene = sampleScene();
        final var first = changedPose(scene);
        final var second = new ScenePose(scene);
        second.setLocalMatrix(HAND, shearMatrix(), 0);
        final var pose = new ScenePose(scene);

        pose.blend(first, second, 0.0);
        final var zero = allGlobals(pose);
        pose.blend(first, second, 1.0);
        final var one = allGlobals(pose);

        assertAll(
                () -> assertArrayEquals(allGlobals(first), zero),
                () -> assertArrayEquals(allGlobals(second), one));
    }

    /**
     * Halfway, translation and scale are the middle ones and the rotation is half of the shortest arc, whatever the
     * sign of the quaternion.
     *
     * @param sign sign of the quaternion of the second pose.
     */
    @ParameterizedTest
    @ValueSource(doubles = {1.0, -1.0})
    void blend_whenFactorIsHalf_returnsMiddleTransform(final double sign) {
        final var scene = sampleScene();
        final var first = new ScenePose(scene);
        first.setLocalTransform(ROOT, NodeTransform.ofTranslationRotationScale(
                new double[]{2.0, 4.0, 6.0}, null, new double[]{1.0, 2.0, 3.0}));
        final var second = new ScenePose(scene);
        second.setLocalTransform(ROOT, new double[]{4.0, 8.0, 10.0}, 0, rotationZ(ANGLE, sign), 0,
                new double[]{3.0, 4.0, 7.0}, 0);
        final var pose = new ScenePose(scene);

        pose.blend(first, second, HALF);

        final var expected = NodeTransform.ofTranslationRotationScale(new double[]{3.0, 6.0, 8.0},
                rotationZ(HALF * ANGLE, 1.0), new double[]{2.0, 3.0, 5.0});
        assertArrayEquals(floatsOf(expected), local(pose, ROOT), TOLERANCE);
    }

    /**
     * The result can be stored in any of the two blended poses.
     */
    @Test
    void blend_whenResultIsOneOfThePoses_returnsSameAsInAnotherPose() {
        final var scene = sampleScene();
        final var expected = new ScenePose(scene);
        expected.blend(changedPose(scene), new ScenePose(scene), HALF);
        final var first = changedPose(scene);
        final var second = new ScenePose(scene);

        first.blend(first, new ScenePose(scene), HALF);
        second.blend(changedPose(scene), second, HALF);

        assertAll(
                () -> assertArrayEquals(allGlobals(expected), allGlobals(first)),
                () -> assertArrayEquals(allGlobals(expected), allGlobals(second)));
    }

    /**
     * Blending changes neither of the two poses, also when a node has to be decomposed.
     */
    @Test
    void blend_whenResultIsAnotherPose_doesNotChangeBlendedPoses() {
        final var scene = sampleScene();
        final var first = changedPose(scene);
        first.setLocalMatrix(HAND, shearMatrix(), 0);
        final var second = new ScenePose(scene);
        second.setLocalMatrix(ARM, matrixValues(NodeTransform.IDENTITY), 0);
        final var firstBefore = allGlobals(first);
        final var secondBefore = allGlobals(second);

        new ScenePose(scene).blend(first, second, HALF);

        assertAll(
                () -> assertArrayEquals(firstBefore, allGlobals(first)),
                () -> assertArrayEquals(secondBefore, allGlobals(second)));
    }

    /**
     * A node set with a matrix, or whose rest transform is a matrix, is decomposed and blended as its components.
     */
    @Test
    void blend_whenNodeWasSetWithAMatrix_blendsItsComponents() {
        final var transform = NodeTransform.ofTranslationRotationScale(
                TRANSLATION, rotationZ(ANGLE, 1.0), NON_UNIFORM_SCALE);
        final var builder = new Scene.Builder();
        builder.addNode("matrix", Scene.NO_PARENT, NodeTransform.ofMatrix(matrixValues(transform)));
        builder.addNode("set", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();
        final var first = new ScenePose(scene);
        first.setLocalMatrix(1, matrixValues(transform), 0);
        final var second = new ScenePose(scene);
        second.setLocalTransform(0, NodeTransform.IDENTITY);
        final var pose = new ScenePose(scene);

        pose.blend(first, second, HALF);

        final var expected = NodeTransform.ofTranslationRotationScale(
                new double[]{2.5, -1.0, 0.75}, rotationZ(HALF * ANGLE, 1.0), new double[]{1.5, 2.0, 0.75});
        assertAll(
                () -> assertArrayEquals(floatsOf(expected), local(pose, 0), TOLERANCE),
                () -> assertArrayEquals(floatsOf(expected), local(pose, 1), TOLERANCE));
    }

    /**
     * A node that cannot be decomposed, because of shear or a zero scale, has its matrices blended value by value,
     * and this also applies when the result is blended again.
     */
    @Test
    void blend_whenNodeCannotBeDecomposed_interpolatesItsMatrices() {
        final var scene = sampleScene();
        final var first = new ScenePose(scene);
        first.setLocalMatrix(ARM, shearMatrix(), 0);
        first.setLocalTransform(HAND,
                NodeTransform.ofTranslationRotationScale(null, null, new double[]{0.0, 1.0, 1.0}));
        first.setLocalMatrix(SIBLING, matrixValues(NodeTransform.ofTranslationRotationScale(
                null, null, new double[]{1.0, 0.0, 1.0})), 0);
        final var second = new ScenePose(scene);
        second.setLocalMatrix(HAND, shearMatrix(), 0);
        final var pose = new ScenePose(scene);

        pose.blend(first, second, HALF);
        final var arm = local(pose, ARM);
        final var hand = local(pose, HAND);
        final var sibling = local(pose, SIBLING);
        pose.blend(pose, second, HALF);

        assertAll(
                () -> assertArrayEquals(average(local(first, ARM), local(second, ARM)), arm, TOLERANCE),
                () -> assertArrayEquals(average(local(first, HAND), local(second, HAND)), hand, TOLERANCE),
                () -> assertArrayEquals(average(local(first, SIBLING), local(second, SIBLING)), sibling,
                        TOLERANCE),
                () -> assertArrayEquals(average(arm, local(second, ARM)), local(pose, ARM), TOLERANCE));
    }

    /**
     * Global matrices of the descendants of a blended node follow it, also if they had been read before.
     *
     * @throws AlgebraException never.
     */
    @Test
    void blend_whenNodeMoves_updatesItsDescendants() throws AlgebraException {
        final var scene = sampleScene();
        final var first = new ScenePose(scene);
        first.setLocalTransform(ROOT, NodeTransform.IDENTITY);
        final var second = new ScenePose(scene);
        second.setLocalTransform(ROOT, NodeTransform.ofTranslationRotationScale(TRANSLATION, null, null));
        final var pose = new ScenePose(scene);
        allGlobals(pose);

        pose.blend(first, second, HALF);

        final var root = matrixOf(NodeTransform.ofTranslationRotationScale(
                new double[]{2.5, -1.0, 0.75}, null, null));
        final var arm = root.multiplyAndReturnNew(restMatrix(scene.getNode(ARM)));
        assertAll(
                () -> assertArrayEquals(toFloats(root), global(pose, ROOT), TOLERANCE),
                () -> assertArrayEquals(toFloats(arm), global(pose, ARM), TOLERANCE));
    }

    /**
     * Invalid arguments are rejected without changing the pose.
     */
    @Test
    void blend_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var scene = sampleScene();
        final var pose = new ScenePose(scene);
        final var rest = allGlobals(pose);
        final var changed = changedPose(scene);
        final var foreign = new ScenePose(sampleScene());

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> pose.blend(null, changed, HALF)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.blend(changed, null, HALF)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.blend(foreign, changed, HALF)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.blend(changed, foreign, 0.0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.blend(changed, changed, Double.NaN)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.blend(changed, changed, Math.nextDown(0.0))),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.blend(changed, changed, Math.nextUp(1.0))),
                () -> assertArrayEquals(rest, allGlobals(pose)));
    }

    /**
     * Blending poses repeatedly, with nodes that are decomposed and nodes that cannot be, allocates no memory.
     */
    @Test
    void blend_whenPosesAreBlendedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = sampleScene();
        final var first = changedPose(scene);
        first.setLocalMatrix(HAND, matrixValues(NodeTransform.ofTranslationRotationScale(
                TRANSLATION, ROTATION, NON_UNIFORM_SCALE)), 0);
        first.setLocalMatrix(SIBLING, shearMatrix(), 0);
        final var second = new ScenePose(scene);
        final var pose = new ScenePose(scene);
        final var globals = new float[NODE_COUNT * LENGTH];
        final var threadId = Thread.currentThread().threadId();
        blendRepeatedly(pose, WARM_UP, first, second, globals);

        final var before = threads.getThreadAllocatedBytes(threadId);
        blendRepeatedly(pose, ITERATIONS, first, second, globals);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Blends two poses with factors that include both ends and reads the global matrices.
     *
     * @param pose       pose where the result is stored.
     * @param iterations number of times.
     * @param first      first pose.
     * @param second     second pose.
     * @param globals    result of all the global matrices.
     */
    private static void blendRepeatedly(
            final ScenePose pose, final int iterations, final ScenePose first, final ScenePose second,
            final float[] globals) {
        for (var i = 0; i < iterations; i++) {
            pose.blend(first, second, HALF * (i % BLEND_FACTORS));
            pose.getGlobalMatrices(globals, 0);
        }
    }

    /**
     * Creates a pose where the arm has another translation, rotation and scale.
     *
     * @param scene scene of the pose.
     * @return the pose.
     */
    private static ScenePose changedPose(final Scene scene) {
        final var pose = new ScenePose(scene);
        pose.setLocalTransform(ARM, TRANSLATION, 0, ROTATION, 0, NON_UNIFORM_SCALE, 0);
        return pose;
    }

    /**
     * Creates the quaternion (a, b, c, d) of a rotation around the Z axis.
     *
     * @param angle angle in radians.
     * @param sign  1 or -1, which give the same rotation.
     * @return the quaternion.
     */
    private static double[] rotationZ(final double angle, final double sign) {
        return new double[]{sign * Math.cos(HALF * angle), 0.0, 0.0, sign * Math.sin(HALF * angle)};
    }

    /**
     * Gets the matrix of a transform.
     *
     * @param transform the transform.
     * @return the 16 values in column-major order.
     */
    private static double[] matrixValues(final NodeTransform transform) {
        final var result = new double[LENGTH];
        transform.getMatrix(result, 0);
        return result;
    }

    /**
     * Gets the matrix of a transform, rounded to {@code float}.
     *
     * @param transform the transform.
     * @return the 16 values in column-major order.
     */
    private static float[] floatsOf(final NodeTransform transform) {
        return toFloats(matrixValues(transform));
    }

    /**
     * Creates a matrix with shear, which cannot be decomposed.
     *
     * @return the 16 values in column-major order.
     */
    private static double[] shearMatrix() {
        final var result = matrixValues(NodeTransform.IDENTITY);
        result[SIZE] = SHEAR;
        return result;
    }

    /**
     * Computes the mean of two matrices, value by value.
     *
     * @param first  first matrix.
     * @param second second matrix.
     * @return the mean.
     */
    private static float[] average(final float[] first, final float[] second) {
        final var result = new float[first.length];
        for (var i = 0; i < first.length; i++) {
            result[i] = 0.5f * (first[i] + second[i]);
        }
        return result;
    }

    /**
     * Changes a pose with every setter that takes arrays and reads all its matrices.
     *
     * @param pose        pose to evaluate.
     * @param iterations  number of times.
     * @param translation translation that is changed in every iteration.
     * @param rotation    quaternion.
     * @param scale       scale.
     * @param matrix      local matrix.
     * @param one         result of the methods of a single node.
     * @param globals     result of all the global matrices.
     * @param normals     result of all the normal matrices.
     */
    private static void evaluateRepeatedly(
            final ScenePose pose, final int iterations, final double[] translation, final double[] rotation,
            final double[] scale, final double[] matrix, final float[] one, final float[] globals,
            final float[] normals) {
        for (var i = 0; i < iterations; i++) {
            translation[0] = i;
            pose.setLocalTransform(ARM, translation, 0, rotation, 0, scale, 0);
            pose.setLocalMatrix(HAND, matrix, 0);
            pose.resetLocalTransform(SIBLING);
            pose.getGlobalMatrices(globals, 0);
            pose.getNormalMatrices(normals, 0);
            pose.getLocalMatrix(ARM, one, 0);
            pose.getGlobalMatrix(FINGER, one, 0);
            pose.getNormalMatrix(FINGER, one, 0);
        }
    }

    /**
     * Creates a scene with a chain of four nodes, a sibling of the second one and a second root.
     *
     * @return the scene.
     */
    private static Scene sampleScene() {
        final var builder = new Scene.Builder();
        builder.addNode("root", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 2.0, 3.0}, new double[]{1.0, 0.0, 0.0, 1.0}, null));
        builder.addNode("arm", ROOT, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 1.0, 0.0}, new double[]{1.0, 1.0, 0.0, 0.0}, new double[]{2.0, 2.0, 2.0}));
        builder.addNode("hand", ARM, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 0.0, 1.0}, null, NON_UNIFORM_SCALE));
        builder.addNode("finger", HAND, NodeTransform.ofTranslationRotationScale(
                new double[]{0.5, 0.0, 0.0}, ROTATION, null));
        builder.addNode("sibling", ROOT, NodeTransform.ofTranslationRotationScale(TRANSLATION, null, null));
        builder.addNode("other", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(null, ROTATION, null));
        return builder.build();
    }

    /**
     * Gets the matrix of the local transform that a node has in its scene.
     *
     * @param node the node.
     * @return the matrix.
     * @throws AlgebraException never.
     */
    private static Matrix restMatrix(final SceneNode node) throws AlgebraException {
        return matrixOf(node.getLocalTransform());
    }

    /**
     * Converts a transform into a matrix.
     *
     * @param transform the transform.
     * @return the matrix.
     * @throws AlgebraException never.
     */
    private static Matrix matrixOf(final NodeTransform transform) throws AlgebraException {
        final var values = new double[LENGTH];
        transform.getMatrix(values, 0);
        final var matrix = new Matrix(SIZE, SIZE);
        for (var column = 0; column < SIZE; column++) {
            for (var row = 0; row < SIZE; row++) {
                matrix.setElementAt(row, column, values[column * SIZE + row]);
            }
        }
        return matrix;
    }

    /**
     * Converts a matrix into values in column-major order.
     *
     * @param matrix the matrix.
     * @return the values.
     */
    private static float[] toFloats(final Matrix matrix) {
        final var result = new float[LENGTH];
        for (var column = 0; column < SIZE; column++) {
            for (var row = 0; row < SIZE; row++) {
                result[column * SIZE + row] = (float) matrix.getElementAt(row, column);
            }
        }
        return result;
    }

    /**
     * Rounds values to {@code float}.
     *
     * @param values values to round.
     * @return the rounded values.
     */
    private static float[] toFloats(final double[] values) {
        final var result = new float[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = (float) values[i];
        }
        return result;
    }

    /**
     * Gets the global matrix of a node.
     *
     * @param pose the pose.
     * @param node index of the node.
     * @return the matrix.
     */
    private static float[] global(final ScenePose pose, final int node) {
        final var result = new float[LENGTH];
        pose.getGlobalMatrix(node, result, 0);
        return result;
    }

    /**
     * Gets the local matrix of a node.
     *
     * @param pose the pose.
     * @param node index of the node.
     * @return the matrix.
     */
    private static float[] local(final ScenePose pose, final int node) {
        final var result = new float[LENGTH];
        pose.getLocalMatrix(node, result, 0);
        return result;
    }

    /**
     * Gets the global matrices of all the nodes.
     *
     * @param pose the pose.
     * @return the matrices.
     */
    private static float[] allGlobals(final ScenePose pose) {
        final var result = new float[pose.getScene().getNodeCount() * LENGTH];
        pose.getGlobalMatrices(result, 0);
        return result;
    }

    /**
     * Extracts the matrix of a node from the matrices of all the nodes.
     *
     * @param matrices matrices of all the nodes.
     * @param node     index of the node.
     * @return the matrix.
     */
    private static float[] nodeMatrix(final float[] matrices, final int node) {
        return Arrays.copyOfRange(matrices, node * LENGTH, (node + 1) * LENGTH);
    }

    /**
     * Copies values into a longer array, after {@link #OFFSET} values.
     *
     * @param values values to copy.
     * @return the new array.
     */
    private static double[] shifted(final double[] values) {
        final var result = new double[values.length + OFFSET];
        System.arraycopy(values, 0, result, OFFSET, values.length);
        return result;
    }

    /**
     * Creates an array filled with {@link #UNTOUCHED}.
     *
     * @param length length of the array.
     * @return the array.
     */
    private static float[] untouched(final int length) {
        final var result = new float[length];
        Arrays.fill(result, UNTOUCHED);
        return result;
    }

    /**
     * Checks that only the range that starts at {@link #OFFSET} has been written.
     *
     * @param result array that was filled with {@link #UNTOUCHED}.
     * @param length number of values of the range.
     */
    private static void assertUntouchedOutside(final float[] result, final int length) {
        assertArrayEquals(untouched(OFFSET), Arrays.copyOfRange(result, 0, OFFSET));
        assertArrayEquals(untouched(OFFSET), Arrays.copyOfRange(result, OFFSET + length, result.length));
    }

    /**
     * Multiplies the upper 3x3 part of a matrix in column-major order by a vector.
     *
     * @param matrix values of the matrix.
     * @param rows   number of rows of the matrix.
     * @param vector vector of 3 values.
     * @return the product.
     */
    private static float[] multiply(final float[] matrix, final int rows, final float[] vector) {
        final var result = new float[vector.length];
        for (var row = 0; row < vector.length; row++) {
            for (var column = 0; column < vector.length; column++) {
                result[row] += matrix[column * rows + row] * vector[column];
            }
        }
        return result;
    }

    /**
     * Computes the dot product of two vectors.
     *
     * @param first  first vector.
     * @param second second vector.
     * @return the dot product.
     */
    private static float dot(final float[] first, final float[] second) {
        var result = 0.0f;
        for (var i = 0; i < first.length; i++) {
            result += first[i] * second[i];
        }
        return result;
    }
}
