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
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.VertexAttribute;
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
