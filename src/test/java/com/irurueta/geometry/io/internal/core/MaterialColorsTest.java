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

import com.irurueta.geometry.io.Material;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Tests for {@link MaterialColors}.
 */
class MaterialColorsTest {

    /**
     * Red value used in PBR tests.
     */
    private static final float RED = 0.1f;

    /**
     * Green value used in PBR tests.
     */
    private static final float GREEN = 0.2f;

    /**
     * Blue value used in PBR tests.
     */
    private static final float BLUE = 0.3f;

    /**
     * Alpha value used in PBR tests.
     */
    private static final float ALPHA = 0.4f;

    /**
     * Verifies that no base color is written when none of its components is available.
     */
    @Test
    void baseColorToWrite_whenNoComponent_returnsNull() {
        assertNull(MaterialColors.baseColorToWrite(new Material()));
    }

    /**
     * Verifies that the available components of the base color are written and the missing ones are 1.
     */
    @Test
    void baseColorToWrite_whenSomeComponents_fillsMissingWithOne() {
        final var redAndAlpha = new Material();
        redAndAlpha.setBaseColorRed(RED);
        redAndAlpha.setBaseColorAlpha(ALPHA);
        final var greenAndBlue = new Material();
        greenAndBlue.setBaseColorGreen(GREEN);
        greenAndBlue.setBaseColorBlue(BLUE);

        assertArrayEquals(new float[]{RED, 1.0f, 1.0f, ALPHA}, MaterialColors.baseColorToWrite(redAndAlpha), 0.0f);
        assertArrayEquals(new float[]{1.0f, GREEN, BLUE, 1.0f}, MaterialColors.baseColorToWrite(greenAndBlue), 0.0f);
    }

    /**
     * Verifies that no emissive color is written when none of its components is available.
     */
    @Test
    void emissiveColorToWrite_whenNoComponent_returnsNull() {
        assertNull(MaterialColors.emissiveColorToWrite(new Material()));
    }

    /**
     * Verifies that the available components of the emissive color are written and the missing ones are 0.
     */
    @Test
    void emissiveColorToWrite_whenSomeComponents_fillsMissingWithZero() {
        final var red = new Material();
        red.setEmissiveColorRed(RED);
        final var greenAndBlue = new Material();
        greenAndBlue.setEmissiveColorGreen(GREEN);
        greenAndBlue.setEmissiveColorBlue(BLUE);

        assertArrayEquals(new float[]{RED, 0.0f, 0.0f}, MaterialColors.emissiveColorToWrite(red), 0.0f);
        assertArrayEquals(new float[]{0.0f, GREEN, BLUE}, MaterialColors.emissiveColorToWrite(greenAndBlue), 0.0f);
    }
}
