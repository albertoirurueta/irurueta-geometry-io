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
package com.irurueta.geometry.io.internal.las;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.LASVersion;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Arrays;

/**
 * Header of a LAS file (versions 1.0 to 1.4).
 * <p>
 * It is read from a file with {@link #read(AbstractFileAccess, long)}, and it is written with
 * {@link #write(ByteBuffer)} in version 1.2 or 1.4. It holds only what loaders and writers need: variable length
 * records, waveform data and coordinate reference systems are not interpreted.
 * <p>
 * Coordinates are stored as 32-bit integers, and the real value is {@code integer * scale + offset} for each axis.
 */
public final class LASHeader {

    /**
     * Number of axes.
     */
    private static final int AXES = 3;

    /**
     * Length in bytes of the generating software field.
     */
    private static final int SOFTWARE_LENGTH = 32;

    /**
     * Length in bytes of the system identifier field.
     */
    private static final int SYSTEM_ID_LENGTH = 32;

    /**
     * Name written as generating software.
     */
    private static final String SOFTWARE = "irurueta-geometry-io";

    /**
     * Mask that converts an {@code int} read as unsigned to a {@code long}.
     */
    private static final long UNSIGNED_INT_MASK = 0xFFFFFFFFL;

    /**
     * Largest value of an unsigned 32-bit integer.
     */
    private static final long MAX_UNSIGNED_INT = 0xFFFFFFFFL;

    /**
     * Mask that converts a {@code short} read as unsigned to an {@code int}.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xFFFF;

    /**
     * Mask that converts a {@code byte} read as unsigned to an {@code int}.
     */
    private static final int UNSIGNED_BYTE_MASK = 0xFF;

    /**
     * Offset of the major version.
     */
    private static final int VERSION_MAJOR_OFFSET = 24;

    /**
     * Offset of the minor version.
     */
    private static final int VERSION_MINOR_OFFSET = 25;

    /**
     * Offset of the system identifier.
     */
    private static final int SYSTEM_ID_OFFSET = 26;

    /**
     * Offset of the generating software.
     */
    private static final int SOFTWARE_OFFSET = 58;

    /**
     * Offset of the day of the year of creation.
     */
    private static final int CREATION_DAY_OFFSET = 90;

    /**
     * Offset of the year of creation.
     */
    private static final int CREATION_YEAR_OFFSET = 92;

    /**
     * Offset of the header size.
     */
    private static final int HEADER_SIZE_OFFSET = 94;

    /**
     * Offset of the offset to the point data.
     */
    private static final int POINT_DATA_OFFSET = 96;

    /**
     * Offset of the number of variable length records.
     */
    private static final int NUMBER_OF_VLRS_OFFSET = 100;

    /**
     * Offset of the point data record format.
     */
    private static final int RECORD_FORMAT_OFFSET = 104;

    /**
     * Offset of the point data record length.
     */
    private static final int RECORD_LENGTH_OFFSET = 105;

    /**
     * Offset of the legacy (32-bit) number of points.
     */
    private static final int LEGACY_COUNT_OFFSET = 107;

    /**
     * Offset of the scale factors.
     */
    private static final int SCALE_OFFSET = 131;

    /**
     * Offset of the coordinate offsets.
     */
    private static final int OFFSET_OFFSET = 155;

    /**
     * Offset of the bounds (max x, min x, max y, min y, max z, min z).
     */
    private static final int BOUNDS_OFFSET = 179;

    /**
     * Offset of the global encoding.
     */
    private static final int GLOBAL_ENCODING_OFFSET = 6;

    /**
     * Offset of the 64-bit number of points (version 1.4).
     */
    private static final int EXTENDED_COUNT_OFFSET = 247;

    /**
     * Number of the file format major version.
     */
    private static final int MAJOR_VERSION = 1;

    /**
     * Version 1.4 minor number.
     */
    private static final int MINOR_1_4 = 4;

    /**
     * Version 1.2 minor number.
     */
    private static final int MINOR_1_2 = 2;

    /**
     * Major number of the version.
     */
    private int versionMajor;

    /**
     * Minor number of the version.
     */
    private int versionMinor;

    /**
     * Size of the header in bytes.
     */
    private int headerSize;

    /**
     * Point data record format (0 to 10).
     */
    private int recordFormat;

    /**
     * Point data record length in bytes.
     */
    private int recordLength;

    /**
     * Offset in bytes from the start of the file to the first point.
     */
    private long offsetToPoints;

    /**
     * Number of points.
     */
    private long numberOfPoints;

    /**
     * True when the file is compressed (LAZ).
     */
    private boolean laz;

    /**
     * Scale of each axis.
     */
    private double[] scale = new double[AXES];

    /**
     * Offset of each axis.
     */
    private double[] offset = new double[AXES];

    /**
     * Minimum of each axis.
     */
    private double[] min = new double[AXES];

    /**
     * Maximum of each axis.
     */
    private double[] max = new double[AXES];

    /**
     * Constructor used to write a header. The record has no extra bytes, and the points start right after the header.
     *
     * @param version        version to write.
     * @param recordFormat   point data record format (0 to 10).
     * @param numberOfPoints number of points.
     * @param scale          scale of x, y and z.
     * @param offset         offset of x, y and z.
     * @param min            minimum of x, y and z.
     * @param max            maximum of x, y and z.
     * @throws IllegalArgumentException if the record format is unknown, the number of points is negative, or a
     *                                  version 1.2 file would hold more points than a 32-bit count.
     */
    public LASHeader(final LASVersion version, final int recordFormat, final long numberOfPoints, final double[] scale,
              final double[] offset, final double[] min, final double[] max) {
        if (!LASFormat.isValidRecordFormat(recordFormat)) {
            throw new IllegalArgumentException("Unknown record format " + recordFormat);
        }
        if (numberOfPoints < 0 || (version == LASVersion.V1_2 && numberOfPoints > MAX_UNSIGNED_INT)) {
            throw new IllegalArgumentException("Invalid number of points " + numberOfPoints);
        }
        versionMajor = version.getMajor();
        versionMinor = version.getMinor();
        headerSize = LASFormat.headerSize(versionMinor);
        this.recordFormat = recordFormat;
        recordLength = LASFormat.recordLength(recordFormat);
        offsetToPoints = headerSize;
        this.numberOfPoints = numberOfPoints;
        this.scale = scale.clone();
        this.offset = offset.clone();
        this.min = min.clone();
        this.max = max.clone();
    }

    /**
     * Constructor used to read a header.
     */
    private LASHeader() {
    }

    /**
     * Reads the header of a LAS file from its start.
     *
     * @param fileAccess file access to the file. It is moved to the start of the file, and left after the header.
     * @param fileLength length of the file in bytes. It is used to check the number of points, unless the file is
     *                   compressed.
     * @return the header.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the signature is wrong, the version or the record format is unknown, the record
     *                               is shorter than its format, a scale is 0 or not finite, or the points would end
     *                               after the end of the file.
     */
    public static LASHeader read(final AbstractFileAccess fileAccess, final long fileLength)
            throws IOException, GeometryDataException {
        fileAccess.seek(0);
        final var first = readBytes(fileAccess, LASFormat.HEADER_SIZE_1_2);
        for (var i = 0; i < LASFormat.SIGNATURE.length; i++) {
            if (first[i] != LASFormat.SIGNATURE[i]) {
                throw new GeometryDataException("Not a LAS file: wrong signature");
            }
        }

        final var major = first[VERSION_MAJOR_OFFSET] & UNSIGNED_BYTE_MASK;
        final var minor = first[VERSION_MINOR_OFFSET] & UNSIGNED_BYTE_MASK;
        if (major != MAJOR_VERSION || minor > LASFormat.MAX_MINOR_VERSION) {
            throw new GeometryDataException("Unknown LAS version " + major + "." + minor);
        }

        final var expectedSize = LASFormat.headerSize(minor);
        final var bytes = Arrays.copyOf(first, expectedSize);
        if (expectedSize > first.length) {
            final var rest = readBytes(fileAccess, expectedSize - first.length);
            System.arraycopy(rest, 0, bytes, first.length, rest.length);
        }
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);

        final var header = new LASHeader();
        header.versionMajor = major;
        header.versionMinor = minor;
        header.headerSize = buffer.getShort(HEADER_SIZE_OFFSET) & UNSIGNED_SHORT_MASK;
        if (header.headerSize < expectedSize) {
            throw new GeometryDataException("LAS header size " + header.headerSize + " is shorter than "
                    + expectedSize);
        }
        header.offsetToPoints = buffer.getInt(POINT_DATA_OFFSET) & UNSIGNED_INT_MASK;

        final var formatByte = bytes[RECORD_FORMAT_OFFSET] & UNSIGNED_BYTE_MASK;
        header.laz = (formatByte & (LASFormat.LAZ_BIT_7 | LASFormat.LAZ_BIT_6)) != 0;
        header.recordFormat = formatByte & LASFormat.RECORD_FORMAT_MASK;
        if (!LASFormat.isValidRecordFormat(header.recordFormat)) {
            throw new GeometryDataException("Unknown LAS record format " + header.recordFormat);
        }
        header.recordLength = buffer.getShort(RECORD_LENGTH_OFFSET) & UNSIGNED_SHORT_MASK;
        if (header.recordLength < LASFormat.recordLength(header.recordFormat)) {
            throw new GeometryDataException("LAS record length " + header.recordLength + " is shorter than the "
                    + LASFormat.recordLength(header.recordFormat) + " bytes of record format " + header.recordFormat);
        }

        header.numberOfPoints = buffer.getInt(LEGACY_COUNT_OFFSET) & UNSIGNED_INT_MASK;
        if (minor >= MINOR_1_4 && header.numberOfPoints == 0) {
            header.numberOfPoints = buffer.getLong(EXTENDED_COUNT_OFFSET);
        }
        if (header.numberOfPoints < 0) {
            throw new GeometryDataException("Invalid number of LAS points");
        }

        for (var i = 0; i < AXES; i++) {
            header.scale[i] = buffer.getDouble(SCALE_OFFSET + i * Double.BYTES);
            header.offset[i] = buffer.getDouble(OFFSET_OFFSET + i * Double.BYTES);
            if (header.scale[i] == 0.0 || !Double.isFinite(header.scale[i])) {
                throw new GeometryDataException("Invalid LAS scale " + header.scale[i]);
            }
            header.max[i] = buffer.getDouble(BOUNDS_OFFSET + 2 * i * Double.BYTES);
            header.min[i] = buffer.getDouble(BOUNDS_OFFSET + (2 * i + 1) * Double.BYTES);
        }

        if (!header.laz) {
            header.checkPointsFitInFile(fileLength);
        }
        return header;
    }

    /**
     * Gets the size of the header in bytes.
     *
     * @return header size.
     */
    public int getHeaderSize() {
        return headerSize;
    }

    /**
     * Gets the point data record format.
     *
     * @return record format (0 to 10).
     */
    public int getRecordFormat() {
        return recordFormat;
    }

    /**
     * Gets the length in bytes of each point data record, extra bytes included.
     *
     * @return record length.
     */
    public int getRecordLength() {
        return recordLength;
    }

    /**
     * Gets the offset in bytes from the start of the file to the first point.
     *
     * @return offset to the points.
     */
    public long getOffsetToPoints() {
        return offsetToPoints;
    }

    /**
     * Gets the number of points. It is the 64-bit count of version 1.4 when the 32-bit count is 0.
     *
     * @return number of points.
     */
    public long getNumberOfPoints() {
        return numberOfPoints;
    }

    /**
     * Indicates whether the file is compressed (LAZ), because bit 7 or bit 6 of the record format byte is set.
     *
     * @return true if it is LAZ.
     */
    public boolean isLaz() {
        return laz;
    }

    /**
     * Gets the scale of x, y and z.
     *
     * @return copy of the scales.
     */
    public double[] getScale() {
        return scale.clone();
    }

    /**
     * Gets the offset of x, y and z.
     *
     * @return copy of the offsets.
     */
    public double[] getOffset() {
        return offset.clone();
    }

    /**
     * Indicates whether the record format has GPS time.
     *
     * @return true if it has it.
     */
    public boolean hasGpsTime() {
        return LASFormat.hasGpsTime(recordFormat);
    }

    /**
     * Indicates whether the record format has red, green and blue.
     *
     * @return true if it has them.
     */
    public boolean hasColor() {
        return LASFormat.hasColor(recordFormat);
    }

    /**
     * Indicates whether the record format has near infrared.
     *
     * @return true if it has it.
     */
    public boolean hasNir() {
        return LASFormat.hasNir(recordFormat);
    }

    /**
     * Gets the offset of the GPS time in a record.
     *
     * @return offset in bytes, or -1 if the format has no GPS time.
     */
    public int getGpsTimeOffset() {
        return LASFormat.gpsTimeOffset(recordFormat);
    }

    /**
     * Gets the offset of the red value in a record (green and blue follow).
     *
     * @return offset in bytes, or -1 if the format has no colour.
     */
    public int getColorOffset() {
        return LASFormat.colorOffset(recordFormat);
    }

    /**
     * Gets the offset of the near infrared in a record.
     *
     * @return offset in bytes, or -1 if the format has no near infrared.
     */
    public int getNirOffset() {
        return LASFormat.nirOffset(recordFormat);
    }

    /**
     * Writes this header, of version 1.2 or 1.4, at the current position of a buffer. The byte order of the buffer
     * is set to little endian. The 1.4 header uses the 32-bit count too when the format is 0 to 5 and the count
     * fits, and the number of points by return is 0.
     *
     * @param buffer buffer to write to. It needs {@link #getHeaderSize()} remaining bytes.
     * @throws IllegalStateException if this header is not of version 1.2 or 1.4.
     */
    public void write(final ByteBuffer buffer) {
        if (versionMajor != MAJOR_VERSION || (versionMinor != MINOR_1_2 && versionMinor != MINOR_1_4)) {
            throw new IllegalStateException("Only LAS 1.2 and 1.4 can be written");
        }
        buffer.order(ByteOrder.LITTLE_ENDIAN);
        final var start = buffer.position();
        final var out = buffer.slice().order(ByteOrder.LITTLE_ENDIAN);
        out.put(new byte[headerSize]);

        for (var i = 0; i < LASFormat.SIGNATURE.length; i++) {
            out.put(i, LASFormat.SIGNATURE[i]);
        }
        final var extended = versionMinor == MINOR_1_4;
        if (extended && LASFormat.isExtended(recordFormat)) {
            out.putShort(GLOBAL_ENCODING_OFFSET, (short) LASFormat.GLOBAL_ENCODING_WKT);
        }
        out.put(VERSION_MAJOR_OFFSET, (byte) versionMajor);
        out.put(VERSION_MINOR_OFFSET, (byte) versionMinor);
        putText(out, SYSTEM_ID_OFFSET, SYSTEM_ID_LENGTH, "");
        putText(out, SOFTWARE_OFFSET, SOFTWARE_LENGTH, SOFTWARE);
        final var today = LocalDate.now(ZoneOffset.UTC);
        out.putShort(CREATION_DAY_OFFSET, (short) today.getDayOfYear());
        out.putShort(CREATION_YEAR_OFFSET, (short) today.getYear());
        out.putShort(HEADER_SIZE_OFFSET, (short) headerSize);
        out.putInt(POINT_DATA_OFFSET, (int) offsetToPoints);
        out.putInt(NUMBER_OF_VLRS_OFFSET, 0);
        out.put(RECORD_FORMAT_OFFSET, (byte) recordFormat);
        out.putShort(RECORD_LENGTH_OFFSET, (short) recordLength);

        final var legacyCount = numberOfPoints <= MAX_UNSIGNED_INT
                && (!extended || !LASFormat.isExtended(recordFormat)) ? numberOfPoints : 0;
        out.putInt(LEGACY_COUNT_OFFSET, (int) legacyCount);
        // the number of points by return is left at 0

        for (var i = 0; i < AXES; i++) {
            out.putDouble(SCALE_OFFSET + i * Double.BYTES, scale[i]);
            out.putDouble(OFFSET_OFFSET + i * Double.BYTES, offset[i]);
            out.putDouble(BOUNDS_OFFSET + 2 * i * Double.BYTES, max[i]);
            out.putDouble(BOUNDS_OFFSET + (2 * i + 1) * Double.BYTES, min[i]);
        }
        if (extended) {
            out.putLong(EXTENDED_COUNT_OFFSET, numberOfPoints);
        }
        buffer.position(start + headerSize);
    }

    /**
     * Gets the major number of the version.
     *
     * @return major number.
     */
    int getVersionMajor() {
        return versionMajor;
    }

    /**
     * Gets the minor number of the version.
     *
     * @return minor number.
     */
    int getVersionMinor() {
        return versionMinor;
    }

    /**
     * Gets the number of extra bytes at the end of each record.
     *
     * @return extra bytes (0 when the record has the length of its format).
     */
    int getExtraBytes() {
        return recordLength - LASFormat.recordLength(recordFormat);
    }

    /**
     * Gets the minimum of x, y and z stored in the header.
     *
     * @return copy of the minimum.
     */
    double[] getMin() {
        return min.clone();
    }

    /**
     * Gets the maximum of x, y and z stored in the header.
     *
     * @return copy of the maximum.
     */
    double[] getMax() {
        return max.clone();
    }

    /**
     * Checks that the points do not end after the end of the file.
     *
     * @param fileLength length of the file in bytes.
     * @throws GeometryDataException if the points would end after the file.
     */
    private void checkPointsFitInFile(final long fileLength) throws GeometryDataException {
        if (offsetToPoints >= headerSize && numberOfPoints == 0) {
            // a file without points has no point data that could end after the file
            return;
        }
        if (offsetToPoints < headerSize || offsetToPoints > fileLength
                || numberOfPoints > (fileLength - offsetToPoints) / recordLength) {
            throw new GeometryDataException("LAS points end after the end of the file");
        }
    }

    /**
     * Reads a number of bytes.
     *
     * @param fileAccess file access to read from.
     * @param length number of bytes to read.
     * @return the bytes.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the file ends before.
     */
    private static byte[] readBytes(final AbstractFileAccess fileAccess, final int length)
            throws IOException, GeometryDataException {
        final var bytes = new byte[length];
        var read = 0;
        while (read < length) {
            final var n = fileAccess.read(bytes, read, length - read);
            if (n <= 0) {
                throw new GeometryDataException("Truncated LAS header");
            }
            read += n;
        }
        return bytes;
    }

    /**
     * Writes a text in a fixed length field, padded with zeros.
     *
     * @param out    buffer to write to.
     * @param at     absolute position of the field.
     * @param length length of the field.
     * @param text   ASCII text.
     */
    private static void putText(final ByteBuffer out, final int at, final int length, final String text) {
        final var bytes = text.getBytes(StandardCharsets.US_ASCII);
        for (var i = 0; i < Math.min(length, bytes.length); i++) {
            out.put(at + i, bytes[i]);
        }
    }
}
