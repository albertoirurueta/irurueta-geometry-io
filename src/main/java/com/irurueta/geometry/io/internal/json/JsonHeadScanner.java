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

import com.irurueta.geometry.io.GLTFLoader;
import com.irurueta.geometry.io.JsonLoader;
import java.nio.charset.StandardCharsets;

/**
 * Scans the leading bytes of a file as JSON text, without parsing it: it skips white space, strings and whole values so
 * that a few members of the first object of a document can be recognised. It is shared by the detection of the JSON
 * meshes written by this library ({@link JsonLoader}) and of glTF files ({@link GLTFLoader}).
 * <p>
 * Positions are indices in an array of bytes, and {@code length} is the number of valid bytes of the array. Methods
 * that find the end of a value return {@code -1} when the value is not complete within the bytes.
 */
public final class JsonHeadScanner {

    /**
     * Number of leading bytes of a file that are inspected to detect a JSON mesh.
     */
    public static final int HEAD_SIZE = 64 * 1024;

    /**
     * Length of the UTF-8 byte order mark.
     */
    public static final int BOM_LENGTH = 3;

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int BOM_0 = 0xEF;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int BOM_1 = 0xBB;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int BOM_2 = 0xBF;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Key of the format, whose value identifies the files of version 2.
     */
    private static final String FORMAT_KEY = JsonV2Format.KEY_FORMAT;

    /**
     * Key of the textures, which is the first key of the files of version 1.
     */
    private static final String TEXTURES_KEY = JsonV2Format.KEY_TEXTURES;

    /**
     * Key of the chunks.
     */
    private static final String CHUNKS_KEY = JsonV2Format.KEY_CHUNKS;

    /**
     * Key of the identifier of a texture.
     */
    private static final String ID_KEY = JsonV2Format.KEY_ID;

    /**
     * Not instantiable.
     */
    private JsonHeadScanner() {
    }

    /**
     * Indicates whether the bytes start with the UTF-8 byte order mark.
     *
     * @param head   bytes to be checked.
     * @param length number of valid bytes.
     * @return true if there is a byte order mark.
     */
    public static boolean hasBom(final byte[] head, final int length) {
        return length >= BOM_LENGTH && (head[0] & BYTE_MASK) == BOM_0 && (head[1] & BYTE_MASK) == BOM_1
                && (head[2] & BYTE_MASK) == BOM_2;
    }

    /**
     * Skips the white space of JSON.
     *
     * @param head   bytes to be checked.
     * @param from   first position to be checked.
     * @param length number of valid bytes.
     * @return position of the first byte that is not white space, or {@code length}.
     */
    public static int skipWhiteSpace(final byte[] head, final int from, final int length) {
        var pos = from;
        while (pos < length && isWhiteSpace(head[pos])) {
            pos++;
        }
        return pos;
    }

    /**
     * Finds the value of a member of an object.
     *
     * @param head   bytes to be checked.
     * @param from   position of the opening brace of the object.
     * @param length number of valid bytes.
     * @param key    key of the member, without escapes.
     * @return position of the first byte of the value, or -1 if the byte at {@code from} is not an opening brace, the
     * object has no such member or it is not complete in the bytes.
     */
    public static int findMember(final byte[] head, final int from, final int length, final String key) {
        if (from >= length || head[from] != '{') {
            return -1;
        }
        var pos = from + 1;
        while (true) {
            pos = skipWhiteSpace(head, pos, length);
            if (pos >= length || head[pos] != '"') {
                return -1;
            }
            final var keyEnd = skipString(head, pos, length);
            if (keyEnd < 0) {
                return -1;
            }
            final var name = new String(head, pos + 1, keyEnd - pos - 2, StandardCharsets.UTF_8);
            pos = skipWhiteSpace(head, keyEnd, length);
            if (pos >= length || head[pos] != ':') {
                return -1;
            }
            pos = skipWhiteSpace(head, pos + 1, length);
            if (pos >= length) {
                return -1;
            }
            if (key.equals(name)) {
                return pos;
            }
            final var valueEnd = skipValue(head, pos, length);
            if (valueEnd < 0) {
                return -1;
            }
            pos = skipWhiteSpace(head, valueEnd, length);
            if (pos >= length || head[pos] != ',') {
                return -1;
            }
            pos++;
        }
    }

    /**
     * Indicates whether the leading bytes of a file are the start of a JSON mesh. See {@link JsonLoader#isValidFile()}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return true if the bytes look like the start of a JSON mesh, false otherwise.
     */
    public static boolean isJsonHead(final byte[] head, final int length) {
        return jsonVersion(head, length) != 0;
    }

    /**
     * Gets the version of the JSON mesh that starts with some bytes. See {@link JsonLoader#isValidFile()}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return 2 if the bytes start a document of version 2, 1 if they start a document of version 1, or 0 if they
     * are not the start of a JSON mesh.
     */
    public static int jsonVersion(final byte[] head, final int length) {
        var pos = hasBom(head, length) ? BOM_LENGTH : 0;
        pos = skipWhiteSpace(head, pos, length);
        if (pos >= length || head[pos] != '{') {
            return 0;
        }
        pos++;

        // version 1 is only a candidate: a later format member means that the document has version 2
        var version = 0;
        var first = true;
        while (true) {
            pos = skipWhiteSpace(head, pos, length);
            if (pos >= length || head[pos] != '"') {
                return version;
            }
            final var keyEnd = skipString(head, pos, length);
            if (keyEnd < 0) {
                return version;
            }
            final var key = new String(head, pos + 1, keyEnd - pos - 2, StandardCharsets.UTF_8);
            pos = skipWhiteSpace(head, keyEnd, length);
            if (pos >= length || head[pos] != ':') {
                return version;
            }
            pos = skipWhiteSpace(head, pos + 1, length);
            if (pos >= length) {
                return version;
            }

            if (FORMAT_KEY.equals(key)) {
                return isFormatName(head, pos, length) ? 2 : version;
            }
            if (first && TEXTURES_KEY.equals(key)) {
                version = isVersion1Textures(head, pos, length) ? 1 : 0;
            }
            first = false;

            final var valueEnd = skipValue(head, pos, length);
            if (valueEnd < 0) {
                return version;
            }
            pos = skipWhiteSpace(head, valueEnd, length);
            if (pos >= length || head[pos] != ',') {
                return version;
            }
            pos++;
        }
    }

    /**
     * Indicates whether a byte is white space of JSON.
     *
     * @param value byte to be checked.
     * @return true if it is a space, tab, line feed or carriage return.
     */
    static boolean isWhiteSpace(final byte value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r';
    }

    /**
     * Skips a string.
     *
     * @param head   bytes to be checked.
     * @param from   position of the opening quote.
     * @param length number of valid bytes.
     * @return position after the closing quote, or -1 if the string is not closed in the bytes.
     */
    static int skipString(final byte[] head, final int from, final int length) {
        var pos = from + 1;
        while (pos < length) {
            final var value = head[pos];
            if (value == '\\') {
                pos += 2;
            } else if (value == '"') {
                return pos + 1;
            } else {
                pos++;
            }
        }
        return -1;
    }

    /**
     * Skips a value of any type.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte of the value.
     * @param length number of valid bytes.
     * @return position after the value, or -1 if the value is not complete in the bytes.
     */
    static int skipValue(final byte[] head, final int from, final int length) {
        final var first = head[from];
        if (first == '"') {
            return skipString(head, from, length);
        }

        var pos = from;
        if (first == '{' || first == '[') {
            var depth = 0;
            while (pos < length) {
                final var value = head[pos];
                if (value == '"') {
                    pos = skipString(head, pos, length);
                    if (pos < 0) {
                        return -1;
                    }
                    continue;
                }
                if (value == '{' || value == '[') {
                    depth++;
                } else if (value == '}' || value == ']') {
                    depth--;
                    if (depth == 0) {
                        return pos + 1;
                    }
                }
                pos++;
            }
            return -1;
        }

        // number, true, false or null: it cannot be empty, and it must be followed by something
        while (pos < length && head[pos] != ',' && head[pos] != '}' && head[pos] != ']'
                && !isWhiteSpace(head[pos])) {
            pos++;
        }
        return pos > from && pos < length ? pos : -1;
    }

    /**
     * Indicates whether the bytes at a position are some text.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte to be compared.
     * @param length number of valid bytes.
     * @param text   ASCII text to be found.
     * @return true if the text is found.
     */
    static boolean startsWith(final byte[] head, final int from, final int length, final String text) {
        if (from + text.length() > length) {
            return false;
        }
        for (var i = 0; i < text.length(); i++) {
            if (head[from + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Indicates whether the value that starts at a position is the name of the format of version 2.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte of the value.
     * @param length number of valid bytes.
     * @return true if the value is the name of the format.
     */
    private static boolean isFormatName(final byte[] head, final int from, final int length) {
        return startsWith(head, from, length, '"' + JsonV2Format.FORMAT_NAME + '"');
    }

    /**
     * Indicates whether the value that starts at a position is the array of textures of a version 1 file: it is
     * empty and followed by the chunks, or its first element starts with the id.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte of the value.
     * @param length number of valid bytes.
     * @return true if the value is the array of textures of a version 1 file.
     */
    private static boolean isVersion1Textures(final byte[] head, final int from, final int length) {
        if (head[from] != '[') {
            return false;
        }
        var pos = skipWhiteSpace(head, from + 1, length);
        if (pos >= length) {
            return false;
        }
        if (head[pos] == ']') {
            pos = skipWhiteSpace(head, pos + 1, length);
            if (pos >= length || head[pos] != ',') {
                return false;
            }
            pos = skipWhiteSpace(head, pos + 1, length);
            return startsWith(head, pos, length, '"' + CHUNKS_KEY + '"');
        }
        if (head[pos] != '{') {
            return false;
        }
        pos = skipWhiteSpace(head, pos + 1, length);
        return startsWith(head, pos, length, '"' + ID_KEY + '"');
    }
}
