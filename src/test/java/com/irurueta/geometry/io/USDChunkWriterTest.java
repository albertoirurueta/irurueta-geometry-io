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
package com.irurueta.geometry.io;

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.usd.USDALayerWriter;
import com.irurueta.geometry.io.internal.usd.USDFormat;
import com.irurueta.geometry.io.internal.usd.USDLayerWriter;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Set;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDChunkWriter}. The chunks are written through a {@link USDALayerWriter}, so the expected values
 * are the text of the prims.
 */
class USDChunkWriterTest {

    /**
     * Start of the layer and of its root prim, as written by {@link #body(Scene)}.
     */
    private static final String START = """
            #usda 1.0
            (
                defaultPrim = "Root"
                metersPerUnit = 1
                upAxis = "Y"
            )

            def Xform "Root" (
                kind = "component"
            )
            {
            """;

    /**
     * End of the root prim.
     */
    private static final String END = "}\n";

    /**
     * Path of a material.
     */
    private static final String MATERIAL_PATH = "/Root/Materials/Wood";

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX = 4;

    /**
     * Width set in the tests.
     */
    private static final float WIDTH = 0.25f;

    /**
     * Number of chunks with the same name.
     */
    private static final int REPEATED = 3;

    /**
     * Translation along X.
     */
    private static final double TRANSLATION_X = 5.0;

    /**
     * Scale along Y.
     */
    private static final double SCALE_Y = 2.0;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int WITH_ALPHA = 4;

    /**
     * Number of components of a grey colour with alpha.
     */
    private static final int GREY_ALPHA = 2;

    /**
     * Number of components of an extra attribute that cannot be written.
     */
    private static final int TOO_MANY = 5;

    /**
     * Mid level of an 8-bit component.
     */
    private static final short MID_LEVEL = 128;

    /**
     * Highest level of an 8-bit component.
     */
    private static final short MAX_LEVEL = 255;

    /**
     * Number of components of an RGB color.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Checks the default width and its setter.
     *
     * @throws Exception never happens.
     */
    @Test
    void setWidth_whenValid_changesWidth() throws Exception {
        final var writer = writerOf();
        assertEquals(USDChunkWriter.DEFAULT_WIDTH, writer.getWidth());

        writer.setWidth(WIDTH);

        assertEquals(WIDTH, writer.getWidth());
    }

    /**
     * A width that is not positive and finite is rejected.
     */
    @Test
    void setWidth_whenNotPositiveOrNotFinite_throwsIllegalArgumentException() {
        final var writer = writerOf();

        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(0.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(-1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(Float.POSITIVE_INFINITY));
        assertEquals(USDChunkWriter.DEFAULT_WIDTH, writer.getWidth());
    }

    /**
     * A chunk of triangles with indices, normals, two sets of texture coordinates, a material and a double side.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTrianglesWithIndices_writesMesh() throws Exception {
        final var chunk = triangle();
        chunk.setIndicesData(new int[]{0, 1, 2, 2, 1, 0});
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 0.5f});
        chunk.setSecondTextureCoordinatesData(new float[]{0.25f, 0.25f, 1, 1, 0, 1});
        chunk.setName("tri");
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = write(chunk, MATERIAL_PATH, true, lost);

        assertEquals("""

                    def Mesh "tri" (
                        prepend apiSchemas = ["MaterialBindingAPI"]
                    )
                    {
                        int[] faceVertexCounts = [3, 3]
                        int[] faceVertexIndices = [0, 1, 2, 2, 1, 0]
                        uniform token subdivisionScheme = "none"
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        float3[] extent = [(0, 0, 0), (1, 1, 0)]
                        normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)] (interpolation = "vertex")
                        texCoord2f[] primvars:st = [(0, 0), (1, 0), (0, 0.5)] (interpolation = "vertex")
                        texCoord2f[] primvars:st1 = [(0.25, 0.25), (1, 1), (0, 1)] (interpolation = "vertex")
                        uniform bool doubleSided = 1
                        rel material:binding = </Root/Materials/Wood>
                    }
                """, text);
        assertTrue(lost.isEmpty());
    }

    /**
     * A chunk of triangles without indices uses the sequence of its vertices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenTrianglesWithoutIndices_usesSequence() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertEquals("""

                    def Mesh "Mesh"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        uniform token subdivisionScheme = "none"
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        float3[] extent = [(0, 0, 0), (1, 1, 0)]
                    }
                """, text);
    }

    /**
     * A chunk of points whose indices are the sequence of the vertices is written as it is.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPointsWithSequenceIndices_writesPointsAsTheyAre() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setIndicesData(new int[]{0, 1, 2});

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertEquals("""

                    def Points "Points"
                    {
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        float3[] extent = [(0, 0, 0), (1, 1, 0)]
                        float[] widths = [0.01] (interpolation = "constant")
                    }
                """, text);
    }

    /**
     * The factors of the material multiply the colours and the opacities.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenColorFactor_multipliesColorsAndOpacities() throws Exception {
        final var chunk = triangle();
        chunk.setColorComponents(WITH_ALPHA);
        chunk.setFloatColorData(new float[]{1, 1, 1, 0.5f, 0, 1, 1, 1, 1, 0.5f, 0, 0});

        final var text = body(w -> w.writeChunk(chunk, null, false, new float[]{1.0f, 0.5f, 0.25f, 0.5f}));

        assertTrue(text.contains("primvars:displayColor = [(1, 0.5, 0.25), (0, 0.5, 0.25), (1, 0.25, 0)]"), text);
        assertTrue(text.contains("primvars:displayOpacity = [0.25, 0.5, 0]"), text);
    }

    /**
     * The factors of the material multiply colours without alpha.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenColorFactorAndNoAlpha_multipliesColors() throws Exception {
        final var chunk = triangle();
        chunk.setColorComponents(RGB_COMPONENTS);
        chunk.setColorData(new short[]{255, 255, 255, 255, 255, 255, 255, 255, 255});

        final var text = body(w -> w.writeChunk(chunk, null, false, new float[]{1.0f, 0.0f, 0.0f, 1.0f}));

        assertTrue(text.contains("primvars:displayColor = [(1, 0, 0), (1, 0, 0), (1, 0, 0)]"), text);
        assertFalse(text.contains("displayOpacity"), text);
    }

    /**
     * Only colours with an alpha that is not opaque are translucent, for both types of colours.
     */
    @Test
    void hasTranslucentColors_whenAlphaVaries_returnsExpected() {
        final var chunk = triangle();
        assertFalse(USDChunkWriter.hasTranslucentColors(chunk));

        chunk.setColorComponents(RGB_COMPONENTS);
        chunk.setColorData(new short[]{0, 0, 0, 0, 0, 0, 0, 0, 0});
        assertFalse(USDChunkWriter.hasTranslucentColors(chunk));

        chunk.setColorComponents(WITH_ALPHA);
        chunk.setColorData(new short[]{0, 0, 0, 255, 0, 0, 0, 255, 0, 0, 0, 255});
        assertFalse(USDChunkWriter.hasTranslucentColors(chunk));
        chunk.setColorData(new short[]{0, 0, 0, 255, 0, 0, 0, 255, 0, 0, 0, 254});
        assertTrue(USDChunkWriter.hasTranslucentColors(chunk));

        // the float colours are the ones that are written
        chunk.setFloatColorData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1});
        assertFalse(USDChunkWriter.hasTranslucentColors(chunk));

        chunk.setColorComponents(GREY_ALPHA);
        chunk.setFloatColorData(new float[]{0, 1, 0, 0.5f, 0, 1});
        assertTrue(USDChunkWriter.hasTranslucentColors(chunk));
    }

    /**
     * A chunk of points whose indices are not the sequence is gathered, with its attributes.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPointsWithIndices_gathersThroughThem() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setIndicesData(new int[]{2, 0, 2});
        chunk.setNormalsData(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});

        final var text = body(w -> {
            w.setWidth(WIDTH);
            w.writeChunk(chunk, null, false, null);
        });

        assertEquals("""

                    def Points "Points"
                    {
                        point3f[] points = [(0, 1, 0), (0, 0, 0), (0, 1, 0)]
                        float3[] extent = [(0, 0, 0), (0, 1, 0)]
                        float[] widths = [0.25] (interpolation = "constant")
                        normal3f[] normals = [(0, 0, 1), (1, 0, 0), (0, 0, 1)] (interpolation = "vertex")
                        texCoord2f[] primvars:st = [(0, 1), (0, 0), (0, 1)] (interpolation = "vertex")
                    }
                """, text);
    }

    /**
     * A chunk of lines without indices has two points for each segment, and loses its normals.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenLinesWithoutIndices_writesCurvesAndLosesNormals() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0});
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setPrimitiveType(PrimitiveType.LINES);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = write(chunk, null, false, lost);

        assertEquals("""

                    def BasisCurves "Lines"
                    {
                        int[] curveVertexCounts = [2, 2]
                        uniform token type = "linear"
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                        float3[] extent = [(0, 0, 0), (1, 1, 0)]
                        float[] widths = [0.01] (interpolation = "constant")
                    }
                """, text);
        assertEquals(EnumSet.of(GeometryFeature.NORMALS), lost);
    }

    /**
     * A chunk of lines with indices has the points of each segment, which can share vertices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenLinesWithIndices_expandsSegments() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.LINES);
        chunk.setIndicesData(new int[]{0, 1, 1, 2, 2, 0});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertEquals("""

                    def BasisCurves "Lines"
                    {
                        int[] curveVertexCounts = [2, 2, 2]
                        uniform token type = "linear"
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 0, 0), (0, 1, 0), (0, 1, 0), (0, 0, 0)]
                        float3[] extent = [(0, 0, 0), (1, 1, 0)]
                        float[] widths = [0.01] (interpolation = "constant")
                        texCoord2f[] primvars:st = [(0, 0), (1, 0), (1, 0), (0, 1), (0, 1), (0, 0)] \
                (interpolation = "vertex")
                    }
                """, text);
    }

    /**
     * 8-bit colours of three components are converted to linear.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRgbColors_writesLinearDisplayColor() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setColorComponents(RGB_COMPONENTS);
        chunk.setColorData(new short[]{MAX_LEVEL, 0, 0, 0, MAX_LEVEL, 0, MID_LEVEL, MID_LEVEL, MID_LEVEL});

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        final var mid = Float.toString(SRGBColors.toLinear(MID_LEVEL));
        assertTrue(text.contains("color3f[] primvars:displayColor = [(1, 0, 0), (0, 1, 0), (" + mid + ", " + mid + ", "
                + mid + ")] (interpolation = \"vertex\")"));
        assertTrue(!text.contains("displayOpacity"));
    }

    /**
     * 8-bit colours of four components also write the alpha, which is not converted.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRgbaColors_writesDisplayOpacity() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setColorComponents(WITH_ALPHA);
        chunk.setColorData(new short[]{MAX_LEVEL, 0, 0, MAX_LEVEL, 0, MAX_LEVEL, 0, MID_LEVEL, 0, 0, MAX_LEVEL, 0});

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(text.contains("color3f[] primvars:displayColor = [(1, 0, 0), (0, 1, 0), (0, 0, 1)] "
                + "(interpolation = \"vertex\")"));
        assertTrue(text.contains("float[] primvars:displayOpacity = [1, 0.5019608, 0] (interpolation = \"vertex\")"));
    }

    /**
     * Grey colours repeat the level in the three channels, with and without alpha.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenGreyColors_repeatsTheLevel() throws Exception {
        final var grey = triangle();
        grey.setPrimitiveType(PrimitiveType.TRIANGLES);
        grey.setColorComponents(1);
        grey.setColorData(new short[]{MAX_LEVEL, 0, MAX_LEVEL});
        final var greyAlpha = triangle();
        greyAlpha.setPrimitiveType(PrimitiveType.TRIANGLES);
        greyAlpha.setColorComponents(GREY_ALPHA);
        greyAlpha.setColorData(new short[]{MAX_LEVEL, 0, 0, MAX_LEVEL, MAX_LEVEL, MAX_LEVEL});

        final var first = write(grey, null, false, EnumSet.noneOf(GeometryFeature.class));
        final var second = write(greyAlpha, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(first.contains("primvars:displayColor = [(1, 1, 1), (0, 0, 0), (1, 1, 1)]"));
        assertTrue(!first.contains("displayOpacity"));
        assertTrue(second.contains("primvars:displayColor = [(1, 1, 1), (0, 0, 0), (1, 1, 1)]"));
        assertTrue(second.contains("primvars:displayOpacity = [0, 1, 1]"));
    }

    /**
     * Floating point colours are clamped, and are preferred to the 8-bit ones, which are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenFloatAndShortColors_writesFloatsAndLosesVertexColors() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setColorComponents(WITH_ALPHA);
        chunk.setFloatColorData(new float[]{2.0f, -1.0f, 0.5f, 1.0f, 0, 0, 0, 0.25f, 1, 1, 1, 0});
        chunk.setColorData(new short[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0});
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = write(chunk, null, false, lost);

        assertTrue(text.contains("primvars:displayColor = [(1, 0, 0.5), (0, 0, 0), (1, 1, 1)]"));
        assertTrue(text.contains("primvars:displayOpacity = [1, 0.25, 0]"));
        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS), lost);
    }

    /**
     * Floating point colours that are not finite are written as zero and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenFloatColorNotFinite_writesZeroAndLosesFloatColors() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setColorComponents(RGB_COMPONENTS);
        chunk.setFloatColorData(new float[]{Float.NaN, 1, 1, 1, 1, 1, 1, 1, 1});
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = write(chunk, null, false, lost);

        assertTrue(text.contains("primvars:displayColor = [(0, 1, 1), (1, 1, 1), (1, 1, 1)]"));
        assertEquals(EnumSet.of(GeometryFeature.FLOAT_COLORS), lost);
    }

    /**
     * Colours of a chunk of points are gathered through the indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPointsWithIndicesAndColors_gathersColors() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setIndicesData(new int[]{2, 0});
        chunk.setColorComponents(WITH_ALPHA);
        chunk.setColorData(new short[]{MAX_LEVEL, 0, 0, 0, 0, MAX_LEVEL, 0, MAX_LEVEL, 0, 0, MAX_LEVEL, MAX_LEVEL});

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(text.contains("primvars:displayColor = [(0, 0, 1), (1, 0, 0)]"));
        assertTrue(text.contains("primvars:displayOpacity = [1, 0]"));
    }

    /**
     * Extra attributes of 1 to 4 components become primvars with a valid and unique name, and those with more
     * components are lost.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenExtraAttributes_writesPrimvarsAndLosesLargeOnes() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.addVertexAttribute(new VertexAttribute("confidence", 1, new float[]{1, 2, 3}));
        chunk.addVertexAttribute(new VertexAttribute("st", GREY_ALPHA, new float[]{1, 2, 3, 4, 5, 6}));
        chunk.addVertexAttribute(new VertexAttribute("displayColor", 3, new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9}));
        chunk.addVertexAttribute(new VertexAttribute("rgba", WITH_ALPHA,
                new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}));
        chunk.addVertexAttribute(new VertexAttribute("big", TOO_MANY, new float[TOO_MANY * 3]));
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = write(chunk, null, false, lost);

        assertTrue(text.contains("float[] primvars:confidence = [1, 2, 3] (interpolation = \"vertex\")"));
        assertTrue(text.contains("float2[] primvars:st_1 = [(1, 2), (3, 4), (5, 6)] (interpolation = \"vertex\")"));
        assertTrue(text.contains("float3[] primvars:displayColor_1 = [(1, 2, 3), (4, 5, 6), (7, 8, 9)] "
                + "(interpolation = \"vertex\")"));
        assertTrue(text.contains("float4[] primvars:rgba = [(1, 2, 3, 4), (5, 6, 7, 8), (9, 10, 11, 12)] "
                + "(interpolation = \"vertex\")"));
        assertTrue(!text.contains("big"));
        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES), lost);
    }

    /**
     * Attributes that are not finite are written as zero and reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNormalsNotFinite_writesZeroAndLosesNormals() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setNormalsData(new float[]{0, 0, Float.POSITIVE_INFINITY, 0, 0, 1, 0, 0, 1});
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = write(chunk, null, false, lost);

        assertTrue(text.contains("normal3f[] normals = [(0, 0, 0), (0, 0, 1), (0, 0, 1)]"));
        assertEquals(EnumSet.of(GeometryFeature.NORMALS), lost);
    }

    /**
     * Coordinates that are not finite cannot be written.
     */
    @Test
    void writeChunk_whenCoordinateNotFinite_throwsGeometryDataException() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, Float.NaN, 0, 0, 0, 1, 0});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        assertThrows(GeometryDataException.class, () ->
                write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class)));
    }

    /**
     * Arrays that do not match the number of vertices cannot be written.
     */
    @Test
    void writeChunk_whenArraysAreInconsistent_throwsGeometryDataException() {
        final var chunk = triangle();
        chunk.setNormalsData(new float[]{0, 0, 1});

        assertThrows(GeometryDataException.class, () ->
                write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class)));
    }

    /**
     * A transform that is affine and has a positive determinant is kept, with row vectors.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenAffineTransform_keepsItWithRowVectors() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setTransform(transformation(1.0, SCALE_Y, 1.0, TRANSLATION_X));

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(text.contains("point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]"));
        assertTrue(text.contains("matrix4d xformOp:transform = "
                + "((1, 0, 0, 0), (0, 2, 0, 0), (0, 0, 1, 0), (5, 0, 0, 1))"));
        assertTrue(text.contains("uniform token[] xformOpOrder = [\"xformOp:transform\"]"));
    }

    /**
     * The identity is not written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenIdentityTransform_omitsIt() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setTransform(new ProjectiveTransformation3D());

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(!text.contains("xformOp"));
    }

    /**
     * A reflection is applied to the data, and the winding of the triangles is kept.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenReflection_appliesItToTheData() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setVerticesCoordinatesData(new float[]{1, 0, 0, 2, 0, 0, 1, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setTransform(transformation(-1.0, 1.0, 1.0, 0.0));

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(!text.contains("xformOp"));
        assertTrue(text.contains("point3f[] points = [(-1, 0, 0), (-2, 0, 0), (-1, 1, 0)]"));
        assertTrue(text.contains("int[] faceVertexIndices = [0, 2, 1]"));
        assertEquals(1, chunk.getIndicesData()[1]);
    }

    /**
     * A perspective transform is applied to the data.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenPerspectiveTransform_appliesItToTheData() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(MATRIX - 1, 0, 1.0);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(!text.contains("xformOp"));
        assertTrue(text.contains("point3f[] points = [(0, 0, 0), (0.5, 0, 0), (0, 1, 0)]"));
    }

    /**
     * A transform that is degenerate is applied to the data, and the normals are dropped.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenDegenerateTransform_appliesItAndDropsNormals() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setTransform(transformation(0.0, 1.0, 1.0, 0.0));

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(!text.contains("xformOp"));
        assertTrue(!text.contains("normals"));
    }

    /**
     * Names that are not identifiers are converted, and the original goes to the display name.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNameIsNotAnIdentifier_usesDisplayName() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setName("my \"mesh\" \uD83D\uDE00");

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(text.contains("def Mesh \"my__mesh___\" (\n"));
        assertTrue(text.contains("displayName = \"my \\\"mesh\\\" \uD83D\uDE00\"\n"));
    }

    /**
     * A name that is a valid identifier has no display name.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNameIsAnIdentifier_hasNoDisplayName() throws Exception {
        final var chunk = triangle();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setName("wall_1");

        final var text = write(chunk, null, false, EnumSet.noneOf(GeometryFeature.class));

        assertTrue(text.contains("def Mesh \"wall_1\"\n"));
        assertTrue(!text.contains("displayName"));
    }

    /**
     * Chunks with the same name, or without name, get unique names, and the original name is kept.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenRepeatedNames_givesUniqueNames() throws Exception {
        final var text = body(w -> {
            for (var i = 0; i < REPEATED; i++) {
                final var chunk = triangle();
                chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
                chunk.setName("part");
                w.writeChunk(chunk, null, false, null);
            }
            for (var i = 0; i < GREY_ALPHA; i++) {
                final var chunk = triangle();
                chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
                w.writeChunk(chunk, null, false, null);
            }
        });

        assertTrue(text.contains("def Mesh \"part\"\n"));
        assertTrue(text.contains("def Mesh \"part_1\" (\n        displayName = \"part\"\n    )\n"));
        assertTrue(text.contains("def Mesh \"part_2\" (\n        displayName = \"part\"\n    )\n"));
        assertTrue(text.contains("def Mesh \"Mesh\"\n"));
        assertTrue(text.contains("def Mesh \"Mesh_1\"\n"));
    }

    /**
     * Without chunks nothing is written.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenNoChunks_writesNothing() throws Exception {
        assertEquals("", body(w -> {
        }));
    }

    /**
     * Chunks without vertices or without primitives are skipped and reserve no name.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenEmptyChunk_isSkipped() throws Exception {
        final var withoutVertices = new DataChunk();
        final var withoutIndices = triangle();
        withoutIndices.setPrimitiveType(PrimitiveType.TRIANGLES);
        withoutIndices.setIndicesData(new int[0]);
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        final var text = body(w -> {
            lost.addAll(w.writeChunk(withoutVertices, null, false, null));
            lost.addAll(w.writeChunk(withoutIndices, null, false, null));
        });

        assertEquals("", text);
        assertTrue(lost.isEmpty());
    }

    /**
     * Several chunks of different types are written in order.
     *
     * @throws Exception never happens.
     */
    @Test
    void writeChunk_whenSeveralChunks_writesThemInOrder() throws Exception {
        final var mesh = triangle();
        mesh.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var points = triangle();
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = triangle();
        lines.setPrimitiveType(PrimitiveType.LINES);
        lines.setIndicesData(new int[]{0, 2});

        final var text = body(w -> {
            w.writeChunk(mesh, null, false, null);
            w.writeChunk(points, null, false, null);
            w.writeChunk(lines, null, false, null);
        });

        final var meshAt = text.indexOf("def Mesh \"Mesh\"");
        final var pointsAt = text.indexOf("def Points \"Points\"");
        final var linesAt = text.indexOf("def BasisCurves \"Lines\"");
        assertTrue(meshAt >= 0 && meshAt < pointsAt && pointsAt < linesAt);
    }

    /**
     * Creates a chunk with the coordinates of a triangle in the XY plane and no primitive type.
     *
     * @return the chunk.
     */
    private static DataChunk triangle() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        return chunk;
    }

    /**
     * Creates a transformation that scales and translates.
     *
     * @param sx scale along X.
     * @param sy scale along Y.
     * @param sz scale along Z.
     * @param tx translation along X.
     * @return the transformation.
     * @throws Exception never happens.
     */
    private static ProjectiveTransformation3D transformation(final double sx, final double sy, final double sz,
                                                             final double tx) throws Exception {
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(0, 0, sx);
        matrix.setElementAt(1, 1, sy);
        matrix.setElementAt(2, 2, sz);
        matrix.setElementAt(0, MATRIX - 1, tx);
        return new ProjectiveTransformation3D(matrix);
    }

    /**
     * Creates a chunk writer over a text layer.
     *
     * @return the writer.
     */
    private static USDChunkWriter writerOf() {
        return new USDChunkWriter(new USDALayerWriter(new ByteArrayOutputStream()));
    }

    /**
     * Writes one chunk and gives the text of the prims.
     *
     * @param chunk        chunk to write.
     * @param materialPath path of the material, or null.
     * @param doubleSided  true for a double sided prim.
     * @param lost         receives the features that are lost.
     * @return text of the prims, between the braces of the root prim.
     * @throws Exception if the chunk cannot be written.
     */
    private static String write(final DataChunk chunk, final String materialPath, final boolean doubleSided,
                                final Set<GeometryFeature> lost) throws Exception {
        return body(w -> lost.addAll(w.writeChunk(chunk, materialPath, doubleSided, null)));
    }

    /**
     * Writes a scene in a layer with a root prim and gives the text of the root prim.
     *
     * @param scene writes the chunks.
     * @return text between the braces of the root prim.
     * @throws Exception if the scene cannot be written.
     */
    private static String body(final Scene scene) throws Exception {
        final var out = new ByteArrayOutputStream();
        final var layer = new USDALayerWriter(out);
        layer.begin(USDFormat.ROOT_PRIM, USDFormat.DEFAULT_METERS_PER_UNIT, USDUpAxis.Y);
        layer.beginPrim(USDFormat.TYPE_XFORM, USDFormat.ROOT_PRIM,
                new USDLayerWriter.PrimOptions(USDFormat.KIND_COMPONENT, null, null));
        scene.write(new USDChunkWriter(layer));
        layer.endPrim();
        layer.end();
        final var text = out.toString(StandardCharsets.UTF_8);
        assertTrue(text.startsWith(START));
        assertTrue(text.endsWith(END));
        return text.substring(START.length(), text.length() - END.length());
    }

    /**
     * Scene that is written in the tests.
     */
    @FunctionalInterface
    private interface Scene {

        /**
         * Writes the scene.
         *
         * @param writer writer of the chunks.
         * @throws IOException           if the layer cannot be written.
         * @throws GeometryDataException if a chunk is not valid.
         */
        void write(USDChunkWriter writer) throws IOException, GeometryDataException;
    }
}
