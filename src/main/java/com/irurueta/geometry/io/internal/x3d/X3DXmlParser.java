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
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Parser of X3D in its XML encoding ({@code .x3d}). It sends the nodes and fields of the file to an
 * {@link X3DHandler} as it reads them.
 * <p>
 * It has its own tokenizer instead of StAX because a StAX reader gives each attribute whole as one {@link String}, and
 * X3D keeps all the coordinates and indices of a mesh in single attributes: the heap would need as much memory as the
 * largest attribute (several GB for a big mesh). Here the value of an attribute is split into numbers, booleans and
 * strings as its characters arrive, so memory does not depend on the size of the file. Values are separated by white
 * space and commas; a value that starts with a double quote is a list of quoted strings, and the attributes
 * {@code url}, {@code description}, {@code title}, {@code info}, {@code name}, {@code string} and {@code content}
 * give their text whole when it is not quoted.
 * <p>
 * The predefined entities ({@code &amp;amp; &amp;lt; &amp;gt; &amp;quot; &amp;apos;}) and the character references are
 * accepted; any other entity is a {@link GeometryDataException}. The DOCTYPE is skipped, with its internal subset,
 * without loading anything it names, so no entity can be declared, and comments, processing instructions and CDATA
 * sections are skipped. The {@code head} element, {@code ProtoDeclare}, {@code ExternProtoDeclare}, {@code ROUTE},
 * {@code IS}, {@code field} and {@code fieldValue} are skipped whole, and the attributes {@code containerField},
 * {@code class} and those with a namespace prefix are ignored. The children of a node that is a {@code USE} are
 * skipped. The elements {@code X3D} and {@code Scene} give no events: the nodes of the scene are the top level nodes.
 * Only UTF-8 is read.
 * <p>
 * Instances are not thread safe.
 */
public final class X3DXmlParser {

    /**
     * Maximum number of characters of a name of an element or an attribute, and of a token of a value.
     */
    static final int MAX_NAME_LENGTH = 1024;

    /**
     * Maximum number of characters kept of a string; the rest is dropped.
     */
    static final int MAX_STRING_LENGTH = 65536;

    /**
     * Maximum depth of nested elements.
     */
    static final int MAX_DEPTH = 1024;

    /**
     * Name of the attribute with the url of a texture.
     */
    private static final String URL = "url";

    /**
     * Element of the nodes of a document.
     */
    private static final String ROOT = "X3D";

    /**
     * Element without events that holds the nodes.
     */
    private static final String SCENE = "Scene";

    /**
     * Elements that are skipped whole.
     */
    private static final Set<String> SKIPPED = Set.of("head", "ProtoDeclare", "ExternProtoDeclare", "ROUTE", "IS",
            "field", "fieldValue", "IMPORT", "EXPORT", "connect");

    /**
     * Attributes whose text is given whole when it is not quoted.
     */
    private static final Set<String> STRING_ATTRIBUTES = Set.of(URL, "description", "title", "info", "name",
            "string", "content");

    /**
     * End of a comment.
     */
    private static final String COMMENT_END = "-->";

    /**
     * End of the messages about the length of names and values.
     */
    private static final String CHARACTERS = " characters";

    /**
     * Start of the messages about references that are malformed.
     */
    private static final String MALFORMED_REFERENCE = "Malformed character reference &";

    /**
     * Mode of a value before its first character.
     */
    private static final int MODE_START = 0;

    /**
     * Mode of a value that is a list of tokens.
     */
    private static final int MODE_TOKENS = 1;

    /**
     * Mode of a value that is a list of quoted strings.
     */
    private static final int MODE_QUOTED = 2;

    /**
     * Mode of a value that is a whole text.
     */
    private static final int MODE_WHOLE = 3;

    /**
     * Number of characters of a hexadecimal reference.
     */
    private static final int HEX_RADIX = 16;

    /**
     * Number of characters of a decimal reference.
     */
    private static final int DEC_RADIX = 10;

    /**
     * Maximum number of characters of the name of an entity.
     */
    private static final int MAX_ENTITY_LENGTH = 16;

    /**
     * Element that gives events.
     */
    private static final int KIND_NODE = 0;

    /**
     * Element that gives no events but its children can.
     */
    private static final int KIND_STRUCTURE = 1;

    /**
     * Element that is skipped with its children.
     */
    private static final int KIND_QUIET = 2;

    /**
     * Characters.
     */
    private final X3DCharReader in;

    /**
     * Receiver of the events.
     */
    private final X3DHandler handler;

    /**
     * Names of the elements that are open.
     */
    private final List<String> names = new ArrayList<>();

    /**
     * Kinds of the elements that are open.
     */
    private final List<Integer> kinds = new ArrayList<>();

    /**
     * Depth of the open element that is skipped with its children, or -1 if there is none.
     */
    private int quietFrom = -1;

    /**
     * Indicates whether the root element has been found.
     */
    private boolean rootFound;

    /**
     * Constructor.
     *
     * @param stream  stream to be read, which is not closed.
     * @param handler receiver of the events.
     */
    public X3DXmlParser(final InputStream stream, final X3DHandler handler) {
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
    X3DXmlParser(final InputStream stream, final X3DHandler handler, final int bufferSize) {
        this.in = new X3DCharReader(stream, bufferSize);
        this.handler = handler;
    }

    /**
     * Reads the whole stream.
     *
     * @throws IOException           if an I/O error occurs, or the handler fails with one.
     * @throws GeometryDataException if the document is malformed, is not X3D, uses an entity that is not predefined, or
     *                               the handler rejects an event.
     */
    public void parse() throws IOException, GeometryDataException {
        while (true) {
            var c = in.read();
            if (c == X3DCharReader.END) {
                break;
            }
            if (c != '<') {
                continue;
            }
            c = in.read();
            switch (c) {
                case '?' -> skipUntil("?>");
                case '!' -> declaration();
                case '/' -> endTag();
                case X3DCharReader.END -> throw unexpectedEnd();
                default -> startTag(c);
            }
        }
        if (!rootFound || !names.isEmpty()) {
            throw unexpectedEnd();
        }
        handler.endDocument();
    }

    /**
     * Reads what follows {@code <!}: a comment, a CDATA section or the DOCTYPE.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private void declaration() throws IOException, GeometryDataException {
        final var c = in.peek();
        if (c == '-') {
            skipUntil(COMMENT_END);
        } else if (c == '[') {
            skipUntil("]]>");
        } else {
            skipDoctype();
        }
    }

    /**
     * Skips a DOCTYPE, with its internal subset, without interpreting it.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private void skipDoctype() throws IOException, GeometryDataException {
        var brackets = 0;
        while (true) {
            final var c = required();
            if (c == '"' || c == '\'') {
                skipQuoted(c);
            } else if (c == '[') {
                brackets++;
            } else if (c == ']') {
                brackets--;
            } else if (c == '<' && brackets > 0 && in.peek() == '!') {
                in.read();
                if (in.peek() == '-') {
                    in.read();
                    if (in.peek() == '-') {
                        in.read();
                        skipUntil(COMMENT_END);
                    }
                }
            } else if (c == '>' && brackets <= 0) {
                return;
            }
        }
    }

    /**
     * Skips quoted text, whose opening quote has been read.
     *
     * @param quote the quote.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private void skipQuoted(final int quote) throws IOException, GeometryDataException {
        var c = required();
        while (c != quote) {
            c = required();
        }
    }

    /**
     * Skips characters up to and including a terminator.
     *
     * @param terminator terminator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends first.
     */
    private void skipUntil(final String terminator) throws IOException, GeometryDataException {
        final var n = terminator.length();
        final var window = new char[n];
        var total = 0;
        while (true) {
            final var c = required();
            System.arraycopy(window, 1, window, 0, n - 1);
            window[n - 1] = (char) c;
            total++;
            if (total >= n && new String(window).equals(terminator)) {
                return;
            }
        }
    }

    /**
     * Reads a start tag, whose first character has been read.
     *
     * @param first first character of the name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the tag is malformed.
     */
    private void startTag(final int first) throws IOException, GeometryDataException {
        final var name = localName(readName(first));
        if (names.isEmpty()) {
            if (rootFound || !ROOT.equals(name)) {
                throw new GeometryDataException("The root element is not " + ROOT);
            }
            rootFound = true;
        }
        if (names.size() >= MAX_DEPTH) {
            throw new GeometryDataException("Elements are nested deeper than " + MAX_DEPTH + " levels");
        }
        final var depth = names.size();
        var kind = KIND_STRUCTURE;
        if (quietFrom >= 0) {
            kind = KIND_QUIET;
        } else if (SKIPPED.contains(name)) {
            kind = KIND_QUIET;
            quietFrom = depth;
        } else if (!ROOT.equals(name) && !SCENE.equals(name)) {
            kind = KIND_NODE;
        }
        final var tag = new Tag(name, kind == KIND_NODE);
        var empty = false;
        while (true) {
            skipSpaces();
            final var c = required();
            if (c == '>') {
                break;
            }
            if (c == '/') {
                if (required() != '>') {
                    throw new GeometryDataException("Malformed start tag of " + name);
                }
                empty = true;
                break;
            }
            attribute(c, tag);
        }
        if (kind == KIND_NODE) {
            if (tag.use != null) {
                handler.useNode(tag.use);
                kind = KIND_QUIET;
                quietFrom = depth;
            } else {
                tag.begin();
            }
        }
        names.add(name);
        kinds.add(kind);
        if (empty) {
            close();
        }
    }

    /**
     * Reads an attribute, whose first character has been read, and gives its value to the handler.
     *
     * @param first first character of the name.
     * @param tag   tag that is being read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the attribute is malformed.
     */
    private void attribute(final int first, final Tag tag) throws IOException, GeometryDataException {
        final var name = readName(first);
        skipSpaces();
        if (required() != '=') {
            throw new GeometryDataException("Attribute without value: " + name);
        }
        skipSpaces();
        final var quote = required();
        if (quote != '"' && quote != '\'') {
            throw new GeometryDataException("Attribute value without quotes: " + name);
        }
        final var special = name.indexOf(':') >= 0 || "containerField".equals(name) || "class".equals(name);
        if (!tag.node || special) {
            readValue(quote, null, name);
        } else if ("DEF".equals(name)) {
            final var def = readWhole(quote);
            if (tag.begun) {
                handler.nodeName(def);
            } else {
                tag.def = def;
            }
        } else if ("USE".equals(name)) {
            if (tag.begun) {
                throw new GeometryDataException("USE with other attributes in " + tag.type);
            }
            tag.use = readWhole(quote);
        } else if (tag.use != null) {
            readValue(quote, null, name);
        } else {
            tag.begin();
            handler.beginField(name);
            readValue(quote, handler, name);
            handler.endField();
        }
    }

    /**
     * Reads the value of an attribute, whose opening quote has been read, as a whole string.
     *
     * @param quote the quote.
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is malformed.
     */
    private String readWhole(final int quote) throws IOException, GeometryDataException {
        final var writer = new ValueWriter(null, URL);
        feedValue(quote, writer);
        return writer.whole();
    }

    /**
     * Reads the value of an attribute, whose opening quote has been read, giving its parts to a handler.
     *
     * @param quote    the quote.
     * @param receiver receiver of the values, or {@code null} to skip them.
     * @param name     name of the attribute.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is malformed.
     */
    private void readValue(final int quote, final X3DHandler receiver, final String name)
            throws IOException, GeometryDataException {
        final var writer = new ValueWriter(receiver, name);
        feedValue(quote, writer);
        writer.finish();
    }

    /**
     * Gives the characters of a value, with its entities resolved, to a writer.
     *
     * @param quote  closing quote.
     * @param writer writer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is malformed.
     */
    private void feedValue(final int quote, final ValueWriter writer) throws IOException, GeometryDataException {
        while (true) {
            final var c = required();
            if (c == quote) {
                return;
            }
            if (c == '&') {
                for (final var ch : Character.toChars(entity())) {
                    writer.accept(ch);
                }
            } else {
                writer.accept((char) c);
            }
        }
    }

    /**
     * Reads an entity or character reference, whose ampersand has been read.
     *
     * @return code point.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if it is not one of the five predefined entities or a valid reference.
     */
    private int entity() throws IOException, GeometryDataException {
        final var name = new StringBuilder();
        while (true) {
            final var c = required();
            if (c == ';') {
                break;
            }
            if (name.length() >= MAX_ENTITY_LENGTH) {
                throw new GeometryDataException("Malformed entity reference");
            }
            name.append((char) c);
        }
        final var text = name.toString();
        try {
            if (text.startsWith("#x") || text.startsWith("#X")) {
                return checkCodePoint(Integer.parseInt(text.substring(2), HEX_RADIX), text);
            }
            if (text.startsWith("#")) {
                return checkCodePoint(Integer.parseInt(text.substring(1), DEC_RADIX), text);
            }
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(MALFORMED_REFERENCE + text + ';', e);
        }
        return switch (text) {
            case "amp" -> '&';
            case "lt" -> '<';
            case "gt" -> '>';
            case "quot" -> '"';
            case "apos" -> '\'';
            default -> throw new GeometryDataException("Entities other than the predefined ones are not supported: &"
                    + text + ';');
        };
    }

    /**
     * Checks a code point of a character reference.
     *
     * @param codePoint code point.
     * @param text      text of the reference, for messages.
     * @return the same code point.
     * @throws GeometryDataException if it is not a valid character.
     */
    private static int checkCodePoint(final int codePoint, final String text) throws GeometryDataException {
        if (!Character.isValidCodePoint(codePoint) || codePoint == 0) {
            throw new GeometryDataException(MALFORMED_REFERENCE + text + ';');
        }
        return codePoint;
    }

    /**
     * Reads an end tag, whose opening characters have been read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if it does not close the element that is open.
     */
    private void endTag() throws IOException, GeometryDataException {
        final var name = localName(readName(required()));
        var c = required();
        while (c != '>') {
            c = required();
        }
        if (names.isEmpty() || !names.get(names.size() - 1).equals(name)) {
            throw new GeometryDataException("Unexpected end tag " + name);
        }
        close();
    }

    /**
     * Closes the last open element.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the handler rejects the event.
     */
    private void close() throws IOException, GeometryDataException {
        final var last = names.size() - 1;
        names.remove(last);
        final var kind = kinds.remove(last);
        if (quietFrom == last) {
            quietFrom = -1;
        }
        if (kind == KIND_NODE) {
            handler.endNode();
        }
    }

    /**
     * Reads a name.
     *
     * @param first first character.
     * @return the name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is too long.
     */
    private String readName(final int first) throws IOException, GeometryDataException {
        final var name = new StringBuilder();
        name.append((char) first);
        while (true) {
            final var c = in.peek();
            if (c == X3DCharReader.END || c <= ' ' || c == '/' || c == '>' || c == '=') {
                return name.toString();
            }
            if (name.length() >= MAX_NAME_LENGTH) {
                throw new GeometryDataException("A name is longer than " + MAX_NAME_LENGTH + CHARACTERS);
            }
            in.read();
            name.append((char) c);
        }
    }

    /**
     * Skips white space.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void skipSpaces() throws IOException {
        while (in.peek() != X3DCharReader.END && in.peek() <= ' ') {
            in.read();
        }
    }

    /**
     * Reads a character that must exist.
     *
     * @return the character.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends.
     */
    private int required() throws IOException, GeometryDataException {
        final var c = in.read();
        if (c == X3DCharReader.END) {
            throw unexpectedEnd();
        }
        return c;
    }

    /**
     * Creates the exception for a file that ends too soon.
     *
     * @return the exception.
     */
    private static GeometryDataException unexpectedEnd() {
        return new GeometryDataException("Unexpected end of the file");
    }

    /**
     * Removes the namespace prefix of a name.
     *
     * @param name name.
     * @return local name.
     */
    private static String localName(final String name) {
        return name.substring(name.lastIndexOf(':') + 1);
    }

    /**
     * Start tag that is being read: its events are given as soon as the attributes allow it.
     */
    private final class Tag {

        /**
         * Local name of the element, which is the type of the node.
         */
        private final String type;

        /**
         * Indicates whether the element is a node.
         */
        private final boolean node;

        /**
         * Name of the node, if its attribute was read before the node began.
         */
        private String def;

        /**
         * Name of the node that is used, or {@code null}.
         */
        private String use;

        /**
         * Indicates whether the node has begun.
         */
        private boolean begun;

        /**
         * Constructor.
         *
         * @param type type of the node.
         * @param node true if the element is a node.
         */
        private Tag(final String type, final boolean node) {
            this.type = type;
            this.node = node;
        }

        /**
         * Begins the node if it has not begun.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the handler rejects the event.
         */
        private void begin() throws IOException, GeometryDataException {
            if (begun) {
                return;
            }
            begun = true;
            handler.beginNode(type);
            if (def != null) {
                handler.nodeName(def);
            }
        }
    }

    /**
     * Splits the characters of the value of an attribute into numbers, booleans and strings.
     */
    private static final class ValueWriter {

        /**
         * Receiver, or {@code null} to discard the values.
         */
        private final X3DHandler receiver;

        /**
         * Indicates whether the value is a single string when it is not quoted.
         */
        private final boolean wholeText;

        /**
         * Text of the token or the string that is being read.
         */
        private final StringBuilder token = new StringBuilder();

        /**
         * Mode: {@link #MODE_START}, {@link #MODE_TOKENS}, {@link #MODE_QUOTED} or the whole text.
         */
        private int mode;

        /**
         * Indicates whether a quoted string is open.
         */
        private boolean inString;

        /**
         * Indicates whether the last character was a backslash in a quoted string.
         */
        private boolean escaped;

        /**
         * Constructor.
         *
         * @param receiver receiver, or {@code null}.
         * @param name     name of the attribute.
         */
        private ValueWriter(final X3DHandler receiver, final String name) {
            this.receiver = receiver;
            this.wholeText = STRING_ATTRIBUTES.contains(name);
        }

        /**
         * Accepts a character.
         *
         * @param c character.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if a token is too long or the handler rejects it.
         */
        private void accept(final char c) throws IOException, GeometryDataException {
            if (mode == MODE_START) {
                if (c <= ' ') {
                    return;
                }
                mode = c == '"' ? MODE_QUOTED : wholeText ? MODE_WHOLE : MODE_TOKENS;
            }
            switch (mode) {
                case MODE_TOKENS -> tokens(c);
                case MODE_QUOTED -> quoted(c);
                default -> append(c, MAX_STRING_LENGTH);
            }
        }

        /**
         * Ends the value, giving the last token.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the handler rejects it.
         */
        private void finish() throws IOException, GeometryDataException {
            if (mode == MODE_TOKENS) {
                flush();
            } else if (mode == MODE_WHOLE) {
                final var text = whole();
                if (receiver != null && !text.isEmpty()) {
                    receiver.string(text);
                }
            }
        }

        /**
         * Gets the text of the value, trimmed.
         *
         * @return the text.
         */
        private String whole() {
            return token.toString().trim();
        }

        /**
         * Accepts a character of a list of tokens.
         *
         * @param c character.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the token is too long or the handler rejects it.
         */
        private void tokens(final char c) throws IOException, GeometryDataException {
            if (c <= ' ' || c == ',') {
                flush();
            } else {
                append(c, MAX_NAME_LENGTH);
            }
        }

        /**
         * Accepts a character of a list of quoted strings.
         *
         * @param c character.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the handler rejects the string.
         */
        private void quoted(final char c) throws IOException, GeometryDataException {
            if (!inString) {
                if (c == '"') {
                    inString = true;
                    token.setLength(0);
                }
                return;
            }
            if (escaped) {
                escaped = false;
                if (c != '"' && c != '\\') {
                    appendLimited('\\');
                }
                appendLimited(c);
            } else if (c == '\\') {
                escaped = true;
            } else if (c == '"') {
                inString = false;
                if (receiver != null) {
                    receiver.string(token.toString());
                }
                token.setLength(0);
            } else {
                appendLimited(c);
            }
        }

        /**
         * Appends a character, dropping it when the string is at its maximum length.
         *
         * @param c character.
         */
        private void appendLimited(final char c) {
            if (token.length() < MAX_STRING_LENGTH) {
                token.append(c);
            }
        }

        /**
         * Appends a character to a token.
         *
         * @param c   character.
         * @param max maximum length: longer tokens are an error for numbers and truncated for text.
         * @throws GeometryDataException if a token of a list is too long.
         */
        private void append(final char c, final int max) throws GeometryDataException {
            if (token.length() < max) {
                token.append(c);
            } else if (mode == MODE_TOKENS) {
                throw new GeometryDataException("A value is longer than " + max + CHARACTERS);
            }
        }

        /**
         * Gives the token that is pending to the receiver.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the receiver rejects it.
         */
        private void flush() throws IOException, GeometryDataException {
            if (token.length() == 0) {
                return;
            }
            final var text = token.toString();
            token.setLength(0);
            if (receiver == null) {
                return;
            }
            final var first = text.charAt(0);
            if ("true".equalsIgnoreCase(text)) {
                receiver.bool(true);
            } else if ("false".equalsIgnoreCase(text)) {
                receiver.bool(false);
            } else if ((first >= '0' && first <= '9') || first == '-' || first == '+' || first == '.') {
                try {
                    receiver.number(Double.parseDouble(text));
                } catch (final NumberFormatException e) {
                    receiver.string(text);
                }
            } else {
                receiver.string(text);
            }
        }
    }
}
