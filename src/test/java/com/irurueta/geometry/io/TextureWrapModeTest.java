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
 * Unit tests for {@link TextureWrapMode}.
 */
class TextureWrapModeTest {

    /**
     * Value below the valid range.
     */
    private static final int BELOW_RANGE = -1;

    /**
     * Value above the valid range.
     */
    private static final int ABOVE_RANGE = 3;

    /**
     * Verifies that each enum constant returns its expected value.
     *
     * @param constant constant under test.
     * @param expected expected value.
     */
    @ParameterizedTest
    @MethodSource("expectedValues")
    void value_whenConstant_returnsExpectedValue(final TextureWrapMode constant, final int expected) {
        assertEquals(expected, constant.value());
    }

    /**
     * Verifies that each value is mapped back to its enum constant.
     *
     * @param constant expected constant.
     * @param value    value to look up.
     */
    @ParameterizedTest
    @MethodSource("expectedValues")
    void forValue_whenValidValue_returnsExpectedConstant(final TextureWrapMode constant, final int value) {
        assertEquals(constant, TextureWrapMode.forValue(value));
    }

    /**
     * Verifies that unknown values are not mapped to any constant.
     */
    @Test
    void forValue_whenUnknownValue_returnsNull() {
        assertNull(TextureWrapMode.forValue(BELOW_RANGE));
        assertNull(TextureWrapMode.forValue(ABOVE_RANGE));
    }

    /**
     * Provides the table of enum constants and their expected values.
     *
     * @return table of constants and expected values.
     */
    private static Stream<Arguments> expectedValues() {
        return Stream.of(new Object[][] {
                {TextureWrapMode.REPEAT, 0},
                {TextureWrapMode.CLAMP_TO_EDGE, 1},
                {TextureWrapMode.MIRRORED_REPEAT, 2}
        }).map(Arguments::of);
    }
}
