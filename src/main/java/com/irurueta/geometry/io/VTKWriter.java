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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.core.PlanarOutput;
import java.io.File;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Writes a mesh as a VTK PolyData file, either to a file or to a stream. The mesh is read once from the loader and
 * staged in a temporary file, as {@link AbstractStagedMeshWriter} explains, because VTK files store each array
 * (points, normals, colors...) on its own and need totals before the data. The arrays are produced vertex by vertex
 * and are written in planar order through {@link PlanarOutput}, so memory does not grow with the size of the mesh.
 * <p>
 * The storage is chosen with {@link #setStorageMode(VTKStorageMode)}. By default it is
 * {@link VTKStorageMode#LEGACY_BINARY}, or {@link VTKStorageMode#XML_RAW} when the output file name ends in
 * {@code .vtp}. Files are never compressed.
 * <p>
 * Legacy files are version 3.0 (big endian binary values, or text), or version 5.1 with 64-bit {@code OFFSETS} and
 * {@code CONNECTIVITY} when a section needs more than 2<sup>31</sup> - 1 values. XML files are version 1.0 with
 * {@code UInt64} headers, little endian, and {@code Int64} cells.
 * <p>
 * All the vertices are the points of the data set. Points of a point cloud are {@code VERTICES} cells, segments are
 * {@code LINES} and triangles are {@code POLYGONS}. Normals are {@code Normals}, texture coordinates
 * {@code TextureCoordinates} (2 components), colors are an unsigned byte array of 3 or 4 components named {@code RGB}
 * or {@code RGBA} (alpha is written when some color is not opaque) and every extra attribute is a {@code float}
 * array with its name, percent-encoded in legacy files and escaped in XML ones.
 * <p>
 * Transforms are applied. Triangles, lines, points, normals, colors (with alpha), texture coordinates and extra
 * attributes are held; names, materials, textures and the rest are reported through {@link #getLostFeatures()} (see
 * {@link GeometryWriter}). Float colors are written as 8-bit sRGB colors.
 */
public class VTKWriter extends AbstractStagedMeshWriter {

    /**
     * Features that VTK holds besides triangles and transforms.
     */
    private static final Set<GeometryFeature> HELD = Collections.unmodifiableSet(EnumSet.of(
            GeometryFeature.LINES, GeometryFeature.POINTS, GeometryFeature.NORMALS, GeometryFeature.VERTEX_COLORS,
            GeometryFeature.COLOR_ALPHA, GeometryFeature.TEXTURE_COORDINATES, GeometryFeature.EXTRA_ATTRIBUTES));

    /**
     * Extension of XML PolyData files.
     */
    private static final String XML_EXTENSION = ".vtp";

    /**
     * Title of legacy files.
     */
    private static final String TITLE = "irurueta-geometry-io";

    /**
     * Name of the array of normals.
     */
    private static final String NORMALS = "Normals";

    /**
     * Name of the array of texture coordinates.
     */
    private static final String TEXTURE_COORDINATES = "TextureCoordinates";

    /**
     * Name of the array of colors without alpha.
     */
    private static final String RGB_NAME = "RGB";

    /**
     * Name of the array of colors with alpha.
     */
    private static final String RGBA_NAME = "RGBA";

    /**
     * Prefix of the planar arrays of extra attributes.
     */
    private static final String ATTRIBUTE_PREFIX = "attribute:";

    /**
     * Type name of floats in legacy files, preceded by a space.
     */
    private static final String FLOAT = " float";

    /**
     * Space.
     */
    private static final String SPACE = " ";

    /**
     * Keyword of scalar arrays.
     */
    private static final String SCALARS = "SCALARS ";

    /**
     * Line that selects the default color table.
     */
    private static final String LOOKUP = "LOOKUP_TABLE default";

    /**
     * Quote of XML attributes.
     */
    private static final String QUOTE = "\"";

    /**
     * End of an XML start tag.
     */
    private static final String GT = ">";

    /**
     * XML type of floats.
     */
    private static final String FLOAT32 = "Float32";

    /**
     * XML type of 64-bit integers.
     */
    private static final String INT64 = "Int64";

    /**
     * End of an XML array.
     */
    private static final String END_ARRAY = "</DataArray>";

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * First value that is not ASCII.
     */
    private static final int NON_ASCII = 0x80;

    /**
     * Planar array of points.
     */
    private static final String POINTS = "points";

    /**
     * Planar array of normals.
     */
    private static final String NORMALS_ARRAY = "normals";

    /**
     * Planar array of texture coordinates.
     */
    private static final String TEXTURE_ARRAY = "texture";

    /**
     * Planar array of colors.
     */
    private static final String COLORS_ARRAY = "colors";

    /**
     * Number of values of a position or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Number of values of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of color components without alpha.
     */
    private static final int RGB = 3;

    /**
     * Number of color components with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Maximum number of components of a {@code SCALARS} array of a legacy file.
     */
    private static final int MAX_SCALAR_COMPONENTS = 4;

    /**
     * Bytes of a 32-bit value.
     */
    private static final int INT_BYTES = 4;

    /**
     * Bytes of a 64-bit value.
     */
    private static final int LONG_BYTES = 8;

    /**
     * Newline.
     */
    private static final char EOL = '\n';

    /**
     * Mode chosen by the user, or null for the default one.
     */
    private VTKStorageMode storageMode;

    /**
     * Constructor to write into a file.
     *
     * @param loader loader to load a 3D file.
     * @param file   file where the mesh is written.
     */
    public VTKWriter(final GeometryLoader loader, final File file) {
        super(loader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param loader   loader to load a 3D file.
     * @param file     file where the mesh is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public VTKWriter(final GeometryLoader loader, final File file, final GeometryWriterListener listener) {
        super(loader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where the mesh is written.
     */
    public VTKWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where the mesh is written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public VTKWriter(final GeometryLoader loader, final OutputStream stream, final GeometryWriterListener listener) {
        super(loader, stream, listener);
    }

    /**
     * Gets the storage mode that is used when writing.
     *
     * @return the mode set, or by default {@link VTKStorageMode#XML_RAW} when the output file name ends in
     * {@code .vtp} and {@link VTKStorageMode#LEGACY_BINARY} otherwise.
     */
    public VTKStorageMode getStorageMode() {
        if (storageMode != null) {
            return storageMode;
        }
        final var file = getFile();
        return file != null && file.getName().toLowerCase(Locale.ROOT).endsWith(XML_EXTENSION)
                ? VTKStorageMode.XML_RAW : VTKStorageMode.LEGACY_BINARY;
    }

    /**
     * Sets the storage mode.
     *
     * @param storageMode mode, or null to use the default one (see {@link #getStorageMode()}).
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void setStorageMode(final VTKStorageMode storageMode) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.storageMode = storageMode;
    }

    /**
     * Gets the features that VTK holds.
     *
     * @return points, lines, normals, colors, alpha, texture coordinates and extra attributes.
     */
    @Override
    Set<GeometryFeature> getHeldFeatures() {
        return HELD;
    }

    /**
     * Writes the arrays and the file.
     *
     * @param out     output.
     * @param staged  temporary file where the chunks are.
     * @param summary totals and properties found while staging.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    @Override
    void writeFile(final OutputStream out, final File staged, final MeshSummary summary)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var mode = getStorageMode();
        final var xml = mode.isXml();
        final var encoding = encodingOf(mode);
        final var wide = !xml && usesWideCells(summary);
        final var records = !xml && !wide;
        try (var planar = new PlanarOutput()) {
            if (wide) {
                for (final var cell : Cell.values()) {
                    if (cell.countOf(summary) > 0) {
                        planar.stream(cell.offsets()).write(encodeIntegers(new long[]{0}, LONG_BYTES, 1, encoding));
                    }
                }
            }
            stagePlanar(planar, staged, summary, encoding, records);
            if (xml) {
                writeXml(out, planar, summary, mode);
            } else {
                writeLegacy(out, planar, summary, mode, wide);
            }
        }
    }

    /**
     * Indicates whether the legacy file of a mesh is written as version 5.1 with 64-bit cells.
     *
     * @param summary summary of the mesh.
     * @return true if version 5.1 is needed (see {@link #needsWideCells(long, long, long, long)}).
     */
    boolean usesWideCells(final MeshSummary summary) {
        return needsWideCells(summary.getVertexCount(), summary.getPointCount(), summary.getLineCount(),
                summary.getTriangleCount());
    }

    /**
     * Indicates whether the cells of a legacy file need 64-bit offsets and connectivity (version 5.1): when a section
     * needs more than 2<sup>31</sup> - 1 values, or an index does not fit in 32 bits.
     *
     * @param vertices  number of vertices (points of the data set).
     * @param points    number of cells of one vertex.
     * @param lines     number of cells of 2 vertices.
     * @param triangles number of cells of 3 vertices.
     * @return true if version 5.1 is needed.
     */
    static boolean needsWideCells(final long vertices, final long points, final long lines, final long triangles) {
        final var max = (long) Integer.MAX_VALUE;
        return vertices > max || points * (Cell.VERTICES.size + 1) > max || lines * (Cell.LINES.size + 1) > max
                || triangles * (Cell.POLYGONS.size + 1) > max;
    }

    /**
     * Second pass: writes each array of each chunk to its planar temporary file.
     *
     * @param planar   planar output.
     * @param staged   temporary file where the chunks are.
     * @param summary  totals and properties found while staging.
     * @param encoding encoding of values.
     * @param records  true to write cells as records (count and indices), false to write offsets and connectivity.
     * @throws GeometryIOException   if reading the temporary file fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void stagePlanar(final PlanarOutput planar, final File staged, final MeshSummary summary,
                             final Encoding encoding, final boolean records)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var connected = new long[Cell.values().length];
        var offset = 0L;
        var done = 0L;
        try (var stagedLoader = openStaged(staged)) {
            final var iterator = stagedLoader.load();
            while (iterator.hasNext()) {
                final var chunk = complete(iterator.next(), summary);
                final var coords = chunk.getVerticesCoordinatesData();
                final var count = coords.length / XYZ;
                planar.stream(POINTS).write(encodeFloats(coords, coords.length, XYZ, encoding));
                if (summary.hasNormals()) {
                    planar.stream(NORMALS_ARRAY).write(encodeFloats(chunk.getNormalsData(), count * XYZ, XYZ,
                            encoding));
                }
                if (summary.hasTextureCoordinates()) {
                    planar.stream(TEXTURE_ARRAY).write(encodeFloats(chunk.getTextureCoordinatesData(), count * UV,
                            UV, encoding));
                }
                if (summary.hasColors()) {
                    final var components = summary.hasAlpha() ? RGBA : RGB;
                    planar.stream(COLORS_ARRAY).write(encodeBytes(chunk.getColorData(), components, encoding));
                }
                for (final var entry : summary.getAttributes().entrySet()) {
                    final var attribute = chunk.getVertexAttribute(entry.getKey());
                    planar.stream(ATTRIBUTE_PREFIX + entry.getKey()).write(encodeFloats(attribute.getValues(),
                            count * entry.getValue(), entry.getValue(), encoding));
                }
                writeCells(planar, chunk, offset, connected, encoding, records);
                offset += count;
                done += count;
                notifyWritten(done, summary.getVertexCount());
            }
        }
    }

    /**
     * Writes the cells of a chunk.
     *
     * @param planar    planar output.
     * @param chunk     chunk.
     * @param offset    index of the first vertex of the chunk.
     * @param connected number of indices written so far for each kind of cell, updated.
     * @param encoding  encoding of values.
     * @param records   true to write records, false to write offsets and connectivity.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeCells(final PlanarOutput planar, final DataChunk chunk, final long offset,
                                   final long[] connected, final Encoding encoding, final boolean records)
            throws IOException {
        final var type = chunk.getPrimitiveType();
        final var cell = type == PrimitiveType.POINTS ? Cell.VERTICES
                : type == PrimitiveType.LINES ? Cell.LINES : Cell.POLYGONS;
        final int[] indices;
        if (cell == Cell.VERTICES) {
            indices = new int[chunk.getVerticesCoordinatesData().length / XYZ];
            for (var i = 0; i < indices.length; i++) {
                indices[i] = i;
            }
        } else {
            indices = indicesOf(chunk);
        }
        final var size = cell.size;
        final var cells = indices.length / size;
        if (records) {
            final var values = new long[cells * (size + 1)];
            for (var i = 0; i < cells; i++) {
                values[i * (size + 1)] = size;
                for (var j = 0; j < size; j++) {
                    values[i * (size + 1) + j + 1] = offset + indices[i * size + j];
                }
            }
            planar.stream(cell.records()).write(encodeIntegers(values, INT_BYTES, size + 1, encoding));
        } else {
            final var values = new long[cells * size];
            final var ends = new long[cells];
            for (var i = 0; i < values.length; i++) {
                values[i] = offset + indices[i];
            }
            for (var i = 0; i < cells; i++) {
                ends[i] = connected[cell.ordinal()] + (long) size * (i + 1);
            }
            planar.stream(cell.connectivity()).write(encodeIntegers(values, LONG_BYTES, size, encoding));
            planar.stream(cell.offsets()).write(encodeIntegers(ends, LONG_BYTES, 1, encoding));
        }
        connected[cell.ordinal()] += (long) cells * size;
    }

    /**
     * Writes a legacy file.
     *
     * @param out     output.
     * @param planar  planar arrays.
     * @param summary summary of the mesh.
     * @param mode    legacy mode.
     * @param wide    true to write version 5.1.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeLegacy(final OutputStream out, final PlanarOutput planar, final MeshSummary summary,
                                    final VTKStorageMode mode, final boolean wide) throws IOException {
        final var binary = mode == VTKStorageMode.LEGACY_BINARY;
        final var vertices = summary.getVertexCount();
        text(out, "# vtk DataFile Version " + (wide ? "5.1" : "3.0") + EOL + TITLE + EOL
                + (binary ? "BINARY" : "ASCII") + EOL + "DATASET POLYDATA" + EOL
                + "POINTS " + vertices + FLOAT + EOL);
        copy(out, planar, POINTS, binary);

        for (final var cell : Cell.values()) {
            final var count = cell.countOf(summary);
            if (count == 0) {
                continue;
            }
            if (wide) {
                text(out, cell.keyword + SPACE + (count + 1) + SPACE + count * cell.size + EOL
                        + "OFFSETS vtktypeint64" + EOL);
                copy(out, planar, cell.offsets(), binary);
                text(out, "CONNECTIVITY vtktypeint64" + EOL);
                copy(out, planar, cell.connectivity(), binary);
            } else {
                text(out, cell.keyword + SPACE + count + SPACE + count * (cell.size + 1) + EOL);
                copy(out, planar, cell.records(), binary);
            }
        }

        if (!summary.hasNormals() && !summary.hasTextureCoordinates() && !summary.hasColors()
                && summary.getAttributes().isEmpty()) {
            return;
        }
        text(out, "POINT_DATA " + vertices + EOL);
        if (summary.hasNormals()) {
            text(out, "NORMALS " + NORMALS + FLOAT + EOL);
            copy(out, planar, NORMALS_ARRAY, binary);
        }
        if (summary.hasTextureCoordinates()) {
            text(out, "TEXTURE_COORDINATES " + TEXTURE_COORDINATES + SPACE + UV + FLOAT + EOL);
            copy(out, planar, TEXTURE_ARRAY, binary);
        }
        if (summary.hasColors()) {
            final var components = summary.hasAlpha() ? RGBA : RGB;
            text(out, SCALARS + (components == RGBA ? RGBA_NAME : RGB_NAME) + " unsigned_char " + components
                    + EOL + LOOKUP + EOL);
            copy(out, planar, COLORS_ARRAY, binary);
        }
        for (final var entry : summary.getAttributes().entrySet()) {
            final var name = percentEncode(entry.getKey());
            final var components = entry.getValue();
            if (components <= MAX_SCALAR_COMPONENTS) {
                text(out, SCALARS + name + FLOAT + SPACE + components + EOL + LOOKUP + EOL);
            } else {
                text(out, "FIELD FieldData 1" + EOL + name + SPACE + components + SPACE + vertices + FLOAT + EOL);
            }
            copy(out, planar, ATTRIBUTE_PREFIX + entry.getKey(), binary);
        }
    }

    /**
     * Writes an XML file.
     *
     * @param out     output.
     * @param planar  planar arrays.
     * @param summary summary of the mesh.
     * @param mode    XML mode.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeXml(final OutputStream out, final PlanarOutput planar, final MeshSummary summary,
                                 final VTKStorageMode mode) throws IOException {
        final var xml = new XmlArrays(out, planar, mode);
        text(out, "<?xml version=\"1.0\"?>" + EOL
                + "<VTKFile type=\"PolyData\" version=\"1.0\" byte_order=\"LittleEndian\" header_type=\"UInt64\">"
                + EOL + "<PolyData>" + EOL
                + "<Piece NumberOfPoints=\"" + summary.getVertexCount() + "\" NumberOfVerts=\""
                + Cell.VERTICES.countOf(summary) + "\" NumberOfLines=\"" + Cell.LINES.countOf(summary)
                + "\" NumberOfStrips=\"0\" NumberOfPolys=\"" + Cell.POLYGONS.countOf(summary) + "\">" + EOL);

        if (summary.hasNormals() || summary.hasTextureCoordinates() || summary.hasColors()
                || !summary.getAttributes().isEmpty()) {
            text(out, "<PointData"
                    + (summary.hasNormals() ? " Normals=\"" + NORMALS + QUOTE : "")
                    + (summary.hasTextureCoordinates() ? " TCoords=\"" + TEXTURE_COORDINATES + QUOTE : "")
                    + GT + EOL);
            if (summary.hasNormals()) {
                xml.write(NORMALS_ARRAY, FLOAT32, NORMALS, XYZ);
            }
            if (summary.hasTextureCoordinates()) {
                xml.write(TEXTURE_ARRAY, FLOAT32, TEXTURE_COORDINATES, UV);
            }
            if (summary.hasColors()) {
                final var components = summary.hasAlpha() ? RGBA : RGB;
                xml.write(COLORS_ARRAY, "UInt8", components == RGBA ? RGBA_NAME : RGB_NAME, components);
            }
            for (final var entry : summary.getAttributes().entrySet()) {
                xml.write(ATTRIBUTE_PREFIX + entry.getKey(), FLOAT32, escapeXml(entry.getKey()),
                        entry.getValue());
            }
            text(out, "</PointData>" + EOL);
        }

        text(out, "<Points>" + EOL);
        xml.write(POINTS, FLOAT32, "Points", XYZ);
        text(out, "</Points>" + EOL);
        for (final var cell : Cell.values()) {
            if (cell.countOf(summary) > 0) {
                text(out, "<" + cell.element + GT + EOL);
                xml.write(cell.connectivity(), INT64, "connectivity", 1);
                xml.write(cell.offsets(), INT64, "offsets", 1);
                text(out, "</" + cell.element + GT + EOL);
            }
        }
        text(out, "</Piece>" + EOL + "</PolyData>" + EOL);
        xml.writeAppended();
        text(out, "</VTKFile>" + EOL);
    }

    /**
     * Gets the encoding of the values of a mode.
     *
     * @param mode storage mode.
     * @return text, big endian (legacy binary) or little endian (XML binary).
     */
    private static Encoding encodingOf(final VTKStorageMode mode) {
        return switch (mode) {
            case LEGACY_ASCII, XML_ASCII -> Encoding.TEXT;
            case LEGACY_BINARY -> Encoding.BIG;
            case XML_BASE64, XML_RAW -> Encoding.LITTLE;
        };
    }

    /**
     * Writes text.
     *
     * @param out  output.
     * @param text text to be written, in UTF-8.
     * @throws IOException if an I/O error occurs.
     */
    private static void text(final OutputStream out, final String text) throws IOException {
        out.write(text.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Copies a planar array, followed by a newline when it is binary.
     *
     * @param out    output.
     * @param planar planar arrays.
     * @param name   name of the array.
     * @param binary true if the array is binary.
     * @throws IOException if an I/O error occurs.
     */
    private static void copy(final OutputStream out, final PlanarOutput planar, final String name,
                             final boolean binary) throws IOException {
        planar.copyTo(name, out);
        if (binary) {
            out.write(EOL);
        }
    }

    /**
     * Percent-encodes a name for a legacy file, which cannot contain white space.
     *
     * @param name name.
     * @return encoded name; letters, digits, {@code _}, {@code -} and {@code .} are kept.
     */
    private static String percentEncode(final String name) {
        final var builder = new StringBuilder();
        for (final var b : name.getBytes(StandardCharsets.UTF_8)) {
            final var c = (char) (b & BYTE_MASK);
            if (c < NON_ASCII && (Character.isLetterOrDigit(c) || c == '_' || c == '-' || c == '.')) {
                builder.append(c);
            } else {
                builder.append('%').append(String.format("%02X", b & BYTE_MASK));
            }
        }
        return builder.toString();
    }

    /**
     * Escapes a text to be used as the value of an XML attribute.
     *
     * @param value text.
     * @return escaped text.
     */
    private static String escapeXml(final String value) {
        final var builder = new StringBuilder();
        for (var i = 0; i < value.length(); i++) {
            final var c = value.charAt(i);
            switch (c) {
                case '&' -> builder.append("&amp;");
                case '<' -> builder.append("&lt;");
                case '>' -> builder.append("&gt;");
                case '"' -> builder.append("&quot;");
                case '\'' -> builder.append("&apos;");
                case '\n' -> builder.append("&#10;");
                case '\r' -> builder.append("&#13;");
                case '\t' -> builder.append("&#9;");
                default -> builder.append(c);
            }
        }
        return builder.toString();
    }

    /**
     * Encodes floats.
     *
     * @param values   values.
     * @param count    number of values to be encoded.
     * @param perLine  number of values of each line in text.
     * @param encoding encoding.
     * @return encoded bytes.
     */
    private static byte[] encodeFloats(final float[] values, final int count, final int perLine,
                                       final Encoding encoding) {
        if (encoding == Encoding.TEXT) {
            final var builder = new StringBuilder();
            for (var i = 0; i < count; i++) {
                builder.append(values[i]).append((i + 1) % perLine == 0 ? EOL : ' ');
            }
            return builder.toString().getBytes(StandardCharsets.UTF_8);
        }
        final var buffer = ByteBuffer.allocate(count * INT_BYTES).order(encoding.order());
        for (var i = 0; i < count; i++) {
            buffer.putFloat(values[i]);
        }
        return buffer.array();
    }

    /**
     * Encodes integers.
     *
     * @param values   values.
     * @param width    bytes of each value in binary: 4 or 8.
     * @param perLine  number of values of each line in text.
     * @param encoding encoding.
     * @return encoded bytes.
     */
    private static byte[] encodeIntegers(final long[] values, final int width, final int perLine,
                                         final Encoding encoding) {
        if (encoding == Encoding.TEXT) {
            final var builder = new StringBuilder();
            for (var i = 0; i < values.length; i++) {
                builder.append(values[i]).append((i + 1) % perLine == 0 ? EOL : ' ');
            }
            return builder.toString().getBytes(StandardCharsets.UTF_8);
        }
        final var buffer = ByteBuffer.allocate(values.length * width).order(encoding.order());
        for (final var value : values) {
            if (width == LONG_BYTES) {
                buffer.putLong(value);
            } else {
                buffer.putInt((int) value);
            }
        }
        return buffer.array();
    }

    /**
     * Encodes unsigned bytes.
     *
     * @param values   values from 0 to 255.
     * @param perLine  number of values of each line in text.
     * @param encoding encoding.
     * @return encoded bytes.
     */
    private static byte[] encodeBytes(final short[] values, final int perLine, final Encoding encoding) {
        if (encoding == Encoding.TEXT) {
            final var builder = new StringBuilder();
            for (var i = 0; i < values.length; i++) {
                builder.append(values[i]).append((i + 1) % perLine == 0 ? EOL : ' ');
            }
            return builder.toString().getBytes(StandardCharsets.UTF_8);
        }
        final var result = new byte[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = (byte) values[i];
        }
        return result;
    }

    /**
     * Encoding of the values of the planar arrays.
     */
    private enum Encoding {

        /**
         * Text.
         */
        TEXT(ByteOrder.BIG_ENDIAN),

        /**
         * Big endian binary values.
         */
        BIG(ByteOrder.BIG_ENDIAN),

        /**
         * Little endian binary values.
         */
        LITTLE(ByteOrder.LITTLE_ENDIAN);

        /**
         * Byte order of binary values.
         */
        private final ByteOrder byteOrder;

        /**
         * Constructor.
         *
         * @param byteOrder byte order of binary values.
         */
        Encoding(final ByteOrder byteOrder) {
            this.byteOrder = byteOrder;
        }

        /**
         * Gets the byte order.
         *
         * @return byte order.
         */
        ByteOrder order() {
            return byteOrder;
        }
    }

    /**
     * Kinds of cells.
     */
    private enum Cell {

        /**
         * Cells of one vertex (points).
         */
        VERTICES("VERTICES", "Verts", 1),

        /**
         * Cells of two vertices.
         */
        LINES("LINES", "Lines", 2),

        /**
         * Cells of three vertices.
         */
        POLYGONS("POLYGONS", "Polys", 3);

        /**
         * Keyword of legacy files.
         */
        private final String keyword;

        /**
         * Element of XML files.
         */
        private final String element;

        /**
         * Number of vertices of each cell.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param keyword keyword of legacy files.
         * @param element element of XML files.
         * @param size    number of vertices of each cell.
         */
        Cell(final String keyword, final String element, final int size) {
            this.keyword = keyword;
            this.element = element;
            this.size = size;
        }

        /**
         * Gets the number of cells of this kind.
         *
         * @param summary summary of the mesh.
         * @return number of cells.
         */
        long countOf(final MeshSummary summary) {
            return switch (this) {
                case VERTICES -> summary.getPointCount();
                case LINES -> summary.getLineCount();
                case POLYGONS -> summary.getTriangleCount();
            };
        }

        /**
         * Gets the name of the planar array of records.
         *
         * @return name.
         */
        String records() {
            return "records:" + name();
        }

        /**
         * Gets the name of the planar array of connectivity.
         *
         * @return name.
         */
        String connectivity() {
            return "connectivity:" + name();
        }

        /**
         * Gets the name of the planar array of offsets.
         *
         * @return name.
         */
        String offsets() {
            return "offsets:" + name();
        }
    }

    /**
     * Writes the arrays of an XML file, remembering those that go after the XML.
     */
    private static final class XmlArrays {

        /**
         * Output.
         */
        private final OutputStream out;

        /**
         * Planar arrays.
         */
        private final PlanarOutput planar;

        /**
         * Storage mode.
         */
        private final VTKStorageMode mode;

        /**
         * Names of the arrays that go appended, in order.
         */
        private final List<String> appended = new ArrayList<>();

        /**
         * Offset of the next appended array.
         */
        private long offset;

        /**
         * Constructor.
         *
         * @param out    output.
         * @param planar planar arrays.
         * @param mode   storage mode.
         */
        XmlArrays(final OutputStream out, final PlanarOutput planar, final VTKStorageMode mode) {
            this.out = out;
            this.planar = planar;
            this.mode = mode;
        }

        /**
         * Writes a {@code DataArray}.
         *
         * @param array      name of the planar array.
         * @param type       VTK type.
         * @param name       name, already escaped.
         * @param components number of components.
         * @throws IOException if an I/O error occurs.
         */
        void write(final String array, final String type, final String name, final int components)
                throws IOException {
            final var open = "<DataArray type=\"" + type + "\" Name=\"" + name + QUOTE
                    + (components != 1 ? " NumberOfComponents=\"" + components + QUOTE : "");
            switch (mode) {
                case XML_ASCII -> {
                    text(out, open + " format=\"ascii\">" + EOL);
                    planar.copyTo(array, out);
                    text(out, END_ARRAY + EOL);
                }
                case XML_BASE64 -> {
                    text(out, open + " format=\"binary\">" + EOL);
                    final var encoder = Base64.getEncoder().wrap(new FilterOutputStream(out) {
                        @Override
                        public void write(final byte[] b, final int off, final int len) throws IOException {
                            out.write(b, off, len);
                        }

                        @Override
                        public void close() throws IOException {
                            flush();
                        }
                    });
                    encoder.write(header(planar.length(array)));
                    planar.copyTo(array, encoder);
                    encoder.close();
                    text(out, EOL + END_ARRAY + EOL);
                }
                default -> {
                    text(out, open + " format=\"appended\" offset=\"" + offset + "\"/>" + EOL);
                    offset += LONG_BYTES + planar.length(array);
                    appended.add(array);
                }
            }
        }

        /**
         * Writes the appended data, if any.
         *
         * @throws IOException if an I/O error occurs.
         */
        void writeAppended() throws IOException {
            if (appended.isEmpty()) {
                return;
            }
            text(out, "<AppendedData encoding=\"raw\">" + EOL + "_");
            for (final var array : appended) {
                out.write(header(planar.length(array)));
                planar.copyTo(array, out);
            }
            text(out, EOL + "</AppendedData>" + EOL);
        }

        /**
         * Gets the header of an array.
         *
         * @param length number of bytes of the array.
         * @return little endian 64-bit length.
         */
        private static byte[] header(final long length) {
            return ByteBuffer.allocate(LONG_BYTES).order(ByteOrder.LITTLE_ENDIAN).putLong(length).array();
        }
    }
}
