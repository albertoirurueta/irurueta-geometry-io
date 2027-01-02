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
import java.io.Closeable;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.util.Objects;

/**
 * Random access to the bytes of a USDC (binary crate) layer, which is a whole file or a part of a larger one (e.g. a
 * stored entry of a package). The bytes are read through independent {@link Cursor cursors}, whose positions are
 * relative to the start of the layer.
 * <p>
 * Cursors use positional reads of a {@link FileChannel}, not {@code MappedFileAccess}: decoding needs several cursors
 * at once (one over the values, and two over the same compressed bytes), and {@code MappedFileAccess} has only one.
 * Moreover, a mapped temporary file cannot be deleted in Windows. Speed is to be measured with large layers.
 * <p>
 * Only a small buffer per cursor is kept in the heap, whatever the size of the layer, which can be over 2 GB.
 */
final class USDCInput implements Closeable {

    /**
     * Channel of the file that contains the layer.
     */
    private final FileChannel channel;

    /**
     * Position of the first byte of the layer in the file.
     */
    private final long offset;

    /**
     * Number of bytes of the layer.
     */
    private final long length;

    /**
     * Constructor.
     *
     * @param channel channel of the file that contains the layer, open for reading. It is closed by {@link #close()},
     *                but not if this constructor fails.
     * @param offset  position of the first byte of the layer in the file.
     * @param length  number of bytes of the layer.
     * @throws IOException           if the size of the file cannot be obtained.
     * @throws GeometryDataException if the layer is not inside the file.
     */
    USDCInput(final FileChannel channel, final long offset, final long length)
            throws IOException, GeometryDataException {
        Objects.requireNonNull(channel);
        final var size = channel.size();
        if (offset < 0 || length < 0 || offset > size || length > size - offset) {
            throw new GeometryDataException("Invalid USDC layer at position " + offset + " with length " + length
                    + " in a file of " + size + " bytes");
        }
        this.channel = channel;
        this.offset = offset;
        this.length = length;
    }

    /**
     * Closes the channel of the file. Cursors cannot read any more bytes from the file afterwards.
     *
     * @throws IOException if the channel cannot be closed.
     */
    @Override
    public void close() throws IOException {
        channel.close();
    }

    /**
     * Gets the number of bytes of the layer.
     *
     * @return number of bytes.
     */
    long length() {
        return length;
    }

    /**
     * Creates a cursor over a range of the layer, independent of any other cursor.
     *
     * @param position position of the first byte of the range, relative to the layer. The cursor starts there.
     * @param limit    position that follows the last byte of the range, relative to the layer.
     * @return the new cursor.
     * @throws GeometryDataException if the range is not inside the layer.
     */
    Cursor cursor(final long position, final long limit) throws GeometryDataException {
        if (position < 0 || position > limit || limit > length) {
            throw new GeometryDataException("Invalid range of a USDC layer of " + length + " bytes: from position "
                    + position + " to position " + limit);
        }
        return new Cursor(position, limit);
    }

    /**
     * Reads the little-endian values of a range of the layer. It has its own buffer and position, so several cursors
     * can be used in an interleaved way. A cursor is not safe for use by several threads.
     * <p>
     * A read or a move that fails leaves the position unchanged.
     */
    final class Cursor {

        /**
         * Number of bytes of the first read of a cursor. Most values of a layer are small and far from each other, and
         * each one has its own cursor, so reading a whole buffer for each would copy many bytes that are not used.
         */
        private static final int INITIAL_BUFFER_SIZE = 64;

        /**
         * Largest number of bytes that are read at once.
         */
        private static final int BUFFER_SIZE = 8192;

        /**
         * Factor by which the buffer grows while a cursor keeps reading.
         */
        private static final int BUFFER_GROWTH = 8;

        /**
         * Position of the first byte of the range.
         */
        private final long start;

        /**
         * Position that follows the last byte of the range.
         */
        private final long limit;

        /**
         * Buffered bytes, from index zero to the limit of the buffer.
         */
        private ByteBuffer buffer;

        /**
         * Position in the layer of the first byte of the buffer.
         */
        private long bufferStart;

        /**
         * Position of the next byte to be read.
         */
        private long position;

        /**
         * Constructor.
         *
         * @param start position of the first byte of the range, already checked.
         * @param limit position that follows the last byte of the range, already checked.
         */
        private Cursor(final long start, final long limit) {
            this.start = start;
            this.limit = limit;
            position = start;
            buffer = newBuffer((int) Math.min(INITIAL_BUFFER_SIZE, limit - start));
        }

        /**
         * Gets the position of the next byte to be read.
         *
         * @return position relative to the layer.
         */
        long position() {
            return position;
        }

        /**
         * Gets the number of bytes between the position and the end of the range.
         *
         * @return number of bytes that can still be read.
         */
        long remaining() {
            return limit - position;
        }

        /**
         * Moves to a position of the range. The end of the range is a valid position.
         *
         * @param newPosition position relative to the layer.
         * @throws GeometryDataException if the position is out of the range.
         */
        void seek(final long newPosition) throws GeometryDataException {
            if (newPosition < start || newPosition > limit) {
                throw new GeometryDataException("Invalid position " + newPosition + " of a USDC layer, out of the "
                        + "range from " + start + " to " + limit);
            }
            position = newPosition;
        }

        /**
         * Moves forward.
         *
         * @param count number of bytes to be skipped.
         * @throws GeometryDataException if the count is negative or goes beyond the end of the range.
         */
        void skip(final long count) throws GeometryDataException {
            checkAvailable(count);
            position += count;
        }

        /**
         * Reads a byte.
         *
         * @return the signed byte.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the range has no more bytes or the file is shorter than expected.
         */
        byte readByte() throws IOException, GeometryDataException {
            // read first: it can replace the buffer
            final var index = require(Byte.BYTES);
            final var result = buffer.get(index);
            position += Byte.BYTES;
            return result;
        }

        /**
         * Reads a 32-bit integer.
         *
         * @return the signed integer.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the range does not have enough bytes or the file is shorter than expected.
         */
        int readInt() throws IOException, GeometryDataException {
            // read first: it can replace the buffer
            final var index = require(Integer.BYTES);
            final var result = buffer.getInt(index);
            position += Integer.BYTES;
            return result;
        }

        /**
         * Reads a 64-bit integer.
         *
         * @return the signed integer.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the range does not have enough bytes or the file is shorter than expected.
         */
        long readLong() throws IOException, GeometryDataException {
            // read first: it can replace the buffer
            final var index = require(Long.BYTES);
            final var result = buffer.getLong(index);
            position += Long.BYTES;
            return result;
        }

        /**
         * Reads a 32-bit floating point number.
         *
         * @return the number.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the range does not have enough bytes or the file is shorter than expected.
         */
        float readFloat() throws IOException, GeometryDataException {
            // read first: it can replace the buffer
            final var index = require(Float.BYTES);
            final var result = buffer.getFloat(index);
            position += Float.BYTES;
            return result;
        }

        /**
         * Reads a 64-bit floating point number.
         *
         * @return the number.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the range does not have enough bytes or the file is shorter than expected.
         */
        double readDouble() throws IOException, GeometryDataException {
            // read first: it can replace the buffer
            final var index = require(Double.BYTES);
            final var result = buffer.getDouble(index);
            position += Double.BYTES;
            return result;
        }

        /**
         * Reads a number of bytes into an array. If the file is shorter than expected, the array may be partially
         * written.
         *
         * @param bytes       array where the bytes are stored.
         * @param arrayOffset index of the array where the first byte is stored.
         * @param count       number of bytes to be read.
         * @throws IOException               if the file cannot be read.
         * @throws GeometryDataException     if the count is negative, the range does not have enough bytes or the
         *                                   file is shorter than expected.
         * @throws IndexOutOfBoundsException if the bytes do not fit in the array.
         */
        void readFully(final byte[] bytes, final int arrayOffset, final int count)
                throws IOException, GeometryDataException {
            checkAvailable(count);
            Objects.checkFromIndexSize(arrayOffset, count, bytes.length);
            final var initialPosition = position;
            var copied = 0;
            try {
                while (copied < count) {
                    final var index = require(Byte.BYTES);
                    final var size = Math.min(count - copied, buffer.limit() - index);
                    buffer.get(index, bytes, arrayOffset + copied, size);
                    copied += size;
                    position += size;
                }
            } catch (final IOException | GeometryDataException e) {
                position = initialPosition;
                throw e;
            }
        }

        /**
         * Checks that a number of bytes can be consumed from the current position.
         *
         * @param count number of bytes.
         * @throws GeometryDataException if the count is negative or goes beyond the end of the range.
         */
        private void checkAvailable(final long count) throws GeometryDataException {
            if (count < 0 || count > limit - position) {
                throw new GeometryDataException("Cannot read or skip " + count + " bytes at position " + position
                        + " of a USDC layer, the range ends at position " + limit);
            }
        }

        /**
         * Makes sure that the next bytes are in the buffer, filling it from the current position if they are not.
         *
         * @param count number of bytes, not larger than the size of the buffer when they are inside the range.
         * @return index in the buffer of the byte at the current position.
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the range does not have enough bytes or the file is shorter than expected.
         */
        private int require(final int count) throws IOException, GeometryDataException {
            checkAvailable(count);
            final var index = position - bufferStart;
            if (index >= 0 && index <= buffer.limit() - count) {
                return (int) index;
            }
            fill();
            return 0;
        }

        /**
         * Fills the buffer with the bytes that start at the current position.
         *
         * @throws IOException           if the file cannot be read.
         * @throws GeometryDataException if the file is shorter than expected.
         */
        private void fill() throws IOException, GeometryDataException {
            // a cursor that has already filled its buffer is reading a long range: the buffer grows
            if (buffer.limit() > 0 && buffer.capacity() < BUFFER_SIZE) {
                buffer = newBuffer((int) Math.min((long) buffer.capacity() * BUFFER_GROWTH,
                        Math.min(BUFFER_SIZE, limit - start)));
            }
            buffer.clear().limit((int) Math.min(buffer.capacity(), limit - position));
            var complete = false;
            try {
                while (buffer.hasRemaining()) {
                    if (channel.read(buffer, offset + position + buffer.position()) < 0) {
                        throw new GeometryDataException("Unexpected end of file at position "
                                + (position + buffer.position()) + " of a USDC layer");
                    }
                }
                buffer.flip();
                bufferStart = position;
                complete = true;
            } finally {
                if (!complete) {
                    // the buffer holds no valid bytes
                    buffer.limit(0);
                }
            }
        }

        /**
         * Creates an empty buffer.
         *
         * @param capacity number of bytes that it can hold.
         * @return buffer.
         */
        private static ByteBuffer newBuffer(final int capacity) {
            return ByteBuffer.allocate(capacity).order(ByteOrder.LITTLE_ENDIAN).limit(0);
        }
    }
}
