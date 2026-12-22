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

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Distributes the triangles of a mesh by key (for example a material) while they are read, so that no pass over all
 * the triangles is needed for each key afterwards. Each triangle is a fixed number of integers (the indices of its
 * corners and any other value that the user needs), and each key has a block of triangles that is written to the
 * staging when it is full. The positions of
 * the blocks of each key are kept, so the memory is that of the blocks (limited, and shared by all the keys
 * of the mesh) plus 12 bytes for each block.
 * <p>
 * A block grows, doubling, from {@link #INITIAL_TRIANGLES} triangles to {@link #MAX_BLOCK_TRIANGLES}. When the sum of
 * the blocks would exceed the limit, all of them are written and released, so with many keys the blocks are
 * small, but the memory never grows with the number of triangles. Instances are not thread safe.
 *
 * @param <K> type of the keys.
 */
public final class TriangleBlocks<K> {

    /**
     * Maximum number of triangles of a block, which is written when it is full.
     */
    public static final int MAX_BLOCK_TRIANGLES = 4096;

    /**
     * Number of triangles that a block has when it is created.
     */
    static final int INITIAL_TRIANGLES = 8;

    /**
     * Number of blocks that the lists of positions have when they are created.
     */
    private static final int INITIAL_BLOCKS = 4;

    /**
     * Blocks by key, in order of appearance.
     */
    private final Map<K, Block> blocks = new LinkedHashMap<>();

    /**
     * Blocks that hold triangles in memory.
     */
    private final List<Block> active = new ArrayList<>();

    /**
     * Staging where the blocks are written.
     */
    private final ChunkStaging staging;

    /**
     * Number of integers of each triangle.
     */
    private final int triangleInts;

    /**
     * Maximum number of integers of a block.
     */
    private final int maxBlockInts;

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
     * @param triangleInts    number of integers of each triangle.
     * @param maxBufferedInts limit of the memory of all the blocks, in integers of 4 bytes.
     * @throws IllegalArgumentException if the limit or the number of integers of a triangle is not positive.
     */
    public TriangleBlocks(final ChunkStaging staging, final int triangleInts, final long maxBufferedInts) {
        if (maxBufferedInts <= 0) {
            throw new IllegalArgumentException("the limit of memory must be positive");
        }
        if (triangleInts <= 0) {
            throw new IllegalArgumentException("the number of integers of a triangle must be positive");
        }
        this.triangleInts = triangleInts;
        maxBlockInts = MAX_BLOCK_TRIANGLES * triangleInts;
        this.staging = staging;
        this.maxBufferedInts = maxBufferedInts;
    }

    /**
     * Adds a triangle to the block of its key.
     *
     * @param key      key of the group of the triangle. It must implement {@code equals} and {@code hashCode}.
     * @param triangle the integers of the triangle; only the first ones, as many as the constructor said, are used.
     * @throws IOException if a block cannot be written.
     */
    public void add(final K key, final int[] triangle) throws IOException {
        var block = blocks.get(key);
        if (block == null) {
            block = new Block();
            blocks.put(key, block);
        }
        prepare(block);
        System.arraycopy(triangle, 0, block.data, block.count * triangleInts, triangleInts);
        block.count++;
    }

    /**
     * Writes the pending triangles and returns the groups of the mesh. The instance can then be used for another mesh.
     *
     * @return groups, one for each key, in order of appearance.
     * @throws IOException if a block cannot be written.
     */
    public List<Group<K>> finish() throws IOException {
        flushAll();
        final var result = new ArrayList<Group<K>>(blocks.size());
        for (final var entry : blocks.entrySet()) {
            final var block = entry.getValue();
            result.add(new Group<>(entry.getKey(), Arrays.copyOf(block.positions, block.blockCount),
                    Arrays.copyOf(block.counts, block.blockCount)));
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
        if (oldLength > 0 && block.count * triangleInts < oldLength) {
            return;
        }
        if (oldLength == maxBlockInts) {
            flush(block);
            return;
        }
        var from = oldLength;
        var to = from == 0 ? INITIAL_TRIANGLES * triangleInts : Math.min(from * 2, maxBlockInts);
        if (buffered + to - from > maxBufferedInts && !active.isEmpty()) {
            flushAll();
            from = 0;
            to = INITIAL_TRIANGLES * triangleInts;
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
        final var length = block.count * triangleInts;
        for (var i = 0; i < length; i++) {
            staging.putInt(block.data[i]);
        }
        block.count = 0;
    }

    /**
     * Blocks of the triangles of a key, in the staging.
     *
     * @param key       key of the group.
     * @param positions position of each written block in the staging, in bytes.
     * @param counts    number of triangles of each block.
     * @param <K>       type of the key.
     */
    public record Group<K>(K key, long[] positions, int[] counts) {
    }

    /**
     * Triangles of a key: the ones in memory, and the position of the ones already written.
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
