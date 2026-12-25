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

import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.DecimalParser;
import com.irurueta.geometry.io.internal.core.TextBuffer;
import com.irurueta.geometry.io.internal.xyz.XYZLayout;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;

/**
 * Reads point clouds stored as text tables (XYZ, PTS, ASC or TXT files): one point per line, with the coordinates
 * and optionally normals, colours, intensity and other scalar attributes in columns.
 * <p>
 * Columns and separators are detected from the first {@link XYZLayout#MAX_SAMPLE_LINES} data lines unless they are
 * set with {@link #setColumns(XYZColumn...)} and {@link #setSeparators(String)}. Lines that start with {@code #} or
 * {@code //}, empty lines, the point count line of PTS files and a line of column names are skipped. Points whose
 * coordinates are not finite are skipped.
 * <p>
 * Chunks have {@link PrimitiveType#POINTS}, no indices and at most {@link #getMaxVerticesInChunk()} points.
 * Colours are 0 to 255 (or 0 to 1 when {@link #setUnitColors(boolean)} is set). The intensity and any other column
 * are float {@link VertexAttribute}s with one component. Lines are read in a stream, so memory does not depend on
 * the size of the file. Tokens are parsed directly, without regular expressions, and once the first point has been
 * read, the lines that are ASCII are parsed from their bytes, without creating objects for each one.
 */
public class XYZReader extends PointCloudReader {

    /**
     * Default value of whether colours are values from 0 to 1 instead of 0 to 255.
     */
    public static final boolean DEFAULT_UNIT_COLORS = false;

    /**
     * Default value of whether extra attributes (intensity and other scalar columns) are read.
     */
    public static final boolean DEFAULT_EXTRA_ATTRIBUTES_ENABLED = true;

    /**
     * Minimum fraction of the file that must be read between two progress notifications.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Start of the error messages that refer to a line.
     */
    private static final String LINE = "Line ";

    /**
     * Maximum number of lines examined to detect the layout or to validate a file, comments included.
     */
    private static final int MAX_SCANNED_LINES = 4096;

    /**
     * Number of bytes read from the start of a file to check that it is text.
     */
    private static final int PROBE_SIZE = 65536;

    /**
     * Maximum length of a line within the bytes that are probed.
     */
    private static final int MAX_PROBED_LINE_LENGTH = 4096;

    /**
     * Number of lines read between two checks of the progress.
     */
    private static final int PROGRESS_LINES = 1024;

    /**
     * Minimum number of columns of a point (x, y and z).
     */
    private static final int MIN_COLUMNS = 3;

    /**
     * Number of colour components.
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Number of coordinates of a point or normal.
     */
    private static final int COORDS = 3;

    /**
     * Maximum colour value.
     */
    private static final double MAX_COLOR = 255.0;

    /**
     * Last ASCII code.
     */
    private static final int MAX_ASCII = 127;

    /**
     * Columns set by the user, or null when they are detected.
     */
    private XYZColumn[] columns;

    /**
     * Separators set by the user, or null when they are detected.
     */
    private String separators;

    /**
     * Indicates whether colours are values from 0 to 1.
     */
    private boolean unitColors = DEFAULT_UNIT_COLORS;

    /**
     * Indicates whether extra attributes are read.
     */
    private boolean extraAttributesEnabled = DEFAULT_EXTRA_ATTRIBUTES_ENABLED;

    /**
     * Constructor.
     */
    public XYZReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if the maximum number of vertices in a chunk is lower than 1.
     */
    public XYZReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public XYZReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if the maximum number of vertices in a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public XYZReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of reading progress and when reading starts or finishes.
     */
    public XYZReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of reading progress and when reading starts or finishes.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if the maximum number of vertices in a chunk is lower than 1.
     */
    public XYZReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress and when reading starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public XYZReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to be notified of reading progress and when reading starts or finishes.
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if the maximum number of vertices in a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public XYZReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Gets the columns set for the files, in the order of the file.
     *
     * @return a copy of the columns, or null when they are detected from the file.
     */
    public XYZColumn[] getColumns() {
        return columns != null ? columns.clone() : null;
    }

    /**
     * Sets the columns of the files, in the order of the file, so that they are not detected.
     * {@link XYZColumn#SKIP} ignores a column. X, Y and Z are required, and normals and colours must be complete
     * groups. Extra columns of a line are ignored.
     *
     * @param columns columns of the file, or null to detect them.
     * @throws LockedException          if this reader is locked.
     * @throws IllegalArgumentException if the columns are not valid.
     */
    public void setColumns(final XYZColumn... columns) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (columns == null) {
            this.columns = null;
        } else {
            // validates the columns
            XYZLayout.of(columns);
            this.columns = columns.clone();
        }
    }

    /**
     * Gets the characters that separate the values of a line.
     *
     * @return the separators, or null when any run of spaces, tabs, commas or semicolons separates values.
     */
    public String getSeparators() {
        return separators;
    }

    /**
     * Sets the characters that separate the values of a line. Consecutive separators count as one.
     *
     * @param separators separators (ASCII only), or null to use spaces, tabs, commas and semicolons.
     * @throws LockedException          if this reader is locked.
     * @throws IllegalArgumentException if the separators are empty or not ASCII.
     */
    public void setSeparators(final String separators) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        XYZLayout.checkSeparators(separators);
        this.separators = separators;
    }

    /**
     * Indicates whether colours are values from 0 to 1 instead of 0 to 255.
     *
     * @return true when colours are from 0 to 1.
     */
    public boolean isUnitColors() {
        return unitColors;
    }

    /**
     * Sets whether colours are values from 0 to 1 instead of 0 to 255.
     *
     * @param unitColors true when colours are from 0 to 1.
     * @throws LockedException if this reader is locked.
     */
    public void setUnitColors(final boolean unitColors) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.unitColors = unitColors;
    }

    /**
     * Indicates whether the intensity and the other scalar columns are read as attributes.
     *
     * @return true when extra attributes are read.
     */
    public boolean isExtraAttributesEnabled() {
        return extraAttributesEnabled;
    }

    /**
     * Sets whether the intensity and the other scalar columns are read as attributes.
     *
     * @param extraAttributesEnabled true to read extra attributes.
     * @throws LockedException if this reader is locked.
     */
    public void setExtraAttributesEnabled(final boolean extraAttributesEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.extraAttributesEnabled = extraAttributesEnabled;
    }

    /**
     * Indicates whether this reader is ready, which is true once a file has been provided.
     *
     * @return true if ready to read.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the format supported by this class, which is {@link GeometryFormat#XYZ}.
     *
     * @return the format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.XYZ;
    }

    /**
     * Determines whether the file is a table of numbers: its first {@link XYZLayout#MAX_SAMPLE_LINES} data lines (at
     * least one) are numbers with the same number of columns, which is at least 3. Comments, empty lines, the point
     * count of PTS files and a line of names are skipped. The file access is left at the start of the file.
     *
     * @return true if the file is valid.
     * @throws LockedException if this instance is locked.
     * @throws IOException     if an I/O error occurs or no file has been set.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            fileAccess.seek(0);
            return hasNumericTable();
        } finally {
            fileAccess.seek(0);
        }
    }

    /**
     * Starts the reading process. The layout is detected from the first data lines unless columns are set.
     *
     * @return an iterator to read the file in chunks.
     * @throws LockedException       if this instance is locked.
     * @throws NotReadyException     if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file has no points or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        // do not leave this reader locked if file cannot be read
        final var iterator = readReleasingLockOnFailure(() -> new XYZReaderIterator(this));
        iterator.setListener(createRestartingIteratorListener());
        return iterator;
    }

    /**
     * Checks that the first data lines are numbers with the same number of columns.
     *
     * @return true if they are.
     * @throws IOException if an I/O error occurs.
     */
    private boolean hasNumericTable() throws IOException {
        if (!startsWithShortTextLines()) {
            return false;
        }
        fileAccess.seek(0);
        var dataLines = 0;
        var columnCount = 0;
        var scanned = 0;
        String line;
        while (dataLines < XYZLayout.MAX_SAMPLE_LINES && scanned < MAX_SCANNED_LINES
                && (line = fileAccess.readLine()) != null) {
            scanned++;
            if (line.isBlank() || XYZLayout.isComment(line, separators)
                    || dataLines == 0 && XYZLayout.isNamesLine(line, separators)
                    || XYZLayout.isPointCount(line, separators)) {
                continue;
            }
            final var tokens = XYZLayout.split(line, separators);
            if (tokens.size() < MIN_COLUMNS || dataLines > 0 && tokens.size() != columnCount
                    || !allNumbers(tokens)) {
                return false;
            }
            columnCount = tokens.size();
            dataLines++;
        }
        return dataLines > 0;
    }

    /**
     * Checks that the start of the file is text made of short lines, reading a bounded number of bytes. A binary
     * file, or a text without line breaks, is rejected here, so that {@link #hasNumericTable()} never reads a line
     * whose length grows with the file.
     *
     * @return true if the first bytes have no control characters and no line longer than
     * {@link #MAX_PROBED_LINE_LENGTH}.
     * @throws IOException if an I/O error occurs.
     */
    private boolean startsWithShortTextLines() throws IOException {
        final var probe = new byte[(int) Math.min(PROBE_SIZE, file.length())];
        final var read = fileAccess.read(probe);
        var lineLength = 0;
        for (var i = 0; i < read; i++) {
            final var b = probe[i];
            if (b == '\n' || b == '\r') {
                lineLength = 0;
            } else if (b >= 0 && b < ' ' && b != '\t' || ++lineLength > MAX_PROBED_LINE_LENGTH) {
                return false;
            }
        }
        return read > 0;
    }

    /**
     * Checks that all tokens are numbers.
     *
     * @param tokens tokens to be checked.
     * @return true if all are numbers.
     */
    private static boolean allNumbers(final Iterable<String> tokens) {
        for (final var token : tokens) {
            try {
                Double.parseDouble(token);
            } catch (final NumberFormatException e) {
                return false;
            }
        }
        return true;
    }

    /**
     * Iterator that reads the lines of the file and fills chunks of points.
     */
    private static class XYZReaderIterator implements DataChunkIterator {

        /**
         * Reader that owns this iterator.
         */
        private final XYZReader reader;

        /**
         * Layout of the columns.
         */
        private final XYZLayout layout;

        /**
         * Separators of the reader, or null for the default ones.
         */
        private final String separators;

        /**
         * Length of the file, to compute the progress.
         */
        private final long fileLength;

        /**
         * Index of the column of each coordinate, normal and colour component, or -1.
         */
        private final int[] columnOf = new int[XYZColumn.values().length];

        /**
         * Column of each extra attribute.
         */
        private final int[] attributeColumns;

        /**
         * Names of the extra attributes.
         */
        private final String[] attributeNames;

        /**
         * Bytes of the line being read, reused for the whole file.
         */
        private final TextBuffer text = new TextBuffer();

        /**
         * Values of the point read ahead, one for each column.
         */
        private final double[] pending;

        /**
         * Index of the column of the X coordinate.
         */
        private final int xIndex;

        /**
         * Index of the column of the Y coordinate.
         */
        private final int yIndex;

        /**
         * Index of the column of the Z coordinate.
         */
        private final int zIndex;

        /**
         * Listener notified when the iterator finishes.
         */
        private DataChunkIteratorListener listener;

        /**
         * Number of lines read so far.
         */
        private long lineNumber;

        /**
         * Indicates whether a data line has already been seen.
         */
        private boolean dataSeen;

        /**
         * Indicates whether {@link #pending} holds a point.
         */
        private boolean hasPending;

        /**
         * Position of the file access at the latest progress notification.
         */
        private long previousPosition;

        /**
         * Constructor. Detects the layout and reads the first point.
         *
         * @param reader reader that owns this iterator.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file has no points or cannot be interpreted.
         */
        XYZReaderIterator(final XYZReader reader) throws IOException, GeometryDataException {
            this.reader = reader;
            this.separators = reader.separators;
            this.fileLength = reader.file.length();
            reader.fileAccess.seek(0);

            final XYZLayout detected;
            try {
                detected = reader.columns != null ? XYZLayout.of(reader.columns) : detect();
            } catch (final IllegalArgumentException e) {
                throw new GeometryDataException("Cannot determine the columns: " + e.getMessage(), e);
            }
            reader.fileAccess.seek(0);
            layout = detected;

            Arrays.fill(columnOf, -1);
            final var names = new ArrayList<String>();
            final var attrColumns = new ArrayList<Integer>();
            for (var i = 0; i < layout.size(); i++) {
                final var column = layout.column(i);
                if (column != null) {
                    if (column != XYZColumn.SKIP) {
                        columnOf[column.ordinal()] = i;
                    }
                    if (column == XYZColumn.INTENSITY && reader.extraAttributesEnabled) {
                        names.add(ATTRIBUTE_INTENSITY);
                        attrColumns.add(i);
                    }
                } else if (reader.extraAttributesEnabled) {
                    names.add(layout.attributeName(i));
                    attrColumns.add(i);
                }
            }
            attributeNames = names.toArray(new String[0]);
            attributeColumns = attrColumns.stream().mapToInt(Integer::intValue).toArray();
            pending = new double[layout.size()];
            xIndex = columnOf[XYZColumn.X.ordinal()];
            yIndex = columnOf[XYZColumn.Y.ordinal()];
            zIndex = columnOf[XYZColumn.Z.ordinal()];

            advance();
            if (!hasPending) {
                throw new GeometryDataException("The file has no points");
            }
            reader.resolveOrigin(pending[xIndex], pending[yIndex], pending[zIndex]);
        }

        /**
         * Sets the listener notified when the iterator finishes.
         *
         * @param listener listener of this iterator.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates whether there is another chunk.
         *
         * @return true if there is another chunk.
         */
        @Override
        public boolean hasNext() {
            return hasPending;
        }

        /**
         * Reads the next chunk.
         *
         * @return next chunk of points.
         * @throws NotAvailableException if there are no more chunks.
         * @throws GeometryDataException if the file cannot be interpreted.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (reader.fileAccess == null) {
                throw new IOException();
            }
            if (!hasNext()) {
                throw new NotAvailableException();
            }
            return reader.readChunkReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Detects the layout from the first lines of the file.
         *
         * @return detected layout.
         * @throws IOException if an I/O error occurs.
         */
        private XYZLayout detect() throws IOException {
            final var lines = new ArrayList<String>();
            var candidates = 0;
            String line;
            while (candidates < XYZLayout.MAX_SAMPLE_LINES && lines.size() < MAX_SCANNED_LINES
                    && (line = reader.fileAccess.readLine()) != null) {
                lines.add(line);
                if (!line.isBlank() && !XYZLayout.isComment(line, separators)) {
                    candidates++;
                }
            }
            return XYZLayout.detect(lines, separators);
        }

        /**
         * Reads the points of the next chunk.
         *
         * @return the chunk.
         * @throws GeometryDataException if the file cannot be interpreted.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            final var max = reader.getEffectiveMaxVerticesInChunk();
            var capacity = ChunkArrays.initialCapacity(max);
            var coords = new float[capacity * COORDS];
            final var normalsAvailable = layout.hasNormals();
            final var colorsAvailable = layout.hasColors();
            var normals = normalsAvailable ? new float[capacity * COORDS] : null;
            var colors = colorsAvailable ? new short[capacity * COLOR_COMPONENTS] : null;
            var attributes = new float[attributeNames.length][];
            for (var a = 0; a < attributes.length; a++) {
                attributes[a] = new float[capacity];
            }

            final var originX = reader.originX();
            final var originY = reader.originY();
            final var originZ = reader.originZ();
            var minX = Float.MAX_VALUE;
            var minY = Float.MAX_VALUE;
            var minZ = Float.MAX_VALUE;
            var maxX = -Float.MAX_VALUE;
            var maxY = -Float.MAX_VALUE;
            var maxZ = -Float.MAX_VALUE;

            var count = 0;
            while (hasPending && count < max) {
                if (count == capacity) {
                    capacity = ChunkArrays.grow(capacity, (long) count + 1, max);
                    coords = Arrays.copyOf(coords, capacity * COORDS);
                    if (normals != null) {
                        normals = Arrays.copyOf(normals, capacity * COORDS);
                    }
                    if (colors != null) {
                        colors = Arrays.copyOf(colors, capacity * COLOR_COMPONENTS);
                    }
                    for (var a = 0; a < attributes.length; a++) {
                        attributes[a] = Arrays.copyOf(attributes[a], capacity);
                    }
                }

                final var x = (float) (pending[xIndex] - originX);
                final var y = (float) (pending[yIndex] - originY);
                final var z = (float) (pending[zIndex] - originZ);
                final var base = count * COORDS;
                coords[base] = x;
                coords[base + 1] = y;
                coords[base + 2] = z;
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
                maxZ = Math.max(maxZ, z);
                if (normals != null) {
                    normals[base] = (float) pending[columnOf[XYZColumn.NORMAL_X.ordinal()]];
                    normals[base + 1] = (float) pending[columnOf[XYZColumn.NORMAL_Y.ordinal()]];
                    normals[base + 2] = (float) pending[columnOf[XYZColumn.NORMAL_Z.ordinal()]];
                }
                if (colors != null) {
                    colors[base] = toColor(pending[columnOf[XYZColumn.RED.ordinal()]]);
                    colors[base + 1] = toColor(pending[columnOf[XYZColumn.GREEN.ordinal()]]);
                    colors[base + 2] = toColor(pending[columnOf[XYZColumn.BLUE.ordinal()]]);
                }
                for (var a = 0; a < attributes.length; a++) {
                    attributes[a][count] = (float) pending[attributeColumns[a]];
                }
                count++;
                advance();
            }

            final var chunk = new DataChunk();
            chunk.setPrimitiveType(PrimitiveType.POINTS);
            chunk.setVerticesCoordinatesData(trim(coords, count * COORDS));
            chunk.setMinX(minX);
            chunk.setMinY(minY);
            chunk.setMinZ(minZ);
            chunk.setMaxX(maxX);
            chunk.setMaxY(maxY);
            chunk.setMaxZ(maxZ);
            if (normals != null) {
                chunk.setNormalsData(trim(normals, count * COORDS));
            }
            if (colors != null) {
                chunk.setColorData(colors.length == count * COLOR_COMPONENTS ? colors
                        : Arrays.copyOf(colors, count * COLOR_COMPONENTS));
                chunk.setColorComponents(COLOR_COMPONENTS);
            }
            for (var a = 0; a < attributes.length; a++) {
                chunk.addVertexAttribute(new VertexAttribute(attributeNames[a], 1, trim(attributes[a], count)));
            }

            if (!hasPending) {
                if (listener != null) {
                    listener.onIteratorFinished(this);
                }
                reader.fileAccess.close();
            }
            return chunk;
        }

        /**
         * Reads lines until a point with finite coordinates is stored in {@link #pending}, or the file ends.
         *
         * @throws GeometryDataException if a line cannot be interpreted.
         * @throws IOException           if an I/O error occurs.
         */
        private void advance() throws GeometryDataException, IOException {
            hasPending = false;
            while (reader.fileAccess.readLineInto(text)) {
                lineNumber++;
                if (lineNumber % PROGRESS_LINES == 0) {
                    notifyProgress();
                }
                // lines that may hold names, or have other white space characters, are parsed as text
                final var status = dataSeen && text.isAscii() ? parse(text.array(), text.length())
                        : parse(text.toString());
                if (status == LineStatus.POINT) {
                    hasPending = true;
                    return;
                }
            }
        }

        /**
         * Notifies the progress of the reading if it changed enough.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void notifyProgress() throws IOException {
            if (reader.listener == null) {
                return;
            }
            final var position = reader.fileAccess.getPosition();
            if (position - previousPosition >= Math.max((long) (PROGRESS_DELTA * fileLength), 1)) {
                previousPosition = position;
                reader.listener.onReadProgressChange(reader, (float) position / fileLength);
            }
        }

        /**
         * Parses a line into {@link #pending}, token by token, without regular expressions.
         *
         * @param line line to be parsed.
         * @return what the line is.
         * @throws GeometryDataException if the line has fewer columns than the layout or a value is not a number.
         */
        private LineStatus parse(final String line) throws GeometryDataException {
            final var length = line.length();
            var i = 0;
            while (i < length && Character.isWhitespace(line.charAt(i))) {
                i++;
            }
            if (i == length || isCommentAt(line, i)) {
                return LineStatus.SKIPPED;
            }
            if (!dataSeen && XYZLayout.isNamesLine(line, separators)) {
                return LineStatus.SKIPPED;
            }

            final var size = layout.size();
            var tokens = 0;
            var firstStart = -1;
            var firstEnd = -1;
            var start = -1;
            for (var j = i; j <= length && tokens < size; j++) {
                final var separator = j == length || isSeparator(line.charAt(j));
                if (separator) {
                    if (start >= 0) {
                        if (tokens == 0) {
                            firstStart = start;
                            firstEnd = j;
                        }
                        store(line, start, j, tokens);
                        tokens++;
                        start = -1;
                    }
                } else if (start < 0) {
                    start = j;
                }
            }

            return complete(tokens, tokens == 1 && isDigits(line, firstStart, firstEnd));
        }

        /**
         * Parses the bytes of an ASCII line that follows the first point into {@link #pending}, with the same results
         * as {@link #parse(String)}, without creating objects.
         *
         * @param line   array containing the line.
         * @param length number of bytes of the line.
         * @return what the line is.
         * @throws GeometryDataException if the line has fewer columns than the layout or a value is not a number.
         */
        private LineStatus parse(final byte[] line, final int length) throws GeometryDataException {
            var i = 0;
            while (i < length && Character.isWhitespace(line[i])) {
                i++;
            }
            if (i == length || isCommentAt(line, i, length)) {
                return LineStatus.SKIPPED;
            }

            final var size = layout.size();
            var tokens = 0;
            var digitsFirst = false;
            var start = -1;
            for (var j = i; j <= length && tokens < size; j++) {
                final var separator = j == length || isSeparator((char) line[j]);
                if (separator) {
                    if (start >= 0) {
                        if (tokens == 0) {
                            digitsFirst = isDigits(line, start, j);
                        }
                        store(line, start, j, tokens);
                        tokens++;
                        start = -1;
                    }
                } else if (start < 0) {
                    start = j;
                }
            }

            return complete(tokens, tokens == 1 && digitsFirst);
        }

        /**
         * Determines what a line is once its values have been stored.
         *
         * @param tokens     number of values found in the line, up to the size of the layout.
         * @param pointCount true if the line is a single whole number.
         * @return what the line is.
         * @throws GeometryDataException if the line has fewer columns than the layout.
         */
        private LineStatus complete(final int tokens, final boolean pointCount) throws GeometryDataException {
            final var size = layout.size();
            if (tokens < size) {
                if (pointCount) {
                    // PTS point count
                    return LineStatus.SKIPPED;
                }
                throw new GeometryDataException(LINE + lineNumber + " has " + tokens + " columns, but " + size
                        + " are required");
            }

            dataSeen = true;
            return Double.isFinite(pending[xIndex]) && Double.isFinite(pending[yIndex])
                    && Double.isFinite(pending[zIndex]) ? LineStatus.POINT : LineStatus.SKIPPED;
        }

        /**
         * Stores the value of a token in {@link #pending} unless its column is skipped.
         *
         * @param line  line containing the token.
         * @param start start of the token.
         * @param end   end of the token (exclusive).
         * @param index index of the column.
         * @throws GeometryDataException if the value is not a number.
         */
        private void store(final String line, final int start, final int end, final int index)
                throws GeometryDataException {
            if (layout.column(index) == XYZColumn.SKIP) {
                return;
            }
            try {
                pending[index] = Double.parseDouble(line.substring(start, end));
            } catch (final NumberFormatException e) {
                throw notANumber(index, e);
            }
        }

        /**
         * Stores the value of a token in {@link #pending} unless its column is skipped.
         *
         * @param line  array containing the line of the token.
         * @param start start of the token.
         * @param end   end of the token (exclusive).
         * @param index index of the column.
         * @throws GeometryDataException if the value is not a number.
         */
        private void store(final byte[] line, final int start, final int end, final int index)
                throws GeometryDataException {
            if (layout.column(index) == XYZColumn.SKIP) {
                return;
            }
            try {
                pending[index] = DecimalParser.parseDouble(line, start, end - start);
            } catch (final NumberFormatException e) {
                throw notANumber(index, e);
            }
        }

        /**
         * Creates the exception of a value that is not a number.
         *
         * @param index index of the column of the value.
         * @param cause error of the parser.
         * @return the exception.
         */
        private GeometryDataException notANumber(final int index, final NumberFormatException cause) {
            return new GeometryDataException(LINE + lineNumber + ", column " + (index + 1) + " is not a number",
                    cause);
        }

        /**
         * Indicates whether a character separates values.
         *
         * @param c character to be checked.
         * @return true if it is a separator.
         */
        private boolean isSeparator(final char c) {
            if (separators == null) {
                return c == ' ' || c == '\t' || c == ',' || c == ';';
            }
            return c <= MAX_ASCII && separators.indexOf(c) >= 0;
        }

        /**
         * Converts a colour value to 0 to 255.
         *
         * @param value colour value, from 0 to 1 when the reader uses unit colours.
         * @return the colour from 0 to 255.
         */
        private short toColor(final double value) {
            final var scaled = reader.unitColors ? value * MAX_COLOR : value;
            return (short) Math.max(0L, Math.min((long) MAX_COLOR, Math.round(scaled)));
        }

        /**
         * Indicates whether a comment starts at a position.
         *
         * @param line     line to be checked.
         * @param position position of the first character that is not white space.
         * @return true if the line is a comment.
         */
        private static boolean isCommentAt(final String line, final int position) {
            return line.charAt(position) == '#' || line.startsWith("//", position);
        }

        /**
         * Indicates whether a comment starts at a position.
         *
         * @param line     array containing the line to be checked.
         * @param position position of the first character that is not white space.
         * @param length   number of bytes of the line.
         * @return true if the line is a comment.
         */
        private static boolean isCommentAt(final byte[] line, final int position, final int length) {
            return line[position] == '#'
                    || line[position] == '/' && position + 1 < length && line[position + 1] == '/';
        }

        /**
         * Indicates whether a range of a line has only digits.
         *
         * @param line  line to be checked.
         * @param start start of the range.
         * @param end   end of the range (exclusive).
         * @return true if the range is not empty and has only digits.
         */
        private static boolean isDigits(final String line, final int start, final int end) {
            if (start < 0 || end <= start) {
                return false;
            }
            for (var k = start; k < end; k++) {
                final var c = line.charAt(k);
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            return true;
        }

        /**
         * Indicates whether a range of the bytes of a line has only digits.
         *
         * @param line  array containing the line to be checked.
         * @param start start of the range.
         * @param end   end of the range (exclusive), after the start.
         * @return true if the range has only digits.
         */
        private static boolean isDigits(final byte[] line, final int start, final int end) {
            for (var k = start; k < end; k++) {
                final var c = line[k];
                if (c < '0' || c > '9') {
                    return false;
                }
            }
            return true;
        }

        /**
         * Returns an array with an exact length.
         *
         * @param array  array to be trimmed.
         * @param length length wanted.
         * @return the same array or a copy with the length.
         */
        private static float[] trim(final float[] array, final int length) {
            return array.length == length ? array : Arrays.copyOf(array, length);
        }

        /**
         * Result of parsing a line.
         */
        private enum LineStatus {
            /**
             * The line holds a point with finite coordinates.
             */
            POINT,

            /**
             * The line is not a point (comment, empty, count, names or a point that is not finite).
             */
            SKIPPED
        }
    }
}
