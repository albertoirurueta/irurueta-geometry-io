/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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
import com.irurueta.geometry.io.VertexAttribute;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link ChunkChecks}.
 */
class ChunkChecksTest {

    /**
     * Number of vertices of the test chunks.
     */
    private static final int VERTICES = 3;

    /**
     * Color components of the test chunks.
     */
    private static final int COLOR_COMPONENTS = 4;

    /**
     * Length of a coordinates array that is not a multiple of 3.
     */
    private static final int INVALID_COORDINATES_LENGTH = 4;

    /**
     * Length of a normals array that holds a single normal.
     */
    private static final int ONE_NORMAL_LENGTH = 3;

    /**
     * Name of the test attribute.
     */
    private static final String ATTRIBUTE_NAME = "intensity";

    /**
     * Number of influences per vertex other than the default one.
     */
    private static final int TWO_INFLUENCES = 2;

    /**
     * Number of joints of the skin of the test chunks.
     */
    private static final int JOINT_COUNT = 2;

    /**
     * Joint index that does not fit in a signed short.
     */
    private static final int LARGE_JOINT = 40000;

    /**
     * Number of joints of a skin that has a joint with a large index.
     */
    private static final int LARGE_JOINT_COUNT = LARGE_JOINT + 1;

    /**
     * Negative value of a joint palette.
     */
    private static final int NEGATIVE_JOINT = -1;

    /**
     * Message of the error thrown when only one of the joint indices and weights is present.
     */
    private static final String MISSING_INFLUENCES_MESSAGE =
            "Joint indices and joint weights must be both present or both absent";

    /**
     * Name of a morph target.
     */
    private static final String TARGET_NAME = "smile";

    /**
     * Verifies that a chunk without data has no vertices.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenEmptyChunk_returnsZero() throws GeometryDataException {
        assertEquals(0, ChunkChecks.check(new DataChunk()));
    }

    /**
     * Verifies that a chunk with every array consistent returns its number of vertices.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenEveryArrayMatches_returnsVertexCount() throws GeometryDataException {
        final var chunk = fullChunk();

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies the check of the length of the coordinates.
     */
    @Test
    void check_whenCoordinatesNotMultipleOfThree_throwsGeometryDataException() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[INVALID_COORDINATES_LENGTH]);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the coordinates is not a multiple of 3", ex.getMessage());
    }

    /**
     * Verifies the check of the normals.
     */
    @Test
    void check_whenNormalsDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setNormalsData(new float[ONE_NORMAL_LENGTH]);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the normals is not 3 times the number of vertices", ex.getMessage());
    }

    /**
     * Verifies the check of the texture coordinates.
     */
    @Test
    void check_whenTextureCoordinatesDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setTextureCoordinatesData(new float[2]);

        assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
    }

    /**
     * Verifies the check of the second texture coordinates.
     */
    @Test
    void check_whenSecondTextureCoordinatesDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setSecondTextureCoordinatesData(new float[2]);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the second texture coordinates is not 2 times the number of vertices",
                ex.getMessage());
    }

    /**
     * Verifies the check of the colors.
     */
    @Test
    void check_whenColorsDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setColorData(new short[VERTICES]);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the colors is not 4 times the number of vertices", ex.getMessage());
    }

    /**
     * Verifies the check of the float colors.
     */
    @Test
    void check_whenFloatColorsDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setFloatColorData(new float[VERTICES]);

        assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
    }

    /**
     * Verifies the check of the extra attributes.
     */
    @Test
    void check_whenAttributeDoesNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.addVertexAttribute(new VertexAttribute(ATTRIBUTE_NAME, 1, new float[VERTICES + 1]));

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the vertex attribute " + ATTRIBUTE_NAME
                + " is not 1 times the number of vertices", ex.getMessage());
    }

    /**
     * Verifies that indices must be a multiple of the vertices of the primitive.
     */
    @Test
    void check_whenIndicesNotMultipleOfPrimitive_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setIndicesData(new int[]{0, 1});

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The number of indices is not a multiple of 3", ex.getMessage());
    }

    /**
     * Verifies that an index must be lower than the number of vertices.
     */
    @Test
    void check_whenIndexOutOfRange_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setIndicesData(new int[]{0, 1, VERTICES});

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Index 3 is not lower than the number of vertices 3", ex.getMessage());
    }

    /**
     * Verifies that a negative index is rejected.
     */
    @Test
    void check_whenIndexNegative_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setIndicesData(new int[]{0, 1, -1});

        assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
    }

    /**
     * Verifies that without indices the number of vertices must be a multiple of the primitive vertices.
     */
    @Test
    void check_whenNoIndicesAndVerticesNotMultipleOfPrimitive_throwsGeometryDataException() {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[VERTICES * 3]);
        chunk.setPrimitiveType(PrimitiveType.LINES);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The number of vertices is not a multiple of 2", ex.getMessage());
    }

    /**
     * Verifies that a chunk without indices and without primitive type is a set of points.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenNoIndicesAndNoPrimitiveType_treatsChunkAsPoints() throws GeometryDataException {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[VERTICES * 3]);

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies that joints and weights of a skin are accepted.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenInfluencesMatch_returnsVertexCount() throws GeometryDataException {
        final var chunk = skinnedChunk(JOINT_COUNT);

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies that a number of influences other than the default one is used.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenTwoInfluencesMatch_returnsVertexCount() throws GeometryDataException {
        final var chunk = fullChunk();
        chunk.setInfluencesPerVertex(TWO_INFLUENCES);
        chunk.setJointIndicesData(new short[VERTICES * TWO_INFLUENCES]);
        chunk.setJointWeightsData(new float[VERTICES * TWO_INFLUENCES]);

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies the check of the length of the joint indices.
     */
    @Test
    void check_whenJointIndicesDoNotMatch_throwsGeometryDataException() {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.setJointIndicesData(new short[VERTICES]);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the joint indices is not 4 times the number of vertices", ex.getMessage());
    }

    /**
     * Verifies the check of the length of the joint weights.
     */
    @Test
    void check_whenJointWeightsDoNotMatch_throwsGeometryDataException() {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.setJointWeightsData(new float[VERTICES]);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the joint weights is not 4 times the number of vertices", ex.getMessage());
    }

    /**
     * Verifies that joint weights need joint indices.
     */
    @Test
    void check_whenJointIndicesMissing_throwsGeometryDataException() {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.setJointIndicesData(null);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals(MISSING_INFLUENCES_MESSAGE, ex.getMessage());
    }

    /**
     * Verifies that joint indices need joint weights.
     */
    @Test
    void check_whenJointWeightsMissing_throwsGeometryDataException() {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.setJointWeightsData(null);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals(MISSING_INFLUENCES_MESSAGE, ex.getMessage());
    }

    /**
     * Verifies that a joint must be lower than the number of joints of the skin.
     */
    @Test
    void check_whenJointOutOfRange_throwsGeometryDataException() {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.getJointIndicesData()[VERTICES] = JOINT_COUNT;

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 2 is not lower than the number of joints 2", ex.getMessage());
    }

    /**
     * Verifies that a joint over the range of signed shorts is read as unsigned.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenJointOverSignedShortRange_returnsVertexCount() throws GeometryDataException {
        final var chunk = skinnedChunk(LARGE_JOINT_COUNT);
        chunk.getJointIndicesData()[0] = (short) LARGE_JOINT;

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies that a joint over the range of signed shorts is rejected when the skin is smaller.
     */
    @Test
    void check_whenJointOverSignedShortRangeOutOfRange_throwsGeometryDataException() {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.getJointIndicesData()[0] = (short) LARGE_JOINT;

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 40000 is not lower than the number of joints 2", ex.getMessage());
    }

    /**
     * Verifies that joints are not limited without a skin.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenInfluencesWithoutSkin_returnsVertexCount() throws GeometryDataException {
        final var chunk = skinnedChunk(JOINT_COUNT);
        chunk.setSkin(null);
        chunk.getJointIndicesData()[0] = (short) LARGE_JOINT;

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies that joints of a palette with joints of the skin are accepted.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenJointsInPalette_returnsVertexCount() throws GeometryDataException {
        final var chunk = paletteChunk(LARGE_JOINT_COUNT, LARGE_JOINT, 0);
        chunk.getJointIndicesData()[0] = 1;

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies that a joint must be lower than the length of the palette, not the joints of the skin.
     */
    @Test
    void check_whenJointOutOfPalette_throwsGeometryDataException() {
        final var chunk = paletteChunk(LARGE_JOINT_COUNT, 0, 1);
        chunk.getJointIndicesData()[VERTICES] = TWO_INFLUENCES;

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 2 is not lower than the length of the joint palette 2", ex.getMessage());
    }

    /**
     * Verifies that a joint over the range of signed shorts is read as unsigned with a palette.
     */
    @Test
    void check_whenJointOverSignedShortRangeOutOfPalette_throwsGeometryDataException() {
        final var chunk = paletteChunk(JOINT_COUNT, 0, 1);
        chunk.getJointIndicesData()[0] = (short) LARGE_JOINT;

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 40000 is not lower than the length of the joint palette 2", ex.getMessage());
    }

    /**
     * Verifies that every value of the palette must be a joint of the skin.
     */
    @Test
    void check_whenPaletteValueOutOfSkin_throwsGeometryDataException() {
        final var chunk = paletteChunk(JOINT_COUNT, 0, JOINT_COUNT);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 2 of the joint palette is not a joint of the skin, which has 2 joints", ex.getMessage());
    }

    /**
     * Verifies that the values of the palette must not be negative.
     */
    @Test
    void check_whenPaletteValueNegative_throwsGeometryDataException() {
        final var chunk = paletteChunk(JOINT_COUNT, 0, NEGATIVE_JOINT);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint -1 of the joint palette is not a joint of the skin, which has 2 joints", ex.getMessage());
    }

    /**
     * Verifies that the values of the palette are checked without joint indices and weights.
     */
    @Test
    void check_whenPaletteValueOutOfSkinWithoutInfluences_throwsGeometryDataException() {
        final var chunk = paletteChunk(JOINT_COUNT, JOINT_COUNT);
        chunk.setJointIndicesData(null);
        chunk.setJointWeightsData(null);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 2 of the joint palette is not a joint of the skin, which has 2 joints", ex.getMessage());
    }

    /**
     * Verifies that the values of the palette are not limited without a skin.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenPaletteWithoutSkin_returnsVertexCount() throws GeometryDataException {
        final var chunk = paletteChunk(JOINT_COUNT, LARGE_JOINT, NEGATIVE_JOINT);
        chunk.setSkin(null);
        chunk.getJointIndicesData()[0] = 1;

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies that joints are limited by the palette without a skin.
     */
    @Test
    void check_whenJointOutOfPaletteWithoutSkin_throwsGeometryDataException() {
        final var chunk = paletteChunk(JOINT_COUNT, 0);
        chunk.setSkin(null);
        chunk.getJointIndicesData()[0] = 1;

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 1 is not lower than the length of the joint palette 1", ex.getMessage());
    }

    /**
     * Verifies that no joint index is valid with an empty palette.
     */
    @Test
    void check_whenEmptyPalette_throwsGeometryDataException() {
        final var chunk = paletteChunk(JOINT_COUNT);

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("Joint 0 is not lower than the length of the joint palette 0", ex.getMessage());
    }

    /**
     * Verifies that morph targets with deltas of every vertex, or without deltas, are accepted.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void check_whenMorphTargetsMatch_returnsVertexCount() throws GeometryDataException {
        final var chunk = fullChunk();
        chunk.setMorphTargets(List.of(
                new MorphTarget(TARGET_NAME, 0.0, new float[VERTICES * 3], new float[VERTICES * 3]),
                new MorphTarget(null, 0.0, null, null)));

        assertEquals(VERTICES, ChunkChecks.check(chunk));
    }

    /**
     * Verifies the check of the length of the position deltas, naming the target.
     */
    @Test
    void check_whenPositionDeltasDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setMorphTargets(List.of(new MorphTarget(TARGET_NAME, 0.0, new float[ONE_NORMAL_LENGTH], null)));

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the position deltas of morph target 0 (" + TARGET_NAME
                + ") is not 3 times the number of vertices", ex.getMessage());
    }

    /**
     * Verifies the check of the length of the normal deltas of a target without name.
     */
    @Test
    void check_whenNormalDeltasDoNotMatch_throwsGeometryDataException() {
        final var chunk = fullChunk();
        chunk.setMorphTargets(List.of(new MorphTarget(null, 0.0, null, null),
                new MorphTarget(null, 0.0, null, new float[ONE_NORMAL_LENGTH])));

        final var ex = assertThrows(GeometryDataException.class, () -> ChunkChecks.check(chunk));
        assertEquals("The length of the normal deltas of morph target 1 is not 3 times the number of vertices",
                ex.getMessage());
    }

    /**
     * Creates a consistent triangle with a skin, joint indices and weights.
     *
     * @param jointCount number of joints of the skin.
     * @return a new chunk.
     */
    private static DataChunk skinnedChunk(final int jointCount) {
        final var chunk = fullChunk();
        chunk.setSkin(new SceneSkin(null, new int[jointCount], null, SceneSkin.NO_SKELETON_ROOT));
        chunk.setJointIndicesData(new short[VERTICES * DataChunk.DEFAULT_INFLUENCES_PER_VERTEX]);
        chunk.setJointWeightsData(new float[VERTICES * DataChunk.DEFAULT_INFLUENCES_PER_VERTEX]);
        return chunk;
    }

    /**
     * Creates a consistent triangle with a skin, joint indices, weights and a joint palette.
     *
     * @param jointCount number of joints of the skin.
     * @param palette    values of the joint palette.
     * @return a new chunk.
     */
    private static DataChunk paletteChunk(final int jointCount, final int... palette) {
        final var chunk = skinnedChunk(jointCount);
        chunk.setJointPalette(palette);
        return chunk;
    }

    /**
     * Creates a consistent triangle with every array.
     *
     * @return a new chunk.
     */
    private static DataChunk fullChunk() {
        final var chunk = new DataChunk();
        chunk.setColorComponents(COLOR_COMPONENTS);
        chunk.setVerticesCoordinatesData(new float[VERTICES * 3]);
        chunk.setNormalsData(new float[VERTICES * 3]);
        chunk.setTextureCoordinatesData(new float[VERTICES * 2]);
        chunk.setSecondTextureCoordinatesData(new float[VERTICES * 2]);
        chunk.setColorData(new short[VERTICES * COLOR_COMPONENTS]);
        chunk.setFloatColorData(new float[VERTICES * COLOR_COMPONENTS]);
        chunk.setIndicesData(new int[]{0, 1, 2});
        return chunk;
    }
}
