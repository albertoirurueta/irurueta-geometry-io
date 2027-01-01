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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Visits in ascending order the values of several staged runs of integers, each of which is already ascending. Every run
 * has a tag, and equal values are visited from the lowest tag to the highest one and, inside a run, in its order.
 * <p>
 * Each value also has a payload: its position in its run, or the integer that follows it if the run is made of pairs.
 * <p>
 * Runs are read through windows that share a total size, and a heap merges them, so memory does not depend on the
 * number of values. The runs are added first, then {@link #start(int)} is called once. The file accesses of the
 * stagings must be open while the values are visited. Instances are not thread safe.
 */
final class USDAIndexMerge {

    /**
     * Largest number of values of a window.
     */
    private static final int MAX_WINDOW_SIZE = 4096;

    /**
     * Smallest number of values of a window.
     */
    private static final int MIN_WINDOW_SIZE = 16;

    /**
     * Runs that have been added and not started.
     */
    private final List<Run> added = new ArrayList<>();

    /**
     * Runs that have values left, the one with the lowest value first and, for equal values, the one with the lowest
     * tag.
     */
    private final PriorityQueue<Run> runs = new PriorityQueue<>(
            Comparator.<Run>comparingInt(run -> run.value).thenComparingInt(run -> run.tag));

    /**
     * Adds an ascending run of values. The payload of each one is its position in the run.
     *
     * @param staging staging that holds the run.
     * @param offset  position in bytes of the first value.
     * @param count   number of values. A run without values is ignored.
     * @param tag     tag of the run.
     */
    void add(final ChunkStaging staging, final long offset, final long count, final int tag) {
        if (count > 0) {
            added.add(new Run(staging, offset, count, tag, 1));
        }
    }

    /**
     * Adds a run of pairs of value and payload, ascending by value.
     *
     * @param staging staging that holds the run.
     * @param offset  position in bytes of the first value.
     * @param count   number of pairs. A run without pairs is ignored.
     * @param tag     tag of the run.
     */
    void addPairs(final ChunkStaging staging, final long offset, final long count, final int tag) {
        if (count > 0) {
            added.add(new Run(staging, offset, count, tag, 2));
        }
    }

    /**
     * Reads the first window of every run, after which the lowest value can be asked for.
     *
     * @param totalWindowSize number of values that the windows share.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a staging ends before the values.
     */
    void start(final int totalWindowSize) throws IOException, GeometryDataException {
        if (added.isEmpty()) {
            return;
        }
        final var windowSize = Math.clamp(totalWindowSize / added.size(), MIN_WINDOW_SIZE, MAX_WINDOW_SIZE);
        for (final var run : added) {
            run.windowSize = windowSize;
            run.advance();
            runs.add(run);
        }
        added.clear();
    }

    /**
     * Tells whether there is a current value.
     *
     * @return false if every value has been passed.
     */
    boolean hasValue() {
        return !runs.isEmpty();
    }

    /**
     * Gets the current value, which is the lowest one left. There must be one.
     *
     * @return the value.
     */
    int value() {
        return runs.element().value;
    }

    /**
     * Gets the tag of the run of the current value. There must be one.
     *
     * @return the tag.
     */
    int tag() {
        return runs.element().tag;
    }

    /**
     * Gets the payload of the current value. There must be one.
     *
     * @return the payload.
     */
    int payload() {
        return runs.element().payload;
    }

    /**
     * Passes the current value. There must be one.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a staging ends before the values.
     */
    void advance() throws IOException, GeometryDataException {
        final var run = runs.remove();
        if (run.advance()) {
            runs.add(run);
        }
    }

    /**
     * Forgets every run, so that there are no more values.
     */
    void clear() {
        added.clear();
        runs.clear();
    }

    /**
     * Ascending run of staged values, read through a window.
     */
    private static final class Run {

        /**
         * Staging that holds the run.
         */
        private final ChunkStaging staging;

        /**
         * Tag of the run.
         */
        private final int tag;

        /**
         * Number of integers of each value: 1, or 2 if a payload follows it.
         */
        private final int stride;

        /**
         * Position in bytes of the next value to be read into the window.
         */
        private long offset;

        /**
         * Number of values that have not been read into the window.
         */
        private long remaining;

        /**
         * Number of values that have been visited.
         */
        private long visited;

        /**
         * Number of values of a full window.
         */
        private int windowSize;

        /**
         * Integers of the window.
         */
        private int[] window = {};

        /**
         * Position in the window of the next integer.
         */
        private int next;

        /**
         * Current value.
         */
        private int value;

        /**
         * Payload of the current value.
         */
        private int payload;

        /**
         * Constructor.
         *
         * @param staging staging that holds the run.
         * @param offset  position in bytes of the first value.
         * @param count   number of values.
         * @param tag     tag of the run.
         * @param stride  number of integers of each value.
         */
        private Run(final ChunkStaging staging, final long offset, final long count, final int tag,
                    final int stride) {
            this.staging = staging;
            this.offset = offset;
            this.remaining = count;
            this.tag = tag;
            this.stride = stride;
        }

        /**
         * Moves to the next value of the run.
         *
         * @return false if there are no more values.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the staging ends before the values.
         */
        private boolean advance() throws IOException, GeometryDataException {
            if (next == window.length) {
                if (remaining == 0) {
                    return false;
                }
                final var n = (int) Math.min(windowSize, remaining);
                window = staging.readInts(offset, Integer.BYTES, n * stride);
                offset += (long) n * stride * Integer.BYTES;
                remaining -= n;
                next = 0;
            }
            value = window[next];
            payload = stride == 1 ? (int) visited : window[next + 1];
            next += stride;
            visited++;
            return true;
        }
    }
}
