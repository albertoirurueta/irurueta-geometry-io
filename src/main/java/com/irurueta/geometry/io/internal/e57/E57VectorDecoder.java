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
package com.irurueta.geometry.io.internal.e57;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.List;

/**
 * Decodes the records of the compressed vector of an E57 scan.
 * The binary section is read packet by packet, in order. Index and empty packets are skipped. Every field has its own
 * byte stream in each data packet, and a packet can hold a different number of values for each field, so each field
 * keeps the bits that do not complete a value yet and the decoded values that no read has used yet. The pending
 * values of a field are limited by {@link #MAX_PENDING_VALUES}, so that memory stays bounded.
 */
public final class E57VectorDecoder {

    /**
     * Maximum number of decoded values that a field can keep pending.
     */
    static final int MAX_PENDING_VALUES = 1_048_576;

    /**
     * Message of a data packet that is too short.
     */
    private static final String TOO_SHORT = "E57 data packet is too short";

    /**
     * Bits in a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Length of the fixed part of a packet header (type, flags and length).
     */
    private static final int PACKET_PREFIX_LENGTH = 4;

    /**
     * Length of the header of a data packet without the stream lengths.
     */
    private static final int DATA_HEADER_LENGTH = 6;

    /**
     * Offset of the packet length minus one in a packet.
     */
    private static final int PACKET_LENGTH_OFFSET = 2;

    /**
     * Offset of the number of streams in a data packet.
     */
    private static final int STREAM_COUNT_OFFSET = 4;

    /**
     * Offset of the logical length of the section in its header.
     */
    private static final int SECTION_LENGTH_OFFSET = 8;

    /**
     * Offset of the physical offset of the data in the section header.
     */
    private static final int SECTION_DATA_OFFSET = 16;

    /**
     * Mask of an unsigned 16-bit value.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Reader of the pages.
     */
    private final E57PagedReader reader;

    /**
     * Fields of the prototype.
     */
    private final List<E57Field> fields;

    /**
     * State of each field.
     */
    private final FieldState[] states;

    /**
     * Logical position of the end of the section.
     */
    private final long sectionEnd;

    /**
     * Logical position of the next packet.
     */
    private long position;

    /**
     * Number of records not given yet.
     */
    private long remaining;

    /**
     * Constructor. It reads the header of the section.
     *
     * @param reader reader of the E57 file.
     * @param scan   scan whose points are read.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the header of the section is not valid.
     * @throws IllegalArgumentException if the scan has no fields.
     */
    public E57VectorDecoder(final E57PagedReader reader, final E57Scan scan) throws IOException, GeometryDataException {
        if (scan.fields().isEmpty()) {
            throw new IllegalArgumentException("The scan has no fields");
        }
        this.reader = reader;
        fields = scan.fields();
        states = new FieldState[fields.size()];
        for (var i = 0; i < states.length; i++) {
            states[i] = new FieldState(fields.get(i));
        }
        remaining = scan.recordCount();
        final var start = reader.toLogical(scan.fileOffset());
        final var header = new byte[E57Format.SECTION_HEADER_LENGTH];
        reader.read(start, header, 0, header.length);
        if ((header[0] & BYTE_MASK) != E57Format.SECTION_COMPRESSED_VECTOR) {
            throw new GeometryDataException("Invalid E57 binary section: unknown section id "
                    + (header[0] & BYTE_MASK));
        }
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        final var length = buffer.getLong(SECTION_LENGTH_OFFSET);
        final var dataOffset = buffer.getLong(SECTION_DATA_OFFSET);
        if (length < E57Format.SECTION_HEADER_LENGTH || dataOffset < 0) {
            throw new GeometryDataException("Invalid E57 binary section: wrong lengths");
        }
        sectionEnd = start + length;
        position = reader.toLogical(dataOffset);
        if (position < start + E57Format.SECTION_HEADER_LENGTH || position > sectionEnd) {
            throw new GeometryDataException("Invalid E57 binary section: data offset outside of the section");
        }
    }

    /**
     * Reads the values of the next records of every field.
     *
     * @param values arrays where the values are stored, one per field, each one with room for {@code max} values.
     * @param max    maximum number of records to read.
     * @return number of records read, 0 when all the records of the scan have been read.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if a packet is not valid, the section ends before all the records, or a field
     *                                  has too many pending values.
     * @throws IllegalArgumentException if there are fewer arrays than fields.
     */
    public int read(final double[][] values, final int max) throws IOException, GeometryDataException {
        if (values.length < states.length) {
            throw new IllegalArgumentException("Expected an array of values per field");
        }
        final var wanted = (int) Math.min(Math.max(max, 0), remaining);
        if (wanted == 0) {
            return 0;
        }
        while (!hasPending(wanted)) {
            readPacket();
        }
        for (var i = 0; i < states.length; i++) {
            states[i].take(values[i], wanted);
        }
        remaining -= wanted;
        return wanted;
    }

    /**
     * Checks whether every field has enough decoded values.
     *
     * @param count number of values needed.
     * @return true if there are enough values.
     */
    private boolean hasPending(final int count) {
        for (final var state : states) {
            if (state.bits > 0 && state.pending() < count) {
                return false;
            }
        }
        return true;
    }

    /**
     * Reads the next packet and decodes it when it is a data packet.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the packet is not valid or the section has no more packets.
     */
    private void readPacket() throws IOException, GeometryDataException {
        if (position + PACKET_PREFIX_LENGTH > sectionEnd) {
            throw new GeometryDataException("E57 binary section ends before all the records are read");
        }
        final var prefix = new byte[PACKET_PREFIX_LENGTH];
        reader.read(position, prefix, 0, prefix.length);
        final var type = prefix[0] & BYTE_MASK;
        if (type != E57Format.PACKET_DATA && type != E57Format.PACKET_INDEX && type != E57Format.PACKET_EMPTY) {
            throw new GeometryDataException("Unknown E57 packet type " + type);
        }
        final var length = ((prefix[PACKET_LENGTH_OFFSET] & BYTE_MASK)
                | ((prefix[PACKET_LENGTH_OFFSET + 1] & BYTE_MASK) << BYTE_BITS)) + 1;
        if (position + length > sectionEnd || length < PACKET_PREFIX_LENGTH) {
            throw new GeometryDataException("E57 packet exceeds the binary section");
        }
        if (type == E57Format.PACKET_DATA) {
            final var packet = new byte[length];
            reader.read(position, packet, 0, length);
            decodePacket(packet);
        }
        position += length;
    }

    /**
     * Decodes a data packet.
     *
     * @param packet bytes of the packet.
     * @throws GeometryDataException if the streams do not match the prototype or a field has too many pending values.
     */
    private void decodePacket(final byte[] packet) throws GeometryDataException {
        if (packet.length < DATA_HEADER_LENGTH) {
            throw new GeometryDataException(TOO_SHORT);
        }
        final var buffer = ByteBuffer.wrap(packet).order(ByteOrder.LITTLE_ENDIAN);
        final var count = buffer.getShort(STREAM_COUNT_OFFSET) & SHORT_MASK;
        if (count != states.length) {
            throw new GeometryDataException("E57 data packet has " + count + " streams but the prototype has "
                    + states.length + " fields");
        }
        var offset = DATA_HEADER_LENGTH + 2L * count;
        if (offset > packet.length) {
            throw new GeometryDataException(TOO_SHORT);
        }
        var streamStart = (int) offset;
        for (var i = 0; i < count; i++) {
            final var streamLength = buffer.getShort(DATA_HEADER_LENGTH + 2 * i) & SHORT_MASK;
            if (streamStart + streamLength > packet.length) {
                throw new GeometryDataException("E57 data packet stream exceeds the packet");
            }
            states[i].append(packet, streamStart, streamLength);
            streamStart += streamLength;
        }
    }

    /**
     * Pending bits and decoded values of a field.
     */
    private static final class FieldState {

        /**
         * Field.
         */
        private final E57Field field;

        /**
         * Bits of a value.
         */
        private final int bits;

        /**
         * Decoded values not used yet, from {@code head} (included) to {@code tail} (excluded).
         */
        private double[] queue = new double[0];

        /**
         * Index of the first pending value.
         */
        private int head;

        /**
         * Index after the last pending value.
         */
        private int tail;

        /**
         * Bytes that hold the bits that do not complete a value yet.
         */
        private byte[] carry = new byte[0];

        /**
         * Number of bits of the first byte of {@code carry} already used.
         */
        private int bitOffset;

        /**
         * Constructor.
         *
         * @param field field.
         */
        FieldState(final E57Field field) {
            this.field = field;
            bits = field.bits();
        }

        /**
         * Gets the number of decoded values not used yet.
         *
         * @return number of pending values.
         */
        int pending() {
            return tail - head;
        }

        /**
         * Gives the next values and removes them from the pending ones.
         *
         * @param target destination.
         * @param count  number of values. A field of 0 bits gives its minimum.
         */
        void take(final double[] target, final int count) {
            if (bits == 0) {
                Arrays.fill(target, 0, count, decode(0));
                return;
            }
            System.arraycopy(queue, head, target, 0, count);
            head += count;
            if (head == tail) {
                head = 0;
                tail = 0;
            }
        }

        /**
         * Decodes the bytes of the stream of a packet.
         *
         * @param data   bytes of the packet.
         * @param offset offset of the stream.
         * @param length length of the stream.
         * @throws GeometryDataException if a field of 0 bits has data or there are too many pending values.
         */
        void append(final byte[] data, final int offset, final int length) throws GeometryDataException {
            if (bits == 0) {
                if (length != 0) {
                    throw new GeometryDataException("E57 data packet has data for the field " + field.name()
                            + " which holds no bits");
                }
                return;
            }
            final var combined = new byte[carry.length + length];
            System.arraycopy(carry, 0, combined, 0, carry.length);
            System.arraycopy(data, offset, combined, carry.length, length);
            final var totalBits = (long) combined.length * BYTE_BITS - bitOffset;
            final var count = (int) (totalBits / bits);
            if ((long) pending() + count > MAX_PENDING_VALUES) {
                throw new GeometryDataException("Too many pending values of the E57 field " + field.name());
            }
            reserve(count);
            var bitPosition = (long) bitOffset;
            for (var i = 0; i < count; i++) {
                queue[tail++] = decode(readBits(combined, bitPosition));
                bitPosition += bits;
            }
            final var firstByte = (int) (bitPosition / BYTE_BITS);
            carry = Arrays.copyOfRange(combined, firstByte, combined.length);
            bitOffset = (int) (bitPosition % BYTE_BITS);
        }

        /**
         * Makes room for more values in the queue.
         *
         * @param count number of values to add.
         */
        private void reserve(final int count) {
            if (head > 0) {
                System.arraycopy(queue, head, queue, 0, tail - head);
                tail -= head;
                head = 0;
            }
            if (tail + count > queue.length) {
                queue = Arrays.copyOf(queue, Math.max(tail + count, queue.length * 2));
            }
        }

        /**
         * Reads a packed value, low bits first.
         *
         * @param data        bytes.
         * @param bitPosition position of the first bit.
         * @return raw value.
         */
        private long readBits(final byte[] data, final long bitPosition) {
            var result = 0L;
            var got = 0;
            var position = bitPosition;
            while (got < bits) {
                final var index = (int) (position / BYTE_BITS);
                final var inByte = (int) (position % BYTE_BITS);
                final var take = Math.min(BYTE_BITS - inByte, bits - got);
                final var chunk = ((data[index] & BYTE_MASK) >>> inByte) & ((1 << take) - 1);
                result |= (long) chunk << got;
                got += take;
                position += take;
            }
            return result;
        }

        /**
         * Converts a raw value into the value of the field.
         *
         * @param raw raw value.
         * @return value.
         */
        private double decode(final long raw) {
            return switch (field.kind()) {
                case FLOAT -> field.doublePrecision() ? Double.longBitsToDouble(raw)
                        : Float.intBitsToFloat((int) raw);
                case INTEGER -> (double) (field.minimum() + raw);
                case SCALED_INTEGER -> (field.minimum() + raw) * field.scale() + field.offset();
            };
        }
    }
}
