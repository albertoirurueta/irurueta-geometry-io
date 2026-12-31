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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link DeformedChunkTransformer}.
 */
class DeformedChunkTransformerTest {

    /**
     * Tolerance of the comparisons.
     */
    private static final float ERROR = 1e-6f;

    /**
     * Number of values of a vector.
     */
    private static final int XYZ = 3;

    /**
     * Weight used to compare morphed shapes.
     */
    private static final float WEIGHT = 0.7f;

    /**
     * Name of the targets.
     */
    private static final String NAME = "target";

    /**
     * Default weight of the targets.
     */
    private static final double DEFAULT_WEIGHT = 0.5;

    /**
     * Number of influences of each vertex.
     */
    private static final int INFLUENCES = 1;

    /**
     * Column-major matrix with a rotation of 90 degrees around z, a scale that is not uniform with a reflection in x,
     * and a translation.
     */
    private static final double[] MATRIX = {
            0, -2, 0, 0,
            -3, 0, 0, 0,
            0, 0, 4, 0,
            5, 6, 7, 1};

    /**
     * Column-major matrix that flattens z.
     */
    private static final double[] DEGENERATE_MATRIX = {
            1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 0, 0,
            0, 0, 0, 1};

    /**
     * Positions of a triangle.
     */
    private static final float[] POSITIONS = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Unit normals of the triangle.
     */
    private static final float[] NORMALS = {0, 0, 1, 0.6f, 0.8f, 0, 1, 0, 0};

    /**
     * Position deltas of the triangle.
     */
    private static final float[] POSITION_DELTAS = {1, 0, 0, 0, 1, 0, 0, 0, 1};

    /**
     * Normal deltas of the triangle.
     */
    private static final float[] NORMAL_DELTAS = {1, 0, 0, 0, 0, 1, -0.5f, 0.5f, 0.25f};

    /**
     * Checks that the morphed positions and normals of the transformed chunk are those of the transformed morphed
     * shape, and that the skin, joints, weights and palette are kept.
     *
     * @throws Exception if something fails.
     */
    @Test
    void apply_whenRotationScaleAndReflection_transformsDeltasAndKeepsSkin() throws Exception {
        final var chunk = triangle(NORMALS.clone(), MATRIX);
        final var skin = chunk.getSkin();
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var palette = chunk.getJointPalette();
        chunk.setMorphTargets(List.of(new MorphTarget(NAME, DEFAULT_WEIGHT, POSITION_DELTAS.clone(),
                NORMAL_DELTAS.clone())));

        DeformedChunkTransformer.apply(chunk, MATRIX);

        assertSame(skin, chunk.getSkin());
        assertSame(joints, chunk.getJointIndicesData());
        assertSame(weights, chunk.getJointWeightsData());
        assertSame(palette, chunk.getJointPalette());
        assertNull(chunk.getTransform());
        final var target = chunk.getMorphTargets().getFirst();
        assertEquals(NAME, target.getName());
        assertEquals(DEFAULT_WEIGHT, target.getDefaultWeight());
        for (var i = 0; i < POSITIONS.length; i += XYZ) {
            final var position = chunk.getVerticesCoordinatesData();
            final var expectedPosition = point(morph(POSITIONS, POSITION_DELTAS, i), 1.0f);
            final var expectedNormal = normalMatrix(morph(NORMALS, NORMAL_DELTAS, i));
            final var normal = new float[XYZ];
            for (var k = 0; k < XYZ; k++) {
                assertEquals(expectedPosition[k], position[i + k] + WEIGHT * target.getPositionDeltas()[i + k],
                        ERROR);
                normal[k] = chunk.getNormalsData()[i + k] + WEIGHT * target.getNormalDeltas()[i + k];
            }
            assertArrayEquals(normalize(expectedNormal), normalize(normal), ERROR);
        }
    }

    /**
     * Checks that targets without normal deltas only have their position deltas transformed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void apply_whenTargetWithoutNormals_transformsOnlyPositionDeltas() throws Exception {
        final var chunk = triangle(NORMALS.clone(), MATRIX);
        chunk.setMorphTargets(List.of(new MorphTarget(NAME, DEFAULT_WEIGHT, POSITION_DELTAS.clone(), null),
                new MorphTarget(null, 0.0, null, null)));

        DeformedChunkTransformer.apply(chunk, MATRIX);

        assertArrayEquals(new float[]{0, -2, 0, -3, 0, 0, 0, 0, 4},
                chunk.getMorphTargets().getFirst().getPositionDeltas(), ERROR);
        assertNull(chunk.getMorphTargets().getFirst().getNormalDeltas());
        assertNull(chunk.getMorphTargets().get(1).getPositionDeltas());
    }

    /**
     * Checks that a degenerate transform removes the normal deltas together with the normals.
     *
     * @throws Exception if something fails.
     */
    @Test
    void apply_whenDegenerate_removesNormalDeltas() throws Exception {
        final var chunk = triangle(NORMALS.clone(), DEGENERATE_MATRIX);
        chunk.setMorphTargets(List.of(new MorphTarget(NAME, DEFAULT_WEIGHT, POSITION_DELTAS.clone(),
                NORMAL_DELTAS.clone())));

        DeformedChunkTransformer.apply(chunk, DEGENERATE_MATRIX);

        assertNull(chunk.getNormalsData());
        assertNull(chunk.getMorphTargets().getFirst().getNormalDeltas());
        assertArrayEquals(new float[]{1, 0, 0, 0, 1, 0, 0, 0, 0},
                chunk.getMorphTargets().getFirst().getPositionDeltas(), ERROR);
    }

    /**
     * Checks that normal deltas of a chunk without normals are removed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void apply_whenNoNormals_removesNormalDeltas() throws Exception {
        final var chunk = triangle(null, MATRIX);
        chunk.setMorphTargets(List.of(new MorphTarget(NAME, DEFAULT_WEIGHT, null, NORMAL_DELTAS.clone())));

        DeformedChunkTransformer.apply(chunk, MATRIX);

        assertNull(chunk.getMorphTargets().getFirst().getNormalDeltas());
    }

    /**
     * Checks that the delta of a vertex whose normal is zero becomes zero.
     *
     * @throws Exception if something fails.
     */
    @Test
    void apply_whenZeroNormal_setsZeroDelta() throws Exception {
        final var chunk = triangle(new float[NORMALS.length], MATRIX);
        chunk.setMorphTargets(List.of(new MorphTarget(NAME, DEFAULT_WEIGHT, null, NORMAL_DELTAS.clone())));

        DeformedChunkTransformer.apply(chunk, MATRIX);

        assertArrayEquals(new float[NORMAL_DELTAS.length],
                chunk.getMorphTargets().getFirst().getNormalDeltas(), 0.0f);
    }

    /**
     * Creates a skinned triangle with a transform.
     *
     * @param normals normals, or null.
     * @param matrix  matrix of the transform.
     * @return chunk.
     * @throws GeometryDataException if the matrix is not a transformation.
     */
    private static DataChunk triangle(final float[] normals, final double[] matrix) throws GeometryDataException {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setVerticesCoordinatesData(POSITIONS.clone());
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setNormalsData(normals);
        chunk.setSkin(new SceneSkin(NAME, new int[]{0}, null, SceneSkin.NO_SKELETON_ROOT));
        chunk.setInfluencesPerVertex(INFLUENCES);
        chunk.setJointIndicesData(new short[XYZ]);
        chunk.setJointWeightsData(new float[]{1, 1, 1});
        chunk.setJointPalette(new int[]{0});
        chunk.setTransform(GLTFScene.transformOf(matrix));
        return chunk;
    }

    /**
     * Gets a vector of the shape morphed with {@link #WEIGHT}.
     *
     * @param base   base values.
     * @param deltas deltas.
     * @param offset position of the vector.
     * @return morphed vector.
     */
    private static float[] morph(final float[] base, final float[] deltas, final int offset) {
        final var result = new float[XYZ];
        for (var k = 0; k < XYZ; k++) {
            result[k] = base[offset + k] + WEIGHT * deltas[offset + k];
        }
        return result;
    }

    /**
     * Applies {@link #MATRIX} to a point or vector.
     *
     * @param value value.
     * @param w     1 for a point, 0 for a vector.
     * @return transformed value.
     */
    private static float[] point(final float[] value, final float w) {
        return new float[]{-3 * value[1] + 5 * w, -2 * value[0] + 6 * w, 4 * value[2] + 7 * w};
    }

    /**
     * Applies the inverse transpose of the linear part of {@link #MATRIX}.
     *
     * @param value vector.
     * @return transformed vector.
     */
    private static float[] normalMatrix(final float[] value) {
        return new float[]{-value[1] / 3, -value[0] / 2, value[2] / 4};
    }

    /**
     * Normalizes a vector.
     *
     * @param value vector.
     * @return unit vector.
     */
    private static float[] normalize(final float[] value) {
        final var length = (float) Math.sqrt(value[0] * value[0] + value[1] * value[1] + value[2] * value[2]);
        return new float[]{value[0] / length, value[1] / length, value[2] / length};
    }
}
