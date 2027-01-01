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
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.Serial;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.CRC32;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests for {@link BinaryWriter}.
 */
public class BinaryWriterTest {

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
     * Name of the chunk with the new fields.
     */
    private static final String CHUNK_NAME = "mesh";

    /**
     * Name of the extra attribute.
     */
    private static final String ATTRIBUTE_NAME = "intensity";

    /**
     * Size of the descriptors of a chunk with extra attributes.
     */
    private static final int NAMED_DESCRIPTOR_SIZE = 40;

    /**
     * Offset of the offset of the name in a descriptor of 40 bytes.
     */
    private static final int DESCRIPTOR_NAME_OFFSET_OFFSET = 32;

    /**
     * Offset of the length of the name in a descriptor of 40 bytes.
     */
    private static final int DESCRIPTOR_NAME_LENGTH_OFFSET = 36;

    /**
     * Semantic of the name of a chunk.
     */
    private static final int SEMANTIC_NAME = 6;

    /**
     * Semantic of the second texture coordinates.
     */
    private static final int SEMANTIC_SECOND_TEXTURE_COORDINATES = 7;

    /**
     * Semantic of the float colours.
     */
    private static final int SEMANTIC_FLOAT_COLORS = 8;

    /**
     * Semantic of the transform.
     */
    private static final int SEMANTIC_TRANSFORM = 9;

    /**
     * Semantic of an extra attribute.
     */
    private static final int SEMANTIC_EXTRA = 10;

    /**
     * Component type of doubles.
     */
    private static final int TYPE_DOUBLE = 5130;

    /**
     * Number of rows and columns of the matrix of the transform.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Offset of the number of properties in a material section.
     */
    private static final int MATERIAL_PROPERTY_COUNT_OFFSET = 4;

    /**
     * Offset of the first property in a material section.
     */
    private static final int MATERIAL_FIRST_PROPERTY_OFFSET = 8;

    /**
     * Size of the header of a material property.
     */
    private static final int PROPERTY_HEADER_SIZE = 16;

    /**
     * Offset of the primitive type in a chunk section.
     */
    private static final int CHUNK_PRIMITIVE_TYPE_OFFSET = 8;

    /**
     * Translation of the transform along x.
     */
    private static final float TRANSLATION_X = 2.0f;

    /**
     * Translation of the transform along y.
     */
    private static final float TRANSLATION_Y = -3.0f;

    /**
     * Scale u of the base colour texture.
     */
    private static final float TEXTURE_SCALE_U = 2.0f;

    /**
     * Red, green and blue of the base colour.
     */
    private static final float[] BASE_COLOR = {1.0f, 0.5f, 0.25f};

    /**
     * Metallic factor.
     */
    private static final float METALLIC = 0.5f;

    /**
     * Tolerance of the transformed bounding box.
     */
    private static final float BOX_TOLERANCE = 1e-3f;

    /**
     * Component type of floats.
     */
    private static final int TYPE_FLOAT = 5126;

    /**
     * Component type of unsigned bytes.
     */
    private static final int TYPE_UNSIGNED_BYTE = 5121;

    /**
     * Tags expected in the material with PBR properties: base colour, metallic, base colour texture, its scale and
     * offset, and its wrap modes and texture coordinates set.
     */
    private static final List<Integer> PBR_TAGS = List.of(7, 8, 21, 53, 85);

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
     * Maximum number of vertices in the chunks of the split round-trip tests.
     */
    private static final int SPLIT_LIMIT = 6;

    /**
     * Number of vertices of the chunk of lines of the round-trip tests.
     */
    private static final int LINE_VERTICES = 8;

    /**
     * Minimum number of chunks read from the Wavefront file with two objects, a polyline and a point.
     */
    private static final int MIN_OBJ_CHUNKS = 4;

    /**
     * Name of the second chunk of the round-trip tests.
     */
    private static final String OTHER_CHUNK_NAME = "other";

    /**
     * Wavefront file with two named objects, a polyline and a point.
     */
    private static final String OBJ_WITH_NAMES = "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\no first\nf 1 2 3\n"
            + "o second\nf 1 3 4\nl 1 2 3\np 4\n";

    /**
     * ASCII PLY file with an extra attribute, two triangles with colors and one edge.
     */
    private static final String PLY_WITH_EXTRAS = "ply\nformat ascii 1.0\nelement vertex 4\n"
            + "property float x\nproperty float y\nproperty float z\nproperty float intensity\n"
            + "element face 2\nproperty list uchar int vertex_indices\nproperty uchar red\n"
            + "property uchar green\nproperty uchar blue\nelement edge 1\nproperty int vertex1\n"
            + "property int vertex2\nend_header\n0 0 0 1\n1 0 0 2\n1 1 0 3\n0 1 0 4\n"
            + "3 0 1 2 255 0 0\n3 0 2 3 0 255 0\n1 3\n";

    /**
     * ASCII STL file with a named solid and one facet.
     */
    private static final String STL_WITH_NAME = "solid tri\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\n"
            + "vertex 1 0 0\nvertex 0 1 0\nendloop\nendfacet\nendsolid tri\n";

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
    void constructor_whenReaderAndFile_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.bin").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        final var writer = new BinaryWriter(reader, outF);

        assertTrue(writer.isReady());
        assertFalse(writer.isLocked());
        assertEquals(outF, writer.getFile());
        assertNull(writer.getStream());
        assertNull(writer.getListener());
        assertEquals(BinaryWriter.VERSION_3, writer.getVersion());
        assertEquals(BinaryWriter.VERSION, writer.getVersion());
        assertEquals(EndianType.LITTLE_ENDIAN_TYPE, writer.getEndianType());
        assertFalse(writer.isChecksumEnabled());
    }

    /**
     * Checks that a writer built with a listener has the expected initial state.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenReaderFileAndListener_hasExpectedState() throws IOException {
        final var outF = tempDir.resolve("booksBinary.bin").toFile();
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new BinaryWriter(reader, outF, listener);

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
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new BinaryWriter(reader, outF);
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
        final var writer = new BinaryWriter(new PLYReader(TestFiles.get(PLY_FILE)),
                tempDir.resolve(OUTPUT_NAME).toFile());

        writer.setVersion(BinaryWriter.VERSION_2);
        writer.setEndianType(EndianType.BIG_ENDIAN_TYPE);
        writer.setChecksumEnabled(true);

        assertEquals(BinaryWriter.VERSION_2, writer.getVersion());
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
        final var writer = new BinaryWriter(new PLYReader(TestFiles.get(PLY_FILE)),
                tempDir.resolve(OUTPUT_NAME).toFile());

        assertThrows(IllegalArgumentException.class, () -> writer.setVersion(UNSUPPORTED_VERSION));
        assertEquals(BinaryWriter.VERSION_3, writer.getVersion());
    }

    /**
     * Checks that the options cannot be changed while the writer is writing.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws LockedException       if the writer is locked.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws IOException, LockedException, GeometryDataException,
            NotReadyException {
        final var listener = mock(GeometryWriterListener.class);
        final var failures = new ArrayList<AssertionError>();
        final var writer = new BinaryWriter(new PLYReader(TestFiles.get(PLY_FILE)),
                tempDir.resolve(OUTPUT_NAME).toFile(), listener);
        doAnswer(invocation -> {
            try {
                assertThrows(LockedException.class, () -> writer.setVersion(BinaryWriter.VERSION_2));
                assertThrows(LockedException.class, () -> writer.setEndianType(EndianType.BIG_ENDIAN_TYPE));
                assertThrows(LockedException.class, () -> writer.setChecksumEnabled(true));
            } catch (final AssertionError e) {
                failures.add(e);
            }
            return null;
        }).when(listener).onWriteStart(any());

        writer.write();

        assertTrue(failures.isEmpty());
        assertEquals(BinaryWriter.VERSION_3, writer.getVersion());
        assertFalse(writer.isChecksumEnabled());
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
            "obj/pitcher.obj", "obj/potro.obj", "stl/booksBinary.stl", "stl/booksAscii.stl"})
    void write_whenMeshFileIsSupported_notifiesListenerWhileLocked(final String inputFile) throws IOException,
            LockedException, GeometryDataException, NotReadyException {
        final var source = TestFiles.get(inputFile);
        final var outF = tempDir.resolve(source.getName() + ".bin").toFile();
        final var reader = createReader(source);
        final var listener = createListener(source.getParentFile().toPath());
        final var lockFailures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        observeNotifications(listener, lockFailures, progresses);

        final var writer = new BinaryWriter(reader, outF);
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
        final var reader = new PLYReader(TestFiles.get(PLY_FILE));

        final var writer = new BinaryWriter(reader, (File) null);

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that a writer without reader is not ready and cannot write.
     */
    @Test
    void write_whenReaderIsNull_throwsNotReadyException() {
        final var writer = new BinaryWriter(null, tempDir.resolve(OUTPUT_NAME).toFile());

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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        final var writer = new BinaryWriter(new OBJReader(objFile), out, listener);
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenNoListener_ignoresMaterials() throws IOException, GeometryDataException, NotReadyException,
            LockedException {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        final var writer = new BinaryWriter(new OBJReader(objFile), out);
        writer.write();

        assertTrue(out.length() > 0);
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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new BinaryWriter(new OBJReader(objFile), out, listener).write();

        assertTrue(out.length() > 0);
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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new BinaryWriter(new OBJReader(objFile), out, listener).write();

        assertTrue(out.length() > 0);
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
        final var writer = new BinaryWriter(new OBJReader(objFile), tempDir.resolve(OUTPUT_NAME).toFile(),
                listener);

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

        new BinaryWriter(new OBJReader(objFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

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
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new BinaryWriter(new BinaryReader(binaryFile), out, listener).write();

        assertTrue(out.length() > 0);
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

        new BinaryWriter(new BinaryReader(binaryFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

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

        new BinaryWriter(new BinaryReader(binaryFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_DATA_AVAILABLE) > 0);
        verify(listener, never()).onTextureDataProcessed(any(), any(), anyInt(), anyInt());
    }

    /**
     * Checks that a converted file that does not exist is still notified as processed.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the mesh cannot be read.
     * @throws NotReadyException     if the writer is not ready.
     * @throws LockedException       if the writer is locked.
     */
    @Test
    void write_whenConvertedFileDoesNotExist_notifiesTextureDataProcessed() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var listener = createListener(tempDir);
        doReturn(tempDir.resolve("missing.jpg").toFile()).when(listener)
                .onTextureDataAvailable(any(), any(), anyInt(), anyInt());

        new BinaryWriter(new BinaryReader(binaryFile), tempDir.resolve(OUTPUT_NAME).toFile(), listener).write();

        assertTrue(count(listener, ON_TEXTURE_DATA_PROCESSED) > 0);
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
    void write_whenSourceIsBinaryWithTexturesAndNoListener_writesFile() throws IOException, GeometryDataException,
            NotReadyException, LockedException {
        final var binaryFile = createBinaryWithTextures();
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new BinaryWriter(new BinaryReader(binaryFile), out).write();

        assertTrue(out.length() > 0);
    }

    /**
     * Checks that the embedded textures of a JSON source are dispatched to the listener, like those of a binary one.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsJsonWithEmbeddedTextures_notifiesTextureCallbacks() throws Exception {
        final var json = createJsonWithTextures(true);
        final var listener = createListener(tempDir);
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        new BinaryWriter(new JsonReader(json), out, listener).write();

        assertTrue(out.length() > 0);
        assertTrue(count(listener, ON_TEXTURE_RECEIVED) > 0);
        assertEquals(count(listener, ON_TEXTURE_RECEIVED), count(listener, ON_TEXTURE_DATA_AVAILABLE));
        assertEquals(count(listener, ON_TEXTURE_RECEIVED), count(listener, ON_TEXTURE_DATA_PROCESSED));
        final var binaryListener = mock(BinaryReaderListener.class);
        doAnswer(invocation -> Files.createTempFile(tempDir, "back", ".jpg").toFile())
                .when(binaryListener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(binaryListener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        try (final var reader = new BinaryReader(out, binaryListener)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                assertNotNull(iterator.next());
            }
        }
        verify(binaryListener, times((int) count(listener, ON_TEXTURE_RECEIVED))).onTextureReceived(any(), anyInt(),
                anyInt(), anyInt());
    }

    /**
     * Checks that a JSON source with embedded textures is written without listener, without losing data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsJsonWithEmbeddedTexturesAndNoListener_writesFile() throws Exception {
        final var json = createJsonWithTextures(true);
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();

        final var writer = new BinaryWriter(new JsonReader(json), out);
        writer.write();

        assertTrue(out.length() > 0);
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that remote textures of a JSON source are lost, as binary files cannot hold them, with and without
     * listener.
     *
     * @param useListener true to write with a listener.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void write_whenSourceIsJsonWithRemoteTextures_reportsTextures(final boolean useListener) throws Exception {
        final var json = createJsonWithTextures(false);
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();
        final var listener = useListener ? createListener(tempDir) : null;

        final var writer = new BinaryWriter(new JsonReader(json), out, listener);
        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
        if (useListener) {
            verify(listener).onFeatureLost(writer, GeometryFeature.TEXTURES);
        }
    }

    /**
     * Checks that a strict writer fails when the source is a JSON file with remote textures.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndSourceIsJsonWithRemoteTextures_throwsLostDataException() throws Exception {
        final var json = createJsonWithTextures(false);
        final var writer = new BinaryWriter(new JsonReader(json), tempDir.resolve(OUTPUT_NAME).toFile());
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.TEXTURES, ex.getFeature());
        assertFalse(writer.isLocked());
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

        final var writer = new BinaryWriter(new OBJReader(objFile), folder);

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

        final var writer = new BinaryWriter(new OBJReader(objFile), tempDir.resolve(OUTPUT_NAME).toFile());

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
        try (final var reader = new BinaryReader(outF, binaryListener)) {
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
            final var it = reader.read();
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

        try (final var reader = new BinaryReader(outF)) {
            final var it = reader.read();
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
     * Checks at byte level that a chunk with a name, second texture coordinates, float colours, a transform and an
     * extra attribute has 40-byte descriptors, the name of the attribute right after them, the arrays of the
     * specification, and a material with PBR and sampling properties.
     *
     * @param endianType byte order of the file.
     * @param checksum   true to write CRC32.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} - endianType = {0}, checksum = {1}")
    @CsvSource({"LITTLE_ENDIAN_TYPE,false", "LITTLE_ENDIAN_TYPE,true", "BIG_ENDIAN_TYPE,false",
            "BIG_ENDIAN_TYPE,true"})
    void write_whenChunkHasNewFields_writesNamedDescriptorsArraysAndMaterialProperties(
            final EndianType endianType, final boolean checksum) throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var chunk = createChunk(randomizer, SMALL_VERTICES, RGB, true);
        final var secondUv = randomFloats(randomizer, SMALL_VERTICES * 2);
        final var floatColors = randomFloats(randomizer, SMALL_VERTICES * RGB);
        final var intensity = randomFloats(randomizer, SMALL_VERTICES);
        final var matrix = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
        for (var i = 0; i < MATRIX_SIZE; i++) {
            matrix.setElementAt(i, i, 1.0);
        }
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        matrix.setElementAt(1, MATRIX_SIZE - 1, TRANSLATION_Y);
        final var transform = new ProjectiveTransformation3D(matrix);
        chunk.setName(CHUNK_NAME);
        chunk.setSecondTextureCoordinatesData(secondUv);
        chunk.setFloatColorData(floatColors);
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE_NAME, 1, intensity));
        chunk.setTransform(transform);
        final var texture = createTexture(TEXTURE_ID);
        texture.setScaleU(TEXTURE_SCALE_U);
        texture.setWrapModeU(TextureWrapMode.MIRRORED_REPEAT);
        final var material = new Material();
        material.setId(MATERIAL_ID);
        material.setBaseColor(BASE_COLOR[0], BASE_COLOR[1], BASE_COLOR[2], 1.0f);
        material.setMetallicFactor(METALLIC);
        material.setBaseColorTextureMap(texture);
        chunk.setMaterial(material);
        final var image = writeImage("image.jpg");
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk),
                writerRef -> writerRef.processTextureFile(texture, image));
        writer.setEndianType(endianType);
        writer.setChecksumEnabled(checksum);

        writer.write();

        final var file = new V3File(outF);
        final var section = file.entryOffset(0);
        final var attributes = file.getInt(section + CHUNK_ATTRIBUTE_COUNT_OFFSET);
        assertEquals(NAMED_DESCRIPTOR_SIZE, file.getInt(section + CHUNK_DESCRIPTOR_SIZE_OFFSET));
        // extra attribute with its name right after the descriptors
        final var extra = file.descriptor(section, SEMANTIC_EXTRA);
        final var nameOffset = file.getInt(extra + DESCRIPTOR_NAME_OFFSET_OFFSET);
        assertEquals(CHUNK_DESCRIPTORS_OFFSET + attributes * NAMED_DESCRIPTOR_SIZE, nameOffset);
        assertEquals(ATTRIBUTE_NAME.length(), file.getInt(extra + DESCRIPTOR_NAME_LENGTH_OFFSET));
        assertEquals(ATTRIBUTE_NAME, new String(file.bytes, (int) section + nameOffset, ATTRIBUTE_NAME.length(),
                StandardCharsets.UTF_8));
        assertTrue(file.getLong(extra + DESCRIPTOR_OFFSET_OFFSET) >= nameOffset + ATTRIBUTE_NAME.length());
        assertEquals(TYPE_FLOAT, file.getInt(extra + DESCRIPTOR_TYPE_OFFSET));
        assertEquals(1, file.getInt(extra + DESCRIPTOR_COMPONENTS_OFFSET));
        assertFloats(file, section, extra, intensity);
        // other arrays have no name
        final var positions = file.descriptor(section, SEMANTIC_POSITIONS);
        assertEquals(0, file.getInt(positions + DESCRIPTOR_NAME_OFFSET_OFFSET));
        assertEquals(0, file.getInt(positions + DESCRIPTOR_NAME_LENGTH_OFFSET));
        assertFloats(file, section, file.descriptor(section, SEMANTIC_SECOND_TEXTURE_COORDINATES), secondUv);
        assertFloats(file, section, file.descriptor(section, SEMANTIC_FLOAT_COLORS), floatColors);
        // name of the chunk
        final var name = file.descriptor(section, SEMANTIC_NAME);
        assertEquals(TYPE_UNSIGNED_BYTE, file.getInt(name + DESCRIPTOR_TYPE_OFFSET));
        assertEquals(CHUNK_NAME.length(), file.getInt(name + DESCRIPTOR_COMPONENTS_OFFSET + Integer.BYTES));
        assertEquals(CHUNK_NAME, new String(file.bytes, (int) (section + file.getLong(name + DESCRIPTOR_OFFSET_OFFSET)),
                CHUNK_NAME.length(), StandardCharsets.UTF_8));
        // transform in column-major order
        final var transformDescriptor = file.descriptor(section, SEMANTIC_TRANSFORM);
        assertEquals(TYPE_DOUBLE, file.getInt(transformDescriptor + DESCRIPTOR_TYPE_OFFSET));
        assertEquals(MATRIX_SIZE * MATRIX_SIZE, file.getInt(transformDescriptor + DESCRIPTOR_COMPONENTS_OFFSET));
        assertEquals(1, file.getInt(transformDescriptor + DESCRIPTOR_COMPONENTS_OFFSET + Integer.BYTES));
        final var stored = transform.asMatrix();
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                final var position = section + file.getLong(transformDescriptor + DESCRIPTOR_OFFSET_OFFSET)
                        + (long) (column * MATRIX_SIZE + row) * Double.BYTES;
                assertEquals(stored.getElementAt(row, column), file.getDouble(position), 0.0);
            }
        }
        // global box uses the transformed corners, and the box of the chunk stays local
        final var minX = file.getFloat(HEADER_BOX_OFFSET);
        assertEquals(chunk.getMinX() + TRANSLATION_X, minX, BOX_TOLERANCE);
        assertEquals(chunk.getMinX(), file.getFloat(section + CHUNK_BOX_OFFSET), 0.0f);
        // material
        assertEquals(PBR_TAGS, materialTags(file, file.entryOffset(1)));
        assertCrcWhenEnabled(file, checksum);
    }

    /**
     * Checks that a chunk without new fields has 32-byte descriptors and the same bytes as before, which are the ones
     * of the specification written by the test builder.
     *
     * @param endianType byte order of the file.
     * @param checksum   true to write CRC32.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} - endianType = {0}, checksum = {1}")
    @CsvSource({"LITTLE_ENDIAN_TYPE,false", "LITTLE_ENDIAN_TYPE,true", "BIG_ENDIAN_TYPE,false",
            "BIG_ENDIAN_TYPE,true"})
    void write_whenChunkHasNoNewFields_writesDescriptorsOf32BytesAndSameBytesAsBefore(
            final EndianType endianType, final boolean checksum) throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var colors = new int[chunk.getColorData().length];
        for (var i = 0; i < colors.length; i++) {
            colors[i] = chunk.getColorData()[i];
        }
        final var order = endianType == EndianType.BIG_ENDIAN_TYPE ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var expected = new BinaryV3TestFileBuilder().byteOrder(order).crc(checksum)
                .addChunk(new BinaryV3TestFileBuilder.Chunk().positions(chunk.getVerticesCoordinatesData())
                        .normals(chunk.getNormalsData()).textureCoordinates(chunk.getTextureCoordinatesData())
                        .colors(RGB, colors).indices(chunk.getIndicesData())
                        .boundingBox(chunk.getMinX(), chunk.getMinY(), chunk.getMinZ(), chunk.getMaxX(),
                                chunk.getMaxY(), chunk.getMaxZ()))
                .build();
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setEndianType(endianType);
        writer.setChecksumEnabled(checksum);

        writer.write();

        final var file = new V3File(outF);
        assertEquals(DESCRIPTOR_SIZE, file.getInt(file.entryOffset(0) + CHUNK_DESCRIPTOR_SIZE_OFFSET));
        assertArrayEquals(expected, file.bytes);
    }

    /**
     * Checks that a chunk of lines is stored with the primitive type 1 and its indices as 16-bit values.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenChunkIsLines_writesLinesPrimitiveType() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.LINES);

        final var outF = write(chunk);

        final var file = new V3File(outF);
        final var section = file.entryOffset(0);
        assertEquals(1, file.getInt(section + CHUNK_PRIMITIVE_TYPE_OFFSET));
        assertEquals(DESCRIPTOR_SIZE, file.getInt(section + CHUNK_DESCRIPTOR_SIZE_OFFSET));
        assertEquals(4L * Short.BYTES,
                file.getLong(file.descriptor(section, SEMANTIC_INDICES) + DESCRIPTOR_SIZE_OFFSET));
    }

    /**
     * Checks that a chunk of lines with an odd number of indices fails, and that the writer is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenLinesHaveOddNumberOfIndices_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.LINES);
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(chunk), null);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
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
        try (final var reader = new BinaryReader(outF)) {
            assertTrue(reader.isValidFile());
            assertFalse(reader.read().hasNext());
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
        try (final var reader = new BinaryReader(outF)) {
            final var it = reader.read();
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
    void write_whenChunkIsNotConsistent_throwsGeometryDataException(final String kind) throws Exception {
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

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 fails instead of truncating indices when a chunk has too many vertices, and that the
     * writer is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHasMoreThan65535Vertices_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), WIDE_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        final var ex = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(ex.getMessage().contains(String.valueOf(GeometryReader.MAX_VERTICES_16_BIT_INDICES)));
        assertTrue(ex.getMessage().contains("version 3"));
        assertFalse(writer.isLocked());
        assertDoesNotThrow(() -> writer.setVersion(BinaryWriter.VERSION_3));
    }

    /**
     * Checks that the reader can be used again after a failure that leaves chunks without reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenFailsWithPendingChunks_unlocksReader() throws Exception {
        final var random = new UniformRandomizer(new Random(SEED));
        final var source = write(createChunk(random, WIDE_VERTICES, RGB, true),
                createChunk(random, WIDE_VERTICES, RGB, true));
        final var outF = tempDir.resolve("retry.bin").toFile();
        try (final var reader = new BinaryReader(source)) {
            final var writer = new BinaryWriter(reader, outF);
            writer.setVersion(BinaryWriter.VERSION_2);
            assertThrows(GeometryDataException.class, writer::write);
            assertFalse(reader.isLocked());

            reader.setMaxVerticesInChunk(GeometryReader.MAX_VERTICES_16_BIT_INDICES);
            writer.write();
        }

        assertEquals(2, readAll(outF).size());
    }

    /**
     * Checks that a reader of any format reads the whole file again after a failure that leaves chunks without reading.
     *
     * @param extension extension of the file to be read.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"obj", "ply", "stl", "bin"})
    void write_whenRetriedAfterFailureWithPendingChunks_writesWholeFile(final String extension) throws Exception {
        final var source = TwoTrianglesTestFiles.create(tempDir, extension);
        final var expected = tempDir.resolve("expected.bin").toFile();
        try (final var reader = TwoTrianglesTestFiles.createReader(source)) {
            new BinaryWriter(reader, expected).write();
        }
        final var retried = tempDir.resolve("retried.bin").toFile();
        final var listener = mock(GeometryWriterListener.class);
        doThrow(new IllegalStateException()).when(listener).onChunkAvailable(any(), any());

        try (final var reader = TwoTrianglesTestFiles.createReader(source)) {
            final var writer = new BinaryWriter(reader, retried, listener);
            assertThrows(GeometryDataException.class, writer::write);

            writer.setListener(null);
            writer.write();
        }

        assertEquals(2, readAll(retried).size());
        assertArrayEquals(Files.readAllBytes(expected.toPath()), Files.readAllBytes(retried.toPath()));
    }

    /**
     * Checks that a reader that is being used elsewhere is not unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenReaderIsLocked_keepsItLocked() throws Exception {
        final var source = write(createChunk(new UniformRandomizer(new Random(SEED)), RGB, RGB, true));
        try (final var reader = new BinaryReader(source)) {
            reader.read();
            final var writer = new BinaryWriter(reader, tempDir.resolve("locked.bin").toFile());

            assertThrows(GeometryDataException.class, writer::write);

            assertTrue(reader.isLocked());
        }
    }

    /**
     * Checks that version 2 fails when an index does not fit in 16 bits.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndIndexExceeds16Bits_throwsGeometryDataException() throws Exception {
        final var chunk = new DataChunk();
        chunk.setIndicesData(new int[]{0, WIDE_VERTICES, 1});
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 fails with lines, and that the writer is unlocked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHasLines_throwsGeometryDataException() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        chunk.setIndicesData(new int[]{0, 1});
        chunk.setPrimitiveType(PrimitiveType.LINES);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        final var ex = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(ex.getMessage().contains("version 3"));
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 fails with points that have indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHasIndexedPoints_throwsGeometryDataException() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        chunk.setIndicesData(new int[]{0, 1});
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        final var ex = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(ex.getMessage().contains("version 3"));
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that version 2 writes a chunk with a name and attributes, without them.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHasNameAndAttributes_writesChunkWithoutThem() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), RGB, RGB, true);
        chunk.setName("named");
        chunk.addVertexAttribute(new VertexAttribute("confidence", 1, new float[]{1.0f, 2.0f, 3.0f}));
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        writer.write();

        final var read = readFirstChunk(outF);
        assertChunkEquals(chunk, read);
        assertNull(read.getName());
        assertTrue(read.getVertexAttributes().isEmpty());
    }

    /**
     * Checks that version 2 writes the version byte and a chunk with the maximum number of vertices that reads back.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndChunkHas65535Vertices_writesVersion2() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), MAX_16_BIT_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(outF, List.of(chunk), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        writer.write();

        assertEquals(BinaryWriter.VERSION_2, Files.readAllBytes(outF.toPath())[0]);
        try (final var reader = new BinaryReader(outF)) {
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
            assertChunkEquals(chunk, reader.read().next());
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
        final var writerV2 = new BinaryWriter(new OBJReader(objFile), v2, listener);
        writerV2.setVersion(BinaryWriter.VERSION_2);
        writerV2.write();

        final var writerV3 = new BinaryWriter(new BinaryReader(v2), v3, listener);
        writerV3.setEndianType(EndianType.BIG_ENDIAN_TYPE);
        writerV3.write();

        final var chunksV2 = readAll(v2);
        final var chunksV3 = readAll(v3);
        assertEquals(chunksV2.size(), chunksV3.size());
        for (var i = 0; i < chunksV2.size(); i++) {
            assertChunkEquals(chunksV2.get(i), chunksV3.get(i));
            assertMaterialEquals(chunksV2.get(i).getMaterial(), chunksV3.get(i).getMaterial());
        }
        try (final var reader = new BinaryReader(v3)) {
            assertEquals(GeometryFormat.BINARY3, reader.getGeometryFormat());
        }
    }

    /**
     * Checks that a failure while writing leaves an invalid file, and unlocks the writer.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenReadingFailsAfterAChunk_leavesInvalidFile() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        final var reader = mock(GeometryReader.class);
        final var iterator = mock(DataChunkIterator.class);
        when(iterator.hasNext()).thenReturn(true);
        when(iterator.next()).thenReturn(chunk).thenThrow(new GeometryDataException());
        doReturn(iterator).when(reader).read();
        final var writer = new BinaryWriter(reader, outF);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
        assertTrue(outF.exists());
        final var bytes = Files.readAllBytes(outF.toPath());
        assertTrue(bytes.length >= HEADER_SIZE);
        assertArrayEquals(new byte[HEADER_SIZE], Arrays.copyOf(bytes, HEADER_SIZE));
        try (final var invalid = new BinaryReader(outF)) {
            assertFalse(invalid.isValidFile());
        }
    }

    /**
     * Checks that unexpected exceptions of the reader are wrapped into a {@link GeometryDataException}.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenReaderFailsUnexpectedly_throwsGeometryDataException() throws Exception {
        final var reader = mock(GeometryReader.class);
        doThrow(new IllegalStateException()).when(reader).read();
        final var writer = new BinaryWriter(reader, tempDir.resolve(OUTPUT_NAME).toFile());

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
    }

    /**
     * Checks that writing to the file read by the reader fails without touching it.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenOutputIsSourceFile_throwsIOExceptionAndKeepsFile() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var source = write(chunk);
        final var original = Files.readAllBytes(source.toPath());

        try (final var reader = new BinaryReader(source)) {
            final var writer = new BinaryWriter(reader, source);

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
     * Checks that a writer with a reader without file does not take it as the output file.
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
     * Checks that chunks with every new field written as binary v3 are read back unchanged, both whole and split into
     * chunks with a limited number of vertices.
     *
     * @param maxVertices maximum number of vertices in a chunk of the reader, or 0 to read them whole.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{index} - maxVertices = {0}")
    @CsvSource({"0", "6"})
    void write_whenChunksHaveEveryNewField_readsThemWithBinaryReader(final int maxVertices) throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var triangles = createChunk(randomizer, SMALL_VERTICES, RGB, true);
        addNewFields(triangles, randomizer, SMALL_VERTICES, CHUNK_NAME);
        final var lines = createChunk(randomizer, LINE_VERTICES, RGB, true);
        lines.setPrimitiveType(PrimitiveType.LINES);
        addNewFields(lines, randomizer, LINE_VERTICES, OTHER_CHUNK_NAME);
        final var outF = write(triangles, lines);

        final var read = new ArrayList<DataChunk>();
        try (final var reader = new BinaryReader(outF)) {
            if (maxVertices > 0) {
                reader.setMaxVerticesInChunk(maxVertices);
            }
            final var it = reader.read();
            while (it.hasNext()) {
                read.add(it.next());
            }
        }

        if (maxVertices == 0) {
            assertEquals(2, read.size());
            assertChunkEquals(triangles, read.get(0));
            assertNewFieldsEqual(triangles, read.get(0));
            assertChunkEquals(lines, read.get(1));
            assertNewFieldsEqual(lines, read.get(1));
        } else {
            assertTrue(read.size() > 2);
            var linePieces = 0;
            for (final var piece : read) {
                final var expected = piece.getPrimitiveType() == PrimitiveType.LINES ? lines : triangles;
                linePieces += expected == lines ? 1 : 0;
                final var vertices = piece.getVerticesCoordinatesData().length / 3;
                assertTrue(vertices <= maxVertices);
                assertEquals(expected.getName(), piece.getName());
                assertEquals(expected.getPrimitiveType(), piece.getPrimitiveType());
                assertArrayEquals(expected.getTransform().asMatrix().getBuffer(),
                        piece.getTransform().asMatrix().getBuffer(), 0.0);
                assertEquals(vertices * 2, piece.getSecondTextureCoordinatesData().length);
                assertEquals(vertices * RGB, piece.getFloatColorData().length);
                final var attribute = piece.getVertexAttribute(ATTRIBUTE_NAME);
                assertEquals(vertices, attribute.getVertexCount());
                assertEquals(1, attribute.getComponents());
            }
            assertTrue(linePieces > 0);
            assertTrue(linePieces < read.size());
        }
    }

    /**
     * Checks that an OBJ file with named objects, lines and points keeps names and primitive types through binary v3.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSourceIsObjWithNamesLinesAndPoints_roundTripsThroughBinary() throws Exception {
        final var obj = tempDir.resolve("names.obj");
        Files.writeString(obj, OBJ_WITH_NAMES);

        final var chunks = roundTrip(() -> {
            final var reader = new OBJReader(obj.toFile());
            reader.setSplitByNameEnabled(true);
            reader.setLinesAndPointsEnabled(true);
            return reader;
        });

        assertTrue(chunks.size() >= MIN_OBJ_CHUNKS);
        assertEquals("first", chunks.get(0).getName());
        assertEquals("second", chunks.get(1).getName());
        assertTrue(chunks.stream().anyMatch(chunk -> chunk.getPrimitiveType() == PrimitiveType.LINES));
        assertTrue(chunks.stream().anyMatch(chunk -> chunk.getPrimitiveType() == PrimitiveType.POINTS));
    }

    /**
     * Checks that a PLY file with an extra attribute, face colors and edges keeps them through binary v3.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSourceIsPlyWithAttributesEdgesAndFaceColors_roundTripsThroughBinary() throws Exception {
        final var ply = tempDir.resolve("extras.ply");
        Files.writeString(ply, PLY_WITH_EXTRAS);

        final var chunks = roundTrip(() -> {
            final var reader = new PLYReader(ply.toFile());
            reader.setEdgesEnabled(true);
            reader.setFaceColorsEnabled(true);
            return reader;
        });

        assertTrue(chunks.size() >= 2);
        assertTrue(chunks.stream().anyMatch(chunk -> chunk.getPrimitiveType() == PrimitiveType.LINES));
        assertTrue(chunks.stream().anyMatch(chunk -> chunk.getVertexAttribute("intensity") != null));
        assertTrue(chunks.stream().anyMatch(DataChunk::isColorDataAvailable));
    }

    /**
     * Checks that an STL file with a named solid keeps its name through binary v3.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSourceIsStlWithName_roundTripsThroughBinary() throws Exception {
        final var stl = tempDir.resolve("named.stl");
        Files.writeString(stl, STL_WITH_NAME);

        final var chunks = roundTrip(() -> new STLReader(stl.toFile()));

        assertEquals(1, chunks.size());
    }

    /**
     * Checks that version 2 reports exactly the features of a full chunk that it cannot hold.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion2AndFullChunk_reportsLostFeatures() throws Exception {
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(createFullChunk()), null);
        writer.setVersion(BinaryWriter.VERSION_2);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES, GeometryFeature.NAMES,
                GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                GeometryFeature.EXTRA_ATTRIBUTES,
                GeometryFeature.TRANSFORMS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURE_SAMPLING),
                writer.getLostFeatures());
    }

    /**
     * Checks that version 3 reports only the material names of a full chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenVersion3AndFullChunk_reportsMaterialNames() throws Exception {
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(createFullChunk()), null);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.MATERIAL_NAMES), writer.getLostFeatures());
    }

    /**
     * Checks that a plain chunk loses nothing in any version.
     *
     * @param version version to write.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(bytes = {BinaryWriter.VERSION_2, BinaryWriter.VERSION_3})
    void write_whenPlainChunk_reportsNothing(final byte version) throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(chunk), null);
        writer.setVersion(version);
        final var listener = mock(GeometryWriterListener.class);
        final var withListener = new BinaryWriter(writer.reader, writer.getFile(), listener);
        withListener.setVersion(version);

        withListener.write();

        assertTrue(withListener.getLostFeatures().isEmpty());
        verify(listener, never()).onFeatureLost(any(), any());
    }

    /**
     * Checks that the listener is notified once for each feature, also with several chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenSeveralChunksLoseSameFeature_notifiesListenerOnce() throws Exception {
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(),
                List.of(createFullChunk(), createFullChunk()), null);
        final var listener = mock(GeometryWriterListener.class);
        final var withListener = new BinaryWriter(writer.reader, writer.getFile(), listener);

        withListener.write();

        verify(listener).onFeatureLost(withListener, GeometryFeature.MATERIAL_NAMES);
        verify(listener, times(1)).onFeatureLost(any(), any());
    }

    /**
     * Checks that a strict writer fails with the lost feature and is unlocked afterwards.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenStrictAndFeatureLost_throwsLostDataExceptionAndUnlocks() throws Exception {
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(createFullChunk()), null);
        writer.setVersion(BinaryWriter.VERSION_2);
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertTrue(EnumSet.of(GeometryFeature.MATERIAL_NAMES, GeometryFeature.NAMES,
                GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                GeometryFeature.EXTRA_ATTRIBUTES,
                GeometryFeature.TRANSFORMS, GeometryFeature.PBR_MATERIALS, GeometryFeature.TEXTURE_SAMPLING)
                .contains(ex.getFeature()));
        assertFalse(writer.isLocked());
        assertDoesNotThrow(() -> writer.setStrict(false));
    }

    /**
     * Checks that a strict writer does not fail when nothing is lost.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenStrictAndNothingLost_writesFile() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(out, List.of(chunk), null);
        writer.setStrict(true);

        writer.write();

        assertChunkEquals(chunk, readFirstChunk(out));
    }

    /**
     * Checks that a texture without image is reported as lost.
     *
     * @param version version to write.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(bytes = {BinaryWriter.VERSION_2, BinaryWriter.VERSION_3})
    void write_whenTextureImageNotProvided_reportsTextures(final byte version) throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(chunk),
                w -> ((MaterialReaderListener) w.getInternalListeners())
                        .onValidateTexture(null, createTexture(0)));
        writer.setVersion(version);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that a texture whose image file does not exist is reported as lost.
     *
     * @param version version to write.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(bytes = {BinaryWriter.VERSION_2, BinaryWriter.VERSION_3})
    void write_whenTextureImageDoesNotExist_reportsTextures(final byte version) throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(chunk),
                w -> w.processTextureFile(createTexture(0), tempDir.resolve("missing.png").toFile()));
        writer.setVersion(version);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that a call to write while writing fails without breaking the writing in progress.
     *
     * @param version version to write.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(bytes = {BinaryWriter.VERSION_2, BinaryWriter.VERSION_3})
    void write_whenCalledWhileReading_doesNotBreakWriting(final byte version) throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var image = Files.copy(TestFiles.get(SOURCE_TEXTURE_NAME).toPath(), tempDir.resolve(TEXTURE_NAME));
        final var out = tempDir.resolve(OUTPUT_NAME).toFile();
        final var writer = createWriter(out, List.of(chunk), w -> {
            assertThrows(LockedException.class, w::write);
            w.processTextureFile(createTexture(0), image.toFile());
        });
        writer.setVersion(version);

        writer.write();

        assertTrue(out.length() > Files.size(image));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a strict writer fails when a texture image is not provided.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenStrictAndTextureImageNotProvided_throwsLostDataException() throws Exception {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        final var writer = createWriter(tempDir.resolve(OUTPUT_NAME).toFile(), List.of(chunk),
                w -> ((MaterialReaderListener) w.getInternalListeners())
                        .onValidateTexture(null, createTexture(0)));
        writer.setStrict(true);

        final var ex = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.TEXTURES, ex.getFeature());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForVersion3_writesFewerTriangles() throws Exception {
        final var file = tempDir.resolve("simplified.bin").toFile();
        final var writer = new BinaryWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), file);
        writer.setSimplifier(SimplifierTestData.simplifier());

        writer.write();

        final var triangles = SimplifierTestData.triangles(new BinaryReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that version 2 writes the end of textures only once when chunks are simplified, so it can be read back.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForVersion2_writesReadableFile() throws Exception {
        final var file = tempDir.resolve("simplified2.bin").toFile();
        final var writer = new BinaryWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f),
                SimplifierTestData.grid(2.0f)), file);
        writer.setVersion(BinaryWriter.VERSION_2);
        writer.setSimplifier(SimplifierTestData.simplifier());

        writer.write();

        final var chunks = SimplifierTestData.readAll(new BinaryReader(file));
        assertEquals(2, chunks.size());
        final var triangles = SimplifierTestData.triangles(new BinaryReader(file));
        assertTrue(triangles > 0 && triangles < 2 * SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Checks that a version 2 file can be read back when a chunk with colours loses all its triangles.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenColoredChunkLosesAllTrianglesForVersion2_writesReadableFile() throws Exception {
        final var collapsed = new DataChunk();
        collapsed.setVerticesCoordinatesData(new float[]{5, 5, 5, 5, 5, 5, 5, 5, 5});
        collapsed.setIndicesData(new int[]{0, 1, 2});
        collapsed.setColorData(new short[]{1, 2, 3, 1, 2, 3, 1, 2, 3});
        final var grid = SimplifierTestData.grid(0.0f);
        final var colors = new short[grid.getVerticesCoordinatesData().length];
        Arrays.fill(colors, (short) 1);
        grid.setColorData(colors);
        final var file = tempDir.resolve("collapsed2.bin").toFile();
        final var writer = new BinaryWriter(SimplifierTestData.reader(collapsed, grid), file);
        writer.setVersion(BinaryWriter.VERSION_2);
        writer.setSimplifier(SimplifierTestData.simplifier());

        writer.write();

        final var chunks = SimplifierTestData.readAll(new BinaryReader(file));
        assertEquals(2, chunks.size());
        assertNull(chunks.getFirst().getIndicesData());
        final var result = chunks.getLast();
        assertTrue(result.getIndicesData().length > 0);
        assertEquals(result.getVerticesCoordinatesData().length, result.getColorData().length);
        for (final var color : result.getColorData()) {
            assertEquals(1, color);
        }
    }

    /**
     * Checks that version 2 keeps the texture when chunks are simplified.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForTexturedVersion2_writesTextureAndFewerTriangles() throws Exception {
        final var obj = SimplifierTestData.writeTexturedObj(tempDir,
                TestFiles.get("obj/" + SimplifierTestData.TEXTURE_NAME).toPath()).toFile();
        final var file = tempDir.resolve("textured2.bin").toFile();
        try (var source = new OBJReader(obj)) {
            final var writer = new BinaryWriter(source, file, createListener(tempDir));
            writer.setVersion(BinaryWriter.VERSION_2);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var received = tempDir.resolve("received.jpg").toFile();
        final var listener = mock(BinaryReaderListener.class);
        when(listener.onTextureReceived(any(), anyInt(), anyInt(), anyInt())).thenReturn(received);
        when(listener.onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt())).thenReturn(true);
        final var triangles = SimplifierTestData.triangles(new BinaryReader(file, listener));

        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
        assertArrayEquals(Files.readAllBytes(tempDir.resolve(SimplifierTestData.TEXTURE_NAME)),
                Files.readAllBytes(received.toPath()));
    }

    /**
     * Checks that a writer without a scene writes the same bytes as develop, which does not know about scenes, for
     * static and animated sources. The digests are those of the files written by a build of develop.
     *
     * @param name     name of the source file.
     * @param animated true to enable animated reading of the source.
     * @param mode     little-endian version 3, big-endian version 3 with CRC, or version 2.
     * @param digest   SHA-256 of the file written by develop.
     * @throws Exception if writing fails.
     */
    @ParameterizedTest
    @CsvSource({
        "obj/pitcher.obj,false,le,40aaf8f7e2dc522a164b8692828f76d6a57dc001216614420675bc6d3ba20784",
        "obj/pitcher.obj,false,be-crc,e96819dbd4b3a43a890569c29519c7bf2cb4a4ea8059858af3649e76a8e87081",
        "obj/pitcher.obj,false,v2,5e1c2ed72d91feb257566199120a5d6d66f1900a2d05991779125ce268f9df99",
        "gltf/SimpleSkin.gltf,true,le,a1b5505d247d7b1d4c4da6e4658eef5ca2eee6948127f77a705d61ea378f03e0",
        "gltf/RiggedSimple.glb,false,le,1e43004b03c5d97ad2e07bf1119e9ff7812023eb3b1108e3d9c4aac2abcd8c7a",
        "gltf/RiggedSimple.glb,true,le,3a649a425333b96dbc455ebdb2d92abc05e0b3933d028e0b3f347b81c0897c7a",
        "gltf/RiggedSimple.glb,true,be-crc,2c44404dc87afa97c1c27d161e3382f13e1cd107238066f540214852e313f92e",
        "gltf/RiggedSimple.glb,true,v2,7a86791f4b7bff837085d9af0585e760c96da0ff37c10905e12042f95134cb97",
        "gltf/AnimatedMorphCube.glb,true,le,513fab4aa9e2edc4f9dffd39db5df39f7c4ee4ad9b6c34014065c79bc7f396c6",
        "gltf/AnimatedMorphCube.glb,true,be-crc,b1fbffd98878c7c3139590d6ca3311ce891aced25b4a01fd6871170e014c9ee8",
        "collada/authored-skinned-morphed.dae,false,le,"
                + "1eee4a32d64a7c2bc5c4223c5973ab9cfbf55b76f697263b5e851d4142dc586d",
        "collada/authored-skinned-morphed.dae,true,le,b48fd88fdc6185b140d4b5c7541f389464ffe8afef078c07d964ef35abaf7d3b",
        "collada/authored-skinned-morphed.dae,true,be-crc,"
                + "d2387beae9ec82b88cc0bfedefe605c2a048072567366809d7361bc71c898bae"})
    void write_whenNoSceneIsSet_writesSameBytesAsDevelop(
            final String name, final boolean animated, final String mode, final String digest) throws Exception {
        assertEquals(digest, digestOfConversion(name, animated, mode, false));
        assertEquals(digest, digestOfConversion(name, animated, mode, true));
    }

    /**
     * Checks that version 2 writes the vertices of a chunk placed by the matrix of its node, and that the listener
     * of the scene is told that the hierarchy is lost.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenNodeIsTranslatedForVersion2_placesVertices() throws Exception {
        final var scene = SceneTestSources.translatedScene();
        final var chunk = SceneTestSources.translatedChunk(scene);
        final var file = tempDir.resolve("translated2.bin").toFile();
        final var writer = new BinaryWriter(SceneTestSources.source(scene, List.of(chunk)), file);
        writer.setVersion(BinaryWriter.VERSION_2);
        writer.setScene(scene);
        writer.write();

        assertEquals(Set.of(GeometryFeature.SCENE_HIERARCHY), writer.getLostFeatures());
        SceneTestSources.assertTranslated(SceneTestSources.readAll(new BinaryReader(file)));
    }

    /**
     * Checks that version 2 reports the scene as lost and writes the rest pose with placed vertices, and that without
     * setting a scene the output does not depend on the source having one.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSceneIsSetForVersion2_writesRestPose() throws Exception {
        final var scene = SceneSamples.scene();
        final var chunks = SceneSamples.chunks(scene);
        final var expected = tempDir.resolve("expected2.bin").toFile();
        final var plain = tempDir.resolve("plain2.bin").toFile();
        final var withScene = tempDir.resolve("scene2.bin").toFile();
        final var expectedWriter = new BinaryWriter(SceneTestSources.source(null, chunks), expected);
        expectedWriter.setVersion(BinaryWriter.VERSION_2);
        expectedWriter.write();
        final var plainWriter = new BinaryWriter(SceneTestSources.source(scene, chunks), plain);
        plainWriter.setVersion(BinaryWriter.VERSION_2);
        plainWriter.write();
        final var sceneWriter = new BinaryWriter(SceneTestSources.source(scene, chunks), withScene);
        sceneWriter.setVersion(BinaryWriter.VERSION_2);
        sceneWriter.setScene(scene);
        sceneWriter.write();

        assertArrayEquals(Files.readAllBytes(expected.toPath()), Files.readAllBytes(plain.toPath()));
        assertTrue(sceneWriter.getLostFeatures().containsAll(List.of(
                GeometryFeature.SCENE_HIERARCHY, GeometryFeature.ANIMATIONS, GeometryFeature.SKINNING,
                GeometryFeature.MORPH_TARGETS, GeometryFeature.SCENE_CAMERAS)));
        assertFalse(sceneWriter.getLostFeatures().contains(GeometryFeature.TRANSFORMS));
        SceneTestSources.assertPlacedAtRest(scene, chunks,
                SceneTestSources.readAll(new BinaryReader(withScene)));
    }

    /**
     * Checks that a chunk that refers to a node that is not in the scene makes writing fail.
     *
     * @throws Exception if the writer cannot be configured.
     */
    @Test
    void write_whenNodeOfChunkIsNotInScene_throwsGeometryDataException() throws Exception {
        final var scene = SceneSamples.scene();
        final var chunk = SceneSamples.rigidChunk(SceneSamples.scene());
        final var writer = new BinaryWriter(SceneTestSources.source(null, List.of(chunk)),
                tempDir.resolve("foreign.bin").toFile());
        writer.setScene(scene);

        assertThrows(GeometryDataException.class, writer::write);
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
        final var output = tempDir.resolve("vertex.bin").toFile();
        final var writerListener = mock(GeometryWriterListener.class);
        final var vertexWriter = new BinaryWriter(SceneTestSources.source(null, chunks), output);
        vertexWriter.setListener(writerListener);
        vertexWriter.setScene(scene);

        vertexWriter.write();

        assertEquals(EnumSet.of(GeometryFeature.VERTEX_ANIMATIONS), vertexWriter.getLostFeatures());
        verify(writerListener).onFeatureLost(vertexWriter, GeometryFeature.VERTEX_ANIMATIONS);
        try (var vertexReader = new BinaryReader(output)) {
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
        final var output = tempDir.resolve("vertex.bin").toFile();
        final var vertexWriter = new BinaryWriter(SceneTestSources.source(null, List.of(chunk)), output);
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
        final var output = tempDir.resolve("vertex.bin").toFile();
        final var vertexWriter = new BinaryWriter(SceneTestSources.source(null, List.of(chunk)), output);
        vertexWriter.setScene(scene);
        vertexWriter.setStrict(true);

        final var exception = assertThrows(LostDataException.class, vertexWriter::write);

        assertEquals(GeometryFeature.VERTEX_ANIMATIONS, exception.getFeature());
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
     * Reads a mesh, writes it as binary v3 and reads the file, checking that every chunk keeps every field.
     *
     * @param factory creates the reader of the source, which is created twice.
     * @return chunks read from the binary file.
     * @throws Exception if any unexpected error occurs.
     */
    private List<DataChunk> roundTrip(final Callable<GeometryReader> factory) throws Exception {
        final var expected = new ArrayList<DataChunk>();
        try (final var reader = factory.call()) {
            final var it = reader.read();
            while (it.hasNext()) {
                expected.add(it.next());
            }
        }
        final var outF = tempDir.resolve(OUTPUT_NAME).toFile();
        try (final var reader = factory.call()) {
            new BinaryWriter(reader, outF).write();
        }
        final var actual = readAll(outF);

        assertEquals(expected.size(), actual.size());
        for (var i = 0; i < expected.size(); i++) {
            assertChunkEquals(expected.get(i), actual.get(i));
            assertNewFieldsEqual(expected.get(i), actual.get(i));
        }
        return actual;
    }

    /**
     * Sets every new field of a chunk.
     *
     * @param chunk      chunk to set.
     * @param randomizer randomizer.
     * @param vertices   number of vertices of the chunk.
     * @param name       name of the chunk.
     * @throws Exception if any unexpected error occurs.
     */
    private static void addNewFields(
            final DataChunk chunk, final UniformRandomizer randomizer, final int vertices, final String name)
            throws Exception {
        final var matrix = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
        for (var i = 0; i < MATRIX_SIZE; i++) {
            matrix.setElementAt(i, i, 1.0);
        }
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        matrix.setElementAt(1, MATRIX_SIZE - 1, TRANSLATION_Y);
        chunk.setName(name);
        chunk.setSecondTextureCoordinatesData(randomFloats(randomizer, vertices * 2));
        chunk.setFloatColorData(randomFloats(randomizer, vertices * RGB));
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE_NAME, 1, randomFloats(randomizer, vertices)));
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
    }

    /**
     * Checks the fields added to chunks: primitive type, name, second texture coordinates, float colors, extra
     * attributes and transform.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertNewFieldsEqual(final DataChunk expected, final DataChunk actual) {
        assertEquals(expected.getPrimitiveType(), actual.getPrimitiveType());
        assertEquals(expected.getName(), actual.getName());
        assertArrayEquals(expected.getSecondTextureCoordinatesData(), actual.getSecondTextureCoordinatesData(), 0.0f);
        assertArrayEquals(expected.getFloatColorData(), actual.getFloatColorData(), 0.0f);
        assertEquals(expected.getVertexAttributes().size(), actual.getVertexAttributes().size());
        for (final var attribute : expected.getVertexAttributes()) {
            final var read = actual.getVertexAttribute(attribute.getName());
            assertEquals(attribute.getComponents(), read.getComponents());
            assertArrayEquals(attribute.getValues(), read.getValues(), 0.0f);
        }
        assertEquals(expected.isTransformAvailable(), actual.isTransformAvailable());
        if (expected.isTransformAvailable()) {
            assertArrayEquals(expected.getTransform().asMatrix().getBuffer(),
                    actual.getTransform().asMatrix().getBuffer(), 0.0);
        }
    }

    /**
     * Creates a listener mock providing material and texture files found in a folder, and generated texture files
     * in the temporary folder.
     *
     * @param folder folder containing material and texture files.
     * @return created listener.
     */
    private GeometryWriterListener createListener(final Path folder) {
        final var listener = mock(GeometryWriterListener.class);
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
            final GeometryWriterListener listener, final List<AssertionError> lockFailures,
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
        final BinaryWriter writer = invocation.getArgument(0);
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
     * Creates a JSON file with textures, either embedded or only remote, from a mesh with every texture map.
     *
     * @param embedded true to embed the images, false to only write remote URLs.
     * @return created JSON file.
     * @throws Exception if something fails.
     */
    private File createJsonWithTextures(final boolean embedded) throws Exception {
        final var objFile = createObjWithAllTextureMaps(OBJ_LINES);
        final var jsonFile = tempDir.resolve("mesh.json").toFile();
        final var listener = mock(JsonWriterListener.class);
        doAnswer(invocation -> new File(tempDir.toFile(), new File(invocation.<String>getArgument(1)).getName()))
                .when(listener).onMaterialFileRequested(any(), anyString());
        doAnswer(invocation -> {
            final Texture texture = invocation.getArgument(1);
            texture.setValid(true);
            return new File(tempDir.toFile(), new File(texture.getFileName()).getName());
        }).when(listener).onValidateTexture(any(), any());
        doAnswer(invocation -> Files.createTempFile(tempDir, "tex", ".jpg").toFile())
                .when(listener).onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.<File>getArgument(1))
                .when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        doReturn("http://example.com/texture").when(listener).onRemoteTextureUrlRequested(any(), any(), any());
        final var out = new ByteArrayOutputStream();
        final var writer = new JsonWriter(new OBJReader(objFile), out, listener);
        writer.setEmbedTexturedEnabled(embedded);
        writer.setRemoteTextureUrlEnabled(!embedded);
        writer.write();
        Files.write(jsonFile.toPath(), out.toByteArray());
        return jsonFile;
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
     * Creates a writer whose reader returns the provided chunks.
     *
     * @param out    output file.
     * @param chunks chunks returned by the reader.
     * @param action action executed by the reader when it starts reading, which can deliver textures to the writer.
     *               It can be null.
     * @return created writer.
     * @throws Exception if any unexpected error occurs.
     */
    private static BinaryWriter createWriter(
            final File out, final List<DataChunk> chunks, final TextureAction action) throws Exception {
        final var holder = new AtomicReference<BinaryWriter>();
        final var reader = mock(GeometryReader.class);
        doAnswer(invocation -> {
            if (action != null) {
                action.run(holder.get());
            }
            final var iterator = chunks.iterator();
            return new DataChunkIterator() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public DataChunk next() {
                    return iterator.next();
                }
            };
        }).when(reader).read();
        final var writer = new BinaryWriter(reader, out);
        holder.set(writer);
        return writer;
    }

    /**
     * Converts a test file to binary and computes the digest of the result.
     *
     * @param name       name of the source file.
     * @param animated   true to enable animated reading of the source.
     * @param mode       little-endian version 3, big-endian version 3 with CRC, or version 2.
     * @param setNoScene true to set a null scene.
     * @return SHA-256 of the written file, in hexadecimal.
     * @throws Exception if writing fails.
     */
    private String digestOfConversion(final String name, final boolean animated, final String mode,
                                      final boolean setNoScene) throws Exception {
        final var input = TestFiles.get(name);
        final var file = tempDir.resolve("digest.bin").toFile();
        try (final var source = name.endsWith(".dae") ? new COLLADAReader(input)
                : name.endsWith(".obj") ? new OBJReader(input) : new GLTFReader(input)) {
            if (animated) {
                ((AnimatableReader) source).setAnimationEnabled(true);
            }
            final var writer = new BinaryWriter(source, file);
            if ("be-crc".equals(mode)) {
                writer.setEndianType(EndianType.BIG_ENDIAN_TYPE);
                writer.setChecksumEnabled(true);
            } else if ("v2".equals(mode)) {
                writer.setVersion(BinaryWriter.VERSION_2);
            }
            if (setNoScene) {
                writer.setScene(null);
            }
            writer.write();
        }
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(file.toPath())));
    }

    /**
     * Reads the first chunk of a binary file.
     *
     * @param file binary file.
     * @return first chunk.
     * @throws Exception if any unexpected error occurs.
     */
    private static DataChunk readFirstChunk(final File file) throws Exception {
        try (final var reader = new BinaryReader(file)) {
            return reader.read().next();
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
        try (final var reader = new BinaryReader(file)) {
            final var it = reader.read();
            while (it.hasNext()) {
                result.add(it.next());
            }
        }
        return result;
    }

    /**
     * Creates a listener of a binary reader that stores textures in temporary files.
     *
     * @param textureFiles list where the files of the received textures are added.
     * @return created listener.
     */
    private BinaryReaderListener createBinaryListener(final List<File> textureFiles) {
        final var listener = mock(BinaryReaderListener.class);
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
     * Creates a chunk with every field that a binary version can lose.
     *
     * @return created chunk.
     */
    private static DataChunk createFullChunk() {
        final var chunk = createChunk(new UniformRandomizer(new Random(SEED)), SMALL_VERTICES, RGB, true);
        chunk.setSecondTextureCoordinatesData(new float[SMALL_VERTICES * 2]);
        chunk.setFloatColorData(new float[SMALL_VERTICES * RGB]);
        chunk.setName(CHUNK_NAME);
        chunk.addVertexAttribute(new VertexAttribute(CHUNK_NAME, 1, new float[SMALL_VERTICES]));
        chunk.setTransform(new ProjectiveTransformation3D());

        final var material = new OBJMaterial(CHUNK_NAME);
        material.setMetallicFactor(1.0f);
        final var texture = createTexture(0);
        texture.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        material.setDiffuseTextureMap(texture);
        chunk.setMaterial(material);
        return chunk;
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
     * Checks that the floats of an array are the expected ones.
     *
     * @param file       file read.
     * @param section    offset of the chunk section.
     * @param descriptor position of the descriptor of the array.
     * @param expected   expected values.
     */
    private static void assertFloats(
            final V3File file, final long section, final long descriptor, final float[] expected) {
        final var offset = section + file.getLong(descriptor + DESCRIPTOR_OFFSET_OFFSET);
        assertEquals((long) expected.length * Float.BYTES, file.getLong(descriptor + DESCRIPTOR_SIZE_OFFSET));
        for (var i = 0; i < expected.length; i++) {
            assertEquals(expected[i], file.getFloat(offset + (long) i * Float.BYTES), 0.0f);
        }
    }

    /**
     * Gets the tags of the properties of a material section.
     *
     * @param file    file read.
     * @param section offset of the material section.
     * @return tags in order.
     */
    private static List<Integer> materialTags(final V3File file, final long section) {
        final var tags = new ArrayList<Integer>();
        final var count = file.getInt(section + MATERIAL_PROPERTY_COUNT_OFFSET);
        var position = section + MATERIAL_FIRST_PROPERTY_OFFSET;
        for (var i = 0; i < count; i++) {
            tags.add(file.getInt(position));
            final var elementSize = file.getInt(position + DESCRIPTOR_TYPE_OFFSET) == TYPE_UNSIGNED_BYTE ? 1
                    : Integer.BYTES;
            final var components = file.getInt(position + DESCRIPTOR_COMPONENTS_OFFSET);
            position += PROPERTY_HEADER_SIZE + (((long) components * elementSize + ALIGNMENT - 1) / ALIGNMENT)
                    * ALIGNMENT;
        }
        return tags;
    }

    /**
     * Checks the CRC32 of every section and of the table of contents when they are enabled.
     *
     * @param file     file read.
     * @param checksum true if CRC32 must be stored.
     */
    private static void assertCrcWhenEnabled(final V3File file, final boolean checksum) {
        assertEquals(checksum ? 1 : 0, file.getShort(HEADER_FLAGS_OFFSET) & FLAG_CRC);
        if (!checksum) {
            return;
        }
        final var entries = file.getInt(HEADER_ENTRY_COUNT_OFFSET);
        final var tocOffset = (int) file.getLong(HEADER_TOC_OFFSET_OFFSET);
        assertEquals(crc(file.bytes, tocOffset, entries * ENTRY_SIZE), file.getInt(HEADER_TOC_CRC_OFFSET) & INT_MASK);
        for (var i = 0; i < entries; i++) {
            final var entry = file.entryPosition(i);
            final var offset = (int) file.getLong(entry + ENTRY_OFFSET_OFFSET);
            final var size = (int) file.getLong(entry + ENTRY_SIZE_OFFSET);
            assertEquals(crc(file.bytes, offset, size), file.getInt(entry + ENTRY_CRC_OFFSET) & INT_MASK);
        }
    }

    /**
     * Action executed by the reader of a test when it starts reading.
     */
    @FunctionalInterface
    private interface TextureAction {

        /**
         * Runs the action.
         *
         * @param writer writer using the reader.
         * @throws IOException if an I/O error occurs.
         */
        void run(BinaryWriter writer) throws IOException;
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
         * Gets a 64-bit float.
         *
         * @param position position in the file.
         * @return value.
         */
        private double getDouble(final long position) {
            return buffer.getDouble((int) position);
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
                final var position = section + CHUNK_DESCRIPTORS_OFFSET
                        + (long) i * getInt(section + CHUNK_DESCRIPTOR_SIZE_OFFSET);
                if (getInt(position) == semantic) {
                    return position;
                }
            }
            throw new AssertionError("Missing array " + semantic);
        }
    }
}
