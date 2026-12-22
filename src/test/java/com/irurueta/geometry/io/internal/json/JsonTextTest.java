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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link JsonText}.
 */
class JsonTextTest {

    /**
     * Checks that plain text is only surrounded by quotes.
     */
    @Test
    void quote_whenPlainText_surroundsByQuotes() {
        assertEquals("\"mesh 1\"", JsonText.quote("mesh 1"));
    }

    /**
     * Checks that quotes and backslashes are escaped.
     */
    @Test
    void quote_whenQuotesAndBackslashes_escapesThem() {
        assertEquals("\"a\\\"b\\\\c\"", JsonText.quote("a\"b\\c"));
    }

    /**
     * Checks that control characters are escaped.
     */
    @Test
    void quote_whenControlCharacters_escapesThem() {
        assertEquals("\"\\b\\f\\n\\r\\t\\u0001\\u001f\"", JsonText.quote("\b\f\n\r\t\u0001\u001f"));
    }

    /**
     * Checks that non-ASCII characters are kept.
     */
    @Test
    void quote_whenNonAsciiText_keepsIt() {
        assertEquals("\"caf\u00e9 \u65e5\u672c\"", JsonText.quote("caf\u00e9 \u65e5\u672c"));
    }

    /**
     * Checks that an empty text gives an empty JSON string.
     */
    @Test
    void quote_whenEmpty_returnsEmptyString() {
        assertEquals("\"\"", JsonText.quote(""));
    }

    /**
     * Checks that null gives the JSON null literal.
     */
    @Test
    void quote_whenNull_returnsNullLiteral() {
        assertEquals("null", JsonText.quote(null));
    }
}
