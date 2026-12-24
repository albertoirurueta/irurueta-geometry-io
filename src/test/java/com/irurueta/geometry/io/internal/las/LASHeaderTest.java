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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.LASAttribute;
import com.irurueta.geometry.io.LASColorDepth;
import com.irurueta.geometry.io.LASVersion;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link LASHeader}, {@link LASFormat}, {@link LASAttribute} and {@link LASVersion}.
 */
class LASHeaderTest {

    /**
     * Record lengths of formats 0 to 10.
     */
    private static final int[] RECORD_LENGTHS = {20, 28, 26, 34, 57, 63, 30, 36, 38, 59, 67};

    /**
     * Number of points used in tests.
     */
    private static final int POINTS = 3;

    /**
     * Number of points that does not fit in 32 bits.
     */
    private static final long HUGE_COUNT = 5_000_000_000L;

    /**
     * Number of extra bytes used in tests.
     */
    private static final int EXTRA_BYTES = 4;

    /**
     * Scale of each axis used in tests.
     */
    private static final double[] SCALE = {0.01, 0.001, 0.5};

    /**
     * Offset of each axis used in tests.
     */
    private static final double[] OFFSET = {500000.0, 4500000.0, -10.0};

    /**
     * Minimum of each axis used in tests.
     */
    private static final double[] MIN = {500001.5, 4500002.5, -9.0};

    /**
     * Maximum of each axis used in tests.
     */
    private static final double[] MAX = {500010.5, 4500020.5, 12.0};

    /**
     * Offset of the minor version.
     */
    private static final int MINOR_OFFSET = 25;

    /**
     * Offset of the header size.
     */
    private static final int HEADER_SIZE_FIELD = 94;

    /**
     * Offset of the record format.
     */
    private static final int FORMAT_FIELD = 104;

    /**
     * Offset of the record length.
     */
    private static final int LENGTH_FIELD = 105;

    /**
     * Offset of the 32-bit count.
     */
    private static final int COUNT_FIELD = 107;

    /**
     * Offset of the offset to points.
     */
    private static final int POINTS_FIELD = 96;

    /**
     * Offset of the 64-bit count.
     */
    private static final int COUNT64_FIELD = 247;

    /**
     * Offset of the x scale.
     */
    private static final int SCALE_FIELD = 131;

    /**
     * Offset of the x offset.
     */
    private static final int OFFSET_FIELD = 155;

    /**
     * Offset of the bounds.
     */
    private static final int BOUNDS_FIELD = 179;

    /**
     * Value of the compressed bit 7.
     */
    private static final int LAZ7 = 0x80;

    /**
     * Value of the compressed bit 6.
     */
    private static final int LAZ6 = 0x40;

    /**
     * Minor version 3.
     */
    private static final int MINOR_3 = 3;

    /**
     * Minor version 4.
     */
    private static final int MINOR_4 = 4;

    /**
     * Record format 3.
     */
    private static final int FORMAT_3 = 3;

    /**
     * Record format 4.
     */
    private static final int FORMAT_4 = 4;

    /**
     * Record format 5.
     */
    private static final int FORMAT_5 = 5;

    /**
     * Record format 6.
     */
    private static final int FORMAT_6 = 6;

    /**
     * Record format 7.
     */
    private static final int FORMAT_7 = 7;

    /**
     * Record format 8.
     */
    private static final int FORMAT_8 = 8;

    /**
     * Record format 9.
     */
    private static final int FORMAT_9 = 9;

    /**
     * Record format 10.
     */
    private static final int FORMAT_10 = 10;

    /**
     * Offset of the GPS time in formats 1 and 3 to 5.
     */
    private static final int GPS_OFFSET_LEGACY = 20;

    /**
     * Offset of the GPS time in formats 6 to 10.
     */
    private static final int GPS_OFFSET_EXTENDED = 22;

    /**
     * Offset of the color in format 2.
     */
    private static final int COLOR_OFFSET_FORMAT_2 = 20;

    /**
     * Offset of the color in formats 3 and 5.
     */
    private static final int COLOR_OFFSET_GPS_LEGACY = 28;

    /**
     * Offset of the color in formats 7, 8 and 10.
     */
    private static final int COLOR_OFFSET_EXTENDED = 30;

    /**
     * Offset of the near infrared in formats 8 and 10.
     */
    private static final int NIR_OFFSET = 36;

    /**
     * Offset to the points that falls inside the header.
     */
    private static final int OFFSET_INSIDE_HEADER = 10;

    /**
     * Header size too short for version 1.4.
     */
    private static final int SHORT_HEADER_SIZE = 227;

    /**
     * Position of the global encoding field.
     */
    private static final int GLOBAL_ENCODING_FIELD = 6;

    /**
     * Number of attributes.
     */
    private static final int ATTRIBUTE_COUNT = 13;

    /**
     * Number of color depths.
     */
    private static final int COLOR_DEPTH_COUNT = 3;

    /**
     * Point count above the signed 32-bit range.
     */
    private static final long UNSIGNED_COUNT = 3_000_000_000L;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that every version from 1.0 to 1.4 is read with its header size.
     *
     * @param minor minor version.
     * @throws Exception if anything fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, MINOR_3, MINOR_4})
    void read_whenVersionIsSupported_readsVersionAndHeaderSize(final int minor) throws Exception {
        final var header = read(bytes(minor, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS));

        assertEquals(1, header.getVersionMajor());
        assertEquals(minor, header.getVersionMinor());
        assertEquals(LASFormat.headerSize(minor), header.getHeaderSize());
        assertEquals(header.getHeaderSize(), header.getOffsetToPoints());
        assertEquals(POINTS, header.getNumberOfPoints());
        assertFalse(header.isLaz());
    }

    /**
     * Checks that scales, offsets and bounds are read.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenHeaderIsValid_readsScalesOffsetsAndBounds() throws Exception {
        final var header = read(bytes(2, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS));

        assertArrayEquals(SCALE, header.getScale());
        assertArrayEquals(OFFSET, header.getOffset());
        assertArrayEquals(MIN, header.getMin());
        assertArrayEquals(MAX, header.getMax());
    }

    /**
     * Checks that every record format is read with its length and attributes.
     *
     * @param format record format.
     * @throws Exception if anything fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, FORMAT_3, FORMAT_4, FORMAT_5, FORMAT_6, FORMAT_7, FORMAT_8, FORMAT_9, FORMAT_10})
    void read_whenRecordFormatIsKnown_readsLengthAndCapabilities(final int format) throws Exception {
        final var header = read(bytes(4, format, RECORD_LENGTHS[format], POINTS, 0L, POINTS));

        assertEquals(format, header.getRecordFormat());
        assertEquals(RECORD_LENGTHS[format], header.getRecordLength());
        assertEquals(0, header.getExtraBytes());
        final var gps = format != 0 && format != 2;
        assertEquals(gps, header.hasGpsTime());
        assertEquals(gps ? (format >= FORMAT_6 ? GPS_OFFSET_EXTENDED : GPS_OFFSET_LEGACY) : -1,
                header.getGpsTimeOffset());
        final var color = format == 2 || format == FORMAT_3 || format == FORMAT_5 || format == FORMAT_7
                || format == FORMAT_8 || format == FORMAT_10;
        assertEquals(color, header.hasColor());
        final var expectedColor = switch (format) {
            case 2 -> COLOR_OFFSET_FORMAT_2;
            case FORMAT_3, FORMAT_5 -> COLOR_OFFSET_GPS_LEGACY;
            case FORMAT_7, FORMAT_8, FORMAT_10 -> COLOR_OFFSET_EXTENDED;
            default -> -1;
        };
        assertEquals(expectedColor, header.getColorOffset());
        final var nir = format == FORMAT_8 || format == FORMAT_10;
        assertEquals(nir, header.hasNir());
        assertEquals(nir ? NIR_OFFSET : -1, header.getNirOffset());
    }

    /**
     * Checks that the 32-bit count is used when it is not 0.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenVersion14HasLegacyCount_usesLegacyCount() throws Exception {
        final var header = read(bytes(4, 0, RECORD_LENGTHS[0], POINTS, HUGE_COUNT, POINTS));

        assertEquals(POINTS, header.getNumberOfPoints());
    }

    /**
     * Checks that the 64-bit count is used in version 1.4 when the 32-bit count is 0.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenVersion14HasZeroLegacyCount_uses64BitCount() throws Exception {
        final var header = read(bytes(4, 6, RECORD_LENGTHS[6], 0, POINTS, POINTS));

        assertEquals(POINTS, header.getNumberOfPoints());
    }

    /**
     * Checks that the 64-bit count is ignored before version 1.4.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenVersion12HasZeroLegacyCount_hasNoPoints() throws Exception {
        final var header = read(bytes(2, 0, RECORD_LENGTHS[0], 0, POINTS, 0));

        assertEquals(0, header.getNumberOfPoints());
    }

    /**
     * Checks that a count above the signed range is accepted when the file is long enough, as unsigned.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenCountIsAbove31BitsAndFileIsLongEnough_readsUnsignedCount() throws Exception {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], 0, 0L, 0);
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(COUNT_FIELD, (int) UNSIGNED_COUNT);
        final var file = new File(tempDir, "unsigned2.las");
        Files.write(file.toPath(), data);

        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var header = LASHeader.read(fileAccess, 3_000_000_000L * RECORD_LENGTHS[0] + data.length);

            assertEquals(UNSIGNED_COUNT, header.getNumberOfPoints());
        }
    }

    /**
     * Checks that bit 7 of the record format marks a LAZ file, and that its count is not checked.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenBit7IsSet_isLaz() throws Exception {
        final var header = read(bytes(2, 0 | LAZ7, RECORD_LENGTHS[0], HUGE_COUNT, 0L, POINTS));

        assertTrue(header.isLaz());
        assertEquals(0, header.getRecordFormat());
    }

    /**
     * Checks that bit 6 of the record format marks a LAZ file.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenBit6IsSet_isLaz() throws Exception {
        final var header = read(bytes(4, FORMAT_6 | LAZ6, RECORD_LENGTHS[FORMAT_6], POINTS, 0L, POINTS));

        assertTrue(header.isLaz());
        assertEquals(FORMAT_6, header.getRecordFormat());
    }

    /**
     * Checks that extra bytes make the record longer than its format.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void read_whenRecordHasExtraBytes_reportsThem() throws Exception {
        final var header = read(bytes(2, 1, RECORD_LENGTHS[1] + EXTRA_BYTES, POINTS, 0L, POINTS));

        assertEquals(RECORD_LENGTHS[1] + EXTRA_BYTES, header.getRecordLength());
        assertEquals(EXTRA_BYTES, header.getExtraBytes());
    }

    /**
     * Checks that a wrong signature is rejected.
     */
    @Test
    void read_whenSignatureIsWrong_throwsGeometryDataException() {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS);
        data[0] = 'X';

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that unknown versions are rejected.
     */
    @Test
    void read_whenVersionIsUnknown_throwsGeometryDataException() {
        final var minor = bytes(5, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS);
        final var major = bytes(2, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS);
        major[MINOR_OFFSET - 1] = 2;

        assertThrows(GeometryDataException.class, () -> read(minor));
        assertThrows(GeometryDataException.class, () -> read(major));
    }

    /**
     * Checks that an unknown record format is rejected.
     */
    @Test
    void read_whenRecordFormatIsUnknown_throwsGeometryDataException() {
        final var data = bytes(2, 11, RECORD_LENGTHS[10], POINTS, 0L, POINTS);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that a record shorter than its format is rejected.
     */
    @Test
    void read_whenRecordIsShorterThanItsFormat_throwsGeometryDataException() {
        final var data = bytes(2, 3, RECORD_LENGTHS[3] - 1, POINTS, 0L, POINTS);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that a scale of 0 or not finite is rejected.
     *
     * @param value scale value as a code: 0, 1 NaN, 2 infinity.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2})
    void read_whenScaleIsInvalid_throwsGeometryDataException(final int value) {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS);
        final var invalid = switch (value) {
            case 0 -> 0.0;
            case 1 -> Double.NaN;
            default -> Double.POSITIVE_INFINITY;
        };
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putDouble(SCALE_FIELD + Double.BYTES, invalid);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that points that end after the file are rejected.
     */
    @Test
    void read_whenPointsEndAfterTheFile_throwsGeometryDataException() {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], POINTS + 1, 0L, POINTS);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that an offset to the points after the file is rejected.
     */
    @Test
    void read_whenOffsetToPointsIsAfterTheFile_throwsGeometryDataException() {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS);
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(POINTS_FIELD, data.length + 1);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that a file without points is accepted when its offset to the points is after the file.
     *
     * @throws Exception if the header cannot be read.
     */
    @Test
    void read_whenNoPointsAndOffsetToPointsIsAfterTheFile_isAccepted() throws Exception {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], 0, 0L, 0);
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(POINTS_FIELD, data.length + 1);

        assertEquals(0L, read(data).getNumberOfPoints());
    }

    /**
     * Checks that an offset to the points inside the header is rejected.
     */
    @Test
    void read_whenOffsetToPointsIsInsideHeader_throwsGeometryDataException() {
        final var data = bytes(2, 0, RECORD_LENGTHS[0], 0, 0L, 0);
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(POINTS_FIELD, OFFSET_INSIDE_HEADER);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that a header size shorter than the version needs is rejected.
     */
    @Test
    void read_whenHeaderSizeIsTooShort_throwsGeometryDataException() {
        final var data = bytes(4, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS);
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putShort(HEADER_SIZE_FIELD, (short) SHORT_HEADER_SIZE);

        assertThrows(GeometryDataException.class, () -> read(data));
    }

    /**
     * Checks that a truncated header is rejected.
     */
    @Test
    void read_whenFileIsTruncated_throwsGeometryDataException() {
        final var data = bytes(4, 0, RECORD_LENGTHS[0], 0, 0L, 0);
        final var shortData = Arrays.copyOf(data, 100);
        final var shorter = Arrays.copyOf(data, 300);

        assertThrows(GeometryDataException.class, () -> read(shortData));
        assertThrows(GeometryDataException.class, () -> read(shorter));
    }

    /**
     * Checks that a header of version 1.2 can be written and read back.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void write_whenVersion12_canBeReadBack() throws Exception {
        final var header = new LASHeader(LASVersion.V1_2, 3, POINTS, SCALE, OFFSET, MIN, MAX);

        final var read = writeAndRead(header, POINTS);

        assertEquals(1, read.getVersionMajor());
        assertEquals(2, read.getVersionMinor());
        assertEquals(LASFormat.HEADER_SIZE_1_2, read.getHeaderSize());
        assertEquals(FORMAT_3, read.getRecordFormat());
        assertEquals(RECORD_LENGTHS[3], read.getRecordLength());
        assertEquals(POINTS, read.getNumberOfPoints());
        assertArrayEquals(SCALE, read.getScale());
        assertArrayEquals(OFFSET, read.getOffset());
        assertArrayEquals(MIN, read.getMin());
        assertArrayEquals(MAX, read.getMax());
        assertFalse(read.isLaz());
    }

    /**
     * Checks that a header of version 1.4 can be written and read back, with a count above 32 bits.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void write_whenVersion14AndFormat7_canBeReadBackWith64BitCount() throws Exception {
        final var header = new LASHeader(LASVersion.V1_4, 7, HUGE_COUNT, SCALE, OFFSET, MIN, MAX);

        final var buffer = ByteBuffer.allocate(LASFormat.HEADER_SIZE_1_4);
        header.write(buffer);
        assertEquals(LASFormat.HEADER_SIZE_1_4, buffer.position());
        assertEquals(0, buffer.order(ByteOrder.LITTLE_ENDIAN).getInt(COUNT_FIELD));
        assertEquals(HUGE_COUNT, buffer.getLong(COUNT64_FIELD));
        assertEquals(LASFormat.GLOBAL_ENCODING_WKT, buffer.getShort(GLOBAL_ENCODING_FIELD));
        final var data = buffer.array();

        final var file = new File(tempDir, "v14.las");
        Files.write(file.toPath(), data);
        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var read = LASHeader.read(fileAccess, HUGE_COUNT * RECORD_LENGTHS[7] + data.length);
            assertEquals(MINOR_4, read.getVersionMinor());
            assertEquals(FORMAT_7, read.getRecordFormat());
            assertEquals(HUGE_COUNT, read.getNumberOfPoints());
            assertTrue(read.hasColor());
        }
    }

    /**
     * Checks that a header of version 1.4 with a legacy format keeps the 32-bit count too.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void write_whenVersion14AndFormat1_writesLegacyCountToo() throws Exception {
        final var header = new LASHeader(LASVersion.V1_4, 1, POINTS, SCALE, OFFSET, MIN, MAX);

        final var read = writeAndRead(header, POINTS);

        assertEquals(POINTS, read.getNumberOfPoints());
        assertEquals(LASFormat.HEADER_SIZE_1_4, read.getHeaderSize());
    }

    /**
     * Checks that writing at a buffer position keeps the previous content.
     */
    @Test
    void write_whenBufferHasPosition_writesAtPosition() {
        final var header = new LASHeader(LASVersion.V1_2, 0, POINTS, SCALE, OFFSET, MIN, MAX);
        final var buffer = ByteBuffer.allocate(LASFormat.HEADER_SIZE_1_2 + 2);
        buffer.position(2);

        header.write(buffer);

        assertEquals(LASFormat.HEADER_SIZE_1_2 + 2, buffer.position());
        assertEquals('L', buffer.get(2));
        assertEquals(0, buffer.get(0));
    }

    /**
     * Checks that a header read of version 1.3 cannot be written.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void write_whenVersionIs13_throwsIllegalStateException() throws Exception {
        final var header = read(bytes(3, 0, RECORD_LENGTHS[0], POINTS, 0L, POINTS));
        final var buffer = ByteBuffer.allocate(LASFormat.HEADER_SIZE_1_4);

        assertThrows(IllegalStateException.class, () -> header.write(buffer));
    }

    /**
     * Checks that the constructor rejects an unknown record format.
     */
    @Test
    void constructor_whenRecordFormatIsUnknown_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> new LASHeader(LASVersion.V1_2, 11, POINTS, SCALE, OFFSET, MIN, MAX));
    }

    /**
     * Checks that the constructor rejects a negative count, or one that does not fit in LAS 1.2.
     */
    @Test
    void constructor_whenCountIsInvalid_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> new LASHeader(LASVersion.V1_4, 0, -1, SCALE, OFFSET, MIN, MAX));
        assertThrows(IllegalArgumentException.class,
                () -> new LASHeader(LASVersion.V1_2, 0, HUGE_COUNT, SCALE, OFFSET, MIN, MAX));
    }

    /**
     * Checks that the returned arrays are copies.
     */
    @Test
    void getScale_whenModified_doesNotChangeHeader() {
        final var header = new LASHeader(LASVersion.V1_2, 0, POINTS, SCALE, OFFSET, MIN, MAX);

        header.getScale()[0] = 1.0;
        header.getOffset()[0] = 1.0;
        header.getMin()[0] = 1.0;
        header.getMax()[0] = 1.0;

        assertArrayEquals(SCALE, header.getScale());
        assertArrayEquals(OFFSET, header.getOffset());
        assertArrayEquals(MIN, header.getMin());
        assertArrayEquals(MAX, header.getMax());
    }

    /**
     * Checks the names of the attributes and the values of the versions.
     */
    @Test
    void getAttributeName_whenCalled_returnsLowerCaseName() {
        assertEquals("intensity", LASAttribute.INTENSITY.getAttributeName());
        assertEquals("gps_time", LASAttribute.GPS_TIME.getAttributeName());
        assertEquals("edge_of_flight_line", LASAttribute.EDGE_OF_FLIGHT_LINE.getAttributeName());
        assertEquals(ATTRIBUTE_COUNT, LASAttribute.values().length);
        assertEquals(COLOR_DEPTH_COUNT, LASColorDepth.values().length);
        assertEquals(1, LASVersion.V1_4.getMajor());
        assertEquals(MINOR_4, LASVersion.V1_4.getMinor());
        assertEquals(2, LASVersion.V1_2.getMinor());
    }

    /**
     * Reads a header from bytes.
     *
     * @param data bytes of the whole file.
     * @return the header.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the header is invalid.
     */
    private LASHeader read(final byte[] data) throws IOException, GeometryDataException {
        final var file = new File(tempDir, "file" + System.nanoTime() + ".las");
        Files.write(file.toPath(), data);
        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            return LASHeader.read(fileAccess, data.length);
        }
    }

    /**
     * Writes a header followed by the room for its points, and reads it back.
     *
     * @param header header to write.
     * @param points number of points to leave room for.
     * @return the header read.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the header is invalid.
     */
    private LASHeader writeAndRead(final LASHeader header, final int points) throws IOException, GeometryDataException {
        final var buffer = ByteBuffer.allocate(header.getHeaderSize() + points * header.getRecordLength());
        header.write(buffer);
        return read(buffer.array());
    }

    /**
     * Builds the bytes of a file with a header and room for points.
     *
     * @param minor        minor version.
     * @param formatByte   record format byte.
     * @param recordLength record length.
     * @param count        32-bit count.
     * @param count64      64-bit count.
     * @param points       number of points to leave room for.
     * @return the bytes.
     */
    private static byte[] bytes(final int minor, final int formatByte, final int recordLength, final long count,
                                final long count64, final int points) {
        final var headerSize = LASFormat.headerSize(minor);
        final var data = new byte[headerSize + points * recordLength];
        final var buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN);
        data[0] = 'L';
        data[1] = 'A';
        data[2] = 'S';
        data[3] = 'F';
        data[MINOR_OFFSET - 1] = 1;
        data[MINOR_OFFSET] = (byte) minor;
        buffer.putShort(HEADER_SIZE_FIELD, (short) headerSize);
        buffer.putInt(POINTS_FIELD, headerSize);
        data[FORMAT_FIELD] = (byte) formatByte;
        buffer.putShort(LENGTH_FIELD, (short) recordLength);
        buffer.putInt(COUNT_FIELD, (int) count);
        if (minor >= MINOR_4) {
            buffer.putLong(COUNT64_FIELD, count64);
        }
        for (var i = 0; i < SCALE.length; i++) {
            buffer.putDouble(SCALE_FIELD + i * Double.BYTES, SCALE[i]);
            buffer.putDouble(OFFSET_FIELD + i * Double.BYTES, OFFSET[i]);
            buffer.putDouble(BOUNDS_FIELD + 2 * i * Double.BYTES, MAX[i]);
            buffer.putDouble(BOUNDS_FIELD + (2 * i + 1) * Double.BYTES, MIN[i]);
        }
        return data;
    }
}
