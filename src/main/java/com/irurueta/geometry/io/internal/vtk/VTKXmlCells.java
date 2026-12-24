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
package com.irurueta.geometry.io.internal.vtk;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.MeshStager;
import java.io.IOException;
import java.util.Arrays;

/**
 * Cells of one section of a VTK XML {@code PolyData} piece ({@code Verts}, {@code Lines}, {@code Strips} or
 * {@code Polys}). A section has two arrays: the connectivity (the indices of the points of all the cells) and the
 * offsets (the end of each cell in the connectivity). The array that comes first is staged in a temporary file, and
 * when the second one arrives, its values are combined with the first as they are received, so memory does not
 * depend on the number of cells. Offsets are 64-bit, since they may exceed {@link Integer#MAX_VALUE} when there are
 * many cells, while the indices of the points are 32-bit. Each cell is given to a {@link MeshStager}: points, segments
 * of poly-lines, polygons and triangles of strips (with alternating winding).
 */
final class VTKXmlCells implements AutoCloseable {

    /**
     * Shift that gives the maximum number of corners of a cell.
     */
    private static final int CELL_SHIFT = 22;

    /**
     * Name of the offsets in messages.
     */
    private static final String OFFSETS_LABEL = "offsets";

    /**
     * End of the messages about the cells.
     */
    private static final String OF_THE_CELLS = " of the cells";

    /**
     * Maximum number of corners of a cell.
     */
    static final int MAX_CELL_CORNERS = 1 << CELL_SHIFT;

    /**
     * Size in bytes of an index.
     */
    private static final int INDEX_BYTES = Integer.BYTES;

    /**
     * Number of indices read at once from a staged array.
     */
    private static final int WINDOW = 8192;

    /**
     * Initial size of the array of the corners of a cell.
     */
    private static final int INITIAL_CELL = 16;

    /**
     * Key of the group of primitives.
     */
    private static final Integer KEY = 0;

    /**
     * Number of corners of a line.
     */
    private static final int LINE_CORNERS = 2;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Kind of the cells of the section.
     */
    private final Kind kind;

    /**
     * Receiver of the primitives.
     */
    private final MeshStager<Integer> stager;

    /**
     * Corners of the triangle of a strip.
     */
    private final int[] triangle = new int[TRIANGLE_CORNERS];

    /**
     * Corners of a line.
     */
    private final int[] line = new int[LINE_CORNERS];

    /**
     * Corners of a point.
     */
    private final int[] point = new int[1];

    /**
     * Staging of the array that came first.
     */
    private ChunkStaging held;

    /**
     * Which array is staged, or null if none arrived.
     */
    private Part heldPart;

    /**
     * Number of values of the staged array.
     */
    private long heldCount;

    /**
     * Corners of the cell being built.
     */
    private int[] cell = new int[INITIAL_CELL];

    /**
     * Number of cells with corners given to the stager.
     */
    private long cells;

    /**
     * True if the second array was completely read.
     */
    private boolean combined;

    /**
     * Constructor.
     *
     * @param kind   kind of the cells.
     * @param stager stager of the mesh.
     */
    VTKXmlCells(final Kind kind, final MeshStager<Integer> stager) {
        this.kind = kind;
        this.stager = stager;
    }

    /**
     * Deletes the temporary file.
     */
    @Override
    public void close() {
        if (held != null) {
            held.close();
            held = null;
        }
    }

    /**
     * Gets the number of cells that had corners.
     *
     * @return number of cells.
     */
    long getCells() {
        return cells;
    }

    /**
     * Gets the sink of the connectivity array.
     *
     * @return sink.
     * @throws IOException           if a temporary file cannot be created.
     * @throws GeometryDataException if the connectivity was already given, or the offsets are not valid.
     */
    VTKXmlDecoder.Sink connectivity() throws IOException, GeometryDataException {
        return sinkOf(Part.CONNECTIVITY);
    }

    /**
     * Gets the sink of the offsets array.
     *
     * @return sink.
     * @throws IOException           if a temporary file cannot be created.
     * @throws GeometryDataException if the offsets were already given, or the connectivity is not valid.
     */
    VTKXmlDecoder.Sink offsets() throws IOException, GeometryDataException {
        return sinkOf(Part.OFFSETS);
    }

    /**
     * Finishes the section.
     *
     * @throws GeometryDataException if one array was given without the other, unless it is empty.
     */
    void finish() throws GeometryDataException {
        if (heldPart != null && !combined && heldCount > 0) {
            throw new GeometryDataException("the cells have " + (heldPart == Part.CONNECTIVITY ? "connectivity but no "
                    + OFFSETS_LABEL : OFFSETS_LABEL + " but no connectivity"));
        }
        close();
    }

    /**
     * Creates the sink of an array.
     *
     * @param part array.
     * @return sink.
     * @throws IOException           if a temporary file cannot be created.
     * @throws GeometryDataException if the array was already given, or the staged array is not valid.
     */
    private VTKXmlDecoder.Sink sinkOf(final Part part) throws IOException, GeometryDataException {
        if (heldPart == part || combined) {
            throw new GeometryDataException("duplicated " + part.label + OF_THE_CELLS);
        }
        if (heldPart == null) {
            held = new ChunkStaging();
            held.begin();
            return new Staging(part);
        }
        held.openFileAccess();
        return part == Part.OFFSETS ? new LiveOffsets() : new LiveConnectivity();
    }

    /**
     * Converts a value to an offset.
     *
     * @param value value.
     * @return the offset.
     * @throws GeometryDataException if the value is not an integer from 0 to the maximum of a {@code long}.
     */
    private static long toOffset(final double value) throws GeometryDataException {
        if (!(value >= 0 && value < Long.MAX_VALUE) || value != Math.rint(value)) {
            throw new GeometryDataException("invalid offset of a cell: " + value);
        }
        return (long) value;
    }

    /**
     * Converts a value to an index.
     *
     * @param value value.
     * @return the index.
     * @throws GeometryDataException if the value is not an integer from 0 to the maximum of an {@code int}.
     */
    private static int toIndex(final double value) throws GeometryDataException {
        if (!(value >= 0 && value <= Integer.MAX_VALUE) || value != Math.rint(value)) {
            throw new GeometryDataException("invalid index of a cell: " + value);
        }
        return (int) value;
    }

    /**
     * Gives the cell that was built to the stager.
     *
     * @param n number of corners in {@link #cell}.
     * @throws IOException if an I/O error occurs.
     */
    private void emit(final int n) throws IOException {
        if (n == 0) {
            return;
        }
        cells++;
        switch (kind) {
            case VERTS -> {
                for (var i = 0; i < n; i++) {
                    point[0] = cell[i];
                    stager.addPoint(KEY, point);
                }
            }
            case LINES -> {
                for (var i = 0; i + 1 < n; i++) {
                    line[0] = cell[i];
                    line[1] = cell[i + 1];
                    stager.addLine(KEY, line);
                }
            }
            case STRIPS -> {
                for (var i = 0; i + 2 < n; i++) {
                    final var odd = (i & 1) == 1;
                    triangle[0] = cell[odd ? i + 1 : i];
                    triangle[1] = cell[odd ? i : i + 1];
                    triangle[2] = cell[i + 2];
                    stager.addPolygon(KEY, triangle, TRIANGLE_CORNERS);
                }
            }
            default -> {
                if (n == 1) {
                    point[0] = cell[0];
                    stager.addPoint(KEY, point);
                } else if (n == LINE_CORNERS) {
                    line[0] = cell[0];
                    line[1] = cell[1];
                    stager.addLine(KEY, line);
                } else {
                    stager.addPolygon(KEY, cell, n);
                }
            }
        }
    }

    /**
     * Creates the exception of a cell that is too large.
     *
     * @return the exception.
     */
    private static GeometryDataException tooLarge() {
        return new GeometryDataException("a cell has more than " + MAX_CELL_CORNERS + " corners");
    }

    /**
     * Makes room for one more corner of the cell being built.
     *
     * @param n number of corners already in the cell.
     * @throws GeometryDataException if the cell would be too large.
     */
    private void reserveCorner(final int n) throws GeometryDataException {
        if (n >= MAX_CELL_CORNERS) {
            throw tooLarge();
        }
        if (n == cell.length) {
            cell = Arrays.copyOf(cell, (int) Math.min(MAX_CELL_CORNERS, 2L * cell.length));
        }
    }

    /**
     * Kinds of cells.
     */
    enum Kind {
        /**
         * Each corner is a point.
         */
        VERTS,
        /**
         * Poly-lines.
         */
        LINES,
        /**
         * Triangle strips.
         */
        STRIPS,
        /**
         * Polygons (one corner is a point and two a line).
         */
        POLYS
    }

    /**
     * Arrays of a section.
     */
    private enum Part {
        /**
         * Indices of the points.
         */
        CONNECTIVITY("connectivity"),
        /**
         * End of each cell.
         */
        OFFSETS(OFFSETS_LABEL);

        /**
         * Name for messages.
         */
        private final String label;

        /**
         * Constructor.
         *
         * @param label name for messages.
         */
        Part(final String label) {
            this.label = label;
        }
    }

    /**
     * Sink of the array that comes first.
     */
    private final class Staging implements VTKXmlDecoder.Sink {

        /**
         * Array being staged.
         */
        private final Part part;

        /**
         * Constructor.
         *
         * @param part array being staged.
         */
        Staging(final Part part) {
            this.part = part;
        }

        @Override
        public void value(final double value) throws IOException, GeometryDataException {
            if (part == Part.OFFSETS) {
                VTKLegacyParser.putOffset(held, toOffset(value));
            } else {
                held.putInt(toIndex(value));
            }
            heldCount++;
        }

        @Override
        public void end() throws IOException {
            held.end();
            heldPart = part;
        }
    }

    /**
     * Reads the staged connectivity in windows.
     */
    private final class Cursor {

        /**
         * Number of values read from the file.
         */
        private long fetched;

        /**
         * Current window.
         */
        private int[] window = new int[0];

        /**
         * Position in the window.
         */
        private int position;

        /**
         * Gets the next value.
         *
         * @return value.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends early.
         */
        int next() throws IOException, GeometryDataException {
            if (position == window.length) {
                final var n = (int) Math.min(WINDOW, heldCount - fetched);
                window = held.readInts(fetched * INDEX_BYTES, INDEX_BYTES, n);
                fetched += n;
                position = 0;
            }
            return window[position++];
        }
    }

    /**
     * Reads the staged offsets in windows.
     */
    private final class OffsetCursor {

        /**
         * Number of values read from the file.
         */
        private long fetched;

        /**
         * Current window.
         */
        private long[] window = new long[0];

        /**
         * Position in the window.
         */
        private int position;

        /**
         * Indicates whether there are more values.
         *
         * @return true if there are more values.
         */
        boolean hasNext() {
            return position < window.length || fetched < heldCount;
        }

        /**
         * Gets the next value.
         *
         * @return value.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends early.
         */
        long next() throws IOException, GeometryDataException {
            if (position == window.length) {
                final var n = (int) Math.min(WINDOW, heldCount - fetched);
                window = VTKLegacyParser.readOffsets(held, fetched, n);
                fetched += n;
                position = 0;
            }
            return window[position++];
        }
    }

    /**
     * Offsets that arrive after the connectivity, which is read from its staging.
     */
    private final class LiveOffsets implements VTKXmlDecoder.Sink {

        /**
         * Reader of the connectivity.
         */
        private final Cursor cursor = new Cursor();

        /**
         * Previous offset.
         */
        private long previous;

        @Override
        public void value(final double value) throws IOException, GeometryDataException {
            final var offset = toOffset(value);
            if (offset < previous || offset > heldCount) {
                throw new GeometryDataException("invalid offset " + offset + OF_THE_CELLS);
            }
            if (offset - previous > MAX_CELL_CORNERS) {
                throw tooLarge();
            }
            final var n = (int) (offset - previous);
            if (n > cell.length) {
                cell = new int[n];
            }
            for (var i = 0; i < n; i++) {
                cell[i] = cursor.next();
            }
            previous = offset;
            emit(n);
        }

        @Override
        public void end() throws GeometryDataException {
            if (previous != heldCount) {
                throw new GeometryDataException("the offsets of the cells end at " + previous
                        + " but the connectivity has "
                        + heldCount + " indices");
            }
            combined = true;
        }
    }

    /**
     * Connectivity that arrives after the offsets, which are read from their staging.
     */
    private final class LiveConnectivity implements VTKXmlDecoder.Sink {

        /**
         * Reader of the offsets.
         */
        private final OffsetCursor cursor = new OffsetCursor();

        /**
         * Number of indices received.
         */
        private long fed;

        /**
         * Number of corners of the cell being built.
         */
        private int length;

        /**
         * End of the cell being built.
         */
        private long nextOffset;

        /**
         * Previous offset.
         */
        private long previous;

        /**
         * True if there are no more offsets.
         */
        private boolean exhausted;

        /**
         * Constructor.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the offsets are not valid.
         */
        LiveConnectivity() throws IOException, GeometryDataException {
            advance();
            drain();
        }

        @Override
        public void value(final double value) throws IOException, GeometryDataException {
            if (exhausted) {
                throw new GeometryDataException("the connectivity of the cells is longer than their offsets");
            }
            reserveCorner(length);
            cell[length++] = toIndex(value);
            fed++;
            drain();
        }

        @Override
        public void end() throws GeometryDataException {
            if (!exhausted) {
                throw new GeometryDataException("the offsets of the cells are beyond their connectivity");
            }
            combined = true;
        }

        /**
         * Reads the next offset.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if offsets decrease.
         */
        private void advance() throws IOException, GeometryDataException {
            if (cursor.hasNext()) {
                nextOffset = cursor.next();
                if (nextOffset < previous) {
                    throw new GeometryDataException("the offsets of the cells decrease");
                }
                previous = nextOffset;
            } else {
                exhausted = true;
            }
        }

        /**
         * Emits the cells that end at the indices received.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if offsets decrease.
         */
        private void drain() throws IOException, GeometryDataException {
            while (!exhausted && nextOffset == fed) {
                emit(length);
                length = 0;
                advance();
            }
        }
    }
}
