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

import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;

import java.io.File;
import java.io.IOException;
import java.io.Serial;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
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
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link MeshWriterBinary}.
 */
class MeshWriterBinaryTest {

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
     * Name of the output file of tests that do not use its content.
     */
    private static final String OUTPUT_NAME = "output.bin";

    /**
     * A version that is not supported.
     */
    private static final byte UNSUPPORTED_VERSION = 4;

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 1234L;

    /**
     * Maximum number of vertices addressed by 16-bit indices.
     */
    private static final int MAX_16_BIT_VERTICES = 65535;

    /**
     * Number of vertices that needs 32-bit indices.
     */
    private static final int WIDE_VERTICES = 65536;

    /**
     * Number of vertices of small chunks.
     */
    private static final int SMALL_VERTICES = 12;

    /**
     * Range of random coordinates.
     */
    private static final float COORDINATE_RANGE = 100.0f;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR_VALUE = 255;

    /**
     * Number of components of an RGB colour.
     */
    private static final int RGB = 3;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA = 4;

    /**
     * Number of textures referred by the full material.
     */
    private static final int TEXTURE_COUNT = 5;

    /**
     * Number of chunks that exceed the initial capacity of the table of contents.
     */
    private static final int MANY_CHUNKS = 40;

    /**
     * Number of chunks of the test of shared materials.
     */
    private static final int THREE_CHUNKS = 3;

    /**
     * Number of entries of a file with two chunks and a material.
     */
    private static final int CHUNKS_AND_MATERIAL = 3;

    /**
     * Number of entries of a file with a chunk, a material and a texture.
     */
    private static final int CHUNK_MATERIAL_TEXTURE = 3;

    /**
     * Id of the textures written by tests of textures.
     */
    private static final int TEXTURE_ID = 7;

    /**
     * Width of the textures.
     */
    private static final int TEXTURE_WIDTH = 640;

    /**
     * Height of the textures.
     */
    private static final int TEXTURE_HEIGHT = 480;

    /**
     * Number of bytes of the images.
     */
    private static final int IMAGE_SIZE = 100;

    /**
     * Size of a file that exists before being overwritten.
     */
    private static final int EXISTING_FILE_SIZE = 1_000_000;

    /**
     * Limit of the bounding box of a chunk without vertices.
     */
    private static final float EMPTY_BOX = 5.0f;

    /**
     * Id of the full material.
     */
    private static final int MATERIAL_ID = 3;

    /**
     * Specular coefficient of the full material.
     */
    private static final float SPECULAR_COEFFICIENT = 0.75f;

    /**
     * Red component of the ambient colour of the full material.
     */
    private static final short AMBIENT_RED = 1;

    /**
     * Green component of the ambient colour of the full material.
     */
    private static final short AMBIENT_GREEN = 2;

    /**
     * Blue component of the ambient colour of the full material.
     */
    private static final short AMBIENT_BLUE = 3;

    /**
     * Red component of the diffuse colour of the full material.
     */
    private static final short DIFFUSE_RED = 4;

    /**
     * Green component of the diffuse colour of the full material.
     */
    private static final short DIFFUSE_GREEN = 5;

    /**
     * Blue component of the diffuse colour of the full material.
     */
    private static final short DIFFUSE_BLUE = 6;

    /**
     * Red component of the specular colour of the full material.
     */
    private static final short SPECULAR_RED = 7;

    /**
     * Green component of the specular colour of the full material.
     */
    private static final short SPECULAR_GREEN = 8;

    /**
     * Id of the alpha texture of the full material.
     */
    private static final int ALPHA_TEXTURE_ID = 3;

    /**
     * Id of the bump texture of the full material.
     */
    private static final int BUMP_TEXTURE_ID = 4;

    /**
     * Transparency of the full material.
     */
    private static final int TRANSPARENCY = 200;

    /**
     * Mask to keep 16 bits.
     */
    private static final int SHORT_MASK = 0xffff;

    /**
     * Mask to keep 32 bits.
     */
    private static final long INT_MASK = 0xffffffffL;

    /**
     * Magic bytes of binary v3 files.
     */
    private static final byte[] MAGIC = {(byte) 0x89, 'I', 'G', 'M', '\r', '\n', 0x1a, '\n'};

    /**
     * Version stored in the header.
     */
    private static final byte VERSION_THREE = 3;

    /**
     * Value of the byte order field for little-endian.
     */
    private static final byte LITTLE_ENDIAN_FLAG = 0;

    /**
     * Size of the header.
     */
    private static final int HEADER_SIZE = 80;

    /**
     * Size of an entry of the table of contents.
     */
    private static final int ENTRY_SIZE = 24;

    /**
     * Alignment of sections and arrays.
     */
    private static final int ALIGNMENT = 8;

    /**
     * Flag of the header indicating CRC32.
     */
    private static final int FLAG_CRC = 1;

    /**
     * Offset of the version in the header.
     */
    private static final int HEADER_VERSION_OFFSET = 8;

    /**
     * Offset of the byte order in the header.
     */
    private static final int HEADER_BYTE_ORDER_OFFSET = 9;

    /**
     * Offset of the flags in the header.
     */
    private static final int HEADER_FLAGS_OFFSET = 10;

    /**
     * Offset of the header size in the header.
     */
    private static final int HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the offset of the table of contents in the header.
     */
    private static final int HEADER_TOC_OFFSET_OFFSET = 16;

    /**
     * Offset of the file length in the header.
     */
    private static final int HEADER_LENGTH_OFFSET = 24;

    /**
     * Offset of the number of entries in the header.
     */
    private static final int HEADER_ENTRY_COUNT_OFFSET = 32;

    /**
     * Offset of the size of the entries in the header.
     */
    private static final int HEADER_ENTRY_SIZE_OFFSET = 36;

    /**
     * Offset of the number of chunks in the header.
     */
    private static final int HEADER_CHUNKS_OFFSET = 40;

    /**
     * Offset of the number of materials in the header.
     */
    private static final int HEADER_MATERIALS_OFFSET = 44;

    /**
     * Offset of the number of textures in the header.
     */
    private static final int HEADER_TEXTURES_OFFSET = 48;

    /**
     * Offset of the CRC32 of the table of contents in the header.
     */
    private static final int HEADER_TOC_CRC_OFFSET = 52;

    /**
     * Offset of the global bounding box in the header.
     */
    private static final int HEADER_BOX_OFFSET = 56;

    /**
     * Offset of the CRC32 in an entry.
     */
    private static final int ENTRY_CRC_OFFSET = 4;

    /**
     * Offset of the offset of the section in an entry.
     */
    private static final int ENTRY_OFFSET_OFFSET = 8;

    /**
     * Offset of the size of the section in an entry.
     */
    private static final int ENTRY_SIZE_OFFSET = 16;

    /**
     * Type of the sections of chunks.
     */
    private static final int SECTION_CHUNK = 1;

    /**
     * Type of the sections of materials.
     */
    private static final int SECTION_MATERIAL = 2;

    /**
     * Type of the sections of textures.
     */
    private static final int SECTION_TEXTURE = 3;

    /**
     * Primitive type of points.
     */
    private static final int PRIMITIVE_POINTS = 0;

    /**
     * Primitive type of triangles.
     */
    private static final int PRIMITIVE_TRIANGLES = 4;

    /**
     * Offset of the number of indices in a chunk.
     */
    private static final int CHUNK_INDEX_COUNT_OFFSET = 4;

    /**
     * Offset of the primitive type in a chunk.
     */
    private static final int CHUNK_PRIMITIVE_OFFSET = 8;

    /**
     * Offset of the material index in a chunk.
     */
    private static final int CHUNK_MATERIAL_OFFSET = 12;

    /**
     * Offset of the bounding box in a chunk.
     */
    private static final int CHUNK_BOX_OFFSET = 16;

    /**
     * Offset of the number of descriptors in a chunk.
     */
    private static final int CHUNK_ATTRIBUTE_COUNT_OFFSET = 40;

    /**
     * Offset of the size of a descriptor in a chunk.
     */
    private static final int CHUNK_DESCRIPTOR_SIZE_OFFSET = 44;

    /**
     * Offset of the first descriptor in a chunk.
     */
    private static final int CHUNK_DESCRIPTORS_OFFSET = 48;

    /**
     * Size of a descriptor.
     */
    private static final int DESCRIPTOR_SIZE = 32;

    /**
     * Offset of the component type in a descriptor.
     */
    private static final int DESCRIPTOR_TYPE_OFFSET = 4;

    /**
     * Offset of the number of components in a descriptor.
     */
    private static final int DESCRIPTOR_COMPONENTS_OFFSET = 8;

    /**
     * Offset of the offset of the array in a descriptor.
     */
    private static final int DESCRIPTOR_OFFSET_OFFSET = 16;

    /**
     * Offset of the size of the array in a descriptor.
     */
    private static final int DESCRIPTOR_SIZE_OFFSET = 24;

    /**
     * Semantic of positions.
     */
    private static final int SEMANTIC_POSITIONS = 1;

    /**
     * Semantic of normals.
     */
    private static final int SEMANTIC_NORMALS = 2;

    /**
     * Semantic of texture coordinates.
     */
    private static final int SEMANTIC_TEXTURE_COORDINATES = 3;

    /**
     * Semantic of colours.
     */
    private static final int SEMANTIC_COLORS = 4;

    /**
     * Semantic of indices.
     */
    private static final int SEMANTIC_INDICES = 5;

    /**
     * Component type of unsigned 16-bit integers.
     */
    private static final int TYPE_UNSIGNED_SHORT = 5123;

    /**
     * Component type of unsigned 32-bit integers.
     */
    private static final int TYPE_UNSIGNED_INT = 5125;

    /**
     * Size of the header of a texture section.
     */
    private static final int TEXTURE_HEADER_SIZE = 24;

    /**
     * Offset of the width in a texture section.
     */
    private static final int TEXTURE_WIDTH_OFFSET = 4;

    /**
     * Offset of the height in a texture section.
     */
    private static final int TEXTURE_HEIGHT_OFFSET = 8;

    /**
     * Offset of the size of the header in a texture section.
     */
    private static final int TEXTURE_HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the length of the image in a texture section.
     */
    private static final int TEXTURE_LENGTH_OFFSET = 16;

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
    void constructor_whenLoaderAndFile_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.bin").toFile();
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        final var writer = new MeshWriterBinary(loader, outF);

        assertTrue(writer.isReady());
        assertFalse(writer.isLocked());
        assertEquals(outF, writer.getFile());
        assertNull(writer.getStream());
        assertNull(writer.getListener());
        assertEquals(MeshWriterBinary.VERSION_3, writer.getVersion());
        assertEquals(MeshWriterBinary.VERSION, writer.getVersion());
        assertEquals(EndianType.LITTLE_ENDIAN_TYPE, writer.getEndianType());
        assertFalse(writer.isChecksumEnabled());
    }

    /**
     * Checks that a writer built with a listener has the expected initial state.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLoaderFileAndListener_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.bin").toFile();
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));
        final var listener = mock(MeshWriterListener.class);

        final var writer = new MeshWriterBinary(loader, outF, listener);

        assertTrue(writer.isReady());
        assertFalse(writer.isLocked());
        assertEquals(outF, writer.getFile());
        assertNull(writer.getStream());
        assertEquals(listener, writer.getListener());
    }

    /**
     * Checks that the listener can be set and retrieved.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setListener_whenNotLocked_setsListener() throws IOException, LockedException {
        final var outF = tempDir.resolve("booksBinary.bin").toFile();
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));
        final var listener = mock(MeshWriterListener.class);

        final var writer = new MeshWriterBinary(loader, outF);
        assertNull(writer.getListener());

        writer.setListener(listener);

        assertEquals(listener, writer.getListener());
    }

    /**
     * Checks that the version, the byte order and the checksum can be set.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the writer is locked.
     */
    @Test
    void setters_whenNotLocked_setValues() throws IOException, LockedException {
        final var writer = new MeshWriterBinary(new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE)),
                tempDir.resolve(OUTPUT_NAME).toFile());

        writer.setVersion(MeshWriterBinary.VERSION_2);
        writer.setEndianType(EndianType.BIG_ENDIAN_TYPE);
        writer.setChecksumEnabled(true);

        assertEquals(MeshWriterBinary.VERSION_2, writer.getVersion());
        assertEquals(EndianType.BIG_ENDIAN_TYPE, writer.getEndianType());
        assertTrue(writer.isChecksumEnabled());
    }

    /**
     * Checks that an unsupported version is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setVersion_whenUnsupported_throwsIllegalArgumentException() throws IOException {
        final var writer = new MeshWriterBinary(new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE)),
                tempDir.resolve(OUTPUT_NAME).toFile());

        assertThrows(IllegalArgumentException.class, () -> writer.setVersion(UNSUPPORTED_VERSION));
        assertEquals(MeshWriterBinary.VERSION_3, writer.getVersion());
    }

    /**
     * Checks that the options cannot be changed while the writer is writing.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LockedException   if the writer is locked.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws IOException, LockedException, LoaderException,
            NotReadyException {
        final var listener = mock(MeshWriterListener.class);
        final var failures = new ArrayList<AssertionError>();
        final var writer = new MeshWriterBinary(new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE)),
                tempDir.resolve(OUTPUT_NAME).toFile(), listener);
        doAnswer(invocation -> {
            try {
                assertThrows(LockedException.class, () -> writer.setVersion(MeshWriterBinary.VERSION_2));
                assertThrows(LockedException.class, () -> writer.setEndianType(EndianType.BIG_ENDIAN_TYPE));
                assertThrows(LockedException.class, () -> writer.setChecksumEnabled(true));
            } catch (final AssertionError e) {
                failures.add(e);
            }
            return null;
        }).when(listener).onWriteStart(any());

        writer.write();

        assertTrue(failures.isEmpty());
        assertEquals(MeshWriterBinary.VERSION_3, writer.getVersion());
        assertFalse(writer.isChecksumEnabled());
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
            "pitcher.obj", "potro.obj", "booksBinary.stl", "booksAscii.stl"})
    void write_whenMeshFileIsSupported_notifiesListenerWhileLocked(final String inputFile) throws IOException,
            LockedException, LoaderException, NotReadyException {
        final var outF = tempDir.resolve(inputFile + ".bin").toFile();
        final var loader = createLoader(new File(INPUT_FOLDER, inputFile));
        final var listener = createListener(Path.of(INPUT_FOLDER));
        final var lockFailures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        observeNotifications(listener, lockFailures, progresses);

        final var writer = new MeshWriterBinary(loader, outF);
        writer.setListener(listener);
        assertTrue(writer.isReady());

        writer.write();

        verify(listener).onWriteStart(writer);
        verify(listener).onWriteEnd(writer);
        assertFalse(writer.isLocked());

        assertTrue(lockFailures.isEmpty(), () -> "Writer was not locked during notifications: " + lockFailures);
        assertProgressIsValid(progresses);
        assertTrue(outF.exists());
        assertTrue(outF.delete());
    }

    /**
     * Checks that a writer without output file is not ready and cannot write.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenFileIsNull_throwsNotReadyException() throws IOException {
        final var loader = new LoaderPLY(new File(INPUT_FOLDER, PLY_FILE));

        final var writer = new MeshWriterBinary(loader, (File) null);

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that a writer without loader is not ready and cannot write.
     */
    @Test
    void write_whenLoaderIsNull_throwsNotReadyException() {
        final var writer = new MeshWriterBinary(null, tempDir.resolve(OUTPUT_NAME).toFile());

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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        final var writer = new MeshWriterBinary(new LoaderOBJ(objFile), out, listener);
        writer.write();

        assertTrue(out.length() > 0);
        verify(listener).onWriteStart(writer);
        verify(listener).onWriteEnd(writer);
        verify(listener, atLeastOnce()).onChunkAvailable(any(), any());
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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        final var writer = new MeshWriterBinary(new LoaderOBJ(objFile), out);
        writer.write();

        assertTrue(out.length() > 0);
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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new MeshWriterBinary(new LoaderOBJ(objFile), out, listener).write();

        assertTrue(out.length() > 0);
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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new MeshWriterBinary(new LoaderOBJ(objFile), out, listener).write();

        assertTrue(out.length() > 0);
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
        final var writer = new MeshWriterBinary(new LoaderOBJ(objFile), tempDir.resolve(OUTPUT_NAME).toFile(),
                listener);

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

        new MeshWriterBinary(new LoaderOBJ(objFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new MeshWriterBinary(new LoaderBinary(binaryFile), out, listener).write();

        assertTrue(out.length() > 0);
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

        new MeshWriterBinary(new LoaderBinary(binaryFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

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

        new MeshWriterBinary(new LoaderBinary(binaryFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_DATA_AVAILABLE) > 0);
        verify(listener, never()).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that a converted file that does not exist is still notified as processed.
     *
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if the mesh cannot be loaded.
     * @throws NotReadyException if the writer is not ready.
     * @throws LockedException   if the writer is locked.
     */
    @Test
    void write_whenConvertedFileDoesNotExist_notifiesTextureDataProcessed() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(tempDir.resolve("missing.jpg").toFile()).when(listener)
                .onTextureDataAvailable(any(), any(), anyInt(), anyInt());

        new MeshWriterBinary(new LoaderBinary(binaryFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_DATA_PROCESSED) > 0);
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
    void write_whenSourceIsBinaryWithTexturesAndNoListener_writesFile() throws IOException, LoaderException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new MeshWriterBinary(new LoaderBinary(binaryFile), out).write();

        assertTrue(out.length() > 0);
    }

    /**
     * Checks that I/O errors opening the output file are propagated by the writer and that the writer is unlocked.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenFileCannotBeOpened_throwsIOException() throws IOException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var folder = tempDir.resolve("folder").toFile();
        assertTrue(folder.mkdir());

        final var writer = new MeshWriterBinary(new LoaderOBJ(objFile), folder);

        assertThrows(IOException.class, writer::write);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that malformed mesh content makes the writer fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenMeshContentIsMalformed_throwsException() throws IOException {
        final var objFile = createObjWithAllTextureMaps(MALFORMED_OBJ_LINES);

        final var writer = new MeshWriterBinary(new LoaderOBJ(objFile), tempDir.resolve(OUTPUT_NAME).toFile());

        assertThrows(Exception.class, writer::write);
    }

    /**
     * Checks that a chunk with more vertices than 16-bit indices can address is written as version 3 and read back
     * without loss, in both byte orders, with and without CRC32.
     *
     * @param endianType byte order of the file.
     * @param checksum   true to write CRC32.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} - endianType = {0}, checksum = {1}")
    @CsvSource({"LITTLE_ENDIAN_TYPE,false", "LITTLE_ENDIAN_TYPE,true", "BIG_ENDIAN_TYPE,false",
            "BIG_ENDIAN_TYPE,true"})
    void write_whenChunkHasMoreThan65535Vertices_roundTripsWithoutLoss(
            final EndianType endianType, final boolean checksum) throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var chunk = createChunk(randomizer, WIDE_VERTICES, RGB, true);
        chunk.setMaterial(createFullMaterial());
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var image = writeImage("image.jpg");
        final var writer = createWriter(outF, List.of(chunk), writerRef -> {
            for (var i = 0; i < TEXTURE_COUNT; i++) {
                writerRef.processTextureFile(createTexture(i), image);
            }
        });
        writer.setEndianType(endianType);
        writer.setChecksumEnabled(checksum);

        writer.write();

        assertFalse(writer.isLocked());
        final var textureFiles = new ArrayList<File>();
        final var binaryListener = createBinaryListener(textureFiles);
        try (final var loader = new LoaderBinary(outF, binaryListener)) {
            assertEquals(MeshFormat.MESH_FORMAT_BINARY3, loader.getMeshFormat());
            final var it = loader.load();
            assertTrue(it.hasNext());
            final var read = it.next();
            assertFalse(it.hasNext());

            assertChunkEquals(chunk, read);
            assertMaterialEquals(chunk.getMaterial(), read.getMaterial());
        }
        assertEquals(TEXTURE_COUNT, textureFiles.size());
        for (final var textureFile : textureFiles) {
            assertArrayEquals(Files.readAllBytes(image.toPath()), Files.readAllBytes(textureFile.toPath()));
        }
    }

    /**
     * Checks that a chunk with 65535 vertices uses 16-bit indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkHas65535Vertices_uses16BitIndices() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), MAX_16_BIT_VERTICES, RGB, true);
        final var outF = write(chunk);

        final var file = new V3File(outF);
        final var section = file.entryOffset(0);
        final var indices = file.descriptor(section, SEMANTIC_INDICES);

        assertEquals(TYPE_UNSIGNED_SHORT, file.getInt(indices + DESCRIPTOR_TYPE_OFFSET));
        assertEquals((long) chunk.getIndicesData().length * Short.BYTES,
                file.getLong(indices + DESCRIPTOR_SIZE_OFFSET));
        assertChunkEquals(chunk, readFirstChunk(outF));
    }

    /**
     * Checks that a chunk with 65536 vertices uses 32-bit indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkHas65536Vertices_uses32BitIndices() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), WIDE_VERTICES, RGB, true);
        final var outF = write(chunk);

        final var file = new V3File(outF);
        final var section = file.entryOffset(0);
        final var indices = file.descriptor(section, SEMANTIC_INDICES);

        assertEquals(TYPE_UNSIGNED_INT, file.getInt(indices + DESCRIPTOR_TYPE_OFFSET));
        assertEquals((long) chunk.getIndicesData().length * Integer.BYTES,
                file.getLong(indices + DESCRIPTOR_SIZE_OFFSET));
    }

    /**
     * Checks that the header and the table of contents have the documented content, read with literal offsets.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSeveralChunks_writesHeaderAndTableOfContents() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var first = createChunk(randomizer, SMALL_VERTICES, RGB, true);
        final var second = createChunk(randomizer, SMALL_VERTICES, RGB, false);
        second.setMaterial(createFullMaterial());
        final var outF = write(first, second);

        final var bytes = Files.readAllBytes(outF.toPath());
        final var file = new V3File(outF);

        assertArrayEquals(MAGIC, Arrays.copyOf(bytes, MAGIC.length));
        assertEquals(VERSION_THREE, bytes[HEADER_VERSION_OFFSET]);
        assertEquals(LITTLE_ENDIAN_FLAG, bytes[HEADER_BYTE_ORDER_OFFSET]);
        assertEquals(0, file.getShort(HEADER_FLAGS_OFFSET));
        assertEquals(HEADER_SIZE, file.getInt(HEADER_SIZE_OFFSET));
        assertEquals(bytes.length, file.getLong(HEADER_LENGTH_OFFSET));
        assertEquals(CHUNKS_AND_MATERIAL, file.getInt(HEADER_ENTRY_COUNT_OFFSET));
        assertEquals(ENTRY_SIZE, file.getInt(HEADER_ENTRY_SIZE_OFFSET));
        assertEquals(2, file.getInt(HEADER_CHUNKS_OFFSET));
        assertEquals(1, file.getInt(HEADER_MATERIALS_OFFSET));
        assertEquals(0, file.getInt(HEADER_TEXTURES_OFFSET));
        assertEquals(0, file.getInt(HEADER_TOC_CRC_OFFSET));

        final var tocOffset = file.getLong(HEADER_TOC_OFFSET_OFFSET);
        assertEquals(bytes.length - (long) CHUNKS_AND_MATERIAL * ENTRY_SIZE, tocOffset);
        assertEquals(0, tocOffset % ALIGNMENT);

        final var expectedTypes = new int[]{SECTION_CHUNK, SECTION_CHUNK, SECTION_MATERIAL};
        var previousEnd = (long) HEADER_SIZE;
        for (var i = 0; i < CHUNKS_AND_MATERIAL; i++) {
            final var entry = tocOffset + (long) i * ENTRY_SIZE;
            assertEquals(expectedTypes[i], file.getInt(entry));
            assertEquals(0, file.getInt(entry + ENTRY_CRC_OFFSET));
            final var offset = file.getLong(entry + ENTRY_OFFSET_OFFSET);
            final var size = file.getLong(entry + ENTRY_SIZE_OFFSET);
            assertEquals(0, offset % ALIGNMENT);
            assertTrue(offset >= previousEnd);
            assertTrue(offset + size <= tocOffset);
            previousEnd = offset + size;
        }

        final var box = new float[]{
                Math.min(first.getMinX(), second.getMinX()), Math.min(first.getMinY(), second.getMinY()),
                Math.min(first.getMinZ(), second.getMinZ()), Math.max(first.getMaxX(), second.getMaxX()),
                Math.max(first.getMaxY(), second.getMaxY()), Math.max(first.getMaxZ(), second.getMaxZ())};
        for (var i = 0; i < box.length; i++) {
            assertEquals(box[i], file.getFloat(HEADER_BOX_OFFSET + (long) i * Float.BYTES), 0.0f);
        }

        final var section = file.entryOffset(0);
        assertEquals(SMALL_VERTICES, file.getInt(section));
        assertEquals(first.getIndicesData().length, file.getInt(section + CHUNK_INDEX_COUNT_OFFSET));
        assertEquals(PRIMITIVE_TRIANGLES, file.getInt(section + CHUNK_PRIMITIVE_OFFSET));
        assertEquals(-1, file.getInt(section + CHUNK_MATERIAL_OFFSET));
        assertEquals(first.getMinX(), file.getFloat(section + CHUNK_BOX_OFFSET), 0.0f);
        assertEquals(first.getMaxZ(), file.getFloat(section + CHUNK_BOX_OFFSET + 5L * Float.BYTES), 0.0f);
        assertEquals(DESCRIPTOR_SIZE, file.getInt(section + CHUNK_DESCRIPTOR_SIZE_OFFSET));

        final var secondSection = file.entryOffset(1);
        assertEquals(PRIMITIVE_POINTS, file.getInt(secondSection + CHUNK_PRIMITIVE_OFFSET));
        assertEquals(0, file.getInt(secondSection + CHUNK_INDEX_COUNT_OFFSET));
        assertEquals(0, file.getInt(secondSection + CHUNK_MATERIAL_OFFSET));
        assertEquals(MATERIAL_ID, file.getInt(file.entryOffset(2)));
    }

    /**
     * Checks that every array is aligned and can be read through views of the mapped file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkHasEveryArray_arraysAreAlignedAndUsableThroughViews() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), WIDE_VERTICES, RGBA, true);
        final var outF = write(chunk);
        final var file = new V3File(outF);
        final var section = file.entryOffset(0);

        try (var channel = FileChannel.open(outF.toPath(), StandardOpenOption.READ)) {
            final var mapped = channel.map(FileChannel.MapMode.READ_ONLY, 0, channel.size())
                    .order(ByteOrder.LITTLE_ENDIAN);

            assertFloatArray(mapped, file, section, SEMANTIC_POSITIONS, chunk.getVerticesCoordinatesData());
            assertFloatArray(mapped, file, section, SEMANTIC_NORMALS, chunk.getNormalsData());
            assertFloatArray(mapped, file, section, SEMANTIC_TEXTURE_COORDINATES,
                    chunk.getTextureCoordinatesData());

            final var colors = file.descriptor(section, SEMANTIC_COLORS);
            assertEquals(RGBA, file.getInt(colors + DESCRIPTOR_COMPONENTS_OFFSET));
            final var colorOffset = section + file.getLong(colors + DESCRIPTOR_OFFSET_OFFSET);
            assertEquals(0, colorOffset % ALIGNMENT);
            final var expectedColors = chunk.getColorData();
            for (var i = 0; i < expectedColors.length; i++) {
                assertEquals(expectedColors[i], mapped.get((int) colorOffset + i) & MAX_COLOR_VALUE);
            }

            final var indices = file.descriptor(section, SEMANTIC_INDICES);
            final var indexOffset = section + file.getLong(indices + DESCRIPTOR_OFFSET_OFFSET);
            assertEquals(0, indexOffset % ALIGNMENT);
            final var view = mapped.slice((int) indexOffset, (int) file.getLong(indices + DESCRIPTOR_SIZE_OFFSET))
                    .order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            final var actual = new int[view.remaining()];
            view.get(actual);
            assertArrayEquals(chunk.getIndicesData(), actual);
        }
    }

    /**
     * Checks that materials are stored once by content, even if chunks use different instances.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunksShareMaterial_storesItOnce() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var chunks = new DataChunk[THREE_CHUNKS];
        for (var i = 0; i < chunks.length; i++) {
            chunks[i] = createChunk(randomizer, SMALL_VERTICES, RGB, true);
            chunks[i].setMaterial(createFullMaterial());
        }
        final var other = createFullMaterial();
        other.setId(other.getId() + 1);
        chunks[2].setMaterial(other);

        final var outF = write(chunks);
        final var file = new V3File(outF);

        assertEquals(2, file.getInt(HEADER_MATERIALS_OFFSET));
        assertEquals(0, file.getInt(file.entryOffset(0) + CHUNK_MATERIAL_OFFSET));
        assertEquals(0, file.getInt(file.entryOffset(1) + CHUNK_MATERIAL_OFFSET));
        assertEquals(1, file.getInt(file.entryOffset(2) + CHUNK_MATERIAL_OFFSET));

        try (final var loader = new LoaderBinary(outF)) {
            final var it = loader.load();
            final var a = it.next();
            final var b = it.next();
            final var c = it.next();
            assertSame(a.getMaterial(), b.getMaterial());
            assertNotSame(a.getMaterial(), c.getMaterial());
            assertEquals(other.getId(), c.getMaterial().getId());
        }
    }

    /**
     * Checks that CRC32 of the sections and of the table of contents are the ones of their bytes.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChecksumEnabled_writesCrcOfEverySection() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var chunk = createChunk(randomizer, SMALL_VERTICES, RGB, true);
        chunk.setMaterial(createFullMaterial());
        final var image = writeImage("image.jpg");
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk),
                writerRef -> writerRef.processTextureFile(createTexture(0), image));
        writer.setChecksumEnabled(true);

        writer.write();

        final var bytes = Files.readAllBytes(outF.toPath());
        final var file = new V3File(outF);
        assertEquals(1, file.getShort(HEADER_FLAGS_OFFSET) & FLAG_CRC);
        final var tocOffset = (int) file.getLong(HEADER_TOC_OFFSET_OFFSET);
        final var entries = file.getInt(HEADER_ENTRY_COUNT_OFFSET);
        assertEquals(CHUNK_MATERIAL_TEXTURE, entries);
        assertEquals(crc(bytes, tocOffset, entries * ENTRY_SIZE), file.getInt(HEADER_TOC_CRC_OFFSET) & INT_MASK);
        for (var i = 0; i < entries; i++) {
            final var entry = tocOffset + (long) i * ENTRY_SIZE;
            final var offset = (int) file.getLong(entry + ENTRY_OFFSET_OFFSET);
            final var size = (int) file.getLong(entry + ENTRY_SIZE_OFFSET);
            assertEquals(crc(bytes, offset, size), file.getInt(entry + ENTRY_CRC_OFFSET) & INT_MASK);
        }
    }

    /**
     * Checks that textures are stored as sections after the header, before the chunks, with the image of the file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTextureArrives_storesItAsSection() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var image = writeImage("image.jpg");
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), writerRef -> {
            writerRef.processTextureFile(createTexture(TEXTURE_ID), image);
            writerRef.processTextureFile(createTexture(TEXTURE_ID), tempDir.resolve("missing.jpg").toFile());
        });

        writer.write();

        final var file = new V3File(outF);
        assertEquals(1, file.getInt(HEADER_TEXTURES_OFFSET));
        final var section = file.entryOffset(1);
        assertEquals(SECTION_TEXTURE, file.getInt(file.entryPosition(1)));
        assertTrue(section < file.entryOffset(0));
        assertEquals(TEXTURE_ID, file.getInt(section));
        assertEquals(TEXTURE_WIDTH, file.getInt(section + TEXTURE_WIDTH_OFFSET));
        assertEquals(TEXTURE_HEIGHT, file.getInt(section + TEXTURE_HEIGHT_OFFSET));
        assertEquals(TEXTURE_HEADER_SIZE, file.getInt(section + TEXTURE_HEADER_SIZE_OFFSET));
        final var imageBytes = Files.readAllBytes(image.toPath());
        assertEquals(imageBytes.length, file.getLong(section + TEXTURE_LENGTH_OFFSET));
        assertArrayEquals(imageBytes, Arrays.copyOfRange(file.bytes, (int) section + TEXTURE_HEADER_SIZE,
                (int) section + TEXTURE_HEADER_SIZE + imageBytes.length));
    }

    /**
     * Checks that a texture is rejected when the number of bytes copied differs from the length of its file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void processTextureFile_whenCopiedLengthDiffers_throwsIOException() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var image = writeImage("image.jpg");
        final var lying = new File(image.getPath()) {
            @Serial
            private static final long serialVersionUID = 1L;

            @Override
            public long length() {
                return super.length() + 1;
            }
        };
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk),
                writerRef -> writerRef.processTextureFile(createTexture(0), lying));

        assertThrows(IOException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a file with more chunks than the initial capacity of the table of contents is written entirely.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenThereAreManyChunks_writesEveryChunk() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var chunks = new ArrayList<DataChunk>();
        for (var i = 0; i < MANY_CHUNKS; i++) {
            chunks.add(createChunk(randomizer, SMALL_VERTICES, RGB, true));
        }
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        createWriter(outF, chunks, null).write();

        final var read = readAll(outF);
        assertEquals(MANY_CHUNKS, new V3File(outF).getInt(HEADER_CHUNKS_OFFSET));
        assertEquals(MANY_CHUNKS, read.size());
        for (var i = 0; i < MANY_CHUNKS; i++) {
            assertChunkEquals(chunks.get(i), read.get(i));
        }
    }

    /**
     * Checks that a mesh without chunks is written as a valid file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenThereAreNoChunks_writesValidFile() throws Exception {
        final var outF = write();

        final var file = new V3File(outF);
        assertEquals(0, file.getInt(HEADER_CHUNKS_OFFSET));
        assertEquals(0, file.getInt(HEADER_ENTRY_COUNT_OFFSET));
        assertEquals(outF.length(), file.getLong(HEADER_TOC_OFFSET_OFFSET));
        try (final var loader = new LoaderBinary(outF)) {
            assertTrue(loader.isValidFile());
            assertFalse(loader.load().hasNext());
        }
    }

    /**
     * Checks that chunks without coordinates do not change the bounding box, and that point clouds are written
     * without indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkIsPointCloudOrEmpty_writesPointsAndKeepsBox() throws Exception {
        final var cloud = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, false);
        final var empty = new DataChunk();
        empty.setMinX(-EMPTY_BOX);
        empty.setMaxX(EMPTY_BOX);
        final var outF = write(cloud, empty);

        final var file = new V3File(outF);
        assertEquals(cloud.getMinX(), file.getFloat(HEADER_BOX_OFFSET), 0.0f);
        assertEquals(cloud.getMaxX(), file.getFloat(HEADER_BOX_OFFSET + 3L * Float.BYTES), 0.0f);
        assertEquals(PRIMITIVE_POINTS, file.getInt(file.entryOffset(0) + CHUNK_PRIMITIVE_OFFSET));
        assertEquals(0, file.getInt(file.entryOffset(1)));
        try (final var loader = new LoaderBinary(outF)) {
            final var it = loader.load();
            assertChunkEquals(cloud, it.next());
            final var read = it.next();
            assertNull(read.getVerticesCoordinatesData());
            assertNull(read.getIndicesData());
        }
    }

    /**
     * Checks that a chunk that is not consistent is rejected, leaving the writer unlocked.
     *
     * @param kind kind of inconsistency.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} - kind = {0}")
    @ValueSource(strings = {"coordinates", "normals", "textureCoordinates", "colors", "indicesCount", "indexTooHigh",
            "negativeIndex"})
    void write_whenChunkIsNotConsistent_throwsLoaderException(final String kind) throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        switch (kind) {
            case "coordinates" -> chunk.setVerticesCoordinatesData(new float[]{0, 1, 2, 3});
            case "normals" -> chunk.setNormalsData(new float[SMALL_VERTICES]);
            case "textureCoordinates" -> chunk.setTextureCoordinatesData(new float[SMALL_VERTICES]);
            case "colors" -> chunk.setColorData(new short[SMALL_VERTICES]);
            case "indicesCount" -> chunk.setIndicesData(new int[]{0, 1});
            case "indexTooHigh" -> chunk.setIndicesData(new int[]{0, 1, SMALL_VERTICES});
            default -> chunk.setIndicesData(new int[]{0, 1, -1});
        }
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);

        assertThrows(LoaderException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 fails instead of truncating indices when a chunk has too many vertices, and that the
     * writer is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHasMoreThan65535Vertices_throwsLoaderExceptionAndUnlocks() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), WIDE_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(MeshWriterBinary.VERSION_2);

        final var ex = assertThrows(LoaderException.class, writer::write);

        assertTrue(ex.getMessage().contains(String.valueOf(Loader.MAX_VERTICES_16_BIT_INDICES)));
        assertTrue(ex.getMessage().contains("version 3"));
        assertFalse(writer.isLocked());
        assertDoesNotThrow(() -> writer.setVersion(MeshWriterBinary.VERSION_3));
    }

    /**
     * Checks that the loader can be used again after a failure that leaves chunks without reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenFailsWithPendingChunks_unlocksLoader() throws Exception {
        final var random = new UniformRandomizer(new Random(SEED));
        final var source = write(createChunk(random, WIDE_VERTICES, RGB, true),
                createChunk(random, WIDE_VERTICES, RGB, true));
        final var outF = tempDir.resolve("retry.bin").toFile();
        try (final var loader = new LoaderBinary(source)) {
            final var writer = new MeshWriterBinary(loader, outF);
            writer.setVersion(MeshWriterBinary.VERSION_2);
            assertThrows(LoaderException.class, writer::write);
            assertFalse(loader.isLocked());

            loader.setMaxVerticesInChunk(Loader.MAX_VERTICES_16_BIT_INDICES);
            writer.write();
        }

        assertEquals(2, readAll(outF).size());
    }

    /**
     * Checks that a loader of any format loads the whole file again after a failure that leaves chunks without reading.
     *
     * @param extension extension of the file to be loaded.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"obj", "ply", "stl", "bin"})
    void write_whenRetriedAfterFailureWithPendingChunks_writesWholeFile(final String extension) throws Exception {
        final var source = TwoTrianglesTestFiles.create(tempDir, extension);
        final var expected = tempDir.resolve("expected.bin").toFile();
        try (final var loader = TwoTrianglesTestFiles.createLoader(source)) {
            new MeshWriterBinary(loader, expected).write();
        }
        final var retried = tempDir.resolve("retried.bin").toFile();
        final var listener = mock(MeshWriterListener.class);
        doThrow(new IllegalStateException()).when(listener).onChunkAvailable(any(), any());

        try (final var loader = TwoTrianglesTestFiles.createLoader(source)) {
            final var writer = new MeshWriterBinary(loader, retried, listener);
            assertThrows(LoaderException.class, writer::write);

            writer.setListener(null);
            writer.write();
        }

        assertEquals(2, readAll(retried).size());
        assertArrayEquals(Files.readAllBytes(expected.toPath()), Files.readAllBytes(retried.toPath()));
    }

    /**
     * Checks that a loader that is being used elsewhere is not unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLoaderIsLocked_keepsItLocked() throws Exception {
        final var source = write(createChunk(new UniformRandomizer(new Random(SEED)), RGB, RGB, true));
        try (final var loader = new LoaderBinary(source)) {
            loader.load();
            final var writer = new MeshWriterBinary(loader, tempDir.resolve("locked.bin").toFile());

            assertThrows(LoaderException.class, writer::write);

            assertTrue(loader.isLocked());
        }
    }

    /**
     * Checks that version 2 fails when an index does not fit in 16 bits.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndIndexExceeds16Bits_throwsLoaderException() throws Exception {
        final var chunk = new DataChunk();
        chunk.setIndicesData(new int[]{0, WIDE_VERTICES, 1});
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(MeshWriterBinary.VERSION_2);

        assertThrows(LoaderException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 writes the version byte and a chunk with the maximum number of vertices that loads back.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHas65535Vertices_writesVersion2() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), MAX_16_BIT_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(MeshWriterBinary.VERSION_2);

        writer.write();

        assertEquals(MeshWriterBinary.VERSION_2, Files.readAllBytes(outF.toPath())[0]);
        try (final var loader = new LoaderBinary(outF)) {
            assertEquals(MeshFormat.MESH_FORMAT_BINARY2, loader.getMeshFormat());
            assertChunkEquals(chunk, loader.load().next());
        }
    }

    /**
     * Checks that a version 2 file is converted into version 3 with the same content.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSourceIsVersion2_convertsToVersion3() throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var v2 = tempDir.resolve("v2.bin").toFile();
        final var v3 = tempDir.resolve("v3.bin").toFile();
        final var listener = createListener(tempDir);
        final var writerV2 = new MeshWriterBinary(new LoaderOBJ(objFile), v2, listener);
        writerV2.setVersion(MeshWriterBinary.VERSION_2);
        writerV2.write();

        final var writerV3 = new MeshWriterBinary(new LoaderBinary(v2), v3, listener);
        writerV3.setEndianType(EndianType.BIG_ENDIAN_TYPE);
        writerV3.write();

        final var chunksV2 = readAll(v2);
        final var chunksV3 = readAll(v3);
        assertEquals(chunksV2.size(), chunksV3.size());
        for (var i = 0; i < chunksV2.size(); i++) {
            assertChunkEquals(chunksV2.get(i), chunksV3.get(i));
            assertMaterialEquals(chunksV2.get(i).getMaterial(), chunksV3.get(i).getMaterial());
        }
        try (final var loader = new LoaderBinary(v3)) {
            assertEquals(MeshFormat.MESH_FORMAT_BINARY3, loader.getMeshFormat());
        }
    }

    /**
     * Checks that a failure while writing leaves an invalid file, and unlocks the writer.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLoadingFailsAfterAChunk_leavesInvalidFile() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var loader = mock(Loader.class);
        final var iterator = mock(LoaderIterator.class);
        when(iterator.hasNext()).thenReturn(true);
        when(iterator.next()).thenReturn(chunk).thenThrow(new LoaderException());
        doReturn(iterator).when(loader).load();
        final var writer = new MeshWriterBinary(loader, outF);

        assertThrows(LoaderException.class, writer::write);

        assertFalse(writer.isLocked());
        assertTrue(outF.exists());
        final var bytes = Files.readAllBytes(outF.toPath());
        assertTrue(bytes.length >= HEADER_SIZE);
        assertArrayEquals(new byte[HEADER_SIZE], Arrays.copyOf(bytes, HEADER_SIZE));
        try (final var invalid = new LoaderBinary(outF)) {
            assertFalse(invalid.isValidFile());
        }
    }

    /**
     * Checks that unexpected exceptions of the loader are wrapped into a {@link LoaderException}.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLoaderFailsUnexpectedly_throwsLoaderException() throws Exception {
        final var loader = mock(Loader.class);
        doThrow(new IllegalStateException()).when(loader).load();
        final var writer = new MeshWriterBinary(loader, tempDir.resolve(OUTPUT_NAME).toFile());

        assertThrows(LoaderException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that writing to the file read by the loader fails without touching it.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenOutputIsSourceFile_throwsIOExceptionAndKeepsFile() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var source = write(chunk);
        final var original = Files.readAllBytes(source.toPath());

        try (final var loader = new LoaderBinary(source)) {
            final var writer = new MeshWriterBinary(loader, source);

            assertThrows(IOException.class, writer::write);

            assertFalse(writer.isLocked());
        }
        assertArrayEquals(original, Files.readAllBytes(source.toPath()));
        assertChunkEquals(chunk, readFirstChunk(source));
    }

    /**
     * Checks that an existing file is truncated, and that a writer can write twice.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenFileExistsAndWrittenTwice_truncatesFile() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        Files.write(outF.toPath(), new byte[EXISTING_FILE_SIZE]);
        final var writer = createWriter(outF, List.of(chunk), null);

        writer.write();
        final var firstLength = outF.length();
        writer.write();

        assertTrue(firstLength < EXISTING_FILE_SIZE);
        assertEquals(firstLength, outF.length());
        assertChunkEquals(chunk, readFirstChunk(outF));
    }

    /**
     * Checks that a writer with a loader without file does not take it as the output file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenOutputFileDoesNotExist_createsIt() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var outF = tempDir.resolve("new.bin").toFile();
        assertFalse(outF.exists());

        createWriter(outF, List.of(chunk), null).write();

        assertTrue(outF.exists());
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
    private MeshWriterListener createListener(final Path folder) {
        final var listener = mock(MeshWriterListener.class);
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
            final MeshWriterListener listener, final List<AssertionError> lockFailures,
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
        final MeshWriterBinary writer = invocation.getArgument(0);
        try {
            assertTrue(writer.isLocked());
            assertThrows(LockedException.class, () -> writer.setListener(null));
            assertThrows(LockedException.class, writer::write);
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

    /**
     * Writes chunks as version 3 with the default options.
     *
     * @param chunks chunks to write.
     * @return written file.
     * @throws Exception if any unexpected error occurs.
     */
    private File write(final DataChunk... chunks) throws Exception {
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        createWriter(outF, List.of(chunks), null).write();
        return outF;
    }

    /**
     * Creates a writer whose loader returns the provided chunks.
     *
     * @param out    output file.
     * @param chunks chunks returned by the loader.
     * @param action action executed by the loader when it starts loading, which can deliver textures to the writer.
     *               It can be null.
     * @return created writer.
     * @throws Exception if any unexpected error occurs.
     */
    private static MeshWriterBinary createWriter(
            final File out, final List<DataChunk> chunks, final TextureAction action) throws Exception {
        final var holder = new AtomicReference<MeshWriterBinary>();
        final var loader = mock(Loader.class);
        doAnswer(invocation -> {
            if (action != null) {
                action.run(holder.get());
            }
            final var iterator = chunks.iterator();
            return new LoaderIterator() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public DataChunk next() {
                    return iterator.next();
                }
            };
        }).when(loader).load();
        final var writer = new MeshWriterBinary(loader, out);
        holder.set(writer);
        return writer;
    }

    /**
     * Reads the first chunk of a binary file.
     *
     * @param file binary file.
     * @return first chunk.
     * @throws Exception if any unexpected error occurs.
     */
    private static DataChunk readFirstChunk(final File file) throws Exception {
        try (final var loader = new LoaderBinary(file)) {
            return loader.load().next();
        }
    }

    /**
     * Reads every chunk of a binary file.
     *
     * @param file binary file.
     * @return chunks.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<DataChunk> readAll(final File file) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var loader = new LoaderBinary(file)) {
            final var it = loader.load();
            while (it.hasNext()) {
                result.add(it.next());
            }
        }
        return result;
    }

    /**
     * Creates a listener of a binary loader that stores textures in temporary files.
     *
     * @param textureFiles list where the files of the received textures are added.
     * @return created listener.
     */
    private LoaderListenerBinary createBinaryListener(final List<File> textureFiles) {
        final var listener = mock(LoaderListenerBinary.class);
        doAnswer(invocation -> {
            final var file = Files.createTempFile(tempDir, "received", ".jpg").toFile();
            textureFiles.add(file);
            return file;
        }).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        return listener;
    }

    /**
     * Writes a small deterministic image.
     *
     * @param name name of the file.
     * @return image file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeImage(final String name) throws IOException {
        final var image = new byte[IMAGE_SIZE];
        new Random(SEED).nextBytes(image);
        final var file = tempDir.resolve(name).toFile();
        Files.write(file.toPath(), image);
        return file;
    }

    /**
     * Creates a valid texture.
     *
     * @param id id of the texture.
     * @return created texture.
     */
    private static Texture createTexture(final int id) {
        final var texture = new Texture(id);
        texture.setWidth(TEXTURE_WIDTH);
        texture.setHeight(TEXTURE_HEIGHT);
        texture.setValid(true);
        return texture;
    }

    /**
     * Creates a material with every property.
     *
     * @return created material.
     */
    private static Material createFullMaterial() {
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setAmbientColor(AMBIENT_RED, AMBIENT_GREEN, AMBIENT_BLUE);
        material.setDiffuseColor(DIFFUSE_RED, DIFFUSE_GREEN, DIFFUSE_BLUE);
        material.setSpecularColor(SPECULAR_RED, SPECULAR_GREEN, (short) MAX_COLOR_VALUE);
        material.setSpecularCoefficient(SPECULAR_COEFFICIENT);
        material.setTransparency((short) TRANSPARENCY);
        material.setIllumination(Illumination.HIGHLIGHT_ON);
        material.setAmbientTextureMap(createTexture(0));
        material.setDiffuseTextureMap(createTexture(1));
        material.setSpecularTextureMap(createTexture(2));
        material.setAlphaTextureMap(createTexture(ALPHA_TEXTURE_ID));
        material.setBumpTextureMap(createTexture(BUMP_TEXTURE_ID));
        return material;
    }

    /**
     * Creates a chunk with random data.
     *
     * @param randomizer      randomizer.
     * @param vertices        number of vertices.
     * @param colorComponents number of components of each color.
     * @param indexed         true to add indices (triangles), false for a point cloud.
     * @return created chunk.
     */
    private static DataChunk createChunk(
            final UniformRandomizer randomizer, final int vertices, final int colorComponents,
            final boolean indexed) {
        final var chunk = new DataChunk();
        final var coords = randomFloats(randomizer, vertices * 3);
        chunk.setVerticesCoordinatesData(coords);
        chunk.setNormalsData(randomFloats(randomizer, vertices * 3));
        chunk.setTextureCoordinatesData(randomFloats(randomizer, vertices * 2));
        final var colors = new short[vertices * colorComponents];
        for (var i = 0; i < colors.length; i++) {
            colors[i] = (short) randomizer.nextInt(0, MAX_COLOR_VALUE);
        }
        chunk.setColorData(colors);
        chunk.setColorComponents(colorComponents);
        if (indexed) {
            final var indices = new int[vertices * 3];
            for (var i = 0; i < indices.length; i++) {
                indices[i] = Math.min(randomizer.nextInt(0, vertices - 1), vertices - 1);
            }
            indices[indices.length - 1] = vertices - 1;
            chunk.setIndicesData(indices);
        }
        chunk.setMinX(coords[0]);
        chunk.setMinY(coords[1]);
        chunk.setMinZ(coords[2]);
        chunk.setMaxX(coords[0] + 1.0f);
        chunk.setMaxY(coords[1] + 1.0f);
        chunk.setMaxZ(coords[2] + 1.0f);
        return chunk;
    }

    /**
     * Creates an array of random floats.
     *
     * @param randomizer randomizer.
     * @param length     length of the array.
     * @return random array.
     */
    private static float[] randomFloats(final UniformRandomizer randomizer, final int length) {
        final var result = new float[length];
        for (var i = 0; i < length; i++) {
            result[i] = randomizer.nextFloat(-COORDINATE_RANGE, COORDINATE_RANGE);
        }
        return result;
    }

    /**
     * Checks that two chunks have the same arrays and bounding box.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertChunkEquals(final DataChunk expected, final DataChunk actual) {
        assertArrayEquals(expected.getVerticesCoordinatesData(), actual.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(expected.getNormalsData(), actual.getNormalsData(), 0.0f);
        assertArrayEquals(expected.getTextureCoordinatesData(), actual.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(expected.getColorData(), actual.getColorData());
        if (expected.getColorData() != null) {
            assertEquals(expected.getColorComponents(), actual.getColorComponents());
        }
        assertArrayEquals(expected.getIndicesData(), actual.getIndicesData());
        assertEquals(expected.getMinX(), actual.getMinX(), 0.0f);
        assertEquals(expected.getMinY(), actual.getMinY(), 0.0f);
        assertEquals(expected.getMinZ(), actual.getMinZ(), 0.0f);
        assertEquals(expected.getMaxX(), actual.getMaxX(), 0.0f);
        assertEquals(expected.getMaxY(), actual.getMaxY(), 0.0f);
        assertEquals(expected.getMaxZ(), actual.getMaxZ(), 0.0f);
    }

    /**
     * Checks that two materials have the same properties.
     *
     * @param expected expected material, which can be null.
     * @param actual   actual material.
     */
    private static void assertMaterialEquals(final Material expected, final Material actual) {
        if (expected == null) {
            assertNull(actual);
            return;
        }
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.isAmbientColorAvailable(), actual.isAmbientColorAvailable());
        if (expected.isAmbientColorAvailable()) {
            assertEquals(expected.getAmbientRedColor(), actual.getAmbientRedColor());
            assertEquals(expected.getAmbientGreenColor(), actual.getAmbientGreenColor());
            assertEquals(expected.getAmbientBlueColor(), actual.getAmbientBlueColor());
        }
        assertEquals(expected.isDiffuseColorAvailable(), actual.isDiffuseColorAvailable());
        if (expected.isDiffuseColorAvailable()) {
            assertEquals(expected.getDiffuseRedColor(), actual.getDiffuseRedColor());
            assertEquals(expected.getDiffuseGreenColor(), actual.getDiffuseGreenColor());
            assertEquals(expected.getDiffuseBlueColor(), actual.getDiffuseBlueColor());
        }
        assertEquals(expected.isSpecularColorAvailable(), actual.isSpecularColorAvailable());
        if (expected.isSpecularColorAvailable()) {
            assertEquals(expected.getSpecularRedColor(), actual.getSpecularRedColor());
            assertEquals(expected.getSpecularGreenColor(), actual.getSpecularGreenColor());
            assertEquals(expected.getSpecularBlueColor(), actual.getSpecularBlueColor());
        }
        assertEquals(expected.isSpecularCoefficientAvailable(), actual.isSpecularCoefficientAvailable());
        if (expected.isSpecularCoefficientAvailable()) {
            assertEquals(expected.getSpecularCoefficient(), actual.getSpecularCoefficient(), 0.0f);
        }
        assertEquals(expected.isTransparencyAvailable(), actual.isTransparencyAvailable());
        if (expected.isTransparencyAvailable()) {
            assertEquals(expected.getTransparency(), actual.getTransparency());
        }
        assertEquals(expected.isIlluminationAvailable(), actual.isIlluminationAvailable());
        if (expected.isIlluminationAvailable()) {
            assertEquals(expected.getIllumination(), actual.getIllumination());
        }
        assertTextureEquals(expected.getAmbientTextureMap(), actual.getAmbientTextureMap());
        assertTextureEquals(expected.getDiffuseTextureMap(), actual.getDiffuseTextureMap());
        assertTextureEquals(expected.getSpecularTextureMap(), actual.getSpecularTextureMap());
        assertTextureEquals(expected.getAlphaTextureMap(), actual.getAlphaTextureMap());
        assertTextureEquals(expected.getBumpTextureMap(), actual.getBumpTextureMap());
    }

    /**
     * Checks that two textures have the same id and size.
     *
     * @param expected expected texture, which can be null.
     * @param actual   actual texture.
     */
    private static void assertTextureEquals(final Texture expected, final Texture actual) {
        if (expected == null) {
            assertNull(actual);
            return;
        }
        assertEquals(expected.getId(), actual.getId());
        assertEquals(expected.getWidth(), actual.getWidth());
        assertEquals(expected.getHeight(), actual.getHeight());
    }

    /**
     * Checks that an array of floats of a chunk section is aligned and equals the expected one through a view of the
     * mapped file.
     *
     * @param mapped   mapped file.
     * @param file     file read with literal offsets.
     * @param section  offset of the chunk section.
     * @param semantic semantic of the array.
     * @param expected expected values.
     */
    private static void assertFloatArray(
            final ByteBuffer mapped, final V3File file, final long section, final int semantic,
            final float[] expected) {
        final var descriptor = file.descriptor(section, semantic);
        final var offset = section + file.getLong(descriptor + DESCRIPTOR_OFFSET_OFFSET);
        assertEquals(0, offset % ALIGNMENT);
        assertEquals((long) expected.length * Float.BYTES, file.getLong(descriptor + DESCRIPTOR_SIZE_OFFSET));
        final var view = mapped.slice((int) offset, expected.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN)
                .asFloatBuffer();
        final var actual = new float[expected.length];
        view.get(actual);
        assertArrayEquals(expected, actual, 0.0f);
    }

    /**
     * Computes a CRC32.
     *
     * @param bytes  data.
     * @param offset first byte.
     * @param length number of bytes.
     * @return CRC32 as an unsigned value.
     */
    private static long crc(final byte[] bytes, final int offset, final int length) {
        final var crc = new CRC32();
        crc.update(bytes, offset, length);
        return crc.getValue();
    }

    /**
     * Action executed by the loader of a test when it starts loading.
     */
    @FunctionalInterface
    private interface TextureAction {

        /**
         * Runs the action.
         *
         * @param writer writer using the loader.
         * @throws IOException if an I/O error occurs.
         */
        void run(MeshWriterBinary writer) throws IOException;
    }

    /**
     * Binary v3 file read with literal offsets.
     */
    private static final class V3File {

        /**
         * Content of the file.
         */
        private final byte[] bytes;

        /**
         * Content of the file in the byte order of the file.
         */
        private final ByteBuffer buffer;

        /**
         * Reads a file.
         *
         * @param file file to read.
         * @throws IOException if an I/O error occurs.
         */
        private V3File(final File file) throws IOException {
            bytes = Files.readAllBytes(file.toPath());
            buffer = ByteBuffer.wrap(bytes)
                    .order(bytes[HEADER_BYTE_ORDER_OFFSET] == LITTLE_ENDIAN_FLAG ? ByteOrder.LITTLE_ENDIAN
                            : ByteOrder.BIG_ENDIAN);
        }

        /**
         * Gets an unsigned 16-bit value.
         *
         * @param position position in the file.
         * @return value.
         */
        private int getShort(final long position) {
            return buffer.getShort((int) position) & SHORT_MASK;
        }

        /**
         * Gets a 32-bit integer.
         *
         * @param position position in the file.
         * @return value.
         */
        private int getInt(final long position) {
            return buffer.getInt((int) position);
        }

        /**
         * Gets a 64-bit integer.
         *
         * @param position position in the file.
         * @return value.
         */
        private long getLong(final long position) {
            return buffer.getLong((int) position);
        }

        /**
         * Gets a 32-bit float.
         *
         * @param position position in the file.
         * @return value.
         */
        private float getFloat(final long position) {
            return buffer.getFloat((int) position);
        }

        /**
         * Gets the position of an entry of the table of contents.
         *
         * @param index position of the entry.
         * @return position in the file.
         */
        private long entryPosition(final int index) {
            return getLong(HEADER_TOC_OFFSET_OFFSET) + (long) index * ENTRY_SIZE;
        }

        /**
         * Gets the offset of the section of an entry.
         *
         * @param index position of the entry.
         * @return offset of the section.
         */
        private long entryOffset(final int index) {
            return getLong(entryPosition(index) + ENTRY_OFFSET_OFFSET);
        }

        /**
         * Finds the position of the descriptor of an array of a chunk.
         *
         * @param section  offset of the chunk section.
         * @param semantic semantic of the array.
         * @return position of the descriptor.
         */
        private long descriptor(final long section, final int semantic) {
            final var count = getInt(section + CHUNK_ATTRIBUTE_COUNT_OFFSET);
            for (var i = 0; i < count; i++) {
                final var position = section + CHUNK_DESCRIPTORS_OFFSET + (long) i * DESCRIPTOR_SIZE;
                if (getInt(position) == semantic) {
                    return position;
                }
            }
            throw new AssertionError("Missing array " + semantic);
        }
    }
}
