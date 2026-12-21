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
package com.irurueta.geometry.io;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;

/**
 * Loads 3D meshes and point clouds stored in text OFF files (Object File Format of Geomview, also written by CGAL and
 * the ModelNet dataset). Data is loaded in chunks containing a limited number of vertices.
 * <p>
 * Subset that is read: the optional keyword {@code [ST][C][N]OFF} (a file with extension {@code .off} may start with
 * the counts), the counts {@code vertices faces edges} (the edges are ignored and may be missing, and the counts can
 * follow the keyword on the same line, even glued to it, as in {@code OFF490 518 0}), the vertices and the faces.
 * {@code #} starts a comment and empty lines are skipped.
 * <ul>
 * <li>A vertex is {@code x y z} followed by the normal ({@code N}), the colour ({@code C}) and the texture coordinates
 * ({@code ST}). A colour has 3 or 4 values: whole numbers are 0 to 255, and when any of them has a decimal point they
 * are 0 to 1.</li>
 * <li>A face is {@code n i1 ... in} and an optional colour of 3 or 4 values (a single value is an index of a colour
 * map and is ignored). {@code n} of 1 is a point, 2 is a line and 3 or more is a polygon, which is triangulated. The
 * colour of a face is given to the corners of the face, so vertices are split as needed. Such a file is read twice, the
 * first time to find that there are colours of faces.</li>
 * <li>A file without faces is a point cloud: each vertex is returned as a point.</li>
 * </ul>
 * Coordinates are returned as stored. Material names are not kept and there are no textures. The binary encoding
 * ({@code OFF BINARY}), {@code 4OFF} and {@code nOFF} are not supported and give a {@link LoaderException}, as do
 * truncated files, wrong counts, and face indices out of range. Vertices are staged in temporary files, so memory does
 * not depend on the size of the file.
 */
public class OFFLoader extends AbstractStagedLoader {

    /**
     * Amount of progress variation (1%) used to notify progress.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Number of bytes of the head of a file that are needed to detect the format.
     */
    static final int HEAD_SIZE = 4096;

    /**
     * Shift that gives the limit of the memory of the staging of primitives.
     */
    private static final int BUFFER_SHIFT = 22;

    /**
     * Limit of the memory of the staging of primitives, in integers.
     */
    private static final long MAX_BUFFERED_INTS = 1L << BUFFER_SHIFT;

    /**
     * Keyword of the format.
     */
    private static final String KEYWORD = "OFF";

    /**
     * Prefix of the texture coordinates in the keyword.
     */
    private static final String TEXTURE_PREFIX = "ST";

    /**
     * Word that follows the keyword of the binary encoding.
     */
    private static final String BINARY = "BINARY";

    /**
     * Extension of the files of the format, in lower case.
     */
    private static final String EXTENSION = ".off";

    /**
     * Key of the only group of primitives of the mesh.
     */
    private static final Integer KEY = 0;

    /**
     * Number of coordinates of a position or a normal.
     */
    private static final int COORDS = 3;

    /**
     * Number of values of a texture coordinate.
     */
    private static final int TEXTURE_VALUES = 2;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of components of a colour without alpha.
     */
    private static final int RGB = 3;

    /**
     * Maximum value of a component of a colour.
     */
    private static final int MAX_COMPONENT = 255;

    /**
     * Minimum number of counts in the counts line.
     */
    private static final int MIN_COUNTS = 2;

    /**
     * Maximum number of counts in the counts line that are meaningful.
     */
    private static final int MAX_COUNTS = 3;

    /**
     * Start of the messages about a face.
     */
    private static final String FACE_MESSAGE = "OFF face ";

    /**
     * Initial capacity of the buffers of a line.
     */
    private static final int INITIAL_CAPACITY = 64;

    /**
     * Number of integers of a corner when the colour is indexed by corner.
     */
    private static final int COLOR_CORNER_INTS = 2;

    /**
     * Slot of the index of the colours in a corner when it is indexed by corner.
     */
    private static final int COLOR_SLOT = 1;

    /**
     * Constructor.
     */
    public OFFLoader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OFFLoader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public OFFLoader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OFFLoader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public OFFLoader(final GeometryLoaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public OFFLoader(final GeometryLoaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public OFFLoader(final File f, final GeometryLoaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public OFFLoader(final File f, final GeometryLoaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Returns mesh format supported by this class, which is {@link GeometryFormat#OFF}.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.OFF;
    }

    /**
     * Determines if provided file is a valid file that can be read by this loader.
     * A file is valid if it starts with the keyword of the format (see {@link #isOffHead(byte[], int)}) or, when its
     * name has the extension {@code .off}, with a line of 2 or 3 counts. The reader is left at the start of the
     * file, so the file can be validated several times and loaded afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var head = new byte[HEAD_SIZE];
            reader.seek(0);
            final var length = Math.max(reader.read(head, 0, HEAD_SIZE), 0);
            return isOffHead(head, length)
                    || (file.getName().toLowerCase(Locale.ROOT).endsWith(EXTENSION) && startsWithCounts(head, length));
        } finally {
            reader.seek(0);
        }
    }

    /**
     * Indicates whether leading bytes of a file are those of an OFF file: after empty lines and comments, the keyword
     * {@code [ST][C][N][4|n]OFF} followed by the end of the head, white space, a digit (the counts can be glued to
     * the keyword) or a comment. The variants that are not supported ({@code 4OFF}, {@code nOFF} and
     * {@code OFF BINARY}) are recognised too, so that loading them gives a clear error.
     *
     * @param head   leading bytes of the file.
     * @param length number of valid bytes in {@code head}.
     * @return true if the bytes are those of an OFF file, false otherwise.
     */
    static boolean isOffHead(final byte[] head, final int length) {
        var p = skipBlank(head, length, 0);
        if (p < 0) {
            return false;
        }
        if (matches(head, length, p, TEXTURE_PREFIX)) {
            p += TEXTURE_PREFIX.length();
        }
        if (p < length && head[p] == 'C') {
            p++;
        }
        if (p < length && head[p] == 'N') {
            p++;
        }
        if (p < length && (head[p] == '4' || head[p] == 'n')) {
            p++;
        }
        if (!matches(head, length, p, KEYWORD)) {
            return false;
        }
        p += KEYWORD.length();
        return p >= length || head[p] <= ' ' || head[p] == '#' || (head[p] >= '0' && head[p] <= '9');
    }

    /**
     * Reads the file and stages its mesh.
     *
     * @param progress object to notify the progress of reading.
     * @return scene with the staged mesh.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file is corrupted or cannot be interpreted.
     */
    @Override
    StagedScene stage(final Progress progress) throws IOException, LoaderException {
        final var scene = new StagedScene();
        try (var stager = new MeshStager<Integer>(MAX_BUFFERED_INTS)) {
            reader.seek(0);
            final var length = file.length();
            var parser = new Parser(stager, progress, length, false, 0);
            var mesh = parser.run();
            if (mesh == null) {
                // there are colours of faces, which need to be indexed by corner
                reader.seek(0);
                parser = new Parser(stager, progress, length, true, parser.restartComponents);
                mesh = parser.run();
            }
            scene.add(mesh, null, null, null);
            return scene;
        } catch (final IOException | LoaderException | RuntimeException e) {
            scene.close();
            throw e;
        }
    }

    /**
     * Skips white space and comments.
     *
     * @param head   bytes.
     * @param length number of valid bytes.
     * @param start  position to start.
     * @return position of the first byte of content, or -1 if there is none.
     */
    private static int skipBlank(final byte[] head, final int length, final int start) {
        var p = start;
        while (p < length) {
            if (head[p] == '#') {
                while (p < length && head[p] != '\n' && head[p] != '\r') {
                    p++;
                }
            } else if (head[p] <= ' ') {
                p++;
            } else {
                return p;
            }
        }
        return -1;
    }

    /**
     * Checks whether a text is at a position of the head.
     *
     * @param head   bytes.
     * @param length number of valid bytes.
     * @param p      position.
     * @param text   ASCII text.
     * @return true if the text is there.
     */
    private static boolean matches(final byte[] head, final int length, final int p, final String text) {
        if (p + text.length() > length) {
            return false;
        }
        for (var i = 0; i < text.length(); i++) {
            if (head[p + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether the first line of content has 2 or 3 integers, as the counts of a file without keyword.
     *
     * @param head   bytes.
     * @param length number of valid bytes.
     * @return true if the line is made of 2 or 3 non-negative integers.
     */
    private static boolean startsWithCounts(final byte[] head, final int length) {
        var p = skipBlank(head, length, 0);
        if (p < 0) {
            return false;
        }
        var tokens = 0;
        var inToken = false;
        while (p < length && head[p] != '\n' && head[p] != '\r' && head[p] != '#') {
            final var c = head[p];
            if (c >= '0' && c <= '9') {
                if (!inToken) {
                    tokens++;
                    inToken = true;
                }
            } else if (c <= ' ') {
                inToken = false;
            } else {
                return false;
            }
            p++;
        }
        return tokens >= MIN_COUNTS && tokens <= MAX_COUNTS;
    }

    /**
     * Reads the file once: header, vertices and faces.
     */
    private final class Parser implements NumberTokenizer.Sink {

        /**
         * Stager of the mesh.
         */
        private final MeshStager<Integer> stager;

        /**
         * Notifies the progress.
         */
        private final Progress progress;

        /**
         * Length of the file, to compute progress.
         */
        private final long fileLength;

        /**
         * True if colours are indexed by corner, because there are colours of faces.
         */
        private final boolean faceColors;

        /**
         * Tokenizer of numbers.
         */
        private final NumberTokenizer tokenizer = new NumberTokenizer(this, false);

        /**
         * Characters of the current line, without its comment.
         */
        private char[] chars = new char[INITIAL_CAPACITY];

        /**
         * Number of valid characters in {@link #chars}.
         */
        private int charCount;

        /**
         * Values of the current line.
         */
        private double[] values = new double[INITIAL_CAPACITY];

        /**
         * Indicates whether each value of the current line has a decimal point or exponent.
         */
        private boolean[] decimals = new boolean[INITIAL_CAPACITY];

        /**
         * Number of values of the current line.
         */
        private int valueCount;

        /**
         * Corners of the current face.
         */
        private int[] corners = new int[INITIAL_CAPACITY];

        /**
         * Bytes read, approximately.
         */
        private long bytesRead;

        /**
         * Number of vertices.
         */
        private long vertexCount;

        /**
         * Number of faces.
         */
        private long faceCount;

        /**
         * True if vertices have normals.
         */
        private boolean hasNormals;

        /**
         * True if vertices have colours.
         */
        private boolean hasColors;

        /**
         * True if vertices have texture coordinates.
         */
        private boolean hasTextures;

        /**
         * Number of components of the colours, or 0 if they are not declared.
         */
        private int colorComponents;

        /**
         * Number of colours staged.
         */
        private long colorCount;

        /**
         * Number of components that the colours need when this parser finds a colour of a face that it cannot index.
         */
        private int restartComponents;

        /**
         * Constructor.
         *
         * @param stager           stager.
         * @param progress         progress notifier.
         * @param fileLength       length of the file.
         * @param faceColors       true if colours are indexed by corner.
         * @param colorComponents0 number of components of the colours of the mesh if they are indexed by corner.
         */
        Parser(final MeshStager<Integer> stager, final Progress progress, final long fileLength,
               final boolean faceColors, final int colorComponents0) {
            this.stager = stager;
            this.progress = progress;
            this.fileLength = fileLength;
            this.faceColors = faceColors;
            this.colorComponents = colorComponents0;
        }

        /**
         * Receives an integer.
         *
         * @param value value.
         */
        @Override
        public void onLong(final long value) {
            push((double) value, false);
        }

        /**
         * Receives a number with a decimal point or exponent.
         *
         * @param value value.
         * @throws LoaderException if the value is not finite.
         */
        @Override
        public void onDouble(final double value) throws LoaderException {
            if (!Double.isFinite(value)) {
                throw new LoaderException("OFF values must be finite");
            }
            push(value, true);
        }

        /**
         * Reads the whole file.
         *
         * @return staged mesh, or null if the file has colours of faces and this parser does not index colours by
         * corner (then {@link #restartComponents} tells the components to use in the next attempt).
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the file is corrupted or cannot be interpreted.
         */
        StagedMesh<Integer> run() throws IOException, LoaderException {
            readHeader();
            stager.beginMesh(null, faceColors ? COLOR_CORNER_INTS : 1);
            if (hasNormals) {
                stager.useNormals(StagedMesh.BY_VERTEX);
            }
            if (hasTextures) {
                stager.useTextureCoordinates(StagedMesh.BY_VERTEX);
            }
            if (faceColors && colorComponents > 0) {
                stager.useColors(colorComponents, COLOR_SLOT);
                if (!hasColors) {
                    // default colour of the faces without colour
                    stager.addColor(MAX_COMPONENT, MAX_COMPONENT, MAX_COMPONENT, MAX_COMPONENT);
                    colorCount = 1;
                }
            }
            readVertices();
            if (!readFaces()) {
                return null;
            }
            return stager.endMesh();
        }

        /**
         * Stores a value of the current line.
         *
         * @param value   value.
         * @param decimal true if it is not written as an integer.
         */
        private void push(final double value, final boolean decimal) {
            if (valueCount == values.length) {
                values = Arrays.copyOf(values, valueCount * 2);
                decimals = Arrays.copyOf(decimals, valueCount * 2);
            }
            values[valueCount] = value;
            decimals[valueCount] = decimal;
            valueCount++;
        }

        /**
         * Reads the next line with content into {@link #chars}, without comments.
         *
         * @return true if a line was read, false at the end of the file.
         * @throws IOException if an I/O error occurs.
         */
        private boolean nextLine() throws IOException {
            var line = reader.readLine();
            var end = 0;
            while (line != null) {
                bytesRead += line.length() + 1L;
                if (fileLength > 0) {
                    progress.report(bytesRead / (double) fileLength);
                }
                end = line.indexOf('#');
                if (end < 0) {
                    end = line.length();
                }
                if (!isBlank(line, end)) {
                    break;
                }
                line = reader.readLine();
            }
            if (line == null) {
                return false;
            }
            if (chars.length < end) {
                chars = new char[Math.max(end, chars.length * 2)];
            }
            line.getChars(0, end, chars, 0);
            charCount = end;
            return true;
        }

        /**
         * Reads the next line with content and splits it in numbers.
         *
         * @param what description of what is expected, for the message.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the file ends or the line is not made of numbers.
         */
        private void nextValues(final String what) throws IOException, LoaderException {
            if (!nextLine()) {
                throw new LoaderException("OFF file truncated: " + what + " expected");
            }
            tokenize();
        }

        /**
         * Splits the current line in numbers.
         *
         * @throws LoaderException if the line is not made of numbers.
         */
        private void tokenize() throws LoaderException {
            valueCount = 0;
            tokenizer.accept(chars, 0, charCount);
            tokenizer.end();
        }

        /**
         * Reads the keyword and the counts.
         *
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the header is not valid.
         */
        private void readHeader() throws IOException, LoaderException {
            if (!nextLine()) {
                throw new LoaderException("Empty OFF file");
            }
            final var line = new String(chars, 0, charCount).strip();
            var p = 0;
            if (line.startsWith(TEXTURE_PREFIX)) {
                hasTextures = true;
                p += TEXTURE_PREFIX.length();
            }
            if (line.startsWith("C", p)) {
                hasColors = true;
                p++;
            }
            if (line.startsWith("N", p)) {
                hasNormals = true;
                p++;
            }
            if (line.startsWith(KEYWORD, p + 1) && (line.charAt(p) == '4' || line.charAt(p) == 'n')) {
                throw new LoaderException("4OFF and nOFF files are not supported");
            }
            if (line.startsWith(KEYWORD, p)) {
                final var rest = line.substring(p + KEYWORD.length()).strip();
                if (rest.regionMatches(true, 0, BINARY, 0, BINARY.length())) {
                    throw new LoaderException("Binary OFF files are not supported");
                }
                if (rest.isEmpty()) {
                    nextValues("counts");
                } else {
                    setLine(rest);
                    tokenize();
                }
            } else if (p == 0 && Character.isDigit(line.charAt(0))) {
                // no keyword
                tokenize();
            } else {
                throw new LoaderException("Not an OFF file: keyword not found");
            }
            readCounts();
        }

        /**
         * Replaces the current line.
         *
         * @param text new line.
         */
        private void setLine(final String text) {
            if (chars.length < text.length()) {
                chars = new char[text.length()];
            }
            text.getChars(0, text.length(), chars, 0);
            charCount = text.length();
        }

        /**
         * Reads the counts from the values of the current line.
         *
         * @throws LoaderException if the counts are not valid.
         */
        private void readCounts() throws LoaderException {
            if (valueCount < MIN_COUNTS) {
                throw new LoaderException("OFF counts of vertices and faces expected");
            }
            for (var i = 0; i < Math.min(valueCount, MAX_COUNTS); i++) {
                if (decimals[i] || values[i] < 0) {
                    throw new LoaderException("OFF counts must be non-negative integers");
                }
            }
            if (values[0] > Integer.MAX_VALUE) {
                throw new LoaderException("OFF files with more than " + Integer.MAX_VALUE + " vertices are not "
                        + "supported");
            }
            vertexCount = (long) values[0];
            faceCount = (long) values[1];
        }

        /**
         * Reads and stages the vertices.
         *
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the file is truncated or a vertex is not valid.
         */
        private void readVertices() throws IOException, LoaderException {
            final var pointsOnly = faceCount == 0;
            final var minimum = COORDS + (hasNormals ? COORDS : 0) + (hasTextures ? TEXTURE_VALUES : 0)
                    + (hasColors ? RGB : 0);
            final var corner = new int[COLOR_CORNER_INTS];
            for (var i = 0L; i < vertexCount; i++) {
                nextValues("vertex " + i);
                if (valueCount < minimum) {
                    throw new LoaderException("OFF vertex " + i + " has too few values");
                }
                stager.addPosition((float) values[0], (float) values[1], (float) values[2]);
                var next = COORDS;
                if (hasNormals) {
                    stager.addNormal((float) values[next], (float) values[next + 1], (float) values[next + 2]);
                    next += COORDS;
                }
                if (hasColors) {
                    final var available = Math.min(RGBA, valueCount - next - (hasTextures ? TEXTURE_VALUES : 0));
                    stageVertexColor(next, available);
                }
                if (hasTextures) {
                    stager.addTextureCoordinate((float) values[valueCount - TEXTURE_VALUES],
                            (float) values[valueCount - 1]);
                }
                if (pointsOnly) {
                    corner[0] = (int) i;
                    corner[1] = hasColors ? (int) i : 0;
                    stager.addPoint(KEY, corner);
                }
            }
        }

        /**
         * Stages the colour of a vertex, declaring the colours with the first one.
         *
         * @param start     index of its first value.
         * @param available number of values of the colour.
         * @throws IOException if an I/O error occurs.
         */
        private void stageVertexColor(final int start, final int available) throws IOException {
            if (colorComponents == 0) {
                colorComponents = available >= RGBA ? RGBA : RGB;
                stager.useColors(colorComponents, StagedMesh.BY_VERTEX);
            }
            addColor(start, available);
            colorCount++;
        }

        /**
         * Stages a colour read from the values of the current line.
         *
         * @param start     index of its first value.
         * @param available number of values of the colour, 3 or 4.
         * @throws IOException if an I/O error occurs.
         */
        private void addColor(final int start, final int available) throws IOException {
            var decimal = false;
            for (var i = 0; i < available; i++) {
                decimal |= decimals[start + i];
            }
            final var scale = decimal ? MAX_COMPONENT : 1;
            final var alpha = available >= RGBA && colorComponents == RGBA ? component(start + RGB, scale)
                    : MAX_COMPONENT;
            stager.addColor(component(start, scale), component(start + 1, scale), component(start + 2, scale),
                    alpha);
        }

        /**
         * Converts a value to a component of 8 bits.
         *
         * @param index index of the value.
         * @param scale factor that gives 0 to 255.
         * @return component.
         */
        private int component(final int index, final int scale) {
            return (int) Math.max(0, Math.min(MAX_COMPONENT, Math.round(values[index] * scale)));
        }

        /**
         * Reads and stages the faces.
         *
         * @return false if there is a colour of a face and colours are not indexed by corner.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the file is truncated or a face is not valid.
         */
        private boolean readFaces() throws IOException, LoaderException {
            for (var j = 0L; j < faceCount; j++) {
                nextValues("face " + j);
                if (decimals[0] || values[0] < 1 || values[0] >= valueCount) {
                    throw new LoaderException(FACE_MESSAGE + j + " has an invalid number of corners");
                }
                final var n = (int) values[0];
                final var colorValues = Math.min(RGBA, valueCount - 1 - n);
                final var colored = colorValues >= RGB;
                if (colored && !faceColors) {
                    restartComponents = colorComponents > 0 ? colorComponents : colorValues;
                    return false;
                }
                stageFace(j, n, colored ? colorValues : 0);
            }
            return true;
        }

        /**
         * Stages a face from the values of the current line.
         *
         * @param face        index of the face.
         * @param n           number of corners.
         * @param colorValues number of values of the colour of the face, or 0 if it has no colour.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if an index is not valid.
         */
        private void stageFace(final long face, final int n, final int colorValues)
                throws IOException, LoaderException {
            final var ints = faceColors ? COLOR_CORNER_INTS : 1;
            if (corners.length < n * ints) {
                corners = new int[n * ints];
            }
            var color = 0L;
            if (colorValues > 0) {
                color = colorCount++;
                addColor(1 + n, colorValues);
            }
            for (var i = 0; i < n; i++) {
                final var index = values[1 + i];
                if (decimals[1 + i] || index < 0 || index >= vertexCount) {
                    throw new LoaderException(FACE_MESSAGE + face + " has an index out of range");
                }
                corners[i * ints] = (int) index;
                if (faceColors) {
                    corners[i * ints + 1] = (int) cornerColor(colorValues > 0, color, (long) index);
                }
            }
            if (n == 1) {
                stager.addPoint(KEY, corners);
            } else if (n == 2) {
                stager.addLine(KEY, corners);
            } else {
                stager.addPolygon(KEY, corners, n);
            }
        }

        /**
         * Gets the index of the colour of a corner.
         *
         * @param colored true if the face has a colour.
         * @param color   index of the colour of the face.
         * @param vertex  index of the vertex of the corner.
         * @return index of the colour.
         */
        private long cornerColor(final boolean colored, final long color, final long vertex) {
            if (colored) {
                return color;
            }
            return hasColors ? vertex : 0L;
        }

        /**
         * Checks whether a line has only white space up to a position.
         *
         * @param line text.
         * @param end  end position.
         * @return true if it has no content.
         */
        private static boolean isBlank(final String line, final int end) {
            for (var i = 0; i < end; i++) {
                if (line.charAt(i) > ' ') {
                    return false;
                }
            }
            return true;
        }
    }
}
