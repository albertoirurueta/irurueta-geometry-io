/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.channels.NonReadableChannelException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link USDCInput} and its cursors.
 */
class USDCInputTest {

    /**
     * Size of the buffer of a cursor.
     */
    private static final int BUFFER_SIZE = 8192;

    /**
     * Length of a layer that needs several buffers.
     */
    private static final int LENGTH = 3 * BUFFER_SIZE;

    /**
     * Period of the pattern of the bytes, which does not divide the size of the buffer.
     */
    private static final int PERIOD = 251;

    /**
     * Length of a small layer.
     */
    private static final int SMALL_LENGTH = 16;

    /**
     * Number of bytes that are skipped or read in a few steps.
     */
    private static final int FEW_BYTES = 3;

    /**
     * Start of the range of a cursor that does not start at the beginning of the layer.
     */
    private static final int RANGE_START = 4;

    /**
     * Position in the file of a layer that is inside a larger file.
     */
    private static final int LAYER_OFFSET = 100;

    /**
     * Position over the 2 GB limit of an {@code int}.
     */
    private static final long LARGE_POSITION = Integer.MAX_VALUE + 1000L;

    /**
     * Integer value that is written.
     */
    private static final int INT_VALUE = 0x01020304;

    /**
     * Long value that is written.
     */
    private static final long LONG_VALUE = 0x0102030405060708L;

    /**
     * Float value that is written.
     */
    private static final float FLOAT_VALUE = 1.5f;

    /**
     * Double value that is written.
     */
    private static final double DOUBLE_VALUE = -2.25;

    /**
     * Folder for the files of the tests.
     */
    @TempDir
    private Path folder;

    /**
     * Values that straddle the limit of the buffer are read correctly.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void readValues_whenTheyCrossTheLimitOfTheBuffer_returnsThem() throws IOException, GeometryDataException {
        final var content = ByteBuffer.allocate(LENGTH).order(ByteOrder.LITTLE_ENDIAN);
        content.position(BUFFER_SIZE - 2);
        content.putInt(INT_VALUE);
        content.position(2 * BUFFER_SIZE - 5);
        content.putLong(LONG_VALUE).putFloat(FLOAT_VALUE).putDouble(DOUBLE_VALUE).put((byte) -1);

        try (var input = open(write(content.array()), 0, LENGTH)) {
            final var cursor = input.cursor(0, LENGTH);
            cursor.readByte();
            cursor.seek(BUFFER_SIZE - 2L);
            assertEquals(INT_VALUE, cursor.readInt());
            cursor.seek(2L * BUFFER_SIZE - 5);
            assertEquals(LONG_VALUE, cursor.readLong());
            assertEquals(FLOAT_VALUE, cursor.readFloat());
            assertEquals(DOUBLE_VALUE, cursor.readDouble());
            assertEquals((byte) -1, cursor.readByte());
        }
    }

    /**
     * Seeking back before the buffered bytes reads them again.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void seek_whenPositionIsBeforeTheBuffer_readsTheBytesOfThePosition() throws IOException, GeometryDataException {
        final var content = pattern(LENGTH);

        try (var input = open(write(content), 0, LENGTH)) {
            final var cursor = input.cursor(0, LENGTH);
            cursor.seek(2L * BUFFER_SIZE);
            cursor.readByte();
            cursor.seek(1);

            assertEquals(content[1], cursor.readByte());
            assertEquals(2, cursor.position());
            assertEquals(LENGTH - 2L, cursor.remaining());
        }
    }

    /**
     * Skipping moves forward, and the end of the range can be reached.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void skip_whenCountIsInTheRange_movesForward() throws IOException, GeometryDataException {
        final var content = pattern(SMALL_LENGTH);

        try (var input = open(write(content), 0, SMALL_LENGTH)) {
            final var cursor = input.cursor(0, SMALL_LENGTH);
            cursor.skip(FEW_BYTES);
            assertEquals(content[FEW_BYTES], cursor.readByte());
            cursor.skip(cursor.remaining());

            assertEquals(SMALL_LENGTH, cursor.position());
            assertEquals(0, cursor.remaining());
        }
    }

    /**
     * An array longer than the buffer is read into the requested part of the array.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void readFully_whenLongerThanTheBuffer_copiesAllTheBytes() throws IOException, GeometryDataException {
        final var content = pattern(LENGTH);
        final var count = 2 * BUFFER_SIZE + 10;
        final var result = new byte[count + 2];

        try (var input = open(write(content), 0, LENGTH)) {
            final var cursor = input.cursor(0, LENGTH);
            cursor.readByte();
            cursor.readFully(result, 1, count);

            assertEquals(count + 1L, cursor.position());
            assertArrayEquals(Arrays.copyOfRange(content, 1, count + 1), Arrays.copyOfRange(result, 1, count + 1));
            assertEquals(0, result[0]);
            assertEquals(0, result[count + 1]);
        }
    }

    /**
     * Two cursors keep their own positions and buffers.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void cursor_whenTwoAreInterleaved_eachKeepsItsPosition() throws IOException, GeometryDataException {
        final var content = pattern(LENGTH);

        try (var input = open(write(content), 0, LENGTH)) {
            final var first = input.cursor(0, LENGTH);
            final var second = input.cursor(BUFFER_SIZE + 1L, LENGTH);

            for (var i = 0; i < BUFFER_SIZE + SMALL_LENGTH; i++) {
                assertEquals(content[i], first.readByte());
                assertEquals(content[BUFFER_SIZE + 1 + i], second.readByte());
            }
        }
    }

    /**
     * Positions of a layer inside a larger file are relative to the layer.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void cursor_whenLayerIsInsideALargerFile_readsRelativeToTheLayer() throws IOException, GeometryDataException {
        final var content = pattern(LENGTH);

        try (var input = open(write(content), LAYER_OFFSET, SMALL_LENGTH)) {
            final var cursor = input.cursor(0, SMALL_LENGTH);
            final var result = new byte[SMALL_LENGTH];
            cursor.readFully(result, 0, SMALL_LENGTH);

            assertArrayEquals(Arrays.copyOfRange(content, LAYER_OFFSET, LAYER_OFFSET + SMALL_LENGTH), result);
            assertThrows(GeometryDataException.class, cursor::readByte);
        }
    }

    /**
     * Positions over 2 GB are read.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void readLong_whenPositionIsOver2GB_returnsTheValue() throws IOException, GeometryDataException {
        final var path = folder.resolve("large.usdc");
        final var length = LARGE_POSITION + Long.BYTES;
        try (var file = new RandomAccessFile(path.toFile(), "rw")) {
            file.setLength(length);
            file.seek(LARGE_POSITION);
            file.writeLong(Long.reverseBytes(LONG_VALUE));
        }

        try (var input = open(path, 0, length)) {
            final var cursor = input.cursor(0, length);
            cursor.skip(LARGE_POSITION);

            assertEquals(LONG_VALUE, cursor.readLong());
            assertEquals(length, cursor.position());
        }
    }

    /**
     * A read that does not fit in the range fails with the position, and the cursor does not move.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenBeyondTheRange_failsWithThePosition() throws IOException, GeometryDataException {
        try (var input = open(write(pattern(LENGTH)), 0, LENGTH)) {
            final var cursor = input.cursor(1, 4);
            cursor.readByte();

            final var e = assertThrows(GeometryDataException.class, cursor::readInt);
            assertTrue(e.getMessage().contains("position 2"));
            assertThrows(GeometryDataException.class, cursor::readLong);
            assertThrows(GeometryDataException.class, cursor::readFloat);
            assertThrows(GeometryDataException.class, cursor::readDouble);
            assertThrows(GeometryDataException.class, () -> cursor.readFully(new byte[SMALL_LENGTH], 0, FEW_BYTES));
            assertThrows(GeometryDataException.class, () -> cursor.readFully(new byte[SMALL_LENGTH], 0, -1));
            assertEquals(2, cursor.position());
        }
    }

    /**
     * An array that is too small is an error of the caller.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void readFully_whenArrayIsTooSmall_throwsIndexOutOfBoundsException() throws IOException, GeometryDataException {
        try (var input = open(write(pattern(SMALL_LENGTH)), 0, SMALL_LENGTH)) {
            final var cursor = input.cursor(0, SMALL_LENGTH);

            assertThrows(IndexOutOfBoundsException.class, () -> cursor.readFully(new byte[1], 0, 2));
            assertEquals(0, cursor.position());
        }
    }

    /**
     * Seeking out of the range of the cursor fails.
     *
     * @param position position out of the range from 4 to 8.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @ParameterizedTest
    @CsvSource({"3", "9", "-1", "-9223372036854775808", "9223372036854775807"})
    void seek_whenOutOfTheRange_fails(final long position) throws IOException, GeometryDataException {
        try (var input = open(write(pattern(SMALL_LENGTH)), 0, SMALL_LENGTH)) {
            final var cursor = input.cursor(RANGE_START, 8);

            final var e = assertThrows(GeometryDataException.class, () -> cursor.seek(position));
            assertTrue(e.getMessage().contains("position " + position));
            assertEquals(RANGE_START, cursor.position());
        }
    }

    /**
     * Skipping backwards or beyond the range fails, also when the addition would overflow.
     *
     * @param count number of bytes that cannot be skipped.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @ParameterizedTest
    @CsvSource({"-1", "16", "9223372036854775807"})
    void skip_whenOutOfTheRange_fails(final long count) throws IOException, GeometryDataException {
        try (var input = open(write(pattern(SMALL_LENGTH)), 0, SMALL_LENGTH)) {
            final var cursor = input.cursor(0, SMALL_LENGTH);
            cursor.skip(1);

            assertThrows(GeometryDataException.class, () -> cursor.skip(count));
            assertEquals(1, cursor.position());
        }
    }

    /**
     * A range that is not inside the layer is rejected.
     *
     * @param position start of the range.
     * @param limit    end of the range.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if the input cannot be created.
     */
    @ParameterizedTest
    @CsvSource({"-1,4", "5,4", "0,17", "17,17", "0,-1", "-9223372036854775808,0", "0,9223372036854775807"})
    void cursor_whenRangeIsNotInsideTheLayer_fails(final long position, final long limit)
            throws IOException, GeometryDataException {
        try (var input = open(write(pattern(SMALL_LENGTH)), 0, SMALL_LENGTH)) {
            assertThrows(GeometryDataException.class, () -> input.cursor(position, limit));
        }
    }

    /**
     * An empty range has no bytes to be read.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void cursor_whenRangeIsEmpty_hasNothingToRead() throws IOException, GeometryDataException {
        try (var input = open(write(pattern(SMALL_LENGTH)), 0, SMALL_LENGTH)) {
            final var cursor = input.cursor(SMALL_LENGTH, SMALL_LENGTH);

            assertEquals(0, cursor.remaining());
            assertThrows(GeometryDataException.class, cursor::readByte);
        }
    }

    /**
     * A layer that is not inside the file is rejected, also when adding offset and length would overflow.
     *
     * @param offset position of the layer.
     * @param length length of the layer.
     * @throws IOException if the file fails.
     */
    @ParameterizedTest
    @CsvSource({"-1,4", "0,-1", "17,0", "0,17", "16,1", "1,9223372036854775807", "9223372036854775807,1"})
    void constructor_whenLayerIsNotInsideTheFile_fails(final long offset, final long length) throws IOException {
        try (var channel = FileChannel.open(write(pattern(SMALL_LENGTH)), StandardOpenOption.READ)) {
            assertThrows(GeometryDataException.class, () -> new USDCInput(channel, offset, length));
            assertTrue(channel.isOpen());
        }
    }

    /**
     * A file that shrinks while it is read is a data error, and the cursor does not move.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @Test
    void read_whenFileShrinks_failsWithThePosition() throws IOException, GeometryDataException {
        final var path = write(pattern(LENGTH));

        try (var input = open(path, 0, LENGTH)) {
            final var cursor = input.cursor(0, LENGTH);
            cursor.readByte();
            try (var file = new RandomAccessFile(path.toFile(), "rw")) {
                file.setLength(BUFFER_SIZE + SMALL_LENGTH);
            }

            assertThrows(GeometryDataException.class,
                    () -> cursor.readFully(new byte[LENGTH - 1], 0, LENGTH - 1));
            assertEquals(1, cursor.position());
            cursor.seek(2L * BUFFER_SIZE);
            final var e = assertThrows(GeometryDataException.class, cursor::readInt);
            assertTrue(e.getMessage().contains("position " + 2 * BUFFER_SIZE));
            assertEquals(2L * BUFFER_SIZE, cursor.position());
            cursor.seek(BUFFER_SIZE);
            assertThrows(GeometryDataException.class, cursor::readByte);
        }
    }

    /**
     * Errors of the channel are propagated.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if the input cannot be created.
     */
    @Test
    void readByte_whenChannelCannotBeRead_propagatesTheError() throws IOException, GeometryDataException {
        final var path = write(pattern(SMALL_LENGTH));

        try (var input = new USDCInput(FileChannel.open(path, StandardOpenOption.WRITE), 0, SMALL_LENGTH)) {
            final var cursor = input.cursor(0, SMALL_LENGTH);

            assertThrows(NonReadableChannelException.class, cursor::readByte);
        }
    }

    /**
     * Closing the input closes the channel.
     *
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if the input cannot be created.
     */
    @Test
    void close_whenOpen_closesTheChannel() throws IOException, GeometryDataException {
        final var channel = FileChannel.open(write(pattern(SMALL_LENGTH)), StandardOpenOption.READ);

        new USDCInput(channel, 0, SMALL_LENGTH).close();

        assertFalse(channel.isOpen());
    }

    /**
     * The buffer of a cursor starts small and grows while it keeps reading, so values read one after the other are
     * the same whatever the size of the buffer is when each one is read.
     *
     * @param width number of bytes of each value.
     * @throws IOException           if the file fails.
     * @throws GeometryDataException if reading fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {Byte.BYTES, Integer.BYTES, Long.BYTES})
    void readValues_whenTheBufferGrows_returnsThem(final int width) throws IOException, GeometryDataException {
        final var content = pattern(LENGTH);
        final var expected = ByteBuffer.wrap(content).order(ByteOrder.LITTLE_ENDIAN);

        try (var input = open(write(content), 0, LENGTH)) {
            final var cursor = input.cursor(1, LENGTH);
            for (var position = 1; position + width <= LENGTH; position += width) {
                switch (width) {
                    case Byte.BYTES -> assertEquals(expected.get(position), cursor.readByte());
                    case Integer.BYTES -> assertEquals(expected.getInt(position), cursor.readInt());
                    default -> assertEquals(expected.getLong(position), cursor.readLong());
                }
            }
            // after growing, a value far behind is read again
            cursor.seek(FEW_BYTES);
            assertEquals(expected.get(FEW_BYTES), cursor.readByte());
        }
    }

    /**
     * Writes a file.
     *
     * @param content bytes of the file.
     * @return path of the file.
     * @throws IOException if it cannot be written.
     */
    private Path write(final byte[] content) throws IOException {
        return Files.write(folder.resolve("layer.usdc"), content);
    }

    /**
     * Creates bytes whose value depends on their position, with a period that is not that of the buffer.
     *
     * @param length number of bytes.
     * @return the bytes.
     */
    private static byte[] pattern(final int length) {
        final var result = new byte[length];
        for (var i = 0; i < length; i++) {
            result[i] = (byte) (i % PERIOD);
        }
        return result;
    }

    /**
     * Opens a layer of a file.
     *
     * @param path   path of the file.
     * @param offset position of the layer.
     * @param length length of the layer.
     * @return the input, which owns the channel.
     * @throws IOException           if the file cannot be opened.
     * @throws GeometryDataException if the layer is not inside the file.
     */
    private static USDCInput open(final Path path, final long offset, final long length)
            throws IOException, GeometryDataException {
        return new USDCInput(FileChannel.open(path, StandardOpenOption.READ), offset, length);
    }
}
