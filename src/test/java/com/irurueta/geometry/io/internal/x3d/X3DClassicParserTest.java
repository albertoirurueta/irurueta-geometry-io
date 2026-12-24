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


import static com.irurueta.geometry.io.internal.x3d.X3DEvents.classic;
import static com.irurueta.geometry.io.internal.x3d.X3DEvents.events;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

/**
 * Tests for {@link X3DClassicParser}.
 */
class X3DClassicParserTest {

    /**
     * Largest buffer that is tried to cut the text at every position.
     */
    private static final int MAX_BUFFER = 40;

    /**
     * Size of a small buffer.
     */
    private static final int SMALL_BUFFER = 3;

    /**
     * Number of nested nodes that is too many.
     */
    private static final int TOO_DEEP = X3DClassicParser.MAX_DEPTH + 1;

    /**
     * Length of a string that is longer than the maximum.
     */
    private static final int LONG_STRING = X3DClassicParser.MAX_STRING_LENGTH + 100;

    /**
     * Text with a shape, whose events are expected in several tests.
     */
    private static final String SHAPE = "#VRML V2.0 utf8\n# comment\nDEF A Shape { geometry IndexedFaceSet "
            + "{ coordIndex [ 0, 1, 2, -1 ] solid TRUE } }";

    /**
     * Events of {@link #SHAPE}.
     */
    private static final List<String> SHAPE_EVENTS = events("beginNode(Shape)", "nodeName(A)", "beginField(geometry)",
            "beginNode(IndexedFaceSet)", "beginField(coordIndex)", "number(0.0)", "number(1.0)", "number(2.0)",
            "number(-1.0)", "endField", "beginField(solid)", "bool(true)", "endField", "endNode", "endField",
            "endNode", "endDocument");

    /**
     * Checks that nodes, fields, numbers, booleans, comments and commas give the expected events.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenShape_givesEvents() throws IOException, GeometryDataException {
        assertEquals(SHAPE_EVENTS, classic(SHAPE, X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks that the events do not depend on where the buffer of the stream ends.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenBufferIsCutAtEveryPosition_givesTheSameEvents() throws IOException, GeometryDataException {
        final var text = X3DEvents.read("x3d/authored-cube.wrl");
        final var expected = classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE);
        for (var size = 1; size <= MAX_BUFFER; size++) {
            assertEquals(expected, classic(text, size), "buffer " + size);
        }
        assertTrue(expected.contains("useNode(CubeShape)"));
    }

    /**
     * Checks that a byte order mark at the start of the file is skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenByteOrderMark_skipsIt() throws IOException, GeometryDataException {
        assertEquals(events("beginNode(Group)", "endNode", "endDocument"), classic("\uFEFFGroup { }", 1));
    }

    /**
     * Checks strings, with their escapes.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenStringsHaveEscapes_unescapesQuotesAndBackslashes() throws IOException, GeometryDataException {
        final var text = "Group { url [ \"a b.png\" \"c\\\"d\" \"e\\\\f\" \"g\\nh\" ] }";
        assertEquals(events("beginNode(Group)", "beginField(url)", "string(a b.png)", "string(c\"d)",
                "string(e\\f)", "string(g\\nh)", "endField", "endNode", "endDocument"), classic(text, SMALL_BUFFER));
    }

    /**
     * Checks that a string longer than the maximum is truncated.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenStringIsTooLong_truncatesIt() throws IOException, GeometryDataException {
        final var text = "Group { info \"" + "a".repeat(LONG_STRING) + "\" }";
        final var log = classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE);
        assertEquals("string(" + "a".repeat(X3DClassicParser.MAX_STRING_LENGTH) + ")", log.get(2));
    }

    /**
     * Checks hexadecimal, signed and exponent numbers and the words that are not numbers.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenNumbersAndWords_givesNumbersAndStrings() throws IOException, GeometryDataException {
        final var text = "Group { x 0x1F -0x10 +.5e1 y FOO z FALSE w NULL }";
        assertEquals(events("beginNode(Group)", "beginField(x)", "number(31.0)", "number(-16.0)", "number(5.0)",
                "endField", "beginField(y)", "string(FOO)", "endField", "beginField(z)", "bool(false)", "endField",
                "beginField(w)", "endField", "endNode", "endDocument"),
                classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks that {@code DEF}, {@code USE} and nodes inside fields are reported.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenDefAndUseInsideFields_givesNodeEvents() throws IOException, GeometryDataException {
        final var text = "Group { children [ DEF a Shape { } USE a ] other DEF b Group { } }\nUSE a";
        assertEquals(events("beginNode(Group)", "beginField(children)", "beginNode(Shape)", "nodeName(a)", "endNode",
                "useNode(a)", "endField", "beginField(other)", "beginNode(Group)", "nodeName(b)", "endNode",
                "endField", "endNode", "useNode(a)", "endDocument"),
                classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks that the statements that do not describe the scene are skipped.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenStatementsOfTheHeader_skipsThem() throws IOException, GeometryDataException {
        final var text = "#X3D V3.3 utf8\nPROFILE Immersive COMPONENT Core:2 META \"a\" \"b\" UNIT length mm 0.001\n"
                + "PROTO P [ field SFFloat f 1 exposedField MFNode c [ ] ] { Shape { geometry Box { } } }\n"
                + "EXTERNPROTO E [ ] \"http://x\" EXTERNPROTO F [ ] [ \"a\" \"b\" ]\n"
                + "Group { } ROUTE a.b TO c.d IMPORT x.y AS z IMPORT p.q EXPORT w EXPORT v AS u";
        assertEquals(events("beginNode(Group)", "endNode", "endDocument"),
                classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks the declarations of a script and the fields assigned with {@code IS}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenScriptDeclaresFields_givesOnlyTheInitialValues() throws IOException, GeometryDataException {
        final var text = "Script { url \"x\" field SFFloat f 1.5 eventIn SFBool b exposedField SFInt32 g IS h "
                + "eventOut SFBool o inputOnly SFBool i outputOnly SFBool u initializeOnly SFBool v TRUE "
                + "inputOutput SFBool w FALSE size IS q }";
        assertEquals(events("beginNode(Script)", "beginField(url)", "string(x)", "endField", "beginField(f)",
                "number(1.5)", "endField", "beginField(v)", "bool(true)", "endField", "beginField(w)",
                "bool(false)", "endField", "endNode", "endDocument"),
                classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks that VRML 1.0 is rejected.
     */
    @Test
    void parse_whenVrml1_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> classic("#VRML V1.0 ascii\nSeparator { }", 1));
    }

    /**
     * Checks that a comment that is not the first line is not taken for a VRML 1.0 header.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenLaterCommentMentionsVrml1_isAComment() throws IOException, GeometryDataException {
        assertEquals(events("endDocument"), classic("\n#VRML V1.0 ascii", X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks that malformed text is a {@link GeometryDataException}.
     */
    @Test
    void parse_whenMalformed_throwsGeometryDataException() {
        final var malformed = List.of("Group { x \"abc", "Group [ ]", "Group", "Group { x 1.2.3 }", "Group { x",
                "\"text\"", "Group { ] }", "DEF", "PROTO P [ ", "PROTO P [ ] { ", "EXTERNPROTO E [ ] 3",
                "Group { x ] }", "Group { x " + "a".repeat(X3DClassicParser.MAX_WORD_LENGTH + 1) + " }",
                "Group { x - }", "}");
        for (final var text : malformed) {
            assertThrows(GeometryDataException.class, () -> classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE), text);
        }
    }

    /**
     * Checks that nodes nested too deep are rejected.
     */
    @Test
    void parse_whenNestedTooDeep_throwsGeometryDataException() {
        final var text = "Group { c ".repeat(X3DClassicParser.MAX_DEPTH + TOO_DEEP) + "}".repeat(TOO_DEEP);
        assertThrows(GeometryDataException.class, () -> classic(text, X3DCharReader.DEFAULT_BUFFER_SIZE));
    }

    /**
     * Checks that the handler can reject an event.
     */
    @Test
    void parse_whenHandlerFails_propagatesTheException() throws IOException, GeometryDataException {
        final var handler = mock(X3DHandler.class);
        final var stream = new ByteArrayInputStream("Group { }".getBytes(StandardCharsets.UTF_8));
        doThrow(new GeometryDataException("rejected")).when(handler).endDocument();
        final var parser = new X3DClassicParser(stream, handler);
        assertThrows(GeometryDataException.class, parser::parse);
    }

    /**
     * Checks that the size of the buffer must be positive.
     */
    @Test
    void constructor_whenBufferIsEmpty_throwsIllegalArgumentException() {
        final var stream = new ByteArrayInputStream(new byte[0]);
        final var handler = X3DEvents.recorder(new ArrayList<>());
        assertThrows(IllegalArgumentException.class,
                () -> new X3DClassicParser(stream, handler, 0));
    }
}
