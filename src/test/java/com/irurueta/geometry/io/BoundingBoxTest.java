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
     * Creates a chunk having provided limits.
     *
     * @param minX minimum x.
     * @param minY minimum y.
     * @param minZ minimum z.
     * @param maxX maximum x.
     * @param maxY maximum y.
     * @param maxZ maximum z.
     * @return a new chunk.
     */
    private static DataChunk chunk(final float minX, final float minY, final float minZ,
                                   final float maxX, final float maxY, final float maxZ) {
        final var chunk = new DataChunk();
        chunk.setMinX(minX);
        chunk.setMinY(minY);
        chunk.setMinZ(minZ);
        chunk.setMaxX(maxX);
        chunk.setMaxY(maxY);
        chunk.setMaxZ(maxZ);
        return chunk;
    }

    /**
     * Checks that an empty box has inverted limits.
     */
    @Test
    void testNoChunks() {
        final var box = new BoundingBox();

        assertEquals(Float.MAX_VALUE, box.getMinX(), ABSOLUTE_ERROR);
        assertEquals(Float.MAX_VALUE, box.getMinY(), ABSOLUTE_ERROR);
        assertEquals(Float.MAX_VALUE, box.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, box.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, box.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, box.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a box takes the limits of its only chunk.
     */
    @Test
    void testOneChunk() {
        final var box = new BoundingBox();
        box.add(chunk(1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f));

        assertEquals(1.0f, box.getMinX(), ABSOLUTE_ERROR);
        assertEquals(2.0f, box.getMinY(), ABSOLUTE_ERROR);
        assertEquals(3.0f, box.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(4.0f, box.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(5.0f, box.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(6.0f, box.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that limits only grow when a chunk exceeds them.
     */
    @Test
    void testSeveralChunks() {
        final var box = new BoundingBox();
        box.add(chunk(1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f));
        // expands every limit
        box.add(chunk(0.0f, 1.0f, 2.0f, 5.0f, 6.0f, 7.0f));
        // contained in the current box: nothing changes
        box.add(chunk(0.5f, 1.5f, 2.5f, 4.5f, 5.5f, 6.5f));

        assertEquals(0.0f, box.getMinX(), ABSOLUTE_ERROR);
        assertEquals(1.0f, box.getMinY(), ABSOLUTE_ERROR);
        assertEquals(2.0f, box.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(5.0f, box.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(6.0f, box.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(7.0f, box.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that limits are correct when all coordinates are negative.
     */
    @Test
    void testNegativeValues() {
        final var box = new BoundingBox();
        box.add(chunk(-4.0f, -5.0f, -6.0f, -1.0f, -2.0f, -3.0f));
        box.add(chunk(-3.0f, -7.0f, -5.0f, -0.5f, -1.0f, -4.0f));

        assertEquals(-4.0f, box.getMinX(), ABSOLUTE_ERROR);
        assertEquals(-7.0f, box.getMinY(), ABSOLUTE_ERROR);
        assertEquals(-6.0f, box.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(-0.5f, box.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(-1.0f, box.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(-3.0f, box.getMaxZ(), ABSOLUTE_ERROR);
    }
}
