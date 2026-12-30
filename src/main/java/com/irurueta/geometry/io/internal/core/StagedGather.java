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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.binary.BinaryV3Decoder;
import com.irurueta.geometry.io.internal.threemf.ThreeMFChunkBuilder;
import java.io.IOException;
import java.util.Arrays;

/**
 * Reads the elements of a staged array that a chunk needs, in ascending order of their position in the file, in
 * windows of bounded size. Faces refer to elements in any order, so reading them one by one would make a system call
 * for each one, and reading them from the start of the array would be quadratic. Shared by the builders of chunks
 * from staged data ({@link ThreeMFChunkBuilder} and {@link IndexedChunkBuilder}).
 */
public final class StagedGather {

    /**
     * Maximum number of bytes between two elements read in the same window.
     */
    private static final int MAX_WINDOW_GAP = 1024;

    /**
     * Mask of the index of the destination in a sorted key.
     */
    private static final long LOW_MASK = 0xffffffffL;

    /**
     * Number of values of a position.
     */
    private static final int XYZ = 3;

    /**
     * Constructor.
     */
    private StagedGather() {
    }

    /**
     * Copies into a target array the elements that some indices refer to.
     *
     * @param base              position in the file of the element 0, in bytes.
     * @param indices           index of the element for each destination, negative if there is none.
     * @param count             number of destinations to fill.
     * @param elementBytes      size of each element, in bytes.
     * @param valuesPerElement  number of values of each element.
     * @param reader            function that reads values from the file.
     * @param target            array that receives the values, of the type that the reader returns.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    public static void gather(final long base, final int[] indices, final int count, final int elementBytes,
                       final int valuesPerElement, final ArrayReader reader, final Object target)
            throws IOException, GeometryDataException {
        final var keys = new long[count];
        var total = 0;
        for (var i = 0; i < count; i++) {
            if (indices[i] >= 0) {
                keys[total++] = ((long) indices[i] << Integer.SIZE) | i;
            }
        }
        Arrays.sort(keys, 0, total);

        var from = 0;
        while (from < total) {
            final var first = keys[from] >>> Integer.SIZE;
            var last = first;
            var to = from + 1;
            while (to < total) {
                final var next = keys[to] >>> Integer.SIZE;
                if ((next - last - 1) * elementBytes > MAX_WINDOW_GAP
                        || (next - first + 1) * elementBytes > BinaryV3Decoder.BUFFER_SIZE) {
                    break;
                }
                last = next;
                to++;
            }
            final var window = reader.read(base + first * elementBytes, (int) (last - first + 1) * valuesPerElement);
            for (var k = from; k < to; k++) {
                final var source = (int) ((keys[k] >>> Integer.SIZE) - first) * valuesPerElement;
                System.arraycopy(window, source, target, (int) (keys[k] & LOW_MASK) * valuesPerElement,
                        valuesPerElement);
            }
            from = to;
        }
    }

    /**
     * Sets the coordinates of a chunk and its bounding box.
     *
     * @param chunk  chunk.
     * @param coords coordinates, 3 values for each vertex. The chunk keeps the array.
     */
    public static void setBounds(final DataChunk chunk, final float[] coords) {
        var minX = Float.POSITIVE_INFINITY;
        var minY = Float.POSITIVE_INFINITY;
        var minZ = Float.POSITIVE_INFINITY;
        var maxX = Float.NEGATIVE_INFINITY;
        var maxY = Float.NEGATIVE_INFINITY;
        var maxZ = Float.NEGATIVE_INFINITY;
        for (var i = 0; i < coords.length; i += XYZ) {
            minX = Math.min(minX, coords[i]);
            minY = Math.min(minY, coords[i + 1]);
            minZ = Math.min(minZ, coords[i + 2]);
            maxX = Math.max(maxX, coords[i]);
            maxY = Math.max(maxY, coords[i + 1]);
            maxZ = Math.max(maxZ, coords[i + 2]);
        }
        chunk.setVerticesCoordinatesData(coords);
        chunk.setMinX(minX);
        chunk.setMinY(minY);
        chunk.setMinZ(minZ);
        chunk.setMaxX(maxX);
        chunk.setMaxY(maxY);
        chunk.setMaxZ(maxZ);
    }

    /**
     * Reads unsigned shorts from a staging whose file access is open.
     *
     * @param staging staging.
     * @param offset  position of the first value, in bytes.
     * @param count   number of values.
     * @return the values, to be read as unsigned.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before the values.
     */
    static short[] readShorts(final ChunkStaging staging, final long offset, final int count)
            throws IOException, GeometryDataException {
        final var values = staging.readInts(offset, Short.BYTES, count);
        final var result = new short[count];
        for (var i = 0; i < count; i++) {
            result[i] = (short) values[i];
        }
        return result;
    }

    /**
     * Reads values of an array from a file.
     */
    @FunctionalInterface
    public interface ArrayReader {

        /**
         * Reads values.
         *
         * @param offset position of the first value, in bytes.
         * @param count  number of values.
         * @return array of values (floats, ints or shorts).
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the data cannot be read.
         */
        Object read(long offset, int count) throws IOException, GeometryDataException;
    }
}
