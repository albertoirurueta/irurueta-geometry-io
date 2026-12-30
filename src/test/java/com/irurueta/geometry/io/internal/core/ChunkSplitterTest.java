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
import com.irurueta.geometry.io.internal.core.ChunkSplitter.StoredMorphTarget;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Random;
import java.util.TreeSet;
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
     * Number of influences per vertex of the chunks whose joints are limited.
     */
    private static final int SKIN_INFLUENCES = 2;

    /**
     * Number of vertices of the chunks whose joints are limited.
     */
    private static final int SKIN_VERTICES = 200;

    /**
     * Number of vertices with indices that share the same pair of joints.
     */
    private static final int VERTICES_PER_JOINT = 10;

    /**
     * Number of triangles of the chunks with indices whose joints are limited.
     */
    private static final int SKIN_TRIANGLES = SKIN_VERTICES - 2;

    /**
     * Number of vertices of the chunks without indices whose joints are limited, which make whole triangles.
     */
    private static final int SKIN_UNINDEXED_VERTICES = 198;

    /**
     * Limit of joints of a chunk.
     */
    private static final int MAX_JOINTS = 6;

    /**
     * Limit of joints that no primitive with two different joints per vertex fits in.
     */
    private static final int ONE_JOINT = 1;

    /**
     * Limit of vertices that does not divide before the limit of joints.
     */
    private static final int LARGE_VERTEX_LIMIT = 1000;

    /**
     * Limit of vertices that divides before the limit of joints.
     */
    private static final int SMALL_VERTEX_LIMIT = 9;

    /**
     * Limit of joints that does not divide before the small limit of vertices.
     */
    private static final int LARGE_JOINT_LIMIT = 100;

    /**
     * Seed of the random order of the faces.
     */
    private static final long SEED = 93L;

    /**
     * Names of the morph targets: with both arrays, without normals, without positions and without any array.
     */
    private static final String[] TARGET_NAMES = {"both", "positions", "normals", null};

    /**
     * Default weights of the morph targets.
     */
    private static final double[] TARGET_WEIGHTS = {0.0, 0.25, -0.5, 1.5};

    /**
     * Morph targets that have deltas of positions.
     */
    private static final boolean[] TARGET_HAS_POSITIONS = {true, true, false, false};

    /**
     * Morph targets that have deltas of normals.
     */
    private static final boolean[] TARGET_HAS_NORMALS = {true, false, true, false};

    /**
     * Stored joint palette, whose joints are not in order and include one that does not fit in a signed short.
     */
    private static final int[] STORED_PALETTE = {7, 3, 40_000, 11, 0, 25, 13};

    /**
     * Position out of the stored palette.
     */
    private static final int OUT_OF_PALETTE = 99;

    /**
     * Weight of the first influence of a vertex of the files with a stored palette.
     */
    private static final float STORED_WEIGHT = 0.3f;

    /**
     * Limit of joints of a triangle whose vertices have one weighted joint each.
     */
    private static final int THREE_JOINTS = 3;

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
     * Checks that pieces of an indexed chunk respect the limit of joints, keep every triangle in order and have a
     * palette that translates their joint indices back to those of the file, also for shared vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenIndexedChunkHasJointLimit_returnsAllTrianglesWithPalettesWithinLimit() throws Exception {
        final var indices = stripIndices();

        final var pieces = splitSkin(SKIN_VERTICES, indices, LARGE_VERTEX_LIMIT, MAX_JOINTS);

        assertTrue(pieces.size() > 1);
        assertSkinPieces(pieces, indices, MAX_JOINTS);
        final var vertices = pieces.stream()
                .mapToInt(piece -> piece.getVerticesCoordinatesData().length / XYZ).sum();
        assertTrue(vertices > SKIN_VERTICES);
    }

    /**
     * Checks that pieces of a chunk whose triangles refer to vertices in any order respect the limit of joints and
     * keep every triangle.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFacesAreInRandomOrderWithJointLimit_returnsAllTrianglesWithinLimit() throws Exception {
        final var indices = stripIndices();
        final var random = new Random(SEED);
        for (var i = SKIN_TRIANGLES - 1; i > 0; i--) {
            final var other = random.nextInt(i + 1);
            for (var k = 0; k < XYZ; k++) {
                final var value = indices[i * XYZ + k];
                indices[i * XYZ + k] = indices[other * XYZ + k];
                indices[other * XYZ + k] = value;
            }
        }

        final var pieces = splitSkin(SKIN_VERTICES, indices, LARGE_VERTEX_LIMIT, MAX_JOINTS);

        assertTrue(pieces.size() > 1);
        assertSkinPieces(pieces, indices, MAX_JOINTS);
    }

    /**
     * Checks that pieces of a chunk without indices respect the limit of joints and are made of whole triangles.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkWithoutIndicesHasJointLimit_returnsWholeTrianglesWithinLimit() throws Exception {
        final var pieces = splitSkin(SKIN_UNINDEXED_VERTICES, new int[0], LARGE_VERTEX_LIMIT, MAX_JOINTS);

        assertTrue(pieces.size() > 1);
        assertSkinPieces(pieces, sequence(SKIN_UNINDEXED_VERTICES), MAX_JOINTS);
        for (final var piece : pieces) {
            assertNull(piece.getIndicesData());
            assertEquals(0, piece.getVerticesCoordinatesData().length / XYZ % XYZ);
        }
    }

    /**
     * Checks that the limit of vertices divides the chunk when it is reached before the limit of joints.
     *
     * @param indexed true to split a chunk with indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenVertexLimitIsReachedFirst_returnsPiecesWithinBothLimits(final boolean indexed) throws Exception {
        final var indices = indexed ? stripIndices() : new int[0];
        final var vertexCount = indexed ? SKIN_VERTICES : SKIN_UNINDEXED_VERTICES;

        final var pieces = splitSkin(vertexCount, indices, SMALL_VERTEX_LIMIT, LARGE_JOINT_LIMIT);

        assertSkinPieces(pieces, indexed ? indices : sequence(vertexCount), LARGE_JOINT_LIMIT);
        assertEquals(SMALL_VERTEX_LIMIT, pieces.getFirst().getVerticesCoordinatesData().length / XYZ);
        for (final var piece : pieces) {
            assertTrue(piece.getVerticesCoordinatesData().length / XYZ <= SMALL_VERTEX_LIMIT);
        }
    }

    /**
     * Checks that a triangle that repeats a vertex only counts its joints once.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenTriangleRepeatsVertex_returnsPaletteOfItsJoints() throws Exception {
        final var indices = new int[]{0, 0, 0};

        final var pieces = splitSkin(SKIN_VERTICES, indices, LARGE_VERTEX_LIMIT, SKIN_INFLUENCES);

        assertEquals(1, pieces.size());
        assertSkinPieces(pieces, indices, SKIN_INFLUENCES);
        assertEquals(1, pieces.getFirst().getVerticesCoordinatesData().length / XYZ);
    }

    /**
     * Checks that constant joints and weights, shared by every vertex, can be limited.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenInfluencesAreConstantWithJointLimit_returnsSharedPalette() throws Exception {
        final var indices = stripIndices();
        final var file = writeSkinFile(SKIN_VERTICES, indices);
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, skinStoredChunk(SKIN_VERTICES, indices.length),
                    LARGE_VERTEX_LIMIT);
            final var jointsOffset = (long) SKIN_VERTICES * XYZ * Float.BYTES;
            final var weightsOffset = jointsOffset + (long) SKIN_VERTICES * SKIN_INFLUENCES * Short.BYTES;
            splitter.setInfluences(
                    new StoredArray(jointsOffset, Short.BYTES, SKIN_INFLUENCES, SKIN_INFLUENCES, true),
                    new StoredArray(weightsOffset, Float.BYTES, SKIN_INFLUENCES, SKIN_INFLUENCES, true));
            splitter.setMaxJoints(SKIN_INFLUENCES);

            final var piece = splitter.next();

            assertFalse(splitter.hasNext());
            assertArrayEquals(new int[]{FIRST_JOINT, FIRST_JOINT + 1}, piece.getJointPalette());
        }
    }

    /**
     * Checks that a primitive needing more joints than the limit is rejected, with and without indices.
     *
     * @param indexed true to split a chunk with indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenPrimitiveNeedsMoreJointsThanLimit_throwsGeometryDataException(final boolean indexed)
            throws Exception {
        final var indices = indexed ? stripIndices() : new int[0];
        final var file = writeSkinFile(SKIN_UNINDEXED_VERTICES, indices);
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = skinSplitter(fileAccess, SKIN_UNINDEXED_VERTICES, indexed ? XYZ : 0,
                    LARGE_VERTEX_LIMIT);
            splitter.setMaxJoints(ONE_JOINT);

            assertThrows(GeometryDataException.class, splitter::next);
        }
    }

    /**
     * Checks that pieces have no palette and keep the joints of the file when the joints are not limited.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenJointsAreNotLimited_returnsPiecesWithoutPalette() throws Exception {
        final var file = writeInfluencesFile(FOUR_INFLUENCES, new int[0]);
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var piece = influencesSplitter(fileAccess, FOUR_INFLUENCES, 0).next();

            assertNull(piece.getJointPalette());
            assertPieceInfluences(piece, FOUR_INFLUENCES);
        }
    }

    /**
     * Checks that a limit of joints has no effect on a chunk without influences.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenJointLimitIsSetWithoutInfluences_returnsPiecesWithoutPalette() throws Exception {
        final var file = writeFile();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, storedChunk(positions(), indices(1, Byte.BYTES),
                    INDEX_COUNT), TRIANGLE_LIMIT);
            splitter.setMaxJoints(ONE_JOINT);

            final var chunk = splitter.next();

            assertNull(chunk.getJointPalette());
            assertFalse(chunk.isJointIndicesDataAvailable());
        }
    }

    /**
     * Checks that a limit of joints lower than one is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setMaxJoints_whenLimitIsZero_throwsIllegalArgumentException() throws Exception {
        final var file = writeFile();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, storedChunk(positions(), null, 0), TRIANGLE_LIMIT);

            assertThrows(IllegalArgumentException.class, () -> splitter.setMaxJoints(0));
        }
    }

    /**
     * Checks that pieces of an indexed chunk have the deltas of every morph target for each of their vertices, and
     * that targets keep their name, default weight and missing arrays.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenIndexedChunkHasMorphTargets_returnsDeltasOfEachVertex() throws Exception {
        final var indices = stripIndices();
        final var file = writeSkinFile(SKIN_VERTICES, indices);
        final var deltas = new ArrayList<float[]>();
        final var targets = appendMorphTargets(file, SKIN_VERTICES, deltas);

        final var pieces = splitMorphed(file, SKIN_VERTICES, indices.length, targets);

        assertTrue(pieces.size() > 1);
        assertMorphPieces(pieces, indices, targets, deltas);
    }

    /**
     * Checks that pieces of a chunk without indices have the deltas of every morph target for their vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenChunkWithoutIndicesHasMorphTargets_returnsDeltasOfEachVertex() throws Exception {
        final var file = writeSkinFile(SKIN_UNINDEXED_VERTICES, new int[0]);
        final var deltas = new ArrayList<float[]>();
        final var targets = appendMorphTargets(file, SKIN_UNINDEXED_VERTICES, deltas);

        final var pieces = splitMorphed(file, SKIN_UNINDEXED_VERTICES, 0, targets);

        assertTrue(pieces.size() > 1);
        assertMorphPieces(pieces, sequence(SKIN_UNINDEXED_VERTICES), targets, deltas);
    }

    /**
     * Checks that morph targets follow their vertices when triangles refer to them in any order and the chunk also
     * has influences and a limit of joints.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFacesAreInRandomOrderWithMorphTargetsAndJointLimit_returnsDeltasAndPalettes() throws Exception {
        final var indices = shuffledStripIndices();
        final var file = writeSkinFile(SKIN_VERTICES, indices);
        final var deltas = new ArrayList<float[]>();
        final var targets = appendMorphTargets(file, SKIN_VERTICES, deltas);
        final var pieces = new ArrayList<DataChunk>();

        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = skinSplitter(fileAccess, SKIN_VERTICES, indices.length, LARGE_VERTEX_LIMIT);
            splitter.setMaxJoints(MAX_JOINTS);
            splitter.setMorphTargets(targets);
            while (splitter.hasNext()) {
                pieces.add(splitter.next());
            }
        }

        assertTrue(pieces.size() > 1);
        assertSkinPieces(pieces, indices, MAX_JOINTS);
        assertMorphPieces(pieces, indices, targets, deltas);
    }

    /**
     * Checks that the deltas of a vertex shared by several pieces are equal bit by bit in all of them.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVertexIsSharedByPieces_returnsSameDeltaBitsInEach() throws Exception {
        final var indices = shuffledStripIndices();
        final var file = writeSkinFile(SKIN_VERTICES, indices);
        final var targets = appendMorphTargets(file, SKIN_VERTICES, new ArrayList<>());

        final var pieces = splitMorphed(file, SKIN_VERTICES, indices.length, targets);

        final var seen = new HashMap<Integer, int[]>();
        var shared = 0;
        for (final var piece : pieces) {
            final var positions = piece.getVerticesCoordinatesData();
            for (var j = 0; j < positions.length / XYZ; j++) {
                final var bits = deltaBits(piece, j);
                final var previous = seen.putIfAbsent((int) (positions[j * XYZ] / POSITION_FACTOR), bits);
                if (previous != null) {
                    assertArrayEquals(previous, bits);
                    shared++;
                }
            }
        }
        assertTrue(shared > 0);
    }

    /**
     * Checks that pieces have no morph targets when they are set to null.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenMorphTargetsAreNull_returnsPiecesWithoutThem() throws Exception {
        final var file = writeSkinFile(SKIN_UNINDEXED_VERTICES, new int[0]);
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, skinStoredChunk(SKIN_UNINDEXED_VERTICES, 0),
                    SMALL_VERTEX_LIMIT);
            splitter.setMorphTargets(null);

            assertTrue(splitter.next().getMorphTargets().isEmpty());
        }
    }

    /**
     * Checks that the positions of a stored palette are resolved to joints of the skin, keeping the bits of the
     * weights when the number of influences does not change.
     *
     * @param indexed true if the stored chunk has indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenStoredPaletteWithoutJointLimit_returnsJointsOfSkinAndSameWeights(final boolean indexed)
            throws Exception {
        final var layout = new SkinLayout(ByteOrder.LITTLE_ENDIAN, FOUR_INFLUENCES, false, indexed);

        final var pieces = splitStored(layout, STORED_PALETTE, 0, 0);

        assertStoredPieces(pieces, layout, STORED_PALETTE, FOUR_INFLUENCES, 0);
    }

    /**
     * Checks that influences are selected or padded to the requested number.
     *
     * @param influences requested number of influences.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {SINGLE_INFLUENCE, SKIN_INFLUENCES, SIX_INFLUENCES})
    void next_whenInfluencesPerVertexDiffer_returnsSelectedOrPaddedInfluences(final int influences)
            throws Exception {
        final var layout = new SkinLayout(ByteOrder.LITTLE_ENDIAN, FOUR_INFLUENCES, false, true);

        final var pieces = splitStored(layout, null, influences, 0);

        assertStoredPieces(pieces, layout, null, influences, 0);
    }

    /**
     * Checks that a stored palette is resolved before new palettes within the limit are computed with the influences
     * that are returned.
     *
     * @param indexed true if the stored chunk has indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenStoredPaletteWithJointLimit_returnsNewPalettesWithinLimit(final boolean indexed)
            throws Exception {
        final var layout = new SkinLayout(ByteOrder.LITTLE_ENDIAN, SKIN_INFLUENCES, false, indexed);

        final var pieces = splitStored(layout, STORED_PALETTE, 0, THREE_JOINTS);

        assertTrue(pieces.size() > 1);
        assertStoredPieces(pieces, layout, STORED_PALETTE, SKIN_INFLUENCES, THREE_JOINTS);
    }

    /**
     * Checks that the palettes only hold the joints of the influences that are kept.
     *
     * @param indexed true if the stored chunk has indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void next_whenInfluencesAreReducedWithJointLimit_countsOnlyKeptJoints(final boolean indexed) throws Exception {
        final var layout = new SkinLayout(ByteOrder.LITTLE_ENDIAN, SIX_INFLUENCES, false, indexed);

        final var pieces = splitStored(layout, STORED_PALETTE, SINGLE_INFLUENCE, THREE_JOINTS);

        assertStoredPieces(pieces, layout, STORED_PALETTE, SINGLE_INFLUENCE, THREE_JOINTS);
    }

    /**
     * Checks the conversion of constant arrays of a big-endian file.
     *
     * @param influences requested number of influences.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {SKIN_INFLUENCES, FOUR_INFLUENCES, SIX_INFLUENCES})
    void next_whenBigEndianConstantInfluencesHaveStoredPalette_returnsConvertedInfluences(final int influences)
            throws Exception {
        final var layout = new SkinLayout(ByteOrder.BIG_ENDIAN, FOUR_INFLUENCES, true, true);

        final var pieces = splitStored(layout, STORED_PALETTE, influences, MAX_JOINTS);

        assertStoredPieces(pieces, layout, STORED_PALETTE, influences, MAX_JOINTS);
    }

    /**
     * Checks that a joint out of the stored palette is reported, with and without a limit of joints.
     *
     * @param maxJoints limit of joints, or 0 for none.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, MAX_JOINTS})
    void next_whenJointIsOutOfStoredPalette_throwsGeometryDataException(final int maxJoints) throws Exception {
        final var layout = new SkinLayout(ByteOrder.LITTLE_ENDIAN, FOUR_INFLUENCES, false, true);
        final var shortPalette = new int[]{STORED_PALETTE[0]};

        assertThrows(GeometryDataException.class, () -> splitStored(layout, shortPalette, 0, maxJoints));
    }

    /**
     * Checks that at least one influence per vertex is required.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void setInfluencesPerVertex_whenZero_throwsIllegalArgumentException() throws Exception {
        final var splitter = new ChunkSplitter(mock(AbstractFileAccess.class),
                storedChunk(positions(), null, 0), TRIANGLE_LIMIT);

        assertThrows(IllegalArgumentException.class, () -> splitter.setInfluencesPerVertex(0));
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

    /**
     * Creates the indices of a strip of triangles, where each one shares two vertices with the previous one.
     *
     * @return indices of the triangles.
     */
    private static int[] stripIndices() {
        final var result = new int[SKIN_TRIANGLES * XYZ];
        for (var i = 0; i < SKIN_TRIANGLES; i++) {
            for (var k = 0; k < XYZ; k++) {
                result[i * XYZ + k] = i + k;
            }
        }
        return result;
    }

    /**
     * Creates the indices of consecutive vertices.
     *
     * @param count number of vertices.
     * @return indices from 0.
     */
    private static int[] sequence(final int count) {
        final var result = new int[count];
        for (var i = 0; i < count; i++) {
            result[i] = i;
        }
        return result;
    }

    /**
     * Gets the joint of an influence of a stored vertex of the files of the chunks whose joints are limited. Joints
     * do not fit in a signed short.
     *
     * @param vertex    stored vertex.
     * @param influence influence of the vertex.
     * @return joint of the skin.
     */
    private static int skinJoint(final int vertex, final int influence) {
        return FIRST_JOINT + vertex / VERTICES_PER_JOINT * SKIN_INFLUENCES + influence;
    }

    /**
     * Writes a file with positions, joints, weights and 32-bit indices of a chunk whose joints are limited.
     *
     * @param vertexCount number of vertices.
     * @param indices     indices of the stored chunk.
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeSkinFile(final int vertexCount, final int[] indices) throws IOException {
        final var values = vertexCount * SKIN_INFLUENCES;
        final var buffer = ByteBuffer.allocate(vertexCount * XYZ * Float.BYTES
                        + values * (Short.BYTES + Float.BYTES) + indices.length * Integer.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (var v = 0; v < vertexCount; v++) {
            for (var k = 0; k < XYZ; k++) {
                buffer.putFloat(v * POSITION_FACTOR + k);
            }
        }
        for (var v = 0; v < vertexCount; v++) {
            for (var k = 0; k < SKIN_INFLUENCES; k++) {
                buffer.putShort((short) skinJoint(v, k));
            }
        }
        for (var i = 0; i < values; i++) {
            buffer.putFloat(1.0f / SKIN_INFLUENCES);
        }
        for (final var index : indices) {
            buffer.putInt(index);
        }
        final var file = tempDir.resolve("skin.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        return file;
    }

    /**
     * Creates the description of the chunk of the file written by {@link #writeSkinFile(int, int[])}.
     *
     * @param vertexCount number of vertices.
     * @param indexCount  number of indices.
     * @return description of the stored chunk.
     */
    private static StoredChunk skinStoredChunk(final int vertexCount, final int indexCount) {
        final var indicesOffset = (long) vertexCount * XYZ * Float.BYTES
                + (long) vertexCount * SKIN_INFLUENCES * (Short.BYTES + Float.BYTES);
        return new StoredChunk(null, null, PrimitiveType.TRIANGLES, vertexCount, indexCount,
                ByteOrder.LITTLE_ENDIAN, new StoredArray(0, Float.BYTES, XYZ, vertexCount * XYZ), null,
                indexCount > 0 ? new StoredArray(indicesOffset, Integer.BYTES, 1, indexCount) : null,
                null, null, null, null, null, null, List.of());
    }

    /**
     * Creates the splitter of the file written by {@link #writeSkinFile(int, int[])}, without a limit of joints.
     *
     * @param fileAccess  file access to the file.
     * @param vertexCount number of vertices.
     * @param indexCount  number of indices.
     * @param maxVertices maximum number of vertices of a piece.
     * @return splitter with the joints and weights set.
     * @throws GeometryDataException if the stored chunk cannot be split.
     */
    private static ChunkSplitter skinSplitter(
            final AbstractFileAccess fileAccess, final int vertexCount, final int indexCount, final int maxVertices)
            throws GeometryDataException {
        final var values = vertexCount * SKIN_INFLUENCES;
        final var jointsOffset = (long) vertexCount * XYZ * Float.BYTES;
        final var weightsOffset = jointsOffset + (long) values * Short.BYTES;
        final var splitter = new ChunkSplitter(fileAccess, skinStoredChunk(vertexCount, indexCount), maxVertices);
        splitter.setInfluences(new StoredArray(jointsOffset, Short.BYTES, SKIN_INFLUENCES, values),
                new StoredArray(weightsOffset, Float.BYTES, SKIN_INFLUENCES, values));
        return splitter;
    }

    /**
     * Writes a chunk and splits it with a limit of joints.
     *
     * @param vertexCount number of vertices.
     * @param indices     indices of the stored chunk.
     * @param maxVertices maximum number of vertices of a piece.
     * @param maxJoints   maximum number of joints of a piece.
     * @return every piece.
     * @throws Exception if the file cannot be written or split.
     */
    private List<DataChunk> splitSkin(
            final int vertexCount, final int[] indices, final int maxVertices, final int maxJoints)
            throws Exception {
        final var file = writeSkinFile(vertexCount, indices);
        final var result = new ArrayList<DataChunk>();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = skinSplitter(fileAccess, vertexCount, indices.length, maxVertices);
            splitter.setMaxJoints(maxJoints);
            while (splitter.hasNext()) {
                result.add(splitter.next());
            }
        }
        return result;
    }

    /**
     * Checks that pieces hold, in order, every vertex referred to by the stored indices, with palettes within the
     * limit that only have used joints and that translate joint indices back to those of the file.
     *
     * @param pieces    pieces of the split chunk.
     * @param indices   stored vertex of each corner of the primitives.
     * @param maxJoints maximum number of joints of a piece.
     */
    private static void assertSkinPieces(
            final List<DataChunk> pieces, final int[] indices, final int maxJoints) {
        final var corners = new ArrayList<Integer>();
        for (final var piece : pieces) {
            final var positions = piece.getVerticesCoordinatesData();
            final var palette = piece.getJointPalette();
            final var joints = piece.getJointIndicesData();
            final var used = new TreeSet<Integer>();
            assertTrue(palette.length <= maxJoints);
            for (var j = 0; j < positions.length / XYZ; j++) {
                final var vertex = (int) (positions[j * XYZ] / POSITION_FACTOR);
                for (var k = 0; k < SKIN_INFLUENCES; k++) {
                    final var joint = palette[joints[j * SKIN_INFLUENCES + k]];
                    assertEquals(skinJoint(vertex, k), joint);
                    used.add(joint);
                }
            }
            assertArrayEquals(used.stream().mapToInt(Integer::intValue).toArray(), palette);

            final var pieceIndices = piece.getIndicesData() != null
                    ? piece.getIndicesData() : sequence(positions.length / XYZ);
            for (final var index : pieceIndices) {
                corners.add((int) (positions[index * XYZ] / POSITION_FACTOR));
            }
        }
        assertArrayEquals(indices, corners.stream().mapToInt(Integer::intValue).toArray());
    }

    /**
     * Creates the indices of the strip of triangles of {@link #stripIndices()} with its triangles in random order.
     *
     * @return indices of the triangles.
     */
    private static int[] shuffledStripIndices() {
        final var result = stripIndices();
        final var random = new Random(SEED);
        for (var i = SKIN_TRIANGLES - 1; i > 0; i--) {
            final var other = random.nextInt(i + 1);
            for (var k = 0; k < XYZ; k++) {
                final var value = result[i * XYZ + k];
                result[i * XYZ + k] = result[other * XYZ + k];
                result[other * XYZ + k] = value;
            }
        }
        return result;
    }

    /**
     * Appends random deltas of morph targets to a file.
     *
     * @param file        file to be extended.
     * @param vertexCount number of vertices.
     * @param deltas      list where the appended arrays are added, in the order of the targets, positions first.
     * @return description of the morph targets.
     * @throws IOException if the file cannot be written.
     */
    private static List<StoredMorphTarget> appendMorphTargets(
            final File file, final int vertexCount, final List<float[]> deltas) throws IOException {
        final var random = new Random(SEED);
        final var result = new ArrayList<StoredMorphTarget>();
        for (var t = 0; t < TARGET_NAMES.length; t++) {
            final var positions = TARGET_HAS_POSITIONS[t] ? appendDeltas(file, vertexCount, random, deltas) : null;
            final var normals = TARGET_HAS_NORMALS[t] ? appendDeltas(file, vertexCount, random, deltas) : null;
            result.add(new StoredMorphTarget(TARGET_NAMES[t], TARGET_WEIGHTS[t], positions, normals));
        }
        return result;
    }

    /**
     * Appends an array of random deltas to a file.
     *
     * @param file        file to be extended.
     * @param vertexCount number of vertices.
     * @param random      source of the values.
     * @param deltas      list where the appended array is added.
     * @return location of the array.
     * @throws IOException if the file cannot be written.
     */
    private static StoredArray appendDeltas(
            final File file, final int vertexCount, final Random random, final List<float[]> deltas)
            throws IOException {
        final var values = new float[vertexCount * XYZ];
        final var buffer = ByteBuffer.allocate(values.length * Float.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < values.length; i++) {
            values[i] = random.nextFloat();
            buffer.putFloat(values[i]);
        }
        final var offset = file.length();
        Files.write(file.toPath(), buffer.array(), StandardOpenOption.APPEND);
        deltas.add(values);
        return new StoredArray(offset, Float.BYTES, XYZ, values.length);
    }

    /**
     * Splits the chunk of a file written by {@link #writeSkinFile(int, int[])} with morph targets.
     *
     * @param file        file to be read.
     * @param vertexCount number of vertices.
     * @param indexCount  number of indices.
     * @param targets     description of the morph targets.
     * @return every piece.
     * @throws Exception if the file cannot be split.
     */
    private static List<DataChunk> splitMorphed(
            final File file, final int vertexCount, final int indexCount, final List<StoredMorphTarget> targets)
            throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, skinStoredChunk(vertexCount, indexCount),
                    SMALL_VERTEX_LIMIT);
            splitter.setMorphTargets(targets);
            while (splitter.hasNext()) {
                result.add(splitter.next());
            }
        }
        return result;
    }

    /**
     * Checks that pieces hold, in order, every vertex referred to by the stored indices, with the morph targets of
     * the stored chunk and the deltas of their vertices.
     *
     * @param pieces  pieces of the split chunk.
     * @param indices stored vertex of each corner of the primitives.
     * @param targets description of the morph targets.
     * @param deltas  stored arrays of deltas, in the order of the targets, positions first.
     */
    private static void assertMorphPieces(
            final List<DataChunk> pieces, final int[] indices, final List<StoredMorphTarget> targets,
            final List<float[]> deltas) {
        final var corners = new ArrayList<Integer>();
        for (final var piece : pieces) {
            final var positions = piece.getVerticesCoordinatesData();
            final var count = positions.length / XYZ;
            final var morphTargets = piece.getMorphTargets();
            assertEquals(targets.size(), morphTargets.size());
            var array = 0;
            for (var t = 0; t < targets.size(); t++) {
                final var target = morphTargets.get(t);
                assertEquals(targets.get(t).name(), target.getName());
                assertEquals(targets.get(t).defaultWeight(), target.getDefaultWeight());
                if (targets.get(t).positions() != null) {
                    assertVertexDeltas(positions, deltas.get(array++), target.getPositionDeltas());
                } else {
                    assertNull(target.getPositionDeltas());
                }
                if (targets.get(t).normals() != null) {
                    assertVertexDeltas(positions, deltas.get(array++), target.getNormalDeltas());
                } else {
                    assertNull(target.getNormalDeltas());
                }
            }
            final var pieceIndices = piece.getIndicesData() != null ? piece.getIndicesData() : sequence(count);
            for (final var index : pieceIndices) {
                corners.add((int) (positions[index * XYZ] / POSITION_FACTOR));
            }
        }
        assertArrayEquals(indices, corners.stream().mapToInt(Integer::intValue).toArray());
    }

    /**
     * Checks that an array of deltas of a piece has the stored deltas of each of its vertices.
     *
     * @param positions positions of the piece.
     * @param stored    deltas of the stored chunk.
     * @param values    deltas of the piece.
     */
    private static void assertVertexDeltas(final float[] positions, final float[] stored, final float[] values) {
        assertEquals(positions.length, values.length);
        for (var j = 0; j < positions.length / XYZ; j++) {
            final var vertex = (int) (positions[j * XYZ] / POSITION_FACTOR);
            for (var c = 0; c < XYZ; c++) {
                assertEquals(stored[vertex * XYZ + c], values[j * XYZ + c]);
            }
        }
    }

    /**
     * Gets the bits of every delta of a vertex of a piece.
     *
     * @param piece  piece of the split chunk.
     * @param vertex vertex of the piece.
     * @return bits of the deltas of every target that has them.
     */
    private static int[] deltaBits(final DataChunk piece, final int vertex) {
        final var result = new ArrayList<Integer>();
        for (final var target : piece.getMorphTargets()) {
            for (final var values : Arrays.asList(target.getPositionDeltas(), target.getNormalDeltas())) {
                if (values != null) {
                    for (var c = 0; c < XYZ; c++) {
                        result.add(Float.floatToRawIntBits(values[vertex * XYZ + c]));
                    }
                }
            }
        }
        return result.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Gets the stored joint, which is a position of the stored palette, of an influence of a stored vertex. The last
     * influence of a vertex has no weight and a position out of the palette.
     *
     * @param layout    layout of the file.
     * @param element   stored element.
     * @param influence influence of the vertex.
     * @return stored joint.
     */
    private static int storedJoint(final SkinLayout layout, final int element, final int influence) {
        return influence == layout.influences() - 1
                ? OUT_OF_PALETTE : (element / 2 + influence) % STORED_PALETTE.length;
    }

    /**
     * Gets the stored weight of an influence.
     *
     * @param layout    layout of the file.
     * @param influence influence of the vertex.
     * @return weight, which is 0 for the last influence.
     */
    private static float storedWeight(final SkinLayout layout, final int influence) {
        return influence == layout.influences() - 1 ? 0.0f : STORED_WEIGHT / (influence + 1);
    }

    /**
     * Writes a file with positions, joints, weights and indices, and splits it.
     *
     * @param layout        layout of the file.
     * @param storedPalette stored palette, or null.
     * @param influences    requested number of influences, or 0 to keep the stored one.
     * @param maxJoints     limit of joints, or 0 for none.
     * @return every piece.
     * @throws Exception if the file cannot be written or split.
     */
    private List<DataChunk> splitStored(final SkinLayout layout, final int[] storedPalette, final int influences,
                                        final int maxJoints) throws Exception {
        final var elements = layout.constant() ? 1 : FULL_VERTEX_COUNT;
        final var values = elements * layout.influences();
        final var indices = layout.indexed() ? fullIndices(PrimitiveType.TRIANGLES) : new int[0];
        final var buffer = ByteBuffer.allocate(FULL_VERTEX_COUNT * XYZ * Float.BYTES
                        + values * (Short.BYTES + Float.BYTES) + indices.length * Integer.BYTES)
                .order(layout.order());
        for (var v = 0; v < FULL_VERTEX_COUNT; v++) {
            for (var k = 0; k < XYZ; k++) {
                buffer.putFloat(v * POSITION_FACTOR + k);
            }
        }
        for (var v = 0; v < elements; v++) {
            for (var k = 0; k < layout.influences(); k++) {
                // without a palette stored joints are joints of the skin, so any value is valid
                buffer.putShort((short) storedJoint(layout, v, k));
            }
        }
        for (var v = 0; v < elements; v++) {
            for (var k = 0; k < layout.influences(); k++) {
                buffer.putFloat(storedWeight(layout, k));
            }
        }
        for (final var index : indices) {
            buffer.putInt(index);
        }
        final var file = tempDir.resolve("stored.bin").toFile();
        Files.write(file.toPath(), buffer.array());

        final var jointsOffset = (long) FULL_VERTEX_COUNT * XYZ * Float.BYTES;
        final var weightsOffset = jointsOffset + (long) values * Short.BYTES;
        final var indicesOffset = weightsOffset + (long) values * Float.BYTES;
        final var stored = new StoredChunk(null, null, PrimitiveType.TRIANGLES, FULL_VERTEX_COUNT, indices.length,
                layout.order(), new StoredArray(0, Float.BYTES, XYZ, FULL_VERTEX_COUNT * XYZ), null,
                layout.indexed() ? new StoredArray(indicesOffset, Integer.BYTES, 1, indices.length) : null,
                null, null, null, null, null, null, List.of());
        final var result = new ArrayList<DataChunk>();
        try (final var fileAccess = new FileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(fileAccess, stored, FULL_LIMIT);
            splitter.setInfluences(
                    new StoredArray(jointsOffset, Short.BYTES, layout.influences(), values, layout.constant()),
                    new StoredArray(weightsOffset, Float.BYTES, layout.influences(), values, layout.constant()));
            splitter.setStoredPalette(storedPalette);
            if (influences > 0) {
                splitter.setInfluencesPerVertex(influences);
            }
            if (maxJoints > 0) {
                splitter.setMaxJoints(maxJoints);
            }
            while (splitter.hasNext()) {
                result.add(splitter.next());
            }
        }
        return result;
    }

    /**
     * Checks that every vertex of the pieces has the converted influences of its stored vertex, and that palettes are
     * within the limit and only have used joints.
     *
     * @param pieces        pieces of the split chunk.
     * @param layout        layout of the file.
     * @param storedPalette stored palette, or null.
     * @param influences    expected number of influences.
     * @param maxJoints     limit of joints, or 0 for none.
     * @throws GeometryDataException if the expected influences cannot be computed.
     */
    private static void assertStoredPieces(
            final List<DataChunk> pieces, final SkinLayout layout, final int[] storedPalette, final int influences,
            final int maxJoints) throws GeometryDataException {
        assertFalse(pieces.isEmpty());
        for (final var piece : pieces) {
            final var positions = piece.getVerticesCoordinatesData();
            final var palette = piece.getJointPalette();
            final var joints = piece.getJointIndicesData();
            final var weights = piece.getJointWeightsData();
            final var used = new TreeSet<Integer>();
            assertEquals(influences, piece.getInfluencesPerVertex());
            assertEquals(positions.length / XYZ * influences, joints.length);
            assertEquals(joints.length, weights.length);
            for (var j = 0; j < positions.length / XYZ; j++) {
                final var vertex = (int) (positions[j * XYZ] / POSITION_FACTOR);
                final var expected = expectedInfluences(layout, layout.constant() ? 0 : vertex, storedPalette,
                        influences);
                for (var k = 0; k < influences; k++) {
                    final var weight = expected.getJointWeightsData()[k];
                    var joint = Short.toUnsignedInt(joints[j * influences + k]);
                    if (maxJoints > 0) {
                        joint = weight > 0.0f ? palette[joint] : joint;
                    }
                    assertEquals(Float.floatToRawIntBits(weight),
                            Float.floatToRawIntBits(weights[j * influences + k]));
                    if (weight > 0.0f) {
                        assertEquals(Short.toUnsignedInt(expected.getJointIndicesData()[k]), joint);
                        used.add(joint);
                    }
                }
            }
            if (maxJoints > 0) {
                assertTrue(palette.length <= maxJoints);
                assertArrayEquals(used.stream().mapToInt(Integer::intValue).toArray(), palette);
            } else {
                assertNull(palette);
            }
        }
    }

    /**
     * Computes the influences expected for a stored element, converted in the heap.
     *
     * @param layout        layout of the file.
     * @param element       stored element.
     * @param storedPalette stored palette, or null.
     * @param influences    requested number of influences.
     * @return chunk of one vertex with the expected influences.
     * @throws GeometryDataException if a joint is out of the palette.
     */
    private static DataChunk expectedInfluences(final SkinLayout layout, final int element,
                                                final int[] storedPalette, final int influences)
            throws GeometryDataException {
        final var joints = new short[layout.influences()];
        final var weights = new float[layout.influences()];
        for (var k = 0; k < layout.influences(); k++) {
            joints[k] = (short) storedJoint(layout, element, k);
            weights[k] = storedWeight(layout, k);
        }
        final var chunk = new DataChunk();
        chunk.setInfluencesPerVertex(layout.influences());
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        chunk.setJointPalette(storedPalette);
        ChunkInfluences.adapt(chunk, influences);
        return chunk;
    }

    /**
     * Layout of the influences of a file with a stored chunk.
     *
     * @param order      byte order.
     * @param influences stored influences per vertex.
     * @param constant   true if all the vertices share one element of influences.
     * @param indexed    true if the chunk has indices.
     */
    private record SkinLayout(ByteOrder order, int influences, boolean constant, boolean indexed) {
    }
}
