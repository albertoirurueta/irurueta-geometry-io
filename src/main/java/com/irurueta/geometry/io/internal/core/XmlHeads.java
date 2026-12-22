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

/**
 * Finds the root element of an XML document from its first bytes, without parsing it. It is used to tell
 * XML based formats apart (COLLADA, X3D, VTK, 3MF...).
 */
public final class XmlHeads {

    /**
     * Mask to read a byte as unsigned.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * First byte of the big endian UTF-16 byte order mark (second of the little endian one).
     */
    private static final int BOM_FE = 0xfe;

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_0 = 0xef;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_1 = 0xbb;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_2 = 0xbf;

    /**
     * Length of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_LENGTH = 3;

    /**
     * Number of bits in a byte.
     */
    private static final int BITS_PER_BYTE = 8;

    /**
     * First character code that is not ASCII.
     */
    private static final int NON_ASCII = 0x80;

    /**
     * Start of a comment.
     */
    private static final String COMMENT_OPEN = "<!--";

    /**
     * End of a comment.
     */
    private static final String COMMENT_CLOSE = "-->";

    /**
     * Start of a DOCTYPE.
     */
    private static final String DOCTYPE_OPEN = "<!DOCTYPE";

    /**
     * Constructor. Not instantiable.
     */
    private XmlHeads() {
    }

    /**
     * Gets the local name of the root element.
     * <p>
     * A byte order mark (UTF-8, UTF-16), the XML declaration, processing instructions, comments and the DOCTYPE
     * (with its internal subset) before the root element are skipped. UTF-16 is also detected without a mark when
     * the text starts with {@code <}. Bytes of UTF-8 text are looked at one by one, so only ASCII is interpreted.
     *
     * @param head first bytes of the file.
     * @return local name of the root element (without namespace prefix), or null if the bytes are not XML or are
     * too few to reach the root element.
     */
    public static String rootName(final byte[] head) {
        if (head == null) {
            return null;
        }
        final var text = decode(head);
        final var n = text.length;
        var i = 0;
        while (true) {
            while (i < n && isSpace(text[i])) {
                i++;
            }
            if (i >= n || text[i] != '<') {
                return null;
            }
            if (startsWith(text, i, "<?")) {
                i = skipTo(text, i + 2, "?>");
            } else if (startsWith(text, i, COMMENT_OPEN)) {
                i = skipTo(text, i + COMMENT_OPEN.length(), COMMENT_CLOSE);
            } else if (startsWith(text, i, DOCTYPE_OPEN)) {
                i = skipDoctype(text, i + DOCTYPE_OPEN.length());
            } else {
                return nameAt(text, i + 1);
            }
            if (i < 0) {
                return null;
            }
        }
    }

    /**
     * Converts the bytes to characters according to the byte order mark.
     *
     * @param head bytes.
     * @return characters (bytes are not decoded in UTF-8, as only ASCII matters).
     */
    private static char[] decode(final byte[] head) {
        final var n = head.length;
        if (n >= 2 && (head[0] & BYTE_MASK) == BOM_FE && (head[1] & BYTE_MASK) == BYTE_MASK) {
            return utf16(head, 2, true);
        }
        if (n >= 2 && (head[0] & BYTE_MASK) == BYTE_MASK && (head[1] & BYTE_MASK) == BOM_FE) {
            return utf16(head, 2, false);
        }
        if (n >= 2 && head[0] == 0 && head[1] == '<') {
            return utf16(head, 0, true);
        }
        if (n >= 2 && head[0] == '<' && head[1] == 0) {
            return utf16(head, 0, false);
        }
        final var start = n >= UTF8_BOM_LENGTH && (head[0] & BYTE_MASK) == UTF8_BOM_0
                && (head[1] & BYTE_MASK) == UTF8_BOM_1 && (head[2] & BYTE_MASK) == UTF8_BOM_2 ? UTF8_BOM_LENGTH : 0;
        final var chars = new char[n - start];
        for (var i = 0; i < chars.length; i++) {
            chars[i] = (char) (head[start + i] & BYTE_MASK);
        }
        return chars;
    }

    /**
     * Converts UTF-16 bytes to characters.
     *
     * @param head      bytes.
     * @param start     index of the first byte.
     * @param bigEndian true for big endian.
     * @return characters.
     */
    private static char[] utf16(final byte[] head, final int start, final boolean bigEndian) {
        final var chars = new char[(head.length - start) / 2];
        for (var i = 0; i < chars.length; i++) {
            final var a = head[start + 2 * i] & BYTE_MASK;
            final var b = head[start + 2 * i + 1] & BYTE_MASK;
            chars[i] = (char) (bigEndian ? (a << BITS_PER_BYTE) | b : (b << BITS_PER_BYTE) | a);
        }
        return chars;
    }

    /**
     * Skips to the end of a construct.
     *
     * @param text  text.
     * @param from  index to start searching at.
     * @param close closing sequence.
     * @return index after the closing sequence, or -1 if not found.
     */
    private static int skipTo(final char[] text, final int from, final String close) {
        for (var i = from; i + close.length() <= text.length; i++) {
            if (startsWith(text, i, close)) {
                return i + close.length();
            }
        }
        return -1;
    }

    /**
     * Skips a DOCTYPE, including quoted strings and the internal subset.
     *
     * @param text text.
     * @param from index after {@code <!DOCTYPE}.
     * @return index after the closing {@code >}, or -1 if not found.
     */
    private static int skipDoctype(final char[] text, final int from) {
        var depth = 0;
        var quote = 0;
        var i = from;
        while (i < text.length) {
            final var c = text[i];
            if (quote != 0) {
                if (c == quote) {
                    quote = 0;
                }
            } else if (c == '"' || c == '\'') {
                quote = c;
            } else if (c == '[') {
                depth++;
            } else if (c == ']') {
                depth--;
            } else if (depth > 0 && startsWith(text, i, COMMENT_OPEN)) {
                final var end = skipTo(text, i + COMMENT_OPEN.length(), COMMENT_CLOSE);
                if (end < 0) {
                    return -1;
                }
                i = end - 1;
            } else if (c == '>' && depth <= 0) {
                return i + 1;
            }
            i++;
        }
        return -1;
    }

    /**
     * Reads the local name of an element.
     *
     * @param text text.
     * @param from index after {@code <}.
     * @return local name, or null if there is no valid name or it may be cut.
     */
    private static String nameAt(final char[] text, final int from) {
        var i = from;
        if (i >= text.length || !isNameStart(text[i])) {
            return null;
        }
        var localStart = i;
        while (i < text.length && !isSpace(text[i]) && text[i] != '>' && text[i] != '/') {
            if (text[i] == ':') {
                localStart = i + 1;
            }
            i++;
        }
        if (i >= text.length || localStart == i) {
            return null;
        }
        return new String(text, localStart, i - localStart);
    }

    /**
     * Checks whether the text has a prefix at an index.
     *
     * @param text   text.
     * @param index  index.
     * @param prefix prefix.
     * @return true if it matches.
     */
    private static boolean startsWith(final char[] text, final int index, final String prefix) {
        if (index + prefix.length() > text.length) {
            return false;
        }
        for (var i = 0; i < prefix.length(); i++) {
            if (text[index + i] != prefix.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks whether a character is XML white space.
     *
     * @param c character.
     * @return true if it is white space.
     */
    private static boolean isSpace(final char c) {
        return c == ' ' || c == '\t' || c == '\n' || c == '\r';
    }

    /**
     * Checks whether a character can start an element name.
     *
     * @param c character.
     * @return true if it can.
     */
    private static boolean isNameStart(final char c) {
        return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z') || c == '_' || c == ':' || c >= NON_ASCII;
    }
}
