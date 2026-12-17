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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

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
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link MeshWriterJson}.
 */
class MeshWriterJsonTest {

    /**
     * Folder containing the input files used by tests.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Name of the texture image used by generated materials.
     */
    private static final String TEXTURE_NAME = "texture.jpg";

    /**
     * Name of the PLY file used when the mesh content is irrelevant.
     */
    private static final String PLY_FILE = "booksBinary.ply";

    /**
     * Name of the image copied as the texture of generated materials.
     */
    private static final String SOURCE_TEXTURE_NAME = "hierronegro.jpg";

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
     * Checks that a writer built without listener has the expected initial state.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLoaderAndStream_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);

            assertNull(writer.getCharset());
            assertTrue(writer.isDefaultCharsetBeingUsed());
            assertEquals(MeshWriterJson.DEFAULT_EMBED_TEXTURES, writer.isEmbedTexturesEnabled());
            assertEquals(MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_URL, writer.isRemoteTextureUrlEnabled());
            assertEquals(MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_ID, writer.isRemoteTextureIdEnabled());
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
    void constructor_whenLoaderStreamAndListener_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.json").toFile();
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));
        final var listener = mock(MeshWriterJsonListener.class);

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream, listener);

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
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);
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
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);
            assertEquals(MeshWriterJson.DEFAULT_EMBED_TEXTURES, writer.isEmbedTexturesEnabled());

            writer.setEmbedTexturedEnabled(!MeshWriterJson.DEFAULT_EMBED_TEXTURES);

            assertEquals(!MeshWriterJson.DEFAULT_EMBED_TEXTURES, writer.isEmbedTexturesEnabled());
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
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);
            assertEquals(MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_URL, writer.isRemoteTextureUrlEnabled());

            writer.setRemoteTextureUrlEnabled(!MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_URL);

            assertEquals(!MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_URL, writer.isRemoteTextureUrlEnabled());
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
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);
            assertEquals(MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_ID, writer.isRemoteTextureIdEnabled());

            writer.setRemoteTextureIdEnabled(!MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_ID);

            assertEquals(!MeshWriterJson.DEFAULT_USE_REMOTE_TEXTURE_ID, writer.isRemoteTextureIdEnabled());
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
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));
        final var listener = mock(MeshWriterJsonListener.class);

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);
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
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the writer is locked.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     */
    @ParameterizedTest(name = "{index} - inputFile = {0}")
    @ValueSource(strings = {"randomAscii.ply", "randomLittle.ply", "randomBig.ply", "booksBinary.ply",
            "booksAscii.ply", "pilarAscii.ply", "pilarLittleEndian.ply", "pilarBigEndian.ply", "books.obj",
            "pitcher.obj", "potro.obj", "M1112.obj", "newObject.obj", "booksBinary.stl", "booksAscii.stl"})
    void write_whenMeshFileIsSupported_notifiesListenerWhileLocked(final String inputFile) throws IOException,
            LockedException, LoaderException, NotReadyException {
        final var outF = tempDir.resolve(inputFile + ".json").toFile();
        final var loader = createLoader(new File(INPUT_FOLDER, inputFile));
        final var listener = createListener(Path.of(INPUT_FOLDER));
        final var lockFailures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        observeNotifications(listener, lockFailures, progresses);

        try (final var outStream = new FileOutputStream(outF)) {
            final var writer = new MeshWriterJson(loader, outStream);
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
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        final var writer = new MeshWriterJson(loader, null);

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that a writer without loader is not ready and cannot write.
     */
    @Test
    void write_whenLoaderIsNull_throwsNotReadyException() {
        final var writer = new MeshWriterJson(null, new ByteArrayOutputStream());

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that a material using every kind of texture map is written when a listener provides the files.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenAllTextureMapsAvailable_validatesEveryTexture() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), out, listener);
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
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenNoListener_ignoresMaterials() throws IOException, LoaderException, NotReadyException,
            LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var out = new ByteArrayOutputStream();

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), out);
        writer.write();

        assertTrue(out.size() > 0);
    }

    /**
     * Checks that a listener returning no material file results in the material being ignored.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenListenerProvidesNoMaterialFile_ignoresMaterials() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onMaterialFileRequested(any(), anyString());
        final var out = new ByteArrayOutputStream();

        new MeshWriterJson(new LoaderOBJ(objFile), out, listener).write();

        assertTrue(out.size() > 0);
        assertEquals(0, count(listener, ON_VALIDATE_TEXTURE));
    }

    /**
     * Checks that a listener returning a material file that does not exist results in the material being ignored.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenMaterialFileDoesNotExist_ignoresMaterials() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(tempDir.resolve("missing.mtl").toFile()).when(listener).onMaterialFileRequested(any(), anyString());
        final var out = new ByteArrayOutputStream();

        new MeshWriterJson(new LoaderOBJ(objFile), out, listener).write();

        assertTrue(out.size() > 0);
        assertEquals(0, count(listener, ON_VALIDATE_TEXTURE));
    }

    /**
     * Checks that an invalid texture makes the material loader, and hence the writer, fail.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void write_whenTextureIsInvalid_throwsLoaderException() throws IOException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(false);
            return new File(tempDir.toFile(), new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), new ByteArrayOutputStream(), listener);

        assertThrows(LoaderException.class, writer::write);

        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
        assertEquals(0, count(listener, ON_DID_VALIDATE_TEXTURE));
    }

    /**
     * Checks that a listener providing no texture file is accepted and the texture is skipped.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenListenerProvidesNoTextureFile_skipsTexture() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return null;
        }).when(listener).onValidateTexture(any(), any());

        new MeshWriterJson(new LoaderOBJ(objFile), new ByteArrayOutputStream(), listener).write();

        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
        assertEquals(0, count(listener, ON_DID_VALIDATE_TEXTURE));
    }

    /**
     * Checks that texture data coming from a binary file is dispatched to the listener.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenSourceIsBinaryWithTextures_notifiesTextureCallbacks() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();

        new MeshWriterJson(new LoaderBinary(binaryFile), out, listener).write();

        assertTrue(out.size() > 0);
        assertTrue(count(listener, ON_TEXTURE_RECEIVED) > 0);
        assertEquals(count(listener, ON_TEXTURE_RECEIVED), count(listener, ON_TEXTURE_DATA_AVAILABLE));
        assertEquals(count(listener, ON_TEXTURE_RECEIVED), count(listener, ON_TEXTURE_DATA_PROCESSED));
    }

    /**
     * Checks that a listener that does not provide files for received textures is not asked for texture data.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenNoFileIsProvidedForReceivedTexture_doesNotRequestTextureData() throws IOException,
            LoaderException, NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onTextureReceived(any(), anyInt(), anyInt());

        new MeshWriterJson(new LoaderBinary(binaryFile), new ByteArrayOutputStream(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_RECEIVED) > 0);
        verify(listener, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that texture data is not processed when the listener returns no converted file.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenNoConvertedFileIsReturned_doesNotNotifyTextureDataProcessed() throws IOException,
            LoaderException, NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());

        new MeshWriterJson(new LoaderBinary(binaryFile), new ByteArrayOutputStream(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_DATA_AVAILABLE) > 0);
        verify(listener, never()).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that a converted file that does not exist makes the embedded texture unreadable, which is reported as a
     * loader failure.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenConvertedFileDoesNotExist_throwsLoaderException() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(tempDir.resolve("missing.jpg").toFile()).when(listener)
                .onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        final var writer = new MeshWriterJson(new LoaderBinary(binaryFile), new ByteArrayOutputStream(), listener);

        assertThrows(LoaderException.class, writer::write);

        assertTrue(count(listener, ON_TEXTURE_DATA_AVAILABLE) > 0);
    }

    /**
     * Checks that a binary mesh with textures is written when no listener is set.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenSourceIsBinaryWithTexturesAndNoListener_writesStream() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var out = new ByteArrayOutputStream();

        new MeshWriterJson(new LoaderBinary(binaryFile), out).write();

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

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), stream);

        assertThrows(IOException.class, writer::write);
    }

    /**
     * Checks that the writer and its loader are unlocked after a failure that leaves chunks without reading, and that
     * the loader loads the whole file again.
     *
     * @param extension extension of the file to be loaded.
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   never, as nothing is locked after the failure.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException never, as the writer is ready.
     */
    @ParameterizedTest
    @ValueSource(strings = {"obj", "ply", "stl", "bin"})
    void write_whenFailsWithPendingChunks_unlocksWriterAndLoader(final String extension) throws IOException,
            LockedException, LoaderException, NotReadyException {
        final var file = TwoTrianglesTestFiles.create(tempDir, extension);
        final var expected = new ByteArrayOutputStream();
        try (final var loader = TwoTrianglesTestFiles.createLoader(file)) {
            new MeshWriterJson(loader, expected).write();
        }
        final var failingStream = mock(OutputStream.class);
        doThrow(new IOException()).when(failingStream).write(any(byte[].class), anyInt(), anyInt());

        try (final var loader = TwoTrianglesTestFiles.createLoader(file)) {
            final var writer = new MeshWriterJson(loader, failingStream);
            assertThrows(IOException.class, writer::write);
            assertFalse(writer.isLocked());
            assertFalse(loader.isLocked());

            final var stream = new ByteArrayOutputStream();
            new MeshWriterJson(loader, stream).write();

            final var json = stream.toString(StandardCharsets.UTF_8);
            assertEquals(expected.toString(StandardCharsets.UTF_8), json);
            assertEquals(2, json.split("\"indices\"", -1).length - 1);
        }
    }

    /**
     * Checks that a loader that is being used elsewhere is not unlocked, but the writer is.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   never, as the loader is not locked when it starts loading.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException never, as the loader is ready.
     */
    @Test
    void write_whenLoaderIsLocked_keepsItLockedAndUnlocksWriter() throws IOException, LockedException,
            LoaderException, NotReadyException {
        final var file = TwoTrianglesTestFiles.create(tempDir, "obj");
        try (final var loader = new LoaderOBJ(file)) {
            loader.load();
            final var writer = new MeshWriterJson(loader, new ByteArrayOutputStream());

            assertThrows(LoaderException.class, writer::write);

            assertFalse(writer.isLocked());
            assertTrue(loader.isLocked());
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

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), new ByteArrayOutputStream());

        assertThrows(Exception.class, writer::write);
    }

    /**
     * Checks that non finite values are replaced by the maximum float value when a custom charset is used.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenNonFiniteValuesAndCustomCharset_replacesValuesByMaxFloat() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(NON_FINITE_OBJ_LINES);
        final var out = new ByteArrayOutputStream();

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), out);
        writer.setCharset(StandardCharsets.UTF_8);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertTrue(json.contains(Float.toString(Float.MAX_VALUE)));
        assertFalse(json.contains("NaN"));
    }

    /**
     * Checks that remote urls, remote ids and embedded data are written for textures.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenRemoteTextureAndEmbedEnabled_writesTextureProperties() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), out, listener);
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
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenRemoteValuesAreNull_omitsRemoteProperties() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        doReturn(null).when(listener).onRemoteTextureUrlRequested(any(), any(), any());
        doReturn(null).when(listener).onRemoteTextureIdRequested(any(), any(), any());
        final var out = new ByteArrayOutputStream();

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), out, listener);
        writer.setRemoteTextureUrlEnabled(true);
        writer.setRemoteTextureIdEnabled(true);
        writer.write();

        final var json = out.toString(StandardCharsets.UTF_8);
        assertFalse(json.contains("\"remoteUrl\""));
        assertFalse(json.contains("\"remoteId\""));
    }

    /**
     * Checks that a missing texture file is reported as a loader failure when embedding textures.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenEmbeddedTextureFileMissing_throwsLoaderException() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var listener = createListener(tempDir);
        final var out = new ByteArrayOutputStream();
        Files.delete(tempDir.resolve(TEXTURE_NAME));

        final var writer = new MeshWriterJson(new LoaderOBJ(objFile), out, listener);
        writer.setEmbedTexturedEnabled(true);

        // texture cannot be read and the material loader reports it as invalid
        assertThrows(LoaderException.class, writer::write);
        assertTrue(count(listener, ON_VALIDATE_TEXTURE) > 0);
    }

    /**
     * Creates the loader matching the extension of a mesh file.
     *
     * @param file mesh file.
     * @return created loader.
     * @throws IOException if an I/O error occurs.
     */
    private static Loader createLoader(final File file) throws IOException {
        final var name = file.getName();
        if (name.endsWith(".ply")) {
            return new LoaderPLY(file);
        } else if (name.endsWith(".obj")) {
            return new LoaderOBJ(file);
        } else {
            return new LoaderSTL(file);
        }
    }

    /**
     * Creates a listener mock providing material and texture files found in a folder, and generated texture files
     * in the temporary folder.
     *
     * @param folder folder containing material and texture files.
     * @return created listener.
     */
    private MeshWriterJsonListener createListener(final Path folder) {
        final var listener = mock(MeshWriterJsonListener.class);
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
            final MeshWriterJsonListener listener, final List<AssertionError> lockFailures,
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
        final MeshWriterJson writer = invocation.getArgument(0);
        try {
            assertTrue(writer.isLocked());
            assertThrows(LockedException.class, () -> writer.setListener(null));
            assertThrows(LockedException.class, writer::write);
            assertThrows(LockedException.class, () -> writer.setCharset(null));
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
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    private File createBinaryWithTextures() throws IOException, LoaderException, NotReadyException, LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var binaryFile = tempDir.resolve("mesh.bin").toFile();
        final var listener = createListener(tempDir);
        new MeshWriterBinary(new LoaderOBJ(objFile), binaryFile, listener).write();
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
        Files.copy(Path.of(INPUT_FOLDER, SOURCE_TEXTURE_NAME), tempDir.resolve(TEXTURE_NAME),
                StandardCopyOption.REPLACE_EXISTING);
        return objFile.toFile();
    }
}
