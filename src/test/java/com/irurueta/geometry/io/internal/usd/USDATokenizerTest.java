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
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDATokenizer}.
 */
class USDATokenizerTest {

    /**
     * Tolerance to compare numbers that are not exact.
     */
    private static final double ABSOLUTE_ERROR = 1e-15;

    /**
     * Size of the buffer used to cross the limits of the buffer in the middle of tokens.
     */
    private static final int TINY_BUFFER = 3;

    /**
     * Positive integer in the text of the integer test.
     */
    private static final long POSITIVE_INTEGER = 42;

    /**
     * Negative integer in the text of the integer test.
     */
    private static final long NEGATIVE_INTEGER = -7;

    /**
     * Integer written with a plus sign in the text of the integer test.
     */
    private static final long PLUS_INTEGER = 3;

    /**
     * Largest integer that fits the accumulator.
     */
    private static final long LARGE_INTEGER = 999999999999999999L;

    /**
     * Value of an integer over eighteen digits, which is a double.
     */
    private static final double HUGE_INTEGER_AS_DOUBLE = 12345678901234567890.0;

    /**
     * Value of the decimals in the decimal test.
     */
    private static final double ONE_AND_HALF = 1.5;

    /**
     * Value of the decimals in the decimal test.
     */
    private static final double MINUS_QUARTER = -0.25;

    /**
     * Value of the decimals in the decimal test.
     */
    private static final double HALF = 0.5;

    /**
     * Value of the decimals in the decimal test.
     */
    private static final double MINUS_HALF = -0.5;

    /**
     * Value of the exponent in the decimal test.
     */
    private static final double THOUSAND = 1000.0;

    /**
     * Value of the exponent in the decimal test.
     */
    private static final double THOUSANDTH = 0.001;

    /**
     * Value of the exponent in the decimal test.
     */
    private static final double MINUS_TWO_HUNDRED_FIFTY = -250.0;

    /**
     * Value of the decimals in the decimal test.
     */
    private static final double TENTH = 0.1;

    /**
     * Value of the decimals in the decimal test.
     */
    private static final double HUNDREDTH = 0.01;

    /**
     * Line of the last token of the multi line test.
     */
    private static final long LAST_TOKEN_LINE = 6;

    /**
     * Third line of the multi line test.
     */
    private static final long THIRD_LINE = 3;

    /**
     * Fourth line of the multi line test.
     */
    private static final long FOURTH_LINE = 4;

    /**
     * Position of the second token in the position test.
     */
    private static final long SECOND_TOKEN_POSITION = 4;

    /**
     * Position of the third token in the position test.
     */
    private static final long THIRD_TOKEN_POSITION = 10;

    /**
     * Position after the last token in the position test.
     */
    private static final long END_POSITION = 12;

    /**
     * Number of bytes of a text over the limit.
     */
    private static final int OVER_LIMIT = USDATokenizer.MAX_TEXT_LENGTH + 1;

    /**
     * Number of digits of a number over the limit.
     */
    private static final int LONG_NUMBER = USDATokenizer.MAX_NUMBER_LENGTH + 1;

    /**
     * Text with every kind of token, used to compare buffers of different sizes.
     */
    private static final String MIXED = "def Mesh \"m\\n\\u00f1\" (kind = \"component\") { float[] a = [1.5, -2e3, .5] "
            + "# comment\n rel x = </a/b.c:d> asset f = @./t.png@ s = '''x\"\"y''' n = -inf }";

    /**
     * Checks that identifiers can contain colons and dots.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenIdentifier_returnsItWithColonsAndDots() throws IOException, GeometryDataException {
        final var t = tokenizer("inputs:diffuseColor.connect _x1 é");

        assertEquals(USDATokenizer.Token.IDENTIFIER, t.next());
        assertEquals("inputs:diffuseColor.connect", t.getText());
        assertEquals(USDATokenizer.Token.IDENTIFIER, t.next());
        assertEquals("_x1", t.getText());
        assertEquals(USDATokenizer.Token.IDENTIFIER, t.next());
        assertEquals("é", t.getText());
        assertEquals(USDATokenizer.Token.END, t.next());
    }

    /**
     * Checks that integers are parsed as long values.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenInteger_returnsLong() throws IOException, GeometryDataException {
        final var t = tokenizer("42 -7 +3 0 -0 999999999999999999");

        assertInteger(t, POSITIVE_INTEGER);
        assertInteger(t, NEGATIVE_INTEGER);
        assertInteger(t, PLUS_INTEGER);
        assertInteger(t, 0);
        assertInteger(t, 0);
        assertInteger(t, LARGE_INTEGER);
    }

    /**
     * Checks that an integer too large for the accumulator is a double.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenIntegerOverEighteenDigits_returnsDouble() throws IOException, GeometryDataException {
        final var t = tokenizer("12345678901234567890");

        assertEquals(USDATokenizer.Token.NUMBER, t.next());
        assertFalse(t.isInteger());
        assertEquals(HUGE_INTEGER_AS_DOUBLE, t.getDoubleValue(), 0.0);
    }

    /**
     * Checks decimals, exponents and numbers without digits before the point.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenDecimal_returnsDouble() throws IOException, GeometryDataException {
        final var t = tokenizer("1.5 -0.25 .5 -.5 2. 1e3 1E-3 -2.5e+2 0.1 0.01");

        assertDouble(t, ONE_AND_HALF);
        assertDouble(t, MINUS_QUARTER);
        assertDouble(t, HALF);
        assertDouble(t, MINUS_HALF);
        assertDouble(t, 2.0);
        assertDouble(t, THOUSAND);
        assertDouble(t, THOUSANDTH);
        assertDouble(t, MINUS_TWO_HUNDRED_FIFTY);
        assertDouble(t, TENTH);
        assertDouble(t, HUNDREDTH);
    }

    /**
     * Checks that numbers that do not fit the fast path give the same value as the JDK.
     *
     * @param text number.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0.1234567890123456789", "1e30", "1e-30", "123456789012345678901234567890.5",
            "3.4028235e38", "1e400", "-1e-400", "0.000000000000000000000001", "9007199254740993.5"})
    void next_whenNumberNeedsFallback_equalsDoubleParse(final String text) throws IOException, GeometryDataException {
        final var t = tokenizer(text);

        assertEquals(USDATokenizer.Token.NUMBER, t.next());
        assertEquals(Double.parseDouble(text), t.getDoubleValue(), 0.0);
    }

    /**
     * Checks {@code inf}, {@code -inf}, {@code +inf} and {@code nan}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenInfinityOrNan_returnsNumber() throws IOException, GeometryDataException {
        final var t = tokenizer("inf -inf +inf nan -nan");

        assertDouble(t, Double.POSITIVE_INFINITY);
        assertDouble(t, Double.NEGATIVE_INFINITY);
        assertDouble(t, Double.POSITIVE_INFINITY);
        assertEquals(USDATokenizer.Token.NUMBER, t.next());
        assertTrue(Double.isNaN(t.getDoubleValue()));
        assertEquals(USDATokenizer.Token.NUMBER, t.next());
        assertTrue(Double.isNaN(t.getDoubleValue()));
    }

    /**
     * Checks malformed numbers.
     *
     * @param text malformed number.
     */
    @ParameterizedTest
    @ValueSource(strings = {"-", "+x", "1e", "1e+", "-.", "1abc", ".e3", "- 1"})
    void next_whenNumberMalformed_throwsGeometryDataException(final String text) {
        final var t = tokenizer(text);

        assertThrows(GeometryDataException.class, t::next);
    }

    /**
     * Checks that a number over the limit of characters is rejected.
     */
    @Test
    void next_whenNumberTooLong_throwsGeometryDataException() {
        final var t = tokenizer("1".repeat(LONG_NUMBER));

        assertThrows(GeometryDataException.class, t::next);
    }

    /**
     * Checks strings with one, two and three quotes.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenStrings_returnsTheirText() throws IOException, GeometryDataException {
        final var t = tokenizer("\"a b\" 'c\"d' \"\" '' \"\"\"x\ny\"\"\" '''a''b'c''' \"\"\"q\"\"\"");

        assertString(t, "a b");
        assertString(t, "c\"d");
        assertString(t, "");
        assertString(t, "");
        assertString(t, "x\ny");
        assertString(t, "a''b'c");
        assertString(t, "q");
    }

    /**
     * Checks that escapes of strings are resolved.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenEscapes_resolvesThem() throws IOException, GeometryDataException {
        final var t = tokenizer("\"\\n\\t\\r\\b\\f\\v\\a\\0\\\\\\'\\\"\\?\\x41\\u00f1\\U0001F600\\uD800\"");

        assertString(t, "\n\t\r\b\f\u000B\u0007\0\\'\"?A\u00f1\uD83D\uDE00\uFFFD");
    }

    /**
     * Checks that a line continuation in a string is dropped.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenEscapedNewline_continuesTheString() throws IOException, GeometryDataException {
        final var t = tokenizer("\"ab\\\ncd\"");

        assertString(t, "abcd");
        assertEquals(2, t.getLine());
    }

    /**
     * Checks that UTF-8 text is decoded.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenUtf8String_decodesIt() throws IOException, GeometryDataException {
        final var text = "ñ€\uD83D\uDE00 日本";
        final var t = tokenizer("\"" + text + "\"");

        assertString(t, text);
    }

    /**
     * Checks malformed strings.
     *
     * @param text malformed string.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"abc", "'abc\ndef'", "\"abc\rdef\"", "\"\"\"abc", "\"\\q\"", "\"\\xZZ\"", "\"\\u12\"",
            "\"\\"})
    void next_whenStringMalformed_throwsGeometryDataException(final String text) {
        final var t = tokenizer(text);

        assertThrows(GeometryDataException.class, t::next);
    }

    /**
     * Checks that a string over the limit of bytes is rejected.
     */
    @Test
    void next_whenStringTooLong_throwsGeometryDataException() {
        final var bytes = new byte[OVER_LIMIT + 2];
        Arrays.fill(bytes, (byte) 'a');
        bytes[0] = '"';
        bytes[bytes.length - 1] = '"';
        final var t = new USDATokenizer(new ByteArrayInputStream(bytes));

        assertThrows(GeometryDataException.class, t::next);
    }

    /**
     * Checks asset paths with one and three delimiters.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenAssets_returnsTheirPath() throws IOException, GeometryDataException {
        final var t = tokenizer("@./a b.png@ @@ @@@x@y@@@ @@@@@@");

        assertEquals(USDATokenizer.Token.ASSET, t.next());
        assertEquals("./a b.png", t.getText());
        assertEquals(USDATokenizer.Token.ASSET, t.next());
        assertEquals("", t.getText());
        assertEquals(USDATokenizer.Token.ASSET, t.next());
        assertEquals("x@y", t.getText());
        assertEquals(USDATokenizer.Token.ASSET, t.next());
        assertEquals("", t.getText());
    }

    /**
     * Checks malformed asset paths.
     *
     * @param text malformed asset path.
     */
    @ParameterizedTest
    @ValueSource(strings = {"@abc", "@abc\n@", "@@@abc"})
    void next_whenAssetMalformed_throwsGeometryDataException(final String text) {
        final var t = tokenizer(text);

        assertThrows(GeometryDataException.class, t::next);
    }

    /**
     * Checks paths.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenPath_returnsItWithoutDelimiters() throws IOException, GeometryDataException {
        final var t = tokenizer("</root/mat/s.outputs:surface>");

        assertEquals(USDATokenizer.Token.PATH, t.next());
        assertEquals("/root/mat/s.outputs:surface", t.getText());
    }

    /**
     * Checks malformed paths.
     *
     * @param text malformed path.
     */
    @ParameterizedTest
    @ValueSource(strings = {"</a", "</a\n>"})
    void next_whenPathMalformed_throwsGeometryDataException(final String text) {
        final var t = tokenizer(text);

        assertThrows(GeometryDataException.class, t::next);
    }

    /**
     * Checks punctuation and comments.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenPunctuationAndComments_skipsComments() throws IOException, GeometryDataException {
        final var t = tokenizer("( ) # comment ( ]\n[ ]{ }=,;#end");

        for (final var c : "()[]{}=,;".toCharArray()) {
            assertEquals(USDATokenizer.Token.PUNCTUATION, t.next());
            assertEquals(c, t.getPunctuation());
        }
        assertEquals(USDATokenizer.Token.END, t.next());
        assertEquals(USDATokenizer.Token.END, t.currentToken());
    }

    /**
     * Checks that peek does not consume and consume does.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void peek_whenNotConsumed_returnsSameToken() throws IOException, GeometryDataException {
        final var t = tokenizer("a b");

        assertEquals(USDATokenizer.Token.IDENTIFIER, t.peek());
        assertEquals("a", t.getText());
        assertEquals(USDATokenizer.Token.IDENTIFIER, t.peek());
        assertEquals("a", t.getText());
        t.consume();
        assertEquals(USDATokenizer.Token.IDENTIFIER, t.peek());
        assertEquals("b", t.getText());
    }

    /**
     * Checks that LF, CRLF and a lone CR end lines, counted once.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void getLine_whenDifferentLineEndings_countsEachOnce() throws IOException, GeometryDataException {
        final var t = tokenizer("a\nb\r\nc\rd\n\ne");

        final var lines = new ArrayList<Long>();
        while (t.next() != USDATokenizer.Token.END) {
            lines.add(t.getTokenLine());
        }

        assertEquals(List.of(1L, 2L, THIRD_LINE, FOURTH_LINE, LAST_TOKEN_LINE), lines);
        assertEquals(LAST_TOKEN_LINE, t.getLine());
    }

    /**
     * Checks the positions of tokens and of errors.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void getTokenPosition_whenTokens_givesStartOfEachToken() throws IOException, GeometryDataException {
        final var t = tokenizer("ab  \"cd\"\n 12");

        t.next();
        assertEquals(0, t.getTokenPosition());
        t.next();
        assertEquals(SECOND_TOKEN_POSITION, t.getTokenPosition());
        t.next();
        assertEquals(THIRD_TOKEN_POSITION, t.getTokenPosition());
        assertEquals(2, t.getTokenLine());
        assertTrue(t.errorAtToken("x").getMessage().startsWith("Line 2, byte " + THIRD_TOKEN_POSITION + ": "));
        assertEquals(END_POSITION, t.getPosition());
        assertTrue(t.error("y").getMessage().startsWith("Line 2, byte " + END_POSITION + ": "));
    }

    /**
     * Checks that the tokens do not depend on the size of the buffer.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenBufferEndsInsideTokens_returnsSameTokens() throws IOException, GeometryDataException {
        final var expected = describeAll(new USDATokenizer(
                new ByteArrayInputStream(MIXED.getBytes(StandardCharsets.UTF_8))));

        for (var size = 1; size <= TINY_BUFFER + 1; size++) {
            final var actual = describeAll(new USDATokenizer(
                    new ByteArrayInputStream(MIXED.getBytes(StandardCharsets.UTF_8)), size));
            assertEquals(expected, actual);
        }
    }

    /**
     * Checks that a buffer size that is not positive is rejected.
     */
    @Test
    void constructor_whenBufferSizeNotPositive_throwsIllegalArgumentException() {
        final var input = new ByteArrayInputStream(new byte[0]);

        assertThrows(IllegalArgumentException.class, () -> new USDATokenizer(input, 0));
    }

    /**
     * Checks that a byte order mark and the end of the first line are skipped.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void readFirstLine_whenBom_returnsLineWithoutIt() throws IOException, GeometryDataException {
        final var bytes = "\uFEFF#usda 1.0\r\nabc".getBytes(StandardCharsets.UTF_8);
        final var t = new USDATokenizer(new ByteArrayInputStream(bytes));

        assertEquals("#usda 1.0", t.readFirstLine());
        assertEquals(USDATokenizer.Token.IDENTIFIER, t.next());
        assertEquals("abc", t.getText());
        assertEquals(2, t.getTokenLine());
    }

    /**
     * Checks that a header over the limit is rejected.
     */
    @Test
    void readFirstLine_whenTooLong_throwsGeometryDataException() {
        final var t = tokenizer("#".repeat(USDATokenizer.MAX_HEADER_LENGTH + 1));

        assertThrows(GeometryDataException.class, t::readFirstLine);
    }

    /**
     * Checks that an incomplete byte order mark is rejected.
     */
    @Test
    void readFirstLine_whenIncompleteBom_throwsGeometryDataException() {
        final var t = new USDATokenizer(new ByteArrayInputStream(new byte[]{(byte) 0xEF, (byte) 0xBB, '#'}));

        assertThrows(GeometryDataException.class, t::readFirstLine);
    }

    /**
     * Checks that an empty input gives the end.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void next_whenEmptyInput_returnsEnd() throws IOException, GeometryDataException {
        final var t = tokenizer("");

        assertEquals(USDATokenizer.Token.END, t.next());
        assertEquals("", t.readFirstLine());
    }

    /**
     * Creates a tokenizer over a text.
     *
     * @param text text.
     * @return tokenizer.
     */
    private static USDATokenizer tokenizer(final String text) {
        return new USDATokenizer(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks the next token is an integer.
     *
     * @param t        tokenizer.
     * @param expected expected value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private static void assertInteger(final USDATokenizer t, final long expected)
            throws IOException, GeometryDataException {
        assertEquals(USDATokenizer.Token.NUMBER, t.next());
        assertTrue(t.isInteger());
        assertEquals(expected, t.getLongValue());
        assertEquals((double) expected, t.getDoubleValue(), 0.0);
    }

    /**
     * Checks the next token is a number that is not an integer.
     *
     * @param t        tokenizer.
     * @param expected expected value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private static void assertDouble(final USDATokenizer t, final double expected)
            throws IOException, GeometryDataException {
        assertEquals(USDATokenizer.Token.NUMBER, t.next());
        assertFalse(t.isInteger());
        if (Double.isInfinite(expected)) {
            assertEquals(expected, t.getDoubleValue(), 0.0);
        } else {
            assertEquals(expected, t.getDoubleValue(), ABSOLUTE_ERROR);
        }
    }

    /**
     * Checks the next token is a string.
     *
     * @param t        tokenizer.
     * @param expected expected text.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private static void assertString(final USDATokenizer t, final String expected)
            throws IOException, GeometryDataException {
        assertEquals(USDATokenizer.Token.STRING, t.next());
        assertEquals(expected, t.getText());
    }

    /**
     * Describes all the tokens of a tokenizer.
     *
     * @param t tokenizer.
     * @return description.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private static String describeAll(final USDATokenizer t) throws IOException, GeometryDataException {
        final var result = new StringBuilder();
        USDATokenizer.Token kind;
        while ((kind = t.next()) != USDATokenizer.Token.END) {
            result.append(kind).append(':');
            switch (kind) {
                case NUMBER -> result.append(t.isInteger()).append(t.getLongValue()).append(t.getDoubleValue());
                case PUNCTUATION -> result.append(t.getPunctuation());
                default -> result.append(t.getText());
            }
            result.append('@').append(t.getTokenLine()).append('/').append(t.getTokenPosition()).append('|');
        }
        return result.toString();
    }
}
