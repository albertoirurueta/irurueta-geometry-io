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

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;

/**
 * Streaming decoder of the integer coding of {@code Sdf_IntegerCompression} of OpenUSD, for 32 and 64 bits. The
 * compressed data (see {@link USDCBlockDecoder}) decompresses to the most common difference between consecutive
 * integers, two-bit codes (one per integer), and the differences that are not the common one.
 * <p>
 * As the codes and the differences are in different places, the compressed bytes are decompressed twice at the same
 * time: one decoder reads the codes, and another one skips them and reads the differences. So the memory does not
 * depend on the number of integers.
 * <p>
 * A decoder is not safe for use by several threads. After a failure it cannot be used any more.
 */
final class USDCIntegerDecoder {

    /**
     * Largest number of bytes that a byte of an LZ4 block decompresses to.
     */
    private static final long MAX_EXPANSION = 255;

    /**
     * Number of integers whose codes share a byte.
     */
    private static final int CODES_PER_BYTE = 4;

    /**
     * Bits of the code of an integer.
     */
    private static final int CODE_BITS = 2;

    /**
     * Mask of a code.
     */
    private static final int CODE_MASK = 3;

    /**
     * Code of an integer equal to the most common difference.
     */
    private static final int CODE_COMMON = 0;

    /**
     * Code of the shortest difference: 8 bits for 32-bit integers, 16 bits for 64-bit ones.
     */
    private static final int CODE_SMALL = 1;

    /**
     * Code of the middle difference: 16 bits for 32-bit integers, 32 bits for 64-bit ones.
     */
    private static final int CODE_MEDIUM = 2;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Size of the buffer of the codes.
     */
    private static final int CODES_BUFFER_SIZE = 2048;

    /**
     * Size of the buffer of the differences.
     */
    private static final int VALUES_BUFFER_SIZE = 8192;

    /**
     * Number of bytes of each integer: 4 or 8.
     */
    private final int width;

    /**
     * Number of integers that have not been read.
     */
    private long remaining;

    /**
     * Decoder of the codes, or {@code null} when there are no integers.
     */
    private final USDCBlockDecoder codes;

    /**
     * Decoder of the differences, or {@code null} when there are no integers.
     */
    private final USDCBlockDecoder values;

    /**
     * Number of bytes of codes that have not been read from their decoder.
     */
    private long codesLeft;

    /**
     * Buffered codes.
     */
    private final byte[] codesBuffer;

    /**
     * Number of bytes in the buffer of codes.
     */
    private int codesLength;

    /**
     * Index of the next byte of the buffer of codes.
     */
    private int codesIndex;

    /**
     * Codes of the current byte that have not been used, the next one in the lowest bits.
     */
    private int codeByte;

    /**
     * Number of codes of the current byte that have not been used.
     */
    private int codesInByte;

    /**
     * Buffered differences.
     */
    private final byte[] valuesBuffer;

    /**
     * Number of bytes in the buffer of differences.
     */
    private int valuesLength;

    /**
     * Index of the next byte of the buffer of differences.
     */
    private int valuesIndex;

    /**
     * Most common difference.
     */
    private long common;

    /**
     * Last integer.
     */
    private long previous;

    /**
     * Constructor.
     *
     * @param input          layer.
     * @param position       position in the layer of the compressed data.
     * @param compressedSize number of bytes of the compressed data.
     * @param count          number of integers. When it is zero the data is not read.
     * @param wide           true for 64-bit integers, false for 32-bit ones.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not inside the layer, the compressed size cannot hold that number
     *                               of integers or the data is not valid.
     */
    USDCIntegerDecoder(final USDCInput input, final long position, final long compressedSize, final long count,
                       final boolean wide) throws IOException, GeometryDataException {
        width = wide ? Long.BYTES : Integer.BYTES;
        // a negative size or one that overflows gives a range that is rejected
        final var codesCursor = input.cursor(position, position + compressedSize);
        checkCount(count, compressedSize, width);
        remaining = count;
        if (count == 0) {
            codes = null;
            values = null;
            codesBuffer = null;
            valuesBuffer = null;
            return;
        }
        codesLeft = codesSize(count);
        // limited so that the size of all the data cannot overflow
        final var valuesSize = Math.min(count, (Long.MAX_VALUE - width - codesLeft) / width) * width;
        final var size = width + codesLeft + valuesSize;
        codes = new USDCBlockDecoder(codesCursor, size);
        values = new USDCBlockDecoder(input.cursor(position, position + compressedSize), size);
        codesBuffer = new byte[(int) Math.min(CODES_BUFFER_SIZE, Math.max(codesLeft, width))];
        valuesBuffer = new byte[(int) Math.min(VALUES_BUFFER_SIZE, valuesSize)];

        if (codes.read(codesBuffer, 0, width) < width) {
            throw endOfData();
        }
        common = signed(codesBuffer, 0, width);
        values.skip(width + codesLeft);
    }

    /**
     * Checks that compressed data can hold a number of integers: LZ4 expands at most 255 times, and each byte of
     * codes has four integers.
     *
     * @param count          number of integers.
     * @param compressedSize number of bytes of the compressed data, not larger than a file.
     * @param width          number of bytes of each integer.
     * @throws GeometryDataException if the count is negative or the data cannot hold it.
     */
    static void checkCount(final long count, final long compressedSize, final int width)
            throws GeometryDataException {
        // the size is limited first, so that the product cannot overflow
        final var limit = Math.min(compressedSize, Long.MAX_VALUE / MAX_EXPANSION) * MAX_EXPANSION;
        if (count < 0 || count > 0 && width + codesSize(count) > limit) {
            throw new GeometryDataException("Invalid number of integers of a USDC layer: " + count + " in "
                    + compressedSize + " compressed bytes");
        }
    }

    /**
     * Reads the next integer of 32 bits.
     *
     * @return the integer.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid.
     * @throws IllegalStateException if the integers have 64 bits or all of them have been read.
     */
    int nextInt() throws IOException, GeometryDataException {
        if (width != Integer.BYTES) {
            throw new IllegalStateException("The integers have 64 bits");
        }
        return (int) nextLong();
    }

    /**
     * Reads the next integer. Integers of 32 bits are sign extended.
     *
     * @return the integer.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid.
     * @throws IllegalStateException if all the integers have been read.
     */
    long nextLong() throws IOException, GeometryDataException {
        if (remaining == 0) {
            throw new IllegalStateException("All the integers have been read");
        }
        final var code = nextCode();
        final var difference = switch (code) {
            case CODE_COMMON -> common;
            case CODE_SMALL -> nextDifference(width / CODES_PER_BYTE);
            case CODE_MEDIUM -> nextDifference(width / 2);
            default -> nextDifference(width);
        };
        previous += difference;
        if (width == Integer.BYTES) {
            previous = (int) previous;
        }
        remaining--;
        if (remaining == 0 && (valuesIndex < valuesLength || !values.isAtEnd())) {
            throw new GeometryDataException("Compressed integers of a USDC layer have more data than expected");
        }
        return previous;
    }

    /**
     * Gets the number of bytes of the codes.
     *
     * @param count number of integers, not negative.
     * @return number of bytes.
     */
    private static long codesSize(final long count) {
        return count / CODES_PER_BYTE + (count % CODES_PER_BYTE == 0 ? 0 : 1);
    }

    /**
     * Gets a signed little-endian integer.
     *
     * @param bytes  array that contains it.
     * @param offset index of its first byte.
     * @param size   number of bytes: 1, 2, 4 or 8.
     * @return the integer.
     */
    private static long signed(final byte[] bytes, final int offset, final int size) {
        long result = bytes[offset + size - 1];
        for (var i = size - 2; i >= 0; i--) {
            result = result << BYTE_BITS | bytes[offset + i] & BYTE_MASK;
        }
        return result;
    }

    /**
     * Reads the code of the next integer.
     *
     * @return the code.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid or ends early.
     */
    private int nextCode() throws IOException, GeometryDataException {
        if (codesInByte == 0) {
            if (codesIndex == codesLength) {
                final var size = (int) Math.min(codesBuffer.length, codesLeft);
                if (codes.read(codesBuffer, 0, size) < size) {
                    throw endOfData();
                }
                codesLeft -= size;
                codesLength = size;
                codesIndex = 0;
            }
            codeByte = codesBuffer[codesIndex++] & BYTE_MASK;
            codesInByte = CODES_PER_BYTE;
        }
        final var code = codeByte & CODE_MASK;
        codeByte >>= CODE_BITS;
        codesInByte--;
        return code;
    }

    /**
     * Reads the next difference that is not the common one.
     *
     * @param size number of bytes of the difference.
     * @return the difference.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the data is not valid or ends early.
     */
    private long nextDifference(final int size) throws IOException, GeometryDataException {
        var available = valuesLength - valuesIndex;
        if (available < size) {
            System.arraycopy(valuesBuffer, valuesIndex, valuesBuffer, 0, available);
            available += values.read(valuesBuffer, available, valuesBuffer.length - available);
            valuesLength = available;
            valuesIndex = 0;
            if (available < size) {
                throw endOfData();
            }
        }
        final var result = signed(valuesBuffer, valuesIndex, size);
        valuesIndex += size;
        return result;
    }

    /**
     * Creates the exception of data that ends before it should.
     *
     * @return the exception.
     */
    private static GeometryDataException endOfData() {
        return new GeometryDataException("Compressed integers of a USDC layer end early");
    }
}
