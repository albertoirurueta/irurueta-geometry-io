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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TestFiles;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.ByteArrayInputStream;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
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
     * Distance of the eye of the look at test.
     */
    private static final float EYE_DISTANCE = 5.0f;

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
                        new float[]{0, 0, -EYE_DISTANCE, 1, 0, -EYE_DISTANCE, 1, 1, -EYE_DISTANCE}),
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
}
