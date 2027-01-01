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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link GeometryWriter}.
 */
class GeometryWriterTest {

    /**
     * Progress value used in notifications.
     */
    private static final float PROGRESS = 0.5f;

    /**
     * Width of textures.
     */
    private static final int TEXTURE_WIDTH = 4;

    /**
     * Height of textures.
     */
    private static final int TEXTURE_HEIGHT = 8;

    /**
     * Identifier of textures.
     */
    private static final int TEXTURE_ID = 3;

    /**
     * Path requested for a material file.
     */
    private static final String MATERIAL_PATH = "material.mtl";

    /**
     * Name of an existing material file.
     */
    private static final String MATERIAL_FILE_NAME = "existing.mtl";

    /**
     * Name of a missing material file.
     */
    private static final String MISSING_FILE_NAME = "missing.mtl";

    /**
     * Name of a texture file.
     */
    private static final String TEXTURE_FILE_NAME = "texture.jpg";

    /**
     * Remote URL of textures.
     */
    private static final String REMOTE_URL = "http://example.com/t.png";

    /**
     * Remote identifier of textures.
     */
    private static final String REMOTE_ID = "remote-id";

    /**
     * Identifier of cameras.
     */
    private static final long CAMERA_ID = 1L;

    /**
     * Name of a converted texture file.
     */
    private static final String CONVERTED_FILE_NAME = "converted.jpg";

    /**
     * Name of the source file written by the test of writers that do not store scenes.
     */
    private static final String SCENE_SOURCE_FILE_NAME = "scene.obj";

    /**
     * Name of the node of the scene set to writers.
     */
    private static final String SCENE_NODE_NAME = "node";

    /**
     * Features that the sample scene has, which a writer that cannot hold it reports.
     */
    private static final Set<GeometryFeature> SAMPLE_SCENE_FEATURES = EnumSet.of(GeometryFeature.SCENE_HIERARCHY,
            GeometryFeature.ANIMATIONS, GeometryFeature.SKINNING, GeometryFeature.MORPH_TARGETS,
            GeometryFeature.SCENE_CAMERAS);

    /**
     * Translation along X of the node of the scene used to check the rest pose.
     */
    private static final double NODE_TRANSLATION = 5.0;

    /**
     * Index of the last column of a homogeneous matrix.
     */
    private static final int HOMOGENEOUS_LAST = 3;

    /**
     * Tolerance of the position of a simplified mesh.
     */
    private static final double TRANSLATION_TOLERANCE = 1e-5;

    /**
     * Temporary folder where files are created.
     */
    @TempDir
    private File tempDir;

    /**
     * Reader provided to the writer.
     */
    private GeometryReader reader;

    /**
     * Stream provided to the writer.
     */
    private OutputStream stream;

    /**
     * Listener provided to the writer.
     */
    private GeometryWriterListener listener;

    /**
     * Writer under test.
     */
    private GeometryWriter writer;

    /**
     * Sets up mocks and the writer under test.
     */
    @BeforeEach
    void setUp() {
        reader = mock(GeometryReader.class);
        stream = mock(OutputStream.class);
        listener = mock(GeometryWriterListener.class);
        writer = createWriter(reader, stream, listener);
    }

    /**
     * Checks that the constructor without listener keeps its arguments.
     */
    @Test
    void constructor_whenNoListener_keepsArguments() {
        final var result = mock(GeometryWriter.class,
                withSettings().useConstructor(reader, stream).defaultAnswer(CALLS_REAL_METHODS));

        assertSame(stream, result.getStream());
        assertNull(result.getListener());
        assertFalse(result.isLocked());
        assertNotNull(result.getInternalListeners());
    }

    /**
     * Checks that the constructor with listener keeps its arguments.
     */
    @Test
    void constructor_whenListener_keepsArguments() {
        assertSame(stream, writer.getStream());
        assertSame(listener, writer.getListener());
        assertFalse(writer.isLocked());
        assertNotNull(writer.getInternalListeners());
    }

    /**
     * Checks that a listener can be replaced when the writer is not locked.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setListener_whenNotLocked_setsListener() throws LockedException {
        final var other = mock(GeometryWriterListener.class);

        writer.setListener(other);

        assertSame(other, writer.getListener());
    }

    /**
     * Checks that the listener cannot be replaced when the writer is locked.
     */
    @Test
    void setListener_whenLocked_throwsLockedException() {
        writer.locked = true;

        assertTrue(writer.isLocked());
        assertThrows(LockedException.class, () -> writer.setListener(null));
        assertSame(listener, writer.getListener());
    }

    /**
     * Checks that the writer is ready with a reader and a stream.
     */
    @Test
    void isReady_whenReaderAndStream_returnsTrue() {
        assertTrue(writer.isReady());
    }

    /**
     * Checks that the writer is not ready without a stream.
     */
    @Test
    void isReady_whenNoStream_returnsFalse() {
        assertFalse(createWriter(reader, null, listener).isReady());
    }

    /**
     * Checks that the writer is not ready without a reader.
     */
    @Test
    void isReady_whenNoReader_returnsFalse() {
        assertFalse(createWriter(null, stream, listener).isReady());
    }

    /**
     * Checks that progress is forwarded to the listener.
     */
    @Test
    void onReadProgressChange_whenListener_notifiesListener() {
        writer.getInternalListeners().onReadProgressChange(reader, PROGRESS);

        verify(listener).onWriteProgressChange(writer, PROGRESS);
    }

    /**
     * Checks that progress is ignored without a listener.
     */
    @Test
    void onReadProgressChange_whenNoListener_doesNothing() {
        final var other = createWriter(reader, stream, null);

        other.getInternalListeners().onReadProgressChange(reader, PROGRESS);

        verify(listener, never()).onWriteProgressChange(any(), anyFloat());
    }

    /**
     * Checks that read start and end notifications of readers and material readers are ignored.
     */
    @Test
    void onReadStartAndEnd_whenCalled_doNothing() {
        final var materialReader = mock(MaterialReader.class);
        final var internal = writer.getInternalListeners();
        final var materialListener = assertInstanceOf(MaterialReaderListener.class, internal);

        internal.onReadStart(reader);
        internal.onReadEnd(reader);
        materialListener.onReadStart(materialReader);
        materialListener.onReadEnd(materialReader);

        verifyNoInteractions(listener);
    }

    /**
     * Checks that a material reader is created for an existing material file.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void onMaterialReaderRequested_whenFileExists_returnsMaterialReader() throws IOException {
        final var file = new File(tempDir, MATERIAL_FILE_NAME);
        Files.createFile(file.toPath());
        when(listener.onMaterialFileRequested(writer, MATERIAL_PATH)).thenReturn(file);

        assertNotNull(objListener(writer).onMaterialReaderRequested(mock(OBJReader.class), MATERIAL_PATH));
    }

    /**
     * Checks that no material reader is created when the file does not exist.
     */
    @Test
    void onMaterialReaderRequested_whenFileMissing_returnsNull() {
        when(listener.onMaterialFileRequested(writer, MATERIAL_PATH))
                .thenReturn(new File(tempDir, MISSING_FILE_NAME));

        assertNull(objListener(writer).onMaterialReaderRequested(mock(OBJReader.class), MATERIAL_PATH));
    }

    /**
     * Checks that no material reader is created when the listener provides no file.
     */
    @Test
    void onMaterialReaderRequested_whenNoFileProvided_returnsNull() {
        assertNull(objListener(writer).onMaterialReaderRequested(mock(OBJReader.class), MATERIAL_PATH));
    }

    /**
     * Checks that no material reader is created without a listener.
     */
    @Test
    void onMaterialReaderRequested_whenNoListener_returnsNull() {
        final var other = createWriter(reader, stream, null);

        assertNull(objListener(other).onMaterialReaderRequested(mock(OBJReader.class), MATERIAL_PATH));
    }

    /**
     * Checks that the file for a received texture is provided by the listener.
     */
    @Test
    void onTextureReceived_whenListener_returnsListenerFile() {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureReceived(writer, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);

        assertSame(file, binaryListener(writer).onTextureReceived(mock(BinaryReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that no file is provided for a received texture without a listener.
     */
    @Test
    void onTextureReceived_whenNoListener_returnsNull() {
        final var other = createWriter(reader, stream, null);

        assertNull(binaryListener(other).onTextureReceived(mock(BinaryReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that texture data is processed after being converted by the listener.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenListenerConverts_processesConvertedFile() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var converted = new File(tempDir, CONVERTED_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(converted);

        assertTrue(binaryListener(writer).onTextureDataAvailable(mock(BinaryReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(writer).processTextureFile(any(Texture.class), eq(converted));
        verify(listener).onTextureDataProcessed(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /**
     * Checks that the texture is described by the received data when processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenProcessed_describesTexture() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);
        final var captor = ArgumentCaptor.forClass(Texture.class);

        binaryListener(writer).onTextureDataAvailable(mock(BinaryReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT);

        verify(writer).processTextureFile(captor.capture(), eq(file));
        assertEquals(TEXTURE_ID, captor.getValue().getId());
        assertEquals(TEXTURE_WIDTH, captor.getValue().getWidth());
        assertEquals(TEXTURE_HEIGHT, captor.getValue().getHeight());
        assertTrue(captor.getValue().isValid());
    }

    /**
     * Checks that texture data is invalid when processing fails.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenProcessingFails_returnsFalse() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);
        doThrow(IOException.class).when(writer).processTextureFile(any(), any());

        assertFalse(binaryListener(writer).onTextureDataAvailable(mock(BinaryReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
        verify(listener).onTextureDataProcessed(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /**
     * Checks that nothing is processed when the listener discards the texture file.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenListenerReturnsNull_doesNotProcess() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);

        assertTrue(binaryListener(writer).onTextureDataAvailable(mock(BinaryReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(writer, never()).processTextureFile(any(), any());
        verify(listener, never()).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that the texture file is processed directly without a listener.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenNoListener_processesTextureFile() throws IOException {
        final var other = createWriter(reader, stream, null);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);

        assertTrue(binaryListener(other).onTextureDataAvailable(mock(BinaryReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(other).processTextureFile(any(Texture.class), eq(file));
    }

    /**
     * Checks that a missing texture file is considered valid and is not processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenNoTextureFile_returnsTrueWithoutProcessing() throws IOException {
        assertTrue(binaryListener(writer).onTextureDataAvailable(mock(BinaryReader.class), null, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(writer, never()).processTextureFile(any(), any());
        verifyNoInteractions(listener);
    }

    /**
     * Checks that the file for an embedded texture of a JSON source is provided by the listener.
     */
    @Test
    void onTextureReceived_whenJsonSourceAndListener_returnsListenerFile() {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureReceived(writer, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);

        assertSame(file, jsonListener(writer).onTextureReceived(mock(JsonReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that no file is provided for an embedded texture of a JSON source without a listener.
     */
    @Test
    void onTextureReceived_whenJsonSourceAndNoListener_returnsNull() {
        final var other = createWriter(reader, stream, null);

        assertNull(jsonListener(other).onTextureReceived(mock(JsonReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that the data of an embedded texture of a JSON source is converted by the listener and processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenJsonSourceAndListenerConverts_processesConvertedFile() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var converted = new File(tempDir, CONVERTED_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(converted);
        final var captor = ArgumentCaptor.forClass(Texture.class);

        assertTrue(jsonListener(writer).onTextureDataAvailable(mock(JsonReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(writer).processTextureFile(captor.capture(), eq(converted));
        assertEquals(TEXTURE_ID, captor.getValue().getId());
        assertEquals(TEXTURE_WIDTH, captor.getValue().getWidth());
        verify(listener).onTextureDataProcessed(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /**
     * Checks that the data of an embedded texture of a JSON source is processed without a listener.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenJsonSourceAndNoListener_processesTextureFile() throws IOException {
        final var other = createWriter(reader, stream, null);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);

        assertTrue(jsonListener(other).onTextureDataAvailable(mock(JsonReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(other).processTextureFile(any(Texture.class), eq(file));
    }

    /**
     * Checks that a failure processing the data of an embedded texture of a JSON source is reported.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenJsonSourceAndProcessingFails_returnsFalse() throws IOException {
        final var other = createWriter(reader, stream, null);
        doThrow(IOException.class).when(other).processTextureFile(any(), any());

        assertFalse(jsonListener(other).onTextureDataAvailable(mock(JsonReader.class),
                new File(tempDir, TEXTURE_FILE_NAME), TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that a file is provided for an embedded image of a glTF source.
     */
    @Test
    void onTextureReceived_whenGltfSourceAndListener_returnsListenerFile() {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureReceived(writer, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);

        assertSame(file, gltfListener(writer).onTextureReceived(mock(GLTFReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that no file is provided for an embedded image of a glTF source without a listener.
     */
    @Test
    void onTextureReceived_whenGltfSourceAndNoListener_returnsNull() {
        final var other = createWriter(reader, stream, null);

        assertNull(gltfListener(other).onTextureReceived(mock(GLTFReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that the data of an image of a glTF source is converted by the listener and processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenGltfSourceAndListenerConverts_processesConvertedFile() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var converted = new File(tempDir, CONVERTED_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(converted);
        final var captor = ArgumentCaptor.forClass(Texture.class);

        assertTrue(gltfListener(writer).onTextureDataAvailable(mock(GLTFReader.class), file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(writer).processTextureFile(captor.capture(), eq(converted));
        assertEquals(TEXTURE_ID, captor.getValue().getId());
        verify(listener).onTextureDataProcessed(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /**
     * Checks that a failure processing the data of an image of a glTF source is reported.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenGltfSourceAndProcessingFails_returnsFalse() throws IOException {
        final var other = createWriter(reader, stream, null);
        doThrow(IOException.class).when(other).processTextureFile(any(), any());

        assertFalse(gltfListener(other).onTextureDataAvailable(mock(GLTFReader.class),
                new File(tempDir, TEXTURE_FILE_NAME), TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that a file is provided for an embedded image of a 3MF source.
     */
    @Test
    void onTextureReceived_whenThreeMFSourceAndListener_returnsListenerFile() {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureReceived(writer, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);

        assertSame(file, threeMFListener(writer).onTextureReceived(mock(ThreeMFReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that no file is provided for an embedded image of a 3MF source without a listener.
     */
    @Test
    void onTextureReceived_whenThreeMFSourceAndNoListener_returnsNull() {
        final var other = createWriter(reader, stream, null);

        assertNull(threeMFListener(other).onTextureReceived(mock(ThreeMFReader.class), TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that the data of an image of a 3MF source is converted by the listener and processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenThreeMFSourceAndListenerConverts_processesConvertedFile() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var converted = new File(tempDir, CONVERTED_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(converted);
        final var captor = ArgumentCaptor.forClass(Texture.class);
        final var source = mock(ThreeMFReader.class);
        when(source.getTextureFileName()).thenReturn(TEXTURE_FILE_NAME);

        assertTrue(threeMFListener(writer).onTextureDataAvailable(source, file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT));

        verify(writer).processTextureFile(captor.capture(), eq(converted));
        assertEquals(TEXTURE_ID, captor.getValue().getId());
        verify(listener).onTextureDataProcessed(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /**
     * Checks that a failure processing the data of an image of a 3MF source is reported.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenThreeMFSourceAndProcessingFails_returnsFalse() throws IOException {
        final var other = createWriter(reader, stream, null);
        doThrow(IOException.class).when(other).processTextureFile(any(), any());

        assertFalse(threeMFListener(other).onTextureDataAvailable(mock(ThreeMFReader.class),
                new File(tempDir, TEXTURE_FILE_NAME), TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that a file is provided for an image of a package of a USDZ source, and for an image next to a plain
     * layer when the name of the image is not known.
     */
    @Test
    void onTextureReceived_whenUSDZSourceAndListener_returnsListenerFile() {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureReceived(writer, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);
        final var packaged = mock(USDZReader.class);
        when(packaged.isPackaged()).thenReturn(true);

        assertSame(file, usdzListener(writer).onTextureReceived(packaged, TEXTURE_ID, TEXTURE_WIDTH,
                TEXTURE_HEIGHT));
        assertSame(file, usdzListener(writer).onTextureReceived(mock(USDZReader.class), TEXTURE_ID, TEXTURE_WIDTH,
                TEXTURE_HEIGHT));
    }

    /**
     * Checks that no file is provided for an image of a USDZ source without a listener.
     */
    @Test
    void onTextureReceived_whenUSDZSourceAndNoListener_returnsNull() {
        final var other = createWriter(reader, stream, null);
        final var packaged = mock(USDZReader.class);
        when(packaged.isPackaged()).thenReturn(true);

        assertNull(usdzListener(other).onTextureReceived(packaged, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT));
        assertNull(usdzListener(other).onTextureReceived(mock(USDZReader.class), TEXTURE_ID, TEXTURE_WIDTH,
                TEXTURE_HEIGHT));
    }

    /**
     * Checks that the data of an image of a USDZ source is converted by the listener and processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenUSDZSourceAndListenerConverts_processesConvertedFile() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var converted = new File(tempDir, CONVERTED_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(converted);
        final var captor = ArgumentCaptor.forClass(Texture.class);
        final var source = mock(USDZReader.class);
        when(source.getTextureFileName()).thenReturn(TEXTURE_FILE_NAME);

        assertTrue(usdzListener(writer).onTextureDataAvailable(source, file, TEXTURE_ID, TEXTURE_WIDTH,
                TEXTURE_HEIGHT));

        verify(writer).processTextureFile(captor.capture(), eq(converted));
        assertEquals(TEXTURE_ID, captor.getValue().getId());
        verify(listener).onTextureDataProcessed(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    /**
     * Checks that a failure processing the data of an image of a USDZ source is reported.
     *
     * @throws IOException never happens.
     */
    @Test
    void onTextureDataAvailable_whenUSDZSourceAndProcessingFails_returnsFalse() throws IOException {
        final var other = createWriter(reader, stream, null);
        doThrow(IOException.class).when(other).processTextureFile(any(), any());

        assertFalse(usdzListener(other).onTextureDataAvailable(mock(USDZReader.class),
                new File(tempDir, TEXTURE_FILE_NAME), TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT));
    }

    /**
     * Checks that the default hook does not keep remote textures.
     *
     * @throws IOException never happens.
     */
    @Test
    void processRemoteTexture_whenNotOverridden_returnsFalse() throws IOException {
        assertFalse(writer.processRemoteTexture(new Texture(TEXTURE_ID), REMOTE_URL, REMOTE_ID));
    }

    /**
     * Checks that a remote texture is lost when the writer cannot keep it, also with a strict writer.
     *
     * @param strict true if the writer is strict.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void onRemoteTexture_whenWriterCannotKeepIt_recordsTextures(final boolean strict) throws Exception {
        writer.setStrict(strict);

        jsonListener(writer).onRemoteTexture(mock(JsonReader.class), TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT,
                REMOTE_URL, null);

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
        verify(listener).onFeatureLost(writer, GeometryFeature.TEXTURES);
    }

    /**
     * Checks that a remote texture is described to the writer that keeps it, and nothing is lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void onRemoteTexture_whenWriterKeepsIt_describesTexture() throws Exception {
        doReturn(true).when(writer).processRemoteTexture(any(), any(), any());
        final var captor = ArgumentCaptor.forClass(Texture.class);

        jsonListener(writer).onRemoteTexture(mock(JsonReader.class), TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT,
                REMOTE_URL, REMOTE_ID);

        verify(writer).processRemoteTexture(captor.capture(), eq(REMOTE_URL), eq(REMOTE_ID));
        assertEquals(TEXTURE_ID, captor.getValue().getId());
        assertEquals(TEXTURE_WIDTH, captor.getValue().getWidth());
        assertEquals(TEXTURE_HEIGHT, captor.getValue().getHeight());
        assertTrue(captor.getValue().isValid());
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a failure writing a remote texture is thrown after reading instead of being reported as a lost
     * texture, and that no more remote textures are written.
     *
     * @throws Exception never happens.
     */
    @Test
    void onRemoteTexture_whenWritingFails_writingThrowsTheFailure() throws Exception {
        final var failure = new IOException();
        doThrow(failure).when(writer).processRemoteTexture(any(), any(), any());
        final var internal = jsonListener(writer);
        final var jsonReader = mock(JsonReader.class);

        final var ex = assertThrows(IOException.class, () -> writer.runWriting(() -> {
            internal.onRemoteTexture(jsonReader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL, null);
            internal.onRemoteTexture(jsonReader, TEXTURE_ID + 1, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL, null);
        }));

        assertSame(failure, ex);
        assertTrue(writer.getLostFeatures().isEmpty());
        assertFalse(writer.isLocked());
        verify(writer, times(1)).processRemoteTexture(any(), any(), any());
        assertDoesNotThrow(() -> writer.throwPendingLoss());
    }

    /**
     * Checks that the remote reference of a JSON source is known only while the image of its texture is processed.
     *
     * @throws Exception never happens.
     */
    @Test
    void onTextureDataAvailable_whenJsonSourceHasRemoteReference_isKnownWhileProcessing() throws Exception {
        final var jsonReader = mock(JsonReader.class);
        when(jsonReader.getTextureRemoteUrl()).thenReturn(REMOTE_URL);
        when(jsonReader.getTextureRemoteId()).thenReturn(REMOTE_ID);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);
        doAnswer(invocation -> {
            assertEquals(REMOTE_URL, writer.getSourceRemoteUrl());
            assertEquals(REMOTE_ID, writer.getSourceRemoteId());
            return null;
        }).when(writer).processTextureFile(any(), any());

        assertTrue(jsonListener(writer).onTextureDataAvailable(jsonReader, file, TEXTURE_ID, TEXTURE_WIDTH,
                TEXTURE_HEIGHT));

        verify(writer).processTextureFile(any(), eq(file));
        assertNull(writer.getSourceRemoteUrl());
        assertNull(writer.getSourceRemoteId());
    }

    /**
     * Checks that the remote reference of a texture that has just been written with its image is not written
     * again, but the same id of another writing is.
     *
     * @throws Exception never happens.
     */
    @Test
    void onRemoteTexture_whenImageWasEmbedded_isNotWrittenTwiceUntilNextWriting() throws Exception {
        doReturn(true).when(writer).processRemoteTexture(any(), any(), any());
        final var jsonReader = mock(JsonReader.class);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);
        final var internal = jsonListener(writer);

        internal.onTextureDataAvailable(jsonReader, file, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT);
        internal.onRemoteTexture(jsonReader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL, REMOTE_ID);
        verify(writer, never()).processRemoteTexture(any(), any(), any());

        // a texture written with its image is forgotten after its remote reference, and at the start of a writing
        internal.onRemoteTexture(jsonReader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL, REMOTE_ID);
        verify(writer, times(1)).processRemoteTexture(any(), any(), any());

        internal.onTextureDataAvailable(jsonReader, file, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT);
        writer.runWriting(() -> internal.onRemoteTexture(jsonReader, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT,
                REMOTE_URL, REMOTE_ID));
        verify(writer, times(2)).processRemoteTexture(any(), any(), any());
    }

    /**
     * Checks that a remote texture with a different id than the embedded one is written.
     *
     * @throws Exception never happens.
     */
    @Test
    void onRemoteTexture_whenOtherTextureWasEmbedded_isWritten() throws Exception {
        doReturn(true).when(writer).processRemoteTexture(any(), any(), any());
        final var jsonReader = mock(JsonReader.class);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        when(listener.onTextureDataAvailable(writer, file, TEXTURE_WIDTH, TEXTURE_HEIGHT)).thenReturn(file);
        final var internal = jsonListener(writer);

        internal.onTextureDataAvailable(jsonReader, file, TEXTURE_ID,
                TEXTURE_WIDTH, TEXTURE_HEIGHT);
        internal.onRemoteTexture(jsonReader, TEXTURE_ID + 1, TEXTURE_WIDTH, TEXTURE_HEIGHT, REMOTE_URL, null);

        verify(writer).processRemoteTexture(any(), eq(REMOTE_URL), any());
    }

    /**
     * Checks that a valid texture is processed and the listener is notified.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenValidTexture_processesTexture() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(true);
        when(listener.onValidateTexture(writer, texture)).thenReturn(file);

        assertTrue(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        verify(writer).processTextureFile(texture, file);
        verify(listener).onDidValidateTexture(writer, file);
    }

    /**
     * Checks that a texture is invalid when processing fails.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenProcessingFails_returnsFalse() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(true);
        when(listener.onValidateTexture(writer, texture)).thenReturn(file);
        doThrow(IOException.class).when(writer).processTextureFile(texture, file);

        assertFalse(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));
        verify(listener).onDidValidateTexture(writer, file);
    }

    /**
     * Checks that an invalid texture is not processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenInvalidTexture_returnsFalseWithoutProcessing() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(false);
        when(listener.onValidateTexture(writer, texture)).thenReturn(file);

        assertFalse(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        verify(writer, never()).processTextureFile(any(), any());
        verify(listener, never()).onDidValidateTexture(any(), any());
    }

    /**
     * Checks that a texture without file is valid and is not processed.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenNoFile_returnsTrueWithoutProcessing() throws IOException {
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(true);

        assertTrue(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        verify(writer, never()).processTextureFile(any(), any());
        verify(listener, never()).onDidValidateTexture(any(), any());
    }

    /**
     * Checks that validation is skipped when texture validation is ignored.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenValidationIgnored_returnsTrueWithoutNotifying() throws IOException {
        writer.ignoreTextureValidation = true;
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(false);

        assertTrue(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        verify(listener, never()).onValidateTexture(any(), any());
        verify(writer, never()).processTextureFile(any(), any());
    }

    /**
     * Checks that textures are valid without a listener.
     */
    @Test
    void onValidateTexture_whenNoListener_returnsTrue() {
        final var other = createWriter(reader, stream, null);

        assertTrue(materialListener(other).onValidateTexture(mock(MaterialReader.class), new Texture(TEXTURE_ID)));
    }

    /**
     * Checks that the writer is not strict by default.
     */
    @Test
    void isStrict_whenDefault_returnsFalse() {
        assertFalse(writer.isStrict());
        assertEquals(GeometryWriter.DEFAULT_STRICT, writer.isStrict());
    }

    /**
     * Checks that the strict option can be changed when the writer is not locked.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setStrict_whenNotLocked_setsStrict() throws LockedException {
        writer.setStrict(true);

        assertTrue(writer.isStrict());
    }

    /**
     * Checks that the strict option cannot be changed when the writer is locked.
     */
    @Test
    void setStrict_whenLocked_throwsLockedException() {
        writer.locked = true;

        assertThrows(LockedException.class, () -> writer.setStrict(true));
        assertFalse(writer.isStrict());
    }

    /**
     * Checks that a lost feature is notified once and recorded.
     *
     * @throws LostDataException never happens.
     */
    @Test
    void reportLost_whenRepeated_notifiesOnce() throws LostDataException {
        writer.reportLost(GeometryFeature.NORMALS);
        writer.reportLost(GeometryFeature.NORMALS);

        verify(listener, times(1)).onFeatureLost(writer, GeometryFeature.NORMALS);
        assertEquals(EnumSet.of(GeometryFeature.NORMALS), writer.getLostFeatures());
    }

    /**
     * Checks that a lost feature is recorded without a listener.
     *
     * @throws LostDataException never happens.
     */
    @Test
    void reportLost_whenNoListener_recordsFeature() throws LostDataException {
        final var other = createWriter(reader, stream, null);

        other.reportLost(GeometryFeature.NAMES);

        assertEquals(EnumSet.of(GeometryFeature.NAMES), other.getLostFeatures());
    }

    /**
     * Checks that a strict writer notifies the listener and throws.
     *
     * @throws LockedException never happens.
     */
    @Test
    void reportLost_whenStrict_notifiesAndThrows() throws LockedException {
        writer.setStrict(true);

        final var exception = assertThrows(LostDataException.class, () -> writer.reportLost(GeometryFeature.LINES));

        assertEquals(GeometryFeature.LINES, exception.getFeature());
        verify(listener).onFeatureLost(writer, GeometryFeature.LINES);
        assertEquals(EnumSet.of(GeometryFeature.LINES), writer.getLostFeatures());
    }

    /**
     * Checks that the lost features cannot be modified through the returned set.
     *
     * @throws LostDataException never happens.
     */
    @Test
    void getLostFeatures_whenModified_doesNotChangeWriter() throws LostDataException {
        writer.reportLost(GeometryFeature.POINTS);
        final var features = writer.getLostFeatures();

        assertThrows(UnsupportedOperationException.class, () -> features.add(GeometryFeature.LINES));
        assertEquals(EnumSet.of(GeometryFeature.POINTS), writer.getLostFeatures());
    }

    /**
     * Checks that a recorded loss is not thrown when the writer is not strict.
     *
     * @throws IOException       never happens.
     * @throws LostDataException never happens.
     */
    @Test
    void throwPendingLoss_whenNotStrict_doesNothing() throws IOException, LostDataException {
        writer.recordLost(GeometryFeature.TEXTURES);
        writer.recordLost(GeometryFeature.TEXTURES);

        writer.throwPendingLoss();

        verify(listener, times(1)).onFeatureLost(writer, GeometryFeature.TEXTURES);
        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that the first recorded loss of a strict writer is thrown once.
     *
     * @throws LockedException never happens.
     */
    @Test
    void throwPendingLoss_whenStrictAndRecorded_throwsFirstFeatureOnce() throws LockedException {
        writer.setStrict(true);
        writer.recordLost(GeometryFeature.MATERIALS);
        writer.recordLost(GeometryFeature.TEXTURES);

        final var exception = assertThrows(LostDataException.class, () -> writer.throwPendingLoss());

        assertEquals(GeometryFeature.MATERIALS, exception.getFeature());
        assertDoesNotThrow(() -> writer.throwPendingLoss());
    }

    /**
     * Checks that the life cycle notifies and unlocks in order.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenOperationSucceeds_notifiesAndUnlocks() throws Exception {
        final var ran = new AtomicInteger();

        writer.runWriting(() -> {
            assertTrue(writer.isLocked());
            ran.incrementAndGet();
        });

        assertEquals(1, ran.get());
        assertFalse(writer.isLocked());
        final var order = org.mockito.Mockito.inOrder(listener, reader);
        order.verify(listener).onWriteStart(writer);
        order.verify(reader).setListener(writer.getInternalListeners());
        order.verify(listener).onWriteEnd(writer);
        order.verify(reader).abandonReading();
    }

    /**
     * Checks that texture validation is not ignored at the start of each writing.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenIgnoringTextures_resetsFlag() throws Exception {
        writer.ignoreTextureValidation = true;

        writer.runWriting(() -> assertFalse(writer.ignoreTextureValidation));
    }

    /**
     * Checks that cameras of a structure-from-motion source are reported as lost once for each writing.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenSourceHasCameras_reportsCamerasLostOnce() throws Exception {
        final var sfm = sfmReaderWithCameras(List.of(camera()));
        final var sfmWriter = createWriter(sfm, stream, listener);

        sfmWriter.runWriting(() -> {
        });
        sfmWriter.runWriting(() -> {
        });

        verify(listener, times(2)).onFeatureLost(sfmWriter, GeometryFeature.CAMERAS);
        assertEquals(EnumSet.of(GeometryFeature.CAMERAS), sfmWriter.getLostFeatures());
    }

    /**
     * Checks that cameras are not reported as lost when the writer holds them.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenWriterHoldsCameras_doesNotReportCameras() throws Exception {
        final var sfm = sfmReaderWithCameras(List.of(camera()));
        final var sfmWriter = createWriter(sfm, stream, listener);
        doReturn(true).when(sfmWriter).holdsCameras();

        sfmWriter.runWriting(() -> {
        });

        verify(listener, never()).onFeatureLost(any(), any());
        assertTrue(sfmWriter.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a structure-from-motion source whose cameras cannot be read (e.g. a COLMAP model that only has its
     * points) is written without reporting cameras.
     *
     * @param failure exception thrown when the cameras are read.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(classes = {IOException.class, GeometryDataException.class})
    void runWriting_whenCamerasCannotBeRead_writesWithoutReportingCameras(final Class<? extends Exception> failure)
            throws Exception {
        final var sfm = mock(SfMReader.class);
        doThrow(failure).when(sfm).getCameras();
        final var sfmWriter = createWriter(sfm, stream, listener);
        final var operation = mock(GeometryWriter.WritingOperation.class);

        sfmWriter.runWriting(operation);

        verify(operation).run();
        verify(listener, never()).onFeatureLost(any(), any());
        assertTrue(sfmWriter.getLostFeatures().isEmpty());
        assertFalse(sfmWriter.isLocked());
    }

    /**
     * Checks that a structure-from-motion source without cameras does not report them as lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenSourceHasNoCameras_doesNotReportCameras() throws Exception {
        final var sfm = sfmReaderWithCameras(List.of());
        final var sfmWriter = createWriter(sfm, stream, listener);

        sfmWriter.runWriting(() -> {
        });

        verify(listener, never()).onFeatureLost(any(), any());
    }

    /**
     * Checks that a plain reader does not report cameras as lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenSourceIsPlainReader_doesNotReportCameras() throws Exception {
        writer.runWriting(() -> {
        });

        verify(listener, never()).onFeatureLost(any(), any());
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a strict writer fails when the source has cameras that cannot be kept.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenStrictAndSourceHasCameras_throwsLostDataException() throws Exception {
        final var sfm = sfmReaderWithCameras(List.of(camera()));
        final var sfmWriter = createWriter(sfm, stream, listener);
        sfmWriter.setStrict(true);

        assertThrows(LostDataException.class, () -> sfmWriter.runWriting(() -> {
        }));

        verify(listener).onFeatureLost(sfmWriter, GeometryFeature.CAMERAS);
        assertFalse(sfmWriter.isLocked());
    }

    /**
     * Checks that a writer without reader is not ready.
     */
    @Test
    void runWriting_whenNotReady_throwsNotReadyException() {
        final var other = createWriter(null, stream, listener);

        assertThrows(NotReadyException.class, () -> other.runWriting(() -> { }));
        verifyNoInteractions(listener);
    }

    /**
     * Checks that a locked writer cannot run.
     */
    @Test
    void runWriting_whenLocked_throwsLockedException() {
        writer.locked = true;

        assertThrows(LockedException.class, () -> writer.runWriting(() -> { }));
        assertTrue(writer.isLocked());
    }

    /**
     * Checks that the reader is not abandoned when it could not be used.
     *
     * @throws LockedException never happens.
     */
    @Test
    void runWriting_whenReaderLocked_doesNotAbandonReader() throws LockedException {
        doThrow(LockedException.class).when(reader).setListener(any());

        assertThrows(GeometryDataException.class, () -> writer.runWriting(() -> { }));

        verify(reader, never()).abandonReading();
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that unexpected exceptions are wrapped.
     */
    @Test
    void runWriting_whenUnexpectedException_throwsGeometryDataException() {
        final var exception = assertThrows(GeometryDataException.class, () -> writer.runWriting(() -> {
            throw new IllegalStateException();
        }));

        assertInstanceOf(IllegalStateException.class, exception.getCause());
        verify(reader).abandonReading();
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that I/O errors are thrown as they are.
     */
    @Test
    void runWriting_whenIOException_throwsIOException() {
        assertThrows(IOException.class, () -> writer.runWriting(() -> {
            throw new IOException();
        }));
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a loss recorded while reading is thrown after the operation and everything is unlocked.
     *
     * @throws LockedException never happens.
     */
    @Test
    void runWriting_whenStrictAndPendingLoss_throwsAndUnlocks() throws LockedException {
        writer.setStrict(true);

        final var exception = assertThrows(LostDataException.class,
                () -> writer.runWriting(() -> writer.recordLost(GeometryFeature.MATERIALS)));

        assertEquals(GeometryFeature.MATERIALS, exception.getFeature());
        verify(listener, never()).onWriteEnd(any());
        verify(reader).abandonReading();
        assertFalse(writer.isLocked());
        assertEquals(EnumSet.of(GeometryFeature.MATERIALS), writer.getLostFeatures());
    }

    /**
     * Checks that a strict loss thrown by the operation unlocks reader and writer.
     *
     * @throws LockedException never happens.
     */
    @Test
    void runWriting_whenStrictAndReportedLoss_unlocksReaderAndWriter() throws LockedException {
        writer.setStrict(true);

        assertThrows(LostDataException.class, () -> writer.runWriting(() -> writer.reportLost(GeometryFeature.NAMES)));

        verify(reader).abandonReading();
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that the lost features are cleared by the next writing, and a stale pending loss is dropped.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenRepeated_clearsLostFeatures() throws Exception {
        writer.runWriting(() -> writer.reportLost(GeometryFeature.NAMES));
        assertEquals(EnumSet.of(GeometryFeature.NAMES), writer.getLostFeatures());

        writer.runWriting(() -> { });

        assertTrue(writer.getLostFeatures().isEmpty());
        writer.runWriting(() -> writer.reportLost(GeometryFeature.NAMES));
        verify(listener, times(2)).onFeatureLost(writer, GeometryFeature.NAMES);
    }

    /**
     * Checks that a file that is not the one read by the reader is detected.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void isReaderFile_whenReaderWithoutFile_returnsFalse() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(file.toPath());

        assertFalse(writer.isReaderFile(file));
    }

    /**
     * Checks that the file read by the reader is detected.
     *
     * @throws Exception if the file cannot be created.
     */
    @Test
    void isReaderFile_whenSameFile_returnsTrue() throws Exception {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(file.toPath());
        final var source = mock(GeometryReader.class);
        source.file = file;
        final var other = createWriter(source, stream, listener);

        assertTrue(other.isReaderFile(file));
        assertFalse(other.isReaderFile(new File(tempDir, CONVERTED_FILE_NAME)));
    }

    /**
     * Checks that by default there are no material reader, texture file nor texture names.
     */
    @Test
    void defaultHooks_whenNotOverridden_keepCurrentBehaviour() {
        assertNull(writer.defaultMaterialReader(mock(OBJReader.class), MATERIAL_PATH));
        assertNull(writer.defaultTextureFile(new Texture(TEXTURE_ID)));
        assertFalse(writer.keepsTextureNames());
    }

    /**
     * Checks that materials are recorded as lost when no material reader is created.
     */
    @Test
    void onMaterialReaderRequested_whenNoMaterialReader_recordsMaterials() {
        objListener(writer).onMaterialReaderRequested(mock(OBJReader.class), MATERIAL_PATH);

        assertEquals(EnumSet.of(GeometryFeature.MATERIALS), writer.getLostFeatures());
        verify(listener).onFeatureLost(writer, GeometryFeature.MATERIALS);
    }

    /**
     * Checks that materials are not lost when a material reader is created.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void onMaterialReaderRequested_whenMaterialReader_doesNotRecordMaterials() throws IOException {
        final var file = new File(tempDir, MATERIAL_FILE_NAME);
        Files.createFile(file.toPath());
        when(listener.onMaterialFileRequested(writer, MATERIAL_PATH)).thenReturn(file);

        assertNotNull(objListener(writer).onMaterialReaderRequested(mock(OBJReader.class), MATERIAL_PATH));

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that the default material reader is used without listener.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void onMaterialReaderRequested_whenNoListener_usesDefaultMaterialReader() throws IOException {
        final var file = new File(tempDir, MATERIAL_FILE_NAME);
        Files.createFile(file.toPath());
        final var other = createWriter(reader, stream, null);
        final var sourceReader = mock(OBJReader.class);
        final var materialReader = new OBJMaterialReader(file);
        doReturn(materialReader).when(other).defaultMaterialReader(sourceReader, MATERIAL_PATH);

        assertSame(materialReader, objListener(other).onMaterialReaderRequested(sourceReader, MATERIAL_PATH));

        assertTrue(other.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a texture without image is recorded as lost.
     */
    @Test
    void onValidateTexture_whenNoImage_recordsTextures() {
        materialListener(writer).onValidateTexture(mock(MaterialReader.class), new Texture(TEXTURE_ID));

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that a texture without image is not lost when the output keeps texture names.
     */
    @Test
    void onValidateTexture_whenNoImageAndNamesKept_doesNotRecordTextures() {
        doReturn(true).when(writer).keepsTextureNames();
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(true);

        assertTrue(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a texture is lost when the image is processed successfully only if it is provided.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenImageProvided_doesNotRecordTextures() throws IOException {
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(true);
        when(listener.onValidateTexture(writer, texture)).thenReturn(file);

        assertTrue(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a rejected texture is lost even if texture names are kept.
     */
    @Test
    void onValidateTexture_whenInvalidAndNamesKept_recordsTextures() {
        doReturn(true).when(writer).keepsTextureNames();
        final var texture = new Texture(TEXTURE_ID);
        texture.setValid(false);
        when(listener.onValidateTexture(writer, texture)).thenReturn(new File(tempDir, TEXTURE_FILE_NAME));

        assertFalse(materialListener(writer).onValidateTexture(mock(MaterialReader.class), texture));

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that the default texture file is processed without listener.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenNoListenerAndDefaultFile_processesDefaultFile() throws IOException {
        final var other = createWriter(reader, stream, null);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var texture = new Texture(TEXTURE_ID);
        doReturn(file).when(other).defaultTextureFile(texture);

        assertTrue(materialListener(other).onValidateTexture(mock(MaterialReader.class), texture));

        verify(other).processTextureFile(texture, file);
        assertTrue(other.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a failure processing the default file leaves the texture lost.
     *
     * @throws IOException never happens.
     */
    @Test
    void onValidateTexture_whenDefaultFileFails_returnsFalseAndRecordsTextures() throws IOException {
        final var other = createWriter(reader, stream, null);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        final var texture = new Texture(TEXTURE_ID);
        doReturn(file).when(other).defaultTextureFile(texture);
        doThrow(IOException.class).when(other).processTextureFile(texture, file);

        assertFalse(materialListener(other).onValidateTexture(mock(MaterialReader.class), texture));

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), other.getLostFeatures());
    }

    /**
     * Checks that PLY textures without image are removed and recorded as lost.
     *
     * @throws IOException never happens.
     */
    @Test
    void writeDeclaredTextures_whenNoImage_removesTextureAndRecordsLoss() throws IOException {
        final var material = plyMaterial();
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        final var other = createWriter(plyReader, stream, listener);

        other.writeDeclaredTextures();

        assertNull(material.getDiffuseTextureMap());
        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), other.getLostFeatures());
    }

    /**
     * Checks that PLY textures without image are kept when texture names are kept.
     *
     * @throws IOException never happens.
     */
    @Test
    void writeDeclaredTextures_whenNoImageAndNamesKept_keepsTexture() throws IOException {
        final var material = plyMaterial();
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        final var other = createWriter(plyReader, stream, listener);
        doReturn(true).when(other).keepsTextureNames();

        other.writeDeclaredTextures();

        assertNotNull(material.getDiffuseTextureMap());
        assertTrue(other.getLostFeatures().isEmpty());
    }

    /**
     * Checks that PLY textures rejected by the listener are removed even if texture names are kept.
     *
     * @throws IOException never happens.
     */
    @Test
    void writeDeclaredTextures_whenRejectedAndNamesKept_removesTexture() throws IOException {
        final var material = plyMaterial();
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        when(listener.onValidateTexture(any(), any())).thenReturn(new File(tempDir, TEXTURE_FILE_NAME));
        final var other = createWriter(plyReader, stream, listener);
        doReturn(true).when(other).keepsTextureNames();

        other.writeDeclaredTextures();

        assertNull(material.getDiffuseTextureMap());
        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), other.getLostFeatures());
    }

    /**
     * Checks that PLY textures with an existing image are written and kept.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void writeDeclaredTextures_whenImageExists_processesTexture() throws IOException {
        final var material = plyMaterial();
        final var texture = material.getDiffuseTextureMap();
        texture.setValid(true);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(file.toPath());
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        when(listener.onValidateTexture(any(), any())).thenReturn(file);
        final var other = createWriter(plyReader, stream, listener);

        other.writeDeclaredTextures();

        verify(other).processTextureFile(texture, file);
        verify(listener).onDidValidateTexture(other, file);
        assertSame(texture, material.getDiffuseTextureMap());
        assertTrue(other.getLostFeatures().isEmpty());
    }

    /**
     * Checks that the default texture file is used for PLY textures without listener.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void writeDeclaredTextures_whenNoListenerAndDefaultFile_processesTexture() throws IOException {
        final var material = plyMaterial();
        final var texture = material.getDiffuseTextureMap();
        texture.setValid(true);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(file.toPath());
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        final var other = createWriter(plyReader, stream, null);
        doReturn(file).when(other).defaultTextureFile(texture);

        other.writeDeclaredTextures();

        verify(other).processTextureFile(texture, file);
        assertSame(texture, material.getDiffuseTextureMap());
    }

    /**
     * Checks that a missing image file removes the texture.
     *
     * @throws IOException never happens.
     */
    @Test
    void writeDeclaredTextures_whenImageFileMissing_removesTexture() throws IOException {
        final var material = plyMaterial();
        material.getDiffuseTextureMap().setValid(true);
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        when(listener.onValidateTexture(any(), any())).thenReturn(new File(tempDir, MISSING_FILE_NAME));
        final var other = createWriter(plyReader, stream, listener);

        other.writeDeclaredTextures();

        assertNull(material.getDiffuseTextureMap());
        verify(other, never()).processTextureFile(any(), any());
    }

    /**
     * Checks that texture validation can be ignored for PLY textures.
     *
     * @throws IOException never happens.
     */
    @Test
    void writeDeclaredTextures_whenValidationIgnored_removesTexture() throws IOException {
        final var material = plyMaterial();
        final var plyReader = mock(PLYReader.class);
        when(plyReader.getTextureMaterials()).thenReturn(List.of(material));
        final var other = createWriter(plyReader, stream, listener);
        other.ignoreTextureValidation = true;

        other.writeDeclaredTextures();

        assertNull(material.getDiffuseTextureMap());
        verify(listener, never()).onValidateTexture(any(), any());
    }

    /**
     * Checks that a 3DS texture provided by the listener is written and kept.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void writeDeclaredTextures_whenThreeDSImageProvided_processesTexture() throws IOException {
        final var material = plyMaterial();
        final var texture = material.getDiffuseTextureMap();
        texture.setValid(true);
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(file.toPath());
        final var threeDSReader = mock(ThreeDSReader.class);
        when(threeDSReader.getTextureMaterials()).thenReturn(List.of(material));
        when(listener.onValidateTexture(any(), any())).thenReturn(file);
        final var other = createWriter(threeDSReader, stream, listener);

        other.writeDeclaredTextures();

        verify(other).processTextureFile(texture, file);
        assertSame(texture, material.getDiffuseTextureMap());
        assertTrue(other.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a 3DS texture rejected by the listener is removed and recorded as lost.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void writeDeclaredTextures_whenThreeDSTextureRejected_removesTextureAndRecordsLoss() throws IOException {
        final var material = plyMaterial();
        final var file = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(file.toPath());
        final var threeDSReader = mock(ThreeDSReader.class);
        when(threeDSReader.getTextureMaterials()).thenReturn(List.of(material));
        when(listener.onValidateTexture(any(), any())).thenReturn(file);
        final var other = createWriter(threeDSReader, stream, listener);

        other.writeDeclaredTextures();

        assertNull(material.getDiffuseTextureMap());
        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), other.getLostFeatures());
    }

    /**
     * Checks that a 3DS texture is found by default next to the source with a different case.
     *
     * @throws IOException if the file cannot be created.
     */
    @Test
    void writeDeclaredTextures_whenThreeDSImageWithOtherCase_processesTexture() throws IOException {
        final var image = new File(tempDir, TEXTURE_FILE_NAME);
        Files.createFile(image.toPath());
        final var source = new File(tempDir, "mesh.3ds");
        Files.createFile(source.toPath());
        final var texture = new Texture(TEXTURE_FILE_NAME.toUpperCase(Locale.ROOT), TEXTURE_ID);
        texture.setValid(true);
        final var material = new Material();
        material.setDiffuseTextureMap(texture);
        try (var threeDSReader = new ThreeDSReader(source) {
            @Override
            List<Material> getTextureMaterials() {
                return List.of(material);
            }
        }) {
            final var other = createWriter(threeDSReader, stream, null);
            doAnswer(invocation -> other.findSourceImage(invocation.getArgument(0)))
                    .when(other).defaultTextureFile(any());

            other.writeDeclaredTextures();

            verify(other).processTextureFile(eq(texture), any(File.class));
            assertSame(texture, material.getDiffuseTextureMap());
            assertTrue(other.getLostFeatures().isEmpty());
        }
    }

    /**
     * Checks that there is no simplifier by default.
     */
    @Test
    void getSimplifier_whenDefault_returnsNull() {
        assertNull(writer.getSimplifier());
    }

    /**
     * Checks that a simplifier can be set and removed.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setSimplifier_whenNullAfterSimplifier_removesIt() throws LockedException {
        final var simplifier = SimplifierTestData.simplifier();

        writer.setSimplifier(simplifier);
        assertSame(simplifier, writer.getSimplifier());

        writer.setSimplifier(null);
        assertNull(writer.getSimplifier());
    }

    /**
     * Checks that a simplifier without stop condition is rejected.
     */
    @Test
    void setSimplifier_whenNoStopCondition_throwsIllegalArgumentException() {
        final var simplifier = new ChunkSimplifier();

        assertThrows(IllegalArgumentException.class, () -> writer.setSimplifier(simplifier));
        assertNull(writer.getSimplifier());
    }

    /**
     * Checks that the simplifier cannot be changed while writing.
     */
    @Test
    void setSimplifier_whenLocked_throwsLockedException() {
        writer.locked = true;

        assertThrows(LockedException.class, () -> writer.setSimplifier(SimplifierTestData.simplifier()));
        assertNull(writer.getSimplifier());
    }

    /**
     * Checks that without a simplifier the iterator of the reader is returned as it is.
     *
     * @throws Exception never happens.
     */
    @Test
    void readChunks_whenNoSimplifier_returnsIteratorOfReader() throws Exception {
        final var iterator = mock(DataChunkIterator.class);
        when(reader.read()).thenReturn(iterator);

        assertSame(iterator, writer.readChunks());
    }

    /**
     * Checks that with a simplifier the chunks of the reader are simplified.
     *
     * @throws Exception never happens.
     */
    @Test
    void readChunks_whenSimplifier_returnsSimplifyingIterator() throws Exception {
        writer.setSimplifier(SimplifierTestData.simplifier());

        assertInstanceOf(SimplifyingChunkIterator.class, writer.readChunks());
    }

    /**
     * Checks that there is no scene by default.
     */
    @Test
    void getScene_whenDefault_returnsNull() {
        assertNull(writer.getScene());
    }

    /**
     * Checks that a scene can be set and removed.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setScene_whenNotLocked_setsAndRemovesScene() throws LockedException {
        final var scene = new Scene.Builder().build();

        writer.setScene(scene);
        assertSame(scene, writer.getScene());

        writer.setScene(null);
        assertNull(writer.getScene());
    }

    /**
     * Checks that the scene cannot be changed from a listener while writing.
     *
     * @throws Exception never happens.
     */
    @Test
    void setScene_whenCalledFromListenerWhileWriting_throwsLockedException() throws Exception {
        final var scene = new Scene.Builder().build();
        doAnswer(invocation -> {
            assertThrows(LockedException.class, () -> writer.setScene(scene));
            return null;
        }).when(listener).onWriteStart(writer);

        writer.runWriting(() -> { });

        verify(listener).onWriteStart(writer);
        assertNull(writer.getScene());
    }

    /**
     * Checks that a writer that cannot store scenes writes the same bytes with and without one.
     *
     * @throws Exception never happens.
     */
    @Test
    void setScene_whenWriterDoesNotStoreScenes_writesSameBytes() throws Exception {
        final var source = new File(tempDir, SCENE_SOURCE_FILE_NAME);
        Files.writeString(source.toPath(), "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n");
        final var builder = new Scene.Builder();
        builder.addNode(SCENE_NODE_NAME, -1, NodeTransform.IDENTITY);
        builder.addMaterial(new Material());

        final var expected = writeAsObj(source, null);
        final var result = writeAsObj(source, builder.build());

        assertTrue(expected.length > 0);
        assertArrayEquals(expected, result);
    }

    /**
     * Checks that a writer that cannot hold a scene reports everything that the scene has before the operation.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenSceneNotHeld_reportsSceneFeaturesBeforeOperation() throws Exception {
        writer.setScene(SceneSamples.scene());
        final var before = new AtomicReference<Set<GeometryFeature>>();

        writer.runWriting(() -> before.set(writer.getLostFeatures()));

        assertEquals(SAMPLE_SCENE_FEATURES, before.get());
        assertEquals(SAMPLE_SCENE_FEATURES, writer.getLostFeatures());
        for (final var feature : SAMPLE_SCENE_FEATURES) {
            verify(listener).onFeatureLost(writer, feature);
        }
    }

    /**
     * Checks that only the kinds of elements that the scene has are reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenSceneOnlyHasNodes_reportsHierarchyOnly() throws Exception {
        writer.setScene(translatedScene());

        writer.runWriting(() -> { });

        assertEquals(EnumSet.of(GeometryFeature.SCENE_HIERARCHY), writer.getLostFeatures());
    }

    /**
     * Checks that an empty scene loses nothing.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenEmptyScene_reportsNothing() throws Exception {
        writer.setScene(new Scene.Builder().build());

        writer.runWriting(() -> { });

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that nothing is reported without a scene.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenNoScene_reportsNothing() throws Exception {
        writer.runWriting(() -> { });

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a writer that holds scenes reports nothing.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenSceneHeld_reportsNothing() throws Exception {
        doReturn(true).when(writer).holdsScene();
        writer.setScene(SceneSamples.scene());

        writer.runWriting(() -> { });

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a strict writer fails before the operation that writes.
     *
     * @throws Exception never happens.
     */
    @Test
    void runWriting_whenStrictAndSceneNotHeld_throwsBeforeOperation() throws Exception {
        writer.setStrict(true);
        writer.setScene(SceneSamples.scene());
        final var operation = mock(GeometryWriter.WritingOperation.class);

        assertThrows(LostDataException.class, () -> writer.runWriting(operation));
        verifyNoInteractions(operation);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that by default scenes are not held.
     */
    @Test
    void holdsScene_whenNotOverridden_returnsFalse() {
        assertFalse(writer.holdsScene());
    }

    /**
     * Checks that without a scene the iterator is not wrapped.
     *
     * @throws Exception never happens.
     */
    @Test
    void restPose_whenNoScene_returnsSameIterator() throws Exception {
        final var iterator = mock(DataChunkIterator.class);

        assertSame(iterator, writer.restPose(iterator));
    }

    /**
     * Checks that a writer that holds the scene receives the chunks as they are.
     *
     * @throws Exception never happens.
     */
    @Test
    void restPose_whenSceneHeld_returnsSameIterator() throws Exception {
        doReturn(true).when(writer).holdsScene();
        writer.setScene(translatedScene());
        final var iterator = mock(DataChunkIterator.class);

        assertSame(iterator, writer.restPose(iterator));
    }

    /**
     * Checks that with a scene that is not held the chunks are given in their rest pose.
     *
     * @throws Exception never happens.
     */
    @Test
    void readChunks_whenSceneNotHeld_returnsRestPoseIterator() throws Exception {
        when(reader.read()).thenReturn(mock(DataChunkIterator.class));
        writer.setScene(translatedScene());

        assertInstanceOf(RestPoseChunkIterator.class, writer.readChunks());
    }

    /**
     * Checks that chunks are placed in the rest pose before they are simplified.
     *
     * @throws Exception never happens.
     */
    @Test
    void readChunks_whenSceneAndSimplifier_simplifiesPlacedChunks() throws Exception {
        final var scene = translatedScene();
        final var chunk = SimplifierTestData.grid(0.0f);
        chunk.setNode(scene.getNode(0));
        final var source = SimplifierTestData.reader(chunk);
        final var sceneWriter = createWriter(source, stream, listener);
        sceneWriter.setScene(scene);
        sceneWriter.setSimplifier(SimplifierTestData.simplifier());

        final var iterator = sceneWriter.readChunks();
        final var result = iterator.next();

        assertInstanceOf(SimplifyingChunkIterator.class, iterator);
        assertTrue(result.getIndicesData().length < chunk.getIndicesData().length);
        assertNull(result.getNode());
        // the homogeneous matrix may have been normalised
        final var matrix = result.getTransform().asMatrix();
        assertEquals(NODE_TRANSLATION, matrix.getElementAt(0, HOMOGENEOUS_LAST)
                / matrix.getElementAt(HOMOGENEOUS_LAST, HOMOGENEOUS_LAST), TRANSLATION_TOLERANCE);
    }

    /**
     * Checks that the vertex animation of a chunk is reported once when there is a scene.
     *
     * @throws Exception if something fails.
     */
    @Test
    void reportLostVertexAnimation_whenSceneAndAnimatedChunks_reportsOnce() throws Exception {
        final var animation = VertexAnimationSamples.animation();
        final var chunk = VertexAnimationSamples.bind(VertexAnimationSamples.triangle(), animation);
        final var objWriter = new OBJWriter(mock(GeometryReader.class), new ByteArrayOutputStream());
        final var writerListener = mock(GeometryWriterListener.class);
        objWriter.setListener(writerListener);
        objWriter.setScene(new Scene.Builder().build());

        objWriter.reportLostVertexAnimation(chunk);
        objWriter.reportLostVertexAnimation(chunk);

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_ANIMATIONS), objWriter.getLostFeatures());
        verify(writerListener).onFeatureLost(objWriter, GeometryFeature.VERTEX_ANIMATIONS);
    }

    /**
     * Checks that nothing is reported without scene or for a chunk without vertex animation.
     *
     * @throws Exception if something fails.
     */
    @Test
    void reportLostVertexAnimation_whenNoSceneOrNoAnimation_reportsNothing() throws Exception {
        final var animated = VertexAnimationSamples.bind(VertexAnimationSamples.triangle(),
                VertexAnimationSamples.animation());
        final var objWriter = new OBJWriter(mock(GeometryReader.class), new ByteArrayOutputStream());

        objWriter.reportLostVertexAnimation(animated);
        objWriter.setScene(new Scene.Builder().build());
        objWriter.reportLostVertexAnimation(VertexAnimationSamples.triangle());

        assertTrue(objWriter.getLostFeatures().isEmpty());
    }

    /**
     * Checks that the scene that the reader builds while writing is closed when a scene was set, and that neither the
     * scene that was set nor the one that the reader had before are.
     *
     * @throws Exception if something fails.
     */
    @Test
    void runWriting_whenSceneIsSetAndReaderBuildsAnother_closesOnlyTheBuiltOne() throws Exception {
        final var setFrames = frames();
        final var previousFrames = frames();
        final var builtFrames = frames();
        final var previous = sceneOf(previousFrames);
        final var built = sceneOf(builtFrames);
        final var sourceReader = animatableReader(previous);
        final var objWriter = new OBJWriter(sourceReader, new ByteArrayOutputStream());
        objWriter.setScene(sceneOf(setFrames));

        objWriter.runWriting(() -> when(((AnimatableReader) sourceReader).getScene()).thenReturn(built));

        verify(builtFrames).close();
        verify(setFrames, never()).close();
        verify(previousFrames, never()).close();
    }

    /**
     * Checks that the scene of the reader is not closed when writing did not build another one, also if writing fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void runWriting_whenReaderKeepsItsScene_doesNotCloseIt() throws Exception {
        final var previousFrames = frames();
        final var sourceReader = animatableReader(sceneOf(previousFrames));
        final var objWriter = new OBJWriter(sourceReader, new ByteArrayOutputStream());
        objWriter.setScene(new Scene.Builder().build());

        assertThrows(IOException.class, () -> objWriter.runWriting(() -> {
            throw new IOException();
        }));

        verify(previousFrames, never()).close();
    }

    /**
     * Checks that the scene that the reader builds while writing is kept open without a scene set, as it is the only
     * one that the application can get.
     *
     * @throws Exception if something fails.
     */
    @Test
    void runWriting_whenNoSceneIsSet_doesNotCloseSceneOfReader() throws Exception {
        final var builtFrames = frames();
        final var built = sceneOf(builtFrames);
        final var sourceReader = animatableReader(null);
        final var objWriter = new OBJWriter(sourceReader, new ByteArrayOutputStream());

        objWriter.runWriting(() -> when(((AnimatableReader) sourceReader).getScene()).thenReturn(built));

        verify(builtFrames, never()).close();
    }

    /**
     * Checks that a failure when closing the scene that the reader built does not make writing fail.
     *
     * @throws Exception if something fails.
     */
    @Test
    void runWriting_whenClosingBuiltSceneFails_ignoresIt() throws Exception {
        final var builtFrames = frames();
        doThrow(new IllegalStateException()).when(builtFrames).close();
        final var built = sceneOf(builtFrames);
        final var sourceReader = animatableReader(null);
        final var objWriter = new OBJWriter(sourceReader, new ByteArrayOutputStream());
        objWriter.setScene(new Scene.Builder().build());

        assertDoesNotThrow(() -> objWriter.runWriting(
                () -> when(((AnimatableReader) sourceReader).getScene()).thenReturn(built)));

        verify(builtFrames).close();
        assertFalse(objWriter.isLocked());
    }

    /**
     * Creates frames of one frame whose closing can be verified.
     *
     * @return mocked frames.
     */
    private static VertexFrames frames() {
        final var result = mock(VertexFrames.class);
        when(result.getFrameCount()).thenReturn(1);
        return result;
    }

    /**
     * Creates a scene with a vertex animation of some frames.
     *
     * @param frames frames of the positions.
     * @return a new scene.
     */
    private static Scene sceneOf(final VertexFrames frames) {
        final var builder = new Scene.Builder();
        builder.addVertexAnimation(new VertexAnimation(null, new double[]{0.0}, frames, null, null));
        return builder.build();
    }

    /**
     * Creates a mocked reader that is animatable and has a scene.
     *
     * @param scene scene of the reader, or null.
     * @return the reader.
     */
    private static GeometryReader animatableReader(final Scene scene) {
        final var result = mock(GeometryReader.class, withSettings().extraInterfaces(AnimatableReader.class));
        when(((AnimatableReader) result).getScene()).thenReturn(scene);
        return result;
    }

    /**
     * Creates a material with a diffuse texture.
     *
     * @return new material.
     */
    private static Material plyMaterial() {
        final var material = new Material();
        material.setDiffuseTextureMap(new Texture(TEXTURE_ID));
        return material;
    }

    /**
     * Gets the OBJ reader listener of a writer.
     *
     * @param target writer.
     * @return OBJ reader listener.
     */
    private static OBJReaderListener objListener(final GeometryWriter target) {
        return assertInstanceOf(OBJReaderListener.class, target.getInternalListeners());
    }

    /**
     * Gets the binary reader listener of a writer.
     *
     * @param target writer.
     * @return binary reader listener.
     */
    private static BinaryReaderListener binaryListener(final GeometryWriter target) {
        return assertInstanceOf(BinaryReaderListener.class, target.getInternalListeners());
    }

    /**
     * Gets the JSON reader listener of a writer.
     *
     * @param target writer.
     * @return JSON reader listener.
     */
    private static JsonReaderListener jsonListener(final GeometryWriter target) {
        return assertInstanceOf(JsonReaderListener.class, target.getInternalListeners());
    }

    /**
     * Gets the glTF reader listener of a writer.
     *
     * @param target writer.
     * @return glTF reader listener.
     */
    private static GLTFReaderListener gltfListener(final GeometryWriter target) {
        return assertInstanceOf(GLTFReaderListener.class, target.getInternalListeners());
    }

    /**
     * Gets the 3MF reader listener of a writer.
     *
     * @param target writer.
     * @return 3MF reader listener.
     */
    private static ThreeMFReaderListener threeMFListener(final GeometryWriter target) {
        return assertInstanceOf(ThreeMFReaderListener.class, target.getInternalListeners());
    }

    /**
     * Gets the USDZ reader listener of a writer.
     *
     * @param target writer.
     * @return USDZ reader listener.
     */
    private static USDZReaderListener usdzListener(final GeometryWriter target) {
        return assertInstanceOf(USDZReaderListener.class, target.getInternalListeners());
    }

    /**
     * Gets the material reader listener of a writer.
     *
     * @param target writer.
     * @return material reader listener.
     */
    private static MaterialReaderListener materialListener(final GeometryWriter target) {
        return assertInstanceOf(MaterialReaderListener.class, target.getInternalListeners());
    }

    /**
     * Creates a camera.
     *
     * @return a camera without intrinsics.
     */
    private static SfMCamera camera() {
        return new SfMCamera(CAMERA_ID, "PINHOLE", 0, 0, null, null, new double[0]);
    }

    /**
     * Creates a mocked structure-from-motion reader that returns the cameras.
     *
     * @param cameras cameras to be returned.
     * @return mocked reader.
     * @throws Exception never happens.
     */
    private static SfMReader sfmReaderWithCameras(final List<SfMCamera> cameras) throws Exception {
        final var result = mock(SfMReader.class);
        doReturn(cameras).when(result).getCameras();
        return result;
    }

    /**
     * Creates a mocked writer that executes the concrete methods of the abstract class.
     *
     * @param source         reader to be used.
     * @param target         stream to be used.
     * @param writerListener listener to be used.
     * @return mocked writer.
     */
    private static GeometryWriter createWriter(final GeometryReader source, final OutputStream target,
                                       final GeometryWriterListener writerListener) {
        return mock(GeometryWriter.class, withSettings().useConstructor(source, target, writerListener)
                .defaultAnswer(CALLS_REAL_METHODS));
    }
    /**
     * Creates a scene with one translated node.
     *
     * @return a new scene.
     */
    private static Scene translatedScene() {
        final var builder = new Scene.Builder();
        builder.addNode(SCENE_NODE_NAME, Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{NODE_TRANSLATION, 0.0, 0.0}, null, null));
        return builder.build();
    }

    /**
     * Writes an OBJ file into OBJ format.
     *
     * @param source file to be read.
     * @param scene  scene set to the writer, or null to set none.
     * @return written bytes.
     * @throws Exception never happens.
     */
    private static byte[] writeAsObj(final File source, final Scene scene) throws Exception {
        final var result = new ByteArrayOutputStream();
        try (final var objReader = new OBJReader(source)) {
            final var objWriter = new OBJWriter(objReader, result);
            objWriter.setScene(scene);
            objWriter.write();
        }
        return result.toByteArray();
    }
}
