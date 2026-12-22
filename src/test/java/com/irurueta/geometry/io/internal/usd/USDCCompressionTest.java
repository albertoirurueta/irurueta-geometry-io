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

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link USDCCompression}. The data is read back with decoders written here that follow LZ4 and
 * {@code integerCoding.cpp} of OpenUSD.
 */
class USDCCompressionTest {

    /**
     * Seed of the randomiser.
     */
    private static final long SEED = 123456L;

    /**
     * Number of bytes of a block that crosses 64 KB.
     */
    private static final int LARGE_BYTES = 200_000;

    /**
     * Number of integers of a block that crosses 64 KB.
     */
    private static final int LARGE_INTEGERS = 100_000;

    /**
     * Number of random integers with mostly different differences, to make the counter of differences grow.
     */
    private static final int DISTINCT_INTEGERS = 5000;

    /**
     * Number of bytes of the range compressed in the test of offsets.
     */
    private static final int RANGE_LENGTH = 3;

    /**
     * Length of the array used to test invalid ranges (even).
     */
    private static final int ARRAY_LENGTH = 10;

    /**
     * Range of the random values of the large array.
     */
    private static final int SMALL_RANGE = 1000;

    /**
     * Period of the large random values of the large array.
     */
    private static final int SPARSE_PERIOD = 7;

    /**
     * Number of integers encoded from an array of more.
     */
    private static final int PARTIAL_COUNT = 3;

    /**
     * Value of the constants of the test of large counts.
     */
    private static final int CONSTANT = 3;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Bytes of an integer.
     */
    private static final int INT_BYTES = 4;

    /**
     * Literals that fit in the token of an LZ4 sequence, and minimum length of a match code.
     */
    private static final int NIBBLE_MAX = 15;

    /**
     * Value of the extra length byte that means that it continues.
     */
    private static final int LENGTH_CONTINUES = 255;

    /**
     * Minimum length of an LZ4 match.
     */
    private static final int MIN_MATCH = 4;

    /**
     * Bits of the code of an integer, and mask of a code.
     */
    private static final int CODE_BITS = 2;

    /**
     * Mask of a code.
     */
    private static final int CODE_MASK = 3;

    /**
     * Bits of the literals length in the token.
     */
    private static final int TOKEN_SHIFT = 4;

    /**
     * Chunk size used to test the framing of several chunks.
     */
    private static final long SMALL_CHUNK = 100;

    /**
     * Maximum number of chunks of the framing.
     */
    private static final int MAX_CHUNKS = 127;

    /**
     * Count of equal integers that crosses the buffer of the encoder.
     */
    private static final long LARGE_CONSTANT_COUNT = 200_000L;

    /**
     * Lengths of the data on both sides of the limits of the length of an LZ4 token (15) and its extra bytes (255).
     */
    private static final int[] BYTE_LENGTHS = {0, 1, 14, 15, 16, 269, 270, 271, 525, 526};

    /**
     * Lengths of the arrays of integers.
     */
    private static final int[] INTEGER_COUNTS = {0, 1, 2, 3, 4, 5, 15, 16, 17, 100};

    /**
     * Arrays and the bytes written by {@code usdcat} (OpenUSD 25.11) in the SPECS section of a crate file for them.
     */
    private static final int[][] USDCAT_VALUES = {{0, 1}, {0, 2}, {7, 6}, {1, 4, 5}};

    /**
     * Bytes written by {@code usdcat} for the arrays of {@link #USDCAT_VALUES}.
     */
    private static final int[][] USDCAT_BYTES = {
            {0x00, 0x60, 0x01, 0x00, 0x00, 0x00, 0x01, 0x00},
            {0x00, 0x60, 0x02, 0x00, 0x00, 0x00, 0x01, 0x00},
            {0x00, 0x60, 0x07, 0x00, 0x00, 0x00, 0x04, 0xff},
            {0x00, 0x60, 0x01, 0x00, 0x00, 0x00, 0x04, 0x03}
    };

    /**
     * Checks that the size of the compressed data is that of the bytes written, for several lengths.
     *
     * @throws IOException never happens.
     */
    @Test
    void compress_whenSeveralLengths_readsBackAndSizeMatches() throws IOException {
        final var random = new Random(SEED);
        for (final var length : BYTE_LENGTHS) {
            final var data = randomBytes(random, length);

            final var compressed = USDCCompression.compress(data, 0, length);

            assertEquals(USDCCompression.compressedSize(length), compressed.length);
            assertArrayEquals(data, decompress(compressed, length));
        }
    }

    /**
     * Checks that a block over 64 KB is read back.
     *
     * @throws IOException never happens.
     */
    @Test
    void compress_whenLargeBlock_readsBack() throws IOException {
        final var data = randomBytes(new Random(SEED), LARGE_BYTES);

        final var compressed = USDCCompression.compress(data, 0, data.length);

        assertEquals(USDCCompression.compressedSize(data.length), compressed.length);
        assertArrayEquals(data, decompress(compressed, data.length));
    }

    /**
     * Checks that only the given range of the array is compressed.
     *
     * @throws IOException never happens.
     */
    @Test
    void compress_whenOffset_compressesOnlyTheRange() throws IOException {
        final var data = new byte[]{9, 1, 2, 3, 9};

        final var compressed = USDCCompression.compress(data, 1, RANGE_LENGTH);

        assertArrayEquals(new byte[]{1, 2, 3}, decompress(compressed, RANGE_LENGTH));
    }

    /**
     * Checks the exact bytes of a block of literals.
     */
    @Test
    void compress_whenEmpty_writesFramingAndEmptyToken() {
        assertArrayEquals(new byte[]{0, 0}, USDCCompression.compress(new byte[0], 0, 0));
    }

    /**
     * Checks that data is split in chunks, each one with its size, and read back.
     *
     * @throws IOException never happens.
     */
    @Test
    void compress_whenSeveralChunks_readsBack() throws IOException {
        final var random = new Random(SEED);
        for (final var length : new int[]{101, 200, 201, 1000, 1234}) {
            final var data = randomBytes(random, length);
            final var out = new ByteArrayOutputStream();

            USDCCompression.compress(data, 0, length, out, SMALL_CHUNK);

            final var compressed = out.toByteArray();
            assertEquals(USDCCompression.compressedSize(length, SMALL_CHUNK), compressed.length);
            assertEquals((length + SMALL_CHUNK - 1) / SMALL_CHUNK, compressed[0]);
            assertArrayEquals(data, decompress(compressed, length));
        }
    }

    /**
     * Checks that invalid sizes and ranges are rejected.
     */
    @Test
    void compress_whenInvalidArguments_throwsIllegalArgumentException() {
        final var data = new byte[ARRAY_LENGTH];
        final var out = new ByteArrayOutputStream();

        assertThrows(IllegalArgumentException.class, () -> USDCCompression.compress(data, -1, 1, out));
        assertThrows(IllegalArgumentException.class, () -> USDCCompression.compress(data, 0, -1, out));
        assertThrows(IllegalArgumentException.class,
                () -> USDCCompression.compress(data, ARRAY_LENGTH / 2, ARRAY_LENGTH / 2 + 1, out));
        assertThrows(IllegalArgumentException.class, () -> USDCCompression.compressedSize(-1));
        assertThrows(IllegalArgumentException.class,
                () -> USDCCompression.compressedSize(USDCCompression.MAX_INPUT_SIZE + 1));
        assertThrows(IllegalArgumentException.class,
                () -> USDCCompression.compress(new byte[(int) SMALL_CHUNK * MAX_CHUNKS + 1], 0,
                        (int) SMALL_CHUNK * MAX_CHUNKS + 1, out, SMALL_CHUNK));
    }

    /**
     * Checks that the maximum input size of the framing is 127 chunks of OpenUSD.
     */
    @Test
    void compressedSize_whenSeveralChunksOfOpenUSD_countsEachChunk() {
        final var size = USDCCompression.MAX_CHUNK_SIZE + 1;

        // one byte, two sizes and two tokens (the second chunk has one byte); the first one needs extra length bytes
        final var firstExtra = (USDCCompression.MAX_CHUNK_SIZE - 15) / 255 + 1;
        assertEquals(1 + 4 + 1 + firstExtra + USDCCompression.MAX_CHUNK_SIZE + 4 + 1 + 1,
                USDCCompression.compressedSize(size));
    }

    /**
     * Checks arrays of integers of random values and several counts.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressIntegers_whenRandomValues_readsBack() throws IOException {
        final var random = new Random(SEED);
        for (final var count : INTEGER_COUNTS) {
            final var values = new int[count];
            for (var i = 0; i < count; i++) {
                values[i] = random.nextInt();
            }
            assertReadsBack(values);
        }
    }

    /**
     * Checks arrays of integers whose differences use every size of code.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressIntegers_whenSmallMediumAndLargeDifferences_readsBack() throws IOException {
        assertReadsBack(new int[]{0, 1, 2, 3, 130, 131, -200, -201, 40_000, 40_001, -40_000, Integer.MAX_VALUE,
                Integer.MIN_VALUE, 0, 5});
    }

    /**
     * Checks arrays of equal and sequential values, with negative ones.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressIntegers_whenConstantsAndNegatives_readsBack() throws IOException {
        for (final var count : INTEGER_COUNTS) {
            for (final var value : new int[]{0, 1, -1, 77, -77, 100_000, Integer.MIN_VALUE}) {
                final var values = new int[count];
                Arrays.fill(values, value);
                assertReadsBack(values);
            }
            final var sequence = new int[count];
            for (var i = 0; i < count; i++) {
                sequence[i] = -3 * i;
            }
            assertReadsBack(sequence);
        }
    }

    /**
     * Checks an array over 64 KB when encoded, and one with many different differences.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressIntegers_whenLargeArrays_readsBack() throws IOException {
        final var random = new Random(SEED);
        final var large = new int[LARGE_INTEGERS];
        for (var i = 0; i < large.length; i++) {
            large[i] = random.nextInt(SMALL_RANGE) + (i % SPARSE_PERIOD == 0 ? random.nextInt() : 0);
        }
        assertReadsBack(large);

        final var distinct = new int[DISTINCT_INTEGERS];
        for (var i = 0; i < distinct.length; i++) {
            distinct[i] = i * i * 3;
        }
        assertReadsBack(distinct);
    }

    /**
     * Checks that only the first values of the array are encoded.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressIntegers_whenCountSmallerThanArray_encodesOnlyThose() throws IOException {
        final var values = new int[]{4, 5, 6, 100, 200};
        final var out = new ByteArrayOutputStream();

        USDCCompression.compressIntegers(values, PARTIAL_COUNT, out);

        assertEquals(USDCCompression.compressedIntegersSize(values, PARTIAL_COUNT), out.size());
        assertArrayEquals(new int[]{4, 5, 6}, decodeIntegers(decompressAll(out.toByteArray()), PARTIAL_COUNT));
    }

    /**
     * Checks that the bytes are those that {@code usdcat} writes, which also fixes the choice of the largest value in
     * a tie.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressIntegers_whenArraysOfUsdcat_writesTheSameBytes() throws IOException {
        for (var i = 0; i < USDCAT_VALUES.length; i++) {
            final var out = new ByteArrayOutputStream();

            USDCCompression.compressIntegers(USDCAT_VALUES[i], USDCAT_VALUES[i].length, out);

            final var expected = new byte[USDCAT_BYTES[i].length];
            for (var j = 0; j < expected.length; j++) {
                expected[j] = (byte) USDCAT_BYTES[i][j];
            }
            assertArrayEquals(expected, out.toByteArray());
        }
    }

    /**
     * Checks that invalid counts are rejected.
     */
    @Test
    void compressIntegers_whenInvalidCount_throwsIllegalArgumentException() {
        final var values = new int[PARTIAL_COUNT];
        final var out = new ByteArrayOutputStream();

        assertThrows(IllegalArgumentException.class,
                () -> USDCCompression.compressIntegers(values, PARTIAL_COUNT + 1, out));
        assertThrows(IllegalArgumentException.class, () -> USDCCompression.compressIntegers(values, -1, out));
        assertThrows(IllegalArgumentException.class,
                () -> USDCCompression.compressedIntegersSize(values, PARTIAL_COUNT + 1));
        assertThrows(IllegalArgumentException.class, () -> USDCCompression.compressConstantIntegers(1, -1, out));
        assertThrows(IllegalArgumentException.class, () -> USDCCompression.compressedConstantIntegersSize(1, -1));
    }

    /**
     * Checks that the constants are written as the arrays that contain them, and the size is known before writing.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressConstantIntegers_whenSeveralCounts_equalsTheArray() throws IOException {
        for (final var count : INTEGER_COUNTS) {
            for (final var value : new int[]{0, 1, -1, 77, 100_000, -100_000}) {
                final var values = new int[count];
                Arrays.fill(values, value);
                final var expected = new ByteArrayOutputStream();
                USDCCompression.compressIntegers(values, count, expected);
                final var actual = new ByteArrayOutputStream();

                USDCCompression.compressConstantIntegers(value, count, actual);

                assertArrayEquals(expected.toByteArray(), actual.toByteArray());
                assertEquals(actual.size(), USDCCompression.compressedConstantIntegersSize(value, count));
            }
        }
    }

    /**
     * Checks a constant of a count over the buffer of the encoder, read back.
     *
     * @throws IOException never happens.
     */
    @Test
    void compressConstantIntegers_whenLargeCount_readsBack() throws IOException {
        final var out = new ByteArrayOutputStream();

        USDCCompression.compressConstantIntegers(CONSTANT, LARGE_CONSTANT_COUNT, out);

        final var decoded = decodeIntegers(decompressAll(out.toByteArray()), (int) LARGE_CONSTANT_COUNT);
        for (final var value : decoded) {
            assertEquals(CONSTANT, value);
        }
    }

    /**
     * Compresses an array, compares the sizes and reads it back.
     *
     * @param values values.
     * @throws IOException never happens.
     */
    private static void assertReadsBack(final int[] values) throws IOException {
        final var out = new ByteArrayOutputStream();

        USDCCompression.compressIntegers(values, values.length, out);

        assertEquals(USDCCompression.compressedIntegersSize(values, values.length), out.size());
        assertArrayEquals(values, decodeIntegers(decompressAll(out.toByteArray()), values.length));
    }

    /**
     * Gets random bytes.
     *
     * @param random randomiser.
     * @param length number of bytes.
     * @return the bytes.
     */
    private static byte[] randomBytes(final Random random, final int length) {
        final var data = new byte[length];
        random.nextBytes(data);
        return data;
    }

    /**
     * Decompresses data framed as {@code TfFastCompression} does.
     *
     * @param compressed compressed data.
     * @param size       expected size of the result.
     * @return the data.
     * @throws IOException never happens.
     */
    private static byte[] decompress(final byte[] compressed, final int size) throws IOException {
        final var result = decompressAll(compressed);
        assertEquals(size, result.length);
        return result;
    }

    /**
     * Decompresses data framed as {@code TfFastCompression} does.
     *
     * @param compressed compressed data.
     * @return the data.
     * @throws IOException never happens.
     */
    private static byte[] decompressAll(final byte[] compressed) throws IOException {
        final var out = new ByteArrayOutputStream();
        final var chunks = compressed[0];
        if (chunks == 0) {
            lz4Block(compressed, 1, compressed.length, out);
        } else {
            var pos = 1;
            for (var i = 0; i < chunks; i++) {
                final var size = readInt(compressed, pos);
                pos += INT_BYTES;
                lz4Block(compressed, pos, pos + size, out);
                pos += size;
            }
            assertEquals(compressed.length, pos);
        }
        return out.toByteArray();
    }

    /**
     * Decodes an LZ4 block, with matches too.
     *
     * @param data  array containing the block.
     * @param start position of the block.
     * @param end   position after the block.
     * @param out   destination of the decoded bytes (matches refer to this block only).
     */
    private static void lz4Block(final byte[] data, final int start, final int end, final ByteArrayOutputStream out) {
        final var block = new ByteArrayOutputStream();
        var pos = start;
        while (pos < end) {
            final var token = data[pos++] & BYTE_MASK;
            var literals = token >> TOKEN_SHIFT;
            if (literals == NIBBLE_MAX) {
                int extra;
                do {
                    extra = data[pos++] & BYTE_MASK;
                    literals += extra;
                } while (extra == LENGTH_CONTINUES);
            }
            block.write(data, pos, literals);
            pos += literals;
            if (pos >= end) {
                break;
            }
            final var offset = (data[pos] & BYTE_MASK) | ((data[pos + 1] & BYTE_MASK) << BYTE_BITS);
            pos += 2;
            var matchLength = token & NIBBLE_MAX;
            if (matchLength == NIBBLE_MAX) {
                int extra;
                do {
                    extra = data[pos++] & BYTE_MASK;
                    matchLength += extra;
                } while (extra == LENGTH_CONTINUES);
            }
            matchLength += MIN_MATCH;
            for (var i = 0; i < matchLength; i++) {
                final var bytes = block.toByteArray();
                block.write(bytes[bytes.length - offset]);
            }
        }
        final var bytes = block.toByteArray();
        out.write(bytes, 0, bytes.length);
    }

    /**
     * Reads a little-endian integer.
     *
     * @param data array.
     * @param pos  position.
     * @return the integer.
     */
    private static int readInt(final byte[] data, final int pos) {
        var result = 0;
        for (var i = 0; i < INT_BYTES; i++) {
            result |= (data[pos + i] & BYTE_MASK) << (i * BYTE_BITS);
        }
        return result;
    }

    /**
     * Decodes integers as {@code _DecodeIntegers} of OpenUSD does.
     *
     * @param encoded encoded bytes.
     * @param count   number of integers.
     * @return the integers.
     */
    private static int[] decodeIntegers(final byte[] encoded, final int count) {
        final var result = new int[count];
        if (count == 0) {
            assertEquals(0, encoded.length);
            return result;
        }
        final var common = readInt(encoded, 0);
        final var codes = INT_BYTES;
        var values = codes + (count * CODE_BITS + BYTE_BITS - 1) / BYTE_BITS;
        var prev = 0;
        for (var i = 0; i < count; i++) {
            final var shift = CODE_BITS * (i % (BYTE_BITS / CODE_BITS));
            final var code = (encoded[codes + i / (BYTE_BITS / CODE_BITS)] >> shift) & CODE_MASK;
            switch (code) {
                case 0 -> prev += common;
                case 1 -> prev += encoded[values++];
                case 2 -> {
                    prev += (short) ((encoded[values] & BYTE_MASK) | (encoded[values + 1] << BYTE_BITS));
                    values += 2;
                }
                default -> {
                    prev += readInt(encoded, values);
                    values += INT_BYTES;
                }
            }
            result[i] = prev;
        }
        assertEquals(encoded.length, values);
        return result;
    }
}
