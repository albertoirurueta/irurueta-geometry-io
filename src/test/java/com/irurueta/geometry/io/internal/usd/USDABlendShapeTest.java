/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.statistics.UniformRandomizer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Random;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Tests {@link USDABlendShape}.
 */
class USDABlendShapeTest {

    /**
     * Seed of the random data.
     */
    private static final long SEED = 1234L;

    /**
     * Prefix of the temporary files.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-";

    /**
     * Path of the prim of the shape.
     */
    private static final String PATH = "/Root/Mesh/Smile";

    /**
     * Number of values of an offset.
     */
    private static final int XYZ = 3;

    /**
     * Number of points of the random tests.
     */
    private static final int POINTS = 2000;

    /**
     * Number of point indices of the random tests.
     */
    private static final int INDICES = 1500;

    /**
     * Small size of the blocks, so that there are several.
     */
    private static final int SMALL_BLOCK = 64;

    /**
     * Small total size of the windows, so that they are refilled.
     */
    private static final int SMALL_WINDOW = 100;

    /**
     * Factor between an offset and its normal offset.
     */
    private static final float NORMAL_FACTOR = 10.0f;

    /**
     * Staging with the arrays of the shape.
     */
    private final ChunkStaging source = new ChunkStaging();

    /**
     * Starts writing the source staging.
     *
     * @throws IOException if an I/O error occurs.
     */
    @BeforeEach
    void beginSource() throws IOException {
        source.begin();
    }

    /**
     * Deletes the source staging.
     */
    @AfterEach
    void closeSource() {
        source.close();
    }

    /**
     * Without point indices the offsets are the deltas.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    @Test
    void stage_whenNoPointIndices_writesOffsets() throws IOException, GeometryDataException {
        final var shape = new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f), null, null);
        source.end();

        try (final var result = USDABlendShape.stage(PATH, source, shape, 2)) {
            assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f}, read(result.positions()));
            assertNull(result.normals());
            assertEquals(2L, result.positions().count());
            assertEquals(StagedMesh.BY_VERTEX, result.positions().slot());
        }
    }

    /**
     * Normal offsets are staged in the same order as the offsets, and points without offset get 0.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    @Test
    void stage_whenSparseNormalOffsets_writesZeroForOtherPoints() throws IOException, GeometryDataException {
        final var shape = new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f),
                floats(false, 4.0f, 5.0f, 6.0f), ints(false, 1));
        source.end();

        try (final var result = USDABlendShape.stage(PATH, source, shape, XYZ)) {
            assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 2.0f, 3.0f, 0.0f, 0.0f, 0.0f},
                    read(result.positions()));
            assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 4.0f, 5.0f, 6.0f, 0.0f, 0.0f, 0.0f},
                    read(result.normals()));
        }
    }

    /**
     * Ascending indices over several blocks do not need sorting.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    @Test
    void stage_whenAscendingIndicesOverSeveralBlocks_writesDeltaOfEachPoint()
            throws IOException, GeometryDataException {
        final var indices = new int[INDICES];
        for (var i = 0; i < INDICES; i++) {
            // every point is repeated once and some points are left out
            indices[i] = i / 2;
        }

        assertDeltas(indices);
    }

    /**
     * Indices in any order over several blocks are sorted, and a repeated point gets its last offset.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    @Test
    void stage_whenRandomIndicesOverSeveralBlocks_writesLastOffsetOfEachPoint()
            throws IOException, GeometryDataException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var indices = new int[INDICES];
        for (var i = 0; i < INDICES; i++) {
            indices[i] = randomizer.nextInt(0, POINTS);
        }

        assertDeltas(indices);
    }

    /**
     * A shape without offsets and with indices gives zero deltas.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    @Test
    void stage_whenEmptySparseShape_writesZeros() throws IOException, GeometryDataException {
        final var shape = new USDABlendShape.Shape(floats(false), null, ints(false));
        source.end();

        try (final var result = USDABlendShape.stage(PATH, source, shape, 2)) {
            assertArrayEquals(new float[2 * XYZ], read(result.positions()));
        }
    }

    /**
     * Offsets that are not triples fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenOffsetsAreNotTriples_throwsGeometryDataException() throws IOException {
        assertFails("3 values", new USDABlendShape.Shape(floats(false, 1.0f), null, null), 1);
    }

    /**
     * Offsets and normal offsets of different lengths fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenNormalOffsetsDoNotMatch_throwsGeometryDataException() throws IOException {
        assertFails("normal offsets",
                new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f), floats(false), null), 1);
    }

    /**
     * Without indices there must be one offset for each point.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenOffsetsDoNotMatchPoints_throwsGeometryDataException() throws IOException {
        assertFails("1 offsets and 2 points",
                new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f), null, null), 2);
    }

    /**
     * There must be one offset for each index.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndicesDoNotMatchOffsets_throwsGeometryDataException() throws IOException {
        assertFails("2 point indices and 1 offsets",
                new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f), null, ints(false, 0, 1)), 2);
    }

    /**
     * An index that is not a point fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndexIsTooLarge_throwsGeometryDataException() throws IOException {
        assertFails("Point index out of range: 2",
                new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f), null, ints(false, 2)), 2);
    }

    /**
     * A negative index fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndexIsNegative_throwsGeometryDataException() throws IOException {
        assertFails("Point index out of range: -1",
                new USDABlendShape.Shape(floats(false, 1.0f, 2.0f, 3.0f), null, ints(false, -1)), 2);
    }

    /**
     * Points that cannot be numbered with an int fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenTooManyPoints_throwsGeometryDataException() throws IOException {
        assertFails("cannot be numbered", new USDABlendShape.Shape(floats(false), null, ints(false)),
                Integer.MAX_VALUE + 1L);
    }

    /**
     * No temporary file remains after closing the result, not even the one of the sorted blocks.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    @Test
    void close_whenIndicesWereSorted_leavesNoTemporaryFiles() throws IOException, GeometryDataException {
        final var offsets = floats(false, new float[2 * XYZ]);
        final var shape = new USDABlendShape.Shape(offsets, offsets, ints(false, 1, 0));
        source.end();
        final var before = temporaryFiles();

        final var result = USDABlendShape.stage(PATH, source, shape, 2, 1, SMALL_WINDOW);
        result.close();

        assertEquals(before, temporaryFiles());
    }

    /**
     * Stages a shape with given indices and normal offsets, and checks the deltas of every point.
     *
     * @param indices point indices.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the shape cannot be staged.
     */
    private void assertDeltas(final int[] indices) throws IOException, GeometryDataException {
        final var offsets = new float[indices.length * XYZ];
        final var normalOffsets = new float[indices.length * XYZ];
        final var expected = new float[POINTS * XYZ];
        final var expectedNormals = new float[POINTS * XYZ];
        for (var i = 0; i < indices.length; i++) {
            for (var c = 0; c < XYZ; c++) {
                offsets[i * XYZ + c] = i * XYZ + c + 1.0f;
                normalOffsets[i * XYZ + c] = offsets[i * XYZ + c] * NORMAL_FACTOR;
                expected[indices[i] * XYZ + c] = offsets[i * XYZ + c];
                expectedNormals[indices[i] * XYZ + c] = normalOffsets[i * XYZ + c];
            }
        }
        final var shape = new USDABlendShape.Shape(floats(false, offsets), floats(false, normalOffsets),
                ints(false, indices));
        source.end();

        try (final var result = USDABlendShape.stage(PATH, source, shape, POINTS, SMALL_BLOCK, SMALL_WINDOW)) {
            assertArrayEquals(expected, read(result.positions()));
            assertArrayEquals(expectedNormals, read(result.normals()));
        }
    }

    /**
     * Checks that staging fails, naming the prim, and leaves no temporary file.
     *
     * @param message part of the message of the error.
     * @param shape   arrays of the shape.
     * @param points  number of points.
     * @throws IOException if an I/O error occurs.
     */
    private void assertFails(final String message, final USDABlendShape.Shape shape, final long points)
            throws IOException {
        source.end();
        final var before = temporaryFiles();

        final var e = assertThrows(GeometryDataException.class,
                () -> USDABlendShape.stage(PATH, source, shape, points));

        assertTrue(e.getMessage().startsWith("Prim " + PATH + ": "), e.getMessage());
        assertTrue(e.getMessage().contains(message), e.getMessage());
        assertEquals(before, temporaryFiles());
    }

    /**
     * Reads all the values of a staged array.
     *
     * @param array array.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is too short.
     */
    private static float[] read(final StagedMesh.StagedArray array) throws IOException, GeometryDataException {
        array.staging().openFileAccess();
        return array.staging().readFloats(array.offset(), (int) array.count() * array.components());
    }

    /**
     * Stages floats in the source.
     *
     * @param constant true if the array has one element for the whole prim.
     * @param values   values.
     * @return position of the array.
     * @throws IOException if an I/O error occurs.
     */
    private USDAModel.StagedArray floats(final boolean constant, final float... values) throws IOException {
        final var offset = source.position();
        for (final var value : values) {
            source.putFloat(value);
        }
        return new USDAModel.StagedArray(offset, values.length, 1, constant);
    }

    /**
     * Stages integers in the source.
     *
     * @param constant true if the array has one element for the whole prim.
     * @param values   values.
     * @return position of the array.
     * @throws IOException if an I/O error occurs.
     */
    private USDAModel.StagedArray ints(final boolean constant, final int... values) throws IOException {
        final var offset = source.position();
        for (final var value : values) {
            source.putInt(value);
        }
        return new USDAModel.StagedArray(offset, values.length, 1, constant);
    }

    /**
     * Gets the temporary files of the stagings.
     *
     * @return paths, sorted.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<Path> temporaryFiles() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.filter(file -> file.getFileName().toString().startsWith(TEMPORARY_PREFIX))
                    .sorted().toList();
        }
    }
}
