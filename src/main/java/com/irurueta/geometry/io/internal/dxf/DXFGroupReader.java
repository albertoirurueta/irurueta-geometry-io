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
package com.irurueta.geometry.io.internal.dxf;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Reads the groups (a numeric group code and a value) of a DXF file, in its text encoding (pairs of lines) or in its
 * binary encoding. The encoding is detected from the sentinel {@code AutoCAD Binary DXF} followed by CR, LF, SUB and
 * NUL, and in the binary encoding the codes have 1 byte (up to release 12) or 2 bytes, which is detected from the
 * first group (the second byte of a code of 2 bytes is at most 4, while in a file with codes of 1 byte it starts
 * the value, as the {@code S} of {@code SECTION}). The type of a value is
 * given by the range of its code, so that binary values are decoded as strings (NUL terminated), 16-bit, 32-bit and
 * 64-bit integers (little endian), doubles, bytes (flags) or chunks of binary data (skipped). Text values are kept as
 * text and are converted when they are requested. Strings are decoded as UTF-8.
 * <p>
 * Usage: call {@link #next()} until it returns {@code false} and read the current group with {@link #getCode()}
 * and the getter of the type of the code. Memory does not depend on the size of the file.
 */
public final class DXFGroupReader {

    /**
     * Sentinel of the binary encoding.
     */
    static final byte[] SENTINEL = "AutoCAD Binary DXF\r\n\u001a\0".getBytes(StandardCharsets.ISO_8859_1);

    /**
     * Shift that gives the maximum number of bytes of a string of a binary file.
     */
    static final int MAX_STRING_SHIFT = 20;

    /**
     * Maximum number of bytes of a string of a binary file.
     */
    static final int MAX_STRING_BYTES = 1 << MAX_STRING_SHIFT;

    /**
     * Code that, in the files with 1 byte codes, announces a code of 2 bytes.
     */
    private static final int EXTENDED_CODE = 255;

    /**
     * Maximum value of the second byte of a code of 2 bytes (the codes do not exceed 1071). In a file with codes of 1
     * byte the second byte of the first group is the start of its value, which is greater.
     */
    private static final int MAX_WIDE_HIGH_BYTE = 7;

    /**
     * Start of the messages about a value.
     */
    private static final String VALUE_MESSAGE = "DXF value of the group ";

    /**
     * Number of bytes of the largest fixed size value.
     */
    private static final int MAX_FIXED_BYTES = 8;

    /**
     * Initial size of the buffer of strings.
     */
    private static final int INITIAL_STRING_BYTES = 256;

    /**
     * Number of bytes of a 16-bit integer.
     */
    private static final int SHORT_BYTES = 2;

    /**
     * Number of bytes of a 32-bit integer.
     */
    private static final int INT_BYTES = 4;

    /**
     * Type of the values that are strings.
     */
    private static final int STRING = 0;

    /**
     * Type of the values that are doubles.
     */
    private static final int DOUBLE = 1;

    /**
     * Type of the values that are 16-bit integers.
     */
    private static final int SHORT = 2;

    /**
     * Type of the values that are 32-bit integers.
     */
    private static final int INT = 3;

    /**
     * Type of the values that are 64-bit integers.
     */
    private static final int LONG = 4;

    /**
     * Type of the values that are one byte (flags).
     */
    private static final int BYTE = 5;

    /**
     * Type of the values that are chunks of binary data.
     */
    private static final int CHUNK = 6;

    /**
     * Ranges of group codes (first, last and type) whose values are not strings.
     */
    private static final int[][] RANGES = {
        {10, 59, DOUBLE}, {60, 79, SHORT}, {90, 99, INT}, {110, 149, DOUBLE}, {160, 169, LONG}, {170, 179, SHORT},
        {210, 239, DOUBLE}, {270, 289, SHORT}, {290, 299, BYTE}, {310, 319, CHUNK}, {370, 389, SHORT},
        {400, 409, SHORT}, {420, 429, INT}, {440, 459, INT}, {460, 469, DOUBLE}, {1010, 1059, DOUBLE},
        {1060, 1070, SHORT}, {1071, 1071, INT}
    };

    /**
     * Type of the value of each group code, up to the last code of {@link #RANGES}.
     */
    private static final byte[] TYPES = new byte[RANGES[RANGES.length - 1][1] + 1];

    static {
        for (final var range : RANGES) {
            Arrays.fill(TYPES, range[0], range[1] + 1, (byte) range[2]);
        }
    }

    /**
     * File access to the file.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * Whether the file has the binary encoding.
     */
    private final boolean binary;

    /**
     * Whether the codes of the binary encoding have 2 bytes.
     */
    private final boolean wideCodes;

    /**
     * Buffer of the fixed size values of the binary encoding.
     */
    private final ByteBuffer fixed = ByteBuffer.allocate(MAX_FIXED_BYTES).order(ByteOrder.LITTLE_ENDIAN);

    /**
     * Buffer of the strings of the binary encoding.
     */
    private byte[] stringBytes = new byte[INITIAL_STRING_BYTES];

    /**
     * Code of the current group.
     */
    private int code;

    /**
     * Text of the value of the current group, or {@code null} for numeric values of a binary file.
     */
    private String text;

    /**
     * Integer value of the current group of a binary file.
     */
    private long longValue;

    /**
     * Double value of the current group of a binary file.
     */
    private double doubleValue;

    /**
     * Constructor. Detects the encoding and leaves the file access at the first group.
     *
     * @param fileAccess file access to the file.
     * @throws IOException if an I/O error occurs.
     */
    public DXFGroupReader(final AbstractFileAccess fileAccess) throws IOException {
        this.fileAccess = fileAccess;
        fileAccess.seek(0);
        final var head = new byte[SENTINEL.length];
        final var length = fileAccess.read(head, 0, head.length);
        if (length == head.length && Arrays.equals(head, SENTINEL)) {
            binary = true;
            final var start = fileAccess.getPosition();
            final var first = fileAccess.read();
            final var second = fileAccess.read();
            wideCodes = first != EXTENDED_CODE && second >= 0 && second <= MAX_WIDE_HIGH_BYTE;
            fileAccess.seek(start);
        } else {
            binary = false;
            wideCodes = false;
            fileAccess.seek(0);
        }
    }

    /**
     * Gets the type of the values of a group code.
     *
     * @param groupCode group code.
     * @return {@link #STRING}, {@link #DOUBLE}, {@link #SHORT}, {@link #INT}, {@link #LONG}, {@link #BYTE} or
     * {@link #CHUNK}.
     */
    static int typeOf(final int groupCode) {
        return groupCode >= 0 && groupCode < TYPES.length ? TYPES[groupCode] : STRING;
    }

    /**
     * Indicates whether the file has the binary encoding.
     *
     * @return true if the encoding is binary.
     */
    boolean isBinary() {
        return binary;
    }

    /**
     * Indicates whether the codes of the binary encoding have 2 bytes.
     *
     * @return true if the codes have 2 bytes; always false for the text encoding.
     */
    boolean hasWideCodes() {
        return wideCodes;
    }

    /**
     * Gets the position of the file access in the file.
     *
     * @return position in bytes.
     * @throws IOException if an I/O error occurs.
     */
    long getPosition() throws IOException {
        return fileAccess.getPosition();
    }

    /**
     * Reads the next group.
     *
     * @return true if a group was read, false at the end of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated or malformed.
     */
    boolean next() throws IOException, GeometryDataException {
        return binary ? nextBinary() : nextText();
    }

    /**
     * Gets the code of the current group.
     *
     * @return group code.
     */
    int getCode() {
        return code;
    }

    /**
     * Gets the value of the current group as text.
     *
     * @return value, without line terminator. Numbers of a binary file are formatted.
     */
    String getString() {
        if (text != null) {
            return text;
        }
        return typeOf(code) == DOUBLE ? Double.toString(doubleValue) : Long.toString(longValue);
    }

    /**
     * Gets the value of the current group as a double.
     *
     * @return value.
     * @throws GeometryDataException if a text value is not a number.
     */
    double getDouble() throws GeometryDataException {
        if (text == null) {
            return typeOf(code) == DOUBLE ? doubleValue : (double) longValue;
        }
        try {
            return Double.parseDouble(text.trim());
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(VALUE_MESSAGE + code + " is not a number: " + text, e);
        }
    }

    /**
     * Gets the value of the current group as a long.
     *
     * @return value.
     * @throws GeometryDataException if a text value is not an integer.
     */
    long getLong() throws GeometryDataException {
        if (text == null) {
            return typeOf(code) == DOUBLE ? (long) doubleValue : longValue;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(VALUE_MESSAGE + code + " is not an integer: " + text, e);
        }
    }

    /**
     * Gets the value of the current group as an int.
     *
     * @return value, saturated to the range of an int.
     * @throws GeometryDataException if a text value is not an integer.
     */
    int getInt() throws GeometryDataException {
        return (int) Math.max(Integer.MIN_VALUE, Math.min(Integer.MAX_VALUE, getLong()));
    }

    /**
     * Reads the next group of a text file.
     *
     * @return true if a group was read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated or malformed.
     */
    private boolean nextText() throws IOException, GeometryDataException {
        var line = fileAccess.readLine();
        while (line != null && line.isBlank()) {
            line = fileAccess.readLine();
        }
        if (line == null) {
            return false;
        }
        try {
            code = Integer.parseInt(line.trim());
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("DXF group code is not an integer: " + line, e);
        }
        final var value = fileAccess.readLine();
        if (value == null) {
            throw new GeometryDataException("DXF file is truncated: the group " + code + " has no value");
        }
        text = value;
        return true;
    }

    /**
     * Reads the next group of a binary file.
     *
     * @return true if a group was read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is truncated.
     */
    private boolean nextBinary() throws IOException, GeometryDataException {
        final var first = fileAccess.read();
        if (first < 0) {
            return false;
        }
        if (wideCodes) {
            code = first | (readByte() << Byte.SIZE);
        } else if (first == EXTENDED_CODE) {
            fill(SHORT_BYTES);
            code = Short.toUnsignedInt(fixed.getShort(0));
        } else {
            code = first;
        }
        text = null;
        switch (typeOf(code)) {
            case DOUBLE -> {
                fill(MAX_FIXED_BYTES);
                doubleValue = fixed.getDouble(0);
            }
            case SHORT -> {
                fill(SHORT_BYTES);
                longValue = fixed.getShort(0);
            }
            case INT -> {
                fill(INT_BYTES);
                longValue = fixed.getInt(0);
            }
            case LONG -> {
                fill(MAX_FIXED_BYTES);
                longValue = fixed.getLong(0);
            }
            case BYTE -> longValue = readByte();
            case CHUNK -> skipChunk(readByte());
            default -> text = readString();
        }
        return true;
    }

    /**
     * Reads a byte that must exist.
     *
     * @return unsigned value of the byte.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private int readByte() throws IOException, GeometryDataException {
        final var value = fileAccess.read();
        if (value < 0) {
            throw truncated();
        }
        return value;
    }

    /**
     * Reads bytes into the buffer of fixed size values, starting at its first position.
     *
     * @param count number of bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private void fill(final int count) throws IOException, GeometryDataException {
        final var array = fixed.array();
        var done = 0;
        while (done < count) {
            final var read = fileAccess.read(array, done, count - done);
            if (read <= 0) {
                throw truncated();
            }
            done += read;
        }
    }

    /**
     * Skips the bytes of a chunk of binary data.
     *
     * @param length number of bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private void skipChunk(final int length) throws IOException, GeometryDataException {
        for (var i = 0; i < length; i++) {
            readByte();
        }
    }

    /**
     * Reads a NUL terminated string.
     *
     * @return string.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends or the string is too long.
     */
    private String readString() throws IOException, GeometryDataException {
        var length = 0;
        var value = readByte();
        while (value != 0) {
            if (length >= MAX_STRING_BYTES) {
                throw new GeometryDataException("DXF string is too long");
            }
            if (length == stringBytes.length) {
                stringBytes = Arrays.copyOf(stringBytes, length * 2);
            }
            stringBytes[length++] = (byte) value;
            value = readByte();
        }
        return new String(stringBytes, 0, length, StandardCharsets.UTF_8);
    }

    /**
     * Creates the exception of a truncated file.
     *
     * @return exception.
     */
    private static GeometryDataException truncated() {
        return new GeometryDataException("DXF file is truncated");
    }
}
