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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveGroup;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveType;
import com.irurueta.geometry.io.internal.core.StagedMesh.StagedArray;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link MeshStager}.
 */
class MeshStagerTest {

    /**
     * Seed of the random numbers.
     */
    private static final long SEED = 20260101L;

    /**
     * Shift that gives the memory limit of the blocks.
     */
    private static final int LIMIT_SHIFT = 20;

    /**
     * Memory limit of the blocks.
     */
    private static final long LIMIT = 1L << LIMIT_SHIFT;

    /**
     * Number of quads of the test with more vertices than the cache.
     */
    private static final int QUADS = 5000;

    /**
     * Distance between the quads of the test with many vertices.
     */
    private static final float QUAD_SPACING = 10f;

    /**
     * Name of the mesh of the tests.
     */
    private static final String NAME = "mesh";

    /**
     * Coordinates of two positions.
     */
    private static final float[] POSITIONS = {1, 2, 3, 4, 5, 6};

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Number of corners of a quad.
     */
    private static final int QUAD_CORNERS = 4;

    /**
     * Number of vertices of a square.
     */
    private static final int SQUARE_VERTICES = 4;

    /**
     * Number of components of a position.
     */
    private static final int POSITION_COMPONENTS = 3;

    /**
     * Number of components of a color without alpha.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Slot of the index of the attribute in a corner of four integers.
     */
    private static final int ATTRIBUTE_SLOT = 3;

    /**
     * Number of integers of a corner in the test of the files.
     */
    private static final int THREE_CORNER_INTS = 3;

    /**
     * Factor of the blue component of the generated colors.
     */
    private static final int BLUE_FACTOR = 3;

    /**
     * Opaque alpha.
     */
    private static final int OPAQUE = 255;

    /**
     * Red of the color of the three components test.
     */
    private static final int RED = 10;

    /**
     * Green of the color of the three components test.
     */
    private static final int GREEN = 20;

    /**
     * Blue of the color of the three components test.
     */
    private static final int BLUE = 30;

    /**
     * Alpha of the color of the three components test.
     */
    private static final int ALPHA = 40;

    /**
     * Number of groups of the test with three keys.
     */
    private static final int KEY_GROUPS = 3;

    /**
     * Number of types of primitives.
     */
    private static final int PRIMITIVE_TYPES = 3;

    /**
     * Number of integers of the two triangles of a quad with one index per corner.
     */
    private static final int QUAD_TRIANGLE_INTS = 6;

    /**
     * Number of integers of the two triangles of a quad with two indices per corner.
     */
    private static final int QUAD_TWO_INDEX_INTS = 12;

    /**
     * Number of cases of the test of indices out of range.
     */
    private static final int ARRAY_KINDS = 4;

    /**
     * Checks that the buffers of a mesh can be released while it is filled, without losing values.
     *
     * @throws Exception if something fails.
     */
    @Test
    void releaseBuffers_whenFillingAMesh_keepsItsContents() throws Exception {
        try (var stager = new MeshStager<String>(1024)) {
            assertEquals(0, stager.bufferedBytes());
            stager.releaseBuffers();
            stager.beginMesh(NAME, 1);
            stager.addPosition(0.0f, 0.0f, 0.0f);
            stager.addPosition(1.0f, 0.0f, 0.0f);
            assertEquals(ChunkStaging.INITIAL_BUFFER_SIZE, stager.bufferedBytes());
            stager.releaseBuffers();
            assertEquals(0, stager.bufferedBytes());
            stager.addPosition(0.0f, 1.0f, 0.0f);
            stager.addPolygon("key", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            assertEquals(2 * ChunkStaging.INITIAL_BUFFER_SIZE, stager.bufferedBytes());
            stager.releaseBuffers();

            try (var mesh = stager.endMesh()) {
                assertEquals(TRIANGLE_CORNERS, mesh.getPositions().count());
                assertEquals(1, mesh.getGroups().size());
            }
        }
    }

    /**
     * Checks that a limit that is not positive is rejected.
     */
    @Test
    void constructor_whenLimitNotPositive_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new MeshStager<String>(0));
    }

    /**
     * Checks that a number of integers for each corner out of 1 to 4 is rejected.
     */
    @Test
    void beginMesh_whenInvalidCornerInts_throwsIllegalArgumentException() {
        try (var stager = new MeshStager<String>(LIMIT)) {
            assertThrows(IllegalArgumentException.class, () -> stager.beginMesh(NAME, 0));
            assertThrows(IllegalArgumentException.class,
                    () -> stager.beginMesh(NAME, MeshStager.MAX_CORNER_INTS + 1));
        }
    }

    /**
     * Checks that a mesh without primitives is valid.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenNoPrimitives_returnsMeshWithPositionsAndNoGroups() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            for (var i = 0; i < POSITIONS.length; i += POSITION_COMPONENTS) {
                stager.addPosition(POSITIONS[i], POSITIONS[i + 1], POSITIONS[i + 2]);
            }
            try (var mesh = stager.endMesh()) {
                assertEquals(NAME, mesh.getName());
                assertEquals(1, mesh.getCornerInts());
                assertTrue(mesh.getGroups().isEmpty());
                assertEquals(2, mesh.getPositions().count());
                assertEquals(POSITION_COMPONENTS, mesh.getPositions().components());
                assertArrayEquals(POSITIONS, floats(mesh.getPositions()));
                assertNull(mesh.getNormals());
                assertNull(mesh.getTextureCoordinates());
                assertNull(mesh.getColors());
                assertTrue(mesh.getAttributes().isEmpty());
            }
        }
    }

    /**
     * Checks that a mesh without positions nor primitives is valid.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenEmpty_returnsEmptyMesh() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(null, 1);
            try (var mesh = stager.endMesh()) {
                assertNull(mesh.getName());
                assertEquals(0, mesh.getPositions().count());
                assertTrue(mesh.getGroups().isEmpty());
            }
        }
    }

    /**
     * Checks triangles with corners of one index, with the positions before the triangles.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenTrianglesAfterPositions_keepsTheirIndices() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("a", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                assertEquals(1, mesh.getGroups().size());
                final var group = mesh.getGroups().get(0);
                assertEquals(PrimitiveType.TRIANGLE, group.type());
                assertEquals("a", group.key());
                assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, ints(mesh, group));
            }
        }
    }

    /**
     * Checks that the arrays can arrive after the polygons that use them.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenArraysAfterPolygons_isValid() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 2);
            stager.useNormals(1);
            stager.addPolygon("a", new int[]{0, 0, 1, 1, 2, 0}, TRIANGLE_CORNERS);
            addSquare(stager);
            stager.addNormal(0, 0, 1);
            stager.addNormal(0, 0, -1);
            try (var mesh = stager.endMesh()) {
                assertEquals(2, mesh.getNormals().count());
                assertEquals(1, mesh.getNormals().slot());
                assertArrayEquals(new float[]{0, 0, 1, 0, 0, -1}, floats(mesh.getNormals()));
                assertArrayEquals(new int[]{0, 0, 1, 1, 2, 0}, ints(mesh, mesh.getGroups().get(0)));
            }
        }
    }

    /**
     * Checks corners of 1 to 4 indices, with every optional array, indexed by corner.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenCornersOfOneToFourIndices_keepsAllIndicesAndArrays() throws IOException, GeometryDataException {
        for (var cornerInts = 1; cornerInts <= MeshStager.MAX_CORNER_INTS; cornerInts++) {
            try (var stager = new MeshStager<String>(LIMIT)) {
                stager.beginMesh(NAME, cornerInts);
                addSquare(stager);
                if (cornerInts > 1) {
                    stager.useNormals(StagedMesh.BY_VERTEX);
                    stager.useTextureCoordinates(1);
                }
                if (cornerInts > 2) {
                    stager.useColors(RGBA_COMPONENTS, 2);
                }
                if (cornerInts > ATTRIBUTE_SLOT) {
                    stager.useAttribute("w", 2, ATTRIBUTE_SLOT);
                }
                for (var i = 0; i < SQUARE_VERTICES; i++) {
                    if (cornerInts > 1) {
                        stager.addNormal(i, 0, 1);
                        stager.addTextureCoordinate(i, i);
                    }
                    if (cornerInts > 2) {
                        stager.addColor(i, 2 * i, BLUE_FACTOR * i, OPAQUE);
                    }
                    if (cornerInts > ATTRIBUTE_SLOT) {
                        stager.addAttribute("w", new float[]{i, -i});
                    }
                }
                final var corners = new int[TRIANGLE_CORNERS * cornerInts];
                for (var c = 0; c < TRIANGLE_CORNERS; c++) {
                    for (var s = 0; s < cornerInts; s++) {
                        corners[c * cornerInts + s] = c + 1;
                    }
                }
                stager.addPolygon("k", corners, TRIANGLE_CORNERS);
                try (var mesh = stager.endMesh()) {
                    assertEquals(cornerInts, mesh.getCornerInts());
                    assertArrayEquals(corners, ints(mesh, mesh.getGroups().get(0)));
                    assertEquals(cornerInts > 1, mesh.getNormals() != null);
                    assertEquals(cornerInts > 1, mesh.getTextureCoordinates() != null);
                    assertEquals(cornerInts > 2, mesh.getColors() != null);
                    assertEquals(cornerInts > ATTRIBUTE_SLOT ? 1 : 0, mesh.getAttributes().size());
                    if (cornerInts > 2) {
                        assertArrayEquals(new short[]{0, 0, 0, 255, 1, 2, 3, 255, 2, 4, 6, 255, 3, 6, 9, 255},
                                bytes(mesh.getColors()));
                    }
                    if (cornerInts > ATTRIBUTE_SLOT) {
                        final var attribute = mesh.getAttributes().get(0);
                        assertEquals("w", attribute.name());
                        assertEquals(ATTRIBUTE_SLOT, attribute.slot());
                        assertEquals(SQUARE_VERTICES, attribute.count());
                        assertArrayEquals(new float[]{0, 0, 1, -1, 2, -2, 3, -3}, floats(attribute));
                    }
                }
            }
        }
    }

    /**
     * Checks that colors of 3 components take 3 bytes.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenColorsHaveThreeComponents_stagesThreeBytes() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            stager.useColors(RGB_COMPONENTS, StagedMesh.BY_VERTEX);
            stager.addPosition(0, 0, 0);
            stager.addColor(RED, GREEN, BLUE, ALPHA);
            try (var mesh = stager.endMesh()) {
                assertEquals(RGB_COMPONENTS, mesh.getColors().components());
                assertArrayEquals(new short[]{10, 20, 30}, bytes(mesh.getColors()));
            }
        }
    }

    /**
     * Checks that polygons of several keys are separated, in order of appearance.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenSeveralKeysInterleaved_groupsByKey() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon(null, new int[]{0, 1, 3}, TRIANGLE_CORNERS);
            stager.addPolygon("a", new int[]{1, 2, 3}, TRIANGLE_CORNERS);
            stager.addPolygon("b", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                assertEquals(KEY_GROUPS, mesh.getGroups().size());
                assertEquals("a", mesh.getGroups().get(0).key());
                assertNull(mesh.getGroups().get(1).key());
                assertEquals("b", mesh.getGroups().get(2).key());
                assertArrayEquals(new int[]{0, 1, 2, 1, 2, 3}, ints(mesh, mesh.getGroups().get(0)));
                assertArrayEquals(new int[]{0, 1, 3}, ints(mesh, mesh.getGroups().get(1)));
                assertArrayEquals(new int[]{0, 2, 3}, ints(mesh, mesh.getGroups().get(2)));
            }
        }
    }

    /**
     * Checks that a quad is split into two triangles with all its corners.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenQuad_returnsTwoTriangles() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, 1, 2, 3}, QUAD_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var values = ints(mesh, mesh.getGroups().get(0));
                assertEquals(QUAD_TRIANGLE_INTS, values.length);
                assertEquals(QUAD_CORNERS, IntStream.of(values).distinct().count());
            }
        }
    }

    /**
     * Checks that a concave polygon is triangulated using its coordinates, and the indices of all the slots follow.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenConcaveQuadWithTwoIndices_usesCoordinatesAndKeepsSecondIndex()
            throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 2);
            stager.useTextureCoordinates(1);
            addDart(stager, 0);
            for (var i = 0; i < SQUARE_VERTICES; i++) {
                stager.addTextureCoordinate(i, 0);
            }
            stager.addPolygon("a", new int[]{0, 3, 1, 2, 2, 1, 3, 0}, QUAD_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var values = ints(mesh, mesh.getGroups().get(0));
                assertEquals(QUAD_TWO_INDEX_INTS, values.length);
                assertDiagonal(values, 2, 0, 1, SQUARE_VERTICES - 1);
                for (var i = 0; i < values.length; i += 2) {
                    assertEquals(3 - values[i], values[i + 1]);
                }
            }
        }
    }

    /**
     * Checks lines and points, with the groups of triangles first.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenLinesAndPoints_returnsGroupsOfEveryType() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPoint("p", new int[]{3});
            stager.addLine("l", new int[]{0, 1});
            stager.addPolygon("t", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addLine("l", new int[]{2, 3});
            try (var mesh = stager.endMesh()) {
                assertEquals(PRIMITIVE_TYPES, mesh.getGroups().size());
                final var types = new ArrayList<PrimitiveType>();
                for (final var group : mesh.getGroups()) {
                    types.add(group.type());
                    switch (group.type()) {
                        case TRIANGLE -> assertArrayEquals(new int[]{0, 1, 2}, ints(mesh, group));
                        case LINE -> assertArrayEquals(new int[]{0, 1, 2, 3}, ints(mesh, group));
                        default -> assertArrayEquals(new int[]{3}, ints(mesh, group));
                    }
                }
                assertEquals(List.of(PrimitiveType.TRIANGLE, PrimitiveType.LINE, PrimitiveType.POINT),
                        types);
            }
        }
    }

    /**
     * Checks that a point cloud (only points, many of them) is kept.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenOnlyPoints_returnsPointGroup() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            for (var i = 0; i < SQUARE_VERTICES; i++) {
                stager.addPoint(null, new int[]{i});
            }
            try (var mesh = stager.endMesh()) {
                assertEquals(1, mesh.getGroups().size());
                assertEquals(PrimitiveType.POINT, mesh.getGroups().get(0).type());
                assertArrayEquals(new int[]{0, 1, 2, 3}, ints(mesh, mesh.getGroups().get(0)));
            }
        }
    }

    /**
     * Checks a negative index.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void endMesh_whenIndexNegative_throwsGeometryDataException() throws IOException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, -1, 2}, TRIANGLE_CORNERS);
            assertThrows(GeometryDataException.class, stager::endMesh);
        }
    }

    /**
     * Checks an index of a position that does not exist.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void endMesh_whenPositionIndexOutOfRange_throwsGeometryDataException() throws IOException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, 1, 4}, TRIANGLE_CORNERS);
            assertThrows(GeometryDataException.class, stager::endMesh);
        }
    }

    /**
     * Checks polygons when there are no positions.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void endMesh_whenNoPositionsAndPolygon_throwsGeometryDataException() throws IOException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            stager.addPolygon("a", new int[]{0, 0, 0}, TRIANGLE_CORNERS);
            assertThrows(GeometryDataException.class, stager::endMesh);
        }
    }

    /**
     * Checks an index of an array that is indexed by corner, for every kind of array.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void endMesh_whenIndexOfOtherArrayOutOfRange_throwsGeometryDataException() throws IOException {
        for (var kind = 0; kind < ARRAY_KINDS; kind++) {
            try (var stager = new MeshStager<String>(LIMIT)) {
                stager.beginMesh(NAME, 2);
                addSquare(stager);
                switch (kind) {
                    case 0 -> {
                        stager.useNormals(1);
                        stager.addNormal(0, 0, 1);
                    }
                    case 1 -> {
                        stager.useTextureCoordinates(1);
                        stager.addTextureCoordinate(0, 0);
                    }
                    case 2 -> {
                        stager.useColors(RGB_COMPONENTS, 1);
                        stager.addColor(0, 0, 0, 0);
                    }
                    default -> {
                        stager.useAttribute("w", 1, 1);
                        stager.addAttribute("w", new float[]{1});
                    }
                }
                stager.addPolygon("a", new int[]{0, 0, 1, 0, 2, 1}, TRIANGLE_CORNERS);
                assertThrows(GeometryDataException.class, stager::endMesh);
            }
        }
    }

    /**
     * Checks that an array indexed by position with fewer elements than positions is an error.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void endMesh_whenArrayByVertexHasFewerElementsThanUsedPositions_throwsGeometryDataException() throws IOException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.useNormals(StagedMesh.BY_VERTEX);
            stager.addNormal(0, 0, 1);
            stager.addPolygon("a", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            assertThrows(GeometryDataException.class, stager::endMesh);
        }
    }

    /**
     * Checks that the stager can be used again after an error.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void beginMesh_whenPreviousMeshFailed_canBeUsedAgain() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            stager.addPolygon("a", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            assertThrows(GeometryDataException.class, stager::endMesh);
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                assertEquals(1, mesh.getGroups().size());
            }
        }
    }

    /**
     * Checks that a mesh that is still being filled is discarded by starting another.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void beginMesh_whenMeshInProgress_discardsIt() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh("first", 1);
            stager.addPosition(1, 1, 1);
            stager.beginMesh("second", 1);
            try (var mesh = stager.endMesh()) {
                assertEquals("second", mesh.getName());
                assertEquals(0, mesh.getPositions().count());
            }
        }
    }

    /**
     * Checks polygons whose coordinates are spread over many more blocks than the cache holds, in random order.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenMoreVerticesThanCacheInRandomOrder_triangulatesWithTheRightCoordinates()
            throws IOException, GeometryDataException {
        assertTrue(4 * QUADS > MeshStager.CACHE_BLOCK_VERTICES * MeshStager.CACHE_MAX_BLOCKS);
        final var random = new Random(SEED);
        final var order = new ArrayList<Integer>();
        for (var q = 0; q < QUADS; q++) {
            order.add(q);
        }
        Collections.shuffle(order, random);
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            // vertex v is the corner v / QUADS of quad v % QUADS
            for (var corner = 0; corner < QUAD_CORNERS; corner++) {
                for (var q = 0; q < QUADS; q++) {
                    addDartCorner(stager, corner, q * QUAD_SPACING);
                }
            }
            for (final var q : order) {
                stager.addPolygon("a", new int[]{q, q + QUADS, q + 2 * QUADS, q + 3 * QUADS}, QUAD_CORNERS);
            }
            try (var mesh = stager.endMesh()) {
                final var values = ints(mesh, mesh.getGroups().get(0));
                assertEquals(QUADS * 6, values.length);
                for (var i = 0; i < QUADS; i++) {
                    final var q = order.get(i);
                    assertDiagonal(values, 1, i * 6, q + QUADS, q + 3 * QUADS);
                }
            }
        }
    }

    /**
     * Checks that closing a mesh deletes all its temporary files.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void close_whenMeshFinished_deletesTemporaryFiles() throws IOException, GeometryDataException {
        final var paths = new ArrayList<Path>();
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, THREE_CORNER_INTS);
            stager.useNormals(1);
            stager.useColors(RGB_COMPONENTS, 2);
            stager.useAttribute("w", 1, 2);
            addSquare(stager);
            stager.addNormal(0, 0, 1);
            stager.addColor(1, 2, BLUE, ALPHA);
            stager.addAttribute("w", new float[]{1});
            stager.addPolygon("a", new int[]{0, 0, 0, 1, 0, 0, 2, 0, 0}, TRIANGLE_CORNERS);
            final var mesh = stager.endMesh();
            paths.add(mesh.getPositions().staging().getPath());
            paths.add(mesh.getNormals().staging().getPath());
            paths.add(mesh.getColors().staging().getPath());
            paths.add(mesh.getAttributes().get(0).staging().getPath());
            paths.add(mesh.getPrimitives().getPath());
            for (final var path : paths) {
                assertNotNull(path);
                assertTrue(Files.exists(path));
            }
            mesh.close();
            mesh.close();
            for (final var path : paths) {
                assertFalse(Files.exists(path));
            }
        }
    }

    /**
     * Checks that closing the stager deletes the files of a mesh in progress and leaves it without a mesh.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void close_whenMeshInProgress_leavesNoMesh() throws IOException {
        final var stager = new MeshStager<String>(LIMIT);
        stager.beginMesh(NAME, 1);
        stager.addPosition(0, 0, 0);
        stager.close();
        stager.close();
        assertThrows(IllegalStateException.class, () -> stager.addPosition(0, 0, 0));
        assertThrows(IllegalStateException.class, stager::endMesh);
    }

    /**
     * Checks the errors of the use of the sinks.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void sinks_whenMisused_throwExceptions() throws IOException {
        final var stager = new MeshStager<String>(LIMIT);
        assertThrows(IllegalStateException.class, () -> stager.addPosition(0, 0, 0));
        assertThrows(IllegalStateException.class, () -> stager.addPolygon("a", new int[]{0, 0, 0}, TRIANGLE_CORNERS));
        assertThrows(IllegalStateException.class, () -> stager.useNormals(0));
        stager.beginMesh(NAME, 2);
        assertThrows(IllegalStateException.class, () -> stager.addNormal(0, 0, 0));
        assertThrows(IllegalStateException.class, () -> stager.addTextureCoordinate(0, 0));
        assertThrows(IllegalStateException.class, () -> stager.addColor(0, 0, 0, 0));
        assertThrows(IllegalStateException.class, () -> stager.addAttribute("w", new float[]{1}));
        assertThrows(IllegalArgumentException.class, () -> stager.useNormals(-1));
        assertThrows(IllegalArgumentException.class, () -> stager.useNormals(2));
        assertThrows(IllegalArgumentException.class, () -> stager.useColors(2, 0));
        assertThrows(IllegalArgumentException.class, () -> stager.useAttribute("w", 0, 0));
        stager.useNormals(0);
        stager.useTextureCoordinates(0);
        stager.useColors(RGBA_COMPONENTS, 0);
        stager.useAttribute("w", 2, 0);
        assertThrows(IllegalStateException.class, () -> stager.useNormals(0));
        assertThrows(IllegalStateException.class, () -> stager.useTextureCoordinates(0));
        assertThrows(IllegalStateException.class, () -> stager.useColors(RGB_COMPONENTS, 0));
        assertThrows(IllegalStateException.class, () -> stager.useAttribute("w", 2, 0));
        assertThrows(IllegalArgumentException.class, () -> stager.addAttribute("w", new float[]{1}));
        assertThrows(IllegalArgumentException.class, () -> stager.addPolygon("a", new int[]{0, 0, 0, 0}, 2));
        assertThrows(IllegalArgumentException.class,
                () -> stager.addPolygon("a", new int[]{0, 0, 0, 0, 0}, TRIANGLE_CORNERS));
        assertThrows(IllegalArgumentException.class, () -> stager.addLine("a", new int[]{0, 0}));
        assertThrows(IllegalArgumentException.class, () -> stager.addPoint("a", new int[]{0}));
        stager.close();
    }

    /**
     * Checks that the group of a mesh is the same instance that the mesh returns each time.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void getGroups_whenCalledTwice_returnsSameList() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.addPolygon("a", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                assertSame(mesh.getGroups(), mesh.getGroups());
            }
        }
    }

    /**
     * Asserts that the two triangles of a quad share a diagonal.
     *
     * @param values triangles, each corner with {@code stride} integers, the first one being the position.
     * @param stride integers of each corner.
     * @param offset index of the first integer of the two triangles.
     * @param d1     position of a corner of the diagonal.
     * @param d2     position of the other corner of the diagonal.
     */
    private static void assertDiagonal(final int[] values, final int stride, final int offset, final int d1,
                                       final int d2) {
        for (var t = 0; t < 2; t++) {
            var found1 = false;
            var found2 = false;
            for (var c = 0; c < TRIANGLE_CORNERS; c++) {
                final var position = values[offset + (t * 3 + c) * stride];
                found1 |= position == d1;
                found2 |= position == d2;
            }
            assertTrue(found1 && found2);
        }
    }

    /**
     * Adds the 4 corners of a unit square.
     *
     * @param stager stager.
     * @throws IOException if the test fails.
     */
    private static void addSquare(final MeshStager<String> stager) throws IOException {
        stager.addPosition(0, 0, 0);
        stager.addPosition(1, 0, 0);
        stager.addPosition(1, 1, 0);
        stager.addPosition(0, 1, 0);
    }

    /**
     * Adds the 4 corners of a concave quad whose reflex corner is the second one.
     *
     * @param stager stager.
     * @param x      offset in x.
     * @throws IOException if the test fails.
     */
    private static void addDart(final MeshStager<String> stager, final float x) throws IOException {
        for (var corner = 0; corner < SQUARE_VERTICES; corner++) {
            addDartCorner(stager, corner, x);
        }
    }

    /**
     * Adds a corner of the concave quad (0, 0), (2, 1), (4, 0), (2, 4).
     *
     * @param stager stager.
     * @param corner number of the corner.
     * @param x      offset in x.
     * @throws IOException if the test fails.
     */
    private static void addDartCorner(final MeshStager<String> stager, final int corner, final float x)
            throws IOException {
        final var xs = new float[]{0, 2, 4, 2};
        final var ys = new float[]{0, 1, 0, 4};
        stager.addPosition(x + xs[corner], ys[corner], 0);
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
     * Reads all the integers of a group of primitives.
     *
     * @param mesh  mesh.
     * @param group group.
     * @return integers, in order.
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    private static int[] ints(final StagedMesh<String> mesh, final PrimitiveGroup<String> group)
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
}
