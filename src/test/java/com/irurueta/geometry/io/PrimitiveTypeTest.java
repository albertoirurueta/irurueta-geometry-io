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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for {@link PrimitiveType}.
 */
class PrimitiveTypeTest {

    /**
     * Unknown value.
     */
    private static final int UNKNOWN_VALUE = 2;

    /**
     * Value of triangles (OpenGL and glTF).
     */
    private static final int TRIANGLES_VALUE = 4;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Verifies that each constant returns its expected value.
     *
     * @param type     constant under test.
     * @param value    expected value.
     * @param vertices expected vertices per primitive.
     */
    @ParameterizedTest
    @MethodSource("expected")
    void value_whenConstant_returnsExpectedValue(final PrimitiveType type, final int value, final int vertices) {
        assertEquals(value, type.value());
    }

    /**
     * Verifies that each constant returns its expected vertices per primitive.
     *
     * @param type     constant under test.
     * @param value    expected value.
     * @param vertices expected vertices per primitive.
     */
    @ParameterizedTest
    @MethodSource("expected")
    void verticesPerPrimitive_whenConstant_returnsExpectedCount(
            final PrimitiveType type, final int value, final int vertices) {
        assertEquals(vertices, type.verticesPerPrimitive());
    }

    /**
     * Verifies that each value is mapped back to its constant.
     *
     * @param type     expected constant.
     * @param value    value to look up.
     * @param vertices unused.
     */
    @ParameterizedTest
    @MethodSource("expected")
    void forValue_whenKnownValue_returnsConstant(final PrimitiveType type, final int value, final int vertices) {
        assertEquals(type, PrimitiveType.forValue(value));
    }

    /**
     * Verifies that an unknown value returns null.
     */
    @Test
    void forValue_whenUnknownValue_returnsNull() {
        assertNull(PrimitiveType.forValue(UNKNOWN_VALUE));
    }

    /**
     * Provides constants with their values and vertices per primitive.
     *
     * @return table of expected data.
     */
    private static Stream<Arguments> expected() {
        return Stream.of(
                Arguments.of(PrimitiveType.POINTS, 0, 1),
                Arguments.of(PrimitiveType.LINES, 1, 2),
                Arguments.of(PrimitiveType.TRIANGLES, TRIANGLES_VALUE, TRIANGLE_VERTICES));
    }
}
