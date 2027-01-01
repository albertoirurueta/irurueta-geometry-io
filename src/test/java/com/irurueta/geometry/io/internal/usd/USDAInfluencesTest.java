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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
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
 * Tests {@link USDAInfluences}.
 */
class USDAInfluencesTest {

    /**
     * Seed of the random data.
     */
    private static final long SEED = 1234L;

    /**
     * Prefix of the temporary files.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-";

    /**
     * Path of the prim of the mesh.
     */
    private static final String PATH = "/Root/Mesh";

    /**
     * Number of joints of the skeleton.
     */
    private static final int JOINTS = 5;

    /**
     * Number of points that need several blocks.
     */
    private static final int MANY_POINTS = 10_000;

    /**
     * Number of influences of each element of the primvars with many influences.
     */
    private static final int MANY_INFLUENCES = 4;

    /**
     * Number of influences of three values.
     */
    private static final int THREE = 3;

    /**
     * Number of values written for two points of three influences.
     */
    private static final int PADDED_VALUES = 6;

    /**
     * Half of the total weight.
     */
    private static final float HALF = 0.5f;

    /**
     * Smaller weight of the constant influences.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Larger weight of the constant influences.
     */
    private static final float THREE_QUARTERS = 0.75f;

    /**
     * Largest difference of a weight.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Staging with the primvars.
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
     * The largest weights are kept and normalized.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenMoreInfluencesThanLimit_keepsLargestWeights() throws IOException, GeometryDataException {
        final var primvars = primvars(MANY_INFLUENCES, ints(false, 0, 1, 2, 3, 4, 3, 2, 1),
                floats(false, 0.1f, 0.4f, 0.2f, 0.3f, 0.25f, 0.25f, 0.25f, 0.25f));

        try (final var result = stage(primvars, 2, null, 2)) {
            assertArrayEquals(new int[]{1, 3, 4, 3}, joints(result, MANY_INFLUENCES));
            assertArrayEquals(new float[]{4.0f / 7.0f, 3.0f / 7.0f, HALF, HALF}, weights(result, MANY_INFLUENCES),
                    DELTA);
            assertFalse(result.usesAdditionalJoint());
            assertEquals(2, result.influences().influencesPerVertex());
        }
    }

    /**
     * Free places are padded with joint 0 and weight 0.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenFewerInfluencesThanLimit_padsWithZeros() throws IOException, GeometryDataException {
        final var primvars = primvars(1, ints(false, 2, 4), floats(false, HALF, 2.0f));

        try (final var result = stage(primvars, 2, null, THREE)) {
            assertArrayEquals(new int[]{2, 0, 0, 4, 0, 0}, joints(result, PADDED_VALUES));
            assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f}, weights(result, PADDED_VALUES), DELTA);
        }
    }

    /**
     * Constant influences are given to every point.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenConstant_givesSameInfluencesToEveryPoint() throws IOException, GeometryDataException {
        final var primvars = primvars(2, ints(true, 1, 2), floats(true, 1.0f, 3.0f));

        try (final var result = stage(primvars, MANY_POINTS, null, 2)) {
            final var joints = joints(result, 2 * MANY_POINTS);
            final var weights = weights(result, 2 * MANY_POINTS);
            for (var i = 0; i < MANY_POINTS; i++) {
                assertEquals(1, joints[2 * i]);
                assertEquals(2, joints[2 * i + 1]);
                assertEquals(QUARTER, weights[2 * i], DELTA);
                assertEquals(THREE_QUARTERS, weights[2 * i + 1], DELTA);
            }
            assertFalse(result.usesAdditionalJoint());
        }
    }

    /**
     * Constant influences without a positive weight make every point follow the additional joint.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenConstantWithoutWeight_usesAdditionalJoint() throws IOException, GeometryDataException {
        final var primvars = primvars(1, ints(true, 1), floats(true, 0.0f));

        try (final var result = stage(primvars, 2, null, 1)) {
            assertArrayEquals(new int[]{JOINTS, JOINTS}, joints(result, 2));
            assertArrayEquals(new float[]{1.0f, 1.0f}, weights(result, 2), DELTA);
            assertTrue(result.usesAdditionalJoint());
        }
    }

    /**
     * A mesh without points has no influences and does not need the additional joint.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenConstantAndNoPoints_writesNothing() throws IOException, GeometryDataException {
        final var primvars = primvars(1, ints(true, 1), floats(true, 0.0f));

        try (final var result = stage(primvars, 0, null, 1)) {
            assertFalse(result.usesAdditionalJoint());
            assertEquals(0L, Files.size(result.influences().joints().getPath()));
        }
    }

    /**
     * The joints of the mesh are translated to those of the skeleton.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenJointMap_writesJointsOfSkeleton() throws IOException, GeometryDataException {
        final var primvars = primvars(1, ints(false, 0, 1, 2), floats(false, 1.0f, 1.0f, 1.0f));

        try (final var result = stage(primvars, THREE, new int[]{4, 2, 0}, 1)) {
            assertArrayEquals(new int[]{4, 2, 0}, joints(result, THREE));
        }
    }

    /**
     * A point without a positive weight follows the additional joint.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenPointWithoutPositiveWeight_usesAdditionalJoint() throws IOException, GeometryDataException {
        final var primvars = primvars(2, ints(false, 1, 2, 1, 2), floats(false, 0.0f, -1.0f, 1.0f, 0.0f));

        try (final var result = stage(primvars, 2, null, 2)) {
            assertArrayEquals(new int[]{JOINTS, 0, 1, 0}, joints(result, MANY_INFLUENCES));
            assertArrayEquals(new float[]{1.0f, 0.0f, 1.0f, 0.0f}, weights(result, MANY_INFLUENCES), DELTA);
            assertTrue(result.usesAdditionalJoint());
        }
    }

    /**
     * An index out of range does not matter if its weight is 0.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenIndexOutOfRangeWithZeroWeight_ignoresIt() throws IOException, GeometryDataException {
        final var primvars = primvars(THREE, ints(false, -1, 3, JOINTS), floats(false, 0.0f, 1.0f, 0.0f));

        try (final var result = stage(primvars, 1, null, 1)) {
            assertArrayEquals(new int[]{3}, joints(result, 1));
        }
    }

    /**
     * Every point of several blocks gets its own influences.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void stage_whenSeveralBlocks_writesEveryPoint() throws IOException, GeometryDataException {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var indices = new int[MANY_POINTS];
        final var values = new float[MANY_POINTS];
        for (var i = 0; i < MANY_POINTS; i++) {
            indices[i] = randomizer.nextInt(0, JOINTS);
            values[i] = 1.0f;
        }
        final var primvars = primvars(1, ints(false, indices), floats(false, values));

        try (final var result = stage(primvars, MANY_POINTS, null, 1)) {
            assertArrayEquals(indices, joints(result, MANY_POINTS));
            assertArrayEquals(values, weights(result, MANY_POINTS), DELTA);
        }
    }

    /**
     * An index out of range with a weight fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndexOutOfRange_throwsGeometryDataException() throws IOException {
        assertFails("Joint index out of range: " + JOINTS,
                primvars(1, ints(false, JOINTS), floats(false, 1.0f)), 1, null);
    }

    /**
     * A negative index with a weight fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndexIsNegative_throwsGeometryDataException() throws IOException {
        assertFails("Joint index out of range: -1", primvars(1, ints(false, -1), floats(false, HALF)), 1, null);
    }

    /**
     * With a map, the range is the one of the joints of the mesh.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndexOutOfRangeOfMap_throwsGeometryDataException() throws IOException {
        assertFails("Joint index out of range: 2", primvars(1, ints(false, 2), floats(false, 1.0f)), 1,
                new int[]{0, 1});
    }

    /**
     * Indices and weights of different lengths fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndicesAndWeightsDiffer_throwsGeometryDataException() throws IOException {
        assertFails("2 joint indices and 1 joint weights",
                primvars(1, ints(false, 0, 1), floats(false, 1.0f)), 2, null);
    }

    /**
     * A length that does not match the points fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenLengthDoesNotMatchPoints_throwsGeometryDataException() throws IOException {
        assertFails("2 joint influences instead of 1 for each of 3 elements",
                primvars(1, ints(false, 0, 1), floats(false, 1.0f, 1.0f)), THREE, null);
    }

    /**
     * A length that is not a multiple of the element size fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenLengthIsNotMultipleOfElementSize_throwsGeometryDataException() throws IOException {
        assertFails("3 joint influences instead of 2",
                primvars(2, ints(false, 0, 1, 2), floats(false, 1.0f, 1.0f, 1.0f)), 1, null);
    }

    /**
     * Constant primvars must have exactly one element.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenConstantHasSeveralElements_throwsGeometryDataException() throws IOException {
        assertFails("for each of 1 elements", primvars(1, ints(true, 0, 1), floats(true, 1.0f, 1.0f)), 2, null);
    }

    /**
     * An element size of 0 fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenElementSizeIsZero_throwsGeometryDataException() throws IOException {
        assertFails("element size", primvars(0, ints(false, 0), floats(false, 1.0f)), 1, null);
    }

    /**
     * An element size over the maximum fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenElementSizeIsTooLarge_throwsGeometryDataException() throws IOException {
        assertFails("element size", primvars(USDAInfluences.MAX_ELEMENT_SIZE + 1, ints(false, 0),
                floats(false, 1.0f)), 1, null);
    }

    /**
     * Primvars with different interpolations fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenInterpolationsDiffer_throwsGeometryDataException() throws IOException {
        assertFails("different interpolations", primvars(1, ints(true, 0), floats(false, 1.0f)), 1, null);
    }

    /**
     * Face varying influences fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenInterpolationIsNotSupported_throwsGeometryDataException() throws IOException {
        final var indices = new USDAModel.StagedArray(0L, 1L, 1, USDAModel.Interpolation.FACE_VARYING, null);

        assertFails("vertex or constant", primvars(1, indices, indices), 1, null);
    }

    /**
     * Indexed influences fail.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenIndexed_throwsGeometryDataException() throws IOException {
        final var plain = ints(false, 0);
        final var indexed = new USDAModel.StagedArray(0L, 1L, 1, USDAModel.Interpolation.VERTEX, plain);

        assertFails("Indexed", primvars(1, indexed, plain), 1, null);
        assertFails("Indexed", primvars(1, plain, indexed), 1, null);
    }

    /**
     * A skeleton with too many joints fails.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenTooManyJoints_throwsGeometryDataException() throws IOException {
        final var primvars = primvars(1, ints(false, 0), floats(false, 1.0f));
        source.end();

        final var e = assertThrows(GeometryDataException.class, () -> USDAInfluences.stage(PATH, source, primvars,
                1, SceneSkin.MAX_JOINTS + 1, null, 1));

        assertTrue(e.getMessage().contains("joints"), e.getMessage());
    }

    /**
     * The additional joint does not fit in a skin that is full.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void stage_whenAdditionalJointDoesNotFit_throwsGeometryDataException() throws IOException {
        final var primvars = primvars(1, ints(false, 0), floats(false, 0.0f));
        source.end();

        final var e = assertThrows(GeometryDataException.class, () -> USDAInfluences.stage(PATH, source, primvars,
                1, SceneSkin.MAX_JOINTS, null, 1));

        assertTrue(e.getMessage().startsWith("Prim " + PATH), e.getMessage());
    }

    /**
     * No temporary file remains after closing the result.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    @Test
    void close_whenInfluencesWereStaged_leavesNoTemporaryFiles() throws IOException, GeometryDataException {
        final var primvars = primvars(1, ints(false, 0), floats(false, 1.0f));
        source.end();
        final var before = temporaryFiles();

        final var result = USDAInfluences.stage(PATH, source, primvars, 1, JOINTS, null, 1);
        result.close();

        assertEquals(before, temporaryFiles());
    }

    /**
     * Stages influences after ending the writing of the source.
     *
     * @param primvars            primvars.
     * @param points              number of points.
     * @param jointMap            map of joints, or null.
     * @param influencesPerVertex influences kept for each point.
     * @return the result.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be staged.
     */
    private USDAInfluences.Result stage(final USDAInfluences.Primvars primvars, final long points,
                                        final int[] jointMap, final int influencesPerVertex)
            throws IOException, GeometryDataException {
        source.end();
        return USDAInfluences.stage(PATH, source, primvars, points, JOINTS, jointMap, influencesPerVertex);
    }

    /**
     * Checks that staging fails, naming the prim, and leaves no temporary file.
     *
     * @param message  part of the message of the error.
     * @param primvars primvars.
     * @param points   number of points.
     * @param jointMap map of joints, or null.
     * @throws IOException if an I/O error occurs.
     */
    private void assertFails(final String message, final USDAInfluences.Primvars primvars, final long points,
                             final int[] jointMap) throws IOException {
        source.end();
        final var before = temporaryFiles();

        final var e = assertThrows(GeometryDataException.class,
                () -> USDAInfluences.stage(PATH, source, primvars, points, JOINTS, jointMap, 1));

        assertTrue(e.getMessage().startsWith("Prim " + PATH + ": "), e.getMessage());
        assertTrue(e.getMessage().contains(message), e.getMessage());
        assertEquals(before, temporaryFiles());
    }

    /**
     * Creates primvars.
     *
     * @param elementSize element size.
     * @param indices     indices.
     * @param weights     weights.
     * @return the primvars.
     */
    private static USDAInfluences.Primvars primvars(final int elementSize, final USDAModel.StagedArray indices,
                                                    final USDAModel.StagedArray weights) {
        return new USDAInfluences.Primvars(indices, weights, elementSize);
    }

    /**
     * Reads the staged joints.
     *
     * @param result result.
     * @param count  number of values.
     * @return the joints.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is too short.
     */
    private static int[] joints(final USDAInfluences.Result result, final int count)
            throws IOException, GeometryDataException {
        final var staging = result.influences().joints();
        staging.openFileAccess();
        return staging.readInts(0L, Short.BYTES, count);
    }

    /**
     * Reads the staged weights.
     *
     * @param result result.
     * @param count  number of values.
     * @return the weights.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is too short.
     */
    private static float[] weights(final USDAInfluences.Result result, final int count)
            throws IOException, GeometryDataException {
        final var staging = result.influences().weights();
        staging.openFileAccess();
        return staging.readFloats(0L, count);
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
