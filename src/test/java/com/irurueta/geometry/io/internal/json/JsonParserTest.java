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
package com.irurueta.geometry.io.internal.json;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.internal.core.Base64Sink;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link JsonParser}.
 */
class JsonParserTest {

    /**
     * Seed of the random generators.
     */
    private static final long SEED = 20260101L;

    /**
     * Size of the buffer of the parser.
     */
    private static final int BUFFER_SIZE = 65536;

    /**
     * Maximum nesting accepted by the parser.
     */
    private static final int MAX_DEPTH = 512;

    /**
     * Number of random floats.
     */
    private static final int RANDOM_FLOATS = 100000;

    /**
     * Number of random floats close to the midpoint of two floats.
     */
    private static final int RANDOM_MIDPOINTS = 2000;

    /**
     * Number of elements of a long array.
     */
    private static final int LONG_ARRAY = 5000;

    /**
     * Value that follows a skipped string.
     */
    private static final int NEXT_VALUE = 7;

    /**
     * Number of random bytes encoded as base64.
     */
    private static final int BASE64_LENGTH = 100000;

    /**
     * Length of a string that is over the limit of the parser.
     */
    private static final int TOO_LONG_STRING = 1_048_577;

    /**
     * Length of a number that is over the limit of the parser.
     */
    private static final int TOO_LONG_NUMBER = 1025;

    /**
     * Content of the data URIs of the tests, as text.
     */
    private static final String DATA_URI_TEXT = "foobar";

    /**
     * Base64 of {@link #DATA_URI_TEXT}.
     */
    private static final String DATA_URI_BASE64 = "Zm9vYmFy";

    /**
     * Number of padding positions tried around the end of the buffer.
     */
    private static final int PADDING_RANGE = 12;

    /**
     * Length of the byte order mark.
     */
    private static final int BOM_LENGTH = 3;

    /**
     * First byte of the byte order mark.
     */
    private static final byte BOM_FIRST = (byte) 0xEF;

    /**
     * Second byte of the byte order mark.
     */
    private static final byte BOM_SECOND = (byte) 0xBB;

    /**
     * Third byte of the byte order mark.
     */
    private static final byte BOM_THIRD = (byte) 0xBF;

    /**
     * Single value used by several tests.
     */
    private static final int SINGLE_VALUE = 7;

    /**
     * First element of an array.
     */
    private static final int FIRST_ELEMENT = 10;

    /**
     * Second element of an array.
     */
    private static final int SECOND_ELEMENT = 20;

    /**
     * Value of the last member of a document.
     */
    private static final int LAST_MEMBER = 3;

    /**
     * Value of a first member.
     */
    private static final int FIRST_MEMBER = 5;

    /**
     * Value of a second member.
     */
    private static final int SECOND_MEMBER = 6;

    /**
     * End of a range used to check the seek.
     */
    private static final int RANGE_END = 5;

    /**
     * Value of a number that crosses the buffer.
     */
    private static final float CROSSING_VALUE = -12.345678f;

    /**
     * Value of a number after one that crosses the buffer.
     */
    private static final float FOLLOWING_VALUE = 1.5f;

    /**
     * Negative float.
     */
    private static final float NEGATIVE_FLOAT = -2.0f;

    /**
     * Negative double.
     */
    private static final double NEGATIVE_DOUBLE = -2.5;

    /**
     * Float negative zero.
     */
    private static final float NEGATIVE_ZERO_FLOAT = -0.0f;

    /**
     * Double negative zero.
     */
    private static final double NEGATIVE_ZERO_DOUBLE = -0.0;

    /**
     * Number of elements of small arrays.
     */
    private static final int THREE = 3;

    /**
     * Number of elements of an array of integers.
     */
    private static final int FOUR = 4;

    /**
     * Invalid expected number of elements.
     */
    private static final int INVALID_EXPECTED = -2;

    /**
     * Range of the exponents of the random numbers.
     */
    private static final int EXPONENT_RANGE = 60;

    /**
     * Range of the exponents of the random decimals.
     */
    private static final int DECIMAL_EXPONENT_RANGE = 50;

    /**
     * Limit of the digits of the random decimals.
     */
    private static final long DIGITS_LIMIT = 100000000000000000L;

    /**
     * Smallest integer from which floats are not consecutive integers (2^24).
     */
    private static final int FIRST_INEXACT = 16_777_216;

    /**
     * Document used to check the tokens.
     */
    private static final String SAMPLE = "{\"a\":[1,\"x\",true,null,{}],\"b\":-2.5}";

    /**
     * Document that is not complete in any of its proper prefixes.
     */
    private static final String TRUNCATABLE = "{\"a\":[1,2.5,\"x\\n\",true,null],\"b\":{\"c\":false}}";

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * File accesses to be closed after each test.
     */
    private final List<AbstractFileAccess> fileAccesses = new ArrayList<>();

    /**
     * Closes the file accesses opened by the test.
     *
     * @throws IOException if a file access cannot be closed.
     */
    @AfterEach
    void closeFileAccesses() throws IOException {
        for (final var fileAccess : fileAccesses) {
            fileAccess.close();
        }
        fileAccesses.clear();
    }

    /**
     * Checks that a null file access is rejected.
     */
    @Test
    void constructor_whenNullReader_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new JsonParser(null, 0, 1));
    }

    /**
     * Checks that an invalid range is rejected.
     *
     * @throws IOException if the file access cannot be created.
     */
    @Test
    void constructor_whenInvalidRange_throwsIllegalArgumentException() throws IOException {
        final var fileAccess = open("[]".getBytes(StandardCharsets.UTF_8), true);
        assertThrows(IllegalArgumentException.class, () -> new JsonParser(fileAccess, -1, 2));
        assertThrows(IllegalArgumentException.class, () -> new JsonParser(fileAccess, 2, 1));
    }

    /**
     * Checks the sequence of tokens of a document.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void peek_whenDocumentIsRead_returnsEveryTokenInOrder() throws IOException, GeometryDataException {
        final var parser = parser(SAMPLE);

        assertEquals(JsonParser.Token.BEGIN_OBJECT, parser.peek());
        parser.beginObject();
        assertTrue(parser.hasNext());
        assertEquals(JsonParser.Token.NAME, parser.peek());
        assertEquals("a", parser.nextName());
        assertEquals(JsonParser.Token.BEGIN_ARRAY, parser.peek());
        parser.beginArray();
        assertEquals(JsonParser.Token.NUMBER, parser.peek());
        assertEquals(1, parser.nextInt());
        assertEquals(JsonParser.Token.STRING, parser.peek());
        assertEquals("x", parser.nextString());
        assertEquals(JsonParser.Token.BOOLEAN, parser.peek());
        assertTrue(parser.nextBoolean());
        assertEquals(JsonParser.Token.NULL, parser.peek());
        parser.nextNull();
        parser.beginObject();
        assertFalse(parser.hasNext());
        assertEquals(JsonParser.Token.END_OBJECT, parser.peek());
        parser.endObject();
        assertFalse(parser.hasNext());
        assertEquals(JsonParser.Token.END_ARRAY, parser.peek());
        parser.endArray();
        assertEquals("b", parser.nextName());
        assertEquals(NEGATIVE_DOUBLE, parser.nextDouble());
        assertFalse(parser.hasNext());
        parser.endObject();
        assertEquals(JsonParser.Token.END_DOCUMENT, parser.peek());
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a token of another type is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextBoolean_whenNextTokenIsNumber_throwsGeometryDataException() throws IOException {
        final var parser = parser("[1]");
        assertDoesNotThrow(parser::beginArray);

        final var exception = assertThrows(GeometryDataException.class, parser::nextBoolean);

        assertTrue(exception.getMessage().contains("Expected BOOLEAN but was NUMBER"));
    }

    /**
     * Checks that errors include the byte position.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void peek_whenTrailingComma_reportsBytePosition() throws IOException {
        final var parser = parser("[1,]");
        assertDoesNotThrow(parser::beginArray);
        assertDoesNotThrow(parser::nextInt);

        final var exception = assertThrows(GeometryDataException.class, parser::hasNext);

        assertTrue(exception.getMessage().endsWith("at byte position 3"));
    }

    /**
     * Checks every simple escape and unicode escapes.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextString_whenEveryEscape_decodesThem() throws IOException, GeometryDataException {
        final var parser = parser("\"\\\"\\\\\\/\\b\\f\\n\\r\\t\\u0041\\u00e9\\u20AC\"");

        assertEquals("\"\\/\b\f\n\r\tA\u00e9\u20ac", parser.nextString());
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that surrogate pairs and unpaired surrogates are decoded.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextString_whenSurrogateEscapes_pairsAreJoinedAndLonelyOnesReplaced()
            throws IOException, GeometryDataException {
        final var parser = parser("[\"\\ud83d\\ude00\",\"\\ud83d\",\"\\ude00\",\"\\ud83dx\",\"\\ud83d\\u0041\","
                + "\"\\ud83d\\ud83d\\ude00\",\"\\ud83d\\uzzzz\"]");
        parser.beginArray();

        assertEquals("\ud83d\ude00", parser.nextString());
        assertEquals("\ufffd", parser.nextString());
        assertEquals("\ufffd", parser.nextString());
        assertEquals("\ufffdx", parser.nextString());
        assertEquals("\ufffdA", parser.nextString());
        assertEquals("\ufffd\ud83d\ude00", parser.nextString());
        assertThrows(GeometryDataException.class, parser::nextString);
    }

    /**
     * Checks UTF-8 sequences of 1 to 4 bytes.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextString_whenUtf8OfOneToFourBytes_decodesThem() throws IOException, GeometryDataException {
        final var text = "a\u00e9\u20ac\ud83d\ude00\u07ff\u0800\uffff\udbff\udfff";
        final var parser = parser("\"" + text + "\"");

        assertEquals(text, parser.nextString());
    }

    /**
     * Checks that malformed UTF-8 is rejected.
     *
     * @param bytes bytes of the string, as ISO-8859-1 text.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\u00c0\u0080", "\u00c1\u00bf", "\u0080", "\u00bf", "\u00c2", "\u00c2a",
            "\u00e0\u0080\u0080",
            "\u00e0\u009f\u00bf", "\u00ed\u00a0\u0080", "\u00ed\u00bf\u00bf", "\u00e2\u0082",
            "\u00f0\u0080\u0080\u0080",
            "\u00f0\u008f\u00bf\u00bf", "\u00f4\u0090\u0080\u0080", "\u00f5\u0080\u0080\u0080", "\u00ff", "\u00fe",
            "\u00f0\u009f\u0098"})
    void nextString_whenMalformedUtf8_throwsGeometryDataException(final String bytes) {
        final var content = bytes.getBytes(StandardCharsets.ISO_8859_1);
        final var data = new byte[content.length + 2];
        data[0] = '"';
        System.arraycopy(content, 0, data, 1, content.length);
        data[data.length - 1] = '"';

        assertThrows(GeometryDataException.class, () -> parser(data, true).nextString());
    }

    /**
     * Checks that malformed strings and structures are rejected.
     *
     * @param json malformed document.
     */
    @ParameterizedTest
    @ValueSource(strings = {"01", "-01", "+1", ".5", "-.5", "1.", "1.e5", "1e", "1e+", "-", "NaN", "Infinity",
            "-Infinity",
            "0x10", "[1,]", "[,1]", "[1 2]", "[1,,2]", "{\"a\":1,}", "{,}", "{\"a\" 1}", "{\"a\":}", "{a:1}", "{1:1}",
            "{\"a\":1 \"b\":2}", "/* c */ 1", "// c\n1", "[1] // c", "'a'", "tru", "nul", "falsy", "truee", "nulll",
            "\"a\nb\"", "\"a\tb\"", "\"\u0001\"", "\"\\x\"", "\"\\U0041\"", "\"\\u12\"", "\"\\u12g4\"",
            "\"abc", "\"abc\\",
            "\"\\", "[", "{", "[1", "{\"a\"", "{\"a\":", "{\"a\":1", "]", "}", "[}", "{]", "1 2", "[1]]", "{\"a\":1}}",
            "   ", "\u0000", "\\", "[1,2", "{\"a\":[}", "[\"a\":1]", "{\"a\",1}", "1e5.5", "1.5.5", "--1", "- 1", "1-"})
    void skipValue_whenMalformedInput_throwsGeometryDataException(final String json) {
        final var parser = assertDoesNotThrow(() -> parser(json));

        final var exception = assertThrows(GeometryDataException.class, () -> {
            parser.skipValue();
            parser.endDocument();
        });

        assertTrue(exception.getMessage().contains("byte position"));
    }

    /**
     * Checks that every proper prefix of a document is rejected.
     */
    @Test
    void skipValue_whenDocumentIsTruncated_throwsGeometryDataException() {
        for (var length = 0; length < TRUNCATABLE.length(); length++) {
            final var prefix = TRUNCATABLE.substring(0, length);
            final var parser = assertDoesNotThrow(() -> parser(prefix.isEmpty() ? " " : prefix));

            assertThrows(GeometryDataException.class, () -> {
                parser.skipValue();
                parser.endDocument();
            }, prefix);
        }
    }

    /**
     * Checks that the complete document is accepted.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void skipValue_whenDocumentIsComplete_consumesIt() throws IOException, GeometryDataException {
        final var parser = parser("  " + TRUNCATABLE + " \n\t\r ");

        parser.skipValue();

        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that only white space may follow the document.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void endDocument_whenDataFollows_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var parser = parser("[] x");
        parser.beginArray();
        parser.endArray();

        assertThrows(GeometryDataException.class, parser::endDocument);
    }

    /**
     * Checks that a document that is not finished is rejected.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void endDocument_whenValueIsPending_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var parser = parser("[1]");
        parser.beginArray();

        assertThrows(GeometryDataException.class, parser::endDocument);
    }

    /**
     * Checks that a name cannot be skipped as a value.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void skipValue_whenNextTokenIsName_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var parser = parser("{\"a\":1}");
        parser.beginObject();

        assertThrows(GeometryDataException.class, parser::skipValue);
    }

    /**
     * Checks that skipping validates the strings it skips.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void skipValue_whenSkippedStringHasUnknownEscape_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var parser = parser("{\"a\":\"\\q\",\"b\":1}");
        parser.beginObject();
        parser.nextName();

        assertThrows(GeometryDataException.class, parser::skipValue);
    }

    /**
     * Checks that a skipped string longer than the buffer, with plain, escaped and UTF-8 characters, is consumed up to
     * its closing quote.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void skipValue_whenLongStringMixesPlainEscapedAndUtf8Characters_consumesIt(final boolean mapped)
            throws IOException, GeometryDataException {
        final var text = "abcXYZ019+/=".repeat(BUFFER_SIZE) + "\\\"\\u00e9\u00e9" + "QRS".repeat(BUFFER_SIZE / 2);
        final var json = "{\"image\":\"" + text + "\",\"next\":" + NEXT_VALUE + "}";
        final var parser = parser(json.getBytes(StandardCharsets.UTF_8), mapped);
        parser.beginObject();
        assertEquals("image", parser.nextName());

        parser.skipValue();

        assertEquals("next", parser.nextName());
        assertEquals(NEXT_VALUE, parser.nextInt());
        parser.endObject();
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a control character in a long skipped string is rejected after the plain characters before it.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void skipValue_whenLongStringHasControlCharacter_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var parser = parser("[\"" + "abc".repeat(BUFFER_SIZE) + "\n\"]");
        parser.beginArray();

        assertThrows(GeometryDataException.class, parser::skipValue);
    }

    /**
     * Checks that a long skipped string that is not terminated is rejected.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void skipValue_whenLongStringIsNotTerminated_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        final var parser = parser("[\"" + "abc".repeat(BUFFER_SIZE));
        parser.beginArray();

        assertThrows(GeometryDataException.class, parser::skipValue);
    }

    /**
     * Checks that a byte order mark at the start is skipped.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void peek_whenByteOrderMarkAtStart_skipsIt(final boolean mapped) throws IOException, GeometryDataException {
        final var parser = parser(withBom("[7]"), mapped);

        parser.beginArray();
        assertEquals(SINGLE_VALUE, parser.nextInt());
        parser.endArray();
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a byte order mark that is not at the start is not accepted as data.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void hasNext_whenByteOrderMarkInTheMiddle_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var parser = parser(new byte[]{'[', BOM_FIRST, BOM_SECOND, BOM_THIRD, ']'}, true);
        parser.beginArray();

        assertThrows(GeometryDataException.class, parser::hasNext);
    }

    /**
     * Checks that only the given range is parsed, and that positions are absolute.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void getPosition_whenRangeInsideFile_isAbsoluteAndStopsAtTheEnd(final boolean mapped)
            throws IOException, GeometryDataException {
        final var prefix = "xxxx";
        final var json = "[1,2]";
        final var data = (prefix + json + "yyyy,3]").getBytes(StandardCharsets.UTF_8);
        final var fileAccess = open(data, mapped);
        final var parser = new JsonParser(fileAccess, prefix.length(), prefix.length() + json.length());

        assertEquals(prefix.length(), parser.getPosition());
        parser.beginArray();
        assertEquals(prefix.length() + 1, parser.getPosition());
        assertEquals(1, parser.nextInt());
        assertEquals(2, parser.nextInt());
        parser.endArray();
        assertEquals(prefix.length() + json.length(), parser.getPosition());
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a range that ends inside a document is reported as truncated.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void peek_whenRangeEndsInsideDocument_throwsGeometryDataException() throws IOException {
        final var data = "[1,2,3]".getBytes(StandardCharsets.UTF_8);
        final var parser = new JsonParser(open(data, true), 0, 4);
        assertDoesNotThrow(parser::beginArray);
        assertDoesNotThrow(parser::nextInt);
        assertDoesNotThrow(parser::nextInt);

        assertThrows(GeometryDataException.class, parser::hasNext);
    }

    /**
     * Checks that a stored position of a value can be read again.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void seek_whenPositionOfValueStored_continuesAtTheValue(final boolean mapped)
            throws IOException, GeometryDataException {
        final var parser = parser("{\"a\":1,\"b\":[10,20],\"c\":3}", mapped);
        parser.beginObject();
        parser.nextName();
        parser.skipValue();
        parser.nextName();
        final var position = parser.getPosition();
        final var depth = 1;
        parser.skipValue();
        assertEquals("c", parser.nextName());
        assertEquals(LAST_MEMBER, parser.nextInt());

        parser.seek(position, depth);

        parser.beginArray();
        assertEquals(FIRST_ELEMENT, parser.nextInt());
        assertEquals(SECOND_ELEMENT, parser.nextInt());
        parser.endArray();
        assertEquals("c", parser.nextName());
        assertEquals(LAST_MEMBER, parser.nextInt());
        parser.endObject();
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a position far from the buffer can be reached.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void seek_whenPositionOutsideBuffer_continuesThere(final boolean mapped) throws IOException, GeometryDataException {
        final var filler = " ".repeat(3 * BUFFER_SIZE);
        final var parser = parser("{\"a\":" + filler + "5,\"b\":" + filler + "6}", mapped);
        parser.beginObject();
        parser.nextName();
        final var first = parser.getPosition();
        assertEquals(FIRST_MEMBER, parser.nextInt());
        parser.nextName();
        final var second = parser.getPosition();
        assertEquals(SECOND_MEMBER, parser.nextInt());

        parser.seek(second, 1);
        assertEquals(SECOND_MEMBER, parser.nextInt());
        parser.seek(first, 1);
        assertEquals(FIRST_MEMBER, parser.nextInt());
        assertEquals("b", parser.nextName());
        assertEquals(SECOND_MEMBER, parser.nextInt());
        parser.endObject();
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that seeking to the start restarts the document, even when it has a byte order mark.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void seek_whenPositionIsStart_restartsTheDocument() throws IOException, GeometryDataException {
        final var parser = parser(withBom("[1]"), true);
        parser.skipValue();
        parser.endDocument();

        parser.seek(0, 0);

        parser.beginArray();
        assertEquals(1, parser.nextInt());
        parser.endArray();
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that invalid seeks are rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenInvalidArguments_throwsIllegalArgumentException() throws IOException {
        final var parser = new JsonParser(open("   [1]   ".getBytes(StandardCharsets.UTF_8), true), 2, RANGE_END);

        assertThrows(IllegalArgumentException.class, () -> parser.seek(1, 0));
        assertThrows(IllegalArgumentException.class, () -> parser.seek(RANGE_END + 1, 0));
        assertThrows(IllegalArgumentException.class, () -> parser.seek(2, -1));
        assertThrows(IllegalArgumentException.class, () -> parser.seek(2, MAX_DEPTH + 1));
    }

    /**
     * Checks tokens and characters that cross the end of the buffer.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nextString_whenCharactersCrossEndOfBuffer_decodesThem(final boolean mapped)
            throws IOException, GeometryDataException {
        final var tokens = new String[][]{
                {"\"abc\"", "abc"},
                {"\"a\u00e9b\"", "a\u00e9b"},
                {"\"a\u20acb\"", "a\u20acb"},
                {"\"a\ud83d\ude00b\"", "a\ud83d\ude00b"},
                {"\"a\\u00e9b\"", "a\u00e9b"},
                {"\"a\\ud83d\\ude00b\"", "a\ud83d\ude00b"},
                {"\"a\\ud83d\\u0041b\"", "a\ufffdAb"},
                {"\"a\\\"b\"", "a\"b"}};
        for (final var token : tokens) {
            for (var pad = BUFFER_SIZE - token[0].length() - PADDING_RANGE; pad <= BUFFER_SIZE + 1; pad++) {
                final var parser = parser("[" + " ".repeat(pad) + token[0] + "]", mapped);
                parser.beginArray();

                assertEquals(token[1], parser.nextString(), token[0] + " " + pad);
                parser.endArray();
            }
        }
    }

    /**
     * Checks numbers and literals that cross the end of the buffer.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nextFloat_whenTokensCrossEndOfBuffer_readsThem(final boolean mapped)
            throws IOException, GeometryDataException {
        final var token = "[-12345.678e-3,true,null,false,1.5]";
        for (var pad = BUFFER_SIZE - token.length() - PADDING_RANGE; pad <= BUFFER_SIZE + 1; pad++) {
            final var parser = parser(" ".repeat(pad) + token, mapped);
            parser.beginArray();

            assertEquals(CROSSING_VALUE, parser.nextFloat(), pad + "");
            assertTrue(parser.nextBoolean());
            parser.nextNull();
            assertFalse(parser.nextBoolean());
            assertEquals(FOLLOWING_VALUE, parser.nextFloat());
            parser.endArray();
            parser.endDocument();
        }
    }

    /**
     * Checks that nesting up to the limit is accepted.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void skipValue_whenNestingAtLimit_consumesIt() throws IOException, GeometryDataException {
        final var parser = parser("[".repeat(MAX_DEPTH) + "]".repeat(MAX_DEPTH));

        parser.skipValue();

        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that deeper nesting is rejected with a clear error.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void skipValue_whenNestingOverLimit_throwsGeometryDataException() throws IOException {
        final var parser = parser("[".repeat(MAX_DEPTH + 1) + "]".repeat(MAX_DEPTH + 1));

        final var exception = assertThrows(GeometryDataException.class, parser::skipValue);

        assertTrue(exception.getMessage().contains("Nesting deeper than " + MAX_DEPTH));
    }

    /**
     * Checks that a string that is too long is rejected, but can be skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextString_whenStringTooLong_throwsGeometryDataExceptionButSkipWorks()
            throws IOException, GeometryDataException {
        final var json = "\"" + "a".repeat(TOO_LONG_STRING) + "\"";

        final var exception = assertThrows(GeometryDataException.class, () -> parser(json).nextString());
        final var parser = parser(json);
        parser.skipValue();

        assertTrue(exception.getMessage().contains("over the limit"));
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a number that is too long is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextDouble_whenNumberTooLong_throwsGeometryDataException() throws IOException {
        final var parser = parser("1" + "0".repeat(TOO_LONG_NUMBER));

        final var exception = assertThrows(GeometryDataException.class, parser::nextDouble);

        assertTrue(exception.getMessage().contains("over the limit"));
    }

    /**
     * Checks that numbers are converted as {@link Float#parseFloat(String)} does.
     *
     * @param text number.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0", "-0", "0.0", "-0.0", "0e999999", "1", "-1", "0.5", "123.456", "1e5", "1E-5", "1.5e+3",
            "3.4028235E38", "3.4028234E38", "-3.4028235E38", "1.4E-45", "1.17549435E-38", "1.17549421E-38", "1e-45",
            "7e-46", "1e-60", "4.9E-324", "16777217", "16777219", "0.1", "0.3", "1e22", "1e23", "1e-22", "1e-23",
            "123456789012345678", "9007199254740993", "9007199254740992", "100000000000000000000000000000000000001",
            "0.000001", "1000000000000000000000000000000000000000e-3", "340282356779733661637539395458142568447",
            "8388608.5", "16777216.5", "16777217.5"})
    void nextFloat_whenValidNumber_equalsFloatParseFloat(final String text) throws IOException, GeometryDataException {
        final var parser = parser(text);

        final var value = parser.nextFloat();

        assertEquals(Float.floatToIntBits(Float.parseFloat(text)), Float.floatToIntBits(value), text);
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that numbers are converted as {@link Double#parseDouble(String)} does.
     *
     * @param text number.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0", "-0", "-0.0", "1", "-1.5", "0.1", "123.456e2", "1e22", "1e23", "1e-22", "1e-23",
            "4.9E-324", "1.7976931348623157E308", "123456789012345678901234567890", "9007199254740993", "2.5e-5"})
    void nextDouble_whenValidNumber_equalsDoubleParseDouble(final String text)
            throws IOException, GeometryDataException {
        final var parser = parser(text);

        final var value = parser.nextDouble();

        assertEquals(Double.doubleToLongBits(Double.parseDouble(text)), Double.doubleToLongBits(value), text);
    }

    /**
     * Checks that negative zero keeps its sign.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed.
     */
    @Test
    void nextFloat_whenNegativeZero_keepsSign() throws IOException, GeometryDataException {
        assertEquals(Float.floatToIntBits(NEGATIVE_ZERO_FLOAT), Float.floatToIntBits(parser("-0").nextFloat()));
        assertEquals(Double.doubleToLongBits(NEGATIVE_ZERO_DOUBLE), Double.doubleToLongBits(parser("-0").nextDouble()));
        assertEquals(0, parser("-0").nextInt());
    }

    /**
     * Checks that the largest float is read exactly.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed.
     */
    @Test
    void nextFloat_whenFloatMaxValue_isExact() throws IOException, GeometryDataException {
        assertEquals(Float.MAX_VALUE, parser(Float.toString(Float.MAX_VALUE)).nextFloat());
        assertEquals(-Float.MAX_VALUE, parser(Float.toString(-Float.MAX_VALUE)).nextFloat());
        assertEquals(Float.MIN_VALUE, parser(Float.toString(Float.MIN_VALUE)).nextFloat());
        assertEquals(Float.MIN_NORMAL, parser(Float.toString(Float.MIN_NORMAL)).nextFloat());
    }

    /**
     * Checks that numbers that overflow a float are rejected.
     *
     * @param text number.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1e39", "-1e39", "3.4028236E38", "340282356779733661637539395458142568448",
            "340282356779733661637539395458142568449",
            "1e999999999999", "1e2147483648"})
    void nextFloat_whenNumberOverflows_throwsGeometryDataException(final String text) {
        final var parser = assertDoesNotThrow(() -> parser(text));

        assertThrows(GeometryDataException.class, parser::nextFloat);
    }

    /**
     * Checks that numbers that overflow a double are rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextDouble_whenNumberOverflows_throwsGeometryDataException() throws IOException {
        assertThrows(GeometryDataException.class, parser("1e309")::nextDouble);
        assertThrows(GeometryDataException.class, parser("-1e999999999")::nextDouble);
    }

    /**
     * Checks the limits of integers.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed.
     */
    @Test
    void nextLong_whenLimits_readsThemAndRejectsOverflow() throws IOException, GeometryDataException {
        assertEquals(Long.MAX_VALUE, parser("9223372036854775807").nextLong());
        assertEquals(Long.MIN_VALUE, parser("-9223372036854775808").nextLong());
        assertEquals(0L, parser("0").nextLong());
        assertThrows(GeometryDataException.class, parser("9223372036854775808")::nextLong);
        assertThrows(GeometryDataException.class, parser("-9223372036854775809")::nextLong);
        assertThrows(GeometryDataException.class, parser("99999999999999999999")::nextLong);
    }

    /**
     * Checks the limits of 32-bit integers.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed.
     */
    @Test
    void nextInt_whenLimits_readsThemAndRejectsOverflow() throws IOException, GeometryDataException {
        assertEquals(Integer.MAX_VALUE, parser("2147483647").nextInt());
        assertEquals(Integer.MIN_VALUE, parser("-2147483648").nextInt());
        assertThrows(GeometryDataException.class, parser("2147483648")::nextInt);
        assertThrows(GeometryDataException.class, parser("-2147483649")::nextInt);
    }

    /**
     * Checks that numbers with fraction or exponent are not integers.
     *
     * @param text number.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1.0", "1e2", "1E0", "-0.5"})
    void nextLong_whenNumberIsNotInteger_throwsGeometryDataException(final String text) {
        final var parser = assertDoesNotThrow(() -> parser(text));

        assertThrows(GeometryDataException.class, parser::nextLong);
    }

    /**
     * Checks 100000 random floats against {@link Float#parseFloat(String)}, written in several forms.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nextFloats_whenRandomFloats_equalFloatParseFloat(final boolean mapped)
            throws IOException, GeometryDataException {
        final var random = new Random(SEED);
        final var texts = new String[RANDOM_FLOATS];
        final var builder = new StringBuilder("[");
        for (var i = 0; i < RANDOM_FLOATS; i++) {
            final var kind = random.nextInt(3);
            if (kind == 0) {
                var f = Float.intBitsToFloat(random.nextInt());
                while (Float.isNaN(f) || Float.isInfinite(f)) {
                    f = Float.intBitsToFloat(random.nextInt());
                }
                texts[i] = Float.toString(f);
            } else if (kind == 1) {
                texts[i] = (random.nextBoolean() ? "-" : "") + (random.nextInt(Integer.MAX_VALUE) + 1)
                        + "e" + (random.nextInt(EXPONENT_RANGE) - EXPONENT_RANGE / 2);
            } else {
                final var digits = Long.toString(Math.abs(random.nextLong() % DIGITS_LIMIT) + 10);
                final var exponent = random.nextInt(DECIMAL_EXPONENT_RANGE) - DECIMAL_EXPONENT_RANGE / 2;
                texts[i] = digits.charAt(0) + "." + digits.substring(1) + "E" + exponent;
            }
            builder.append(i == 0 ? "" : ",").append(texts[i]);
        }
        builder.append(']');
        final var parser = parser(builder.toString().getBytes(StandardCharsets.UTF_8), mapped);

        final var values = parser.nextFloats(RANDOM_FLOATS);

        assertEquals(RANDOM_FLOATS, values.length);
        for (var i = 0; i < RANDOM_FLOATS; i++) {
            final var expected = Float.parseFloat(texts[i]);
            assertEquals(Float.floatToIntBits(expected), Float.floatToIntBits(values[i]), texts[i]);
        }
    }

    /**
     * Checks integers that are exactly at, or around, the midpoint of two floats.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextFloat_whenNearMidpointOfTwoFloats_roundsOnlyOnce() throws IOException, GeometryDataException {
        final var random = new Random(SEED);
        for (var i = 0; i < RANDOM_MIDPOINTS; i++) {
            final var f = (float) (random.nextInt(Integer.MAX_VALUE) | FIRST_INEXACT);
            final var midpoint = (long) (f + Math.ulp(f) / 2.0);
            for (var delta = -1; delta <= 1; delta++) {
                final var text = Long.toString(midpoint + delta);
                assertEquals(Float.parseFloat(text), parser(text).nextFloat(), text);
            }
        }
    }

    /**
     * Checks that nulls are read as NaN in float arrays.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextFloats_whenNullValues_areReadAsNaN() throws IOException, GeometryDataException {
        final var values = parser("[1.5, null, -2]").nextFloats(THREE);

        assertEquals(THREE, values.length);
        assertEquals(FOLLOWING_VALUE, values[0]);
        assertTrue(Float.isNaN(values[1]));
        assertEquals(NEGATIVE_FLOAT, values[2]);
    }

    /**
     * Checks arrays of floats whose length is not known and that are long.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextFloats_whenLengthUnknown_growsAsNeeded() throws IOException, GeometryDataException {
        final var builder = new StringBuilder("[");
        for (var i = 0; i < LONG_ARRAY; i++) {
            builder.append(i == 0 ? "" : ",").append(i).append(".5");
        }
        builder.append(']');

        final var values = parser(builder.toString()).nextFloats(-1);

        assertEquals(LONG_ARRAY, values.length);
        assertEquals(LONG_ARRAY - 1 + 0.5f, values[LONG_ARRAY - 1]);
        assertEquals(0, parser("[]").nextFloats(-1).length);
        assertEquals(0, parser("[]").nextFloats(0).length);
    }

    /**
     * Checks that a different number of elements than expected is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextFloats_whenNumberOfElementsIsNotExpected_throwsGeometryDataException() throws IOException {
        assertThrows(GeometryDataException.class, () -> parser("[1,2]").nextFloats(THREE));
        assertThrows(GeometryDataException.class, () -> parser("[1,2,3]").nextFloats(2));
    }

    /**
     * Checks that an expected count that cannot fit in the bytes left is rejected before allocating.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextFloats_whenExpectedCountExceedsBytesLeft_throwsGeometryDataException() throws IOException {
        final var parser = parser("[1,2,3]");

        final var exception = assertThrows(GeometryDataException.class, () -> parser.nextFloats(Integer.MAX_VALUE));

        assertTrue(exception.getMessage().contains("do not fit"));
    }

    /**
     * Checks that an expected count lower than -1 is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextInts_whenExpectedLowerThanMinusOne_throwsIllegalArgumentException() throws IOException {
        final var parser = parser("[1]");

        assertThrows(IllegalArgumentException.class, () -> parser.nextInts(INVALID_EXPECTED));
    }

    /**
     * Checks arrays of integers.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextInts_whenIntegers_readsThem() throws IOException, GeometryDataException {
        assertArrayEquals(new int[]{0, 1, -2, Integer.MAX_VALUE}, parser("[0, 1,-2,2147483647]").nextInts(FOUR));
        assertArrayEquals(new int[]{3, 4}, parser("[3,4]").nextInts(-1));
    }

    /**
     * Checks that nulls and decimals are not accepted as integers.
     *
     * @param json array.
     */
    @ParameterizedTest
    @ValueSource(strings = {"[1,null]", "[1.5]", "[\"1\"]", "[1,2", "{}", "[1,2]x"})
    void nextInts_whenInvalidElements_throwsGeometryDataException(final String json) {
        final var parser = assertDoesNotThrow(() -> parser(json));

        assertThrows(GeometryDataException.class, () -> {
            parser.nextInts(-1);
            parser.endDocument();
        });
    }

    /**
     * Checks arrays of unsigned bytes.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @Test
    void nextUnsignedBytes_whenValuesInRange_readsThem() throws IOException, GeometryDataException {
        assertArrayEquals(new short[]{0, 1, 255}, parser("[0,1,255]").nextUnsignedBytes(THREE));
        assertArrayEquals(new short[]{7}, parser("[7]").nextUnsignedBytes(-1));
    }

    /**
     * Checks that values out of 0 to 255 are rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextUnsignedBytes_whenValueOutOfRange_throwsGeometryDataException() throws IOException {
        assertThrows(GeometryDataException.class, () -> parser("[256]").nextUnsignedBytes(-1));
        assertThrows(GeometryDataException.class, () -> parser("[-1]").nextUnsignedBytes(1));
    }

    /**
     * Checks that each decoded block reaches the sink and that the whole is equal to the original.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void nextBase64_whenLongString_givesTheDecodedBytesByBlocks(final boolean mapped)
            throws IOException, GeometryDataException {
        final var data = new byte[BASE64_LENGTH];
        new Random(SEED).nextBytes(data);
        final var output = new ByteArrayOutputStream();
        final var sink = collector(output);
        final var parser = parser("\"" + Base64.getEncoder().encodeToString(data) + "\"", mapped);

        final var length = parser.nextBase64(sink);

        assertEquals(BASE64_LENGTH, length);
        assertArrayEquals(data, output.toByteArray());
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks every length of padding.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextBase64_whenEveryPadding_decodesIt() throws IOException, GeometryDataException {
        final var texts = new String[]{"", "f", "fo", "foo", "foob", "fooba", "foobar"};
        for (final var text : texts) {
            final var output = new ByteArrayOutputStream();
            final var encoded = Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));

            parser("\"" + encoded + "\"").nextBase64(collector(output));

            assertEquals(text, output.toString(StandardCharsets.UTF_8), encoded);
        }
    }

    /**
     * Checks that escapes of the string are decoded before the base64.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextBase64_whenEscapesInString_decodesThem() throws IOException, GeometryDataException {
        final var expected = new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0xFD, (byte) 0xFB, (byte) 0xEF};
        final var encoded = Base64.getEncoder().encodeToString(expected);
        final var escaped = encoded.replace("/", "\\/").replace("+", "\\u002B").replace("=", "\\u003d");
        final var output = new ByteArrayOutputStream();

        parser("\"" + escaped + "\"").nextBase64(collector(output));

        assertArrayEquals(expected, output.toByteArray());
    }

    /**
     * Checks that wrong padding and wrong characters are rejected.
     *
     * @param text content of the string.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Zg=", "Zg", "Z", "Z===", "Zm9vY", "Zg==x", "=Zg=", "Zg=a", "Zm9v=", "Zm9v====", "Zg===",
            "Zm 9v", "Zm9\u00e9", "Zm-v", "Zm_v", "Zm9v\\n", "Z\u20ac==", "====", "=", "Zg=\\u003d\\u003d",
            "Zm9v\\u0000"})
    void nextBase64_whenInvalidString_throwsGeometryDataException(final String text) {
        final var parser = assertDoesNotThrow(() -> parser("\"" + text + "\""));
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextBase64(sink));
    }

    /**
     * Checks that a token that is not a string is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextBase64_whenNotAString_throwsGeometryDataException() throws IOException {
        final var parser = parser("[1]");
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextBase64(sink));
    }

    /**
     * Checks that the media type is returned and the data is decoded.
     *
     * @param mediaType media type to be written in the URI.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"application/octet-stream", "image/png", "text/plain;charset=utf-8", "",
            "model/gltf-buffer"})
    void nextDataUri_whenBase64DataUri_returnsMediaTypeAndDecodesData(final String mediaType)
            throws IOException, GeometryDataException {
        final var output = new ByteArrayOutputStream();
        final var parser = parser("[\"data:" + mediaType + ";base64," + DATA_URI_BASE64 + "\",1]");
        parser.beginArray();

        final var result = parser.nextDataUri(collector(output));

        assertEquals(mediaType, result);
        assertEquals(DATA_URI_TEXT, output.toString(StandardCharsets.UTF_8));
        assertEquals(1, parser.nextInt());
        assertDoesNotThrow(parser::endArray);
    }

    /**
     * Checks that the data is given by blocks and is equal to the original.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextDataUri_whenLongData_givesTheDecodedBytes() throws IOException, GeometryDataException {
        final var data = new byte[BASE64_LENGTH];
        new Random(SEED).nextBytes(data);
        final var output = new ByteArrayOutputStream();
        final var parser = parser("\"data:application/octet-stream;base64,"
                + Base64.getEncoder().encodeToString(data) + "\"");

        parser.nextDataUri(collector(output));

        assertArrayEquals(data, output.toByteArray());
        assertDoesNotThrow(parser::endDocument);
    }

    /**
     * Checks that a prefix without {@code ;base64} is rejected.
     *
     * @param prefix text before the comma, after {@code data:}.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"image/png", "", "image/png;base", "image/png;BASE64", "image/png;base64;charset=utf-8",
            "base64"})
    void nextDataUri_whenMissingBase64Marker_throwsGeometryDataException(final String prefix) throws IOException {
        final var parser = parser("\"data:" + prefix + "," + DATA_URI_BASE64 + "\"");
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextDataUri(sink));
    }

    /**
     * Checks that percent characters of the media type are kept as they are written.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextDataUri_whenPercentCharacters_keepsThemInTheMediaType() throws IOException, GeometryDataException {
        final var output = new ByteArrayOutputStream();
        final var parser = parser("\"data:text/pl%61in;base64," + DATA_URI_BASE64 + "\"");

        final var result = parser.nextDataUri(collector(output));

        assertEquals("text/pl%61in", result);
        assertEquals(DATA_URI_TEXT, output.toString(StandardCharsets.UTF_8));
    }

    /**
     * Checks that escapes are decoded in the prefix and in the data.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextDataUri_whenEscapes_decodesThem() throws IOException, GeometryDataException {
        final var expected = new byte[]{(byte) 0xFF, (byte) 0xFE, (byte) 0xFD, (byte) 0xFB, (byte) 0xEF};
        final var encoded = Base64.getEncoder().encodeToString(expected).replace("/", "\\/").replace("+", "\\u002B");
        final var output = new ByteArrayOutputStream();
        final var parser = parser("\"d\\u0061ta:image\\/png;base64," + encoded + "\"");

        final var result = parser.nextDataUri(collector(output));

        assertEquals("image/png", result);
        assertArrayEquals(expected, output.toByteArray());
    }

    /**
     * Checks that a string that is not a data URI, or a token that is not a string, is rejected.
     *
     * @param json document to be parsed.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"buffer.bin\"", "\"dat\"", "\"\"", "\"data:image/png;base64\"", "\"Data:a;base64,Zg==\"",
            "[1]"})
    void nextDataUri_whenNotADataUri_throwsGeometryDataException(final String json) throws IOException {
        final var parser = parser(json);
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextDataUri(sink));
    }

    /**
     * Checks that a prefix over the limit of a string is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void nextDataUri_whenPrefixTooLong_throwsGeometryDataException() throws IOException {
        final var parser = parser("\"data:" + "a".repeat(TOO_LONG_STRING) + ";base64,Zg==\"");
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextDataUri(sink));
    }

    /**
     * Checks that a prefix that crosses the end of the buffer is read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextDataUri_whenPrefixCrossesTheBuffer_decodesIt() throws IOException, GeometryDataException {
        for (var offset = 0; offset < PADDING_RANGE; offset++) {
            final var output = new ByteArrayOutputStream();
            final var filler = "x".repeat(BUFFER_SIZE - offset);
            final var parser = parser("[\"" + filler + "\",\"data:image/png;base64," + DATA_URI_BASE64 + "\"]");
            parser.beginArray();
            assertEquals(filler, parser.nextString());

            assertTrue(parser.peekStringStartsWith("data:"), "offset " + offset);
            final var result = parser.nextDataUri(collector(output));

            assertEquals("image/png", result, "offset " + offset);
            assertEquals(DATA_URI_TEXT, output.toString(StandardCharsets.UTF_8), "offset " + offset);
        }
    }

    /**
     * Checks that invalid base64 after the prefix is rejected.
     *
     * @param data content after the comma.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"Zg=", "Z", "Zm 9v", "Zg==x", "Zm-v"})
    void nextDataUri_whenInvalidBase64_throwsGeometryDataException(final String data) throws IOException {
        final var parser = parser("\"data:image/png;base64," + data + "\"");
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextDataUri(sink));
    }

    /**
     * Checks that an unterminated string is rejected, either in the prefix or in the data.
     *
     * @param json document to be parsed.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"data:image/png", "\"data:image/png;base64,Zm9v", "\"data:image/png;base64,Zg=="})
    void nextDataUri_whenUnterminatedString_throwsGeometryDataException(final String json) throws IOException {
        final var parser = parser(json);
        final var sink = mock(Base64Sink.class);

        assertThrows(GeometryDataException.class, () -> parser.nextDataUri(sink));
    }

    /**
     * Checks that the token is not consumed when the string starts with the prefix.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void peekStringStartsWith_whenStringStartsWithPrefix_returnsTrueWithoutConsuming()
            throws IOException, GeometryDataException {
        final var parser = parser("[\"data:text/plain;base64,Zg==\"]");
        parser.beginArray();
        final var position = parser.getPosition();

        assertTrue(parser.peekStringStartsWith("data:"));
        assertTrue(parser.peekStringStartsWith("data:text/plain;base64,"));
        assertEquals(position, parser.getPosition());
        assertEquals("data:text/plain;base64,Zg==", parser.nextString());
    }

    /**
     * Checks the cases where the next token does not start with the prefix.
     *
     * @param json document to be parsed.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\"buffer.bin\"", "\"dat\"", "\"\"", "\"d\\u0061ta:\"", "7", "[1]", "\"Data:\""})
    void peekStringStartsWith_whenStringDoesNotStartWithPrefix_returnsFalse(final String json)
            throws IOException, GeometryDataException {
        final var parser = parser(json);
        final var position = parser.getPosition();

        assertFalse(parser.peekStringStartsWith("data:"));
        assertEquals(position, parser.getPosition());
    }

    /**
     * Checks that a failure of the sink is propagated.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    @Test
    void nextBase64_whenSinkFails_propagatesTheException() throws IOException, GeometryDataException {
        final var sink = mock(Base64Sink.class);
        doThrow(new IOException()).when(sink).accept(any(), anyInt());
        final var parser = parser("\"Zm9v\"");

        assertThrows(IOException.class, () -> parser.nextBase64(sink));
    }

    /**
     * Checks that both file accesses give the same result for a complete document.
     *
     * @param mapped true to use the mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void skipValue_whenLargeDocument_worksWithBothReaders(final boolean mapped)
            throws IOException, GeometryDataException {
        final var builder = new StringBuilder("{\"items\":[");
        for (var i = 0; i < LONG_ARRAY; i++) {
            builder.append(i == 0 ? "" : ",")
                    .append("{\"id\":").append(i).append(",\"name\":\"item \\u00e9 ").append(i)
                    .append("\",\"values\":[1.5,-2e3,null,true]}");
        }
        builder.append("]}");
        final var parser = parser(builder.toString().getBytes(StandardCharsets.UTF_8), mapped);

        parser.beginObject();
        assertEquals("items", parser.nextName());
        parser.beginArray();
        var count = 0;
        while (parser.hasNext()) {
            parser.beginObject();
            assertEquals("id", parser.nextName());
            assertEquals(count, parser.nextInt());
            assertEquals("name", parser.nextName());
            assertEquals("item \u00e9 " + count, parser.nextString());
            assertEquals("values", parser.nextName());
            parser.skipValue();
            parser.endObject();
            count++;
        }
        parser.endArray();
        parser.endObject();
        parser.endDocument();

        assertEquals(LONG_ARRAY, count);
    }

    /**
     * Checks a sink that collects the blocks in an output stream.
     *
     * @param output where the bytes are collected.
     * @return mock of the sink.
     * @throws IOException           never.
     * @throws GeometryDataException never.
     */
    private static Base64Sink collector(final ByteArrayOutputStream output) throws IOException, GeometryDataException {
        final var sink = mock(Base64Sink.class);
        doAnswer(invocation -> {
            output.write(invocation.<byte[]>getArgument(0), 0, invocation.<Integer>getArgument(1));
            return null;
        }).when(sink).accept(any(), anyInt());
        return sink;
    }

    /**
     * Gets the bytes of a text preceded by a UTF-8 byte order mark.
     *
     * @param json document.
     * @return bytes of the file.
     */
    private static byte[] withBom(final String json) {
        final var content = json.getBytes(StandardCharsets.UTF_8);
        final var data = new byte[content.length + BOM_LENGTH];
        data[0] = BOM_FIRST;
        data[1] = BOM_SECOND;
        data[2] = BOM_THIRD;
        System.arraycopy(content, 0, data, BOM_LENGTH, content.length);
        return data;
    }

    /**
     * Opens a file access over some bytes.
     *
     * @param data   content of the file.
     * @param mapped true to use the mapped file access, false to use the streamed one.
     * @return file access, which is closed after the test.
     * @throws IOException if the file cannot be created.
     */
    private AbstractFileAccess open(final byte[] data, final boolean mapped) throws IOException {
        final var file = Files.createTempFile(tempDir, "json", ".json").toFile();
        Files.write(file.toPath(), data);
        final AbstractFileAccess fileAccess = mapped
                ? new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)
                : new FileAccess(file, FileChannel.MapMode.READ_ONLY);
        fileAccesses.add(fileAccess);
        return fileAccess;
    }

    /**
     * Creates a parser over the whole content of some bytes.
     *
     * @param data   content of the file.
     * @param mapped true to use the mapped file access, false to use the streamed one.
     * @return parser.
     * @throws IOException if the file cannot be created.
     */
    private JsonParser parser(final byte[] data, final boolean mapped) throws IOException {
        return new JsonParser(open(data, mapped), 0, data.length);
    }

    /**
     * Creates a parser over a text, read with the mapped file access.
     *
     * @param json document.
     * @return parser.
     * @throws IOException if the file cannot be created.
     */
    private JsonParser parser(final String json) throws IOException {
        return parser(json.getBytes(StandardCharsets.UTF_8), true);
    }

    /**
     * Creates a parser over a text.
     *
     * @param json   document.
     * @param mapped true to use the mapped file access, false to use the streamed one.
     * @return parser.
     * @throws IOException if the file cannot be created.
     */
    private JsonParser parser(final String json, final boolean mapped) throws IOException {
        return parser(json.getBytes(StandardCharsets.UTF_8), mapped);
    }
}
