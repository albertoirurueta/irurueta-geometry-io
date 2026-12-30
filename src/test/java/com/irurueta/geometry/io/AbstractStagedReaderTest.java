/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedDeformation;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedScene;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link AbstractStagedReader}, through a mock whose {@code stage} method gives a prepared scene.
 */
class AbstractStagedReaderTest {

    /**
     * Shift that gives the memory limit of the staging blocks.
     */
    private static final int LIMIT_SHIFT = 20;

    /**
     * Fraction of progress that is reported while staging.
     */
    private static final double REPORTED_FRACTION = 0.2;

    /**
     * Progress notified for the reported fraction.
     */
    private static final float REPORTED_PROGRESS = 0.1f;

    /**
     * Tolerance of progress comparisons.
     */
    private static final float PROGRESS_DELTA = 1e-6f;

    /**
     * Size of the matrix of a transformation.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Memory limit of the staging blocks.
     */
    private static final long LIMIT = 1L << LIMIT_SHIFT;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Length of the matrix of a transformation.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Translation in x of the transformed instances.
     */
    private static final double TRANSLATION = 10.0;

    /**
     * Size of the stream of the progress test.
     */
    private static final int STREAM_SIZE = 10000;

    /**
     * Name of the mesh of tests.
     */
    private static final String MESH_NAME = "mesh";

    /**
     * Name of the node of an instance.
     */
    private static final String NODE_NAME = "node";

    /**
     * Translation in x of the parent node.
     */
    private static final double PARENT_TRANSLATION = 2.0;

    /**
     * Translation in y of the child node.
     */
    private static final double CHILD_TRANSLATION = 3.0;

    /**
     * Translation in x of the bind shape.
     */
    private static final double BIND_TRANSLATION = TRANSLATION;

    /**
     * Index of the column of the translation in a column-major matrix.
     */
    private static final int TRANSLATION_COLUMN = 3;

    /**
     * Tolerance of matrix comparisons.
     */
    private static final double MATRIX_DELTA = 1e-12;

    /**
     * Number of joints of the skins of tests.
     */
    private static final int JOINTS = 8;

    /**
     * Number of floats of a position.
     */
    private static final int XYZ = 3;

    /**
     * Limit of joints of a chunk.
     */
    private static final int JOINT_LIMIT = 3;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks the constructors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFileAndListener_hasThem() throws Exception {
        final var file = createFile();
        final var listener = mock(GeometryReaderListener.class);

        final var empty = mock(AbstractStagedReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        final var withFile = mock(AbstractStagedReader.class,
                withSettings().useConstructor(file).defaultAnswer(CALLS_REAL_METHODS));
        final var withListener = mock(AbstractStagedReader.class,
                withSettings().useConstructor(listener).defaultAnswer(CALLS_REAL_METHODS));
        final var both = mock(AbstractStagedReader.class,
                withSettings().useConstructor(file, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertFalse(empty.isReady());
        assertTrue(withFile.isReady());
        assertEquals(listener, withListener.getListener());
        assertTrue(both.isReady());
        assertEquals(listener, both.getListener());
        assertFalse(both.hasTemporaryFiles());
    }

    /**
     * Checks that a reader without a file is not ready.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenNoFile_throwsNotReadyException() throws Exception {
        final var reader = mock(AbstractStagedReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));

        assertThrows(NotReadyException.class, reader::read);
    }

    /**
     * Checks that a reader that is reading cannot read again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenLocked_throwsLockedException() throws Exception {
        final var reader = createReader(null, scene(null, null));
        final var iterator = reader.read();

        assertTrue(reader.isLocked());
        assertThrows(LockedException.class, reader::read);
        assertTrue(iterator.hasNext());
    }

    /**
     * Checks the chunks of a scene with two meshes, one of them used twice and transformed, the listener calls and
     * that temporary files are deleted at the end.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSceneWithInstances_returnsChunksOfEachInstanceAndDeletesFiles() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var scene = new StagedScene();
        final var shared = triangle();
        final var other = triangle();
        scene.add(shared, null, null, null);
        scene.add(shared, translation(), "moved", null);
        scene.add(other, null, "renamed", null);
        final var reader = createReader(listener, scene);

        final var iterator = reader.read();
        final var chunks = new ArrayList<DataChunk>();
        assertTrue(reader.hasTemporaryFiles());
        final var staging = shared.getPrimitives().getPath();
        assertTrue(Files.exists(staging));
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }

        assertEquals(TRIANGLE_CORNERS, chunks.size());
        assertEquals(MESH_NAME, chunks.get(0).getName());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunks.get(0).getVerticesCoordinatesData());
        assertEquals("moved", chunks.get(1).getName());
        assertArrayEquals(new float[]{10, 0, 0, 11, 0, 0, 10, 1, 0}, chunks.get(1).getVerticesCoordinatesData());
        assertFalse(chunks.get(1).isTransformAvailable());
        assertEquals("renamed", chunks.get(2).getName());
        assertFalse(reader.hasTemporaryFiles());
        assertFalse(Files.exists(staging));
        assertFalse(reader.isLocked());
        verify(listener).onReadStart(reader);
        verify(listener).onReadEnd(reader);
    }

    /**
     * Checks that progress never goes back, passes through the middle when staging ends and reaches 1.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenIterating_notifiesIncreasingProgressUpToOne() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var scene = new StagedScene();
        scene.add(triangle(), null, null, null);
        scene.add(triangle(), null, null, null);
        final var reader = createReader(listener, scene);

        final var iterator = reader.read();
        while (iterator.hasNext()) {
            iterator.next();
        }

        final var captor = ArgumentCaptor.forClass(Float.class);
        verify(listener, atLeastOnce()).onReadProgressChange(any(), captor.capture());
        final var values = captor.getAllValues();
        assertEquals(AbstractStagedReader.STAGING_PROGRESS, values.get(0));
        assertEquals(1.0f, values.get(values.size() - 1));
        for (var i = 1; i < values.size(); i++) {
            assertTrue(values.get(i) >= values.get(i - 1));
        }
    }

    /**
     * Checks that a mesh larger than the limit of vertices is returned in several chunks, and the reader keeps the
     * chunks of an instance together.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenLimitOfVertices_splitsChunks() throws Exception {
        final var scene = new StagedScene();
        scene.add(square(), null, null, null);
        final var reader = createReader(null, scene);
        reader.setMaxVerticesInChunk(TRIANGLE_CORNERS);

        final var iterator = reader.read();
        var count = 0;
        while (iterator.hasNext()) {
            assertEquals(TRIANGLE_CORNERS, iterator.next().getVerticesCoordinatesData().length / TRIANGLE_CORNERS);
            count++;
        }

        assertEquals(2, count);
    }

    /**
     * Checks that the report of the progress of staging, and the wrapper of streams, notify at most half of the
     * progress.
     *
     * @throws Exception if something fails.
     */
    @Test
    void stage_whenProgressReportedAndStreamRead_notifiesUpToHalf() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var reader = createReader(listener, null);
        doAnswer(invocation -> {
            final AbstractStagedReader.Progress progress = invocation.getArgument(0);
            progress.report(-1.0);
            progress.report(REPORTED_FRACTION);
            try (var in = progress.wrap(new ByteArrayInputStream(new byte[STREAM_SIZE]), STREAM_SIZE)) {
                assertEquals(0, in.read());
                assertEquals(STREAM_SIZE - 1, in.readAllBytes().length);
            }
            try (var in = progress.wrap(new ByteArrayInputStream(new byte[1]), 0)) {
                assertEquals(0, in.read());
                assertEquals(-1, in.read());
            }
            progress.report(2.0);
            return new StagedScene();
        }).when(reader).stage(any());

        final var iterator = reader.read();

        assertFalse(iterator.hasNext());
        final var captor = ArgumentCaptor.forClass(Float.class);
        verify(listener, atLeastOnce()).onReadProgressChange(any(), captor.capture());
        assertEquals(REPORTED_PROGRESS, captor.getAllValues().get(0), PROGRESS_DELTA);
        assertEquals(1.0f, captor.getAllValues().get(captor.getAllValues().size() - 1));
    }

    /**
     * Checks that a scene without geometry ends at once, and that the reader can read again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenEmptyScene_finishesAtOnceAndCanReadAgain() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var reader = createReader(listener, new StagedScene());

        final var first = reader.read();
        final var second = reader.read();

        assertFalse(first.hasNext());
        assertFalse(second.hasNext());
        assertFalse(reader.isLocked());
        assertFalse(reader.hasTemporaryFiles());
        verify(listener, times(2)).onReadEnd(reader);
    }

    /**
     * Checks that instances whose meshes have no primitives are skipped.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenInstanceHasNoPrimitives_skipsIt() throws Exception {
        final var scene = new StagedScene();
        scene.add(noPrimitives(), null, null, null);
        scene.add(triangle(), null, null, null);
        scene.add(noPrimitives(), null, null, null);
        final var reader = createReader(null, scene);

        final var iterator = reader.read();
        final var chunk = iterator.next();

        assertEquals(MESH_NAME, chunk.getName());
        assertFalse(iterator.hasNext());
        assertThrows(NotAvailableException.class, iterator::next);
    }

    /**
     * Checks that the materials of the groups are given to the chunks and that the materials with textures are
     * available after reading.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenMaterials_giveThemToChunksAndKeepTextureMaterials() throws Exception {
        final var material = new Material();
        final var scene = new StagedScene();
        scene.add(triangle(), null, null, (Function<String, Material>) key -> material);
        scene.addTextureMaterial(material);
        scene.addTextureMaterial(material);
        final var reader = createReader(null, scene);

        assertTrue(reader.getTextureMaterials().isEmpty());
        final var iterator = reader.read();
        final var chunk = iterator.next();

        assertSame(material, chunk.getMaterial());
        assertEquals(List.of(material), reader.getTextureMaterials());
        assertEquals(List.of(material), scene.getTextureMaterials());
    }

    /**
     * Checks that a failure while staging unlocks the reader and keeps no files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenStagingFails_unlocksAndReleases() throws Exception {
        final var reader = createReader(null, null);
        doAnswer(invocation -> {
            throw new GeometryDataException("corrupted");
        }).when(reader).stage(any());

        assertThrows(GeometryDataException.class, reader::read);

        assertFalse(reader.isLocked());
        assertFalse(reader.hasTemporaryFiles());
    }

    /**
     * Checks that a runtime failure while staging is also released.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenStagingFailsWithRuntimeException_unlocks() throws Exception {
        final var reader = createReader(null, null);
        doAnswer(invocation -> {
            throw new IllegalStateException();
        }).when(reader).stage(any());

        assertThrows(IllegalStateException.class, reader::read);

        assertFalse(reader.isLocked());
    }

    /**
     * Checks that a failure reading the staged data deletes the files and unlocks the reader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenStagedDataCannotBeRead_releasesAndUnlocks() throws Exception {
        final var mesh = triangle();
        final var scene = new StagedScene();
        scene.add(mesh, null, null, null);
        final var reader = createReader(null, scene);
        final var iterator = reader.read();
        Files.delete(mesh.getPrimitives().getPath());

        assertThrows(IOException.class, iterator::next);

        assertFalse(reader.hasTemporaryFiles());
        assertFalse(reader.isLocked());
        assertFalse(iterator.hasNext());
    }

    /**
     * Checks that closing the reader deletes the temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void close_whenReading_deletesTemporaryFiles() throws Exception {
        final var mesh = triangle();
        final var scene = new StagedScene();
        scene.add(mesh, null, null, null);
        final var reader = createReader(null, scene);
        reader.read();
        final var staging = mesh.getPrimitives().getPath();
        assertTrue(Files.exists(staging));

        reader.close();

        assertFalse(reader.hasTemporaryFiles());
        assertNull(mesh.getPrimitives().getPath());
        assertFalse(Files.exists(staging));
    }

    /**
     * Checks that abandoning the reading deletes the temporary files and allows reading again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void abandonReading_whenReading_deletesTemporaryFilesAndUnlocks() throws Exception {
        final var scene = new StagedScene();
        scene.add(triangle(), null, null, null);
        final var reader = createReader(null, scene);
        reader.read();

        reader.abandonReading();

        assertFalse(reader.hasTemporaryFiles());
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that an instance with a node applies its bind shape to the data and gives the node and its global rest
     * matrix to the chunk, while an instance without node in the same scene keeps its behaviour.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenInstanceWithNode_appliesBindShapeAndSetsNodeAndGlobalTransform() throws Exception {
        final var nodes = hierarchy();
        final var scene = new StagedScene();
        scene.setScene(nodes);
        scene.add(triangle(), translation(), MESH_NAME, null, 1);
        scene.add(triangle(), translation(), MESH_NAME, null);
        final var reader = createReader(null, scene);

        final var iterator = reader.read();
        final var withNode = iterator.next();
        final var withoutNode = iterator.next();

        assertArrayEquals(new float[]{10, 0, 0, 11, 0, 0, 10, 1, 0}, withNode.getVerticesCoordinatesData());
        assertSame(nodes.getNode(1), withNode.getNode());
        assertEquals(PARENT_TRANSLATION, translationOf(withNode, 0), MATRIX_DELTA);
        assertEquals(CHILD_TRANSLATION, translationOf(withNode, 1), MATRIX_DELTA);
        assertArrayEquals(new float[]{10, 0, 0, 11, 0, 0, 10, 1, 0}, withoutNode.getVerticesCoordinatesData());
        assertNull(withoutNode.getNode());
        assertNull(withoutNode.getTransform());
    }

    /**
     * Checks that an instance with a node and without bind shape keeps the data of the mesh, and that a node at the
     * origin gives no transform.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNodeWithIdentityGlobalMatrix_setsNodeAndNoTransform() throws Exception {
        final var builder = new Scene.Builder();
        builder.addNode(NODE_NAME, -1, NodeTransform.IDENTITY);
        final var nodes = builder.build();
        final var scene = new StagedScene();
        scene.setScene(nodes);
        scene.add(triangle(), null, null, null, 0);
        final var reader = createReader(null, scene);

        final var chunk = reader.read().next();

        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData());
        assertSame(nodes.getNode(0), chunk.getNode());
        assertNull(chunk.getTransform());
    }

    /**
     * Checks that all the chunks of an instance with a node that is divided refer to the node and have its global
     * rest matrix, with the bind shape applied to their data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenInstanceWithNodeIsDivided_setsNodeAndTransformInAllChunks() throws Exception {
        final var nodes = hierarchy();
        final var scene = new StagedScene();
        scene.setScene(nodes);
        scene.add(square(), translation(), null, null, 1);
        final var reader = createReader(null, scene);
        reader.setMaxVerticesInChunk(TRIANGLE_CORNERS);

        final var iterator = reader.read();
        final var chunks = new ArrayList<DataChunk>();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }

        assertEquals(2, chunks.size());
        for (final var chunk : chunks) {
            assertSame(nodes.getNode(1), chunk.getNode());
            assertEquals(CHILD_TRANSLATION, translationOf(chunk, 1), MATRIX_DELTA);
            assertEquals((float) BIND_TRANSLATION, chunk.getVerticesCoordinatesData()[0]);
        }
    }

    /**
     * Checks that the chunk of a deformed instance keeps its skin, joints, weights and targets after a bind shape with
     * rotation, scale, reflection and translation, whose linear part applies to the deltas, and that every temporary
     * file is deleted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenDeformedInstanceWithBindShape_keepsDeformationAndTransformsDeltas() throws Exception {
        final var scene = new StagedScene();
        scene.setScene(hierarchy());
        final var mesh = triangle();
        final var target = target(scene, 1, 2, 3, 0, 0, 0, 0, 0, 0);
        final var deformation = deformation(scene, new int[]{1, 2, 3}, List.of(target));
        scene.add(mesh, bindShape(), null, null, 1, deformation);
        final var paths = List.of(mesh.getPositions().staging().getPath(), deformation.influences().joints().getPath(),
                deformation.influences().weights().getPath(), target.positions().staging().getPath());
        final var reader = createReader(null, scene);

        final var iterator = reader.read();
        final var chunk = iterator.next();

        assertFalse(iterator.hasNext());
        assertSame(deformation.skin(), chunk.getSkin());
        assertArrayEquals(new short[]{1, 2, 3}, chunk.getJointIndicesData());
        assertArrayEquals(new float[]{1, 1, 1}, chunk.getJointWeightsData());
        assertNull(chunk.getJointPalette());
        assertArrayEquals(new float[]{4, 2, 9, 0, 0, 0, 0, 0, 0},
                chunk.getMorphTargets().getFirst().getPositionDeltas());
        assertArrayEquals(new float[]{10, 0, 0, 10, 2, 0, 12, 0, 0}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new int[]{0, 2, 1}, chunk.getIndicesData());
        for (final var path : paths) {
            assertFalse(Files.exists(path));
        }
    }

    /**
     * Checks that a reader that limits the joints gives chunks with palettes, and that two instances of a mesh can be
     * deformed differently.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenTwoDeformationsAndJointLimit_givesEachItsPalette() throws Exception {
        final var scene = new StagedScene();
        final var mesh = triangle();
        scene.add(mesh, null, null, null, -1, deformation(scene, new int[]{7, 6, 5}, null));
        scene.add(mesh, translation(), null, null, -1, deformation(scene, new int[]{4, 4, 2}, null));
        final var reader = createReader(null, scene);
        doReturn(JOINT_LIMIT).when(reader).getMaxJointsOfStagedChunk();

        final var iterator = reader.read();
        final var first = iterator.next();
        final var second = iterator.next();

        assertFalse(iterator.hasNext());
        assertArrayEquals(new int[]{5, 6, 7}, first.getJointPalette());
        assertArrayEquals(new short[]{2, 1, 0}, first.getJointIndicesData());
        assertArrayEquals(new int[]{2, 4}, second.getJointPalette());
        assertArrayEquals(new short[]{1, 1, 0}, second.getJointIndicesData());
        assertEquals((float) TRANSLATION, second.getVerticesCoordinatesData()[0]);
    }

    /**
     * Checks that the joints are not limited by default.
     */
    @Test
    void getMaxJointsOfStagedChunk_whenNotOverridden_isUnlimited() {
        final var reader = mock(AbstractStagedReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));

        assertEquals(AnimatableReader.UNLIMITED_JOINTS, reader.getMaxJointsOfStagedChunk());
    }

    /**
     * Creates a mocked reader that stages the given scene.
     *
     * @param listener listener, or null.
     * @param scene    scene to be staged, which can be null if the test stubs {@code stage}.
     * @return mocked reader with a file.
     * @throws Exception if something fails.
     */
    private AbstractStagedReader createReader(final GeometryReaderListener listener, final StagedScene scene)
            throws Exception {
        final var reader = mock(AbstractStagedReader.class,
                withSettings().useConstructor(createFile(), listener).defaultAnswer(CALLS_REAL_METHODS));
        doReturn(GeometryFormat.OFF).when(reader).getGeometryFormat();
        doReturn(true).when(reader).isValidFile();
        if (scene != null) {
            doReturn(scene).when(reader).stage(any());
        }
        return reader;
    }

    /**
     * Creates a small file.
     *
     * @return file.
     * @throws IOException if the file cannot be created.
     */
    private File createFile() throws IOException {
        final var file = Files.createTempFile(folder, "source", ".bin").toFile();
        Files.write(file.toPath(), new byte[]{1, 2, 3});
        return file;
    }

    /**
     * Creates a scene with a mesh, to be used where the instances are not important.
     *
     * @param name      unused name.
     * @param transform unused transform.
     * @return scene.
     * @throws Exception if something fails.
     */
    private static StagedScene scene(final String name, final double[] transform) throws Exception {
        final var scene = new StagedScene();
        scene.add(triangle(), transform, name, null);
        return scene;
    }

    /**
     * Creates a hierarchy with a translated node and a translated child of it.
     *
     * @return scene with two nodes.
     */
    private static Scene hierarchy() {
        final var builder = new Scene.Builder();
        final var parent = builder.addNode(NODE_NAME, -1, NodeTransform.ofTranslationRotationScale(
                new double[]{PARENT_TRANSLATION, 0.0, 0.0}, null, null));
        builder.addNode(NODE_NAME, parent, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, CHILD_TRANSLATION, 0.0}, null, null));
        return builder.build();
    }

    /**
     * Gets a component of the translation of the transform of a chunk. The matrix of a projective transformation is
     * defined up to scale, so it is divided by its last element.
     *
     * @param chunk chunk with a transform.
     * @param axis  index of the component.
     * @return translation along the axis.
     */
    private static double translationOf(final DataChunk chunk, final int axis) {
        final var matrix = chunk.getTransform().asMatrix();
        return matrix.getElementAt(axis, TRANSLATION_COLUMN)
                / matrix.getElementAt(TRANSLATION_COLUMN, TRANSLATION_COLUMN);
    }

    /**
     * Creates the matrix of a translation in x.
     *
     * @return column-major matrix.
     */
    private static double[] translation() {
        final var result = new double[MATRIX_LENGTH];
        for (var i = 0; i < MATRIX_SIZE; i++) {
            result[i * MATRIX_SIZE + i] = 1.0;
        }
        result[12] = TRANSLATION;
        return result;
    }

    /**
     * Creates a mesh with one triangle.
     *
     * @return staged mesh.
     * @throws Exception if something fails.
     */
    private static StagedMesh<String> triangle() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(MESH_NAME, 1);
            stager.addPosition(0, 0, 0);
            stager.addPosition(1, 0, 0);
            stager.addPosition(0, 1, 0);
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            return stager.endMesh();
        }
    }

    /**
     * Creates a mesh with two triangles that share an edge.
     *
     * @return staged mesh.
     * @throws Exception if something fails.
     */
    private static StagedMesh<String> square() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(MESH_NAME, 1);
            stager.addPosition(0, 0, 0);
            stager.addPosition(1, 0, 0);
            stager.addPosition(1, 1, 0);
            stager.addPosition(0, 1, 0);
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            return stager.endMesh();
        }
    }

    /**
     * Creates a mesh with positions and no primitives.
     *
     * @return staged mesh.
     * @throws Exception if something fails.
     */
    private static StagedMesh<String> noPrimitives() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(MESH_NAME, 1);
            stager.addPosition(0, 0, 0);
            return stager.endMesh();
        }
    }

    /**
     * Creates a matrix that swaps the x and y axes, scales them by 2 and the z axis by 3, and translates in x.
     *
     * @return column-major matrix.
     */
    private static double[] bindShape() {
        return new double[]{0, 2, 0, 0, 2, 0, 0, 0, 0, 0, 3, 0, TRANSLATION, 0, 0, 1};
    }

    /**
     * Creates a skin deformation with one influence for each of 3 positions.
     *
     * @param owner   scene that deletes the files.
     * @param joints  joint of each position.
     * @param targets morph targets, or null.
     * @return deformation.
     * @throws IOException if a file cannot be written.
     */
    private static StagedDeformation deformation(final StagedScene owner, final int[] joints,
                                                 final List<StagedDeformation.Target> targets) throws IOException {
        final var jointStaging = new ChunkStaging();
        owner.own(jointStaging);
        jointStaging.begin();
        final var weightStaging = new ChunkStaging();
        owner.own(weightStaging);
        weightStaging.begin();
        for (final var joint : joints) {
            jointStaging.putShort(joint);
            weightStaging.putFloat(1.0f);
        }
        jointStaging.end();
        weightStaging.end();
        final var nodes = new int[JOINTS];
        final var skin = new SceneSkin(MESH_NAME, nodes, null, SceneSkin.NO_SKELETON_ROOT);
        return new StagedDeformation(skin, new StagedDeformation.Influences(jointStaging, weightStaging, 1), targets);
    }

    /**
     * Creates a relative morph target.
     *
     * @param owner  scene that deletes the file.
     * @param deltas 3 values for each position.
     * @return target.
     * @throws Exception if something fails.
     */
    private static StagedDeformation.Target target(final StagedScene owner, final float... deltas) throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(MESH_NAME, 1);
            for (var i = 0; i < deltas.length; i += XYZ) {
                stager.addPosition(deltas[i], deltas[i + 1], deltas[i + 2]);
            }
            final var mesh = stager.endMesh();
            owner.own(mesh);
            return new StagedDeformation.Target(null, 0.0, mesh.getPositions(), true);
        }
    }
}
