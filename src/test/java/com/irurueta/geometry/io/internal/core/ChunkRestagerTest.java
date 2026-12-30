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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.VertexAttribute;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link ChunkRestager}.
 */
class ChunkRestagerTest {

    /**
     * Number of vertices of the chunks.
     */
    private static final int VERTICES = 6;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Number of color components.
     */
    private static final int COLORS = 4;

    /**
     * Number of influences per vertex.
     */
    private static final int INFLUENCES = 2;

    /**
     * Index of the node.
     */
    private static final int NODE = 3;

    /**
     * Index of the skin.
     */
    private static final int SKIN = 1;

    /**
     * First joint, which does not fit in a signed short.
     */
    private static final int FIRST_JOINT = 40_000;

    /**
     * Largest color value.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Name of the chunk.
     */
    private static final String NAME = "chunk";

    /**
     * Indices whose vertices are in the order of their first use.
     */
    private static final int[] INDICES = {0, 1, 2, 2, 1, 3, 3, 4, 5};

    /**
     * Staging used by the tests.
     */
    private final ChunkStaging staging = new ChunkStaging();

    /**
     * Deletes the temporary file.
     */
    @AfterEach
    void tearDown() {
        staging.close();
    }

    /**
     * Checks that splitting a restaged chunk with every array returns the same data.
     *
     * @param indexed true if the chunk has indices.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void restage_whenChunkHasEveryArray_canBeSplitBackToTheSameData(final boolean indexed) throws Exception {
        final var chunk = chunk(indexed);

        final var restaged = ChunkRestager.restage(chunk, NODE, SKIN, staging);
        final var pieces = split(restaged, VERTICES, 0);

        assertEquals(NODE, restaged.animation().node());
        assertEquals(SKIN, restaged.animation().skin());
        assertNull(restaged.animation().palette());
        assertEquals(1, pieces.size());
        final var piece = pieces.getFirst();
        assertSame(chunk.getMaterial(), piece.getMaterial());
        assertSame(chunk.getTransform(), piece.getTransform());
        assertEquals(NAME, piece.getName());
        assertEquals(PrimitiveType.TRIANGLES, piece.getPrimitiveType());
        assertArrayEquals(chunk.getVerticesCoordinatesData(), piece.getVerticesCoordinatesData());
        assertArrayEquals(chunk.getIndicesData(), piece.getIndicesData());
        assertArrayEquals(chunk.getColorData(), piece.getColorData());
        assertEquals(COLORS, piece.getColorComponents());
        assertArrayEquals(chunk.getTextureCoordinatesData(), piece.getTextureCoordinatesData());
        assertArrayEquals(chunk.getSecondTextureCoordinatesData(), piece.getSecondTextureCoordinatesData());
        assertArrayEquals(chunk.getNormalsData(), piece.getNormalsData());
        assertArrayEquals(chunk.getFloatColorData(), piece.getFloatColorData());
        assertArrayEquals(chunk.getVertexAttributes().getFirst().getValues(),
                piece.getVertexAttributes().getFirst().getValues());
        assertEquals(INFLUENCES, piece.getInfluencesPerVertex());
        assertArrayEquals(chunk.getJointIndicesData(), piece.getJointIndicesData());
        assertArrayEquals(chunk.getJointWeightsData(), piece.getJointWeightsData());
        final var target = piece.getMorphTargets().getFirst();
        assertEquals(NAME, target.getName());
        assertArrayEquals(chunk.getMorphTargets().getFirst().getPositionDeltas(), target.getPositionDeltas());
        assertNull(target.getNormalDeltas());
    }

    /**
     * Checks that a restaged chunk that uses too many joints is divided into pieces within the limit.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void restage_whenChunkUsesTooManyJoints_canBeDividedWithinLimit() throws Exception {
        final var chunk = chunk(true);
        final var maxJoints = XYZ * INFLUENCES;

        final var pieces = split(ChunkRestager.restage(chunk, NODE, SKIN, staging), VERTICES, maxJoints);

        assertTrue(pieces.size() > 1);
        for (final var piece : pieces) {
            assertTrue(piece.getJointPalette().length <= maxJoints);
        }
    }

    /**
     * Checks that the palette of a chunk is kept, and that the staging can be written again.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void restage_whenChunkHasPalette_keepsIt() throws Exception {
        final var chunk = chunk(true);
        ChunkRestager.restage(chunk, NODE, SKIN, staging);
        final var palette = new int[]{FIRST_JOINT};
        chunk.setJointPalette(palette);

        final var restaged = ChunkRestager.restage(chunk, NODE, SKIN, staging);

        assertSame(palette, restaged.animation().palette());
        assertEquals(0, restaged.chunk().positions().offset());
    }

    /**
     * Checks that a chunk with positions only has no other arrays.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void restage_whenChunkOnlyHasPositions_describesNoOtherArrays() throws IOException {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(values(XYZ));

        final var restaged = ChunkRestager.restage(chunk, NODE, SKIN, staging);

        final var stored = restaged.chunk();
        assertEquals(VERTICES, stored.vertexCount());
        assertEquals(0, stored.indexCount());
        assertEquals(PrimitiveType.POINTS, stored.primitiveType());
        assertNull(stored.indices());
        assertNull(stored.colors());
        assertNull(stored.normals());
        assertNull(restaged.animation().joints());
        assertNull(restaged.animation().weights());
        assertTrue(restaged.animation().morphTargets().isEmpty());
    }

    /**
     * Checks that a chunk without positions has no vertices, and that weights without joints are ignored.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void restage_whenChunkHasNoPositions_describesNoVertices() throws IOException {
        final var chunk = new DataChunk();
        chunk.setJointIndicesData(new short[0]);

        final var restaged = ChunkRestager.restage(chunk, NODE, SKIN, staging);

        assertEquals(0, restaged.chunk().vertexCount());
        assertNull(restaged.chunk().positions());
        assertNull(restaged.animation().joints());
    }

    /**
     * Splits a restaged chunk.
     *
     * @param restaged    restaged chunk.
     * @param maxVertices maximum number of vertices.
     * @param maxJoints   maximum number of joints, or 0 for no limit.
     * @return every piece.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is not valid.
     */
    private List<DataChunk> split(final ChunkRestager.Restaged restaged, final int maxVertices, final int maxJoints)
            throws IOException, GeometryDataException {
        final var splitter = new ChunkSplitter(staging.openFileAccess(), restaged.chunk(), maxVertices);
        final var animation = restaged.animation();
        splitter.setInfluences(animation.joints(), animation.weights());
        splitter.setStoredPalette(animation.palette());
        splitter.setMorphTargets(animation.morphTargets());
        if (maxJoints > 0) {
            splitter.setMaxJoints(maxJoints);
        }
        final var result = new ArrayList<DataChunk>();
        while (splitter.hasNext()) {
            result.add(splitter.next());
        }
        return result;
    }

    /**
     * Creates a chunk with every array.
     *
     * @param indexed true if the chunk has indices.
     * @return the chunk.
     */
    private static DataChunk chunk(final boolean indexed) {
        final var chunk = new DataChunk();
        chunk.setMaterial(new Material());
        chunk.setTransform(new ProjectiveTransformation3D());
        chunk.setName(NAME);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setVerticesCoordinatesData(values(XYZ));
        if (indexed) {
            chunk.setIndicesData(INDICES.clone());
        }
        final var colors = new short[VERTICES * COLORS];
        for (var i = 0; i < colors.length; i++) {
            colors[i] = (short) (MAX_COLOR - i);
        }
        chunk.setColorData(colors);
        chunk.setColorComponents(COLORS);
        chunk.setTextureCoordinatesData(values(UV));
        chunk.setSecondTextureCoordinatesData(values(UV));
        chunk.setNormalsData(values(XYZ));
        chunk.setFloatColorData(values(COLORS));
        chunk.addVertexAttribute(new VertexAttribute(NAME, 1, values(1)));
        final var joints = new short[VERTICES * INFLUENCES];
        for (var i = 0; i < joints.length; i++) {
            joints[i] = (short) (FIRST_JOINT + i);
        }
        chunk.setInfluencesPerVertex(INFLUENCES);
        chunk.setJointIndicesData(joints);
        final var weights = values(INFLUENCES);
        for (var i = 0; i < weights.length; i++) {
            weights[i] += 1.0f;
        }
        chunk.setJointWeightsData(weights);
        chunk.setMorphTargets(List.of(new MorphTarget(NAME, 1.0, values(XYZ), null)));
        return chunk;
    }

    /**
     * Creates consecutive values for every vertex.
     *
     * @param components values of each vertex.
     * @return the values.
     */
    private static float[] values(final int components) {
        final var result = new float[VERTICES * components];
        for (var i = 0; i < result.length; i++) {
            result[i] = i;
        }
        return result;
    }
}
