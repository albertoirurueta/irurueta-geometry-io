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
     * Number of integers of each corner in the test with many indices.
     */
    private static final int MANY_CORNER_INTS = 7;

    /**
     * Number of positions of the dart that is borrowed.
     */
    private static final int DART_VERTICES = 4;

    /**
     * Values that precede the borrowed ones in their staging.
     */
    private static final float[] PADDING = {-9, -9};

    /**
     * Coordinates of a concave quad whose reflex corner is the second one.
     */
    private static final float[] DART = {0, 0, 0, 2, 1, 0, 4, 0, 0, 2, 4, 0};

    /**
     * Float values of the tests of new kinds of arrays.
     */
    private static final float[] FLOATS = {0.5f, 0.25f, 0.125f};

    /**
     * Number of components of the borrowed attribute.
     */
    private static final int PAIR = 2;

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
     * Checks the values of float colors, opacities and second texture coordinates.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenFloatColorsOpacitiesAndSecondTextureCoordinates_stagesTheirValues()
            throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addSquare(stager);
            stager.useFloatColors(StagedMesh.BY_VERTEX);
            stager.useOpacities(StagedMesh.CONSTANT);
            stager.useSecondTextureCoordinates(StagedMesh.BY_VERTEX);
            stager.addFloatColor(FLOATS[0], FLOATS[1], FLOATS[2]);
            stager.addOpacity(FLOATS[0]);
            stager.addSecondTextureCoordinate(FLOATS[1], FLOATS[2]);
            try (var mesh = stager.endMesh()) {
                assertArrayEquals(FLOATS, floats(mesh.getFloatColors()));
                assertArrayEquals(new float[]{FLOATS[0]}, floats(mesh.getOpacities()));
                assertEquals(StagedMesh.CONSTANT, mesh.getOpacities().slot());
                assertArrayEquals(new float[]{FLOATS[1], FLOATS[2]}, floats(mesh.getSecondTextureCoordinates()));
            }
        }
    }

    /**
     * Checks that values cannot be added to new kinds that were not declared.
     *
     * @throws IOException if the test fails.
     */
    @Test
    void addValues_whenNewKindsNotDeclared_throwsIllegalStateException() throws IOException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            assertThrows(IllegalStateException.class, () -> stager.addFloatColor(0, 0, 0));
            assertThrows(IllegalStateException.class, () -> stager.addOpacity(0));
            assertThrows(IllegalStateException.class, () -> stager.addSecondTextureCoordinate(0, 0));
        }
    }

    /**
     * Checks that corners can have more than 4 indices.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenMoreThanFourIndicesPerCorner_keepsAllOfThem() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, MANY_CORNER_INTS);
            addSquare(stager);
            stager.useAttribute("w", 1, MANY_CORNER_INTS - 1);
            for (var i = 0; i < SQUARE_VERTICES; i++) {
                stager.addAttribute("w", new float[]{i});
            }
            final var corners = IntStream.range(0, TRIANGLE_CORNERS * MANY_CORNER_INTS)
                    .map(i -> i / MANY_CORNER_INTS).toArray();
            stager.addPolygon("a", corners, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                assertArrayEquals(corners, ints(mesh, mesh.getGroups().get(0)));
            }
        }
    }

    /**
     * Checks that borrowed positions with an offset are used to triangulate and survive closing.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void beginMesh_whenPositionsBorrowed_triangulatesWithThemAndDoesNotDeleteThem()
            throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var values = staged(staging, PADDING, DART);
            stager.beginMesh(NAME, 1, values, (long) PADDING.length * Float.BYTES, DART_VERTICES);
            stager.addPolygon("a", new int[]{0, 1, 2, 3}, QUAD_CORNERS);
            final var mesh = stager.endMesh();
            assertSame(values, mesh.getPositions().staging());
            assertEquals(DART_VERTICES, mesh.getPositions().count());
            assertDiagonal(ints(mesh, mesh.getGroups().get(0)), 1, 0, 1, DART_VERTICES - 1);
            mesh.close();
            assertTrue(Files.exists(values.getPath()));
        }
    }

    /**
     * Checks that positions cannot be added when they are borrowed.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void addPosition_whenPositionsBorrowed_throwsIllegalStateException() throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1, staged(staging, DART), 0, DART_VERTICES);
            assertThrows(IllegalStateException.class, () -> stager.addPosition(0, 0, 0));
        }
    }

    /**
     * Checks that every kind of array can be borrowed from one staging, and that it is not deleted.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void borrow_whenAllArraysShareOneStaging_describesThemAndDoesNotDeleteIt()
            throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var values = staged(staging, DART);
            stager.beginMesh(NAME, 1, values, 0, DART_VERTICES);
            stager.borrowNormals(values, 0, 1, StagedMesh.CONSTANT);
            stager.borrowTextureCoordinates(values, Float.BYTES, 1, StagedMesh.CONSTANT);
            stager.borrowSecondTextureCoordinates(values, 2L * Float.BYTES, 1, StagedMesh.CONSTANT);
            stager.borrowColors(RGB_COMPONENTS, values, 0, 1, StagedMesh.CONSTANT);
            stager.borrowFloatColors(values, 3L * Float.BYTES, 1, StagedMesh.CONSTANT);
            stager.borrowOpacities(values, 4L * Float.BYTES, 1, StagedMesh.CONSTANT);
            stager.borrowAttribute("w", PAIR, values, 5L * Float.BYTES, 1, StagedMesh.CONSTANT);
            assertEquals(0, stager.bufferedBytes());
            stager.releaseBuffers();
            final var mesh = stager.endMesh();
            final var arrays = List.of(mesh.getNormals(), mesh.getTextureCoordinates(),
                    mesh.getSecondTextureCoordinates(), mesh.getColors(), mesh.getFloatColors(), mesh.getOpacities(),
                    mesh.getAttributes().get(0));
            for (final var array : arrays) {
                assertSame(values, array.staging());
                assertEquals(1, array.count());
            }
            assertArrayEquals(new float[]{DART[5], DART[6]}, floats(mesh.getAttributes().get(0)));
            assertArrayEquals(new float[]{DART[3], DART[4], DART[5]}, floats(mesh.getFloatColors()));
            mesh.close();
            assertTrue(Files.exists(values.getPath()));
        }
    }

    /**
     * Checks that closing a stager whose mesh is not finished keeps the borrowed staging.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void close_whenMeshWithBorrowedArraysInProgress_doesNotDeleteTheirStaging()
            throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var values = staged(staging, DART);
            stager.beginMesh(NAME, 1, values, 0, DART_VERTICES);
            stager.borrowNormals(values, 0, DART_VERTICES, StagedMesh.BY_VERTEX);
            stager.close();
            assertTrue(Files.exists(values.getPath()));
        }
    }

    /**
     * Checks that values cannot be added to a borrowed array, and that it cannot be declared twice.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void borrowNormals_whenDeclaredOrAddedTo_throwsIllegalStateException() throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var values = staged(staging, DART);
            stager.beginMesh(NAME, 1);
            stager.borrowNormals(values, 0, 1, StagedMesh.CONSTANT);
            assertThrows(IllegalStateException.class, () -> stager.addNormal(0, 0, 1));
            assertThrows(IllegalStateException.class, () -> stager.useNormals(0));
            assertThrows(IllegalStateException.class,
                    () -> stager.borrowNormals(values, 0, 1, StagedMesh.CONSTANT));
        }
    }

    /**
     * Checks that a negative offset or count of a borrowed array is rejected.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void borrow_whenOffsetOrCountNegative_throwsIllegalArgumentException() throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var values = staged(staging, DART);
            assertThrows(IllegalArgumentException.class, () -> stager.beginMesh(NAME, 1, values, -1, 1));
            assertThrows(IllegalArgumentException.class, () -> stager.beginMesh(NAME, 1, values, 0, -1));
            stager.beginMesh(NAME, 1);
            assertThrows(IllegalArgumentException.class, () -> stager.borrowOpacities(values, -1, 1, 0));
            assertThrows(IllegalArgumentException.class, () -> stager.borrowOpacities(values, 0, -1, 0));
        }
    }

    /**
     * Checks an index that is out of the range of a borrowed array.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenIndexOfBorrowedArrayOutOfRange_throwsGeometryDataException()
            throws IOException, GeometryDataException {
        try (var staging = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var values = staged(staging, DART);
            stager.beginMesh(NAME, 2, values, 0, DART_VERTICES);
            stager.borrowOpacities(values, 0, 1, 1);
            stager.addPolygon("a", new int[]{0, 0, 1, 0, 2, 1}, TRIANGLE_CORNERS);
            assertThrows(GeometryDataException.class, stager::endMesh);
            assertTrue(Files.exists(values.getPath()));
        }
    }

    /**
     * Checks that a constant array without elements is an error.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void endMesh_whenConstantArrayIsEmpty_throwsGeometryDataException() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            stager.useOpacities(StagedMesh.CONSTANT);
            assertThrows(GeometryDataException.class, stager::endMesh);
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


    /**
     * Writes floats in a staging.
     *
     * @param owner  scene that deletes the file.
     * @param values arrays of values, written one after another.
     * @return finished staging.
     * @throws IOException if the test fails.
     */
    private static ChunkStaging staged(final StagedScene owner, final float[]... values) throws IOException {
        final var staging = new ChunkStaging();
        owner.own(staging);
        staging.begin();
        for (final var array : values) {
            for (final var value : array) {
                staging.putFloat(value);
            }
        }
        staging.end();
        return staging;
    }
}
