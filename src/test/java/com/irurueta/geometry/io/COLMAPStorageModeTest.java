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
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link COLMAPStorageMode}.
 */
class COLMAPStorageModeTest {

    /**
     * Number of constants defined by the enum.
     */
    private static final int CONSTANTS_COUNT = 2;

    /**
     * Name that does not match any constant.
     */
    private static final String UNKNOWN_NAME = "UNKNOWN";

    /**
     * Checks that all constants are returned in order.
     */
    @Test
    void values_whenCalled_returnsAllConstantsInOrder() {
        final var values = COLMAPStorageMode.values();

        assertEquals(CONSTANTS_COUNT, values.length);
        assertArrayEquals(new COLMAPStorageMode[]{COLMAPStorageMode.TEXT, COLMAPStorageMode.BINARY}, values);
    }

    /**
     * Checks that a constant is found by name.
     */
    @Test
    void valueOf_whenKnownName_returnsConstant() {
        assertEquals(COLMAPStorageMode.BINARY, COLMAPStorageMode.valueOf("BINARY"));
    }

    /**
     * Checks that an unknown name is rejected.
     */
    @Test
    void valueOf_whenUnknownName_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> COLMAPStorageMode.valueOf(UNKNOWN_NAME));
    }

    /**
     * Checks the extension of the text mode.
     */
    @Test
    void getExtension_whenText_returnsTxt() {
        assertEquals(".txt", COLMAPStorageMode.TEXT.getExtension());
    }

    /**
     * Checks the extension of the binary mode.
     */
    @Test
    void getExtension_whenBinary_returnsBin() {
        assertEquals(".bin", COLMAPStorageMode.BINARY.getExtension());
    }
}
