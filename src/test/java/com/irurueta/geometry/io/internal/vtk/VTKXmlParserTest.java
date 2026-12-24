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
import com.irurueta.geometry.io.internal.core.MeshStager;
import com.irurueta.geometry.io.internal.core.StagedMesh;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveGroup;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveType;
import com.irurueta.geometry.io.internal.core.StagedMesh.StagedArray;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.Deflater;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link VTKXmlParser}, {@link VTKXmlDecoder} and {@link VTKXmlCells}.
 */
class VTKXmlParserTest {

    /**
     * Value that is not an integer.
     */
    private static final double NOT_INTEGER = 1.5;

    /**
     * Offset that does not fit in a signed integer.
     */
    private static final long LARGE_OFFSET = 3_000_000_000L;

    /**
     * Shift that gives the limit of the memory of the stager.
     */
    private static final int LIMIT_SHIFT = 20;

    /**
     * Shift that gives the declared size of a block over the limit.
     */
    private static final int HUGE_SHIFT = 27;

    /**
     * Tolerance to compare floats.
     */
    private static final float TOLERANCE = 1e-5f;

    /**
     * Length of the head of a sample, which is cut at every byte.
     */
    private static final int CUT_MARKUP = 1200;

    /**
     * Distance between the cuts of the rest of a sample.
     */
    private static final int CUT_STEP = 7;

    /**
     * Expected value of the largest unsigned 64-bit integer as a float.
     */
    private static final float MAX_UNSIGNED = 1.8446744073709552E19f;

    /**
     * Tolerance to compare the largest unsigned 64-bit integer as a float.
     */
    private static final float MAX_UNSIGNED_TOLERANCE = 1e13f;

    /**
     * Value that corrupts bytes.
     */
    private static final byte CORRUPTION = 0x5a;

    /**
     * Number of values of the large array, the modulus of its values and the size of its blocks, as a shift.
     */
    private static final int VALUE_MODULUS = 100;

    /**
     * Shift that gives the size of the blocks of the large array.
     */
    private static final int LARGE_BLOCK_SHIFT = 12;

    /**
     * Interval of the characters of the base64 text after which a line break is inserted.
     */
    private static final int LINE_LENGTH = 7;

    /**
     * Size of the buffer of the compressor of the tests.
     */
    private static final int DEFLATE_BUFFER = 256;

    /**
     * Size of the header of the compressed array of normals: 3 values and the 3 compressed sizes.
     */
    private static final int HEADER_BYTES = 24;

    /**
     * Limit of the memory of the stager.
     */
    private static final long LIMIT = 1L << LIMIT_SHIFT;

    /**
     * Size of the blocks of compressed data, so that the arrays have several blocks and a partial one.
     */
    private static final int BLOCK_SIZE = 16;

    /**
     * Positions of the square of the tests.
     */
    private static final float[] POSITIONS = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Normals of the square of the tests.
     */
    private static final float[] NORMALS = {0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1};

    /**
     * Colors of the square of the tests.
     */
    private static final short[] COLORS = {255, 0, 0, 0, 255, 0, 0, 0, 255, 10, 20, 30};

    /**
     * Heights of the square of the tests.
     */
    private static final float[] HEIGHTS = {0.5f, 1.5f, 2.5f, 3.5f};

    /**
     * Connectivity of the two triangles of the square.
     */
    private static final double[] CONNECTIVITY = {0, 1, 2, 0, 2, 3};

    /**
     * Offsets of the two triangles of the square.
     */
    private static final double[] OFFSETS = {3, 6};

    /**
     * Corners of the two triangles of the square.
     */
    private static final int[] TRIANGLES = {0, 1, 2, 0, 2, 3};

    /**
     * Number of components of positions and normals.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of points of the square.
     */
    private static final int SQUARE_POINTS = 4;

    /**
     * Number of triangles of the sphere samples.
     */
    private static final int SPHERE_TRIANGLES = 64;

    /**
     * Number of points of the sphere samples.
     */
    private static final int SPHERE_POINTS = 34;

    /**
     * Value of the floats whose bytes are all a less-than character.
     */
    private static final float LESS_THAN_FLOAT = Float.intBitsToFloat(0x3c3c3c3c);

    /**
     * Declared size of a block over the limit.
     */
    private static final int HUGE_BLOCK = 1 << HUGE_SHIFT;

    /**
     * Folder for the files of the tests.
     */
    @TempDir
    private Path folder;

    /**
     * Meshes to be closed after each test.
     */
    private final List<StagedMesh<Integer>> opened = new ArrayList<>();

    /**
     * Closes the meshes of the test.
     */
    @AfterEach
    void closeMeshes() {
        for (final var mesh : opened) {
            mesh.close();
        }
        opened.clear();
    }

    /**
     * Checks every combination of format, encoding, compression, header type and byte order.
     *
     * @param vtp file to be read.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @ParameterizedTest
    @MethodSource("combinations")
    void read_whenAnyCombination_readsSquare(final Vtp vtp) throws IOException, GeometryDataException {
        final var meshes = read(vtp.build());
        assertSquare(meshes);
    }

    /**
     * Checks that the samples written by VTK in every format give the same sphere.
     *
     * @param name name of the file.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"vtk/vtk-sphere-ascii.vtp", "vtk/vtk-sphere-raw-uncompressed.vtp",
            "vtk/vtk-sphere-base64-zlib.vtp",
            "vtk/vtk-sphere-appended-raw.vtp"})
    void read_whenSampleOfVtk_readsSphere(final String name) throws IOException, GeometryDataException {
        final var meshes = read(TestFiles.get(name));
        assertEquals(1, meshes.size());
        final var mesh = meshes.get(0);
        assertEquals(SPHERE_POINTS, mesh.getPositions().count());
        assertEquals(SPHERE_POINTS, mesh.getNormals().count());
        assertEquals(SPHERE_POINTS, mesh.getColors().count());
        assertEquals(SPHERE_TRIANGLES, count(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that elements that the parser does not know, with children and text, are skipped inside the containers
     * of the samples and that the sphere does not change.
     *
     * @param name name of the file.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"vtk/vtk-sphere-ascii.vtp", "vtk/vtk-sphere-base64-zlib.vtp",
            "vtk/vtk-sphere-appended-raw.vtp"})
    void read_whenUnknownElementsAreInContainers_readsSphere(final String name)
            throws IOException, GeometryDataException {
        final var original = Files.readString(TestFiles.get(name).toPath(), StandardCharsets.ISO_8859_1);
        final var modified = original.replaceAll(
                "<(VTKFile|PolyData|Piece|PointData|CellData|Points|Verts|Lines|Strips|Polys)(\\s[^<>]*[^/<>])?>",
                "$0<Unknown a=\"1\">text<Deep/></Unknown>");
        assertTrue(modified.length() > original.length());
        final var meshes = read(modified.getBytes(StandardCharsets.ISO_8859_1));
        assertEquals(1, meshes.size());
        final var mesh = meshes.get(0);
        assertEquals(SPHERE_POINTS, mesh.getPositions().count());
        assertEquals(SPHERE_TRIANGLES, count(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that a sample cut at some bytes (at every one in the markup, and at steps in the data) is either read or
     * a {@link GeometryDataException}, never another exception.
     *
     * @param name name of the file.
     * @throws IOException if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"vtk/vtk-sphere-ascii.vtp", "vtk/vtk-sphere-base64-zlib.vtp",
            "vtk/vtk-sphere-appended-raw.vtp",
            "vtk/vtk-sphere-raw-uncompressed.vtp"})
    void read_whenSampleIsCut_readsItOrThrowsGeometryDataException(final String name) throws IOException {
        final var data = Files.readAllBytes(TestFiles.get(name).toPath());
        var failures = 0;
        for (var length = 0; length < data.length; length += length < CUT_MARKUP ? 1 : CUT_STEP) {
            try {
                read(Arrays.copyOf(data, length));
            } catch (final GeometryDataException e) {
                failures++;
            }
        }
        assertTrue(failures > CUT_MARKUP);
    }

    /**
     * Checks that all the samples have the same coordinates.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenSamplesOfVtk_givesSamePositions() throws IOException, GeometryDataException {
        final var ascii = floats(read(TestFiles.get("vtk/vtk-sphere-ascii.vtp")).get(0).getPositions());
        final var zlib = floats(read(TestFiles.get("vtk/vtk-sphere-base64-zlib.vtp")).get(0).getPositions());
        final var raw = floats(read(TestFiles.get("vtk/vtk-sphere-appended-raw.vtp")).get(0).getPositions());
        assertArrayEquals(ascii, zlib, TOLERANCE);
        assertArrayEquals(ascii, raw, TOLERANCE);
    }

    /**
     * Checks that each piece is a mesh of its own.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenSeveralPieces_returnsOneMeshForEach() throws IOException, GeometryDataException {
        for (final var storage : Storage.values()) {
            final var vtp = new Vtp(storage);
            addSquare(vtp.piece());
            final var second = vtp.piece();
            second.add("Points", "Points", "Float32", XYZ, new double[]{5, 5, 5, 6, 6, 6, 7, 7, 7});
            second.add("Polys", "connectivity", "Int32", 1, new double[]{0, 1, 2});
            second.add("Polys", "offsets", "Int32", 1, new double[]{3});
            final var meshes = read(vtp.build());
            assertEquals(2, meshes.size(), storage.name());
            assertArrayEquals(POSITIONS, floats(meshes.get(0).getPositions()), 0.0f);
            assertArrayEquals(new float[]{5, 5, 5, 6, 6, 6, 7, 7, 7}, floats(meshes.get(1).getPositions()), 0.0f);
            assertArrayEquals(new int[]{0, 1, 2}, triangles(meshes.get(1)), storage.name());
        }
    }

    /**
     * Checks that a piece without points is skipped and empty cells are accepted.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenEmptyArrays_skipsPiece() throws IOException, GeometryDataException {
        for (final var storage : Storage.values()) {
            final var vtp = new Vtp(storage);
            final var empty = vtp.piece();
            empty.add("Points", "Points", "Float32", XYZ);
            empty.add("Polys", "connectivity", "Int32", 1);
            empty.add("Polys", "offsets", "Int32", 1);
            addSquare(vtp.piece());
            final var meshes = read(vtp.build());
            assertEquals(1, meshes.size(), storage.name());
            assertSquare(meshes);
        }
    }

    /**
     * Checks that points are returned when there are no cells.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenNoCells_returnsPoints() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.piece().add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        final var mesh = read(vtp.build()).get(0);
        assertEquals(1, mesh.getGroups().size());
        assertEquals(PrimitiveType.POINT, mesh.getGroups().get(0).type());
        assertArrayEquals(new int[]{0, 1, 2}, ints(mesh, mesh.getGroups().get(0)));
    }

    /**
     * Checks that points that no cell uses are dropped when there are cells.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenCellsDoNotUseAllPoints_onlyReturnsCells() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3});
        piece.add("Polys", "connectivity", "Int32", 1, new double[]{0, 1, 2});
        piece.add("Polys", "offsets", "Int32", 1, new double[]{3});
        final var mesh = read(vtp.build()).get(0);
        assertEquals(1, mesh.getGroups().size());
        assertEquals(PrimitiveType.TRIANGLE, mesh.getGroups().get(0).type());
    }

    /**
     * Checks vertices, poly-lines, strips and polygons of every size.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenEveryKindOfCell_mapsPrimitives() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ,
                new double[]{0, 0, 0, 1, 0, 0, 2, 0, 0, 3, 0, 0, 4, 0, 0, 5, 0, 0});
        piece.add("Verts", "connectivity", "Int32", 1, new double[]{0, 1});
        piece.add("Verts", "offsets", "Int32", 1, new double[]{1, 2});
        piece.add("Lines", "connectivity", "Int32", 1, new double[]{0, 1, 2, 3});
        piece.add("Lines", "offsets", "Int32", 1, new double[]{4});
        piece.add("Strips", "connectivity", "Int32", 1, new double[]{0, 1, 2, 3, 4});
        piece.add("Strips", "offsets", "Int32", 1, new double[]{5});
        piece.add("Polys", "connectivity", "Int32", 1, new double[]{5, 4, 3, 2, 1, 0});
        piece.add("Polys", "offsets", "Int32", 1, new double[]{1, 3, 6});
        final var mesh = read(vtp.build()).get(0);
        assertEquals(2 + 1, count(mesh, PrimitiveType.POINT));
        assertEquals(3 + 1, count(mesh, PrimitiveType.LINE));
        assertEquals(3 + 1, count(mesh, PrimitiveType.TRIANGLE));
    }

    /**
     * Checks the winding of the triangles of a strip, which alternates.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenStrip_alternatesWinding() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 0, 0, 2, 0, 0, 3, 0, 0});
        piece.add("Strips", "connectivity", "Int32", 1, new double[]{0, 1, 2, 3});
        piece.add("Strips", "offsets", "Int32", 1, new double[]{4});
        final var mesh = read(vtp.build()).get(0);
        assertArrayEquals(new int[]{0, 1, 2, 2, 1, 3}, triangles(mesh));
    }

    /**
     * Checks that poly-lines give a segment between each pair of consecutive points.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenLines_givesSegments() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 0, 0, 2, 0, 0});
        piece.add("Lines", "connectivity", "Int32", 1, new double[]{0, 1, 2});
        piece.add("Lines", "offsets", "Int32", 1, new double[]{3});
        final var mesh = read(vtp.build()).get(0);
        assertEquals(1, mesh.getGroups().size());
        assertEquals(PrimitiveType.LINE, mesh.getGroups().get(0).type());
        assertArrayEquals(new int[]{0, 1, 1, 2}, ints(mesh, mesh.getGroups().get(0)));
    }

    /**
     * Checks that vertices, a polygon of one corner and another of two give points and a line.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenDegeneratePolygons_givesPointsAndLines() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 0, 0, 2, 0, 0});
        piece.add("Verts", "connectivity", "Int32", 1, new double[]{2});
        piece.add("Verts", "offsets", "Int32", 1, new double[]{1});
        piece.add("Polys", "connectivity", "Int32", 1, new double[]{0, 0, 1});
        piece.add("Polys", "offsets", "Int32", 1, new double[]{1, 3});
        final var mesh = read(vtp.build()).get(0);
        assertEquals(2, count(mesh, PrimitiveType.POINT));
        assertEquals(1, count(mesh, PrimitiveType.LINE));
    }

    /**
     * Checks that offsets that come before the connectivity, with a leading zero, are combined with it.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenOffsetsBeforeConnectivity_readsCells() throws IOException, GeometryDataException {
        for (final var storage : Storage.values()) {
            final var vtp = new Vtp(storage);
            final var piece = vtp.piece();
            piece.add("Points", "Points", "Float32", XYZ, POSITIONS);
            piece.add("Polys", "offsets", "Int32", 1, new double[]{0, 3, 6});
            piece.add("Polys", "connectivity", "Int32", 1, CONNECTIVITY);
            final var mesh = read(vtp.build()).get(0);
            assertArrayEquals(TRIANGLES, triangles(mesh), storage.name());
        }
    }

    /**
     * Checks that a leading zero offset after the connectivity is accepted.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenOffsetsHaveLeadingZero_readsCells() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, POSITIONS);
        piece.add("Polys", "connectivity", "Int32", 1, CONNECTIVITY);
        piece.add("Polys", "offsets", "Int32", 1, new double[]{0, 3, 6});
        assertArrayEquals(TRIANGLES, triangles(read(vtp.build()).get(0)));
    }

    /**
     * Checks that raw data that contains less-than characters, even the start of the appended data element, is read.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenBinaryDataContainsLessThan_readsIt() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        final var piece = vtp.piece();
        addSquare(piece);
        piece.add("PointData", "tricky", "Float32", 1,
                new double[]{LESS_THAN_FLOAT, LESS_THAN_FLOAT, LESS_THAN_FLOAT, LESS_THAN_FLOAT});
        piece.add("PointData", "text", "UInt8", 1, new double[]{'<', 'A', 'p', 'p'});
        final var meshes = read(vtp.build());
        final var attributes = meshes.get(0).getAttributes();
        final var tricky = attributes.stream().filter(a -> "tricky".equals(a.name())).findFirst().orElseThrow();
        assertEquals(LESS_THAN_FLOAT, floats(tricky)[0], 0.0f);
        assertArrayEquals(TRIANGLES, triangles(meshes.get(0)));
    }

    /**
     * Checks every numeric type for the points, the connectivity and the attributes.
     *
     * @param type  name of the type.
     * @param order byte order.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @ParameterizedTest
    @MethodSource("types")
    void read_whenAnyType_convertsValues(final String type, final ByteOrder order) throws IOException,
            GeometryDataException {
        for (final var storage : new Storage[]{Storage.INLINE, Storage.APPENDED_RAW, Storage.ASCII}) {
            final var vtp = new Vtp(storage);
            vtp.order = order;
            final var piece = vtp.piece();
            piece.add("Points", "Points", type.startsWith("Float") ? type : "Float32", XYZ, POSITIONS);
            piece.add("Polys", "connectivity", type.startsWith("Float") ? "Int32" : type, 1, CONNECTIVITY);
            piece.add("Polys", "offsets", type.startsWith("Float") ? "Int64" : type, 1, OFFSETS);
            piece.add("PointData", "values", type, 1, new double[]{1, 2, 3, 4});
            final var mesh = read(vtp.build()).get(0);
            assertArrayEquals(TRIANGLES, triangles(mesh), type + " " + storage);
            assertArrayEquals(new float[]{1, 2, 3, 4}, floats(mesh.getAttributes().get(0)), 0.0f, type);
        }
    }

    /**
     * Checks points of double precision.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenDoublePoints_convertsToFloat() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.APPENDED_BASE64);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float64", XYZ, new double[]{0.5, 1.5, -2.5, 3, 4, 5, 6, 7, 8});
        final var mesh = read(vtp.build()).get(0);
        assertArrayEquals(new float[]{0.5f, 1.5f, -2.5f, 3, 4, 5, 6, 7, 8}, floats(mesh.getPositions()), 0.0f);
    }

    /**
     * Checks that unsigned 64-bit values above the range of a long are converted.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenHugeUnsigned64_convertsToFloat() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        final var piece = vtp.piece();
        addSquare(piece);
        piece.add("PointData", "big", "UInt64", 1, new double[]{-1.0, 1, 2, 3});
        final var mesh = read(vtp.build()).get(0);
        final var big = mesh.getAttributes().stream().filter(a -> "big".equals(a.name())).findFirst().orElseThrow();
        assertEquals(MAX_UNSIGNED, floats(big)[0], MAX_UNSIGNED_TOLERANCE);
    }

    /**
     * Checks texture coordinates (only the first two components), colors by name and unsupported arrays.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenPointData_mapsArrays() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.pointDataAttributes = "TCoords=\"uv\"";
        piece.add("Points", "Points", "Float32", XYZ, POSITIONS);
        piece.add("Polys", "connectivity", "Int32", 1, CONNECTIVITY);
        piece.add("Polys", "offsets", "Int32", 1, OFFSETS);
        piece.add("PointData", "uv", "Float32", XYZ, new double[]{0, 1, 9, 0.5f, 0.25f, 9, 1, 1, 9, 2, 2, 9});
        piece.add("PointData", "Colors", "UInt8", RGBA,
                new double[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16});
        piece.add("PointData", "labels", "String", 1, new double[]{1, 2, 3, 4});
        piece.add("PointData", "vec", "Float32", XYZ, new double[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});
        piece.add("PointData", "vec", "Float32", XYZ, new double[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});
        piece.add("CellData", "cells", "Float32", 1, new double[]{1, 2});
        final var mesh = read(vtp.build()).get(0);
        assertArrayEquals(new float[]{0, 1, 0.5f, 0.25f, 1, 1, 2, 2}, floats(mesh.getTextureCoordinates()), 0.0f);
        assertEquals(RGBA, mesh.getColors().components());
        assertArrayEquals(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16},
                bytes(mesh.getColors()));
        assertEquals(1, mesh.getAttributes().size());
        assertEquals("vec", mesh.getAttributes().get(0).name());
        assertEquals(XYZ, mesh.getAttributes().get(0).components());
    }

    /**
     * Checks that the active scalars of bytes with 3 components are the colors.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenActiveScalarsAreBytes_areColors() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.pointDataAttributes = "Scalars=\"paint\"";
        piece.add("Points", "Points", "Float32", XYZ, POSITIONS);
        piece.add("PointData", "paint", "UInt8", XYZ, new double[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});
        final var mesh = read(vtp.build()).get(0);
        assertEquals(XYZ, mesh.getColors().components());
        assertTrue(mesh.getAttributes().stream().noneMatch(a -> "paint".equals(a.name())));
    }

    /**
     * Checks that arrays without name get a generated one and that a second array of bytes becomes an attribute.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenArrayHasNoName_generatesOne() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        addSquare(piece);
        piece.add("PointData", null, "Float32", 1, HEIGHTS);
        final var mesh = read(vtp.build()).get(0);
        assertTrue(mesh.getAttributes().stream().anyMatch(a -> a.name().startsWith("array")));
    }

    /**
     * Checks that another compressor is a geometry data exception that names it.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenOtherCompressor_throwsNamingIt() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.compressorAttribute = "vtkLZ4DataCompressor";
        addSquare(vtp.piece());
        final var e = assertThrows(GeometryDataException.class, () -> read(vtp.build()));
        assertTrue(e.getMessage().contains("vtkLZ4DataCompressor"));
    }

    /**
     * Checks that another data set is a geometry data exception that names it.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenOtherDataSet_throwsNamingIt() throws IOException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.rootType = "UnstructuredGrid";
        addSquare(vtp.piece());
        final var e = assertThrows(GeometryDataException.class, () -> read(vtp.build()));
        assertTrue(e.getMessage().contains("UnstructuredGrid"));
    }

    /**
     * Checks that a header type or a byte order that is not known is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenUnknownHeaderTypeOrByteOrder_throws() throws IOException {
        final var header = new Vtp(Storage.INLINE);
        header.headerTypeAttribute = "UInt16";
        addSquare(header.piece());
        assertThrows(GeometryDataException.class, () -> read(header.build()));
        final var order = new Vtp(Storage.INLINE);
        order.byteOrderAttribute = "Middle";
        addSquare(order.piece());
        assertThrows(GeometryDataException.class, () -> read(order.build()));
    }

    /**
     * Checks that the byte order and the header type default to little endian and 32 bits.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenAttributesMissing_usesDefaults() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.byteOrderAttribute = "";
        vtp.headerTypeAttribute = "";
        addSquare(vtp.piece());
        assertSquare(read(vtp.build()));
    }

    /**
     * Checks that corrupted compressed data is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenCompressedDataCorrupted_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.compressed = true;
        vtp.blockSize = BLOCK_SIZE;
        addSquare(vtp.piece());
        final var bytes = vtp.build();
        final var start = indexOf(bytes, "_") + 1;
        for (var i = 0; i < BLOCK_SIZE; i++) {
            bytes[start + HEADER_BYTES + i] ^= CORRUPTION;
        }
        assertThrows(GeometryDataException.class, () -> read(bytes));
    }

    /**
     * Checks that corrupted compressed data in base64 is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenInlineCompressedDataCorrupted_throws() throws IOException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.compressed = true;
        vtp.blockSize = BLOCK_SIZE;
        vtp.corruptBlocks = true;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that a file that ends inside the appended data is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenAppendedDataTruncated_throws() throws IOException {
        for (final var storage : new Storage[]{Storage.APPENDED_RAW, Storage.APPENDED_BASE64}) {
            for (final var compressed : new boolean[]{false, true}) {
                final var vtp = new Vtp(storage);
                vtp.compressed = compressed;
                vtp.blockSize = BLOCK_SIZE;
                addSquare(vtp.piece());
                final var bytes = vtp.build();
                final var cut = new byte[bytes.length - 60];
                System.arraycopy(bytes, 0, cut, 0, cut.length);
                assertThrows(GeometryDataException.class, () -> read(cut), storage + " " + compressed);
            }
        }
    }

    /**
     * Checks that inline binary data that is cut is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenInlineDataTruncated_throws() throws IOException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.sizeDelta = SQUARE_POINTS * Float.BYTES * 3;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that a declared size that is not a multiple of the size of the type is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenSizeNotMultipleOfType_throws() throws IOException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.sizeDelta = 1;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that a declared size that runs into the next array gives an array with the wrong number of tuples.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenSizeLargerThanArray_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.sizeDelta = Float.BYTES * 3;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that blocks that inflate to another size than the declared one are a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenBlockSizeDoesNotMatch_throws() throws IOException {
        for (final var delta : new int[]{-4, 4}) {
            final var vtp = new Vtp(Storage.APPENDED_RAW);
            vtp.compressed = true;
            vtp.blockSize = BLOCK_SIZE;
            vtp.blockSizeDelta = delta;
            addSquare(vtp.piece());
            assertThrows(GeometryDataException.class, () -> read(vtp.build()), "delta " + delta);
        }
    }

    /**
     * Checks that a block over the limit is a geometry data exception without allocating it.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenBlockOverLimit_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.compressed = true;
        vtp.blockSize = BLOCK_SIZE;
        vtp.blockSizeDelta = HUGE_BLOCK;
        addSquare(vtp.piece());
        final var e = assertThrows(GeometryDataException.class, () -> read(vtp.build()));
        assertTrue(e.getMessage().contains("limit"));
    }

    /**
     * Checks that a compressed size over the limit is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenCompressedSizeOverLimit_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.compressed = true;
        vtp.blockSize = BLOCK_SIZE;
        vtp.compressedSizeOverride = HUGE_BLOCK;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that a header with too many blocks, or a last block that is larger than the others, is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenBlockHeaderInvalid_throws() throws IOException {
        final var many = new Vtp(Storage.APPENDED_RAW);
        many.compressed = true;
        many.blockSize = BLOCK_SIZE;
        many.blockCountOverride = Integer.MAX_VALUE;
        addSquare(many.piece());
        assertThrows(GeometryDataException.class, () -> read(many.build()));
        final var last = new Vtp(Storage.APPENDED_RAW);
        last.compressed = true;
        last.blockSize = BLOCK_SIZE;
        last.lastSizeOverride = BLOCK_SIZE + 1;
        addSquare(last.piece());
        assertThrows(GeometryDataException.class, () -> read(last.build()));
        final var zero = new Vtp(Storage.APPENDED_RAW);
        zero.compressed = true;
        zero.blockSize = BLOCK_SIZE;
        zero.blockSizeOverride = 0;
        addSquare(zero.piece());
        assertThrows(GeometryDataException.class, () -> read(zero.build()));
    }

    /**
     * Checks that a header value that is negative as a long is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenHeaderValueTooLarge_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.longHeader = true;
        vtp.sizeOverride = -1L;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that a block that has more data after the end of the compressed stream is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenBlockHasNoData_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.compressed = true;
        vtp.blockSize = BLOCK_SIZE;
        vtp.emptyBlocks = true;
        addSquare(vtp.piece());
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that an array with a number of tuples that is not the number of points is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenArrayLengthDoesNotMatchPoints_throws() throws IOException {
        final var declared = new Vtp(Storage.INLINE);
        addSquare(declared.piece()).declaredPoints = SQUARE_POINTS + 1;
        assertThrows(GeometryDataException.class, () -> read(declared.build()));
        final var shorter = new Vtp(Storage.INLINE);
        final var piece = shorter.piece();
        addSquare(piece);
        piece.add("PointData", "short", "Float32", 1, new double[]{1, 2});
        piece.declaredPoints = -1;
        assertThrows(GeometryDataException.class, () -> read(shorter.build()));
    }

    /**
     * Checks that a tuple cut in the middle is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenArrayEndsInsideTuple_throws() throws IOException {
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1});
        piece.declaredPoints = -1;
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that points with another number of components than 3 are rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenPointsHaveTwoComponents_throws() throws IOException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.piece().add("Points", "Points", "Float32", 2, new double[]{0, 0, 1, 1});
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
    }

    /**
     * Checks that points of a type that is not numeric are rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenPointsOfUnknownType_throws() throws IOException {
        final var vtp = new Vtp(Storage.ASCII);
        vtp.piece().add("Points", "Points", "Float16", XYZ, new double[]{0, 0, 0});
        final var e = assertThrows(GeometryDataException.class, () -> read(vtp.build()));
        assertTrue(e.getMessage().contains("Float16"));
    }

    /**
     * Checks that connectivity of a type that is not numeric is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenConnectivityOfUnknownType_throws() throws IOException {
        final var vtp = new Vtp(Storage.ASCII);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        piece.add("Polys", "connectivity", "String", 1, new double[]{0, 1, 2});
        assertThrows(GeometryDataException.class, () -> read(vtp.build()));
        final var offsets = new Vtp(Storage.ASCII);
        final var second = offsets.piece();
        second.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        second.add("Polys", "offsets", "String", 1, new double[]{3});
        assertThrows(GeometryDataException.class, () -> read(offsets.build()));
    }

    /**
     * Checks the cells that are not consistent.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenCellsInconsistent_throws() throws IOException {
        final var cases = new double[][][]{
                {{0, 1, 2}, {2}},
                {{0, 1, 2}, {4}},
                {{0, 1, 2}, {3, 2}},
                {{0, 1, 2}, {1.5}},
                {{0, 1, 2}, {-3}},
                {{0, 1, 2, 3}, {3}},
                {{0, 1, 9}, {3}},
        };
        for (final var storage : new Storage[]{Storage.INLINE, Storage.ASCII}) {
            for (final var offsetsFirst : new boolean[]{false, true}) {
                for (final var c : cases) {
                    final var vtp = new Vtp(storage);
                    final var piece = vtp.piece();
                    piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
                    if (offsetsFirst) {
                        piece.add("Polys", "offsets", "Int32", 1, c[1]);
                        piece.add("Polys", "connectivity", "Int32", 1, c[0]);
                    } else {
                        piece.add("Polys", "connectivity", "Int32", 1, c[0]);
                        piece.add("Polys", "offsets", "Int32", 1, c[1]);
                    }
                    assertThrows(GeometryDataException.class, () -> read(vtp.build()),
                            storage + " " + offsetsFirst + " " + java.util.Arrays.deepToString(c));
                }
            }
        }
    }

    /**
     * Checks that connectivity without offsets, or offsets without connectivity, is rejected, and that duplicated
     * arrays are too.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenCellsMissingAnArray_throws() throws IOException {
        final var connectivity = new Vtp(Storage.INLINE);
        var piece = connectivity.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        piece.add("Polys", "connectivity", "Int32", 1, new double[]{0, 1, 2});
        assertThrows(GeometryDataException.class, () -> read(connectivity.build()));
        final var offsets = new Vtp(Storage.INLINE);
        piece = offsets.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        piece.add("Polys", "offsets", "Int32", 1, new double[]{3});
        assertThrows(GeometryDataException.class, () -> read(offsets.build()));
        final var twice = new Vtp(Storage.INLINE);
        piece = twice.piece();
        piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
        piece.add("Polys", "connectivity", "Int32", 1, new double[]{0, 1, 2});
        piece.add("Polys", "connectivity", "Int32", 1, new double[]{0, 1, 2});
        assertThrows(GeometryDataException.class, () -> read(twice.build()));
    }

    /**
     * Checks that a cell of more corners than the limit is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenCellTooLarge_throws() throws IOException {
        final var count = VTKXmlCells.MAX_CELL_CORNERS + 1;
        final var ones = new double[count];
        for (final var offsetsFirst : new boolean[]{false, true}) {
            final var vtp = new Vtp(Storage.APPENDED_RAW);
            final var piece = vtp.piece();
            piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
            if (offsetsFirst) {
                piece.add("Polys", "offsets", "Int32", 1, count);
                piece.add("Polys", "connectivity", "Int32", 1, ones);
            } else {
                piece.add("Polys", "connectivity", "Int32", 1, ones);
                piece.add("Polys", "offsets", "Int32", 1, count);
            }
            assertThrows(GeometryDataException.class, () -> read(vtp.build()), "offsets first " + offsetsFirst);
        }
    }

    /**
     * Checks that offsets beyond the range of an integer are accepted: the file is only rejected because its
     * connectivity is shorter than what they declare.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenOffsetsExceedIntegerRange_acceptsThemAndChecksConnectivity() throws IOException {
        for (final var offsetsFirst : new boolean[]{false, true}) {
            final var vtp = new Vtp(Storage.APPENDED_RAW);
            final var piece = vtp.piece();
            piece.add("Points", "Points", "Float32", XYZ, new double[]{0, 0, 0, 1, 1, 1, 2, 2, 2});
            if (offsetsFirst) {
                piece.add("Polys", "offsets", "Int64", 1, new double[]{LARGE_OFFSET});
                piece.add("Polys", "connectivity", "Int64", 1, new double[]{0, 1, 2});
            } else {
                piece.add("Polys", "connectivity", "Int64", 1, new double[]{0, 1, 2});
                piece.add("Polys", "offsets", "Int64", 1, new double[]{LARGE_OFFSET});
            }

            final var e = assertThrows(GeometryDataException.class, () -> read(vtp.build()));

            final var expected = offsetsFirst ? "beyond their connectivity" : "invalid offset " + LARGE_OFFSET;
            assertTrue(e.getMessage().contains(expected), e.getMessage());
        }
    }

    /**
     * Checks that staged offsets keep their 64 bits: a truncated one would be seen as lower than zero.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    @SuppressWarnings("unchecked")
    void offsets_whenStagedOffsetsExceedIntegerRange_keepsThem() throws IOException, GeometryDataException {
        final var stager = (MeshStager<Integer>) mock(MeshStager.class);
        try (var cells = new VTKXmlCells(VTKXmlCells.Kind.POLYS, stager)) {
            final var offsets = cells.offsets();
            offsets.value(LARGE_OFFSET);
            offsets.end();

            final var connectivity = cells.connectivity();
            connectivity.value(0);

            final var e = assertThrows(GeometryDataException.class, connectivity::end);
            assertTrue(e.getMessage().contains("beyond their connectivity"), e.getMessage());
        }
    }

    /**
     * Checks that an offset that is not an integer is rejected.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    @SuppressWarnings("unchecked")
    void offsets_whenValueNotValid_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var stager = (MeshStager<Integer>) mock(MeshStager.class);
        try (var cells = new VTKXmlCells(VTKXmlCells.Kind.POLYS, stager)) {
            final var offsets = cells.offsets();

            assertThrows(GeometryDataException.class, () -> offsets.value(-1));
            assertThrows(GeometryDataException.class, () -> offsets.value(NOT_INTEGER));
            assertThrows(GeometryDataException.class, () -> offsets.value(Double.MAX_VALUE));
        }
    }

    /**
     * Checks that an index of a point that does not fit in an integer is rejected.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    @SuppressWarnings("unchecked")
    void connectivity_whenIndexNotValid_throwsGeometryDataException() throws IOException, GeometryDataException {
        final var stager = (MeshStager<Integer>) mock(MeshStager.class);
        try (var cells = new VTKXmlCells(VTKXmlCells.Kind.POLYS, stager)) {
            final var connectivity = cells.connectivity();

            assertThrows(GeometryDataException.class, () -> connectivity.value(-1));
            assertThrows(GeometryDataException.class, () -> connectivity.value(NOT_INTEGER));
            assertThrows(GeometryDataException.class, () -> connectivity.value(LARGE_OFFSET));
        }
    }

    /**
     * Checks that a large polygon is read.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenLargePolygon_triangulatesIt() throws IOException, GeometryDataException {
        final var corners = 100;
        final var points = new double[corners * 3];
        final var connectivity = new double[corners];
        for (var i = 0; i < corners; i++) {
            final var angle = 2 * Math.PI * i / corners;
            points[3 * i] = Math.cos(angle);
            points[3 * i + 1] = Math.sin(angle);
            connectivity[i] = i;
        }
        final var vtp = new Vtp(Storage.INLINE);
        final var piece = vtp.piece();
        piece.add("Points", "Points", "Float64", XYZ, points);
        piece.add("Polys", "connectivity", "Int32", 1, connectivity);
        piece.add("Polys", "offsets", "Int32", 1, corners);
        assertEquals(corners - 2, count(read(vtp.build()).get(0), PrimitiveType.TRIANGLE));
    }

    /**
     * Checks that a file without appended data that has an appended array is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenAppendedArrayWithoutAppendedData_throws() throws IOException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.omitAppendedData = true;
        addSquare(vtp.piece());
        final var e = assertThrows(GeometryDataException.class, () -> read(vtp.build()));
        assertTrue(e.getMessage().contains("AppendedData"));
    }

    /**
     * Checks that an offset that is not valid is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenOffsetInvalid_throws() throws IOException {
        for (final var offset : new String[]{"x", "-4", "999999"}) {
            final var vtp = new Vtp(Storage.APPENDED_RAW);
            vtp.offsetOverride = offset;
            addSquare(vtp.piece());
            assertThrows(GeometryDataException.class, () -> read(vtp.build()), offset);
        }
    }

    /**
     * Checks that base64 text with a character that is not valid, or an impossible length, is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenBase64Invalid_throws() throws IOException {
        final var bad = new Vtp(Storage.INLINE);
        bad.textTransform = text -> "!" + text;
        addSquare(bad.piece());
        assertThrows(GeometryDataException.class, () -> read(bad.build()));
        final var odd = new Vtp(Storage.INLINE);
        odd.textTransform = text -> text.replace("=", "").substring(0, text.replace("=", "").length() - 1)
                + "A";
        addSquare(odd.piece());
        assertThrows(GeometryDataException.class, () -> read(odd.build()));
        final var wide = new Vtp(Storage.INLINE);
        wide.textTransform = text -> "\u00e9" + text;
        addSquare(wide.piece());
        assertThrows(GeometryDataException.class, () -> read(wide.build()));
        final var appended = new Vtp(Storage.APPENDED_BASE64);
        appended.textTransform = text -> "!" + text;
        addSquare(appended.piece());
        assertThrows(GeometryDataException.class, () -> read(appended.build()));
    }

    /**
     * Checks that base64 text with white space, and without padding at the end, is read.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenBase64HasWhitespaceAndNoPadding_readsIt() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.INLINE);
        vtp.separateHeader = false;
        vtp.textTransform = text -> {
            final var stripped = text.replace("=", "");
            final var builder = new StringBuilder("\n   ");
            for (var i = 0; i < stripped.length(); i++) {
                builder.append(stripped.charAt(i));
                if (i % LINE_LENGTH == LINE_LENGTH - 1) {
                    builder.append("\r\n\t ");
                }
            }
            return builder.toString();
        };
        addSquare(vtp.piece());
        assertSquare(read(vtp.build()));
    }

    /**
     * Checks that text split by comments and CDATA is read.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenTextHasCommentsAndCdata_readsIt() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.ASCII);
        vtp.textTransform = text -> "<![CDATA[" + text + "]]><!-- note -->";
        addSquare(vtp.piece());
        assertSquare(read(vtp.build()));
    }

    /**
     * Checks that a nested element does not give text to the array.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenArrayHasNestedInformation_ignoresIt() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.ASCII);
        vtp.nested = "<InformationKey name=\"K\"><Value index=\"0\">99 98</Value></InformationKey>";
        addSquare(vtp.piece());
        assertSquare(read(vtp.build()));
    }

    /**
     * Checks that a long text is read in pieces.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenLargeArray_readsAllValues() throws IOException, GeometryDataException {
        final var count = 40000;
        final var values = new double[count * 3];
        for (var i = 0; i < values.length; i++) {
            values[i] = i % VALUE_MODULUS;
        }
        for (final var storage : Storage.values()) {
            final var vtp = new Vtp(storage);
            vtp.compressed = storage != Storage.ASCII;
            vtp.blockSize = 1 << LARGE_BLOCK_SHIFT;
            vtp.piece().add("Points", "Points", "Float32", XYZ, values);
            final var mesh = read(vtp.build()).get(0);
            assertEquals(count, mesh.getPositions().count(), storage.name());
            assertEquals(count, count(mesh, PrimitiveType.POINT), storage.name());
        }
    }

    /**
     * Checks that a document that is not XML is a geometry data exception.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenNotXml_throws() throws IOException {
        assertThrows(GeometryDataException.class, () -> read("not xml at all".getBytes(StandardCharsets.UTF_8)));
        assertThrows(GeometryDataException.class, () -> read(new byte[0]));
    }

    /**
     * Checks that a DOCTYPE is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenDoctype_throws() throws IOException {
        final var xml = "<?xml version=\"1.0\"?><!DOCTYPE x [<!ENTITY a \"b\">]><VTKFile type=\"PolyData\">"
                + "<PolyData/></VTKFile>";
        assertThrows(GeometryDataException.class, () -> read(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a root element that is not VTKFile, and a file without PolyData, are rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenRootOrPolyDataMissing_throws() throws IOException {
        assertThrows(GeometryDataException.class, () -> read("<root/>".getBytes(StandardCharsets.UTF_8)));
        assertThrows(GeometryDataException.class,
                () -> read("<VTKFile type=\"PolyData\"></VTKFile>".getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a piece with an invalid number of points or components is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenCountsAreNotNumbers_throws() throws IOException {
        final var points = "<VTKFile type=\"PolyData\"><PolyData><Piece NumberOfPoints=\"x\"/></PolyData></VTKFile>";
        assertThrows(GeometryDataException.class, () -> read(points.getBytes(StandardCharsets.UTF_8)));
        for (final var components : new String[]{"y", "0"}) {
            final var xml = "<VTKFile type=\"PolyData\"><PolyData><Piece><Points><DataArray type=\"Float32\" "
                    + "NumberOfComponents=\"" + components + "\" format=\"ascii\">1 2 3</DataArray></Points></Piece>"
                    + "</PolyData></VTKFile>";
            assertThrows(GeometryDataException.class, () -> read(xml.getBytes(StandardCharsets.UTF_8)), components);
        }
    }

    /**
     * Checks that an array whose format is missing or unknown is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenFormatUnknown_throws() throws IOException {
        final var xml = "<VTKFile type=\"PolyData\"><PolyData><Piece><Points><DataArray type=\"Float32\" "
                + "NumberOfComponents=\"3\" format=\"zip\">1 2 3</DataArray></Points></Piece></PolyData></VTKFile>";
        assertThrows(GeometryDataException.class, () -> read(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that numbers that are not valid in an ascii array are rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenAsciiNumberMalformed_throws() throws IOException {
        final var xml = "<VTKFile type=\"PolyData\"><PolyData><Piece><Points><DataArray type=\"Float32\" "
                + "NumberOfComponents=\"3\" format=\"ascii\">1 two 3</DataArray></Points></Piece></PolyData>"
                + "</VTKFile>";
        assertThrows(GeometryDataException.class, () -> read(xml.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a malformed appended data element is rejected.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void read_whenAppendedDataMalformed_throws() throws IOException {
        final var noUnderscore = "<VTKFile type=\"PolyData\"><PolyData/><AppendedData encoding=\"raw\"> abc"
                + "</AppendedData></VTKFile>";
        assertThrows(GeometryDataException.class, () -> read(noUnderscore.getBytes(StandardCharsets.UTF_8)));
        final var noClose = "<VTKFile type=\"PolyData\"><PolyData/><AppendedData encoding=\"raw\"";
        assertThrows(GeometryDataException.class, () -> read(noClose.getBytes(StandardCharsets.UTF_8)));
    }

    /**
     * Checks that a partial match of the start of the appended data element does not confuse the scan.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenCommentLooksLikeAppendedData_stillFindsIt() throws IOException, GeometryDataException {
        final var vtp = new Vtp(Storage.APPENDED_RAW);
        vtp.comment = "<<Appended <AppendedDat <A";
        addSquare(vtp.piece());
        assertSquare(read(vtp.build()));
    }

    /**
     * Checks that the piece is not an error when the file has an empty PolyData.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void read_whenNoPieces_returnsNoMeshes() throws IOException, GeometryDataException {
        final var xml = "<VTKFile type=\"PolyData\"><PolyData></PolyData></VTKFile>";
        assertTrue(read(xml.getBytes(StandardCharsets.UTF_8)).isEmpty());
    }

    /**
     * Checks that the decoder of base64 text and raw bytes delivers split values in pieces of any size.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void acceptRaw_whenValuesSplitAcrossPieces_deliversThem() throws IOException, GeometryDataException {
        final var values = new ArrayList<Double>();
        final var sink = mock(VTKXmlDecoder.Sink.class);
        doAnswer(invocation -> values.add(invocation.getArgument(0))).when(sink).value(anyDouble());
        doAnswer(invocation -> values.add(Double.NaN)).when(sink).end();
        final var decoder = new VTKXmlDecoder(sink, VTKXmlDecoder.Type.INT16, ByteOrder.BIG_ENDIAN, false, false);
        final var shorts = new short[]{1, -2, 3};
        final var buffer = ByteBuffer.allocate(Integer.BYTES + shorts.length * Short.BYTES)
                .order(ByteOrder.BIG_ENDIAN).putInt(shorts.length * Short.BYTES);
        for (final var v : shorts) {
            buffer.putShort(v);
        }
        final var data = buffer.array();
        for (final var b : data) {
            decoder.acceptRaw(new byte[]{b}, 0, 1);
        }
        decoder.acceptRaw(new byte[]{1, 2}, 0, 2);
        assertTrue(decoder.isDone());
        decoder.end();
        assertEquals(List.of((double) shorts[0], (double) shorts[1], (double) shorts[2], Double.NaN), values);
        assertEquals(shorts.length, decoder.getValueCount());
    }

    /**
     * Checks that the decoder rejects data that ends in the middle of a value.
     */
    @Test
    void end_whenDataEndsInsideValue_throws() {
        final var decoder = new VTKXmlDecoder(mock(VTKXmlDecoder.Sink.class), VTKXmlDecoder.Type.FLOAT32,
                ByteOrder.LITTLE_ENDIAN, false, false);
        assertThrows(GeometryDataException.class, () -> {
            final var data = new byte[]{4, 0, 0, 0, 1, 2, 3};
            decoder.acceptRaw(data, 0, data.length);
            decoder.end();
        });
    }

    /**
     * Checks the names of the types.
     */
    @Test
    void of_whenUnknownName_returnsNull() {
        assertEquals(VTKXmlDecoder.Type.UINT16, VTKXmlDecoder.Type.of("UInt16"));
        assertEquals(null, VTKXmlDecoder.Type.of("Bit"));
    }

    /**
     * Gets the combinations of format, compression, header and byte order.
     *
     * @return the files.
     */
    static Stream<Vtp> combinations() {
        final var result = new ArrayList<Vtp>();
        for (final var storage : Storage.values()) {
            for (final var compressed : new boolean[]{false, true}) {
                for (final var longHeader : new boolean[]{false, true}) {
                    for (final var order : new ByteOrder[]{ByteOrder.LITTLE_ENDIAN, ByteOrder.BIG_ENDIAN}) {
                        for (final var separate : new boolean[]{false, true}) {
                            if (storage == Storage.ASCII && (compressed || longHeader || separate
                                    || order == ByteOrder.BIG_ENDIAN)) {
                                continue;
                            }
                            if (storage == Storage.APPENDED_RAW && separate) {
                                continue;
                            }
                            final var vtp = new Vtp(storage);
                            vtp.compressed = compressed;
                            vtp.longHeader = longHeader;
                            vtp.order = order;
                            vtp.separateHeader = separate;
                            vtp.blockSize = BLOCK_SIZE;
                            addSquare(vtp.piece());
                            result.add(vtp);
                        }
                    }
                }
            }
        }
        return result.stream();
    }

    /**
     * Gets the types and byte orders to be tested.
     *
     * @return arguments of the tests.
     */
    static Stream<org.junit.jupiter.params.provider.Arguments> types() {
        final var result = new ArrayList<org.junit.jupiter.params.provider.Arguments>();
        for (final var type : new String[]{"Int8", "UInt8", "Int16", "UInt16", "Int32", "UInt32", "Int64", "UInt64",
                "Float32", "Float64"}) {
            result.add(org.junit.jupiter.params.provider.Arguments.of(type, ByteOrder.LITTLE_ENDIAN));
            result.add(org.junit.jupiter.params.provider.Arguments.of(type, ByteOrder.BIG_ENDIAN));
        }
        return result.stream();
    }

    /**
     * Reads a file of the test.
     *
     * @param bytes content of the file.
     * @return the meshes, closed after the test.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the file is not valid.
     */
    private List<StagedMesh<Integer>> read(final byte[] bytes) throws IOException, GeometryDataException {
        final var file = Files.createTempFile(folder, "test", ".vtp").toFile();
        Files.write(file.toPath(), bytes);
        return read(file);
    }

    /**
     * Reads a file.
     *
     * @param file file.
     * @return the meshes, closed after the test.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the file is not valid.
     */
    private List<StagedMesh<Integer>> read(final File file) throws IOException, GeometryDataException {
        try (var stager = new MeshStager<Integer>(LIMIT)) {
            final var meshes = new VTKXmlParser(stager).read(file);
            opened.addAll(meshes);
            return meshes;
        }
    }

    /**
     * Adds the square of the tests to a piece.
     *
     * @param piece piece.
     * @return the piece.
     */
    private static Piece addSquare(final Piece piece) {
        piece.pointDataAttributes = "Normals=\"normals\" Scalars=\"rgb\"";
        piece.add("Points", "Points", "Float32", XYZ, floatsToDoubles(POSITIONS));
        piece.add("PointData", "normals", "Float32", XYZ, floatsToDoubles(NORMALS));
        piece.add("PointData", "rgb", "UInt8", XYZ, shortsToDoubles(COLORS));
        piece.add("PointData", "height", "Float32", 1, floatsToDoubles(HEIGHTS));
        piece.add("Polys", "connectivity", "Int32", 1, CONNECTIVITY);
        piece.add("Polys", "offsets", "Int32", 1, OFFSETS);
        piece.declaredPoints = SQUARE_POINTS;
        return piece;
    }

    /**
     * Checks that the meshes are the square of the tests.
     *
     * @param meshes meshes.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static void assertSquare(final List<StagedMesh<Integer>> meshes) throws IOException, GeometryDataException {
        assertEquals(1, meshes.size());
        final var mesh = meshes.get(0);
        assertArrayEquals(POSITIONS, floats(mesh.getPositions()), 0.0f);
        assertArrayEquals(NORMALS, floats(mesh.getNormals()), 0.0f);
        assertArrayEquals(COLORS, bytes(mesh.getColors()));
        assertEquals(1, mesh.getAttributes().size());
        assertEquals("height", mesh.getAttributes().get(0).name());
        assertArrayEquals(HEIGHTS, floats(mesh.getAttributes().get(0)), 0.0f);
        assertArrayEquals(TRIANGLES, triangles(mesh));
    }

    /**
     * Converts floats to doubles.
     *
     * @param values floats.
     * @return doubles.
     */
    private static double[] floatsToDoubles(final float[] values) {
        final var result = new double[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = values[i];
        }
        return result;
    }

    /**
     * Converts shorts to doubles.
     *
     * @param values shorts.
     * @return doubles.
     */
    private static double[] shortsToDoubles(final short[] values) {
        final var result = new double[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = values[i];
        }
        return result;
    }

    /**
     * Finds the first occurrence of a text.
     *
     * @param bytes file.
     * @param text  text.
     * @return index of the text.
     */
    private static int indexOf(final byte[] bytes, final String text) {
        return new String(bytes, StandardCharsets.ISO_8859_1).indexOf(text, new String(bytes,
                StandardCharsets.ISO_8859_1).indexOf("<AppendedData"));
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
     * Reads the integers of a group of primitives.
     *
     * @param mesh  mesh.
     * @param group group.
     * @return integers.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static int[] ints(final StagedMesh<Integer> mesh, final PrimitiveGroup<Integer> group)
            throws IOException, GeometryDataException {
        final var ints = group.type().getCorners() * mesh.getCornerInts();
        mesh.getPrimitives().openFileAccess();
        final var result = new ArrayList<Integer>();
        for (var b = 0; b < group.positions().length; b++) {
            for (final var value : mesh.getPrimitives().readInts(group.positions()[b], Integer.BYTES,
                    group.counts()[b] * ints)) {
                result.add(value);
            }
        }
        return result.stream().mapToInt(Integer::intValue).toArray();
    }

    /**
     * Reads the corners of the triangles of a mesh.
     *
     * @param mesh mesh.
     * @return indices of the corners.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static int[] triangles(final StagedMesh<Integer> mesh) throws IOException, GeometryDataException {
        for (final var group : mesh.getGroups()) {
            if (group.type() == PrimitiveType.TRIANGLE) {
                return ints(mesh, group);
            }
        }
        return new int[0];
    }

    /**
     * Counts the primitives of a type.
     *
     * @param mesh mesh.
     * @param type type of primitive.
     * @return number of primitives.
     */
    private static long count(final StagedMesh<Integer> mesh, final PrimitiveType type) {
        var total = 0L;
        for (final var group : mesh.getGroups()) {
            if (group.type() == type) {
                for (final var n : group.counts()) {
                    total += n;
                }
            }
        }
        return total;
    }

    /**
     * Storage of the arrays.
     */
    enum Storage {
        /**
         * Text.
         */
        ASCII,
        /**
         * Base64 inside the element.
         */
        INLINE,
        /**
         * Raw bytes in the appended data.
         */
        APPENDED_RAW,
        /**
         * Base64 in the appended data.
         */
        APPENDED_BASE64
    }

    /**
     * Array of a piece.
     *
     * @param section    section of the piece.
     * @param name       name, or null.
     * @param type       type.
     * @param components number of components.
     * @param values     values.
     */
    record Arr(String section, String name, String type, int components, double[] values) {
    }

    /**
     * Piece of a test file.
     */
    static final class Piece {

        /**
         * Arrays.
         */
        private final List<Arr> arrays = new ArrayList<>();

        /**
         * Extra attributes of the point data.
         */
        private String pointDataAttributes = "";

        /**
         * Number of points declared, or -1 to count them.
         */
        private long declaredPoints = -1;

        /**
         * Adds an array.
         *
         * @param section    section.
         * @param name       name.
         * @param type       type.
         * @param components number of components.
         * @param values     values.
         */
        void add(final String section, final String name, final String type, final int components,
                 final double... values) {
            arrays.add(new Arr(section, name, type, components, values));
        }

        /**
         * Adds an array of floats.
         *
         * @param section    section.
         * @param name       name.
         * @param type       type.
         * @param components number of components.
         * @param values     values.
         */
        void add(final String section, final String name, final String type, final int components,
                 final float... values) {
            add(section, name, type, components, floatsToDoubles(values));
        }
    }

    /**
     * Writer of the files of the tests.
     */
    static final class Vtp {

        /**
         * Storage of the arrays.
         */
        private final Storage storage;

        /**
         * Pieces.
         */
        private final List<Piece> pieces = new ArrayList<>();

        /**
         * Byte order.
         */
        private ByteOrder order = ByteOrder.LITTLE_ENDIAN;

        /**
         * True to compress.
         */
        private boolean compressed;

        /**
         * True for 8-byte headers.
         */
        private boolean longHeader;

        /**
         * True to encode the header and the data of base64 separately.
         */
        private boolean separateHeader = true;

        /**
         * Size of the blocks.
         */
        private int blockSize = BLOCK_SIZE;

        /**
         * Value of the compressor attribute, or null to use the zlib one when compressing.
         */
        private String compressorAttribute;

        /**
         * Value of the byte order attribute, "" to omit it, or null to use the order.
         */
        private String byteOrderAttribute;

        /**
         * Value of the header type attribute, "" to omit it, or null to use the header.
         */
        private String headerTypeAttribute;

        /**
         * Type of the data set.
         */
        private String rootType = "PolyData";

        /**
         * Number added to the declared size of uncompressed data.
         */
        private long sizeDelta;

        /**
         * Declared size of uncompressed data, if not zero.
         */
        private long sizeOverride;

        /**
         * Number added to the declared size of the blocks.
         */
        private int blockSizeDelta;

        /**
         * Declared size of the blocks, if not negative.
         */
        private int blockSizeOverride = -1;

        /**
         * Declared number of blocks, if not zero.
         */
        private int blockCountOverride;

        /**
         * Declared size of the last block, if not zero.
         */
        private int lastSizeOverride;

        /**
         * Declared compressed size of the first block, if not zero.
         */
        private int compressedSizeOverride;

        /**
         * True to corrupt the compressed data.
         */
        private boolean corruptBlocks;

        /**
         * True to make compressed blocks of zero bytes.
         */
        private boolean emptyBlocks;

        /**
         * True to leave out the appended data.
         */
        private boolean omitAppendedData;

        /**
         * Offset attribute, or null.
         */
        private String offsetOverride;

        /**
         * Function applied to the text of encoded data, or null.
         */
        private java.util.function.UnaryOperator<String> textTransform;

        /**
         * Nested XML inside each array, or null.
         */
        private String nested;

        /**
         * Comment placed before the root, or null.
         */
        private String comment;

        /**
         * Constructor.
         *
         * @param storage storage of the arrays.
         */
        Vtp(final Storage storage) {
            this.storage = storage;
        }

        @Override
        public String toString() {
            return storage + (compressed ? " zlib" : " plain") + (longHeader ? " UInt64" : " UInt32") + " " + order
                    + (separateHeader ? " separate" : " joined");
        }

        /**
         * Adds a piece.
         *
         * @return the piece.
         */
        Piece piece() {
            final var piece = new Piece();
            pieces.add(piece);
            return piece;
        }

        /**
         * Builds the file.
         *
         * @return bytes of the file.
         */
        byte[] build() {
            final var appended = new ByteArrayOutputStream();
            final var xml = new StringBuilder("<?xml version=\"1.0\"?>\n");
            if (comment != null) {
                xml.append("<!-- ").append(comment).append(" -->\n");
            }
            xml.append("<VTKFile type=\"").append(rootType).append("\" version=\"1.0\"");
            if (byteOrderAttribute == null || !byteOrderAttribute.isEmpty()) {
                xml.append(" byte_order=\"").append(byteOrderAttribute != null ? byteOrderAttribute
                        : order == ByteOrder.LITTLE_ENDIAN ? "LittleEndian" : "BigEndian").append("\"");
            }
            if (headerTypeAttribute == null || !headerTypeAttribute.isEmpty()) {
                xml.append(" header_type=\"").append(headerTypeAttribute != null ? headerTypeAttribute
                        : longHeader ? "UInt64" : "UInt32").append("\"");
            }
            final var compressor = compressorAttribute != null ? compressorAttribute
                    : compressed && storage != Storage.ASCII ? VTKXmlDecoder.ZLIB_COMPRESSOR : null;
            if (compressor != null) {
                xml.append(" compressor=\"").append(compressor).append("\"");
            }
            xml.append(">\n<PolyData>\n");
            for (final var piece : pieces) {
                writePiece(xml, appended, piece);
            }
            xml.append("</PolyData>\n");
            final var head = xml.toString().getBytes(StandardCharsets.UTF_8);
            final var out = new ByteArrayOutputStream();
            out.writeBytes(head);
            if (storage == Storage.APPENDED_RAW || storage == Storage.APPENDED_BASE64) {
                if (!omitAppendedData) {
                    out.writeBytes(("<AppendedData encoding=\"" + (storage == Storage.APPENDED_RAW ? "raw" : "base64")
                            + "\">\n   _").getBytes(StandardCharsets.US_ASCII));
                    out.writeBytes(appended.toByteArray());
                    out.writeBytes("\n  </AppendedData>\n".getBytes(StandardCharsets.US_ASCII));
                }
            }
            out.writeBytes("</VTKFile>\n".getBytes(StandardCharsets.US_ASCII));
            return out.toByteArray();
        }

        /**
         * Writes a piece.
         *
         * @param xml      text of the XML.
         * @param appended appended data.
         * @param piece    piece.
         */
        private void writePiece(final StringBuilder xml, final ByteArrayOutputStream appended, final Piece piece) {
            var points = piece.declaredPoints;
            if (points < 0) {
                for (final var a : piece.arrays) {
                    if ("Points".equals(a.section())) {
                        points = a.values().length / a.components();
                    }
                }
            }
            xml.append("<Piece NumberOfPoints=\"").append(Math.max(points, 0)).append("\">\n");
            for (final var section : new String[]{"PointData", "CellData", "Points", "Verts", "Lines", "Strips",
                    "Polys"}) {
                final var inSection = piece.arrays.stream().filter(a -> a.section().equals(section)).toList();
                if (inSection.isEmpty()) {
                    continue;
                }
                xml.append('<').append(section);
                if ("PointData".equals(section)) {
                    xml.append(' ').append(piece.pointDataAttributes);
                }
                xml.append(">\n");
                for (final var array : inSection) {
                    writeArray(xml, appended, array);
                }
                xml.append("</").append(section).append(">\n");
            }
            xml.append("</Piece>\n");
        }

        /**
         * Writes an array.
         *
         * @param xml      text of the XML.
         * @param appended appended data.
         * @param array    array.
         */
        private void writeArray(final StringBuilder xml, final ByteArrayOutputStream appended, final Arr array) {
            xml.append("<DataArray type=\"").append(array.type()).append('"');
            if (array.name() != null) {
                xml.append(" Name=\"").append(array.name()).append('"');
            }
            xml.append(" NumberOfComponents=\"").append(array.components()).append("\" format=\"")
                    .append(switch (storage) {
                        case ASCII -> "ascii";
                        case INLINE -> "binary";
                        default -> "appended";
                    }).append('"');
            if (storage == Storage.APPENDED_RAW || storage == Storage.APPENDED_BASE64) {
                xml.append(" offset=\"").append(offsetOverride != null ? offsetOverride : "" + appended.size())
                        .append('"');
                xml.append("/>\n");
                if (nested != null) {
                    xml.setLength(xml.length() - 3);
                    xml.append('>').append(nested).append("</DataArray>\n");
                }
                appended.writeBytes(payload(array));
                return;
            }
            xml.append('>');
            if (storage == Storage.ASCII) {
                final var text = new StringBuilder();
                for (final var v : array.values()) {
                    text.append(isFloat(array.type()) ? Double.toString(
                            "Float32".equals(array.type()) ? (float) v : v) : Long.toString((long) v)).append(' ');
                }
                xml.append(textTransform == null ? text.toString() : textTransform.apply(text.toString()));
            } else {
                final var text = new String(payload(array), StandardCharsets.US_ASCII);
                xml.append(textTransform == null ? text : textTransform.apply(text));
            }
            if (nested != null) {
                xml.append(nested);
            }
            xml.append("</DataArray>\n");
        }

        /**
         * Encodes the data of an array with its header.
         *
         * @param array array.
         * @return bytes: raw, or the ASCII text of base64.
         */
        private byte[] payload(final Arr array) {
            final var data = rawData(array);
            final var base64 = storage == Storage.INLINE || storage == Storage.APPENDED_BASE64;
            final var out = new ByteArrayOutputStream();
            if (!compressed) {
                final var header = header(sizeOverride != 0 ? sizeOverride : data.length + sizeDelta);
                if (!base64) {
                    out.writeBytes(header);
                    out.writeBytes(data);
                } else if (separateHeader) {
                    out.writeBytes(encode(header));
                    out.writeBytes(encode(data));
                } else {
                    final var joined = new ByteArrayOutputStream();
                    joined.writeBytes(header);
                    joined.writeBytes(data);
                    out.writeBytes(encode(joined.toByteArray()));
                }
                return out.toByteArray();
            }
            final var blocks = new ArrayList<byte[]>();
            for (var start = 0; start < data.length; start += blockSize) {
                final var piece = new byte[Math.min(blockSize, data.length - start)];
                System.arraycopy(data, start, piece, 0, piece.length);
                blocks.add(emptyBlocks ? new byte[0] : deflate(piece));
            }
            final var lastPartial = data.length % blockSize;
            final var values = new ArrayList<Long>();
            values.add(blockCountOverride != 0 ? (long) blockCountOverride : blocks.size());
            values.add(blockSizeOverride >= 0 ? (long) blockSizeOverride : (long) blockSize + blockSizeDelta);
            values.add(lastSizeOverride != 0 ? (long) lastSizeOverride : (long) lastPartial);
            for (var i = 0; i < blocks.size(); i++) {
                values.add(i == 0 && compressedSizeOverride != 0 ? (long) compressedSizeOverride
                        : (long) blocks.get(i).length);
            }
            final var header = new ByteArrayOutputStream();
            for (final var v : values) {
                header.writeBytes(header(v));
            }
            final var body = new ByteArrayOutputStream();
            for (final var b : blocks) {
                body.writeBytes(b);
            }
            final var bodyBytes = body.toByteArray();
            if (corruptBlocks && bodyBytes.length > 2) {
                for (var i = 0; i < bodyBytes.length; i++) {
                    bodyBytes[i] ^= CORRUPTION;
                }
            }
            if (!base64) {
                out.writeBytes(header.toByteArray());
                out.writeBytes(bodyBytes);
            } else {
                out.writeBytes(encode(header.toByteArray()));
                out.writeBytes(encode(bodyBytes));
            }
            return out.toByteArray();
        }

        /**
         * Encodes bytes in base64, applying the text transformation of appended data.
         *
         * @param bytes bytes.
         * @return ASCII text.
         */
        private byte[] encode(final byte[] bytes) {
            final var text = Base64.getEncoder().encodeToString(bytes);
            if (storage == Storage.APPENDED_BASE64 && textTransform != null) {
                return textTransform.apply(text).getBytes(StandardCharsets.ISO_8859_1);
            }
            if (storage == Storage.INLINE && textTransform != null) {
                return text.getBytes(StandardCharsets.US_ASCII);
            }
            return text.getBytes(StandardCharsets.US_ASCII);
        }

        /**
         * Writes a header value.
         *
         * @param value value.
         * @return its bytes.
         */
        private byte[] header(final long value) {
            final var buffer = ByteBuffer.allocate(longHeader ? Long.BYTES : Integer.BYTES).order(order);
            if (longHeader) {
                buffer.putLong(value);
            } else {
                buffer.putInt((int) value);
            }
            return buffer.array();
        }

        /**
         * Compresses bytes with zlib.
         *
         * @param bytes bytes.
         * @return compressed bytes.
         */
        private static byte[] deflate(final byte[] bytes) {
            final var deflater = new Deflater();
            deflater.setInput(bytes);
            deflater.finish();
            final var out = new ByteArrayOutputStream();
            final var buffer = new byte[DEFLATE_BUFFER];
            while (!deflater.finished()) {
                out.write(buffer, 0, deflater.deflate(buffer));
            }
            deflater.end();
            return out.toByteArray();
        }

        /**
         * Gets the bytes of the values of an array in its type and byte order.
         *
         * @param array array.
         * @return bytes.
         */
        private byte[] rawData(final Arr array) {
            final var size = switch (array.type()) {
                case "Int8", "UInt8", "String" -> 1;
                case "Int16", "UInt16" -> 2;
                case "Int32", "UInt32", "Float32" -> Integer.BYTES;
                default -> Long.BYTES;
            };
            final var buffer = ByteBuffer.allocate(array.values().length * size).order(order);
            for (final var v : array.values()) {
                switch (array.type()) {
                    case "Int8", "UInt8", "String" -> buffer.put((byte) (long) v);
                    case "Int16", "UInt16" -> buffer.putShort((short) (long) v);
                    case "Int32", "UInt32" -> buffer.putInt((int) (long) v);
                    case "Float32" -> buffer.putFloat((float) v);
                    case "Float64" -> buffer.putDouble(v);
                    default -> buffer.putLong(v < 0 ? (long) v : (long) v);
                }
            }
            return buffer.array();
        }

        /**
         * Indicates whether a type is a float.
         *
         * @param type type.
         * @return true for floats.
         */
        private static boolean isFloat(final String type) {
            return type.startsWith("Float");
        }
    }
}
