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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.threemf.ThreeMFScene;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * Flattens the node hierarchy of a glTF 2.0 asset into a list of mesh primitive instances, each one with its
 * global (world) matrix.
 * <p>
 * This class is independent of the JSON document: it works on the small input description of its nested records
 * ({@link Node}, {@link Mesh}), which {@code GLTFDocument} adapts from the parsed JSON. Only the fields needed to
 * flatten the hierarchy are described.
 * <p>
 * The traversal is iterative (an explicit stack), so the depth of the hierarchy is not limited by the call stack.
 * Instances are returned in depth-first pre-order, following the order of the root nodes and of the children of each
 * node, and, for a node, the order of the primitives of its mesh.
 * <p>
 * Matrices are 16 values in column-major order, as in glTF. {@link Quaternion} of irurueta-geometry converts the
 * rotation of a node (it is normalised first, because glTF requires unit quaternions but files in the wild may not
 * have them) and {@link Matrix} of irurueta-algebra multiplies the 4x4 matrices. Nothing equivalent is written
 * locally except the composition of translation, rotation and scale, which irurueta does not provide for a
 * column-major 4x4 array.
 */
public final class GLTFScene {

    /**
     * Value of a node without mesh, or of an absent default scene.
     */
    static final int NONE = -1;

    /**
     * Start of the messages about a node.
     */
    private static final String NODE = "Node ";

    /**
     * End of the messages about a missing element.
     */
    private static final String DOES_NOT_EXIST = " does not exist";

    /**
     * Number of values of a 4x4 matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Size of a side of a 4x4 matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Size of a side of a rotation matrix.
     */
    private static final int ROTATION_SIZE = 3;

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Position of the {@code w} component in a glTF quaternion, which is stored as x, y, z, w.
     */
    private static final int W = 3;

    /**
     * Not instantiable.
     */
    private GLTFScene() {
    }

    /**
     * Flattens the default scene.
     * <p>
     * The scene used is {@code defaultScene} when it is not {@link #NONE}, otherwise the first one. If there are no
     * scenes, the nodes that are not a child of any other node are the roots. If there are no nodes, every
     * primitive of every mesh is returned once with the identity matrix.
     *
     * @param nodes        nodes of the asset.
     * @param meshes       meshes of the asset.
     * @param scenes       root nodes of each scene.
     * @param defaultScene index of the default scene or {@link #NONE}.
     * @return instances in depth-first order.
     * @throws GeometryDataException if an index is out of range, a node is reached more than once (which includes any
     *                         cycle) or there are nodes but no root.
     */
    public static List<Instance> flatten(
            final List<Node> nodes, final List<Mesh> meshes, final List<int[]> scenes, final int defaultScene)
            throws GeometryDataException {
        final var result = new ArrayList<Instance>();
        if (nodes.isEmpty()) {
            for (var m = 0; m < meshes.size(); m++) {
                addInstances(result, meshes, m, null, identity(), m);
            }
            return result;
        }

        final var roots = rootsOf(nodes, scenes, defaultScene);
        final var visited = new boolean[nodes.size()];
        // stack of pending nodes; the parent matrix is kept next to each node
        final var pendingNodes = new ArrayDeque<Integer>();
        final var pendingMatrices = new ArrayDeque<double[]>();
        final var identity = identity();
        for (var i = roots.length - 1; i >= 0; i--) {
            reach(roots[i], nodes.size(), visited);
            pendingNodes.push(roots[i]);
            pendingMatrices.push(identity);
        }

        while (!pendingNodes.isEmpty()) {
            final var index = pendingNodes.pop();
            final var parent = pendingMatrices.pop();
            final var node = nodes.get(index);
            final var global = multiply(parent, localMatrix(node));
            if (node.mesh() != NONE) {
                if (node.mesh() < 0 || node.mesh() >= meshes.size()) {
                    throw new GeometryDataException(NODE + index + " refers to a missing mesh " + node.mesh());
                }
                addInstances(result, meshes, node.mesh(), node.name(), global, index);
            }
            final var children = node.children();
            for (var i = children.length - 1; i >= 0; i--) {
                reach(children[i], nodes.size(), visited);
                pendingNodes.push(children[i]);
                pendingMatrices.push(global);
            }
        }
        return result;
    }

    /**
     * Multiplies two 4x4 column-major matrices. It is shared with {@link ThreeMFScene}.
     *
     * @param a left matrix.
     * @param b right matrix.
     * @return {@code a * b} in column-major order.
     */
    public static double[] multiply(final double[] a, final double[] b) {
        try {
            final var ma = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            ma.fromArray(a, true);
            final var mb = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            mb.fromArray(b, true);
            return ma.multiplyAndReturnNew(mb).toArray(true);
        } catch (final WrongSizeException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Creates the transformation of a global matrix. Used by the loaders of formats with node hierarchies.
     *
     * @param matrix 16 values in column-major order.
     * @return transformation, or null if the matrix is the identity.
     * @throws GeometryDataException if the matrix cannot be a transformation.
     */
    public static ProjectiveTransformation3D transformOf(final double[] matrix) throws GeometryDataException {
        var identity = true;
        for (var i = 0; i < MATRIX_LENGTH && identity; i++) {
            identity = matrix[i] == (i % (MATRIX_SIZE + 1) == 0 ? 1.0 : 0.0);
        }
        if (identity) {
            return null;
        }
        try {
            final var result = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            result.fromArray(matrix, true);
            return new ProjectiveTransformation3D(result);
        } catch (final WrongSizeException | IllegalArgumentException e) {
            throw new GeometryDataException("The matrix is not a transformation", e);
        }
    }

    /**
     * Computes the local matrix of a node, either from its {@code matrix} or from its translation, rotation and
     * scale (applied in that order: {@code T * R * S}).
     *
     * @param node node to be converted.
     * @return local matrix in column-major order.
     */
    static double[] localMatrix(final Node node) {
        if (node.matrix() != null) {
            return node.matrix().clone();
        }
        final var t = node.translation();
        final var s = node.scale();
        final var q = node.rotation();
        final var result = identity();
        final var rotation = rotationMatrix(q);
        for (var column = 0; column < ROTATION_SIZE; column++) {
            final var factor = s != null ? s[column] : 1.0;
            for (var row = 0; row < ROTATION_SIZE; row++) {
                result[column * MATRIX_SIZE + row] = rotation.getElementAt(row, column) * factor;
            }
        }
        if (t != null) {
            for (var row = 0; row < VECTOR_LENGTH; row++) {
                result[ROTATION_SIZE * MATRIX_SIZE + row] = t[row];
            }
        }
        return result;
    }

    /**
     * Gets the root nodes to be flattened.
     *
     * @param nodes        nodes of the asset (not empty).
     * @param scenes       root nodes of each scene.
     * @param defaultScene index of the default scene or {@link #NONE}.
     * @return root nodes.
     * @throws GeometryDataException if the scene is out of range, or there are no roots.
     */
    private static int[] rootsOf(final List<Node> nodes, final List<int[]> scenes, final int defaultScene)
            throws GeometryDataException {
        if (!scenes.isEmpty()) {
            final var index = defaultScene == NONE ? 0 : defaultScene;
            if (index < 0 || index >= scenes.size()) {
                throw new GeometryDataException("Scene " + defaultScene + DOES_NOT_EXIST);
            }
            return scenes.get(index);
        }

        final var isChild = new boolean[nodes.size()];
        for (final var node : nodes) {
            for (final var child : node.children()) {
                if (child >= 0 && child < isChild.length) {
                    isChild[child] = true;
                }
            }
        }
        final var roots = new ArrayList<Integer>();
        for (var i = 0; i < isChild.length; i++) {
            if (!isChild[i]) {
                roots.add(i);
            }
        }
        if (roots.isEmpty()) {
            throw new GeometryDataException("The nodes have no root: they contain a cycle");
        }
        return roots.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Marks a node as reached.
     *
     * @param index   node index.
     * @param count   number of nodes.
     * @param visited reached nodes.
     * @throws GeometryDataException if the index is out of range or the node was already reached.
     */
    private static void reach(final int index, final int count, final boolean[] visited) throws GeometryDataException {
        if (index < 0 || index >= count) {
            throw new GeometryDataException(NODE + index + DOES_NOT_EXIST);
        }
        if (visited[index]) {
            throw new GeometryDataException(NODE + index + " is reached more than once (or is part of a cycle)");
        }
        visited[index] = true;
    }

    /**
     * Adds an instance for each primitive of a mesh.
     *
     * @param result   list where instances are added.
     * @param meshes   meshes of the asset.
     * @param mesh     mesh index.
     * @param nodeName name of the node, or null.
     * @param global   global matrix.
     * @param node     node index, or mesh index when there are no nodes.
     */
    private static void addInstances(
            final List<Instance> result, final List<Mesh> meshes, final int mesh, final String nodeName,
            final double[] global, final int node) {
        final var m = meshes.get(mesh);
        final var name = nodeName != null && !nodeName.isEmpty() ? nodeName : m.name();
        for (var p = 0; p < m.primitiveCount(); p++) {
            result.add(new Instance(mesh, p, name, global, node));
        }
    }

    /**
     * Converts a glTF quaternion to a rotation matrix.
     *
     * @param q quaternion as x, y, z, w, or null for no rotation.
     * @return 3x3 rotation matrix.
     */
    private static Matrix rotationMatrix(final double[] q) {
        final var result = identity3();
        if (q == null) {
            return result;
        }
        final var norm = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[W] * q[W]);
        if (norm == 0.0 || !Double.isFinite(norm)) {
            return result;
        }
        final var quaternion = new Quaternion(q[W] / norm, q[0] / norm, q[1] / norm, q[2] / norm);
        quaternion.toMatrixRotation(result);
        return result;
    }

    /**
     * Creates a 3x3 matrix.
     *
     * @return 3x3 matrix (never fails for a valid size).
     */
    private static Matrix identity3() {
        try {
            return Matrix.identity(ROTATION_SIZE, ROTATION_SIZE);
        } catch (final WrongSizeException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Gets a 4x4 identity matrix.
     *
     * @return identity in column-major order.
     */
    private static double[] identity() {
        final var result = new double[MATRIX_LENGTH];
        for (var i = 0; i < MATRIX_SIZE; i++) {
            result[i * MATRIX_SIZE + i] = 1.0;
        }
        return result;
    }

    /**
     * Node of a glTF asset, with the fields needed to flatten the hierarchy.
     * <p>
     * At most one of {@code matrix} and the translation, rotation and scale is meaningful: when {@code matrix} is
     * not null the others are ignored. Arrays are copied.
     *
     * @param name        name of the node, or null.
     * @param mesh        index of the mesh, or {@link #NONE}.
     * @param children    indices of the children (never null).
     * @param matrix      16 values in column-major order, or null.
     * @param translation 3 values, or null for no translation.
     * @param rotation    unit quaternion x, y, z, w (4 values), or null for no rotation.
     * @param scale       3 values, or null for scale 1.
     */
    public record Node(String name, int mesh, int[] children, double[] matrix, double[] translation, double[] rotation,
                double[] scale) {

        /**
         * Validates and copies the arrays.
         *
         * @throws IllegalArgumentException if an array has a wrong length.
         */
        public Node {
            children = children.clone();
            matrix = copy(matrix, MATRIX_LENGTH, "matrix");
            translation = copy(translation, VECTOR_LENGTH, "translation");
            rotation = copy(rotation, QUATERNION_LENGTH, "rotation");
            scale = copy(scale, VECTOR_LENGTH, "scale");
        }

        /**
         * Copies an optional array checking its length.
         *
         * @param values array or null.
         * @param length expected length.
         * @param label  name of the array for the message.
         * @return copy or null.
         * @throws IllegalArgumentException if the length is wrong.
         */
        private static double[] copy(final double[] values, final int length, final String label) {
            if (values == null) {
                return null;
            }
            if (values.length != length) {
                throw new IllegalArgumentException(label + " must have " + length + " values");
            }
            return values.clone();
        }
    }

    /**
     * Mesh of a glTF asset.
     *
     * @param name           name of the mesh, or null.
     * @param primitiveCount number of primitives.
     */
    public record Mesh(String name, int primitiveCount) {
    }

    /**
     * One primitive of a mesh placed in the scene.
     *
     * @param mesh      mesh index.
     * @param primitive primitive index within the mesh.
     * @param name      name of the node or, when it has none, of the mesh (may be null).
     * @param matrix    global matrix, 16 values in column-major order.
     * @param node      index of the node that holds the mesh (the mesh index when the asset has no nodes).
     */
    public record Instance(int mesh, int primitive, String name, double[] matrix, int node) {

        /**
         * Copies the matrix.
         */
        public Instance {
            matrix = matrix.clone();
        }
    }
}
