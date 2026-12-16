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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link DataChunk}.
 */
class DataChunkTest {

    /**
     * Length of arrays used as data.
     */
    private static final int DATA_LENGTH = 1024;

    /**
     * Number of color components (RGBA).
     */
    private static final int COLOR_COMPONENTS = 4;

    /**
     * Invalid number of color components.
     */
    private static final int INVALID_COLOR_COMPONENTS = 0;

    /**
     * Value used to test the minimum X coordinate.
     */
    private static final float MIN_X = 54213.23f;

    /**
     * Value used to test the minimum Y coordinate.
     */
    private static final float MIN_Y = 533.423f;

    /**
     * Value used to test the minimum Z coordinate.
     */
    private static final float MIN_Z = 21542314.2523f;

    /**
     * Value used to test the maximum X coordinate.
     */
    private static final float MAX_X = 3255.52f;

    /**
     * Value used to test the maximum Y coordinate.
     */
    private static final float MAX_Y = 43215324.32231f;

    /**
     * Value used to test the maximum Z coordinate.
     */
    private static final float MAX_Z = 4514235.3245f;

    /**
     * Tolerance used when comparing floating point values.
     */
    private static final double ABSOLUTE_ERROR = 0.0;

    /**
     * Verifies that a new chunk has no data and default bounds.
     */
    @Test
    void constructor_whenDefault_hasNoDataAndDefaultBounds() {
        final var chunk = new DataChunk();

        assertNull(chunk.getVerticesCoordinatesData());
        assertFalse(chunk.isVerticesCoordinatesDataAvailable());
        assertNull(chunk.getColorData());
        assertFalse(chunk.isColorDataAvailable());
        assertNull(chunk.getIndicesData());
        assertFalse(chunk.isIndicesDataAvailable());
        assertNull(chunk.getTextureCoordinatesData());
        assertFalse(chunk.isTextureCoordinatesDataAvailable());
        assertNull(chunk.getNormalsData());
        assertFalse(chunk.isNormalsDataAvailable());
        assertNull(chunk.getMaterial());
        assertFalse(chunk.isMaterialAvailable());

        assertEquals(DataChunk.DEFAULT_COLOR_COMPONENTS, chunk.getColorComponents());

        assertEquals(Float.MAX_VALUE, chunk.getMinX(), ABSOLUTE_ERROR);
        assertEquals(Float.MAX_VALUE, chunk.getMinY(), ABSOLUTE_ERROR);
        assertEquals(Float.MAX_VALUE, chunk.getMinZ(), ABSOLUTE_ERROR);

        assertEquals(-Float.MAX_VALUE, chunk.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, chunk.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(-Float.MAX_VALUE, chunk.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that vertices coordinates data is stored and becomes available.
     */
    @Test
    void setVerticesCoordinatesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setVerticesCoordinatesData(data);

        assertSame(data, chunk.getVerticesCoordinatesData());
        assertTrue(chunk.isVerticesCoordinatesDataAvailable());
    }

    /**
     * Verifies that color data is stored and becomes available.
     */
    @Test
    void setColorData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new short[DATA_LENGTH];

        chunk.setColorData(data);

        assertSame(data, chunk.getColorData());
        assertTrue(chunk.isColorDataAvailable());
    }

    /**
     * Verifies that indices data is stored and becomes available.
     */
    @Test
    void setIndicesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new int[DATA_LENGTH];

        chunk.setIndicesData(data);

        assertSame(data, chunk.getIndicesData());
        assertTrue(chunk.isIndicesDataAvailable());
    }

    /**
     * Verifies that texture coordinates data is stored and becomes available.
     */
    @Test
    void setTextureCoordinatesData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setTextureCoordinatesData(data);

        assertSame(data, chunk.getTextureCoordinatesData());
        assertTrue(chunk.isTextureCoordinatesDataAvailable());
    }

    /**
     * Verifies that normals data is stored and becomes available.
     */
    @Test
    void setNormalsData_whenData_storesDataAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var data = new float[DATA_LENGTH];

        chunk.setNormalsData(data);

        assertSame(data, chunk.getNormalsData());
        assertTrue(chunk.isNormalsDataAvailable());
    }

    /**
     * Verifies that a valid number of color components is stored.
     */
    @Test
    void setColorComponents_whenValidValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setColorComponents(COLOR_COMPONENTS);

        assertEquals(COLOR_COMPONENTS, chunk.getColorComponents());
    }

    /**
     * Verifies that an invalid number of color components is rejected.
     */
    @Test
    void setColorComponents_whenZero_throwsIllegalArgumentException() {
        final var chunk = new DataChunk();

        assertThrows(IllegalArgumentException.class, () -> chunk.setColorComponents(INVALID_COLOR_COMPONENTS));
    }

    /**
     * Verifies that the minimum X coordinate is stored.
     */
    @Test
    void setMinX_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMinX(MIN_X);

        assertEquals(MIN_X, chunk.getMinX(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the minimum Y coordinate is stored.
     */
    @Test
    void setMinY_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMinY(MIN_Y);

        assertEquals(MIN_Y, chunk.getMinY(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the minimum Z coordinate is stored.
     */
    @Test
    void setMinZ_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMinZ(MIN_Z);

        assertEquals(MIN_Z, chunk.getMinZ(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the maximum X coordinate is stored.
     */
    @Test
    void setMaxX_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMaxX(MAX_X);

        assertEquals(MAX_X, chunk.getMaxX(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the maximum Y coordinate is stored.
     */
    @Test
    void setMaxY_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMaxY(MAX_Y);

        assertEquals(MAX_Y, chunk.getMaxY(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that the maximum Z coordinate is stored.
     */
    @Test
    void setMaxZ_whenValue_storesValue() {
        final var chunk = new DataChunk();

        chunk.setMaxZ(MAX_Z);

        assertEquals(MAX_Z, chunk.getMaxZ(), ABSOLUTE_ERROR);
    }

    /**
     * Verifies that a material is stored and becomes available.
     */
    @Test
    void setMaterial_whenMaterial_storesMaterialAndMakesItAvailable() {
        final var chunk = new DataChunk();
        final var material = new Material();

        chunk.setMaterial(material);

        assertSame(material, chunk.getMaterial());
        assertTrue(chunk.isMaterialAvailable());
    }
}
