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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Unit tests for {@link Illumination}.
 */
class IlluminationTest {

    /**
     * Value below the valid range.
     */
    private static final int BELOW_RANGE = -1;

    /**
     * Value above the valid range.
     */
    private static final int ABOVE_RANGE = 11;

    /**
     * Verifies that each enum constant returns its expected value.
     *
     * @param illumination constant under test.
     * @param expected     expected value.
     */
    @ParameterizedTest
    @MethodSource("expectedValues")
    void value_whenConstant_returnsExpectedValue(final Illumination illumination, final int expected) {
        assertEquals(expected, illumination.value());
    }

    /**
     * Verifies that each value is mapped back to its enum constant.
     *
     * @param illumination expected constant.
     * @param value        value to look up.
     */
    @ParameterizedTest
    @MethodSource("expectedValues")
    void forValue_whenValidValue_returnsExpectedConstant(final Illumination illumination, final int value) {
        assertEquals(illumination, Illumination.forValue(value));
    }

    /**
     * Verifies that values out of range are not mapped to any constant.
     */
    @Test
    void forValue_whenValueOutOfRange_returnsNull() {
        assertNull(Illumination.forValue(BELOW_RANGE));
        assertNull(Illumination.forValue(ABOVE_RANGE));
    }

    /**
     * Provides the table of enum constants and their expected values.
     *
     * @return table of constants and expected values.
     */
    private static Stream<Arguments> expectedValues() {
        return Stream.of(new Object[][] {
                {Illumination.COLOR_AND_AMBIENT_OFF, 0},
                {Illumination.COLOR_AND_AMBIENT_ON, 1},
                {Illumination.HIGHLIGHT_ON, 2},
                {Illumination.REFLECTION_ON_AND_RAY_TRACE_ON, 3},
                {Illumination.TRANSPARENCY_GLASS_ON_REFLECTION_RAYTRACE_ON, 4},
                {Illumination.REFLECTION_FRESNEL_ON_AND_RAY_TRACE_ON, 5},
                {Illumination.TRANSPARENCY_REFRACTION_ON_REFLECTION_FRESNEL_OFF_AND_RAY_TRACE_ON, 6},
                {Illumination.TRANSPARENCY_REFRACTION_ON_REFLECTION_FRESNEL_ON_AND_RAY_TRACE_ON, 7},
                {Illumination.REFLECTION_ON_AND_RAY_TRACE_OFF, 8},
                {Illumination.TRANSPARENCY_GLASS_ON_REFLECTION_RAY_TRACE_OFF, 9},
                {Illumination.CAST_SHADOWS_ONTO_INVISIBLE_SURFACES, 10}
        }).map(Arguments::of);
    }
}
