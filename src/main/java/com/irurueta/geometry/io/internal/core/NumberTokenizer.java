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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;

/**
 * Splits text, received in pieces of any size, into numbers that are given to a {@link Sink}.
 * <p>
 * A number cut between two pieces is joined. Numbers are separated by white space (any character up to the space)
 * and, if requested, by commas (VRML). A token with only digits and an optional sign that fits in a {@code long}
 * is given as {@code long} (so {@code -0} is the {@code long} 0); any other valid token is given as {@code double}:
 * decimals, exponents, {@code nan}, {@code inf} and {@code infinity} (any case, optional sign, as VTK writes them).
 * <p>
 * No {@link String} is created for integers and for decimals that can be converted exactly with a single floating
 * point operation (at most 15 to 18 significant digits and a decimal exponent from -22 to 22); other decimals fall
 * back on {@link Double#parseDouble(String)}, so results always equal it.
 * <p>
 * This class is not thread safe.
 */
public final class NumberTokenizer {

    /**
     * Maximum number of characters of a number.
     */
    static final int MAX_TOKEN_LENGTH = 512;

    /**
     * Greatest power of ten that is exactly representable as a {@code double}.
     */
    private static final int MAX_EXACT_POWER = 22;

    /**
     * Number of bits of the significand of a {@code double}.
     */
    private static final int MANTISSA_BITS = 53;

    /**
     * Greatest integer that is exactly representable as a {@code double}.
     */
    private static final long MAX_EXACT_MANTISSA = 1L << MANTISSA_BITS;

    /**
     * Maximum number of significant digits accumulated in a {@code long} mantissa.
     */
    private static final int MAX_MANTISSA_DIGITS = 18;

    /**
     * Value from which the decimal exponent is no longer accumulated, to avoid overflow.
     */
    private static final int EXPONENT_CAP = 100_000;

    /**
     * Number of decimal digits per base.
     */
    private static final int RADIX = 10;

    /**
     * Maximum number of characters of a malformed number included in the message of the exception.
     */
    private static final int MAX_MESSAGE_TOKEN = 100;

    /**
     * Length of the text {@code nan}.
     */
    private static final int NAN_LENGTH = 3;

    /**
     * Long spelling of infinity, in lower case.
     */
    private static final String INFINITY = "infinity";

    /**
     * Powers of ten that are exactly representable as a {@code double}.
     */
    private static final double[] POWERS_OF_TEN = {
        1e0, 1e1, 1e2, 1e3, 1e4, 1e5, 1e6, 1e7, 1e8, 1e9, 1e10, 1e11, 1e12, 1e13, 1e14, 1e15, 1e16, 1e17, 1e18,
        1e19, 1e20, 1e21, 1e22
    };

    /**
     * Receiver of the numbers.
     */
    private final Sink sink;

    /**
     * Indicates whether a comma is a separator.
     */
    private final boolean commaSeparator;

    /**
     * Characters of the number being read.
     */
    private final char[] token = new char[MAX_TOKEN_LENGTH];

    /**
     * Number of characters in {@link #token}.
     */
    private int length;

    /**
     * Constructor.
     *
     * @param sink           receiver of the numbers.
     * @param commaSeparator true if a comma separates numbers like white space does, false if it is an error.
     */
    public NumberTokenizer(final Sink sink, final boolean commaSeparator) {
        this.sink = sink;
        this.commaSeparator = commaSeparator;
    }

    /**
     * Consumes a piece of text.
     *
     * @param chars  array containing the text.
     * @param offset index of the first character.
     * @param count  number of characters.
     * @throws GeometryDataException if a number is malformed or longer than {@link #MAX_TOKEN_LENGTH}, or the sink
     *                         fails.
     */
    public void accept(final char[] chars, final int offset, final int count) throws GeometryDataException {
        final var end = offset + count;
        for (var i = offset; i < end; i++) {
            final var c = chars[i];
            if (c <= ' ' || (commaSeparator && c == ',')) {
                flush();
            } else {
                if (length == MAX_TOKEN_LENGTH) {
                    length = 0;
                    throw new GeometryDataException("Number is longer than " + MAX_TOKEN_LENGTH + " characters");
                }
                token[length++] = c;
            }
        }
    }

    /**
     * Ends the text, giving the pending number, if any.
     *
     * @throws GeometryDataException if the pending number is malformed or the sink fails.
     */
    public void end() throws GeometryDataException {
        flush();
    }

    /**
     * Gives the pending token to the sink.
     *
     * @throws GeometryDataException if the token is malformed or the sink fails.
     */
    private void flush() throws GeometryDataException {
        if (length == 0) {
            return;
        }
        final var n = length;
        length = 0;
        parse(n);
    }

    /**
     * Parses the first characters of the token buffer.
     *
     * @param n number of characters.
     * @throws GeometryDataException if the token is malformed or the sink fails.
     */
    private void parse(final int n) throws GeometryDataException {
        var pos = 0;
        var negative = false;
        if (token[0] == '-' || token[0] == '+') {
            negative = token[0] == '-';
            pos = 1;
        }
        if (pos == n) {
            throw malformed(n);
        }
        if (isLetter(token[pos])) {
            parseSpecial(pos, n, negative);
            return;
        }

        var mantissa = 0L;
        var significant = 0;
        var inexact = false;
        var integerDigits = 0;
        var fractionDigits = 0;
        var longValue = 0L;
        var longOverflow = false;

        while (pos < n && isDigit(token[pos])) {
            final var d = token[pos] - '0';
            // negative accumulation gives room for Long.MIN_VALUE
            if (longValue < (Long.MIN_VALUE + d) / RADIX) {
                longOverflow = true;
            } else {
                longValue = longValue * RADIX - d;
            }
            if (significant > 0 || d != 0) {
                if (significant < MAX_MANTISSA_DIGITS) {
                    mantissa = mantissa * RADIX + d;
                } else {
                    inexact = true;
                }
                significant++;
            }
            integerDigits++;
            pos++;
        }

        if (pos == n) {
            if (integerDigits == 0) {
                throw malformed(n);
            }
            if (!longOverflow) {
                if (negative) {
                    sink.onLong(longValue);
                } else if (longValue == Long.MIN_VALUE) {
                    sink.onDouble(-(double) Long.MIN_VALUE);
                } else {
                    sink.onLong(-longValue);
                }
                return;
            }
        } else {
            if (token[pos] == '.') {
                pos++;
                while (pos < n && isDigit(token[pos])) {
                    final var d = token[pos] - '0';
                    if (significant > 0 || d != 0) {
                        if (significant < MAX_MANTISSA_DIGITS) {
                            mantissa = mantissa * RADIX + d;
                        } else {
                            inexact = true;
                        }
                        significant++;
                    }
                    fractionDigits++;
                    pos++;
                }
            }
            if (integerDigits + fractionDigits == 0) {
                throw malformed(n);
            }
        }

        var exponent = 0;
        if (pos < n) {
            if (token[pos] != 'e' && token[pos] != 'E') {
                throw malformed(n);
            }
            pos++;
            var negativeExponent = false;
            if (pos < n && (token[pos] == '-' || token[pos] == '+')) {
                negativeExponent = token[pos] == '-';
                pos++;
            }
            if (pos == n) {
                throw malformed(n);
            }
            while (pos < n) {
                if (!isDigit(token[pos])) {
                    throw malformed(n);
                }
                if (exponent < EXPONENT_CAP) {
                    exponent = exponent * RADIX + token[pos] - '0';
                }
                pos++;
            }
            if (negativeExponent) {
                exponent = -exponent;
            }
        }

        final var scale = exponent - fractionDigits;
        final double value;
        if (!inexact && mantissa <= MAX_EXACT_MANTISSA && Math.abs(scale) <= MAX_EXACT_POWER) {
            final var m = (double) mantissa;
            value = scale >= 0 ? m * POWERS_OF_TEN[scale] : m / POWERS_OF_TEN[-scale];
        } else {
            value = Double.parseDouble(new String(token, 0, n));
            sink.onDouble(value);
            return;
        }
        sink.onDouble(negative ? -value : value);
    }

    /**
     * Parses {@code nan}, {@code inf} or {@code infinity}.
     *
     * @param start    index of the first letter.
     * @param n        number of characters.
     * @param negative true if there was a minus sign.
     * @throws GeometryDataException if the text is not one of them or the sink fails.
     */
    private void parseSpecial(final int start, final int n, final boolean negative) throws GeometryDataException {
        final var count = n - start;
        if (count == NAN_LENGTH && matches(start, "nan")) {
            sink.onDouble(Double.NaN);
        } else if ((count == NAN_LENGTH && matches(start, "inf"))
                || (count == INFINITY.length() && matches(start, INFINITY))) {
            sink.onDouble(negative ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY);
        } else {
            throw malformed(n);
        }
    }

    /**
     * Checks whether the token, from an index, equals a lower case word ignoring case.
     *
     * @param start index of the first character.
     * @param word  word in lower case.
     * @return true if it matches.
     */
    private boolean matches(final int start, final String word) {
        for (var i = 0; i < word.length(); i++) {
            if (Character.toLowerCase(token[start + i]) != word.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Builds the exception of a malformed number.
     *
     * @param n number of characters of the token.
     * @return exception.
     */
    private GeometryDataException malformed(final int n) {
        return new GeometryDataException("Malformed number: " + new String(token, 0, Math.min(n, MAX_MESSAGE_TOKEN)));
    }

    /**
     * Checks whether a character is an ASCII digit.
     *
     * @param c character.
     * @return true if it is a digit.
     */
    private static boolean isDigit(final char c) {
        return c >= '0' && c <= '9';
    }

    /**
     * Checks whether a character is an ASCII letter.
     *
     * @param c character.
     * @return true if it is a letter.
     */
    private static boolean isLetter(final char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z');
    }

    /**
     * Receives the numbers found by a {@link NumberTokenizer}.
     */
    public interface Sink {

        /**
         * Receives an integer that fits in a {@code long}.
         *
         * @param value value.
         * @throws GeometryDataException if the value is not acceptable.
         */
        void onLong(long value) throws GeometryDataException;

        /**
         * Receives a number that is not an integer or does not fit in a {@code long}.
         *
         * @param value value (may be NaN or infinite).
         * @throws GeometryDataException if the value is not acceptable.
         */
        void onDouble(double value) throws GeometryDataException;
    }
}
