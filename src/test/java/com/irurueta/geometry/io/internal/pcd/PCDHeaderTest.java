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
package com.irurueta.geometry.io.internal.pcd;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link PCDHeader}, {@link PCDField} and {@link PCDDataKind}.
 */
class PCDHeaderTest {

    /**
     * Number of fields of the base header.
     */
    private static final int FIELD_COUNT = 4;

    /**
     * Count of a field that would overflow the size of a record.
     */
    private static final int HUGE_FIELD_COUNT = 1_073_741_824;

    /**
     * Number of fields of a header with x, y and z.
     */
    private static final int FIELD_COUNT_XYZ = 3;

    /**
     * Index of the fourth field.
     */
    private static final int FOURTH_FIELD = 3;

    /**
     * Points of the version 0.5 header.
     */
    private static final long VERSION_05_POINTS = 10L;

    /**
     * Points of the header without height.
     */
    private static final long HEIGHT_MISSING_POINTS = 5L;

    /**
     * Number of points in the headers of the tests.
     */
    private static final long POINTS = 213L;

    /**
     * Width in the headers of the tests.
     */
    private static final long WIDTH = 71L;

    /**
     * Height in the headers of the tests.
     */
    private static final long HEIGHT = 3L;

    /**
     * Size of a record of x, y, z and rgb as floats.
     */
    private static final int XYZRGB_RECORD_SIZE = 16;

    /**
     * Size of a float.
     */
    private static final int FLOAT_SIZE = 4;

    /**
     * Offset of the field after x and y.
     */
    private static final int THIRD_OFFSET = 8;

    /**
     * Offset of the field after x, y and z.
     */
    private static final int FOURTH_OFFSET = 12;

    /**
     * Number of components of the histogram field.
     */
    private static final int HISTOGRAM_COUNT = 33;

    /**
     * Size of the record with a padding field of 3 bytes and a histogram of floats.
     */
    private static final int PADDED_RECORD_SIZE = 4 + 3 + HISTOGRAM_COUNT * FLOAT_SIZE;

    /**
     * Size of the padding field.
     */
    private static final int PADDING_SIZE = 3;

    /**
     * Header of the tests, with a placeholder for the keyword lines that change.
     */
    private static final String BASE = "# .PCD v0.7 - Point Cloud Data file format\n"
            + "VERSION 0.7\n"
            + "FIELDS x y z rgb\n"
            + "SIZE 4 4 4 4\n"
            + "TYPE F F F F\n"
            + "COUNT 1 1 1 1\n"
            + "WIDTH 71\n"
            + "HEIGHT 3\n"
            + "VIEWPOINT 0 0 0 1 0 0 0\n"
            + "POINTS 213\n"
            + "DATA ascii\n";

    /**
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks a complete header of version 0.7.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenVersion07_readsAllValues() throws Exception {
        final var header = read(BASE);

        assertEquals("0.7", header.getVersion());
        assertEquals(FIELD_COUNT, header.getFields().size());
        assertEquals(new PCDField("x", FLOAT_SIZE, 'F', 1, 0), header.getFields().getFirst());
        assertEquals(THIRD_OFFSET, header.getFields().get(2).offset());
        assertEquals(FOURTH_OFFSET, header.getFields().get(FOURTH_FIELD).offset());
        assertEquals(XYZRGB_RECORD_SIZE, header.getRecordSize());
        assertEquals(WIDTH, header.getWidth());
        assertEquals(HEIGHT, header.getHeight());
        assertEquals(POINTS, header.getPoints());
        assertEquals(PCDDataKind.ASCII, header.getData());
        assertEquals(BASE.length(), header.getDataPosition());
        assertEquals("y", header.find("y").name());
        assertNull(header.find("missing"));
    }

    /**
     * Checks a header of version 0.5, which uses {@code COLUMNS} and has no {@code COUNT}, {@code WIDTH} nor
     * {@code HEIGHT}.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenVersion05WithColumnsAndOnlyPoints_readsHeader() throws Exception {
        final var header = read("# .PCD v.5 - Point Cloud Data file format\nVERSION .5\nCOLUMNS x y z\n"
                + "SIZE 4 4 4\nTYPE F F F\nPOINTS 10\nDATA binary\n");

        assertEquals(".5", header.getVersion());
        assertEquals(FIELD_COUNT_XYZ, header.getFields().size());
        assertEquals(1, header.getFields().getFirst().count());
        assertEquals(VERSION_05_POINTS, header.getWidth());
        assertEquals(1L, header.getHeight());
        assertEquals(VERSION_05_POINTS, header.getPoints());
        assertEquals(PCDDataKind.BINARY, header.getData());
    }

    /**
     * Checks that a missing {@code POINTS} is the product of width and height.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPointsIsMissing_usesWidthTimesHeight() throws Exception {
        final var header = read("VERSION 0.6\nFIELDS x\nSIZE 8\nTYPE F\nWIDTH 71\nHEIGHT 3\n"
                + "DATA binary_compressed\n");

        assertEquals(POINTS, header.getPoints());
        assertEquals(PCDDataKind.BINARY_COMPRESSED, header.getData());
    }

    /**
     * Checks that a missing {@code HEIGHT} is 1 and a missing version is allowed.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenHeightIsMissing_isOne() throws Exception {
        final var header = read("FIELDS x\nSIZE 4\nTYPE F\nWIDTH 5\nDATA ascii\n");

        assertNull(header.getVersion());
        assertEquals(1L, header.getHeight());
        assertEquals(HEIGHT_MISSING_POINTS, header.getPoints());
    }

    /**
     * Checks that padding fields, counts, comments, empty lines and CRLF line endings are handled.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPaddingCountsCommentsAndCrLf_readsFields() throws Exception {
        final var text = "# comment\r\n\r\nFIELDS x _ hist\r\n# other comment\r\nSIZE 4 1 4\r\nTYPE F U F\r\n"
                + "COUNT 1 " + PADDING_SIZE + " " + HISTOGRAM_COUNT + "\r\nPOINTS 2\r\nWIDTH 2\r\nDATA ascii\r\n";
        final var header = read(text);

        assertTrue(header.getFields().get(1).isPadding());
        assertEquals(PADDING_SIZE, header.getFields().get(1).bytes());
        assertEquals(FLOAT_SIZE, header.getFields().get(1).offset());
        assertEquals(FLOAT_SIZE + PADDING_SIZE, header.getFields().get(2).offset());
        assertEquals(PADDED_RECORD_SIZE, header.getRecordSize());
        assertEquals(text.length(), header.getDataPosition());
    }

    /**
     * Checks that lower case types and keywords are accepted.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenKeywordsAndTypesAreLowerCase_readsHeader() throws Exception {
        final var header = read("fields a\nsize 2\ntype u\nwidth 1\ndata ascii\n");

        assertEquals('U', header.getFields().getFirst().type());
    }

    /**
     * Checks that the position of the data follows binary header lines.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenDataIsBinary_positionIsAfterDataLine() throws Exception {
        final var file = tempDir.resolve("binary.pcd").toFile();
        final var bytes = (BASE.replace("ascii", "binary")).getBytes(StandardCharsets.US_ASCII);
        final var content = new byte[bytes.length + 4];
        System.arraycopy(bytes, 0, content, 0, bytes.length);
        content[bytes.length] = '\n';
        content[bytes.length + 1] = '\r';
        Files.write(file.toPath(), content);

        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var header = PCDHeader.read(fileAccess);

            assertEquals(bytes.length, header.getDataPosition());
        }
    }

    /**
     * Checks that a field with a count of 0 is rejected.
     */
    @Test
    void read_whenCountIsZero_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> read("FIELDS x y z e\nSIZE 4 4 4 4\nTYPE F F F F\nCOUNT 1 1 1 0\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a field with a count larger than the largest record is rejected.
     */
    @Test
    void read_whenCountIsTooLarge_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x y z e\nSIZE 4 4 4 4\nTYPE F F F F\nCOUNT 1 1 1 "
                + HUGE_FIELD_COUNT + "\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a record larger than the largest one allowed is rejected.
     */
    @Test
    void read_whenRecordIsTooLarge_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x y z e\nSIZE 4 4 4 8\nTYPE F F F F\nCOUNT 1 1 1 "
                + PCDHeader.MAX_RECORD_SIZE + "\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a header without {@code FIELDS} fails.
     */
    @Test
    void read_whenFieldsIsMissing_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("SIZE 4\nTYPE F\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a header without {@code SIZE} fails.
     */
    @Test
    void read_whenSizeIsMissing_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nTYPE F\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a {@code FIELDS} line without names fails.
     */
    @Test
    void read_whenFieldsIsEmpty_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS\nSIZE\nTYPE\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that lists of different lengths fail.
     */
    @Test
    void read_whenListsHaveDifferentLengths_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x y\nSIZE 4\nTYPE F F\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x y\nSIZE 4 4\nTYPE F\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class,
                () -> read("FIELDS x y\nSIZE 4 4\nTYPE F F\nCOUNT 1\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a size that the type does not allow fails.
     */
    @Test
    void read_whenSizeIsNotAllowedByType_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 2\nTYPE F\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 3\nTYPE U\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 16\nTYPE I\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that an unknown type fails.
     */
    @Test
    void read_whenTypeIsUnknown_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 4\nTYPE Q\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 4\nTYPE FF\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that a negative count fails.
     */
    @Test
    void read_whenCountIsNegative_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> read("FIELDS x\nSIZE 4\nTYPE F\nCOUNT -1\nWIDTH 1\nDATA ascii\n"));
    }

    /**
     * Checks that numbers that cannot be read or are out of range fail.
     */
    @Test
    void read_whenNumberIsNotValid_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE four\nTYPE F\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class,
                () -> read("FIELDS x\nSIZE 4\nTYPE F\nCOUNT 99999999999\nWIDTH 1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 4\nTYPE F\nWIDTH -1\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 4\nTYPE F\nWIDTH\nDATA ascii\n"));
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 4\nTYPE F\nPOINTS x\nDATA ascii\n"));
    }

    /**
     * Checks that a header without width, height and points fails.
     */
    @Test
    void read_whenNoSizeOfCloud_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read("FIELDS x\nSIZE 4\nTYPE F\nDATA ascii\n"));
    }

    /**
     * Checks that a width times height that overflows fails.
     */
    @Test
    void read_whenWidthTimesHeightOverflows_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> read("FIELDS x\nSIZE 4\nTYPE F\nWIDTH 9223372036854775807\nHEIGHT 2\nDATA ascii\n"));
    }

    /**
     * Checks that an unknown {@code DATA} fails.
     */
    @Test
    void read_whenDataIsUnknown_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(BASE.replace("DATA ascii", "DATA zip")));
    }

    /**
     * Checks that a {@code DATA} line without a value fails.
     */
    @Test
    void read_whenDataHasNoValue_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(BASE.replace("DATA ascii", "DATA")));
    }

    /**
     * Checks that a file without {@code DATA} fails.
     */
    @Test
    void read_whenThereIsNoDataLine_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(BASE.replace("DATA ascii\n", "")));
    }

    /**
     * Checks that an empty list of fields cannot be written.
     */
    @Test
    void constructor_whenNoFields_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> new PCDHeader(List.of(), 1L, 1L, 1L, PCDDataKind.ASCII));
    }

    /**
     * Checks that negative values cannot be written.
     */
    @Test
    void constructor_whenNegativeValue_throwsGeometryDataException() {
        final var fields = List.of(new PCDField("x", FLOAT_SIZE, 'F', 1, 0));

        assertThrows(GeometryDataException.class, () -> new PCDHeader(fields, -1L, 1L, 1L, PCDDataKind.ASCII));
        assertThrows(GeometryDataException.class, () -> new PCDHeader(fields, 1L, -1L, 1L, PCDDataKind.ASCII));
        assertThrows(GeometryDataException.class, () -> new PCDHeader(fields, 1L, 1L, -1L, PCDDataKind.ASCII));
    }

    /**
     * Checks that invalid fields cannot be written.
     */
    @Test
    void constructor_whenFieldIsInvalid_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> new PCDHeader(
                List.of(new PCDField("", FLOAT_SIZE, 'F', 1, 0)), 1L, 1L, 1L, PCDDataKind.ASCII));
        assertThrows(GeometryDataException.class, () -> new PCDHeader(
                List.of(new PCDField(null, FLOAT_SIZE, 'F', 1, 0)), 1L, 1L, 1L, PCDDataKind.ASCII));
        assertThrows(GeometryDataException.class, () -> new PCDHeader(
                List.of(new PCDField("x", 2, 'F', 1, 0)), 1L, 1L, 1L, PCDDataKind.ASCII));
        assertThrows(GeometryDataException.class, () -> new PCDHeader(
                List.of(new PCDField("x", FLOAT_SIZE, 'F', -1, 0)), 1L, 1L, 1L, PCDDataKind.ASCII));
        assertThrows(GeometryDataException.class, () -> new PCDHeader(
                List.of(new PCDField("x", FLOAT_SIZE, 'Z', 1, 0)), 1L, 1L, 1L, PCDDataKind.ASCII));
    }

    /**
     * Checks that a header can be written and read back, with offsets recomputed.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenHeaderIsRead_returnsSameValues() throws Exception {
        final var fields = List.of(
                new PCDField("x", 8, 'F', 1, 99),
                new PCDField(PCDFormat.FIELD_PADDING, 1, 'U', PADDING_SIZE, 99),
                new PCDField("hist", FLOAT_SIZE, 'F', HISTOGRAM_COUNT, 99),
                new PCDField("label", 2, 'I', 1, 99));
        final var header = new PCDHeader(fields, WIDTH, HEIGHT, POINTS, PCDDataKind.BINARY);
        final var out = new ByteArrayOutputStream();
        header.write(out);
        final var text = out.toString(StandardCharsets.US_ASCII);

        final var read = read(text);

        assertTrue(text.startsWith(PCDFormat.MAGIC + "\n"));
        assertTrue(text.contains("VIEWPOINT 0 0 0 1 0 0 0\n"));
        assertTrue(text.endsWith("DATA binary\n"));
        assertEquals(header.getFields(), read.getFields());
        assertEquals(0, read.getFields().getFirst().offset());
        assertEquals(8 + PADDING_SIZE + HISTOGRAM_COUNT * FLOAT_SIZE + 2, read.getRecordSize());
        assertEquals(header.getRecordSize(), read.getRecordSize());
        assertEquals(WIDTH, read.getWidth());
        assertEquals(HEIGHT, read.getHeight());
        assertEquals(POINTS, read.getPoints());
        assertEquals(PCDDataKind.BINARY, read.getData());
        assertEquals(text.length(), read.getDataPosition());
        assertEquals(0L, header.getDataPosition());
        assertEquals("0.7", header.getVersion());
    }

    /**
     * Checks the keywords of the kinds of data.
     */
    @Test
    void of_whenKeyword_returnsKindIgnoringCase() {
        assertEquals(PCDDataKind.ASCII, PCDDataKind.of("ASCII"));
        assertEquals(PCDDataKind.BINARY, PCDDataKind.of("binary"));
        assertEquals(PCDDataKind.BINARY_COMPRESSED, PCDDataKind.of("Binary_Compressed"));
        assertNull(PCDDataKind.of("other"));
        assertNotNull(PCDDataKind.ASCII.getKeyword());
    }

    /**
     * Reads a header from text through a file.
     *
     * @param text text of the header.
     * @return the header.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is not valid.
     */
    private PCDHeader read(final String text) throws IOException, GeometryDataException {
        final File file = Files.createTempFile(tempDir, "header", ".pcd").toFile();
        Files.writeString(file.toPath(), text, StandardCharsets.US_ASCII);
        try (var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            return PCDHeader.read(fileAccess);
        }
    }
}
