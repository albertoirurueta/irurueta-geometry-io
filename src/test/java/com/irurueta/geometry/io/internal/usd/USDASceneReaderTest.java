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
import com.irurueta.geometry.io.TestFiles;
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
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;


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
     * Number of joint influences for each point of animated readings.
     */
    private static final int INFLUENCES = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Faces of a triangle whose points are given by each test.
     */
    private static final String TRIANGLE_TOPOLOGY = """
            int[] faceVertexCounts = [3]
            int[] faceVertexIndices = [0, 1, 2]
            """;

    /**
     * Points of the first sample, as written in a layer.
     */
    private static final String FIRST_POINTS = "[(0, 0, 0), (1, 0, 0), (0, 1, 0)]";

    /**
     * Points of the second sample, as written in a layer.
     */
    private static final String SECOND_POINTS = "[(0, 0, 1), (1, 0, 1), (0, 1, 1)]";

    /**
     * Points of the third sample, as written in a layer.
     */
    private static final String THIRD_POINTS = "[(0, 0, 2), (1, 0, 2), (0, 1, 2)]";

    /**
     * Points of a default value, as written in a layer.
     */
    private static final String DEFAULT_POINTS = "[(0, 0, 7), (1, 0, 7), (0, 1, 7)]";

    /**
     * Values of {@link #FIRST_POINTS}.
     */
    private static final float[] FIRST_VALUES = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Values of {@link #SECOND_POINTS}.
     */
    private static final float[] SECOND_VALUES = {0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 1.0f};

    /**
     * Values of {@link #THIRD_POINTS}.
     */
    private static final float[] THIRD_VALUES = {0.0f, 0.0f, 2.0f, 1.0f, 0.0f, 2.0f, 0.0f, 1.0f, 2.0f};

    /**
     * Values of {@link #DEFAULT_POINTS}.
     */
    private static final float[] DEFAULT_VALUES = {0.0f, 0.0f, 7.0f, 1.0f, 0.0f, 7.0f, 0.0f, 1.0f, 7.0f};

    /**
     * Number of bytes of an element of a frame.
     */
    private static final int ELEMENT_BYTES = 12;

    /**
     * Path of the mesh of the tests of samples.
     */
    private static final String SAMPLED_PATH = "/Root/m";

    /**
     * Time code of the third sample.
     */
    private static final double THIRD_TIME = 2.0;

    /**
     * Time code that is one second after zero with the default time codes per second.
     */
    private static final double ONE_SECOND_TIME = 24.0;

    /**
     * Identity matrix as it is written in a layer.
     */
    private static final String IDENTITY = "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))";

    /**
     * Translation in X of the earliest sample.
     */
    private static final double FIRST_X = 1.0;

    /**
     * Translation in X of the latest sample.
     */
    private static final double LAST_X = 3.0;

    /**
     * Translation in X of a default value.
     */
    private static final double DEFAULT_X = 7.0;

    /**
     * Position of the translation in X in a column-major matrix.
     */
    private static final int TRANSLATION_X = 12;

    /**
     * Declared time codes per second.
     */
    private static final double TIME_CODES_PER_SECOND = 10.0;

    /**
     * Declared frames per second.
     */
    private static final double FRAMES_PER_SECOND = 30.0;

    /**
     * Time codes per second of a layer that declares none.
     */
    private static final double DEFAULT_RATE = 24.0;

    /**
     * Declared start time code.
     */
    private static final double START_TIME_CODE = 2.0;

    /**
     * Declared end time code.
     */
    private static final double END_TIME_CODE = 50.0;

    /**
     * Time code of the earliest sample of the animated layers.
     */
    private static final double EARLIEST = 4.0;

    /**
     * Time code of the latest sample of the animated layers.
     */
    private static final double LATEST = 8.0;

    /**
     * Focal length of the earliest sample.
     */
    private static final double FOCAL_LENGTH = 20.0;

    /**
     * Operation of a translation with samples and without default value.
     */
    private static final String SAMPLED_TRANSLATION = """
                double3 xformOp:translate.timeSamples = {8: (3, 0, 0), 4: (1, 0, 0)}
                uniform token[] xformOpOrder = ["xformOp:translate"]
            """;

    /**
     * Surface whose inputs have samples and no default values.
     */
    private static final String SAMPLED_INPUTS = """
                        color3f inputs:diffuseColor.timeSamples = {8: (1, 1, 1), 4: (0.5, 0.25, 0.125)}
                        float inputs:opacity.timeSamples = {4: 0.75, 8: 1}
                        color3f inputs:emissiveColor.timeSamples = {4: (0.2, 0.4, 0.6)}
                        float inputs:roughness.timeSamples = {8: 0.9, 4: 0.6}
            """;

    /**
     * Skinned mesh bound to a skeleton, inside a skeleton root.
     */
    private static final String SKINNED = """
                def SkelRoot "r"
                {
                    rel skel:skeleton = </Root/r/s>
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        int[] primvars:skel:jointIndices = [0, 1, 0, 1, 0, 1] (
                            elementSize = 2
                            interpolation = "vertex"
                        )
                        float[] primvars:skel:jointWeights = [1, 0, 0.5, 0.5, 0, 1] (
                            elementSize = 2
                            interpolation = "vertex"
                        )
                    }
                }
            """;

    /**
     * Vertical aperture of a camera that does not declare it.
     */
    private static final double CAMERA_APERTURE = 15.2908;

    /**
     * Translation in X of the geometry bind transform.
     */
    private static final double DEFAULT_GEOM_BIND_X = 5.0;

    /**
     * Float that is not a number of a joint or a point.
     */
    private static final float NOT_A_NUMBER = Float.NaN;

    /**
     * Name of the attribute of the points.
     */
    private static final String POINTS = "points";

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
     * A USDC layer is not text: it fails as a layer that is not USDA.
     */
    @Test
    void read_whenCrateLayer_throwsGeometryDataException() {
        final var bytes = ("PXR-USDC" + "\0".repeat(MATRIX * XYZ)).getBytes(StandardCharsets.ISO_8859_1);

        assertThrows(GeometryDataException.class,
                () -> new USDASceneReader().read(new ByteArrayInputStream(bytes)));
    }

    /**
     * A binary layer that is a part of a file gives the model of its text, with its float arrays staged as they are.
     *
     * @param folder temporary folder.
     * @throws Exception never happens.
     */
    @Test
    void read_whenBinaryLayerInsideAFile_readsItsArrays(@TempDir final Path folder) throws Exception {
        final var layer = Files.readAllBytes(TestFiles.get("usd/usdz-triangle.usdc").toPath());
        final var file = folder.resolve("embedded.bin");
        final var bytes = new byte[layer.length + MATRIX];
        System.arraycopy(layer, 0, bytes, MATRIX, layer.length);
        Files.write(file, bytes);
        final var visited = new ArrayList<Long>();

        try (var model = new USDASceneReader().read(file, MATRIX, layer.length, visited::add)) {
            assertFalse(model.getPrimitives().isEmpty());
        }

        assertEquals(layer.length, visited.getLast());
        Files.delete(file);
    }

    /**
     * An error of a binary layer tells its version.
     *
     * @param folder temporary folder.
     * @throws Exception never happens.
     */
    @Test
    void read_whenBinaryLayerOfAnotherVersion_throwsGeometryDataException(@TempDir final Path folder)
            throws Exception {
        final var bytes = Files.readAllBytes(TestFiles.get("usd/usdz-triangle.usdc").toPath());
        bytes["PXR-USDC".length() + 1] = MATRIX;
        final var file = folder.resolve("newer.usdc");
        Files.write(file, bytes);

        final var e = assertThrows(GeometryDataException.class,
                () -> new USDASceneReader().read(file, 0, bytes.length, visited -> { }));

        assertTrue(e.getMessage().contains("0." + MATRIX + "."));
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
                        int[] faceVertexCounts.timeSamples = {0: [3]}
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
     * An animated reading needs a positive number of influences, and a static one does not use it.
     */
    @Test
    void constructor_whenInfluencesAreNotPositive_failsOnlyWithAnimation() {
        assertThrows(IllegalArgumentException.class, () -> new USDASceneReader(true, 0));
        assertNotNull(new USDASceneReader(false, 0));
    }

    /**
     * A skeleton root is a container in both readings.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenSkelRoot_readsItsMeshesInBothReadings() throws Exception {
        final var text = START + "    def SkelRoot \"r\"\n    {\n" + MESH + "    }\n" + END;

        model = read(text);
        try (final var animated = animated(text)) {
            assertEquals("/Root/r/m", model.getPrimitives().getFirst().path());
            assertEquals("/Root/r/m", animated.getPrimitives().getFirst().path());
            assertEquals(USDAPrim.Type.SKEL_ROOT, primAt(animated, "/Root/r").type());
            assertTrue(primAt(animated, "/Root/r/m").isInSkelRoot());
            assertFalse(primAt(animated, "/Root").isInSkelRoot());
        }
    }

    /**
     * A static reading skips cameras, skeletons, animations and blend shapes, whatever they hold.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenStaticReadingOfAnimationPrims_skipsThem() throws Exception {
        model = read(START + MESH + """
                    def Camera "c"
                    {
                        float focalLength.timeSamples = {0: None}
                        def Mesh "hidden"
                        {
                            point3f[] points.timeSamples = {0: [(0, 0, 0)]}
                        }
                    }
                    def Skeleton "s"
                    {
                        uniform token[] joints.timeSamples = {0: ["a"]}
                    }
                    def SkelAnimation "a"
                    {
                        float3[] translations.timeSamples = {0: [(inf, 0, 0)]}
                    }
                    def BlendShape "b"
                    {
                        uniform vector3f[] offsets = [(1, 0)]
                    }
                """ + END);

        assertEquals(1, model.getPrimitives().size());
        assertNull(model.getStructure());
    }

    /**
     * An animated reading keeps the prims of the scene with their hierarchy and names, and gives the primitives of a
     * static one.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedReading_keepsPrimsInOrder() throws Exception {
        final var text = START + """
                    def Camera "c" (
                        displayName = "Main camera"
                    )
                    {
                        def Mesh "inCamera"
                        {
                            point3f[] points = [(0, 0, 0)]
                        }
                    }
                    def Skeleton "s"
                    {
                        def Mesh "inSkeleton"
                        {
                            point3f[] points = [(0, 0, 0)]
                        }
                        def Material "material"
                        {
                        }
                        def Xform "x"
                        {
                            def Camera "other"
                            {
                            }
                        }
                        def SkelAnimation "a"
                        {
                        }
                    }
                    def Mesh "empty"
                    {
                    }
                """ + MESH + END;

        model = read(text);
        try (final var animated = animated(text)) {
            final var structure = animated.getStructure();
            assertEquals(List.of("/Root", "/Root/c", "/Root/s", "/Root/s/x", "/Root/s/x/other", "/Root/s/a",
                    "/Root/empty", "/Root/m"), structure.prims().stream().map(USDAPrim::path).toList());
            assertEquals(INFLUENCES, structure.influencesPerVertex());
            assertEquals(model.getPrimitives().size(), animated.getPrimitives().size());
            final var camera = primAt(animated, "/Root/c");
            assertEquals("Main camera", camera.name());
            assertEquals(USDAPrim.Type.CAMERA, camera.type());
            assertSame(primAt(animated, "/Root"), camera.parent());
            assertNotNull(camera.camera());
            assertEquals(USDAPrim.Type.SKELETON, primAt(animated, "/Root/s").type());
            assertEquals(USDAPrim.Type.SKEL_ANIMATION, primAt(animated, "/Root/s/a").type());
            assertEquals(-1, primAt(animated, "/Root/empty").primitive());
            assertEquals(0, primAt(animated, "/Root/m").primitive());
            assertNull(primAt(animated, "/Root/m").camera());
        }
    }

    /**
     * A layer without animation gives the same model in both readings.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenLayerWithoutAnimation_givesTheSameModel() throws Exception {
        final var text = START + MESH_WITH_MATERIAL
                + material("            color3f inputs:diffuseColor = (0.5, 0.25, 0.125)\n", "") + END;

        model = read(text);
        try (final var animated = animated(text)) {
            final var expected = model.getPrimitives().getFirst();
            final var actual = animated.getPrimitives().getFirst();
            assertEquals(expected, actual);
            assertEquals(model.getMaterials().keySet(), animated.getMaterials().keySet());
            assertTrue(animated.getStructure().materials().isEmpty());
            assertEquals(0.0, animated.getStructure().timeline().duration(), 0.0);
        }
    }

    /**
     * A static reading uses the earliest sample of a transform without default value.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTransformSamplesWithoutDefault_usesEarliestSample() throws Exception {
        model = read(START + SAMPLED_TRANSLATION + MESH + END);

        assertEquals(FIRST_X, model.getPrimitives().getFirst().transform()[TRANSLATION_X], TOLERANCE);
    }

    /**
     * The default value of a transform wins over its samples, which animate it.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTransformHasDefaultAndSamples_usesDefaultAndKeepsSamples() throws Exception {
        final var text = START + "    double3 xformOp:translate = (7, 0, 0)\n" + SAMPLED_TRANSLATION + MESH + END;

        model = read(text);
        try (final var animated = animated(text)) {
            assertEquals(DEFAULT_X, model.getPrimitives().getFirst().transform()[TRANSLATION_X], TOLERANCE);
            assertEquals(DEFAULT_X, animated.getPrimitives().getFirst().transform()[TRANSLATION_X], TOLERANCE);
            final var structure = animated.getStructure();
            final var curves = primAt(animated, "/Root").transform().animate(structure.timeline()).curves();
            assertEquals(1, curves.size());
            assertArrayEquals(new double[]{FIRST_X, 0.0, 0.0, LAST_X, 0.0, 0.0}, curves.getFirst().curve().values(),
                    TOLERANCE);
        }
    }

    /**
     * A static reading does not check the samples that it does not use, and an animated one does.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenLaterSampleIsNotFinite_failsOnlyWithAnimation() throws Exception {
        final var text = START + """
                    double3 xformOp:translate.timeSamples = {0: (1, 0, 0), 1: (inf, 0, 0)}
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                """ + MESH + END;

        model = read(text);

        assertEquals(FIRST_X, model.getPrimitives().getFirst().transform()[TRANSLATION_X], TOLERANCE);
        final var message = animatedFailure(text);
        assertTrue(message.contains("not finite"));
        assertTrue(message.contains("/Root"));
        assertTrue(message.contains("Line "));
    }

    /**
     * A transform whose earliest sample is blocked or which has no samples is the identity.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenEarliestSampleIsBlockedOrMissing_hasNoTranslation() throws Exception {
        final var order = "    uniform token[] xformOpOrder = [\"xformOp:translate\"]\n";

        model = read(START + "    double3 xformOp:translate.timeSamples = {0: None, 1: (1, 0, 0)}\n" + order + MESH
                + END);
        try (final var other = read(START + "    double3 xformOp:translate.timeSamples = {}\n" + order + MESH
                + END)) {
            assertEquals(0.0, model.getPrimitives().getFirst().transform()[TRANSLATION_X], 0.0);
            assertEquals(0.0, other.getPrimitives().getFirst().transform()[TRANSLATION_X], 0.0);
        }
    }

    /**
     * The double side is the earliest sample if there is no default value.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenDoubleSidedIsSampled_usesDefaultOrEarliestSample() throws Exception {
        model = read(meshWith("uniform bool doubleSided.timeSamples = {5: 0, 1: 1}\n"));
        try (final var other = animated(meshWith("uniform bool doubleSided = 0\n"
                + "uniform bool doubleSided.timeSamples = {1: 1}\n"));
             final var tokens = read(meshWith("uniform bool doubleSided.timeSamples = {1: true}\n"));
             final var empty = read(meshWith("uniform bool doubleSided.timeSamples = {}\n"))) {
            assertTrue(model.getPrimitives().getFirst().doubleSided());
            assertFalse(other.getPrimitives().getFirst().doubleSided());
            assertTrue(tokens.getPrimitives().getFirst().doubleSided());
            assertFalse(empty.getPrimitives().getFirst().doubleSided());
        }
    }

    /**
     * A static reading uses the earliest sample of the inputs without default value.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenInputSamplesWithoutDefault_usesEarliestSample() throws Exception {
        model = read(START + MESH_WITH_MATERIAL + material(SAMPLED_INPUTS, "") + END);

        final var material = model.getMaterials().get(MATERIAL_PATH);
        assertEquals(BASE_RED, material.getBaseColorRed(), 0.0f);
        assertEquals(BASE_GREEN, material.getBaseColorGreen(), 0.0f);
        assertEquals(BASE_BLUE, material.getBaseColorBlue(), 0.0f);
        assertEquals(BASE_ALPHA, material.getBaseColorAlpha(), 0.0f);
        assertEquals(AlphaMode.BLEND, material.getAlphaMode());
        assertEquals(EMISSIVE_RED, material.getEmissiveColorRed(), 0.0f);
        assertEquals(ROUGHNESS, material.getRoughnessFactor(), 0.0f);
    }

    /**
     * An animated reading gives the colours that each material animates.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedSurfaceColors_keepsTheirSamples() throws Exception {
        final var text = START + MESH_WITH_MATERIAL + material(SAMPLED_INPUTS, "") + END;

        try (final var animated = animated(text)) {
            final var colors = animated.getStructure().materials().get(MATERIAL_PATH);
            assertEquals(2, colors.baseColor().size());
            assertEquals(2, colors.opacity().size());
            assertEquals(1, colors.emissiveColor().size());
            assertEquals(BASE_RED, animated.getMaterials().get(MATERIAL_PATH).getBaseColorRed(), 0.0f);
            assertEquals(ROUGHNESS, animated.getMaterials().get(MATERIAL_PATH).getRoughnessFactor(), 0.0f);
        }
    }

    /**
     * An input that reads a texture or a primvar is not animated.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedInputReadsAnotherShader_doesNotAnimateIt() throws Exception {
        final var inputs = """
                            color3f inputs:diffuseColor.timeSamples = {0: (1, 0, 0), 1: (0, 1, 0)}
                            color3f inputs:diffuseColor.connect = </Root/Material/Reader.outputs:result>
                            float inputs:opacity = 1
                """;
        final var shader = """
                        def Shader "Reader"
                        {
                            uniform token info:id = "UsdPrimvarReader_float3"
                            float inputs:other.timeSamples = {0: 1}
                            float outputs:custom.timeSamples = {0: 1}
                        }
                """;

        try (final var animated = animated(START + MESH_WITH_MATERIAL + material(inputs, shader) + END)) {
            assertTrue(animated.getStructure().materials().isEmpty());
        }
    }

    /**
     * A material without preview surface animates nothing.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenMaterialWithoutSurfaceHasSamples_doesNotAnimateIt() throws Exception {
        try (final var animated = animated(START + MESH_WITH_MATERIAL + """
                    def Material "Material"
                    {
                        float inputs:x.timeSamples = {0: 1}
                    }
                """ + END)) {
            assertTrue(animated.getStructure().materials().isEmpty());
        }
    }

    /**
     * Samples of a colour with a wrong number of values fail with animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenColorSamplesHaveWrongSize_failsOnlyWithAnimation() throws Exception {
        final var text = START + MESH_WITH_MATERIAL
                + material("            float2 inputs:diffuseColor.timeSamples = {0: (1, 1)}\n", "") + END;

        model = read(text);

        assertTrue(animatedFailure(text).contains("diffuseColor"));
    }

    /**
     * Visibility samples are kept by an animated reading and skipped by a static one.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenVisibilityIsSampled_keepsItOnlyWithAnimation() throws Exception {
        final var text = meshWith("token visibility = \"inherited\"\n"
                + "token visibility.timeSamples = {0: \"invisible\", 1: None}\n");

        model = read(text);
        try (final var animated = animated(text)) {
            assertEquals(1, model.getPrimitives().size());
            final var mesh = primAt(animated, "/Root/m");
            assertEquals("inherited", mesh.value("visibility"));
            assertEquals("invisible", mesh.samples("visibility").tokenAt(0));
            assertTrue(mesh.samples("visibility").isBlocked(1));
            assertNull(primAt(animated, "/Root").samples("visibility"));
        }
    }

    /**
     * The attributes of a camera are given to it, default values and samples.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedCamera_keepsItsAttributes() throws Exception {
        try (final var animated = animated(START + """
                    def Camera "c"
                    {
                        token projection = "perspective"
                        float focalLength.timeSamples = {0: 20, 24: 40}
                        float2 clippingRange = (1, 10)
                        float fStop.timeSamples = {0: None}
                        float[] extra = [1]
                    }
                """ + END)) {
            final var camera = primAt(animated, "/Root/c").camera();
            final var timeline = animated.getStructure().timeline();

            assertEquals(2.0 * Math.atan(CAMERA_APERTURE / (2.0 * FOCAL_LENGTH)),
                    camera.camera("c").getVerticalFieldOfView(), TOLERANCE);
            assertEquals(1, camera.curves(timeline).size());
            assertEquals(1.0, timeline.duration(), TOLERANCE);
        }
    }

    /**
     * A blocked sample of a camera fails when the camera is asked for, not while the layer is read.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenCameraSampleIsBlocked_failsWhenTheCameraIsUsed() throws Exception {
        final var text = START + "    def Camera \"c\"\n    {\n        float focalLength.timeSamples = {0: None}\n"
                + "    }\n" + END;

        model = read(text);
        try (final var animated = animated(text)) {
            final var camera = primAt(animated, "/Root/c").camera();
            final var exception = assertThrows(GeometryDataException.class, () -> camera.camera("c"));
            assertTrue(exception.getMessage().startsWith("Prim /Root/c: "));
        }
    }

    /**
     * Skeletons and skeletal animations keep their arrays in the heap.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedSkeleton_keepsItsArrays() throws Exception {
        try (final var animated = animated(START + """
                    def Skeleton "s"
                    {
                        uniform token[] joints = ["a", "a/b"]
                        uniform matrix4d[] bindTransforms = [""" + IDENTITY + ", " + IDENTITY + """
                ]
                        uniform matrix4d[] restTransforms = [""" + IDENTITY + ", " + IDENTITY + """
                ]
                        uniform float[] other = [1]
                        uniform float other.timeSamples = {0: 1}
                    }
                    def SkelAnimation "a"
                    {
                        uniform token[] joints = ["a/b"]
                        uniform token[] blendShapes = ["smile"]
                        float3[] translations = [(1, 2, 3)]
                        quatf[] rotations.timeSamples = {0: [(1, 0, 0, 0)], 1: [(0, 1, 0, 0)]}
                        half3[] scales = None
                        half3[] scales.timeSamples = {2: [(1, 1, 1)]}
                        float[] blendShapeWeights.timeSamples = {}
                        float[] other = [1]
                        float other.timeSamples = {0: 1}
                    }
                """ + END)) {
            final var skeleton = primAt(animated, "/Root/s");
            final var animation = primAt(animated, "/Root/a");

            assertEquals(List.of("a", "a/b"), skeleton.tokens("joints"));
            assertEquals(2 * MATRIX_VALUES, skeleton.numbers("bindTransforms").length);
            assertEquals(2 * MATRIX_VALUES, skeleton.numbers("restTransforms").length);
            assertNull(skeleton.numbers("other"));
            assertEquals(List.of("a/b"), animation.tokens("joints"));
            assertEquals(List.of("smile"), animation.tokens("blendShapes"));
            assertArrayEquals(new double[]{1.0, 2.0, 3.0}, animation.numbers("translations"), 0.0);
            assertNull(animation.samples("translations"));
            assertEquals(2, animation.samples("rotations").size());
            assertEquals(1, animation.samples("scales").size());
            assertNull(animation.samples("blendShapeWeights"));
            assertNull(animation.numbers("other"));
        }
    }

    /**
     * Fractional numbers of an array of an animation are kept.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimationArrayHasFractions_keepsThem() throws Exception {
        final var text = START + "    def SkelAnimation \"a\"\n    {\n"
                + "        float3[] translations = [(1.5, 2.5, 3.5)]\n    }\n" + END;

        try (final var animated = animated(text)) {
            assertArrayEquals(new double[]{1.5, 2.5, 3.5},
                    primAt(animated, "/Root/a").numbers("translations"), 0.0);
        }
    }

    /**
     * A value of an array of an animation that is not finite fails with its prim.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimationArrayIsNotFinite_failsOnlyWithAnimation() throws Exception {
        final var text = START + "    def SkelAnimation \"a\"\n    {\n        float3[] translations = [(inf, 0, 0)]\n"
                + "    }\n" + END;

        model = read(text);

        assertTrue(animatedFailure(text).contains("/Root/a"));
    }

    /**
     * The arrays of blend shapes are staged.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedBlendShapes_stagesTheirArrays() throws Exception {
        try (final var animated = animated(START + """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        uniform token[] skel:blendShapes = ["smile", "frown"]
                        rel skel:blendShapeTargets = [</Root/m/smile>, </Root/m/frown>]
                        def BlendShape "smile"
                        {
                            uniform vector3f[] offsets = [(1, 0, 0)]
                            uniform vector3f[] normalOffsets = [(0, 1, 0)]
                            uniform uint[] pointIndices = [2]
                            uniform float[] other = [1]
                        }
                        def BlendShape "frown"
                        {
                            uniform int[] pointIndices = [1]
                        }
                    }
                """ + END)) {
            final var mesh = primAt(animated, "/Root/m");
            final var smile = primAt(animated, "/Root/m/smile");

            assertEquals(List.of("smile", "frown"), mesh.tokens("skel:blendShapes"));
            assertEquals(List.of("/Root/m/smile", "/Root/m/frown"), mesh.tokens("skel:blendShapeTargets"));
            assertEquals(USDAPrim.Type.BLEND_SHAPE, smile.type());
            model = animated;
            assertArrayEquals(new float[]{1.0f, 0.0f, 0.0f}, floats(smile.stagedArray("offsets")), 0.0f);
            assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, floats(smile.stagedArray("normalOffsets")), 0.0f);
            assertArrayEquals(new int[]{2}, ints(smile.stagedArray("pointIndices")));
            assertArrayEquals(new int[]{1}, ints(primAt(animated, "/Root/m/frown").stagedArray("pointIndices")));
            assertNull(smile.stagedArray("other"));
            model = null;
        }
    }

    /**
     * The influences of a mesh are staged with their interpolation and element size, and the skeleton and the
     * animation are inherited.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimatedBinding_readsItAndStagesInfluences() throws Exception {
        model = animated(START + """
                    def SkelRoot "r"
                    {
                        rel skel:skeleton = </Root/r/s>
                        rel skel:animationSource = </Root/r/a>
                        def Mesh "m"
                        {
                            int[] faceVertexCounts = [3]
                            int[] faceVertexIndices = [0, 1, 2]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                            uniform token[] skel:joints = ["a"]
                            matrix4d primvars:skel:geomBindTransform = (
                                (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (5, 0, 0, 1))
                            int[] primvars:skel:jointIndices = [0, 1] (
                                elementSize = 2
                            )
                            float[] primvars:skel:jointWeights = [0.25, 0.75] (
                                elementSize = 2
                            )
                            float[] primvars:skel:other = [1, 2, 3]
                        }
                        def Scope "unbound"
                        {
                            rel skel:skeleton = None
                            rel skel:animationSource = </Root/r/b>
                        }
                    }
                """ + END);

        final var mesh = primAt(model, "/Root/r/m");
        final var influences = mesh.influences();
        assertEquals("/Root/r/s", mesh.skeleton());
        assertEquals("/Root/r/a", mesh.animationSource());
        assertNull(primAt(model, "/Root/r/unbound").skeleton());
        assertEquals("/Root/r/b", primAt(model, "/Root/r/unbound").animationSource());
        assertNull(primAt(model, "/Root").skeleton());
        assertEquals(List.of("a"), mesh.tokens("skel:joints"));
        assertEquals(DEFAULT_GEOM_BIND_X, mesh.geomBindTransform()[TRANSLATION_X], TOLERANCE);
        assertEquals(2, influences.elementSize());
        assertEquals(USDAModel.Interpolation.CONSTANT, influences.indices().interpolation());
        assertEquals(USDAModel.Interpolation.CONSTANT, influences.weights().interpolation());
        assertArrayEquals(new int[]{0, 1}, ints(influences.indices()));
        assertArrayEquals(new float[]{0.25f, 0.75f}, floats(influences.weights()), 0.0f);
        assertTrue(model.getPrimitives().getFirst().attributes().isEmpty());
    }

    /**
     * Primvars of influences never are extra attributes, and a static reading does not use them.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenInfluencePrimvarsOfOneValue_areNotAttributes() throws Exception {
        final var text = meshWith("""
                float[] primvars:skel:jointWeights = [1, 1, 1] (
                    interpolation = "vertex"
                )
                int[] primvars:skel:jointIndices = [0, 0, 0] (
                    interpolation = "vertex"
                )
                int[] primvars:skel:jointIndices:indices.timeSamples = {0: [0]}
                """);
        final var staticOnly = meshWith("float[] primvars:skel:jointWeights = [1, 1, 1]\n"
                + "int[] primvars:skel:jointWeights:indices = [0, 0, 0]\n");

        model = read(staticOnly);
        try (final var other = read(text)) {
            assertTrue(model.getPrimitives().getFirst().attributes().isEmpty());
            assertTrue(other.getPrimitives().getFirst().attributes().isEmpty());
        }
        assertTrue(animatedFailure(staticOnly).contains("Indexed joint influences"));
    }

    /**
     * Wrong influences and geometry bind transforms fail only with animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenBindingIsInvalid_failsOnlyWithAnimation() throws Exception {
        final var weights = "float[] primvars:skel:jointWeights = [1]\n";
        final var indices = "int[] primvars:skel:jointIndices = [0]\n";
        final var cases = Map.of(
                weights, "primvars:skel:jointIndices",
                indices, "primvars:skel:jointWeights",
                indices + "float[] primvars:skel:jointWeights = [1, 0] (\n elementSize = 2\n)\n", "element sizes",
                "int[] primvars:skel:jointIndices = [0] (\n elementSize = 0\n)\n" + weights, "elementSize",
                "int[] primvars:skel:jointIndices = [0] (\n elementSize = \"a\"\n)\n" + weights, "elementSize",
                indices + "float[] primvars:skel:jointWeights = [1] (\n interpolation = \"x\"\n)\n", "interpolation",
                "float[] primvars:skel:jointIndices = [0]\n" + weights, "int[]",
                "matrix4d primvars:skel:geomBindTransform = ((1, 0), (0, 1))\n", "geomBindTransform",
                "matrix4d primvars:skel:geomBindTransform = \"x\"\n", "geomBindTransform");

        for (final var entry : cases.entrySet()) {
            final var text = meshWith(entry.getKey());
            try (final var read = read(text)) {
                assertNull(read.getStructure());
            }
            final var message = animatedFailure(text);
            assertTrue(message.contains(entry.getValue()), message);
            assertTrue(message.contains("/Root/m"), message);
        }
    }

    /**
     * Dual quaternion skinning, which can be inherited, fails for a skinned mesh with animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenDualQuaternionSkinning_failsOnlyWithAnimation() throws Exception {
        final var method = "uniform token skel:skinningMethod = \"dualQuaternion\"\n";
        final var own = START + SKINNED.replace("def Mesh \"m\"\n        {\n", "def Mesh \"m\"\n        {\n" + method)
                + END;
        final var inherited = START + SKINNED.replace("rel skel:skeleton", method + "rel skel:skeleton") + END;

        model = read(own);

        assertTrue(animatedFailure(own).contains("dualQuaternion"));
        assertTrue(animatedFailure(inherited).contains("/Root/r/m"));
        assertEquals("", animatedFailure(START + SKINNED.replace("rel skel:skeleton", "rel other") + END));
        assertEquals("", animatedFailure(meshWith(method)));
        assertEquals("", animatedFailure(START + SKINNED.replace("rel skel:skeleton",
                "uniform token skel:skinningMethod = \"classicLinear\"\n rel skel:skeleton") + END));
    }

    /**
     * The times of the layer are those that it declares, else those of its samples.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTimesAreDeclaredOrNot_givesTheTimeline() throws Exception {
        final var declared = """
                #usda 1.0
                (
                    timeCodesPerSecond = 10
                    framesPerSecond = 30
                    startTimeCode = 2
                    endTimeCode = 50
                )
                def Xform "Root"
                {
                """ + SAMPLED_TRANSLATION + END;
        final var frames = "#usda 1.0\n(\n    framesPerSecond = 30\n)\ndef Xform \"Root\"\n{\n" + SAMPLED_TRANSLATION
                + END;

        try (final var first = animated(declared); final var second = animated(frames);
             final var third = animated(START + SAMPLED_TRANSLATION + END)) {
            final var timeline = first.getStructure().timeline();
            assertEquals(TIME_CODES_PER_SECOND, timeline.rate(), 0.0);
            assertEquals(START_TIME_CODE, timeline.start(), 0.0);
            assertEquals(END_TIME_CODE, timeline.end(), 0.0);
            assertEquals(FRAMES_PER_SECOND, second.getStructure().timeline().rate(), 0.0);
            assertEquals(DEFAULT_RATE, third.getStructure().timeline().rate(), 0.0);
            assertEquals(EARLIEST, third.getStructure().timeline().start(), 0.0);
            assertEquals(LATEST, third.getStructure().timeline().end(), 0.0);
        }
    }

    /**
     * Wrong times only fail with animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTimesAreWrong_failsOnlyWithAnimation() throws Exception {
        for (final var metadata : List.of("timeCodesPerSecond = \"a\"", "framesPerSecond = 0",
                "startTimeCode = \"a\"", "startTimeCode = 5\n    endTimeCode = 1")) {
            final var text = "#usda 1.0\n(\n    " + metadata + "\n)\ndef Xform \"Root\"\n{\n" + SAMPLED_TRANSLATION
                    + MESH + END;

            try (final var read = read(text)) {
                assertEquals(1, read.getPrimitives().size());
            }
            assertFalse(animatedFailure(text).isEmpty(), metadata);
        }
    }

    /**
     * Time samples of topology, primvars and the order of the transform fail in both readings.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenSamplesAreNotSupported_failsInBothReadings() throws Exception {
        for (final var line : List.of("normal3f[] primvars:normals.timeSamples = {}",
                "int[] faceVertexCounts.timeSamples = {}", "int[] faceVertexIndices.timeSamples = {}",
                "int[] curveVertexCounts.timeSamples = {}", "uniform token orientation.timeSamples = {}",
                "uniform token type.timeSamples = {}", "texCoord2f[] primvars:st.timeSamples = {}",
                "color3f[] primvars:displayColor.timeSamples = {}", "float[] primvars:custom.timeSamples = {}",
                "int[] primvars:st:indices.timeSamples = {}", "uniform token[] xformOpOrder.timeSamples = {}")) {
            assertTrue(failure(meshWith(line + "\n")).contains("timeSamples"), line);
            assertTrue(animatedFailure(meshWith(line + "\n")).contains("timeSamples"), line);
        }
        for (final var line : List.of("int[] indices.timeSamples = {}", "uniform token elementType.timeSamples = {}",
                "uniform token familyName.timeSamples = {}")) {
            final var text = meshWith("def GeomSubset \"g\"\n{\n" + line + "\n}\n");
            assertTrue(failure(text).contains("timeSamples"), line);
        }
        assertTrue(failure(START + MESH_WITH_MATERIAL
                + material("            uniform token info:id.timeSamples = {}\n", "") + END)
                .contains("timeSamples"));
    }

    /**
     * Time samples that only matter to animation fail only with it.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenAnimationSamplesAreNotSupported_failsOnlyWithAnimation() throws Exception {
        final var texts = new ArrayList<String>();
        for (final var line : List.of("float[] primvars:skel:jointWeights.timeSamples = {}",
                "int[] primvars:skel:jointIndices.timeSamples = {}",
                "matrix4d primvars:skel:geomBindTransform.timeSamples = {}",
                "uniform token[] skel:joints.timeSamples = {}")) {
            texts.add(meshWith(line + "\n"));
        }
        texts.add(prim("Xform", "token skel:skinningMethod.timeSamples = {}"));
        texts.add(prim("Skeleton", "uniform token[] joints.timeSamples = {}"));
        texts.add(prim("Skeleton", "uniform matrix4d[] restTransforms.timeSamples = {}"));
        texts.add(prim("SkelAnimation", "uniform token[] joints.timeSamples = {}"));
        texts.add(prim("SkelAnimation", "uniform token[] blendShapes.timeSamples = {}"));
        texts.add(prim("BlendShape", "uniform vector3f[] offsets.timeSamples = {}"));
        texts.add(prim("BlendShape", "uniform uint[] pointIndices.timeSamples = {}"));

        for (final var text : texts) {
            try (final var read = read(text)) {
                assertNull(read.getStructure());
            }
            assertTrue(animatedFailure(text).contains("timeSamples"), text);
        }
    }

    /**
     * Time samples of attributes that the reader does not use are skipped in both readings.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenSamplesAreNotUsed_skipsThem() throws Exception {
        final var text = START + """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        float3[] extent.timeSamples = {0: [(0, 0, 0), (1, 1, 0)], 1: None}
                        token purpose.timeSamples = {0: "render"}
                        custom float note.timeSamples = {0: 1}
                        int[] holeIndices.timeSamples = {0: [0]}
                        int[] primvars:ids.timeSamples = {0: [0]}
                        uniform token subdivisionScheme.timeSamples = {0: "none"}
                        def GeomSubset "g"
                        {
                            float other.timeSamples = {0: 1}
                        }
                    }
                    def Camera "c"
                    {
                        float3[] extent.timeSamples = {0: [(0, 0, 0)]}
                    }
                    def Material "material"
                    {
                        float inputs:x.timeSamples = {0: 1}
                    }
                    over "o"
                    {
                        point3f[] points.timeSamples = {0: [(0, 0, 0)]}
                    }
                """ + END;

        model = read(text);
        try (final var animated = animated(text)) {
            assertEquals(1, model.getPrimitives().size());
            assertEquals(1, animated.getPrimitives().size());
            assertEquals(0.0, animated.getStructure().timeline().duration(), 0.0);
        }
    }

    /**
     * Without default value, the earliest sample is the value of the points in both readings, whatever the order of
     * the samples, and an animated reading keeps the frames by their time, with the last sample of a repeated one.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenUnsortedPointSamplesWithoutDefault_usesEarliestAndKeepsFrames() throws Exception {
        final var text = triangle("point3f[] points.timeSamples = {2: " + FIRST_POINTS + ", 1: " + SECOND_POINTS
                + ", -0.0: " + THIRD_POINTS + ", 2: " + DEFAULT_POINTS + ", 0: " + SECOND_POINTS + "}\n");

        model = read(text);
        assertArrayEquals(SECOND_VALUES, floats(model.getPrimitives().getFirst().points()));
        assertNull(model.getFrames());

        try (final var animated = animated(text)) {
            final var frames = primAt(animated, SAMPLED_PATH).pointFrames();
            assertEquals(List.of(0.0, 1.0, THIRD_TIME), frames.stream().map(USDAModel.Frame::time).toList());
            assertArrayEquals(SECOND_VALUES, frame(animated, frames.get(0)));
            assertArrayEquals(SECOND_VALUES, frame(animated, frames.get(1)));
            assertArrayEquals(DEFAULT_VALUES, frame(animated, frames.get(2)));
            assertTrue(frames.stream().allMatch(frame -> frame.offset() % ELEMENT_BYTES == 0));
            assertTrue(primAt(animated, SAMPLED_PATH).normalFrames().isEmpty());
        }
    }

    /**
     * The default value wins over the samples in both readings, before or after them.
     *
     * @param defaultFirst true if the default value comes before the samples.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenPointsHaveDefaultAndSamples_usesDefault(final boolean defaultFirst) throws Exception {
        final var value = "point3f[] points = " + DEFAULT_POINTS + "\n";
        final var samples = "point3f[] points.timeSamples = {0: " + FIRST_POINTS + ", 1: " + SECOND_POINTS + "}\n";
        final var text = triangle(defaultFirst ? value + samples : samples + value);

        model = read(text);
        assertArrayEquals(DEFAULT_VALUES, floats(model.getPrimitives().getFirst().points()));

        try (final var animated = animated(text)) {
            animated.getStaging().openFileAccess();
            final var points = animated.getPrimitives().getFirst().points();
            assertArrayEquals(DEFAULT_VALUES,
                    animated.getStaging().readFloats(points.offset(), (int) points.count()));
            final var frames = primAt(animated, SAMPLED_PATH).pointFrames();
            assertArrayEquals(FIRST_VALUES, frame(animated, frames.get(0)));
            assertArrayEquals(SECOND_VALUES, frame(animated, frames.get(1)));
        }
    }

    /**
     * A static reading stages no sample after a default value, and only the earliest one of sorted samples without it.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenStaticReadingOfSamples_stagesNothingElse() throws Exception {
        final var value = "point3f[] points = " + FIRST_POINTS + "\n";
        final var samples = "point3f[] points.timeSamples = {0: " + FIRST_POINTS + ", 1: " + SECOND_POINTS + "}\n";

        try (final var plain = read(triangle(value));
             final var withDefault = read(triangle(value + samples));
             final var withoutDefault = read(triangle(samples))) {
            final var size = Files.size(plain.getStaging().getPath());
            assertEquals(size, Files.size(withDefault.getStaging().getPath()));
            assertEquals(size, Files.size(withoutDefault.getStaging().getPath()));
        }
    }

    /**
     * The interpolation of normals can be declared without a value, or after the samples.
     *
     * @param interpolation interpolation.
     * @param elements      number of normals that it needs in a triangle.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @CsvSource({"vertex,3", "faceVarying,3", "uniform,1", "constant,1"})
    void read_whenNormalSamplesDeclareInterpolation_keepsIt(final String interpolation, final int elements)
            throws Exception {
        final var array = "[" + String.join(", ", Collections.nCopies(elements, "(0, 0, 1)")) + "]";
        final var metadata = " (interpolation = \"" + interpolation + "\")";
        final var samples = "normal3f[] normals.timeSamples = {0: " + array + ", 1: " + array + "}";
        final var points = "point3f[] points = " + FIRST_POINTS + "\n";
        final var expected = USDAModel.Interpolation.valueOf(
                "faceVarying".equals(interpolation) ? "FACE_VARYING" : interpolation.toUpperCase(Locale.ROOT));

        for (final var lines : List.of("normal3f[] normals" + metadata + "\n" + samples,
                samples + metadata,
                "normal3f[] normals = " + array + "\n" + samples + metadata,
                samples + "\nnormal3f[] normals = " + array + metadata)) {
            final var text = triangle(points + lines + "\n");
            try (final var read = read(text); final var animated = animated(text)) {
                assertEquals(expected, read.getPrimitives().getFirst().normals().interpolation(), lines);
                assertEquals(expected, animated.getPrimitives().getFirst().normals().interpolation(), lines);
                final var frames = primAt(animated, SAMPLED_PATH).normalFrames();
                assertEquals(2, frames.size(), lines);
                assertEquals(elements, frames.getFirst().elements(), lines);
            }
        }
    }

    /**
     * Normals that only declare a value with samples have one normal for each point.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNormalSamplesDeclareNothing_areByVertex() throws Exception {
        model = read(triangle("point3f[] points = " + FIRST_POINTS + "\nnormal3f[] normals.timeSamples = {1: "
                + SECOND_POINTS + ", 0: " + THIRD_POINTS + "}\n"));

        final var normals = model.getPrimitives().getFirst().normals();

        assertEquals(USDAModel.Interpolation.VERTEX, normals.interpolation());
        assertArrayEquals(THIRD_VALUES, floats(normals));
    }

    /**
     * {@code primvars:normals} wins over the samples of {@code normals}, whatever is wrong with them, and the frames of
     * points stay aligned.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPrimvarNormals_ignoresNormalSamples() throws Exception {
        final var text = triangle("normal3f[] normals.timeSamples = {0: [(1, 0)], 1: None}\n"
                + "point3f[] points.timeSamples = {0: " + FIRST_POINTS + "}\n"
                + "normal3f[] primvars:normals = " + SECOND_POINTS + " (interpolation = \"vertex\")\n");

        model = read(text);
        assertArrayEquals(SECOND_VALUES, floats(model.getPrimitives().getFirst().normals()));

        try (final var animated = animated(text)) {
            final var prim = primAt(animated, SAMPLED_PATH);
            assertTrue(prim.normalFrames().isEmpty());
            assertEquals(0, prim.pointFrames().getFirst().offset() % ELEMENT_BYTES);
            assertArrayEquals(FIRST_VALUES, frame(animated, prim.pointFrames().getFirst()));
        }
    }

    /**
     * An animated reading fails on any sample that cannot be a frame, naming the prim and the attribute.
     */
    @Test
    void read_whenSampleIsNotAFrame_failsWithAnimation() {
        final var points = "point3f[] points = " + FIRST_POINTS + "\n";
        final var errors = Map.of(
                points + "point3f[] points.timeSamples = {0: [(0, 0, 0)]}", "1 elements",
                "point3f[] points.timeSamples = {0: " + FIRST_POINTS + ", 1: []}", "0 elements",
                "point3f[] points.timeSamples = {0: [], 1: " + FIRST_POINTS + "}", "3 elements",
                points + "point3f[] points.timeSamples = {0: None}", "blocked",
                "point3f[] points.timeSamples = {0: None}", "blocked",
                points + "point3f[] points.timeSamples = {0: [(0, 0)]}", "whole elements",
                points + "point3f[] points.timeSamples = {0: [(inf, 0, 0)]}", "not finite",
                points + "float2[] points.timeSamples = {}", "components",
                points + "normal3f[] normals = " + FIRST_POINTS + "\nnormal3f[] normals.timeSamples = {0: []}",
                "0 elements",
                points + "normal3f[] normals.timeSamples = {0: " + FIRST_POINTS + "} (interpolation = \"wrong\")",
                "unknown interpolation");

        errors.forEach((lines, error) -> {
            final var message = animatedFailure(triangle(lines + "\n"));
            assertTrue(message.contains(SAMPLED_PATH), message);
            assertTrue(message.contains(error), message);
        });
    }

    /**
     * A static reading ignores the errors of the samples that it does not use.
     */
    @Test
    void read_whenUnusedSampleIsNotValid_staticReadingSucceeds() {
        final var points = "point3f[] points = " + FIRST_POINTS + "\n";
        final var bad = "point3f[] points.timeSamples = {0: [(inf, 0)], 1: None}\n";

        for (final var lines : List.of(points + bad, bad + points,
                points + "float2[] points.timeSamples = {0: [(0, 0)]}\n",
                "point3f[] points.timeSamples = {0: " + FIRST_POINTS + ", 1: [(inf, 0)], 2: None, 3: []}\n",
                "point3f[] points.timeSamples = {1: [(inf, 0)], 0: " + FIRST_POINTS + "}\n",
                points + "normal3f[] normals.timeSamples = {0: None}\n")) {
            assertEquals("", failure(triangle(lines)), lines);
        }
    }

    /**
     * A static reading fails if the sample that it uses is not valid, and a blocked one gives no value.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenEarliestSampleIsNotValid_staticReadingFails() throws Exception {
        assertTrue(failure(triangle("point3f[] points.timeSamples = {1: " + FIRST_POINTS + ", 0: [(0, 0)]}\n"))
                .contains("whole elements"));
        assertTrue(failure(triangle("point3f[] points.timeSamples = {0: [(inf, 0, 0)]}\n")).contains("not finite"));
        assertTrue(failure(triangle("float2[] points.timeSamples = {}\n")).contains("components"));
        assertTrue(failure(triangle("point3f[] points.timeSamples = {0: None, 1: " + FIRST_POINTS + "}\n"))
                .contains("Missing points"));

        model = read(triangle("point3f[] points = " + FIRST_POINTS
                + "\nnormal3f[] normals.timeSamples = {0: None}\n"));

        assertNull(model.getPrimitives().getFirst().normals());
    }

    /**
     * Empty dictionaries count as no samples.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenSamplesAreEmpty_keepsNoFrames() throws Exception {
        try (final var animated = animated(triangle("point3f[] points = " + FIRST_POINTS
                + "\npoint3f[] points.timeSamples = {}\nnormal3f[] normals.timeSamples = {}\n"))) {
            assertNull(animated.getFrames());
            assertNull(animated.getPrimitives().getFirst().normals());
            assertTrue(primAt(animated, SAMPLED_PATH).pointFrames().isEmpty());
        }
        assertTrue(failure(triangle("point3f[] points.timeSamples = {}\n")).contains("Missing points"));
    }

    /**
     * Points and curves have frames too, and the times of the samples give the duration of the animation.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenPointsAndCurvesHaveSamples_keepsFrames() throws Exception {
        final var text = START + """
                    def Points "p"
                    {
                        point3f[] points.timeSamples = {0: [(0, 0, 0)], 24: [(1, 0, 0)]}
                    }
                    def BasisCurves "c"
                    {
                        uniform token type = "linear"
                        int[] curveVertexCounts = [2]
                        point3f[] points.timeSamples = {0: [(0, 0, 0), (1, 0, 0)], 24: [(0, 0, 1), (1, 0, 1)]}
                    }
                """ + END;

        try (final var animated = animated(text)) {
            assertEquals(ONE_SECOND_TIME, primAt(animated, "/Root/p").pointFrames().getLast().time(), 0.0);
            assertEquals(2, primAt(animated, "/Root/c").pointFrames().size());
            assertEquals(1.0, animated.getStructure().timeline().duration(), TOLERANCE);
        }
    }

    /**
     * Closing the model deletes the temporary file of the frames.
     *
     * @throws Exception never happens.
     */
    @Test
    void close_whenModelHasFrames_deletesTemporaryFiles() throws Exception {
        final var animated = animated(triangle("point3f[] points.timeSamples = {0: " + FIRST_POINTS + "}\n"));
        final var path = animated.getFrames().getPath();
        assertTrue(Files.exists(path));

        animated.close();

        assertFalse(Files.exists(path));
        assertNull(animated.getFrames());
    }

    /**
     * The file of the frames that have been handed over is not deleted by closing the model.
     *
     * @throws Exception never happens.
     */
    @Test
    void close_whenFramesAreTaken_keepsTheirFile() throws Exception {
        final var animated = animated(triangle("point3f[] points.timeSamples = {0: " + FIRST_POINTS + "}\n"));
        final var frames = animated.takeFrames();
        final var path = frames.getPath();
        try {
            assertNull(animated.takeFrames());

            animated.close();

            assertTrue(Files.exists(path));
        } finally {
            frames.close();
        }
        assertFalse(Files.exists(path));
    }

    /**
     * A reading that fails leaves no temporary file, and neither does one without frames to keep.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenReadingWithSamplesFails_deletesTemporaryFiles() throws Exception {
        final var before = temporaryFiles();
        final var samples = "point3f[] points.timeSamples = {0: " + FIRST_POINTS + ", 1: []}\n";

        animatedFailure(triangle(samples));
        animatedFailure(triangle("point3f[] points.timeSamples = {0: " + FIRST_POINTS + "}\n")
                + "def Broken {");
        animated(triangle("point3f[] points.timeSamples = {}\n" + "point3f[] points = " + FIRST_POINTS + "\n"))
                .close();

        assertEquals(before, temporaryFiles());
    }

    /**
     * The message of a missing material of a text layer tells the line of the binding and the prim.
     */
    @Test
    void read_whenMaterialDoesNotExist_tellsLineAndPrim() {
        assertEquals("Line 15, prim /Root/m: the material /Root/Material is not a Material prim of the layer",
                failure(START + MESH_WITH_MATERIAL + END));
    }

    /**
     * Without a text there are no lines, so an error out of every prim only tells what is wrong.
     */
    @Test
    void layerMetadata_whenInvalidAndNoText_throwsWithoutLocation() {
        final var reader = new USDASceneReader();

        final var e = assertThrows(GeometryDataException.class,
                () -> reader.layerMetadata("metersPerUnit", "x"));

        assertTrue(e.getMessage().startsWith("Invalid "));
    }

    /**
     * Without a text there are no lines, so the location of an error in a prim is its path.
     *
     * @throws GeometryDataException if the prim cannot be started.
     */
    @Test
    void arrayAttribute_whenWrongTypeAndNoText_tellsOnlyPrim() throws GeometryDataException {
        final var reader = readerInPrim(new USDASceneReader(), "Mesh");

        final var e = assertThrows(GeometryDataException.class,
                () -> reader.arrayAttribute("float[]", POINTS, false));

        assertTrue(e.getMessage().startsWith("Prim /p: Array 'points'"));
    }

    /**
     * A float of a staged array is taken as it is, and rejected when it is not finite.
     *
     * @throws GeometryDataException if the prim cannot be started.
     */
    @Test
    void number_whenFloatOfStagedArrayNotFinite_throwsGeometryDataException() throws GeometryDataException {
        final var reader = readerInPrim(new USDASceneReader(), "Mesh");
        final var sink = reader.arrayAttribute("point3f[]", POINTS, false);

        final var e = assertThrows(GeometryDataException.class, () -> sink.number(NOT_A_NUMBER));

        assertEquals("Prim /p: Array 'points' has a value that is not finite: NaN", e.getMessage());
    }

    /**
     * The sink of a primvar gives floats to the sink of its values.
     *
     * @throws GeometryDataException if the prim cannot be started.
     */
    @Test
    void number_whenFloatOfJointWeights_givesItToSinkOfValues() throws GeometryDataException {
        final var reader = readerInPrim(new USDASceneReader(true, INFLUENCES), "Mesh");
        final var sink = reader.arrayAttribute("float[]", "primvars:skel:jointWeights", false);

        final var e = assertThrows(GeometryDataException.class, () -> sink.number(NOT_A_NUMBER));

        assertTrue(e.getMessage().endsWith("has a value that is not finite: NaN"));
        assertFalse(sink.isInHeap());
    }

    /**
     * The sinks that stage or only check their values do not keep them in the heap.
     *
     * @throws GeometryDataException if the prims cannot be started.
     */
    @Test
    void isInHeap_whenStagedOrCheckedArrays_returnsFalse() throws GeometryDataException {
        final var mesh = readerInPrim(new USDASceneReader(true, INFLUENCES), "Mesh");
        final var curves = readerInPrim(new USDASceneReader(), "BasisCurves");

        assertFalse(mesh.arrayAttribute("point3f[]", POINTS, false).isInHeap());
        assertFalse(mesh.arrayAttribute("int[]", "faceVertexIndices", false).isInHeap());
        assertFalse(mesh.arrayAttribute("int[]", "faceVertexCounts", false).isInHeap());
        assertFalse(mesh.arrayAttribute("int[]", "primvars:skel:jointIndices", false).isInHeap());
        assertFalse(curves.arrayAttribute("int[]", "curveVertexCounts", false).isInHeap());
    }

    /**
     * The arrays of a skeleton are kept in the heap.
     *
     * @throws GeometryDataException if the prim cannot be started.
     */
    @Test
    void isInHeap_whenArrayOfSkeleton_returnsTrue() throws GeometryDataException {
        final var reader = readerInPrim(new USDASceneReader(true, INFLUENCES), "Skeleton");

        assertTrue(reader.arrayAttribute("matrix4d[]", "bindTransforms", true).isInHeap());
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
     * Creates a layer with a mesh of a triangle without points.
     *
     * @param lines lines of the points and other attributes of the mesh.
     * @return text of the layer.
     */
    private static String triangle(final String lines) {
        return START + "    def Mesh \"m\"\n    {\n" + TRIANGLE_TOPOLOGY + lines + "    }\n" + END;
    }

    /**
     * Reads the values of a frame.
     *
     * @param read  model of an animated reading.
     * @param frame frame.
     * @return the values.
     * @throws Exception if the staging cannot be read.
     */
    private static float[] frame(final USDAModel read, final USDAModel.Frame frame) throws Exception {
        final var frames = read.getFrames();
        frames.openFileAccess();
        try {
            return frames.readFloats(frame.offset(), (int) frame.elements() * XYZ);
        } finally {
            frames.closeFileAccess();
        }
    }

    /**
     * Gets the temporary files of the staged data that exist.
     *
     * @return names of the files.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<String> temporaryFiles() throws IOException {
        try (final var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith("irurueta-json-")).sorted().toList();
        }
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
     * Reads a layer with what animates it.
     *
     * @param text text of the layer.
     * @return the model.
     * @throws Exception if the layer cannot be read.
     */
    private static USDAModel animated(final String text) throws Exception {
        return new USDASceneReader(true, INFLUENCES)
                .read(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Reads a layer with what animates it and expects it to fail.
     *
     * @param text text of the layer.
     * @return message of the exception, or an empty text if it was read.
     */
    private static String animatedFailure(final String text) {
        try (final var read = animated(text)) {
            assertNotNull(read);
            return "";
        } catch (final GeometryDataException e) {
            return e.getMessage();
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Gets a prim of an animated reading.
     *
     * @param read model of the reading.
     * @param path path of the prim.
     * @return the prim.
     */
    private static USDAPrim primAt(final USDAModel read, final String path) {
        return read.getStructure().prims().stream().filter(prim -> prim.path().equals(path)).findFirst()
                .orElseThrow();
    }

    /**
     * Starts a prim named {@code p} in a reader, without reading any text.
     *
     * @param reader reader.
     * @param type   type of the prim.
     * @return the reader.
     * @throws GeometryDataException if the prim cannot be started.
     */
    private static USDASceneReader readerInPrim(final USDASceneReader reader, final String type)
            throws GeometryDataException {
        reader.beginPrim(USDFormat.SPECIFIER_DEF, type, "p", Map.of());
        return reader;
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
