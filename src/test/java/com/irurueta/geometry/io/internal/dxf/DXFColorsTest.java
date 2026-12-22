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
package com.irurueta.geometry.io.internal.dxf;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link DXFColors}. The palette was compared entry by entry with {@code DXF_DEFAULT_COLORS} of ezdxf 1.4.5.
 */
class DXFColorsTest {

    /**
     * Sum of the colours of the indices 0 to 255 of the palette of ezdxf.
     */
    private static final long EZDXF_SUM = 1461328928L;

    /**
     * Last index.
     */
    private static final int LAST = 255;

    /**
     * Indices of the fixed colours and their colours.
     */
    private static final int[][] FIXED = {
        {1, 0xFF0000}, {2, 0xFFFF00}, {7, 0xFFFFFF}, {8, 0x808080}, {9, 0xC0C0C0}, {250, 0x000000},
        {251, 0x656565}, {LAST, 0xFFFFFF}
    };

    /**
     * Indices of the computed colours and their colours.
     */
    private static final int[][] COMPUTED = {
        {10, 0xFF0000}, {11, 0xFF7F7F}, {17, 0x4C2626}, {100, 0x00FF3F}, {200, 0xBF00FF}, {249, 0x581317}
    };

    /**
     * Checks the fixed colours.
     */
    @Test
    void rgbOf_whenFixedColor_returnsTheColor() {
        for (final var entry : FIXED) {
            assertEquals(entry[1], DXFColors.rgbOf(entry[0]), "index " + entry[0]);
        }
    }

    /**
     * Checks the computed colours.
     */
    @Test
    void rgbOf_whenComputedColor_returnsTheColor() {
        for (final var entry : COMPUTED) {
            assertEquals(entry[1], DXFColors.rgbOf(entry[0]), "index " + entry[0]);
        }
    }

    /**
     * Checks the whole palette through the sum of its entries.
     */
    @Test
    void rgbOf_whenAllIndices_sumMatchesEzdxf() {
        var sum = 0L;
        for (var i = 1; i <= LAST; i++) {
            sum += DXFColors.rgbOf(i);
        }
        assertEquals(EZDXF_SUM, sum);
    }

    /**
     * Checks the indices that are not colours.
     */
    @Test
    void rgbOf_whenIndexIsNotAColor_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> DXFColors.rgbOf(DXFColors.BY_BLOCK));
        assertThrows(IllegalArgumentException.class, () -> DXFColors.rgbOf(DXFColors.BY_LAYER));
        assertThrows(IllegalArgumentException.class, () -> DXFColors.rgbOf(-1));
    }

    /**
     * Checks the range of colours.
     */
    @Test
    void isColor_whenIndex_tellsIfItIsInTheRange() {
        assertFalse(DXFColors.isColor(DXFColors.BY_BLOCK));
        assertTrue(DXFColors.isColor(1));
        assertTrue(DXFColors.isColor(LAST));
        assertFalse(DXFColors.isColor(DXFColors.BY_LAYER));
        assertFalse(DXFColors.isColor(-1));
    }
}
