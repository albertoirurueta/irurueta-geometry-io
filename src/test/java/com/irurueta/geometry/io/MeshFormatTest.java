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
 * Tests for {@link MeshFormat}.
 */
class MeshFormatTest {

    /**
     * Name that does not match any constant.
     */
    private static final String UNKNOWN_NAME = "UNKNOWN";

    /**
     * Number of constants defined by the enum.
     */
    private static final int CONSTANTS_COUNT = 6;

    /**
     * Expected constants in declaration order.
     */
    private static final MeshFormat[] EXPECTED = {
            MeshFormat.MESH_FORMAT_PLY,
            MeshFormat.MESH_FORMAT_OBJ,
            MeshFormat.MESH_FORMAT_STL,
            MeshFormat.MESH_FORMAT_BINARY2,
            MeshFormat.MESH_FORMAT_BINARY3,
            MeshFormat.MESH_FORMAT_JSON
    };

    /**
     * Checks that all constants are returned.
     */
    @Test
    void values_whenCalled_returnsAllConstantsInOrder() {
        final var values = MeshFormat.values();

        assertEquals(CONSTANTS_COUNT, values.length);
        assertArrayEquals(EXPECTED, values);
    }

    /**
     * Checks that each constant is found by its name.
     */
    @Test
    void valueOf_whenKnownName_returnsConstant() {
        for (final var expected : EXPECTED) {
            assertEquals(expected, MeshFormat.valueOf(expected.name()));
        }
    }

    /**
     * Checks that an unknown name is rejected.
     */
    @Test
    void valueOf_whenUnknownName_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> MeshFormat.valueOf(UNKNOWN_NAME));
    }
}
