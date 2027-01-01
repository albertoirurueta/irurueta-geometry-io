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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.IOException;

/**
 * Iterator of the chunks of a source as they are in the rest pose of a scene, for writers whose output cannot hold the
 * scene.
 * <p>
 * A chunk with a node is given without node, skin, joints, morph targets and vertex animation, and with the global rest matrix of its
 * node in the scene as transform, which is the placement that a static reading of the source has. Joint matrices and
 * morph weights are not applied, and vertex animations are not evaluated. A chunk without node keeps its transform. The chunks of the source are never modified,
 * and their arrays are shared with the returned ones, so only one chunk is held at a time.
 */
class RestPoseChunkIterator implements DataChunkIterator {

    /**
     * Writer consuming the chunks.
     */
    private final GeometryWriter writer;

    /**
     * Iterator of the source.
     */
    private final DataChunkIterator source;

    /**
     * Scene that was set to the writer.
     */
    private final Scene scene;

    /**
     * References of the chunks to the scene, or null until the first chunk with a node is found.
     */
    private SceneReferences references;

    /**
     * Rest pose of the scene, or null until the first chunk with a node is found.
     */
    private ScenePose pose;

    /**
     * Constructor.
     *
     * @param writer writer consuming the chunks.
     * @param source iterator of the source.
     * @param scene  scene that was set to the writer.
     */
    RestPoseChunkIterator(final GeometryWriter writer, final DataChunkIterator source, final Scene scene) {
        this.writer = writer;
        this.source = source;
        this.scene = scene;
    }

    @Override
    public boolean hasNext() {
        return source.hasNext();
    }

    @Override
    public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
        final var chunk = source.next();
        final var skinned = chunk.getSkin() != null || chunk.getJointIndicesData() != null
                || chunk.getJointWeightsData() != null || chunk.getJointPalette() != null;
        final var morphed = chunk.areMorphTargetsAvailable();
        final var animated = chunk.isVertexAnimationAvailable();
        // the scene may not have declared what its chunks have
        if (skinned) {
            writer.reportLost(GeometryFeature.SKINNING);
        }
        if (morphed) {
            writer.reportLost(GeometryFeature.MORPH_TARGETS);
        }
        if (animated) {
            writer.reportLost(GeometryFeature.VERTEX_ANIMATIONS);
        }

        if (chunk.getNode() != null) {
            return chunk.withoutSceneReferences(restTransform(chunk));
        }
        return skinned || morphed || animated ? chunk.withoutSceneReferences(chunk.getTransform()) : chunk;
    }

    /**
     * Gets the transformation of the node of a chunk in the rest pose of the scene.
     *
     * @param chunk chunk with a node.
     * @return transformation, or null if it is the identity.
     * @throws GeometryDataException if the node is not in the scene, or its matrix cannot be a transformation.
     */
    private ProjectiveTransformation3D restTransform(final DataChunk chunk) throws GeometryDataException {
        if (references == null) {
            // the scene of the reader is only available once it has started reading
            final var sourceScene = writer.reader instanceof final AnimatableReader animatable
                    ? animatable.getScene() : null;
            references = new SceneReferences(scene, sourceScene);
            pose = new ScenePose(scene);
        }
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        pose.copyGlobalMatrix(references.nodeOf(chunk), matrix);
        return GLTFScene.transformOf(matrix);
    }
}
