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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link RestPoseChunkIterator}.
 */
class RestPoseChunkIteratorTest {

    /**
     * Translation along X of the parent node.
     */
    private static final double PARENT_TRANSLATION = 2.0;

    /**
     * Translation along Y of the child node.
     */
    private static final double CHILD_TRANSLATION = 3.0;

    /**
     * Translation of the transform that a chunk has before it is placed.
     */
    private static final double CHUNK_TRANSLATION = 7.0;

    /**
     * Index of the node at the origin.
     */
    private static final int ORIGIN_NODE = 0;

    /**
     * Index of the child node.
     */
    private static final int CHILD_NODE = 2;

    /**
     * Size of a homogeneous matrix.
     */
    private static final int HOMOGENEOUS_SIZE = 4;

    /**
     * Tolerance of the elements of transforms.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Number of chunks that have a single skinning element.
     */
    private static final int SINGLE_SKINNING_CHUNKS = 3;

    /**
     * Writer consuming the chunks.
     */
    private GeometryWriter writer;

    /**
     * Scene set to the writer.
     */
    private Scene scene;

    /**
     * Creates the writer and the scene.
     */
    @BeforeEach
    void setUp() {
        writer = mock(GeometryWriter.class);
        final var builder = new Scene.Builder();
        builder.addNode("origin", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var parent = builder.addNode("parent", Scene.NO_PARENT, translation(PARENT_TRANSLATION, 0.0));
        builder.addNode("child", parent, translation(0.0, CHILD_TRANSLATION));
        scene = builder.build();
    }

    /**
     * Checks that the iterator of the source says if there are more chunks.
     */
    @Test
    void hasNext_whenSourceHasNext_returnsItsValue() {
        final var source = mock(DataChunkIterator.class);
        when(source.hasNext()).thenReturn(true, false);
        final var iterator = new RestPoseChunkIterator(writer, source, scene);

        assertTrue(iterator.hasNext());
        assertFalse(iterator.hasNext());
    }

    /**
     * Checks that a chunk of a node gets its global matrix and shares its arrays.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenChunkHasNode_givesCopyWithGlobalMatrix() throws Exception {
        final var chunk = chunk();
        final var node = scene.getNode(CHILD_NODE);
        chunk.setNode(node);
        chunk.setTransform(transform(CHUNK_TRANSLATION, 0.0));

        final var result = iterator(chunk).next();

        assertNotSame(chunk, result);
        assertNull(result.getNode());
        assertSame(chunk.getVerticesCoordinatesData(), result.getVerticesCoordinatesData());
        assertArrayEquals(transform(PARENT_TRANSLATION, CHILD_TRANSLATION).asMatrix().toArray(),
                result.getTransform().asMatrix().toArray(), TOLERANCE);
        assertSame(node, chunk.getNode());
        verify(writer, never()).reportLost(any());
    }

    /**
     * Checks that a chunk of a node at the origin gets no transform.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenNodeMatrixIsIdentity_givesNoTransform() throws Exception {
        final var chunk = chunk();
        chunk.setNode(scene.getNode(ORIGIN_NODE));
        chunk.setTransform(transform(CHUNK_TRANSLATION, 0.0));

        assertNull(iterator(chunk).next().getTransform());
    }

    /**
     * Checks that a chunk of the scene of the reader is placed with the matrix of the scene that was set.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenNodeOfSourceScene_usesMatrixOfSetScene() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("origin", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var parent = builder.addNode("parent", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode("child", parent, NodeTransform.IDENTITY);
        final var sourceScene = builder.build();
        final var chunk = chunk();
        chunk.setNode(sourceScene.getNode(CHILD_NODE));
        final var reader = SceneTestSources.source(sourceScene, List.of(chunk));
        final var sceneWriter = new OBJWriter(reader, new ByteArrayOutputStream());
        final var iterator = new RestPoseChunkIterator(sceneWriter, reader.read(), scene);

        final var result = iterator.next();

        assertArrayEquals(transform(PARENT_TRANSLATION, CHILD_TRANSLATION).asMatrix().toArray(),
                result.getTransform().asMatrix().toArray(), TOLERANCE);
    }

    /**
     * Checks that a node that is not in the scene is an error.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenNodeNotInScene_throwsGeometryDataException() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode("other", Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var chunk = chunk();
        chunk.setNode(builder.build().getNode(ORIGIN_NODE));
        final var reader = SceneTestSources.source(null, List.of(chunk));
        final var sceneWriter = new OBJWriter(reader, new ByteArrayOutputStream());
        final var iterator = new RestPoseChunkIterator(sceneWriter, reader.read(), scene);

        assertThrows(GeometryDataException.class, iterator::next);
    }

    /**
     * Checks that a chunk without node, skin or morph targets is not copied.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPlainChunk_returnsSameChunk() throws Exception {
        final var chunk = chunk();

        assertSame(chunk, iterator(chunk).next());
        verify(writer, never()).reportLost(any());
    }

    /**
     * Checks that a chunk without node loses its skin and morph targets, keeps its transform and reports them.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSkinnedAndMorphedWithoutNode_removesThemKeepsTransformAndReports() throws Exception {
        final var chunk = SceneSamples.skinnedMorphedChunk(SceneSamples.scene(), true);
        chunk.setNode(null);
        final var transform = transform(CHUNK_TRANSLATION, 0.0);
        chunk.setTransform(transform);

        final var result = iterator(chunk).next();

        assertSame(transform, result.getTransform());
        assertNull(result.getSkin());
        assertNull(result.getJointIndicesData());
        assertNull(result.getJointWeightsData());
        assertNull(result.getJointPalette());
        assertTrue(result.getMorphTargets().isEmpty());
        assertEquals(SceneSamples.INFLUENCES, result.getInfluencesPerVertex());
        assertSame(chunk.getNormalsData(), result.getNormalsData());
        assertSame(chunk.getIndicesData(), result.getIndicesData());
        assertSame(chunk.getMaterial(), result.getMaterial());
        assertEquals(chunk.getName(), result.getName());
        assertEquals(chunk.getMaxZ(), result.getMaxZ());
        assertFalse(chunk.getMorphTargets().isEmpty());
        assertTrue(chunk.getSkin() != null && chunk.getJointPalette() != null);
        verify(writer).reportLost(GeometryFeature.SKINNING);
        verify(writer).reportLost(GeometryFeature.MORPH_TARGETS);
    }

    /**
     * Checks that joints without skin are also removed and reported as skinning.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenJointsWithoutSkin_removesThemAndReportsSkinning() throws Exception {
        final var chunk = chunk();
        chunk.setJointWeightsData(new float[]{1.0f});

        assertNull(iterator(chunk).next().getJointWeightsData());
        verify(writer).reportLost(GeometryFeature.SKINNING);
        verify(writer, never()).reportLost(GeometryFeature.MORPH_TARGETS);
    }

    /**
     * Checks that any single skinning element is removed and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenOnlyOneSkinningElement_removesItAndReportsSkinning() throws Exception {
        final var skin = SceneSamples.scene().getSkins().getFirst();
        final var skinned = chunk();
        skinned.setSkin(skin);
        final var indexed = chunk();
        indexed.setJointIndicesData(new short[]{0});
        final var paletted = chunk();
        paletted.setJointPalette(new int[]{0});

        for (final var chunk : List.of(skinned, indexed, paletted)) {
            final var result = iterator(chunk).next();

            assertNotSame(chunk, result);
            assertNull(result.getSkin());
            assertNull(result.getJointIndicesData());
            assertNull(result.getJointPalette());
        }
        verify(writer, times(SINGLE_SKINNING_CHUNKS)).reportLost(GeometryFeature.SKINNING);
    }

    /**
     * Checks that a chunk that is only morphed loses its targets and reports them.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenOnlyMorphed_removesTargetsAndReportsMorphTargets() throws Exception {
        final var chunk = SceneSamples.morphedChunk(SceneSamples.scene());
        chunk.setNode(null);

        final var result = iterator(chunk).next();

        assertTrue(result.getMorphTargets().isEmpty());
        verify(writer).reportLost(GeometryFeature.MORPH_TARGETS);
        verify(writer, never()).reportLost(GeometryFeature.SKINNING);
    }

    /**
     * Checks that a chunk with a vertex animation and without node loses it, keeps its transform and reports it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenVertexAnimatedWithoutNode_removesItKeepsTransformAndReports() throws Exception {
        final var animation = VertexAnimationSamples.animation();
        final var chunk = VertexAnimationSamples.bind(chunk(), animation);
        final var transform = transform(CHUNK_TRANSLATION, 0.0);
        chunk.setTransform(transform);

        final var result = iterator(chunk).next();

        assertNull(result.getVertexAnimation());
        assertSame(transform, result.getTransform());
        assertSame(chunk.getVerticesCoordinatesData(), result.getVerticesCoordinatesData());
        assertTrue(chunk.isVertexAnimationAvailable());
        verify(writer).reportLost(GeometryFeature.VERTEX_ANIMATIONS);
        verify(writer, never()).reportLost(GeometryFeature.MORPH_TARGETS);
    }

    /**
     * Checks that a chunk with node and vertex animation is placed and loses it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenVertexAnimatedWithNode_removesItAndReports() throws Exception {
        final var chunk = VertexAnimationSamples.bind(chunk(), VertexAnimationSamples.animation());
        chunk.setNode(scene.getNode(CHILD_NODE));

        final var result = iterator(chunk).next();

        assertNull(result.getVertexAnimation());
        assertNull(result.getNode());
        verify(writer).reportLost(GeometryFeature.VERTEX_ANIMATIONS);
    }

    /**
     * Creates an iterator of one chunk.
     *
     * @param chunk chunk of the source.
     * @return the iterator under test.
     * @throws Exception never happens.
     */
    private RestPoseChunkIterator iterator(final DataChunk chunk) throws Exception {
        final var source = mock(DataChunkIterator.class);
        when(source.next()).thenReturn(chunk);
        return new RestPoseChunkIterator(writer, source, scene);
    }

    /**
     * Creates a chunk with one vertex.
     *
     * @return a new chunk.
     */
    private static DataChunk chunk() {
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(new float[]{1.0f, 1.0f, 1.0f});
        return result;
    }

    /**
     * Creates the local transform of a translation.
     *
     * @param x translation along X.
     * @param y translation along Y.
     * @return the transform.
     */
    private static NodeTransform translation(final double x, final double y) {
        return NodeTransform.ofTranslationRotationScale(new double[]{x, y, 0.0}, null, null);
    }

    /**
     * Creates the transformation of a translation.
     *
     * @param x translation along X.
     * @param y translation along Y.
     * @return the transformation.
     * @throws Exception never happens.
     */
    private static ProjectiveTransformation3D transform(final double x, final double y) throws Exception {
        final var matrix = Matrix.identity(HOMOGENEOUS_SIZE, HOMOGENEOUS_SIZE);
        matrix.setElementAt(0, HOMOGENEOUS_SIZE - 1, x);
        matrix.setElementAt(1, HOMOGENEOUS_SIZE - 1, y);
        return new ProjectiveTransformation3D(matrix);
    }
}
