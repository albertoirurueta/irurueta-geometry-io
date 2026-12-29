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

import com.irurueta.algebra.AlgebraException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.mesh.TriangleMesh3D;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ChunkMesh}.
 */
class ChunkMeshTest {

    /**
     * Tolerance for values that go through a transformation.
     */
    private static final float TOLERANCE = 1e-6f;

    /**
     * Offset of georeferenced coordinates.
     */
    private static final double OFFSET = 4500000.0;

    /**
     * Number of values of a large array of coordinates or indices.
     */
    private static final int LARGE_LENGTH = 300000;

    /**
     * Number of references to a large chunk whose joined size does not fit in an array.
     */
    private static final int LARGE_COPIES = 8000;

    /**
     * Number of components of a large vertex attribute.
     */
    private static final int LARGE_COMPONENTS = 65536;

    /**
     * Number of vertices of a square and a triangle.
     */
    private static final int QUAD_AND_TRIANGLE_VERTICES = 7;

    /**
     * Number of components of the chunk which needs most of them.
     */
    private static final int LARGEST_COMPONENTS = 3;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int COLOR_COMPONENTS = 4;

    /**
     * Number of colour values, with alpha, of a square.
     */
    private static final int QUAD_COLOR_VALUES = 16;

    /**
     * Number of colour values, without alpha, of a square.
     */
    private static final int QUAD_RGB_VALUES = 12;

    /**
     * Number of colour values of a triangle.
     */
    private static final int TRIANGLE_RGB_VALUES = 9;

    /**
     * Number of texture coordinates of a square.
     */
    private static final int QUAD_UV_VALUES = 8;

    /**
     * First float colour value of a chunk.
     */
    private static final float FLOAT_COLOR_START = 0.5f;

    /**
     * First float colour value of another chunk.
     */
    private static final float SECOND_FLOAT_COLOR_START = 5.0f;

    /**
     * Position of the first border coordinate within the first chunk.
     */
    private static final int FIRST_BORDER_FROM = 3;

    /**
     * End of the border coordinates within the first chunk.
     */
    private static final int FIRST_BORDER_TO = 6;

    /**
     * Position of the same coordinate within the second chunk.
     */
    private static final int SECOND_BORDER_FROM = 12;

    /**
     * End of the same coordinate within the second chunk.
     */
    private static final int SECOND_BORDER_TO = 15;

    /**
     * Name of a chunk.
     */
    private static final String NAME = "part";

    /**
     * Name of a vertex attribute.
     */
    private static final String ATTRIBUTE = "intensity";

    /**
     * Number of influences per vertex of a skinned chunk.
     */
    private static final int INFLUENCES = 2;

    /**
     * Number of joints of a small skin.
     */
    private static final int JOINT_COUNT = 8;

    /**
     * Number of joints of the largest skin.
     */
    private static final int LARGE_JOINT_COUNT = 65536;

    /**
     * Number of joints used by the chunk whose influences are inspected in the mesh.
     */
    private static final int USED_JOINTS = 3;

    /**
     * Number of vertices of two triangles without indices.
     */
    private static final int TWO_TRIANGLE_VERTICES = 6;

    /**
     * Weight of each of the joints of a vertex tied between three of them.
     */
    private static final float TIED_WEIGHT = 0.25f;

    /**
     * Name of the first morph target.
     */
    private static final String FIRST_TARGET = "smile";

    /**
     * Name of the second morph target.
     */
    private static final String SECOND_TARGET = "blink";

    /**
     * Default weight of a morph target.
     */
    private static final double DEFAULT_WEIGHT = 0.75;

    /**
     * Number of values of the deltas of a square.
     */
    private static final int QUAD_DELTA_VALUES = 12;

    /**
     * Number of values of the deltas of a triangle.
     */
    private static final int TRIANGLE_DELTA_VALUES = 9;

    /**
     * Extra components of a vertex with position and normal deltas of one morph target and one joint weight.
     */
    private static final int MORPHED_SKINNED_COMPONENTS = 7;

    /**
     * Indexed triangles with a non degenerate transformation can be simplified.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void isSimplifiable_whenTriangles_returnsTrue() throws AlgebraException {
        final var chunk = quad(0.0f);
        assertTrue(ChunkMesh.isSimplifiable(chunk));

        chunk.setTransform(TestTransformations.scale());
        assertTrue(ChunkMesh.isSimplifiable(chunk));

        assertTrue(ChunkMesh.isSimplifiable(flatTriangle()));
    }

    /**
     * Points, lines and chunks without triangles cannot be simplified.
     */
    @Test
    void isSimplifiable_whenNoTriangles_returnsFalse() {
        final var points = flatTriangle();
        points.setPrimitiveType(null);
        final var lines = quad(0.0f);
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var noIndices = quad(0.0f);
        noIndices.setIndicesData(new int[0]);

        assertFalse(ChunkMesh.isSimplifiable(points));
        assertFalse(ChunkMesh.isSimplifiable(lines));
        assertFalse(ChunkMesh.isSimplifiable(noIndices));
        assertFalse(ChunkMesh.isSimplifiable(new DataChunk()));
    }

    /**
     * A degenerate transformation cannot be undone, so the chunk cannot be simplified.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void isSimplifiable_whenTransformationIsDegenerate_returnsFalse() throws AlgebraException {
        final var chunk = quad(0.0f);
        chunk.setTransform(degenerate());

        assertFalse(ChunkMesh.isSimplifiable(chunk));
    }

    /**
     * Indices are offset, chunks without indices get consecutive ones and each chunk is a group.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenSeveralChunks_offsetsIndicesAndSetsGroups() throws GeometryDataException {
        final var mesh = ChunkMesh.join(List.of(quad(0.0f), flatTriangle()));

        assertEquals(QUAD_AND_TRIANGLE_VERTICES, mesh.getNumberOfVertices());
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3, 4, 5, 6}, mesh.getIndices());
        assertArrayEquals(new int[]{0, 0, 1}, mesh.getTriangleGroups());
        assertNull(mesh.getNormals());
        assertNull(mesh.getExtraAttributes());
    }

    /**
     * A single chunk needs no groups.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenSingleChunk_setsNoGroups() throws GeometryDataException {
        assertNull(ChunkMesh.join(List.of(quad(0.0f))).getTriangleGroups());
    }

    /**
     * Chunks without normals get zero normals when others have them.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenSomeChunksHaveNormals_fillsZerosForTheOthers() throws GeometryDataException {
        final var withNormals = flatTriangle();
        withNormals.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});

        final var normals = ChunkMesh.join(List.of(flatTriangle(), withNormals)).getNormals();

        assertArrayEquals(new double[]{0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1, 0, 0, 1, 0, 0, 1}, normals);
    }

    /**
     * Extra attributes have the components of the chunk which needs most of them.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenChunksHaveDifferentAttributes_usesTheLargestLayout() throws GeometryDataException {
        final var colored = flatTriangle();
        colored.setColorData(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9});
        final var attributed = flatTriangle();
        attributed.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, new float[]{10, 11, 12}));

        final var mesh = ChunkMesh.join(List.of(colored, attributed));

        assertEquals(LARGEST_COMPONENTS, mesh.getExtraAttributeComponents());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 0, 0, 11, 0, 0, 12, 0, 0},
                mesh.getExtraAttributes());
    }

    /**
     * Coordinates are transformed and the winding of reflections is reversed.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenReflection_transformsCoordinatesAndReversesWinding()
            throws AlgebraException, GeometryDataException {
        final var chunk = flatTriangle();
        chunk.setTransform(reflection());

        final var mesh = ChunkMesh.join(List.of(chunk));

        assertArrayEquals(new double[]{-1, 1, 1, -2, 1, 1, -1, 2, 1}, mesh.getCoordinates());
        assertArrayEquals(new int[]{0, 2, 1}, mesh.getIndices());
    }

    /**
     * Sizes exceeding the maximum length of an array are rejected for coordinates.
     */
    @Test
    void join_whenTooManyCoordinates_throwsGeometryDataException() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[LARGE_LENGTH]);
        chunk.setIndicesData(new int[0]);
        final var chunks = Collections.nCopies(LARGE_COPIES, chunk);

        assertThrows(GeometryDataException.class, () -> ChunkMesh.join(chunks));
    }

    /**
     * Sizes exceeding the maximum length of an array are rejected for indices.
     */
    @Test
    void join_whenTooManyIndices_throwsGeometryDataException() {
        final var chunk = flatTriangle();
        chunk.setIndicesData(new int[LARGE_LENGTH]);
        final var chunks = Collections.nCopies(LARGE_COPIES, chunk);

        assertThrows(GeometryDataException.class, () -> ChunkMesh.join(chunks));
    }

    /**
     * Sizes exceeding the maximum length of an array are rejected for extra attributes.
     */
    @Test
    void join_whenTooManyExtraAttributes_throwsGeometryDataException() {
        final var attributed = flatTriangle();
        attributed.addVertexAttribute(new VertexAttribute(ATTRIBUTE, LARGE_COMPONENTS,
                new float[3 * LARGE_COMPONENTS]));
        final var large = new DataChunk();
        large.setVerticesCoordinatesData(new float[LARGE_LENGTH]);
        large.setIndicesData(new int[0]);
        final var chunks = List.of(attributed, large);

        assertThrows(GeometryDataException.class, () -> ChunkMesh.join(chunks));
    }

    /**
     * A degenerate transformation is not accepted.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void join_whenTransformationIsDegenerate_throwsIllegalArgumentException() throws AlgebraException {
        final var chunk = quad(0.0f);
        chunk.setTransform(degenerate());
        final var chunks = List.of(chunk);

        assertThrows(IllegalArgumentException.class, () -> ChunkMesh.join(chunks));
    }

    /**
     * Joining and splitting chunks with different attributes gives back equal chunks.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksHaveDifferentAttributes_returnsEqualChunks() throws GeometryDataException {
        final var material = new Material();
        final var full = quad(0.0f);
        full.setNormalsData(new float[]{0, 0, 1, 0, 1, 0, 1, 0, 0, 0, 0, -1});
        full.setColorComponents(COLOR_COMPONENTS);
        full.setColorData(sequence(QUAD_COLOR_VALUES));
        full.setFloatColorData(floatSequence(QUAD_COLOR_VALUES, FLOAT_COLOR_START));
        full.setTextureCoordinatesData(floatSequence(QUAD_UV_VALUES, 1.0f));
        full.setSecondTextureCoordinatesData(floatSequence(QUAD_UV_VALUES, 2.0f));
        full.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, floatSequence(4, 3.0f)));
        full.addVertexAttribute(new VertexAttribute(NAME, 2, floatSequence(8, 4.0f)));
        full.setMaterial(material);
        full.setName(NAME);
        final var plain = quad(1.0f);
        final var colored = quad(2.0f);
        colored.setFloatColorData(floatSequence(QUAD_RGB_VALUES, SECOND_FLOAT_COLOR_START));
        final var chunks = List.of(full, plain, colored);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertEquals(chunks.size(), result.size());
        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), 0.0f);
        }
        assertSame(material, result.getFirst().getMaterial());
    }

    /**
     * Chunks without indices stay without them.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunkHasNoIndices_returnsChunkWithoutIndices() throws GeometryDataException {
        final var flat = flatTriangle();
        flat.setColorData(sequence(TRIANGLE_RGB_VALUES));
        final var chunks = List.of(flat, quad(0.0f), flatTriangle());

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), 0.0f);
        }
    }

    /**
     * The winding of reflected chunks is restored, with and without indices.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenReflection_restoresWinding() throws AlgebraException, GeometryDataException {
        final var indexed = quad(0.0f);
        indexed.setTransform(reflection());
        indexed.setNormalsData(new float[]{0, 0, 1, 0, 1, 0, 1, 0, 0, 0, 0, -1});
        final var flat = flatTriangle();
        flat.setTransform(reflection());
        final var chunks = List.of(indexed, flat);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), TOLERANCE);
        }
    }

    /**
     * Chunks sharing a georeferenced transformation keep their local coordinates and transformation.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenGeoreferencedTransformation_returnsLocalCoordinates()
            throws AlgebraException, GeometryDataException {
        final var transform = TestTransformations.transformation(new double[]{0, -1, 0, OFFSET,
                1, 0, 0, OFFSET,
                0, 0, 1, OFFSET,
                0, 0, 0, 1});
        final var first = quad(0.0f);
        first.setTransform(transform);
        first.setNormalsData(new float[]{0, 0, 1, 0, 1, 0, 1, 0, 0, 0, 0, -1});
        final var second = quad(1.0f);
        second.setTransform(transform);
        final var chunks = List.of(first, second);

        final var mesh = ChunkMesh.join(chunks);
        final var result = ChunkMesh.split(mesh, chunks);

        // the shared border has the same scene coordinates in both chunks
        assertArrayEquals(Arrays.copyOfRange(mesh.getCoordinates(), FIRST_BORDER_FROM, FIRST_BORDER_TO),
                Arrays.copyOfRange(mesh.getCoordinates(), SECOND_BORDER_FROM, SECOND_BORDER_TO));
        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), TOLERANCE);
            assertSame(transform, result.get(i).getTransform());
        }
    }

    /**
     * Empty chunks are returned empty.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksAreEmpty_returnsEmptyChunks() throws GeometryDataException {
        final var empty = new DataChunk();
        empty.setVerticesCoordinatesData(new float[0]);
        empty.setIndicesData(new int[0]);
        empty.setNormalsData(new float[0]);
        empty.setColorData(new short[0]);
        final var chunks = List.of(new DataChunk(), quad(0.0f), empty);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), 0.0f);
        }
    }

    /**
     * No chunks produce no chunks.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenNoChunks_returnsEmptyList() throws GeometryDataException {
        final var chunks = List.<DataChunk>of();

        assertTrue(ChunkMesh.split(ChunkMesh.join(chunks), chunks).isEmpty());
    }

    /**
     * Values stay with their vertex when vertices are dropped and triangles reordered, and a chunk losing all its
     * triangles is returned empty.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenTrianglesAreRemoved_keepsValuesWithTheirVertex() throws GeometryDataException {
        final var first = quad(0.0f);
        first.setNormalsData(new float[]{0, 0, 1, 0, 1, 0, 1, 0, 0, 0, 0, -1});
        first.setColorData(sequence(QUAD_RGB_VALUES));
        first.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, floatSequence(4, 3.0f)));
        final var second = quad(1.0f);
        second.setColorData(sequence(QUAD_RGB_VALUES));
        final var chunks = List.of(first, second);
        final var joined = ChunkMesh.join(chunks);
        final var mesh = new TriangleMesh3D(joined.getCoordinates(), new int[]{3, 0, 2}, joined.getNormals(),
                null, 0, null, null);
        mesh.setTriangleGroups(new int[]{0});
        mesh.setExtraAttributes(joined.getExtraAttributes(), joined.getExtraAttributeComponents());

        final var result = ChunkMesh.split(mesh, chunks);

        final var kept = result.getFirst();
        assertArrayEquals(new float[]{0, 0, 0, 1, 1, 0, 0, 1, 0}, kept.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{0, 0, 1, 1, 0, 0, 0, 0, -1}, kept.getNormalsData());
        assertArrayEquals(new short[]{0, 1, 2, 6, 7, 8, 9, 10, 11}, kept.getColorData());
        assertArrayEquals(new float[]{3, 5, 6}, kept.getVertexAttribute(ATTRIBUTE).getValues());
        assertArrayEquals(new int[]{2, 0, 1}, kept.getIndicesData());
        final var removed = result.getLast();
        assertEquals(0, removed.getVerticesCoordinatesData().length);
        assertEquals(0, removed.getIndicesData().length);
        assertEquals(0, removed.getColorData().length);
        assertEquals(Float.MAX_VALUE, removed.getMinX());
        assertEquals(-Float.MAX_VALUE, removed.getMaxX());
    }

    /**
     * Interpolated short colours are rounded and limited to the range of short.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenShortColorsAreNotIntegers_roundsAndLimitsThem() throws GeometryDataException {
        final var chunk = flatTriangle();
        chunk.setColorComponents(1);
        chunk.setColorData(new short[]{0, 0, 0});
        final var chunks = List.of(chunk);
        final var mesh = ChunkMesh.join(chunks);
        mesh.setExtraAttributes(new float[]{1.6f, 40000.0f, -40000.0f}, 1);

        final var result = ChunkMesh.split(mesh, chunks);

        assertArrayEquals(new short[]{2, Short.MAX_VALUE, Short.MIN_VALUE}, result.getFirst().getColorData());
    }

    /**
     * Splitting does not modify the input chunks.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksAreTransformed_doesNotModifyInput() throws AlgebraException, GeometryDataException {
        final var chunk = quad(0.0f);
        chunk.setTransform(reflection());
        final var chunks = List.of(chunk);

        ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertArrayEquals(quad(0.0f).getVerticesCoordinatesData(), chunk.getVerticesCoordinatesData());
        assertArrayEquals(quad(0.0f).getIndicesData(), chunk.getIndicesData());
    }

    /**
     * The node of each chunk is kept, with its transform.
     *
     * @throws AlgebraException    never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksHaveNodes_keepsNodeOfEachChunk() throws AlgebraException, GeometryDataException {
        final var builder = new Scene.Builder();
        builder.addNode(NAME, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addNode(NAME, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var scene = builder.build();
        final var transform = reflection();
        final var first = quad(0.0f);
        first.setNode(scene.getNode(0));
        first.setTransform(transform);
        final var second = quad(1.0f);
        second.setNode(scene.getNode(1));
        final var chunks = List.of(first, second);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertSame(scene.getNode(0), result.get(0).getNode());
        assertSame(transform, result.get(0).getTransform());
        assertSame(scene.getNode(1), result.get(1).getNode());
    }

    /**
     * A vertex cannot belong to two groups.
     */
    @Test
    void split_whenVertexIsInTwoGroups_throwsIllegalArgumentException() {
        final var mesh = new TriangleMesh3D(new double[]{0, 0, 0, 1, 0, 0, 0, 1, 0},
                new int[]{0, 1, 2, 0, 1, 2});
        mesh.setTriangleGroups(new int[]{0, 1});
        final var chunks = List.of(quad(0.0f), quad(1.0f));

        assertThrows(IllegalArgumentException.class, () -> ChunkMesh.split(mesh, chunks));
    }

    /**
     * Several chunks need triangle groups.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenGroupsAreMissing_throwsIllegalArgumentException() throws GeometryDataException {
        final var mesh = ChunkMesh.join(List.of(quad(0.0f)));
        final var chunks = List.of(quad(0.0f), quad(1.0f));

        assertThrows(IllegalArgumentException.class, () -> ChunkMesh.split(mesh, chunks));
    }

    /**
     * A degenerate transformation is not accepted.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenTransformationIsDegenerate_throwsIllegalArgumentException()
            throws AlgebraException, GeometryDataException {
        final var mesh = ChunkMesh.join(List.of(quad(0.0f)));
        final var chunk = quad(0.0f);
        chunk.setTransform(degenerate());
        final var chunks = List.of(chunk);

        assertThrows(IllegalArgumentException.class, () -> ChunkMesh.split(mesh, chunks));
    }

    /**
     * Each used joint gets one component, in ascending order, after the other attributes.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenChunkHasJoints_addsOneComponentPerUsedJointInAscendingOrder() throws GeometryDataException {
        final var chunk = flatTriangle();
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, new float[]{10, 11, 12}));
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, new short[]{5, 2, 7, 0, 2, 2},
                new float[]{0.25f, 0.75f, 1.0f, 0.0f, 0.5f, 0.5f});

        final var mesh = ChunkMesh.join(List.of(chunk));

        assertEquals(1 + USED_JOINTS, mesh.getExtraAttributeComponents());
        assertArrayEquals(new float[]{10, 0.75f, 0.25f, 0, 11, 0, 0, 1, 12, 1, 0, 0}, mesh.getExtraAttributes());
    }

    /**
     * Sorted influences come back unchanged, together with the skin and the number of influences.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunkIsSkinned_returnsSameJointsAndWeights() throws GeometryDataException {
        final var chunk = quad(0.0f);
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, new short[]{1, 2, 3, 0, 4, 7, 6, 0},
                new float[]{0.25f, 0.75f, 1.0f, 0.0f, 0.5f, 0.5f, 1.0f, 0.0f});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertChunkEquals(chunk, result.getFirst(), 0.0f);
        assertInfluencesEqual(chunk, result.getFirst());
    }

    /**
     * Influences are returned once per joint, in ascending order of joint when all of them fit.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenJointsAreUnsortedOrRepeated_returnsOneInfluencePerJoint() throws GeometryDataException {
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, new short[]{5, 2, 3, 3, 0, 6},
                new float[]{0.25f, 0.75f, 0.5f, 0.5f, 0.0f, 1.0f});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks).getFirst();

        assertArrayEquals(new short[]{2, 5, 3, 0, 6, 0}, result.getJointIndicesData());
        assertArrayEquals(new float[]{0.75f, 0.25f, 1.0f, 0.0f, 1.0f, 0.0f}, result.getJointWeightsData());
    }

    /**
     * Every chunk keeps its own skin, number of influences and influences.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksHaveDifferentSkins_keepsInfluencesOfEachChunk() throws GeometryDataException {
        final var first = quad(0.0f);
        skin(first, skinOf(JOINT_COUNT), 1, new short[]{0, 1, 2, 3}, new float[]{1, 1, 1, 1});
        final var second = quad(1.0f);
        second.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, floatSequence(4, 3.0f)));
        skin(second, skinOf(INFLUENCES), INFLUENCES, new short[]{0, 1, 0, 1, 0, 1, 0, 1},
                new float[]{0.25f, 0.75f, 0.5f, 0.5f, 0.75f, 0.25f, 0.125f, 0.875f});
        final var chunks = List.of(first, second);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), 0.0f);
            assertInfluencesEqual(chunks.get(i), result.get(i));
        }
    }

    /**
     * A rigid chunk joined with a skinned one does not get influences.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenSkinnedAndRigidChunks_keepsTheRigidOneWithoutInfluences() throws GeometryDataException {
        final var skinned = quad(0.0f);
        skin(skinned, skinOf(JOINT_COUNT), 1, new short[]{3, 2, 1, 0}, new float[]{1, 1, 1, 1});
        final var rigid = quad(1.0f);
        rigid.setColorData(sequence(QUAD_RGB_VALUES));
        final var chunks = List.of(skinned, rigid);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertInfluencesEqual(skinned, result.getFirst());
        assertChunkEquals(rigid, result.getLast(), 0.0f);
        assertInfluencesEqual(rigid, result.getLast());
    }

    /**
     * Joint indices are unsigned.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenJointsAreOverShortRange_keepsThem() throws GeometryDataException {
        final var chunk = flatTriangle();
        skin(chunk, skinOf(LARGE_JOINT_COUNT), INFLUENCES,
                new short[]{1, (short) 40000, (short) 32768, (short) 65535, (short) 65535, 0},
                new float[]{0.25f, 0.75f, 0.5f, 0.5f, 1.0f, 0.0f});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertInfluencesEqual(chunk, result.getFirst());
    }

    /**
     * Influences of a chunk without indices follow its vertices, also when the winding is reversed twice.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenSkinnedChunkHasNoIndices_keepsInfluencesByVertex()
            throws AlgebraException, GeometryDataException {
        final var chunk = flatTriangle();
        chunk.setTransform(reflection());
        skin(chunk, skinOf(JOINT_COUNT), 1, new short[]{4, 5, 6}, new float[]{1, 1, 1});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertChunkEquals(chunk, result.getFirst(), TOLERANCE);
        assertInfluencesEqual(chunk, result.getFirst());
    }

    /**
     * When interpolation gives a vertex more joints than influences, the largest weights are kept and normalised, and
     * the lowest joint wins a tie.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenVertexHasMoreJointsThanInfluences_keepsTheLargestOnes() throws GeometryDataException {
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, new short[]{5, 0, 2, 0, 7, 0},
                new float[]{1, 0, 1, 0, 1, 0});
        final var chunks = List.of(chunk);
        final var mesh = ChunkMesh.join(chunks);
        mesh.setExtraAttributes(new float[]{0.2f, 0.6f, 0.2f, 0.125f, 0.125f, 0.375f, 0, 0, 1}, USED_JOINTS);

        final var result = ChunkMesh.split(mesh, chunks).getFirst();

        assertArrayEquals(new short[]{5, 2, 7, 2, 7, 0}, result.getJointIndicesData());
        assertArrayEquals(new float[]{0.75f, 0.25f, 0.75f, 0.25f, 1, 0}, result.getJointWeightsData(), TOLERANCE);
    }

    /**
     * Without any positive finite weight no component is added and vertices get the first joint.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenNoWeightIsPositive_givesJointZeroToEveryVertex() throws GeometryDataException {
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), 1, new short[]{1, 2, 3},
                new float[]{0.0f, -1.0f, Float.POSITIVE_INFINITY});
        final var chunks = List.of(chunk);

        final var mesh = ChunkMesh.join(chunks);
        final var result = ChunkMesh.split(mesh, chunks).getFirst();

        assertNull(mesh.getExtraAttributes());
        assertArrayEquals(new short[]{0, 0, 0}, result.getJointIndicesData());
        assertArrayEquals(new float[]{1, 1, 1}, result.getJointWeightsData());
    }

    /**
     * Joining and splitting does not modify the influences of the input chunks.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunkIsSkinned_doesNotModifyInput() throws GeometryDataException {
        final var joints = new short[]{5, 2, 3, 3, 0, 6};
        final var weights = new float[]{1, 3, 2, 2, 0, 4};
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, joints.clone(), weights.clone());
        final var chunks = List.of(chunk);

        ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertArrayEquals(joints, chunk.getJointIndicesData());
        assertArrayEquals(weights, chunk.getJointWeightsData());
    }

    /**
     * A chunk with a joint palette comes back with a copy of its palette, the same joint indices and the same weights.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunkHasPalette_returnsSamePaletteAndIndices() throws GeometryDataException {
        final var chunk = quad(0.0f);
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, new short[]{0, 1, 1, 0, 0, 2, 2, 0},
                new float[]{0.25f, 0.75f, 1.0f, 0.0f, 0.5f, 0.5f, 1.0f, 0.0f});
        chunk.setJointPalette(new int[]{1, 4, 6});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks).getFirst();

        assertArrayEquals(chunk.getJointPalette(), result.getJointPalette());
        assertNotSame(chunk.getJointPalette(), result.getJointPalette());
        assertChunkEquals(chunk, result, 0.0f);
        assertInfluencesEqual(chunk, result);
    }

    /**
     * With a palette which is not in ascending order, the mesh is ordered by the joints of the skin and the indices
     * refer to the palette again.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenPaletteIsNotAscending_ordersTheMeshByJointsOfTheSkin() throws GeometryDataException {
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, new short[]{1, 2, 2, 0, 0, 0},
                new float[]{0.25f, 0.75f, 0.5f, 0.5f, 1.0f, 0.0f});
        chunk.setJointPalette(new int[]{6, 1, 4});
        final var chunks = List.of(chunk);

        final var mesh = ChunkMesh.join(chunks);
        final var result = ChunkMesh.split(mesh, chunks).getFirst();

        assertArrayEquals(new float[]{0.25f, 0.75f, 0, 0, 0.5f, 0.5f, 0, 0, 1}, mesh.getExtraAttributes());
        assertArrayEquals(chunk.getJointPalette(), result.getJointPalette());
        assertInfluencesEqual(chunk, result);
    }

    /**
     * Vertices tied between more joints than influences keep the same joints of the skin in chunks whose palettes have
     * a different order.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenPalettesDifferAndWeightsTie_keepsTheSameJointsOfTheSkin() throws GeometryDataException {
        final var skin = skinOf(JOINT_COUNT);
        final var first = flatTriangle();
        skin(first, skin, INFLUENCES, new short[]{0, 1, 2, 0, 0, 0}, new float[]{1, 1, 1, 0, 1, 0});
        first.setJointPalette(new int[]{2, 5, 7});
        final var second = flatTriangle();
        skin(second, skin, INFLUENCES, new short[]{0, 1, 2, 0, 0, 0}, new float[]{1, 1, 1, 0, 1, 0});
        second.setJointPalette(new int[]{7, 5, 2});
        final var chunks = List.of(first, second);
        final var mesh = ChunkMesh.join(chunks);
        final var tied = new float[TWO_TRIANGLE_VERTICES * USED_JOINTS];
        Arrays.fill(tied, TIED_WEIGHT);
        mesh.setExtraAttributes(tied, USED_JOINTS);

        final var result = ChunkMesh.split(mesh, chunks);

        // joints 2 and 5 of the skin win in both chunks
        assertArrayEquals(new short[]{0, 1, 0, 1, 0, 1}, result.getFirst().getJointIndicesData());
        assertArrayEquals(new short[]{2, 1, 2, 1, 2, 1}, result.getLast().getJointIndicesData());
        assertArrayEquals(result.getFirst().getJointWeightsData(), result.getLast().getJointWeightsData());
    }

    /**
     * A vertex without positive weights gets position 0 of the palette.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenPalettedVertexHasNoWeight_givesItPositionZeroOfThePalette() throws GeometryDataException {
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), 1, new short[]{1, 1, 1}, new float[]{0.0f, 1.0f, 1.0f});
        chunk.setJointPalette(new int[]{3, 5});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks).getFirst();

        assertArrayEquals(new short[]{0, 1, 1}, result.getJointIndicesData());
        assertArrayEquals(new float[]{1, 1, 1}, result.getJointWeightsData());
    }

    /**
     * Joining and splitting does not modify the palette and influences of the input chunks.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunkHasPalette_doesNotModifyInput() throws GeometryDataException {
        final var joints = new short[]{2, 1, 0, 2, 1, 0};
        final var weights = new float[]{1, 3, 2, 2, 0, 4};
        final var palette = new int[]{6, 1, 4};
        final var chunk = flatTriangle();
        skin(chunk, skinOf(JOINT_COUNT), INFLUENCES, joints.clone(), weights.clone());
        chunk.setJointPalette(palette.clone());
        final var chunks = List.of(chunk);

        ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertArrayEquals(palette, chunk.getJointPalette());
        assertArrayEquals(joints, chunk.getJointIndicesData());
        assertArrayEquals(weights, chunk.getJointWeightsData());
    }

    /**
     * Each delta of a morph target uses three components of the extra attributes, before the joint weights.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void join_whenChunkHasMorphTargets_packsDeltasBeforeJointWeights() throws GeometryDataException {
        final var chunk = flatTriangle();
        chunk.setMorphTargets(List.of(new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT,
                floatSequence(TRIANGLE_DELTA_VALUES, 1.0f), floatSequence(TRIANGLE_DELTA_VALUES, 11.0f))));
        skin(chunk, skinOf(JOINT_COUNT), 1, new short[]{2, 2, 2}, new float[]{1, 1, 1});

        final var mesh = ChunkMesh.join(List.of(chunk));

        assertEquals(MORPHED_SKINNED_COMPONENTS, mesh.getExtraAttributeComponents());
        assertArrayEquals(new float[]{1, 2, 3, 11, 12, 13, 1, 4, 5, 6, 14, 15, 16, 1, 7, 8, 9, 17, 18, 19, 1},
                mesh.getExtraAttributes());
    }

    /**
     * Morph targets come back with their names, default weights and deltas, with and without indices.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksHaveMorphTargets_returnsSameDeltas() throws GeometryDataException {
        final var indexed = quad(0.0f);
        indexed.setColorData(sequence(QUAD_RGB_VALUES));
        indexed.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, floatSequence(4, 3.0f)));
        indexed.setMorphTargets(List.of(
                new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT, floatSequence(QUAD_DELTA_VALUES, 1.0f),
                        floatSequence(QUAD_DELTA_VALUES, 2.0f)),
                new MorphTarget(SECOND_TARGET, 0.0, floatSequence(QUAD_DELTA_VALUES, 3.0f), null)));
        final var flat = flatTriangle();
        flat.setMorphTargets(List.of(new MorphTarget(null, 1.0, floatSequence(TRIANGLE_DELTA_VALUES, 4.0f),
                floatSequence(TRIANGLE_DELTA_VALUES, 5.0f))));
        final var chunks = List.of(indexed, flat);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), 0.0f);
            assertMorphTargetsEqual(chunks.get(i), result.get(i));
        }
    }

    /**
     * Deltas are not transformed, also for reflections, which reverse the winding.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenMorphedChunksAreReflected_returnsSameDeltas() throws AlgebraException, GeometryDataException {
        final var indexed = quad(0.0f);
        indexed.setTransform(reflection());
        indexed.setMorphTargets(List.of(new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT,
                floatSequence(QUAD_DELTA_VALUES, 1.0f), floatSequence(QUAD_DELTA_VALUES, 2.0f))));
        final var flat = flatTriangle();
        flat.setTransform(reflection());
        flat.setMorphTargets(List.of(new MorphTarget(SECOND_TARGET, DEFAULT_WEIGHT,
                floatSequence(TRIANGLE_DELTA_VALUES, 3.0f), null)));
        final var chunks = List.of(indexed, flat);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), TOLERANCE);
            assertMorphTargetsEqual(chunks.get(i), result.get(i));
        }
    }

    /**
     * Morph targets and influences of a skinned chunk are both kept.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenMorphedChunkIsSkinned_returnsSameDeltasAndInfluences() throws GeometryDataException {
        final var chunk = quad(0.0f);
        chunk.setMorphTargets(List.of(new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT, null,
                floatSequence(QUAD_DELTA_VALUES, 1.0f))));
        skin(chunk, skinOf(JOINT_COUNT), 1, new short[]{3, 2, 1, 0}, new float[]{1, 1, 1, 1});
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        assertMorphTargetsEqual(chunk, result.getFirst());
        assertInfluencesEqual(chunk, result.getFirst());
    }

    /**
     * Chunks with different numbers of targets, or none, keep their own.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunksHaveDifferentTargets_keepsTheTargetsOfEachChunk() throws GeometryDataException {
        final var first = quad(0.0f);
        first.setMorphTargets(List.of(
                new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT, floatSequence(QUAD_DELTA_VALUES, 1.0f), null),
                new MorphTarget(SECOND_TARGET, 0.0, floatSequence(QUAD_DELTA_VALUES, 2.0f), null)));
        final var plain = quad(1.0f);
        final var last = quad(2.0f);
        last.setFloatColorData(floatSequence(QUAD_RGB_VALUES, FLOAT_COLOR_START));
        last.setMorphTargets(List.of(new MorphTarget(SECOND_TARGET, 1.0, null,
                floatSequence(QUAD_DELTA_VALUES, 3.0f))));
        final var chunks = List.of(first, plain, last);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks);

        for (var i = 0; i < chunks.size(); i++) {
            assertChunkEquals(chunks.get(i), result.get(i), 0.0f);
            assertMorphTargetsEqual(chunks.get(i), result.get(i));
        }
    }

    /**
     * A target without deltas stays without them and uses no extra attributes.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenTargetHasNoDeltas_keepsNullArrays() throws GeometryDataException {
        final var chunk = quad(0.0f);
        chunk.setMorphTargets(List.of(new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT, null, null)));
        final var chunks = List.of(chunk);
        final var mesh = ChunkMesh.join(chunks);

        final var result = ChunkMesh.split(mesh, chunks);

        assertFalse(mesh.areExtraAttributesAvailable());
        assertMorphTargetsEqual(chunk, result.getFirst());
    }

    /**
     * A chunk that loses all its triangles keeps its targets, with empty deltas.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenMorphedChunkLosesItsTriangles_returnsEmptyDeltas() throws GeometryDataException {
        final var chunk = quad(0.0f);
        chunk.setMorphTargets(List.of(new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT,
                floatSequence(QUAD_DELTA_VALUES, 1.0f), null)));
        final var chunks = List.of(chunk);
        final var joined = ChunkMesh.join(chunks);
        final var mesh = new TriangleMesh3D(joined.getCoordinates(), new int[0], null, null, 0, null, null);
        mesh.setExtraAttributes(joined.getExtraAttributes(), joined.getExtraAttributeComponents());

        final var result = ChunkMesh.split(mesh, chunks).getFirst().getMorphTargets().getFirst();

        assertEquals(FIRST_TARGET, result.getName());
        assertEquals(0, result.getPositionDeltas().length);
        assertNull(result.getNormalDeltas());
    }

    /**
     * Splitting creates new targets and arrays and does not modify the input.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void split_whenChunkHasMorphTargets_doesNotModifyInput() throws AlgebraException, GeometryDataException {
        final var positions = floatSequence(QUAD_DELTA_VALUES, 1.0f);
        final var normals = floatSequence(QUAD_DELTA_VALUES, 2.0f);
        final var target = new MorphTarget(FIRST_TARGET, DEFAULT_WEIGHT, positions.clone(), normals.clone());
        final var chunk = quad(0.0f);
        chunk.setTransform(reflection());
        chunk.setMorphTargets(List.of(target));
        final var chunks = List.of(chunk);

        final var result = ChunkMesh.split(ChunkMesh.join(chunks), chunks).getFirst().getMorphTargets().getFirst();

        assertSame(target, chunk.getMorphTargets().getFirst());
        assertArrayEquals(positions, target.getPositionDeltas());
        assertArrayEquals(normals, target.getNormalDeltas());
        assertNotSame(target, result);
        assertNotSame(target.getPositionDeltas(), result.getPositionDeltas());
        assertNotSame(target.getNormalDeltas(), result.getNormalDeltas());
    }

    /**
     * Creates an indexed square of side 1 made of two triangles.
     *
     * @param x minimum x coordinate.
     * @return a new chunk.
     */
    private static DataChunk quad(final float x) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{x, 0, 0, x + 1, 0, 0, x + 1, 1, 0, x, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2, 0, 2, 3});
        chunk.setMinX(x);
        chunk.setMinY(0);
        chunk.setMinZ(0);
        chunk.setMaxX(x + 1);
        chunk.setMaxY(1);
        chunk.setMaxZ(0);
        return chunk;
    }

    /**
     * Creates a triangle without indices.
     *
     * @return a new chunk.
     */
    private static DataChunk flatTriangle() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{1, 1, 1, 2, 1, 1, 1, 2, 1});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setMinX(1);
        chunk.setMinY(1);
        chunk.setMinZ(1);
        chunk.setMaxX(2);
        chunk.setMaxY(2);
        chunk.setMaxZ(1);
        return chunk;
    }

    /**
     * Creates a reflection of the x axis.
     *
     * @return a new transformation.
     * @throws AlgebraException never happens.
     */
    private static ProjectiveTransformation3D reflection() throws AlgebraException {
        return TestTransformations.transformation(new double[]{-1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1});
    }

    /**
     * Creates a transformation that flattens the z axis.
     *
     * @return a new transformation.
     * @throws AlgebraException never happens.
     */
    private static ProjectiveTransformation3D degenerate() throws AlgebraException {
        return TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 1});
    }

    /**
     * Creates consecutive short values starting at zero.
     *
     * @param length number of values.
     * @return a new array.
     */
    private static short[] sequence(final int length) {
        final var result = new short[length];
        for (var i = 0; i < length; i++) {
            result[i] = (short) i;
        }
        return result;
    }

    /**
     * Creates consecutive float values.
     *
     * @param length number of values.
     * @param start  first value.
     * @return a new array.
     */
    private static float[] floatSequence(final int length, final float start) {
        final var result = new float[length];
        for (var i = 0; i < length; i++) {
            result[i] = start + i;
        }
        return result;
    }

    /**
     * Checks that two chunks have the same content.
     *
     * @param expected  expected chunk.
     * @param actual    actual chunk.
     * @param tolerance tolerance of coordinates, normals and bounds.
     */
    private static void assertChunkEquals(final DataChunk expected, final DataChunk actual, final float tolerance) {
        assertArrayEquals(expected.getVerticesCoordinatesData(), actual.getVerticesCoordinatesData(), tolerance);
        assertArrayEquals(expected.getNormalsData(), actual.getNormalsData(), tolerance);
        assertArrayEquals(expected.getIndicesData(), actual.getIndicesData());
        assertArrayEquals(expected.getColorData(), actual.getColorData());
        assertArrayEquals(expected.getFloatColorData(), actual.getFloatColorData());
        assertArrayEquals(expected.getTextureCoordinatesData(), actual.getTextureCoordinatesData());
        assertArrayEquals(expected.getSecondTextureCoordinatesData(), actual.getSecondTextureCoordinatesData());
        assertEquals(expected.getVertexAttributes().size(), actual.getVertexAttributes().size());
        for (final var attribute : expected.getVertexAttributes()) {
            final var other = actual.getVertexAttribute(attribute.getName());
            assertEquals(attribute.getComponents(), other.getComponents());
            assertArrayEquals(attribute.getValues(), other.getValues());
        }
        assertEquals(expected.getColorComponents(), actual.getColorComponents());
        assertEquals(expected.getPrimitiveType(), actual.getPrimitiveType());
        assertEquals(expected.getName(), actual.getName());
        assertSame(expected.getMaterial(), actual.getMaterial());
        assertSame(expected.getTransform(), actual.getTransform());
        assertEquals(expected.getMinX(), actual.getMinX(), tolerance);
        assertEquals(expected.getMinY(), actual.getMinY(), tolerance);
        assertEquals(expected.getMinZ(), actual.getMinZ(), tolerance);
        assertEquals(expected.getMaxX(), actual.getMaxX(), tolerance);
        assertEquals(expected.getMaxY(), actual.getMaxY(), tolerance);
        assertEquals(expected.getMaxZ(), actual.getMaxZ(), tolerance);
    }

    /**
     * Creates a skin whose joints are the first nodes.
     *
     * @param jointCount number of joints.
     * @return a new skin.
     */
    private static SceneSkin skinOf(final int jointCount) {
        final var joints = new int[jointCount];
        for (var i = 0; i < jointCount; i++) {
            joints[i] = i;
        }
        return new SceneSkin(NAME, joints, null, SceneSkin.NO_SKELETON_ROOT);
    }

    /**
     * Sets the skin and influences of a chunk.
     *
     * @param chunk      chunk.
     * @param skin       skin.
     * @param influences influences per vertex.
     * @param joints     unsigned joint indices.
     * @param weights    joint weights.
     */
    private static void skin(final DataChunk chunk, final SceneSkin skin, final int influences,
                             final short[] joints, final float[] weights) {
        chunk.setSkin(skin);
        chunk.setInfluencesPerVertex(influences);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
    }

    /**
     * Checks that two chunks have the same skin and influences.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertInfluencesEqual(final DataChunk expected, final DataChunk actual) {
        assertSame(expected.getSkin(), actual.getSkin());
        assertEquals(expected.getInfluencesPerVertex(), actual.getInfluencesPerVertex());
        assertArrayEquals(expected.getJointIndicesData(), actual.getJointIndicesData());
        assertArrayEquals(expected.getJointWeightsData(), actual.getJointWeightsData());
    }

    /**
     * Checks that two chunks have the same morph targets.
     *
     * @param expected expected chunk.
     * @param actual   actual chunk.
     */
    private static void assertMorphTargetsEqual(final DataChunk expected, final DataChunk actual) {
        assertEquals(expected.getMorphTargets().size(), actual.getMorphTargets().size());
        for (var i = 0; i < expected.getMorphTargets().size(); i++) {
            final var target = expected.getMorphTargets().get(i);
            final var other = actual.getMorphTargets().get(i);
            assertEquals(target.getName(), other.getName());
            assertEquals(target.getDefaultWeight(), other.getDefaultWeight());
            assertArrayEquals(target.getPositionDeltas(), other.getPositionDeltas());
            assertArrayEquals(target.getNormalDeltas(), other.getNormalDeltas());
        }
    }
}
