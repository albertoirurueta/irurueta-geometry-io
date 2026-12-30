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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneNode;
import com.irurueta.geometry.io.SceneSkin;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves the references of the chunks that are written to the elements of the scene that is written with them.
 * <p>
 * Chunks can refer to the nodes and skins of the scene that was set, or to those of another reading of the same file,
 * which is the scene of the reader that returns the chunks (the source scene). A reference is first searched by
 * identity in the scene that was set, and then by its index in the source scene, which is only possible if both scenes
 * have the same structure: nodes with the same parents, skins with the same joints and the same number of materials.
 * A reference that cannot be resolved is an error, so that nothing is lost silently.
 * <p>
 * The materials of chunks are not checked: writers store those that are neither in {@link #materials()} nor a
 * {@link #sharedMaterial(int)} as they do without a scene.
 */
public final class SceneReferences {

    /**
     * Index returned for a chunk that does not have a node or a skin.
     */
    private static final int NONE = -1;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDINATES_PER_VERTEX = 3;

    /**
     * Mask to read a joint as unsigned.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * End of the message of a reference that cannot be resolved.
     */
    private static final String NOT_IN_SCENE = " is not in the scene";

    /**
     * End of the message of a joint out of range.
     */
    private static final String JOINTS_SUFFIX = " joints";

    /**
     * Scene that was set, whose indices are returned.
     */
    private final Scene scene;

    /**
     * Source scene if it has the same structure as the scene that was set, or null.
     */
    private final Scene matchingSource;

    /**
     * Index of each skin of the scene that was set.
     */
    private final Map<SceneSkin, Integer> skinIndices;

    /**
     * Index of each skin of the matching source scene.
     */
    private final Map<SceneSkin, Integer> sourceSkinIndices;

    /**
     * Constructor.
     *
     * @param scene       scene that was set, which is the one that is written.
     * @param sourceScene scene of the reader of the chunks, or null if it does not have one.
     * @throws IllegalArgumentException if the scene that was set is null.
     */
    public SceneReferences(final Scene scene, final Scene sourceScene) {
        if (scene == null) {
            throw new IllegalArgumentException("scene must not be null");
        }
        this.scene = scene;
        matchingSource = sourceScene != null && haveSameStructure(scene, sourceScene) ? sourceScene : null;
        skinIndices = indexSkins(scene);
        sourceSkinIndices = indexSkins(matchingSource);
    }

    /**
     * Returns the index in the scene that was set of the node of a chunk.
     *
     * @param chunk chunk being written.
     * @return index of the node, or -1 if the chunk does not have one.
     * @throws GeometryDataException if the node cannot be resolved.
     */
    public int nodeOf(final DataChunk chunk) throws GeometryDataException {
        final var node = chunk.getNode();
        if (node == null) {
            return NONE;
        }
        final var index = node.getIndex();
        if (contains(scene, node) || contains(matchingSource, node)) {
            return index;
        }
        throw new GeometryDataException("the node " + index + " of " + describe(chunk) + NOT_IN_SCENE);
    }

    /**
     * Returns the index in the scene that was set of the skin of a chunk, and checks that the joints of the chunk are
     * joints of that skin. Only joints with a weight over 0 are checked, and all of them if there are no weights.
     *
     * @param chunk chunk being written.
     * @return index of the skin, or -1 if the chunk does not have one.
     * @throws GeometryDataException if the skin cannot be resolved, if the chunk has a skin but no node, or if the
     *                               chunk has joints that its skin does not have.
     */
    public int skinOf(final DataChunk chunk) throws GeometryDataException {
        final var skin = chunk.getSkin();
        if (skin == null) {
            return NONE;
        }
        if (chunk.getNode() == null) {
            throw new GeometryDataException(describe(chunk) + " has a skin but no node");
        }
        var index = skinIndices.get(skin);
        if (index == null) {
            index = sourceSkinIndices.get(skin);
        }
        if (index == null) {
            throw new GeometryDataException("the skin of " + describe(chunk) + NOT_IN_SCENE);
        }
        checkJoints(chunk, scene.getSkins().get(index).getJointCount());
        return index;
    }

    /**
     * Returns the materials of the scene to be written, in the order of the scene. They are those of the scene that
     * was set, so a material that was replaced or edited in it is the one that is written.
     *
     * @return materials of the scene.
     */
    public List<Material> materials() {
        return scene.getMaterials();
    }

    /**
     * Returns the material that the chunks of the reader share for a material of the scene. It is the material at the
     * same index of the source scene if it has the same structure as the scene that was set, and otherwise the
     * material of the scene that was set. A writer must give its chunks the index of the material of the scene, and
     * must only write the texture maps that this material has, because a texture that could not be written was removed
     * from it and is not in the output.
     *
     * @param index index of a material of {@link #materials()}.
     * @return material that chunks share for that index.
     */
    public Material sharedMaterial(final int index) {
        return (matchingSource != null ? matchingSource : scene).getMaterials().get(index);
    }

    /**
     * Checks that the palette and the joint indices of a chunk refer to joints of its skin.
     *
     * @param chunk      chunk being written.
     * @param jointCount number of joints of the skin.
     * @throws GeometryDataException if a joint or a position of the palette is out of range.
     */
    private static void checkJoints(final DataChunk chunk, final int jointCount) throws GeometryDataException {
        final var palette = chunk.getJointPalette();
        if (palette != null) {
            for (final var joint : palette) {
                if (joint < 0 || joint >= jointCount) {
                    throw new GeometryDataException("the palette of " + describe(chunk) + " has the joint " + joint
                            + ", but its skin has " + jointCount + JOINTS_SUFFIX);
                }
            }
        }
        final var joints = chunk.getJointIndicesData();
        if (joints == null) {
            return;
        }
        final var weights = chunk.getJointWeightsData();
        final var limit = palette != null ? palette.length : jointCount;
        for (var i = 0; i < joints.length; i++) {
            final var joint = joints[i] & UNSIGNED_SHORT_MASK;
            if (joint >= limit && (weights == null || weights[i] > 0.0f)) {
                throw new GeometryDataException(describe(chunk) + " has the joint index " + joint + ", but its "
                        + (palette != null ? "palette" : "skin") + " has " + limit + JOINTS_SUFFIX);
            }
        }
    }

    /**
     * Indicates if a node is an instance of a scene.
     *
     * @param owner scene, which can be null.
     * @param node  node to be searched.
     * @return true if the node belongs to the scene.
     */
    private static boolean contains(final Scene owner, final SceneNode node) {
        return owner != null && node.getIndex() < owner.getNodeCount() && owner.getNode(node.getIndex()) == node;
    }

    /**
     * Describes a chunk for an error message.
     *
     * @param chunk chunk to be described.
     * @return description of the chunk.
     */
    private static String describe(final DataChunk chunk) {
        final var name = chunk.getName();
        if (name != null) {
            return "the chunk \"" + name + "\"";
        }
        final var coordinates = chunk.getVerticesCoordinatesData();
        return "a chunk without name with " + (coordinates != null ? coordinates.length / COORDINATES_PER_VERTEX : 0)
                + " vertices";
    }

    /**
     * Indicates if two scenes have nodes with the same parents, skins with the same joints and the same number of
     * materials.
     *
     * @param first  first scene.
     * @param second second scene.
     * @return true if the structures are equal.
     */
    private static boolean haveSameStructure(final Scene first, final Scene second) {
        if (first.getNodeCount() != second.getNodeCount() || first.getSkins().size() != second.getSkins().size()
                || first.getMaterials().size() != second.getMaterials().size()) {
            return false;
        }
        for (var i = 0; i < first.getNodeCount(); i++) {
            if (parentOf(first.getNode(i)) != parentOf(second.getNode(i))) {
                return false;
            }
        }
        for (var i = 0; i < first.getSkins().size(); i++) {
            if (!haveSameJoints(first.getSkins().get(i), second.getSkins().get(i))) {
                return false;
            }
        }
        return true;
    }

    /**
     * Indicates if two skins have the same joints in the same order.
     *
     * @param first  first skin.
     * @param second second skin.
     * @return true if the joints are equal.
     */
    private static boolean haveSameJoints(final SceneSkin first, final SceneSkin second) {
        if (first.getJointCount() != second.getJointCount()) {
            return false;
        }
        for (var i = 0; i < first.getJointCount(); i++) {
            if (first.getJoint(i) != second.getJoint(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Maps each skin of a scene to its index.
     *
     * @param owner scene, which can be null.
     * @return indices of the skins by instance.
     */
    private static Map<SceneSkin, Integer> indexSkins(final Scene owner) {
        final var result = new IdentityHashMap<SceneSkin, Integer>();
        if (owner != null) {
            final var skins = owner.getSkins();
            for (var i = 0; i < skins.size(); i++) {
                result.putIfAbsent(skins.get(i), i);
            }
        }
        return result;
    }

    /**
     * Returns the index of the parent of a node.
     *
     * @param node node.
     * @return index of its parent, or -1 if it is a root.
     */
    private static int parentOf(final SceneNode node) {
        final var parent = node.getParent();
        return parent != null ? parent.getIndex() : NONE;
    }
}
