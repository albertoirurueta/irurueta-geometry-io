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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Unit tests for {@link VertexAttribute}.
 */
class VertexAttributeTest {

    /**
     * Attribute name.
     */
    private static final String NAME = "confidence";

    /**
     * Number of components per vertex.
     */
    private static final int COMPONENTS = 3;

    /**
     * Number of vertices.
     */
    private static final int VERTICES = 4;

    /**
     * Verifies that the constructor keeps the values by reference.
     */
    @Test
    void constructor_whenValidArguments_keepsDataByReference() {
        final var values = new float[COMPONENTS * VERTICES];
        final var attribute = new VertexAttribute(NAME, COMPONENTS, values);

        assertEquals(NAME, attribute.getName());
        assertEquals(COMPONENTS, attribute.getComponents());
        assertSame(values, attribute.getValues());
        assertEquals(VERTICES, attribute.getVertexCount());
    }

    /**
     * Verifies that empty values are valid and have no vertices.
     */
    @Test
    void getVertexCount_whenNoValues_returnsZero() {
        assertEquals(0, new VertexAttribute(NAME, COMPONENTS, new float[0]).getVertexCount());
    }

    /**
     * Verifies that a null name is rejected.
     */
    @Test
    void constructor_whenNullName_throwsIllegalArgumentException() {
        final var values = new float[COMPONENTS];
        assertThrows(IllegalArgumentException.class, () -> new VertexAttribute(null, COMPONENTS, values));
    }

    /**
     * Verifies that an empty name is rejected.
     */
    @Test
    void constructor_whenEmptyName_throwsIllegalArgumentException() {
        final var values = new float[COMPONENTS];
        assertThrows(IllegalArgumentException.class, () -> new VertexAttribute("", COMPONENTS, values));
    }

    /**
     * Verifies that less than one component is rejected.
     */
    @Test
    void constructor_whenComponentsLessThanOne_throwsIllegalArgumentException() {
        final var values = new float[COMPONENTS];
        assertThrows(IllegalArgumentException.class, () -> new VertexAttribute(NAME, 0, values));
    }

    /**
     * Verifies that null values are rejected.
     */
    @Test
    void constructor_whenNullValues_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new VertexAttribute(NAME, COMPONENTS, null));
    }

    /**
     * Verifies that a length that is not a multiple of components is rejected.
     */
    @Test
    void constructor_whenLengthNotMultipleOfComponents_throwsIllegalArgumentException() {
        final var values = new float[COMPONENTS + 1];
        assertThrows(IllegalArgumentException.class, () -> new VertexAttribute(NAME, COMPONENTS, values));
    }
}
