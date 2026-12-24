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
import com.irurueta.geometry.io.internal.core.UTF8Encoder;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Tokenizer of the text of a USDA layer.
 * <p>
 * It reads from an {@link InputStream} through one reusable buffer (64 KB by default) and never by lines, so an
 * array of several GB written in one line is read with a constant memory. Tokens that cross the end of the buffer
 * are handled transparently. Lines end in LF, CRLF or a lone CR. It gives the line and the byte position for errors.
 * <p>
 * Numbers are converted here instead of sharing the code of {@code JsonParser}, because that code is tied to the
 * state of the JSON parser (strict grammar, no {@code inf} or {@code nan}, tokens of a different kind). The same
 * strategy is followed: integers up to 18 digits are accumulated in a {@code long}, decimals with at most 18
 * significant digits and a decimal exponent up to 22 are exact products or quotients of doubles, and anything else
 * is delegated to {@link Double#parseDouble(String)}.
 */
final class USDATokenizer {

    /**
     * Default size in bytes of the buffer.
     */
    static final int DEFAULT_BUFFER_SIZE = 64 * 1024;

    /**
     * Maximum number of bytes of an identifier, string, asset path or path.
     */
    static final int MAX_TEXT_LENGTH = 16 * 1024 * 1024;

    /**
     * Maximum number of characters of a number.
     */
    static final int MAX_NUMBER_LENGTH = 1024;

    /**
     * Maximum number of bytes of the first line (the header).
     */
    static final int MAX_HEADER_LENGTH = 256;

    /**
     * Maximum number of significant digits accumulated in a {@code long}.
     */
    private static final int MAX_MANTISSA_DIGITS = 18;

    /**
     * Suffix of the messages about a limit.
     */
    private static final String BYTES_SUFFIX = " bytes";

    /**
     * Prefix of the location of an error.
     */
    private static final String LINE_PREFIX = "Line ";

    /**
     * Separator between the line and the position of an error.
     */
    private static final String BYTE_INFIX = ", byte ";

    /**
     * Separator between the location of an error and its message.
     */
    private static final String MESSAGE_SEPARATOR = ": ";

    /**
     * Text of an infinite number.
     */
    private static final String INF = "inf";

    /**
     * Text of a number that is not a number.
     */
    private static final String NAN = "nan";

    /**
     * Number of bits of the significand of a double.
     */
    private static final int MANTISSA_EXACT_BITS = 53;

    /**
     * Largest mantissa for which a product or a quotient of doubles is exact (2^53).
     */
    private static final long MAX_EXACT_MANTISSA = 1L << MANTISSA_EXACT_BITS;

    /**
     * Largest power of ten that is exactly representable as a double.
     */
    private static final int MAX_EXACT_EXPONENT = 22;

    /**
     * Value from which the exponent stops being accumulated.
     */
    private static final int EXPONENT_LIMIT = 100000;

    /**
     * Radix of decimal numbers.
     */
    private static final int DECIMAL = 10;

    /**
     * Radix of hexadecimal numbers.
     */
    private static final int HEXADECIMAL = 16;

    /**
     * Number of hexadecimal digits of the hexadecimal byte escape.
     */
    private static final int HEX_ESCAPE_DIGITS = 2;

    /**
     * Number of hexadecimal digits of the short unicode escape.
     */
    private static final int SHORT_UNICODE_DIGITS = 4;

    /**
     * Number of hexadecimal digits of the long unicode escape.
     */
    private static final int LONG_UNICODE_DIGITS = 8;

    /**
     * Largest code point.
     */
    private static final int MAX_CODE_POINT = 0x10FFFF;

    /**
     * First high surrogate.
     */
    private static final int FIRST_SURROGATE = 0xD800;

    /**
     * Last low surrogate.
     */
    private static final int LAST_SURROGATE = 0xDFFF;

    /**
     * Replacement character.
     */
    private static final int REPLACEMENT = 0xFFFD;

    /**
     * First byte that is not ASCII.
     */
    private static final int FIRST_NON_ASCII = 0x80;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Vertical tab.
     */
    private static final int VERTICAL_TAB = 0x0B;

    /**
     * Form feed.
     */
    private static final int FORM_FEED = 0x0C;

    /**
     * Backspace.
     */
    private static final int BACKSPACE = 0x08;

    /**
     * Bell.
     */
    private static final int BELL = 0x07;

    /**
     * Initial capacity of the buffer of text.
     */
    private static final int INITIAL_TEXT_CAPACITY = 64;

    /**
     * Message of an invalid number.
     */
    private static final String INVALID_NUMBER = "Invalid number";

    /**
     * Message of an unterminated string.
     */
    private static final String UNTERMINATED_STRING = "Unterminated string";

    /**
     * Message of a text over the limit.
     */
    private static final String TEXT_TOO_LONG = "Text over the limit of " + MAX_TEXT_LENGTH + BYTES_SUFFIX;

    /**
     * UTF-8 byte order mark.
     */
    private static final int[] BOM = {0xEF, 0xBB, 0xBF};

    /**
     * Powers of ten exactly representable as a double.
     */
    private static final double[] POW10 = buildPowersOfTen();

    /**
     * Kinds of tokens.
     */
    enum Token {
        /**
         * Identifier, which can contain {@code :} and {@code .}.
         */
        IDENTIFIER,

        /**
         * Number, including {@code inf}, {@code -inf} and {@code nan}.
         */
        NUMBER,

        /**
         * String with its escapes resolved.
         */
        STRING,

        /**
         * Asset path, without the {@code @} delimiters.
         */
        ASSET,

        /**
         * Path, without the {@code <} and {@code >} delimiters.
         */
        PATH,

        /**
         * Punctuation character.
         */
        PUNCTUATION,

        /**
         * End of the input.
         */
        END
    }

    /**
     * Input.
     */
    private final InputStream input;

    /**
     * Reusable buffer.
     */
    private final byte[] buffer;

    /**
     * Bytes of the text of the current token.
     */
    private byte[] textBytes = new byte[INITIAL_TEXT_CAPACITY];

    /**
     * Characters of the number being parsed.
     */
    private final byte[] numberBytes = new byte[MAX_NUMBER_LENGTH];

    /**
     * Temporary array to encode code points.
     */
    private final byte[] encoded = new byte[UTF8Encoder.MAX_BYTES];

    /**
     * Number of bytes in {@link #textBytes}.
     */
    private int textLength;

    /**
     * Position of the next byte to read in the buffer.
     */
    private int position;

    /**
     * Number of valid bytes of the buffer.
     */
    private int limit;

    /**
     * Number of bytes read before the buffer.
     */
    private long consumedBefore;

    /**
     * Current line, starting at 1.
     */
    private long line = 1;

    /**
     * Indicates that the last byte read was a carriage return.
     */
    private boolean previousWasCarriageReturn;

    /**
     * Indicates that the end of the input was reached.
     */
    private boolean exhausted;

    /**
     * Indicates that the current token has been read and not consumed.
     */
    private boolean peeked;

    /**
     * Kind of the current token.
     */
    private Token token = Token.END;

    /**
     * Text of the current identifier, string, asset path or path.
     */
    private String text = "";

    /**
     * Character of the current punctuation token.
     */
    private char punctuation;

    /**
     * Indicates that the current number is an integer.
     */
    private boolean integer;

    /**
     * Value of the current number when it is an integer.
     */
    private long longValue;

    /**
     * Value of the current number.
     */
    private double doubleValue;

    /**
     * Line where the current token starts.
     */
    private long tokenLine = 1;

    /**
     * Position where the current token starts.
     */
    private long tokenPosition;

    /**
     * Constructor.
     *
     * @param input input to read from, which is not closed.
     */
    USDATokenizer(final InputStream input) {
        this(input, DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructor.
     *
     * @param input      input to read from, which is not closed.
     * @param bufferSize size in bytes of the buffer, at least 1.
     * @throws IllegalArgumentException if the size of the buffer is not positive.
     */
    USDATokenizer(final InputStream input, final int bufferSize) {
        if (bufferSize <= 0) {
            throw new IllegalArgumentException("Buffer size must be positive");
        }
        this.input = input;
        this.buffer = new byte[bufferSize];
    }

    /**
     * Gets the line being read, starting at 1.
     *
     * @return line.
     */
    long getLine() {
        return line;
    }

    /**
     * Gets the number of bytes consumed so far.
     *
     * @return byte position.
     */
    long getPosition() {
        return consumedBefore + position;
    }

    /**
     * Gets the line where the current token starts.
     *
     * @return line of the token.
     */
    long getTokenLine() {
        return tokenLine;
    }

    /**
     * Gets the byte position where the current token starts.
     *
     * @return position of the token.
     */
    long getTokenPosition() {
        return tokenPosition;
    }

    /**
     * Gets the kind of the current token, the last one read.
     *
     * @return kind of token.
     */
    Token currentToken() {
        return token;
    }

    /**
     * Gets the text of the current identifier, string, asset path or path.
     *
     * @return text.
     */
    String getText() {
        return text;
    }

    /**
     * Gets the character of the current punctuation token.
     *
     * @return punctuation character.
     */
    char getPunctuation() {
        return punctuation;
    }

    /**
     * Indicates whether the current number is an integer that fits a {@code long}.
     *
     * @return true if it is an integer.
     */
    boolean isInteger() {
        return integer;
    }

    /**
     * Gets the current number as a {@code long}, valid only when {@link #isInteger()} is true.
     *
     * @return integer value.
     */
    long getLongValue() {
        return longValue;
    }

    /**
     * Gets the current number as a {@code double}.
     *
     * @return value.
     */
    double getDoubleValue() {
        return doubleValue;
    }

    /**
     * Creates an exception that tells the line and the byte position.
     *
     * @param message description of the problem.
     * @return exception to throw.
     */
    GeometryDataException error(final String message) {
        return new GeometryDataException(LINE_PREFIX + line + BYTE_INFIX + getPosition() + MESSAGE_SEPARATOR + message);
    }

    /**
     * Creates an exception that tells the line and the byte position where the current token starts.
     *
     * @param message description of the problem.
     * @return exception to throw.
     */
    GeometryDataException errorAtToken(final String message) {
        return new GeometryDataException(LINE_PREFIX + tokenLine + BYTE_INFIX + tokenPosition + MESSAGE_SEPARATOR
                + message);
    }

    /**
     * Reads the first line of the input (a header such as {@code #usda 1.0}) without its line ending. A UTF-8 byte
     * order mark is skipped. It must be called before any token is read.
     *
     * @return the first line.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the line is too long.
     */
    String readFirstLine() throws IOException, GeometryDataException {
        var index = 0;
        while (index < BOM.length && peekByte() == BOM[index]) {
            readByte();
            index++;
        }
        if (index != 0 && index != BOM.length) {
            throw error("Invalid byte order mark");
        }
        textLength = 0;
        while (true) {
            final var c = peekByte();
            if (c < 0 || c == '\n' || c == '\r') {
                break;
            }
            readByte();
            appendText(c);
            if (textLength > MAX_HEADER_LENGTH) {
                throw error("Header over the limit of " + MAX_HEADER_LENGTH + BYTES_SUFFIX);
            }
        }
        return new String(textBytes, 0, textLength, StandardCharsets.UTF_8);
    }

    /**
     * Gets the kind of the next token without consuming it.
     *
     * @return kind of token.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    Token peek() throws IOException, GeometryDataException {
        if (!peeked) {
            readToken();
            peeked = true;
        }
        return token;
    }

    /**
     * Consumes the current token. Its values stay available until the next call to {@link #peek()} or
     * {@link #next()}.
     */
    void consume() {
        peeked = false;
    }

    /**
     * Reads and consumes the next token.
     *
     * @return kind of token.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    Token next() throws IOException, GeometryDataException {
        final var result = peek();
        consume();
        return result;
    }

    /**
     * Reads the next token into the fields of this instance.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private void readToken() throws IOException, GeometryDataException {
        skipBlanks();
        tokenLine = line;
        tokenPosition = getPosition();
        final var c = peekByte();
        if (c < 0) {
            token = Token.END;
        } else if (isIdentifierStart(c)) {
            scanIdentifier();
        } else if (isDigit(c) || c == '.' || c == '-' || c == '+') {
            scanNumber();
        } else if (c == '"' || c == '\'') {
            readByte();
            scanString(c);
        } else if (c == '@') {
            readByte();
            scanAsset();
        } else if (c == '<') {
            readByte();
            scanPath();
        } else {
            readByte();
            token = Token.PUNCTUATION;
            punctuation = (char) c;
        }
    }

    /**
     * Skips spaces, line endings and comments.
     *
     * @throws IOException if reading fails.
     */
    private void skipBlanks() throws IOException {
        while (true) {
            final var c = peekByte();
            if (c == ' ' || c == '\t' || c == '\n' || c == '\r' || c == VERTICAL_TAB || c == FORM_FEED) {
                readByte();
            } else if (c == '#') {
                var d = c;
                while (d >= 0 && d != '\n' && d != '\r') {
                    readByte();
                    d = peekByte();
                }
            } else {
                return;
            }
        }
    }

    /**
     * Reads an identifier, or {@code inf} and {@code nan}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the identifier is too long.
     */
    private void scanIdentifier() throws IOException, GeometryDataException {
        textLength = 0;
        while (isIdentifierPart(peekByte())) {
            appendText(readByte());
        }
        text = new String(textBytes, 0, textLength, StandardCharsets.UTF_8);
        if (INF.equals(text)) {
            setSpecialNumber(Double.POSITIVE_INFINITY);
        } else if (NAN.equals(text)) {
            setSpecialNumber(Double.NaN);
        } else {
            token = Token.IDENTIFIER;
        }
    }

    /**
     * Sets the current token to a number that is not an integer.
     *
     * @param value value of the number.
     */
    private void setSpecialNumber(final double value) {
        token = Token.NUMBER;
        integer = false;
        doubleValue = value;
    }

    /**
     * Reads a number.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the number is malformed.
     */
    private void scanNumber() throws IOException, GeometryDataException {
        var count = 0;
        var negative = false;
        var c = peekByte();
        if (c == '-' || c == '+') {
            negative = c == '-';
            readByte();
            numberBytes[count++] = (byte) c;
            c = peekByte();
            if (isIdentifierStart(c)) {
                scanSignedSpecial(negative);
                return;
            }
        }

        var mantissa = 0L;
        var digits = 0;
        var exponent = 0;
        var inexact = false;
        var anyDigit = false;
        var decimal = false;

        c = peekByte();
        while (isDigit(c)) {
            anyDigit = true;
            count = store(count, readByte());
            if (digits < MAX_MANTISSA_DIGITS) {
                mantissa = mantissa * DECIMAL + c - '0';
                if (mantissa != 0) {
                    digits++;
                }
            } else {
                exponent++;
                inexact = true;
            }
            c = peekByte();
        }
        if (c == '.') {
            decimal = true;
            count = store(count, readByte());
            c = peekByte();
            while (isDigit(c)) {
                anyDigit = true;
                count = store(count, readByte());
                if (digits < MAX_MANTISSA_DIGITS) {
                    mantissa = mantissa * DECIMAL + c - '0';
                    if (mantissa != 0) {
                        digits++;
                    }
                    exponent--;
                } else {
                    inexact = true;
                }
                c = peekByte();
            }
        }
        if (!anyDigit) {
            throw error(INVALID_NUMBER);
        }
        if (c == 'e' || c == 'E') {
            decimal = true;
            count = store(count, readByte());
            var exponentNegative = false;
            c = peekByte();
            if (c == '-' || c == '+') {
                exponentNegative = c == '-';
                count = store(count, readByte());
                c = peekByte();
            }
            if (!isDigit(c)) {
                throw error(INVALID_NUMBER);
            }
            var explicit = 0;
            while (isDigit(c)) {
                count = store(count, readByte());
                if (explicit < EXPONENT_LIMIT) {
                    explicit = explicit * DECIMAL + c - '0';
                }
                c = peekByte();
            }
            exponent += exponentNegative ? -explicit : explicit;
        }
        if (isIdentifierStart(c)) {
            throw error(INVALID_NUMBER);
        }

        token = Token.NUMBER;
        if (!decimal && !inexact) {
            integer = true;
            longValue = negative ? -mantissa : mantissa;
            doubleValue = longValue;
            return;
        }
        integer = false;
        final double value;
        if (!inexact && mantissa <= MAX_EXACT_MANTISSA && Math.abs(exponent) <= MAX_EXACT_EXPONENT) {
            value = exponent < 0 ? mantissa / POW10[-exponent] : mantissa * POW10[exponent];
        } else {
            try {
                final var parsed = Double.parseDouble(new String(numberBytes, 0, count, StandardCharsets.US_ASCII));
                doubleValue = parsed;
                return;
            } catch (final NumberFormatException e) {
                throw error(INVALID_NUMBER);
            }
        }
        doubleValue = negative ? -value : value;
    }

    /**
     * Reads {@code inf} or {@code nan} after a sign.
     *
     * @param negative true if the sign is a minus.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the word is not {@code inf} or {@code nan}.
     */
    private void scanSignedSpecial(final boolean negative) throws IOException, GeometryDataException {
        textLength = 0;
        while (isIdentifierPart(peekByte())) {
            appendText(readByte());
        }
        final var word = new String(textBytes, 0, textLength, StandardCharsets.UTF_8);
        if (INF.equals(word)) {
            setSpecialNumber(negative ? Double.NEGATIVE_INFINITY : Double.POSITIVE_INFINITY);
        } else if (NAN.equals(word)) {
            setSpecialNumber(Double.NaN);
        } else {
            throw error(INVALID_NUMBER);
        }
    }

    /**
     * Stores a character of a number.
     *
     * @param count number of characters stored so far.
     * @param c     character to store.
     * @return new number of characters.
     * @throws GeometryDataException if the number is too long.
     */
    private int store(final int count, final int c) throws GeometryDataException {
        if (count >= MAX_NUMBER_LENGTH) {
            throw error("Number over the limit of " + MAX_NUMBER_LENGTH + " characters");
        }
        numberBytes[count] = (byte) c;
        return count + 1;
    }

    /**
     * Reads a string after its opening quote.
     *
     * @param quote the quote character, which is one or three times at both ends.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the string is malformed.
     */
    private void scanString(final int quote) throws IOException, GeometryDataException {
        textLength = 0;
        var triple = false;
        if (peekByte() == quote) {
            readByte();
            if (peekByte() == quote) {
                readByte();
                triple = true;
            } else {
                finishText(Token.STRING);
                return;
            }
        }
        while (true) {
            final var c = readByte();
            if (c < 0) {
                throw error(UNTERMINATED_STRING);
            }
            if (c == quote) {
                if (!triple) {
                    break;
                }
                if (closesTriple(quote)) {
                    break;
                }
            } else if (c == '\\') {
                scanEscape();
            } else if (!triple && (c == '\n' || c == '\r')) {
                throw error(UNTERMINATED_STRING);
            } else {
                appendText(c);
            }
        }
        finishText(Token.STRING);
    }

    /**
     * Checks whether a quote read inside a triple quoted string closes it. Quotes that do not are added to the text.
     *
     * @param quote the quote character already read.
     * @return true if the string is closed.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is too long.
     */
    private boolean closesTriple(final int quote) throws IOException, GeometryDataException {
        if (peekByte() != quote) {
            appendText(quote);
            return false;
        }
        readByte();
        if (peekByte() == quote) {
            readByte();
            return true;
        }
        appendText(quote);
        appendText(quote);
        return false;
    }

    /**
     * Reads an escape sequence after the backslash and adds its character to the text.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the escape is invalid.
     */
    private void scanEscape() throws IOException, GeometryDataException {
        final var e = readByte();
        switch (e) {
            case 'n' -> appendText('\n');
            case 't' -> appendText('\t');
            case 'r' -> appendText('\r');
            case 'b' -> appendText(BACKSPACE);
            case 'f' -> appendText(FORM_FEED);
            case 'v' -> appendText(VERTICAL_TAB);
            case 'a' -> appendText(BELL);
            case '0' -> appendText(0);
            case '\\', '\'', '"', '?' -> appendText(e);
            case '\n', '\r' -> {
                // line continuation
            }
            case 'x' -> appendCodePoint(readHex(HEX_ESCAPE_DIGITS));
            case 'u' -> appendCodePoint(readHex(SHORT_UNICODE_DIGITS));
            case 'U' -> appendCodePoint(readHex(LONG_UNICODE_DIGITS));
            default -> throw error("Invalid escape sequence");
        }
    }

    /**
     * Reads hexadecimal digits.
     *
     * @param count number of digits.
     * @return value.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if a digit is not hexadecimal.
     */
    private int readHex(final int count) throws IOException, GeometryDataException {
        var value = 0L;
        for (var i = 0; i < count; i++) {
            final var digit = Character.digit(readByte(), HEXADECIMAL);
            if (digit < 0) {
                throw error("Invalid hexadecimal digit in escape sequence");
            }
            value = value * HEXADECIMAL + digit;
        }
        return value > MAX_CODE_POINT ? REPLACEMENT : (int) value;
    }

    /**
     * Appends a code point, replacing surrogates.
     *
     * @param codePoint code point.
     * @throws GeometryDataException if the text is too long.
     */
    private void appendCodePoint(final int codePoint) throws GeometryDataException {
        final var valid = codePoint >= FIRST_SURROGATE && codePoint <= LAST_SURROGATE ? REPLACEMENT : codePoint;
        final var n = UTF8Encoder.encode(valid, encoded);
        for (var i = 0; i < n; i++) {
            appendText(encoded[i] & BYTE_MASK);
        }
    }

    /**
     * Reads an asset path after its opening {@code @}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the asset path is malformed.
     */
    private void scanAsset() throws IOException, GeometryDataException {
        textLength = 0;
        var triple = false;
        if (peekByte() == '@') {
            readByte();
            if (peekByte() == '@') {
                readByte();
                triple = true;
            } else {
                finishText(Token.ASSET);
                return;
            }
        }
        while (true) {
            final var c = readByte();
            if (c < 0 || !triple && (c == '\n' || c == '\r')) {
                throw error("Unterminated asset path");
            }
            if (c == '@') {
                if (!triple) {
                    break;
                }
                if (closesTriple('@')) {
                    break;
                }
            } else {
                appendText(c);
            }
        }
        finishText(Token.ASSET);
    }

    /**
     * Reads a path after its opening {@code <}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the path is malformed.
     */
    private void scanPath() throws IOException, GeometryDataException {
        textLength = 0;
        while (true) {
            final var c = readByte();
            if (c < 0 || c == '\n' || c == '\r') {
                throw error("Unterminated path");
            }
            if (c == '>') {
                break;
            }
            appendText(c);
        }
        finishText(Token.PATH);
    }

    /**
     * Sets the current token to a text.
     *
     * @param kind kind of the token.
     */
    private void finishText(final Token kind) {
        token = kind;
        text = new String(textBytes, 0, textLength, StandardCharsets.UTF_8);
    }

    /**
     * Appends a byte to the text of the token.
     *
     * @param c byte to append.
     * @throws GeometryDataException if the text is too long.
     */
    private void appendText(final int c) throws GeometryDataException {
        if (textLength == textBytes.length) {
            if (textLength >= MAX_TEXT_LENGTH) {
                throw error(TEXT_TOO_LONG);
            }
            textBytes = Arrays.copyOf(textBytes, (int) Math.min((long) textLength * 2, MAX_TEXT_LENGTH));
        }
        textBytes[textLength++] = (byte) c;
    }

    /**
     * Gets the next byte without consuming it.
     *
     * @return the byte, or -1 at the end of the input.
     * @throws IOException if reading fails.
     */
    private int peekByte() throws IOException {
        if (position == limit && !fill()) {
            return -1;
        }
        return buffer[position] & BYTE_MASK;
    }

    /**
     * Consumes the next byte, counting lines.
     *
     * @return the byte, or -1 at the end of the input.
     * @throws IOException if reading fails.
     */
    private int readByte() throws IOException {
        final var c = peekByte();
        if (c < 0) {
            return c;
        }
        position++;
        if (c == '\r') {
            line++;
            previousWasCarriageReturn = true;
        } else {
            if (c == '\n' && !previousWasCarriageReturn) {
                line++;
            }
            previousWasCarriageReturn = false;
        }
        return c;
    }

    /**
     * Fills the buffer.
     *
     * @return false if there is no more data.
     * @throws IOException if reading fails.
     */
    private boolean fill() throws IOException {
        if (exhausted) {
            return false;
        }
        consumedBefore += limit;
        position = 0;
        limit = 0;
        while (limit == 0) {
            final var n = input.read(buffer, 0, buffer.length);
            if (n < 0) {
                exhausted = true;
                return false;
            }
            limit = n;
        }
        return true;
    }

    /**
     * Checks whether a byte can start an identifier.
     *
     * @param c byte.
     * @return true if it can.
     */
    private static boolean isIdentifierStart(final int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == '_' || c >= FIRST_NON_ASCII;
    }

    /**
     * Checks whether a byte can be part of an identifier.
     *
     * @param c byte.
     * @return true if it can.
     */
    private static boolean isIdentifierPart(final int c) {
        return isIdentifierStart(c) || isDigit(c) || c == ':' || c == '.';
    }

    /**
     * Checks whether a byte is a decimal digit.
     *
     * @param c byte.
     * @return true if it is.
     */
    private static boolean isDigit(final int c) {
        return c >= '0' && c <= '9';
    }

    /**
     * Builds the table of powers of ten.
     *
     * @return table.
     */
    private static double[] buildPowersOfTen() {
        final var table = new double[MAX_EXACT_EXPONENT + 1];
        table[0] = 1.0;
        for (var i = 1; i < table.length; i++) {
            table[i] = table[i - 1] * DECIMAL;
        }
        return table;
    }
}
