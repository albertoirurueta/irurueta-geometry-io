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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link NumberTokenizer}.
 */
class NumberTokenizerTest {

    /**
     * Number of different spellings of numbers generated.
     */
    private static final int TOKEN_KINDS = 5;

    /**
     * Index of the spelling with integer part, fraction and exponent.
     */
    private static final int KIND_SCIENTIFIC = 3;

    /**
     * Scale of the fixed point values.
     */
    private static final double GAUSSIAN_SCALE = 1000.0;

    /**
     * Exclusive bound of the integer part.
     */
    private static final int INTEGER_PART_BOUND = 1000;

    /**
     * Exclusive bound of the fraction.
     */
    private static final int FRACTION_BOUND = 100000;

    /**
     * Range of the decimal exponents.
     */
    private static final int EXPONENT_RANGE = 60;

    /**
     * Negative zero.
     */
    private static final double NEGATIVE_ZERO = -0.0;

    /**
     * Seed of the random generator.
     */
    private static final long SEED = 123456L;

    /**
     * Number of random values.
     */
    private static final int RANDOM_VALUES = 20000;

    /**
     * Text with long and double numbers.
     */
    private static final String TEXT = "12 -7 +3 1.5 -2.25e2 .5 5. 1E-3 0 9223372036854775807 -9223372036854775808\n"
            + "\t3.14159265358979 nan -NaN inf -INF +Infinity 1e400 123456789012345678901234567890";

    /**
     * Expected values of {@link #TEXT}, longs as {@link Long} and the others as {@link Double}.
     */
    private static final Object[] TEXT_VALUES = {
            12L, -7L, 3L, 1.5, -225.0, 0.5, 5.0, 0.001, 0L, Long.MAX_VALUE, Long.MIN_VALUE, 3.14159265358979,
            Double.NaN, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY,
            Double.POSITIVE_INFINITY, 1.23456789012345678901234567890e29
    };

    /**
     * Checks that every split of a text in two pieces gives the same numbers.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenTextCutAtEveryPoint_givesSameNumbers() throws GeometryDataException {
        final var chars = TEXT.toCharArray();
        for (var cut = 0; cut <= chars.length; cut++) {
            final var values = new ArrayList<Object>();
            final var tokenizer = new NumberTokenizer(sink(values), false);
            tokenizer.accept(chars, 0, cut);
            tokenizer.accept(chars, cut, chars.length - cut);
            tokenizer.end();
            assertValues(TEXT_VALUES, values);
        }
    }

    /**
     * Checks that a text fed one character at a time gives the same numbers.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenOneCharacterAtATime_givesSameNumbers() throws GeometryDataException {
        final var chars = TEXT.toCharArray();
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        for (var i = 0; i < chars.length; i++) {
            tokenizer.accept(chars, i, 1);
        }
        tokenizer.end();
        assertValues(TEXT_VALUES, values);
    }

    /**
     * Checks that commas separate numbers when enabled.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenCommaSeparatorEnabled_commasSeparateNumbers() throws GeometryDataException {
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), true);
        final var chars = "1,2.5 ,,-3".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        tokenizer.end();
        assertValues(new Object[]{1L, 2.5, -3L}, values);
    }

    /**
     * Checks that a comma is an error when not enabled.
     */
    @Test
    void accept_whenCommaNotEnabled_throwsGeometryDataException() {
        final var tokenizer = new NumberTokenizer(sink(new ArrayList<>()), false);
        final var chars = "1,2 ".toCharArray();
        assertThrows(GeometryDataException.class, () -> tokenizer.accept(chars, 0, chars.length));
    }

    /**
     * Checks that empty and blank text gives no numbers.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void end_whenOnlyWhiteSpace_givesNoNumbers() throws GeometryDataException {
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        final var chars = " \n\t\r ".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        tokenizer.accept(chars, 0, 0);
        tokenizer.end();
        assertTrue(values.isEmpty());
    }

    /**
     * Checks that the last number is given by end.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void end_whenNumberPending_givesIt() throws GeometryDataException {
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        final var chars = "42".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        assertTrue(values.isEmpty());
        tokenizer.end();
        assertValues(new Object[]{42L}, values);
    }

    /**
     * Checks that random values give the same result as {@link Double#parseDouble(String)}.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenRandomValues_equalsParseDouble() throws GeometryDataException {
        final var random = new Random(SEED);
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        final var expected = new ArrayList<Double>();
        final var text = new StringBuilder();
        for (var i = 0; i < RANDOM_VALUES; i++) {
            final var token = switch (i % TOKEN_KINDS) {
                case 0 -> Double.toString(Double.longBitsToDouble(random.nextLong()));
                case 1 -> String.format(Locale.ROOT, "%.6f", random.nextGaussian() * GAUSSIAN_SCALE);
                case 2 -> String.format(Locale.ROOT, "%.17e", random.nextGaussian());
                case KIND_SCIENTIFIC -> random.nextInt(INTEGER_PART_BOUND) + "." + random.nextInt(FRACTION_BOUND) + "e"
                        + (random.nextInt(EXPONENT_RANGE) - EXPONENT_RANGE / 2);
                default -> Float.toString(random.nextFloat() * 100.0f);
            };
            final var parsed = Double.parseDouble(token);
            if (Double.isNaN(parsed)) {
                continue;
            }
            expected.add(parsed);
            text.append(token).append(' ');
        }
        final var chars = text.toString().toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        tokenizer.end();
        assertEquals(expected.size(), values.size());
        for (var i = 0; i < expected.size(); i++) {
            final var value = values.get(i);
            final var actual = value instanceof Long l ? l.doubleValue() : (Double) value;
            assertEquals(Double.doubleToLongBits(expected.get(i)), Double.doubleToLongBits(actual));
        }
    }

    /**
     * Checks that a negative zero decimal keeps its sign.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenNegativeZeroDecimal_keepsSign() throws GeometryDataException {
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        final var chars = "-0.0 ".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        assertEquals(Double.doubleToLongBits(NEGATIVE_ZERO), Double.doubleToLongBits((Double) values.getFirst()));
    }

    /**
     * Checks that integers beyond the limits of long are given as double.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenBeyondLongLimits_givesDouble() throws GeometryDataException {
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        final var chars = "9223372036854775808 -9223372036854775809 99999999999999999999 ".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        assertValues(new Object[]{9.223372036854775808e18, -9.223372036854775809e18, 1e20}, values);
    }

    /**
     * Checks that malformed numbers are rejected.
     *
     * @param text malformed number.
     */
    @ParameterizedTest
    @ValueSource(strings = {"-", "+", ".", "-.", "e5", "1e", "1e+", "1e-x", "1.2.3", "1x", "0x10", "1f", "1d", "--1",
            "nan1", "in", "infinit", "infinityy", "-e", "1e5.5", "abc", "1,5", "\u0661"})
    void accept_whenMalformedNumber_throwsGeometryDataException(final String text) {
        final var tokenizer = new NumberTokenizer(sink(new ArrayList<>()), false);
        final var chars = (text + " ").toCharArray();
        assertThrows(GeometryDataException.class, () -> tokenizer.accept(chars, 0, chars.length));
    }

    /**
     * Checks that a number of exactly the maximum length is accepted.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void accept_whenMaximumLength_givesNumber() throws GeometryDataException {
        final var values = new ArrayList<Object>();
        final var tokenizer = new NumberTokenizer(sink(values), false);
        final var chars = ("0.".concat("0".repeat(NumberTokenizer.MAX_TOKEN_LENGTH - 3)).concat("1")).toCharArray();
        assertEquals(NumberTokenizer.MAX_TOKEN_LENGTH, chars.length);
        tokenizer.accept(chars, 0, chars.length);
        tokenizer.end();
        assertValues(new Object[]{0.0}, values);
    }

    /**
     * Checks that a number longer than the maximum is rejected.
     */
    @Test
    void accept_whenEndlessNumber_throwsGeometryDataException() {
        final var tokenizer = new NumberTokenizer(sink(new ArrayList<>()), false);
        final var chars = "1".repeat(NumberTokenizer.MAX_TOKEN_LENGTH + 1).toCharArray();
        assertThrows(GeometryDataException.class, () -> tokenizer.accept(chars, 0, chars.length));
    }

    /**
     * Checks that an exception of the sink for a long is propagated.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void end_whenSinkRejectsLong_propagatesException() throws GeometryDataException {
        final var sink = mock(NumberTokenizer.Sink.class);
        doThrow(new GeometryDataException("rejected")).when(sink).onLong(anyLong());
        final var tokenizer = new NumberTokenizer(sink, false);
        final var chars = "1".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        assertThrows(GeometryDataException.class, tokenizer::end);
    }

    /**
     * Checks that an exception of the sink for a double is propagated.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void end_whenSinkRejectsDouble_propagatesException() throws GeometryDataException {
        final var sink = mock(NumberTokenizer.Sink.class);
        doThrow(new GeometryDataException("rejected")).when(sink).onDouble(anyDouble());
        final var tokenizer = new NumberTokenizer(sink, false);
        final var chars = "1.5".toCharArray();
        tokenizer.accept(chars, 0, chars.length);
        assertThrows(GeometryDataException.class, tokenizer::end);
    }

    /**
     * Creates a sink that adds the values it receives to a list.
     *
     * @param values list receiving {@link Long} and {@link Double} values.
     * @return sink.
     */
    private static NumberTokenizer.Sink sink(final List<Object> values) {
        try {
            final var sink = mock(NumberTokenizer.Sink.class);
            doAnswer(invocation -> values.add(invocation.getArgument(0, Long.class)))
                    .when(sink).onLong(anyLong());
            doAnswer(invocation -> values.add(invocation.getArgument(0, Double.class)))
                    .when(sink).onDouble(anyDouble());
            return sink;
        } catch (final GeometryDataException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Compares expected and received values.
     *
     * @param expected expected values.
     * @param actual   received values.
     */
    private static void assertValues(final Object[] expected, final List<Object> actual) {
        assertEquals(expected.length, actual.size());
        for (var i = 0; i < expected.length; i++) {
            if (expected[i] instanceof Double d) {
                final var value = assertInstanceOfDouble(actual.get(i));
                if (d.isNaN()) {
                    assertTrue(Double.isNaN(value));
                } else {
                    assertEquals(d, value, Math.ulp(d));
                }
            } else {
                assertEquals(expected[i], actual.get(i));
            }
        }
    }

    /**
     * Casts a received value to double, failing if it is not.
     *
     * @param value received value.
     * @return value as double.
     */
    private static double assertInstanceOfDouble(final Object value) {
        assertTrue(value instanceof Double, "Expected a double but was " + value);
        return (Double) value;
    }
}
