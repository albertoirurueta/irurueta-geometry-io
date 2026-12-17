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

import com.irurueta.geometry.TriangulatorMethod;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for the iterator returned by {@link LoaderPLY}, along with the configuration of the loader.
 */
class LoaderIteratorPLYTest {

    /**
     * Folder containing the files used in tests.
     */
    private static final String FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Big endian file of a real object.
     */
    private static final File PILAR_BIG = new File(FOLDER + "pilarBigEndian.ply");

    /**
     * Little endian file of a real object.
     */
    private static final File PILAR_LITTLE = new File(FOLDER + "pilarLittleEndian.ply");

    /**
     * ASCII file of a real object.
     */
    private static final File PILAR_ASCII = new File(FOLDER + "pilarAscii.ply");

    /**
     * Big endian file with random vertices.
     */
    private static final File RANDOM_BIG = new File(FOLDER + "randomBig.ply");

    /**
     * Little endian file with random vertices.
     */
    private static final File RANDOM_LITTLE = new File(FOLDER + "randomLittle.ply");

    /**
     * ASCII file with random vertices.
     */
    private static final File RANDOM_ASCII = new File(FOLDER + "randomAscii.ply");

    /**
     * ASCII file containing vertices, colors and normals.
     */
    private static final File BOOKS_ASCII = new File(FOLDER + "booksAscii.ply");

    /**
     * Binary file containing vertices, colors and normals.
     */
    private static final File BOOKS_BINARY = new File(FOLDER + "booksBinary.ply");

    /**
     * Tolerance used to compare values.
     */
    private static final double ERROR = 1e-4;

    /**
     * Maximum number of vertices in a chunk used with generated files.
     */
    private static final int MAX_VERTICES = 100;

    /**
     * Number of skipped faces when only the last face is a polygon and triangulation is disabled.
     */
    private static final long LAST_FACE_SKIPPED_FACES = 1;

    /**
     * JSON key of the identifier of a diffuse texture.
     */
    private static final String DIFFUSE_TEXTURE_KEY = "\"diffuseTextureId\":";

    /**
     * Content of a texture file.
     */
    private static final byte[] TEXTURE_DATA = {1, 2, 3, 4, 5, 6};

    /**
     * Seconds after which a test on a corrupt file fails instead of hanging.
     */
    private static final long CORRUPT_FILE_TIMEOUT_SECONDS = 10;

    /**
     * ASCII PLY whose only face declares 800000000 indices, enough to overflow
     * {@code 3 * (n - 2)} in {@code int} arithmetic, while holding only 4.
     */
    private static final String HUGE_FACE_OVERFLOW_PLY = """
            ply
            format ascii 1.0
            element vertex 4
            property float x
            property float y
            property float z
            element face 1
            property list int int vertex_indices
            end_header
            0 0 0
            1 0 0
            1 1 0
            0 1 0
            800000000 0 1 2 3
            """;

    /**
     * ASCII PLY whose last face declares 2000000000 indices while holding only 4.
     */
    private static final String HUGE_LAST_FACE_PLY = """
            ply
            format ascii 1.0
            element vertex 4
            property float x
            property float y
            property float z
            element face 2
            property list int int vertex_indices
            end_header
            0 0 0
            1 0 0
            1 1 0
            0 1 0
            3 0 1 2
            2000000000 0 1 2 3
            """;

    /**
     * Maximum number of vertices in a chunk used with random files.
     */
    private static final int RANDOM_MAX_VERTICES = 9;

    /**
     * Maximum number of vertices in a chunk of the smallest chunks.
     */
    private static final int SMALL_CHUNK_VERTICES = 3;

    /**
     * Maximum number of vertices in a chunk used to configure loaders.
     */
    private static final int MAX_VERTICES_IN_CHUNK = 21423;

    /**
     * Maximum number of stream positions used to configure loaders.
     */
    private static final long MAX_STREAM_POSITIONS = 500L;

    /**
     * Maximum number of vertices in a chunk used to test setters.
     */
    private static final int NEW_MAX_VERTICES_IN_CHUNK = 521351;

    /**
     * Maximum number of stream positions used to test setters.
     */
    private static final long NEW_MAX_STREAM_POSITIONS = 400L;

    /**
     * Size limit to keep files in memory used to test setters.
     */
    private static final long NEW_FILE_SIZE_LIMIT = 1000000L;

    /**
     * Path of a file that does not exist.
     */
    private static final String NON_EXISTING_PATH = "./non-existing";

    /**
     * Maximum value of a color component.
     */
    private static final int MAX_COLOR_VALUE = 255;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDINATES_PER_VERTEX = 3;

    /**
     * Number of color components when alpha is also provided.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Number of color components when only red, green and blue are provided.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of indices of a triangle.
     */
    private static final int TRIANGLE_INDICES = 3;

    /**
     * Number of indices of the two triangles a quad is split into.
     */
    private static final int QUAD_INDICES = 6;

    /**
     * Vertices of an L-shaped polygon lying on the XY plane.
     */
    private static final double[][] L_SHAPE_VERTICES = {{0, 0, 0}, {2, 0, 0}, {2, 1, 0}, {1, 1, 0}, {1, 2, 0},
            {0, 2, 0}};

    /**
     * Single face containing every vertex of {@link #L_SHAPE_VERTICES}.
     */
    private static final int[][] L_SHAPE_FACE = {{0, 1, 2, 3, 4, 5}};

    /**
     * Area of the L-shaped polygon.
     */
    private static final double L_SHAPE_AREA = 3.0;

    /**
     * Number of triangles an L-shaped polygon is split into.
     */
    private static final int L_SHAPE_TRIANGLES = 4;

    /**
     * Vertices of a convex pentagon lying on the XY plane.
     */
    private static final double[][] PENTAGON_VERTICES = {{0, 0, 0}, {2, 0, 0}, {3, 1, 0}, {1, 2, 0}, {-1, 1, 0}};

    /**
     * Vertices of a degenerate (colinear) quad followed by a point out of its line.
     */
    private static final double[][] DEGENERATE_VERTICES = {{0, 0, 0}, {1, 0, 0}, {2, 0, 0}, {3, 0, 0}, {0, 1, 0}};

    /**
     * A degenerate quad followed by a valid triangle.
     */
    private static final int[][] DEGENERATE_FACES = {{0, 1, 2, 3}, {0, 1, 4}};

    /**
     * Maximum number of vertices in a chunk that fits a pentagon of 5 vertices but not its 9 triangulated indices.
     */
    private static final int PENTAGON_NOT_TRIANGULATED_MAX_VERTICES = 6;

    /**
     * Maximum number of vertices in a chunk that fits the 9 triangulated indices of a pentagon.
     */
    private static final int PENTAGON_TRIANGULATED_MAX_VERTICES = 9;

    /**
     * Number of indices of the three triangles a pentagon is split into.
     */
    private static final int PENTAGON_INDICES = 9;

    /**
     * Number of faces skipped in the file mixing triangles and polygons.
     */
    private static final long MIXED_SKIPPED_FACES = 2L;

    /**
     * Number of bytes of a value of 32 bits.
     */
    private static final int VALUE_BYTES = 4;

    /**
     * Height of the apex of the default vertices.
     */
    private static final float APEX_HEIGHT = 10.0f;

    /**
     * Number of bytes to be truncated from the end of a file.
     */
    private static final int BYTES_TO_TRUNCATE = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int TEXTURE_COORDS_PER_VERTEX = 2;

    /**
     * Texture coordinates of the vertices of the default faces without UV seams (u, v of vertices 0 to 4).
     */
    private static final float[] DEFAULT_TEXTURE_COORDS = {0, 0, 1, 0, 1, 1, 0, 1, 0.5f, 0.5f};

    /**
     * Texture coordinates of the corners of the default faces, as written in the {@code texcoord} lists, where the
     * first vertex of the last face has a different pair than in the other faces (a UV seam).
     */
    private static final double[][] SEAM_TEXCOORDS = {{0, 0, 1, 0, 1, 1}, {0, 0, 1, 1, 0, 1},
            {1, 1, 1, 0, 0.5, 0.5}};

    /**
     * Texture coordinates of the corners of the default faces without UV seams.
     */
    private static final double[][] NO_SEAM_TEXCOORDS = {{0, 0, 1, 0, 1, 1}, {0, 0, 1, 1, 0, 1},
            {0, 0, 1, 0, 0.5, 0.5}};

    /**
     * Texture coordinates of the corners of the default faces where the second face has a wrong length.
     */
    private static final double[][] WRONG_LENGTH_TEXCOORDS = {{0, 0, 1, 0, 1, 1}, {0, 0, 1, 1, 0},
            {0, 0, 1, 0, 0.5, 0.5}};

    /**
     * Texture coordinates of the corners of a quad.
     */
    private static final double[][] QUAD_TEXCOORDS = {{0, 0, 1, 0, 1, 1, 0, 1}};

    /**
     * Quad formed by the vertices of the planar square of the default vertices.
     */
    private static final int[][] QUAD_FACE = {{0, 1, 2, 3}};

    /**
     * Number of vertices of a chunk of the default faces when the first vertex is repeated on a UV seam.
     */
    private static final int SEAM_VERTICES = 6;

    /**
     * Name of the first texture file.
     */
    private static final String FIRST_TEXTURE = "first.png";

    /**
     * Name of the second texture file.
     */
    private static final String SECOND_TEXTURE = "second texture.png";

    /**
     * Header comment declaring the first texture file.
     */
    private static final String FIRST_TEXTURE_COMMENT = "TextureFile " + FIRST_TEXTURE;

    /**
     * Header comment declaring the second texture file, whose name has spaces.
     */
    private static final String SECOND_TEXTURE_COMMENT = "TextureFile " + SECOND_TEXTURE;

    /**
     * Texture numbers of the default faces, where the last one uses the second texture.
     */
    private static final double[][] TEXTURE_NUMBERS = {{0}, {0}, {1}};

    /**
     * Value used as an invalid texture number.
     */
    private static final int INVALID_TEXTURE_NUMBER = 7;

    /**
     * Number of vertices of the first chunk when the default faces are split by texture.
     */
    private static final int FIRST_TEXTURE_CHUNK_VERTICES = 4;

    /**
     * Number of vertices of the second chunk when the default faces are split by texture.
     */
    private static final int SECOND_TEXTURE_CHUNK_VERTICES = 3;

    /**
     * Value of the vertex texture coordinates written by {@link PLYTestFileBuilder#texture(String)}.
     */
    private static final float VERTEX_TEXTURE_U = 1.0f;

    /**
     * Value of the vertical vertex texture coordinates written by {@link PLYTestFileBuilder#texture(String)}.
     */
    private static final float VERTEX_TEXTURE_V = 2.0f;

    /**
     * Coordinates of the default vertices generated by {@link PLYTestFileBuilder}.
     */
    private static final float[] DEFAULT_COORDS = {0, 0, 0, 10, 0, 0, 10, 10, 0, 0, 10, 0, 5, 5, 10};

    /**
     * Indices of the default faces generated by {@link PLYTestFileBuilder}.
     */
    private static final int[] DEFAULT_INDICES = {0, 1, 2, 0, 2, 3, 0, 1, 4};

    /**
     * Number of default vertices generated by {@link PLYTestFileBuilder}.
     */
    private static final int N_DEFAULT_VERTICES = 5;

    /**
     * Number of values of the short extra list property of faces.
     */
    private static final int SHORT_LIST_LENGTH = 2;

    /**
     * Number of values of the long extra list property of faces.
     */
    private static final int LONG_LIST_LENGTH = 6;

    /**
     * Maximum number of vertices in a chunk when a point cloud must be split.
     */
    private static final int POINT_CLOUD_CHUNK_VERTICES = 2;

    /**
     * Number of chunks of the default point cloud when split in chunks of two vertices.
     */
    private static final int POINT_CLOUD_CHUNKS = 3;

    /**
     * Minimum x coordinate of the last chunk of the default point cloud split in chunks of two vertices.
     */
    private static final float POINT_CLOUD_LAST_MIN_X = 5.0f;

    /**
     * Default maximum number of vertices in a chunk.
     */
    private static final int DEFAULT_MAX_VERTICES = LoaderPLY.DEFAULT_MAX_VERTICES_IN_CHUNK;

    /**
     * Default value of allowing duplicate vertices in a chunk.
     */
    private static final boolean DEFAULT_ALLOW_DUPLICATES = LoaderPLY.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK;

    /**
     * Default maximum number of stream positions.
     */
    private static final long DEFAULT_STREAMS = LoaderPLY.DEFAULT_MAX_STREAM_POSITIONS;

    /**
     * Chunks loaded from the files containing the same data using every storage mode, by name of the set of files.
     * They are shared between tests on purpose, because loading the big files again in every test is slow. Tests must
     * only read them.
     */
    private static final Map<String, LoadedStorageModes> LOADED = new HashMap<>();

    /**
     * Loaders and listeners used to load once the big files that are not iterated again with a listener in other
     * tests, by file. They are shared between tests on purpose, for the same reason as {@link #LOADED}. Tests must only
     * verify the notifications that were already received.
     */
    private static final Map<File, ListenedLoad> LISTENED = new HashMap<>();

    /**
     * Checks that the files used in tests exist and loads the big files containing the same data in every storage
     * mode only once.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @BeforeAll
    static void setUpClass() throws Exception {
        for (final var file : new File[]{PILAR_BIG, PILAR_LITTLE, PILAR_ASCII, RANDOM_BIG, RANDOM_LITTLE,
                RANDOM_ASCII, BOOKS_ASCII, BOOKS_BINARY}) {
            assertTrue(file.exists());
            assertTrue(file.isFile());
        }

        for (final var files : (Iterable<StorageModeFiles>) storageModeFiles()::iterator) {
            LOADED.put(files.name(), new LoadedStorageModes(
                    loadAllListened(files.ascii(), files.maxVertices(), false),
                    loadAllListened(files.little(), files.maxVertices(), false),
                    loadAll(files.big(), files.maxVertices(), false)));
        }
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
        try (final var loader = constructor.factory().create(PILAR_BIG, mock(LoaderListener.class))) {
            assertEquals(constructor.maxVertices(), loader.getMaxVerticesInChunk());
            assertEquals(constructor.allowDuplicates(), loader.areDuplicateVerticesInChunkAllowed());
            assertEquals(constructor.maxStreamPositions(), loader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that a loader is ready only when constructed with a file.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_isReadyOnlyWithFile(final ConstructorCase constructor) throws IOException {
        try (final var loader = constructor.factory().create(PILAR_BIG, mock(LoaderListener.class))) {
            assertEquals(constructor.hasFile(), loader.isReady());
        }
    }

    /**
     * Checks that a new loader provides the PLY mesh format and is not locked.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_usesPlyFormatAndIsNotLocked(final ConstructorCase constructor)
            throws IOException {
        try (final var loader = constructor.factory().create(PILAR_BIG, mock(LoaderListener.class))) {
            assertEquals(MeshFormat.MESH_FORMAT_PLY, loader.getMeshFormat());
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a new loader only has a listener when constructed with one.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructors")
    void constructor_whenCalled_setsListenerOnlyWhenProvided(final ConstructorCase constructor)
            throws IOException {
        final var listener = mock(LoaderListener.class);

        try (final var loader = constructor.factory().create(PILAR_BIG, listener)) {
            if (constructor.hasListener()) {
                assertEquals(listener, loader.getListener());
            } else {
                assertNull(loader.getListener());
            }
        }
    }

    /**
     * Checks that validating a loader constructed without a file fails.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructorsWithoutFile")
    void isValidFile_whenConstructedWithoutFile_throwsIOException(final ConstructorCase constructor)
            throws IOException {
        try (final var loader = constructor.factory().create(null, mock(LoaderListener.class))) {
            assertThrows(IOException.class, loader::isValidFile);
        }
    }

    /**
     * Checks that loading a loader constructed without a file fails.
     *
     * @param constructor constructor being tested.
     * @throws IOException if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("constructorsWithoutFile")
    void load_whenConstructedWithoutFile_throwsNotReadyException(final ConstructorCase constructor)
            throws IOException {
        try (final var loader = constructor.factory().create(null, mock(LoaderListener.class))) {
            assertThrows(NotReadyException.class, loader::load);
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
        final var listener = mock(LoaderListener.class);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> call.factory().create(PILAR_BIG, listener));
    }

    /**
     * Checks that constructors fail when the file does not exist.
     *
     * @param call constructor call receiving a file.
     */
    @ParameterizedTest
    @MethodSource("fileConstructors")
    void constructor_whenFileDoesNotExist_throwsFileNotFoundException(final ConstructorCall call) {
        final var listener = mock(LoaderListener.class);
        final var missing = new File(NON_EXISTING_PATH);
        assertFalse(missing.exists());

        //noinspection resource
        assertThrows(FileNotFoundException.class, () -> call.factory().create(missing, listener));
    }

    /**
     * Checks that a new loader has no file.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void hasFile_whenNoFileIsSet_returnsFalse() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertFalse(loader.hasFile());
        }
    }

    /**
     * Checks that a new loader is not ready.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void isReady_whenNoFileIsSet_returnsFalse() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertFalse(loader.isReady());
        }
    }

    /**
     * Checks that a loader has a file once it is set.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void hasFile_whenFileIsSet_returnsTrue() throws LockedException, IOException {
        try (final var loader = new LoaderPLY()) {
            loader.setFile(PILAR_BIG);

            assertTrue(loader.hasFile());
        }
    }

    /**
     * Checks that a loader is ready once a file is set.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void isReady_whenFileIsSet_returnsTrue() throws LockedException, IOException {
        try (final var loader = new LoaderPLY()) {
            loader.setFile(PILAR_BIG);

            assertTrue(loader.isReady());
        }
    }

    /**
     * Checks that the default size limit to keep files in memory is used by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getFileSizeLimitToKeepInMemory_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertEquals(LoaderPLY.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY, loader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that a new size limit to keep files in memory is stored.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setFileSizeLimitToKeepInMemory_whenValid_updatesValue() throws LockedException, IOException {
        try (final var loader = new LoaderPLY()) {
            loader.setFileSizeLimitToKeepInMemory(NEW_FILE_SIZE_LIMIT);

            assertEquals(NEW_FILE_SIZE_LIMIT, loader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that a new loader has no listener.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getListener_whenNoListenerIsSet_returnsNull() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertNull(loader.getListener());
        }
    }

    /**
     * Checks that the listener that has been set is returned.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void getListener_whenListenerIsSet_returnsListener() throws LockedException, IOException {
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderPLY()) {
            loader.setListener(listener);

            assertEquals(listener, loader.getListener());
        }
    }

    /**
     * Checks that the default maximum number of vertices in a chunk is used by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getMaxVerticesInChunk_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertEquals(LoaderPLY.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a new maximum number of vertices in a chunk is stored.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenValid_updatesValue() throws LockedException, IOException {
        try (final var loader = new LoaderPLY()) {
            loader.setMaxVerticesInChunk(NEW_MAX_VERTICES_IN_CHUNK);

            assertEquals(NEW_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that an invalid maximum number of vertices in a chunk is rejected.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenZero_throwsIllegalArgumentException() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertThrows(IllegalArgumentException.class, () -> loader.setMaxVerticesInChunk(0));
        }
    }

    /**
     * Checks that duplicate vertices are not allowed by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void areDuplicateVerticesInChunkAllowed_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertEquals(LoaderPLY.DEFAULT_ALLOW_DUPLICATE_VERTICES_IN_CHUNK,
                    loader.areDuplicateVerticesInChunkAllowed());
        }
    }

    /**
     * Checks that allowing duplicate vertices is stored.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setAllowDuplicateVerticesInChunk_whenTrue_updatesValue() throws LockedException, IOException {
        try (final var loader = new LoaderPLY()) {
            loader.setAllowDuplicateVerticesInChunk(true);

            assertTrue(loader.areDuplicateVerticesInChunkAllowed());
        }
    }

    /**
     * Checks that the default maximum number of stream positions is used by default.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void getMaxStreamPositions_whenNotSet_returnsDefaultValue() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertEquals(LoaderPLY.DEFAULT_MAX_STREAM_POSITIONS, loader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that a new maximum number of stream positions is stored.
     *
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @Test
    void setMaxStreamPositions_whenValid_updatesValue() throws LockedException, IOException {
        try (final var loader = new LoaderPLY()) {
            loader.setMaxStreamPositions(NEW_MAX_STREAM_POSITIONS);

            assertEquals(NEW_MAX_STREAM_POSITIONS, loader.getMaxStreamPositions());
        }
    }

    /**
     * Checks that an invalid maximum number of stream positions is rejected.
     *
     * @throws IOException if any I/O error occurs.
     */
    @Test
    void setMaxStreamPositions_whenZero_throwsIllegalArgumentException() throws IOException {
        try (final var loader = new LoaderPLY()) {
            assertThrows(IllegalArgumentException.class, () -> loader.setMaxStreamPositions(0));
        }
    }

    /**
     * Checks that a valid file is reported as valid.
     *
     * @param file file to be checked.
     * @throws LockedException if the loader is locked.
     * @throws IOException     if any I/O error occurs.
     */
    @ParameterizedTest
    @MethodSource("pilarFiles")
    void isValidFile_whenPilarFile_returnsTrue(final File file) throws LockedException, IOException {
        try (final var loader = new LoaderPLY(file)) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that loading a valid file returns an iterator and notifies the start of the load once, while the
     * loader is locked.
     *
     * @param file        file to be loaded.
     * @param maxVertices maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("listenerFiles")
    void load_whenListenerIsSet_returnsIteratorAndNotifiesStartOnce(final File file, final int maxVertices)
            throws Exception {
        final var listener = createLockCheckingListener();

        try (final var loader = new LoaderPLY(file, maxVertices)) {
            loader.setListener(listener);

            assertNotNull(loader.load());

            verify(listener, times(1)).onLoadStart(loader);
        }
    }

    /**
     * Checks that iterating over a whole file notifies the end of the load once, and that the loader is unlocked
     * afterwards.
     *
     * @param file        file to be loaded.
     * @param maxVertices maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("iteratedListenerFiles")
    void next_whenListenerIsSet_notifiesEndOnceAndUnlocks(final File file, final int maxVertices)
            throws Exception {
        final var listener = createLockCheckingListener();

        try (final var loader = new LoaderPLY(file, maxVertices)) {
            loader.setListener(listener);

            final var it = loader.load();
            while (it.hasNext()) {
                it.next();
            }

            verify(listener, times(1)).onLoadStart(loader);
            verify(listener, times(1)).onLoadEnd(loader);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the progress reported to the listener is within range and never decreases.
     *
     * @param file        file to be loaded.
     * @param maxVertices maximum number of vertices in a chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("iteratedListenerFiles")
    void next_whenListenerIsSet_notifiesValidProgress(final File file, final int maxVertices) throws Exception {
        final var listener = createLockCheckingListener();

        try (final var loader = new LoaderPLY(file, maxVertices)) {
            loader.setListener(listener);

            final var it = loader.load();
            while (it.hasNext()) {
                it.next();
            }

            final var captor = ArgumentCaptor.forClass(Float.class);
            verify(listener, atLeastOnce()).onLoadProgressChange(any(), captor.capture());

            var previous = 0.0f;
            for (final var progress : captor.getAllValues()) {
                assertTrue(progress >= 0.0f && progress <= 1.0f);
                assertTrue(progress >= previous);
                previous = progress;
            }
        }
    }

    /**
     * Checks that iterating over a whole real file notified the start and the end of the load once, and that the
     * loader was unlocked afterwards.
     *
     * @param file file that was loaded once in the setup of the class.
     */
    @ParameterizedTest
    @MethodSource("listenedPilarFiles")
    void next_whenRealFileIsListened_notifiesStartAndEndOnceAndUnlocks(final File file) {
        final var load = LISTENED.get(file);

        verify(load.listener(), times(1)).onLoadStart(load.loader());
        verify(load.listener(), times(1)).onLoadEnd(load.loader());
        assertFalse(load.loader().isLocked());
    }

    /**
     * Checks that the progress reported while iterating over a whole real file was within range and never
     * decreased.
     *
     * @param file file that was loaded once in the setup of the class.
     */
    @ParameterizedTest
    @MethodSource("listenedPilarFiles")
    void next_whenRealFileIsListened_notifiesValidProgress(final File file) {
        final var captor = ArgumentCaptor.forClass(Float.class);
        verify(LISTENED.get(file).listener(), atLeastOnce()).onLoadProgressChange(any(), captor.capture());

        var previous = 0.0f;
        for (final var progress : captor.getAllValues()) {
            assertTrue(progress >= 0.0f && progress <= 1.0f);
            assertTrue(progress >= previous);
            previous = progress;
        }
    }

    /**
     * Checks that the same data is loaded from ASCII, little endian and big endian files, producing the same
     * number of chunks.
     *
     * @param files files containing the same data using every storage mode.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("storageModeFiles")
    void next_whenSameDataInEveryStorageMode_returnsSameNumberOfChunks(final StorageModeFiles files)
            throws Exception {
        final var loaded = LOADED.get(files.name());
        final var ascii = loaded.ascii();
        final var little = loaded.little();
        final var big = loaded.big();

        assertEquals(ascii.size(), little.size(), "Wrong number of chunks in little endian mode");
        assertEquals(ascii.size(), big.size(), "Wrong number of chunks in big endian mode");
    }

    /**
     * Checks that arrays of every chunk have consistent sizes in every storage mode.
     *
     * @param files files containing the same data using every storage mode.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("storageModeFiles")
    void next_whenSameDataInEveryStorageMode_returnsChunksWithSameArraySizes(final StorageModeFiles files)
            throws Exception {
        for (final var chunks : loadChunksInEveryStorageMode(files)) {
            for (final var chunk : chunks.all()) {
                assertEquals(chunk.getVerticesCoordinatesData().length, chunk.getColorData().length);
            }
            assertEquals(chunks.ascii().getVerticesCoordinatesData().length,
                    chunks.little().getVerticesCoordinatesData().length);
            assertEquals(chunks.ascii().getVerticesCoordinatesData().length,
                    chunks.big().getVerticesCoordinatesData().length);
            assertEquals(chunks.ascii().getIndicesData().length, chunks.little().getIndicesData().length);
            assertEquals(chunks.ascii().getIndicesData().length, chunks.big().getIndicesData().length);
        }
    }

    /**
     * Checks that the same vertices are loaded in every storage mode.
     *
     * @param files files containing the same data using every storage mode.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("storageModeFiles")
    void next_whenSameDataInEveryStorageMode_returnsSameVertices(final StorageModeFiles files) throws Exception {
        for (final var chunks : loadChunksInEveryStorageMode(files)) {
            assertArrayEquals(chunks.little().getVerticesCoordinatesData(),
                    chunks.big().getVerticesCoordinatesData(), 0.0f);
            assertArrayEquals(chunks.ascii().getVerticesCoordinatesData(),
                    chunks.little().getVerticesCoordinatesData(), (float) ERROR);
        }
    }

    /**
     * Checks that the same colors, within range, are loaded in every storage mode.
     *
     * @param files files containing the same data using every storage mode.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("storageModeFiles")
    void next_whenSameDataInEveryStorageMode_returnsSameColors(final StorageModeFiles files) throws Exception {
        for (final var chunks : loadChunksInEveryStorageMode(files)) {
            assertArrayEquals(chunks.little().getColorData(), chunks.big().getColorData());
            assertArrayEquals(chunks.ascii().getColorData(), chunks.little().getColorData());

            for (final var chunk : chunks.all()) {
                for (final var color : chunk.getColorData()) {
                    assertTrue(color >= 0 && color <= MAX_COLOR_VALUE);
                }
            }
        }
    }

    /**
     * Checks that the same valid indices are loaded in every storage mode.
     *
     * @param files files containing the same data using every storage mode.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("storageModeFiles")
    void next_whenSameDataInEveryStorageMode_returnsSameIndices(final StorageModeFiles files) throws Exception {
        for (final var chunks : loadChunksInEveryStorageMode(files)) {
            assertArrayEquals(chunks.ascii().getIndicesData(), chunks.little().getIndicesData());
            assertArrayEquals(chunks.little().getIndicesData(), chunks.big().getIndicesData());

            for (final var chunk : chunks.all()) {
                final var nVerticesInChunk = chunk.getVerticesCoordinatesData().length / COORDINATES_PER_VERTEX;
                for (final var index : chunk.getIndicesData()) {
                    assertTrue(index < nVerticesInChunk);
                }
            }
        }
    }

    /**
     * Checks that the same bounding boxes are computed in every storage mode.
     *
     * @param files files containing the same data using every storage mode.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("storageModeFiles")
    void next_whenSameDataInEveryStorageMode_returnsSameBoundingBoxes(final StorageModeFiles files)
            throws Exception {
        for (final var chunks : loadChunksInEveryStorageMode(files)) {
            assertBoundingBoxesAreConsistent(chunks.ascii(), chunks.little(), chunks.big());
        }
    }

    /**
     * Checks that chunks of random files are completely filled, except the last one.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenRandomFiles_returnsFullChunksExceptLastOne() throws Exception {
        for (final var file : new File[]{RANDOM_ASCII, RANDOM_LITTLE, RANDOM_BIG}) {
            final var chunks = loadAll(file, RANDOM_MAX_VERTICES, false);

            for (var i = 0; i < chunks.size() - 1; i++) {
                final var nVerticesInChunk = chunks.get(i).getVerticesCoordinatesData().length
                        / COORDINATES_PER_VERTEX;
                assertEquals((RANDOM_MAX_VERTICES / COORDINATES_PER_VERTEX) * COORDINATES_PER_VERTEX,
                        nVerticesInChunk);
            }
        }
    }

    /**
     * Checks that vertices of random files are integer values stored as floating point numbers.
     *
     * @param file random file.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("randomFiles")
    void next_whenRandomFile_returnsIntegerCoordinates(final File file) throws Exception {
        for (final var chunk : loadAll(file, RANDOM_MAX_VERTICES, false)) {
            for (final var value : chunk.getVerticesCoordinatesData()) {
                assertEquals(Math.round(value), value, ERROR);
            }
        }
    }

    /**
     * Checks that ASCII and binary files containing normals have the same number of chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBooksFiles_returnsSameNumberOfChunks() throws Exception {
        final var ascii = loadAll(BOOKS_ASCII, LoaderPLY.DEFAULT_MAX_VERTICES_IN_CHUNK, false);
        final var binary = loadAll(BOOKS_BINARY, LoaderPLY.DEFAULT_MAX_VERTICES_IN_CHUNK, false);

        assertEquals(ascii.size(), binary.size(), "Wrong number of chunks in binary mode");
    }

    /**
     * Checks that chunks of files containing normals have the expected array sizes and no textures.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBooksFiles_returnsChunksWithExpectedArraySizes() throws Exception {
        for (final var chunks : loadBooksChunks()) {
            final var nVerticesInChunk = chunks.ascii().getVerticesCoordinatesData().length
                    / COORDINATES_PER_VERTEX;

            assertEquals(chunks.ascii().getVerticesCoordinatesData().length,
                    chunks.binary().getVerticesCoordinatesData().length);
            assertEquals(chunks.ascii().getColorData().length, chunks.binary().getColorData().length);
            assertEquals(chunks.ascii().getIndicesData().length, chunks.binary().getIndicesData().length);
            assertNull(chunks.ascii().getTextureCoordinatesData());
            assertNull(chunks.binary().getTextureCoordinatesData());
            assertEquals(chunks.ascii().getNormalsData().length, chunks.binary().getNormalsData().length);

            for (final var chunk : new DataChunk[]{chunks.ascii(), chunks.binary()}) {
                assertEquals(chunk.getVerticesCoordinatesData().length, nVerticesInChunk * COORDINATES_PER_VERTEX);
                assertEquals(chunk.getColorData().length, nVerticesInChunk * RGBA_COMPONENTS);
                assertEquals(chunk.getNormalsData().length, nVerticesInChunk * COORDINATES_PER_VERTEX);
            }
        }
    }

    /**
     * Checks that ASCII and binary files containing normals provide the same vertices and normals.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBooksFiles_returnsSameVerticesAndNormals() throws Exception {
        for (final var chunks : loadBooksChunks()) {
            assertArrayEquals(chunks.ascii().getVerticesCoordinatesData(),
                    chunks.binary().getVerticesCoordinatesData(), (float) ERROR);
            assertArrayEquals(chunks.ascii().getNormalsData(), chunks.binary().getNormalsData(), (float) ERROR);
        }
    }

    /**
     * Checks that ASCII and binary files containing normals provide the same colors, within range.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBooksFiles_returnsSameColors() throws Exception {
        for (final var chunks : loadBooksChunks()) {
            assertArrayEquals(chunks.ascii().getColorData(), chunks.binary().getColorData());

            for (final var chunk : new DataChunk[]{chunks.ascii(), chunks.binary()}) {
                for (final var color : chunk.getColorData()) {
                    assertTrue(color >= 0 && color <= MAX_COLOR_VALUE);
                }
            }
        }
    }

    /**
     * Checks that ASCII and binary files containing normals provide the same valid indices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBooksFiles_returnsSameIndices() throws Exception {
        for (final var chunks : loadBooksChunks()) {
            assertArrayEquals(chunks.ascii().getIndicesData(), chunks.binary().getIndicesData());

            for (final var chunk : new DataChunk[]{chunks.ascii(), chunks.binary()}) {
                final var nVerticesInChunk = chunk.getVerticesCoordinatesData().length / COORDINATES_PER_VERTEX;
                for (final var index : chunk.getIndicesData()) {
                    assertTrue(index < nVerticesInChunk);
                }
            }
        }
    }

    /**
     * Checks that ASCII and binary files containing normals provide the same bounding boxes.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBooksFiles_returnsSameBoundingBoxes() throws Exception {
        for (final var chunks : loadBooksChunks()) {
            assertBoundingBoxesAreConsistent(chunks.ascii(), chunks.binary());
        }
    }

    /**
     * Checks that files using every data type for coordinates, colors, normals and faces can be loaded in every
     * storage mode, so that all value readers are executed.
     *
     * @param format storage format name.
     * @param type   data type name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndTypes")
    void next_whenAllPropertiesUseSameType_returnsExpectedChunk(final String format, final String type,
                                                                 @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).coordType(type).colors(type, RGBA_COMPONENTS).normals(type)
                .faceTypes(type, type).write(dir, "all.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        checkDefaultChunk(chunks.getFirst(), RGBA_COMPONENTS, !"int".equals(type));
    }

    /**
     * Checks that mixed data types, three color components and unsupported texture properties are handled in
     * every storage mode.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenColorsNormalsAndTextureArePresent_returnsExpectedChunk(final String format,
                                                                          @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).coordType("float").colors("uchar", RGB_COMPONENTS)
                .normals("double").texture("float").comment("a comment").write(dir, "mixed.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        checkDefaultChunk(chunks.getFirst(), RGB_COMPONENTS, true);
    }

    /**
     * Checks that files without optional properties can be loaded in every storage mode.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenOnlyCoordinatesArePresent_returnsChunkWithoutColors(final String format,
                                                                       @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).write(dir, "coords.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(DEFAULT_INDICES, chunk.getIndicesData());
        assertFalse(chunk.isColorDataAvailable());
    }

    /**
     * Checks that duplicate vertices are kept when allowed.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenDuplicateVerticesAreAllowed_repeatsVertices(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).write(dir, "dup.ply");

        final var chunk = loadAll(file, MAX_VERTICES, true).getFirst();

        assertEquals(DEFAULT_INDICES.length * 3, chunk.getVerticesCoordinatesData().length);
        assertEquals(DEFAULT_INDICES.length, chunk.getIndicesData().length);
    }

    /**
     * Checks that faces are split into several chunks when they do not fit in one chunk.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenChunkIsTooSmall_returnsSeveralChunks(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).write(dir, "small.ply");

        final var chunks = loadAll(file, SMALL_CHUNK_VERTICES, false);

        assertEquals(DEFAULT_INDICES.length / 3, chunks.size());
        for (final var chunk : chunks) {
            assertEquals(TRIANGLE_INDICES, chunk.getIndicesData().length);
        }
    }

    /**
     * Checks that polygons with more than three vertices are triangulated.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceIsQuad_triangulatesFace(final String format, @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1, 2, 3}}).write(dir, "quad.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        assertEquals(QUAD_INDICES, chunks.getFirst().getIndicesData().length);
    }

    /**
     * Checks that polygons with five vertices are triangulated.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceIsPentagon_triangulatesFace(final String format, @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1, 2, 3, 0}, {0, 1, 4}})
                .write(dir, "pentagon.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        assertTrue(chunks.getFirst().getIndicesData().length >= TRIANGLE_INDICES);
    }

    /**
     * Checks that an L-shaped face keeps its boundary with every triangulator method.
     *
     * @param format storage format name.
     * @param method triangulator method.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndMethods")
    void next_whenFaceIsLShaped_keepsFaceBoundary(final String format, final TriangulatorMethod method,
                                                  @TempDir final Path dir) throws Exception {
        final var file = writeFile(format, dir, "l.ply", L_SHAPE_VERTICES, L_SHAPE_FACE);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setTriangulatorMethod(method);
            final var it = loader.load();
            final var chunk = it.next();

            final var indices = chunk.getIndicesData();
            final var coords = chunk.getVerticesCoordinatesData();
            assertEquals(L_SHAPE_TRIANGLES * TRIANGLE_INDICES, indices.length);
            var area = 0.0;
            for (var i = 0; i < indices.length; i += TRIANGLE_INDICES) {
                area += triangleArea(coords, indices[i], indices[i + 1], indices[i + 2]);
            }
            assertEquals(L_SHAPE_AREA, area, ERROR);
            assertEquals(0L, loader.getSkippedFaces());
        }
    }

    /**
     * Checks that polygons are skipped and counted when triangulation is disabled, and that the stream moves past
     * them so following faces are properly read.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTriangulationIsDisabled_skipsPolygons(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .faces(new int[][]{{0, 1, 2}, {0, 1, 2, 3}, {0, 1, 2, 3, 4}, {0, 2, 3}})
                .write(dir, "mixed.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setTriangulationEnabled(false);
            final var it = loader.load();
            final var chunk = it.next();

            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
            assertEquals(MIXED_SKIPPED_FACES, loader.getSkippedFaces());
        }
    }

    /**
     * Checks that a valid polygon that is the last face of the file is skipped without error when triangulation
     * is disabled, so reaching the end of the file after its last index is accepted.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTriangulationIsDisabledAndLastFaceIsPolygon_skipsIt(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1, 2}, {0, 1, 2, 3}})
                .write(dir, "last-polygon.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setTriangulationEnabled(false);
            final var it = loader.load();
            final var chunk = it.next();

            assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
            assertEquals(LAST_FACE_SKIPPED_FACES, loader.getSkippedFaces());
        }
    }

    /**
     * Checks that a last face declaring more indices than the file holds fails fast instead of reading past the
     * end of the file when triangulation is disabled (the ASCII reader cannot parse the empty word it returns at
     * the end of the file).
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    @Timeout(CORRUPT_FILE_TIMEOUT_SECONDS)
    void next_whenTriangulationIsDisabledAndLastFaceIsTruncated_throwsLoaderException(@TempDir final Path dir)
            throws Exception {
        final var file = dir.resolve("huge-last-face.ply").toFile();
        Files.writeString(file.toPath(), HUGE_LAST_FACE_PLY, StandardCharsets.US_ASCII);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setTriangulationEnabled(false);
            final var it = loader.load();

            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a face whose triangulated size overflows {@code int} is rejected as never fitting in a chunk
     * when duplicate vertices are allowed.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    @Timeout(CORRUPT_FILE_TIMEOUT_SECONDS)
    void next_whenTriangulatedSizeOverflowsWithDuplicates_throwsLoaderException(@TempDir final Path dir)
            throws Exception {
        final var file = dir.resolve("huge-face.ply").toFile();
        Files.writeString(file.toPath(), HUGE_FACE_OVERFLOW_PLY, StandardCharsets.US_ASCII);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, true)) {
            final var it = loader.load();

            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that loading fails on a polygon when triangulation is disabled and loading must not continue.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTriangulationIsDisabledAndNotContinuing_throwsLoaderException(final String format,
                                                                               @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1, 2}, {0, 1, 2, 3}})
                .write(dir, "disabled.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setTriangulationEnabled(false);
            loader.setContinueIfTriangulationError(false);
            final var it = loader.load();

            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a degenerate polygon is skipped and counted when loading continues after triangulation errors.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenPolygonIsDegenerateAndContinuing_skipsPolygon(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = writeFile(format, dir, "degenerate.ply", DEGENERATE_VERTICES, DEGENERATE_FACES);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            final var chunk = it.next();

            assertEquals(TRIANGLE_INDICES, chunk.getIndicesData().length);
            assertEquals(1L, loader.getSkippedFaces());
        }
    }

    /**
     * Checks that a degenerate polygon makes loading fail when loading must not continue after triangulation errors.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenPolygonIsDegenerateAndNotContinuing_throwsLoaderException(final String format,
                                                                           @TempDir final Path dir)
            throws Exception {
        final var file = writeFile(format, dir, "degenerate.ply", DEGENERATE_VERTICES, DEGENERATE_FACES);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setContinueIfTriangulationError(false);
            final var it = loader.load();

            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a polygon whose triangulated indices do not fit in a chunk, even though its vertices do, is
     * rejected when duplicate vertices are allowed.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTriangulatedPolygonNeverFitsWithDuplicates_throwsLoaderException(final String format,
                                                                                  @TempDir final Path dir)
            throws Exception {
        final var file = writeFile(format, dir, "never.ply", PENTAGON_VERTICES, new int[][]{{0, 1, 2, 3, 4}});

        try (final var loader = new LoaderPLY(file, PENTAGON_NOT_TRIANGULATED_MAX_VERTICES, true)) {
            final var it = loader.load();

            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a polygon that does not fit in the remaining room of a chunk starts a new chunk when duplicate
     * vertices are allowed.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTriangulatedPolygonDoesNotFitInChunkWithDuplicates_startsNewChunk(final String format,
                                                                                   @TempDir final Path dir)
            throws Exception {
        final var file = writeFile(format, dir, "new-chunk.ply", PENTAGON_VERTICES,
                new int[][]{{0, 1, 2}, {0, 1, 2, 3, 4}});

        final var chunks = loadAll(file, PENTAGON_TRIANGULATED_MAX_VERTICES, true);

        assertEquals(2, chunks.size());
        assertEquals(TRIANGLE_INDICES, chunks.get(0).getIndicesData().length);
        assertEquals(PENTAGON_INDICES, chunks.get(1).getIndicesData().length);
    }

    /**
     * Checks that a face with fewer than three indices is rejected.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceHasTwoIndices_throwsLoaderException(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1}, {0, 1, 2}})
                .write(dir, "two.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a face larger than the chunk is rejected.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceDoesNotFitInChunk_throwsLoaderException(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1, 2, 3}}).write(dir, "large.ply");

        try (final var loader = new LoaderPLY(file, SMALL_CHUNK_VERTICES, false)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a face referencing a missing vertex is rejected.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceIndexIsOutOfRange_throwsLoaderException(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[][]{{0, 1, 9}}).write(dir, "range.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a file truncated in the middle of the faces is rejected.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFileIsTruncated_throwsException(final String format, @TempDir final Path dir) throws Exception {
        final var bytes = new PLYTestFileBuilder(format).build();
        final var truncated = Arrays.copyOf(bytes, bytes.length - BYTES_TO_TRUNCATE * VALUE_BYTES);
        final var file = PLYTestFileBuilder.writeBytes(dir, "truncated.ply", truncated);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            assertThrows(Exception.class, it::next);
        }
    }

    /**
     * Checks that a file truncated in the middle of the vertices is rejected.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void load_whenFileEndsInsideVertices_throwsException(final String format, @TempDir final Path dir)
            throws Exception {
        final var bytes = new PLYTestFileBuilder(format).build();
        final var headerLength = new String(bytes, StandardCharsets.US_ASCII)
                .indexOf("end_header\n") + "end_header\n".length();
        final var truncated = Arrays.copyOf(bytes, headerLength + BYTES_TO_TRUNCATE);
        final var file = PLYTestFileBuilder.writeBytes(dir, "novertices.ply", truncated);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            assertThrows(Exception.class, () -> loader.load().next());
        }
    }

    /**
     * Checks that calling next when there are no more chunks fails.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException(@TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).write(dir, "done.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            it.next();
            assertFalse(it.hasNext());
            assertThrows(Exception.class, it::next);
        }
    }

    /**
     * Checks that ASCII values that cannot be parsed are rejected as a corrupted file.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenAsciiValueIsNotANumber_throwsException(@TempDir final Path dir) throws Exception {
        final var text = new String(new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).build(),
                StandardCharsets.US_ASCII).replace("\n3 0 1 2\n", "\n3 0 abc 2\n");
        final var file = PLYTestFileBuilder.writeText(dir, "nan.ply", text);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that ASCII coordinates that cannot be parsed are rejected for every data type.
     *
     * @param type data type name.
     * @param dir  temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("types")
    void next_whenAsciiCoordinateIsNotANumber_throwsLoaderException(final String type, @TempDir final Path dir)
            throws Exception {
        final var text = new String(new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).coordType(type).build(),
                StandardCharsets.US_ASCII).replace("end_header\n0", "end_header\nabc");
        final var file = PLYTestFileBuilder.writeText(dir, "badcoord.ply", text);

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            assertThrows(LoaderException.class, () -> loader.load().next());
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that unknown elements declared before the vertices are rejected, because no reader is set for
     * their properties.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenUnknownElementPrecedesVertices_throwsLoaderException(@TempDir final Path dir) throws Exception {
        final var original = new String(new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).build(),
                StandardCharsets.US_ASCII);
        final var text = original.replace("element vertex",
                        "element extra 2\nproperty float a\nproperty list uchar int b\nelement vertex")
                .replace("end_header\n", "end_header\n1.0 2 1 7\n2.0 3 7 8 9\n");
        final var file = PLYTestFileBuilder.writeText(dir, "extra.ply", text);

        try (final var loader = new LoaderPLY(file)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that scalar and list properties of faces located before and after the list of vertex indices are
     * discarded, so the stream stays aligned in every storage mode.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceHasExtraPropertiesAroundIndexList_returnsExpectedChunk(final String format,
                                                                              @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .leadingFaceScalar("flags", "uchar")
                .leadingFaceList("short_list", "uchar", "short", SHORT_LIST_LENGTH)
                .trailingFaceScalar("red", "uchar")
                .trailingFaceScalar("green", "uchar")
                .trailingFaceScalar("blue", "uchar")
                .trailingFaceList("long_list", "ushort", "float", LONG_LIST_LENGTH)
                .write(dir, "face-extras.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        assertArrayEquals(DEFAULT_COORDS, chunks.getFirst().getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(DEFAULT_INDICES, chunks.getFirst().getIndicesData());
    }

    /**
     * Checks that polygons having extra face properties are triangulated.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceWithExtraPropertiesIsQuad_triangulatesFace(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .faces(new int[][]{{0, 1, 2, 3}, {0, 1, 4}})
                .leadingFaceScalar("flags", "uchar")
                .trailingFaceList("long_list", "uchar", "int", LONG_LIST_LENGTH)
                .write(dir, "quad-extras.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertEquals(QUAD_INDICES + TRIANGLE_INDICES, chunk.getIndicesData().length);
    }

    /**
     * Checks that a face that does not fit in the chunk is read again in the next chunk when it has extra
     * properties before the list of vertex indices.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceWithExtraPropertiesDoesNotFit_returnsSeveralChunks(final String format,
                                                                          @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .leadingFaceScalar("flags", "uchar")
                .leadingFaceList("short_list", "uchar", "short", SHORT_LIST_LENGTH)
                .trailingFaceScalar("flags2", "short")
                .write(dir, "small-extras.ply");

        final var chunks = loadAll(file, SMALL_CHUNK_VERTICES, false);

        assertEquals(DEFAULT_INDICES.length / TRIANGLE_INDICES, chunks.size());
        for (final var chunk : chunks) {
            assertEquals(TRIANGLE_INDICES, chunk.getIndicesData().length);
        }
    }

    /**
     * Checks that polygons are skipped keeping the stream aligned when triangulation is disabled and faces have
     * extra properties after the list of vertex indices.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTriangulationIsDisabledAndFaceHasExtraProperties_skipsPolygons(final String format,
                                                                                  @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .faces(new int[][]{{0, 1, 2, 3}, {0, 1, 4}, {0, 1, 2, 3, 4}, {0, 2, 3}})
                .leadingFaceScalar("flags", "uchar")
                .trailingFaceList("long_list", "uchar", "int", LONG_LIST_LENGTH)
                .write(dir, "skip-extras.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            loader.setTriangulationEnabled(false);
            final var chunk = loader.load().next();

            assertArrayEquals(new int[]{0, 1, 2, 0, 3, 4}, chunk.getIndicesData());
            assertEquals(MIXED_SKIPPED_FACES, loader.getSkippedFaces());
        }
    }

    /**
     * Checks that a list of vertex indices named {@code vertex_index} is also supported.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenIndexListIsNamedVertexIndex_returnsExpectedChunk(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).indexListName("vertex_index").write(dir, "index.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(DEFAULT_INDICES, chunk.getIndicesData());
    }

    /**
     * Checks that faces without a list of vertex indices cannot be loaded.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void load_whenFacesHaveNoIndexList_throwsLoaderException(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).indexListName("something").write(dir, "noindex.ply");

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that vertex scalar properties that are not interpreted are skipped, so the interpreted ones are
     * still read properly.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenVertexHasUnknownScalars_skipsThem(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).colors("uchar", RGB_COMPONENTS).normals("float")
                .extraVertexScalars("float", "confidence", "intensity", "quality", "scalar_x")
                .write(dir, "scalars.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        checkDefaultChunk(chunks.getFirst(), RGB_COMPONENTS, true);
    }

    /**
     * Checks that a file without a face element is loaded as a point cloud.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenThereIsNoFaceElement_returnsPointCloud(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).withoutFaceElement().write(dir, "cloud.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
        assertNull(chunk.getIndicesData());
        assertFalse(chunk.isIndicesDataAvailable());
        assertFalse(chunk.isColorDataAvailable());
        assertEquals(0.0f, chunk.getMinX(), 0.0f);
        assertEquals(0.0f, chunk.getMinZ(), 0.0f);
        assertEquals(APEX_HEIGHT, chunk.getMaxX(), 0.0f);
        assertEquals(APEX_HEIGHT, chunk.getMaxY(), 0.0f);
        assertEquals(APEX_HEIGHT, chunk.getMaxZ(), 0.0f);
    }

    /**
     * Checks that a file whose face element has no instances is loaded as a point cloud.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceElementIsEmpty_returnsPointCloud(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(new int[0][]).write(dir, "empty-faces.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        assertArrayEquals(DEFAULT_COORDS, chunks.getFirst().getVerticesCoordinatesData(), 0.0f);
        assertNull(chunks.getFirst().getIndicesData());
    }

    /**
     * Checks that a point cloud having colors, normals and unknown properties is loaded.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenPointCloudHasColorsAndNormals_returnsThem(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).colors("uchar", RGBA_COMPONENTS).normals("float")
                .extraVertexScalars("float", "confidence").withoutFaceElement().write(dir, "cloud-data.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        checkPointCloudChunk(chunks.getFirst(), RGBA_COMPONENTS);
    }

    /**
     * Checks that a point cloud is split into several chunks of consecutive vertices.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenPointCloudDoesNotFitInChunk_returnsSeveralChunks(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).colors("uchar", RGB_COMPONENTS).normals("float")
                .withoutFaceElement().write(dir, "cloud-chunks.ply");

        final var chunks = loadAll(file, POINT_CLOUD_CHUNK_VERTICES, false);

        assertEquals(POINT_CLOUD_CHUNKS, chunks.size());
        final var coords = new ArrayList<Float>();
        for (final var chunk : chunks) {
            assertNull(chunk.getIndicesData());
            assertEquals(chunk.getVerticesCoordinatesData().length, chunk.getNormalsData().length);
            assertEquals(chunk.getVerticesCoordinatesData().length, chunk.getColorData().length);
            for (final var coord : chunk.getVerticesCoordinatesData()) {
                coords.add(coord);
            }
        }
        assertEquals(N_DEFAULT_VERTICES * COORDINATES_PER_VERTEX, coords.size());
        for (var i = 0; i < DEFAULT_COORDS.length; i++) {
            assertEquals(DEFAULT_COORDS[i], coords.get(i), 0.0f);
        }

        // bounding box of the chunks only takes into account their own vertices
        assertEquals(APEX_HEIGHT, chunks.getFirst().getMaxX(), 0.0f);
        assertEquals(0.0f, chunks.getFirst().getMaxY(), 0.0f);
        assertEquals(APEX_HEIGHT, chunks.getLast().getMaxZ(), 0.0f);
        assertEquals(POINT_CLOUD_LAST_MIN_X, chunks.getLast().getMinX(), 0.0f);
    }

    /**
     * Checks that loading a point cloud notifies the end once, reports valid progress and unlocks the loader.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenPointCloudIsListened_notifiesEndOnceAndUnlocks(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).withoutFaceElement().write(dir, "cloud-listener.ply");
        final var listener = createLockCheckingListener();

        try (final var loader = new LoaderPLY(file, POINT_CLOUD_CHUNK_VERTICES, false)) {
            loader.setListener(listener);

            final var it = loader.load();
            var count = 0;
            while (it.hasNext()) {
                it.next();
                count++;
            }

            assertEquals(POINT_CLOUD_CHUNKS, count);
            assertFalse(it.hasNext());
            verify(listener, times(1)).onLoadStart(loader);
            verify(listener, times(1)).onLoadEnd(loader);
            verify(listener, atLeastOnce()).onLoadProgressChange(any(), anyFloat());
            assertFalse(loader.isLocked());
            assertThrows(NotAvailableException.class, it::next);
        }
    }

    /**
     * Checks that a point cloud truncated inside its vertices cannot be loaded and the loader is unlocked.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenPointCloudIsTruncated_throwsException(final String format, @TempDir final Path dir)
            throws Exception {
        final var bytes = new PLYTestFileBuilder(format).withoutFaceElement().build();
        final var file = PLYTestFileBuilder.writeBytes(dir, "cloud-truncated.ply",
                Arrays.copyOf(bytes, bytes.length - BYTES_TO_TRUNCATE * 2));

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            final var it = loader.load();
            assertThrows(Exception.class, it::next);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a file without vertices cannot be loaded.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenThereAreNoVertices_throwsLoaderException(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "novertices.ply", "ply\nformat ascii 1.0\n"
                + "element vertex 0\nproperty float x\nproperty float y\nproperty float z\nend_header\n");

        try (final var loader = new LoaderPLY(file)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a file without vertex element cannot be loaded.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenThereIsNoVertexElement_throwsLoaderException(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "novertexelement.ply", "ply\nformat ascii 1.0\n"
                + "element face 0\nproperty list uchar int vertex_indices\nend_header\n");

        try (final var loader = new LoaderPLY(file)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a point cloud is read after other elements located before the vertices.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenPointCloudHasEmptyFaceElementBeforeVertices_returnsPointCloud(@TempDir final Path dir)
            throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "facefirst.ply", "ply\nformat ascii 1.0\n"
                + "element face 0\nproperty list uchar int vertex_indices\n"
                + "element vertex 2\nproperty float x\nproperty float y\nproperty float z\nend_header\n"
                + "1 2 3\n4 5 6\n");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData(), 0.0f);
        assertNull(chunk.getIndicesData());
    }

    /**
     * Checks that a point cloud can be written with the binary writer and read back.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void write_whenPointCloudIsWrittenAsBinary_canBeReadBack(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).colors("uchar", RGB_COMPONENTS).normals("float")
                .withoutFaceElement().write(dir, "cloud-source.ply");
        final var binary = dir.resolve("cloud.bin").toFile();

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false);
             final var out = Files.newOutputStream(binary.toPath())) {
            new MeshWriterBinary(loader, out).write();
        }

        final var chunks = new ArrayList<DataChunk>();
        try (final var loader = new LoaderBinary(binary)) {
            final var it = loader.load();
            while (it.hasNext()) {
                chunks.add(it.next());
            }
        }

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
        assertNull(chunk.getIndicesData());
        assertEquals(RGB_COMPONENTS, chunk.getColorComponents());
        assertEquals(N_DEFAULT_VERTICES * RGB_COMPONENTS, chunk.getColorData().length);
        assertEquals(N_DEFAULT_VERTICES * COORDINATES_PER_VERTEX, chunk.getNormalsData().length);
    }

    /**
     * Checks that every supported pair of vertex property names is read as texture coordinates.
     *
     * @param format storage format name.
     * @param u      name of the horizontal coordinate.
     * @param v      name of the vertical coordinate.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndTextureNames")
    void next_whenVertexTextureNamesAreAPair_returnsTextureCoordinates(final String format, final String u,
                                                                        final String v, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).texture("float").textureNames(u, v)
                .write(dir, "texture.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        final var expected = new float[N_DEFAULT_VERTICES * TEXTURE_COORDS_PER_VERTEX];
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            expected[TEXTURE_COORDS_PER_VERTEX * i] = VERTEX_TEXTURE_U;
            expected[TEXTURE_COORDS_PER_VERTEX * i + 1] = VERTEX_TEXTURE_V;
        }
        assertArrayEquals(expected, chunk.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Checks that vertex texture coordinates are ignored when only one name of a pair is present.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenVertexTextureNamesAreNotAPair_returnsNoTextureCoordinates(final String format,
                                                                             @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).texture("float").textureNames("u", "t")
                .write(dir, "unpaired.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertFalse(chunk.isTextureCoordinatesDataAvailable());
        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Checks that {@code diffuse_*} properties are read as colors when there are no {@code red}, {@code green} and
     * {@code blue} properties.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenOnlyDiffuseColorsArePresent_returnsDiffuseColors(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).diffuseColors("uchar").write(dir, "diffuse.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertEquals(RGB_COMPONENTS, chunk.getColorComponents());
        final var colors = chunk.getColorData();
        assertEquals(N_DEFAULT_VERTICES * RGB_COMPONENTS, colors.length);
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            assertEquals(PLYTestFileBuilder.DIFFUSE_RED, colors[RGB_COMPONENTS * i]);
            assertEquals(PLYTestFileBuilder.DIFFUSE_GREEN, colors[RGB_COMPONENTS * i + 1]);
            assertEquals(PLYTestFileBuilder.DIFFUSE_BLUE, colors[RGB_COMPONENTS * i + 2]);
        }
    }

    /**
     * Checks that {@code red}, {@code green} and {@code blue} win over {@code diffuse_*} properties, and that
     * color components are counted once.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenDiffuseAndPlainColorsArePresent_returnsPlainColors(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).colors("uchar", RGB_COMPONENTS).diffuseColors("float")
                .write(dir, "both.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertEquals(RGB_COMPONENTS, chunk.getColorComponents());
        final var colors = chunk.getColorData();
        assertEquals(N_DEFAULT_VERTICES * RGB_COMPONENTS, colors.length);
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            assertEquals(PLYTestFileBuilder.RED, colors[RGB_COMPONENTS * i]);
            assertEquals(PLYTestFileBuilder.GREEN, colors[RGB_COMPONENTS * i + 1]);
            assertEquals(PLYTestFileBuilder.BLUE, colors[RGB_COMPONENTS * i + 2]);
        }
    }

    /**
     * Checks that face texture coordinates without UV seams share vertices, win over the vertex texture
     * coordinates, and can be placed before or after the list of vertex indices.
     *
     * @param format  storage format name.
     * @param leading true if the texture coordinates are before the list of vertex indices.
     * @param dir     temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndPositions")
    void next_whenFaceTexcoordsHaveNoSeam_sharesVertices(final String format, final boolean leading,
                                                          @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).texture("float")
                .faceValues("texcoord", "uchar", "float", NO_SEAM_TEXCOORDS, leading).write(dir, "no-seam.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(DEFAULT_INDICES, chunk.getIndicesData());
        assertArrayEquals(DEFAULT_TEXTURE_COORDS, chunk.getTextureCoordinatesData(), 0.0f);
    }

    /**
     * Checks that a vertex is repeated when it has different face texture coordinates (a UV seam).
     *
     * @param format  storage format name.
     * @param leading true if the texture coordinates are before the list of vertex indices.
     * @param dir     temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndPositions")
    void next_whenFaceTexcoordsHaveUvSeam_repeatsSeamVertex(final String format, final boolean leading,
                                                             @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .faceValues("texcoord", "uchar", "float", SEAM_TEXCOORDS, leading).write(dir, "seam.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new float[]{0, 0, 0, 10, 0, 0, 10, 10, 0, 0, 10, 0, 0, 0, 0, 5, 5, 10},
                chunk.getVerticesCoordinatesData(), 0.0f);
        assertEquals(SEAM_VERTICES * COORDINATES_PER_VERTEX, chunk.getVerticesCoordinatesData().length);
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3, 4, 1, 5}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1, 0, 1, 1, 1, 0.5f, 0.5f},
                chunk.getTextureCoordinatesData(), 0.0f);
    }

    /**
     * Checks that every corner gets its own vertex when duplicates are allowed.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceTexcoordsAndDuplicatesAreAllowed_keepsOneVertexPerCorner(final String format,
                                                                                @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format)
                .faceValues("texcoord", "uchar", "float", SEAM_TEXCOORDS, false).write(dir, "dup-seam.ply");

        final var chunk = loadAll(file, MAX_VERTICES, true).getFirst();

        assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5, 6, 7, 8}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 0.5f, 0.5f},
                chunk.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new float[]{0, 0, 0, 10, 0, 0, 10, 10, 0, 0, 0, 0, 10, 10, 0, 0, 10, 0, 0, 0, 0,
                10, 0, 0, 5, 5, 10}, chunk.getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Checks that a face whose texture coordinate list has a wrong length gets 0, 0 on its corners.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenFaceTexcoordsHaveWrongLength_usesZeroTextureCoordinates(final String format,
                                                                           @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).texture("float")
                .faceValues("texcoord", "uchar", "float", WRONG_LENGTH_TEXCOORDS, false)
                .write(dir, "wrong-length.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertArrayEquals(new int[]{0, 1, 2, 0, 3, 4, 0, 1, 5}, chunk.getIndicesData());
        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1, 0, 0, 0, 0, 0.5f, 0.5f},
                chunk.getTextureCoordinatesData(), 0.0f);
        assertArrayEquals(new float[]{0, 0, 0, 10, 0, 0, 10, 10, 0, 10, 10, 0, 0, 10, 0, 5, 5, 10},
                chunk.getVerticesCoordinatesData(), 0.0f);
    }

    /**
     * Checks that the corners of a triangulated quad keep their face texture coordinates.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenQuadHasFaceTexcoords_keepsTextureCoordinatesOfEachCorner(final String format,
                                                                            @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(QUAD_FACE)
                .faceValues("texcoord", "uchar", "float", QUAD_TEXCOORDS, true).write(dir, "quad.ply");

        final var chunk = loadAll(file, MAX_VERTICES, false).getFirst();

        assertEquals(QUAD_INDICES, chunk.getIndicesData().length);
        final var coords = chunk.getVerticesCoordinatesData();
        final var texture = chunk.getTextureCoordinatesData();
        assertEquals(QUAD_FACE[0].length * TEXTURE_COORDS_PER_VERTEX, texture.length);
        for (var i = 0; i < QUAD_FACE[0].length; i++) {
            // the planar square has its corners at 0 and 10, which are the texture coordinates 0 and 1
            assertEquals(coords[COORDINATES_PER_VERTEX * i] / 10.0f, texture[TEXTURE_COORDS_PER_VERTEX * i], 0.0f);
            assertEquals(coords[COORDINATES_PER_VERTEX * i + 1] / 10.0f,
                    texture[TEXTURE_COORDS_PER_VERTEX * i + 1], 0.0f);
        }
    }

    /**
     * Checks that a triangulated quad has a vertex for each corner of its triangles when duplicates are allowed.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenQuadHasFaceTexcoordsAndDuplicatesAreAllowed_keepsTextureCoordinatesOfEachCorner(
            final String format, @TempDir final Path dir) throws Exception {
        final var file = new PLYTestFileBuilder(format).faces(QUAD_FACE)
                .faceValues("texcoord", "uchar", "float", QUAD_TEXCOORDS, false).write(dir, "quad-dup.ply");

        final var chunk = loadAll(file, MAX_VERTICES, true).getFirst();

        assertEquals(QUAD_INDICES, chunk.getIndicesData().length);
        final var coords = chunk.getVerticesCoordinatesData();
        final var texture = chunk.getTextureCoordinatesData();
        assertEquals(QUAD_INDICES * TEXTURE_COORDS_PER_VERTEX, texture.length);
        for (var i = 0; i < QUAD_INDICES; i++) {
            assertEquals(coords[COORDINATES_PER_VERTEX * i] / 10.0f, texture[TEXTURE_COORDS_PER_VERTEX * i], 0.0f);
            assertEquals(coords[COORDINATES_PER_VERTEX * i + 1] / 10.0f,
                    texture[TEXTURE_COORDS_PER_VERTEX * i + 1], 0.0f);
        }
    }

    /**
     * Checks that a {@code TextureFile} comment becomes the diffuse texture map of the material of the chunk.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenOneTextureFileComment_setsMaterialWithDiffuseTexture(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).comment("something else").comment(FIRST_TEXTURE_COMMENT)
                .write(dir, "one-texture.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        final var material = chunks.getFirst().getMaterial();
        assertEquals(0, material.getId());
        assertTrue(material.isDiffuseTextureMapAvailable());
        assertEquals(FIRST_TEXTURE, material.getDiffuseTextureMap().getFileName());
        assertEquals(0, material.getDiffuseTextureMap().getId());
    }

    /**
     * Checks that a file without {@code TextureFile} comments has no material.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenThereIsNoTextureFileComment_setsNoMaterial(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).comment("TextureFileNot a texture")
                .write(dir, "no-texture.ply");

        assertFalse(loadAll(file, MAX_VERTICES, false).getFirst().isMaterialAvailable());
    }

    /**
     * Checks that the name of a texture file can have spaces.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTextureFileNameHasSpaces_keepsWholeName(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).comment(SECOND_TEXTURE_COMMENT)
                .write(dir, "spaces.ply");

        final var material = loadAll(file, MAX_VERTICES, false).getFirst().getMaterial();

        assertEquals(SECOND_TEXTURE, material.getDiffuseTextureMap().getFileName());
    }

    /**
     * Checks that a change of the face {@code texnumber} starts a new chunk with the material of the texture.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenSeveralTexturesAndTextureNumberChanges_startsNewChunk(final String format,
                                                                         @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).comment(FIRST_TEXTURE_COMMENT)
                .comment(SECOND_TEXTURE_COMMENT).faceValues("texnumber", null, "int", TEXTURE_NUMBERS, true)
                .write(dir, "two-textures.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(2, chunks.size());
        final var first = chunks.get(0);
        final var second = chunks.get(1);
        assertEquals(FIRST_TEXTURE_CHUNK_VERTICES * COORDINATES_PER_VERTEX,
                first.getVerticesCoordinatesData().length);
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, first.getIndicesData());
        assertEquals(SECOND_TEXTURE_CHUNK_VERTICES * COORDINATES_PER_VERTEX,
                second.getVerticesCoordinatesData().length);
        assertArrayEquals(new int[]{0, 1, 2}, second.getIndicesData());
        assertEquals(0, first.getMaterial().getId());
        assertEquals(FIRST_TEXTURE, first.getMaterial().getDiffuseTextureMap().getFileName());
        assertEquals(1, second.getMaterial().getId());
        assertEquals(SECOND_TEXTURE, second.getMaterial().getDiffuseTextureMap().getFileName());
        assertEquals(1, second.getMaterial().getDiffuseTextureMap().getId());
    }

    /**
     * Checks that the texture number can be placed after the list of vertex indices.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void next_whenTextureNumberIsAfterIndices_startsNewChunk(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).comment(FIRST_TEXTURE_COMMENT)
                .comment(SECOND_TEXTURE_COMMENT).faceValues("texnumber", null, "uchar", TEXTURE_NUMBERS, false)
                .write(dir, "two-textures-after.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(2, chunks.size());
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunks.get(0).getIndicesData());
        assertArrayEquals(new int[]{0, 1, 2}, chunks.get(1).getIndicesData());
        assertEquals(0, chunks.get(0).getMaterial().getId());
        assertEquals(1, chunks.get(1).getMaterial().getId());
    }

    /**
     * Checks that an invalid texture number gives a chunk without material.
     *
     * @param format        storage format name.
     * @param textureNumber invalid texture number.
     * @param dir           temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formatsAndInvalidTextureNumbers")
    void next_whenTextureNumberIsInvalid_setsChunkWithoutMaterial(final String format, final int textureNumber,
                                                                   @TempDir final Path dir) throws Exception {
        final var numbers = new double[][]{{0}, {0}, {textureNumber}};
        final var file = new PLYTestFileBuilder(format).comment(FIRST_TEXTURE_COMMENT)
                .comment(SECOND_TEXTURE_COMMENT).faceValues("texnumber", null, "int", numbers, true)
                .write(dir, "invalid-number.ply");

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(2, chunks.size());
        assertEquals(0, chunks.get(0).getMaterial().getId());
        assertFalse(chunks.get(1).isMaterialAvailable());
    }

    /**
     * Checks that a textured file written without a listener does not refer to a texture that is not in the output.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void write_whenTexturedAndNoListener_omitsTextureReference(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = new PLYTestFileBuilder(format).comment(FIRST_TEXTURE_COMMENT)
                .faceValues("texcoord", "uchar", "float", SEAM_TEXCOORDS, false).write(dir, "textured.ply");
        final var binary = dir.resolve("textured.bin").toFile();
        final var json = new ByteArrayOutputStream();

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false);
             final var out = Files.newOutputStream(binary.toPath())) {
            new MeshWriterBinary(loader, out).write();
        }
        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            new MeshWriterJson(loader, json).write();
        }

        assertTrue(json.size() > 0);
        assertFalse(json.toString(StandardCharsets.UTF_8).contains(DIFFUSE_TEXTURE_KEY));
        try (final var loader = new LoaderBinary(binary)) {
            final var chunk = loader.load().next();
            assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1, 0, 1, 1, 1, 0.5f, 0.5f},
                    chunk.getTextureCoordinatesData(), 0.0f);
            assertTrue(chunk.isMaterialAvailable());
            assertFalse(chunk.getMaterial().isDiffuseTextureMapAvailable());
        }
    }

    /**
     * Checks that the JSON writer embeds the texture provided by the listener.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void write_whenTexturedAndJson_embedsTexture(final String format, @TempDir final Path dir) throws Exception {
        final var file = writeTexturedFile(format, dir);
        final var image = PLYTestFileBuilder.writeBytes(dir, FIRST_TEXTURE, TEXTURE_DATA);
        final var listener = createTextureListener(image, true);
        final var json = new ByteArrayOutputStream();

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
            new MeshWriterJson(loader, json, listener).write();
        }

        final var text = json.toString(StandardCharsets.UTF_8);
        assertTrue(text.startsWith("{\"textures\":[{\"id\":0,"));
        assertTrue(text.contains("\"data\":\"" + Base64.getEncoder().encodeToString(TEXTURE_DATA) + "\""));
        assertTrue(text.contains(DIFFUSE_TEXTURE_KEY + "0"));
        verify(listener).onDidValidateTexture(any(), eq(image));
    }

    /**
     * Checks that a texture embedded by the binary writer is read back.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void write_whenTexturedAndBinary_textureIsReadBack(final String format, @TempDir final Path dir)
            throws Exception {
        final var file = writeTexturedFile(format, dir);
        final var image = PLYTestFileBuilder.writeBytes(dir, FIRST_TEXTURE, TEXTURE_DATA);
        final var binary = dir.resolve("textured.bin").toFile();
        final var copy = dir.resolve("copy.jpg").toFile();

        try (final var loader = new LoaderPLY(file, MAX_VERTICES, false);
             final var out = Files.newOutputStream(binary.toPath())) {
            new MeshWriterBinary(loader, out, createTextureListener(image, true)).write();
        }

        final var binaryListener = mock(LoaderListenerBinary.class);
        doReturn(copy).when(binaryListener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(binaryListener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        try (final var loader = new LoaderBinary(binary, binaryListener)) {
            final var chunk = loader.load().next();
            assertEquals(0, chunk.getMaterial().getDiffuseTextureMap().getId());
            assertArrayEquals(TEXTURE_DATA, Files.readAllBytes(copy.toPath()));
        }
    }

    /**
     * Checks that a texture is omitted when the listener provides no file, a missing file or an invalid texture.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void write_whenTextureIsNotUsable_omitsTexture(@TempDir final Path dir) throws Exception {
        final var file = writeTexturedFile(PLYTestFileBuilder.ASCII, dir);
        final var image = PLYTestFileBuilder.writeBytes(dir, FIRST_TEXTURE, TEXTURE_DATA);
        final var missing = dir.resolve("missing.jpg").toFile();

        for (final var listener : List.of(createTextureListener(null, true), createTextureListener(missing, true),
                createTextureListener(image, false))) {
            final var json = new ByteArrayOutputStream();
            try (final var loader = new LoaderPLY(file, MAX_VERTICES, false)) {
                new MeshWriterJson(loader, json, listener).write();
            }

            final var text = json.toString(StandardCharsets.UTF_8);
            assertTrue(text.startsWith("{\"textures\":[],"));
            assertFalse(text.contains(DIFFUSE_TEXTURE_KEY));
        }
    }

    /**
     * Checks that a file with triangle strips and no faces fails instead of being loaded as a point cloud.
     *
     * @param faceElement face element of the header, may be empty.
     * @param dir         temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "element face 0\nproperty list uchar int vertex_indices\n"})
    void load_whenTriangleStripsWithoutFaces_throwsLoaderException(final String faceElement,
                                                                   @TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "strips.ply", stripsFile(faceElement, 1)
                + "4 0 1 2 -1\n");

        try (final var loader = new LoaderPLY(file)) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a file declaring 0 triangle strips is still a point cloud.
     *
     * @param dir temporary directory.
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenTriangleStripsElementIsEmpty_returnsPointCloud(@TempDir final Path dir) throws Exception {
        final var file = PLYTestFileBuilder.writeText(dir, "noStrips.ply", stripsFile("", 0));

        final var chunks = loadAll(file, MAX_VERTICES, false);

        assertEquals(1, chunks.size());
        assertFalse(chunks.getFirst().isIndicesDataAvailable());
    }

    /**
     * Builds the header and the vertices of an ASCII file with triangle strips.
     *
     * @param faceElement face element of the header, may be empty.
     * @param strips      number of triangle strips declared.
     * @return file content.
     */
    private static String stripsFile(final String faceElement, final int strips) {
        return "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\nproperty float z\n"
                + faceElement + "element tristrips " + strips + "\nproperty list int int vertex_indices\n"
                + "end_header\n0 0 0\n1 0 0\n0 1 0\n";
    }

    /**
     * Writes a file that has one texture and texture coordinates.
     *
     * @param format storage format name.
     * @param dir    temporary directory.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private static File writeTexturedFile(final String format, final Path dir) throws IOException {
        return new PLYTestFileBuilder(format).comment(FIRST_TEXTURE_COMMENT)
                .faceValues("texcoord", "uchar", "float", SEAM_TEXCOORDS, false).write(dir, "textured.ply");
    }

    /**
     * Creates a writer listener that provides the image of every texture.
     *
     * @param image image file, or null to provide none.
     * @param valid true to mark textures as valid, false otherwise.
     * @return listener.
     */
    private static MeshWriterListener createTextureListener(final File image, final boolean valid) {
        final var listener = mock(MeshWriterListener.class);
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(valid);
            return image;
        }).when(listener).onValidateTexture(any(), any());
        return listener;
    }

    /**
     * Provides all combinations of storage format and pair of names of vertex texture coordinates.
     *
     * @return arguments.
     */
    private static Stream<Arguments> formatsAndTextureNames() {
        return formats().flatMap(format -> Stream.of(Arguments.of(format, "u", "v"),
                Arguments.of(format, "s", "t"), Arguments.of(format, "texture_u", "texture_v")));
    }

    /**
     * Provides all combinations of storage format and position of a face property relative to the list of vertex
     * indices.
     *
     * @return arguments, where the second one is true for a property before the list.
     */
    private static Stream<Arguments> formatsAndPositions() {
        return formats().flatMap(format -> Stream.of(Arguments.of(format, true), Arguments.of(format, false)));
    }

    /**
     * Provides all combinations of storage format and invalid texture number.
     *
     * @return arguments.
     */
    private static Stream<Arguments> formatsAndInvalidTextureNumbers() {
        return formats().flatMap(format -> Stream.of(Arguments.of(format, INVALID_TEXTURE_NUMBER),
                Arguments.of(format, -1)));
    }

    /**
     * Provides the supported storage formats.
     *
     * @return storage formats.
     */
    private static Stream<String> formats() {
        return Stream.of(PLYTestFileBuilder.ASCII, PLYTestFileBuilder.LITTLE, PLYTestFileBuilder.BIG);
    }

    /**
     * Provides all data types.
     *
     * @return data type names.
     */
    private static Stream<String> types() {
        return PLYTestFileBuilder.TYPES.stream();
    }

    /**
     * Provides all combinations of storage format and data type.
     *
     * @return arguments.
     */
    private static Stream<Arguments> formatsAndTypes() {
        return formats().flatMap(format -> PLYTestFileBuilder.TYPES.stream()
                .map(type -> Arguments.of(format, type)));
    }

    /**
     * Provides all combinations of storage format and triangulator method.
     *
     * @return arguments.
     */
    private static Stream<Arguments> formatsAndMethods() {
        return formats().flatMap(format -> Stream.of(TriangulatorMethod.values())
                .map(method -> Arguments.of(format, method)));
    }

    /**
     * Writes a PLY file having provided vertices (as float coordinates) and faces (as uchar counts and int
     * indices).
     *
     * @param format   storage format name.
     * @param dir      temporary directory.
     * @param name     file name.
     * @param vertices vertices of the file.
     * @param faces    faces of the file.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private static File writeFile(final String format, final Path dir, final String name,
                                  final double[][] vertices, final int[][] faces) throws IOException {
        final var ascii = PLYTestFileBuilder.ASCII.equals(format);
        final var header = "ply\nformat " + format + " 1.0\nelement vertex " + vertices.length
                + "\nproperty float x\nproperty float y\nproperty float z\nelement face " + faces.length
                + "\nproperty list uchar int vertex_indices\nend_header\n";

        if (ascii) {
            final var text = new StringBuilder(header);
            for (final var vertex : vertices) {
                text.append(vertex[0]).append(' ').append(vertex[1]).append(' ').append(vertex[2]).append('\n');
            }
            for (final var face : faces) {
                text.append(face.length);
                for (final var index : face) {
                    text.append(' ').append(index);
                }
                text.append('\n');
            }
            return PLYTestFileBuilder.writeText(dir, name, text.toString());
        }

        final var order = PLYTestFileBuilder.BIG.equals(format) ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN;
        final var headerBytes = header.getBytes(StandardCharsets.US_ASCII);
        final var buffer = ByteBuffer.allocate(headerBytes.length + vertices.length * COORDINATES_PER_VERTEX
                * VALUE_BYTES + Arrays.stream(faces).mapToInt(face -> 1 + face.length * VALUE_BYTES).sum())
                .order(order);
        buffer.put(headerBytes);
        for (final var vertex : vertices) {
            for (var i = 0; i < COORDINATES_PER_VERTEX; i++) {
                buffer.putFloat((float) vertex[i]);
            }
        }
        for (final var face : faces) {
            buffer.put((byte) face.length);
            for (final var index : face) {
                buffer.putInt(index);
            }
        }
        return PLYTestFileBuilder.writeBytes(dir, name, buffer.array());
    }

    /**
     * Computes the area of a triangle of a chunk.
     *
     * @param coords coordinates of the vertices of the chunk.
     * @param a      index of the first vertex.
     * @param b      index of the second vertex.
     * @param c      index of the third vertex.
     * @return area of the triangle.
     */
    private static double triangleArea(final float[] coords, final int a, final int b, final int c) {
        final var abx = coords[b * COORDINATES_PER_VERTEX] - coords[a * COORDINATES_PER_VERTEX];
        final var aby = coords[b * COORDINATES_PER_VERTEX + 1] - coords[a * COORDINATES_PER_VERTEX + 1];
        final var abz = coords[b * COORDINATES_PER_VERTEX + 2] - coords[a * COORDINATES_PER_VERTEX + 2];
        final var acx = coords[c * COORDINATES_PER_VERTEX] - coords[a * COORDINATES_PER_VERTEX];
        final var acy = coords[c * COORDINATES_PER_VERTEX + 1] - coords[a * COORDINATES_PER_VERTEX + 1];
        final var acz = coords[c * COORDINATES_PER_VERTEX + 2] - coords[a * COORDINATES_PER_VERTEX + 2];
        final var x = aby * acz - abz * acy;
        final var y = abz * acx - abx * acz;
        final var z = abx * acy - aby * acx;
        return Math.sqrt((double) x * x + (double) y * y + (double) z * z) / 2.0;
    }

    /**
     * Loads all chunks of a file.
     *
     * @param file                    file to be loaded.
     * @param maxVerticesInChunk      maximum number of vertices in a chunk.
     * @param allowDuplicateVertices  true to allow duplicate vertices in a chunk.
     * @return loaded chunks.
     * @throws Exception if any error occurs.
     */
    private static List<DataChunk> loadAll(final File file, final int maxVerticesInChunk,
                                           final boolean allowDuplicateVertices) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        try (final var loader = new LoaderPLY(file, maxVerticesInChunk, allowDuplicateVertices)) {
            final var it = loader.load();
            while (it.hasNext()) {
                chunks.add(it.next());
            }
        }
        return chunks;
    }

    /**
     * Loads all chunks of a file while a listener checks that the loader is locked every time it is notified, and
     * keeps the loader and listener to be verified later without loading the file again.
     *
     * @param file                   file to be loaded.
     * @param maxVerticesInChunk     maximum number of vertices in a chunk.
     * @param allowDuplicateVertices true to allow duplicate vertices in a chunk.
     * @return loaded chunks.
     * @throws Exception if any error occurs.
     */
    private static List<DataChunk> loadAllListened(final File file, final int maxVerticesInChunk,
                                                   final boolean allowDuplicateVertices) throws Exception {
        final var listener = createLockCheckingListener();
        final var chunks = new ArrayList<DataChunk>();
        try (final var loader = new LoaderPLY(file, maxVerticesInChunk, allowDuplicateVertices)) {
            loader.setListener(listener);
            final var it = loader.load();
            while (it.hasNext()) {
                chunks.add(it.next());
            }
            LISTENED.put(file, new ListenedLoad(loader, listener));
        }
        return chunks;
    }

    /**
     * Checks that a chunk contains the data generated by default by {@link PLYTestFileBuilder}.
     *
     * @param chunk      chunk to be checked.
     * @param components number of color components.
     * @param checkBlue  true to check blue component (int typed blue components are not read by the loader).
     */
    private static void checkDefaultChunk(final DataChunk chunk, final int components,
                                          final boolean checkBlue) {
        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
        assertArrayEquals(DEFAULT_INDICES, chunk.getIndicesData());

        final var normals = chunk.getNormalsData();
        assertEquals(N_DEFAULT_VERTICES * COORDINATES_PER_VERTEX, normals.length);
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            assertEquals(0.0f, normals[3 * i], 0.0f);
            assertEquals(0.0f, normals[3 * i + 1], 0.0f);
            assertEquals(1.0f, normals[3 * i + 2], 0.0f);
        }

        assertEquals(components, chunk.getColorComponents());
        final var colors = chunk.getColorData();
        assertEquals(N_DEFAULT_VERTICES * components, colors.length);
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            assertEquals(PLYTestFileBuilder.RED, colors[components * i]);
            assertEquals(PLYTestFileBuilder.GREEN, colors[components * i + 1]);
            if (checkBlue) {
                assertEquals(PLYTestFileBuilder.BLUE, colors[components * i + 2]);
            }
            if (components == RGBA_COMPONENTS) {
                assertEquals(PLYTestFileBuilder.ALPHA, colors[components * i + 3]);
            }
        }

        assertEquals(0.0f, chunk.getMinX(), 0.0f);
        assertEquals(APEX_HEIGHT, chunk.getMaxZ(), 0.0f);
    }

    /**
     * Checks that a chunk contains the point cloud generated by default by {@link PLYTestFileBuilder}, with
     * normals and colors but without indices.
     *
     * @param chunk      chunk to be checked.
     * @param components number of color components.
     */
    private static void checkPointCloudChunk(final DataChunk chunk, final int components) {
        assertArrayEquals(DEFAULT_COORDS, chunk.getVerticesCoordinatesData(), 0.0f);
        assertNull(chunk.getIndicesData());

        final var normals = chunk.getNormalsData();
        assertEquals(N_DEFAULT_VERTICES * COORDINATES_PER_VERTEX, normals.length);
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            assertEquals(0.0f, normals[3 * i], 0.0f);
            assertEquals(0.0f, normals[3 * i + 1], 0.0f);
            assertEquals(1.0f, normals[3 * i + 2], 0.0f);
        }

        assertEquals(components, chunk.getColorComponents());
        final var colors = chunk.getColorData();
        assertEquals(N_DEFAULT_VERTICES * components, colors.length);
        for (var i = 0; i < N_DEFAULT_VERTICES; i++) {
            assertEquals(PLYTestFileBuilder.RED, colors[components * i]);
            assertEquals(PLYTestFileBuilder.GREEN, colors[components * i + 1]);
            assertEquals(PLYTestFileBuilder.BLUE, colors[components * i + 2]);
            if (components == RGBA_COMPONENTS) {
                assertEquals(PLYTestFileBuilder.ALPHA, colors[components * i + 3]);
            }
        }
    }

    /**
     * Provides every constructor of the loader with its expected configuration.
     *
     * @return constructors.
     */
    private static Stream<ConstructorCase> constructors() {
        return Stream.of(
                new ConstructorCase("()",
                        (f, l) -> new LoaderPLY(),
                        false, false, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(maxVerticesInChunk)",
                        (f, l) -> new LoaderPLY(MAX_VERTICES_IN_CHUNK),
                        false, false, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new LoaderPLY(MAX_VERTICES_IN_CHUNK, true),
                        false, false, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        false, false, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                new ConstructorCase("(file)",
                        (f, l) -> new LoaderPLY(f),
                        true, false, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, maxVerticesInChunk)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK),
                        true, false, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK, true),
                        true, false, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(file, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        true, false, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                new ConstructorCase("(listener)",
                        (f, l) -> new LoaderPLY(l),
                        false, true, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(listener, maxVerticesInChunk)",
                        (f, l) -> new LoaderPLY(l, MAX_VERTICES_IN_CHUNK),
                        false, true, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(listener, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new LoaderPLY(l, MAX_VERTICES_IN_CHUNK, true),
                        false, true, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(listener, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(l, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                        false, true, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
                new ConstructorCase("(file, listener)",
                        (f, l) -> new LoaderPLY(f, l),
                        true, true, DEFAULT_MAX_VERTICES, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, listener, maxVerticesInChunk)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK),
                        true, true, MAX_VERTICES_IN_CHUNK, DEFAULT_ALLOW_DUPLICATES, DEFAULT_STREAMS),
                new ConstructorCase("(file, listener, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK, true),
                        true, true, MAX_VERTICES_IN_CHUNK, true, DEFAULT_STREAMS),
                new ConstructorCase("(file, listener, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS),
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
                        (f, l) -> new LoaderPLY(0)),
                new ConstructorCall("(0, allowDuplicates)",
                        (f, l) -> new LoaderPLY(0, true)),
                new ConstructorCall("(0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new LoaderPLY(MAX_VERTICES_IN_CHUNK, true, 0)),
                new ConstructorCall("(file, 0)",
                        (f, l) -> new LoaderPLY(f, 0)),
                new ConstructorCall("(file, 0, allowDuplicates)",
                        (f, l) -> new LoaderPLY(f, 0, true)),
                new ConstructorCall("(file, 0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(f, 0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(file, maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK, true, 0)),
                new ConstructorCall("(listener, 0)",
                        (f, l) -> new LoaderPLY(l, 0)),
                new ConstructorCall("(listener, 0, allowDuplicates)",
                        (f, l) -> new LoaderPLY(l, 0, true)),
                new ConstructorCall("(listener, 0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(l, 0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(listener, maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new LoaderPLY(l, MAX_VERTICES_IN_CHUNK, true, 0)),
                new ConstructorCall("(file, listener, 0)",
                        (f, l) -> new LoaderPLY(f, l, 0)),
                new ConstructorCall("(file, listener, 0, allowDuplicates)",
                        (f, l) -> new LoaderPLY(f, l, 0, true)),
                new ConstructorCall("(file, listener, 0, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(f, l, 0, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(file, listener, maxVerticesInChunk, allowDuplicates, 0)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK, true, 0)));
    }

    /**
     * Provides the constructor calls that receive a file.
     *
     * @return constructor calls.
     */
    private static Stream<ConstructorCall> fileConstructors() {
        return Stream.of(                new ConstructorCall("(file)",
                        (f, l) -> new LoaderPLY(f)),
                new ConstructorCall("(file, maxVerticesInChunk)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK)),
                new ConstructorCall("(file, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK, true)),
                new ConstructorCall("(file, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(f, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS)),
                new ConstructorCall("(file, listener)",
                        (f, l) -> new LoaderPLY(f, l)),
                new ConstructorCall("(file, listener, maxVerticesInChunk)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK)),
                new ConstructorCall("(file, listener, maxVerticesInChunk, allowDuplicates)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK, true)),
                new ConstructorCall("(file, listener, maxVerticesInChunk, allowDuplicates, maxStreamPositions)",
                        (f, l) -> new LoaderPLY(f, l, MAX_VERTICES_IN_CHUNK, true, MAX_STREAM_POSITIONS)));
    }

    /**
     * Provides real files using every storage mode.
     *
     * @return files.
     */
    private static Stream<File> pilarFiles() {
        return Stream.of(PILAR_BIG, PILAR_LITTLE, PILAR_ASCII);
    }

    /**
     * Provides files with random vertices.
     *
     * @return files.
     */
    private static Stream<File> randomFiles() {
        return Stream.of(RANDOM_BIG, RANDOM_LITTLE, RANDOM_ASCII);
    }

    /**
     * Provides files that are completely iterated with a listener, along with the maximum number of vertices in a
     * chunk to be used.
     *
     * @return files and maximum number of vertices.
     */
    private static Stream<Arguments> iteratedListenerFiles() {
        return Stream.of(
                Arguments.of(RANDOM_BIG, RANDOM_MAX_VERTICES),
                Arguments.of(RANDOM_LITTLE, RANDOM_MAX_VERTICES),
                Arguments.of(RANDOM_ASCII, RANDOM_MAX_VERTICES),
                Arguments.of(PILAR_BIG, DEFAULT_MAX_VERTICES),
                Arguments.of(BOOKS_ASCII, DEFAULT_MAX_VERTICES),
                Arguments.of(BOOKS_BINARY, DEFAULT_MAX_VERTICES));
    }

    /**
     * Provides the real ASCII and little endian files, which are loaded only once with a listener.
     *
     * @return files.
     */
    private static Stream<File> listenedPilarFiles() {
        return Stream.of(PILAR_ASCII, PILAR_LITTLE);
    }

    /**
     * Provides files to be loaded along with the maximum number of vertices in a chunk to be used.
     *
     * @return files and maximum number of vertices.
     */
    private static Stream<Arguments> listenerFiles() {
        return Stream.of(
                Arguments.of(RANDOM_BIG, RANDOM_MAX_VERTICES),
                Arguments.of(RANDOM_LITTLE, RANDOM_MAX_VERTICES),
                Arguments.of(RANDOM_ASCII, RANDOM_MAX_VERTICES),
                Arguments.of(PILAR_ASCII, DEFAULT_MAX_VERTICES),
                Arguments.of(PILAR_LITTLE, DEFAULT_MAX_VERTICES),
                Arguments.of(PILAR_BIG, DEFAULT_MAX_VERTICES),
                Arguments.of(BOOKS_ASCII, DEFAULT_MAX_VERTICES),
                Arguments.of(BOOKS_BINARY, DEFAULT_MAX_VERTICES));
    }

    /**
     * Provides sets of files containing the same data using every storage mode.
     *
     * @return sets of files.
     */
    private static Stream<StorageModeFiles> storageModeFiles() {
        return Stream.of(
                new StorageModeFiles("random", RANDOM_ASCII, RANDOM_LITTLE, RANDOM_BIG, RANDOM_MAX_VERTICES),
                new StorageModeFiles("pilar", PILAR_ASCII, PILAR_LITTLE, PILAR_BIG, DEFAULT_MAX_VERTICES));
    }

    /**
     * Gets the chunks of a set of files containing the same data using every storage mode.
     *
     * @param files files to be loaded.
     * @return chunks grouped by position, containing the chunk of each storage mode.
     */
    private static List<StorageModeChunks> loadChunksInEveryStorageMode(final StorageModeFiles files) {
        final var loaded = LOADED.get(files.name());
        final var ascii = loaded.ascii();
        final var little = loaded.little();
        final var big = loaded.big();
        assertEquals(ascii.size(), little.size());
        assertEquals(ascii.size(), big.size());

        final var result = new ArrayList<StorageModeChunks>();
        for (var i = 0; i < ascii.size(); i++) {
            result.add(new StorageModeChunks(ascii.get(i), little.get(i), big.get(i)));
        }
        return result;
    }

    /**
     * Loads the chunks of the files containing normals.
     *
     * @return chunks grouped by position, containing the ASCII chunk and the binary one.
     * @throws Exception if any error occurs.
     */
    private static List<BooksChunks> loadBooksChunks() throws Exception {
        final var ascii = loadAll(BOOKS_ASCII, DEFAULT_MAX_VERTICES, false);
        final var binary = loadAll(BOOKS_BINARY, DEFAULT_MAX_VERTICES, false);
        assertEquals(ascii.size(), binary.size());

        final var result = new ArrayList<BooksChunks>();
        for (var i = 0; i < ascii.size(); i++) {
            result.add(new BooksChunks(ascii.get(i), binary.get(i)));
        }
        return result;
    }

    /**
     * Gets the bounding box of a chunk.
     *
     * @param chunk chunk.
     * @return minimum x, y and z, followed by maximum x, y and z.
     */
    private static float[] boundingBox(final DataChunk chunk) {
        return new float[]{chunk.getMinX(), chunk.getMinY(), chunk.getMinZ(), chunk.getMaxX(), chunk.getMaxY(),
                chunk.getMaxZ()};
    }

    /**
     * Computes the bounding box of some vertices.
     *
     * @param vertices vertices coordinates.
     * @return minimum x, y and z, followed by maximum x, y and z.
     */
    private static float[] boundingBox(final float[] vertices) {
        final var box = new float[]{Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE,
                -Float.MAX_VALUE, -Float.MAX_VALUE};
        for (var i = 0; i < vertices.length; i += COORDINATES_PER_VERTEX) {
            for (var j = 0; j < COORDINATES_PER_VERTEX; j++) {
                box[j] = Math.min(box[j], vertices[i + j]);
                box[j + COORDINATES_PER_VERTEX] = Math.max(box[j + COORDINATES_PER_VERTEX], vertices[i + j]);
            }
        }
        return box;
    }

    /**
     * Checks that bounding boxes of chunks match the vertices of the binary chunk, are consistent among them and
     * their minimum values do not exceed their maximum ones.
     *
     * @param ascii  chunk loaded from an ASCII file (it can differ because of the loss of precision).
     * @param binary chunk loaded from a binary file used as a reference.
     * @param others other chunks loaded from binary files, whose values must be exactly the same as the reference.
     */
    private static void assertBoundingBoxesAreConsistent(final DataChunk ascii, final DataChunk binary,
                                                         final DataChunk... others) {
        final var expected = boundingBox(binary.getVerticesCoordinatesData());

        assertArrayEquals(expected, boundingBox(ascii), (float) ERROR);
        assertArrayEquals(boundingBox(ascii), boundingBox(binary), (float) ERROR);
        assertArrayEquals(expected, boundingBox(binary), 0.0f);
        for (final var other : others) {
            assertArrayEquals(boundingBox(binary), boundingBox(other), 0.0f);
        }

        for (final var box : new float[][]{expected, boundingBox(ascii), boundingBox(binary)}) {
            for (var i = 0; i < COORDINATES_PER_VERTEX; i++) {
                assertTrue(box[i] <= box[i + COORDINATES_PER_VERTEX]);
            }
        }
        for (final var other : others) {
            final var box = boundingBox(other);
            for (var i = 0; i < COORDINATES_PER_VERTEX; i++) {
                assertTrue(box[i] <= box[i + COORDINATES_PER_VERTEX]);
            }
        }
    }

    /**
     * Creates a listener mock that checks that the loader is locked every time it is notified.
     * Assertion errors thrown by the checks are not caught by the loader, hence they make the test fail.
     *
     * @return listener mock.
     */
    private static LoaderListener createLockCheckingListener() {
        final var listener = mock(LoaderListener.class);
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onLoadStart(any());
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onLoadEnd(any());
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0));
            return null;
        }).when(listener).onLoadProgressChange(any(), anyFloat());
        return listener;
    }

    /**
     * Checks that a loader is locked and does not allow to change its configuration.
     *
     * @param loader loader to be checked.
     */
    private static void checkLocked(final LoaderPLY loader) {
        assertTrue(loader.isLocked());
        assertThrows(LockedException.class, () -> loader.setListener(null));
        assertThrows(LockedException.class, loader::load);
        assertThrows(LockedException.class, () -> loader.setMaxVerticesInChunk(1));
        assertThrows(LockedException.class, () -> loader.setAllowDuplicateVerticesInChunk(true));
        assertThrows(LockedException.class, () -> loader.setMaxStreamPositions(1));
    }

    /**
     * Set of files containing the same data using every storage mode.
     *
     * @param name        name of the set.
     * @param ascii       ASCII file.
     * @param little      little endian file.
     * @param big         big endian file.
     * @param maxVertices maximum number of vertices in a chunk to be used to load the files.
     */
    private record StorageModeFiles(String name, File ascii, File little, File big, int maxVertices) {

        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * All chunks loaded from files containing the same data using every storage mode.
     *
     * @param ascii  chunks loaded from the ASCII file.
     * @param little chunks loaded from the little endian file.
     * @param big    chunks loaded from the big endian file.
     */
    private record LoadedStorageModes(List<DataChunk> ascii, List<DataChunk> little, List<DataChunk> big) {
    }

    /**
     * Loader and listener used to load a file once.
     *
     * @param loader   loader used to load the file.
     * @param listener listener notified by the loader.
     */
    private record ListenedLoad(LoaderPLY loader, LoaderListener listener) {
    }

    /**
     * Chunks containing the same data, loaded from files using every storage mode.
     *
     * @param ascii  chunk loaded from the ASCII file.
     * @param little chunk loaded from the little endian file.
     * @param big    chunk loaded from the big endian file.
     */
    private record StorageModeChunks(DataChunk ascii, DataChunk little, DataChunk big) {

        /**
         * Gets all chunks.
         *
         * @return all chunks.
         */
        DataChunk[] all() {
            return new DataChunk[]{ascii, little, big};
        }
    }

    /**
     * Chunks containing the same data, loaded from an ASCII file and from a binary one.
     *
     * @param ascii  chunk loaded from the ASCII file.
     * @param binary chunk loaded from the binary file.
     */
    private record BooksChunks(DataChunk ascii, DataChunk binary) {
    }

    /**
     * Creates a loader using a given constructor.
     */
    @FunctionalInterface
    private interface LoaderFactory {

        /**
         * Creates a loader.
         *
         * @param file     file to be provided to constructors receiving it (ignored otherwise).
         * @param listener listener to be provided to constructors receiving it (ignored otherwise).
         * @return created loader.
         * @throws IOException if the file cannot be read.
         */
        LoaderPLY create(File file, LoaderListener listener) throws IOException;
    }

    /**
     * Constructor of the loader along with the configuration it is expected to produce.
     *
     * @param name               name of the constructor.
     * @param factory            creates a loader using the constructor.
     * @param hasFile            true if the constructor receives a file.
     * @param hasListener        true if the constructor receives a listener.
     * @param maxVertices        expected maximum number of vertices in a chunk.
     * @param allowDuplicates    expected value of allow duplicate vertices.
     * @param maxStreamPositions expected maximum number of stream positions.
     */
    private record ConstructorCase(String name, LoaderFactory factory, boolean hasFile, boolean hasListener,
                                   int maxVertices, boolean allowDuplicates, long maxStreamPositions) {

        @Override
        public String toString() {
            return name;
        }
    }

    /**
     * Call to a constructor of the loader.
     *
     * @param name    name of the constructor call.
     * @param factory creates a loader using the constructor.
     */
    private record ConstructorCall(String name, LoaderFactory factory) {

        @Override
        public String toString() {
            return name;
        }
    }
}
