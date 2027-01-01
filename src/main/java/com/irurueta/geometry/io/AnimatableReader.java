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
package com.irurueta.geometry.io;

/**
 * A reader that can give the node hierarchy of a file instead of flattening it, so that a renderer can animate it. A
 * caller finds out if a reader supports it with {@code reader instanceof AnimatableReader}.
 * <p>
 * Animated reading is disabled by default, and then chunks have the node transformations applied to their data. When
 * it is enabled before {@link GeometryReader#read()}, the chunks keep their vertices and bounding box in the space of
 * their mesh and refer to their node with {@link DataChunk#getNode()}, while {@link DataChunk#getTransform()} is the
 * global matrix of that node in the rest pose (null for the identity). A renderer uses the matrix of a
 * {@link ScenePose} of the scene instead of that transform, never both.
 * <p>
 * The scene also has the animations of the file (see {@link Scene#getAnimations()}), which an {@link AnimationSampler}
 * plays. Times are in seconds, angles in radians, quaternions are (a, b, c, d), scalar first, and matrices are
 * column-major. When the format defines them, the scene also has the cameras (see {@link Scene#getCameras()}), the
 * visibility of the nodes and the materials (see {@link Scene#getMaterials()}), which are the instances that the chunks
 * share, so a renderer gets the index of the material of a chunk with
 * {@code scene.getMaterialIndex(chunk.getMaterial())}. Hidden nodes still give their chunks: a renderer skips those
 * that {@link ScenePose#isGlobalVisible(int)} reports as hidden. Which properties and interpolations are read, and
 * which channels are skipped, depends on the format and is documented by each reader. Keyframes are held in the heap,
 * so their memory grows with the number of keyframes of the file. When animated reading is disabled, animations,
 * cameras, visibility, skins and morph targets are not read.
 * <p>
 * The readers that support it are {@link GLTFReader}, {@link COLLADAReader}, {@link USDZReader}, {@link BinaryReader}
 * and {@link JsonReader}. The first three read everything described here that their format defines (the morph targets
 * of COLLADA change positions but not normals, COLLADA has no visibility of nodes, and USD is only read from text
 * layers). The last two read everything
 * described here from files of version 3 of the binary format and version 2 of the JSON one that have been written with
 * a scene (see {@link GeometryWriter#setScene(Scene)}); their other files have no scene. A static reading of any of them
 * skips animations without parsing them.
 * <p>
 * When the format defines them, the scene also has the skins of the file (see {@link Scene#getSkins()}). A skinned
 * chunk refers to its skin with {@link DataChunk#getSkin()}, and each of its vertices has
 * {@link #getInfluencesPerVertex()} pairs of joint and weight (see {@link DataChunk#getJointIndicesData()} and
 * {@link DataChunk#getJointWeightsData()}). Its vertices, normals and bounding box are those of the bind shape, in the
 * space of the mesh. The joint matrices of {@link ScenePose#getJointMatrices(SceneSkin, float[], int)} go from that
 * space to the space of the scene, so a renderer must not apply the matrix of the node of a skinned chunk to it,
 * although that node still decides its visibility.
 * <p>
 * When the format defines them, chunks also have their morph targets (see {@link DataChunk#getMorphTargets()}), with
 * the deltas of each target for their vertices, and each node with morph targets has its rest weights in the scene,
 * which animations can change. The vertices, normals and bounding box of a chunk are those of the base shape. A
 * renderer morphs them before skinning them. The deltas are held in the heap with their chunk, so its memory grows
 * with its number of vertices times its number of targets. Which attributes of a target are read, and which errors
 * there are, is documented by each reader.
 * <p>
 * Only {@link USDZReader} gives vertex animations, which have the positions and normals of the vertices of a mesh at
 * each of their frames (see {@link Scene#getVertexAnimations()} and {@link DataChunk#getVertexAnimation()}). The
 * vertices, normals and bounding box of a chunk are then those that the file gives without time, or its first frame. A
 * {@link ChunkVertexAnimator} computes the chunk at a time in the CPU: a skinning or morphing shader cannot do it,
 * because each frame has its own values for every vertex. Their frames can be in the heap or in a temporary file, so
 * the application has to {@linkplain Scene#close() close} a scene that has them; a reader never closes a scene that it
 * has returned.
 * <p>
 * A renderer that skins on the GPU can only hold a fixed number of joint matrices for each draw call, so the joints
 * that a chunk uses can be limited with {@link #setMaxJointsInChunk(int)}. There is no limit by default, and then
 * chunks have no joint palette and their joint indices are joints of the skin. With a limit, every skinned chunk has a
 * joint palette (see {@link DataChunk#getJointPalette()}) no longer than the limit, also when the skin would have
 * fitted: the palette has, in ascending order, the joints of the skin that have a weight over 0 in some vertex of the
 * chunk, and the joint indices of the chunk are positions in it, with position 0 in the places whose weight is 0. A
 * primitive that uses more joints than the limit is divided into several chunks, each with its own palette. Rigid
 * chunks have no palette. {@link ScenePose#getChunkJointMatrices(DataChunk, float[], int)} gives the matrices of a
 * chunk in the order of its palette.
 */
public interface AnimatableReader {

    /**
     * Value of {@link #getMaxJointsInChunk()} when the joints of a chunk are not limited.
     */
    int UNLIMITED_JOINTS = Integer.MAX_VALUE;

    /**
     * Indicates whether animated reading is enabled. It is false by default.
     *
     * @return true if the hierarchy of the file is kept, false if it is flattened.
     */
    boolean isAnimationEnabled();

    /**
     * Enables or disables animated reading. Disabling it also discards the scene of the last reading, without closing
     * it.
     *
     * @param animationEnabled true to keep the hierarchy of the file, false to flatten it.
     * @throws LockedException if a reading is in progress.
     */
    void setAnimationEnabled(boolean animationEnabled) throws LockedException;

    /**
     * Gets the scene of the file. It is null until {@link GeometryReader#read()} returns, and when animated reading is
     * not enabled. Because {@code read()} returns the iterator of the chunks, the scene is available before the first
     * chunk. It is kept after the reading ends and after the reader is closed, until the next call to {@code read()}.
     * A call to {@code read()} that fails leaves it null. A scene with vertex animations has to be closed by the
     * application (see {@link Scene#close()}).
     *
     * @return scene of the last file that has been read, or null.
     */
    Scene getScene();

    /**
     * Gets the number of joint influences that each vertex of a skinned chunk has. It is 4 by default, and it is only
     * used in animated reading.
     *
     * @return number of influences of each vertex, at least 1.
     */
    int getInfluencesPerVertex();

    /**
     * Sets the number of joint influences that each vertex of a skinned chunk has. Every vertex has exactly that
     * number: when a file has more for a vertex, those with the largest weights are kept, and when it has fewer, the
     * free places have joint 0 and weight 0. The weights of a vertex add up to 1. It is only used in animated reading.
     * <p>
     * A limit of joints must hold the joints of a triangle (see {@link #setMaxJointsInChunk(int)}), so to use more
     * influences than the current limit allows, the limit has to be raised first.
     *
     * @param influences number of influences of each vertex, at least 1.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the number is less than 1, or if there is a limit of joints and it is less
     *                                  than 3 times the number.
     */
    void setInfluencesPerVertex(int influences) throws LockedException;

    /**
     * Gets the maximum number of joints that a skinned chunk uses. It is {@link #UNLIMITED_JOINTS} by default, and it
     * is only used in animated reading.
     *
     * @return maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}.
     */
    int getMaxJointsInChunk();

    /**
     * Sets the maximum number of joints that a skinned chunk uses, which gives chunks a joint palette (see the
     * description of this interface). The limit cannot be less than 3 times {@link #getInfluencesPerVertex()}, which
     * are the joints that one triangle can use. {@link #UNLIMITED_JOINTS} removes the limit. It is only used in
     * animated reading.
     *
     * @param maxJoints maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the limit is less than 3 times the number of influences of each vertex.
     */
    void setMaxJointsInChunk(int maxJoints) throws LockedException;
}
