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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link OFFFormat}.
 */
class OFFFormatTest {

    /**
     * Text with white space and a comment before its content.
     */
    private static final String BLANK_AND_CONTENT = " \n# comment\r\n OFF";

    /**
     * Checks that the keywords of the format are detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"OFF\n", "COFF\n", "NOFF\n", "CNOFF\n", "STOFF\n", "STCNOFF\n", "OFF490 518 0\n",
            "OFF", "OFF # comment\n", "  \n# comment\n\nOFF\n1 2 3\n", "4OFF\n", "nOFF\n", "OFF BINARY\n"})
    void isOffHead_whenKeyword_returnsTrue(final String head) {
        final var bytes = head.getBytes(StandardCharsets.US_ASCII);

        assertTrue(OFFFormat.isOffHead(bytes, bytes.length));
    }

    /**
     * Checks that other heads are not detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "# only a comment", "   \n", "OFFSET\n", "v 0 0 0\n", "3 1 0\n", "PLY\nOFF\n", "OF",
            "COF", "STC"})
    void isOffHead_whenNotKeyword_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.US_ASCII);

        assertFalse(OFFFormat.isOffHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isOffHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = "OFF\n".getBytes(StandardCharsets.US_ASCII);

        assertFalse(OFFFormat.isOffHead(bytes, 2));
        assertFalse(OFFFormat.isOffHead(bytes, 0));
    }

    /**
     * Checks that white space and comments are skipped, and that nothing is found when there is no content.
     */
    @Test
    void skipBlank_whenBlankAndComments_returnsStartOfContent() {
        final var bytes = BLANK_AND_CONTENT.getBytes(StandardCharsets.US_ASCII);

        assertEquals(BLANK_AND_CONTENT.indexOf("OFF"), OFFFormat.skipBlank(bytes, bytes.length, 0));
        assertEquals(-1, OFFFormat.skipBlank(bytes, BLANK_AND_CONTENT.indexOf("OFF"), 0));
    }
}
