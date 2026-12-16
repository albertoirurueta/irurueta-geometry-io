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

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link FileReaderAndWriter}.
 */
class FileReaderAndWriterTest {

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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertNotNull(readerWriter);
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            readerWriter.write(BYTE_VALUE);
        }
        assertEquals(1, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(BYTE_VALUE, readerWriter.read());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            readerWriter.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        final var bytes2 = new byte[ARRAY_LENGTH];
        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            readerWriter.read(bytes2);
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            readerWriter.write(bytes, OFFSET, WRITE_LENGTH);
        }
        assertEquals(WRITE_LENGTH, f.length());

        final var bytes2 = new byte[WRITE_LENGTH];
        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            readerWriter.read(bytes2, 0, READ_LENGTH);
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            readerWriter.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        final var bytes2 = new byte[ARRAY_LENGTH];
        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            readerWriter.readFully(bytes2);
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            readerWriter.write(bytes, OFFSET, WRITE_LENGTH);
        }
        assertEquals(WRITE_LENGTH, f.length());

        final var bytes2 = new byte[WRITE_LENGTH];
        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            readerWriter.readFully(bytes2, 0, READ_LENGTH);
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            var bytes2 = new byte[FIRST_CHUNK];
            readerWriter.read(bytes2);

            assertEquals(FIRST_CHUNK, readerWriter.getPosition());
            for (var i = 0; i < FIRST_CHUNK; i++) {
                assertEquals(bytes[i], bytes2[i]);
            }

            readerWriter.skip(SKIP_COUNT);
            final var skipped = FIRST_CHUNK + SKIP_COUNT;
            assertEquals(skipped, readerWriter.getPosition());

            // read remaining bytes
            bytes2 = new byte[ARRAY_LENGTH - skipped];
            readerWriter.read(bytes2);

            for (var i = 0; i < bytes2.length; i++) {
                assertEquals(bytes[skipped + i], bytes2[i]);
            }
            assertEquals(ARRAY_LENGTH, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.write(bytes);
        }
        assertEquals(ARRAY_LENGTH, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            var bytes2 = new byte[FIRST_CHUNK];
            readerWriter.read(bytes2);

            assertEquals(FIRST_CHUNK, readerWriter.getPosition());
            for (var i = 0; i < FIRST_CHUNK; i++) {
                assertEquals(bytes[i], bytes2[i]);
            }

            readerWriter.seek(SEEK_POSITION);
            assertEquals(SEEK_POSITION, readerWriter.getPosition());

            // read remaining bytes
            bytes2 = new byte[ARRAY_LENGTH - SEEK_POSITION];
            readerWriter.read(bytes2);

            for (var i = 0; i < bytes2.length; i++) {
                assertEquals(bytes[SEEK_POSITION + i], bytes2[i]);
            }
            assertEquals(ARRAY_LENGTH, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeBoolean(true);
            readerWriter.writeBoolean(false);
        }
        assertEquals(2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertTrue(readerWriter.readBoolean());
            assertFalse(readerWriter.readBoolean());
            assertEquals(2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeByte(BYTE_VALUE);
            assertEquals(Byte.BYTES, readerWriter.getPosition());
        }
        assertEquals(Byte.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(BYTE_VALUE, readerWriter.readByte());
            assertEquals(Byte.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeUnsignedByte(UNSIGNED_BYTE_VALUE);
            assertEquals(Byte.BYTES, readerWriter.getPosition());
        }
        assertEquals(Byte.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(UNSIGNED_BYTE_VALUE, readerWriter.readUnsignedByte());
            assertEquals(Byte.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeShort(SHORT_VALUE);
            assertEquals(Short.BYTES, readerWriter.getPosition());
        }
        assertEquals(Short.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(SHORT_VALUE, readerWriter.readShort());
            assertEquals(Short.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeShort(SHORT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Short.BYTES, readerWriter.getPosition());
            readerWriter.writeShort(SHORT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Short.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Short.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(SHORT_VALUE, readerWriter.readShort(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Short.BYTES, readerWriter.getPosition());
            assertEquals(SHORT_VALUE, readerWriter.readShort(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Short.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeUnsignedShort(UNSIGNED_SHORT_VALUE);
            assertEquals(Short.BYTES, readerWriter.getPosition());
        }
        assertEquals(Short.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(UNSIGNED_SHORT_VALUE, readerWriter.readUnsignedShort());
            assertEquals(Short.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeUnsignedShort(UNSIGNED_SHORT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Short.BYTES, readerWriter.getPosition());
            readerWriter.writeUnsignedShort(UNSIGNED_SHORT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Short.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Short.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(UNSIGNED_SHORT_VALUE, readerWriter.readUnsignedShort(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Short.BYTES, readerWriter.getPosition());
            assertEquals(UNSIGNED_SHORT_VALUE, readerWriter.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Short.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeInt(INT_VALUE);
            assertEquals(Integer.BYTES, readerWriter.getPosition());
        }
        assertEquals(Integer.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(INT_VALUE, readerWriter.readInt());
            assertEquals(Integer.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeInt(INT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Integer.BYTES, readerWriter.getPosition());
            readerWriter.writeInt(INT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Integer.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Integer.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(INT_VALUE, readerWriter.readInt(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Integer.BYTES, readerWriter.getPosition());
            assertEquals(INT_VALUE, readerWriter.readInt(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Integer.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeUnsignedInt(UNSIGNED_INT_VALUE);
            assertEquals(Integer.BYTES, readerWriter.getPosition());
        }
        assertEquals(Integer.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(UNSIGNED_INT_VALUE, readerWriter.readUnsignedInt());
            assertEquals(Integer.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeUnsignedInt(UNSIGNED_INT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Integer.BYTES, readerWriter.getPosition());
            readerWriter.writeUnsignedInt(UNSIGNED_INT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Integer.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Integer.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(UNSIGNED_INT_VALUE, readerWriter.readUnsignedInt(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Integer.BYTES, readerWriter.getPosition());
            assertEquals(UNSIGNED_INT_VALUE, readerWriter.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Integer.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeLong(LONG_VALUE);
            assertEquals(Long.BYTES, readerWriter.getPosition());
        }
        assertEquals(Long.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(LONG_VALUE, readerWriter.readLong());
            assertEquals(Long.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeLong(LONG_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Long.BYTES, readerWriter.getPosition());
            readerWriter.writeLong(LONG_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Long.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Long.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(LONG_VALUE, readerWriter.readLong(EndianType.BIG_ENDIAN_TYPE));
            assertEquals(Long.BYTES, readerWriter.getPosition());
            assertEquals(LONG_VALUE, readerWriter.readLong(EndianType.LITTLE_ENDIAN_TYPE));
            assertEquals(Long.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeFloat(FLOAT_VALUE);
            assertEquals(Float.BYTES, readerWriter.getPosition());
        }
        assertEquals(Float.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(FLOAT_VALUE, readerWriter.readFloat(), 0.0);
            assertEquals(Float.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeFloat(FLOAT_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Float.BYTES, readerWriter.getPosition());
            readerWriter.writeFloat(FLOAT_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Float.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Float.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(FLOAT_VALUE, readerWriter.readFloat(EndianType.BIG_ENDIAN_TYPE), 0.0);
            assertEquals(Float.BYTES, readerWriter.getPosition());
            assertEquals(FLOAT_VALUE, readerWriter.readFloat(EndianType.LITTLE_ENDIAN_TYPE), 0.0);
            assertEquals(Float.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeDouble(DOUBLE_VALUE);
            assertEquals(Double.BYTES, readerWriter.getPosition());
        }
        assertEquals(Double.BYTES, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(DOUBLE_VALUE, readerWriter.readDouble(), 0.0);
            assertEquals(Double.BYTES, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeDouble(DOUBLE_VALUE, EndianType.BIG_ENDIAN_TYPE);
            assertEquals(Double.BYTES, readerWriter.getPosition());
            readerWriter.writeDouble(DOUBLE_VALUE, EndianType.LITTLE_ENDIAN_TYPE);
            assertEquals(Double.BYTES * 2, readerWriter.getPosition());
        }
        assertEquals(Double.BYTES * 2, f.length());

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.getPosition());
            assertEquals(DOUBLE_VALUE, readerWriter.readDouble(EndianType.BIG_ENDIAN_TYPE), 0.0);
            assertEquals(Double.BYTES, readerWriter.getPosition());
            assertEquals(DOUBLE_VALUE, readerWriter.readDouble(EndianType.LITTLE_ENDIAN_TYPE), 0.0);
            assertEquals(Double.BYTES * 2, readerWriter.getPosition());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeASCII(TWO_LINES);
        }

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            final var firstLine = readerWriter.readLine();
            final var secondLine = readerWriter.readLine();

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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeASCII(TWO_LINES);
        }

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            final var firstWord = readerWriter.readWord();
            final var secondWord = readerWriter.readWord();
            final var thirdWord = readerWriter.readWord();
            final var fourthWord = readerWriter.readWord();
            // this is null because end is reached
            final var fifthWord = readerWriter.readWord();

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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            assertTrue(f.exists());
            assertEquals(0, readerWriter.getPosition());
            readerWriter.writeUTF(TWO_LINES);
        }

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(TWO_LINES, readerWriter.readUTF());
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
        try (final var readerWriter = new FileReaderAndWriter(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertEquals(CONTENT_LENGTH, readerWriter.read(new byte[CONTENT_LENGTH]));

            assertEquals(-1, readerWriter.read());
        }
    }

    /**
     * Checks that reading an array once the end of the stream has been reached returns -1.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenArrayAndEndOfStreamReached_returnsMinusOne() throws IOException {
        try (final var readerWriter = new FileReaderAndWriter(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            final var buffer = new byte[CONTENT_LENGTH];
            assertEquals(CONTENT_LENGTH, readerWriter.read(buffer));

            assertEquals(-1, readerWriter.read(buffer));
        }
    }

    /**
     * Checks that reading an array with offset and length once the end of the stream has been reached returns -1.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenOffsetAndLengthAndEndOfStreamReached_returnsMinusOne() throws IOException {
        try (final var readerWriter = new FileReaderAndWriter(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            final var buffer = new byte[CONTENT_LENGTH];
            assertEquals(CONTENT_LENGTH, readerWriter.read(buffer));

            assertEquals(-1, readerWriter.read(buffer, 0, CONTENT_LENGTH));
        }
    }

    /**
     * Checks that skipping a negative number of bytes does not move the position.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void skip_whenNegative_returnsZero() throws IOException {
        try (final var readerWriter = new FileReaderAndWriter(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.skip(-1));
            assertEquals(0, readerWriter.getPosition());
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
        try (final var readerWriter = new FileReaderAndWriter(contentFile(), FileChannel.MapMode.READ_ONLY)) {
            assertThrows(IllegalArgumentException.class, () -> readerWriter.readUntilAnyOfTheseCharactersIsFound(""));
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            readerWriter.seek(offset);
            assertEquals(offset, readerWriter.getPosition());
            readerWriter.writeInt(SPARSE_INT);
            readerWriter.writeLong(SPARSE_LONG);
            assertEquals(offset + 12L, readerWriter.getPosition());

            // crossing the 2 GB boundary
            final var crossing = Integer.MAX_VALUE - 2L;
            readerWriter.seek(crossing);
            readerWriter.writeInt(CROSSING_INT);
            readerWriter.seek(crossing);
            assertEquals(CROSSING_INT, readerWriter.readInt());
            assertEquals(crossing + 4L, readerWriter.getPosition());

            readerWriter.seek(offset);
            assertEquals(SPARSE_INT, readerWriter.readInt());
            assertEquals(SPARSE_LONG, readerWriter.readLong());

            // skipping beyond 2 GB
            readerWriter.seek(0);
            assertEquals(offset, readerWriter.skip(offset));
            assertEquals(offset, readerWriter.getPosition());
            assertEquals(SPARSE_INT, readerWriter.readInt());

            // end of file
            readerWriter.seek(offset + 64L);
            assertTrue(readerWriter.isEndOfStream());
            assertEquals(-1, readerWriter.read());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals(0, readerWriter.skip(-1));
            assertEquals(1, readerWriter.skip(1));
            assertEquals(SKIP_REMAINING, readerWriter.skip(Long.MAX_VALUE));
            assertEquals(SKIP_FILE_LENGTH, readerWriter.getPosition());
            assertEquals(0, readerWriter.skip(SKIP_BEYOND_END));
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            var position = 0L;
            for (final var line : UTF8_LINES.split("\n")) {
                assertEquals(line, readerWriter.readLine());
                position += utf8Length(line);
                // the last line has no terminator
                if (position < f.length()) {
                    position++;
                }
                assertEquals(position, readerWriter.getPosition());
            }
            assertNull(readerWriter.readLine());
        }
    }

    /**
     * Checks that lines ending in LF, CRLF or a lone CR are split in the same way by both readers, without keeping
     * terminators, and that the position is right after the whole terminator.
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            var position = 0L;
            for (var i = 0; i < lines.size(); i++) {
                assertEquals(lines.get(i), readerWriter.readLine());
                position += lines.get(i).length() + terminators.get(i).length();
                assertEquals(position, readerWriter.getPosition());
            }
            assertNull(readerWriter.readLine());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            final var words = UTF8_WORDS.split("[ \t\n]");
            var position = 0L;
            // the last word is not followed by any separator
            for (var i = 0; i < words.length - 1; i++) {
                assertEquals(words[i], readerWriter.readWord());
                position += utf8Length(words[i]) + 1;
                assertEquals(position, readerWriter.getPosition());
            }
            assertEquals("end", readerWriter.readWord());
            assertNull(readerWriter.readWord());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals("\u65e5\u672c", readerWriter.readUntilAnyOfTheseCharactersIsFound(";"));
            assertEquals(utf8Length("\u65e5\u672c;"), readerWriter.getPosition());
            assertEquals("ma\u00f1ana", readerWriter.readUntilAnyOfTheseCharactersIsFound("|"));
            assertEquals(bytes.length, readerWriter.getPosition());
            assertTrue(readerWriter.isEndOfStream());
            assertEquals("", readerWriter.readUntilAnyOfTheseCharactersIsFound("|"));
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            assertEquals("m\ufffdx", readerWriter.readUntilAnyOfTheseCharactersIsFound("|"));
            assertEquals(bytes.length, readerWriter.getPosition());
            assertTrue(readerWriter.isEndOfStream());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            for (final var v : values) {
                readerWriter.writeUnsignedByte(v);
            }
        }

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            for (final var v : values) {
                assertEquals(v, readerWriter.readUnsignedByte());
            }
            assertTrue(readerWriter.isEndOfStream());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            for (final var v : values) {
                readerWriter.writeUnsignedShort(v);
                readerWriter.writeUnsignedShort(v, EndianType.BIG_ENDIAN_TYPE);
                readerWriter.writeUnsignedShort(v, EndianType.LITTLE_ENDIAN_TYPE);
            }
        }

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            for (final var v : values) {
                assertEquals(v, readerWriter.readUnsignedShort());
                assertEquals(v, readerWriter.readUnsignedShort(EndianType.BIG_ENDIAN_TYPE));
                assertEquals(v, readerWriter.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE));
            }
            assertTrue(readerWriter.isEndOfStream());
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

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_WRITE)) {
            for (final var v : values) {
                readerWriter.writeUnsignedInt(v);
                readerWriter.writeUnsignedInt(v, EndianType.BIG_ENDIAN_TYPE);
                readerWriter.writeUnsignedInt(v, EndianType.LITTLE_ENDIAN_TYPE);
            }
        }

        try (final var readerWriter = new FileReaderAndWriter(f, FileChannel.MapMode.READ_ONLY)) {
            for (final var v : values) {
                assertEquals(v, readerWriter.readUnsignedInt());
                assertEquals(v, readerWriter.readUnsignedInt(EndianType.BIG_ENDIAN_TYPE));
                assertEquals(v, readerWriter.readUnsignedInt(EndianType.LITTLE_ENDIAN_TYPE));
            }
            assertTrue(readerWriter.isEndOfStream());
        }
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
}
