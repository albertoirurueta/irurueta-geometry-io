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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.function.LongToIntFunction;

/**
 * Compression of the structural sections of a USDC (crate) file, compatible with the readers of OpenUSD.
 * <p>
 * Two layers are implemented, both written by OpenUSD with {@code TfFastCompression} and
 * {@code Sdf_IntegerCompression}:
 * <ul>
 *     <li>The framing of {@code TfFastCompression}: a first byte with the number of chunks ({@code 0} when the data
 *     fits in one), then the LZ4 blocks, each one preceded by its compressed size as a little-endian {@code int} when
 *     there is more than one chunk.</li>
 *     <li>The coding of 32-bit integers of {@code integerCoding.cpp}: the differences with the previous value, the
 *     most common difference, two-bit codes (common, 8, 16 or 32 bits) and the data of the values that are not
 *     common.</li>
 * </ul>
 * Every LZ4 block is made only of literals (no matches are searched). It is a valid block that any LZ4 decoder reads,
 * its size is known before writing any byte (it only depends on the size of the data), and it needs no hash table. The
 * output is therefore larger than that of OpenUSD for repetitive data, but it is read back identically.
 * <p>
 * A local implementation is needed because no irurueta library compresses with LZ4. A library of LZ4 would be a new
 * dependency and could not write the framing of OpenUSD.
 * <p>
 * Integers of 64 bits are not implemented: the crate file version 0.8.0 only uses them for arrays of {@code int64}
 * and {@code uint64} values, which a writer of meshes does not produce.
 */
final class USDCCompression {

    /**
     * Maximum size in bytes of the data of one chunk ({@code LZ4_MAX_INPUT_SIZE} of LZ4).
     */
    static final long MAX_CHUNK_SIZE = 0x7E000000L;

    /**
     * Maximum number of chunks that the first byte of the framing can hold.
     */
    static final int MAX_CHUNKS = 127;

    /**
     * Maximum size in bytes of the data that can be compressed ({@code TfFastCompression::GetMaxInputSize}).
     */
    static final long MAX_INPUT_SIZE = MAX_CHUNKS * MAX_CHUNK_SIZE;

    /**
     * Number of bytes of a 32-bit integer.
     */
    private static final int INT_BYTES = 4;

    /**
     * Number of integers whose codes share a byte.
     */
    private static final int CODES_PER_BYTE = 4;

    /**
     * Bits of the code of an integer.
     */
    private static final int CODE_BITS = 2;

    /**
     * Code of an integer equal to the most common difference.
     */
    private static final int CODE_COMMON = 0;

    /**
     * Code of a difference of 8 bits.
     */
    private static final int CODE_SMALL = 1;

    /**
     * Code of a difference of 16 bits.
     */
    private static final int CODE_MEDIUM = 2;

    /**
     * Code of a difference of 32 bits.
     */
    private static final int CODE_LARGE = 3;

    /**
     * Number of literals that fit in the token of an LZ4 sequence.
     */
    private static final int TOKEN_LITERALS = 15;

    /**
     * Shift of the literals count in the token of an LZ4 sequence.
     */
    private static final int TOKEN_SHIFT = 4;

    /**
     * Value of the extra bytes that mean that the length continues.
     */
    private static final int LENGTH_CONTINUES = 255;

    /**
     * Size of the buffer used to write bytes.
     */
    private static final int BUFFER_SIZE = 8192;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Initial capacity (a power of two) of the counter of differences.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Shift applied to the hash of a difference to use its upper bits.
     */
    private static final int HASH_SHIFT = 7;

    /**
     * Message of the exception of a size that cannot be compressed.
     */
    private static final String UNSUPPORTED_SIZE = "Unsupported size to compress: ";

    /**
     * Message of the exception of an invalid count.
     */
    private static final String INVALID_COUNT = "Invalid count: ";

    /**
     * Multiplier of the hash of a difference.
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B9;

    /**
     * Constructor. This class only has static methods.
     */
    private USDCCompression() {
    }

    /**
     * Gets the size in bytes of the compressed data of {@code inputSize} bytes, as written by
     * {@link #compress(byte[], int, int, OutputStream)}.
     *
     * @param inputSize size in bytes of the data to be compressed.
     * @return size in bytes of the compressed data, framing included.
     * @throws IllegalArgumentException if the size is negative or over {@link #MAX_INPUT_SIZE}.
     */
    static long compressedSize(final long inputSize) {
        return compressedSize(inputSize, MAX_CHUNK_SIZE);
    }

    /**
     * Gets the size in bytes of the compressed data of {@code inputSize} bytes with a custom maximum size of the
     * chunks (only smaller than the one of OpenUSD to test the framing of several chunks).
     *
     * @param inputSize size in bytes of the data to be compressed.
     * @param maxChunk  maximum size in bytes of a chunk.
     * @return size in bytes of the compressed data, framing included.
     * @throws IllegalArgumentException if the size is negative or over 127 chunks.
     */
    static long compressedSize(final long inputSize, final long maxChunk) {
        if (inputSize < 0 || inputSize > MAX_CHUNKS * maxChunk) {
            throw new IllegalArgumentException(UNSUPPORTED_SIZE + inputSize);
        }
        if (inputSize <= maxChunk) {
            return 1 + blockSize(inputSize);
        }
        final var chunks = chunkCount(inputSize, maxChunk);
        var size = 1L;
        for (var i = 0; i < chunks; i++) {
            size += INT_BYTES + blockSize(chunkLength(inputSize, i, maxChunk));
        }
        return size;
    }

    /**
     * Compresses bytes with the framing of {@code TfFastCompression} and blocks of literals.
     *
     * @param input  array containing the data.
     * @param offset position of the first byte.
     * @param length number of bytes.
     * @return compressed bytes.
     * @throws IllegalArgumentException if the range is not inside the array.
     */
    static byte[] compress(final byte[] input, final int offset, final int length) {
        final var size = compressedSize(length);
        final var out = new ByteArrayOutputStream((int) size);
        try {
            compress(input, offset, length, out);
        } catch (final IOException e) {
            // never happens: a ByteArrayOutputStream does not fail
            throw new IllegalStateException(e);
        }
        return out.toByteArray();
    }

    /**
     * Compresses bytes with the framing of {@code TfFastCompression} and blocks of literals, and writes them to a
     * stream. Exactly {@link #compressedSize(long)} bytes are written.
     *
     * @param input  array containing the data.
     * @param offset position of the first byte.
     * @param length number of bytes.
     * @param out    destination.
     * @throws IOException              if the stream fails.
     * @throws IllegalArgumentException if the range is not inside the array.
     */
    static void compress(final byte[] input, final int offset, final int length, final OutputStream out)
            throws IOException {
        compress(input, offset, length, out, MAX_CHUNK_SIZE);
    }

    /**
     * Compresses bytes like {@link #compress(byte[], int, int, OutputStream)} with a custom maximum size of the chunks
     * (only smaller than the one of OpenUSD to test the framing of several chunks).
     *
     * @param input    array containing the data.
     * @param offset   position of the first byte.
     * @param length   number of bytes.
     * @param out      destination.
     * @param maxChunk maximum size in bytes of a chunk.
     * @throws IOException              if the stream fails.
     * @throws IllegalArgumentException if the range is not inside the array or it needs over 127 chunks.
     */
    static void compress(final byte[] input, final int offset, final int length, final OutputStream out,
                         final long maxChunk) throws IOException {
        if (offset < 0 || length < 0 || offset > input.length - length) {
            throw new IllegalArgumentException("Range outside the array");
        }
        final var framed = new FramedOutput(out, length, maxChunk);
        framed.write(input, offset, length);
        framed.finish();
    }

    /**
     * Gets the size in bytes of the data written by {@link #compressIntegers(int[], int, OutputStream)}.
     *
     * @param values array containing the integers.
     * @param count  number of integers.
     * @return size in bytes, framing included.
     * @throws IllegalArgumentException if the count is not valid for the array.
     */
    static long compressedIntegersSize(final int[] values, final int count) {
        checkCount(values, count);
        final LongToIntFunction source = i -> values[(int) i];
        return compressedSize(encodedSize(source, count, mostCommon(values, count)));
    }

    /**
     * Encodes 32-bit integers as {@code Sdf_IntegerCompression} does and compresses them with
     * {@link #compress(byte[], int, int, OutputStream)} framing. Exactly {@link #compressedIntegersSize(int[], int)}
     * bytes are written. Values are written in one pass over the array and memory does not depend on their number
     * (except for the counter of differences, which only grows with the number of different ones).
     *
     * @param values array containing the integers.
     * @param count  number of integers.
     * @param out    destination.
     * @throws IOException              if the stream fails.
     * @throws IllegalArgumentException if the count is not valid for the array.
     */
    static void compressIntegers(final int[] values, final int count, final OutputStream out) throws IOException {
        checkCount(values, count);
        final LongToIntFunction source = i -> values[(int) i];
        encodeAndCompress(source, count, mostCommon(values, count), out);
    }

    /**
     * Gets the size in bytes of the data written by {@link #compressConstantIntegers(int, long, OutputStream)}.
     *
     * @param value value of every integer.
     * @param count number of integers.
     * @return size in bytes, framing included.
     * @throws IllegalArgumentException if the count is negative.
     */
    static long compressedConstantIntegersSize(final int value, final long count) {
        checkCount(count);
        return compressedSize(encodedSize(i -> value, count, constantMostCommon(value, count)));
    }

    /**
     * Encodes and compresses {@code count} equal 32-bit integers without building an array of them.
     * The result is identical to that of {@link #compressIntegers(int[], int, OutputStream)} of an array of
     * {@code count} copies of the value.
     *
     * @param value value of every integer.
     * @param count number of integers.
     * @param out   destination.
     * @throws IOException              if the stream fails.
     * @throws IllegalArgumentException if the count is negative.
     */
    static void compressConstantIntegers(final int value, final long count, final OutputStream out)
            throws IOException {
        checkCount(count);
        encodeAndCompress(i -> value, count, constantMostCommon(value, count), out);
    }

    /**
     * Gets the number of bytes of an LZ4 block made only of literals.
     *
     * @param literals number of literals.
     * @return size in bytes of the block.
     */
    private static long blockSize(final long literals) {
        return 1 + literalsLengthExtraBytes(literals) + literals;
    }

    /**
     * Gets the number of bytes that follow the token to write the length of the literals.
     *
     * @param literals number of literals.
     * @return number of extra bytes.
     */
    private static long literalsLengthExtraBytes(final long literals) {
        return literals >= TOKEN_LITERALS ? (literals - TOKEN_LITERALS) / LENGTH_CONTINUES + 1 : 0;
    }

    /**
     * Gets the number of chunks of the framing.
     *
     * @param inputSize size of the data.
     * @param maxChunk  maximum size of a chunk.
     * @return number of chunks (one even when the data is empty).
     */
    private static int chunkCount(final long inputSize, final long maxChunk) {
        if (inputSize <= maxChunk) {
            return 1;
        }
        return (int) ((inputSize + maxChunk - 1) / maxChunk);
    }

    /**
     * Gets the size of the data of a chunk.
     *
     * @param inputSize size of all the data.
     * @param chunk     index of the chunk.
     * @param maxChunk  maximum size of a chunk.
     * @return size of the data of the chunk.
     */
    private static long chunkLength(final long inputSize, final int chunk, final long maxChunk) {
        return Math.min(maxChunk, inputSize - chunk * maxChunk);
    }

    /**
     * Checks that a count is valid for an array.
     *
     * @param values array.
     * @param count  count.
     */
    private static void checkCount(final int[] values, final int count) {
        if (count < 0 || count > values.length) {
            throw new IllegalArgumentException(INVALID_COUNT + count);
        }
    }

    /**
     * Checks that a count is not negative.
     *
     * @param count count.
     */
    private static void checkCount(final long count) {
        if (count < 0) {
            throw new IllegalArgumentException(INVALID_COUNT + count);
        }
    }

    /**
     * Gets the code of a difference.
     *
     * @param diff   difference with the previous value.
     * @param common most common difference.
     * @return code.
     */
    private static int code(final int diff, final int common) {
        if (diff == common) {
            return CODE_COMMON;
        }
        if (diff >= Byte.MIN_VALUE && diff <= Byte.MAX_VALUE) {
            return CODE_SMALL;
        }
        if (diff >= Short.MIN_VALUE && diff <= Short.MAX_VALUE) {
            return CODE_MEDIUM;
        }
        return CODE_LARGE;
    }

    /**
     * Gets the most common difference of an array. In a tie, the largest one is taken, as OpenUSD does.
     *
     * @param values array.
     * @param count  number of integers.
     * @return most common difference (zero when empty).
     */
    private static int mostCommon(final int[] values, final int count) {
        final var counter = new DifferenceCounter();
        var prev = 0;
        for (var i = 0; i < count; i++) {
            counter.add(values[i] - prev);
            prev = values[i];
        }
        return counter.mostCommon();
    }

    /**
     * Gets the most common difference of {@code count} equal values, which are {@code value, 0, 0...}.
     *
     * @param value value.
     * @param count number of integers.
     * @return most common difference (zero when empty).
     */
    private static int constantMostCommon(final int value, final long count) {
        if (count == 0) {
            return 0;
        }
        if (count == 1) {
            return value;
        }
        if (count == 2) {
            return Math.max(value, 0);
        }
        return 0;
    }

    /**
     * Gets the size in bytes of the encoded integers (before compression).
     *
     * @param source values.
     * @param count  number of integers.
     * @param common most common difference.
     * @return size in bytes.
     */
    private static long encodedSize(final LongToIntFunction source, final long count, final int common) {
        if (count == 0) {
            return 0;
        }
        var size = INT_BYTES + codesBytes(count);
        var prev = 0;
        for (var i = 0L; i < count; i++) {
            final var cur = source.applyAsInt(i);
            size += valueBytes(code(cur - prev, common));
            prev = cur;
        }
        return size;
    }

    /**
     * Gets the number of bytes of the codes.
     *
     * @param count number of integers.
     * @return number of bytes.
     */
    private static long codesBytes(final long count) {
        return (count * CODE_BITS + BYTE_BITS - 1) / BYTE_BITS;
    }

    /**
     * Gets the number of bytes of the data of a code.
     *
     * @param code code.
     * @return number of bytes.
     */
    private static int valueBytes(final int code) {
        return switch (code) {
            case CODE_COMMON -> 0;
            case CODE_SMALL -> 1;
            case CODE_MEDIUM -> 2;
            default -> INT_BYTES;
        };
    }

    /**
     * Encodes integers and writes them framed and in blocks of literals.
     *
     * @param source values.
     * @param count  number of integers.
     * @param common most common difference.
     * @param out    destination.
     * @throws IOException if the stream fails.
     */
    private static void encodeAndCompress(final LongToIntFunction source, final long count, final int common,
                                          final OutputStream out) throws IOException {
        final var framed = new FramedOutput(out, encodedSize(source, count, common), MAX_CHUNK_SIZE);
        if (count > 0) {
            final var buffer = new byte[BUFFER_SIZE];
            writeIntLittleEndian(buffer, 0, common);
            var length = INT_BYTES;

            // codes
            var prev = 0;
            var codeByte = 0;
            for (var i = 0L; i < count; i++) {
                final var cur = source.applyAsInt(i);
                codeByte |= code(cur - prev, common) << (CODE_BITS * (int) (i % CODES_PER_BYTE));
                prev = cur;
                if (i % CODES_PER_BYTE == CODES_PER_BYTE - 1 || i == count - 1) {
                    buffer[length++] = (byte) codeByte;
                    codeByte = 0;
                    if (length > BUFFER_SIZE - INT_BYTES) {
                        framed.write(buffer, 0, length);
                        length = 0;
                    }
                }
            }

            // values that are not the common one
            prev = 0;
            for (var i = 0L; i < count; i++) {
                final var cur = source.applyAsInt(i);
                final var diff = cur - prev;
                prev = cur;
                switch (code(diff, common)) {
                    case CODE_COMMON -> {
                        // nothing to write
                    }
                    case CODE_SMALL -> buffer[length++] = (byte) diff;
                    case CODE_MEDIUM -> {
                        buffer[length++] = (byte) diff;
                        buffer[length++] = (byte) (diff >> BYTE_BITS);
                    }
                    default -> {
                        writeIntLittleEndian(buffer, length, diff);
                        length += INT_BYTES;
                    }
                }
                if (length > BUFFER_SIZE - INT_BYTES) {
                    framed.write(buffer, 0, length);
                    length = 0;
                }
            }
            framed.write(buffer, 0, length);
        }
        framed.finish();
    }

    /**
     * Writes an integer in little-endian order.
     *
     * @param buffer destination.
     * @param pos    position.
     * @param value  value.
     */
    private static void writeIntLittleEndian(final byte[] buffer, final int pos, final int value) {
        for (var i = 0; i < INT_BYTES; i++) {
            buffer[pos + i] = (byte) (value >> (i * BYTE_BITS));
        }
    }

    /**
     * Stream that frames the bytes written to it as {@code TfFastCompression} does, with each chunk as an LZ4 block
     * made only of literals. The total size must be known when it is created.
     */
    private static final class FramedOutput {

        /**
         * Destination.
         */
        private final OutputStream out;

        /**
         * Total size of the data.
         */
        private final long inputSize;

        /**
         * Maximum size of a chunk.
         */
        private final long maxChunk;

        /**
         * Number of chunks.
         */
        private final int chunks;

        /**
         * Index of the current chunk.
         */
        private int chunk;

        /**
         * Bytes missing in the current chunk.
         */
        private long remaining;

        /**
         * Constructor. Writes the first byte and the start of the first chunk.
         *
         * @param out       destination.
         * @param inputSize total size of the data to be written.
         * @param maxChunk  maximum size of a chunk.
         * @throws IOException if the stream fails.
         */
        FramedOutput(final OutputStream out, final long inputSize, final long maxChunk) throws IOException {
            if (inputSize < 0 || inputSize > MAX_CHUNKS * maxChunk) {
                throw new IllegalArgumentException(UNSUPPORTED_SIZE + inputSize);
            }
            this.out = out;
            this.inputSize = inputSize;
            this.maxChunk = maxChunk;
            this.chunks = chunkCount(inputSize, maxChunk);
            out.write(chunks == 1 ? 0 : chunks);
            startChunk();
        }

        /**
         * Writes bytes of the data.
         *
         * @param data   array.
         * @param offset position of the first byte.
         * @param length number of bytes.
         * @throws IOException           if the stream fails.
         * @throws IllegalStateException if more bytes than announced are written.
         */
        void write(final byte[] data, final int offset, final int length) throws IOException {
            var pos = offset;
            var left = length;
            while (left > 0) {
                if (remaining == 0) {
                    throw new IllegalStateException("More bytes than announced");
                }
                final var n = (int) Math.min(left, remaining);
                out.write(data, pos, n);
                pos += n;
                left -= n;
                remaining -= n;
                if (remaining == 0 && chunk < chunks) {
                    startChunk();
                }
            }
        }

        /**
         * Checks that all the announced bytes have been written.
         *
         * @throws IllegalStateException if some are missing.
         */
        void finish() {
            if (remaining != 0 || chunk < chunks) {
                throw new IllegalStateException("Fewer bytes than announced");
            }
        }

        /**
         * Writes what precedes the next chunk: its compressed size when there are several, and the token of
         * the block.
         *
         * @throws IOException if the stream fails.
         */
        private void startChunk() throws IOException {
            final var length = chunkLength(inputSize, chunk, maxChunk);
            if (chunks > 1) {
                final var size = (int) blockSize(length);
                for (var i = 0; i < INT_BYTES; i++) {
                    out.write(size >> (i * BYTE_BITS));
                }
            }
            if (length < TOKEN_LITERALS) {
                out.write((int) length << TOKEN_SHIFT);
            } else {
                out.write(TOKEN_LITERALS << TOKEN_SHIFT);
                var rest = length - TOKEN_LITERALS;
                while (rest >= LENGTH_CONTINUES) {
                    out.write(LENGTH_CONTINUES);
                    rest -= LENGTH_CONTINUES;
                }
                out.write((int) rest);
            }
            chunk++;
            remaining = length;
        }
    }

    /**
     * Counts how many times each difference appears, in a hash table with open addressing, to find the most common one
     * without boxing.
     */
    private static final class DifferenceCounter {

        /**
         * Differences of the occupied slots.
         */
        private int[] keys = new int[INITIAL_CAPACITY];

        /**
         * Occurrences of the difference of each slot (zero is a free slot).
         */
        private int[] counts = new int[INITIAL_CAPACITY];

        /**
         * Number of occupied slots.
         */
        private int used;

        /**
         * Counts one occurrence.
         *
         * @param key difference.
         */
        void add(final int key) {
            var slot = slotOf(keys.length, key);
            while (counts[slot] != 0 && keys[slot] != key) {
                slot = (slot + 1) & (keys.length - 1);
            }
            if (counts[slot] == 0) {
                keys[slot] = key;
                used++;
            }
            counts[slot]++;
            if (used * 2 > keys.length) {
                grow();
            }
        }

        /**
         * Gets the difference with most occurrences; the largest one in a tie.
         *
         * @return the most common difference, zero if there are none.
         */
        int mostCommon() {
            var best = 0;
            var bestCount = 0;
            for (var i = 0; i < keys.length; i++) {
                if (counts[i] > bestCount || (counts[i] == bestCount && counts[i] != 0 && keys[i] > best)) {
                    best = keys[i];
                    bestCount = counts[i];
                }
            }
            return best;
        }

        /**
         * Doubles the table.
         */
        private void grow() {
            final var oldKeys = keys;
            final var oldCounts = counts;
            keys = new int[oldKeys.length * 2];
            counts = new int[oldKeys.length * 2];
            for (var i = 0; i < oldKeys.length; i++) {
                if (oldCounts[i] != 0) {
                    var slot = slotOf(keys.length, oldKeys[i]);
                    while (counts[slot] != 0) {
                        slot = (slot + 1) & (keys.length - 1);
                    }
                    keys[slot] = oldKeys[i];
                    counts[slot] = oldCounts[i];
                }
            }
        }

        /**
         * Gets the first slot to try for a key.
         *
         * @param capacity capacity of the table, a power of two.
         * @param key      key.
         * @return slot.
         */
        private static int slotOf(final int capacity, final int key) {
            return (key * HASH_MULTIPLIER >>> HASH_SHIFT) & (capacity - 1);
        }
    }
}
