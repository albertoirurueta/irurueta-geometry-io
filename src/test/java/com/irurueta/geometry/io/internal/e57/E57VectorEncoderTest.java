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

import com.irurueta.geometry.io.MappedFileReaderAndWriter;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link E57VectorEncoder}.
 */
class E57VectorEncoderTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 2026;

    /**
     * Page size of the generated files.
     */
    private static final int PAGE_SIZE = 1024;

    /**
     * Small page size.
     */
    private static final int SMALL_PAGE_SIZE = 64;

    /**
     * Length of the header of the E57 file.
     */
    private static final int FILE_HEADER = 48;

    /**
     * Number of records of the round trip, enough for many packets.
     */
    private static final int RECORDS = 20000;

    /**
     * Scale of the scaled integers.
     */
    private static final double SCALE = 0.001;

    /**
     * Offset of the scaled integers.
     */
    private static final double OFFSET = 10.0;

    /**
     * Maximum of the 16-bit scaled integers.
     */
    private static final long MAXIMUM_16 = 65535;

    /**
     * Minimum of the integer fields.
     */
    private static final long MINIMUM = -100;

    /**
     * Maximum of the 8-bit integer fields.
     */
    private static final long MAXIMUM_8 = 155;

    /**
     * Number of records that cannot be written in a field.
     */
    private static final double TOO_BIG = 1000;

    /**
     * Bytes read to probe the length of the first packet.
     */
    private static final int HEADER_PROBE_LENGTH = 4;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Bits in a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Alignment in bytes of the packets.
     */
    private static final int PACKET_ALIGNMENT = 4;

    /**
     * Offset of the section length in the section header.
     */
    private static final int LENGTH_OFFSET = 8;

    /**
     * Offset of the data offset in the section header.
     */
    private static final int DATA_OFFSET_OFFSET = 16;

    /**
     * Offset of the index offset in the section header.
     */
    private static final int INDEX_OFFSET_OFFSET = 24;

    /**
     * Tolerance when comparing decoded values.
     */
    private static final double DELTA = 1e-9;

    /**
     * Number of distinct values of the small range field.
     */
    private static final int SMALL_VALUES = 100;

    /**
     * Number of records written in the first call of the split test.
     */
    private static final int SPLIT = 120;

    /**
     * Temporary folder.
     */
    @TempDir
    private File tempDir;

    /**
     * Checks that the announced length is the length written, for several record counts.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void sectionLength_whenAnyRecordCount_matchesWrittenLength() throws Exception {
        final var fields = allFields();
        final var perPacket = (E57VectorEncoder.MAX_PACKET_LENGTH - 6 - 2 * fields.size() - 3) / 19;
        final var counts = new int[]{0, 1, perPacket - 1, perPacket, perPacket + 1, 2 * perPacket + 5};
        for (final var count : counts) {
            final var out = new E57PagedOutput(OutputStream.nullOutputStream(), PAGE_SIZE);
            final var encoder = new E57VectorEncoder(out, PAGE_SIZE, fields, count);
            final var values = validValues(fields.size(), count);
            encoder.write(values, count);
            encoder.finish();
            assertEquals(E57VectorEncoder.sectionLength(fields, count), out.getLogicalPosition(), "count " + count);
        }
    }

    /**
     * Checks that a packet is never longer than 64 KiB.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void sectionLength_whenOneByteField_packetsFitInLimit() throws Exception {
        final var field = new E57Field("i", E57Field.Kind.INTEGER, false, 0, 255, 1, 0);
        final var count = 200000;
        final var file = new File(tempDir, "bytes.e57");
        final var values = new double[1][count];
        writeFile(file, List.of(field), values, count);
        try (var mapped = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var reader = new E57PagedReader(mapped);
            final var packet = new byte[HEADER_PROBE_LENGTH];
            reader.read(FILE_HEADER + E57Format.SECTION_HEADER_LENGTH, packet, 0, packet.length);
            final var length = ((packet[2] & BYTE_MASK) | ((packet[3] & BYTE_MASK) << BYTE_BITS)) + 1;
            assertTrue(length <= E57VectorEncoder.MAX_PACKET_LENGTH);
            assertEquals(0, length % PACKET_ALIGNMENT);
            assertEquals(count, new E57VectorDecoder(reader, scan(List.of(field), count))
                    .read(new double[1][count], count));
        }
    }

    /**
     * Checks the header of the section: no index packet is written (libE57Format rejects an empty one), so its
     * offset is 0.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenCreated_writesSectionHeaderAndNoIndex() throws Exception {
        final var fields = List.of(new E57Field("i", E57Field.Kind.INTEGER, false, 0, 255, 1, 0));
        final var file = new File(tempDir, "header.e57");
        final var count = 10;
        writeFile(file, fields, new double[1][count], count, SMALL_PAGE_SIZE);
        try (var mapped = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var reader = new E57PagedReader(mapped);
            final var header = new byte[E57Format.SECTION_HEADER_LENGTH];
            reader.read(FILE_HEADER, header, 0, header.length);
            final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
            assertEquals(E57Format.SECTION_COMPRESSED_VECTOR, header[0]);
            assertEquals(E57VectorEncoder.sectionLength(fields, count), buffer.getLong(LENGTH_OFFSET));
            assertEquals(reader.toPhysical(FILE_HEADER + E57Format.SECTION_HEADER_LENGTH),
                    buffer.getLong(DATA_OFFSET_OFFSET));
            assertEquals(0L, buffer.getLong(INDEX_OFFSET_OFFSET));
        }
    }

    /**
     * Checks that random records of every supported kind of field are decoded as written.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void write_whenRandomRecords_decoderReturnsSameValues() throws Exception {
        final var random = new Random(SEED);
        final var fields = allFields();
        final var values = new double[fields.size()][RECORDS];
        for (var r = 0; r < RECORDS; r++) {
            values[0][r] = (float) (random.nextDouble() * 100 - 50);
            values[1][r] = random.nextGaussian() * 1e6;
            values[2][r] = MINIMUM + random.nextInt((int) MAXIMUM_8 + 1);
            values[3][r] = random.nextInt((int) MAXIMUM_16 + 1) * SCALE + OFFSET;
        }
        final var file = new File(tempDir, "random.e57");
        writeFile(file, fields, values, RECORDS);
        try (var mapped = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new E57VectorDecoder(new E57PagedReader(mapped), scan(fields, RECORDS));
            final var block = 777;
            final var result = new double[fields.size()][block];
            var total = 0;
            int count;
            while ((count = decoder.read(result, block)) > 0) {
                for (var f = 0; f < fields.size(); f++) {
                    for (var i = 0; i < count; i++) {
                        assertEquals(values[f][total + i], result[f][i], DELTA, "field " + f);
                    }
                }
                total += count;
            }
            assertEquals(RECORDS, total);
        }
    }

    /**
     * Checks that a written block can be split in several calls.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void write_whenCalledSeveralTimes_writesSameAsOneCall() throws Exception {
        final var fields = allFields();
        final var count = 300;
        final var values = validValues(fields.size(), count);
        for (var r = 0; r < count; r++) {
            values[0][r] = r;
            values[2][r] = r % SMALL_VALUES;
        }
        final var whole = new ByteArrayOutputStream();
        final var split = new ByteArrayOutputStream();
        final var first = new E57PagedOutput(whole, PAGE_SIZE);
        final var a = new E57VectorEncoder(first, PAGE_SIZE, fields, count);
        a.write(values, count);
        a.finish();
        first.finish();
        final var second = new E57PagedOutput(split, PAGE_SIZE);
        final var b = new E57VectorEncoder(second, PAGE_SIZE, fields, count);
        final var half = validValues(fields.size(), count);
        b.write(values, SPLIT);
        for (var f = 0; f < fields.size(); f++) {
            System.arraycopy(values[f], SPLIT, half[f], 0, count - SPLIT);
        }
        b.write(half, count - 120);
        b.finish();
        second.finish();
        assertArrayEquals(whole.toByteArray(), split.toByteArray());
    }

    /**
     * Checks that an empty section is written and decoded.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void finish_whenNoRecords_writesOnlyHeader() throws Exception {
        final var fields = allFields();
        final var out = new E57PagedOutput(OutputStream.nullOutputStream(), PAGE_SIZE);
        final var encoder = new E57VectorEncoder(out, PAGE_SIZE, fields, 0);
        encoder.finish();
        assertEquals(E57Format.SECTION_HEADER_LENGTH, out.getLogicalPosition());
    }

    /**
     * Checks that more records than announced are rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void write_whenMoreRecordsThanAnnounced_throwsIllegalStateException() throws Exception {
        final var fields = allFields();
        final var out = new E57PagedOutput(OutputStream.nullOutputStream(), PAGE_SIZE);
        final var encoder = new E57VectorEncoder(out, PAGE_SIZE, fields, 1);
        final var values = validValues(fields.size(), 2);
        assertThrows(IllegalStateException.class, () -> encoder.write(values, 2));
    }

    /**
     * Checks that fewer records than announced are rejected when finishing.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void finish_whenFewerRecordsThanAnnounced_throwsIllegalStateException() throws Exception {
        final var fields = allFields();
        final var out = new E57PagedOutput(OutputStream.nullOutputStream(), PAGE_SIZE);
        final var encoder = new E57VectorEncoder(out, PAGE_SIZE, fields, 2);
        encoder.write(validValues(fields.size(), 1), 1);
        assertThrows(IllegalStateException.class, encoder::finish);
    }

    /**
     * Checks that a value out of the range of an integer field is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void write_whenValueOutOfRange_throwsIllegalArgumentException() throws Exception {
        final var fields = List.of(new E57Field("i", E57Field.Kind.INTEGER, false, MINIMUM, MAXIMUM_8, 1, 0));
        final var out = new E57PagedOutput(OutputStream.nullOutputStream(), PAGE_SIZE);
        final var encoder = new E57VectorEncoder(out, PAGE_SIZE, fields, 2);
        assertThrows(IllegalArgumentException.class, () -> encoder.write(new double[][]{{TOO_BIG}}, 1));
        assertThrows(IllegalArgumentException.class, () -> encoder.write(new double[][]{{-TOO_BIG}}, 1));
    }

    /**
     * Checks that a field that is not made of whole bytes is rejected.
     */
    @Test
    void sectionLength_whenFieldIsNotWholeBytes_throwsIllegalArgumentException() {
        final var twelve = List.of(new E57Field("i", E57Field.Kind.INTEGER, false, 0, 4095, 1, 0));
        final var zero = List.of(new E57Field("i", E57Field.Kind.INTEGER, false, 3, 3, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> E57VectorEncoder.sectionLength(twelve, 1));
        assertThrows(IllegalArgumentException.class, () -> E57VectorEncoder.sectionLength(zero, 1));
    }

    /**
     * Checks that a list of fields cannot be empty.
     */
    @Test
    void sectionLength_whenNoFields_throwsIllegalArgumentException() {
        final var fields = List.<E57Field>of();
        assertThrows(IllegalArgumentException.class, () -> E57VectorEncoder.sectionLength(fields, 1));
    }

    /**
     * Creates one field of each supported kind.
     *
     * @return fields.
     */
    private static List<E57Field> allFields() {
        return List.of(
                new E57Field("a", E57Field.Kind.FLOAT, false, 0, 0, 1, 0),
                new E57Field("b", E57Field.Kind.FLOAT, true, 0, 0, 1, 0),
                new E57Field("c", E57Field.Kind.INTEGER, false, MINIMUM, MAXIMUM_8, 1, 0),
                new E57Field("d", E57Field.Kind.SCALED_INTEGER, false, 0, MAXIMUM_16, SCALE, OFFSET));
    }

    /**
     * Creates values that every field of {@link #allFields()} can hold.
     *
     * @param fields number of fields.
     * @param count  number of records.
     * @return values of each field.
     */
    private static double[][] validValues(final int fields, final int count) {
        final var values = new double[fields][count];
        java.util.Arrays.fill(values[fields - 1], OFFSET);
        return values;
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
     * Writes an E57 file with the section of the encoder.
     *
     * @param file   file.
     * @param fields fields.
     * @param values values of each field.
     * @param count  number of records.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeFile(final File file, final List<E57Field> fields, final double[][] values,
                                  final int count) throws IOException {
        writeFile(file, fields, values, count, PAGE_SIZE);
    }

    /**
     * Writes an E57 file with the section of the encoder.
     *
     * @param file     file.
     * @param fields   fields.
     * @param values   values of each field.
     * @param count    number of records.
     * @param pageSize page size.
     * @throws IOException if an I/O error occurs.
     */
    private static void writeFile(final File file, final List<E57Field> fields, final double[][] values,
                                  final int count, final int pageSize) throws IOException {
        final var logical = FILE_HEADER + E57VectorEncoder.sectionLength(fields, count);
        final var fileLength = E57PagedOutput.physicalLength(logical, pageSize);
        final var header = new byte[FILE_HEADER];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(E57Format.SIGNATURE.getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(E57Format.MAJOR_VERSION);
        buffer.putInt(E57Format.MINOR_VERSION);
        buffer.putLong(fileLength);
        buffer.putLong(FILE_HEADER);
        buffer.putLong(0);
        buffer.putLong(pageSize);
        try (OutputStream stream = Files.newOutputStream(file.toPath())) {
            final var out = new E57PagedOutput(stream, pageSize);
            out.write(header);
            final var encoder = new E57VectorEncoder(out, pageSize, fields, count);
            encoder.write(values, count);
            encoder.finish();
            out.finish();
        }
    }
}
