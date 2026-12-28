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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.binary.BinaryV3Decoder;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Temporary file where the arrays of a chunk of a JSON document are copied, in little-endian, when the chunk has more
 * vertices than the limit of the reader. The arrays are copied by blocks of {@link BinaryV3Decoder#BUFFER_SIZE} bytes
 * from the parser, so the chunk is never held in the heap, and the file can then be read by a {@link ChunkSplitter}
 * (or, when the chunk turns out to fit in the limit, read back by this class).
 * <p>
 * The same file is reused by every chunk, it is created when first needed and it is deleted by {@link #close()}.
 * The block used to write grows from {@link #INITIAL_BUFFER_SIZE} bytes and it is released by {@link #end()},
 * {@link #releaseBuffer()} and {@link #close()}, and reading uses temporary blocks, so finished stagings do not
 * retain memory. Instances are not thread safe.
 */
public final class ChunkStaging {

    /**
     * Number of bytes of the block used to write when it is allocated.
     */
    static final int INITIAL_BUFFER_SIZE = 256;

    /**
     * Prefix of the name of the temporary file.
     */
    private static final String PREFIX = "irurueta-json-";

    /**
     * Suffix of the name of the temporary file.
     */
    private static final String SUFFIX = ".tmp";

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Mask to get an unsigned short.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Block of a staging that has nothing buffered.
     */
    private static final byte[] EMPTY = new byte[0];

    /**
     * Block used to write the file, empty if nothing is buffered.
     */
    private byte[] buffer = EMPTY;

    /**
     * Little-endian view of the block.
     */
    private ByteBuffer view = ByteBuffer.wrap(EMPTY).order(ByteOrder.LITTLE_ENDIAN);

    /**
     * Temporary file, or null if it has not been needed yet.
     */
    private Path path;

    /**
     * Stream used to write the file, or null if it is not being written.
     */
    private OutputStream out;

    /**
     * File access to the file, or null if it is not open.
     */
    private FileAccess fileAccess;

    /**
     * Number of valid bytes of the block while writing.
     */
    private int length;

    /**
     * Number of bytes written to the file, including the ones of the block.
     */
    private long position;

    /**
     * Starts writing the file from its start, creating it if needed. A file access that was open is closed.
     *
     * @throws IOException if the file cannot be created or opened.
     */
    public void begin() throws IOException {
        closeFileAccess();
        closeOutput();
        if (path == null) {
            path = Files.createTempFile(PREFIX, SUFFIX);
        }
        out = Files.newOutputStream(path);
        length = 0;
        position = 0;
    }

    /**
     * Gets the number of bytes written since {@link #begin()}.
     *
     * @return position where the next byte is written.
     */
    public long position() {
        return position;
    }

    /**
     * Writes a float.
     *
     * @param value value to be written.
     * @throws IOException if an I/O error occurs.
     */
    public void putFloat(final float value) throws IOException {
        reserve(Float.BYTES);
        view.putFloat(length, value);
        advance(Float.BYTES);
    }

    /**
     * Writes an integer of 4 bytes.
     *
     * @param value value to be written.
     * @throws IOException if an I/O error occurs.
     */
    public void putInt(final int value) throws IOException {
        reserve(Integer.BYTES);
        view.putInt(length, value);
        advance(Integer.BYTES);
    }

    /**
     * Writes a byte.
     *
     * @param value value to be written.
     * @throws IOException if an I/O error occurs.
     */
    public void putByte(final int value) throws IOException {
        reserve(1);
        buffer[length] = (byte) value;
        advance(1);
    }

    /**
     * Writes an integer of 2 bytes.
     *
     * @param value value to be written, of which only the lower 16 bits are kept.
     * @throws IOException if an I/O error occurs.
     */
    public void putShort(final int value) throws IOException {
        reserve(Short.BYTES);
        view.putShort(length, (short) value);
        advance(Short.BYTES);
    }

    /**
     * Writes a block of bytes.
     *
     * @param block       block with the bytes.
     * @param blockLength number of valid bytes of the block.
     * @throws IOException if an I/O error occurs.
     */
    public void write(final byte[] block, final int blockLength) throws IOException {
        flushBlock();
        out.write(block, 0, blockLength);
        position += blockLength;
    }

    /**
     * Finishes writing the file, so that it can be read.
     *
     * @throws IOException if an I/O error occurs.
     */
    public void end() throws IOException {
        if (out == null) {
            return;
        }
        try {
            releaseBuffer();
        } finally {
            closeOutput();
        }
    }

    /**
     * Opens a file access over the file, which must have been written. The file access is closed by
     * {@link #closeFileAccess()}, {@link #begin()} and {@link #close()}.
     *
     * @return file access to the file.
     * @throws IOException if the file cannot be opened.
     */
    public AbstractFileAccess openFileAccess() throws IOException {
        closeFileAccess();
        fileAccess = new FileAccess(path.toFile(), FileChannel.MapMode.READ_ONLY);
        return fileAccess;
    }

    /**
     * Reads floats that were written, using the file access opened by {@link #openFileAccess()}.
     *
     * @param offset position of the first float.
     * @param count  number of floats.
     * @return the floats.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before the values.
     */
    public float[] readFloats(final long offset, final int count) throws IOException, GeometryDataException {
        final var result = new float[count];
        final var perBlock = BinaryV3Decoder.BUFFER_SIZE / Float.BYTES;
        final var block = new byte[Math.min(perBlock, count) * Float.BYTES];
        final var values = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
        var done = 0;
        fileAccess.seek(offset);
        while (done < count) {
            final var n = Math.min(perBlock, count - done);
            readBlock(block, n * Float.BYTES);
            for (var i = 0; i < n; i++) {
                result[done + i] = values.getFloat(i * Float.BYTES);
            }
            done += n;
        }
        return result;
    }

    /**
     * Reads unsigned integers of 1, 2 or 4 bytes that were written, using the file access opened by
     * {@link #openFileAccess()}.
     *
     * @param offset position of the first value.
     * @param size   size of each value in bytes.
     * @param count  number of values.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before the values.
     */
    public int[] readInts(final long offset, final int size, final int count)
            throws IOException, GeometryDataException {
        final var result = new int[count];
        final var perBlock = BinaryV3Decoder.BUFFER_SIZE / size;
        final var block = new byte[Math.min(perBlock, count) * size];
        final var values = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
        var done = 0;
        fileAccess.seek(offset);
        while (done < count) {
            final var n = Math.min(perBlock, count - done);
            readBlock(block, n * size);
            for (var i = 0; i < n; i++) {
                result[done + i] = switch (size) {
                    case Byte.BYTES -> block[i] & BYTE_MASK;
                    case Short.BYTES -> values.getShort(i * Short.BYTES) & SHORT_MASK;
                    default -> values.getInt(i * Integer.BYTES);
                };
            }
            done += n;
        }
        return result;
    }

    /**
     * Reads unsigned bytes that were written, using the file access opened by {@link #openFileAccess()}.
     *
     * @param offset position of the first value.
     * @param count  number of values.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before the values.
     */
    public short[] readBytes(final long offset, final int count) throws IOException, GeometryDataException {
        final var result = new short[count];
        final var block = new byte[Math.min(BinaryV3Decoder.BUFFER_SIZE, count)];
        var done = 0;
        fileAccess.seek(offset);
        while (done < count) {
            final var n = Math.min(block.length, count - done);
            readBlock(block, n);
            for (var i = 0; i < n; i++) {
                result[done + i] = (short) (block[i] & BYTE_MASK);
            }
            done += n;
        }
        return result;
    }

    /**
     * Closes the file access, if it is open.
     */
    public void closeFileAccess() {
        if (fileAccess != null) {
            try {
                fileAccess.close();
            } catch (final IOException ignored) {
                // best effort: the file is deleted afterwards anyway
            }
            fileAccess = null;
        }
    }

    /**
     * Gets the temporary file.
     *
     * @return path of the file, or null if it has not been created or it has been deleted.
     */
    public Path getPath() {
        return path;
    }

    /**
     * Closes the file access and the stream, and deletes the temporary file. It can be called any number of times, and
     * the staging can be used again afterwards.
     */
    public void close() {
        closeFileAccess();
        closeOutput();
        buffer = EMPTY;
        view = ByteBuffer.wrap(EMPTY).order(ByteOrder.LITTLE_ENDIAN);
        length = 0;
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (final IOException ignored) {
                // best effort: nothing else can be done with the file
            }
            path = null;
        }
    }

    /**
     * Gets the memory used by the block that holds bytes not yet written to the file.
     *
     * @return size of the block in bytes, 0 if there is none.
     */
    int bufferLength() {
        return buffer.length;
    }

    /**
     * Writes the buffered bytes to the file and releases the block, which is allocated again by the next value. The
     * file can still be written afterwards.
     *
     * @throws IOException if an I/O error occurs.
     */
    void releaseBuffer() throws IOException {
        flushBlock();
        buffer = EMPTY;
        view = ByteBuffer.wrap(EMPTY).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Makes room in the block.
     *
     * @param bytes number of bytes that are going to be written.
     * @throws IOException if an I/O error occurs.
     */
    private void reserve(final int bytes) throws IOException {
        if (length + bytes > buffer.length) {
            grow();
        }
    }

    /**
     * Allocates the block, doubles it up to {@link BinaryV3Decoder#BUFFER_SIZE} bytes, or writes it when it cannot
     * grow.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void grow() throws IOException {
        if (buffer.length >= BinaryV3Decoder.BUFFER_SIZE) {
            flushBlock();
            return;
        }
        buffer = Arrays.copyOf(buffer, Math.max(INITIAL_BUFFER_SIZE, buffer.length * 2));
        view = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Accounts for bytes that have been put in the block.
     *
     * @param bytes number of bytes.
     */
    private void advance(final int bytes) {
        length += bytes;
        position += bytes;
    }

    /**
     * Writes the block to the stream.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void flushBlock() throws IOException {
        if (length > 0) {
            out.write(buffer, 0, length);
            length = 0;
        }
    }

    /**
     * Reads bytes from the file access into a block.
     *
     * @param block block that receives the bytes.
     * @param bytes number of bytes to be read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private void readBlock(final byte[] block, final int bytes) throws IOException, GeometryDataException {
        var read = 0;
        while (read < bytes) {
            final var n = fileAccess.read(block, read, bytes - read);
            if (n <= 0) {
                throw new GeometryDataException("Unexpected end of the temporary file");
            }
            read += n;
        }
    }

    /**
     * Closes the stream, if it is open.
     */
    private void closeOutput() {
        if (out != null) {
            try {
                out.close();
            } catch (final IOException ignored) {
                // best effort: the file is deleted afterwards anyway
            }
            out = null;
        }
    }
}
