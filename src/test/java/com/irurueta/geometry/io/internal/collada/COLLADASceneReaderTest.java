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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.io.AnimatableReader;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.TestFiles;
import com.irurueta.geometry.io.TransformOperation;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADASceneReader}.
 */
class COLLADASceneReaderTest {

    /**
     * Tolerance used to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-4f;

    /**
     * Memory limit of the stager.
     */
    private static final long BUFFERED_INTS = 65_536L;

    /**
     * Distance between the cuts of a sample.
     */
    private static final int CUT_STEP = 3;

    /**
     * Maximum number of vertices of a chunk.
     */
    private static final int MAX_VERTICES = 1_048_576;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS = 3;

    /**
     * Number of indices of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Number of nodes nested beyond the limit.
     */
    private static final int TOO_DEEP = COLLADASceneReader.MAX_NODE_DEPTH + 10;

    /**
     * Number of levels of the expansion bomb.
     */
    private static final int BOMB_LEVELS = 8;

    /**
     * Number of instances of the next level in each level of the expansion bomb.
     */
    private static final int BOMB_FAN_OUT = 10;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Half of a byte, as the color 0.5 is stored.
     */
    private static final int HALF_BYTE = 128;

    /**
     * Value of a full color component.
     */
    private static final int FULL_BYTE = 255;

    /**
     * Number of meshes of a geometry whose primitives have two layouts, one of them twice.
     */
    private static final int LAYOUT_MESHES = 3;

    /**
     * Number of geometries of the document without scene that have a mesh.
     */
    private static final int GEOMETRIES = 3;

    /**
     * Z coordinate of the second instance of a node.
     */
    private static final float SECOND_Z = 5.0f;

    /**
     * Specular coefficient of the material of a test.
     */
    private static final float SHININESS = 32.0f;

    /**
     * Percentage of transparency of a transparent alpha of 0.25.
     */
    private static final short QUARTER_OPACITY_PERCENT = 75;

    /**
     * Percentage of transparency when the luminance of the transparent color is 0.5.
     */
    private static final short HALF_OPACITY_PERCENT = 50;

    /**
     * Number of triangles of the cube samples.
     */
    private static final int CUBE_TRIANGLES = 12;

    /**
     * Meters per unit of the cube sample in centimeters.
     */
    private static final double CENTIMETER = 0.01;

    /**
     * Meters per unit of a sample in inches.
     */
    private static final double INCH = 0.0254;

    /**
     * Number of textures of the sample with textures.
     */
    private static final int SAMPLE_TEXTURES = 3;

    /**
     * Angle of the skew test, whose tangent is 1.
     */
    private static final int SKEW_ANGLE = 45;

    /**
     * Position of the skew among the operations of the node of a test.
     */
    private static final int SKEW_OPERATION = 3;

    /**
     * Distance of the eye of the look at test.
     */
    private static final float EYE_DISTANCE = 5.0f;

    /**
     * Tolerance used to compare doubles.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Angle in degrees of the rotations of a node.
     */
    private static final double ROTATION_ANGLE = 90.0;

    /**
     * Vertical field of view of a camera, in degrees.
     */
    private static final double YFOV = 37.5;

    /**
     * Near plane of a camera.
     */
    private static final double ZNEAR = 0.5;

    /**
     * Far plane of a camera.
     */
    private static final double ZFAR = 100.0;

    /**
     * Horizontal magnification of a camera.
     */
    private static final double XMAG = 2.0;

    /**
     * Library with a perspective camera, an orthographic one, one without projection and one without identifier.
     */
    private static final String CAMERAS = "<library_cameras><camera id=\"persp\" name=\"P\"><asset/><optics>"
            + "<technique_common><extra/><perspective><yfov sid=\"fov\">" + YFOV + "</yfov><aspect_ratio>1"
            + "</aspect_ratio><znear sid=\"near\">" + ZNEAR + "</znear><zfar>" + ZFAR + "</zfar><extra/>"
            + "</perspective><orthographic/></technique_common><technique/></optics></camera>"
            + "<camera id=\"ortho\"><optics><technique_common><orthographic><xmag>" + XMAG + "</xmag>"
            + "</orthographic></technique_common></optics></camera>"
            + "<camera id=\"empty\"><optics><technique_common/></optics></camera>"
            + "<camera><optics><technique_common><perspective/></technique_common></optics></camera><extra/>"
            + "</library_cameras>";

    /**
     * Positions of the square, in order.
     */
    private static final String SQUARE_POSITIONS = "0 0 0 1 0 0 1 1 0 0 1 0";

    /**
     * Source of the positions of the square, and the vertices that use it.
     */
    private static final String SQUARE = source("pos", SQUARE_POSITIONS, 4, 3, 0, "X Y Z")
            + "<vertices id=\"vtx\"><input semantic=\"POSITION\" source=\"#pos\"/></vertices>";

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * A stride too small for a matrix.
     */
    private static final int HALF_MATRIX = 8;

    /**
     * Number of positions of the square.
     */
    private static final long SQUARE_VERTICES = 4;

    /**
     * Joints of the skins of the tests.
     */
    private static final String SKIN_NAMES = "<source id=\"j\"><Name_array>a b</Name_array><technique_common>"
            + "<accessor count=\"2\"/></technique_common></source>";

    /**
     * Weights of the skins of the tests.
     */
    private static final String SKIN_WEIGHTS = "<source id=\"w\"><float_array>0.5 1</float_array><technique_common>"
            + "<accessor count=\"2\"/></technique_common></source>";

    /**
     * Joints element of the skins of the tests.
     */
    private static final String SKIN_JOINTS = "<joints><input semantic=\"JOINT\" source=\"#j\"/></joints>";

    /**
     * Inputs of the weights of the skins of the tests.
     */
    private static final String SKIN_INPUTS = "<input semantic=\"JOINT\" source=\"#j\" offset=\"0\"/>"
            + "<input semantic=\"WEIGHT\" source=\"#w\" offset=\"1\"/>";

    /**
     * Influences of the positions of the square.
     */
    private static final String SKIN_V = "<vertex_weights count=\"4\">" + SKIN_INPUTS
            + "<vcount>1 1 1 1</vcount><v>0 0 1 1 0 0 1 1</v></vertex_weights>";

    /**
     * Number of instances of a controller and a target.
     */
    private static final int TARGET_INSTANCES = 3;

    /**
     * Weight of the targets of the deformed documents.
     */
    private static final double MORPH_WEIGHT = 0.5;

    /**
     * Content of a morph with one target.
     */
    private static final String MORPH_SOURCES = "<source id=\"t\"><IDREF_array>h</IDREF_array><technique_common>"
            + "<accessor count=\"1\"/></technique_common></source><source id=\"mw\">"
            + "<float_array id=\"mw-array\">0.5</float_array><technique_common><accessor count=\"1\" "
            + "stride=\"1\"/></technique_common></source><targets><input semantic=\"MORPH_TARGET\" "
            + "source=\"#t\"/><input semantic=\"MORPH_WEIGHT\" source=\"#mw\"/></targets>";

    /**
     * Verifies that a triangle is read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenTriangles_stagesTriangle() throws Exception {
        final var chunks = chunksOf(squareDocument(triangles("0 1 2")));

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(CORNERS, chunk.getIndicesData().length);
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}, triangleCoordinates(chunk, 0), ABSOLUTE_ERROR);
        assertEquals("N", chunk.getName());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
    }

    /**
     * Verifies that a polylist of a quad gives two triangles.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPolylistQuad_giveTwoTriangles() throws Exception {
        final var chunks = chunksOf(squareDocument(polylist("4", "0 1 2 3")));

        assertEquals(1, chunks.size());
        assertEquals(2 * CORNERS, chunks.getFirst().getIndicesData().length);
        assertEquals(COORDS * 4, chunks.getFirst().getVerticesCoordinatesData().length);
    }

    /**
     * Verifies that a polylist with empty polygons, a line and a triangle gives a triangle chunk and a line chunk.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPolylistWithEmptyAndSmallPolygons_skipsEmptyAndKeepsLines() throws Exception {
        final var chunks = chunksOf(squareDocument(polylist("0 3 0 2", "0 1 2 2 3")));

        assertEquals(2, chunks.size());
        assertEquals(CORNERS, chunks.get(0).getIndicesData().length);
        assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
        assertEquals(2, chunks.get(1).getIndicesData().length);
    }

    /**
     * Verifies that a polylist with a single corner gives a point.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPolylistWithSingleCorner_givesPoint() throws Exception {
        final var chunks = chunksOf(squareDocument(polylist("1", "2")));

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.POINTS, chunks.getFirst().getPrimitiveType());
    }

    /**
     * Verifies that polygons with the outer polygon of a {@code ph} and a plain polygon are read, without holes.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPolygonsWithPh_readsOuterPolygonsWithoutHoles() throws Exception {
        final var primitives = "<polygons count=\"3\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<ph><p>0 1 2 3</p><h>0 1 2</h></ph><p>0 1 2</p><p>0 1</p></polygons>";
        final var chunks = chunksOf(squareDocument(primitives));

        assertEquals(1, chunks.size());
        assertEquals(3 * CORNERS, chunks.getFirst().getIndicesData().length);
    }

    /**
     * Verifies that triangle strips alternate the winding.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenTriangleStrips_alternatesWinding() throws Exception {
        final var primitives = "<tristrips count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<p>0 1 3 2</p></tristrips>";
        final var chunk = chunksOf(squareDocument(primitives)).getFirst();

        assertEquals(2 * CORNERS, chunk.getIndicesData().length);
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, triangleCoordinates(chunk, 0), ABSOLUTE_ERROR);
        assertArrayEquals(new float[]{0, 1, 0, 1, 0, 0, 1, 1, 0}, triangleCoordinates(chunk, 1), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that degenerate triangles of a strip are dropped.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenTriangleStripHasRepeatedIndices_dropsDegenerateTriangles() throws Exception {
        final var primitives = "<tristrips count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<p>0 1 2 2 3</p></tristrips>";
        final var chunk = chunksOf(squareDocument(primitives)).getFirst();

        assertEquals(CORNERS, chunk.getIndicesData().length);
    }

    /**
     * Verifies that triangle fans share their first corner.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenTriangleFans_sharesFirstCorner() throws Exception {
        final var primitives = "<trifans count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<p>0 1 2 3</p></trifans>";
        final var chunk = chunksOf(squareDocument(primitives)).getFirst();

        assertEquals(2 * CORNERS, chunk.getIndicesData().length);
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}, triangleCoordinates(chunk, 0), ABSOLUTE_ERROR);
        assertArrayEquals(new float[]{0, 0, 0, 1, 1, 0, 0, 1, 0}, triangleCoordinates(chunk, 1), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that lines and line strips give line chunks.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenLinesAndLineStrips_giveSegments() throws Exception {
        final var primitives = "<lines count=\"2\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<p>0 1 2 3</p></lines>"
                + "<linestrips count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<p>0 1 2</p></linestrips>";
        final var chunks = chunksOf(squareDocument(primitives));

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.LINES, chunks.getFirst().getPrimitiveType());
        assertEquals(2 * 2 * 2, chunks.getFirst().getIndicesData().length);
    }

    /**
     * Verifies that an accessor with offset and stride, and inputs with different offsets, are read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenAccessorHasOffsetAndStride_readsRightComponents() throws Exception {
        final var mesh = source("pos", "9 9 0 0 0 9 9 1 0 0 9 9 1 1 0 9 9 0 1 0", 4, 5, 2, "X Y Z")
                + source("nrm", "0 0 1", 1, 3, 0, "X Y Z")
                + "<vertices id=\"vtx\"><input semantic=\"POSITION\" source=\"#pos\"/></vertices>"
                + "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<input semantic=\"NORMAL\" source=\"#nrm\" offset=\"1\"/><p>0 0 1 0 2 0</p></triangles>";
        final var chunk = chunksOf(meshDocument(mesh)).getFirst();

        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}, triangleCoordinates(chunk, 0), ABSOLUTE_ERROR);
        assertEquals(COORDS * CORNERS, chunk.getNormalsData().length);
        assertEquals(1.0f, chunk.getNormalsData()[2], ABSOLUTE_ERROR);
    }

    /**
     * Verifies that normals, texture coordinates and colors of {@code vertices} are used.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenVerticesHaveOtherInputs_givesNormalsTextureCoordinatesAndColors() throws Exception {
        final var mesh = SQUARE.replace("</vertices>", "<input semantic=\"NORMAL\" source=\"#nrm\"/>"
                + "<input semantic=\"TEXCOORD\" source=\"#uv\"/><input semantic=\"COLOR\" source=\"#col\"/></vertices>")
                + source("nrm", "0 0 1 0 0 1 0 0 1 0 0 1", 4, 3, 0, "X Y Z")
                + source("uv", "0 0 1 0 1 1 0 1", 4, 2, 0, "S T")
                + source("col", "1 0 0 0 1 0 0 0 1 1 1 1", 4, 3, 0, "R G B")
                + triangles("0 1 2");
        final var chunk = chunksOf(meshDocument(mesh)).getFirst();

        assertTrue(chunk.isNormalsDataAvailable());
        assertEquals(COORDS * 3, chunk.getNormalsData().length);
        assertEquals(1.0f, chunk.getNormalsData()[2], ABSOLUTE_ERROR);
        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1}, chunk.getTextureCoordinatesData(), ABSOLUTE_ERROR);
        assertEquals(COORDS, chunk.getColorComponents());
        assertArrayEquals(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255}, chunk.getColorData());
    }

    /**
     * Verifies that colors with alpha keep 4 components.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenColorsHaveAlpha_givesFourComponents() throws Exception {
        final var mesh = SQUARE
                + source("col", "1 0 0 0.5 0 1 0 1 0 0 1 1 1 1 1 0", 4, 4, 0, "R G B A")
                + "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<input semantic=\"COLOR\" source=\"#col\" offset=\"0\"/><p>0 1 2</p></triangles>";
        final var chunk = chunksOf(meshDocument(mesh)).getFirst();

        assertEquals(RGBA, chunk.getColorComponents());
        assertEquals(HALF_BYTE, chunk.getColorData()[RGBA - 1]);
    }

    /**
     * Verifies that the lowest set of texture coordinates is used, and the others are lost.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSeveralTextureSets_usesLowestSet() throws Exception {
        final var mesh = SQUARE
                + source("uv1", "0.5 0.5 0.5 0.5 0.5 0.5 0.5 0.5", 4, 2, 0, "S T")
                + source("uv0", "0 0 1 0 1 1 0 1", 4, 2, 0, "S T")
                + "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<input semantic=\"TEXCOORD\" source=\"#uv1\" offset=\"1\" set=\"1\"/>"
                + "<input semantic=\"TEXCOORD\" source=\"#uv0\" offset=\"2\" set=\"0\"/>"
                + "<p>0 0 0 1 1 1 2 2 2</p></triangles>";
        final var chunk = chunksOf(meshDocument(mesh)).getFirst();

        assertArrayEquals(new float[]{0, 0, 1, 0, 1, 1}, chunk.getTextureCoordinatesData(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that primitives with different inputs go to different instances of the same geometry.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPrimitivesHaveDifferentInputs_createsOneMeshForEachLayout() throws Exception {
        final var mesh = SQUARE + source("nrm", "0 0 1", 1, 3, 0, "X Y Z")
                + triangles("0 1 2")
                + "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                + "<input semantic=\"NORMAL\" source=\"#nrm\" offset=\"1\"/><p>0 0 1 0 2 0</p></triangles>"
                + triangles("0 2 3");
        try (var scene = readScene(meshDocument(mesh))) {
            assertEquals(LAYOUT_MESHES, scene.getInstances().size());
        }
    }

    /**
     * Verifies that consecutive primitives with the same inputs share a mesh and are grouped by material.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenConsecutivePrimitivesShareLayout_sharesMeshAndSplitsByMaterial() throws Exception {
        final var mesh = SQUARE + triangles("0 1 2").replace("<triangles ", "<triangles material=\"a\" ")
                + triangles("0 2 3").replace("<triangles ", "<triangles material=\"b\" ");
        try (var scene = readScene(meshDocument(mesh))) {
            assertEquals(1, scene.getInstances().size());
            assertEquals(2, scene.getInstances().getFirst().mesh().getGroups().size());
        }
    }

    /**
     * Verifies the transform of each kind of transformation of a node.
     *
     * @param transform XML of the transformation.
     * @param expected  expected coordinates of the triangle.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @MethodSource("transforms")
    void read_whenNodeHasTransformation_appliesIt(final String transform, final float[] expected) throws Exception {
        final var document = document(geometry("g", "G", SQUARE + triangles("0 1 2"))
                + scene("<node id=\"n\">" + transform + "<instance_geometry url=\"#g\"/></node>"));
        final var chunk = chunksOf(document).getFirst();

        assertArrayEquals(expected, triangleCoordinates(chunk, 0), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that nested nodes compose their matrices, and that a node without name gives the name of its geometry.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNodesAreNested_composesMatrices() throws Exception {
        final var nodes = "<node id=\"a\" name=\"A\"><translate>1 0 0</translate>"
                + "<node id=\"b\"><translate>0 2 0</translate><instance_geometry url=\"#g\"/></node></node>";
        final var chunks = chunksOf(document(geometry("g", "Geometry", SQUARE + triangles("0 1 2")) + scene(nodes)));

        assertEquals(1, chunks.size());
        assertArrayEquals(new float[]{1, 2, 0, 2, 2, 0, 2, 3, 0}, triangleCoordinates(chunks.getFirst(), 0),
                ABSOLUTE_ERROR);
        assertEquals("Geometry", chunks.getFirst().getName());
    }

    /**
     * Verifies that instances of nodes of a library are expanded, once for each instance.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNodeIsInstanced_expandsEachInstance() throws Exception {
        final var libraryNodes = "<library_nodes><node id=\"lib\" name=\"Lib\"><instance_geometry url=\"#g\"/>"
                + "</node></library_nodes>";
        final var nodes = "<node id=\"a\"><translate>1 0 0</translate><instance_node url=\"#lib\"/></node>"
                + "<node id=\"b\"><translate>0 0 5</translate><instance_node url=\"#lib\"/></node>";
        final var chunks = chunksOf(document(libraryNodes + geometry("g", "G", SQUARE + triangles("0 1 2"))
                + scene(nodes)));

        assertEquals(2, chunks.size());
        assertEquals("Lib", chunks.get(0).getName());
        assertEquals(1.0f, chunks.get(0).getVerticesCoordinatesData()[0], ABSOLUTE_ERROR);
        assertEquals(SECOND_Z, chunks.get(1).getVerticesCoordinatesData()[2], ABSOLUTE_ERROR);
    }

    /**
     * Verifies that a controller gives its source geometry with the bind shape matrix, also through another
     * controller, and that the libraries can be in any order.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenInstanceController_usesSourceGeometryWithBindShape() throws Exception {
        final var controllers = "<library_controllers><controller id=\"outer\"><morph source=\"#inner\"/></controller>"
                + "<controller id=\"inner\"><skin source=\"#g\"><bind_shape_matrix>1 0 0 3 0 1 0 0 0 0 1 0 0 0 0 1"
                + "</bind_shape_matrix><source id=\"ignored\"/></skin><extra/></controller></library_controllers>";
        final var body = scene("<node id=\"n\" name=\"Skinned\"><translate>0 1 0</translate>"
                + "<instance_controller url=\"#outer\"><skeleton>#n</skeleton></instance_controller></node>")
                + controllers + geometry("g", "G", SQUARE + triangles("0 1 2"));
        final var chunk = chunksOf(document(body)).getFirst();

        assertArrayEquals(new float[]{3, 1, 0, 4, 1, 0, 4, 2, 0}, triangleCoordinates(chunk, 0), ABSOLUTE_ERROR);
        assertEquals("Skinned", chunk.getName());
    }

    /**
     * Verifies that bound materials are given to the chunks, and that an unbound symbol has no material.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenMaterialsAreBound_givesMaterialsToChunks() throws Exception {
        final var mesh = SQUARE + triangles("0 1 2").replace("<triangles ", "<triangles material=\"red\" ")
                + triangles("0 2 3").replace("<triangles ", "<triangles material=\"other\" ");
        final var materials = "<library_effects><effect id=\"fx\"><profile_COMMON><technique sid=\"common\"><phong>"
                + "<diffuse><color>1 0 0 1</color></diffuse><shininess><float>32</float></shininess></phong>"
                + "</technique></profile_COMMON></effect></library_effects>"
                + "<library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/></material>"
                + "</library_materials>";
        final var node = "<node id=\"n\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
                + "<instance_material symbol=\"red\" target=\"#mat\"><bind_vertex_input semantic=\"UV\" "
                + "input_semantic=\"TEXCOORD\" input_set=\"0\"/></instance_material></technique_common>"
                + "</bind_material></instance_geometry></node>";
        final var chunks = chunksOf(document(materials + geometry("g", "G", mesh) + scene(node)));

        assertEquals(2, chunks.size());
        assertEquals(FULL_BYTE, chunks.get(0).getMaterial().getDiffuseRedColor());
        assertEquals(SHININESS, chunks.get(0).getMaterial().getSpecularCoefficient(), ABSOLUTE_ERROR);
        assertFalse(chunks.get(1).isMaterialAvailable());
    }

    /**
     * Verifies that materials with a diffuse texture are reported as texture materials.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenMaterialHasTexture_reportsTextureMaterial() throws Exception {
        final var materials = "<library_images><image id=\"img\"><init_from>textures/a%20b.png</init_from></image>"
                + "</library_images><library_effects><effect id=\"fx\"><profile_COMMON><newparam sid=\"s\"><sampler2D>"
                + "<instance_image url=\"#img\"/></sampler2D></newparam><technique sid=\"t\"><lambert><diffuse>"
                + "<texture texture=\"s\" texcoord=\"UV\"/></diffuse></lambert></technique></profile_COMMON>"
                + "</effect></library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
                + "</material></library_materials>";
        final var node = "<node id=\"n\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
                + "<instance_material symbol=\"m\" target=\"#mat\"/></technique_common></bind_material>"
                + "</instance_geometry></node>";
        final var mesh = SQUARE + triangles("0 1 2").replace("<triangles ", "<triangles material=\"m\" ");
        try (var scene = readScene(document(materials + geometry("g", "G", mesh) + scene(node)))) {
            assertEquals(1, scene.getTextureMaterials().size());
            assertEquals("textures/a b.png", scene.getTextureMaterials().getFirst().getDiffuseTextureMap()
                    .getFileName());
        }
    }

    /**
     * Verifies that unknown elements are skipped inside a material of COLLADA 1.4 (surface and sampler) and that the
     * texture and the colors are still read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenUnknownElementsAreInMaterial_readsTexture() throws Exception {
        final var materials = "<library_images><image id=\"img\"><init_from><ref>textures/a%20b.png</ref>"
                + "</init_from></image></library_images><library_effects><effect id=\"fx\">"
                + "<newparam sid=\"e\"><float>1</float></newparam><profile_COMMON>"
                + "<newparam sid=\"surf\"><surface type=\"2D\"><init_from>img</init_from></surface></newparam>"
                + "<newparam sid=\"s\"><sampler2D><source>surf</source></sampler2D></newparam>"
                + "<technique sid=\"t\"><newparam sid=\"tp\"><float>2</float></newparam><phong>"
                + "<ambient><param ref=\"tp\"/></ambient>"
                + "<diffuse><texture texture=\"s\" texcoord=\"UV\"/></diffuse>"
                + "<specular><color>1 1 1 1</color></specular><shininess><float>0.5</float></shininess>"
                + "<emission><color>0 0 0 1</color></emission>"
                + "<transparent opaque=\"A_ONE\"><color>0 0 0 1</color></transparent>"
                + "<transparency><float>0.5</float></transparency></phong></technique>"
                + "<technique sid=\"u\"><lambert/></technique></profile_COMMON>"
                + "</effect></library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
                + "</material></library_materials>";
        final var node = "<node id=\"n\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
                + "<instance_material symbol=\"m\" target=\"#mat\"/></technique_common></bind_material>"
                + "</instance_geometry></node>";
        final var mesh = SQUARE + triangles("0 1 2").replace("<triangles ", "<triangles material=\"m\" ");
        final var original = document(materials + geometry("g", "G", mesh) + scene(node));
        final var modified = original.replaceAll("<([A-Za-z][^<>/]*)>",
                "<$1><unknown_element a=\"1\">text<deep/></unknown_element>");
        try (var scene = readScene(modified)) {
            assertEquals(1, scene.getTextureMaterials().size());
            assertEquals("textures/a b.png", scene.getTextureMaterials().getFirst().getDiffuseTextureMap()
                    .getFileName());
        }
    }

    /**
     * Verifies that both modes of {@code opaque} reach the material.
     *
     * @param opaque   value of the attribute.
     * @param expected expected percentage of transparency.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @MethodSource("opaqueModes")
    void read_whenOpaqueMode_computesTransparency(final String opaque, final short expected) throws Exception {
        final var materials = "<library_effects><effect id=\"fx\"><profile_COMMON><technique sid=\"t\"><blinn>"
                + "<transparent" + opaque + "><color>0.5 0.5 0.5 0.25</color></transparent>"
                + "<transparency><float>1</float></transparency></blinn></technique></profile_COMMON></effect>"
                + "</library_effects><library_materials><material id=\"mat\"><instance_effect url=\"#fx\"/>"
                + "</material></library_materials>";
        final var node = "<node id=\"n\"><instance_geometry url=\"#g\"><bind_material><technique_common>"
                + "<instance_material symbol=\"m\" target=\"#mat\"/></technique_common></bind_material>"
                + "</instance_geometry></node>";
        final var mesh = SQUARE + triangles("0 1 2").replace("<triangles ", "<triangles material=\"m\" ");
        final var chunk = chunksOf(document(materials + geometry("g", "G", mesh) + scene(node))).getFirst();

        assertEquals(expected, chunk.getMaterial().getTransparency());
    }

    /**
     * Verifies that without a scene every geometry is returned once, without transform.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenThereIsNoScene_returnsEveryGeometryOnce() throws Exception {
        final var body = geometry("g", "First", SQUARE + triangles("0 1 2"))
                .replace("</library_geometries>", "<geometry id=\"h\"><mesh>" + SQUARE + triangles("0 2 3")
                        + "</mesh></geometry><geometry><mesh>" + SQUARE + triangles("0 1 3")
                        + "</mesh></geometry><geometry id=\"s\"><spline/></geometry></library_geometries>");
        final var chunks = chunksOf(document(body));

        assertEquals(GEOMETRIES, chunks.size());
        assertEquals("First", chunks.get(0).getName());
        assertEquals("h", chunks.get(1).getName());
        assertNull(chunks.get(2).getName());
    }

    /**
     * Verifies that geometries that are not instanced by the scene are not returned.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenGeometryIsNotInstanced_doesNotReturnIt() throws Exception {
        final var body = geometry("g", "G", SQUARE + triangles("0 1 2"))
                .replace("</library_geometries>", "<geometry id=\"unused\"><mesh>" + SQUARE + triangles("0 2 3")
                        + "</mesh></geometry></library_geometries>")
                + scene("<node id=\"n\"><instance_geometry url=\"#g\"/></node>");

        assertEquals(1, chunksOf(document(body)).size());
    }

    /**
     * Verifies the units and the up axis of a document, and their defaults.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void getMetersPerUnit_whenAssetHasUnitsAndUpAxis_returnsThem() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);
        assertEquals(1.0, reader.getMetersPerUnit(), 0.0);
        assertEquals('Y', reader.getUpAxis());

        final var asset = "<asset><contributor><author>x</author></contributor><unit meter=\"0.01\" name=\"cm\"/>"
                + "<up_axis>Z_UP</up_axis></asset>";
        try (var ignore = reader.read(stream(document(asset)))) {
            assertEquals(CENTIMETER, reader.getMetersPerUnit(), 0.0);
            assertEquals('Z', reader.getUpAxis());
        }
    }

    /**
     * Verifies that a document encoded in UTF-16 is read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenDocumentIsUtf16_readsIt() throws Exception {
        final var xml = squareDocument(triangles("0 1 2")).replace("UTF-8", "UTF-16");
        final var reader = new COLLADASceneReader(BUFFERED_INTS);
        try (var scene = reader.read(new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_16)))) {
            assertEquals(1, scene.getInstances().size());
        }
    }

    /**
     * Verifies that the sample with a camera, a light and a box is read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenCubeSample_readsTwelveTriangles() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);
        try (var in = new FileInputStream(TestFiles.get("collada/assimp-cube_triangulate.dae"));
             var scene = reader.read(in)) {
            var indices = 0;
            for (final var chunk : chunksOf(scene)) {
                indices += chunk.getIndicesData().length;
                assertTrue(chunk.isNormalsDataAvailable());
            }
            assertEquals(CUBE_TRIANGLES * CORNERS, indices);
            assertEquals(CENTIMETER, reader.getMetersPerUnit(), 0.0);
            assertEquals('Y', reader.getUpAxis());
        }
    }

    /**
     * Verifies that the sample with textures and colors reports its texture materials.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSampleWithTextures_reportsThreeTextureMaterials() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);
        try (var in = new FileInputStream(TestFiles.get("collada/assimp-kwxport_test_vcolors.dae"));
             var scene = reader.read(in)) {
            assertEquals(SAMPLE_TEXTURES, scene.getTextureMaterials().size());
            var indices = 0;
            for (final var chunk : chunksOf(scene)) {
                indices += chunk.getIndicesData().length;
                assertTrue(chunk.isColorDataAvailable());
                assertTrue(chunk.isTextureCoordinatesDataAvailable());
                assertTrue(chunk.getMaterial().isDiffuseTextureMapAvailable());
            }
            assertEquals(CUBE_TRIANGLES * CORNERS, indices);
            assertEquals(INCH, reader.getMetersPerUnit(), 0.0);
            assertEquals('Z', reader.getUpAxis());
        }
    }

    /**
     * Verifies that elements that the reader does not know, with children and text, are skipped wherever they are:
     * after the start tag of every element of the samples, and that the result does not change.
     *
     * @param name name of the sample.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"collada/assimp-cube_triangulate.dae", "collada/assimp-kwxport_test_vcolors.dae"})
    void read_whenUnknownElementsAreEverywhere_givesTheSameResult(final String name) throws Exception {
        final var original = Files.readString(TestFiles.get(name).toPath(), StandardCharsets.UTF_8);
        final var modified = original.replaceAll("<([A-Za-z][^<>/]*)>",
                "<$1><unknown_element a=\"1\">text<deep/></unknown_element>");
        assertTrue(modified.length() > original.length());
        final var expected = indicesAndVertices(original);
        final var actual = indicesAndVertices(modified);
        assertArrayEquals(expected, actual);
    }

    /**
     * Verifies that a sample cut at some characters is either read or a {@link GeometryDataException}, never another
     * exception.
     *
     * @param name name of the sample.
     * @throws Exception if reading fails with another exception.
     */
    @ParameterizedTest
    @ValueSource(strings = {"collada/assimp-cube_triangulate.dae", "collada/assimp-kwxport_test_vcolors.dae"})
    void read_whenSampleIsCut_readsItOrThrowsGeometryDataException(final String name) throws Exception {
        final var text = Files.readString(TestFiles.get(name).toPath(), StandardCharsets.UTF_8);
        var failures = 0;
        for (var length = 0; length < text.length(); length += CUT_STEP) {
            try {
                indicesAndVertices(text.substring(0, length));
            } catch (final GeometryDataException e) {
                failures++;
            }
        }
        assertTrue(failures > text.length() / (2 * CUT_STEP));
    }

    /**
     * Verifies that documents that cannot be interpreted are a {@link GeometryDataException}.
     *
     * @param xml document.
     */
    @ParameterizedTest
    @MethodSource("invalidDocuments")
    void read_whenDocumentIsNotValid_throwsGeometryDataException(final String xml) {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);

        assertThrows(GeometryDataException.class, () -> reader.read(stream(xml)));
    }

    /**
     * Verifies that a document with an unexpected end is a {@link GeometryDataException}.
     *
     * @param xml document.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "<COLLADA>", "<COLLADA><library_geometries><geometry id=\"g\"><mesh>"})
    void read_whenDocumentIsTruncated_throwsGeometryDataException(final String xml) {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);

        assertThrows(GeometryDataException.class, () -> reader.read(stream(xml)));
    }

    /**
     * Verifies that a cycle of {@code instance_node} is a {@link GeometryDataException}.
     */
    @Test
    void read_whenNodesInstanceEachOther_throwsGeometryDataException() {
        final var libraryNodes = "<library_nodes><node id=\"a\"><instance_node url=\"#b\"/></node>"
                + "<node id=\"b\"><instance_node url=\"#a\"/></node></library_nodes>";
        final var xml = document(libraryNodes + scene("<node id=\"r\"><instance_node url=\"#a\"/></node>"));

        final var e = assertThrows(GeometryDataException.class, () -> chunksOf(xml));
        assertTrue(e.getMessage().contains("contains itself"));
    }

    /**
     * Verifies that a node of the scene that instances its own ancestor is a {@link GeometryDataException}.
     */
    @Test
    void read_whenNodeInstancesItsAncestor_throwsGeometryDataException() {
        final var xml = document(scene("<node id=\"r\"><node id=\"c\"><instance_node url=\"#r\"/></node></node>"));

        assertThrows(GeometryDataException.class, () -> chunksOf(xml));
    }

    /**
     * Verifies that a cycle of controllers is a {@link GeometryDataException}.
     */
    @Test
    void read_whenControllersReferToEachOther_throwsGeometryDataException() {
        final var controllers = "<library_controllers><controller id=\"a\"><skin source=\"#b\"/></controller>"
                + "<controller id=\"b\"><skin source=\"#a\"/></controller></library_controllers>";
        final var xml = document(controllers + scene("<node id=\"n\"><instance_controller url=\"#a\"/></node>"));

        assertThrows(GeometryDataException.class, () -> chunksOf(xml));
    }

    /**
     * Verifies that nodes nested deeper than the limit are a {@link GeometryDataException}.
     */
    @Test
    void read_whenNodesAreNestedTooDeep_throwsGeometryDataException() {
        final var nodes = "<node>".repeat(TOO_DEEP) + "</node>".repeat(TOO_DEEP);

        assertThrows(GeometryDataException.class, () -> chunksOf(document(scene(nodes))));
    }

    /**
     * Verifies that a chain of instances that would expand without end is a {@link GeometryDataException}.
     */
    @Test
    void read_whenInstancesExpandWithoutEnd_throwsGeometryDataException() {
        final var library = new StringBuilder("<library_nodes>");
        for (var i = 0; i < BOMB_LEVELS; i++) {
            library.append("<node id=\"n").append(i).append("\">");
            library.append(("<instance_node url=\"#n" + (i + 1) + "\"/>").repeat(BOMB_FAN_OUT));
            library.append("</node>");
        }
        library.append("<node id=\"n").append(BOMB_LEVELS).append("\"/></library_nodes>");
        final var xml = document(library + scene("<node id=\"r\"><instance_node url=\"#n0\"/></node>"));

        final var e = assertThrows(GeometryDataException.class, () -> chunksOf(xml));
        assertTrue(e.getMessage().contains(String.valueOf(COLLADASceneReader.MAX_INSTANCES)));
    }

    /**
     * Verifies that references to elements that do not exist are a {@link GeometryDataException}.
     *
     * @param body content of the document.
     */
    @ParameterizedTest
    @MethodSource("missingReferences")
    void read_whenReferenceIsMissing_throwsGeometryDataException(final String body) {
        assertThrows(GeometryDataException.class, () -> chunksOf(document(body)));
    }

    /**
     * Verifies that primitives with invalid indices are a {@link GeometryDataException}.
     *
     * @param primitives primitives of the mesh.
     */
    @ParameterizedTest
    @MethodSource("invalidPrimitives")
    void read_whenPrimitivesAreNotValid_throwsGeometryDataException(final String primitives) {
        assertThrows(GeometryDataException.class, () -> chunksOf(squareDocument(primitives)));
    }

    /**
     * Verifies that an accessor that exceeds its array is a {@link GeometryDataException}.
     */
    @Test
    void read_whenAccessorExceedsArray_throwsGeometryDataException() {
        final var mesh = source("pos", "0 0 0 1 0 0", 4, 3, 0, "X Y Z")
                + "<vertices id=\"vtx\"><input semantic=\"POSITION\" source=\"#pos\"/></vertices>" + triangles("0 1 2");

        assertThrows(GeometryDataException.class, () -> chunksOf(meshDocument(mesh)));
    }

    /**
     * Verifies that a source without array is a {@link GeometryDataException}.
     */
    @Test
    void read_whenSourceHasNoArray_throwsGeometryDataException() {
        final var mesh = "<source id=\"pos\"><technique_common><accessor source=\"#a\" count=\"1\" stride=\"3\">"
                + "<param name=\"X\"/><param name=\"Y\"/><param name=\"Z\"/></accessor></technique_common></source>"
                + "<vertices id=\"vtx\"><input semantic=\"POSITION\" source=\"#pos\"/></vertices>" + triangles("0 0 0");

        assertThrows(GeometryDataException.class, () -> chunksOf(meshDocument(mesh)));
    }

    /**
     * Verifies that an animated reading keeps the transformations of a node in order, with their scoped identifiers
     * and angles in radians, and that the matrix of the node is the product of their matrices.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenAnimationEnabled_keepsOperationsAndSids() throws Exception {
        final var transforms = "<translate sid=\"t\">1 2 3</translate><rotate sid=\"r\">0 0 1 90</rotate>"
                + "<scale sid=\"s\">2 3 4</scale><skew sid=\"k\">45 0 1 0 1 0 0</skew>"
                + "<lookat sid=\"l\">5 0 0 0 0 0 0 1 0</lookat><matrix>1 0 0 5 0 1 0 6 0 0 1 7 0 0 0 1</matrix>";

        final var node = readNode(transforms, true);

        final var operations = node.operations();
        assertEquals(Arrays.asList("t", "r", "s", "k", "l", null),
                operations.stream().map(TransformOperation::getName).toList());
        assertEquals(List.of(TransformOperation.Type.TRANSLATION, TransformOperation.Type.AXIS_ROTATION,
                        TransformOperation.Type.SCALE, TransformOperation.Type.SKEW, TransformOperation.Type.LOOK_AT,
                        TransformOperation.Type.MATRIX),
                operations.stream().map(TransformOperation::getType).toList());
        assertArrayEquals(new double[]{0, 0, 1, Math.toRadians(ROTATION_ANGLE)}, operations.get(1).getValues(),
                TOLERANCE);
        assertEquals(Math.toRadians(SKEW_ANGLE), operations.get(SKEW_OPERATION).getValues()[0], TOLERANCE);
        assertTrue(node.nullRotations().isEmpty());

        var matrix = new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1};
        for (final var operation : operations) {
            final var local = new double[matrix.length];
            operation.getMatrix(local, 0);
            matrix = GLTFScene.multiply(matrix, local);
        }
        assertArrayEquals(matrix, node.matrix(), TOLERANCE);
    }

    /**
     * Verifies that a rotation whose axis is zero keeps its axis and its angle, and is marked with its values.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenRotationHasNullAxis_keepsMarkedRotationWithItsValues() throws Exception {
        final var node = readNode("<translate>1 0 0</translate><rotate sid=\"r\">0 0 0 90</rotate>", true);

        assertArrayEquals(new double[]{0, 0, 0, Math.toRadians(ROTATION_ANGLE)},
                node.operations().get(1).getValues(), 0.0);
        assertEquals("r", node.operations().get(1).getName());
        assertEquals(Set.of(1), node.nullRotations().keySet());
        assertArrayEquals(new double[]{0, 0, 0, ROTATION_ANGLE}, node.nullRotations().get(1), 0.0);
    }

    /**
     * Verifies that a rotation whose axis is not finite is kept as a rotation of 0 around X, marked with its values.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenRotationHasInfiniteAxis_keepsMarkedRotationAroundX() throws Exception {
        final var node = readNode("<rotate sid=\"r\">INF 0 0 90</rotate>", true);

        assertArrayEquals(new double[]{1, 0, 0, 0}, node.operations().getFirst().getValues(), 0.0);
        assertEquals(Set.of(0), node.nullRotations().keySet());
    }

    /**
     * Verifies that a skew or a look-at with values that are not finite is kept as the matrix of the static reading.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSkewOrLookAtIsNotFinite_keepsMatrices() throws Exception {
        final var node = readNode("<skew>nan 0 1 0 1 0 0</skew><lookat>inf 0 0 0 0 0 0 1 0</lookat>", true);

        assertEquals(List.of(TransformOperation.Type.MATRIX, TransformOperation.Type.MATRIX),
                node.operations().stream().map(TransformOperation::getType).toList());
    }

    /**
     * Verifies that a static reading does not keep operations, camera instances nor cameras.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenAnimationDisabled_keepsOnlyMatrices() throws Exception {
        final var node = readNode("<translate>1 0 0</translate><instance_camera url=\"#persp\"/>", false);

        assertTrue(node.operations().isEmpty());
        assertTrue(node.cameras().isEmpty());
        try (var reading = read(CAMERAS, false)) {
            assertTrue(reading.reader().getModel().getCameras().isEmpty());
        }
    }

    /**
     * Verifies that the instances of cameras of a node are kept, ignoring those that do not refer to this document.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNodeInstancesCameras_keepsTheirIdentifiers() throws Exception {
        final var node = readNode("<instance_camera url=\"#persp\"><extra/></instance_camera>"
                + "<instance_camera url=\"other.dae#c\"/><instance_camera/><instance_camera url=\" #ortho \"/>",
                true);

        assertEquals(List.of("persp", "ortho"), node.cameras());
    }

    /**
     * Verifies that both types of cameras are read with their values and scoped identifiers, and that cameras without
     * projection or identifier are not kept.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenDocumentHasCameras_keepsThem() throws Exception {
        try (var reading = read(CAMERAS, true)) {
            final var cameras = reading.reader().getModel().getCameras();

            assertEquals(Set.of("persp", "ortho"), cameras.keySet());
            final var perspective = cameras.get("persp");
            assertEquals("P", perspective.name());
            assertEquals(COLLADAModel.CameraType.PERSPECTIVE, perspective.type());
            assertEquals(Map.of(COLLADAModel.Camera.YFOV, new COLLADAModel.CameraValue(YFOV, "fov"),
                    COLLADAModel.Camera.ASPECT_RATIO, new COLLADAModel.CameraValue(1.0, null),
                    COLLADAModel.Camera.ZNEAR, new COLLADAModel.CameraValue(ZNEAR, "near"),
                    COLLADAModel.Camera.ZFAR, new COLLADAModel.CameraValue(ZFAR, null)), perspective.values());
            final var orthographic = cameras.get("ortho");
            assertNull(orthographic.name());
            assertEquals(COLLADAModel.CameraType.ORTHOGRAPHIC, orthographic.type());
            assertEquals(Map.of(COLLADAModel.Camera.XMAG, new COLLADAModel.CameraValue(XMAG, null)),
                    orthographic.values());
        }
    }

    /**
     * Verifies that a camera with a malformed number does not make a static reading fail, but makes an animated one
     * fail.
     *
     * @param value content of the field of view.
     * @throws Exception if the static reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"wide", "", "1 2"})
    void read_whenCameraIsWrong_failsOnlyWithAnimationEnabled(final String value) throws Exception {
        final var body = "<library_cameras><camera id=\"c\"><optics><technique_common><perspective><yfov>" + value
                + "</yfov></perspective></technique_common></optics></camera></library_cameras>";

        try (var reading = read(body, false)) {
            assertTrue(reading.scene().getInstances().isEmpty());
        }
        assertThrows(GeometryDataException.class, () -> read(body, true));
    }

    /**
     * Verifies that the scoped identifiers of colors and floats of an effect are kept.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenEffectHasSids_keepsThemInProperties() throws Exception {
        final var body = "<library_effects><effect id=\"fx\"><profile_COMMON><technique><phong>"
                + "<diffuse><color sid=\"d\">1 0 0 1</color></diffuse>"
                + "<shininess><float sid=\"n\">32</float></shininess><ambient><color>0 0 0 1</color></ambient>"
                + "</phong></technique></profile_COMMON></effect></library_effects>";

        try (var reading = read(body, true)) {
            final var properties = reading.reader().getModel().getEffects().get("fx").properties();

            assertEquals("d", properties.get(COLLADAModel.DIFFUSE).sid());
            assertEquals("n", properties.get(COLLADAModel.SHININESS).sid());
            assertNull(properties.get(COLLADAModel.AMBIENT).sid());
        }
    }

    /**
     * Verifies that an animated reading of a sample stages the same data as a static one, with its instances in nodes
     * instead of with their global transforms.
     *
     * @param name name of the sample.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"collada/assimp-cube_triangulate.dae", "collada/assimp-kwxport_test_vcolors.dae"})
    void read_whenSampleIsReadWithAnimation_givesTheSameChunks(final String name) throws Exception {
        final var xml = Files.readString(TestFiles.get(name).toPath(), StandardCharsets.UTF_8);

        try (var expected = new COLLADASceneReader(BUFFERED_INTS).read(stream(xml));
             var actual = new COLLADASceneReader(BUFFERED_INTS, true).read(stream(xml))) {
            assertNull(expected.getScene());
            assertNotNull(actual.getScene());
            assertEquals(expected.getInstances().size(), actual.getInstances().size());
            for (var i = 0; i < expected.getInstances().size(); i++) {
                assertTrue(actual.getInstances().get(i).node() >= 0);
                final var expectedChunks = meshChunksOf(expected.getInstances().get(i));
                final var actualChunks = meshChunksOf(actual.getInstances().get(i));

                assertEquals(expectedChunks.size(), actualChunks.size());
                for (var j = 0; j < expectedChunks.size(); j++) {
                    assertArrayEquals(expectedChunks.get(j).getVerticesCoordinatesData(),
                            actualChunks.get(j).getVerticesCoordinatesData());
                    assertArrayEquals(expectedChunks.get(j).getIndicesData(), actualChunks.get(j).getIndicesData());
                    assertArrayEquals(expectedChunks.get(j).getNormalsData(), actualChunks.get(j).getNormalsData());
                }
            }
        }
    }

    /**
     * An animated reading keeps the skin of a controller, the skeletons of its instance and the SIDs of the nodes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAnimatedSkin_keepsSkinSkeletonsAndSids() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true, 1);
        final var xml = skinDocument(skin(SKIN_V), "<node id=\"r\" sid=\"a\"/><node><instance_controller "
                + "url=\"#c\"><skeleton> #r </skeleton></instance_controller></node><node id=\"b\"/>");
        try (var ignored = reader.read(stream(xml))) {
            final var model = reader.getModel();
            final var skin = model.getControllers().get("c").skin();
            assertEquals(List.of("a", "b"), skin.joints());
            assertEquals(1, skin.influences().influencesPerVertex());
            assertNull(model.getControllers().get("c").morph());
            assertEquals("a", model.getNodes().get("r").sid());
            final var roots = model.getVisualScenes().get("vs");
            assertEquals(List.of("r"), roots.get(1).instances().get(0).skeletons());
        }

        final var influences = reader.getModel().getControllers().get("c").skin().influences();
        assertNull(influences.joints().getPath());
        assertNull(influences.weights().getPath());
    }

    /**
     * An animated reading keeps the morph of a controller and where its weights are.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAnimatedMorph_keepsMorphAndWeightSource() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var xml = morphDocument(morph("", MORPH_SOURCES));
        try (var ignored = reader.read(stream(xml))) {
            final var model = reader.getModel();
            assertEquals(List.of("h"), model.getControllers().get("c").morph().targets());
            assertEquals("c", model.getMorphWeightSources().get("mw").controller());
            assertEquals("c", model.getMorphWeightSources().get("mw-array").controller());
        }
    }

    /**
     * The positions of a geometry without primitives are kept in an animated reading, and deleted when unused.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAnimatedGeometryWithoutPrimitives_keepsItsPositions() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var xml = morphDocument(morph("", MORPH_SOURCES));
        try (var ignored = reader.read(stream(xml))) {
            final var geometry = reader.getModel().getGeometries().get("h");
            assertTrue(geometry.meshes().isEmpty());
            assertEquals(SQUARE_VERTICES, geometry.stagedPositions().count());
        }

        assertNull(reader.getModel().getGeometries().get("h").stagedPositions().staging().getPath());
    }

    /**
     * A mesh that uses the positions of its {@code vertices} element holds them, without a second copy.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAnimatedMeshUsesVertices_doesNotCopyPositions() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        try (var ignored = reader.read(stream(squareDocument(triangles("0 1 2"))))) {
            final var geometry = reader.getModel().getGeometries().get("g");
            assertSame(geometry.meshes().get(0), geometry.positions());
        }
    }

    /**
     * A static reading does not keep positions apart.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenStaticGeometryWithoutPrimitives_doesNotKeepPositions() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);
        try (var ignored = reader.read(stream(meshDocument(SQUARE)))) {
            final var geometry = reader.getModel().getGeometries().get("g");
            assertNull(geometry.positions());
            assertNull(geometry.stagedPositions());
        }
    }

    /**
     * A geometry without {@code vertices} or whose positions source is missing has no positions.
     *
     * @param mesh content of the mesh.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"",
            "<vertices id=\"v\"><input semantic=\"POSITION\" source=\"#nothing\"/></vertices>",
            "<vertices id=\"v\"><input semantic=\"NORMAL\" source=\"#nothing\"/></vertices>"})
    void read_whenAnimatedGeometryWithoutPositions_hasNone(final String mesh) throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        try (var ignored = reader.read(stream(meshDocument(mesh)))) {
            assertNull(reader.getModel().getGeometries().get("g").positions());
        }
    }

    /**
     * A static reading ignores a wrong controller, which an animated reading rejects naming it.
     *
     * @param controller controller.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @MethodSource("wrongControllers")
    void read_whenWrongController_failsOnlyWhenAnimated(final String controller) throws Exception {
        final var xml = controllerDocument(controller);
        try (var scene = readScene(xml)) {
            assertNotNull(scene);
        }
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var exception = assertThrows(GeometryDataException.class, () -> reader.read(stream(xml)));
        assertTrue(exception.getMessage().startsWith("The controller c: "), exception.getMessage());
    }

    /**
     * A skin with the maximum number of joints cannot use the bind shape.
     *
     * @param count value of {@code vcount}.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1", "0"})
    void read_whenBindShapeIsOneJointTooMany_throwsGeometryDataException(final String count) {
        final var names = "a ".repeat(SceneSkin.MAX_JOINTS);
        final var v = "1".equals(count) ? "-1 0" : "";
        final var xml = controllerDocument(skinController(SKIN_WEIGHTS + nameSource("j", names, SceneSkin.MAX_JOINTS)
                + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, count, v)));
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var exception = assertThrows(GeometryDataException.class, () -> reader.read(stream(xml)));
        assertTrue(exception.getMessage().contains("joints"), exception.getMessage());
    }

    /**
     * The files of a controller are deleted when the document fails later.
     */
    @Test
    void read_whenFailureAfterController_deletesItsFiles() {
        final var xml = document("<library_controllers>" + skinController(skin(SKIN_V))
                + "</library_controllers><asset><unit meter=\"x\"/></asset>");
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        assertThrows(GeometryDataException.class, () -> reader.read(stream(xml)));
        assertNull(reader.getModel().getControllers().get("c").skin().influences().joints().getPath());
    }

    /**
     * A repeated identifier of a controller keeps the last one, and controllers without identifier are not kept.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenRepeatedController_keepsTheLast() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var xml = controllerDocument(skinController(skin(SKIN_V))
                + "<controller id=\"c\"><skin source=\"#g\"/></controller><controller><skin source=\"#g\">"
                + "</skin></controller>");
        try (var ignored = reader.read(stream(xml))) {
            assertNull(reader.getModel().getControllers().get("c").skin());
            assertEquals(1, reader.getModel().getControllers().size());
        }
    }

    /**
     * At least one influence is needed for each vertex.
     */
    @Test
    void constructor_whenNoInfluences_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new COLLADASceneReader(BUFFERED_INTS, true, 0));
    }

    /**
     * The instances of a skin of a morph have the deformation, whose chunks have joints, weights and targets, and all
     * the temporary files are deleted with the scene. A target that is used twice is a target twice.
     *
     * @param method method of the morph.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"NORMALIZED", "RELATIVE"})
    void read_whenSkinOfMorph_stagesDeformationAndDeletesItsFiles(final String method) throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true, 1);
        final var xml = deformedDocument(method, "h h", SKIN_V);
        final var scene = reader.read(stream(xml));
        final var instance = scene.getInstances().getFirst();
        final var deformation = instance.deformation();
        final var positions = deformation.targets().getFirst().positions().staging();
        final var influences = deformation.influences();
        try (scene) {
            assertNotNull(influences.joints().getPath());
            assertNotNull(positions.getPath());
            assertEquals(2, deformation.targets().size());
            assertEquals("H", deformation.targets().get(1).name());
            assertEquals(MORPH_WEIGHT, deformation.targets().get(1).defaultWeight(), ABSOLUTE_ERROR);
            assertEquals("RELATIVE".equals(method), deformation.targets().getFirst().relative());

            final var chunk = deformedChunkOf(instance);
            assertSame(scene.getScene().getSkins().getFirst(), chunk.getSkin());
            assertEquals(chunk.getVerticesCoordinatesData().length / COORDS, chunk.getJointIndicesData().length);
            assertEquals(2, chunk.getMorphTargets().size());
        }
        assertNull(influences.joints().getPath());
        assertNull(influences.weights().getPath());
        assertNull(positions.getPath());
    }

    /**
     * Instances of the same controllers share the files and the targets, and their geometry is not deleted when it is
     * also a target.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenTargetIsAlsoPlaced_sharesFilesAndDeletesThemOnce() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var xml = morphDocument(morph("", MORPH_SOURCES.replace(">h<", ">g<")))
                .replace("</node>", "</node><node><instance_controller url=\"#c\"/></node>"
                        + "<node><instance_geometry url=\"#g\"/></node>");
        final var scene = reader.read(stream(xml));
        final var instances = scene.getInstances();
        final var positions = instances.getFirst().deformation().targets().getFirst().positions().staging();
        try (scene) {
            assertEquals(TARGET_INSTANCES, instances.size());
            assertSame(instances.get(0).deformation().targets(), instances.get(1).deformation().targets());
            assertNull(instances.get(2).deformation());
            assertNotNull(positions.getPath());
        }
        assertNull(positions.getPath());
    }

    /**
     * The files of skins that are not instanced and of geometries that are neither placed nor targets are deleted
     * after reading.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenControllerIsNotInstanced_deletesItsFiles() throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        final var xml = skinDocument(skin(SKIN_V), "<node/>");

        try (var scene = reader.read(stream(xml))) {
            assertTrue(scene.getInstances().isEmpty());
            final var influences = reader.getModel().getControllers().get("c").skin().influences();
            assertNull(influences.joints().getPath());
            assertNull(influences.weights().getPath());
        }
    }

    /**
     * A failure while the hierarchy is built or staged leaves no temporary file.
     */
    @Test
    void read_whenDeformationFails_deletesAllFiles() {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, true);
        // the second node instances a skin whose joint is missing, after a node whose morph is right
        final var xml = deformedDocument("NORMALIZED", "h", SKIN_V).replace("sid=\"b\"", "sid=\"x\"");

        assertThrows(GeometryDataException.class, () -> reader.read(stream(xml)));

        final var model = reader.getModel();
        final var influences = model.getControllers().get("c").skin().influences();
        assertNull(influences.joints().getPath());
        assertNull(influences.weights().getPath());
        assertNull(model.getGeometries().get("h").stagedPositions().staging().getPath());
        assertNull(model.getGeometries().get("g").stagedPositions().staging().getPath());
    }

    /**
     * Gets controllers that cannot be read.
     *
     * @return content of the library of controllers.
     */
    private static Stream<String> wrongControllers() {
        final var sources = SKIN_NAMES + SKIN_WEIGHTS;
        final var matrices = "<joints><input semantic=\"JOINT\" source=\"#j\"/>"
                + "<input semantic=\"INV_BIND_MATRIX\" source=\"#m\"/></joints>";
        final var weights = vertexWeights(1, SKIN_INPUTS, "1", "0 0");
        final var identity = "1 0 0 0 0 1 0 0 0 0 1 0 0 0 0 1 ";
        final var two = (identity + identity).trim();
        final var open = "<vertex_weights count=\"1\">" + SKIN_INPUTS;
        final var close = "</vertex_weights>";
        return Stream.concat(Stream.of(
                sources + SKIN_JOINTS,
                sources + weights,
                sources + SKIN_JOINTS + vertexWeights(1, input("WEIGHT", "w", 0), "1", "0"),
                sources + SKIN_JOINTS + vertexWeights(1, input("JOINT", "j", 0), "1", "0"),
                SKIN_NAMES + SKIN_JOINTS + weights,
                sources + SKIN_JOINTS + vertexWeights(1, input("JOINT", "j", 0) + input("WEIGHT", "j", 1), "1",
                        "0 0"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "2 0"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "-2 0"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "0 2"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "0 -1"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "0 0.5"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "2", "0 0"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "0 0 1"),
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "1", "0 0 1 1"),
                sources + SKIN_JOINTS + vertexWeights(2, SKIN_INPUTS, "1", "0 0"),
                sources + SKIN_JOINTS + vertexWeights(2, SKIN_INPUTS, "1 1", "0 0"),
                sources + SKIN_JOINTS + open + "<vcount>1</vcount>" + close,
                sources + SKIN_JOINTS + open + "<v>0 0</v><vcount>1</vcount>" + close,
                sources + SKIN_JOINTS + open + "<vcount>1</vcount><vcount>1</vcount>" + close,
                sources + SKIN_JOINTS + open + "<vcount>0</vcount><v/><v/>" + close,
                sources + SKIN_JOINTS + weights + weights,
                sources + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "65537", "0 0"),
                SKIN_WEIGHTS + nameSource("j", "", 0) + SKIN_JOINTS + vertexWeights(1, SKIN_INPUTS, "0", ""),
                SKIN_WEIGHTS + nameSource("j", "a", SceneSkin.MAX_JOINTS + 1) + SKIN_JOINTS + weights,
                sources + "<joints/>" + weights,
                sources + "<joints><input semantic=\"JOINT\" source=\"#nothing\"/></joints>" + weights,
                sources + source("m", identity.trim(), 1, MATRIX_VALUES, 0, "M") + matrices + weights,
                sources + source("m", two, 2, HALF_MATRIX, 0, "M") + matrices + weights,
                sources + source("m", two.replaceFirst("1", "1e39"), 2, MATRIX_VALUES, 0, "M") + matrices + weights,
                sources + source("m", identity.trim(), SceneSkin.MAX_JOINTS + 1, MATRIX_VALUES, 0, "M")
                        + matrices + weights,
                sources + nameSource("k", "a z", 2) + source("m", two, 2, MATRIX_VALUES, 0, "M")
                        + matrices.replace("#j", "#k") + weights
        ).map(COLLADASceneReaderTest::skinController), Stream.of(
                morph(" method=\"OTHER\"", MORPH_SOURCES),
                morph("", MORPH_SOURCES.replace("semantic=\"MORPH_TARGET\"", "semantic=\"OTHER\"")),
                morph("", MORPH_SOURCES.replace("semantic=\"MORPH_WEIGHT\"", "semantic=\"OTHER\"")),
                morph("", MORPH_SOURCES.replace(">0.5<", ">0.5 1<").replace("count=\"1\" stride=\"1\"",
                        "count=\"2\" stride=\"1\"")),
                morph("", MORPH_SOURCES.replace(">0.5<", ">1e39<")),
                morph("", MORPH_SOURCES.replace("source=\"#t\"", "source=\"#mw\""))));
    }

    /**
     * Creates a skin controller with identifier c.
     *
     * @param content content of the skin.
     * @return XML.
     */
    private static String skinController(final String content) {
        return "<controller id=\"c\"><skin source=\"#g\">" + content + "</skin></controller>";
    }

    /**
     * Creates the content of a skin with two joints.
     *
     * @param vertexWeights element of the weights.
     * @return XML.
     */
    private static String skin(final String vertexWeights) {
        return SKIN_NAMES + SKIN_WEIGHTS + SKIN_JOINTS + vertexWeights;
    }

    /**
     * Creates a morph controller with identifier c.
     *
     * @param attributes other attributes of the morph.
     * @param content    content of the morph.
     * @return XML.
     */
    private static String morph(final String attributes, final String content) {
        return "<controller id=\"c\"><morph source=\"#g\"" + attributes + ">" + content + "</morph></controller>";
    }

    /**
     * Creates a source of names.
     *
     * @param id     identifier.
     * @param values names.
     * @param count  count of the accessor.
     * @return XML.
     */
    private static String nameSource(final String id, final String values, final int count) {
        return "<source id=\"" + id + "\"><Name_array>" + values + "</Name_array><technique_common><accessor count=\""
                + count + "\"/></technique_common></source>";
    }

    /**
     * Creates an input with offset.
     *
     * @param semantic semantic.
     * @param source   identifier of the source.
     * @param offset   offset.
     * @return XML.
     */
    private static String input(final String semantic, final String source, final int offset) {
        return "<input semantic=\"" + semantic + "\" source=\"#" + source + "\" offset=\"" + offset + "\"/>";
    }

    /**
     * Creates a {@code vertex_weights} element.
     *
     * @param count  count.
     * @param inputs inputs.
     * @param vcount values of {@code vcount}.
     * @param v      values of {@code v}.
     * @return XML.
     */
    private static String vertexWeights(final int count, final String inputs, final String vcount, final String v) {
        return "<vertex_weights count=\"" + count + "\">" + inputs + "<vcount>" + vcount + "</vcount><v>" + v
                + "</v></vertex_weights>";
    }

    /**
     * Creates a document with the geometry g and a library of controllers.
     *
     * @param controllers controllers.
     * @return document.
     */
    private static String controllerDocument(final String controllers) {
        return document(geometry("g", "Square", SQUARE + triangles("0 1 2")) + "<library_controllers>" + controllers
                + "</library_controllers>");
    }

    /**
     * Creates a document with a skin of g, whose controller is c, and a scene.
     *
     * @param content content of the skin.
     * @param nodes   nodes of the scene.
     * @return document.
     */
    private static String skinDocument(final String content, final String nodes) {
        return document(geometry("g", "Square", SQUARE + triangles("0 1 2")) + "<library_controllers>"
                + skinController(content) + "</library_controllers>" + scene(nodes));
    }

    /**
     * Creates a document with a morph of g whose target is h, a geometry without primitives.
     *
     * @param controller controller.
     * @return document.
     */
    private static String morphDocument(final String controller) {
        return document("<library_geometries><geometry id=\"g\"><mesh>" + SQUARE + triangles("0 1 2")
                + "</mesh></geometry><geometry id=\"h\"><mesh>" + SQUARE + "</mesh></geometry></library_geometries>"
                + "<library_controllers>" + controller + "</library_controllers>"
                + scene("<node><instance_controller url=\"#c\"/></node>"));
    }

    /**
     * Builds the first chunk of a deformed instance, without its transform.
     *
     * @param instance instance.
     * @param <K>      type of the keys of the groups.
     * @return chunk.
     * @throws Exception if it cannot be built.
     */
    private static <K> DataChunk deformedChunkOf(final StagedScene.Instance<K> instance) throws Exception {
        return new IndexedChunkBuilder<>(instance.mesh(), instance.materials(), MAX_VERTICES, instance.deformation(),
                AnimatableReader.UNLIMITED_JOINTS).next();
    }

    /**
     * Creates a document whose controller c is a skin of a morph of g, instanced once, with the joints a and b.
     *
     * @param method        method of the morph.
     * @param targets       identifiers of the targets, geometries without primitives.
     * @param vertexWeights element of the weights.
     * @return document.
     */
    private static String deformedDocument(final String method, final String targets, final String vertexWeights) {
        final var count = targets.split(" ").length;
        final var sources = MORPH_SOURCES.replace(">h<", ">" + targets + "<")
                .replace(">0.5<", ">" + (MORPH_WEIGHT + " ").repeat(count) + "<")
                .replace("count=\"1\"", "count=\"" + count + "\"");
        return document("<library_geometries><geometry id=\"g\"><mesh>" + SQUARE + triangles("0 1 2")
                + "</mesh></geometry><geometry id=\"h\" name=\"H\"><mesh>" + SQUARE + "</mesh></geometry>"
                + "</library_geometries><library_controllers><controller id=\"c\"><skin source=\"#m\">"
                + skin(vertexWeights) + "</skin></controller><controller id=\"m\"><morph source=\"#g\" method=\""
                + method + "\">" + sources + "</morph></controller></library_controllers>"
                + scene("<node sid=\"a\"/><node sid=\"b\"/><node><instance_controller url=\"#c\"/></node>"));
    }

    /**
     * Gets the transformations to test.
     *
     * @return transformation and the expected coordinates of the triangle (0, 0, 0), (1, 0, 0), (1, 1, 0).
     */
    private static Stream<Arguments> transforms() {
        return Stream.of(
                Arguments.of("<translate>1 2 3</translate>", new float[]{1, 2, 3, 2, 2, 3, 2, 3, 3}),
                Arguments.of("<scale>2 3 4</scale>", new float[]{0, 0, 0, 2, 0, 0, 2, 3, 0}),
                Arguments.of("<rotate>0 0 1 90</rotate>", new float[]{0, 0, 0, 0, 1, 0, -1, 1, 0}),
                Arguments.of("<rotate>0 0 0 90</rotate>", new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}),
                Arguments.of("<matrix>1 0 0 5 0 1 0 6 0 0 1 7 0 0 0 1</matrix>",
                        new float[]{5, 6, 7, 6, 6, 7, 6, 7, 7}),
                Arguments.of("<translate>1 0 0</translate><scale>2 2 2</scale>",
                        new float[]{1, 0, 0, 3, 0, 0, 3, 2, 0}),
                Arguments.of("<scale>2 2 2</scale><translate>1 0 0</translate>",
                        new float[]{2, 0, 0, 4, 0, 0, 4, 2, 0}),
                Arguments.of("<skew>" + SKEW_ANGLE + " 0 1 0 1 0 0</skew>", new float[]{0, 0, 0, 1, 0, 0, 2, 1, 0}),
                Arguments.of("<skew>" + SKEW_ANGLE + " 0 0 0 1 0 0</skew>", new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}),
                Arguments.of("<lookat>0 0 " + EYE_DISTANCE + " 0 0 0 0 1 0</lookat>",
                        new float[]{0, 0, EYE_DISTANCE, 1, 0, EYE_DISTANCE, 1, 1, EYE_DISTANCE}),
                Arguments.of("<lookat>" + EYE_DISTANCE + " 0 0 0 0 0 0 1 0</lookat>",
                        new float[]{EYE_DISTANCE, 0, 0, EYE_DISTANCE, 0, -1, EYE_DISTANCE, 1, -1}),
                Arguments.of("<lookat>0 0 1 0 0 1 0 1 0</lookat>", new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}),
                Arguments.of("<lookat>0 0 1 0 0 0 0 0 1</lookat>", new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}));
    }

    /**
     * Gets the modes of {@code opaque}.
     *
     * @return attribute and expected percentage of transparency of a transparent color of (0.5, 0.5, 0.5, 0.25).
     */
    private static Stream<Arguments> opaqueModes() {
        return Stream.of(
                Arguments.of("", QUARTER_OPACITY_PERCENT),
                Arguments.of(" opaque=\"A_ONE\"", QUARTER_OPACITY_PERCENT),
                Arguments.of(" opaque=\"RGB_ZERO\"", HALF_OPACITY_PERCENT));
    }

    /**
     * Gets documents that cannot be read.
     *
     * @return documents.
     */
    private static Stream<String> invalidDocuments() {
        return Stream.of(
                "<html/>",
                "<!DOCTYPE COLLADA [<!ENTITY x \"y\">]><COLLADA/>",
                "<COLLADA><library_effects></COLLADA>",
                document("<asset><unit meter=\"abc\"/></asset>"),
                document("<asset><unit meter=\"NaN\"/></asset>"),
                document("<library_effects><effect id=\"e\"><profile_COMMON><technique><phong><diffuse><color>1 0"
                        + "</color></diffuse></phong></technique></profile_COMMON></effect></library_effects>"),
                document("<library_effects><effect id=\"e\"><profile_COMMON><technique><phong><diffuse><float>1 2"
                        + "</float></diffuse></phong></technique></profile_COMMON></effect></library_effects>"),
                document(scene("<node><matrix>1 2 3</matrix></node>")),
                document(scene("<node><instance_geometry/></node>")),
                document("<library_geometries><geometry id=\"g\"><mesh><source id=\"s\"><float_array>1 x"
                        + "</float_array></source></mesh></geometry></library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh><source id=\"s\"><technique_common>"
                        + "<accessor count=\"-1\"/></technique_common></source></mesh></geometry>"
                        + "</library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh><source id=\"s\"><technique_common>"
                        + "<accessor count=\"1\" stride=\"0\"/></technique_common></source></mesh></geometry>"
                        + "</library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh><source id=\"s\"><technique_common>"
                        + "<accessor count=\"1\" stride=\"x\"/></technique_common></source></mesh></geometry>"
                        + "</library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh><vertices id=\"v\">"
                        + "<input semantic=\"POSITION\"/>"
                        + "</vertices></mesh></geometry></library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh><vertices id=\"v\"><input source=\"#s\"/>"
                        + "</vertices></mesh></geometry></library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh>" + SQUARE
                        + "<triangles><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"256\"/><p>0 1 2</p>"
                        + "</triangles></mesh></geometry></library_geometries>"),
                document("<library_geometries><geometry id=\"g\"><mesh>" + SQUARE
                        + "<triangles><input semantic=\"POSITION\" source=\"#pos\"/><p>0 1 2</p></triangles>"
                        + "</mesh></geometry></library_geometries>"));
    }

    /**
     * Gets documents with references to elements that do not exist.
     *
     * @return content of the documents.
     */
    private static Stream<String> missingReferences() {
        final var geometry = geometry("g", "G", SQUARE + triangles("0 1 2"));
        return Stream.of(
                scene("<node id=\"n\"><instance_geometry url=\"#missing\"/></node>"),
                scene("<node id=\"n\"><instance_node url=\"#missing\"/></node>"),
                scene("<node id=\"n\"><instance_controller url=\"#missing\"/></node>"),
                "<scene><instance_visual_scene url=\"#missing\"/></scene>",
                geometry + scene("<node id=\"n\"><instance_geometry url=\"g\"/></node>"),
                geometry.replace("#vtx", "#nothing") + scene("<node id=\"n\"><instance_geometry url=\"#g\"/></node>"),
                geometry.replace("source=\"#pos\"", "source=\"#nothing\"")
                        + scene("<node id=\"n\"><instance_geometry url=\"#g\"/></node>"),
                geometry.replace("<vertices id=\"vtx\"><input semantic=\"POSITION\" source=\"#pos\"/>",
                        "<vertices id=\"vtx\"><input semantic=\"NORMAL\" source=\"#pos\"/>")
                        + scene("<node id=\"n\"><instance_geometry url=\"#g\"/></node>"),
                geometry.replace("<input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>", "")
                        + scene("<node id=\"n\"><instance_geometry url=\"#g\"/></node>"),
                geometry.replace("count=\"4\" stride=\"3\"", "count=\"4\" stride=\"4\"")
                        + scene("<node id=\"n\"><instance_geometry url=\"#g\"/></node>"));
    }

    /**
     * Gets primitives with invalid indices.
     *
     * @return primitives.
     */
    private static Stream<String> invalidPrimitives() {
        return Stream.of(
                triangles("0 1 9"),
                triangles("0 1 -1"),
                triangles("0 1 2.5"),
                triangles("0 1 99999999999"),
                triangles("0 1 2 3"),
                "<lines count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/><p>0 1 2</p></lines>",
                "<polylist count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/><p>0 1 2</p>"
                        + "</polylist>",
                polylist("3", "0 1"),
                polylist("3", "0 1 2 3"),
                polylist("3 3", "0 1 2"),
                "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/>"
                        + "<input semantic=\"NORMAL\" source=\"#pos\" offset=\"1\"/><p>0 0 1</p></triangles>");
    }

    /**
     * Creates a document.
     *
     * @param body content of the {@code COLLADA} element.
     * @return document.
     */
    private static String document(final String body) {
        return "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n"
                + "<COLLADA xmlns=\"http://www.collada.org/2005/11/COLLADASchema\" version=\"1.4.1\">"
                + body + "</COLLADA>";
    }

    /**
     * Creates the library of geometries with one geometry.
     *
     * @param id      identifier.
     * @param name    name.
     * @param content content of the mesh.
     * @return XML.
     */
    private static String geometry(final String id, final String name, final String content) {
        return "<library_geometries><geometry id=\"" + id + "\" name=\"" + name + "\"><mesh>" + content
                + "</mesh></geometry></library_geometries>";
    }

    /**
     * Creates a visual scene and the scene that uses it.
     *
     * @param nodes nodes of the visual scene.
     * @return XML.
     */
    private static String scene(final String nodes) {
        return "<library_visual_scenes><visual_scene id=\"vs\">" + nodes + "</visual_scene></library_visual_scenes>"
                + "<scene><instance_visual_scene url=\"#vs\"/></scene>";
    }

    /**
     * Creates a source with a float array and its accessor.
     *
     * @param id         identifier.
     * @param values     values of the array.
     * @param count      count of the accessor.
     * @param stride     stride of the accessor.
     * @param offset     offset of the accessor.
     * @param components names of the parameters of the accessor, separated by spaces.
     * @return XML.
     */
    private static String source(final String id, final String values, final int count, final int stride,
                                 final int offset, final String components) {
        final var params = new StringBuilder();
        for (final var component : components.split(" ")) {
            params.append("<param name=\"").append(component).append("\" type=\"float\"/>");
        }
        return "<source id=\"" + id + "\"><float_array id=\"" + id + "-array\" count=\"" + values.split(" ").length
                + "\">" + values + "</float_array><technique_common><accessor source=\"#" + id + "-array\" count=\""
                + count + "\" stride=\"" + stride + "\" offset=\"" + offset + "\">" + params
                + "</accessor></technique_common></source>";
    }

    /**
     * Creates a {@code triangles} element with only the position.
     *
     * @param indices indices.
     * @return XML.
     */
    private static String triangles(final String indices) {
        return "<triangles count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/><p>" + indices
                + "</p></triangles>";
    }

    /**
     * Creates a {@code polylist} element with only the position.
     *
     * @param counts  values of {@code vcount}.
     * @param indices indices.
     * @return XML.
     */
    private static String polylist(final String counts, final String indices) {
        return "<polylist count=\"1\"><input semantic=\"VERTEX\" source=\"#vtx\" offset=\"0\"/><vcount>" + counts
                + "</vcount><p>" + indices + "</p></polylist>";
    }

    /**
     * Creates a document with a square mesh, a node that instances it and the given primitives.
     *
     * @param primitives primitives of the mesh.
     * @return document.
     */
    private static String squareDocument(final String primitives) {
        return meshDocument(SQUARE + primitives);
    }

    /**
     * Creates a document with a mesh and a node named N that instances it.
     *
     * @param mesh content of the mesh.
     * @return document.
     */
    private static String meshDocument(final String mesh) {
        return document(geometry("g", "Square", mesh)
                + scene("<node id=\"n\" name=\"N\"><instance_geometry url=\"#g\"/></node>"));
    }

    /**
     * Creates a stream with a document.
     *
     * @param xml document.
     * @return stream.
     */
    private static ByteArrayInputStream stream(final String xml) {
        return new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Reads a document into a scene.
     *
     * @param xml document.
     * @return scene, which the caller closes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    private static StagedScene readScene(final String xml) throws IOException, GeometryDataException {
        return new COLLADASceneReader(BUFFERED_INTS).read(stream(xml));
    }

    /**
     * Reads a document and counts the indices and vertices of its chunks.
     *
     * @param xml document.
     * @return indices, coordinates and texture materials.
     * @throws Exception if reading fails.
     */
    private static int[] indicesAndVertices(final String xml) throws Exception {
        final var reader = new COLLADASceneReader(BUFFERED_INTS);
        try (var in = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)); var scene = reader.read(in)) {
            var indices = 0;
            var coordinates = 0;
            for (final var chunk : chunksOf(scene)) {
                indices += chunk.getIndicesData().length;
                coordinates += chunk.getVerticesCoordinatesData().length;
            }
            return new int[]{indices, coordinates, scene.getTextureMaterials().size()};
        }
    }

    /**
     * Reads a document with the given content.
     *
     * @param body             content of the document.
     * @param animationEnabled true for an animated reading.
     * @return reader and scene, which the caller closes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    private static Reading read(final String body, final boolean animationEnabled)
            throws IOException, GeometryDataException {
        final var reader = new COLLADASceneReader(BUFFERED_INTS, animationEnabled);
        return new Reading(reader, reader.read(stream(document(body))));
    }

    /**
     * Reads a node with identifier n and the given content.
     *
     * @param content          content of the node.
     * @param animationEnabled true for an animated reading.
     * @return node of the model.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    private static COLLADAModel.Node readNode(final String content, final boolean animationEnabled)
            throws IOException, GeometryDataException {
        try (var reading = read(scene("<node id=\"n\">" + content + "</node>"), animationEnabled)) {
            return reading.reader().getModel().getNodes().get("n");
        }
    }

    /**
     * Reads a document and builds all its chunks.
     *
     * @param xml document.
     * @return chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be read.
     */
    private static List<DataChunk> chunksOf(final String xml) throws IOException, GeometryDataException {
        try (var scene = readScene(xml)) {
            return chunksOf(scene);
        }
    }

    /**
     * Builds all the chunks of a scene, with the transform of each instance applied.
     *
     * @param scene scene.
     * @return chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data cannot be read.
     */
    private static List<DataChunk> chunksOf(final StagedScene scene) throws IOException, GeometryDataException {
        final var result = new ArrayList<DataChunk>();
        for (final var instance : scene.getInstances()) {
            chunksOf(instance, result);
        }
        return result;
    }

    /**
     * Builds the chunks of an instance.
     *
     * @param instance instance.
     * @param result   list where chunks are added.
     * @param <K>      type of the keys of the mesh.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data cannot be read.
     */
    private static <K> void chunksOf(final StagedScene.Instance<K> instance, final List<DataChunk> result)
            throws IOException, GeometryDataException {
        final var builder = new IndexedChunkBuilder<>(instance.mesh(), instance.materials(), MAX_VERTICES);
        while (builder.hasNext()) {
            final var chunk = builder.next();
            if (instance.name() != null) {
                chunk.setName(instance.name());
            }
            if (instance.transform() != null) {
                final var transform = GLTFScene.transformOf(instance.transform());
                if (transform != null) {
                    chunk.setTransform(transform);
                    chunk.applyTransform();
                }
            }
            result.add(chunk);
        }
    }

    /**
     * Builds the chunks of the mesh of an instance, without its transform.
     *
     * @param instance instance.
     * @param <K>      type of the keys of the mesh.
     * @return chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data cannot be read.
     */
    private static <K> List<DataChunk> meshChunksOf(final StagedScene.Instance<K> instance)
            throws IOException, GeometryDataException {
        final var result = new ArrayList<DataChunk>();
        final var builder = new IndexedChunkBuilder<>(instance.mesh(), instance.materials(), MAX_VERTICES);
        while (builder.hasNext()) {
            result.add(builder.next());
        }
        return result;
    }

    /**
     * Gets the coordinates of the corners of a triangle of a chunk.
     *
     * @param chunk    chunk.
     * @param triangle index of the triangle.
     * @return 9 coordinates.
     */
    private static float[] triangleCoordinates(final DataChunk chunk, final int triangle) {
        assertNotNull(chunk.getIndicesData());
        final var result = new float[COORDS * CORNERS];
        for (var corner = 0; corner < CORNERS; corner++) {
            final var vertex = chunk.getIndicesData()[triangle * CORNERS + corner];
            System.arraycopy(chunk.getVerticesCoordinatesData(), vertex * COORDS, result, corner * COORDS, COORDS);
        }
        return result;
    }

    /**
     * A reading of a document.
     *
     * @param reader reader that read it.
     * @param scene  staged scene.
     */
    private record Reading(COLLADASceneReader reader, StagedScene scene) implements AutoCloseable {

        @Override
        public void close() {
            scene.close();
        }
    }
}
