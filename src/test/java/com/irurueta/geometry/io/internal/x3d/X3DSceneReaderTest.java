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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.IndexedChunkBuilder;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedScene;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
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
 * Tests for {@link X3DSceneReader}.
 */
class X3DSceneReaderTest {

    /**
     * Tolerance used to compare floats.
     */
    private static final float ERROR = 1e-5f;

    /**
     * Shift that gives the maximum number of corners of a polygon of the reader.
     */
    private static final int MAX_CORNERS_SHIFT = 20;

    /**
     * Number of indices of a polygon, over the limit of the reader (2^20), a multiple of the indices of the text.
     */
    private static final int TOO_MANY_CORNERS = (1 << MAX_CORNERS_SHIFT) + 3;

    /**
     * Number of indices that the text of the polygon repeats.
     */
    private static final int CORNERS = 3;

    /**
     * Shift that gives the memory limit of the stager.
     */
    private static final int LIMIT_SHIFT = 20;

    /**
     * Value of a color component that is at its maximum.
     */
    private static final int FULL = 255;

    /**
     * Value of a color component that is at one half.
     */
    private static final int HALF_BYTE = 128;

    /**
     * Value of a color component that is at one quarter.
     */
    private static final int QUARTER_BYTE = 64;

    /**
     * Transparency of one half, as a percentage.
     */
    private static final int HALF_TRANSPARENCY = 50;

    /**
     * Transparency of one quarter, as a percentage.
     */
    private static final int QUARTER_TRANSPARENCY = 25;

    /**
     * Default diffuse component of a material, from 0 to 255.
     */
    private static final int DEFAULT_DIFFUSE_BYTE = 204;

    /**
     * Number of indices of the 2 triangles of a quad.
     */
    private static final int QUAD_INDICES = 6;

    /**
     * Number of indices of a triangle.
     */
    private static final int TRIANGLE_INDICES = 3;

    /**
     * Number of indices of the 3 triangles of a concave pentagon.
     */
    private static final int CONCAVE_INDICES = 9;

    /**
     * Number of indices of 4 segments.
     */
    private static final int SEGMENT_INDICES = 8;

    /**
     * Number of vertices of a quad, and components of a color with alpha.
     */
    private static final int QUAD_VERTICES = 4;

    /**
     * Number of vertices after two corners are joined.
     */
    private static final int MERGED_VERTICES = 5;

    /**
     * Greatest coordinate of the cubes.
     */
    private static final float CUBE_MAX = 5.0f;

    /**
     * One half.
     */
    private static final float HALF = 0.5f;

    /**
     * Offset of the texture.
     */
    private static final float OFFSET_V = 0.25f;

    /**
     * Scale of the texture along V.
     */
    private static final float SCALE_V = 3.0f;

    /**
     * Coordinate of a point that is moved.
     */
    private static final float MOVED_X = 12.0f;

    /**
     * Specular coefficient of a shininess of one half.
     */
    private static final float SPECULAR_64 = 64.0f;

    /**
     * Memory limit of the stager, in integers.
     */
    private static final long STAGER_LIMIT = 1L << LIMIT_SHIFT;

    /**
     * Maximum number of vertices of a chunk.
     */
    private static final int MAX_VERTICES = 1_000_000;

    /**
     * Number of instances of a mesh that exceed the maximum when a group of them is used many times.
     */
    private static final int USES = 1000;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS = 3;

    /**
     * Number of triangles of the cubes of the samples (two instances of 12).
     */
    private static final int CUBE_INDICES = 72;

    /**
     * Angle of a right angle in radians.
     */
    private static final String RIGHT_ANGLE = "1.5707963267948966";

    /**
     * Triangle of the scenes of tests.
     */
    private static final String TRIANGLE_COORD = "coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0 ] }";

    /**
     * Header of the text encoding of VRML.
     */
    private static final String VRML = "#VRML V2.0 utf8\n";

    /**
     * Checks that the same scene in VRML, X3D text and X3D XML gives the same chunks, with the transform applied, the
     * name of the {@code DEF}, the color and the transparency.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenSameSceneInThreeEncodings_givesTheSameChunks() throws IOException, GeometryDataException {
        final var vrml = VRML + "DEF Root Group { children [ DEF Tri Shape { appearance Appearance { "
                + "material Material { diffuseColor 1 0 0 transparency 0.5 } } geometry IndexedFaceSet { "
                + "coordIndex [ 0 1 2 -1 ] " + TRIANGLE_COORD + " } } Transform { translation 2 0 0 "
                + "children USE Tri } ] }";
        final var x3d = vrml.replace("#VRML V2.0 utf8", "#X3D V3.3 utf8\nPROFILE Interchange");
        final var xml = "<X3D><Scene><Group DEF='Root'><Shape DEF='Tri'><Appearance><Material diffuseColor='1 0 0' "
                + "transparency='0.5'/></Appearance><IndexedFaceSet coordIndex='0 1 2 -1'><Coordinate "
                + "point='0 0 0, 1 0 0, 0 1 0'/></IndexedFaceSet></Shape><Transform translation='2 0 0'>"
                + "<Shape USE='Tri'/></Transform></Group></Scene></X3D>";
        final var expected = summaries(readClassic(vrml).chunks());
        assertEquals(2, expected.size());
        assertEquals(expected, summaries(readClassic(x3d).chunks()));
        assertEquals(expected, summaries(readXml(xml).chunks()));

        final var chunks = readClassic(vrml).chunks();
        assertEquals("Tri", chunks.get(0).getName());
        assertEquals("Tri", chunks.get(1).getName());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunks.get(0).getVerticesCoordinatesData(), ERROR);
        assertArrayEquals(new float[]{2, 0, 0, 3, 0, 0, 2, 1, 0}, chunks.get(1).getVerticesCoordinatesData(), ERROR);
        final var material = chunks.get(0).getMaterial();
        assertEquals(FULL, material.getDiffuseRedColor());
        assertEquals(0, material.getDiffuseGreenColor());
        assertEquals(HALF_TRANSPARENCY, material.getTransparency());
    }

    /**
     * Checks that the indices that come before the coordinates give the same mesh as the ones that come after.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenIndicesBeforeCoordinates_givesTheSameMesh() throws IOException, GeometryDataException {
        final var coord = "coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0, 1 1 0 ] }";
        final var before = VRML + "Shape { geometry IndexedFaceSet { coordIndex [ 0 1 3 2 -1 ] " + coord + " } }";
        final var after = VRML + "Shape { geometry IndexedFaceSet { " + coord + " coordIndex [ 0 1 3 2 -1 ] } }";
        final var chunks = readClassic(before).chunks();
        assertEquals(1, chunks.size());
        assertEquals(QUAD_INDICES, chunks.get(0).getIndicesData().length);
        assertEquals(summaries(chunks), summaries(readClassic(after).chunks()));
    }

    /**
     * Checks the committed samples: two instances of a cube of 6 quads in each encoding.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenCubeSamples_givesTwoInstancesOf12Triangles() throws IOException, GeometryDataException {
        final var wrl = readClassic(X3DEvents.read("x3d/authored-cube.wrl")).chunks();
        final var x3d = readXml(X3DEvents.read("x3d/authored-cube.x3d")).chunks();
        assertEquals(summaries(wrl), summaries(x3d));
        assertEquals(2, wrl.size());
        assertEquals(CUBE_INDICES, wrl.get(0).getIndicesData().length + wrl.get(1).getIndicesData().length);
        assertEquals(-1.0f, Math.min(wrl.get(0).getMinX(), wrl.get(1).getMinX()), ERROR);
        assertEquals(CUBE_MAX, Math.max(wrl.get(0).getMaxX(), wrl.get(1).getMaxX()), ERROR);
        assertEquals(COORDS, wrl.get(0).getColorComponents());
        assertEquals("CubeShape", wrl.get(1).getName());
    }

    /**
     * Checks that nodes that the reader does not know, with children, are skipped inside the containers of the XML
     * samples and that the result does not change.
     *
     * @param name name of the sample.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @ParameterizedTest
    @ValueSource(strings = {"x3d/authored-cube.x3d", "x3d/assimp-IndexedLineSet.x3d"})
    void read_whenUnknownNodesAreInContainers_givesTheSameResult(final String name)
            throws IOException, GeometryDataException {
        final var original = X3DEvents.read(name);
        final var modified = original.replaceAll(
                "<(Scene|Shape|Transform|Appearance|IndexedFaceSet|IndexedLineSet)(\\s[^<>]*[^/<>])?>",
                "$0<Unknown a=\"1\"><Deep/></Unknown>");
        assertTrue(modified.length() > original.length());
        assertEquals(summaries(readXml(original).chunks()), summaries(readXml(modified).chunks()));
    }

    /**
     * Checks that a sample cut at any character is either read or a {@link GeometryDataException}, never another
     * exception.
     *
     * @param name name of the sample.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"x3d/authored-cube.x3d", "x3d/authored-cube.wrl", "x3d/assimp-IndexedLineSet.x3d"})
    void read_whenSampleIsCutAtAnyCharacter_readsItOrThrowsGeometryDataException(final String name) throws IOException {
        final var text = X3DEvents.read(name);
        var failures = 0;
        for (var length = 0; length < text.length(); length++) {
            try {
                if (name.endsWith(".wrl")) {
                    readClassic(text.substring(0, length));
                } else {
                    readXml(text.substring(0, length));
                }
            } catch (final GeometryDataException e) {
                failures++;
            }
        }
        assertTrue(failures > text.length() / 2);
    }

    /**
     * Checks that a polygon with more corners than the limit is a {@link GeometryDataException}.
     */
    @Test
    void read_whenPolygonHasTooManyCorners_throwsGeometryDataException() {
        final var text = VRML + "Shape { geometry IndexedFaceSet { coord Coordinate { point [ 0 0 0 1 0 0 0 1 0 ] } "
                + "coordIndex [ " + "0 1 2 ".repeat(TOO_MANY_CORNERS / CORNERS) + "] } }";

        assertThrows(GeometryDataException.class, () -> readClassic(text));
    }

    /**
     * Checks the sample with an {@code IndexedLineSet} and a DOCTYPE.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenLineSetSample_givesLines() throws IOException, GeometryDataException {
        final var chunks = readXml(X3DEvents.read("x3d/assimp-IndexedLineSet.x3d")).chunks();
        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.LINES, chunks.get(0).getPrimitiveType());
        assertEquals(SEGMENT_INDICES, chunks.get(0).getIndicesData().length);
        assertEquals(1.0f, chunks.get(0).getMaxX(), ERROR);
        assertEquals(1.0f, chunks.get(0).getMaxY(), ERROR);
    }

    /**
     * Checks that a convex quad and a concave polygon are triangulated.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenPolygons_triangulatesThem() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { geometry IndexedFaceSet { coord Coordinate { point [ 0 0 0, 4 0 0, 4 4 0, "
                + "2 1 0, 0 4 0 ] } coordIndex [ 0 1 2 3 4 -1 ] } }";
        final var chunks = readClassic(text).chunks();
        assertEquals(1, chunks.size());
        assertEquals(CONCAVE_INDICES, chunks.get(0).getIndicesData().length);
    }

    /**
     * Checks that faces with fewer than 3 corners and empty faces are dropped, and that a face without its last
     * separator is kept.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenDegenerateFaces_dropsThem() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { geometry IndexedFaceSet { " + TRIANGLE_COORD
                + " coordIndex [ 0 1 -1 -1 0 1 2 ] } }";
        final var chunks = readClassic(text).chunks();
        assertEquals(1, chunks.size());
        assertEquals(TRIANGLE_INDICES, chunks.get(0).getIndicesData().length);
    }

    /**
     * Checks that the faces are reversed when {@code ccw} is false.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenNotCounterClockwise_reversesTheFaces() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { geometry IndexedFaceSet { ccw FALSE " + TRIANGLE_COORD
                + " coordIndex [ 0 1 2 -1 ] } }";
        final var chunk = readClassic(text).chunks().get(0);
        assertArrayEquals(new float[]{0, 1, 0, 1, 0, 0, 0, 0, 0}, chunk.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Checks normals per vertex without index, per vertex with index, and per face.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenNormals_mapsThemToVerticesAndFaces() throws IOException, GeometryDataException {
        final var points = "coord Coordinate { point [ 0 0 0, 1 0 0, 1 1 0, 0 1 0 ] } ";
        final var faces = "coordIndex [ 0 1 2 -1 0 2 3 -1 ] ";
        final var normals = "normal Normal { vector [ 0 0 1, 0 1 0 ] } ";

        final var perFace = readClassic(VRML + "Shape { geometry IndexedFaceSet { normalPerVertex FALSE " + points
                + faces + normals + " } }").chunks().get(0);
        assertEquals(QUAD_INDICES, perFace.getNormalsData().length / COORDS);
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0, 0, 1, 0}, perFace.getNormalsData(),
                ERROR);

        final var perFaceIndexed = readClassic(VRML + "Shape { geometry IndexedFaceSet { normalPerVertex FALSE "
                + points + faces + normals + " normalIndex [ 1 0 ] } }").chunks().get(0);
        assertArrayEquals(new float[]{0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 0, 1, 0, 0, 1, 0, 0, 1},
                perFaceIndexed.getNormalsData(), ERROR);

        final var perVertexIndexed = readClassic(VRML + "Shape { geometry IndexedFaceSet { " + points
                + faces + normals + " normalIndex [ 0 0 1 -1 1 1 0 -1 ] } }").chunks().get(0);
        assertEquals(MERGED_VERTICES, perVertexIndexed.getNormalsData().length / COORDS);

        final var perVertex = readClassic(VRML + "Shape { geometry IndexedFaceSet { " + points + faces
                + "normal Normal { vector [ 0 0 1, 0 1 0, 1 0 0, 1 1 1 ] } } }").chunks().get(0);
        assertEquals(QUAD_VERTICES, perVertex.getNormalsData().length / COORDS);
    }

    /**
     * Checks texture coordinates with and without index.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenTextureCoordinates_mapsThem() throws IOException, GeometryDataException {
        final var points = "coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0 ] } coordIndex [ 0 1 2 -1 ] ";
        final var plain = readClassic(VRML + "Shape { geometry IndexedFaceSet { " + points
                + "texCoord TextureCoordinate { point [ 0 0, 1 0, 0 1 ] } } }").chunks().get(0);
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1}, plain.getTextureCoordinatesData(), ERROR);
        final var indexed = readClassic(VRML + "Shape { geometry IndexedFaceSet { " + points
                + "texCoord TextureCoordinate { point [ 0 0, 1 0, 0 1 ] } texCoordIndex [ 2 1 0 -1 ] } }")
                .chunks().get(0);
        assertArrayEquals(new float[]{0, 1, 1, 0, 0, 0}, indexed.getTextureCoordinatesData(), ERROR);
    }

    /**
     * Checks colors per vertex, per face with and without index, and with alpha.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenColors_mapsThem() throws IOException, GeometryDataException {
        final var points = "coord Coordinate { point [ 0 0 0, 1 0 0, 1 1 0, 0 1 0 ] } "
                + "coordIndex [ 0 1 2 -1 0 2 3 -1 ] ";
        final var perFace = readClassic(VRML + "Shape { geometry IndexedFaceSet { colorPerVertex FALSE " + points
                + "color Color { color [ 1 0 0, 0 0 1 ] } } }").chunks().get(0);
        assertEquals(COORDS, perFace.getColorComponents());
        assertArrayEquals(new short[]{255, 0, 0, 255, 0, 0, 255, 0, 0, 0, 0, 255, 0, 0, 255, 0, 0, 255},
                perFace.getColorData());
        final var perFaceIndexed = readClassic(VRML + "Shape { geometry IndexedFaceSet { colorPerVertex FALSE "
                + points + "color Color { color [ 1 0 0, 0 0 1 ] } colorIndex [ 1 0 ] } }").chunks().get(0);
        assertEquals(0, perFaceIndexed.getColorData()[0]);
        assertEquals(FULL, perFaceIndexed.getColorData()[2]);
        final var perVertex = readClassic(VRML + "Shape { geometry IndexedFaceSet { " + points
                + "color ColorRGBA { color [ 1 0 0 0.5, 0 1 0 1, 0 0 1 2, -1 0 0 0 ] } "
                + "colorIndex [ 0 1 2 -1 0 2 3 -1 ] } }")
                .chunks().get(0);
        assertEquals(QUAD_VERTICES, perVertex.getColorComponents());
        assertEquals(HALF_BYTE, perVertex.getColorData()[3]);
        assertEquals(FULL, perVertex.getColorData()[11]);
    }

    /**
     * Checks a {@code PointSet} with colors.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenPointSet_givesPoints() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { geometry PointSet { coord Coordinate { point [ 0 0 0, 1 1 1 ] } "
                + "color Color { color [ 1 0 0, 0 1 0 ] } } }";
        final var chunk = readClassic(text).chunks().get(0);
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertEquals(2 * COORDS, chunk.getVerticesCoordinatesData().length);
        assertEquals(FULL, chunk.getColorData()[0]);
    }

    /**
     * Checks a {@code PointSet} without color and an {@code IndexedLineSet} with colors per vertex and per polyline.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenLineSets_giveSegmentsWithColors() throws IOException, GeometryDataException {
        final var points = "coord Coordinate { point [ 0 0 0, 1 0 0, 1 1 0 ] } coordIndex [ 0 1 2 -1 ] ";
        final var perVertex = readClassic(VRML + "Shape { geometry IndexedLineSet { " + points
                + "color Color { color [ 1 0 0, 0 1 0, 0 0 1 ] } } }").chunks().get(0);
        assertEquals(QUAD_VERTICES, perVertex.getIndicesData().length);
        final var perVertexIndexed = readClassic(VRML + "Shape { geometry IndexedLineSet { " + points
                + "color Color { color [ 1 0 0, 0 1 0, 0 0 1 ] } colorIndex [ 2 1 0 -1 ] } }").chunks().get(0);
        assertEquals(FULL, perVertexIndexed.getColorData()[2]);
        final var perLine = readClassic(VRML + "Shape { geometry IndexedLineSet { colorPerVertex FALSE " + points
                + "color Color { color [ 1 0 0, 0 1 0 ] } colorIndex [ 1 ] } }").chunks().get(0);
        assertEquals(FULL, perLine.getColorData()[1]);
        assertEquals(0, perLine.getColorData()[0]);
    }

    /**
     * Checks {@code TriangleSet} and {@code IndexedTriangleSet}, with normals per vertex and per triangle.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenTriangleSets_giveTriangles() throws IOException, GeometryDataException {
        final var points = "coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0, 1 1 0, 5 5 5 ] } ";
        final var plain = readClassic(VRML + "Shape { geometry TriangleSet { " + points + " } }").chunks().get(0);
        assertEquals(TRIANGLE_INDICES, plain.getIndicesData().length);
        final var perTriangle = readClassic(VRML + "Shape { geometry TriangleSet { normalPerVertex FALSE "
                + "colorPerVertex FALSE ccw FALSE " + points + "normal Normal { vector [ 0 0 1 ] } "
                + "color Color { color [ 1 0 0 ] } } }")
                .chunks().get(0);
        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1}, perTriangle.getNormalsData(), ERROR);
        assertEquals(FULL, perTriangle.getColorData()[0]);
        final var indexed = readClassic(VRML + "Shape { geometry IndexedTriangleSet { index [ 0 1 2, 2 1 3 ] " + points
                + "normal Normal { vector [ 0 0 1, 0 0 1, 0 0 1, 0 0 1, 0 0 1 ] } } }").chunks().get(0);
        assertEquals(QUAD_INDICES, indexed.getIndicesData().length);
        assertEquals(QUAD_VERTICES, indexed.getNormalsData().length / COORDS);
        final var indexedPerTriangle = readClassic(VRML + "Shape { geometry IndexedTriangleSet { colorPerVertex FALSE "
                + "index [ 0 1 2, 2 1 3 ] " + points + "color Color { color [ 1 0 0, 0 1 0 ] } } }").chunks().get(0);
        assertEquals(QUAD_INDICES, indexedPerTriangle.getIndicesData().length);
        assertEquals(QUAD_INDICES, indexedPerTriangle.getColorData().length / COORDS);
    }

    /**
     * Checks that a geometry without points or without primitives gives no chunk.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenGeometryIsEmpty_givesNoChunk() throws IOException, GeometryDataException {
        for (final var geometry : List.of("IndexedFaceSet { coordIndex [ 0 1 2 -1 ] }", "IndexedFaceSet { "
                + TRIANGLE_COORD + " }", "PointSet { }", "TriangleSet { }", "IndexedTriangleSet { " + TRIANGLE_COORD
                + " }", "IndexedFaceSet { coord Coordinate { point [ 0 ] } coordIndex [ 0 -1 ] }")) {
            assertTrue(readClassic(VRML + "Shape { geometry " + geometry + " }").chunks().isEmpty(), geometry);
        }
        assertTrue(readClassic(VRML + "Shape { appearance Appearance { } }").chunks().isEmpty());
    }

    /**
     * Checks that an index that is out of range is rejected.
     */
    @Test
    void read_whenIndexIsOutOfRange_throwsGeometryDataException() {
        final var text = VRML + "Shape { geometry IndexedFaceSet { " + TRIANGLE_COORD + " coordIndex [ 0 1 5 -1 ] } }";
        assertThrows(GeometryDataException.class, () -> readClassic(text));
    }

    /**
     * Checks the composition of the fields of a transform: translation, rotation, scale and center.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenTransformFields_composesThem() throws IOException, GeometryDataException {
        final var shape = "Shape { geometry PointSet { coord Coordinate { point [ 1 0 0 ] } } }";
        assertArrayEquals(new float[]{1, 1, 0}, firstVertex(VRML + "Transform { rotation 0 0 2 " + RIGHT_ANGLE
                + " translation 1 0 0 children " + shape + " }"), ERROR);
        assertArrayEquals(new float[]{1, 0, 0}, firstVertex(VRML + "Transform { rotation 0 0 0 1 scale 2 2 2 "
                + "center 1 0 0 children " + shape + " }"), ERROR);
        assertArrayEquals(new float[]{3, 0, 0}, firstVertex(VRML + "Transform { scale 2 2 2 center -1 0 0 children "
                + shape + " }"), ERROR);
        assertArrayEquals(new float[]{0, 2, 0}, firstVertex(VRML + "Transform { scale 2 1 1 scaleOrientation 0 0 1 "
                + RIGHT_ANGLE + " children Shape { geometry PointSet { coord Coordinate { point [ 0 1 0 ] } } } }"),
                ERROR);
        assertArrayEquals(new float[]{1, 0, 0}, firstVertex(VRML + "Transform { rotation 0 0 0 1 children " + shape
                + " }"), ERROR);
    }

    /**
     * Checks that the transforms of nested nodes are composed from the outside in.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenNestedTransforms_composesThem() throws IOException, GeometryDataException {
        final var text = VRML + "Transform { translation 1 0 0 children [ Transform { scale 2 2 2 children "
                + "Shape { geometry PointSet { coord Coordinate { point [ 1 0 0 ] } } } } ] }";
        assertArrayEquals(new float[]{3, 0, 0}, firstVertex(text), ERROR);
    }

    /**
     * Checks that a {@code Switch} gives only its chosen child, wherever {@code whichChoice} is, and that a
     * {@code LOD} gives its first level.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenSwitchAndLod_givesTheChosenChild() throws IOException, GeometryDataException {
        final var a = "DEF A Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } } ";
        final var b = "DEF B Shape { geometry PointSet { coord Coordinate { point [ 1 1 1 ] } } } ";
        assertEquals("B", readClassic(VRML + "Switch { choice [ " + a + b + " ] whichChoice 1 }").chunks().get(0)
                .getName());
        assertEquals("A", readClassic(VRML + "Switch { whichChoice 0 choice [ " + a + b + " ] }").chunks().get(0)
                .getName());
        assertTrue(readClassic(VRML + "Switch { choice [ " + a + b + " ] }").chunks().isEmpty());
        assertTrue(readClassic(VRML + "Switch { choice [ " + a + " ] whichChoice 3 }").chunks().isEmpty());
        final var lod = readClassic(VRML + "LOD { level [ " + a + b + " ] }").chunks();
        assertEquals(1, lod.size());
        assertEquals("A", lod.get(0).getName());
    }

    /**
     * Checks that the nodes that are not in the mapping are skipped with everything they contain, and that the
     * {@code proxy} of a {@code Collision} is not drawn.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenUnknownNodes_skipsThem() throws IOException, GeometryDataException {
        final var shape = "Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } } ";
        final var text = VRML + "PROTO P [ ] { " + shape + "} Inline { url \"a.wrl\" } Viewpoint { position 0 0 1 } "
                + "Script { url \"x\" field SFFloat f 1 } Collision { collide FALSE proxy " + shape + " children [ "
                + shape + " Box { size 1 1 1 } ] } Group { children [ DEF X Sphere { radius 1 } USE X "
                + "USE Undefined WorldInfo { info [ \"a\" ] } ] } P { }";
        assertEquals(1, readClassic(text).chunks().size());
    }

    /**
     * Checks that the name of the chunks is the {@code DEF} of the shape or of its nearest named group.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenShapesInNamedGroups_namesTheChunks() throws IOException, GeometryDataException {
        final var shape = "Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } } ";
        final var text = VRML + "DEF Outer Group { children [ DEF Inner Transform { children " + shape
                + " } Group { children DEF Own " + shape + " } Group { children " + shape + " } ] } " + shape;
        final var chunks = readClassic(text).chunks();
        assertEquals(QUAD_VERTICES, chunks.size());
        assertEquals("Inner", chunks.get(0).getName());
        assertEquals("Own", chunks.get(1).getName());
        assertEquals("Outer", chunks.get(2).getName());
        assertNull(chunks.get(TRIANGLE_INDICES).getName());
    }

    /**
     * Checks the fields of a material.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenMaterialFields_mapsThemToTheMaterial() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { appearance Appearance { material Material { diffuseColor 0.5 0.25 1 "
                + "ambientIntensity 0.5 specularColor 1 0 0 emissiveColor 0 0.5 0 shininess 0.5 transparency 0.25 } } "
                + "geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }";
        final var material = readClassic(text).chunks().get(0).getMaterial();
        assertEquals(HALF_BYTE, material.getDiffuseRedColor());
        assertEquals(QUARTER_BYTE, material.getDiffuseGreenColor());
        assertEquals(FULL, material.getDiffuseBlueColor());
        assertEquals(QUARTER_BYTE, material.getAmbientRedColor());
        assertEquals(FULL, material.getSpecularRedColor());
        assertEquals(HALF, material.getEmissiveColorGreen(), ERROR);
        assertEquals(SPECULAR_64, material.getSpecularCoefficient(), ERROR);
        assertEquals(QUARTER_TRANSPARENCY, material.getTransparency());
    }

    /**
     * Checks that a material that has only default values gets the defaults of the specification.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenMaterialHasNoFields_usesDefaults() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { appearance Appearance { material Material { } } "
                + "geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }";
        final var material = readClassic(text).chunks().get(0).getMaterial();
        assertEquals(DEFAULT_DIFFUSE_BYTE, material.getDiffuseRedColor());
        assertEquals(0, material.getTransparency());
    }

    /**
     * Checks that a black emissive colour (the default) is not stored, so the material is not a PBR one.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenEmissiveColorIsBlack_materialIsNotPbr() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { appearance Appearance { material Material { diffuseColor 1 0 0 } } "
                + "geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }";
        final var material = readClassic(text).chunks().get(0).getMaterial();
        assertFalse(material.isPbrAvailable());
    }

    /**
     * Checks that an emissive colour that is not black is stored.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenEmissiveColorIsNotBlack_materialIsPbr() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { appearance Appearance { material Material { emissiveColor 0 0 0.5 } } "
                + "geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }";
        final var material = readClassic(text).chunks().get(0).getMaterial();
        assertTrue(material.isPbrAvailable());
        assertEquals(HALF, material.getEmissiveColorBlue(), ERROR);
    }

    /**
     * Checks the texture: the first url that is a file, the wrap modes and the texture transform, and that the
     * material is reported as having a texture by name.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenImageTexture_mapsItToTheDiffuseTexture() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { appearance Appearance { texture ImageTexture { url [ \"http://x/a.png\" "
                + "\"data:image/png;base64,AA\" \"\" \"file:///dir/tex.png\" \"other.png\" ] repeatS FALSE } "
                + "textureTransform TextureTransform { scale 2 3 translation 0.5 0.25 rotation 1 } } "
                + "geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }";
        final var result = readClassic(text);
        final var material = result.chunks().get(0).getMaterial();
        final var texture = material.getDiffuseTextureMap();
        assertEquals("/dir/tex.png", texture.getFileName());
        assertEquals(TextureWrapMode.CLAMP_TO_EDGE, texture.getWrapModeU());
        assertEquals(TextureWrapMode.REPEAT, texture.getWrapModeV());
        assertEquals(2.0f, texture.getScaleU(), ERROR);
        assertEquals(SCALE_V, texture.getScaleV(), ERROR);
        assertEquals(HALF, texture.getOffsetU(), ERROR);
        assertEquals(OFFSET_V, texture.getOffsetV(), ERROR);
        assertEquals(1, result.textures().size());

        final var plain = readClassic(VRML + "Shape { appearance Appearance { texture ImageTexture { url "
                + "\"FILE:rel.png\" repeatT FALSE } } geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }");
        assertEquals("rel.png", plain.chunks().get(0).getMaterial().getDiffuseTextureMap().getFileName());
        final var remote = readClassic(VRML + "Shape { appearance Appearance { texture ImageTexture { url "
                + "\"https://x/a.png\" } } geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }");
        assertNull(remote.chunks().get(0).getMaterial());
        assertTrue(remote.textures().isEmpty());
    }

    /**
     * Checks that a {@code DEF} coordinate is shared by two geometries and appearances and geometries are reused
     * with a {@code USE}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenNodesAreUsed_sharesThem() throws IOException, GeometryDataException {
        final var text = VRML + "Shape { appearance DEF Ap Appearance { material Material { diffuseColor 1 0 0 } } "
                + "geometry DEF Geo IndexedFaceSet { coordIndex [ 0 1 2 -1 ] coord DEF Co Coordinate { "
                + "point [ 0 0 0, 1 0 0, 0 1 0 ] } } } Shape { appearance USE Ap geometry IndexedLineSet { "
                + "coordIndex [ 0 1 -1 ] coord USE Co } } Shape { geometry USE Geo appearance Appearance { "
                + "material Material { diffuseColor 0 0 1 } } }";
        final var chunks = readClassic(text).chunks();
        assertEquals(TRIANGLE_INDICES, chunks.size());
        assertEquals(FULL, chunks.get(0).getMaterial().getDiffuseRedColor());
        assertEquals(FULL, chunks.get(1).getMaterial().getDiffuseRedColor());
        assertEquals(PrimitiveType.LINES, chunks.get(1).getPrimitiveType());
        assertEquals(FULL, chunks.get(2).getMaterial().getDiffuseBlueColor());
        assertArrayEquals(chunks.get(0).getVerticesCoordinatesData(), chunks.get(2).getVerticesCoordinatesData(),
                ERROR);
    }

    /**
     * Checks that a used group gives again its instances, with the transform of the place where it is used.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenGroupIsUsed_repeatsItsInstances() throws IOException, GeometryDataException {
        final var text = VRML + "DEF G Transform { scale 2 2 2 children Shape { geometry PointSet { coord Coordinate "
                + "{ point [ 1 0 0 ] } } } } Transform { translation 10 0 0 children USE G } USE G";
        final var chunks = readClassic(text).chunks();
        assertEquals(TRIANGLE_INDICES, chunks.size());
        assertEquals(2.0f, chunks.get(0).getVerticesCoordinatesData()[0], ERROR);
        assertEquals(MOVED_X, chunks.get(1).getVerticesCoordinatesData()[0], ERROR);
        assertEquals(2.0f, chunks.get(2).getVerticesCoordinatesData()[0], ERROR);
    }

    /**
     * Checks that a node that uses itself is rejected.
     */
    @Test
    void read_whenNodeUsesItself_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> readClassic(VRML + "DEF A Group { children USE A }"));
    }

    /**
     * Checks that nodes nested too deep are rejected.
     */
    @Test
    void read_whenNestedTooDeep_throwsGeometryDataException() {
        final var text = VRML + "Group { children ".repeat(X3DSceneReader.MAX_DEPTH + 1)
                + "}".repeat(X3DSceneReader.MAX_DEPTH + 1);
        assertThrows(GeometryDataException.class, () -> readClassic(text));
    }

    /**
     * Checks that too many instances are rejected.
     */
    @Test
    void read_whenTooManyInstances_throwsGeometryDataException() {
        final var text = VRML + "DEF S Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } } "
                + "DEF G Group { children [ " + "USE S ".repeat(USES) + "] } " + "USE G ".repeat(USES);
        assertThrows(GeometryDataException.class, () -> readClassic(text));
    }

    /**
     * Checks that nodes in a wrong place, such as a normal inside a group, are ignored.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenNodesInWrongPlace_ignoresThem() throws IOException, GeometryDataException {
        final var text = VRML + "Group { children [ Normal { vector [ 0 0 1 ] } Material { } Appearance { } "
                + "Shape { appearance Coordinate { } geometry PointSet { coord Coordinate { point [ 0 0 0 ] } "
                + "color Material { } } } ] }";
        assertEquals(1, readClassic(text).chunks().size());
    }

    /**
     * Checks that the XML encoding reads fields in any order, and numbers, strings and booleans as the mapping needs.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void read_whenXmlWithAttributesInAnyOrder_readsTheMesh() throws IOException, GeometryDataException {
        final var text = "<X3D><Scene><Shape><IndexedFaceSet ccw='false' coordIndex='0 1 2 -1'><Coordinate "
                + "point='0 0 0 1 0 0 0 1 0'/></IndexedFaceSet><Appearance><ImageTexture url='\"t.png\"' "
                + "repeatT='false'/></Appearance></Shape></Scene></X3D>";
        final var chunk = readXml(text).chunks().get(0);
        assertEquals("t.png", chunk.getMaterial().getDiffuseTextureMap().getFileName());
        assertArrayEquals(new float[]{0, 1, 0, 1, 0, 0, 0, 0, 0}, chunk.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Checks that closing the reader after the document ended keeps the scene, and that closing it before deletes it.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void close_whenDocumentEnded_keepsTheScene() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(STAGER_LIMIT)) {
            final var reader = new X3DSceneReader(stager);
            parseClassic(VRML + "Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } }", reader);
            reader.close();
            assertEquals(1, reader.getScene().getInstances().size());
            final var mesh = reader.getScene().getInstances().get(0).mesh();
            final var staging = mesh.getPositions().staging();
            assertNotNull(staging.getPath());
            reader.getScene().close();
            assertNull(staging.getPath());
        }
    }

    /**
     * Checks that closing the reader before the document ended deletes the meshes that were built.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void close_whenDocumentDidNotEnd_deletesEverything() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(STAGER_LIMIT)) {
            final var reader = new X3DSceneReader(stager);
            final var text = VRML + "Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } } "
                    + "DEF C Coordinate { point [ 1 2 3 ] } Shape { geometry PointSet { coord";
            assertThrows(GeometryDataException.class, () -> parseClassic(text, reader));
            reader.close();
            assertTrue(reader.getScene().getInstances().isEmpty());
        }
    }

    /**
     * Checks that the shapes that are not placed (a {@code Switch} that does not choose them) do not leave meshes.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void endDocument_whenShapeIsNotPlaced_closesItsMesh() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(STAGER_LIMIT)) {
            final var reader = new X3DSceneReader(stager);
            parseClassic(VRML + "Switch { choice Shape { geometry PointSet { coord Coordinate "
                    + "{ point [ 0 0 0 ] } } } }", reader);
            assertTrue(reader.getScene().getInstances().isEmpty());
            reader.close();
        }
    }

    /**
     * Checks that the instance of a scene is the one of the mesh, and that a mesh has the same file for two instances.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    @Test
    void getScene_whenShapeIsUsed_sharesTheMeshBetweenInstances() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(STAGER_LIMIT)) {
            final var reader = new X3DSceneReader(stager);
            parseClassic(VRML + "DEF S Shape { geometry PointSet { coord Coordinate { point [ 0 0 0 ] } } } USE S",
                    reader);
            final var instances = reader.getScene().getInstances();
            assertEquals(2, instances.size());
            assertSame(instances.get(0).mesh(), instances.get(1).mesh());
            reader.close();
            reader.getScene().close();
        }
    }

    /**
     * Reads a scene in the classic encoding.
     *
     * @param text text.
     * @return result.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    private static Result readClassic(final String text) throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(STAGER_LIMIT); var reader = new X3DSceneReader(stager)) {
            parseClassic(text, reader);
            return chunksOf(reader.getScene());
        }
    }

    /**
     * Reads a scene in the XML encoding.
     *
     * @param text text.
     * @return result.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    private static Result readXml(final String text) throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(STAGER_LIMIT); var reader = new X3DSceneReader(stager)) {
            new X3DXmlParser(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), reader).parse();
            return chunksOf(reader.getScene());
        }
    }

    /**
     * Parses text in the classic encoding into a reader.
     *
     * @param text   text.
     * @param reader reader.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the text is malformed.
     */
    private static void parseClassic(final String text, final X3DSceneReader reader)
            throws IOException, GeometryDataException {
        new X3DClassicParser(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)), reader).parse();
    }

    /**
     * Gets the first vertex of the first chunk of a scene in the classic encoding.
     *
     * @param text text.
     * @return coordinates of the vertex.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene cannot be read.
     */
    private static float[] firstVertex(final String text) throws IOException, GeometryDataException {
        return Arrays.copyOf(readClassic(text).chunks().get(0).getVerticesCoordinatesData(), COORDS);
    }

    /**
     * Builds the chunks of the instances of a scene, as the staged loaders do, and closes the scene.
     *
     * @param scene scene.
     * @return result.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunks cannot be built.
     */
    private static Result chunksOf(final StagedScene scene) throws IOException, GeometryDataException {
        try {
            final var chunks = new ArrayList<DataChunk>();
            for (final var instance : scene.getInstances()) {
                collect(instance, chunks);
            }
            return new Result(chunks, List.copyOf(scene.getTextureMaterials()));
        } finally {
            scene.close();
        }
    }

    /**
     * Builds the chunks of an instance.
     *
     * @param instance instance.
     * @param chunks   list where the chunks are added.
     * @param <K>      type of the keys of the groups.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunks cannot be built.
     */
    private static <K> void collect(final StagedScene.Instance<K> instance, final List<DataChunk> chunks)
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
            chunks.add(chunk);
        }
    }

    /**
     * Summarises chunks as text, to compare them.
     *
     * @param chunks chunks.
     * @return summaries.
     */
    private static List<String> summaries(final List<DataChunk> chunks) {
        final var result = new ArrayList<String>();
        for (final var chunk : chunks) {
            result.add(chunk.getName() + "|" + chunk.getPrimitiveType() + "|"
                    + Arrays.toString(chunk.getVerticesCoordinatesData()) + "|"
                    + Arrays.toString(chunk.getIndicesData()) + "|" + Arrays.toString(chunk.getColorData()));
        }
        return result;
    }

    /**
     * Result of reading a scene.
     *
     * @param chunks   chunks of all the instances.
     * @param textures materials with a texture declared by name.
     */
    private record Result(List<DataChunk> chunks, List<Material> textures) {
    }
}
