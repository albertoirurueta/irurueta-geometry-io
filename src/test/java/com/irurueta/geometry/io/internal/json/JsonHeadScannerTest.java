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
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.ParameterizedTest;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link JsonHeadScanner}.
 */
class JsonHeadScannerTest {

    /**
     * Number of white space characters at the start of the text used to check them.
     */
    private static final int FOUR_WHITE_SPACES = 4;

    /**
     * Document used to find members.
     */
    private static final String DOCUMENT = "{ \"a\" : [1, {\"x\":\"}\"}], \"b\":\"text\\\"\" , \"c\":{\"d\":1} }";

    /**
     * Start of every document, without the footer.
     */
    private static final String HEAD = "{\"format\":\"irurueta-geometry-io\",\"version\":2,";

    /**
     * Checks the byte order mark.
     */
    @Test
    void hasBom_whenMarkOrNot_detectsIt() {
        final var mark = new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

        assertTrue(JsonHeadScanner.hasBom(mark, JsonHeadScanner.BOM_LENGTH));
        assertFalse(JsonHeadScanner.hasBom(mark, 2));
        assertFalse(JsonHeadScanner.hasBom(new byte[]{'{', ' ', ' '}, JsonHeadScanner.BOM_LENGTH));
    }

    /**
     * Checks that members are found whatever their position and the value that precedes them.
     */
    @Test
    void findMember_whenMemberExists_returnsPositionOfValue() {
        final var bytes = DOCUMENT.getBytes(StandardCharsets.UTF_8);

        assertEquals(DOCUMENT.indexOf('['), JsonHeadScanner.findMember(bytes, 0, bytes.length, "a"));
        assertEquals(DOCUMENT.indexOf("\"text"), JsonHeadScanner.findMember(bytes, 0, bytes.length, "b"));
        assertEquals(DOCUMENT.indexOf("{\"d"), JsonHeadScanner.findMember(bytes, 0, bytes.length, "c"));
    }

    /**
     * Checks the cases where no member is found.
     */
    @Test
    void findMember_whenNotFoundOrIncomplete_returnsMinusOne() {
        final var bytes = DOCUMENT.getBytes(StandardCharsets.UTF_8);

        assertEquals(-1, JsonHeadScanner.findMember(bytes, 0, bytes.length, "z"));
        assertEquals(-1, JsonHeadScanner.findMember(bytes, 1, bytes.length, "a"));
        assertEquals(-1, JsonHeadScanner.findMember(bytes, bytes.length, bytes.length, "a"));
        assertEquals(-1, JsonHeadScanner.findMember("{}".getBytes(StandardCharsets.UTF_8), 0, 2, "a"));
        for (final var text : new String[]{"{\"a\"", "{\"a", "{\"a\":", "{\"a\":1", "{\"a\":[1", "{\"a\":1 \"b\":2",
                "{\"a\":1,", "{1:2}", "{\"a\" 1}"}) {
            final var incomplete = text.getBytes(StandardCharsets.UTF_8);

            assertEquals(-1, JsonHeadScanner.findMember(incomplete, 0, incomplete.length, "z"), text);
        }
    }

    /**
     * Checks that white space is skipped.
     */
    @Test
    void skipWhiteSpace_whenSpaces_returnsFirstOtherByte() {
        final var bytes = " \t\r\nx".getBytes(StandardCharsets.UTF_8);

        assertEquals(FOUR_WHITE_SPACES, JsonHeadScanner.skipWhiteSpace(bytes, 0, bytes.length));
        assertEquals(2, JsonHeadScanner.skipWhiteSpace(bytes, 2, 2));
    }

    /**
     * Checks that the method used by the detector handles invalid lengths.
     */
    @Test
    void isJsonHead_whenLengthIsShorterThanTheArray_ignoresTheRest() {
        final var bytes = (HEAD + "\"chunks\":[]}").getBytes(StandardCharsets.UTF_8);

        assertTrue(JsonHeadScanner.isJsonHead(bytes, bytes.length));
        assertFalse(JsonHeadScanner.isJsonHead(bytes, 2));
        assertFalse(JsonHeadScanner.isJsonHead(bytes, 0));
        assertFalse(JsonHeadScanner.isJsonHead(bytes, HEAD.indexOf("irurueta") + 2));
        assertFalse(JsonHeadScanner.isJsonHead(new byte[]{(byte) 0xEF, (byte) 0xBB, (byte) 0xBF},
                JsonHeadScanner.BOM_LENGTH));
    }

    /**
     * Checks that heads that end before a decision can be taken are not recognised.
     *
     * @param head text of the head.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"a\":[1,2", "{\"a\":{\"b\":[", "{\"a\":1", "{\"a\"", "{\"a\":", "{\"a\":1,", "{\"a\":\"x",
            "{\"textures\":[]", "{\"textures\":[],", "{\"textures\":[", "{\"textures\":[{", "{\"textures\":[{\"i",
            "{\"textures\":[] ,\"chu", "{\"textures\":", "{"
    })
    void isJsonHead_whenTruncated_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.UTF_8);

        assertFalse(JsonHeadScanner.isJsonHead(bytes, bytes.length));
    }

    /**
     * Checks that a byte order mark that is not complete is not skipped.
     */
    @Test
    void isJsonHead_whenByteOrderMarkIsIncomplete_returnsFalse() {
        final var bytes = new byte[]{(byte) 0xEF, (byte) 0xBB, '{'};

        assertFalse(JsonHeadScanner.isJsonHead(bytes, bytes.length));
    }
}
