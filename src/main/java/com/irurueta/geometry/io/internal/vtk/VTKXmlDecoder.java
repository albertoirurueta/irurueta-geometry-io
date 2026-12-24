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
package com.irurueta.geometry.io.internal.vtk;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

/**
 * Streaming decoder of the binary data of one {@code DataArray} of a VTK XML file. It is a push parser: the bytes
 * (raw) or the characters (base64) are given in pieces of any size, as they are read, and the values are delivered
 * to a {@link Sink} as soon as they are available. Uncompressed data is a header with the number of bytes followed
 * by the data; compressed data (zlib, with {@link Inflater}) is a header with the number of blocks, the size of
 * the blocks, the size of a partial last block and the compressed size of each block, followed by the blocks. Headers
 * are 4 bytes ({@code UInt32}) or 8 bytes ({@code UInt64}). Base64 text may contain the padding of several
 * independently encoded parts (the header of compressed data is encoded on its own).
 * <p>
 * Memory never depends on the size of the array: uncompressed data is not buffered, and a compressed block is kept
 * only while it is decoded. A size declared by a header never allocates memory by itself: buffers grow with the
 * data that really arrives, and a block cannot be larger than {@link #MAX_BLOCK_BYTES}.
 */
final class VTKXmlDecoder {

    /**
     * Shift that gives the maximum number of blocks and their maximum size.
     */
    static final int BLOCK_SHIFT = 26;

    /**
     * Maximum size in bytes of a block (compressed or not) declared by a header.
     */
    static final int MAX_BLOCK_BYTES = 1 << BLOCK_SHIFT;

    /**
     * Maximum number of blocks declared by a header.
     */
    static final int MAX_BLOCKS = 1 << BLOCK_SHIFT;

    /**
     * Name of the only compressor supported.
     */
    static final String ZLIB_COMPRESSOR = "vtkZLibDataCompressor";

    /**
     * Start of the messages about the size of a block.
     */
    private static final String A_BLOCK_OF = "a compressed block of ";

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Mask of an unsigned short.
     */
    private static final int SHORT_MASK = 0xffff;

    /**
     * Mask of an unsigned integer.
     */
    private static final long INT_MASK = 0xffffffffL;

    /**
     * Number of bytes of an UInt32 header value.
     */
    private static final int SHORT_HEADER = 4;

    /**
     * Number of bytes of an UInt64 header value.
     */
    private static final int LONG_HEADER = 8;

    /**
     * Size of the buffer of decoded base64 bytes.
     */
    private static final int BASE64_BUFFER = 3072;

    /**
     * Initial size of the buffers of blocks.
     */
    private static final int INITIAL_BUFFER = 8192;

    /**
     * Initial size of the array of compressed sizes.
     */
    private static final int INITIAL_SIZES = 1024;

    /**
     * Value of the table of Base64 of the characters that are not valid.
     */
    private static final int INVALID = -1;

    /**
     * Value of the table of Base64 of white space.
     */
    private static final int SPACE = -2;

    /**
     * Value of the table of Base64 of the padding.
     */
    private static final int PADDING = -3;

    /**
     * Number of bits of each Base64 character.
     */
    private static final int BASE64_BITS = 6;

    /**
     * Number of characters of a Base64 group.
     */
    private static final int BASE64_GROUP = 4;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of characters of a group with two bytes.
     */
    private static final int THREE_CHARS = 3;

    /**
     * Number of characters of a group with one byte.
     */
    private static final int TWO_CHARS = 2;

    /**
     * Shift that gives the byte of a group of 2 base64 characters.
     */
    private static final int TWO_CHARS_SHIFT = 4;

    /**
     * Shift that gives the first byte of a group of 3 base64 characters.
     */
    private static final int THREE_CHARS_HIGH_SHIFT = 10;

    /**
     * Shift that gives the second byte of a group of 3 base64 characters.
     */
    private static final int THREE_CHARS_LOW_SHIFT = 2;

    /**
     * Size of the table of Base64.
     */
    private static final int TABLE_SIZE = 128;

    /**
     * Number of letters of the alphabet.
     */
    private static final int LETTERS = 26;

    /**
     * Value of the first lower case letter in Base64.
     */
    private static final int LOWER_START = 26;

    /**
     * Value of the first digit in Base64.
     */
    private static final int DIGIT_START = 52;

    /**
     * Value of {@code +} in Base64.
     */
    private static final int PLUS_VALUE = 62;

    /**
     * Value of {@code /} in Base64.
     */
    private static final int SLASH_VALUE = 63;

    /**
     * Number of digits.
     */
    private static final int DIGITS = 10;

    /**
     * Table of values of the Base64 characters.
     */
    private static final int[] BASE64 = createBase64();

    /**
     * Receiver of the decoded values.
     */
    private final Sink sink;

    /**
     * Type of the values.
     */
    private final Type type;

    /**
     * True if the header values are 8 bytes.
     */
    private final boolean longHeader;

    /**
     * View of arrays of bytes as shorts with the byte order of the file.
     */
    private final VarHandle shorts;

    /**
     * View of arrays of bytes as integers with the byte order of the file.
     */
    private final VarHandle ints;

    /**
     * View of arrays of bytes as longs with the byte order of the file.
     */
    private final VarHandle longs;

    /**
     * Bytes of the header value that is being collected.
     */
    private final byte[] field = new byte[LONG_HEADER];

    /**
     * Bytes of an element split between two pieces.
     */
    private final byte[] partial = new byte[LONG_HEADER];

    /**
     * Decoded bytes of base64 text waiting to be consumed.
     */
    private final byte[] decoded = new byte[BASE64_BUFFER];

    /**
     * Inflater of the blocks, created when needed.
     */
    private Inflater inflater;

    /**
     * State of the decoding.
     */
    private State state;

    /**
     * Number of bytes of {@link #field} that are filled.
     */
    private int fieldLength;

    /**
     * Number of bytes of {@link #partial} that are filled.
     */
    private int partialLength;

    /**
     * Number of bytes of data that are still expected (uncompressed data).
     */
    private long remaining;

    /**
     * Number of blocks.
     */
    private int blocks;

    /**
     * Size of a block.
     */
    private int blockSize;

    /**
     * Size of the last block when it is partial, or 0.
     */
    private int lastSize;

    /**
     * Compressed sizes of the blocks, filled as the header arrives.
     */
    private long[] sizes;

    /**
     * Number of compressed sizes read.
     */
    private int sizeCount;

    /**
     * Index of the block being read.
     */
    private int blockIndex;

    /**
     * Compressed bytes of the block being read.
     */
    private byte[] compressedBuffer;

    /**
     * Number of compressed bytes of the block that were read.
     */
    private int compressedLength;

    /**
     * Uncompressed bytes of the last block.
     */
    private byte[] blockBuffer;

    /**
     * Number of values given to the sink.
     */
    private long valueCount;

    /**
     * Number of pending base64 characters.
     */
    private int pendingChars;

    /**
     * Bits of the pending base64 characters.
     */
    private int pendingBits;

    /**
     * Number of bytes of {@link #decoded} that are filled.
     */
    private int decodedLength;

    /**
     * Number of decoded bytes that makes {@link #decoded} be consumed.
     */
    private int flushThreshold = SHORT_HEADER;

    /**
     * Constructor.
     *
     * @param sink       receiver of the values.
     * @param type       type of the values.
     * @param byteOrder  byte order of the binary data.
     * @param longHeader true if headers have 8 bytes ({@code UInt64}), false if they have 4.
     * @param compressed true if the data is compressed with zlib (header of blocks), false if it is not.
     */
    VTKXmlDecoder(final Sink sink, final Type type, final ByteOrder byteOrder, final boolean longHeader,
                  final boolean compressed) {
        this.sink = sink;
        this.type = type;
        this.longHeader = longHeader;
        this.shorts = MethodHandles.byteArrayViewVarHandle(short[].class, byteOrder);
        this.ints = MethodHandles.byteArrayViewVarHandle(int[].class, byteOrder);
        this.longs = MethodHandles.byteArrayViewVarHandle(long[].class, byteOrder);
        this.state = compressed ? State.NUM_BLOCKS : State.TOTAL_SIZE;
        this.flushThreshold = longHeader ? LONG_HEADER : SHORT_HEADER;
    }

    /**
     * Indicates whether all the data of the array was received.
     *
     * @return true if more bytes are not needed.
     */
    boolean isDone() {
        return state == State.DONE;
    }

    /**
     * Gets the number of values delivered to the sink.
     *
     * @return number of values.
     */
    long getValueCount() {
        return valueCount;
    }

    /**
     * Consumes bytes of raw binary data.
     *
     * @param bytes  array containing the bytes.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the data is corrupted.
     */
    void acceptRaw(final byte[] bytes, final int offset, final int length) throws IOException, GeometryDataException {
        feed(bytes, offset, length);
    }

    /**
     * Consumes characters of base64 text. White space is ignored.
     *
     * @param chars  array containing the characters.
     * @param offset index of the first character.
     * @param length number of characters.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the text is not valid base64 or the data is corrupted.
     */
    void acceptBase64(final char[] chars, final int offset, final int length)
            throws IOException, GeometryDataException {
        final var end = offset + length;
        for (var i = offset; i < end && state != State.DONE; i++) {
            pushChar(chars[i]);
        }
        flushDecoded();
    }

    /**
     * Consumes bytes of base64 text (ASCII). White space is ignored.
     *
     * @param bytes  array containing the bytes.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the text is not valid base64 or the data is corrupted.
     */
    void acceptBase64(final byte[] bytes, final int offset, final int length)
            throws IOException, GeometryDataException {
        final var end = offset + length;
        for (var i = offset; i < end && state != State.DONE; i++) {
            pushChar(bytes[i] & BYTE_MASK);
        }
        flushDecoded();
    }

    /**
     * Finishes the array: checks that all the data was received and ends the sink.
     *
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the data is incomplete.
     */
    void end() throws IOException, GeometryDataException {
        try {
            if (state != State.DONE) {
                flushBase64Tail();
                flushDecoded();
            }
            if (state != State.DONE) {
                throw new GeometryDataException("the binary data of an array is truncated");
            }
            if (partialLength != 0) {
                throw new GeometryDataException("the binary data of an array ends inside a value");
            }
        } finally {
            if (inflater != null) {
                inflater.end();
                inflater = null;
            }
        }
        sink.end();
    }

    /**
     * Pushes one character of base64 text.
     *
     * @param c character.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the character is not valid.
     */
    private void pushChar(final int c) throws IOException, GeometryDataException {
        final var v = c < TABLE_SIZE ? BASE64[c] : INVALID;
        if (v >= 0) {
            pendingBits = (pendingBits << BASE64_BITS) | v;
            pendingChars++;
            if (pendingChars == BASE64_GROUP) {
                pushByte(pendingBits >> (2 * BYTE_BITS));
                pushByte(pendingBits >> BYTE_BITS);
                pushByte(pendingBits);
                pendingChars = 0;
                pendingBits = 0;
            }
        } else if (v == PADDING) {
            flushBase64Tail();
        } else if (v == INVALID) {
            throw new GeometryDataException("invalid character in base64 data");
        }
    }

    /**
     * Writes the bytes of an incomplete group of base64 (the group before a padding character, or at the end).
     *
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the group is not valid.
     */
    private void flushBase64Tail() throws IOException, GeometryDataException {
        if (pendingChars == 1) {
            throw new GeometryDataException("invalid length of base64 data");
        }
        if (pendingChars == TWO_CHARS) {
            pushByte(pendingBits >> TWO_CHARS_SHIFT);
        } else if (pendingChars == THREE_CHARS) {
            pushByte(pendingBits >> THREE_CHARS_HIGH_SHIFT);
            pushByte(pendingBits >> THREE_CHARS_LOW_SHIFT);
        }
        pendingChars = 0;
        pendingBits = 0;
    }

    /**
     * Buffers a decoded byte of base64 text.
     *
     * @param value byte (only the low 8 bits are used).
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the data is corrupted.
     */
    private void pushByte(final int value) throws IOException, GeometryDataException {
        decoded[decodedLength++] = (byte) value;
        if (decodedLength >= flushThreshold) {
            flushDecoded();
        }
    }

    /**
     * Consumes the decoded bytes of base64 text.
     *
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the data is corrupted.
     */
    private void flushDecoded() throws IOException, GeometryDataException {
        final var n = decodedLength;
        decodedLength = 0;
        if (n > 0) {
            feed(decoded, 0, n);
        }
        flushThreshold = (int) Math.max(1, Math.min(decoded.length, bytesWanted()));
    }

    /**
     * Gets the number of bytes that the state machine can consume before it changes its state or ends. Base64 text
     * is decoded in blocks of at most that size, so that the characters that follow the data of an array are not
     * decoded as if they belonged to it.
     *
     * @return number of bytes wanted.
     */
    private long bytesWanted() {
        return switch (state) {
            case DATA -> remaining;
            case BLOCK -> sizes[blockIndex] - compressedLength;
            case DONE -> 0;
            default -> (longHeader ? LONG_HEADER : SHORT_HEADER) - fieldLength;
        };
    }

    /**
     * Runs the state machine over a piece of bytes. Bytes after the end of the data are ignored.
     *
     * @param bytes  array containing the bytes.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the data is corrupted.
     */
    private void feed(final byte[] bytes, final int offset, final int length)
            throws IOException, GeometryDataException {
        var p = offset;
        final var end = offset + length;
        while (p < end && state != State.DONE) {
            switch (state) {
                case DATA -> {
                    final var n = (int) Math.min(remaining, end - p);
                    accept(bytes, p, n);
                    p += n;
                    remaining -= n;
                    if (remaining == 0) {
                        state = State.DONE;
                    }
                }
                case BLOCK -> p = collectBlock(bytes, p, end);
                default -> p = collectHeader(bytes, p, end);
            }
        }
    }

    /**
     * Collects the bytes of a header value and handles it when complete.
     *
     * @param bytes array containing the bytes.
     * @param start index of the first byte.
     * @param end   index after the last byte.
     * @return index of the first byte not consumed.
     * @throws GeometryDataException if the value is not valid.
     */
    private int collectHeader(final byte[] bytes, final int start, final int end) throws GeometryDataException {
        final var size = longHeader ? LONG_HEADER : SHORT_HEADER;
        final var n = Math.min(size - fieldLength, end - start);
        System.arraycopy(bytes, start, field, fieldLength, n);
        fieldLength += n;
        if (fieldLength == size) {
            fieldLength = 0;
            final var value = longHeader ? (long) longs.get(field, 0) : (int) ints.get(field, 0) & INT_MASK;
            if (value < 0) {
                throw new GeometryDataException("a header value of binary data is too large");
            }
            onHeaderValue(value);
        }
        return start + n;
    }

    /**
     * Handles a complete value of the header.
     *
     * @param value value (not negative).
     * @throws GeometryDataException if the value is not valid.
     */
    private void onHeaderValue(final long value) throws GeometryDataException {
        switch (state) {
            case TOTAL_SIZE -> {
                if (value % type.size != 0) {
                    throw new GeometryDataException("the size of binary data is not a multiple of the size of its type "
                            + type.vtkName);
                }
                remaining = value;
                state = value == 0 ? State.DONE : State.DATA;
            }
            case NUM_BLOCKS -> {
                if (value > MAX_BLOCKS) {
                    throw new GeometryDataException("too many compressed blocks: " + value);
                }
                blocks = (int) value;
                state = State.BLOCK_SIZE;
            }
            case BLOCK_SIZE -> {
                if (value > MAX_BLOCK_BYTES) {
                    throw new GeometryDataException(A_BLOCK_OF + value + " bytes exceeds the limit of "
                            + MAX_BLOCK_BYTES);
                }
                blockSize = (int) value;
                state = State.LAST_SIZE;
            }
            case LAST_SIZE -> {
                if (value > blockSize || (blocks > 0 && blockSize == 0)) {
                    throw new GeometryDataException("invalid size of the blocks of compressed data");
                }
                lastSize = (int) value;
                if (blocks == 0) {
                    state = State.DONE;
                } else {
                    sizes = new long[Math.min(blocks, INITIAL_SIZES)];
                    state = State.COMPRESSED_SIZE;
                }
            }
            default -> onCompressedSize(value);
        }
    }

    /**
     * Handles the compressed size of a block.
     *
     * @param value compressed size.
     * @throws GeometryDataException if the size exceeds the limit.
     */
    private void onCompressedSize(final long value) throws GeometryDataException {
        if (value > 2L * MAX_BLOCK_BYTES) {
            throw new GeometryDataException(A_BLOCK_OF + value + " bytes exceeds the limit");
        }
        if (sizeCount == sizes.length) {
            sizes = Arrays.copyOf(sizes, (int) Math.min(blocks, 2L * sizes.length));
        }
        sizes[sizeCount++] = value;
        if (sizeCount == blocks) {
            state = State.BLOCK;
            blockIndex = 0;
            compressedLength = 0;
        }
    }

    /**
     * Collects the bytes of a compressed block and inflates it when complete.
     *
     * @param bytes array containing the bytes.
     * @param start index of the first byte.
     * @param end   index after the last byte.
     * @return index of the first byte not consumed.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the block is corrupted.
     */
    private int collectBlock(final byte[] bytes, final int start, final int end) throws IOException,
            GeometryDataException {
        final var need = (int) sizes[blockIndex];
        final var n = Math.min(need - compressedLength, end - start);
        if (n > 0) {
            compressedBuffer = ensure(compressedBuffer, compressedLength + n, need);
            System.arraycopy(bytes, start, compressedBuffer, compressedLength, n);
            compressedLength += n;
        }
        if (compressedLength == need) {
            inflateBlock(need);
            compressedLength = 0;
            blockIndex++;
            if (blockIndex == blocks) {
                state = State.DONE;
            }
        }
        return start + n;
    }

    /**
     * Inflates the current block and gives its values to the sink.
     *
     * @param compressedSize number of compressed bytes.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the block is corrupted or has an unexpected size.
     */
    private void inflateBlock(final int compressedSize) throws IOException, GeometryDataException {
        final var expected = blockIndex == blocks - 1 && lastSize > 0 ? lastSize : blockSize;
        if (inflater == null) {
            inflater = new Inflater();
        }
        inflater.reset();
        inflater.setInput(compressedBuffer == null ? new byte[0] : compressedBuffer, 0, compressedSize);
        var total = 0;
        try {
            while (true) {
                if (blockBuffer == null || total == blockBuffer.length) {
                    blockBuffer = ensure(blockBuffer, total + 1, expected + 1);
                }
                final var n = inflater.inflate(blockBuffer, total, blockBuffer.length - total);
                total += n;
                if (total > expected) {
                    throw new GeometryDataException("a compressed block is larger than declared");
                }
                if (inflater.finished()) {
                    break;
                }
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) {
                    throw new GeometryDataException("a compressed block is truncated or corrupted");
                }
            }
        } catch (final DataFormatException e) {
            throw new GeometryDataException("a compressed block is corrupted", e);
        }
        if (total != expected) {
            throw new GeometryDataException("a compressed block has " + total + " bytes instead of " + expected);
        }
        accept(blockBuffer, 0, total);
    }

    /**
     * Gives bytes of data to the sink as values of the type of the array.
     *
     * @param bytes  array containing the bytes.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the sink rejects a value.
     */
    private void accept(final byte[] bytes, final int offset, final int length) throws IOException,
            GeometryDataException {
        final var size = type.size;
        var p = offset;
        final var end = offset + length;
        if (partialLength > 0) {
            final var n = Math.min(size - partialLength, end - p);
            System.arraycopy(bytes, p, partial, partialLength, n);
            partialLength += n;
            p += n;
            if (partialLength < size) {
                return;
            }
            partialLength = 0;
            deliver(partial, 0);
        }
        while (p + size <= end) {
            deliver(bytes, p);
            p += size;
        }
        if (p < end) {
            partialLength = end - p;
            System.arraycopy(bytes, p, partial, 0, partialLength);
        }
    }

    /**
     * Converts one element and gives it to the sink.
     *
     * @param bytes array containing the element.
     * @param index index of its first byte.
     * @throws IOException           if the sink fails with an I/O error.
     * @throws GeometryDataException if the sink rejects the value.
     */
    private void deliver(final byte[] bytes, final int index) throws IOException, GeometryDataException {
        final double value = switch (type) {
            case INT8 -> bytes[index];
            case UINT8 -> bytes[index] & BYTE_MASK;
            case INT16 -> (short) shorts.get(bytes, index);
            case UINT16 -> (short) shorts.get(bytes, index) & SHORT_MASK;
            case INT32 -> (int) ints.get(bytes, index);
            case UINT32 -> (int) ints.get(bytes, index) & INT_MASK;
            case INT64 -> (long) longs.get(bytes, index);
            case UINT64 -> unsigned((long) longs.get(bytes, index));
            case FLOAT32 -> Float.intBitsToFloat((int) ints.get(bytes, index));
            case FLOAT64 -> Double.longBitsToDouble((long) longs.get(bytes, index));
        };
        valueCount++;
        sink.value(value);
    }

    /**
     * Converts an unsigned 64-bit integer to a double.
     *
     * @param v bits of the integer.
     * @return value.
     */
    private static double unsigned(final long v) {
        return v >= 0 ? v : ((v >>> 1) | (v & 1)) * 2.0;
    }

    /**
     * Makes sure that an array has room for some bytes, growing it with the data that arrives instead of with the
     * declared size.
     *
     * @param array    array, or null.
     * @param needed   number of bytes needed.
     * @param maxBytes maximum size that the array will need (at least {@code needed}).
     * @return the array or a copy of it that is larger.
     */
    private static byte[] ensure(final byte[] array, final int needed, final int maxBytes) {
        if (array != null && array.length >= needed) {
            return array;
        }
        final var current = array == null ? 0 : array.length;
        final var grown = (int) Math.min(maxBytes, Math.max((long) needed, Math.max(INITIAL_BUFFER, 2L * current)));
        return array == null ? new byte[grown] : Arrays.copyOf(array, grown);
    }

    /**
     * Creates the table of values of the Base64 characters.
     *
     * @return table.
     */
    private static int[] createBase64() {
        final var table = new int[TABLE_SIZE];
        Arrays.fill(table, INVALID);
        for (var i = 0; i < LETTERS; i++) {
            table['A' + i] = i;
            table['a' + i] = LOWER_START + i;
        }
        for (var i = 0; i < DIGITS; i++) {
            table['0' + i] = DIGIT_START + i;
        }
        table['+'] = PLUS_VALUE;
        table['/'] = SLASH_VALUE;
        table['='] = PADDING;
        table[' '] = SPACE;
        table['\n'] = SPACE;
        table['\r'] = SPACE;
        table['\t'] = SPACE;
        return table;
    }

    /**
     * Receiver of the values of an array.
     */
    interface Sink {

        /**
         * Receives a value.
         *
         * @param value value (integers are converted exactly up to 53 bits).
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the value is not acceptable.
         */
        void value(double value) throws IOException, GeometryDataException;

        /**
         * Called when all the values were received.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the array is not acceptable.
         */
        void end() throws IOException, GeometryDataException;
    }

    /**
     * Numeric types of the arrays.
     */
    enum Type {
        /**
         * Signed 8-bit integer.
         */
        INT8("Int8", 1),
        /**
         * Unsigned 8-bit integer.
         */
        UINT8("UInt8", 1),
        /**
         * Signed 16-bit integer.
         */
        INT16("Int16", 2),
        /**
         * Unsigned 16-bit integer.
         */
        UINT16("UInt16", 2),
        /**
         * Signed 32-bit integer.
         */
        INT32("Int32", 4),
        /**
         * Unsigned 32-bit integer.
         */
        UINT32("UInt32", 4),
        /**
         * Signed 64-bit integer.
         */
        INT64("Int64", 8),
        /**
         * Unsigned 64-bit integer.
         */
        UINT64("UInt64", 8),
        /**
         * 32-bit float.
         */
        FLOAT32("Float32", 4),
        /**
         * 64-bit float.
         */
        FLOAT64("Float64", 8);

        /**
         * Name of the type in the files.
         */
        private final String vtkName;

        /**
         * Size in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param vtkName name in the files.
         * @param size    size in bytes.
         */
        Type(final String vtkName, final int size) {
            this.vtkName = vtkName;
            this.size = size;
        }

        /**
         * Finds a type by its name in the files.
         *
         * @param name name, such as {@code Float32}.
         * @return the type, or null if it is not supported.
         */
        static Type of(final String name) {
            for (final var t : values()) {
                if (t.vtkName.equals(name)) {
                    return t;
                }
            }
            return null;
        }
    }

    /**
     * States of the decoding.
     */
    private enum State {
        /**
         * Total size of uncompressed data.
         */
        TOTAL_SIZE,
        /**
         * Number of compressed blocks.
         */
        NUM_BLOCKS,
        /**
         * Size of the blocks.
         */
        BLOCK_SIZE,
        /**
         * Size of the last block, when partial.
         */
        LAST_SIZE,
        /**
         * Compressed size of each block.
         */
        COMPRESSED_SIZE,
        /**
         * Uncompressed data.
         */
        DATA,
        /**
         * Compressed blocks.
         */
        BLOCK,
        /**
         * All the data was received.
         */
        DONE
    }
}
