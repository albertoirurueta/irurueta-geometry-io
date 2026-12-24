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
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.Base64Sink;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Strict pull parser of JSON documents (RFC 8259) over a range of bytes of a file.
 * <p>
 * This class is generic: it only knows about JSON tokens and knows nothing of meshes. It can read a whole file or
 * only a range of it (for instance the JSON chunk of a container file).
 * <p>
 * A local parser is written because no library of this project provides JSON support, no new runtime dependency is
 * allowed, and the library needs features that general purpose parsers do not offer together: positions of tokens as
 * {@code long} values so that a stored value can be read again later ({@link #getPosition()} and
 * {@link #seek(long, int)}), memory that does not grow with the size of the file (one reusable 64 KB buffer), numbers
 * converted straight from the buffer into primitive arrays without creating a {@link String} for each one, and
 * strings that are decoded by blocks from base64 without being kept in memory.
 * <p>
 * The parser is strict: no leading zeros, plus signs, numbers such as {@code .5} or {@code 1.}, {@code NaN},
 * comments, trailing commas, unescaped control characters or unknown escapes. Malformed UTF-8 is rejected, while an
 * unpaired surrogate written as an escape is replaced by {@code U+FFFD}. A byte order mark at the start of the
 * document is skipped. Nesting is limited to {@value #MAX_DEPTH} levels and the length of a string kept in memory to
 * {@value #MAX_STRING_LENGTH} characters. Every error is reported as a {@link GeometryDataException} that includes the
 * byte position.
 * <p>
 * Numbers are parsed with {@code double} arithmetic when the mantissa is at most 2^53 and the decimal exponent is at
 * most 22 in absolute value, which is exact. {@link Float#parseFloat(String)} is used otherwise, when the result is
 * subnormal or out of range, or when the {@code double} is so close to the midpoint of two floats that rounding twice
 * could give a different result than rounding once.
 * <p>
 * Instances are not thread safe. The file access is not closed by the parser.
 */
public final class JsonParser {

    /**
     * Maximum nesting of arrays and objects.
     */
    static final int MAX_DEPTH = 512;

    /**
     * Maximum number of characters of a string kept in memory.
     */
    static final int MAX_STRING_LENGTH = 1_048_576;

    /**
     * Maximum number of characters of a number.
     */
    static final int MAX_NUMBER_LENGTH = 1024;

    /**
     * Size in bytes of the reusable buffer.
     */
    private static final int BUFFER_SIZE = 65_536;

    /**
     * Size in bytes of the blocks given to a {@link Base64Sink}. It is a multiple of 3.
     */
    private static final int BASE64_BLOCK_SIZE = 12_288;

    /**
     * Initial capacity of the arrays read when their length is not known.
     */
    private static final int INITIAL_BULK_CAPACITY = 1024;

    /**
     * Minimum number of bytes taken by an element of an array, including its separator, except the last one.
     */
    private static final int MIN_ELEMENT_BYTES = 2;

    /**
     * Largest mantissa that is exactly represented by a {@code double}.
     */
    private static final long MAX_EXACT_MANTISSA = 9_007_199_254_740_992L;

    /**
     * Largest power of ten that is exactly represented by a {@code double}.
     */
    private static final int MAX_EXACT_EXPONENT = 22;

    /**
     * Value from which the decimal exponent of a number stops being accumulated.
     */
    private static final int MAX_EXPONENT_VALUE = 100000;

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
     * Smallest integer accumulated so far, divided by ten, that still allows adding a digit.
     */
    private static final long MIN_LONG_DIV_10 = Long.MIN_VALUE / 10;

    /**
     * Largest last digit of a negative integer that does not overflow {@code long}.
     */
    private static final int MIN_LONG_LAST_DIGIT = 8;

    /**
     * Decimal base.
     */
    private static final int TEN = 10;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Mask of the payload of a UTF-8 continuation byte.
     */
    private static final int CONTINUATION_MASK = 0x3F;

    /**
     * Number of payload bits of a UTF-8 continuation byte.
     */
    private static final int CONTINUATION_BITS = 6;

    /**
     * Smallest value of a UTF-8 continuation byte.
     */
    private static final int CONTINUATION_MIN = 0x80;

    /**
     * Largest value of a UTF-8 continuation byte.
     */
    private static final int CONTINUATION_MAX = 0xBF;

    /**
     * First control character that is not allowed in a string.
     */
    private static final int FIRST_NON_CONTROL = 0x20;

    /**
     * First value that is not ASCII.
     */
    private static final int FIRST_NON_ASCII = 0x80;

    /**
     * Smallest valid lead byte of a sequence of 2 bytes (lower ones are overlong).
     */
    private static final int LEAD_2_MIN = 0xC2;

    /**
     * Largest lead byte of a sequence of 2 bytes.
     */
    private static final int LEAD_2_MAX = 0xDF;

    /**
     * Smallest lead byte of a sequence of 3 bytes.
     */
    private static final int LEAD_3_MIN = 0xE0;

    /**
     * Largest lead byte of a sequence of 3 bytes.
     */
    private static final int LEAD_3_MAX = 0xEF;

    /**
     * Lead byte of 3 bytes that needs a second byte over {@link #LEAD_3_MIN_SECOND}.
     */
    private static final int LEAD_3_OVERLONG = 0xE0;

    /**
     * Smallest second byte after {@link #LEAD_3_OVERLONG}.
     */
    private static final int LEAD_3_MIN_SECOND = 0xA0;

    /**
     * Lead byte of 3 bytes that needs a second byte under {@link #LEAD_3_SURROGATE_MAX_SECOND}.
     */
    private static final int LEAD_3_SURROGATE = 0xED;

    /**
     * Largest second byte after {@link #LEAD_3_SURROGATE}, which avoids encoded surrogates.
     */
    private static final int LEAD_3_SURROGATE_MAX_SECOND = 0x9F;

    /**
     * Smallest lead byte of a sequence of 4 bytes.
     */
    private static final int LEAD_4_MIN = 0xF0;

    /**
     * Largest lead byte of a sequence of 4 bytes (higher ones are over U+10FFFF).
     */
    private static final int LEAD_4_MAX = 0xF4;

    /**
     * Smallest second byte after {@link #LEAD_4_MIN}.
     */
    private static final int LEAD_4_MIN_SECOND = 0x90;

    /**
     * Largest second byte after {@link #LEAD_4_MAX}.
     */
    private static final int LEAD_4_MAX_SECOND = 0x8F;

    /**
     * Mask of the payload of the lead byte of 2 bytes.
     */
    private static final int LEAD_2_PAYLOAD = 0x1F;

    /**
     * Mask of the payload of the lead byte of 3 bytes.
     */
    private static final int LEAD_3_PAYLOAD = 0x0F;

    /**
     * Mask of the payload of the lead byte of 4 bytes.
     */
    private static final int LEAD_4_PAYLOAD = 0x07;

    /**
     * Number of hexadecimal digits of a unicode escape.
     */
    private static final int HEX_DIGITS = 4;

    /**
     * Number of bits of a hexadecimal digit.
     */
    private static final int HEX_BITS = 4;

    /**
     * Value of the hexadecimal digit {@code a}.
     */
    private static final int HEX_LETTER_BASE = 10;

    /**
     * Length of a complete unicode escape: a backslash, the letter u and four hexadecimal digits.
     */
    private static final int ESCAPE_LENGTH = 6;

    /**
     * Index of the first hexadecimal digit of a unicode escape.
     */
    private static final int ESCAPE_DIGITS_OFFSET = 2;

    /**
     * First high surrogate.
     */
    private static final int HIGH_SURROGATE_MIN = 0xD800;

    /**
     * Last high surrogate.
     */
    private static final int HIGH_SURROGATE_MAX = 0xDBFF;

    /**
     * First low surrogate.
     */
    private static final int LOW_SURROGATE_MIN = 0xDC00;

    /**
     * Last low surrogate.
     */
    private static final int LOW_SURROGATE_MAX = 0xDFFF;

    /**
     * Replacement character.
     */
    private static final int REPLACEMENT = 0xFFFD;

    /**
     * Value returned when the closing quote of a string is found.
     */
    private static final int END_OF_STRING = -1;

    /**
     * Length of a byte order mark.
     */
    private static final int BOM_LENGTH = 3;

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int BOM_FIRST = 0xEF;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int BOM_SECOND = 0xBB;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int BOM_THIRD = 0xBF;

    /**
     * Number of bits of a base64 digit.
     */
    private static final int BASE64_BITS = 6;

    /**
     * Number of characters of a complete base64 group.
     */
    private static final int BASE64_GROUP = 4;

    /**
     * Number of bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Minimum number of base64 digits of a group that has padding.
     */
    private static final int BASE64_MIN_PADDED_DIGITS = 2;

    /**
     * Number of values of a base64 alphabet table.
     */
    private static final int ASCII_SIZE = 128;

    /**
     * Largest value of an unsigned byte.
     */
    private static final int UNSIGNED_BYTE_MAX = 255;

    /**
     * State of the top level before the value.
     */
    private static final int STATE_TOP_START = 0;

    /**
     * State of the top level after the value.
     */
    private static final int STATE_TOP_DONE = 1;

    /**
     * State of an array that has just been opened.
     */
    private static final int STATE_ARRAY_EMPTY = 2;

    /**
     * State of an array that has elements.
     */
    private static final int STATE_ARRAY_NON_EMPTY = 3;

    /**
     * State of an object that has just been opened.
     */
    private static final int STATE_OBJECT_EMPTY = 4;

    /**
     * State of an object that has members.
     */
    private static final int STATE_OBJECT_NON_EMPTY = 5;

    /**
     * State of an object whose name has been read and waits for its value.
     */
    private static final int STATE_OBJECT_VALUE = 6;

    /**
     * Message suffix with the position.
     */
    private static final String AT_POSITION = " at byte position ";

    /**
     * Message when the document ends too soon.
     */
    private static final String UNEXPECTED_END = "Unexpected end of document";

    /**
     * Message when a string is not closed.
     */
    private static final String UNTERMINATED_STRING = "Unterminated string";

    /**
     * Message for malformed UTF-8.
     */
    private static final String MALFORMED_UTF8 = "Malformed UTF-8";

    /**
     * Message for an invalid unicode escape.
     */
    private static final String INVALID_UNICODE_ESCAPE = "Invalid unicode escape";

    /**
     * Message for an invalid number.
     */
    private static final String INVALID_NUMBER = "Invalid number";

    /**
     * Message for a number that is not an integer.
     */
    private static final String EXPECTED_INTEGER = "Expected an integer";

    /**
     * Message for an integer out of range.
     */
    private static final String INTEGER_OUT_OF_RANGE = "Integer out of range";

    /**
     * Message for an invalid base64 string.
     */
    private static final String INVALID_BASE64 = "Invalid base64 string";

    /**
     * Scheme that starts a data URI.
     */
    private static final String DATA_URI_SCHEME = "data:";

    /**
     * Marker that ends the prefix of a base64 data URI, before the comma.
     */
    private static final String DATA_URI_BASE64_MARKER = ";base64";

    /**
     * Message for a string that is not a base64 data URI.
     */
    private static final String INVALID_DATA_URI = "Invalid data URI: base64 data URI expected";

    /**
     * Message for a string over the limit.
     */
    private static final String STRING_TOO_LONG = "String over the limit of " + MAX_STRING_LENGTH + " characters";

    /**
     * Message for a number over the limit.
     */
    private static final String NUMBER_TOO_LONG = "Number over the limit of " + MAX_NUMBER_LENGTH + " bytes";

    /**
     * Float negative zero.
     */
    private static final float NEGATIVE_ZERO_FLOAT = -0.0f;

    /**
     * Double negative zero.
     */
    private static final double NEGATIVE_ZERO_DOUBLE = -0.0;

    /**
     * Number of continuation bytes of a sequence of 4 bytes.
     */
    private static final int FOUR_BYTE_CONTINUATIONS = 3;

    /**
     * Message for a trailing comma.
     */
    private static final String TRAILING_COMMA = "Trailing comma";

    /**
     * Exact powers of ten that fit in a {@code double}.
     */
    private static final double[] POW10 = buildPowersOfTen();

    /**
     * Value of each ASCII character in the base64 alphabet, or -1.
     */
    private static final byte[] BASE64_VALUES = buildBase64Values();

    /**
     * File access to the bytes.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * Position of the first byte of the range.
     */
    private final long start;

    /**
     * Position after the last byte of the range.
     */
    private final long end;

    /**
     * Reusable buffer.
     */
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /**
     * State of each nesting level. Index 0 is the top level.
     */
    private final int[] stack = new int[MAX_DEPTH + 1];

    /**
     * Characters of the number being parsed.
     */
    private final byte[] number = new byte[MAX_NUMBER_LENGTH];

    /**
     * Characters of the string being read.
     */
    private final StringBuilder text = new StringBuilder();

    /**
     * Position of the first byte of the buffer.
     */
    private long bufferStart;

    /**
     * Index in the buffer of the next byte.
     */
    private int bufferPos;

    /**
     * Number of valid bytes in the buffer.
     */
    private int bufferLimit;

    /**
     * Indicates that the first bytes of the range have been read, so the byte order mark has been checked.
     */
    private boolean started;

    /**
     * Current nesting level.
     */
    private int depth;

    /**
     * Token found by {@link #peek()} and not consumed yet.
     */
    private Token peeked;

    /**
     * Block of decoded bytes of base64 strings.
     */
    private byte[] base64Block;

    /**
     * Position of the number being parsed.
     */
    private long numberStart;

    /**
     * Number of characters of the number being parsed.
     */
    private int numberLength;

    /**
     * Indicates that the number being parsed is negative.
     */
    private boolean negative;

    /**
     * Indicates that the number being parsed has no fraction nor exponent.
     */
    private boolean integer;

    /**
     * Indicates that the digits do not fit in the exact mantissa.
     */
    private boolean inexact;

    /**
     * Indicates that the integer part does not fit in a {@code long}.
     */
    private boolean integerOverflow;

    /**
     * Digits of the number as an integer, up to 2^53.
     */
    private long mantissa;

    /**
     * Digits of the integer part, accumulated as a negative value so that the minimum {@code long} fits.
     */
    private long integerValue;

    /**
     * Decimal exponent that multiplies the mantissa.
     */
    private int exponent;

    /**
     * Constructor.
     *
     * @param fileAccess file access to the bytes. It is not closed by the parser and it is moved by it.
     * @param start      position of the first byte of the range to be parsed.
     * @param end        position after the last byte of the range to be parsed.
     * @throws IllegalArgumentException if the file access is null or the range is not valid.
     */
    public JsonParser(final AbstractFileAccess fileAccess, final long start, final long end) {
        if (fileAccess == null || start < 0 || end < start) {
            throw new IllegalArgumentException();
        }
        this.fileAccess = fileAccess;
        this.start = start;
        this.end = end;
        this.bufferStart = start;
        stack[0] = STATE_TOP_START;
    }

    /**
     * Gets the type of the next token without consuming it. Separators (commas and colons) and white space before
     * the token are consumed.
     *
     * @return type of the next token.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    public Token peek() throws IOException, GeometryDataException {
        if (peeked == null) {
            peeked = doPeek();
        }
        return peeked;
    }

    /**
     * Consumes the beginning of an object.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not the beginning of an object or the nesting is too deep.
     */
    public void beginObject() throws IOException, GeometryDataException {
        expect(Token.BEGIN_OBJECT);
        bufferPos++;
        push(STATE_OBJECT_EMPTY);
    }

    /**
     * Consumes the end of an object.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not the end of an object.
     */
    public void endObject() throws IOException, GeometryDataException {
        expect(Token.END_OBJECT);
        bufferPos++;
        depth--;
        valueDone();
    }

    /**
     * Consumes the beginning of an array.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not the beginning of an array or the nesting is too deep.
     */
    public void beginArray() throws IOException, GeometryDataException {
        expect(Token.BEGIN_ARRAY);
        bufferPos++;
        push(STATE_ARRAY_EMPTY);
    }

    /**
     * Consumes the end of an array.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not the end of an array.
     */
    public void endArray() throws IOException, GeometryDataException {
        expect(Token.END_ARRAY);
        bufferPos++;
        depth--;
        valueDone();
    }

    /**
     * Checks whether the current array or object has more elements.
     *
     * @return true if the next token is neither the end of an array or object nor the end of the document.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    public boolean hasNext() throws IOException, GeometryDataException {
        final var token = peek();
        return token != Token.END_OBJECT && token != Token.END_ARRAY && token != Token.END_DOCUMENT;
    }

    /**
     * Consumes the name of a member of an object and the colon that follows it.
     *
     * @return name of the member.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a name or the string is malformed or too long.
     */
    public String nextName() throws IOException, GeometryDataException {
        expect(Token.NAME);
        text.setLength(0);
        readString(text);
        final var name = text.toString();
        if (skipWhitespace() != ':') {
            throw error("Expected ':' after the name");
        }
        bufferPos++;
        stack[depth] = STATE_OBJECT_VALUE;
        return name;
    }

    /**
     * Consumes a string value.
     *
     * @return the string.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a string or the string is malformed or too long.
     */
    public String nextString() throws IOException, GeometryDataException {
        expect(Token.STRING);
        text.setLength(0);
        readString(text);
        valueDone();
        return text.toString();
    }

    /**
     * Consumes a boolean value.
     *
     * @return the boolean.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a boolean.
     */
    public boolean nextBoolean() throws IOException, GeometryDataException {
        expect(Token.BOOLEAN);
        final var value = buffer[bufferPos] == 't';
        readLiteral(value ? "true" : "false");
        valueDone();
        return value;
    }

    /**
     * Consumes a null value.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not null.
     */
    public void nextNull() throws IOException, GeometryDataException {
        expect(Token.NULL);
        readLiteral("null");
        valueDone();
    }

    /**
     * Consumes an integer value.
     *
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not an integer or it is out of range.
     */
    public int nextInt() throws IOException, GeometryDataException {
        final var value = nextLong();
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw errorAt(numberStart, INTEGER_OUT_OF_RANGE);
        }
        return (int) value;
    }

    /**
     * Consumes an integer value.
     *
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not an integer or it is out of range.
     */
    public long nextLong() throws IOException, GeometryDataException {
        expect(Token.NUMBER);
        scanNumber();
        valueDone();
        if (!integer) {
            throw errorAt(numberStart, EXPECTED_INTEGER);
        }
        if (integerOverflow || (!negative && integerValue == Long.MIN_VALUE)) {
            throw errorAt(numberStart, INTEGER_OUT_OF_RANGE);
        }
        return negative ? integerValue : -integerValue;
    }

    /**
     * Consumes a number and converts it to the nearest {@code float}.
     *
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a number or it overflows a {@code float}.
     */
    public float nextFloat() throws IOException, GeometryDataException {
        expect(Token.NUMBER);
        scanNumber();
        valueDone();
        return toFloat();
    }

    /**
     * Consumes a number and converts it to the nearest {@code double}.
     *
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a number or it overflows a {@code double}.
     */
    public double nextDouble() throws IOException, GeometryDataException {
        expect(Token.NUMBER);
        scanNumber();
        valueDone();
        return toDouble();
    }

    /**
     * Consumes and discards the next value, including every nested element. It is validated as any other value.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a value or the value is malformed.
     */
    public void skipValue() throws IOException, GeometryDataException {
        var nesting = 0;
        do {
            switch (peek()) {
                case BEGIN_ARRAY -> {
                    beginArray();
                    nesting++;
                }
                case BEGIN_OBJECT -> {
                    beginObject();
                    nesting++;
                }
                case END_ARRAY -> {
                    endArray();
                    nesting--;
                }
                case END_OBJECT -> {
                    endObject();
                    nesting--;
                }
                case NAME -> {
                    if (nesting == 0) {
                        throw error("Expected a value but was a name");
                    }
                    nextName();
                }
                case STRING -> {
                    expect(Token.STRING);
                    readString(null);
                    valueDone();
                }
                case NUMBER -> {
                    expect(Token.NUMBER);
                    scanNumber();
                    valueDone();
                }
                case BOOLEAN -> nextBoolean();
                case NULL -> nextNull();
                default -> throw error("Expected a value but was the end of the document");
            }
        } while (nesting != 0);
    }

    /**
     * Checks that the value has been completely consumed and that only white space follows.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not complete or there is any data after it.
     */
    public void endDocument() throws IOException, GeometryDataException {
        expect(Token.END_DOCUMENT);
    }

    /**
     * Gets the position of the next byte to be read, that is, after the last consumed token or, when the next token
     * has been peeked, at the start of it. After {@link #nextName()} it is the position of the value of the member.
     *
     * @return position in the file access.
     */
    public long getPosition() {
        return bufferStart + bufferPos;
    }

    /**
     * Continues parsing at a position previously obtained with {@link #getPosition()} after a call to
     * {@link #nextName()} (the value of a member of an object). The levels of nesting above are assumed to be
     * objects. Seeking to the start of the range restarts the document.
     *
     * @param position position of the value.
     * @param newDepth nesting level of the object that contains the member (0 for the position of the document
     *                 value).
     * @throws IllegalArgumentException if the position is not in the range or the depth is not valid.
     */
    public void seek(final long position, final int newDepth) {
        if (position < start || position > end || newDepth < 0 || newDepth > MAX_DEPTH) {
            throw new IllegalArgumentException();
        }
        if (position == start) {
            bufferStart = start;
            bufferPos = 0;
            bufferLimit = 0;
            started = false;
        } else {
            started = true;
            if (position >= bufferStart && position <= bufferStart + bufferLimit) {
                bufferPos = (int) (position - bufferStart);
            } else {
                bufferStart = position;
                bufferPos = 0;
                bufferLimit = 0;
            }
        }
        peeked = null;
        depth = newDepth;
        stack[0] = STATE_TOP_START;
        for (var i = 1; i <= newDepth; i++) {
            stack[i] = STATE_OBJECT_VALUE;
        }
    }

    /**
     * Consumes an array of numbers as {@code float} values. {@code null} values are read as {@code NaN}.
     *
     * @param expected expected number of elements, or -1 if unknown (the array grows as needed).
     * @return array containing the values, with exactly the number of elements found.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the next token is not an array of numbers, or the number of elements is
     *                                  not the expected one, or it is impossible given the bytes left in the range.
     * @throws IllegalArgumentException if expected is lower than -1.
     */
    public float[] nextFloats(final int expected) throws IOException, GeometryDataException {
        var values = new float[beginBulk(expected)];
        var count = 0;
        while (hasNext()) {
            if (count == values.length) {
                values = Arrays.copyOf(values, grownBulkCapacity(count, expected));
            }
            if (peek() == Token.NULL) {
                nextNull();
                values[count++] = Float.NaN;
            } else {
                values[count++] = nextFloat();
            }
        }
        endBulk(count, expected);
        return count == values.length ? values : Arrays.copyOf(values, count);
    }

    /**
     * Consumes an array of integers.
     *
     * @param expected expected number of elements, or -1 if unknown (the array grows as needed).
     * @return array containing the values, with exactly the number of elements found.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the next token is not an array of integers, or the number of elements is
     *                                  not the expected one, or it is impossible given the bytes left in the range.
     * @throws IllegalArgumentException if expected is lower than -1.
     */
    public int[] nextInts(final int expected) throws IOException, GeometryDataException {
        var values = new int[beginBulk(expected)];
        var count = 0;
        while (hasNext()) {
            if (count == values.length) {
                values = Arrays.copyOf(values, grownBulkCapacity(count, expected));
            }
            values[count++] = nextInt();
        }
        endBulk(count, expected);
        return count == values.length ? values : Arrays.copyOf(values, count);
    }

    /**
     * Consumes a string that is a base64 data URI ({@code data:<media type>;base64,<data>}), decoding the data by
     * blocks that are given to the sink, as {@link #nextBase64(Base64Sink)} does. The prefix is limited to
     * {@link #MAX_STRING_LENGTH} characters and the data is never kept in memory. Escapes of the string are decoded
     * first (for instance {@code \/}). The media type is returned as it is written (neither percent decoded nor
     * validated).
     *
     * @param sink receives the decoded bytes.
     * @return media type, including its parameters, or an empty string if it is omitted.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a string, or it is not a base64 data URI, or the base64 is
     *                               not valid, or the sink fails with it.
     */
    public String nextDataUri(final Base64Sink sink) throws IOException, GeometryDataException {
        expect(Token.STRING);
        bufferPos++;
        for (var i = 0; i < DATA_URI_SCHEME.length(); i++) {
            if (readStringUnit() != DATA_URI_SCHEME.charAt(i)) {
                throw errorAt(getPosition() - 1, INVALID_DATA_URI);
            }
        }
        text.setLength(0);
        var unit = readStringUnit();
        while (unit != ',') {
            if (unit == END_OF_STRING) {
                throw errorAt(getPosition() - 1, INVALID_DATA_URI);
            }
            text.appendCodePoint(unit);
            if (text.length() > MAX_STRING_LENGTH) {
                throw error(STRING_TOO_LONG);
            }
            unit = readStringUnit();
        }
        final var prefixLength = text.length() - DATA_URI_BASE64_MARKER.length();
        if (prefixLength < 0 || !text.substring(prefixLength).equals(DATA_URI_BASE64_MARKER)) {
            throw errorAt(getPosition() - 1, INVALID_DATA_URI);
        }
        final var mediaType = text.substring(0, prefixLength);
        decodeBase64(sink);
        return mediaType;
    }

    /**
     * Checks whether the next token is a string that starts with a text, without consuming it. Escapes are not
     * decoded, so a string that spells the prefix with escapes does not match.
     *
     * @param prefix ASCII text, which must not contain quotes, backslashes nor control characters and must be much
     *               shorter than the internal buffer.
     * @return true if the next token is a string that starts with the prefix, false otherwise.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    public boolean peekStringStartsWith(final String prefix) throws IOException, GeometryDataException {
        if (peek() != Token.STRING || !ensure(prefix.length() + 1)) {
            return false;
        }
        for (var i = 0; i < prefix.length(); i++) {
            if ((buffer[bufferPos + 1 + i] & BYTE_MASK) != prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Consumes an array of integers between 0 and 255.
     *
     * @param expected expected number of elements, or -1 if unknown (the array grows as needed).
     * @return array containing the values, with exactly the number of elements found.
     * @throws IOException              if an I/O error occurs.
     * @throws GeometryDataException    if the next token is not an array of integers between 0 and 255, or the
     *                                  number of elements is not the expected one, or it is impossible given the
     *                                  bytes left in the range.
     * @throws IllegalArgumentException if expected is lower than -1.
     */
    short[] nextUnsignedBytes(final int expected) throws IOException, GeometryDataException {
        var values = new short[beginBulk(expected)];
        var count = 0;
        while (hasNext()) {
            if (count == values.length) {
                values = Arrays.copyOf(values, grownBulkCapacity(count, expected));
            }
            final var value = nextInt();
            if (value < 0 || value > UNSIGNED_BYTE_MAX) {
                throw errorAt(numberStart, "Value out of the range 0 to 255");
            }
            values[count++] = (short) value;
        }
        endBulk(count, expected);
        return count == values.length ? values : Arrays.copyOf(values, count);
    }

    /**
     * Consumes a string that contains base64 (RFC 4648, with padding), decoding it by blocks that are given to the
     * sink. Escapes of the string are decoded first (for instance {@code \/}). The string is never kept in memory.
     *
     * @param sink receives the decoded bytes.
     * @return number of decoded bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a string, or it is not valid base64, or the sink fails
     *                               with it.
     */
    long nextBase64(final Base64Sink sink) throws IOException, GeometryDataException {
        expect(Token.STRING);
        bufferPos++;
        return decodeBase64(sink);
    }

    /**
     * Gets the error to be thrown for a position in the document.
     *
     * @param position position of the error.
     * @param message  description of the error.
     * @return exception that includes the position.
     */
    private static GeometryDataException errorAt(final long position, final String message) {
        return new GeometryDataException(message + AT_POSITION + position);
    }

    /**
     * Gets the value of a hexadecimal digit.
     *
     * @param c digit.
     * @return value of the digit, or -1 if it is not a hexadecimal digit.
     */
    private static int hexValue(final int c) {
        if (c >= '0' && c <= '9') {
            return c - '0';
        } else if (c >= 'a' && c <= 'f') {
            return c - 'a' + HEX_LETTER_BASE;
        } else if (c >= 'A' && c <= 'F') {
            return c - 'A' + HEX_LETTER_BASE;
        }
        return -1;
    }

    /**
     * Checks whether a byte is a decimal digit.
     *
     * @param c byte, or -1.
     * @return true if it is a digit.
     */
    private static boolean isDigit(final int c) {
        return c >= '0' && c <= '9';
    }

    /**
     * Builds the table of powers of ten.
     *
     * @return exact powers of ten from 10^0 to 10^22.
     */
    private static double[] buildPowersOfTen() {
        final var powers = new double[MAX_EXACT_EXPONENT + 1];
        powers[0] = 1.0;
        for (var i = 1; i < powers.length; i++) {
            powers[i] = powers[i - 1] * TEN;
        }
        return powers;
    }

    /**
     * Builds the table of base64 values.
     *
     * @return value of each ASCII character, or -1.
     */
    private static byte[] buildBase64Values() {
        final var values = new byte[ASCII_SIZE];
        Arrays.fill(values, (byte) -1);
        final var alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";
        for (var i = 0; i < alphabet.length(); i++) {
            values[alphabet.charAt(i)] = (byte) i;
        }
        return values;
    }

    /**
     * Finds the next token.
     *
     * @return type of the token. Separators have been consumed.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is malformed.
     */
    private Token doPeek() throws IOException, GeometryDataException {
        var c = skipWhitespace();
        final var state = stack[depth];
        if (state == STATE_TOP_DONE) {
            if (c < 0) {
                return Token.END_DOCUMENT;
            }
            throw error("Unexpected data after the end of the document");
        }
        if (c < 0) {
            throw error(UNEXPECTED_END);
        }
        switch (state) {
            case STATE_ARRAY_EMPTY -> {
                return c == ']' ? Token.END_ARRAY : peekValue(c);
            }
            case STATE_ARRAY_NON_EMPTY -> {
                if (c == ']') {
                    return Token.END_ARRAY;
                }
                c = skipSeparator("Expected ',' or ']'");
                if (c == ']') {
                    throw error(TRAILING_COMMA);
                }
                return peekValue(c);
            }
            case STATE_OBJECT_EMPTY -> {
                return c == '}' ? Token.END_OBJECT : peekName(c);
            }
            case STATE_OBJECT_NON_EMPTY -> {
                if (c == '}') {
                    return Token.END_OBJECT;
                }
                c = skipSeparator("Expected ',' or '}'");
                if (c == '}') {
                    throw error(TRAILING_COMMA);
                }
                return peekName(c);
            }
            default -> {
                return peekValue(c);
            }
        }
    }

    /**
     * Consumes a comma and the white space after it.
     *
     * @param message message of the error if the next byte is not a comma.
     * @return next byte without consuming it, or -1 at the end.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next byte is not a comma or the document ends.
     */
    private int skipSeparator(final String message) throws IOException, GeometryDataException {
        if (buffer[bufferPos] != ',') {
            throw error(message);
        }
        bufferPos++;
        final var c = skipWhitespace();
        if (c < 0) {
            throw error(UNEXPECTED_END);
        }
        return c;
    }

    /**
     * Gets the type of a value from its first byte.
     *
     * @param c first byte of the value.
     * @return type of token.
     * @throws GeometryDataException if the byte cannot start a value.
     */
    private Token peekValue(final int c) throws GeometryDataException {
        if (c == '-' || isDigit(c)) {
            return Token.NUMBER;
        }
        return switch (c) {
            case '{' -> Token.BEGIN_OBJECT;
            case '[' -> Token.BEGIN_ARRAY;
            case '"' -> Token.STRING;
            case 't', 'f' -> Token.BOOLEAN;
            case 'n' -> Token.NULL;
            default -> throw error("Unexpected byte " + c);
        };
    }

    /**
     * Gets the type of a token that must be a name.
     *
     * @param c first byte of the token.
     * @return the name type.
     * @throws GeometryDataException if the byte is not a quote.
     */
    private Token peekName(final int c) throws GeometryDataException {
        if (c != '"') {
            throw error("Expected a name but found byte " + c);
        }
        return Token.NAME;
    }

    /**
     * Checks the type of the next token and marks it as consumed.
     *
     * @param token expected type.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token has another type.
     */
    private void expect(final Token token) throws IOException, GeometryDataException {
        if (peek() != token) {
            throw error("Expected " + token + " but was " + peeked);
        }
        peeked = null;
    }

    /**
     * Opens a nesting level.
     *
     * @param state initial state of the level.
     * @throws GeometryDataException if the nesting is too deep.
     */
    private void push(final int state) throws GeometryDataException {
        if (depth >= MAX_DEPTH) {
            throw error("Nesting deeper than " + MAX_DEPTH + " levels");
        }
        depth++;
        stack[depth] = state;
    }

    /**
     * Updates the state of the current level after a value has been consumed.
     */
    private void valueDone() {
        stack[depth] = switch (stack[depth]) {
            case STATE_TOP_START -> STATE_TOP_DONE;
            case STATE_ARRAY_EMPTY, STATE_ARRAY_NON_EMPTY -> STATE_ARRAY_NON_EMPTY;
            default -> STATE_OBJECT_NON_EMPTY;
        };
    }

    /**
     * Gets the error to be thrown at the current position.
     *
     * @param message description of the error.
     * @return exception that includes the position.
     */
    private GeometryDataException error(final String message) {
        return errorAt(getPosition(), message);
    }

    /**
     * Reads the literal at the current position.
     *
     * @param literal expected text.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the bytes are different.
     */
    private void readLiteral(final String literal) throws IOException, GeometryDataException {
        for (var i = 0; i < literal.length(); i++) {
            if (readByte() != literal.charAt(i)) {
                throw errorAt(getPosition() - 1, "Invalid literal");
            }
        }
    }

    /**
     * Reads a string that starts at the current position, and appends it to a builder.
     *
     * @param out builder where characters are appended, or null to discard them.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed or too long.
     */
    private void readString(final StringBuilder out) throws IOException, GeometryDataException {
        bufferPos++;
        int unit;
        do {
            if (out == null) {
                skipPlainStringBytes();
            }
            unit = readStringUnit();
            if (unit != END_OF_STRING && out != null) {
                out.appendCodePoint(unit);
                if (out.length() > MAX_STRING_LENGTH) {
                    throw error(STRING_TOO_LONG);
                }
            }
        } while (unit != END_OF_STRING);
    }

    /**
     * Advances over the bytes of the buffer that are plain ASCII characters of a string (neither a quote, a backslash,
     * a control character nor part of a UTF-8 sequence), so that a discarded string, such as an embedded image, is
     * skipped with a tight loop instead of one call for each character. The rest of the string is left to
     * {@link #readStringUnit()}, which validates it.
     */
    private void skipPlainStringBytes() {
        final var data = buffer;
        final var limit = bufferLimit;
        var pos = bufferPos;
        while (pos < limit) {
            final var b = data[pos] & BYTE_MASK;
            if (b == '"' || b == '\\' || b < FIRST_NON_CONTROL || b >= FIRST_NON_ASCII) {
                break;
            }
            pos++;
        }
        bufferPos = pos;
    }

    /**
     * Reads the next character of a string, decoding escapes and UTF-8.
     *
     * @return code point, or {@link #END_OF_STRING} when the closing quote is consumed.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is malformed.
     */
    private int readStringUnit() throws IOException, GeometryDataException {
        final var b = readByte();
        if (b < 0) {
            throw error(UNTERMINATED_STRING);
        }
        if (b == '"') {
            return END_OF_STRING;
        }
        if (b == '\\') {
            return readEscape();
        }
        if (b < FIRST_NON_CONTROL) {
            throw errorAt(getPosition() - 1, "Unescaped control character");
        }
        return b < FIRST_NON_ASCII ? b : readUtf8(b);
    }

    /**
     * Reads an escape sequence after the backslash.
     *
     * @return code point.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the escape is not valid.
     */
    private int readEscape() throws IOException, GeometryDataException {
        final var e = readByte();
        return switch (e) {
            case '"' -> '"';
            case '\\' -> '\\';
            case '/' -> '/';
            case 'b' -> '\b';
            case 'f' -> '\f';
            case 'n' -> '\n';
            case 'r' -> '\r';
            case 't' -> '\t';
            case 'u' -> readUnicodeEscape();
            case -1 -> throw error(UNTERMINATED_STRING);
            default -> throw errorAt(getPosition() - 1, "Unknown escape");
        };
    }

    /**
     * Reads a unicode escape after its letter u, joining surrogate pairs.
     *
     * @return code point. Unpaired surrogates are replaced by {@code U+FFFD}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the escape is not valid.
     */
    private int readUnicodeEscape() throws IOException, GeometryDataException {
        var value = 0;
        for (var i = 0; i < HEX_DIGITS; i++) {
            final var digit = hexValue(readByte());
            if (digit < 0) {
                throw errorAt(getPosition() - 1, INVALID_UNICODE_ESCAPE);
            }
            value = (value << HEX_BITS) | digit;
        }
        if (value >= HIGH_SURROGATE_MIN && value <= HIGH_SURROGATE_MAX) {
            final var low = peekLowSurrogateEscape();
            if (low < 0) {
                return REPLACEMENT;
            }
            bufferPos += ESCAPE_LENGTH;
            return Character.toCodePoint((char) value, (char) low);
        }
        return value >= LOW_SURROGATE_MIN && value <= LOW_SURROGATE_MAX ? REPLACEMENT : value;
    }

    /**
     * Looks, without consuming anything, for an escape of a low surrogate at the current position.
     *
     * @return the low surrogate, or -1 if the next bytes are not the escape of one.
     * @throws IOException if an I/O error occurs.
     */
    private int peekLowSurrogateEscape() throws IOException {
        if (!ensure(ESCAPE_LENGTH) || buffer[bufferPos] != '\\' || buffer[bufferPos + 1] != 'u') {
            return -1;
        }
        var value = 0;
        for (var i = 0; i < HEX_DIGITS; i++) {
            final var digit = hexValue(buffer[bufferPos + ESCAPE_DIGITS_OFFSET + i]);
            if (digit < 0) {
                return -1;
            }
            value = (value << HEX_BITS) | digit;
        }
        return value >= LOW_SURROGATE_MIN && value <= LOW_SURROGATE_MAX ? value : -1;
    }

    /**
     * Reads the rest of a UTF-8 sequence, rejecting overlong forms, surrogates and values over U+10FFFF.
     *
     * @param lead first byte of the sequence, over 0x7F.
     * @return code point.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the sequence is malformed.
     */
    private int readUtf8(final int lead) throws IOException, GeometryDataException {
        final int continuation;
        int codePoint;
        var minSecond = CONTINUATION_MIN;
        var maxSecond = CONTINUATION_MAX;
        if (lead >= LEAD_2_MIN && lead <= LEAD_2_MAX) {
            continuation = 1;
            codePoint = lead & LEAD_2_PAYLOAD;
        } else if (lead >= LEAD_3_MIN && lead <= LEAD_3_MAX) {
            continuation = 2;
            codePoint = lead & LEAD_3_PAYLOAD;
            if (lead == LEAD_3_OVERLONG) {
                minSecond = LEAD_3_MIN_SECOND;
            } else if (lead == LEAD_3_SURROGATE) {
                maxSecond = LEAD_3_SURROGATE_MAX_SECOND;
            }
        } else if (lead >= LEAD_4_MIN && lead <= LEAD_4_MAX) {
            continuation = FOUR_BYTE_CONTINUATIONS;
            codePoint = lead & LEAD_4_PAYLOAD;
            if (lead == LEAD_4_MIN) {
                minSecond = LEAD_4_MIN_SECOND;
            } else if (lead == LEAD_4_MAX) {
                maxSecond = LEAD_4_MAX_SECOND;
            }
        } else {
            throw errorAt(getPosition() - 1, MALFORMED_UTF8);
        }
        for (var i = 0; i < continuation; i++) {
            final var c = readByte();
            if (c < (i == 0 ? minSecond : CONTINUATION_MIN) || c > (i == 0 ? maxSecond : CONTINUATION_MAX)) {
                throw errorAt(getPosition() - 1, MALFORMED_UTF8);
            }
            codePoint = (codePoint << CONTINUATION_BITS) | (c & CONTINUATION_MASK);
        }
        return codePoint;
    }

    /**
     * Decodes the base64 characters of a string, from the current position up to the closing quote, giving the
     * decoded bytes to the sink by blocks, and completes the value.
     *
     * @param sink receives the decoded bytes.
     * @return number of decoded bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the base64 is not valid, or the sink fails with it.
     */
    private long decodeBase64(final Base64Sink sink) throws IOException, GeometryDataException {
        if (base64Block == null) {
            base64Block = new byte[BASE64_BLOCK_SIZE];
        }
        var total = 0L;
        var length = 0;
        var accumulated = 0;
        var digits = 0;
        var unit = readStringUnit();
        while (unit != END_OF_STRING) {
            if (unit == '=') {
                readBase64Padding(digits);
                length = flushPartialGroup(accumulated, digits, length);
                digits = 0;
                break;
            }
            final var value = unit < ASCII_SIZE ? BASE64_VALUES[unit] : -1;
            if (value < 0) {
                throw errorAt(getPosition() - 1, INVALID_BASE64);
            }
            accumulated = (accumulated << BASE64_BITS) | value;
            if (++digits == BASE64_GROUP) {
                base64Block[length++] = (byte) (accumulated >> (2 * BYTE_BITS));
                base64Block[length++] = (byte) (accumulated >> BYTE_BITS);
                base64Block[length++] = (byte) accumulated;
                accumulated = 0;
                digits = 0;
                if (length == BASE64_BLOCK_SIZE) {
                    sink.accept(base64Block, length);
                    total += length;
                    length = 0;
                }
            }
            unit = readStringUnit();
        }
        if (digits != 0) {
            throw error("Base64 string without the required padding");
        }
        if (length > 0) {
            sink.accept(base64Block, length);
            total += length;
        }
        valueDone();
        return total;
    }

    /**
     * Reads the padding characters that end a base64 string, after finding the first one.
     *
     * @param digits number of digits of the last group.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the padding is not valid.
     */
    private void readBase64Padding(final int digits) throws IOException, GeometryDataException {
        if (digits < BASE64_MIN_PADDED_DIGITS) {
            throw errorAt(getPosition() - 1, INVALID_BASE64);
        }
        final var padding = BASE64_GROUP - digits;
        for (var i = 1; i < padding; i++) {
            if (readStringUnit() != '=') {
                throw errorAt(getPosition() - 1, INVALID_BASE64);
            }
        }
        if (readStringUnit() != END_OF_STRING) {
            throw errorAt(getPosition() - 1, INVALID_BASE64);
        }
    }

    /**
     * Stores the bytes of the last group of a base64 string, which has padding.
     *
     * @param accumulated bits of the digits of the group.
     * @param digits      number of digits of the group (2 or 3).
     * @param length      number of bytes already in the block.
     * @return new number of bytes in the block.
     */
    private int flushPartialGroup(final int accumulated, final int digits, final int length) {
        var result = length;
        final var bytes = digits - 1;
        final var unused = digits * BASE64_BITS - bytes * BYTE_BITS;
        for (var i = 0; i < bytes; i++) {
            base64Block[result++] = (byte) (accumulated >> (unused + (bytes - 1 - i) * BYTE_BITS));
        }
        return result;
    }

    /**
     * Checks the arguments of a bulk method and consumes the beginning of the array.
     *
     * @param expected expected number of elements, or -1.
     * @return initial capacity of the array to be allocated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not an array or the expected number is impossible.
     */
    private int beginBulk(final int expected) throws IOException, GeometryDataException {
        if (expected < -1) {
            throw new IllegalArgumentException();
        }
        beginArray();
        if (expected < 0) {
            return INITIAL_BULK_CAPACITY;
        }
        if ((long) expected * MIN_ELEMENT_BYTES - 1 > end - getPosition()) {
            throw error("The expected " + expected + " elements do not fit in the bytes left");
        }
        return expected;
    }

    /**
     * Gets the capacity of a bulk array that is full.
     *
     * @param count    number of elements read.
     * @param expected expected number of elements, or -1.
     * @return new capacity.
     * @throws GeometryDataException if more elements than expected are found.
     */
    private int grownBulkCapacity(final int count, final int expected) throws GeometryDataException {
        if (expected >= 0) {
            throw error("The array has more than the expected " + expected + " elements");
        }
        return ChunkArrays.grow(count, (long) count + 1, ChunkArrays.MAX_ARRAY_LENGTH);
    }

    /**
     * Consumes the end of a bulk array and checks the number of elements.
     *
     * @param count    number of elements read.
     * @param expected expected number of elements, or -1.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number of elements is not the expected one.
     */
    private void endBulk(final int count, final int expected) throws IOException, GeometryDataException {
        endArray();
        if (expected >= 0 && count != expected) {
            throw error("The array has " + count + " elements instead of the expected " + expected);
        }
    }

    /**
     * Parses the number at the current position, consuming it. The result is left in the fields of the number.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is malformed or too long.
     */
    private void scanNumber() throws IOException, GeometryDataException {
        numberStart = getPosition();
        numberLength = 0;
        negative = false;
        integer = true;
        inexact = false;
        integerOverflow = false;
        mantissa = 0;
        integerValue = 0;
        var fractionDigits = 0;
        exponent = 0;
        var c = peekByte();
        if (c == '-') {
            negative = true;
            c = advanceNumber();
        }
        if (c == '0') {
            c = advanceNumber();
            if (isDigit(c)) {
                throw error("Leading zeros are not allowed");
            }
        } else if (isDigit(c)) {
            while (isDigit(c)) {
                addIntegerDigit(c - '0');
                c = advanceNumber();
            }
        } else {
            throw error(INVALID_NUMBER);
        }
        if (c == '.') {
            integer = false;
            c = advanceNumber();
            if (!isDigit(c)) {
                throw error("Digits are required after the decimal point");
            }
            while (isDigit(c)) {
                addMantissaDigit(c - '0');
                fractionDigits++;
                c = advanceNumber();
            }
        }
        if (c == 'e' || c == 'E') {
            integer = false;
            c = advanceNumber();
            var exponentNegative = false;
            if (c == '+' || c == '-') {
                exponentNegative = c == '-';
                c = advanceNumber();
            }
            if (!isDigit(c)) {
                throw error("Digits are required in the exponent");
            }
            var value = 0;
            while (isDigit(c)) {
                if (value < MAX_EXPONENT_VALUE) {
                    value = value * TEN + c - '0';
                }
                c = advanceNumber();
            }
            exponent = exponentNegative ? -value : value;
        }
        exponent -= fractionDigits;
    }

    /**
     * Consumes the byte at the current position as a part of the number.
     *
     * @return next byte without consuming it, or -1 at the end.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the number is too long.
     */
    private int advanceNumber() throws IOException, GeometryDataException {
        if (numberLength >= MAX_NUMBER_LENGTH) {
            throw errorAt(numberStart, NUMBER_TOO_LONG);
        }
        number[numberLength++] = buffer[bufferPos++];
        return peekByte();
    }

    /**
     * Adds a digit of the integer part of the number.
     *
     * @param digit value of the digit.
     */
    private void addIntegerDigit(final int digit) {
        addMantissaDigit(digit);
        if (!integerOverflow) {
            if (integerValue < MIN_LONG_DIV_10 || (integerValue == MIN_LONG_DIV_10 && digit > MIN_LONG_LAST_DIGIT)) {
                integerOverflow = true;
            } else {
                integerValue = integerValue * TEN - digit;
            }
        }
    }

    /**
     * Adds a digit to the mantissa, unless it no longer fits exactly.
     *
     * @param digit value of the digit.
     */
    private void addMantissaDigit(final int digit) {
        if (!inexact) {
            final var next = mantissa * TEN + digit;
            if (next > MAX_EXACT_MANTISSA) {
                inexact = true;
            } else {
                mantissa = next;
            }
        }
    }

    /**
     * Converts the parsed number to {@code float}.
     *
     * @return the value.
     * @throws GeometryDataException if the number is too big for a {@code float}.
     */
    private float toFloat() throws GeometryDataException {
        if (!inexact) {
            if (mantissa == 0) {
                return negative ? NEGATIVE_ZERO_FLOAT : 0.0f;
            }
            if (exponent >= -MAX_EXACT_EXPONENT && exponent <= MAX_EXACT_EXPONENT) {
                final var d = exactDouble();
                final var dropped = Double.doubleToRawLongBits(d) & DROPPED_MANTISSA_MASK;
                if (d >= Float.MIN_NORMAL && d <= Float.MAX_VALUE
                        && (dropped < MIDPOINT_BITS - 1 || dropped > MIDPOINT_BITS + 1)) {
                    return negative ? -(float) d : (float) d;
                }
            }
        }
        final var result = Float.parseFloat(new String(number, 0, numberLength, StandardCharsets.ISO_8859_1));
        if (Float.isInfinite(result)) {
            throw errorAt(numberStart, "Number out of the range of a float");
        }
        return result;
    }

    /**
     * Converts the parsed number to {@code double}.
     *
     * @return the value.
     * @throws GeometryDataException if the number is too big for a {@code double}.
     */
    private double toDouble() throws GeometryDataException {
        if (!inexact) {
            if (mantissa == 0) {
                return negative ? NEGATIVE_ZERO_DOUBLE : 0.0;
            }
            if (exponent >= -MAX_EXACT_EXPONENT && exponent <= MAX_EXACT_EXPONENT) {
                return negative ? -exactDouble() : exactDouble();
            }
        }
        final var result = Double.parseDouble(new String(number, 0, numberLength, StandardCharsets.ISO_8859_1));
        if (Double.isInfinite(result)) {
            throw errorAt(numberStart, "Number out of the range of a double");
        }
        return result;
    }

    /**
     * Computes the absolute value of the number, which is exact because the mantissa and the power of ten are
     * exactly represented, so the only rounding is the one of the operation.
     *
     * @return absolute value of the number.
     */
    private double exactDouble() {
        final var d = (double) mantissa;
        return exponent < 0 ? d / POW10[-exponent] : d * POW10[exponent];
    }

    /**
     * Skips white space.
     *
     * @return next byte without consuming it, or -1 at the end of the range.
     * @throws IOException if an I/O error occurs.
     */
    private int skipWhitespace() throws IOException {
        var c = peekByte();
        while (c == ' ' || c == '\n' || c == '\r' || c == '\t') {
            bufferPos++;
            c = peekByte();
        }
        return c;
    }

    /**
     * Gets the next byte without consuming it.
     *
     * @return unsigned value of the byte, or -1 at the end of the range.
     * @throws IOException if an I/O error occurs.
     */
    private int peekByte() throws IOException {
        if (bufferPos < bufferLimit || refill()) {
            return buffer[bufferPos] & BYTE_MASK;
        }
        return -1;
    }

    /**
     * Consumes the next byte.
     *
     * @return unsigned value of the byte, or -1 at the end of the range.
     * @throws IOException if an I/O error occurs.
     */
    private int readByte() throws IOException {
        if (bufferPos < bufferLimit || refill()) {
            return buffer[bufferPos++] & BYTE_MASK;
        }
        return -1;
    }

    /**
     * Discards the buffer, which has been completely consumed, and reads more bytes.
     *
     * @return true if some bytes were read.
     * @throws IOException if an I/O error occurs.
     */
    private boolean refill() throws IOException {
        bufferStart += bufferLimit;
        bufferPos = 0;
        bufferLimit = 0;
        return readMore();
    }

    /**
     * Makes sure that a number of bytes are available in the buffer, keeping the pending ones.
     *
     * @param count number of bytes required, much lower than the size of the buffer.
     * @return true if the bytes are available, false if the range ends before.
     * @throws IOException if an I/O error occurs.
     */
    private boolean ensure(final int count) throws IOException {
        if (bufferLimit - bufferPos >= count) {
            return true;
        }
        if (bufferPos > 0) {
            System.arraycopy(buffer, bufferPos, buffer, 0, bufferLimit - bufferPos);
            bufferStart += bufferPos;
            bufferLimit -= bufferPos;
            bufferPos = 0;
        }
        var more = true;
        while (bufferLimit < count && more) {
            more = readMore();
        }
        return bufferLimit >= count;
    }

    /**
     * Appends bytes of the range to the buffer, skipping the byte order mark at the start.
     *
     * @return true if some bytes were read.
     * @throws IOException if an I/O error occurs.
     */
    private boolean readMore() throws IOException {
        final var position = bufferStart + bufferLimit;
        final var wanted = (int) Math.min(buffer.length - bufferLimit, end - position);
        if (wanted <= 0) {
            return false;
        }
        fileAccess.seek(position);
        final var count = fileAccess.read(buffer, bufferLimit, wanted);
        if (count <= 0) {
            return false;
        }
        bufferLimit += count;
        if (!started) {
            started = true;
            skipByteOrderMark();
        }
        return true;
    }

    /**
     * Skips the UTF-8 byte order mark at the start of the range.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void skipByteOrderMark() throws IOException {
        var more = true;
        while (bufferLimit < BOM_LENGTH && more) {
            more = readMore();
        }
        if (bufferLimit >= BOM_LENGTH && (buffer[0] & BYTE_MASK) == BOM_FIRST
                && (buffer[1] & BYTE_MASK) == BOM_SECOND && (buffer[2] & BYTE_MASK) == BOM_THIRD) {
            bufferPos = BOM_LENGTH;
        }
    }

    /**
     * Types of tokens.
     */
    public enum Token {
        /**
         * Beginning of an object.
         */
        BEGIN_OBJECT,

        /**
         * End of an object.
         */
        END_OBJECT,

        /**
         * Beginning of an array.
         */
        BEGIN_ARRAY,

        /**
         * End of an array.
         */
        END_ARRAY,

        /**
         * Name of a member of an object.
         */
        NAME,

        /**
         * String value.
         */
        STRING,

        /**
         * Number value.
         */
        NUMBER,

        /**
         * Boolean value.
         */
        BOOLEAN,

        /**
         * Null value.
         */
        NULL,

        /**
         * End of the document: only white space follows the value.
         */
        END_DOCUMENT
    }
}
