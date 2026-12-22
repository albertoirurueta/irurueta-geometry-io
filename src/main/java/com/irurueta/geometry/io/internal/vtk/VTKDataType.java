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

import java.nio.ByteBuffer;
import java.util.Locale;

/**
 * Numeric types of the arrays of VTK files, in the two encodings: the names of the legacy format ({@code .vtk},
 * for example {@code unsigned_char}) and those of the XML format ({@code .vtp}, for example {@code UInt8}). Each type
 * has its size in bytes and methods to read a value from a buffer (in the byte order of the buffer) and from the
 * text of an ASCII file.
 * <p>
 * Legacy names that are accepted by {@link #fromLegacyName(String)} besides the ones of the constants:
 * {@code vtkIdType} (which the legacy format writes as an {@code int}), {@code vtktypeint8}, {@code vtktypeuint8},
 * {@code vtktypeint16}, {@code vtktypeuint16}, {@code vtktypeint32}, {@code vtktypeuint32}, {@code vtktypeint64},
 * {@code vtktypeuint64}, {@code vtktypefloat32} and {@code vtktypefloat64}, and {@code unsigned char} style names
 * with the underscore. {@code long} is read as 64 bits. The type {@code string} is not numeric and is not here.
 */
enum VTKDataType {

    /**
     * Bit. The legacy format packs 8 values in each byte, most significant bit first. It has no XML name.
     */
    BIT("bit", null, 1, false, false),

    /**
     * Signed 8-bit integer.
     */
    CHAR("char", "Int8", Byte.BYTES, true, false),

    /**
     * Unsigned 8-bit integer.
     */
    UNSIGNED_CHAR("unsigned_char", "UInt8", Byte.BYTES, false, false),

    /**
     * Signed 16-bit integer.
     */
    SHORT("short", "Int16", Short.BYTES, true, false),

    /**
     * Unsigned 16-bit integer.
     */
    UNSIGNED_SHORT("unsigned_short", "UInt16", Short.BYTES, false, false),

    /**
     * Signed 32-bit integer.
     */
    INT("int", "Int32", Integer.BYTES, true, false),

    /**
     * Unsigned 32-bit integer.
     */
    UNSIGNED_INT("unsigned_int", "UInt32", Integer.BYTES, false, false),

    /**
     * Signed 64-bit integer.
     */
    LONG("long", "Int64", Long.BYTES, true, false),

    /**
     * Unsigned 64-bit integer.
     */
    UNSIGNED_LONG("unsigned_long", "UInt64", Long.BYTES, false, false),

    /**
     * 32-bit floating point.
     */
    FLOAT("float", "Float32", Float.BYTES, true, true),

    /**
     * 64-bit floating point.
     */
    DOUBLE("double", "Float64", Double.BYTES, true, true);

    /**
     * Mask to get an unsigned byte.
     */
    private static final long UNSIGNED_BYTE_MASK = 0xFFL;

    /**
     * Mask to get an unsigned short.
     */
    private static final long UNSIGNED_SHORT_MASK = 0xFFFFL;

    /**
     * Mask to get an unsigned integer.
     */
    private static final long UNSIGNED_INT_MASK = 0xFFFFFFFFL;

    /**
     * Factor of the halving used to convert unsigned 64-bit integers.
     */
    private static final double TWO = 2.0;

    /**
     * Name in the legacy format.
     */
    private final String legacyName;

    /**
     * Name in the XML format, or {@code null}.
     */
    private final String xmlName;

    /**
     * Size in bytes.
     */
    private final int size;

    /**
     * True if the values can be negative.
     */
    private final boolean signed;

    /**
     * True if the values are floating point.
     */
    private final boolean floatingPoint;

    /**
     * Constructor.
     *
     * @param legacyName    name in the legacy format.
     * @param xmlName       name in the XML format, or {@code null}.
     * @param size          size in bytes.
     * @param signed        true if the values can be negative.
     * @param floatingPoint true if the values are floating point.
     */
    VTKDataType(final String legacyName, final String xmlName, final int size, final boolean signed,
                final boolean floatingPoint) {
        this.legacyName = legacyName;
        this.xmlName = xmlName;
        this.size = size;
        this.signed = signed;
        this.floatingPoint = floatingPoint;
    }

    /**
     * Finds a type by its name in the legacy format, ignoring case. See the class description for the aliases.
     *
     * @param name name of the type.
     * @return the type, or {@code null} if the name is not a numeric type.
     */
    static VTKDataType fromLegacyName(final String name) {
        if (name == null) {
            return null;
        }
        final var lower = name.toLowerCase(Locale.ROOT).replace(' ', '_');
        for (final var type : values()) {
            if (type.legacyName.equals(lower)) {
                return type;
            }
        }
        return switch (lower) {
            case "vtkidtype", "vtktypeint32" -> INT;
            case "vtktypeint8" -> CHAR;
            case "vtktypeuint8" -> UNSIGNED_CHAR;
            case "vtktypeint16" -> SHORT;
            case "vtktypeuint16" -> UNSIGNED_SHORT;
            case "vtktypeuint32" -> UNSIGNED_INT;
            case "vtktypeint64" -> LONG;
            case "vtktypeuint64" -> UNSIGNED_LONG;
            case "vtktypefloat32" -> FLOAT;
            case "vtktypefloat64" -> DOUBLE;
            default -> null;
        };
    }

    /**
     * Finds a type by its name in the XML format ({@code Int8}, {@code UInt8}, ..., {@code Float32},
     * {@code Float64}).
     *
     * @param name name of the type.
     * @return the type, or {@code null} if the name is not a numeric type.
     */
    static VTKDataType fromXmlName(final String name) {
        for (final var type : values()) {
            if (type.xmlName != null && type.xmlName.equals(name)) {
                return type;
            }
        }
        return null;
    }

    /**
     * Gets the name in the legacy format.
     *
     * @return name, in lower case.
     */
    String getLegacyName() {
        return legacyName;
    }

    /**
     * Gets the name in the XML format.
     *
     * @return name, or {@code null} for {@link #BIT}.
     */
    String getXmlName() {
        return xmlName;
    }

    /**
     * Gets the size of a value in bytes. For {@link #BIT} it is 1, but 8 values share one byte in the legacy format.
     *
     * @return size in bytes.
     */
    int getSize() {
        return size;
    }

    /**
     * Indicates whether values can be negative.
     *
     * @return true for signed integers and floating point types.
     */
    boolean isSigned() {
        return signed;
    }

    /**
     * Indicates whether values are floating point.
     *
     * @return true for {@link #FLOAT} and {@link #DOUBLE}.
     */
    boolean isFloatingPoint() {
        return floatingPoint;
    }

    /**
     * Reads the next value of this type from a buffer, with its byte order, advancing its position.
     * {@link #UNSIGNED_LONG} values over 2<sup>63</sup> are converted as unsigned, with rounding.
     *
     * @param buffer buffer to read. It needs at least {@link #getSize()} bytes remaining.
     * @return the value.
     * @throws java.nio.BufferUnderflowException if there are not enough bytes.
     */
    double readDouble(final ByteBuffer buffer) {
        return switch (this) {
            case FLOAT -> buffer.getFloat();
            case DOUBLE -> buffer.getDouble();
            case UNSIGNED_LONG -> unsignedToDouble(buffer.getLong());
            default -> readLong(buffer);
        };
    }

    /**
     * Reads the next value of this type from a buffer, with its byte order, advancing its position. Floating point
     * values are truncated. The bits of an {@link #UNSIGNED_LONG} over 2<sup>63</sup> are returned as they are.
     *
     * @param buffer buffer to read. It needs at least {@link #getSize()} bytes remaining.
     * @return the value.
     * @throws java.nio.BufferUnderflowException if there are not enough bytes.
     */
    long readLong(final ByteBuffer buffer) {
        return switch (this) {
            case BIT, UNSIGNED_CHAR -> buffer.get() & UNSIGNED_BYTE_MASK;
            case CHAR -> buffer.get();
            case SHORT -> buffer.getShort();
            case UNSIGNED_SHORT -> buffer.getShort() & UNSIGNED_SHORT_MASK;
            case INT -> buffer.getInt();
            case UNSIGNED_INT -> buffer.getInt() & UNSIGNED_INT_MASK;
            case LONG, UNSIGNED_LONG -> buffer.getLong();
            case FLOAT -> (long) buffer.getFloat();
            case DOUBLE -> (long) buffer.getDouble();
        };
    }

    /**
     * Parses a value written as text (ASCII encoding).
     *
     * @param token text of the value.
     * @return the value.
     * @throws NumberFormatException if the text is not a number.
     */
    double parseDouble(final String token) {
        if (floatingPoint) {
            return Double.parseDouble(token);
        }
        if (this == UNSIGNED_LONG) {
            return unsignedToDouble(Long.parseUnsignedLong(token));
        }
        return parseLong(token);
    }

    /**
     * Parses an integer value written as text (ASCII encoding). Floating point types are truncated.
     *
     * @param token text of the value.
     * @return the value. The bits of an {@link #UNSIGNED_LONG} over 2<sup>63</sup> are returned as they are.
     * @throws NumberFormatException if the text is not a number.
     */
    long parseLong(final String token) {
        if (floatingPoint) {
            return (long) Double.parseDouble(token);
        }
        if (this == UNSIGNED_LONG) {
            return Long.parseUnsignedLong(token);
        }
        return Long.parseLong(token);
    }

    /**
     * Converts the bits of an unsigned 64-bit integer to a double.
     *
     * @param bits bits of the integer.
     * @return the value.
     */
    private static double unsignedToDouble(final long bits) {
        if (bits >= 0) {
            return bits;
        }
        return ((bits >>> 1) | (bits & 1L)) * TWO;
    }
}
