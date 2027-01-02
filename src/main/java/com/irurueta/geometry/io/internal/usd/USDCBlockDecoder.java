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
import java.util.Objects;

/**
 * Streaming decoder of data compressed as {@code TfFastCompression} of OpenUSD does: a first byte with the number of
 * chunks ({@code 0} when the data fits in one), then the LZ4 blocks, each one preceded by its compressed size as a
 * little-endian {@code int} when there is at least one chunk. It is the reverse of {@link USDCCompression}, and also
 * reads the matches of LZ4 that OpenUSD writes.
 * <p>
 * Neither the compressed data nor the decompressed data are kept in the heap: a match refers at most to the previous
 * 65535 bytes, so only a window of 64 KB (smaller when the data is smaller) is kept, whatever the size of the blocks.
 * A local implementation is needed because no irurueta library decompresses LZ4, and a library of LZ4 would be a new
 * dependency that also decompresses a whole block into one buffer.
 * <p>
 * A decoder is not safe for use by several threads. After a failure it cannot be used any more.
 */
final class USDCBlockDecoder {

    /**
     * Maximum size of the window, which is larger than the farthest match of LZ4.
     */
    private static final int MAX_WINDOW_SIZE = 65536;

    /**
     * Minimum size of the window.
     */
    private static final int MIN_WINDOW_SIZE = 64;

    /**
     * Shift of the literals count in the token of an LZ4 sequence.
     */
    private static final int TOKEN_SHIFT = 4;

    /**
     * Largest value of a length in the token of a sequence, which means that extra bytes follow.
     */
    private static final int NIBBLE_MAX = 15;

    /**
     * Value of an extra byte of a length that means that the length continues.
     */
    private static final int LENGTH_CONTINUES = 255;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Length of the shortest match of LZ4.
     */
    private static final int MIN_MATCH = 4;

    /**
     * Text of a message that precedes a position.
     */
    private static final String AT_POSITION = " at position ";

    /**
     * Cursor over the compressed data, whose range ends where the compressed data ends.
     */
    private final USDCInput.Cursor cursor;

    /**
     * Largest number of bytes that the data can decompress to.
     */
    private final long maxSize;

    /**
     * Last decompressed bytes, as a ring whose size is a power of two.
     */
    private final byte[] window;

    /**
     * Number of chunks that have not been started, or a negative value before reading their number.
     */
    private int pendingChunks = -1;

    /**
     * Position of the cursor after the current block.
     */
    private long blockEnd;

    /**
     * Number of bytes that had been decompressed when the current block started.
     */
    private long blockStart;

    /**
     * Number of bytes that have been decompressed.
     */
    private long produced;

    /**
     * Literals of the current sequence that have not been decompressed.
     */
    private long literalsLeft;

    /**
     * Bytes of the current match that have not been decompressed.
     */
    private long matchLeft;

    /**
     * Distance of the current match.
     */
    private int distance;

    /**
     * Length of the match in the token of the current sequence, or a negative value if its match has been read.
     */
    private int matchNibble = -1;

    /**
     * Constructor.
     *
     * @param cursor  cursor over the compressed data, positioned at its first byte. The end of its range is the end
     *                of the compressed data. It must not be used by others while this decoder is used.
     * @param maxSize largest number of bytes that the data can decompress to.
     * @throws GeometryDataException if the size is negative.
     */
    USDCBlockDecoder(final USDCInput.Cursor cursor, final long maxSize) throws GeometryDataException {
        Objects.requireNonNull(cursor);
        if (maxSize < 0) {
            throw new GeometryDataException("Invalid size of the data of a USDC layer: " + maxSize);
        }
        this.cursor = cursor;
        this.maxSize = maxSize;
        var size = MIN_WINDOW_SIZE;
        while (size < MAX_WINDOW_SIZE && size < maxSize) {
            size <<= 1;
        }
        window = new byte[size];
    }

    /**
     * Decompresses the next bytes.
     *
     * @param bytes  array where the bytes are stored.
     * @param offset index of the array where the first byte is stored.
     * @param count  number of bytes to be decompressed.
     * @return number of decompressed bytes, which is smaller than the count only when the data ends.
     * @throws IOException               if the file cannot be read.
     * @throws GeometryDataException     if the compressed data is not valid.
     * @throws IndexOutOfBoundsException if the range is not inside the array.
     */
    int read(final byte[] bytes, final int offset, final int count) throws IOException, GeometryDataException {
        Objects.checkFromIndexSize(offset, count, bytes.length);
        return (int) transfer(bytes, offset, count);
    }

    /**
     * Decompresses the next byte.
     *
     * @return the signed byte.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the compressed data is not valid or has no more bytes.
     */
    byte readByte() throws IOException, GeometryDataException {
        if (!advance()) {
            throw endOfData();
        }
        final var index = (int) produced & (window.length - 1);
        if (literalsLeft > 0) {
            window[index] = cursor.readByte();
            literalsLeft--;
        } else {
            window[index] = window[(int) (produced - distance) & (window.length - 1)];
            matchLeft--;
        }
        produced++;
        return window[index];
    }

    /**
     * Decompresses and discards the next bytes.
     *
     * @param count number of bytes.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the count is negative, the compressed data is not valid or it has fewer bytes.
     */
    void skip(final long count) throws IOException, GeometryDataException {
        if (count < 0) {
            throw new GeometryDataException("Invalid number of bytes to skip of a USDC layer: " + count);
        }
        if (transfer(null, 0, count) < count) {
            throw endOfData();
        }
    }

    /**
     * Tells whether all the data has been decompressed, reading the rest of the framing to check it.
     *
     * @return true if there are no more bytes.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the compressed data is not valid.
     */
    boolean isAtEnd() throws IOException, GeometryDataException {
        return !advance();
    }

    /**
     * Decompresses bytes.
     *
     * @param bytes  array where the bytes are stored, or {@code null} to discard them.
     * @param offset index of the array where the first byte is stored.
     * @param count  number of bytes.
     * @return number of decompressed bytes, which is smaller than the count only when the data ends.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the compressed data is not valid.
     */
    private long transfer(final byte[] bytes, final int offset, final long count)
            throws IOException, GeometryDataException {
        var done = 0L;
        while (done < count && advance()) {
            final var index = (int) produced & (window.length - 1);
            final int size;
            if (literalsLeft > 0) {
                size = (int) Math.min(Math.min(literalsLeft, count - done), window.length - index);
                cursor.readFully(window, index, size);
                literalsLeft -= size;
            } else {
                final var source = (int) (produced - distance) & (window.length - 1);
                size = (int) Math.min(Math.min(matchLeft, count - done),
                        window.length - Math.max(index, source));
                copyMatch(source, index, size);
                matchLeft -= size;
            }
            if (bytes != null) {
                System.arraycopy(window, index, bytes, offset + (int) done, size);
            }
            produced += size;
            done += size;
        }
        return done;
    }

    /**
     * Copies bytes of a match inside the window, as if they were copied one by one.
     *
     * @param source index of the first byte to be copied.
     * @param target index where it is copied.
     * @param size   number of bytes, which do not go beyond the end of the window from either index.
     */
    private void copyMatch(final int source, final int target, final int size) {
        if (source > target) {
            // the source is ahead in the ring: each byte is read before it is overwritten
            System.arraycopy(window, source, window, target, size);
            return;
        }
        // when the match overlaps its own output, the bytes repeat, and the repeated part doubles on each copy
        var copied = 0;
        var span = distance;
        while (copied < size) {
            final var length = Math.min(span, size - copied);
            System.arraycopy(window, source, window, target + copied, length);
            copied += length;
            span += length;
        }
    }

    /**
     * Reads the compressed data until there are bytes to be decompressed.
     *
     * @return false if the data has ended.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the compressed data is not valid.
     */
    private boolean advance() throws IOException, GeometryDataException {
        while (literalsLeft == 0 && matchLeft == 0) {
            if (cursor.position() < blockEnd) {
                if (matchNibble < 0) {
                    readLiterals();
                } else {
                    readMatch();
                }
            } else if (!nextBlock()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Starts the next block.
     *
     * @return false if there are no more blocks.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the framing is not valid.
     */
    private boolean nextBlock() throws IOException, GeometryDataException {
        // the last sequence of a block has no match
        matchNibble = -1;
        if (pendingChunks < 0) {
            final var chunks = cursor.readByte();
            if (chunks < 0) {
                throw new GeometryDataException("Invalid number of chunks of compressed data of a USDC layer: "
                        + (chunks & BYTE_MASK));
            }
            pendingChunks = chunks;
            if (chunks == 0) {
                startBlock(cursor.remaining());
                return true;
            }
        }
        if (pendingChunks == 0) {
            if (cursor.remaining() > 0) {
                throw new GeometryDataException("Unexpected bytes after the compressed data of a USDC layer"
                        + AT_POSITION + cursor.position());
            }
            return false;
        }
        pendingChunks--;
        startBlock(cursor.readInt());
        return true;
    }

    /**
     * Starts a block at the position of the cursor.
     *
     * @param size size of the block.
     * @throws GeometryDataException if the block is empty or does not fit in the compressed data.
     */
    private void startBlock(final long size) throws GeometryDataException {
        if (size <= 0 || size > cursor.remaining()) {
            throw new GeometryDataException("Invalid size " + size + " of a block of compressed data of a USDC layer"
                    + AT_POSITION + cursor.position());
        }
        blockEnd = cursor.position() + size;
        blockStart = produced;
    }

    /**
     * Reads the token of a sequence and the length of its literals.
     *
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the literals do not fit in the block or in the expected size.
     */
    private void readLiterals() throws IOException, GeometryDataException {
        final var token = readBlockByte();
        final var length = readLength(token >> TOKEN_SHIFT);
        if (length > blockEnd - cursor.position()) {
            throw new GeometryDataException("Literals of compressed data of a USDC layer go beyond their block"
                    + AT_POSITION + cursor.position());
        }
        checkSize(length);
        literalsLeft = length;
        matchNibble = token & NIBBLE_MAX;
    }

    /**
     * Reads the offset and the length of the match of the current sequence.
     *
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the match is not valid or goes beyond the expected size.
     */
    private void readMatch() throws IOException, GeometryDataException {
        final var low = readBlockByte();
        final var offset = low | readBlockByte() << BYTE_BITS;
        if (offset == 0 || offset > produced - blockStart) {
            throw new GeometryDataException("Invalid offset " + offset + " of a match of compressed data of a USDC "
                    + "layer" + AT_POSITION + cursor.position());
        }
        final var length = readLength(matchNibble) + MIN_MATCH;
        checkSize(length);
        distance = offset;
        matchLeft = length;
        matchNibble = -1;
    }

    /**
     * Reads the extra bytes of a length.
     *
     * @param nibble length in the token.
     * @return the whole length.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the block ends or the length is larger than the expected size.
     */
    private long readLength(final int nibble) throws IOException, GeometryDataException {
        long length = nibble;
        if (nibble == NIBBLE_MAX) {
            int extra;
            do {
                extra = readBlockByte();
                length += extra;
                // checked on each byte, so that the length cannot overflow
                checkSize(length);
            } while (extra == LENGTH_CONTINUES);
        }
        return length;
    }

    /**
     * Reads a byte of the current block.
     *
     * @return the unsigned byte.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the block has ended.
     */
    private int readBlockByte() throws IOException, GeometryDataException {
        if (cursor.position() >= blockEnd) {
            throw new GeometryDataException("Unexpected end of a block of compressed data of a USDC layer" + AT_POSITION
                    + cursor.position());
        }
        return cursor.readByte() & BYTE_MASK;
    }

    /**
     * Checks that more bytes can be decompressed.
     *
     * @param length number of bytes.
     * @throws GeometryDataException if they go beyond the expected size.
     */
    private void checkSize(final long length) throws GeometryDataException {
        if (length > maxSize - produced) {
            throw new GeometryDataException("Compressed data of a USDC layer is larger than expected: " + maxSize);
        }
    }

    /**
     * Creates the exception of data that ends before it should.
     *
     * @return the exception.
     */
    private GeometryDataException endOfData() {
        return new GeometryDataException("Compressed data of a USDC layer ends early, after " + produced + " bytes");
    }
}
