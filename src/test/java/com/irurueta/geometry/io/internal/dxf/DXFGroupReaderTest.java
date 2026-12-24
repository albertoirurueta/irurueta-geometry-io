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
package com.irurueta.geometry.io.internal.dxf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.internal.dxf.DXFTestFile.Encoding;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link DXFGroupReader}.
 */
class DXFGroupReaderTest {

    /**
     * Tolerance used to compare doubles.
     */
    private static final double ABSOLUTE_ERROR = 1e-12;

    /**
     * Code of a group of extended data, which has 2 bytes in files with codes of 1 byte.
     */
    private static final int EXTENDED_CODE = 1000;

    /**
     * Code of a double of extended data.
     */
    private static final int EXTENDED_DOUBLE_CODE = 1010;

    /**
     * Code of a comment.
     */
    private static final int COMMENT_CODE = 999;

    /**
     * Code of a chunk of binary data.
     */
    private static final int CHUNK_CODE = 310;

    /**
     * Code of a double that is not a coordinate.
     */
    private static final int SCALAR_CODE = 40;

    /**
     * Number of bytes of the string that is too long.
     */
    private static final int TOO_LONG = DXFGroupReader.MAX_STRING_BYTES + 1;

    /**
     * Value of a 32-bit integer that does not fit in 16 bits.
     */
    private static final int BIG_INT = 70_000;

    /**
     * Value of a 64-bit integer that does not fit in 32 bits.
     */
    private static final long BIG_LONG = 5_000_000_000L;

    /**
     * Value of the x coordinate.
     */
    private static final double X_VALUE = 1.5;

    /**
     * Value of the y coordinate.
     */
    private static final double Y_VALUE = -2.25;

    /**
     * Value of a colour index.
     */
    private static final int COLOR_INDEX = 5;

    /**
     * Value of a true colour.
     */
    private static final int TRUE_COLOR = 0xFF8040;

    /**
     * Value of a short integer.
     */
    private static final int SHORT_VALUE = 3;

    /**
     * Value of a flags group.
     */
    private static final long FLAGS_VALUE = 4L;

    /**
     * Value of a double.
     */
    private static final double DOUBLE_VALUE = 2.5;

    /**
     * Type of the groups with strings.
     */
    private static final int STRING_TYPE = 0;

    /**
     * Type of the groups with doubles.
     */
    private static final int DOUBLE_TYPE = 1;

    /**
     * Type of the groups with 16-bit integers.
     */
    private static final int SHORT_TYPE = 2;

    /**
     * Type of the groups with 32-bit integers.
     */
    private static final int INT_TYPE = 3;

    /**
     * Type of the groups with 64-bit integers.
     */
    private static final int LONG_TYPE = 4;

    /**
     * Type of the groups with a byte.
     */
    private static final int BYTE_TYPE = 5;

    /**
     * Type of the groups with chunks of binary data.
     */
    private static final int CHUNK_TYPE = 6;

    /**
     * Group codes and the type of their values.
     */
    private static final int[][] TYPES = {
        {0, STRING_TYPE}, {9, STRING_TYPE}, {100, STRING_TYPE}, {102, STRING_TYPE}, {105, STRING_TYPE},
        {300, STRING_TYPE}, {320, STRING_TYPE}, {COMMENT_CODE, STRING_TYPE}, {EXTENDED_CODE, STRING_TYPE},
        {1009, STRING_TYPE}, {410, STRING_TYPE}, {470, STRING_TYPE}, {-1, STRING_TYPE}, {5000, STRING_TYPE},
        {10, DOUBLE_TYPE}, {59, DOUBLE_TYPE}, {210, DOUBLE_TYPE}, {460, DOUBLE_TYPE},
        {EXTENDED_DOUBLE_CODE, DOUBLE_TYPE},
        {60, SHORT_TYPE}, {270, SHORT_TYPE}, {1060, SHORT_TYPE}, {1070, SHORT_TYPE},
        {90, INT_TYPE}, {420, INT_TYPE}, {450, INT_TYPE}, {1071, INT_TYPE},
        {160, LONG_TYPE}, {290, BYTE_TYPE}, {CHUNK_CODE, CHUNK_TYPE}
    };

    /**
     * Content with a group of every type of value.
     */
    private static final String EVERY_TYPE = """
            0 SECTION
            2 ENTITIES
            10 1.5
            20 -2.25
            62 5
            90 70000
            160 5000000000
            290 1
            310 010203
            420 16744512
            1 héllo wörld
            1070 3
            1071 70000
            8
            """;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks that every encoding gives the same groups, with both file accesses.
     *
     * @param encoding encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void next_whenAnyEncoding_readsEveryTypeOfValue(final Encoding encoding) throws IOException, GeometryDataException {
        final var bytes = DXFTestFile.of(EVERY_TYPE).encode(encoding);
        for (final var mapped : new boolean[]{false, true}) {
            try (var fileAccess = open(bytes, mapped)) {
                final var groups = new DXFGroupReader(fileAccess);
                assertEquals(encoding != Encoding.TEXT, groups.isBinary());
                assertEquals(encoding == Encoding.BINARY_WIDE, groups.hasWideCodes());

                assertTrue(groups.next());
                assertEquals(DXFGroupCodes.TYPE, groups.getCode());
                assertEquals("SECTION", groups.getString());
                assertTrue(groups.next());
                assertEquals("ENTITIES", groups.getString());
                assertTrue(groups.next());
                assertEquals(DXFGroupCodes.X, groups.getCode());
                assertEquals(X_VALUE, groups.getDouble(), ABSOLUTE_ERROR);
                assertTrue(groups.next());
                assertEquals(Y_VALUE, groups.getDouble(), ABSOLUTE_ERROR);
                assertTrue(groups.next());
                assertEquals(COLOR_INDEX, groups.getInt());
                assertEquals(COLOR_INDEX, groups.getDouble(), ABSOLUTE_ERROR);
                assertTrue(groups.next());
                assertEquals(BIG_INT, groups.getInt());
                assertTrue(groups.next());
                assertEquals(BIG_LONG, groups.getLong());
                assertEquals(Integer.MAX_VALUE, groups.getInt());
                assertTrue(groups.next());
                assertEquals(1, groups.getInt());
                assertTrue(groups.next());
                assertEquals(CHUNK_CODE, groups.getCode());
                assertTrue(groups.next());
                assertEquals(TRUE_COLOR, groups.getInt());
                assertTrue(groups.next());
                assertEquals("héllo wörld", groups.getString());
                assertTrue(groups.next());
                assertEquals(SHORT_VALUE, groups.getInt());
                assertTrue(groups.next());
                assertEquals(BIG_INT, groups.getInt());
                assertTrue(groups.next());
                assertEquals("", groups.getString());
                assertFalse(groups.next());
                assertTrue(groups.getPosition() > 0);
            }
        }
    }

    /**
     * Checks that the code of 2 bytes of a file with codes of 1 byte is read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void next_whenExtendedCodeInNarrowFile_readsTheCode() throws IOException, GeometryDataException {
        final var bytes = DXFTestFile.of("0 SECTION", EXTENDED_CODE + " app", EXTENDED_DOUBLE_CODE + " 2.5")
                .encode(Encoding.BINARY_NARROW);
        try (var fileAccess = open(bytes, true)) {
            final var groups = new DXFGroupReader(fileAccess);

            assertTrue(groups.next());
            assertTrue(groups.next());
            assertEquals(EXTENDED_CODE, groups.getCode());
            assertEquals("app", groups.getString());
            assertTrue(groups.next());
            assertEquals(EXTENDED_DOUBLE_CODE, groups.getCode());
            assertEquals(DOUBLE_VALUE, groups.getDouble(), ABSOLUTE_ERROR);
            assertEquals("2.5", groups.getString());
            assertFalse(groups.next());
        }
    }

    /**
     * Checks that the size of the codes is detected when the first group is a comment.
     *
     * @param encoding binary encoding.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @ParameterizedTest
    @EnumSource(value = Encoding.class, names = {"BINARY_NARROW", "BINARY_WIDE"})
    void next_whenFirstGroupIsAComment_detectsTheSizeOfCodes(final Encoding encoding)
            throws IOException, GeometryDataException {
        final var bytes = DXFTestFile.of(COMMENT_CODE + " comment", "0 SECTION").encode(encoding);
        try (var fileAccess = open(bytes, true)) {
            final var groups = new DXFGroupReader(fileAccess);

            assertEquals(encoding == Encoding.BINARY_WIDE, groups.hasWideCodes());
            assertTrue(groups.next());
            assertEquals(COMMENT_CODE, groups.getCode());
            assertEquals("comment", groups.getString());
            assertTrue(groups.next());
            assertEquals("SECTION", groups.getString());
        }
    }

    /**
     * Checks the formatting of the numbers of a binary file as text.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void getString_whenNumberOfBinaryFile_formatsIt() throws IOException, GeometryDataException {
        final var bytes = DXFTestFile.of(DXFGroupCodes.FLAGS + " " + FLAGS_VALUE, SCALAR_CODE + " 0.5")
                .encode(Encoding.BINARY_WIDE);
        try (var fileAccess = open(bytes, false)) {
            final var groups = new DXFGroupReader(fileAccess);

            assertTrue(groups.next());
            assertEquals(Long.toString(FLAGS_VALUE), groups.getString());
            assertEquals(FLAGS_VALUE, groups.getLong());
            assertTrue(groups.next());
            assertEquals(0L, groups.getLong());
            assertEquals("0.5", groups.getString());
        }
    }

    /**
     * Checks that blank lines before the code are skipped and that the end of the file is the end of the groups.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void next_whenBlankLinesInText_skipsThem() throws IOException, GeometryDataException {
        final var bytes = "\n  0\nSECTION\n\n\n 2\n  ENTITIES \n\n".getBytes(StandardCharsets.UTF_8);
        try (var fileAccess = open(bytes, true)) {
            final var groups = new DXFGroupReader(fileAccess);

            assertTrue(groups.next());
            assertEquals("SECTION", groups.getString());
            assertTrue(groups.next());
            assertEquals(DXFGroupCodes.NAME, groups.getCode());
            assertEquals("  ENTITIES ", groups.getString());
            assertFalse(groups.next());
        }
    }

    /**
     * Checks empty files and files that only have the sentinel.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void next_whenEmptyFiles_returnsFalse() throws IOException, GeometryDataException {
        try (var fileAccess = open(new byte[0], false)) {
            final var groups = new DXFGroupReader(fileAccess);
            assertFalse(groups.isBinary());
            assertFalse(groups.next());
        }
        try (var fileAccess = open(DXFGroupReader.SENTINEL, true)) {
            final var groups = new DXFGroupReader(fileAccess);
            assertTrue(groups.isBinary());
            assertFalse(groups.hasWideCodes());
            assertFalse(groups.next());
        }
    }

    /**
     * Checks the errors of text files.
     */
    @Test
    void next_whenMalformedText_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> readAll("abc\nvalue\n".getBytes(StandardCharsets.UTF_8)));
        assertThrows(GeometryDataException.class, () -> readAll("  0\n".getBytes(StandardCharsets.UTF_8)));
        assertThrows(GeometryDataException.class, () -> {
            try (var fileAccess = open("10\nabc\n".getBytes(StandardCharsets.UTF_8), true)) {
                final var groups = new DXFGroupReader(fileAccess);
                assertTrue(groups.next());
                groups.getDouble();
            }
        });
        assertThrows(GeometryDataException.class, () -> {
            try (var fileAccess = open("70\n1.5\n".getBytes(StandardCharsets.UTF_8), true)) {
                final var groups = new DXFGroupReader(fileAccess);
                assertTrue(groups.next());
                groups.getLong();
            }
        });
    }

    /**
     * Checks that files that end inside a group are truncated, at every position.
     *
     * @param encoding binary encoding.
     */
    @ParameterizedTest
    @EnumSource(value = Encoding.class, names = {"BINARY_NARROW", "BINARY_WIDE"})
    void next_whenTruncatedBinary_throwsGeometryDataException(final Encoding encoding) {
        final var bytes = DXFTestFile.of("0 SECTION", "10 1.0", "70 2", "90 3", "160 4", "290 1", "310 010203",
                "1 text").encode(encoding);
        var failures = 0;
        for (var length = DXFGroupReader.SENTINEL.length + 1; length < bytes.length; length++) {
            try {
                readAll(Arrays.copyOf(bytes, length));
            } catch (final GeometryDataException e) {
                failures++;
            } catch (final IOException e) {
                throw new IllegalStateException(e);
            }
        }
        assertTrue(failures > 0);
        assertThrows(GeometryDataException.class, () -> readAll(Arrays.copyOf(bytes, bytes.length - 1)));
    }

    /**
     * Checks that a string without end is not read without a limit.
     */
    @Test
    void next_whenStringIsTooLong_throwsGeometryDataException() {
        final var out = new ByteArrayOutputStream();
        out.writeBytes(DXFGroupReader.SENTINEL);
        out.write(0);
        final var text = new byte[TOO_LONG];
        Arrays.fill(text, (byte) 'a');
        out.writeBytes(text);
        out.write(0);

        assertThrows(GeometryDataException.class, () -> readAll(out.toByteArray()));
    }

    /**
     * Checks a long string that fits.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Test
    void next_whenLongString_growsTheBuffer() throws IOException, GeometryDataException {
        final var text = "x".repeat(DXFGroupReader.MAX_STRING_BYTES / 2);
        final var bytes = DXFTestFile.of("1 " + text).encode(Encoding.BINARY_NARROW);
        try (var fileAccess = open(bytes, true)) {
            final var groups = new DXFGroupReader(fileAccess);

            assertTrue(groups.next());
            assertEquals(text, groups.getString());
        }
    }

    /**
     * Checks the types of the values of the ranges of codes.
     */
    @Test
    void typeOf_whenCode_givesTheTypeOfTheRange() {
        for (final var entry : TYPES) {
            assertEquals(entry[1], DXFGroupReader.typeOf(entry[0]), "code " + entry[0]);
        }
    }

    /**
     * Reads all the groups of a file.
     *
     * @param bytes content of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private void readAll(final byte[] bytes) throws IOException, GeometryDataException {
        try (var fileAccess = open(bytes, true)) {
            final var groups = new DXFGroupReader(fileAccess);
            while (groups.next()) {
                groups.getString();
            }
        }
    }

    /**
     * Opens a file access over a file with the content.
     *
     * @param bytes  content of the file.
     * @param mapped whether to map the file.
     * @return file access.
     * @throws IOException if an I/O error occurs.
     */
    private AbstractFileAccess open(final byte[] bytes, final boolean mapped) throws IOException {
        final var file = Files.createTempFile(folder, "dxf", ".dxf");
        Files.write(file, bytes);
        if (mapped) {
            return new MappedFileAccess(file.toFile(), FileChannel.MapMode.READ_ONLY);
        }
        return new FileAccess(file.toFile(), FileChannel.MapMode.READ_ONLY);
    }
}
