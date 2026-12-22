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
package com.irurueta.geometry.io.internal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for {@link XmlHeads}.
 */
class XmlHeadsTest {

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_0 = 0xef;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_1 = 0xbb;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_2 = 0xbf;

    /**
     * Length of the UTF-8 byte order mark.
     */
    private static final int UTF8_BOM_LENGTH = 3;

    /**
     * Byte 0xfe of the UTF-16 byte order marks.
     */
    private static final int BOM_FE = 0xfe;

    /**
     * Byte 0xff of the UTF-16 byte order marks.
     */
    private static final int BOM_FF = 0xff;

    /**
     * Document with declaration, comment and DOCTYPE before the root.
     */
    private static final String FULL = "<?xml version=\"1.0\"?>\n<!-- a <fake> -->\n"
            + "<!DOCTYPE X3D PUBLIC \"-//Web3D//DTD X3D 3.3//EN\" \"http://www.web3d.org/x3d-3.3.dtd\" "
            + "[ <!ENTITY a \"<b>\"> <!-- > --> ]>\n<X3D version=\"3.3\">";

    /**
     * Checks that declaration, comments and DOCTYPE are skipped.
     */
    @Test
    void rootName_whenDeclarationCommentAndDoctype_returnsRoot() {
        assertEquals("X3D", XmlHeads.rootName(FULL.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a namespace prefix is removed.
     */
    @Test
    void rootName_whenPrefixedRoot_returnsLocalName() {
        assertEquals("COLLADA", XmlHeads.rootName("<c:COLLADA xmlns:c=\"u\">".getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that an empty element root is found.
     */
    @Test
    void rootName_whenEmptyElementRoot_returnsRoot() {
        assertEquals("VTKFile", XmlHeads.rootName("<VTKFile/>".getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a UTF-8 byte order mark is skipped.
     */
    @Test
    void rootName_whenUtf8Bom_returnsRoot() {
        final var body = FULL.getBytes(StandardCharsets.UTF_8);
        final var bytes = new byte[body.length + UTF8_BOM_LENGTH];
        bytes[0] = (byte) UTF8_BOM_0;
        bytes[1] = (byte) UTF8_BOM_1;
        bytes[2] = (byte) UTF8_BOM_2;
        System.arraycopy(body, 0, bytes, UTF8_BOM_LENGTH, body.length);
        assertEquals("X3D", XmlHeads.rootName(bytes));
    }

    /**
     * Checks UTF-16 big endian with a byte order mark.
     */
    @Test
    void rootName_whenUtf16BigEndianBom_returnsRoot() {
        final var body = FULL.getBytes(StandardCharsets.UTF_16BE);
        final var bytes = new byte[body.length + 2];
        bytes[0] = (byte) BOM_FE;
        bytes[1] = (byte) BOM_FF;
        System.arraycopy(body, 0, bytes, 2, body.length);
        assertEquals("X3D", XmlHeads.rootName(bytes));
    }

    /**
     * Checks UTF-16 little endian with a byte order mark.
     */
    @Test
    void rootName_whenUtf16LittleEndianBom_returnsRoot() {
        final var body = FULL.getBytes(StandardCharsets.UTF_16LE);
        final var bytes = new byte[body.length + 2];
        bytes[0] = (byte) BOM_FF;
        bytes[1] = (byte) BOM_FE;
        System.arraycopy(body, 0, bytes, 2, body.length);
        assertEquals("X3D", XmlHeads.rootName(bytes));
    }

    /**
     * Checks UTF-16 without a byte order mark, in both byte orders.
     */
    @Test
    void rootName_whenUtf16WithoutBom_returnsRoot() {
        assertEquals("X3D", XmlHeads.rootName(FULL.getBytes(StandardCharsets.UTF_16BE)));
        assertEquals("X3D", XmlHeads.rootName(FULL.getBytes(StandardCharsets.UTF_16LE)));
    }

    /**
     * Checks that text that is not XML gives null.
     *
     * @param text content.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "solid cube", "ply\nformat ascii 1.0", "#VRML V2.0 utf8", "  ", "<", "<1abc>", "< a>",
            "{\"a\":1}"})
    void rootName_whenNotXml_returnsNull(final String text) {
        assertNull(XmlHeads.rootName(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a head that ends before the root name is complete gives null.
     *
     * @param text truncated content.
     */
    @ParameterizedTest
    @ValueSource(strings = {"<?xml version=\"1.0\"", "<!-- never closed", "<!DOCTYPE a [ <!-- x ", "<!DOCTYPE a \"x>",
            "<!DOCTYPE a [ <!ENTITY b \"c\">", "<?xml version=\"1.0\"?><root"})
    void rootName_whenHeadTooShort_returnsNull(final String text) {
        assertNull(XmlHeads.rootName(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a null head gives null.
     */
    @Test
    void rootName_whenNull_returnsNull() {
        assertNull(XmlHeads.rootName(null));
    }
}
