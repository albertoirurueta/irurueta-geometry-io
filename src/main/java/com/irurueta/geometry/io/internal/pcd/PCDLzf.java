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
package com.irurueta.geometry.io.internal.pcd;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.Arrays;

/**
 * LZF codec used by the {@code binary_compressed} data of PCD files.
 * A control byte below 32 copies that value plus 1 literal bytes. Otherwise the length is the 3 high bits (plus the
 * next byte when they are 7) plus 2, the offset is the 5 low bits times 256 plus the next byte, plus 1, and the
 * bytes are copied from the output that far back.
 * Local implementation because no irurueta dependency covers it and the JDK has no LZF codec.
 */
public final class PCDLzf {

    /**
     * Maximum offset of a back reference, which is also the window that the decoder keeps.
     */
    static final int WINDOW = 8192;

    /**
     * Message of the exception for a compressed block that ends too soon.
     */
    private static final String TRUNCATED = "LZF input is truncated";

    /**
     * Maximum number of literal bytes of a run.
     */
    private static final int MAX_LITERALS = 32;

    /**
     * Minimum length of a back reference.
     */
    private static final int MIN_MATCH = 3;

    /**
     * Value of the 3 high bits of the control byte when the length continues in the next byte.
     */
    private static final int LONG_LENGTH = 7;

    /**
     * Maximum length of a back reference.
     */
    private static final int MAX_MATCH = LONG_LENGTH + 255 + 2;

    /**
     * Number of bits of the high part of the length in a control byte.
     */
    private static final int LENGTH_SHIFT = 5;

    /**
     * Mask of the 5 low bits of a control byte.
     */
    private static final int OFFSET_MASK = 0x1F;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Number of bits of the hash table of the encoder.
     */
    private static final int HASH_BITS = 15;

    /**
     * Multiplier of the hash of the encoder.
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B1;

    /**
     * Size of the buffers that read and write.
     */
    private static final int BUFFER_SIZE = 16384;

    /**
     * Constructor to prevent instantiation.
     */
    private PCDLzf() {
    }

    /**
     * Decodes an LZF block keeping only a window of the output in memory.
     *
     * @param in                     stream with the compressed block, which is read for exactly
     *                               {@code compressedSize} bytes.
     * @param compressedSize         size in bytes of the compressed block.
     * @param out                    stream where the decoded bytes are written.
     * @param uncompressedSize       expected size in bytes of the decoded block.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the input ends before {@code compressedSize} bytes or in the middle of an
     *                               instruction, a reference points before the start of the output, or the decoded
     *                               size is not {@code uncompressedSize}.
     */
    public static void decode(final InputStream in, final long compressedSize, final OutputStream out,
                       final long uncompressedSize) throws IOException, GeometryDataException {
        final var decoder = new Decoder(in, compressedSize, out, uncompressedSize);
        decoder.run();
    }

    /**
     * Encodes a block with literal runs and back references found with a hash of 3 bytes. It is meant for tests
     * and does not look for the best matches.
     *
     * @param data bytes to encode.
     * @return the LZF block.
     */
    public static byte[] encode(final byte[] data) {
        final var out = new ByteArrayOutputStream(data.length + data.length / MAX_LITERALS + 1);
        final var table = new int[1 << HASH_BITS];
        Arrays.fill(table, -1);
        final var n = data.length;
        var literalStart = 0;
        var i = 0;
        while (i < n) {
            var length = 0;
            var offset = 0;
            if (i + MIN_MATCH <= n) {
                final var h = hash(data, i);
                final var candidate = table[h];
                table[h] = i;
                if (candidate >= 0 && i - candidate <= WINDOW) {
                    final var max = Math.min(MAX_MATCH, n - i);
                    while (length < max && data[candidate + length] == data[i + length]) {
                        length++;
                    }
                    offset = i - candidate;
                }
            }
            if (length >= MIN_MATCH) {
                writeLiterals(out, data, literalStart, i);
                writeReference(out, length, offset);
                final var end = i + length;
                for (var j = i + 1; j < end && j + MIN_MATCH <= n; j++) {
                    table[hash(data, j)] = j;
                }
                i = end;
                literalStart = i;
            } else {
                i++;
            }
        }
        writeLiterals(out, data, literalStart, n);
        return out.toByteArray();
    }

    /**
     * Hashes 3 bytes.
     *
     * @param data bytes.
     * @param pos  position of the first of the 3 bytes.
     * @return index in the hash table.
     */
    private static int hash(final byte[] data, final int pos) {
        final var value = ((data[pos] & BYTE_MASK) << (2 * BYTE_BITS)) | ((data[pos + 1] & BYTE_MASK) << BYTE_BITS)
                | (data[pos + 2] & BYTE_MASK);
        return (value * HASH_MULTIPLIER) >>> (Integer.SIZE - HASH_BITS);
    }

    /**
     * Writes literal bytes as runs of up to 32.
     *
     * @param out   stream to write to.
     * @param data  bytes.
     * @param start position of the first literal.
     * @param end   position after the last literal.
     */
    private static void writeLiterals(final ByteArrayOutputStream out, final byte[] data, final int start,
                                      final int end) {
        var pos = start;
        while (pos < end) {
            final var run = Math.min(MAX_LITERALS, end - pos);
            out.write(run - 1);
            out.write(data, pos, run);
            pos += run;
        }
    }

    /**
     * Writes a back reference.
     *
     * @param out    stream to write to.
     * @param length length of the copy, from 3 to 264.
     * @param offset distance back, from 1 to 8192.
     */
    private static void writeReference(final ByteArrayOutputStream out, final int length, final int offset) {
        final var code = length - 2;
        final var distance = offset - 1;
        if (code < LONG_LENGTH) {
            out.write((code << LENGTH_SHIFT) | (distance >> BYTE_BITS));
        } else {
            out.write((LONG_LENGTH << LENGTH_SHIFT) | (distance >> BYTE_BITS));
            out.write(code - LONG_LENGTH);
        }
        out.write(distance & BYTE_MASK);
    }

    /**
     * State of one decoding.
     */
    private static final class Decoder {

        /**
         * Compressed stream.
         */
        private final InputStream in;

        /**
         * Size of the compressed block.
         */
        private final long compressedSize;

        /**
         * Decoded stream.
         */
        private final OutputStream out;

        /**
         * Expected size of the decoded block.
         */
        private final long uncompressedSize;

        /**
         * Buffer of compressed bytes.
         */
        private final byte[] input = new byte[BUFFER_SIZE];

        /**
         * Last bytes of the output, as a ring.
         */
        private final byte[] window = new byte[WINDOW];

        /**
         * Pending output bytes.
         */
        private final byte[] pending = new byte[BUFFER_SIZE];

        /**
         * Number of valid bytes in the input buffer.
         */
        private int inputLimit;

        /**
         * Next byte to read in the input buffer.
         */
        private int inputPos;

        /**
         * Number of compressed bytes consumed.
         */
        private long consumed;

        /**
         * Number of decoded bytes.
         */
        private long produced;

        /**
         * Number of bytes in the pending output.
         */
        private int pendingCount;

        /**
         * Constructor.
         *
         * @param in               compressed stream.
         * @param compressedSize   size of the compressed block.
         * @param out              decoded stream.
         * @param uncompressedSize expected size of the decoded block.
         */
        Decoder(final InputStream in, final long compressedSize, final OutputStream out,
                final long uncompressedSize) {
            this.in = in;
            this.compressedSize = compressedSize;
            this.out = out;
            this.uncompressedSize = uncompressedSize;
        }

        /**
         * Decodes the whole block.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the block is not valid.
         */
        void run() throws IOException, GeometryDataException {
            while (consumed < compressedSize) {
                final var control = next();
                if (control < MAX_LITERALS) {
                    final var run = control + 1;
                    ensureOutput(run);
                    for (var k = 0; k < run; k++) {
                        emit((byte) next());
                    }
                } else {
                    var length = control >> LENGTH_SHIFT;
                    if (length == LONG_LENGTH) {
                        length += next();
                    }
                    length += 2;
                    final var offset = ((control & OFFSET_MASK) << BYTE_BITS) + next() + 1;
                    if (offset > produced) {
                        throw new GeometryDataException("LZF reference before the start of the data");
                    }
                    ensureOutput(length);
                    for (var k = 0; k < length; k++) {
                        emit(window[(int) ((produced - offset) % WINDOW)]);
                    }
                }
            }
            if (produced != uncompressedSize) {
                throw new GeometryDataException("LZF size does not match: expected " + uncompressedSize + " but got "
                        + produced);
            }
            out.write(pending, 0, pendingCount);
            pendingCount = 0;
        }

        /**
         * Checks that a number of bytes can still be written.
         *
         * @param count number of bytes about to be written.
         * @throws GeometryDataException if they exceed the expected size.
         */
        private void ensureOutput(final int count) throws GeometryDataException {
            if (produced + count > uncompressedSize) {
                throw new GeometryDataException("LZF data is longer than the expected " + uncompressedSize + " bytes");
            }
        }

        /**
         * Writes a decoded byte.
         *
         * @param value byte to write.
         * @throws IOException if an I/O error occurs.
         */
        private void emit(final byte value) throws IOException {
            window[(int) (produced % WINDOW)] = value;
            produced++;
            if (pendingCount == pending.length) {
                out.write(pending, 0, pendingCount);
                pendingCount = 0;
            }
            pending[pendingCount++] = value;
        }

        /**
         * Reads the next compressed byte.
         *
         * @return the unsigned byte.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the block ends.
         */
        private int next() throws IOException, GeometryDataException {
            if (consumed >= compressedSize) {
                throw new GeometryDataException(TRUNCATED);
            }
            if (inputPos == inputLimit) {
                final var wanted = (int) Math.min(input.length, compressedSize - consumed);
                final var read = in.read(input, 0, wanted);
                if (read <= 0) {
                    throw new GeometryDataException(TRUNCATED);
                }
                inputLimit = read;
                inputPos = 0;
            }
            consumed++;
            return input[inputPos++] & BYTE_MASK;
        }
    }
}
