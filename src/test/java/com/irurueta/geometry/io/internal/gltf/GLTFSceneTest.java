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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.algebra.AlgebraException;
import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.ScenePose;
import com.irurueta.statistics.UniformRandomizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link GLTFScene}.
 */
class GLTFSceneTest {

    /**
     * Tolerance of matrix comparisons.
     */
    private static final double ABSOLUTE_ERROR = 1e-9;

    /**
     * Depth of the long chain of nodes.
     */
    private static final int CHAIN_DEPTH = 10000;

    /**
     * Square root of one half, used by 90 degree rotations.
     */
    private static final double HALF_SQRT = Math.sqrt(0.5);

    /**
     * Identity matrix in column-major order.
     */
    private static final double[] IDENTITY = {1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};

    /**
     * Name of the first node.
     */
    private static final String NODE_NAME = "node";

    /**
     * Name of the first mesh.
     */
    private static final String MESH_NAME = "mesh";

    /**
     * Translation along x.
     */
    private static final double[] TRANSLATION_X = {1.0, 0.0, 0.0};

    /**
     * Translation along y.
     */
    private static final double[] TRANSLATION_Y = {0.0, 2.0, 0.0};

    /**
     * Number of primitives of the meshes of the asset without nodes.
     */
    private static final int NO_NODES_INSTANCES = 3;

    /**
     * Index of the node named d in the hierarchy of the test.
     */
    private static final int NODE_D = 3;

    /**
     * Position in the result of the first primitive of the node {@link #NODE_D}.
     */
    private static final int FIRST_INSTANCE_OF_D = 4;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Length of an array that has a wrong length.
     */
    private static final int WRONG_LENGTH = 3;

    /**
     * Tolerance of the comparisons with the operations of irurueta.
     */
    private static final double TIGHT_ERROR = 1e-12;

    /**
     * Seed of the random values.
     */
    private static final long SEED = 89L;

    /**
     * Cameras of the tests of the contents of a hierarchy.
     */
    private static final List<SceneCamera> CAMERAS = List.of(
            SceneCamera.perspective("first", 1.0, 0.5, 10.0),
            SceneCamera.orthographic("second", 2.0, 1.0, 0.5, 10.0));

    /**
     * Index of the second camera.
     */
    private static final int SECOND_CAMERA = 1;

    /**
     * Morph weights of the first node of the document in the tests of morph weights.
     */
    private static final double[] FIRST_WEIGHTS = {0.25, 0.5};

    /**
     * Morph weights of the node of the document that is not reached.
     */
    private static final double[] UNREACHED_WEIGHTS = {0.75};

    /**
     * Morph weights of the third node of the document in the tests of morph weights.
     */
    private static final double[] THIRD_WEIGHTS = {1.0, -1.0, 2.0};

    /**
     * Number of random cases.
     */
    private static final int TIMES = 100;

    /**
     * Smallest random value.
     */
    private static final double MIN_VALUE = -2.0;

    /**
     * Largest random value.
     */
    private static final double MAX_VALUE = 2.0;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Size of a side of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of nodes of the hierarchy of {@link #nodesWithTransforms()} that are reached.
     */
    private static final int REACHED_NODES = 4;

    /**
     * Name of the root of the hierarchy of {@link #nodesWithTransforms()}.
     */
    private static final String ROOT_NAME = "root";

    /**
     * Name of the node of the hierarchy of {@link #nodesWithTransforms()} that has a matrix.
     */
    private static final String MATRIX_NAME = "matrix";

    /**
     * Name of the node of the hierarchy of {@link #nodesWithTransforms()} that is not reached.
     */
    private static final String UNREACHED_NAME = "unreached";

    /**
     * Position in the scene of the last reached node of {@link #nodesWithTransforms()}.
     */
    private static final int LAST_REACHED_NODE = 3;

    /**
     * Zero with a negative sign.
     */
    private static final double NEGATIVE_ZERO = -0.0;

    /**
     * Checks that with no nodes every primitive of every mesh is returned once.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenNoNodes_returnsEveryMeshPrimitiveOnce() throws GeometryDataException {
        final var result = GLTFScene.flatten(List.of(), List.of(new GLTFScene.Mesh(MESH_NAME, 2),
                new GLTFScene.Mesh(null, 1)), List.of(), GLTFScene.NONE);

        assertEquals(NO_NODES_INSTANCES, result.size());
        assertEquals(0, result.get(0).mesh());
        assertEquals(1, result.get(1).primitive());
        assertEquals(1, result.get(2).mesh());
        assertEquals(MESH_NAME, result.get(0).name());
        assertNull(result.get(2).name());
        assertArrayEquals(IDENTITY, result.get(2).matrix(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a hierarchy accumulates the transforms of its ancestors and that the name falls back to the mesh.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenHierarchy_composesTransformsAndNames() throws GeometryDataException {
        final var nodes = List.of(
                node(NODE_NAME, GLTFScene.NONE, new int[]{1}, null, TRANSLATION_X, null, null),
                node(null, 0, new int[0], null, TRANSLATION_Y, null, null));

        final var result = GLTFScene.flatten(nodes, List.of(new GLTFScene.Mesh(MESH_NAME, 1)),
                List.of(new int[]{0}), GLTFScene.NONE);

        assertEquals(1, result.size());
        assertEquals(MESH_NAME, result.getFirst().name());
        assertEquals(1, result.getFirst().node());
        assertArrayEquals(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 1, 2, 0, 1},
                result.getFirst().matrix(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that the node name has priority over the mesh name.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenNodeHasName_usesNodeName() throws GeometryDataException {
        final var result = GLTFScene.flatten(List.of(node(NODE_NAME, 0, new int[0], null, null, null, null)),
                List.of(new GLTFScene.Mesh(MESH_NAME, 1)), List.of(), GLTFScene.NONE);

        assertEquals(NODE_NAME, result.getFirst().name());
    }

    /**
     * Checks that a mesh used by two nodes is instanced twice and that order is depth-first.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenInstancedMesh_returnsOneInstancePerNodeInDepthFirstOrder() throws GeometryDataException {
        final var nodes = List.of(
                node("a", 0, new int[]{1, 2}, null, null, null, null),
                node("b", 0, new int[]{3}, null, TRANSLATION_X, null, null),
                node("c", 0, new int[0], null, TRANSLATION_Y, null, null),
                node("d", 0, new int[0], null, TRANSLATION_Y, null, null));

        final var result = GLTFScene.flatten(nodes, List.of(new GLTFScene.Mesh(MESH_NAME, 2)),
                List.of(new int[]{0}), GLTFScene.NONE);

        final var names = new ArrayList<String>();
        for (final var instance : result) {
            names.add(instance.name() + instance.primitive());
        }
        assertEquals(List.of("a0", "a1", "b0", "b1", "d0", "d1", "c0", "c1"), names);
        assertEquals(NODE_D, result.get(FIRST_INSTANCE_OF_D).node());
        assertEquals(1.0, result.get(FIRST_INSTANCE_OF_D).matrix()[12], ABSOLUTE_ERROR);
        assertEquals(2.0, result.get(FIRST_INSTANCE_OF_D).matrix()[13], ABSOLUTE_ERROR);
    }

    /**
     * Checks that the default scene is selected when it is given.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenDefaultSceneGiven_usesIt() throws GeometryDataException {
        final var nodes = List.of(node("a", 0, new int[0], null, null, null, null),
                node("b", 0, new int[0], null, null, null, null));

        final var result = GLTFScene.flatten(nodes, List.of(new GLTFScene.Mesh(null, 1)),
                List.of(new int[]{0}, new int[]{1}), 1);

        assertEquals(1, result.size());
        assertEquals("b", result.getFirst().name());
    }

    /**
     * Checks that the first scene is used when there is no default one.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenNoDefaultScene_usesFirstScene() throws GeometryDataException {
        final var nodes = List.of(node("a", 0, new int[0], null, null, null, null),
                node("b", 0, new int[0], null, null, null, null));

        final var result = GLTFScene.flatten(nodes, List.of(new GLTFScene.Mesh(null, 1)),
                List.of(new int[]{1}, new int[]{0}), GLTFScene.NONE);

        assertEquals("b", result.getFirst().name());
    }

    /**
     * Checks that without scenes the nodes that are not children are the roots.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenNoScenes_usesNodesWithoutParent() throws GeometryDataException {
        final var nodes = List.of(node("a", 0, new int[0], null, null, null, null),
                node("b", 0, new int[]{0}, null, null, null, null));

        final var result = GLTFScene.flatten(nodes, List.of(new GLTFScene.Mesh(null, 1)), List.of(),
                GLTFScene.NONE);

        assertEquals(2, result.size());
        assertEquals("b", result.get(0).name());
        assertEquals("a", result.get(1).name());
    }

    /**
     * Checks that a default scene out of range is an error.
     */
    @Test
    void flatten_whenSceneOutOfRange_throwsGeometryDataException() {
        final var nodes = List.of(node("a", 0, new int[0], null, null, null, null));
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.of(new int[]{0});

        assertThrows(GeometryDataException.class, () -> GLTFScene.flatten(nodes, meshes, scenes, 1));
    }

    /**
     * Checks that a node reached twice is an error.
     */
    @Test
    void flatten_whenNodeReachedTwice_throwsGeometryDataException() {
        final var nodes = List.of(node("a", 0, new int[]{1, 1}, null, null, null, null),
                node("b", 0, new int[0], null, null, null, null));
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.of(new int[]{0});

        assertThrows(GeometryDataException.class, () -> GLTFScene.flatten(nodes, meshes, scenes, GLTFScene.NONE));
    }

    /**
     * Checks that a cycle is an error.
     */
    @Test
    void flatten_whenCycle_throwsGeometryDataException() {
        final var nodes = List.of(node("a", 0, new int[]{1}, null, null, null, null),
                node("b", 0, new int[]{0}, null, null, null, null));
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.of(new int[]{0});

        assertThrows(GeometryDataException.class, () -> GLTFScene.flatten(nodes, meshes, scenes, GLTFScene.NONE));
    }

    /**
     * Checks that a cycle without scenes, hence without roots, is an error.
     */
    @Test
    void flatten_whenCycleAndNoScenes_throwsGeometryDataException() {
        final var nodes = List.of(node("a", 0, new int[]{1}, null, null, null, null),
                node("b", 0, new int[]{0}, null, null, null, null));
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.<int[]>of();

        assertThrows(GeometryDataException.class, () -> GLTFScene.flatten(nodes, meshes, scenes, GLTFScene.NONE));
    }

    /**
     * Checks that a child that does not exist is an error.
     */
    @Test
    void flatten_whenChildOutOfRange_throwsGeometryDataException() {
        final var nodes = List.of(node("a", 0, new int[]{5}, null, null, null, null));
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.of(new int[]{0});

        assertThrows(GeometryDataException.class, () -> GLTFScene.flatten(nodes, meshes, scenes, GLTFScene.NONE));
    }

    /**
     * Checks that a mesh that does not exist is an error.
     */
    @Test
    void flatten_whenMeshOutOfRange_throwsGeometryDataException() {
        final var nodes = List.of(node("a", 3, new int[0], null, null, null, null));
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.of(new int[]{0});

        assertThrows(GeometryDataException.class, () -> GLTFScene.flatten(nodes, meshes, scenes, GLTFScene.NONE));
    }

    /**
     * Checks that a very deep chain does not overflow the stack and accumulates every translation.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void flatten_whenLongChain_doesNotOverflowStack() throws GeometryDataException {
        final var nodes = new ArrayList<GLTFScene.Node>();
        for (var i = 0; i < CHAIN_DEPTH; i++) {
            final var children = i < CHAIN_DEPTH - 1 ? new int[]{i + 1} : new int[0];
            nodes.add(node(null, i == CHAIN_DEPTH - 1 ? 0 : GLTFScene.NONE, children, null, TRANSLATION_X, null,
                    null));
        }

        final var result = GLTFScene.flatten(nodes, List.of(new GLTFScene.Mesh(MESH_NAME, 1)),
                List.of(new int[]{0}), GLTFScene.NONE);

        assertEquals(1, result.size());
        assertEquals(CHAIN_DEPTH, result.getFirst().matrix()[12], ABSOLUTE_ERROR);
    }

    /**
     * Checks the composition of translation, rotation and scale as {@code T * R * S}.
     */
    @Test
    void localMatrix_whenTranslationRotationScale_composesInOrder() {
        // 90 degrees around z: x -> y
        final var node = node(null, GLTFScene.NONE, new int[0], null, TRANSLATION_X,
                new double[]{0, 0, HALF_SQRT, HALF_SQRT}, new double[]{2, 3, 4});

        final var m = GLTFScene.localMatrix(node);

        assertArrayEquals(new double[]{0, 2, 0, 0, -3, 0, 0, 0, 0, 0, 4, 0, 1, 0, 0, 1}, m, ABSOLUTE_ERROR);
    }

    /**
     * Checks that a non unit quaternion is normalised.
     */
    @Test
    void localMatrix_whenNonUnitQuaternion_normalisesIt() {
        final var node = node(null, GLTFScene.NONE, new int[0], null, null, new double[]{0, 0, 2, 2}, null);

        final var m = GLTFScene.localMatrix(node);

        assertEquals(0.0, m[0], ABSOLUTE_ERROR);
        assertEquals(1.0, m[1], ABSOLUTE_ERROR);
        assertEquals(-1.0, m[4], ABSOLUTE_ERROR);
        assertEquals(0.0, m[5], ABSOLUTE_ERROR);
        assertEquals(1.0, m[10], ABSOLUTE_ERROR);
    }

    /**
     * Checks that a zero quaternion means no rotation.
     */
    @Test
    void localMatrix_whenZeroQuaternion_returnsNoRotation() {
        final var node = node(null, GLTFScene.NONE, new int[0], null, null, new double[QUATERNION_LENGTH], null);

        assertArrayEquals(IDENTITY, GLTFScene.localMatrix(node), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a node with no transform has the identity matrix.
     */
    @Test
    void localMatrix_whenNoTransform_returnsIdentity() {
        final var node = node(null, GLTFScene.NONE, new int[0], null, null, null, null);

        assertArrayEquals(IDENTITY, GLTFScene.localMatrix(node), ABSOLUTE_ERROR);
    }

    /**
     * Checks that an explicit matrix is used as is.
     */
    @Test
    void localMatrix_whenMatrixGiven_returnsIt() {
        final var matrix = new double[]{1, 0, 0, 0, 0, 2, 0, 0, 0, 0, 3, 0, 4, 5, 6, 1};
        final var node = node(null, GLTFScene.NONE, new int[0], matrix, TRANSLATION_Y, null, null);

        assertArrayEquals(matrix, GLTFScene.localMatrix(node), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a matrix of wrong length is rejected.
     */
    @Test
    void node_whenMatrixHasWrongLength_throwsIllegalArgumentException() {
        final var children = new int[0];
        final var matrix = new double[WRONG_LENGTH];

        assertThrows(IllegalArgumentException.class,
                () -> new GLTFScene.Node(null, GLTFScene.NONE, children, matrix, null, null, null));
    }

    /**
     * Checks that a quaternion of wrong length is rejected.
     */
    @Test
    void node_whenRotationHasWrongLength_throwsIllegalArgumentException() {
        final var children = new int[0];
        final var rotation = new double[WRONG_LENGTH];

        assertThrows(IllegalArgumentException.class,
                () -> new GLTFScene.Node(null, GLTFScene.NONE, children, null, null, rotation, null));
    }

    /**
     * Checks that the identity has no transformation.
     *
     * @throws Exception never happens.
     */
    @Test
    void transformOf_whenMatrixIsIdentity_returnsNull() throws Exception {
        assertNull(GLTFScene.transformOf(IDENTITY));
    }

    /**
     * Checks that the values of the matrix are those of the transformation.
     *
     * @throws Exception never happens.
     */
    @Test
    void transformOf_whenMatrixIsNotIdentity_returnsTransformation() throws Exception {
        final var matrix = IDENTITY.clone();
        matrix[0] = 2.0;

        final var transform = GLTFScene.transformOf(matrix);

        // transformations are homogeneous, so values are compared up to scale
        final var result = transform.asMatrix().toArray(true);
        final var scale = result[result.length - 1];
        for (var i = 0; i < result.length; i++) {
            assertEquals(matrix[i], result[i] / scale, ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks that the scene has the reached nodes in depth-first order, with names, parents and the mapping.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void hierarchy_whenNodes_returnsReachedNodesInDepthFirstOrder() throws GeometryDataException {
        final var result = GLTFScene.hierarchy(nodesWithTransforms(), List.of(new GLTFScene.Mesh(MESH_NAME, 2)),
                List.of(new int[]{1}), GLTFScene.NONE);

        final var scene = result.scene();
        assertEquals(REACHED_NODES, scene.getNodeCount());
        assertEquals(Arrays.asList(ROOT_NAME, MATRIX_NAME, null, ""),
                scene.getNodes().stream().map(SceneNode::getName).toList());
        assertArrayEquals(new int[]{GLTFScene.NONE, 0, 1, 2, 3}, result.sceneNodes());
        assertNull(scene.getNode(0).getParent());
        assertEquals(scene.getNode(0), scene.getNode(1).getParent());
        assertEquals(scene.getNode(1), scene.getNode(2).getParent());
        assertEquals(scene.getNode(0), scene.getNode(LAST_REACHED_NODE).getParent());
    }

    /**
     * Checks that a node with a matrix keeps it, and that the other ones have translation, rotation and scale with the
     * scalar part of the quaternion first.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void hierarchy_whenNodes_returnsTransformsOfEachKind() throws GeometryDataException {
        final var nodes = nodesWithTransforms();
        final var scene = GLTFScene.hierarchy(nodes, List.of(new GLTFScene.Mesh(MESH_NAME, 1)),
                List.of(new int[]{1}), GLTFScene.NONE).scene();

        final var root = scene.getNode(0).getLocalTransform();
        assertEquals(NodeTransform.Type.TRANSLATION_ROTATION_SCALE, root.getType());
        assertArrayEquals(TRANSLATION_X, root.getTranslation(), TIGHT_ERROR);
        assertArrayEquals(new double[]{HALF_SQRT, 0.0, 0.0, HALF_SQRT}, root.getRotation(), TIGHT_ERROR);
        assertArrayEquals(new double[]{2.0, 3.0, 4.0}, root.getScale(), TIGHT_ERROR);
        final var matrixTransform = scene.getNode(1).getLocalTransform();
        assertEquals(NodeTransform.Type.MATRIX, matrixTransform.getType());
        final var matrix = new double[MATRIX_LENGTH];
        matrixTransform.getMatrix(matrix, 0);
        assertArrayEquals(nodes.get(2).matrix(), matrix);
    }

    /**
     * Checks that a quaternion that cannot be normalised gives no rotation in the scene.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void hierarchy_whenQuaternionIsZeroOrNotFinite_returnsNoRotation() throws GeometryDataException {
        final var nodes = List.of(
                node(null, GLTFScene.NONE, new int[0], null, null, new double[QUATERNION_LENGTH], null),
                node(null, GLTFScene.NONE, new int[0], null, null, new double[]{Double.NaN, 0, 0, 1}, null));

        final var scene = GLTFScene.hierarchy(nodes, List.of(), List.of(), GLTFScene.NONE).scene();

        final var identityRotation = new double[]{1.0, 0.0, 0.0, 0.0};
        assertArrayEquals(identityRotation, scene.getNode(0).getLocalTransform().getRotation());
        assertArrayEquals(identityRotation, scene.getNode(1).getLocalTransform().getRotation());
    }

    /**
     * Checks that the nodes of the instances and their order are those of the scene, and that the rest pose gives the
     * matrices of the instances.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void hierarchy_whenRestPose_givesTheMatricesOfFlatten() throws GeometryDataException {
        final var nodes = nodesWithTransforms();
        final var meshes = List.of(new GLTFScene.Mesh(MESH_NAME, 1));
        final var scenes = List.of(new int[]{1});

        final var instances = GLTFScene.flatten(nodes, meshes, scenes, GLTFScene.NONE);
        final var result = GLTFScene.hierarchy(nodes, meshes, scenes, GLTFScene.NONE);

        final var pose = new ScenePose(result.scene());
        final var actual = new float[MATRIX_LENGTH];
        final var expected = new float[MATRIX_LENGTH];
        assertEquals(REACHED_NODES, instances.size());
        for (var i = 0; i < instances.size(); i++) {
            final var instance = instances.get(i);
            final var index = result.sceneNodes()[instance.node()];
            assertEquals(i, index);
            pose.getGlobalMatrix(index, actual, 0);
            for (var j = 0; j < MATRIX_LENGTH; j++) {
                expected[j] = (float) instance.matrix()[j];
            }
            assertArrayEquals(expected, actual);
        }
    }

    /**
     * Checks that without nodes the scene has a root for each mesh.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void hierarchy_whenNoNodes_returnsOneRootPerMesh() throws GeometryDataException {
        final var result = GLTFScene.hierarchy(List.of(), List.of(new GLTFScene.Mesh(MESH_NAME, 2),
                new GLTFScene.Mesh(null, 1)), List.of(), GLTFScene.NONE);

        final var scene = result.scene();
        assertEquals(2, scene.getRootNodes().size());
        assertEquals(MESH_NAME, scene.getNode(0).getName());
        assertNull(scene.getNode(1).getName());
        assertArrayEquals(new int[]{0, 1}, result.sceneNodes());
        final var matrix = new double[MATRIX_LENGTH];
        scene.getNode(1).getLocalTransform().getMatrix(matrix, 0);
        assertArrayEquals(IDENTITY, matrix);
    }

    /**
     * Checks that the errors of the hierarchy are those of the flattened scene.
     */
    @Test
    void hierarchy_whenHierarchyIsInvalid_throwsTheSameErrorAsFlatten() {
        final var meshes = List.of(new GLTFScene.Mesh(null, 1));
        final var scenes = List.of(new int[]{0});
        final var cycle = List.of(node("a", 0, new int[]{1}, null, null, null, null),
                node("b", 0, new int[]{0}, null, null, null, null));
        final var missingChild = List.of(node("a", 0, new int[]{5}, null, null, null, null));
        final var missingMesh = List.of(node("a", 3, new int[0], null, null, null, null));

        assertSameError(cycle, meshes, scenes, GLTFScene.NONE);
        assertSameError(cycle, meshes, List.of(), GLTFScene.NONE);
        assertSameError(cycle, meshes, scenes, 1);
        assertSameError(missingChild, meshes, scenes, GLTFScene.NONE);
        assertSameError(missingMesh, meshes, scenes, GLTFScene.NONE);
    }

    /**
     * Checks that the returned indices cannot be changed from outside.
     */
    @Test
    void hierarchyConstructor_whenArrayChanges_keepsItsIndices() {
        final var sceneNodes = new int[]{1};

        final var result = new GLTFScene.Hierarchy(new Scene.Builder().build(), sceneNodes);
        sceneNodes[0] = 0;

        assertArrayEquals(new int[]{1}, result.sceneNodes());
    }

    /**
     * Checks that the product is that of {@link Matrix}.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void multiply_whenRandomMatrices_matchesMatrixProduct() throws AlgebraException {
        final var randomizer = new UniformRandomizer(new Random(SEED));

        for (var t = 0; t < TIMES; t++) {
            final var a = random(randomizer, MATRIX_LENGTH);
            final var b = random(randomizer, MATRIX_LENGTH);
            final var ma = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            ma.fromArray(a, true);
            final var mb = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            mb.fromArray(b, true);

            assertArrayEquals(ma.multiplyAndReturnNew(mb).toArray(true), GLTFScene.multiply(a, b), TIGHT_ERROR);
        }
    }

    /**
     * Checks that a product whose terms are all negative zeros is a positive zero.
     */
    @Test
    void multiply_whenTermsAreNegativeZeros_returnsPositiveZeros() {
        final var negativeZeros = new double[MATRIX_LENGTH];
        Arrays.fill(negativeZeros, NEGATIVE_ZERO);
        final var ones = new double[MATRIX_LENGTH];
        Arrays.fill(ones, 1.0);

        assertArrayEquals(new double[MATRIX_LENGTH], GLTFScene.multiply(negativeZeros, ones));
    }

    /**
     * Checks that the local matrix is {@code T * R * S} with the rotation of {@link Quaternion}.
     */
    @Test
    void localMatrix_whenRandomValues_matchesQuaternionRotation() {
        final var randomizer = new UniformRandomizer(new Random(SEED));

        for (var t = 0; t < TIMES; t++) {
            final var translation = random(randomizer, TRANSLATION_X.length);
            final var rotation = random(randomizer, QUATERNION_LENGTH);
            final var scale = random(randomizer, TRANSLATION_X.length);
            final var quaternion = new Quaternion(rotation[3], rotation[0], rotation[1], rotation[2]);
            quaternion.normalize();
            final var r = quaternion.asInhomogeneousMatrix();
            final var expected = IDENTITY.clone();
            for (var column = 0; column < scale.length; column++) {
                for (var row = 0; row < scale.length; row++) {
                    expected[column * MATRIX_SIZE + row] = r.getElementAt(row, column) * scale[column];
                }
                expected[scale.length * MATRIX_SIZE + column] = translation[column];
            }

            final var result = GLTFScene.localMatrix(
                    node(null, GLTFScene.NONE, new int[0], null, translation, rotation, scale));

            assertArrayEquals(expected, result, TIGHT_ERROR);
        }
    }

    /**
     * Checks that a hierarchy with animations keeps its nodes and positions.
     *
     * @throws GeometryDataException if the hierarchy is not valid.
     */
    @Test
    void withAnimations_whenAnimationsAreGiven_keepsNodesAndAddsThem() throws GeometryDataException {
        final var hierarchy = GLTFScene.hierarchy(
                nodesWithTransforms(), List.of(new GLTFScene.Mesh(null, 1)), List.of(new int[]{1}), 0);
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.TRANSLATION, new double[]{0.0}, TRANSLATION_X)));

        final var result = hierarchy.withAnimations(List.of(animation));

        assertEquals(List.of(animation), result.scene().getAnimations());
        assertArrayEquals(hierarchy.sceneNodes(), result.sceneNodes());
        final var expected = hierarchy.scene();
        assertEquals(expected.getNodeCount(), result.scene().getNodeCount());
        for (var i = 0; i < expected.getNodeCount(); i++) {
            final var node = result.scene().getNode(i);
            assertEquals(expected.getNode(i).getName(), node.getName());
            assertSame(expected.getNode(i).getLocalTransform(), node.getLocalTransform());
            final var parent = expected.getNode(i).getParent();
            assertEquals(parent == null ? Scene.NO_PARENT : parent.getIndex(),
                    node.getParent() == null ? Scene.NO_PARENT : node.getParent().getIndex());
        }
    }

    /**
     * Checks that attributes go to the node of the scene that corresponds to each node of the document when both have
     * a different order, and that cameras and materials keep their order.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withContents_whenNodeOrderDiffersFromDocument_mapsAttributesThroughSceneNodes()
            throws GeometryDataException {
        final var materials = List.of(new Material(), new Material());

        final var result = reversedHierarchy().withContents(CAMERAS, List.of(
                new GLTFDocument.NodeAttributes(SECOND_CAMERA, false),
                new GLTFDocument.NodeAttributes(Scene.NO_CAMERA, true),
                new GLTFDocument.NodeAttributes(0, true)), materials);

        final var scene = result.scene();
        assertEquals(CAMERAS, scene.getCameras());
        assertEquals(materials.size(), scene.getMaterials().size());
        assertSame(materials.get(0), scene.getMaterials().get(0));
        assertSame(materials.get(1), scene.getMaterials().get(1));
        assertEquals(0, scene.getNode(0).getCameraIndex());
        assertTrue(scene.getNode(0).isVisible());
        assertEquals(SECOND_CAMERA, scene.getNode(1).getCameraIndex());
        assertFalse(scene.getNode(1).isVisible());
        assertArrayEquals(new int[]{1, GLTFScene.NONE, 0}, result.sceneNodes());
    }

    /**
     * Checks that the attributes of nodes that are not reached are ignored.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withContents_whenNodeIsNotReached_ignoresItsAttributes() throws GeometryDataException {
        final var result = reversedHierarchy().withContents(CAMERAS, List.of(
                new GLTFDocument.NodeAttributes(Scene.NO_CAMERA, true),
                new GLTFDocument.NodeAttributes(SECOND_CAMERA, false),
                new GLTFDocument.NodeAttributes(Scene.NO_CAMERA, true)), List.of());

        for (final var node : result.scene().getNodes()) {
            assertEquals(Scene.NO_CAMERA, node.getCameraIndex());
            assertTrue(node.isVisible());
        }
    }

    /**
     * Checks that without nodes there are no attributes, but cameras and materials are added.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withContents_whenNoNodes_addsCamerasAndMaterials() throws GeometryDataException {
        final var hierarchy = GLTFScene.hierarchy(List.of(), List.of(new GLTFScene.Mesh(MESH_NAME, 1)), List.of(),
                GLTFScene.NONE);
        final var material = new Material();

        final var result = hierarchy.withContents(CAMERAS, List.of(), List.of(material));

        assertEquals(CAMERAS, result.scene().getCameras());
        assertEquals(0, result.scene().getMaterialIndex(material));
        assertEquals(1, result.scene().getNodeCount());
        assertEquals(Scene.NO_CAMERA, result.scene().getNode(0).getCameraIndex());
        assertTrue(result.scene().getNode(0).isVisible());
    }

    /**
     * Checks that adding contents keeps the animations.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withContents_whenSceneHasAnimations_keepsThem() throws GeometryDataException {
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.TRANSLATION, new double[]{0.0}, TRANSLATION_X)));

        final var result = reversedHierarchy().withAnimations(List.of(animation))
                .withContents(CAMERAS, List.of(), List.of());

        assertEquals(List.of(animation), result.scene().getAnimations());
    }

    /**
     * Checks that adding animations of cameras and materials after the contents loses nothing.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withAnimations_whenSceneHasContents_losesNothing() throws GeometryDataException {
        final var material = new Material();
        final var hierarchy = reversedHierarchy().withContents(CAMERAS, List.of(
                new GLTFDocument.NodeAttributes(SECOND_CAMERA, false),
                new GLTFDocument.NodeAttributes(Scene.NO_CAMERA, true),
                new GLTFDocument.NodeAttributes(0, true)), List.of(material));
        final var animation = new Animation(ROOT_NAME, List.of(
                AnimationChannel.step(0, AnimationChannel.Property.BASE_COLOR, new double[]{0.0},
                        new double[]{1.0, 1.0, 1.0, 1.0}),
                AnimationChannel.step(SECOND_CAMERA, AnimationChannel.Property.HALF_WIDTH, new double[]{0.0},
                        new double[]{1.0})));

        final var result = hierarchy.withAnimations(List.of(animation));

        final var scene = result.scene();
        assertEquals(List.of(animation), scene.getAnimations());
        assertEquals(CAMERAS, scene.getCameras());
        assertEquals(0, scene.getMaterialIndex(material));
        assertEquals(0, scene.getNode(0).getCameraIndex());
        assertTrue(scene.getNode(0).isVisible());
        assertEquals(SECOND_CAMERA, scene.getNode(1).getCameraIndex());
        assertFalse(scene.getNode(1).isVisible());
        assertArrayEquals(hierarchy.sceneNodes(), result.sceneNodes());
    }

    /**
     * Checks that skins are added to the scene, ignoring null ones, and replace the ones it had.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withSkins_whenSkinsAreGiven_replacesThemIgnoringNulls() throws GeometryDataException {
        final var first = new SceneSkin(MESH_NAME, new int[]{1}, null, 0);
        final var second = new SceneSkin(ROOT_NAME, new int[]{0, 1}, null, SceneSkin.NO_SKELETON_ROOT);
        final var hierarchy = reversedHierarchy().withSkins(List.of(first));

        final var result = hierarchy.withSkins(Arrays.asList(null, second, null));

        assertEquals(List.of(first), hierarchy.scene().getSkins());
        assertEquals(List.of(second), result.scene().getSkins());
        assertArrayEquals(hierarchy.sceneNodes(), result.sceneNodes());
        assertEquals(hierarchy.scene().getNodeCount(), result.scene().getNodeCount());
    }

    /**
     * Checks that a skin with a joint that the scene does not have is rejected.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withSkins_whenJointIsNotInScene_throwsIllegalArgumentException() throws GeometryDataException {
        final var hierarchy = reversedHierarchy();
        final var skins = List.of(new SceneSkin(null, new int[]{2}, null, SceneSkin.NO_SKELETON_ROOT));

        assertThrows(IllegalArgumentException.class, () -> hierarchy.withSkins(skins));
    }

    /**
     * Checks that contents and animations added before the skins are kept.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withSkins_whenSceneHasContentsAndAnimations_keepsThem() throws GeometryDataException {
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.TRANSLATION, new double[]{0.0}, TRANSLATION_X)));
        final var material = new Material();
        final var skin = new SceneSkin(null, new int[]{1}, null, 0);

        final var result = reversedHierarchy().withContents(CAMERAS, List.of(
                        new GLTFDocument.NodeAttributes(SECOND_CAMERA, false),
                        new GLTFDocument.NodeAttributes(Scene.NO_CAMERA, true),
                        new GLTFDocument.NodeAttributes(Scene.NO_CAMERA, true)), List.of(material))
                .withAnimations(List.of(animation))
                .withSkins(List.of(skin));

        final var scene = result.scene();
        assertEquals(List.of(skin), scene.getSkins());
        assertEquals(List.of(animation), scene.getAnimations());
        assertEquals(CAMERAS, scene.getCameras());
        assertEquals(0, scene.getMaterialIndex(material));
        assertEquals(SECOND_CAMERA, scene.getNode(1).getCameraIndex());
        assertFalse(scene.getNode(1).isVisible());
    }

    /**
     * Checks that skins added before the contents and the animations are kept.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withAnimations_whenSceneHasSkins_keepsThemAlsoAfterAddingContents() throws GeometryDataException {
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.TRANSLATION, new double[]{0.0}, TRANSLATION_X)));
        final var skin = new SceneSkin(null, new int[]{1}, null, 0);

        final var result = reversedHierarchy().withSkins(List.of(skin))
                .withContents(CAMERAS, List.of(), List.of())
                .withAnimations(List.of(animation));

        assertEquals(List.of(skin), result.scene().getSkins());
        assertEquals(List.of(animation), result.scene().getAnimations());
        assertEquals(CAMERAS, result.scene().getCameras());
    }

    /**
     * Checks that the weights of each node of the document go to its node of the scene, ignoring those of nodes that
     * are not reached, and that the rest of the scene is kept.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withMorphWeights_whenNodes_mapsWeightsThroughSceneNodes() throws GeometryDataException {
        final var hierarchy = reversedHierarchy();

        final var result = hierarchy.withMorphWeights(Arrays.asList(FIRST_WEIGHTS, UNREACHED_WEIGHTS, THIRD_WEIGHTS));

        final var scene = result.scene();
        assertEquals(hierarchy.scene().getNodeCount(), scene.getNodeCount());
        assertArrayEquals(THIRD_WEIGHTS, scene.getNode(0).getMorphWeights());
        assertArrayEquals(FIRST_WEIGHTS, scene.getNode(1).getMorphWeights());
        assertArrayEquals(hierarchy.sceneNodes(), result.sceneNodes());
        assertEquals(0, hierarchy.scene().getNode(0).getMorphTargetCount());
    }

    /**
     * Checks that a null element leaves its node without morph targets, replacing the weights it had.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withMorphWeights_whenElementIsNull_removesWeightsOfTheNode() throws GeometryDataException {
        final var hierarchy = reversedHierarchy()
                .withMorphWeights(Arrays.asList(FIRST_WEIGHTS, null, THIRD_WEIGHTS));

        final var result = hierarchy.withMorphWeights(Arrays.asList(FIRST_WEIGHTS, null, null));

        assertEquals(0, result.scene().getNode(0).getMorphTargetCount());
        assertArrayEquals(FIRST_WEIGHTS, result.scene().getNode(1).getMorphWeights());
    }

    /**
     * Checks that without nodes the weights are given by mesh.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withMorphWeights_whenNoNodes_setsWeightsByMesh() throws GeometryDataException {
        final var hierarchy = GLTFScene.hierarchy(List.of(),
                List.of(new GLTFScene.Mesh(MESH_NAME, 1), new GLTFScene.Mesh(ROOT_NAME, 1)), List.of(),
                GLTFScene.NONE);

        final var result = hierarchy.withMorphWeights(Arrays.asList(null, FIRST_WEIGHTS));

        assertEquals(0, result.scene().getNode(0).getMorphTargetCount());
        assertArrayEquals(FIRST_WEIGHTS, result.scene().getNode(1).getMorphWeights());
    }

    /**
     * Checks that adding contents, skins and animations, also of morph weights, keeps the weights.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withMorphWeights_whenContentsSkinsAndAnimationsAreAddedAfter_keepsWeights() throws GeometryDataException {
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.MORPH_WEIGHTS, new double[]{0.0}, THIRD_WEIGHTS)));
        final var skin = new SceneSkin(null, new int[]{1}, null, 0);

        final var result = reversedHierarchy()
                .withMorphWeights(Arrays.asList(FIRST_WEIGHTS, null, THIRD_WEIGHTS))
                .withContents(CAMERAS, List.of(), List.of())
                .withSkins(List.of(skin))
                .withAnimations(List.of(animation));

        final var scene = result.scene();
        assertArrayEquals(THIRD_WEIGHTS, scene.getNode(0).getMorphWeights());
        assertArrayEquals(FIRST_WEIGHTS, scene.getNode(1).getMorphWeights());
        assertEquals(List.of(skin), scene.getSkins());
        assertEquals(List.of(animation), scene.getAnimations());
        assertEquals(CAMERAS, scene.getCameras());
    }

    /**
     * Checks that setting the weights keeps the contents, skins and animations that the scene had.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withMorphWeights_whenSceneHasContentsSkinsAndAnimations_keepsThem() throws GeometryDataException {
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.TRANSLATION, new double[]{0.0}, TRANSLATION_X)));
        final var skin = new SceneSkin(null, new int[]{1}, null, 0);
        final var material = new Material();

        final var result = reversedHierarchy()
                .withContents(CAMERAS, List.of(), List.of(material))
                .withSkins(List.of(skin))
                .withAnimations(List.of(animation))
                .withMorphWeights(Arrays.asList(FIRST_WEIGHTS, null, null));

        final var scene = result.scene();
        assertArrayEquals(FIRST_WEIGHTS, scene.getNode(1).getMorphWeights());
        assertEquals(CAMERAS, scene.getCameras());
        assertEquals(0, scene.getMaterialIndex(material));
        assertEquals(List.of(skin), scene.getSkins());
        assertEquals(List.of(animation), scene.getAnimations());
    }

    /**
     * Checks that a number of weights different from the one an animation of the scene animates is rejected.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void withMorphWeights_whenAnimationHasAnotherCount_throwsIllegalArgumentException()
            throws GeometryDataException {
        final var animation = new Animation(ROOT_NAME, List.of(AnimationChannel.step(
                0, AnimationChannel.Property.MORPH_WEIGHTS, new double[]{0.0}, THIRD_WEIGHTS)));
        final var hierarchy = reversedHierarchy()
                .withMorphWeights(Arrays.asList(null, null, THIRD_WEIGHTS))
                .withAnimations(List.of(animation));
        final var weights = Arrays.asList(null, null, FIRST_WEIGHTS);

        assertThrows(IllegalArgumentException.class, () -> hierarchy.withMorphWeights(weights));
    }

    /**
     * Checks that the hierarchy and the flattened scene fail with the same message.
     *
     * @param nodes        nodes.
     * @param meshes       meshes.
     * @param scenes       scenes.
     * @param defaultScene default scene.
     */
    private static void assertSameError(
            final List<GLTFScene.Node> nodes, final List<GLTFScene.Mesh> meshes, final List<int[]> scenes,
            final int defaultScene) {
        final var expected = assertThrows(GeometryDataException.class,
                () -> GLTFScene.flatten(nodes, meshes, scenes, defaultScene));
        final var actual = assertThrows(GeometryDataException.class,
                () -> GLTFScene.hierarchy(nodes, meshes, scenes, defaultScene));

        assertEquals(expected.getMessage(), actual.getMessage());
    }

    /**
     * Creates a hierarchy whose root is the node 1, with a node with a matrix and a node that is not reached.
     *
     * @return nodes.
     */
    private static List<GLTFScene.Node> nodesWithTransforms() {
        final var matrix = new double[]{1, 0, 0, 0, 0, 2, 0, 0, 0.5, 0, 3, 0, 4, 5, 6, 1};
        return List.of(
                node(UNREACHED_NAME, 0, new int[0], null, null, null, null),
                node(ROOT_NAME, 0, new int[]{2, 4}, null, TRANSLATION_X, new double[]{0, 0, HALF_SQRT, HALF_SQRT},
                        new double[]{2, 3, 4}),
                node(MATRIX_NAME, 0, new int[]{3}, matrix, null, null, null),
                node(null, 0, new int[0], null, TRANSLATION_Y, new double[]{1, 2, 3, 4}, null),
                node("", 0, new int[0], null, TRANSLATION_Y, null, new double[]{-1, 1, 1}));
    }

    /**
     * Creates a hierarchy whose root is the last node of the document, whose only child is the first one, so that the
     * node 1 is not reached.
     *
     * @return hierarchy.
     * @throws GeometryDataException never happens.
     */
    private static GLTFScene.Hierarchy reversedHierarchy() throws GeometryDataException {
        final var nodes = List.of(
                node(MATRIX_NAME, GLTFScene.NONE, new int[0], null, null, null, null),
                node(UNREACHED_NAME, GLTFScene.NONE, new int[0], null, null, null, null),
                node(ROOT_NAME, GLTFScene.NONE, new int[]{0}, null, null, null, null));
        return GLTFScene.hierarchy(nodes, List.of(), List.of(new int[]{2}), GLTFScene.NONE);
    }

    /**
     * Creates random values.
     *
     * @param randomizer source of random values.
     * @param length     number of values.
     * @return values.
     */
    private static double[] random(final UniformRandomizer randomizer, final int length) {
        final var result = new double[length];
        for (var i = 0; i < length; i++) {
            result[i] = randomizer.nextDouble(MIN_VALUE, MAX_VALUE);
        }
        return result;
    }

    /**
     * Creates a node.
     *
     * @param name        name.
     * @param mesh        mesh index.
     * @param children    children.
     * @param matrix      matrix or null.
     * @param translation translation or null.
     * @param rotation    rotation or null.
     * @param scale       scale or null.
     * @return created node.
     */
    private static GLTFScene.Node node(
            final String name, final int mesh, final int[] children, final double[] matrix,
            final double[] translation, final double[] rotation, final double[] scale) {
        return new GLTFScene.Node(name, mesh, children, matrix, translation, rotation, scale);
    }
}
