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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link SRGBColors}.
 */
class SRGBColorsTest {

    /**
     * Maximum color component.
     */
    private static final short MAX_COMPONENT = 255;

    /**
     * A component of the linear segment.
     */
    private static final short DARK = 10;

    /**
     * A component of the power segment.
     */
    private static final short GREY = 128;

    /**
     * Linear value of the dark component.
     */
    private static final float DARK_LINEAR = 0.003035f;

    /**
     * Linear value of the grey component.
     */
    private static final float GREY_LINEAR = 0.215861f;

    /**
     * Tolerance.
     */
    private static final float DELTA = 1e-6f;

    /**
     * Checks the ends and both segments of the transfer function.
     */
    @Test
    void toLinear_whenComponentInRange_returnsLinearValue() {
        assertEquals(0.0f, SRGBColors.toLinear((short) 0), 0.0f);
        assertEquals(DARK_LINEAR, SRGBColors.toLinear(DARK), DELTA);
        assertEquals(GREY_LINEAR, SRGBColors.toLinear(GREY), DELTA);
        assertEquals(1.0f, SRGBColors.toLinear(MAX_COMPONENT), DELTA);
    }

    /**
     * Checks that every component is recovered from its linear value.
     */
    @Test
    void toSrgb_whenLinearFromComponent_returnsComponent() {
        for (var i = 0; i <= MAX_COMPONENT; i++) {
            assertEquals(i, SRGBColors.toSrgb(SRGBColors.toLinear((short) i)));
        }
    }

    /**
     * Checks that values out of range are clamped.
     */
    @Test
    void toSrgb_whenOutOfRange_returnsClampedComponent() {
        assertEquals(0, SRGBColors.toSrgb(-1.0f));
        assertEquals(MAX_COMPONENT, SRGBColors.toSrgb(2.0f));
    }
}
