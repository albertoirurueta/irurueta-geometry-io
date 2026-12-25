/*
 * Copyright (C) 2015 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.internal.core.TextBuffer;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.EOFException;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link FileAccess}.
 */
class FileAccessTest {

    /**
     * Name of the temporary file used by the read and write tests.
     */
    private static final String FILE_NAME = "readWriteFile";

    /**
     * Number of bytes written into the temporary file used by end of stream tests.
     */
    private static final int CONTENT_LENGTH = 4;

    /**
     * Length of the arrays of bytes written by the array tests.
     */
    private static final int ARRAY_LENGTH = 100;

    /**
     * Offset of the first written byte in the tests that write a part of an array.
     */
    private static final int OFFSET = 2;

    /**
     * Number of bytes written in the tests that write a part of an array.
     */
    private static final int WRITE_LENGTH = 3;

    /**
     * Number of bytes read in the tests that read a part of an array.
     */
    private static final int READ_LENGTH = 2;

    /**
     * Number of bytes read or skipped at the beginning of the position tests.
     */
    private static final int FIRST_CHUNK = 20;

    /**
     * Number of bytes skipped, or position sought, in the position tests.
     */
    private static final int SKIP_COUNT = 20;

    /**
     * Position sought in the seek test.
     */
    private static final int SEEK_POSITION = 10;

    /**
     * Length of the file used by the huge skip tests.
     */
    private static final int SKIP_FILE_LENGTH = 4;

    /**
     * Number of bytes remaining after skipping the first one in the huge skip tests.
     */
    private static final int SKIP_REMAINING = 3;

    /**
     * Number of bytes skipped once the end of the file has been reached.
     */
    private static final int SKIP_BEYOND_END = 10;

    /**
     * Int value written at the sparse offset.
     */
    private static final int SPARSE_INT = 0x01020304;

    /**
     * Long value written next to the int value at the sparse offset.
     */
    private static final long SPARSE_LONG = 123456789L;

    /**
     * Int value written across the 2 GB boundary.
     */
    private static final int CROSSING_INT = 0xCAFEBABE;

    /**
     * Byte value used by the single byte tests.
     */
    private static final byte BYTE_VALUE = 100;

    /**
     * Unsigned byte value used by the tests.
     */
    private static final short UNSIGNED_BYTE_VALUE = 200;

    /**
     * Short value used by the tests.
     */
    private static final short SHORT_VALUE = -3252;

    /**
     * Unsigned short value used by the tests.
     */
    private static final int UNSIGNED_SHORT_VALUE = 45645;

    /**
     * Int value used by the tests.
     */
    private static final int INT_VALUE = -5636634;

    /**
     * Unsigned int value used by the tests.
     */
    private static final long UNSIGNED_INT_VALUE = 436680954L;

    /**
     * Long value used by the tests.
     */
    private static final long LONG_VALUE = -436680954L;

    /**
     * Float value used by the tests.
     */
    private static final float FLOAT_VALUE = 234523.34f;

    /**
     * Double value used by the tests.
     */
    private static final double DOUBLE_VALUE = 234523.344545;

    /**
     * Text with two lines used by the text tests.
     */
    private static final String TWO_LINES = "first line\nsecond line";

    /**
     * Text with multi-byte UTF-8 characters (2, 3 and 4 bytes) separated by line feeds.
     */
    private static final String UTF8_LINES = "ma\u00f1ana\n\u65e5\u672c\n\ud83d\ude00";

    /**
     * Text with multi-byte UTF-8 characters (2, 3 and 4 bytes) separated by spaces, tabs and line feeds.
     */
    private static final String UTF8_WORDS = "ma\u00f1ana \u65e5\u672c\t\ud83d\ude00\nend";

    /**
     * Length of the file used by the tests that use several pages. It has more pages than are kept in memory.
     */
    private static final int PAGED_LENGTH = (FileAccess.PAGE_COUNT + 4) * FileAccess.PAGE_SIZE + 123;

    /**
     * Seed of the random contents and operations.
     */
    private static final long SEED = 1234L;

    /**
     * Number of random operations compared with a memory mapped access.
     */
    private static final int OPERATIONS = 20000;

    /**
     * Maximum length of the arrays read by random operations, larger than a page.
     */
    private static final int MAX_RANDOM_ARRAY = FileAccess.PAGE_SIZE + 100;

    /**
     * Characters used to create random contents. Each one is one byte of the file.
     */
    private static final String RANDOM_CHARACTERS = "0123456789.-abc \t\r\n\u00c3\u00b1";

    /**
     * Number of bytes before the end of a page where values are split.
     */
    private static final int SPLIT = 3;

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a read and write file is created by the constructor.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenReadWriteMode_createsFile() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertNotNull(fileAccess);
        }
        assertTrue(f.delete());
    }

    /**
     * Checks that a single byte can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenSingleByte_readReturnsSameByte() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            fileAccess.write(BYTE_VALUE);
        }
        assertEquals(1, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(BYTE_VALUE, fileAccess.read());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that an array of bytes can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenArrayOfBytes_readFillsSameBytes() throws IOException {
        final var f = newFile();
        final var bytes = sequentialBytes(ARRAY_LENGTH);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            fileAccess.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        final var bytes2 = new byte[ARRAY_LENGTH];
        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            fileAccess.read(bytes2);
        }

        for (var i = 0; i < ARRAY_LENGTH; i++) {
            assertEquals(bytes[i], bytes2[i]);
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a part of an array of bytes can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenOffsetAndLength_readFillsSameBytes() throws IOException {
        final var f = newFile();
        final var bytes = sequentialBytes(ARRAY_LENGTH);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            fileAccess.write(bytes, OFFSET, WRITE_LENGTH);
        }
        assertEquals(WRITE_LENGTH, f.length());

        final var bytes2 = new byte[WRITE_LENGTH];
        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            fileAccess.read(bytes2, 0, READ_LENGTH);
        }

        for (var i = 0; i < READ_LENGTH; i++) {
            assertEquals(bytes[OFFSET + i], bytes2[i]);
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that an array of bytes can be written and fully read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readFully_whenArrayOfBytes_fillsSameBytes() throws IOException {
        final var f = newFile();
        final var bytes = sequentialBytes(ARRAY_LENGTH);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            fileAccess.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        final var bytes2 = new byte[ARRAY_LENGTH];
        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            fileAccess.readFully(bytes2);
        }

        for (var i = 0; i < ARRAY_LENGTH; i++) {
            assertEquals(bytes[i], bytes2[i]);
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a part of an array of bytes can be written and fully read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readFully_whenOffsetAndLength_fillsSameBytes() throws IOException {
        final var f = newFile();
        final var bytes = sequentialBytes(ARRAY_LENGTH);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            fileAccess.write(bytes, OFFSET, WRITE_LENGTH);
        }
        assertEquals(WRITE_LENGTH, f.length());

        final var bytes2 = new byte[WRITE_LENGTH];
        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            fileAccess.readFully(bytes2, 0, READ_LENGTH);
        }

        for (var i = 0; i < READ_LENGTH; i++) {
            assertEquals(bytes[OFFSET + i], bytes2[i]);
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that skipping bytes moves the position and that the remaining bytes are read correctly.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void skip_whenCountGiven_advancesPosition() throws IOException {
        final var f = newFile();
        final var bytes = sequentialBytes(ARRAY_LENGTH);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            var bytes2 = new byte[FIRST_CHUNK];
            fileAccess.read(bytes2);

            assertEquals(FIRST_CHUNK, fileAccess.getPosition());
            for (var i = 0; i < FIRST_CHUNK; i++) {
                assertEquals(bytes[i], bytes2[i]);
            }

            fileAccess.skip(SKIP_COUNT);
            final var skipped = FIRST_CHUNK + SKIP_COUNT;
            assertEquals(skipped, fileAccess.getPosition());

            // read remaining bytes
            bytes2 = new byte[ARRAY_LENGTH - skipped];
            fileAccess.read(bytes2);

            for (var i = 0; i < bytes2.length; i++) {
                assertEquals(bytes[skipped + i], bytes2[i]);
            }
            assertEquals(ARRAY_LENGTH, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that seeking to a position changes the position and the remaining bytes are read correctly.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenPositionGiven_readsFromThatPosition() throws IOException {
        final var f = newFile();
        final var bytes = sequentialBytes(ARRAY_LENGTH);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            var bytes2 = new byte[FIRST_CHUNK];
            fileAccess.read(bytes2);

            assertEquals(FIRST_CHUNK, fileAccess.getPosition());
            for (var i = 0; i < FIRST_CHUNK; i++) {
                assertEquals(bytes[i], bytes2[i]);
            }

            fileAccess.seek(SEEK_POSITION);
            assertEquals(SEEK_POSITION, fileAccess.getPosition());

            // read remaining bytes
            bytes2 = new byte[ARRAY_LENGTH - SEEK_POSITION];
            fileAccess.read(bytes2);

            for (var i = 0; i < bytes2.length; i++) {
                assertEquals(bytes[SEEK_POSITION + i], bytes2[i]);
            }
            assertEquals(ARRAY_LENGTH, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that booleans can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeBoolean_whenTrueAndFalse_readBooleanReturnsSameValues() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeBoolean(true);
            fileAccess.writeBoolean(false);
        }
        assertEquals(2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertTrue(fileAccess.readBoolean());
            assertFalse(fileAccess.readBoolean());
            assertEquals(2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a byte can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeByte_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeByte(BYTE_VALUE);
            assertEquals(Byte.BYTES, fileAccess.getPosition());
        }
        assertEquals(Byte.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(BYTE_VALUE, fileAccess.readByte());
            assertEquals(Byte.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a unsigned byte can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedByte_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeUnsignedByte(UNSIGNED_BYTE_VALUE);
            assertEquals(Byte.BYTES, fileAccess.getPosition());
        }
        assertEquals(Byte.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(UNSIGNED_BYTE_VALUE, fileAccess.readUnsignedByte());
            assertEquals(Byte.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a short can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeShort_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeShort(SHORT_VALUE);
            assertEquals(Short.BYTES, fileAccess.getPosition());
        }
        assertEquals(Short.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(SHORT_VALUE, fileAccess.readShort());
            assertEquals(Short.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a short written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeShort_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeShort(SHORT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Short.BYTES, fileAccess.getPosition());
            fileAccess.writeShort(SHORT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Short.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Short.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(SHORT_VALUE, fileAccess.readShort(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Short.BYTES, fileAccess.getPosition());
            assertEquals(SHORT_VALUE, fileAccess.readShort(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Short.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a unsigned short can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedShort_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeUnsignedShort(UNSIGNED_SHORT_VALUE);
            assertEquals(Short.BYTES, fileAccess.getPosition());
        }
        assertEquals(Short.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(UNSIGNED_SHORT_VALUE, fileAccess.readUnsignedShort());
            assertEquals(Short.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a unsigned short written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedShort_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeUnsignedShort(UNSIGNED_SHORT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Short.BYTES, fileAccess.getPosition());
            fileAccess.writeUnsignedShort(UNSIGNED_SHORT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Short.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Short.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(UNSIGNED_SHORT_VALUE, fileAccess.readUnsignedShort(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Short.BYTES, fileAccess.getPosition());
            assertEquals(UNSIGNED_SHORT_VALUE, fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Short.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a int can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeInt_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeInt(INT_VALUE);
            assertEquals(Integer.BYTES, fileAccess.getPosition());
        }
        assertEquals(Integer.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(INT_VALUE, fileAccess.readInt());
            assertEquals(Integer.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a int written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeInt_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeInt(INT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Integer.BYTES, fileAccess.getPosition());
            fileAccess.writeInt(INT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Integer.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Integer.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(INT_VALUE, fileAccess.readInt(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Integer.BYTES, fileAccess.getPosition());
            assertEquals(INT_VALUE, fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Integer.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a unsigned int can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedInt_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeUnsignedInt(UNSIGNED_INT_VALUE);
            assertEquals(Integer.BYTES, fileAccess.getPosition());
        }
        assertEquals(Integer.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(UNSIGNED_INT_VALUE, fileAccess.readUnsignedInt());
            assertEquals(Integer.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a unsigned int written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedInt_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeUnsignedInt(UNSIGNED_INT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Integer.BYTES, fileAccess.getPosition());
            fileAccess.writeUnsignedInt(UNSIGNED_INT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Integer.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Integer.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(UNSIGNED_INT_VALUE, fileAccess.readUnsignedInt(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Integer.BYTES, fileAccess.getPosition());
            assertEquals(UNSIGNED_INT_VALUE, fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Integer.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a long can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeLong_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeLong(LONG_VALUE);
            assertEquals(Long.BYTES, fileAccess.getPosition());
        }
        assertEquals(Long.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(LONG_VALUE, fileAccess.readLong());
            assertEquals(Long.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a long written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeLong_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeLong(LONG_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Long.BYTES, fileAccess.getPosition());
            fileAccess.writeLong(LONG_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Long.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Long.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(LONG_VALUE, fileAccess.readLong(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Long.BYTES, fileAccess.getPosition());
            assertEquals(LONG_VALUE, fileAccess.readLong(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Long.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a float can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeFloat_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeFloat(FLOAT_VALUE);
            assertEquals(Float.BYTES, fileAccess.getPosition());
        }
        assertEquals(Float.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(FLOAT_VALUE, fileAccess.readFloat(), 0.0);
            assertEquals(Float.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a float written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeFloat_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeFloat(FLOAT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Float.BYTES, fileAccess.getPosition());
            fileAccess.writeFloat(FLOAT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Float.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Float.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(FLOAT_VALUE, fileAccess.readFloat(EndianType.BIG_ENDIAN_TYPE), 0.0);
            assertEquals(Float.BYTES, fileAccess.getPosition());
            assertEquals(FLOAT_VALUE, fileAccess.readFloat(EndianType.LITTLE_ENDIAN_TYPE), 0.0);
            assertEquals(Float.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a double can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeDouble_whenReadBack_returnsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeDouble(DOUBLE_VALUE);
            assertEquals(Double.BYTES, fileAccess.getPosition());
        }
        assertEquals(Double.BYTES, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(DOUBLE_VALUE, fileAccess.readDouble(), 0.0);
            assertEquals(Double.BYTES, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that a double written with big and little endian can be read back with the same endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeDouble_whenBigAndLittleEndian_readsSameValue() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeDouble(DOUBLE_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Double.BYTES, fileAccess.getPosition());
            fileAccess.writeDouble(DOUBLE_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Double.BYTES * 2, fileAccess.getPosition());
        }
        assertEquals(Double.BYTES * 2, f.length());

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.getPosition());
            assertEquals(DOUBLE_VALUE, fileAccess.readDouble(EndianType.BIG_ENDIAN_TYPE), 0.0);
            assertEquals(Double.BYTES, fileAccess.getPosition());
            assertEquals(DOUBLE_VALUE, fileAccess.readDouble(EndianType.LITTLE_ENDIAN_TYPE), 0.0);
            assertEquals(Double.BYTES * 2, fileAccess.getPosition());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that two lines are read one after the other.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readLine_whenTwoLines_returnsEachLine() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeASCII(TWO_LINES);
        }

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            final var firstLine = fileAccess.readLine();
            final var secondLine = fileAccess.readLine();

            assertEquals("first line", firstLine);
            assertEquals("second line", secondLine);
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that words are read one after the other and that null is returned once the end is reached.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readWord_whenTwoLines_returnsWordsAndNullAtEnd() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeASCII(TWO_LINES);
        }

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            final var firstWord = fileAccess.readWord();
            final var secondWord = fileAccess.readWord();
            final var thirdWord = fileAccess.readWord();
            final var fourthWord = fileAccess.readWord();
            // this is null because end is reached
            final var fifthWord = fileAccess.readWord();

            assertEquals("first", firstWord);
            assertEquals("line", secondWord);
            assertEquals("second", thirdWord);
            assertEquals("line", fourthWord);
            assertNull(fifthWord);
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that UTF text can be written and read back.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUTF_whenReadBack_returnsSameText() throws IOException {
        final var f = newFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, fileAccess.getPosition());
            fileAccess.writeUTF(TWO_LINES);
        }

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(TWO_LINES, fileAccess.readUTF());
        }
        assertTrue(f.exists());
        assertTrue(f.delete());
    }

    /**
     * Checks that reading a single byte once the end of the stream has been reached returns -1.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenEndOfStreamReached_returnsMinusOne() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertEquals(CONTENT_LENGTH, fileAccess.read(new byte[CONTENT_LENGTH]));

            assertEquals(-1, fileAccess.read());
        }
    }

    /**
     * Checks that reading an array once the end of the stream has been reached returns -1.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenArrayAndEndOfStreamReached_returnsMinusOne() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            final var buffer = new byte[CONTENT_LENGTH];
            assertEquals(CONTENT_LENGTH, fileAccess.read(buffer));

            assertEquals(-1, fileAccess.read(buffer));
        }
    }

    /**
     * Checks that reading an array with offset and length once the end of the stream has been reached returns -1.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenOffsetAndLengthAndEndOfStreamReached_returnsMinusOne() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            final var buffer = new byte[CONTENT_LENGTH];
            assertEquals(CONTENT_LENGTH, fileAccess.read(buffer));

            assertEquals(-1, fileAccess.read(buffer, 0, CONTENT_LENGTH));
        }
    }

    /**
     * Checks that skipping a negative number of bytes does not move the position.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void skip_whenNegative_returnsZero() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.skip(-1));
            assertEquals(0, fileAccess.getPosition());
        }
    }

    /**
     * Checks that an empty pattern is rejected when reading until any of the given characters is found.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readUntilAnyOfTheseCharactersIsFound_whenEmptyPattern_throwsIllegalArgumentException()
            throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertThrows(IllegalArgumentException.class, () -> fileAccess.readUntilAnyOfTheseCharactersIsFound(""));
        }
    }

    /**
     * Checks that data can be written and read at offsets beyond Integer.MAX_VALUE when streaming.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenOffsetBeyondIntegerMaxValue_readsAndWritesData() throws IOException {
        final var offset = Integer.MAX_VALUE + 16L;
        final var f = createSparseFile("sparse.bin", offset + 64L);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            fileAccess.seek(offset);
            assertEquals(offset, fileAccess.getPosition());
            fileAccess.writeInt(SPARSE_INT);
            fileAccess.writeLong(SPARSE_LONG);
            assertEquals(offset + 12L, fileAccess.getPosition());

            // crossing the 2 GB boundary
            final var crossing = Integer.MAX_VALUE - 2L;
            fileAccess.seek(crossing);
            fileAccess.writeInt(CROSSING_INT);
            fileAccess.seek(crossing);
            assertEquals(CROSSING_INT, fileAccess.readInt());
            assertEquals(crossing + 4L, fileAccess.getPosition());

            fileAccess.seek(offset);
            assertEquals(SPARSE_INT, fileAccess.readInt());
            assertEquals(SPARSE_LONG, fileAccess.readLong());

            // skipping beyond 2 GB
            fileAccess.seek(0);
            assertEquals(offset, fileAccess.skip(offset));
            assertEquals(offset, fileAccess.getPosition());
            assertEquals(SPARSE_INT, fileAccess.readInt());

            // end of file
            fileAccess.seek(offset + 64L);
            assertTrue(fileAccess.isEndOfStream());
            assertEquals(-1, fileAccess.read());
        }
    }

    /**
     * Checks that skipping a huge number of bytes is bounded by the file size.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void skip_whenHugeCount_isBoundedByRemainingBytes() throws IOException {
        final var f = tempDir.resolve("skip.bin").toFile();
        Files.write(f.toPath(), new byte[]{1, 2, 3, 4});

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, fileAccess.skip(-1));
            assertEquals(1, fileAccess.skip(1));
            assertEquals(SKIP_REMAINING, fileAccess.skip(Long.MAX_VALUE));
            assertEquals(SKIP_FILE_LENGTH, fileAccess.getPosition());
            assertEquals(0, fileAccess.skip(SKIP_BEYOND_END));
        }
    }

    /**
     * Checks that lines containing 2-, 3- and 4-byte UTF-8 characters are decoded correctly and that the
     * position matches the number of bytes consumed.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readLine_whenUtf8Characters_decodesLinesAndPositions() throws IOException {
        final var f = tempDir.resolve("utf8Lines.txt").toFile();
        Files.write(f.toPath(), UTF8_LINES.getBytes(StandardCharsets.UTF_8));

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            var position = 0L;
            for (final var line : UTF8_LINES.split("\n")) {
                assertEquals(line, fileAccess.readLine());
                position += utf8Length(line);
                // the last line has no terminator
                if (position < f.length()) {
                    position++;
                }
                assertEquals(position, fileAccess.getPosition());
            }
            assertNull(fileAccess.readLine());
        }
    }

    /**
     * Checks that lines ending in LF, CRLF or a lone CR are split in the same way by both file accesses, without
     * keeping terminators, and that the position is right after the whole terminator.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readLine_whenMixedLineTerminators_returnsLinesWithoutTerminators() throws IOException {
        final var f = tempDir.resolve("terminators.txt").toFile();
        final var lines = List.of("a", "b", "", "c", "d");
        final var terminators = List.of("\r\n", "\n", "\r\n", "\r", "\r");
        final var content = new StringBuilder();
        for (var i = 0; i < lines.size(); i++) {
            content.append(lines.get(i)).append(terminators.get(i));
        }
        Files.write(f.toPath(), content.toString().getBytes(StandardCharsets.US_ASCII));

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            var position = 0L;
            for (var i = 0; i < lines.size(); i++) {
                assertEquals(lines.get(i), fileAccess.readLine());
                position += lines.get(i).length() + terminators.get(i).length();
                assertEquals(position, fileAccess.getPosition());
            }
            assertNull(fileAccess.readLine());
        }
    }

    /**
     * Checks that words containing multi-byte UTF-8 characters are decoded correctly and that reading
     * continues at the right place.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readWord_whenUtf8Characters_decodesWordsAndPositions() throws IOException {
        final var f = tempDir.resolve("utf8Words.txt").toFile();
        Files.write(f.toPath(), UTF8_WORDS.getBytes(StandardCharsets.UTF_8));

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            final var words = UTF8_WORDS.split("[ \t\n]");
            var position = 0L;
            // the last word is not followed by any separator
            for (var i = 0; i < words.length - 1; i++) {
                assertEquals(words[i], fileAccess.readWord());
                position += utf8Length(words[i]) + 1;
                assertEquals(position, fileAccess.getPosition());
            }
            assertEquals("end", fileAccess.readWord());
            assertNull(fileAccess.readWord());
        }
    }

    /**
     * Checks that reading until a stop character decodes multi-byte UTF-8 characters.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readUntilAnyOfTheseCharactersIsFound_whenUtf8Characters_decodesText() throws IOException {
        final var f = tempDir.resolve("utf8Until.bin").toFile();
        final var bytes = "\u65e5\u672c;ma\u00f1ana|".getBytes(StandardCharsets.UTF_8);
        Files.write(f.toPath(), bytes);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals("\u65e5\u672c", fileAccess.readUntilAnyOfTheseCharactersIsFound(";"));
            assertEquals(utf8Length("\u65e5\u672c;"), fileAccess.getPosition());
            assertEquals("ma\u00f1ana", fileAccess.readUntilAnyOfTheseCharactersIsFound("|"));
            assertEquals(bytes.length, fileAccess.getPosition());
            assertTrue(fileAccess.isEndOfStream());
            assertEquals("", fileAccess.readUntilAnyOfTheseCharactersIsFound("|"));
        }
    }

    /**
     * Checks that malformed UTF-8 bytes are decoded as the replacement character.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readUntilAnyOfTheseCharactersIsFound_whenMalformedUtf8_decodesReplacementCharacter()
            throws IOException {
        final var f = tempDir.resolve("malformed.bin").toFile();
        final var bytes = new byte[]{'m', (byte) 0xff, 'x', '|'};
        Files.write(f.toPath(), bytes);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals("m\ufffdx", fileAccess.readUntilAnyOfTheseCharactersIsFound("|"));
            assertEquals(bytes.length, fileAccess.getPosition());
            assertTrue(fileAccess.isEndOfStream());
        }
    }

    /**
     * Checks that unsigned bytes at their boundaries survive a write and read round trip.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedByte_whenBoundaryValues_readReturnsSameValues() throws IOException {
        final var f = tempDir.resolve("unsignedByteBoundaries.bin").toFile();
        final var values = new short[]{0, Byte.MAX_VALUE, Byte.MAX_VALUE + 1, 255};

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            for (final var v : values) {
                fileAccess.writeUnsignedByte(v);
            }
        }

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            for (final var v : values) {
                assertEquals(v, fileAccess.readUnsignedByte());
            }
            assertTrue(fileAccess.isEndOfStream());
        }
    }

    /**
     * Checks that unsigned shorts at their boundaries survive a write and read round trip, with the default and
     * explicit endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedShort_whenBoundaryValues_readReturnsSameValues() throws IOException {
        final var f = tempDir.resolve("unsignedShortBoundaries.bin").toFile();
        final var values = new int[]{0, Short.MAX_VALUE, Short.MAX_VALUE + 1, 0xffff};

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            for (final var v : values) {
                fileAccess.writeUnsignedShort(v);
                fileAccess.writeUnsignedShort(v, EndianType.BIG_ENDIAN_TYPE);
                fileAccess.writeUnsignedShort(v, EndianType.LITTLE_ENDIAN_TYPE);
            }
        }

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            for (final var v : values) {
                assertEquals(v, fileAccess.readUnsignedShort());
                assertEquals(v, fileAccess.readUnsignedShort(EndianType.BIG_ENDIAN_TYPE));
                assertEquals(v, fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE));
            }
            assertTrue(fileAccess.isEndOfStream());
        }
    }

    /**
     * Checks that unsigned ints at their boundaries survive a write and read round trip, with the default and
     * explicit endian types.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void writeUnsignedInt_whenBoundaryValues_readReturnsSameValues() throws IOException {
        final var f = tempDir.resolve("unsignedIntBoundaries.bin").toFile();
        final var values = new long[]{0L, Integer.MAX_VALUE, Integer.MAX_VALUE + 1L, 0xffffffffL};

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            for (final var v : values) {
                fileAccess.writeUnsignedInt(v);
                fileAccess.writeUnsignedInt(v, EndianType.BIG_ENDIAN_TYPE);
                fileAccess.writeUnsignedInt(v, EndianType.LITTLE_ENDIAN_TYPE);
            }
        }

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            for (final var v : values) {
                assertEquals(v, fileAccess.readUnsignedInt());
                assertEquals(v, fileAccess.readUnsignedInt(EndianType.BIG_ENDIAN_TYPE));
                assertEquals(v, fileAccess.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE));
            }
            assertTrue(fileAccess.isEndOfStream());
        }
    }

    /**
     * Checks that values of every width split between two pages are read correctly.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readValues_whenSplitBetweenPages_returnsSameValuesAsBuffer() throws IOException {
        final var contents = randomContents();
        final var buffer = ByteBuffer.wrap(contents);
        final var split = FileAccess.PAGE_SIZE - SPLIT;

        try (final var fileAccess = new FileAccess(pagedFile(contents), FileChannel.MapMode.READ_ONLY)) {
            fileAccess.seek(split);
            assertEquals(buffer.getLong(split), fileAccess.readLong());
            fileAccess.seek(2L * FileAccess.PAGE_SIZE - 1);
            assertEquals(buffer.getShort(2 * FileAccess.PAGE_SIZE - 1), fileAccess.readShort());
            fileAccess.seek(3L * FileAccess.PAGE_SIZE - SPLIT);
            assertEquals(buffer.getInt(3 * FileAccess.PAGE_SIZE - SPLIT), fileAccess.readInt());
            fileAccess.seek(4L * FileAccess.PAGE_SIZE - SPLIT);
            assertEquals(buffer.getDouble(4 * FileAccess.PAGE_SIZE - SPLIT), fileAccess.readDouble());
            assertEquals(4L * FileAccess.PAGE_SIZE - SPLIT + Double.BYTES, fileAccess.getPosition());
        }
    }

    /**
     * Checks that lines and words crossing pages, and a CRLF split between two of them, are read correctly.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readLine_whenTextCrossesPages_returnsWholeText() throws IOException {
        final var first = "a".repeat(FileAccess.PAGE_SIZE - 1);
        final var second = "b".repeat(2 * FileAccess.PAGE_SIZE);
        final var f = pagedFile((first + "\r\n" + second + " c\rd").getBytes(StandardCharsets.US_ASCII));

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(first, fileAccess.readLine());
            assertEquals(FileAccess.PAGE_SIZE + 1L, fileAccess.getPosition());
            assertEquals(second, fileAccess.readWord());
            assertEquals("c", fileAccess.readLine());
            assertEquals("d", fileAccess.readLine());
            assertNull(fileAccess.readLine());
            assertNull(fileAccess.readWord());
            assertEquals("", fileAccess.readUntilAnyOfTheseCharactersIsFound(" "));
        }
    }

    /**
     * Checks that lines and words read into a buffer have the same text and leave the same position as with a
     * memory mapped access, up to the end of the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readWordInto_whenWholeFile_matchesMappedFileAccess() throws IOException {
        final var f = pagedFile(randomContents());
        final var expected = new TextBuffer();
        final var actual = new TextBuffer();

        try (final var mapped = new MappedFileAccess(f, FileChannel.MapMode.READ_ONLY);
             final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            while (mapped.readWordInto(expected)) {
                assertTrue(fileAccess.readWordInto(actual));
                assertEquals(expected.toString(), actual.toString());
                assertEquals(mapped.getPosition(), fileAccess.getPosition());
            }
            assertFalse(fileAccess.readWordInto(actual));
            assertEquals(0, actual.length());
        }
    }

    /**
     * Checks that a lone carriage return at the end of the file ends the line.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readLine_whenCarriageReturnAtEnd_returnsLine() throws IOException {
        final var f = pagedFile("a\r".getBytes(StandardCharsets.US_ASCII));

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals("a", fileAccess.readLine());
            assertTrue(fileAccess.isEndOfStream());
            assertNull(fileAccess.readLine());
        }
    }

    /**
     * Checks that reading alternately from more distant positions than the pages kept in memory returns the right
     * values.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenAlternatingDistantPositions_returnsValues() throws IOException {
        final var contents = randomContents();
        final var buffer = ByteBuffer.wrap(contents);
        final var pageCount = contents.length / FileAccess.PAGE_SIZE;

        try (final var fileAccess = new FileAccess(pagedFile(contents), FileChannel.MapMode.READ_ONLY)) {
            for (var i = 0; i < 3 * pageCount; i++) {
                final var near = i % FileAccess.PAGE_SIZE;
                final var far = (i % pageCount) * FileAccess.PAGE_SIZE + near;
                fileAccess.seek(near);
                assertEquals(buffer.getInt(near), fileAccess.readInt());
                fileAccess.seek(far);
                assertEquals(buffer.getInt(far), fileAccess.readInt());
            }
        }
    }

    /**
     * Checks that arrays of at least a page, and smaller ones across pages, are read from the current position.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readFully_whenLargeAndSmallArrays_returnsContents() throws IOException {
        final var contents = randomContents();
        final var large = new byte[2 * FileAccess.PAGE_SIZE];
        final var small = new byte[FileAccess.PAGE_SIZE - 1];

        try (final var fileAccess = new FileAccess(pagedFile(contents), FileChannel.MapMode.READ_ONLY)) {
            fileAccess.seek(SPLIT);
            fileAccess.readFully(large);
            fileAccess.readFully(small);

            var position = SPLIT;
            assertArrayEquals(Arrays.copyOfRange(contents, position, position + large.length), large);
            position += large.length;
            assertArrayEquals(Arrays.copyOfRange(contents, position, position + small.length), small);
            assertEquals(position + small.length, fileAccess.getPosition());

            fileAccess.seek(contents.length);
            assertEquals(-1, fileAccess.read(large));
            assertEquals(-1, fileAccess.read(small));
            assertEquals(0, fileAccess.read(small, 0, 0));
            assertThrows(EOFException.class, () -> fileAccess.readFully(small));
            assertThrows(IndexOutOfBoundsException.class, () -> fileAccess.readFully(small, 0, -1));
        }
    }

    /**
     * Checks that reading a value beyond the end of the file throws an exception and leaves the position at the end.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void readInt_whenNotEnoughBytes_throwsEOFExceptionAtEnd() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            fileAccess.seek(CONTENT_LENGTH - 1L);

            assertThrows(EOFException.class, fileAccess::readInt);
            assertEquals(CONTENT_LENGTH, fileAccess.getPosition());
            assertThrows(EOFException.class, fileAccess::readBoolean);
        }
    }

    /**
     * Checks the behaviour after seeking beyond the end of the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenBeyondEnd_behavesAsEndOfFile() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            final var position = 2L * FileAccess.PAGE_SIZE;
            fileAccess.seek(position);

            assertEquals(-1, fileAccess.read());
            assertThrows(EOFException.class, fileAccess::readLong);
            assertNull(fileAccess.readLine());
            assertNull(fileAccess.readWord());
            assertTrue(fileAccess.isEndOfStream());
            assertEquals(0, fileAccess.skip(1));
            assertEquals(position, fileAccess.getPosition());
        }
    }

    /**
     * Checks that a negative position is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenNegative_throwsIOException() throws IOException {
        try (final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertThrows(IOException.class, () -> fileAccess.seek(-1));
        }
    }

    /**
     * Checks that nothing can be done once closed, even with data already in memory.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void close_whenAlreadyRead_laterOperationsThrowIOException() throws IOException {
        final var fileAccess = new FileAccess(contentFile(), FileChannel.MapMode.READ_ONLY);
        assertEquals(0, fileAccess.read());
        fileAccess.close();

        assertThrows(IOException.class, fileAccess::read);
        assertThrows(IOException.class, fileAccess::readInt);
        assertThrows(IOException.class, fileAccess::readLine);
        assertThrows(IOException.class, fileAccess::readWord);
        assertThrows(IOException.class, fileAccess::getPosition);
        assertThrows(IOException.class, fileAccess::isEndOfStream);
        assertThrows(IOException.class, () -> fileAccess.seek(0));
        assertThrows(IOException.class, () -> fileAccess.read(new byte[0]));
        assertThrows(IOException.class, () -> fileAccess.write(0));
    }

    /**
     * Checks that data written after being read is read again with its new value, and the other way round.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenAlternatedWithReads_readsNewValues() throws IOException {
        final var contents = randomContents();

        try (final var fileAccess = new FileAccess(pagedFile(contents), FileChannel.MapMode.READ_WRITE)) {
            assertEquals(ByteBuffer.wrap(contents).getInt(0), fileAccess.readInt());
            fileAccess.seek(0);
            fileAccess.writeInt(SPARSE_INT);
            assertEquals(Integer.BYTES, fileAccess.getPosition());
            assertEquals(ByteBuffer.wrap(contents).getInt(Integer.BYTES), fileAccess.readInt());
            fileAccess.writeByte(BYTE_VALUE);
            assertEquals(2 * Integer.BYTES + 1, fileAccess.getPosition());

            fileAccess.seek(0);
            assertEquals(SPARSE_INT, fileAccess.readInt());
            fileAccess.seek(2L * Integer.BYTES);
            assertEquals(BYTE_VALUE, fileAccess.readByte());

            fileAccess.seek(contents.length);
            assertTrue(fileAccess.isEndOfStream());
            fileAccess.writeLong(SPARSE_LONG);
            fileAccess.seek(contents.length);
            assertFalse(fileAccess.isEndOfStream());
            assertEquals(SPARSE_LONG, fileAccess.readLong());
        }
    }

    /**
     * Checks that consecutive writes are stored one after another, and that a write made after reading or seeking
     * back to the position where the previous write ended is stored at that position.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenConsecutiveAndAfterReadingElsewhere_storesValuesAtCurrentPosition() throws IOException {
        final var contents = randomContents();
        final var f = pagedFile(contents);

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            fileAccess.writeInt(SPARSE_INT);
            fileAccess.writeLong(SPARSE_LONG);
            fileAccess.writeByte(BYTE_VALUE);
            final var end = fileAccess.getPosition();

            // reading another page moves the file and loads a page, then the position of the last write is restored
            fileAccess.seek(contents.length - 1L);
            assertEquals(contents[contents.length - 1], fileAccess.readByte());
            fileAccess.seek(end);
            fileAccess.writeInt(SPARSE_INT);

            // a page that holds the written position is not kept by the following write
            fileAccess.seek(0);
            assertEquals(SPARSE_INT, fileAccess.readInt());
            fileAccess.seek(end + Integer.BYTES);
            fileAccess.writeByte(BYTE_VALUE);
        }

        final var expected = ByteBuffer.wrap(contents.clone());
        expected.putInt(SPARSE_INT).putLong(SPARSE_LONG).put(BYTE_VALUE).putInt(SPARSE_INT).put(BYTE_VALUE);
        assertArrayEquals(expected.array(), Files.readAllBytes(f.toPath()));
    }

    /**
     * Checks that a read-only instance finds the data appended by another writer after the end of the file had been
     * reached, when checking the end of the file, reading and skipping.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void isEndOfStream_whenReadOnlyFileGrows_returnsFalseAndNewDataIsRead() throws IOException {
        final var f = contentFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(CONTENT_LENGTH, fileAccess.skip(Long.MAX_VALUE));
            assertTrue(fileAccess.isEndOfStream());
            assertEquals(-1, fileAccess.read());

            Files.write(f.toPath(), new byte[]{BYTE_VALUE, BYTE_VALUE}, StandardOpenOption.APPEND);

            assertFalse(fileAccess.isEndOfStream());
            assertEquals(BYTE_VALUE, fileAccess.read());
            assertEquals(1, fileAccess.skip(Long.MAX_VALUE));
            assertTrue(fileAccess.isEndOfStream());
        }
    }

    /**
     * Checks that data appended by another writer is read after the end of the file had been reached.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenFileGrows_returnsNewData() throws IOException {
        final var f = contentFile();

        try (final var fileAccess = new FileAccess(f, FileChannel.MapMode.READ_WRITE)) {
            assertEquals(CONTENT_LENGTH, fileAccess.read(new byte[CONTENT_LENGTH]));
            assertEquals(-1, fileAccess.read());

            Files.write(f.toPath(), new byte[]{BYTE_VALUE}, StandardOpenOption.APPEND);

            assertFalse(fileAccess.isEndOfStream());
            assertEquals(BYTE_VALUE, fileAccess.read());
        }
    }

    /**
     * Checks that a random sequence of operations has the same results as with a memory mapped access.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenRandomOperations_matchesMappedFileAccess() throws IOException {
        final var f = pagedFile(randomContents());
        final var random = new Random(SEED);

        try (final var expected = new MappedFileAccess(f, FileChannel.MapMode.READ_ONLY);
             final var actual = new FileAccess(f, FileChannel.MapMode.READ_ONLY)) {
            for (var i = 0; i < OPERATIONS; i++) {
                final var operation = Operation.values()[random.nextInt(Operation.values().length)];
                final var length = random.nextInt(random.nextBoolean() ? Long.BYTES : MAX_RANDOM_ARRAY);
                final var remaining = PAGED_LENGTH - expected.getPosition();
                if (operation == Operation.SEEK || remaining < Long.BYTES) {
                    final var position = random.nextInt(PAGED_LENGTH);
                    expected.seek(position);
                    actual.seek(position);
                } else {
                    assertEquals(apply(expected, operation, length), apply(actual, operation, length));
                }
                assertEquals(expected.getPosition(), actual.getPosition());
                assertEquals(expected.isEndOfStream(), actual.isEndOfStream());
            }
        }
    }

    /**
     * Executes a reading operation on a file access. At least eight bytes must remain.
     *
     * @param fileAccess file access.
     * @param operation  kind of operation.
     * @param length     length used by the operations that need one.
     * @return result of the operation.
     * @throws IOException if an I/O error occurs.
     */
    private static Object apply(final AbstractFileAccess fileAccess, final Operation operation,
                                final int length)
            throws IOException {
        return switch (operation) {
            case READ -> fileAccess.read();
            case READ_ARRAY -> {
                final var bytes = new byte[length];
                final var count = length == 0 ? 0 : fileAccess.read(bytes);
                yield count + Arrays.toString(bytes);
            }
            case SKIP -> fileAccess.skip(length);
            case READ_BOOLEAN -> fileAccess.readBoolean();
            case READ_BYTE -> fileAccess.readByte();
            case READ_UNSIGNED_BYTE -> fileAccess.readUnsignedByte();
            case READ_SHORT -> fileAccess.readShort(EndianType.LITTLE_ENDIAN_TYPE);
            case READ_UNSIGNED_SHORT -> fileAccess.readUnsignedShort();
            case READ_INT -> fileAccess.readInt(EndianType.LITTLE_ENDIAN_TYPE);
            case READ_UNSIGNED_INT -> fileAccess.readUnsignedInt();
            case READ_LONG -> fileAccess.readLong(EndianType.BIG_ENDIAN_TYPE);
            case READ_FLOAT -> Float.floatToRawIntBits(fileAccess.readFloat());
            case READ_LINE -> fileAccess.readLine();
            case READ_WORD -> fileAccess.readWord();
            case READ_UNTIL -> fileAccess.readUntilAnyOfTheseCharactersIsFound(".-");
            case SEEK -> throw new IllegalArgumentException();
        };
    }

    /**
     * Creates random contents made of text characters for a file of several pages.
     *
     * @return contents.
     */
    private static byte[] randomContents() {
        final var random = new Random(SEED);
        final var contents = new byte[PAGED_LENGTH];
        for (var i = 0; i < contents.length; i++) {
            contents[i] = (byte) RANDOM_CHARACTERS.charAt(random.nextInt(RANDOM_CHARACTERS.length()));
        }
        return contents;
    }

    /**
     * Creates a file with the given contents.
     *
     * @param contents contents of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File pagedFile(final byte[] contents) throws IOException {
        return Files.write(tempDir.resolve("paged.bin"), contents).toFile();
    }

    /**
     * Gets the file used by read and write tests, checking that it does not exist yet.
     *
     * @return file inside the temporary folder.
     */
    private File newFile() {
        final var f = tempDir.resolve(FILE_NAME).toFile();
        assertFalse(f.exists());
        return f;
    }

    /**
     * Creates a file containing {@link #CONTENT_LENGTH} zero bytes.
     *
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File contentFile() throws IOException {
        final var f = tempDir.resolve("content.bin").toFile();
        Files.write(f.toPath(), new byte[CONTENT_LENGTH]);
        return f;
    }

    /**
     * Creates an array of consecutive byte values starting at zero.
     *
     * @param length length of the array.
     * @return created array.
     */
    private static byte[] sequentialBytes(final int length) {
        final var bytes = new byte[length];
        for (var i = 0; i < length; i++) {
            bytes[i] = (byte) i;
        }
        return bytes;
    }

    /**
     * Gets the number of bytes of a text encoded as UTF-8.
     *
     * @param text text to be measured.
     * @return number of bytes.
     */
    private static int utf8Length(final String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /**
     * Creates a sparse file of the given length, skipping the test if the file system does not support it.
     *
     * @param name   file name.
     * @param length file length.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File createSparseFile(final String name, final long length) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        try (final var raf = new RandomAccessFile(f, "rw")) {
            raf.setLength(length);
        } catch (final IOException e) {
            Assumptions.assumeTrue(false, "Sparse files are not supported: " + e.getMessage());
        }
        // a non sparse file system would need to allocate the whole file
        Assumptions.assumeTrue(f.length() == length);
        Assumptions.assumeTrue(Files.getFileStore(f.toPath()).getUsableSpace() > length);
        return f;
    }

    /**
     * Kinds of random operations.
     */
    private enum Operation {
        /**
         * Moves to another position.
         */
        SEEK,
        /**
         * Reads a byte.
         */
        READ,
        /**
         * Reads an array.
         */
        READ_ARRAY,
        /**
         * Skips bytes.
         */
        SKIP,
        /**
         * Reads a boolean.
         */
        READ_BOOLEAN,
        /**
         * Reads a byte value.
         */
        READ_BYTE,
        /**
         * Reads an unsigned byte.
         */
        READ_UNSIGNED_BYTE,
        /**
         * Reads a short.
         */
        READ_SHORT,
        /**
         * Reads an unsigned short.
         */
        READ_UNSIGNED_SHORT,
        /**
         * Reads an int.
         */
        READ_INT,
        /**
         * Reads an unsigned int.
         */
        READ_UNSIGNED_INT,
        /**
         * Reads a long.
         */
        READ_LONG,
        /**
         * Reads a float.
         */
        READ_FLOAT,
        /**
         * Reads a line.
         */
        READ_LINE,
        /**
         * Reads a word.
         */
        READ_WORD,
        /**
         * Reads until a stop character.
         */
        READ_UNTIL
    }
}
