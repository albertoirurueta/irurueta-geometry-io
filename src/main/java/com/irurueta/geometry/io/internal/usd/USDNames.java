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

import java.text.Normalizer;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Names and text of USD layers: valid identifiers, unique names among siblings and escaping of strings and asset
 * paths for USDA.
 */
public final class USDNames {

    /**
     * Double quote delimiting string literals.
     */
    private static final String QUOTE = "\"";

    /**
     * Separator between a name and the counter that makes it unique.
     */
    private static final char SEPARATOR = '_';

    /**
     * Prefix added to a name that starts with a digit.
     */
    private static final char DIGIT_PREFIX = '_';

    /**
     * Value of the counter of the first repetition of a name.
     */
    private static final int FIRST_REPETITION = 1;

    /**
     * Number of hexadecimal digits of a {@code \x} escape.
     */
    private static final int HEX_DIGITS = 2;

    /**
     * First character that is not a control character.
     */
    private static final char FIRST_PRINTABLE = 0x20;

    /**
     * Character {@code DEL}.
     */
    private static final char DELETE = 0x7F;

    /**
     * Delimiter of an asset path.
     */
    private static final String ASSET_DELIMITER = "@";

    /**
     * Delimiter of an asset path that contains {@code @}.
     */
    private static final String ASSET_TRIPLE_DELIMITER = "@@@";

    /**
     * Prevents instantiation.
     */
    private USDNames() {
    }

    /**
     * Gives a valid USD identifier ({@code [A-Za-z_][A-Za-z0-9_]*}) from any text. Accents are removed when they have a
     * decomposition, and any other character becomes an underscore (one for each code point). A name that starts with
     * a digit is prefixed by an underscore. A name without any letter or digit gives the fallback, processed in the same
     * way (and {@code "_"} if it is not usable either).
     *
     * @param name     original name, may be {@code null}.
     * @param fallback identifier to use when the name has no letters or digits, may be {@code null}.
     * @return valid identifier.
     */
    static String identifier(final String name, final String fallback) {
        final var result = sanitize(name);
        if (result != null) {
            return result;
        }
        final var fallbackResult = sanitize(fallback);
        return fallbackResult != null ? fallbackResult : String.valueOf(DIGIT_PREFIX);
    }

    /**
     * Escapes a text to be written between double quotes in a USDA layer. The quotes are not added. Non-ASCII
     * characters are kept, because USDA is UTF-8.
     *
     * @param text text to escape, may be {@code null}.
     * @return escaped text; empty if the text is {@code null}.
     */
    static String escape(final String text) {
        if (text == null) {
            return "";
        }
        final var builder = new StringBuilder(text.length() + 2);
        for (var i = 0; i < text.length(); i++) {
            final var c = text.charAt(i);
            switch (c) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (c < FIRST_PRINTABLE || c == DELETE) {
                        builder.append("\\x");
                        final var hex = Integer.toHexString(c);
                        for (var j = hex.length(); j < HEX_DIGITS; j++) {
                            builder.append('0');
                        }
                        builder.append(hex);
                    } else {
                        builder.append(c);
                    }
                }
            }
        }
        return builder.toString();
    }

    /**
     * Gives the text of a string literal: the escaped text between double quotes.
     *
     * @param text text, may be {@code null}.
     * @return quoted text.
     */
    static String quote(final String text) {
        return QUOTE + escape(text) + QUOTE;
    }

    /**
     * Gives the text of an asset path literal. It is written between {@code @}; when it contains {@code @} it is
     * written between {@code @@@} and {@code @@@} inside it is escaped as {@code \@@@}.
     *
     * @param path path of the asset, may be {@code null}.
     * @return asset path literal.
     */
    static String assetPath(final String path) {
        final var text = path == null ? "" : path;
        if (text.indexOf('@') < 0) {
            return ASSET_DELIMITER + text + ASSET_DELIMITER;
        }
        return ASSET_TRIPLE_DELIMITER + text.replace(ASSET_TRIPLE_DELIMITER, "\\" + ASSET_TRIPLE_DELIMITER)
                + ASSET_TRIPLE_DELIMITER;
    }

    /**
     * Converts a text into an identifier.
     *
     * @param name text to convert, may be {@code null}.
     * @return identifier, or {@code null} if the text has no letter or digit.
     */
    private static String sanitize(final String name) {
        if (name == null || name.isEmpty()) {
            return null;
        }
        final var decomposed = Normalizer.normalize(name, Normalizer.Form.NFD);
        final var builder = new StringBuilder(decomposed.length() + 1);
        var valid = false;
        var i = 0;
        while (i < decomposed.length()) {
            final var codePoint = decomposed.codePointAt(i);
            i += Character.charCount(codePoint);
            if (isAsciiLetterOrDigit(codePoint)) {
                builder.append((char) codePoint);
                valid = true;
            } else if (codePoint == '_') {
                builder.append('_');
            } else if (Character.getType(codePoint) != Character.NON_SPACING_MARK
                    && Character.getType(codePoint) != Character.ENCLOSING_MARK) {
                builder.append('_');
            }
        }
        if (!valid) {
            return null;
        }
        if (Character.isDigit(builder.charAt(0))) {
            builder.insert(0, DIGIT_PREFIX);
        }
        return builder.toString();
    }

    /**
     * Checks whether a code point is an ASCII letter or digit.
     *
     * @param codePoint code point to check.
     * @return true if it is {@code A-Z}, {@code a-z} or {@code 0-9}.
     */
    private static boolean isAsciiLetterOrDigit(final int codePoint) {
        return (codePoint >= 'a' && codePoint <= 'z') || (codePoint >= 'A' && codePoint <= 'Z')
                || (codePoint >= '0' && codePoint <= '9');
    }

    /**
     * Gives unique names among the siblings of a prim. Repeated names get a counter ({@code name_1},
     * {@code name_2}, ...). Time is linear in the number of names, even when all of them are equal.
     */
    public static final class Unique {

        /**
         * Names already given.
         */
        private final Set<String> used = new HashSet<>();

        /**
         * Next counter to try for each repeated base name.
         */
        private final Map<String, Integer> counters = new HashMap<>();

        /**
         * Gives a name that has not been given before by this instance.
         *
         * @param name wanted name, which should be a valid identifier.
         * @return the same name if it is free, or the name followed by a counter.
         */
        public String next(final String name) {
            if (used.add(name)) {
                return name;
            }
            var counter = counters.getOrDefault(name, FIRST_REPETITION);
            String candidate;
            do {
                candidate = name + SEPARATOR + counter;
                counter++;
            } while (!used.add(candidate));
            counters.put(name, counter);
            return candidate;
        }

        /**
         * Gives a unique valid identifier from any text.
         *
         * @param name     original name, may be {@code null}.
         * @param fallback identifier used when the name has no letters or digits.
         * @return unique valid identifier.
         * @see USDNames#identifier(String, String)
         */
        public String next(final String name, final String fallback) {
            return next(identifier(name, fallback));
        }
    }
}
