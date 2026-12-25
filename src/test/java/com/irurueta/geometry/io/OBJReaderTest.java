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

import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.irurueta.geometry.TriangulatorMethod;
import com.irurueta.geometry.io.internal.obj.OBJRecordCache;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests {@link OBJReader}.
 */
class OBJReaderTest {

    /**
     * Number of vertices of the generated files read with ordered and shuffled
     * faces.
     */
    private static final int GENERATED_VERTICES = 3000;

    /**
     * Number of values of an inhomogeneous vertex.
     */
    private static final int INHOMOGENEOUS_VALUES = 3;

    /**
     * Number of values of a homogeneous vertex.
     */
    private static final int HOMOGENEOUS_VALUES = 4;

    /**
     * Number of values of a colored vertex.
     */
    private static final int COLORED_VALUES = 6;

    /**
     * Number of vertices of a generated file that do not fit in the cache of
     * parsed vertices.
     */
    private static final int MORE_VERTICES_THAN_CACHE = OBJRecordCache.MAX_ENTRIES + 500;

    /**
     * Coordinates of the generated vertices are multiples of this value.
     */
    private static final float COORDINATE_STEP = 0.125f;

    /**
     * Homogeneous coordinate of the generated homogeneous vertices.
     */
    private static final float GENERATED_W = 2.0f;

    /**
     * Number of different values of the generated color components.
     */
    private static final int COLOR_VALUES = 256;

    /**
     * Seed of the random generator used to create binary garbage.
     */
    private static final long SEED = 1234L;

    /**
     * Number of random bytes of the binary file used to check file validation.
     */
    private static final int BINARY_FILE_SIZE = 256;

    /**
     * Number of color components stored for each vertex.
     */
    private static final int COLORS_PER_VERTEX = 3;

    /**
     * Absolute error tolerated when comparing coordinates.
     */
    private static final double ERROR = 1e-4;

    /**
     * Absolute error tolerated when comparing texture coordinates.
     */
    private static final float TEXTURE_ERROR = 1e-6f;

    /**
     * Path of an existing OBJ file.
     */
    private static final String BOOKS_OBJ = "obj/books.obj";

    /**
     * Maximum number of vertices in a chunk used by most tests.
     */
    private static final int MAX_VERTICES = 1000;

    /**
     * Maximum number of vertices in a chunk used to split data from large files.
     */
    private static final int LARGE_MAX_VERTICES = 100000;

    /**
     * Maximum number of vertices in a chunk used to compare the books file.
     */
    private static final int BOOKS_MAX_VERTICES = 500;

    /**
     * Maximum number of vertices in a chunk used by constructors.
     */
    private static final int CUSTOM_MAX_VERTICES = 21423;

    /**
     * Maximum number of vertices in a chunk used by setters.
     */
    private static final int SETTER_MAX_VERTICES = 521351;

    /**
     * Maximum number of stream positions used by constructors.
     */
    private static final long CUSTOM_STREAM_POSITIONS = 500L;

    /**
     * Maximum number of stream positions used by setters.
     */
    private static final int SETTER_STREAM_POSITIONS = 400;

    /**
     * Maximum number of vertices in a chunk that is too small to fit a quad.
     */
    private static final int SMALL_MAX_VERTICES = 3;

    /**
     * Maximum number of vertices in a chunk that is too small to fit a triangle.
     */
    private static final int TINY_MAX_VERTICES = 2;

    /**
     * Name of the first object or group used by the name tests.
     */
    private static final String NAME_A = "first";

    /**
     * Name of the second object or group used by the name tests.
     */
    private static final String NAME_B = "second";

    /**
     * Maximum number of vertices in a chunk that holds two segments of lines.
     */
    private static final int TWO_SEGMENTS_MAX_VERTICES = 4;

    /**
     * Maximum number of vertices in a chunk that cannot hold a segment of a line.
     */
    private static final int ONE_VERTEX_MAX_VERTICES = 1;

    /**
     * Number of chunks of the file with faces, lines and points.
     */
    private static final int CHUNKS_OF_FACES_LINES_AND_POINTS = 3;

    /**
     * Maximum number of vertices in a chunk used to check that data is split in several chunks.
     */
    private static final int SPLIT_MAX_VERTICES = 7;

    /**
     * Number of random binary files to be read.
     */
    private static final int GARBAGE_FILES = 20;

    /**
     * Minimum size in bytes of a random binary file.
     */
    private static final int GARBAGE_MIN_SIZE = 1024;

    /**
     * Increment in size in bytes between consecutive random binary files.
     */
    private static final int GARBAGE_SIZE_STEP = 100;

    /**
     * Number of characters of a very long line.
     */
    private static final int LONG_LINE_SIZE = 4 * 1024 * 1024;

    /**
     * Number of repetitions of the elements of a very long line made of numbers.
     */
    private static final int LONG_LINE_REPETITIONS = 1024 * 1024;

    /**
     * Number of indices of the three triangles used to check chunk splitting.
     */
    private static final int TRIANGLE_INDICES = 3;

    /**
     * Number of indices of a quad plus a pentagon once triangulated.
     */
    private static final int QUAD_AND_PENTAGON_INDICES = 15;

    /**
     * Number of indices of a triangulated quad.
     */
    private static final int QUAD_INDICES = 6;

    /**
     * Number of indices of three triangles sharing vertices.
     */
    private static final int SHARED_VERTICES_INDICES = 9;

    /**
     * Number of vertex coordinates of five distinct vertices.
     */
    private static final int FIVE_VERTICES_COORDINATES = 15;

    /**
     * Number of indices of four triangles.
     */
    private static final int FOUR_TRIANGLES_INDICES = 12;

    /**
     * Number of vertex coordinates of four triangles without shared vertices.
     */
    private static final int FOUR_TRIANGLES_COORDINATES = 36;

    /**
     * Number of chunks expected when three triangles do not fit in a single chunk.
     */
    private static final int THREE_CHUNKS = 3;

    /**
     * Maximum value of a color component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Expected value of the first texture coordinate.
     */
    private static final float TEXTURE_U1 = 0.25f;

    /**
     * Expected value of the second texture coordinate.
     */
    private static final float TEXTURE_V1 = 0.5f;

    /**
     * Expected value of the third texture coordinate.
     */
    private static final float TEXTURE_U2 = 0.75f;

    /**
     * Expected value of the homogeneous vertex coordinate.
     */
    private static final float HOMOGENEOUS_W = 1.0f;

    /**
     * Expected texture coordinate of a vertex with homogeneous coordinate.
     */
    private static final float HOMOGENEOUS_TEXTURE_U = 0.1f;

    /**
     * Expected texture coordinate of a vertex with zero homogeneous coordinate.
     */
    private static final float ZERO_W_TEXTURE_U = 0.3f;

    /**
     * Expected texture coordinate of a vertex without homogeneous coordinate.
     */
    private static final float NO_W_TEXTURE_U = 0.5f;

    /**
     * Expected indices of a quad and a pentagon once triangulated.
     */
    private static final int[] EXPECTED_QUAD_AND_PENTAGON_INDICES = {0, 1, 2, 2, 3, 0, 4, 1, 2, 4, 2, 3, 3, 0, 4};

    /**
     * Number of vertices of a huge concave face.
     */
    private static final int HUGE_FACE_VERTICES = 100_000;

    /**
     * Maximum time in seconds to read a file with a huge concave face. Ear clipping would need days.
     */
    private static final int HUGE_FACE_SECONDS = 30;

    /**
     * Number of triangles of a triangulated L-shaped face.
     */
    private static final int L_SHAPE_TRIANGLES = 4;

    /**
     * Area of the L-shaped face.
     */
    private static final double L_SHAPE_AREA = 3.0;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS_PER_VERTEX = 3;

    /**
     * Number of polygons skipped when triangulation is disabled in a file with a quad and a pentagon.
     */
    private static final long TWO_SKIPPED_FACES = 2L;

    /**
     * Number of indices of a triangle, a triangulated quad and a triangulated concave hexagon.
     */
    private static final int TRIANGLE_QUAD_AND_HEXAGON_INDICES = 21;

    /**
     * Number of chunks expected when each face needs its own chunk and materials change.
     */
    private static final int FIVE_CHUNKS = 5;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int TEXTURE_COORDS_PER_VERTEX = 2;

    /**
     * Number of vertices of two triangles that share two vertices but differ in one.
     */
    private static final int FOUR_VERTICES = 4;

    /**
     * Number of vertices of two triangles that share only one vertex.
     */
    private static final int FIVE_VERTICES = 5;

    /**
     * Number of indices of two triangles.
     */
    private static final int TWO_TRIANGLES_INDICES = 6;

    /**
     * Texture coordinate of a vertex that uses the fourth texture.
     */
    private static final float TEXTURE_HALF = 0.5f;

    /**
     * Number of vertices of the generated meshes that do not fit in a chunk with the default limit.
     */
    private static final int LARGE_MESH_VERTICES = 70000;

    /**
     * Number of indices of a triangular face.
     */
    private static final int VERTICES_PER_FACE = 3;

    /**
     * Number of vertices of the generated small mesh.
     */
    private static final int SMALL_MESH_VERTICES = 10;

    /**
     * Range of the random coordinates of generated meshes.
     */
    private static final float GENERATED_COORDINATE_RANGE = 100.0f;

    /**
     * Number of chunks expected when the generated large mesh is split with the default limit at least once.
     */
    private static final int MIN_DEFAULT_LIMIT_CHUNKS = 2;

    /**
     * Number of faces of the small files that end exactly after their last face.
     */
    private static final int END_OF_FILE_FACES = 2;

    /**
     * Number of vertices of the chunk read from the small files that end exactly after their last face, where each of
     * the two triangles has its own three vertices.
     */
    private static final int END_OF_FILE_VERTICES = 6;

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    private Path tempDir;

    /**
     * Counter used to generate unique names for generated files.
     */
    private int counter;

    /**
     * True if the start notification has been received at most once since the last reset.
     */
    private boolean startValid = true;

    /**
     * True if the end notification has been received at most once since the last reset.
     */
    private boolean endValid = true;

    /**
     * True if progress notifications are within range and non-decreasing since the last reset.
     */
    private boolean progressValid = true;

    /**
     * Number of start notifications received since the last reset.
     */
    private int startCounter;

    /**
     * Number of end notifications received since the last reset.
     */
    private int endCounter;

    /**
     * Last progress notified.
     */
    private float previousProgress;

    /**
     * Checks that, with default settings, files whose last face has no line terminator, or whose last line is the
     * last face, are read completely and without errors.
     *
     * @param content content of the file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nf 1 2 3\nf 1 3 4",
            "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nf 1 2 3\nf 1 3 4\n",
            "v 0 0 0\r\nv 1 0 0\r\nv 1 1 0\r\nv 0 1 0\r\nf 1 2 3\r\nf 1 3 4",
            "v 0 0 0\nv 1 0 0\nv 1 1 0\nv 0 1 0\nf 1 2 3\nf 1 3 4\n# comment\n"})
    void read_whenFileEndsAfterLastFace_readsAllFacesWithDefaultSettings(final String content) throws Exception {
        final var file = tempDir.resolve("endOfFile.obj");
        Files.writeString(file, content);

        try (final var reader = new OBJReader(file.toFile())) {
            final var it = reader.read();
            assertTrue(it.hasNext());
            final var chunk = it.next();
            assertFalse(it.hasNext());

            assertEquals(END_OF_FILE_VERTICES, chunk.getVerticesCoordinatesData().length / 3);
            assertEquals(END_OF_FILE_FACES * 3, chunk.getIndicesData().length);
            assertFalse(chunk.isNameAvailable());
        }
    }

    /**
     * Checks that constants are consistent with the ones of {@link PLYReader}.
     */
    @Test
    void constants_whenComparedWithPLYReader_areConsistent() {
        assertEquals(OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK, PLYReader.DEFAULT_MAX_VERTICES_IN_CHUNK);
        assertEquals(PLYReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                !OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK);
        assertEquals(OBJReader.DEFAULT_MAX_STREAM_POSITIONS, PLYReader.DEFAULT_MAX_STREAM_POSITIONS);
        assertEquals(OBJReader.MIN_MAX_VERTICES_IN_CHUNK, PLYReader.MIN_MAX_VERTICES_IN_CHUNK);
        assertEquals(OBJReader.MIN_STREAM_POSITIONS, PLYReader.MIN_STREAM_POSITIONS);
        assertEquals(OBJReader.PROGRESS_DELTA, PLYReader.PROGRESS_DELTA, 0.0);
    }

    /**
     * Checks that the default constructor uses default values and creates a reader that is not ready.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenDefault_usesDefaultValues() throws IOException {
        try (final var reader = new OBJReader()) {
            assertReaderState(reader, OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK, OBJReader.DEFAULT_MAX_STREAM_POSITIONS,
                    false, null);
        }
    }

    /**
     * Checks that the constructor with the maximum number of vertices in a chunk stores it.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenMaxVertices_storesMaxVertices() throws IOException {
        try (final var reader = new OBJReader(CUSTOM_MAX_VERTICES)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_MAX_STREAM_POSITIONS, false, null);
        }
    }

    /**
     * Checks that the constructor with maximum vertices and duplicate vertices flag stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenMaxVerticesAndAllowDuplicates_storesValues() throws IOException {
        try (final var reader = new OBJReader(CUSTOM_MAX_VERTICES, true)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, OBJReader.DEFAULT_MAX_STREAM_POSITIONS, false, null);
        }
    }

    /**
     * Checks that the constructor with maximum vertices, duplicate vertices flag and stream positions stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenMaxVerticesAllowDuplicatesAndStreamPositions_storesValues() throws IOException {
        try (final var reader = new OBJReader(CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS, false, null);
        }
    }

    /**
     * Checks that the constructor with a file creates a ready reader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFile_createsReadyReader() throws IOException {
        try (final var reader = new OBJReader(existingFile())) {
            assertReaderState(reader, OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK, OBJReader.DEFAULT_MAX_STREAM_POSITIONS,
                    true, null);
        }
    }

    /**
     * Checks that the constructor with a file and maximum vertices stores it.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileAndMaxVertices_storesMaxVertices() throws IOException {
        try (final var reader = new OBJReader(existingFile(), CUSTOM_MAX_VERTICES)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_MAX_STREAM_POSITIONS, true, null);
        }
    }

    /**
     * Checks that the constructor with a file, maximum vertices and duplicate vertices flag stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileMaxVerticesAndAllowDuplicates_storesValues() throws IOException {
        try (final var reader = new OBJReader(existingFile(), CUSTOM_MAX_VERTICES, true)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, OBJReader.DEFAULT_MAX_STREAM_POSITIONS, true, null);
        }
    }

    /**
     * Checks that the constructor with a file, maximum vertices, duplicate vertices flag and stream positions stores
     * them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileMaxVerticesAllowDuplicatesAndStreamPositions_storesValues() throws IOException {
        try (final var reader = new OBJReader(existingFile(), CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS, true, null);
        }
    }

    /**
     * Checks that the constructor with a listener stores it and creates a reader that is not ready.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenListener_storesListener() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(listener)) {
            assertReaderState(reader, OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK, OBJReader.DEFAULT_MAX_STREAM_POSITIONS,
                    false, listener);
        }
    }

    /**
     * Checks that the constructor with a listener and maximum vertices stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenListenerAndMaxVertices_storesValues() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(listener, CUSTOM_MAX_VERTICES)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_MAX_STREAM_POSITIONS, false, listener);
        }
    }

    /**
     * Checks that the constructor with a listener, maximum vertices and duplicate vertices flag stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenListenerMaxVerticesAndAllowDuplicates_storesValues() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(listener, CUSTOM_MAX_VERTICES, true)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, OBJReader.DEFAULT_MAX_STREAM_POSITIONS, false,
                    listener);
        }
    }

    /**
     * Checks that the constructor with a listener, maximum vertices, duplicate vertices flag and stream positions
     * stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenListenerMaxVerticesAllowDuplicatesAndStreamPositions_storesValues() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(listener, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS, false, listener);
        }
    }

    /**
     * Checks that the constructor with a file and a listener creates a ready reader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileAndListener_createsReadyReader() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(existingFile(), listener)) {
            assertReaderState(reader, OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK, OBJReader.DEFAULT_MAX_STREAM_POSITIONS,
                    true, listener);
        }
    }

    /**
     * Checks that the constructor with a file, a listener and maximum vertices stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileListenerAndMaxVertices_storesValues() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(existingFile(), listener, CUSTOM_MAX_VERTICES)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    OBJReader.DEFAULT_MAX_STREAM_POSITIONS, true, listener);
        }
    }

    /**
     * Checks that the constructor with a file, a listener, maximum vertices and duplicate vertices flag stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileListenerMaxVerticesAndAllowDuplicates_storesValues() throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(existingFile(), listener, CUSTOM_MAX_VERTICES, true)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, OBJReader.DEFAULT_MAX_STREAM_POSITIONS, true,
                    listener);
        }
    }

    /**
     * Checks that the constructor with a file, a listener, maximum vertices, duplicate vertices flag and stream
     * positions stores them.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenFileListenerMaxVerticesAllowDuplicatesAndStreamPositions_storesValues()
            throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(existingFile(), listener, CUSTOM_MAX_VERTICES, true,
                CUSTOM_STREAM_POSITIONS)) {
            assertReaderState(reader, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS, true, listener);
        }
    }

    /**
     * Checks that constructors reject invalid maximum vertices and stream positions.
     *
     * @param constructor constructor call that must fail.
     */
    @ParameterizedTest
    @MethodSource("invalidConstructorCalls")
    void constructor_whenInvalidArguments_throwsIllegalArgumentException(final Executable constructor) {
        assertThrows(IllegalArgumentException.class, constructor);
    }

    /**
     * Checks that constructors with a file reject files that do not exist.
     *
     * @param constructor constructor call that must fail.
     */
    @ParameterizedTest
    @MethodSource("missingFileConstructorCalls")
    void constructor_whenFileMissing_throwsIOException(final Executable constructor) {
        assertThrows(IOException.class, constructor);
    }

    /**
     * Checks that setting a file makes the reader ready.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setFile_whenExistingFile_makesReaderReady() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            assertFalse(reader.hasFile());
            assertFalse(reader.isReady());

            reader.setFile(existingFile());

            assertTrue(reader.hasFile());
            assertTrue(reader.isReady());
        }
    }

    /**
     * Checks that the listener can be set.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setListener_whenNewListener_storesListener() throws LockedException, IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader()) {
            assertNull(reader.getListener());

            reader.setListener(listener);

            assertSame(listener, reader.getListener());
        }
    }

    /**
     * Checks that the maximum number of vertices in a chunk can be set.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenValidValue_storesValue() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            assertEquals(OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());

            reader.setMaxVerticesInChunk(SETTER_MAX_VERTICES);

            assertEquals(SETTER_MAX_VERTICES, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a zero maximum number of vertices in a chunk is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenZero_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new OBJReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setMaxVerticesInChunk(0));
        }
    }

    /**
     * Checks that duplicate vertices in a chunk can be allowed.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setAllowDuplicateVerticesInChunk_whenTrue_storesValue() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            assertEquals(OBJReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    reader.areDuplicateVerticesInChunkAllowed());

            reader.setAllowDuplicateVerticesInChunk(true);

            assertTrue(reader.areDuplicateVerticesInChunkAllowed());
        }
    }

    /**
     * Checks that the maximum number of stream positions can be set.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setMaxStreamPositions_whenValidValue_storesValue() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            assertEquals(OBJReader.DEFAULT_MAX_STREAM_POSITIONS, reader.getMaxStreamPositions());

            reader.setMaxStreamPositions(SETTER_STREAM_POSITIONS);

            assertEquals(SETTER_STREAM_POSITIONS, reader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that a zero maximum number of stream positions is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setMaxStreamPositions_whenZero_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new OBJReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setMaxStreamPositions(0));
        }
    }

    /**
     * Checks that continuing on triangulation errors is enabled by default and can be disabled.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setContinueIfTriangulationError_whenFalse_storesValue() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            assertTrue(reader.isContinueIfTriangulationError());

            reader.setContinueIfTriangulationError(false);

            assertFalse(reader.isContinueIfTriangulationError());
        }
    }

    /**
     * Checks the default triangulation options.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenDefault_usesDefaultTriangulationOptions() throws IOException {
        try (final var reader = new OBJReader()) {
            assertTrue(reader.isTriangulationEnabled());
            assertEquals(TriangulatorMethod.VAN_GOGH_TRIANGULATOR, reader.getTriangulatorMethod());
            assertEquals(0L, reader.getSkippedFaces());
        }
    }

    /**
     * Checks that triangulation can be disabled.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setTriangulationEnabled_whenFalse_storesValue() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            reader.setTriangulationEnabled(false);

            assertFalse(reader.isTriangulationEnabled());
        }
    }

    /**
     * Checks that the triangulator method is stored.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setTriangulatorMethod_whenValidMethod_storesValue() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            reader.setTriangulatorMethod(TriangulatorMethod.CONSTRAINED_DELAUNAY_TRIANGULATOR);

            assertEquals(TriangulatorMethod.CONSTRAINED_DELAUNAY_TRIANGULATOR, reader.getTriangulatorMethod());
        }
    }

    /**
     * Checks that a null triangulator method is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setTriangulatorMethod_whenNull_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new OBJReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setTriangulatorMethod(null));
            assertEquals(TriangulatorMethod.VAN_GOGH_TRIANGULATOR, reader.getTriangulatorMethod());
        }
    }

    /**
     * Checks that triangulation options cannot be changed while reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setTriangulationOptions_whenLocked_throwLockedException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.read();
            assertTrue(reader.isLocked());

            assertThrows(LockedException.class, () -> reader.setTriangulationEnabled(false));
            assertThrows(LockedException.class,
                    () -> reader.setTriangulatorMethod(TriangulatorMethod.CONSTRAINED_DELAUNAY_TRIANGULATOR));
            assertThrows(LockedException.class, () -> reader.setContinueIfTriangulationError(false));
        }
    }

    /**
     * Checks that a valid file is recognized.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void isValidFile_whenValidFile_returnsTrue() throws LockedException, IOException {
        try (final var reader = new OBJReader(existingFile())) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a generated file with vertices and faces is recognized as valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenGeneratedFile_returnsTrue() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that blank lines, comments and other known statements before the first vertex are skipped.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenCommentsAndStatementsBeforeVertex_returnsTrue() throws Exception {
        final var file = writeObj("", "# comment", "   ", "mtllib missing.mtl", "o name", "g group", "v 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a vertex with color is recognized.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenVertexWithColor_returnsTrue() throws Exception {
        final var file = writeObj("v 1 2 3 0.5 0.5 0.5");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that text which is not OBJ is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenRandomText_returnsFalse() throws Exception {
        final var file = writeObj("hello world", "this is not a mesh", "v 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a binary file is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenBinaryFile_returnsFalse() throws Exception {
        final var bytes = new byte[BINARY_FILE_SIZE];
        new Random(SEED).nextBytes(bytes);
        bytes[0] = 0;
        final var path = tempDir.resolve("binary.obj");
        Files.write(path, bytes);

        try (final var reader = new OBJReader(path.toFile(), MAX_VERTICES)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a NUL character makes the file not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenNulCharacterBeforeVertex_returnsFalse() throws Exception {
        final var file = writeObj("# comment \u0000", "v 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that an empty file is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenEmptyFile_returnsFalse() throws Exception {
        final var file = writeObj();

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a file without any vertex is not valid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenOnlyCommentsAndFaces_returnsFalse() throws Exception {
        final var file = writeObj("# comment", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a first vertex with less than 3 values or non numeric values is not valid.
     *
     * @param line vertex line.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"v 1 2", "v", "v a b c"})
    void isValidFile_whenFirstVertexIsMalformed_returnsFalse(final String line) throws Exception {
        final var file = writeObj(line);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that the file can be read after validating it, because the file access is left at the beginning.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenFollowedByRead_readsWholeFile() throws Exception {
        final var file = writeObj("# comment", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertTrue(reader.isValidFile());

            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertEquals(1, reader.getComments().size());
            assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
            assertEquals(TRIANGLE_INDICES * COORDS_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        }
    }

    /**
     * Checks that checking the validity of a reader without file throws an IOException.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() throws IOException {
        try (final var reader = new OBJReader()) {
            assertThrows(IOException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that checking the validity of a reader while it is locked throws a LockedException.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenLocked_throwsLockedException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.read();
            assertTrue(reader.isLocked());

            assertThrows(LockedException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that reading a valid file returns an iterator and notifies the listener consistently.
     *
     * @throws LockedException       if the reader is unexpectedly locked.
     * @throws NotReadyException     if the reader is unexpectedly not ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file cannot be interpreted.
     */
    @Test
    void read_whenValidFile_returnsIterator() throws LockedException, NotReadyException, IOException,
            GeometryDataException {
        try (final var reader = new OBJReader(existingFile())) {
            reader.setListener(createListener());

            assertNotNull(reader.read());

            assertListenerNotifiedConsistently();
        }
    }

    /**
     * Checks that reading with a reader without file throws a NotReadyException.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenNoFile_throwsNotReadyException() throws IOException {
        try (final var reader = new OBJReader()) {
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks that reading while the reader is locked throws a LockedException.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenLocked_throwsLockedException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.read();
            assertTrue(reader.isLocked());

            assertThrows(LockedException.class, reader::read);
        }
    }

    /**
     * Checks that chunks obtained from OBJ and PLY files containing the same mesh are equivalent, and that the
     * listener is notified consistently while the reader is locked.
     *
     * @param objFileName     name of the OBJ file.
     * @param plyFileName     name of the PLY file.
     * @param maxVertices     maximum number of vertices in a chunk.
     * @param allowDuplicates true to allow duplicate vertices in a chunk.
     * @param compareNormals  true to compare normals of both files.
     * @param hasTexture      true if OBJ data must contain texture coordinates.
     * @param hasColors       true if OBJ data must contain vertex colors.
     * @throws LockedException       if the reader is unexpectedly locked.
     * @throws NotReadyException     if the reader is unexpectedly not ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a file cannot be interpreted.
     * @throws NotAvailableException if a chunk is unexpectedly not available.
     */
    @ParameterizedTest
    @MethodSource("meshesWithPlyEquivalent")
    void read_whenCompareWithPly_chunksAreEquivalent(final String objFileName, final String plyFileName,
                                                     final int maxVertices, final boolean allowDuplicates,
                                                     final boolean compareNormals, final boolean hasTexture,
                                                     final boolean hasColors)
            throws LockedException, NotReadyException, IOException, GeometryDataException, NotAvailableException {
        final var fileObj = TestFiles.get(objFileName);
        final var filePly = TestFiles.get(plyFileName);

        try (final var plyReader = new PLYReader(filePly, maxVertices, allowDuplicates);
             final var objReader = new OBJReader(fileObj, maxVertices, allowDuplicates)) {

            objReader.setListener(createListener());

            final var plyIt = plyReader.read();
            final var objIt = objReader.read();

            assertListenerNotifiedConsistently();

            // check correctness of chunks
            while (objIt.hasNext() && plyIt.hasNext()) {
                final var objChunk = objIt.next();

                assertListenerNotifiedConsistently();

                final var plyChunk = plyIt.next();

                final var objVertices = objChunk.getVerticesCoordinatesData();
                final var objTexture = objChunk.getTextureCoordinatesData();
                final var objColors = objChunk.getColorData();
                final var objNormals = objChunk.getNormalsData();
                final var objIndices = objChunk.getIndicesData();

                final var plyVertices = plyChunk.getVerticesCoordinatesData();
                final var plyTexture = plyChunk.getTextureCoordinatesData();
                final var plyColors = plyChunk.getColorData();
                final var plyNormals = plyChunk.getNormalsData();
                final var plyIndices = plyChunk.getIndicesData();

                assertEquals(objVertices.length, objNormals.length);
                if (hasTexture) {
                    assertNotNull(objTexture);
                } else {
                    assertNull(objTexture);
                }
                if (hasColors) {
                    assertEquals(objVertices.length, objColors.length);
                } else {
                    assertNull(objColors);
                }
                assertEquals(plyVertices.length, plyNormals.length);
                assertNull(plyTexture);
                assertNotNull(plyColors);

                final var nVerticesInChunk = objVertices.length / 3;

                assertEquals(nVerticesInChunk, objVertices.length / 3);
                assertEquals(nVerticesInChunk, plyVertices.length / 3);

                for (var i = 0; i < nVerticesInChunk; i++) {
                    // check x, y and z coordinates
                    assertEquals(objVertices[3 * i], plyVertices[3 * i], ERROR);
                    assertEquals(objVertices[3 * i + 1], plyVertices[3 * i + 1], ERROR);
                    assertEquals(objVertices[3 * i + 2], plyVertices[3 * i + 2], ERROR);

                    if (compareNormals) {
                        // check x, y and z normals
                        assertEquals(objNormals[3 * i], plyNormals[3 * i], ERROR);
                        assertEquals(objNormals[3 * i + 1], plyNormals[3 * i + 1], ERROR);
                        assertEquals(objNormals[3 * i + 2], plyNormals[3 * i + 2], ERROR);
                    }
                }

                final var nIndicesInChunk = objIndices.length;
                assertEquals(nIndicesInChunk, plyIndices.length);

                for (var i = 0; i < nIndicesInChunk; i++) {
                    assertTrue(objIndices[i] < nVerticesInChunk);
                    assertTrue(plyIndices[i] < nVerticesInChunk);

                    assertEquals(objIndices[i], plyIndices[i]);
                }

                // check bounding box values
                assertEquals(objChunk.getMinX(), plyChunk.getMinX(), ERROR);
                assertEquals(objChunk.getMinY(), plyChunk.getMinY(), ERROR);
                assertEquals(objChunk.getMinZ(), plyChunk.getMinZ(), ERROR);
                assertEquals(objChunk.getMaxX(), plyChunk.getMaxX(), ERROR);
                assertEquals(objChunk.getMaxY(), plyChunk.getMaxY(), ERROR);
                assertEquals(objChunk.getMaxZ(), plyChunk.getMaxZ(), ERROR);

                assertTrue(objChunk.getMinX() <= objChunk.getMaxX());
                assertTrue(objChunk.getMinY() <= objChunk.getMaxY());
                assertTrue(objChunk.getMinZ() <= objChunk.getMaxZ());
                assertTrue(plyChunk.getMinX() <= plyChunk.getMaxX());
                assertTrue(plyChunk.getMinY() <= plyChunk.getMaxY());
                assertTrue(plyChunk.getMinZ() <= plyChunk.getMaxZ());
            }

            if (objIt.hasNext()) {
                fail("Wrong number of chunks in OBJ");
            }
            if (plyIt.hasNext()) {
                fail("Wrong number of chunks in PLY");
            }
        }
    }

    /**
     * Checks that chunks obtained from OBJ files with texture coordinates are consistent, and that the listener is
     * notified consistently while the reader is locked.
     *
     * @param objFileName name of the OBJ file.
     * @throws LockedException       if the reader is unexpectedly locked.
     * @throws NotReadyException     if the reader is unexpectedly not ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file cannot be interpreted.
     * @throws NotAvailableException if a chunk is unexpectedly not available.
     */
    @ParameterizedTest
    @ValueSource(strings = {"obj/camera.obj", "obj/potro.obj"})
    void read_whenTexturedMesh_chunksAreConsistent(final String objFileName) throws LockedException,
            NotReadyException, IOException, GeometryDataException, NotAvailableException {
        final var fileObj = TestFiles.get(objFileName);

        // enable vertex duplicates
        try (final var objReader = new OBJReader(fileObj, LARGE_MAX_VERTICES, true)) {
            objReader.setListener(createListener());

            final var objIt = objReader.read();

            assertListenerNotifiedConsistently();

            // check correctness of chunks
            while (objIt.hasNext()) {
                final var objChunk = objIt.next();

                assertListenerNotifiedConsistently();

                final var objVertices = objChunk.getVerticesCoordinatesData();
                final var objTexture = objChunk.getTextureCoordinatesData();
                final var objColors = objChunk.getColorData();
                final var objNormals = objChunk.getNormalsData();
                final var objIndices = objChunk.getIndicesData();

                assertEquals(objVertices.length, objNormals.length);
                assertNotNull(objTexture);
                assertNull(objColors);

                final var nVerticesInChunk = objVertices.length / 3;

                for (final var objIndex : objIndices) {
                    assertTrue(objIndex < nVerticesInChunk);
                }

                // check bounding box values
                assertTrue(objChunk.getMinX() <= objChunk.getMaxX());
                assertTrue(objChunk.getMinY() <= objChunk.getMaxY());
                assertTrue(objChunk.getMinZ() <= objChunk.getMaxZ());
            }

            if (objIt.hasNext()) {
                fail("Wrong number of chunks in OBJ");
            }
        }
    }

    /**
     * Checks vertex only face indices (form "v").
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexOnlyIndices_returnsVerticesAndIndicesOnly() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        final var chunks = readChunks(file, MAX_VERTICES, true);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
        assertNull(chunk.getTextureCoordinatesData());
        assertNull(chunk.getNormalsData());
        assertNull(chunk.getMaterial());
        assertEquals(1.0f, chunk.getMaxX(), 0.0f);
        assertEquals(1.0f, chunk.getMaxY(), 0.0f);
        assertEquals(0.0f, chunk.getMinZ(), 0.0f);
    }

    /**
     * Checks vertex and texture face indices (form "v/vt").
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexTextureIndices_returnsTextureCoordinates() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0.25 0.5", "vt 0.75 1.0", "vt 0.5 0.5",
                "f 1/1 2/2 3/3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        final var texture = chunk.getTextureCoordinatesData();
        assertNotNull(texture);
        assertEquals(TEXTURE_U1, texture[0], 0.0f);
        assertEquals(TEXTURE_V1, texture[1], 0.0f);
        assertEquals(TEXTURE_U2, texture[2], 0.0f);
        assertEquals(1.0f, texture[3], 0.0f);
        assertNull(chunk.getNormalsData());
        assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
    }

    /**
     * Checks vertex and normal face indices (form "v//vn").
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexNormalIndices_returnsNormals() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 0 0 1", "vn 0 1 0", "vn 1 0 0",
                "f 1//1 2//2 3//3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        final var normals = chunk.getNormalsData();
        assertNotNull(normals);
        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 0, 1, 0, 0}, normals, 0.0f);
        assertNull(chunk.getTextureCoordinatesData());
    }

    /**
     * Checks full face indices (form "v/vt/vn") including homogeneous vertex and texture coordinates.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexTextureNormalIndices_returnsAllData() throws Exception {
        final var file = writeObj("v 0 0 0 1", "v 2 0 0 2", "v 0 1 0", "vt 0.1 0.2 1.0", "vt 0.3 0.4 0.0",
                "vt 0.5 0.6", "vn 0 0 1", "vn 0 0 1", "vn 0 0 1", "f 1/1/1 2/2/2 3/3/3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        final var vertices = chunk.getVerticesCoordinatesData();
        assertEquals(HOMOGENEOUS_W, vertices[3], 0.0f);
        assertNotNull(chunk.getNormalsData());
        final var texture = chunk.getTextureCoordinatesData();
        assertEquals(HOMOGENEOUS_TEXTURE_U, texture[0], TEXTURE_ERROR);
        // w = 0 falls back to raw u, v
        assertEquals(ZERO_W_TEXTURE_U, texture[2], TEXTURE_ERROR);
        assertEquals(NO_W_TEXTURE_U, texture[4], TEXTURE_ERROR);
    }

    /**
     * Checks that quads and pentagons are triangulated.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPolygonFaces_triangulatesThem() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "v -1 0.5 0", "f 1 2 3 4",
                "f 1 2 3 4 5");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        // 2 triangles for quad plus 3 triangles for pentagon
        assertEquals(QUAD_AND_PENTAGON_INDICES, chunk.getIndicesData().length);
    }

    /**
     * Checks that a quad with texture and normals indices is triangulated.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenQuadWithTextureAndNormals_triangulatesPreservingIndices() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 1 1", "vt 0 1",
                "vn 0 0 1", "f 1/1/1 2/2/1 3/3/1 4/4/1");

        final var chunk = readChunks(file, MAX_VERTICES, false).getFirst();

        assertEquals(QUAD_INDICES, chunk.getIndicesData().length);
        assertNotNull(chunk.getTextureCoordinatesData());
        assertNotNull(chunk.getNormalsData());
        assertNotNull(chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that degenerate polygons are skipped when continuing on triangulation errors.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDegeneratePolygonAndContinue_skipsPolygon() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "v 3 0 0", "v 0 1 0", "f 1 2 3 4", "f 1 2 5");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertTrue(reader.isContinueIfTriangulationError());
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertNotNull(chunk.getIndicesData());
            assertFalse(iterator.hasNext());
        }
    }

    /**
     * Checks that degenerate polygons fail when not continuing on triangulation errors.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDegeneratePolygonAndNotContinue_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "v 3 0 0", "f 1 2 3 4");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.setContinueIfTriangulationError(false);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that an L-shaped face is triangulated with every method, using only its vertices and covering its
     * area.
     *
     * @param method triangulation method.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void next_whenLShapedFace_triangulatesWithEveryMethod(final TriangulatorMethod method) throws Exception {
        final var file = writeObj("v 0 0 0", "v 2 0 0", "v 2 1 0", "v 1 1 0", "v 1 2 0", "v 0 2 0",
                "f 1 2 3 4 5 6");

        try (final var reader = new OBJReader(file, MAX_VERTICES, false)) {
            reader.setTriangulatorMethod(method);
            final var iterator = reader.read();
            final var chunk = iterator.next();
            final var indices = chunk.getIndicesData();
            final var coords = chunk.getVerticesCoordinatesData();

            assertEquals(L_SHAPE_TRIANGLES * TRIANGLE_INDICES, indices.length);
            var area = 0.0;
            for (var i = 0; i < indices.length; i += TRIANGLE_INDICES) {
                final var a = indices[i] * COORDS_PER_VERTEX;
                final var b = indices[i + 1] * COORDS_PER_VERTEX;
                final var c = indices[i + 2] * COORDS_PER_VERTEX;
                area += Math.abs((coords[b] - coords[a]) * (coords[c + 1] - coords[a + 1])
                        - (coords[c] - coords[a]) * (coords[b + 1] - coords[a + 1])) / 2.0;
            }
            assertEquals(L_SHAPE_AREA, area, ERROR);
            assertEquals(0L, reader.getSkippedFaces());
        }
    }

    /**
     * Checks that a concave face with {@link #HUGE_FACE_VERTICES} vertices is read in a short time.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHugeConcaveFace_readsQuickly() throws Exception {
        final var lines = new String[HUGE_FACE_VERTICES + 1];
        final var face = new StringBuilder("f");
        for (var i = 0; i < HUGE_FACE_VERTICES; i++) {
            final var angle = 2.0 * Math.PI * i / HUGE_FACE_VERTICES;
            final var radius = 1.0 + i % 2;
            lines[i] = "v " + radius * Math.cos(angle) + " " + radius * Math.sin(angle) + " 0";
            face.append(' ').append(i + 1);
        }
        lines[HUGE_FACE_VERTICES] = face.toString();
        final var file = writeObj(lines);

        final var chunks = assertTimeoutPreemptively(Duration.ofSeconds(HUGE_FACE_SECONDS),
                () -> readChunks(file, GeometryReader.UNLIMITED_VERTICES, false));

        assertEquals(1, chunks.size());
        assertEquals((HUGE_FACE_VERTICES - 2) * TRIANGLE_INDICES, chunks.getFirst().getIndicesData().length);
        assertEquals(HUGE_FACE_VERTICES * COORDS_PER_VERTEX,
                chunks.getFirst().getVerticesCoordinatesData().length);
    }

    /**
     * Checks that a quad and a pentagon are read with a stable index order.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenQuadAndPentagon_indexOrderIsStable() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "v -1 0.5 0", "f 1 2 3 4",
                "f 1 2 3 4 5");

        final var first = readChunks(file, MAX_VERTICES, false).getFirst().getIndicesData();
        final var second = readChunks(file, MAX_VERTICES, false).getFirst().getIndicesData();

        assertArrayEquals(second, first);
        assertArrayEquals(EXPECTED_QUAD_AND_PENTAGON_INDICES, first);
    }

    /**
     * Checks that polygons are skipped and counted when triangulation is disabled.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenTriangulationDisabled_skipsPolygonsAndCountsThem() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "v -1 0.5 0", "f 1 2 3", "f 1 2 3 4",
                "f 1 2 3 4 5", "f 1 3 4");

        try (final var reader = new OBJReader(file, MAX_VERTICES, true)) {
            reader.setTriangulationEnabled(false);
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5}, chunk.getIndicesData());
            assertFalse(iterator.hasNext());
            assertEquals(TWO_SKIPPED_FACES, reader.getSkippedFaces());
        }
    }

    /**
     * Checks that a polygon makes reading fail when triangulation is disabled and errors are not tolerated.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenTriangulationDisabledAndNotContinue_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "f 1 2 3 4");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.setTriangulationEnabled(false);
            reader.setContinueIfTriangulationError(false);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that a skipped degenerate polygon is counted.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDegeneratePolygonSkipped_incrementsSkippedFaces() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "v 3 0 0", "v 0 1 0", "f 1 2 3 4", "f 1 2 5");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();
            iterator.next();

            assertEquals(1L, reader.getSkippedFaces());
        }
    }

    /**
     * Checks that the automatic triangulator reads a triangle, a quad and a concave hexagon.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenAutomaticTriangulatorAndMixedFaces_readsAllFaces() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "v 3 0 0", "v 5 0 0", "v 5 2 0",
                "v 4 2 0", "v 4 1 0", "v 3 2 0", "f 1 2 3", "f 1 2 3 4", "f 5 6 7 8 9 10");

        try (final var reader = new OBJReader(file, MAX_VERTICES, true)) {
            reader.setTriangulatorMethod(TriangulatorMethod.AUTOMATIC_TRIANGULATOR);
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertEquals(TRIANGLE_QUAD_AND_HEXAGON_INDICES, chunk.getIndicesData().length);
            assertEquals(0L, reader.getSkippedFaces());
        }
    }

    /**
     * Checks that comments are collected and groups, objects, smoothing and blank lines are ignored.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenCommentsGroupsAndBlankLines_collectsCommentsAndIgnoresRest() throws Exception {
        final var file = writeObj("# first comment", "", "o object", "g group", "s off", "   ", "v 0 0 0",
                "v 1 0 0", "v 0 1 0", "# second comment", "unknown line", "f 1 2 3", "");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertEquals(List.of("first comment", "second comment"), reader.getComments());
            assertEquals(TRIANGLE_INDICES, chunk.getIndicesData().length);
            assertTrue(reader.isReady());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that duplicate vertices are reused in a chunk and that index arrays grow when needed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDuplicatesNotAllowedAndSharedVertices_reusesVertices() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "v 2 1 0", "f 1 2 3", "f 1 3 4",
                "f 2 5 3");

        final var chunks = readChunks(file, SPLIT_MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(SHARED_VERTICES_INDICES, chunk.getIndicesData().length);
        assertEquals(FIVE_VERTICES_COORDINATES, chunk.getVerticesCoordinatesData().length);
    }

    /**
     * Checks that data is split in several chunks when maximum vertices in chunk is exceeded.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaxVerticesExceeded_splitsInChunks() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0", "f 1 2 3", "f 2 4 3", "f 1 2 4");

        final var chunks = readChunks(file, SMALL_MAX_VERTICES, true);

        assertEquals(THREE_CHUNKS, chunks.size());
        for (final var chunk : chunks) {
            assertEquals(TRIANGLE_INDICES, chunk.getIndicesData().length);
        }
    }

    /**
     * Checks that a mesh with more than 65535 vertices is read in one chunk when the limit is
     * {@link GeometryReader#UNLIMITED_VERTICES} or {@link GeometryReader#MAX_VERTICES_24_BIT_INDICES}, with the same
     * geometry as when it is split with the default limit.
     *
     * @param maxVertices maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {GeometryReader.UNLIMITED_VERTICES, GeometryReader.MAX_VERTICES_24_BIT_INDICES})
    void next_whenMoreVerticesThanDefaultLimit_readsOneChunkWithSameGeometry(final int maxVertices) throws Exception {
        final var file = writeGeneratedStrip(LARGE_MESH_VERTICES, null);

        final var reference = readChunks(file, GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, false);
        final var chunks = readChunks(file, maxVertices, false);

        assertTrue(reference.size() >= MIN_DEFAULT_LIMIT_CHUNKS);
        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(LARGE_MESH_VERTICES * COORDS_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        assertEquals((LARGE_MESH_VERTICES - 2) * VERTICES_PER_FACE, chunk.getIndicesData().length);
        assertEquals(expandedData(reference), expandedData(chunks));
    }

    /**
     * Checks that one chunk per material is returned when the limit is {@link GeometryReader#UNLIMITED_VERTICES}.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenUnlimitedVerticesAndTwoMaterials_readsOneChunkPerMaterial() throws Exception {
        final var mtl = tempDir.resolve("strip.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n");
        final var file = writeGeneratedStrip(LARGE_MESH_VERTICES, mtl);

        final var chunks = readChunks(file, GeometryReader.UNLIMITED_VERTICES, false);

        assertEquals(2, chunks.size());
        assertEquals(MAX_COLOR, chunks.get(0).getMaterial().getDiffuseRedColor());
        assertEquals(MAX_COLOR, chunks.get(1).getMaterial().getDiffuseBlueColor());
        final var totalIndices = chunks.stream().mapToInt(chunk -> chunk.getIndicesData().length).sum();
        assertEquals((LARGE_MESH_VERTICES - 2) * VERTICES_PER_FACE, totalIndices);
    }

    /**
     * Checks that a small mesh is read with {@link GeometryReader#UNLIMITED_VERTICES}, with arrays trimmed to its
     * size.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSmallMeshAndUnlimitedVertices_readsTrimmedChunk() throws Exception {
        final var file = writeGeneratedStrip(SMALL_MESH_VERTICES, null);

        final var chunks = readChunks(file, GeometryReader.UNLIMITED_VERTICES, false);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(SMALL_MESH_VERTICES * COORDS_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        assertEquals((SMALL_MESH_VERTICES - 2) * VERTICES_PER_FACE, chunk.getIndicesData().length);
    }

    /**
     * Checks that a small stream position cache still allows resolving all vertices, textures and normals.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSmallStreamPositionCache_stillReadsAllData() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0", "vt 0 0", "vt 1 0", "vt 0 1", "vt 1 1",
                "vn 0 0 1", "vn 0 1 0", "vn 1 0 0", "vn 1 1 1", "f 4/4/4 3/3/3 2/2/2", "f 1/1/1 2/2/2 3/3/3",
                "f 2/2/2 4/4/4 3/3/3", "f 1/1/1 4/4/4 2/2/2");

        try (final var reader = new OBJReader(file, MAX_VERTICES, true, 1)) {
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertEquals(FOUR_TRIANGLES_INDICES, chunk.getIndicesData().length);
            assertEquals(FOUR_TRIANGLES_COORDINATES, chunk.getVerticesCoordinatesData().length);
            assertEquals(1, reader.getMaxStreamPositions());
        }
    }

    /**
     * Checks materials read from an MTL library referenced with an absolute path and chunks split on material
     * changes.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaterialLibrary_splitsChunksByMaterial() throws Exception {
        final var mtl = tempDir.resolve("lib.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n");
        final var file = writeObj("mtllib " + mtl.toAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red",
                "f 1 2 3", "usemtl blue", "f 1 3 2", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();
            final var first = iterator.next();
            final var second = iterator.next();

            assertFalse(iterator.hasNext());
            assertEquals(2, reader.getMaterials().size());
            assertEquals(MAX_COLOR, first.getMaterial().getDiffuseRedColor());
            assertEquals(MAX_COLOR, second.getMaterial().getDiffuseBlueColor());
            assertEquals(TRIANGLE_INDICES, first.getIndicesData().length);
            assertEquals(QUAD_INDICES, second.getIndicesData().length);
        }
    }

    /**
     * Checks that faces before the first usemtl have no material, also when they fill several chunks.
     *
     * @param maxVertices maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {TRIANGLE_INDICES, MAX_VERTICES})
    void next_whenFacesBeforeFirstUsemtl_haveNoMaterial(final int maxVertices) throws Exception {
        Files.writeString(tempDir.resolve("red.mtl"), "newmtl red\nKd 1 0 0\n");
        final var file = writeObj("mtllib red.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3", "f 1 3 2",
                "usemtl red", "f 2 3 1");

        final var chunks = readChunks(file, maxVertices, true);

        final var last = chunks.removeLast();
        assertEquals(MAX_COLOR, last.getMaterial().getDiffuseRedColor());
        assertEquals(TRIANGLE_INDICES, last.getIndicesData().length);
        assertEquals(QUAD_INDICES, chunks.stream().mapToInt(chunk -> chunk.getIndicesData().length).sum());
        chunks.forEach(chunk -> assertNull(chunk.getMaterial()));
    }

    /**
     * Checks that no empty chunk is returned when a material is replaced before any face uses it, or when the material
     * changes right after a chunk is full.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaterialChangesWithoutFaces_returnsNoEmptyChunks() throws Exception {
        Files.writeString(tempDir.resolve("two.mtl"), "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n");
        final var file = writeObj("mtllib two.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl blue", "usemtl red",
                "f 1 2 3", "usemtl blue", "f 1 3 2");

        final var chunks = readChunks(file, TRIANGLE_INDICES, true);

        assertEquals(2, chunks.size());
        assertEquals(MAX_COLOR, chunks.getFirst().getMaterial().getDiffuseRedColor());
        assertEquals(MAX_COLOR, chunks.getLast().getMaterial().getDiffuseBlueColor());
    }

    /**
     * Checks that non-ASCII material names are read identically by the mapped file access (limit large enough to keep
     * the file in memory) and the streaming file access (limit of zero).
     *
     * @param limit file size limit to keep files in memory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(longs = {Long.MAX_VALUE, 0L})
    void next_whenNonAsciiMaterialName_isDecodedWithBothReaders(final long limit) throws Exception {
        final var mtl = tempDir.resolve("unicode.mtl");
        Files.writeString(mtl, "newmtl café 日本\nKd 1 0 0\n", StandardCharsets.UTF_8);
        final var file = writeObj("mtllib " + mtl.toAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0",
                "usemtl café 日本", "f 1 2 3");

        try (final var reader = new OBJReader(MAX_VERTICES)) {
            reader.setFileSizeLimitToKeepInMemory(limit);
            reader.setFile(file);

            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertFalse(iterator.hasNext());
            assertEquals(1, reader.getMaterials().size());
            assertNotNull(chunk.getMaterial());
            // the chunk only gets the material if the decoded usemtl name matches the decoded newmtl name
            assertSame(reader.getMaterials().iterator().next(), chunk.getMaterial());
            assertEquals(MAX_COLOR, chunk.getMaterial().getDiffuseRedColor());
        }
    }

    /**
     * Checks that usemtl without a library yields chunks without material.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenUsemtlWithoutLibrary_returnsChunkWithoutMaterial() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl ghost", "f 1 2 3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        assertNull(chunk.getMaterial());
    }

    /**
     * Checks that materials requested through the listener are read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenListenerProvidesMaterialReader_readsMaterials() throws Exception {
        final var file = writeObj("mtllib potro.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl blinn1SG1", "f 1 2 3");

        try (final var reader = new OBJReader(file, createListener(), MAX_VERTICES)) {
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertNotNull(chunk.getMaterial());
            assertFalse(reader.getMaterials().isEmpty());
            assertListenerNotifiedConsistently();
        }
    }

    /**
     * Checks that a listener that cannot provide a material reader is tolerated.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenListenerReturnsNullMaterialReader_readsWithoutMaterials() throws Exception {
        final var file = writeObj("mtllib pitcher.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl any", "f 1 2 3");

        try (final var reader = new OBJReader(file, createListener(), MAX_VERTICES)) {
            final var chunk = reader.read().next();

            assertNull(chunk.getMaterial());
        }
    }

    /**
     * Checks that a missing material library raises an IOException when reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenMaterialLibraryMissing_throwsIOException() throws Exception {
        final var missing = new File(tempDir.toFile(), "missing.mtl");
        final var file = writeObj("mtllib " + missing.getAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0",
                "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(IOException.class, reader::read);
        }
    }

    /**
     * Checks that a corrupt material library raises a GeometryDataException when reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenMaterialLibraryCorrupt_throwsGeometryDataException() throws Exception {
        final var mtl = tempDir.resolve("bad.mtl");
        Files.writeString(mtl, "newmtl bad\nKa 1 2\n");
        final var file = writeObj("mtllib " + mtl.toAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a file without faces cannot be read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenNoFaces_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that an empty file cannot be read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenEmptyFile_throwsGeometryDataException() throws Exception {
        final var file = writeObj();

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that faces with fewer than three vertices fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceHasTwoVertices_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that malformed lines referenced by faces fail with a GeometryDataException.
     *
     * @param lines OBJ contents.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("malformedObjs")
    void next_whenMalformedContent_throwsGeometryDataException(final String[] lines) throws Exception {
        final var file = writeObj(lines);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that out of range and negative indices are rejected.
     *
     * @param lines OBJ contents.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("invalidIndexObjs")
    void next_whenInvalidIndices_throwsGeometryDataException(final String[] lines) throws Exception {
        final var file = writeObj(lines);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that requesting a chunk when iteration finished raises NotAvailableException and that the reader is
     * unlocked afterwards.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenIteratorFinished_throwsNotAvailableAndAllowsReread() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var iterator = reader.read();
            assertTrue(iterator.hasNext());
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that hostile face indices are rejected with a GeometryDataException, also when the first line of the file
     * is a vertex.
     *
     * @param lines OBJ contents.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("hostileIndexObjs")
    void next_whenIndicesAreHostile_throwsGeometryDataException(final String[] lines) throws Exception {
        final var file = writeObj(lines);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
        }
    }

    /**
     * Checks that binary garbage only produces checked exceptions.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileIsBinaryGarbage_onlyCheckedExceptionsAreThrown() throws Exception {
        final var random = new Random(SEED);
        for (var i = 0; i < GARBAGE_FILES; i++) {
            final var bytes = new byte[GARBAGE_MIN_SIZE + i * GARBAGE_SIZE_STEP];
            random.nextBytes(bytes);
            final var file = tempDir.resolve("garbage" + i + ".obj");
            Files.write(file, bytes);

            try (final var reader = new OBJReader(file.toFile(), MAX_VERTICES)) {
                try {
                    consume(reader);
                } catch (final GeometryDataException | IOException ignore) {
                    // expected
                }
            }
        }
    }

    /**
     * Checks that garbage resembling OBJ syntax only produces checked exceptions.
     *
     * @param lines OBJ contents.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("garbageObjs")
    void read_whenFileIsMalformedGarbage_onlyCheckedExceptionsAreThrown(final String[] lines) throws Exception {
        final var file = writeObj(lines);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            try {
                consume(reader);
            } catch (final GeometryDataException | IOException ignore) {
                // expected
            }
        }
    }

    /**
     * Checks that very long comment lines (a few MB) are handled. Lines are read completely into memory, so memory
     * usage is proportional to the longest line (documented limit).
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileHasVeryLongComments_isHandled() throws Exception {
        final var longComment = "# " + "a".repeat(LONG_LINE_SIZE);
        final var file = writeObj(longComment, "v 0 0 0", "v 1 0 0", "v 0 1 0", longComment, "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            consume(reader);
        }
    }

    /**
     * Checks that a very long vertex line made of numbers is rejected or accepted, but never fails unexpectedly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileHasVeryLongVertexLine_onlyCheckedExceptionsAreThrown() throws Exception {
        final var longVertex = "v 0 0 0 " + "1 ".repeat(LONG_LINE_REPETITIONS);
        final var file = writeObj("v 0 0 0", "v 1 0 0", longVertex, "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            try {
                consume(reader);
            } catch (final GeometryDataException | IOException ignore) {
                // allowed
            }
        }
    }

    /**
     * Checks that a very long face line is rejected or accepted, but never fails unexpectedly.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenFileHasVeryLongFaceLine_onlyCheckedExceptionsAreThrown() throws Exception {
        final var longFace = "f 1 2 3" + " 1".repeat(LONG_LINE_REPETITIONS);
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", longFace);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            try {
                consume(reader);
            } catch (final GeometryDataException | IOException ignore) {
                // allowed
            }
        }
    }

    /**
     * Checks that a quad that can never fit in a chunk is rejected instead of producing empty chunks forever.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenQuadNeverFitsInChunk_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "f 1 2 3 4");

        try (final var reader = new OBJReader(file, SMALL_MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
        }
    }

    /**
     * Checks that a triangle that can never fit in a chunk is rejected instead of producing empty chunks forever.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenTriangleNeverFitsInChunk_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, TINY_MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
        }
    }

    /**
     * Checks that face indices one past the last vertex, texture coordinate or normal are rejected, and that the
     * reader is unlocked afterwards so that it can be reused.
     *
     * @param lines OBJ contents.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("onePastLastIndexObjs")
    void next_whenIndexIsOnePastLast_throwsGeometryDataExceptionAndUnlocks(final String[] lines) throws Exception {
        final var file = writeObj(lines);

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
            assertFalse(reader.isLocked());

            // reader can be reused after the failure
            assertThrows(GeometryDataException.class, () -> consume(reader));
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that tabs, repeated spaces and leading blanks are accepted in every statement.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenStatementsUseTabsAndRepeatedSpaces_readsSameDataAsPlainFile() throws Exception {
        final var plain = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1", "vn 0 0 1",
                "vn 0 0 1", "vn 0 0 1", "f 1/1/1 2/2/2 3/3/3");
        final var blanks = writeObj("  v\t0   0 0", "\tv 1\t0 0  ", " v 0 1\t 0", "  vt 0   0", "vt\t1 0",
                " \t vt 0 1", "vn  0 0   1", "\tvn 0 0 1", "vn\t\t0 0 1", "  f\t1/1/1   2/2/2\t3/3/3  ");

        final var expected = expandedData(readChunks(plain, MAX_VERTICES, true));
        final var actual = expandedData(readChunks(blanks, MAX_VERTICES, true));

        assertEquals(TRIANGLE_INDICES * (COORDS_PER_VERTEX + TEXTURE_COORDS_PER_VERTEX + COORDS_PER_VERTEX),
                actual.size());
        assertEquals(expected, actual);
    }

    /**
     * Checks that tabs, repeated spaces and leading blanks are accepted in comments, usemtl and mtllib.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaterialStatementsUseTabsAndRepeatedSpaces_readsMaterial() throws Exception {
        final var mtl = tempDir.resolve("blanks.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\n");
        final var file = writeObj(" \t# a comment", "  mtllib \t " + mtl.toAbsolutePath() + "  ", "v 0 0 0", "v 1 0 0",
                "v 0 1 0", "\tusemtl \t red  ", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var chunk = reader.read().next();

            assertEquals(List.of("a comment"), reader.getComments());
            assertEquals(1, reader.getMaterials().size());
            assertEquals(MAX_COLOR, chunk.getMaterial().getDiffuseRedColor());
        }
    }

    /**
     * Checks that vertex and face lines can be continued on the next line.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexAndFaceLinesAreContinued_readsSameDataAsPlainFile() throws Exception {
        final var plain = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");
        final var continued = writeObj("v 0 \\", "0 0", "v 1 0 \\  ", "0", "v 0 1 \\", "0", "f 1 \\", "2 \\", "3");

        final var expected = expandedData(readChunks(plain, MAX_VERTICES, true));
        final var actual = expandedData(readChunks(continued, MAX_VERTICES, true));

        assertEquals(TRIANGLE_INDICES * COORDS_PER_VERTEX, actual.size());
        assertEquals(expected, actual);
    }

    /**
     * Checks that relative indices of triangles resolve to the same data as absolute indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRelativeIndicesInTriangles_readsSameDataAsAbsoluteIndices() throws Exception {
        final var absolute = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3", "f 3 2 1");
        final var relative = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f -3 -2 -1", "f -1 -2 -3");

        assertEquals(expandedData(readChunks(absolute, MAX_VERTICES, true)),
                expandedData(readChunks(relative, MAX_VERTICES, true)));
    }

    /**
     * Checks that relative vertex, texture and normal indices resolve to the same data as absolute indices, in the
     * v/vt/vn, v//vn and v/vt forms.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRelativeIndicesInAllForms_readsSameDataAsAbsoluteIndices() throws Exception {
        final var absolute = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1", "vn 0 0 1",
                "vn 0 1 0", "vn 1 0 0", "f 1/1/1 2/2/2 3/3/3", "f 1//1 2//2 3//3", "f 1/1 2/2 3/3");
        final var relative = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1", "vn 0 0 1",
                "vn 0 1 0", "vn 1 0 0", "f -3/-3/-3 -2/-2/-2 -1/-1/-1", "f -3//-3 -2//-2 -1//-1",
                "f -3/-3 -2/-2 -1/-1");

        assertEquals(expandedData(readChunks(absolute, MAX_VERTICES, true)),
                expandedData(readChunks(relative, MAX_VERTICES, true)));
    }

    /**
     * Checks that relative indices of polygons resolve to the same data as absolute indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRelativeIndicesInPolygons_readsSameDataAsAbsoluteIndices() throws Exception {
        final var absolute = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 1 1",
                "vt 0 1", "f 1/1 2/2 3/3 4/4");
        final var relative = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 1 1",
                "vt 0 1", "f -4/-4 -3/-3 -2/-2 -1/-1");

        final var actual = expandedData(readChunks(relative, MAX_VERTICES, true));

        assertEquals(QUAD_INDICES * (COORDS_PER_VERTEX + TEXTURE_COORDS_PER_VERTEX), actual.size());
        assertEquals(expandedData(readChunks(absolute, MAX_VERTICES, true)), actual);
    }

    /**
     * Checks that relative indices only count the data declared before each face when vertices, textures and
     * normals are interleaved between faces.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRelativeIndicesAndInterleavedDeclarations_resolvesAgainstDeclaredBeforeFace() throws Exception {
        final var absolute = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vn 0 0 1",
                "f 1/1/1 2/1/1 3/1/1", "v 1 1 0", "vt 1 1", "vn 0 1 0", "f 2/1/1 4/2/2 3/2/2", "v 2 2 2",
                "f 5/2/2 4/1/1 3/2/2", "f 2 3 4");
        final var relative = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vn 0 0 1",
                "f -3/-1/-1 -2/-1/-1 -1/-1/-1", "v 1 1 0", "vt 1 1", "vn 0 1 0",
                "f -3/-2/-2 -1/-1/-1 -2/-1/-1", "v 2 2 2", "f -1/-1/-1 -2/-2/-2 -3/-1/-1", "f -4 -3 -2");

        assertEquals(expandedData(readChunks(absolute, MAX_VERTICES, true)),
                expandedData(readChunks(relative, MAX_VERTICES, true)));
    }

    /**
     * Checks that relative indices are resolved across chunks and material changes, for both settings of
     * duplicate vertices.
     *
     * @param allowDuplicates true to allow duplicate vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenRelativeIndicesAcrossChunksAndMaterials_readsSameDataAsAbsoluteIndices(final boolean allowDuplicates)
            throws Exception {
        final var mtl = tempDir.resolve("chunks.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n");
        final var header = "mtllib " + mtl.toAbsolutePath();
        final var absolute = writeObj(header, "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red", "f 1 2 3", "v 1 1 0",
                "f 2 4 3", "usemtl blue", "v 2 2 2", "f 3 4 5", "f 1 2 5", "v 3 3 3", "f 6 5 4");
        final var relative = writeObj(header, "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red", "f -3 -2 -1", "v 1 1 0",
                "f -3 -1 -2", "usemtl blue", "v 2 2 2", "f -3 -2 -1", "f -5 -4 -1", "v 3 3 3", "f -1 -2 -3");

        final var expectedChunks = readChunks(absolute, SMALL_MAX_VERTICES, allowDuplicates);
        final var actualChunks = readChunks(relative, SMALL_MAX_VERTICES, allowDuplicates);

        assertEquals(FIVE_CHUNKS, actualChunks.size());
        assertEquals(expandedData(expectedChunks), expandedData(actualChunks));
    }

    /**
     * Checks that a relative index cannot refer to data declared after the face.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRelativeIndexReferencesDataDeclaredAfterFace_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "f -3 -2 -1", "v 0 1 0");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that relative indices of polygons cannot refer to data declared after the polygon.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRelativeIndexOfPolygonReferencesDataDeclaredAfterFace_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 1 1 0", "f -4 -3 -2 -1", "v 0 1 0");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
        }
    }

    /**
     * Checks that a vertex is reused only if vertex, texture and normal indices all match when duplicate vertices
     * are not allowed, and that coordinates are read again for a vertex whose texture is new.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDuplicatesNotAllowedAndTextureDiffers_addsNewVertexWithItsOwnData() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1", "vt 0.5 0.5",
                "f 1/1 2/2 3/3", "f 1/4 2/2 3/3");

        final var chunk = readChunks(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new int[]{0, 1, 2, 3, 1, 2}, chunk.getIndicesData());
        assertEquals(FOUR_VERTICES * COORDS_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        assertEquals(FOUR_VERTICES * TEXTURE_COORDS_PER_VERTEX, chunk.getTextureCoordinatesData().length);
        // fourth vertex shares coordinates with the first one, not with the previously read vertex
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f}, Arrays.copyOfRange(chunk.getVerticesCoordinatesData(),
                3 * COORDS_PER_VERTEX, FOUR_VERTICES * COORDS_PER_VERTEX));
        assertArrayEquals(new float[]{TEXTURE_HALF, TEXTURE_HALF},
                Arrays.copyOfRange(chunk.getTextureCoordinatesData(), 3 * TEXTURE_COORDS_PER_VERTEX,
                        FOUR_VERTICES * TEXTURE_COORDS_PER_VERTEX));
    }

    /**
     * Checks that texture indices are not mistaken with vertex indices when looking for vertices to reuse.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDuplicatesNotAllowedAndTexturesSwapped_doesNotReuseVertices() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1",
                "f 1/1 2/2 3/3", "f 1/2 2/1 3/3");

        final var chunk = readChunks(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 2}, chunk.getIndicesData());
        assertEquals(FIVE_VERTICES * COORDS_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        assertEquals(FIVE_VERTICES * TEXTURE_COORDS_PER_VERTEX, chunk.getTextureCoordinatesData().length);
    }

    /**
     * Checks that normal indices are not mistaken with vertex indices when looking for vertices to reuse.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDuplicatesNotAllowedAndNormalDiffers_addsNewVertexWithItsOwnNormal() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 0 0 1", "vn 0 1 0",
                "f 1//1 2//1 3//1", "f 1//2 2//1 3//1");

        final var chunk = readChunks(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new int[]{0, 1, 2, 3, 1, 2}, chunk.getIndicesData());
        assertEquals(FOUR_VERTICES * COORDS_PER_VERTEX, chunk.getNormalsData().length);
        assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, Arrays.copyOfRange(chunk.getNormalsData(),
                3 * COORDS_PER_VERTEX, FOUR_VERTICES * COORDS_PER_VERTEX));
    }

    /**
     * Checks that vertices with identical vertex, texture and normal indices are reused when duplicate vertices
     * are not allowed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDuplicatesNotAllowedAndAllIndicesMatch_reusesVertices() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1", "vn 0 0 1",
                "f 1/1/1 2/2/1 3/3/1", "f 3/3/1 2/2/1 1/1/1");

        final var chunk = readChunks(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new int[]{0, 1, 2, 2, 1, 0}, chunk.getIndicesData());
        assertEquals(TRIANGLE_INDICES * COORDS_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
    }

    /**
     * Checks that the texture array has two values per vertex, whether duplicates are allowed or not.
     *
     * @param allowDuplicates true to allow duplicate vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenTextureCoordinates_textureArrayHasTwoValuesPerVertex(final boolean allowDuplicates)
            throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0", "vt 0 1",
                "f 1/1 2/2 3/3");

        final var chunk = readChunks(file, MAX_VERTICES, allowDuplicates).getFirst();

        assertEquals(TRIANGLE_INDICES * TEXTURE_COORDS_PER_VERTEX, chunk.getTextureCoordinatesData().length);
        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f}, chunk.getTextureCoordinatesData());
    }

    /**
     * Checks that vertex colors are read as 0-255 RGB values and set with 3 components, whether duplicates are
     * allowed or not.
     *
     * @param allowDuplicates true to allow duplicate vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenVertexColors_setsColorData(final boolean allowDuplicates) throws Exception {
        final var file = writeObj("v 0 0 0 1 0 0", "v 1 0 0 0 1 0", "v 0 1 0 0 0 1", "f 1 2 3", "f 3 2 1");

        final var chunk = readChunks(file, MAX_VERTICES, allowDuplicates).getFirst();

        assertEquals(COLORS_PER_VERTEX, chunk.getColorComponents());
        assertArrayEquals(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255}, Arrays.copyOf(chunk.getColorData(),
                TRIANGLE_INDICES * COLORS_PER_VERTEX));
        assertEquals(chunk.getVerticesCoordinatesData().length, chunk.getColorData().length);
    }

    /**
     * Checks that every chunk has colors when the file has them.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexColorsAcrossChunks_everyChunkHasColors() throws Exception {
        final var file = writeObj("v 0 0 0 1 0 0", "v 1 0 0 0 1 0", "v 0 1 0 0 0 1", "v 1 1 0", "f 1 2 3",
                "f 2 3 4");

        final var chunks = readChunks(file, TRIANGLE_INDICES, true);

        assertEquals(2, chunks.size());
        assertArrayEquals(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255}, chunks.get(0).getColorData());
        assertArrayEquals(new short[]{0, 255, 0, 0, 0, 255, 255, 255, 255}, chunks.get(1).getColorData());
    }

    /**
     * Checks that vertices without color are white when other vertices have colors, even if the first chunk
     * contains no colored vertex.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMixedVertices_verticesWithoutColorAreWhite() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0 0.2 0.4 0.6", "f 1 2 3", "f 2 3 4");

        final var chunks = readChunks(file, TRIANGLE_INDICES, true);

        assertEquals(2, chunks.size());
        assertArrayEquals(new short[]{255, 255, 255, 255, 255, 255, 255, 255, 255}, chunks.get(0).getColorData());
        assertArrayEquals(new short[]{255, 255, 255, 255, 255, 255, 51, 102, 153}, chunks.get(1).getColorData());
    }

    /**
     * Checks that colors out of range are clamped and values are rounded.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenColorsOutOfRange_clampsAndRoundsColors() throws Exception {
        final var file = writeObj("v 0 0 0 -0.5 1.5 0.5", "v 1 0 0 0.001 0.999 2", "v 0 1 0 0 0 0", "f 1 2 3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        assertArrayEquals(new short[]{0, 255, 128, 0, 255, 255, 0, 0, 0}, chunk.getColorData());
    }

    /**
     * Checks that colors in the range 0-255 are not scaled, also in vertices whose components are all 0 or 1.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenByteColors_returnsSameColors() throws Exception {
        final var file = writeObj("v 0 0 0 1 0 1", "v 1 0 0 128 64 2", "v 0 1 0 255 300 -5", "f 1 2 3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        assertArrayEquals(new short[]{1, 0, 1, 128, 64, 2, 255, 255, 0}, chunk.getColorData());
    }

    /**
     * Checks that an invalid color does not prevent from reading the file when no face uses its vertex.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenInvalidColorInUnusedVertex_readsFaces() throws Exception {
        final var file = writeObj("v 0 0 0 1 0 0", "v 1 0 0 0 1 0", "v 0 1 0 0 0 1", "v 1 1 0 a b c", "f 1 2 3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        assertArrayEquals(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255}, chunk.getColorData());
    }

    /**
     * Checks that a vertex line with 4 values is homogeneous coordinates and not a color.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHomogeneousVertices_hasNoColorData() throws Exception {
        final var file = writeObj("v 0 0 0 1", "v 2 0 0 2", "v 0 2 0 2", "f 1 2 3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        assertNull(chunk.getColorData());
        assertFalse(chunk.isColorDataAvailable());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f},
                chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that a vertex without texture nor normal does not keep the values of the previous vertex.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceElementWithoutTextureAndNormal_resetsTextureAndNormal() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0.25 0.75", "vn 0 0 1",
                "f 1/1/1 2/1/1 3/1/1", "f 1 2 3");

        final var chunk = readChunks(file, MAX_VERTICES, true).getFirst();

        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 1.0f},
                Arrays.copyOfRange(chunk.getNormalsData(), 0, TRIANGLE_INDICES * COORDS_PER_VERTEX));
        assertArrayEquals(new float[]{1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f, 1.0f},
                Arrays.copyOfRange(chunk.getNormalsData(), 3 * COORDS_PER_VERTEX, 6 * COORDS_PER_VERTEX));
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f},
                Arrays.copyOfRange(chunk.getTextureCoordinatesData(), 3 * TEXTURE_COORDS_PER_VERTEX,
                        6 * TEXTURE_COORDS_PER_VERTEX));
    }

    /**
     * Checks that a relative material library is found next to the OBJ file regardless of the working directory.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenRelativeMaterialLibraryNextToFile_readsMaterials() throws Exception {
        Files.writeString(tempDir.resolve("next.mtl"), "newmtl red\nKd 1 0 0\n");
        final var file = writeObj("mtllib next.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var chunk = reader.read().next();

            assertEquals(1, reader.getMaterials().size());
            assertEquals(MAX_COLOR, chunk.getMaterial().getDiffuseRedColor());
        }
    }

    /**
     * Checks that a relative material library in a subfolder of the OBJ file is found.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenRelativeMaterialLibraryInSubfolder_readsMaterials() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("materials"));
        Files.writeString(folder.resolve("sub.mtl"), "newmtl blue\nKd 0 0 1\n");
        final var file = writeObj("mtllib materials/sub.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl blue",
                "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var chunk = reader.read().next();

            assertEquals(1, reader.getMaterials().size());
            assertEquals(MAX_COLOR, chunk.getMaterial().getDiffuseBlueColor());
        }
    }

    /**
     * Checks that an absolute material library path is used as it is, even if the OBJ file is in another folder.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenAbsoluteMaterialLibraryInOtherFolder_readsMaterials() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("other"));
        final var mtl = folder.resolve("abs.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\n");
        final var file = writeObj("mtllib " + mtl.toAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red",
                "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            final var chunk = reader.read().next();

            assertEquals(1, reader.getMaterials().size());
            assertEquals(MAX_COLOR, chunk.getMaterial().getDiffuseRedColor());
        }
    }

    /**
     * Checks that a listener overrides the default resolution of a relative material library, and receives the path
     * as written in the file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenListenerAndRelativeMaterialLibrary_listenerOverridesDefaultResolution() throws Exception {
        Files.writeString(tempDir.resolve("next.mtl"), "newmtl red\nKd 1 0 0\n");
        final var file = writeObj("mtllib next.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red", "f 1 2 3");
        final var listener = mock(OBJReaderListener.class);

        try (final var reader = new OBJReader(file, listener, MAX_VERTICES)) {
            final var chunk = reader.read().next();

            verify(listener).onMaterialReaderRequested(reader, "next.mtl");
            assertNull(chunk.getMaterial());
            assertNull(reader.getMaterials());
        }
    }

    /**
     * Checks that a missing relative material library still raises an IOException.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenRelativeMaterialLibraryMissing_throwsIOException() throws Exception {
        final var file = writeObj("mtllib missing.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            assertThrows(IOException.class, reader::read);
        }
    }

    /**
     * Checks that names, lines and points are disabled by default.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenDefault_disablesSplittingByNameAndLinesAndPoints() throws IOException {
        try (final var reader = new OBJReader()) {
            assertFalse(OBJReader.DEFAULT_SPLIT_BY_NAME_ENABLED);
            assertFalse(OBJReader.DEFAULT_LINES_AND_POINTS_ENABLED);
            assertEquals(OBJReader.DEFAULT_SPLIT_BY_NAME_ENABLED, reader.isSplitByNameEnabled());
            assertEquals(OBJReader.DEFAULT_LINES_AND_POINTS_ENABLED, reader.isLinesAndPointsEnabled());
        }
    }

    /**
     * Checks that splitting by name and reading lines and points can be enabled.
     *
     * @throws LockedException if the reader is unexpectedly locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Test
    void setSplitByNameEnabledAndSetLinesAndPointsEnabled_whenTrue_storeValues() throws LockedException, IOException {
        try (final var reader = new OBJReader()) {
            reader.setSplitByNameEnabled(true);
            reader.setLinesAndPointsEnabled(true);

            assertTrue(reader.isSplitByNameEnabled());
            assertTrue(reader.isLinesAndPointsEnabled());
        }
    }

    /**
     * Checks that the new settings cannot be changed while reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setSplitByNameEnabledAndSetLinesAndPointsEnabled_whenLocked_throwLockedException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.read();
            assertTrue(reader.isLocked());

            assertThrows(LockedException.class, () -> reader.setSplitByNameEnabled(true));
            assertThrows(LockedException.class, () -> reader.setLinesAndPointsEnabled(true));
        }
    }

    /**
     * Checks that with default settings lines, points and splitting give the same chunks as a file without them.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenDefaultSettingsAndObjectsGroupsLinesAndPoints_returnsSameChunksAsFacesOnly() throws Exception {
        final var plain = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0", "f 1 2 3", "f 2 4 3");
        final var full = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0", "o " + NAME_A, "f 1 2 3",
                "g " + NAME_B, "f 2 4 3", "l 1 2 3", "p 4");

        final var expected = readChunks(plain, MAX_VERTICES, true);
        final var chunks = readChunks(full, MAX_VERTICES, true);

        assertEquals(1, chunks.size());
        assertEquals(expandedData(expected), expandedData(chunks));
        assertArrayEquals(expected.getFirst().getIndicesData(), chunks.getFirst().getIndicesData());
        assertEquals(PrimitiveType.TRIANGLES, chunks.getFirst().getPrimitiveType());
        assertFalse(chunks.getFirst().isPrimitiveTypeAvailable());
        assertNull(chunks.getFirst().getName());
    }

    /**
     * Checks that a chunk takes the name of its faces when they all share it.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFacesShareObjectName_setsName() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A, "f 1 2 3", "f 1 3 2");

        final var chunks = readChunks(file, MAX_VERTICES, true);

        assertEquals(1, chunks.size());
        assertEquals(NAME_A, chunks.getFirst().getName());
    }

    /**
     * Checks that a group name overrides the object name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenGroupAfterObject_usesGroupName() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A, "g " + NAME_B, "f 1 2 3");

        assertEquals(NAME_B, readChunks(file, MAX_VERTICES, true).getFirst().getName());
    }

    /**
     * Checks that a group without arguments goes back to the object name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenGroupWithoutArguments_goesBackToObjectName() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A, "g " + NAME_B, "g", "f 1 2 3");

        assertEquals(NAME_A, readChunks(file, MAX_VERTICES, true).getFirst().getName());
    }

    /**
     * Checks that a group without arguments and no object leaves the chunk without name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenGroupWithoutArgumentsAndNoObject_leavesNameNull() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "g " + NAME_B, "g", "f 1 2 3");

        assertNull(readChunks(file, MAX_VERTICES, true).getFirst().getName());
    }

    /**
     * Checks that a group statement with several names keeps all of them as the name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenGroupHasSeveralNames_keepsAllNames() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "g " + NAME_A + " " + NAME_B, "f 1 2 3");

        assertEquals(NAME_A + " " + NAME_B, readChunks(file, MAX_VERTICES, true).getFirst().getName());
    }

    /**
     * Checks that the name in force where reading starts is recorded, also when reading starts at a material.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenNameDeclaredBeforeFirstMaterial_usesThatName() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A, "usemtl ghost", "f 1 2 3");

        final var chunks = readChunks(file, MAX_VERTICES, true);

        assertEquals(NAME_A, chunks.getFirst().getName());
    }

    /**
     * Checks that a chunk gets no name when its faces have different names and chunks are not split by name.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFacesHaveDifferentNamesAndNotSplitting_leavesNameNull() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A, "f 1 2 3", "o " + NAME_B, "f 1 3 2");

        final var chunks = readChunks(file, MAX_VERTICES, true);

        assertEquals(1, chunks.size());
        assertNull(chunks.getFirst().getName());
    }

    /**
     * Checks that a face with another name starts a new chunk when splitting by name is enabled.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSplittingByName_startsChunkOnNameChange() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A, "f 1 2 3", "f 1 3 2", "g " + NAME_B,
                "f 1 2 3", "g", "f 2 3 1");

        final var chunks = readChunks(file, MAX_VERTICES, true, true, false);

        assertEquals(THREE_CHUNKS, chunks.size());
        assertEquals(NAME_A, chunks.get(0).getName());
        assertEquals(2 * TRIANGLE_INDICES, chunks.get(0).getIndicesData().length);
        assertEquals(NAME_B, chunks.get(1).getName());
        assertEquals(TRIANGLE_INDICES, chunks.get(1).getIndicesData().length);
        assertEquals(NAME_A, chunks.get(2).getName());
    }

    /**
     * Checks that chunks are split by name and by material.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenSplittingByNameAndMaterialChanges_splitsOnBoth() throws Exception {
        final var mtl = tempDir.resolve("names.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n");
        final var file = writeObj("mtllib " + mtl.toAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0", "o " + NAME_A,
                "usemtl red", "f 1 2 3", "o " + NAME_B, "f 1 3 2", "usemtl blue", "f 1 2 3", "f 2 3 1");

        final var split = readChunks(file, MAX_VERTICES, true, true, false);
        final var notSplit = readChunks(file, MAX_VERTICES, true, false, false);

        assertEquals(THREE_CHUNKS, split.size());
        assertEquals(NAME_A, split.get(0).getName());
        assertEquals(MAX_COLOR, split.get(0).getMaterial().getDiffuseRedColor());
        assertEquals(NAME_B, split.get(1).getName());
        assertEquals(MAX_COLOR, split.get(1).getMaterial().getDiffuseRedColor());
        assertEquals(NAME_B, split.get(2).getName());
        assertEquals(MAX_COLOR, split.get(2).getMaterial().getDiffuseBlueColor());

        assertEquals(2, notSplit.size());
        assertNull(notSplit.get(0).getName());
        assertEquals(NAME_B, notSplit.get(1).getName());
    }

    /**
     * Checks that a polyline becomes segments with their own vertices when duplicates are allowed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPolylineAndDuplicatesAllowed_returnsSegmentsWithDuplicatedVertices() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "v 3 0 0", "l 1 2 3 4");

        final var chunks = readChunks(file, MAX_VERTICES, true, false, true);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
        assertTrue(chunk.isPrimitiveTypeAvailable());
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 0, 0, 2, 0, 0, 2, 0, 0, 3, 0, 0},
                chunk.getVerticesCoordinatesData());
        assertFalse(chunk.isNormalsDataAvailable());
        assertFalse(chunk.isTextureCoordinatesDataAvailable());
    }

    /**
     * Checks that a polyline shares its vertices when duplicates are not allowed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPolylineAndDuplicatesNotAllowed_sharesVertices() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "v 3 0 0", "l 1 2 3 4");

        final var chunks = readChunks(file, MAX_VERTICES, false, false, true);

        assertEquals(1, chunks.size());
        assertArrayEquals(new int[]{0, 1, 1, 2, 2, 3}, chunks.getFirst().getIndicesData());
        assertEquals(TWO_SEGMENTS_MAX_VERTICES * COORDS_PER_VERTEX,
                chunks.getFirst().getVerticesCoordinatesData().length);
    }

    /**
     * Checks that a polyline longer than the limit continues in the next chunk from the same vertex.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPolylineExceedsLimit_continuesInNextChunkFromSameVertex() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "v 3 0 0", "v 4 0 0", "l 1 2 3 4 5");

        final var chunks = readChunks(file, TWO_SEGMENTS_MAX_VERTICES, true, false, true);

        assertEquals(2, chunks.size());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 0, 0, 2, 0, 0},
                chunks.get(0).getVerticesCoordinatesData());
        assertArrayEquals(new float[]{2, 0, 0, 3, 0, 0, 3, 0, 0, 4, 0, 0},
                chunks.get(1).getVerticesCoordinatesData());
        assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
    }

    /**
     * Checks that relative indices of lines are resolved with the counts at their position, also when faces
     * were read before.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenLinesUseRelativeIndices_resolvesThemAtTheirPosition() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "f -3 -2 -1", "v 3 0 0", "l -4 -1", "v 4 0 0",
                "l -2 -1");

        final var chunks = readChunks(file, MAX_VERTICES, true, false, true);

        assertEquals(2, chunks.size());
        assertEquals(PrimitiveType.TRIANGLES, chunks.get(0).getPrimitiveType());
        assertArrayEquals(new float[]{0, 0, 0, 3, 0, 0, 3, 0, 0, 4, 0, 0},
                chunks.get(1).getVerticesCoordinatesData());
    }

    /**
     * Checks that a line with a single vertex makes reading fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenLineHasLessThanTwoVertices_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "l 1");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.setLinesAndPointsEnabled(true);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that a limit below two vertices makes reading lines fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenLimitIsBelowTwoAndFileHasLines_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "l 1 2");

        try (final var reader = new OBJReader(file, ONE_VERTEX_MAX_VERTICES)) {
            reader.setLinesAndPointsEnabled(true);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that a line element without vertex index makes reading fail.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenLineElementHasNoVertexIndex_throwsGeometryDataException() throws Exception {
        final var file = writeObj("v 0 0 0", "vt 0 0", "l 1 /1");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.setLinesAndPointsEnabled(true);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that a file with only lines is valid when lines are enabled.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileHasOnlyLines_returnsLinesChunk() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "l 1 2");

        try (final var reader = new OBJReader(file, MAX_VERTICES)) {
            reader.setLinesAndPointsEnabled(true);
            final var iterator = reader.read();
            final var chunk = iterator.next();

            assertFalse(iterator.hasNext());
            assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
            assertArrayEquals(new int[]{0, 1}, chunk.getIndicesData());
        }
    }

    /**
     * Checks that a file with only points is valid when points are enabled.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileHasOnlyPoints_returnsPointsChunk() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "p 3 1", "p 2");

        final var chunks = readChunks(file, MAX_VERTICES, true, false, true);

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.POINTS, chunks.getFirst().getPrimitiveType());
        assertArrayEquals(new int[]{0, 1, 2}, chunks.getFirst().getIndicesData());
        assertArrayEquals(new float[]{2, 0, 0, 0, 0, 0, 1, 0, 0}, chunks.getFirst().getVerticesCoordinatesData());
    }

    /**
     * Checks that points are split in chunks of at most the limit.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPointsExceedLimit_splitsInChunks() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "p 1 2 3");

        final var chunks = readChunks(file, TINY_MAX_VERTICES, true, false, true);

        assertEquals(2, chunks.size());
        assertArrayEquals(new int[]{0, 1}, chunks.get(0).getIndicesData());
        assertArrayEquals(new int[]{0}, chunks.get(1).getIndicesData());
    }

    /**
     * Checks that a file without faces, lines and points is not valid, and that lines are not enough when they are
     * disabled.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenNoFacesAndNoEnabledLinesOrPoints_throwsGeometryDataException() throws Exception {
        final var onlyLines = writeObj("v 0 0 0", "v 1 0 0", "l 1 2");
        final var nothing = writeObj("v 0 0 0", "v 1 0 0");

        try (final var disabled = new OBJReader(onlyLines, MAX_VERTICES);
             final var enabled = new OBJReader(nothing, MAX_VERTICES)) {
            enabled.setLinesAndPointsEnabled(true);

            assertThrows(GeometryDataException.class, disabled::read);
            assertThrows(GeometryDataException.class, enabled::read);
        }
    }

    /**
     * Checks that chunks of lines and then points follow those of faces, and that progress counts all statements.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFacesLinesAndPoints_returnsFacesThenLinesThenPointsAndFinishesProgress() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 0 1 0", "p 1", "l 1 2", "f 1 2 3");
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new OBJReader(file, listener, MAX_VERTICES)) {
            reader.setLinesAndPointsEnabled(true);
            final var iterator = reader.read();
            final var chunks = new ArrayList<DataChunk>();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
            }

            assertEquals(CHUNKS_OF_FACES_LINES_AND_POINTS, chunks.size());
            assertEquals(PrimitiveType.TRIANGLES, chunks.get(0).getPrimitiveType());
            assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
            assertEquals(PrimitiveType.POINTS, chunks.get(2).getPrimitiveType());
        }
        verify(listener, atLeastOnce()).onReadProgressChange(any(), eq(1.0f));
    }

    /**
     * Checks that texture coordinates are set only when the statements of the chunk have them, and that normals are
     * never set.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenLinesHaveTextureCoordinates_setsThemButNoNormals() throws Exception {
        final var textured = writeObj("v 0 0 0", "v 1 0 0", "vt 0.25 0.5", "vn 0 0 1", "l 1/1/1 2/1/1");
        final var plain = writeObj("v 0 0 0", "v 1 0 0", "vt 0.25 0.5", "vn 0 0 1", "l 1//1 2//1");

        final var withTexture = readChunks(textured, MAX_VERTICES, true, false, true).getFirst();
        final var withoutTexture = readChunks(plain, MAX_VERTICES, true, false, true).getFirst();

        assertArrayEquals(new float[]{0.25f, 0.5f, 0.25f, 0.5f}, withTexture.getTextureCoordinatesData());
        assertFalse(withTexture.isNormalsDataAvailable());
        assertFalse(withoutTexture.isTextureCoordinatesDataAvailable());
        assertFalse(withoutTexture.isNormalsDataAvailable());
    }

    /**
     * Checks that the material in force where lines start is kept, and that a material change splits chunks of lines.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMaterialsChangeBetweenStatements_splitsLinesAndPointsByMaterial() throws Exception {
        final var mtl = tempDir.resolve("lines.mtl");
        Files.writeString(mtl, "newmtl red\nKd 1 0 0\nnewmtl blue\nKd 0 0 1\n");
        final var file = writeObj("mtllib " + mtl.toAbsolutePath(), "v 0 0 0", "v 1 0 0", "v 0 1 0", "usemtl red",
                "f 1 2 3", "usemtl blue", "l 1 2", "usemtl red", "l 2 3", "p 1");

        final var chunks = readChunks(file, MAX_VERTICES, true, false, true);

        assertEquals(CHUNKS_OF_FACES_LINES_AND_POINTS + 1, chunks.size());
        assertEquals(MAX_COLOR, chunks.get(0).getMaterial().getDiffuseRedColor());
        assertEquals(MAX_COLOR, chunks.get(1).getMaterial().getDiffuseBlueColor());
        assertEquals(MAX_COLOR, chunks.get(2).getMaterial().getDiffuseRedColor());
        assertEquals(PrimitiveType.POINTS, chunks.getLast().getPrimitiveType());
        assertEquals(MAX_COLOR, chunks.getLast().getMaterial().getDiffuseRedColor());
    }

    /**
     * Checks that lines are split by name when enabled, and joined (without name) otherwise.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenLinesHaveDifferentNames_splitsOnlyWhenEnabled() throws Exception {
        final var file = writeObj("v 0 0 0", "v 1 0 0", "v 2 0 0", "o " + NAME_A, "l 1 2", "o " + NAME_B, "l 2 3");

        final var split = readChunks(file, MAX_VERTICES, true, true, true);
        final var joined = readChunks(file, MAX_VERTICES, true, false, true);

        assertEquals(2, split.size());
        assertEquals(NAME_A, split.get(0).getName());
        assertEquals(NAME_B, split.get(1).getName());
        assertEquals(1, joined.size());
        assertNull(joined.getFirst().getName());
    }

    /**
     * Tests that faces in order and in random order return the data of their
     * vertices, textures and normals.
     *
     * @param values  number of values of each vertex: inhomogeneous,
     *                homogeneous or colored.
     * @param tempDir temporary folder.
     * @throws Exception if the file cannot be written or read.
     */
    @ParameterizedTest
    @ValueSource(ints = {INHOMOGENEOUS_VALUES, HOMOGENEOUS_VALUES, COLORED_VALUES})
    void read_whenFacesAreOrderedOrShuffled_returnsDataOfTheirVertices(
            final int values, @TempDir final Path tempDir) throws Exception {
        final var ordered = faces(GENERATED_VERTICES);
        final var shuffled = new ArrayList<>(ordered);
        Collections.shuffle(shuffled, new Random(SEED));

        for (final var faces : List.of(ordered, shuffled)) {
            for (final var allowDuplicates : new boolean[]{true, false}) {
                assertGeneratedFile(tempDir, values, GENERATED_VERTICES, faces, allowDuplicates);
            }
        }
    }

    /**
     * Tests that a file with more vertices than the cache of parsed vertices
     * holds returns the data of the vertices used by its faces, even when they
     * replace each other in the cache.
     *
     * @param tempDir temporary folder.
     * @throws Exception if the file cannot be written or read.
     */
    @Test
    void read_whenMoreVerticesThanCacheHolds_returnsDataOfTheirVertices(@TempDir final Path tempDir)
            throws Exception {
        final var faces = new ArrayList<int[]>();
        // vertices whose indices differ in the size of the cache share an entry
        for (var i = 0; i < MORE_VERTICES_THAN_CACHE - OBJRecordCache.MAX_ENTRIES; i++) {
            faces.add(new int[]{i, i + OBJRecordCache.MAX_ENTRIES, i});
        }

        assertGeneratedFile(tempDir, COLORED_VALUES, MORE_VERTICES_THAN_CACHE, faces, true);
    }

    /**
     * Creates faces that use consecutive vertices.
     *
     * @param vertices number of vertices.
     * @return zero-based vertex indices of each face.
     */
    private static List<int[]> faces(final int vertices) {
        final var result = new ArrayList<int[]>();
        for (var i = 0; i + 2 < vertices; i++) {
            result.add(new int[]{i, i + 1, i + 2});
        }
        return result;
    }

    /**
     * Writes a file whose data can be computed from the index of each vertex,
     * reads it and checks the data of all the corners of its faces.
     *
     * @param tempDir         temporary folder.
     * @param values          number of values of each vertex.
     * @param vertices        number of vertices, textures and normals.
     * @param faces           zero-based indices of each face.
     * @param allowDuplicates whether repeated vertices are allowed in a chunk.
     * @throws Exception if the file cannot be written or read.
     */
    private static void assertGeneratedFile(
            final Path tempDir, final int values, final int vertices, final List<int[]> faces,
            final boolean allowDuplicates) throws Exception {
        final var w = values == HOMOGENEOUS_VALUES ? GENERATED_W : 1.0f;
        final var text = new StringBuilder();
        for (var i = 0; i < vertices; i++) {
            final var coordinate = i * COORDINATE_STEP;
            text.append("v ").append(coordinate).append(' ').append(-coordinate).append(' ').append(coordinate);
            if (values == HOMOGENEOUS_VALUES) {
                text.append(' ').append(w);
            } else if (values == COLORED_VALUES) {
                text.append(' ').append(i % COLOR_VALUES).append(' ').append((i + 1) % COLOR_VALUES)
                        .append(' ').append((i + 2) % COLOR_VALUES);
            }
            text.append("\nvt ").append(coordinate).append(' ').append(-coordinate)
                    .append("\nvn ").append(-coordinate).append(' ').append(coordinate).append(" 1\n");
        }
        for (final var face : faces) {
            text.append('f');
            for (final var index : face) {
                final var number = index + 1;
                text.append(' ').append(number).append('/').append(number).append('/').append(number);
            }
            text.append('\n');
        }
        final var file = tempDir.resolve("generated.obj");
        Files.writeString(file, text);

        var corner = 0;
        try (final var reader = new OBJReader(file.toFile(), MAX_VERTICES, allowDuplicates)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                final var coordinates = chunk.getVerticesCoordinatesData();
                final var textures = chunk.getTextureCoordinatesData();
                final var normals = chunk.getNormalsData();
                final var colors = chunk.getColorData();
                for (final var position : chunk.getIndicesData()) {
                    final var index = faces.get(corner / TRIANGLE_INDICES)[corner % TRIANGLE_INDICES];
                    final var coordinate = index * COORDINATE_STEP;
                    assertEquals(coordinate / w, coordinates[3 * position]);
                    assertEquals(-coordinate / w, coordinates[3 * position + 1]);
                    assertEquals(coordinate / w, coordinates[3 * position + 2]);
                    assertEquals(coordinate, textures[2 * position]);
                    assertEquals(-coordinate, textures[2 * position + 1]);
                    assertEquals(-coordinate, normals[3 * position]);
                    assertEquals(coordinate, normals[3 * position + 1]);
                    if (values == COLORED_VALUES) {
                        for (var i = 0; i < COLORS_PER_VERTEX; i++) {
                            assertEquals((index + i) % COLOR_VALUES, colors[COLORS_PER_VERTEX * position + i]);
                        }
                    } else {
                        assertNull(colors);
                    }
                    corner++;
                }
            }
        }
        assertEquals(faces.size() * TRIANGLE_INDICES, corner);
    }

    /**
     * Checks the state of a reader.
     *
     * @param reader                  reader to be checked.
     * @param maxVertices             expected maximum number of vertices in a chunk.
     * @param allowDuplicates         expected value of the duplicate vertices flag.
     * @param maxStreamPositions      expected maximum number of stream positions.
     * @param ready                   expected readiness.
     * @param listener                expected listener.
     * @throws IOException if an I/O error occurs.
     */
    private static void assertReaderState(final OBJReader reader, final int maxVertices,
                                          final boolean allowDuplicates, final long maxStreamPositions,
                                          final boolean ready, final GeometryReaderListener listener)
                                          throws IOException {
        assertEquals(maxVertices, reader.getMaxVerticesInChunk());
        assertEquals(allowDuplicates, reader.areDuplicateVerticesInChunkAllowed());
        assertEquals(maxStreamPositions, reader.getMaxStreamPositions());
        assertEquals(ready, reader.isReady());
        assertEquals(GeometryFormat.OBJ, reader.getGeometryFormat());
        assertFalse(reader.isLocked());
        assertSame(listener, reader.getListener());
        assertEquals(OBJReader.DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR, reader.isContinueIfTriangulationError());
        assertTrue(reader.getComments().isEmpty());
        assertNull(reader.getMaterials());
        if (!ready) {
            assertThrows(IOException.class, reader::isValidFile);
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Gets an existing OBJ file.
     *
     * @return existing file.
     */
    private static File existingFile() {
        final var f = TestFiles.get(BOOKS_OBJ);
        assertTrue(f.exists());
        assertTrue(f.isFile());
        return f;
    }

    /**
     * Reads a file and iterates over all its chunks.
     *
     * @param reader reader.
     * @throws Exception if any error occurs.
     */
    private static void consume(final OBJReader reader) throws Exception {
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            iterator.next();
        }
    }

    /**
     * Provides constructor calls with invalid arguments.
     *
     * @return stream of constructor calls.
     */
    private static Stream<Arguments> invalidConstructorCalls() {
        final var listener = mock(GeometryReaderListener.class);
        final var f = TestFiles.get(BOOKS_OBJ);
        return Stream.of(
                Arguments.of(Named.<Executable>of("(0)", () -> new OBJReader(0))),
                Arguments.of(Named.<Executable>of("(0, true)", () -> new OBJReader(0, true))),
                Arguments.of(Named.<Executable>of("(0, true, streamPositions)",
                        () -> new OBJReader(0, true, CUSTOM_STREAM_POSITIONS))),
                Arguments.of(Named.<Executable>of("(maxVertices, true, 0)",
                        () -> new OBJReader(CUSTOM_MAX_VERTICES, true, 0))),
                Arguments.of(Named.<Executable>of("(file, 0)", () -> new OBJReader(f, 0))),
                Arguments.of(Named.<Executable>of("(file, 0, true)", () -> new OBJReader(f, 0, true))),
                Arguments.of(Named.<Executable>of("(file, 0, true, streamPositions)",
                        () -> new OBJReader(f, 0, true, CUSTOM_STREAM_POSITIONS))),
                Arguments.of(Named.<Executable>of("(file, maxVertices, true, 0)",
                        () -> new OBJReader(f, CUSTOM_MAX_VERTICES, true, 0))),
                Arguments.of(Named.<Executable>of("(listener, 0)", () -> new OBJReader(listener, 0))),
                Arguments.of(Named.<Executable>of("(listener, 0, true)", () -> new OBJReader(listener, 0, true))),
                Arguments.of(Named.<Executable>of("(listener, 0, true, streamPositions)",
                        () -> new OBJReader(listener, 0, true, CUSTOM_STREAM_POSITIONS))),
                Arguments.of(Named.<Executable>of("(listener, maxVertices, true, 0)",
                        () -> new OBJReader(listener, CUSTOM_MAX_VERTICES, true, 0))),
                Arguments.of(Named.<Executable>of("(file, listener, 0)", () -> new OBJReader(f, listener, 0))),
                Arguments.of(Named.<Executable>of("(file, listener, 0, true)",
                        () -> new OBJReader(f, listener, 0, true))),
                Arguments.of(Named.<Executable>of("(file, listener, 0, true, streamPositions)",
                        () -> new OBJReader(f, listener, 0, true, CUSTOM_STREAM_POSITIONS))),
                Arguments.of(Named.<Executable>of("(file, listener, maxVertices, true, 0)",
                        () -> new OBJReader(f, listener, CUSTOM_MAX_VERTICES, true, 0))));
    }

    /**
     * Provides constructor calls with a file that does not exist.
     *
     * @return stream of constructor calls.
     */
    private static Stream<Arguments> missingFileConstructorCalls() {
        final var listener = mock(GeometryReaderListener.class);
        final var badF = new File("./non-existing");
        return Stream.of(
                Arguments.of(Named.<Executable>of("(file)", () -> new OBJReader(badF))),
                Arguments.of(Named.<Executable>of("(file, maxVertices)",
                        () -> new OBJReader(badF, CUSTOM_MAX_VERTICES))),
                Arguments.of(Named.<Executable>of("(file, maxVertices, true)",
                        () -> new OBJReader(badF, CUSTOM_MAX_VERTICES, true))),
                Arguments.of(Named.<Executable>of("(file, maxVertices, true, streamPositions)",
                        () -> new OBJReader(badF, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS))),
                Arguments.of(Named.<Executable>of("(file, listener)", () -> new OBJReader(badF, listener))),
                Arguments.of(Named.<Executable>of("(file, listener, maxVertices)",
                        () -> new OBJReader(badF, listener, CUSTOM_MAX_VERTICES))),
                Arguments.of(Named.<Executable>of("(file, listener, maxVertices, true)",
                        () -> new OBJReader(badF, listener, CUSTOM_MAX_VERTICES, true))),
                Arguments.of(Named.<Executable>of("(file, listener, maxVertices, true, streamPositions)",
                        () -> new OBJReader(badF, listener, CUSTOM_MAX_VERTICES, true, CUSTOM_STREAM_POSITIONS))));
    }

    /**
     * Provides OBJ and PLY files containing the same mesh.
     *
     * @return stream of file names and reading options.
     */
    private static Stream<Arguments> meshesWithPlyEquivalent() {
        return Stream.of(
                // books: vertex duplicates disabled
                Arguments.of("obj/books.obj", "ply/booksBinary.ply", BOOKS_MAX_VERTICES, false, true, false, false),
                // macbook: vertex duplicates enabled
                Arguments.of("obj/macbook.obj", "ply/macbook.ply", LARGE_MAX_VERTICES, true, false, false, false),
                // macbook2: vertex duplicates disabled
                Arguments.of("obj/macbook2.obj", "ply/macbook.ply", LARGE_MAX_VERTICES, false, true, false, true),
                // pitcher: vertex duplicates enabled
                Arguments.of("obj/pitcher.obj", "ply/pitcher.ply", LARGE_MAX_VERTICES, true, false, true, true));
    }

    /**
     * Provides OBJ contents whose face indices are one past the last vertex, texture coordinate or normal.
     *
     * @return stream of OBJ lines.
     */
    private static Stream<Arguments> onePastLastIndexObjs() {
        return Stream.of(
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 4"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "f 1/1 2/1 3/2"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 0 0 1",
                        "f 1//1 2//1 3//2"}));
    }

    /**
     * Provides OBJ contents whose face indices are hostile.
     *
     * @return stream of OBJ lines.
     */
    private static Stream<Arguments> hostileIndexObjs() {
        return Stream.of(
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f -4 -2 -1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 0 1 2"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 2147483647"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 -2147483648"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 99999999999"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3.5"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "f 1/1 2/1 3/-2"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "f 1/1 2/1 3/0"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0",
                        "f 1/1 2/1 3/2147483647"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 0 0 1",
                        "f 1//1 2//1 3//-2"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 0 0 1",
                        "f 1//1 2//1 3//99999999999"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1/2/3/4 2 3"}));
    }

    /**
     * Provides garbage OBJ contents.
     *
     * @return stream of OBJ lines.
     */
    private static Stream<Arguments> garbageObjs() {
        return Stream.of(
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3/"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 //"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 /"}),
                Arguments.of((Object) new String[]{"f", "f 1", "f 1 2", "v", "vt", "vn"}),
                Arguments.of((Object) new String[]{"v", "v", "v", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 1 2 3", "v 1 2 3", "v 1 2 3", "f   1   2   3"}),
                Arguments.of((Object) new String[]{"v 1 2 3", "v 1 2 3", "v 1 2 3", "f 1\t2\t3"}),
                Arguments.of((Object) new String[]{"v NaN NaN NaN", "v Infinity 0 0", "v 0 -Infinity 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 1e999 1e999 1e999", "v 0 0 0", "v 0 0 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 1 2 3 0", "v 1 2 3 0", "v 1 2 3 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 1 2 3 0", "v 1 2 3 1", "v 1 2 3 0", "f 1 2 3 1 2 3"}),
                Arguments.of((Object) new String[]{"usemtl", "mtllib", "g", "o", "s", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"mtllib", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"mtllib ../../../../etc/passwd", "v 0 0 0", "v 1 0 0",
                        "v 0 1 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"\u0000\u0000\u0000", "\uFFFF\uFFFF", "f \u0000 \u0000 \u0000"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 1 1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 0 0 0", "v 0 0 0", "v 0 0 0", "f 1 2 3 4"}));
    }

    /**
     * Provides OBJ contents with malformed vertex, texture, normal or face lines.
     *
     * @return stream of OBJ lines.
     */
    private static Stream<Arguments> malformedObjs() {
        return Stream.of(
                Arguments.of((Object) new String[]{"v 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 0 0 x", "v 1 0 0", "v 0 1 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 0 0 0 x", "v 1 0 0", "v 0 1 0", "f 1 2 3"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 x"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 1", "f 1/1 2/1 3/1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 1 x", "f 1/1 2/1 3/1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 1 2 x", "f 1/1 2/1 3/1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 1 2", "f 1//1 2//1 3//1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 1 2 x", "f 1//1 2//1 3//1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1/1 2/1 3/1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1//1 2//1 3//1"}),
                Arguments.of((Object) new String[]{"v 0 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 x", "f 1 2 3 4"}),
                Arguments.of((Object) new String[]{"v 0 0", "v 1 0 0", "v 0 1 0", "v 1 1 0", "f 1 2 3 4"}),
                Arguments.of((Object) new String[]{"v 0 0 0 x", "v 1 0 0", "v 0 1 0", "v 1 1 0", "f 1 2 3 4"}));
    }

    /**
     * Provides OBJ contents whose face indices are out of range, zero or negative.
     *
     * @return stream of OBJ lines.
     */
    private static Stream<Arguments> invalidIndexObjs() {
        return Stream.of(
                Arguments.of((Object) new String[]{"# header", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 4"}),
                Arguments.of((Object) new String[]{"# header", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 1 2 99"}),
                Arguments.of((Object) new String[]{"# header", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f -4 -2 -1"}),
                Arguments.of((Object) new String[]{"# header", "v 0 0 0", "v 1 0 0", "v 0 1 0", "f 0 1 2"}),
                Arguments.of((Object) new String[]{"# header", "v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0",
                        "f 1/2 2/2 3/2"}),
                Arguments.of((Object) new String[]{"# header", "v 0 0 0", "v 1 0 0", "v 0 1 0", "vn 0 0 1",
                        "f 1//2 2//2 3//2"}));
    }

    /**
     * Reads all chunks of provided OBJ file.
     *
     * @param file            file to be read.
     * @param maxVertices     maximum number of vertices in a chunk.
     * @param allowDuplicates true to allow duplicate vertices in a chunk.
     * @return list of the chunks read.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> readChunks(final File file, final int maxVertices, final boolean allowDuplicates)
            throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new OBJReader(file, maxVertices, allowDuplicates)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Reads a file with the given settings and iterates over all its chunks.
     *
     * @param file            file to be read.
     * @param maxVertices     maximum number of vertices in a chunk.
     * @param allowDuplicates true to allow duplicate vertices in a chunk.
     * @param splitByName     true to split chunks by name.
     * @param linesAndPoints  true to read lines and points.
     * @return list of the chunks read.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> readChunks(final File file, final int maxVertices, final boolean allowDuplicates,
                                              final boolean splitByName, final boolean linesAndPoints)
            throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new OBJReader(file, maxVertices, allowDuplicates)) {
            reader.setSplitByNameEnabled(splitByName);
            reader.setLinesAndPointsEnabled(linesAndPoints);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Expands the data of all chunks, so that all values (coordinates, texture coordinates and normals when
     * available) of each index are listed in index order.
     *
     * @param chunks chunks to be expanded.
     * @return expanded values.
     */
    private static List<Float> expandedData(final List<DataChunk> chunks) {
        final var result = new ArrayList<Float>();
        for (final var chunk : chunks) {
            for (final var index : chunk.getIndicesData()) {
                append(result, chunk.getVerticesCoordinatesData(), index, COORDS_PER_VERTEX);
                if (chunk.isTextureCoordinatesDataAvailable()) {
                    append(result, chunk.getTextureCoordinatesData(), index, TEXTURE_COORDS_PER_VERTEX);
                }
                if (chunk.isNormalsDataAvailable()) {
                    append(result, chunk.getNormalsData(), index, COORDS_PER_VERTEX);
                }
            }
        }
        return result;
    }

    /**
     * Appends the values of a vertex to a list.
     *
     * @param result list to append to.
     * @param data   array of values of all the vertices.
     * @param index  index of the vertex.
     * @param size   number of values per vertex.
     */
    private static void append(final List<Float> result, final float[] data, final int index, final int size) {
        for (var i = 0; i < size; i++) {
            result.add(data[index * size + i]);
        }
    }

    /**
     * Writes an OBJ file with provided lines into the temporary directory.
     *
     * @param lines lines of the file.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeObj(final String... lines) throws IOException {
        final var path = tempDir.resolve("fixture" + (counter++) + ".obj");
        Files.writeString(path, lines.length == 0 ? "" : String.join("\n", lines) + "\n");
        return path.toFile();
    }

    /**
     * Writes an OBJ file of a triangle strip with random vertices (seeded with {@link #SEED}). Face {@code i} uses
     * vertices {@code i}, {@code i + 1} and {@code i + 2}, so no vertex is repeated within a chunk when duplicates are
     * not allowed. When a material library is given, the first half of the faces uses {@code red} and the second half
     * uses {@code blue}.
     *
     * @param vertices number of vertices.
     * @param mtl      material library or null for none.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeGeneratedStrip(final int vertices, final Path mtl) throws IOException {
        final var random = new Random(SEED);
        final var builder = new StringBuilder();
        if (mtl != null) {
            builder.append("mtllib ").append(mtl.toAbsolutePath()).append('\n');
        }
        for (var i = 0; i < vertices; i++) {
            builder.append("v ")
                    .append(random.nextFloat() * GENERATED_COORDINATE_RANGE).append(' ')
                    .append(random.nextFloat() * GENERATED_COORDINATE_RANGE).append(' ')
                    .append(random.nextFloat() * GENERATED_COORDINATE_RANGE).append('\n');
        }
        final var faces = vertices - 2;
        for (var i = 1; i <= faces; i++) {
            if (mtl != null && i == 1) {
                builder.append("usemtl red\n");
            } else if (mtl != null && i == faces / 2 + 1) {
                builder.append("usemtl blue\n");
            }
            builder.append("f ").append(i).append(' ').append(i + 1).append(' ').append(i + 2).append('\n');
        }
        final var path = tempDir.resolve("fixture" + (counter++) + ".obj");
        Files.writeString(path, builder.toString());
        return path.toFile();
    }

    /**
     * Creates a mock listener that records the notifications it receives and that checks that the reader is locked
     * while notifying. Assertions run inside the callbacks propagate as errors (the reader does not catch them), so
     * a failure fails the test being run. Material readers are provided from the test resources folder, except for
     * files that have no material library, for which no material reader is provided.
     *
     * @return mock listener.
     */
    private OBJReaderListener createListener() {
        final var listener = mock(OBJReaderListener.class);

        doAnswer(invocation -> {
            if (startCounter != 0) {
                startValid = false;
            }
            startCounter++;

            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onReadStart(any());

        doAnswer(invocation -> {
            if (endCounter != 0) {
                endValid = false;
            }
            endCounter++;

            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onReadEnd(any());

        doAnswer(invocation -> {
            final var progress = invocation.<Float>getArgument(1);
            if (progress < 0.0 || progress > 1.0) {
                progressValid = false;
            }
            if (progress < previousProgress) {
                progressValid = false;
            }
            previousProgress = progress;

            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onReadProgressChange(any(), anyFloat());

        doAnswer(invocation -> {
            final var path = invocation.<String>getArgument(1);
            final var origF = new File(path);
            final var f = new File(TestFiles.get("obj"), origF.getName());
            // we don't have mtl file for pitcher or camera
            final var hasToFail = path.contains("pitcher") || path.contains("Camara fotos");
            try {
                final var materialReader = new OBJMaterialReader(f);
                if (hasToFail) {
                    fail("IOException was expected but not thrown");
                }
                return materialReader;
            } catch (final IOException e) {
                if (!hasToFail) {
                    fail("No IOException exception was expected");
                }
                return null;
            }
        }).when(listener).onMaterialReaderRequested(any(), anyString());

        return listener;
    }

    /**
     * Checks that provided reader is locked, so that no setter nor read can be called while it is notifying.
     *
     * @param reader reader to be checked.
     */
    private static void checkLocked(final OBJReader reader) {
        assertTrue(reader.isLocked());
        assertThrows(LockedException.class, () -> reader.setListener(null));
        assertThrows(LockedException.class, reader::read);
        assertThrows(LockedException.class, () -> reader.setMaxVerticesInChunk(1));
        assertThrows(LockedException.class, () -> reader.setAllowDuplicateVerticesInChunk(true));
        assertThrows(LockedException.class, () -> reader.setMaxStreamPositions(1));
        assertThrows(LockedException.class, () -> reader.setTriangulationEnabled(false));
        assertThrows(LockedException.class,
                () -> reader.setTriangulatorMethod(TriangulatorMethod.CONSTRAINED_DELAUNAY_TRIANGULATOR));
        assertThrows(LockedException.class, () -> reader.setContinueIfTriangulationError(false));
    }

    /**
     * Checks that notifications received since the last reset are consistent (start and end notified at most
     * once, progress within range and non-decreasing), and resets the recorded notifications.
     */
    private void assertListenerNotifiedConsistently() {
        assertTrue(endValid);
        assertTrue(progressValid);
        assertTrue(startValid);

        startValid = true;
        endValid = true;
        progressValid = true;
        startCounter = 0;
        endCounter = 0;
        previousProgress = 0.0f;
    }
}
