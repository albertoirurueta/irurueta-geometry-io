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

import com.irurueta.geometry.Triangulator3D;
import com.irurueta.geometry.TriangulatorMethod;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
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
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeast;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link PLYReader}.
 */
class PLYReaderTest {

    /**
     * Path of a binary PLY file used in tests.
     */
    private static final String BOOKS_BINARY_PATH = "ply/booksBinary.ply";

    /**
     * Path of a file that does not exist.
     */
    private static final String NON_EXISTING_PATH = "./non-existing";

    /**
     * Expected default size limit to keep files in memory.
     */
    private static final long EXPECTED_FILE_SIZE_LIMIT = Long.MAX_VALUE;

    /**
     * Expected size of the buffer used by the reader.
     */
    private static final int EXPECTED_BUFFER_SIZE = 8;

    /**
     * Expected default maximum number of vertices in a chunk.
     */
    private static final int EXPECTED_DEFAULT_MAX_VERTICES = 0xffff;

    /**
     * Expected default maximum number of stream positions.
     */
    private static final long EXPECTED_DEFAULT_MAX_STREAM_POSITIONS = 1000000L;

    /**
     * Expected progress delta.
     */
    private static final float EXPECTED_PROGRESS_DELTA = 0.01f;

    /**
     * Maximum number of vertices in a chunk used to configure readers.
     */
    private static final int MAX_VERTICES_IN_CHUNK = 21423;

    /**
     * Maximum number of stream positions used to configure readers.
     */
    private static final long MAX_STREAM_POSITIONS = 500L;

    /**
     * Maximum number of vertices in a chunk used to iterate over a real file.
     */
    private static final int MAX_VERTICES_IN_ITERATED_CHUNK = 500;

    /**
     * Maximum number of vertices in a chunk used to test setters.
     */
    private static final int NEW_MAX_VERTICES_IN_CHUNK = 521351;

    /**
     * Maximum number of stream positions used to test setters.
     */
    private static final long NEW_MAX_STREAM_POSITIONS = 400L;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDINATES_PER_VERTEX = 3;

    /**
     * Number of bytes taken by the coordinates of the three vertices used in crafted files.
     */
    private static final int THREE_VERTICES_BYTES = 36;

    /**
     * Number of bytes of a truncated body.
     */
    private static final int TRUNCATED_BODY_BYTES = 12;

    /**
     * Number of vertices of a face used in crafted files.
     */
    private static final int FACE_VERTICES = 3;

    /**
     * Number of floating point values of the vertices used in the binary file starting with a line feed byte.
     */
    private static final int VERTEX_VALUES = 9;

    /**
     * Bits of a floating point value whose bytes are all line feeds.
     */
    private static final int LINE_FEED_FLOAT_BITS = 0x0a0a0a0a;

    /**
     * Header terminator.
     */
    private static final String END_HEADER = "end_header\n";

    /**
     * Number of vertices of a large generated mesh, over the default limit of a chunk.
     */
    private static final int GENERATED_VERTICES = 70000;

    /**
     * Number of vertices of a small generated mesh.
     */
    private static final int SMALL_MESH_VERTICES = 10;

    /**
     * Header of a generated binary PLY without faces (a point cloud).
     */
    private static final String POINT_CLOUD_HEADER_FORMAT = "ply\nformat binary_little_endian 1.0\n"
            + "element vertex %d\nproperty float x\nproperty float y\nproperty float z\nend_header\n";

    /**
     * Header of a generated binary PLY with triangles.
     */
    private static final String MESH_HEADER_FORMAT = "ply\nformat binary_little_endian 1.0\n"
            + "element vertex %d\nproperty float x\nproperty float y\nproperty float z\n"
            + "element face %d\nproperty list uchar int vertex_indices\nend_header\n";

    /**
     * Bytes of a generated face (length, 3 indices).
     */
    private static final int FACE_BYTES = 1 + 3 * Integer.BYTES;

    /**
     * Default maximum number of vertices in a chunk.
     */
    private static final int DEFAULT_MAX_VERTICES = PLYReader.DEFAULT_MAX_VERTICES_IN_CHUNK;

    /**
     * Default value of allowing duplicate vertices in a chunk.
     */
    private static final boolean DEFAULT_ALLOW_DUPLICATES = PLYReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;

    /**
     * Default maximum number of stream positions.
     */
    private static final long DEFAULT_STREAMS = PLYReader.DEFAULT_MAX_STREAM_POSITIONS;

    /**
     * Names of the extra vertex properties used in tests.
     */
    private static final String[] EXTRA_NAMES = {"confidence", "intensity"};

    /**
     * Names of the extra vertex properties of a Gaussian splat file.
     */
    private static final String[] SPLAT_NAMES = {"f_dc_0", "f_dc_1", "f_dc_2", "opacity", "scale_0", "scale_1",
            "scale_2", "rot_0", "rot_1", "rot_2", "rot_3"};

    /**
     * Value of the first extra vertex property of the first vertex of generated files.
     */
    private static final float FIRST_EXTRA_VALUE = 7.0f;

    /**
     * Increment of the extra vertex values from a vertex to the next.
     */
    private static final float EXTRA_VALUE_STEP = PLYTestFileBuilder.EXTRA_VALUE_STEP;

    /**
     * Number of vertices of generated files.
     */
    private static final int EXTRA_TEST_VERTICES = 5;

    /**
     * Number of color components of the files that also have extra properties.
     */
    private static final int RGBA_TEST_COMPONENTS = 4;

    /**
     * Maximum number of vertices in a chunk that holds two chunks of the edges of a ring of five vertices.
     */
    private static final int EDGE_CHUNK_VERTICES = 4;

    /**
     * Header start of ASCII files with five vertices (x, y, z and an extra attribute) and one triangle.
     */
    private static final String EDGE_FILE_START = "ply\nformat ascii 1.0\nelement vertex 5\n"
            + "property float x\nproperty float y\nproperty float z\nproperty float conf\n"
            + "element face 1\nproperty list uchar int vertex_indices\n";

    /**
     * Vertices of the ASCII files with edges: vertex i is at (i, 0, 0) and has the attribute 10 * i.
     */
    private static final String EDGE_FILE_VERTICES = "0 0 0 0\n1 0 0 10\n2 0 0 20\n3 0 0 30\n4 0 0 40\n";

    /**
     * Number of vertices of a chunk of the quad of the face color files when its two triangles share vertices.
     */
    private static final int QUAD_SHARED_VERTICES = 4;

    /**
     * Number of vertices of a chunk of the quad of the face color files when its two triangles do not share vertices.
     */
    private static final int QUAD_SPLIT_VERTICES = 6;

    /**
     * Maximum number of vertices in a chunk that cannot hold the two triangles of the quad of the face color files.
     */
    private static final int QUAD_LIMITED_CHUNK_VERTICES = 3;

    /**
     * Number of vertices of the first chunk of the quad when the limit is {@link #QUAD_LIMITED_CHUNK_VERTICES}.
     */
    private static final int QUAD_LIMITED_FIRST_VERTICES = 3;

    /**
     * Number of color components of the face color files when faces have red, green and blue.
     */
    private static final int FACE_RGB_COMPONENTS = 3;

    /**
     * Header and vertices of the ASCII files with a quad made of two triangles (0, 1, 2) and (0, 2, 3), up to the
     * properties of vertices that follow the coordinates.
     */
    private static final String QUAD_START = "ply\nformat ascii 1.0\nelement vertex 4\n"
            + "property float x\nproperty float y\nproperty float z\n";

    /**
     * Coordinates of the vertices of the quad: (0, 0, 0), (1, 0, 0), (1, 1, 0) and (0, 1, 0).
     */
    private static final String[] QUAD_COORDINATES = {"0 0 0", "1 0 0", "1 1 0", "0 1 0"};

    /**
     * Coordinates of the vertices of the quad of the chunks that repeat the shared vertices.
     */
    private static final float[] QUAD_SPLIT_COORDINATES = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Number of different property names of the file with repeated names.
     */
    private static final int REPEATED_FILE_ATTRIBUTES = 3;

    /**
     * Maximum number of vertices in a chunk that is large enough to hold generated files in one chunk.
     */
    private static final int LARGE_CHUNK_VERTICES = 100;

    /**
     * Number of vertices in a chunk used to split generated files.
     */
    private static final int SMALL_CHUNK_VERTICES = 3;

    /**
     * Coordinates of the vertices of generated files.
     */
    private static final float[][] GENERATED_COORDINATES = {
            {0, 0, 0}, {10, 0, 0}, {10, 10, 0}, {0, 10, 0}, {5, 5, 10}};

    /**
     * Number of vertices of a huge concave face.
     */
    private static final int HUGE_FACE_VERTICES = 100_000;

    /**
     * Maximum time in seconds to read a file with a huge concave face. Ear clipping would need days.
     */
    private static final int HUGE_FACE_SECONDS = 30;

    /**
     * Existing file used in tests.
     */
    private static final File BOOKS_BINARY = TestFiles.get(BOOKS_BINARY_PATH);

    /**
     * Maximum number of vertices of a chunk that holds two triangles sharing two vertices, but not a third one.
     */
    private static final int TWO_TRIANGLES_CHUNK_VERTICES = 6;

    /**
     * Header and vertices of an ASCII mesh of five vertices and three faces.
     */
    private static final String FAN_START = "ply\nformat ascii 1.0\nelement vertex 5\nproperty float x\n"
            + "property float y\nproperty float z\nelement face 3\n"
            + "property list uchar int vertex_indices\nend_header\n0 0 0\n1 0 0\n1 1 0\n0 1 0\n-1 1 0\n";

    /**
     * Coordinates of the vertices of the first chunk of the fan mesh.
     */
    private static final float[] FAN_FIRST_CHUNK_COORDINATES = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Coordinates of the vertices of the second chunk of the fan mesh.
     */
    private static final float[] FAN_SECOND_CHUNK_COORDINATES = {0, 0, 0, 0, 1, 0, -1, 1, 0};

    /**
     * Indices of the first chunk of the fan mesh.
     */
    private static final int[] FAN_FIRST_CHUNK_INDICES = {0, 1, 2, 0, 2, 3};

    /**
     * Indices of the second chunk of the fan mesh.
     */
    private static final int[] FAN_SECOND_CHUNK_INDICES = {0, 1, 2};

    /**
     * Coordinates of the corners of the triangle located before the polygon of the mixed mesh.
     */
    private static final float[] MIXED_FIRST_TRIANGLE = {0, 0, 0, 1, 0, 0, 1, 1, 0};

    /**
     * Coordinates of the corners of the triangle located after the polygon of the mixed mesh.
     */
    private static final float[] MIXED_LAST_TRIANGLE = {1, 1, 0, 0, 1, 0, -1, 1, 0};

    /**
     * Number of indices of the mixed mesh: two triangles and a quad split in two.
     */
    private static final int MIXED_INDICES = 12;

    /**
     * Number of different vertices of the mixed mesh.
     */
    private static final int MIXED_VERTICES = 5;

    /**
     * Checks that the file used in tests exists.
     */
    @BeforeAll
    static void setUpClass() {
        assertTrue(BOOKS_BINARY.exists());
        assertTrue(BOOKS_BINARY.isFile());
    }

    /**
     * Checks the values of the constants exposed by the reader.
     */
    @Test
    void constants_whenAccessed_haveExpectedValues() {
        assertAll(
                () -> assertEquals(EXPECTED_FILE_SIZE_LIMIT, GeometryReader.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY),
                () -> assertEquals(EXPECTED_BUFFER_SIZE, PLYReader.BUFFER_SIZE),
                () -> assertEquals(EXPECTED_DEFAULT_MAX_VERTICES, PLYReader.DEFAULT_MAX_VERTICES_IN_CHUNK),
                () -> assertEquals(1, PLYReader.MIN_MAX_VERTICES_IN_CHUNK),
                () -> assertFalse(PLYReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK),
                () -> assertEquals(EXPECTED_DEFAULT_MAX_STREAM_POSITIONS, PLYReader.DEFAULT_MAX_STREAM_POSITIONS),
                () -> assertEquals(1, PLYReader.MIN_STREAM_POSITIONS),
                () -> assertEquals(EXPECTED_PROGRESS_DELTA, PLYReader.PROGRESS_DELTA, 0.0f));
    }

    /**
     * Checks that every constructor stores the provided limits (or the default ones when not provided).
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_setsLimits(final ConstructorCase constructor) throws IOException {
        try (final var reader = constructor.factory().create(BOOKS_BINARY, mock(GeometryReaderListener.class))) {
            assertEquals(constructor.maxVertices(), reader.getMaxVerticesInChunk());
            assertEquals(constructor.allowDuplicates(), reader.areDuplicateVerticesInChunkAllowed());
            assertEquals(constructor.maxStreamPositions(), reader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that a reader is ready only when constructed with a file.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_isReadyOnlyWithFile(final ConstructorCase constructor) throws IOException {
        try (final var reader = constructor.factory().create(BOOKS_BINARY, mock(GeometryReaderListener.class))) {
            assertEquals(constructor.hasFile(), reader.isReady());
        }
    }

    /**
     * Checks that a new reader provides the PLY mesh format and is not locked.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_usesPlyFormatAndIsNotLocked(final ConstructorCase constructor)
            throws IOException {
        try (final var reader = constructor.factory().create(BOOKS_BINARY, mock(GeometryReaderListener.class))) {
            assertEquals(GeometryFormat.PLY, reader.getGeometryFormat());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a new reader only has a listener when constructed with one.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_setsListenerOnlyWhenProvided(final ConstructorCase constructor)
            throws IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = constructor.factory().create(BOOKS_BINARY, listener)) {
            if (constructor.hasListener()) {
                assertEquals(listener, reader.getListener());
            } else {
                assertNull(reader.getListener());
            }
        }
    }

    /**
     * Checks that validating a reader constructed without a file fails.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructorsWithoutFile")
    void isValidFile_whenConstructedWithoutFile_throwsIOException(final ConstructorCase constructor)
            throws IOException {
        try (final var reader = constructor.factory().create(null, mock(GeometryReaderListener.class))) {
            assertThrows(IOException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that reading a reader constructed without a file fails.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructorsWithoutFile")
    void read_whenConstructedWithoutFile_throwsNotReadyException(final ConstructorCase constructor)
            throws IOException {
        try (final var reader = constructor.factory().create(null, mock(GeometryReaderListener.class))) {
            assertThrows(NotReadyException.class, reader::read);
        }
    }

    /**
     * Checks that constructors reject invalid limits.
     *
     * @param call constructor call with an invalid limit.
     */
    @ParameterizedTest
    @MethodSource("invalidLimitConstructors")
    void constructor_whenLimitIsInvalid_throwsIllegalArgumentException(final ConstructorCall call) {
        final var listener = mock(GeometryReaderListener.class);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> call.factory().create(BOOKS_BINARY, listener));
    }

    /**
     * Checks that constructors fail when the file does not exist.
     *
     * @param call constructor call receiving a file.
     */
    @ParameterizedTest
    @MethodSource("fileConstructors")
    void constructor_whenFileDoesNotExist_throwsIOException(final ConstructorCall call) {
        final var listener = mock(GeometryReaderListener.class);
        final var missing = new File(NON_EXISTING_PATH);
        assertFalse(missing.exists());

        //noinspection resource
        assertThrows(IOException.class, () -> call.factory().create(missing, listener));
    }

    /**
     * Checks that a new reader has no file.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void hasFile_whenNoFileIsSet_returnsFalse() throws IOException {
        try (final var reader = new PLYReader()) {
            assertFalse(reader.hasFile());
        }
    }

    /**
     * Checks that a new reader is not ready.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void isReady_whenNoFileIsSet_returnsFalse() throws IOException {
        try (final var reader = new PLYReader()) {
            assertFalse(reader.isReady());
        }
    }

    /**
     * Checks that a reader has a file once it is set.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void hasFile_whenFileIsSet_returnsTrue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setFile(BOOKS_BINARY);

            assertTrue(reader.hasFile());
        }
    }

    /**
     * Checks that a reader is ready once a file is set.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void isReady_whenFileIsSet_returnsTrue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setFile(BOOKS_BINARY);

            assertTrue(reader.isReady());
        }
    }

    /**
     * Checks that a new reader has no listener.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getListener_whenNoListenerIsSet_returnsNull() throws IOException {
        try (final var reader = new PLYReader()) {
            assertNull(reader.getListener());
        }
    }

    /**
     * Checks that the listener that has been set is returned.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void getListener_whenListenerIsSet_returnsListener() throws LockedException, IOException {
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new PLYReader()) {
            reader.setListener(listener);

            assertEquals(listener, reader.getListener());
        }
    }

    /**
     * Checks that the default maximum number of vertices in a chunk is used by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getMaxVerticesInChunk_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var reader = new PLYReader()) {
            assertEquals(OBJReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a new maximum number of vertices in a chunk is stored.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenValid_updatesValue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setMaxVerticesInChunk(NEW_MAX_VERTICES_IN_CHUNK);

            assertEquals(NEW_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that an invalid maximum number of vertices in a chunk is rejected.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenZero_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new PLYReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setMaxVerticesInChunk(0));
        }
    }

    /**
     * Checks that duplicate vertices are not allowed by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void areDuplicateVerticesInChunkAllowed_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var reader = new PLYReader()) {
            assertEquals(PLYReader.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    reader.areDuplicateVerticesInChunkAllowed());
        }
    }

    /**
     * Checks that allowing duplicate vertices is stored.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setAllowDuplicateVerticesInChunk_whenTrue_updatesValue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setAllowDuplicateVerticesInChunk(true);

            assertTrue(reader.areDuplicateVerticesInChunkAllowed());
        }
    }

    /**
     * Checks that the default maximum number of stream positions is used by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getMaxStreamPositions_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var reader = new PLYReader()) {
            assertEquals(PLYReader.DEFAULT_MAX_STREAM_POSITIONS, reader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that a new maximum number of stream positions is stored.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setMaxStreamPositions_whenValid_updatesValue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setMaxStreamPositions(NEW_MAX_STREAM_POSITIONS);

            assertEquals(NEW_MAX_STREAM_POSITIONS, reader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that an invalid maximum number of stream positions is rejected.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void setMaxStreamPositions_whenZero_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new PLYReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setMaxStreamPositions(0));
        }
    }

    /**
     * Checks that triangulation constants have the expected values.
     */
    @Test
    void constants_whenAccessed_haveExpectedTriangulationValues() {
        assertAll(
                () -> assertTrue(PLYReader.DEFAULT_TRIANGULATION_ENABLED),
                () -> assertEquals(Triangulator3D.DEFAULT_TRIANGULATOR_METHOD, PLYReader.DEFAULT_TRIANGULATOR_METHOD),
                () -> assertTrue(PLYReader.DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR));
    }

    /**
     * Checks that a new reader uses the default triangulation options and has no skipped faces.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void constructor_whenCreated_usesDefaultTriangulationOptions() throws IOException {
        try (final var reader = new PLYReader()) {
            assertAll(
                    () -> assertEquals(PLYReader.DEFAULT_TRIANGULATION_ENABLED, reader.isTriangulationEnabled()),
                    () -> assertEquals(PLYReader.DEFAULT_TRIANGULATOR_METHOD, reader.getTriangulatorMethod()),
                    () -> assertEquals(PLYReader.DEFAULT_CONTINUE_IF_TRIANGULATION_ERROR,
                            reader.isContinueIfTriangulationError()),
                    () -> assertEquals(0L, reader.getSkippedFaces()));
        }
    }

    /**
     * Checks that disabling triangulation is stored.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setTriangulationEnabled_whenFalse_updatesValue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setTriangulationEnabled(false);

            assertFalse(reader.isTriangulationEnabled());
        }
    }

    /**
     * Checks that every triangulator method is stored.
     *
     * @param method triangulator method.
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void setTriangulatorMethod_whenValid_updatesValue(final TriangulatorMethod method)
            throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setTriangulatorMethod(method);

            assertEquals(method, reader.getTriangulatorMethod());
        }
    }

    /**
     * Checks that a null triangulator method is rejected.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void setTriangulatorMethod_whenNull_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new PLYReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setTriangulatorMethod(null));
        }
    }

    /**
     * Checks that disabling continuing after a triangulation error is stored.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setContinueIfTriangulationError_whenFalse_updatesValue() throws LockedException, IOException {
        try (final var reader = new PLYReader()) {
            reader.setContinueIfTriangulationError(false);

            assertFalse(reader.isContinueIfTriangulationError());
        }
    }

    /**
     * Checks that triangulation options cannot be changed while reading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setTriangulationOptions_whenReading_throwLockedException() throws Exception {
        try (final var reader = new PLYReader(BOOKS_BINARY)) {
            reader.read();

            assertTrue(reader.isLocked());
            assertAll(
                    () -> assertThrows(LockedException.class, () -> reader.setTriangulationEnabled(false)),
                    () -> assertThrows(LockedException.class,
                            () -> reader.setTriangulatorMethod(TriangulatorMethod.DELAUNAY_TRIANGULATOR)),
                    () -> assertThrows(LockedException.class, () -> reader.setContinueIfTriangulationError(false)));
        }
    }

    /**
     * Checks that a valid binary file is reported as valid.
     *
     * @throws LockedException if the reader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void isValidFile_whenBinaryFile_returnsTrue() throws LockedException, IOException {
        try (final var reader = new PLYReader(BOOKS_BINARY)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that chunks of a real file are consistent.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryFile_returnsConsistentChunks() throws Exception {
        try (final var reader = new PLYReader(BOOKS_BINARY, MAX_VERTICES_IN_ITERATED_CHUNK, false)) {
            final var it = reader.read();

            // check correctness of chunks
            while (it.hasNext()) {
                final var chunk = it.next();

                final var vertices = chunk.getVerticesCoordinatesData();
                final var texture = chunk.getTextureCoordinatesData();
                final var colors = chunk.getColorData();
                final var normals = chunk.getNormalsData();
                final var indices = chunk.getIndicesData();

                assertEquals(vertices.length, normals.length);
                assertNull(texture);
                assertNotNull(colors);

                final var nVerticesInChunk = vertices.length / COORDINATES_PER_VERTEX;

                for (final var index : indices) {
                    assertTrue(index < nVerticesInChunk);
                }

                // check bounding box values
                assertTrue(chunk.getMinX() <= chunk.getMaxX());
                assertTrue(chunk.getMinY() <= chunk.getMaxY());
                assertTrue(chunk.getMinZ() <= chunk.getMaxZ());
            }

            if (it.hasNext()) {
                fail("Wrong number of chunks in PLY");
            }
        }
    }

    /**
     * Checks that the listener is notified once when reading starts and once when it ends, while the reader is
     * locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenListenerIsSet_notifiesStartAndEndOnce() throws Exception {
        final var listener = createLockCheckingListener();

        try (final var reader = new PLYReader(BOOKS_BINARY, MAX_VERTICES_IN_ITERATED_CHUNK, false)) {
            reader.setListener(listener);

            final var it = reader.read();
            verify(listener, times(1)).onReadStart(reader);

            while (it.hasNext()) {
                it.next();
            }

            verify(listener, times(1)).onReadStart(reader);
            verify(listener, times(1)).onReadEnd(reader);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that the progress reported to the listener is within range and never decreases.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenListenerIsSet_notifiesValidProgress() throws Exception {
        final var listener = createLockCheckingListener();

        try (final var reader = new PLYReader(BOOKS_BINARY, MAX_VERTICES_IN_ITERATED_CHUNK, false)) {
            reader.setListener(listener);

            final var it = reader.read();
            while (it.hasNext()) {
                it.next();
            }

            final var captor = ArgumentCaptor.forClass(Float.class);
            verify(listener, atLeast(1)).onReadProgressChange(any(), captor.capture());

            var previous = 0.0f;
            for (final var progress : captor.getAllValues()) {
                assertTrue(progress >= 0.0f && progress <= 1.0f);
                assertTrue(progress >= previous);
                previous = progress;
            }
        }
    }

    /**
     * Checks that a concave face with {@link #HUGE_FACE_VERTICES} vertices is read in a short time.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenHugeConcaveFace_readsQuickly(@TempDir final Path dir) throws Exception {
        final var text = new StringBuilder("ply\nformat ascii 1.0\nelement vertex ").append(HUGE_FACE_VERTICES)
                .append("\nproperty float x\nproperty float y\nproperty float z\nelement face 1\n")
                .append("property list int int vertex_indices\nend_header\n");
        final var face = new StringBuilder().append(HUGE_FACE_VERTICES);
        for (var i = 0; i < HUGE_FACE_VERTICES; i++) {
            final var angle = 2.0 * Math.PI * i / HUGE_FACE_VERTICES;
            final var radius = 1.0 + i % 2;
            text.append(radius * Math.cos(angle)).append(' ').append(radius * Math.sin(angle)).append(" 0\n");
            face.append(' ').append(i);
        }
        final var file = PLYTestFileBuilder.writeText(dir, "huge-face.ply", text.append(face).append('\n').toString());

        final var chunks = assertTimeoutPreemptively(Duration.ofSeconds(HUGE_FACE_SECONDS),
                () -> readChunks(file, GeometryReader.UNLIMITED_VERTICES));

        assertEquals(1, chunks.size());
        assertEquals((HUGE_FACE_VERTICES - 2) * FACE_VERTICES, chunks.getFirst().getIndicesData().length);
        assertEquals(HUGE_FACE_VERTICES * COORDINATES_PER_VERTEX,
                chunks.getFirst().getVerticesCoordinatesData().length);
    }

    /**
     * Checks that generated files with header comments are valid and readable in every storage mode.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void isValidFile_whenGeneratedFile_returnsTrue(final String format, @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).comment("first comment").comment("second").write(dir,
                "valid.ply");

        try (final var reader = new PLYReader(file)) {
            assertTrue(reader.isValidFile());
            assertFalse(reader.isLocked());
            assertNotNull(reader.read());
        }
    }

    /**
     * Checks that every invalid header is reported as an invalid file.
     *
     * @param name   test case name.
     * @param header invalid header contents.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidHeaders")
    void isValidFile_whenHeaderIsInvalid_returnsFalse(final String name, final String header,
                                                      @TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "invalid.ply", header);

        try (final var reader = new PLYReader(file)) {
            assertFalse(reader.isValidFile());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that reading a file with invalid header fails.
     *
     * @param name   test case name.
     * @param header invalid header contents.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("invalidHeaders")
    void read_whenHeaderIsInvalid_throwsGeometryDataException(final String name, final String header,
                                                        @TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "invalid.ply", header);

        try (final var reader = new PLYReader(file)) {
            assertThrows(GeometryDataException.class, reader::read);
        }
    }

    /**
     * Checks that a non numeric number of element instances raises an I/O error.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenElementCountIsNotANumber_throwsIOException(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "count.ply",
                "ply\nformat ascii 1.0\nelement vertex many\nend_header\n");

        try (final var reader = new PLYReader(file)) {
            assertThrows(IOException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that a header can have extra blank spaces and that data type aliases are accepted.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void isValidFile_whenHeaderHasExtraSpaces_returnsTrue(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "spaces.ply",
                "ply\nformat   ascii   1.0\ncomment   hello\nelement  vertex  1\nproperty  float  x\n"
                        + "property list  uchar  int8  l\nend_header\n");

        try (final var reader = new PLYReader(file)) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that headers truncated at the end of the stream are rejected with a geometry data exception.
     *
     * @param header truncated header.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "ply\nformat ascii 1.0\ncomment hello\n",
            "ply\nformat ascii 1.0\nelement",
            "ply\nformat ascii 1.0\nelement vertex 1\nproperty",
            "ply\nformat ascii 1.0\nelement vertex 1\nproperty float x\n",
            "ply\nformat ascii 1.0\n",
            "ply\nformat ascii 1.0\nobj_info x\n"})
    void read_whenHeaderIsTruncated_throwsGeometryDataException(final String header, @TempDir final Path dir)
            throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "truncated.ply", header);

        try (final var reader = new PLYReader(file)) {
            assertFalse(reader.isValidFile());
        }
        try (final var reader = new PLYReader(file)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that negative element counts are rejected.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenElementCountIsNegative_throwsGeometryDataException(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "negative.ply",
                "ply\nformat ascii 1.0\nelement vertex -5\nproperty float x\nproperty float y\n"
                        + "property float z\nend_header\n");

        try (final var reader = new PLYReader(file)) {
            assertFalse(reader.isValidFile());
        }
        try (final var reader = new PLYReader(file)) {
            assertThrows(GeometryDataException.class, () -> consume(reader));
        }
    }

    /**
     * Checks that crafted files only fail with geometry data exceptions when being read.
     *
     * @param name  test case name.
     * @param bytes file content.
     * @param dir   temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("hostileFiles")
    void read_whenFileIsHostile_throwsGeometryDataException(final String name, final byte[] bytes,
                                                      @TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeBytes(dir, "hostile.ply", bytes);

        try (final var reader = new PLYReader(file)) {
            // only checked exceptions are allowed to be thrown (never runtime ones)
            final var ex = assertThrows(Exception.class, () -> consume(reader));
            assertTrue(ex instanceof GeometryDataException || ex instanceof IOException, ex.toString());
        }
    }

    /**
     * Checks that an ASCII file whose body ends before all declared values are
     * read is reported as a corrupted file (GeometryDataException) and that the
     * reader is unlocked afterwards.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenAsciiBodyIsTruncated_throwsGeometryDataExceptionAndUnlocks(@TempDir final Path dir)
            throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "truncatedbody.ply",
                "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\n"
                        + "property float z\nelement face 1\nproperty list uchar int vertex_indices\n"
                        + "end_header\n0 0 0\n1 0 0\n0 1 0\n3 0 1 x\n");

        try (final var reader = new PLYReader(file)) {
            assertThrows(GeometryDataException.class, () -> {
                final var it = reader.read();
                while (it.hasNext()) {
                    it.next();
                }
            });
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that files whose header ends lines with CRLF provide the same data as the ones using LF, for all storage
     * modes and with both file accesses.
     *
     * @param format storage mode.
     * @param dir    temporary directory.
     * @throws Exception if an error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void read_whenCrlfLineTerminators_returnsSameDataAsLf(final String format, @TempDir final Path dir)
            throws Exception {
        final var lfFile = new PLYTestFileBuilder(format).comment("a comment").write(dir, "lf.ply");
        final var content = new String(Files.readAllBytes(lfFile.toPath()), StandardCharsets.ISO_8859_1);
        final var bodyStart = content.indexOf(END_HEADER) + END_HEADER.length();
        final var body = content.substring(bodyStart);
        final var crlfContent = content.substring(0, bodyStart).replace("\n", "\r\n")
                + (PLYTestFileBuilder.ASCII.equals(format) ? body.replace("\n", "\r\n") : body);
        final var crlfFile = PLYTestFileBuilder.writeBytes(dir, "crlf.ply",
                crlfContent.getBytes(StandardCharsets.ISO_8859_1));

        // the first limit keeps the file in memory (mapped file access), the second one streams it
        for (final var limit : new long[]{Long.MAX_VALUE, 0L}) {
            assertSameFirstChunk(lfFile, crlfFile, limit);
        }
    }

    /**
     * Checks that binary data starting with a line feed byte right after a header using LF is not skipped.
     *
     * @param dir temporary directory.
     * @throws Exception if an error occurs.
     */
    @Test
    void read_whenBinaryDataStartsWithLineFeedByte_keepsIt(@TempDir final Path dir) throws Exception {
        final var header = "ply\nformat binary_big_endian 1.0\nelement vertex 3\nproperty float x\nproperty float y\n"
                + "property float z\nelement face 1\nproperty list uchar int vertex_indices\n" + END_HEADER;
        final var first = Float.intBitsToFloat(LINE_FEED_FLOAT_BITS);
        final var buffer = ByteBuffer.allocate(header.length() + VERTEX_VALUES * Float.BYTES + 1
                + FACE_VERTICES * Integer.BYTES);
        buffer.put(header.getBytes(StandardCharsets.US_ASCII));
        for (final var value : new float[]{first, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f}) {
            buffer.putFloat(value);
        }
        buffer.put((byte) FACE_VERTICES).putInt(0).putInt(1).putInt(2);
        final var file = PLYTestFileBuilder.writeBytes(dir, "linefeed.ply", buffer.array());

        for (final var limit : new long[]{Long.MAX_VALUE, 0L}) {
            assertEquals(first, readFirstChunk(file, limit).getVerticesCoordinatesData()[0], 0.0f);
        }
    }

    /**
     * Checks that a mesh with more vertices than the default limit is read in a single chunk with an unlimited
     * chunk size, having the same geometry as when it is split in chunks.
     *
     * @param limit maximum number of vertices in a chunk.
     * @param dir   temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {GeometryReader.UNLIMITED_VERTICES, GeometryReader.MAX_VERTICES_24_BIT_INDICES})
    void read_whenMeshExceedsDefaultLimit_returnsSingleChunkWithSameGeometry(final int limit,
                                                                           @TempDir final Path dir)
            throws Exception {
        final var file = writeGeneratedMesh(dir, GENERATED_VERTICES, true);

        final var defaultChunks = readChunks(file, DEFAULT_MAX_VERTICES);
        final var chunks = readChunks(file, limit);

        assertTrue(defaultChunks.size() > 1);
        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(GENERATED_VERTICES, chunk.getVerticesCoordinatesData().length / COORDINATES_PER_VERTEX);
        assertArrayEquals(expandTriangles(defaultChunks), expandTriangles(chunks));
    }

    /**
     * Checks that a small mesh is read in a single chunk with exact array sizes when the limit is unlimited.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenSmallMeshAndUnlimitedVertices_returnsTrimmedSingleChunk(@TempDir final Path dir)
            throws Exception {
        final var file = writeGeneratedMesh(dir, SMALL_MESH_VERTICES, true);

        final var chunks = readChunks(file, GeometryReader.UNLIMITED_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(SMALL_MESH_VERTICES * COORDINATES_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        assertEquals((SMALL_MESH_VERTICES - 2) * FACE_VERTICES, chunk.getIndicesData().length);
    }

    /**
     * Checks that a point cloud with more vertices than the default limit is read in a single chunk with an
     * unlimited chunk size, having the same points as when it is split in chunks.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenPointCloudExceedsDefaultLimit_returnsSingleChunkWithSamePoints(@TempDir final Path dir)
            throws Exception {
        final var file = writeGeneratedMesh(dir, GENERATED_VERTICES, false);

        final var defaultChunks = readChunks(file, DEFAULT_MAX_VERTICES);
        final var chunks = readChunks(file, GeometryReader.UNLIMITED_VERTICES);

        assertTrue(defaultChunks.size() > 1);
        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertNull(chunk.getIndicesData());
        assertEquals(GENERATED_VERTICES * COORDINATES_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        final var expected = new float[GENERATED_VERTICES * COORDINATES_PER_VERTEX];
        var pos = 0;
        for (final var defaultChunk : defaultChunks) {
            final var data = defaultChunk.getVerticesCoordinatesData();
            System.arraycopy(data, 0, expected, pos, data.length);
            pos += data.length;
        }
        assertArrayEquals(expected, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks the default value of the setting to read edges and that it can be changed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setEdgesEnabled_whenCalled_changesSetting() throws Exception {
        final var reader = new PLYReader();

        assertFalse(PLYReader.DEFAULT_EDGES_ENABLED);
        assertFalse(reader.isEdgesEnabled());

        reader.setEdgesEnabled(true);

        assertTrue(reader.isEdgesEnabled());
    }

    /**
     * Checks that edges are skipped by default.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesNotEnabled_returnsOnlyTriangles(@TempDir final Path dir) throws Exception {
        final var file = writeEdgeFile(dir, "property int vertex1\nproperty int vertex2\n", "0 1\n1 2\n");

        final var chunks = readChunks(file, LARGE_CHUNK_VERTICES);

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.TRIANGLES, chunks.get(0).getPrimitiveType());
    }

    /**
     * Checks that edges are returned after the faces, in chunks of lines that share vertices and respect the limit
     * of vertices, with the extra attributes of the vertices.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesEnabledAndSeveralChunks_returnsLinesSharingVertices(@TempDir final Path dir)
            throws Exception {
        final var file = writeEdgeFile(dir, "property int vertex1\nproperty int vertex2\n",
                "0 1\n1 2\n2 3\n3 4\n4 0\n");

        try (final var reader = new PLYReader(file, EDGE_CHUNK_VERTICES)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            final var triangles = iterator.next();
            final var first = iterator.next();
            final var second = iterator.next();
            final var third = iterator.next();

            assertFalse(iterator.hasNext());
            assertEquals(PrimitiveType.TRIANGLES, triangles.getPrimitiveType());
            assertEquals(PrimitiveType.LINES, first.getPrimitiveType());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 2, 0, 0}, first.getVerticesCoordinatesData());
            assertArrayEquals(new int[]{0, 1, 1, 2}, first.getIndicesData());
            assertArrayEquals(new float[]{0, 10, 20}, first.getVertexAttribute("conf").getValues());
            assertEquals(PrimitiveType.LINES, second.getPrimitiveType());
            assertArrayEquals(new float[]{2, 0, 0, 3, 0, 0, 4, 0, 0}, second.getVerticesCoordinatesData());
            assertArrayEquals(new int[]{0, 1, 1, 2}, second.getIndicesData());
            assertArrayEquals(new float[]{20, 30, 40}, second.getVertexAttribute("conf").getValues());
            assertEquals(PrimitiveType.LINES, third.getPrimitiveType());
            assertArrayEquals(new float[]{4, 0, 0, 0, 0, 0}, third.getVerticesCoordinatesData());
            assertArrayEquals(new int[]{0, 1}, third.getIndicesData());
            assertNull(third.getMaterial());
        }
    }

    /**
     * Checks that vertices are repeated for each edge when duplicates are allowed, and that properties of edges
     * other than the vertices (including lists) are dropped, whatever their position is.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesHaveOtherPropertiesAndDuplicatesAllowed_dropsThem(@TempDir final Path dir)
            throws Exception {
        final var file = writeEdgeFile(dir, "property uchar red\nproperty list uchar int others\n"
                        + "property double vertex2\nproperty int vertex1\n",
                "9 2 5 6 1 0\n9 0 3 2\n");

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            reader.setAllowDuplicateVerticesInChunk(true);
            final var iterator = reader.read();
            iterator.next();
            final var lines = iterator.next();

            assertFalse(iterator.hasNext());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 2, 0, 0, 3, 0, 0}, lines.getVerticesCoordinatesData());
            assertArrayEquals(new int[]{0, 1, 2, 3}, lines.getIndicesData());
        }
    }

    /**
     * Checks that the progress reaches one only when the last edge has been read.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesEnabled_progressIncludesEdges(@TempDir final Path dir) throws Exception {
        final var file = writeEdgeFile(dir, "property int vertex1\nproperty int vertex2\n", "0 1\n1 2\n");
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = new PLYReader(file, listener)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            iterator.next();

            verify(listener, times(0)).onReadProgressChange(any(), eq(1.0f));

            iterator.next();

            verify(listener, times(1)).onReadProgressChange(any(), eq(1.0f));
        }
    }

    /**
     * Checks that edges of a point cloud follow the points, and that edges are not read for an empty element.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesEnabledInPointCloud_returnsPointsThenLines(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "cloud.ply",
                "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n"
                        + "element edge 1\nproperty int vertex1\nproperty int vertex2\nend_header\n"
                        + "0 0 0\n1 0 0\n2 0 0\n2 0\n");

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            final var points = iterator.next();
            final var lines = iterator.next();

            assertFalse(iterator.hasNext());
            assertEquals(PrimitiveType.POINTS, points.getPrimitiveType());
            assertNull(points.getIndicesData());
            assertEquals(PrimitiveType.LINES, lines.getPrimitiveType());
            assertArrayEquals(new float[]{2, 0, 0, 0, 0, 0}, lines.getVerticesCoordinatesData());
            assertArrayEquals(new int[]{0, 1}, lines.getIndicesData());
        }
    }

    /**
     * Checks that an edge element without instances does not add chunks even if its properties are missing.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesEnabledAndNoEdges_returnsOnlyTriangles(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "empty.ply",
                EDGE_FILE_START + "element edge 0\nproperty int other\nend_header\n" + EDGE_FILE_VERTICES
                        + "3 0 1 2\n");

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            iterator.next();

            assertFalse(iterator.hasNext());
        }
    }

    /**
     * Checks that a file whose edges have no valid vertex properties is rejected, and that the reader is not left
     * locked.
     *
     * @param properties properties of the edge element.
     * @param dir        temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"property int vertex1\nproperty int other\n",
            "property int other\nproperty int vertex2\n",
            "property list uchar int vertex1\nproperty int vertex2\n"})
    void read_whenEdgeVertexPropertyMissing_throwsGeometryDataException(final String properties,
            @TempDir final Path dir)
            throws Exception {
        final var file = writeEdgeFile(dir, properties, "0 1\n");

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);

            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that repeated edge vertex properties are ignored after the first one.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgeVertexPropertiesRepeated_keepsFirstOnes(@TempDir final Path dir) throws Exception {
        final var file = writeEdgeFile(dir, "property int vertex1\nproperty int vertex2\n"
                + "property int vertex1\nproperty int vertex2\n", "0 1 3 4\n");

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            iterator.next();
            final var lines = iterator.next();

            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0}, lines.getVerticesCoordinatesData());
        }
    }

    /**
     * Checks that a limit of vertices in a chunk below 2 is rejected when there are edges.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenEdgesEnabledAndLimitBelowTwo_throwsGeometryDataException(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "limit.ply",
                "ply\nformat ascii 1.0\nelement vertex 2\nproperty float x\nproperty float y\nproperty float z\n"
                        + "element edge 1\nproperty int vertex1\nproperty int vertex2\nend_header\n"
                        + "0 0 0\n1 0 0\n0 1\n");

        try (final var reader = new PLYReader(file, 1)) {
            reader.setEdgesEnabled(true);

            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that edges with indices that are not valid vertices are rejected.
     *
     * @param edges text of the edges.
     * @param dir   temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0 5\n", "-1 2\n", "0 1.5\n", "0 nan\n"})
    void next_whenEdgeIndexIsInvalid_throwsGeometryDataException(final String edges, @TempDir final Path dir)
            throws Exception {
        final var file = writeEdgeFile(dir, "property float vertex1\nproperty float vertex2\n", edges);

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            iterator.next();

            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that a file with less edges than declared is rejected.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenEdgesAreTruncated_throwsGeometryDataException(@TempDir final Path dir) throws Exception {
        final var file = writeEdgeFile(dir, "property int vertex1\nproperty int vertex2\n", "0 1\n1\n", 3);

        try (final var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);

            assertThrows(GeometryDataException.class, () -> {
                final var iterator = reader.read();
                iterator.next();
                iterator.next();
            });
        }
    }

    /**
     * Checks the default value of the setting to read extra vertex attributes and that it can be changed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setExtraAttributesEnabled_whenCalled_changesSetting() throws Exception {
        final var reader = new PLYReader();

        assertTrue(PLYReader.DEFAULT_EXTRA_ATTRIBUTES_ENABLED);
        assertTrue(reader.isExtraAttributesEnabled());

        reader.setExtraAttributesEnabled(false);

        assertFalse(reader.isExtraAttributesEnabled());
    }

    /**
     * Checks that extra vertex scalar properties of every data type become attributes of one component, in
     * every storage mode.
     *
     * @param format storage format name.
     * @param type   data type of the extra properties.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndTypes")
    void read_whenExtraVertexScalars_returnsAttributes(final String format, final String type,
                                                       @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).extraVertexScalars(type, EXTRA_NAMES)
                .varyingExtraVertexValues().write(dir, "extra.ply");

        final var chunks = readChunks(file, LARGE_CHUNK_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertEquals(EXTRA_NAMES.length, chunk.getVertexAttributes().size());
        for (var i = 0; i < EXTRA_NAMES.length; i++) {
            final var attribute = chunk.getVertexAttributes().get(i);
            assertEquals(EXTRA_NAMES[i], attribute.getName());
            assertEquals(1, attribute.getComponents());
            assertEquals(EXTRA_TEST_VERTICES, attribute.getVertexCount());
            for (var v = 0; v < EXTRA_TEST_VERTICES; v++) {
                assertEquals(FIRST_EXTRA_VALUE + i + EXTRA_VALUE_STEP * v, attribute.getValues()[v]);
            }
        }
    }

    /**
     * Checks that extra attributes of a point cloud are read and that the chunk has an explicit points type.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void read_whenPointCloudHasExtraVertexScalars_returnsAttributesAndPointsType(
            final String format, @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).extraVertexScalars("float", EXTRA_NAMES)
                .varyingExtraVertexValues().withoutFaceElement().write(dir, "cloud.ply");

        final var chunks = readChunks(file, LARGE_CHUNK_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertFalse(chunk.isIndicesDataAvailable());
        assertTrue(chunk.isPrimitiveTypeAvailable());
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        for (var i = 0; i < EXTRA_NAMES.length; i++) {
            final var attribute = chunk.getVertexAttribute(EXTRA_NAMES[i]);
            assertNotNull(attribute);
            for (var v = 0; v < EXTRA_TEST_VERTICES; v++) {
                assertEquals(FIRST_EXTRA_VALUE + i + EXTRA_VALUE_STEP * v, attribute.getValues()[v]);
            }
        }
    }

    /**
     * Checks that each vertex shared by several faces is stored once along with its attribute values.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void read_whenVerticesAreSharedByFaces_attributesHaveOneValuePerVertex(
            final String format, @TempDir final Path dir) throws Exception {
        // vertices are first used in the order 4, 0, 3, 1
        final var file = new PLYTestFileBuilder(format).extraVertexScalars("float", EXTRA_NAMES)
                .varyingExtraVertexValues().faces(new int[][]{{4, 0, 3}, {0, 3, 1}}).write(dir, "shared.ply");

        final var chunks = readChunks(file, LARGE_CHUNK_VERTICES);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        final var attribute = chunk.getVertexAttribute(EXTRA_NAMES[0]);
        assertArrayEquals(new float[]{FIRST_EXTRA_VALUE + EXTRA_VALUE_STEP * 4, FIRST_EXTRA_VALUE,
                FIRST_EXTRA_VALUE + EXTRA_VALUE_STEP * 3, FIRST_EXTRA_VALUE + EXTRA_VALUE_STEP}, attribute.getValues());
        assertEquals(chunk.getVerticesCoordinatesData().length / COORDINATES_PER_VERTEX, attribute.getVertexCount());
    }

    /**
     * Checks that attributes follow the repeated vertices when duplicate vertices are allowed in a chunk.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenDuplicateVerticesAreAllowed_attributesFollowCorners(@TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(PLYTestFileBuilder.LITTLE).extraVertexScalars("float", EXTRA_NAMES)
                .varyingExtraVertexValues().faces(new int[][]{{2, 0, 2}}).write(dir, "duplicates.ply");

        try (final var reader = new PLYReader(file, LARGE_CHUNK_VERTICES, true)) {
            final var chunk = reader.read().next();

            assertArrayEquals(new float[]{FIRST_EXTRA_VALUE + 2 * EXTRA_VALUE_STEP, FIRST_EXTRA_VALUE,
                            FIRST_EXTRA_VALUE + 2 * EXTRA_VALUE_STEP},
                    chunk.getVertexAttribute(EXTRA_NAMES[0]).getValues());
        }
    }

    /**
     * Checks that every chunk has the values of its own vertices when a file is split in several chunks.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void read_whenSeveralChunks_attributesMatchVerticesOfEachChunk(
            final String format, @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).extraVertexScalars("float", EXTRA_NAMES)
                .varyingExtraVertexValues().write(dir, "chunks.ply");

        final var chunks = readChunks(file, SMALL_CHUNK_VERTICES);

        assertTrue(chunks.size() > 1);
        for (final var chunk : chunks) {
            final var coords = chunk.getVerticesCoordinatesData();
            final var attribute = chunk.getVertexAttribute(EXTRA_NAMES[0]);
            assertNotNull(attribute);
            assertEquals(coords.length / COORDINATES_PER_VERTEX, attribute.getVertexCount());
            for (var i = 0; i < attribute.getVertexCount(); i++) {
                final var vertex = indexOfVertex(coords, i);
                assertEquals(FIRST_EXTRA_VALUE + EXTRA_VALUE_STEP * vertex, attribute.getValues()[i]);
            }
        }
    }

    /**
     * Checks that the properties of a Gaussian splat file that are not coordinates, normals or colors are
     * returned with their names, in file order.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void read_whenGaussianSplatFile_returnsNamedAttributes(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).normals("float").extraVertexScalars("float", SPLAT_NAMES)
                .varyingExtraVertexValues().withoutFaceElement().write(dir, "splat.ply");

        final var chunk = readChunks(file, LARGE_CHUNK_VERTICES).get(0);

        assertNotNull(chunk.getNormalsData());
        final var names = new ArrayList<String>();
        for (final var attribute : chunk.getVertexAttributes()) {
            names.add(attribute.getName());
        }
        assertEquals(List.of(SPLAT_NAMES), names);
        assertEquals(FIRST_EXTRA_VALUE + 3 + EXTRA_VALUE_STEP * 2, chunk.getVertexAttribute("opacity").getValues()[2]);
    }

    /**
     * Checks that properties with another meaning (coordinates, normals, colors and texture coordinates) are
     * not returned as attributes.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenPropertiesHaveAnotherMeaning_onlyExtraOnesAreAttributes(@TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).normals("float")
                .colors("uchar", RGBA_TEST_COMPONENTS).texture("float").extraVertexScalars("float", EXTRA_NAMES)
                .write(dir, "meaning.ply");

        final var chunk = readChunks(file, LARGE_CHUNK_VERTICES).get(0);

        assertEquals(EXTRA_NAMES.length, chunk.getVertexAttributes().size());
        assertNotNull(chunk.getColorData());
        assertNotNull(chunk.getTextureCoordinatesData());
    }

    /**
     * Checks that the first of several properties with the same name is kept, and the others are dropped.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenPropertyNamesAreRepeated_keepsFirstOne(@TempDir final Path dir)
            throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "repeated.ply",
                "ply\nformat ascii 1.0\nelement vertex 2\nproperty float x\nproperty float y\n"
                        + "property float z\nproperty float conf\nproperty float lst\n"
                        + "property float conf\nproperty float other\nend_header\n"
                        + "0 0 0 1 2 3 9\n1 1 1 11 12 13 19\n");

        final var chunk = readChunks(file, LARGE_CHUNK_VERTICES).get(0);

        assertEquals(REPEATED_FILE_ATTRIBUTES, chunk.getVertexAttributes().size());
        assertArrayEquals(new float[]{1, 11}, chunk.getVertexAttribute("conf").getValues());
        assertArrayEquals(new float[]{9, 19}, chunk.getVertexAttribute("other").getValues());
        assertArrayEquals(new float[]{2, 12}, chunk.getVertexAttribute("lst").getValues());
    }

    /**
     * Checks that no attribute is returned when the setting is turned off, but the rest of the data is.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG})
    void read_whenExtraAttributesDisabled_returnsNoAttributes(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).extraVertexScalars("float", EXTRA_NAMES)
                .write(dir, "disabled.ply");

        try (final var reader = new PLYReader(file)) {
            reader.setExtraAttributesEnabled(false);
            final var chunk = reader.read().next();

            assertFalse(chunk.areVertexAttributesAvailable());
            assertNotNull(chunk.getVerticesCoordinatesData());
        }
    }

    /**
     * Checks that files without extra properties have no attributes.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void read_whenNoExtraProperties_returnsNoAttributes(@TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(PLYTestFileBuilder.LITTLE).write(dir, "plain.ply");

        final var chunk = readChunks(file, LARGE_CHUNK_VERTICES).get(0);

        assertFalse(chunk.areVertexAttributesAvailable());
        assertFalse(chunk.isPrimitiveTypeAvailable());
    }

    /**
     * Checks the default value of the setting to read the colors of faces and that it can be changed.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setFaceColorsEnabled_whenCalled_changesSetting() throws Exception {
        final var reader = new PLYReader();

        assertFalse(PLYReader.DEFAULT_FACE_COLORS_ENABLED);
        assertFalse(reader.isFaceColorsEnabled());

        reader.setFaceColorsEnabled(true);

        assertTrue(reader.isFaceColorsEnabled());
    }

    /**
     * Checks that the colors of faces are ignored by default, so vertices are shared and there are no colors.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsNotEnabled_ignoresFaceColors(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                new String[]{"", "", "", ""}, new String[]{"10 20 30", "40 50 60"}, false);

        final var chunks = readChunks(file, LARGE_CHUNK_VERTICES);

        assertEquals(1, chunks.size());
        assertEquals(QUAD_SHARED_VERTICES, chunks.getFirst().getVerticesCoordinatesData().length
                / COORDINATES_PER_VERTEX);
        assertNull(chunks.getFirst().getColorData());
    }

    /**
     * Checks that faces with the same color share vertices, whose color is the one of the face, whether the color is
     * before or after the list of vertex indices.
     *
     * @param leading true if the color is before the list of vertex indices.
     * @param dir     temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenFaceColorsEqual_sharesVerticesWithFaceColor(final boolean leading, @TempDir final Path dir)
            throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                new String[]{"", "", "", ""}, new String[]{"10 20 30", "10 20 30"}, leading);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        assertEquals(FACE_RGB_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
        assertArrayEquals(new short[]{10, 20, 30, 10, 20, 30, 10, 20, 30, 10, 20, 30}, chunk.getColorData());
    }

    /**
     * Checks that a vertex shared by faces with different colors is repeated, once for each color.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsDiffer_repeatsSharedVertices(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                new String[]{"", "", "", ""}, new String[]{"10 20 30", "40 50 60"}, false);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        assertArrayEquals(QUAD_SPLIT_COORDINATES, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5}, chunk.getIndicesData());
        assertEquals(FACE_RGB_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(new short[]{10, 20, 30, 10, 20, 30, 10, 20, 30, 40, 50, 60, 40, 50, 60, 40, 50, 60},
                chunk.getColorData());
    }

    /**
     * Checks that colors with alpha are read, and that faces with the same RGB but different alpha do not share
     * vertices.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsHaveAlpha_readsRgbaAndSplitsByAlpha(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\nproperty uchar blue\n"
                + "property uchar alpha\n", new String[]{"", "", "", ""}, new String[]{"1 2 3 100", "1 2 3 200"},
                true);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        assertEquals(RGBA_TEST_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(QUAD_SPLIT_COORDINATES, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new short[]{1, 2, 3, 100, 1, 2, 3, 100, 1, 2, 3, 100, 1, 2, 3, 200, 1, 2, 3, 200,
                1, 2, 3, 200}, chunk.getColorData());
    }

    /**
     * Checks that the color of faces wins over the color of vertices, and that the alpha of the vertices is kept when
     * faces have no alpha.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVerticesAndFacesHaveColors_faceColorWins(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "property uchar red\nproperty uchar green\nproperty uchar blue\n"
                        + "property uchar alpha\n", "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                new String[]{" 9 9 9 77", " 9 9 9 78", " 9 9 9 79", " 9 9 9 80"},
                new String[]{"10 20 30", "10 20 30"}, false);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        assertEquals(RGBA_TEST_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(new short[]{10, 20, 30, 77, 10, 20, 30, 78, 10, 20, 30, 79, 10, 20, 30, 80},
                chunk.getColorData());
    }

    /**
     * Checks that vertices with RGB colors get the alpha of the faces when only faces have it.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenOnlyFacesHaveAlpha_addsAlphaToVertexColors(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                "property uchar red\nproperty uchar green\nproperty uchar blue\nproperty uchar alpha\n",
                new String[]{" 9 9 9", " 9 9 9", " 9 9 9", " 9 9 9"}, new String[]{"10 20 30 40", "10 20 30 40"},
                false);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        assertEquals(RGBA_TEST_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(new short[]{10, 20, 30, 40, 10, 20, 30, 40, 10, 20, 30, 40, 10, 20, 30, 40},
                chunk.getColorData());
    }

    /**
     * Checks that faces having only some of the color components are read as if they had no color.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFacesHaveIncompleteColor_ignoresFaceColors(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\n",
                new String[]{"", "", "", ""}, new String[]{"10 20", "40 50"}, false);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        assertNull(chunk.getColorData());
        assertEquals(QUAD_SHARED_VERTICES, chunk.getVerticesCoordinatesData().length / COORDINATES_PER_VERTEX);
    }

    /**
     * Checks that vertices are not shared when duplicates are allowed, and that each one has the color of its face.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsAndDuplicatesAllowed_repeatsVerticesWithFaceColor(@TempDir final Path dir)
            throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                new String[]{"", "", "", ""}, new String[]{"10 20 30", "10 20 30"}, false);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, true).getFirst();

        assertArrayEquals(QUAD_SPLIT_COORDINATES, chunk.getVerticesCoordinatesData(), 0.0f);
        assertEquals(QUAD_SPLIT_VERTICES * FACE_RGB_COMPONENTS, chunk.getColorData().length);
        assertArrayEquals(new short[]{10, 20, 30, 10, 20, 30, 10, 20, 30, 10, 20, 30, 10, 20, 30, 10, 20, 30},
                chunk.getColorData());
    }

    /**
     * Checks that faces are split into several chunks when the limit of vertices does not hold them, each chunk
     * having the colors of its faces.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsAndLimitOfVertices_splitsChunks(@TempDir final Path dir) throws Exception {
        final var file = writeQuadFile(dir, "", "property uchar red\nproperty uchar green\nproperty uchar blue\n",
                new String[]{"", "", "", ""}, new String[]{"10 20 30", "40 50 60"}, false);

        final var chunks = readFaceColorChunks(file, QUAD_LIMITED_CHUNK_VERTICES, false);

        assertEquals(2, chunks.size());
        assertEquals(QUAD_LIMITED_FIRST_VERTICES, chunks.getFirst().getColorData().length / FACE_RGB_COMPONENTS);
        assertArrayEquals(new short[]{10, 20, 30, 10, 20, 30, 10, 20, 30}, chunks.getFirst().getColorData());
        assertArrayEquals(new float[]{0, 0, 0, 1, 1, 0, 0, 1, 0}, chunks.get(1).getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(new short[]{40, 50, 60, 40, 50, 60, 40, 50, 60}, chunks.get(1).getColorData());
    }

    /**
     * Checks that vertices are only shared when both the texture coordinates and the face color are equal.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsAndTexcoords_sharesOnlyEqualTexcoordsAndColors(@TempDir final Path dir)
            throws Exception {
        final var file = writeQuadFile(dir, "", "property list uchar float texcoord\nproperty uchar red\n"
                        + "property uchar green\nproperty uchar blue\n", new String[]{"", "", "", ""},
                new String[]{"6 0 0 1 0 1 1 10 20 30", "6 0 0 0 1 0 1 10 20 30"}, false);

        final var chunk = readFaceColorChunks(file, LARGE_CHUNK_VERTICES, false).getFirst();

        // vertex 0 is shared, vertex 2 has different texture coordinates in each face
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 1, 1, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData(),
                0.0f);
        assertArrayEquals(new int[]{0, 1, 2, 0, 3, 4}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1, 0, 1, 0, 1}, chunk.getTextureCoordinatesData(), 0.0f);
        assertEquals(5 * FACE_RGB_COMPONENTS, chunk.getColorData().length);
    }

    /**
     * Checks that edges keep the colors of their vertices, since colors of faces do not apply to them.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsAndEdgesEnabled_edgesKeepVertexColors(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "face-colors-edges.ply", QUAD_START
                + "property uchar red\nproperty uchar green\nproperty uchar blue\n"
                + "element face 1\nproperty list uchar int vertex_indices\nproperty uchar red\n"
                + "property uchar green\nproperty uchar blue\nelement edge 1\nproperty int vertex1\n"
                + "property int vertex2\nend_header\n0 0 0 1 2 3\n1 0 0 4 5 6\n1 1 0 7 8 9\n0 1 0 1 1 1\n"
                + "3 0 1 2 200 201 202\n1 3\n");

        final var chunks = new ArrayList<DataChunk>();
        try (final var reader = new PLYReader(file, LARGE_CHUNK_VERTICES)) {
            reader.setFaceColorsEnabled(true);
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
            }
        }

        assertEquals(2, chunks.size());
        assertArrayEquals(new short[]{200, 201, 202, 200, 201, 202, 200, 201, 202}, chunks.getFirst().getColorData());
        assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
        assertArrayEquals(new short[]{4, 5, 6, 1, 1, 1}, chunks.get(1).getColorData());
    }

    /**
     * Checks that edges of files whose vertices have no color get zero colors when faces have colors.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFaceColorsEdgesAndNoVertexColors_edgesHaveZeroColors(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "face-colors-edges-plain.ply", QUAD_START
                + "element face 1\nproperty list uchar int vertex_indices\nproperty uchar red\n"
                + "property uchar green\nproperty uchar blue\nelement edge 1\nproperty int vertex1\n"
                + "property int vertex2\nend_header\n0 0 0\n1 0 0\n1 1 0\n0 1 0\n3 0 1 2 200 201 202\n1 3\n");

        final var chunks = new ArrayList<DataChunk>();
        try (final var reader = new PLYReader(file, LARGE_CHUNK_VERTICES)) {
            reader.setFaceColorsEnabled(true);
            reader.setEdgesEnabled(true);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                chunks.add(iterator.next());
            }
        }

        assertEquals(2, chunks.size());
        assertArrayEquals(new short[]{0, 0, 0, 0, 0, 0}, chunks.get(1).getColorData());
    }

    /**
     * Checks that vertices are shared by the faces of a chunk and repeated in the next chunk that uses them.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVerticesAreUsedInTwoChunks_sharesThemInsideEachChunk(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "fan.ply",
                FAN_START + "3 0 1 2\n3 0 2 3\n3 0 3 4\n");

        final var chunks = readChunks(file, TWO_TRIANGLES_CHUNK_VERTICES);

        assertEquals(2, chunks.size());
        assertAll(
                () -> assertArrayEquals(FAN_FIRST_CHUNK_COORDINATES,
                        chunks.getFirst().getVerticesCoordinatesData()),
                () -> assertArrayEquals(FAN_FIRST_CHUNK_INDICES, chunks.getFirst().getIndicesData()),
                () -> assertArrayEquals(FAN_SECOND_CHUNK_COORDINATES,
                        chunks.getLast().getVerticesCoordinatesData()),
                () -> assertArrayEquals(FAN_SECOND_CHUNK_INDICES, chunks.getLast().getIndicesData()));
    }

    /**
     * Checks that triangles located before and after a polygon keep their own vertices.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenTrianglesAndPolygonsAreMixed_keepsVerticesOfEachFace(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "mixed.ply",
                FAN_START + "3 0 1 2\n4 0 1 2 3\n3 2 3 4\n");

        final var chunks = readChunks(file, MAX_VERTICES_IN_CHUNK);

        assertEquals(1, chunks.size());
        final var coords = expandTriangles(chunks);
        assertAll(
                () -> assertEquals(MIXED_INDICES, chunks.getFirst().getIndicesData().length),
                () -> assertEquals(MIXED_VERTICES * COORDINATES_PER_VERTEX,
                        chunks.getFirst().getVerticesCoordinatesData().length),
                () -> assertArrayEquals(MIXED_FIRST_TRIANGLE,
                        Arrays.copyOf(coords, MIXED_FIRST_TRIANGLE.length)),
                () -> assertArrayEquals(MIXED_LAST_TRIANGLE,
                        Arrays.copyOfRange(coords, coords.length - MIXED_LAST_TRIANGLE.length, coords.length)));
    }

    /**
     * Checks that a text that is not a value of the type of a property, or that is out of its range, is reported as
     * corrupt data caused by the error that the parser of the JDK raises for it.
     *
     * @param type  type of the coordinates.
     * @param value text of the x coordinate.
     * @param dir   temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("invalidAsciiValues")
    void next_whenAsciiValueIsInvalid_throwsGeometryDataException(
            final String type, final String value, @TempDir final Path dir) throws Exception {
        final var file = writeSingleVertexFile(dir, type, value);
        final var expected = assertThrows(NumberFormatException.class, () -> parseWithJdk(type, value));

        try (final var reader = new PLYReader(file)) {
            final var exception = assertThrows(GeometryDataException.class, () -> consume(reader));

            assertEquals(expected.getMessage(), exception.getCause().getCause().getMessage());
        }
    }

    /**
     * Checks that the values at the limits of the range of each type are accepted.
     *
     * @param type  type of the coordinates.
     * @param value text of the x coordinate.
     * @param dir   temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("limitAsciiValues")
    void next_whenAsciiValueIsAtTheLimitOfItsType_readsIt(
            final String type, final String value, @TempDir final Path dir) throws Exception {
        final var file = writeSingleVertexFile(dir, type, value);

        final var chunks = readChunks(file, MAX_VERTICES_IN_CHUNK);

        assertEquals((float) Double.parseDouble(value), chunks.getFirst().getVerticesCoordinatesData()[0]);
    }

    /**
     * Writes a generated binary PLY file whose vertices lie on a diagonal and whose faces form a triangle strip.
     *
     * @param dir      directory where the file is written.
     * @param vertices number of vertices.
     * @param faces    true to write faces, false to write a point cloud.
     * @return generated file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeGeneratedMesh(final Path dir, final int vertices, final boolean faces)
            throws IOException {
        final var triangles = faces ? vertices - 2 : 0;
        final var header = ascii(faces ? String.format(MESH_HEADER_FORMAT, vertices, triangles)
                : String.format(POINT_CLOUD_HEADER_FORMAT, vertices));
        final var buffer = ByteBuffer.allocate(header.length + vertices * COORDINATES_PER_VERTEX * Float.BYTES
                + triangles * FACE_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(header);
        for (var i = 0; i < vertices; i++) {
            buffer.putFloat(i);
            buffer.putFloat(2.0f * i);
            buffer.putFloat(-i);
        }
        for (var i = 0; i < triangles; i++) {
            buffer.put((byte) FACE_VERTICES);
            buffer.putInt(i);
            buffer.putInt(i + 1);
            buffer.putInt(i + 2);
        }
        return PLYTestFileBuilder.writeBytes(dir, "generated.ply", buffer.array());
    }

    /**
     * Finds which vertex of generated files has the coordinates stored at a position.
     *
     * @param coords   coordinates of the vertices of a chunk.
     * @param position position of the vertex in the chunk.
     * @return index of the vertex in the generated file.
     */
    private static int indexOfVertex(final float[] coords, final int position) {
        for (var i = 0; i < GENERATED_COORDINATES.length; i++) {
            final var expected = GENERATED_COORDINATES[i];
            if (expected[0] == coords[COORDINATES_PER_VERTEX * position]
                    && expected[1] == coords[COORDINATES_PER_VERTEX * position + 1]
                    && expected[2] == coords[COORDINATES_PER_VERTEX * position + 2]) {
                return i;
            }
        }
        return fail("Unknown vertex");
    }

    /**
     * Provides every storage mode combined with every data type.
     *
     * @return arguments: format and data type.
     */
    private static Stream<Arguments> formatsAndTypes() {
        final var formats = List.of(PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG);
        return formats.stream().flatMap(format -> PLYTestFileBuilder.TYPES.stream()
                .map(type -> Arguments.of(format, type)));
    }

    /**
     * Writes an ASCII file with five vertices, one triangle and edges, declaring as many edges as lines are given.
     *
     * @param dir            temporary directory.
     * @param edgeProperties header lines declaring the properties of edges.
     * @param edges          text of the edges, one per line.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeEdgeFile(final Path dir, final String edgeProperties, final String edges)
            throws IOException {
        return writeEdgeFile(dir, edgeProperties, edges, edges.split("\n").length);
    }

    /**
     * Writes an ASCII file with five vertices, one triangle and edges.
     *
     * @param dir            temporary directory.
     * @param edgeProperties header lines declaring the properties of edges.
     * @param edges          text of the edges, one per line.
     * @param declaredEdges  number of edges declared in the header.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeEdgeFile(final Path dir, final String edgeProperties, final String edges,
                                      final int declaredEdges) throws IOException {
        return PLYTestFileBuilder.writeText(dir, "edges.ply", EDGE_FILE_START + "element edge " + declaredEdges
                + "\n" + edgeProperties + "end_header\n" + EDGE_FILE_VERTICES + "3 0 1 2\n" + edges);
    }

    /**
     * Writes an ASCII file with a quad made of two triangles, (0, 1, 2) and (0, 2, 3).
     *
     * @param dir            temporary directory.
     * @param vertexProps    header lines declaring the color properties of vertices.
     * @param faceProps      header lines declaring the properties of faces that are not the list of indices.
     * @param vertexValues   values of the vertex properties following the coordinates, one for each vertex.
     * @param faceValues     values of the properties of faces, one for each face.
     * @param leading        true to write the values of faces before the list of vertex indices.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeQuadFile(final Path dir, final String vertexProps, final String faceProps,
                                      final String[] vertexValues, final String[] faceValues,
                                      final boolean leading) throws IOException {
        final var text = new StringBuilder(QUAD_START).append(vertexProps).append("element face 2\n");
        final var list = "property list uchar int vertex_indices\n";
        text.append(leading ? faceProps + list : list + faceProps).append("end_header\n");
        for (var i = 0; i < QUAD_COORDINATES.length; i++) {
            text.append(QUAD_COORDINATES[i]).append(vertexValues[i]).append('\n');
        }
        final var faces = new String[]{"3 0 1 2", "3 0 2 3"};
        for (var i = 0; i < faces.length; i++) {
            text.append(leading ? faceValues[i] + " " + faces[i] : faces[i] + " " + faceValues[i]).append('\n');
        }
        return PLYTestFileBuilder.writeText(dir, "face-colors.ply", text.toString());
    }

    /**
     * Reads all chunks of a file reading the colors of faces.
     *
     * @param file       file to be read.
     * @param limit      maximum number of vertices in a chunk.
     * @param duplicates true to allow duplicate vertices in a chunk.
     * @return chunks read.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<DataChunk> readFaceColorChunks(final File file, final int limit, final boolean duplicates)
            throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new PLYReader(file, limit)) {
            reader.setFaceColorsEnabled(true);
            reader.setAllowDuplicateVerticesInChunk(duplicates);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Reads all chunks of a file.
     *
     * @param file  file to be read.
     * @param limit maximum number of vertices in a chunk.
     * @return chunks read.
     * @throws Exception if any unexpected error occurs.
     */
    private static List<DataChunk> readChunks(final File file, final int limit) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var reader = new PLYReader(file, limit)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Expands the triangles of all chunks into consecutive coordinates, so that geometry can be compared
     * regardless of how it is split in chunks.
     *
     * @param chunks chunks to be expanded.
     * @return coordinates of the vertices of each triangle.
     */
    private static float[] expandTriangles(final List<DataChunk> chunks) {
        var total = 0;
        for (final var chunk : chunks) {
            total += chunk.getIndicesData().length * COORDINATES_PER_VERTEX;
        }
        final var result = new float[total];
        var pos = 0;
        for (final var chunk : chunks) {
            final var coords = chunk.getVerticesCoordinatesData();
            for (final var index : chunk.getIndicesData()) {
                System.arraycopy(coords, index * COORDINATES_PER_VERTEX, result, pos, COORDINATES_PER_VERTEX);
                pos += COORDINATES_PER_VERTEX;
            }
        }
        return result;
    }

    /**
     * Writes an ASCII point cloud having a single vertex.
     *
     * @param dir   temporary directory.
     * @param type  type of the coordinates.
     * @param value text of the x coordinate.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeSingleVertexFile(final Path dir, final String type, final String value)
            throws IOException {
        return PLYTestFileBuilder.writeText(dir, "value.ply", "ply\nformat ascii 1.0\nelement vertex 1\n"
                + "property " + type + " x\nproperty " + type + " y\nproperty " + type + " z\nend_header\n"
                + value + " 0 0\n");
    }

    /**
     * Parses a value with the parser of the JDK used for a PLY type.
     *
     * @param type  PLY type.
     * @param value text to be parsed.
     * @return parsed value.
     * @throws NumberFormatException if the text is not valid for the type.
     */
    private static Number parseWithJdk(final String type, final String value) {
        return switch (type) {
            case "int8", "char" -> Byte.parseByte(value);
            case "uint8", "uchar", "int16", "short" -> Short.parseShort(value);
            case "uint16", "ushort", "int32", "int" -> Integer.parseInt(value);
            case "uint32", "uint" -> Long.parseLong(value);
            case "float32", "float" -> Float.parseFloat(value);
            default -> Double.parseDouble(value);
        };
    }

    /**
     * Provides texts that are corrupt or out of range for each type.
     *
     * @return type and text.
     */
    private static Stream<Arguments> invalidAsciiValues() {
        return Stream.of(
                Arguments.of("int8", "128"), Arguments.of("int8", "a"),
                Arguments.of("char", "-129"), Arguments.of("char", "1.5"),
                Arguments.of("uint8", "32768"), Arguments.of("uint8", "1e2"),
                Arguments.of("uchar", "-32769"), Arguments.of("uchar", "+"),
                Arguments.of("int16", "32768"), Arguments.of("int16", "--1"),
                Arguments.of("short", "-32769"), Arguments.of("short", "1x"),
                Arguments.of("uint16", "2147483648"), Arguments.of("uint16", "0x10"),
                Arguments.of("ushort", "-2147483649"), Arguments.of("ushort", "-"),
                Arguments.of("int32", "2147483648"), Arguments.of("int32", "1,0"),
                Arguments.of("int", "-2147483649"), Arguments.of("int", "1."),
                Arguments.of("uint32", "9223372036854775808"), Arguments.of("uint32", "a1"),
                Arguments.of("uint", "-9223372036854775809"), Arguments.of("uint", "4u"),
                Arguments.of("float32", "1.0.0"), Arguments.of("float", "e5"),
                Arguments.of("float64", "."), Arguments.of("double", "1e"));
    }

    /**
     * Provides texts at the limits of the range of each type.
     *
     * @return type and text.
     */
    private static Stream<Arguments> limitAsciiValues() {
        return Stream.of(
                Arguments.of("int8", "-128"), Arguments.of("char", "+127"),
                Arguments.of("uint8", "255"), Arguments.of("uchar", "0"),
                Arguments.of("int16", "-32768"), Arguments.of("short", "32767"),
                Arguments.of("uint16", "65535"), Arguments.of("ushort", "0"),
                Arguments.of("int32", "-2147483648"), Arguments.of("int", "2147483647"),
                Arguments.of("uint32", "4294967295"), Arguments.of("uint", "0"),
                Arguments.of("float32", "-3.4028235e38"), Arguments.of("float", "-0.0"),
                Arguments.of("float64", "0.1"), Arguments.of("double", "Infinity"));
    }

    /**
     * Reads a file and iterates over all its chunks.
     *
     * @param reader reader.
     * @throws Exception if any error occurs.
     */
    private static void consume(final PLYReader reader) throws Exception {
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            iterator.next();
        }
    }

    /**
     * Provides crafted files with hostile counts and list lengths.
     *
     * @return test case names and file contents.
     */
    private static Stream<Arguments> hostileFiles() {
        final var asciiVertex = "ply\nformat ascii 1.0\nelement vertex ";
        final var props = "\nproperty float x\nproperty float y\nproperty float z\n";
        final var face = "element face 1\nproperty list uchar int vertex_indices\nend_header\n";
        final var binLe = "ply\nformat binary_little_endian 1.0\nelement vertex ";

        return Stream.of(
                Arguments.of("ascii huge vertex count",
                        ascii(asciiVertex + "2147483647" + props + face + "0 0 0\n3 0 0 0\n")),
                Arguments.of("ascii huge long vertex count",
                        ascii(asciiVertex + "9223372036854775807" + props + face + "0 0 0\n3 0 0 0\n")),
                Arguments.of("ascii huge face count",
                        ascii(asciiVertex + "3" + props + "element face 2147483647\n"
                                + "property list uchar int vertex_indices\nend_header\n"
                                + "0 0 0\n1 0 0\n0 1 0\n3 0 1 2\n")),
                Arguments.of("binary huge vertex count truncated body",
                        concat(ascii(binLe + "2147483647" + props + face), new byte[TRUNCATED_BODY_BYTES])),
                Arguments.of("binary huge face count truncated body",
                        concat(ascii(binLe + "3" + props + "element face 2147483647\n"
                                + "property list uchar int vertex_indices\nend_header\n"),
                                new byte[THREE_VERTICES_BYTES],
                                new byte[]{3, 0, 0, 0, 0, 1, 0, 0, 0, 2, 0, 0, 0})),
                Arguments.of("binary list of 255 entries with truncated body",
                        concat(ascii(binLe + "3" + props + face), new byte[THREE_VERTICES_BYTES],
                                new byte[]{(byte) 255, 0, 0, 0, 0})),
                Arguments.of("binary list of 255 entries without body",
                        concat(ascii(binLe + "3" + props + face), new byte[THREE_VERTICES_BYTES],
                                new byte[]{(byte) 255})),
                Arguments.of("binary list with negative int length",
                        concat(ascii(binLe + "3" + props
                                + "element face 1\nproperty list int int vertex_indices\nend_header\n"),
                                new byte[THREE_VERTICES_BYTES],
                                new byte[]{(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0, 0, 0, 0})),
                Arguments.of("binary list with huge int length",
                        concat(ascii(binLe + "3" + props
                                + "element face 1\nproperty list int int vertex_indices\nend_header\n"),
                                new byte[THREE_VERTICES_BYTES],
                                new byte[]{(byte) 0xff, (byte) 0xff, (byte) 0xff, 0x7f, 0, 0, 0, 0})),
                Arguments.of("binary list with huge uint length",
                        concat(ascii(binLe + "3" + props
                                + "element face 1\nproperty list uint int vertex_indices\nend_header\n"),
                                new byte[THREE_VERTICES_BYTES],
                                new byte[]{(byte) 0xff, (byte) 0xff, (byte) 0xff, (byte) 0xff, 0, 0, 0, 0})),
                Arguments.of("ascii list with huge length",
                        ascii(asciiVertex + "3" + props + "element face 1\n"
                                + "property list int int vertex_indices\nend_header\n"
                                + "0 0 0\n1 0 0\n0 1 0\n2147483647 0 1 2\n")),
                Arguments.of("ascii list with negative length",
                        ascii(asciiVertex + "3" + props + "element face 1\n"
                                + "property list int int vertex_indices\nend_header\n"
                                + "0 0 0\n1 0 0\n0 1 0\n-1 0 1 2\n")),
                Arguments.of("ascii list with truncated body",
                        ascii(asciiVertex + "3" + props + "element face 1\n"
                                + "property list uchar int vertex_indices\nend_header\n"
                                + "0 0 0\n1 0 0\n0 1 0\n255 0 1 2\n")),
                Arguments.of("face index out of range",
                        ascii(asciiVertex + "3" + props + face + "0 0 0\n1 0 0\n0 1 0\n3 0 1 99999\n")),
                Arguments.of("face negative index",
                        ascii(asciiVertex + "3" + props + face + "0 0 0\n1 0 0\n0 1 0\n3 0 1 -5\n")));
    }

    /**
     * Converts a text into ASCII bytes.
     *
     * @param text text to be converted.
     * @return ASCII bytes.
     */
    private static byte[] ascii(final String text) {
        return text.getBytes(StandardCharsets.US_ASCII);
    }

    /**
     * Concatenates several arrays of bytes.
     *
     * @param arrays arrays to be concatenated.
     * @return concatenated bytes.
     */
    private static byte[] concat(final byte[]... arrays) {
        final var out = new ByteArrayOutputStream();
        for (final var array : arrays) {
            out.writeBytes(array);
        }
        return out.toByteArray();
    }

    /**
     * Provides headers that are not valid.
     *
     * @return test case names and headers.
     */
    private static Stream<Arguments> invalidHeaders() {
        final var start = "ply\nformat ascii 1.0\n";
        return Stream.of(
                Arguments.of("empty file", ""),
                Arguments.of("wrong magic", "plz\nformat ascii 1.0\nend_header\n"),
                Arguments.of("only magic", "ply\n"),
                Arguments.of("missing format keyword", "ply\nfmt ascii 1.0\nend_header\n"),
                Arguments.of("format without mode", "ply\nformat"),
                Arguments.of("unsupported storage mode", "ply\nformat binary_weird_endian 1.0\nend_header\n"),
                Arguments.of("unsupported version", "ply\nformat ascii 2.0\nend_header\n"),
                Arguments.of("missing version", "ply\nformat ascii"),
                Arguments.of("missing end_header", start + "element vertex 1\nproperty float x\n"),
                Arguments.of("unknown keyword", start + "unknown thing\nend_header\n"),
                Arguments.of("property before element", start + "property float x\nend_header\n"),
                Arguments.of("element without count", start + "element vertex"),
                Arguments.of("unknown scalar type", start + "element vertex 1\nproperty foo x\nend_header\n"),
                Arguments.of("scalar without name", start + "element vertex 1\nproperty float"),
                Arguments.of("list without length type", start + "element face 1\nproperty list"),
                Arguments.of("list with unknown length type",
                        start + "element face 1\nproperty list foo int idx\nend_header\n"),
                Arguments.of("list without value type", start + "element face 1\nproperty list uchar"),
                Arguments.of("list with unknown value type",
                        start + "element face 1\nproperty list uchar foo idx\nend_header\n"),
                Arguments.of("list without name", start + "element face 1\nproperty list uchar int"));
    }

    /**
     * Asserts that the first chunks of two files contain the same vertices and indices.
     *
     * @param expected file containing expected data.
     * @param actual   file to be checked.
     * @param limit    limit of bytes to keep a file in memory.
     * @throws Exception if an error occurs.
     */
    private static void assertSameFirstChunk(final File expected, final File actual, final long limit)
            throws Exception {
        final var expectedChunk = readFirstChunk(expected, limit);
        final var chunk = readFirstChunk(actual, limit);

        assertArrayEquals(expectedChunk.getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData());
        assertArrayEquals(expectedChunk.getIndicesData(), chunk.getIndicesData());
    }

    /**
     * Reads the first chunk of a file.
     *
     * @param file  file to be read.
     * @param limit limit of bytes to keep a file in memory.
     * @return first chunk.
     * @throws Exception if an error occurs.
     */
    private static DataChunk readFirstChunk(final File file, final long limit) throws Exception {
        try (final var reader = new PLYReader()) {
            reader.setFileSizeLimitToKeepInMemory(limit);
            reader.setFile(file);
            return reader.read().next();
        }
    }

    /**
     * Provides every constructor of the reader with its expected configuration.
     *
     * @return constructors.
     */
    private static Stream<ConstructorCase> constructors() {
        return Stream.of(
                new ConstructorCase("()",
                        (f, l) -> new PLYReader(),
                        false, false, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(maxVerticesInChunk)",
                        (f, l) -> new PLYReader(MAX_VERTICES_IN_CHUNK),
                        false, false, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new PLYReader(MAX_VERTICES_IN_CHUNK, true),
                        false, false, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        false, false, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                new ConstructorCase("(file)",
                        (f, l) -> new PLYReader(f),
                        true, false, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, maxVerticesInChunk)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK),
                        true, false, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK, true),
                        true, false, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(file, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        true, false, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                new ConstructorCase("(listener)",
                        (f, l) -> new PLYReader(l),
                        false, true, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(listener, maxVerticesInChunk)",
                        (f, l) -> new PLYReader(l, MAX_VERTICES_IN_CHUNK),
                        false, true, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(listener, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new PLYReader(l, MAX_VERTICES_IN_CHUNK, true),
                        false, true, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(listener, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(l, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        false, true, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                new ConstructorCase("(file, listener)",
                        (f, l) -> new PLYReader(f, l),
                        true, true, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, listener, maxVerticesInChunk)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK),
                        true, true, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, listener, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK, true),
                        true, true, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(file, listener, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        true, true, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS));
    }

    /**
     * Provides the constructors that do not receive a file.
     *
     * @return constructors without file.
     */
    private static Stream<ConstructorCase> constructorsWithoutFile() {
        return constructors().filter(constructor -> !constructor.hasFile());
    }

    /**
     * Provides constructor calls using an invalid limit.
     *
     * @return constructor calls.
     */
    private static Stream<ConstructorCall> invalidLimitConstructors() {
        return Stream.of(                new ConstructorCall("(0)",
                        (f, l) -> new PLYReader(0)),
                new ConstructorCall("(0, allowDuplicates)",
                        (f, l) -> new PLYReader(0, true)),
                new ConstructorCall("(0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new PLYReader(MAX_VERTICES_IN_CHUNK, true, 0)),
                new ConstructorCall("(file, 0)",
                        (f, l) -> new PLYReader(f, 0)),
                new ConstructorCall("(file, 0, allowDuplicates)",
                        (f, l) -> new PLYReader(f, 0, true)),
                new ConstructorCall("(file, 0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(f, 0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(file, maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK, true, 0)),
                new ConstructorCall("(listener, 0)",
                        (f, l) -> new PLYReader(l, 0)),
                new ConstructorCall("(listener, 0, allowDuplicates)",
                        (f, l) -> new PLYReader(l, 0, true)),
                new ConstructorCall("(listener, 0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(l, 0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(listener, maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new PLYReader(l, MAX_VERTICES_IN_CHUNK, true, 0)),
                new ConstructorCall("(file, listener, 0)",
                        (f, l) -> new PLYReader(f, l, 0)),
                new ConstructorCall("(file, listener, 0, allowDuplicates)",
                        (f, l) -> new PLYReader(f, l, 0, true)),
                new ConstructorCall("(file, listener, 0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(f, l, 0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(file, listener, maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK, true, 0)));
    }

    /**
     * Provides the constructor calls that receive a file.
     *
     * @return constructor calls.
     */
    private static Stream<ConstructorCall> fileConstructors() {
        return Stream.of(                new ConstructorCall("(file)",
                        (f, l) -> new PLYReader(f)),
                new ConstructorCall("(file, maxVerticesInChunk)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK)),
                new ConstructorCall("(file, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK, true)),
                new ConstructorCall("(file, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(f, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(file, listener)",
                        (f, l) -> new PLYReader(f, l)),
                new ConstructorCall("(file, listener, maxVerticesInChunk)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK)),
                new ConstructorCall("(file, listener, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK, true)),
                new ConstructorCall("(file, listener, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new PLYReader(f, l, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS)));
    }

    /**
     * Creates a listener mock that checks that the reader is locked every time it is notified.
     * Assertion errors thrown by the checks are not caught by the reader, hence they make the test fail.
     *
     * @return listener mock.
     */
    private static GeometryReaderListener createLockCheckingListener() {
        final var listener = mock(GeometryReaderListener.class);
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onReadStart(any());
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onReadEnd(any());
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onReadProgressChange(any(), anyFloat());
        return listener;
    }

    /**
     * Checks that a reader is locked and does not allow to change its configuration.
     *
     * @param reader reader to be checked.
     */
    private static void checkLocked(final PLYReader reader) {
        assertTrue(reader.isLocked());
        assertThrows(LockedException.class, () -> reader.setMaxVerticesInChunk(0));
        assertThrows(LockedException.class, () -> reader.setAllowDuplicateVerticesInChunk(false));
        assertThrows(LockedException.class, () -> reader.setExtraAttributesEnabled(false));
        assertThrows(LockedException.class, () -> reader.setEdgesEnabled(true));
        assertThrows(LockedException.class, () -> reader.setFaceColorsEnabled(true));
        assertThrows(LockedException.class, () -> reader.setMaxStreamPositions(1));
        assertThrows(LockedException.class, reader::isValidFile);
        assertThrows(LockedException.class, reader::read);
    }

    /**
     * Creates a reader using a given constructor.
     */
    @FunctionalInterface
    private interface ReaderFactory {

        /**
         * Creates a reader.
         *
         * @param file     file to be provided to constructors receiving it (ignored otherwise).
         * @param listener listener to be provided to constructors receiving it (ignored otherwise).
         * @return created reader.
         * @throws IOException if the file cannot be read.
         */
        PLYReader create(File file, GeometryReaderListener listener) throws IOException;
    }

    /**
     * Constructor of the reader along with the configuration it is expected to produce.
     *
     * @param name               name of the constructor.
     * @param factory            creates a reader using the constructor.
     * @param hasFile            true if the constructor receives a file.
     * @param hasListener        true if the constructor receives a listener.
     * @param maxVertices        expected maximum number of vertices in a chunk.
     * @param allowDuplicates    expected value of allow duplicate vertices.
     * @param maxStreamPositions expected maximum number of stream positions.
     */
    private record ConstructorCase(String name, ReaderFactory factory, boolean hasFile, boolean hasListener,
                                   int maxVertices, boolean allowDuplicates, long maxStreamPositions) {

        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Call to a constructor of the reader.
     *
     * @param name    name of the constructor call.
     * @param factory creates a reader using the constructor.
     */
    private record ConstructorCall(String name, ReaderFactory factory) {

        @Override
        public String toString() {
            return name;
        }
    }
}
