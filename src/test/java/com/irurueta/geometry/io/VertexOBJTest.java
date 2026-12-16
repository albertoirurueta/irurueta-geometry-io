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
package com.irurueta.geometry.io;

import com.irurueta.geometry.Point3D;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link VertexOBJ}.
 */
class VertexOBJTest {

    /**
     * Minimum random index.
     */
    private static final int MIN_INDEX = 0;

    /**
     * Maximum random index.
     */
    private static final int MAX_INDEX = 1000;

    /**
     * Seed for random generators, so that tests are reproducible.
     */
    private static final long SEED = 123456L;

    /**
     * Value of indices when they are not available.
     */
    private static final int UNAVAILABLE = -1;

    /**
     * Verifies that a new vertex has no data.
     */
    @Test
    void constructor_whenDefault_hasNoData() {
        final var vertex = new VertexOBJ();

        assertNull(vertex.getVertex());
        assertFalse(vertex.isVertexAvailable());
        assertEquals(UNAVAILABLE, vertex.getVertexIndex());
        assertFalse(vertex.isVertexIndexAvailable());
        assertEquals(UNAVAILABLE, vertex.getNormalIndex());
        assertFalse(vertex.isNormalIndexAvailable());
        assertEquals(UNAVAILABLE, vertex.getTextureIndex());
        assertFalse(vertex.isTextureIndexAvailable());
    }

    /**
     * Verifies that a vertex point is stored and becomes available.
     */
    @Test
    void setVertex_whenPoint_storesPointAndMakesItAvailable() {
        final var vertex = new VertexOBJ();
        final var point = Point3D.create();

        vertex.setVertex(point);

        assertSame(point, vertex.getVertex());
        assertTrue(vertex.isVertexAvailable());
    }

    /**
     * Verifies that a vertex index is stored and becomes available.
     */
    @Test
    void setVertexIndex_whenValue_storesIndexAndMakesItAvailable() {
        final var vertex = new VertexOBJ();
        final var vertexIndex = randomIndex();

        vertex.setVertexIndex(vertexIndex);

        assertEquals(vertexIndex, vertex.getVertexIndex());
        assertTrue(vertex.isVertexIndexAvailable());
    }

    /**
     * Verifies that a normal index is stored and becomes available.
     */
    @Test
    void setNormalIndex_whenValue_storesIndexAndMakesItAvailable() {
        final var vertex = new VertexOBJ();
        final var normalIndex = randomIndex();

        vertex.setNormalIndex(normalIndex);

        assertEquals(normalIndex, vertex.getNormalIndex());
        assertTrue(vertex.isNormalIndexAvailable());
    }

    /**
     * Verifies that a texture index is stored and becomes available.
     */
    @Test
    void setTextureIndex_whenValue_storesIndexAndMakesItAvailable() {
        final var vertex = new VertexOBJ();
        final var textureIndex = randomIndex();

        vertex.setTextureIndex(textureIndex);

        assertEquals(textureIndex, vertex.getTextureIndex());
        assertTrue(vertex.isTextureIndexAvailable());
    }

    /**
     * Generates a random index.
     *
     * @return random index.
     */
    private static int randomIndex() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        return randomizer.nextInt(MIN_INDEX, MAX_INDEX);
    }
}
