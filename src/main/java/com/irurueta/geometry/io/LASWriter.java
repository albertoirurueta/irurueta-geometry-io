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

import com.irurueta.geometry.io.internal.las.LASFormat;
import com.irurueta.geometry.io.internal.las.LASHeader;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.Set;

/**
 * Writes the points of a source as a LAS file (ASPRS), version 1.2 or 1.4.
 * <p>
 * The point data record format comes from the data. Version 1.2 (the default, the most compatible) uses format 0, 1
 * (attribute {@code gps_time}), 2 (colors) or 3 (both). Version 1.4 uses format 6, 7 (colors) or 8 (colors and the
 * attribute {@code nir}). With {@link LASVersion#V1_2}, the attribute {@code nir}, a classification above 31 or more
 * points than 32 bits hold make {@link #write()} throw a {@link GeometryDataException} that says to use
 * {@link LASVersion#V1_4}.
 * <p>
 * The offset of the header is the origin (see {@link PointCloudWriter}), and each coordinate is stored as
 * {@code round(value / scale)} in a 32-bit integer, where {@code value} is relative to the origin. A value that does
 * not fit makes {@link #write()} throw a {@link GeometryDataException} that says to use a larger scale. The header has
 * the bounds, the counts by return, {@code irurueta-geometry-io} and its version as the generating software, and the
 * creation date. Colors are 8-bit values multiplied by 257, so that they fill the 16-bit fields.
 * <p>
 * The attributes named like {@link LASAttribute#getAttributeName()} are held. Their values are rounded and clamped
 * to the range of their field (they are {@code float} values, so {@code gps_time} loses precision). Missing
 * attributes are written as 0. {@code classification_flags} and {@code scanner_channel} only exist in version 1.4.
 * Other attributes, normals and the alpha of colors are lost.
 * <p>
 * The points are written to a second temporary file before being copied to the output, because the counts by return
 * of the header are only known when all the points have been seen, and the output may be a stream. The temporary file
 * is deleted when writing ends, also after a failure.
 */
public class LASWriter extends PointCloudWriter {

    /**
     * Default version.
     */
    public static final LASVersion DEFAULT_VERSION = LASVersion.V1_2;

    /**
     * Default scale of the coordinates (1 mm).
     */
    public static final double DEFAULT_SCALE = 0.001;

    /**
     * Name of the software that is written in the header.
     */
    private static final String SOFTWARE = "irurueta-geometry-io";

    /**
     * Number of points that a 32-bit count holds.
     */
    private static final long MAX_UNSIGNED_INT = 0xFFFFFFFFL;

    /**
     * Highest classification of record formats 0 to 5.
     */
    private static final int MAX_LEGACY_CLASSIFICATION = 31;

    /**
     * Record format of version 1.4 without colors.
     */
    private static final int FORMAT_BASE = 6;

    /**
     * Record format of version 1.4 with colors.
     */
    private static final int FORMAT_COLORS = 7;

    /**
     * Record format of version 1.4 with colors and near infrared.
     */
    private static final int FORMAT_NIR = 8;

    /**
     * Number of axes.
     */
    private static final int AXES = 3;

    /**
     * Number of bytes of the text field of the generating software.
     */
    private static final int SOFTWARE_LENGTH = 32;

    /**
     * Offset in the header of the generating software.
     */
    private static final int SOFTWARE_OFFSET = 58;

    /**
     * Offset in the header of the day of the year of the creation date.
     */
    private static final int CREATION_DAY_OFFSET = 90;

    /**
     * Offset in the header of the year of the creation date.
     */
    private static final int CREATION_YEAR_OFFSET = 92;

    /**
     * Offset in the header of the five 32-bit counts by return of version 1.2.
     */
    private static final int LEGACY_RETURNS_OFFSET = 111;

    /**
     * Offset in the header of the fifteen 64-bit counts by return of version 1.4.
     */
    private static final int EXTENDED_RETURNS_OFFSET = 255;

    /**
     * Number of counts by return of version 1.2.
     */
    private static final int LEGACY_RETURNS = 5;

    /**
     * Number of counts by return of version 1.4.
     */
    private static final int EXTENDED_RETURNS = 15;

    /**
     * Multiplier that converts an 8-bit color value to a 16-bit one.
     */
    private static final int COLOR_FACTOR = 257;

    /**
     * Number of records converted and written at once.
     */
    private static final int BLOCK_POINTS = 4096;

    /**
     * Size of the buffer used to copy the points to the output.
     */
    private static final int COPY_BUFFER_SIZE = 65536;

    /**
     * Prefix of the temporary file of the points.
     */
    private static final String POINTS_PREFIX = "las-points-";

    /**
     * Suffix of the temporary file of the points.
     */
    private static final String POINTS_SUFFIX = ".tmp";

    /**
     * Maximum unsigned 16-bit value.
     */
    private static final int MAX_16_BITS = 0xFFFF;

    /**
     * Maximum unsigned 8-bit value.
     */
    private static final int MAX_8_BITS = 0xFF;

    /**
     * Maximum value of a 4-bit field.
     */
    private static final int MAX_4_BITS = 0x0F;

    /**
     * Maximum value of a 3-bit field.
     */
    private static final int MAX_3_BITS = 0x07;

    /**
     * Maximum value of the scanner channel (2 bits).
     */
    private static final int MAX_2_BITS = 0x03;

    /**
     * Shift of the number of returns in formats 6 to 10, and of the scanner channel.
     */
    private static final int SHIFT_4 = 4;

    /**
     * Shift of the number of returns in formats 0 to 5.
     */
    private static final int SHIFT_3 = 3;

    /**
     * Shift of the scan direction bit.
     */
    private static final int SHIFT_SCAN_DIRECTION = 6;

    /**
     * Shift of the edge of flight line bit.
     */
    private static final int SHIFT_EDGE = 7;

    /**
     * Offset in a record of the intensity.
     */
    private static final int INTENSITY_OFFSET = 12;

    /**
     * Offset in a record of the first flags byte.
     */
    private static final int FLAGS_OFFSET = 14;

    /**
     * Offset in a record of the second flags byte (classification in formats 0 to 5).
     */
    private static final int FLAGS_2_OFFSET = 15;

    /**
     * Offset in a record of the classification of formats 6 to 10, and of the scan angle rank of formats 0 to 5.
     */
    private static final int OFFSET_16 = 16;

    /**
     * Offset in a record of the user data.
     */
    private static final int USER_DATA_OFFSET = 17;

    /**
     * Offset in a record of the point source id of formats 0 to 5, and of the scan angle of formats 6 to 10.
     */
    private static final int OFFSET_18 = 18;

    /**
     * Offset in a record of the point source id of formats 6 to 10.
     */
    private static final int POINT_SOURCE_OFFSET_EXTENDED = 20;

    /**
     * Version to write.
     */
    private LASVersion version = DEFAULT_VERSION;

    /**
     * Scale of the coordinates.
     */
    private double scale = DEFAULT_SCALE;

    /**
     * Clock that gives the creation date.
     */
    private Clock clock = Clock.systemUTC();

    /**
     * Record format of the file being written.
     */
    private int recordFormat;

    /**
     * Temporary file with the points.
     */
    private File pointsFile;

    /**
     * Output of the temporary file with the points.
     */
    private OutputStream pointsOut;

    /**
     * Counts by return of the file being written.
     */
    private final long[] returnCounts = new long[EXTENDED_RETURNS];

    /**
     * Constructor to write into a file.
     *
     * @param reader loader to load a 3D file.
     * @param file   file where the points are written.
     */
    public LASWriter(final GeometryReader reader, final File file) {
        super(reader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param reader   loader to load a 3D file.
     * @param file     file where the points are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public LASWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader loader to load a 3D file.
     * @param stream stream where the points are written.
     */
    public LASWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param reader   loader to load a 3D file.
     * @param stream   stream where the points are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public LASWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
    }

    /**
     * Gets the version that is written.
     *
     * @return version (1.2 by default).
     */
    public LASVersion getVersion() {
        return version;
    }

    /**
     * Sets the version that is written.
     *
     * @param version version to be written.
     * @throws LockedException          if this writer is locked processing a file.
     * @throws IllegalArgumentException if the version is null.
     */
    public void setVersion(final LASVersion version) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (version == null) {
            throw new IllegalArgumentException("version is required");
        }
        this.version = version;
    }

    /**
     * Gets the scale of the coordinates: the size of one unit of the stored integers.
     *
     * @return scale (0.001 by default).
     */
    public double getScale() {
        return scale;
    }

    /**
     * Sets the scale of the coordinates. Each coordinate is stored as {@code round(value / scale)} in a 32-bit
     * integer, so a larger scale covers a larger extent with less resolution.
     *
     * @param scale scale, positive and finite.
     * @throws LockedException          if this writer is locked processing a file.
     * @throws IllegalArgumentException if the scale is not positive and finite.
     */
    public void setScale(final double scale) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!(scale > 0.0) || !Double.isFinite(scale)) {
            throw new IllegalArgumentException("scale must be positive and finite");
        }
        this.scale = scale;
    }

    /**
     * Loads the points and writes them.
     *
     * @throws GeometryDataException if loading fails, writing fails, a lost feature is found and this writer is strict,
     *                               or the points cannot be written in the requested version or with the scale.
     * @throws IOException           if an I/O error occurs, or the output file is the file read by the loader.
     * @throws NotReadyException     if a loader or an output has not been provided.
     * @throws LockedException       if this writer is locked processing a file.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        Arrays.fill(returnCounts, 0L);
        try {
            super.write();
        } finally {
            discardPoints();
        }
    }

    /**
     * Gets the features that this format holds besides points, transforms and colors: only extra attributes.
     *
     * @return held features.
     */
    @Override
    protected Set<GeometryFeature> getHeldFeatures() {
        return EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES);
    }

    /**
     * Indicates whether an attribute is held: the ones named like {@link LASAttribute}, except
     * {@code classification_flags} and {@code scanner_channel} in version 1.2.
     *
     * @param name name of the attribute.
     * @return true if the attribute is held.
     */
    @Override
    protected boolean holdsAttribute(final String name) {
        final var attribute = attributeOf(name);
        if (attribute == null) {
            return false;
        }
        return version == LASVersion.V1_4 || !isExtendedOnly(attribute);
    }

    /**
     * Chooses the record format, checks the limits of the version and prepares the temporary file of the points.
     * Nothing is written to the output until {@link #writeEnd(OutputStream, Summary)}.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws GeometryDataException if the points cannot be written in the version.
     * @throws IOException           if the temporary file cannot be created.
     */
    @Override
    protected void writeHeader(final OutputStream out, final Summary summary)
            throws GeometryDataException, IOException {
        final var attributes = summary.getAttributes();
        final var hasGps = attributes.containsKey(LASAttribute.GPS_TIME.getAttributeName());
        final var hasNir = attributes.containsKey(LASAttribute.NIR.getAttributeName());
        final var hasColors = summary.hasColors();
        if (version == LASVersion.V1_2) {
            if (hasNir) {
                throw new GeometryDataException("Attribute nir needs LAS 1.4: use LASVersion.V1_4");
            }
            if (summary.getPointCount() > MAX_UNSIGNED_INT) {
                throw new GeometryDataException("LAS 1.2 holds up to " + MAX_UNSIGNED_INT
                        + " points: use LASVersion.V1_4");
            }
            recordFormat = (hasGps ? 1 : 0) + (hasColors ? 2 : 0);
        } else if (hasNir) {
            recordFormat = FORMAT_NIR;
        } else {
            recordFormat = hasColors ? FORMAT_COLORS : FORMAT_BASE;
        }

        final var folder = getTemporaryFolder() != null ? getTemporaryFolder()
                : getFile() != null ? getFile().getAbsoluteFile().getParentFile() : null;
        pointsFile = File.createTempFile(POINTS_PREFIX, POINTS_SUFFIX, folder);
        pointsOut = new BufferedOutputStream(Files.newOutputStream(pointsFile.toPath()), COPY_BUFFER_SIZE);
    }

    /**
     * Converts the points of a chunk to records and stores them in the temporary file.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @param chunk   chunk of points whose missing data have been completed.
     * @throws GeometryDataException if a coordinate does not fit with the scale, or a classification needs version 1.4.
     * @throws IOException           if an I/O error occurs.
     */
    @Override
    protected void writePoints(final OutputStream out, final Summary summary, final DataChunk chunk)
            throws GeometryDataException, IOException {
        final var coords = chunk.getVerticesCoordinatesData();
        final var count = coords.length / AXES;
        final var recordLength = LASFormat.recordLength(recordFormat);
        final var extended = LASFormat.isExtended(recordFormat);
        final var colors = chunk.isColorDataAvailable() ? chunk.getColorData() : null;
        final var values = new float[LASAttribute.values().length][];
        final var components = new int[values.length];
        for (final var attribute : LASAttribute.values()) {
            final var found = chunk.getVertexAttribute(attribute.getAttributeName());
            if (found != null) {
                values[attribute.ordinal()] = found.getValues();
                components[attribute.ordinal()] = found.getComponents();
            }
        }

        final var block = new byte[Math.min(count, BLOCK_POINTS) * recordLength];
        final var buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_POINTS);
            Arrays.fill(block, 0, n * recordLength, (byte) 0);
            for (var i = 0; i < n; i++) {
                final var point = done + i;
                final var at = i * recordLength;
                for (var axis = 0; axis < AXES; axis++) {
                    buffer.putInt(at + axis * Integer.BYTES, toInteger(coords[point * AXES + axis]));
                }
                writeAttributes(buffer, at, point, values, components, extended);
                if (colors != null && LASFormat.hasColor(recordFormat)) {
                    final var colorAt = at + LASFormat.colorOffset(recordFormat);
                    for (var c = 0; c < AXES; c++) {
                        buffer.putShort(colorAt + c * Short.BYTES,
                                (short) (clamp(colors[point * AXES + c], 0, MAX_8_BITS) * COLOR_FACTOR));
                    }
                }
            }
            pointsOut.write(block, 0, n * recordLength);
            done += n;
        }
    }

    /**
     * Writes the header with the bounds, the counts by return and the creation date, and then copies the points.
     *
     * @param out     output.
     * @param summary totals found while staging the points.
     * @throws GeometryDataException if the header cannot be created.
     * @throws IOException           if an I/O error occurs.
     */
    @Override
    protected void writeEnd(final OutputStream out, final Summary summary) throws GeometryDataException, IOException {
        pointsOut.close();
        pointsOut = null;

        final var empty = summary.getPointCount() == 0;
        final var min = empty ? new double[AXES]
                : new double[]{summary.getMinX(), summary.getMinY(), summary.getMinZ()};
        final var max = empty ? new double[AXES]
                : new double[]{summary.getMaxX(), summary.getMaxY(), summary.getMaxZ()};
        final var steps = new double[]{scale, scale, scale};
        final var header = new LASHeader(version, recordFormat, summary.getPointCount(), steps, summary.getOrigin(),
                min, max);
        final var bytes = new byte[header.getHeaderSize()];
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        header.write(buffer);
        completeHeader(buffer);
        out.write(bytes);

        final var copy = new byte[COPY_BUFFER_SIZE];
        try (var in = new FileInputStream(pointsFile)) {
            int n;
            while ((n = in.read(copy)) > 0) {
                out.write(copy, 0, n);
            }
        }
    }

    /**
     * Sets the clock that gives the creation date of the header.
     *
     * @param clock clock to be used.
     */
    void setClock(final Clock clock) {
        this.clock = clock;
    }

    /**
     * Writes the attributes of a point into its record.
     *
     * @param buffer     buffer of records.
     * @param at         position of the record.
     * @param point      index of the point in the chunk.
     * @param values     values of each attribute by ordinal, or null.
     * @param components components of each attribute by ordinal.
     * @param extended   true for record formats 6 to 10.
     * @throws GeometryDataException if a value does not fit in version 1.2.
     */
    private void writeAttributes(final ByteBuffer buffer, final int at, final int point, final float[][] values,
                                 final int[] components, final boolean extended) throws GeometryDataException {
        final var intensity = clamp(value(values, components, LASAttribute.INTENSITY, point), 0, MAX_16_BITS);
        buffer.putShort(at + INTENSITY_OFFSET, (short) intensity);
        final var returnNumber = clamp(value(values, components, LASAttribute.RETURN_NUMBER, point), 0,
                extended ? MAX_4_BITS : MAX_3_BITS);
        final var returns = clamp(value(values, components, LASAttribute.NUMBER_OF_RETURNS, point), 0,
                extended ? MAX_4_BITS : MAX_3_BITS);
        final var classification = clamp(value(values, components, LASAttribute.CLASSIFICATION, point), 0,
                MAX_8_BITS);
        final var userData = clamp(value(values, components, LASAttribute.USER_DATA, point), 0, MAX_8_BITS);
        final var sourceId = clamp(value(values, components, LASAttribute.POINT_SOURCE_ID, point), 0, MAX_16_BITS);
        final var scanAngle = value(values, components, LASAttribute.SCAN_ANGLE, point);
        final var direction = clamp(value(values, components, LASAttribute.SCAN_DIRECTION, point), 0, 1);
        final var edge = clamp(value(values, components, LASAttribute.EDGE_OF_FLIGHT_LINE, point), 0, 1);

        if (returnNumber >= 1 && returnNumber <= (extended ? EXTENDED_RETURNS : LEGACY_RETURNS)) {
            returnCounts[returnNumber - 1]++;
        }
        buffer.put(at + USER_DATA_OFFSET, (byte) userData);
        if (extended) {
            buffer.put(at + FLAGS_OFFSET, (byte) (returnNumber | returns << SHIFT_4));
            final var flags = clamp(value(values, components, LASAttribute.CLASSIFICATION_FLAGS, point), 0,
                    MAX_4_BITS);
            final var channel = clamp(value(values, components, LASAttribute.SCANNER_CHANNEL, point), 0, MAX_2_BITS);
            buffer.put(at + FLAGS_2_OFFSET, (byte) (flags | channel << SHIFT_4 | direction << SHIFT_SCAN_DIRECTION
                    | edge << SHIFT_EDGE));
            buffer.put(at + OFFSET_16, (byte) classification);
            buffer.putShort(at + OFFSET_18, (short) clamp(scanAngle / LASFormat.SCAN_ANGLE_FACTOR, Short.MIN_VALUE,
                    Short.MAX_VALUE));
            buffer.putShort(at + POINT_SOURCE_OFFSET_EXTENDED, (short) sourceId);
            buffer.putDouble(at + LASFormat.gpsTimeOffset(recordFormat),
                    value(values, components, LASAttribute.GPS_TIME, point));
            if (LASFormat.hasNir(recordFormat)) {
                buffer.putShort(at + LASFormat.nirOffset(recordFormat),
                        (short) clamp(value(values, components, LASAttribute.NIR, point), 0, MAX_16_BITS));
            }
        } else {
            if (classification > MAX_LEGACY_CLASSIFICATION) {
                throw new GeometryDataException("Classification " + classification
                        + " needs LAS 1.4: use LASVersion.V1_4");
            }
            buffer.put(at + FLAGS_OFFSET, (byte) (returnNumber | returns << SHIFT_3 | direction << SHIFT_SCAN_DIRECTION
                    | edge << SHIFT_EDGE));
            buffer.put(at + FLAGS_2_OFFSET, (byte) classification);
            buffer.put(at + OFFSET_16, (byte) clamp(scanAngle, Byte.MIN_VALUE, Byte.MAX_VALUE));
            buffer.putShort(at + OFFSET_18, (short) sourceId);
            if (LASFormat.hasGpsTime(recordFormat)) {
                buffer.putDouble(at + LASFormat.gpsTimeOffset(recordFormat),
                        value(values, components, LASAttribute.GPS_TIME, point));
            }
        }
    }

    /**
     * Overwrites the generating software, the creation date and the counts by return of a header.
     *
     * @param buffer buffer with the header.
     */
    private void completeHeader(final ByteBuffer buffer) {
        final var info = BuildInfo.getInstance().getVersion();
        final var software = (info == null || info.isBlank() ? SOFTWARE : SOFTWARE + " " + info)
                .getBytes(StandardCharsets.US_ASCII);
        for (var i = 0; i < SOFTWARE_LENGTH; i++) {
            buffer.put(SOFTWARE_OFFSET + i, i < software.length ? software[i] : 0);
        }
        final var today = LocalDate.now(clock);
        buffer.putShort(CREATION_DAY_OFFSET, (short) today.getDayOfYear());
        buffer.putShort(CREATION_YEAR_OFFSET, (short) today.getYear());
        if (version == LASVersion.V1_2) {
            for (var i = 0; i < LEGACY_RETURNS; i++) {
                buffer.putInt(LEGACY_RETURNS_OFFSET + i * Integer.BYTES, (int) returnCounts[i]);
            }
        } else {
            for (var i = 0; i < EXTENDED_RETURNS; i++) {
                buffer.putLong(EXTENDED_RETURNS_OFFSET + i * Long.BYTES, returnCounts[i]);
            }
        }
    }

    /**
     * Converts a coordinate relative to the origin to the integer that is stored.
     *
     * @param coordinate coordinate relative to the origin.
     * @return stored integer.
     * @throws GeometryDataException if it does not fit in 32 bits.
     */
    private int toInteger(final float coordinate) throws GeometryDataException {
        final var rounded = Math.round(coordinate / scale);
        if (rounded < Integer.MIN_VALUE || rounded > Integer.MAX_VALUE) {
            throw new GeometryDataException("Coordinate " + coordinate + " does not fit in 32 bits with scale " + scale
                    + ": use a larger scale");
        }
        return (int) rounded;
    }

    /**
     * Closes and deletes the temporary file of the points.
     *
     * @throws IOException if the file cannot be deleted.
     */
    private void discardPoints() throws IOException {
        try {
            if (pointsOut != null) {
                pointsOut.close();
            }
        } finally {
            pointsOut = null;
            if (pointsFile != null) {
                final var file = pointsFile;
                pointsFile = null;
                Files.deleteIfExists(file.toPath());
            }
        }
    }

    /**
     * Gets the value of an attribute of a point.
     *
     * @param values     values of each attribute by ordinal, null when the chunk lacks it.
     * @param components components of each attribute by ordinal.
     * @param attribute  attribute.
     * @param point      index of the point.
     * @return value, or 0 when the chunk lacks the attribute.
     */
    private static float value(final float[][] values, final int[] components, final LASAttribute attribute,
                               final int point) {
        final var array = values[attribute.ordinal()];
        return array != null ? array[point * components[attribute.ordinal()]] : 0.0f;
    }

    /**
     * Rounds a value and clamps it to a range.
     *
     * @param value value to be converted, where NaN is 0.
     * @param min   minimum.
     * @param max   maximum.
     * @return converted value.
     */
    private static int clamp(final float value, final int min, final int max) {
        if (Float.isNaN(value)) {
            return 0;
        }
        return (int) Math.max(min, Math.min(max, Math.round((double) value)));
    }

    /**
     * Finds the LAS attribute with a name.
     *
     * @param name name of the attribute.
     * @return attribute, or null if there is none.
     */
    private static LASAttribute attributeOf(final String name) {
        for (final var attribute : LASAttribute.values()) {
            if (attribute.getAttributeName().equals(name)) {
                return attribute;
            }
        }
        return null;
    }

    /**
     * Indicates whether an attribute only exists in record formats 6 to 10.
     *
     * @param attribute attribute.
     * @return true if it is {@code classification_flags} or {@code scanner_channel}.
     */
    private static boolean isExtendedOnly(final LASAttribute attribute) {
        return attribute == LASAttribute.CLASSIFICATION_FLAGS || attribute == LASAttribute.SCANNER_CHANNEL;
    }
}
