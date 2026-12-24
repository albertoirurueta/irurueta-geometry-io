/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.AbstractFileAccess;
import java.io.IOException;
import java.util.ArrayList;

/**
 * Utility methods to read and tokenize the text lines of OBJ and MTL files.
 * Local implementation because no irurueta dependency covers text parsing.
 */
public final class TextLines {

    /**
     * Character that, at the end of a line, joins it with the next one.
     */
    private static final char CONTINUATION = '\\';

    /**
     * Character that starts a comment line.
     */
    private static final char COMMENT = '#';

    /**
     * Separator placed between a continued line and the following one.
     */
    private static final char JOINER = ' ';

    /**
     * Returned when there are no tokens.
     */
    private static final String[] NO_TOKENS = new String[0];

    /**
     * Constructor to prevent instantiation.
     */
    private TextLines() {
    }

    /**
     * Reads the next line, joined with the following ones while it ends in a backslash. Whitespace after the
     * backslash is tolerated and the backslash is replaced by a space. Comment lines (first non-blank character
     * is {@code #}) are never continued. A continuation at the end of the file ends the line.
     *
     * @param fileAccess file access to read from.
     * @return the logical line, or null at the end of the file.
     * @throws IOException if an I/O error occurs.
     */
    public static String readLogicalLine(final AbstractFileAccess fileAccess) throws IOException {
        var line = fileAccess.readLine();
        if (line == null || isComment(line)) {
            return line;
        }

        var end = continuationIndex(line);
        if (end < 0) {
            return line;
        }

        final var builder = new StringBuilder(line.length() * 2);
        while (end >= 0) {
            builder.append(line, 0, end);
            line = fileAccess.readLine();
            if (line == null) {
                return builder.toString();
            }
            builder.append(JOINER);
            end = continuationIndex(line);
        }
        return builder.append(line).toString();
    }

    /**
     * Gets the text after a keyword. Case-sensitive; leading whitespace of the line is ignored.
     *
     * @param line    line to inspect.
     * @param keyword keyword the line must start with.
     * @return text after the keyword, trimmed, or null if the line does not start with the keyword followed by
     * whitespace, or nothing follows the keyword.
     */
    public static String argumentsOf(final String line, final String keyword) {
        if (line == null) {
            return null;
        }
        final var text = line.stripLeading();
        final var length = keyword.length();
        if (text.length() <= length || !text.startsWith(keyword) || !Character.isWhitespace(text.charAt(length))) {
            return null;
        }
        final var arguments = text.substring(length).strip();
        return arguments.isEmpty() ? null : arguments;
    }

    /**
     * Splits text on any run of whitespace.
     *
     * @param text text to split.
     * @return tokens, or an empty array if the text is blank.
     */
    public static String[] split(final String text) {
        final var length = text.length();
        final var tokens = new ArrayList<String>();
        var start = -1;
        for (var i = 0; i < length; i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                if (start >= 0) {
                    tokens.add(text.substring(start, i));
                    start = -1;
                }
            } else if (start < 0) {
                start = i;
            }
        }
        if (start >= 0) {
            tokens.add(text.substring(start));
        }
        return tokens.isEmpty() ? NO_TOKENS : tokens.toArray(NO_TOKENS);
    }

    /**
     * Indicates whether the first non-blank character of a line is the comment marker.
     *
     * @param line line to check.
     * @return true if the line is a comment.
     */
    private static boolean isComment(final String line) {
        final var length = line.length();
        for (var i = 0; i < length; i++) {
            final var c = line.charAt(i);
            if (!Character.isWhitespace(c)) {
                return c == COMMENT;
            }
        }
        return false;
    }

    /**
     * Finds the backslash that ends a line, ignoring trailing whitespace.
     *
     * @param line line to check.
     * @return index of the backslash, or -1 if the line is not continued.
     */
    private static int continuationIndex(final String line) {
        var i = line.length() - 1;
        while (i >= 0 && Character.isWhitespace(line.charAt(i))) {
            i--;
        }
        return i >= 0 && line.charAt(i) == CONTINUATION ? i : -1;
    }
}
