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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ThreeDSMaterial}.
 */
class ThreeDSMaterialTest {

    /**
     * Name used to test materials.
     */
    private static final String MATERIAL_NAME = "name";

    /**
     * Verifies that the default constructor creates a material without name.
     */
    @Test
    void constructor_whenNoArguments_createsMaterialWithoutName() {
        final var material = new ThreeDSMaterial();

        assertNull(material.getMaterialName());
        assertFalse(material.isMaterialNameAvailable());
    }

    /**
     * Verifies that the constructor with a name keeps the name.
     */
    @Test
    void constructor_whenName_createsMaterialWithName() {
        final var material = new ThreeDSMaterial(MATERIAL_NAME);

        assertEquals(MATERIAL_NAME, material.getMaterialName());
        assertTrue(material.isMaterialNameAvailable());
    }

    /**
     * Verifies that a name is stored and becomes available.
     */
    @Test
    void setMaterialName_whenName_storesNameAndMakesItAvailable() {
        final var material = new ThreeDSMaterial();

        material.setMaterialName(MATERIAL_NAME);

        assertEquals(MATERIAL_NAME, material.getMaterialName());
        assertTrue(material.isMaterialNameAvailable());
    }
}
