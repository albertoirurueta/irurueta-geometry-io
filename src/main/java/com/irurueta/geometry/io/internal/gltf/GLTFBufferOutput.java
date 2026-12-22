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
package com.irurueta.geometry.io.internal.gltf;

import java.io.Closeable;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Base64;

/**
 * Writes the binary data of a glTF document: arrays of {@code float}, {@code int} and {@code short} values in
 * little-endian order, and raw bytes (images). Every array starts at a multiple of 4 bytes, as glTF requires, and its
 * buffer index, offset and length are returned so that the caller can describe it in a buffer view.
 * <p>
 * Data is converted and written by blocks of 64 KB, so memory does not depend on the size of the arrays. Positions are
 * {@code long}.
 * <p>
 * There is one implementation for each destination: {@link FileOutput} (the staging file of a {@code .glb}),
 * {@link SeparateOutput} (one or more {@code .bin} files) and {@link EmbeddedOutput} (the base64 of a data URI).
 */
public abstract class GLTFBufferOutput implements Closeable {

    /**
     * Size in bytes of the blocks in which data is converted and written.
     */
    public static final int BLOCK_SIZE = 64 * 1024;

    /**
     * Alignment in bytes of the start of every array.
     */
    private static final int ALIGNMENT = GLTFFormat.GLB_ALIGNMENT;

    /**
     * Number of bytes of a {@code float} or an {@code int}.
     */
    private static final int WORD_BYTES = 4;

    /**
     * Number of bytes of a {@code short}.
     */
    private static final int SHORT_BYTES = 2;

    /**
     * Maximum size in bytes of the data of a buffer, after which another buffer is started before an array that
     * does not fit.
     */
    private final long maxBufferBytes;

    /**
     * Block where values are converted to bytes.
     */
    private final byte[] block = new byte[BLOCK_SIZE];

    /**
     * Little-endian view of {@link #block}.
     */
    private final ByteBuffer view = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);

    /**
     * Index of the buffer being written.
     */
    private int bufferIndex;

    /**
     * Position in bytes within the buffer being written.
     */
    private long position;

    /**
     * Constructor.
     *
     * @param maxBufferBytes maximum size in bytes of a buffer; a new one is started before an array that would
     *                       exceed it (an array larger than the limit is alone in its buffer).
     * @throws IllegalArgumentException if the limit is not positive.
     */
    protected GLTFBufferOutput(final long maxBufferBytes) {
        if (maxBufferBytes <= 0) {
            throw new IllegalArgumentException("maxBufferBytes must be positive");
        }
        this.maxBufferBytes = maxBufferBytes;
    }

    /**
     * Writes an array of floats in little-endian order.
     *
     * @param values array to write.
     * @param offset index of the first value to write.
     * @param length number of values to write.
     * @return location of the written data.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public Location writeFloats(final float[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var start = beginArray((long) length * WORD_BYTES);
        appendFloats(values, offset, length);
        return endArray(start, (long) length * WORD_BYTES);
    }

    /**
     * Writes an array of integers in little-endian order.
     *
     * @param values array to write.
     * @param offset index of the first value to write.
     * @param length number of values to write.
     * @return location of the written data.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public Location writeInts(final int[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var start = beginArray((long) length * WORD_BYTES);
        appendInts(values, offset, length);
        return endArray(start, (long) length * WORD_BYTES);
    }

    /**
     * Writes an array of shorts in little-endian order.
     *
     * @param values array to write.
     * @param offset index of the first value to write.
     * @param length number of values to write.
     * @return location of the written data.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public Location writeShorts(final short[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var start = beginArray((long) length * SHORT_BYTES);
        appendShorts(values, offset, length);
        return endArray(start, (long) length * SHORT_BYTES);
    }

    /**
     * Writes raw bytes, such as the content of an image.
     *
     * @param values array to write.
     * @param offset index of the first byte to write.
     * @param length number of bytes to write.
     * @return location of the written data.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public Location writeBytes(final byte[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var start = beginArray(length);
        appendBytes(values, offset, length);
        return endArray(start, length);
    }

    /**
     * Starts an array that will be written in several parts with the {@code append} methods and closed with
     * {@link #endArray(long, long)}, so that the data of a large array can be converted by blocks. It pads to the
     * alignment and starts a new buffer if the array does not fit in the current one, so every part of the array is in
     * the same buffer.
     *
     * @param bytes total number of bytes of the array.
     * @return offset where the array starts.
     * @throws IOException if padding or the change of buffer fail.
     */
    public long beginArray(final long bytes) throws IOException {
        align();
        if (position > 0 && position + bytes > maxBufferBytes) {
            nextBuffer(bufferIndex + 1);
            bufferIndex++;
            position = 0;
        }
        return position;
    }

    /**
     * Writes a part of an array started with {@link #beginArray(long)}. No padding is added.
     *
     * @param values array to write.
     * @param offset index of the first value to write.
     * @param length number of values to write.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public void appendFloats(final float[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var floats = view.asFloatBuffer();
        var done = 0;
        while (done < length) {
            final var count = Math.min(length - done, BLOCK_SIZE / WORD_BYTES);
            floats.clear();
            floats.put(values, offset + done, count);
            emit(block, 0, count * WORD_BYTES);
            done += count;
        }
    }

    /**
     * Writes a part of an array started with {@link #beginArray(long)}. No padding is added.
     *
     * @param values array to write.
     * @param offset index of the first value to write.
     * @param length number of values to write.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public void appendInts(final int[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var ints = view.asIntBuffer();
        var done = 0;
        while (done < length) {
            final var count = Math.min(length - done, BLOCK_SIZE / WORD_BYTES);
            ints.clear();
            ints.put(values, offset + done, count);
            emit(block, 0, count * WORD_BYTES);
            done += count;
        }
    }

    /**
     * Writes a part of an array started with {@link #beginArray(long)}. No padding is added.
     *
     * @param values array to write.
     * @param offset index of the first value to write.
     * @param length number of values to write.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public void appendShorts(final short[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        final var shorts = view.asShortBuffer();
        var done = 0;
        while (done < length) {
            final var count = Math.min(length - done, BLOCK_SIZE / SHORT_BYTES);
            shorts.clear();
            shorts.put(values, offset + done, count);
            emit(block, 0, count * SHORT_BYTES);
            done += count;
        }
    }

    /**
     * Writes a part of an array of bytes started with {@link #beginArray(long)}. No padding is added.
     *
     * @param values array to write.
     * @param offset index of the first byte to write.
     * @param length number of bytes to write.
     * @throws IOException              if the data cannot be written.
     * @throws IllegalArgumentException if offset and length are not within the array.
     */
    public void appendBytes(final byte[] values, final int offset, final int length) throws IOException {
        checkRange(values.length, offset, length);
        var done = 0;
        while (done < length) {
            final var count = Math.min(length - done, BLOCK_SIZE);
            emit(values, offset + done, count);
            done += count;
        }
    }

    /**
     * Closes an array started with {@link #beginArray(long)}.
     *
     * @param start offset returned by {@link #beginArray(long)}.
     * @param bytes total number of bytes of the array.
     * @return location of the array.
     */
    public Location endArray(final long start, final long bytes) {
        return new Location(bufferIndex, start, bytes);
    }

    /**
     * Pads with zeros until the position is a multiple of 4 bytes, so that the data of the buffer can be framed (for
     * example, as the binary chunk of a GLB).
     *
     * @throws IOException if the padding cannot be written.
     */
    public void align() throws IOException {
        final var padding = (int) ((ALIGNMENT - position % ALIGNMENT) % ALIGNMENT);
        if (padding > 0) {
            emit(new byte[padding], 0, padding);
        }
    }

    /**
     * Gets the position in bytes within the buffer being written, which for a single buffer is the amount of data
     * written, padding included.
     *
     * @return position in bytes.
     */
    public long getPosition() {
        return position;
    }

    /**
     * Gets the index of the buffer being written.
     *
     * @return index of the buffer, starting at 0.
     */
    public int getBufferIndex() {
        return bufferIndex;
    }

    /**
     * Gets the number of buffers started so far.
     *
     * @return number of buffers.
     */
    public int getBufferCount() {
        return bufferIndex + 1;
    }

    /**
     * Writes bytes to the destination.
     *
     * @param bytes  array containing the bytes.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @throws IOException if the bytes cannot be written.
     */
    protected abstract void sink(byte[] bytes, int offset, int length) throws IOException;

    /**
     * Finishes the current buffer and opens the next one. It is only called when the limit of the size of a buffer
     * is reached, so destinations with a single buffer need not implement it.
     *
     * @param newIndex index of the new buffer.
     * @throws IOException if the buffers cannot be changed.
     */
    protected void nextBuffer(final int newIndex) throws IOException {
        throw new IOException("This destination holds a single buffer");
    }

    /**
     * Sends bytes to the destination and advances the position.
     *
     * @param bytes  array containing the bytes.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @throws IOException if the bytes cannot be written.
     */
    private void emit(final byte[] bytes, final int offset, final int length) throws IOException {
        sink(bytes, offset, length);
        position += length;
    }

    /**
     * Checks that a range is within an array.
     *
     * @param arrayLength length of the array.
     * @param offset      first index.
     * @param length      number of elements.
     * @throws IllegalArgumentException if the range is not within the array.
     */
    private static void checkRange(final int arrayLength, final int offset, final int length) {
        if (offset < 0 || length < 0 || offset > arrayLength - length) {
            throw new IllegalArgumentException("Range out of bounds");
        }
    }

    /**
     * Location of an array within the buffers.
     *
     * @param bufferIndex index of the buffer.
     * @param offset      offset in bytes from the start of the buffer, a multiple of 4.
     * @param length      length in bytes of the data, without padding.
     */
    public record Location(int bufferIndex, long offset, long length) {
    }

    /**
     * Writes to a single file, such as the staging file of a {@code .glb}. The file is not closed by this class
     * beyond the stream it is given.
     */
    public static final class FileOutput extends GLTFBufferOutput {

        /**
         * Stream where bytes are written.
         */
        private final OutputStream out;

        /**
         * Constructor.
         *
         * @param out stream of the file, which is closed with this output.
         */
        public FileOutput(final OutputStream out) {
            super(Long.MAX_VALUE);
            this.out = out;
        }

        /**
         * Closes the file.
         *
         * @throws IOException if the file cannot be closed.
         */
        @Override
        public void close() throws IOException {
            out.close();
        }

        /**
         * Writes bytes to the file.
         *
         * @param bytes  array containing the bytes.
         * @param offset index of the first byte.
         * @param length number of bytes.
         * @throws IOException if the bytes cannot be written.
         */
        @Override
        protected void sink(final byte[] bytes, final int offset, final int length) throws IOException {
            out.write(bytes, offset, length);
        }
    }

    /**
     * Creates the streams of the {@code .bin} files of {@link SeparateOutput}.
     */
    @FunctionalInterface
    public interface BufferOpener {

        /**
         * Opens the stream of a buffer.
         *
         * @param index index of the buffer, starting at 0.
         * @return stream where the buffer is written; it is closed when the buffer is finished.
         * @throws IOException if the stream cannot be opened.
         */
        OutputStream open(int index) throws IOException;
    }

    /**
     * Writes to one or more {@code .bin} files: another one is started before an array that would take the current
     * one over the limit.
     */
    public static final class SeparateOutput extends GLTFBufferOutput {

        /**
         * Creates the streams of the files.
         */
        private final BufferOpener opener;

        /**
         * Stream of the current file.
         */
        private OutputStream current;

        /**
         * Constructor. The first file is opened immediately.
         *
         * @param opener         creates the stream of each file.
         * @param maxBufferBytes maximum size in bytes of each file (see {@link GLTFFormat#MAX_BUFFER_BYTES}).
         * @throws IOException              if the first file cannot be opened.
         * @throws IllegalArgumentException if the limit is not positive.
         */
        public SeparateOutput(final BufferOpener opener, final long maxBufferBytes) throws IOException {
            super(maxBufferBytes);
            this.opener = opener;
            this.current = opener.open(0);
        }

        /**
         * Closes the current file.
         *
         * @throws IOException if the file cannot be closed.
         */
        @Override
        public void close() throws IOException {
            current.close();
        }

        /**
         * Writes bytes to the current file.
         *
         * @param bytes  array containing the bytes.
         * @param offset index of the first byte.
         * @param length number of bytes.
         * @throws IOException if the bytes cannot be written.
         */
        @Override
        protected void sink(final byte[] bytes, final int offset, final int length) throws IOException {
            current.write(bytes, offset, length);
        }

        /**
         * Closes the current file and opens the next one.
         *
         * @param newIndex index of the new buffer.
         * @throws IOException if a file cannot be closed or opened.
         */
        @Override
        protected void nextBuffer(final int newIndex) throws IOException {
            current.close();
            current = opener.open(newIndex);
        }
    }

    /**
     * Writes the base64 text of the data, as needed by a data URI (the prefix is written by the caller). It is
     * a single buffer.
     */
    public static final class EmbeddedOutput extends GLTFBufferOutput {

        /**
         * Encoder stream that writes to the destination.
         */
        private final OutputStream encoder;

        /**
         * Constructor.
         *
         * @param out stream receiving the base64 text, which is not closed by this output.
         */
        public EmbeddedOutput(final OutputStream out) {
            super(Long.MAX_VALUE);
            encoder = Base64.getEncoder().wrap(new FilterOutputStream(out) {
                /**
                 * Writes a block without the byte-by-byte path of the parent.
                 *
                 * @param bytes  array containing the bytes.
                 * @param offset index of the first byte.
                 * @param length number of bytes.
                 * @throws IOException if the bytes cannot be written.
                 */
                @Override
                public void write(final byte[] bytes, final int offset, final int length) throws IOException {
                    this.out.write(bytes, offset, length);
                }

                /**
                 * Flushes without closing the destination.
                 *
                 * @throws IOException if the destination cannot be flushed.
                 */
                @Override
                public void close() throws IOException {
                    flush();
                }
            });
        }

        /**
         * Writes the last base64 characters (with padding), without closing the destination.
         *
         * @throws IOException if they cannot be written.
         */
        @Override
        public void close() throws IOException {
            encoder.close();
        }

        /**
         * Encodes bytes to the destination.
         *
         * @param bytes  array containing the bytes.
         * @param offset index of the first byte.
         * @param length number of bytes.
         * @throws IOException if the bytes cannot be written.
         */
        @Override
        protected void sink(final byte[] bytes, final int offset, final int length) throws IOException {
            encoder.write(bytes, offset, length);
        }
    }
}
