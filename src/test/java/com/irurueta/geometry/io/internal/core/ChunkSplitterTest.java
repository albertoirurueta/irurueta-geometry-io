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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.internal.core.ChunkSplitter.StoredArray;
import com.irurueta.geometry.io.internal.core.ChunkSplitter.StoredAttribute;
import com.irurueta.geometry.io.internal.core.ChunkSplitter.StoredChunk;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Tests {@link ChunkSplitter}.
 */
class ChunkSplitterTest {

    /**
     * Number of vertices of the stored chunks.
     */
    private static final int VERTEX_COUNT = 4;

    /**
     * Number of values of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of indices of the stored chunks of triangles.
     */
    private static final int INDEX_COUNT = 6;

    /**
     * Limit of vertices that can hold a triangle.
     */
    private static final int TRIANGLE_LIMIT = 3;

    /**
     * Limit of vertices that cannot hold a triangle.
     */
    private static final int BELOW_TRIANGLE_LIMIT = 2;

    /**
     * Number of indices that is not a multiple of three.
     */
    private static final int ODD_INDEX_COUNT = 4;

    /**
     * X coordinate of the first vertex of the second chunk, which is the third stored vertex.
     */
    private static final float SECOND_FIRST_X = 6.0f;

    /**
     * Number of vertices of the stored chunk whose triangle has distant vertices.
     */
    private static final int DISTANT_VERTEX_COUNT = 10001;

    /**
     * Stored indices of the triangle with distant vertices.
     */
    private static final int[] DISTANT_INDICES = {10000, 0, 5000};

    /**
     * Number of vertices of the stored chunks that have every array.
     */
    private static final int FULL_VERTEX_COUNT = 12;

    /**
     * Limit of vertices of the pieces of the stored chunks that have every array.
     */
    private static final int FULL_LIMIT = 6;

    /**
     * Number of values of a second texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Factor of the value of the positions, which depends on the stored vertex.
     */
    private static final int POSITION_FACTOR = 10;

    /**
     * Factor of the value of the second texture coordinates, which depends on the stored vertex.
     */
    private static final int SECOND_UV_FACTOR = 100;

    /**
     * Increment of each component of the float colours.
     */
    private static final float COLOR_STEP = 0.5f;

    /**
     * Factor of the first extra attribute, which depends on the stored vertex.
     */
    private static final float CONFIDENCE_FACTOR = 0.25f;

    /**
     * Name of the stored chunks that have a name.
     */
    private static final String CHUNK_NAME = "stored";

    /**
     * Name of the first extra attribute.
     */
    private static final String CONFIDENCE = "confidence";

    /**
     * Name of the second extra attribute.
     */
    private static final String MOTION = "motion";

    /**
     * Scale of the transformation of the stored chunks that have one.
     */
    private static final double TRANSFORM_SCALE = 2.0;

    /**
     * Distance between the two vertices of a line.
     */
    private static final int LINE_STEP = 5;

    /**
     * Distances of the second and third vertices of a triangle.
     */
    private static final int[] TRIANGLE_STEPS = {3, 7};

    /**
     * Position of the indices among the arrays of the file of the stored chunks that have every array.
     */
    private static final int INDICES_ARRAY = 5;

    /**
     * First joint index of the stored chunks with joints, which does not fit in a signed short.
     */
    private static final int FIRST_JOINT = 40_000;

    /**
     * Weight step between consecutive values of the stored chunks with joints.
     */
    private static final float WEIGHT_STEP = 0.125f;

    /**
     * Single influence per vertex.
     */
    private static final int SINGLE_INFLUENCE = 1;

    /**
     * Number of influences of a single set of joints and weights.
     */
    private static final int FOUR_INFLUENCES = 4;

    /**
     * Number of influences that needs more than one set of joints and weights.
     */
    private static final int SIX_INFLUENCES = 6;

    /**
     * Folder where files are created.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a stored chunk without positions cannot be split.
     */
    @Test
    void constructor_whenNoPositions_throwsGeometryDataException() {
        final var fileAccess = mock(AbstractFileAccess.class);
        final var stored = storedChunk(null, null, 0);

        assertThrows(GeometryDataException.class, () -> new ChunkSplitter(fileAccess, stored, TRIANGLE_LIMIT));
    }

    /**
     * Checks that a stored chunk whose number of indices is not a multiple of three cannot be split.
     */
    @Test
    void constructor_whenIndexCountIsNotMultipleOfThree_throwsGeometryDataException() {
        final var fileAccess = mock(AbstractFileAccess.class);
        final var stored = storedChunk(positions(), indices(1, Byte.BYTES), ODD_INDEX_COUNT);

        assertThrows(GeometryDataException.class, () -> new ChunkSplitter(fileAccess, stored, TRIANGLE_LIMIT));
    }

    /**
     * Checks that a limit that cannot hold a triangle is rejected.
     */
    @Test
    void constructor_whenLimitCannotHoldTriangle_throwsGeometryDataException() {
        final var fileAccess = mock(AbstractFileAccess.class);
        final var stored = storedChunk(positions(), indices(1, Byte.BYTES), INDEX_COUNT);

        assertThrows(GeometryDataException.class, () -> new ChunkSplitter(fileAccess, stored, BELOW_TRIANGLE_LIMIT));
    }

    /**
     * Checks that the end of the file while reading is reported as a corrupted file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileEndsEarly_throwsGeometryDataException() throws Exception {
        final var fileAccess = mock(AbstractFileAccess.class);
        doReturn(-1).when(fileAccess).read(any(byte[].class), anyInt(), anyInt());
        final var splitter = new ChunkSplitter(fileAccess, storedChunk(positions(), null, 0), TRIANGLE_LIMIT);

        assertTrue(splitter.hasNext());
        assertThrows(GeometryDataException.class, splitter::next);
    }

    /**
     * Checks that the end of the file while reading indices is reported as a corrupted file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileEndsWhileReadingIndices_throwsGeometryDataException() throws Exception {
        final var fileAccess = mock(AbstractFileAccess.class);
        doReturn(-1).when(fileAccess).read(any(byte[].class), anyInt(), anyInt());
        final var splitter = new ChunkSplitter(fileAccess,
                storedChunk(positions(), indices(1, Byte.BYTES), INDEX_COUNT),
                TRIANGLE_LIMIT);

        assertThrows(GeometryDataException.class, splitter::next);
    }

    /**
     * Checks that 8-bit indices are split.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenIndicesAre8Bit_returnsChunksWithTriangles() throws Exception {
        final var file = writeFile();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, storedChunk(positions(), indices(1, Byte.BYTES),
                    INDEX_COUNT), TRIANGLE_LIMIT);

            final var first = splitter.next();
            assertTrue(splitter.hasNext());
            final var second = splitter.next();

            assertFalse(splitter.hasNext());
            assertArrayEquals(new int[]{0, 1, 2}, first.getIndicesData());
            assertArrayEquals(new int[]{0, 1, 2}, second.getIndicesData());
            assertEquals(XYZ * XYZ, first.getVerticesCoordinatesData().length);
            assertEquals(XYZ * XYZ, second.getVerticesCoordinatesData().length);
            assertEquals(SECOND_FIRST_X, second.getVerticesCoordinatesData()[0]);
        }
    }

    /**
     * Checks that only the needed vertices are read when they are far from each other, so that the time to split a
     * chunk whose triangles are in any order does not depend on the size of the stored chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVerticesAreDistant_readsOnlyNeededBytes() throws Exception {
        final var positionsSize = DISTANT_VERTEX_COUNT * XYZ * Float.BYTES;
        final var indicesSize = DISTANT_INDICES.length * Integer.BYTES;
        final var buffer = ByteBuffer.allocate(positionsSize + indicesSize).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < DISTANT_VERTEX_COUNT * XYZ; i++) {
            buffer.putFloat(i);
        }
        final var expected = new float[DISTANT_INDICES.length * XYZ];
        for (var i = 0; i < DISTANT_INDICES.length; i++) {
            buffer.putInt(DISTANT_INDICES[i]);
            for (var c = 0; c < XYZ; c++) {
                expected[i * XYZ + c] = (float) DISTANT_INDICES[i] * XYZ + c;
            }
        }
        final var file = tempDir.resolve("distant.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        final var stored = new StoredChunk(null, null, PrimitiveType.TRIANGLES, DISTANT_VERTEX_COUNT,
                DISTANT_INDICES.length, ByteOrder.LITTLE_ENDIAN,
                new StoredArray(0, Float.BYTES, XYZ, DISTANT_VERTEX_COUNT * XYZ), null,
                new StoredArray(positionsSize, Integer.BYTES, 1, DISTANT_INDICES.length), null, null, null, null,
                null, null, List.of());

        try (final var fileAccess = spy(new FileAccess(file, FileChannel.MapMode.READ_ONLY))) {
            final var chunk = new ChunkSplitter(fileAccess, stored, TRIANGLE_LIMIT).next();

            assertArrayEquals(expected, chunk.getVerticesCoordinatesData());
            final var lengths = ArgumentCaptor.forClass(Integer.class);
            verify(fileAccess, atLeastOnce()).read(any(byte[].class), anyInt(), lengths.capture());
            assertEquals(indicesSize + expected.length * Float.BYTES,
                    lengths.getAllValues().stream().mapToInt(Integer::intValue).sum());
        }
    }

    /**
     * Checks that an odd number of indices of lines cannot be split.
     */
    @Test
    void constructor_whenIndexCountIsNotMultipleOfTwoLines_throwsGeometryDataException() {
        final var fileAccess = mock(AbstractFileAccess.class);
        final var stored = new StoredChunk(null, null, PrimitiveType.LINES, VERTEX_COUNT, TRIANGLE_LIMIT,
                ByteOrder.LITTLE_ENDIAN, positions(), null, indices(1, Byte.BYTES), null, null, null, null, null,
                null, List.of());

        assertThrows(GeometryDataException.class, () -> new ChunkSplitter(fileAccess, stored, FULL_LIMIT));
    }

    /**
     * Checks that a limit that cannot hold a line is rejected.
     */
    @Test
    void constructor_whenLimitCannotHoldLine_throwsGeometryDataException() {
        final var fileAccess = mock(AbstractFileAccess.class);
        final var stored = new StoredChunk(null, null, PrimitiveType.LINES, VERTEX_COUNT, INDEX_COUNT,
                ByteOrder.LITTLE_ENDIAN, positions(), null, indices(1, Byte.BYTES), null, null, null, null, null,
                null, List.of());

        assertThrows(GeometryDataException.class, () -> new ChunkSplitter(fileAccess, stored, 1));
    }

    /**
     * Checks that every piece of a chunk of points, lines or triangles gets the type, name and transform, and the part
     * of every array that belongs to its vertices.
     *
     * @param type type of the primitives of the stored chunk.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @EnumSource(PrimitiveType.class)
    void next_whenChunkHasEveryArray_returnsPiecesWithTypeNameTransformAndArrays(final PrimitiveType type)
            throws Exception {
        final var indices = fullIndices(type);
        final var file = writeFullFile(indices);
        final var transform = new ProjectiveTransformation3D(TRANSFORM_SCALE);
        final var stored = fullStoredChunk(type, indices.length, transform);

        var vertices = 0;
        var storedIndices = 0;
        var pieces = 0;
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, stored, FULL_LIMIT);
            while (splitter.hasNext()) {
                final var piece = splitter.next();

                assertEquals(type, piece.getPrimitiveType());
                assertTrue(piece.isPrimitiveTypeAvailable());
                assertEquals(CHUNK_NAME, piece.getName());
                assertSame(transform, piece.getTransform());
                assertPieceArrays(piece);
                vertices += piece.getVerticesCoordinatesData().length / XYZ;
                storedIndices += piece.getIndicesData() != null ? piece.getIndicesData().length : 0;
                pieces++;
            }
        }

        assertTrue(pieces > 1);
        assertEquals(indices.length, storedIndices);
        if (type == PrimitiveType.POINTS) {
            assertEquals(FULL_VERTEX_COUNT, vertices);
        }
    }

    /**
     * Checks that a chunk without the new arrays is split without name, transform or extra attributes.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkHasNoNewArrays_returnsPiecesWithoutThem() throws Exception {
        final var file = writeFile();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var chunk = new ChunkSplitter(fileAccess, storedChunk(positions(), indices(1, Byte.BYTES),
                    INDEX_COUNT), TRIANGLE_LIMIT).next();

            assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
            assertFalse(chunk.isNameAvailable());
            assertNull(chunk.getTransform());
            assertFalse(chunk.isSecondTextureCoordinatesDataAvailable());
            assertFalse(chunk.isFloatColorDataAvailable());
            assertFalse(chunk.areVertexAttributesAvailable());
        }
    }

    /**
     * Checks that every piece of an indexed chunk, whose triangles refer to vertices in any order, gets the joints and
     * weights of its vertices, also for the vertices that several pieces share.
     *
     * @param influences number of influences per vertex.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {SINGLE_INFLUENCE, FOUR_INFLUENCES, SIX_INFLUENCES})
    void next_whenIndexedChunkHasInfluences_returnsJointsAndWeightsOfEachVertex(final int influences)
            throws Exception {
        final var indices = fullIndices(PrimitiveType.TRIANGLES);
        final var file = writeInfluencesFile(influences, indices);

        final var uses = new int[FULL_VERTEX_COUNT];
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = influencesSplitter(fileAccess, influences, indices.length);
            while (splitter.hasNext()) {
                final var piece = splitter.next();

                assertPieceInfluences(piece, influences);
                final var positions = piece.getVerticesCoordinatesData();
                for (var j = 0; j < positions.length / XYZ; j++) {
                    uses[(int) (positions[j * XYZ] / POSITION_FACTOR)]++;
                }
            }
        }

        assertTrue(Arrays.stream(uses).anyMatch(count -> count > 1));
        assertTrue(Arrays.stream(uses).allMatch(count -> count > 0));
    }

    /**
     * Checks that every piece of a chunk without indices gets the joints and weights of its vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkWithoutIndicesHasInfluences_returnsJointsAndWeightsOfEachVertex() throws Exception {
        final var influences = DataChunk.DEFAULT_INFLUENCES_PER_VERTEX;
        final var file = writeInfluencesFile(influences, new int[0]);

        var vertices = 0;
        var pieces = 0;
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = influencesSplitter(fileAccess, influences, 0);
            while (splitter.hasNext()) {
                final var piece = splitter.next();

                assertNull(piece.getIndicesData());
                assertPieceInfluences(piece, influences);
                vertices += piece.getVerticesCoordinatesData().length / XYZ;
                pieces++;
            }
        }

        assertTrue(pieces > 1);
        assertEquals(FULL_VERTEX_COUNT, vertices);
    }

    /**
     * Checks that pieces have no joints or weights when they are not set.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenInfluencesAreNotSet_returnsPiecesWithoutThem() throws Exception {
        final var file = writeFile();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var chunk = new ChunkSplitter(fileAccess, storedChunk(positions(), indices(1, Byte.BYTES),
                    INDEX_COUNT), TRIANGLE_LIMIT).next();

            assertFalse(chunk.isJointIndicesDataAvailable());
            assertFalse(chunk.isJointWeightsDataAvailable());
            assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, chunk.getInfluencesPerVertex());
        }
    }

    /**
     * Checks the arrays of a piece of the stored chunk that has every array, which hold values that depend on the
     * stored vertex of each vertex of the piece.
     *
     * @param piece piece to be checked.
     */
    private static void assertPieceArrays(final DataChunk piece) {
        final var positions = piece.getVerticesCoordinatesData();
        final var count = positions.length / XYZ;
        final var confidence = piece.getVertexAttribute(CONFIDENCE);
        final var motion = piece.getVertexAttribute(MOTION);

        assertEquals(count * UV, piece.getSecondTextureCoordinatesData().length);
        assertEquals(count * XYZ, piece.getFloatColorData().length);
        assertEquals(XYZ, piece.getColorComponents());
        assertEquals(2, piece.getVertexAttributes().size());
        assertEquals(1, confidence.getComponents());
        assertEquals(UV, motion.getComponents());
        for (var j = 0; j < count; j++) {
            final var v = (int) (positions[j * XYZ] / POSITION_FACTOR);
            for (var k = 0; k < UV; k++) {
                assertEquals(v * SECOND_UV_FACTOR + k, piece.getSecondTextureCoordinatesData()[j * UV + k]);
            }
            for (var k = 0; k < XYZ; k++) {
                assertEquals(v + k * COLOR_STEP, piece.getFloatColorData()[j * XYZ + k]);
            }
            assertEquals(v * CONFIDENCE_FACTOR, confidence.getValues()[j]);
            assertEquals(v, motion.getValues()[j * UV]);
            assertEquals(-v, motion.getValues()[j * UV + 1]);
        }
    }

    /**
     * Creates the indices of the stored chunk that has every array.
     *
     * @param type type of the primitives.
     * @return indices, or an empty array for points.
     */
    private static int[] fullIndices(final PrimitiveType type) {
        return switch (type) {
            case POINTS -> new int[0];
            case LINES -> {
                final var result = new int[FULL_VERTEX_COUNT * 2];
                for (var i = 0; i < FULL_VERTEX_COUNT; i++) {
                    result[2 * i] = i;
                    result[2 * i + 1] = (i + LINE_STEP) % FULL_VERTEX_COUNT;
                }
                yield result;
            }
            case TRIANGLES -> {
                final var result = new int[FULL_VERTEX_COUNT * XYZ];
                for (var i = 0; i < FULL_VERTEX_COUNT; i++) {
                    result[XYZ * i] = i;
                    result[XYZ * i + 1] = (i + TRIANGLE_STEPS[0]) % FULL_VERTEX_COUNT;
                    result[XYZ * i + 2] = (i + TRIANGLE_STEPS[1]) % FULL_VERTEX_COUNT;
                }
                yield result;
            }
        };
    }

    /**
     * Writes the file with the data of the stored chunk that has every array: positions, second texture
     * coordinates, float colours, two extra attributes and 32-bit indices.
     *
     * @param indices indices of the stored chunk.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFullFile(final int[] indices) throws IOException {
        final var buffer = ByteBuffer.allocate(fullOffset(INDICES_ARRAY) + indices.length * Integer.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            for (var k = 0; k < XYZ; k++) {
                buffer.putFloat(v * POSITION_FACTOR + k);
            }
        }
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            for (var k = 0; k < UV; k++) {
                buffer.putFloat(v * SECOND_UV_FACTOR + k);
            }
        }
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            for (var k = 0; k < XYZ; k++) {
                buffer.putFloat(v + k * COLOR_STEP);
            }
        }
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            buffer.putFloat(v * CONFIDENCE_FACTOR);
        }
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            buffer.putFloat(v);
            buffer.putFloat(-v);
        }
        for (final var index : indices) {
            buffer.putInt(index);
        }
        final var file = tempDir.resolve("full.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        return file;
    }

    /**
     * Gets the offset of an array of the file written by {@link #writeFullFile(int[])}.
     *
     * @param array position of the array: positions, second texture coordinates, float colours, first extra
     *              attribute, second extra attribute and indices.
     * @return offset in bytes.
     */
    private static int fullOffset(final int array) {
        final var sizes = new int[]{XYZ, UV, XYZ, 1, UV};
        var offset = 0;
        for (var i = 0; i < array; i++) {
            offset += FULL_VERTEX_COUNT * sizes[i] * Float.BYTES;
        }
        return offset;
    }

    /**
     * Creates the description of the stored chunk that has every array.
     *
     * @param type       type of the primitives.
     * @param indexCount number of indices.
     * @param transform  transformation of the chunk.
     * @return description of the stored chunk.
     */
    private static StoredChunk fullStoredChunk(
            final PrimitiveType type, final int indexCount, final ProjectiveTransformation3D transform) {
        final var extras = new ArrayList<StoredAttribute>();
        extras.add(new StoredAttribute(CONFIDENCE,
                new StoredArray(fullOffset(3), Float.BYTES, 1, FULL_VERTEX_COUNT)));
        extras.add(new StoredAttribute(MOTION,
                new StoredArray(fullOffset(4), Float.BYTES, UV, FULL_VERTEX_COUNT * UV)));
        return new StoredChunk(null, null, type, FULL_VERTEX_COUNT, indexCount, ByteOrder.LITTLE_ENDIAN,
                new StoredArray(0, Float.BYTES, XYZ, FULL_VERTEX_COUNT * XYZ), null,
                indexCount > 0 ? new StoredArray(fullOffset(INDICES_ARRAY), Integer.BYTES, 1, indexCount) : null,
                null, null, CHUNK_NAME, transform,
                new StoredArray(fullOffset(1), Float.BYTES, UV, FULL_VERTEX_COUNT * UV),
                new StoredArray(fullOffset(2), Float.BYTES, XYZ, FULL_VERTEX_COUNT * XYZ), extras);
    }

    /**
     * Creates the file with the data of the stored chunks: four vertices and then six 8-bit indices.
     *
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile() throws IOException {
        final var buffer = ByteBuffer.allocate(VERTEX_COUNT * XYZ * Float.BYTES + INDEX_COUNT)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < VERTEX_COUNT * XYZ; i++) {
            buffer.putFloat(i);
        }
        for (final var index : new byte[]{0, 1, 2, 2, 3, 0}) {
            buffer.put(index);
        }
        final var file = tempDir.resolve("data.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        return file;
    }

    /**
     * Creates the description of the positions of the stored chunks.
     *
     * @return description of the positions.
     */
    private static StoredArray positions() {
        return new StoredArray(0, Float.BYTES, XYZ, VERTEX_COUNT * XYZ);
    }

    /**
     * Creates the description of the indices of the stored chunks.
     *
     * @param components    number of components of an index.
     * @param componentSize size of an index in bytes.
     * @return description of the indices.
     */
    private static StoredArray indices(final int components, final int componentSize) {
        return new StoredArray((long) VERTEX_COUNT * XYZ * Float.BYTES, componentSize, components, INDEX_COUNT);
    }

    /**
     * Creates the description of a stored chunk.
     *
     * @param positions  positions, or null.
     * @param indices    indices, or null.
     * @param indexCount number of indices.
     * @return description of the stored chunk.
     */
    private static StoredChunk storedChunk(
            final StoredArray positions, final StoredArray indices, final long indexCount) {
        return new StoredChunk(null, null, PrimitiveType.TRIANGLES, VERTEX_COUNT, indexCount,
                ByteOrder.LITTLE_ENDIAN, positions, null, indices, null, null, null, null, null, null, List.of());
    }

    /**
     * Checks that the joints and weights of a piece are those of the stored vertex of each of its vertices, which is
     * obtained from its position.
     *
     * @param piece      piece to be checked.
     * @param influences number of influences per vertex.
     */
    private static void assertPieceInfluences(final DataChunk piece, final int influences) {
        final var positions = piece.getVerticesCoordinatesData();
        final var count = positions.length / XYZ;
        final var joints = piece.getJointIndicesData();
        final var weights = piece.getJointWeightsData();

        assertEquals(influences, piece.getInfluencesPerVertex());
        assertEquals(count * influences, joints.length);
        assertEquals(count * influences, weights.length);
        for (var j = 0; j < count; j++) {
            final var v = (int) (positions[j * XYZ] / POSITION_FACTOR);
            for (var k = 0; k < influences; k++) {
                final var value = v * influences + k;
                assertEquals(FIRST_JOINT + value, Short.toUnsignedInt(joints[j * influences + k]));
                assertEquals(value * WEIGHT_STEP, weights[j * influences + k]);
            }
        }
    }

    /**
     * Writes the file with the data of the stored chunk that has joints and weights: positions, joints, weights and
     * 32-bit indices.
     *
     * @param influences number of influences per vertex.
     * @param indices    indices of the stored chunk.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeInfluencesFile(final int influences, final int[] indices) throws IOException {
        final var values = FULL_VERTEX_COUNT * influences;
        final var buffer = ByteBuffer.allocate(FULL_VERTEX_COUNT * XYZ * Float.BYTES
                        + values * (Short.BYTES + Float.BYTES) + indices.length * Integer.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            for (var k = 0; k < XYZ; k++) {
                buffer.putFloat(v * POSITION_FACTOR + k);
            }
        }
        for (var i = 0; i < values; i++) {
            buffer.putShort((short) (FIRST_JOINT + i));
        }
        for (var i = 0; i < values; i++) {
            buffer.putFloat(i * WEIGHT_STEP);
        }
        for (final var index : indices) {
            buffer.putInt(index);
        }
        final var file = tempDir.resolve("influences.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        return file;
    }

    /**
     * Creates the splitter of the file written by {@link #writeInfluencesFile(int, int[])}.
     *
     * @param fileAccess file access to the file.
     * @param influences number of influences per vertex.
     * @param indexCount number of indices.
     * @return splitter with the joints and weights set.
     * @throws GeometryDataException if the stored chunk cannot be split.
     */
    private static ChunkSplitter influencesSplitter(
            final AbstractFileAccess fileAccess, final int influences, final int indexCount)
            throws GeometryDataException {
        final var values = FULL_VERTEX_COUNT * influences;
        final var jointsOffset = (long) FULL_VERTEX_COUNT * XYZ * Float.BYTES;
        final var weightsOffset = jointsOffset + (long) values * Short.BYTES;
        final var indicesOffset = weightsOffset + (long) values * Float.BYTES;
        final var stored = new StoredChunk(null, null, PrimitiveType.TRIANGLES, FULL_VERTEX_COUNT, indexCount,
                ByteOrder.LITTLE_ENDIAN, new StoredArray(0, Float.BYTES, XYZ, FULL_VERTEX_COUNT * XYZ), null,
                indexCount > 0 ? new StoredArray(indicesOffset, Integer.BYTES, 1, indexCount) : null,
                null, null, null, null, null, null, List.of());
        final var splitter = new ChunkSplitter(fileAccess, stored, FULL_LIMIT);
        splitter.setInfluences(new StoredArray(jointsOffset, Short.BYTES, influences, values),
                new StoredArray(weightsOffset, Float.BYTES, influences, values));
        return splitter;
    }
}
