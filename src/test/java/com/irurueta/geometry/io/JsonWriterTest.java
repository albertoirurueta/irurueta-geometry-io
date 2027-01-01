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
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.json.JsonText;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link JsonWriter}.
 */
class JsonWriterTest {

    /**
     * Value over the maximum of a colour, as read from an OBJ material whose colour is 1.5.
     */
    private static final short OVER_RANGE = 382;

    /**
     * One half.
     */
    private static final float HALF = 0.5f;

    /**
     * One quarter.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Three quarters.
     */
    private static final float THREE_QUARTERS = 0.75f;

    /**
     * Three.
     */
    private static final float THREE = 3.0f;

    /**
     * Identifier of the material of the PBR test.
     */
    private static final int MATERIAL_ID = 5;

    /**
     * Name of the texture image used by generated materials.
     */
    private static final String TEXTURE_NAME = "texture.jpg";

    /**
     * Name of the PLY file used when the mesh content is irrelevant.
     */
    private static final String PLY_FILE = "ply/booksBinary.ply";

    /**
     * Name of the image copied as the texture of generated materials.
     */
    private static final String SOURCE_TEXTURE_NAME = "obj/hierronegro.jpg";

    /**
     * Name of the listener method notified when a texture is validated.
     */
    private static final String ON_VALIDATE_TEXTURE = "onValidateTexture";

    /**
     * Name of the listener method notified when a texture has been validated.
     */
    private static final String ON_DID_VALIDATE_TEXTURE = "onDidValidateTexture";

    /**
     * Name of the listener method notified when a texture is received.
     */
    private static final String ON_TEXTURE_RECEIVED = "onTextureReceived";

    /**
     * Name of the listener method notified when texture data is available.
     */
    private static final String ON_TEXTURE_DATA_AVAILABLE = "onTextureDataAvailable";

    /**
     * Name of the listener method notified when texture data has been processed.
     */
    private static final String ON_TEXTURE_DATA_PROCESSED = "onTextureDataProcessed";

    /**
     * Prefix of the remote urls provided by listeners.
     */
    private static final String REMOTE_URL_PREFIX = "https://www.irurueta.com/image?id=";

    /**
     * Lines of a mesh whose vertices, normals and texture coordinates are not finite numbers.
     */
    private static final String[] NON_FINITE_OBJ_LINES = {"mtllib mesh.mtl", "g default", "v NaN 0 0", "v 1 0 0",
            "v 0 1 0", "vt NaN 0", "vt 1 0", "vt 0 1", "vn NaN 0 1", "usemtl m1", "f 1/1/1 2/2/1 3/3/1"};

    /**
     * Name of the chunks written by tests.
     */
    private static final String CHUNK_NAME = "mesh";

    /**
     * Size in bytes of the blocks in which the writer reads images.
     */
    private static final int IMAGE_BLOCK_SIZE = 3 * 4096;

    /**
     * Remote value with a quote and a backslash, as provided by listeners.
     */
    private static final String RAW_REMOTE_VALUE = "a\"b\\c";

    /**
     * JSON text of {@link #RAW_REMOTE_VALUE}.
     */
    private static final String ESCAPED_REMOTE_VALUE = "\"a\\\"b\\\\c\"";

    /**
     * Size of the transformation matrices.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Translation along X of the transformations.
     */
    private static final double TRANSLATION_X = 2.0;

    /**
     * Translation along Y of the transformations.
     */
    private static final double TRANSLATION_Y = 3.0;

    /**
     * Minimum value of the progress notifications.
     */
    private static final float MIN_PROGRESS = 0.0f;

    /**
     * Maximum value of the progress notifications.
     */
    private static final float MAX_PROGRESS = 1.0f;

    /**
     * Lines of a small mesh with a triangle using a material.
     */
    private static final String[] OBJ_LINES = {"mtllib mesh.mtl", "g default", "v 0 0 0", "v 1 0 0", "v 0 1 0",
            "vt 0 0", "vt 1 0", "vt 0 1", "vn 0 0 1", "usemtl m1", "f 1/1/1 2/2/1 3/3/1"};

    /**
     * Lines of a mesh containing malformed vertices.
     */
    private static final String[] MALFORMED_OBJ_LINES = {"mtllib mesh.mtl", "g default", "v a b c", "v 1 0 0",
            "v 0 1 0", "usemtl m1", "f 1 2 3"};

    /**
     * Lines of a material library having all kinds of texture maps.
     */
    private static final String[] MTL_LINES = {"newmtl m1", "illum 2", "Ka 0.1 0.1 0.1", "Kd 0.5 0.5 0.5",
            "Ks 0.2 0.2 0.2", "d 0.5", "map_Ka texture.jpg", "map_Kd texture.jpg", "map_Ks texture.jpg",
            "map_d texture.jpg", "bump texture.jpg"};

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a writer without a scene writes the same bytes as develop, which does not know about scenes, for
     * static and animated sources. The digests are those of the documents written by a build of develop.
     *
     * @param name     name of the source file.
     * @param animated true to enable animated reading of the source.
     * @param mode     version 2 with numbers, version 2 with base64 arrays, or version 1.
     * @param digest   SHA-256 of the document written by develop.
     * @throws Exception if writing fails.
     */
    @ParameterizedTest
    @CsvSource({
        "obj/pitcher.obj,false,numbers,144568556e333d284cab285c0dd6d09f15e3ec5d8e52a69faa8e4d142495c184",
        "obj/pitcher.obj,false,base64,bd800208563f38f9922c5fea314e6ec475a69ecc4c2a03a2987cf27122d5dd1e",
        "obj/pitcher.obj,false,v1,3929c0a35eb2a64db3ac673ba07bc2e77ff03a58c4fbf4974e50ba6f4fc13011",
        "gltf/SimpleSkin.gltf,true,numbers,876d39f5cb7e820b8e3c09f7b38893c04dfa9246b94097a7c6bb99adc523ca31",
        "gltf/SimpleSkin.gltf,true,base64,18c63b2f6c7a9c2770ce9b3162c06c5f387294a1879f922797d9f29ce8395dd4",
        "gltf/SimpleSkin.gltf,true,v1,b03d76a574ba63028210233ab5c10bd3482a210eb30ea03799746c194a68bfdd",
        "gltf/RiggedSimple.glb,false,numbers,b1b8d4aa302c9c8298724c160acdd6fa55b2fde4c4c057f95ad4c560b9b2d089",
        "gltf/RiggedSimple.glb,false,base64,be80a3b5adeb4815cd9ffb667af5b4b08a8a04b8b5d9bb14f970d49c577a474a",
        "gltf/RiggedSimple.glb,false,v1,3dde636fb27e6ae6b7d2436ac6e3a1c8f7b7b2cf25eaaa64dfce851e34cce828",
        "gltf/RiggedSimple.glb,true,numbers,afc3fd0abcbe635664b42270342d77084687f8450bc97ab1053fdf6cafced844",
        "gltf/RiggedSimple.glb,true,base64,e02d0958693f32dc8af710df898ea5ac7d6ccb18cc06dec5390e772418e12bad",
        "gltf/RiggedSimple.glb,true,v1,d8939117dcae96c694c5b891f26aa9e967aa21f03fb07193c67848794ede4e08",
        "gltf/AnimatedMorphCube.glb,true,numbers,1222df04e958050a22dbe8fb4674c25270c7082f2cb2e28a342abc37ec4f152e",
        "gltf/AnimatedMorphCube.glb,true,base64,c505322d66e3fbdc3c0d73ccf20d760c2f9d2e5e0164e50ea2e0aaeba8db6d8f",
        "gltf/AnimatedMorphCube.glb,true,v1,8408b1b482a4b2a28138cf2c940ef44b6117727569d5522bb9a931e4f00f2852",
        "collada/authored-skinned-morphed.dae,false,numbers,"
                + "7862039a16f56d4b7b68cb5c231f4d393eb7a9a122c3890d2481091494af479f",
        "collada/authored-skinned-morphed.dae,false,base64,"
                + "92a58239af462dd4787b331f5cf8795b0319f7f004eac058143c23d50b89be97",
        "collada/authored-skinned-morphed.dae,false,v1,"
                + "5c93c08880583b269f52c1bac9a272c3ec2bae8017f9eaa1c9fd4ab9bb331930",
        "collada/authored-skinned-morphed.dae,true,numbers,"
                + "0231dce29fa64980c85cba26bc1bc13e18bd7127887364f3e6e015ed9c888a18",
        "collada/authored-skinned-morphed.dae,true,base64,"
                + "8cf2533e0e1df225fe20ff640209b323d782420134b17c70412c5ef73c1ae389",
        "collada/authored-skinned-morphed.dae,true,v1,"
                + "da4c27a7fe5a83c2f06b83998a891de19fd651cd8338801a2e2535ae0989a1a5"})
    void write_whenNoSceneIsSet_writesSameBytesAsDevelop(
            final String name, final boolean animated, final String mode, final String digest) throws Exception {
        assertEquals(digest, digestOfConversion(name, animated, mode, false));
        assertEquals(digest, digestOfConversion(name, animated, mode, true));
    }

    /**
     * Checks that version 1 writes the vertices of a chunk placed by the matrix of its node.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenNodeIsTranslatedForVersion1_placesVertices() throws Exception {
        final var scene = SceneTestSources.translatedScene();
        final var chunk = SceneTestSources.translatedChunk(scene);
        final var file = tempDir.resolve("translated.json");
        try (final var stream = Files.newOutputStream(file)) {
            final var writer = new JsonWriter(SceneTestSources.source(scene, List.of(chunk)), stream);
            writer.setVersion(JsonWriter.VERSION_1);
            writer.setScene(scene);
            writer.write();

            assertEquals(Set.of(GeometryFeature.SCENE_HIERARCHY), writer.getLostFeatures());
        }

        SceneTestSources.assertTranslated(SceneTestSources.readAll(new JsonReader(file.toFile())));
    }

    /**
     * Checks that version 1 reports the scene as lost and writes the rest pose, and that without setting a scene the
     * output does not depend on the source having one.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSceneIsSetForVersion1_writesRestPose() throws Exception {
        final var scene = SceneSamples.scene();
        final var chunks = SceneSamples.chunks(scene);
        final var expected = new ByteArrayOutputStream();
        final var actual = new ByteArrayOutputStream();
        final var writer = new JsonWriter(SceneTestSources.source(null, chunks), expected);
        writer.setVersion(JsonWriter.VERSION_1);
        writer.write();

        final var plainWriter = new JsonWriter(SceneTestSources.source(scene, chunks), actual);
        plainWriter.setVersion(JsonWriter.VERSION_1);
        plainWriter.write();

        assertArrayEquals(expected.toByteArray(), actual.toByteArray());

        final var file = tempDir.resolve("restPose.json");
        try (final var stream = Files.newOutputStream(file)) {
            final var sceneWriter = new JsonWriter(SceneTestSources.source(scene, chunks), stream);
            sceneWriter.setVersion(JsonWriter.VERSION_1);
            sceneWriter.setScene(scene);
            sceneWriter.write();

            assertTrue(sceneWriter.getLostFeatures().containsAll(List.of(
                    GeometryFeature.SCENE_HIERARCHY, GeometryFeature.ANIMATIONS, GeometryFeature.SKINNING,
                    GeometryFeature.MORPH_TARGETS, GeometryFeature.SCENE_CAMERAS)));
        }

        SceneTestSources.assertPlacedAtRest(scene, chunks,
                SceneTestSources.readAll(new JsonReader(file.toFile())));
    }

    /**
     * Checks that a chunk whose node is not in the scene makes writing fail.
     *
     * @throws Exception if the writer cannot be configured.
     */
    @Test
    void write_whenNodeOfChunkIsNotInScene_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var scene = SceneSamples.scene();
        final var chunk = SceneSamples.rigidChunk(SceneSamples.scene());
        final var writer = new JsonWriter(SceneTestSources.source(null, List.of(chunk)), new ByteArrayOutputStream());
        writer.setScene(scene);

        assertThrows(GeometryDataException.class, writer::write);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a writer built without listener has the expected initial state.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenReaderAndStream_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);

            assertNull(writer.getCharset());
            assertTrue(writer.isDefaultCharsetBeingUsed());
            assertEquals(JsonWriter.DEFAULT_EMBED_TEXTURES, writer.isEmbedTexturesEnabled());
            assertEquals(JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_URL, writer.isRemoteTextureUrlEnabled());
            assertEquals(JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_ID, writer.isRemoteTextureIdEnabled());
            assertTrue(writer.isReady());
            assertFalse(writer.isLocked());
            assertEquals(outStream, writer.getStream());
            assertNull(writer.getListener());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that a writer built with a listener has the expected initial state.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenReaderStreamAndListener_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));
        final var listener = mock(JsonWriterListener.class);

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream, listener);

            assertNull(writer.getCharset());
            assertTrue(writer.isDefaultCharsetBeingUsed());
            assertTrue(writer.isReady());
            assertFalse(writer.isLocked());
            assertEquals(outStream, writer.getStream());
            assertEquals(listener, writer.getListener());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that the charset can be set and retrieved.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setCharset_whenNotLocked_setsCharset() throws IOException, LockedException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);
            assertNull(writer.getCharset());
            assertTrue(writer.isDefaultCharsetBeingUsed());

            writer.setCharset(StandardCharsets.ISO_8859_1);

            assertEquals(StandardCharsets.ISO_8859_1, writer.getCharset());
            assertFalse(writer.isDefaultCharsetBeingUsed());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that texture embedding can be enabled and disabled.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setEmbedTexturedEnabled_whenNotLocked_setsValue() throws IOException, LockedException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);
            assertEquals(JsonWriter.DEFAULT_EMBED_TEXTURES, writer.isEmbedTexturesEnabled());

            writer.setEmbedTexturedEnabled(!JsonWriter.DEFAULT_EMBED_TEXTURES);

            assertEquals(!JsonWriter.DEFAULT_EMBED_TEXTURES, writer.isEmbedTexturesEnabled());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that remote texture urls can be enabled and disabled.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setRemoteTextureUrlEnabled_whenNotLocked_setsValue() throws IOException, LockedException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);
            assertEquals(JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_URL, writer.isRemoteTextureUrlEnabled());

            writer.setRemoteTextureUrlEnabled(!JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_URL);

            assertEquals(!JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_URL, writer.isRemoteTextureUrlEnabled());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that remote texture ids can be enabled and disabled.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setRemoteTextureIdEnabled_whenNotLocked_setsValue() throws IOException, LockedException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);
            assertEquals(JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_ID, writer.isRemoteTextureIdEnabled());

            writer.setRemoteTextureIdEnabled(!JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_ID);

            assertEquals(!JsonWriter.DEFAULT_USE_REMOTE_TEXTURE_ID, writer.isRemoteTextureIdEnabled());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that the listener can be set and retrieved.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setListener_whenNotLocked_setsListener() throws IOException, LockedException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));
        final var listener = mock(JsonWriterListener.class);

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);
            assertNull(writer.getListener());

            writer.setListener(listener);

            assertEquals(listener, writer.getListener());
        }

        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that supported mesh files are written notifying the listener while the writer is locked, and that
     * notifications are consistent.
     *
     * @param inputFile name of the mesh file to be written.
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       if the writer is locked.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     */
    @ParameterizedTest(name = "{index} - inputFile = {0}")
    @ValueSource(strings = {"ply/randomAscii.ply", "ply/randomLittle.ply", "ply/randomBig.ply", "ply/booksBinary.ply",
            "ply/booksAscii.ply", "ply/pilarAscii.ply", "ply/pilarLittleEndian.ply", "ply/pilarBigEndian.ply",
            "obj/books.obj",
            "obj/pitcher.obj", "obj/potro.obj", "obj/M1112.obj", "obj/newObject.obj", "stl/booksBinary.stl",
            "stl/booksAscii.stl"})
    void write_whenMeshFileIsSupported_notifiesListenerWhileLocked(final String inputFile) throws IOException,
            LockedException, GeometryDataException, NotReadyException {
        final var source = TestFiles.get(inputFile);
        final var outF = tempDir.resolve(source.getName() + ".json").toFile();
        final var reader = createReader(source);
        final var listener = createListener(source.getParentFile().toPath());
        final var lockFailures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        observeNotifications(listener, lockFailures, progresses);

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new JsonWriter(reader, outStream);
            writer.setListener(listener);
            writer.setEmbedTexturedEnabled(true);
            writer.setRemoteTextureUrlEnabled(true);
            writer.setRemoteTextureIdEnabled(true);
            assertTrue(writer.isReady());

            writer.write();

            verify(listener).onWriteStart(writer);
            verify(listener).onWriteEnd(writer);
            assertFalse(writer.isLocked());
        }

        assertTrue(lockFailures.isEmpty(), () -> "Writer was not locked during notifications: " + lockFailures);
        assertProgressIsValid(progresses);
        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that a writer without output stream is not ready and cannot write.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenStreamIsNull_throwsNotReadyException() throws IOException {
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        final var writer = new JsonWriter(reader, null);

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that a writer without reader is not ready and cannot write.
     */
    @Test
    void write_whenReaderIsNull_throwsNotReadyException() {
        final var writer = new JsonWriter(null, new ByteArrayOutputStream());

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that a material using every kind of texture map is written when a listener provides the files.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenAllTextureMapsAvailable_validatesEveryTexture() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();

        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.write();

        assertTrue(out.size() > 0);
        verify(listener).onWriteStart(writer);
        verify(listener).onWriteEnd(writer);
        verify(listener, atLeastOnce()).onWriteProgressChange(any(), anyFloat());
        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
        assertEquals(count(listener, ON_VALIDATE_TEXTURE), count(listener, ON_DID_VALIDATE_TEXTURE));
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that materials and textures are ignored when no listener is set.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenNoListener_ignoresMaterials() throws IOException, GeometryDataException, NotReadyException,
            LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var out = new ByteArrayOutputStream();

        final var writer = new JsonWriter(new OBJReader(objFile), out);
        writer.write();

        assertTrue(out.size() > 0);
    }

    /**
     * Checks that a listener returning no material file results in the material being ignored.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenListenerProvidesNoMaterialFile_ignoresMaterials() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onMaterialFileRequested(any(), anyString());
        final var out = new ByteArrayOutputStream();

        new JsonWriter(new OBJReader(objFile), out, listener).write();

        assertTrue(out.size() > 0);
        assertEquals(0, count(listener, ON_VALIDATE_TEXTURE));
    }

    /**
     * Checks that a listener returning a material file that does not exist results in the material being ignored.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenMaterialFileDoesNotExist_ignoresMaterials() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(tempDir.resolve("missing.mtl").toFile()).when(listener).onMaterialFileRequested(any(), anyString());
        final var out = new ByteArrayOutputStream();

        new JsonWriter(new OBJReader(objFile), out, listener).write();

        assertTrue(out.size() > 0);
        assertEquals(0, count(listener, ON_VALIDATE_TEXTURE));
    }

    /**
     * Checks that an invalid texture makes the material reader, and hence the writer, fail.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void write_whenTextureIsInvalid_throwsGeometryDataException() throws IOException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(false);
            return new File(tempDir.toFile(), new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        final var writer = new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream(), listener);

        assertThrows(GeometryDataException.class, writer::write);

        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
        assertEquals(0, count(listener, ON_DID_VALIDATE_TEXTURE));
    }

    /**
     * Checks that a listener providing no texture file is accepted and the texture is skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenListenerProvidesNoTextureFile_skipsTexture() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return null;
        }).when(listener).onValidateTexture(any(), any());

        new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream(), listener).write();

        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
        assertEquals(0, count(listener, ON_DID_VALIDATE_TEXTURE));
    }

    /**
     * Checks that texture data coming from a binary file is dispatched to the listener.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenSourceIsBinaryWithTextures_notifiesTextureCallbacks() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();

        new JsonWriter(new BinaryReader(binaryFile), out, listener).write();

        assertTrue(out.size() > 0);
        assertTrue(count(listener, ON_TEXTURE_RECEIVED) > 0);
        assertEquals(count(listener, ON_TEXTURE_RECEIVED), count(listener, ON_TEXTURE_DATA_AVAILABLE));
        assertEquals(count(listener, ON_TEXTURE_RECEIVED), count(listener, ON_TEXTURE_DATA_PROCESSED));
    }

    /**
     * Checks that a listener that does not provide files for received textures is not asked for texture data.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenNoFileIsProvidedForReceivedTexture_doesNotRequestTextureData() throws IOException,
            GeometryDataException, NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onTextureReceived(any(), anyInt(), anyInt());

        new JsonWriter(new BinaryReader(binaryFile), new ByteArrayOutputStream(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_RECEIVED) > 0);
        verify(listener, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that texture data is not processed when the listener returns no converted file.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenNoConvertedFileIsReturned_doesNotNotifyTextureDataProcessed() throws IOException,
            GeometryDataException, NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());

        new JsonWriter(new BinaryReader(binaryFile), new ByteArrayOutputStream(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_DATA_AVAILABLE) > 0);
        verify(listener, never()).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that a converted file that does not exist makes the embedded texture unreadable, which is reported as a
     * reader failure.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenConvertedFileDoesNotExist_throwsGeometryDataException() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(tempDir.resolve("missing.jpg").toFile()).when(listener)
                .onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        final var writer = new JsonWriter(new BinaryReader(binaryFile), new ByteArrayOutputStream(), listener);

        assertThrows(GeometryDataException.class, writer::write);

        assertTrue(count(listener, ON_TEXTURE_DATA_AVAILABLE) > 0);
    }

    /**
     * Checks that a binary mesh with textures is written when no listener is set.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenSourceIsBinaryWithTexturesAndNoListener_writesStream() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var out = new ByteArrayOutputStream();

        new JsonWriter(new BinaryReader(binaryFile), out).write();

        assertTrue(out.size() > 0);
    }

    /**
     * Checks that I/O errors of the output stream are propagated by the writer.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenStreamFails_throwsIOException() throws IOException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var stream = mock(OutputStream.class);
        doThrow(new IOException()).when(stream).write(anyInt());
        doThrow(new IOException()).when(stream).write(any(byte[].class), anyInt(), anyInt());

        final var writer = new JsonWriter(new OBJReader(objFile), stream);

        assertThrows(IOException.class, writer::write);
    }

    /**
     * Checks that the writer and its reader are unlocked after a failure that leaves chunks without reading, and that
     * the reader reads the whole file again.
     *
     * @param extension extension of the file to be read.
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       never, as nothing is locked after the failure.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     never, as the writer is ready.
     */
    @ParameterizedTest
    @ValueSource(strings = {"obj", "ply", "stl", "bin"})
    void write_whenFailsWithPendingChunks_unlocksWriterAndReader(final String extension) throws IOException,
            LockedException, GeometryDataException, NotReadyException {
        final var file = TwoTrianglesTestFiles.create(tempDir, extension);
        final var expected = new ByteArrayOutputStream();
        try (final var reader = TwoTrianglesTestFiles.createReader(file)) {
            new JsonWriter(reader, expected).write();
        }
        final var failingStream = mock(OutputStream.class);
        doThrow(new IOException()).when(failingStream).write(any(byte[].class), anyInt(), anyInt());

        try (final var reader = TwoTrianglesTestFiles.createReader(file)) {
            final var writer = new JsonWriter(reader, failingStream);
            assertThrows(IOException.class, writer::write);
            assertFalse(writer.isLocked());
            assertFalse(reader.isLocked());

            final var stream = new ByteArrayOutputStream();
            new JsonWriter(reader, stream).write();

            final var json = stream.toString(StandardCharsets.UTF_8);
            assertEquals(expected.toString(StandardCharsets.UTF_8), json);
            assertEquals(2, json.split("\"indices\"", -1).length - 1);
        }
    }

    /**
     * Checks that a reader that is being used elsewhere is not unlocked, but the writer is.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       never, as the reader is not locked when it starts reading.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     never, as the reader is ready.
     */
    @Test
    void write_whenReaderIsLocked_keepsItLockedAndUnlocksWriter() throws IOException, LockedException,
            GeometryDataException, NotReadyException {
        final var file = TwoTrianglesTestFiles.create(tempDir, "obj");
        try (final var reader = new OBJReader(file)) {
            reader.read();
            final var writer = new JsonWriter(reader, new ByteArrayOutputStream());

            assertThrows(GeometryDataException.class, writer::write);

            assertFalse(writer.isLocked());
            assertTrue(reader.isLocked());
        }
    }

    /**
     * Checks that malformed mesh content makes the writer fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenMeshContentIsMalformed_throwsException() throws IOException {
        final var objFile = createObjWithAllTextureMaps(MALFORMED_OBJ_LINES);

        final var writer = new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream());

        assertThrows(Exception.class, writer::write);
    }

    /**
     * Checks that non finite values are replaced by the maximum float value when a custom charset is used.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenNonFiniteValuesAndCustomCharset_replacesValuesByMaxFloat() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(NON_FINITE_OBJ_LINES);
        final var out = new ByteArrayOutputStream();

        final var writer = new JsonWriter(new OBJReader(objFile), out);
        writer.setVersion(JsonWriter.VERSION_1);
        writer.setCharset(StandardCharsets.UTF_8);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertTrue(json.contains(Float.toString(Float.MAX_VALUE)));
        assertFalse(json.contains("NaN"));
    }

    /**
     * Checks that remote urls, remote ids and embedded data are written for textures.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenRemoteTextureAndEmbedEnabled_writesTextureProperties() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();

        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.setVersion(JsonWriter.VERSION_1);
        writer.setRemoteTextureUrlEnabled(true);
        writer.setRemoteTextureIdEnabled(true);
        writer.setEmbedTexturedEnabled(true);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertTrue(json.contains("\"remoteUrl\""));
        assertTrue(json.contains("\"remoteId\""));
        assertTrue(json.contains("\"data\""));
        assertTrue(json.contains("\"ambientTextureId\""));
        assertTrue(json.contains("\"bumpTextureId\""));
    }

    /**
     * Checks that remote url and id are omitted when the listener returns no value.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenRemoteValuesAreNull_omitsRemoteProperties() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onRemoteTextureUrlRequested(any(), any(), any());
        doReturn(null).when(listener).onRemoteTextureIdRequested(any(), any(), any());
        final var out = new ByteArrayOutputStream();

        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.setRemoteTextureUrlEnabled(true);
        writer.setRemoteTextureIdEnabled(true);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertFalse(json.contains("\"remoteUrl\""));
        assertFalse(json.contains("\"remoteId\""));
    }

    /**
     * Checks that a missing texture file is reported as a reader failure when embedding textures.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenEmbeddedTextureFileMissing_throwsGeometryDataException() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();
        Files.delete(tempDir.resolve(TEXTURE_NAME));

        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.setEmbedTexturedEnabled(true);

        // texture cannot be read and the material reader reports it as invalid
        assertThrows(GeometryDataException.class, writer::write);
        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
    }

    /**
     * Checks that every field added after the original format is written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkHasAllNewFields_writesEveryField() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setName(CHUNK_NAME);
        chunk.setPrimitiveType(PrimitiveType.LINES);
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, 0.5f, 1.0f, 0.5f, 0.0f, 1.0f});
        chunk.setFloatColorData(new float[]{1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f});
        chunk.addVertexAttribute(new VertexAttribute("intensity", 1, new float[]{0.25f, Float.NaN, 0.75f}));
        chunk.addVertexAttribute(new VertexAttribute("scale", 2, new float[]{1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f}));
        final var transform = createTranslation();
        chunk.setTransform(transform);

        final var json = write(chunk);

        assertTrue(json.contains("\"vertexPositions\":[0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0],"
                + "\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],\"name\":\"mesh\","
                + "\"primitiveType\":\"LINES\","
                + "\"vertexTextureCoords2\":[0.0,0.5,1.0,0.5,0.0,1.0],"
                + "\"vertexFloatColors\":[1.0,0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0],\"colorComponents\": 3,"
                + "\"attributes\":[{\"name\":\"intensity\",\"components\":1,\"values\":[0.25,"
                + Float.MAX_VALUE + ",0.75]},{\"name\":\"scale\",\"components\":2,"
                + "\"values\":[1.0,2.0,3.0,4.0,5.0,6.0]}],"
                + "\"transform\":" + expectedTransformJson(transform) + "}"));
        assertFalse(json.contains("NaN"));
    }

    /**
     * Checks that a name with quotes, control characters and non-ASCII text is escaped.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNameHasQuotesAndNonAsciiText_escapesName() throws Exception {
        final var chunk = new DataChunk();
        chunk.setName("a \"b\" \\ \n caf\u00e9 \u65e5\u672c");

        final var json = write(chunk);

        assertTrue(json.contains("{\"name\":\"a \\\"b\\\" \\\\ \\n caf\u00e9 \u65e5\u672c\"}"));
    }

    /**
     * Checks that separators are only written between the fields that are present.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOnlySomeNewFieldsPresent_writesValidSeparators() throws Exception {
        final var onlyName = new DataChunk();
        onlyName.setName(CHUNK_NAME);
        final var onlyType = new DataChunk();
        onlyType.setPrimitiveType(PrimitiveType.POINTS);
        final var nameAndTransform = new DataChunk();
        nameAndTransform.setName(CHUNK_NAME);
        final var transform = createTranslation();
        nameAndTransform.setTransform(transform);
        final var triangles = new DataChunk();
        triangles.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var attributeOnly = new DataChunk();
        attributeOnly.addVertexAttribute(new VertexAttribute("w", 1, new float[]{1.0f}));

        final var json = write(onlyName, onlyType, nameAndTransform, triangles, attributeOnly);

        assertTrue(json.contains("\"chunks\":[{\"name\":\"mesh\"},{\"primitiveType\":\"POINTS\"},"
                + "{\"name\":\"mesh\",\"transform\":" + expectedTransformJson(transform) + "},"
                + "{},{\"attributes\":[{\"name\":\"w\",\"components\":1,\"values\":[1.0]}]}],"));
    }

    /**
     * Checks that color components are written once when both short and float colors are present, and that
     * they are written with float colors alone.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenShortAndFloatColors_writesColorComponentsOnce() throws Exception {
        final var both = new DataChunk();
        both.setColorData(new short[]{1, 2, 3});
        both.setFloatColorData(new float[]{0.5f, 0.25f, 0.125f});
        final var floatsOnly = new DataChunk();
        floatsOnly.setFloatColorData(new float[]{0.5f});
        floatsOnly.setColorComponents(1);

        final var json = write(both, floatsOnly);

        assertTrue(json.contains("{\"vertexColors\":[1,2,3],\"colorComponents\": 3,"
                + "\"vertexFloatColors\":[0.5,0.25,0.125]},{\"vertexFloatColors\":[0.5],\"colorComponents\": 1}"));
    }

    /**
     * Checks that a triangle mesh using only the original fields gives the same output as before.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTriangleMeshWithOriginalFields_outputIsUnchanged() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setColorData(new short[]{1, 2, 3});

        final var json = write(chunk);

        assertTrue(json.startsWith("{\"textures\":[],\"chunks\":[{\"indices\":[0,1,2],"
                + "\"vertexPositions\":[0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0],"
                + "\"minCorner\":[0.0,0.0,0.0],\"maxCorner\":[1.0,1.0,0.0],"
                + "\"vertexColors\":[1,2,3],\"colorComponents\": 3}],"));
        assertFalse(json.contains("primitiveType"));
    }

    /**
     * Checks that the physically based properties of a material and non-default sampling are written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMaterialHasPbrProperties_writesThem() throws Exception {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setBaseColor(1.0f, HALF, QUARTER, 1.0f);
        material.setMetallicFactor(HALF);
        material.setRoughnessFactor(THREE_QUARTERS);
        material.setEmissiveColor(0.0f, HALF, 1.0f);
        material.setAlphaMode(AlphaMode.MASK);
        material.setAlphaCutoff(HALF);
        material.setDoubleSided(true);
        material.setBaseColorTextureMap(new Texture(1));
        material.setMetallicTextureMap(new Texture(2));
        material.setRoughnessTextureMap(new Texture(3));
        material.setEmissiveTextureMap(new Texture(4));
        material.setOcclusionTextureMap(new Texture(6));
        final var normal = new Texture(7);
        normal.setScaleU(2.0f);
        normal.setScaleV(THREE);
        normal.setOffsetU(HALF);
        normal.setOffsetV(QUARTER);
        normal.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        normal.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        normal.setTextureCoordinatesSet(1);
        material.setNormalTextureMap(normal);
        final var chunk = new DataChunk();
        chunk.setMaterial(material);

        final var json = write(chunk);

        assertTrue(json.contains("\"material\":{\"id\":5,\"baseColor\":[1.0,0.5,0.25,1.0],\"metallic\":0.5,"
                + "\"roughness\":0.75,\"emissiveColor\":[0.0,0.5,1.0],\"alphaMode\":\"MASK\",\"alphaCutoff\":0.5,"
                + "\"doubleSided\":true,\"baseColorTextureId\":1,\"metallicTextureId\":2,\"roughnessTextureId\":3,"
                + "\"emissiveTextureId\":4,\"normalTextureId\":7,\"normalTextureSampling\":{\"scale\":[2.0,3.0],"
                + "\"offset\":[0.5,0.25],\"wrap\":[\"CLAMP_TO_EDGE\",\"MIRRORED_REPEAT\"],"
                + "\"textureCoordinatesSet\":1},\"occlusionTextureId\":6}"));
        assertFalse(json.contains("baseColorTextureSampling"));
    }

    /**
     * Checks that a material without physically based properties does not write them.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMaterialHasNoPbrProperties_writesOnlyOriginalFields() throws Exception {
        final var material = new Material();
        material.setId(2);
        final var chunk = new DataChunk();
        chunk.setMaterial(material);

        final var json = write(chunk);

        assertTrue(json.contains("\"chunks\":[{\"material\":{\"id\":2}}]"));
        assertFalse(json.contains("doubleSided"));
    }

    /**
     * Checks that a triangle chunk without indices writes its primitive type, so that it is not read as points.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTrianglesWithoutIndices_writesTrianglesType() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var json = write(chunk);

        assertTrue(json.contains("\"primitiveType\":\"TRIANGLES\""));
    }

    /**
     * Checks that a base color with only some components available is written, with the missing components as 1.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenBaseColorPartlyAvailable_writesDefaultsForMissingComponents() throws Exception {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setBaseColorRed(HALF);
        final var chunk = new DataChunk();
        chunk.setMaterial(material);

        final var json = write(chunk);

        assertTrue(json.contains("\"baseColor\":[0.5,1.0,1.0,1.0]"));
    }

    /**
     * Checks that an emissive color with only some components available is written, with the missing components as 0.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenEmissiveColorPartlyAvailable_writesDefaultsForMissingComponents() throws Exception {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setEmissiveColorGreen(HALF);
        final var chunk = new DataChunk();
        chunk.setMaterial(material);

        final var json = write(chunk);

        assertTrue(json.contains("\"emissiveColor\":[0.0,0.5,0.0]"));
    }

    /**
     * Checks that a chunk with a named material reports the material names as lost, exactly once.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMaterialHasName_reportsMaterialNamesAsLost() throws Exception {
        final var first = createTriangleChunk();
        first.setMaterial(new OBJMaterial("steel"));
        final var second = createTriangleChunk();
        second.setMaterial(new OBJMaterial("wood"));
        final var listener = mock(JsonWriterListener.class);
        final var writer = new JsonWriter(createReader(first, second), new ByteArrayOutputStream(), listener);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
        verify(listener).onFeatureLost(writer, GeometryFeature.MATERIAL_NAMES);
        verify(listener, times(1)).onFeatureLost(any(), any());
    }

    /**
     * Checks that a plain chunk reports nothing.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkIsPlain_reportsNothing() throws Exception {
        final var writer = new JsonWriter(createReader(createTriangleChunk()), new ByteArrayOutputStream());

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that features stored by the format are not reported.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkHasFeaturesHeldByJson_reportsNothing() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setName(CHUNK_NAME);
        chunk.setSecondTextureCoordinatesData(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f});
        chunk.setTransform(createTranslation());
        final var writer = new JsonWriter(createReader(chunk), new ByteArrayOutputStream());

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a strict writer throws when a feature is lost, and is unlocked afterwards.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenStrictAndFeatureLost_throwsLostDataExceptionAndUnlocks() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setMaterial(new OBJMaterial("steel"));
        final var reader = createReader(chunk);
        final var writer = new JsonWriter(reader, new ByteArrayOutputStream());
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.MATERIAL_NAMES, ex.getFeature());
        assertFalse(writer.isLocked());
        verify(reader).abandonReading();
    }

    /**
     * Checks that textures are not lost when they are embedded.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTexturesEmbedded_doesNotReportTextures() throws Exception {
        final var writer = writeTexturedObj(true, false, false);

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
    }

    /**
     * Checks that textures are lost when they are neither embedded nor given a remote url or id.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTexturesNotEmbeddedNorReferenced_reportsTextures() throws Exception {
        final var writer = writeTexturedObj(false, false, false);

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES, GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that textures are not lost when they are referenced by a remote url.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTexturesHaveRemoteUrl_doesNotReportTextures() throws Exception {
        final var writer = writeTexturedObj(false, true, false);

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
    }

    /**
     * Checks that textures are not lost when they are referenced by a remote id.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTexturesHaveRemoteId_doesNotReportTextures() throws Exception {
        final var writer = writeTexturedObj(false, false, true);

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
    }

    /**
     * Checks that a strict writer fails when textures are not embedded nor referenced.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenStrictAndTexturesNotStored_throwsLostDataException() throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var writer = new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream(),
                createListener(tempDir));
        writer.setEmbedTexturedEnabled(false);
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.TEXTURES, ex.getFeature());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks the default version and base64 options of a new writer.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void constructor_whenCreated_usesDefaultVersionAndArrays() throws Exception {
        final var writer = new JsonWriter(createReader(), new ByteArrayOutputStream());

        assertEquals(JsonWriter.DEFAULT_VERSION, writer.getVersion());
        assertEquals(JsonWriter.VERSION_2, writer.getVersion());
        assertEquals(JsonWriter.DEFAULT_BASE64_ARRAYS, writer.isBase64ArraysEnabled());
        assertFalse(writer.isBase64ArraysEnabled());
    }

    /**
     * Checks that a supported version is stored.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void setVersion_whenSupportedVersion_setsVersion() throws Exception {
        final var writer = new JsonWriter(createReader(), new ByteArrayOutputStream());

        writer.setVersion(JsonWriter.VERSION_1);
        assertEquals(JsonWriter.VERSION_1, writer.getVersion());
        writer.setVersion(JsonWriter.VERSION_2);
        assertEquals(JsonWriter.VERSION_2, writer.getVersion());
    }

    /**
     * Checks that an unsupported version is rejected and the previous one is kept.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void setVersion_whenUnsupportedVersion_throwsIllegalArgumentException() throws Exception {
        final var writer = new JsonWriter(createReader(), new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.setVersion(0));
        assertThrows(IllegalArgumentException.class, () -> writer.setVersion(JsonWriter.VERSION_2 + 1));
        assertEquals(JsonWriter.DEFAULT_VERSION, writer.getVersion());
    }

    /**
     * Checks that the base64 option is stored.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void setBase64ArraysEnabled_whenNotLocked_setsValue() throws Exception {
        final var writer = new JsonWriter(createReader(), new ByteArrayOutputStream());

        writer.setBase64ArraysEnabled(true);
        assertTrue(writer.isBase64ArraysEnabled());
        writer.setBase64ArraysEnabled(false);
        assertFalse(writer.isBase64ArraysEnabled());
    }

    /**
     * Checks that the default version writes a version 2 document.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenDefaultVersion_writesVersion2Document() throws Exception {
        final var json = writeV2(false, createTriangleChunk());

        assertTrue(json.startsWith("{\"format\":\"irurueta-geometry-io\",\"version\":2,\"textures\":[],"
                + "\"chunks\":[{"));
        assertTrue(json.contains("\"chunkCount\":1"));
        assertTrue(json.contains("\"positions\":[0.0,0.0,0.0,1.0,0.0,0.0,0.0,1.0,0.0]"));
        assertTrue(json.contains("\"footerOffset\":"));
        assertTrue(json.endsWith("}"));
    }

    /**
     * Checks that arrays are written as base64 text when enabled in version 2.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndBase64Arrays_writesArraysAsText() throws Exception {
        final var json = writeV2(true, createTriangleChunk());

        assertFalse(json.contains("\"positions\":[0.0"));
        assertTrue(json.contains("\"positions\":\""));
    }

    /**
     * Checks that version 1 ignores the base64 option.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion1AndBase64Arrays_ignoresOption() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(createReader(createTriangleChunk()), out);
        writer.setVersion(JsonWriter.VERSION_1);
        writer.setBase64ArraysEnabled(true);
        writer.write();

        final var json = out.toString(Charset.defaultCharset());
        assertTrue(json.startsWith("{\"textures\":[],\"chunks\":[{\"indices\":[0,1,2],"));
    }

    /**
     * Checks that version 2 accepts UTF-8 explicitly and writes non-ASCII text as UTF-8.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndUtf8Charset_writesUtf8() throws Exception {
        final var chunk = new DataChunk();
        chunk.setName("caf\u00e9");
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(createReader(chunk), out);
        writer.setCharset(StandardCharsets.UTF_8);
        writer.write();

        assertTrue(out.toString(StandardCharsets.UTF_8).contains("\"name\":\"caf\u00e9\""));
    }

    /**
     * Checks that version 2 fails before writing anything when the charset is not UTF-8.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2AndCharsetIsNotUtf8_throwsGeometryDataExceptionWithoutWriting() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var reader = createReader(createTriangleChunk());
        final var writer = new JsonWriter(reader, out);
        writer.setCharset(StandardCharsets.ISO_8859_1);

        assertThrows(GeometryDataException.class, writer::write);

        assertEquals(0, out.size());
        assertFalse(writer.isLocked());
        verify(reader).abandonReading();
    }

    /**
     * Checks that version 2 reports the same lost features as version 1.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2AndMaterialHasName_reportsMaterialNamesAsLost() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setMaterial(new OBJMaterial("steel"));
        final var writer = new JsonWriter(createReader(chunk), new ByteArrayOutputStream());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
    }

    /**
     * Checks that a strict writer fails in version 2 when a feature is lost.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2StrictAndFeatureLost_throwsLostDataExceptionAndUnlocks() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setMaterial(new OBJMaterial("steel"));
        final var reader = createReader(chunk);
        final var writer = new JsonWriter(reader, new ByteArrayOutputStream());
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.MATERIAL_NAMES, ex.getFeature());
        assertFalse(writer.isLocked());
        verify(reader).abandonReading();
    }

    /**
     * Checks that a strict writer fails in version 2 when textures are not embedded nor referenced.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2StrictAndTexturesNotStored_throwsLostDataException() throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var writer = new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream(),
                createListener(tempDir));
        writer.setEmbedTexturedEnabled(false);
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.TEXTURES, ex.getFeature());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 embeds textures as base64 data by default.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndEmbeddedTextures_writesDataOnly() throws Exception {
        final var json = writeTexturedObjV2(true, false, false);

        assertTrue(json.contains("\"data\":\""));
        assertFalse(json.contains("\"remoteUrl\""));
        assertFalse(json.contains("\"remoteId\""));
        assertTrue(json.contains("\"textureCount\":"));
    }

    /**
     * Checks that version 2 writes the remote url of textures.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndRemoteUrl_writesRemoteUrlOnly() throws Exception {
        final var json = writeTexturedObjV2(false, true, false);

        assertTrue(json.contains("\"remoteUrl\":\"" + REMOTE_URL_PREFIX));
        assertFalse(json.contains("\"remoteId\""));
        assertFalse(json.contains("\"data\""));
    }

    /**
     * Checks that version 2 writes the remote id of textures.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndRemoteId_writesRemoteIdOnly() throws Exception {
        final var json = writeTexturedObjV2(false, false, true);

        assertTrue(json.contains("\"remoteId\":\""));
        assertFalse(json.contains("\"remoteUrl\""));
        assertFalse(json.contains("\"data\""));
    }

    /**
     * Checks that version 2 writes embedded data, remote url and remote id together.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndAllTextureOptions_writesEverything() throws Exception {
        final var json = writeTexturedObjV2(true, true, true);

        assertTrue(json.contains("\"remoteUrl\""));
        assertTrue(json.contains("\"remoteId\""));
        assertTrue(json.contains("\"data\""));
    }

    /**
     * Checks that version 2 writes no remote values when the listener returns none.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndRemoteValuesAreNull_omitsRemoteProperties() throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onRemoteTextureUrlRequested(any(), any(), any());
        doReturn(null).when(listener).onRemoteTextureIdRequested(any(), any(), any());
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.setRemoteTextureUrlEnabled(true);
        writer.setRemoteTextureIdEnabled(true);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertFalse(json.contains("\"remoteUrl\""));
        assertFalse(json.contains("\"remoteId\""));
    }

    /**
     * Checks that a texture file that cannot be read fails version 2 and unlocks the writer.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2AndEmbeddedTextureFileMissing_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        Files.delete(tempDir.resolve(TEXTURE_NAME));
        final var writer = new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream(), listener);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a failure of the stream in version 2 unlocks the writer and its reader, and that it can be used
     * again.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2StreamFails_unlocksWriterAndReader() throws Exception {
        final var file = TwoTrianglesTestFiles.create(tempDir, "obj");
        final var failingStream = mock(OutputStream.class);
        doThrow(new IOException()).when(failingStream).write(any(byte[].class), anyInt(), anyInt());

        try (final var reader = TwoTrianglesTestFiles.createReader(file)) {
            final var writer = new JsonWriter(reader, failingStream);
            assertThrows(IOException.class, writer::write);
            assertFalse(writer.isLocked());
            assertFalse(reader.isLocked());

            final var stream = new ByteArrayOutputStream();
            new JsonWriter(reader, stream).write();

            final var json = stream.toString(StandardCharsets.UTF_8);
            assertEquals(2, json.split("\"indices\"", -1).length - 1);
            assertTrue(json.contains("\"chunkCount\":2"));
        }
    }

    /**
     * Checks that an inconsistent chunk fails version 2 without leaving the writer locked.
     *
     * @throws Exception if the test setup fails.
     */
    @Test
    void write_whenVersion2AndChunkIsInconsistent_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var chunk = createTriangleChunk();
        chunk.setColorData(new short[]{1, 2, 3, 4});
        final var writer = new JsonWriter(createReader(chunk), new ByteArrayOutputStream());

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that remote url and id are escaped in version 1.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion1AndRemoteValuesNeedEscaping_escapesThem() throws Exception {
        final var json = writeEscapedRemoteValues(JsonWriter.VERSION_1);

        assertTrue(json.contains("\"remoteUrl\":" + ESCAPED_REMOTE_VALUE));
        assertTrue(json.contains("\"remoteId\": " + ESCAPED_REMOTE_VALUE));
    }

    /**
     * Checks that remote url and id are escaped in version 2.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion2AndRemoteValuesNeedEscaping_escapesThem() throws Exception {
        final var json = writeEscapedRemoteValues(JsonWriter.VERSION_2);

        assertTrue(json.contains("\"remoteUrl\":" + ESCAPED_REMOTE_VALUE));
        assertTrue(json.contains("\"remoteId\":" + ESCAPED_REMOTE_VALUE));
    }

    /**
     * Checks that a version 1 image larger than one block is embedded completely as base64 text with escaped
     * slashes.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenVersion1AndImageIsLargerThanOneBlock_embedsWholeImage() throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(new OBJReader(objFile), out, createListener(tempDir));
        writer.setVersion(JsonWriter.VERSION_1);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        final var image = Files.readAllBytes(tempDir.resolve(TEXTURE_NAME));
        final var expected = Base64.getEncoder().encodeToString(image).replace("/", "\\/");
        assertTrue(image.length > IMAGE_BLOCK_SIZE);
        assertTrue(json.contains("\"data\":\"" + expected + "\""));
    }

    /**
     * Checks that the remote location of the textures of a JSON source is kept, without image, in both versions.
     *
     * @param version version to write.
     * @throws Exception if writing fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {JsonWriter.VERSION_1, JsonWriter.VERSION_2})
    void write_whenJsonSourceHasRemoteTextures_keepsRemoteLocation(final int version) throws Exception {
        final var source = writeTexturedObjV2(false, true, true);

        final var json = writeFromJson(source, version, createListener(tempDir), false);

        assertTrue(json.contains("\"remoteUrl\":\"" + REMOTE_URL_PREFIX));
        assertTrue(json.contains("\"remoteId\""));
        assertFalse(json.contains("\"data\""));
        assertEquals(countOccurrences(source, "\"remoteUrl\""), countOccurrences(json, "\"remoteUrl\""));
    }

    /**
     * Checks that a strict writer does not fail when the remote textures of a JSON source are kept.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStrictAndJsonSourceHasRemoteTextures_doesNotLoseTextures() throws Exception {
        final var source = writeTexturedObjV2(false, true, false);
        final var out = new ByteArrayOutputStream();
        try (final var reader = jsonReader(source)) {
            final var writer = new JsonWriter(reader, out);
            writer.setStrict(true);
            writer.write();

            assertTrue(writer.getLostFeatures().isEmpty());
        }
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("\"remoteUrl\""));
    }

    /**
     * Checks that the remote textures of a JSON source are kept without listener.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenJsonSourceHasRemoteTexturesAndNoListener_keepsRemoteLocation() throws Exception {
        final var source = writeTexturedObjV2(false, false, true);

        final var json = writeFromJson(source, JsonWriter.VERSION_2, null, false);

        assertTrue(json.contains("\"remoteId\":\""));
        assertEquals(countOccurrences(source, "\"remoteId\""), countOccurrences(json, "\"remoteId\""));
    }

    /**
     * Checks that the embedded textures of a JSON source are written once, also when they have a remote location,
     * in both versions.
     *
     * @param version version to write.
     * @throws Exception if writing fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {JsonWriter.VERSION_1, JsonWriter.VERSION_2})
    void write_whenJsonSourceHasEmbeddedAndRemoteTextures_writesEachTextureOnce(final int version)
            throws Exception {
        final var source = writeTexturedObjV2(true, true, true);
        final var textures = countOccurrences(source, "\"data\":\"");
        assertTrue(textures > 0);

        final var json = writeFromJson(source, version, createListener(tempDir), false);

        assertEquals(textures, countOccurrences(json, "\"data\":\""));
        // the remote location is written with the image, not as a second texture
        assertEquals(textures, countOccurrences(json, "\"remoteUrl\""));
        assertEquals(textures, countOccurrences(json, "\"remoteId\""));
    }

    /**
     * Checks that the embedded textures of a JSON source are lost when this writer does not embed them, and a
     * strict writer fails.
     *
     * @param strict true if the writer is strict.
     * @throws Exception if writing fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void write_whenJsonSourceHasEmbeddedTexturesAndNoEmbedding_losesTextures(final boolean strict)
            throws Exception {
        final var source = writeTexturedObjV2(true, false, false);
        try (final var reader = jsonReader(source)) {
            final var writer = new JsonWriter(reader, new ByteArrayOutputStream(), createListener(tempDir));
            writer.setEmbedTexturedEnabled(false);
            writer.setStrict(strict);
            if (strict) {
                final var ex = assertThrows(LostDataException.class, writer::write);
                assertEquals(GeometryFeature.TEXTURES, ex.getFeature());
            } else {
                writer.write();
                assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
            }
        }
    }

    /**
     * Checks that the remote reference of a texture of a JSON source is written together with its image, or alone
     * when images are not embedded, and nothing is lost.
     *
     * @param version version to write.
     * @param embed   true to embed images.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @CsvSource({"1,true", "1,false", "2,true", "2,false"})
    void write_whenJsonSourceTextureHasImageAndRemoteReference_keepsReference(final int version,
                                                                              final boolean embed) throws Exception {
        final var source = "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"textures\":[{\"id\":3,\"width\":1,"
                + "\"height\":1,\"remoteUrl\":\"https://x.test/a.png\",\"remoteId\":\"a\","
                + "\"data\":\"AAAA\"}],\"chunks\":[]}";
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();
        try (final var reader = jsonReader(source)) {
            final var writer = new JsonWriter(reader, out, listener);
            writer.setVersion(version);
            writer.setEmbedTexturedEnabled(embed);
            writer.setStrict(true);
            writer.write();

            assertTrue(writer.getLostFeatures().isEmpty());
        }

        final var json = out.toString(StandardCharsets.UTF_8);
        assertEquals(1, countOccurrences(json, "\"remoteUrl\":\"https://x.test/a.png\""));
        assertEquals(1, countOccurrences(json, "\"remoteId\":"));
        assertEquals(embed ? 1 : 0, countOccurrences(json, "\"data\":\"AAAA\""));
        assertEquals(1, countOccurrences(json, "\"id\":3"));
    }

    /**
     * Checks that the colours and the transparency of a material are limited to the range that the reader accepts.
     *
     * @param version version to write.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {JsonWriter.VERSION_1, JsonWriter.VERSION_2})
    void write_whenMaterialValuesAreOutOfRange_limitsThem(final int version) throws Exception {
        final var material = new Material();
        material.setAmbientColor(OVER_RANGE, (short) 0, (short) 1);
        material.setDiffuseColor((short) 1, OVER_RANGE, (short) 2);
        material.setSpecularColor((short) 1, (short) 2, OVER_RANGE);
        material.setTransparency(OVER_RANGE);
        final var chunk = createTriangleChunk();
        chunk.setMaterial(material);
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(createReader(chunk), out);
        writer.setVersion(version);

        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertTrue(json.contains("\"ambientColor\":[255,0,1]"));
        assertTrue(json.contains("\"diffuseColor\":[1,255,2]"));
        assertTrue(json.contains("\"specularColor\":[1,2,255]"));
        assertTrue(json.contains("\"transparency\":255"));
        try (final var reader = jsonReader(json)) {
            assertEquals(JsonText.MAX_UNSIGNED_BYTE, reader.read().next().getMaterial().getAmbientRedColor());
        }
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForVersion2_writesFewerTriangles() throws Exception {
        final var file = tempDir.resolve("simplified.json").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setVersion(JsonWriter.VERSION_2);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new JsonReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForVersion1_writesFewerTriangles() throws Exception {
        final var file = tempDir.resolve("simplified1.json").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new JsonWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setVersion(JsonWriter.VERSION_1);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new JsonReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that the vertex animations of a scene are reported once and the rest pose is written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSceneHasVertexAnimations_reportsThemOnceAndWritesRestPose() throws Exception {
        final var animation = VertexAnimationSamples.animation();
        final var scene = VertexAnimationSamples.scene(animation);
        final var chunks = List.of(VertexAnimationSamples.bind(VertexAnimationSamples.triangle(), animation),
                VertexAnimationSamples.bind(VertexAnimationSamples.triangle(), animation));
        final var output = new ByteArrayOutputStream();
        final var writerListener = mock(GeometryWriterListener.class);
        final var vertexWriter = new JsonWriter(SceneTestSources.source(null, chunks), output);
        vertexWriter.setListener(writerListener);
        vertexWriter.setScene(scene);

        vertexWriter.write();

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_ANIMATIONS), vertexWriter.getLostFeatures());
        verify(writerListener).onFeatureLost(vertexWriter, GeometryFeature.VERTEX_ANIMATIONS);
        final var file = Files.write(tempDir.resolve("vertex.json"), output.toByteArray()).toFile();
        try (var vertexReader = new JsonReader(file)) {
            vertexReader.setAnimationEnabled(true);
            final var iterator = vertexReader.read();
            while (iterator.hasNext()) {
                assertArrayEquals(chunks.getFirst().getVerticesCoordinatesData(),
                        iterator.next().getVerticesCoordinatesData());
            }
            final var stored = vertexReader.getScene();
            assertEquals(1, stored.getAnimations().size());
            assertTrue(stored.getAnimations().getFirst().getChannels().isEmpty());
            assertEquals(VertexAnimationSamples.DURATION, stored.getAnimations().getFirst().getDuration());
        }
    }

    /**
     * Checks that the vertex animation of a chunk that the scene did not declare is reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSceneDidNotDeclareVertexAnimation_reportsIt() throws Exception {
        final var chunk = VertexAnimationSamples.bind(VertexAnimationSamples.triangle(),
                VertexAnimationSamples.animation());
        final var output = new ByteArrayOutputStream();
        final var vertexWriter = new JsonWriter(SceneTestSources.source(null, List.of(chunk)), output);
        vertexWriter.setScene(new Scene.Builder().build());

        vertexWriter.write();

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_ANIMATIONS), vertexWriter.getLostFeatures());
    }

    /**
     * Checks that a strict writer fails if the scene has vertex animations.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndSceneHasVertexAnimations_throwsLostDataException() throws Exception {
        final var scene = VertexAnimationSamples.scene(VertexAnimationSamples.animation());
        final var chunk = VertexAnimationSamples.triangle();
        final var output = new ByteArrayOutputStream();
        final var vertexWriter = new JsonWriter(SceneTestSources.source(null, List.of(chunk)), output);
        vertexWriter.setScene(scene);
        vertexWriter.setStrict(true);

        final var exception = assertThrows(LostDataException.class, vertexWriter::write);

        assertEquals(GeometryFeature.VERTEX_ANIMATIONS, exception.getFeature());
    }

    /**
     * Writes chunks as version 2 through a mocked reader.
     *
     * @param base64 true to write arrays as base64.
     * @param chunks chunks to be written.
     * @return resulting JSON text.
     * @throws Exception if writing fails.
     */
    private static String writeV2(final boolean base64, final DataChunk... chunks) throws Exception {
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(createReader(chunks), out);
        writer.setBase64ArraysEnabled(base64);
        writer.write();
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes an OBJ with textures as version 2 using the given texture options.
     *
     * @param embed     true to embed textures.
     * @param remoteUrl true to enable remote urls.
     * @param remoteId  true to enable remote ids.
     * @return resulting JSON text.
     * @throws Exception if writing fails.
     */
    private String writeTexturedObjV2(final boolean embed, final boolean remoteUrl, final boolean remoteId)
            throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(new OBJReader(objFile), out, createListener(tempDir));
        writer.setEmbedTexturedEnabled(embed);
        writer.setRemoteTextureUrlEnabled(remoteUrl);
        writer.setRemoteTextureIdEnabled(remoteId);
        writer.write();
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes an OBJ with textures whose remote url and id contain quotes and backslashes.
     *
     * @param version version to write.
     * @return resulting JSON text.
     * @throws Exception if writing fails.
     */
    private String writeEscapedRemoteValues(final int version) throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(RAW_REMOTE_VALUE).when(listener).onRemoteTextureUrlRequested(any(), any(), any());
        doReturn(RAW_REMOTE_VALUE).when(listener).onRemoteTextureIdRequested(any(), any(), any());
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.setVersion(version);
        writer.setRemoteTextureUrlEnabled(true);
        writer.setRemoteTextureIdEnabled(true);
        writer.write();
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes an OBJ with textures using the given texture options.
     *
     * @param embed     true to embed textures.
     * @param remoteUrl true to enable remote urls.
     * @param remoteId  true to enable remote ids.
     * @return writer after writing.
     * @throws Exception if writing fails.
     */
    private JsonWriter writeTexturedObj(final boolean embed, final boolean remoteUrl, final boolean remoteId)
            throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var writer = new JsonWriter(new OBJReader(objFile), new ByteArrayOutputStream(),
                createListener(tempDir));
        writer.setEmbedTexturedEnabled(embed);
        writer.setRemoteTextureUrlEnabled(remoteUrl);
        writer.setRemoteTextureIdEnabled(remoteId);
        writer.write();
        return writer;
    }

    /**
     * Creates a mocked reader returning the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if the reader cannot be stubbed.
     */
    private static GeometryReader createReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class);
        final var iterator = Arrays.asList(chunks).iterator();
        doReturn(new DataChunkIterator() {
            @Override
            public boolean hasNext() {
                return iterator.hasNext();
            }

            @Override
            public DataChunk next() {
                return iterator.next();
            }
        }).when(reader).read();
        return reader;
    }

    /**
     * Creates the reader matching the extension of a mesh file.
     *
     * @param file mesh file.
     * @return created reader.
     * @throws IOException if an I/O error occurs.
     */
    private static GeometryReader createReader(final File file) throws IOException {
        final var name = file.getName();
        if (name.endsWith(".ply")) {
            return new PLYReader(file);
        } else if (name.endsWith(".obj")) {
            return new OBJReader(file);
        } else {
            return new STLReader(file);
        }
    }

    /**
     * Creates a JSON reader over a document.
     *
     * @param json document.
     * @return reader.
     * @throws IOException if the document cannot be stored.
     */
    private JsonReader jsonReader(final String json) throws IOException {
        final var file = Files.createTempFile(tempDir, "source", ".json");
        Files.writeString(file, json);
        return new JsonReader(file.toFile());
    }

    /**
     * Writes a JSON document from another JSON document.
     *
     * @param source   source document.
     * @param version  version to write.
     * @param listener listener of the writer, or null.
     * @param strict   true if the writer is strict.
     * @return resulting JSON text.
     * @throws Exception if writing fails.
     */
    private String writeFromJson(final String source, final int version, final GeometryWriterListener listener,
                                 final boolean strict) throws Exception {
        final var out = new ByteArrayOutputStream();
        try (final var reader = jsonReader(source)) {
            final var writer = listener != null ? new JsonWriter(reader, out, listener)
                    : new JsonWriter(reader, out);
            writer.setVersion(version);
            writer.setStrict(strict);
            writer.write();
        }
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Counts the occurrences of a text.
     *
     * @param text   text to search in.
     * @param target text to count.
     * @return number of occurrences.
     */
    private static int countOccurrences(final String text, final String target) {
        var count = 0;
        var index = text.indexOf(target);
        while (index >= 0) {
            count++;
            index = text.indexOf(target, index + target.length());
        }
        return count;
    }

    /**
     * Writes chunks into JSON through a mocked reader.
     *
     * @param chunks chunks to be written.
     * @return resulting JSON text.
     * @throws Exception if writing fails.
     */
    private static String write(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class);
        final var iterator = chunks.length == 0 ? List.<DataChunk>of().iterator() : Arrays.asList(chunks).iterator();
        doReturn(new DataChunkIterator() {
            @Override
            public boolean hasNext() {
                return iterator.hasNext();
            }

            @Override
            public DataChunk next() {
                return iterator.next();
            }
        }).when(reader).read();
        final var out = new ByteArrayOutputStream();

        final var writer = new JsonWriter(reader, out);
        writer.setVersion(JsonWriter.VERSION_1);
        writer.write();

        return out.toString(Charset.defaultCharset());
    }

    /**
     * Creates a chunk with one triangle, indices and bounding box.
     *
     * @return created chunk.
     */
    private static DataChunk createTriangleChunk() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setMinX(0.0f);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(0.0f);
        return chunk;
    }

    /**
     * Builds the expected JSON of a transformation: its matrix in column-major order.
     *
     * @param transform transformation.
     * @return expected JSON array.
     */
    private static String expectedTransformJson(final ProjectiveTransformation3D transform) {
        final var matrix = transform.asMatrix();
        final var values = new ArrayList<String>();
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                values.add(Double.toString(matrix.getElementAt(row, column)));
            }
        }
        return "[" + String.join(",", values) + "]";
    }

    /**
     * Creates a translation of 2 along X and 3 along Y.
     *
     * @return created transformation.
     * @throws WrongSizeException never thrown.
     */
    private static ProjectiveTransformation3D createTranslation() throws WrongSizeException {
        final var matrix = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        matrix.setElementAt(1, MATRIX_SIZE - 1, TRANSLATION_Y);
        return new ProjectiveTransformation3D(matrix);
    }

    /**
     * Creates a listener mock providing material and texture files found in a folder, and generated texture files
     * in the temporary folder.
     *
     * @param folder folder containing material and texture files.
     * @return created listener.
     */
    private JsonWriterListener createListener(final Path folder) {
        final var listener = mock(JsonWriterListener.class);
        doAnswer(invocation -> new File(folder.toFile(), new File(invocation.<String>getArgument(1)).getName()))
                .when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(folder.toFile(), new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        doAnswer(invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile())
                .when(listener).onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.<File>getArgument(1))
                .when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        doAnswer(invocation -> REMOTE_URL_PREFIX + invocation.<Texture>getArgument(1).getId())
                .when(listener).onRemoteTextureUrlRequested(any(), any(), any());
        doAnswer(invocation -> Integer.toString(invocation.<Texture>getArgument(1).getId()))
                .when(listener).onRemoteTextureIdRequested(any(), any(), any());
        return listener;
    }

    /**
     * Makes a listener record the progress notifications and check that the writer is locked on every notification.
     *
     * @param listener     listener to be configured.
     * @param lockFailures list where failures of the locking checks are collected.
     * @param progresses   list where received progress values are collected.
     */
    private static void observeNotifications(
            final JsonWriterListener listener, final List<AssertionError> lockFailures,
            final List<Float> progresses) {
        doAnswer(invocation -> checkLocked(invocation, lockFailures)).when(listener).onWriteStart(any());
        doAnswer(invocation -> checkLocked(invocation, lockFailures)).when(listener).onWriteEnd(any());
        doAnswer(invocation -> checkLocked(invocation, lockFailures)).when(listener).onChunkAvailable(any(), any());
        doAnswer(invocation -> {
            progresses.add(invocation.getArgument(1));
            return checkLocked(invocation, lockFailures);
        }).when(listener).onWriteProgressChange(any(), anyFloat());
    }

    /**
     * Checks that the writer notifying an invocation is locked and rejects modifications and writes.
     *
     * @param invocation  notification received by the listener.
     * @param lockFailures list where a failure of the checks is collected.
     * @return always null.
     */
    private static Object checkLocked(final InvocationOnMock invocation, final List<AssertionError> lockFailures) {
        final JsonWriter writer = invocation.getArgument(0);
        try {
            assertTrue(writer.isLocked());
            assertThrows(LockedException.class, () -> writer.setListener(null));
            assertThrows(LockedException.class, writer::write);
            assertThrows(LockedException.class, () -> writer.setCharset(null));
            assertThrows(LockedException.class, () -> writer.setVersion(JsonWriter.VERSION_1));
            assertThrows(LockedException.class, () -> writer.setBase64ArraysEnabled(true));
            assertThrows(LockedException.class, () -> writer.setEmbedTexturedEnabled(true));
            assertThrows(LockedException.class, () -> writer.setRemoteTextureUrlEnabled(true));
            assertThrows(LockedException.class, () -> writer.setRemoteTextureIdEnabled(true));
        } catch (final AssertionError e) {
            lockFailures.add(e);
        }
        return null;
    }

    /**
     * Checks that progress values are within range and never decrease.
     *
     * @param progresses progress values in the order they were received.
     */
    private static void assertProgressIsValid(final List<Float> progresses) {
        var previous = MIN_PROGRESS;
        for (final var progress : progresses) {
            assertTrue(progress >= MIN_PROGRESS);
            assertTrue(progress <= MAX_PROGRESS);
            assertTrue(progress >= previous);
            previous = progress;
        }
    }

    /**
     * Counts the invocations of a method of a mock.
     *
     * @param mock       mock to be inspected.
     * @param methodName name of the method.
     * @return number of invocations.
     */
    private static long count(final Object mock, final String methodName) {
        return mockingDetails(mock).getInvocations().stream()
                .filter(invocation -> invocation.getMethod().getName().equals(methodName))
                .count();
    }

    /**
     * Creates a binary mesh file with every texture map embedded, using a mesh with textures.
     *
     * @return created binary file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    private File createBinaryWithTextures()
            throws IOException, GeometryDataException, NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var binaryFile = tempDir.resolve("mesh.bin").toFile();
        final var listener = createListener(tempDir);
        new BinaryWriter(new OBJReader(objFile), binaryFile, listener).write();
        return binaryFile;
    }

    /**
     * Creates a mesh file, its material library and the texture image in the temporary folder.
     *
     * @param lines lines of the mesh file.
     * @return created mesh file.
     * @throws IOException if an I/O error occurs.
     */
    private File createObjWithAllTextureMaps(final String[] lines) throws IOException {
        final var objFile = tempDir.resolve("mesh.obj");
        Files.write(objFile, Arrays.asList(lines));
        Files.write(tempDir.resolve("mesh.mtl"), Arrays.asList(MTL_LINES));
        Files.copy(TestFiles.get(SOURCE_TEXTURE_NAME).toPath(), tempDir.resolve(TEXTURE_NAME),
                StandardCopyOption.REPLACE_EXISTING);
        return objFile.toFile();
    }

    /**
     * Converts a test file to JSON and computes the digest of the result.
     *
     * @param name       name of the source file.
     * @param animated   true to enable animated reading of the source.
     * @param mode       version 2 with numbers, version 2 with base64 arrays, or version 1.
     * @param setNoScene true to set a null scene.
     * @return SHA-256 of the written document, in hexadecimal.
     * @throws Exception if writing fails.
     */
    private static String digestOfConversion(final String name, final boolean animated, final String mode,
                                             final boolean setNoScene) throws Exception {
        final var input = TestFiles.get(name);
        final var stream = new ByteArrayOutputStream();
        try (final var source = name.endsWith(".dae") ? new COLLADAReader(input)
                : name.endsWith(".obj") ? new OBJReader(input) : new GLTFReader(input)) {
            if (animated) {
                ((AnimatableReader) source).setAnimationEnabled(true);
            }
            final var writer = new JsonWriter(source, stream);
            if ("base64".equals(mode)) {
                writer.setBase64ArraysEnabled(true);
            } else if ("v1".equals(mode)) {
                writer.setVersion(JsonWriter.VERSION_1);
                writer.setCharset(StandardCharsets.UTF_8);
            }
            if (setNoScene) {
                writer.setScene(null);
            }
            writer.write();
        }
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(stream.toByteArray()));
    }
}
