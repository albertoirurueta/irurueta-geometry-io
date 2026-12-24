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
package com.irurueta.geometry.io.internal.pcd;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.statistics.UniformRandomizer;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.Random;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link PCDLzf}.
 */
class PCDLzfTest {

    /**
     * Output size of three bytes.
     */
    private static final int THREE_BYTES = 3;

    /**
     * Output size of four bytes.
     */
    private static final int FOUR_BYTES = 4;

    /**
     * Output size of six bytes.
     */
    private static final int SIX_BYTES = 6;

    /**
     * Seed of the randomizers.
     */
    private static final long SEED = 2026L;

    /**
     * Number of windows of the random block.
     */
    private static final int WINDOWS = 5;

    /**
     * Number of different values of the random block, small to get many references.
     */
    private static final int ALPHABET = 4;

    /**
     * Number of different values of the random block of incompressible data.
     */
    private static final int BYTE_VALUES = 256;

    /**
     * Length of the run of the long reference.
     */
    private static final int LONG_RUN = 300;

    /**
     * Length of the data of the long literal run.
     */
    private static final int LONG_LITERAL = 100;

    /**
     * Control byte of a reference of length 3 with offset in the low byte.
     */
    private static final int SHORT_REFERENCE = 0x20;

    /**
     * Control byte of a reference of length 5.
     */
    private static final int REFERENCE_5 = 0x60;

    /**
     * Control byte of a reference with a length in the next byte.
     */
    private static final int LONG_REFERENCE = 0xE0;

    /**
     * Extra length of the long reference test, added to 7 and 2.
     */
    private static final int LONG_EXTRA = 11;

    /**
     * Length of the data of the long reference test.
     */
    private static final int LONG_REFERENCE_LENGTH = 2 + 7 + LONG_EXTRA + 2;

    /**
     * Checks that literal runs are copied.
     *
     * @throws Exception never happens.
     */
    @Test
    void decode_whenOnlyLiterals_copiesThem() throws Exception {
        final var compressed = new byte[]{2, 'a', 'b', 'c'};

        assertArrayEquals(new byte[]{'a', 'b', 'c'}, decode(compressed, THREE_BYTES));
    }

    /**
     * Checks that a short reference copies bytes of the output.
     *
     * @throws Exception never happens.
     */
    @Test
    void decode_whenShortReference_copiesPreviousBytes() throws Exception {
        final var compressed = new byte[]{2, 'a', 'b', 'c', SHORT_REFERENCE, 2};

        assertArrayEquals("abcabc".getBytes(), decode(compressed, SIX_BYTES));
    }

    /**
     * Checks that a reference longer than its offset repeats the bytes.
     *
     * @throws Exception never happens.
     */
    @Test
    void decode_whenOverlappingReference_repeatsBytes() throws Exception {
        final var compressed = new byte[]{0, 'a', REFERENCE_5, 0};

        assertArrayEquals("aaaaaa".getBytes(), decode(compressed, SIX_BYTES));
    }

    /**
     * Checks that a reference with the length in the next byte is decoded.
     *
     * @throws Exception never happens.
     */
    @Test
    void decode_whenLongReference_copiesPreviousBytes() throws Exception {
        final var compressed = new byte[]{1, 'a', 'b', (byte) LONG_REFERENCE, LONG_EXTRA, 1};
        final var expected = new byte[LONG_REFERENCE_LENGTH];
        for (var i = 0; i < expected.length; i++) {
            expected[i] = (byte) (i % 2 == 0 ? 'a' : 'b');
        }

        assertArrayEquals(expected, decode(compressed, LONG_REFERENCE_LENGTH));
    }

    /**
     * Checks that an empty block is decoded to nothing.
     *
     * @throws Exception never happens.
     */
    @Test
    void decode_whenEmpty_writesNothing() throws Exception {
        assertArrayEquals(new byte[0], decode(new byte[0], 0));
    }

    /**
     * Checks that a reference before the start of the output fails.
     */
    @Test
    void decode_whenReferenceBeforeStart_throwsGeometryDataException() {
        final var compressed = new byte[]{SHORT_REFERENCE, 0};

        assertThrows(GeometryDataException.class, () -> decode(compressed, THREE_BYTES));
    }

    /**
     * Checks that a reference further than what was written fails.
     */
    @Test
    void decode_whenOffsetExceedsProducedBytes_throwsGeometryDataException() {
        final var compressed = new byte[]{0, 'a', SHORT_REFERENCE, 1};

        assertThrows(GeometryDataException.class, () -> decode(compressed, FOUR_BYTES));
    }

    /**
     * Checks that a stream shorter than the compressed size fails.
     */
    @Test
    void decode_whenStreamEndsBeforeCompressedSize_throwsGeometryDataException() {
        final var compressed = new byte[]{2, 'a', 'b', 'c'};

        assertThrows(GeometryDataException.class, () -> decode(new ByteArrayInputStream(compressed),
                compressed.length + 1L, new ByteArrayOutputStream(), THREE_BYTES));
    }

    /**
     * Checks that a literal run longer than the compressed size fails.
     */
    @Test
    void decode_whenLiteralRunIsTruncated_throwsGeometryDataException() {
        final var compressed = new byte[]{5, 'a'};

        assertThrows(GeometryDataException.class, () -> decode(compressed, SIX_BYTES));
    }

    /**
     * Checks that a reference without its last byte fails.
     */
    @Test
    void decode_whenReferenceIsTruncated_throwsGeometryDataException() {
        final var compressed = new byte[]{0, 'a', (byte) LONG_REFERENCE};

        assertThrows(GeometryDataException.class, () -> decode(compressed, SIX_BYTES));
    }

    /**
     * Checks that an output shorter than expected fails.
     */
    @Test
    void decode_whenOutputIsShorterThanExpected_throwsGeometryDataException() {
        final var compressed = new byte[]{2, 'a', 'b', 'c'};

        assertThrows(GeometryDataException.class, () -> decode(compressed, FOUR_BYTES));
    }

    /**
     * Checks that an output longer than expected fails.
     */
    @Test
    void decode_whenOutputIsLongerThanExpected_throwsGeometryDataException() {
        final var compressed = new byte[]{2, 'a', 'b', 'c'};

        assertThrows(GeometryDataException.class, () -> decode(compressed, 2));
    }

    /**
     * Checks that a reference longer than the expected output fails.
     */
    @Test
    void decode_whenReferenceExceedsExpectedSize_throwsGeometryDataException() {
        final var compressed = new byte[]{0, 'a', REFERENCE_5, 0};

        assertThrows(GeometryDataException.class, () -> decode(compressed, THREE_BYTES));
    }

    /**
     * Checks that encoding and decoding a block of several windows with many repeated sequences returns it.
     *
     * @throws Exception never happens.
     */
    @Test
    void encode_whenRandomBlockOfSeveralWindows_decodesToSameBlock() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var data = new byte[WINDOWS * PCDLzf.WINDOW + 17];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) randomizer.nextInt(0, ALPHABET);
        }

        final var encoded = PCDLzf.encode(data);

        assertTrue(encoded.length < data.length);
        assertArrayEquals(data, decode(encoded, data.length));
    }

    /**
     * Checks that encoding and decoding data that cannot be compressed returns it.
     *
     * @throws Exception never happens.
     */
    @Test
    void encode_whenRandomBytes_decodesToSameBytes() throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var data = new byte[WINDOWS * PCDLzf.WINDOW];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) randomizer.nextInt(0, BYTE_VALUES);
        }

        assertArrayEquals(data, decode(PCDLzf.encode(data), data.length));
    }

    /**
     * Checks that a long run of the same byte is encoded with references of the maximum length.
     *
     * @throws Exception never happens.
     */
    @Test
    void encode_whenLongRepeatedRun_usesReferencesAndDecodesToSameBytes() throws Exception {
        final var data = new byte[LONG_RUN];
        Arrays.fill(data, (byte) 'z');

        final var encoded = PCDLzf.encode(data);

        assertTrue(encoded.length < LONG_LITERAL);
        assertArrayEquals(data, decode(encoded, data.length));
    }

    /**
     * Checks that data with a long literal run is split in runs of 32 bytes.
     *
     * @throws Exception never happens.
     */
    @Test
    void encode_whenLiteralsLongerThanARun_splitsThem() throws Exception {
        final var data = new byte[LONG_LITERAL];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) i;
        }

        assertArrayEquals(data, decode(PCDLzf.encode(data), data.length));
    }

    /**
     * Checks that data shorter than a reference is encoded as literals.
     *
     * @throws Exception never happens.
     */
    @Test
    void encode_whenDataIsEmptyOrTiny_decodesToSameBytes() throws Exception {
        assertArrayEquals(new byte[0], decode(PCDLzf.encode(new byte[0]), 0));
        assertArrayEquals(new byte[]{1, 1}, decode(PCDLzf.encode(new byte[]{1, 1}), 2));
    }

    /**
     * Decodes a block held in memory.
     *
     * @param compressed             compressed block.
     * @param uncompressedSize       expected size.
     * @return decoded bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the block is not valid.
     */
    private static byte[] decode(final byte[] compressed, final long uncompressedSize)
            throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        PCDLzf.decode(new ByteArrayInputStream(compressed), compressed.length, out, uncompressedSize);
        return out.toByteArray();
    }

    /**
     * Decodes a block read from a stream.
     *
     * @param in                     stream with the block.
     * @param compressedSize         size of the block.
     * @param out                    stream to write to.
     * @param uncompressedSize       expected size.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the block is not valid.
     */
    private static void decode(final ByteArrayInputStream in, final long compressedSize,
                               final ByteArrayOutputStream out, final long uncompressedSize)
            throws IOException, GeometryDataException {
        PCDLzf.decode(in, compressedSize, out, uncompressedSize);
    }
}
