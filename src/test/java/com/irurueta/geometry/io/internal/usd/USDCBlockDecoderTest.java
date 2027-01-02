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
import com.irurueta.geometry.io.TestFiles;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link USDCBlockDecoder}.
 */
class USDCBlockDecoderTest {

    /**
     * Seed of the random data.
     */
    private static final long SEED = 1234L;

    /**
     * Length of data larger than the window.
     */
    private static final int LENGTH = 300000;

    /**
     * Small maximum size of the chunks, to have several of them.
     */
    private static final long SMALL_CHUNK = 70000L;

    /**
     * Largest distance of a match of LZ4.
     */
    private static final int MAX_DISTANCE = 65535;

    /**
     * Length of the shortest match of LZ4.
     */
    private static final int MIN_MATCH = 4;

    /**
     * Largest value of a length in the token of a sequence.
     */
    private static final int NIBBLE_MAX = 15;

    /**
     * Value of an extra byte of a length that continues.
     */
    private static final int CONTINUES = 255;

    /**
     * Number of sequences of the random block.
     */
    private static final int SEQUENCES = 2000;

    /**
     * Largest number of bytes read or skipped in one call.
     */
    private static final int MAX_STEP = 100000;

    /**
     * Maximum size of chunks that gives many of them.
     */
    private static final long TINY_CHUNK = 2500L;

    /**
     * Number of literals before a plain match.
     */
    private static final int PATTERN_LENGTH = 6;

    /**
     * Period of the repeated bytes.
     */
    private static final int PERIOD = 3;

    /**
     * Length of a short overlapping match.
     */
    private static final int SHORT_MATCH = 10;

    /**
     * Length of a long overlapping match.
     */
    private static final int LONG_MATCH = 600;

    /**
     * Largest distance of the short overlapping matches.
     */
    private static final int SHORT_DISTANCE = 16;

    /**
     * Range of the distances near the largest one.
     */
    private static final int NEAR_DISTANCE = 8;

    /**
     * Number of kinds of random matches and of ways to consume bytes.
     */
    private static final int KINDS = 3;

    /**
     * Bound of the number of literals of a random sequence.
     */
    private static final int MAX_LITERALS = 40;

    /**
     * Bound of the length of a random match.
     */
    private static final int MAX_MATCH = 400;

    /**
     * Bound of the small steps.
     */
    private static final int SMALL_STEP = 50;

    /**
     * Expected size of the invalid data.
     */
    private static final int SOME_SIZE = 100;

    /**
     * Number of bytes of data with a length that keeps growing.
     */
    private static final int LONG_DATA = 10000;

    /**
     * Directory of the temporary files.
     */
    @TempDir
    private Path directory;

    /**
     * Inputs opened by a test.
     */
    private final List<USDCInput> inputs = new ArrayList<>();

    /**
     * Closes the inputs.
     *
     * @throws IOException if a file cannot be closed.
     */
    @AfterEach
    void closeInputs() throws IOException {
        for (final var input : inputs) {
            input.close();
        }
    }

    /**
     * Data written by {@link USDCCompression} in one or several chunks is read back.
     *
     * @param maxChunk maximum size of a chunk.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {SMALL_CHUNK, USDCCompression.MAX_CHUNK_SIZE, TINY_CHUNK})
    void read_whenCompressedByThisLibrary_returnsData(final long maxChunk) throws Exception {
        final var data = randomBytes(LENGTH);
        final var out = new ByteArrayOutputStream();
        USDCCompression.compress(data, 0, data.length, out, maxChunk);
        final var decoder = decoder(out.toByteArray(), LENGTH);

        final var result = new byte[LENGTH];

        assertEquals(LENGTH, decoder.read(result, 0, LENGTH));
        assertArrayEquals(data, result);
        assertTrue(decoder.isAtEnd());
        assertEquals(0, decoder.read(result, 0, 1));
    }

    /**
     * Empty data has no bytes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void isAtEnd_whenDataIsEmpty_returnsTrue() throws Exception {
        final var decoder = decoder(USDCCompression.compress(new byte[0], 0, 0), 0);

        assertTrue(decoder.isAtEnd());
    }

    /**
     * A match that does not overlap its output copies previous bytes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPlainMatch_copiesPreviousBytes() throws Exception {
        final var out = new ByteArrayOutputStream();
        out.write(0);
        sequence(out, new byte[]{1, 2, 3, 4, 5, 6}, PATTERN_LENGTH, MIN_MATCH);
        sequence(out, new byte[]{7}, 0, 0);

        final var expected = new byte[]{1, 2, 3, 4, 5, 6, 1, 2, 3, 4, 7};
        assertArrayEquals(expected, readAll(out.toByteArray(), expected.length));
    }

    /**
     * A match that overlaps its output repeats the bytes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenOverlappingMatch_repeatsBytes() throws Exception {
        final var out = new ByteArrayOutputStream();
        out.write(0);
        sequence(out, new byte[]{1, 2, 3}, PERIOD, SHORT_MATCH);
        sequence(out, new byte[]{9}, 1, LONG_MATCH);

        final var result = readAll(out.toByteArray(), PERIOD + SHORT_MATCH + 1 + LONG_MATCH);

        for (var i = 0; i < PERIOD + SHORT_MATCH; i++) {
            assertEquals(i % PERIOD + 1, result[i]);
        }
        for (var i = PERIOD + SHORT_MATCH; i < result.length; i++) {
            assertEquals(result[PERIOD + SHORT_MATCH], result[i]);
        }
    }

    /**
     * A match can be as far as 65535 bytes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenMatchAtLargestDistance_copiesPreviousBytes() throws Exception {
        final var literals = randomBytes(MAX_DISTANCE);
        final var out = new ByteArrayOutputStream();
        out.write(0);
        sequence(out, literals, MAX_DISTANCE, 3 * MAX_DISTANCE);

        final var result = readAll(out.toByteArray(), 4 * MAX_DISTANCE);

        for (var i = 0; i < result.length; i++) {
            assertEquals(literals[i % MAX_DISTANCE], result[i]);
        }
    }

    /**
     * Random sequences, read and skipped in random steps, give the same bytes as the decoder of the tests.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenRandomSequencesAndSteps_returnsSameBytesAsTestReader() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var out = new ByteArrayOutputStream();
        out.write(0);
        var length = 0;
        for (var i = 0; i < SEQUENCES; i++) {
            final var literals = randomBytes(randomizer.nextInt(1, MAX_LITERALS));
            length += literals.length;
            final int distance;
            final var kind = randomizer.nextInt(0, KINDS);
            if (kind == 0) {
                distance = randomizer.nextInt(1, Math.min(length, SHORT_DISTANCE) + 1);
            } else if (kind == 1) {
                distance = randomizer.nextInt(1, Math.min(length, MAX_DISTANCE) + 1);
            } else {
                distance = Math.min(length, MAX_DISTANCE) - randomizer.nextInt(0, Math.min(length, NEAR_DISTANCE));
            }
            final var match = randomizer.nextInt(MIN_MATCH, MAX_MATCH);
            sequence(out, literals, distance, match);
            length += match;
        }
        final var data = out.toByteArray();
        final var expected = USDCTestReader.decompress(data, 0, data.length, length);
        final var decoder = decoder(data, length);

        final var result = new byte[length];
        var position = 0;
        while (position < length) {
            final var step = Math.min(length - position,
                    randomizer.nextInt(1, randomizer.nextBoolean() ? SMALL_STEP : MAX_STEP));
            switch (randomizer.nextInt(0, KINDS)) {
                case 0 -> assertEquals(step, decoder.read(result, position, step));
                case 1 -> {
                    decoder.skip(step);
                    System.arraycopy(expected, position, result, position, step);
                }
                default -> {
                    for (var i = 0; i < step; i++) {
                        result[position + i] = decoder.readByte();
                    }
                }
            }
            position += step;
        }

        assertArrayEquals(expected, result);
        assertTrue(decoder.isAtEnd());
    }

    /**
     * The tokens of the layers of {@code usdcat}, which have matches, are the same as the ones of the test reader.
     *
     * @param name name of the file.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"usd/usdcat-value-types.usdc", "usd/usdcat-animated-scene.usdc",
            "usd/usdcat-skinned-morphed.usdc"})
    void read_whenTokensOfUsdcat_returnsSameBytesAsTestReader(final String name) throws Exception {
        final var path = TestFiles.get(name).toPath();
        final var bytes = Files.readAllBytes(path);
        final var start = (int) new USDCTestReader(bytes).getSectionStart("TOKENS");
        final var view = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var size = (int) view.getLong(start + Long.BYTES);
        final var compressedSize = (int) view.getLong(start + 2 * Long.BYTES);
        final var data = start + 3 * Long.BYTES;
        final var input = new USDCInput(FileChannel.open(path, StandardOpenOption.READ), 0, bytes.length);
        inputs.add(input);
        final var decoder = new USDCBlockDecoder(input.cursor(data, data + (long) compressedSize), size);

        final var result = new byte[size];

        assertEquals(size, decoder.read(result, 0, size));
        assertTrue(decoder.isAtEnd());
        assertArrayEquals(USDCTestReader.decompress(bytes, data, compressedSize, size), result);
    }

    /**
     * Data is not at its end while there are bytes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void isAtEnd_whenBytesLeft_returnsFalse() throws Exception {
        assertFalse(decoder(new byte[]{0, 0x10, 1}, 1).isAtEnd());
    }

    /**
     * A negative size is rejected.
     */
    @Test
    void constructor_whenNegativeSize_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> decoder(new byte[]{0, 0}, -1));
    }

    /**
     * Reading beyond the data or skipping beyond it fails, as does a negative skip.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readByte_whenDataHasEnded_throwsGeometryDataException() throws Exception {
        final var data = new byte[]{0, 0x10, 5};
        final var decoder = decoder(data, 1);
        assertEquals(data[2], decoder.readByte());

        assertThrows(GeometryDataException.class, decoder::readByte);
        assertThrows(GeometryDataException.class, () -> decoder.skip(1));
        assertThrows(GeometryDataException.class, () -> decoder.skip(-1));
    }

    /**
     * A range outside the array is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenRangeOutsideArray_throwsIndexOutOfBoundsException() throws Exception {
        final var decoder = decoder(new byte[]{0, 0x10, 5}, 1);

        assertThrows(IndexOutOfBoundsException.class, () -> decoder.read(new byte[1], 0, 2));
    }

    /**
     * Each kind of invalid data is rejected.
     *
     * @param hex compressed data, as hexadecimal digits.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            // no bytes at all, no block, and a number of chunks over 127
            "", "00", "80", "FF00",
            // chunks of size zero, negative, larger than the data and with a truncated size
            "010000000000", "01ffffffff00", "01050000001061", "010100",
            // two chunks of which the second is missing
            "02020000001061",
            // bytes after the last chunk
            "0102000000106100",
            // literals longer than the block, and the extra bytes of a length that end with the block
            "002061", "00f0", "00f0ff",
            // offset cut, offset zero and offset before the start of the data
            "00106101", "001061000000", "001061020000",
            // length of the match cut
            "001f610100",
            // match before the start of its chunk
            "02" + "02000000" + "1061" + "04000000" + "00010000"})
    void read_whenInvalidData_throwsGeometryDataException(final String hex) throws Exception {
        final var data = java.util.HexFormat.of().parseHex(hex);

        assertThrows(GeometryDataException.class, () -> readAll(data, SOME_SIZE));
    }

    /**
     * Literals or matches over the expected size are rejected, as are lengths that keep growing.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenLargerThanExpected_throwsGeometryDataException() throws Exception {
        final var literals = new byte[]{0, 0x20, 1, 2};
        assertThrows(GeometryDataException.class, () -> readAll(literals, 1));

        final var match = new byte[]{0, 0x10, 1, 1, 0};
        assertThrows(GeometryDataException.class, () -> readAll(match, MIN_MATCH));

        final var longMatch = new byte[LONG_DATA];
        Arrays.fill(longMatch, (byte) CONTINUES);
        final var start = new byte[]{0, 0x1F, 1, 1, 0};
        System.arraycopy(start, 0, longMatch, 0, start.length);
        assertThrows(GeometryDataException.class, () -> readAll(longMatch, LENGTH));
    }

    /**
     * Data that gives fewer bytes than asked returns the number of them.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenDataEndsEarly_returnsNumberOfBytes() throws Exception {
        final var decoder = decoder(new byte[]{0, 0x20, 1, 2}, LENGTH);

        assertEquals(2, decoder.read(new byte[MIN_MATCH], 0, MIN_MATCH));
    }

    /**
     * Writes one sequence of LZ4.
     *
     * @param out      destination.
     * @param literals literals.
     * @param distance distance of the match, or zero for a sequence without match.
     * @param match    length of the match.
     */
    private static void sequence(final ByteArrayOutputStream out, final byte[] literals, final int distance,
                                 final int match) {
        final var matchLength = distance == 0 ? 0 : match - MIN_MATCH;
        out.write(Math.min(literals.length, NIBBLE_MAX) << MIN_MATCH | Math.min(matchLength, NIBBLE_MAX));
        extraLength(out, literals.length);
        out.writeBytes(literals);
        if (distance != 0) {
            out.write(distance);
            out.write(distance >> Byte.SIZE);
            extraLength(out, matchLength);
        }
    }

    /**
     * Writes the extra bytes of a length.
     *
     * @param out    destination.
     * @param length length.
     */
    private static void extraLength(final ByteArrayOutputStream out, final int length) {
        if (length >= NIBBLE_MAX) {
            var rest = length - NIBBLE_MAX;
            while (rest >= CONTINUES) {
                out.write(CONTINUES);
                rest -= CONTINUES;
            }
            out.write(rest);
        }
    }

    /**
     * Gets random bytes.
     *
     * @param length number of bytes.
     * @return bytes.
     */
    private static byte[] randomBytes(final int length) {
        final var result = new byte[length];
        new Random(SEED + length).nextBytes(result);
        return result;
    }

    /**
     * Decompresses data of an expected size, failing if it has more bytes.
     *
     * @param data compressed data.
     * @param size expected size.
     * @return decompressed bytes.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid.
     */
    private byte[] readAll(final byte[] data, final int size) throws IOException, GeometryDataException {
        final var decoder = decoder(data, size);
        final var result = new byte[size];
        final var length = decoder.read(result, 0, size);
        decoder.isAtEnd();
        if (length == 0) {
            decoder.readByte();
        }
        return Arrays.copyOf(result, length);
    }

    /**
     * Creates a decoder of data written to a temporary file.
     *
     * @param data    compressed data.
     * @param maxSize largest decompressed size.
     * @return the decoder.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the decoder cannot be created.
     */
    private USDCBlockDecoder decoder(final byte[] data, final long maxSize)
            throws IOException, GeometryDataException {
        final var file = Files.createTempFile(directory, "block", ".bin");
        Files.write(file, data);
        final var input = new USDCInput(FileChannel.open(file, StandardOpenOption.READ), 0, data.length);
        inputs.add(input);
        return new USDCBlockDecoder(input.cursor(0, data.length), maxSize);
    }
}
