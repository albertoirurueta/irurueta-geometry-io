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
package com.irurueta.geometry.io.internal.off;

/**
 * Detects OFF files from their leading bytes.
 */
public final class OFFFormat {

    /**
     * Keyword of the format.
     */
    public static final String KEYWORD = "OFF";

    /**
     * Prefix of the texture coordinates in the keyword.
     */
    public static final String TEXTURE_PREFIX = "ST";

    /**
     * Prevents instantiation.
     */
    private OFFFormat() {
    }

    /**
     * Indicates whether leading bytes of a file are those of an OFF file: after empty lines and comments, the keyword
     * {@code [ST][C][N][4|n]OFF} followed by the end of the head, white space, a digit (the counts can be glued to
     * the keyword) or a comment. The variants that are not supported ({@code 4OFF}, {@code nOFF} and
     * {@code OFF BINARY}) are recognised too, so that loading them gives a clear error.
     *
     * @param head   leading bytes of the file.
     * @param length number of valid bytes in {@code head}.
     * @return true if the bytes are those of an OFF file, false otherwise.
     */
    public static boolean isOffHead(final byte[] head, final int length) {
        var p = skipBlank(head, length, 0);
        if (p < 0) {
            return false;
        }
        if (matches(head, length, p, TEXTURE_PREFIX)) {
            p += TEXTURE_PREFIX.length();
        }
        if (p < length && head[p] == 'C') {
            p++;
        }
        if (p < length && head[p] == 'N') {
            p++;
        }
        if (p < length && (head[p] == '4' || head[p] == 'n')) {
            p++;
        }
        if (!matches(head, length, p, KEYWORD)) {
            return false;
        }
        p += KEYWORD.length();
        return p >= length || head[p] <= ' ' || head[p] == '#' || (head[p] >= '0' && head[p] <= '9');
    }

    /**
     * Skips white space and comments.
     *
     * @param head   bytes.
     * @param length number of valid bytes.
     * @param start  position to start.
     * @return position of the first byte of content, or -1 if there is none.
     */
    public static int skipBlank(final byte[] head, final int length, final int start) {
        var p = start;
        while (p < length) {
            if (head[p] == '#') {
                while (p < length && head[p] != '\n' && head[p] != '\r') {
                    p++;
                }
            } else if (head[p] <= ' ') {
                p++;
            } else {
                return p;
            }
        }
        return -1;
    }

    /**
     * Checks whether a text is at a position of the head.
     *
     * @param head   bytes.
     * @param length number of valid bytes.
     * @param p      position.
     * @param text   ASCII text.
     * @return true if the text is there.
     */
    private static boolean matches(final byte[] head, final int length, final int p, final String text) {
        if (p + text.length() > length) {
            return false;
        }
        for (var i = 0; i < text.length(); i++) {
            if (head[p + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }
}
