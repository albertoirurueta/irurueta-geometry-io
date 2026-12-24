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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import java.io.IOException;

/**
 * Converts the indices of a glTF primitive into the indices of a list of points, lines or triangles, which are the
 * ones that {@link DataChunk} holds: triangle strips, triangle fans, line strips and line loops become independent
 * triangles and lines, keeping the winding of the specification (the triangles of a strip alternate their first two
 * vertices).
 * <p>
 * Indices are read and emitted one by one, from a source that reads them by blocks and to a sink that stores them in an
 * array or in a staging file, so the same code serves primitives that fit in the heap and the ones that do not, and the
 * only values kept are the ones that the next primitive needs (at most 3). The indices of a primitive that has none
 * are the numbers of its vertices.
 */
final class GLTFIndexExpander {

    /**
     * Start of the message of a mode that is not valid.
     */
    private static final String INVALID_MODE = "Invalid primitive mode ";

    /**
     * Message of an index that is read past the end of the source.
     */
    private static final String OUT_OF_RANGE = "Index out of range";

    /**
     * Number of indices read at once.
     */
    private static final int BLOCK_SIZE = 8192;

    /**
     * Number of indices of a line.
     */
    private static final int LINE_SIZE = 2;

    /**
     * Number of indices of a triangle.
     */
    private static final int TRIANGLE_SIZE = 3;

    /**
     * Not instantiable.
     */
    private GLTFIndexExpander() {
    }

    /**
     * Gets the type of the primitives that a glTF mode becomes.
     *
     * @param mode one of the {@code MODE_*} constants of {@link GLTFFormat}.
     * @return points, lines or triangles.
     * @throws GeometryDataException if the mode is not valid.
     */
    static PrimitiveType typeOf(final int mode) throws GeometryDataException {
        return switch (mode) {
            case GLTFFormat.MODE_POINTS -> PrimitiveType.POINTS;
            case GLTFFormat.MODE_LINES, GLTFFormat.MODE_LINE_LOOP, GLTFFormat.MODE_LINE_STRIP -> PrimitiveType.LINES;
            case GLTFFormat.MODE_TRIANGLES, GLTFFormat.MODE_TRIANGLE_STRIP, GLTFFormat.MODE_TRIANGLE_FAN ->
                    PrimitiveType.TRIANGLES;
            default -> throw new GeometryDataException(INVALID_MODE + mode);
        };
    }

    /**
     * Indicates whether the indices of a mode are the ones of the source, so that a primitive without indices does not
     * need them.
     *
     * @param mode one of the {@code MODE_*} constants of {@link GLTFFormat}.
     * @return true for points, lines and triangles.
     */
    static boolean isPlain(final int mode) {
        return mode == GLTFFormat.MODE_POINTS || mode == GLTFFormat.MODE_LINES || mode == GLTFFormat.MODE_TRIANGLES;
    }

    /**
     * Gets the number of indices after the conversion, checking that the source has enough of them.
     *
     * @param mode one of the {@code MODE_*} constants of {@link GLTFFormat}.
     * @param n    number of indices (or of vertices, if the primitive has no indices) of the primitive.
     * @return number of indices of the points, lines or triangles.
     * @throws GeometryDataException if the number is not valid for the mode, or the result is too large.
     */
    static long expandedCount(final int mode, final long n) throws GeometryDataException {
        try {
            return switch (mode) {
                case GLTFFormat.MODE_POINTS -> n;
                case GLTFFormat.MODE_LINES -> requireMultiple(n, LINE_SIZE, "lines");
                case GLTFFormat.MODE_TRIANGLES -> requireMultiple(n, TRIANGLE_SIZE, "triangles");
                case GLTFFormat.MODE_LINE_STRIP -> Math.multiplyExact(requireAtLeast(n, LINE_SIZE) - 1, LINE_SIZE);
                case GLTFFormat.MODE_LINE_LOOP -> Math.multiplyExact(requireAtLeast(n, LINE_SIZE), LINE_SIZE);
                case GLTFFormat.MODE_TRIANGLE_STRIP, GLTFFormat.MODE_TRIANGLE_FAN ->
                        Math.multiplyExact(requireAtLeast(n, TRIANGLE_SIZE) - 2, TRIANGLE_SIZE);
                default -> throw new GeometryDataException(INVALID_MODE + mode);
            };
        } catch (final ArithmeticException e) {
            throw new GeometryDataException("Too many indices", e);
        }
    }

    /**
     * Creates the source of the indices of a primitive.
     *
     * @param indices     accessor of the indices, or null if the primitive has none.
     * @param n           number of indices, or of vertices if there are no indices.
     * @param vertexCount number of vertices, which every index must be below.
     * @return source of the indices.
     */
    static IndexSource source(final GLTFAccessorReader indices, final long n, final long vertexCount) {
        return indices == null ? new SequenceSource(n) : new AccessorSource(indices, vertexCount);
    }

    /**
     * Converts the indices of a primitive.
     *
     * @param mode   one of the {@code MODE_*} constants of {@link GLTFFormat}. The number of indices must have been
     *               checked with {@link #expandedCount(int, long)}.
     * @param n      number of indices of the source.
     * @param source source of the indices.
     * @param sink   receives the indices of the points, lines or triangles.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    static void expand(final int mode, final long n, final IndexSource source, final IndexSink sink)
            throws IOException, GeometryDataException {
        switch (mode) {
            case GLTFFormat.MODE_LINE_STRIP -> lineStrip(n, source, sink, false);
            case GLTFFormat.MODE_LINE_LOOP -> lineStrip(n, source, sink, true);
            case GLTFFormat.MODE_TRIANGLE_STRIP -> triangleStrip(n, source, sink);
            case GLTFFormat.MODE_TRIANGLE_FAN -> triangleFan(n, source, sink);
            default -> {
                for (var i = 0L; i < n; i++) {
                    sink.accept(source.next());
                }
            }
        }
    }

    /**
     * Converts a line strip or a line loop.
     *
     * @param n      number of indices of the source.
     * @param source source of the indices.
     * @param sink   receives the indices of the lines.
     * @param loop   true to close the strip with a line from the last vertex to the first.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    private static void lineStrip(final long n, final IndexSource source, final IndexSink sink, final boolean loop)
            throws IOException, GeometryDataException {
        final var first = source.next();
        var previous = first;
        for (var i = 1L; i < n; i++) {
            final var current = source.next();
            sink.accept(previous);
            sink.accept(current);
            previous = current;
        }
        if (loop) {
            sink.accept(previous);
            sink.accept(first);
        }
    }

    /**
     * Converts a triangle strip.
     *
     * @param n      number of indices of the source.
     * @param source source of the indices.
     * @param sink   receives the indices of the triangles.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    private static void triangleStrip(final long n, final IndexSource source, final IndexSink sink)
            throws IOException, GeometryDataException {
        var a = source.next();
        var b = source.next();
        for (var i = 2L; i < n; i++) {
            final var c = source.next();
            // odd triangles swap their first two vertices to keep the winding
            sink.accept((i & 1) == 0 ? a : b);
            sink.accept((i & 1) == 0 ? b : a);
            sink.accept(c);
            a = b;
            b = c;
        }
    }

    /**
     * Converts a triangle fan.
     *
     * @param n      number of indices of the source.
     * @param source source of the indices.
     * @param sink   receives the indices of the triangles.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    private static void triangleFan(final long n, final IndexSource source, final IndexSink sink)
            throws IOException, GeometryDataException {
        final var first = source.next();
        var b = source.next();
        for (var i = 2L; i < n; i++) {
            final var c = source.next();
            sink.accept(first);
            sink.accept(b);
            sink.accept(c);
            b = c;
        }
    }

    /**
     * Checks that a number is a multiple of a size.
     *
     * @param n    number to be checked.
     * @param size size of each primitive.
     * @param name name of the primitives for the message.
     * @return the number.
     * @throws GeometryDataException if it is not a multiple.
     */
    private static long requireMultiple(final long n, final int size, final String name) throws GeometryDataException {
        if (n % size != 0) {
            throw new GeometryDataException("The number of indices of the " + name + " is not a multiple of " + size);
        }
        return n;
    }

    /**
     * Checks that a number is at least a minimum.
     *
     * @param n       number to be checked.
     * @param minimum minimum accepted.
     * @return the number.
     * @throws GeometryDataException if it is lower.
     */
    private static long requireAtLeast(final long n, final int minimum) throws GeometryDataException {
        if (n < minimum) {
            throw new GeometryDataException("A strip, fan or loop needs at least " + minimum + " indices");
        }
        return n;
    }

    /**
     * Reads the indices of a primitive one by one.
     */
    @FunctionalInterface
    interface IndexSource {

        /**
         * Gets the next index.
         *
         * @return index, which is a valid vertex.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the index is out of range or the data cannot be read.
         */
        int next() throws IOException, GeometryDataException;
    }

    /**
     * Receives indices.
     */
    @FunctionalInterface
    interface IndexSink {

        /**
         * Receives an index.
         *
         * @param index index.
         * @throws IOException if an I/O error occurs.
         */
        void accept(int index) throws IOException;
    }

    /**
     * Source of the numbers 0, 1, 2... for primitives without indices.
     */
    private static final class SequenceSource implements IndexSource {

        /**
         * Number of values.
         */
        private final long count;

        /**
         * Next value.
         */
        private long next;

        /**
         * Constructor.
         *
         * @param count number of values.
         */
        SequenceSource(final long count) {
            this.count = count;
        }

        /**
         * Gets the next number.
         *
         * @return number.
         * @throws GeometryDataException if there are no more numbers or it does not fit in an int.
         */
        @Override
        public int next() throws GeometryDataException {
            if (next >= count || next > Integer.MAX_VALUE) {
                throw new GeometryDataException(OUT_OF_RANGE);
            }
            return (int) next++;
        }
    }

    /**
     * Source that reads the indices of an accessor by blocks, and checks them.
     */
    private static final class AccessorSource implements IndexSource {

        /**
         * Accessor of the indices.
         */
        private final GLTFAccessorReader accessor;

        /**
         * Number of vertices.
         */
        private final long vertexCount;

        /**
         * Block of indices.
         */
        private final int[] block = new int[BLOCK_SIZE];

        /**
         * Position of the accessor of the first index of the block.
         */
        private long blockStart;

        /**
         * Number of indices of the block.
         */
        private int blockLength;

        /**
         * Position in the block of the next index.
         */
        private int blockPosition;

        /**
         * Constructor.
         *
         * @param accessor    accessor of the indices.
         * @param vertexCount number of vertices.
         */
        AccessorSource(final GLTFAccessorReader accessor, final long vertexCount) {
            this.accessor = accessor;
            this.vertexCount = vertexCount;
        }

        /**
         * Gets the next index.
         *
         * @return index.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if there are no more indices or the index is not a vertex.
         */
        @Override
        public int next() throws IOException, GeometryDataException {
            if (blockPosition >= blockLength) {
                blockStart += blockLength;
                blockLength = (int) Math.min(BLOCK_SIZE, accessor.getCount() - blockStart);
                if (blockLength <= 0) {
                    throw new GeometryDataException(OUT_OF_RANGE);
                }
                accessor.readInts(blockStart, blockLength, block, 0);
                blockPosition = 0;
            }
            final var index = block[blockPosition++];
            if (index < 0 || index >= vertexCount) {
                throw new GeometryDataException("The index " + index + " is not a vertex: there are " + vertexCount);
            }
            return index;
        }
    }
}
