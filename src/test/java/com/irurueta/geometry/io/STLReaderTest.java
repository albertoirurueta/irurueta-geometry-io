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
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link STLReader}.
 */
class STLReaderTest {

    /**
     * Error tolerance when comparing floating point values.
     */
    private static final double ERROR = 1e-4;

    /**
     * Number of float values of the 3 corners of a triangle.
     */
    private static final int TRIANGLE_VALUES = 9;

    /**
     * Diffuse, specular and ambient RGBA bytes written after the MATERIAL= token.
     */
    private static final int[] MATERIAL_BYTES = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};

    /**
     * Expected diffuse RGB values of {@link #MATERIAL_BYTES}.
     */
    private static final int[] EXPECTED_DIFFUSE = {1, 2, 3};

    /**
     * Expected specular RGB values of {@link #MATERIAL_BYTES}.
     */
    private static final int[] EXPECTED_SPECULAR = {5, 6, 7};

    /**
     * Expected ambient RGB values of {@link #MATERIAL_BYTES}.
     */
    private static final int[] EXPECTED_AMBIENT = {9, 10, 11};

    /**
     * Size in bytes of the header of a binary STL file.
     */
    private static final int BINARY_HEADER_SIZE = 80;

    /**
     * Size in bytes of a triangle in a binary STL file.
     */
    private static final int BINARY_TRIANGLE_SIZE = 50;

    /**
     * Number of coordinates of a vertex or normal.
     */
    private static final int COMPONENTS = 3;

    /**
     * Seed of the randomiser that generates meshes.
     */
    private static final long SEED = 123456L;

    /**
     * Number of triangles of the generated meshes, so that they have more vertices than the default limit.
     */
    private static final int LARGE_MESH_TRIANGLES = 22000;

    /**
     * Number of triangles of the generated small mesh.
     */
    private static final int SMALL_MESH_TRIANGLES = 5;

    /**
     * Range of the random coordinates of the generated meshes.
     */
    private static final float COORDINATE_RANGE = 1000.0f;

    /**
     * Name of the first solid in naming tests.
     */
    private static final String SOLID_A = "a";

    /**
     * Name of the second solid in naming tests.
     */
    private static final String SOLID_B = "b";

    /**
     * Number of facets of a solid that is split in several chunks.
     */
    private static final int SPLIT_FACETS = 4;

    /**
     * Maximum number of vertices in a chunk that forces a solid to be split.
     */
    private static final int SPLIT_CHUNK = 6;

    /**
     * Path of a binary STL file.
     */
    private static final String BINARY_STL_PATH = "stl/pitcher-bin.stl";

    /**
     * Path of an ASCII STL file containing the same mesh as {@link #BINARY_STL_PATH}.
     */
    private static final String ASCII_STL_PATH = "stl/pitcher-ascii.stl";

    /**
     * Path of an OBJ file.
     */
    private static final String OBJ_PATH = "obj/books.obj";

    /**
     * Path of a file that does not exist.
     */
    private static final String NON_EXISTING_PATH = "./non-existing";

    /**
     * Arbitrary maximum number of vertices in a chunk used in constructors.
     */
    private static final int MAX_VERTICES_IN_CHUNK = 21423;

    /**
     * Arbitrary maximum number of vertices in a chunk used in setters.
     */
    private static final int NEW_MAX_VERTICES_IN_CHUNK = 521351;

    /**
     * Maximum number of vertices in a chunk used to iterate the pitcher meshes.
     */
    private static final int PITCHER_MAX_VERTICES_IN_CHUNK = 500;

    /**
     * Small maximum number of vertices in a chunk used to force several chunks.
     */
    private static final int SMALL_MAX_VERTICES_IN_CHUNK = 3;

    /**
     * Number of facets of the several chunks ASCII file.
     */
    private static final int N_FACETS = 5;

    /**
     * Largest chunk size used to check that no empty chunks are returned.
     */
    private static final int MAX_SMALL_CHUNK_SIZE = 16;

    /**
     * Number of triangles of the binary file with several triangles.
     */
    private static final int N_BINARY_TRIANGLES = 3;

    /**
     * Number of triangles of the binary file split in several chunks.
     */
    private static final int N_BINARY_CHUNK_TRIANGLES = 7;

    /**
     * Number of vertices of a triangle.
     */
    private static final int VERTICES_PER_TRIANGLE = 3;

    /**
     * Number of vertices of the binary file with several triangles.
     */
    private static final int N_BINARY_VERTICES = N_BINARY_TRIANGLES * VERTICES_PER_TRIANGLE;

    /**
     * Bytes appended after the triangles of a binary file.
     */
    private static final byte[] TRAILING_BYTES = {1, 2, 3, 4, 5, 6, 7};

    /**
     * Number of vertices of the ASCII file with several facets.
     */
    private static final int N_FACETS_VERTICES = N_FACETS * VERTICES_PER_TRIANGLE;

    /**
     * Number of vertices of the binary file split in several chunks.
     */
    private static final int N_BINARY_CHUNK_VERTICES = N_BINARY_CHUNK_TRIANGLES * VERTICES_PER_TRIANGLE;

    /**
     * Number of vertices of the single solid ASCII file (two facets).
     */
    private static final int N_SINGLE_SOLID_VERTICES = 6;

    /**
     * Number of normal coordinates of the single solid ASCII file (two facets).
     */
    private static final int N_SINGLE_SOLID_NORMAL_COORDINATES = 18;

    /**
     * Maximum coordinate of the single solid ASCII file.
     */
    private static final float SINGLE_SOLID_MAX = 2.0f;

    /**
     * Number of triangles declared in a binary file with more triangles than stored.
     */
    private static final int N_DECLARED_TRIANGLES = 5;

    /**
     * Number of triangles declared in a binary file that is too small for its triangles.
     */
    private static final int N_DECLARED_LARGE_TRIANGLES = 10;

    /**
     * Number of bytes removed from the end of a binary file to truncate a triangle.
     */
    private static final int TRUNCATED_BYTES = 20;

    /**
     * Size in bytes of the tiny body of crafted binary files.
     */
    private static final int TINY_BODY_SIZE = 10;

    /**
     * Size in bytes of the tiny body of a binary file declaring no triangles.
     */
    private static final int ZERO_TRIANGLES_BODY_SIZE = 3;

    /**
     * Number of bytes used to store the number of triangles in a binary file.
     */
    private static final int TRIANGLES_COUNT_SIZE = 4;

    /**
     * Largest signed 32 bit integer, as a number of declared triangles.
     */
    private static final long MAX_SIGNED_INT = 0x7FFFFFFFL;

    /**
     * Smallest signed 32 bit integer interpreted as unsigned, as a number of declared triangles.
     */
    private static final long MIN_SIGNED_INT_UNSIGNED = 0x80000000L;

    /**
     * Largest unsigned 32 bit integer minus one, as a number of declared triangles.
     */
    private static final long MAX_UNSIGNED_INT_MINUS_ONE = 0xFFFFFFFEL;

    /**
     * Largest unsigned 32 bit integer, as a number of declared triangles.
     */
    private static final long MAX_UNSIGNED_INT = 0xFFFFFFFFL;

    /**
     * Number of vertices of a cube.
     */
    private static final int CUBE_VERTICES = 8;

    /**
     * Number of indices of a cube (12 triangles).
     */
    private static final int CUBE_INDICES = 36;

    /**
     * Maximum number of vertices in a chunk used to split a cube in several chunks.
     */
    private static final int CUBE_MAX_VERTICES_IN_CHUNK = 10;

    /**
     * Number of vertices of two triangles sharing an edge, once merged.
     */
    private static final int MERGED_EDGE_VERTICES = 4;

    /**
     * Number of vertices of two triangles that share no vertex.
     */
    private static final int UNMERGED_EDGE_VERTICES = 6;

    /**
     * Number of values (normal and 3 vertices) of a triangle.
     */
    private static final int VALUES_PER_TRIANGLE = 12;

    /**
     * Largest value of a 5 bit colour channel.
     */
    private static final int MAX_5_BITS = 31;

    /**
     * Middle value of a 5 bit colour channel.
     */
    private static final int MIDDLE_5_BITS = 16;

    /**
     * Value of a middle 5 bit colour channel scaled to 8 bits.
     */
    private static final short MIDDLE_SCALED = 132;

    /**
     * Largest value of a colour channel.
     */
    private static final short MAX_COLOR = 255;

    /**
     * Bit of the attribute of a facet that tells if it has a colour.
     */
    private static final int COLOR_FLAG = 0x8000;

    /**
     * Number of bits of a colour channel in the attribute of a facet.
     */
    private static final int CHANNEL_BITS = 5;

    /**
     * Red channel of the object colour of the header.
     */
    private static final byte OBJECT_RED = 10;

    /**
     * Green channel of the object colour of the header.
     */
    private static final byte OBJECT_GREEN = 20;

    /**
     * Blue channel of the object colour of the header.
     */
    private static final byte OBJECT_BLUE = 30;

    /**
     * Alpha channel of the object colour of the header (opaque).
     */
    private static final byte OBJECT_ALPHA = (byte) 255;

    /**
     * Number of bytes of the colour token of the header.
     */
    private static final int COLOR_TOKEN_SIZE = 6;

    /**
     * Number of bytes of an RGBA colour of the header.
     */
    private static final int RGBA_SIZE = 4;

    /**
     * Offset of a colour token that does not fit in the header.
     */
    private static final int LATE_TOKEN_OFFSET = 72;

    /**
     * Offset of a material token whose value does not fit in the header.
     */
    private static final int LATE_MATERIAL_OFFSET = 66;

    /**
     * Offset of the colour token in the header used by the tests.
     */
    private static final int HEADER_TOKEN_OFFSET = 10;

    /**
     * Maximum transparency of a material.
     */
    private static final short MAX_TRANSPARENCY = 100;

    /**
     * Maximum number of vertices in a chunk that never splits the test files.
     */
    private static final int DEFAULT_CHUNK = STLReader.DEFAULT_MAX_VERTICES_IN_CHUNK;

    /**
     * ASCII solid with one facet, using lower case keywords and single blanks.
     */
    private static final String PLAIN_SOLID = "solid a\nfacet normal 0 0 1\nouter loop\nvertex 1.5 -2.25 0\n"
            + "vertex 3.5e1 0.1 1e-3\nvertex -0.0 16777217 100\nendloop\nendfacet\nendsolid a\n";

    /**
     * Vertex coordinates of {@link #PLAIN_SOLID}.
     */
    private static final float[] PLAIN_SOLID_COORDINATES = {1.5f, -2.25f, 0.0f, 35.0f, 0.1f, 0.001f, -0.0f,
        16777216.0f, 100.0f};

    /**
     * Normal coordinates of {@link #PLAIN_SOLID}.
     */
    private static final float[] PLAIN_SOLID_NORMALS = {0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f};

    /**
     * Folder where temporary files are created.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that STL reader constants match the ones of the PLY reader.
     */
    @Test
    void constants_whenCompared_areEqualToPLYReaderConstants() {
        assertEquals(STLReader.DEFAULT_MAX_VERTICES_IN_CHUNK, PLYReader.DEFAULT_MAX_VERTICES_IN_CHUNK);
        assertEquals(STLReader.MIN_MAX_VERTICES_IN_CHUNK, PLYReader.MIN_MAX_VERTICES_IN_CHUNK);
        assertEquals(STLReader.PROGRESS_DELTA, PLYReader.PROGRESS_DELTA, 0.0);
    }

    /**
     * Checks the empty constructor.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenEmpty_setsDefaultValues() throws IOException {
        try (final var reader = new STLReader()) {
            assertInitialState(reader, STLReader.DEFAULT_MAX_VERTICES_IN_CHUNK, false, null);
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks the constructor with maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenMaxVerticesInChunk_setsMaxVerticesInChunk() throws IOException {
        try (final var reader = new STLReader(MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(reader, MAX_VERTICES_IN_CHUNK, false, null);
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks that the constructor with maximum number of vertices in a chunk rejects invalid values.
     */
    @Test
    void constructor_whenInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new STLReader(0));
    }

    /**
     * Checks the constructor with file.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFile_setsFile() throws IOException {
        final var f = TestFiles.get(BINARY_STL_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        try (final var reader = new STLReader(f)) {
            assertInitialState(reader, STLReader.DEFAULT_MAX_VERTICES_IN_CHUNK, true, null);
        }
    }

    /**
     * Checks that the constructor with file fails when the file does not exist.
     */
    @Test
    void constructor_whenFileDoesNotExist_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);
        assertFalse(badF.exists());

        //noinspection resource
        assertThrows(IOException.class, () -> new STLReader(badF));
    }

    /**
     * Checks the constructor with file and maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFileAndMaxVerticesInChunk_setsFileAndMaxVerticesInChunk() throws IOException {
        final var f = TestFiles.get(BINARY_STL_PATH);

        try (final var reader = new STLReader(f, MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(reader, MAX_VERTICES_IN_CHUNK, true, null);
        }
    }

    /**
     * Checks that the constructor with file and maximum number of vertices in a chunk fails when the file does not
     * exist.
     */
    @Test
    void constructor_whenFileDoesNotExistAndMaxVerticesInChunk_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);

        //noinspection resource
        assertThrows(IOException.class, () -> new STLReader(badF, MAX_VERTICES_IN_CHUNK));
    }

    /**
     * Checks that the constructor with file and maximum number of vertices in a chunk rejects invalid values.
     */
    @Test
    void constructor_whenFileAndInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        final var f = TestFiles.get(BINARY_STL_PATH);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new STLReader(f, 0));
    }

    /**
     * Checks the constructor with listener.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenListener_setsListener() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new STLReader(listener)) {
            assertInitialState(reader, STLReader.DEFAULT_MAX_VERTICES_IN_CHUNK, false, listener);
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks the constructor with listener and maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenListenerAndMaxVerticesInChunk_setsListenerAndMaxVerticesInChunk() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new STLReader(listener, MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(reader, MAX_VERTICES_IN_CHUNK, false, listener);
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks that the constructor with listener and maximum number of vertices in a chunk rejects invalid values.
     */
    @Test
    void constructor_whenListenerAndInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        final var listener = mock(GeometryReaderListener.class);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new STLReader(listener, 0));
    }

    /**
     * Checks the constructor with file and listener.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFileAndListener_setsFileAndListener() throws IOException {
        final var f = TestFiles.get(BINARY_STL_PATH);
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new STLReader(f, listener)) {
            assertInitialState(reader, STLReader.DEFAULT_MAX_VERTICES_IN_CHUNK, true, listener);
        }
    }

    /**
     * Checks that the constructor with file and listener fails when the file does not exist.
     */
    @Test
    void constructor_whenFileDoesNotExistAndListener_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);
        final var listener = mock(GeometryReaderListener.class);

        //noinspection resource
        assertThrows(IOException.class, () -> new STLReader(badF, listener));
    }

    /**
     * Checks the constructor with file, listener and maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFileListenerAndMaxVerticesInChunk_setsAllParameters() throws IOException {
        final var f = TestFiles.get(BINARY_STL_PATH);
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new STLReader(f, listener, MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(reader, MAX_VERTICES_IN_CHUNK, true, listener);
        }
    }

    /**
     * Checks that the constructor with file, listener and maximum number of vertices in a chunk fails when the file
     * does not exist.
     */
    @Test
    void constructor_whenFileDoesNotExistListenerAndMaxVerticesInChunk_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);
        final var listener = mock(GeometryReaderListener.class);

        //noinspection resource
        assertThrows(IOException.class, () -> new STLReader(badF, listener, MAX_VERTICES_IN_CHUNK));
    }

    /**
     * Checks that the constructor with file, listener and maximum number of vertices in a chunk rejects invalid
     * values.
     */
    @Test
    void constructor_whenFileListenerAndInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        final var f = TestFiles.get(BINARY_STL_PATH);
        final var listener = mock(GeometryReaderListener.class);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new STLReader(f, listener, 0));
    }

    /**
     * Checks that setting a file makes the reader ready.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void setFile_whenFileProvided_makesReaderReady() throws LockedException, IOException {
        final var f = TestFiles.get(OBJ_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        try (final var reader = new STLReader()) {
            assertFalse(reader.hasFile());
            assertFalse(reader.isReady());

            reader.setFile(f);

            assertTrue(reader.hasFile());
            assertTrue(reader.isReady());
        }
    }

    /**
     * Checks that a listener can be set.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void setListener_whenNotLocked_setsListener() throws LockedException, IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new STLReader()) {
            assertNull(reader.getListener());

            reader.setListener(listener);

            assertSame(listener, reader.getListener());
        }
    }

    /**
     * Checks that the maximum number of vertices in a chunk can be set.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenValidValue_setsValue() throws LockedException, IOException {
        try (final var reader = new STLReader()) {
            assertEquals(OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());

            reader.setMaxVerticesInChunk(NEW_MAX_VERTICES_IN_CHUNK);

            assertEquals(NEW_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that invalid maximum number of vertices in a chunk is rejected.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenInvalidValue_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new STLReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setMaxVerticesInChunk(0));
        }
    }

    /**
     * Checks that valid ASCII and binary STL files are considered valid.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void isValidFile_whenAsciiAndBinaryFiles_returnsTrue() throws LockedException, IOException {
        for (final var f : List.of(TestFiles.get(ASCII_STL_PATH), TestFiles.get(BINARY_STL_PATH), writeSingleSolid(),
                writeBinary("valid.stl", N_BINARY_TRIANGLES, N_BINARY_TRIANGLES))) {
            assertTrue(f.isFile());

            try (final var reader = new STLReader(f)) {
                assertTrue(reader.isValidFile());
            }
        }
    }

    /**
     * Checks that a binary file whose header starts with {@code solid} is valid, with and without trailing bytes.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void isValidFile_whenBinaryWithSolidHeader_returnsTrue() throws LockedException, IOException {
        final var exact = writeBinaryWithSolidHeader("exact.stl", new byte[0]);
        final var trailing = writeBinaryWithSolidHeader("trailing.stl", TRAILING_BYTES);

        try (final var reader = new STLReader(exact)) {
            assertTrue(reader.isValidFile());
        }
        try (final var reader = new STLReader(trailing)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that files that are not STL files are not valid.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void isValidFile_whenNotStl_returnsFalse() throws LockedException, IOException {
        final var obj = TestFiles.get(OBJ_PATH);
        assertTrue(obj.isFile());
        final var text = writeAscii("text.txt", "this is not an stl file\n");
        final var truncated = writeBinary("truncated.stl", N_DECLARED_TRIANGLES, 1);
        final var empty = writeAscii("empty.stl", "");

        for (final var f : List.of(obj, text, truncated, empty)) {
            try (final var reader = new STLReader(f)) {
                assertFalse(reader.isValidFile());
            }
        }
    }

    /**
     * Checks that a file that declares no triangles is valid only when nothing follows the triangle count.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenBinaryDeclaresZeroTriangles_isValidOnlyWithoutTrailingBytes() throws Exception {
        final var exact = tempDir.resolve("exact.stl");
        Files.write(exact, new byte[BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE]);
        final var zeros = tempDir.resolve("zeros.stl");
        Files.write(zeros, new byte[BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + ZERO_TRIANGLES_BODY_SIZE]);

        try (final var reader = new STLReader(exact.toFile())) {
            assertTrue(reader.isValidFile());
        }
        try (final var reader = new STLReader(zeros.toFile())) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a binary file with triangles and trailing bytes is valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenBinaryHasTrailingBytes_returnsTrue() throws Exception {
        final var f = writeBinary("trailing.stl", N_BINARY_TRIANGLES, N_BINARY_TRIANGLES);
        Files.write(f.toPath(), new byte[ZERO_TRIANGLES_BODY_SIZE], StandardOpenOption.APPEND);

        try (final var reader = new STLReader(f)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a file that is validated twice can still be read afterwards.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenCalledTwice_leavesFileReadyToRead() throws Exception {
        for (final var f : List.of(writeSingleSolid(), writeBinary("twice.stl", N_BINARY_TRIANGLES,
                N_BINARY_TRIANGLES))) {
            try (final var reader = new STLReader(f)) {
                assertTrue(reader.isValidFile());
                assertTrue(reader.isValidFile());
                assertFalse(reader.isLocked());

                final var chunks = readSolidChunks(reader);
                assertEquals(1, chunks.size());
                assertTrue(chunks.getFirst().vertices() > 0);
            }
        }
    }

    /**
     * Checks that validating a locked reader or one without file fails.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenLockedOrWithoutFile_throwsException() throws Exception {
        try (final var reader = new STLReader()) {
            assertThrows(IOException.class, reader::isValidFile);
        }

        try (final var reader = new STLReader(writeSingleSolid())) {
            reader.read();
            assertThrows(LockedException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that a binary file is read, and that the reader notifies its listener while locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinaryFile_returnsIteratorAndNotifiesListener() throws Exception {
        final var f = TestFiles.get(BINARY_STL_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var reader = new STLReader(f, listener)) {
            assertNotNull(reader.read());

            assertNull(reader.getSolidName());
            assertNotNull(reader.getNumberOfVertices());
            verify(listener, times(1)).onReadStart(reader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that a binary file exposes no solid name and a number of vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinaryFileAndChunkSize_hasNoSolidNameAndHasNumberOfVertices() throws Exception {
        final var file = TestFiles.get(BINARY_STL_PATH);
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var reader = new STLReader(file, PITCHER_MAX_VERTICES_IN_CHUNK)) {
            reader.setListener(listener);

            reader.read();

            assertNull(reader.getSolidName());
            assertNotNull(reader.getNumberOfVertices());
            verify(listener, times(1)).onReadStart(reader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that an ASCII file exposes its solid name and no number of vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiFileAndChunkSize_hasSolidNameAndZeroNumberOfVertices() throws Exception {
        final var file = TestFiles.get(ASCII_STL_PATH);
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var reader = new STLReader(file, PITCHER_MAX_VERTICES_IN_CHUNK)) {
            reader.setListener(listener);

            reader.read();

            assertNotNull(reader.getSolidName());
            assertNotNull(reader.getNumberOfVertices());
            assertEquals(0L, reader.getNumberOfVertices().longValue());
            verify(listener, times(1)).onReadStart(reader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that binary and ASCII files containing the same mesh are iterated into equivalent chunks, and that
     * listeners are notified once while the readers are locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryAndAsciiFilesOfSameMesh_returnsEquivalentChunks() throws Exception {
        final var fileStlBin = TestFiles.get(BINARY_STL_PATH);
        final var fileStlAscii = TestFiles.get(ASCII_STL_PATH);

        final var binFailures = new ArrayList<AssertionError>();
        final var binProgresses = new ArrayList<Float>();
        final var binListener = createCheckingListener(binFailures, binProgresses);
        final var asciiFailures = new ArrayList<AssertionError>();
        final var asciiProgresses = new ArrayList<Float>();
        final var asciiListener = createCheckingListener(asciiFailures, asciiProgresses);

        try (final var binReader = new STLReader(fileStlBin, PITCHER_MAX_VERTICES_IN_CHUNK);
             final var asciiReader = new STLReader(fileStlAscii, PITCHER_MAX_VERTICES_IN_CHUNK)) {
            binReader.setListener(binListener);
            asciiReader.setListener(asciiListener);

            final var binIt = binReader.read();
            final var asciiIt = asciiReader.read();

            // check correctness of chunks
            while (binIt.hasNext() && asciiIt.hasNext()) {
                assertChunksAreEquivalent(binIt.next(), asciiIt.next());
            }

            assertFalse(binIt.hasNext(), "Wrong number of chunks in binary STL");
            assertFalse(asciiIt.hasNext(), "Wrong number of chunks in ASCII STL");

            verify(binListener, times(1)).onReadStart(binReader);
            verify(binListener, times(1)).onReadEnd(binReader);
            verify(asciiListener, times(1)).onReadStart(asciiReader);
            verify(asciiListener, times(1)).onReadEnd(asciiReader);
            assertTrue(binFailures.isEmpty());
            assertTrue(asciiFailures.isEmpty());
            assertProgressValid(binProgresses);
            assertProgressValid(asciiProgresses);
        }
    }

    /**
     * Checks that an ASCII STL file containing a single solid with two facets is read into a single chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiSingleSolid_returnsSingleChunkWithAllVertices() throws Exception {
        final var f = writeSingleSolid();

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertTrue(it.hasNext());

            final var chunk = it.next();
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);

            assertEquals(N_SINGLE_SOLID_VERTICES, chunk.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals(N_SINGLE_SOLID_VERTICES, chunk.getIndicesData().length);
            assertEquals(N_SINGLE_SOLID_NORMAL_COORDINATES, chunk.getNormalsData().length);
            assertEquals(0.0f, chunk.getMinX());
            assertEquals(SINGLE_SOLID_MAX, chunk.getMaxX());
            assertEquals(0.0f, chunk.getMinZ());
            assertEquals(SINGLE_SOLID_MAX, chunk.getMaxZ());
            assertEquals(1.0f, chunk.getNormalsData()[2]);
        }
    }

    /**
     * Checks that an ASCII solid exposes its name and locks the reader until it has been fully iterated.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiSingleSolid_locksReaderUntilIterationEnds() throws Exception {
        final var f = writeSingleSolid();

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();

            assertTrue(reader.isLocked());
            assertEquals("my solid", reader.getSolidName().trim());
            assertEquals(0L, reader.getNumberOfVertices());

            it.next();
            assertFalse(it.hasNext());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the listener is notified once at the start and once at the end of reading an ASCII solid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiSingleSolid_notifiesStartAndEndOnce() throws Exception {
        final var f = writeSingleSolid();
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var reader = new STLReader(f)) {
            reader.setListener(listener);

            final var it = reader.read();
            it.next();
            assertFalse(it.hasNext());

            verify(listener, times(1)).onReadStart(reader);
            verify(listener, times(1)).onReadEnd(reader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that a small chunk size splits an ASCII solid into several chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiAndSmallChunkSize_returnsSeveralChunks() throws Exception {
        final var sb = new StringBuilder("solid s\n");
        for (var i = 0; i < N_FACETS; i++) {
            sb.append(facet(0, 0, 1, i, 0, 0, i, 1, 0, i, 0, 1));
        }
        sb.append("endsolid s\n");
        final var f = writeAscii("chunks.stl", sb.toString());

        try (final var reader = new STLReader(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var it = reader.read();
            var count = 0;
            var vertices = 0;
            while (it.hasNext()) {
                final var chunk = it.next();
                if (chunk.getVerticesCoordinatesData() != null) {
                    vertices += chunk.getVerticesCoordinatesData().length / COMPONENTS;
                }
                count++;
            }
            assertTrue(count > 1);
            assertEquals(N_FACETS_VERTICES, vertices);
        }
    }

    /**
     * Checks that no chunk without vertices is returned when the last facet of a solid fills a chunk, also when another
     * solid follows.
     *
     * @param maxVerticesInChunk maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("smallChunkSizes")
    void read_whenAsciiAndLastFacetFillsChunk_returnsNoEmptyChunks(final int maxVerticesInChunk) throws Exception {
        final var sb = new StringBuilder();
        for (final var name : List.of("a", "b")) {
            sb.append("solid ").append(name).append('\n');
            for (var i = 0; i < N_FACETS; i++) {
                sb.append(facet(0, 0, 1, i, 0, 0, i, 1, 0, i, 0, 1));
            }
            sb.append("endsolid ").append(name).append('\n');
        }
        final var f = writeAscii("full.stl", sb.toString());

        try (final var reader = new STLReader(f, maxVerticesInChunk)) {
            final var it = reader.read();
            var vertices = 0;
            while (it.hasNext()) {
                final var coordinates = it.next().getVerticesCoordinatesData();
                assertNotNull(coordinates);
                vertices += coordinates.length / COMPONENTS;
            }
            assertEquals(2 * N_FACETS_VERTICES, vertices);
        }
    }

    /**
     * Checks that an ASCII solid without facets yields an empty chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiEmptySolid_returnsEmptyChunk() throws Exception {
        final var f = writeAscii("empty.stl", "solid empty\nendsolid empty\n");

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            final var chunk = it.next();
            assertNull(chunk.getVerticesCoordinatesData());
            assertNull(chunk.getIndicesData());
            assertNull(chunk.getNormalsData());
            assertFalse(it.hasNext());
        }
    }

    /**
     * Checks that a binary file whose header starts with {@code solid} is read as binary, with and without
     * trailing bytes.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinaryWithSolidHeader_readsBinaryData() throws Exception {
        for (final var f : List.of(writeBinaryWithSolidHeader("exact.stl", new byte[0]),
                writeBinaryWithSolidHeader("trailing.stl", TRAILING_BYTES))) {
            try (final var reader = new STLReader(f)) {
                final var chunks = readSolidChunks(reader);

                assertEquals(1, chunks.size());
                assertEquals(N_BINARY_VERTICES, chunks.getFirst().vertices());
                assertNull(chunks.getFirst().name());
            }
        }
    }

    /**
     * Checks that each solid of an ASCII file is read in its own chunk, and that the solid name follows the last
     * chunk read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiTwoSolids_returnsOneChunkPerSolid() throws Exception {
        final var f = writeAscii("two.stl", asciiSolid("a", 1) + asciiSolid("b", 2));

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertEquals("a", reader.getSolidName());
            assertTrue(it.hasNext());

            final var first = it.next();
            assertEquals(VERTICES_PER_TRIANGLE, first.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals("a", reader.getSolidName());
            assertTrue(it.hasNext());

            final var second = it.next();
            assertEquals(2 * VERTICES_PER_TRIANGLE, second.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals("b", reader.getSolidName());
            assertFalse(it.hasNext());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the chunks of several named solids carry the name of their solid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiNamedSolids_setsNameInEachChunk() throws Exception {
        final var f = writeAscii("names.stl", asciiSolid(SOLID_A, 1) + asciiSolid(SOLID_B, 2));

        final var chunks = readChunks(f, false, DEFAULT_CHUNK);

        assertEquals(2, chunks.size());
        assertEquals(SOLID_A, chunks.get(0).getName());
        assertEquals(SOLID_B, chunks.get(1).getName());
    }

    /**
     * Checks that every chunk of a solid split in several chunks carries the solid name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiSolidSplitInChunks_setsNameInAllChunks() throws Exception {
        final var f = writeAscii("split.stl", asciiSolid(SOLID_A, SPLIT_FACETS));

        final var chunks = readChunks(f, false, SPLIT_CHUNK);

        assertTrue(chunks.size() > 1);
        for (final var chunk : chunks) {
            assertEquals(SOLID_A, chunk.getName());
        }
    }

    /**
     * Checks that chunks of an unnamed solid have no name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiSolidWithoutName_leavesChunkNameNull() throws Exception {
        final var f = writeAscii("noname.stl", asciiSolid("", 1));

        final var chunks = readChunks(f, false, DEFAULT_CHUNK);

        assertEquals(1, chunks.size());
        assertNull(chunks.getFirst().getName());
    }

    /**
     * Checks that chunks of a binary file have no name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinaryFile_leavesChunkNameNull() throws Exception {
        final var chunks = readChunks(TestFiles.get(BINARY_STL_PATH), false, PITCHER_MAX_VERTICES_IN_CHUNK);

        assertFalse(chunks.isEmpty());
        for (final var chunk : chunks) {
            assertNull(chunk.getName());
        }
    }

    /**
     * Checks that three solids are read in three chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiThreeSolids_returnsThreeChunks() throws Exception {
        final var f = writeAscii("three.stl", asciiSolid("a", 1) + asciiSolid("b", 2) + asciiSolid("c", 3));

        try (final var reader = new STLReader(f)) {
            assertEquals(List.of(new SolidChunk("a", VERTICES_PER_TRIANGLE),
                    new SolidChunk("b", 2 * VERTICES_PER_TRIANGLE),
                    new SolidChunk("c", 3 * VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
    }

    /**
     * Checks that solids are read with any kind of line ending.
     *
     * @param eol line ending.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void read_whenAsciiSolidsWithLineEnding_returnsOneChunkPerSolid(final String eol) throws Exception {
        final var f = writeAscii("eol.stl", (asciiSolid("a", 1) + asciiSolid("b", 2)).replace("\n", eol));

        try (final var reader = new STLReader(f)) {
            assertEquals(List.of(new SolidChunk("a", VERTICES_PER_TRIANGLE),
                    new SolidChunk("b", 2 * VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
    }

    /**
     * Checks that unnamed solids are read and have an empty name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiUnnamedSolids_returnsChunksWithEmptyName() throws Exception {
        final var f = writeAscii("unnamed.stl", asciiSolid("", 1) + asciiSolid("", 2));

        try (final var reader = new STLReader(f)) {
            assertEquals(List.of(new SolidChunk("", VERTICES_PER_TRIANGLE),
                    new SolidChunk("", 2 * VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
    }

    /**
     * Checks that solids whose {@code endsolid} has no name are separated correctly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiEndsolidWithoutName_returnsOneChunkPerSolid() throws Exception {
        final var f = writeAscii("endnoname.stl", asciiSolid("a", 1).replace("endsolid a", "endsolid")
                + asciiSolid("b", 2).replace("endsolid b", "endsolid"));

        try (final var reader = new STLReader(f)) {
            assertEquals(List.of(new SolidChunk("a", VERTICES_PER_TRIANGLE),
                    new SolidChunk("b", 2 * VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
    }

    /**
     * Checks that an empty solid between other solids is skipped.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiEmptySolidInTheMiddle_skipsEmptySolid() throws Exception {
        final var f = writeAscii("middle.stl", asciiSolid("a", 1) + asciiSolid("empty", 0) + asciiSolid("c", 2));

        try (final var reader = new STLReader(f)) {
            assertEquals(List.of(new SolidChunk("a", VERTICES_PER_TRIANGLE),
                    new SolidChunk("c", 2 * VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
    }

    /**
     * Checks that an empty solid at the start or at the end of a file with other solids is skipped.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiEmptySolidAtStartOrEnd_skipsEmptySolid() throws Exception {
        final var first = writeAscii("first.stl", asciiSolid("empty", 0) + asciiSolid("b", 1));
        final var last = writeAscii("last.stl", asciiSolid("a", 1) + asciiSolid("empty", 0));

        try (final var reader = new STLReader(first)) {
            assertEquals(List.of(new SolidChunk("b", VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
        try (final var reader = new STLReader(last)) {
            assertEquals(List.of(new SolidChunk("a", VERTICES_PER_TRIANGLE)), readSolidChunks(reader));
        }
    }

    /**
     * Checks that solids split by the maximum number of vertices in a chunk keep their own chunks and names.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiSolidsAndSmallChunkSize_splitsEachSolidInItsOwnChunks() throws Exception {
        final var f = writeAscii("split.stl", asciiSolid("a", N_FACETS) + asciiSolid("b", N_FACETS));

        try (final var reader = new STLReader(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var chunks = readSolidChunks(reader);

            var vertices = 0;
            var aChunks = 0;
            var bChunks = 0;
            var bStarted = false;
            for (final var chunk : chunks) {
                if (chunk.vertices() == 0) {
                    continue;
                }
                if ("b".equals(chunk.name())) {
                    bStarted = true;
                    bChunks++;
                } else {
                    assertEquals("a", chunk.name());
                    // all chunks of "a" come before the ones of "b"
                    assertFalse(bStarted);
                    aChunks++;
                }
                vertices += chunk.vertices();
            }
            assertTrue(aChunks > 1);
            assertTrue(bChunks > 1);
            assertEquals(2 * N_FACETS_VERTICES, vertices);
        }
    }

    /**
     * Checks that malformed ASCII files raise a geometry data exception when read.
     *
     * @param content malformed file content.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "solid a\nfoo\n",
            "solid a\nfacet foo 0 0 1\n",
            "solid a\nfacet\n",
            "solid a\nouter foo\n",
            "solid a\nouter\n",
            "solid a\nfacet normal 0 0\n",
            "solid a\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\n",
            "solid a\nfacet normal 0 0 1\nouter loop\n"
    })
    void next_whenAsciiMalformed_throwsGeometryDataException(final String content) throws Exception {
        final var f = writeAscii("bad.stl", content);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that malformed numbers in ASCII files do not escape as unchecked exceptions.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenAsciiVertexNotANumber_throwsGeometryDataException() throws Exception {
        final var f = writeAscii("nan.stl", "solid a\nfacet normal 0 0 1\nouter loop\nvertex a b c\n");

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that keywords of ASCII files are recognised in any case.
     *
     * @param content ASCII solid written with keywords in upper or mixed case.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "SOLID a\nFACET NORMAL 0 0 1\nOUTER LOOP\nVERTEX 1.5 -2.25 0\nVERTEX 3.5E1 0.1 1E-3\n"
                    + "VERTEX -0.0 16777217 100\nENDLOOP\nENDFACET\nENDSOLID a\n",
            "Solid a\nfAcEt NoRmAl 0 0 1\nOuter Loop\nVerTex 1.5 -2.25 0\nverteX 3.5e1 0.1 1e-3\n"
                    + "vERTEX -0.0 16777217 100\nEndLoop\nendFacet\nEndSolid a\n"
    })
    void next_whenAsciiKeywordsInMixedCase_readsSameData(final String content) throws Exception {
        final var f = writeAscii("case.stl", content);

        assertPlainSolid(f);
    }

    /**
     * Checks that words of ASCII files can be separated by any number of blanks, tabs and line endings.
     *
     * @param separator text that replaces each blank of the file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"   ", "\t", " \t \t", "\n\n", "\r\n\t"})
    void next_whenAsciiHasSeveralBlanksAndTabs_readsSameData(final String separator) throws Exception {
        final var body = PLAIN_SOLID.substring(PLAIN_SOLID.indexOf('\n'), PLAIN_SOLID.lastIndexOf("endsolid"));
        final var f = writeAscii("blanks.stl",
                "solid a" + body.replace(" ", separator).replace("\n", separator + "\n" + separator)
                        + "endsolid a\n");

        assertPlainSolid(f);
    }

    /**
     * Checks that corrupt numbers are reported with the failure of the JDK parser.
     *
     * @param number corrupt number.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"a", "1.2.3", "1,5", "--1", "1e", "0x1", "."})
    void next_whenAsciiNumberIsCorrupt_throwsGeometryDataExceptionWithNumberFormatCause(final String number)
            throws Exception {
        final var f = writeAscii("corrupt.stl", "solid a\nfacet normal 0 0 1\nouter loop\nvertex 0 " + number);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            final var e = assertThrows(GeometryDataException.class, it::next);
            assertInstanceOf(NumberFormatException.class, e.getCause());
            final var expected = assertThrows(NumberFormatException.class, () -> Float.parseFloat(number));
            assertEquals(expected.getMessage(), e.getCause().getMessage());
        }
    }

    /**
     * Checks that a file that ends where a number is expected fails.
     *
     * @param content truncated ASCII solid.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "solid a\nfacet normal",
            "solid a\nfacet normal 0 0 ",
            "solid a\nfacet normal 0 0 1\nouter loop\nvertex",
            "solid a\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0\n\n"
    })
    void next_whenAsciiFileIsCutBeforeNumber_throwsGeometryDataExceptionWithNullPointerCause(final String content)
            throws Exception {
        final var f = writeAscii("cut.stl", content);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            final var e = assertThrows(GeometryDataException.class, it::next);
            assertInstanceOf(NullPointerException.class, e.getCause());
        }
    }

    /**
     * Checks that a file that ends where a keyword is expected fails.
     *
     * @param content truncated ASCII solid.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "solid a\nfacet ",
            "solid a\nfacet normal 0 0 1\nouter ",
            "solid a\nfacet normal 0 0 1\nouter loop\nvert",
            "solid a\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\n",
            "solid a\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\nvertex 0 1 0\nendloop\n"
    })
    void next_whenAsciiFileIsCutBeforeKeyword_throwsGeometryDataExceptionWithoutCause(final String content)
            throws Exception {
        final var f = writeAscii("cut.stl", content);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            final var e = assertThrows(GeometryDataException.class, it::next);
            assertNull(e.getCause());
        }
    }

    /**
     * Checks that words that are not ASCII are not taken as keywords, even when ignoring case would make one
     * of their characters match an ASCII letter.
     *
     * @param content ASCII solid with a word that is not ASCII where a statement is expected.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "solid a\nfacét normal 0 0 1\n",
            "solid a\nfacet normal 0 0 1\nendloop\nend\u017folid a\n",
            "solid a\nfacet n\u00f3rmal 0 0 1\n",
            "solid a\nfacet normal 0 0 1\nouter l\u00f3op\n"
    })
    void next_whenAsciiKeywordIsNotAscii_throwsGeometryDataException(final String content) throws Exception {
        final var f = tempDir.resolve("unicode.stl").toFile();
        Files.writeString(f.toPath(), content, StandardCharsets.UTF_8);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertThrows(GeometryDataException.class, it::next);
        }
    }

    /**
     * Checks that a file containing only the "solid" keyword is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAsciiOnlyMagic_throwsGeometryDataException() throws Exception {
        final var f = writeAscii("magic.stl", "solid");

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a file shorter than the "solid" keyword is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileTooShort_throwsGeometryDataException() throws Exception {
        final var f = writeAscii("short.stl", "sol");

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a binary STL with several triangles is read in one chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinary_returnsAllTriangles() throws Exception {
        final var f = writeBinary("bin.stl", N_BINARY_TRIANGLES, N_BINARY_TRIANGLES);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            final var chunk = it.next();
            assertFalse(it.hasNext());
            assertEquals(N_BINARY_VERTICES, chunk.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals(N_BINARY_VERTICES, chunk.getIndicesData().length);
            assertEquals(1.0f, chunk.getNormalsData()[1]);
            assertEquals(0.0f, chunk.getMinX());
            assertEquals(2.0f, chunk.getMaxX());
        }
    }

    /**
     * Checks that a binary STL exposes its number of vertices and no solid name, and notifies the end of reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinary_exposesNumberOfVerticesAndNotifiesEnd() throws Exception {
        final var f = writeBinary("bin.stl", N_BINARY_TRIANGLES, N_BINARY_TRIANGLES);
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var reader = new STLReader(f)) {
            reader.setListener(listener);

            final var it = reader.read();
            assertEquals((long) N_BINARY_VERTICES, reader.getNumberOfVertices());
            assertNull(reader.getSolidName());

            it.next();
            assertFalse(it.hasNext());
            verify(listener, times(1)).onReadEnd(reader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that a binary STL is split in several chunks when chunk size is small.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryAndSmallChunkSize_returnsSeveralChunks() throws Exception {
        final var f = writeBinary("binchunks.stl", N_BINARY_CHUNK_TRIANGLES, N_BINARY_CHUNK_TRIANGLES);

        try (final var reader = new STLReader(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var it = reader.read();
            var count = 0;
            var vertices = 0;
            while (it.hasNext()) {
                vertices += it.next().getVerticesCoordinatesData().length / COMPONENTS;
                count++;
            }
            assertEquals(N_BINARY_CHUNK_TRIANGLES, count);
            assertEquals(N_BINARY_CHUNK_VERTICES, vertices);
        }
    }

    /**
     * Checks that a binary STL with zero triangles has no chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void hasNext_whenBinaryWithoutTriangles_returnsFalse() throws Exception {
        final var f = writeBinary("binempty.stl", 0, 0);

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertEquals(0L, reader.getNumberOfVertices());
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);
        }
    }

    /**
     * Checks that a binary STL declaring more triangles than stored fails.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryTruncatedTriangles_throwsException() throws Exception {
        final var f = writeBinary("bintrunc.stl", N_DECLARED_TRIANGLES, 2);

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a binary STL truncated in the middle of a triangle fails.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryTruncatedMidTriangle_throwsException() throws Exception {
        final var f = writeBinary("bintrunc2.stl", 2, 2);
        final var bytes = Files.readAllBytes(f.toPath());
        Files.write(f.toPath(), Arrays.copyOf(bytes, bytes.length - TRUNCATED_BYTES));

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a binary STL with a huge triangle count and no data fails with an exception.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryHugeTriangleCount_throwsException() throws Exception {
        final var buffer = ByteBuffer.allocate(BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(BINARY_HEADER_SIZE);
        buffer.putInt(-1);
        final var f = tempDir.resolve("binhuge.stl").toFile();
        Files.write(f.toPath(), buffer.array());

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that crafted binary STL files with a tiny body are rejected when they are read.
     *
     * @param declared number of declared triangles (unsigned 32 bit).
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, MAX_SIGNED_INT, MIN_SIGNED_INT_UNSIGNED, MAX_UNSIGNED_INT_MINUS_ONE,
            MAX_UNSIGNED_INT})
    void read_whenBinaryDeclaresMoreTrianglesThanFits_throwsGeometryDataException(final long declared)
            throws Exception {
        final var buffer = ByteBuffer.allocate(BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + TINY_BODY_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(BINARY_HEADER_SIZE);
        buffer.putInt((int) declared);
        final var f = tempDir.resolve("crafted" + declared + ".stl").toFile();
        Files.write(f.toPath(), buffer.array());

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a binary STL declaring zero triangles with a tiny body reads without triangles.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenBinaryDeclaresZeroTrianglesWithTinyBody_hasNoData() throws Exception {
        final var buffer = ByteBuffer.allocate(BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + ZERO_TRIANGLES_BODY_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        final var f = tempDir.resolve("zero.stl").toFile();
        Files.write(f.toPath(), buffer.array());

        try (final var reader = new STLReader(f)) {
            final var it = reader.read();
            assertFalse(it.hasNext());
        }
    }

    /**
     * Checks that binary files shorter than the header plus triangle count are rejected with a checked exception.
     *
     * @param length file length in bytes.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {BINARY_HEADER_SIZE + 1, BINARY_HEADER_SIZE + 2, BINARY_HEADER_SIZE + 3})
    void read_whenBinaryShorterThanHeader_throwsGeometryDataException(final int length) throws Exception {
        final var bytes = new byte[length];
        final var f = tempDir.resolve("short" + length + ".stl").toFile();
        Files.write(f.toPath(), bytes);

        try (final var reader = new STLReader(f)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that the reader is unlocked after a corrupted ASCII file fails while reading or iterating, so that it
     * can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readAndIterate_whenAsciiFileIsCorrupted_unlocksReader() throws Exception {
        final var ascii = writeAscii("corrupted.stl", "solid broken\n facet normal 0 0 1\n  outer loop\n"
                + "   vertex 0 0 0\n   vertex 1 0 0\n   vertex a b c\n  endloop\n endfacet\nendsolid broken\n");

        try (final var reader = new STLReader(ascii)) {
            assertThrows(GeometryDataException.class, () -> iterateAll(reader));
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the reader is unlocked after a corrupted binary file fails while reading or iterating, so that it
     * can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readAndIterate_whenBinaryFileIsCorrupted_unlocksReader() throws Exception {
        final var binary = writeBinary("declared.stl", N_DECLARED_LARGE_TRIANGLES, 2);

        try (final var reader = new STLReader(binary)) {
            assertThrows(GeometryDataException.class, () -> iterateAll(reader));
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that VisCAM / SolidView facet colours are decoded (bit 15 set, blue in the lowest bits).
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryWithoutHeaderColorAndColoredFacet_returnsDecodedColors() throws Exception {
        final var attribute = visCamAttribute(MAX_5_BITS, MIDDLE_5_BITS, 0);
        final var f = writeBinaryTriangles("viscam.stl", new byte[BINARY_HEADER_SIZE],
                List.of(triangle(0), triangle(1)), new int[]{attribute, attribute});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertTrue(chunk.isColorDataAvailable());
            assertEquals(COMPONENTS, chunk.getColorComponents());
            assertArrayEquals(new short[]{MAX_COLOR, MIDDLE_SCALED, 0, MAX_COLOR, MIDDLE_SCALED, 0,
                    MAX_COLOR, MIDDLE_SCALED, 0, MAX_COLOR, MIDDLE_SCALED, 0, MAX_COLOR, MIDDLE_SCALED, 0,
                    MAX_COLOR, MIDDLE_SCALED, 0, }, chunk.getColorData());
            assertFalse(chunk.isMaterialAvailable());
        }
    }

    /**
     * Checks that VisCAM / SolidView facet blue channel is read from the lowest bits.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryWithoutHeaderColorAndBlueFacet_returnsBlueInThirdComponent() throws Exception {
        final var f = writeBinaryTriangles("viscamblue.stl", new byte[BINARY_HEADER_SIZE],
                List.of(triangle(0)), new int[]{visCamAttribute(0, 0, MAX_5_BITS)});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertArrayEquals(new short[]{0, 0, MAX_COLOR, 0, 0, MAX_COLOR, 0, 0, MAX_COLOR}, chunk.getColorData());
        }
    }

    /**
     * Checks that Materialise facet colours are decoded (bit 15 clear, red in the lowest bits) and that facets
     * using the object colour get the colour of the header.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryWithHeaderColor_returnsDecodedAndObjectColors() throws Exception {
        final var f = writeBinaryTriangles("materialise.stl", colorHeader(),
                List.of(triangle(0), triangle(1)),
                new int[]{materialiseAttribute(MAX_5_BITS, MIDDLE_5_BITS, 0), COLOR_FLAG});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertArrayEquals(new short[]{MAX_COLOR, MIDDLE_SCALED, 0, MAX_COLOR, MIDDLE_SCALED, 0,
                    MAX_COLOR, MIDDLE_SCALED, 0, OBJECT_RED, OBJECT_GREEN, OBJECT_BLUE,
                    OBJECT_RED, OBJECT_GREEN, OBJECT_BLUE, OBJECT_RED, OBJECT_GREEN, OBJECT_BLUE},
                    chunk.getColorData());
        }
    }

    /**
     * Checks that Materialise blue channel is read from bits 10 to 14.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryWithHeaderColorAndBlueFacet_returnsBlueInThirdComponent() throws Exception {
        final var f = writeBinaryTriangles("materialiseblue.stl", colorHeader(),
                List.of(triangle(0)), new int[]{materialiseAttribute(0, 0, MAX_5_BITS)});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertArrayEquals(new short[]{0, 0, MAX_COLOR, 0, 0, MAX_COLOR, 0, 0, MAX_COLOR}, chunk.getColorData());
        }
    }

    /**
     * Checks that facets without colour get white after a coloured facet in files without header colour.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryMixedFacets_fillsEarlierAndLaterFacetsWithWhite() throws Exception {
        final var colored = visCamAttribute(MAX_5_BITS, 0, 0);
        final var f = writeBinaryTriangles("mixed.stl", new byte[BINARY_HEADER_SIZE],
                List.of(triangle(0), triangle(1), triangle(2)), new int[]{0, colored, 0});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertArrayEquals(new short[]{MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR,
                    MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR, 0, 0, MAX_COLOR, 0, 0, MAX_COLOR, 0, 0,
                    MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR, MAX_COLOR,
                    MAX_COLOR, MAX_COLOR, MAX_COLOR}, chunk.getColorData());
        }
    }

    /**
     * Checks that a chunk without coloured facets keeps colour data unavailable, while a later chunk with colours
     * has them.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenOnlySomeChunksHaveColors_leavesOthersWithoutColorData() throws Exception {
        final var f = writeBinaryTriangles("colorchunks.stl", new byte[BINARY_HEADER_SIZE],
                List.of(triangle(0), triangle(1)), new int[]{0, visCamAttribute(MAX_5_BITS, 0, 0)});

        try (final var reader = new STLReader(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var it = reader.read();
            assertNull(it.next().getColorData());
            assertNotNull(it.next().getColorData());
        }
    }

    /**
     * Checks that files without colours return no colour data, in binary and ASCII formats.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenNoColors_returnsNullColorData() throws Exception {
        final var binary = writeBinaryTriangles("nocolor.stl", new byte[BINARY_HEADER_SIZE],
                List.of(triangle(0)), new int[]{0});
        final var ascii = writeSingleSolid();

        for (final var f : List.of(binary, ascii)) {
            try (final var reader = new STLReader(f)) {
                final var chunk = reader.read().next();

                assertNull(chunk.getColorData());
                assertFalse(chunk.isColorDataAvailable());
            }
        }
    }

    /**
     * Checks that facets using the object colour are not coloured when the header colour is not present and the
     * colour bit is clear.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHeaderColorAndNoColoredFacets_returnsNullColorDataButMaterial() throws Exception {
        final var f = writeBinaryTriangles("objectcolor.stl", colorHeader(),
                List.of(triangle(0)), new int[]{COLOR_FLAG});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertNull(chunk.getColorData());
            assertTrue(chunk.isMaterialAvailable());
        }
    }

    /**
     * Checks that the colour of the header is returned as a material shared by all chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHeaderColor_returnsSharedMaterialWithDiffuseColorAndTransparency() throws Exception {
        final var header = colorHeader();
        // alpha 0 is fully transparent
        header[HEADER_TOKEN_OFFSET + COLOR_TOKEN_SIZE + COMPONENTS] = 0;
        final var f = writeBinaryTriangles("headercolor.stl", header,
                List.of(triangle(0), triangle(1)), new int[]{0, 0});

        try (final var reader = new STLReader(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var it = reader.read();
            final var first = it.next();
            final var second = it.next();

            final var material = first.getMaterial();
            assertSame(material, second.getMaterial());
            assertEquals(OBJECT_RED, material.getDiffuseRedColor());
            assertEquals(OBJECT_GREEN, material.getDiffuseGreenColor());
            assertEquals(OBJECT_BLUE, material.getDiffuseBlueColor());
            assertEquals(MAX_TRANSPARENCY, material.getTransparency());
            assertFalse(material.isSpecularColorAvailable());
        }
    }

    /**
     * Checks that an opaque header colour gives a material without transparency.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHeaderColorIsOpaque_returnsMaterialWithZeroTransparency() throws Exception {
        final var f = writeBinaryTriangles("opaque.stl", colorHeader(), List.of(triangle(0)), new int[]{0});

        try (final var reader = new STLReader(f)) {
            assertEquals(0, reader.read().next().getMaterial().getTransparency());
        }
    }

    /**
     * Checks that the material of the header is returned with diffuse, specular and ambient colours.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHeaderMaterial_returnsDiffuseSpecularAndAmbientColors() throws Exception {
        final var header = new byte[BINARY_HEADER_SIZE];
        putToken(header, HEADER_TOKEN_OFFSET, "MATERIAL=", MATERIAL_BYTES);
        final var f = writeBinaryTriangles("headermaterial.stl", header,
                List.of(triangle(0)), new int[]{0});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            final var material = chunk.getMaterial();
            assertEquals(EXPECTED_DIFFUSE[0], material.getDiffuseRedColor());
            assertEquals(EXPECTED_DIFFUSE[1], material.getDiffuseGreenColor());
            assertEquals(EXPECTED_DIFFUSE[2], material.getDiffuseBlueColor());
            assertEquals(EXPECTED_SPECULAR[0], material.getSpecularRedColor());
            assertEquals(EXPECTED_SPECULAR[1], material.getSpecularGreenColor());
            assertEquals(EXPECTED_SPECULAR[2], material.getSpecularBlueColor());
            assertEquals(EXPECTED_AMBIENT[0], material.getAmbientRedColor());
            assertEquals(EXPECTED_AMBIENT[1], material.getAmbientGreenColor());
            assertEquals(EXPECTED_AMBIENT[2], material.getAmbientBlueColor());
            assertFalse(material.isTransparencyAvailable());
            // without COLOR= the facet attribute uses the VisCAM layout
            assertNull(chunk.getColorData());
        }
    }

    /**
     * Checks that a header without tokens gives no material.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHeaderWithoutTokens_returnsNoMaterial() throws Exception {
        final var f = writeBinaryTriangles("plainheader.stl", new byte[BINARY_HEADER_SIZE],
                List.of(triangle(0)), new int[]{0});

        try (final var reader = new STLReader(f)) {
            assertFalse(reader.read().next().isMaterialAvailable());
        }
    }

    /**
     * Checks that header tokens whose values do not fit in the header are ignored.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHeaderTokensAreTruncated_ignoresThem() throws Exception {
        final var header = new byte[BINARY_HEADER_SIZE];
        putToken(header, LATE_TOKEN_OFFSET, "COLOR=");
        final var f = writeBinaryTriangles("truncatedcolor.stl", header,
                List.of(triangle(0)), new int[]{COLOR_FLAG});

        try (final var reader = new STLReader(f)) {
            final var chunk = reader.read().next();

            assertFalse(chunk.isMaterialAvailable());
            // VisCAM layout: bit 15 set means the facet has a colour
            assertNotNull(chunk.getColorData());
        }

        final var materialHeader = new byte[BINARY_HEADER_SIZE];
        putToken(materialHeader, LATE_MATERIAL_OFFSET, "MATERIAL=",
                Arrays.copyOf(MATERIAL_BYTES, MATERIAL_BYTES.length - 1));
        final var g = writeBinaryTriangles("truncatedmaterial.stl", materialHeader,
                List.of(triangle(0)), new int[]{0});

        try (final var reader = new STLReader(g)) {
            assertFalse(reader.read().next().isMaterialAvailable());
        }
    }

    /**
     * Checks that a color token that fits exactly at the end of the header is read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenColorTokenEndsAtHeaderEnd_readsColor() throws Exception {
        final var header = new byte[BINARY_HEADER_SIZE];
        putToken(header, BINARY_HEADER_SIZE - COLOR_TOKEN_SIZE - RGBA_SIZE, "COLOR=",
                OBJECT_RED, OBJECT_GREEN, OBJECT_BLUE, OBJECT_ALPHA);
        final var f = writeBinaryTriangles("endcolor.stl", header, List.of(triangle(0)), new int[]{0});

        try (final var reader = new STLReader(f)) {
            assertEquals(OBJECT_BLUE, reader.read().next().getMaterial().getDiffuseBlueColor());
        }
    }

    /**
     * Checks that vertices are not merged by default.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isMergeVerticesEnabled_whenDefault_isFalseAndVerticesAreNotMerged() throws Exception {
        final var f = writeBinaryTriangles("unmerged.stl", new byte[BINARY_HEADER_SIZE],
                cubeTriangles(), new int[CUBE_INDICES / COMPONENTS]);

        try (final var reader = new STLReader(f)) {
            assertFalse(STLReader.DEFAULT_MERGE_VERTICES_ENABLED);
            assertFalse(reader.isMergeVerticesEnabled());

            final var chunk = reader.read().next();

            assertEquals(CUBE_INDICES, chunk.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals(CUBE_INDICES, chunk.getIndicesData().length);
        }
    }

    /**
     * Checks that the option to merge vertices can be changed, and not while reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setMergeVerticesEnabled_whenLocked_throwsLockedException() throws Exception {
        try (final var reader = new STLReader(writeSingleSolid())) {
            reader.setMergeVerticesEnabled(true);
            assertTrue(reader.isMergeVerticesEnabled());
            reader.setMergeVerticesEnabled(false);
            assertFalse(reader.isMergeVerticesEnabled());

            reader.setMergeVerticesEnabled(true);
            reader.read();
            assertThrows(LockedException.class, () -> reader.setMergeVerticesEnabled(false));
            assertTrue(reader.isMergeVerticesEnabled());
        }
    }

    /**
     * Checks that a binary cube is read with 8 vertices, 36 indices and averaged normals.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryCubeAndMergeEnabled_returnsEightVerticesWithAveragedNormals() throws Exception {
        final var f = writeBinaryTriangles("cube.stl", new byte[BINARY_HEADER_SIZE],
                cubeTriangles(), new int[CUBE_INDICES / COMPONENTS]);

        try (final var reader = new STLReader(f)) {
            reader.setMergeVerticesEnabled(true);

            final var chunk = reader.read().next();

            assertMergedCube(chunk);
        }
    }

    /**
     * Checks that an ASCII cube is read with 8 vertices, 36 indices and averaged normals.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenAsciiCubeAndMergeEnabled_returnsEightVerticesWithAveragedNormals() throws Exception {
        final var sb = new StringBuilder("solid cube\n");
        for (final var triangle : cubeTriangles()) {
            sb.append(facet(triangle));
        }
        final var f = writeAscii("cube-ascii.stl", sb.append("endsolid cube\n").toString());

        try (final var reader = new STLReader(f)) {
            reader.setMergeVerticesEnabled(true);

            final var chunk = reader.read().next();

            assertMergedCube(chunk);
        }
    }

    /**
     * Checks that every triangle of a merged reading equals the one of the unmerged reading, in both formats.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMergeEnabled_returnsSameTrianglesAsUnmergedRead() throws Exception {
        final var binary = writeBinaryTriangles("same.stl", new byte[BINARY_HEADER_SIZE],
                cubeTriangles(), new int[CUBE_INDICES / COMPONENTS]);

        final var unmerged = readChunks(binary, false, DEFAULT_CHUNK).getFirst();
        final var merged = readChunks(binary, true, DEFAULT_CHUNK).getFirst();

        assertEquals(CUBE_INDICES, unmerged.getIndicesData().length);
        for (var i = 0; i < CUBE_INDICES; i++) {
            assertEquals(i, unmerged.getIndicesData()[i]);
            for (var j = 0; j < COMPONENTS; j++) {
                assertEquals(unmerged.getVerticesCoordinatesData()[COMPONENTS * i + j],
                        merged.getVerticesCoordinatesData()[COMPONENTS * merged.getIndicesData()[i] + j], 0.0f);
            }
        }
    }

    /**
     * Checks that vertices with the same position but different colours are not merged, and that they are merged
     * when colours are equal.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMergeEnabledAndDifferentColors_doesNotMergeVertices() throws Exception {
        final var triangles = List.of(new float[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0},
                new float[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 0, 1});
        final var different = writeBinaryTriangles("diffcolor.stl", new byte[BINARY_HEADER_SIZE], triangles,
                new int[]{visCamAttribute(MAX_5_BITS, 0, 0), 0});
        final var same = writeBinaryTriangles("samecolor.stl", new byte[BINARY_HEADER_SIZE], triangles,
                new int[]{0, 0});

        final var differentChunk = readChunks(different, true, DEFAULT_CHUNK).getFirst();
        final var sameChunk = readChunks(same, true, DEFAULT_CHUNK).getFirst();

        assertEquals(UNMERGED_EDGE_VERTICES, differentChunk.getVerticesCoordinatesData().length / COMPONENTS);
        assertEquals(UNMERGED_EDGE_VERTICES * COMPONENTS, differentChunk.getColorData().length);
        assertEquals(MERGED_EDGE_VERTICES, sameChunk.getVerticesCoordinatesData().length / COMPONENTS);
    }

    /**
     * Checks that a negative zero is merged with a zero.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMergeEnabledAndNegativeZero_mergesWithZero() throws Exception {
        final var f = writeAscii("negzero.stl", "solid z\n"
                + facet(0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0)
                + facet(0, 0, 1, -0.0f, -0.0f, 0, 1, 0, 0, 0, 0, 1) + "endsolid z\n");

        final var chunk = readChunks(f, true, DEFAULT_CHUNK).getFirst();

        assertEquals(MERGED_EDGE_VERTICES, chunk.getVerticesCoordinatesData().length / COMPONENTS);
    }

    /**
     * Checks that opposite normals of a merged vertex keep the normal of the first facet.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMergeEnabledAndOppositeNormals_keepsFirstNormal() throws Exception {
        final var f = writeBinaryTriangles("opposite.stl", new byte[BINARY_HEADER_SIZE],
                List.of(new float[]{0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0},
                        new float[]{0, 0, -1, 0, 0, 0, 1, 0, 0, 0, 1, 0}),
                new int[]{0, 0});

        final var chunk = readChunks(f, true, DEFAULT_CHUNK).getFirst();

        assertEquals(COMPONENTS, chunk.getVerticesCoordinatesData().length / COMPONENTS);
        assertEquals(UNMERGED_EDGE_VERTICES, chunk.getIndicesData().length);
        final var normals = chunk.getNormalsData();
        for (var i = 0; i < COMPONENTS; i++) {
            assertEquals(0.0f, normals[COMPONENTS * i], 0.0f);
            assertEquals(0.0f, normals[COMPONENTS * i + 1], 0.0f);
            assertEquals(1.0f, normals[COMPONENTS * i + 2], 0.0f);
        }
    }

    /**
     * Checks that vertices are only merged within each chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMergeEnabledAndSeveralChunks_mergesWithinEachChunk() throws Exception {
        final var f = writeBinaryTriangles("cubechunks.stl", new byte[BINARY_HEADER_SIZE],
                cubeTriangles(), new int[CUBE_INDICES / COMPONENTS]);

        final var chunks = readChunks(f, true, CUBE_MAX_VERTICES_IN_CHUNK);

        var vertices = 0;
        var indices = 0;
        for (final var chunk : chunks) {
            final var chunkVertices = chunk.getVerticesCoordinatesData().length / COMPONENTS;
            assertTrue(chunkVertices <= CUBE_MAX_VERTICES_IN_CHUNK);
            for (final var index : chunk.getIndicesData()) {
                assertTrue(index >= 0 && index < chunkVertices);
            }
            vertices += chunkVertices;
            indices += chunk.getIndicesData().length;
        }
        assertTrue(chunks.size() > 1);
        assertEquals(CUBE_INDICES, indices);
        assertTrue(vertices > CUBE_VERTICES);
        assertTrue(vertices < CUBE_INDICES);
    }

    /**
     * Checks that a mesh with more vertices than the default limit is read in one chunk with high limits, with
     * the same geometry as with the default limit.
     *
     * @param ascii true to use an ASCII file, false for a binary one.
     * @param merge true to merge vertices.
     * @param limit maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("largeMeshCases")
    void next_whenMoreVerticesThanDefaultLimit_readsOneChunkWithSameGeometry(
            final boolean ascii, final boolean merge, final int limit) throws Exception {
        final var f = writeRandomMesh("large.stl", ascii, LARGE_MESH_TRIANGLES);

        final var expected = readChunks(f, merge, GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK);
        final var chunks = readChunks(f, merge, limit);

        assertTrue(expected.size() > 1);
        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(LARGE_MESH_TRIANGLES * COMPONENTS, chunk.getIndicesData().length);
        assertTrue(chunk.getVerticesCoordinatesData().length / COMPONENTS > GeometryReader.MAX_VERTICES_16_BIT_INDICES);
        assertArrayEquals(trianglePositions(expected), trianglePositions(chunks), (float) ERROR);
    }

    /**
     * Checks that a small mesh is read with an unlimited number of vertices in a chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSmallMeshAndUnlimitedVertices_readsOneChunk() throws Exception {
        final var f = writeRandomMesh("small.stl", false, SMALL_MESH_TRIANGLES);

        final var chunks = readChunks(f, false, GeometryReader.UNLIMITED_VERTICES);

        assertEquals(1, chunks.size());
        assertEquals(SMALL_MESH_TRIANGLES * COMPONENTS, chunks.get(0).getIndicesData().length);
        assertEquals(SMALL_MESH_TRIANGLES * COMPONENTS * COMPONENTS,
                chunks.get(0).getVerticesCoordinatesData().length);
    }

    /**
     * Asserts that a file contains the data of {@link #PLAIN_SOLID}.
     *
     * @param f file to be read.
     * @throws Exception if reading or iterating fails.
     */
    private static void assertPlainSolid(final File f) throws Exception {
        final var chunks = readChunks(f, false, DEFAULT_CHUNK);

        assertEquals(1, chunks.size());
        assertArrayEquals(PLAIN_SOLID_COORDINATES, chunks.get(0).getVerticesCoordinatesData());
        assertArrayEquals(PLAIN_SOLID_NORMALS, chunks.get(0).getNormalsData());
    }

    /**
     * Asserts the initial state of a reader.
     *
     * @param reader                  reader to be checked.
     * @param maxVerticesInChunk      expected maximum number of vertices in a chunk.
     * @param ready                   expected ready state.
     * @param listener                expected listener.
     */
    private static void assertInitialState(
            final STLReader reader, final int maxVerticesInChunk, final boolean ready,
            final GeometryReaderListener listener) {
        assertEquals(maxVerticesInChunk, reader.getMaxVerticesInChunk());
        assertEquals(ready, reader.isReady());
        assertEquals(GeometryFormat.STL, reader.getGeometryFormat());
        assertFalse(reader.isLocked());
        assertSame(listener, reader.getListener());
        assertNull(reader.getSolidName());
        assertNull(reader.getNumberOfVertices());
    }

    /**
     * Creates a mock listener that checks, on every notification, that the reader is locked and rejects changes.
     * Assertion errors are collected because readers might not propagate them to the test.
     *
     * @param failures   list where failed checks are collected.
     * @param progresses list where received progress values are collected.
     * @return created listener.
     */
    private static GeometryReaderListener createCheckingListener(
            final List<AssertionError> failures, final List<Float> progresses) {
        final var listener = mock(GeometryReaderListener.class);
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0), failures);
            return null;
        }).when(listener).onReadStart(any());
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0), failures);
            return null;
        }).when(listener).onReadEnd(any());
        doAnswer(invocation -> {
            progresses.add(invocation.getArgument(1));
            checkLocked(invocation.getArgument(0), failures);
            return null;
        }).when(listener).onReadProgressChange(any(), anyFloat());
        return listener;
    }

    /**
     * Checks that a reader is locked and that it rejects any attempt to modify it or read it again.
     *
     * @param reader   reader to be checked.
     * @param failures list where failed checks are collected.
     */
    private static void checkLocked(final STLReader reader, final List<AssertionError> failures) {
        try {
            assertTrue(reader.isLocked());
            assertThrows(LockedException.class, () -> reader.setListener(null));
            assertThrows(LockedException.class, reader::read);
            assertThrows(LockedException.class, () -> reader.setMaxVerticesInChunk(1));
        } catch (final AssertionError e) {
            failures.add(e);
        }
    }

    /**
     * Asserts that received progress values are within [0, 1] and never decrease.
     *
     * @param progresses received progress values.
     */
    private static void assertProgressValid(final List<Float> progresses) {
        var previous = 0.0f;
        for (final var progress : progresses) {
            assertTrue(progress >= 0.0f && progress <= 1.0f);
            assertTrue(progress >= previous);
            previous = progress;
        }
    }

    /**
     * Asserts that two chunks, obtained from a binary and an ASCII file of the same mesh, are equivalent.
     *
     * @param binChunk   chunk obtained from the binary file.
     * @param asciiChunk chunk obtained from the ASCII file.
     */
    private static void assertChunksAreEquivalent(final DataChunk binChunk, final DataChunk asciiChunk) {
        final var binVertices = binChunk.getVerticesCoordinatesData();
        final var binTexture = binChunk.getTextureCoordinatesData();
        final var binColors = binChunk.getColorData();
        final var binNormals = binChunk.getNormalsData();
        final var binIndices = binChunk.getIndicesData();

        final var asciiVertices = asciiChunk.getVerticesCoordinatesData();
        final var asciiTexture = asciiChunk.getTextureCoordinatesData();
        final var asciiColors = asciiChunk.getColorData();
        final var asciiNormals = asciiChunk.getNormalsData();
        final var asciiIndices = asciiChunk.getIndicesData();

        assertEquals(binVertices.length, binNormals.length);
        assertNull(binTexture);
        assertNull(binColors);
        assertEquals(asciiVertices.length, asciiNormals.length);
        assertNull(asciiTexture);
        assertNull(asciiColors);

        final var nVerticesInChunk = binVertices.length / COMPONENTS;

        assertEquals(nVerticesInChunk, binVertices.length / COMPONENTS);
        assertEquals(nVerticesInChunk, asciiVertices.length / COMPONENTS);

        for (var i = 0; i < nVerticesInChunk; i++) {
            // check x, y and z coordinates
            assertEquals(binVertices[3 * i], asciiVertices[3 * i], ERROR);
            assertEquals(binVertices[3 * i + 1], asciiVertices[3 * i + 1], ERROR);
            assertEquals(binVertices[3 * i + 2], asciiVertices[3 * i + 2], ERROR);

            // check x, y and z normals
            assertEquals(binNormals[3 * i], asciiNormals[3 * i], ERROR);
            assertEquals(binNormals[3 * i + 1], asciiNormals[3 * i + 1], ERROR);
            assertEquals(binNormals[3 * i + 2], asciiNormals[3 * i + 2], ERROR);
        }

        final var nIndicesInChunk = binIndices.length;
        assertEquals(nIndicesInChunk, asciiIndices.length);

        for (var i = 0; i < nIndicesInChunk; i++) {
            assertTrue(binIndices[i] < nVerticesInChunk);
            assertTrue(asciiIndices[i] < nVerticesInChunk);

            assertEquals(binIndices[i], asciiIndices[i]);
        }

        // check bounding box values
        assertEquals(binChunk.getMinX(), asciiChunk.getMinX(), ERROR);
        assertEquals(binChunk.getMinY(), asciiChunk.getMinY(), ERROR);
        assertEquals(binChunk.getMinZ(), asciiChunk.getMinZ(), ERROR);
        assertEquals(binChunk.getMaxX(), asciiChunk.getMaxX(), ERROR);
        assertEquals(binChunk.getMaxY(), asciiChunk.getMaxY(), ERROR);
        assertEquals(binChunk.getMaxZ(), asciiChunk.getMaxZ(), ERROR);

        assertTrue(binChunk.getMinX() <= binChunk.getMaxX());
        assertTrue(binChunk.getMinY() <= binChunk.getMaxY());
        assertTrue(binChunk.getMinZ() <= binChunk.getMaxZ());
        assertTrue(asciiChunk.getMinX() <= asciiChunk.getMaxX());
        assertTrue(asciiChunk.getMinY() <= asciiChunk.getMaxY());
        assertTrue(asciiChunk.getMinZ() <= asciiChunk.getMaxZ());
    }

    /**
     * Reads a file and iterates over all of its chunks.
     *
     * @param reader reader to be used.
     * @throws Exception if reading or iterating fails.
     */
    private static void iterateAll(final STLReader reader) throws Exception {
        final var it = reader.read();
        while (it.hasNext()) {
            it.next();
        }
    }

    /**
     * Gets a single ASCII facet.
     *
     * @param values 3 normal values followed by 9 vertex coordinates.
     * @return facet text.
     */
    private static String facet(final float... values) {
        final var sb = new StringBuilder("facet normal ").append(values[0]).append(' ').append(values[1])
                .append(' ').append(values[2]).append("\nouter loop\n");
        for (var i = 0; i < VERTICES_PER_TRIANGLE; i++) {
            sb.append("vertex ").append(values[3 + 3 * i]).append(' ').append(values[4 + 3 * i]).append(' ')
                    .append(values[5 + 3 * i]).append('\n');
        }
        return sb.append("endloop\nendfacet\n").toString();
    }

    /**
     * Writes an ASCII STL file containing a single solid named "my solid" with two facets.
     *
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeSingleSolid() throws IOException {
        return writeAscii("single.stl", "solid my solid\n" + facet(0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0)
                + facet(0, 1, 0, 1, 1, 1, 2, 1, 1, 2, 2, 2) + "endsolid my solid\n");
    }

    /**
     * Writes an ASCII STL file.
     *
     * @param name    file name.
     * @param content file content.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeAscii(final String name, final String content) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        Files.write(f.toPath(), content.getBytes(StandardCharsets.US_ASCII));
        return f;
    }

    /**
     * Writes a binary STL file.
     *
     * @param name      file name.
     * @param declared  number of triangles declared in the header.
     * @param available number of triangles actually written.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeBinary(final String name, final int declared, final int available) throws IOException {
        final var buffer = ByteBuffer.allocate(
                BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + available * BINARY_TRIANGLE_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(BINARY_HEADER_SIZE);
        buffer.putInt(declared);
        for (var i = 0; i < available; i++) {
            // normal
            buffer.putFloat(0.0f).putFloat(1.0f).putFloat(0.0f);
            // vertices
            buffer.putFloat(i % VERTICES_PER_TRIANGLE).putFloat(0.0f).putFloat(0.0f);
            buffer.putFloat(0.0f).putFloat(i % VERTICES_PER_TRIANGLE).putFloat(0.0f);
            buffer.putFloat(0.0f).putFloat(0.0f).putFloat(i % VERTICES_PER_TRIANGLE);
            buffer.putShort((short) 0);
        }
        final var f = tempDir.resolve(name).toFile();
        Files.write(f.toPath(), buffer.array());
        return f;
    }

    /**
     * Writes a binary STL file with three triangles whose header starts with {@code solid}.
     *
     * @param name     file name.
     * @param trailing bytes appended after the triangles.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeBinaryWithSolidHeader(final String name, final byte[] trailing) throws IOException {
        final var f = writeBinary(name, N_BINARY_TRIANGLES, N_BINARY_TRIANGLES);
        final var data = Files.readAllBytes(f.toPath());
        final var magic = "solid".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(magic, 0, data, 0, magic.length);

        final var bytes = Arrays.copyOf(data, data.length + trailing.length);
        System.arraycopy(trailing, 0, bytes, data.length, trailing.length);
        Files.write(f.toPath(), bytes);
        return f;
    }

    /**
     * Gets the text of an ASCII solid.
     *
     * @param name   name of the solid (can be empty).
     * @param facets number of facets.
     * @return solid text.
     */
    private static String asciiSolid(final String name, final int facets) {
        final var suffix = name.isEmpty() ? "" : " " + name;
        final var sb = new StringBuilder("solid").append(suffix).append('\n');
        for (var i = 0; i < facets; i++) {
            sb.append(facet(0, 0, 1, i, 0, 0, i, 1, 0, i, 0, 1));
        }
        return sb.append("endsolid").append(suffix).append('\n').toString();
    }

    /**
     * Reads a file and reads all its chunks, recording the solid name after reading each one.
     *
     * @param reader reader to be used.
     * @return chunks that have been read.
     * @throws Exception if reading or iterating fails.
     */
    private static List<SolidChunk> readSolidChunks(final STLReader reader) throws Exception {
        final var result = new ArrayList<SolidChunk>();
        final var it = reader.read();
        while (it.hasNext()) {
            final var chunk = it.next();
            final var data = chunk.getVerticesCoordinatesData();
            result.add(new SolidChunk(reader.getSolidName(), data != null ? data.length / COMPONENTS : 0));
        }
        return result;
    }

    /**
     * Reads all the chunks of a file.
     *
     * @param f                  file to be read.
     * @param merge              true to merge vertices.
     * @param maxVerticesInChunk maximum number of vertices in a chunk.
     * @return chunks of the file.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<DataChunk> readChunks(final File f, final boolean merge, final int maxVerticesInChunk)
            throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new STLReader(f, maxVerticesInChunk)) {
            reader.setMergeVerticesEnabled(merge);
            final var it = reader.read();
            while (it.hasNext()) {
                result.add(it.next());
            }
        }
        return result;
    }

    /**
     * Provides chunk sizes, some of which are filled by the last facet of a solid.
     *
     * @return chunk sizes.
     */
    private static IntStream smallChunkSizes() {
        return IntStream.rangeClosed(1, MAX_SMALL_CHUNK_SIZE);
    }

    /**
     * Provides combinations of file format, vertex merging and high limits.
     *
     * @return arguments: ascii, merge and limit.
     */
    private static Stream<Arguments> largeMeshCases() {
        final var builder = Stream.<Arguments>builder();
        for (final var ascii : new boolean[]{true, false}) {
            for (final var merge : new boolean[]{true, false}) {
                builder.add(Arguments.of(ascii, merge, GeometryReader.UNLIMITED_VERTICES));
                builder.add(Arguments.of(ascii, merge, GeometryReader.MAX_VERTICES_24_BIT_INDICES));
            }
        }
        return builder.build();
    }

    /**
     * Gets the coordinates of the triangles of some chunks, following their indices.
     *
     * @param chunks chunks read.
     * @return coordinates of the vertices of every triangle, in file order.
     */
    private static float[] trianglePositions(final List<DataChunk> chunks) {
        final var result = new ArrayList<Float>();
        for (final var chunk : chunks) {
            final var coords = chunk.getVerticesCoordinatesData();
            for (final var index : chunk.getIndicesData()) {
                for (var i = 0; i < COMPONENTS; i++) {
                    result.add(coords[index * COMPONENTS + i]);
                }
            }
        }
        final var array = new float[result.size()];
        for (var i = 0; i < array.length; i++) {
            array[i] = result.get(i);
        }
        return array;
    }

    /**
     * Writes an STL file with triangles that have random vertices.
     *
     * @param name      file name.
     * @param ascii     true to write an ASCII file, false for a binary one.
     * @param triangles number of triangles.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeRandomMesh(final String name, final boolean ascii, final int triangles) throws IOException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var list = new ArrayList<float[]>();
        for (var i = 0; i < triangles; i++) {
            final var values = new float[]{0, 0, 1, 0, 0, 0, 0, 0, 0, 0, 0, 0};
            for (var j = COMPONENTS; j < values.length; j++) {
                values[j] = randomizer.nextFloat(-COORDINATE_RANGE, COORDINATE_RANGE);
            }
            list.add(values);
        }

        if (!ascii) {
            return writeBinaryTriangles(name, new byte[BINARY_HEADER_SIZE], list, new int[triangles]);
        }

        final var sb = new StringBuilder("solid mesh\n");
        for (final var values : list) {
            sb.append(facet(values));
        }
        sb.append("endsolid mesh\n");
        return writeAscii(name, sb.toString());
    }

    /**
     * Checks that a chunk is a cube with merged vertices and averaged normals.
     *
     * @param chunk chunk to be checked.
     */
    private static void assertMergedCube(final DataChunk chunk) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var normals = chunk.getNormalsData();
        assertEquals(CUBE_VERTICES * COMPONENTS, coords.length);
        assertEquals(CUBE_VERTICES * COMPONENTS, normals.length);
        assertEquals(CUBE_INDICES, chunk.getIndicesData().length);

        // expected normals are the normalised sum of the normals of the triangles using each position
        final var sums = new HashMap<String, double[]>();
        for (final var triangle : cubeTriangles()) {
            for (var i = 0; i < VERTICES_PER_TRIANGLE; i++) {
                final var sum = sums.computeIfAbsent(positionKey(triangle, COMPONENTS * (i + 1)),
                        key -> new double[COMPONENTS]);
                for (var j = 0; j < COMPONENTS; j++) {
                    sum[j] += triangle[j];
                }
            }
        }
        assertEquals(CUBE_VERTICES, sums.size());

        for (var v = 0; v < CUBE_VERTICES; v++) {
            final var sum = sums.get(positionKey(coords, COMPONENTS * v));
            assertNotNull(sum);
            final var length = Math.sqrt(sum[0] * sum[0] + sum[1] * sum[1] + sum[2] * sum[2]);
            for (var j = 0; j < COMPONENTS; j++) {
                assertEquals(sum[j] / length, normals[COMPONENTS * v + j], ERROR);
            }
        }
    }

    /**
     * Gets a text key for a position.
     *
     * @param values array containing the position.
     * @param offset offset of the first coordinate of the position.
     * @return key.
     */
    private static String positionKey(final float[] values, final int offset) {
        return values[offset] + "," + values[offset + 1] + "," + values[offset + 2];
    }

    /**
     * Gets the 12 triangles of a unit cube, with outward normals.
     *
     * @return triangles, each as 3 normal values followed by 9 coordinates.
     */
    private static List<float[]> cubeTriangles() {
        final var faces = new float[][]{
                {0, 0, -1, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0},
                {0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1},
                {0, -1, 0, 0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1},
                {0, 1, 0, 0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0},
                {-1, 0, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0},
                {1, 0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1}
        };
        final var result = new ArrayList<float[]>();
        for (final var face : faces) {
            // face: normal followed by 4 corners
            final var corners = Arrays.copyOfRange(face, COMPONENTS, face.length);
            result.add(concat(Arrays.copyOfRange(face, 0, COMPONENTS),
                    Arrays.copyOfRange(corners, 0, TRIANGLE_VALUES)));
            final var second = new float[TRIANGLE_VALUES];
            System.arraycopy(corners, 0, second, 0, COMPONENTS);
            System.arraycopy(corners, 2 * COMPONENTS, second, COMPONENTS, 2 * COMPONENTS);
            result.add(concat(Arrays.copyOfRange(face, 0, COMPONENTS), second));
        }
        return result;
    }

    /**
     * Concatenates two arrays.
     *
     * @param first  first array.
     * @param second second array.
     * @return concatenated array.
     */
    private static float[] concat(final float[] first, final float[] second) {
        final var result = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, result, first.length, second.length);
        return result;
    }

    /**
     * Gets a triangle with a fixed normal and vertices that depend on a seed.
     *
     * @param seed value used to move the vertices along the z axis.
     * @return triangle as 3 normal values followed by 9 coordinates.
     */
    private static float[] triangle(final int seed) {
        return new float[]{0, 0, 1, 0, 0, seed, 1, 0, seed, 0, 1, seed};
    }

    /**
     * Gets the attribute of a VisCAM / SolidView facet with colour.
     *
     * @param red   5 bit red value.
     * @param green 5 bit green value.
     * @param blue  5 bit blue value.
     * @return attribute.
     */
    private static int visCamAttribute(final int red, final int green, final int blue) {
        return COLOR_FLAG | (red << (2 * CHANNEL_BITS)) | (green << CHANNEL_BITS) | blue;
    }

    /**
     * Gets the attribute of a Materialise facet with colour.
     *
     * @param red   5 bit red value.
     * @param green 5 bit green value.
     * @param blue  5 bit blue value.
     * @return attribute.
     */
    private static int materialiseAttribute(final int red, final int green, final int blue) {
        return (blue << (2 * CHANNEL_BITS)) | (green << CHANNEL_BITS) | red;
    }

    /**
     * Gets a header with the object colour of Materialise files.
     *
     * @return header bytes.
     */
    private static byte[] colorHeader() {
        final var header = new byte[BINARY_HEADER_SIZE];
        putToken(header, HEADER_TOKEN_OFFSET, "COLOR=", OBJECT_RED, OBJECT_GREEN, OBJECT_BLUE, OBJECT_ALPHA);
        return header;
    }

    /**
     * Writes a token followed by values into a header.
     *
     * @param header header to be modified.
     * @param offset offset where the token starts.
     * @param token  token text.
     * @param values values following the token. They are truncated if they do not fit.
     */
    private static void putToken(final byte[] header, final int offset, final String token, final int... values) {
        final var bytes = token.getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(bytes, 0, header, offset, bytes.length);
        for (var i = 0; i < values.length && offset + bytes.length + i < header.length; i++) {
            header[offset + bytes.length + i] = (byte) values[i];
        }
    }

    /**
     * Writes a binary STL file with given triangles.
     *
     * @param name       file name.
     * @param header     80 bytes header.
     * @param triangles  triangles, each as 3 normal values followed by 9 coordinates.
     * @param attributes attribute of each triangle.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeBinaryTriangles(
            final String name, final byte[] header, final List<float[]> triangles, final int[] attributes)
            throws IOException {
        final var buffer = ByteBuffer.allocate(
                BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + triangles.size() * BINARY_TRIANGLE_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(header);
        buffer.putInt(triangles.size());
        for (var i = 0; i < triangles.size(); i++) {
            for (final var value : triangles.get(i)) {
                buffer.putFloat(value);
            }
            buffer.putShort((short) attributes[i]);
        }
        final var f = tempDir.resolve(name).toFile();
        Files.write(f.toPath(), buffer.array());
        return f;
    }

    /**
     * Name of the solid and number of vertices of a chunk that has been read.
     *
     * @param name     name of the solid reported by the reader after reading the chunk.
     * @param vertices number of vertices in the chunk.
     */
    private record SolidChunk(String name, int vertices) {
    }
}
