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

import com.irurueta.geometry.io.internal.core.GeometryFormatDetector;
import com.irurueta.geometry.io.internal.gltf.GLTFFormat;
import com.irurueta.geometry.io.internal.json.JsonParser;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link GLTFWriter} and {@link GLTFWriterListener}.
 */
class GLTFWriterTest {

    /**
     * Vertical field of view, aspect ratio, near and far of a camera.
     */
    private static final double[] CAMERA_VALUES = {0.8, 1.5, 0.1, 100.0};

    /**
     * Values of the factors of a material.
     */
    private static final float[] FACTORS = {0.5f, 0.25f, 0.75f, 0.125f};

    /**
     * Duration of the animation of the scene that glTF holds exactly.
     */
    private static final double EXACT_DURATION = 2.0;

    /**
     * Number of keyframes of an animation that exceeds the limit of a GLB.
     */
    private static final int LONG_KEYFRAMES = 10_000;

    /**
     * Times at which the sample scene is compared.
     */
    private static final double[] COMPARED_TIMES = {0.0, 0.2, 0.5, 0.9, 1.3, 1.5, 2.5};

    /**
     * Tolerance of the values of the sample scene, which has resampled channels.
     */
    private static final float COMPARED_TOLERANCE = 2e-3f;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of values of a colour with alpha.
     */
    private static final int RGBA_LENGTH = 4;

    /**
     * Name of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_OBJ = "M1112.obj";

    /**
     * Name of the material library of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_MTL = "M1112.mtl";

    /**
     * Name of the JPEG image used by the OBJ file with materials and textures.
     */
    private static final String JPEG_IMAGE = "hierronegro.jpg";

    /**
     * Name of the BMP image.
     */
    private static final String BMP_IMAGE = "Svalbard.bmp";

    /**
     * Name of the binary STL file.
     */
    private static final String STL_FILE = "stl/booksBinary.stl";

    /**
     * Name of the PLY file.
     */
    private static final String PLY_FILE = "ply/booksAscii.ply";

    /**
     * Name of the OBJ file without materials.
     */
    private static final String PLAIN_OBJ = "obj/books.obj";

    /**
     * Maximum number of bytes of the JSON that tests need to read.
     */
    private static final int ENOUGH = 1_000_000;

    /**
     * Alignment in bytes of the chunks of a GLB.
     */
    private static final int ALIGNMENT = 4;

    /**
     * Number of bytes of the header and the chunk header of a GLB.
     */
    private static final int HEADERS = 20;

    /**
     * Size of the image written by tests.
     */
    private static final int IMAGE_SIZE = 4;

    /**
     * Name of the external image of a glTF source.
     */
    private static final String EXTERNAL_IMAGE = "my image.png";

    /**
     * Maximum length of a GLB that does not hold the external image.
     */
    private static final long IMAGE_LIMIT = 64L;

    /**
     * Number of bytes of the texture coordinates of a triangle.
     */
    private static final int TRIANGLE_UV_BYTES = 24;

    /**
     * Number of bytes of the positions of a triangle.
     */
    private static final int TRIANGLE_BYTES = 36;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Small limit of the size of a buffer in bytes, so that the second triangle needs another buffer.
     */
    private static final long SMALL_BUFFER = 48L;

    /**
     * Limit of the size of a buffer that makes every array need a buffer of its own.
     */
    private static final long SMALL_LIMIT = 16L;

    /**
     * Small limit of the length of a GLB.
     */
    private static final long SMALL_GLB = 40L;

    /**
     * Name with spaces and non-ASCII characters.
     */
    private static final String SPECIAL_NAME = "mi modelo \u00f1";

    /**
     * Precision of the data that is written and read again.
     */
    private static final float PRECISION = 1e-6f;

    /**
     * Folder for temporary files.
     */
    @TempDir
    Path tempDir;

    /**
     * Folder for the files that are parsed to check them.
     */
    @TempDir
    Path checkDir;

    /**
     * File accesses to be closed after parsing.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Checks the default state of the writers.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenFileOrStream_hasDefaultState() throws Exception {
        final var reader = createReader(triangle(0.0f));
        final var listener = mock(GeometryWriterListener.class);
        final var gltf = tempDir.resolve("a.gltf").toFile();
        final var glb = tempDir.resolve("a.glb").toFile();
        final var stream = new ByteArrayOutputStream();

        final var gltfWriter = new GLTFWriter(reader, gltf);
        final var glbWriter = new GLTFWriter(reader, glb, listener);
        final var streamWriter = new GLTFWriter(reader, stream);
        final var listenedStreamWriter = new GLTFWriter(reader, stream, listener);

        assertEquals(gltf, gltfWriter.getFile());
        assertEquals(GLTFStorageMode.SEPARATE, gltfWriter.getStorageMode());
        assertEquals(GLTFStorageMode.GLB, glbWriter.getStorageMode());
        assertEquals(GLTFStorageMode.GLB, streamWriter.getStorageMode());
        assertEquals(GLTFStorageMode.SEPARATE,
                new GLTFWriter(reader, tempDir.resolve("A.GLTF").toFile()).getStorageMode());
        assertSame(listener, glbWriter.getListener());
        assertSame(listener, listenedStreamWriter.getListener());
        assertNull(streamWriter.getFile());
        assertNull(streamWriter.getTemporaryFolder());
        assertTrue(gltfWriter.isReady());
        assertTrue(streamWriter.isReady());
        assertFalse(new GLTFWriter(reader, (File) null).isReady());
        assertFalse(new GLTFWriter(null, stream).isReady());
    }

    /**
     * Checks the setters.
     *
     * @throws Exception never happens.
     */
    @Test
    void setters_whenNotLocked_changeState() throws Exception {
        final var writer = new GLTFWriter(createReader(), new ByteArrayOutputStream());

        writer.setStorageMode(GLTFStorageMode.EMBEDDED);
        writer.setTemporaryFolder(tempDir.toFile());

        assertEquals(GLTFStorageMode.EMBEDDED, writer.getStorageMode());
        assertEquals(tempDir.toFile(), writer.getTemporaryFolder());

        writer.setStorageMode(null);
        assertEquals(GLTFStorageMode.GLB, writer.getStorageMode());
    }

    /**
     * Checks that setters and write fail while writing.
     *
     * @throws Exception never happens.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var failures = new ArrayList<AssertionError>();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> {
            final var writer = (GLTFWriter) invocation.<GeometryWriter>getArgument(0);
            try {
                assertThrows(LockedException.class, () -> writer.setStorageMode(GLTFStorageMode.GLB));
                assertThrows(LockedException.class, () -> writer.setTemporaryFolder(null));
                assertThrows(LockedException.class, writer::write);
            } catch (final AssertionError e) {
                failures.add(e);
            }
            return null;
        }).when(listener).onChunkAvailable(any(), any());

        new GLTFWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream(), listener).write();

        verify(listener).onChunkAvailable(any(), any());
        assertTrue(failures.isEmpty(), failures::toString);
    }

    /**
     * Checks that a writer that is not ready cannot write.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() {
        assertThrows(NotReadyException.class, new GLTFWriter(createReader(), (File) null)::write);
    }

    /**
     * Checks the header, the paddings and the chunks of a GLB written to a stream.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenGlbToStream_writesHeaderAndPaddedChunks() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var writer = new GLTFWriter(createReader(triangle(0.0f), triangle(1.0f)), out);
        writer.setTemporaryFolder(Files.createDirectory(tempDir.resolve("staging")).toFile());

        writer.write();
        final var glb = Glb.of(out.toByteArray());

        assertEquals(GLTFFormat.GLB_MAGIC, glb.magic);
        assertEquals(GLTFFormat.GLB_VERSION, glb.version);
        assertEquals(out.size(), glb.totalLength);
        assertEquals(0, glb.json.length % ALIGNMENT);
        assertEquals(0, glb.bin.length % ALIGNMENT);
        assertEquals(0, out.size() % ALIGNMENT);
        assertTrue(glb.jsonText().endsWith("}") || glb.jsonText().endsWith(" "));
        assertTrue(glb.jsonText().contains("\"generator\":\"" + GLTFFormat.GENERATOR + "\""));
        assertTrue(glb.jsonText().contains("\"nodes\":[0,1]"));
        assertFalse(glb.jsonText().contains("\"uri\""));
        assertEquals(1, glb.jsonText().split("\"buffers\"").length - 1);
        parse(glb.json);
        assertTrue(glb.bin.length >= 2 * TRIANGLE_BYTES);
        assertTrue(writer.getLostFeatures().isEmpty());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that the GLB written to a file is the same as the one written to a stream.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenGlbToFile_writesTheSameAsToStream() throws Exception {
        final var file = tempDir.resolve("model.glb").toFile();
        final var out = new ByteArrayOutputStream();

        new GLTFWriter(createReader(triangle(0.0f)), file).write();
        new GLTFWriter(createReader(triangle(0.0f)), out).write();

        assertArrayEquals(out.toByteArray(), Files.readAllBytes(file.toPath()));
        assertEquals(1, Files.list(tempDir).count());
    }

    /**
     * Checks that an empty mesh is a valid GLB without binary chunk.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMeshIsEmpty_writesGlbWithoutBinaryChunk() throws Exception {
        final var out = new ByteArrayOutputStream();

        new GLTFWriter(createReader(), out).write();
        final var glb = Glb.of(out.toByteArray());

        assertEquals(0, glb.bin.length);
        assertFalse(glb.jsonText().contains("\"buffers\""));
        assertFalse(glb.jsonText().contains("\"nodes\":["));
        parse(glb.json);
    }

    /**
     * Checks the separate mode: the {@code .bin} is written and referenced, and the JSON goes last.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSeparate_writesGltfAndBin() throws Exception {
        final var file = tempDir.resolve("model.gltf").toFile();
        final var writer = new GLTFWriter(createReader(triangle(0.0f)), file);

        writer.write();
        final var json = Files.readString(file.toPath());
        final var bin = Files.readAllBytes(tempDir.resolve("model.bin"));

        parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(json.contains("\"uri\":\"model.bin\""));
        assertTrue(json.contains("\"buffers\":[{\"byteLength\":" + bin.length + ",\"uri\":\"model.bin\"}]"), json);
        assertEquals(0, bin.length % ALIGNMENT);
        assertEquals(2, Files.list(tempDir).count());
    }

    /**
     * Checks that a buffer that would exceed the limit starts another file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenBufferLimitIsReached_startsAnotherBin() throws Exception {
        final var file = tempDir.resolve("big.gltf").toFile();
        final var writer = new GLTFWriter(createReader(triangle(0.0f), triangle(1.0f)), file);
        writer.setMaxBufferBytes(SMALL_BUFFER);

        writer.write();
        final var json = Files.readString(file.toPath());

        assertTrue(Files.exists(tempDir.resolve("big.bin")));
        assertTrue(Files.exists(tempDir.resolve("big_1.bin")));
        assertTrue(json.contains("\"uri\":\"big.bin\""));
        assertTrue(json.contains("\"uri\":\"big_1.bin\""));
        assertEquals(Files.size(tempDir.resolve("big_1.bin")), lengthOfBuffer(json, 1));
        assertEquals(Files.size(tempDir.resolve("big.bin")), lengthOfBuffer(json, 0));
    }

    /**
     * Checks that a mesh without data does not leave an empty {@code .bin}.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSeparateAndMeshIsEmpty_leavesNoBin() throws Exception {
        final var file = tempDir.resolve("empty.gltf").toFile();

        new GLTFWriter(createReader(), file).write();

        assertFalse(Files.exists(tempDir.resolve("empty.bin")));
        assertFalse(Files.readString(file.toPath()).contains("buffers"));
    }

    /**
     * Checks the embedded mode: one data URI that has the declared length.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenEmbedded_writesDataUri() throws Exception {
        final var file = tempDir.resolve("embedded.gltf").toFile();
        final var writer = new GLTFWriter(createReader(triangle(0.0f)), file);
        writer.setStorageMode(GLTFStorageMode.EMBEDDED);

        writer.write();
        final var json = Files.readString(file.toPath());
        final var prefix = "\"uri\":\"data:application/octet-stream;base64,";
        final var start = json.indexOf(prefix) + prefix.length();
        final var data = Base64.getDecoder().decode(json.substring(start, json.indexOf('"', start)));

        parse(json.getBytes(StandardCharsets.UTF_8));
        assertEquals(lengthOfBuffer(json, 0), data.length);
        assertEquals(1, Files.list(tempDir).count());
    }

    /**
     * Checks that the stream receives the JSON and the listener receives the buffers.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSeparateToStream_usesListenerForBuffers() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var buffers = new HashMap<String, ByteArrayOutputStream>();
        final var listener = mock(GLTFWriterListener.class);
        doAnswer(invocation -> {
            final var buffer = new ByteArrayOutputStream();
            buffers.put(invocation.getArgument(1), buffer);
            return buffer;
        }).when(listener).onBufferRequested(any(), any());
        final var writer = new GLTFWriter(createReader(triangle(0.0f), triangle(1.0f)), out, listener);
        writer.setStorageMode(GLTFStorageMode.SEPARATE);
        writer.setMaxBufferBytes(SMALL_BUFFER);

        writer.write();
        final var json = out.toString(StandardCharsets.UTF_8);

        assertEquals(Set.of("model.bin", "model_1.bin"), buffers.keySet());
        assertTrue(json.contains("\"uri\":\"model_1.bin\""));
        assertEquals(buffers.get("model.bin").size(), lengthOfBuffer(json, 0));
        verify(listener).onWriteEnd(writer);
    }

    /**
     * Checks that writing to a stream in separate mode without the listener fails before anything happens.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenSeparateToStreamWithoutGltfListener_failsBeforeWriting() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);
        final var withoutListener = new GLTFWriter(createReader(triangle(0.0f)), out);
        withoutListener.setStorageMode(GLTFStorageMode.SEPARATE);
        final var withOther = new GLTFWriter(createReader(triangle(0.0f)), out, listener);
        withOther.setStorageMode(GLTFStorageMode.SEPARATE);

        assertThrows(GeometryDataException.class, withoutListener::write);
        assertThrows(GeometryDataException.class, withOther::write);

        assertEquals(0, out.size());
        verify(listener, never()).onWriteStart(any());
        assertFalse(withOther.isLocked());
    }

    /**
     * Checks that a listener that gives no stream for a buffer makes writing fail.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenListenerGivesNoBufferStream_throwsIoException() throws Exception {
        final var listener = mock(GLTFWriterListener.class);
        final var writer = new GLTFWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream(), listener);
        writer.setStorageMode(GLTFStorageMode.SEPARATE);

        assertThrows(IOException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks names with spaces and non-ASCII characters in the nodes, the files and the URIs.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNamesAreSpecial_encodesUris() throws Exception {
        final var chunk = triangle(0.0f);
        chunk.setName(SPECIAL_NAME);
        final var file = tempDir.resolve(SPECIAL_NAME + ".gltf").toFile();

        new GLTFWriter(createReader(chunk), file).write();
        final var json = Files.readString(file.toPath());

        parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(json.contains("\"name\":\"" + SPECIAL_NAME + "\""));
        assertTrue(json.contains("\"uri\":\"mi%20modelo%20%C3%B1.bin\""));
        assertTrue(Files.exists(tempDir.resolve(SPECIAL_NAME + ".bin")));
        assertEquals("a%20b%C3%B1%2F.png-_~", GLTFWriter.encodeUri("a b\u00f1/.png-_~"));
    }

    /**
     * Checks that a name that is blank or has control characters still gives a valid buffer name.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenFileNameHasOnlyAnExtension_usesDefaultBufferName() throws Exception {
        final var file = tempDir.resolve(".gltf").toFile();
        final var writer = new GLTFWriter(createReader(triangle(0.0f)), file);
        writer.setStorageMode(GLTFStorageMode.SEPARATE);

        writer.write();

        assertTrue(Files.exists(tempDir.resolve("model.bin")));
    }

    /**
     * Checks the names of the buffers of files without the standard extension, with a leading dot or with control
     * characters.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSeparateFileHasOtherNames_derivesBufferNames() throws Exception {
        for (final var name : new String[]{"plain", ".hidden", "ctrl\u0001.json"}) {
            final var folder = Files.createDirectory(tempDir.resolve("n" + Math.abs(name.hashCode())));
            final var writer = new GLTFWriter(createReader(triangle(0.0f)), folder.resolve(name).toFile());
            writer.setStorageMode(GLTFStorageMode.SEPARATE);

            writer.write();

            try (var files = Files.list(folder)) {
                assertEquals(Set.of(name, name.equals("plain") ? "plain.bin" : name.equals(".hidden")
                        ? "model.bin" : "ctrl_.bin"), files.map(f -> f.getFileName().toString())
                        .collect(Collectors.toSet()));
            }
        }
    }

    /**
     * Checks that a buffer file that has the name of the output file or of the source is rejected.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenBufferWouldOverwriteOutputOrSource_throwsIoException() throws Exception {
        final var writer = new GLTFWriter(createReader(triangle(0.0f)), tempDir.resolve("same.bin").toFile());
        writer.setStorageMode(GLTFStorageMode.SEPARATE);
        final var original = Files.readAllBytes(TestFiles.get(STL_FILE).toPath());
        final var second = tempDir.resolve("big_1.bin");
        Files.write(second, original);

        assertThrows(IOException.class, writer::write);
        try (var reader = new STLReader(second.toFile())) {
            final var splitting = new GLTFWriter(reader, tempDir.resolve("big.gltf").toFile());
            splitting.setMaxBufferBytes(SMALL_LIMIT);

            assertThrows(IOException.class, splitting::write);
        }

        assertArrayEquals(original, Files.readAllBytes(second));
        assertFalse(Files.exists(tempDir.resolve("big.bin")));
    }

    /**
     * Checks that a temporary image file that cannot be created is reported as no file.
     *
     * @throws Exception never happens.
     */
    @Test
    void defaultReceivedTextureFile_whenFolderDoesNotExist_returnsNull() throws Exception {
        final var writer = new GLTFWriter(createReader(), new ByteArrayOutputStream());
        writer.setTemporaryFolder(tempDir.resolve("missing").toFile());

        assertNull(writer.defaultReceivedTextureFile());
    }

    /**
     * Checks the sources: PLY, OBJ, STL, binary and JSON, in the three modes.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourcesAreOfEveryFormat_writesValidDocuments() throws Exception {
        final var sources = new HashMap<String, File>();
        sources.put("ply", TestFiles.get(PLY_FILE));
        sources.put("obj", TestFiles.get(PLAIN_OBJ));
        sources.put("stl", TestFiles.get(STL_FILE));
        sources.put("binary", convertTextured(true));
        sources.put("json", convertTextured(false));

        for (final var entry : sources.entrySet()) {
            for (final var mode : GLTFStorageMode.values()) {
                final var file = tempDir.resolve(entry.getKey() + "-" + mode + (mode == GLTFStorageMode.GLB
                        ? ".glb" : ".gltf")).toFile();
                try (var reader = GeometryReader.create(entry.getValue())) {
                    final var writer = new GLTFWriter(reader, file);
                    writer.setStorageMode(mode);
                    writer.write();
                }

                final var json = mode == GLTFStorageMode.GLB ? Glb.of(Files.readAllBytes(file.toPath())).json
                        : Files.readAllBytes(file.toPath());
                parse(json);
                assertTrue(new String(json, StandardCharsets.UTF_8).contains("\"meshes\""), entry.getKey());
            }
        }
    }

    /**
     * Checks that a glTF source is written in the three modes with the same data.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceIsGltf_writesSameDataInEveryMode() throws Exception {
        final var source = texturedGlb();
        final var expected = readAll(source);

        for (final var mode : GLTFStorageMode.values()) {
            final var file = tempDir.resolve("copy-" + mode + (mode == GLTFStorageMode.GLB ? ".glb" : ".gltf"))
                    .toFile();
            try (var reader = new GLTFReader(source)) {
                final var writer = new GLTFWriter(reader, file);
                writer.setStorageMode(mode);
                writer.write();
            }

            final var chunks = readAll(file);
            assertEquals(expected.size(), chunks.size(), mode.toString());
            for (var i = 0; i < chunks.size(); i++) {
                assertArrayEquals(expected.get(i).getVerticesCoordinatesData(),
                        chunks.get(i).getVerticesCoordinatesData(), 0.0f);
                assertArrayEquals(expected.get(i).getIndicesData(), chunks.get(i).getIndicesData());
                assertArrayEquals(expected.get(i).getNormalsData(), chunks.get(i).getNormalsData(), PRECISION);
                assertArrayEquals(expected.get(i).getTextureCoordinatesData(),
                        chunks.get(i).getTextureCoordinatesData(), PRECISION);
                assertEquals(expected.get(i).getMaterial().getBaseColorTextureMap() != null,
                        chunks.get(i).getMaterial().getBaseColorTextureMap() != null, mode.toString());
            }
        }
    }

    /**
     * Checks that a glTF source is written in every other format.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceIsGltf_writesEveryFormat() throws Exception {
        final var source = texturedGlb();
        final var expected = readAll(source);
        var vertices = 0;
        for (final var chunk : expected) {
            vertices += chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES;
        }
        final var targets = new HashMap<GeometryFormat, File>();
        targets.put(GeometryFormat.OBJ, tempDir.resolve("from-gltf.obj").toFile());
        targets.put(GeometryFormat.PLY, tempDir.resolve("from-gltf.ply").toFile());
        targets.put(GeometryFormat.STL, tempDir.resolve("from-gltf.stl").toFile());
        targets.put(GeometryFormat.BINARY3, tempDir.resolve("from-gltf.bin3").toFile());
        targets.put(GeometryFormat.JSON, tempDir.resolve("from-gltf.json").toFile());

        for (final var entry : targets.entrySet()) {
            try (var reader = new GLTFReader(source)) {
                switch (entry.getKey()) {
                    case OBJ -> new OBJWriter(reader, entry.getValue()).write();
                    case PLY -> new PLYWriter(reader, entry.getValue()).write();
                    case STL -> new STLWriter(reader, entry.getValue()).write();
                    case BINARY3 -> new BinaryWriter(reader, entry.getValue()).write();
                    default -> {
                        try (var out = Files.newOutputStream(entry.getValue().toPath())) {
                            new JsonWriter(reader, out).write();
                        }
                    }
                }
            }

            assertEquals(entry.getKey() == GeometryFormat.STL ? null : entry.getKey(),
                    entry.getKey() == GeometryFormat.STL ? null : GeometryFormatDetector.detect(entry.getValue()));
            try (var reader = GeometryReader.create(entry.getValue())) {
                var count = 0;
                final var iterator = reader.read();
                while (iterator.hasNext()) {
                    count += iterator.next().getVerticesCoordinatesData().length / TRIANGLE_VERTICES;
                }
                if (entry.getKey() != GeometryFormat.STL && entry.getKey() != GeometryFormat.OBJ) {
                    assertEquals(vertices, count, entry.getKey().toString());
                }
                assertTrue(count > 0, entry.getKey().toString());
            }
        }
    }

    /**
     * Checks that data that was repaired while reading a glTF source is reported as lost, and fails when strict.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenGltfSourceHasInvalidNormals_reportsLostFeature() throws Exception {
        final var source = tempDir.resolve("invalid.gltf");
        final var data = ByteBuffer.allocate(TRIANGLE_BYTES * 2).order(ByteOrder.LITTLE_ENDIAN);
        data.putFloat(0).putFloat(0).putFloat(0).putFloat(1).putFloat(0).putFloat(0).putFloat(0).putFloat(1)
                .putFloat(0);
        for (var i = 0; i < TRIANGLE_VERTICES * 3; i++) {
            data.putFloat(0);
        }
        Files.writeString(source, "{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"byteLength\":72,\"uri\":"
                + "\"data:application/octet-stream;base64," + Base64.getEncoder().encodeToString(data.array())
                + "\"}],\"bufferViews\":[{\"buffer\":0,\"byteOffset\":0,\"byteLength\":36},{\"buffer\":0,"
                + "\"byteOffset\":36,\"byteLength\":36}],\"accessors\":[{\"bufferView\":0,\"componentType\":5126,"
                + "\"count\":3,\"type\":\"VEC3\"},{\"bufferView\":1,\"componentType\":5126,\"count\":3,"
                + "\"type\":\"VEC3\"}],\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,"
                + "\"NORMAL\":1}}]}]}");
        final var listener = mock(GeometryWriterListener.class);

        try (var reader = new GLTFReader(source.toFile())) {
            new GLTFWriter(reader, new ByteArrayOutputStream(), listener).write();
        }
        verify(listener).onFeatureLost(any(), eq(GeometryFeature.NORMALS));

        try (var reader = new GLTFReader(source.toFile())) {
            final var strict = new GLTFWriter(reader, new ByteArrayOutputStream());
            strict.setStrict(true);
            assertThrows(LostDataException.class, strict::write);
        }
    }

    /**
     * Checks that the image of a glTF source that is an external file keeps its texture in every mode, without a
     * listener and with one that receives the image.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenGltfSourceHasExternalImage_keepsTexture() throws Exception {
        final var source = gltfWithExternalImage();
        final var image = Files.readAllBytes(source.toPath().resolveSibling(EXTERNAL_IMAGE));
        for (final var withListener : new boolean[]{false, true}) {
            for (final var mode : GLTFStorageMode.values()) {
                final var folder = Files.createDirectory(tempDir.resolve(mode + "-" + withListener));
                final var file = folder.resolve("out" + (mode == GLTFStorageMode.GLB ? ".glb" : ".gltf")).toFile();
                try (var reader = new GLTFReader(source)) {
                    final var writer = new GLTFWriter(reader, file, withListener ? imageListener() : null);
                    writer.setStorageMode(mode);
                    writer.write();

                    assertEquals(Set.of(), writer.getLostFeatures(), mode.toString());
                }

                final var map = readAll(file).getFirst().getMaterial().getBaseColorTextureMap();
                assertEquals(mode == GLTFStorageMode.SEPARATE ? EXTERNAL_IMAGE : "", map.getFileName());
                if (mode == GLTFStorageMode.SEPARATE) {
                    assertArrayEquals(image, Files.readAllBytes(folder.resolve(EXTERNAL_IMAGE)));
                }
            }
        }
    }

    /**
     * Checks that the image of a glTF source that is an external file is copied next to an OBJ with the name that its
     * library refers to.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenGltfSourceHasExternalImageAndTargetIsObj_copiesImageWithItsName() throws Exception {
        final var source = gltfWithExternalImage();
        final var image = Files.readAllBytes(source.toPath().resolveSibling(EXTERNAL_IMAGE));
        for (final var withListener : new boolean[]{false, true}) {
            final var folder = Files.createDirectory(tempDir.resolve("obj-" + withListener));
            try (var reader = new GLTFReader(source)) {
                new OBJWriter(reader, folder.resolve("out.obj").toFile(), withListener ? imageListener() : null)
                        .write();
            }

            assertTrue(Files.readString(folder.resolve("out.mtl")).contains("map_Kd " + EXTERNAL_IMAGE));
            assertArrayEquals(image, Files.readAllBytes(folder.resolve(EXTERNAL_IMAGE)));
        }
    }

    /**
     * Checks that an external image that cannot be written fails.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenExternalImageOfGltfSourceExceedsLimit_throwsGeometryDataException() throws Exception {
        final var source = gltfWithExternalImage();
        try (var reader = new GLTFReader(source)) {
            final var writer = new GLTFWriter(reader, tempDir.resolve("limited.glb").toFile());
            writer.setMaxGlbLength(IMAGE_LIMIT);

            assertThrows(GeometryDataException.class, writer::write);
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks that an external buffer of a glTF source is never written over.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenBufferIsTheExternalBufferOfGltfSource_throwsIoException() throws Exception {
        final var original = tempDir.resolve("original.gltf");
        final var bin = tempDir.resolve("geometry.bin");
        final var data = ByteBuffer.allocate(TRIANGLE_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        data.putFloat(0).putFloat(0).putFloat(0).putFloat(1).putFloat(0).putFloat(0).putFloat(0).putFloat(1)
                .putFloat(0);
        Files.write(bin, data.array());
        Files.writeString(original, "{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"byteLength\":36,\"uri\":"
                + "\"geometry.bin\"}],\"bufferViews\":[{\"buffer\":0,\"byteLength\":36}],\"accessors\":[{"
                + "\"bufferView\":0,\"componentType\":5126,\"count\":3,\"type\":\"VEC3\"}],\"meshes\":[{"
                + "\"primitives\":[{\"attributes\":{\"POSITION\":0}}]}]}");

        try (var reader = new GLTFReader(original.toFile())) {
            final var writer = new GLTFWriter(reader, tempDir.resolve("geometry.gltf").toFile());
            writer.setStorageMode(GLTFStorageMode.SEPARATE);

            assertThrows(IOException.class, writer::write);
        }
        try (var reader = new GLTFReader(original.toFile())) {
            final var writer = new GLTFWriter(reader, tempDir.resolve("fine.gltf").toFile());
            writer.setStorageMode(GLTFStorageMode.SEPARATE);

            assertDoesNotThrow(writer::write);
        }

        assertArrayEquals(data.array(), Files.readAllBytes(bin));
    }

    /**
     * Checks that an OBJ with materials keeps its JPEG image in the GLB, and reports what is lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenObjHasTextures_embedsJpegAndReportsLostFeatures() throws Exception {
        final var obj = copyTexturedObj();
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, out);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.MATERIALS));
            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
        final var glb = Glb.of(out.toByteArray());
        final var json = glb.jsonText();
        final var image = Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath());

        parse(glb.json);
        assertTrue(json.contains("\"images\":[{\"bufferView\":"), json);
        assertTrue(json.contains("\"mimeType\":\"image/jpeg\""));
        assertTrue(indexOf(glb.bin, image) >= 0);
        assertTrue(json.contains("\"baseColorTexture\""));
    }

    /**
     * Checks that strict mode fails when features are lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStrictAndFeaturesAreLost_throwsLostDataException() throws Exception {
        final var obj = copyTexturedObj();

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, new ByteArrayOutputStream());
            writer.setStrict(true);

            assertThrows(LostDataException.class, writer::write);
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks the separate mode with images: copied next to the document and referenced with encoded URIs.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSeparateObjHasTextures_copiesImage() throws Exception {
        final var obj = copyTexturedObj();
        final var target = Files.createDirectory(tempDir.resolve("target"));
        final var file = target.resolve("out model.gltf").toFile();

        try (var reader = new OBJReader(obj)) {
            new GLTFWriter(reader, file).write();
        }
        final var json = Files.readString(file.toPath());

        parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(json.contains("\"images\":[{\"uri\":\"" + JPEG_IMAGE + "\",\"mimeType\":\"image/jpeg\"}]"), json);
        assertArrayEquals(Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath()),
                Files.readAllBytes(target.resolve(JPEG_IMAGE)));
        assertTrue(json.contains("\"uri\":\"out%20model.bin\""));
    }

    /**
     * Checks that an image that is neither PNG nor JPEG is reported as lost and not written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsBmp_losesTextures() throws Exception {
        final var obj = writeObj("bmp", BMP_IMAGE);
        Files.copy(TestFiles.get("obj/" + BMP_IMAGE).toPath(), tempDir.resolve(BMP_IMAGE));
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, out);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }

        assertFalse(Glb.of(out.toByteArray()).jsonText().contains("\"images\""));
    }

    /**
     * Checks that PNG images are written in the three modes, and that a missing image is lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsPng_writesItInEveryMode() throws Exception {
        final var obj = writeObj("png", "tex.png");
        final var image = new BufferedImage(IMAGE_SIZE, IMAGE_SIZE, BufferedImage.TYPE_INT_ARGB);
        assertTrue(ImageIO.write(image, "png", tempDir.resolve("tex.png").toFile()));
        final var pngBytes = Files.readAllBytes(tempDir.resolve("tex.png"));

        final var glbOut = new ByteArrayOutputStream();
        try (var reader = new OBJReader(obj)) {
            new GLTFWriter(reader, glbOut).write();
            final var embedded = tempDir.resolve("embedded.gltf").toFile();
            final var embeddedWriter = new GLTFWriter(reader, embedded);
            embeddedWriter.setStorageMode(GLTFStorageMode.EMBEDDED);
            embeddedWriter.write();
            final var separate = Files.createDirectory(tempDir.resolve("separate")).resolve("s.gltf").toFile();
            new GLTFWriter(reader, separate).write();

            final var glb = Glb.of(glbOut.toByteArray());
            assertTrue(glb.jsonText().contains("\"mimeType\":\"image/png\""));
            assertTrue(indexOf(glb.bin, pngBytes) >= 0);
            final var embeddedJson = Files.readString(embedded.toPath());
            assertTrue(embeddedJson.contains("\"mimeType\":\"image/png\""));
            parse(embeddedJson.getBytes(StandardCharsets.UTF_8));
            assertTrue(Files.readString(separate.toPath()).contains("\"uri\":\"tex.png\""));
            assertArrayEquals(pngBytes, Files.readAllBytes(separate.toPath().resolveSibling("tex.png")));
        }
    }

    /**
     * Checks that an OBJ without its image reports textures as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsMissing_losesTextures() throws Exception {
        final var obj = writeObj("missing", "missing.png");

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, new ByteArrayOutputStream());
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
    }

    /**
     * Checks that the images of a binary or JSON source are kept and their temporary files are deleted.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceEmbedsImages_keepsThemAndDeletesTemporaryFiles() throws Exception {
        for (final var binary : new boolean[]{true, false}) {
            final var source = convertTextured(binary);
            final var staging = Files.createDirectories(tempDir.resolve("staging-" + binary));
            final var out = new ByteArrayOutputStream();

            try (var reader = GeometryReader.create(source)) {
                final var writer = new GLTFWriter(reader, out);
                writer.setTemporaryFolder(staging.toFile());
                writer.write();
            }
            final var glb = Glb.of(out.toByteArray());

            assertTrue(glb.jsonText().contains("\"mimeType\":\"image/jpeg\""), "binary=" + binary);
            try (var files = Files.list(staging)) {
                assertEquals(0, files.count());
            }
        }
    }

    /**
     * Checks that the listener receives the images in the separate mode when writing to a stream, and that skipping
     * an image reports textures as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSeparateToStreamWithImages_usesListenerForImages() throws Exception {
        final var obj = copyTexturedObj();
        final var images = new HashMap<String, ByteArrayOutputStream>();
        final var listener = mock(GLTFWriterListener.class);
        doAnswer(invocation -> new ByteArrayOutputStream()).when(listener).onBufferRequested(any(), any());
        doReturn(new File(obj.getParentFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), any());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return new File(obj.getParentFile(), JPEG_IMAGE);
        }).when(listener).onValidateTexture(any(), any());
        doAnswer(invocation -> {
            final var image = new ByteArrayOutputStream();
            images.put(invocation.getArgument(2), image);
            return image;
        }).when(listener).onTextureRequested(any(), any(), any());
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, out, listener);
            writer.setStorageMode(GLTFStorageMode.SEPARATE);
            writer.write();
        }

        assertArrayEquals(Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath()),
                images.get(JPEG_IMAGE).toByteArray());
        assertTrue(out.toString(StandardCharsets.UTF_8).contains("\"uri\":\"" + JPEG_IMAGE + "\""));

        final var skipping = mock(GLTFWriterListener.class);
        doAnswer(invocation -> new ByteArrayOutputStream()).when(skipping).onBufferRequested(any(), any());
        doReturn(new File(obj.getParentFile(), TEXTURED_MTL)).when(skipping).onMaterialFileRequested(any(), any());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return new File(obj.getParentFile(), JPEG_IMAGE);
        }).when(skipping).onValidateTexture(any(), any());

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, new ByteArrayOutputStream(), skipping);
            writer.setStorageMode(GLTFStorageMode.SEPARATE);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
    }

    /**
     * Checks that a listener that is not a GLTF listener can still write embedded images.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenListenerOnlyReceivesTextures_embedsImage() throws Exception {
        final var obj = copyTexturedObj();
        final var listener = mock(GeometryWriterListener.class);
        doReturn(new File(obj.getParentFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), any());
        doAnswer(invocation -> {
            final var texture = invocation.<Texture>getArgument(1);
            texture.setValid(true);
            return TestFiles.get("obj/" + JPEG_IMAGE);
        }).when(listener).onValidateTexture(any(), any());
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            new GLTFWriter(reader, out, listener).write();
        }

        verify(listener).onWriteEnd(any());
        assertTrue(Glb.of(out.toByteArray()).jsonText().contains("\"mimeType\":\"image/jpeg\""));
    }

    /**
     * Checks that a failure unlocks the writer and leaves no temporary files.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenReadingFails_unlocksAndLeavesNoTemporaryFiles() throws Exception {
        final var staging = Files.createDirectory(tempDir.resolve("staging"));
        final var reader = mock(GeometryReader.class);
        doThrow(new GeometryDataException()).when(reader).read();
        final var writer = new GLTFWriter(reader, new ByteArrayOutputStream());
        writer.setTemporaryFolder(staging.toFile());
        final var embedded = new GLTFWriter(reader, new ByteArrayOutputStream());
        embedded.setStorageMode(GLTFStorageMode.EMBEDDED);
        embedded.setTemporaryFolder(staging.toFile());

        assertThrows(GeometryDataException.class, writer::write);
        assertThrows(GeometryDataException.class, embedded::write);

        assertFalse(writer.isLocked());
        assertFalse(embedded.isLocked());
        try (var files = Files.list(staging)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that a failure in the middle of the separate mode removes the {@code .bin} files.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenChunkFailsInSeparateMode_deletesBuffers() throws Exception {
        final var invalid = new DataChunk();
        invalid.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        invalid.setIndicesData(new int[]{0, 1, 2});
        invalid.setNormalsData(new float[]{0, 0, 1});
        final var file = tempDir.resolve("failing.gltf").toFile();
        final var writer = new GLTFWriter(createReader(triangle(0.0f), invalid), file);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(Files.exists(tempDir.resolve("failing.bin")));
        assertFalse(file.exists());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a GLB that exceeds the limit fails while staging, and that one that exceeds it only with the JSON
     * fails too, without leaving temporary files.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenGlbExceedsLimit_throwsGeometryDataException() throws Exception {
        final var staging = Files.createDirectory(tempDir.resolve("staging"));
        final var small = new GLTFWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream());
        small.setMaxGlbLength(SMALL_GLB);
        small.setTemporaryFolder(staging.toFile());
        final var exact = new ByteArrayOutputStream();
        new GLTFWriter(createReader(triangle(0.0f)), exact).write();
        final var almost = new GLTFWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream());
        almost.setMaxGlbLength(exact.size() - 1L);
        almost.setTemporaryFolder(staging.toFile());
        final var fits = new GLTFWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream());
        fits.setMaxGlbLength(exact.size());

        final var error = assertThrows(GeometryDataException.class, small::write);
        assertThrows(GeometryDataException.class, almost::write);
        assertDoesNotThrow(fits::write);

        assertTrue(error.getMessage().contains("SEPARATE"));
        try (var files = Files.list(staging)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that an image that makes a GLB exceed the limit fails the writing, although the failure happens while
     * the image is copied by a callback of the reader.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenImageExceedsGlbLimit_throwsGeometryDataException() throws Exception {
        final var obj = copyTexturedObj();
        final var staging = Files.createDirectory(tempDir.resolve("staging"));

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, new ByteArrayOutputStream());
            writer.setMaxGlbLength(Files.size(TestFiles.get("obj/" + JPEG_IMAGE).toPath()) / 2);
            writer.setTemporaryFolder(staging.toFile());

            assertThrows(GeometryDataException.class, writer::write);
        }

        try (var files = Files.list(staging)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that the writer never writes over the file read by the reader.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOutputIsTheSource_failsWithoutChangingIt() throws Exception {
        final var original = Files.readAllBytes(TestFiles.get(STL_FILE).toPath());
        final var glb = tempDir.resolve("source.glb");
        final var bin = tempDir.resolve("source.bin");
        final var gltf = tempDir.resolve("source.gltf");
        Files.write(glb, original);
        Files.write(bin, original);
        Files.write(gltf, original);

        try (var reader = new STLReader(glb.toFile())) {
            assertThrows(IOException.class, new GLTFWriter(reader, glb.toFile())::write);
        }
        try (var reader = new STLReader(bin.toFile())) {
            assertThrows(IOException.class, new GLTFWriter(reader, gltf.toFile())::write);
        }
        try (var reader = new STLReader(bin.toFile())) {
            final var other = tempDir.resolve("source.bin.gltf").toFile();
            final var writer = new GLTFWriter(reader, other);
            writer.setStorageMode(GLTFStorageMode.SEPARATE);
            assertDoesNotThrow(writer::write);
        }
        try (var reader = new STLReader(bin.toFile())) {
            final var named = tempDir.resolve("source.bin").toFile();
            final var writer = new GLTFWriter(reader, named);
            writer.setStorageMode(GLTFStorageMode.SEPARATE);
            assertThrows(IOException.class, writer::write);
        }

        assertArrayEquals(original, Files.readAllBytes(glb));
        assertArrayEquals(original, Files.readAllBytes(bin));
        assertArrayEquals(original, Files.readAllBytes(gltf));
    }

    /**
     * Checks that lost features of the chunks are reported to the listener.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkHasExtraAttributeOfFiveComponents_reportsLostFeature() throws Exception {
        final var chunk = triangle(0.0f);
        chunk.addVertexAttribute(new VertexAttribute("FIVE", 5, new float[TRIANGLE_VERTICES * 5]));
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new GLTFWriter(createReader(chunk), new ByteArrayOutputStream(), listener);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
        verify(listener).onFeatureLost(writer, GeometryFeature.EXTRA_ATTRIBUTES);
    }

    /**
     * Checks that the hook for embedded images creates a temporary file that the caller deletes.
     */
    @Test
    void defaultReceivedTextureFile_whenNotWriting_isDeletedByWriter() {
        final var writer = new GLTFWriter(createReader(), new ByteArrayOutputStream());

        final var file = writer.defaultReceivedTextureFile();

        assertTrue(file.exists());
        assertTrue(file.delete());
    }

    /**
     * Checks that the base class does not keep embedded images by default.
     */
    @Test
    void defaultReceivedTextureFile_whenWriterIsNotGltf_isNull() {
        assertNull(new OBJWriter(createReader(), new ByteArrayOutputStream()).defaultReceivedTextureFile());
    }

    /**
     * Checks that a texture file that does not exist is ignored.
     *
     * @throws Exception never happens.
     */
    @Test
    void processTextureFile_whenFileDoesNotExist_isIgnored() throws Exception {
        final var writer = new GLTFWriter(createReader(), new ByteArrayOutputStream());

        assertDoesNotThrow(() -> writer.processTextureFile(new Texture(1), tempDir.resolve("none.png").toFile()));
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerTriangles() throws Exception {
        final var file = tempDir.resolve("simplified.glb").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new GLTFWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new GLTFReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that the texture of a simplified OBJ is written once and still used by its material.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForTexturedObj_keepsTextureOnce() throws Exception {
        final var obj = SimplifierTestData.writeTexturedObj(Files.createDirectory(tempDir.resolve("grid")),
                TestFiles.get("obj/" + SimplifierTestData.TEXTURE_NAME).toPath()).toFile();
        final var target = Files.createDirectory(tempDir.resolve("reduced"));
        final var file = target.resolve("grid.gltf").toFile();

        try (var reader = new OBJReader(obj)) {
            final var writer = new GLTFWriter(reader, file);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }
        final var json = Files.readString(file.toPath());

        parse(json.getBytes(StandardCharsets.UTF_8));
        assertTrue(json.contains("\"images\":[{\"uri\":\"" + SimplifierTestData.TEXTURE_NAME
                + "\",\"mimeType\":\"image/jpeg\"}]"), json);
        assertTrue(json.contains("\"textures\":[{\"source\":0"), json);
        assertTrue(json.contains("\"baseColorTexture\":{\"index\":0"), json);
        assertTrue(Files.exists(target.resolve(SimplifierTestData.TEXTURE_NAME)));
        final var triangles = SimplifierTestData.triangles(new GLTFReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that a scene whose animations glTF holds exactly is read back with the same poses in every storage mode.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSceneHasExactAnimations_keepsPosesInEveryMode() throws Exception {
        for (final var mode : GLTFStorageMode.values()) {
            final var scene = exactScene();
            final var file = tempDir.resolve(mode.name() + (mode == GLTFStorageMode.GLB ? ".glb" : ".gltf"))
                    .toFile();
            final var writer = new GLTFWriter(SceneTestSources.source(scene, List.of(exactChunk(scene))), file);
            writer.setStorageMode(mode);
            writer.setStrict(true);
            writer.setScene(scene);

            writer.write();

            assertTrue(writer.getLostFeatures().isEmpty());
            final var reader = (GLTFReader) SceneTestSources.animatedReader(file);
            try (reader) {
                SceneTestSources.readAll(reader);
                SceneSamples.assertSamePoses(scene, reader.getScene());
                assertEquals("move", reader.getScene().getAnimations().getFirst().getName());
                assertEquals(EXACT_DURATION, reader.getScene().getAnimations().getFirst().getDuration());
            }
        }
    }

    /**
     * Checks that the animations, hierarchy, colours, cameras and morph weights of the sample scene are kept, and that
     * exactly what glTF cannot hold is reported.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSampleScene_keepsWhatGltfHoldsAndReportsTheRest() throws Exception {
        final var scene = SceneSamples.scene();
        final var file = tempDir.resolve("sample.glb").toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new GLTFWriter(SceneTestSources.source(scene, SceneSamples.chunks(scene)), file, listener);
        writer.setScene(scene);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.SCENE_HIERARCHY,
                GeometryFeature.ANIMATIONS, GeometryFeature.SKINNING, GeometryFeature.SCENE_CAMERAS),
                writer.getLostFeatures());
        for (final var feature : writer.getLostFeatures()) {
            verify(listener).onFeatureLost(writer, feature);
        }
        final var json = new String(Glb.of(Files.readAllBytes(file.toPath())).json, StandardCharsets.UTF_8);
        assertTrue(json.contains("\"extensionsUsed\":[\"KHR_"), json);
        assertTrue(json.contains("\"KHR_animation_pointer\""), json);
        assertTrue(json.contains("\"KHR_node_visibility\""), json);
        assertFalse(json.contains("extensionsRequired"), json);
        assertSampleScene(scene, file);
    }

    /**
     * Checks that a scene written to a stream gives the same bytes as to a file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSceneToStream_writesTheSameAsToFile() throws Exception {
        final var scene = SceneSamples.scene();
        final var file = tempDir.resolve("sample.glb").toFile();
        final var stream = new ByteArrayOutputStream();
        final var fileWriter = new GLTFWriter(SceneTestSources.source(scene, SceneSamples.chunks(scene)), file);
        fileWriter.setScene(scene);
        final var streamWriter = new GLTFWriter(SceneTestSources.source(scene, SceneSamples.chunks(scene)), stream);
        streamWriter.setScene(scene);

        fileWriter.write();
        streamWriter.write();

        assertArrayEquals(Files.readAllBytes(file.toPath()), stream.toByteArray());
        assertEquals(fileWriter.getLostFeatures(), streamWriter.getLostFeatures());
    }

    /**
     * Checks that strict mode fails when the scene has something that glTF cannot hold, leaving no buffer files.
     *
     * @throws Exception if the writer cannot be prepared.
     */
    @Test
    void write_whenStrictAndSceneLosesFeatures_throwsLostDataException() throws Exception {
        final var scene = SceneSamples.scene();
        final var file = tempDir.resolve("strict.gltf").toFile();
        final var writer = new GLTFWriter(SceneTestSources.source(scene, SceneSamples.chunks(scene)), file);
        writer.setScene(scene);
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);
        assertFalse(tempDir.resolve("strict.bin").toFile().exists());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a writer that wrote a scene gives the usual output once the scene is removed.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSceneIsRemovedFromReusedWriter_writesAsWithoutScene() throws Exception {
        final var scene = exactScene();
        final var chunk = exactChunk(scene);
        final var file = tempDir.resolve("reused.glb").toFile();
        final var writer = new GLTFWriter(SceneTestSources.source(scene, List.of(chunk)), file);
        writer.setScene(scene);
        writer.write();
        final var withScene = Files.readAllBytes(file.toPath());
        writer.setScene(null);

        writer.write();

        final var plain = tempDir.resolve("plain.glb").toFile();
        new GLTFWriter(SceneTestSources.source(scene, List.of(chunk)), plain).write();
        assertArrayEquals(Files.readAllBytes(plain.toPath()), Files.readAllBytes(file.toPath()));
        assertFalse(Arrays.equals(withScene, Files.readAllBytes(file.toPath())));
    }

    /**
     * Checks that the keyframes count for the limit of the size of a GLB.
     *
     * @throws Exception if the writer cannot be prepared.
     */
    @Test
    void write_whenAnimationsExceedGlbLimit_throwsGeometryDataException() throws Exception {
        final var times = new double[LONG_KEYFRAMES];
        final var values = new double[LONG_KEYFRAMES * 3];
        for (var i = 0; i < LONG_KEYFRAMES; i++) {
            times[i] = i;
            values[3 * i] = i;
        }
        final var scene = sceneWithTranslation(times, values);
        final var writer = new GLTFWriter(SceneTestSources.source(scene, List.of(exactChunk(scene))),
                tempDir.resolve("limit.glb").toFile());
        writer.setScene(scene);
        writer.setMaxGlbLength(LONG_KEYFRAMES);

        final var error = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(error.getMessage().contains("4 GiB"), error.getMessage());
    }

    /**
     * Checks that a value that does not fit in a float is a data error.
     *
     * @throws Exception if the writer cannot be prepared.
     */
    @Test
    void write_whenAnimatedValueDoesNotFitInFloat_throwsGeometryDataException() throws Exception {
        final var scene = sceneWithTranslation(new double[]{0.0, 1.0}, new double[]{0.0, 0.0, 0.0, 1e39, 0.0, 0.0});
        final var writer = new GLTFWriter(SceneTestSources.source(scene, List.of(exactChunk(scene))),
                tempDir.resolve("huge.glb").toFile());
        writer.setScene(scene);

        final var error = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(error.getCause() instanceof IllegalArgumentException, String.valueOf(error.getCause()));
    }

    /**
     * Checks that a simplified mesh is written with its scene.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierAndSceneAreSet_writesFewerTrianglesAndTheScene() throws Exception {
        final var scene = exactScene();
        final var chunk = SimplifierTestData.grid(0.0f);
        chunk.setNode(scene.getNode(1));
        final var file = tempDir.resolve("simplified.glb").toFile();
        final var writer = new GLTFWriter(SceneTestSources.source(scene, List.of(chunk)), file);
        writer.setScene(scene);
        writer.setSimplifier(SimplifierTestData.simplifier());

        writer.write();

        final var triangles = SimplifierTestData.triangles(new GLTFReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
        try (var reader = (GLTFReader) SceneTestSources.animatedReader(file)) {
            SceneTestSources.readAll(reader);
            assertEquals(1, reader.getScene().getAnimations().size());
        }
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
        final var vertexWriter = new GLTFWriter(SceneTestSources.source(null, chunks), output);
        vertexWriter.setListener(writerListener);
        vertexWriter.setScene(scene);

        vertexWriter.write();

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_ANIMATIONS), vertexWriter.getLostFeatures());
        verify(writerListener).onFeatureLost(vertexWriter, GeometryFeature.VERTEX_ANIMATIONS);
        assertFalse(output.toString(StandardCharsets.ISO_8859_1).contains("\"animations\""));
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
        final var vertexWriter = new GLTFWriter(SceneTestSources.source(null, List.of(chunk)), output);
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
        final var vertexWriter = new GLTFWriter(SceneTestSources.source(null, List.of(chunk)), output);
        vertexWriter.setScene(scene);
        vertexWriter.setStrict(true);

        final var exception = assertThrows(LostDataException.class, vertexWriter::write);

        assertEquals(GeometryFeature.VERTEX_ANIMATIONS, exception.getFeature());
    }

    /**
     * Creates a glTF file with a triangle whose texture is an external image, in its own folder.
     *
     * @return created file.
     * @throws Exception never happens.
     */
    private File gltfWithExternalImage() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("external"));
        assertTrue(ImageIO.write(new BufferedImage(IMAGE_SIZE, IMAGE_SIZE, BufferedImage.TYPE_INT_RGB), "png",
                folder.resolve(EXTERNAL_IMAGE).toFile()));
        final var data = ByteBuffer.allocate(TRIANGLE_BYTES + TRIANGLE_UV_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        data.putFloat(TRIANGLE_BYTES / 3, 1.0f).putFloat(TRIANGLE_BYTES - 2 * Float.BYTES, 1.0f);
        Files.write(folder.resolve("data.bin"), data.array());
        final var result = folder.resolve("source.gltf");
        Files.writeString(result, "{\"asset\":{\"version\":\"2.0\"},\"buffers\":[{\"byteLength\":60,\"uri\":"
                + "\"data.bin\"}],\"bufferViews\":[{\"buffer\":0,\"byteLength\":36},{\"buffer\":0,"
                + "\"byteOffset\":36,\"byteLength\":24}],\"accessors\":[{\"bufferView\":0,\"componentType\":5126,"
                + "\"count\":3,\"type\":\"VEC3\"},{\"bufferView\":1,\"componentType\":5126,\"count\":3,"
                + "\"type\":\"VEC2\"}],\"images\":[{\"uri\":\"my%20image.png\"}],\"textures\":[{\"source\":0}],"
                + "\"materials\":[{\"pbrMetallicRoughness\":{\"baseColorTexture\":{\"index\":0}}}],"
                + "\"meshes\":[{\"primitives\":[{\"attributes\":{\"POSITION\":0,\"TEXCOORD_0\":1},"
                + "\"material\":0}]}]}");
        return result.toFile();
    }

    /**
     * Creates a listener that gives a file for each image that is received, and accepts it.
     *
     * @return a listener.
     */
    private GeometryWriterListener imageListener() {
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> Files.createTempFile(tempDir, "received", ".img").toFile()).when(listener)
                .onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.getArgument(1)).when(listener)
                .onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        return listener;
    }

    /**
     * Reads every chunk of a file.
     *
     * @param file file in any format.
     * @return chunks.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> readAll(final File file) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (var reader = GeometryReader.create(file)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Creates a GLB from the OBJ with materials and textures.
     *
     * @return GLB file.
     * @throws Exception if writing fails.
     */
    private File texturedGlb() throws Exception {
        final var obj = copyTexturedObj();
        final var target = tempDir.resolve("textured.glb").toFile();
        try (var reader = new OBJReader(obj)) {
            new GLTFWriter(reader, target).write();
        }
        return target;
    }

    /**
     * Gets the declared length of a buffer.
     *
     * @param json  JSON document.
     * @param index index of the buffer.
     * @return declared length.
     */
    private static long lengthOfBuffer(final String json, final int index) {
        final var buffers = json.substring(json.indexOf("\"buffers\":["));
        var start = 0;
        for (var i = 0; i <= index; i++) {
            start = buffers.indexOf("\"byteLength\":", start) + "\"byteLength\":".length();
        }
        var end = start;
        while (Character.isDigit(buffers.charAt(end))) {
            end++;
        }
        return Long.parseLong(buffers.substring(start, end));
    }

    /**
     * Finds an array within another.
     *
     * @param data   array to search.
     * @param target array to find.
     * @return index of the first match, or -1.
     */
    private static int indexOf(final byte[] data, final byte[] target) {
        for (var i = 0; i + target.length <= data.length; i++) {
            if (data[i] == target[0] && Arrays.equals(data, i, i + target.length, target, 0, target.length)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Checks that a document is well-formed JSON.
     *
     * @param json bytes of the document.
     * @throws Exception if it is not valid.
     */
    private void parse(final byte[] json) throws Exception {
        final var file = Files.createTempFile(checkDir, "check", ".json").toFile();
        Files.write(file.toPath(), json);
        final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        final var parser = new JsonParser(fileAccess, 0, json.length);
        parser.skipValue();
        parser.endDocument();
        fileAccess.close();
    }

    /**
     * Writes an OBJ with a material that has a texture.
     *
     * @param name  name of the files.
     * @param image name of the image of the material.
     * @return OBJ file.
     * @throws IOException if the files cannot be written.
     */
    private File writeObj(final String name, final String image) throws IOException {
        Files.writeString(tempDir.resolve(name + ".mtl"), "newmtl m\nKd 1 1 1\nmap_Kd " + image + "\n");
        final var obj = tempDir.resolve(name + ".obj");
        Files.writeString(obj, "mtllib " + name + ".mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3\n");
        return obj.toFile();
    }

    /**
     * Copies the OBJ with materials and its library and image to a folder.
     *
     * @return copied OBJ file.
     * @throws IOException if the files cannot be copied.
     */
    private File copyTexturedObj() throws IOException {
        final var folder = Files.createDirectories(tempDir.resolve("textured"));
        Files.copy(TestFiles.get("obj/" + TEXTURED_MTL).toPath(), folder.resolve(TEXTURED_MTL),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), folder.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);
        return Files.copy(TestFiles.get("obj/" + TEXTURED_OBJ).toPath(), folder.resolve(TEXTURED_OBJ),
                StandardCopyOption.REPLACE_EXISTING).toFile();
    }

    /**
     * Converts the OBJ with materials to a binary or JSON file with embedded images.
     *
     * @param binary true to convert to binary, false to convert to JSON.
     * @return converted file.
     * @throws Exception if the conversion fails.
     */
    private File convertTextured(final boolean binary) throws Exception {
        final var obj = copyTexturedObj();
        final var target = tempDir.resolve("converted-" + binary + (binary ? ".bin3" : ".json")).toFile();
        final var listener = mock(GeometryWriterListener.class);
        doReturn(new File(obj.getParentFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), any());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return new File(obj.getParentFile(), JPEG_IMAGE);
        }).when(listener).onValidateTexture(any(), any());
        try (var reader = new OBJReader(obj)) {
            if (binary) {
                new BinaryWriter(reader, target, listener).write();
            } else {
                try (var out = Files.newOutputStream(target.toPath())) {
                    new JsonWriter(reader, out, listener).write();
                }
            }
        }
        return target;
    }

    /**
     * Creates a reader that returns chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     */
    private static GeometryReader createReader(final DataChunk... chunks) {
        final var reader = mock(GeometryReader.class);
        final var iterator = Arrays.asList(chunks).iterator();
        try {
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
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        return reader;
    }

    /**
     * Creates a scene that glTF holds exactly: two nodes, a camera, a material and one animation.
     *
     * @return a new scene.
     */
    private static Scene exactScene() {
        final var builder = new Scene.Builder();
        builder.addCamera(SceneCamera.perspective("camera", CAMERA_VALUES[0], CAMERA_VALUES[1], CAMERA_VALUES[2],
                CAMERA_VALUES[3]));
        builder.addNode("root", Scene.NO_PARENT, NodeTransform.ofTranslationRotationScale(
                new double[]{1.0, 2.0, 3.0}, null, null));
        builder.addNode("child", 0, NodeTransform.ofTranslationRotationScale(
                new double[]{0.0, 1.0, 0.0}, new double[]{0.6, 0.0, 0.0, 0.8}, null));
        builder.setNodeCamera(1, 0);
        final var material = new Material();
        material.setBaseColor(FACTORS[0], FACTORS[1], FACTORS[2], 1.0f);
        material.setEmissiveColor(FACTORS[0], FACTORS[1], FACTORS[3]);
        material.setMetallicFactor(FACTORS[0]);
        builder.addMaterial(material);
        final var times = new double[]{0.0, 1.0, EXACT_DURATION};
        builder.addAnimation(new Animation("move", List.of(
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), times,
                        new double[]{0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 2.0, 1.0, 0.0}),
                AnimationChannel.cubicSpline(AnimationTarget.of(AnimationChannel.Property.ROTATION, 1), times,
                        new double[]{1.0, 0.0, 0.0, 0.0, 0.8, 0.6, 0.0, 0.0, 0.6, 0.0, 0.8, 0.0},
                        new double[12], new double[12]),
                AnimationChannel.step(AnimationTarget.of(AnimationChannel.Property.VISIBILITY, 1), times,
                        new double[]{1.0, 0.0, 1.0}),
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.BASE_COLOR, 0), times,
                        new double[]{0.5, 0.25, 0.75, 1.0, 0.0, 0.0, 0.0, 1.0, 1.0, 1.0, 1.0, 1.0}),
                AnimationChannel.linear(AnimationTarget.of(AnimationChannel.Property.EMISSIVE_COLOR, 0), times,
                        new double[]{0.5, 0.25, 0.125, 2.0, 0.0, 0.0, 0.0, 0.0, 1.0}))));
        return builder.build();
    }

    /**
     * Creates a scene with one node whose translation is animated.
     *
     * @param times  times of the keyframes.
     * @param values translations.
     * @return a new scene.
     */
    private static Scene sceneWithTranslation(final double[] times, final double[] values) {
        final var builder = new Scene.Builder();
        builder.addNode("root", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addMaterial(new Material());
        builder.addAnimation(new Animation("move", List.of(AnimationChannel.linear(
                AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0), times, values))));
        return builder.build();
    }

    /**
     * Creates a triangle of the first node and material of a scene.
     *
     * @param scene scene.
     * @return a new chunk.
     */
    private static DataChunk exactChunk(final Scene scene) {
        final var chunk = triangle(0.0f);
        chunk.setNode(scene.getNode(0));
        chunk.setMaterial(scene.getMaterials().getFirst());
        return chunk;
    }

    /**
     * Checks the hierarchy, animations, colours, camera and morph weights of the sample scene read from a file.
     *
     * @param scene original scene.
     * @param file  written file.
     * @throws Exception if reading fails.
     */
    private static void assertSampleScene(final Scene scene, final File file) throws Exception {
        try (var reader = (GLTFReader) SceneTestSources.animatedReader(file)) {
            SceneTestSources.readAll(reader);
            final var read = reader.getScene();
            final var animations = read.getAnimations();
            assertEquals(Arrays.asList("walk \u00f1", null, "parts"),
                    animations.stream().map(Animation::getName).toList());
            assertEquals(scene.getAnimations().getFirst().getDuration(), animations.getFirst().getDuration());
            final var nodes = read.getNodes().stream().filter(node -> node.getName() != null)
                    .collect(Collectors.toMap(SceneNode::getName, SceneNode::getIndex, (first, second) -> first));
            final var expectedPose = new ScenePose(scene);
            final var actualPose = new ScenePose(read);
            // the materials and cameras are animated by the second animation, which keeps its position
            final var readOfOriginal = new int[]{0, 1};
            for (final var index : readOfOriginal) {
                final var expectedSampler = new AnimationSampler(scene, scene.getAnimations().get(index));
                final var actualSampler = new AnimationSampler(read, animations.get(index));
                for (final var time : COMPARED_TIMES) {
                    expectedPose.reset();
                    actualPose.reset();
                    expectedSampler.sample(time, expectedPose);
                    actualSampler.sample(time, actualPose);
                    for (final var node : scene.getNodes()) {
                        // the operations node has shear, which is approximated
                        if (node.getName() != null && node.getIndex() != SceneSamples.OPERATIONS_NODE) {
                            assertSameNode(expectedPose, node.getIndex(), actualPose, nodes.get(node.getName()));
                        }
                    }
                    assertSameColor(expectedPose, actualPose, AnimationChannel.Property.BASE_COLOR, 0);
                    assertSameColor(expectedPose, actualPose, AnimationChannel.Property.EMISSIVE_COLOR, 1);
                    assertEquals(expectedPose.getCameraParameter(0,
                                    AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW),
                            actualPose.getCameraParameter(0, AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW),
                            COMPARED_TOLERANCE);
                }
            }
            final var weights = read.getNode(nodes.get("morph")).getMorphWeights();
            assertArrayEquals(scene.getNode(SceneSamples.MORPH_NODE).getMorphWeights(), weights,
                    COMPARED_TOLERANCE);
        }
    }

    /**
     * Checks the global matrix, visibility and morph weights of a node in two poses.
     *
     * @param expected     expected pose.
     * @param expectedNode node in the expected pose.
     * @param actual       actual pose.
     * @param actualNode   node in the actual pose.
     */
    private static void assertSameNode(final ScenePose expected, final int expectedNode, final ScenePose actual,
                                       final int actualNode) {
        final var first = new float[MATRIX_LENGTH];
        final var second = new float[MATRIX_LENGTH];
        expected.getGlobalMatrix(expectedNode, first, 0);
        actual.getGlobalMatrix(actualNode, second, 0);
        assertArrayEquals(first, second, COMPARED_TOLERANCE);
        assertEquals(expected.isGlobalVisible(expectedNode), actual.isGlobalVisible(actualNode));
        final var expectedWeights = new float[expected.getMorphTargetCount(expectedNode)];
        final var actualWeights = new float[actual.getMorphTargetCount(actualNode)];
        expected.getMorphWeights(expectedNode, expectedWeights, 0);
        actual.getMorphWeights(actualNode, actualWeights, 0);
        assertArrayEquals(expectedWeights, actualWeights, COMPARED_TOLERANCE);
    }

    /**
     * Checks a colour of a material in two poses.
     *
     * @param expected expected pose.
     * @param actual   actual pose.
     * @param property colour.
     * @param material index of the material.
     */
    private static void assertSameColor(final ScenePose expected, final ScenePose actual,
                                        final AnimationChannel.Property property, final int material) {
        final var first = new float[RGBA_LENGTH];
        final var second = new float[RGBA_LENGTH];
        expected.getMaterialColor(material, property, first, 0);
        actual.getMaterialColor(material, property, second, 0);
        assertArrayEquals(first, second, COMPARED_TOLERANCE);
    }

    /**
     * Creates a triangle chunk.
     *
     * @param dx displacement along X.
     * @return chunk with one triangle.
     */
    private static DataChunk triangle(final float dx) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{dx, 0, 0, dx + 1, 0, 0, dx, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return chunk;
    }

    /**
     * Parts of a GLB.
     */
    private static final class Glb {

        /**
         * Magic number.
         */
        private int magic;

        /**
         * Version.
         */
        private int version;

        /**
         * Length declared by the header.
         */
        private long totalLength;

        /**
         * Content of the JSON chunk, with padding.
         */
        private byte[] json;

        /**
         * Content of the binary chunk, with padding, empty if there is none.
         */
        private byte[] bin = new byte[0];

        /**
         * Splits a GLB.
         *
         * @param data bytes of the file.
         * @return parts of the file.
         */
        static Glb of(final byte[] data) {
            final var buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
            final var result = new Glb();
            result.magic = buffer.getInt();
            result.version = buffer.getInt();
            result.totalLength = Integer.toUnsignedLong(buffer.getInt());
            assertEquals(GLTFFormat.GLB_CHUNK_TYPE_JSON, buffer.getInt(HEADERS - 4));
            final var jsonLength = buffer.getInt(HEADERS - 8);
            result.json = Arrays.copyOfRange(data, HEADERS, HEADERS + jsonLength);
            final var next = HEADERS + jsonLength;
            if (next < data.length) {
                final var binLength = buffer.getInt(next);
                assertEquals(GLTFFormat.GLB_CHUNK_TYPE_BIN, buffer.getInt(next + 4));
                result.bin = Arrays.copyOfRange(data, next + 8, next + 8 + binLength);
                assertEquals(next + 8 + binLength, data.length);
            }
            return result;
        }

        /**
         * Gets the JSON as text.
         *
         * @return JSON text.
         */
        String jsonText() {
            return new String(json, StandardCharsets.UTF_8).stripTrailing();
        }
    }
}
