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
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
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
import java.util.stream.IntStream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link USDCIntegerDecoder}.
 */
class USDCIntegerDecoderTest {

    /**
     * Seed of the random data.
     */
    private static final long SEED = 4321L;

    /**
     * Number of integers of the large arrays.
     */
    private static final int MANY = 200000;

    /**
     * Small maximum size of the chunks, to have several of them.
     */
    private static final long SMALL_CHUNK = 7001L;

    /**
     * Minimum number of compressed arrays of the value types layer.
     */
    private static final int COMPRESSED_ARRAYS = 3;

    /**
     * Number of codes in a byte.
     */
    private static final int CODES_PER_BYTE = 4;

    /**
     * A small number of integers over one byte of codes.
     */
    private static final int SOME = 17;

    /**
     * Number of sizes of the differences of 32-bit integers.
     */
    private static final int SHORT_KINDS = 4;

    /**
     * Number of kinds of differences of 64-bit integers.
     */
    private static final int WIDE_KINDS = 5;

    /**
     * Range of the random offsets from the limits.
     */
    private static final int SPREAD = 10;

    /**
     * Largest number of 32-bit integers that one compressed byte can hold.
     */
    private static final int MOST_IN_ONE_BYTE = 1004;

    /**
     * Number of encoded bytes that cut the differences.
     */
    private static final int SOME_DIFFERENCES = 9;

    /**
     * Factor of values with large differences.
     */
    private static final int SCALE = 1000;

    /**
     * Code of the longest difference.
     */
    private static final int LARGE_CODE = 3;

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
     * Integers compressed by {@link USDCCompression} are read back.
     *
     * @param count number of integers.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, CODES_PER_BYTE - 1, CODES_PER_BYTE, CODES_PER_BYTE + 1, SOME, MANY})
    void nextInt_whenCompressedByThisLibrary_returnsValues(final int count) throws Exception {
        final var values = randomInts(count);
        final var out = new ByteArrayOutputStream();
        USDCCompression.compressIntegers(values, count, out);

        assertArrayEquals(values, ints(decoder(out.toByteArray(), count, false), count));
    }

    /**
     * Integers in several chunks are read back.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextInt_whenSeveralChunks_returnsValues() throws Exception {
        final var values = randomInts(MANY);
        final var encoded = encode(Arrays.stream(values).asLongStream().toArray(), false);
        final var out = new ByteArrayOutputStream();
        USDCCompression.compress(encoded, 0, encoded.length, out, SMALL_CHUNK);

        assertArrayEquals(values, ints(decoder(out.toByteArray(), MANY, false), MANY));
    }

    /**
     * 64-bit integers with every size of difference are read back, with wrap-around.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextLong_whenWideIntegers_returnsValues() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var values = new long[MANY];
        var previous = 0L;
        for (var i = 0; i < values.length; i++) {
            previous += switch (randomizer.nextInt(0, WIDE_KINDS)) {
                case 0 -> 1L;
                case 1 -> (short) randomizer.nextInt();
                case 2 -> randomizer.nextInt();
                case SHORT_KINDS - 1 -> Long.MAX_VALUE - randomizer.nextInt(0, SPREAD);
                default -> Long.MIN_VALUE + randomizer.nextInt(0, SPREAD);
            };
            values[i] = previous;
        }
        final var encoded = encode(values, true);
        final var decoder = decoder(USDCCompression.compress(encoded, 0, encoded.length), MANY, true);

        for (final var value : values) {
            assertEquals(value, decoder.nextLong());
        }
    }

    /**
     * Differences of 32-bit integers wrap around.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextInt_whenDifferencesOverflow_wrapsAround() throws Exception {
        final var values = new int[]{Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, -1, 1};
        final var out = new ByteArrayOutputStream();
        USDCCompression.compressIntegers(values, values.length, out);

        assertArrayEquals(values, ints(decoder(out.toByteArray(), values.length, false), values.length));
    }

    /**
     * With no integers the data is not read, and asking for one fails.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextLong_whenNoIntegers_throwsIllegalStateException() throws Exception {
        final var decoder = decoder(new byte[0], 0, false);

        assertThrows(IllegalStateException.class, decoder::nextLong);
    }

    /**
     * 64-bit integers cannot be read as 32-bit ones.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextInt_whenWideIntegers_throwsIllegalStateException() throws Exception {
        final var encoded = encode(new long[]{1L}, true);
        final var decoder = decoder(USDCCompression.compress(encoded, 0, encoded.length), 1, true);

        assertThrows(IllegalStateException.class, decoder::nextInt);
    }

    /**
     * The compressed arrays of integers of a layer of {@code usdcat} are the same as the ones of the test reader.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextLong_whenArraysOfUsdcat_returnsSameValuesAsTestReader() throws Exception {
        final var path = TestFiles.get("usd/usdcat-value-types.usdc").toPath();
        final var bytes = Files.readAllBytes(path);
        final var reader = new USDCTestReader(bytes);
        final var view = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var input = new USDCInput(FileChannel.open(path, StandardOpenOption.READ), 0, bytes.length);
        inputs.add(input);

        var arrays = 0;
        for (final var spec : reader.getSpecs()) {
            final var rep = spec.reps().get("default");
            if (rep == null || !USDCTestReader.isArray(rep) || !USDCTestReader.isCompressed(rep)) {
                continue;
            }
            final var type = USDCTestReader.typeOf(rep);
            if (type < USDCTestReader.TYPE_INT || type > USDCTestReader.TYPE_UINT64) {
                continue;
            }
            final var start = (int) USDCTestReader.payloadOf(rep);
            final var count = (int) view.getLong(start);
            final var size = view.getLong(start + Long.BYTES);
            final var wide = type >= USDCTestReader.TYPE_INT64;
            final var decoder = new USDCIntegerDecoder(input, start + 2L * Long.BYTES, size, count, wide);
            final var expected = reader.value(rep);
            for (var i = 0; i < count; i++) {
                var value = decoder.nextLong();
                if (type == USDCTestReader.TYPE_UINT) {
                    value = Integer.toUnsignedLong((int) value);
                }
                assertEquals(((Number) java.lang.reflect.Array.get(expected, i)).longValue(), value, spec.path());
            }
            arrays++;
        }

        assertTrue(arrays >= COMPRESSED_ARRAYS);
    }

    /**
     * A count that the compressed data can hold is accepted.
     */
    @Test
    void checkCount_whenDataCanHoldIt_doesNotThrow() {
        assertDoesNotThrow(() -> USDCIntegerDecoder.checkCount(0, 0, Integer.BYTES));
        assertDoesNotThrow(() -> USDCIntegerDecoder.checkCount(MOST_IN_ONE_BYTE, 1, Integer.BYTES));
        assertDoesNotThrow(() -> USDCIntegerDecoder.checkCount(Long.MAX_VALUE, Long.MAX_VALUE, Long.BYTES));
    }

    /**
     * A negative count or one that the compressed data cannot hold is rejected.
     *
     * @param count          number of integers.
     * @param compressedSize size of the compressed data.
     */
    @ParameterizedTest
    @CsvSource({"-1, 100", "1005, 1", "1, 0", "1, -1", "9223372036854775807, 100"})
    void checkCount_whenDataCannotHoldIt_throwsGeometryDataException(final long count, final long compressedSize) {
        assertThrows(GeometryDataException.class,
                () -> USDCIntegerDecoder.checkCount(count, compressedSize, Integer.BYTES));
    }

    /**
     * A range outside the layer is rejected.
     *
     * @param position       position of the data.
     * @param compressedSize size of the data.
     */
    @ParameterizedTest
    @CsvSource({"0, 3", "0, -1", "1, 9223372036854775807", "-1, 1"})
    void constructor_whenRangeOutsideLayer_throwsGeometryDataException(final long position,
                                                                       final long compressedSize) {
        assertThrows(GeometryDataException.class, () -> {
            final var input = input(new byte[2]);
            new USDCIntegerDecoder(input, position, compressedSize, 1, false);
        });
    }

    /**
     * A count that the data cannot hold is rejected by the constructor.
     */
    @Test
    void constructor_whenHugeCount_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> decoder(new byte[]{0, 0}, Long.MAX_VALUE, false));
    }

    /**
     * Data without the common difference is rejected.
     */
    @Test
    void constructor_whenNoCommonDifference_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> decoder(USDCCompression.compress(new byte[2], 0, 2), 1, false));
    }

    /**
     * Data without codes, without all of them or without differences is rejected.
     *
     * @param length number of bytes of the encoded integers that are kept.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {Integer.BYTES, Integer.BYTES + 1, Integer.BYTES + 2, SOME_DIFFERENCES})
    void nextInt_whenDataEndsEarly_throwsGeometryDataException(final int length) throws Exception {
        final var values = IntStream.range(0, 3 * CODES_PER_BYTE).map(i -> i * i * SCALE).toArray();
        final var encoded = encode(Arrays.stream(values).asLongStream().toArray(), false);
        final var compressed = USDCCompression.compress(encoded, 0, length);

        assertThrows(GeometryDataException.class,
                () -> ints(decoder(compressed, values.length, false), values.length));
    }

    /**
     * Data with more bytes than its integers need is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void nextInt_whenMoreDataThanExpected_throwsGeometryDataException() throws Exception {
        final var out = new ByteArrayOutputStream();
        USDCCompression.compressIntegers(new int[]{0, 0, 1}, CODES_PER_BYTE - 1, out);
        final var compressed = out.toByteArray();

        assertThrows(GeometryDataException.class, () -> ints(decoder(compressed, 2, false), 2));
    }

    /**
     * Encodes integers with the coding of OpenUSD, using 1 as the common difference.
     *
     * @param values integers.
     * @param wide   true for 64-bit integers.
     * @return encoded bytes.
     */
    private static byte[] encode(final long[] values, final boolean wide) {
        final var width = wide ? Long.BYTES : Integer.BYTES;
        final var codes = new byte[(values.length + CODES_PER_BYTE - 1) / CODES_PER_BYTE];
        final var differences = ByteBuffer.allocate(values.length * width).order(ByteOrder.LITTLE_ENDIAN);
        var previous = 0L;
        for (var i = 0; i < values.length; i++) {
            var difference = values[i] - previous;
            if (!wide) {
                difference = (int) difference;
            }
            previous = values[i];
            final int code;
            if (difference == 1) {
                code = 0;
            } else if (difference == (wide ? (short) difference : (byte) difference)) {
                code = 1;
                if (wide) {
                    differences.putShort((short) difference);
                } else {
                    differences.put((byte) difference);
                }
            } else if (difference == (wide ? (int) difference : (short) difference)) {
                code = 2;
                if (wide) {
                    differences.putInt((int) difference);
                } else {
                    differences.putShort((short) difference);
                }
            } else {
                code = LARGE_CODE;
                if (wide) {
                    differences.putLong(difference);
                } else {
                    differences.putInt((int) difference);
                }
            }
            codes[i / CODES_PER_BYTE] |= (byte) (code << 2 * (i % CODES_PER_BYTE));
        }
        final var result = ByteBuffer.allocate(width + codes.length + differences.position())
                .order(ByteOrder.LITTLE_ENDIAN);
        if (wide) {
            result.putLong(1L);
        } else {
            result.putInt(1);
        }
        result.put(codes).put(differences.array(), 0, differences.position());
        return result.array();
    }

    /**
     * Gets random integers with differences of every size.
     *
     * @param count number of integers.
     * @return integers.
     */
    private static int[] randomInts(final int count) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var result = new int[count];
        var previous = 0;
        for (var i = 0; i < count; i++) {
            previous += switch (randomizer.nextInt(0, SHORT_KINDS)) {
                case 0 -> 1;
                case 1 -> (byte) randomizer.nextInt();
                case 2 -> (short) randomizer.nextInt();
                default -> randomizer.nextInt();
            };
            result[i] = previous;
        }
        return result;
    }

    /**
     * Reads integers of 32 bits.
     *
     * @param decoder decoder.
     * @param count   number of integers.
     * @return integers.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid.
     */
    private static int[] ints(final USDCIntegerDecoder decoder, final int count)
            throws IOException, GeometryDataException {
        final var result = new int[count];
        for (var i = 0; i < count; i++) {
            result[i] = decoder.nextInt();
        }
        return result;
    }

    /**
     * Creates a decoder of data written to a temporary file.
     *
     * @param data  compressed data.
     * @param count number of integers.
     * @param wide  true for 64-bit integers.
     * @return the decoder.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the decoder cannot be created.
     */
    private USDCIntegerDecoder decoder(final byte[] data, final long count, final boolean wide)
            throws IOException, GeometryDataException {
        return new USDCIntegerDecoder(input(data), 0, data.length, count, wide);
    }

    /**
     * Creates an input over data written to a temporary file.
     *
     * @param data bytes of the file.
     * @return the input.
     * @throws IOException           if the file cannot be used.
     * @throws GeometryDataException if the input cannot be created.
     */
    private USDCInput input(final byte[] data) throws IOException, GeometryDataException {
        final var file = Files.createTempFile(directory, "integers", ".bin");
        Files.write(file, data);
        final var input = new USDCInput(FileChannel.open(file, StandardOpenOption.READ), 0, data.length);
        inputs.add(input);
        return input;
    }
}
