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
import com.irurueta.geometry.io.internal.core.StagedMesh;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Reads the legacy VTK format ({@code .vtk}, {@code # vtk DataFile Version x.y}), ASCII or BINARY (big endian), with
 * the data set {@code POLYDATA}, into a {@link MeshStager}. Any other data set is a {@link GeometryDataException} that
 * names it.
 * <ul>
 * <li>{@code POINTS n type}: the positions. {@code VERTICES}, {@code LINES}, {@code POLYGONS} and
 * {@code TRIANGLE_STRIPS} are read in both layouts of cells: {@code count size} followed by {@code n i1 ... in}
 * records (version 4 and before), and {@code offsets connectivity} followed by {@code OFFSETS type} and
 * {@code CONNECTIVITY type} (version 5). Poly-lines give segments and strips give triangles with alternating
 * winding. Points that no cell uses are returned (as points) only when there are no cells at all.</li>
 * <li>{@code POINT_DATA n}: {@code NORMALS} and {@code TEXTURE_COORDINATES} (the first 2 components) are the normals
 * and texture coordinates, and {@code COLOR_SCALARS} are the colours (floats from 0 to 1 in ASCII and bytes in
 * BINARY). An array of unsigned bytes of 3 or 4 components that is the active scalars (the first {@code SCALARS}) or
 * is named {@code RGB}, {@code RGBA} or {@code Colors} (ignoring case) is the colour when there is none. Every other
 * array ({@code SCALARS}, {@code VECTORS}, {@code TENSORS} and the numeric arrays of a {@code FIELD} with as many
 * tuples as points) is an extra attribute with its name and components, as floats. Names are percent-decoded and
 * repeated ones get a numeric suffix.</li>
 * <li>{@code CELL_DATA}, {@code METADATA} blocks, {@code LOOKUP_TABLE} tables, string arrays and fields that are not
 * point data are skipped.</li>
 * </ul>
 * Types are those of {@link VTKDataType}. A binary array is read by its declared size, and every size that is declared
 * is checked against the length of the file, so a truncated file or a size that is too large gives a
 * {@link GeometryDataException} without reading or allocating anything in proportion to the declaration. Memory does
 * not depend on the size of the file, except for one cell, which is held while it is staged.
 */
public final class VTKLegacyParser {

    /**
     * Size of the buffer of the input.
     */
    static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Key of the only group of primitives of the mesh.
     */
    static final Integer KEY = 0;

    /**
     * Maximum number of characters of a token.
     */
    private static final int MAX_TOKEN = 64 * 1024;

    /**
     * Maximum number of components of an array.
     */
    private static final int MAX_COMPONENTS = 1024 * 1024;

    /**
     * Maximum size of an array in Java.
     */
    private static final int MAX_ARRAY = Integer.MAX_VALUE - 8;

    /**
     * Mask of an unsigned integer.
     */
    private static final long INT_MASK = 0xFFFFFFFFL;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Number of components of a position, a normal or a vector.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a tensor.
     */
    private static final int TENSOR = 9;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of bits of a byte.
     */
    private static final int BITS = 8;

    /**
     * Maximum value of a component of a colour.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of values of each entry of a lookup table.
     */
    private static final int LOOKUP_VALUES = 4;

    /**
     * Number of bytes that the ASCII encoding needs for each value at least (a digit and a separator).
     */
    private static final int ASCII_BYTES = 2;

    /**
     * Number of bytes in a percent escape after the percent.
     */
    private static final int HEX_DIGITS = 2;

    /**
     * Radix of hexadecimal numbers.
     */
    private static final int HEX = 16;

    /**
     * Prefix of the first line.
     */
    private static final String VERSION_PREFIX = "# vtk DataFile Version";

    /**
     * Keyword of the layout of cells of version 5.
     */
    private static final String OFFSETS = "OFFSETS";

    /**
     * Keyword of the connectivity of the layout of cells of version 5.
     */
    private static final String CONNECTIVITY = "CONNECTIVITY";

    /**
     * Keyword of the lookup tables.
     */
    private static final String LOOKUP_TABLE = "LOOKUP_TABLE";

    /**
     * Shift that leaves the 2 bits of the first byte of the length of a binary string, which give its size.
     */
    private static final int STRING_PREFIX_SHIFT = 6;

    /**
     * Value of the 2 first bits of a binary string whose length takes 1 byte.
     */
    private static final int STRING_PREFIX_1_BYTE = 3;

    /**
     * Value of the 2 first bits of a binary string whose length takes 2 bytes.
     */
    private static final int STRING_PREFIX_2_BYTES = 2;

    /**
     * Value of the 2 first bits of a binary string whose length takes 4 bytes.
     */
    private static final int STRING_PREFIX_4_BYTES = 1;

    /**
     * Number of bytes after the first one in a binary string whose length takes 4 bytes.
     */
    private static final int STRING_EXTRA_BYTES_OF_4 = 3;

    /**
     * Number of bytes after the first one in a binary string whose length takes 8 bytes.
     */
    private static final int STRING_EXTRA_BYTES_OF_8 = 7;

    /**
     * Mask of the 6 bits of the first byte of the length of a binary string that belong to the length.
     */
    private static final int STRING_FIRST_MASK = 0x3F;

    /**
     * Name of the type of the arrays of strings, and suffix of the names of its variants.
     */
    private static final String STRING = "string";

    /**
     * Start of the messages about the sections of the file.
     */
    private static final String VTK_PREFIX = "VTK ";

    /**
     * Keyword of the section of vertices.
     */
    private static final String VERTICES = "VERTICES";

    /**
     * Keyword of the section of lines.
     */
    private static final String LINES = "LINES";

    /**
     * Keyword of the section of polygons.
     */
    private static final String POLYGONS = "POLYGONS";

    /**
     * Keyword of the section of triangle strips.
     */
    private static final String TRIANGLE_STRIPS = "TRIANGLE_STRIPS";

    /**
     * Start of the messages about numbers that cannot be parsed.
     */
    private static final String NOT_A_NUMBER = "Not a number in VTK file: ";

    /**
     * Names that make an array of unsigned bytes the colours, in lower case.
     */
    private static final Set<String> COLOR_NAMES = Set.of("rgb", "rgba", "colors");

    /**
     * Stream to read.
     */
    private final InputStream in;

    /**
     * Length of the file in bytes.
     */
    private final long length;

    /**
     * Buffer of the input.
     */
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /**
     * Big endian view of the buffer.
     */
    private final ByteBuffer view = ByteBuffer.wrap(buffer);

    /**
     * Characters of the token that is being read.
     */
    private final StringBuilder text = new StringBuilder();

    /**
     * Names of the attributes that have been declared.
     */
    private final Set<String> attributeNames = new HashSet<>();

    /**
     * Stager that is being filled.
     */
    private MeshStager<Integer> stager;

    /**
     * Position of the first byte of the buffer in the file.
     */
    private long base;

    /**
     * Position of the next byte in the buffer.
     */
    private int bufferPosition;

    /**
     * Number of valid bytes of the buffer.
     */
    private int bufferLimit;

    /**
     * True if the data is binary.
     */
    private boolean binary;

    /**
     * Byte that provides the bits that are being read from an array of bits.
     */
    private int bitByte;

    /**
     * Number of bits not read yet of {@link #bitByte}.
     */
    private int bitsLeft;

    /**
     * Corners of the cell that is being read.
     */
    private int[] corners = new int[TRIANGLE];

    /**
     * Corners of a triangle, line or point that is staged.
     */
    private final int[] primitive = new int[TRIANGLE];

    /**
     * Number of points, or -1 if they were not read.
     */
    private long pointCount = -1;

    /**
     * True if the data set was read.
     */
    private boolean hasDataSet;

    /**
     * True if some primitive has been staged.
     */
    private boolean hasPrimitives;

    /**
     * Section of data that is being read.
     */
    private Section section = Section.NONE;

    /**
     * Number of tuples of the section that is being read.
     */
    private long sectionCount;

    /**
     * True if the normals have been declared.
     */
    private boolean normalsUsed;

    /**
     * True if the texture coordinates have been declared.
     */
    private boolean textureUsed;

    /**
     * True if the colours have been declared.
     */
    private boolean colorsUsed;

    /**
     * True if the first scalars (the active ones) have been read.
     */
    private boolean scalarsSeen;

    /**
     * Constructor.
     *
     * @param in     stream with the file, from its start.
     * @param length length of the file in bytes. Declared sizes are checked against it.
     */
    public VTKLegacyParser(final InputStream in, final long length) {
        this.in = in;
        this.length = length;
    }

    /**
     * Reads the file into a stager, which must not have a mesh. The stager is left without it.
     *
     * @param meshStager stager to fill. A mesh is started with {@link MeshStager#beginMesh(String, int)}.
     * @return the staged mesh, which the caller must close.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is not valid, is truncated, or its data set is not {@code POLYDATA}.
     */
    public StagedMesh<Integer> read(final MeshStager<Integer> meshStager) throws IOException, GeometryDataException {
        this.stager = meshStager;
        readHeader();
        for (var keyword = token(); keyword != null; keyword = token()) {
            readSection(keyword);
        }
        if (!hasDataSet) {
            throw new GeometryDataException("VTK file without DATASET");
        }
        if (!hasPrimitives) {
            for (var i = 0L; i < pointCount; i++) {
                primitive[0] = (int) i;
                stager.addPoint(KEY, primitive);
            }
        }
        return stager.endMesh();
    }

    /**
     * Decodes a name with percent escapes.
     *
     * @param name encoded name.
     * @return decoded name.
     */
    static String decode(final String name) {
        if (name.indexOf('%') < 0) {
            return name;
        }
        final var bytes = new ByteArrayOutputStream(name.length());
        final var raw = name.getBytes(StandardCharsets.UTF_8);
        var i = 0;
        while (i < raw.length) {
            if (raw[i] == '%' && i + HEX_DIGITS < raw.length) {
                final var high = Character.digit(raw[i + 1], HEX);
                final var low = Character.digit(raw[i + 2], HEX);
                if (high >= 0 && low >= 0) {
                    bytes.write(high * HEX + low);
                    i += HEX_DIGITS + 1;
                    continue;
                }
            }
            bytes.write(raw[i]);
            i++;
        }
        return bytes.toString(StandardCharsets.UTF_8);
    }

    /**
     * Stages an offset of a cell, which takes {@link Long#BYTES} bytes, since offsets may exceed
     * {@link Integer#MAX_VALUE} when there are many cells.
     *
     * @param offsets staging, which has been started.
     * @param offset  offset to be staged.
     * @throws IOException if an I/O error occurs.
     */
    static void putOffset(final ChunkStaging offsets, final long offset) throws IOException {
        offsets.putInt((int) (offset >>> Integer.SIZE));
        offsets.putInt((int) offset);
    }

    /**
     * Reads offsets that were staged with {@link #putOffset(ChunkStaging, long)}.
     *
     * @param offsets staging, with its file access open.
     * @param first   index of the first offset.
     * @param count   number of offsets.
     * @return the offsets.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before them.
     */
    static long[] readOffsets(final ChunkStaging offsets, final long first, final int count)
            throws IOException, GeometryDataException {
        final var ints = offsets.readInts(first * Long.BYTES, Integer.BYTES, 2 * count);
        final var result = new long[count];
        for (var i = 0; i < count; i++) {
            result[i] = ((long) ints[2 * i] << Integer.SIZE) | (ints[2 * i + 1] & INT_MASK);
        }
        return result;
    }

    /**
     * Gets the number of points of a cell from its offsets.
     *
     * @param previous offset where the cell starts.
     * @param offset   offset where the cell ends, not lower than the start.
     * @return number of points.
     * @throws GeometryDataException if the cell has more points than an array can hold.
     */
    static int cellSize(final long previous, final long offset) throws GeometryDataException {
        final var size = offset - previous;
        if (size > MAX_ARRAY) {
            throw new GeometryDataException("VTK cell with too many points: " + size);
        }
        return (int) size;
    }

    /**
     * Reads the version, the title and the encoding.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is not valid.
     */
    private void readHeader() throws IOException, GeometryDataException {
        final var version = line();
        if (version == null || !version.startsWith(VERSION_PREFIX)) {
            throw new GeometryDataException("Not a legacy VTK file: it does not start with '" + VERSION_PREFIX + "'");
        }
        if (line() == null) {
            throw new GeometryDataException("Truncated VTK file: no title");
        }
        final var encoding = token();
        if ("BINARY".equalsIgnoreCase(encoding)) {
            binary = true;
        } else if (!"ASCII".equalsIgnoreCase(encoding)) {
            throw new GeometryDataException("Unknown VTK encoding: " + encoding);
        }
    }

    /**
     * Reads a section that starts with a keyword.
     *
     * @param keyword keyword, already read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    private void readSection(final String keyword) throws IOException, GeometryDataException {
        switch (keyword.toUpperCase(Locale.ROOT)) {
            case "DATASET" -> readDataSet();
            case "POINTS" -> readPoints();
            case VERTICES, LINES, POLYGONS, TRIANGLE_STRIPS -> readCells(keyword.toUpperCase(Locale.ROOT));
            case "POINT_DATA" -> startData(Section.POINT);
            case "CELL_DATA" -> startData(Section.CELL);
            case "NORMALS" -> readNamedArray(Kind.NORMALS);
            case "VECTORS" -> readNamedArray(Kind.VECTORS);
            case "TENSORS" -> readNamedArray(Kind.TENSORS);
            case "TEXTURE_COORDINATES" -> readTextureCoordinates();
            case "SCALARS" -> readScalars();
            case "COLOR_SCALARS" -> readColorScalars();
            case LOOKUP_TABLE -> readLookupTable();
            case "FIELD" -> readField();
            case "METADATA" -> skipMetadata();
            default -> throw new GeometryDataException("Unknown VTK keyword: " + keyword);
        }
    }

    /**
     * Reads the data set, which must be a polygonal one, and starts the mesh.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data set is not supported.
     */
    private void readDataSet() throws IOException, GeometryDataException {
        final var name = required(token());
        if (!"POLYDATA".equalsIgnoreCase(name)) {
            throw new GeometryDataException("VTK data set " + name + " is not supported: only POLYDATA is");
        }
        if (hasDataSet) {
            throw new GeometryDataException("VTK file with more than one DATASET");
        }
        hasDataSet = true;
        stager.beginMesh(null, 1);
    }

    /**
     * Reads the positions.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    private void readPoints() throws IOException, GeometryDataException {
        checkDataSet();
        if (pointCount >= 0) {
            throw new GeometryDataException("VTK file with more than one POINTS section");
        }
        final var count = readCount();
        final var type = readType();
        endHeader();
        if (count > Integer.MAX_VALUE) {
            throw new GeometryDataException("Too many VTK points: " + count);
        }
        final var values = multiply(count, XYZ);
        checkAvailable(values, type);
        startArray();
        for (var i = 0L; i < count; i++) {
            final var x = readDouble(type);
            final var y = readDouble(type);
            final var z = readDouble(type);
            stager.addPosition((float) x, (float) y, (float) z);
        }
        pointCount = count;
    }

    /**
     * Reads the cells of a section, in any of the two layouts.
     *
     * @param keyword keyword of the section, in upper case.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    private void readCells(final String keyword) throws IOException, GeometryDataException {
        checkDataSet();
        final var first = readCount();
        final var second = readCount();
        endHeader();
        if (matches(OFFSETS)) {
            readOffsetCells(keyword, first, second);
        } else {
            readLegacyCells(keyword, first, second);
        }
    }

    /**
     * Reads cells that are stored as {@code n i1 ... in} records.
     *
     * @param keyword   keyword of the section.
     * @param cellCount number of cells.
     * @param size      total number of integers.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    private void readLegacyCells(final String keyword, final long cellCount, final long size)
            throws IOException, GeometryDataException {
        checkAvailable(size, VTKDataType.INT);
        if (cellCount > size) {
            throw new GeometryDataException(VTK_PREFIX + keyword + " declare " + cellCount + " cells in " + size
                    + " integers");
        }
        startArray();
        var left = size;
        for (var cell = 0L; cell < cellCount; cell++) {
            if (left < 1) {
                throw new GeometryDataException(VTK_PREFIX + keyword + " have fewer integers than declared");
            }
            final var points = readLong(VTKDataType.INT);
            left--;
            if (points < 0 || points > left) {
                throw new GeometryDataException(VTK_PREFIX + keyword + " cell " + cell
                        + " has an invalid number of points: "
                        + points);
            }
            readCorners((int) points, VTKDataType.INT);
            left -= points;
            emit(keyword, (int) points);
        }
        if (left != 0) {
            throw new GeometryDataException(VTK_PREFIX + keyword + " have more integers than declared");
        }
    }

    /**
     * Reads cells that are stored as offsets and connectivity. The offsets are staged in a temporary file, because the
     * connectivity that follows them must be read in order.
     *
     * @param keyword                keyword of the section.
     * @param offsetCount            number of offsets, one more than the number of cells.
     * @param connectivityCount number of values of the connectivity.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the section is not valid.
     */
    private void readOffsetCells(final String keyword, final long offsetCount, final long connectivityCount)
            throws IOException, GeometryDataException {
        token();
        final var offsetType = readType();
        endHeader();
        checkAvailable(offsetCount, offsetType);
        final var offsets = new ChunkStaging();
        try {
            stageOffsets(offsets, offsetCount, offsetType, connectivityCount);
            offsets.openFileAccess();
            final var keywordFound = required(token());
            if (!CONNECTIVITY.equalsIgnoreCase(keywordFound)) {
                throw new GeometryDataException(VTK_PREFIX + keyword + " expect CONNECTIVITY but have " + keywordFound);
            }
            final var type = readType();
            endHeader();
            checkAvailable(connectivityCount, type);
            startArray();
            if (offsetCount == 0) {
                skipValues(type, connectivityCount);
            } else {
                readConnectivity(keyword, offsets, offsetCount, type);
            }
        } finally {
            offsets.close();
        }
    }

    /**
     * Stages the offsets of the cells.
     *
     * @param offsets           staging.
     * @param offsetCount       number of offsets.
     * @param type              type of the offsets.
     * @param connectivityCount number of values of the connectivity, which the last offset must be.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the offsets are not valid.
     */
    private void stageOffsets(final ChunkStaging offsets, final long offsetCount, final VTKDataType type,
                              final long connectivityCount) throws IOException, GeometryDataException {
        offsets.begin();
        startArray();
        var previous = 0L;
        for (var i = 0L; i < offsetCount; i++) {
            final var offset = readLong(type);
            if ((i == 0 && offset != 0) || offset < previous || offset > connectivityCount) {
                throw new GeometryDataException("VTK offset " + i + " is not valid: " + offset);
            }
            putOffset(offsets, offset);
            previous = offset;
        }
        if (offsetCount > 0 && previous != connectivityCount) {
            throw new GeometryDataException("The last VTK offset (" + previous
                    + ") is not the size of the connectivity ("
                    + connectivityCount + ")");
        }
        offsets.end();
    }

    /**
     * Reads the connectivity and stages each cell, with the offsets that were staged.
     *
     * @param keyword     keyword of the section.
     * @param offsets     staging of the offsets, ready to be read.
     * @param offsetCount number of offsets.
     * @param type        type of the connectivity.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    private void readConnectivity(final String keyword, final ChunkStaging offsets, final long offsetCount,
                                  final VTKDataType type) throws IOException, GeometryDataException {
        final var window = BUFFER_SIZE / Long.BYTES;
        var window0 = new long[0];
        var windowStart = 0L;
        var previous = 0L;
        for (var i = 0L; i < offsetCount; i++) {
            if (i - windowStart >= window0.length) {
                windowStart = i;
                final var n = (int) Math.min(window, offsetCount - i);
                window0 = readOffsets(offsets, i, n);
            }
            final var offset = window0[(int) (i - windowStart)];
            if (i > 0) {
                final var points = cellSize(previous, offset);
                readCorners(points, type);
                emit(keyword, points);
            }
            previous = offset;
        }
    }

    /**
     * Reads the corners of a cell into {@link #corners}, checking that they are indices.
     *
     * @param count number of corners.
     * @param type  type of the indices.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range of an integer.
     */
    private void readCorners(final int count, final VTKDataType type) throws IOException, GeometryDataException {
        if (corners.length < count) {
            corners = new int[Math.min(MAX_ARRAY, Math.max(count, corners.length * 2))];
        }
        for (var i = 0; i < count; i++) {
            final var index = readLong(type);
            if (index < 0 || index > Integer.MAX_VALUE) {
                throw new GeometryDataException("VTK point index out of range: " + index);
            }
            corners[i] = (int) index;
        }
    }

    /**
     * Stages the primitives of a cell, which is in {@link #corners}.
     *
     * @param keyword keyword of the section.
     * @param count   number of corners of the cell.
     * @throws IOException if an I/O error occurs.
     */
    private void emit(final String keyword, final int count) throws IOException {
        switch (keyword) {
            case VERTICES -> {
                for (var i = 0; i < count; i++) {
                    emitPoint(corners[i]);
                }
            }
            case LINES -> {
                for (var i = 0; i < count - 1; i++) {
                    emitLine(corners[i], corners[i + 1]);
                }
            }
            case POLYGONS -> emitPolygon(count);
            default -> {
                for (var i = 0; i < count - 2; i++) {
                    if (i % 2 == 0) {
                        emitTriangle(corners[i], corners[i + 1], corners[i + 2]);
                    } else {
                        emitTriangle(corners[i + 1], corners[i], corners[i + 2]);
                    }
                }
            }
        }
    }

    /**
     * Stages a polygon, which may degenerate to a line or a point.
     *
     * @param count number of corners.
     * @throws IOException if an I/O error occurs.
     */
    private void emitPolygon(final int count) throws IOException {
        if (count >= TRIANGLE) {
            stager.addPolygon(KEY, corners, count);
            hasPrimitives = true;
        } else if (count == 2) {
            emitLine(corners[0], corners[1]);
        } else if (count == 1) {
            emitPoint(corners[0]);
        }
    }

    /**
     * Stages a point.
     *
     * @param a index of the point.
     * @throws IOException if an I/O error occurs.
     */
    private void emitPoint(final int a) throws IOException {
        primitive[0] = a;
        stager.addPoint(KEY, primitive);
        hasPrimitives = true;
    }

    /**
     * Stages a line.
     *
     * @param a first point.
     * @param b second point.
     * @throws IOException if an I/O error occurs.
     */
    private void emitLine(final int a, final int b) throws IOException {
        primitive[0] = a;
        primitive[1] = b;
        stager.addLine(KEY, primitive);
        hasPrimitives = true;
    }

    /**
     * Stages a triangle.
     *
     * @param a first point.
     * @param b second point.
     * @param c third point.
     * @throws IOException if an I/O error occurs.
     */
    private void emitTriangle(final int a, final int b, final int c) throws IOException {
        primitive[0] = a;
        primitive[1] = b;
        primitive[2] = c;
        stager.addPolygon(KEY, primitive, TRIANGLE);
        hasPrimitives = true;
    }

    /**
     * Starts the data of points or cells.
     *
     * @param newSection section that starts.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the count is not valid or differs from the number of points.
     */
    private void startData(final Section newSection) throws IOException, GeometryDataException {
        final var count = readCount();
        if (newSection == Section.POINT && pointCount >= 0 && count != pointCount) {
            throw new GeometryDataException("POINT_DATA has " + count + " tuples but there are " + pointCount
                    + " points");
        }
        section = newSection;
        sectionCount = count;
    }

    /**
     * Reads an array of {@code NORMALS}, {@code VECTORS} or {@code TENSORS}.
     *
     * @param kind kind of the array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readNamedArray(final Kind kind) throws IOException, GeometryDataException {
        final var name = decode(required(token()));
        final var typeName = required(token());
        endHeader();
        final var components = kind == Kind.TENSORS ? TENSOR : XYZ;
        readArray(kind, name, typeName, components, sectionCount, sectionCount);
    }

    /**
     * Reads an array of {@code TEXTURE_COORDINATES}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readTextureCoordinates() throws IOException, GeometryDataException {
        final var name = decode(required(token()));
        final var components = readComponents();
        final var typeName = required(token());
        endHeader();
        readArray(Kind.TEXTURE_COORDINATES, name, typeName, components, sectionCount, sectionCount);
    }

    /**
     * Reads an array of {@code SCALARS}, with its optional {@code LOOKUP_TABLE} line.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readScalars() throws IOException, GeometryDataException {
        final var name = decode(required(token()));
        final var typeName = required(token());
        var components = 1;
        final var optional = tokenOnLine();
        if (optional != null) {
            components = parseComponents(optional);
        }
        endHeader();
        if (matches(LOOKUP_TABLE)) {
            token();
            required(token());
            endHeader();
        }
        final var first = !scalarsSeen && section == Section.POINT;
        if (section == Section.POINT) {
            scalarsSeen = true;
        }
        readArray(first ? Kind.ACTIVE_SCALARS : Kind.SCALARS, name, typeName, components, sectionCount,
                sectionCount);
    }

    /**
     * Reads an array of {@code COLOR_SCALARS}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readColorScalars() throws IOException, GeometryDataException {
        final var name = decode(required(token()));
        final var components = readComponents();
        endHeader();
        final var type = binary ? VTKDataType.UNSIGNED_CHAR : VTKDataType.FLOAT;
        readArray(Kind.COLOR_SCALARS, name, type.getLegacyName(), components, sectionCount, sectionCount);
    }

    /**
     * Skips a lookup table: {@code LOOKUP_TABLE name size}, with 4 values for each entry (floats in ASCII, bytes in
     * BINARY).
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the table is not valid.
     */
    private void readLookupTable() throws IOException, GeometryDataException {
        required(token());
        final var size = readCount();
        endHeader();
        final var type = binary ? VTKDataType.UNSIGNED_CHAR : VTKDataType.FLOAT;
        final var values = multiply(size, LOOKUP_VALUES);
        checkAvailable(values, type);
        skipValues(type, values);
    }

    /**
     * Reads a {@code FIELD}: {@code FIELD name n} and then the arrays {@code name components tuples type}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the field is not valid.
     */
    private void readField() throws IOException, GeometryDataException {
        required(token());
        final var arrays = readCount();
        for (var i = 0L; i < arrays; i++) {
            final var name = decode(required(token()));
            final var components = readComponents();
            final var tuples = readCount();
            final var typeName = required(token());
            endHeader();
            readArray(Kind.FIELD, name, typeName, components, tuples, sectionCount);
        }
    }

    /**
     * Skips a block of metadata, which ends with an empty line.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException never, declared for the readers of lines.
     */
    private void skipMetadata() throws IOException, GeometryDataException {
        var line = line();
        while (line != null) {
            line = line();
            if (line == null || line.isBlank()) {
                return;
            }
        }
    }

    /**
     * Reads the values of an array and gives them to the mesh or skips them.
     *
     * @param kind      kind of the array.
     * @param name      name of the array.
     * @param typeName  name of the type.
     * @param components number of components of each tuple.
     * @param tuples    number of tuples.
     * @param expected  number of tuples that the point data must have.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readArray(final Kind kind, final String name, final String typeName, final int components,
                           final long tuples, final long expected) throws IOException, GeometryDataException {
        final var lower = typeName.toLowerCase(Locale.ROOT);
        if (lower.endsWith(STRING)) {
            skipStrings(multiply(tuples, components));
            return;
        }
        final var type = fromName(typeName);
        final var total = multiply(tuples, components);
        checkAvailable(total, type);
        startArray();
        if (section != Section.POINT || tuples != expected || total == 0) {
            skipValues(type, total);
            return;
        }
        if (components > MAX_COMPONENTS) {
            throw new GeometryDataException("Too many components in VTK array " + name + ": " + components);
        }
        final var values = new double[components];
        switch (target(kind, name, type, components)) {
            case NORMAL -> {
                stager.useNormals(StagedMesh.BY_VERTEX);
                normalsUsed = true;
                for (var i = 0L; i < tuples; i++) {
                    readTuple(type, values);
                    stager.addNormal((float) values[0], (float) values[1], (float) values[2]);
                }
            }
            case TEXTURE -> {
                stager.useTextureCoordinates(StagedMesh.BY_VERTEX);
                textureUsed = true;
                for (var i = 0L; i < tuples; i++) {
                    readTuple(type, values);
                    stager.addTextureCoordinate((float) values[0], (float) values[1]);
                }
            }
            case COLOR -> readColors(kind, type, components, tuples, values);
            default -> readAttribute(name, type, components, tuples, values);
        }
    }

    /**
     * Decides what an array is for.
     *
     * @param kind       kind of the array.
     * @param name       name of the array.
     * @param type       type of the values.
     * @param components number of components.
     * @return the target of the values.
     */
    private Target target(final Kind kind, final String name, final VTKDataType type, final int components) {
        final var rgb = components == XYZ || components == RGBA;
        final var named = COLOR_NAMES.contains(name.toLowerCase(Locale.ROOT));
        return switch (kind) {
            case NORMALS -> !normalsUsed && components == XYZ ? Target.NORMAL : Target.ATTRIBUTE;
            case TEXTURE_COORDINATES -> !textureUsed && components >= UV ? Target.TEXTURE : Target.ATTRIBUTE;
            case COLOR_SCALARS -> !colorsUsed && rgb ? Target.COLOR : Target.ATTRIBUTE;
            case ACTIVE_SCALARS, SCALARS, FIELD -> !colorsUsed && rgb && type == VTKDataType.UNSIGNED_CHAR
                    && (named || kind == Kind.ACTIVE_SCALARS) ? Target.COLOR : Target.ATTRIBUTE;
            case VECTORS, TENSORS -> Target.ATTRIBUTE;
        };
    }

    /**
     * Reads the colours of an array.
     *
     * @param kind       kind of the array.
     * @param type       type of the values.
     * @param components number of components, 3 or 4.
     * @param tuples     number of tuples.
     * @param values     array of the components of a tuple.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    private void readColors(final Kind kind, final VTKDataType type, final int components, final long tuples,
                            final double[] values) throws IOException, GeometryDataException {
        stager.useColors(components, StagedMesh.BY_VERTEX);
        colorsUsed = true;
        final var scale = kind == Kind.COLOR_SCALARS && type.isFloatingPoint() ? MAX_COLOR : 1;
        for (var i = 0L; i < tuples; i++) {
            readTuple(type, values);
            final var alpha = components == RGBA ? component(values[XYZ], scale) : MAX_COLOR;
            stager.addColor(component(values[0], scale), component(values[1], scale), component(values[2], scale),
                    alpha);
        }
    }

    /**
     * Reads an extra attribute.
     *
     * @param name       name of the array.
     * @param type       type of the values.
     * @param components number of components.
     * @param tuples     number of tuples.
     * @param values     array of the components of a tuple.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    private void readAttribute(final String name, final VTKDataType type, final int components, final long tuples,
                               final double[] values) throws IOException, GeometryDataException {
        var unique = name;
        for (var i = 2; !attributeNames.add(unique); i++) {
            unique = name + "_" + i;
        }
        stager.useAttribute(unique, components, StagedMesh.BY_VERTEX);
        final var floats = new float[components];
        for (var i = 0L; i < tuples; i++) {
            readTuple(type, values);
            for (var c = 0; c < components; c++) {
                floats[c] = (float) values[c];
            }
            stager.addAttribute(unique, floats);
        }
    }

    /**
     * Converts a component of a colour to a byte.
     *
     * @param value value.
     * @param scale factor to get 0 to 255.
     * @return rounded value, clamped to 0 to 255.
     */
    private static int component(final double value, final int scale) {
        return (int) Math.max(0, Math.min(MAX_COLOR, Math.round(value * scale)));
    }

    /**
     * Reads the values of a tuple.
     *
     * @param type   type of the values.
     * @param values array to fill.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not valid.
     */
    private void readTuple(final VTKDataType type, final double[] values) throws IOException, GeometryDataException {
        for (var i = 0; i < values.length; i++) {
            values[i] = readDouble(type);
        }
    }

    /**
     * Skips values of a type.
     *
     * @param type  type of the values.
     * @param count number of values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before them.
     */
    private void skipValues(final VTKDataType type, final long count) throws IOException, GeometryDataException {
        if (!binary) {
            for (var i = 0L; i < count; i++) {
                required(token());
            }
            return;
        }
        skipBytes(type == VTKDataType.BIT ? (count + BITS - 1) / BITS : count * type.getSize());
    }

    /**
     * Skips an array of strings: percent-encoded lines in ASCII and, in BINARY, strings that start with their length
     * in bytes, as {@code vtkDataWriter} writes them. The first two bits of the length give its size: {@code 11} one
     * byte (6 bits, up to 63), {@code 10} two bytes (14 bits), {@code 01} four bytes (30 bits) and {@code 00} eight
     * bytes (62 bits), all big endian. The one of eight bytes was not checked against a file of VTK, because it
     * needs a string over 1 GiB.
     *
     * @param count number of strings.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before them.
     */
    private void skipStrings(final long count) throws IOException, GeometryDataException {
        if (!binary) {
            line();
            for (var i = 0L; i < count; i++) {
                if (line() == null) {
                    throw truncated();
                }
            }
            return;
        }
        for (var i = 0L; i < count; i++) {
            final var first = nextOrFail();
            final var extraBytes = switch (first >> STRING_PREFIX_SHIFT) {
                case STRING_PREFIX_1_BYTE -> 0;
                case STRING_PREFIX_2_BYTES -> 1;
                case STRING_PREFIX_4_BYTES -> STRING_EXTRA_BYTES_OF_4;
                default -> STRING_EXTRA_BYTES_OF_8;
            };
            var size = (long) (first & STRING_FIRST_MASK);
            for (var j = 0; j < extraBytes; j++) {
                size = (size << Byte.SIZE) | nextOrFail();
            }
            skipBytes(size);
        }
    }

    /**
     * Reads a byte of a binary section.
     *
     * @return the byte, from 0 to 255.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private int nextOrFail() throws IOException, GeometryDataException {
        final var b = next();
        if (b < 0) {
            throw truncated();
        }
        return b;
    }

    /**
     * Skips bytes of a binary section.
     *
     * @param bytes number of bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before them.
     */
    private void skipBytes(final long bytes) throws IOException, GeometryDataException {
        var left = bytes;
        while (left > 0) {
            if (!require(1)) {
                throw truncated();
            }
            final var n = (int) Math.min(left, bufferLimit - bufferPosition);
            bufferPosition += n;
            left -= n;
        }
    }

    /**
     * Reads a value.
     *
     * @param type type of the value.
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends or the value is not a number.
     */
    private double readDouble(final VTKDataType type) throws IOException, GeometryDataException {
        if (binary) {
            if (type == VTKDataType.BIT) {
                return readBit();
            }
            if (!require(type.getSize())) {
                throw truncated();
            }
            view.position(bufferPosition);
            final var value = type.readDouble(view);
            bufferPosition = view.position();
            return value;
        }
        final var token = required(token());
        try {
            return type.parseDouble(token);
        } catch (final NumberFormatException e) {
            return special(token, e);
        }
    }

    /**
     * Reads an integer value.
     *
     * @param type type of the value.
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends or the value is not a number.
     */
    private long readLong(final VTKDataType type) throws IOException, GeometryDataException {
        if (binary) {
            if (type == VTKDataType.BIT) {
                return (long) readBit();
            }
            if (!require(type.getSize())) {
                throw truncated();
            }
            view.position(bufferPosition);
            final var value = type.readLong(view);
            bufferPosition = view.position();
            return value;
        }
        final var token = required(token());
        try {
            return type.parseLong(token);
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(NOT_A_NUMBER + token, e);
        }
    }

    /**
     * Reads the next bit of an array of bits.
     *
     * @return 0 or 1.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private int readBit() throws IOException, GeometryDataException {
        if (bitsLeft == 0) {
            bitByte = next();
            if (bitByte < 0) {
                throw truncated();
            }
            bitsLeft = BITS;
        }
        bitsLeft--;
        return (bitByte >> bitsLeft) & 1;
    }

    /**
     * Interprets the words that are not numbers for Java but are written by VTK.
     *
     * @param token text of the value.
     * @param cause the error of the parser.
     * @return the value.
     * @throws GeometryDataException if the text is not a number.
     */
    private static double special(final String token, final NumberFormatException cause) throws GeometryDataException {
        return switch (token.toLowerCase(Locale.ROOT)) {
            case "nan", "-nan", "+nan" -> Double.NaN;
            case "inf", "+inf", "infinity", "+infinity" -> Double.POSITIVE_INFINITY;
            case "-inf", "-infinity" -> Double.NEGATIVE_INFINITY;
            default -> throw new GeometryDataException(NOT_A_NUMBER + token, cause);
        };
    }

    /**
     * Starts the reading of an array of values.
     */
    private void startArray() {
        bitsLeft = 0;
    }

    /**
     * Checks that a number of values fits in what is left of the file.
     *
     * @param count number of values.
     * @param type  type of the values.
     * @throws GeometryDataException if the file is too short.
     */
    private void checkAvailable(final long count, final VTKDataType type) throws GeometryDataException {
        final var left = Math.max(0, length - (base + bufferPosition));
        final long max;
        if (!binary) {
            max = (left + 1) / ASCII_BYTES;
        } else if (type == VTKDataType.BIT) {
            max = left > Long.MAX_VALUE / BITS ? Long.MAX_VALUE : left * BITS;
        } else {
            max = left / type.getSize();
        }
        if (count > max) {
            throw new GeometryDataException("Truncated VTK file: " + count + " values of type " + type.getLegacyName()
                    + " are declared and the file has bytes for " + max);
        }
    }

    /**
     * Multiplies two sizes.
     *
     * @param a first factor.
     * @param b second factor.
     * @return the product.
     * @throws GeometryDataException if it overflows.
     */
    private static long multiply(final long a, final long b) throws GeometryDataException {
        try {
            return Math.multiplyExact(a, b);
        } catch (final ArithmeticException e) {
            throw new GeometryDataException("VTK size too large: " + a + " x " + b, e);
        }
    }

    /**
     * Checks that the data set was read.
     *
     * @throws GeometryDataException if it was not.
     */
    private void checkDataSet() throws GeometryDataException {
        if (!hasDataSet) {
            throw new GeometryDataException("VTK section before DATASET");
        }
    }

    /**
     * Gets the type of a name, which must be numeric.
     *
     * @param name name in the legacy format.
     * @return the type.
     * @throws GeometryDataException if the type is not known.
     */
    private static VTKDataType fromName(final String name) throws GeometryDataException {
        final var type = VTKDataType.fromLegacyName(name);
        if (type == null) {
            throw new GeometryDataException("Unknown VTK data type: " + name);
        }
        return type;
    }

    /**
     * Reads the name of a numeric type.
     *
     * @return the type.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the type is not known.
     */
    private VTKDataType readType() throws IOException, GeometryDataException {
        return fromName(required(token()));
    }

    /**
     * Reads a count.
     *
     * @return the count, not negative.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if it is not a non-negative integer.
     */
    private long readCount() throws IOException, GeometryDataException {
        final var token = required(token());
        try {
            final var value = Long.parseLong(token);
            if (value >= 0) {
                return value;
            }
        } catch (final NumberFormatException ignored) {
            // reported below
        }
        throw new GeometryDataException("Invalid VTK count: " + token);
    }

    /**
     * Reads a number of components.
     *
     * @return the number of components.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if it is not valid.
     */
    private int readComponents() throws IOException, GeometryDataException {
        return parseComponents(required(token()));
    }

    /**
     * Parses a number of components.
     *
     * @param token text.
     * @return the number of components.
     * @throws GeometryDataException if it is not valid.
     */
    private static int parseComponents(final String token) throws GeometryDataException {
        try {
            final var value = Integer.parseInt(token);
            if (value >= 1 && value <= MAX_COMPONENTS) {
                return value;
            }
        } catch (final NumberFormatException ignored) {
            // reported below
        }
        throw new GeometryDataException("Invalid number of components in VTK file: " + token);
    }

    /**
     * Throws if a token is missing.
     *
     * @param token token, or {@code null} at the end of the file.
     * @return the token.
     * @throws GeometryDataException if the token is {@code null}.
     */
    private static String required(final String token) throws GeometryDataException {
        if (token == null) {
            throw truncated();
        }
        return token;
    }

    /**
     * Creates the error of a file that ends too early.
     *
     * @return the exception.
     */
    private static GeometryDataException truncated() {
        return new GeometryDataException("Truncated VTK file");
    }

    /**
     * Ends the line of a header. In BINARY the data starts right after it.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException never, declared for the readers.
     */
    private void endHeader() throws IOException, GeometryDataException {
        if (!binary) {
            return;
        }
        while (require(1)) {
            final var b = buffer[bufferPosition];
            if (b == '\n') {
                bufferPosition++;
                return;
            }
            if (b != ' ' && b != '\t' && b != '\r') {
                return;
            }
            bufferPosition++;
        }
    }

    /**
     * Checks whether the next token is a keyword, without reading it. In ASCII white space is skipped first.
     *
     * @param keyword keyword, in upper case.
     * @return true if the next bytes are the keyword.
     * @throws IOException if an I/O error occurs.
     */
    private boolean matches(final String keyword) throws IOException {
        if (!binary) {
            while (require(1) && (buffer[bufferPosition] & BYTE_MASK) <= ' ') {
                bufferPosition++;
            }
        }
        if (!require(keyword.length())) {
            return false;
        }
        for (var i = 0; i < keyword.length(); i++) {
            if (buffer[bufferPosition + i] != keyword.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads the next token: characters up to white space, which is not consumed. Leading white space is skipped.
     *
     * @return the token, or {@code null} at the end of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the token is too long.
     */
    private String token() throws IOException, GeometryDataException {
        while (require(1) && (buffer[bufferPosition] & BYTE_MASK) <= ' ') {
            bufferPosition++;
        }
        return collect(true);
    }

    /**
     * Reads the next token of the current line, without skipping the end of the line.
     *
     * @return the token, or {@code null} if the line ends first.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the token is too long.
     */
    private String tokenOnLine() throws IOException, GeometryDataException {
        while (require(1) && (buffer[bufferPosition] == ' ' || buffer[bufferPosition] == '\t'
                || buffer[bufferPosition] == '\r')) {
            bufferPosition++;
        }
        return collect(false);
    }

    /**
     * Collects the characters of a token.
     *
     * @param any true if the token can start with any non white space character; false if it must not start at a
     *            line end.
     * @return the token, or {@code null} if there is none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the token is too long.
     */
    private String collect(final boolean any) throws IOException, GeometryDataException {
        if (!require(1) || (!any && buffer[bufferPosition] == '\n')) {
            return null;
        }
        text.setLength(0);
        while (require(1) && (buffer[bufferPosition] & BYTE_MASK) > ' ') {
            if (text.length() >= MAX_TOKEN) {
                throw new GeometryDataException("VTK token too long");
            }
            text.append((char) (buffer[bufferPosition] & BYTE_MASK));
            bufferPosition++;
        }
        return text.toString();
    }

    /**
     * Reads a line, without its end.
     *
     * @return the line, or {@code null} at the end of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the line is too long.
     */
    private String line() throws IOException, GeometryDataException {
        if (!require(1)) {
            return null;
        }
        text.setLength(0);
        while (require(1)) {
            final var b = buffer[bufferPosition++] & BYTE_MASK;
            if (b == '\n') {
                break;
            }
            if (text.length() >= MAX_TOKEN) {
                throw new GeometryDataException("VTK line too long");
            }
            text.append((char) b);
        }
        final var n = text.length();
        if (n > 0 && text.charAt(n - 1) == '\r') {
            text.setLength(n - 1);
        }
        return text.toString();
    }

    /**
     * Reads the next byte.
     *
     * @return the byte, or -1 at the end of the file.
     * @throws IOException if an I/O error occurs.
     */
    private int next() throws IOException {
        if (!require(1)) {
            return -1;
        }
        return buffer[bufferPosition++] & BYTE_MASK;
    }

    /**
     * Makes sure that a number of bytes are in the buffer.
     *
     * @param n number of bytes, at most the size of the buffer.
     * @return true if there are, false if the file ends before.
     * @throws IOException if an I/O error occurs.
     */
    private boolean require(final int n) throws IOException {
        if (bufferLimit - bufferPosition >= n) {
            return true;
        }
        final var left = bufferLimit - bufferPosition;
        System.arraycopy(buffer, bufferPosition, buffer, 0, left);
        base += bufferPosition;
        bufferPosition = 0;
        bufferLimit = left;
        while (bufferLimit < n) {
            final var read = in.read(buffer, bufferLimit, buffer.length - bufferLimit);
            if (read < 0) {
                return false;
            }
            bufferLimit += read;
        }
        return true;
    }

    /**
     * Section of data.
     */
    private enum Section {
        /**
         * Before any data section: the data is skipped.
         */
        NONE,
        /**
         * Data of points.
         */
        POINT,
        /**
         * Data of cells, which is skipped.
         */
        CELL
    }

    /**
     * Kind of array.
     */
    private enum Kind {
        /**
         * Normals.
         */
        NORMALS,
        /**
         * Vectors.
         */
        VECTORS,
        /**
         * Tensors.
         */
        TENSORS,
        /**
         * Texture coordinates.
         */
        TEXTURE_COORDINATES,
        /**
         * Colours of {@code COLOR_SCALARS}.
         */
        COLOR_SCALARS,
        /**
         * First scalars of the point data.
         */
        ACTIVE_SCALARS,
        /**
         * Other scalars.
         */
        SCALARS,
        /**
         * Array of a field.
         */
        FIELD
    }

    /**
     * Destination of the values of an array.
     */
    private enum Target {
        /**
         * Normals of the mesh.
         */
        NORMAL,
        /**
         * Texture coordinates of the mesh.
         */
        TEXTURE,
        /**
         * Colours of the mesh.
         */
        COLOR,
        /**
         * Extra attribute.
         */
        ATTRIBUTE
    }
}
