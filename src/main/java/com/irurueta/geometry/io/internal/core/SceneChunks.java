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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.AnimatableReader;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.SceneSkin;

/**
 * Links the chunks that are read from a file to the scene stored in it, and applies the settings of animated reading to
 * them. It is shared by the readers of the formats that store scenes.
 */
public final class SceneChunks {

    /**
     * Index of a node or a skin that a chunk does not have.
     */
    private static final int NONE = -1;

    /**
     * End of the message of a node or a skin that is not in the scene.
     */
    private static final String NOT_IN_SCENE = " of a chunk is not in the scene";

    /**
     * Mask to read a joint as unsigned.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private SceneChunks() {
    }

    /**
     * Gets the node of a chunk.
     *
     * @param scene     scene of the file, or null if it has none.
     * @param animation description of the animation data of the chunk, or null.
     * @return node of the scene, or null if the chunk has none.
     * @throws GeometryDataException if the node is not in the scene.
     */
    public static SceneNode nodeOf(final Scene scene, final StoredAnimation animation) throws GeometryDataException {
        if (animation == null || animation.node() == NONE) {
            return null;
        }
        final var index = animation.node();
        if (scene == null || index >= scene.getNodeCount()) {
            throw new GeometryDataException("The node " + index + NOT_IN_SCENE);
        }
        return scene.getNode(index);
    }

    /**
     * Gets the skin of a chunk.
     *
     * @param scene     scene of the file, or null if it has none.
     * @param animation description of the animation data of the chunk, or null.
     * @return skin of the scene, or null if the chunk has none.
     * @throws GeometryDataException if the skin is not in the scene, or the chunk has a skin but no node.
     */
    public static SceneSkin skinOf(final Scene scene, final StoredAnimation animation) throws GeometryDataException {
        if (animation == null || animation.skin() == NONE) {
            return null;
        }
        final var index = animation.skin();
        if (animation.node() == NONE) {
            throw new GeometryDataException("A chunk has a skin but no node");
        }
        if (scene == null || index >= scene.getSkins().size()) {
            throw new GeometryDataException("The skin " + index + NOT_IN_SCENE);
        }
        return scene.getSkins().get(index);
    }

    /**
     * Sets the node and skin of a chunk.
     *
     * @param chunk chunk to be updated.
     * @param node  node of the chunk, or null.
     * @param skin  skin of the chunk, or null.
     */
    public static void place(final DataChunk chunk, final SceneNode node, final SceneSkin skin) {
        if (node != null) {
            chunk.setNode(node);
        }
        if (skin != null) {
            chunk.setSkin(skin);
        }
    }

    /**
     * Checks that the joints of a chunk are joints of its skin: those of its palette if it has one, and otherwise those
     * of its joint indices that have a weight over 0.
     *
     * @param chunk chunk to be checked.
     * @param skin  skin of the chunk, or null, and then nothing is checked.
     * @throws GeometryDataException if a joint is not in the skin.
     */
    public static void checkJoints(final DataChunk chunk, final SceneSkin skin) throws GeometryDataException {
        if (skin == null) {
            return;
        }
        final var jointCount = skin.getJointCount();
        final var palette = chunk.getJointPalette();
        if (palette != null) {
            for (final var joint : palette) {
                if (joint >= jointCount) {
                    throw jointNotInSkin(joint);
                }
            }
            return;
        }
        final var joints = chunk.getJointIndicesData();
        if (joints == null) {
            return;
        }
        final var weights = chunk.getJointWeightsData();
        for (var i = 0; i < joints.length; i++) {
            final var joint = joints[i] & UNSIGNED_SHORT_MASK;
            if (joint >= jointCount && weights[i] > 0.0f) {
                throw jointNotInSkin(joint);
            }
        }
    }

    /**
     * Adapts a chunk held in the heap, which has its stored animation data, to the settings of animated reading: its
     * joints are checked, its influences are converted to the number of the settings and, if there is a limit of joints,
     * it gets a joint palette.
     *
     * @param chunk    chunk to be updated.
     * @param skin     skin of the chunk, or null.
     * @param settings settings of animated reading.
     * @return false if the chunk uses more joints than the limit, so that it has to be divided, true otherwise.
     * @throws GeometryDataException if the chunk has joints that its skin does not have, or its palette is not valid.
     */
    public static boolean adapt(final DataChunk chunk, final SceneSkin skin, final AnimationSettings settings)
            throws GeometryDataException {
        checkJoints(chunk, skin);
        ChunkInfluences.adapt(chunk, settings.getInfluencesPerVertex());
        final var maxJoints = settings.getMaxJointsInChunk();
        return maxJoints == AnimatableReader.UNLIMITED_JOINTS || JointPalette.compact(chunk, maxJoints);
    }

    /**
     * Gives the splitter of a stored chunk its animation data and the settings of animated reading.
     *
     * @param splitter  splitter of the stored chunk.
     * @param animation description of the animation data of the chunk.
     * @param settings  settings of animated reading.
     * @throws GeometryDataException if the chunk cannot be split.
     */
    public static void configure(final ChunkSplitter splitter, final StoredAnimation animation,
                                 final AnimationSettings settings) throws GeometryDataException {
        if (animation.joints() != null) {
            splitter.setInfluences(animation.joints(), animation.weights());
            splitter.setStoredPalette(animation.palette());
            splitter.setInfluencesPerVertex(settings.getInfluencesPerVertex());
            final var maxJoints = settings.getMaxJointsInChunk();
            if (maxJoints != AnimatableReader.UNLIMITED_JOINTS) {
                splitter.setMaxJoints(maxJoints);
            }
        }
        splitter.setMorphTargets(animation.morphTargets());
    }

    /**
     * Creates the exception of a joint that is not in the skin of its chunk.
     *
     * @param joint joint.
     * @return the exception.
     */
    private static GeometryDataException jointNotInSkin(final int joint) {
        return new GeometryDataException("Joint " + joint + " of a chunk is not in its skin");
    }
}
