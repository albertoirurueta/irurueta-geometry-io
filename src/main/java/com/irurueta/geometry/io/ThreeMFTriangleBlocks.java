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

import com.irurueta.geometry.io.ThreeMFModel.ObjectKey;
import com.irurueta.geometry.io.ThreeMFStagedModel.TriangleGroup;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Distributes the triangles of a mesh by material while they are read, so that no pass over all the triangles is needed
 * for each material afterwards. Each material (a base material, or a group of colors, or of texture coordinates, or of
 * multiproperties, or none) has a block of triangles that is written to the staging when it is full. The positions of
 * the blocks of each material are kept, so the memory is that of the blocks (limited, and shared by all the materials
 * of the mesh) plus 12 bytes for each block.
 * <p>
 * A block grows, doubling, from {@link #INITIAL_TRIANGLES} triangles to {@link #MAX_BLOCK_TRIANGLES}. When the sum of
 * the blocks would exceed the limit, all of them are written and released, so with many materials the blocks are
 * small, but the memory never grows with the number of triangles. Instances are not thread safe.
 */
final class ThreeMFTriangleBlocks {

    /**
     * Number of integers of a triangle: 3 vertices and 3 properties.
     */
    static final int TRIANGLE_INTS = ThreeMFStagedModel.TRIANGLE_INTS;

    /**
     * Number of triangles that a block has when it is created.
     */
    static final int INITIAL_TRIANGLES = 8;

    /**
     * Maximum number of triangles of a block, which is written when it is full.
     */
    static final int MAX_BLOCK_TRIANGLES = 4096;

    /**
     * Maximum number of integers of a block.
     */
    private static final int MAX_BLOCK_INTS = MAX_BLOCK_TRIANGLES * TRIANGLE_INTS;

    /**
     * Number of blocks that the lists of positions have when they are created.
     */
    private static final int INITIAL_BLOCKS = 4;

    /**
     * Blocks by material, in order of appearance.
     */
    private final Map<GroupKey, Block> blocks = new LinkedHashMap<>();

    /**
     * Blocks that hold triangles in memory.
     */
    private final List<Block> active = new ArrayList<>();

    /**
     * Staging where the blocks are written.
     */
    private final ChunkStaging staging;

    /**
     * Limit of the sum of the sizes of the blocks in memory, in integers.
     */
    private final long maxBufferedInts;

    /**
     * Sum of the sizes of the blocks in memory, in integers.
     */
    private long buffered;

    /**
     * Constructor.
     *
     * @param staging         staging in which blocks are written; it must have been started.
     * @param maxBufferedInts limit of the memory of all the blocks, in integers of 4 bytes.
     * @throws IllegalArgumentException if the limit is not positive.
     */
    ThreeMFTriangleBlocks(final ChunkStaging staging, final long maxBufferedInts) {
        if (maxBufferedInts <= 0) {
            throw new IllegalArgumentException("the limit of memory must be positive");
        }
        this.staging = staging;
        this.maxBufferedInts = maxBufferedInts;
    }

    /**
     * Adds a triangle to the block of its material.
     *
     * @param property  key of the property resource that defines the material, or {@code null} if there is none.
     * @param baseIndex index of the base material, or {@link ThreeMFModel#NO_PROPERTY}.
     * @param triangle  the {@link #TRIANGLE_INTS} values of the triangle: 3 vertices and 3 properties.
     * @throws IOException if a block cannot be written.
     */
    void add(final ObjectKey property, final int baseIndex, final int[] triangle) throws IOException {
        final var key = new GroupKey(property, baseIndex);
        var block = blocks.get(key);
        if (block == null) {
            block = new Block();
            blocks.put(key, block);
        }
        prepare(block);
        System.arraycopy(triangle, 0, block.data, block.count * TRIANGLE_INTS, TRIANGLE_INTS);
        block.count++;
    }

    /**
     * Writes the pending triangles and returns the groups of the mesh. The instance can then be used for another mesh.
     *
     * @return groups, one for each material, in order of appearance.
     * @throws IOException if a block cannot be written.
     */
    List<TriangleGroup> finish() throws IOException {
        flushAll();
        final var result = new ArrayList<TriangleGroup>(blocks.size());
        for (final var entry : blocks.entrySet()) {
            final var block = entry.getValue();
            result.add(new TriangleGroup(entry.getKey().property(), entry.getKey().baseIndex(),
                    Arrays.copyOf(block.positions, block.blockCount), Arrays.copyOf(block.counts, block.blockCount)));
        }
        blocks.clear();
        return result;
    }

    /**
     * Makes room for a triangle in a block, writing blocks if needed.
     *
     * @param block block.
     * @throws IOException if a block cannot be written.
     */
    private void prepare(final Block block) throws IOException {
        final var oldLength = block.data == null ? 0 : block.data.length;
        if (oldLength > 0 && block.count * TRIANGLE_INTS < oldLength) {
            return;
        }
        if (oldLength == MAX_BLOCK_INTS) {
            flush(block);
            return;
        }
        var from = oldLength;
        var to = from == 0 ? INITIAL_TRIANGLES * TRIANGLE_INTS : Math.min(from * 2, MAX_BLOCK_INTS);
        if (buffered + to - from > maxBufferedInts && !active.isEmpty()) {
            flushAll();
            from = 0;
            to = INITIAL_TRIANGLES * TRIANGLE_INTS;
        }
        block.data = from == 0 ? new int[to] : Arrays.copyOf(block.data, to);
        buffered += to - from;
        if (!block.active) {
            block.active = true;
            active.add(block);
        }
    }

    /**
     * Writes the triangles of all the blocks and releases their memory.
     *
     * @throws IOException if a block cannot be written.
     */
    private void flushAll() throws IOException {
        for (final var block : active) {
            flush(block);
            block.data = null;
            block.active = false;
        }
        active.clear();
        buffered = 0;
    }

    /**
     * Writes the triangles of a block, keeping its memory.
     *
     * @param block block.
     * @throws IOException if the block cannot be written.
     */
    private void flush(final Block block) throws IOException {
        if (block.count == 0) {
            return;
        }
        if (block.blockCount == block.positions.length) {
            block.positions = Arrays.copyOf(block.positions, block.blockCount * 2);
            block.counts = Arrays.copyOf(block.counts, block.blockCount * 2);
        }
        block.positions[block.blockCount] = staging.position();
        block.counts[block.blockCount] = block.count;
        block.blockCount++;
        final var length = block.count * TRIANGLE_INTS;
        for (var i = 0; i < length; i++) {
            staging.putInt(block.data[i]);
        }
        block.count = 0;
    }

    /**
     * Material of a group of triangles.
     *
     * @param property  key of the property resource, or {@code null}.
     * @param baseIndex index of the base material, or {@link ThreeMFModel#NO_PROPERTY}.
     */
    private record GroupKey(ObjectKey property, int baseIndex) {
    }

    /**
     * Triangles of a material: the ones in memory, and the position of the ones already written.
     */
    private static final class Block {

        /**
         * Triangles in memory, or null if they have been released.
         */
        private int[] data;

        /**
         * Number of triangles in memory.
         */
        private int count;

        /**
         * Whether the block is in the list of active ones.
         */
        private boolean active;

        /**
         * Position of each written block, in bytes.
         */
        private long[] positions = new long[INITIAL_BLOCKS];

        /**
         * Number of triangles of each written block.
         */
        private int[] counts = new int[INITIAL_BLOCKS];

        /**
         * Number of blocks written.
         */
        private int blockCount;
    }
}
