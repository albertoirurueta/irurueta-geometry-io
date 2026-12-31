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

import com.irurueta.geometry.GeometryInterpolator;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.Transform4x4;
import java.util.Arrays;

/**
 * Pose of a {@link Scene}: the local transform and the visibility that each node has at a given moment, the
 * parameters of its cameras, the colours and opacities of its materials and the weights of the morph targets of its
 * nodes, and the matrices that result from them.
 * <p>
 * A new pose is the rest pose, that is, every node, camera and material has the values defined in the scene.
 * Changing a pose changes neither its scene, its materials nor other poses of the same scene.
 * <p>
 * The global matrix of a node transforms from the space of the node to the space of the scene: it is the product of
 * the global matrix of its parent and its local matrix, or its local matrix if it is a root. Matrices are computed
 * in {@code double} precision, and rounded to {@code float} only when they are written to the arrays of the caller.
 * <p>
 * The joint matrices of a skin of the scene are those that deform a mesh in this pose: see
 * {@link #getJointMatrices(SceneSkin, float[], int)}. Those of a chunk, in the order of its joint palette if it has
 * one, are given by {@link #getChunkJointMatrices(DataChunk, float[], int)}.
 * <p>
 * Global matrices are computed when they are first read after a change, in a single pass over all the nodes of the
 * scene. Hence, set all the nodes first and read the matrices afterwards, because reading between changes makes a
 * pass over the scene after each one. Visibility of the nodes, which includes that of their ancestors, is computed
 * in the same way, independently of matrices.
 * <p>
 * The view matrix is asked for a node, and the projection matrix for a camera. Hiding a node does not affect its
 * camera. Projection matrices follow OpenGL conventions, with depth from -1 to 1. A view or a projection that does
 * not exist gives {@code false} and zeros, so that a frame never fails because of the contents of a file.
 * <p>
 * Two poses of the same scene can be blended into a pose with {@link #blend(ScenePose, ScenePose, double)}. For
 * that, a pose keeps the translation, rotation and scale of each node besides its matrices. Colours, parameters
 * of cameras and morph weights are interpolated linearly, and visibility is the one of the nearest pose.
 * <p>
 * All arrays are created by the constructor, and no other method allocates memory, except to report an error. A
 * pose holds in the heap 42 {@code double} values, two {@code int} and three {@code boolean} values for each node,
 * 2 {@code double} values for each morph target of each node, 6 {@code double} values for each camera, and 17
 * {@code double} and 6 {@code boolean} values for each material.
 * It also holds 32 {@code double} values to compute joint matrices, whatever the number of skins and joints.
 * <p>
 * Instances are not safe for several threads, not even to read them: use one pose for each thread. The scene can be
 * shared by all of them.
 * <p>
 * Matrices are 4x4 with their 16 values in column-major order, normal matrices are 3x3 with their 9 values in
 * column-major order, and quaternions are (a, b, c, d), scalar first. Angles are in radians and times in seconds.
 * <p>
 * Matrices and quaternions are kept in primitive arrays, and computed with {@code Transform4x4},
 * {@code Quaternion.slerp} and {@code GeometryInterpolator} of irurueta-geometry, which work on arrays, instead of
 * with {@code Matrix} of irurueta-algebra or {@code Quaternion} instances. A pose is evaluated for every drawn frame:
 * the matrices of all the nodes are contiguous in one array, results are written as the {@code float[]} that
 * {@code glUniformMatrix4fv} takes, and nothing is allocated. {@code Matrix} would need an object for each node and a
 * copy to {@code float[]} for each matrix, and its inverse and determinant create objects.
 */
public final class ScenePose {

    /**
     * Blending factor from which values that are not interpolated are those of the second pose.
     */
    static final double NEAREST_THRESHOLD = 0.5;

    /**
     * Number of values of a quaternion.
     */
    static final int QUATERNION_LENGTH = 4;

    /**
     * Number of values of the translation, rotation and scale of a node, stored in that order.
     */
    private static final int COMPONENTS_LENGTH = 10;

    /**
     * Position of the rotation in the components of a node.
     */
    private static final int ROTATION_OFFSET = 3;

    /**
     * Position of the scale in the components of a node.
     */
    private static final int SCALE_OFFSET = 7;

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
     * Translation (x, y, z), rotation quaternion (a, b, c, d), scalar first, and scale (x, y, z) of all the nodes,
     * 10 values per node. Only valid for the nodes marked in {@link #validComponents}.
     */
    private final double[] components;

    /**
     * Indicates for each node whether its local matrix is the one given by its components.
     */
    private final boolean[] validComponents;

    /**
     * Scratch array with the components of a node in each of the two poses that are blended.
     */
    private final double[] blendComponents = new double[2 * COMPONENTS_LENGTH];

    /**
     * Scratch array where a normal matrix is computed before rounding it.
     */
    private final double[] normalMatrix = new double[Transform4x4.NORMAL_MATRIX_LENGTH];

    /**
     * Scratch array with the inverse bind matrix of a joint.
     */
    private final double[] inverseBindMatrix = new double[Transform4x4.MATRIX_LENGTH];

    /**
     * Scratch array where a joint matrix is computed before rounding it.
     */
    private final double[] jointMatrix = new double[Transform4x4.MATRIX_LENGTH];

    /**
     * Visibility of each node, without that of its ancestors.
     */
    private final boolean[] localVisible;

    /**
     * Visibility of each node, including that of its ancestors. Only valid if {@link #visibilityChanged} is false.
     */
    private final boolean[] globalVisible;

    /**
     * Cameras of this pose.
     */
    private final ScenePoseCameras cameras;

    /**
     * Material colours of this pose.
     */
    private final ScenePoseColors colors;

    /**
     * Morph weights of this pose.
     */
    private final ScenePoseMorphs morphs;

    /**
     * Indicates that a visibility has changed since the global visibilities were computed.
     */
    private boolean visibilityChanged;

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
        components = new double[count * COMPONENTS_LENGTH];
        validComponents = new boolean[count];
        localVisible = new boolean[count];
        globalVisible = new boolean[count];
        cameras = new ScenePoseCameras(scene);
        colors = new ScenePoseColors(scene);
        morphs = new ScenePoseMorphs(scene);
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
        apply(node, transform);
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
        final var norm = checkQuaternion(rotation, rotationOffset);

        final var position = node * COMPONENTS_LENGTH;
        System.arraycopy(translation, translationOffset, components, position, Transform4x4.VECTOR_LENGTH);
        for (var i = 0; i < QUATERNION_LENGTH; i++) {
            components[position + ROTATION_OFFSET + i] = rotation[rotationOffset + i] / norm;
        }
        System.arraycopy(scale, scaleOffset, components, position + SCALE_OFFSET, Transform4x4.VECTOR_LENGTH);
        validComponents[node] = true;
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
        validComponents[node] = false;
        changed = true;
    }

    /**
     * Restores the local transform that a node has in the scene.
     *
     * @param node index of the node.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public void resetLocalTransform(final int node) {
        apply(node, scene.getNode(node).getLocalTransform());
    }

    /**
     * Restores the rest pose: every node gets the local transform and the visibility that it has in the scene, and
     * cameras, materials and morph weights get their rest values.
     */
    public void reset() {
        for (var i = 0; i < parents.length; i++) {
            resetLocalTransform(i);
            localVisible[i] = scene.getNode(i).isVisible();
        }
        visibilityChanged = true;
        cameras.reset();
        colors.reset();
        morphs.reset();
    }

    /**
     * Makes this pose the blend of two poses of its scene, node by node and in local space, and camera by camera and
     * material by material. This pose can be any of the two poses.
     * <p>
     * With a factor of 0 everything is copied exactly from {@code a}, and with a factor of 1 from {@code b}.
     * Otherwise translations and scales are interpolated linearly, and rotations spherically along the shortest
     * arc. A node whose local transform was set as a matrix or as a list of operations is decomposed into a
     * translation, a rotation and a scale. If that is not possible in any of the two poses (for example, because
     * the matrix has shear or a scale is 0), the 16 values of the two local matrices are interpolated linearly
     * instead.
     * <p>
     * Colours, parameters of cameras and morph weights are interpolated linearly. A colour is available if it is in
     * any of the two poses. A parameter that is not finite in any of the two poses (for example, an infinite far plane
     * or an aspect ratio that is not available) and the visibility of the nodes are those of the nearest pose:
     * {@code a} for a factor below 0.5 and {@code b} from 0.5.
     * <p>
     * The poses given are not changed, unless one of them is this one.
     *
     * @param a      pose obtained with a factor of 0.
     * @param b      pose obtained with a factor of 1.
     * @param factor blending factor, between 0 and 1, both included.
     * @throws IllegalArgumentException if a pose is null or belongs to another scene, or the factor is not between 0
     *                                  and 1. This pose is not changed in that case.
     */
    public void blend(final ScenePose a, final ScenePose b, final double factor) {
        checkPose(a, "a");
        checkPose(b, "b");
        // written this way so that NaN is also rejected
        if (!(factor >= 0.0 && factor <= 1.0)) {
            throw new IllegalArgumentException("factor must be between 0 and 1");
        }
        for (var i = 0; i < parents.length; i++) {
            if (factor == 0.0) {
                copyNode(a, i);
            } else if (factor == 1.0) {
                copyNode(b, i);
            } else {
                blendNode(a, b, i, factor);
            }
        }
        final var nearest = factor < NEAREST_THRESHOLD ? a : b;
        System.arraycopy(nearest.localVisible, 0, localVisible, 0, localVisible.length);
        cameras.blend(a.cameras, b.cameras, factor);
        colors.blend(a.colors, b.colors, factor);
        morphs.blend(a.morphs, b.morphs, factor);
        changed = true;
        visibilityChanged = true;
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
     * Writes the joint matrices of a skin, one after another in the order of the joints of the skin. The matrix of a
     * joint is {@code global(joint) * inverseBind(joint)}: the global matrix of its node in this pose multiplied by
     * its inverse bind matrix.
     * <p>
     * A joint matrix goes from the space of the mesh to the space of the scene. Hence, joint matrices replace the
     * matrix of the node of a skinned chunk, which must not be applied to it as well.
     *
     * @param skin   a skin of the scene of this pose, which is compared by identity.
     * @param result array where 16 values per joint are stored, each matrix in column-major order.
     * @param offset position of the matrix of the first joint in the array.
     * @throws IllegalArgumentException if the skin is null or is not one of the scene, the array is null or the
     *                                  matrices do not fit in it. Nothing is written in that case.
     */
    public void getJointMatrices(final SceneSkin skin, final float[] result, final int offset) {
        if (!isSkinOfScene(skin)) {
            throw new IllegalArgumentException("skin must be a skin of the scene");
        }
        final var count = skin.getJointCount();
        checkResult(result, offset, count * Transform4x4.MATRIX_LENGTH);
        evaluate();
        for (var i = 0; i < count; i++) {
            writeJointMatrix(skin, i, result, offset + i * Transform4x4.MATRIX_LENGTH);
        }
    }

    /**
     * Writes the joint matrices that deform a chunk, one after another: as many as
     * {@link DataChunk#getJointCount()}. With a joint palette they are in the order of the palette, so that the joint
     * indices of the chunk are positions in the result. Without one, they are those that
     * {@link #getJointMatrices(SceneSkin, float[], int)} writes for the skin of the chunk.
     * <p>
     * Each matrix is the one described by {@link #getJointMatrices(SceneSkin, float[], int)}.
     *
     * @param chunk  a chunk whose skin is one of the scene of this pose, which is compared by identity.
     * @param result array where 16 values per joint are stored, each matrix in column-major order.
     * @param offset position of the matrix of the first joint in the array.
     * @throws IllegalArgumentException if the chunk is null, it has no skin or its skin is not one of the scene, a
     *                                  value of its palette is not the position of a joint of the skin, the array is
     *                                  null or the matrices do not fit in it. Nothing is written in that case.
     */
    public void getChunkJointMatrices(final DataChunk chunk, final float[] result, final int offset) {
        if (chunk == null) {
            throw new IllegalArgumentException("chunk must not be null");
        }
        final var skin = chunk.getSkin();
        if (!isSkinOfScene(skin)) {
            throw new IllegalArgumentException("the skin of the chunk must be a skin of the scene");
        }
        final var palette = chunk.getJointPalette();
        if (palette == null) {
            getJointMatrices(skin, result, offset);
            return;
        }
        for (var i = 0; i < palette.length; i++) {
            if (palette[i] < 0 || palette[i] >= skin.getJointCount()) {
                throw new IllegalArgumentException("palette value " + palette[i] + " is not a joint of the skin");
            }
        }
        checkResult(result, offset, palette.length * Transform4x4.MATRIX_LENGTH);
        evaluate();
        for (var i = 0; i < palette.length; i++) {
            writeJointMatrix(skin, palette[i], result, offset + i * Transform4x4.MATRIX_LENGTH);
        }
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
     * Sets the visibility of a node, without changing that of its descendants.
     *
     * @param node    index of the node.
     * @param visible false to hide the node and its descendants.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public void setLocalVisible(final int node, final boolean visible) {
        checkNode(node);
        localVisible[node] = visible;
        visibilityChanged = true;
    }

    /**
     * Gets the visibility of a node, without that of its ancestors.
     *
     * @param node index of the node.
     * @return true if the node itself is not hidden.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public boolean isLocalVisible(final int node) {
        checkNode(node);
        return localVisible[node];
    }

    /**
     * Gets whether a node is visible, taking its ancestors into account.
     *
     * @param node index of the node.
     * @return false if the node or any of its ancestors is hidden.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public boolean isGlobalVisible(final int node) {
        checkNode(node);
        evaluateVisibility();
        return globalVisible[node];
    }

    /**
     * Writes the view matrix of a camera placed at a node, which transforms from the space of the scene to the space
     * of the camera: the inverse of the translation and rotation of the global matrix of the node. Its scale is
     * ignored.
     * <p>
     * A node whose global matrix has no translation and rotation (because it has shear, a scale of 0 or a
     * reflection) has no view matrix: zeros are written.
     *
     * @param node   index of the node, which can be any.
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @return true if the view matrix was computed, false if it does not exist and zeros were written.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the matrix
     *                                  does not fit in it. Nothing is written in that case.
     */
    public boolean getViewMatrix(final int node, final float[] result, final int offset) {
        checkNode(node);
        checkResult(result, offset, Transform4x4.MATRIX_LENGTH);
        evaluate();
        return cameras.writeView(globalMatrices, node * Transform4x4.MATRIX_LENGTH, result, offset);
    }

    /**
     * Sets a parameter of a camera. Values that do not define a projection are accepted, and then the camera has
     * none.
     *
     * @param camera   index of the camera.
     * @param property a property of the type of the camera: field of view (radians) or aspect ratio of a
     *                 perspective one, whose field of view is the horizontal one if the camera is horizontal and the
     *                 vertical one otherwise, half width or half height of an orthographic one, or near or far.
     * @param value    new value, which can be infinite.
     * @throws IllegalArgumentException if there is no camera with the given index, the camera does not have the
     *                                  property or the value is {@code NaN}. The pose is not changed in that case.
     */
    public void setCameraParameter(final int camera, final AnimationChannel.Property property, final double value) {
        cameras.set(camera, property, value);
    }

    /**
     * Gets a parameter of a camera.
     *
     * @param camera   index of the camera.
     * @param property a property of the type of the camera.
     * @return value of the parameter, which is {@code NaN} for an aspect ratio that is not available.
     * @throws IllegalArgumentException if there is no camera with the given index or the camera does not have the
     *                                  property.
     */
    public double getCameraParameter(final int camera, final AnimationChannel.Property property) {
        return cameras.get(camera, property);
    }

    /**
     * Writes the projection matrix of a camera with its own aspect ratio, or half width. Depth goes from -1 to 1.
     * <p>
     * The vertical field of view of a horizontal camera is the one that its horizontal field of view and its aspect
     * ratio give.
     * <p>
     * There is no projection if the camera has no aspect ratio or its parameters are not valid (for example, far is
     * not greater than near): zeros are written.
     *
     * @param camera index of the camera.
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @param offset position of the matrix in the array.
     * @return true if the projection matrix was computed, false if it does not exist and zeros were written.
     * @throws IllegalArgumentException if there is no camera with the given index, the array is null or the matrix
     *                                  does not fit in it. Nothing is written in that case.
     */
    public boolean getProjectionMatrix(final int camera, final float[] result, final int offset) {
        return cameras.writeProjection(camera, result, offset);
    }

    /**
     * Writes the projection matrix of a camera for the aspect ratio of a viewport, which is used instead of that of
     * the camera: the vertical field of view, or the half height, is kept and the horizontal extent changes. Depth
     * goes from -1 to 1.
     * <p>
     * A horizontal camera that has an aspect ratio of its own keeps the vertical field of view that it gives, and one
     * without it keeps its horizontal field of view, so that the vertical extent is what changes.
     * <p>
     * There is no projection if the parameters of the camera are not valid: zeros are written.
     *
     * @param camera      index of the camera.
     * @param aspectRatio width divided by height of the viewport, positive and finite.
     * @param result      array where the 16 values of the matrix are stored in column-major order.
     * @param offset      position of the matrix in the array.
     * @return true if the projection matrix was computed, false if it does not exist and zeros were written.
     * @throws IllegalArgumentException if there is no camera with the given index, the aspect ratio is not positive
     *                                  and finite, the array is null or the matrix does not fit in it. Nothing is
     *                                  written in that case.
     */
    public boolean getProjectionMatrix(final int camera, final double aspectRatio, final float[] result,
                                       final int offset) {
        return cameras.writeProjection(camera, aspectRatio, result, offset);
    }

    /**
     * Sets a colour of a material in this pose, which makes it available. The material is not changed.
     *
     * @param material index of the material.
     * @param property a colour property, with 4 values for the base colour and 3 for the others, in the colour space
     *                 described by {@link AnimationChannel.Property}, or the opacity, with 1 value, which is
     *                 independent of the alpha of the base colour. Values are not clamped.
     * @param values   array containing the values, which are copied.
     * @param offset   position of the values.
     * @throws IllegalArgumentException if there is no material with the given index, the property is not a colour nor
     *                                  the opacity, the array is null, the range does not fit in it or a value is not
     *                                  finite. The pose is not changed in that case.
     */
    public void setMaterialColor(final int material, final AnimationChannel.Property property, final double[] values,
                                 final int offset) {
        colors.set(material, property, values, offset);
    }

    /**
     * Writes a colour or the opacity that a material has in this pose. A colour that is not available is written as
     * zeros, except the base colour, which is opaque white. An opacity that is not available is written as 1.
     *
     * @param material index of the material.
     * @param property a colour property, for which 4 values are written for the base colour and 3 for the others, or
     *                 the opacity, for which 1 value is written.
     * @param result   array where the values are stored.
     * @param offset   position of the values.
     * @return true if the material or this pose has that colour.
     * @throws IllegalArgumentException if there is no material with the given index, the property is not a colour nor
     *                                  the opacity, the array is null or the values do not fit in it. Nothing is
     *                                  written in that case.
     */
    public boolean getMaterialColor(final int material, final AnimationChannel.Property property,
                                    final float[] result, final int offset) {
        return colors.get(material, property, result, offset);
    }

    /**
     * Gets the number of morph targets of a node, which is the number of weights that it has in this pose.
     *
     * @param node index of the node.
     * @return number of morph targets, 0 if the node has none.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public int getMorphTargetCount(final int node) {
        return morphs.getCount(node);
    }

    /**
     * Sets the weights of the morph targets of a node in this pose. Matrices are not affected.
     *
     * @param node    index of the node.
     * @param weights array containing one value per morph target of the node, which are copied. They are not clamped.
     * @param offset  position of the values.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null, the range does
     *                                  not fit in it or a value is not finite. The pose is not changed in that case.
     */
    public void setMorphWeights(final int node, final double[] weights, final int offset) {
        morphs.set(node, weights, offset);
    }

    /**
     * Writes the weights of the morph targets of a node in this pose, ready for {@code glUniform1fv}. The values are
     * always finite: a weight out of the range of {@code float} is replaced by its largest finite value, with the same
     * sign.
     *
     * @param node   index of the node.
     * @param result array where one value per morph target of the node is stored.
     * @param offset position of the values.
     * @throws IllegalArgumentException if there is no node with the given index, the array is null or the values do
     *                                  not fit in it. Nothing is written in that case.
     */
    public void getMorphWeights(final int node, final float[] result, final int offset) {
        morphs.get(node, result, offset);
    }

    /**
     * Writes the global matrix of a node without rounding it to {@code float}, for writers that place chunks with it.
     *
     * @param node   index of the node.
     * @param result array where the 16 values of the matrix are stored in column-major order.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    void copyGlobalMatrix(final int node, final double[] result) {
        checkNode(node);
        evaluate();
        System.arraycopy(globalMatrices, node * Transform4x4.MATRIX_LENGTH, result, 0, Transform4x4.MATRIX_LENGTH);
    }

    /**
     * Sets some consecutive values of a colour of a material in this pose, which makes the colour available, and keeps
     * the other values.
     *
     * @param material       index of the material.
     * @param property       a colour property or the opacity.
     * @param firstComponent first value of the colour that is set.
     * @param componentCount number of values that are set.
     * @param values         array containing the values, which are copied.
     * @param offset         position of the values.
     * @throws IllegalArgumentException if there is no material with the given index, the property is not a colour nor
     *                                  the opacity, the values are not in the colour, the array is null, the range
     *                                  does not fit in it or a value is not finite. The pose is not changed in that
     *                                  case.
     */
    void setMaterialColorComponents(final int material, final AnimationChannel.Property property,
                                    final int firstComponent, final int componentCount, final double[] values,
                                    final int offset) {
        colors.setComponents(material, property, firstComponent, componentCount, values, offset);
    }

    /**
     * Sets some consecutive weights of the morph targets of a node in this pose, and keeps the others.
     *
     * @param node        index of the node.
     * @param firstWeight first weight that is set.
     * @param weightCount number of weights that are set.
     * @param values      array containing the values, which are copied.
     * @param offset      position of the values.
     * @throws IllegalArgumentException if there is no node with the given index, the weights are not in the node, the
     *                                  array is null, the range does not fit in it or a value is not finite. The pose
     *                                  is not changed in that case.
     */
    void setMorphWeightRange(final int node, final int firstWeight, final int weightCount, final double[] values,
                             final int offset) {
        morphs.set(node, firstWeight, weightCount, values, offset);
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
    static void checkRange(final double[] values, final int offset, final int length, final String name) {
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
    static void checkResult(final float[] result, final int offset, final int length) {
        if (result == null || offset < 0 || offset > result.length - length) {
            throw new IllegalArgumentException(length + " values do not fit in the result at offset " + offset);
        }
    }

    /**
     * Sets the local transform of a node, which must exist.
     *
     * @param node      index of the node.
     * @param transform local transform.
     */
    private void apply(final int node, final NodeTransform transform) {
        transform.getMatrix(localMatrices, node * Transform4x4.MATRIX_LENGTH);
        validComponents[node] = transform.getComponents(components, node * COMPONENTS_LENGTH);
        changed = true;
    }

    /**
     * Copies the local transform that a node has in another pose of the scene.
     *
     * @param source pose to copy from, which can be this one.
     * @param node   index of the node.
     */
    private void copyNode(final ScenePose source, final int node) {
        final var matrix = node * Transform4x4.MATRIX_LENGTH;
        System.arraycopy(source.localMatrices, matrix, localMatrices, matrix, Transform4x4.MATRIX_LENGTH);
        final var position = node * COMPONENTS_LENGTH;
        System.arraycopy(source.components, position, components, position, COMPONENTS_LENGTH);
        validComponents[node] = source.validComponents[node];
    }

    /**
     * Blends the local transforms that a node has in two poses of the scene.
     *
     * @param a      first pose, which can be this one.
     * @param b      second pose, which can be this one.
     * @param node   index of the node.
     * @param factor blending factor, greater than 0 and less than 1.
     */
    private void blendNode(final ScenePose a, final ScenePose b, final int node, final double factor) {
        final var matrix = node * Transform4x4.MATRIX_LENGTH;
        if (loadComponents(a, node, 0) && loadComponents(b, node, COMPONENTS_LENGTH)) {
            final var position = node * COMPONENTS_LENGTH;
            GeometryInterpolator.interpolate(blendComponents, 0, blendComponents, COMPONENTS_LENGTH,
                    Transform4x4.VECTOR_LENGTH, factor, components, position);
            Quaternion.slerp(blendComponents, ROTATION_OFFSET, blendComponents, COMPONENTS_LENGTH + ROTATION_OFFSET,
                    factor, components, position + ROTATION_OFFSET);
            GeometryInterpolator.interpolate(blendComponents, SCALE_OFFSET, blendComponents,
                    COMPONENTS_LENGTH + SCALE_OFFSET, Transform4x4.VECTOR_LENGTH, factor, components,
                    position + SCALE_OFFSET);
            Transform4x4.compose(components, position, components, position + ROTATION_OFFSET, components,
                    position + SCALE_OFFSET, localMatrices, matrix);
            validComponents[node] = true;
        } else {
            GeometryInterpolator.interpolate(a.localMatrices, matrix, b.localMatrices, matrix,
                    Transform4x4.MATRIX_LENGTH, factor, localMatrices, matrix);
            validComponents[node] = false;
        }
    }

    /**
     * Writes into {@link #blendComponents} the components of a node in a pose, decomposing its local matrix if the
     * pose does not have them.
     *
     * @param source pose of the node.
     * @param node   index of the node.
     * @param offset position in {@link #blendComponents}.
     * @return true if the node has components, false if its matrix cannot be decomposed.
     */
    private boolean loadComponents(final ScenePose source, final int node, final int offset) {
        if (source.validComponents[node]) {
            System.arraycopy(source.components, node * COMPONENTS_LENGTH, blendComponents, offset,
                    COMPONENTS_LENGTH);
            return true;
        }
        return Transform4x4.decompose(source.localMatrices, node * Transform4x4.MATRIX_LENGTH, blendComponents,
                offset, blendComponents, offset + ROTATION_OFFSET, blendComponents, offset + SCALE_OFFSET);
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
     * Computes the visibility of all the nodes if one has changed. Parents have lower indices than their children,
     * so one pass in order of index is enough.
     */
    private void evaluateVisibility() {
        if (!visibilityChanged) {
            return;
        }
        for (var i = 0; i < parents.length; i++) {
            final var parent = parents[i];
            globalVisible[i] = localVisible[i] && (parent == Scene.NO_PARENT || globalVisible[parent]);
        }
        visibilityChanged = false;
    }

    /**
     * Indicates whether a skin is one of the scene, compared by identity. The list is walked by index so that nothing
     * is allocated.
     *
     * @param skin skin, which can be null.
     * @return true if the skin is one of the scene.
     */
    private boolean isSkinOfScene(final SceneSkin skin) {
        final var skins = scene.getSkins();
        for (var i = 0; i < skins.size(); i++) {
            if (skins.get(i) == skin) {
                return true;
            }
        }
        return false;
    }

    /**
     * Writes the matrix of a joint of a skin of the scene. Global matrices must be up to date.
     *
     * @param skin     the skin.
     * @param joint    position of the joint in the skin.
     * @param result   array where the 16 values are stored.
     * @param position position of the matrix in the array.
     */
    private void writeJointMatrix(final SceneSkin skin, final int joint, final float[] result, final int position) {
        skin.getInverseBindMatrix(joint, inverseBindMatrix, 0);
        Transform4x4.multiply(globalMatrices, skin.getJoint(joint) * Transform4x4.MATRIX_LENGTH, inverseBindMatrix, 0,
                jointMatrix, 0);
        round(jointMatrix, 0, result, position, Transform4x4.MATRIX_LENGTH);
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
     * Checks that a pose can be blended into this one.
     *
     * @param pose pose, which can be null.
     * @param name name of the argument, for the message of the exception.
     * @throws IllegalArgumentException if the pose is null or belongs to another scene.
     */
    private void checkPose(final ScenePose pose, final String name) {
        if (pose == null || pose.scene != scene) {
            throw new IllegalArgumentException(name + " must be a pose of the same scene");
        }
    }

    /**
     * Checks that a quaternion gives a rotation.
     *
     * @param rotation array containing the quaternion, where its range fits.
     * @param offset   position of the quaternion.
     * @return norm of the quaternion.
     * @throws IllegalArgumentException if the norm of the quaternion is zero or not finite.
     */
    private static double checkQuaternion(final double[] rotation, final int offset) {
        var squaredNorm = 0.0;
        for (var i = 0; i < QUATERNION_LENGTH; i++) {
            squaredNorm += rotation[offset + i] * rotation[offset + i];
        }
        // the same condition as NodeTransform: the square root of the sum must be a positive finite value
        if (squaredNorm == 0.0 || !Double.isFinite(squaredNorm)) {
            throw new IllegalArgumentException("the norm of the rotation must be finite and not zero");
        }
        return Math.sqrt(squaredNorm);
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
