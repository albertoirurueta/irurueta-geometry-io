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
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.internal.core.GeometryFormatDetector;
import com.irurueta.geometry.io.internal.usd.USDASceneReader;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.List;
import java.util.function.IntFunction;
import java.util.function.IntUnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link USDZReader}.
 */
class USDZReaderTest {

    /**
     * Identity matrix in USDA.
     */
    private static final String IDENTITY = "((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))";

    /**
     * Animated layer with a skeleton root that is translated 5 units in Z, with a skinned mesh that has a blend shape
     * and a geometry bind transform that translates 3 units in X, skinned points and skinned lines.
     */
    private static final String SKINNED_LAYER = """
            #usda 1.0
            (
                timeCodesPerSecond = 10
                startTimeCode = 0
                endTimeCode = 10
            )

            def Material "red"
            {
                token outputs:surface.connect = </red/surface.outputs:surface>
                def Shader "surface"
                {
                    uniform token info:id = "UsdPreviewSurface"
                    color3f inputs:diffuseColor = (1, 0, 0)
                }
            }

            def SkelRoot "root"
            {
                double3 xformOp:translate = (0, 0, 5)
                uniform token[] xformOpOrder = ["xformOp:translate"]
                rel skel:skeleton = </root/skeleton>
                rel skel:animationSource = </root/animation>
                def Skeleton "skeleton"
                {
                    uniform token[] joints = ["a", "a/b"]
                    uniform matrix4d[] bindTransforms = [%1$s, %1$s]
                }
                def SkelAnimation "animation"
                {
                    uniform token[] joints = ["a"]
                    float3[] translations.timeSamples = {0: [(0, 0, 0)], 10: [(2, 0, 0)]}
                }
                def Mesh "mesh"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                    rel material:binding = </red>
                    matrix4d primvars:skel:geomBindTransform = ((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (3, 0, 0, 1))
                    int[] primvars:skel:jointIndices = [0, 1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    float[] primvars:skel:jointWeights = [1, 1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    uniform token[] skel:blendShapes = ["smile"]
                    rel skel:blendShapeTargets = [</root/mesh/smile>]
                    def BlendShape "smile"
                    {
                        uniform vector3f[] offsets = [(0, 0, 1)]
                        uniform vector3f[] normalOffsets = [(0, 1, 0)]
                        uniform uint[] pointIndices = [1]
                    }
                }
                def Points "points"
                {
                    point3f[] points = [(0, 0, 0), (1, 0, 0)]
                    int[] primvars:skel:jointIndices = [1] (
                        elementSize = 1
                        interpolation = "constant"
                    )
                    float[] primvars:skel:jointWeights = [1] (
                        elementSize = 1
                        interpolation = "constant"
                    )
                }
                def BasisCurves "lines"
                {
                    uniform token type = "linear"
                    int[] curveVertexCounts = [2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0)]
                    int[] primvars:skel:jointIndices = [0, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    float[] primvars:skel:jointWeights = [1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                }
            }
            """.formatted(IDENTITY);

    /**
     * Animated layer with a triangle mesh under a parent that is translated and whose translation is animated.
     */
    private static final String ANIMATED_LAYER = """
            #usda 1.0
            (
                timeCodesPerSecond = 10
            )

            def Xform "parent"
            {
                double3 xformOp:translate = (0, 2, 0)
                double3 xformOp:translate.timeSamples = {0: (0, 2, 0), 20: (0, 4, 0)}
                uniform token[] xformOpOrder = ["xformOp:translate"]

                def Mesh "mesh"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                }
            }
            """;

    /**
     * Number of chunks of the skinned layer.
     */
    private static final int SKINNED_CHUNKS = 3;

    /**
     * Duration in seconds of the skinned layer.
     */
    private static final double SKINNED_DURATION = 1.0;

    /**
     * Positions in the scene of the skinned mesh when it is translated as its geometry bind transform does.
     */
    private static final float[] PLACED_POSITIONS = {3, 0, 5, 4, 0, 5, 3, 1, 5};

    /**
     * Translation in X of the geometry bind transform of the skinned mesh.
     */
    private static final double GEOMETRY_BIND_X = 3.0;

    /**
     * Position in a matrix in column-major order of the translation in X.
     */
    private static final int MATRIX_TRANSLATION_X = 12;

    /**
     * Positions of the triangle of a mesh.
     */
    private static final float[] TRIANGLE_POSITIONS = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Height in Y of the parent of the animated layer in the rest pose.
     */
    private static final double PARENT_HEIGHT = 2.0;

    /**
     * Height in Z of the skeleton root of the skinned layer.
     */
    private static final double ROOT_HEIGHT = 5.0;

    /**
     * Limit of joints of a chunk that holds a triangle with one influence per vertex.
     */
    private static final int JOINT_LIMIT = 3;

    /**
     * Name of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_OBJ = "M1112.obj";

    /**
     * Name of the material library of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_MTL = "M1112.mtl";

    /**
     * Name of the JPEG image used by the OBJ file with materials and textures.
     */
    private static final String JPEG_IMAGE = "hierronegro.jpg";

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of triangles of the long mesh.
     */
    private static final int LONG_TRIANGLES = 50;

    /**
     * Tolerance to compare floats.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Unit of the files that the tests write.
     */
    private static final double METERS_PER_UNIT = 0.5;

    /**
     * Index of the last row and column of a 4x4 matrix.
     */
    private static final int MATRIX_LAST = 3;

    /**
     * Displacement of the transformed chunk along X.
     */
    private static final float SHIFT = 10.0f;

    /**
     * Prefix of the names of the temporary files of the staged data.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-";

    /**
     * Start of a layer written by hand.
     */
    private static final String START = "#usda 1.0\n(\n    metersPerUnit = 1\n    upAxis = \"Z\"\n)\n";

    /**
     * A mesh with a triangle, written by hand.
     */
    private static final String HAND_TRIANGLE = """
            def Mesh "m"
            {
                int[] faceVertexCounts = [3]
                int[] faceVertexIndices = [0, 1, 2]
                point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
            }
            """;

    /**
     * A mesh with a quad.
     */
    private static final String HAND_QUAD = """
            def Mesh "q"
            {
                int[] faceVertexCounts = [4]
                int[] faceVertexIndices = [0, 1, 2, 3]
                point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
            }
            """;

    /**
     * Positions of the points of two quads that share an edge.
     */
    private static final float[][] TWO_QUADS_POINTS = {
            {0, 0, 0}, {1, 0, 0}, {1, 1, 0}, {0, 1, 0}, {2, 0, 0}, {2, 1, 0}
    };

    /**
     * Point of each corner of two quads that share an edge.
     */
    private static final int[] TWO_QUADS_CORNERS = {0, 1, 2, 3, 1, 4, 5, 2};

    /**
     * Corner of each corner of the triangles of two quads.
     */
    private static final int[] TWO_QUADS_TRIANGLES = {0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7};

    /**
     * Number of corners of a quad.
     */
    private static final int QUAD_CORNERS = 4;

    /**
     * Value of the second coordinate of the texture coordinates of the tests.
     */
    private static final float V = 0.5f;

    /**
     * Value of the second coordinate of the second texture coordinates of the tests.
     */
    private static final float SECOND_V = 1.5f;

    /**
     * Value of the green component of the colors of the tests.
     */
    private static final float GREEN = 0.25f;

    /**
     * Divisor that gives the opacity of an element.
     */
    private static final float OPACITY_DIVISOR = 10.0f;

    /**
     * Value of the extra attribute of the first element.
     */
    private static final float EXTRA_BASE = 100.0f;

    /**
     * Number of quads of the strip that is returned in several chunks.
     */
    private static final int STRIP_QUADS = 4;

    /**
     * Number of extra indexed primvars with which a corner needs too many indices.
     */
    private static final int TOO_MANY_PRIMVARS = 32;

    /**
     * Scene written by hand in the form that another tool exports, with Z up and centimeters.
     */
    private static final String OTHER_TOOL_SCENE = "usd/authored-static-scene.usda";

    /**
     * The same scene written as glTF, which has Y up and meters.
     */
    private static final String OTHER_TOOL_GLTF = "gltf/authored-static-scene.gltf";

    /**
     * Unit declared by the scene of another tool.
     */
    private static final double OTHER_TOOL_METERS_PER_UNIT = 0.01;

    /**
     * Triangles of the scene of another tool: two for each of the six faces of a box and of a floor.
     */
    private static final int OTHER_TOOL_TRIANGLES = 14;

    /**
     * Tolerance to compare positions of the scene of another tool, in meters.
     */
    private static final double POSITION_TOLERANCE = 1e-5;

    /**
     * Hand written layer with animated operations, visibility, a camera and a material.
     */
    private static final String ANIMATED_SCENE_FILE = "usd/authored-animated-scene.usda";

    /**
     * Hand written layer with a skeleton and blend shapes.
     */
    private static final String SKINNED_MORPHED_FILE = "usd/authored-skinned-morphed.usda";

    /**
     * Hand written layer with animated nodes, whose glTF form is {@link #ANIMATED_NODES_GLTF}.
     */
    private static final String ANIMATED_NODES_FILE = "usd/authored-animated-nodes.usda";

    /**
     * glTF form of {@link #ANIMATED_NODES_FILE}.
     */
    private static final String ANIMATED_NODES_GLTF = "gltf/authored-animated-nodes.gltf";

    /**
     * Hand written layer with a skinned mesh, whose glTF form is {@link #SKELETON_GLTF}.
     */
    private static final String SKELETON_FILE = "usd/authored-skeleton.usda";

    /**
     * glTF form of {@link #SKELETON_FILE}.
     */
    private static final String SKELETON_GLTF = "gltf/authored-skeleton.gltf";

    /**
     * Error of the rest pose with respect to the static reading, relative to the size of the model.
     */
    private static final double REST_POSE_TOLERANCE = 1e-5;

    /**
     * Error of an animated position or normal with respect to the value computed by hand.
     */
    private static final double ANIMATED_TOLERANCE = 1e-5;

    /**
     * Error of an angle or of a value that is resampled.
     */
    private static final double RESAMPLED_TOLERANCE = 2e-6;

    /**
     * Largest distance in meters between a USDA file and its glTF form.
     */
    private static final double PAIR_TOLERANCE = 1e-5;

    /**
     * Times in seconds at which pairs of files and conversions are compared, some out of the animation.
     */
    private static final double[] COMPARED_TIMES = {-1.0, 0.0, 0.25, 0.5, 1.0, 1.3, 1.75, 2.0, 5.0};

    /**
     * Cosine of 22.5 degrees.
     */
    private static final double COS_22_5 = 0.9238795325112867;

    /**
     * Sine of 22.5 degrees.
     */
    private static final double SIN_22_5 = 0.3826834323650898;

    /**
     * Cosine of 45 degrees, which is also its sine.
     */
    private static final double COS_45 = 0.7071067811865476;

    /**
     * Points of the faces of the sheet of {@link #SKINNED_MORPHED_FILE}, in the order of the corners.
     */
    private static final int[] SHEET_CORNERS = {0, 1, 3, 0, 3, 2, 2, 3, 5, 2, 5, 4};

    /**
     * Points of the faces of a triangle.
     */
    private static final int[] TRIANGLE_CORNERS = {0, 1, 2};

    /**
     * Columns and rows of vertices of the generated grid, which has 66049 vertices.
     */
    private static final int GRID_SIDE = 257;

    /**
     * Joints of the skeleton of the generated grid.
     */
    private static final int GRID_JOINTS = 64;

    /**
     * Influences of each vertex of the generated grid.
     */
    private static final int GRID_INFLUENCES = 6;

    /**
     * Limit of joints of each chunk of the generated grid.
     */
    private static final int GRID_JOINT_LIMIT = 24;

    /**
     * Times in seconds at which the generated grid is checked.
     */
    private static final double[] GRID_TIMES = {0.0, 0.3, 1.0};

    /**
     * Error of the sum of the weights of a vertex.
     */
    private static final double WEIGHT_SUM_TOLERANCE = 1e-6;

    /**
     * Error of a skinned position of the generated grid, whose coordinates reach several hundreds.
     */
    private static final double GRID_TOLERANCE = 2e-4;

    /**
     * Layer with every feature that the reader skips.
     */
    private static final String SKIPPED_FEATURES_LAYER = """
            #usda 1.0
            (
                timeCodesPerSecond = 10
                endTimeCode = 10
            )

            def Xform "root"
            {
                token purpose.timeSamples = {0: "default", 10: "render"}
                custom float custom:speed.timeSamples = {0: 1, 10: 2}

                def Material "mat"
                {
                    token outputs:surface.connect = </root/mat/surface.outputs:surface>
                    def Shader "surface"
                    {
                        uniform token info:id = "UsdPreviewSurface"
                        float inputs:roughness.timeSamples = {0: 0, 10: 1}
                        float inputs:metallic.timeSamples = {0: 0, 10: 1}
                        token outputs:surface
                    }
                    def Shader "texture"
                    {
                        uniform token info:id = "UsdUVTexture"
                        float4 inputs:scale.timeSamples = {0: (1, 1, 1, 1), 10: (2, 2, 2, 2)}
                        float3 outputs:rgb
                    }
                }

                def Mesh "outside" (
                    prepend apiSchemas = ["SkelBindingAPI", "MaterialBindingAPI"]
                )
                {
                    float3[] extent.timeSamples = {0: [(0, 0, 0), (1, 1, 0)], 10: [(0, 0, 0), (2, 2, 0)]}
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    int[] holeIndices = [0]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    int[] primvars:skel:jointIndices = [0, 0, 0] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    float[] primvars:skel:jointWeights = [1, 1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    uniform token subdivisionScheme = "catmullClark"
                    rel material:binding = </root/mat>
                    rel skel:skeleton = </root/skel/skeleton>
                }

                def SkelRoot "skel"
                {
                    def Skeleton "skeleton"
                    {
                        uniform token[] joints = ["a"]
                        uniform matrix4d[] bindTransforms = [((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))]
                    }

                    def Mesh "inside"
                    {
                        int[] faceVertexCounts = [3]
                        int[] faceVertexIndices = [0, 1, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        uniform token[] skel:blendShapes = ["half"]
                        rel skel:blendShapeTargets = [</root/skel/inside/half>]

                        def BlendShape "half"
                        {
                            uniform vector3f[] offsets = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                            uniform vector3f[] inbetweens:middle = [(0, 0, 2), (0, 0, 2), (0, 0, 2)] (
                                weight = 0.5
                            )
                        }
                    }
                }
            }
            """;

    /**
     * Layer with everything that {@link #next_whenFeatureIsUnsupported_failsNamingItAndItsPrim()} replaces.
     */
    private static final String SUPPORTED_LAYER = """
            #usda 1.0
            (
                timeCodesPerSecond = 10
                endTimeCode = 10
            )

            def Xform "node"
            {
                double3 xformOp:translate = (1, 0, 0)
                uniform token[] xformOpOrder = ["xformOp:translate"]
            }

            def Camera "camera"
            {
                token projection = "perspective"
                float horizontalApertureOffset = 0
                float focalLength = 50
            }

            def SkelRoot "root"
            {
                rel skel:skeleton = </root/skeleton>
                rel skel:animationSource = </root/animation>

                def Skeleton "skeleton"
                {
                    uniform token[] joints = ["a"]
                    uniform matrix4d[] bindTransforms = [((1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1))]
                }

                def SkelAnimation "animation"
                {
                    uniform token[] joints = ["a"]
                    float3[] translations = [(0, 0, 0)]
                }

                def Mesh "mesh"
                {
                    uniform token skel:skinningMethod = "classicLinear"
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                    texCoord2f[] primvars:st = [(0, 0), (1, 0), (0, 1)] (
                        interpolation = "vertex"
                    )
                    int[] primvars:skel:jointIndices = [0, 0, 0] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                    float[] primvars:skel:jointWeights = [1, 1, 1] (
                        elementSize = 1
                        interpolation = "vertex"
                    )
                }
            }
            """;

    /**
     * Duration in seconds of {@link #ANIMATED_SCENE_FILE}.
     */
    private static final double SCENE_DURATION = 4.0;

    /**
     * Time of {@link #ANIMATED_SCENE_FILE} between the first samples.
     */
    private static final double BETWEEN_SAMPLES = 1.5;

    /**
     * Time at the last sample of the rotation of {@link #ANIMATED_SCENE_FILE}.
     */
    private static final double ROTATION_END = 3.0;

    /**
     * Time after the end of {@link #ANIMATED_SCENE_FILE}.
     */
    private static final double AFTER_END = 5.0;

    /**
     * Times at which the lamp of {@link #ANIMATED_SCENE_FILE} is visible.
     */
    private static final double[] VISIBLE_TIMES = {0.0, 0.9, 3.0, 5.0};

    /**
     * Times at which the lamp of {@link #ANIMATED_SCENE_FILE} is hidden.
     */
    private static final double[] HIDDEN_TIMES = {1.0, 2.9};

    /**
     * Aspect ratio of the camera, whose apertures are 30 and 20.
     */
    private static final double CAMERA_ASPECT = 1.5;

    /**
     * Position in Z of the camera at 1 second.
     */
    private static final double CAMERA_Z_AT_ONE = 15.0;

    /**
     * Time, focal length, near plane and far plane of the camera: the focal length goes from 10 to 30 between 1 and 3
     * seconds, and the planes from (1, 100) to (3, 500) in 4 seconds.
     */
    private static final double[][] CAMERA_VALUES = {
            {0.0, 10.0, 1.0, 100.0}, {1.5, 15.0, 1.75, 250.0}, {2.0, 20.0, 2.0, 300.0}, {2.5, 25.0, 2.25, 350.0},
            {5.0, 30.0, 3.0, 500.0}};

    /**
     * Vertical aperture of the camera divided by 2.
     */
    private static final double HALF_APERTURE = 10.0;

    /**
     * Vertices of the mesh of the pair with animated nodes.
     */
    private static final int NODES_VERTICES = 4;

    /**
     * Vertices of the mesh of the pair with a skeleton.
     */
    private static final int SKELETON_VERTICES = 6;

    /**
     * Number of values of a matrix of 4 rows and 4 columns.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of values of a column of such matrix.
     */
    private static final int COLUMN = 4;

    /**
     * Position of the translation in Z of a column-major matrix.
     */
    private static final int TRANSLATION_Z = 14;

    /**
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the default state of the reader.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenCreated_hasDefaultState() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var file = layer("a.usda", START + HAND_TRIANGLE);

        try (var empty = new USDZReader();
             var withFile = new USDZReader(file);
             var withListener = new USDZReader(listener);
             var both = new USDZReader(file, listener)) {
            assertFalse(empty.isReady());
            assertFalse(withListener.isReady());
            assertTrue(withFile.isReady());
            assertTrue(both.isReady());
            assertSame(listener, both.getListener());
            assertNull(empty.getMetersPerUnit());
            assertNull(withFile.getUpAxis());
            assertEquals(GeometryFormat.USDZ, empty.getGeometryFormat());
            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, empty.getMaxVerticesInChunk());
            assertFalse(withFile.hasTemporaryFiles());
            assertFalse(withFile.isPackaged());
            assertNull(withFile.getTextureFileName());
        }
    }

    /**
     * Checks that text layers and packages with a text layer are valid and that other files are not, without locking
     * the reader.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenUsdaOrNot_returnsExpectedResult() throws Exception {
        final var plain = layer("a.usda", START + HAND_TRIANGLE);
        final var packaged = write(triangleSource(), "a.usdz", USDLayerEncoding.USDA, true);
        final var crate = write(triangleSource(), "a.usdc", USDLayerEncoding.USDC, false);
        final var packagedCrate = write(triangleSource(), "b.usdz", USDLayerEncoding.USDC, true);
        final var text = layer("a.txt", "hello world");
        final var notLayer = zip("c.usdz", "readme.txt", "hello");

        for (final var expected : List.of(plain, packaged)) {
            try (var reader = new USDZReader(expected)) {
                assertTrue(reader.isValidFile());
                assertFalse(reader.isLocked());
            }
        }
        for (final var rejected : List.of(crate, packagedCrate, text, notLayer)) {
            try (var reader = new USDZReader(rejected)) {
                assertFalse(reader.isValidFile());
            }
        }
    }

    /**
     * Checks that validating needs a file and that a locked reader cannot validate.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenNoFileOrLocked_throws() throws Exception {
        try (var empty = new USDZReader();
             var reader = new USDZReader(layer("a.usda", START + HAND_TRIANGLE))) {
            assertThrows(IOException.class, empty::isValidFile);

            reader.read();

            assertThrows(LockedException.class, reader::isValidFile);
        }
    }

    /**
     * Checks that reading needs a file and cannot be started twice.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNotReadyOrLocked_throws() throws Exception {
        try (var empty = new USDZReader();
             var reader = new USDZReader(layer("a.usda", START + HAND_TRIANGLE))) {
            assertThrows(NotReadyException.class, empty::read);

            reader.read();

            assertTrue(reader.isLocked());
            assertThrows(LockedException.class, reader::read);
            assertThrows(LockedException.class, () -> reader.setMaxVerticesInChunk(TRIANGLE_VERTICES));
        }
    }

    /**
     * Checks that a file that is not valid throws, unlocks the reader and leaves no temporary files.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenInvalidFile_throwsGeometryDataExceptionAndUnlocks() throws Exception {
        final var before = temporaryFiles();
        final var broken = layer("broken.usda", START + "def Mesh \"m\" {\n int[] faceVertexCounts = [4]\n"
                + " int[] faceVertexIndices = [0, 1, 2, 3]\n point3f[] points = [(0, 0, 0)]\n}\n");
        final var garbage = layer("garbage.usda", "#usda 1.0\n((((");
        final var notPackage = zip("none.usdz", "readme.txt", "hello");

        for (final var file : List.of(broken, garbage, notPackage)) {
            try (var reader = new USDZReader(file)) {
                assertThrows(GeometryDataException.class, reader::read);

                assertFalse(reader.isLocked());
                assertFalse(reader.hasTemporaryFiles());
                assertFalse(reader.isPackaged());
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a USDC layer, plain or in a package, is detected but fails clearly.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenUsdcLayer_failsSayingItCannotBeRead() throws Exception {
        final var before = temporaryFiles();

        for (final var file : List.of(write(triangleSource(), "a.usdc", USDLayerEncoding.USDC, false),
                write(triangleSource(), "a.usdz", USDLayerEncoding.USDC, true))) {
            assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(file));
            try (var reader = GeometryReader.create(file, null)) {
                assertTrue(reader instanceof USDZReader);
                assertFalse(reader.isValidFile());

                final var e = assertThrows(GeometryDataException.class, reader::read);

                assertTrue(e.getMessage().contains("USDC"));
                assertFalse(reader.isLocked());
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a layer without geometry ends at once.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNoPrims_endsAtOnce() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        try (var reader = new USDZReader(layer("empty.usda", START), listener)) {
            final var iterator = reader.read();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            verify(listener).onReadEnd(reader);
        }
    }

    /**
     * Checks that what {@link USDZWriter} writes as USDA, plain or in a package, is read back equal.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenByUSDZWriter_returnsSameData() throws Exception {
        final var first = triangle(0.0f);
        first.setName("first");
        first.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        first.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 0.25f});
        first.setSecondTextureCoordinatesData(new float[]{0.5f, 0.5f, 1, 1, 0, 1});
        first.addVertexAttribute(new VertexAttribute("weight", 1, new float[]{1, 2, 3}));
        final var second = triangle(2.0f);
        second.setName("second");
        final var colored = triangle(4.0f);
        colored.setColorComponents(RGBA_COMPONENTS);
        colored.setFloatColorData(new float[]{1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0.5f});

        for (final var packaged : List.of(false, true)) {
            final var file = write(sourceOf(first, second, colored), packaged ? "r.usdz" : "r.usda",
                    USDLayerEncoding.USDA, packaged, METERS_PER_UNIT, USDUpAxis.Z);
            try (var reader = new USDZReader(file)) {
                final var chunks = readAll(reader);

                assertEquals(Double.valueOf(METERS_PER_UNIT), reader.getMetersPerUnit());
                assertEquals(USDUpAxis.Z, reader.getUpAxis());
                assertEquals(TRIANGLE_VERTICES, chunks.size());
                assertEquals("first", chunks.get(0).getName());
                assertEquals("second", chunks.get(1).getName());
                for (var i = 0; i < chunks.size(); i++) {
                    final var expected = List.of(first, second, colored).get(i);
                    assertEquals(PrimitiveType.TRIANGLES, chunks.get(i).getPrimitiveType());
                    assertArrayEquals(expected.getVerticesCoordinatesData(),
                            chunks.get(i).getVerticesCoordinatesData(), DELTA);
                    assertArrayEquals(expected.getIndicesData(), chunks.get(i).getIndicesData());
                    assertFalse(chunks.get(i).isTransformAvailable());
                    assertEquals(2.0f * i, chunks.get(i).getMinX(), DELTA);
                    assertEquals(2.0f * i + 1.0f, chunks.get(i).getMaxX(), DELTA);
                }
                assertArrayEquals(first.getNormalsData(), chunks.get(0).getNormalsData(), DELTA);
                assertArrayEquals(first.getTextureCoordinatesData(), chunks.get(0).getTextureCoordinatesData(), DELTA);
                assertArrayEquals(first.getSecondTextureCoordinatesData(),
                        chunks.get(0).getSecondTextureCoordinatesData(), DELTA);
                assertEquals(1, chunks.get(0).getVertexAttributes().size());
                assertEquals("weight", chunks.get(0).getVertexAttributes().get(0).getName());
                assertArrayEquals(new float[]{1, 2, 3}, chunks.get(0).getVertexAttributes().get(0).getValues(), DELTA);
                assertTrue(chunks.get(2).isFloatColorDataAvailable());
                assertEquals(RGBA_COMPONENTS, chunks.get(2).getColorComponents());
                assertArrayEquals(colored.getFloatColorData(), chunks.get(2).getFloatColorData(), DELTA);
                assertFalse(chunks.get(0).isFloatColorDataAvailable());
            }
        }
    }

    /**
     * Checks that chunks of points and lines are read back.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPointsAndLines_returnsThem() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        points.setPrimitiveType(PrimitiveType.POINTS);
        points.setColorComponents(TRIANGLE_VERTICES);
        points.setFloatColorData(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 1});
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 0});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = write(sourceOf(points, lines), "pl.usda", USDLayerEncoding.USDA, false);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(PrimitiveType.POINTS, chunks.get(0).getPrimitiveType());
            assertFalse(chunks.get(0).isIndicesDataAvailable());
            assertArrayEquals(points.getVerticesCoordinatesData(), chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(points.getFloatColorData(), chunks.get(0).getFloatColorData(), DELTA);
            assertEquals(TRIANGLE_VERTICES, chunks.get(0).getColorComponents());
            assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
            assertArrayEquals(lines.getVerticesCoordinatesData(), chunks.get(1).getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that constant arrays are expanded to every vertex and that opacities become the fourth component.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenConstantArraysAndOpacity_expandsThem() throws Exception {
        final var file = layer("constant.usda", START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    color3f[] primvars:displayColor = [(1, 0.5, 0)] (interpolation = "constant")
                    float[] primvars:displayOpacity = [0.25] (interpolation = "constant")
                    normal3f[] normals = [(0, 0, 1)] (interpolation = "constant")
                    float[] primvars:weight = [7] (interpolation = "constant")
                }
                def Points "p"
                {
                    point3f[] points = [(0, 0, 0), (1, 0, 0)]
                    float[] primvars:displayOpacity = [0.5, 1] (interpolation = "vertex")
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(RGBA_COMPONENTS, chunks.get(0).getColorComponents());
            assertArrayEquals(new float[]{1, 0.5f, 0, 0.25f, 1, 0.5f, 0, 0.25f, 1, 0.5f, 0, 0.25f},
                    chunks.get(0).getFloatColorData(), DELTA);
            assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, chunks.get(0).getNormalsData(), DELTA);
            assertArrayEquals(new float[]{7, 7, 7}, chunks.get(0).getVertexAttributes().get(0).getValues(), DELTA);
            assertArrayEquals(new float[]{1, 1, 1, 0.5f, 1, 1, 1, 1}, chunks.get(1).getFloatColorData(), DELTA);
            assertEquals("m", chunks.get(0).getName());
        }
    }

    /**
     * Checks that the transforms of the ancestors are applied to the data, and that a reflection flips the winding.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenTransforms_appliesThem() throws Exception {
        final var file = layer("xform.usda", START + """
                def Xform "a"
                {
                    matrix4d xformOp:transform = ( (1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (10, 0, 0, 1) )
                    uniform token[] xformOpOrder = ["xformOp:transform"]
                    def Scope "s"
                    {
                        def Mesh "m"
                        {
                            int[] faceVertexCounts = [3]
                            int[] faceVertexIndices = [0, 1, 2]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                            normal3f[] normals = [(0, 0, 1), (0, 0, 1), (0, 0, 1)]
                        }
                        def Mesh "r"
                        {
                            matrix4d xformOp:transform = ( (-1, 0, 0, 0), (0, 1, 0, 0), (0, 0, 1, 0), (0, 0, 0, 1) )
                            uniform token[] xformOpOrder = ["xformOp:transform"]
                            int[] faceVertexCounts = [3]
                            int[] faceVertexIndices = [0, 1, 2]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                        }
                    }
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT + 1, 0, 0, SHIFT, 1, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 1, 2}, chunks.get(0).getIndicesData());
            assertFalse(chunks.get(0).isTransformAvailable());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT - 1, 0, 0, SHIFT, 1, 0},
                    chunks.get(1).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 2, 1}, chunks.get(1).getIndicesData());
        }
    }

    /**
     * Checks that a chunk with a transform written by {@link USDZWriter} is read with the transform applied.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenWithTransform_returnsTransformedData() throws Exception {
        final var chunk = triangle(0.0f);
        final var matrix = Matrix.identity(4, 4);
        matrix.setElementAt(0, MATRIX_LAST, SHIFT);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        final var file = write(sourceOf(chunk), "t.usda", USDLayerEncoding.USDA, false);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT + 1, 0, 0, SHIFT, 1, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertFalse(chunks.get(0).isTransformAvailable());
        }
    }

    /**
     * Checks that a mesh over the limit is returned in pieces, in any order of the faces, and that temporary files are
     * deleted at the end.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenOverLimit_returnsPiecesAndDeletesTemporaryFiles() throws Exception {
        final var vertices = new float[(LONG_TRIANGLES + 2) * TRIANGLE_VERTICES];
        for (var i = 0; i < LONG_TRIANGLES + 2; i++) {
            vertices[i * TRIANGLE_VERTICES] = i;
            vertices[i * TRIANGLE_VERTICES + 1] = i % 2;
        }
        final var indices = new int[LONG_TRIANGLES * TRIANGLE_VERTICES];
        for (var t = 0; t < LONG_TRIANGLES; t++) {
            // faces refer to vertices far from each other and in a scattered order
            final var base = (t * 7) % LONG_TRIANGLES;
            indices[t * TRIANGLE_VERTICES] = base;
            indices[t * TRIANGLE_VERTICES + 1] = base + 1;
            indices[t * TRIANGLE_VERTICES + 2] = base + 2;
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(vertices);
        chunk.setIndicesData(indices);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var file = write(sourceOf(chunk), "long.usda", USDLayerEncoding.USDA, false);
        final var before = temporaryFiles();

        try (var reader = new USDZReader(file)) {
            reader.setMaxVerticesInChunk(TRIANGLE_VERTICES * TRIANGLE_VERTICES);
            final var chunks = readAll(reader);

            var triangles = 0;
            for (final var piece : chunks) {
                assertTrue(piece.getVerticesCoordinatesData().length / TRIANGLE_VERTICES
                        <= TRIANGLE_VERTICES * TRIANGLE_VERTICES);
                final var data = piece.getVerticesCoordinatesData();
                for (var i = 0; i < piece.getIndicesData().length; i++) {
                    final var corner = piece.getIndicesData()[i];
                    // the x coordinate is the stored index of the vertex
                    final var original = (int) data[corner * TRIANGLE_VERTICES];
                    assertEquals(indices[triangles * TRIANGLE_VERTICES + i], original);
                }
                triangles += piece.getIndicesData().length / TRIANGLE_VERTICES;
            }
            assertTrue(chunks.size() > 1);
            assertEquals(LONG_TRIANGLES, triangles);
            assertFalse(reader.hasTemporaryFiles());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that every image used is delivered once, with its asset path, bytes and size, both from a package and
     * from next to a plain layer.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenTexturesWithListener_deliversEachImageOnce() throws Exception {
        for (final var packaged : List.of(true, false)) {
            final var file = texturedFile(packaged);
            final var delivered = tempDir.resolve("delivered" + packaged + ".jpg").toFile();
            final var names = new ArrayList<String>();
            final var listener = mock(USDZReaderListener.class);
            doAnswer(invocation -> {
                names.add(invocation.<USDZReader>getArgument(0).getTextureFileName());
                return delivered;
            }).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
            doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

            try (var reader = new USDZReader(file, listener)) {
                final var chunks = readAll(reader);

                assertFalse(chunks.isEmpty());
                verify(listener, times(1)).onTextureReceived(eq(reader), eq(0), anyInt(), anyInt());
                verify(listener, times(1)).onTextureDataAvailable(eq(reader), eq(delivered), eq(0), anyInt(),
                        anyInt());
                assertEquals(1, names.size());
                assertNotNull(names.get(0));
                assertNull(reader.getTextureFileName());
                assertArrayEquals(Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath()),
                        Files.readAllBytes(delivered.toPath()));
                final var material = chunks.stream().map(DataChunk::getMaterial).filter(m -> m != null
                        && m.isBaseColorTextureMapAvailable()).findFirst().orElseThrow();
                assertEquals(names.get(0), material.getBaseColorTextureMap().getFileName());
            }
        }
    }

    /**
     * Checks that images are not delivered when there is no suitable listener, when the listener skips them, when the
     * image is missing or outside the folder, and that a listener that rejects an image makes reading fail.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenNoImageListenerSkipsOrRejects_behavesAsExpected() throws Exception {
        final var file = texturedFile(true);
        final var plain = mock(GeometryReaderListener.class);
        final var skipping = mock(USDZReaderListener.class);
        final var rejecting = mock(USDZReaderListener.class);
        doReturn(tempDir.resolve("rejected.jpg").toFile()).when(rejecting)
                .onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(false).when(rejecting).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
        final var missing = mock(USDZReaderListener.class);
        final var textured = textured("missing.usda", "missing.jpg");
        final var outside = textured("sub/outside.usda", "../" + JPEG_IMAGE);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), tempDir.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);

        try (var withoutImages = new USDZReader(file, plain);
             var skip = new USDZReader(file, skipping);
             var reject = new USDZReader(file, rejecting);
             var absent = new USDZReader(textured, missing);
             var escaping = new USDZReader(outside, missing)) {
            assertFalse(readAll(withoutImages).isEmpty());
            assertFalse(readAll(skip).isEmpty());
            verify(skipping).onTextureReceived(eq(skip), eq(0), anyInt(), anyInt());
            verify(skipping, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
            assertFalse(readAll(absent).isEmpty());
            assertFalse(readAll(escaping).isEmpty());
            verify(missing, never()).onTextureReceived(any(), anyInt(), anyInt(), anyInt());

            assertThrows(GeometryDataException.class, reject::read);
            assertFalse(reject.isLocked());
            assertFalse(reject.hasTemporaryFiles());
            assertNull(reject.getTextureFileName());
        }
    }

    /**
     * Checks that progress never goes back and ends at 1.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenIterated_notifiesProgress() throws Exception {
        final var progress = new ArrayList<Float>();
        final var listener = mock(GeometryReaderListener.class);
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1));
            return null;
        }).when(listener).onReadProgressChange(any(), any(Float.class));
        try (var reader = new USDZReader(trianglesFile(), listener)) {
            reader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
            readAll(reader);
        }

        assertFalse(progress.isEmpty());
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
        assertEquals(1.0f, progress.getLast(), 0.0f);
        assertTrue(progress.size() > TRIANGLE_VERTICES);
        verify(listener).onReadStart(any());
        verify(listener).onReadEnd(any());
    }

    /**
     * Checks that abandoning or closing a reading in progress releases the temporary files and the package, and that
     * the reader can read again.
     *
     * @throws Exception never happens.
     */
    @Test
    void abandonReading_whenReadingInProgress_releasesTemporaryFilesAndReadsAgain() throws Exception {
        final var file = write(trianglesSource(), "many.usdz", USDLayerEncoding.USDA, true);
        final var before = temporaryFiles();
        final var reader = new USDZReader(file);
        reader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
        final var iterator = reader.read();
        iterator.next();
        assertTrue(reader.hasTemporaryFiles());
        assertTrue(reader.isPackaged());
        assertTrue(temporaryFiles().size() > before.size());

        reader.abandonReading();

        assertFalse(reader.hasTemporaryFiles());
        assertFalse(reader.isPackaged());
        assertFalse(reader.isLocked());
        assertEquals(before, temporaryFiles());
        final var again = reader.read();
        assertTrue(again.hasNext());
        again.next();
        assertTrue(reader.hasTemporaryFiles());

        reader.close();

        assertFalse(reader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
        assertFalse(reader.hasFile());
    }

    /**
     * Checks that the reader can be used again after a reading ends, and that nothing is left behind.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenReadTwice_returnsSameChunksAndLeavesNoTemporaryFiles() throws Exception {
        final var before = temporaryFiles();

        try (var reader = new USDZReader(trianglesFile())) {
            final var first = readAll(reader);
            assertFalse(reader.hasTemporaryFiles());
            final var second = readAll(reader);

            assertEquals(first.size(), second.size());
            for (var i = 0; i < first.size(); i++) {
                assertArrayEquals(first.get(i).getVerticesCoordinatesData(), second.get(i).getVerticesCoordinatesData(),
                        DELTA);
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a limit of vertices that cannot hold a triangle fails, unlocks and releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLimitCannotHoldTriangle_throwsAndReleasesFiles() throws Exception {
        final var before = temporaryFiles();

        try (var reader = new USDZReader(layer("a.usda", START + HAND_TRIANGLE))) {
            reader.setMaxVerticesInChunk(1);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertFalse(iterator.hasNext());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that meshes without vertices or without faces are skipped, and that a layer without declared units uses
     * the defaults of USD.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenEmptyPrimsAndNoMetadata_skipsThemAndUsesDefaults() throws Exception {
        final var file = layer("defaults.usda", "#usda 1.0\n" + """
                def Mesh "empty"
                {
                    int[] faceVertexCounts = []
                    int[] faceVertexIndices = []
                    point3f[] points = [(0, 0, 0)]
                }
                def Points "none"
                {
                    point3f[] points = []
                }
                """ + HAND_TRIANGLE);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals("m", chunks.get(0).getName());
            assertEquals(Double.valueOf(USDASceneReader.FALLBACK_METERS_PER_UNIT), reader.getMetersPerUnit());
            assertEquals(USDUpAxis.Y, reader.getUpAxis());
        }
    }

    /**
     * Checks that a quad and a pentagon are triangulated.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenQuadAndPentagon_returnsTriangles() throws Exception {
        final var file = layer("polygons.usda", START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [4, 5]
                    int[] faceVertexIndices = [0, 1, 2, 3, 4, 5, 6, 7, 8]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (2, 0, 0), (3, 0, 0), (3.5, 1, 0),
                        (2.5, 2, 0), (1.5, 1, 0)]
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals("m", chunks.getFirst().getName());
            assertEquals(PrimitiveType.TRIANGLES, chunks.getFirst().getPrimitiveType());
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3, 4, 5, 6, 4, 6, 7, 4, 7, 8},
                    chunks.getFirst().getIndicesData());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0, 2, 0, 0, 3, 0, 0, 3.5f, 1, 0,
                    2.5f, 2, 0, 1.5f, 1, 0}, chunks.getFirst().getVerticesCoordinatesData(), DELTA);
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks the data of arrays with one element for each point.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenVertexInterpolation_returnsElementOfEachPoint() throws Exception {
        assertInterpolation("vertex", TWO_QUADS_POINTS.length, TWO_QUADS_POINTS.length, c -> TWO_QUADS_CORNERS[c]);
    }

    /**
     * Checks that varying arrays are read as vertex ones.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenVaryingInterpolation_returnsElementOfEachPoint() throws Exception {
        assertInterpolation("varying", TWO_QUADS_POINTS.length, TWO_QUADS_POINTS.length, c -> TWO_QUADS_CORNERS[c]);
    }

    /**
     * Checks the data of arrays with one element for each corner, whose corners are not shared.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenFaceVaryingInterpolation_returnsElementOfEachCorner() throws Exception {
        assertInterpolation("faceVarying", TWO_QUADS_CORNERS.length, TWO_QUADS_CORNERS.length, c -> c);
    }

    /**
     * Checks the data of arrays with one element for each face, whose shared points become two vertices.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenUniformInterpolation_returnsElementOfEachFace() throws Exception {
        assertInterpolation("uniform", 2, TWO_QUADS_CORNERS.length, c -> c / QUAD_CORNERS);
    }

    /**
     * Checks the data of arrays with one element for the whole mesh.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenConstantInterpolation_returnsSameElementEverywhere() throws Exception {
        assertInterpolation("constant", 1, TWO_QUADS_POINTS.length, c -> 0);
    }

    /**
     * Checks that the faces of each subset have its material.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenTwoSubsets_returnsChunkForEachMaterial() throws Exception {
        final var file = layer("subsets.usda", START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [4, 4]
                    int[] faceVertexIndices = [0, 1, 2, 3, 1, 4, 5, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (2, 0, 0), (2, 1, 0)]
                    def GeomSubset "first"
                    {
                        uniform token elementType = "face"
                        uniform token familyName = "materialBind"
                        int[] indices = [0]
                        rel material:binding = </red>
                    }
                    def GeomSubset "second"
                    {
                        uniform token elementType = "face"
                        uniform token familyName = "materialBind"
                        int[] indices = [1]
                        rel material:binding = </blue>
                    }
                }
                """ + material("red", "(1, 0, 0)") + material("blue", "(0, 0, 1)"));

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertEquals(1.0f, chunks.get(0).getMaterial().getBaseColorRed(), DELTA);
            assertEquals(1.0f, chunks.get(1).getMaterial().getBaseColorBlue(), DELTA);
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new float[]{1, 0, 0, 2, 0, 0, 2, 1, 0, 1, 1, 0},
                    chunks.get(1).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunks.get(1).getIndicesData());
            assertEquals("m", chunks.get(1).getName());
        }
    }

    /**
     * Checks that a left-handed face is returned right-handed.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLeftHanded_returnsReversedFaces() throws Exception {
        final var file = layer("left.usda", START + leftHandedQuad(""));

        try (var reader = new USDZReader(file)) {
            final var chunk = readAll(reader).getFirst();

            assertArrayEquals(new float[]{0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0}, chunk.getVerticesCoordinatesData(),
                    DELTA);
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
            assertFrontTowardsNegativeZ(chunk);
        }
    }

    /**
     * Checks that a left-handed face that is also mirrored keeps the side that it had.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLeftHandedAndMirrored_keepsFrontSide() throws Exception {
        final var file = layer("mirrored.usda", START + leftHandedQuad("""
                float3 xformOp:scale = (-1, 1, 1)
                uniform token[] xformOpOrder = ["xformOp:scale"]
                """));

        try (var reader = new USDZReader(file)) {
            final var chunk = readAll(reader).getFirst();

            assertArrayEquals(new float[]{0, 0, 0, 0, 1, 0, -1, 1, 0, -1, 0, 0},
                    chunk.getVerticesCoordinatesData(), DELTA);
            assertFrontTowardsNegativeZ(chunk);
        }
    }

    /**
     * Checks that the transforms of the ancestors are composed until a prim resets the stack.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenTransformChainWithReset_appliesIt() throws Exception {
        final var file = layer("chain.usda", START + """
                def Xform "a"
                {
                    double3 xformOp:translate = (10, 0, 0)
                    uniform token[] xformOpOrder = ["xformOp:translate"]
                    def Xform "b"
                    {
                        float3 xformOp:scale = (2, 2, 2)
                        uniform token[] xformOpOrder = ["xformOp:scale"]
                        def Mesh "m"
                        {
                            double3 xformOp:translate = (0, 1, 0)
                            uniform token[] xformOpOrder = ["xformOp:translate"]
                            int[] faceVertexCounts = [4]
                            int[] faceVertexIndices = [0, 1, 2, 3]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                        }
                        def Mesh "r"
                        {
                            double3 xformOp:translate = (0, 0, 5)
                            uniform token[] xformOpOrder = ["!resetXformStack!", "xformOp:translate"]
                            int[] faceVertexCounts = [4]
                            int[] faceVertexIndices = [0, 1, 2, 3]
                            point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                        }
                    }
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(2, chunks.size());
            assertArrayEquals(new float[]{10, 2, 0, 12, 2, 0, 12, 4, 0, 10, 4, 0},
                    chunks.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new float[]{0, 0, 5, 1, 0, 5, 1, 1, 5, 0, 1, 5},
                    chunks.get(1).getVerticesCoordinatesData(), DELTA);
            assertFalse(chunks.get(0).isTransformAvailable());
        }
    }

    /**
     * Checks that a subdivision surface is read as its control mesh.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSubdivisionSurface_returnsControlMesh() throws Exception {
        final var file = layer("subdivision.usda", START + """
                def Mesh "m"
                {
                    uniform token subdivisionScheme = "catmullClark"
                    int[] faceVertexCounts = [4]
                    int[] faceVertexIndices = [0, 1, 2, 3]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0},
                    chunks.getFirst().getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that a general prim over the limit of vertices is returned in pieces.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPolygonsOverLimit_returnsPieces() throws Exception {
        try (var reader = new USDZReader(layer("strip.usda", START + strip("s")))) {
            reader.setMaxVerticesInChunk(QUAD_CORNERS);
            final var chunks = readAll(reader);

            var triangles = 0;
            for (final var chunk : chunks) {
                assertTrue(chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES <= QUAD_CORNERS);
                triangles += chunk.getIndicesData().length / TRIANGLE_VERTICES;
            }
            assertTrue(chunks.size() > 1);
            assertEquals(2 * STRIP_QUADS, triangles);
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that only the temporary files of one prim exist at a time.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenSeveralGeneralPrims_keepsFilesOfOnePrim() throws Exception {
        final var before = temporaryFiles().size();
        try (var reader = new USDZReader(layer("two.usda", START + strip("a") + strip("b")))) {
            reader.setMaxVerticesInChunk(2 * QUAD_CORNERS + 1);
            final var iterator = reader.read();
            final var layerFiles = temporaryFiles().size();
            final var counts = new ArrayList<Integer>();
            while (iterator.hasNext()) {
                iterator.next();
                counts.add(temporaryFiles().size());
            }

            assertEquals(QUAD_CORNERS, counts.size());
            assertTrue(counts.get(0) > layerFiles);
            assertEquals(layerFiles, counts.get(1));
            assertEquals(counts.get(0), counts.get(2));
            assertEquals(before, counts.getLast());
        }
    }

    /**
     * Checks that a mesh without faces of 3 or more corners is skipped.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenMeshWithoutTriangles_skipsIt() throws Exception {
        final var degenerate = """
                def Mesh "d"
                {
                    int[] faceVertexCounts = [2]
                    int[] faceVertexIndices = [0, 1]
                    point3f[] points = [(0, 0, 0), (1, 0, 0)]
                }
                """;
        final var before = temporaryFiles();

        try (var alone = new USDZReader(layer("alone.usda", START + degenerate));
             var followed = new USDZReader(layer("followed.usda", START + degenerate + HAND_QUAD))) {
            assertFalse(alone.read().hasNext());
            assertFalse(alone.hasTemporaryFiles());
            final var chunks = readAll(followed);

            assertEquals(1, chunks.size());
            assertEquals("q", chunks.getFirst().getName());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that prims that need polygons and prims that do not can be mixed, and that a layer can be read twice.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPrimsOfBothKindsReadTwice_returnsSameChunks() throws Exception {
        final var before = temporaryFiles();
        final var file = layer("mixed.usda", START + HAND_TRIANGLE + HAND_QUAD
                + HAND_TRIANGLE.replace("\"m\"", "\"n\"") + HAND_QUAD.replace("\"q\"", "\"r\""));

        try (var reader = new USDZReader(file)) {
            for (var read = 0; read < 2; read++) {
                final var chunks = readAll(reader);

                assertEquals(List.of("m", "q", "n", "r"), chunks.stream().map(DataChunk::getName).toList());
                for (var i = 0; i < chunks.size(); i++) {
                    final var quad = i % 2 == 1;
                    assertArrayEquals(quad ? new int[]{0, 1, 2, 0, 2, 3} : new int[]{0, 1, 2},
                            chunks.get(i).getIndicesData());
                    assertArrayEquals(quad ? new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0}
                            : new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunks.get(i).getVerticesCoordinatesData(),
                            DELTA);
                }
                assertFalse(reader.hasTemporaryFiles());
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that lines that need a general topology are returned with indices.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLinesWithColorOfEachSegment_returnsIndexedLines() throws Exception {
        final var file = layer("lines.usda", START + """
                def BasisCurves "l"
                {
                    uniform token type = "linear"
                    int[] curveVertexCounts = [2, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 0, 0), (1, 1, 0)]
                    color3f[] primvars:displayColor = [(1, 0, 0), (0, 1, 0)] (interpolation = "uniform")
                }
                """);

        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(1, chunks.size());
            assertEquals(PrimitiveType.LINES, chunks.getFirst().getPrimitiveType());
            assertArrayEquals(new int[]{0, 1, 2, 3}, chunks.getFirst().getIndicesData());
            assertArrayEquals(new float[]{1, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0},
                    chunks.getFirst().getFloatColorData(), DELTA);
        }
    }

    /**
     * Checks that progress does not go back with prims of both kinds.
     *
     * @throws Exception never happens.
     */
    @Test
    void read_whenGeneralPrims_progressNeverGoesBack() throws Exception {
        final var progress = new ArrayList<Float>();
        final var listener = mock(GeometryReaderListener.class);
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1));
            return null;
        }).when(listener).onReadProgressChange(any(), any(Float.class));
        try (var reader = new USDZReader(layer("p.usda", START + strip("a") + HAND_TRIANGLE + strip("b")),
                listener)) {
            reader.setMaxVerticesInChunk(QUAD_CORNERS);
            readAll(reader);
        }

        assertTrue(progress.size() > STRIP_QUADS);
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
        assertEquals(1.0f, progress.getLast(), 0.0f);
    }

    /**
     * Checks that abandoning or closing while a general prim is being returned deletes its files.
     *
     * @throws Exception never happens.
     */
    @Test
    void abandonReading_whenGeneralPrimInProgress_releasesTemporaryFiles() throws Exception {
        final var file = layer("strip.usda", START + strip("s"));
        final var before = temporaryFiles();
        final var reader = new USDZReader(file);
        reader.setMaxVerticesInChunk(QUAD_CORNERS);
        reader.read().next();
        assertTrue(reader.hasTemporaryFiles());

        reader.abandonReading();

        assertFalse(reader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
        reader.read().next();
        assertTrue(reader.hasTemporaryFiles());

        reader.close();

        assertFalse(reader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a limit of vertices that cannot hold a triangle of a general prim releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenLimitCannotHoldTriangleOfPolygon_throwsAndReleasesFiles() throws Exception {
        final var before = temporaryFiles();

        try (var reader = new USDZReader(layer("q.usda", START + HAND_QUAD))) {
            reader.setMaxVerticesInChunk(1);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertFalse(iterator.hasNext());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a prim that cannot be staged fails when it is reached, naming it, and releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenPrimCannotBeStaged_throwsAndReleasesFiles() throws Exception {
        final var primvars = new StringBuilder();
        for (var i = 0; i < TOO_MANY_PRIMVARS; i++) {
            primvars.append("float[] primvars:a").append(i).append(" = [1] (interpolation = \"faceVarying\")\n")
                    .append("int[] primvars:a").append(i).append(":indices = [0, 0, 0]\n");
        }
        final var file = layer("many.usda", START + HAND_QUAD + """
                def Mesh "bad"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                """ + primvars + "}\n");
        final var before = temporaryFiles();

        try (var reader = new USDZReader(file)) {
            final var iterator = reader.read();
            iterator.next();

            final var e = assertThrows(GeometryDataException.class, iterator::next);

            assertTrue(e.getMessage().startsWith("Prim /bad: "));
            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertFalse(iterator.hasNext());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a layer of {@link USDZWriter} with every kind of data, an extra attribute named {@code normals}
     * included, has no prim that needs polygons, and is read back equal.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenByUSDZWriterWithEveryKindOfData_usesDirectPath() throws Exception {
        final var mesh = triangle(0.0f);
        mesh.setName("mesh");
        mesh.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        mesh.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        mesh.setSecondTextureCoordinatesData(new float[]{0.5f, 0.5f, 1, 1, 0, 1});
        mesh.setColorComponents(RGBA_COMPONENTS);
        mesh.setFloatColorData(new float[]{1, 0, 0, 1, 0, 1, 0, 1, 0, 0, 1, 0.5f});
        mesh.addVertexAttribute(new VertexAttribute("normals", TRIANGLE_VERTICES,
                new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9}));
        final var material = new Material();
        material.setBaseColor(1.0f, 1.0f, 1.0f, 1.0f);
        mesh.setMaterial(material);
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 1, 1});
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = write(sourceOf(mesh, points, lines), "every.usda", USDLayerEncoding.USDA, false);

        try (var input = Files.newInputStream(file.toPath()); var model = new USDASceneReader().read(input)) {
            assertEquals(TRIANGLE_VERTICES, model.getPrimitives().size());
            for (final var primitive : model.getPrimitives()) {
                assertNull(primitive.topology());
            }
        }
        try (var reader = new USDZReader(file)) {
            final var chunks = readAll(reader);

            assertEquals(TRIANGLE_VERTICES, chunks.size());
            final var chunk = chunks.getFirst();
            assertArrayEquals(mesh.getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(mesh.getIndicesData(), chunk.getIndicesData());
            assertArrayEquals(mesh.getNormalsData(), chunk.getNormalsData(), DELTA);
            assertArrayEquals(mesh.getTextureCoordinatesData(), chunk.getTextureCoordinatesData(), DELTA);
            assertArrayEquals(mesh.getSecondTextureCoordinatesData(), chunk.getSecondTextureCoordinatesData(), DELTA);
            assertArrayEquals(mesh.getFloatColorData(), chunk.getFloatColorData(), DELTA);
            assertEquals("normals", chunk.getVertexAttributes().getFirst().getName());
            assertArrayEquals(mesh.getVertexAttributes().getFirst().getValues(),
                    chunk.getVertexAttributes().getFirst().getValues(), DELTA);
            assertNotNull(chunk.getMaterial());
            assertFalse(chunks.get(2).isIndicesDataAvailable());
        }
    }

    /**
     * A scene in the form that another tool exports gives the same triangles, with the same winding, as its glTF form
     * once its unit is converted to meters and its Z axis is turned into the Y axis of glTF.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSceneOfAnotherToolHasGltfForm_givesSameTrianglesAfterUnitAndUpAxis() throws Exception {
        final List<double[][]> actual;
        try (var reader = new USDZReader(TestFiles.get(OTHER_TOOL_SCENE))) {
            final var chunks = readAll(reader);
            assertEquals(OTHER_TOOL_METERS_PER_UNIT, reader.getMetersPerUnit());
            assertEquals(USDUpAxis.Z, reader.getUpAxis());
            actual = trianglesOf(chunks, reader.getMetersPerUnit(), reader.getUpAxis());
        }
        final List<double[][]> expected;
        try (var reader = new GLTFReader(TestFiles.get(OTHER_TOOL_GLTF))) {
            // glTF already has meters and Y up
            expected = new ArrayList<>(trianglesOf(readAll(reader), 1.0, USDUpAxis.Y));
        }

        assertEquals(OTHER_TOOL_TRIANGLES, expected.size());
        assertEquals(OTHER_TOOL_TRIANGLES, actual.size());
        for (final var triangle : actual) {
            final var match = expected.stream().filter(other -> sameTriangle(triangle, other)).findFirst();
            assertTrue(match.isPresent(), () -> Arrays.deepToString(triangle));
            expected.remove(match.get());
        }
    }

    /**
     * Checks the default settings of animated reading and that valid ones are kept.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setMaxJointsInChunk_whenValid_isKept() throws LockedException {
        final var reader = new USDZReader();
        assertFalse(reader.isAnimationEnabled());
        assertNull(reader.getScene());
        assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, reader.getInfluencesPerVertex());
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, reader.getMaxJointsInChunk());

        reader.setAnimationEnabled(true);
        reader.setInfluencesPerVertex(1);
        reader.setMaxJointsInChunk(JOINT_LIMIT);

        assertTrue(reader.isAnimationEnabled());
        assertEquals(1, reader.getInfluencesPerVertex());
        assertEquals(JOINT_LIMIT, reader.getMaxJointsInChunk());
    }

    /**
     * Checks that wrong influences and limits of joints are rejected.
     *
     * @throws LockedException never happens.
     */
    @Test
    void setInfluencesPerVertex_whenInvalid_throwsIllegalArgumentException() throws LockedException {
        final var reader = new USDZReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setInfluencesPerVertex(0));
        assertThrows(IllegalArgumentException.class, () -> reader.setMaxJointsInChunk(JOINT_LIMIT));
        reader.setMaxJointsInChunk(JOINT_LIMIT * DataChunk.DEFAULT_INFLUENCES_PER_VERTEX);
        assertThrows(IllegalArgumentException.class,
                () -> reader.setInfluencesPerVertex(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX + 1));
    }

    /**
     * Checks that the settings cannot change while reading, and that there is a scene as soon as it starts.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setAnimationEnabled_whenReading_throwsLockedException() throws Exception {
        try (final var reader = new USDZReader(layer("locked.usda", SKINNED_LAYER))) {
            reader.setAnimationEnabled(true);
            final var iterator = reader.read();

            assertNotNull(reader.getScene());
            assertThrows(LockedException.class, () -> reader.setAnimationEnabled(false));
            assertThrows(LockedException.class, () -> reader.setInfluencesPerVertex(1));
            assertThrows(LockedException.class, () -> reader.setMaxJointsInChunk(JOINT_LIMIT));
            assertThrows(LockedException.class, reader::read);
            assertNotNull(reader.getScene());
            iterator.next();
        }
    }

    /**
     * Checks that the scene stays after reading and closing, and that reading without animation gives none and flattens
     * the chunks, whatever the order of both readings.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getScene_whenReadInBothModes_isOnlyAvailableWithAnimation() throws Exception {
        final var file = layer("modes.usda", SKINNED_LAYER);
        final var reader = new USDZReader(file);
        reader.setAnimationEnabled(true);
        assertNull(reader.getScene());

        assertEquals(SKINNED_CHUNKS, readAll(reader).size());
        final var scene = reader.getScene();
        assertEquals(SKINNED_DURATION, scene.getAnimations().getFirst().getDuration(), DELTA);
        assertEquals(2, scene.getSkins().size());

        reader.setAnimationEnabled(false);
        assertNull(reader.getScene());
        reader.setFile(file);
        final var chunks = readAll(reader);

        assertNull(reader.getScene());
        assertEquals(SKINNED_CHUNKS, chunks.size());
        final var mesh = chunks.getFirst();
        assertNull(mesh.getNode());
        assertNull(mesh.getSkin());
        assertNull(mesh.getTransform());
        assertTrue(mesh.getMorphTargets().isEmpty());
        assertArrayEquals(new float[]{0, 0, 5, 1, 0, 5, 0, 1, 5}, mesh.getVerticesCoordinatesData(), DELTA);

        reader.setAnimationEnabled(true);
        reader.setFile(file);
        readAll(reader);
        reader.close();
        assertNotNull(reader.getScene());
    }

    /**
     * Checks that chunks of an animated reading keep the space of their mesh and refer to their node, whose global rest
     * matrix gives the positions of a static reading.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimated_keepsMeshSpaceAndRefersToNode() throws Exception {
        try (final var reader = new USDZReader(layer("nodes.usda", ANIMATED_LAYER))) {
            reader.setAnimationEnabled(true);

            final var chunk = readAll(reader).getFirst();

            assertEquals("mesh", chunk.getName());
            assertSame(reader.getScene().getNode(1), chunk.getNode());
            assertArrayEquals(TRIANGLE_POSITIONS, chunk.getVerticesCoordinatesData(), DELTA);
            assertNull(chunk.getSkin());
            assertEquals(PARENT_HEIGHT, translationOf(chunk, 1), DELTA);
        }
    }

    /**
     * Checks that a node that does not move its mesh gives chunks without transform.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedAndNodeIsIdentity_hasNoTransform() throws Exception {
        try (final var reader = new USDZReader(layer("identity.usda", START + HAND_TRIANGLE))) {
            reader.setAnimationEnabled(true);

            final var chunk = readAll(reader).getFirst();

            assertNotNull(chunk.getNode());
            assertNull(chunk.getTransform());
        }
    }

    /**
     * Checks that skinned prims keep the coordinates of their mesh, with the geometry bind transform in their skin, and
     * have their influences and morph targets, whether they are meshes, points or lines.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSkinned_givesBoundDataWithDeformation() throws Exception {
        try (final var reader = new USDZReader(layer("skinned.usda", SKINNED_LAYER))) {
            reader.setAnimationEnabled(true);

            final var chunks = readAll(reader);

            final var scene = reader.getScene();
            final var mesh = chunks.getFirst();
            assertArrayEquals(TRIANGLE_POSITIONS, mesh.getVerticesCoordinatesData(), DELTA);
            assertSame(scene.getSkins().getFirst(), mesh.getSkin());
            final var inverseBind = new double[Transform4x4.MATRIX_LENGTH];
            mesh.getSkin().getInverseBindMatrix(0, inverseBind, 0);
            assertEquals(GEOMETRY_BIND_X, inverseBind[MATRIX_TRANSLATION_X], DELTA);
            assertSame(scene.getMaterials().getFirst(), mesh.getMaterial());
            assertEquals(ROOT_HEIGHT, translationOf(mesh, 2), DELTA);
            assertEquals(TRIANGLE_VERTICES * DataChunk.DEFAULT_INFLUENCES_PER_VERTEX,
                    mesh.getJointIndicesData().length);
            assertNull(mesh.getJointPalette());
            final var target = mesh.getMorphTargets().getFirst();
            assertEquals("smile", target.getName());
            assertArrayEquals(new float[]{0, 0, 0, 0, 0, 1, 0, 0, 0}, target.getPositionDeltas(), DELTA);
            assertArrayEquals(new float[]{0, 0, 0, 0, 1, 0, 0, 0, 0}, target.getNormalDeltas(), DELTA);

            final var points = chunks.get(1);
            assertEquals(PrimitiveType.POINTS, points.getPrimitiveType());
            assertNull(points.getIndicesData());
            assertNotNull(points.getSkin());
            assertNotNull(points.getNode());
            final var lines = chunks.get(2);
            assertEquals(PrimitiveType.LINES, lines.getPrimitiveType());
            assertArrayEquals(new int[]{0, 1}, lines.getIndicesData());
            assertNotNull(lines.getSkin());
        }
    }

    /**
     * Checks that a limit of joints gives each skinned chunk a palette.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenJointsAreLimited_givesPalette() throws Exception {
        try (final var reader = new USDZReader(layer("palette.usda", SKINNED_LAYER))) {
            reader.setAnimationEnabled(true);
            reader.setInfluencesPerVertex(1);
            reader.setMaxJointsInChunk(JOINT_LIMIT);

            final var mesh = readAll(reader).getFirst();

            assertEquals(TRIANGLE_VERTICES, mesh.getJointIndicesData().length);
            assertArrayEquals(new int[]{0, 1}, mesh.getJointPalette());
        }
    }

    /**
     * Checks that a skinned mesh with a geometry bind transform and its own transform is where a static reading puts
     * it, both when its rest pose is skinned and when a writer that cannot keep skins flattens the chunk with the
     * transform of its node.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSkinnedMeshHasItsOwnTransform_isPlacedAsInStaticReading() throws Exception {
        final var file = layer("placed.usda", SKINNED_LAYER.replace("matrix4d primvars:skel:geomBindTransform",
                "double3 xformOp:translate = (3, 0, 0)\nuniform token[] xformOpOrder = [\"xformOp:translate\"]\n"
                        + "matrix4d primvars:skel:geomBindTransform"));
        final float[] expected;
        try (final var reader = new USDZReader(file)) {
            expected = readAll(reader).getFirst().getVerticesCoordinatesData();
        }

        try (final var reader = new USDZReader(file)) {
            reader.setAnimationEnabled(true);
            final var mesh = readAll(reader).getFirst();

            assertArrayEquals(PLACED_POSITIONS, expected, DELTA);
            assertArrayEquals(expected, worldOf(mesh, new ScenePose(reader.getScene())).positions(), DELTA);
            mesh.applyTransform();
            assertArrayEquals(expected, mesh.getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that a package is read with animation as a plain layer is.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenPackageIsAnimated_givesScene() throws Exception {
        try (final var reader = new USDZReader(zip("animated.usdz", "scene.usda", SKINNED_LAYER))) {
            reader.setAnimationEnabled(true);

            final var chunks = readAll(reader);

            assertEquals(SKINNED_CHUNKS, chunks.size());
            assertNotNull(reader.getScene());
            assertArrayEquals(TRIANGLE_POSITIONS, chunks.getFirst().getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that the temporary files of a deformed prim are deleted when it ends, and the others when the reading ends,
     * is abandoned or the reader is closed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenDeformed_deletesTemporaryFiles() throws Exception {
        final var file = layer("temporary.usda", SKINNED_LAYER);
        final var before = temporaryFiles();

        try (final var reader = new USDZReader(file)) {
            reader.setAnimationEnabled(true);
            final var iterator = reader.read();
            final var staged = temporaryFiles().size();
            iterator.next();
            assertTrue(temporaryFiles().size() < staged);
            while (iterator.hasNext()) {
                iterator.next();
            }
            assertEquals(before, temporaryFiles());

            reader.setFile(file);
            reader.read().next();
            reader.abandonReading();
            assertEquals(before, temporaryFiles());

            reader.read().next();
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a reading whose scene cannot be built leaves no scene, no lock and no temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSceneCannotBeBuilt_hasNoSceneNorTemporaryFiles() throws Exception {
        final var wrong = layer("wrong.usda", SKINNED_LAYER.replace("uniform token[] joints = [\"a\"]\n",
                "uniform token[] joints = [\"c\"]\n"));
        final var before = temporaryFiles();

        try (final var reader = new USDZReader(layer("good.usda", SKINNED_LAYER))) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            reader.setFile(wrong);

            final var exception = assertThrows(GeometryDataException.class, reader::read);

            assertTrue(exception.getMessage().contains("/root"), exception.getMessage());
            assertNull(reader.getScene());
            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertEquals(before, temporaryFiles());
        }
    }

    /**
     * Checks that a failure while building the chunks of a deformed prim deletes the temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenLimitCannotHoldDeformedTriangle_releasesFiles() throws Exception {
        final var before = temporaryFiles();

        try (final var reader = new USDZReader(layer("small.usda", SKINNED_LAYER))) {
            reader.setAnimationEnabled(true);
            reader.setMaxVerticesInChunk(TRIANGLE_VERTICES - 1);
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertEquals(before, temporaryFiles());
        }
    }

    /**
     * Checks that the rest pose of each hand written file gives the positions of its static reading. In the files with a
     * skeleton this holds because their rest pose is their bind pose, and their geometry bind transform places each mesh
     * where its own transform does.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedAtRestPose_givesPositionsOfStaticReading() throws Exception {
        for (final var name : List.of(ANIMATED_SCENE_FILE, SKINNED_MORPHED_FILE, ANIMATED_NODES_FILE,
                SKELETON_FILE)) {
            final List<DataChunk> expected;
            try (var reader = new USDZReader(TestFiles.get(name))) {
                expected = readAll(reader);
            }
            try (var reader = new USDZReader(TestFiles.get(name))) {
                reader.setAnimationEnabled(true);
                final var chunks = readAll(reader);
                final var pose = new ScenePose(reader.getScene());

                assertEquals(expected.size(), chunks.size(), name);
                final var tolerance = REST_POSE_TOLERANCE * sizeOf(expected);
                for (var i = 0; i < chunks.size(); i++) {
                    assertCorners(cornersOf(expected.get(i), expected.get(i).getVerticesCoordinatesData()),
                            cornersOf(chunks.get(i), worldOf(chunks.get(i), pose).positions()), tolerance,
                            name + " " + chunks.get(i).getName());
                }
            }
        }
    }

    /**
     * Checks the positions that animated transform operations give at, between and outside their samples, in a layer
     * whose start time code is 10 and whose rate is 5. Times are (code - 10) / 5.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenOperationsAreAnimated_givesPositionsAtEachTime() throws Exception {
        try (var reader = new USDZReader(TestFiles.get(ANIMATED_SCENE_FILE))) {
            reader.setAnimationEnabled(true);
            final var chunks = readAll(reader);
            final var scene = reader.getScene();
            final var animation = scene.getAnimations().getFirst();

            assertEquals(SCENE_DURATION, animation.getDuration(), ANIMATED_TOLERANCE);
            final var panel = chunkNamed(chunks, "panel");
            final var early = chunkNamed(chunks, "marker");
            // before the first sample of both operations, which are held
            assertWorld(panel, sampled(scene, 0.0), new double[][]{{1, 0, 0}, {2, 0, 0}, {1, 1, 0}});
            // translation halfway between codes 15 and 20, and a quarter of the rotation of codes 15 to 25
            assertWorld(panel, sampled(scene, BETWEEN_SAMPLES), new double[][]{
                    {COS_22_5 + 5, SIN_22_5, 0},
                    {2 * COS_22_5 + 5, 2 * SIN_22_5, 0},
                    {COS_22_5 - SIN_22_5 + 5, SIN_22_5 + COS_22_5, 0}});
            // at the last sample of the rotation, and halfway between codes 20 and 30 of the translation
            assertWorld(panel, sampled(scene, ROTATION_END), new double[][]{{10, 11, 0}, {10, 12, 0}, {9, 11, 0}});
            // after the last sample
            assertWorld(panel, sampled(scene, AFTER_END), new double[][]{{10, 21, 0}, {10, 22, 0}, {9, 21, 0}});
            // the sample of code 5 is before the start time code, and still takes part in the interpolation
            assertWorld(early, sampled(scene, 0.0), new double[][]{{5, 0, 0}, {6, 0, 0}, {5, 1, 0}});
            assertWorld(early, sampled(scene, 1.0), new double[][]{{10, 0, 0}, {11, 0, 0}, {10, 1, 0}});
        }
    }

    /**
     * Checks that visibility is held between its samples.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getScene_whenVisibilityIsAnimated_holdsItsSamples() throws Exception {
        try (var reader = new USDZReader(TestFiles.get(ANIMATED_SCENE_FILE))) {
            reader.setAnimationEnabled(true);
            final var lamp = chunkNamed(readAll(reader), "lamp").getNode().getIndex();
            final var scene = reader.getScene();

            // codes 15 and 25 are at 1 and 3 seconds
            for (final var time : VISIBLE_TIMES) {
                assertTrue(sampled(scene, time).isGlobalVisible(lamp), "at " + time);
            }
            for (final var time : HIDDEN_TIMES) {
                assertFalse(sampled(scene, time).isGlobalVisible(lamp), "at " + time);
            }
        }
    }

    /**
     * Checks the field of view, the clipping planes and the position of an animated camera.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getScene_whenCameraIsAnimated_givesItsValuesAtEachTime() throws Exception {
        try (var reader = new USDZReader(TestFiles.get(ANIMATED_SCENE_FILE))) {
            reader.setAnimationEnabled(true);
            readAll(reader);
            final var scene = reader.getScene();
            final var node = scene.getNodes().stream().filter(n -> n.getCameraIndex() >= 0).findFirst()
                    .orElseThrow();
            assertEquals("camera", node.getName());
            assertEquals(CAMERA_ASPECT, node.getCamera().getAspectRatio(), ANIMATED_TOLERANCE);

            // the vertical aperture is 20
            for (final var values : CAMERA_VALUES) {
                assertCamera(sampled(scene, values[0]), node, 2.0 * Math.atan(HALF_APERTURE / values[1]), values[2],
                        values[3]);
            }
            final var matrix = new float[MATRIX_VALUES];
            sampled(scene, 1.0).getGlobalMatrix(node.getIndex(), matrix, 0);
            assertEquals(CAMERA_Z_AT_ONE, matrix[TRANSLATION_Z], ANIMATED_TOLERANCE);
        }
    }

    /**
     * Checks the colors of an animated material.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getScene_whenMaterialIsAnimated_givesItsColorsAtEachTime() throws Exception {
        try (var reader = new USDZReader(TestFiles.get(ANIMATED_SCENE_FILE))) {
            reader.setAnimationEnabled(true);
            final var panel = chunkNamed(readAll(reader), "panel");
            final var scene = reader.getScene();
            final var material = scene.getMaterialIndex(panel.getMaterial());

            // diffuse from 1 to 3 seconds, opacity from 0 to 4 and emissive from 2 to 4
            assertColors(sampled(scene, 0.0), material, new float[]{1, 0, 0, 1}, new float[]{0, 0, 0});
            assertColors(sampled(scene, 1.0), material, new float[]{1, 0, 0, 0.875f}, new float[]{0, 0, 0});
            assertColors(sampled(scene, 2.0), material, new float[]{0.5f, 0.5f, 0, 0.75f}, new float[]{0, 0, 0});
            assertColors(sampled(scene, ROTATION_END), material, new float[]{0, 1, 0, 0.625f}, new float[]{0, 0, 0.5f});
            assertColors(sampled(scene, AFTER_END), material, new float[]{0, 1, 0, 0.5f}, new float[]{0, 0, 1});
        }
    }

    /**
     * Checks positions and normals of meshes that are skinned, morphed or both, against values computed by hand. The
     * joint "tip" turns 90 degrees around the Z axis of (0, 2, 0) in 2 seconds, the weights of "shift", "bulge" and
     * "open" are (0, 1, 0.5) at 1 second and (1, 0.5, 1) at 2 seconds, and the skeleton root is at (0, 0, 5).
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSkinnedAndMorphed_givesPositionsAndNormalsAtEachTime() throws Exception {
        try (var reader = new USDZReader(TestFiles.get(SKINNED_MORPHED_FILE))) {
            reader.setAnimationEnabled(true);
            final var chunks = readAll(reader);
            final var scene = reader.getScene();
            final var sheet = chunkNamed(chunks, "sheet");
            final var flag = chunkNamed(chunks, "flag");
            final var bud = chunkNamed(chunks, "bud");
            assertNotNull(sheet.getSkin());
            assertEquals(2, sheet.getMorphTargets().size());
            assertNotNull(flag.getSkin());
            assertTrue(flag.getMorphTargets().isEmpty());
            assertNull(bud.getSkin());
            assertEquals(1, bud.getMorphTargets().size());

            for (final var time : new double[]{-1.0, 0.0}) {
                final var pose = sampled(scene, time);
                assertDeformed(sheet, pose, SHEET_CORNERS,
                        new double[][]{{0, 0, 5}, {1, 0, 5}, {0, 2, 5}, {1, 2, 5}, {0, 4, 5}, {1, 4, 5}},
                        new double[][]{{0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}});
                assertDeformed(flag, pose, TRIANGLE_CORNERS, new double[][]{{2, 4, 5}, {3, 4, 5}, {2, 5, 5}},
                        new double[][]{{1, 0, 0}, {1, 0, 0}, {1, 0, 0}});
                assertDeformed(bud, pose, TRIANGLE_CORNERS, new double[][]{{5, 0, 5}, {6, 0, 5}, {5, 1, 5}},
                        new double[][]{{0, 0, 1}, {0, 0, 1}, {0, 0, 1}});
            }

            // at 1 second the tip has turned 45 degrees
            var pose = sampled(scene, 1.0);
            assertDeformed(sheet, pose, SHEET_CORNERS, new double[][]{
                            {0, 0, 5}, {1, 0, 5}, {0, 2, 5},
                            {(1 + COS_45) / 2, 2 + COS_45 / 2, 5},
                            {-2 * COS_45, 2 + 2 * COS_45, 6},
                            {-COS_45, 2 + 3 * COS_45, 7}},
                    new double[][]{{0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1},
                            {-0.5, 0.5, COS_45}, {-0.5, 0.5, COS_45}});
            assertDeformed(flag, pose, TRIANGLE_CORNERS, new double[][]{
                            {0, 2 + 4 * COS_45, 5}, {COS_45, 2 + 5 * COS_45, 5}, {-COS_45, 2 + 5 * COS_45, 5}},
                    new double[][]{{COS_45, COS_45, 0}, {COS_45, COS_45, 0}, {COS_45, COS_45, 0}});
            // normal (0.5, 0, 1) normalised
            final var halfOpen = new double[]{0.4472135954999579, 0, 0.8944271909999159};
            assertDeformed(bud, pose, TRIANGLE_CORNERS,
                    new double[][]{{5, 0, 5.5}, {6, 0, 5.5}, {5, 1, 5.5}},
                    new double[][]{halfOpen, halfOpen, halfOpen});

            // at 2 seconds, and later, the tip has turned 90 degrees
            for (final var time : new double[]{2.0, 3.0}) {
                pose = sampled(scene, time);
                // morphed normal (0, 0.5, 1) normalised and turned 90 degrees
                final var turned = new double[]{-0.4472135954999579, 0, 0.8944271909999159};
                assertDeformed(sheet, pose, SHEET_CORNERS, new double[][]{
                                {1, 0, 5}, {2, 0, 5}, {0, 2, 5}, {0.5, 2.5, 5}, {-2, 2, 5.5}, {-2, 3, 6}},
                        new double[][]{{0, 0, 1}, {0, 0, 1}, {0, 0, 1}, {0, 0, 1}, turned, turned});
                assertDeformed(flag, pose, TRIANGLE_CORNERS, new double[][]{{-2, 4, 5}, {-2, 5, 5}, {-3, 4, 5}},
                        new double[][]{{0, 1, 0}, {0, 1, 0}, {0, 1, 0}});
                final var open = new double[]{COS_45, 0, COS_45};
                assertDeformed(bud, pose, TRIANGLE_CORNERS, new double[][]{{5, 0, 6}, {6, 0, 6}, {5, 1, 6}},
                        new double[][]{open, open, open});
            }
        }
    }

    /**
     * Checks that the pairs of USDA and glTF files give the same positions at several times once the USDA ones are
     * converted to meters with Y up, and some of those positions against values computed by hand.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenComparedWithGltfForm_givesSamePositions() throws Exception {
        // at 1 second: the arm is at (100, 0, 0) turned 45 degrees, and the hand at (100, 0, 0) turned 90 degrees
        assertPair(ANIMATED_NODES_FILE, ANIMATED_NODES_GLTF, NODES_VERTICES, new double[][]{
                {1 + 2 * COS_45, 0, -2 * COS_45}, {1 + COS_45, 0.5, -COS_45}});
        // at 1 second: the hip has moved 50 in Y and the knee turned 90 degrees, so (10, -10, 200) is (10, -50, 90)
        assertPair(SKELETON_FILE, SKELETON_GLTF, SKELETON_VERTICES, new double[][]{{0.1, 0.9, 0.5}});
    }

    /**
     * Checks that a layer with every feature that is skipped is read, and that the skipped ones change nothing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenFeaturesAreSkipped_readsLayer() throws Exception {
        final var file = layer("skipped.usda", SKIPPED_FEATURES_LAYER);
        for (final var animated : new boolean[]{false, true}) {
            try (var reader = new USDZReader(file)) {
                reader.setAnimationEnabled(animated);

                final var chunks = readAll(reader);

                assertEquals(2, chunks.size());
                final var outside = chunkNamed(chunks, "outside");
                assertArrayEquals(TRIANGLE_POSITIONS, outside.getVerticesCoordinatesData(), DELTA);
                // a mesh bound to a skeleton outside a SkelRoot is rigid
                assertNull(outside.getSkin());
                assertNull(outside.getJointIndicesData());
                final var inside = chunkNamed(chunks, "inside");
                assertEquals(animated ? 1 : 0, inside.getMorphTargets().size());
                if (animated) {
                    assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1},
                            inside.getMorphTargets().getFirst().getPositionDeltas(), DELTA);
                }
            }
        }
    }

    /**
     * Checks that each unsupported feature makes an animated reading fail with a message that names it and its prim.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenFeatureIsUnsupported_failsNamingItAndItsPrim() throws Exception {
        try (var reader = new USDZReader(layer("supported.usda", SUPPORTED_LAYER))) {
            reader.setAnimationEnabled(true);
            assertEquals(1, readAll(reader).size());
        }

        final var points = "point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]";
        assertUnsupported(points, points + "\npoint3f[] points.timeSamples = {0: [(0, 0, 0)]}",
                "/root/mesh", "points");
        assertUnsupported("normal3f[] normals =", "normal3f[] normals.timeSamples = {0: [(0, 0, 1)]}\n"
                + "normal3f[] normals =", "/root/mesh", "normals");
        assertUnsupported("int[] faceVertexCounts =", "int[] faceVertexCounts.timeSamples = {0: [3]}\n"
                + "int[] faceVertexCounts =", "/root/mesh", "faceVertexCounts");
        assertUnsupported("int[] faceVertexIndices =", "int[] faceVertexIndices.timeSamples = {0: [0, 1, 2]}\n"
                + "int[] faceVertexIndices =", "/root/mesh", "faceVertexIndices");
        assertUnsupported("texCoord2f[] primvars:st =", "texCoord2f[] primvars:st.timeSamples = {0: [(0, 0)]}\n"
                + "texCoord2f[] primvars:st =", "/root/mesh", "primvars:st");
        assertUnsupported("int[] primvars:skel:jointIndices =",
                "int[] primvars:skel:jointIndices.timeSamples = {0: [0]}\nint[] primvars:skel:jointIndices =",
                "/root/mesh", "skel:jointIndices");
        assertUnsupported("uniform token[] xformOpOrder = [\"xformOp:translate\"]",
                "uniform token[] xformOpOrder.timeSamples = {0: [\"xformOp:translate\"]}", "/node", "xformOpOrder");
        assertUnsupported("float3[] translations = [(0, 0, 0)]",
                "float3[] translations.timeSamples = {0: [(0, 0, 0)], 10: None}", "/root/animation", "translations");
        assertUnsupported("\"classicLinear\"", "\"dualQuaternion\"", "/root/mesh", "dualQuaternion");
        assertUnsupported("float horizontalApertureOffset = 0", "float horizontalApertureOffset = 1", "/camera",
                "horizontalApertureOffset");
        assertUnsupported("token projection = \"perspective\"",
                "token projection.timeSamples = {0: \"perspective\", 10: \"orthographic\"}", "/camera",
                "projection");
        assertUnsupported("uniform token[] joints = [\"a\"]\n        float3[]",
                "uniform token[] joints = [\"b\"]\n        float3[]", "/root/animation", "joint b");
        assertUnsupported("int[] primvars:skel:jointIndices = [0, 0, 0]",
                "int[] primvars:skel:jointIndices = [0, 0, 1]", "/root/mesh", "Joint index out of range");
        assertUnsupported("float3[] translations = [(0, 0, 0)]", "float3[] translations = [(0, 0, 0), (1, 1, 1)]",
                "/root/animation", "translations");
        assertUnsupported("float[] primvars:skel:jointWeights = [1, 1, 1]",
                "float[] primvars:skel:jointWeights = [1, 1]", "/root/mesh", "joint weights");
        assertUnsupported("uniform token[] xformOpOrder = [\"xformOp:translate\"]",
                "float3 xformOp:scale.timeSamples = {0: (1, 1, 1), 10: (2, 2, 2)}\n"
                        + "uniform token[] xformOpOrder = [\"!invert!xformOp:scale\"]", "/node", "xformOp:scale");
    }

    /**
     * Checks that a skinned grid of more than 65535 vertices with 6 influences each gives chunks within the limits of
     * vertices and joints, whose weights add up to 1 and whose shared vertices move together.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenGridExceedsLimits_splitsItWithoutGaps() throws Exception {
        assertGrid(GRID_INFLUENCES);
    }

    /**
     * Checks that the same grid read with the default of 4 influences keeps the 4 largest ones of each vertex, whose
     * weights are renormalised.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenGridHasMoreInfluencesThanKept_keepsLargestOnes() throws Exception {
        assertGrid(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX);
    }

    /**
     * Checks that animated layers written as GLB by {@link GLTFWriter} give the same positions when read back.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenConvertedToGlb_givesSamePositions() throws Exception {
        for (final var name : List.of(ANIMATED_SCENE_FILE, SKINNED_MORPHED_FILE, SKELETON_FILE)) {
            final var glb = tempDir.resolve(name.substring(name.indexOf('/') + 1) + ".glb").toFile();
            try (var reader = new USDZReader(TestFiles.get(name))) {
                reader.setAnimationEnabled(true);
                // the writer only stores the scene that is set to it, which is available once the file has been read
                readAll(reader);
                final var writer = new GLTFWriter(reader, glb);
                writer.setStorageMode(GLTFStorageMode.GLB);
                writer.setScene(reader.getScene());
                writer.write();
                assertTrue(writer.getLostFeatures().isEmpty(), name + " " + writer.getLostFeatures());
            }
            try (var usd = new USDZReader(TestFiles.get(name)); var gltf = new GLTFReader(glb)) {
                usd.setAnimationEnabled(true);
                gltf.setAnimationEnabled(true);
                final var expected = readAll(usd);
                final var chunks = readAll(gltf);
                assertEquals(expected.size(), chunks.size(), name);

                // glTF has no negative times, so the written animation starts at 0
                for (final var time : Arrays.stream(COMPARED_TIMES).filter(t -> t >= 0.0).toArray()) {
                    final var expectedPose = sampled(usd.getScene(), time);
                    final var pose = sampled(gltf.getScene(), time);
                    for (final var chunk : expected) {
                        final var other = chunkNamed(chunks, chunk.getName());
                        assertCorners(cornersOf(chunk, worldOf(chunk, expectedPose).positions()),
                                cornersOf(other, worldOf(other, pose).positions()), ANIMATED_TOLERANCE,
                                name + " " + chunk.getName() + " at " + time);
                    }
                }
            }
        }
    }

    /**
     * Gets the positions of the triangles of some chunks, in meters and with Y up. The transform of each chunk is
     * applied first.
     *
     * @param chunks        chunks of triangles.
     * @param metersPerUnit meters for each unit of the chunks.
     * @param upAxis        up axis of the chunks.
     * @return the three positions of each triangle.
     */
    private static List<double[][]> trianglesOf(final List<DataChunk> chunks, final double metersPerUnit,
                                                final USDUpAxis upAxis) {
        final var result = new ArrayList<double[][]>();
        for (final var chunk : chunks) {
            chunk.applyTransform();
            final var coords = chunk.getVerticesCoordinatesData();
            final var indices = chunk.getIndicesData();
            final var corners = indices != null ? indices.length : coords.length / TRIANGLE_VERTICES;
            for (var first = 0; first < corners; first += TRIANGLE_VERTICES) {
                final var triangle = new double[TRIANGLE_VERTICES][];
                for (var corner = 0; corner < TRIANGLE_VERTICES; corner++) {
                    final var vertex = indices != null ? indices[first + corner] : first + corner;
                    final var x = coords[TRIANGLE_VERTICES * vertex] * metersPerUnit;
                    final var y = coords[TRIANGLE_VERTICES * vertex + 1] * metersPerUnit;
                    final var z = coords[TRIANGLE_VERTICES * vertex + 2] * metersPerUnit;
                    triangle[corner] = upAxis == USDUpAxis.Z ? new double[]{x, z, -y} : new double[]{x, y, z};
                }
                result.add(triangle);
            }
        }
        return result;
    }

    /**
     * Tells whether two triangles have the same positions and winding, whatever their first corner.
     *
     * @param first  positions of a triangle.
     * @param second positions of another one.
     * @return true if they are the same within the tolerance.
     */
    private static boolean sameTriangle(final double[][] first, final double[][] second) {
        return IntStream.range(0, TRIANGLE_VERTICES).anyMatch(shift -> IntStream.range(0, TRIANGLE_VERTICES)
                .allMatch(corner -> samePosition(first[corner], second[(corner + shift) % TRIANGLE_VERTICES])));
    }

    /**
     * Tells whether two positions are the same.
     *
     * @param first  a position.
     * @param second another one.
     * @return true if every coordinate is within the tolerance.
     */
    private static boolean samePosition(final double[] first, final double[] second) {
        return IntStream.range(0, first.length)
                .allMatch(i -> Math.abs(first[i] - second[i]) <= POSITION_TOLERANCE);
    }

    /**
     * Gets a component of the translation of the transform of a chunk, whose matrix is normalised.
     *
     * @param chunk chunk with a transform.
     * @param row   coordinate.
     * @return the translation.
     */
    private static double translationOf(final DataChunk chunk, final int row) {
        final var matrix = chunk.getTransform().asMatrix();
        return matrix.getElementAt(row, MATRIX_LAST) / matrix.getElementAt(MATRIX_LAST, MATRIX_LAST);
    }

    /**
     * Gets the temporary files of the staged data that exist.
     *
     * @return names of the files.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<String> temporaryFiles() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(TEMPORARY_PREFIX)).sorted().toList();
        }
    }

    /**
     * Reads all the chunks.
     *
     * @param reader reader.
     * @return chunks.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> readAll(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Creates a reader that returns chunks, to be written.
     *
     * @param chunks chunks to be returned.
     * @return reader.
     * @throws Exception never happens.
     */
    private static GeometryReader sourceOf(final DataChunk... chunks) throws Exception {
        final var source = mock(GeometryReader.class);
        final var iterator = mock(DataChunkIterator.class);
        final var remaining = Arrays.asList(chunks).iterator();
        doAnswer(invocation -> remaining.hasNext()).when(iterator).hasNext();
        doAnswer(invocation -> remaining.next()).when(iterator).next();
        doReturn(iterator).when(source).read();
        return source;
    }

    /**
     * Creates a triangle chunk.
     *
     * @param dx displacement along X.
     * @return chunk with one triangle.
     */
    private static DataChunk triangle(final float dx) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{dx, 0, 0, dx + 1, 0, 0, dx, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return chunk;
    }

    /**
     * Creates a source with a triangle.
     *
     * @return source.
     * @throws Exception never happens.
     */
    private static GeometryReader triangleSource() throws Exception {
        return sourceOf(triangle(0.0f));
    }

    /**
     * Creates a source with several triangles, which is returned in several chunks with a small limit.
     *
     * @return source.
     * @throws Exception never happens.
     */
    private static GeometryReader trianglesSource() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0, 2, 0, 0, 2, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2, 1, 3, 2, 1, 4, 3, 4, 5, 3});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return sourceOf(chunk);
    }

    /**
     * Writes a layer with several triangles.
     *
     * @return file.
     * @throws Exception if writing fails.
     */
    private File trianglesFile() throws Exception {
        return write(trianglesSource(), "triangles.usda", USDLayerEncoding.USDA, false);
    }

    /**
     * Writes a material with a base color.
     *
     * @param name  name of the prim.
     * @param color base color.
     * @return text of the prim.
     */
    private static String material(final String name, final String color) {
        return """
                def Material "%1$s"
                {
                    token outputs:surface.connect = </%1$s/s.outputs:surface>
                    def Shader "s"
                    {
                        uniform token info:id = "UsdPreviewSurface"
                        color3f inputs:diffuseColor = %2$s
                        token outputs:surface
                    }
                }
                """.formatted(name, color);
    }

    /**
     * Writes a left-handed quad.
     *
     * @param transform lines of the transform.
     * @return text of the prim.
     */
    private static String leftHandedQuad(final String transform) {
        return """
                def Mesh "m"
                {
                    uniform token orientation = "leftHanded"
                    int[] faceVertexCounts = [4]
                    int[] faceVertexIndices = [0, 1, 2, 3]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)]
                """ + transform + "}\n";
    }

    /**
     * Writes a mesh with a strip of quads.
     *
     * @param name name of the prim.
     * @return text of the prim.
     */
    private static String strip(final String name) {
        final var points = new StringBuilder();
        for (var i = 0; i <= STRIP_QUADS; i++) {
            points.append(i > 0 ? ", " : "").append('(').append(i).append(", 0, 0), (").append(i).append(", 1, 0)");
        }
        final var counts = new ArrayList<Integer>();
        final var indices = new ArrayList<Integer>();
        for (var i = 0; i < STRIP_QUADS; i++) {
            counts.add(QUAD_CORNERS);
            indices.addAll(List.of(2 * i, 2 * i + 2, 2 * i + 3, 2 * i + 1));
        }
        return "def Mesh \"" + name + "\"\n{\nint[] faceVertexCounts = " + counts
                + "\nint[] faceVertexIndices = " + indices + "\npoint3f[] points = [" + points + "]\n}\n";
    }

    /**
     * Checks that all the triangles of a chunk in the XY plane turn clockwise seen from positive Z.
     *
     * @param chunk chunk.
     */
    private static void assertFrontTowardsNegativeZ(final DataChunk chunk) {
        final var data = chunk.getVerticesCoordinatesData();
        final var indices = chunk.getIndicesData();
        for (var t = 0; t < indices.length; t += TRIANGLE_VERTICES) {
            final var a = indices[t] * TRIANGLE_VERTICES;
            final var b = indices[t + 1] * TRIANGLE_VERTICES;
            final var c = indices[t + 2] * TRIANGLE_VERTICES;
            final var z = (data[b] - data[a]) * (data[c + 1] - data[a + 1])
                    - (data[b + 1] - data[a + 1]) * (data[c] - data[a]);
            assertTrue(z < 0.0f);
        }
    }

    /**
     * Writes a primvar, indexed or not, whose element {@code e} has the value of {@code e}. The values of an indexed
     * one are stored in reverse order.
     *
     * @param declaration   type and name of the primvar.
     * @param interpolation interpolation.
     * @param elements      number of elements.
     * @param indexed       true to write indices.
     * @param value         text of the value of an element.
     * @return text of the attributes.
     */
    private static String primvar(final String declaration, final String interpolation, final int elements,
                                  final boolean indexed, final IntFunction<String> value) {
        final var values = new ArrayList<String>();
        final var indices = new ArrayList<Integer>();
        for (var e = 0; e < elements; e++) {
            values.add(value.apply(indexed ? elements - 1 - e : e));
            indices.add(elements - 1 - e);
        }
        final var name = declaration.substring(declaration.indexOf(' ') + 1);
        return declaration + " = [" + String.join(", ", values) + "] (interpolation = \"" + interpolation + "\")\n"
                + (indexed ? "int[] " + name + ":indices = " + indices + "\n" : "");
    }

    /**
     * Reads two quads whose arrays have an interpolation, with and without indices, and checks the data of every
     * corner of the triangles.
     *
     * @param interpolation interpolation.
     * @param elements      number of elements of each array.
     * @param vertices      expected number of vertices.
     * @param elementOf     element of a corner of the faces.
     * @throws Exception if reading fails.
     */
    private void assertInterpolation(final String interpolation, final int elements, final int vertices,
                                     final IntUnaryOperator elementOf) throws Exception {
        for (final var indexed : List.of(false, true)) {
            final var text = """
                    def Mesh "m"
                    {
                        int[] faceVertexCounts = [4, 4]
                        int[] faceVertexIndices = [0, 1, 2, 3, 1, 4, 5, 2]
                        point3f[] points = [(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0), (2, 0, 0), (2, 1, 0)]
                    """
                    + primvar("normal3f[] primvars:normals", interpolation, elements, indexed,
                    e -> "(" + e + ", 0, 1)")
                    + primvar("texCoord2f[] primvars:st", interpolation, elements, indexed,
                    e -> "(" + e + ", " + V + ")")
                    + primvar("texCoord2f[] primvars:st1", interpolation, elements, indexed,
                    e -> "(" + e + ", " + SECOND_V + ")")
                    + primvar("color3f[] primvars:displayColor", interpolation, elements, indexed,
                    e -> "(" + e + ", " + GREEN + ", 0)")
                    + primvar("float[] primvars:displayOpacity", interpolation, elements, indexed,
                    e -> Float.toString(e / OPACITY_DIVISOR))
                    + primvar("float[] primvars:weight", interpolation, elements, indexed,
                    e -> Float.toString(e + EXTRA_BASE))
                    + "}\n";
            try (var reader = new USDZReader(layer(interpolation + indexed + ".usda", START + text))) {
                final var chunks = readAll(reader);

                assertEquals(1, chunks.size());
                final var chunk = chunks.getFirst();
                assertEquals(vertices, chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES);
                assertEquals(RGBA_COMPONENTS, chunk.getColorComponents());
                final var indices = chunk.getIndicesData();
                assertEquals(TWO_QUADS_TRIANGLES.length, indices.length);
                for (var i = 0; i < indices.length; i++) {
                    final var corner = TWO_QUADS_TRIANGLES[i];
                    final var e = elementOf.applyAsInt(corner);
                    final var v = indices[i];
                    assertArrayEquals(TWO_QUADS_POINTS[TWO_QUADS_CORNERS[corner]],
                            tuple(chunk.getVerticesCoordinatesData(), v, TRIANGLE_VERTICES), DELTA);
                    assertArrayEquals(new float[]{e, 0, 1}, tuple(chunk.getNormalsData(), v, TRIANGLE_VERTICES),
                            DELTA);
                    assertArrayEquals(new float[]{e, V}, tuple(chunk.getTextureCoordinatesData(), v, 2), DELTA);
                    assertArrayEquals(new float[]{e, SECOND_V},
                            tuple(chunk.getSecondTextureCoordinatesData(), v, 2), DELTA);
                    assertArrayEquals(new float[]{e, GREEN, 0, e / OPACITY_DIVISOR},
                            tuple(chunk.getFloatColorData(), v, RGBA_COMPONENTS), DELTA);
                    final var weight = chunk.getVertexAttributes().getFirst();
                    assertEquals("weight", weight.getName());
                    assertEquals(e + EXTRA_BASE, weight.getValues()[v], DELTA);
                }
            }
        }
    }

    /**
     * Gets a tuple of an array.
     *
     * @param data       array.
     * @param index      number of the tuple.
     * @param components values of each tuple.
     * @return the tuple.
     */
    private static float[] tuple(final float[] data, final int index, final int components) {
        return Arrays.copyOfRange(data, index * components, (index + 1) * components);
    }

    /**
     * Writes a source with {@link USDZWriter} and the default unit and up axis.
     *
     * @param source   source.
     * @param name     name of the file.
     * @param encoding encoding of the layer.
     * @param packaged true to write a package.
     * @return the file.
     * @throws Exception if writing fails.
     */
    private File write(final GeometryReader source, final String name, final USDLayerEncoding encoding,
                       final boolean packaged) throws Exception {
        return write(source, name, encoding, packaged, 1.0, USDUpAxis.Y);
    }

    /**
     * Writes a source with {@link USDZWriter}.
     *
     * @param source        source.
     * @param name          name of the file.
     * @param encoding      encoding of the layer.
     * @param packaged      true to write a package.
     * @param metersPerUnit unit.
     * @param upAxis        up axis.
     * @return the file.
     * @throws Exception if writing fails.
     */
    private File write(final GeometryReader source, final String name, final USDLayerEncoding encoding,
                       final boolean packaged, final double metersPerUnit, final USDUpAxis upAxis) throws Exception {
        final var file = tempDir.resolve(name).toFile();
        final var writer = new USDZWriter(source, file);
        writer.setLayerEncoding(encoding);
        writer.setPackaged(packaged);
        writer.setMetersPerUnit(metersPerUnit);
        writer.setUpAxis(upAxis);
        writer.write();
        return file;
    }

    /**
     * Writes the OBJ file with materials and textures with {@link USDZWriter}.
     *
     * @param packaged true to write a package, false to write a plain layer with the image next to it.
     * @return file.
     * @throws Exception if writing fails.
     */
    private File texturedFile(final boolean packaged) throws Exception {
        final var folder = Files.createDirectories(tempDir.resolve("textured" + packaged));
        Files.copy(TestFiles.get("obj/" + TEXTURED_MTL).toPath(), folder.resolve(TEXTURED_MTL),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), folder.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);
        final var obj = Files.copy(TestFiles.get("obj/" + TEXTURED_OBJ).toPath(), folder.resolve(TEXTURED_OBJ),
                StandardCopyOption.REPLACE_EXISTING).toFile();
        final var out = Files.createDirectories(tempDir.resolve("out" + packaged));
        final var target = out.resolve(packaged ? "textured.usdz" : "textured.usda").toFile();
        try (var reader = new OBJReader(obj)) {
            final var writer = new USDZWriter(reader, target);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.setPackaged(packaged);
            writer.write();
        }
        return target;
    }

    /**
     * Writes a layer by hand with a textured material.
     *
     * @param name  name of the file, relative to the temporary folder.
     * @param asset asset path of the image.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File textured(final String name, final String asset) throws IOException {
        return layer(name, START + """
                def Mesh "m"
                {
                    int[] faceVertexCounts = [3]
                    int[] faceVertexIndices = [0, 1, 2]
                    point3f[] points = [(0, 0, 0), (1, 0, 0), (0, 1, 0)]
                    rel material:binding = </Mat>
                }
                def Material "Mat"
                {
                    token outputs:surface.connect = </Mat/Surface.outputs:surface>
                    def Shader "Surface"
                    {
                        uniform token info:id = "UsdPreviewSurface"
                        color3f inputs:diffuseColor.connect = </Mat/Tex.outputs:rgb>
                        token outputs:surface
                    }
                    def Shader "Tex"
                    {
                        uniform token info:id = "UsdUVTexture"
                        asset inputs:file = @%s@
                        float3 outputs:rgb
                    }
                }
                """.formatted(asset));
    }

    /**
     * Writes a text file in the temporary folder.
     *
     * @param name name of the file, relative to the temporary folder.
     * @param text content.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File layer(final String name, final String text) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        Files.createDirectories(file.toPath().getParent());
        Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
        return file;
    }

    /**
     * Writes a ZIP file with one entry.
     *
     * @param name  name of the file.
     * @param entry name of the entry.
     * @param text  content of the entry.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File zip(final String name, final String entry, final String text) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            out.putNextEntry(new ZipEntry(entry));
            out.write(text.getBytes(StandardCharsets.UTF_8));
            out.closeEntry();
        }
        return file;
    }

    /**
     * Checks the field of view and the clipping planes of a camera.
     *
     * @param pose        pose.
     * @param node        node of the camera.
     * @param fieldOfView expected vertical field of view.
     * @param near        expected near plane.
     * @param far         expected far plane.
     */
    private static void assertCamera(final ScenePose pose, final SceneNode node, final double fieldOfView,
                                     final double near, final double far) {
        final var camera = node.getCameraIndex();
        assertEquals(fieldOfView,
                pose.getCameraParameter(camera, AnimationChannel.Property.VERTICAL_FIELD_OF_VIEW),
                RESAMPLED_TOLERANCE);
        assertEquals(near, pose.getCameraParameter(camera, AnimationChannel.Property.NEAR), ANIMATED_TOLERANCE);
        assertEquals(far, pose.getCameraParameter(camera, AnimationChannel.Property.FAR), ANIMATED_TOLERANCE);
    }

    /**
     * Checks the colors of a material.
     *
     * @param pose     pose.
     * @param material index of the material.
     * @param base     expected base color.
     * @param emissive expected emissive color.
     */
    private static void assertColors(final ScenePose pose, final int material, final float[] base,
                                     final float[] emissive) {
        final var color = new float[base.length];
        assertTrue(pose.getMaterialColor(material, AnimationChannel.Property.BASE_COLOR, color, 0));
        assertArrayEquals(base, color, DELTA);
        final var light = new float[emissive.length];
        assertTrue(pose.getMaterialColor(material, AnimationChannel.Property.EMISSIVE_COLOR, light, 0));
        assertArrayEquals(emissive, light, DELTA);
    }

    /**
     * Gets the pose of the only animation of a scene at a time.
     *
     * @param scene scene.
     * @param time  time in seconds.
     * @return pose.
     */
    private static ScenePose sampled(final Scene scene, final double time) {
        final var pose = new ScenePose(scene);
        new AnimationSampler(scene, scene.getAnimations().getFirst()).sample(time, pose);
        return pose;
    }

    /**
     * Deforms a chunk and takes it to the space of the scene, as a renderer does.
     *
     * @param chunk chunk of an animated reading.
     * @param pose  pose.
     * @return positions and normals.
     */
    private static World worldOf(final DataChunk chunk, final ScenePose pose) {
        final var positions = chunk.getVerticesCoordinatesData().clone();
        final var normals = chunk.getNormalsData() != null ? chunk.getNormalsData().clone() : null;
        if (chunk.getSkin() != null) {
            new ChunkSkinner().skin(chunk, pose, positions, 0, normals, 0);
            return new World(positions, normals);
        }
        if (!chunk.getMorphTargets().isEmpty()) {
            new ChunkMorpher().morph(chunk, pose, positions, 0, normals, 0);
        }
        final var matrix = new float[MATRIX_VALUES];
        pose.getGlobalMatrix(chunk.getNode().getIndex(), matrix, 0);
        for (var v = 0; v < positions.length; v += TRIANGLE_VERTICES) {
            final var point = Arrays.copyOfRange(positions, v, v + TRIANGLE_VERTICES);
            for (var row = 0; row < TRIANGLE_VERTICES; row++) {
                positions[v + row] = matrix[row] * point[0] + matrix[COLUMN + row] * point[1]
                        + matrix[2 * COLUMN + row] * point[2] + matrix[TRIANGLE_VERTICES * COLUMN + row];
            }
        }
        final var normalMatrix = new float[TRIANGLE_VERTICES * TRIANGLE_VERTICES];
        if (normals != null && pose.getNormalMatrix(chunk.getNode().getIndex(), normalMatrix, 0)) {
            for (var v = 0; v < normals.length; v += TRIANGLE_VERTICES) {
                final var normal = Arrays.copyOfRange(normals, v, v + TRIANGLE_VERTICES);
                var norm = 0.0;
                for (var row = 0; row < TRIANGLE_VERTICES; row++) {
                    normals[v + row] = normalMatrix[row] * normal[0] + normalMatrix[TRIANGLE_VERTICES + row]
                            * normal[1] + normalMatrix[2 * TRIANGLE_VERTICES + row] * normal[2];
                    norm += normals[v + row] * normals[v + row];
                }
                for (var row = 0; row < TRIANGLE_VERTICES; row++) {
                    normals[v + row] /= (float) Math.sqrt(norm);
                }
            }
        }
        return new World(positions, normals);
    }

    /**
     * Gets the data of each corner of the primitives of a chunk, or of each vertex if it has no indices.
     *
     * @param chunk chunk.
     * @param data  three values for each vertex.
     * @return the values of each corner.
     */
    private static List<float[]> cornersOf(final DataChunk chunk, final float[] data) {
        final var indices = chunk.getIndicesData();
        final var vertices = indices != null ? indices
                : IntStream.range(0, data.length / TRIANGLE_VERTICES).toArray();
        return Arrays.stream(vertices).mapToObj(v -> tuple(data, v, TRIANGLE_VERTICES)).toList();
    }

    /**
     * Checks that two lists of corners are equal.
     *
     * @param expected  expected corners.
     * @param actual    actual corners.
     * @param tolerance error of each coordinate.
     * @param message   what is being compared.
     */
    private static void assertCorners(final List<float[]> expected, final List<float[]> actual,
                                      final double tolerance, final String message) {
        assertEquals(expected.size(), actual.size(), message);
        for (var i = 0; i < expected.size(); i++) {
            assertArrayEquals(expected.get(i), actual.get(i), (float) tolerance, message + ", corner " + i);
        }
    }

    /**
     * Gets the size of the box that holds the chunks.
     *
     * @param chunks chunks.
     * @return length of the diagonal of the box.
     */
    private static double sizeOf(final List<DataChunk> chunks) {
        var sum = 0.0;
        for (var axis = 0; axis < TRIANGLE_VERTICES; axis++) {
            var min = Double.MAX_VALUE;
            var max = -Double.MAX_VALUE;
            for (final var chunk : chunks) {
                final var data = chunk.getVerticesCoordinatesData();
                for (var i = axis; i < data.length; i += TRIANGLE_VERTICES) {
                    min = Math.min(min, data[i]);
                    max = Math.max(max, data[i]);
                }
            }
            sum += (max - min) * (max - min);
        }
        return Math.sqrt(sum);
    }

    /**
     * Gets the chunk with a name.
     *
     * @param chunks chunks.
     * @param name   name.
     * @return the chunk.
     */
    private static DataChunk chunkNamed(final List<DataChunk> chunks, final String name) {
        return chunks.stream().filter(chunk -> name.equals(chunk.getName())).findFirst().orElseThrow();
    }

    /**
     * Checks the positions in the scene of the corners of a triangle.
     *
     * @param chunk    chunk.
     * @param pose     pose.
     * @param expected position of each point of the triangle.
     */
    private static void assertWorld(final DataChunk chunk, final ScenePose pose, final double[][] expected) {
        assertValues(chunk, TRIANGLE_CORNERS, worldOf(chunk, pose).positions(), expected);
    }

    /**
     * Checks the positions and normals in the scene of the corners of a chunk.
     *
     * @param chunk     chunk.
     * @param pose      pose.
     * @param corners   point of the file of each corner.
     * @param positions expected position of each point of the file.
     * @param normals   expected normal of each point of the file.
     */
    private static void assertDeformed(final DataChunk chunk, final ScenePose pose, final int[] corners,
                                       final double[][] positions, final double[][] normals) {
        final var world = worldOf(chunk, pose);
        assertValues(chunk, corners, world.positions(), positions);
        assertValues(chunk, corners, world.normals(), normals);
    }

    /**
     * Checks the values of the corners of a chunk.
     *
     * @param chunk    chunk.
     * @param corners  point of the file of each corner.
     * @param data     three values for each vertex of the chunk.
     * @param expected expected values of each point of the file.
     */
    private static void assertValues(final DataChunk chunk, final int[] corners, final float[] data,
                                     final double[][] expected) {
        final var actual = cornersOf(chunk, data);
        assertEquals(corners.length, actual.size());
        for (var i = 0; i < corners.length; i++) {
            final var point = expected[corners[i]];
            for (var axis = 0; axis < TRIANGLE_VERTICES; axis++) {
                assertEquals(point[axis], actual.get(i)[axis], ANIMATED_TOLERANCE,
                        chunk.getName() + ", corner " + i + ", axis " + axis);
            }
        }
    }

    /**
     * Converts positions of a USDA layer to meters with Y up.
     *
     * @param positions     positions.
     * @param metersPerUnit unit of the layer.
     * @param upAxis        up axis of the layer.
     * @return converted positions.
     */
    private static float[] toGltfSpace(final float[] positions, final double metersPerUnit, final USDUpAxis upAxis) {
        final var result = new float[positions.length];
        final var zUp = upAxis == USDUpAxis.Z;
        for (var v = 0; v < positions.length; v += TRIANGLE_VERTICES) {
            result[v] = (float) (positions[v] * metersPerUnit);
            result[v + 1] = (float) ((zUp ? positions[v + 2] : positions[v + 1]) * metersPerUnit);
            result[v + 2] = (float) ((zUp ? -positions[v + 1] : positions[v + 2]) * metersPerUnit);
        }
        return result;
    }

    /**
     * Checks that a USDA file and its glTF form, which have one mesh, move the same vertices in the same way. Vertices
     * are related by their positions in the rest pose, so that the triangulation does not matter.
     *
     * @param usdName  USDA file.
     * @param gltfName glTF file.
     * @param vertices number of vertices of the mesh.
     * @param atOne    positions that some vertices must have at 1 second, in meters with Y up.
     * @throws Exception if something fails.
     */
    private static void assertPair(final String usdName, final String gltfName, final int vertices,
                                   final double[][] atOne) throws Exception {
        try (var usd = new USDZReader(TestFiles.get(usdName));
             var gltf = new GLTFReader(TestFiles.get(gltfName))) {
            usd.setAnimationEnabled(true);
            gltf.setAnimationEnabled(true);
            final var chunk = readAll(usd).getFirst();
            final var other = readAll(gltf).getFirst();
            final var unit = usd.getMetersPerUnit();
            final var upAxis = usd.getUpAxis();
            assertEquals(USDUpAxis.Z, upAxis);
            assertEquals(vertices, chunk.getVerticesCoordinatesData().length / TRIANGLE_VERTICES);
            assertEquals(vertices, other.getVerticesCoordinatesData().length / TRIANGLE_VERTICES);

            final var rest = toGltfSpace(worldOf(chunk, new ScenePose(usd.getScene())).positions(), unit, upAxis);
            final var otherRest = worldOf(other, new ScenePose(gltf.getScene())).positions();
            final var match = new int[vertices];
            for (var v = 0; v < vertices; v++) {
                match[v] = nearest(otherRest, tuple(rest, v, TRIANGLE_VERTICES));
                assertArrayEquals(tuple(rest, v, TRIANGLE_VERTICES), tuple(otherRest, match[v], TRIANGLE_VERTICES),
                        (float) PAIR_TOLERANCE);
            }
            assertEquals(vertices, Arrays.stream(match).distinct().count());

            for (final var time : COMPARED_TIMES) {
                final var positions = toGltfSpace(
                        worldOf(chunk, sampled(usd.getScene(), time)).positions(), unit, upAxis);
                final var expected = worldOf(other, sampled(gltf.getScene(), time)).positions();
                for (var v = 0; v < vertices; v++) {
                    assertArrayEquals(tuple(expected, match[v], TRIANGLE_VERTICES),
                            tuple(positions, v, TRIANGLE_VERTICES), (float) PAIR_TOLERANCE,
                            usdName + " at " + time + ", vertex " + v);
                }
            }
            final var positions = toGltfSpace(worldOf(chunk, sampled(usd.getScene(), 1.0)).positions(), unit,
                    upAxis);
            for (final var point : atOne) {
                final var expected = new float[]{(float) point[0], (float) point[1], (float) point[2]};
                assertArrayEquals(expected,
                        tuple(positions, nearest(positions, expected), TRIANGLE_VERTICES), (float) PAIR_TOLERANCE);
            }
        }
    }

    /**
     * Gets the vertex that is nearest to a point.
     *
     * @param positions positions of the vertices.
     * @param point     point.
     * @return index of the vertex.
     */
    private static int nearest(final float[] positions, final float[] point) {
        var result = 0;
        var best = Double.MAX_VALUE;
        for (var v = 0; v < positions.length / TRIANGLE_VERTICES; v++) {
            var distance = 0.0;
            for (var axis = 0; axis < TRIANGLE_VERTICES; axis++) {
                final var d = positions[v * TRIANGLE_VERTICES + axis] - point[axis];
                distance += d * d;
            }
            if (distance < best) {
                best = distance;
                result = v;
            }
        }
        return result;
    }

    /**
     * Checks that {@link #SUPPORTED_LAYER} with a change fails with animation, naming what is not supported.
     *
     * @param target      text to be replaced.
     * @param replacement new text.
     * @param path        path of the prim that the message must name.
     * @param feature     feature that the message must name.
     * @throws Exception if something else fails.
     */
    private void assertUnsupported(final String target, final String replacement, final String path,
                                   final String feature) throws Exception {
        assertTrue(SUPPORTED_LAYER.contains(target), target);
        try (var reader = new USDZReader(layer("unsupported.usda",
                SUPPORTED_LAYER.replaceFirst(Pattern.quote(target), Matcher.quoteReplacement(replacement))))) {
            reader.setAnimationEnabled(true);

            final var exception = assertThrows(GeometryDataException.class, () -> readAll(reader), replacement);

            final var message = exception.getMessage();
            assertNotNull(message, replacement);
            assertTrue(message.contains(path), message);
            assertTrue(message.contains(feature), message);
        }
    }

    /**
     * Weight of an influence of a vertex of the grid before being normalised, which is between 1 and 6.
     *
     * @param column    column of the vertex.
     * @param row       row of the vertex.
     * @param influence number of the influence.
     * @return the weight.
     */
    private static int gridWeight(final int column, final int row, final int influence) {
        return 1 + (column + row + influence) % GRID_INFLUENCES;
    }

    /**
     * Gets the joint of an influence of a vertex of the grid.
     *
     * @param column    column of the vertex.
     * @param influence number of the influence.
     * @return the joint.
     */
    private static int gridJoint(final int column, final int influence) {
        return column * (GRID_JOINTS - GRID_INFLUENCES) / (GRID_SIDE - 1) + influence;
    }

    /**
     * Writes a grid of squares in the XY plane, skinned to joints that move along Z: joint j moves j units in 1 second.
     *
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File gridFile() throws IOException {
        final var file = tempDir.resolve("grid.usda").toFile();
        final var identity = String.join(", ", Collections.nCopies(GRID_JOINTS, IDENTITY));
        final var names = IntStream.range(0, GRID_JOINTS).mapToObj(j -> "\"j" + j + "\"")
                .collect(Collectors.joining(", "));
        final var start = String.join(", ", Collections.nCopies(GRID_JOINTS, "(0, 0, 0)"));
        final var end = IntStream.range(0, GRID_JOINTS).mapToObj(j -> "(0, 0, " + j + ")")
                .collect(Collectors.joining(", "));
        try (var out = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            out.write("#usda 1.0\n(\n    timeCodesPerSecond = 10\n)\ndef SkelRoot \"root\"\n{\n"
                    + "rel skel:skeleton = </root/skeleton>\nrel skel:animationSource = </root/animation>\n"
                    + "def Skeleton \"skeleton\"\n{\nuniform token[] joints = [" + names + "]\n"
                    + "uniform matrix4d[] bindTransforms = [" + identity + "]\n}\n"
                    + "def SkelAnimation \"animation\"\n{\nuniform token[] joints = [" + names + "]\n"
                    + "float3[] translations.timeSamples = {0: [" + start + "], 10: [" + end + "]}\n}\n"
                    + "def Mesh \"grid\"\n{\npoint3f[] points = [");
            for (var row = 0; row < GRID_SIDE; row++) {
                for (var column = 0; column < GRID_SIDE; column++) {
                    out.write("(" + column + ", " + row + ", 0),");
                }
            }
            out.write("]\nint[] faceVertexCounts = [");
            for (var i = 0; i < (GRID_SIDE - 1) * (GRID_SIDE - 1); i++) {
                out.write("4,");
            }
            out.write("]\nint[] faceVertexIndices = [");
            for (var row = 0; row < GRID_SIDE - 1; row++) {
                for (var column = 0; column < GRID_SIDE - 1; column++) {
                    final var v = row * GRID_SIDE + column;
                    out.write(v + "," + (v + 1) + "," + (v + GRID_SIDE + 1) + "," + (v + GRID_SIDE) + ",");
                }
            }
            out.write("]\nint[] primvars:skel:jointIndices = [");
            for (var row = 0; row < GRID_SIDE; row++) {
                for (var column = 0; column < GRID_SIDE; column++) {
                    for (var i = 0; i < GRID_INFLUENCES; i++) {
                        out.write(gridJoint(column, i) + ",");
                    }
                }
            }
            out.write("] (\nelementSize = " + GRID_INFLUENCES + "\ninterpolation = \"vertex\"\n)\n"
                    + "float[] primvars:skel:jointWeights = [");
            for (var row = 0; row < GRID_SIDE; row++) {
                for (var column = 0; column < GRID_SIDE; column++) {
                    for (var i = 0; i < GRID_INFLUENCES; i++) {
                        out.write(gridWeight(column, row, i) + ",");
                    }
                }
            }
            out.write("] (\nelementSize = " + GRID_INFLUENCES + "\ninterpolation = \"vertex\"\n)\n}\n}\n");
        }
        return file;
    }

    /**
     * Reads the grid with a number of influences and a limit of joints, and checks its chunks.
     *
     * @param influences influences kept for each vertex.
     * @throws Exception if something fails.
     */
    private void assertGrid(final int influences) throws Exception {
        try (var reader = new USDZReader(gridFile())) {
            reader.setAnimationEnabled(true);
            reader.setInfluencesPerVertex(influences);
            reader.setMaxJointsInChunk(GRID_JOINT_LIMIT);
            final var chunks = readAll(reader);
            final var scene = reader.getScene();
            final var seen = new BitSet();
            var vertices = 0;
            var triangles = 0;

            final var poses = Arrays.stream(GRID_TIMES).mapToObj(time -> sampled(scene, time)).toList();
            for (final var chunk : chunks) {
                final var coords = chunk.getVerticesCoordinatesData();
                final var count = coords.length / TRIANGLE_VERTICES;
                assertTrue(count <= reader.getMaxVerticesInChunk());
                assertTrue(chunk.getJointPalette().length <= GRID_JOINT_LIMIT);
                vertices += count;
                triangles += chunk.getIndicesData().length / TRIANGLE_VERTICES;
                final var weights = chunk.getJointWeightsData();
                assertEquals(count * influences, weights.length);
                for (var v = 0; v < count; v++) {
                    var sum = 0.0;
                    for (var i = 0; i < influences; i++) {
                        sum += weights[v * influences + i];
                        final var joint = Short.toUnsignedInt(chunk.getJointIndicesData()[v * influences + i]);
                        assertTrue(joint < chunk.getJointPalette().length);
                    }
                    assertEquals(1.0, sum, WEIGHT_SUM_TOLERANCE);
                }
                for (var t = 0; t < GRID_TIMES.length; t++) {
                    assertGridPositions(coords, worldOf(chunk, poses.get(t)).positions(), influences, GRID_TIMES[t]);
                }
                for (var v = 0; v < count; v++) {
                    seen.set((int) coords[v * TRIANGLE_VERTICES + 1] * GRID_SIDE
                            + (int) coords[v * TRIANGLE_VERTICES]);
                }
            }

            assertTrue(chunks.size() > 1);
            assertEquals(GRID_SIDE * GRID_SIDE, seen.cardinality());
            // chunks repeat the vertices that they share
            assertTrue(vertices > GRID_SIDE * GRID_SIDE);
            assertEquals(2 * (GRID_SIDE - 1) * (GRID_SIDE - 1), triangles);
        }
    }

    /**
     * Checks the skinned positions of a chunk of the grid. Each vertex only depends on its point of the file, so the
     * copies of a vertex in several chunks are equal. A vertex rises the weighted mean of the joints that it keeps,
     * which are those with the largest weights.
     *
     * @param coords     positions of the chunk, which give the column and row of each vertex.
     * @param positions  skinned positions.
     * @param influences influences kept for each vertex.
     * @param time       time in seconds.
     */
    private static void assertGridPositions(final float[] coords, final float[] positions, final int influences,
                                            final double time) {
        for (var v = 0; v < coords.length; v += TRIANGLE_VERTICES) {
            final var column = (int) coords[v];
            final var row = (int) coords[v + 1];
            var sum = 0.0;
            var height = 0.0;
            for (var i = 0; i < GRID_INFLUENCES; i++) {
                final var weight = gridWeight(column, row, i);
                if (weight > GRID_INFLUENCES - influences) {
                    sum += weight;
                    height += weight * (double) gridJoint(column, i);
                }
            }
            assertEquals(column, positions[v], GRID_TOLERANCE);
            assertEquals(row, positions[v + 1], GRID_TOLERANCE);
            assertEquals(time * height / sum, positions[v + 2], GRID_TOLERANCE);
        }
    }

    /**
     * Positions and normals of a chunk in the space of the scene.
     *
     * @param positions positions.
     * @param normals   normals, or null.
     */
    private record World(float[] positions, float[] normals) {
    }
}
