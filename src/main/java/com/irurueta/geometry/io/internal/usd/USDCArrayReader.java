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
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Reads the numeric arrays of a USDC (binary crate) layer and gives their numbers to a {@link USDAParser.ArraySink},
 * flattened and in the order in which a text layer has them: matrices by rows and quaternions with the real part first
 * (a crate layer stores i, j, k and the real part).
 * <p>
 * Arrays are read as versions 0.7.0 to 0.12.0 store them: a 64-bit element count followed by the raw elements or, for
 * integers and floating point numbers of 16 elements or more, by compressed data. The memory that is used does not
 * depend on the number of elements, except for the table of a compressed array of floating point numbers, which is
 * limited to {@link USDAParser#MAX_IN_MEMORY_ELEMENTS} entries.
 * <p>
 * A half is given as the {@code float} nearest to its decimal form of six significant digits, which is the one that
 * text has, so that it is the same number whether it is kept as a {@code float} or as a {@code double}.
 * <p>
 * Also reads single elements, i.e. the vectors, quaternions and matrices that are not inlined.
 */
final class USDCArrayReader {

    /**
     * Number of elements from which an array is compressed.
     */
    static final int MIN_COMPRESSED_COUNT = 16;

    /**
     * Code of compressed floating point numbers that are stored as integers.
     */
    private static final char CODE_INTEGERS = 'i';

    /**
     * Code of compressed floating point numbers that are stored as indexes of a table.
     */
    private static final char CODE_TABLE = 't';

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION_COMPONENTS = 4;

    /**
     * Number of components of vectors of two components and of matrices of 2 by 2.
     */
    private static final int TWO = 2;

    /**
     * Number of components of vectors of three components.
     */
    private static final int THREE = 3;

    /**
     * Number of components of vectors of four components and of a matrix of 2 by 2.
     */
    private static final int FOUR = 4;

    /**
     * Number of components of a matrix of 3 by 3.
     */
    private static final int MATRIX3_COMPONENTS = 9;

    /**
     * Number of components of a matrix of 4 by 4.
     */
    private static final int MATRIX4_COMPONENTS = 16;

    /**
     * Number of significant digits of a half in text.
     */
    private static final MathContext HALF_DIGITS = new MathContext(6, RoundingMode.HALF_EVEN);

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Beginning of the messages of invalid arrays.
     */
    private static final String INVALID = "Invalid array of a USDC layer: ";

    /**
     * Layer.
     */
    private final USDCInput input;

    /**
     * Constructor.
     *
     * @param input layer.
     */
    USDCArrayReader(final USDCInput input) {
        this.input = Objects.requireNonNull(input);
    }

    /**
     * Tells whether the arrays of a type can be read.
     *
     * @param type code of the type of the elements, see {@link USDCValueRep}.
     * @return true for {@code uchar}, integers, floating point numbers, {@code timecode}, vectors, matrices and
     * quaternions.
     */
    static boolean isSupported(final int type) {
        return componentKind(type) != null;
    }

    /**
     * Gets the number of numbers of an element.
     *
     * @param type code of a supported type.
     * @return number of components.
     */
    static int components(final int type) {
        return switch (type) {
            case USDCValueRep.TYPE_VEC2D, USDCValueRep.TYPE_VEC2F, USDCValueRep.TYPE_VEC2H,
                 USDCValueRep.TYPE_VEC2I -> TWO;
            case USDCValueRep.TYPE_VEC3D, USDCValueRep.TYPE_VEC3F, USDCValueRep.TYPE_VEC3H,
                 USDCValueRep.TYPE_VEC3I -> THREE;
            case USDCValueRep.TYPE_VEC4D, USDCValueRep.TYPE_VEC4F, USDCValueRep.TYPE_VEC4H,
                 USDCValueRep.TYPE_VEC4I, USDCValueRep.TYPE_MATRIX2D -> FOUR;
            case USDCValueRep.TYPE_QUATD, USDCValueRep.TYPE_QUATF, USDCValueRep.TYPE_QUATH -> QUATERNION_COMPONENTS;
            case USDCValueRep.TYPE_MATRIX3D -> MATRIX3_COMPONENTS;
            case USDCValueRep.TYPE_MATRIX4D -> MATRIX4_COMPONENTS;
            default -> 1;
        };
    }

    /**
     * Gets the number of rows of a matrix.
     *
     * @param type code of a supported type.
     * @return number of rows, which is also that of columns, or 1 for a type that is not a matrix.
     */
    static int rows(final int type) {
        return switch (type) {
            case USDCValueRep.TYPE_MATRIX2D -> TWO;
            case USDCValueRep.TYPE_MATRIX3D -> THREE;
            case USDCValueRep.TYPE_MATRIX4D -> FOUR;
            default -> 1;
        };
    }

    /**
     * Gets the number of elements of an array, checking that the layer can hold them when they are raw.
     *
     * @param rep value representation of an array of a supported type.
     * @return number of elements.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the representation or the array is not valid.
     */
    long count(final long rep) throws IOException, GeometryDataException {
        checkRepresentation(rep);
        final var position = USDCValueRep.payload(rep);
        if (position == 0) {
            return 0;
        }
        return readCount(input.cursor(position, input.length()), rep);
    }

    /**
     * Reads an array, giving each number of its elements to a sink: {@code integer} for integer types, and
     * {@code number} with a {@code float} for {@code half} and {@code float} or with a {@code double} for
     * {@code double} and {@code timecode}. The end of the array is not notified to the sink, which is left to the
     * caller.
     *
     * @param rep  value representation of an array of a supported type.
     * @param sink receives the numbers, or {@code null} to only check that the array is inside the layer.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the representation or the array is not valid.
     */
    void read(final long rep, final USDAParser.ArraySink sink) throws IOException, GeometryDataException {
        checkRepresentation(rep);
        final var position = USDCValueRep.payload(rep);
        if (position == 0) {
            return;
        }
        final var cursor = input.cursor(position, input.length());
        final var count = readCount(cursor, rep);
        final var type = USDCValueRep.type(rep);
        if (isCompressedData(rep, count)) {
            if (componentKind(type).isFloatingPoint()) {
                readCompressedNumbers(cursor, type, count, sink);
            } else {
                readCompressedIntegers(cursor, type, count, sink);
            }
        } else if (sink != null) {
            for (var i = 0L; i < count; i++) {
                readElement(cursor, type, sink);
            }
        }
    }

    /**
     * Gets the value of a half as text has it: the {@code float} nearest to its decimal form of six significant
     * digits.
     *
     * @param bits bits of the half.
     * @return its value.
     */
    static float halfValue(final short bits) {
        final var value = Float.float16ToFloat(bits);
        // zeros keep their sign, and values that are not finite have no decimal form
        if (value == 0.0f || !Float.isFinite(value)) {
            return value;
        }
        return BigDecimal.valueOf(value).round(HALF_DIGITS).floatValue();
    }

    /**
     * Reads the numbers of a raw element.
     *
     * @param cursor cursor at the element.
     * @param type   code of a supported type.
     * @param sink   receives the numbers.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the element is not inside the layer or a number cannot be represented.
     */
    void readElement(final USDCInput.Cursor cursor, final int type, final USDAParser.ArraySink sink)
            throws IOException, GeometryDataException {
        final var kind = componentKind(type);
        if (type == USDCValueRep.TYPE_QUATD || type == USDCValueRep.TYPE_QUATF || type == USDCValueRep.TYPE_QUATH) {
            // the real part is the last one in the layer and the first one in text
            final var imaginary = (QUATERNION_COMPONENTS - 1) * (long) kind.bytes;
            final var start = cursor.position();
            cursor.skip(imaginary);
            readComponent(cursor, kind, sink);
            final var end = cursor.position();
            cursor.seek(start);
            for (var i = 1; i < QUATERNION_COMPONENTS; i++) {
                readComponent(cursor, kind, sink);
            }
            cursor.seek(end);
            return;
        }
        final var components = components(type);
        for (var i = 0; i < components; i++) {
            readComponent(cursor, kind, sink);
        }
    }

    /**
     * Reads a number of a raw element.
     *
     * @param cursor cursor at the number.
     * @param kind   kind of the number.
     * @param sink   receives it.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if it is not inside the layer or it cannot be represented.
     */
    private static void readComponent(final USDCInput.Cursor cursor, final Kind kind,
                                      final USDAParser.ArraySink sink)
            throws IOException, GeometryDataException {
        switch (kind) {
            case UCHAR -> sink.integer(cursor.readByte() & BYTE_MASK);
            case INT -> sink.integer(cursor.readInt());
            case UINT -> sink.integer(Integer.toUnsignedLong(cursor.readInt()));
            case INT64 -> sink.integer(cursor.readLong());
            case UINT64 -> sink.integer(checkUnsigned(cursor.readLong()));
            case HALF -> sink.number(readHalf(cursor));
            case FLOAT -> sink.number(cursor.readFloat());
            default -> sink.number(cursor.readDouble());
        }
    }

    /**
     * Reads a half as a float.
     *
     * @param cursor cursor at the half.
     * @return its value.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if it is not inside the layer.
     */
    private static float readHalf(final USDCInput.Cursor cursor) throws IOException, GeometryDataException {
        final var low = cursor.readByte() & BYTE_MASK;
        final var high = cursor.readByte() & BYTE_MASK;
        return halfValue((short) (high << Byte.SIZE | low));
    }

    /**
     * Checks that an unsigned 64-bit integer fits in a {@code long}.
     *
     * @param value bits of the integer.
     * @return the integer.
     * @throws GeometryDataException if it does not fit.
     */
    private static long checkUnsigned(final long value) throws GeometryDataException {
        if (value < 0) {
            throw new GeometryDataException("Unsigned integer of a USDC layer over the limit: "
                    + Long.toUnsignedString(value));
        }
        return value;
    }

    /**
     * Gets the kind of the numbers of the elements of a type.
     *
     * @param type code of the type.
     * @return the kind, or {@code null} for a type that is not supported.
     */
    private static Kind componentKind(final int type) {
        return switch (type) {
            case USDCValueRep.TYPE_UCHAR -> Kind.UCHAR;
            case USDCValueRep.TYPE_INT, USDCValueRep.TYPE_VEC2I, USDCValueRep.TYPE_VEC3I,
                 USDCValueRep.TYPE_VEC4I -> Kind.INT;
            case USDCValueRep.TYPE_UINT -> Kind.UINT;
            case USDCValueRep.TYPE_INT64 -> Kind.INT64;
            case USDCValueRep.TYPE_UINT64 -> Kind.UINT64;
            case USDCValueRep.TYPE_HALF, USDCValueRep.TYPE_QUATH, USDCValueRep.TYPE_VEC2H,
                 USDCValueRep.TYPE_VEC3H, USDCValueRep.TYPE_VEC4H -> Kind.HALF;
            case USDCValueRep.TYPE_FLOAT, USDCValueRep.TYPE_QUATF, USDCValueRep.TYPE_VEC2F,
                 USDCValueRep.TYPE_VEC3F, USDCValueRep.TYPE_VEC4F -> Kind.FLOAT;
            case USDCValueRep.TYPE_DOUBLE, USDCValueRep.TYPE_TIMECODE, USDCValueRep.TYPE_QUATD,
                 USDCValueRep.TYPE_VEC2D, USDCValueRep.TYPE_VEC3D, USDCValueRep.TYPE_VEC4D,
                 USDCValueRep.TYPE_MATRIX2D, USDCValueRep.TYPE_MATRIX3D, USDCValueRep.TYPE_MATRIX4D -> Kind.DOUBLE;
            default -> null;
        };
    }

    /**
     * Tells whether arrays of a type can be compressed.
     *
     * @param type code of the type.
     * @return true for integers of 32 and 64 bits, {@code half}, {@code float} and {@code double}.
     */
    private static boolean isCompressible(final int type) {
        return switch (type) {
            case USDCValueRep.TYPE_INT, USDCValueRep.TYPE_UINT, USDCValueRep.TYPE_INT64, USDCValueRep.TYPE_UINT64,
                 USDCValueRep.TYPE_HALF, USDCValueRep.TYPE_FLOAT, USDCValueRep.TYPE_DOUBLE -> true;
            default -> false;
        };
    }

    /**
     * Tells whether the elements of an array are compressed. An array that is too short to be compressed has raw
     * elements even if its representation says that it is.
     *
     * @param rep   value representation.
     * @param count number of elements.
     * @return true if they are compressed.
     */
    private static boolean isCompressedData(final long rep, final long count) {
        return USDCValueRep.isCompressed(rep) && count >= MIN_COMPRESSED_COUNT;
    }

    /**
     * Checks that a value representation is of an array that can be read.
     *
     * @param rep value representation.
     * @throws GeometryDataException if it is not.
     */
    private static void checkRepresentation(final long rep) throws GeometryDataException {
        final var type = USDCValueRep.type(rep);
        if (!USDCValueRep.isArray(rep) || USDCValueRep.isInlined(rep) || USDCValueRep.isArrayEdit(rep)
                || !isSupported(type) || USDCValueRep.isCompressed(rep) && !isCompressible(type)) {
            throw new GeometryDataException(INVALID + "wrong value representation 0x" + Long.toHexString(rep));
        }
    }

    /**
     * Reads the number of elements of an array and checks it: raw elements must fit in the rest of the layer.
     *
     * @param cursor cursor at the count.
     * @param rep    value representation of the array.
     * @return number of elements.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the count is not valid.
     */
    private long readCount(final USDCInput.Cursor cursor, final long rep)
            throws IOException, GeometryDataException {
        final var count = cursor.readLong();
        final var type = USDCValueRep.type(rep);
        final var elementBytes = (long) components(type) * componentKind(type).bytes;
        if (count < 0 || !isCompressedData(rep, count) && count > cursor.remaining() / elementBytes) {
            throw new GeometryDataException(INVALID + "wrong number of elements " + Long.toUnsignedString(count));
        }
        return count;
    }

    /**
     * Reads the size of a block of compressed integers and gets a decoder of it. The cursor is moved after the block.
     *
     * @param cursor cursor at the size.
     * @param count  number of integers.
     * @param wide   true for 64-bit integers.
     * @param decode true to get a decoder, false to only check the block.
     * @return the decoder, or {@code null} when it is not asked for.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the block is not valid.
     */
    private USDCIntegerDecoder integerBlock(final USDCInput.Cursor cursor, final long count, final boolean wide,
                                            final boolean decode) throws IOException, GeometryDataException {
        final var size = cursor.readLong();
        final var position = cursor.position();
        // a negative size or one over the rest of the layer is rejected here
        cursor.skip(size);
        USDCIntegerDecoder.checkCount(count, size, wide ? Long.BYTES : Integer.BYTES);
        return decode ? new USDCIntegerDecoder(input, position, size, count, wide) : null;
    }

    /**
     * Reads a compressed array of integers.
     *
     * @param cursor cursor at the compressed size.
     * @param type   code of the type.
     * @param count  number of elements.
     * @param sink   receives the numbers, or {@code null} to only check the array.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readCompressedIntegers(final USDCInput.Cursor cursor, final int type, final long count,
                                        final USDAParser.ArraySink sink) throws IOException, GeometryDataException {
        final var wide = type == USDCValueRep.TYPE_INT64 || type == USDCValueRep.TYPE_UINT64;
        final var decoder = integerBlock(cursor, count, wide, sink != null);
        if (decoder == null) {
            return;
        }
        for (var i = 0L; i < count; i++) {
            final var value = decoder.nextLong();
            final long number = switch (type) {
                case USDCValueRep.TYPE_UINT -> Integer.toUnsignedLong((int) value);
                case USDCValueRep.TYPE_UINT64 -> checkUnsigned(value);
                default -> value;
            };
            sink.integer(number);
        }
    }

    /**
     * Reads a compressed array of floating point numbers, coded as integers or as indexes of a table.
     *
     * @param cursor cursor at the code.
     * @param type   code of the type.
     * @param count  number of elements.
     * @param sink   receives the numbers, or {@code null} to only check the array, except its indexes.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readCompressedNumbers(final USDCInput.Cursor cursor, final int type, final long count,
                                       final USDAParser.ArraySink sink) throws IOException, GeometryDataException {
        final var code = (char) (cursor.readByte() & BYTE_MASK);
        switch (code) {
            case CODE_INTEGERS -> readNumbersAsIntegers(cursor, type, count, sink);
            case CODE_TABLE -> readNumbersWithTable(cursor, type, count, sink);
            default -> throw new GeometryDataException(INVALID + "unknown compression code " + (int) code);
        }
    }

    /**
     * Reads floating point numbers that are stored as 32-bit integers.
     *
     * @param cursor cursor after the code.
     * @param type   code of the type.
     * @param count  number of elements.
     * @param sink   receives the numbers, or {@code null} to only check the array.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readNumbersAsIntegers(final USDCInput.Cursor cursor, final int type, final long count,
                                       final USDAParser.ArraySink sink) throws IOException, GeometryDataException {
        final var decoder = integerBlock(cursor, count, false, sink != null);
        if (decoder == null) {
            return;
        }
        for (var i = 0L; i < count; i++) {
            final var value = decoder.nextInt();
            if (type == USDCValueRep.TYPE_DOUBLE) {
                sink.number((double) value);
            } else {
                sink.number((float) value);
            }
        }
    }

    /**
     * Reads floating point numbers that are stored as indexes of a table of values.
     *
     * @param cursor cursor after the code.
     * @param type   code of the type.
     * @param count  number of elements.
     * @param sink   receives the numbers, or {@code null} to only check the array, except its indexes.
     * @throws IOException           if the file cannot be read.
     * @throws GeometryDataException if the array is not valid.
     */
    private void readNumbersWithTable(final USDCInput.Cursor cursor, final int type, final long count,
                                      final USDAParser.ArraySink sink) throws IOException, GeometryDataException {
        final var size = Integer.toUnsignedLong(cursor.readInt());
        final var kind = componentKind(type);
        if (size > count || size > USDAParser.MAX_IN_MEMORY_ELEMENTS || size > cursor.remaining() / kind.bytes) {
            throw new GeometryDataException(INVALID + "wrong size of the table of values " + size);
        }
        if (sink == null) {
            cursor.skip(size * kind.bytes);
            integerBlock(cursor, count, false, false);
            return;
        }
        final var table = new double[(int) size];
        for (var i = 0; i < table.length; i++) {
            table[i] = switch (kind) {
                case HALF -> readHalf(cursor);
                case FLOAT -> cursor.readFloat();
                default -> cursor.readDouble();
            };
        }
        final var decoder = integerBlock(cursor, count, false, true);
        for (var i = 0L; i < count; i++) {
            final var index = Integer.toUnsignedLong(decoder.nextInt());
            if (index >= table.length) {
                throw new GeometryDataException(INVALID + "wrong index " + index + " of a table of "
                        + table.length + " values");
            }
            if (type == USDCValueRep.TYPE_DOUBLE) {
                sink.number(table[(int) index]);
            } else {
                sink.number((float) table[(int) index]);
            }
        }
    }

    /**
     * Kinds of the numbers of the elements.
     */
    private enum Kind {

        /**
         * Unsigned 8-bit integer.
         */
        UCHAR(Byte.BYTES),

        /**
         * 32-bit integer.
         */
        INT(Integer.BYTES),

        /**
         * Unsigned 32-bit integer.
         */
        UINT(Integer.BYTES),

        /**
         * 64-bit integer.
         */
        INT64(Long.BYTES),

        /**
         * Unsigned 64-bit integer.
         */
        UINT64(Long.BYTES),

        /**
         * 16-bit floating point number.
         */
        HALF(Short.BYTES),

        /**
         * 32-bit floating point number.
         */
        FLOAT(Float.BYTES),

        /**
         * 64-bit floating point number.
         */
        DOUBLE(Double.BYTES);

        /**
         * Number of bytes of a number.
         */
        private final int bytes;

        /**
         * Constructor.
         *
         * @param bytes number of bytes of a number.
         */
        Kind(final int bytes) {
            this.bytes = bytes;
        }

        /**
         * Tells whether numbers of this kind are floating point numbers.
         *
         * @return true if they are.
         */
        private boolean isFloatingPoint() {
            return this == HALF || this == FLOAT || this == DOUBLE;
        }
    }
}
