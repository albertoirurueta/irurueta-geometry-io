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
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Sources of chunks with a scene, and a big skinned and morphed grid with the checks of its pieces, shared by the tests
 * of the writers and readers of the formats that store scenes.
 */
final class SceneTestSources {

    /**
     * Number of influences of each vertex of the grid.
     */
    static final int GRID_INFLUENCES = 6;

    /**
     * Number of joints of the skin of the grid.
     */
    static final int GRID_JOINTS = 24;

    /**
     * Number of columns of vertices of the grid.
     */
    private static final int GRID_COLUMNS = 300;

    /**
     * Number of rows of vertices of the grid, so that it has more than 65535 vertices.
     */
    private static final int GRID_ROWS = 230;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of indices of each cell of the grid.
     */
    private static final int INDICES_PER_CELL = 6;

    /**
     * Separation between vertices.
     */
    private static final float SPACING = 0.01f;

    /**
     * Weights of the influences of each vertex of the grid, which add up to 1.
     */
    private static final float[] WEIGHTS = {0.3f, 0.25f, 0.2f, 0.125f, 0.075f, 0.05f};

    /**
     * Times at which the grid is posed.
     */
    private static final double[] POSE_TIMES = {0.0, 0.3, 0.8, 1.0};

    /**
     * Tolerance of the deformed positions and normals.
     */
    private static final float TOLERANCE = 1e-6f;

    /**
     * Delta of the normals of the first morph target.
     */
    private static final float TILT = 0.2f;

    /**
     * Translation of the transform of the chunks of the sample scene.
     */
    private static final double SCENE_CHUNK_TRANSLATION = 2.5;

    /**
     * Size of a homogeneous matrix.
     */
    private static final int HOMOGENEOUS_SIZE = 4;

    /**
     * Tolerance of the elements of normalised transforms.
     */
    private static final double TRANSFORM_TOLERANCE = 1e-12;

    /**
     * Tolerance of the coordinates of placed vertices.
     */
    private static final float PLACEMENT_TOLERANCE = 1e-5f;

    /**
     * Translation of the node of the translated scene.
     */
    private static final double[] NODE_TRANSLATION = {1.0, 2.0, 3.0};

    /**
     * Vertices of the chunk of the translated scene.
     */
    private static final float[] MESH_VERTICES = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Vertices of the chunk of the translated scene once placed by its node.
     */
    private static final float[] PLACED_VERTICES = {1.0f, 2.0f, 3.0f, 2.0f, 2.0f, 3.0f, 1.0f, 3.0f, 3.0f};

    /**
     * Constructor.
     */
    private SceneTestSources() {
    }

    /**
     * Creates a reader that gives chunks and, as an animatable reader, their scene.
     *
     * @param scene  scene of the reader, or null.
     * @param chunks chunks that each reading returns.
     * @return the reader.
     * @throws Exception if the reader cannot be stubbed.
     */
    static GeometryReader source(final Scene scene, final List<DataChunk> chunks) throws Exception {
        final var reader = mock(GeometryReader.class, withSettings().extraInterfaces(AnimatableReader.class));
        when(((AnimatableReader) reader).getScene()).thenReturn(scene);
        doAnswer(invocation -> {
            final var values = chunks.iterator();
            final var iterator = mock(DataChunkIterator.class);
            when(iterator.hasNext()).thenAnswer(call -> values.hasNext());
            when(iterator.next()).thenAnswer(call -> values.next());
            return iterator;
        }).when(reader).read();
        return reader;
    }

    /**
     * Reads every chunk of a reader.
     *
     * @param reader reader.
     * @return the chunks.
     * @throws Exception if reading fails.
     */
    static List<DataChunk> readAll(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Creates a scene with a skinned and morphed grid: node 0 has the mesh and two morph weights, the other nodes are
     * the joints of the skin, and an animation rotates the joints and changes the weights.
     *
     * @return a new scene.
     */
    static Scene gridScene() {
        final var builder = new Scene.Builder();
        final var mesh = builder.addNode("grid", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(mesh, new double[]{0.0, 0.0});
        final var joints = new int[GRID_JOINTS];
        final var width = GRID_COLUMNS * SPACING / GRID_JOINTS;
        for (var i = 0; i < GRID_JOINTS; i++) {
            joints[i] = builder.addNode("joint" + i, Scene.NO_PARENT,
                    NodeTransform.ofTranslationRotationScale(new double[]{i * width, 0.0, 0.0}, null, null));
        }
        builder.addSkin(new SceneSkin("grid", joints, null, SceneSkin.NO_SKELETON_ROOT));
        final var times = new double[]{0.0, 1.0};
        final var channels = new ArrayList<AnimationChannel>();
        for (var i = 0; i < GRID_JOINTS; i++) {
            final var angle = 0.05 * i;
            channels.add(AnimationChannel.linear(
                    AnimationTarget.of(AnimationChannel.Property.ROTATION, joints[i]), times,
                    new double[]{1.0, 0.0, 0.0, 0.0, Math.cos(angle), 0.0, Math.sin(angle), 0.0}));
        }
        channels.add(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.MORPH_WEIGHTS, mesh), times,
                new double[]{0.0, 0.0, 1.0, 0.5}));
        builder.addAnimation(new Animation("bend", channels));
        return builder.build();
    }

    /**
     * Creates the grid of a scene, with {@link #GRID_INFLUENCES} influences per vertex and two morph targets.
     *
     * @param scene a scene created by {@link #gridScene()}.
     * @return a new chunk.
     */
    static DataChunk gridChunk(final Scene scene) {
        final var vertices = GRID_COLUMNS * GRID_ROWS;
        final var positions = new float[vertices * XYZ];
        final var normals = new float[vertices * XYZ];
        final var smile = new float[vertices * XYZ];
        final var bumps = new float[vertices * XYZ];
        final var tilt = new float[vertices * XYZ];
        final var joints = new short[vertices * GRID_INFLUENCES];
        final var weights = new float[vertices * GRID_INFLUENCES];
        for (var row = 0; row < GRID_ROWS; row++) {
            for (var column = 0; column < GRID_COLUMNS; column++) {
                final var vertex = row * GRID_COLUMNS + column;
                positions[XYZ * vertex] = column * SPACING;
                positions[XYZ * vertex + 1] = row * SPACING;
                normals[XYZ * vertex + 2] = 1.0f;
                smile[XYZ * vertex + 2] = (float) Math.sin(0.05 * column) * 0.1f;
                bumps[XYZ * vertex + 2] = (float) Math.cos(0.07 * row) * 0.1f;
                tilt[XYZ * vertex] = TILT;
                final var first = column * (GRID_JOINTS - GRID_INFLUENCES) / (GRID_COLUMNS - 1);
                for (var i = 0; i < GRID_INFLUENCES; i++) {
                    joints[GRID_INFLUENCES * vertex + i] = (short) (first + i);
                    weights[GRID_INFLUENCES * vertex + i] = WEIGHTS[(i + row) % GRID_INFLUENCES];
                }
            }
        }
        final var indices = new int[(GRID_COLUMNS - 1) * (GRID_ROWS - 1) * INDICES_PER_CELL];
        var position = 0;
        for (var row = 0; row < GRID_ROWS - 1; row++) {
            for (var column = 0; column < GRID_COLUMNS - 1; column++) {
                final var vertex = row * GRID_COLUMNS + column;
                for (final var index : new int[]{vertex, vertex + 1, vertex + GRID_COLUMNS + 1, vertex,
                    vertex + GRID_COLUMNS + 1, vertex + GRID_COLUMNS}) {
                    indices[position++] = index;
                }
            }
        }
        final var chunk = new DataChunk();
        chunk.setName("grid");
        chunk.setVerticesCoordinatesData(positions);
        chunk.setNormalsData(normals);
        chunk.setIndicesData(indices);
        chunk.setMaxX((GRID_COLUMNS - 1) * SPACING);
        chunk.setMaxY((GRID_ROWS - 1) * SPACING);
        chunk.setNode(scene.getNode(0));
        chunk.setSkin(scene.getSkins().getFirst());
        chunk.setInfluencesPerVertex(GRID_INFLUENCES);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        chunk.setMorphTargets(List.of(new MorphTarget("smile", 0.0, smile, tilt),
                new MorphTarget("bumps", 0.0, bumps, null)));
        return chunk;
    }

    /**
     * Checks that the chunks read of the grid have no gaps: at several times, every vertex of every chunk is deformed
     * as the vertex of the original chunk that has the same rest position, and no triangle is lost.
     *
     * @param scene       original scene.
     * @param original    original chunk.
     * @param readScene   scene that has been read.
     * @param chunks      chunks that have been read.
     * @param maxVertices maximum number of vertices of a chunk.
     * @param maxJoints   maximum number of joints of a chunk, or {@link AnimatableReader#UNLIMITED_JOINTS}.
     */
    static void assertGridEquals(final Scene scene, final DataChunk original, final Scene readScene,
                                 final List<DataChunk> chunks, final int maxVertices, final int maxJoints) {
        assertNotNull(readScene);
        final var vertexOfPosition = new HashMap<List<Float>, Integer>();
        final var originalPositions = original.getVerticesCoordinatesData();
        for (var i = 0; i < originalPositions.length / XYZ; i++) {
            vertexOfPosition.put(restPosition(originalPositions, i), i);
        }
        var indices = 0;
        for (final var chunk : chunks) {
            assertTrue(chunk.getVerticesCoordinatesData().length / XYZ <= maxVertices);
            assertEquals(GRID_INFLUENCES, chunk.getInfluencesPerVertex());
            if (maxJoints == AnimatableReader.UNLIMITED_JOINTS) {
                assertNull(chunk.getJointPalette());
            } else {
                assertTrue(chunk.getJointPalette().length <= maxJoints);
            }
            indices += chunk.getIndicesData().length;
        }
        assertEquals(original.getIndicesData().length, indices);

        final var expectedPose = new ScenePose(scene);
        final var actualPose = new ScenePose(readScene);
        final var expectedSampler = new AnimationSampler(scene, scene.getAnimations().getFirst());
        final var actualSampler = new AnimationSampler(readScene, readScene.getAnimations().getFirst());
        final var skinner = new ChunkSkinner();
        final var expected = new float[originalPositions.length];
        final var expectedNormals = new float[originalPositions.length];
        for (final var time : POSE_TIMES) {
            expectedPose.reset();
            actualPose.reset();
            expectedSampler.sample(time, expectedPose);
            actualSampler.sample(time, actualPose);
            skinner.skin(original, expectedPose, expected, 0, expectedNormals, 0);
            for (final var chunk : chunks) {
                final var rest = chunk.getVerticesCoordinatesData();
                final var actual = new float[rest.length];
                final var actualNormals = new float[rest.length];
                skinner.skin(chunk, actualPose, actual, 0, actualNormals, 0);
                for (var i = 0; i < rest.length / XYZ; i++) {
                    final var vertex = vertexOfPosition.get(restPosition(rest, i));
                    assertNotNull(vertex);
                    for (var k = 0; k < XYZ; k++) {
                        assertEquals(expected[XYZ * vertex + k], actual[XYZ * i + k], TOLERANCE);
                        assertEquals(expectedNormals[XYZ * vertex + k], actualNormals[XYZ * i + k], TOLERANCE);
                    }
                }
            }
        }
        if (chunks.size() == 1) {
            assertArrayEquals(original.getJointWeightsData(), chunks.getFirst().getJointWeightsData());
        }
    }

    /**
     * Creates the chunks of the sample scene, with a transform.
     *
     * @param scene sample scene.
     * @return new chunks.
     * @throws Exception if the transform cannot be created.
     */
    static List<DataChunk> sampleChunks(final Scene scene) throws Exception {
        final var chunks = SceneSamples.chunks(scene);
        for (final var chunk : chunks) {
            final var matrix = Matrix.identity(HOMOGENEOUS_SIZE, HOMOGENEOUS_SIZE);
            matrix.setElementAt(0, HOMOGENEOUS_SIZE - 1, SCENE_CHUNK_TRANSLATION);
            chunk.setTransform(new ProjectiveTransformation3D(matrix));
        }
        return chunks;
    }

    /**
     * Creates an animatable reader of a glTF or COLLADA file with animated reading enabled.
     *
     * @param file file to be read.
     * @return the reader.
     * @throws Exception if the reader cannot be created.
     */
    static GeometryReader animatedReader(final File file) throws Exception {
        final var reader = file.getName().endsWith(".dae") ? new COLLADAReader(file) : new GLTFReader(file);
        ((AnimatableReader) reader).setAnimationEnabled(true);
        return reader;
    }

    /**
     * Checks the arrays of a chunk that do not depend on the animation, and its transform.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     * @throws Exception if the transforms cannot be compared.
     */
    static void assertStaticArrays(final DataChunk expected, final DataChunk actual) throws Exception {
        assertArrayEquals(expected.getVerticesCoordinatesData(), actual.getVerticesCoordinatesData());
        assertArrayEquals(expected.getNormalsData(), actual.getNormalsData());
        assertArrayEquals(expected.getTextureCoordinatesData(), actual.getTextureCoordinatesData());
        assertArrayEquals(expected.getIndicesData(), actual.getIndicesData());
        if (expected.getTransform() == null) {
            assertNull(actual.getTransform());
        } else {
            expected.getTransform().normalize();
            actual.getTransform().normalize();
            assertArrayEquals(expected.getTransform().asMatrix().toArray(),
                    actual.getTransform().asMatrix().toArray(), TRANSFORM_TOLERANCE);
        }
    }

    /**
     * Checks a chunk read with animation, with no limit of joints, against the one that was written.
     *
     * @param expectedScene scene of the written chunk.
     * @param expected      written chunk.
     * @param scene         scene that has been read.
     * @param actual        chunk that has been read.
     * @throws Exception if the transforms cannot be compared.
     */
    static void assertAnimatedChunk(final Scene expectedScene, final DataChunk expected, final Scene scene,
                                            final DataChunk actual) throws Exception {
        assertStaticArrays(expected, actual);
        assertSame(scene.getNode(expected.getNode().getIndex()), actual.getNode());
        if (expected.getSkin() == null) {
            assertNull(actual.getSkin());
        } else {
            assertSame(scene.getSkins().get(expectedScene.getSkins().indexOf(expected.getSkin())), actual.getSkin());
        }
        if (expected.getMaterial() != null) {
            assertSame(scene.getMaterials().get(expectedScene.getMaterialIndex(expected.getMaterial())),
                    actual.getMaterial());
        }
        assertNull(actual.getJointPalette());
        final var joints = expected.getJointIndicesData();
        if (joints == null) {
            assertNull(actual.getJointIndicesData());
        } else {
            final var palette = expected.getJointPalette();
            final var weights = expected.getJointWeightsData();
            final var resolved = joints.clone();
            for (var i = 0; i < resolved.length; i++) {
                if (palette != null) {
                    resolved[i] = weights[i] > 0.0f ? (short) palette[joints[i]] : 0;
                }
            }
            assertArrayEquals(resolved, actual.getJointIndicesData());
            assertArrayEquals(weights, actual.getJointWeightsData());
        }
        assertEquals(expected.getMorphTargets().size(), actual.getMorphTargets().size());
        for (var i = 0; i < expected.getMorphTargets().size(); i++) {
            final var first = expected.getMorphTargets().get(i);
            final var second = actual.getMorphTargets().get(i);
            assertEquals(first.getName(), second.getName());
            assertEquals(first.getDefaultWeight(), second.getDefaultWeight());
            assertArrayEquals(first.getPositionDeltas(), second.getPositionDeltas());
            assertArrayEquals(first.getNormalDeltas(), second.getNormalDeltas());
        }
    }

    /**
     * Checks that chunks have the vertices of other chunks placed by the global rest matrix of their nodes. The
     * transform of each actual chunk, when it has one, is applied to its vertices.
     *
     * @param scene    scene of the nodes.
     * @param original chunks in mesh space, with their nodes.
     * @param actual   chunks to be checked, without nodes.
     */
    static void assertPlacedAtRest(final Scene scene, final List<DataChunk> original, final List<DataChunk> actual) {
        assertEquals(original.size(), actual.size());
        final var pose = new ScenePose(scene);
        final var matrix = new float[HOMOGENEOUS_SIZE * HOMOGENEOUS_SIZE];
        for (var i = 0; i < original.size(); i++) {
            final var source = original.get(i);
            pose.getGlobalMatrix(source.getNode().getIndex(), matrix, 0);
            final var positions = source.getVerticesCoordinatesData();
            final var expected = new float[positions.length];
            for (var vertex = 0; vertex < positions.length / XYZ; vertex++) {
                for (var row = 0; row < XYZ; row++) {
                    var value = matrix[HOMOGENEOUS_SIZE * XYZ + row];
                    for (var column = 0; column < XYZ; column++) {
                        value += matrix[HOMOGENEOUS_SIZE * column + row] * positions[XYZ * vertex + column];
                    }
                    expected[XYZ * vertex + row] = value;
                }
            }
            final var chunk = actual.get(i);
            assertNull(chunk.getNode());
            assertArrayEquals(expected, chunk.withTransformApplied().getVerticesCoordinatesData(),
                    PLACEMENT_TOLERANCE);
        }
    }

    /**
     * Creates a scene with a single translated node.
     *
     * @return a new scene.
     */
    static Scene translatedScene() {
        final var builder = new Scene.Builder();
        builder.addNode("moved", Scene.NO_PARENT,
                NodeTransform.ofTranslationRotationScale(NODE_TRANSLATION.clone(), null, null));
        return builder.build();
    }

    /**
     * Creates a chunk with one triangle of the node of the translated scene.
     *
     * @param scene a scene created by {@link #translatedScene()}.
     * @return a new chunk.
     */
    static DataChunk translatedChunk(final Scene scene) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(MESH_VERTICES.clone());
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setNode(scene.getNode(0));
        return chunk;
    }

    /**
     * Checks that the only chunk has the vertices of {@link #translatedChunk(Scene)} placed by its node.
     *
     * @param actual chunks to be checked.
     */
    static void assertTranslated(final List<DataChunk> actual) {
        assertEquals(1, actual.size());
        final var chunk = actual.getFirst();
        assertNull(chunk.getNode());
        assertArrayEquals(PLACED_VERTICES, chunk.withTransformApplied().getVerticesCoordinatesData(),
                PLACEMENT_TOLERANCE);
    }

    /**
     * Gets the rest position of a vertex.
     *
     * @param positions positions of the vertices.
     * @param vertex    index of the vertex.
     * @return its coordinates.
     */
    private static List<Float> restPosition(final float[] positions, final int vertex) {
        return List.of(positions[XYZ * vertex], positions[XYZ * vertex + 1], positions[XYZ * vertex + 2]);
    }
}
