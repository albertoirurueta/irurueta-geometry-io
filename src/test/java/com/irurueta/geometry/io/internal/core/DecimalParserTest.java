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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.math.MathContext;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Random;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests for {@link DecimalParser}.
 */
class DecimalParserTest {

    /**
     * Seed of the random numbers.
     */
    private static final long SEED = 85L;

    /**
     * Number of random values of each test.
     */
    private static final int TIMES = 5000;

    /**
     * Greatest number of significant digits of the random texts.
     */
    private static final int MAX_DIGITS = 20;

    /**
     * Greatest absolute decimal exponent of the random texts.
     */
    private static final int MAX_RANDOM_EXPONENT = 30;

    /**
     * Bytes placed around the text, which must be ignored.
     */
    private static final int PADDING = 3;

    /**
     * Number of different decimal digits.
     */
    private static final int RADIX = 10;

    /**
     * Mantissa to be scaled.
     */
    private static final long MANTISSA = 15L;

    /**
     * Decimal exponent applied to the mantissa.
     */
    private static final int EXPONENT = 2;

    /**
     * Mantissa multiplied by the power of ten.
     */
    private static final double SCALED_UP = 1500.0;

    /**
     * Mantissa divided by the power of ten.
     */
    private static final double SCALED_DOWN = 0.15;

    /**
     * Value far from the midpoint of two floats.
     */
    private static final double SAFE_VALUE = 1.5;

    /**
     * Midpoint of two floats.
     */
    private static final double MIDPOINT = 16777217.0;

    /**
     * Value that is subnormal as a float.
     */
    private static final double SUBNORMAL = 1e-39;

    /**
     * Value out of the range of a float.
     */
    private static final double TOO_BIG = 1e39;

    /**
     * Random floats of any bits give the same value as the JDK.
     */
    @Test
    void parseFloat_whenRandomFloatText_equalsJdk() {
        final var random = new Random(SEED);
        for (var i = 0; i < TIMES; i++) {
            final var value = Float.intBitsToFloat(random.nextInt());

            assertAllEqualJdk(Float.toString(value));
            if (Float.isFinite(value)) {
                for (var digits = 1; digits <= MAX_DIGITS; digits++) {
                    assertAllEqualJdk(new BigDecimal(value).round(new MathContext(digits)).toString());
                }
            }
        }
    }

    /**
     * Random doubles of any bits give the same value as the JDK.
     */
    @Test
    void parseDouble_whenRandomDoubleText_equalsJdk() {
        final var random = new Random(SEED);
        for (var i = 0; i < TIMES; i++) {
            final var value = Double.longBitsToDouble(random.nextLong());

            assertAllEqualJdk(Double.toString(value));
            if (Double.isFinite(value)) {
                for (var digits = 1; digits <= MAX_DIGITS; digits++) {
                    assertAllEqualJdk(new BigDecimal(value).round(new MathContext(digits)).toString());
                }
            }
        }
    }

    /**
     * Random digits with a point and an exponent around the limits of the fast path give the same value as the JDK.
     */
    @Test
    void parseDouble_whenRandomDigitsAndExponent_equalsJdk() {
        final var random = new Random(SEED);
        for (var i = 0; i < TIMES; i++) {
            final var digits = new StringBuilder();
            final var count = 1 + random.nextInt(MAX_DIGITS);
            for (var j = 0; j < count; j++) {
                digits.append(random.nextInt(RADIX));
            }
            digits.insert(random.nextInt(count + 1), '.');
            final var exponent = random.nextInt(2 * MAX_RANDOM_EXPONENT + 1) - MAX_RANDOM_EXPONENT;

            assertAllEqualJdk(digits.toString());
            assertAllEqualJdk("-" + digits + "e" + exponent);
        }
    }

    /**
     * Texts at and around the midpoint of two floats are rounded once, as the JDK does.
     */
    @Test
    void parseFloat_whenNearMidpointOfFloats_equalsJdk() {
        final var random = new Random(SEED);
        for (var i = 0; i < TIMES; i++) {
            final var value = Math.abs(Float.intBitsToFloat(random.nextInt()));
            if (!Float.isFinite(value) || value == Float.MAX_VALUE) {
                continue;
            }
            final var midpoint = new BigDecimal(value).add(new BigDecimal(Math.nextUp(value)))
                    .divide(BigDecimal.valueOf(2));

            assertAllEqualJdk(midpoint.toString());
            for (var digits = 1; digits <= MAX_DIGITS; digits++) {
                assertAllEqualJdk(midpoint.round(new MathContext(digits)).toString());
            }
        }
    }

    /**
     * Special spellings, limits and malformed texts give the same result or exception as the JDK.
     *
     * @param text text of the number.
     */
    @ParameterizedTest
    @ValueSource(strings = {
        "0", "-0", "+0", "-0.0", "0e400", "-0e-400", "5", "+5", "-5", ".5", "1.", "-.5", "1e5", "1E+5", "1e-5",
        "1e22", "1e23", "1e-22", "1e-23", "9007199254740992", "9007199254740993", "000000000000000000000001.5",
        "16777217", "33554435", "1.00000005960464477539", "3.4028235e38", "3.4028236e38", "-3.5e38", "1e39",
        "1.4e-45", "7e-46", "1.17549435e-38", "1.1754942e-38", "4.9e-324", "2.4e-324", "2.2250738585072014e-308",
        "1.7976931348623157e308", "1.8e308", "-1e400", "1e-400", "1e100000000000000000000",
        "1e-100000000000000000000", "NaN", "-NaN", "Infinity", "-Infinity", "+Infinity", "nan", "inf", "1f", "1d",
        "1L", "0x1p3", "0x10", " 1 ", "\t2.5\n", "1 2", "", " ", "+", "-", ".", "-.", "e5", ".e5", "1e", "1e+",
        "1e-", "1e5.0", "1..2", "1.2.3", "++1", "+-1", "--1", "1,5", "1_000", "abc", "\u0661\u0662", "1\u0662",
        "\uff11", "1\u00a0", "\u00e9", "\ufffd", "9223372036854775807", "9223372036854775808",
        "-9223372036854775808", "-9223372036854775809", "+9223372036854775807", "99999999999999999999"
    })
    void parse_whenSpecialText_equalsJdk(final String text) {
        assertAllEqualJdk(text);
    }

    /**
     * Malformed UTF-8 is rejected as the decoded text is by the JDK.
     */
    @Test
    void parse_whenMalformedUtf8_throwsNumberFormatException() {
        final var text = new byte[] {'1', (byte) 0xc3};

        assertThrows(NumberFormatException.class, () -> DecimalParser.parseFloat(text, 0, text.length));
        assertThrows(NumberFormatException.class, () -> DecimalParser.parseDouble(text, 0, text.length));
        assertThrows(NumberFormatException.class, () -> DecimalParser.parseLong(text, 0, text.length));
    }

    /**
     * A range that is not within the array is rejected.
     */
    @Test
    void parse_whenRangeOutOfArray_throwsIndexOutOfBoundsException() {
        final var text = new byte[] {'1'};

        assertThrows(IndexOutOfBoundsException.class, () -> DecimalParser.parseFloat(text, 0, 2));
        assertThrows(IndexOutOfBoundsException.class, () -> DecimalParser.parseDouble(text, -1, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> DecimalParser.parseLong(text, 1, 1));
    }

    /**
     * A mantissa is scaled by positive and negative powers of ten.
     */
    @Test
    void exactDouble_whenExponentHasAnySign_returnsScaledMantissa() {
        assertEquals(SCALED_UP, DecimalParser.exactDouble(MANTISSA, EXPONENT));
        assertEquals(SCALED_DOWN, DecimalParser.exactDouble(MANTISSA, -EXPONENT));
    }

    /**
     * A normal value far from a midpoint can be cast to float.
     */
    @Test
    void roundsToFloatOnce_whenFarFromMidpoint_returnsTrue() {
        assertTrue(DecimalParser.roundsToFloatOnce(SAFE_VALUE));
    }

    /**
     * Midpoints, subnormals and values out of the range of a float cannot be cast safely.
     *
     * @param value value.
     */
    @ParameterizedTest
    @ValueSource(doubles = {MIDPOINT, SUBNORMAL, TOO_BIG})
    void roundsToFloatOnce_whenCastIsNotSafe_returnsFalse(final double value) {
        assertFalse(DecimalParser.roundsToFloatOnce(value));
    }

    /**
     * Checks that the three methods behave like the ones of the JDK, parsing a text that is inside a larger array.
     *
     * @param text text of the number.
     */
    private static void assertAllEqualJdk(final String text) {
        final var encoded = text.getBytes(StandardCharsets.UTF_8);
        final var bytes = new byte[encoded.length + 2 * PADDING];
        Arrays.fill(bytes, (byte) '7');
        System.arraycopy(encoded, 0, bytes, PADDING, encoded.length);

        assertSameOutcome(() -> Float.floatToIntBits(Float.parseFloat(text)),
                () -> Float.floatToIntBits(DecimalParser.parseFloat(bytes, PADDING, encoded.length)), text);
        assertSameOutcome(() -> Double.doubleToLongBits(Double.parseDouble(text)),
                () -> Double.doubleToLongBits(DecimalParser.parseDouble(bytes, PADDING, encoded.length)), text);
        assertSameOutcome(() -> Long.parseLong(text),
                () -> DecimalParser.parseLong(bytes, PADDING, encoded.length), text);
    }

    /**
     * Checks that two conversions give the same value or the same exception.
     *
     * @param expected conversion of the JDK.
     * @param actual   conversion being tested.
     * @param text     text being converted.
     * @param <T>      type of the result.
     */
    private static <T> void assertSameOutcome(
            final Supplier<T> expected, final Supplier<T> actual, final String text) {
        assertEquals(outcome(expected), outcome(actual), text);
    }

    /**
     * Gets the result of a conversion.
     *
     * @param conversion conversion.
     * @return converted value, or the exception class if it fails.
     */
    private static Object outcome(final Supplier<?> conversion) {
        try {
            return conversion.get();
        } catch (final NumberFormatException e) {
            return e.getClass();
        }
    }
}
