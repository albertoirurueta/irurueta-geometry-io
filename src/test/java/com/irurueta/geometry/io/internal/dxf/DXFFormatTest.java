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
package com.irurueta.geometry.io.internal.dxf;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link DXFFormat}.
 */
class DXFFormatTest {

    /**
     * Checks that the heads of DXF files are detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0\nSECTION\n2\nHEADER\n", "  0\r\nSECTION\r\n", "999\ncomment\n0\nSECTION\n",
            "999\nc1\n 999\nc2\n0\nSECTION", "0\nSECTION", "AutoCAD Binary DXF\r\n\u001a\0\u0000"})
    void isDxfHead_whenDxf_returnsTrue(final String head) {
        final var bytes = head.getBytes(StandardCharsets.ISO_8859_1);

        assertTrue(DXFFormat.isDxfHead(bytes, bytes.length));
    }

    /**
     * Checks that other heads are not detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "0\n", "0", "SECTION\n", "0\nENDSEC\n", "999\ncomment\n", "999\n0\nENDSEC\n",
            "OFF\n3 1 0\n", "AutoCAD Binary DX", "AutoCAD Binary DXG\r\n\u001a\0", "2\nSECTION\n"})
    void isDxfHead_whenNotDxf_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.ISO_8859_1);

        assertFalse(DXFFormat.isDxfHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isDxfHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = "0\nSECTION\n".getBytes(StandardCharsets.US_ASCII);

        assertFalse(DXFFormat.isDxfHead(bytes, 2));
        assertFalse(DXFFormat.isDxfHead(bytes, 0));
    }
}
