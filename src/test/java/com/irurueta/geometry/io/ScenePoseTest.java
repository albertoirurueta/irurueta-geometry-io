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
import org.junit.jupiter.params.provider.CsvSource;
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
     * Index of the node that moves the camera, a root of the camera scene.
     */
    private static final int RIG = 0;

    /**
     * Index of the node of the camera scene that has the perspective camera, a child of {@link #RIG}.
     */
    private static final int EYE = 1;

    /**
     * Index of the child of {@link #EYE}.
     */
    private static final int LEAF = 2;

    /**
     * Index of the perspective camera with a finite far plane and an aspect ratio.
     */
    private static final int FINITE = 0;

    /**
     * Index of the perspective camera with an infinite far plane and without aspect ratio.
     */
    private static final int INFINITE = 1;

    /**
     * Index of the orthographic camera.
     */
    private static final int ORTHO = 2;

    /**
     * Index of the material that has all the colours.
     */
    private static final int COLORED = 0;

    /**
     * Index of the material that has no colours.
     */
    private static final int PLAIN = 1;

    /**
     * Index of the node with two morph targets of the morph scene.
     */
    private static final int TWO_TARGETS = 0;

    /**
     * Index of the node without morph targets of the morph scene.
     */
    private static final int NO_TARGETS = 1;

    /**
     * Index of the node with three morph targets of the morph scene.
     */
    private static final int THREE_TARGETS = 2;

    /**
     * Number of morph targets of the node that has three of them.
     */
    private static final int THREE_WEIGHTS = 3;

    /**
     * Vertical field of view whose half has a tangent of 0.5.
     */
    private static final double FIELD_OF_VIEW = 2.0 * Math.atan(0.5);

    /**
     * Aspect ratio of the camera {@link #FINITE}.
     */
    private static final double ASPECT_RATIO = 2.0;

    /**
     * Aspect ratio of a viewport.
     */
    private static final double VIEWPORT_ASPECT_RATIO = 4.0;

    /**
     * Distance to the near plane of the cameras.
     */
    private static final double NEAR_PLANE = 1.0;

    /**
     * Distance to the far plane of the camera {@link #FINITE}.
     */
    private static final double FINITE_FAR_PLANE = 3.0;

    /**
     * Distance to the far plane of the camera {@link #ORTHO}.
     */
    private static final double ORTHO_FAR_PLANE = 5.0;

    /**
     * Half width of the camera {@link #ORTHO}.
     */
    private static final double HALF_WIDTH = 4.0;

    /**
     * Half height of the camera {@link #ORTHO}.
     */
    private static final double HALF_HEIGHT = 2.0;

    /**
     * Number of values of a base colour.
     */
    private static final int RGBA = 4;

    /**
     * Number of values of the other colours.
     */
    private static final int RGB = 3;

    /**
     * Depth of the scene origin seen by the eye when the rig is not transformed.
     */
    private static final float EYE_DEPTH = -5.0f;

    /**
     * Horizontal scale of the projection of {@link #FINITE} with its aspect ratio.
     */
    private static final float OWN_X = 1.0f;

    /**
     * Horizontal scale of a perspective projection for the viewport.
     */
    private static final float VIEWPORT_X = 0.5f;

    /**
     * Depth scale of the projection with near 1 and far 3.
     */
    private static final float FINITE_DEPTH_SCALE = -2.0f;

    /**
     * Depth offset of the projection with near 1 and far 3.
     */
    private static final float FINITE_DEPTH_OFFSET = -3.0f;

    /**
     * Depth scale of the infinite projection.
     */
    private static final float INFINITE_DEPTH_SCALE = -1.0f;

    /**
     * Depth offset of the infinite projection with near 1.
     */
    private static final float INFINITE_DEPTH_OFFSET = -2.0f;

    /**
     * Horizontal scale of the orthographic projection with its half width.
     */
    private static final float ORTHO_X = 0.25f;

    /**
     * Horizontal scale of the orthographic projection for the viewport.
     */
    private static final float ORTHO_VIEWPORT_X = 0.125f;

    /**
     * Red component of the base colour of {@link #COLORED}.
     */
    private static final float BASE_RED = 0.25f;

    /**
     * Green component of the base colour of {@link #COLORED}.
     */
    private static final float BASE_GREEN = 0.5f;

    /**
     * Blue component of the base colour of {@link #COLORED}.
     */
    private static final float BASE_BLUE = 0.75f;

    /**
     * Opacity of the base colour of {@link #COLORED}.
     */
    private static final float BASE_ALPHA = 0.5f;

    /**
     * Blue component of the emissive colour of {@link #COLORED}.
     */
    private static final float EMISSIVE_BLUE = 3.0f;

    /**
     * Blending factor near the first pose.
     */
    private static final double QUARTER = 0.25;

    /**
     * Blending factor near the second pose.
     */
    private static final double THREE_QUARTERS = 0.75;

    /**
     * Red component of {@link #PLAIN} three quarters towards the changed pose.
     */
    private static final float BLENDED_RED = 0.25f;

    /**
     * Maximum value of a component of the ambient, diffuse and specular colours.
     */
    private static final short FULL = 255;

    /**
     * Index of the root of the skinned scene.
     */
    private static final int BASE = 0;

    /**
     * Index of the node of the skinned scene that is rotated, a child of {@link #BASE}.
     */
    private static final int TURN = 1;

    /**
     * Index of the node of the skinned scene that is scaled, a child of {@link #TURN}.
     */
    private static final int TIP = 2;

    /**
     * Index of the skin whose joints are {@link #TIP} and {@link #BASE}, in that order.
     */
    private static final int UNORDERED_SKIN = 0;

    /**
     * Index of the skin whose only joint is {@link #TIP}, with an identity inverse bind matrix.
     */
    private static final int SHARED_SKIN = 1;

    /**
     * Index of the skin whose inverse bind matrices are those of the rest pose.
     */
    private static final int BIND_SKIN = 2;

    /**
     * Number of joints of the skins with two joints.
     */
    private static final int TWO_JOINTS = 2;

    /**
     * Translation along x of the joint matrix of {@link #TIP} at rest.
     */
    private static final float REST_TIP_X = 3.0f;

    /**
     * Translation along x of the joint matrix of {@link #TIP} in the blended pose.
     */
    private static final float BLENDED_TIP_X = 4.0f;

    /**
     * Value of a palette that is not the position of a joint of a skin with two joints.
     */
    private static final int MISSING_JOINT = 2;

    /**
     * Index of the horizontal camera that has an aspect ratio.
     */
    private static final int OWN = 0;

    /**
     * Index of the horizontal camera without aspect ratio.
     */
    private static final int VIEWPORT = 1;

    /**
     * Horizontal field of view in radians whose half tangent is 1.
     */
    private static final double HORIZONTAL_FIELD_OF_VIEW = Math.PI / 2.0;

    /**
     * Transparency of a material.
     */
    private static final short TRANSPARENCY = 25;

    /**
     * Opacity of a material with {@link #TRANSPARENCY}.
     */
    private static final float OPACITY = 0.75f;

    /**
     * Position of the alpha component in the base colour.
     */
    private static final int ALPHA_COMPONENT = 3;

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
     * The view matrix is the inverse of the translation and rotation of the node, without the scale of its parent.
     */
    @Test
    void getViewMatrix_whenParentIsMovedRotatedAndScaled_returnsInverseOfRigidPart() {
        final var pose = new ScenePose(cameraScene());
        final var result = untouched(OFFSET + LENGTH + OFFSET);

        assertTrue(pose.getViewMatrix(EYE, result, OFFSET));

        // the rig turns 90 degrees around Z at (1, 2, 3) and scales by (2, 3, 4): the eye is at (1, 2, 23)
        final var expected = new float[]{
            0.0f, -1.0f, 0.0f, 0.0f,
            1.0f, 0.0f, 0.0f, 0.0f,
            0.0f, 0.0f, 1.0f, 0.0f,
            -2.0f, 1.0f, -23.0f, 1.0f};
        assertAll(
                () -> assertArrayEquals(expected, Arrays.copyOfRange(result, OFFSET, OFFSET + LENGTH), TOLERANCE),
                () -> assertUntouchedOutside(result, LENGTH));
    }

    /**
     * A node defined with a matrix of {@code float} values has a view matrix.
     */
    @Test
    void getViewMatrix_whenMatrixHasFloatPrecision_returnsInverse() {
        final var values = floatsOf(NodeTransform.ofTranslationRotationScale(TRANSLATION, ROTATION, null));
        final var matrix = new double[LENGTH];
        for (var i = 0; i < LENGTH; i++) {
            matrix[i] = values[i];
        }
        final var pose = new ScenePose(cameraScene());
        pose.setLocalMatrix(RIG, matrix, 0);
        pose.setLocalTransform(EYE, NodeTransform.IDENTITY);
        final var result = new float[LENGTH];

        assertTrue(pose.getViewMatrix(EYE, result, 0));

        final var expected = new float[LENGTH];
        for (var column = 0; column < SIZE - 1; column++) {
            for (var row = 0; row < SIZE - 1; row++) {
                expected[column * SIZE + row] = values[row * SIZE + column];
                expected[LENGTH - SIZE + row] -= values[row * SIZE + column] * values[LENGTH - SIZE + column];
            }
        }
        expected[LENGTH - 1] = 1.0f;
        assertArrayEquals(expected, result, TOLERANCE);
    }

    /**
     * A global matrix with shear, a scale of 0 or a reflection has no view matrix.
     */
    @Test
    void getViewMatrix_whenNodeHasNoRigidPart_writesZerosAndReturnsFalse() {
        final var sheared = new ScenePose(cameraScene());
        sheared.setLocalMatrix(RIG, shearMatrix(), 0);
        final var flat = new ScenePose(cameraScene());
        flat.setLocalTransform(RIG, NodeTransform.ofTranslationRotationScale(null, null, new double[]{1.0, 0.0, 1.0}));
        final var mirrored = new ScenePose(cameraScene());
        mirrored.setLocalTransform(RIG,
                NodeTransform.ofTranslationRotationScale(null, null, new double[]{1.0, -1.0, 1.0}));

        assertAll(
                () -> assertNoView(sheared),
                () -> assertNoView(flat),
                () -> assertNoView(mirrored));
    }

    /**
     * Hiding a node does not affect its view matrix, and moving its parent changes it.
     */
    @Test
    void getViewMatrix_whenNodeIsHiddenAndParentMoves_returnsNewMatrix() {
        final var pose = new ScenePose(cameraScene());
        final var result = new float[LENGTH];
        pose.getViewMatrix(EYE, result, 0);
        pose.setLocalVisible(EYE, false);
        pose.setLocalTransform(RIG, NodeTransform.IDENTITY);

        assertTrue(pose.getViewMatrix(EYE, result, 0));

        assertEquals(EYE_DEPTH, result[LENGTH - 2], TOLERANCE);
    }

    /**
     * A perspective camera with a finite far plane has the projection of OpenGL,
                        with its aspect ratio or that of the viewport.
     */
    @Test
    void getProjectionMatrix_whenPerspectiveHasFiniteFar_returnsHandComputedMatrix() {
        final var pose = new ScenePose(cameraScene());
        final var own = new float[LENGTH];
        final var viewport = new float[LENGTH];

        assertTrue(pose.getProjectionMatrix(FINITE, own, 0));
        assertTrue(pose.getProjectionMatrix(FINITE, VIEWPORT_ASPECT_RATIO, viewport, 0));

        assertAll(
                () -> assertArrayEquals(perspective(OWN_X, FINITE_DEPTH_SCALE, FINITE_DEPTH_OFFSET), own, TOLERANCE),
                () -> assertArrayEquals(perspective(VIEWPORT_X, FINITE_DEPTH_SCALE, FINITE_DEPTH_OFFSET),
                        viewport, TOLERANCE));
    }

    /**
     * A perspective camera with an infinite far plane and no aspect ratio only has a projection for a viewport.
     */
    @Test
    void getProjectionMatrix_whenFarIsInfiniteAndNoAspectRatio_needsViewport() {
        final var pose = new ScenePose(cameraScene());
        final var own = untouched(LENGTH);
        final var viewport = new float[LENGTH];

        assertFalse(pose.getProjectionMatrix(INFINITE, own, 0));
        assertTrue(pose.getProjectionMatrix(INFINITE, VIEWPORT_ASPECT_RATIO, viewport, 0));

        assertAll(
                () -> assertArrayEquals(new float[LENGTH], own),
                () -> assertArrayEquals(perspective(VIEWPORT_X, INFINITE_DEPTH_SCALE, INFINITE_DEPTH_OFFSET),
                        viewport, TOLERANCE),
                () -> assertTrue(Double.isNaN(pose.getCameraParameter(INFINITE,
                        AnimationChannel.Property.ASPECT_RATIO))),
                () -> assertEquals(Double.POSITIVE_INFINITY,
                        pose.getCameraParameter(INFINITE, AnimationChannel.Property.FAR)));
    }

    /**
     * An orthographic camera keeps its half height for the aspect ratio of a viewport.
     */
    @Test
    void getProjectionMatrix_whenOrthographic_returnsHandComputedMatrix() {
        final var pose = new ScenePose(cameraScene());
        final var own = untouched(OFFSET + LENGTH + OFFSET);
        final var viewport = new float[LENGTH];

        assertTrue(pose.getProjectionMatrix(ORTHO, own, OFFSET));
        assertTrue(pose.getProjectionMatrix(ORTHO, VIEWPORT_ASPECT_RATIO, viewport, 0));

        assertAll(
                () -> assertArrayEquals(orthographic(ORTHO_X),
                        Arrays.copyOfRange(own, OFFSET, OFFSET + LENGTH), TOLERANCE),
                () -> assertUntouchedOutside(own, LENGTH),
                () -> assertArrayEquals(orthographic(ORTHO_VIEWPORT_X), viewport, TOLERANCE));
    }

    /**
     * A changed parameter changes the projection, and the camera of the scene stays the same.
     */
    @Test
    void setCameraParameter_whenValueChanges_changesProjectionOnly() {
        final var scene = cameraScene();
        final var pose = new ScenePose(scene);
        final var result = new float[LENGTH];

        pose.setCameraParameter(FINITE, AnimationChannel.Property.ASPECT_RATIO, VIEWPORT_ASPECT_RATIO);
        assertTrue(pose.getProjectionMatrix(FINITE, result, 0));

        assertAll(
                () -> assertArrayEquals(perspective(VIEWPORT_X, FINITE_DEPTH_SCALE, FINITE_DEPTH_OFFSET),
                        result, TOLERANCE),
                () -> assertEquals(VIEWPORT_ASPECT_RATIO,
                        pose.getCameraParameter(FINITE, AnimationChannel.Property.ASPECT_RATIO)),
                () -> assertEquals(ASPECT_RATIO, scene.getCameras().get(FINITE).getAspectRatio()));
    }

    /**
     * Values that do not define a projection give zeros without an exception.
     *
     * @param camera index of the camera.
     * @param property parameter that is changed.
     * @param value value that is not valid.
     */
    @ParameterizedTest
    @CsvSource({
        "0, VERTICAL_FIELD_OF_VIEW, 0.0",
        "0, VERTICAL_FIELD_OF_VIEW, 3.5",
        "0, ASPECT_RATIO, 0.0",
        "0, ASPECT_RATIO, Infinity",
        "0, NEAR, 0.0",
        "0, NEAR, 3.0",
        "0, FAR, 1.0",
        "0, FAR, -Infinity",
        "2, HALF_WIDTH, 0.0",
        "2, HALF_WIDTH, Infinity",
        "2, HALF_HEIGHT, -1.0",
        "2, HALF_HEIGHT, Infinity",
        "2, NEAR, -Infinity",
        "2, FAR, Infinity",
        "2, FAR, 1.0"})
    void getProjectionMatrix_whenParameterIsNotValid_writesZerosAndReturnsFalse(final int camera,
            final AnimationChannel.Property property, final double value) {
        final var pose = new ScenePose(cameraScene());
        pose.setCameraParameter(camera, property, value);
        final var own = untouched(LENGTH);
        final var viewport = untouched(LENGTH);

        final var ownExists = pose.getProjectionMatrix(camera, own, 0);
        final var viewportExists = pose.getProjectionMatrix(camera, VIEWPORT_ASPECT_RATIO, viewport, 0);

        // the aspect ratio and the half width are not used with a viewport
        final var replaced = property == AnimationChannel.Property.ASPECT_RATIO
                || property == AnimationChannel.Property.HALF_WIDTH;
        assertAll(
                () -> assertFalse(ownExists),
                () -> assertArrayEquals(new float[LENGTH], own),
                () -> assertEquals(replaced, viewportExists));
    }

    /**
     * A viewport so wide that the horizontal extent overflows gives no projection.
     */
    @Test
    void getProjectionMatrix_whenHalfWidthOfViewportOverflows_returnsFalse() {
        final var pose = new ScenePose(cameraScene());

        assertFalse(pose.getProjectionMatrix(ORTHO, Double.MAX_VALUE, new float[LENGTH], 0));
    }

    /**
     * Invalid arguments of the camera methods are rejected without changing the pose.
     */
    @Test
    void setCameraParameter_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var pose = new ScenePose(cameraScene());
        final var result = untouched(LENGTH);
        final var fieldOfView = AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW;

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setCameraParameter(-1, fieldOfView, 1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setCameraParameter(ORTHO + 1, fieldOfView, 1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setCameraParameter(FINITE, null, 1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setCameraParameter(FINITE, fieldOfView, Double.NaN)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setCameraParameter(ORTHO, fieldOfView, 1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setCameraParameter(FINITE, AnimationChannel.Property.HALF_HEIGHT, 1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getCameraParameter(FINITE, AnimationChannel.Property.SCALE)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getProjectionMatrix(-1, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getProjectionMatrix(FINITE, result, 1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getProjectionMatrix(FINITE, 0.0, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getProjectionMatrix(FINITE, Double.NaN, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getProjectionMatrix(FINITE, Double.POSITIVE_INFINITY, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getProjectionMatrix(FINITE, ASPECT_RATIO, null, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getViewMatrix(-1, result, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getViewMatrix(EYE, result, 1)),
                () -> assertArrayEquals(untouched(LENGTH), result),
                () -> assertEquals(FIELD_OF_VIEW, pose.getCameraParameter(FINITE, fieldOfView)));
    }

    /**
     * A new pose has the rest colours, and the defaults for those that a material does not have.
     */
    @Test
    void getMaterialColor_whenPoseIsNew_returnsRestColoursOrDefaults() {
        final var pose = new ScenePose(cameraScene());

        assertAll(
                () -> assertColor(pose, COLORED, AnimationChannel.Property.BASE_COLOR, true, BASE_RED,
                        BASE_GREEN, BASE_BLUE,
                        BASE_ALPHA),
                () -> assertColor(pose, COLORED, AnimationChannel.Property.EMISSIVE_COLOR, true, 1.0f, 2.0f,
                        EMISSIVE_BLUE),
                () -> assertColor(pose, COLORED, AnimationChannel.Property.AMBIENT_COLOR, true, 1.0f, 0.0f, 0.0f),
                () -> assertColor(pose, COLORED, AnimationChannel.Property.DIFFUSE_COLOR, true, 0.0f, 1.0f, 0.0f),
                () -> assertColor(pose, COLORED, AnimationChannel.Property.SPECULAR_COLOR, true, 0.0f, 0.0f, 1.0f),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.BASE_COLOR, false, 1.0f, 1.0f, 1.0f, 1.0f),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.DIFFUSE_COLOR, false, 0.0f, 0.0f, 0.0f));
    }

    /**
     * A colour that is set is available in the pose only, and the material does not change.
     */
    @Test
    void setMaterialColor_whenColourIsSet_changesPoseButNotMaterial() {
        final var scene = cameraScene();
        final var pose = new ScenePose(scene);
        final var values = shifted(new double[]{2.0, 3.0, 4.0});

        pose.setMaterialColor(PLAIN, AnimationChannel.Property.DIFFUSE_COLOR, values, OFFSET);
        final var result = untouched(OFFSET + RGB + OFFSET);
        assertTrue(pose.getMaterialColor(PLAIN, AnimationChannel.Property.DIFFUSE_COLOR, result, OFFSET));

        assertAll(
                () -> assertArrayEquals(new float[]{2.0f, 3.0f, 4.0f},
                        Arrays.copyOfRange(result, OFFSET, OFFSET + RGB)),
                () -> assertUntouchedOutside(result, RGB),
                () -> assertFalse(scene.getMaterials().get(PLAIN).isDiffuseColorAvailable()),
                () -> assertColor(new ScenePose(scene), PLAIN, AnimationChannel.Property.DIFFUSE_COLOR, false, 0.0f,
                        0.0f, 0.0f));
    }

    /**
     * The opacity of a new pose is the one of the transparency of the material, and 1 and not available without it.
     */
    @Test
    void getMaterialColor_whenPoseIsNew_returnsRestOpacity() {
        final var pose = new ScenePose(horizontalScene());

        assertAll(
                () -> assertColor(pose, COLORED, AnimationChannel.Property.OPACITY, true, OPACITY),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.OPACITY, false, 1.0f));
    }

    /**
     * Setting an opacity makes it available without changing the base colour, and reset restores it.
     */
    @Test
    void setMaterialColor_whenOpacityIsSet_keepsBaseColorAndResetRestoresIt() {
        final var pose = new ScenePose(horizontalScene());

        pose.setMaterialColor(PLAIN, AnimationChannel.Property.OPACITY, shifted(new double[]{QUARTER}), OFFSET);

        assertAll(
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.OPACITY, true, (float) QUARTER),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.BASE_COLOR, false, 1.0f, 1.0f, 1.0f, 1.0f));

        pose.reset();

        assertColor(pose, PLAIN, AnimationChannel.Property.OPACITY, false, 1.0f);
    }

    /**
     * Setting the base colour does not change the opacity.
     */
    @Test
    void setMaterialColor_whenBaseColorIsSet_keepsOpacity() {
        final var pose = new ScenePose(horizontalScene());

        pose.setMaterialColor(COLORED, AnimationChannel.Property.BASE_COLOR, new double[RGBA], 0);

        assertColor(pose, COLORED, AnimationChannel.Property.OPACITY, true, OPACITY);
    }

    /**
     * Opacities are interpolated, and available if they are in any of the two poses.
     */
    @Test
    void blend_whenPosesHaveOpacities_interpolatesThem() {
        final var scene = horizontalScene();
        final var a = new ScenePose(scene);
        final var b = new ScenePose(scene);
        b.setMaterialColor(COLORED, AnimationChannel.Property.OPACITY, new double[]{QUARTER}, 0);
        b.setMaterialColor(PLAIN, AnimationChannel.Property.OPACITY, new double[]{0.0}, 0);

        a.blend(a, b, HALF);

        assertAll(
                () -> assertColor(a, COLORED, AnimationChannel.Property.OPACITY, true, (float) HALF),
                () -> assertColor(a, PLAIN, AnimationChannel.Property.OPACITY, true, (float) HALF));
    }

    /**
     * Setting some values of a colour keeps the others and makes the colour available.
     */
    @Test
    void setMaterialColorComponents_whenSomeValuesAreSet_keepsTheOthers() {
        final var pose = new ScenePose(cameraScene());
        final var values = shifted(new double[]{HALF, QUARTER});

        pose.setMaterialColorComponents(COLORED, AnimationChannel.Property.BASE_COLOR, 1, 2, values, OFFSET);
        pose.setMaterialColorComponents(PLAIN, AnimationChannel.Property.BASE_COLOR, ALPHA_COMPONENT, 1, values,
                OFFSET);
        pose.setMaterialColorComponents(PLAIN, AnimationChannel.Property.DIFFUSE_COLOR, 2, 1, values, OFFSET);

        assertAll(
                () -> assertColor(pose, COLORED, AnimationChannel.Property.BASE_COLOR, true, BASE_RED, (float) HALF,
                        (float) QUARTER,
                        BASE_ALPHA),
                () -> assertColor(pose, COLORED, AnimationChannel.Property.EMISSIVE_COLOR, true, 1.0f, 2.0f,
                        EMISSIVE_BLUE),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.BASE_COLOR, true, 1.0f, 1.0f, 1.0f,
                        (float) HALF),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.DIFFUSE_COLOR, true, 0.0f, 0.0f,
                        (float) HALF));
    }

    /**
     * Invalid arguments of partial colours are rejected without changing the pose.
     */
    @Test
    void setMaterialColorComponents_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var pose = new ScenePose(cameraScene());
        final var values = new double[RGBA];
        final var notFinite = new double[]{0.0, Double.NaN};
        final var property = AnimationChannel.Property.DIFFUSE_COLOR;

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(2, property, 0, 1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, null, 0, 1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setMaterialColorComponents(PLAIN,
                        AnimationChannel.Property.NEAR, 0, 1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, property, -1, 1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, property, 0, 0, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, property, 2, 2, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, property, 0, 2, values, RGB)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, property, 0, 2, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColorComponents(PLAIN, property, 0, 2, notFinite, 0)),
                () -> assertColor(pose, PLAIN, property, false, 0.0f, 0.0f, 0.0f));
    }

    /**
     * A horizontal camera with an aspect ratio keeps the vertical field of view that it gives in any viewport.
     */
    @Test
    void getProjectionMatrix_whenHorizontalCameraHasAspectRatio_keepsVerticalFieldOfView() {
        final var pose = new ScenePose(horizontalScene());
        final var own = new float[LENGTH];
        final var viewport = new float[LENGTH];

        assertTrue(pose.getProjectionMatrix(OWN, own, 0));
        assertTrue(pose.getProjectionMatrix(OWN, VIEWPORT_ASPECT_RATIO, viewport, 0));

        assertAll(
                () -> assertArrayEquals(finitePerspective(OWN_X, 2.0f), own, TOLERANCE),
                () -> assertArrayEquals(finitePerspective(VIEWPORT_X, 2.0f), viewport, TOLERANCE),
                () -> assertEquals(HORIZONTAL_FIELD_OF_VIEW,
                        pose.getCameraParameter(OWN, AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW)));
    }

    /**
     * A horizontal camera without aspect ratio keeps its horizontal field of view, and needs a viewport.
     */
    @Test
    void getProjectionMatrix_whenHorizontalCameraHasNoAspectRatio_keepsHorizontalFieldOfView() {
        final var pose = new ScenePose(horizontalScene());
        final var result = untouched(LENGTH);

        assertFalse(pose.getProjectionMatrix(VIEWPORT, result, 0));
        assertArrayEquals(new float[LENGTH], result);
        assertTrue(pose.getProjectionMatrix(VIEWPORT, VIEWPORT_ASPECT_RATIO, result, 0));

        assertArrayEquals(finitePerspective(1.0f, (float) VIEWPORT_ASPECT_RATIO), result, TOLERANCE);
    }

    /**
     * An aspect ratio set in the pose is treated as the one of the camera.
     */
    @Test
    void getProjectionMatrix_whenAspectRatioIsSetToHorizontalCamera_keepsVerticalFieldOfView() {
        final var pose = new ScenePose(horizontalScene());
        final var result = new float[LENGTH];

        pose.setCameraParameter(VIEWPORT, AnimationChannel.Property.ASPECT_RATIO, ASPECT_RATIO);
        assertTrue(pose.getProjectionMatrix(VIEWPORT, VIEWPORT_ASPECT_RATIO, result, 0));

        assertArrayEquals(finitePerspective(VIEWPORT_X, 2.0f), result, TOLERANCE);
    }

    /**
     * An invalid horizontal field of view gives no projection, including one whose tangent is that of a valid one.
     *
     * @param value horizontal field of view.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Math.PI, 2.0 * Math.PI + 1.0, Double.POSITIVE_INFINITY,
        Double.NEGATIVE_INFINITY})
    void getProjectionMatrix_whenHorizontalFieldOfViewIsNotValid_returnsFalse(final double value) {
        final var pose = new ScenePose(horizontalScene());
        pose.setCameraParameter(OWN, AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, value);
        pose.setCameraParameter(VIEWPORT, AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, value);
        final var result = new float[LENGTH];

        assertAll(
                () -> assertFalse(pose.getProjectionMatrix(OWN, result, 0)),
                () -> assertFalse(pose.getProjectionMatrix(OWN, VIEWPORT_ASPECT_RATIO, result, 0)),
                () -> assertFalse(pose.getProjectionMatrix(VIEWPORT, VIEWPORT_ASPECT_RATIO, result, 0)),
                () -> assertArrayEquals(new float[LENGTH], result));
    }

    /**
     * An invalid aspect ratio gives no projection to a horizontal camera.
     *
     * @param value aspect ratio.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void getProjectionMatrix_whenAspectRatioOfHorizontalCameraIsNotValid_returnsFalse(final double value) {
        final var pose = new ScenePose(horizontalScene());
        pose.setCameraParameter(OWN, AnimationChannel.Property.ASPECT_RATIO, value);
        final var result = new float[LENGTH];

        assertAll(
                () -> assertFalse(pose.getProjectionMatrix(OWN, result, 0)),
                () -> assertFalse(pose.getProjectionMatrix(OWN, VIEWPORT_ASPECT_RATIO, result, 0)),
                () -> assertArrayEquals(new float[LENGTH], result));
    }

    /**
     * A horizontal camera has no vertical field of view in a pose, and a vertical one has no horizontal one.
     */
    @Test
    void setCameraParameter_whenFieldOfViewIsOfTheOtherType_throwsIllegalArgumentException() {
        final var horizontal = new ScenePose(horizontalScene());
        final var vertical = new ScenePose(cameraScene());

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> horizontal.setCameraParameter(OWN,
                        AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW, FIELD_OF_VIEW)),
                () -> assertThrows(IllegalArgumentException.class, () -> vertical.setCameraParameter(FINITE,
                        AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW, FIELD_OF_VIEW)),
                () -> assertThrows(IllegalArgumentException.class, () -> vertical.getCameraParameter(ORTHO,
                        AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW)));
    }

    /**
     * Using horizontal cameras, opacities and partial colours allocates no memory.
     */
    @Test
    void getProjectionMatrix_whenHorizontalCamerasAreEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = horizontalScene();
        final var pose = new ScenePose(scene);
        final var other = new ScenePose(scene);
        final var values = new double[RGBA];
        final var result = new float[LENGTH];
        final var threadId = Thread.currentThread().threadId();
        useHorizontalCamerasRepeatedly(pose, WARM_UP, other, values, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        useHorizontalCamerasRepeatedly(pose, ITERATIONS, other, values, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Invalid arguments of the colour methods are rejected without changing the pose.
     */
    @Test
    void setMaterialColor_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var pose = new ScenePose(cameraScene());
        final var values = new double[]{0.0, 0.0, 0.0, 0.0};
        final var notFinite = new double[]{0.0, 0.0, Double.NaN};
        final var infinite = new double[]{Double.POSITIVE_INFINITY, 0.0, 0.0};
        final var result = untouched(RGBA);
        final var base = AnimationChannel.Property.BASE_COLOR;
        final var diffuse = AnimationChannel.Property.DIFFUSE_COLOR;

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(-1, base, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(PLAIN + 1, base, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(COLORED, null, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(COLORED, AnimationChannel.Property.NEAR, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(COLORED, base, values, 1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(COLORED, base, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(COLORED, diffuse, notFinite, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMaterialColor(COLORED, diffuse, infinite, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getMaterialColor(COLORED, AnimationChannel.Property.ROTATION, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getMaterialColor(COLORED, base, result, 1)),
                () -> assertArrayEquals(untouched(RGBA), result),
                () -> assertColor(pose, COLORED, base, true, BASE_RED, BASE_GREEN, BASE_BLUE,
                        BASE_ALPHA),
                () -> assertColor(pose, COLORED, diffuse, true, 0.0f, 1.0f, 0.0f));
    }

    /**
     * Hiding a node hides its descendants until it is shown again, without changing their own visibility.
     */
    @Test
    void isGlobalVisible_whenAncestorIsHiddenAndShown_followsIt() {
        final var pose = new ScenePose(sampleScene());
        assertTrue(pose.isGlobalVisible(FINGER));

        pose.setLocalVisible(ARM, false);

        assertAll(
                () -> assertFalse(pose.isLocalVisible(ARM)),
                () -> assertTrue(pose.isLocalVisible(HAND)),
                () -> assertFalse(pose.isGlobalVisible(ARM)),
                () -> assertFalse(pose.isGlobalVisible(FINGER)),
                () -> assertTrue(pose.isGlobalVisible(ROOT)),
                () -> assertTrue(pose.isGlobalVisible(SIBLING)));

        pose.setLocalVisible(ARM, true);

        assertTrue(pose.isGlobalVisible(FINGER));
    }

    /**
     * The visibility of a new pose is that of the scene.
     */
    @Test
    void isLocalVisible_whenNodeIsHiddenInScene_returnsFalse() {
        final var pose = new ScenePose(cameraScene());

        assertAll(
                () -> assertFalse(pose.isLocalVisible(LEAF)),
                () -> assertFalse(pose.isGlobalVisible(LEAF)),
                () -> assertTrue(pose.isGlobalVisible(EYE)));
    }

    /**
     * Visibility methods reject nodes that do not exist.
     *
     * @param node index that does not exist.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, NODE_COUNT})
    void setLocalVisible_whenNodeDoesNotExist_throwsIllegalArgumentException(final int node) {
        final var pose = new ScenePose(sampleScene());

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setLocalVisible(node, false)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.isLocalVisible(node)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.isGlobalVisible(node)));
    }

    /**
     * Resetting the pose restores visibility, camera parameters and colours; resetting a node only its transform.
     */
    @Test
    void reset_whenEverythingWasChanged_restoresRestValues() {
        final var pose = new ScenePose(cameraScene());
        change(pose);

        pose.resetLocalTransform(EYE);
        assertFalse(pose.isLocalVisible(EYE));
        pose.reset();

        assertAll(
                () -> assertTrue(pose.isGlobalVisible(EYE)),
                () -> assertFalse(pose.isGlobalVisible(LEAF)),
                () -> assertEquals(FINITE_FAR_PLANE,
                        pose.getCameraParameter(FINITE, AnimationChannel.Property.FAR)),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.BASE_COLOR, false, 1.0f, 1.0f, 1.0f, 1.0f));
    }

    /**
     * Blending interpolates colours and finite parameters, and takes the rest from the nearest pose.
     *
     * @param factor blending factor.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, QUARTER, HALF, THREE_QUARTERS, 1.0})
    void blend_whenPosesHaveCamerasAndColours_interpolatesThem(final double factor) {
        final var scene = cameraScene();
        final var a = new ScenePose(scene);
        final var b = new ScenePose(scene);
        change(b);
        final var pose = new ScenePose(scene);

        pose.blend(a, b, factor);

        final var nearestIsB = factor >= HALF;
        assertAll(
                () -> assertEquals(!nearestIsB, pose.isLocalVisible(EYE)),
                () -> assertEquals(FINITE_FAR_PLANE + factor * 4.0,
                        pose.getCameraParameter(FINITE, AnimationChannel.Property.FAR)),
                () -> assertEquals(nearestIsB ? ORTHO_FAR_PLANE : Double.POSITIVE_INFINITY,
                        pose.getCameraParameter(INFINITE, AnimationChannel.Property.FAR)),
                () -> assertEquals(nearestIsB ? ASPECT_RATIO : Double.NaN,
                        pose.getCameraParameter(INFINITE, AnimationChannel.Property.ASPECT_RATIO)),
                () -> assertColor(pose, PLAIN, AnimationChannel.Property.BASE_COLOR, factor > 0.0,
                        (float) (1.0 - factor), 1.0f, 1.0f, 1.0f));
    }

    /**
     * Blending into one of the blended poses gives the same as into another one.
     */
    @Test
    void blend_whenResultIsOneOfThePosesWithCameras_returnsSameValues() {
        final var scene = cameraScene();
        final var first = new ScenePose(scene);
        final var second = new ScenePose(scene);
        change(second);

        first.blend(first, second, THREE_QUARTERS);
        second.blend(new ScenePose(scene), second, QUARTER);

        assertAll(
                () -> assertFalse(first.isLocalVisible(EYE)),
                () -> assertTrue(second.isLocalVisible(EYE)),
                () -> assertEquals(FINITE_FAR_PLANE + 3.0,
                        first.getCameraParameter(FINITE, AnimationChannel.Property.FAR)),
                () -> assertEquals(FINITE_FAR_PLANE + 1.0,
                        second.getCameraParameter(FINITE, AnimationChannel.Property.FAR)),
                () -> assertEquals(Double.POSITIVE_INFINITY,
                        second.getCameraParameter(INFINITE, AnimationChannel.Property.FAR)),
                () -> assertColor(first, PLAIN, AnimationChannel.Property.BASE_COLOR, true, BLENDED_RED, 1.0f,
                        1.0f, 1.0f));
    }

    /**
     * Changing and reading visibility, cameras and colours, and blending them, allocates no memory.
     */
    @Test
    void getProjectionMatrix_whenCamerasAndColoursAreEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = cameraScene();
        final var pose = new ScenePose(scene);
        final var other = new ScenePose(scene);
        change(other);
        final var values = new double[RGBA];
        final var result = new float[LENGTH];
        final var threadId = Thread.currentThread().threadId();
        useCamerasRepeatedly(pose, WARM_UP, other, values, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        useCamerasRepeatedly(pose, ITERATIONS, other, values, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Joint matrices are the global matrices multiplied by the inverse bind matrices, in the order of the joints.
     */
    @Test
    void getJointMatrices_whenJointsAreNotInNodeOrder_writesHandComputedMatricesInJointOrder() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);

        final var result = joints(pose, UNORDERED_SKIN);

        assertArrayEquals(unorderedMatrices(REST_TIP_X, 0.0f, 1.0f, 1.0f), result, TOLERANCE);
    }

    /**
     * A node can be a joint of two skins, each with its own inverse bind matrix.
     */
    @Test
    void getJointMatrices_whenNodeIsJointOfTwoSkins_usesInverseBindMatrixOfEachOne() {
        final var pose = new ScenePose(skinnedScene());

        final var result = joints(pose, SHARED_SKIN);

        assertArrayEquals(new float[]{0.0f, 2.0f, 0.0f, 0.0f, -2.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 2.0f, 0.0f,
                1.0f, 2.0f, 3.0f, 1.0f}, result, TOLERANCE);
    }

    /**
     * In the pose in which the mesh was bound, all joint matrices are the identity.
     */
    @Test
    void getJointMatrices_whenPoseIsTheBindPose_writesIdentities() {
        final var pose = new ScenePose(skinnedScene());

        final var result = joints(pose, BIND_SKIN);

        final var expected = new float[TWO_JOINTS * LENGTH];
        System.arraycopy(floatsOf(NodeTransform.IDENTITY), 0, expected, 0, LENGTH);
        System.arraycopy(floatsOf(NodeTransform.IDENTITY), 0, expected, LENGTH, LENGTH);
        assertArrayEquals(expected, result, TOLERANCE);
    }

    /**
     * Joint matrices follow the pose after blending it and after resetting it.
     */
    @Test
    void getJointMatrices_whenPoseIsBlendedAndReset_followsThePose() {
        final var scene = skinnedScene();
        final var rest = new ScenePose(scene);
        final var moved = new ScenePose(scene);
        moved.setLocalTransform(BASE, NodeTransform.ofTranslationRotationScale(
                new double[]{3.0, 2.0, 3.0}, null, null));
        final var pose = new ScenePose(scene);
        joints(pose, UNORDERED_SKIN);

        pose.blend(rest, moved, HALF);
        final var blended = joints(pose, UNORDERED_SKIN);
        pose.reset();
        final var reset = joints(pose, UNORDERED_SKIN);

        assertAll(
                () -> assertArrayEquals(unorderedMatrices(BLENDED_TIP_X, 0.0f, 1.0f, 2.0f), blended, TOLERANCE),
                () -> assertArrayEquals(unorderedMatrices(REST_TIP_X, 0.0f, 1.0f, 1.0f), reset, TOLERANCE));
    }

    /**
     * Only the range of the matrices is written.
     */
    @Test
    void getJointMatrices_whenResultHasOffset_leavesRestOfArrayUntouched() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var result = untouched(TWO_JOINTS * LENGTH + 2 * OFFSET);

        pose.getJointMatrices(scene.getSkins().get(UNORDERED_SKIN), result, OFFSET);

        assertArrayEquals(joints(pose, UNORDERED_SKIN),
                Arrays.copyOfRange(result, OFFSET, OFFSET + TWO_JOINTS * LENGTH));
        assertUntouchedOutside(result, TWO_JOINTS * LENGTH);
    }

    /**
     * A null skin, or one that is not an instance of the scene, is rejected and nothing is written.
     */
    @Test
    void getJointMatrices_whenSkinIsNotOfTheScene_throwsIllegalArgumentException() {
        final var pose = new ScenePose(skinnedScene());
        final var other = skinnedScene().getSkins().get(UNORDERED_SKIN);
        final var result = untouched(TWO_JOINTS * LENGTH);

        assertThrows(IllegalArgumentException.class, () -> pose.getJointMatrices(null, result, 0));
        assertThrows(IllegalArgumentException.class, () -> pose.getJointMatrices(other, result, 0));
        assertArrayEquals(untouched(TWO_JOINTS * LENGTH), result);
    }

    /**
     * A null array, or matrices that do not fit in it, are rejected and nothing is written.
     */
    @Test
    void getJointMatrices_whenResultDoesNotFit_throwsIllegalArgumentException() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var skin = scene.getSkins().get(UNORDERED_SKIN);
        final var result = untouched(TWO_JOINTS * LENGTH);
        final var shortResult = untouched(TWO_JOINTS * LENGTH - 1);

        assertThrows(IllegalArgumentException.class, () -> pose.getJointMatrices(skin, null, 0));
        assertThrows(IllegalArgumentException.class, () -> pose.getJointMatrices(skin, result, -1));
        assertThrows(IllegalArgumentException.class, () -> pose.getJointMatrices(skin, result, 1));
        assertThrows(IllegalArgumentException.class, () -> pose.getJointMatrices(skin, shortResult, 0));
        assertArrayEquals(untouched(TWO_JOINTS * LENGTH), result);
        assertArrayEquals(untouched(TWO_JOINTS * LENGTH - 1), shortResult);
    }

    /**
     * Changing a node and reading the joint matrices allocates no memory.
     */
    @Test
    void getJointMatrices_whenPoseIsEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var skin = scene.getSkins().get(BIND_SKIN);
        final var matrix = new double[LENGTH];
        NodeTransform.IDENTITY.getMatrix(matrix, 0);
        final var result = new float[TWO_JOINTS * LENGTH];
        final var threadId = Thread.currentThread().threadId();
        readJointsRepeatedly(pose, skin, WARM_UP, matrix, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        readJointsRepeatedly(pose, skin, ITERATIONS, matrix, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * With a palette, each matrix is the one that the joint of the skin at that position of the palette has.
     */
    @Test
    void getChunkJointMatrices_whenPaletteIsNotInSkinOrder_writesMatricesInPaletteOrder() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        pose.setLocalTransform(BASE, NodeTransform.ofTranslationRotationScale(TRANSLATION, null, null));
        final var chunk = skinnedChunk(scene.getSkins().get(UNORDERED_SKIN), new int[]{1, 0});
        final var result = new float[TWO_JOINTS * LENGTH];

        pose.getChunkJointMatrices(chunk, result, 0);

        final var skinMatrices = joints(pose, UNORDERED_SKIN);
        assertAll(
                () -> assertArrayEquals(Arrays.copyOfRange(skinMatrices, LENGTH, 2 * LENGTH),
                        Arrays.copyOfRange(result, 0, LENGTH)),
                () -> assertArrayEquals(Arrays.copyOfRange(skinMatrices, 0, LENGTH),
                        Arrays.copyOfRange(result, LENGTH, 2 * LENGTH)));
    }

    /**
     * Only as many matrices as values of the palette are written, from the given offset.
     */
    @Test
    void getChunkJointMatrices_whenPaletteHasSomeJoints_leavesRestOfArrayUntouched() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var chunk = skinnedChunk(scene.getSkins().get(UNORDERED_SKIN), new int[]{1});
        final var result = untouched(LENGTH + 2 * OFFSET);

        pose.getChunkJointMatrices(chunk, result, OFFSET);

        assertArrayEquals(Arrays.copyOfRange(joints(pose, UNORDERED_SKIN), LENGTH, 2 * LENGTH),
                Arrays.copyOfRange(result, OFFSET, OFFSET + LENGTH));
        assertUntouchedOutside(result, LENGTH);
    }

    /**
     * Without a palette, the matrices are those of the skin of the chunk.
     */
    @Test
    void getChunkJointMatrices_whenChunkHasNoPalette_writesMatricesOfSkin() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var chunk = skinnedChunk(scene.getSkins().get(UNORDERED_SKIN), null);
        final var result = untouched(TWO_JOINTS * LENGTH + 2 * OFFSET);

        pose.getChunkJointMatrices(chunk, result, OFFSET);

        assertArrayEquals(joints(pose, UNORDERED_SKIN),
                Arrays.copyOfRange(result, OFFSET, OFFSET + TWO_JOINTS * LENGTH));
        assertUntouchedOutside(result, TWO_JOINTS * LENGTH);
    }

    /**
     * A null chunk, a chunk without skin or one whose skin is not of the scene is rejected and nothing is written.
     */
    @Test
    void getChunkJointMatrices_whenChunkHasNoSkinOfTheScene_throwsIllegalArgumentException() {
        final var pose = new ScenePose(skinnedScene());
        final var withoutSkin = skinnedChunk(null, new int[]{0});
        final var otherScene = skinnedChunk(skinnedScene().getSkins().get(UNORDERED_SKIN), new int[]{0});
        final var result = untouched(TWO_JOINTS * LENGTH);

        assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(null, result, 0));
        assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(withoutSkin, result, 0));
        assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(otherScene, result, 0));
        assertArrayEquals(untouched(TWO_JOINTS * LENGTH), result);
    }

    /**
     * A palette with a value that is not a joint of the skin is rejected and nothing is written, not even the matrices
     * of the valid values before it.
     */
    @Test
    void getChunkJointMatrices_whenPaletteValueIsNotAJoint_throwsIllegalArgumentException() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var skin = scene.getSkins().get(UNORDERED_SKIN);
        final var tooLarge = skinnedChunk(skin, new int[]{0, MISSING_JOINT});
        final var negative = skinnedChunk(skin, new int[]{0, -1});
        final var result = untouched(TWO_JOINTS * LENGTH);

        assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(tooLarge, result, 0));
        assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(negative, result, 0));
        assertArrayEquals(untouched(TWO_JOINTS * LENGTH), result);
    }

    /**
     * A null array, or matrices that do not fit in it, are rejected and nothing is written, with and without palette.
     */
    @Test
    void getChunkJointMatrices_whenResultDoesNotFit_throwsIllegalArgumentException() {
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var skin = scene.getSkins().get(UNORDERED_SKIN);
        final var shortResult = untouched(TWO_JOINTS * LENGTH - 1);

        for (final var chunk : new DataChunk[]{skinnedChunk(skin, null), skinnedChunk(skin, new int[]{1, 0})}) {
            assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(chunk, null, 0));
            assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(chunk, shortResult, -1));
            assertThrows(IllegalArgumentException.class, () -> pose.getChunkJointMatrices(chunk, shortResult, 0));
        }
        assertArrayEquals(untouched(TWO_JOINTS * LENGTH - 1), shortResult);
    }

    /**
     * Changing a node and reading the joint matrices of a chunk with a palette allocates no memory.
     */
    @Test
    void getChunkJointMatrices_whenPoseIsEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = skinnedScene();
        final var pose = new ScenePose(scene);
        final var chunk = skinnedChunk(scene.getSkins().get(BIND_SKIN), new int[]{1, 0});
        final var matrix = new double[LENGTH];
        NodeTransform.IDENTITY.getMatrix(matrix, 0);
        final var result = new float[TWO_JOINTS * LENGTH];
        final var threadId = Thread.currentThread().threadId();
        readChunkJointsRepeatedly(pose, chunk, WARM_UP, matrix, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        readChunkJointsRepeatedly(pose, chunk, ITERATIONS, matrix, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * The rest pose has the weights of the scene, and each node as many as morph targets.
     */
    @Test
    void getMorphWeights_whenPoseIsNew_returnsWeightsOfScene() {
        final var pose = new ScenePose(morphScene());

        assertAll(
                () -> assertEquals(2, pose.getMorphTargetCount(TWO_TARGETS)),
                () -> assertEquals(0, pose.getMorphTargetCount(NO_TARGETS)),
                () -> assertEquals(THREE_WEIGHTS, pose.getMorphTargetCount(THREE_TARGETS)),
                () -> assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS)),
                () -> assertArrayEquals(new float[]{-1.0f, 0.0f, 2.0f}, morphWeights(pose, THREE_TARGETS)));
    }

    /**
     * Weights are read and written at the offsets given, only for their node, without changing the scene.
     */
    @Test
    void setMorphWeights_whenArraysHaveOffsets_changesOnlyThatNode() {
        final var scene = morphScene();
        final var pose = new ScenePose(scene);
        final var weights = new double[]{9.0, 9.0, 9.0, 3.0, 4.0, 5.0, 9.0};
        final var result = untouched(2 * OFFSET + THREE_WEIGHTS);

        pose.setMorphWeights(THREE_TARGETS, weights, OFFSET);
        pose.getMorphWeights(THREE_TARGETS, result, OFFSET);

        assertAll(
                () -> assertArrayEquals(new float[]{UNTOUCHED, UNTOUCHED, UNTOUCHED, 3.0f, 4.0f, 5.0f, UNTOUCHED,
                        UNTOUCHED, UNTOUCHED}, result),
                () -> assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS)),
                () -> assertArrayEquals(new double[]{-1.0, 0.0, 2.0},
                        scene.getNode(THREE_TARGETS).getMorphWeights()));
    }

    /**
     * Weights that are finite but out of the range of a float are written as its largest finite values, never as
     * infinity.
     */
    @Test
    void getMorphWeights_whenWeightsExceedFloatRange_writesLargestFiniteValues() {
        final var pose = new ScenePose(morphScene());

        pose.setMorphWeights(TWO_TARGETS, new double[]{Double.MAX_VALUE, -Double.MAX_VALUE}, 0);

        assertArrayEquals(new float[]{Float.MAX_VALUE, -Float.MAX_VALUE}, morphWeights(pose, TWO_TARGETS));
    }

    /**
     * A node without morph targets takes no weights and writes none.
     */
    @Test
    void setMorphWeights_whenNodeHasNoTargets_changesNothing() {
        final var pose = new ScenePose(morphScene());
        final var result = untouched(OFFSET);

        pose.setMorphWeights(NO_TARGETS, new double[0], 0);
        pose.getMorphWeights(NO_TARGETS, result, OFFSET);

        assertAll(
                () -> assertArrayEquals(untouched(OFFSET), result),
                () -> assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS)),
                () -> assertArrayEquals(new float[]{-1.0f, 0.0f, 2.0f}, morphWeights(pose, THREE_TARGETS)));
    }

    /**
     * Invalid arguments are rejected, and the pose keeps its weights.
     */
    @Test
    void setMorphWeights_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var pose = new ScenePose(morphScene());
        final var weights = new double[]{1.0, 2.0};

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> pose.setMorphWeights(-1, weights, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeights(THREE_TARGETS + 1, weights, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeights(TWO_TARGETS, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeights(TWO_TARGETS, weights, -1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeights(TWO_TARGETS, weights, 1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeights(TWO_TARGETS, new double[]{1.0, Double.NaN}, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeights(TWO_TARGETS, new double[]{1.0, Double.POSITIVE_INFINITY}, 0)));
        assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS));
    }

    /**
     * Invalid arguments are rejected, and nothing is written.
     */
    @Test
    void getMorphWeights_whenArgumentsAreInvalid_writesNothing() {
        final var pose = new ScenePose(morphScene());
        final var result = untouched(2);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getMorphTargetCount(-1)),
                () -> assertThrows(IllegalArgumentException.class, () -> pose.getMorphWeights(-1, result, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getMorphWeights(TWO_TARGETS, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getMorphWeights(TWO_TARGETS, result, -1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.getMorphWeights(TWO_TARGETS, result, 1)));
        assertArrayEquals(untouched(2), result);
    }

    /**
     * Resetting restores the weights of the scene.
     */
    @Test
    void reset_whenMorphWeightsWereChanged_restoresWeightsOfScene() {
        final var pose = new ScenePose(morphScene());
        pose.setMorphWeights(TWO_TARGETS, new double[]{7.0, 8.0}, 0);

        pose.reset();

        assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS));
    }

    /**
     * Weights are interpolated linearly, and are exactly those of one pose for the factors 0 and 1.
     *
     * @param factor blending factor.
     * @param first  expected first weight of the node with two targets.
     * @param second expected second weight of that node.
     */
    @ParameterizedTest
    @CsvSource({"0.0, 0.25, 0.5", "0.25, 1.1875, -0.125", "1.0, 4.0, -2.0"})
    void blend_whenPosesHaveMorphWeights_interpolatesThem(final double factor, final float first,
                                                          final float second) {
        final var scene = morphScene();
        final var a = new ScenePose(scene);
        final var b = new ScenePose(scene);
        b.setMorphWeights(TWO_TARGETS, new double[]{4.0, -2.0}, 0);
        final var pose = new ScenePose(scene);

        pose.blend(a, b, factor);

        assertAll(
                () -> assertArrayEquals(new float[]{first, second}, morphWeights(pose, TWO_TARGETS)),
                () -> assertArrayEquals(new float[]{-1.0f, 0.0f, 2.0f}, morphWeights(pose, THREE_TARGETS)),
                () -> assertArrayEquals(new float[]{4.0f, -2.0f}, morphWeights(b, TWO_TARGETS)));
    }

    /**
     * The blended pose can be any of the two poses.
     *
     * @param intoFirst true to blend into the first pose, false into the second one.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void blend_whenResultIsOneOfThePosesWithMorphWeights_interpolatesThem(final boolean intoFirst) {
        final var scene = morphScene();
        final var a = new ScenePose(scene);
        final var b = new ScenePose(scene);
        b.setMorphWeights(TWO_TARGETS, new double[]{4.0, -2.0}, 0);
        final var pose = intoFirst ? a : b;

        pose.blend(a, b, HALF);

        assertArrayEquals(new float[]{2.125f, -0.75f}, morphWeights(pose, TWO_TARGETS));
    }

    /**
     * Setting, blending, reading and resetting morph weights repeatedly allocates no memory.
     */
    @Test
    void getMorphWeights_whenPoseIsEvaluatedRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        final var scene = morphScene();
        final var pose = new ScenePose(scene);
        final var other = new ScenePose(scene);
        final var weights = new double[]{1.0, 2.0, 3.0};
        final var result = new float[weights.length];
        final var threadId = Thread.currentThread().threadId();
        useMorphsRepeatedly(pose, other, WARM_UP, weights, result);

        final var before = threads.getThreadAllocatedBytes(threadId);
        useMorphsRepeatedly(pose, other, ITERATIONS, weights, result);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ITERATIONS, () -> "allocated bytes: " + allocated);
    }

    /**
     * Setting a range of the weights of a node keeps the others and those of other nodes.
     */
    @Test
    void setMorphWeightRange_whenRangeIsInTheNode_changesOnlyThoseWeights() {
        final var pose = new ScenePose(morphScene());

        pose.setMorphWeightRange(THREE_TARGETS, 1, 1, new double[]{9.0, 4.0}, 1);

        assertAll(
                () -> assertArrayEquals(new float[]{-1.0f, 4.0f, 2.0f}, morphWeights(pose, THREE_TARGETS)),
                () -> assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS)));
    }

    /**
     * A range that is not in the node, or wrong values, are rejected and nothing changes.
     */
    @Test
    void setMorphWeightRange_whenArgumentsAreInvalid_leavesPoseUnchanged() {
        final var pose = new ScenePose(morphScene());
        final var values = new double[]{1.0, 2.0};

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(-1, 0, 1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(TWO_TARGETS, -1, 1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(TWO_TARGETS, 0, -1, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(TWO_TARGETS, 1, 2, values, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(TWO_TARGETS, 0, 2, values, 1)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(TWO_TARGETS, 0, 2, null, 0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> pose.setMorphWeightRange(TWO_TARGETS, 0, 2, new double[]{1.0, Double.NaN}, 0)));
        assertArrayEquals(new float[]{0.25f, 0.5f}, morphWeights(pose, TWO_TARGETS));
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
     * Calls every method of visibility, cameras and colours.
     *
     * @param pose       pose to evaluate.
     * @param iterations number of times.
     * @param other      pose blended with it.
     * @param values     values of a colour.
     * @param result     result of the matrices and colours.
     */
    private static void useCamerasRepeatedly(
            final ScenePose pose, final int iterations, final ScenePose other, final double[] values,
            final float[] result) {
        for (var i = 0; i < iterations; i++) {
            pose.reset();
            pose.setLocalVisible(RIG, i % 2 == 0);
            pose.isLocalVisible(RIG);
            pose.isGlobalVisible(LEAF);
            pose.getViewMatrix(EYE, result, 0);
            pose.setCameraParameter(FINITE, AnimationChannel.Property.NEAR, NEAR_PLANE);
            pose.getCameraParameter(FINITE, AnimationChannel.Property.NEAR);
            pose.getProjectionMatrix(FINITE, result, 0);
            pose.getProjectionMatrix(INFINITE, result, 0);
            pose.getProjectionMatrix(INFINITE, VIEWPORT_ASPECT_RATIO, result, 0);
            pose.getProjectionMatrix(ORTHO, result, 0);
            pose.setMaterialColor(COLORED, AnimationChannel.Property.BASE_COLOR, values, 0);
            pose.getMaterialColor(COLORED, AnimationChannel.Property.BASE_COLOR, result, 0);
            pose.blend(pose, other, HALF);
        }
    }

    /**
     * Hides the node of the perspective camera, moves the far planes, gives an aspect ratio to the camera that has
     * none and sets the base colour of the material that has none.
     *
     * @param pose pose of the camera scene.
     */
    private static void change(final ScenePose pose) {
        pose.setLocalVisible(EYE, false);
        pose.setCameraParameter(FINITE, AnimationChannel.Property.FAR, FINITE_FAR_PLANE + 4.0);
        pose.setCameraParameter(INFINITE, AnimationChannel.Property.FAR, ORTHO_FAR_PLANE);
        pose.setCameraParameter(INFINITE, AnimationChannel.Property.ASPECT_RATIO, ASPECT_RATIO);
        pose.setMaterialColor(PLAIN, AnimationChannel.Property.BASE_COLOR, new double[]{0.0, 1.0, 1.0, 1.0}, 0);
    }

    /**
     * Creates a scene with three nodes, three cameras and two materials. The second node has the first camera and
     * the third one is hidden.
     *
     * @return the scene.
     */
    private static Scene cameraScene() {
        final var builder = new Scene.Builder();
        builder.addNode("rig", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 2.0, 3.0}, new double[]{1.0, 0.0, 0.0, 1.0}, new double[]{2.0, 3.0, 4.0}));
        builder.addNode("eye", RIG, NodeTransform.ofTranslationRotationScale(new double[]{0.0, 0.0, 5.0}, null, null));
        builder.addNode("leaf", EYE, NodeTransform.IDENTITY);
        builder.setNodeVisible(LEAF, false);
        builder.addCamera(SceneCamera.perspective("finite", FIELD_OF_VIEW, ASPECT_RATIO, NEAR_PLANE,
                FINITE_FAR_PLANE));
        builder.addCamera(SceneCamera.perspective("infinite", FIELD_OF_VIEW, NEAR_PLANE, Double.POSITIVE_INFINITY));
        builder.addCamera(SceneCamera.orthographic("ortho", HALF_WIDTH, HALF_HEIGHT, NEAR_PLANE, ORTHO_FAR_PLANE));
        builder.setNodeCamera(EYE, FINITE);

        final var colored = new Material();
        colored.setBaseColor(BASE_RED, BASE_GREEN, BASE_BLUE, BASE_ALPHA);
        colored.setEmissiveColor(1.0f, 2.0f, EMISSIVE_BLUE);
        colored.setAmbientColor(FULL, (short) 0, (short) 0);
        colored.setDiffuseColor((short) 0, FULL, (short) 0);
        colored.setSpecularColor((short) 0, (short) 0, FULL);
        builder.addMaterial(colored);
        builder.addMaterial(new Material());
        return builder.build();
    }

    /**
     * Creates the expected matrix of a perspective camera whose field of view has a half tangent of 0.5.
     *
     * @param x           value of row 0 of column 0.
     * @param depthScale  value of row 2 of column 2.
     * @param depthOffset value of row 2 of column 3.
     * @return the values in column-major order.
     */
    private static float[] perspective(final float x, final float depthScale, final float depthOffset) {
        return new float[]{
            x, 0.0f, 0.0f, 0.0f,
            0.0f, 2.0f, 0.0f, 0.0f,
            0.0f, 0.0f, depthScale, -1.0f,
            0.0f, 0.0f, depthOffset, 0.0f};
    }

    /**
     * Creates the expected matrix of the orthographic camera.
     *
     * @param x value of row 0 of column 0.
     * @return the values in column-major order.
     */
    private static float[] orthographic(final float x) {
        return new float[]{
            x, 0.0f, 0.0f, 0.0f,
            0.0f, 0.5f, 0.0f, 0.0f,
            0.0f, 0.0f, -0.5f, 0.0f,
            0.0f, 0.0f, -1.5f, 1.0f};
    }

    /**
     * Checks that the eye has no view matrix and zeros are written.
     *
     * @param pose pose of the camera scene.
     */
    private static void assertNoView(final ScenePose pose) {
        final var result = untouched(LENGTH);

        assertFalse(pose.getViewMatrix(EYE, result, 0));

        assertArrayEquals(new float[LENGTH], result);
    }

    /**
     * Checks a colour of a material.
     *
     * @param pose      the pose.
     * @param material  index of the material.
     * @param property  colour.
     * @param available whether it is expected to be available.
     * @param expected  expected values.
     */
    private static void assertColor(final ScenePose pose, final int material,
                                    final AnimationChannel.Property property, final boolean available,
                                    final float... expected) {
        final var result = new float[property.getComponentCount()];

        assertEquals(available, pose.getMaterialColor(material, property, result, 0));
        assertArrayEquals(expected, result, TOLERANCE);
    }

    /**
     * Creates a scene with two horizontal cameras, the first one with an aspect ratio, and two materials, the first
     * one with a transparency.
     *
     * @return the scene.
     */
    private static Scene horizontalScene() {
        final var builder = new Scene.Builder();
        builder.addCamera(SceneCamera.perspectiveHorizontal("own", HORIZONTAL_FIELD_OF_VIEW, ASPECT_RATIO,
                NEAR_PLANE, FINITE_FAR_PLANE));
        builder.addCamera(SceneCamera.perspectiveHorizontal("viewport", HORIZONTAL_FIELD_OF_VIEW, NEAR_PLANE,
                FINITE_FAR_PLANE));
        final var transparent = new Material();
        transparent.setTransparency(TRANSPARENCY);
        builder.addMaterial(transparent);
        builder.addMaterial(new Material());
        return builder.build();
    }

    /**
     * Creates the expected matrix of a perspective camera with the finite far plane.
     *
     * @param x value of row 0 of column 0.
     * @param y value of row 1 of column 1.
     * @return the values in column-major order.
     */
    private static float[] finitePerspective(final float x, final float y) {
        return new float[]{
            x, 0.0f, 0.0f, 0.0f,
            0.0f, y, 0.0f, 0.0f,
            0.0f, 0.0f, FINITE_DEPTH_SCALE, -1.0f,
            0.0f, 0.0f, FINITE_DEPTH_OFFSET, 0.0f};
    }

    /**
     * Calls the methods of horizontal cameras, opacities and partial colours.
     *
     * @param pose       pose of the horizontal scene.
     * @param iterations number of times.
     * @param other      pose blended with it.
     * @param values     values of a colour.
     * @param result     result of the matrices and colours.
     */
    private static void useHorizontalCamerasRepeatedly(
            final ScenePose pose, final int iterations, final ScenePose other, final double[] values,
            final float[] result) {
        for (var i = 0; i < iterations; i++) {
            pose.reset();
            pose.setCameraParameter(OWN, AnimationChannel.Property.HORIZONTAL_FIELD_OF_VIEW,
                    HORIZONTAL_FIELD_OF_VIEW);
            pose.getProjectionMatrix(OWN, result, 0);
            pose.getProjectionMatrix(OWN, VIEWPORT_ASPECT_RATIO, result, 0);
            pose.getProjectionMatrix(VIEWPORT, result, 0);
            pose.getProjectionMatrix(VIEWPORT, VIEWPORT_ASPECT_RATIO, result, 0);
            pose.setMaterialColor(COLORED, AnimationChannel.Property.OPACITY, values, 0);
            pose.getMaterialColor(COLORED, AnimationChannel.Property.OPACITY, result, 0);
            pose.setMaterialColorComponents(PLAIN, AnimationChannel.Property.BASE_COLOR, 1, 2, values, 0);
            pose.blend(pose, other, HALF);
        }
    }

    /**
     * Creates a scene with a node with two morph targets, a node without them and a node with three.
     *
     * @return the scene.
     */
    private static Scene morphScene() {
        final var builder = new Scene.Builder();
        builder.addNode("two", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("none", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("three", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(TWO_TARGETS, new double[]{0.25, 0.5});
        builder.setNodeMorphWeights(THREE_TARGETS, new double[]{-1.0, 0.0, 2.0});
        return builder.build();
    }

    /**
     * Gets the morph weights of a node of a pose.
     *
     * @param pose the pose.
     * @param node index of the node.
     * @return the weights.
     */
    private static float[] morphWeights(final ScenePose pose, final int node) {
        final var result = new float[pose.getMorphTargetCount(node)];
        pose.getMorphWeights(node, result, 0);
        return result;
    }

    /**
     * Changes, blends and reads morph weights repeatedly.
     *
     * @param pose       the pose.
     * @param other      pose blended with it.
     * @param iterations number of iterations.
     * @param weights    weights given to {@link #THREE_TARGETS}.
     * @param result     array where weights are written.
     */
    private static void useMorphsRepeatedly(final ScenePose pose, final ScenePose other, final int iterations,
                                            final double[] weights, final float[] result) {
        for (var i = 0; i < iterations; i++) {
            pose.setMorphWeights(THREE_TARGETS, weights, 0);
            pose.blend(pose, other, HALF);
            pose.getMorphWeights(THREE_TARGETS, result, 0);
            pose.reset();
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

    /**
     * Creates a scene with a chain of a moved, a rotated and a scaled node, and three skins.
     * <p>
     * In the rest pose the global matrix of {@link #BASE} is a translation of (1, 2, 3), that of {@link #TURN} a
     * quarter turn around z at (2, 2, 3), and that of {@link #TIP} a quarter turn around z, with a scale of 2, at
     * (1, 2, 3).
     *
     * @return the scene.
     */
    private static Scene skinnedScene() {
        final var builder = new Scene.Builder();
        builder.addNode("base", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 2.0, 3.0}, null, null));
        builder.addNode("turn", BASE, NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 0.0, 0.0}, new double[]{1.0, 0.0, 0.0, 1.0}, null));
        builder.addNode("tip", TURN, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 1.0, 0.0}, null, new double[]{2.0, 2.0, 2.0}));
        builder.addSkin(new SceneSkin("unordered", new int[]{TIP, BASE}, new double[]{
                1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -1.0, -1.0, -1.0, 1.0,
                1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 5.0, 1.0},
                SceneSkin.NO_SKELETON_ROOT));
        builder.addSkin(new SceneSkin("shared", new int[]{TIP}, null, SceneSkin.NO_SKELETON_ROOT));
        builder.addSkin(new SceneSkin("bind", new int[]{TURN, TIP}, new double[]{
                0.0, -1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, -2.0, 2.0, -3.0, 1.0,
                0.0, -0.5, 0.0, 0.0, 0.5, 0.0, 0.0, 0.0, 0.0, 0.0, 0.5, 0.0, -1.0, 0.5, -1.5, 1.0},
                BASE));
        return builder.build();
    }

    /**
     * Gets the joint matrices of a skin of the scene of a pose.
     *
     * @param pose the pose.
     * @param skin index of the skin.
     * @return the matrices.
     */
    private static float[] joints(final ScenePose pose, final int skin) {
        final var sceneSkin = pose.getScene().getSkins().get(skin);
        final var result = new float[sceneSkin.getJointCount() * LENGTH];
        pose.getJointMatrices(sceneSkin, result, 0);
        return result;
    }

    /**
     * Creates the joint matrices of {@link #UNORDERED_SKIN}, computed by hand.
     *
     * @param tipX  translation along x of the first matrix, that of {@link #TIP}.
     * @param tipY  translation along y of the first matrix.
     * @param tipZ  translation along z of the first matrix.
     * @param baseX translation along x of the second matrix, that of {@link #BASE}.
     * @return the two matrices.
     */
    private static float[] unorderedMatrices(final float tipX, final float tipY, final float tipZ,
                                             final float baseX) {
        return new float[]{
                0.0f, 2.0f, 0.0f, 0.0f, -2.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 2.0f, 0.0f, tipX, tipY, tipZ, 1.0f,
                1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, baseX, 2.0f, 8.0f, 1.0f};
    }

    /**
     * Changes a node and reads the joint matrices of a skin repeatedly.
     *
     * @param pose       the pose.
     * @param skin       skin of the scene of the pose.
     * @param iterations number of iterations.
     * @param matrix     local matrix given to {@link #TURN}.
     * @param result     array where joint matrices are written.
     */
    private static void readJointsRepeatedly(final ScenePose pose, final SceneSkin skin, final int iterations,
                                             final double[] matrix, final float[] result) {
        for (var i = 0; i < iterations; i++) {
            pose.setLocalMatrix(TURN, matrix, 0);
            pose.getJointMatrices(skin, result, 0);
        }
    }

    /**
     * Creates a chunk with a skin and a joint palette.
     *
     * @param skin    skin of the chunk, which can be null.
     * @param palette joint palette, which can be null.
     * @return the chunk.
     */
    private static DataChunk skinnedChunk(final SceneSkin skin, final int[] palette) {
        final var chunk = new DataChunk();
        chunk.setSkin(skin);
        chunk.setJointPalette(palette);
        return chunk;
    }

    /**
     * Changes a node and reads the joint matrices of a chunk repeatedly.
     *
     * @param pose       the pose.
     * @param chunk      chunk with a skin of the scene of the pose.
     * @param iterations number of iterations.
     * @param matrix     local matrix given to {@link #TURN}.
     * @param result     array where joint matrices are written.
     */
    private static void readChunkJointsRepeatedly(final ScenePose pose, final DataChunk chunk, final int iterations,
                                                  final double[] matrix, final float[] result) {
        for (var i = 0; i < iterations; i++) {
            pose.setLocalMatrix(TURN, matrix, 0);
            pose.getChunkJointMatrices(chunk, result, 0);
        }
    }
}
