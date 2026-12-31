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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.USDTestChunkWriter;
import com.irurueta.geometry.io.USDUpAxis;
import com.irurueta.geometry.io.VertexAttribute;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests for {@link USDASceneReader}. Layers are written by {@code USDChunkWriter} and {@link USDMaterialWriter}, and
 * also given as literal text.
 */
class USDASceneReaderTest {

    /**
     * Number of components of colors with alpha.
     */
    private static final int WITH_ALPHA = 4;

    /**
     * Start of a layer with a root prim.
     */
    private static final String START = """
            #usda 1.0
            (
                metersPerUnit = 0.01
                upAxis = "Z"
            )

            def Xform "Root"
            {
            """;

    /**
     * End of the root prim.
     */
    private static final String END = "}\n";

    /**
     * Mesh with one triangle.
     */
    private static final String MESH = """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                }
            """;

    /**
     * Mesh with a material binding.
     */
    private static final String MESH_WITH_MATERIAL = """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    rel material:binding = </Root/Material>
                }
            """;

    /**
     * Folder of the images.
     */
    private static final String FOLDER = "textures/";

    /**
     * Path of the material written in the tests.
     */
    private static final String MATERIAL_PATH = "/Root/Material";

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Points of a square.
     */
    private static final String SQUARE = "point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0), (1, 1, 0)]\n";

    /**
     * Number of faces of the mesh of polygons.
     */
    private static final int POLYGON_FACES = 3;

    /**
     * Number of corners of the mesh of polygons.
     */
    private static final int POLYGON_CORNERS = 9;

    /**
     * Number of floats of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of floats of a matrix.
     */
    private static final int MATRIX = 4;

    /**
     * Precision of the comparison of coordinates.
     */
    private static final double TOLERANCE = 1e-9;

    /**
     * Metallic factor of the material of the round trip.
     */
    private static final float METALLIC = 0.3f;

    /**
     * Roughness factor of the material of the round trip.
     */
    private static final float ROUGHNESS = 0.6f;

    /**
     * Alpha cutoff of the material of the round trip.
     */
    private static final float CUTOFF = 0.4f;

    /**
     * Scale of the texture of the round trip.
     */
    private static final float TEXTURE_SCALE = 2.5f;

    /**
     * Offset of the texture of the round trip.
     */
    private static final float TEXTURE_OFFSET = 0.25f;

    /**
     * Translation of the transform of a chunk.
     */
    private static final double TRANSLATION = 5.0;

    /**
     * X coordinate of a point after the transforms of the nested prims.
     */
    private static final double COMPOSED_X = 12.0;

    /**
     * Unit of a layer in centimeters.
     */
    private static final double CENTIMETER = 0.01;

    /**
     * Scale along V of the texture read from a literal layer.
     */
    private static final float SCALE_V = 3.0f;

    /**
     * Opacity threshold of the literal layer.
     */
    private static final float THRESHOLD = 0.25f;

    /**
     * Half.
     */
    private static final float HALF = 0.5f;

    /**
     * Red component of the base color of the round trip.
     */
    private static final float BASE_RED = 0.5f;

    /**
     * Green component of the base color of the round trip.
     */
    private static final float BASE_GREEN = 0.25f;

    /**
     * Blue component of the base color of the round trip.
     */
    private static final float BASE_BLUE = 0.125f;

    /**
     * Alpha component of the base color of the round trip.
     */
    private static final float BASE_ALPHA = 0.75f;

    /**
     * Red component of the emissive color of the round trip.
     */
    private static final float EMISSIVE_RED = 0.2f;

    /**
     * Green component of the emissive color of the round trip.
     */
    private static final float EMISSIVE_GREEN = 0.4f;

    /**
     * Blue component of the emissive color of the round trip.
     */
    private static final float EMISSIVE_BLUE = 0.6f;

    /**
     * Identifier of the first image.
     */
    private static final int ID_A = 7;

    /**
     * Identifier of the second image.
     */
    private static final int ID_B = 8;

    /**
     * Identifier of the third image.
     */
    private static final int ID_C = 9;

    /**
     * Model that the test reads, closed after it.
     */
    private USDAModel model;

    /**
     * Closes the model of the test, which deletes the temporary file.
     */
    @AfterEach
    void tearDown() {
        if (model != null) {
            model.close();
        }
    }

    /**
     * A chunk with every array is read back with its staged values, name, material and double side, and the
     * metadata of the layer.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenLayerWrittenByChunkWriter_readsEveryArray() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2, 2, 1, 0});
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 0.5f});
        chunk.setSecondTextureCoordinatesData(new float[]{0.25f, 0.25f, 1, 1, 0, 1});
        chunk.setFloatColorData(new float[]{1, 0, 0, 0.5f, 0, 1, 0, 0.25f, 0, 0, 1, 1});
        chunk.setColorComponents(MATRIX);
        chunk.addVertexAttribute(new VertexAttribute("weight", 1, new float[]{0.1f, 0.2f, 0.3f}));
        chunk.setName("tri");

        model = read(write((layer, chunks, materials) -> {
            final var binding = materials.write(new Material(), false, false, true, false);
            chunks.writeChunk(chunk, binding.path(), true, null);
        }));

        assertEquals(1.0, model.getMetersPerUnit());
        assertEquals(USDUpAxis.Y, model.getUpAxis());
        assertNull(model.getPrimitives().getFirst().materialPath());
        assertEquals(1, model.getPrimitives().size());
        final var primitive = model.getPrimitives().getFirst();
        assertEquals(PrimitiveType.TRIANGLES, primitive.type());
        assertEquals("/Root/tri", primitive.path());
        assertEquals("tri", primitive.name());
        assertNull(primitive.transform());
        assertTrue(primitive.doubleSided());
        assertEquals(TRIANGLE, primitive.vertexCount());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, floats(primitive.points()));
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, floats(primitive.normals()));
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 0.5f}, floats(primitive.textureCoordinates()));
        assertArrayEquals(new float[]{0.25f, 0.25f, 1, 1, 0, 1}, floats(primitive.secondTextureCoordinates()));
        assertArrayEquals(new int[]{0, 1, 2, 2, 1, 0}, ints(primitive.indices()));
        assertEquals(XYZ, primitive.colors().components());
        assertEquals(TRIANGLE * XYZ, primitive.colors().count());
        assertEquals(TRIANGLE, primitive.opacities().count());
        assertArrayEquals(new float[]{0.5f, 0.25f, 1}, floats(primitive.opacities()));
        assertEquals(1, primitive.attributes().size());
        assertEquals("weight", primitive.attributes().getFirst().name());
        assertArrayEquals(new float[]{0.1f, 0.2f, 0.3f}, floats(primitive.attributes().getFirst().array()));
        assertFalse(primitive.points().constant());
    }

    /**
     * Chunks of points and of lines are read as points and segments, with the points that the writer expanded.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPointsAndLines_readsPrimitivesOfEachType() throws Exception {
        final var points = new DataChunk();
        points.setPrimitiveType(PrimitiveType.POINTS);
        points.setVerticesCoordinatesData(new float[]{1, 2, 3, 4, 5, 6});
        final var lines = new DataChunk();
        lines.setPrimitiveType(PrimitiveType.LINES);
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0});
        lines.setIndicesData(new int[]{0, 1, 1, 2});

        model = read(write((layer, chunks, materials) -> {
            chunks.writeChunk(points, null, false, null);
            chunks.writeChunk(lines, null, false, null);
        }));

        assertEquals(2, model.getPrimitives().size());
        final var first = model.getPrimitives().get(0);
        assertEquals(PrimitiveType.POINTS, first.type());
        assertEquals(2, first.vertexCount());
        assertNull(first.indices());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, floats(first.points()));
        final var second = model.getPrimitives().get(1);
        assertEquals(PrimitiveType.LINES, second.type());
        assertEquals(MATRIX, second.vertexCount());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 0}, floats(second.points()));
        assertNull(first.materialPath());
    }

    /**
     * The transform that the writer keeps is read as the matrix with column vectors that takes the points to the root.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenChunkWithKeptTransform_readsColumnMajorMatrix() throws Exception {
        final var matrix = Matrix.identity(MATRIX, MATRIX);
        matrix.setElementAt(0, 0, 2.0);
        matrix.setElementAt(0, MATRIX - 1, TRANSLATION);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setTransform(new ProjectiveTransformation3D(matrix));

        model = read(write((layer, chunks, materials) -> chunks.writeChunk(chunk, null, false, null)));

        final var transform = model.getPrimitives().getFirst().transform();
        assertNotNull(transform);
        assertEquals(TRANSLATION + 2.0, apply(transform, 1, 0, 0)[0], TOLERANCE);
        assertEquals(TRANSLATION, apply(transform, 0, 0, 0)[0], TOLERANCE);
    }

    /**
     * The transforms of nested prims are composed from the root down, and scopes and prims without type are
     * traversed.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNestedXformsAndScopes_composesTransforms() throws Exception {
        model = read(START + """
                    matrix4d xformOp:transform = ( (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (10, 0, 0, 1) )
                    uniform token[] xformOpOrder = ["xformOp:transform"]
                    def Scope "S"
                    {
                        def "Group"
                        {
                            def Xform "Child"
                            {
                                uniform token[] xformOpOrder = ["xformOp:transform"]
                                matrix4d xformOp:transform = ( (2, 0, 0, 0), (0, 2, 0, 0), (0, 0, 2, 0), (0, 5, 0, 1) )
                                def Mesh "m"
                                {
                                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                                    int[] faceVertexIndices = [0, 1, 2]
                                    int[] faceVertexCounts = [3]
                                }
                            }
                        }
                    }
                    def Mesh "free"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    }
                """ + END);

        assertEquals(2, model.getPrimitives().size());
        final var nested = model.getPrimitives().get(0);
        assertEquals("/Root/S/Group/Child/m", nested.path());
        final var moved = apply(nested.transform(), 1, 0, 0);
        assertEquals(COMPOSED_X, moved[0], TOLERANCE);
        assertEquals(TRANSLATION, moved[1], TOLERANCE);
        assertEquals(0.0, moved[2], TOLERANCE);
        final var free = model.getPrimitives().get(1);
        assertEquals(TRANSLATION * 2, apply(free.transform(), 0, 0, 0)[0], TOLERANCE);
    }

    /**
     * A transform that {@code xformOpOrder} does not apply is ignored, as USD does.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTransformNotInOrder_ignoresTransform() throws Exception {
        model = read(START + """
                    matrix4d xformOp:transform = ( (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (10, 0, 0, 1) )
                """ + MESH + END);

        assertNull(model.getPrimitives().getFirst().transform());
    }

    /**
     * Prims of other types, with their descendants, and {@code over} and {@code class} prims are skipped, and a
     * display name gives the name of the chunk.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPrimsOfOtherTypes_skipsThemAndTheirChildren() throws Exception {
        model = read(START + """
                    def Camera "cam"
                    {
                        float focalLength = 50
                        float[] extra = [1, 2]
                        def Mesh "hidden"
                        {
                            point3f[] points = [(0, 0, 0)]
                        }
                    }
                    over "ghost"
                    {
                        def Mesh "ghostMesh"
                        {
                            point3f[] points = [(0, 0, 0)]
                        }
                    }
                    class Xform "proto"
                    {
                        def Mesh "protoMesh"
                        {
                            point3f[] points = [(0, 0, 0)]
                        }
                    }
                    def Mesh "shown" (
                        displayName = "A name with spaces"
                    )
                    {
                        custom string note = "ignored"
                        float3[] extent = [(0, 0, 0), (1, 1, 0)]
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        uniform token subdivisionScheme = "none"
                        int[] unknownArray = [1, 2, 3]
                    }
                """ + END);

        assertEquals(1, model.getPrimitives().size());
        assertEquals("/Root/shown", model.getPrimitives().getFirst().path());
        assertEquals("A name with spaces", model.getPrimitives().getFirst().name());
    }

    /**
     * Prims without data are skipped.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenEmptyPrims_skipsThem() throws Exception {
        model = read(START + """
                    def Mesh "empty"
                    {
                    }
                    def Points "none"
                    {
                    }
                    def Mesh "zero"
                    {
                        point3f[] points = []
                    }
                """ + END);

        assertTrue(model.getPrimitives().isEmpty());
    }

    /**
     * Constant primvars are staged with one element and flagged to be expanded.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenConstantInterpolation_flagsConstantArrays() throws Exception {
        model = read(START + """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        color3f[] primvars:displayColor = [(1, 0.5, 0)] (interpolation = "constant")
                        float[] primvars:displayOpacity = [0.5] (interpolation = "constant")
                        texCoord2f[] primvars:st = [(0.5, 0.5)]
                        normal3f[] normals = [(0, 0, 1)] (interpolation = "constant")
                        float2[] primvars:uv = [(1, 2), (3, 4), (5, 6)] (interpolation = "varying")
                    }
                """ + END);

        final var primitive = model.getPrimitives().getFirst();
        assertTrue(primitive.colors().constant());
        assertArrayEquals(new float[]{1, 0.5f, 0}, floats(primitive.colors()));
        assertTrue(primitive.opacities().constant());
        assertTrue(primitive.textureCoordinates().constant());
        assertTrue(primitive.normals().constant());
        assertFalse(primitive.attributes().getFirst().array().constant());
        assertEquals(2, primitive.attributes().getFirst().array().components());
    }

    /**
     * Layers that declare nothing use the fallbacks of USD, and units and up axis are read.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNoMetadata_usesUsdFallbacks() throws Exception {
        model = read("#usda 1.0\n");

        assertEquals(USDASceneReader.FALLBACK_METERS_PER_UNIT, model.getMetersPerUnit());
        assertEquals(USDUpAxis.Y, model.getUpAxis());
        assertTrue(model.getPrimitives().isEmpty());
        assertTrue(model.getImages().isEmpty());
    }

    /**
     * Units and the up axis of the layer are read, and the text of the other metadata is ignored.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenMetadata_readsUnitsAndUpAxis() throws Exception {
        model = read(START + END);

        assertEquals(CENTIMETER, model.getMetersPerUnit());
        assertEquals(USDUpAxis.Z, model.getUpAxis());
    }

    /**
     * Invalid units and up axis fail.
     */
    @Test
    void read_whenInvalidMetadata_throwsGeometryDataException() {
        assertTrue(failure("#usda 1.0\n(\n    metersPerUnit = -1\n)\n").contains("metersPerUnit"));
        assertTrue(failure("#usda 1.0\n(\n    metersPerUnit = \"x\"\n)\n").contains("metersPerUnit"));
        assertTrue(failure("#usda 1.0\n(\n    upAxis = \"X\"\n)\n").contains("upAxis"));
        assertTrue(failure("#usda 1.0\n(\n    documentation = \"x\"\n    upAxis = \"Y\"\n)\n").isEmpty());
    }

    /**
     * A material with every kind of input is read back with the same values, textures and sampling.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenFullMaterial_readsBackEveryInput() throws Exception {
        final var source = new Material();
        source.setBaseColor(BASE_RED, BASE_GREEN, BASE_BLUE, BASE_ALPHA);
        source.setAlphaMode(AlphaMode.MASK);
        source.setAlphaCutoff(CUTOFF);
        source.setMetallicFactor(METALLIC);
        source.setRoughnessFactor(ROUGHNESS);
        source.setEmissiveColor(EMISSIVE_RED, EMISSIVE_GREEN, EMISSIVE_BLUE);
        final var base = new Texture("a.png", ID_A);
        base.setTextureCoordinatesSet(1);
        base.setScaleU(TEXTURE_SCALE);
        base.setScaleV(TEXTURE_SCALE * 2);
        base.setOffsetU(TEXTURE_OFFSET);
        base.setOffsetV(TEXTURE_OFFSET * 2);
        base.setWrapModeU(TextureWrapMode.CLAMP_TO_EDGE);
        base.setWrapModeV(TextureWrapMode.MIRRORED_REPEAT);
        source.setBaseColorTextureMap(base);
        source.setMetallicTextureMap(new Texture("b.png", ID_B));
        source.setRoughnessTextureMap(new Texture("b.png", ID_B));
        source.setNormalTextureMap(new Texture("c.png", ID_C));
        source.setOcclusionTextureMap(new Texture("a.png", ID_A));
        source.setEmissiveTextureMap(new Texture("c.png", ID_C));

        model = read(writeWithMaterial(source, true, true));

        final var material = model.getMaterials().get(MATERIAL_PATH);
        assertNotNull(material);
        assertEquals(List.of(FOLDER + "a.png", FOLDER + "b.png", FOLDER + "c.png"), model.getImages());
        assertEquals(AlphaMode.MASK, material.getAlphaMode());
        assertEquals(CUTOFF, material.getAlphaCutoff());
        assertEquals(METALLIC, material.getMetallicFactor());
        assertEquals(ROUGHNESS, material.getRoughnessFactor());
        assertEquals(EMISSIVE_RED, material.getEmissiveColorRed());
        assertEquals(EMISSIVE_GREEN, material.getEmissiveColorGreen());
        assertEquals(EMISSIVE_BLUE, material.getEmissiveColorBlue());
        assertEquals(BASE_RED, material.getBaseColorRed());
        assertEquals(BASE_GREEN, material.getBaseColorGreen());
        assertEquals(BASE_BLUE, material.getBaseColorBlue());
        assertEquals(BASE_ALPHA, material.getBaseColorAlpha());

        final var texture = material.getBaseColorTextureMap();
        assertEquals(FOLDER + "a.png", texture.getFileName());
        assertEquals(0, texture.getId());
        assertEquals(1, texture.getTextureCoordinatesSet());
        assertEquals(TEXTURE_SCALE, texture.getScaleU());
        assertEquals(TEXTURE_SCALE * 2, texture.getScaleV());
        assertEquals(TEXTURE_OFFSET, texture.getOffsetU());
        assertEquals(TEXTURE_OFFSET * 2, texture.getOffsetV());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, texture.getWrapModeU());
        assertEquals(TextureWrapMode.MIRRORED_REPEAT, texture.getWrapModeV());
        assertEquals(FOLDER + "b.png", material.getMetallicTextureMap().getFileName());
        assertEquals(FOLDER + "b.png", material.getRoughnessTextureMap().getFileName());
        assertEquals(material.getMetallicTextureMap().getId(), material.getRoughnessTextureMap().getId());
        assertEquals(FOLDER + "c.png", material.getNormalTextureMap().getFileName());
        assertEquals(FOLDER + "a.png", material.getOcclusionTextureMap().getFileName());
        assertEquals(FOLDER + "c.png", material.getEmissiveTextureMap().getFileName());
        assertEquals(TextureWrapMode.REPEAT, material.getNormalTextureMap().getWrapModeU());
        assertEquals(1, model.getNetworks().size());
    }

    /**
     * Factors of textures that are not the default are read from their scale.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTexturedMaterialWithFactors_readsFactorsFromScale() throws Exception {
        final var source = new Material();
        source.setBaseColor(BASE_RED, BASE_GREEN, BASE_BLUE, BASE_ALPHA);
        source.setBaseColorTextureMap(new Texture("a.png", ID_A));
        source.setMetallicFactor(METALLIC);
        source.setMetallicTextureMap(new Texture("b.png", ID_B));
        source.setRoughnessFactor(ROUGHNESS);
        source.setRoughnessTextureMap(new Texture("c.png", ID_C));
        source.setEmissiveColor(EMISSIVE_RED, EMISSIVE_GREEN, EMISSIVE_BLUE);
        source.setEmissiveTextureMap(new Texture("a.png", ID_A));

        model = read(writeWithMaterial(source, true, false));

        final var material = model.getMaterials().get(MATERIAL_PATH);
        assertEquals(BASE_RED, material.getBaseColorRed());
        assertEquals(BASE_ALPHA, material.getBaseColorAlpha());
        assertEquals(METALLIC, material.getMetallicFactor());
        assertEquals(ROUGHNESS, material.getRoughnessFactor());
        assertEquals(EMISSIVE_GREEN, material.getEmissiveColorGreen());
        assertFalse(material.isAlphaModeAvailable());
        assertEquals(0, material.getBaseColorTextureMap().getTextureCoordinatesSet());
    }

    /**
     * Textures and factors that are the default read back as not available.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTexturesWithDefaultFactors_leavesFactorsUnavailable() throws Exception {
        final var source = new Material();
        source.setBaseColorTextureMap(new Texture("a.png", ID_A));
        source.setMetallicTextureMap(new Texture("a.png", ID_A));
        source.setEmissiveTextureMap(new Texture("a.png", ID_A));
        source.setAlphaMode(AlphaMode.BLEND);
        source.setBaseColorAlpha(1.0f);

        model = read(writeWithMaterial(source, true, false));

        final var material = model.getMaterials().get(MATERIAL_PATH);
        assertFalse(material.isBaseColorAvailable());
        assertFalse(material.isMetallicFactorAvailable());
        assertFalse(material.isEmissiveColorAvailable());
        assertEquals(AlphaMode.BLEND, material.getAlphaMode());
    }

    /**
     * The material that the writer creates for vertex colors is not a material, and the prim is not bound to it.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenVertexColorsMaterial_hasNoMaterial() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setFloatColorData(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1});

        model = read(write((layer, chunks, materials) -> {
            final var binding = materials.write(null, false, false, true, false);
            chunks.writeChunk(chunk, binding.path(), false, null);
        }));

        assertTrue(model.getMaterials().isEmpty());
        assertEquals(1, model.getNetworks().size());
        assertNull(model.getPrimitives().getFirst().materialPath());
    }

    /**
     * The material of the chunks with translucent colours and no material is not a material of the chunk either, and
     * the opacities are read.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTranslucentVertexColorsMaterial_hasNoMaterial() throws Exception {
        final var chunk = translucentChunk();

        model = read(write((layer, chunks, materials) -> {
            final var binding = materials.write(null, false, false, true, true);
            chunks.writeChunk(chunk, binding.path(), false, binding.colorFactor());
        }));

        assertTrue(model.getMaterials().isEmpty());
        assertNotNull(model.getPrimitives().getFirst().opacities());
    }

    /**
     * A material whose opacity is the one of the vertices is read as a material that blends.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenMaterialReadsVertexOpacity_hasBlendMode() throws Exception {
        final var source = new Material();
        source.setAlphaMode(AlphaMode.BLEND);
        final var chunk = translucentChunk();

        model = read(write((layer, chunks, materials) -> {
            final var binding = materials.write(source, false, false, true, true);
            chunks.writeChunk(chunk, binding.path(), false, binding.colorFactor());
        }));

        final var material = model.getMaterials().get(model.getPrimitives().getFirst().materialPath());
        assertEquals(AlphaMode.BLEND, material.getAlphaMode());
        assertFalse(material.isBaseColorAlphaAvailable());
    }

    /**
     * Prims that use a material share the same instance, and a double sided prim marks it.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTwoPrimsShareMaterial_sharesInstance() throws Exception {
        final var source = new Material();
        source.setMetallicFactor(METALLIC);
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});

        model = read(write((layer, chunks, materials) -> {
            final var binding = materials.write(source, false, false, false, false);
            chunks.writeChunk(chunk, binding.path(), false, null);
            chunks.writeChunk(chunk, binding.path(), true, null);
        }));

        assertEquals(2, model.getPrimitives().size());
        final var first = model.getPrimitives().get(0);
        final var second = model.getPrimitives().get(1);
        assertEquals(first.materialPath(), second.materialPath());
        assertEquals(1, model.getMaterials().size());
        final var material = model.getMaterials().get(first.materialPath());
        assertSame(material, model.getMaterials().get(second.materialPath()));
        assertTrue(material.isDoubleSided());
    }

    /**
     * A material that is defined after the prim that uses it, with a surface that is found without
     * {@code outputs:surface}, is used.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenMaterialAfterPrimWithoutSurfaceOutput_findsPreviewSurface() throws Exception {
        model = read(START + """
                    def Mesh "m" (
                        prepend apiSchemas = ["MaterialBindingAPI"]
                    )
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        rel material:binding = </Root/Late>
                    }
                    def Material "Late"
                    {
                        def Shader "Other"
                        {
                            uniform token info:id = "UsdPreviewSurface"
                            color3f inputs:diffuseColor = (0.5, 0.25, 1)
                            float inputs:roughness = 0.5
                            float inputs:opacity = 0.5
                            color3f inputs:emissiveColor = (1, 0, 0)
                        }
                        def Xform "NotAShader"
                        {
                        }
                    }
                """ + END);

        final var material = model.getMaterials().get("/Root/Late");
        assertEquals(BASE_RED, material.getBaseColorRed());
        assertEquals(1.0f, material.getBaseColorBlue());
        assertEquals(HALF, material.getRoughnessFactor());
        assertEquals(HALF, material.getBaseColorAlpha());
        assertEquals(AlphaMode.BLEND, material.getAlphaMode());
        assertEquals(1.0f, material.getEmissiveColorRed());
    }

    /**
     * A material without a surface shader, or whose surface is another shader, is empty.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenMaterialWithoutPreviewSurface_isEmptyMaterial() throws Exception {
        model = read(START + """
                    def Material "NoSurface"
                    {
                    }
                    def Material "Other"
                    {
                        token outputs:surface.connect = </Root/Other/Custom.outputs:surface>
                        def Shader "Custom"
                        {
                            uniform token info:id = "SomethingElse"
                            color3f inputs:diffuseColor = (1, 0, 0)
                        }
                    }
                    def Mesh "a"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        rel material:binding = </Root/NoSurface>
                    }
                    def Mesh "b"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        rel material:binding = </Root/Other>
                    }
                """ + END);

        assertFalse(model.getMaterials().get("/Root/NoSurface").isPbrAvailable());
        assertFalse(model.getMaterials().get("/Root/Other").isBaseColorAvailable());
        assertEquals(2, model.getNetworks().size());
    }

    /**
     * A texture without an image or a connection that leads nowhere is ignored, and an unknown wrap token is
     * repeat.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTextureWithoutImageOrOddInputs_ignoresWhatIsMissing() throws Exception {
        model = read(START + material("""
                            color3f inputs:diffuseColor.connect = </Root/Material/NoFile.outputs:rgb>
                            normal3f inputs:normal.connect = </Root/Material/Missing.outputs:rgb>
                            float inputs:occlusion.connect = </Root/Material/Tex.outputs:r>
                            float inputs:metallic.connect = </Root/Material/Surface.outputs:r>
                            float inputs:roughness = 0.5
                        """, """
                        def Shader "NoFile"
                        {
                            uniform token info:id = "UsdUVTexture"
                        }
                        def Shader "Tex"
                        {
                            uniform token info:id = "UsdUVTexture"
                            asset inputs:file = @img.png@
                            token inputs:wrapS = "black"
                            token inputs:wrapT = "clamp"
                        }
                    """) + MESH_WITH_MATERIAL + END);

        final var material = model.getMaterials().get(MATERIAL_PATH);
        assertFalse(material.isBaseColorTextureMapAvailable());
        assertFalse(material.isNormalTextureMapAvailable());
        assertEquals("img.png", material.getOcclusionTextureMap().getFileName());
        assertEquals(TextureWrapMode.REPEAT, material.getOcclusionTextureMap().getWrapModeU());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, material.getOcclusionTextureMap().getWrapModeV());
        assertEquals(0, material.getOcclusionTextureMap().getTextureCoordinatesSet());
        assertFalse(material.isMetallicTextureMapAvailable());
        assertEquals(HALF, material.getRoughnessFactor());
    }

    /**
     * A texture fed through a transform of coordinates reads its scale, offset and set, and an opacity threshold
     * without opacity is a mask.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenLiteralTransformOfCoordinates_readsSamplingAndMask() throws Exception {
        model = read(START + material("""
                            color3f inputs:diffuseColor.connect = </Root/Material/Tex.outputs:rgb>
                            float inputs:opacityThreshold = 0.25
                            float inputs:metallic = 0
                            float inputs:roughness.connect = </Root/Material/Tex.outputs:g>
                            color3f inputs:emissiveColor.connect = </Root/Material/Tex.outputs:rgb>
                        """, """
                        def Shader "Tex"
                        {
                            uniform token info:id = "UsdUVTexture"
                            asset inputs:file = @img.png@
                            float2 inputs:st.connect = </Root/Material/Move.outputs:result>
                            float4 inputs:scale = (1, 1, 1, 1)
                        }
                        def Shader "Move"
                        {
                            uniform token info:id = "UsdTransform2d"
                            float2 inputs:in.connect = </Root/Material/Reader.outputs:result>
                            float2 inputs:scale = (2, 3)
                            float2 inputs:translation = (0.5, 1)
                        }
                        def Shader "Reader"
                        {
                            uniform token info:id = "UsdPrimvarReader_float2"
                            string inputs:varname = "st1"
                        }
                    """) + MESH_WITH_MATERIAL + END);

        final var material = model.getMaterials().get(MATERIAL_PATH);
        final var texture = material.getBaseColorTextureMap();
        assertEquals(1, texture.getTextureCoordinatesSet());
        assertEquals(2.0f, texture.getScaleU());
        assertEquals(SCALE_V, texture.getScaleV());
        assertEquals(HALF, texture.getOffsetU());
        assertEquals(1.0f, texture.getOffsetV());
        assertEquals(AlphaMode.MASK, material.getAlphaMode());
        assertEquals(THRESHOLD, material.getAlphaCutoff());
        assertEquals(0.0f, material.getMetallicFactor());
        assertEquals("img.png", material.getRoughnessTextureMap().getFileName());
        assertEquals("img.png", material.getEmissiveTextureMap().getFileName());
        assertEquals(1, model.getImages().size());
    }

    /**
     * A texture that reads a primvar that is not {@code st} or {@code st1} fails.
     */
    @Test
    void read_whenTextureReadsOtherPrimvar_throwsGeometryDataException() {
        final var text = START + material("""
                            color3f inputs:diffuseColor.connect = </Root/Material/Tex.outputs:rgb>
                        """, """
                        def Shader "Tex"
                        {
                            uniform token info:id = "UsdUVTexture"
                            asset inputs:file = @img.png@
                            float2 inputs:st.connect = </Root/Material/Reader.outputs:result>
                        }
                        def Shader "Reader"
                        {
                            uniform token info:id = "UsdPrimvarReader_float2"
                            string inputs:varname = "uv3"
                        }
                    """) + MESH_WITH_MATERIAL + END;

        final var message = failure(text);

        assertTrue(message.contains(MATERIAL_PATH));
        assertTrue(message.contains("uv3"));
    }

    /**
     * A prim bound to something that is not a material of the layer fails with its path and line.
     */
    @Test
    void read_whenMaterialDoesNotExist_throwsGeometryDataException() {
        final var message = failure(START + MESH_WITH_MATERIAL + END);

        assertTrue(message.contains("/Root/m"));
        assertTrue(message.contains("Line "));
        assertTrue(message.contains(MATERIAL_PATH));
    }

    /**
     * A USDC layer is rejected with a clear message, and the text of a layer is not mistaken for one.
     */
    @Test
    void read_whenCrateLayer_throwsGeometryDataException() {
        final var bytes = ("PXR-USDC" + "\0".repeat(MATRIX * XYZ)).getBytes(StandardCharsets.ISO_8859_1);

        final var e = assertThrows(GeometryDataException.class,
                () -> new USDASceneReader().read(new ByteArrayInputStream(bytes)));

        assertTrue(e.getMessage().contains("USDC"));
    }

    /**
     * A layer that is not USDA fails.
     */
    @Test
    void read_whenNotALayer_throwsGeometryDataException() {
        assertTrue(failure("hello").contains("USDA"));
        assertTrue(failure("").contains("USDA"));
    }

    /**
     * A {@code faceVarying} or {@code uniform} array of a wrong length, and an unknown interpolation, fail, with the
     * name of the array, the prim and the line.
     */
    @Test
    void read_whenFaceVaryingOrUniformPrimvar_throwsGeometryDataException() {
        final var faceVarying = failure(meshWith("""
                        texCoord2f[] primvars:st = [(0, 0), (1, 0)] (interpolation = "faceVarying")
                """));
        final var uniform = failure(meshWith("""
                        float[] primvars:foo = [1, 2] (interpolation = "uniform")
                """));
        final var unknown = failure(meshWith("""
                        normal3f[] normals = [(0, 0, 1)] (interpolation = "faceCentered")
                """));

        assertTrue(faceVarying.contains("primvars:st' has 2 elements and must have 3"));
        assertTrue(faceVarying.contains("/Root/m"));
        assertTrue(faceVarying.contains("Line "));
        assertTrue(uniform.contains("primvars:foo' has 2 elements and must have 1"));
        assertTrue(unknown.contains("normals' has the unknown interpolation faceCentered"));
    }

    /**
     * Indices of a primvar that are out of range, of a wrong length or not of integers fail.
     */
    @Test
    void read_whenIndexedPrimvar_throwsGeometryDataException() {
        final var values = "texCoord2f[] primvars:st = [(0, 0), (1, 0)] (interpolation = \"vertex\")\n";
        final var over = failure(meshWith(values + "int[] primvars:st:indices = [0, 1, 2]\n"));
        final var negative = failure(meshWith(values + "int[] primvars:st:indices = [0, -1, 0]\n"));
        final var shorter = failure(meshWith(values + "int[] primvars:st:indices = [0, 1]\n"));
        final var type = failure(meshWith(values + "float[] primvars:st:indices = [0, 1, 0]\n"));

        assertTrue(over.contains("primvars:st:indices' has the index 2 and there are 2 elements"));
        assertTrue(negative.contains("primvars:st:indices' has an invalid index: -1"));
        assertTrue(shorter.contains("primvars:st:indices' has 2 elements and must have 3"));
        assertTrue(type.contains("int[]"));
    }

    /**
     * A negative count of a face, and counts that do not add up to the indices, fail.
     */
    @Test
    void read_whenFaceIsNotTriangle_throwsGeometryDataException() {
        final var points = "point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0), (1, 1, 0)]\n";
        final var negative = failure(prim("Mesh", points + "int[] faceVertexCounts = [3, -1]"));
        final var mismatch = failure(prim("Mesh", points + "int[] faceVertexCounts = [3, 4]\n"
                + "int[] faceVertexIndices = [0, 1, 2, 0, 1, 2]"));

        assertTrue(negative.contains("/Root/p"));
        assertTrue(negative.contains("faceVertexCounts' has the invalid count -1 at the position 1"));
        assertTrue(mismatch.contains("faceVertexIndices has 6 values but the faces need 7"));
    }

    /**
     * Counts and indices that are not integers, or invalid, fail.
     */
    @Test
    void read_whenCountsOrIndicesAreNotIntegers_throwsGeometryDataException() {
        assertTrue(failure(START + """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3.5]
                    }
                """ + END).contains("not an integer"));
        assertTrue(failure(START + """
                    def Mesh "m"
                    {
                        int[] faceVertexIndices = [0, 1.5]
                    }
                """ + END).contains("not an integer"));
        assertTrue(failure(START + """
                    def Mesh "m"
                    {
                        int[] faceVertexIndices = [0, -1]
                    }
                """ + END).contains("invalid index"));
        assertTrue(failure(START + """
                    def BasisCurves "c"
                    {
                        int[] curveVertexCounts = [2.5]
                    }
                """ + END).contains("not an integer"));
    }

    /**
     * Meshes whose arrays are missing or inconsistent fail.
     */
    @Test
    void read_whenMeshIsInconsistent_throwsGeometryDataException() {
        final var points = "point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]";
        assertTrue(failure(prim("Mesh", "int[] faceVertexCounts = [3]\nint[] faceVertexIndices = [0, 1, 2]"))
                .contains("Missing points"));
        assertTrue(failure(prim("Mesh", points + "\nint[] faceVertexIndices = [0, 1, 2]"))
                .contains("Missing faceVertexCounts"));
        assertTrue(failure(prim("Mesh", points + "\nint[] faceVertexCounts = [3]"))
                .contains("Missing faceVertexIndices"));
        assertTrue(failure(prim("Mesh", points + "\nint[] faceVertexCounts = [3]\nint[] faceVertexIndices = [0, 1]"))
                .contains("need 3"));
        assertTrue(failure(prim("Mesh", points + "\nint[] faceVertexCounts = [3]\nint[] faceVertexIndices = [0, 1, 3]"))
                .contains("refers to the vertex 3"));
        assertTrue(failure(prim("Mesh", points + "\nint[] faceVertexCounts = [3]\nint[] faceVertexIndices = [0, 1, 2]\n"
                + "normal3f[] normals = [(0, 0, 1)]")).contains("must have 3"));
        assertTrue(failure(prim("Mesh", "point3f[] points = [(0, 0, 0), (1, 0)]")).contains("whole elements"));
    }

    /**
     * Arrays with a type that does not fit are rejected, and values that are not finite too.
     */
    @Test
    void read_whenArrayTypeOrValueIsInvalid_throwsGeometryDataException() {
        assertTrue(failure(prim("Mesh", "double3[] points = [(0, 0, 0)]")).contains("double3[]"));
        assertTrue(failure(prim("Mesh", "float2[] points = [(0, 0)]")).contains("3 components"));
        assertTrue(failure(prim("Mesh", "float[] faceVertexIndices = [0]")).contains("int[]"));
        assertTrue(failure(prim("Mesh", "float[] faceVertexCounts = [3]")).contains("int[]"));
        assertTrue(failure(prim("Mesh", "point3f[] points = [(0, 0, nan)]")).contains("not finite"));
        assertTrue(failure(prim("Mesh", "point3f[] points = [(0, 0, 1e300)]")).contains("not finite"));
    }

    /**
     * Curves that are not linear, or have segments of more than two points, fail.
     */
    @Test
    void read_whenCurvesAreNotLinear_throwsGeometryDataException() {
        final var points = "point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]";
        final var cubic = failure(prim("BasisCurves", points + "\nint[] curveVertexCounts = [4]\n"
                + "uniform token type = \"cubic\""));
        final var untyped = failure(prim("BasisCurves", points + "\nint[] curveVertexCounts = [2, 2]"));
        final var long4 = failure(prim("BasisCurves", points + "\nint[] curveVertexCounts = [4]\n"
                + "uniform token type = \"linear\""));
        final var missing = failure(prim("BasisCurves", points + "\nuniform token type = \"linear\""));
        final var mismatch = failure(prim("BasisCurves", points + "\nint[] curveVertexCounts = [2]\n"
                + "uniform token type = \"linear\""));

        assertTrue(cubic.contains("linear"));
        assertTrue(untyped.contains("linear"));
        assertTrue(long4.contains("linear curves"));
        assertTrue(missing.contains("Missing curveVertexCounts"));
        assertTrue(mismatch.contains("segments need 2"));
    }

    /**
     * A transform operation of the order that is missing, unknown or has no inverse fails, naming it and the prim.
     */
    @Test
    void read_whenOtherTransformOperation_throwsGeometryDataException() {
        final var missing = failure(START + """
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                """ + END);
        final var unknown = failure(START + """
                    double3 xformOp:shear = (1, 2, 3)
                    uniform token[] xformOpOrder = ["xformOp:shear"]
                """ + END);
        final var singular = failure(meshWith("""
                        float3 xformOp:scale = (1, 0, 1)
                        uniform token[] xformOpOrder = ["!invert!xformOp:scale"]
                """));

        assertTrue(missing.contains("Missing transform operation 'xformOp:translate'"));
        assertTrue(missing.contains("/Root"));
        assertTrue(unknown.contains("Unsupported transform operation 'xformOp:shear'"));
        assertTrue(singular.contains("Cannot invert the transform operation 'xformOp:scale'"));
        assertTrue(singular.contains("/Root/m"));
    }

    /**
     * A matrix that is not valid fails.
     */
    @Test
    void read_whenTransformIsNotAMatrix_throwsGeometryDataException() {
        assertTrue(failure(START + "    matrix4d xformOp:transform = ((1, 0), (0, 1))\n" + END).contains("16"));
        assertTrue(failure(START + "    matrix4d xformOp:transform = \"x\"\n" + END).contains("matrix"));
        assertTrue(failure(START + "    matrix4d xformOp:transform = ((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), "
                + "(inf, 0, 0, 1))\n" + END).contains("not finite"));
    }

    /**
     * Composition arcs, variants and time samples fail, naming the construct and the prim.
     */
    @Test
    void read_whenUnsupportedConstruct_throwsGeometryDataException() {
        final var references = failure(START + "    def Xform \"a\" (\n        references = @other.usda@\n    )\n"
                + "    {\n    }\n" + END);
        final var samples = failure(START + """
                    def Mesh "m"
                    {
                        point3f[] points.timeSamples = {0: [(0, 0, 0)]}
                    }
                """ + END);
        final var variants = failure(START + """
                    def Xform "a"
                    {
                        variantSet "v" = {
                        }
                    }
                """ + END);

        assertTrue(references.contains("references"));
        assertTrue(references.contains("/Root"));
        assertTrue(samples.contains("timeSamples"));
        assertTrue(samples.contains("/Root/m"));
        assertTrue(variants.contains("variantSet"));
        assertTrue(variants.contains("/Root/a"));
    }

    /**
     * A malformed layer fails with the location of the parser.
     */
    @Test
    void read_whenMalformedLayer_throwsGeometryDataException() {
        assertTrue(failure(START + "    def Mesh \"m\" {\n").contains("Line "));
    }

    /**
     * Failures of the stream are reported as {@link IOException}s.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenStreamFails_throwsIOException() throws Exception {
        final var input = mock(InputStream.class);
        when(input.read(any(byte[].class), anyInt(), anyInt())).thenThrow(new IOException("boom"));

        final var e = assertThrows(IOException.class, () -> new USDASceneReader().read(input));

        assertEquals("boom", e.getMessage());
    }

    /**
     * Closing the model deletes the temporary file.
     *
     * @throws Exception never happens.
     */
    @Test
    void close_whenModelIsRead_deletesTemporaryFile() throws Exception {
        model = read(START + MESH + END);
        final var path = model.getStaging().getPath();
        assertTrue(Files.exists(path));

        model.close();

        assertFalse(Files.exists(path));
    }

    /**
     * A prim of triangles with per vertex and constant arrays has no general topology.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTrianglesWithDirectArrays_hasNoTopology() throws Exception {
        model = read(meshWith("""
                        uniform token orientation = "rightHanded"
                        normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)] (interpolation = "varying")
                        color3f[] primvars:displayColor = [(1, 0, 0)]
                """));

        final var primitive = model.getPrimitives().getFirst();
        assertNull(primitive.topology());
        assertEquals(USDAModel.Interpolation.VERTEX, primitive.normals().interpolation());
        assertTrue(primitive.colors().constant());
    }

    /**
     * Faces of any size are counted, those with fewer than 3 corners included.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPolygons_describesTopology() throws Exception {
        model = read(prim("Mesh", SQUARE + "int[] faceVertexCounts = [4, 2, 3]\n"
                + "int[] faceVertexIndices = [0, 1, 3, 2, 0, 1, 1, 3, 2]"));

        final var topology = model.getPrimitives().getFirst().topology();
        assertEquals(POLYGON_FACES, topology.faces());
        assertEquals(POLYGON_CORNERS, topology.corners());
        assertEquals(TRIANGLE, topology.triangles());
        assertFalse(topology.leftHanded());
        assertTrue(topology.subsets().isEmpty());
        assertArrayEquals(new int[]{4, 2, 3}, ints(topology.countsOffset(), TRIANGLE));
    }

    /**
     * A left-handed mesh of triangles needs the general topology.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenLeftHanded_describesTopology() throws Exception {
        model = read(meshWith("""
                        uniform token orientation = "leftHanded"
                """));

        final var topology = model.getPrimitives().getFirst().topology();
        assertTrue(topology.leftHanded());
        assertEquals(1, topology.triangles());
    }

    /**
     * {@code faceVarying} and {@code uniform} arrays keep their interpolation and need the general topology.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenFaceVaryingAndUniform_keepsInterpolation() throws Exception {
        model = read(meshWith("""
                        texCoord2f[] primvars:st = [(0, 0), (1, 0), (0, 1)] (interpolation = "faceVarying")
                        float[] primvars:foo = [7] (interpolation = "uniform")
                """));

        final var primitive = model.getPrimitives().getFirst();
        assertEquals(USDAModel.Interpolation.FACE_VARYING, primitive.textureCoordinates().interpolation());
        assertNull(primitive.textureCoordinates().indices());
        assertEquals(USDAModel.Interpolation.UNIFORM, primitive.attributes().getFirst().array().interpolation());
        assertNotNull(primitive.topology());
    }

    /**
     * Indices of a primvar are staged, whether they come before or after its values.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenIndexedBeforeAndAfterValues_stagesIndices() throws Exception {
        model = read(meshWith("""
                        int[] primvars:st:indices = [1, 0, 1]
                        texCoord2f[] primvars:st = [(0, 0), (1, 0)] (interpolation = "faceVarying")
                        float[] primvars:foo = [5, 6] (interpolation = "vertex")
                        int[] primvars:foo:indices = [0, 1, 0]
                """));

        final var primitive = model.getPrimitives().getFirst();
        assertArrayEquals(new int[]{1, 0, 1}, ints(primitive.textureCoordinates().indices()));
        assertArrayEquals(new int[]{0, 1, 0}, ints(primitive.attributes().getFirst().array().indices()));
        assertNotNull(primitive.topology());
    }

    /**
     * An indexed constant array is the element that its index gives, and needs no general topology.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenIndexedConstant_resolvesElement() throws Exception {
        model = read(meshWith("""
                        color3f[] primvars:displayColor = [(1, 0, 0), (0, 1, 0)]
                        int[] primvars:displayColor:indices = [1]
                """));

        final var primitive = model.getPrimitives().getFirst();
        assertTrue(primitive.colors().constant());
        assertNull(primitive.colors().indices());
        assertArrayEquals(new float[]{0, 1, 0}, floats(primitive.colors()));
        assertNull(primitive.topology());
    }

    /**
     * Extra primvars with an {@code elementSize} other than 1, or constant with several elements, are ignored.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenExtraPrimvarDoesNotFitVertex_ignoresIt() throws Exception {
        model = read(meshWith("""
                        float[] primvars:weights = [1, 0, 1, 0, 1, 0] (
                            elementSize = 2
                            interpolation = "vertex"
                        )
                        float[] primvars:pair = [1, 2]
                        float[] primvars:kept = [1] (elementSize = 1)
                """));

        final var attributes = model.getPrimitives().getFirst().attributes();
        assertEquals(1, attributes.size());
        assertEquals("kept", attributes.getFirst().name());
    }

    /**
     * {@code normal3f[] primvars:normals} wins over {@code normals}, and another type is an extra attribute.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPrimvarNormals_winOverNormals() throws Exception {
        model = read(meshWith("""
                        normal3f[] primvars:normals = [(1, 0, 0)]
                        normal3f[] normals = [(0, 0, 1), (0, 0, 1)]
                """));
        final var primitive = model.getPrimitives().getFirst();
        assertArrayEquals(new float[]{1, 0, 0}, floats(primitive.normals()));
        assertTrue(primitive.attributes().isEmpty());
        model.close();

        model = read(meshWith("""
                        float3[] primvars:normals = [(1, 0, 0)]
                """));
        assertNull(model.getPrimitives().getFirst().normals());
        assertEquals("normals", model.getPrimitives().getFirst().attributes().getFirst().name());
    }

    /**
     * Material subsets of faces are kept with their materials, and other subsets are ignored.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenGeomSubsets_keepsMaterialSubsets() throws Exception {
        model = read(START + """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3, 3]
                        int[] faceVertexIndices = [0, 1, 2, 2, 1, 0]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        def GeomSubset "a"
                        {
                            uniform token elementType = "face"
                            uniform token familyName = "materialBind"
                            int[] indices = [1, 0]
                            rel material:binding = </Root/Material>
                        }
                        def GeomSubset "b"
                        {
                            uniform token familyName = "materialBind"
                            int[] indices = [0, 1]
                            rel material:binding = </Root/Material>
                        }
                        def GeomSubset "points"
                        {
                            uniform token elementType = "point"
                            uniform token familyName = "materialBind"
                            int[] indices = [9]
                            rel material:binding = </Root/Material>
                        }
                        def GeomSubset "other"
                        {
                            int[] indices = [9]
                            rel material:binding = </Root/Material>
                        }
                        def GeomSubset "unbound"
                        {
                            uniform token familyName = "materialBind"
                            int[] indices = [9]
                        }
                    }
                """ + material("", "") + END);

        final var primitive = model.getPrimitives().getFirst();
        assertNull(primitive.materialPath());
        final var subsets = primitive.topology().subsets();
        assertEquals(2, subsets.size());
        assertEquals(2, subsets.getFirst().count());
        assertFalse(subsets.getFirst().ascending());
        assertTrue(subsets.getLast().ascending());
        assertEquals(MATERIAL_PATH, subsets.getFirst().materialPath());
        assertArrayEquals(new int[]{1, 0}, ints(subsets.getFirst().offset(), 2));
        assertNotNull(model.getMaterials().get(MATERIAL_PATH));
    }

    /**
     * A face index of a subset that is out of range, and a material of a subset that does not exist, fail.
     */
    @Test
    void read_whenSubsetIsInvalid_throwsGeometryDataException() {
        final var subset = """
                        def GeomSubset "a"
                        {
                            uniform token familyName = "materialBind"
                            int[] indices = [%s]
                            rel material:binding = </Root/Material>
                        }
                """;
        final var range = failure(meshWith(subset.formatted("0, 1")));
        final var material = failure(meshWith(subset.formatted("0")));

        assertTrue(range.contains("/Root/m/a has the face 1 and there are 1 faces"));
        assertTrue(material.contains("/Root/m/a"));
        assertTrue(material.contains("is not a Material prim"));
    }

    /**
     * Uniform arrays of points are constant, and face varying ones are per point, so they stay direct.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPointsWithUniformAndFaceVarying_normalizesInterpolation() throws Exception {
        model = read(prim("Points", SQUARE
                + "float[] primvars:a = [1] (interpolation = \"uniform\")\n"
                + "float[] primvars:b = [1, 2, 3, 4] (interpolation = \"faceVarying\")"));

        final var primitive = model.getPrimitives().getFirst();
        assertTrue(primitive.attributes().getFirst().array().constant());
        assertEquals(USDAModel.Interpolation.VERTEX, primitive.attributes().getLast().array().interpolation());
        assertNull(primitive.topology());
    }

    /**
     * A curve with a uniform array, one element for each segment, needs the general topology.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenCurveWithUniformArray_describesTopology() throws Exception {
        model = read(prim("BasisCurves", SQUARE + "int[] curveVertexCounts = [2, 2]\n"
                + "uniform token type = \"linear\"\n"
                + "float[] primvars:a = [1, 2] (interpolation = \"uniform\")"));

        final var topology = model.getPrimitives().getFirst().topology();
        assertEquals(2, topology.faces());
        assertEquals(MATRIX, topology.corners());
        assertEquals(-1, topology.countsOffset());
    }

    /**
     * Transform operations are composed in their order, and a reset ignores the ancestors.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTransformOperationsAndReset_composesThem() throws Exception {
        model = read(START + """
                    double3 xformOp:translate = (10, 0, 0)
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                    def Xform "a"
                    {
                        float3 xformOp:scale = (2, 2, 2)
                        double3 xformOp:translate = (0, 5, 0)
                        uniform token[] xformOpOrder = ["xformOp:translate", "xformOp:scale"]
                """ + MESH + """
                    }
                    def Xform "b"
                    {
                        double3 xformOp:translate = (0, 5, 0)
                        uniform token[] xformOpOrder = ["!resetXformStack!", "xformOp:translate"]
                """ + MESH + """
                    }
                """ + END);

        final var composed = apply(model.getPrimitives().getFirst().transform(), 1, 0, 0);
        assertEquals(COMPOSED_X, composed[0], TOLERANCE);
        assertEquals(TRANSLATION, composed[1], TOLERANCE);
        final var reset = apply(model.getPrimitives().getLast().transform(), 1, 0, 0);
        assertEquals(1.0, reset[0], TOLERANCE);
        assertEquals(TRANSLATION, reset[1], TOLERANCE);
    }

    /**
     * Long arrays that are not numeric and are not needed are skipped.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenLongNonNumericArray_skipsIt() throws Exception {
        final var flags = "true, ".repeat(USDAParser.MAX_IN_MEMORY_ELEMENTS + 1);
        model = read(meshWith("bool[] primvars:sharp_face = [" + flags + "true]\n"));

        assertEquals(1, model.getPrimitives().size());
    }

    /**
     * Records of the model hold defensive copies.
     */
    @Test
    void primitive_whenCreated_copiesMatrixAndAttributes() {
        final var matrix = new double[MATRIX * MATRIX];
        final var attributes = new ArrayList<USDAModel.NamedArray>();
        final var array = new USDAModel.StagedArray(0, TRIANGLE * XYZ, XYZ, false);

        final var primitive = new USDAModel.Primitive(PrimitiveType.POINTS, "/a", "a", matrix, array, null, null,
                null, null, null, null, attributes, null, false);
        matrix[0] = 1.0;
        attributes.add(new USDAModel.NamedArray("x", array));

        assertEquals(0.0, primitive.transform()[0]);
        assertTrue(primitive.attributes().isEmpty());
        assertEquals(TRIANGLE, primitive.vertexCount());
    }

    /**
     * Creates a triangle with translucent colours.
     *
     * @return chunk.
     */
    private static DataChunk translucentChunk() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setColorComponents(WITH_ALPHA);
        chunk.setFloatColorData(new float[]{1, 0, 0, 0.5f, 0, 1, 0, 0.5f, 0, 0, 1, 0.5f});
        return chunk;
    }

    /**
     * Writes a layer with the writers of the library.
     *
     * @param scene writes what the layer holds.
     * @return text of the layer.
     * @throws Exception if the layer cannot be written.
     */
    private static String write(final Scene scene) throws Exception {
        final var out = new ByteArrayOutputStream();
        final var layer = new USDALayerWriter(out);
        layer.begin(USDFormat.ROOT_PRIM, USDFormat.DEFAULT_METERS_PER_UNIT, USDUpAxis.Y);
        layer.beginPrim(USDFormat.TYPE_XFORM, USDFormat.ROOT_PRIM,
                new USDLayerWriter.PrimOptions(USDFormat.KIND_COMPONENT, null, null));
        final var names = new USDNames.Unique();
        scene.write(layer, new USDTestChunkWriter(layer, names), new USDMaterialWriter(layer, names));
        layer.endPrim();
        layer.end();
        return out.toString(StandardCharsets.UTF_8);
    }

    /**
     * Writes a layer with a material, which is named {@code Material}, and a chunk that uses it.
     *
     * @param material material to write. Its textures are registered as images of the folder {@code textures}.
     * @param hasSt    true if the chunk has the first set of texture coordinates.
     * @param hasSt1   true if the chunk has the second set of texture coordinates.
     * @return text of the layer.
     * @throws Exception if the layer cannot be written.
     */
    private static String writeWithMaterial(final Material material, final boolean hasSt, final boolean hasSt1)
            throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        if (hasSt1) {
            chunk.setSecondTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        }
        return write((layer, chunks, materials) -> {
            for (final var texture : textures(material)) {
                materials.registerImage(texture, FOLDER + texture.getFileName());
            }
            final var binding = materials.write(material, hasSt, hasSt1, false, false);
            assertTrue(binding.lostFeatures().isEmpty(), binding.lostFeatures().toString());
            assertEquals(MATERIAL_PATH, binding.path());
            chunks.writeChunk(chunk, binding.path(), false, null);
        });
    }

    /**
     * Gets the textures of a material.
     *
     * @param material material.
     * @return its textures, those that are not set excluded.
     */
    private static List<Texture> textures(final Material material) {
        final var all = new ArrayList<Texture>();
        for (final var texture : new Texture[]{material.getBaseColorTextureMap(), material.getMetallicTextureMap(),
                material.getRoughnessTextureMap(), material.getNormalTextureMap(), material.getOcclusionTextureMap(),
                material.getEmissiveTextureMap()}) {
            if (texture != null) {
                all.add(texture);
            }
        }
        return all;
    }

    /**
     * Creates the text of a material with a shader of the surface and other shaders.
     *
     * @param inputs  lines of the inputs of the surface shader.
     * @param shaders text of the other shaders.
     * @return text of the material prim, with the indentation of a child of the root.
     */
    private static String material(final String inputs, final String shaders) {
        return "    def Material \"Material\"\n    {\n"
                + "        token outputs:surface.connect = </Root/Material/Surface.outputs:surface>\n"
                + shaders
                + "        def Shader \"Surface\"\n        {\n"
                + "            uniform token info:id = \"UsdPreviewSurface\"\n"
                + inputs
                + "        }\n    }\n";
    }

    /**
     * Creates a layer with a mesh that has the standard arrays and some more lines.
     *
     * @param lines more lines of the mesh.
     * @return text of the layer.
     */
    private static String meshWith(final String lines) {
        return START + """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                """ + lines + "    }\n" + END;
    }

    /**
     * Creates a layer with a prim of a type and its lines.
     *
     * @param type  type of the prim.
     * @param lines lines of the prim, separated by line feeds.
     * @return text of the layer.
     */
    private static String prim(final String type, final String lines) {
        return START + "    def " + type + " \"p\"\n    {\n        " + lines.replace("\n", "\n        ") + "\n    }\n"
                + END;
    }

    /**
     * Reads a layer and expects it to fail.
     *
     * @param text text of the layer.
     * @return message of the exception, or an empty text if it was read.
     */
    private static String failure(final String text) {
        final var input = new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));
        try (final var read = new USDASceneReader().read(input)) {
            assertNotNull(read);
            return "";
        } catch (final GeometryDataException e) {
            return e.getMessage();
        } catch (final IOException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Reads a layer.
     *
     * @param text text of the layer.
     * @return the model.
     * @throws Exception if the layer cannot be read.
     */
    private static USDAModel read(final String text) throws Exception {
        return new USDASceneReader().read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Reads the floats of a staged array.
     *
     * @param array position of the array.
     * @return the values.
     * @throws Exception if the staging cannot be read.
     */
    private float[] floats(final USDAModel.StagedArray array) throws Exception {
        model.getStaging().openFileAccess();
        return model.getStaging().readFloats(array.offset(), (int) array.count());
    }

    /**
     * Reads integers of the staging.
     *
     * @param offset position of the first one.
     * @param count  number of integers.
     * @return the values.
     * @throws Exception if the staging cannot be read.
     */
    private int[] ints(final long offset, final int count) throws Exception {
        model.getStaging().openFileAccess();
        return model.getStaging().readInts(offset, Integer.BYTES, count);
    }

    /**
     * Reads the integers of a staged array.
     *
     * @param array position of the array.
     * @return the values.
     * @throws Exception if the staging cannot be read.
     */
    private int[] ints(final USDAModel.StagedArray array) throws Exception {
        model.getStaging().openFileAccess();
        return model.getStaging().readInts(array.offset(), Integer.BYTES, (int) array.count());
    }

    /**
     * Applies a transform to a point.
     *
     * @param matrix matrix with column vectors, in column-major order.
     * @param x      coordinate X.
     * @param y      coordinate Y.
     * @param z      coordinate Z.
     * @return the transformed point.
     */
    private static double[] apply(final double[] matrix, final double x, final double y, final double z) {
        final var result = new double[XYZ];
        for (var row = 0; row < XYZ; row++) {
            result[row] = matrix[row] * x + matrix[MATRIX + row] * y + matrix[2 * MATRIX + row] * z
                    + matrix[XYZ * MATRIX + row];
        }
        return result;
    }

    /**
     * Writes a scene.
     */
    @FunctionalInterface
    private interface Scene {

        /**
         * Writes the scene.
         *
         * @param layer     layer, with the root prim open.
         * @param chunks    writer of chunks.
         * @param materials writer of materials.
         * @throws Exception if something cannot be written.
         */
        void write(USDLayerWriter layer, USDTestChunkWriter chunks, USDMaterialWriter materials) throws Exception;
    }
}
