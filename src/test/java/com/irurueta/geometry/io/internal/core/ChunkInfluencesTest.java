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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link ChunkInfluences}.
 */
class ChunkInfluencesTest {

    /**
     * Number of influences of the chunks.
     */
    private static final int INFLUENCES = 2;

    /**
     * Larger number of influences.
     */
    private static final int MORE_INFLUENCES = 3;

    /**
     * Stored palette with a joint that does not fit in a signed short.
     */
    private static final int[] PALETTE = {4, 40_000, 9};

    /**
     * Position out of the palette.
     */
    private static final int OUT_OF_PALETTE = 3;

    /**
     * Joint that does not fit in an unsigned short.
     */
    private static final int HUGE_JOINT = 70_000;

    /**
     * Weights of two vertices, which do not add up to one.
     */
    private static final float[] WEIGHTS = {0.3f, 0.3f, 0.7f, 0.0f};

    /**
     * Checks that positions of the palette become joints of the skin, free places get joint 0, the palette is removed
     * and the arrays and weights are kept when the number of influences does not change.
     *
     * @throws GeometryDataException if the chunk is not valid.
     */
    @Test
    void adapt_whenChunkHasPaletteAndSameInfluences_resolvesJointsInPlace() throws GeometryDataException {
        final var joints = new short[]{1, 2, 0, OUT_OF_PALETTE};
        final var weights = WEIGHTS.clone();
        final var chunk = chunk(joints, weights, PALETTE);

        ChunkInfluences.adapt(chunk, INFLUENCES);

        assertNull(chunk.getJointPalette());
        assertSame(joints, chunk.getJointIndicesData());
        assertSame(weights, chunk.getJointWeightsData());
        assertArrayEquals(new short[]{(short) 40_000, 9, 4, 0}, joints);
        assertArrayEquals(WEIGHTS, weights);
    }

    /**
     * Checks that a chunk without palette and with the requested influences does not change.
     *
     * @throws GeometryDataException if the chunk is not valid.
     */
    @Test
    void adapt_whenNothingToConvert_keepsValues() throws GeometryDataException {
        final var joints = new short[]{5, 6, 7, 8};
        final var chunk = chunk(joints, WEIGHTS.clone(), null);

        ChunkInfluences.adapt(chunk, INFLUENCES);

        assertArrayEquals(new short[]{5, 6, 7, 8}, chunk.getJointIndicesData());
        assertArrayEquals(WEIGHTS, chunk.getJointWeightsData());
    }

    /**
     * Checks that extra influences are dropped, the first one winning a tie, and weights are normalized.
     *
     * @throws GeometryDataException if the chunk is not valid.
     */
    @Test
    void adapt_whenFewerInfluencesAreRequested_keepsLargestWeights() throws GeometryDataException {
        final var chunk = chunk(new short[]{0, 1, 2, 0}, WEIGHTS.clone(), PALETTE);

        ChunkInfluences.adapt(chunk, 1);

        assertEquals(1, chunk.getInfluencesPerVertex());
        assertNull(chunk.getJointPalette());
        assertArrayEquals(new short[]{4, 9}, chunk.getJointIndicesData());
        assertArrayEquals(new float[]{1.0f, 1.0f}, chunk.getJointWeightsData());
    }

    /**
     * Checks that missing influences are padded.
     *
     * @throws GeometryDataException if the chunk is not valid.
     */
    @Test
    void adapt_whenMoreInfluencesAreRequested_padsWithZeros() throws GeometryDataException {
        final var chunk = chunk(new short[]{5, 6, 7, 8}, WEIGHTS.clone(), null);

        ChunkInfluences.adapt(chunk, MORE_INFLUENCES);

        assertEquals(MORE_INFLUENCES, chunk.getInfluencesPerVertex());
        assertArrayEquals(new short[]{5, 6, 0, 7, 0, 0}, chunk.getJointIndicesData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.0f, 1.0f, 0.0f, 0.0f}, chunk.getJointWeightsData());
    }

    /**
     * Checks that a chunk without joints or weights only loses its palette, so that a reading without a limit of joints
     * never returns one.
     *
     * @param hasJoints true to set joints and no weights, false to set weights and no joints.
     * @throws GeometryDataException if the chunk is not valid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void adapt_whenChunkHasNoInfluences_onlyRemovesPalette(final boolean hasJoints) throws GeometryDataException {
        final var joints = hasJoints ? new short[INFLUENCES] : null;
        final var weights = hasJoints ? null : new float[INFLUENCES];
        final var chunk = chunk(joints, weights, PALETTE);

        ChunkInfluences.adapt(chunk, MORE_INFLUENCES);

        assertSame(joints, chunk.getJointIndicesData());
        assertSame(weights, chunk.getJointWeightsData());
        assertNull(chunk.getJointPalette());
        assertEquals(INFLUENCES, chunk.getInfluencesPerVertex());
    }

    /**
     * Checks that a weighted position out of the palette is rejected.
     */
    @Test
    void adapt_whenPositionIsOutOfPalette_throwsGeometryDataException() {
        final var chunk = chunk(new short[]{OUT_OF_PALETTE, 0, 0, 0}, WEIGHTS.clone(), PALETTE);

        assertThrows(GeometryDataException.class, () -> ChunkInfluences.adapt(chunk, INFLUENCES));
    }

    /**
     * Checks that a palette whose joints are not unsigned shorts is rejected.
     *
     * @param joint invalid joint.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, HUGE_JOINT})
    void adapt_whenPaletteJointIsInvalid_throwsGeometryDataException(final int joint) {
        final var chunk = chunk(new short[]{0, 0, 0, 0}, WEIGHTS.clone(), new int[]{joint});

        assertThrows(GeometryDataException.class, () -> ChunkInfluences.adapt(chunk, INFLUENCES));
    }

    /**
     * Checks that at least one influence is required.
     */
    @Test
    void adapt_whenInfluencesAreZero_throwsIllegalArgumentException() {
        final var chunk = new DataChunk();

        assertThrows(IllegalArgumentException.class, () -> ChunkInfluences.adapt(chunk, 0));
    }

    /**
     * Creates a chunk with influences.
     *
     * @param joints  joints, or null.
     * @param weights weights, or null.
     * @param palette palette, or null.
     * @return the chunk.
     */
    private static DataChunk chunk(final short[] joints, final float[] weights, final int[] palette) {
        final var chunk = new DataChunk();
        chunk.setInfluencesPerVertex(INFLUENCES);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        chunk.setJointPalette(palette);
        return chunk;
    }
}
