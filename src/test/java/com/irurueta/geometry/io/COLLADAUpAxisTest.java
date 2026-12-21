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

/**
 * Tests for {@link COLLADAUpAxis}.
 */
class COLLADAUpAxisTest {

    /**
     * Number of axes.
     */
    private static final int AXES = 3;

    /**
     * Checks that the letters of the three axes give their values.
     */
    @Test
    void of_whenAxisLetter_returnsAxis() {
        assertEquals(COLLADAUpAxis.X, COLLADAUpAxis.of('X'));
        assertEquals(COLLADAUpAxis.Y, COLLADAUpAxis.of('Y'));
        assertEquals(COLLADAUpAxis.Z, COLLADAUpAxis.of('Z'));
    }

    /**
     * Checks that any other letter gives the default axis.
     */
    @Test
    void of_whenUnknownLetter_returnsY() {
        assertEquals(COLLADAUpAxis.Y, COLLADAUpAxis.of('Q'));
    }

    /**
     * Checks the values of the enumeration.
     */
    @Test
    void values_whenCalled_returnsThreeAxes() {
        assertEquals(AXES, COLLADAUpAxis.values().length);
    }
}
