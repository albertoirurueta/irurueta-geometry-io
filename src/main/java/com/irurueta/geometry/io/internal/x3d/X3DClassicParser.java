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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.io.InputStream;

/**
 * Parser of the text encodings of VRML 2.0 ({@code #VRML V2.0 utf8}) and X3D ({@code #X3D V3.3 utf8}, {@code .x3dv}).
 * It sends the nodes and fields of the file to an {@link X3DHandler} as it reads them.
 * <p>
 * Comments and commas are white space. {@code PROTO}, {@code EXTERNPROTO}, {@code ROUTE}, {@code PROFILE},
 * {@code COMPONENT}, {@code META}, {@code UNIT}, {@code IMPORT} and {@code EXPORT} are skipped, and so are the
 * {@code field}, {@code eventIn} and {@code eventOut} declarations of scripts, but not their initial values, which are
 * given like any other field. A field assigned with {@code IS} is not reported. Numbers are given one by one, and the
 * strings longer than {@link #MAX_STRING_LENGTH} characters are truncated, so memory does not depend on the size of
 * the file. VRML 1.0 is rejected.
 * <p>
 * Instances are not thread safe.
 */
public final class X3DClassicParser {

    /**
     * Maximum number of characters of a word (a name or a number).
     */
    static final int MAX_WORD_LENGTH = 1024;

    /**
     * Maximum number of characters kept of a string; the rest is dropped.
     */
    static final int MAX_STRING_LENGTH = 65536;

    /**
     * Maximum depth of nested nodes.
     */
    static final int MAX_DEPTH = 512;

    /**
     * No token.
     */
    private static final int NONE = -1;

    /**
     * End of the file.
     */
    private static final int T_END = 0;

    /**
     * Word.
     */
    private static final int T_WORD = 1;

    /**
     * Quoted string.
     */
    private static final int T_STRING = 2;

    /**
     * Opening brace.
     */
    private static final int T_OPEN_BRACE = 3;

    /**
     * Closing brace.
     */
    private static final int T_CLOSE_BRACE = 4;

    /**
     * Opening bracket.
     */
    private static final int T_OPEN_BRACKET = 5;

    /**
     * Closing bracket.
     */
    private static final int T_CLOSE_BRACKET = 6;

    /**
     * Keyword of the definition of a node.
     */
    private static final String DEF = "DEF";

    /**
     * Keyword of the use of a node.
     */
    private static final String USE = "USE";

    /**
     * Start of the messages about tokens that are not expected.
     */
    private static final String UNEXPECTED = "Unexpected ";

    /**
     * Number of characters of the first comment that are examined to detect VRML 1.0.
     */
    private static final int HEADER_LENGTH = 16;

    /**
     * Prefix of the first line of VRML 1.0 files, after the number sign.
     */
    private static final String VRML_1 = "VRML V1";

    /**
     * Characters.
     */
    private final X3DCharReader in;

    /**
     * Receiver of the events.
     */
    private final X3DHandler handler;

    /**
     * Text of the last token that is a word or a string.
     */
    private final StringBuilder text = new StringBuilder();

    /**
     * Token that was read ahead, or {@link #NONE}. Its text is in {@link #text}.
     */
    private int pending = NONE;

    /**
     * Indicates whether no character has been read.
     */
    private boolean atStart = true;

    /**
     * Depth of the nodes being read.
     */
    private int depth;

    /**
     * Kind of the last token returned by {@link #next()}.
     */
    private int lastKind = NONE;

    /**
     * Constructor.
     *
     * @param stream  stream to be read, which is not closed.
     * @param handler receiver of the events.
     */
    public X3DClassicParser(final InputStream stream, final X3DHandler handler) {
        this(stream, handler, X3DCharReader.DEFAULT_BUFFER_SIZE);
    }

    /**
     * Constructor.
     *
     * @param stream     stream to be read, which is not closed.
     * @param handler    receiver of the events.
     * @param bufferSize number of characters of the buffer of the stream, at least 1.
     * @throws IllegalArgumentException if the size of the buffer is not positive.
     */
    X3DClassicParser(final InputStream stream, final X3DHandler handler, final int bufferSize) {
        this.in = new X3DCharReader(stream, bufferSize);
        this.handler = handler;
    }

    /**
     * Reads the whole stream.
     *
     * @throws IOException           if an I/O error occurs, or the handler fails with one.
     * @throws GeometryDataException if the text is malformed, is VRML 1.0, or the handler rejects an event.
     */
    public void parse() throws IOException, GeometryDataException {
        while (true) {
            final var kind = next();
            if (kind == T_END) {
                break;
            }
            if (kind != T_WORD) {
                throw new GeometryDataException(UNEXPECTED + describe(kind) + " outside of a node");
            }
            statement(text.toString());
        }
        handler.endDocument();
    }

    /**
     * Reads a statement of the file, whose first word has been read.
     *
     * @param word first word.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void statement(final String word) throws IOException, GeometryDataException {
        switch (word) {
            case DEF -> {
                final var name = expectWord();
                node(expectWord(), name);
            }
            case USE -> handler.useNode(expectWord());
            case "PROTO" -> skipProto(false);
            case "EXTERNPROTO" -> skipProto(true);
            case "ROUTE" -> {
                expectWord();
                expectWord();
                expectWord();
            }
            case "PROFILE", "COMPONENT" -> expectWord();
            case "META" -> {
                expectKind(T_STRING);
                expectKind(T_STRING);
            }
            case "UNIT" -> {
                expectWord();
                expectWord();
                expectWord();
            }
            case "IMPORT", "EXPORT" -> {
                expectWord();
                if (next() == T_WORD && "AS".equals(text.toString())) {
                    expectWord();
                } else {
                    pending = lastKind;
                }
            }
            default -> node(word, null);
        }
    }

    /**
     * Reads a node, whose type and name have been read.
     *
     * @param type type of the node.
     * @param name name of the node, or {@code null}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void node(final String type, final String name) throws IOException, GeometryDataException {
        if (next() != T_OPEN_BRACE) {
            throw new GeometryDataException("Expected { after the node " + type);
        }
        depth++;
        if (depth > MAX_DEPTH) {
            throw new GeometryDataException("Nodes are nested deeper than " + MAX_DEPTH + " levels");
        }
        handler.beginNode(type);
        if (name != null) {
            handler.nodeName(name);
        }
        while (true) {
            final var kind = next();
            if (kind == T_CLOSE_BRACE) {
                break;
            }
            if (kind != T_WORD) {
                throw new GeometryDataException(UNEXPECTED + describe(kind) + " in the node " + type);
            }
            field(text.toString());
        }
        handler.endNode();
        depth--;
    }

    /**
     * Reads a field or a declaration of a script, whose first word has been read.
     *
     * @param word first word.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void field(final String word) throws IOException, GeometryDataException {
        switch (word) {
            case "field", "exposedField", "initializeOnly", "inputOutput" -> {
                expectWord();
                assign(expectWord());
            }
            case "eventIn", "eventOut", "inputOnly", "outputOnly" -> {
                expectWord();
                expectWord();
            }
            default -> assign(word);
        }
    }

    /**
     * Reads the value of a field, whose name has been read.
     *
     * @param name name of the field.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void assign(final String name) throws IOException, GeometryDataException {
        final var kind = next();
        if (kind == T_WORD && "IS".equals(text.toString())) {
            expectWord();
            return;
        }
        handler.beginField(name);
        value(kind);
        handler.endField();
    }

    /**
     * Reads a value, whose first token has been read.
     *
     * @param kind kind of the first token.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void value(final int kind) throws IOException, GeometryDataException {
        switch (kind) {
            case T_STRING -> handler.string(text.toString());
            case T_OPEN_BRACKET -> list();
            case T_WORD -> word(text.toString());
            default -> throw new GeometryDataException(UNEXPECTED + describe(kind) + " in a field");
        }
    }

    /**
     * Reads the values of a list, whose opening bracket has been read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void list() throws IOException, GeometryDataException {
        var kind = next();
        while (kind != T_CLOSE_BRACKET) {
            value(kind);
            kind = next();
        }
    }

    /**
     * Reads a value that starts with a word.
     *
     * @param word the word.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void word(final String word) throws IOException, GeometryDataException {
        switch (word) {
            case DEF -> {
                final var name = expectWord();
                node(expectWord(), name);
            }
            case USE -> handler.useNode(expectWord());
            case "NULL" -> {
                // no value
            }
            case "TRUE" -> handler.bool(true);
            case "FALSE" -> handler.bool(false);
            default -> {
                if (isNumberStart(word.charAt(0))) {
                    numbers(word);
                } else if (next() == T_OPEN_BRACE) {
                    pending = T_OPEN_BRACE;
                    node(word, null);
                } else {
                    pending = lastKind;
                    handler.string(word);
                }
            }
        }
    }

    /**
     * Reads the numbers of a value that starts with one: a vector, a rotation or a color has several numbers that are
     * not between brackets.
     *
     * @param first first number.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void numbers(final String first) throws IOException, GeometryDataException {
        handler.number(parseNumber(first));
        while (true) {
            final var kind = next();
            if (kind != T_WORD || !isNumberStart(text.charAt(0))) {
                pending = kind;
                return;
            }
            handler.number(parseNumber(text.toString()));
        }
    }

    /**
     * Skips a {@code PROTO} or {@code EXTERNPROTO}, whose keyword has been read.
     *
     * @param external true for {@code EXTERNPROTO}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void skipProto(final boolean external) throws IOException, GeometryDataException {
        expectWord();
        skipBlock(T_OPEN_BRACKET);
        if (external) {
            final var kind = next();
            if (kind == T_OPEN_BRACKET) {
                pending = kind;
                skipBlock(T_OPEN_BRACKET);
            } else if (kind != T_STRING) {
                throw new GeometryDataException("Expected the url of an EXTERNPROTO");
            }
        } else {
            skipBlock(T_OPEN_BRACE);
        }
    }

    /**
     * Skips a block between brackets or braces, with whatever it contains.
     *
     * @param open kind of the opening token.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private void skipBlock(final int open) throws IOException, GeometryDataException {
        expectKind(open);
        var levels = 1;
        while (levels > 0) {
            switch (next()) {
                case T_OPEN_BRACE, T_OPEN_BRACKET -> levels++;
                case T_CLOSE_BRACE, T_CLOSE_BRACKET -> levels--;
                case T_END -> throw new GeometryDataException("Unexpected end of the file in a PROTO");
                default -> {
                    // contents are skipped
                }
            }
        }
    }

    /**
     * Reads a word.
     *
     * @return the word.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token is not a word.
     */
    private String expectWord() throws IOException, GeometryDataException {
        expectKind(T_WORD);
        return text.toString();
    }

    /**
     * Reads a token of a kind.
     *
     * @param expected kind.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next token has another kind.
     */
    private void expectKind(final int expected) throws IOException, GeometryDataException {
        final var kind = next();
        if (kind != expected) {
            throw new GeometryDataException("Expected " + describe(expected) + " but found " + describe(kind));
        }
    }

    /**
     * Reads the next token.
     *
     * @return kind of the token. Its text, if any, is in {@link #text}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a string is not terminated, a comment is VRML 1.0 or a word is too long.
     */
    private int next() throws IOException, GeometryDataException {
        if (pending != NONE) {
            final var kind = pending;
            pending = NONE;
            lastKind = kind;
            return kind;
        }
        var c = in.read();
        while (true) {
            final var start = atStart;
            atStart = false;
            if (c == X3DCharReader.END) {
                lastKind = T_END;
                return T_END;
            }
            if (c <= ' ' || c == ',') {
                c = in.read();
            } else if (c == '#') {
                skipComment(start);
                c = in.read();
            } else {
                break;
            }
        }
        text.setLength(0);
        lastKind = switch (c) {
            case '{' -> T_OPEN_BRACE;
            case '}' -> T_CLOSE_BRACE;
            case '[' -> T_OPEN_BRACKET;
            case ']' -> T_CLOSE_BRACKET;
            case '"' -> {
                readString();
                yield T_STRING;
            }
            default -> {
                readWord(c);
                yield T_WORD;
            }
        };
        return lastKind;
    }

    /**
     * Skips a comment, whose number sign has been read.
     *
     * @param firstCharacter true if the number sign is the first character of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is VRML 1.0.
     */
    private void skipComment(final boolean firstCharacter) throws IOException, GeometryDataException {
        final var header = new StringBuilder();
        while (true) {
            final var c = in.peek();
            if (c == X3DCharReader.END || c == '\n' || c == '\r') {
                break;
            }
            in.read();
            if (firstCharacter && header.length() < HEADER_LENGTH) {
                header.append((char) c);
            }
        }
        if (header.toString().startsWith(VRML_1)) {
            throw new GeometryDataException("VRML 1.0 is not supported");
        }
    }

    /**
     * Reads a string, whose opening quote has been read, into {@link #text}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the string is not terminated.
     */
    private void readString() throws IOException, GeometryDataException {
        while (true) {
            var c = in.read();
            if (c == X3DCharReader.END) {
                throw new GeometryDataException("Unterminated string");
            }
            if (c == '"') {
                return;
            }
            if (c == '\\') {
                final var escaped = in.peek();
                if (escaped == '"' || escaped == '\\') {
                    c = in.read();
                }
            }
            if (text.length() < MAX_STRING_LENGTH) {
                text.append((char) c);
            }
        }
    }

    /**
     * Reads a word into {@link #text}.
     *
     * @param first first character of the word.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the word is too long.
     */
    private void readWord(final int first) throws IOException, GeometryDataException {
        text.append((char) first);
        while (true) {
            final var c = in.peek();
            if (c == X3DCharReader.END || isDelimiter(c)) {
                return;
            }
            in.read();
            if (text.length() >= MAX_WORD_LENGTH) {
                throw new GeometryDataException("A word is longer than " + MAX_WORD_LENGTH + " characters");
            }
            text.append((char) c);
        }
    }

    /**
     * Parses a number.
     *
     * @param word text of the number: decimal, or hexadecimal with the prefix {@code 0x}.
     * @return the number.
     * @throws GeometryDataException if it is malformed.
     */
    private static double parseNumber(final String word) throws GeometryDataException {
        try {
            final var unsigned = word.startsWith("-") || word.startsWith("+") ? word.substring(1) : word;
            if (unsigned.startsWith("0x") || unsigned.startsWith("0X")) {
                return Long.decode(word);
            }
            return Double.parseDouble(word);
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("Malformed number: " + word, e);
        }
    }

    /**
     * Checks whether a character can start a number.
     *
     * @param c character.
     * @return true if it can.
     */
    private static boolean isNumberStart(final char c) {
        return (c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.';
    }

    /**
     * Checks whether a character ends a word.
     *
     * @param c character.
     * @return true if it does.
     */
    private static boolean isDelimiter(final int c) {
        return c <= ' ' || c == ',' || c == '[' || c == ']' || c == '{' || c == '}' || c == '"' || c == '#';
    }

    /**
     * Describes a kind of token for messages.
     *
     * @param kind kind.
     * @return description.
     */
    private static String describe(final int kind) {
        return switch (kind) {
            case T_END -> "end of the file";
            case T_WORD -> "a word";
            case T_STRING -> "a string";
            case T_OPEN_BRACE -> "{";
            case T_CLOSE_BRACE -> "}";
            case T_OPEN_BRACKET -> "[";
            default -> "]";
        };
    }
}
