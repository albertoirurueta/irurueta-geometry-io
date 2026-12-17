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
package com.irurueta.geometry.io;

/**
 * Utility to write text as JSON strings, escaped as defined by RFC 8259.
 * Written locally because no irurueta dependency provides JSON support.
 */
final class JsonText {

    /**
     * First character above the control characters, which must be escaped.
     */
    private static final char FIRST_NON_CONTROL = 0x20;

    /**
     * Number of hexadecimal digits of a unicode escape.
     */
    private static final int HEX_DIGITS = 4;

    /**
     * Constructor.
     */
    private JsonText() {
    }

    /**
     * Converts text into a JSON string, including the surrounding quotes. Quotes, backslashes and control
     * characters are escaped; any other character, including non-ASCII ones, is kept so that it is encoded by
     * the charset of the output.
     *
     * @param text text to be converted, or null.
     * @return JSON string, or the JSON literal {@code null} if text is null.
     */
    static String quote(final String text) {
        if (text == null) {
            return "null";
        }
        final var builder = new StringBuilder(text.length() + 2);
        builder.append('"');
        for (var i = 0; i < text.length(); i++) {
            final var c = text.charAt(i);
            switch (c) {
                case '"' -> builder.append("\\\"");
                case '\\' -> builder.append("\\\\");
                case '\b' -> builder.append("\\b");
                case '\f' -> builder.append("\\f");
                case '\n' -> builder.append("\\n");
                case '\r' -> builder.append("\\r");
                case '\t' -> builder.append("\\t");
                default -> {
                    if (c < FIRST_NON_CONTROL) {
                        builder.append("\\u");
                        final var hex = Integer.toHexString(c);
                        builder.append("0".repeat(HEX_DIGITS - hex.length())).append(hex);
                    } else {
                        builder.append(c);
                    }
                }
            }
        }
        return builder.append('"').toString();
    }
}
