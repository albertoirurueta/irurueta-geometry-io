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

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneSkin;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link SceneReferences}.
 */
class SceneReferencesTest {

    /**
     * Name of the chunks.
     */
    private static final String CHUNK_NAME = "arm";

    /**
     * Number of nodes of the sample scene.
     */
    private static final int NODE_COUNT = 3;

    /**
     * Index of the node of the chunks.
     */
    private static final int NODE = 2;

    /**
     * Index of the skin of the chunks.
     */
    private static final int SKIN = 0;

    /**
     * Index returned without node or skin.
     */
    private static final int NONE = -1;

    /**
     * Joint that the skin does not have.
     */
    private static final short FOREIGN_JOINT = 2;

    /**
     * A chunk of the same instance of the scene that was set is resolved without a source scene.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void nodeOf_whenSameInstance_returnsIndex() throws GeometryDataException {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);

        assertEquals(NODE, references.nodeOf(chunk));
        assertEquals(SKIN, references.skinOf(chunk));
        assertSame(scene.getMaterials(), references.materials());
    }

    /**
     * A chunk of another reading with the same structure is resolved by index, and the shared material is that of the
     * source.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void nodeOf_whenEqualStructureFromAnotherReading_returnsIndex() throws GeometryDataException {
        final var scene = createScene();
        final var source = createScene();
        final var references = new SceneReferences(scene, source);
        final var chunk = createChunk(source);

        assertEquals(NODE, references.nodeOf(chunk));
        assertEquals(SKIN, references.skinOf(chunk));
        assertSame(source.getMaterials().getFirst(), references.sharedMaterial(0));
    }

    /**
     * An edited copy with one more animation keeps the structure, so chunks of the source are resolved.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void nodeOf_whenEditedCopyHasOneMoreAnimation_returnsIndex() throws GeometryDataException {
        final var builder = createBuilder(NODE_COUNT);
        builder.addAnimation(new Animation("wave", List.of()));
        final var scene = builder.build();
        final var source = createScene();
        final var references = new SceneReferences(scene, source);
        final var chunk = createChunk(source);

        assertEquals(NODE, references.nodeOf(chunk));
        assertEquals(SKIN, references.skinOf(chunk));
        assertSame(source.getMaterials().getFirst(), references.sharedMaterial(0));
    }

    /**
     * A source with another structure does not resolve its nodes and skins, but the nodes of the scene still are.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void nodeOf_whenDifferentStructure_throwsGeometryDataException() throws GeometryDataException {
        final var scene = createScene();
        final var source = createBuilder(NODE_COUNT + 1).build();
        final var references = new SceneReferences(scene, source);
        final var chunk = createChunk(source);

        final var exception = assertThrows(GeometryDataException.class, () -> references.nodeOf(chunk));
        assertTrue(exception.getMessage().contains(CHUNK_NAME));
        assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
        assertSame(scene.getMaterials(), references.materials());
        assertEquals(NODE, references.nodeOf(createChunk(scene)));
    }

    /**
     * Another parent, other joints or another number of materials or skins are different structures.
     */
    @Test
    void sharedMaterial_whenParentsJointsMaterialsOrSkinsDiffer_returnsThatOfTheScene() {
        final var scene = createScene();

        final var otherParent = new Scene.Builder();
        final var root = otherParent.addNode(null, NONE, NodeTransform.IDENTITY);
        otherParent.addNode(null, root, NodeTransform.IDENTITY);
        otherParent.addNode(null, root, NodeTransform.IDENTITY);
        otherParent.addMaterial(new Material());
        otherParent.addSkin(createSkin(1, 2));

        final var otherJoints = createNodes(NODE_COUNT);
        otherJoints.addMaterial(new Material());
        otherJoints.addSkin(createSkin(0, 2));

        final var otherJointCount = createNodes(NODE_COUNT);
        otherJointCount.addMaterial(new Material());
        otherJointCount.addSkin(createSkin(1));

        final var otherMaterials = createNodes(NODE_COUNT);
        otherMaterials.addSkin(createSkin(1, 2));

        final var otherSkins = createNodes(NODE_COUNT);
        otherSkins.addMaterial(new Material());

        for (final var builder : List.of(otherParent, otherJoints, otherJointCount, otherMaterials, otherSkins)) {
            assertSame(scene.getMaterials().getFirst(),
                    new SceneReferences(scene, builder.build()).sharedMaterial(0));
        }
    }

    /**
     * The materials to write are those of the scene that was set, also when the source scene has the same structure,
     * so that an edited material is written.
     */
    @Test
    void materials_whenEqualStructureFromAnotherReading_returnsThoseOfTheScene() {
        final var scene = createScene();

        final var references = new SceneReferences(scene, createScene());

        assertSame(scene.getMaterials(), references.materials());
    }

    /**
     * The material that chunks share is the one of the source scene when it has the same structure.
     */
    @Test
    void sharedMaterial_whenEqualStructureFromAnotherReading_returnsThatOfTheSource() {
        final var source = createScene();

        final var references = new SceneReferences(createScene(), source);

        assertSame(source.getMaterials().getFirst(), references.sharedMaterial(0));
    }

    /**
     * Without a source scene, the material that chunks share is the one of the scene that was set.
     */
    @Test
    void sharedMaterial_whenNoSource_returnsThatOfTheScene() {
        final var scene = createScene();

        final var references = new SceneReferences(scene, null);

        assertSame(scene.getMaterials().getFirst(), references.sharedMaterial(0));
    }

    /**
     * A chunk without node has neither node nor skin.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void nodeOf_whenChunkWithoutNode_returnsNone() throws GeometryDataException {
        final var references = new SceneReferences(createScene(), null);
        final var chunk = new DataChunk();

        assertEquals(NONE, references.nodeOf(chunk));
        assertEquals(NONE, references.skinOf(chunk));
    }

    /**
     * A node of an unrelated scene is rejected.
     */
    @Test
    void nodeOf_whenForeignNode_throwsGeometryDataException() {
        final var references = new SceneReferences(createScene(), createScene());
        final var chunk = createChunk(createScene());

        final var exception = assertThrows(GeometryDataException.class, () -> references.nodeOf(chunk));
        assertTrue(exception.getMessage().contains(CHUNK_NAME));
    }

    /**
     * A skin of an unrelated scene is rejected.
     */
    @Test
    void skinOf_whenForeignSkin_throwsGeometryDataException() {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);
        chunk.setSkin(createSkin(1, 2));

        final var exception = assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
        assertTrue(exception.getMessage().contains(CHUNK_NAME));
    }

    /**
     * A material that is not in the scene is not an error, and the materials of the scene do not change.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void materials_whenChunkHasForeignMaterial_returnsThoseOfTheScene() throws GeometryDataException {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);
        chunk.setMaterial(new Material());

        assertEquals(NODE, references.nodeOf(chunk));
        assertEquals(SKIN, references.skinOf(chunk));
        assertSame(scene.getMaterials(), references.materials());
    }

    /**
     * A skinned chunk without node is rejected, and the message describes a chunk without name.
     */
    @Test
    void skinOf_whenSkinWithoutNode_throwsGeometryDataException() {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = new DataChunk();
        chunk.setSkin(scene.getSkins().getFirst());
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});

        final var exception = assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
        assertTrue(exception.getMessage().contains("1 vertices"));
    }

    /**
     * A joint with a weight that the skin does not have is rejected.
     */
    @Test
    void skinOf_whenJointOutOfSkin_throwsGeometryDataException() {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);
        chunk.setJointIndicesData(new short[]{0, FOREIGN_JOINT});

        assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
        chunk.setJointWeightsData(null);
        assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
    }

    /**
     * A joint without weight is not used, so it can have any index.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void skinOf_whenJointOutOfSkinHasNoWeight_returnsIndex() throws GeometryDataException {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);
        chunk.setJointIndicesData(new short[]{0, FOREIGN_JOINT});
        chunk.setJointWeightsData(new float[]{1.0f, 0.0f});

        assertEquals(SKIN, references.skinOf(chunk));
    }

    /**
     * Joint indices are positions in the palette, whose values are joints of the skin.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void skinOf_whenPalette_checksJointsThroughIt() throws GeometryDataException {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);
        chunk.setJointIndicesData(new short[]{0, 0});
        chunk.setJointPalette(new int[]{1});

        assertEquals(SKIN, references.skinOf(chunk));
        chunk.setJointIndicesData(new short[]{0, 1});
        assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
        chunk.setJointPalette(new int[]{1, FOREIGN_JOINT});
        assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
        chunk.setJointPalette(new int[]{NONE, 0});
        assertThrows(GeometryDataException.class, () -> references.skinOf(chunk));
    }

    /**
     * A skinned chunk without joints is accepted.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void skinOf_whenChunkHasNoJoints_returnsIndex() throws GeometryDataException {
        final var scene = createScene();
        final var references = new SceneReferences(scene, null);
        final var chunk = createChunk(scene);
        chunk.setJointIndicesData(null);

        assertEquals(SKIN, references.skinOf(chunk));
    }

    /**
     * The scene that was set is required.
     */
    @Test
    void constructor_whenSceneIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new SceneReferences(null, null));
    }

    /**
     * Creates a builder of a chain of nodes.
     *
     * @param nodeCount number of nodes.
     * @return builder.
     */
    private static Scene.Builder createNodes(final int nodeCount) {
        final var builder = new Scene.Builder();
        for (var i = 0; i < nodeCount; i++) {
            builder.addNode(null, i - 1, NodeTransform.IDENTITY);
        }
        return builder;
    }

    /**
     * Creates a builder of the sample scene, with a chain of nodes, one material and one skin.
     *
     * @param nodeCount number of nodes.
     * @return builder.
     */
    private static Scene.Builder createBuilder(final int nodeCount) {
        final var builder = createNodes(nodeCount);
        builder.addMaterial(new Material());
        builder.addSkin(createSkin(1, 2));
        return builder;
    }

    /**
     * Creates the sample scene.
     *
     * @return scene.
     */
    private static Scene createScene() {
        return createBuilder(NODE_COUNT).build();
    }

    /**
     * Creates a skin.
     *
     * @param joints nodes of the joints.
     * @return skin.
     */
    private static SceneSkin createSkin(final int... joints) {
        return new SceneSkin(null, joints, null, NONE);
    }

    /**
     * Creates a skinned chunk of a scene.
     *
     * @param scene scene.
     * @return chunk.
     */
    private static DataChunk createChunk(final Scene scene) {
        final var chunk = new DataChunk();
        chunk.setName(CHUNK_NAME);
        chunk.setNode(scene.getNode(NODE));
        chunk.setSkin(scene.getSkins().get(SKIN));
        chunk.setInfluencesPerVertex(2);
        chunk.setJointIndicesData(new short[]{0, 1});
        chunk.setJointWeightsData(new float[]{0.5f, 0.5f});
        return chunk;
    }
}
