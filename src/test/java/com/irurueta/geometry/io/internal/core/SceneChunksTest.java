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
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneSkin;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/**
 * Tests of {@link SceneChunks}.
 */
class SceneChunksTest {

    /**
     * Index of a node or skin that is not in the scene.
     */
    private static final int MISSING = 5;

    /**
     * Value of a chunk without node or skin.
     */
    private static final int NONE = -1;

    /**
     * Index of a joint that is not in the skin.
     */
    private static final short FOREIGN_JOINT = 7;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDINATES = 3;

    /**
     * Number of vertices of the chunk that uses too many joints.
     */
    private static final int VERTICES = 4;

    /**
     * Limit of joints that is less than the joints of that chunk.
     */
    private static final int MAX_JOINTS = 3;

    /**
     * Checks that the node and skin of the stored indices are returned.
     *
     * @throws Exception if they cannot be found.
     */
    @Test
    void nodeOf_whenIndicesAreInScene_returnsNodeAndSkin() throws Exception {
        final var scene = scene();
        final var animation = animation(0, 0);

        assertSame(scene.getNode(0), SceneChunks.nodeOf(scene, animation));
        assertSame(scene.getSkins().getFirst(), SceneChunks.skinOf(scene, animation));
    }

    /**
     * Checks that a chunk without animation data, node or skin gets none.
     *
     * @throws Exception if the lookup fails.
     */
    @Test
    void nodeOf_whenThereIsNoReference_returnsNull() throws Exception {
        assertNull(SceneChunks.nodeOf(null, null));
        assertNull(SceneChunks.skinOf(null, null));
        assertNull(SceneChunks.nodeOf(null, animation(NONE, NONE)));
        assertNull(SceneChunks.skinOf(null, animation(NONE, NONE)));
    }

    /**
     * Checks that a node that is not in the scene, or without scene, is rejected.
     */
    @Test
    void nodeOf_whenNodeIsNotInScene_throwsGeometryDataException() {
        final var scene = scene();

        assertThrows(GeometryDataException.class, () -> SceneChunks.nodeOf(scene, animation(MISSING, NONE)));
        assertThrows(GeometryDataException.class, () -> SceneChunks.nodeOf(null, animation(0, NONE)));
    }

    /**
     * Checks that a skin that is not in the scene, or without scene or node, is rejected.
     */
    @Test
    void skinOf_whenSkinCannotBeUsed_throwsGeometryDataException() {
        final var scene = scene();

        assertThrows(GeometryDataException.class, () -> SceneChunks.skinOf(scene, animation(0, MISSING)));
        assertThrows(GeometryDataException.class, () -> SceneChunks.skinOf(null, animation(0, 0)));
        assertThrows(GeometryDataException.class, () -> SceneChunks.skinOf(scene, animation(NONE, 0)));
    }

    /**
     * Checks that the node and skin are set, and that null ones leave the chunk as it is.
     */
    @Test
    void place_whenNodeAndSkinAreGiven_setsThem() {
        final var scene = scene();
        final var chunk = new DataChunk();

        SceneChunks.place(chunk, null, null);
        assertNull(chunk.getNode());
        assertNull(chunk.getSkin());

        SceneChunks.place(chunk, scene.getNode(0), scene.getSkins().getFirst());
        assertSame(scene.getNode(0), chunk.getNode());
        assertSame(scene.getSkins().getFirst(), chunk.getSkin());
    }

    /**
     * Checks that joints of the palette, or joints with weight, must be in the skin.
     */
    @Test
    void checkJoints_whenJointIsNotInSkin_throwsGeometryDataException() {
        final var skin = scene().getSkins().getFirst();
        final var withPalette = skinnedChunk((short) 0, 1.0f);
        withPalette.setJointPalette(new int[]{FOREIGN_JOINT});

        assertThrows(GeometryDataException.class, () -> SceneChunks.checkJoints(withPalette, skin));
        assertThrows(GeometryDataException.class,
                () -> SceneChunks.checkJoints(skinnedChunk(FOREIGN_JOINT, 1.0f), skin));
    }

    /**
     * Checks that valid joints, joints without weight, chunks without joints and a null skin are accepted.
     */
    @Test
    void checkJoints_whenNothingIsWrong_doesNotThrow() {
        final var skin = scene().getSkins().getFirst();
        final var withPalette = skinnedChunk((short) 0, 1.0f);
        withPalette.setJointPalette(new int[]{0});

        assertDoesNotThrow(() -> SceneChunks.checkJoints(withPalette, skin));
        assertDoesNotThrow(() -> SceneChunks.checkJoints(skinnedChunk(FOREIGN_JOINT, 0.0f), skin));
        assertDoesNotThrow(() -> SceneChunks.checkJoints(new DataChunk(), skin));
        assertDoesNotThrow(() -> SceneChunks.checkJoints(skinnedChunk(FOREIGN_JOINT, 1.0f), null));
    }

    /**
     * Checks that a chunk is converted to the influences of the settings, with a palette only if joints are limited.
     *
     * @throws Exception if the chunk cannot be adapted.
     */
    @Test
    void adapt_whenChunkFits_convertsInfluencesAndCompactsPalette() throws Exception {
        final var skin = scene().getSkins().getFirst();
        final var settings = new AnimationSettings();
        final var chunk = skinnedChunk((short) 0, 1.0f);

        assertTrue(SceneChunks.adapt(chunk, skin, settings));
        assertEquals(settings.getInfluencesPerVertex(), chunk.getInfluencesPerVertex());
        assertNull(chunk.getJointPalette());

        settings.setMaxJointsInChunk(3 * settings.getInfluencesPerVertex());
        assertTrue(SceneChunks.adapt(chunk, skin, settings));
        assertArrayEquals(new int[]{0}, chunk.getJointPalette());
    }

    /**
     * Checks that a chunk with more joints than the limit is reported.
     *
     * @throws Exception if the chunk cannot be adapted.
     */
    @Test
    void adapt_whenChunkUsesTooManyJoints_returnsFalse() throws Exception {
        final var settings = new AnimationSettings();
        settings.setInfluencesPerVertex(1);
        settings.setMaxJointsInChunk(MAX_JOINTS);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[COORDINATES * VERTICES]);
        chunk.setInfluencesPerVertex(1);
        chunk.setJointIndicesData(new short[]{0, 1, 2, 3});
        chunk.setJointWeightsData(new float[]{1.0f, 1.0f, 1.0f, 1.0f});

        assertFalse(SceneChunks.adapt(chunk, null, settings));
    }

    /**
     * Checks that the splitter gets the influences, palette, settings and morph targets of the chunk.
     *
     * @throws Exception if the splitter cannot be configured.
     */
    @Test
    void configure_whenChunkIsSkinned_setsInfluencesAndLimits() throws Exception {
        final var splitter = mock(ChunkSplitter.class);
        final var joints = new ChunkSplitter.StoredArray(0, Short.BYTES, 1, 1);
        final var weights = new ChunkSplitter.StoredArray(0, Float.BYTES, 1, 1);
        final var palette = new int[]{0};
        final var settings = new AnimationSettings();
        settings.setMaxJointsInChunk(3 * settings.getInfluencesPerVertex());

        SceneChunks.configure(splitter, new StoredAnimation(0, 0, palette, joints, weights, List.of()), settings);

        verify(splitter).setInfluences(joints, weights);
        verify(splitter).setStoredPalette(palette);
        verify(splitter).setInfluencesPerVertex(settings.getInfluencesPerVertex());
        verify(splitter).setMaxJoints(settings.getMaxJointsInChunk());
        verify(splitter).setMorphTargets(List.of());
        verifyNoMoreInteractions(splitter);
    }

    /**
     * Checks that the splitter of a chunk without joints only gets its morph targets.
     *
     * @throws Exception if the splitter cannot be configured.
     */
    @Test
    void configure_whenChunkIsNotSkinned_setsOnlyMorphTargets() throws Exception {
        final var splitter = mock(ChunkSplitter.class);

        SceneChunks.configure(splitter, animation(0, NONE), new AnimationSettings());

        verify(splitter).setMorphTargets(List.of());
        verifyNoMoreInteractions(splitter);
    }

    /**
     * Creates a scene with a node and a skin of one joint.
     *
     * @return a new scene.
     */
    private static Scene scene() {
        final var builder = new Scene.Builder();
        final var node = builder.addNode("node", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addSkin(new SceneSkin("skin", new int[]{node}, null, SceneSkin.NO_SKELETON_ROOT));
        return builder.build();
    }

    /**
     * Creates the animation data of a chunk without arrays.
     *
     * @param node index of the node.
     * @param skin index of the skin.
     * @return the animation data.
     */
    private static StoredAnimation animation(final int node, final int skin) {
        return new StoredAnimation(node, skin, null, null, null, List.of());
    }

    /**
     * Creates a chunk of one vertex with one influence.
     *
     * @param joint  joint of the influence.
     * @param weight weight of the influence.
     * @return a new chunk.
     */
    private static DataChunk skinnedChunk(final short joint, final float weight) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[COORDINATES]);
        chunk.setInfluencesPerVertex(1);
        chunk.setJointIndicesData(new short[]{joint});
        chunk.setJointWeightsData(new float[]{weight});
        return chunk;
    }
}
