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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;


import static com.irurueta.geometry.io.internal.x3d.X3DEvents.events;
import static com.irurueta.geometry.io.internal.x3d.X3DEvents.xml;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link X3DXmlParser}.
 */
class X3DXmlParserTest {

    /**
     * Largest buffer that is tried to cut the text at every position.
     */
    private static final int MAX_BUFFER = 40;

    /**
     * Length of a string that is longer than the maximum.
     */
    private static final int LONG_STRING = X3DXmlParser.MAX_STRING_LENGTH + 100;

    /**
     * Size of the buffers of the parsers that are not cut.
     */
    private static final int BUFFER = X3DCharReader.DEFAULT_BUFFER_SIZE;

    /**
     * Size of a small buffer.
     */
    private static final int SMALL_BUFFER = 3;

    /**
     * Index of the event with the whole text of a name.
     */
    private static final int NAME_EVENT = 5;

    /**
     * Index of the event with the quoted text of a type.
     */
    private static final int QUOTED_EVENT = 8;

    /**
     * Checks the events of a shape, with the attributes before and after its children, comments and CDATA.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenShape_givesEvents() throws IOException, GeometryDataException {
        final var text = "<?xml version='1.0'?><!-- c --><X3D><head><meta name='a'/></head><Scene><![CDATA[x]]>"
                + "<Shape DEF='A'><IndexedFaceSet coordIndex='0, 1 2 -1' solid='true' DEF='B'>"
                + "<Coordinate point='1e0 2 3'/></IndexedFaceSet></Shape></Scene></X3D>";
        assertEquals(events("beginNode(Shape)", "nodeName(A)", "beginNode(IndexedFaceSet)", "beginField(coordIndex)",
                "number(0.0)", "number(1.0)", "number(2.0)", "number(-1.0)", "endField", "beginField(solid)",
                "bool(true)", "endField", "nodeName(B)", "beginNode(Coordinate)", "beginField(point)", "number(1.0)",
                "number(2.0)", "number(3.0)", "endField", "endNode", "endNode", "endNode", "endDocument"),
                xml(text, BUFFER));
    }

    /**
     * Checks that the events do not depend on where the buffer of the stream ends.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenBufferIsCutAtEveryPosition_givesTheSameEvents() throws IOException, GeometryDataException {
        final var text = X3DEvents.read("x3d/authored-cube.x3d");
        final var expected = xml(text, BUFFER);
        for (var size = 1; size <= MAX_BUFFER; size++) {
            assertEquals(expected, xml(text, size), "buffer " + size);
        }
        assertTrue(expected.contains("useNode(CubeShape)"));
    }

    /**
     * Checks that the DOCTYPE of the samples is skipped and the attributes with quotes are read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenSampleWithDoctype_skipsTheDoctype() throws IOException, GeometryDataException {
        final var log = xml(X3DEvents.read("x3d/assimp-IndexedLineSet.x3d"), 1);
        assertTrue(log.contains("beginNode(IndexedLineSet)"));
        assertTrue(log.contains("string(EXAMINE)"));
        assertFalse(log.contains("beginNode(head)"));
    }

    /**
     * Checks that an internal subset of the DOCTYPE, with quotes, comments and a declaration of an entity, is skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenDoctypeHasInternalSubset_skipsIt() throws IOException, GeometryDataException {
        final var text = "<!DOCTYPE X3D [ <!-- it's > a comment --> <!ENTITY e \"a>b\"> <!ELEMENT x (#PCDATA)> ]>"
                + document("<Group/>");
        assertEquals(events("beginNode(Group)", "endNode", "endDocument"), xml(text, 2));
    }

    /**
     * Checks that the predefined entities and the character references are decoded.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenPredefinedEntities_decodesThem() throws IOException, GeometryDataException {
        final var text = document("<ImageTexture url='a&amp;b&lt;&gt;&quot;&apos;&#65;&#x42;&#x1F600;.png'/>");
        assertEquals(events("beginNode(ImageTexture)", "beginField(url)", "string(a&b<>\"'AB\uD83D\uDE00.png)",
                "endField", "endNode", "endDocument"), xml(text, SMALL_BUFFER));
    }

    /**
     * Checks that entities that are not predefined and malformed references are rejected.
     */
    @Test
    void parse_whenOtherEntities_throwsGeometryDataException() {
        final var texts = List.of("<Group name='&e;'/>", "<Group name='&#xZZ;'/>", "<Group name='&#0;'/>",
                "<Group name='&#1114112;'/>", "<Group name='&aaaaaaaaaaaaaaaaaaaaaaa;'/>", "<Group name='&#;'/>");
        for (final var text : texts) {
            assertThrows(GeometryDataException.class, () -> xml(document(text), BUFFER), text);
        }
    }

    /**
     * Checks strings that are quoted, with escapes, and whole text of the attributes that are strings.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenStringsAreQuotedOrWhole_givesStrings() throws IOException, GeometryDataException {
        final var text = document("<ImageTexture url='\"a b.png\", \"c\\\"d\" \"e\\\\f\" \"g\\nh\"' "
                + "description='  two words  '/><Group info='' name='x'/>");
        assertEquals(events("beginNode(ImageTexture)", "beginField(url)", "string(a b.png)", "string(c\"d)",
                "string(e\\f)", "string(g\\nh)", "endField", "beginField(description)", "string(two words)",
                "endField", "endNode", "beginNode(Group)", "beginField(info)", "endField", "beginField(name)",
                "string(x)", "endField", "endNode", "endDocument"), xml(text, 2));
    }

    /**
     * Checks that a string longer than the maximum is truncated.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenStringIsTooLong_truncatesIt() throws IOException, GeometryDataException {
        final var text = document("<Group info=\"" + "a".repeat(LONG_STRING) + "\" name='" + "b".repeat(LONG_STRING)
                + "' type='\"" + "c".repeat(LONG_STRING) + "\"'/>");
        final var log = xml(text, BUFFER);
        assertEquals("string(" + "b".repeat(X3DXmlParser.MAX_STRING_LENGTH) + ")", log.get(NAME_EVENT));
        assertEquals("string(" + "c".repeat(X3DXmlParser.MAX_STRING_LENGTH) + ")", log.get(QUOTED_EVENT));
    }

    /**
     * Checks that words that are not numbers are strings and that invalid numbers are strings too.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenTokensAreWords_givesStrings() throws IOException, GeometryDataException {
        final var text = document("<Group a='FOO FALSE 1x -' b=\"TRUE\"/>");
        assertEquals(events("beginNode(Group)", "beginField(a)", "string(FOO)", "bool(false)", "string(1x)",
                "string(-)", "endField", "beginField(b)", "bool(true)", "endField", "endNode", "endDocument"),
                xml(text, BUFFER));
    }

    /**
     * Checks that the elements that are not nodes, the attributes that are not fields and the children of a
     * {@code USE} give no events.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenSkippedElements_givesNoEvents() throws IOException, GeometryDataException {
        final var text = document("<ProtoDeclare name='P'><ProtoInterface><field name='f'/></ProtoInterface>"
                + "<ProtoBody><Shape/></ProtoBody></ProtoDeclare><ExternProtoDeclare name='E'/>"
                + "<Group containerField='children' class='c' xsi:schemaLocation='x' xmlns:xsi='y'>"
                + "<ROUTE fromNode='a' toNode='b'/><Shape USE='a'><Group/></Shape><Script><field name='x'/>"
                + "</Script><ProtoInstance name='P'><fieldValue name='f' value='1'/></ProtoInstance></Group>");
        assertEquals(events("beginNode(Group)", "useNode(a)", "beginNode(Script)", "endNode",
                "beginNode(ProtoInstance)", "beginField(name)", "string(P)", "endField", "endNode", "endNode",
                "endDocument"), xml(text, BUFFER));
    }

    /**
     * Checks that a namespace prefix of the elements is ignored and end tags can have spaces.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenPrefixesAndSpaces_readsTheNodes() throws IOException, GeometryDataException {
        final var text = "<x:X3D><x:Scene ><x:Group  DEF = 'a' ></x:Group ></x:Scene></x:X3D>";
        assertEquals(events("beginNode(Group)", "nodeName(a)", "endNode", "endDocument"), xml(text, BUFFER));
    }

    /**
     * Checks that malformed documents are rejected.
     */
    @Test
    void parse_whenMalformed_throwsGeometryDataException() {
        final var texts = List.of("<Scene/>", "<X3D/><X3D/>", "<X3D><Scene></X3D>", "<X3D><Scene>", "", "<X3D",
                "<X3D><Group a/></X3D>", "<X3D><Group a=b/></X3D>", "<X3D><Group a='1/></X3D>",
                "<X3D><Group / ></X3D>", "</X3D>", "<X3D><Shape coordIndex='1' USE='a'/></X3D>",
                "<X3D><" + "a".repeat(X3DXmlParser.MAX_NAME_LENGTH + 1),
                "<X3D><Group a='" + "1".repeat(X3DXmlParser.MAX_NAME_LENGTH + 1) + "'/></X3D>", "<X3D><!-- x",
                "<X3D><!DOCTYPE", "<X3D><?x", "<X3D><Group a='&amp", "<X3D><Group a=");
        for (final var text : texts) {
            assertThrows(GeometryDataException.class, () -> xml(text, BUFFER), text);
        }
    }

    /**
     * Checks that elements nested too deep are rejected.
     */
    @Test
    void parse_whenNestedTooDeep_throwsGeometryDataException() {
        final var text = "<X3D>" + "<Group>".repeat(X3DXmlParser.MAX_DEPTH + 1);
        assertThrows(GeometryDataException.class, () -> xml(text, BUFFER));
    }

    /**
     * Checks that the handler can reject an event.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the handler cannot be stubbed.
     */
    @Test
    void parse_whenHandlerFails_propagatesTheException() throws IOException, GeometryDataException {
        final var handler = mock(X3DHandler.class);
        doThrow(new GeometryDataException("rejected")).when(handler).endDocument();
        final var stream = new ByteArrayInputStream(document("").getBytes(StandardCharsets.UTF_8));
        final var parser = new X3DXmlParser(stream, handler);
        assertThrows(GeometryDataException.class, parser::parse);
    }

    /**
     * Checks that the size of the buffer must be positive.
     */
    @Test
    void constructor_whenBufferIsEmpty_throwsIllegalArgumentException() {
        final var stream = new ByteArrayInputStream(new byte[0]);
        final var handler = X3DEvents.recorder(new ArrayList<>());
        assertThrows(IllegalArgumentException.class, () -> new X3DXmlParser(stream, handler, 0));
    }

    /**
     * Wraps scene nodes in a document.
     *
     * @param scene nodes.
     * @return document.
     */
    private static String document(final String scene) {
        return "<X3D profile='Interchange'><Scene>" + scene + "</Scene></X3D>";
    }
}
