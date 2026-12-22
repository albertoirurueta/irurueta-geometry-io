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

import com.irurueta.algebra.AlgebraException;
import com.irurueta.geometry.io.DataChunk;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link BoundingBox}.
 */
class BoundingBoxTest {

    /**
     * Maximum allowed error: limits are copied, so they must be exact.
     */
    private static final float ABSOLUTE_ERROR = 0.0f;

    /**
     * Limits of the first chunk added to boxes.
     */
    private static final Limits FIRST = new Limits(1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f);

    /**
     * Limits of a chunk that expands every limit of {@link #FIRST}.
     */
    private static final Limits EXPANDING = new Limits(0.0f, 1.0f, 2.0f, 5.0f, 6.0f, 7.0f);

    /**
     * Limits of a chunk contained in the box resulting from adding {@link #FIRST} and {@link #EXPANDING}.
     */
    private static final Limits CONTAINED = new Limits(0.5f, 1.5f, 2.5f, 4.5f, 5.5f, 6.5f);

    /**
     * Limits of the first chunk having only negative coordinates.
     */
    private static final Limits NEGATIVE_FIRST = new Limits(-4.0f, -5.0f, -6.0f, -1.0f, -2.0f, -3.0f);

    /**
     * Limits of the second chunk having only negative coordinates.
     */
    private static final Limits NEGATIVE_SECOND = new Limits(-3.0f, -7.0f, -5.0f, -0.5f, -1.0f, -4.0f);

    /**
     * Limits of the box resulting from adding both negative chunks.
     */
    private static final Limits NEGATIVE_RESULT = new Limits(-4.0f, -7.0f, -6.0f, -0.5f, -1.0f, -3.0f);

    /**
     * Checks that an empty box has inverted limits.
     */
    @Test
    void constructor_whenNoChunksAdded_hasInvertedLimits() {
        final var box = new BoundingBox();

        assertLimits(new Limits(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
                -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE), box);
    }

    /**
     * Checks that a box takes the limits of its only chunk.
     */
    @Test
    void add_whenOneChunk_takesLimitsOfChunk() {
        final var box = new BoundingBox();
        box.add(chunk(FIRST));

        assertLimits(FIRST, box);
    }

    /**
     * Checks that limits only grow when a chunk exceeds them.
     */
    @Test
    void add_whenSeveralChunks_limitsOnlyGrow() {
        final var box = new BoundingBox();
        box.add(chunk(FIRST));
        // expands every limit
        box.add(chunk(EXPANDING));
        // contained in the current box: nothing changes
        box.add(chunk(CONTAINED));

        assertLimits(EXPANDING, box);
    }

    /**
     * Checks that limits are correct when all coordinates are negative.
     */
    @Test
    void add_whenNegativeCoordinates_limitsAreCorrect() {
        final var box = new BoundingBox();
        box.add(chunk(NEGATIVE_FIRST));
        box.add(chunk(NEGATIVE_SECOND));

        assertLimits(NEGATIVE_RESULT, box);
    }

    /**
     * Checks that the transformed corners are used when a chunk has a transform.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void add_whenChunkHasTransform_usesTransformedCorners() throws AlgebraException {
        final var box = new BoundingBox();
        final var chunk = chunk(FIRST);
        chunk.setTransform(TestTransformations.rotationZ());
        box.add(chunk);

        // x' = -y, y' = x
        assertLimits(new Limits(-5.0f, 1.0f, 3.0f, -2.0f, 4.0f, 6.0f), box);
    }

    /**
     * Checks that a translation moves the limits of a chunk, also with a large offset.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void add_whenTranslationWithLargeOffset_movesLimits() throws AlgebraException {
        final var box = new BoundingBox();
        final var chunk = chunk(FIRST);
        chunk.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, 4_500_000,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));
        box.add(chunk);

        assertLimits(new Limits(4_500_001.0f, 2.0f, 3.0f, 4_500_004.0f, 5.0f, 6.0f), box);
    }

    /**
     * Checks that a chunk without a valid box is not changed by its transform.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void add_whenTransformAndNoBox_keepsEmptyBox() throws AlgebraException {
        final var box = new BoundingBox();
        final var chunk = new DataChunk();
        chunk.setTransform(TestTransformations.rotationZ());
        box.add(chunk);

        assertLimits(new Limits(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
                -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE), box);
    }

    /**
     * Creates a chunk having provided limits.
     *
     * @param limits limits of the chunk.
     * @return a new chunk.
     */
    private static DataChunk chunk(final Limits limits) {
        final var chunk = new DataChunk();
        chunk.setMinX(limits.minX());
        chunk.setMinY(limits.minY());
        chunk.setMinZ(limits.minZ());
        chunk.setMaxX(limits.maxX());
        chunk.setMaxY(limits.maxY());
        chunk.setMaxZ(limits.maxZ());
        return chunk;
    }

    /**
     * Asserts that a box has the expected limits.
     *
     * @param expected expected limits.
     * @param box      box to be checked.
     */
    private static void assertLimits(final Limits expected, final BoundingBox box) {
        assertEquals(expected.minX(), box.getMinX(), ABSOLUTE_ERROR);
        assertEquals(expected.minY(), box.getMinY(), ABSOLUTE_ERROR);
        assertEquals(expected.minZ(), box.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(expected.maxX(), box.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(expected.maxY(), box.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(expected.maxZ(), box.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Limits of a box or chunk.
     *
     * @param minX minimum x.
     * @param minY minimum y.
     * @param minZ minimum z.
     * @param maxX maximum x.
     * @param maxY maximum y.
     * @param maxZ maximum z.
     */
    private record Limits(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
    }
}
