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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link PLYTextureCoordinateNames}.
 */
class PLYTextureCoordinateNamesTest {

    /**
     * Name that does not match any constant.
     */
    private static final String UNKNOWN_NAME = "UNKNOWN";

    /**
     * Number of constants defined by the enum.
     */
    private static final int CONSTANTS_COUNT = 3;

    /**
     * Expected constants in declaration order.
     */
    private static final PLYTextureCoordinateNames[] EXPECTED = {
            PLYTextureCoordinateNames.U_V,
            PLYTextureCoordinateNames.S_T,
            PLYTextureCoordinateNames.TEXTURE_U_TEXTURE_V
    };

    /**
     * Checks that all constants are returned in declaration order.
     */
    @Test
    void values_whenCalled_returnsAllConstantsInOrder() {
        final var values = PLYTextureCoordinateNames.values();

        assertEquals(CONSTANTS_COUNT, values.length);
        assertArrayEquals(EXPECTED, values);
    }

    /**
     * Checks that a constant is found by its name.
     */
    @Test
    void valueOf_whenNameMatches_returnsConstant() {
        assertSame(PLYTextureCoordinateNames.S_T, PLYTextureCoordinateNames.valueOf("S_T"));
    }

    /**
     * Checks that an unknown name is rejected.
     */
    @Test
    void valueOf_whenNameIsUnknown_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> PLYTextureCoordinateNames.valueOf(UNKNOWN_NAME));
    }

    /**
     * Checks the names of the properties of {@code U_V}.
     */
    @Test
    void getHorizontalName_whenUV_returnsUAndV() {
        assertEquals("u", PLYTextureCoordinateNames.U_V.getHorizontalName());
        assertEquals("v", PLYTextureCoordinateNames.U_V.getVerticalName());
    }

    /**
     * Checks the names of the properties of {@code S_T}.
     */
    @Test
    void getHorizontalName_whenST_returnsSAndT() {
        assertEquals("s", PLYTextureCoordinateNames.S_T.getHorizontalName());
        assertEquals("t", PLYTextureCoordinateNames.S_T.getVerticalName());
    }

    /**
     * Checks the names of the properties of {@code TEXTURE_U_TEXTURE_V}.
     */
    @Test
    void getHorizontalName_whenTextureUTextureV_returnsTextureUAndTextureV() {
        assertEquals("texture_u", PLYTextureCoordinateNames.TEXTURE_U_TEXTURE_V.getHorizontalName());
        assertEquals("texture_v", PLYTextureCoordinateNames.TEXTURE_U_TEXTURE_V.getVerticalName());
    }
}
