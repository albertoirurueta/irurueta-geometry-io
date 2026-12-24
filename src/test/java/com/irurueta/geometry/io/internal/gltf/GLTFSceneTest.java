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

import com.irurueta.geometry.io.GeometryDataException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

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
