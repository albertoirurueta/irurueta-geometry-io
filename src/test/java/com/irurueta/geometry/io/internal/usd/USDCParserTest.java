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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TestFiles;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.ToLongFunction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.stubbing.Answer;

/**
 * Tests {@link USDCParser}.
 */
class USDCParserTest {

    /**
     * Folder of the fixtures.
     */
    private static final String FOLDER = "usd/";

    /**
     * Start of the calls of the metadata of the layer.
     */
    private static final String LAYER_METADATA = "layerMetadata";

    /**
     * Number of floats of the arrays of the tests of limits.
     */
    private static final int ELEMENTS = 3;

    /**
     * Path of the attribute of the tests.
     */
    private static final String ATTRIBUTE = "/a.x";

    /**
     * A float as one of the layers written by hand has it.
     */
    private static final String LONG_FLOAT = "0.70710678";

    /**
     * The shortest form of that float.
     */
    private static final String SHORTEST_FLOAT = "0.70710677";

    /**
     * Negative zero.
     */
    private static final double NEGATIVE_ZERO = -0.0;

    /**
     * A number that text writes with an exponent.
     */
    private static final double LARGE = 1e15;

    /**
     * A number with decimals.
     */
    private static final double HALF = 0.5;

    /**
     * A float with decimals.
     */
    private static final float FLOAT_HALF = 0.5f;

    /**
     * Times of samples.
     */
    private static final double[] TIMES = {1.0, 2.0, 3.0};

    /**
     * A negative integer.
     */
    private static final int INTEGER = -4;

    /**
     * Last value of an array.
     */
    private static final float LAST_ELEMENT = 3.0f;

    /**
     * Position of the value among the arguments of a call for an attribute.
     */
    private static final int VALUE_ARGUMENT = 3;

    /**
     * Number of characters of a name that is longer than the paths that are not counted.
     */
    private static final int LONG_NAME = 4096;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks parse: makes the calls of the text, when a converted layer.
     *
     * @param name name of the fixtures.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(strings = {"animated-nodes", "animated-scene", "array-types", "skeleton", "skinned-morphed",
            "static-scene", "vertex-animation"})
    void parse_whenAConvertedLayer_makesTheCallsOfTheText(final String name) throws Exception {
        // usdcat writes a float with its shortest form, which the layer written by hand does not use for this one
        final var source = Files.readString(TestFiles.get(FOLDER + "authored-" + name + ".usda").toPath())
                .replace(LONG_FLOAT, SHORTEST_FLOAT);
        final var text = textCalls(source.getBytes(StandardCharsets.UTF_8));
        final var crate = crateCalls(Files.readAllBytes(TestFiles.get(FOLDER + "usdcat-" + name + ".usdc")
                .toPath()));

        assertEquals(String.join("\n", canonicalStatements(text)), String.join("\n", canonicalStatements(crate)));
    }

    /**
     * Checks parse: fails as the text, when an unsupported layer.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenAConvertedLayerIsUnsupported_failsAsTheText() throws Exception {
        final var text = assertThrows(GeometryDataException.class, () -> textCalls(Files.readAllBytes(
                TestFiles.get(FOLDER + "authored-value-types.usda").toPath())));
        final var crate = assertThrows(GeometryDataException.class, () -> crateCalls(Files.readAllBytes(
                TestFiles.get(FOLDER + "usdcat-value-types.usdc").toPath())));

        assertTrue(text.getMessage().contains("Unsupported construct: subLayers"), text.getMessage());
        assertTrue(crate.getMessage().contains("Unsupported construct: subLayers"), crate.getMessage());
    }

    /**
     * Checks parse: makes the calls of the text, when prims of each specifier, without type or without specifier.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenPrimsOfEachSpecifier_makesTheCallsOfTheText() throws Exception {
        final var layer = new USDCTestLayer();
        layer.spec("/", USDCStructure.SPEC_PSEUDO_ROOT, "primChildren", layer.tokenVector("a", "b", "c"));
        layer.prim("/a", "typeName", layer.tokenValue("Xform"));
        layer.spec("/b", USDCStructure.SPEC_PRIM);
        layer.spec("/c", USDCStructure.SPEC_PRIM, "specifier", layer.inlined(USDCValueRep.TYPE_SPECIFIER, 2),
                "typeName", layer.tokenValue(""));

        assertSameCalls("def Xform \"a\" {}\nover \"b\" {}\nclass \"c\" {}\n", layer);
    }

    /**
     * Checks parse: gives metadata with the names and values of the text.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenMetadata_givesThoseOfTheText() throws Exception {
        final var layer = new USDCTestLayer();
        layer.spec("/", USDCStructure.SPEC_PSEUDO_ROOT, "primChildren", layer.tokenVector("a"),
                "documentation", layer.stringValue(USDCValueRep.TYPE_STRING, "d"),
                "comment", layer.stringValue(USDCValueRep.TYPE_STRING, "c"),
                "metersPerUnit", layer.doubleValue(1.0), "negative", layer.doubleValue(NEGATIVE_ZERO),
                "large", layer.doubleValue(LARGE), "fraction", layer.doubleValue(HALF),
                "layerRelocates", layer.relocates(0),
                "custom", layer.unregistered(layer.stringValue(USDCValueRep.TYPE_STRING, "[1, (2.5, \"s\")]")),
                "customData", layer.unregistered(layer.dictionary("k", layer.doubleValue(2.0))),
                "active", layer.bool(true), "hidden", layer.bool(false),
                "skipped", layer.inlined(USDCValueRep.TYPE_PAYLOAD_LIST_OP, 0));
        layer.prim("/a");

        assertSameCalls("(\n\"c\"\ndoc = \"d\"\nmetersPerUnit = 1\nnegative = -0.0\nlarge = 1e15\n"
                + "fraction = 0.5\nrelocates = {}\ncustom = [1, (2.5, \"s\")]\ncustomData = { double k = 2 }\n"
                + "active = true\nhidden = false\n)\ndef \"a\" {}\n", layer);
    }

    /**
     * Checks parse: gives the values with the types of the text.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenWholeNumbers_givesThemAsTheTextDoes() throws Exception {
        final var layer = prim("x");
        layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("double"), "default",
                layer.doubleValue(2.0));
        final var handler = mock(USDAParser.Handler.class);
        final var values = new ArrayList<>();
        doAnswer(invocation -> values.add(invocation.getArgument(VALUE_ARGUMENT))).when(handler)
                .attribute(anyString(), anyString(), anyBoolean(), any(), any());

        parse(layer.build(), handler);

        assertEquals(List.of(2L), values);
    }

    /**
     * Checks parse: declares an attribute as the text does.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenAttributesWithoutDefault_declaresThemAsTheText() throws Exception {
        final var layer = prim("b", "c", "d", "e", "f", "g");
        final var type = layer.tokenValue("float");
        final var samples = layer.timeSamples(new double[]{1.0}, layer.floatValue(2.0f));
        final var connection = layer.pathList(USDCTestLayer.EXPLICIT | USDCTestLayer.EXPLICIT_ITEMS, "/a");
        layer.spec("/a.b", USDCStructure.SPEC_ATTRIBUTE, "typeName", type);
        layer.spec("/a.c", USDCStructure.SPEC_ATTRIBUTE, "typeName", type, "timeSamples", samples);
        layer.spec("/a.d", USDCStructure.SPEC_ATTRIBUTE, "typeName", type, "custom", layer.bool(true),
                "timeSamples", samples);
        layer.spec("/a.e", USDCStructure.SPEC_ATTRIBUTE, "typeName", type, "variability", layer.uniform(),
                "timeSamples", samples);
        layer.spec("/a.f", USDCStructure.SPEC_ATTRIBUTE, "typeName", type, "comment",
                layer.stringValue(USDCValueRep.TYPE_STRING, "n"), "connectionPaths", connection);
        layer.spec("/a.g", USDCStructure.SPEC_ATTRIBUTE, "typeName", type, "connectionPaths", connection,
                "timeSamples", samples);

        assertSameCalls("def \"a\" {\n float b\n float c.timeSamples = {1: 2}\n custom float d\n"
                + " float d.timeSamples = {1: 2}\n uniform float e.timeSamples = {1: 2}\n float f (\"n\")\n"
                + " float f.connect = </a>\n float g.timeSamples = {1: 2}\n float g.connect = </a>\n}\n",
                layer);
    }

    /**
     * Checks parse: gives the values of attributes of each kind as the text does.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenValuesAndSamplesOfEachKind_makesTheCallsOfTheText() throws Exception {
        final var layer = prim("n", "arr", "s", "t", "ta", "b", "p", "pa", "m", "u", "v");
        layer.spec("/a.n", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float[]"), "default",
                layer.inlined(USDCValueRep.TYPE_VALUE_BLOCK, 0));
        layer.spec("/a.arr", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("Vec3f[]"), "default",
                layer.floats(1.0f, FLOAT_HALF, 2.0f), "interpolation", layer.tokenValue("vertex"));
        layer.spec("/a.s", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float[]"),
                "timeSamples", layer.timeSamples(TIMES, layer.floats(FLOAT_HALF),
                        layer.inlined(USDCValueRep.TYPE_VALUE_BLOCK, 0),
                        USDCValueRep.of(USDCValueRep.TYPE_FLOAT, USDCValueRep.ARRAY_BIT, 0)));
        layer.spec("/a.t", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("token"), "timeSamples",
                layer.timeSamples(new double[]{1.0}, layer.tokenValue("k")));
        layer.spec("/a.ta", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("token[]"), "default",
                layer.indexes(USDCValueRep.TYPE_TOKEN, "x", "y"), "timeSamples",
                layer.timeSamples(new double[]{1.0}, layer.indexes(USDCValueRep.TYPE_TOKEN, "z")));
        layer.spec("/a.b", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("bool"), "default",
                layer.bool(true));
        layer.spec("/a.p", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("pathExpression"),
                "default", layer.stringValue(USDCValueRep.TYPE_PATH_EXPRESSION, "//f"));
        layer.spec("/a.pa", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("string"), "default",
                layer.unregistered(layer.tokenValue("\"q\"")));
        layer.spec("/a.m", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "default",
                layer.tokenValue("word"));
        layer.spec("/a.u", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float[]"), "default",
                layer.floatValue(1.0f));
        layer.spec("/a.v", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("int"), "timeSamples",
                layer.timeSamples(new double[]{1.0}, layer.intValue(INTEGER)));

        assertSameCalls("def \"a\" {\n float[] n = None\n float3[] arr = [(1, 0.5, 2)] (\n"
                + " interpolation = \"vertex\"\n )\n float[] s.timeSamples = {1: [0.5], 2: None, 3: []}\n"
                + " token t.timeSamples = {1: \"k\"}\n token[] ta = [\"x\", \"y\"]\n"
                + " token[] ta.timeSamples = {1: [\"z\"]}\n bool b = 1\n pathExpression p = \"//f\"\n"
                + " string pa = \"q\"\n float m = \"word\"\n float[] u = 1\n"
                + " int v.timeSamples = {1: -4}\n}\n", layer);
    }

    /**
     * Checks parse: gives relationships and connections as the text does.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenListsOfPaths_makesTheCallsOfTheText() throws Exception {
        final var layer = prim("r0", "r1", "r2", "r3", "r4", "r5", "c", "n");
        final var explicit = USDCTestLayer.EXPLICIT | USDCTestLayer.EXPLICIT_ITEMS;
        layer.spec("/a.r0", USDCStructure.SPEC_RELATIONSHIP, "variability", layer.uniform());
        layer.spec("/a.r1", USDCStructure.SPEC_RELATIONSHIP, "targetPaths",
                layer.pathList(USDCTestLayer.EXPLICIT));
        layer.spec("/a.r2", USDCStructure.SPEC_RELATIONSHIP, "targetPaths", layer.pathList(explicit, "/a"),
                "custom", layer.bool(true));
        layer.spec("/a.r3", USDCStructure.SPEC_RELATIONSHIP, "custom", layer.bool(true), "targetPaths",
                layer.pathList(USDCTestLayer.PREPENDED, "/a"));
        layer.spec("/a.r4", USDCStructure.SPEC_RELATIONSHIP, "targetPaths",
                layer.pathList(USDCTestLayer.DELETED | USDCTestLayer.ADDED | USDCTestLayer.APPENDED, "/a"));
        layer.spec("/a.r5", USDCStructure.SPEC_RELATIONSHIP, "bindMaterialAs", layer.tokenValue("w"),
                "targetPaths", layer.pathList(USDCTestLayer.PREPENDED, "/a"));
        layer.spec("/a.c", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "connectionPaths",
                layer.pathList(USDCTestLayer.PREPENDED, "/a"));
        layer.spec("/a.n", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "connectionPaths",
                layer.pathList(USDCTestLayer.EXPLICIT));

        assertSameCalls("def \"a\" {\n rel r0\n rel r1 = None\n custom rel r2 = </a>\n custom rel r3\n"
                + " prepend rel r3 = </a>\n delete rel r4 = </a>\n add rel r4 = </a>\n append rel r4 = </a>\n"
                + " rel r5\n prepend rel r5 = </a>\n prepend float c.connect = </a>\n"
                + " float n.connect = None\n}\n", layer);
    }

    /**
     * Checks parse: skips reordering, when lists of paths.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenReorderedPaths_skipsTheOrder() throws Exception {
        final var layer = prim("r", "c");
        layer.spec("/a.r", USDCStructure.SPEC_RELATIONSHIP, "targetPaths",
                layer.pathList(USDCTestLayer.ORDERED, "/a"));
        layer.spec("/a.c", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "connectionPaths",
                layer.pathList(USDCTestLayer.ORDERED, "/a"));

        assertSameCalls("def \"a\" {\n rel r\n}\n", layer);
    }

    /**
     * Checks parse: rejects the constructs that the text rejects.
     *
     * @param field name of the field.
     * @param name  name of the construct.
     */
    @ParameterizedTest
    @CsvSource({"references, references", "payload, payload", "inheritPaths, inherits",
            "specializes, specializes", "subLayers, subLayers", "subLayerOffsets, subLayers",
            "variantSetNames, variantSets", "variantSelection, variants", "variantSetChildren, variantSet"})
    void parse_whenAnUnsupportedConstruct_throwsNamingIt(final String field, final String name) {
        final var layer = prim();
        layer.prim("/a", field, layer.tokenVector("v"));

        assertFails("Unsupported construct: " + name + " (prim /a)", layer);
    }

    /**
     * Checks parse: rejects a construct of a property.
     */
    @Test
    void parse_whenAnUnsupportedConstructInAProperty_throwsNamingThePath() {
        final var layer = prim("r");
        layer.spec("/a.r", USDCStructure.SPEC_RELATIONSHIP, "payload", layer.bool(true));

        assertFails("Unsupported construct: payload (property /a.r)", layer);
    }

    /**
     * Checks parse: rejects relocates that are not empty.
     */
    @Test
    void parse_whenRelocatesAreNotEmpty_throws() {
        final var layer = prim();
        layer.spec("/", USDCStructure.SPEC_PSEUDO_ROOT, "primChildren", layer.tokenVector("a"), "layerRelocates",
                layer.relocates(1));

        assertFails("Unsupported construct: relocates", layer);
    }

    /**
     * Checks parse: rejects relocates of a prim that are not empty, and accepts an empty dictionary.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenRelocatesOfAPrim_acceptsOnlyEmptyOnes() throws Exception {
        final var empty = prim();
        empty.prim("/a", "relocates", empty.dictionary());
        final var full = prim();
        full.prim("/a", "relocates", full.dictionary("k", full.bool(true)));

        assertSameCalls("def \"a\" (\n relocates = {}\n) {}\n", empty);
        assertFails("Unsupported construct: relocates", full);
    }

    /**
     * Checks parse: skips a spline, an array edit and an animation block when the samples are skipped.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenSamplesAreSkipped_skipsWhatCannotBeRead() throws Exception {
        final var layer = prim("s", "e", "k");
        layer.spec("/a.s", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "spline",
                layer.inlined(USDCValueRep.TYPE_SPLINE, 0));
        layer.spec("/a.e", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float[]"), "default",
                USDCValueRep.of(USDCValueRep.TYPE_FLOAT, USDCValueRep.ARRAY_BIT | USDCValueRep.ARRAY_EDIT_BIT, 0));
        layer.spec("/a.k", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "default",
                layer.inlined(USDCValueRep.TYPE_ANIMATION_BLOCK, 0), "timeSamples",
                layer.timeSamples(new double[]{1.0}, layer.inlined(USDCValueRep.TYPE_ANIMATION_BLOCK, 0)));
        final var handler = mock(USDAParser.Handler.class);
        when(handler.timeSamples(anyString(), anyString(), anyBoolean())).thenReturn(USDAParser.SKIPPED_SAMPLES);

        parse(layer.build(), handler);

        verify(handler, never()).attribute(eq("float[]"), anyString(), anyBoolean(), any(), any());
        verify(handler, never()).arrayAttribute(anyString(), anyString(),
                anyBoolean());
    }

    /**
     * Checks parse: fails with a spline, an array edit or an animation block whose samples would be read.
     *
     * @param type    code of the type of the value.
     * @param flags   true if it is an array edit.
     * @param field   field with the value.
     * @param message start of the message.
     */
    @ParameterizedTest
    @CsvSource({"59, false, spline, spline of x", "8, true, default, array edit of x",
            "60, false, default, animation block of x"})
    void parse_whenSamplesAreRead_rejectsWhatCannotBeRead(final int type, final boolean flags, final String field,
                                                          final String message) {
        final var layer = prim("x");
        layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), field,
                USDCValueRep.of(type, flags ? USDCValueRep.ARRAY_EDIT_BIT : USDCValueRep.INLINED_BIT, 0));

        assertFails("Unsupported construct: " + message + " (property /a.x)", layer);
    }

    /**
     * Checks parse: fails with a sample that cannot be read.
     *
     * @param type    code of the type of the value.
     * @param flags   true if it is an array edit.
     * @param message start of the message.
     */
    @ParameterizedTest
    @CsvSource({"8, true, array edit of x", "60, false, animation block of x"})
    void parse_whenASampleCannotBeRead_throws(final int type, final boolean flags, final String message) {
        final var layer = samples("float", "x", layer0 -> USDCValueRep.of(type,
                flags ? USDCValueRep.ARRAY_EDIT_BIT : USDCValueRep.INLINED_BIT, 0));

        assertFails("Unsupported construct: " + message, layer);
    }

    /**
     * Checks parse: fails as the text, when time samples are not supported.
     */
    @Test
    void parse_whenSamplesAreNotSupported_throws() {
        final var layer = samples("float", "x", layer0 -> layer0.floatValue(1.0f));
        final var handler = mock(USDAParser.Handler.class);

        final var e = assertThrows(GeometryDataException.class, () -> parse(layer.build(), handler));

        assertEquals("Unsupported construct: timeSamples of x (property /a.x)", e.getMessage());
    }

    /**
     * Checks parse: does not decode samples that are skipped.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenSamplesAreSkipped_doesNotDecodeThem() throws Exception {
        final var layer = samples("float", "x",
                layer0 -> USDCValueRep.of(USDCValueRep.TYPE_ANIMATION_BLOCK, USDCValueRep.INLINED_BIT, 0));
        final var handler = mock(USDAParser.Handler.class);
        when(handler.timeSamples(anyString(), anyString(), anyBoolean())).thenReturn(USDAParser.SKIPPED_SAMPLES);

        parse(layer.build(), handler);

        verify(handler).endPrim();
    }

    /**
     * Checks parse: fails with a value that does not fit a numeric type.
     *
     * @param type    type of the attribute.
     * @param value   text of a token that is the sample.
     * @param message start of the message.
     */
    @ParameterizedTest
    @CsvSource({"float, w, Invalid USDC layer: a sample of x is not a number",
            "float[], w, Invalid USDC layer: expected an array of numbers for x of type float[]"})
    void parse_whenASampleDoesNotFitItsType_throws(final String type, final String value, final String message) {
        final var layer = samples(type, "x", layer0 -> layer0.tokenValue(value));

        assertFails(message, layer);
    }

    /**
     * Checks parse: fails with an array sample of a scalar type, and an array of tokens of a numeric one.
     */
    @Test
    void parse_whenArraysDoNotFitTheirType_throws() {
        final var sample = samples("float", "x", layer0 -> layer0.floats(1.0f));
        final var tokens = prim("x");
        tokens.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", tokens.tokenValue("int[]"), "default",
                tokens.indexes(USDCValueRep.TYPE_TOKEN, "t"));

        assertFails("a sample of x is an array and its type is float", sample);
        assertFails("expected an array of numbers for x of type int[]", tokens);
    }

    /**
     * Checks parse: fails with the value of an attribute of a type that is not decoded.
     *
     * @param field true to give it as a sample.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void parse_whenTheTypeOfAValueIsNotDecoded_throws(final boolean field) {
        final var layer = field ? samples("token", "x", layer0 -> layer0.inlined(USDCValueRep.TYPE_PERMISSION + 2,
                0)) : prim("x");
        if (!field) {
            layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("token"), "default",
                    layer.inlined(USDCValueRep.TYPE_VARIANT_SELECTION_MAP, 0));
        }

        assertFails("Unsupported construct: value of type 45 of x", layer);
    }

    /**
     * Checks parse: gives arrays of path expressions as strings, as the text does.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenAnArrayOfPathExpressions_givesStrings() throws Exception {
        final var layer = prim("p");
        layer.spec("/a.p", USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("pathExpression[]"), "default",
                layer.indexes(USDCValueRep.TYPE_PATH_EXPRESSION, "//a", "//b"));

        assertSameCalls("def \"a\" {\n pathExpression[] p = [\"//a\", \"//b\"]\n}\n", layer);
    }

    /**
     * Checks parse: does not give metadata that are time samples, which only an attribute can have.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenAMetadataIsNotDecoded_omitsIt() throws Exception {
        final var layer = prim();
        layer.prim("/a", "k", layer.timeSamples(new double[0]));

        assertSameCalls("def \"a\" {}\n", layer);
    }

    /**
     * Checks parse: fails when a value that no schema registers holds neither text nor a dictionary.
     */
    @Test
    void parse_whenAValueThatNoSchemaRegistersIsWrong_throws() {
        final var layer = prim("x");
        layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), "default",
                layer.unregistered(layer.intValue(1)));

        assertFails("wrong value that no schema registers (property /a.x)", layer);
    }

    /**
     * Checks parse: fails when the text of a value that no schema registers is flagged as an edit of an array, which is
     * not decoded.
     */
    @Test
    void parse_whenAValueThatNoSchemaRegistersIsAnArrayEdit_throws() {
        final var layer = prim();
        layer.prim("/a", "k", layer.unregistered(USDCValueRep.of(USDCValueRep.TYPE_STRING,
                USDCValueRep.ARRAY_EDIT_BIT, 0)));

        assertFails("wrong value that no schema registers (prim /a)", layer);
    }

    /**
     * Checks parse: fails with a source text that is not a value.
     *
     * @param source source text.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1 2", "[1", ""})
    void parse_whenTheSourceOfAValueIsWrong_throws(final String source) {
        final var layer = prim();
        layer.prim("/a", "k", layer.unregistered(layer.stringValue(USDCValueRep.TYPE_STRING, source)));

        assertFails("(prim /a)", layer);
    }

    /**
     * Checks parse: fails with wrong relative offsets of values that no schema registers.
     */
    @Test
    void parse_whenTheOffsetOfAValueIsWrong_throws() {
        final var layer = prim();
        layer.prim("/a", "k", layer.unregisteredWithWrongOffset());

        assertFails("wrong relative offset", layer);
    }

    /**
     * Checks parse: fails with an attribute without type.
     */
    @Test
    void parse_whenAnAttributeHasNoType_throws() {
        final var layer = prim("x");
        layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE);

        assertFails("the attribute x has no type (property /a.x)", layer);
    }

    /**
     * Checks parse: fails with fields of the wrong type.
     *
     * @param field name of the field.
     */
    @ParameterizedTest
    @ValueSource(strings = {"typeName", "timeSamples", "connectionPaths"})
    void parse_whenAFieldHasAnotherType_throws(final String field) {
        final var layer = prim("x");
        layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"), field,
                layer.intValue(1));

        assertFails("(property /a.x)", layer);
    }

    /**
     * Checks parse: fails with a relationship with samples.
     */
    @Test
    void parse_whenARelationshipHasSamples_throws() {
        final var layer = prim("r");
        layer.spec("/a.r", USDCStructure.SPEC_RELATIONSHIP, "timeSamples",
                layer.timeSamples(new double[0]));

        assertFails("Unsupported construct: timeSamples of r", layer);
    }

    /**
     * Checks parse: fails with children and properties that are missing, repeated, of another parent, without spec
     * or of another kind.
     *
     * @param field    field with the names.
     * @param first    first name.
     * @param second   second name.
     * @param message  part of the message.
     */
    @ParameterizedTest
    @CsvSource({"primChildren, b, z, the child z of /a is missing or repeated",
            "primChildren, b, b, the child b of /a is missing or repeated",
            "primChildren, b, d, the child d of /a is missing or repeated",
            "primChildren, b, x, the child x of /a is missing or repeated",
            "primChildren, b, e, the child e of /a is missing or repeated",
            "primChildren, b, w, a child of a prim is not a prim",
            "properties, x, x, the property x of /a is missing or repeated",
            "properties, x, y, a property is not an attribute or a relationship"})
    void parse_whenChildrenAreWrong_throws(final String field, final String first, final String second,
                                           final String message) {
        final var layer = new USDCTestLayer();
        layer.spec("/", USDCStructure.SPEC_PSEUDO_ROOT, "primChildren", layer.tokenVector("a", "c"));
        layer.prim("/a", field, layer.tokenVector(first, second));
        layer.prim("/a/b");
        layer.prim("/c");
        layer.prim("/c/d");
        layer.path("/a/e");
        layer.spec("/a/w", USDCStructure.SPEC_RELATIONSHIP);
        layer.spec("/a.x", USDCStructure.SPEC_RELATIONSHIP);
        layer.spec("/a.y", USDCStructure.SPEC_PRIM);

        assertFails(message, layer);
    }

    /**
     * Checks parse: limits the numbers that are kept in the heap.
     *
     * @param samples true to give them as samples.
     * @param type    type of the attribute.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @CsvSource({"false, float[]", "true, float[]", "true, float", "true, token[]"})
    void parse_whenNumbersInTheHeapAreOverTheLimit_throws(final boolean samples, final String type)
            throws Exception {
        final var layer = prim("x");
        final var value = switch (type) {
            case "float[]" -> layer.floats(1.0f, 2.0f, LAST_ELEMENT);
            case "float" -> layer.floatValue(1.0f);
            default -> layer.indexes(USDCValueRep.TYPE_TOKEN, "r", "s", "t");
        };
        if (samples) {
            final var count = "float".equals(type) ? ELEMENTS : 1;
            final var times = new double[count];
            final var reps = new long[count];
            for (var i = 0; i < count; i++) {
                times[i] = i;
                reps[i] = value;
            }
            layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue(type), "timeSamples",
                    layer.timeSamples(times, reps));
        } else {
            layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue(type), "default",
                    value);
        }
        final var sink = mock(USDAParser.TimeSampleSink.class);
        when(sink.isInHeap()).thenReturn(true);
        final var handler = mock(USDAParser.Handler.class);
        when(handler.arrayAttribute(anyString(), anyString(), anyBoolean())).thenReturn(sink);
        when(handler.timeSamples(anyString(), anyString(), anyBoolean())).thenReturn(sink);
        final var bytes = layer.build();

        final var e = assertThrows(GeometryDataException.class,
                () -> parse(bytes, handler, ELEMENTS - 1));
        parse(bytes, handler, ELEMENTS);

        assertTrue(e.getMessage().contains("over the limit of 2 numbers (property /a.x)"), e.getMessage());
    }

    /**
     * Checks parse: counts the elements of lists and dictionaries of metadata, the targets of relationships and the
     * samples of other types that are kept in the heap, as many specs can share a large value.
     *
     * @param kind what holds the values.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(strings = {"metadata", "dictionary", "relationship", "unregistered", "samples"})
    void parse_whenValuesThatCanBeSharedAreOverTheLimit_throws(final String kind) throws Exception {
        final var layer = prim();
        final var tokens = layer.indexes(USDCValueRep.TYPE_TOKEN, "r", "s", "t");
        switch (kind) {
            case "metadata" -> layer.prim("/a", "k", tokens);
            case "dictionary" -> layer.prim("/a", "k", layer.dictionary("x", layer.intValue(1), "y",
                    layer.intValue(1), "z", layer.intValue(1)));
            case "relationship" -> {
                layer.prim("/a", "properties", layer.tokenVector("r"));
                layer.spec("/a.r", USDCStructure.SPEC_RELATIONSHIP, "targetPaths",
                        layer.pathList(USDCTestLayer.EXPLICIT | USDCTestLayer.EXPLICIT_ITEMS, "/a", "/a", "/a"));
            }
            case "unregistered" -> layer.prim("/a", "k",
                    layer.unregistered(layer.stringValue(USDCValueRep.TYPE_STRING, "\"abcdefgh\"")));
            default -> {
                layer.prim("/a", "properties", layer.tokenVector("x"));
                final var token = layer.tokenValue("r");
                layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("token"),
                        "timeSamples", layer.timeSamples(TIMES, token, token, token));
            }
        }
        final var sink = mock(USDAParser.TimeSampleSink.class);
        when(sink.isInHeap()).thenReturn(true);
        final var handler = mock(USDAParser.Handler.class);
        when(handler.timeSamples(anyString(), anyString(), anyBoolean())).thenReturn(sink);
        final var bytes = layer.build();

        final var e = assertThrows(GeometryDataException.class, () -> parse(bytes, handler, ELEMENTS - 1));
        parse(bytes, handler, ELEMENTS);

        assertTrue(e.getMessage().contains("over the limit of 2 numbers"), e.getMessage());
    }

    /**
     * Checks parse: counts the text of a long path of a prim, as nested prims can share a long name.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenPathsOfPrimsAreLong_countsThem() throws Exception {
        final var name = "n".repeat(LONG_NAME);
        final var layer = new USDCTestLayer();
        layer.spec("/", USDCStructure.SPEC_PSEUDO_ROOT, "primChildren", layer.tokenVector(name));
        layer.prim("/" + name);
        final var bytes = layer.build();
        final var handler = mock(USDAParser.Handler.class);

        final var e = assertThrows(GeometryDataException.class, () -> parse(bytes, handler, LONG_NAME / 4));
        parse(bytes, handler, LONG_NAME);

        assertTrue(e.getMessage().contains("over the limit of"), e.getMessage());
    }

    /**
     * Checks parse: gives an array that two attributes share only to the first receiver, if the second one takes what
     * was staged.
     *
     * @param reused true if the second receiver takes it.
     * @throws Exception if the test cannot be run.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void parse_whenAnArrayIsShared_givesItAgainOnlyIfItIsNotReused(final boolean reused) throws Exception {
        final var layer = prim("x", "y");
        final var array = layer.floats(1.0f, 2.0f, LAST_ELEMENT);
        for (final var name : List.of("x", "y")) {
            layer.spec("/a." + name, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float[]"), "default",
                    array);
        }
        final var staged = new Object();
        final var first = mock(USDAParser.ArraySink.class);
        when(first.staged()).thenReturn(staged);
        final var second = mock(USDAParser.ArraySink.class);
        when(second.reuse(staged)).thenReturn(reused);
        final var handler = mock(USDAParser.Handler.class);
        when(handler.arrayAttribute(anyString(), anyString(), anyBoolean())).thenReturn(first, second);

        parse(layer.build(), handler);

        verify(first, times(ELEMENTS)).number(anyFloat());
        verify(second, times(reused ? 0 : ELEMENTS)).number(anyFloat());
        verify(second).end(any());
    }

    /**
     * Checks parse: does not add the path to an error of the handler that already tells it.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenTheHandlerFails_tellsThePathOnce() throws Exception {
        final var layer = prim("x");
        layer.spec(ATTRIBUTE, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue("float"));
        final var named = new GeometryDataException("Prim /a: wrong");
        final var handler = mock(USDAParser.Handler.class);
        doThrow(named).when(handler).attribute(anyString(), anyString(), anyBoolean(), any(), any());

        final var e = assertThrows(GeometryDataException.class, () -> parse(layer.build(), handler));

        assertSame(named, e);
    }

    /**
     * Checks parse: adds the path of the prim to an error when it ends.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenThePrimCannotBeEnded_tellsItsPath() throws Exception {
        final var handler = mock(USDAParser.Handler.class);
        doThrow(new GeometryDataException("wrong")).when(handler).endPrim();

        final var e = assertThrows(GeometryDataException.class, () -> parse(prim().build(), handler));

        assertEquals("wrong (prim /a)", e.getMessage());
    }

    /**
     * Checks parse: tells a progress that never decreases and ends at the length of the layer.
     *
     * @throws Exception if the test cannot be run.
     */
    @Test
    void parse_whenALayer_tellsIncreasingProgress() throws Exception {
        final var file = TestFiles.get(FOLDER + "usdcat-skinned-morphed.usdc").toPath();
        final var progress = new ArrayList<Long>();
        try (var input = input(file)) {
            new USDCParser(input, mock(USDAParser.Handler.class, answer(new ArrayList<>())), progress::add).parse();
        }

        assertEquals(progress.stream().sorted().toList(), progress);
        assertEquals(Files.size(file), progress.getLast());
        assertTrue(progress.getFirst() < progress.getLast());
    }

    /**
     * Builds a layer whose only prim is {@code /a}.
     *
     * @param properties names of its properties.
     * @return the layer.
     */
    private static USDCTestLayer prim(final String... properties) {
        final var layer = new USDCTestLayer();
        layer.spec("/", USDCStructure.SPEC_PSEUDO_ROOT, "primChildren", layer.tokenVector("a"));
        layer.prim("/a", "properties", layer.tokenVector(properties));
        return layer;
    }

    /**
     * Builds a layer whose prim has an attribute with a sample.
     *
     * @param type  type of the attribute.
     * @param name  name.
     * @param value gives the representation of the sample.
     * @return the layer.
     */
    private static USDCTestLayer samples(final String type, final String name,
                                         final ToLongFunction<USDCTestLayer> value) {
        final var layer = prim(name);
        layer.spec("/a." + name, USDCStructure.SPEC_ATTRIBUTE, "typeName", layer.tokenValue(type), "timeSamples",
                layer.timeSamples(new double[]{1.0}, value.applyAsLong(layer)));
        return layer;
    }

    /**
     * Checks that a layer fails when every sample is read.
     *
     * @param message part of the message.
     * @param layer   layer.
     */
    private void assertFails(final String message, final USDCTestLayer layer) {
        final var bytes = layer.build();
        final var e = assertThrows(GeometryDataException.class, () -> crateCalls(bytes));
        assertTrue(e.getMessage().contains(message), e.getMessage());
    }

    /**
     * Checks that a layer makes the calls of a text.
     *
     * @param text  text of the layer, without its header.
     * @param layer layer.
     * @throws Exception if a parser fails.
     */
    private void assertSameCalls(final String text, final USDCTestLayer layer) throws Exception {
        final var expected = textCalls(("#usda 1.0\n" + text).getBytes(StandardCharsets.UTF_8));

        assertEquals(String.join("\n", expected), String.join("\n", crateCalls(layer.build())));
    }

    /**
     * Gets the calls that the text parser makes.
     *
     * @param text bytes of the text.
     * @return calls.
     * @throws IOException           never.
     * @throws GeometryDataException if the text is not accepted.
     */
    private static List<String> textCalls(final byte[] text) throws IOException, GeometryDataException {
        final var calls = new ArrayList<String>();
        new USDAParser(new ByteArrayInputStream(text), mock(USDAParser.Handler.class, answer(calls))).parse();
        return sortLayerMetadata(calls);
    }

    /**
     * Gets the calls that the crate parser makes.
     *
     * @param bytes bytes of the layer.
     * @return calls.
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if the layer is not accepted.
     */
    private List<String> crateCalls(final byte[] bytes) throws IOException, GeometryDataException {
        final var calls = new ArrayList<String>();
        parse(bytes, mock(USDAParser.Handler.class, answer(calls)));
        return sortLayerMetadata(calls);
    }

    /**
     * Parses a layer.
     *
     * @param bytes   bytes of the layer.
     * @param handler handler.
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if the layer is not accepted.
     */
    private void parse(final byte[] bytes, final USDAParser.Handler handler)
            throws IOException, GeometryDataException {
        parse(bytes, handler, USDCParser.MIN_HEAP_NUMBERS);
    }

    /**
     * Parses a layer with a limit of numbers in the heap.
     *
     * @param bytes   bytes of the layer.
     * @param handler handler.
     * @param limit   limit.
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if the layer is not accepted.
     */
    private void parse(final byte[] bytes, final USDAParser.Handler handler, final long limit)
            throws IOException, GeometryDataException {
        final var file = Files.write(folder.resolve("layer.usdc"), bytes);
        try (var input = input(file)) {
            new USDCParser(input, handler, position -> {
            }, limit).parse();
        }
    }

    /**
     * Opens a file.
     *
     * @param file file.
     * @return its bytes.
     * @throws IOException if it cannot be opened.
     */
    private static USDCInput input(final Path file) throws IOException, GeometryDataException {
        final var channel = FileChannel.open(file, StandardOpenOption.READ);
        return new USDCInput(channel, 0, channel.size());
    }

    /**
     * Sorts the calls of the metadata of the layer, whose order does not matter.
     *
     * @param calls calls.
     * @return the calls.
     */
    private static List<String> sortLayerMetadata(final List<String> calls) {
        var end = 0;
        while (end < calls.size() && calls.get(end).startsWith(LAYER_METADATA)) {
            end++;
        }
        Collections.sort(calls.subList(0, end));
        return calls;
    }

    /**
     * Removes what depends on how the statements of a text are written, and not on the layer: a line that only
     * declares a custom attribute before its samples, which a binary layer cannot tell apart from its absence, and
     * the order of the statements that edit the list of a relationship, which a binary layer does not keep.
     *
     * @param calls calls.
     * @return new list of calls.
     */
    private static List<String> canonicalStatements(final List<String> calls) {
        final var result = new ArrayList<String>();
        for (var i = 0; i < calls.size(); i++) {
            final var call = calls.get(i);
            final var bare = call.startsWith("attribute ") && call.endsWith(" null {}") && i + 1 < calls.size()
                    && call.replaceFirst("^attribute", "timeSamples").startsWith(calls.get(i + 1) + " ");
            if (!bare) {
                result.add(call);
            }
        }
        var start = 0;
        while (start < result.size()) {
            var end = start + 1;
            if (result.get(start).startsWith("relationship ")) {
                final var prefix = result.get(start).substring(0, result.get(start).indexOf('['));
                while (end < result.size() && result.get(end).startsWith(prefix)) {
                    end++;
                }
                Collections.sort(result.subList(start, end));
            }
            start = end;
        }
        return result;
    }

    /**
     * Creates the answer of a handler or a sink that records its calls.
     *
     * @param calls list where the calls are added.
     * @return the answer.
     */
    private static Answer<Object> answer(final List<String> calls) {
        return new Answer<>() {
            @Override
            public Object answer(final InvocationOnMock invocation) {
                final var method = invocation.getMethod().getName();
                if ("isInHeap".equals(method) || "isArraySkipped".equals(method)) {
                    return false;
                }
                if ("staged".equals(method) || "reuse".equals(method)) {
                    // text has no shared arrays, so its parser does not ask for them
                    return "reuse".equals(method) ? false : null;
                }
                final var line = new StringBuilder("integer".equals(method) ? "number" : method);
                for (final var argument : invocation.getArguments()) {
                    line.append(' ').append(canonical(argument));
                }
                calls.add(line.toString());
                return switch (method) {
                    case "arrayAttribute" -> mock(USDAParser.ArraySink.class, this);
                    case "timeSamples" -> mock(USDAParser.TimeSampleSink.class, this);
                    default -> null;
                };
            }
        };
    }

    /**
     * Gets a text that is equal for values that only differ in the Java type of their numbers, in the method that
     * gives them or in the order of the entries of their maps.
     *
     * @param value value.
     * @return text.
     */
    private static Object canonical(final Object value) {
        if (value instanceof Float number) {
            return Double.parseDouble(Float.toString(number));
        }
        if (value instanceof Number number) {
            return number.doubleValue();
        }
        if (value instanceof List<?> list) {
            return list.stream().map(USDCParserTest::canonical).toList();
        }
        if (value instanceof Map<?, ?> map) {
            final var result = new TreeMap<String, Object>();
            map.forEach((key, element) -> result.put((String) key, canonical(element)));
            return result;
        }
        return value instanceof String text ? "'" + text + "'" : String.valueOf(value);
    }
}
