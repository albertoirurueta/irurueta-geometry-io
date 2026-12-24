/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link IndexedChunkBuilder}.
 */
class IndexedChunkBuilderTest {

    /**
     * Seed of the random numbers.
     */
    private static final long SEED = 20260102L;

    /**
     * Shift that gives the memory limit of the staging blocks.
     */
    private static final int LIMIT_SHIFT = 20;

    /**
     * Number of vertices of the mesh whose corners are split.
     */
    private static final int SPLIT_VERTICES = 5;

    /**
     * Number of primitives of the mesh with several groups.
     */
    private static final long MESH_PRIMITIVES = 5L;

    /**
     * Number of integers of the corners of the mesh with every array.
     */
    private static final int MIXED_CORNER_INTS = 3;

    /**
     * Memory limit of the staging blocks.
     */
    private static final long LIMIT = 1L << LIMIT_SHIFT;

    /**
     * Name of the meshes of tests.
     */
    private static final String NAME = "mesh";

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Number of vertices of the square of tests.
     */
    private static final int SQUARE_VERTICES = 4;

    /**
     * Limit of vertices of a chunk that only holds a triangle.
     */
    private static final int LIMIT_THREE = 3;

    /**
     * Number of components of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of vertices of the random mesh.
     */
    private static final int RANDOM_VERTICES = 3000;

    /**
     * Number of triangles of the random mesh.
     */
    private static final int RANDOM_TRIANGLES = 6000;

    /**
     * Limit of vertices of the chunks of the random mesh.
     */
    private static final int RANDOM_LIMIT = 500;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Opaque 8-bit alpha.
     */
    private static final int OPAQUE = 255;

    /**
     * Slot of the normals of the tests with per-corner arrays.
     */
    private static final int NORMAL_SLOT = 1;

    /**
     * Slot of the attribute of the tests with per-corner arrays.
     */
    private static final int ATTRIBUTE_SLOT = 2;

    /**
     * Checks that a limit that cannot hold a triangle is rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenLimitCannotHoldTriangle_throwsGeometryDataException() throws Exception {
        try (var mesh = square()) {
            assertThrows(GeometryDataException.class, () -> new IndexedChunkBuilder<>(mesh, null, 2));
        }
    }

    /**
     * Checks that a limit of 2 is valid for a mesh of lines only.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenOnlyLinesAndLimitOfTwo_isValid() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(null, 1);
            addPositions(stager);
            stager.addLine("l", new int[]{0, 1});
            try (var mesh = stager.endMesh()) {
                final var builder = new IndexedChunkBuilder<>(mesh, null, 2);

                final var chunk = builder.next();

                assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
                assertArrayEquals(new int[]{0, 1}, chunk.getIndicesData());
                assertFalse(chunk.isNameAvailable());
            }
        }
    }

    /**
     * Checks a mesh with shared vertices: one chunk, with type, name, material, indices and bounds.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSharedVertices_returnsOneChunkWithSetData() throws Exception {
        final var material = new Material();
        try (var mesh = square()) {
            final var builder = new IndexedChunkBuilder<>(mesh, key -> material, GeometryReader.UNLIMITED_VERTICES);

            assertTrue(builder.hasNext());
            final var chunk = builder.next();

            assertFalse(builder.hasNext());
            assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
            assertSame(material, chunk.getMaterial());
            assertEquals(NAME, chunk.getName());
            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData());
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
            assertEquals(0.0f, chunk.getMinX());
            assertEquals(0.0f, chunk.getMinY());
            assertEquals(0.0f, chunk.getMinZ());
            assertEquals(1.0f, chunk.getMaxX());
            assertEquals(1.0f, chunk.getMaxY());
            assertEquals(0.0f, chunk.getMaxZ());
            assertFalse(chunk.isNormalsDataAvailable());
            assertFalse(chunk.isColorDataAvailable());
            assertFalse(chunk.areVertexAttributesAvailable());
            assertEquals(2L, builder.getReturnedPrimitives());
            assertEquals(2L, builder.getTotalPrimitives());
        }
    }

    /**
     * Checks that without material function or with a null material the chunk has no material.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNoMaterial_chunkHasNone() throws Exception {
        try (var mesh = square()) {
            final var first = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
            final var second = new IndexedChunkBuilder<>(mesh, key -> null, GeometryReader.UNLIMITED_VERTICES)
                    .next();

            assertFalse(first.isMaterialAvailable());
            assertFalse(second.isMaterialAvailable());
        }
    }

    /**
     * Checks that a corner that has different normals in different triangles is split into several vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenCornersHaveDifferentNormals_splitsVertices() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 2);
            stager.useNormals(NORMAL_SLOT);
            addPositions(stager);
            stager.addNormal(0, 0, 1);
            stager.addNormal(0, 1, 0);
            // the second triangle shares the corner of position 2, and has another normal in the one of position 0
            stager.addPolygon("k", new int[]{0, 0, 1, 0, 2, 0}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 1, 2, 0, 3, 1}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();

                assertEquals(SPLIT_VERTICES, chunk.getVerticesCoordinatesData().length / XYZ);
                assertArrayEquals(new int[]{0, 1, 2, 3, 2, 4}, chunk.getIndicesData());
                assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 0, 0, 0, 1, 0},
                        chunk.getVerticesCoordinatesData());
                assertArrayEquals(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1, 0},
                        chunk.getNormalsData());
            }
        }
    }

    /**
     * Checks that a limit of 3 vertices gives a chunk for each triangle that does not fit, and that a limit of 4 keeps
     * two triangles that share an edge.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenLimitsOfThreeAndFour_splitsAtTheLimit() throws Exception {
        try (var mesh = square()) {
            final var three = chunksOf(new IndexedChunkBuilder<>(mesh, null, LIMIT_THREE));
            final var four = chunksOf(new IndexedChunkBuilder<>(mesh, null, SQUARE_VERTICES));

            assertEquals(2, three.size());
            for (final var chunk : three) {
                assertEquals(LIMIT_THREE, chunk.getVerticesCoordinatesData().length / XYZ);
                assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
            }
            assertEquals(1, four.size());
            assertEquals(SQUARE_VERTICES, four.get(0).getVerticesCoordinatesData().length / XYZ);
        }
    }

    /**
     * Checks a triangle that repeats a vertex, which needs fewer vertices than corners.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenTriangleRepeatsVertex_countsItOnce() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.addPolygon("k", new int[]{0, 0, 1}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, LIMIT_THREE));

                assertEquals(1, chunks.size());
                assertArrayEquals(new int[]{0, 0, 1}, chunks.get(0).getIndicesData());
                assertEquals(2, chunks.get(0).getVerticesCoordinatesData().length / XYZ);
            }
        }
    }

    /**
     * Checks every array: normals, texture coordinates, colors with 3 and 4 components, and attributes, some indexed
     * by the position and some per corner.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenEveryArray_returnsThemForEachVertex() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, MIXED_CORNER_INTS);
            stager.useNormals(NORMAL_SLOT);
            stager.useTextureCoordinates(StagedMesh.BY_VERTEX);
            stager.useColors(RGBA, ATTRIBUTE_SLOT);
            stager.useAttribute("w", 2, StagedMesh.BY_VERTEX);
            addPositions(stager);
            for (var i = 0; i < SQUARE_VERTICES; i++) {
                stager.addTextureCoordinate(i, 2 * i);
                stager.addNormal(i, i, i);
                stager.addColor(i, i + 1, i + 2, OPAQUE - i);
                stager.addAttribute("w", new float[]{i, -i});
            }
            stager.addPolygon("k", new int[]{1, 1, 2, 2, 2, 3, 3, 3, 1}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();

                assertArrayEquals(new float[]{1, 0, 0, 1, 1, 0, 0, 1, 0}, chunk.getVerticesCoordinatesData());
                assertArrayEquals(new float[]{1, 1, 1, 2, 2, 2, 3, 3, 3}, chunk.getNormalsData());
                assertArrayEquals(new float[]{1, 2, 2, 4, 3, 6}, chunk.getTextureCoordinatesData());
                assertEquals(RGBA, chunk.getColorComponents());
                assertArrayEquals(new short[]{2, 3, 4, 253, 3, 4, 5, 252, 1, 2, 3, 254}, chunk.getColorData());
                final var attribute = chunk.getVertexAttribute("w");
                assertEquals(2, attribute.getComponents());
                assertArrayEquals(new float[]{1, -1, 2, -2, 3, -3}, attribute.getValues());
            }
        }
    }

    /**
     * Checks colors with 3 components.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenColorsHaveThreeComponents_returnsThree() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            stager.useColors(XYZ, StagedMesh.BY_VERTEX);
            addPositions(stager);
            for (var i = 0; i < SQUARE_VERTICES; i++) {
                stager.addColor(i, 2 * i, 3 * i, OPAQUE);
            }
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();

                assertEquals(XYZ, chunk.getColorComponents());
                assertArrayEquals(new short[]{0, 0, 0, 1, 2, 3, 2, 4, 6}, chunk.getColorData());
            }
        }
    }

    /**
     * Checks that groups are returned one after another, with their type and material, and that points have no
     * indices and are not shared.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSeveralGroups_returnsOneChunkForEachInOrder() throws Exception {
        final var red = new Material();
        final var blue = new Material();
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.addPolygon("red", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("blue", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            stager.addLine("red", new int[]{0, 3});
            stager.addPoint("red", new int[]{2});
            stager.addPoint("red", new int[]{2});
            try (var mesh = stager.endMesh()) {
                final var builder = new IndexedChunkBuilder<>(mesh, key -> "red".equals(key) ? red : blue,
                        LIMIT_THREE);
                final var chunks = new ArrayList<DataChunk>();
                while (builder.hasNext()) {
                    chunks.add(builder.next());
                }

                assertEquals(List.of(PrimitiveType.TRIANGLES, PrimitiveType.TRIANGLES, PrimitiveType.LINES,
                                PrimitiveType.POINTS),
                        chunks.stream().map(DataChunk::getPrimitiveType).toList());
                assertSame(red, chunks.get(0).getMaterial());
                assertSame(blue, chunks.get(1).getMaterial());
                final var points = chunks.get(3);
                assertNull(points.getIndicesData());
                assertArrayEquals(new float[]{1, 1, 0, 1, 1, 0}, points.getVerticesCoordinatesData());
                assertSame(red, points.getMaterial());
                assertEquals(MESH_PRIMITIVES, builder.getReturnedPrimitives());
                assertEquals(MESH_PRIMITIVES, builder.getTotalPrimitives());
            }
        }
    }

    /**
     * Checks a mesh whose triangles refer to vertices in random order: each chunk is within the limit and its
     * triangles have the coordinates of the original ones.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenRandomOrder_buildsEveryTriangleWithinTheLimit() throws Exception {
        final var random = new Random(SEED);
        final var triangles = new int[RANDOM_TRIANGLES * TRIANGLE_CORNERS];
        for (var i = 0; i < triangles.length; i++) {
            triangles[i] = random.nextInt(RANDOM_VERTICES);
        }
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            for (var i = 0; i < RANDOM_VERTICES; i++) {
                stager.addPosition(i, 2 * i, -i);
            }
            for (var t = 0; t < RANDOM_TRIANGLES; t++) {
                stager.addPolygon("k", new int[]{triangles[t * 3], triangles[t * 3 + 1], triangles[t * 3 + 2]},
                        TRIANGLE_CORNERS);
            }
            try (var mesh = stager.endMesh()) {
                final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, RANDOM_LIMIT));

                var next = 0;
                for (final var chunk : chunks) {
                    final var coordinates = chunk.getVerticesCoordinatesData();
                    assertTrue(coordinates.length / XYZ <= RANDOM_LIMIT);
                    for (final var index : chunk.getIndicesData()) {
                        assertEquals(triangles[next], (int) coordinates[index * XYZ]);
                        assertEquals(-triangles[next], (int) coordinates[index * XYZ + 2]);
                        next++;
                    }
                }
                assertEquals(triangles.length, next);
            }
        }
    }

    /**
     * Checks that a mesh without primitives has no chunks, and that asking for one fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNoPrimitives_throwsNoSuchElementException() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            try (var mesh = stager.endMesh()) {
                final var builder = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES);

                assertFalse(builder.hasNext());
                assertEquals(0L, builder.getTotalPrimitives());
                assertThrows(NoSuchElementException.class, builder::next);
            }
        }
    }

    /**
     * Checks that the maps of a builder are reused: a second chunk does not see the vertices of the first.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenSecondChunk_doesNotReuseVerticesOfTheFirst() throws Exception {
        try (var mesh = square()) {
            final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, LIMIT_THREE));

            assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0}, chunks.get(0).getVerticesCoordinatesData());
            assertArrayEquals(new float[]{0, 0, 0, 1, 1, 0, 0, 1, 0}, chunks.get(1).getVerticesCoordinatesData());
        }
    }

    /**
     * Creates a mesh of a square made of two triangles that share an edge.
     *
     * @return staged mesh.
     * @throws IOException           if something fails.
     * @throws GeometryDataException if something fails.
     */
    private static StagedMesh<String> square() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            return stager.endMesh();
        }
    }

    /**
     * Adds the 4 positions of a unit square.
     *
     * @param stager stager.
     * @throws IOException if something fails.
     */
    private static void addPositions(final MeshStager<String> stager) throws IOException {
        stager.addPosition(0, 0, 0);
        stager.addPosition(1, 0, 0);
        stager.addPosition(1, 1, 0);
        stager.addPosition(0, 1, 0);
    }

    /**
     * Gets all the chunks of a builder.
     *
     * @param builder builder.
     * @return chunks.
     * @throws IOException           if something fails.
     * @throws GeometryDataException if something fails.
     */
    private static List<DataChunk> chunksOf(final IndexedChunkBuilder<String> builder)
            throws IOException, GeometryDataException {
        final var result = new ArrayList<DataChunk>();
        while (builder.hasNext()) {
            result.add(builder.next());
        }
        return result;
    }
}
