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

import com.irurueta.geometry.io.internal.xyz.XYZLayout;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Writer of XYZ / PTS / ASC / TXT text files: one point per line with its coordinates and, optionally, intensity,
 * colors and normals.
 * <p>
 * By default the columns are those that {@link XYZReader} detects for the data found, so that a file written here is
 * read back with the same layout: {@code x y z}, {@code x y z intensity}, {@code x y z r g b}, {@code x y z nx ny nz},
 * {@code x y z intensity r g b} (PTS), {@code x y z r g b nx ny nz} and {@code x y z intensity r g b nx ny nz}. The
 * last one is also used for intensity and normals without colors, where colors are written as 255. Columns can be set
 * with {@link #setColumns(XYZColumn...)}. A column that the data does not have is written as 0 (255 for colors).
 * <p>
 * Coordinates are written in {@code double} as {@code (double) value + origin} (see {@link PointCloudWriter}). Colors
 * are whole numbers from 0 to 255. Normals and the intensity always have a decimal point, so that they are never taken
 * for colors. Without a fixed number of decimals ({@link #setDecimals(int)}), numbers are the shortest text that reads
 * back to the same value, without exponent.
 * <p>
 * The format holds normals and the {@code intensity} attribute. Other attributes, the alpha of colors and the rest of
 * the features that point clouds cannot hold (triangles, names, textures...) are reported as lost.
 */
public class XYZWriter extends PointCloudWriter {

    /**
     * Default separator of values.
     */
    public static final char DEFAULT_SEPARATOR = ' ';

    /**
     * Default number of decimals, meaning the shortest text that reads back to the same value.
     */
    public static final int DEFAULT_DECIMALS = -1;

    /**
     * Maximum number of decimals.
     */
    public static final int MAX_DECIMALS = 15;

    /**
     * Default line separator.
     */
    public static final String DEFAULT_LINE_SEPARATOR = "\n";

    /**
     * Features, besides points, transforms and vertex colors, that the format holds.
     */
    private static final Set<GeometryFeature> HELD = Collections.unmodifiableSet(
            EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.EXTRA_ATTRIBUTES));

    /**
     * Number of values of a position or a normal.
     */
    private static final int XYZ = 3;

    /**
     * Length of the text that triggers a write.
     */
    private static final int TEXT_FLUSH_LENGTH = 65536;

    /**
     * Greatest ASCII code.
     */
    private static final char MAX_ASCII = 127;

    /**
     * Greatest code of a control character.
     */
    private static final char MAX_CONTROL = 31;

    /**
     * Greatest scaled value that is rounded with whole arithmetic.
     */
    private static final double MAX_EXACT = 9.0e15;

    /**
     * Value of a color that the data does not have.
     */
    private static final int MISSING_COLOR = 255;

    /**
     * Base of the decimal system.
     */
    private static final long BASE = 10L;

    /**
     * Text that gives a whole number a decimal point.
     */
    private static final String DOT_ZERO = ".0";

    /**
     * Letter of an exponent in the text of a number.
     */
    private static final char EXPONENT = 'E';

    /**
     * Powers of ten from 0 to {@link #MAX_DECIMALS}.
     */
    private static final long[] POWERS_OF_TEN = new long[MAX_DECIMALS + 1];

    static {
        var power = 1L;
        for (var i = 0; i <= MAX_DECIMALS; i++) {
            POWERS_OF_TEN[i] = power;
            power *= BASE;
        }
    }

    /**
     * Columns of the file, or null for those of the mapping for the data found.
     */
    private XYZColumn[] columns;

    /**
     * Separator of the values of a line.
     */
    private char separator = DEFAULT_SEPARATOR;

    /**
     * Indicates whether the first line is the number of points (PTS).
     */
    private boolean pointCountHeader;

    /**
     * Number of decimals, or -1 for the shortest text that reads back to the same value.
     */
    private int decimals = DEFAULT_DECIMALS;

    /**
     * Separator of lines.
     */
    private String lineSeparator = DEFAULT_LINE_SEPARATOR;

    /**
     * Constructor to write into a file.
     *
     * @param reader loader to load a 3D file.
     * @param file   file where the points are written.
     */
    public XYZWriter(final GeometryReader reader, final File file) {
        super(reader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   loader to load a 3D file.
     * @param file     file where the points are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public XYZWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader loader to load a 3D file.
     * @param stream stream where the points are written.
     */
    public XYZWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader   loader to load a 3D file.
     * @param stream   stream where the points are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public XYZWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
    }

    /**
     * Gets the columns of the file.
     *
     * @return a copy of the columns, or null (default) for those of the mapping for the data found.
     */
    public XYZColumn[] getColumns() {
        return columns != null ? columns.clone() : null;
    }

    /**
     * Sets the columns of the file, in order. {@link XYZColumn#SKIP} writes 0. X, Y and Z are required, and normals
     * and colors must be complete groups.
     *
     * @param columns columns of the file, or null for the layout of the mapping for the data found.
     * @throws LockedException          if this writer is locked because it is processing a file.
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
     * Gets the separator of the values of a line.
     *
     * @return separator, a space by default.
     */
    public char getSeparator() {
        return separator;
    }

    /**
     * Sets the separator of the values of a line.
     *
     * @param separator separator: an ASCII character that is not a digit, a sign, a point, a letter or a line break.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the separator is not valid.
     */
    public void setSeparator(final char separator) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (separator > MAX_ASCII || Character.isLetterOrDigit(separator) || separator == '+' || separator == '-'
                || separator == '.' || (separator <= MAX_CONTROL && separator != '\t')) {
            throw new IllegalArgumentException("separator is not valid");
        }
        this.separator = separator;
    }

    /**
     * Indicates whether the first line is the number of points, as in PTS files.
     *
     * @return true if the number of points is written, false (default) otherwise.
     */
    public boolean isPointCountHeader() {
        return pointCountHeader;
    }

    /**
     * Sets whether the first line is the number of points, as in PTS files.
     *
     * @param pointCountHeader true to write the number of points.
     * @throws LockedException if this writer is locked because it is processing a file.
     */
    public void setPointCountHeader(final boolean pointCountHeader) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.pointCountHeader = pointCountHeader;
    }

    /**
     * Gets the number of decimals of coordinates, normals and the intensity.
     *
     * @return number of decimals, or -1 (default) for the shortest text that reads back to the same value.
     */
    public int getDecimals() {
        return decimals;
    }

    /**
     * Sets the number of decimals of coordinates, normals and the intensity. Normals and the intensity keep a decimal
     * point (".0") when 0 is set.
     *
     * @param decimals number of decimals from 0 to {@link #MAX_DECIMALS}, or -1 for the shortest text that reads back
     *                 to the same value.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the number of decimals is not valid.
     */
    public void setDecimals(final int decimals) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (decimals < DEFAULT_DECIMALS || decimals > MAX_DECIMALS) {
            throw new IllegalArgumentException("decimals must be from -1 to " + MAX_DECIMALS);
        }
        this.decimals = decimals;
    }

    /**
     * Gets the separator of lines.
     *
     * @return line separator, LF by default.
     */
    public String getLineSeparator() {
        return lineSeparator;
    }

    /**
     * Sets the separator of lines.
     *
     * @param lineSeparator {@code "\n"}, {@code "\r\n"} or {@code "\r"}.
     * @throws LockedException          if this writer is locked because it is processing a file.
     * @throws IllegalArgumentException if the line separator is not one of them.
     */
    public void setLineSeparator(final String lineSeparator) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!DEFAULT_LINE_SEPARATOR.equals(lineSeparator) && !"\r\n".equals(lineSeparator)
                && !"\r".equals(lineSeparator)) {
            throw new IllegalArgumentException("line separator must be LF, CRLF or CR");
        }
        this.lineSeparator = lineSeparator;
    }

    /**
     * Gets the features that the format holds.
     *
     * @return normals and extra attributes.
     */
    @Override
    protected Set<GeometryFeature> getHeldFeatures() {
        return HELD;
    }

    /**
     * Indicates whether the format holds an attribute.
     *
     * @param name name of the attribute.
     * @return true for the intensity.
     */
    @Override
    protected boolean holdsAttribute(final String name) {
        return PointCloudReader.ATTRIBUTE_INTENSITY.equals(name);
    }

    /**
     * Writes the number of points when it has been requested, and reports the data that the columns set with
     * {@link #setColumns(XYZColumn...)} leave out.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws GeometryDataException if data is left out and this writer is strict.
     * @throws IOException           if an I/O error occurs.
     */
    @Override
    protected void writeHeader(final OutputStream out, final Summary summary)
            throws GeometryDataException, IOException {
        reportOmittedColumns(summary);
        if (pointCountHeader) {
            out.write((summary.getPointCount() + lineSeparator).getBytes(StandardCharsets.US_ASCII));
        }
    }

    /**
     * Writes one line for each point.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @param chunk   chunk of points whose missing data have been completed.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void writePoints(final OutputStream out, final Summary summary, final DataChunk chunk)
            throws IOException {
        final var layout = resolveColumns(summary);
        final var coords = chunk.getVerticesCoordinatesData();
        final var normals = chunk.isNormalsDataAvailable() ? chunk.getNormalsData() : null;
        final var colors = chunk.isColorDataAvailable() ? chunk.getColorData() : null;
        final var colorComponents = chunk.getColorComponents();
        final var intensity = chunk.getVertexAttribute(PointCloudReader.ATTRIBUTE_INTENSITY);
        final var intensityValues = intensity != null ? intensity.getValues() : null;
        final var intensityComponents = intensity != null ? intensity.getComponents() : 1;
        final var origin = summary.getOrigin();

        final var count = coords.length / XYZ;
        final var text = new StringBuilder();
        for (var i = 0; i < count; i++) {
            for (var c = 0; c < layout.length; c++) {
                if (c > 0) {
                    text.append(separator);
                }
                switch (layout[c]) {
                    case X -> appendFixedOrShortest(text, (double) coords[i * XYZ] + origin[0], false);
                    case Y -> appendFixedOrShortest(text, (double) coords[i * XYZ + 1] + origin[1], false);
                    case Z -> appendFixedOrShortest(text, (double) coords[i * XYZ + 2] + origin[2], false);
                    case NORMAL_X -> appendReal(text, normals, i * XYZ);
                    case NORMAL_Y -> appendReal(text, normals, i * XYZ + 1);
                    case NORMAL_Z -> appendReal(text, normals, i * XYZ + 2);
                    case RED -> appendColor(text, colors, i * colorComponents);
                    case GREEN -> appendColor(text, colors, i * colorComponents + 1);
                    case BLUE -> appendColor(text, colors, i * colorComponents + 2);
                    case INTENSITY -> appendReal(text, intensityValues, i * intensityComponents);
                    default -> appendReal(text, null, 0);
                }
            }
            text.append(lineSeparator);
            if (text.length() > TEXT_FLUSH_LENGTH) {
                flush(out, text);
            }
        }
        flush(out, text);
    }

    /**
     * Writes nothing: the file has no end.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     */
    @Override
    protected void writeEnd(final OutputStream out, final Summary summary) {
        // no action: a text file has no end
    }

    /**
     * Gets the columns to be written.
     *
     * @param summary totals found while staging the points.
     * @return the columns set or, when none, the layout of the mapping for the data found.
     */
    private XYZColumn[] resolveColumns(final Summary summary) {
        if (columns != null) {
            return columns;
        }
        final var hasIntensity = summary.getAttributes().containsKey(PointCloudReader.ATTRIBUTE_INTENSITY);
        final var hasColors = summary.hasColors();
        final var hasNormals = summary.hasNormals();
        final var x = XYZColumn.X;
        final var y = XYZColumn.Y;
        final var z = XYZColumn.Z;
        final var r = XYZColumn.RED;
        final var g = XYZColumn.GREEN;
        final var b = XYZColumn.BLUE;
        final var nx = XYZColumn.NORMAL_X;
        final var ny = XYZColumn.NORMAL_Y;
        final var nz = XYZColumn.NORMAL_Z;
        final var i = XYZColumn.INTENSITY;
        if (hasNormals) {
            if (hasIntensity) {
                return new XYZColumn[]{x, y, z, i, r, g, b, nx, ny, nz};
            }
            return hasColors ? new XYZColumn[]{x, y, z, r, g, b, nx, ny, nz} : new XYZColumn[]{x, y, z, nx, ny, nz};
        }
        if (hasIntensity) {
            return hasColors ? new XYZColumn[]{x, y, z, i, r, g, b} : new XYZColumn[]{x, y, z, i};
        }
        return hasColors ? new XYZColumn[]{x, y, z, r, g, b} : new XYZColumn[]{x, y, z};
    }

    /**
     * Writes the pending text to the output.
     *
     * @param out  output.
     * @param text pending text, which is cleared.
     * @throws IOException if the output cannot be written.
     */
    private static void flush(final OutputStream out, final StringBuilder text) throws IOException {
        if (!text.isEmpty()) {
            out.write(text.toString().getBytes(StandardCharsets.US_ASCII));
            text.setLength(0);
        }
    }

    /**
     * Appends a color component, or 255 when the data has no colors.
     *
     * @param text   text to append to.
     * @param colors colors, or null.
     * @param index  position of the component.
     */
    private static void appendColor(final StringBuilder text, final short[] colors, final int index) {
        text.append(colors != null ? colors[index] : MISSING_COLOR);
    }

    /**
     * Appends a real number that always has a decimal point, or 0 when the data lacks it.
     *
     * @param text   text to append to.
     * @param values values, or null.
     * @param index  position of the value.
     */
    private void appendReal(final StringBuilder text, final float[] values, final int index) {
        final var value = values != null ? values[index] : 0.0f;
        if (decimals < 0) {
            final var repr = Float.toString(value);
            text.append(repr.indexOf(EXPONENT) >= 0 ? plain(repr) : repr);
        } else {
            appendFixedOrShortest(text, value, true);
        }
    }

    /**
     * Reports as lost the colours, normals and intensity that the points have and the columns set by the user do
     * not hold.
     *
     * @param summary totals found while staging the points.
     * @throws LostDataException if data is left out and this writer is strict.
     */
    private void reportOmittedColumns(final Summary summary) throws LostDataException {
        if (columns == null) {
            return;
        }
        final var set = Arrays.asList(columns);
        if (summary.hasColors() && !set.contains(XYZColumn.RED)) {
            reportLost(GeometryFeature.VERTEX_COLORS);
        }
        if (summary.hasNormals() && !set.contains(XYZColumn.NORMAL_X)) {
            reportLost(GeometryFeature.NORMALS);
        }
        if (summary.getAttributes().containsKey(PointCloudReader.ATTRIBUTE_INTENSITY)
                && !set.contains(XYZColumn.INTENSITY)) {
            reportLost(GeometryFeature.EXTRA_ATTRIBUTES);
        }
    }

    /**
     * Appends a number with the number of decimals set, or the shortest text that reads back to the same value.
     *
     * @param text     text to append to.
     * @param value    value.
     * @param forceDot true to keep a decimal point also when there are no decimals.
     */
    private void appendFixedOrShortest(final StringBuilder text, final double value, final boolean forceDot) {
        if (decimals < 0) {
            final var repr = Double.toString(value);
            text.append(repr.indexOf(EXPONENT) >= 0 ? plain(repr) : repr);
            return;
        }

        if (!Double.isFinite(value)) {
            // fixed decimals do not apply: the same text as the shortest form
            text.append(value);
            return;
        }

        final var magnitude = Math.abs(value);
        final var scaled = magnitude * POWERS_OF_TEN[decimals];
        if (scaled >= MAX_EXACT) {
            text.append(BigDecimal.valueOf(value).setScale(decimals, RoundingMode.HALF_UP).toPlainString());
            if (forceDot && decimals == 0) {
                text.append(DOT_ZERO);
            }
            return;
        }

        final var rounded = Math.round(scaled);
        if (value < 0.0 && rounded != 0L) {
            text.append('-');
        }
        final var power = POWERS_OF_TEN[decimals];
        text.append(rounded / power);
        if (decimals > 0) {
            text.append('.');
            final var fraction = Long.toString(rounded % power);
            for (var i = fraction.length(); i < decimals; i++) {
                text.append('0');
            }
            text.append(fraction);
        } else if (forceDot) {
            text.append(DOT_ZERO);
        }
    }

    /**
     * Converts the text of a number with an exponent into plain text with a decimal point.
     *
     * @param repr text of the number with an exponent, such as {@code 1.0E10}.
     * @return plain text, such as {@code 10000000000.0}.
     */
    private static String plain(final String repr) {
        final var result = new BigDecimal(repr).toPlainString();
        return result.indexOf('.') >= 0 ? result : result + DOT_ZERO;
    }
}
