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
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneCamera;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.threemf.ThreeMFScene;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Flattens the node hierarchy of a glTF 2.0 asset into a list of mesh primitive instances, each one with its
 * global (world) matrix, or gives that hierarchy as a {@link Scene}.
 * <p>
 * This class is independent of the JSON document: it works on the small input description of its nested records
 * ({@link Node}, {@link Mesh}), which {@code GLTFDocument} adapts from the parsed JSON. Only the fields needed to
 * describe the hierarchy are present. The cameras, materials, node attributes, skins and morph weights that
 * {@link Hierarchy} adds to its scene are read separately.
 * <p>
 * The traversal is iterative (an explicit stack), so the depth of the hierarchy is not limited by the call stack.
 * Instances and scene nodes are returned in depth-first pre-order, following the order of the root nodes and of the
 * children of each node, and, for the instances of a node, the order of the primitives of its mesh.
 * <p>
 * Matrices are 16 values in column-major order, as in glTF. {@link Transform4x4} of irurueta-geometry composes the
 * translation, rotation and scale of a node (the rotation is normalised, because glTF requires unit quaternions but
 * files in the wild may not have them) and multiplies the 4x4 matrices. {@link Matrix} of irurueta-algebra is only
 * needed to create a transformation.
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

        final var identity = identity();
        final var visits = traverse(nodes, meshes, scenes, defaultScene);
        // global matrix of each visit; a parent is always visited before its children
        final var globals = new ArrayList<double[]>(visits.size());
        for (final var visit : visits) {
            final var node = nodes.get(visit.node());
            final var parent = visit.parent() == NONE ? identity : globals.get(visit.parent());
            final var global = multiply(parent, localMatrix(node));
            globals.add(global);
            if (node.mesh() != NONE) {
                addInstances(result, meshes, node.mesh(), node.name(), global, visit.node());
            }
        }
        return result;
    }

    /**
     * Gives the hierarchy of the default scene, selected as in
     * {@link #flatten(List, List, List, int)}, without flattening it.
     * <p>
     * The scene has one node for each node reached from the roots, in depth-first pre-order, with the name of the glTF
     * node (which can be null). A node with a matrix has a {@link NodeTransform.Type#MATRIX} transform, and the others
     * a {@link NodeTransform.Type#TRANSLATION_ROTATION_SCALE} one. If there are no nodes, the scene has one root node
     * for each mesh, with the name of the mesh and the identity transform.
     *
     * @param nodes        nodes of the asset.
     * @param meshes       meshes of the asset.
     * @param scenes       root nodes of each scene.
     * @param defaultScene index of the default scene or {@link #NONE}.
     * @return the scene and the position of each node in it.
     * @throws GeometryDataException if an index is out of range, a node is reached more than once (which includes any
     *                         cycle) or there are nodes but no root.
     */
    public static Hierarchy hierarchy(
            final List<Node> nodes, final List<Mesh> meshes, final List<int[]> scenes, final int defaultScene)
            throws GeometryDataException {
        final var builder = new Scene.Builder();
        if (nodes.isEmpty()) {
            final var sceneNodes = new int[meshes.size()];
            for (var m = 0; m < sceneNodes.length; m++) {
                sceneNodes[m] = builder.addNode(meshes.get(m).name(), Scene.NO_PARENT, NodeTransform.IDENTITY);
            }
            return new Hierarchy(builder.build(), sceneNodes);
        }

        final var sceneNodes = new int[nodes.size()];
        Arrays.fill(sceneNodes, NONE);
        // the position of a visit is the index of its node in the scene
        for (final var visit : traverse(nodes, meshes, scenes, defaultScene)) {
            final var node = nodes.get(visit.node());
            final var parent = visit.parent() == NONE ? Scene.NO_PARENT : visit.parent();
            sceneNodes[visit.node()] = builder.addNode(node.name(), parent, localTransform(node));
        }
        return new Hierarchy(builder.build(), sceneNodes);
    }

    /**
     * Multiplies two 4x4 column-major matrices. It is shared with {@link ThreeMFScene}.
     *
     * @param a left matrix, 16 values in column-major order.
     * @param b right matrix, 16 values in column-major order.
     * @return {@code a * b} in column-major order.
     */
    public static double[] multiply(final double[] a, final double[] b) {
        final var result = new double[MATRIX_LENGTH];
        Transform4x4.multiply(a, 0, b, 0, result, 0);
        for (var i = 0; i < MATRIX_LENGTH; i++) {
            // turns -0.0 into 0.0, as a sum that starts at zero does, and changes no other value
            result[i] += 0.0;
        }
        return result;
    }

    /**
     * Creates the transformation of a global matrix. Used by the readers of formats with node hierarchies.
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
        final var translation = node.translation() != null ? node.translation() : new double[VECTOR_LENGTH];
        final var scale = node.scale() != null ? node.scale() : new double[]{1.0, 1.0, 1.0};
        final var rotation = rotationOf(node);
        final var result = new double[MATRIX_LENGTH];
        Transform4x4.compose(translation, 0, rotation != null ? rotation : new double[]{1.0, 0.0, 0.0, 0.0}, 0,
                scale, 0, result, 0);
        return result;
    }

    /**
     * Walks the nodes reached from the roots of the default scene, in depth-first pre-order, checking the hierarchy.
     *
     * @param nodes        nodes of the asset (not empty).
     * @param meshes       meshes of the asset.
     * @param scenes       root nodes of each scene.
     * @param defaultScene index of the default scene or {@link #NONE}.
     * @return visited nodes.
     * @throws GeometryDataException if an index is out of range, a node is reached more than once or there is no root.
     */
    private static List<Visit> traverse(
            final List<Node> nodes, final List<Mesh> meshes, final List<int[]> scenes, final int defaultScene)
            throws GeometryDataException {
        final var roots = rootsOf(nodes, scenes, defaultScene);
        final var visited = new boolean[nodes.size()];
        final var pending = new ArrayDeque<Visit>();
        for (var i = roots.length - 1; i >= 0; i--) {
            reach(roots[i], nodes.size(), visited);
            pending.push(new Visit(roots[i], NONE));
        }

        final var result = new ArrayList<Visit>();
        while (!pending.isEmpty()) {
            final var visit = pending.pop();
            final var index = visit.node();
            final var node = nodes.get(index);
            if (node.mesh() != NONE && (node.mesh() < 0 || node.mesh() >= meshes.size())) {
                throw new GeometryDataException(NODE + index + " refers to a missing mesh " + node.mesh());
            }
            final var position = result.size();
            result.add(visit);
            final var children = node.children();
            for (var i = children.length - 1; i >= 0; i--) {
                reach(children[i], nodes.size(), visited);
                pending.push(new Visit(children[i], position));
            }
        }
        return result;
    }

    /**
     * Gets the local transform of a node for a scene.
     *
     * @param node node to be converted.
     * @return its matrix, or else its translation, rotation and scale.
     */
    private static NodeTransform localTransform(final Node node) {
        if (node.matrix() != null) {
            return NodeTransform.ofMatrix(node.matrix());
        }
        return NodeTransform.ofTranslationRotationScale(node.translation(), rotationOf(node), node.scale());
    }

    /**
     * Gets the rotation of a node with the scalar part first and not normalised.
     *
     * @param node node to be converted.
     * @return quaternion as w, x, y, z, or null for no rotation, which is also the case when the norm of the
     * quaternion is zero or not finite.
     */
    private static double[] rotationOf(final Node node) {
        final var q = node.rotation();
        if (q == null) {
            return null;
        }
        final var norm = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[W] * q[W]);
        if (norm == 0.0 || !Double.isFinite(norm)) {
            return null;
        }
        return new double[]{q[W], q[0], q[1], q[2]};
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
     * Node of a glTF asset, with the fields needed to describe the hierarchy.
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

    /**
     * Hierarchy of the default scene of a glTF asset.
     *
     * @param scene      the scene.
     * @param sceneNodes for each node of the asset, the index of its node in the scene, or -1 if it is not reached.
     *                   When the asset has no nodes, it is indexed by mesh, as {@link Instance#node()}.
     */
    public record Hierarchy(Scene scene, int[] sceneNodes) {

        /**
         * Copies the indices.
         */
        public Hierarchy {
            sceneNodes = sceneNodes.clone();
        }

        /**
         * Gets this hierarchy with cameras, materials, and the camera and visibility of its nodes in its scene. A scene
         * is immutable, so it is built again with the same nodes, morph weights, skins and animations. The scene of
         * this hierarchy must not have cameras nor materials, so that their indices in the new scene are those of the
         * document.
         *
         * @param cameras    cameras of the asset, in the order of the document.
         * @param attributes attributes of the nodes of the asset, in the order of the document; empty when the asset
         *                   has no nodes. Those of nodes that are not reached are ignored.
         * @param materials  materials of the asset, in the order of the document.
         * @return hierarchy with the new scene and the same positions of the nodes.
         * @throws IllegalArgumentException if a camera or a material is null, a material is repeated or a reached node
         *                                  uses a camera that does not exist.
         */
        public Hierarchy withContents(
                final List<SceneCamera> cameras, final List<GLTFDocument.NodeAttributes> attributes,
                final List<Material> materials) {
            final var builder = copyScene();
            cameras.forEach(builder::addCamera);
            materials.forEach(builder::addMaterial);
            for (var i = 0; i < attributes.size(); i++) {
                final var index = sceneNodes[i];
                if (index != NONE) {
                    final var nodeAttributes = attributes.get(i);
                    // an absent camera is -1 in both
                    builder.setNodeCamera(index, nodeAttributes.camera());
                    builder.setNodeVisible(index, nodeAttributes.visible());
                }
            }
            scene.getAnimations().forEach(builder::addAnimation);
            return new Hierarchy(builder.build(), sceneNodes);
        }

        /**
         * Gets this hierarchy with animations in its scene, which replace the ones it had. A scene is immutable, so it
         * is built again with the same nodes, morph weights, cameras, materials and skins.
         *
         * @param animations animations, whose channels use indices of nodes, materials or cameras of the scene.
         * @return hierarchy with the new scene and the same positions of the nodes.
         * @throws IllegalArgumentException if an animation is null or uses a target that the scene does not have.
         */
        public Hierarchy withAnimations(final List<Animation> animations) {
            final var builder = copyScene();
            animations.forEach(builder::addAnimation);
            return new Hierarchy(builder.build(), sceneNodes);
        }

        /**
         * Gets this hierarchy with skins in its scene, which replace the ones it had. A scene is immutable, so it is
         * built again with the same nodes, morph weights, cameras, materials and animations.
         *
         * @param skins skins, whose joints and roots are indices of nodes of the scene. Null elements are ignored, so
         *              that the list can have one element for each skin of the document, as
         *              {@link GLTFSkinReader#read(List)} gives it.
         * @return hierarchy with the new scene and the same positions of the nodes.
         * @throws IllegalArgumentException if a skin uses a node that the scene does not have.
         */
        public Hierarchy withSkins(final List<SceneSkin> skins) {
            final var builder = copyWithoutSkins();
            skins.stream().filter(Objects::nonNull).forEach(builder::addSkin);
            scene.getAnimations().forEach(builder::addAnimation);
            return new Hierarchy(builder.build(), sceneNodes);
        }

        /**
         * Gets this hierarchy with the morph weights of its nodes in its scene, which replace the ones they had. A
         * scene is immutable, so it is built again with the same nodes, cameras, materials, skins and animations.
         *
         * @param weights for each element of {@link #sceneNodes()}, the weights of its node in the rest pose, or null
         *                if it has no morph targets. Those of nodes that are not reached are ignored.
         * @return hierarchy with the new scene and the same positions of the nodes.
         * @throws IllegalArgumentException if a weight of a reached node is not finite, or an animation of the scene
         *                                  animates a different number of weights of a node.
         */
        public Hierarchy withMorphWeights(final List<double[]> weights) {
            final var builder = copyScene();
            for (var i = 0; i < weights.size(); i++) {
                final var index = sceneNodes[i];
                if (index != NONE) {
                    builder.setNodeMorphWeights(index, weights.get(i));
                }
            }
            // animations go last, so that they are checked against the new number of weights
            scene.getAnimations().forEach(builder::addAnimation);
            return new Hierarchy(builder.build(), sceneNodes);
        }

        /**
         * Creates a builder with a copy of the nodes, cameras, materials and skins of the scene, keeping their
         * indices. Animations are not copied.
         *
         * @return builder.
         */
        private Scene.Builder copyScene() {
            final var builder = copyWithoutSkins();
            scene.getSkins().forEach(builder::addSkin);
            return builder;
        }

        /**
         * Creates a builder with a copy of the nodes (with their morph weights), cameras and materials of the scene,
         * keeping their indices. Skins and animations are not copied.
         *
         * @return builder.
         */
        private Scene.Builder copyWithoutSkins() {
            final var builder = new Scene.Builder();
            scene.getCameras().forEach(builder::addCamera);
            scene.getMaterials().forEach(builder::addMaterial);
            // a parent always comes before its children
            for (final var node : scene.getNodes()) {
                final var parent = node.getParent();
                final var index = builder.addNode(node.getName(),
                        parent == null ? Scene.NO_PARENT : parent.getIndex(), node.getLocalTransform());
                builder.setNodeCamera(index, node.getCameraIndex());
                builder.setNodeVisible(index, node.isVisible());
                builder.setNodeMorphWeights(index, node.getMorphWeights());
            }
            return builder;
        }
    }

    /**
     * A node reached while walking the hierarchy.
     *
     * @param node   index of the node in the asset.
     * @param parent position of the visit of its parent, or {@link #NONE} for a root.
     */
    private record Visit(int node, int parent) {
    }
}
