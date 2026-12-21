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
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link GeometryFormat}.
 */
class GeometryFormatTest {

    /**
     * Name that does not match any constant.
     */
    private static final String UNKNOWN_NAME = "UNKNOWN";

    /**
     * Number of constants defined by the enum.
     */
    private static final int CONSTANTS_COUNT = 25;

    /**
     * Expected constants in declaration order.
     */
    private static final GeometryFormat[] EXPECTED = {
            GeometryFormat.PLY,
            GeometryFormat.OBJ,
            GeometryFormat.STL,
            GeometryFormat.BINARY2,
            GeometryFormat.BINARY3,
            GeometryFormat.JSON,
            GeometryFormat.GLTF,
            GeometryFormat.THREE_MF,
            GeometryFormat.USDZ,
            GeometryFormat.XYZ,
            GeometryFormat.PCD,
            GeometryFormat.E57,
            GeometryFormat.LAS,
            GeometryFormat.COLMAP,
            GeometryFormat.NVM,
            GeometryFormat.BUNDLER,
            GeometryFormat.MESHROOM,
            GeometryFormat.THREE_DS,
            GeometryFormat.OFF,
            GeometryFormat.VTK,
            GeometryFormat.COLLADA,
            GeometryFormat.DXF,
            GeometryFormat.X3D,
            GeometryFormat.SPLAT,
            GeometryFormat.SPZ
    };

    /**
     * Checks that all constants are returned.
     */
    @Test
    void values_whenCalled_returnsAllConstantsInOrder() {
        final var values = GeometryFormat.values();

        assertEquals(CONSTANTS_COUNT, values.length);
        assertArrayEquals(EXPECTED, values);
    }

    /**
     * Checks that each constant is found by its name.
     */
    @Test
    void valueOf_whenKnownName_returnsConstant() {
        for (final var expected : EXPECTED) {
            assertEquals(expected, GeometryFormat.valueOf(expected.name()));
        }
    }

    /**
     * Checks that an unknown name is rejected.
     */
    @Test
    void valueOf_whenUnknownName_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> GeometryFormat.valueOf(UNKNOWN_NAME));
    }
}
