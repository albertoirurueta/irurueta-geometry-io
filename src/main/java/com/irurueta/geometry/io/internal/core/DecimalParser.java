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

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Parses numbers directly from the bytes of their text, with exactly the results of the JDK.
 * <p>
 * Each method returns the same value, or throws a {@link NumberFormatException}, as the corresponding method of
 * {@link Float}, {@link Double} or {@link Long} does for the same bytes decoded as UTF-8. No object is created for
 * the usual numbers: an optional sign and ASCII digits, with an optional point and exponent, whose mantissa is at most
 * 2^53 and whose decimal exponent is from -22 to 22 (integers that fit in a {@code long} for
 * {@link #parseLong(byte[], int, int)}). Any other text is decoded and given to the JDK.
 * <p>
 * It is implemented here because no irurueta dependency parses text.
 */
public final class DecimalParser {

    /**
     * Largest mantissa up to which all integers are exactly represented by a {@code double}.
     */
    public static final long MAX_EXACT_MANTISSA = 9_007_199_254_740_992L;

    /**
     * Largest power of ten that is exactly represented by a {@code double}.
     */
    public static final int MAX_EXACT_EXPONENT = 22;

    /**
     * Value from which the decimal exponent is no longer accumulated, to avoid overflow. Such numbers are left to
     * the JDK.
     */
    private static final int EXPONENT_CAP = 100_000;

    /**
     * Number of decimal digits per base.
     */
    private static final int RADIX = 10;

    /**
     * Number of bits of a {@code double} that do not fit in the mantissa of a {@code float}.
     */
    private static final int DROPPED_MANTISSA_BITS = 29;

    /**
     * Mask of the bits of a {@code double} that do not fit in the mantissa of a {@code float}.
     */
    private static final long DROPPED_MANTISSA_MASK = (1L << DROPPED_MANTISSA_BITS) - 1;

    /**
     * Dropped bits of a {@code double} that is exactly at the midpoint of two floats.
     */
    private static final long MIDPOINT_BITS = 1L << (DROPPED_MANTISSA_BITS - 1);

    /**
     * Powers of ten that are exactly represented by a {@code double}.
     */
    private static final double[] POWERS_OF_TEN = {
        1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18,
        1e19, 1e20, 1e21, 1e22
    };

    /**
     * Constructor.
     */
    private DecimalParser() {
    }

    /**
     * Parses a {@code float}.
     *
     * @param text   array containing the text.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @return same value as {@link Float#parseFloat(String)}.
     * @throws NumberFormatException     if the text is not a number.
     * @throws IndexOutOfBoundsException if the range is not within the array.
     */
    public static float parseFloat(final byte[] text, final int offset, final int length) {
        final var value = parseExact(text, offset, length);
        // a zero is only obtained from a zero mantissa, hence it is exact
        if (value == 0.0 || roundsToFloatOnce(Math.abs(value))) {
            return (float) value;
        }
        return Float.parseFloat(decode(text, offset, length));
    }

    /**
     * Parses a {@code double}.
     *
     * @param text   array containing the text.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @return same value as {@link Double#parseDouble(String)}.
     * @throws NumberFormatException     if the text is not a number.
     * @throws IndexOutOfBoundsException if the range is not within the array.
     */
    public static double parseDouble(final byte[] text, final int offset, final int length) {
        final var value = parseExact(text, offset, length);
        return Double.isNaN(value) ? Double.parseDouble(decode(text, offset, length)) : value;
    }

    /**
     * Parses a {@code long}.
     *
     * @param text   array containing the text.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @return same value as {@link Long#parseLong(String)}.
     * @throws NumberFormatException     if the text is not an integer that fits in a {@code long}.
     * @throws IndexOutOfBoundsException if the range is not within the array.
     */
    public static long parseLong(final byte[] text, final int offset, final int length) {
        Objects.checkFromIndexSize(offset, length, text.length);
        final var end = offset + length;
        var pos = offset;
        final var negative = pos < end && text[pos] == '-';
        if (negative || (pos < end && text[pos] == '+')) {
            pos++;
        }
        var valid = pos < end;
        // negative accumulation gives room for Long.MIN_VALUE
        var value = 0L;
        while (valid && pos < end) {
            final var digit = text[pos++] - '0';
            valid = digit >= 0 && digit < RADIX && value >= (Long.MIN_VALUE + digit) / RADIX;
            if (valid) {
                value = value * RADIX - digit;
            }
        }
        if (valid && (negative || value != Long.MIN_VALUE)) {
            return negative ? value : -value;
        }
        return Long.parseLong(decode(text, offset, length));
    }

    /**
     * Scales an exact mantissa by a power of ten. Both are exactly represented by a {@code double}, so the only
     * rounding is the one of the operation and the result is the closest {@code double} to the decimal number.
     *
     * @param mantissa mantissa, from 0 to {@link #MAX_EXACT_MANTISSA}.
     * @param exponent decimal exponent, from minus {@link #MAX_EXACT_EXPONENT} to {@link #MAX_EXACT_EXPONENT}.
     * @return mantissa multiplied by ten to the exponent.
     */
    public static double exactDouble(final long mantissa, final int exponent) {
        final var d = (double) mantissa;
        return exponent < 0 ? d / POWERS_OF_TEN[-exponent] : d * POWERS_OF_TEN[exponent];
    }

    /**
     * Checks whether casting to {@code float} a {@code double} that is the closest one to a decimal number gives the
     * closest {@code float} to that number. This is not guaranteed for values that are subnormal or out of range as a
     * {@code float}, or so close to the midpoint of two floats that rounding twice could differ from rounding once.
     *
     * @param value absolute value of the {@code double}.
     * @return true if the cast is safe.
     */
    public static boolean roundsToFloatOnce(final double value) {
        final var dropped = Double.doubleToRawLongBits(value) & DROPPED_MANTISSA_MASK;
        return value >= Float.MIN_NORMAL && value <= Float.MAX_VALUE
                && (dropped < MIDPOINT_BITS - 1 || dropped > MIDPOINT_BITS + 1);
    }

    /**
     * Parses a number that can be converted to the closest {@code double} with a single floating point operation.
     *
     * @param text   array containing the text.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @return value, or NaN if the text is not such a number.
     * @throws IndexOutOfBoundsException if the range is not within the array.
     */
    private static double parseExact(final byte[] text, final int offset, final int length) {
        Objects.checkFromIndexSize(offset, length, text.length);
        final var end = offset + length;
        var pos = offset;
        final var negative = pos < end && text[pos] == '-';
        if (negative || (pos < end && text[pos] == '+')) {
            pos++;
        }

        var mantissa = 0L;
        var digits = 0;
        var fractionDigits = 0;
        var point = false;
        while (pos < end) {
            final var c = text[pos];
            if (isDigit(c)) {
                mantissa = mantissa * RADIX + c - '0';
                if (mantissa > MAX_EXACT_MANTISSA) {
                    return Double.NaN;
                }
                digits++;
                if (point) {
                    fractionDigits++;
                }
            } else if (c == '.' && !point) {
                point = true;
            } else {
                break;
            }
            pos++;
        }
        if (digits == 0) {
            return Double.NaN;
        }

        var exponent = 0;
        if (pos < end) {
            if (text[pos] != 'e' && text[pos] != 'E') {
                return Double.NaN;
            }
            pos++;
            final var negativeExponent = pos < end && text[pos] == '-';
            if (negativeExponent || (pos < end && text[pos] == '+')) {
                pos++;
            }
            if (pos == end) {
                return Double.NaN;
            }
            while (pos < end) {
                if (!isDigit(text[pos]) || exponent >= EXPONENT_CAP) {
                    return Double.NaN;
                }
                exponent = exponent * RADIX + text[pos++] - '0';
            }
            if (negativeExponent) {
                exponent = -exponent;
            }
        }

        final var scale = exponent - fractionDigits;
        if (scale < -MAX_EXACT_EXPONENT || scale > MAX_EXACT_EXPONENT) {
            return Double.NaN;
        }
        final var value = exactDouble(mantissa, scale);
        return negative ? -value : value;
    }

    /**
     * Decodes the text of a number that is left to the JDK.
     *
     * @param text   array containing the text.
     * @param offset index of the first byte.
     * @param length number of bytes.
     * @return decoded text.
     */
    private static String decode(final byte[] text, final int offset, final int length) {
        return new String(text, offset, length, StandardCharsets.UTF_8);
    }

    /**
     * Checks whether a byte is an ASCII digit.
     *
     * @param c byte.
     * @return true if it is a digit.
     */
    private static boolean isDigit(final byte c) {
        return c >= '0' && c <= '9';
    }
}
