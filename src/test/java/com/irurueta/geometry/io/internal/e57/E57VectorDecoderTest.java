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
package com.irurueta.geometry.io.internal.e57;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link E57VectorDecoder}.
 */
class E57VectorDecoderTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 2026;

    /**
     * Page size of the generated files.
     */
    private static final int PAGE_SIZE = 64;

    /**
     * Length of the header of the E57 file.
     */
    private static final int FILE_HEADER = 48;

    /**
     * Number of records of the small tests.
     */
    private static final int RECORDS = 40;

    /**
     * Number of records of the test that crosses many pages.
     */
    private static final int MANY_RECORDS = 500;

    /**
     * Delta of floating point comparisons.
     */
    private static final double DELTA = 1e-12;

    /**
     * Scale of the scaled integers.
     */
    private static final double SCALE = 0.001;

    /**
     * Offset of the scaled integers.
     */
    private static final double OFFSET = 100.0;

    /**
     * Minimum of the integer fields.
     */
    private static final long MINIMUM = -20;

    /**
     * Maximum of the 8-bit integer fields.
     */
    private static final long MAXIMUM_8 = 235;

    /**
     * Length of the long streams of the pending values test.
     */
    private static final int LONG_STREAM = 65000;

    /**
     * Number of packets of the pending values test.
     */
    private static final int LONG_PACKETS = 3;

    /**
     * Number of records announced by the tests that fail.
     */
    private static final int ANNOUNCED = 1000;

    /**
     * Bytes of a 32-bit value.
     */
    private static final int INT_BYTES = 4;

    /**
     * Bits in a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Bits in a long integer.
     */
    private static final int LONG_BITS = 64;

    /**
     * Minimum of the integer fields with a limited width.
     */
    private static final long SMALL_MINIMUM = 5L;

    /**
     * Bytes needed to pack four values of twelve bits.
     */
    private static final int TWELVE_BITS_STREAM_LENGTH = 6;

    /**
     * Records stored in each packet of the many packets test.
     */
    private static final int PACKET_RECORDS = 50;

    /**
     * Records requested on each read call.
     */
    private static final int BLOCK_SIZE = 7;

    /**
     * Packet type that does not exist.
     */
    private static final int UNKNOWN_PACKET_TYPE = 7;

    /**
     * Value that makes a packet longer than its section.
     */
    private static final int OVERSIZED_LENGTH_BYTE = 0xFF;

    /**
     * Value that makes a stream longer than its packet.
     */
    private static final int OVERSIZED_STREAM_BYTE = 0x7F;

    /**
     * Section id that does not exist.
     */
    private static final int WRONG_SECTION_ID = 9;

    /**
     * Offset of the section length in the section header.
     */
    private static final int LENGTH_OFFSET = 8;

    /**
     * Offset of the data offset in the section header.
     */
    private static final int DATA_OFFSET_OFFSET = 16;

    /**
     * Section length shorter than its header.
     */
    private static final long TOO_SHORT_LENGTH = 4;

    /**
     * Data offset outside of the section.
     */
    private static final long OUTSIDE_DATA_OFFSET = 10;

    /**
     * Offset of the stream count in a data packet.
     */
    private static final int STREAM_COUNT_OFFSET = 4;

    /**
     * Length of an index packet.
     */
    private static final int INDEX_PACKET_LENGTH = 16;

    /**
     * Length field (length minus one) of an index packet.
     */
    private static final int INDEX_PACKET_LENGTH_FIELD = 15;

    /**
     * Length of an empty packet.
     */
    private static final int EMPTY_PACKET_LENGTH = 8;

    /**
     * Length field (length minus one) of an empty packet.
     */
    private static final int EMPTY_PACKET_LENGTH_FIELD = 7;


    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that single precision floats are decoded.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenSingleFloats_returnsValues() throws Exception {
        final var field = new E57Field("f", E57Field.Kind.FLOAT, false, 0, 0, 1, 0);
        final var expected = new double[]{1.5, -2.25, 1e10f, 0.0};
        final var bytes = ByteBuffer.allocate(expected.length * INT_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var v : expected) {
            bytes.putFloat((float) v);
        }
        final var values = readAll(List.of(field), expected.length, PAGE_SIZE, dataPacket(bytes.array()));
        assertArrayEquals(expected, values[0], DELTA);
    }

    /**
     * Checks that double precision floats are decoded.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenDoubleFloats_returnsValues() throws Exception {
        final var field = new E57Field("f", E57Field.Kind.FLOAT, true, 0, 0, 1, 0);
        final var expected = new double[]{1.5e300, -2.25, Math.PI};
        final var bytes = ByteBuffer.allocate(expected.length * BYTE_BITS).order(ByteOrder.LITTLE_ENDIAN);
        for (final var v : expected) {
            bytes.putDouble(v);
        }
        final var values = readAll(List.of(field), expected.length, PAGE_SIZE, dataPacket(bytes.array()));
        assertArrayEquals(expected, values[0], 0.0);
    }

    /**
     * Checks that integers are decoded adding the minimum.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenIntegers_addsMinimum() throws Exception {
        final var field = new E57Field("i", E57Field.Kind.INTEGER, false, MINIMUM, MAXIMUM_8, 1, 0);
        final var raws = new long[]{0, 1, 5, 255};
        final var values = readAll(List.of(field), raws.length, PAGE_SIZE, dataPacket(pack(raws, BYTE_BITS)));
        assertArrayEquals(new double[]{-20, -19, -15, 235}, values[0], 0.0);
    }

    /**
     * Checks that scaled integers are decoded with the scale and the offset.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenScaledIntegers_appliesScaleAndOffset() throws Exception {
        final var field = new E57Field("s", E57Field.Kind.SCALED_INTEGER, false, 0, 4095, SCALE, OFFSET);
        final var raws = new long[]{0, 1, 1000, 4095};
        final var values = readAll(List.of(field), raws.length, PAGE_SIZE, dataPacket(pack(raws, 12)));
        assertArrayEquals(new double[]{100.0, 100.001, 101.0, 104.095}, values[0], DELTA);
    }

    /**
     * Checks packed integers of several widths, including a field of 0 bits.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPackedIntegersOfSeveralWidths_returnsValues() throws Exception {
        final var random = new Random(SEED);
        final var widths = new int[]{0, 1, 7, 12, 33, 64};
        for (final var bits : widths) {
            final var minimum = bits == LONG_BITS ? Long.MIN_VALUE : SMALL_MINIMUM;
            final var maximum = bits == LONG_BITS ? Long.MAX_VALUE : minimum + (bits == 0 ? 0 : (1L << bits) - 1);
            final var field = new E57Field("i", E57Field.Kind.INTEGER, false, minimum, maximum, 1, 0);
            assertEquals(bits, field.bits());
            final var raws = new long[RECORDS];
            final var expected = new double[RECORDS];
            for (var i = 0; i < raws.length; i++) {
                raws[i] = bits == 0 ? 0
                        : bits == LONG_BITS ? random.nextLong() : random.nextLong() & ((1L << bits) - 1);
                expected[i] = (double) (minimum + raws[i]);
            }
            final var values = readAll(List.of(field), RECORDS, PAGE_SIZE, dataPacket(pack(raws, bits)));
            assertArrayEquals(expected, values[0], 0.0, "bits " + bits);
        }
    }

    /**
     * Checks that a value can be split between two packets.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenValueCrossesPackets_joinsBits() throws Exception {
        final var field = new E57Field("i", E57Field.Kind.INTEGER, false, 0, 4095, 1, 0);
        final var raws = new long[]{0xABC, 0x123, 0xFED, 0x456};
        final var stream = pack(raws, 12);
        assertEquals(TWELVE_BITS_STREAM_LENGTH, stream.length);
        final var first = java.util.Arrays.copyOfRange(stream, 0, 2);
        final var second = java.util.Arrays.copyOfRange(stream, 2, stream.length);
        final var values = readAll(List.of(field), raws.length, PAGE_SIZE, dataPacket(first), dataPacket(second));
        assertArrayEquals(new double[]{0xABC, 0x123, 0xFED, 0x456}, values[0], 0.0);
    }

    /**
     * Checks packets that hold a different number of values for each field.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPacketsHaveDifferentCountsPerField_returnsAlignedRecords() throws Exception {
        final var a = new E57Field("a", E57Field.Kind.INTEGER, false, 0, 255, 1, 0);
        final var b = new E57Field("b", E57Field.Kind.INTEGER, false, 0, 255, 1, 0);
        final var values = readAll(List.of(a, b), 4, PAGE_SIZE,
                dataPacket(new byte[]{1, 2, 3}, new byte[]{10}),
                dataPacket(new byte[]{4}, new byte[]{20, 30, 40}));
        assertArrayEquals(new double[]{1, 2, 3, 4}, values[0], 0.0);
        assertArrayEquals(new double[]{10, 20, 30, 40}, values[1], 0.0);
    }

    /**
     * Checks that index and empty packets are skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenIndexAndEmptyPackets_skipsThem() throws Exception {
        final var a = new E57Field("a", E57Field.Kind.INTEGER, false, 0, 255, 1, 0);
        final var values = readAll(List.of(a), 3, PAGE_SIZE, indexPacket(), dataPacket(new byte[]{1, 2}),
                emptyPacket(), dataPacket(new byte[]{3}), indexPacket());
        assertArrayEquals(new double[]{1, 2, 3}, values[0], 0.0);
    }

    /**
     * Checks a section that crosses many pages, read in small blocks.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenSectionCrossesManyPages_returnsAllRecordsInBlocks() throws Exception {
        final var random = new Random(SEED);
        final var field = new E57Field("d", E57Field.Kind.FLOAT, true, 0, 0, 1, 0);
        final var expected = new double[MANY_RECORDS];
        final var packets = new byte[MANY_RECORDS / 50][];
        for (var p = 0; p < packets.length; p++) {
            final var bytes = ByteBuffer.allocate(50 * BYTE_BITS).order(ByteOrder.LITTLE_ENDIAN);
            for (var i = 0; i < PACKET_RECORDS; i++) {
                expected[p * 50 + i] = random.nextDouble();
                bytes.putDouble(expected[p * 50 + i]);
            }
            packets[p] = dataPacket(bytes.array());
        }
        final var scan = scan(List.of(field), MANY_RECORDS);
        final var file = write(tempDir, "many.e57", PAGE_SIZE, packets);
        try (var mapped = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new E57VectorDecoder(new E57PagedReader(mapped), scan);
            final var result = new double[MANY_RECORDS];
            final var block = new double[1][BLOCK_SIZE];
            var total = 0;
            int count;
            while ((count = decoder.read(block, BLOCK_SIZE)) > 0) {
                System.arraycopy(block[0], 0, result, total, count);
                total += count;
            }
            assertEquals(MANY_RECORDS, total);
            assertArrayEquals(expected, result, 0.0);
            assertEquals(0, decoder.read(block, BLOCK_SIZE));
            assertEquals(0, decoder.read(block, 0));
        }
    }

    /**
     * Checks that an unknown packet type is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenUnknownPacketType_throwsGeometryDataException() throws Exception {
        final var packet = emptyPacket();
        packet[0] = UNKNOWN_PACKET_TYPE;
        assertThrows(GeometryDataException.class, () -> readAll(List.of(intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that a packet with a different number of streams than fields is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenStreamsDoNotMatchPrototype_throwsGeometryDataException() throws Exception {
        final var packet = dataPacket(new byte[]{1}, new byte[]{2});
        assertThrows(GeometryDataException.class, () -> readAll(List.of(intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that a section that ends before all the records is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenSectionEndsBeforeRecordCount_throwsGeometryDataException() throws Exception {
        final var packet = dataPacket(new byte[]{1});
        assertThrows(GeometryDataException.class, () -> readAll(List.of(intField()), 2, PAGE_SIZE, packet));
    }

    /**
     * Checks that too many pending values are rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenTooManyPendingValues_throwsGeometryDataException() throws Exception {
        final var bit = new E57Field("bit", E57Field.Kind.INTEGER, false, 0, 1, 1, 0);
        final var other = intField();
        final var packet = dataPacket(new byte[LONG_STREAM], new byte[0]);
        final var packets = new byte[LONG_PACKETS][];
        java.util.Arrays.fill(packets, packet);
        assertThrows(GeometryDataException.class, () -> readAll(List.of(bit, other), ANNOUNCED, PAGE_SIZE, packets));
    }

    /**
     * Checks that a packet longer than the section is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPacketExceedsSection_throwsGeometryDataException() throws Exception {
        final var packet = dataPacket(new byte[]{1, 2, 3, 4});
        packet[2] = (byte) OVERSIZED_LENGTH_BYTE;
        assertThrows(GeometryDataException.class, () -> readAll(List.of(intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that a stream longer than its packet is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenStreamExceedsPacket_throwsGeometryDataException() throws Exception {
        final var packet = dataPacket(new byte[]{1, 2, 3, 4});
        packet[6] = (byte) OVERSIZED_STREAM_BYTE;
        assertThrows(GeometryDataException.class, () -> readAll(List.of(intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that a data packet that is too short is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenDataPacketTooShort_throwsGeometryDataException() throws Exception {
        final var packet = new byte[]{(byte) E57Format.PACKET_DATA, 0, 3, 0};
        assertThrows(GeometryDataException.class, () -> readAll(List.of(intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that a data packet whose header does not fit is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenStreamLengthsExceedPacket_throwsGeometryDataException() throws Exception {
        final var packet = new byte[]{(byte) E57Format.PACKET_DATA, 0, 7, 0, 2, 0, 0, 0};
        assertThrows(GeometryDataException.class,
                () -> readAll(List.of(intField(), intField(), intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that data in the stream of a field of 0 bits is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenZeroBitFieldHasData_throwsGeometryDataException() throws Exception {
        final var zero = new E57Field("z", E57Field.Kind.INTEGER, false, 3, 3, 1, 0);
        final var packet = dataPacket(new byte[]{1}, new byte[]{2});
        assertThrows(GeometryDataException.class, () -> readAll(List.of(zero, intField()), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that a wrong section id is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenSectionIdIsWrong_throwsGeometryDataException() throws Exception {
        final var section = section(PAGE_SIZE, dataPacket(new byte[]{1}));
        section[0] = WRONG_SECTION_ID;
        assertThrows(GeometryDataException.class, () -> readSection(List.of(intField()), 1, PAGE_SIZE, section));
    }

    /**
     * Checks that a section shorter than its header is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenSectionLengthIsTooShort_throwsGeometryDataException() throws Exception {
        final var section = section(PAGE_SIZE, dataPacket(new byte[]{1}));
        ByteBuffer.wrap(section).order(ByteOrder.LITTLE_ENDIAN).putLong(LENGTH_OFFSET, TOO_SHORT_LENGTH);
        assertThrows(GeometryDataException.class, () -> readSection(List.of(intField()), 1, PAGE_SIZE, section));
    }

    /**
     * Checks that a data offset outside of the section is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenDataOffsetIsOutsideSection_throwsGeometryDataException() throws Exception {
        final var section = section(PAGE_SIZE, dataPacket(new byte[]{1}));
        ByteBuffer.wrap(section).order(ByteOrder.LITTLE_ENDIAN).putLong(DATA_OFFSET_OFFSET, OUTSIDE_DATA_OFFSET);
        assertThrows(GeometryDataException.class, () -> readSection(List.of(intField()), 1, PAGE_SIZE, section));
    }

    /**
     * Checks that a scan without fields is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenNoFields_throwsIllegalArgumentException() throws Exception {
        final var packet = dataPacket(new byte[]{1});
        assertThrows(IllegalArgumentException.class, () -> readAll(List.of(), 1, PAGE_SIZE, packet));
    }

    /**
     * Checks that too few arrays of values are rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenFewerArraysThanFields_throwsIllegalArgumentException() throws Exception {
        final var file = write(tempDir, "few.e57", PAGE_SIZE, dataPacket(new byte[]{1}, new byte[]{2}));
        try (var mapped = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new E57VectorDecoder(new E57PagedReader(mapped),
                    scan(List.of(intField(), intField()), 1));
            final var values = new double[1][1];
            assertThrows(IllegalArgumentException.class, () -> decoder.read(values, 1));
        }
    }

    /**
     * Creates an integer field of 8 bits.
     *
     * @return field.
     */
    private static E57Field intField() {
        return new E57Field("i", E57Field.Kind.INTEGER, false, 0, 255, 1, 0);
    }

    /**
     * Creates the description of a scan whose section starts after the file header.
     *
     * @param fields      fields.
     * @param recordCount number of records.
     * @return scan.
     */
    private static E57Scan scan(final List<E57Field> fields, final long recordCount) {
        return new E57Scan("scan", "guid", null, null, null, null, null, FILE_HEADER, recordCount, fields);
    }

    /**
     * Writes a file with packets and reads all the records.
     *
     * @param fields      fields.
     * @param count       number of records.
     * @param pageSize    page size.
     * @param packets     packets of the section.
     * @return values of each field.
     * @throws Exception if the reading fails.
     */
    private double[][] readAll(final List<E57Field> fields, final int count, final int pageSize,
                               final byte[]... packets) throws Exception {
        return readSection(fields, count, pageSize, section(pageSize, packets));
    }

    /**
     * Writes a file with a section and reads all the records.
     *
     * @param fields   fields.
     * @param count    number of records.
     * @param pageSize page size.
     * @param section  bytes of the section.
     * @return values of each field.
     * @throws Exception if the reading fails.
     */
    private double[][] readSection(final List<E57Field> fields, final int count, final int pageSize,
                                   final byte[] section) throws Exception {
        final var file = writeSection(tempDir, "section.e57", pageSize, section);
        try (var mapped = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new E57VectorDecoder(new E57PagedReader(mapped), scan(fields, count));
            final var values = new double[fields.size()][count];
            assertEquals(count, decoder.read(values, count));
            return values;
        }
    }

    /**
     * Writes a file with a section made of packets.
     *
     * @param dir      folder.
     * @param name     name of the file.
     * @param pageSize page size.
     * @param packets  packets.
     * @return file.
     * @throws IOException if an I/O error occurs.
     */
    private static File write(final File dir, final String name, final int pageSize, final byte[]... packets)
            throws IOException {
        return writeSection(dir, name, pageSize, section(pageSize, packets));
    }

    /**
     * Writes an E57 file made of a header and a section.
     *
     * @param dir      folder.
     * @param name     name of the file.
     * @param pageSize page size.
     * @param section  bytes of the section.
     * @return file.
     * @throws IOException if an I/O error occurs.
     */
    private static File writeSection(final File dir, final String name, final int pageSize, final byte[] section)
            throws IOException {
        final var file = new File(dir, name);
        final var payload = pageSize - E57Format.CRC_LENGTH;
        final var logical = FILE_HEADER + section.length;
        final var fileLength = (logical + payload - 1) / payload * pageSize;
        final var header = new byte[FILE_HEADER];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(E57Format.SIGNATURE.getBytes(java.nio.charset.StandardCharsets.US_ASCII));
        buffer.putInt(E57Format.MAJOR_VERSION);
        buffer.putInt(E57Format.MINOR_VERSION);
        buffer.putLong(fileLength);
        buffer.putLong(FILE_HEADER);
        buffer.putLong(0);
        buffer.putLong(pageSize);
        try (OutputStream stream = Files.newOutputStream(file.toPath())) {
            final var out = new E57PagedOutput(stream, pageSize);
            out.write(header);
            out.write(section);
            out.finish();
        }
        return file;
    }

    /**
     * Builds a section: header and packets.
     *
     * @param pageSize page size, used to compute the physical offset of the data.
     * @param packets  packets.
     * @return bytes of the section.
     */
    private static byte[] section(final int pageSize, final byte[]... packets) {
        final var bytes = new ByteArrayOutputStream();
        for (final var packet : packets) {
            bytes.writeBytes(packet);
        }
        final var length = E57Format.SECTION_HEADER_LENGTH + bytes.size();
        final var payload = pageSize - E57Format.CRC_LENGTH;
        final var dataLogical = FILE_HEADER + E57Format.SECTION_HEADER_LENGTH;
        final var header = new byte[E57Format.SECTION_HEADER_LENGTH];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        header[0] = (byte) E57Format.SECTION_COMPRESSED_VECTOR;
        buffer.putLong(LENGTH_OFFSET, length);
        buffer.putLong(DATA_OFFSET_OFFSET, (long) dataLogical / payload * pageSize + dataLogical % payload);
        final var result = new ByteArrayOutputStream();
        result.writeBytes(header);
        result.writeBytes(bytes.toByteArray());
        return result.toByteArray();
    }

    /**
     * Builds a data packet padded to a multiple of 4 bytes.
     *
     * @param streams byte streams, one per field.
     * @return packet.
     */
    private static byte[] dataPacket(final byte[]... streams) {
        var length = 6 + 2 * streams.length;
        for (final var stream : streams) {
            length += stream.length;
        }
        final var padded = (length + 3) / 4 * 4;
        final var packet = new byte[padded];
        final var buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        packet[0] = (byte) E57Format.PACKET_DATA;
        buffer.putShort(2, (short) (padded - 1));
        buffer.putShort(STREAM_COUNT_OFFSET, (short) streams.length);
        var offset = 6 + 2 * streams.length;
        for (var i = 0; i < streams.length; i++) {
            buffer.putShort(6 + 2 * i, (short) streams[i].length);
            System.arraycopy(streams[i], 0, packet, offset, streams[i].length);
            offset += streams[i].length;
        }
        return packet;
    }

    /**
     * Builds an index packet without entries.
     *
     * @return packet.
     */
    private static byte[] indexPacket() {
        final var packet = new byte[INDEX_PACKET_LENGTH];
        packet[0] = (byte) E57Format.PACKET_INDEX;
        packet[2] = INDEX_PACKET_LENGTH_FIELD;
        return packet;
    }

    /**
     * Builds an empty packet.
     *
     * @return packet.
     */
    private static byte[] emptyPacket() {
        final var packet = new byte[EMPTY_PACKET_LENGTH];
        packet[0] = (byte) E57Format.PACKET_EMPTY;
        packet[2] = EMPTY_PACKET_LENGTH_FIELD;
        return packet;
    }

    /**
     * Packs values with a number of bits each, low bits first.
     *
     * @param raws values.
     * @param bits bits of each value.
     * @return packed bytes.
     */
    private static byte[] pack(final long[] raws, final int bits) {
        final var result = new byte[(int) (((long) raws.length * bits + BYTE_BITS - 1) / BYTE_BITS)];
        var position = 0L;
        for (final var raw : raws) {
            for (var b = 0; b < bits; b++) {
                if ((raw >>> b & 1L) != 0) {
                    result[(int) (position / BYTE_BITS)] |= (byte) (1 << (position % BYTE_BITS));
                }
                position++;
            }
        }
        return result;
    }
}
