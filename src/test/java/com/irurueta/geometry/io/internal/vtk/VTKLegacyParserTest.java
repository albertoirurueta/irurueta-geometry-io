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
package com.irurueta.geometry.io.internal.vtk;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TestFiles;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveType;
import com.irurueta.geometry.io.internal.core.StagedMesh.StagedArray;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link VTKLegacyParser}.
 */
class VTKLegacyParserTest {

    /**
     * Limit of the memory of the stager.
     */
    private static final long LIMIT = 1024L * 1024L;

    /**
     * Number of components of a vector.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of components of a tensor.
     */
    private static final int TENSOR = 9;

    /**
     * Number of integers of the 4 segments of a poly-line of 5 points.
     */
    private static final int STRIP_INTS = 8;

    /**
     * Number of bits of a byte.
     */
    private static final int BITS = 8;

    /**
     * Most significant bit of a byte.
     */
    private static final int HIGH_BIT = 0x80;

    /**
     * Delta of the comparisons of floats.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Number of characters of a token or a line that is over the limit of the parser.
     */
    private static final int LONG_TEXT = 70_000;

    /**
     * Length of a string that needs 14 bits (second size of the length of a binary string).
     */
    private static final int LENGTH_14_BITS = 64;

    /**
     * Largest length that fits in 14 bits.
     */
    private static final int MAX_14_BITS = 16383;

    /**
     * Length of a string that needs 30 bits (third size of the length of a binary string).
     */
    private static final int LENGTH_30_BITS = 16384;

    /**
     * Start of an ASCII file with the data set.
     */
    private static final String ASCII = "# vtk DataFile Version 3.0\ntitle\nASCII\nDATASET POLYDATA\n";

    /**
     * Start of a BINARY file with the data set.
     */
    private static final String BINARY = "# vtk DataFile Version 3.0\ntitle\nBINARY\nDATASET POLYDATA\n";

    /**
     * Three points as text.
     */
    private static final String ASCII_POINTS = "POINTS 3 float\n0 0 0\n1 0 0\n0 1 0\n";

    /**
     * Header of the three points of the binary files.
     */
    private static final String BINARY_POINTS = "POINTS 3 float\n";

    /**
     * Coordinates of the three points.
     */
    private static final float[] POSITIONS = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Indices of the triangle.
     */
    private static final int[] TRIANGLE = {0, 1, 2};

    /**
     * Number of points of the tests of files larger than the buffer.
     */
    private static final int MANY = 40000;

    /**
     * Number of values of the tests of arrays that are skipped and larger than the buffer.
     */
    private static final int MANY_VALUES = 100000;

    /**
     * Name of the extra attributes of the tests.
     */
    private static final String NAME = "values";

    /**
     * Offset that does not fit in a signed integer.
     */
    private static final long LARGE_OFFSET = 3_000_000_000L;

    /**
     * Number of offsets that need more than one block of the staging.
     */
    private static final int MANY_OFFSETS = 20000;

    /**
     * Triangle as text: the cells and nothing else.
     */
    private static final String ASCII_TRIANGLE = "POLYGONS 1 4\n3 0 1 2\n";

    /**
     * Meshes to be closed after each test.
     */
    private final List<StagedMesh<Integer>> meshes = new ArrayList<>();

    /**
     * Closes the meshes that the test read.
     */
    @AfterEach
    void tearDown() {
        meshes.forEach(StagedMesh::close);
        meshes.clear();
    }

    /**
     * Checks an ASCII file with one triangle.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAsciiTriangle_stagesPositionsAndTriangle() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE));

        assertNull(mesh.getName());
        assertArrayEquals(POSITIONS, floats(mesh.getPositions()), DELTA);
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
        assertEquals(0, primitives(mesh, PrimitiveType.POINT).length);
        assertEquals(0, primitives(mesh, PrimitiveType.LINE).length);
        assertNull(mesh.getNormals());
        assertNull(mesh.getTextureCoordinates());
        assertNull(mesh.getColors());
        assertTrue(mesh.getAttributes().isEmpty());
    }

    /**
     * Checks a BINARY file with one triangle.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenBinaryTriangle_stagesPositionsAndTriangle() throws Exception {
        final var mesh = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOLYGONS 1 4\n", new int[]{3, 0, 1, 2}, "\n"));

        assertArrayEquals(POSITIONS, floats(mesh.getPositions()), DELTA);
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that CRLF line ends and blank lines are accepted.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCrLfLineEnds_stagesTriangle() throws Exception {
        final var text = (ASCII + ASCII_POINTS + "\n" + ASCII_TRIANGLE).replace("\n", "\r\n");

        final var mesh = read(bin(text));

        assertArrayEquals(POSITIONS, floats(mesh.getPositions()), DELTA);
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks double and integer positions in both encodings.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPositionsAreDoubleOrInteger_stagesPositions() throws Exception {
        final var doubles = read(bin(BINARY, "POINTS 3 double\n", new double[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, "\n"));
        final var ints = read(bin(ASCII, "POINTS 3 int\n0 0 0\n1 0 0\n0 1 0\n"));
        final var longs = read(bin(BINARY, "POINTS 3 vtktypeint64\n", new long[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, "\n"));

        assertArrayEquals(POSITIONS, floats(doubles.getPositions()), DELTA);
        assertArrayEquals(POSITIONS, floats(ints.getPositions()), DELTA);
        assertArrayEquals(POSITIONS, floats(longs.getPositions()), DELTA);
    }

    /**
     * Checks that NaN and infinity written as text are read.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAsciiHasNanAndInfinity_readsThem() throws Exception {
        final var mesh = read(bin(ASCII, "POINTS 3 float\nnan -nan +nan\ninf +inf -inf\n-infinity infinity 0\n"));

        final var values = floats(mesh.getPositions());
        assertTrue(Float.isNaN(values[0]) && Float.isNaN(values[1]) && Float.isNaN(values[2]));
        assertEquals(Float.POSITIVE_INFINITY, values[3]);
        assertEquals(Float.POSITIVE_INFINITY, values[4]);
        assertEquals(Float.NEGATIVE_INFINITY, values[5]);
        assertEquals(Float.NEGATIVE_INFINITY, values[6]);
        assertEquals(Float.POSITIVE_INFINITY, values[7]);
    }

    /**
     * Checks a file whose points are not used by any cell: it is a point cloud.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenThereAreNoCells_returnsPoints() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS));

        assertArrayEquals(new int[]{0, 1, 2}, primitives(mesh, PrimitiveType.POINT));
        assertEquals(0, primitives(mesh, PrimitiveType.TRIANGLE).length);
    }

    /**
     * Checks that unused points are not returned as points when there are cells.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPointsAreNotUsedAndThereAreCells_doesNotReturnPoints() throws Exception {
        final var mesh = read(bin(ASCII, "POINTS 4 float\n0 0 0\n1 0 0\n0 1 0\n5 5 5\n", ASCII_TRIANGLE));

        assertEquals(0, primitives(mesh, PrimitiveType.POINT).length);
        assertEquals(TRIANGLE.length, primitives(mesh, PrimitiveType.TRIANGLE).length);
    }

    /**
     * Checks that cells that give no primitive leave the points as a point cloud.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCellsAreEmpty_returnsPoints() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 1\n0\n"));

        assertArrayEquals(new int[]{0, 1, 2}, primitives(mesh, PrimitiveType.POINT));
    }

    /**
     * Checks vertices, poly-lines and degenerate polygons.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenVerticesLinesAndSmallPolygons_stagesPrimitives() throws Exception {
        final var text = ASCII + points(5) + "VERTICES 2 6\n1 4\n3 0 2 3\n"
                + "LINES 2 9\n3 0 1 2\n4 1 2 3 4\n"
                + "POLYGONS 3 9\n2 0 4\n1 3\n3 0 1 2\n";

        final var mesh = read(bin(text));

        assertArrayEquals(new int[]{4, 0, 2, 3, 3}, primitives(mesh, PrimitiveType.POINT));
        assertArrayEquals(new int[]{0, 1, 1, 2, 1, 2, 2, 3, 3, 4, 0, 4}, primitives(mesh, PrimitiveType.LINE));
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that a strip gives triangles with alternating winding, and that a quad is triangulated.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenStripsAndQuad_stagesTriangles() throws Exception {
        final var strips = read(bin(ASCII, points(5), "TRIANGLE_STRIPS 1 6\n5 0 1 2 3 4\n"));
        final var quad = read(bin(ASCII, "POINTS 4 float\n0 0 0\n1 0 0\n1 1 0\n0 1 0\n", "POLYGONS 1 5\n4 0 1 2 3\n"));

        assertArrayEquals(new int[]{0, 1, 2, 2, 1, 3, 2, 3, 4}, primitives(strips, PrimitiveType.TRIANGLE));
        assertEquals(2 * TRIANGLE.length, primitives(quad, PrimitiveType.TRIANGLE).length);
    }

    /**
     * Checks the layout of version 5 in ASCII and BINARY, with 64-bit and 32-bit types.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenOffsetsAndConnectivity_stagesCells() throws Exception {
        final var ascii = read(bin(ASCII, points(5), "POLYGONS 3 6\nOFFSETS vtktypeint64\n0 3 6\n"
                + "CONNECTIVITY vtktypeint64\n0 1 2 2 3 4\n"));
        final var binary = read(bin(BINARY, "POINTS 5 float\n", pointsArray(5), "\nLINES 3 4\nOFFSETS vtktypeint64\n",
                new long[]{0, 2, 4}, "\nCONNECTIVITY int\n", new int[]{0, 1, 2, 3}, "\n"));
        final var empty = read(bin(ASCII, points(5), "POLYGONS 0 0\nOFFSETS int\n\nCONNECTIVITY int\n"));

        assertArrayEquals(new int[]{0, 1, 2, 2, 3, 4}, primitives(ascii, PrimitiveType.TRIANGLE));
        assertArrayEquals(new int[]{0, 1, 2, 3}, primitives(binary, PrimitiveType.LINE));
        assertArrayEquals(new int[]{0, 1, 2, 3, 4}, primitives(empty, PrimitiveType.POINT));
    }

    /**
     * Checks that an empty list of offsets can have a connectivity that is skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenNoOffsetsButConnectivity_skipsIt() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, "POLYGONS 0 2\nOFFSETS int\n\nCONNECTIVITY int\n7 8\n"));

        assertArrayEquals(new int[]{0, 1, 2}, primitives(mesh, PrimitiveType.POINT));
    }

    /**
     * Checks the normals, in both encodings, and that a second array of normals is an attribute.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenNormals_stagesNormalsAndExtraAttribute() throws Exception {
        final var normals = new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1};
        final var text = ASCII + ASCII_POINTS + ASCII_TRIANGLE + "POINT_DATA 3\nNORMALS n float\n0 0 1\n0 0 1\n0 0 1\n"
                + "NORMALS second float\n1 0 0\n1 0 0\n1 0 0\n";
        final var ascii = read(bin(text));
        final var binary = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOLYGONS 1 4\n", new int[]{3, 0, 1, 2},
                "\nPOINT_DATA 3\nNORMALS n float\n", normals, "\n"));

        assertArrayEquals(normals, floats(ascii.getNormals()), DELTA);
        assertEquals("second", ascii.getAttributes().get(0).name());
        assertEquals(XYZ, ascii.getAttributes().get(0).components());
        assertArrayEquals(new float[]{1, 0, 0, 1, 0, 0, 1, 0, 0}, floats(ascii.getAttributes().get(0)), DELTA);
        assertArrayEquals(normals, floats(binary.getNormals()), DELTA);
    }

    /**
     * Checks that texture coordinates keep their first 2 components and that arrays of 1 component are attributes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenTextureCoordinates_stagesFirstTwoComponents() throws Exception {
        final var text = ASCII + ASCII_POINTS + ASCII_TRIANGLE + "POINT_DATA 3\n"
                + "TEXTURE_COORDINATES uv 3 float\n0 0 9\n1 0 9\n0 1 9\n"
                + "TEXTURE_COORDINATES one 1 float\n4\n5\n6\n";

        final var mesh = read(bin(text));

        assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1}, floats(mesh.getTextureCoordinates()), DELTA);
        assertEquals("one", mesh.getAttributes().get(0).name());
        assertArrayEquals(new float[]{4, 5, 6}, floats(mesh.getAttributes().get(0)), DELTA);
    }

    /**
     * Checks the colours of COLOR_SCALARS: floats in ASCII and bytes in BINARY, with 3 and 4 components.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenColorScalars_stagesColors() throws Exception {
        final var ascii = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nCOLOR_SCALARS c 3\n"
                + "0 0.5 1\n1 0 0\n2 -1 0.25\n"));
        final var binary = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOINT_DATA 3\nCOLOR_SCALARS c 4\n",
                new byte[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}, "\n"));

        assertEquals(XYZ, ascii.getColors().components());
        assertArrayEquals(new short[]{0, 128, 255, 255, 0, 0, 255, 0, 64}, bytes(ascii.getColors()));
        assertEquals(RGBA, binary.getColors().components());
        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12}, bytes(binary.getColors()));
    }

    /**
     * Checks that colour arrays that are not the first or have other number of components are attributes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenSeveralColorArrays_onlyFirstIsColor() throws Exception {
        final var text = ASCII + ASCII_POINTS + ASCII_TRIANGLE + "POINT_DATA 3\nCOLOR_SCALARS one 1\n0.5\n0.5\n0.5\n"
                + "COLOR_SCALARS c 3\n0 0 0\n0 0 0\n0 0 0\nCOLOR_SCALARS d 3\n1 1 1\n1 1 1\n1 1 1\n";

        final var mesh = read(bin(text));

        assertEquals(XYZ, mesh.getColors().components());
        assertEquals(2, mesh.getAttributes().size());
        assertEquals("one", mesh.getAttributes().get(0).name());
        assertEquals("d", mesh.getAttributes().get(1).name());
    }

    /**
     * Checks that the active scalars of unsigned bytes are colours.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenActiveScalarsAreUnsignedBytes_stagesColors() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE,
                "POINT_DATA 3\nSCALARS whatever unsigned_char 3\nLOOKUP_TABLE default\n1 2 3\n4 5 6\n7 8 9\n"));

        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9}, bytes(mesh.getColors()));
        assertTrue(mesh.getAttributes().isEmpty());
    }

    /**
     * Checks that unsigned bytes named as colours are colours even if they are not the active scalars.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenArrayIsNamedColors_stagesColors() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nSCALARS first float 1\n"
                + "LOOKUP_TABLE default\n1\n2\n3\nSCALARS rgba unsigned_char 4\nLOOKUP_TABLE default\n"
                + "1 2 3 4\n5 6 7 8\n9 10 11 12\nSCALARS RGB unsigned_char 3\nLOOKUP_TABLE default\n"
                + "1 1 1\n1 1 1\n1 1 1\n"));

        assertEquals(RGBA, mesh.getColors().components());
        assertEquals(2, mesh.getAttributes().size());
        assertEquals("first", mesh.getAttributes().get(0).name());
        assertEquals("RGB", mesh.getAttributes().get(1).name());
    }

    /**
     * Checks that other arrays of bytes, or of other types, are not colours.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenArrayIsNotColor_stagesAttribute() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nSCALARS first float 1\n"
                + "LOOKUP_TABLE default\n1\n2\n3\nSCALARS other unsigned_char 3\nLOOKUP_TABLE default\n"
                + "1 2 3\n4 5 6\n7 8 9\nSCALARS Colors float 3\nLOOKUP_TABLE default\n1 1 1\n1 1 1\n1 1 1\n"));

        assertNull(mesh.getColors());
        assertEquals(XYZ, mesh.getAttributes().size());
    }

    /**
     * Checks scalars of every type in ASCII, with their optional number of components.
     *
     * @param type type of the values.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(VTKDataType.class)
    void read_whenScalarsOfEveryTypeInAscii_stagesAttribute(final VTKDataType type) throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nSCALARS " + NAME + " "
                + type.getLegacyName() + "\nLOOKUP_TABLE default\n1\n0\n1\n"));

        assertEquals(NAME, mesh.getAttributes().get(0).name());
        assertEquals(1, mesh.getAttributes().get(0).components());
        assertArrayEquals(new float[]{1, 0, 1}, floats(mesh.getAttributes().get(0)), DELTA);
    }

    /**
     * Checks scalars of every type in BINARY, big endian, with 2 components.
     *
     * @param type type of the values.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(VTKDataType.class)
    void read_whenScalarsOfEveryTypeInBinary_stagesAttribute(final VTKDataType type) throws Exception {
        final var values = new double[]{1, 0, 1, 0, 1, 1};
        final var mesh = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOLYGONS 1 4\n", new int[]{3, 0, 1, 2},
                "\nPOINT_DATA 3\nSCALARS " + NAME + " " + type.getLegacyName() + " 2\nLOOKUP_TABLE default\n",
                encode(type, values), "\n"));

        assertEquals(2, mesh.getAttributes().get(0).components());
        assertArrayEquals(new float[]{1, 0, 1, 0, 1, 1}, floats(mesh.getAttributes().get(0)), DELTA);
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that signed and floating point values keep their values in BINARY.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenBinaryValuesAreNegative_keepsSign() throws Exception {
        final var mesh = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOINT_DATA 3\nSCALARS a short 1\n",
                new short[]{-1, 2, -3}, "\nSCALARS b double 1\n", new double[]{-0.5, 2.5, 1e10}, "\n"));

        assertArrayEquals(new float[]{-1, 2, -3}, floats(mesh.getAttributes().get(0)), DELTA);
        assertArrayEquals(new float[]{-0.5f, 2.5f, 1e10f}, floats(mesh.getAttributes().get(1)), 1f);
    }

    /**
     * Checks vectors and tensors.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenVectorsAndTensors_stageAttributes() throws Exception {
        final var tensors = "1 2 3 4 5 6 7 8 9\n".repeat(3);
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nVECTORS v float\n1 2 3\n4 5 6\n"
                + "7 8 9\nTENSORS t double\n" + tensors));

        assertEquals("v", mesh.getAttributes().get(0).name());
        assertEquals(XYZ, mesh.getAttributes().get(0).components());
        assertEquals("t", mesh.getAttributes().get(1).name());
        assertEquals(TENSOR, mesh.getAttributes().get(1).components());
    }

    /**
     * Checks the arrays of a field: those with as many tuples as points are attributes and the other ones, and the
     * string arrays, are skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenFieldInAscii_stagesMatchingArraysAndSkipsOthers() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nFIELD FieldData 4\n"
                + "temp 1 3 float\n1 2 3\nother 2 2 int\n1 2 3 4\ntext 1 2 string\nhello\nworld\n"
                + "pair 2 3 double\n1 2 3 4 5 6\nNORMALS n float\n0 0 1\n0 0 1\n0 0 1\n"));

        assertEquals(2, mesh.getAttributes().size());
        assertEquals("temp", mesh.getAttributes().get(0).name());
        assertEquals("pair", mesh.getAttributes().get(1).name());
        assertNotNull(mesh.getNormals());
    }

    /**
     * Checks a field in BINARY with a string array and unicode strings, which are skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenFieldInBinary_stagesMatchingArraysAndSkipsStrings() throws Exception {
        final var mesh = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOINT_DATA 3\nFIELD FieldData 3\n"
                + "temp 1 3 float\n", new float[]{1, 2, 3}, "\ntext 1 2 string\n", "\u00c2ab\u00c2cd", "\n"
                + "utext 1 1 unicode_string\n", "\u00c1x", "\nPOLYGONS 1 4\n", new int[]{3, 0, 1, 2}, "\n"));

        assertEquals(1, mesh.getAttributes().size());
        assertArrayEquals(new float[]{1, 2, 3}, floats(mesh.getAttributes().get(0)), DELTA);
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that a BINARY header may end with spaces and a carriage return, and that the data may start right
     * after the keywords, without a line break.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenBinaryHeaderEndsWithBlanksOrHasNoLineBreak_readsTheData() throws Exception {
        final var blanks = read(bin(BINARY, "POINTS 3 float \t\r\n", POSITIONS, "\nPOLYGONS 1 4 \r\n",
                new int[]{3, 0, 1, 2}, "\n"));
        assertArrayEquals(POSITIONS, floats(blanks.getPositions()), DELTA);
        assertArrayEquals(TRIANGLE, primitives(blanks, PrimitiveType.TRIANGLE));

        final var glued = read(bin(BINARY, "POINTS 3 float", POSITIONS));
        assertArrayEquals(POSITIONS, floats(glued.getPositions()), DELTA);
    }

    /**
     * Checks cells of version 5 whose offsets and connectivity are bits in BINARY.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenBinaryOffsetsAreBits_readsThem() throws Exception {
        final var mesh = read(bin(BINARY, "POINTS 3 float\n", POSITIONS, "\nVERTICES 2 1\nOFFSETS bit\n",
                new byte[]{0x40}, "\nCONNECTIVITY bit\n", new byte[]{0}, "\n"));

        assertEquals(1, primitives(mesh, PrimitiveType.POINT).length);
    }

    /**
     * Checks that a token or a line over the limit and cells that are more than the values that declare them are a
     * {@link GeometryDataException}.
     */
    @Test
    void read_whenTokenLineOrCellsAreTooLarge_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "A".repeat(LONG_TEXT), "\n")));
        assertThrows(GeometryDataException.class, () -> read(bin("# vtk DataFile Version 3.0\n" + "t".repeat(LONG_TEXT)
                + "\nASCII\nDATASET POLYDATA\n", ASCII_POINTS)));
        assertThrows(GeometryDataException.class,
                () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1000 10\n3 0 1 2 3 0 1 2 3 0\n")));
    }

    /**
     * Checks that a sample cut at any byte is either read or a {@link GeometryDataException}, never another exception.
     *
     * @param name name of the sample.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"vtk/vtk-sphere-ascii.vtk", "vtk/vtk-sphere-binary.vtk", "vtk/vtk-strings-binary.vtk"})
    void read_whenSampleIsCutAtAnyByte_readsItOrThrowsGeometryDataException(final String name) throws Exception {
        final var data = Files.readAllBytes(TestFiles.get(name).toPath());
        var failures = 0;
        for (var length = 0; length < data.length; length++) {
            try {
                read(Arrays.copyOf(data, length));
            } catch (final GeometryDataException e) {
                failures++;
            }
        }
        assertTrue(failures > data.length / 2);
    }

    /**
     * Checks that binary strings are skipped by their length, in the four sizes of the encoding of VTK: 6, 14 and 30
     * bits and 62 bits, and that a string can hold the bytes of a null or of the length of another one.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenBinaryStringsOfEverySizeOfLength_skipsThemAndReadsTheNextArray() throws Exception {
        final var longest = "y".repeat(LENGTH_30_BITS);
        final var mesh = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOINT_DATA 3\nFIELD FieldData 2\n"
                + "text 1 6 string\n", "\u00c0", "\u00c3a\0\u00c2", "\u0080\u0040" + "x".repeat(LENGTH_14_BITS),
                "\u00bf\u00ff" + "z".repeat(MAX_14_BITS), "\u0040\u0000\u0040\u0000" + longest,
                "\u0000\u0000\u0000\u0000\u0000\u0000\u0000\u0003abc", "\n"
                + "temp 1 3 float\n", new float[]{1, 2, 3}, "\n"));

        assertEquals(1, mesh.getAttributes().size());
        assertEquals("temp", mesh.getAttributes().get(0).name());
        assertArrayEquals(new float[]{1, 2, 3}, floats(mesh.getAttributes().get(0)), DELTA);
    }

    /**
     * Checks a binary file written by {@code vtkPolyDataWriter} 9.7.3 with string arrays in the field data and in the
     * point data: the numeric arrays around them are read.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenBinaryFileWrittenByVtkWithStrings_readsTheNumericArrays() throws Exception {
        final var data = Files.readAllBytes(TestFiles.get("vtk/vtk-strings-binary.vtk").toPath());
        final var mesh = read(data);

        assertEquals(2, mesh.getAttributes().size());
        assertEquals("height", mesh.getAttributes().get(0).name());
        assertArrayEquals(new float[]{1, 2, 3}, floats(mesh.getAttributes().get(0)), DELTA);
        assertEquals("after", mesh.getAttributes().get(1).name());
        assertArrayEquals(new float[]{10, 20, 30}, floats(mesh.getAttributes().get(1)), DELTA);
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that a binary string whose length is cut is a truncated file.
     */
    @Test
    void read_whenBinaryStringLengthIsCut_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS,
                "\nPOINT_DATA 3\nFIELD F 1\nt 1 1 string\n", "\u0081")));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS,
                "\nPOINT_DATA 3\nFIELD F 1\nt 1 1 string\n", "\u00c9abc")));
    }

    /**
     * Checks that a field before the point data is skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenFieldBeforePointData_skipsIt() throws Exception {
        final var mesh = read(bin(ASCII, "FIELD FieldData 1\nname 1 1 float\n5\n", ASCII_POINTS, ASCII_TRIANGLE));

        assertTrue(mesh.getAttributes().isEmpty());
        assertArrayEquals(TRIANGLE, primitives(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that cell data of any kind is skipped, in both encodings, even when it is larger than the buffer.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCellData_skipsIt() throws Exception {
        final var ascii = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "CELL_DATA 1\nSCALARS s float 1\n"
                + "LOOKUP_TABLE default\n5\nNORMALS n float\n0 0 1\nCOLOR_SCALARS c 3\n1 1 1\n"
                + "FIELD F 1\nf 1 1 float\n1\n"));
        final var binary = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOLYGONS 1 4\n", new int[]{3, 0, 1, 2},
                "\nCELL_DATA ", String.valueOf(MANY_VALUES), "\nSCALARS s float 1\nLOOKUP_TABLE default\n",
                new float[MANY_VALUES], "\nSCALARS b bit 1\nLOOKUP_TABLE default\n",
                new byte[(MANY_VALUES + BITS - 1) / BITS],
                "\nSCALARS c char 1\nLOOKUP_TABLE default\n", new byte[MANY_VALUES],
                "\nPOINT_DATA 3\nSCALARS p float 1\nLOOKUP_TABLE default\n", new float[]{1, 2, 3}, "\n"));

        assertTrue(ascii.getAttributes().isEmpty());
        assertNull(ascii.getNormals());
        assertNull(ascii.getColors());
        assertArrayEquals(new float[]{1, 2, 3}, floats(binary.getAttributes().get(0)), DELTA);
    }

    /**
     * Checks that metadata blocks are skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenMetadata_skipsIt() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nSCALARS a float 1\n"
                + "LOOKUP_TABLE default\n1\n2\n3\nMETADATA\nINFORMATION 1\nNAME L2_NORM_RANGE LOCATION vtkDataArray\n"
                + "DATA 2 0 1\n\nSCALARS b float 1\nLOOKUP_TABLE default\n4\n5\n6\nMETADATA\n"));

        assertEquals(2, mesh.getAttributes().size());
    }

    /**
     * Checks lookup tables, in both encodings.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenLookupTables_skipsThem() throws Exception {
        final var ascii = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nSCALARS a float 1\n"
                + "LOOKUP_TABLE table\n1\n2\n3\nLOOKUP_TABLE table 2\n0 0 0 1\n1 1 1 1\n"));
        final var binary = read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOINT_DATA 3\nSCALARS a float 1\n"
                + "LOOKUP_TABLE table\n", new float[]{1, 2, 3}, "\nLOOKUP_TABLE table 2\n",
                new byte[]{0, 0, 0, 1, 1, 1, 1, 1}, "\nSCALARS b float 1\n", new float[]{4, 5, 6}, "\n"));

        assertEquals(1, ascii.getAttributes().size());
        assertEquals(2, binary.getAttributes().size());
        assertArrayEquals(new float[]{4, 5, 6}, floats(binary.getAttributes().get(1)), DELTA);
    }

    /**
     * Checks that names are percent-decoded and that repeated ones get a suffix.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenNamesAreEncodedOrRepeated_decodesAndNumbersThem() throws Exception {
        final var mesh = read(bin(ASCII, ASCII_POINTS, ASCII_TRIANGLE, "POINT_DATA 3\nSCALARS my%20array float 1\n"
                + "LOOKUP_TABLE default\n1\n2\n3\nSCALARS my%20array float 1\nLOOKUP_TABLE default\n1\n2\n3\n"
                + "SCALARS my%20array float 1\nLOOKUP_TABLE default\n1\n2\n3\n"));

        assertEquals("my array", mesh.getAttributes().get(0).name());
        assertEquals("my array_2", mesh.getAttributes().get(1).name());
        assertEquals("my array_3", mesh.getAttributes().get(2).name());
    }

    /**
     * Checks the decoding of names.
     */
    @Test
    void decode_whenNames_decodesEscapes() {
        assertEquals("plain", VTKLegacyParser.decode("plain"));
        assertEquals("a b", VTKLegacyParser.decode("a%20b"));
        assertEquals("\u00e9", VTKLegacyParser.decode("%C3%A9"));
        assertEquals("100%", VTKLegacyParser.decode("100%"));
        assertEquals("%zz1", VTKLegacyParser.decode("%zz1"));
        assertEquals("a%2", VTKLegacyParser.decode("a%2"));
    }

    /**
     * Checks that files larger than the buffer are read, in both encodings, and with a stream that gives one byte at
     * a time.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenFileIsLargerThanBuffer_readsAllPoints() throws Exception {
        final var ascii = read(bin(ASCII, points(MANY)));
        final var binary = read(bin(BINARY, "POINTS " + MANY + " float\n", pointsArray(MANY), "\n"));
        final var slow = bin(BINARY, "POINTS 5 float\n", pointsArray(5), "\nLINES 1 6\n",
                new int[]{5, 0, 1, 2, 3, 4}, "\n");
        final var one = read(new OneByteStream(slow), slow.length);

        assertEquals(MANY * 3L, floats(ascii.getPositions()).length);
        assertEquals(MANY, ascii.getPositions().count());
        assertEquals(MANY, binary.getPositions().count());
        assertEquals((MANY - 1) * 1f, floats(binary.getPositions())[(MANY - 1) * 3], DELTA);
        assertEquals(STRIP_INTS, primitives(one, PrimitiveType.LINE).length);
    }

    /**
     * Checks that a data set that is not polygonal is an error that names it.
     */
    @Test
    void read_whenOtherDataSet_throwsGeometryDataExceptionWithItsName() {
        final var e = assertThrows(GeometryDataException.class,
                () -> read(bin("# vtk DataFile Version 3.0\nt\nASCII\nDATASET STRUCTURED_POINTS\n")));

        assertTrue(e.getMessage().contains("STRUCTURED_POINTS"));
    }

    /**
     * Checks the errors of the header and the structure of the file.
     */
    @Test
    void read_whenStructureIsWrong_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin("")));
        assertThrows(GeometryDataException.class, () -> read(bin("not a vtk file\n")));
        assertThrows(GeometryDataException.class, () -> read(bin("# vtk DataFile Version 3.0\n")));
        assertThrows(GeometryDataException.class, () -> read(bin("# vtk DataFile Version 3.0\nt\n")));
        assertThrows(GeometryDataException.class, () -> read(bin("# vtk DataFile Version 3.0\nt\nTEXT\n")));
        assertThrows(GeometryDataException.class, () -> read(bin("# vtk DataFile Version 3.0\nt\nASCII\n")));
        assertThrows(GeometryDataException.class, () -> read(bin("# vtk DataFile Version 3.0\nt\nASCII\nDATASET\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "DATASET POLYDATA\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, ASCII_POINTS)));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "UNKNOWN 1\n")));
        assertThrows(GeometryDataException.class, () ->
                read(bin("# vtk DataFile Version 3.0\nt\nASCII\n", ASCII_POINTS)));
        assertThrows(GeometryDataException.class, () ->
                read(bin("# vtk DataFile Version 3.0\nt\nASCII\n", ASCII_TRIANGLE)));
    }

    /**
     * Checks the errors of the counts, the types and the numbers.
     */
    @Test
    void read_whenCountsOrTypesAreWrong_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS -1 float\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS x float\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS 1 quaternion\n0 0 0\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS 1 float\n0 x 0\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS 3000000000 float\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS 9223372036854775807 float\n")));
        assertThrows(GeometryDataException.class, () ->
                read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nSCALARS a float x\n")));
        assertThrows(GeometryDataException.class,
                () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nSCALARS a float 0\nLOOKUP_TABLE default\n")));
        assertThrows(GeometryDataException.class,
                () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nSCALARS a float 99999999\n")));
        assertThrows(GeometryDataException.class,
                () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nVECTORS a quaternion\n")));
        assertThrows(GeometryDataException.class,
                () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nFIELD F 1\nf 1 9223372036854775807 float\n")));
        assertThrows(GeometryDataException.class,
                () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nFIELD F 1\nf 2 4611686018427387904 float\n")));
    }

    /**
     * Checks the errors of files that end before their data, in both encodings, and of declared sizes that are larger
     * than the file.
     */
    @Test
    void read_whenFileIsTruncated_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS 3 float\n0 0 0\n1 0")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, "POINTS 1000 float\n0 0 0\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, new float[]{0, 0, 0, 1})));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, "POINTS 1000000 double\n", new double[]{1})));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, "POINTS")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n3 0 1")));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS, "\nPOLYGONS 1 4\n",
                new int[]{3, 0})));
        assertThrows(GeometryDataException.class, () ->
                read(bin(ASCII, ASCII_POINTS, "POLYGONS 1000 4000\n3 0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS,
                "\nPOINT_DATA 3\nSCALARS a bit 1\nLOOKUP_TABLE default\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS,
                "\nPOINT_DATA 3\nSCALARS a float 1\nLOOKUP_TABLE default\n", new float[]{1})));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS,
                "\nCELL_DATA 1\nSCALARS a float 1\nLOOKUP_TABLE default\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nFIELD F 1\n"
                + "t 1 1 string\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(BINARY, BINARY_POINTS, POSITIONS,
                "\nPOINT_DATA 3\nFIELD F 1\nt 1 1 string\nabc")));
        assertThrows(GeometryDataException.class, () ->
                read(bin(ASCII, ASCII_POINTS, "LOOKUP_TABLE t 1000\n1 2 3 4\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nFIELD F 2\n"
                + "t 1 1 float\n1\n")));
    }

    /**
     * Checks the errors of the cells.
     */
    @Test
    void read_whenCellsAreWrong_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n3 0 1 7\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n3 0 1 -1\n")));
        assertThrows(GeometryDataException.class, () ->
                read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n3 0 1 5000000000\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n3 0 1 x\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n9 0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 4\n-3 0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 2 6\n3 0 1 2\n0\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 3 4\n3 0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 1 5\n3 0 1 2\n0\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS 2 3\n3 0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POLYGONS x 4\n")));
    }

    /**
     * Checks the errors of the layout of offsets and connectivity.
     */
    @Test
    void read_whenOffsetsAreWrong_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS int\n1 3\nCONNECTIVITY int\n0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 3 6\nOFFSETS int\n0 3 1\nCONNECTIVITY int\n0 1 2 0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS int\n0 2\nCONNECTIVITY int\n0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS int\n0 3\nOTHER int\n0 1 2\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS int\n0 3\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS quaternion\n0 3\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS int\n0 3\nCONNECTIVITY int\n0 1 9\n")));
    }

    /**
     * Checks the errors of the point data.
     */
    @Test
    void read_whenPointDataIsWrong_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 4\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA -1\n")));
        assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS, "POINT_DATA 3\nNORMALS n float\n"
                + "0 0 1\n0 0 1\n0 0 x\n")));
    }

    /**
     * Checks that offsets beyond the range of an integer are accepted: the file is only rejected because it is too
     * short for the connectivity that they declare.
     */
    @Test
    void read_whenOffsetsExceedIntegerRange_acceptsThemAndChecksConnectivity() {
        final var e = assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3000000000\nOFFSETS vtktypeint64\n0 3000000000\n"
                        + "CONNECTIVITY vtktypeint64\n0 1 2\n")));

        assertTrue(e.getMessage().startsWith("Truncated VTK file: " + LARGE_OFFSET));
    }

    /**
     * Checks that offsets beyond the range of an integer are still validated.
     */
    @Test
    void read_whenLargeOffsetsAreWrong_throwsGeometryDataException() {
        final var beyond = assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 3\nOFFSETS vtktypeint64\n0 3000000000\n")));
        final var decreasing = assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 3 3000000000\nOFFSETS vtktypeint64\n0 3000000000 3\n")));
        final var last = assertThrows(GeometryDataException.class, () -> read(bin(ASCII, ASCII_POINTS,
                "POLYGONS 2 5000000000\nOFFSETS vtktypeint64\n0 3000000000\n")));

        assertTrue(beyond.getMessage().startsWith("VTK offset 1 is not valid"));
        assertTrue(decreasing.getMessage().startsWith("VTK offset 2 is not valid"));
        assertTrue(last.getMessage().startsWith("The last VTK offset (" + LARGE_OFFSET));
    }

    /**
     * Checks that staged offsets keep their 64 bits, also across blocks.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void readOffsets_whenOffsetsExceedIntegerRange_returnsThem() throws Exception {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            for (var i = 0; i < MANY_OFFSETS; i++) {
                VTKLegacyParser.putOffset(staging, LARGE_OFFSET * i);
            }
            VTKLegacyParser.putOffset(staging, Long.MAX_VALUE);
            staging.end();
            staging.openFileAccess();

            final var offsets = VTKLegacyParser.readOffsets(staging, 1, MANY_OFFSETS);

            assertEquals(LARGE_OFFSET, offsets[0]);
            assertEquals(LARGE_OFFSET * (MANY_OFFSETS - 1), offsets[MANY_OFFSETS - 2]);
            assertEquals(Long.MAX_VALUE, offsets[MANY_OFFSETS - 1]);
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that the size of a cell is computed from offsets beyond the range of an integer.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void cellSize_whenOffsetsExceedIntegerRange_returnsDifference() throws Exception {
        assertEquals(XYZ, VTKLegacyParser.cellSize(LARGE_OFFSET, LARGE_OFFSET + XYZ));
    }

    /**
     * Checks that a cell that does not fit in an array is rejected.
     */
    @Test
    void cellSize_whenCellDoesNotFitInArray_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> VTKLegacyParser.cellSize(0, LARGE_OFFSET));
    }

    /**
     * Reads a file with a stager.
     *
     * @param data file.
     * @return the mesh, which is closed after the test.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the file is not valid.
     */
    private StagedMesh<Integer> read(final byte[] data) throws IOException, GeometryDataException {
        return read(new ByteArrayInputStream(data), data.length);
    }

    /**
     * Reads a stream with a stager.
     *
     * @param in     stream.
     * @param length length of the file.
     * @return the mesh, which is closed after the test.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the file is not valid.
     */
    private StagedMesh<Integer> read(final InputStream in, final long length)
            throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(LIMIT)) {
            final var mesh = new VTKLegacyParser(in, length).read(stager);
            meshes.add(mesh);
            return mesh;
        }
    }

    /**
     * Builds a file from parts: text, and arrays that are written big endian.
     *
     * @param parts strings, or arrays of bytes, shorts, ints, longs, floats or doubles.
     * @return bytes of the file.
     */
    private static byte[] bin(final Object... parts) {
        final var out = new ByteArrayOutputStream();
        for (final var part : parts) {
            switch (part) {
                case String text -> out.writeBytes(text.getBytes(StandardCharsets.ISO_8859_1));
                case byte[] array -> out.writeBytes(array);
                case short[] array -> {
                    final var buffer = ByteBuffer.allocate(array.length * Short.BYTES);
                    buffer.asShortBuffer().put(array);
                    out.writeBytes(buffer.array());
                }
                case int[] array -> {
                    final var buffer = ByteBuffer.allocate(array.length * Integer.BYTES);
                    buffer.asIntBuffer().put(array);
                    out.writeBytes(buffer.array());
                }
                case long[] array -> {
                    final var buffer = ByteBuffer.allocate(array.length * Long.BYTES);
                    buffer.asLongBuffer().put(array);
                    out.writeBytes(buffer.array());
                }
                case float[] array -> {
                    final var buffer = ByteBuffer.allocate(array.length * Float.BYTES);
                    buffer.asFloatBuffer().put(array);
                    out.writeBytes(buffer.array());
                }
                case double[] array -> {
                    final var buffer = ByteBuffer.allocate(array.length * Double.BYTES);
                    buffer.asDoubleBuffer().put(array);
                    out.writeBytes(buffer.array());
                }
                default -> throw new IllegalArgumentException("unsupported part");
            }
        }
        return out.toByteArray();
    }

    /**
     * Encodes values of a type, big endian. Bits are packed, most significant first.
     *
     * @param type   type.
     * @param values values.
     * @return bytes.
     */
    private static byte[] encode(final VTKDataType type, final double[] values) {
        if (type == VTKDataType.BIT) {
            final var result = new byte[(values.length + BITS - 1) / BITS];
            for (var i = 0; i < values.length; i++) {
                if (values[i] != 0) {
                    result[i / BITS] |= (byte) (HIGH_BIT >> (i % BITS));
                }
            }
            return result;
        }
        final var buffer = ByteBuffer.allocate(values.length * type.getSize());
        for (final var value : values) {
            switch (type) {
                case CHAR, UNSIGNED_CHAR -> buffer.put((byte) value);
                case SHORT, UNSIGNED_SHORT -> buffer.putShort((short) value);
                case INT, UNSIGNED_INT -> buffer.putInt((int) value);
                case LONG, UNSIGNED_LONG -> buffer.putLong((long) value);
                case FLOAT -> buffer.putFloat((float) value);
                default -> buffer.putDouble(value);
            }
        }
        return buffer.array();
    }

    /**
     * Builds the text of points on the x axis: the header and the coordinates.
     *
     * @param count number of points.
     * @return text.
     */
    private static String points(final int count) {
        final var text = new StringBuilder("POINTS ").append(count).append(" float\n");
        for (var i = 0; i < count; i++) {
            text.append(i).append(" 0 0\n");
        }
        return text.toString();
    }

    /**
     * Builds the coordinates of points on the x axis.
     *
     * @param count number of points.
     * @return coordinates.
     */
    private static float[] pointsArray(final int count) {
        final var result = new float[count * 3];
        for (var i = 0; i < count; i++) {
            result[i * 3] = i;
        }
        return result;
    }

    /**
     * Reads the floats of an array.
     *
     * @param array array.
     * @return values.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static float[] floats(final StagedArray array) throws IOException, GeometryDataException {
        array.staging().openFileAccess();
        return array.staging().readFloats(array.offset(), (int) (array.count() * array.components()));
    }

    /**
     * Reads the bytes of an array.
     *
     * @param array array.
     * @return values.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static short[] bytes(final StagedArray array) throws IOException, GeometryDataException {
        array.staging().openFileAccess();
        return array.staging().readBytes(array.offset(), (int) (array.count() * array.components()));
    }

    /**
     * Reads the corners of all the primitives of a type.
     *
     * @param mesh mesh.
     * @param type type of primitive.
     * @return indices of the corners, in order.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static int[] primitives(final StagedMesh<Integer> mesh, final PrimitiveType type)
            throws IOException, GeometryDataException {
        final var result = new ArrayList<Integer>();
        mesh.getPrimitives().openFileAccess();
        for (final var group : mesh.getGroups()) {
            if (group.type() != type) {
                continue;
            }
            for (var b = 0; b < group.positions().length; b++) {
                for (final var value : mesh.getPrimitives().readInts(group.positions()[b], Integer.BYTES,
                        group.counts()[b] * type.getCorners())) {
                    result.add(value);
                }
            }
        }
        assertFalse(result.size() % type.getCorners() != 0);
        return result.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Stream that gives one byte for each read.
     */
    private static final class OneByteStream extends ByteArrayInputStream {

        /**
         * Constructor.
         *
         * @param data bytes of the stream.
         */
        OneByteStream(final byte[] data) {
            super(data);
        }

        @Override
        public synchronized int read(final byte[] b, final int off, final int len) {
            return super.read(b, off, Math.min(len, 1));
        }
    }
}
