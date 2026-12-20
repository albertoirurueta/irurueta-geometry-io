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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests for {@link USDUpAxis}.
 */
class USDUpAxisTest {

    /**
     * Expected constants in declaration order.
     */
    private static final USDUpAxis[] EXPECTED = {
            USDUpAxis.Y,
            USDUpAxis.Z
    };

    /**
     * Token of the Y axis.
     */
    private static final String TOKEN_Y = "Y";

    /**
     * Token of the Z axis.
     */
    private static final String TOKEN_Z = "Z";

    /**
     * Checks that all constants are returned in order.
     */
    @Test
    void values_whenCalled_returnsAllConstantsInOrder() {
        assertArrayEquals(EXPECTED, USDUpAxis.values());
    }

    /**
     * Checks that a constant is found by name.
     */
    @Test
    void valueOf_whenKnownName_returnsConstant() {
        assertEquals(USDUpAxis.Z, USDUpAxis.valueOf("Z"));
    }

    /**
     * Checks the token of the Y axis.
     */
    @Test
    void getToken_whenY_returnsY() {
        assertEquals(TOKEN_Y, USDUpAxis.Y.getToken());
    }

    /**
     * Checks the token of the Z axis.
     */
    @Test
    void getToken_whenZ_returnsZ() {
        assertEquals(TOKEN_Z, USDUpAxis.Z.getToken());
    }
}
