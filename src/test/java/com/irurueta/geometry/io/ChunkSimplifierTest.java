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
package com.irurueta.geometry.io;

import com.irurueta.algebra.AlgebraException;
import com.irurueta.geometry.io.internal.core.TestTransformations;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ChunkSimplifier}.
 */
class ChunkSimplifierTest {

    /**
     * Target ratio used to simplify.
     */
    private static final double RATIO = 0.1;

    /**
     * Number of subdivisions of the icosphere of the acceptance criteria.
     */
    private static final int SUBDIVISIONS = 5;

    /**
     * Number of subdivisions of smaller icospheres.
     */
    private static final int SMALL_SUBDIVISIONS = 3;

    /**
     * Number of triangles of the icosphere of the acceptance criteria.
     */
    private static final int SPHERE_TRIANGLES = 20480;

    /**
     * Maximum number of triangles of the simplified icosphere.
     */
    private static final int MAX_SPHERE_TRIANGLES = 2048;

    /**
     * Radius of the icospheres.
     */
    private static final double RADIUS = SimplifierTestData.RADIUS;

    /**
     * Relative tolerance of the radius of a simplified sphere.
     */
    private static final double RADIUS_TOLERANCE = 0.01;

    /**
     * Number of cells of each side of a grid.
     */
    private static final int CELLS = 10;

    /**
     * Target number of triangles of several chunks.
     */
    private static final int TARGET_TRIANGLES = 100;

    /**
     * Tolerance for interpolated or transformed values.
     */
    private static final float TOLERANCE = 1e-5f;

    /**
     * Target ratio larger than allowed.
     */
    private static final double INVALID_RATIO = 1.5;

    /**
     * Crease angle larger than allowed.
     */
    private static final double INVALID_CREASE_ANGLE = 4.0;

    /**
     * Number of components of a colour with alpha.
     */
    private static final int COLOR_COMPONENTS = 4;

    /**
     * X coordinate of the border between the two halves of a grid.
     */
    private static final float BORDER_X = 0.5f;

    /**
     * Name of a chunk.
     */
    private static final String NAME = "part";

    /**
     * Name of a vertex attribute.
     */
    private static final String ATTRIBUTE = "intensity";

    /**
     * Offset of georeferenced coordinates.
     */
    private static final double OFFSET = 4500000.0;

    /**
     * Height of the spike of a grid.
     */
    private static final float SPIKE_HEIGHT = 0.5f;

    /**
     * Maximum error allowed around a spike.
     */
    private static final double SPIKE_ERROR = 0.05;

    /**
     * Height of the waves of a grid.
     */
    private static final float WAVE_HEIGHT = 0.01f;

    /**
     * Maximum error larger than the waves of a grid, but lower than the waves once scaled.
     */
    private static final double WAVE_ERROR = 0.05;

    /**
     * Number of values of a coordinate.
     */
    private static final int XYZ = 3;

    /**
     * Number of joints of the skin of the skinned surface.
     */
    private static final int SKIN_JOINTS = 4;

    /**
     * Joint palette of the left half of the skinned surface, which does not use joint 1.
     */
    private static final int[] FIRST_PALETTE = {0, 2, 3};

    /**
     * Joint palette of the right half of the skinned surface, not in ascending order, which does not use joint 0.
     */
    private static final int[] SECOND_PALETTE = {3, 1, 2};

    /**
     * Angles in radians of the poses of the joints of the skinned surface.
     */
    private static final double[] POSE_ANGLES = {0.0, 0.3, 1.1, -0.8, 2.5};

    /**
     * Tolerance of the sum of the weights of a vertex.
     */
    private static final double WEIGHT_TOLERANCE = 1e-6;

    /**
     * The settings have no stop condition by default and use the default crease angle.
     */
    @Test
    void constructor_whenCreated_hasDefaultValues() {
        final var simplifier = new ChunkSimplifier();

        assertAll(
                () -> assertNull(simplifier.getTargetRatio()),
                () -> assertNull(simplifier.getTargetTriangles()),
                () -> assertNull(simplifier.getMaximumError()),
                () -> assertNull(simplifier.getMaximumRelativeError()),
                () -> assertEquals(ChunkSimplifier.DEFAULT_CREASE_ANGLE, simplifier.getCreaseAngle()),
                () -> assertFalse(simplifier.isStopConditionSet()));
    }

    /**
     * Each stop condition can be set and unset on its own.
     */
    @Test
    void isStopConditionSet_whenAnyConditionIsSet_returnsTrue() {
        final var simplifier = new ChunkSimplifier();

        simplifier.setTargetRatio(RATIO);
        assertEquals(RATIO, simplifier.getTargetRatio());
        assertTrue(simplifier.isStopConditionSet());
        simplifier.setTargetRatio(null);

        simplifier.setTargetTriangles(TARGET_TRIANGLES);
        assertEquals(TARGET_TRIANGLES, simplifier.getTargetTriangles());
        assertTrue(simplifier.isStopConditionSet());
        simplifier.setTargetTriangles(null);

        simplifier.setMaximumError(SPIKE_ERROR);
        assertEquals(SPIKE_ERROR, simplifier.getMaximumError());
        assertTrue(simplifier.isStopConditionSet());
        simplifier.setMaximumError(null);

        simplifier.setMaximumRelativeError(WAVE_ERROR);
        assertEquals(WAVE_ERROR, simplifier.getMaximumRelativeError());
        assertTrue(simplifier.isStopConditionSet());
        simplifier.setMaximumRelativeError(null);

        assertFalse(simplifier.isStopConditionSet());
    }

    /**
     * Invalid values and a missing stop condition are rejected.
     */
    @Test
    void invalidConfiguration() {
        final var simplifier = new ChunkSimplifier();
        final var chunks = List.of(grid(0.0f, 1.0f));

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setTargetRatio(INVALID_RATIO)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setTargetRatio(-1.0)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setTargetRatio(Double.NaN)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setTargetTriangles(-1)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setMaximumError(-1.0)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setMaximumError(Double.NaN)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setMaximumRelativeError(-1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> simplifier.setMaximumRelativeError(Double.NaN)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setCreaseAngle(-1.0)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> simplifier.setCreaseAngle(INVALID_CREASE_ANGLE)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.setCreaseAngle(Double.NaN)),
                () -> assertThrows(IllegalArgumentException.class, () -> simplifier.simplify(chunks)));
        assertFalse(simplifier.isStopConditionSet());
        assertEquals(ChunkSimplifier.DEFAULT_CREASE_ANGLE, simplifier.getCreaseAngle());
    }

    /**
     * A sphere reaches the target ratio and keeps its shape.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void sphereInOneChunk() throws GeometryDataException {
        final var sphere = SimplifierTestData.icosphere(SUBDIVISIONS);
        assertEquals(SPHERE_TRIANGLES, triangles(sphere));

        final var result = ratioSimplifier().simplify(List.of(sphere)).getFirst();

        assertTrue(triangles(result) > 0);
        assertTrue(triangles(result) <= MAX_SPHERE_TRIANGLES);
        final var coords = result.getVerticesCoordinatesData();
        for (var i = 0; i < coords.length; i += XYZ) {
            final var distance = Math.sqrt(coords[i] * coords[i] + coords[i + 1] * coords[i + 1]
                    + coords[i + 2] * coords[i + 2]);
            assertEquals(RADIUS, distance, RADIUS * RADIUS_TOLERANCE);
        }
    }

    /**
     * The simplified chunk keeps the attributes, material, name and transformation, and gets a new bounding box.
     *
     * @param floatColors true to use float colors, false to use short ones.
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void attributesAreKept(final boolean floatColors) throws AlgebraException, GeometryDataException {
        final var chunk = grid(0.0f, 1.0f);
        final var vertices = chunk.getVerticesCoordinatesData().length / XYZ;
        final var normals = new float[vertices * XYZ];
        for (var i = 2; i < normals.length; i += XYZ) {
            normals[i] = 1.0f;
        }
        chunk.setNormalsData(normals);
        chunk.setColorComponents(COLOR_COMPONENTS);
        if (floatColors) {
            chunk.setFloatColorData(new float[vertices * 4]);
        } else {
            chunk.setColorData(new short[vertices * 4]);
        }
        chunk.setTextureCoordinatesData(new float[vertices * 2]);
        chunk.setSecondTextureCoordinatesData(new float[vertices * 2]);
        final var material = new Material();
        chunk.setMaterial(material);
        chunk.setName(NAME);
        final var transform = TestTransformations.rotationZ();
        chunk.setTransform(transform);

        final var result = ratioSimplifier().simplify(List.of(chunk)).getFirst();

        final var coords = result.getVerticesCoordinatesData();
        final var count = coords.length / XYZ;
        assertTrue(count < vertices);
        assertEquals(count * XYZ, result.getNormalsData().length);
        assertEquals(COLOR_COMPONENTS, result.getColorComponents());
        if (floatColors) {
            assertEquals(count * 4, result.getFloatColorData().length);
            assertNull(result.getColorData());
        } else {
            assertEquals(count * 4, result.getColorData().length);
            assertNull(result.getFloatColorData());
        }
        assertEquals(count * 2, result.getTextureCoordinatesData().length);
        assertEquals(count * 2, result.getSecondTextureCoordinatesData().length);
        assertSame(material, result.getMaterial());
        assertEquals(NAME, result.getName());
        assertSame(transform, result.getTransform());
        assertArrayEquals(new float[]{minimum(coords, 0), minimum(coords, 1), minimum(coords, 2)},
                new float[]{result.getMinX(), result.getMinY(), result.getMinZ()});
        assertArrayEquals(new float[]{maximum(coords, 0), maximum(coords, 1), maximum(coords, 2)},
                new float[]{result.getMaxX(), result.getMaxY(), result.getMaxZ()});
    }

    /**
     * Chunks sharing a border have the same vertices on it once simplified.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void noGapsBetweenChunks() throws GeometryDataException {
        final var chunks = List.of(grid(0.0f, 0.5f), grid(0.5f, 0.5f));

        final var result = ratioSimplifier().simplify(chunks);

        assertSameBorder(result, BORDER_X);
        assertTrue(triangles(result.getFirst()) + triangles(result.getLast())
                < triangles(chunks.getFirst()) + triangles(chunks.getLast()));
    }

    /**
     * Point clouds are returned as they are, and input chunks are not modified.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void otherPrimitivesAndInputUnchanged() throws GeometryDataException {
        final var mesh = grid(0.0f, 1.0f);
        final var points = new DataChunk();
        points.setPrimitiveType(PrimitiveType.POINTS);
        points.setVerticesCoordinatesData(new float[]{1, 2, 3, 4, 5, 6});
        final var meshCoords = mesh.getVerticesCoordinatesData().clone();
        final var meshIndices = mesh.getIndicesData().clone();

        final var chunks = List.of(mesh, points);

        final var result = ratioSimplifier().simplify(chunks);

        assertEquals(chunks.size(), result.size());
        assertNotSame(mesh, result.getFirst());
        assertSame(points, result.getLast());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, result.getLast().getVerticesCoordinatesData());
        assertArrayEquals(meshCoords, mesh.getVerticesCoordinatesData());
        assertArrayEquals(meshIndices, mesh.getIndicesData());
    }

    /**
     * Values of vertex attributes are interpolated and stay with their vertex.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenVertexAttributes_keepsValues() throws GeometryDataException {
        final var chunk = grid(0.0f, 1.0f);
        final var coords = chunk.getVerticesCoordinatesData();
        final var values = new float[coords.length / XYZ];
        for (var i = 0; i < values.length; i++) {
            values[i] = coords[i * XYZ];
        }
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE, 1, values));

        final var result = ratioSimplifier().simplify(List.of(chunk)).getFirst();

        final var newCoords = result.getVerticesCoordinatesData();
        final var newValues = result.getVertexAttribute(ATTRIBUTE).getValues();
        assertTrue(newValues.length < values.length);
        assertEquals(newCoords.length / XYZ, newValues.length);
        for (var i = 0; i < newValues.length; i++) {
            assertEquals(newCoords[i * XYZ], newValues[i], TOLERANCE);
        }
    }

    /**
     * The target number of triangles applies to the whole list.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenTargetTrianglesAndSeveralChunks_appliesToTheWholeList() throws GeometryDataException {
        final var chunks = List.of(grid(0.0f, 1.0f), grid(1.0f, 1.0f), grid(2.0f, 1.0f));
        final var simplifier = new ChunkSimplifier();
        simplifier.setTargetTriangles(TARGET_TRIANGLES);

        final var result = simplifier.simplify(chunks);

        final var total = result.stream().mapToInt(ChunkSimplifierTest::triangles).sum();
        assertTrue(total > 0);
        assertTrue(total <= TARGET_TRIANGLES);
    }

    /**
     * A spike higher than the maximum error is kept, while the flat area is reduced.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenMaximumError_respectsIt() throws GeometryDataException {
        final var chunk = grid(0.0f, 1.0f);
        final var coords = chunk.getVerticesCoordinatesData();
        coords[((CELLS + 1) * (CELLS / 2) + CELLS / 2) * XYZ + 2] = SPIKE_HEIGHT;
        final var simplifier = new ChunkSimplifier();
        simplifier.setMaximumError(SPIKE_ERROR);

        final var result = simplifier.simplify(List.of(chunk)).getFirst();

        assertTrue(triangles(result) < triangles(chunk));
        assertTrue(maximum(result.getVerticesCoordinatesData(), 2) >= SPIKE_HEIGHT - SPIKE_ERROR);
    }

    /**
     * A relative error of the size of the surface allows removing a spike.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenMaximumRelativeError_simplifies() throws GeometryDataException {
        final var chunk = grid(0.0f, 1.0f);
        final var simplifier = new ChunkSimplifier();
        simplifier.setMaximumRelativeError(WAVE_ERROR);

        final var result = simplifier.simplify(List.of(chunk)).getFirst();

        assertTrue(triangles(result) < triangles(chunk));
    }

    /**
     * Meshes with one normal per face are reduced with the default crease angle.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenNormalsPerFaceAndDefaultCreaseAngle_reducesTriangles() throws GeometryDataException {
        final var chunk = faceted(SimplifierTestData.icosphere(SMALL_SUBDIVISIONS));

        final var result = ratioSimplifier().simplify(List.of(chunk)).getFirst();

        assertTrue(triangles(result) <= RATIO * triangles(chunk));
        assertEquals(result.getVerticesCoordinatesData().length, result.getNormalsData().length);
    }

    /**
     * Meshes with one normal per face cannot be reduced without a crease angle.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenNormalsPerFaceAndNoCreaseAngle_keepsTriangles() throws GeometryDataException {
        final var chunk = faceted(SimplifierTestData.icosphere(SMALL_SUBDIVISIONS));
        final var simplifier = ratioSimplifier();
        simplifier.setCreaseAngle(null);

        final var result = simplifier.simplify(List.of(chunk)).getFirst();

        assertNull(simplifier.getCreaseAngle());
        assertEquals(triangles(chunk), triangles(result));
    }

    /**
     * Chunks with the same georeferenced transformation have no gaps.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenSameTransformation_leavesNoGaps() throws AlgebraException, GeometryDataException {
        final var transform = TestTransformations.transformation(new double[]{0, -1, 0, OFFSET,
                1, 0, 0, OFFSET,
                0, 0, 1, OFFSET,
                0, 0, 0, 1});
        final var chunks = List.of(grid(0.0f, 0.5f), grid(0.5f, 0.5f));
        chunks.forEach(chunk -> chunk.setTransform(transform));

        final var result = ratioSimplifier().simplify(chunks);

        assertSameBorder(result, BORDER_X);
        assertTrue(triangles(result.getFirst()) < triangles(chunks.getFirst()));
    }

    /**
     * The maximum error is a distance in the scene, so a scale changes what can be removed.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenScale_measuresErrorInSceneUnits() throws AlgebraException, GeometryDataException {
        final var plain = grid(0.0f, 1.0f);
        final var coords = plain.getVerticesCoordinatesData();
        for (var i = 0; i < coords.length; i += XYZ) {
            coords[i + 2] = (i / XYZ) % 2 == 0 ? WAVE_HEIGHT : 0.0f;
        }
        final var scaled = grid(0.0f, 1.0f);
        scaled.setVerticesCoordinatesData(coords.clone());
        scaled.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 100, 0,
                0, 0, 0, 1}));
        final var simplifier = new ChunkSimplifier();
        simplifier.setMaximumError(WAVE_ERROR);

        final var plainResult = simplifier.simplify(List.of(plain)).getFirst();
        final var scaledResult = simplifier.simplify(List.of(scaled)).getFirst();

        assertTrue(triangles(plainResult) < triangles(scaledResult));
    }

    /**
     * A chunk whose transformation cannot be undone is returned as it is.
     *
     * @throws AlgebraException      never happens.
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenDegenerateTransformation_returnsSameInstance()
            throws AlgebraException, GeometryDataException {
        final var degenerate = grid(0.0f, 1.0f);
        degenerate.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 1}));
        final var other = grid(1.0f, 1.0f);

        final var result = ratioSimplifier().simplify(List.of(degenerate, other));

        assertSame(degenerate, result.getFirst());
        assertNotSame(other, result.getLast());
        assertTrue(triangles(result.getLast()) < triangles(other));
    }

    /**
     * A chunk losing all its triangles is returned empty, in its position.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenChunkLosesAllTriangles_returnsEmptyChunk() throws GeometryDataException {
        final var collapsed = new DataChunk();
        collapsed.setVerticesCoordinatesData(new float[]{5, 5, 5, 5, 5, 5, 5, 5, 5});
        collapsed.setIndicesData(new int[]{0, 1, 2});
        collapsed.setName(NAME);
        final var chunks = List.of(collapsed, grid(0.0f, 1.0f));

        final var result = ratioSimplifier().simplify(chunks);

        assertEquals(chunks.size(), result.size());
        final var empty = result.getFirst();
        assertEquals(NAME, empty.getName());
        assertEquals(0, empty.getVerticesCoordinatesData().length);
        assertEquals(0, empty.getIndicesData().length);
        assertTrue(triangles(result.getLast()) > 0);
    }

    /**
     * An empty list results in a new empty list.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenEmptyList_returnsEmptyList() throws GeometryDataException {
        final var chunks = new ArrayList<DataChunk>();

        final var result = ratioSimplifier().simplify(chunks);

        assertTrue(result.isEmpty());
        assertNotSame(chunks, result);
    }

    /**
     * Without triangles to simplify, the same chunks are returned in a new list.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenNoTriangles_returnsSameInstances() throws GeometryDataException {
        final var empty = new DataChunk();
        final var chunks = new ArrayList<>(List.of(empty));

        final var result = ratioSimplifier().simplify(chunks);

        assertNotSame(chunks, result);
        assertSame(empty, result.getFirst());
    }

    /**
     * A NaN coordinate of a triangle is rejected.
     */
    @Test
    void simplify_whenNaNCoordinate_throwsGeometryDataException() {
        final var chunk = grid(0.0f, 1.0f);
        chunk.getVerticesCoordinatesData()[0] = Float.NaN;
        final var chunks = List.of(chunk);
        final var simplifier = ratioSimplifier();

        assertThrows(GeometryDataException.class, () -> simplifier.simplify(chunks));
    }

    /**
     * A vertex sent to infinity by the transformation is rejected.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void simplify_whenTransformedCoordinateIsNotFinite_throwsGeometryDataException() throws AlgebraException {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{-1, 0, 0, 0, 0, 0, 0, 1, 0});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setTransform(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                1, 0, 0, 1}));
        final var chunks = List.of(chunk);
        final var simplifier = ratioSimplifier();

        assertThrows(GeometryDataException.class, () -> simplifier.simplify(chunks));
    }

    /**
     * Inconsistent arrays are rejected.
     */
    @Test
    void simplify_whenInconsistentChunk_throwsGeometryDataException() {
        final var chunk = grid(0.0f, 1.0f);
        chunk.setNormalsData(new float[XYZ]);
        final var chunks = List.of(chunk);
        final var simplifier = ratioSimplifier();

        assertThrows(GeometryDataException.class, () -> simplifier.simplify(chunks));
    }

    /**
     * A skinned surface in two chunks, which use different joints, is simplified keeping its skin, with valid joints,
     * weights that add up to 1 and no gaps between the chunks in any pose.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenSkinnedSurfaceInTwoChunks_keepsSkinWithoutGapsInAnyPose() throws GeometryDataException {
        final var builder = new Scene.Builder();
        final var joints = new int[SKIN_JOINTS];
        for (var i = 0; i < SKIN_JOINTS; i++) {
            joints[i] = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        }
        final var skin = new SceneSkin(null, joints, null, SceneSkin.NO_SKELETON_ROOT);
        builder.addSkin(skin);
        final var scene = builder.build();
        final var chunks = List.of(skinnedGrid(skin, 0.0f), skinnedGrid(skin, BORDER_X));

        final var result = ratioSimplifier().simplify(chunks);

        assertEquals(chunks.size(), result.size());
        for (var i = 0; i < result.size(); i++) {
            final var chunk = result.get(i);
            assertTrue(triangles(chunk) > 0);
            assertTrue(triangles(chunk) < triangles(chunks.get(i)));
            assertSame(skin, chunk.getSkin());
            assertEquals(DataChunk.DEFAULT_INFLUENCES_PER_VERTEX, chunk.getInfluencesPerVertex());
            final var count = chunk.getVerticesCoordinatesData().length / XYZ
                    * DataChunk.DEFAULT_INFLUENCES_PER_VERTEX;
            assertEquals(count, chunk.getJointIndicesData().length);
            assertEquals(count, chunk.getJointWeightsData().length);
            for (var v = 0; v < count; v += DataChunk.DEFAULT_INFLUENCES_PER_VERTEX) {
                var sum = 0.0;
                for (var k = v; k < v + DataChunk.DEFAULT_INFLUENCES_PER_VERTEX; k++) {
                    assertTrue(Short.toUnsignedInt(chunk.getJointIndicesData()[k]) < SKIN_JOINTS);
                    assertTrue(chunk.getJointWeightsData()[k] >= 0.0f);
                    sum += chunk.getJointWeightsData()[k];
                }
                assertEquals(1.0, sum, WEIGHT_TOLERANCE);
            }
        }

        assertNoGapsInPoses(scene, joints, result);
    }

    /**
     * Skinned chunks of nodes with different transformations, one of them degenerate, are simplified as one surface in
     * the space of their mesh, because skinning ignores the transformation of the node: both are simplified, keep
     * their transformation and have no gaps between them in any pose.
     *
     * @throws GeometryDataException never happens.
     * @throws AlgebraException      never happens.
     */
    @Test
    void simplify_whenSkinnedChunksHaveDifferentTransforms_ignoresThemWithoutGapsInAnyPose()
            throws GeometryDataException, AlgebraException {
        final var builder = new Scene.Builder();
        final var joints = new int[SKIN_JOINTS];
        for (var i = 0; i < SKIN_JOINTS; i++) {
            joints[i] = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        }
        final var skin = new SceneSkin(null, joints, null, SceneSkin.NO_SKELETON_ROOT);
        builder.addSkin(skin);
        final var scene = builder.build();
        final var rotated = TestTransformations.rotationZ();
        final var degenerate = TestTransformations.transformation(new double[]{1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 1});
        final var chunks = List.of(skinnedGrid(skin, 0.0f), skinnedGrid(skin, BORDER_X));
        chunks.getFirst().setTransform(rotated);
        chunks.getLast().setTransform(degenerate);
        final var firstCoords = chunks.getFirst().getVerticesCoordinatesData().clone();

        final var result = ratioSimplifier().simplify(chunks);

        assertSame(rotated, result.getFirst().getTransform());
        assertSame(degenerate, result.getLast().getTransform());
        assertArrayEquals(firstCoords, chunks.getFirst().getVerticesCoordinatesData());
        for (var i = 0; i < result.size(); i++) {
            assertTrue(triangles(result.get(i)) > 0);
            assertTrue(triangles(result.get(i)) < triangles(chunks.get(i)));
            assertSame(skin, result.get(i).getSkin());
        }
        assertNoGapsInPoses(scene, joints, result);
    }

    /**
     * A skinned surface in two chunks with different joint palettes is simplified keeping the palettes, with valid
     * indices and no gaps between the chunks in any pose.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void simplify_whenChunksHaveDifferentPalettes_keepsThemWithoutGapsInAnyPose() throws GeometryDataException {
        final var builder = new Scene.Builder();
        final var joints = new int[SKIN_JOINTS];
        for (var i = 0; i < SKIN_JOINTS; i++) {
            joints[i] = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        }
        final var skin = new SceneSkin(null, joints, null, SceneSkin.NO_SKELETON_ROOT);
        builder.addSkin(skin);
        final var scene = builder.build();
        final var chunks = List.of(paletted(skinnedGrid(skin, 0.0f), FIRST_PALETTE),
                paletted(skinnedGrid(skin, BORDER_X), SECOND_PALETTE));

        final var result = ratioSimplifier().simplify(chunks);

        assertEquals(chunks.size(), result.size());
        for (var i = 0; i < result.size(); i++) {
            final var chunk = result.get(i);
            final var palette = chunks.get(i).getJointPalette();
            assertTrue(triangles(chunk) > 0);
            assertTrue(triangles(chunk) < triangles(chunks.get(i)));
            assertArrayEquals(palette, chunk.getJointPalette());
            for (final var index : chunk.getJointIndicesData()) {
                assertTrue(Short.toUnsignedInt(index) < palette.length);
            }
        }

        assertNoGapsInPoses(scene, joints, result.stream().map(ChunkSimplifierTest::unpaletted).toList());
    }

    /**
     * A morphed surface in two chunks, rigid or skinned, is simplified keeping its morph targets, with a delta for
     * each vertex and without opening the border between the chunks when every target has a weight of 1.
     *
     * @param skinned whether the surface is also skinned.
     * @throws GeometryDataException never happens.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void simplify_whenMorphedSurfaceInTwoChunks_keepsTargetsWithoutGaps(final boolean skinned)
            throws GeometryDataException {
        final var builder = new Scene.Builder();
        final var joints = new int[SKIN_JOINTS];
        for (var i = 0; i < SKIN_JOINTS; i++) {
            joints[i] = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        }
        final var meshNode = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(meshNode, new double[]{1.0, 1.0});
        final var skin = new SceneSkin(null, joints, null, SceneSkin.NO_SKELETON_ROOT);
        builder.addSkin(skin);
        final var scene = builder.build();
        final var chunks = new ArrayList<DataChunk>();
        for (final var x : new float[]{0.0f, BORDER_X}) {
            final var chunk = skinned ? skinnedGrid(skin, x) : grid(x, BORDER_X);
            chunk.setNode(scene.getNode(meshNode));
            chunk.setMorphTargets(morphTargets(chunk.getVerticesCoordinatesData()));
            chunks.add(chunk);
        }

        final var result = ratioSimplifier().simplify(chunks);

        assertEquals(chunks.size(), result.size());
        final var borders = new ArrayList<Set<String>>();
        final var pose = new ScenePose(scene);
        for (var i = 0; i < result.size(); i++) {
            final var chunk = result.get(i);
            assertTrue(triangles(chunk) > 0);
            assertTrue(triangles(chunk) < triangles(chunks.get(i)));
            final var length = chunk.getVerticesCoordinatesData().length;
            assertEquals(chunks.get(i).getMorphTargets().size(), chunk.getMorphTargets().size());
            for (final var target : chunk.getMorphTargets()) {
                assertEquals(length, target.getPositionDeltas().length);
            }

            final var morphed = new float[length];
            if (skinned) {
                new ChunkSkinner().skin(chunk, pose, morphed, 0, null, 0);
            } else {
                new ChunkMorpher().morph(chunk, pose, morphed, 0, null, 0);
            }
            final var bind = chunk.getVerticesCoordinatesData();
            final var border = new HashSet<String>();
            for (var v = 0; v < length; v += XYZ) {
                if (Math.abs(bind[v] - BORDER_X) <= TOLERANCE) {
                    border.add(Arrays.toString(Arrays.copyOfRange(morphed, v, v + XYZ)));
                }
            }
            borders.add(border);
        }
        assertFalse(borders.getFirst().isEmpty());
        assertEquals(borders.getFirst(), borders.getLast());
    }

    /**
     * Checks that simplified chunks lose their vertex animation.
     *
     * @throws Exception if something fails.
     */
    @Test
    void simplify_whenChunkHasVertexAnimation_givesSimplifiedChunkWithoutIt() throws Exception {
        final var chunk = VertexAnimationSamples.bind(grid(0.0f, 1.0f), VertexAnimationSamples.animation());

        final var result = ratioSimplifier().simplify(List.of(chunk));

        assertNull(result.getFirst().getVertexAnimation());
        assertTrue(triangles(result.getFirst()) < triangles(chunk));
        assertTrue(chunk.isVertexAnimationAvailable());
    }

    /**
     * Checks that chunks that are not simplified keep their vertex animation.
     *
     * @throws Exception if something fails.
     */
    @Test
    void simplify_whenChunkOfPointsHasVertexAnimation_keepsIt() throws Exception {
        final var chunk = VertexAnimationSamples.bind(VertexAnimationSamples.triangle(),
                VertexAnimationSamples.animation());
        chunk.setIndicesData(null);
        chunk.setPrimitiveType(PrimitiveType.POINTS);

        final var result = ratioSimplifier().simplify(List.of(chunk));

        assertSame(chunk, result.getFirst());
        assertTrue(result.getFirst().isVertexAnimationAvailable());
    }

    /**
     * Creates a simplifier with the target ratio of the tests.
     *
     * @return a new simplifier.
     */
    private static ChunkSimplifier ratioSimplifier() {
        final var simplifier = new ChunkSimplifier();
        simplifier.setTargetRatio(RATIO);
        return simplifier;
    }

    /**
     * Creates a flat indexed grid on the z = 0 plane, spanning a height of 1.
     *
     * @param x     minimum x coordinate.
     * @param width width of the grid.
     * @return a new chunk.
     */
    private static DataChunk grid(final float x, final float width) {
        final var side = CELLS + 1;
        final var coords = new float[side * side * XYZ];
        for (var row = 0; row < side; row++) {
            for (var column = 0; column < side; column++) {
                final var offset = (row * side + column) * XYZ;
                coords[offset] = x + width * column / CELLS;
                coords[offset + 1] = (float) row / CELLS;
            }
        }
        final var indices = new ArrayList<Integer>();
        for (var row = 0; row < CELLS; row++) {
            for (var column = 0; column < CELLS; column++) {
                final var v = row * side + column;
                indices.addAll(List.of(v, v + 1, v + side + 1, v, v + side + 1, v + side));
            }
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setIndicesData(indices.stream().mapToInt(Integer::intValue).toArray());
        return chunk;
    }

    /**
     * Creates a chunk without indices and with one normal per face, as read from STL files.
     *
     * @param chunk indexed chunk.
     * @return a new chunk.
     */
    private static DataChunk faceted(final DataChunk chunk) {
        final var source = chunk.getVerticesCoordinatesData();
        final var indices = chunk.getIndicesData();
        final var coords = new float[indices.length * XYZ];
        for (var i = 0; i < indices.length; i++) {
            System.arraycopy(source, indices[i] * XYZ, coords, i * XYZ, XYZ);
        }
        final var normals = new float[coords.length];
        for (var f = 0; f < coords.length; f += XYZ * XYZ) {
            final var ux = coords[f + 3] - coords[f];
            final var uy = coords[f + 4] - coords[f + 1];
            final var uz = coords[f + 5] - coords[f + 2];
            final var vx = coords[f + 6] - coords[f];
            final var vy = coords[f + 7] - coords[f + 1];
            final var vz = coords[f + 8] - coords[f + 2];
            final var nx = uy * vz - uz * vy;
            final var ny = uz * vx - ux * vz;
            final var nz = ux * vy - uy * vx;
            final var length = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
            for (var k = 0; k < XYZ; k++) {
                normals[f + k * XYZ] = nx / length;
                normals[f + k * XYZ + 1] = ny / length;
                normals[f + k * XYZ + 2] = nz / length;
            }
        }
        final var result = new DataChunk();
        result.setVerticesCoordinatesData(coords);
        result.setNormalsData(normals);
        result.setPrimitiveType(PrimitiveType.TRIANGLES);
        return result;
    }

    /**
     * Gets the number of triangles of a chunk.
     *
     * @param chunk chunk containing triangles.
     * @return number of triangles.
     */
    private static int triangles(final DataChunk chunk) {
        final var indices = chunk.getIndicesData();
        return indices == null ? chunk.getVerticesCoordinatesData().length / (XYZ * XYZ) : indices.length / XYZ;
    }

    /**
     * Asserts that two chunks have vertices on a border, at the same positions.
     *
     * @param chunks the two chunks.
     * @param x      x coordinate of the border.
     */
    private static void assertSameBorder(final List<DataChunk> chunks, final float x) {
        final var first = border(chunks.getFirst(), x);
        assertFalse(first.isEmpty());
        assertEquals(first, border(chunks.getLast(), x));
    }

    /**
     * Gets the positions of the vertices of a chunk on a border.
     *
     * @param chunk chunk.
     * @param x     x coordinate of the border.
     * @return positions.
     */
    private static Set<String> border(final DataChunk chunk, final float x) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var positions = new ArrayList<float[]>();
        for (var i = 0; i < coords.length; i += XYZ) {
            if (Math.abs(coords[i] - x) <= TOLERANCE) {
                positions.add(Arrays.copyOfRange(coords, i, i + XYZ));
            }
        }
        return positions.stream().map(Arrays::toString).collect(Collectors.toSet());
    }

    /**
     * Gets the minimum value of a coordinate.
     *
     * @param coords coordinates.
     * @param axis   0, 1 or 2.
     * @return minimum value.
     */
    private static float minimum(final float[] coords, final int axis) {
        var result = Float.MAX_VALUE;
        for (var i = axis; i < coords.length; i += XYZ) {
            result = Math.min(result, coords[i]);
        }
        return result;
    }

    /**
     * Gets the maximum value of a coordinate.
     *
     * @param coords coordinates.
     * @param axis   0, 1 or 2.
     * @return maximum value.
     */
    private static float maximum(final float[] coords, final int axis) {
        var result = -Float.MAX_VALUE;
        for (var i = axis; i < coords.length; i += XYZ) {
            result = Math.max(result, coords[i]);
        }
        return result;
    }

    /**
     * Creates a skinned half of the unit grid. Joint 0 only influences the left half and joint 1 the right one, so
     * both halves use different joints, while joints 2 and 3 influence both of them.
     *
     * @param skin skin of the chunk.
     * @param x    minimum x coordinate.
     * @return a new chunk.
     */
    private static DataChunk skinnedGrid(final SceneSkin skin, final float x) {
        final var chunk = grid(x, BORDER_X);
        final var coords = chunk.getVerticesCoordinatesData();
        final var influences = DataChunk.DEFAULT_INFLUENCES_PER_VERTEX;
        final var joints = new short[coords.length / XYZ * influences];
        final var weights = new float[joints.length];
        for (var v = 0; v < coords.length / XYZ; v++) {
            final var u = coords[v * XYZ];
            final var w = coords[v * XYZ + 1];
            final var values = new float[]{Math.max(0.0f, BORDER_X - u), Math.max(0.0f, u - BORDER_X),
                w * BORDER_X, (1.0f - w) * BORDER_X};
            var sum = 0.0f;
            for (final var value : values) {
                sum += value;
            }
            for (var k = 0; k < influences; k++) {
                joints[v * influences + k] = (short) k;
                weights[v * influences + k] = values[k] / sum;
            }
        }
        chunk.setSkin(skin);
        chunk.setInfluencesPerVertex(influences);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        return chunk;
    }

    /**
     * Gives a joint palette to a skinned chunk, changing its joint indices to refer to it. Indices of influences
     * without weight become 0.
     *
     * @param chunk   skinned chunk without palette, which is modified.
     * @param palette joints of the skin, which must contain every joint with a weight in the chunk.
     * @return the chunk.
     */
    private static DataChunk paletted(final DataChunk chunk, final int[] palette) {
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var positions = Arrays.stream(palette).boxed().toList();
        for (var i = 0; i < joints.length; i++) {
            joints[i] = weights[i] > 0.0f ? (short) positions.indexOf((int) joints[i]) : 0;
        }
        chunk.setJointPalette(palette.clone());
        return chunk;
    }

    /**
     * Changes the joint indices of a chunk with a joint palette to joints of the skin, and removes the palette.
     *
     * @param chunk skinned chunk with a palette, which is modified.
     * @return the chunk.
     */
    private static DataChunk unpaletted(final DataChunk chunk) {
        final var joints = chunk.getJointIndicesData();
        final var palette = chunk.getJointPalette();
        for (var i = 0; i < joints.length; i++) {
            joints[i] = (short) palette[joints[i]];
        }
        chunk.setJointPalette(null);
        return chunk;
    }

    /**
     * Gets the skinned positions of the vertices of a chunk that are on the border in the bind shape.
     *
     * @param chunk   skinned chunk.
     * @param skinner skinner.
     * @param pose    pose.
     * @return positions.
     */
    private static Set<String> skinnedBorder(final DataChunk chunk, final ChunkSkinner skinner,
                                             final ScenePose pose) {
        final var bind = chunk.getVerticesCoordinatesData();
        final var skinned = new float[bind.length];
        skinner.skin(chunk, pose, skinned, 0, null, 0);
        final var result = new HashSet<String>();
        for (var i = 0; i < bind.length; i += XYZ) {
            if (Math.abs(bind[i] - BORDER_X) <= TOLERANCE) {
                result.add(Arrays.toString(Arrays.copyOfRange(skinned, i, i + XYZ)));
            }
        }
        return result;
    }

    /**
     * Checks that two skinned chunks have the same skinned positions on their common border in several poses.
     *
     * @param scene  scene of the skin of the chunks.
     * @param joints nodes of the joints of the skin.
     * @param result chunks to be checked, whose border is at {@link #BORDER_X} in the bind shape.
     */
    private static void assertNoGapsInPoses(final Scene scene, final int[] joints, final List<DataChunk> result) {
        final var pose = new ScenePose(scene);
        final var skinner = new ChunkSkinner();
        for (final var angle : POSE_ANGLES) {
            for (var i = 0; i < SKIN_JOINTS; i++) {
                // each joint turns around another axis and by another angle, so that the surface bends
                final var half = angle * (i + 1) / SKIN_JOINTS;
                final var rotation = new double[]{Math.cos(half), 0.0, 0.0, 0.0};
                rotation[1 + i % XYZ] = Math.sin(half);
                pose.setLocalTransform(joints[i], new double[]{0.0, 0.0, angle * i}, 0, rotation, 0,
                        new double[]{1.0, 1.0, 1.0}, 0);
            }

            final var first = skinnedBorder(result.getFirst(), skinner, pose);
            assertFalse(first.isEmpty());
            assertEquals(first, skinnedBorder(result.getLast(), skinner, pose), "at " + angle);
        }
    }
    /**
     * Creates two morph targets whose position deltas only depend on the position of each vertex, so that chunks that
     * share a border have the same deltas on it.
     *
     * @param coords positions of the vertices.
     * @return morph targets.
     */
    private static List<MorphTarget> morphTargets(final float[] coords) {
        final var first = new float[coords.length];
        final var second = new float[coords.length];
        for (var i = 0; i < coords.length; i += XYZ) {
            final var x = coords[i];
            final var y = coords[i + 1];
            first[i + 2] = x * (1.0f - x) * y;
            second[i] = y / CELLS;
            second[i + 2] = x * x;
        }
        return List.of(new MorphTarget(null, 0.0, first, null), new MorphTarget(null, 0.0, second, null));
    }
}
