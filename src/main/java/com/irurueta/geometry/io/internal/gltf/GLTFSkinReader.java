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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneSkin;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reads the skins of a glTF document that the meshes of a scene use, as {@link SceneSkin} instances of that scene.
 * <p>
 * A skin is used when a node that the scene reaches has a mesh and refers to it. The other skins are not converted nor
 * checked beyond what {@link GLTFDocument#readSkins()} checks, because a file can have several scenes and their joints
 * may not exist in the one that is read.
 * <p>
 * The inverse bind matrices go from the space of the mesh to the space of each joint in the bind pose. They are read by
 * blocks, and only one for each joint.
 * <p>
 * Instances are not thread safe.
 */
public final class GLTFSkinReader {

    /**
     * Number of values of a 4x4 matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of matrices read at a time from an accessor.
     */
    private static final int BLOCK_SIZE = 1024;

    /**
     * Start of the messages about an accessor, after the skin that uses it.
     */
    private static final String ACCESSOR = ": the accessor ";

    /**
     * Unit of the number of joints in the messages.
     */
    private static final String JOINTS = " joints";

    /**
     * Document that describes the skins.
     */
    private final GLTFDocument document;

    /**
     * Opens the accessors of the inverse bind matrices.
     */
    private final GLTFAccessors accessors;

    /**
     * Scene of the document and position of each of its nodes in it.
     */
    private final GLTFScene.Hierarchy hierarchy;

    /**
     * Constructor.
     *
     * @param document  document that describes the skins.
     * @param buffers   source of the data of the buffers.
     * @param hierarchy scene of the document and position of each of its nodes in it.
     * @throws IllegalArgumentException if an argument is null.
     */
    public GLTFSkinReader(final GLTFDocument document, final GLTFBuffers buffers,
                          final GLTFScene.Hierarchy hierarchy) {
        if (document == null || buffers == null || hierarchy == null) {
            throw new IllegalArgumentException("document, buffers and hierarchy must not be null");
        }
        this.document = document;
        accessors = new GLTFAccessors(document, buffers);
        this.hierarchy = hierarchy;
    }

    /**
     * Reads the skins of the document. It moves the file accesses of the document and its buffers.
     *
     * @param attributes attributes of the nodes of the asset, in the order of the document; empty when the asset has no
     *                   nodes.
     * @return one element for each skin of the document, null for those that no reached node with a mesh uses. Its
     * joints and skeleton root are indices of nodes of the scene; a root that the scene does not reach is
     * {@link SceneSkin#NO_SKELETON_ROOT}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the skins are not valid, or a used skin has more than
     *                               {@link SceneSkin#MAX_JOINTS} joints, a joint that the scene does not reach, or an
     *                               accessor of inverse bind matrices that is not of type {@code MAT4} of floats, has
     *                               fewer elements than joints or values that are not finite, or cannot be read.
     */
    public List<SceneSkin> read(final List<GLTFDocument.NodeAttributes> attributes)
            throws IOException, GeometryDataException {
        final var skins = document.readSkins();
        final var used = new boolean[skins.size()];
        final var nodes = document.getNodes();
        final var sceneNodes = hierarchy.sceneNodes();
        for (var i = 0; i < attributes.size(); i++) {
            final var skin = attributes.get(i).skin();
            if (skin >= 0 && sceneNodes[i] != GLTFScene.NONE && nodes.get(i).mesh() >= 0) {
                used[skin] = true;
            }
        }

        final var result = new ArrayList<SceneSkin>(skins.size());
        for (var i = 0; i < used.length; i++) {
            result.add(used[i] ? convert(skins.get(i), "skins[" + i + "]") : null);
        }
        return Collections.unmodifiableList(result);
    }

    /**
     * Converts a skin of the document into a skin of the scene.
     *
     * @param skin  skin of the document.
     * @param owner description of the skin for the messages.
     * @return skin of the scene.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the skin is not valid.
     */
    private SceneSkin convert(final GLTFDocument.Skin skin, final String owner)
            throws IOException, GeometryDataException {
        final var nodes = skin.joints();
        if (nodes.length > SceneSkin.MAX_JOINTS) {
            throw new GeometryDataException(owner + " has more than " + SceneSkin.MAX_JOINTS + JOINTS);
        }
        final var sceneNodes = hierarchy.sceneNodes();
        final var joints = new int[nodes.length];
        for (var i = 0; i < nodes.length; i++) {
            joints[i] = sceneNodes[nodes[i]];
            if (joints[i] == GLTFScene.NONE) {
                throw new GeometryDataException(owner + ": the joint node " + nodes[i] + " is not in the scene");
            }
        }
        // a node that is not reached is -1, which is also the value of a skin without skeleton root
        final var root = skin.skeleton() < 0 || sceneNodes[skin.skeleton()] == GLTFScene.NONE
                ? SceneSkin.NO_SKELETON_ROOT : sceneNodes[skin.skeleton()];
        final var matrices = skin.inverseBindMatrices() < 0
                ? null : readMatrices(skin.inverseBindMatrices(), joints.length, owner);
        return new SceneSkin(skin.name(), joints, matrices, root);
    }

    /**
     * Reads the inverse bind matrices of the joints of a skin.
     *
     * @param index  index of the accessor.
     * @param joints number of joints.
     * @param owner  description of the skin for the messages.
     * @return 16 values for each joint, in column-major order.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    private double[] readMatrices(final int index, final int joints, final String owner)
            throws IOException, GeometryDataException {
        final var accessor = document.getAccessors().get(index);
        if (!GLTFFormat.TYPE_MAT4.equals(accessor.type())
                || accessor.componentType() != GLTFFormat.COMPONENT_TYPE_FLOAT) {
            throw new GeometryDataException(owner + ACCESSOR + index
                    + " of inverse bind matrices must be of type MAT4 of floats");
        }
        if (accessor.count() < joints) {
            throw new GeometryDataException(owner + ACCESSOR + index + " has " + accessor.count()
                    + " inverse bind matrices for " + joints + JOINTS);
        }

        final var reader = accessors.open(index, GLTFFormat.TYPE_MAT4, accessor.count());
        final var result = new double[joints * MATRIX_LENGTH];
        final var block = new float[Math.min(joints, BLOCK_SIZE) * MATRIX_LENGTH];
        for (var start = 0; start < joints; start += BLOCK_SIZE) {
            final var n = Math.min(BLOCK_SIZE, joints - start);
            reader.readFloats(start, n, block, 0);
            for (var i = 0; i < n * MATRIX_LENGTH; i++) {
                if (!Float.isFinite(block[i])) {
                    throw new GeometryDataException(owner + ACCESSOR + index + " has values that are not finite");
                }
                result[start * MATRIX_LENGTH + i] = block[i];
            }
        }
        return result;
    }
}
