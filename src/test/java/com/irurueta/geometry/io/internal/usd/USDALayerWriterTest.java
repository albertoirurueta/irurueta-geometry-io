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
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.AdditionalMatchers.gt;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link USDALayerWriter} and the stack of paths of {@link USDLayerWriter}.
 */
class USDALayerWriterTest {

    /**
     * Header written by {@link USDALayerWriter#begin(String, double, USDUpAxis)} with the values used by
     * {@link #inPrim(Scene)}.
     */
    private static final String HEADER = """
            #usda 1.0
            (
                defaultPrim = "Root"
                metersPerUnit = 1
                upAxis = "Y"
            )
            """;

    /**
     * Start of the prim opened by {@link #inPrim(Scene)}.
     */
    private static final String PRIM_START = "\ndef Mesh \"m\"\n{\n";

    /**
     * End of the prim opened by {@link #inPrim(Scene)}.
     */
    private static final String PRIM_END = "}\n";

    /**
     * Unit of the scene that is not an integer.
     */
    private static final double SMALL_UNIT = 0.01;

    /**
     * Number of paths recorded in the test of nested prims.
     */
    private static final int PATHS = 4;

    /**
     * Number of floats of a tuple.
     */
    private static final int TUPLE = 3;

    /**
     * Number of floats of two tuples.
     */
    private static final int TWO_TUPLES = 6;

    /**
     * Number of values written of an array that has one more.
     */
    private static final int PARTIAL_COUNT = 4;

    /**
     * Number of corners of a face.
     */
    private static final int FACE_SIZE = 3;

    /**
     * Y component of a translation.
     */
    private static final double TRANSLATION_Y = 3.5;

    /**
     * Z component of a translation.
     */
    private static final double TRANSLATION_Z = -4.0;

    /**
     * Negative integer value.
     */
    private static final int INT_VALUE = -42;

    /**
     * Float that is not exact in binary.
     */
    private static final float TENTH = 0.1f;

    /**
     * Float without fractional part.
     */
    private static final float WHOLE = 3.0f;

    /**
     * Negative zero.
     */
    private static final float NEGATIVE_ZERO = -0.0f;

    /**
     * Float that is written with an exponent.
     */
    private static final float LARGE_FLOAT = 1.0e10f;

    /**
     * Double that is written with an exponent.
     */
    private static final double TINY_DOUBLE = 1.0e-5;

    /**
     * Small size of the buffer of bytes.
     */
    private static final int SMALL_BUFFER = 16;

    /**
     * Number of values of the large array.
     */
    private static final int LARGE_COUNT = 1000000;

    /**
     * Number of different values of the large array.
     */
    private static final int LARGE_PERIOD = 10;

    /**
     * Number of constant values.
     */
    private static final int CONSTANT_COUNT = 5;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_SIZE = 16;

    /**
     * Checks the text of an empty layer and its metadata.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void begin_whenUpAxisZAndSmallUnit_writesMetadata() throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        final var writer = new USDALayerWriter(out);

        writer.begin("Root", SMALL_UNIT, USDUpAxis.Z);
        writer.end();

        assertEquals("""
                #usda 1.0
                (
                    defaultPrim = "Root"
                    metersPerUnit = 0.01
                    upAxis = "Z"
                )
                """, out.toString(StandardCharsets.UTF_8));
    }

    /**
     * Checks the header of a layer with a unit of one meter.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void begin_whenUnitIsOne_writesIntegerWithoutFraction() throws IOException, GeometryDataException {
        assertEquals(HEADER, layer(writer -> {
        }));
    }

    /**
     * Checks that a unit that is not finite is rejected.
     */
    @Test
    void begin_whenUnitIsNotFinite_throwsGeometryDataException() {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());

        assertThrows(GeometryDataException.class, () -> writer.begin("Root", Double.NaN, USDUpAxis.Y));
    }

    /**
     * Checks that a unit that is not positive is rejected.
     */
    @Test
    void begin_whenUnitIsNotPositive_throwsIllegalArgumentException() {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.begin("Root", 0.0, USDUpAxis.Y));
    }

    /**
     * Checks that a default prim that is not an identifier is rejected.
     */
    @Test
    void begin_whenDefaultPrimIsInvalid_throwsIllegalArgumentException() {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.begin("1 Root", 1.0, USDUpAxis.Y));
    }

    /**
     * Checks that a layer cannot be started twice.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void begin_whenCalledTwice_throwsIllegalStateException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(IllegalStateException.class, () -> writer.begin("Root", 1.0, USDUpAxis.Y));
    }

    /**
     * Checks that nothing can be written before the layer is started.
     */
    @Test
    void beginPrim_whenLayerIsNotStarted_throwsIllegalStateException() {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());

        assertThrows(IllegalStateException.class,
                () -> writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE));
    }

    /**
     * Checks that nothing can be written after the layer is ended.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void relationship_whenLayerIsEnded_throwsIllegalStateException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);
        writer.end();

        assertThrows(IllegalStateException.class, () -> writer.relationship("material:binding", "/Root/M"));
    }

    /**
     * Checks a prim without metadata.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void beginPrim_whenNoOptions_writesDefAndBraces() throws IOException, GeometryDataException {
        final var text = layer(writer -> {
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);
            writer.endPrim();
        });

        assertEquals(HEADER + "\ndef Mesh \"m\"\n{\n}\n", text);
    }

    /**
     * Checks that null options are the same as no options.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void beginPrim_whenOptionsAreNull_writesDefAndBraces() throws IOException, GeometryDataException {
        final var text = layer(writer -> {
            writer.beginPrim("Mesh", "m", null);
            writer.endPrim();
        });

        assertEquals(HEADER + "\ndef Mesh \"m\"\n{\n}\n", text);
    }

    /**
     * Checks the metadata of a prim.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void beginPrim_whenAllOptions_writesMetadata() throws IOException, GeometryDataException {
        final var options = new USDLayerWriter.PrimOptions("component", "My \"Root\"",
                List.of("MaterialBindingAPI", "Other"));

        final var text = layer(writer -> {
            writer.beginPrim("Xform", "Root", options);
            writer.endPrim();
        });

        assertEquals(HEADER + """

                def Xform "Root" (
                    kind = "component"
                    displayName = "My \\"Root\\""
                    prepend apiSchemas = ["MaterialBindingAPI", "Other"]
                )
                {
                }
                """, text);
    }

    /**
     * Checks a prim that only has a display name.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void beginPrim_whenOnlyDisplayName_writesOnlyThatMetadata() throws IOException, GeometryDataException {
        final var options = new USDLayerWriter.PrimOptions(null, "n", null);

        final var text = layer(writer -> {
            writer.beginPrim("Scope", "s", options);
            writer.endPrim();
        });

        assertEquals(HEADER + """

                def Scope "s" (
                    displayName = "n"
                )
                {
                }
                """, text);
    }

    /**
     * Checks nested prims, their indentation and their paths.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void beginPrim_whenNested_indentsAndTracksPaths() throws IOException, GeometryDataException {
        final var paths = new String[PATHS];
        final var text = layer(writer -> {
            paths[0] = writer.getCurrentPath();
            writer.beginPrim("Xform", "Root", USDLayerWriter.PrimOptions.NONE);
            writer.beginPrim("Mesh", "a", USDLayerWriter.PrimOptions.NONE);
            writer.attribute("int", "x", false, 1);
            paths[1] = writer.getCurrentPath();
            assertEquals(2, writer.getDepth());
            writer.endPrim();
            writer.beginPrim("Mesh", "b", USDLayerWriter.PrimOptions.NONE);
            paths[2] = writer.getCurrentPath();
            writer.endPrim();
            paths[3] = writer.getCurrentPath();
            writer.endPrim();
        });

        assertEquals(HEADER + """

                def Xform "Root"
                {

                    def Mesh "a"
                    {
                        int x = 1
                    }

                    def Mesh "b"
                    {
                    }
                }
                """, text);
        assertEquals("/", paths[0]);
        assertEquals("/Root/a", paths[1]);
        assertEquals("/Root/b", paths[2]);
        assertEquals("/Root", paths[3]);
    }

    /**
     * Checks that a prim name must be an identifier.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void beginPrim_whenNameIsInvalid_throwsIllegalArgumentException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(IllegalArgumentException.class,
                () -> writer.beginPrim("Mesh", "a b", USDLayerWriter.PrimOptions.NONE));
        assertThrows(IllegalArgumentException.class,
                () -> writer.beginPrim("Mesh", "", USDLayerWriter.PrimOptions.NONE));
        assertThrows(IllegalArgumentException.class,
                () -> writer.beginPrim("Mesh", null, USDLayerWriter.PrimOptions.NONE));
        assertThrows(IllegalArgumentException.class,
                () -> writer.beginPrim("Mesh", "1a", USDLayerWriter.PrimOptions.NONE));
        assertThrows(IllegalArgumentException.class,
                () -> writer.beginPrim("Me\"sh", "a", USDLayerWriter.PrimOptions.NONE));
    }

    /**
     * Checks that closing a prim that is not open is rejected.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void endPrim_whenNoPrimIsOpen_throwsIllegalStateException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(IllegalStateException.class, writer::endPrim);
    }

    /**
     * Checks the scalars.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenScalars_writesLiterals() throws IOException, GeometryDataException {
        final var text = inPrim(writer -> {
            writer.attribute("bool", "flag", false, true);
            writer.attribute("bool", "off", false, false);
            writer.attribute("int", "n", false, INT_VALUE);
            writer.attribute("int64", "big", false, Long.MIN_VALUE);
            writer.attribute("float", "f", false, TENTH);
            writer.attribute("float", "whole", false, WHOLE);
            writer.attribute("float", "negativeZero", false, NEGATIVE_ZERO);
            writer.attribute("float", "large", false, LARGE_FLOAT);
            writer.attribute("double", "d", false, TINY_DOUBLE);
            writer.attribute("double", "third", false, 1.0 / 3.0);
            writer.attribute("token", "subdivisionScheme", true, "none");
        });

        assertEquals("""
                    bool flag = 1
                    bool off = 0
                    int n = -42
                    int64 big = -9223372036854775808
                    float f = 0.1
                    float whole = 3
                    float negativeZero = -0
                    float large = 1.0E10
                    double d = 1.0E-5
                    double third = 0.3333333333333333
                    uniform token subdivisionScheme = "none"
                """, text);
    }

    /**
     * Checks the escapes of strings and asset paths.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenStringsAndAssets_escapesThem() throws IOException, GeometryDataException {
        final var text = inPrim(writer -> {
            writer.attribute("string", "s", false, "a\"b\\c\nd\te\u0001");
            writer.attribute("string", "unicode", false, "caf\u00e9 \u20ac \ud83d\ude00");
            writer.attribute("string", "unpaired", false, "x\ud800y");
            writer.attribute("asset", "file", true, "textures/a.png");
            writer.attribute("asset", "at", true, "textures/a@b.png");
            writer.attribute("asset", "triple", true, "a@@@b");
        });

        assertEquals("""
                    string s = "a\\"b\\\\c\\nd\\te\\x01"
                    string unicode = "caf\u00e9 \u20ac \ud83d\ude00"
                    string unpaired = "x\ufffdy"
                    uniform asset file = @textures/a.png@
                    uniform asset at = @@@textures/a@b.png@@@
                    uniform asset triple = @@@a\\@@@b@@@
                """, text);
    }

    /**
     * Checks the encoding of the output as UTF-8.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenNonAsciiText_writesUtf8() throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        final var writer = new USDALayerWriter(out);
        writer.begin("Root", 1.0, USDUpAxis.Y);
        writer.attribute("string", "s", false, "\u00e9\u20ac\ud83d\ude00");
        writer.end();

        final var bytes = out.toByteArray();
        final var expected = "string s = \"\u00e9\u20ac\ud83d\ude00\"\n".getBytes(StandardCharsets.UTF_8);
        final var tail = java.util.Arrays.copyOfRange(bytes, bytes.length - expected.length, bytes.length);
        assertEquals(new String(expected, StandardCharsets.UTF_8), new String(tail, StandardCharsets.UTF_8));
        assertEquals(2 + 3 + 4, expected.length - "string s = \"\"\n".length());
    }

    /**
     * Checks tuples and matrices.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenTuples_writesParentheses() throws IOException, GeometryDataException {
        final var matrix = new double[MATRIX_SIZE];
        matrix[0] = 1.0;
        matrix[5] = 1.0;
        matrix[10] = 1.0;
        matrix[12] = 2.0;
        matrix[13] = TRANSLATION_Y;
        matrix[14] = TRANSLATION_Z;
        matrix[15] = 1.0;

        final var text = inPrim(writer -> {
            writer.attribute("float3", "v", false, new float[]{1.0f, 2.5f, -3.0f});
            writer.attribute("color3f", "c", false, new float[]{0.5f, 0.25f, 1.0f});
            writer.attribute("double3", "d", false, new double[]{1.0, 2.0, 3.0});
            writer.attribute("matrix4d", "xformOp:transform", false, matrix);
        });

        assertEquals("""
                    float3 v = (1, 2.5, -3)
                    color3f c = (0.5, 0.25, 1)
                    double3 d = (1, 2, 3)
                    matrix4d xformOp:transform = ((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (2, 3.5, -4, 1))
                """, text);
    }

    /**
     * Checks small arrays.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenSmallArrays_writesBrackets() throws IOException, GeometryDataException {
        final var text = inPrim(writer -> {
            writer.attribute("token[]", "xformOpOrder", true, new String[]{"xformOp:transform"});
            writer.attribute("int[]", "i", false, new int[]{1, -2, 3});
            writer.attribute("int[]", "empty", false, new int[0]);
            writer.attribute("float[]", "f", false, new float[]{0.5f, 2.0f});
            writer.attribute("float2[]", "uv", false, new float[]{0.0f, 1.0f, 1.0f, 0.0f});
            writer.attribute("double[]", "d", false, new double[]{0.25});
            writer.attribute("asset[]", "a", false, new String[]{"a.png", "b.png"});
        });

        assertEquals("""
                    uniform token[] xformOpOrder = ["xformOp:transform"]
                    int[] i = [1, -2, 3]
                    int[] empty = []
                    float[] f = [0.5, 2]
                    float2[] uv = [(0, 1), (1, 0)]
                    double[] d = [0.25]
                    asset[] a = [@a.png@, @b.png@]
                """, text);
    }

    /**
     * Checks that wrong values are rejected.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenValueDoesNotFit_throwsIllegalArgumentException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float", "x", false, new Object()));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float", "x", false, null));
        assertThrows(IllegalArgumentException.class,
                () -> writer.attribute("float3", "x", false, new float[]{1.0f, 2.0f}));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float[]", "x", false, "text"));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float[]", "x", false, null));
        assertThrows(IllegalArgumentException.class,
                () -> writer.attribute("float3[]", "x", false, new float[]{1.0f, 2.0f}));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float", "bad name", false, 1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("floa t", "x", false, 1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float", "a::b", false, 1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float", "a:", false, 1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.attribute("float", "x[]y", false, 1.0f));
    }

    /**
     * Checks that values that are not finite are rejected, in every kind of number.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void attribute_whenNumberIsNotFinite_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(GeometryDataException.class, () -> writer.attribute("float", "x", false, Float.NaN));
        assertThrows(GeometryDataException.class,
                () -> writer.attribute("float", "x", false, Float.POSITIVE_INFINITY));
        assertThrows(GeometryDataException.class,
                () -> writer.attribute("double", "x", false, Double.NEGATIVE_INFINITY));
        assertThrows(GeometryDataException.class,
                () -> writer.attribute("double3", "x", false, new double[]{0.0, Double.NaN, 0.0}));
    }

    /**
     * Checks an array of floats with tuples and interpolation.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void floatArray_whenTuplesAndInterpolation_writesGroupsAndMetadata() throws IOException, GeometryDataException {
        final var values = new float[]{0.0f, 0.0f, 0.0f, 1.0f, 2.5f, -1.0f, 99.0f};

        final var text = inPrim(writer -> {
            writer.floatArray("point3f[]", "points", TUPLE, values, TWO_TUPLES, null);
            writer.floatArray("normal3f[]", "normals", TUPLE, values, TUPLE, "vertex");
            writer.floatArray("float[]", "widths", 1, values, 2, "constant");
            writer.floatArray("float3[]", "extent", TUPLE, values, 0, null);
        });

        assertEquals("""
                    point3f[] points = [(0, 0, 0), (1, 2.5, -1)]
                    normal3f[] normals = [(0, 0, 0)] (interpolation = "vertex")
                    float[] widths = [0, 0] (interpolation = "constant")
                    float3[] extent = []
                """, text);
    }

    /**
     * Checks that the count and the tuple size of an array of floats are validated.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void floatArray_whenCountIsInvalid_throwsIllegalArgumentException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);
        final var values = new float[]{1.0f, 2.0f, 3.0f};

        assertThrows(IllegalArgumentException.class,
                () -> writer.floatArray("point3f[]", "points", TUPLE, values, 2, null));
        assertThrows(IllegalArgumentException.class,
                () -> writer.floatArray("point3f[]", "points", TUPLE, values, TWO_TUPLES, null));
        assertThrows(IllegalArgumentException.class,
                () -> writer.floatArray("point3f[]", "points", TUPLE, values, -TUPLE, null));
        assertThrows(IllegalArgumentException.class,
                () -> writer.floatArray("point3f[]", "points", 0, values, TUPLE, null));
    }

    /**
     * Checks that an array of floats with a value that is not finite is rejected.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void floatArray_whenValueIsNotFinite_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);
        final var values = new float[]{1.0f, Float.NaN, 3.0f};

        assertThrows(GeometryDataException.class, () -> writer.floatArray("float[]", "w", 1, values, TUPLE, null));
    }

    /**
     * Checks an array of {@code int}.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void intArray_whenCountIsLessThanLength_writesOnlyCount() throws IOException, GeometryDataException {
        final var values = new int[]{0, 1, 2, -3, 4};

        final var text = inPrim(writer -> {
            writer.intArray("faceVertexIndices", values, PARTIAL_COUNT);
            writer.intArray("empty", values, 0);
        });

        assertEquals("""
                    int[] faceVertexIndices = [0, 1, 2, -3]
                    int[] empty = []
                """, text);
    }

    /**
     * Checks that the count of an array of {@code int} is validated.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void intArray_whenCountIsInvalid_throwsIllegalArgumentException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);
        final var values = new int[]{1};

        assertThrows(IllegalArgumentException.class, () -> writer.intArray("a", values, 2));
        assertThrows(IllegalArgumentException.class, () -> writer.intArray("a", values, -1));
    }

    /**
     * Checks an array of equal values.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void constantIntArray_whenCountIsPositive_repeatsValue() throws IOException, GeometryDataException {
        final var text = inPrim(writer -> {
            writer.constantIntArray("faceVertexCounts", FACE_SIZE, CONSTANT_COUNT);
            writer.constantIntArray("curveVertexCounts", 2, 1);
            writer.constantIntArray("empty", FACE_SIZE, 0);
        });

        assertEquals("""
                    int[] faceVertexCounts = [3, 3, 3, 3, 3]
                    int[] curveVertexCounts = [2]
                    int[] empty = []
                """, text);
    }

    /**
     * Checks that a negative count of equal values is rejected.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void constantIntArray_whenCountIsNegative_throwsIllegalArgumentException()
            throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(IllegalArgumentException.class, () -> writer.constantIntArray("a", FACE_SIZE, -1));
    }

    /**
     * Checks connections and relationships.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void connectionAndRelationship_whenValidPaths_writeTargets() throws IOException, GeometryDataException {
        final var text = inPrim(writer -> {
            writer.connection("token", "outputs:surface", "/Root/Mat/Shader.outputs:surface");
            writer.relationship("material:binding", "/Root/Mat");
        });

        assertEquals("""
                    token outputs:surface.connect = </Root/Mat/Shader.outputs:surface>
                    rel material:binding = </Root/Mat>
                """, text);
    }

    /**
     * Checks that an attribute without value is declared, and that invalid names are rejected.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void declaration_whenTypeAndName_writesAttributeWithoutValue() throws IOException, GeometryDataException {
        final var text = inPrim(writer -> writer.declaration("float3", "outputs:rgb"));

        assertEquals("""
                    float3 outputs:rgb
                """, text);

        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);
        assertThrows(IllegalArgumentException.class, () -> writer.declaration("float3", "a b"));
        assertThrows(IllegalArgumentException.class, () -> writer.declaration("a b", "x"));
    }

    /**
     * Checks that a path with characters that cannot be written is rejected.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void relationship_whenPathIsInvalid_throwsIllegalArgumentException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);

        assertThrows(IllegalArgumentException.class, () -> writer.relationship("r", ""));
        assertThrows(IllegalArgumentException.class, () -> writer.relationship("r", null));
        assertThrows(IllegalArgumentException.class, () -> writer.relationship("r", "/a b"));
        assertThrows(IllegalArgumentException.class, () -> writer.relationship("r", "/a>"));
        assertThrows(IllegalArgumentException.class, () -> writer.connection("token", "c", "<x"));
    }

    /**
     * Checks that the layer cannot be ended while a prim is open.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void end_whenPrimIsOpen_throwsIllegalStateException() throws IOException, GeometryDataException {
        final var writer = new USDALayerWriter(new ByteArrayOutputStream());
        writer.begin("Root", 1.0, USDUpAxis.Y);
        writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);

        assertThrows(IllegalStateException.class, writer::end);
    }

    /**
     * Checks that the length counts buffered bytes, and equals the bytes written at the end.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void getLength_whenWriting_countsBufferedAndFlushedBytes() throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        final var writer = new USDALayerWriter(out, SMALL_BUFFER);
        assertEquals(0L, writer.getLength());

        writer.begin("Root", 1.0, USDUpAxis.Y);
        assertEquals(HEADER.length(), writer.getLength());

        writer.attribute("string", "s", false, "\u00e9");
        writer.end();

        assertEquals(out.size(), writer.getLength());
        assertEquals(HEADER.length() + "string s = \"\u00e9\"\n".getBytes(StandardCharsets.UTF_8).length,
                writer.getLength());
    }

    /**
     * Checks that the output is never closed and that closing flushes what is buffered.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void close_whenBytesAreBuffered_flushesWithoutClosingOutput() throws IOException, GeometryDataException {
        final var out = spy(new ByteArrayOutputStream());
        final var writer = new USDALayerWriter(out);
        writer.begin("Root", 1.0, USDUpAxis.Y);
        assertEquals(0, out.size());

        writer.close();
        writer.close();

        assertEquals(HEADER, out.toString(StandardCharsets.UTF_8));
        verify(out, never()).close();
    }

    /**
     * Checks that a buffer too small is rejected.
     */
    @Test
    void constructor_whenBufferIsTooSmall_throwsIllegalArgumentException() {
        final var out = new ByteArrayOutputStream();

        assertThrows(IllegalArgumentException.class, () -> new USDALayerWriter(out, 1));
    }

    /**
     * Checks an array of one million values through a very small buffer, which is flushed many times and never
     * written in blocks larger than itself.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void floatArray_whenOneMillionValuesAndSmallBuffer_streamsWholeArray() throws IOException, GeometryDataException {
        final var values = new float[LARGE_COUNT];
        final var expected = new StringBuilder("float[] big = [");
        for (var i = 0; i < LARGE_COUNT; i++) {
            values[i] = i % LARGE_PERIOD;
            if (i > 0) {
                expected.append(", ");
            }
            expected.append(i % LARGE_PERIOD);
        }
        expected.append("]\n");
        final var out = spy(new ByteArrayOutputStream());
        final var writer = new USDALayerWriter(out, SMALL_BUFFER);

        writer.begin("Root", 1.0, USDUpAxis.Y);
        writer.floatArray("float[]", "big", 1, values, LARGE_COUNT, null);
        writer.end();

        final var text = out.toString(StandardCharsets.UTF_8);
        assertEquals(HEADER + expected, text);
        assertEquals(text.length(), writer.getLength());
        verify(out, never()).write(any(byte[].class), anyInt(), gt(SMALL_BUFFER));
    }

    /**
     * Checks a large array of equal values through a small buffer.
     *
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    @Test
    void constantIntArray_whenOneMillionValuesAndSmallBuffer_streamsWholeArray()
            throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        final var writer = new USDALayerWriter(out, SMALL_BUFFER);

        writer.begin("Root", 1.0, USDUpAxis.Y);
        writer.constantIntArray("faceVertexCounts", FACE_SIZE, LARGE_COUNT);
        writer.end();

        final var expectedLength = HEADER.length() + "int[] faceVertexCounts = [".length()
                + LARGE_COUNT * "3".length() + (LARGE_COUNT - 1L) * ", ".length() + "]\n".length();
        assertEquals(expectedLength, writer.getLength());
        assertEquals(expectedLength, out.size());
    }

    /**
     * Writes a layer whose metadata is the one of {@link #HEADER} and returns its text.
     *
     * @param scene scene written between {@code begin} and {@code end}.
     * @return text of the layer.
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    private static String layer(final Scene scene) throws IOException, GeometryDataException {
        final var out = new ByteArrayOutputStream();
        final var writer = new USDALayerWriter(out);
        writer.begin("Root", 1.0, USDUpAxis.Y);
        scene.write(writer);
        writer.end();
        writer.close();
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes the body of one prim and returns the text that follows the header, without the lines of the prim.
     *
     * @param scene scene written inside a {@code Mesh} named {@code m}.
     * @return text of the properties of the prim.
     * @throws IOException           if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
     */
    private static String inPrim(final Scene scene) throws IOException, GeometryDataException {
        final var text = layer(writer -> {
            writer.beginPrim("Mesh", "m", USDLayerWriter.PrimOptions.NONE);
            scene.write(writer);
            writer.endPrim();
        });
        assertTrue(text.startsWith(HEADER + PRIM_START));
        assertTrue(text.endsWith(PRIM_END));
        return text.substring((HEADER + PRIM_START).length(), text.length() - PRIM_END.length());
    }

    /**
     * Scene that is written in the tests.
     */
    @FunctionalInterface
    private interface Scene {

        /**
         * Writes the scene.
         *
         * @param writer writer of the layer.
         * @throws IOException     if the layer cannot be written.
     * @throws GeometryDataException if a value is not finite.
         */
        void write(USDALayerWriter writer) throws IOException, GeometryDataException;
    }
}
