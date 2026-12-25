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
package com.irurueta.geometry.io.internal.obj;

import com.irurueta.geometry.io.internal.core.DecimalParser;
import com.irurueta.geometry.io.internal.core.TextBuffer;
import java.nio.charset.StandardCharsets;

/**
 * A logical line of an OBJ file, parsed in place so that no {@link String} is created for its numbers. The same
 * instance is reused for every line.
 * <p>
 * A line is read by storing each physical line in the buffer returned by {@link #start()} or {@link #input()},
 * then calling {@link #append()} while it indicates that the line is continued, and finally {@link #split()}:
 * <ul>
 * <li>Continued lines (those ending in a backslash) are joined as
 * {@code TextLines.readLogicalLine} does.</li>
 * <li>The line is split on the white space of {@link Character#isWhitespace(int)}. The first word gives the kind
 * of line and the following ones are its arguments.</li>
 * <li>Names, paths and comments must be taken from {@link #text()}.</li>
 * </ul>
 * It is implemented here because no irurueta dependency parses text.
 * <p>
 * Instances are not thread safe.
 */
public final class OBJLine {

    /**
     * Number of parts ({@code v/vt/vn}) of the corner of a face.
     */
    public static final int CORNER_PARTS = 3;

    /**
     * Character that, at the end of a line, joins it with the next one.
     */
    private static final byte CONTINUATION = '\\';

    /**
     * Character that starts a comment line.
     */
    private static final byte COMMENT = '#';

    /**
     * Separator placed between a continued line and the following one.
     */
    private static final byte JOINER = ' ';

    /**
     * Separator of the indices of the corner of a face.
     */
    private static final byte INDEX_SEPARATOR = '/';

    /**
     * Highest ASCII character.
     */
    private static final char MAX_ASCII = 127;

    /**
     * Initial number of word bounds (start and end) that can be stored.
     */
    private static final int INITIAL_BOUNDS = 32;

    /**
     * Number of word bounds above which the array is released before splitting another line.
     */
    private static final int MAX_RETAINED_BOUNDS = 1024;

    /**
     * Length of the keywords {@code usemtl} and {@code mtllib}.
     */
    private static final int MATERIAL_KEYWORD_LENGTH = 6;

    /**
     * Keyword that sets the material in force.
     */
    private static final byte[] USEMTL = "usemtl".getBytes(StandardCharsets.US_ASCII);

    /**
     * Keyword that references a material library.
     */
    private static final byte[] MTLLIB = "mtllib".getBytes(StandardCharsets.US_ASCII);

    /**
     * Bytes of the logical line.
     */
    private TextBuffer line = new TextBuffer();

    /**
     * Buffer where physical lines are read.
     */
    private TextBuffer physical = new TextBuffer();

    /**
     * Indicates whether the next physical line is the first one of the logical line.
     */
    private boolean first;

    /**
     * Bytes that have been split: those of the line, or a copy where white space outside ASCII is a space.
     */
    private byte[] data;

    /**
     * Start and end of each word of the line, the first one being the keyword.
     */
    private int[] bounds = new int[INITIAL_BOUNDS];

    /**
     * Number of words of the line.
     */
    private int words;

    /**
     * Kind of the line.
     */
    private Kind kind = Kind.OTHER;

    /**
     * Start of each part of the selected corner.
     */
    private final int[] cornerStarts = new int[CORNER_PARTS];

    /**
     * End of each part of the selected corner.
     */
    private final int[] cornerEnds = new int[CORNER_PARTS];

    /**
     * Starts a new logical line.
     *
     * @return buffer where its first physical line must be stored.
     */
    public TextBuffer start() {
        line.clear();
        first = true;
        return physical;
    }

    /**
     * Gets the buffer where physical lines are stored.
     *
     * @return buffer where the next physical line must be stored.
     */
    public TextBuffer input() {
        return physical;
    }

    /**
     * Adds to the logical line the physical line that has been stored in the buffer.
     *
     * @return true if the line is continued on the next physical line, which must be added too unless the end of
     * the file has been reached.
     */
    public boolean append() {
        // comment lines are never continued, but lines joined to a previous one are not comments
        final var end = first && isComment(physical) ? -1 : continuationIndex(physical);
        if (first && end < 0) {
            // most lines are not continued, so they are not copied
            final var swap = line;
            line = physical;
            physical = swap;
        } else {
            if (!first) {
                line.append(JOINER);
            }
            line.append(physical.array(), 0, end < 0 ? physical.length() : end);
        }
        first = false;
        return end >= 0;
    }

    /**
     * Finds the kind of the logical line and splits it into words. The arguments of comments and of lines of
     * unknown kind are not split.
     */
    public void split() {
        if (bounds.length > MAX_RETAINED_BOUNDS) {
            bounds = new int[INITIAL_BOUNDS];
        }
        words = 0;
        kind = Kind.OTHER;

        final int length;
        if (line.isAscii()) {
            data = line.array();
            length = line.length();
        } else {
            data = replaceUnicodeSpaces(line.toString());
            length = data.length;
        }

        var pos = nextWord(0, length);
        while (pos < length) {
            final var end = endOfWord(pos, length);
            addWord(pos, end);
            if (words == 1) {
                kind = kindOf(pos, end);
                if (kind == Kind.COMMENT || kind == Kind.OTHER) {
                    return;
                }
            }
            pos = nextWord(end, length);
        }
    }

    /**
     * Gets the original text of the logical line.
     *
     * @return text of the line.
     */
    public String text() {
        return line.toString();
    }

    /**
     * Gets the kind of the line.
     *
     * @return kind of the line.
     */
    public Kind kind() {
        return kind;
    }

    /**
     * Gets the number of words that follow the keyword. It is zero for comments and lines of unknown kind.
     *
     * @return number of arguments.
     */
    public int argumentCount() {
        return Math.max(words - 1, 0);
    }

    /**
     * Indicates whether an argument starts with a given ASCII character.
     *
     * @param argument  zero-based index of the argument.
     * @param character ASCII character.
     * @return true if the argument starts with it.
     * @throws IndexOutOfBoundsException if there is no such argument.
     */
    public boolean argumentStartsWith(final int argument, final char character) {
        return data[bounds[wordOf(argument)]] == character;
    }

    /**
     * Parses an argument as a {@code float}.
     *
     * @param argument zero-based index of the argument.
     * @return same value as {@link Float#parseFloat(String)}.
     * @throws NumberFormatException     if the argument is not a number.
     * @throws IndexOutOfBoundsException if there is no such argument.
     */
    public float parseFloat(final int argument) {
        final var pos = wordOf(argument);
        return DecimalParser.parseFloat(data, bounds[pos], bounds[pos + 1] - bounds[pos]);
    }

    /**
     * Parses an argument as a {@code double}.
     *
     * @param argument zero-based index of the argument.
     * @return same value as {@link Double#parseDouble(String)}.
     * @throws NumberFormatException     if the argument is not a number.
     * @throws IndexOutOfBoundsException if there is no such argument.
     */
    public double parseDouble(final int argument) {
        final var pos = wordOf(argument);
        return DecimalParser.parseDouble(data, bounds[pos], bounds[pos + 1] - bounds[pos]);
    }

    /**
     * Selects an argument as the corner of a face, of the form {@code v/vt/vn}, so that its indices can be read
     * with {@link #hasCornerIndex(int)} and {@link #cornerIndex(int)}. Parts after the third one are ignored.
     *
     * @param argument zero-based index of the argument.
     * @throws IndexOutOfBoundsException if there is no such argument.
     */
    public void selectCorner(final int argument) {
        final var word = wordOf(argument);
        var pos = bounds[word];
        final var end = bounds[word + 1];
        for (var part = 0; part < CORNER_PARTS; part++) {
            cornerStarts[part] = pos;
            while (pos < end && data[pos] != INDEX_SEPARATOR) {
                pos++;
            }
            cornerEnds[part] = pos;
            if (pos < end) {
                pos++;
            }
        }
    }

    /**
     * Indicates whether the selected corner has an index.
     *
     * @param part 0 for the vertex, 1 for the texture and 2 for the normal.
     * @return true if the index is present.
     * @throws IndexOutOfBoundsException if part is not 0, 1 or 2.
     */
    public boolean hasCornerIndex(final int part) {
        return cornerEnds[part] > cornerStarts[part];
    }

    /**
     * Parses an index of the selected corner.
     *
     * @param part 0 for the vertex, 1 for the texture and 2 for the normal.
     * @return same value as {@link Long#parseLong(String)}.
     * @throws NumberFormatException     if the index is not an integer that fits in a {@code long}.
     * @throws IndexOutOfBoundsException if part is not 0, 1 or 2.
     */
    public long cornerIndex(final int part) {
        return DecimalParser.parseLong(data, cornerStarts[part], cornerEnds[part] - cornerStarts[part]);
    }

    /**
     * Indicates whether the first non-blank character of a physical line is the comment marker.
     *
     * @param text physical line.
     * @return true if the line is a comment.
     */
    private static boolean isComment(final TextBuffer text) {
        if (text.isAscii()) {
            final var bytes = text.array();
            for (var i = 0; i < text.length(); i++) {
                if (!Character.isWhitespace(bytes[i])) {
                    return bytes[i] == COMMENT;
                }
            }
            return false;
        }
        final var stripped = text.toString().stripLeading();
        return !stripped.isEmpty() && stripped.charAt(0) == COMMENT;
    }

    /**
     * Finds the backslash that ends a physical line, ignoring trailing white space.
     *
     * @param text physical line.
     * @return position of the backslash in the buffer, or -1 if the line is not continued.
     */
    private static int continuationIndex(final TextBuffer text) {
        final var bytes = text.array();
        var i = text.length() - 1;
        if (text.isAscii()) {
            while (i >= 0 && Character.isWhitespace(bytes[i])) {
                i--;
            }
            return i >= 0 && bytes[i] == CONTINUATION ? i : -1;
        }

        final var stripped = text.toString().stripTrailing();
        if (stripped.isEmpty() || stripped.charAt(stripped.length() - 1) != CONTINUATION) {
            return -1;
        }
        // only white space follows the backslash, so it is the last one of the buffer
        while (bytes[i] != CONTINUATION) {
            i--;
        }
        return i;
    }

    /**
     * Encodes a text replacing white space outside ASCII by spaces.
     *
     * @param text text of a line.
     * @return UTF-8 bytes of the text.
     */
    private static byte[] replaceUnicodeSpaces(final String text) {
        final var chars = text.toCharArray();
        for (var i = 0; i < chars.length; i++) {
            if (chars[i] > MAX_ASCII && Character.isWhitespace(chars[i])) {
                chars[i] = JOINER;
            }
        }
        return new String(chars).getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Finds the start of the next word.
     *
     * @param from   position where the search starts.
     * @param length number of bytes of the line.
     * @return position of the first byte that is not white space, or length if there is none.
     */
    private int nextWord(final int from, final int length) {
        var pos = from;
        // bytes of multibyte characters are negative, so they are never white space
        while (pos < length && Character.isWhitespace(data[pos])) {
            pos++;
        }
        return pos;
    }

    /**
     * Finds the end of a word.
     *
     * @param from   start of the word.
     * @param length number of bytes of the line.
     * @return position of the first white space, or length if there is none.
     */
    private int endOfWord(final int from, final int length) {
        var pos = from;
        while (pos < length && !Character.isWhitespace(data[pos])) {
            pos++;
        }
        return pos;
    }

    /**
     * Stores the bounds of a word.
     *
     * @param start start of the word.
     * @param end   end of the word.
     */
    private void addWord(final int start, final int end) {
        final var pos = 2 * words;
        if (pos == bounds.length) {
            final var larger = new int[2 * bounds.length];
            System.arraycopy(bounds, 0, larger, 0, pos);
            bounds = larger;
        }
        bounds[pos] = start;
        bounds[pos + 1] = end;
        words++;
    }

    /**
     * Gets the position in the bounds of an argument.
     *
     * @param argument zero-based index of the argument.
     * @return position of its start.
     * @throws IndexOutOfBoundsException if there is no such argument.
     */
    private int wordOf(final int argument) {
        if (argument < 0 || argument >= argumentCount()) {
            throw new IndexOutOfBoundsException(argument);
        }
        return 2 * (argument + 1);
    }

    /**
     * Gets the kind of a line from its keyword.
     *
     * @param start start of the keyword.
     * @param end   end of the keyword.
     * @return kind of the line.
     */
    private Kind kindOf(final int start, final int end) {
        if (data[start] == COMMENT) {
            return Kind.COMMENT;
        }
        return switch (end - start) {
            case 1 -> switch (data[start]) {
                case 'v' -> Kind.VERTEX;
                case 'f' -> Kind.FACE;
                case 'l' -> Kind.LINE;
                case 'p' -> Kind.POINT;
                case 'o' -> Kind.OBJECT;
                case 'g' -> Kind.GROUP;
                default -> Kind.OTHER;
            };
            case 2 -> {
                if (data[start] != 'v') {
                    yield Kind.OTHER;
                }
                yield switch (data[start + 1]) {
                        case 't' -> Kind.TEXTURE;
                        case 'n' -> Kind.NORMAL;
                        default -> Kind.OTHER;
                    };
            }
            case MATERIAL_KEYWORD_LENGTH -> {
                if (matches(start, USEMTL)) {
                    yield Kind.USEMTL;
                }
                yield matches(start, MTLLIB) ? Kind.MTLLIB : Kind.OTHER;
            }
            default -> Kind.OTHER;
        };
    }

    /**
     * Indicates whether the bytes starting at a position are those of a keyword.
     *
     * @param start   position of the first byte.
     * @param keyword keyword to compare with.
     * @return true if they are equal.
     */
    private boolean matches(final int start, final byte[] keyword) {
        for (var i = 0; i < keyword.length; i++) {
            if (data[start + i] != keyword[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Kind of a line, given by its first word.
     */
    public enum Kind {
        /**
         * Vertex coordinates ({@code v}).
         */
        VERTEX,

        /**
         * Texture coordinates ({@code vt}).
         */
        TEXTURE,

        /**
         * Normal coordinates ({@code vn}).
         */
        NORMAL,

        /**
         * Face ({@code f}).
         */
        FACE,

        /**
         * Polyline ({@code l}).
         */
        LINE,

        /**
         * Points ({@code p}).
         */
        POINT,

        /**
         * Material in force ({@code usemtl}).
         */
        USEMTL,

        /**
         * Material library ({@code mtllib}).
         */
        MTLLIB,

        /**
         * Object name ({@code o}).
         */
        OBJECT,

        /**
         * Group name ({@code g}).
         */
        GROUP,

        /**
         * Comment.
         */
        COMMENT,

        /**
         * Any other line, blank ones included.
         */
        OTHER
    }
}
