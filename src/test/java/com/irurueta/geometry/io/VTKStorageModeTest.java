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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link VTKStorageMode}.
 */
class VTKStorageModeTest {

    /**
     * Number of storage modes.
     */
    private static final int MODES = 5;

    /**
     * Checks the values of the enum.
     */
    @Test
    void values_whenCalled_givesFiveModes() {
        assertEquals(MODES, VTKStorageMode.values().length);
        assertEquals(VTKStorageMode.LEGACY_ASCII, VTKStorageMode.valueOf("LEGACY_ASCII"));
    }

    /**
     * Checks that legacy modes are not XML.
     */
    @Test
    void isXml_whenLegacy_returnsFalse() {
        assertFalse(VTKStorageMode.LEGACY_ASCII.isXml());
        assertFalse(VTKStorageMode.LEGACY_BINARY.isXml());
    }

    /**
     * Checks that XML modes are XML.
     */
    @Test
    void isXml_whenXml_returnsTrue() {
        assertTrue(VTKStorageMode.XML_ASCII.isXml());
        assertTrue(VTKStorageMode.XML_BASE64.isXml());
        assertTrue(VTKStorageMode.XML_RAW.isXml());
    }
}
