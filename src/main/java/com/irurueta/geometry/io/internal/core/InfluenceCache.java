/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Reads the influences of single positions through a cache of blocks of consecutive positions, whose size has a maximum.
 * The least recently used block is replaced. It is used to know the joints of the vertices while a chunk is being
 * collected, when positions cannot be sorted as {@link StagedGather} does.
 * <p>
 * The file accesses of both stagings must be open. Instances are not thread safe.
 */
final class InfluenceCache {

    /**
     * Number of influences of a block, if a position does not have more.
     */
    private static final int BLOCK_VALUES = 512;

    /**
     * Base 2 logarithm of the maximum number of influences held.
     */
    private static final int MAX_VALUES_BITS = 21;

    /**
     * Maximum number of influences held, 12 MB of joints and weights.
     */
    private static final int MAX_VALUES = 1 << MAX_VALUES_BITS;

    /**
     * Initial capacity of the map of blocks.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Load factor of the map of blocks.
     */
    private static final float LOAD_FACTOR = 0.75f;

    /**
     * Influences in the files.
     */
    private final StagedDeformation.Influences influences;

    /**
     * Number of positions that have influences.
     */
    private final long positions;

    /**
     * Number of positions of a block.
     */
    private final int positionsPerBlock;

    /**
     * Maximum number of blocks held.
     */
    private final int maxBlocks;

    /**
     * Blocks by their number, from the least to the most recently used.
     */
    private final Map<Integer, Block> blocks = new LinkedHashMap<>(INITIAL_CAPACITY, LOAD_FACTOR, true);

    /**
     * Number of the last block used, or -1 if there is none.
     */
    private int lastNumber = -1;

    /**
     * Last block used, or null.
     */
    private Block last;

    /**
     * Constructor.
     *
     * @param influences influences in the files.
     * @param positions  number of positions that have influences.
     */
    InfluenceCache(final StagedDeformation.Influences influences, final long positions) {
        this(influences, positions, BLOCK_VALUES, MAX_VALUES);
    }

    /**
     * Constructor with the sizes of the cache.
     *
     * @param influences  influences in the files.
     * @param positions   number of positions that have influences.
     * @param blockValues number of influences of a block. A block has at least one position.
     * @param maxValues   maximum number of influences held. At least one block is held.
     */
    InfluenceCache(final StagedDeformation.Influences influences, final long positions, final int blockValues,
                   final int maxValues) {
        this.influences = influences;
        this.positions = positions;
        final var perVertex = influences.influencesPerVertex();
        positionsPerBlock = Math.max(1, blockValues / perVertex);
        maxBlocks = Math.max(1, maxValues / (positionsPerBlock * perVertex));
    }

    /**
     * Copies the influences of a position.
     *
     * @param position position, which must have influences.
     * @param joints   destination of the joints.
     * @param weights  destination of the weights.
     * @param offset   first index of the destinations.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the files are too short.
     */
    void copy(final int position, final short[] joints, final float[] weights, final int offset)
            throws IOException, GeometryDataException {
        final var number = position / positionsPerBlock;
        if (number != lastNumber) {
            last = blockOf(number);
            lastNumber = number;
        }
        final var perVertex = influences.influencesPerVertex();
        final var from = position % positionsPerBlock * perVertex;
        System.arraycopy(last.joints(), from, joints, offset, perVertex);
        System.arraycopy(last.weights(), from, weights, offset, perVertex);
    }

    /**
     * Gets the number of blocks held.
     *
     * @return number of blocks.
     */
    int size() {
        return blocks.size();
    }

    /**
     * Gets a block, reading it if it is not held.
     *
     * @param number number of the block.
     * @return block.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the files are too short.
     */
    private Block blockOf(final int number) throws IOException, GeometryDataException {
        final var found = blocks.get(number);
        if (found != null) {
            return found;
        }
        if (blocks.size() >= maxBlocks) {
            final var eldest = blocks.keySet().iterator();
            eldest.next();
            eldest.remove();
        }
        final var perVertex = influences.influencesPerVertex();
        final var first = (long) number * positionsPerBlock;
        final var count = (int) Math.min(positionsPerBlock, positions - first) * perVertex;
        final var offset = first * perVertex;
        final var block = new Block(
                StagedGather.readShorts(influences.joints(), offset * Short.BYTES, count),
                influences.weights().readFloats(offset * Float.BYTES, count));
        blocks.put(number, block);
        return block;
    }

    /**
     * Influences of consecutive positions.
     *
     * @param joints  unsigned joints.
     * @param weights weights.
     */
    private record Block(short[] joints, float[] weights) {
    }
}
