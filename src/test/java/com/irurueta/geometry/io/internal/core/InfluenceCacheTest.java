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

import java.io.IOException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link InfluenceCache}.
 */
class InfluenceCacheTest {

    /**
     * Number of positions.
     */
    private static final int POSITIONS = 7;

    /**
     * Number of influences of each position.
     */
    private static final int PER_VERTEX = 2;

    /**
     * Number of influences of a block, which holds two positions.
     */
    private static final int BLOCK_VALUES = 4;

    /**
     * Maximum number of influences held, which is two blocks.
     */
    private static final int MAX_VALUES = 8;

    /**
     * Checks that positions read in any order, with blocks being replaced and the last one being partial, give their
     * influences, and that the number of blocks held never passes the maximum.
     *
     * @throws Exception if something fails.
     */
    @Test
    void copy_whenBlocksAreReplaced_givesTheInfluencesOfEachPosition() throws Exception {
        final var joints = new ChunkStaging();
        final var weights = new ChunkStaging();
        try {
            final var cache = new InfluenceCache(influences(joints, weights), POSITIONS, BLOCK_VALUES, MAX_VALUES);
            final var copiedJoints = new short[PER_VERTEX * 2];
            final var copiedWeights = new float[PER_VERTEX * 2];

            for (final var position : new int[]{0, 6, 2, 1, 4, 0, 5, 3, 6, 6}) {
                cache.copy(position, copiedJoints, copiedWeights, PER_VERTEX);

                assertArrayEquals(new short[]{0, 0, (short) (2 * position), (short) (2 * position + 1)},
                        copiedJoints);
                assertArrayEquals(new float[]{0, 0, position, -position}, copiedWeights);
            }
            assertEquals(2, cache.size());
        } finally {
            joints.close();
            weights.close();
        }
    }

    /**
     * Checks that with the default sizes all the positions fit in one block.
     *
     * @throws Exception if something fails.
     */
    @Test
    void copy_whenDefaultSizes_holdsOneBlock() throws Exception {
        final var joints = new ChunkStaging();
        final var weights = new ChunkStaging();
        try {
            final var cache = new InfluenceCache(influences(joints, weights), POSITIONS);
            final var copiedJoints = new short[PER_VERTEX];
            final var copiedWeights = new float[PER_VERTEX];

            cache.copy(POSITIONS - 1, copiedJoints, copiedWeights, 0);
            cache.copy(0, copiedJoints, copiedWeights, 0);

            assertArrayEquals(new short[]{0, 1}, copiedJoints);
            assertEquals(1, cache.size());
        } finally {
            joints.close();
            weights.close();
        }
    }

    /**
     * Stages influences where the joints of position p are 2p and 2p+1, and its weights p and -p.
     *
     * @param joints  staging of joints.
     * @param weights staging of weights.
     * @return influences with their file accesses open.
     * @throws IOException if something fails.
     */
    private static StagedDeformation.Influences influences(final ChunkStaging joints, final ChunkStaging weights)
            throws IOException {
        joints.begin();
        weights.begin();
        for (var i = 0; i < POSITIONS; i++) {
            joints.putShort(2 * i);
            joints.putShort(2 * i + 1);
            weights.putFloat(i);
            weights.putFloat(-i);
        }
        joints.end();
        weights.end();
        joints.openFileAccess();
        weights.openFileAccess();
        return new StagedDeformation.Influences(joints, weights, PER_VERTEX);
    }
}
