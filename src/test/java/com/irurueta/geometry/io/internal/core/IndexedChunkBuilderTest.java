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

import com.irurueta.geometry.io.AnimatableReader;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.VertexAnimation;
import com.irurueta.geometry.io.VertexFrames;
import java.io.IOException;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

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
     * Number of integers of the corners of a mesh with positions and normals.
     */
    private static final int NORMAL_CORNER_INTS = 2;

    /**
     * Number of normals of the square with a normal for each corner.
     */
    private static final int CORNER_NORMALS = 6;

    /**
     * Number of frames of the vertex animations of tests.
     */
    private static final int FRAMES = 2;

    /**
     * Times of the frames of the vertex animations of tests.
     */
    private static final double[] FRAME_TIMES = {0.0, 1.0};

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
     * Number of joints of the skins of tests.
     */
    private static final int JOINTS = 40;

    /**
     * Number of influences of the deformations with more than one.
     */
    private static final int TWO_INFLUENCES = 2;

    /**
     * Limit of joints that holds the joints of one triangle of one influence.
     */
    private static final int JOINT_LIMIT = 3;

    /**
     * Limit of joints of the random mesh.
     */
    private static final int RANDOM_JOINT_LIMIT = 12;

    /**
     * Weight of the first influence of the random mesh.
     */
    private static final float FIRST_WEIGHT = 0.75f;

    /**
     * Weight of the second influence of the random mesh.
     */
    private static final float SECOND_WEIGHT = 0.25f;

    /**
     * Default weight of the morph targets of tests.
     */
    private static final double DEFAULT_WEIGHT = 0.5;

    /**
     * Name of the morph targets of tests.
     */
    private static final String TARGET_NAME = "target";

    /**
     * Color of the tests of float colors, one for each corner of the square.
     */
    private static final float[] SQUARE_COLORS = {
            0.1f, 0.2f, 0.3f, 0.4f, 0.5f, 0.6f, 0.7f, 0.8f, 0.9f, 0.15f, 0.25f, 0.35f};

    /**
     * Opacity of each corner of the square.
     */
    private static final float[] SQUARE_OPACITIES = {0.5f, 0.25f, 0.75f, 0.125f};

    /**
     * Second texture coordinates of each corner of the square.
     */
    private static final float[] SQUARE_SECOND_UVS = {0, 1, 2, 3, 4, 5, 6, 7};

    /**
     * Values that precede the borrowed ones in their staging.
     */
    private static final float BORROWED_PADDING = -7f;

    /**
     * Constant texture coordinate.
     */
    private static final float[] CONSTANT_UV = {2, 3};

    /**
     * Constant second texture coordinate.
     */
    private static final float[] CONSTANT_SECOND_UV = {4, 5};

    /**
     * Constant color, without alpha.
     */
    private static final int[] CONSTANT_COLOR = {1, 2, 3};

    /**
     * Colors of the square when the color is constant and opaque.
     */
    private static final short[] CONSTANT_COLORS = {
            1, 2, 3, 255, 1, 2, 3, 255, 1, 2, 3, 255, 1, 2, 3, 255};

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
     * Checks that a position that gives several vertices, because they have different normals, gives all of them the
     * same influences and deltas, both for relative targets and for targets with positions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenDeformedPositionIsSplit_verticesShareInfluencesAndDeltas() throws Exception {
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, TWO_INFLUENCES);
            stager.useNormals(NORMAL_SLOT);
            addPositions(stager);
            stager.addNormal(0, 0, 1);
            stager.addNormal(0, 1, 0);
            stager.addPolygon("k", new int[]{0, 0, 1, 0, 2, 0}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 1, 2, 0, 3, 0}, TRIANGLE_CORNERS);
            final var mesh = stager.endMesh();
            scene.own(mesh);
            final var influences = influences(scene, 1, new int[]{3, 2, 1, 0}, new float[]{1, 1, 1, 1});
            final var relative = target(scene, true, 1, 0, 0, 2, 0, 0, 3, 0, 0, 4, 0, 0);
            final var absolute = target(scene, false, 0, 0, 1, 1, 0, 2, 1, 1, 3, 0, 1, 4);
            final var skin = skin(JOINTS);
            final var deformation = new StagedDeformation(skin, influences, List.of(relative, absolute));

            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES, deformation,
                    AnimatableReader.UNLIMITED_JOINTS).next();

            // vertices 0 and 3 are the same position with different normals
            assertArrayEquals(new int[]{0, 1, 2, 3, 2, 4}, chunk.getIndicesData());
            assertSame(skin, chunk.getSkin());
            assertEquals(1, chunk.getInfluencesPerVertex());
            assertArrayEquals(new short[]{3, 2, 1, 3, 0}, chunk.getJointIndicesData());
            assertArrayEquals(new float[]{1, 1, 1, 1, 1}, chunk.getJointWeightsData());
            assertNull(chunk.getJointPalette());
            final var targets = chunk.getMorphTargets();
            assertEquals(2, targets.size());
            assertEquals(TARGET_NAME, targets.getFirst().getName());
            assertEquals(DEFAULT_WEIGHT, targets.getFirst().getDefaultWeight());
            assertArrayEquals(new float[]{1, 0, 0, 2, 0, 0, 3, 0, 0, 1, 0, 0, 4, 0, 0},
                    targets.getFirst().getPositionDeltas());
            assertArrayEquals(new float[]{0, 0, 1, 0, 0, 2, 0, 0, 3, 0, 0, 1, 0, 0, 4},
                    targets.get(1).getPositionDeltas());
            assertNull(targets.getFirst().getNormalDeltas());
            assertNull(targets.get(1).getNormalDeltas());
        }
    }

    /**
     * Checks that the chunks of a mesh divided by the limit of vertices have the influences of their own vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenDeformedAndDividedByVertices_eachChunkHasItsInfluences() throws Exception {
        try (var scene = new StagedScene(); var mesh = square()) {
            final var influences = influences(scene, 1, new int[]{0, 1, 2, 3}, new float[]{1, 1, 1, 1});
            final var deformation = new StagedDeformation(skin(JOINTS), influences, null);

            final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, LIMIT_THREE, deformation,
                    AnimatableReader.UNLIMITED_JOINTS));

            assertEquals(2, chunks.size());
            assertArrayEquals(new short[]{0, 1, 2}, chunks.get(0).getJointIndicesData());
            assertArrayEquals(new short[]{0, 2, 3}, chunks.get(1).getJointIndicesData());
            assertFalse(chunks.get(0).areMorphTargetsAvailable());
        }
    }

    /**
     * Checks that a chunk ends when the joints of the next triangle do not fit, and that every chunk has its own
     * palette with remapped indices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenJointLimit_dividesByJointsAndRemapsToThePalette() throws Exception {
        try (var scene = new StagedScene(); var mesh = square()) {
            final var influences = influences(scene, 1, new int[]{30, 20, 10, 5}, new float[]{1, 1, 1, 1});
            final var deformation = new StagedDeformation(skin(JOINTS), influences, null);

            final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES,
                    deformation, JOINT_LIMIT));

            assertEquals(2, chunks.size());
            assertArrayEquals(new int[]{10, 20, 30}, chunks.get(0).getJointPalette());
            assertArrayEquals(new short[]{2, 1, 0}, chunks.get(0).getJointIndicesData());
            assertArrayEquals(new int[]{5, 10, 30}, chunks.get(1).getJointPalette());
            assertArrayEquals(new short[]{2, 1, 0}, chunks.get(1).getJointIndicesData());
        }
    }

    /**
     * Checks that triangles whose joints fit together stay in a chunk, and that joints without weight do not take a
     * place of the palette.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenJointsFit_keepsOneChunkAndIgnoresJointsWithoutWeight() throws Exception {
        try (var scene = new StagedScene(); var mesh = square()) {
            final var influences = influences(scene, TWO_INFLUENCES, new int[]{7, 1, 8, 2, 9, 3, 8, 4},
                    new float[]{1, 0, 1, 0, 1, 0, 1, 0});
            final var deformation = new StagedDeformation(skin(JOINTS), influences, null);

            final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES,
                    deformation, JOINT_LIMIT));

            assertEquals(1, chunks.size());
            assertArrayEquals(new int[]{7, 8, 9}, chunks.getFirst().getJointPalette());
            assertArrayEquals(new short[]{0, 0, 1, 0, 2, 0, 1, 0}, chunks.getFirst().getJointIndicesData());
            assertEquals(TWO_INFLUENCES, chunks.getFirst().getInfluencesPerVertex());
        }
    }

    /**
     * Checks that lines and points are divided by joints, and that a point that is repeated gives its influences to
     * each of its vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenLinesAndPointsWithJointLimit_dividesThem() throws Exception {
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.addLine("l", new int[]{0, 1});
            stager.addLine("l", new int[]{1, 2});
            stager.addPoint("p", new int[]{3});
            stager.addPoint("p", new int[]{3});
            stager.addPoint("p", new int[]{0});
            final var mesh = stager.endMesh();
            scene.own(mesh);
            final var influences = influences(scene, 1, new int[]{4, 5, 6, 7}, new float[]{1, 1, 1, 1});
            final var deformation = new StagedDeformation(skin(JOINTS), influences, null);

            final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES,
                    deformation, TWO_INFLUENCES));

            final var lines = chunks.stream().filter(c -> c.getPrimitiveType() == PrimitiveType.LINES).toList();
            final var points = chunks.stream().filter(c -> c.getPrimitiveType() == PrimitiveType.POINTS).toList();
            assertEquals(2, lines.size());
            assertArrayEquals(new int[]{4, 5}, lines.get(0).getJointPalette());
            assertArrayEquals(new int[]{5, 6}, lines.get(1).getJointPalette());
            assertEquals(1, points.size());
            assertArrayEquals(new int[]{4, 7}, points.getFirst().getJointPalette());
            assertArrayEquals(new short[]{1, 1, 0}, points.getFirst().getJointIndicesData());
        }
    }

    /**
     * Checks that a limit of joints that cannot hold a triangle is rejected instead of giving empty chunks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenJointLimitCannotHoldTriangle_throwsGeometryDataException() throws Exception {
        try (var scene = new StagedScene(); var mesh = square()) {
            final var influences = influences(scene, 1, new int[]{0, 1, 2, 3}, new float[]{1, 1, 1, 1});
            final var deformation = new StagedDeformation(skin(JOINTS), influences, null);
            final var builder = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES, deformation,
                    TWO_INFLUENCES);

            assertThrows(GeometryDataException.class, builder::next);
        }
    }

    /**
     * Checks that a deformation with targets only has no palette, although there is a limit of joints.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenOnlyTargetsAndJointLimit_hasNoSkinNorPalette() throws Exception {
        try (var scene = new StagedScene(); var mesh = square()) {
            final var deformation = new StagedDeformation(null, null,
                    List.of(target(scene, true, 1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4)));

            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES, deformation,
                    JOINT_LIMIT).next();

            assertFalse(chunk.isSkinAvailable());
            assertFalse(chunk.isJointPaletteAvailable());
            assertFalse(chunk.isJointIndicesDataAvailable());
            assertFalse(chunk.isJointWeightsDataAvailable());
            assertArrayEquals(new float[]{1, 1, 1, 2, 2, 2, 3, 3, 3, 4, 4, 4},
                    chunk.getMorphTargets().getFirst().getPositionDeltas());
        }
    }

    /**
     * Checks that without a deformation the chunks have nothing that deforms them.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenNoDeformation_chunkIsNotDeformed() throws Exception {
        try (var mesh = square()) {
            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES, null,
                    JOINT_LIMIT).next();

            assertFalse(chunk.isSkinAvailable());
            assertFalse(chunk.isJointIndicesDataAvailable());
            assertFalse(chunk.areMorphTargetsAvailable());
            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
        }
    }

    /**
     * Checks that triangles in random order, divided by vertices and joints, keep the influences and deltas of their
     * positions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenRandomOrderAndLimits_keepsInfluencesAndDeltas() throws Exception {
        final var random = new Random(SEED);
        final var triangles = new int[RANDOM_TRIANGLES * TRIANGLE_CORNERS];
        for (var i = 0; i < triangles.length; i++) {
            triangles[i] = random.nextInt(RANDOM_VERTICES);
        }
        final var joints = new int[RANDOM_VERTICES * TWO_INFLUENCES];
        final var weights = new float[RANDOM_VERTICES * TWO_INFLUENCES];
        final var positions = new float[RANDOM_VERTICES * XYZ];
        for (var i = 0; i < RANDOM_VERTICES; i++) {
            joints[TWO_INFLUENCES * i] = random.nextInt(JOINTS);
            joints[TWO_INFLUENCES * i + 1] = random.nextInt(JOINTS);
            weights[TWO_INFLUENCES * i] = FIRST_WEIGHT;
            weights[TWO_INFLUENCES * i + 1] = SECOND_WEIGHT;
            positions[XYZ * i] = 2.0f * i;
        }
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            for (var i = 0; i < RANDOM_VERTICES; i++) {
                stager.addPosition(i, 0, 0);
            }
            for (var t = 0; t < RANDOM_TRIANGLES; t++) {
                stager.addPolygon("k", new int[]{triangles[t * 3], triangles[t * 3 + 1], triangles[t * 3 + 2]},
                        TRIANGLE_CORNERS);
            }
            final var mesh = stager.endMesh();
            scene.own(mesh);
            final var deformation = new StagedDeformation(skin(JOINTS),
                    influences(scene, TWO_INFLUENCES, joints, weights), List.of(target(scene, false, positions)));

            final var chunks = chunksOf(new IndexedChunkBuilder<>(mesh, null, RANDOM_LIMIT, deformation,
                    RANDOM_JOINT_LIMIT));

            var next = 0;
            for (final var chunk : chunks) {
                final var coordinates = chunk.getVerticesCoordinatesData();
                final var palette = chunk.getJointPalette();
                assertTrue(coordinates.length / XYZ <= RANDOM_LIMIT);
                assertTrue(palette.length <= RANDOM_JOINT_LIMIT);
                for (final var index : chunk.getIndicesData()) {
                    final var position = triangles[next++];
                    for (var k = 0; k < TWO_INFLUENCES; k++) {
                        final var slot = TWO_INFLUENCES * index + k;
                        assertEquals(joints[TWO_INFLUENCES * position + k],
                                palette[chunk.getJointIndicesData()[slot]]);
                        assertEquals(weights[TWO_INFLUENCES * position + k], chunk.getJointWeightsData()[slot]);
                    }
                    assertEquals(position,
                            (int) chunk.getMorphTargets().getFirst().getPositionDeltas()[XYZ * index]);
                }
            }
            assertEquals(triangles.length, next);
        }
    }

    /**
     * Checks that the normal deltas of targets are read by position, so vertices split by their normals share them,
     * that they are deltas also for targets with positions, and that targets without normals do not change.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenTargetsHaveNormals_readsNormalDeltasForEveryVertexOfEachPosition() throws Exception {
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, NORMAL_CORNER_INTS);
            stager.useNormals(NORMAL_SLOT);
            addPositions(stager);
            stager.addNormal(0, 0, 1);
            stager.addNormal(0, 1, 0);
            stager.addPolygon("k", new int[]{0, 0, 1, 0, 2, 0}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 1, 2, 0, 3, 0}, TRIANGLE_CORNERS);
            final var mesh = stager.endMesh();
            scene.own(mesh);
            final var values = new float[]{1, 0, 0, 2, 0, 0, 3, 0, 0, 4, 0, 0};
            final var normals = new float[]{0, 0, 1, 0, 0, 2, 0, 0, 3, 0, 0, 4};
            final var relative = withNormals(scene, target(scene, true, values), normals);
            final var absolute = withNormals(scene, target(scene, false, values), normals);
            final var plain = target(scene, true, values);
            final var deformation = new StagedDeformation(null, null, List.of(relative, absolute, plain));

            final var targets = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES, deformation,
                    AnimatableReader.UNLIMITED_JOINTS).next().getMorphTargets();

            // vertices 0 and 3 are the same position with different normals
            final var expected = new float[]{0, 0, 1, 0, 0, 2, 0, 0, 3, 0, 0, 1, 0, 0, 4};
            assertArrayEquals(expected, targets.getFirst().getNormalDeltas());
            assertArrayEquals(expected, targets.get(1).getNormalDeltas());
            assertNull(targets.get(2).getNormalDeltas());
            assertArrayEquals(new float[]{1, 0, 0, 2, 0, 0, 3, 0, 0, 1, 0, 0, 4, 0, 0},
                    targets.get(2).getPositionDeltas());
        }
    }

    /**
     * Checks that the normal deltas of targets are ignored if the mesh has no normals.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenTargetHasNormalsButMeshDoesNot_hasNoNormalDeltas() throws Exception {
        try (var scene = new StagedScene(); var mesh = square()) {
            final var values = new float[]{1, 0, 0, 2, 0, 0, 3, 0, 0, 4, 0, 0};
            final var deformation = new StagedDeformation(null, null,
                    List.of(withNormals(scene, target(scene, true, values), values)));

            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES, deformation,
                    AnimatableReader.UNLIMITED_JOINTS).next();

            assertNull(chunk.getMorphTargets().getFirst().getNormalDeltas());
            assertArrayEquals(values, chunk.getMorphTargets().getFirst().getPositionDeltas());
        }
    }

    /**
     * Checks that float colors without opacities have 3 components, and second texture coordinates are set.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void next_whenFloatColorsAndSecondTextureCoordinates_setsThem() throws IOException, GeometryDataException {
        try (var mesh = coloredSquare(true, false);
             var other = coloredSquare(false, false)) {
            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
            assertEquals(XYZ, chunk.getColorComponents());
            assertArrayEquals(SQUARE_COLORS, chunk.getFloatColorData());
            assertArrayEquals(SQUARE_SECOND_UVS, chunk.getSecondTextureCoordinatesData());
            assertNull(new IndexedChunkBuilder<>(other, null, GeometryReader.UNLIMITED_VERTICES).next()
                    .getFloatColorData());
        }
    }

    /**
     * Checks that float colors with opacities have 4 components.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void next_whenFloatColorsAndOpacities_setsFourComponents() throws IOException, GeometryDataException {
        try (var mesh = coloredSquare(true, true)) {
            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
            assertEquals(RGBA, chunk.getColorComponents());
            final var expected = new float[SQUARE_VERTICES * RGBA];
            for (var v = 0; v < SQUARE_VERTICES; v++) {
                System.arraycopy(SQUARE_COLORS, v * XYZ, expected, v * RGBA, XYZ);
                expected[v * RGBA + XYZ] = SQUARE_OPACITIES[v];
            }
            assertArrayEquals(expected, chunk.getFloatColorData());
        }
    }

    /**
     * Checks that opacities without colors give white colors.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void next_whenOnlyOpacities_colorsAreWhite() throws IOException, GeometryDataException {
        try (var mesh = coloredSquare(false, true)) {
            final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
            final var expected = new float[SQUARE_VERTICES * RGBA];
            for (var v = 0; v < SQUARE_VERTICES; v++) {
                Arrays.fill(expected, v * RGBA, v * RGBA + XYZ, 1.0f);
                expected[v * RGBA + XYZ] = SQUARE_OPACITIES[v];
            }
            assertEquals(RGBA, chunk.getColorComponents());
            assertArrayEquals(expected, chunk.getFloatColorData());
        }
    }

    /**
     * Checks that every kind of constant array gives its first element to every vertex without splitting them.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void next_whenConstantArrays_repeatsTheirFirstElementAndSharesVertices() throws IOException, GeometryDataException {
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.borrowNormals(floats(scene, new float[]{0, 0, 1, 1, 0, 0}), 0, 2, StagedMesh.CONSTANT);
            stager.useTextureCoordinates(StagedMesh.CONSTANT);
            stager.useSecondTextureCoordinates(StagedMesh.CONSTANT);
            stager.useColors(RGBA, StagedMesh.CONSTANT);
            stager.useFloatColors(StagedMesh.CONSTANT);
            stager.useOpacities(StagedMesh.CONSTANT);
            stager.useAttribute("w", 1, StagedMesh.CONSTANT);
            stager.addTextureCoordinate(CONSTANT_UV[0], CONSTANT_UV[1]);
            stager.addSecondTextureCoordinate(CONSTANT_SECOND_UV[0], CONSTANT_SECOND_UV[1]);
            stager.addColor(CONSTANT_COLOR[0], CONSTANT_COLOR[1], CONSTANT_COLOR[2], OPAQUE);
            stager.addFloatColor(SQUARE_COLORS[0], SQUARE_COLORS[1], SQUARE_COLORS[2]);
            stager.addOpacity(SQUARE_OPACITIES[0]);
            stager.addAttribute("w", new float[]{BORROWED_PADDING});
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
                assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, chunk.getIndicesData());
                assertArrayEquals(repeat(0, 0, 1), chunk.getNormalsData());
                assertArrayEquals(repeat(CONSTANT_UV), chunk.getTextureCoordinatesData());
                assertArrayEquals(repeat(CONSTANT_SECOND_UV), chunk.getSecondTextureCoordinatesData());
                assertArrayEquals(CONSTANT_COLORS,
                        chunk.getColorData());
                assertArrayEquals(repeat(SQUARE_COLORS[0], SQUARE_COLORS[1], SQUARE_COLORS[2], SQUARE_OPACITIES[0]),
                        chunk.getFloatColorData());
                assertArrayEquals(repeat(BORROWED_PADDING), chunk.getVertexAttributes().get(0).getValues());
            }
        }
    }

    /**
     * Checks two borrowed arrays of one staging, read from their offsets after the stager is closed.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void next_whenTwoArraysBorrowedFromOneStaging_readsEachFromItsOffset() throws IOException, GeometryDataException {
        try (var scene = new StagedScene()) {
            final var values = floats(scene, new float[]{BORROWED_PADDING, 0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0,
                    0, 1, 2, 3, 4, 5, 6, 7});
            final var positionsOffset = (long) Float.BYTES;
            final var uvOffset = positionsOffset + (long) SQUARE_VERTICES * XYZ * Float.BYTES;
            final StagedMesh<String> mesh;
            try (var stager = new MeshStager<String>(LIMIT)) {
                stager.beginMesh(NAME, 1, values, positionsOffset, SQUARE_VERTICES);
                stager.borrowTextureCoordinates(values, uvOffset, SQUARE_VERTICES, StagedMesh.BY_VERTEX);
                stager.addPolygon("k", new int[]{0, 1, 2, 3}, SQUARE_VERTICES);
                mesh = stager.endMesh();
            }
            try (mesh) {
                final var chunk = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
                final var coordinates = chunk.getVerticesCoordinatesData();
                final var uvs = chunk.getTextureCoordinatesData();
                for (var v = 0; v < SQUARE_VERTICES; v++) {
                    // the u of each position is twice its number
                    final var vertex = (int) uvs[v * 2] / 2;
                    assertEquals(vertex == 1 || vertex == 2 ? 1 : 0, coordinates[v * XYZ]);
                    assertEquals(vertex >= 2 ? 1 : 0, coordinates[v * XYZ + 1]);
                }
            }
        }
    }

    /**
     * Checks that with normals of each vertex, the elements of positions and normals are the positions of the mesh.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedNormalsByVertex_bindsPositionsAndNormals() throws Exception {
        try (var mesh = normalSquare(StagedMesh.BY_VERTEX, SQUARE_VERTICES, new int[]{0, 1, 2},
                new int[]{0, 2, 3})) {
            final var animation = animation(SQUARE_VERTICES, SQUARE_VERTICES);

            final var chunk = animatedChunks(mesh, animation, GeometryReader.UNLIMITED_VERTICES).getFirst();

            final var binding = chunk.getVertexAnimation();
            assertSame(animation, binding.getAnimation());
            assertArrayEquals(new int[]{0, 1, 2, 3}, binding.getPositionElements());
            assertArrayEquals(new int[]{0, 1, 2, 3}, binding.getNormalElements());
        }
    }

    /**
     * Checks that with normals of each corner, the split vertices share their position and have their own normal.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedNormalsByCorner_splitVerticesSharePositionElements() throws Exception {
        try (var mesh = normalSquare(NORMAL_SLOT, CORNER_NORMALS, new int[]{0, 0, 1, 1, 2, 2},
                new int[]{0, 3, 2, 4, 3, 5})) {
            final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, CORNER_NORMALS),
                    GeometryReader.UNLIMITED_VERTICES).getFirst();

            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3},
                    chunk.getVertexAnimation().getPositionElements());
            assertArrayEquals(new int[]{0, 1, 2, 3, 4, 5}, chunk.getVertexAnimation().getNormalElements());
        }
    }

    /**
     * Checks that with normals of each face, the elements of normals are the faces of the vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedNormalsByFace_bindsTheFaceOfEachVertex() throws Exception {
        try (var mesh = normalSquare(NORMAL_SLOT, 2, new int[]{0, 0, 1, 0, 2, 0}, new int[]{0, 1, 2, 1, 3, 1})) {
            final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, 2),
                    GeometryReader.UNLIMITED_VERTICES).getFirst();

            assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3},
                    chunk.getVertexAnimation().getPositionElements());
            assertArrayEquals(new int[]{0, 0, 0, 1, 1, 1}, chunk.getVertexAnimation().getNormalElements());
        }
    }

    /**
     * Checks that a constant normal gives its element to every vertex.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedNormalIsConstant_bindsTheFirstElement() throws Exception {
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.borrowNormals(floats(scene, new float[]{0, 0, 1}), 0, 1, StagedMesh.CONSTANT);
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, 1),
                        GeometryReader.UNLIMITED_VERTICES).getFirst();

                assertArrayEquals(new int[]{0, 1, 2, 3}, chunk.getVertexAnimation().getPositionElements());
                assertArrayEquals(new int[]{0, 0, 0, 0}, chunk.getVertexAnimation().getNormalElements());
            }
        }
    }

    /**
     * Checks that an animation of positions only binds no normals, even if the mesh has normals.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenOnlyPositionsAreAnimated_bindsNoNormals() throws Exception {
        try (var mesh = normalSquare(StagedMesh.BY_VERTEX, SQUARE_VERTICES, new int[]{0, 1, 2},
                new int[]{0, 2, 3})) {
            final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, 0),
                    GeometryReader.UNLIMITED_VERTICES).getFirst();

            assertArrayEquals(new int[]{0, 1, 2, 3}, chunk.getVertexAnimation().getPositionElements());
            assertNull(chunk.getVertexAnimation().getNormalElements());
        }
    }

    /**
     * Checks that an animation of normals only binds no positions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenOnlyNormalsAreAnimated_bindsNoPositions() throws Exception {
        try (var mesh = normalSquare(StagedMesh.BY_VERTEX, SQUARE_VERTICES, new int[]{0, 1, 2},
                new int[]{0, 2, 3})) {
            final var chunk = animatedChunks(mesh, animation(0, SQUARE_VERTICES),
                    GeometryReader.UNLIMITED_VERTICES).getFirst();

            assertNull(chunk.getVertexAnimation().getPositionElements());
            assertArrayEquals(new int[]{0, 1, 2, 3}, chunk.getVertexAnimation().getNormalElements());
        }
    }

    /**
     * Checks that every point has its own position, also when points share it.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedPoints_bindsThePositionOfEachPoint() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.addPoint("k", new int[]{2});
            stager.addPoint("k", new int[]{0});
            stager.addPoint("k", new int[]{2});
            try (var mesh = stager.endMesh()) {
                final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, 0),
                        GeometryReader.UNLIMITED_VERTICES).getFirst();

                assertArrayEquals(new int[]{2, 0, 2}, chunk.getVertexAnimation().getPositionElements());
            }
        }
    }

    /**
     * Checks that the vertices of lines are bound to their positions.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedLines_bindsThePositionOfEachVertex() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.addLine("k", new int[]{3, 1});
            stager.addLine("k", new int[]{1, 2});
            try (var mesh = stager.endMesh()) {
                final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, 0),
                        GeometryReader.UNLIMITED_VERTICES).getFirst();

                assertArrayEquals(new int[]{3, 1, 2}, chunk.getVertexAnimation().getPositionElements());
            }
        }
    }

    /**
     * Checks that each chunk of a divided mesh has the binding of its own vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimatedMeshIsDivided_eachChunkHasItsOwnBinding() throws Exception {
        try (var mesh = normalSquare(NORMAL_SLOT, 2, new int[]{0, 0, 1, 0, 2, 0}, new int[]{0, 1, 2, 1, 3, 1})) {
            final var chunks = animatedChunks(mesh, animation(SQUARE_VERTICES, 2), LIMIT_THREE);

            assertEquals(2, chunks.size());
            assertArrayEquals(new int[]{0, 1, 2}, chunks.getFirst().getVertexAnimation().getPositionElements());
            assertArrayEquals(new int[]{0, 0, 0}, chunks.getFirst().getVertexAnimation().getNormalElements());
            assertArrayEquals(new int[]{0, 2, 3}, chunks.get(1).getVertexAnimation().getPositionElements());
            assertArrayEquals(new int[]{1, 1, 1}, chunks.get(1).getVertexAnimation().getNormalElements());
        }
    }

    /**
     * Checks that vertices at the same place that are different points keep their own element.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenDifferentPointsAreAtTheSamePlace_keepTheirOwnElements() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            addPositions(stager);
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{4, 6, 7}, TRIANGLE_CORNERS);
            try (var mesh = stager.endMesh()) {
                final var chunk = animatedChunks(mesh, animation(2 * SQUARE_VERTICES, 0),
                        GeometryReader.UNLIMITED_VERTICES).getFirst();

                assertArrayEquals(new int[]{0, 1, 2, 4, 6, 7},
                        chunk.getVertexAnimation().getPositionElements());
            }
        }
    }

    /**
     * Checks that a vertex animation does not change the rest of the chunk, and that without one there is no binding.
     *
     * @throws Exception if something fails.
     */
    @Test
    void next_whenAnimated_restOfTheChunkDoesNotChange() throws Exception {
        try (var mesh = normalSquare(NORMAL_SLOT, 2, new int[]{0, 0, 1, 0, 2, 0}, new int[]{0, 1, 2, 1, 3, 1})) {
            final var expected = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES).next();
            final var plain = new IndexedChunkBuilder<>(mesh, null, GeometryReader.UNLIMITED_VERTICES,
                    new StagedDeformation(null, null, null), AnimatableReader.UNLIMITED_JOINTS).next();

            final var chunk = animatedChunks(mesh, animation(SQUARE_VERTICES, 2),
                    GeometryReader.UNLIMITED_VERTICES).getFirst();

            assertNull(expected.getVertexAnimation());
            assertNull(plain.getVertexAnimation());
            assertArrayEquals(expected.getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData());
            assertArrayEquals(expected.getNormalsData(), chunk.getNormalsData());
            assertArrayEquals(expected.getIndicesData(), chunk.getIndicesData());
            assertTrue(chunk.getMorphTargets().isEmpty());
            assertNull(chunk.getSkin());
        }
    }

    /**
     * Checks that animated normals are rejected for a mesh without normals.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenAnimatedNormalsAndMeshHasNone_throwsIllegalArgumentException() throws Exception {
        try (var mesh = square()) {
            final var deformation = new StagedDeformation(null, null, null,
                    animation(SQUARE_VERTICES, SQUARE_VERTICES));

            assertThrows(IllegalArgumentException.class, () -> new IndexedChunkBuilder<>(mesh, null,
                    GeometryReader.UNLIMITED_VERTICES, deformation, AnimatableReader.UNLIMITED_JOINTS));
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

    /**
     * Creates a skin.
     *
     * @param joints number of joints.
     * @return skin.
     */
    private static SceneSkin skin(final int joints) {
        return new SceneSkin(NAME, IntStream.range(0, joints).toArray(), null, SceneSkin.NO_SKELETON_ROOT);
    }

    /**
     * Stages the influences of positions.
     *
     * @param owner     scene that deletes the files.
     * @param perVertex influences of each position.
     * @param joints    joints of all positions.
     * @param weights   weights of all positions.
     * @return influences.
     * @throws IOException if something fails.
     */
    private static StagedDeformation.Influences influences(final StagedScene owner, final int perVertex,
                                                           final int[] joints, final float[] weights)
            throws IOException {
        final var jointStaging = new ChunkStaging();
        owner.own(jointStaging);
        jointStaging.begin();
        for (final var joint : joints) {
            jointStaging.putShort(joint);
        }
        jointStaging.end();
        return new StagedDeformation.Influences(jointStaging, floats(owner, weights), perVertex);
    }

    /**
     * Stages a morph target.
     *
     * @param owner    scene that deletes the files.
     * @param relative true if the values are deltas.
     * @param values   3 values for each position.
     * @return target.
     * @throws IOException if something fails.
     */
    private static StagedDeformation.Target target(final StagedScene owner, final boolean relative,
                                                   final float... values) throws IOException {
        final var array = new StagedMesh.StagedArray(StagedMesh.ArrayKind.POSITIONS, null, floats(owner, values), 0L,
                values.length / XYZ, XYZ, StagedMesh.BY_VERTEX);
        return new StagedDeformation.Target(TARGET_NAME, DEFAULT_WEIGHT, array, relative);
    }

    /**
     * Adds normal deltas to a target.
     *
     * @param owner   scene that deletes the files.
     * @param target  target without normals.
     * @param normals 3 values for each position.
     * @return target with normals.
     * @throws IOException if something fails.
     */
    private static StagedDeformation.Target withNormals(final StagedScene owner, final StagedDeformation.Target target,
                                                        final float[] normals) throws IOException {
        final var array = new StagedMesh.StagedArray(StagedMesh.ArrayKind.NORMALS, null, floats(owner, normals), 0L,
                normals.length / XYZ, XYZ, StagedMesh.BY_VERTEX);
        return new StagedDeformation.Target(target.name(), target.defaultWeight(), target.positions(),
                target.relative(), array);
    }

    /**
     * Stages floats.
     *
     * @param owner  scene that deletes the file.
     * @param values values.
     * @return staging.
     * @throws IOException if something fails.
     */
    private static ChunkStaging floats(final StagedScene owner, final float[] values) throws IOException {
        final var staging = new ChunkStaging();
        owner.own(staging);
        staging.begin();
        for (final var value : values) {
            staging.putFloat(value);
        }
        staging.end();
        return staging;
    }


    /**
     * Creates a square with second texture coordinates and, optionally, float colors and opacities.
     *
     * @param colors    whether it has float colors.
     * @param opacities whether it has opacities.
     * @return staged mesh.
     * @throws IOException           if something fails.
     * @throws GeometryDataException if something fails.
     */
    private static StagedMesh<String> coloredSquare(final boolean colors, final boolean opacities)
            throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            addPositions(stager);
            stager.useSecondTextureCoordinates(StagedMesh.BY_VERTEX);
            if (colors) {
                stager.useFloatColors(StagedMesh.BY_VERTEX);
            }
            if (opacities) {
                stager.useOpacities(StagedMesh.BY_VERTEX);
            }
            for (var v = 0; v < SQUARE_VERTICES; v++) {
                stager.addSecondTextureCoordinate(SQUARE_SECOND_UVS[v * 2], SQUARE_SECOND_UVS[v * 2 + 1]);
                if (colors) {
                    stager.addFloatColor(SQUARE_COLORS[v * XYZ], SQUARE_COLORS[v * XYZ + 1],
                            SQUARE_COLORS[v * XYZ + 2]);
                }
                if (opacities) {
                    stager.addOpacity(SQUARE_OPACITIES[v]);
                }
            }
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            stager.addPolygon("k", new int[]{0, 2, 3}, TRIANGLE_CORNERS);
            return stager.endMesh();
        }
    }

    /**
     * Repeats some values once for each vertex of the square.
     *
     * @param values values of one vertex.
     * @return values of all the vertices.
     */
    private static float[] repeat(final float... values) {
        final var result = new float[values.length * SQUARE_VERTICES];
        for (var v = 0; v < SQUARE_VERTICES; v++) {
            System.arraycopy(values, 0, result, v * values.length, values.length);
        }
        return result;
    }

    /**
     * Creates a mesh of a square made of two triangles with normals.
     *
     * @param slot    where the index of the normal of a corner is.
     * @param normals number of normals.
     * @param first   integers of the corners of the first triangle.
     * @param second  integers of the corners of the second triangle.
     * @return staged mesh.
     * @throws IOException           if something fails.
     * @throws GeometryDataException if something fails.
     */
    private static StagedMesh<String> normalSquare(final int slot, final int normals, final int[] first,
                                                   final int[] second) throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, first.length / TRIANGLE_CORNERS);
            stager.useNormals(slot);
            addPositions(stager);
            for (var i = 0; i < normals; i++) {
                stager.addNormal(0, 0, 1);
            }
            stager.addPolygon("k", first, TRIANGLE_CORNERS);
            stager.addPolygon("k", second, TRIANGLE_CORNERS);
            return stager.endMesh();
        }
    }

    /**
     * Creates a vertex animation.
     *
     * @param points  number of points of the frames of the positions, or 0 if they are not animated.
     * @param normals number of normals of the frames of the normals, or 0 if they are not animated.
     * @return vertex animation.
     */
    private static VertexAnimation animation(final int points, final int normals) {
        return new VertexAnimation(NAME, points > 0 ? FRAME_TIMES : null, points > 0 ? frames(points) : null,
                normals > 0 ? FRAME_TIMES : null, normals > 0 ? frames(normals) : null);
    }

    /**
     * Creates the frames of a vertex animation, whose values are not read by the builder.
     *
     * @param elements number of elements of each frame.
     * @return mocked frames in memory.
     */
    private static VertexFrames frames(final long elements) {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(FRAMES);
        when(frames.getElementCount()).thenReturn(elements);
        when(frames.isInMemory()).thenReturn(true);
        return frames;
    }

    /**
     * Gets all the chunks of a mesh with a vertex animation.
     *
     * @param mesh        mesh.
     * @param animation   vertex animation.
     * @param maxVertices maximum number of vertices of a chunk.
     * @return chunks.
     * @throws IOException           if something fails.
     * @throws GeometryDataException if something fails.
     */
    private static List<DataChunk> animatedChunks(final StagedMesh<String> mesh, final VertexAnimation animation,
                                                  final int maxVertices) throws IOException, GeometryDataException {
        return chunksOf(new IndexedChunkBuilder<>(mesh, null, maxVertices,
                new StagedDeformation(null, null, null, animation), AnimatableReader.UNLIMITED_JOINTS));
    }
}
