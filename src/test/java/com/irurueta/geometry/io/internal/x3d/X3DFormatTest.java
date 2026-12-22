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
package com.irurueta.geometry.io.internal.x3d;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link X3DFormat}.
 */
class X3DFormatTest {

    /**
     * Checks the classic encoding of VRML 2.0.
     */
    @Test
    void kindOf_whenVrml2_returnsClassic() {
        final var bytes = "#VRML V2.0 utf8\n".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.CLASSIC, X3DFormat.kindOf(bytes, "scene"));
    }

    /**
     * Checks the classic encoding of X3D.
     */
    @Test
    void kindOf_whenClassicX3D_returnsClassic() {
        final var bytes = "#X3D V3.3 utf8\n".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.CLASSIC, X3DFormat.kindOf(bytes, "scene"));
    }

    /**
     * Checks that a UTF-8 byte order mark is skipped.
     */
    @Test
    void kindOf_whenByteOrderMark_skipsIt() {
        final var bytes = "\u00ef\u00bb\u00bf#VRML V2.0 utf8\n".getBytes(StandardCharsets.ISO_8859_1);

        assertEquals(X3DFormat.Encoding.CLASSIC, X3DFormat.kindOf(bytes, "scene.wrl"));
    }

    /**
     * Checks that VRML 1.0 is recognised.
     */
    @Test
    void kindOf_whenVrml1_returnsVrml1() {
        final var bytes = "#VRML V1.0 ascii\n".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.VRML_1, X3DFormat.kindOf(bytes, "scene"));
    }

    /**
     * Checks the XML encoding.
     */
    @Test
    void kindOf_whenXmlRoot_returnsXml() {
        final var bytes = "<?xml version=\"1.0\"?>\n<X3D>".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.XML, X3DFormat.kindOf(bytes, "scene"));
    }

    /**
     * Checks that the binary encoding is recognised from its cookie.
     */
    @Test
    void kindOf_whenExiCookie_returnsBinary() {
        final var bytes = "$EXI".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.BINARY, X3DFormat.kindOf(bytes, "scene"));
    }

    /**
     * Checks that the binary encoding is recognised from the extension.
     */
    @Test
    void kindOf_whenBinaryExtension_returnsBinary() {
        final var bytes = "data".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.BINARY, X3DFormat.kindOf(bytes, "SCENE.X3DB"));
    }

    /**
     * Checks that other content is not recognised.
     */
    @Test
    void kindOf_whenOtherContent_returnsUnknown() {
        final var bytes = "solid name\n".getBytes(StandardCharsets.US_ASCII);

        assertEquals(X3DFormat.Encoding.UNKNOWN, X3DFormat.kindOf(bytes, "scene"));
    }

    /**
     * Checks that recognised files are detected, and only them.
     */
    @Test
    void isX3DHead_whenRecognisedOrNot_detectsOnlyX3D() {
        final var vrml = "#VRML V2.0 utf8\n".getBytes(StandardCharsets.US_ASCII);

        assertTrue(X3DFormat.isX3DHead(vrml, "scene.wrl"));
        assertFalse(X3DFormat.isX3DHead(new byte[0], "scene.wrl"));
    }
}
