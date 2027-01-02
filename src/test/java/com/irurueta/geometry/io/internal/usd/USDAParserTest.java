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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.USDUpAxis;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;


import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link USDAParser}.
 */
class USDAParserTest {

    /**
     * A number with decimals of a source text.
     */
    private static final double DECIMAL = 2.5;

    /**
     * Header of a layer.
     */
    private static final String HEADER = "#usda 1.0\n";

    /**
     * Text printed by {@code usdcat} for a small scene.
     */
    private static final String USDCAT_SCENE = """
            #usda 1.0
            (
                defaultPrim = "root"
                metersPerUnit = 1
                upAxis = "Z"
            )

            def Xform "root" (
                kind = "component"
            )
            {
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    uniform token subdivisionScheme = "none"
                }
            }
            """;

    /**
     * Number of values of the large array.
     */
    private static final int MILLION = 1000000;

    /**
     * Number of integers of the array of integers.
     */
    private static final int NINE_INTEGERS = 9;

    /**
     * Number of prims that must be ended.
     */
    private static final int THREE_PRIMS = 3;

    /**
     * Number used in the tests of numbers.
     */
    private static final double TWO_AND_HALF = 2.5;

    /**
     * Number used in the tests of numbers.
     */
    private static final double ONE_AND_HALF = 1.5;

    /**
     * Tiny float, converted through its text representation.
     */
    private static final float TINY_FLOAT = 1e-7f;

    /**
     * Size of a buffer smaller than most tokens.
     */
    private static final int TINY_BUFFER = 5;

    /**
     * Number of points of a tuple.
     */
    private static final int TUPLE = 3;

    /**
     * Value of a coordinate written by the writer in the test of round trip.
     */
    private static final float COORDINATE = 0.1f;

    /**
     * Time of the second sample.
     */
    private static final double SECOND_TIME = 2.5;

    /**
     * Time of the third sample.
     */
    private static final double THIRD_TIME = 10.0;

    /**
     * Value of the second sample.
     */
    private static final double SECOND_VALUE = -1.5;

    /**
     * Number of integer values of the samples of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Float that is not exact as a double.
     */
    private static final float TENTH = 0.1f;

    /**
     * Double of the shortest decimal form of that float.
     */
    private static final double DECIMAL_TENTH = 0.1;

    /**
     * Checks parseSource: gives the value of a source text.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parseSource_whenAValue_givesIt() throws Exception {
        assertEquals(List.of(1L, List.of(DECIMAL, "s")), USDAParser.parseSource("[1, (2.5, \"s\")]"));
    }

    /**
     * Checks parseSource: fails when there is something after the value.
     */
    @Test
    void parseSource_whenTextAfterTheValue_throws() {
        assertThrows(GeometryDataException.class, () -> USDAParser.parseSource("1 2"));
    }

    /**
     * Checks the text printed by {@code usdcat}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenUsdcatScene_callsHandlerInOrder() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var counts = mock(USDAParser.ArraySink.class);
        final var indices = mock(USDAParser.ArraySink.class);
        final var points = mock(USDAParser.ArraySink.class);
        when(handler.arrayAttribute("int[]", "faceVertexCounts", false)).thenReturn(counts);
        when(handler.arrayAttribute("int[]", "faceVertexIndices", false)).thenReturn(indices);
        when(handler.arrayAttribute("point3f[]", "points", false)).thenReturn(points);

        parse(USDCAT_SCENE, handler);

        final var order = inOrder(handler, counts, indices, points);
        order.verify(handler).layerMetadata("defaultPrim", "root");
        order.verify(handler).layerMetadata("metersPerUnit", 1L);
        order.verify(handler).layerMetadata("upAxis", "Z");
        order.verify(handler).beginPrim("def", "Xform", "root", Map.of("kind", "component"));
        order.verify(handler).beginPrim("def", "Mesh", "m", Map.of());
        order.verify(counts).integer(TUPLE);
        order.verify(counts).end(Map.of());
        order.verify(indices).integer(0);
        order.verify(indices).integer(1);
        order.verify(indices).integer(2);
        order.verify(indices).end(Map.of());
        order.verify(points, times(NINE_INTEGERS)).integer(anyLong());
        order.verify(points).end(Map.of());
        order.verify(handler).attribute("token", "subdivisionScheme", true, "none", Map.of());
        order.verify(handler, times(2)).endPrim();
        verifyNoMoreInteractions(counts, indices, points);
    }

    /**
     * Checks that every kind of line ending gives the same events.
     *
     * @param ending line ending.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @ParameterizedTest
    @ValueSource(strings = {"\n", "\r\n", "\r"})
    void parse_whenLineEnding_givesSameEvents(final String ending) throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);

        parse(USDCAT_SCENE.replace("\n", ending), handler);

        verify(handler).beginPrim("def", "Mesh", "m", Map.of());
        verify(handler).attribute("token", "subdivisionScheme", true, "none", Map.of());
    }

    /**
     * Checks that a buffer that ends inside tokens does not change the events.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenTinyBuffer_givesSameEvents() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var points = mock(USDAParser.ArraySink.class);
        when(handler.arrayAttribute("point3f[]", "points", false)).thenReturn(points);

        new USDAParser(stream(USDCAT_SCENE), handler, TINY_BUFFER).parse();

        verify(points, times(NINE_INTEGERS)).integer(anyLong());
        verify(handler).layerMetadata("upAxis", "Z");
        verify(handler).beginPrim("def", "Mesh", "m", Map.of());
    }

    /**
     * Checks a layer written by {@link USDALayerWriter}.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenLayerOfTheWriter_readsWhatWasWritten() throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        try (var writer = new USDALayerWriter(out)) {
            writer.begin("Root", 1.0, USDUpAxis.Y);
            writer.beginPrim("Xform", "Root", new USDLayerWriter.PrimOptions("component", null, List.of()));
            writer.beginPrim("Mesh", "m1",
                    new USDLayerWriter.PrimOptions(null, "m\"1 ñ", List.of("MaterialBindingAPI")));
            writer.floatArray("point3f[]", "points", TUPLE,
                    new float[]{COORDINATE, 0, -1, 2.5f, 1e-7f, Float.MAX_VALUE}, TUPLE * 2, "vertex");
            writer.intArray("faceVertexIndices", new int[]{0, 1, 2}, TUPLE);
            writer.attribute("asset", "inputs:file", false, "./textures/a b.png");
            writer.endPrim();
            writer.endPrim();
            writer.end();
        }
        final var handler = mock(USDAParser.Handler.class);
        final var points = mock(USDAParser.ArraySink.class);
        when(handler.arrayAttribute("point3f[]", "points", false)).thenReturn(points);

        parse(out.toString(StandardCharsets.UTF_8), handler);

        verify(handler).layerMetadata("defaultPrim", "Root");
        verify(handler).beginPrim("def", "Xform", "Root", Map.of("kind", "component"));
        verify(handler).beginPrim("def", "Mesh", "m1", Map.of("displayName", "m\"1 ñ",
                "apiSchemas", List.of("MaterialBindingAPI")));
        verify(points).number(Double.parseDouble(Float.toString(COORDINATE)));
        verify(points).integer(0);
        verify(points).number(TWO_AND_HALF);
        verify(points).number(Double.parseDouble(Float.toString(TINY_FLOAT)));
        verify(points).number(Double.parseDouble(Float.toString(Float.MAX_VALUE)));
        verify(points).end(Map.of("interpolation", "vertex"));
        verify(handler).attribute("asset", "inputs:file", false, new USDAParser.AssetPath("./textures/a b.png"),
                Map.of());
    }

    /**
     * Checks connections, relationships, schemas with list operations, matrices, and attributes without value.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenMaterialsAndRelationships_callsHandler() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);

        parse(HEADER + """
                def Xform "root" (kind = "component")
                {
                    def Mesh "m" (prepend apiSchemas = ["MaterialBindingAPI"])
                    {
                        rel material:binding = </root/mat>
                        rel other = [</a>, </b>]
                        rel empty
                        rel none = None
                        matrix4d xformOp:transform = ((1,0,0,0),(0,1,0,0),(0,0,1,0),(1,2,3,1))
                        uniform token[] xformOpOrder = ["xformOp:transform"]
                    }
                    def Material "mat"
                    {
                        token outputs:surface.connect = </root/mat/s.outputs:surface>
                        color3f inputs:c.connect = [</a.o>, </b.o>]
                        float inputs:roughness = 1 (doc = "x")
                        token outputs:surface (customData = {string a = "b"; dictionary d = {int n = 2}})
                        asset inputs:file = @./t.png@
                        float3 outputs:result
                        custom string note = None
                    }
                }
                """, handler);

        verify(handler).beginPrim("def", "Mesh", "m", Map.of("apiSchemas", List.of("MaterialBindingAPI")));
        verify(handler).relationship("material:binding", List.of("/root/mat"));
        verify(handler).relationship("other", List.of("/a", "/b"));
        verify(handler).relationship("empty", List.of());
        verify(handler).relationship("none", List.of());
        verify(handler).attribute(eq("matrix4d"), eq("xformOp:transform"), eq(false), any(), eq(Map.of()));
        verify(handler).attribute("token[]", "xformOpOrder", true, List.of("xformOp:transform"), Map.of());
        verify(handler).connection("outputs:surface", "/root/mat/s.outputs:surface");
        verify(handler).connection("inputs:c", "/a.o");
        verify(handler).connection("inputs:c", "/b.o");
        verify(handler).attribute("float", "inputs:roughness", false, 1L, Map.of("doc", "x"));
        verify(handler).attribute("token", "outputs:surface", false, null,
                Map.of("customData", Map.of("a", "b", "d", Map.of("n", 2L))));
        verify(handler).attribute("asset", "inputs:file", false, new USDAParser.AssetPath("./t.png"), Map.of());
        verify(handler).attribute("float3", "outputs:result", false, null, Map.of());
        verify(handler).attribute("string", "note", false, null, Map.of());
    }

    /**
     * Checks that the matrix of a transform is given as nested lists.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenMatrix_givesNestedLists() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);

        parse(HEADER + "def Mesh \"m\" { matrix2d a = ((1, 2.5), (-inf, nan)) }", handler);

        final var captor = ArgumentCaptor.forClass(Object.class);
        verify(handler).attribute(eq("matrix2d"), eq("a"), eq(false), captor.capture(), any());
        final var matrix = (List<?>) captor.getValue();
        assertEquals(List.of(1L, TWO_AND_HALF), matrix.getFirst());
        final var second = (List<?>) matrix.get(1);
        assertEquals(Double.NEGATIVE_INFINITY, second.getFirst());
        assertTrue(Double.isNaN((Double) second.get(1)));
    }

    /**
     * Checks specifiers, prims without type, nested prims, and statements that are skipped.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenSpecifiersAndReorder_callsHandler() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);

        parse(HEADER + """
                (
                    "documentation of the layer"
                    customLayerData = {string a = "b"}
                    doc = '''multi
                    line'''
                )
                reorder rootPrims = ["a", "b"]
                over "a"
                {
                }
                class "_c" (inherits_not = 1)
                {
                    reorder nameChildren = ["x"]
                    # comment
                    def "x" ()
                    {
                        float[] skipped = [1, 2, 3]
                        reorder properties = ["skipped"]
                    }
                }
                """, handler);

        verify(handler).layerMetadata("customLayerData", Map.of("a", "b"));
        verify(handler).layerMetadata("doc", "multi\n    line");
        verify(handler).beginPrim("over", null, "a", Map.of());
        verify(handler).beginPrim("class", null, "_c", Map.of("inherits_not", 1L));
        verify(handler).beginPrim("def", null, "x", Map.of());
        verify(handler, never()).attribute(eq("float[]"), anyString(), anyBoolean(), any(), any());
        verify(handler, times(THREE_PRIMS)).endPrim();
    }

    /**
     * Checks the values of a handler that skips an array and of arrays that are not numeric.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenArrayKinds_streamsNumericOnesOnly() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var sink = mock(USDAParser.ArraySink.class);
        when(handler.arrayAttribute("float[]", "kept", true)).thenReturn(sink);

        parse(HEADER + """
                def Mesh "m"
                {
                    uniform float[] kept = [1.5, 2, (3), inf]
                    float[] skipped = [1, 2, 3] (interpolation = "vertex")
                    string[] names = ["a", "b",]
                    float[] none = None
                    float[] empty = []
                    unknownType value = {int a = 1}
                }
                """, handler);

        verify(sink).number(ONE_AND_HALF);
        verify(sink).integer(2);
        verify(sink).integer(TUPLE);
        verify(sink).number(Double.POSITIVE_INFINITY);
        verify(sink).end(Map.of());
        verify(handler).arrayAttribute("float[]", "skipped", false);
        verify(handler).attribute("string[]", "names", false, List.of("a", "b"), Map.of());
        verify(handler).attribute("float[]", "none", false, null, Map.of());
        verify(handler).arrayAttribute("float[]", "empty", false);
        verify(handler).attribute("unknownType", "value", false, Map.of("a", 1L), Map.of());
    }

    /**
     * Checks that an array of one million values is streamed through a small buffer without being kept.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenMillionValues_streamsThemInOneLine() throws IOException, GeometryDataException {
        final var text = new StringBuilder(HEADER).append("def Points \"p\"\n{\n  float[] v = [");
        for (var i = 0; i < MILLION; i++) {
            text.append(i % 2 == 0 ? "0.5" : "7").append(',');
        }
        text.append("]\n}\n");
        final var count = new AtomicLong();
        final var sink = mock(USDAParser.ArraySink.class, withSettings().stubOnly());
        doAnswer(invocation -> count.incrementAndGet()).when(sink).integer(anyLong());
        doAnswer(invocation -> count.incrementAndGet()).when(sink).number(anyDouble());
        final var handler = mock(USDAParser.Handler.class, withSettings().stubOnly());
        when(handler.arrayAttribute("float[]", "v", false)).thenReturn(sink);

        new USDAParser(stream(text.toString()), handler, TINY_BUFFER * TINY_BUFFER).parse();

        assertEquals(MILLION, count.get());
    }

    /**
     * Checks that an array kept in memory over the limit is rejected.
     */
    @Test
    void parse_whenSmallArrayOverLimit_throwsGeometryDataException() {
        final var text = HEADER + "def X \"x\" { string[] s = ["
                + "\"a\",".repeat(USDAParser.MAX_IN_MEMORY_ELEMENTS + 1) + "] }";

        assertThrows(GeometryDataException.class, () -> parse(text, mock(USDAParser.Handler.class)));
    }

    /**
     * Checks that arrays that are not numeric over the limit are skipped, and that what follows them is read.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenSkippedArraysOverLimit_readsWhatFollows() throws IOException, GeometryDataException {
        final var count = USDAParser.MAX_IN_MEMORY_ELEMENTS + 1;
        final var text = HEADER + "def Mesh \"m\"\n{\n"
                + "    bool[] flags = [" + "1,".repeat(count) + "] (interpolation = \"uniform\")\n"
                + "    string[] names = [" + "\"a\", ".repeat(count) + "(\"b\", [None, {int n = 2}])]\n"
                + "    token after = \"read\"\n}\n";
        final var handler = mock(USDAParser.Handler.class);
        when(handler.isArraySkipped("bool[]", "flags")).thenReturn(true);
        when(handler.isArraySkipped("string[]", "names")).thenReturn(true);

        parse(text, handler);

        verify(handler, never()).attribute(eq("bool[]"), anyString(), anyBoolean(), any(), any());
        verify(handler, never()).attribute(eq("string[]"), anyString(), anyBoolean(), any(), any());
        verify(handler).attribute("token", "after", false, "read", Map.of());
        verify(handler).endPrim();
    }

    /**
     * Checks that malformed text inside a skipped array is rejected.
     *
     * @param array malformed array.
     * @throws GeometryDataException if the handler fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"[\"a\" }", "[\"a\", )", "[(\"a\"]", "[{int}]", "[;]", "[\"a\","})
    void parse_whenSkippedArrayMalformed_throwsGeometryDataExceptionWithLine(final String array)
            throws GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        when(handler.isArraySkipped("string[]", "s")).thenReturn(true);

        final var e = assertThrows(GeometryDataException.class,
                () -> parse(HEADER + "def X \"x\" { string[] s = " + array, handler));

        assertTrue(e.getMessage().startsWith("Line "), e.getMessage());
    }

    /**
     * Checks that the values nested in a skipped array have a limit of depth.
     *
     * @throws GeometryDataException if the handler fails.
     */
    @Test
    void parse_whenSkippedArrayNestedTooDeep_throwsGeometryDataException() throws GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        when(handler.isArraySkipped("string[]", "s")).thenReturn(true);
        final var text = HEADER + "def X \"x\" { string[] s = " + "[".repeat(USDAParser.MAX_VALUE_DEPTH + 1);

        final var e = assertThrows(GeometryDataException.class, () -> parse(text, handler));

        assertTrue(e.getMessage().contains("nested over the limit"), e.getMessage());
    }

    /**
     * Checks that unsupported constructs are rejected and named, with their line.
     *
     * @param construct text of the construct, followed by a vertical bar and the name that the message must contain.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "def X \"x\" { float a.timeSamples = {0: 1} }|timeSamples",
            "def X \"x\" { variantSet \"v\" = { } }|variantSet",
            "def X \"x\" (references = @a.usd@) { }|references",
            "def X \"x\" (prepend references = @a.usd@) { }|references",
            "def X \"x\" (payload = @a.usd@) { }|payload",
            "def X \"x\" (inherits = </a>) { }|inherits",
            "def X \"x\" (specializes = </a>) { }|specializes",
            "def X \"x\" (variantSets = [\"a\"]) { }|variantSets",
            "def X \"x\" (variants = {string a = \"b\"}) { }|variants",
            "def X \"x\" { rel r.timeSamples = </a> }|timeSamples"})
    void parse_whenUnsupportedConstruct_throwsGeometryDataExceptionNamingIt(final String construct) {
        final var parts = construct.split("\\|");

        final var e = assertThrows(GeometryDataException.class, () -> parse(HEADER + "\n\n" + parts[0],
                mock(USDAParser.Handler.class)));

        assertTrue(e.getMessage().contains(parts[1]), e.getMessage());
        assertTrue(e.getMessage().contains("Line 4"), e.getMessage());
    }

    /**
     * Checks that the metadata of the layer cannot have sub layers.
     */
    @Test
    void parse_whenSubLayers_throwsGeometryDataException() {
        final var e = assertThrows(GeometryDataException.class,
                () -> parse(HEADER + "( subLayers = [@a.usda@] )", mock(USDAParser.Handler.class)));

        assertTrue(e.getMessage().contains("subLayers"));
    }

    /**
     * Checks headers that are not supported.
     *
     * @param text text of the layer.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "PXR-USDC", "#usda", "#usda 2.0\n", "# usda 1.0\n", "#sdf 1.0\n"})
    void parse_whenHeaderInvalid_throwsGeometryDataException(final String text) {
        assertThrows(GeometryDataException.class, () -> parse(text, mock(USDAParser.Handler.class)));
    }

    /**
     * Checks that an empty layer is accepted.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenOnlyHeader_callsNothing() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);

        parse("#usda 1.0", handler);

        verifyNoMoreInteractions(handler);
    }

    /**
     * Checks malformed layers.
     *
     * @param text malformed text after the header.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "def X \"x\" {",
            "def X \"x\"",
            "def X x { }",
            "def X \"x\" { } }",
            "foo",
            "42",
            "def X \"x\" { float a = }",
            "def X \"x\" { float a = [1, 2 }",
            "def X \"x\" { float[] a = [1, \"s\"] }",
            "def X \"x\" { float a = ) }",
            "def X \"x\" { float a.foo = 1 }",
            "def X \"x\" { rel r.foo = </a> }",
            "def X \"x\" { token a.connect = 5 }",
            "def X \"x\" { token a.connect = [5] }",
            "def X \"x\" { 5 }",
            "def X \"x\" { float[ a = 1 }",
            "def X \"x\" (a 5) { }",
            "def X \"x\" { string s = {int} }",
            "def X \"x\" { string s = {int a 5} }",
            "def X \"x\" { string s = {int 5 = 5} }",
            "def X \"x\" { string s = \"abc",
            "def X \"x\" { reorder 5 }",
            "def X \"x\" { float a = (1, 2 }",
            "def X \"x\" { float[] a = [(1, 2] }"})
    void parse_whenMalformed_throwsGeometryDataExceptionWithLine(final String text) {
        final var e = assertThrows(GeometryDataException.class,
                () -> parse(HEADER + text, mock(USDAParser.Handler.class)));

        assertTrue(e.getMessage().startsWith("Line "), e.getMessage());
    }

    /**
     * Checks that nesting of prims and of values has a limit.
     */
    @Test
    void parse_whenNestingTooDeep_throwsGeometryDataException() {
        final var prims = HEADER + "def X \"x\" { ".repeat(USDAParser.MAX_PRIM_DEPTH + 1);
        final var values = HEADER + "def X \"x\" { float a = " + "[".repeat(USDAParser.MAX_VALUE_DEPTH + 1);
        final var tuples = HEADER + "def X \"x\" { float[] a = [" + "(".repeat(USDAParser.MAX_VALUE_DEPTH + 1);
        final var handler = mock(USDAParser.Handler.class);

        assertThrows(GeometryDataException.class, () -> parse(prims, handler));
        assertThrows(GeometryDataException.class, () -> parse(values, handler));
        assertThrows(GeometryDataException.class, () -> parse(tuples, handler));
    }

    /**
     * Checks that an exception of the handler is propagated.
     *
     * @throws GeometryDataException if the handler fails.
     */
    @Test
    void parse_whenHandlerThrows_propagatesIt() throws GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        doAnswer(invocation -> {
            throw new GeometryDataException("rejected");
        }).when(handler).beginPrim(anyString(), any(), anyString(), any());

        final var e = assertThrows(GeometryDataException.class, () -> parse(HEADER + "def X \"x\" { }", handler));

        assertEquals("rejected", e.getMessage());
    }

    /**
     * Samples of a scalar arrive with their times, in the order of the text, with a trailing comma and metadata.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenScalarTimeSamples_givesEachSampleAndMetadata() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var sink = mock(USDAParser.TimeSampleSink.class);
        when(handler.timeSamples("double", "xformOp:rotateZ", false)).thenReturn(sink);

        parse(HEADER + """
                def Xform "a"
                {
                    double xformOp:rotateZ.timeSamples = {
                        10: 3,
                        2.5: -1.5,
                    } (
                        interpolation = "constant"
                    )
                    token after = "read"
                }
                """, handler);

        final var order = inOrder(sink);
        order.verify(sink).begin(THIRD_TIME);
        order.verify(sink).integer(TUPLE);
        order.verify(sink).endSample();
        order.verify(sink).begin(SECOND_TIME);
        order.verify(sink).number(SECOND_VALUE);
        order.verify(sink).endSample();
        order.verify(sink).end(Map.of("interpolation", "constant"));
        verifyNoMoreInteractions(sink);
        verify(handler).attribute("token", "after", false, "read", Map.of());
    }

    /**
     * Numbers of tuples and matrices arrive flattened.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenTupleTimeSamples_flattensTheirNumbers() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var translation = mock(USDAParser.TimeSampleSink.class);
        final var transform = mock(USDAParser.TimeSampleSink.class);
        when(handler.timeSamples("double3", "t", true)).thenReturn(translation);
        when(handler.timeSamples("matrix4d", "m", false)).thenReturn(transform);

        parse(HEADER + "def X \"x\" { uniform double3 t.timeSamples = {0: (1.5, 2.5, 1.5)} "
                + "matrix4d m.timeSamples = {0: ((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))} }",
                handler);

        final var order = inOrder(translation);
        order.verify(translation).begin(0.0);
        order.verify(translation).number(ONE_AND_HALF);
        order.verify(translation).number(TWO_AND_HALF);
        order.verify(translation).number(ONE_AND_HALF);
        order.verify(translation).endSample();
        order.verify(translation).end(Map.of());
        verifyNoMoreInteractions(translation);
        verify(transform, times(MATRIX_VALUES)).integer(anyLong());
    }

    /**
     * Arrays are streamed, also arrays of tuples, and a blocked sample arrives as null.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenArrayTimeSamples_streamsNumbersAndBlocks() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var sink = mock(USDAParser.TimeSampleSink.class);
        when(handler.timeSamples("quatf[]", "rotations", false)).thenReturn(sink);

        parse(HEADER + "def X \"x\" { quatf[] rotations.timeSamples = {0: [(1, 0, 0, 0)], 2.5: None, 10: []} }",
                handler);

        final var order = inOrder(sink);
        order.verify(sink).begin(0.0);
        order.verify(sink).integer(1);
        order.verify(sink, times(TUPLE)).integer(0);
        order.verify(sink).endSample();
        order.verify(sink).begin(SECOND_TIME);
        order.verify(sink).value(null);
        order.verify(sink).endSample();
        order.verify(sink).begin(THIRD_TIME);
        order.verify(sink).endSample();
        order.verify(sink).end(Map.of());
        verifyNoMoreInteractions(sink);
    }

    /**
     * A blocked sample of a scalar arrives as null.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenBlockedScalarSample_givesNullValue() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var sink = mock(USDAParser.TimeSampleSink.class);
        when(handler.timeSamples("float", "a", false)).thenReturn(sink);

        parse(HEADER + "def X \"x\" { float a.timeSamples = {0: None} }", handler);

        verify(sink).value(null);
    }

    /**
     * Samples that are not numbers arrive as values.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenTokenTimeSamples_givesValues() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var visibility = mock(USDAParser.TimeSampleSink.class);
        final var joints = mock(USDAParser.TimeSampleSink.class);
        when(handler.timeSamples("token", "visibility", false)).thenReturn(visibility);
        when(handler.timeSamples("token[]", "joints", false)).thenReturn(joints);

        parse(HEADER + "def X \"x\" { token visibility.timeSamples = {0: \"invisible\", 2.5: None} "
                + "token[] joints.timeSamples = {0: [\"a\", \"a/b\"]} }", handler);

        final var order = inOrder(visibility);
        order.verify(visibility).begin(0.0);
        order.verify(visibility).value("invisible");
        order.verify(visibility).endSample();
        order.verify(visibility).begin(SECOND_TIME);
        order.verify(visibility).value(null);
        order.verify(visibility).endSample();
        verify(joints).value(List.of("a", "a/b"));
    }

    /**
     * An empty dictionary gives no sample.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenEmptyTimeSamples_onlyEnds() throws IOException, GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        final var sink = mock(USDAParser.TimeSampleSink.class);
        when(handler.timeSamples("float", "a", false)).thenReturn(sink);

        parse(HEADER + "def X \"x\" { float a.timeSamples = {} }", handler);

        verify(sink).end(Map.of());
        verifyNoMoreInteractions(sink);
    }

    /**
     * Skipped samples with arrays over the limit of memory are read past.
     *
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    @Test
    void parse_whenSkippedTimeSamplesOverLimit_readsWhatFollows() throws IOException, GeometryDataException {
        final var count = USDAParser.MAX_IN_MEMORY_ELEMENTS + 1;
        final var text = HEADER + "def X \"x\"\n{\n"
                + "    float[] w.timeSamples = {0: [" + "1.5,".repeat(count) + "], 1: None} (\"doc\")\n"
                + "    string[] n.timeSamples = {0: [" + "\"a\",".repeat(count) + "], 1: None, 2: []}\n"
                + "    token after = \"read\"\n}\n";
        final var handler = mock(USDAParser.Handler.class);
        when(handler.timeSamples(anyString(), anyString(), anyBoolean())).thenReturn(USDAParser.SKIPPED_SAMPLES);

        parse(text, handler);

        verify(handler).attribute("token", "after", false, "read", Map.of());
        verify(handler).endPrim();
    }

    /**
     * Malformed samples are rejected with their line, both when they are received and when they are skipped.
     *
     * @param attribute malformed attribute.
     * @throws GeometryDataException if the handler fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "float a.timeSamples",
            "float a.timeSamples = None",
            "float a.timeSamples = {",
            "float a.timeSamples = {0: 1",
            "float a.timeSamples = {0 1}",
            "float a.timeSamples = {0: 1 1: 2}",
            "float a.timeSamples = {, 0: 1}",
            "float a.timeSamples = {\"0\": 1}",
            "float a.timeSamples = {0: }",
            "float a.timeSamples = {0: \"s\"}",
            "float a.timeSamples = {0: [1]}",
            "float a.timeSamples = {0: x}",
            "float3 a.timeSamples = {0: (1, 2}",
            "float[] a.timeSamples = {0: 1}",
            "float[] a.timeSamples = {0: (1)}",
            "float[] a.timeSamples = {0: [1, \"s\"]}",
            "token a.timeSamples = {0: }",
            "token[] a.timeSamples = {0: [\"s\" }"})
    void parse_whenMalformedTimeSamples_throwsGeometryDataExceptionWithLine(final String attribute)
            throws GeometryDataException {
        final var text = HEADER + "def X \"x\" { " + attribute;
        final var receiving = mock(USDAParser.Handler.class);
        when(receiving.timeSamples(anyString(), anyString(), anyBoolean()))
                .thenReturn(mock(USDAParser.TimeSampleSink.class));
        final var skipping = mock(USDAParser.Handler.class);
        when(skipping.timeSamples(anyString(), anyString(), anyBoolean())).thenReturn(USDAParser.SKIPPED_SAMPLES);

        final var received = assertThrows(GeometryDataException.class, () -> parse(text, receiving));
        final var skipped = assertThrows(GeometryDataException.class, () -> parse(text, skipping));

        assertTrue(received.getMessage().startsWith("Line "), received.getMessage());
        assertTrue(skipped.getMessage().startsWith("Line "), skipped.getMessage());
    }

    /**
     * A time that is not a finite number is rejected, with its line.
     *
     * @param time time.
     * @throws GeometryDataException if the handler fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"inf ", "-inf ", "nan ", "1e999"})
    void parse_whenTimeNotFinite_throwsGeometryDataException(final String time) throws GeometryDataException {
        final var handler = mock(USDAParser.Handler.class);
        when(handler.timeSamples("float", "a", false)).thenReturn(USDAParser.SKIPPED_SAMPLES);

        final var e = assertThrows(GeometryDataException.class,
                () -> parse(HEADER + "def X \"x\" { float a.timeSamples = {" + time + ": 1} }", handler));

        assertTrue(e.getMessage().startsWith("Line 2"), e.getMessage());
        assertTrue(e.getMessage().contains("finite"), e.getMessage());
    }

    /**
     * A handler that does not override the method does not support time samples.
     */
    @Test
    void parse_whenHandlerDoesNotAcceptTimeSamples_throwsGeometryDataException() {
        final var handler = mock(USDAParser.Handler.class, CALLS_REAL_METHODS);

        final var e = assertThrows(GeometryDataException.class,
                () -> parse(HEADER + "def X \"x\" { float a.timeSamples = {0: 1} }", handler));

        assertTrue(e.getMessage().contains("Unsupported construct: timeSamples"), e.getMessage());
    }

    /**
     * A float is given as the double of its shortest decimal form.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void number_whenFloat_givesShortestDecimalForm() throws GeometryDataException {
        final var sink = mock(USDAParser.ArraySink.class, CALLS_REAL_METHODS);

        sink.number(TENTH);

        verify(sink).number(DECIMAL_TENTH);
    }

    /**
     * A float that is not finite is widened.
     *
     * @throws GeometryDataException never.
     */
    @Test
    void number_whenFloatNotFinite_widensIt() throws GeometryDataException {
        final var sink = mock(USDAParser.ArraySink.class, CALLS_REAL_METHODS);

        sink.number(Float.NaN);
        sink.number(Float.NEGATIVE_INFINITY);

        verify(sink).number(Double.NaN);
        verify(sink).number(Double.NEGATIVE_INFINITY);
    }

    /**
     * By default the values of a sink are not kept in the heap, and neither are the skipped samples.
     */
    @Test
    void isInHeap_whenDefaultSink_returnsFalse() {
        final var sink = mock(USDAParser.ArraySink.class, CALLS_REAL_METHODS);

        assertFalse(sink.isInHeap());
        assertFalse(USDAParser.SKIPPED_SAMPLES.isInHeap());
    }

    /**
     * Skipped samples ignore floats.
     */
    @Test
    void number_whenFloatOfSkippedSamples_ignoresIt() {
        assertDoesNotThrow(() -> USDAParser.SKIPPED_SAMPLES.number(TENTH));
    }

    /**
     * Parses a text.
     *
     * @param text    text of the layer.
     * @param handler handler.
     * @throws IOException           if reading fails.
     * @throws GeometryDataException if the text is malformed.
     */
    private static void parse(final String text, final USDAParser.Handler handler)
            throws IOException, GeometryDataException {
        new USDAParser(stream(text), handler).parse();
    }

    /**
     * Creates a stream over a text.
     *
     * @param text text.
     * @return stream.
     */
    private static InputStream stream(final String text) {
        return new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
    }
}
