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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

/**
 * Writes the compressed vector of the points of an E57 scan: the section header and data packets of at most 64 KiB.
 * No index packet is written (it is optional, and libE57Format rejects an index packet without entries, so the
 * physical offset of the index is 0 as libE57Format writes it). Only fields of whole bytes are supported: single and double precision floats and integers
 * of 8 and 16 bits. The layout is deterministic, so {@link #sectionLength(List, long)} gives the logical length of
 * the section before anything is written.
 */
public final class E57VectorEncoder {

    /**
     * Maximum length of a packet in bytes.
     */
    static final int MAX_PACKET_LENGTH = 65536;

    /**
     * Length of the header of a data packet without the stream lengths.
     */
    private static final int DATA_HEADER_LENGTH = 6;

    /**
     * Maximum length of a stream.
     */
    private static final int MAX_STREAM_LENGTH = 65535;

    /**
     * Packet lengths are multiples of this value.
     */
    private static final int ALIGNMENT = 4;

    /**
     * Bits in a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Bytes of a 16-bit value.
     */
    private static final int SHORT_BYTES = 2;

    /**
     * Offset of the logical length in the section header.
     */
    private static final int LENGTH_OFFSET = 8;

    /**
     * Offset of the physical offset of the data in the section header.
     */
    private static final int DATA_OFFSET = 16;

    /**
     * Offset of the physical offset of the index in the section header.
     */
    private static final int INDEX_OFFSET = 24;

    /**
     * Output.
     */
    private final E57PagedOutput out;

    /**
     * Fields.
     */
    private final List<E57Field> fields;

    /**
     * Bytes of a value of each field.
     */
    private final int[] widths;

    /**
     * Stream buffer of each field for the packet being built.
     */
    private final byte[][] streams;

    /**
     * Number of records of a full packet.
     */
    private final int recordsPerPacket;

    /**
     * Total number of records that will be written.
     */
    private final long recordCount;

    /**
     * Number of records in the packet being built.
     */
    private int inPacket;

    /**
     * Number of records written.
     */
    private long written;

    /**
     * Constructor. It writes the header of the section.
     *
     * @param out         output, positioned where the section starts.
     * @param pageSize    page size of the output in bytes, CRC included.
     * @param fields      fields of the prototype.
     * @param recordCount number of records that will be written.
     * @throws IOException              if an I/O error occurs.
     * @throws IllegalArgumentException if a field is not supported or there are no fields.
     */
    public E57VectorEncoder(final E57PagedOutput out, final int pageSize, final List<E57Field> fields,
                     final long recordCount) throws IOException {
        this.out = out;
        this.fields = List.copyOf(fields);
        this.recordCount = recordCount;
        widths = widths(this.fields);
        recordsPerPacket = recordsPerPacket(widths);
        streams = new byte[widths.length][];
        for (var i = 0; i < streams.length; i++) {
            streams[i] = new byte[recordsPerPacket * widths[i]];
        }
        final var payload = pageSize - E57Format.CRC_LENGTH;
        final var start = out.getLogicalPosition();
        final var dataLogical = start + E57Format.SECTION_HEADER_LENGTH;
        final var header = new byte[E57Format.SECTION_HEADER_LENGTH];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        header[0] = (byte) E57Format.SECTION_COMPRESSED_VECTOR;
        buffer.putLong(LENGTH_OFFSET, sectionLength(this.fields, recordCount));
        buffer.putLong(DATA_OFFSET, dataLogical / payload * pageSize + dataLogical % payload);
        buffer.putLong(INDEX_OFFSET, 0L);
        out.write(header);
    }

    /**
     * Gets the logical length of the section for a number of records: header and data packets.
     *
     * @param fields      fields of the prototype.
     * @param recordCount number of records.
     * @return logical length in bytes.
     * @throws IllegalArgumentException if a field is not supported or there are no fields.
     */
    public static long sectionLength(final List<E57Field> fields, final long recordCount) {
        final var widths = widths(fields);
        final var perPacket = recordsPerPacket(widths);
        final var fullPackets = recordCount / perPacket;
        final var rest = (int) (recordCount % perPacket);
        var length = E57Format.SECTION_HEADER_LENGTH
                + fullPackets * packetLength(widths, perPacket);
        if (rest > 0) {
            length += packetLength(widths, rest);
        }
        return length;
    }

    /**
     * Writes records. Packets are written as they fill up.
     *
     * @param values values of each field, one array per field.
     * @param count  number of records to write, taken from the start of each array.
     * @throws IOException              if an I/O error occurs.
     * @throws IllegalArgumentException if a value is out of the range of its field.
     * @throws IllegalStateException    if more records than announced are written.
     */
    public void write(final double[][] values, final int count) throws IOException {
        if (written + count > recordCount) {
            throw new IllegalStateException("More records than the announced " + recordCount);
        }
        for (var r = 0; r < count; r++) {
            for (var f = 0; f < streams.length; f++) {
                put(f, inPacket * widths[f], values[f][r]);
            }
            inPacket++;
            written++;
            if (inPacket == recordsPerPacket) {
                flushPacket();
            }
        }
    }

    /**
     * Writes the last data packet.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws IllegalStateException if fewer records than announced were written.
     */
    public void finish() throws IOException {
        if (written != recordCount) {
            throw new IllegalStateException("Written " + written + " records but " + recordCount + " were announced");
        }
        if (inPacket > 0) {
            flushPacket();
        }
    }

    /**
     * Stores a value in the stream of a field.
     *
     * @param field  index of the field.
     * @param offset offset in its stream.
     * @param value  value.
     */
    private void put(final int field, final int offset, final double value) {
        final var f = fields.get(field);
        final var stream = streams[field];
        final long raw;
        if (f.kind() == E57Field.Kind.FLOAT) {
            raw = f.doublePrecision() ? Double.doubleToRawLongBits(value) : Float.floatToRawIntBits((float) value);
        } else {
            final var integer = f.kind() == E57Field.Kind.SCALED_INTEGER
                    ? Math.round((value - f.offset()) / f.scale()) : Math.round(value);
            raw = integer - f.minimum();
            if (integer < f.minimum() || integer > f.maximum()) {
                throw new IllegalArgumentException("Value " + value + " out of the range of the field " + f.name());
            }
        }
        for (var i = 0; i < widths[field]; i++) {
            stream[offset + i] = (byte) (raw >>> (BYTE_BITS * i));
        }
    }

    /**
     * Writes the packet being built.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void flushPacket() throws IOException {
        final var length = packetLength(widths, inPacket);
        final var header = new byte[DATA_HEADER_LENGTH + SHORT_BYTES * widths.length];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        header[0] = (byte) E57Format.PACKET_DATA;
        buffer.putShort(SHORT_BYTES, (short) (length - 1));
        buffer.putShort(SHORT_BYTES + SHORT_BYTES, (short) widths.length);
        var streamBytes = 0;
        for (var i = 0; i < widths.length; i++) {
            final var size = inPacket * widths[i];
            buffer.putShort(DATA_HEADER_LENGTH + SHORT_BYTES * i, (short) size);
            streamBytes += size;
        }
        out.write(header);
        for (var i = 0; i < widths.length; i++) {
            out.writeRange(streams[i], 0, inPacket * widths[i]);
        }
        final var padding = length - header.length - streamBytes;
        if (padding > 0) {
            out.write(new byte[padding]);
        }
        inPacket = 0;
    }

    /**
     * Gets the bytes of a value of each field.
     *
     * @param fields fields.
     * @return bytes per value.
     * @throws IllegalArgumentException if there are no fields or a field is not supported.
     */
    private static int[] widths(final List<E57Field> fields) {
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("The scan has no fields");
        }
        final var result = new int[fields.size()];
        for (var i = 0; i < result.length; i++) {
            final var field = fields.get(i);
            final var bits = field.bits();
            final var supported = field.kind() == E57Field.Kind.FLOAT
                    || bits == BYTE_BITS || bits == BYTE_BITS * SHORT_BYTES;
            if (!supported) {
                throw new IllegalArgumentException("Unsupported E57 field " + field.name() + " of " + bits + " bits");
            }
            result[i] = bits / BYTE_BITS;
        }
        return result;
    }

    /**
     * Gets the number of records of a full packet.
     *
     * @param widths bytes per value of each field.
     * @return number of records.
     */
    private static int recordsPerPacket(final int[] widths) {
        var perRecord = 0;
        var widest = 0;
        for (final var width : widths) {
            perRecord += width;
            widest = Math.max(widest, width);
        }
        final var overhead = DATA_HEADER_LENGTH + SHORT_BYTES * widths.length + ALIGNMENT - 1;
        return Math.min((MAX_PACKET_LENGTH - overhead) / perRecord, MAX_STREAM_LENGTH / widest);
    }

    /**
     * Gets the length of a data packet.
     *
     * @param widths  bytes per value of each field.
     * @param records number of records in the packet.
     * @return length in bytes, a multiple of 4.
     */
    private static int packetLength(final int[] widths, final int records) {
        var length = DATA_HEADER_LENGTH + SHORT_BYTES * widths.length;
        for (final var width : widths) {
            length += records * width;
        }
        return (length + ALIGNMENT - 1) / ALIGNMENT * ALIGNMENT;
    }
}
