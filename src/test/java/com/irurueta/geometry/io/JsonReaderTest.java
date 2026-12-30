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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.geometry.io.internal.json.JsonV2Writer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link JsonReader} and {@link JsonReaderListener}.
 */
class JsonReaderTest {

    /**
     * Format and version members of a version 2 document.
     */
    private static final String V2_FORMAT = "\"format\":\"irurueta-geometry-io\",\"version\":2";

    /**
     * Textures of a document that start with the id, as in version 1.
     */
    private static final String ID_FIRST_TEXTURES = "\"textures\":[{\"id\":3,\"width\":1,\"height\":1}]";

    /**
     * Chunks of a version 2 document with one point, and their materials.
     */
    private static final String V2_CHUNKS = "\"chunks\":[{\"name\":\"n\",\"materialIndex\":0,\"positions\":[1,2,3]}],"
            + "\"materials\":[{\"id\":7}]";

    /**
     * Identifier of the material of {@link #V2_CHUNKS}.
     */
    private static final int V2_MATERIAL_ID = 7;

    /**
     * Start of every document, without the footer.
     */
    private static final String HEAD = "{\"format\":\"irurueta-geometry-io\",\"version\":2,";

    /**
     * Chunk of three points.
     */
    private static final String POINTS = "{\"vertexCount\":3,\"positions\":[0,0,0,1,0,0,0,1,0]}";

    /**
     * Chunk of three points that refers to the first material.
     */
    private static final String POINTS_WITH_MATERIAL = "{\"materialIndex\":0,\"vertexCount\":3,"
            + "\"positions\":[0,0,0,1,0,0,0,1,0]}";

    /**
     * Chunk of a triangle with indices.
     */
    private static final String TRIANGLE = "{\"primitiveType\":\"TRIANGLES\",\"name\":\"roof\",\"vertexCount\":3,"
            + "\"indexCount\":3,\"indices\":[0,1,2],\"positions\":[0,0,0,1,0,0,0,1,0]}";

    /**
     * Chunk that is not valid because it has less positions than its vertices.
     */
    private static final String CORRUPT_CHUNK = "{\"vertexCount\":3,\"positions\":[0,0,0]}";

    /**
     * Material used by tests.
     */
    private static final String MATERIAL = "{\"id\":7,\"diffuseColor\":[4,5,6]}";

    /**
     * Bytes of the image of the embedded textures.
     */
    private static final byte[] IMAGE = {1, 2, 3, 4};

    /**
     * Base64 text of {@link #IMAGE}.
     */
    private static final String IMAGE_BASE64 = "AQIDBA==";

    /**
     * Identifier of the material of the documents.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Identifier of the textures of the documents.
     */
    private static final int TEXTURE_ID = 3;

    /**
     * Width of the textures of the documents.
     */
    private static final int TEXTURE_WIDTH = 512;

    /**
     * Height of the textures of the documents.
     */
    private static final int TEXTURE_HEIGHT = 256;

    /**
     * Remote URL of the textures of the documents.
     */
    private static final String REMOTE_URL = "http://example.com/t.png";

    /**
     * Remote id of the textures of the documents.
     */
    private static final String REMOTE_ID = "abc";

    /**
     * Texture with an embedded image and a remote location.
     */
    private static final String TEXTURE = "{\"id\":3,\"width\":512,\"height\":256,\"remoteUrl\":\"" + REMOTE_URL
            + "\",\"remoteId\":\"" + REMOTE_ID + "\",\"data\":\"" + IMAGE_BASE64 + "\"}";

    /**
     * Texture that is only remote and has no size.
     */
    private static final String REMOTE_TEXTURE = "{\"id\":3,\"remoteUrl\":\"" + REMOTE_URL + "\"}";

    /**
     * Texture that is only embedded.
     */
    private static final String EMBEDDED_TEXTURE = "{\"id\":3,\"width\":512,\"height\":256,\"data\":\""
            + IMAGE_BASE64 + "\"}";

    /**
     * Name of the PLY file used as the source of written documents.
     */
    private static final String PLY_FILE = "ply/booksBinary.ply";

    /**
     * Name of the image used as texture.
     */
    private static final String SOURCE_TEXTURE_NAME = "obj/hierronegro.jpg";

    /**
     * Lines of a textured mesh.
     */
    private static final String[] OBJ_LINES = {"mtllib mesh.mtl", "g default", "v 0 0 0", "v 1 0 0", "v 0 1 0",
            "vt 0 0", "vt 1 0", "vt 0 1", "vn 0 0 1", "usemtl m1", "f 1/1/1 2/2/1 3/3/1"};

    /**
     * Lines of the material library of the textured mesh.
     */
    private static final String[] MTL_LINES = {"newmtl m1", "illum 2", "Kd 0.5 0.5 0.5", "map_Kd texture.jpg"};

    /**
     * Number of chunks of the document with several chunks.
     */
    private static final int SEVERAL_CHUNKS = 3;

    /**
     * Size of the padding used to move the format out of the inspected head.
     */
    private static final int PADDING = 70_000;

    /**
     * Size of the padding that still fits the inspected head.
     */
    private static final int SMALL_PADDING = 1000;

    /**
     * Version 1 chunk with three points.
     */
    private static final String V1_POINTS = "{\"vertexPositions\":[0,0,0,1,0,0,0,1,0]}";

    /**
     * Number of notifications of progress of the document of version 1 with two chunks.
     */
    private static final int V1_PROGRESS_NOTIFICATIONS = 3;

    /**
     * Id of the second texture of the document with sizes.
     */
    private static final int OTHER_TEXTURE_ID = 4;

    /**
     * Number of components of the colours with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Maximum X of the points.
     */
    private static final float POINTS_MAX_X = 4;

    /**
     * Maximum Y of the points.
     */
    private static final float POINTS_MAX_Y = 5;

    /**
     * Maximum Z of the points.
     */
    private static final float POINTS_MAX_Z = 6;

    /**
     * Green component of the diffuse colour.
     */
    private static final short DIFFUSE_GREEN = 20;

    /**
     * Blue component of the diffuse colour.
     */
    private static final short DIFFUSE_BLUE = 30;

    /**
     * Specular coefficient and metallic factor of the material.
     */
    private static final float SPECULAR_COEFFICIENT = 0.5f;

    /**
     * Transparency of the material.
     */
    private static final short MATERIAL_TRANSPARENCY = 100;

    /**
     * Tolerance to compare the values of the transform.
     */
    private static final double MATRIX_DELTA = 1e-12;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Red component of the diffuse colour of the material of the chunks of version 1.
     */
    private static final short DIFFUSE_RED = 10;

    /**
     * Scale of the sampling of the textures of the material of the chunks of version 1.
     */
    private static final float SCALE = 2.0f;

    /**
     * Number of chunks written for version 1.
     */
    private static final int KINDS_OF_CHUNKS = 6;

    /**
     * Side of the matrix of the transform.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Translation along X of the transform.
     */
    private static final double TRANSLATION_X = 2.0;

    /**
     * Translation along Y of the transform.
     */
    private static final double TRANSLATION_Y = 3.0;

    /**
     * Number of values of the transform.
     */
    private static final int TRANSFORM_VALUES = 16;

    /**
     * Seed of the random generators.
     */
    private static final long SEED = 20260101L;

    /**
     * Limit of vertices that divides the chunks of the splitting tests.
     */
    private static final int SPLIT_LIMIT = 64;

    /**
     * Number of vertices of the big chunks of triangles.
     */
    private static final int BIG_VERTICES = 300;

    /**
     * Number of triangles of the big chunk of triangles.
     */
    private static final int BIG_TRIANGLES = 400;

    /**
     * Number of points of the big chunk of points.
     */
    private static final int POINT_VERTICES = 500;

    /**
     * Number of vertices of the chunk of lines.
     */
    private static final int LINE_VERTICES = 200;

    /**
     * Number of lines of the chunk of lines.
     */
    private static final int LINE_COUNT = 300;

    /**
     * Number of vertices of the chunk that fits in the limit.
     */
    private static final int SMALL_VERTICES = 40;

    /**
     * Range of the random coordinates.
     */
    private static final float COORDINATE_RANGE = 100.0f;

    /**
     * Number of values of a colour.
     */
    private static final int COLOR_LEVELS = 256;

    /**
     * Limit of vertices of the documents written by hand, which have 6 vertices.
     */
    private static final int HAND_LIMIT = 3;

    /**
     * Limit of joints of the chunks of the big grid, which is the joints of a triangle with its influences.
     */
    private static final int GRID_MAX_JOINTS = 3 * SceneTestSources.GRID_INFLUENCES;

    /**
     * Metallic factor given to a material of the scene that is set, and not to that of the source.
     */
    private static final float EDITED_METALLIC = 0.25f;

    /**
     * Limit of vertices that splits the chunks of the sample scene.
     */
    private static final int SCENE_SPLIT_VERTICES = 3;

    /**
     * Number of vertices of the documents written by hand.
     */
    private static final int SIX = 6;

    /**
     * Coordinates of six vertices.
     */
    private static final String SIX_VERTICES = "0,0,0,1,0,0,0,1,0,1,1,0,2,0,0,0,2,0";

    /**
     * Chunk of six points that is divided by {@link #HAND_LIMIT}.
     */
    private static final String SIX_POINTS = "{\"vertexCount\":6,\"positions\":[" + SIX_VERTICES + "]}";

    /**
     * Number of components of the extra attribute of the splitting tests.
     */
    private static final int ATTRIBUTE_COMPONENTS = 2;

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that the settings of animated reading have the defaults of {@link AnimatableReader}.
     */
    @Test
    void constructor_whenNoArguments_hasDefaultAnimationSettings() {
        final var reader = new JsonReader();

        assertFalse(reader.isAnimationEnabled());
        assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, reader.getInfluencesPerVertex());
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, reader.getMaxJointsInChunk());
        assertNull(reader.getScene());
    }

    /**
     * Checks that animated reading can be enabled.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setAnimationEnabled_whenNotLocked_enablesAnimatedReading() throws LockedException {
        final var reader = new JsonReader();

        reader.setAnimationEnabled(true);

        assertTrue(reader.isAnimationEnabled());
    }

    /**
     * Checks that the number of influences per vertex can be changed.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setInfluencesPerVertex_whenNotLocked_changesInfluences() throws LockedException {
        final var reader = new JsonReader();

        reader.setInfluencesPerVertex(SceneTestSources.GRID_INFLUENCES);

        assertEquals(SceneTestSources.GRID_INFLUENCES, reader.getInfluencesPerVertex());
    }

    /**
     * Checks that a number of influences per vertex under 1 is rejected.
     */
    @Test
    void setInfluencesPerVertex_whenZero_throwsIllegalArgumentException() {
        final var reader = new JsonReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setInfluencesPerVertex(0));
    }

    /**
     * Checks that the limit of joints of a chunk can be changed.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setMaxJointsInChunk_whenNotLocked_changesLimit() throws LockedException {
        final var reader = new JsonReader();

        reader.setMaxJointsInChunk(GRID_MAX_JOINTS);

        assertEquals(GRID_MAX_JOINTS, reader.getMaxJointsInChunk());
    }

    /**
     * Checks that a limit of joints that cannot hold one vertex is rejected.
     */
    @Test
    void setMaxJointsInChunk_whenOne_throwsIllegalArgumentException() {
        final var reader = new JsonReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setMaxJointsInChunk(1));
    }

    /**
     * Checks that a material edited in the scene that is set, and not in the scene of the source, is the one stored.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenMaterialOfSceneWasEdited_returnsEditedMaterial() throws Exception {
        final var sourceBuilder = new Scene.Builder();
        sourceBuilder.addMaterial(new Material());
        final var sourceScene = sourceBuilder.build();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setMaterial(sourceScene.getMaterials().getFirst());
        final var edited = new Material();
        edited.setMetallicFactor(EDITED_METALLIC);
        final var builder = new Scene.Builder();
        builder.addMaterial(edited);
        final var file = tempDir.resolve("edited.json").toFile();
        try (final var stream = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(SceneTestSources.source(sourceScene, List.of(chunk)), stream);
            writer.setScene(builder.build());
            writer.write();
        }
        try (final var reader = new JsonReader(file)) {
            reader.setAnimationEnabled(true);
            final var read = reader.read().next();

            final var result = reader.getScene().getMaterials().getFirst();
            assertSame(result, read.getMaterial());
            assertEquals(EDITED_METALLIC, result.getMetallicFactor());
        }
    }

    /**
     * Checks that a texture that cannot be written is removed from the material of the stored scene.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenTextureOfSceneMaterialWasRemoved_returnsMaterialWithoutIt() throws Exception {
        final var sourceScene = texturedScene();
        final var material = sourceScene.getMaterials().getFirst();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        chunk.setMaterial(material);
        final var source = SceneTestSources.source(sourceScene, List.of(chunk));
        when(source.getTextureMaterials()).thenReturn(List.of(material));
        final var file = tempDir.resolve("textureless.json").toFile();
        try (final var stream = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(source, stream);
            writer.setScene(texturedScene());
            writer.write();
        }

        try (final var reader = new JsonReader(file)) {
            reader.setAnimationEnabled(true);
            final var read = reader.read().next();

            final var result = reader.getScene().getMaterials().getFirst();
            assertSame(result, read.getMaterial());
            assertNull(result.getDiffuseTextureMap());
        }
    }

    /**
     * Checks that no setting of animated reading can be changed while reading.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void setAnimationEnabled_whenReading_throwsLockedException() throws Exception {
        try (final var reader = new JsonReader(writeSampleScene(false))) {
            reader.read();

            assertThrows(LockedException.class, () -> reader.setAnimationEnabled(true));
            assertThrows(LockedException.class, () -> reader.setInfluencesPerVertex(1));
            assertThrows(LockedException.class, () -> reader.setMaxJointsInChunk(GRID_MAX_JOINTS));
        }
    }

    /**
     * Checks that disabling animated reading discards the scene.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void setAnimationEnabled_whenDisabledAfterReading_discardsScene() throws Exception {
        try (final var reader = new JsonReader(writeSampleScene(false))) {
            reader.setAnimationEnabled(true);
            SceneTestSources.readAll(reader);
            assertNotNull(reader.getScene());

            reader.setAnimationEnabled(false);

            assertNull(reader.getScene());
        }
    }

    /**
     * Checks that a document with a scene is read with the same scene, poses and animation data of its chunks, with
     * numbers and base64 arrays.
     *
     * @param base64 true to write arrays as base64.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenAnimationEnabled_returnsSceneAndChunks(final boolean base64) throws Exception {
        final var expectedScene = SceneSamples.scene();
        final var expected = SceneTestSources.sampleChunks(expectedScene);
        try (final var reader = new JsonReader(writeSampleScene(base64))) {
            reader.setAnimationEnabled(true);

            final var iterator = reader.read();
            final var scene = reader.getScene();

            SceneSamples.assertSameScene(expectedScene, scene);
            SceneSamples.assertSamePoses(expectedScene, scene);
            for (final var chunk : expected) {
                SceneTestSources.assertAnimatedChunk(expectedScene, chunk, scene, iterator.next());
            }
            assertFalse(iterator.hasNext());
            assertSame(scene, reader.getScene());
        }
    }

    /**
     * Checks that a static reading of a document with a scene gives chunks without animation data, with the arrays and
     * transform that were stored.
     *
     * @param base64 true to write arrays as base64.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenAnimationDisabled_returnsStaticChunks(final boolean base64) throws Exception {
        final var expected = SceneTestSources.sampleChunks(SceneSamples.scene());
        try (final var reader = new JsonReader(writeSampleScene(base64))) {
            final var chunks = SceneTestSources.readAll(reader);

            assertNull(reader.getScene());
            assertEquals(expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                final var chunk = chunks.get(i);
                assertNull(chunk.getNode());
                assertNull(chunk.getSkin());
                assertNull(chunk.getJointIndicesData());
                assertNull(chunk.getJointWeightsData());
                assertNull(chunk.getJointPalette());
                assertTrue(chunk.getMorphTargets().isEmpty());
                SceneTestSources.assertStaticArrays(expected.get(i), chunk);
            }
        }
    }

    /**
     * Checks that stored chunks with more vertices than the limit are divided, and every piece keeps its node, skin and
     * morph targets.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void next_whenSceneChunksExceedVertexLimit_splitsThemKeepingAnimationData() throws Exception {
        final var expected = SceneTestSources.sampleChunks(SceneSamples.scene());
        try (final var reader = new JsonReader(writeSampleScene(false))) {
            reader.setAnimationEnabled(true);
            reader.setMaxVerticesInChunk(SCENE_SPLIT_VERTICES);

            final var chunks = SceneTestSources.readAll(reader);

            assertEquals(2 * expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                final var original = expected.get(i / 2);
                final var chunk = chunks.get(i);
                assertEquals(original.getNode().getIndex(), chunk.getNode().getIndex());
                assertEquals(original.getSkin() == null, chunk.getSkin() == null);
                assertEquals(original.getJointIndicesData() == null, chunk.getJointIndicesData() == null);
                assertNull(chunk.getJointPalette());
                assertEquals(original.getMorphTargets().size(), chunk.getMorphTargets().size());
            }
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that a skinned and morphed chunk of more than 65535 vertices is read without gaps, and that no temporary
     * file is left.
     *
     * @param base64      true to write arrays as base64.
     * @param maxVertices maximum number of vertices of a chunk.
     * @param maxJoints   maximum number of joints of a chunk.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @CsvSource({"false,65535,2147483647", "false,2147483647,2147483647", "false,65535,18", "false,2147483647,18",
        "true,65535,2147483647", "true,2147483647,2147483647", "true,65535,18", "true,2147483647,18"})
    void next_whenBigSkinnedAndMorphedChunk_returnsChunksWithoutGaps(
            final boolean base64, final int maxVertices, final int maxJoints) throws Exception {
        final var scene = SceneTestSources.gridScene();
        final var original = SceneTestSources.gridChunk(scene);
        final var file = writeGrid(scene, original, base64);

        try (final var reader = new JsonReader(file)) {
            reader.setAnimationEnabled(true);
            reader.setInfluencesPerVertex(SceneTestSources.GRID_INFLUENCES);
            reader.setMaxJointsInChunk(maxJoints);
            reader.setMaxVerticesInChunk(maxVertices);

            final var chunks = SceneTestSources.readAll(reader);

            assertTrue(chunks.size() > 1 || maxVertices == GeometryReader.UNLIMITED_VERTICES
                    && maxJoints == AnimatableReader.UNLIMITED_JOINTS);
            SceneTestSources.assertGridEquals(scene, original, reader.getScene(), chunks, maxVertices, maxJoints);
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that the temporary file used to divide a chunk that uses too many joints is deleted when the reader is
     * closed before the last piece.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void close_whenChunkWithTooManyJointsIsBeingDivided_deletesTemporaryFile() throws Exception {
        final var scene = SceneTestSources.gridScene();
        final var file = writeGrid(scene, SceneTestSources.gridChunk(scene), true);
        final var reader = new JsonReader(file);
        reader.setAnimationEnabled(true);
        reader.setInfluencesPerVertex(SceneTestSources.GRID_INFLUENCES);
        reader.setMaxJointsInChunk(GRID_MAX_JOINTS);
        reader.read().next();
        final var staging = reader.getStagingPath();
        assertTrue(Files.exists(staging));

        reader.close();

        assertFalse(Files.exists(staging));
        assertNull(reader.getStagingPath());
    }

    /**
     * Checks that glTF and COLLADA files with skins and morph targets are converted keeping their scene and chunks.
     *
     * @param name name of the test file.
     * @throws Exception if converting or reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"gltf/RiggedSimple.glb", "gltf/RiggedFigure.glb", "gltf/SimpleSkin.gltf",
        "gltf/AnimatedMorphCube.glb", "gltf/SimpleMorph.gltf", "collada/authored-skinned-morphed.dae",
        "collada/authored-skinned-sid.dae", "collada/authored-morphed.dae"})
    void read_whenConvertedFromAnimatedSample_returnsItsSceneAndChunks(final String name) throws Exception {
        final var input = TestFiles.get(name);
        final var file = tempDir.resolve("converted.json").toFile();
        final Scene expectedScene;
        final List<DataChunk> expected;
        try (final var source = SceneTestSources.animatedReader(input)) {
            expected = SceneTestSources.readAll(source);
            expectedScene = ((AnimatableReader) source).getScene();
        }
        try (final var source = SceneTestSources.animatedReader(input);
             final var stream = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(source, stream);
            // the scene of an earlier reading is matched by index with the one of the reading of the writer
            writer.setScene(expectedScene);
            writer.write();
        }

        try (final var reader = new JsonReader(file)) {
            reader.setAnimationEnabled(true);
            final var chunks = SceneTestSources.readAll(reader);
            final var scene = reader.getScene();

            SceneSamples.assertSameScene(expectedScene, scene);
            SceneSamples.assertSamePoses(expectedScene, scene);
            assertEquals(expected.size(), chunks.size());
            for (var i = 0; i < chunks.size(); i++) {
                SceneTestSources.assertAnimatedChunk(expectedScene, expected.get(i), scene, chunks.get(i));
            }
        }
    }

    /**
     * Checks that an invalid scene makes an animated reading fail, and not a static one.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void read_whenSceneIsNotValid_failsOnlyInAnimatedReading() throws Exception {
        final var file = writeSampleScene(false);
        final var text = Files.readString(file.toPath());
        assertTrue(text.contains("\"PERSPECTIVE\""));
        // the replacement has the same length, so that the position of the footer does not change
        Files.writeString(file.toPath(), text.replace("\"PERSPECTIVE\"", "\"PERSPECTIVX\""));

        try (final var reader = new JsonReader(file)) {
            assertEquals(SceneTestSources.sampleChunks(SceneSamples.scene()).size(),
                    SceneTestSources.readAll(reader).size());

            reader.setAnimationEnabled(true);
            assertThrows(GeometryDataException.class, reader::read);
            assertNull(reader.getScene());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that chunks whose references or joints are not those of the scene are rejected, and that no temporary
     * file is left.
     *
     * @param node    index of the node stored for the chunk.
     * @param skin    index of the skin stored for the chunk.
     * @param joint   joint of the chunk or of its palette.
     * @param palette true to store the joint in a palette.
     * @param limit   maximum number of vertices of the chunks read.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @CsvSource({"99,-1,0,false,100", "6,99,0,false,100", "-1,0,0,false,100", "6,0,99,false,100",
        "6,0,99,true,100", "6,0,99,false,3", "6,0,99,true,3"})
    void next_whenReferencesAreNotInScene_throwsGeometryDataException(
            final int node, final int skin, final int joint, final boolean palette, final int limit)
            throws Exception {
        final var scene = SceneSamples.scene();
        final var chunk = SceneSamples.skinnedChunk(scene, false);
        final var joints = new short[chunk.getJointIndicesData().length];
        if (palette) {
            chunk.setJointPalette(new int[]{joint});
        } else {
            Arrays.fill(joints, (short) joint);
        }
        chunk.setJointIndicesData(joints);
        // without its skin, the writer does not check the joints of the chunk
        chunk.setSkin(null);
        final var references = mock(SceneReferences.class);
        when(references.materials()).thenReturn(scene.getMaterials());
        when(references.sharedMaterial(anyInt()))
                .thenAnswer(call -> scene.getMaterials().get(call.<Integer>getArgument(0)));
        when(references.nodeOf(chunk)).thenReturn(node);
        when(references.skinOf(chunk)).thenReturn(skin);
        final var file = tempDir.resolve("references.json").toFile();
        try (final var stream = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonV2Writer(stream, false);
            writer.setScene(scene, references);
            writer.beginChunks();
            writer.writeChunk(chunk);
            writer.finish();
        }

        try (final var reader = new JsonReader(file)) {
            reader.setAnimationEnabled(true);
            reader.setMaxVerticesInChunk(limit);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that documents of version 1 and documents without a scene give none in an animated reading.
     *
     * @param version version of the JSON format.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {JsonWriter.VERSION_1, JsonWriter.VERSION_2})
    void getScene_whenDocumentHasNoScene_returnsNull(final int version) throws Exception {
        final var chunk = SceneSamples.rigidChunk(SceneSamples.scene());
        chunk.setNode(null);
        final var file = tempDir.resolve("static.json").toFile();
        try (final var stream = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(SceneTestSources.source(null, List.of(chunk)), stream);
            writer.setVersion(version);
            writer.write();
        }

        try (final var reader = new JsonReader(file)) {
            reader.setAnimationEnabled(true);
            final var chunks = SceneTestSources.readAll(reader);

            assertNull(reader.getScene());
            assertEquals(1, chunks.size());
            assertNull(chunks.getFirst().getNode());
        }
    }

    /**
     * Checks the state of a reader without file.
     */
    @Test
    void constructor_whenNoArguments_hasExpectedState() {
        try (final var reader = new JsonReader()) {
            assertFalse(reader.isReady());
            assertFalse(reader.hasFile());
            assertFalse(reader.isLocked());
            assertNull(reader.getListener());
            assertEquals(GeometryReader.UNLIMITED_VERTICES, reader.getMaxVerticesInChunk());
            assertEquals(GeometryFormat.JSON, reader.getGeometryFormat());
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Checks the state of a reader created with a file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFile_isReady() throws IOException {
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"chunks\":[]}"))) {
            assertTrue(reader.isReady());
            assertNull(reader.getListener());
            assertEquals(GeometryReader.UNLIMITED_VERTICES, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks the state of a reader created with a listener.
     */
    @Test
    void constructor_whenListener_hasListenerButNoFile() {
        final var listener = mock(JsonReaderListener.class);
        try (final var reader = new JsonReader(listener)) {
            assertFalse(reader.isReady());
            assertSame(listener, reader.getListener());
            assertEquals(GeometryReader.UNLIMITED_VERTICES, reader.getMaxVerticesInChunk());
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Checks the state of a reader created with a file and a listener.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileAndListener_isReadyWithListener() throws IOException {
        final var listener = mock(JsonReaderListener.class);
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"chunks\":[]}"), listener)) {
            assertTrue(reader.isReady());
            assertSame(listener, reader.getListener());
            assertEquals(GeometryReader.UNLIMITED_VERTICES, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a reader without file cannot validate or read.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        try (final var reader = new JsonReader()) {
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
    }

    /**
     * Checks that documents of both versions are recognised, with white space and a byte order mark.
     *
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            HEAD + "\"chunks\":[]}",
            "  \n\t\r{ \"version\" : 2 , \"format\" : \"irurueta-geometry-io\" }",
            "{\"textures\":[],\"chunks\":[]}",
            "{\"textures\":[{\"id\":0}],\"chunks\":[]}"
    })
    void isValidFile_whenJsonMesh_returnsTrue(final String content) throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a byte order mark is accepted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenByteOrderMark_returnsTrue() throws Exception {
        final var bytes = ("\u00EF\u00BB\u00BF" + HEAD + "\"chunks\":[]}").getBytes(StandardCharsets.ISO_8859_1);
        final var f = tempDir.resolve("bom.json");
        Files.write(f, bytes);
        try (final var reader = new JsonReader(f.toFile())) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that other contents are not recognised.
     *
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "ply\n",
            "[1,2]",
            "{}",
            "{\"asset\":{\"version\":\"2.0\"},\"meshes\":[]}",
            "{\"format\":\"other\",\"version\":2}",
            "{\"textures\":[1],\"chunks\":[]}",
            "{\"textures\":{},\"chunks\":[]}",
            "{\"textures\":[],\"other\":[]}",
            "{\"textures\":[ ",
            "{\"chunks\":[],\"textures\":[],\"chunks\":[]}"
    })
    void isValidFile_whenNotJsonMesh_returnsFalse(final String content) throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that the format is found after members of every kind, and that the rest of the head is checked.
     *
     * @param prefix members written before the format.
     * @param valid  expected result.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "\"a\":\"x\\\"y\",\"b\":-1.5e3,\"c\":true,\"d\":null,\"e\":{\"f\":[1,{\"g\":\"]\"}]},\"h\":[]|true",
            "\"a\":[1,2|false",
            "\"a\":\"unclosed|false",
            "\"a\":12|true",
            "\"a\":1 \"b\":2|false",
            "\"a\" 1,|false",
            "\"a\"|false",
            "a:1,|false",
            "\"a\":|false",
            "\"a\":{\"b\":\"x|false",
            "\"a\":1}|false"
    })
    void isValidFile_whenFormatAfterOtherMembers_dependsOnHead(final String prefix, final boolean valid)
            throws Exception {
        final var content = "{" + prefix + (prefix.endsWith(",") ? "" : ",") + "\"format\":\"irurueta-geometry-io\"}";
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertEquals(valid, reader.isValidFile());
        }
    }

    /**
     * Checks that a version 2 document is read as such when its first member is the textures, wherever the format is.
     *
     * @param content document.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{" + ID_FIRST_TEXTURES + "," + V2_FORMAT + "," + V2_CHUNKS + "}",
            "{" + ID_FIRST_TEXTURES + "," + V2_CHUNKS + "," + V2_FORMAT + "}",
            "{\"textures\":[]," + V2_FORMAT + "," + V2_CHUNKS + "}",
            "{\"textures\":[]," + V2_CHUNKS + "," + V2_FORMAT + "}"
    })
    void read_whenVersion2StartsWithTextures_readsVersion2(final String content) throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertTrue(reader.isValidFile());

            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, chunks.getFirst().getVerticesCoordinatesData());
            assertEquals(V2_MATERIAL_ID, chunks.getFirst().getMaterial().getId());
        }
    }

    /**
     * Checks that a version 2 document is read as such when its textures are so large that the format is out of the
     * inspected bytes.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenVersion2StartsWithLargeTextures_readsVersion2() throws Exception {
        final var textures = "\"textures\":[{\"id\":3,\"data\":\"" + "AAAA".repeat(PADDING) + "\"}]";
        try (final var reader = new JsonReader(write("mesh.json", "{" + textures + "," + V2_FORMAT + "," + V2_CHUNKS
                + "}"))) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals(V2_MATERIAL_ID, chunks.getFirst().getMaterial().getId());
        }
    }

    /**
     * Checks that only the first bytes are inspected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenFormatIsFarAwayFromTheStart_dependsOnInspectedBytes() throws Exception {
        final var near = "{\"pad\":\"" + "x".repeat(SMALL_PADDING) + "\",\"format\":\"irurueta-geometry-io\"}";
        final var far = "{\"pad\":\"" + "x".repeat(PADDING) + "\",\"format\":\"irurueta-geometry-io\"}";
        try (final var reader = new JsonReader(write("near.json", near))) {
            assertTrue(reader.isValidFile());
        }
        try (final var reader = new JsonReader(write("far.json", far))) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a version 1 texture is detected without reading its data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenVersion1WithHugeFirstTexture_returnsTrue() throws Exception {
        final var content = "{\"textures\":[{\"id\":0,\"data\":\"" + "A".repeat(PADDING) + "\"}],\"chunks\":[]}";
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a texture that only has a remote identifier is notified as remote.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenTextureHasOnlyRemoteId_notifiesRemoteTexture() throws Exception {
        final var content = HEAD + "\"textures\":[{\"id\":3,\"remoteId\":\"abc\"}],\"chunks\":[" + POINTS + "]}";
        final var listener = mock(JsonReaderListener.class);

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertEquals(1, readAll(reader).size());

            verify(listener).onRemoteTexture(reader, TEXTURE_ID, -1, -1, null, REMOTE_ID);
        }
    }

    /**
     * Checks that a locked reader cannot validate files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenLocked_throwsLockedException() throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"chunks\":[" + POINTS + "]}"))) {
            reader.read();

            assertTrue(reader.isLocked());
            assertThrows(LockedException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that a file can be read after being validated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenValidatedBefore_readsFile() throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"chunks\":[" + POINTS + "]}"))) {
            assertTrue(reader.isValidFile());

            assertEquals(1, readAll(reader).size());
        }
    }

    /**
     * Checks that a locked reader cannot read again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenLocked_throwsLockedException() throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"chunks\":[" + POINTS + "]}"))) {
            reader.read();

            assertThrows(LockedException.class, reader::read);
            assertThrows(LockedException.class, () -> reader.setFile(tempDir.resolve("mesh.json").toFile()));
        }
    }

    /**
     * Checks the life cycle of a reading: notifications, lock, chunks, progress and reading again.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSeveralChunks_notifiesAndUnlocksAtTheEnd() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var lockedDuringRead = new ArrayList<Boolean>();
        doAnswer(invocation -> lockedDuringRead.add(invocation.<GeometryReader>getArgument(0).isLocked()))
                .when(listener).onReadStart(any());
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + POINTS + "," + TRIANGLE + "," + POINTS
                + "],\"materials\":[],\"chunkCount\":3}";

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            final var iterator = reader.read();

            assertTrue(reader.isLocked());
            verify(listener).onReadStart(reader);
            verify(listener, never()).onReadEnd(any());

            final var chunks = new ArrayList<DataChunk>();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
                if (iterator.hasNext()) {
                    assertTrue(reader.isLocked());
                    verify(listener, never()).onReadEnd(any());
                }
            }

            assertEquals(SEVERAL_CHUNKS, chunks.size());
            assertEquals(PrimitiveType.TRIANGLES, chunks.get(1).getPrimitiveType());
            assertEquals("roof", chunks.get(1).getName());
            assertFalse(reader.isLocked());
            verify(listener, times(1)).onReadEnd(reader);
            assertEquals(List.of(true), lockedDuringRead);
            assertThrows(NotAvailableException.class, iterator::next);

            final var progress = ArgumentCaptor.forClass(Float.class);
            verify(listener, times(SEVERAL_CHUNKS + 1)).onReadProgressChange(any(), progress.capture());
            final var values = progress.getAllValues();
            for (var i = 1; i < values.size(); i++) {
                assertTrue(values.get(i) >= values.get(i - 1));
            }
            assertTrue(values.get(0) > 0.0f);
            assertEquals(1.0f, values.get(values.size() - 1));

            // it can be read again
            assertEquals(SEVERAL_CHUNKS, readAll(reader).size());
            verify(listener, times(2)).onReadEnd(reader);
        }
    }

    /**
     * Checks that a document without chunks finishes at once.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenNoChunks_finishesAtOnce() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"chunks\":[]}"), listener)) {
            final var iterator = reader.read();

            assertFalse(iterator.hasNext());
            assertFalse(reader.isLocked());
            verify(listener).onReadStart(reader);
            verify(listener).onReadProgressChange(reader, 1.0f);
            verify(listener).onReadEnd(reader);
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that a document without chunks member finishes at once too.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenChunksMemberIsMissing_finishesAtOnce() throws Exception {
        try (final var reader = new JsonReader(write("mesh.json", HEAD + "\"textures\":[]}"))) {
            assertFalse(reader.read().hasNext());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that chunks share the instances of the materials.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenChunksUseTheSameMaterial_sharesInstance() throws Exception {
        final var content = HEAD + "\"chunks\":[" + POINTS_WITH_MATERIAL + "," + POINTS_WITH_MATERIAL + ","
                + POINTS + "],\"materials\":[" + MATERIAL + "]}";
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            final var chunks = readAll(reader);

            assertNotNull(chunks.get(0).getMaterial());
            assertEquals(MATERIAL_ID, chunks.get(0).getMaterial().getId());
            assertSame(chunks.get(0).getMaterial(), chunks.get(1).getMaterial());
            assertNull(chunks.get(2).getMaterial());
        }
    }

    /**
     * Checks that a file that is not a JSON mesh is rejected and the reader is unlocked.
     *
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "{",
            "ply",
            "{\"format\":\"other\",\"version\":2,\"chunks\":[]}",
            "{\"format\":\"irurueta-geometry-io\",\"version\":3,\"chunks\":[]}",
            "{\"textures\":[]}",
            "{\"textures\":[],\"chunks\":[],\"chunks\":[]}"
    })
    void read_whenDocumentIsNotValid_throwsGeometryDataExceptionAndUnlocks(final String content) throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertThrows(GeometryDataException.class, reader::read);

            assertFalse(reader.isLocked());
            verify(listener, never()).onReadEnd(any());
        }
    }

    /**
     * Checks that a reader that failed can read another file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenPreviousFileFailed_readsAnotherFile() throws Exception {
        try (final var reader = new JsonReader(write("bad.json", "{"))) {
            assertThrows(GeometryDataException.class, reader::read);

            reader.setFile(write("good.json", HEAD + "\"chunks\":[" + POINTS + "]}"));
            assertEquals(1, readAll(reader).size());
        }
    }

    /**
     * Checks that a corrupted chunk is reported by next, and that the reader is unlocked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenChunkIsCorrupted_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var content = HEAD + "\"chunks\":[" + POINTS + "," + CORRUPT_CHUNK + "," + POINTS + "]}";
        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            final var iterator = reader.read();

            assertNotNull(iterator.next());
            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(reader.isLocked());
            verify(listener, never()).onReadEnd(any());
        }
    }

    /**
     * Checks that a wrong number of chunks is reported when the last chunk is read.
     *
     * @param chunks number of chunks of the document.
     * @param count  declared number of chunks.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"2,3", "2,1"})
    void next_whenChunkCountIsWrong_throwsGeometryDataExceptionAndUnlocks(final int chunks, final int count)
            throws Exception {
        final var content = HEAD + "\"chunks\":[" + String.join(",", pointChunks(chunks)) + "],\"chunkCount\":"
                + count + "}";
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertThrows(GeometryDataException.class, () -> readAll(reader));

            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a truncated file is reported and that the reader is unlocked.
     *
     * @param fraction part of the file that is kept, in percent.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"10", "30", "60", "90", "99"})
    void read_whenFileIsTruncated_throwsGeometryDataExceptionAndUnlocks(final int fraction) throws Exception {
        final var bytes = writeJson(false).toByteArray();
        final var f = tempDir.resolve("truncated.json");
        Files.write(f, Arrays.copyOf(bytes, bytes.length * fraction / 100));

        try (final var reader = new JsonReader(f.toFile())) {
            assertThrows(GeometryDataException.class, () -> readAll(reader));

            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a file with the footer replaced by white space can still be read.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenDocumentWrittenByHandWithWhiteSpace_isRead() throws Exception {
        final var content = "{\n  \"version\": 2,\n  \"format\": \"irurueta-geometry-io\",\n"
                + "  \"unknown\": {\"a\": [1]},\n  \"chunks\": [\n    " + POINTS + ",\n    " + TRIANGLE
                + "\n  ]\n}\n";
        try (final var reader = new JsonReader(write("mesh.json", content))) {
            assertEquals(2, readAll(reader).size());
        }
    }

    /**
     * Checks that a listener that is not a JSON listener skips the textures.
     *
     * @param useListener true to use a plain listener, false to use none.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenListenerIsNotJsonListenerOrMissing_skipsTextures(final boolean useListener) throws Exception {
        final var content = HEAD + "\"textures\":[" + TEXTURE + "],\"chunks\":[" + POINTS + "]}";
        final var file = write("mesh.json", content);
        try (final var reader = useListener ? new JsonReader(file, mock(GeometryReaderListener.class))
                : new JsonReader(file)) {
            assertEquals(1, readAll(reader).size());
        }
    }

    /**
     * Checks that embedded images are copied to the files of the listener, with the remote location notified.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenListenerAcceptsTextures_storesImages() throws Exception {
        final var content = HEAD + "\"textures\":[" + TEXTURE + "],\"chunks\":[" + POINTS + "]}";
        final var textureFile = tempDir.resolve("texture.bin").toFile();
        final var listener = mock(JsonReaderListener.class);
        doReturn(textureFile).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doAnswer(invocation -> {
            // data must be complete when notified
            assertArrayEquals(IMAGE, Files.readAllBytes(invocation.<File>getArgument(1).toPath()));
            return true;
        }).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertEquals(1, readAll(reader).size());

            verify(listener).onTextureReceived(reader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT);
            verify(listener).onTextureDataAvailable(reader, textureFile, TEXTURE_ID, TEXTURE_WIDTH,
                    TEXTURE_HEIGHT);
            verify(listener).onRemoteTexture(reader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL,
                    REMOTE_ID);
        }
        assertArrayEquals(IMAGE, Files.readAllBytes(textureFile.toPath()));
    }

    /**
     * Checks that an embedded image is skipped when the listener provides no file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenListenerProvidesNoFile_skipsImage() throws Exception {
        final var content = HEAD + "\"textures\":[" + EMBEDDED_TEXTURE + "],\"chunks\":[" + POINTS + "]}";
        final var listener = mock(JsonReaderListener.class);

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertEquals(1, readAll(reader).size());

            verify(listener).onTextureReceived(reader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT);
            verify(listener, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
            verify(listener, never()).onRemoteTexture(any(), anyInt(), anyInt(), anyInt(), any(), any());
        }
    }

    /**
     * Checks that a rejected texture stops the reading and unlocks the reader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenListenerRejectsTexture_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var content = HEAD + "\"textures\":[" + EMBEDDED_TEXTURE + "],\"chunks\":[" + POINTS + "]}";
        final var listener = mock(JsonReaderListener.class);
        doReturn(tempDir.resolve("rejected.bin").toFile()).when(listener)
                .onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(false).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertThrows(GeometryDataException.class, reader::read);

            assertFalse(reader.isLocked());
            verify(listener, never()).onReadEnd(any());
        }
    }

    /**
     * Checks that a corrupted image stops the reading and unlocks the reader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenImageIsNotBase64_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var content = HEAD + "\"textures\":[{\"id\":1,\"data\":\"A$B=\"}],\"chunks\":[" + POINTS + "]}";
        final var listener = mock(JsonReaderListener.class);
        doReturn(tempDir.resolve("bad.bin").toFile()).when(listener)
                .onTextureReceived(any(), anyInt(), anyInt(), anyInt());

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertThrows(GeometryDataException.class, reader::read);

            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a texture that is not embedded is notified as remote, without size.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenTextureIsRemote_notifiesRemoteTexture() throws Exception {
        final var content = HEAD + "\"textures\":[" + REMOTE_TEXTURE + "],\"chunks\":[" + POINTS + "]}";
        final var listener = mock(JsonReaderListener.class);

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertEquals(1, readAll(reader).size());

            verify(listener).onRemoteTexture(reader, TEXTURE_ID, -1, -1, REMOTE_URL, null);
            verify(listener, never()).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        }
    }

    /**
     * Checks that a texture without data nor remote location is not notified.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenTextureHasNoImageNorRemoteLocation_notifiesNothing() throws Exception {
        final var content = HEAD + "\"textures\":[{\"id\":3}],\"chunks\":[" + POINTS + "]}";
        final var listener = mock(JsonReaderListener.class);

        try (final var reader = new JsonReader(write("mesh.json", content), listener)) {
            assertEquals(1, readAll(reader).size());

            verify(listener, never()).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
            verify(listener, never()).onRemoteTexture(any(), anyInt(), anyInt(), anyInt(), any(), any());
        }
    }

    /**
     * Checks that the default implementation of the remote texture notification does nothing.
     */
    @Test
    void onRemoteTexture_whenDefaultImplementation_doesNothing() {
        final var listener = new JsonReaderListener() {
            @Override
            public void onReadStart(final GeometryReader reader) {
                // not needed
            }

            @Override
            public void onReadEnd(final GeometryReader reader) {
                // not needed
            }

            @Override
            public void onReadProgressChange(final GeometryReader reader, final float progress) {
                // not needed
            }

            @Override
            public File onTextureReceived(final JsonReader reader, final int textureId, final int width,
                                          final int height) {
                return null;
            }

            @Override
            public boolean onTextureDataAvailable(final JsonReader reader, final File textureFile,
                                                  final int textureId, final int width, final int height) {
                return true;
            }
        };

        listener.onRemoteTexture(null, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL, REMOTE_ID);
    }

    /**
     * Checks that files written by {@link JsonWriter} are read back equal to the source, in both encodings, with
     * a memory mapped and a streamed file access.
     *
     * @param base64   true to write arrays as base64.
     * @param streamed true to read the file without mapping it.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void read_whenFileWrittenByJsonWriter_readsChunksEqualToSource(final boolean base64, final boolean streamed)
            throws Exception {
        final var json = tempDir.resolve("books.json");
        Files.write(json, writeJson(base64).toByteArray());

        final List<DataChunk> expected;
        try (final var source = new PLYReader(TestFiles.get(PLY_FILE))) {
            expected = readAll(source);
        }

        try (final var reader = new JsonReader()) {
            if (streamed) {
                reader.setFileSizeLimitToKeepInMemory(0);
            }
            reader.setFile(json.toFile());
            final var actual = readAll(reader);

            assertEquals(expected.size(), actual.size());
            for (var i = 0; i < expected.size(); i++) {
                assertChunkEquals(expected.get(i), actual.get(i));
            }
        }
    }

    /**
     * Checks that writing a JSON file that was read gives the same bytes, in both encodings.
     *
     * @param base64   true to write arrays as base64.
     * @param streamed true to read the file without mapping it.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"false,false", "true,false", "false,true", "true,true"})
    void read_whenWrittenAgain_givesEqualBytes(final boolean base64, final boolean streamed) throws Exception {
        final var first = writeJson(base64).toByteArray();
        final var json = tempDir.resolve("books.json");
        Files.write(json, first);

        final var out = new ByteArrayOutputStream();
        try (final var reader = new JsonReader()) {
            if (streamed) {
                reader.setFileSizeLimitToKeepInMemory(0);
            }
            reader.setFile(json.toFile());
            final var writer = new JsonWriter(reader, out);
            writer.setBase64ArraysEnabled(base64);
            writer.write();
        }

        assertArrayEquals(first, out.toByteArray());
    }

    /**
     * Checks that writing a JSON file that was read with textures gives the same bytes, with embedded and with remote
     * textures.
     *
     * @param embedded true to embed the images, false to write remote URLs only.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenWrittenAgainWithTextures_givesEqualBytes(final boolean embedded) throws Exception {
        final var objFile = tempDir.resolve("mesh.obj");
        Files.write(objFile, Arrays.asList(OBJ_LINES));
        Files.write(tempDir.resolve("mesh.mtl"), Arrays.asList(MTL_LINES));
        Files.copy(TestFiles.get(SOURCE_TEXTURE_NAME).toPath(), tempDir.resolve("texture.jpg"),
                StandardCopyOption.REPLACE_EXISTING);

        final var writerListener = mock(JsonWriterListener.class);
        doAnswer(invocation -> new File(tempDir.toFile(), new File(invocation.<String>getArgument(1)).getName()))
                .when(writerListener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(tempDir.toFile(), new File(texture.getFileName()).getName());
        }).when(writerListener).onValidateTexture(any(), any());
        doAnswer(invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile())
                .when(writerListener).onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.<File>getArgument(1))
                .when(writerListener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        doReturn("http://example.com/texture").when(writerListener).onRemoteTextureUrlRequested(any(), any(), any());
        doReturn(REMOTE_ID).when(writerListener).onRemoteTextureIdRequested(any(), any(), any());

        final var first = new ByteArrayOutputStream();
        try (final var source = new OBJReader(objFile.toFile())) {
            final var writer = new JsonWriter(source, first, writerListener);
            writer.setEmbedTexturedEnabled(embedded);
            writer.setRemoteTextureUrlEnabled(!embedded);
            writer.setRemoteTextureIdEnabled(!embedded);
            writer.write();
        }
        final var json = tempDir.resolve("textured.json");
        Files.write(json, first.toByteArray());

        final var second = new ByteArrayOutputStream();
        try (final var reader = new JsonReader(json.toFile())) {
            final var writer = new JsonWriter(reader, second, writerListener);
            writer.setEmbedTexturedEnabled(embedded);
            writer.setRemoteTextureUrlEnabled(false);
            writer.setRemoteTextureIdEnabled(false);
            writer.write();

            assertTrue(writer.getLostFeatures().isEmpty());
        }

        assertTrue(first.size() > 0);
        assertArrayEquals(first.toByteArray(), second.toByteArray());
    }

    /**
     * Checks that textures written by {@link JsonWriter} (embedded and remote) are delivered back.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenFileWithTexturesWrittenByJsonWriter_deliversTextures() throws Exception {
        final var objFile = tempDir.resolve("mesh.obj");
        Files.write(objFile, Arrays.asList(OBJ_LINES));
        Files.write(tempDir.resolve("mesh.mtl"), Arrays.asList(MTL_LINES));
        Files.copy(TestFiles.get(SOURCE_TEXTURE_NAME).toPath(), tempDir.resolve("texture.jpg"),
                StandardCopyOption.REPLACE_EXISTING);

        final var writerListener = mock(JsonWriterListener.class);
        doAnswer(invocation -> new File(tempDir.toFile(), new File(invocation.<String>getArgument(1)).getName()))
                .when(writerListener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(tempDir.toFile(), new File(texture.getFileName()).getName());
        }).when(writerListener).onValidateTexture(any(), any());
        doAnswer(invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile())
                .when(writerListener).onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.<File>getArgument(1))
                .when(writerListener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        doReturn("http://example.com/texture").when(writerListener).onRemoteTextureUrlRequested(any(), any(), any());

        final var out = new ByteArrayOutputStream();
        try (final var source = new OBJReader(objFile.toFile())) {
            final var writer = new JsonWriter(source, out, writerListener);
            writer.setRemoteTextureUrlEnabled(true);
            writer.write();
        }
        final var json = tempDir.resolve("textured.json");
        Files.write(json, out.toByteArray());

        final var image = tempDir.resolve("loaded.jpg").toFile();
        final var listener = mock(JsonReaderListener.class);
        doReturn(image).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (final var reader = new JsonReader(json.toFile(), listener)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertNotNull(chunks.get(0).getMaterial());
            verify(listener, times(1)).onTextureReceived(eq(reader), anyInt(), anyInt(), anyInt());
            verify(listener, times(1)).onRemoteTexture(eq(reader), anyInt(), anyInt(), anyInt(),
                    eq("http://example.com/texture"), any());
        }
        assertArrayEquals(Files.readAllBytes(TestFiles.get(SOURCE_TEXTURE_NAME).toPath()),
                Files.readAllBytes(image.toPath()));
    }

    /**
     * Checks that a version 1 document without chunks finishes at once, and that the version is detected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenVersion1WithoutChunks_finishesAtOnce() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        try (final var reader = new JsonReader(write("mesh1.json", "{\"textures\":[],\"chunks\":[]}"), listener)) {
            assertTrue(reader.isValidFile());
            final var iterator = reader.read();

            assertFalse(iterator.hasNext());
            assertFalse(reader.isLocked());
            verify(listener).onReadEnd(reader);
        }
    }

    /**
     * Checks that a version 1 document is read with the members that follow the chunks, with white space.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenVersion1WrittenByHand_readsChunksAndNotifiesProgress() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var content = "{\"textures\":[],\n\"chunks\":[" + V1_POINTS + "," + V1_POINTS
                + "],\"minCorner\":[0,0,0],\"maxCorner\":[1,1,0]}\n";
        try (final var reader = new JsonReader(write("mesh1.json", content), listener)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(TRIANGLE_VERTICES * 3, chunks.get(1).getVerticesCoordinatesData().length);
            assertFalse(reader.isLocked());
            verify(listener, times(1)).onReadEnd(reader);
            final var progress = ArgumentCaptor.forClass(Float.class);
            verify(listener, times(V1_PROGRESS_NOTIFICATIONS)).onReadProgressChange(any(), progress.capture());
            assertEquals(1.0f, progress.getAllValues().getLast());
        }
    }

    /**
     * Checks that a version 1 document that is wrong after the last chunk is reported and the reader is unlocked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenVersion1HasRepeatedMemberAfterChunks_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var content = "{\"textures\":[],\"chunks\":[" + V1_POINTS
                + "],\"minCorner\":[0,0,0],\"minCorner\":[0,0,0]}";
        try (final var reader = new JsonReader(write("mesh1.json", content))) {
            final var iterator = reader.read();

            assertTrue(iterator.hasNext() || reader.isLocked());
            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a truncated version 1 file is rejected and the reader is unlocked.
     *
     * @param fraction percentage of the file that is kept.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"30", "60", "90"})
    void read_whenVersion1FileIsTruncated_throwsGeometryDataExceptionAndUnlocks(final int fraction) throws Exception {
        final var bytes = writeVersion1(createChunks()).toByteArray();
        final var json = tempDir.resolve("truncated1.json");
        Files.write(json, Arrays.copyOf(bytes, bytes.length * fraction / 100));

        try (final var reader = new JsonReader(json.toFile())) {
            assertThrows(GeometryDataException.class, () -> readAll(reader));
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that files written by {@link JsonWriter} as version 1 are read back equal to the source, with a memory
     * mapped and a streamed file access.
     *
     * @param streamed true to read the file without mapping it.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenVersion1WrittenByJsonWriter_readsChunksEqualToSource(final boolean streamed) throws Exception {
        final var json = tempDir.resolve("books1.json");
        final var out = new ByteArrayOutputStream();
        try (final var source = new PLYReader(TestFiles.get(PLY_FILE))) {
            final var writer = new JsonWriter(source, out);
            writer.setVersion(JsonWriter.VERSION_1);
            writer.write();
        }
        Files.write(json, out.toByteArray());

        final List<DataChunk> expected;
        try (final var source = new PLYReader(TestFiles.get(PLY_FILE))) {
            expected = readAll(source);
        }

        try (final var reader = new JsonReader()) {
            if (streamed) {
                reader.setFileSizeLimitToKeepInMemory(0);
            }
            reader.setFile(json.toFile());
            assertTrue(reader.isValidFile());
            final var actual = readAll(reader);

            assertEquals(expected.size(), actual.size());
            for (var i = 0; i < expected.size(); i++) {
                assertChunkEquals(expected.get(i), actual.get(i));
            }
        }
    }

    /**
     * Checks that every kind of chunk written as version 1 is read back with all its data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenVersion1HasEveryKindOfChunk_readsAllData() throws Exception {
        final var expected = createChunks();
        final var json = tempDir.resolve("kinds1.json");
        Files.write(json, writeVersion1(expected).toByteArray());

        try (final var reader = new JsonReader(json.toFile())) {
            final var actual = readAll(reader);

            assertEquals(expected.size(), actual.size());
            for (var i = 0; i < expected.size(); i++) {
                assertFullChunkEquals(expected.get(i), actual.get(i));
            }
            final var material = actual.getFirst().getMaterial();
            assertNotNull(material);
            assertEquals(MATERIAL_ID, material.getId());
            assertEquals(DIFFUSE_RED, material.getDiffuseRedColor());
            assertEquals(TEXTURE_ID, material.getDiffuseTextureMap().getId());
            assertEquals(SCALE, material.getDiffuseTextureMap().getScaleU());
            assertEquals(TextureWrapMode.CLAMP_TO_EDGE, material.getDiffuseTextureMap().getWrapModeU());
            assertEquals(TEXTURE_ID, material.getNormalTextureMap().getId());
            assertTrue(material.getNormalTextureMap().isSamplingDefault());
            assertNull(actual.get(1).getMaterial());
        }
    }

    /**
     * Checks that a version 1 file converted to version 2 and back to version 1 keeps its data.
     *
     * @param base64 true to write the arrays of version 2 as base64.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void read_whenVersion1IsConvertedToVersion2_keepsData(final boolean base64) throws Exception {
        final var expected = createChunks();
        final var v1 = tempDir.resolve("source1.json");
        Files.write(v1, writeVersion1(expected).toByteArray());

        final var v2 = tempDir.resolve("converted2.json");
        final var out2 = new ByteArrayOutputStream();
        try (final var reader = new JsonReader(v1.toFile())) {
            final var writer = new JsonWriter(reader, out2);
            writer.setBase64ArraysEnabled(base64);
            writer.write();
        }
        Files.write(v2, out2.toByteArray());
        assertTrue(out2.toString(StandardCharsets.UTF_8).startsWith(HEAD.substring(0, HEAD.length() - 1)));

        final var back = new ByteArrayOutputStream();
        try (final var reader = new JsonReader(v2.toFile())) {
            final var actual = readAll(reader);
            assertEquals(expected.size(), actual.size());
            for (var i = 0; i < expected.size(); i++) {
                assertFullChunkEquals(expected.get(i), actual.get(i));
            }
            final var writer = new JsonWriter(reader, back);
            writer.setVersion(JsonWriter.VERSION_1);
            writer.write();
        }
        assertArrayEquals(Files.readAllBytes(v1), back.toByteArray());
    }

    /**
     * Checks that the texture of a material is the one that is delivered to the listener, in both versions, even
     * when the size of the texture is not known (version 1 writes -1).
     *
     * @param version version written.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {JsonWriter.VERSION_1, JsonWriter.VERSION_2})
    void read_whenTexturedFileWrittenByJsonWriter_materialTextureIsTheDeliveredOne(final int version)
            throws Exception {
        final var objFile = tempDir.resolve("mesh.obj");
        Files.write(objFile, Arrays.asList(OBJ_LINES));
        Files.write(tempDir.resolve("mesh.mtl"), Arrays.asList(MTL_LINES));
        Files.copy(TestFiles.get(SOURCE_TEXTURE_NAME).toPath(), tempDir.resolve("texture.jpg"),
                StandardCopyOption.REPLACE_EXISTING);

        final var writerListener = mock(JsonWriterListener.class);
        doAnswer(invocation -> new File(tempDir.toFile(), new File(invocation.<String>getArgument(1)).getName()))
                .when(writerListener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(tempDir.toFile(), new File(texture.getFileName()).getName());
        }).when(writerListener).onValidateTexture(any(), any());
        doAnswer(invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile())
                .when(writerListener).onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.<File>getArgument(1))
                .when(writerListener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());

        final var out = new ByteArrayOutputStream();
        try (final var source = new OBJReader(objFile.toFile())) {
            final var writer = new JsonWriter(source, out, writerListener);
            writer.setVersion(version);
            writer.write();
        }
        final var json = tempDir.resolve("textured" + version + ".json");
        Files.write(json, out.toByteArray());

        final var image = tempDir.resolve("loaded" + version + ".jpg").toFile();
        final var listener = mock(JsonReaderListener.class);
        doReturn(image).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (final var reader = new JsonReader(json.toFile(), listener)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            final var captor = ArgumentCaptor.forClass(Integer.class);
            verify(listener).onTextureReceived(eq(reader), captor.capture(), anyInt(), anyInt());
            final var texture = chunks.getFirst().getMaterial().getDiffuseTextureMap();
            assertEquals(captor.getValue(), texture.getId());
        }
        assertArrayEquals(Files.readAllBytes(TestFiles.get(SOURCE_TEXTURE_NAME).toPath()),
                Files.readAllBytes(image.toPath()));
    }

    /**
     * Checks that the sizes of the textures of the materials of a version 1 document are taken from the table of
     * textures when the id is there, and that the size of the table may be unknown.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenVersion1TexturesHaveSizes_materialTexturesGetThem() throws Exception {
        final var content = "{\"textures\":[" + TEXTURE + ",{\"id\":" + OTHER_TEXTURE_ID
                + ",\"width\":-1,\"height\":-1,\"remoteId\":\"r\"}],"
                + "\"chunks\":[{\"material\":{\"id\":1,\"diffuseTextureId\":3,"
                + "\"bumpTextureId\":" + OTHER_TEXTURE_ID
                + ",\"normalTextureId\":5},\"vertexPositions\":[0,0,0]}]}";
        final var listener = mock(JsonReaderListener.class);
        try (final var reader = new JsonReader(write("sizes1.json", content), listener)) {
            final var chunks = readAll(reader);

            final var material = chunks.getFirst().getMaterial();
            assertEquals(TEXTURE_WIDTH, material.getDiffuseTextureMap().getWidth());
            assertEquals(TEXTURE_HEIGHT, material.getDiffuseTextureMap().getHeight());
            assertEquals(-1, material.getBumpTextureMap().getWidth());
            assertEquals(-1, material.getNormalTextureMap().getHeight());
            verify(listener).onRemoteTexture(reader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL,
                    REMOTE_ID);
            verify(listener).onRemoteTexture(reader, OTHER_TEXTURE_ID, -1, -1, null, "r");
        }
    }

    /**
     * Checks that chunks over the limit are returned in the same pieces as {@link BinaryReader} returns for the same
     * mesh and limit, whatever the encoding or the version of the document, with faces in random order, points, lines
     * and extra attributes.
     *
     * @param kind     numbers, base64 or v1.
     * @param streamed true to read the file without mapping it.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"numbers,false", "numbers,true", "base64,false", "base64,true", "v1,false", "v1,true"})
    void next_whenChunksExceedLimit_returnsPiecesEqualToBinaryReader(final String kind, final boolean streamed)
            throws Exception {
        final var chunks = createSplittableChunks();
        final var json = tempDir.resolve("split.json");
        final var version = "v1".equals(kind) ? JsonWriter.VERSION_1 : JsonWriter.VERSION_2;
        Files.write(json, writeChunks(chunks, version, "base64".equals(kind)).toByteArray());
        final var binary = tempDir.resolve("split.bin").toFile();
        writeBinary(chunks, binary);

        final List<DataChunk> expected;
        try (final var reader = new BinaryReader(binary)) {
            reader.setMaxVerticesInChunk(SPLIT_LIMIT);
            expected = readAll(reader);
        }
        assertTrue(expected.size() > chunks.size());

        try (final var reader = new JsonReader(json.toFile())) {
            if (streamed) {
                reader.setFileSizeLimitToKeepInMemory(0);
            }
            reader.setMaxVerticesInChunk(SPLIT_LIMIT);
            final var actual = readAll(reader);

            assertEquals(expected.size(), actual.size());
            for (var i = 0; i < expected.size(); i++) {
                assertFullChunkEquals(expected.get(i), actual.get(i));
                assertTrue(actual.get(i).getVerticesCoordinatesData().length / TRIANGLE_VERTICES <= SPLIT_LIMIT);
            }
            assertFalse(reader.isLocked());
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that a chunk that has no more vertices than the limit, whose number of vertices is not known before its
     * arrays (version 1), is returned as stored.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenVersion1ChunkFitsInLimit_returnsChunkAsStored() throws Exception {
        final var chunks = createChunks();
        final var json = tempDir.resolve("fits1.json");
        Files.write(json, writeChunks(chunks, JsonWriter.VERSION_1, false).toByteArray());

        try (final var reader = new JsonReader(json.toFile())) {
            final var whole = readAll(reader);
            reader.setMaxVerticesInChunk(SPLIT_LIMIT);
            final var limited = readAll(reader);

            assertEquals(chunks.size(), limited.size());
            for (var i = 0; i < chunks.size(); i++) {
                assertFullChunkEquals(whole.get(i), limited.get(i));
            }
        }
    }

    /**
     * Checks that, when the limit has not been set, nothing is copied to a temporary file even if the number of
     * vertices is not known.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenLimitIsUnlimited_neverCreatesTemporaryFile() throws Exception {
        final var content = "{\"textures\":[],\"chunks\":[{\"vertexPositions\":[" + SIX_VERTICES + "]}]}";
        try (final var reader = new JsonReader(write("unlimited1.json", content))) {
            reader.setMaxVerticesInChunk(GeometryReader.UNLIMITED_VERTICES);
            final var iterator = reader.read();
            assertNull(reader.getStagingPath());
            final var chunk = iterator.next();

            assertEquals(6 * TRIANGLE_VERTICES, chunk.getVerticesCoordinatesData().length);
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that documents written by hand with the counts after the arrays are staged and then compared with the
     * limit, and that each kind of array is read back or divided.
     *
     * @param limit limit of vertices.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"1", "2", "3", "5", "6", "7"})
    void next_whenCountsComeAfterArrays_stagesAndDecidesAfterwards(final int limit) throws Exception {
        final var chunk = "{\"primitiveType\":\"POINTS\",\"positions\":[" + SIX_VERTICES + "],"
                + "\"normals\":[" + SIX_VERTICES + "],\"textureCoords\":[0,0,1,1,2,2,3,3,4,4,5,5],"
                + "\"colors\":[1,2,3,4,5,6,7,8,9,10,11,12,13,14,15,16,17,18],"
                + "\"textureCoords2\":[null,0,1,1,2,2,3,3,4,4,5,5],"
                + "\"attributes\":[{\"name\":\"w\",\"componentType\":5126,\"components\":1,"
                + "\"values\":[1,2,3,4,5,6]}],\"vertexCount\":6}";
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + chunk + "],\"materials\":[]}";

        try (final var reader = new JsonReader(write("counts.json", content))) {
            final var whole = readAll(reader);
            reader.setMaxVerticesInChunk(limit);
            final var pieces = readAll(reader);

            assertEquals(1, whole.size());
            assertEquals((SIX + limit - 1) / limit, pieces.size());
            var vertices = 0;
            for (final var piece : pieces) {
                final var count = piece.getVerticesCoordinatesData().length / TRIANGLE_VERTICES;
                assertTrue(count <= limit);
                assertEquals(count * TRIANGLE_VERTICES, piece.getColorData().length);
                assertEquals(count, piece.getVertexAttribute("w").getValues().length);
                assertEquals(count * 2, piece.getSecondTextureCoordinatesData().length);
                vertices += count;
            }
            assertEquals(SIX, vertices);
            if (limit >= SIX) {
                assertFullChunkEquals(whole.getFirst(), pieces.getFirst());
                assertTrue(Float.isNaN(pieces.getFirst().getSecondTextureCoordinatesData()[0]));
            }
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that base64 arrays of a chunk over the limit are divided, with the three sizes of indices.
     *
     * @param type component type of the indices.
     * @param size size of each index in bytes.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"5121,1", "5123,2", "5125,4"})
    void next_whenBase64ChunkExceedsLimit_dividesIt(final int type, final int size) throws Exception {
        final var positions = ByteBuffer.allocate(Float.BYTES * SIX * TRIANGLE_VERTICES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : SIX_VERTICES.split(",")) {
            positions.putFloat(Float.parseFloat(value));
        }
        final var indices = ByteBuffer.allocate(size * SIX).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < SIX; i++) {
            switch (size) {
                case 1 -> indices.put((byte) i);
                case 2 -> indices.putShort((short) i);
                default -> indices.putInt(i);
            }
        }
        final var chunk = "{\"vertexCount\":6,\"indexCount\":6,\"indexComponentType\":" + type + ",\"indices\":\""
                + Base64.getEncoder().encodeToString(indices.array()) + "\",\"positions\":\""
                + Base64.getEncoder().encodeToString(positions.array()) + "\"}";
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + chunk + "],\"materials\":[]}";

        try (final var reader = new JsonReader(write("b64.json", content))) {
            reader.setMaxVerticesInChunk(HAND_LIMIT);
            final var pieces = readAll(reader);

            assertEquals(2, pieces.size());
            assertArrayEquals(new int[]{0, 1, 2}, pieces.get(0).getIndicesData());
            assertArrayEquals(new int[]{0, 1, 2}, pieces.get(1).getIndicesData());
            assertEquals(PrimitiveType.TRIANGLES, pieces.get(1).getPrimitiveType());
        }
    }

    /**
     * Checks that the temporary file is reused by the chunks and deleted when the last piece has been returned.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSeveralChunksExceedLimit_reusesTemporaryFileAndDeletesItAtTheEnd() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + SIX_POINTS + "," + POINTS + "," + SIX_POINTS
                + "],\"materials\":[],\"chunkCount\":3}";
        try (final var reader = new JsonReader(write("reuse.json", content), listener)) {
            reader.setMaxVerticesInChunk(2);
            final var iterator = reader.read();
            assertNull(reader.getStagingPath());

            iterator.next();
            final var path = reader.getStagingPath();
            assertNotNull(path);
            assertTrue(Files.exists(path));

            var pieces = 1;
            while (iterator.hasNext()) {
                iterator.next();
                pieces++;
                if (iterator.hasNext()) {
                    assertTrue(reader.isLocked());
                }
                if (reader.getStagingPath() != null) {
                    assertEquals(path, reader.getStagingPath());
                }
            }

            assertEquals(3 + 2 + 3, pieces);
            assertFalse(Files.exists(path));
            assertNull(reader.getStagingPath());
            assertFalse(reader.isLocked());
            verify(listener, times(1)).onReadEnd(reader);

            final var progress = ArgumentCaptor.forClass(Float.class);
            verify(listener, times(pieces + 1)).onReadProgressChange(any(), progress.capture());
            final var values = progress.getAllValues();
            for (var i = 1; i < values.size(); i++) {
                assertTrue(values.get(i) >= values.get(i - 1));
            }
            assertEquals(1.0f, values.getLast());
        }
    }

    /**
     * Checks that the temporary file is deleted when the reader is closed, or abandons the reading, before the last
     * piece, and that the reader can read again.
     *
     * @param close true to close the reader, false to abandon the reading.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void close_whenPiecesAreLeft_deletesTemporaryFile(final boolean close) throws Exception {
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + SIX_POINTS + "],\"materials\":[]}";
        final var reader = new JsonReader(write("close.json", content));
        try {
            reader.setMaxVerticesInChunk(2);
            final var iterator = reader.read();
            iterator.next();
            final var path = reader.getStagingPath();
            assertTrue(iterator.hasNext());
            assertTrue(Files.exists(path));

            if (close) {
                reader.close();
            } else {
                reader.abandonReading();
                assertFalse(reader.isLocked());
                assertEquals(SIX / 2, readAll(reader).size());
            }

            assertFalse(Files.exists(path));
            assertNull(reader.getStagingPath());
        } finally {
            reader.close();
        }
    }

    /**
     * Checks that a limit that cannot hold a primitive fails, unlocks the reader and leaves no temporary file.
     *
     * @param content chunk of the document.
     * @param limit   limit of vertices.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"'{\"vertexCount\":3,\"indices\":[0,1,2],\"positions\":[0,0,0,1,0,0,0,1,0]}',2",
            "'{\"primitiveType\":\"LINES\",\"vertexCount\":3,\"indices\":[0,1],\"positions\":[0,0,0,1,0,0,0,1,0]}',1"})
    void next_whenLimitIsLowerThanAPrimitive_throwsGeometryDataExceptionAndUnlocks(final String content,
            final int limit)
            throws Exception {
        final var document = HEAD + "\"textures\":[],\"chunks\":[" + content + "],\"materials\":[]}";
        try (final var reader = new JsonReader(write("small-limit.json", document))) {
            reader.setMaxVerticesInChunk(limit);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that a limit that cannot hold a primitive fails in a version 1 document, whose chunk is staged first.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenVersion1LimitIsLowerThanAPrimitive_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var content = "{\"textures\":[],\"chunks\":[{\"indices\":[0,1,2],\"vertexPositions\":["
                + "0,0,0,1,0,0,0,1,0]}]}";
        try (final var reader = new JsonReader(write("small-limit1.json", content))) {
            reader.setMaxVerticesInChunk(2);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Checks that chunks over the limit that are not valid are reported, whether they are found while they are copied
     * or when they are divided, that the reader is unlocked, and that the temporary file is deleted.
     *
     * @param chunk chunk of the document.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"vertexCount\":4,\"positions\":[" + SIX_VERTICES + "]}",
            "{\"positions\":[0,0,0,1,0,0,0,1,0,1,1,0,2,0,0,0,2]}",
            "{\"positions\":[" + SIX_VERTICES + "],\"vertexCount\":5}",
            "{\"vertexCount\":6,\"indexCount\":4,\"indices\":[0,1,2],\"positions\":[" + SIX_VERTICES + "]}",
            "{\"indices\":[0,1,2],\"indexCount\":4,\"positions\":[" + SIX_VERTICES + "]}",
            "{\"vertexCount\":6,\"normals\":[0,0,1,0,0,1,0,0,1],\"positions\":[" + SIX_VERTICES + "]}",
            "{\"vertexCount\":6,\"colorComponents\":3,\"colors\":[300,0,0],\"positions\":[" + SIX_VERTICES + "]}",
            "{\"positions\":[" + SIX_VERTICES + "],\"colors\":[1,2,3]}",
            "{\"positions\":[" + SIX_VERTICES + "],\"textureCoords\":[1,2,3]}",
            "{\"vertexCount\":6,\"indices\":[0,1,2,3],\"positions\":[" + SIX_VERTICES + "]}",
            "{\"vertexCount\":6,\"indices\":[0,1,9],\"positions\":[" + SIX_VERTICES + "]}",
            "{\"primitiveType\":\"TRIANGLES\",\"vertexCount\":4,\"positions\":[0,0,0,1,0,0,0,1,0,1,1,0]}",
            "{\"vertexCount\":6,\"positions\":[" + SIX_VERTICES + "],\"attributes\":[{\"name\":\"a\","
                    + "\"componentType\":5125,\"components\":1,\"values\":[1,2,3,4,5,6]}]}",
            "{\"vertexCount\":6,\"positions\":[" + SIX_VERTICES + "],\"attributes\":[{\"name\":\"a\","
                    + "\"components\":1,\"values\":[1,2,3,4,5,6]},{\"name\":\"a\",\"components\":1,"
                    + "\"values\":[1,2,3,4,5,6]}]}",
            "{\"vertexCount\":6,\"positions\":[" + SIX_VERTICES + "],\"attributes\":[{\"components\":1,"
                    + "\"values\":[1,2,3,4,5,6]}]}",
            "{\"positions\":[" + SIX_VERTICES + "],\"attributes\":[{\"name\":\"a\",\"components\":4,"
                    + "\"values\":[1,2,3,4,5,6]}]}",
            "{\"positions\":[" + SIX_VERTICES + "],\"attributes\":[{\"name\":\"a\",\"components\":0,"
                    + "\"values\":[1,2,3,4,5,6]}]}",
            "{\"positions\":[" + SIX_VERTICES + "],\"attributes\":[{\"name\":\"a\",\"components\":1,"
                    + "\"values\":[1,2,3,4,5]}]}",
            "{\"vertexCount\":6,\"indexCount\":3,\"indices\":\"AAEC\",\"positions\":[" + SIX_VERTICES + "]}",
            "{\"vertexCount\":6,\"positions\":\"AAAA\"}",
            "{\"positions\":\"AAAA\"}",
            "{\"positions\":\"AAAAAA==\"}",
            "{\"vertexCount\":6,\"positions\":[" + SIX_VERTICES + ",1,2,3]}",
            "{\"vertexCount\":6,\"positions\":[0,0,0]}",
            "{\"vertexCount\":6,\"positions\":[" + SIX_VERTICES + "],\"positions\":[]}"})
    void next_whenChunkOverLimitIsNotValid_throwsGeometryDataExceptionAndDeletesTemporaryFile(final String chunk)
            throws Exception {
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + chunk + "],\"materials\":[]}";
        try (final var reader = new JsonReader(write("invalid-split.json", content))) {
            reader.setMaxVerticesInChunk(HAND_LIMIT);

            assertThrows(GeometryDataException.class, () -> readAll(reader));

            assertFalse(reader.isLocked());
            assertNull(reader.getStagingPath());

            // and the reader can be used again
            reader.setFile(write("valid-split.json", HEAD + "\"textures\":[],\"chunks\":[" + SIX_POINTS
                    + "],\"materials\":[]}"));
            assertEquals(2, readAll(reader).size());
        }
    }

    /**
     * Checks that the chunks that follow a chunk that was divided are read.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenChunkAfterDividedChunkIsNotValid_throwsGeometryDataExceptionAfterThePieces() throws Exception {
        final var content = HEAD + "\"textures\":[],\"chunks\":[" + SIX_POINTS + "," + CORRUPT_CHUNK
                + "],\"materials\":[]}";
        try (final var reader = new JsonReader(write("after-split.json", content))) {
            reader.setMaxVerticesInChunk(HAND_LIMIT);
            final var iterator = reader.read();

            assertTrue(iterator.hasNext());
            iterator.next();
            assertTrue(iterator.hasNext());
            iterator.next();
            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
            assertNull(reader.getStagingPath());
        }
    }

    /**
     * Creates a scene with a material that has a texture whose image does not exist.
     *
     * @return a new scene.
     */
    private static Scene texturedScene() {
        final var material = new Material();
        material.setDiffuseTextureMap(new Texture("missing.png", 1));
        final var builder = new Scene.Builder();
        builder.addMaterial(material);
        return builder.build();
    }

    /**
     * Writes the sample scene and its chunks.
     *
     * @param base64 true to write arrays as base64.
     * @return written file.
     * @throws Exception if writing fails.
     */
    private File writeSampleScene(final boolean base64) throws Exception {
        final var scene = SceneSamples.scene();
        return writeScene("scene.json", scene, SceneTestSources.sampleChunks(scene), base64);
    }

    /**
     * Writes the big grid and its scene.
     *
     * @param scene  scene of the grid.
     * @param chunk  chunk of the grid.
     * @param base64 true to write arrays as base64.
     * @return written file.
     * @throws Exception if writing fails.
     */
    private File writeGrid(final Scene scene, final DataChunk chunk, final boolean base64) throws Exception {
        return writeScene("grid.json", scene, List.of(chunk), base64);
    }

    /**
     * Writes a scene and its chunks.
     *
     * @param name   name of the file.
     * @param scene  scene.
     * @param chunks chunks.
     * @param base64 true to write arrays as base64.
     * @return written file.
     * @throws Exception if writing fails.
     */
    private File writeScene(final String name, final Scene scene, final List<DataChunk> chunks, final boolean base64)
            throws Exception {
        final var file = tempDir.resolve(name).toFile();
        try (final var stream = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(SceneTestSources.source(scene, chunks), stream);
            writer.setBase64ArraysEnabled(base64);
            writer.setScene(scene);
            writer.write();
        }
        return file;
    }

    /**
     * Creates the descriptions of some chunks.
     *
     * @param count number of chunks.
     * @return list of chunk documents.
     */
    private static List<String> pointChunks(final int count) {
        final var result = new ArrayList<String>();
        for (var i = 0; i < count; i++) {
            result.add(POINTS);
        }
        return result;
    }

    /**
     * Writes the PLY file used by tests as JSON.
     *
     * @param base64 true to write arrays as base64.
     * @return written bytes.
     * @throws Exception if something fails.
     */
    private static ByteArrayOutputStream writeJson(final boolean base64) throws Exception {
        final var out = new ByteArrayOutputStream();
        try (final var source = new PLYReader(TestFiles.get(PLY_FILE))) {
            final var writer = new JsonWriter(source, out);
            writer.setBase64ArraysEnabled(base64);
            writer.write();
        }
        return out;
    }

    /**
     * Creates chunks of every kind that version 1 can store: a triangle with a material, normals, texture
     * coordinates, colours, name and transform; points; lines; a chunk with a second set of texture coordinates;
     * one with float colours; and one with extra attributes.
     *
     * @return the chunks.
     * @throws Exception if the transform cannot be created.
     */
    private static List<DataChunk> createChunks() throws Exception {
        final var triangle = new DataChunk();
        triangle.setPrimitiveType(PrimitiveType.TRIANGLES);
        triangle.setName("roof");
        triangle.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        triangle.setIndicesData(new int[]{0, 1, 2});
        triangle.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        triangle.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        triangle.setColorData(new short[]{10, 20, 30, 40, 50, 60, 70, 80, 90});
        triangle.setColorComponents(TRIANGLE_VERTICES);
        triangle.setMinX(0);
        triangle.setMinY(0);
        triangle.setMinZ(0);
        triangle.setMaxX(1);
        triangle.setMaxY(1);
        triangle.setMaxZ(0);
        triangle.setMaterial(createMaterial());
        final var matrix = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        matrix.setElementAt(1, MATRIX_SIZE - 1, TRANSLATION_Y);
        triangle.setTransform(new ProjectiveTransformation3D(matrix));

        final var points = new DataChunk();
        points.setPrimitiveType(PrimitiveType.POINTS);
        points.setVerticesCoordinatesData(new float[]{1, 2, 3, 4, 5, 6});
        setBox(points, 1, 2, TRIANGLE_VERTICES, POINTS_MAX_X, POINTS_MAX_Y, POINTS_MAX_Z);

        final var lines = new DataChunk();
        lines.setPrimitiveType(PrimitiveType.LINES);
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1});
        lines.setIndicesData(new int[]{0, 1});
        setBox(lines, 0, 0, 0, 1, 1, 1);

        final var second = new DataChunk();
        second.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        second.setIndicesData(new int[]{0, 1, 2});
        second.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        second.setSecondTextureCoordinatesData(new float[]{1, 1, 0, 0, 1, 0});
        setBox(second, 0, 0, 0, 1, 1, 0);

        final var floatColors = new DataChunk();
        floatColors.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        floatColors.setIndicesData(new int[]{0, 1, 2});
        floatColors.setFloatColorData(new float[]{0.5f, 0.25f, 0.125f, 1, 0, 0.75f, 0.5f, 0.25f, 0.1f, 0.2f,
                0.3f, 0.4f});
        floatColors.setColorComponents(RGBA);
        setBox(floatColors, 0, 0, 0, 1, 1, 0);

        final var attributes = new DataChunk();
        attributes.setPrimitiveType(PrimitiveType.POINTS);
        attributes.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        attributes.addVertexAttribute(new VertexAttribute("weight", 1, new float[]{0.5f, 1.5f}));
        attributes.addVertexAttribute(new VertexAttribute("uv3", 2, new float[]{1, 2, 3, 4}));
        setBox(attributes, 0, 0, 0, 1, 0, 0);

        return List.of(triangle, points, lines, second, floatColors, attributes);
    }

    /**
     * Sets the bounding box of a chunk.
     *
     * @param chunk chunk to be updated.
     * @param minX  minimum X.
     * @param minY  minimum Y.
     * @param minZ  minimum Z.
     * @param maxX  maximum X.
     * @param maxY  maximum Y.
     * @param maxZ  maximum Z.
     */
    private static void setBox(final DataChunk chunk, final float minX, final float minY, final float minZ,
                               final float maxX, final float maxY, final float maxZ) {
        chunk.setMinX(minX);
        chunk.setMinY(minY);
        chunk.setMinZ(minZ);
        chunk.setMaxX(maxX);
        chunk.setMaxY(maxY);
        chunk.setMaxZ(maxZ);
    }

    /**
     * Creates a material with colours, PBR properties and two texture maps, one of them with sampling.
     *
     * @return the material.
     */
    private static Material createMaterial() {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setDiffuseColor(DIFFUSE_RED, DIFFUSE_GREEN, DIFFUSE_BLUE);
        material.setSpecularCoefficient(SPECULAR_COEFFICIENT);
        material.setTransparency(MATERIAL_TRANSPARENCY);
        material.setIllumination(Illumination.HIGHLIGHT_ON);
        material.setMetallicFactor(SPECULAR_COEFFICIENT);
        material.setAlphaMode(AlphaMode.BLEND);
        material.setDoubleSided(true);
        final var diffuse = new Texture(TEXTURE_ID);
        diffuse.setScaleU(SCALE);
        diffuse.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        diffuse.setTextureCoordinatesSet(1);
        material.setDiffuseTextureMap(diffuse);
        material.setNormalTextureMap(new Texture(TEXTURE_ID));
        return material;
    }

    /**
     * Creates chunks that exceed {@link #SPLIT_LIMIT}: indexed triangles with random faces, normals, texture
     * coordinates, colours, name, material and transform; triangles with the second texture coordinates, float colours
     * and extra attributes; points with colours; lines; and a chunk that fits in the limit.
     *
     * @return the chunks.
     * @throws Exception if the transform cannot be created.
     */
    private static List<DataChunk> createSplittableChunks() throws Exception {
        final var random = new Random(SEED);

        final var triangles = randomChunk(random, PrimitiveType.TRIANGLES, BIG_VERTICES, BIG_TRIANGLES);
        triangles.setName("big");
        triangles.setNormalsData(randomFloats(random, BIG_VERTICES * TRIANGLE_VERTICES));
        triangles.setTextureCoordinatesData(randomFloats(random, BIG_VERTICES * 2));
        triangles.setColorData(randomColors(random, BIG_VERTICES * TRIANGLE_VERTICES));
        triangles.setColorComponents(TRIANGLE_VERTICES);
        triangles.setMaterial(createMaterial());
        final var matrix = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        triangles.setTransform(new ProjectiveTransformation3D(matrix));

        final var extras = randomChunk(random, PrimitiveType.TRIANGLES, BIG_VERTICES, BIG_TRIANGLES);
        extras.setSecondTextureCoordinatesData(randomFloats(random, BIG_VERTICES * 2));
        extras.setFloatColorData(randomFloats(random, BIG_VERTICES * RGBA));
        extras.setColorComponents(RGBA);
        extras.addVertexAttribute(new VertexAttribute("weight", 1, randomFloats(random, BIG_VERTICES)));
        extras.addVertexAttribute(new VertexAttribute("uv3", ATTRIBUTE_COMPONENTS,
                randomFloats(random, BIG_VERTICES * ATTRIBUTE_COMPONENTS)));

        final var points = randomChunk(random, PrimitiveType.POINTS, POINT_VERTICES, 0);
        points.setColorData(randomColors(random, POINT_VERTICES * TRIANGLE_VERTICES));
        points.setColorComponents(TRIANGLE_VERTICES);

        final var lines = randomChunk(random, PrimitiveType.LINES, LINE_VERTICES, LINE_COUNT);

        final var small = randomChunk(random, PrimitiveType.TRIANGLES, SMALL_VERTICES, SMALL_VERTICES);
        small.setNormalsData(randomFloats(random, SMALL_VERTICES * TRIANGLE_VERTICES));

        return List.of(triangles, extras, points, lines, small);
    }

    /**
     * Creates a chunk with random positions and random indices.
     *
     * @param random     generator of random values.
     * @param type       primitive type.
     * @param vertices   number of vertices.
     * @param primitives number of primitives, or zero for a chunk without indices.
     * @return the chunk, with its bounding box.
     */
    private static DataChunk randomChunk(final Random random, final PrimitiveType type, final int vertices,
                                         final int primitives) {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(type);
        final var positions = randomFloats(random, vertices * TRIANGLE_VERTICES);
        chunk.setVerticesCoordinatesData(positions);
        if (primitives > 0) {
            final var indices = new int[primitives * type.verticesPerPrimitive()];
            for (var i = 0; i < indices.length; i++) {
                indices[i] = random.nextInt(vertices);
            }
            chunk.setIndicesData(indices);
        }
        final var min = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
        final var max = new float[]{-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (var i = 0; i < positions.length; i++) {
            min[i % TRIANGLE_VERTICES] = Math.min(min[i % TRIANGLE_VERTICES], positions[i]);
            max[i % TRIANGLE_VERTICES] = Math.max(max[i % TRIANGLE_VERTICES], positions[i]);
        }
        setBox(chunk, min[0], min[1], min[2], max[0], max[1], max[2]);
        return chunk;
    }

    /**
     * Creates random floats.
     *
     * @param random generator of random values.
     * @param count  number of values.
     * @return the values.
     */
    private static float[] randomFloats(final Random random, final int count) {
        final var result = new float[count];
        for (var i = 0; i < count; i++) {
            result[i] = random.nextFloat() * COORDINATE_RANGE;
        }
        return result;
    }

    /**
     * Creates random colour components.
     *
     * @param random generator of random values.
     * @param count  number of values.
     * @return the values, between 0 and 255.
     */
    private static short[] randomColors(final Random random, final int count) {
        final var result = new short[count];
        for (var i = 0; i < count; i++) {
            result[i] = (short) random.nextInt(COLOR_LEVELS);
        }
        return result;
    }

    /**
     * Writes chunks as a JSON document through a mocked reader.
     *
     * @param chunks  chunks to be written.
     * @param version version of the document.
     * @param base64  true to write arrays as base64 (version 2).
     * @return written bytes.
     * @throws Exception if something fails.
     */
    private static ByteArrayOutputStream writeChunks(final List<DataChunk> chunks, final int version,
                                                     final boolean base64) throws Exception {
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(mockReader(chunks), out);
        writer.setVersion(version);
        writer.setBase64ArraysEnabled(base64);
        writer.write();
        return out;
    }

    /**
     * Writes chunks as a binary file through a mocked reader.
     *
     * @param chunks chunks to be written.
     * @param file   file to be written.
     * @throws Exception if something fails.
     */
    private static void writeBinary(final List<DataChunk> chunks, final File file) throws Exception {
        new BinaryWriter(mockReader(chunks), file).write();
    }

    /**
     * Creates a reader that returns some chunks.
     *
     * @param chunks chunks to be returned.
     * @return the mocked reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader mockReader(final List<DataChunk> chunks) throws Exception {
        final var reader = mock(GeometryReader.class);
        final var iterator = mock(DataChunkIterator.class);
        final var source = chunks.iterator();
        doReturn(iterator).when(reader).read();
        when(iterator.hasNext()).thenAnswer(invocation -> source.hasNext());
        when(iterator.next()).thenAnswer(invocation -> source.next());
        return reader;
    }

    /**
     * Writes chunks as a JSON document of version 1 through a mocked reader.
     *
     * @param chunks chunks to be written.
     * @return written bytes.
     * @throws Exception if something fails.
     */
    private static ByteArrayOutputStream writeVersion1(final List<DataChunk> chunks) throws Exception {
        final var reader = mock(GeometryReader.class);
        final var iterator = mock(DataChunkIterator.class);
        final var source = chunks.iterator();
        doReturn(iterator).when(reader).read();
        when(iterator.hasNext()).thenAnswer(invocation -> source.hasNext());
        when(iterator.next()).thenAnswer(invocation -> source.next());
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(reader, out);
        writer.setVersion(JsonWriter.VERSION_1);
        writer.write();
        return out;
    }

    /**
     * Checks that two chunks have the same data, including the optional fields and the material.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertFullChunkEquals(final DataChunk expected, final DataChunk actual) {
        assertChunkEquals(expected, actual);
        assertArrayEquals(expected.getSecondTextureCoordinatesData(), actual.getSecondTextureCoordinatesData());
        assertArrayEquals(expected.getFloatColorData(), actual.getFloatColorData());
        assertEquals(expected.getVertexAttributes().size(), actual.getVertexAttributes().size());
        for (var i = 0; i < expected.getVertexAttributes().size(); i++) {
            final var a = expected.getVertexAttributes().get(i);
            final var b = actual.getVertexAttributes().get(i);
            assertEquals(a.getName(), b.getName());
            assertEquals(a.getComponents(), b.getComponents());
            assertArrayEquals(a.getValues(), b.getValues());
        }
        assertEquals(expected.isTransformAvailable(), actual.isTransformAvailable());
        if (expected.isTransformAvailable()) {
            final var matrix = expected.getTransform().asMatrix();
            final var other = actual.getTransform().asMatrix();
            for (var i = 0; i < TRANSFORM_VALUES; i++) {
                assertEquals(matrix.getElementAtIndex(i), other.getElementAtIndex(i), MATRIX_DELTA);
            }
        }
        assertEquals(expected.getMaterial() == null, actual.getMaterial() == null);
    }

    /**
     * Writes a text file in the temporary folder.
     *
     * @param name    name of the file.
     * @param content content of the file.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final String name, final String content) throws IOException {
        final var f = tempDir.resolve(name);
        Files.writeString(f, content, StandardCharsets.UTF_8);
        return f.toFile();
    }

    /**
     * Reads every chunk of a reader.
     *
     * @param reader reader that is ready.
     * @return chunks read.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Checks that two chunks have the same data.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertChunkEquals(final DataChunk expected, final DataChunk actual) {
        assertEquals(expected.getPrimitiveType(), actual.getPrimitiveType());
        assertEquals(expected.getName(), actual.getName());
        assertArrayEquals(expected.getVerticesCoordinatesData(), actual.getVerticesCoordinatesData());
        assertArrayEquals(expected.getIndicesData(), actual.getIndicesData());
        assertArrayEquals(expected.getNormalsData(), actual.getNormalsData());
        assertArrayEquals(expected.getTextureCoordinatesData(), actual.getTextureCoordinatesData());
        assertArrayEquals(expected.getColorData(), actual.getColorData());
        assertEquals(expected.getColorComponents(), actual.getColorComponents());
        assertEquals(expected.getMinX(), actual.getMinX());
        assertEquals(expected.getMinY(), actual.getMinY());
        assertEquals(expected.getMinZ(), actual.getMinZ());
        assertEquals(expected.getMaxX(), actual.getMaxX());
        assertEquals(expected.getMaxY(), actual.getMaxY());
        assertEquals(expected.getMaxZ(), actual.getMaxZ());
    }
}
