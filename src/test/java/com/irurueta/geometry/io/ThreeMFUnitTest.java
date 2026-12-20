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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * Tests for {@link ThreeMFUnit}.
 */
class ThreeMFUnitTest {

    /**
     * Name of an unknown unit.
     */
    private static final String UNKNOWN = "parsec";

    /**
     * Checks that the file name of the millimeter is the one of the specification.
     */
    @Test
    void getFileName_whenMillimeter_returnsMillimeter() {
        assertEquals("millimeter", ThreeMFUnit.MILLIMETER.getFileName());
    }

    /**
     * Checks that each unit is found by its own file name.
     *
     * @param unit unit to look up.
     */
    @ParameterizedTest
    @EnumSource(ThreeMFUnit.class)
    void fromFileName_whenNameIsKnown_returnsUnit(final ThreeMFUnit unit) {
        assertSame(unit, ThreeMFUnit.fromFileName(unit.getFileName()));
    }

    /**
     * Checks that an unknown name has no unit.
     */
    @Test
    void fromFileName_whenNameIsUnknown_returnsNull() {
        assertNull(ThreeMFUnit.fromFileName(UNKNOWN));
    }

    /**
     * Checks that names are case sensitive.
     */
    @Test
    void fromFileName_whenCaseDiffers_returnsNull() {
        assertNull(ThreeMFUnit.fromFileName("Millimeter"));
    }

    /**
     * Checks that a null name has no unit.
     */
    @Test
    void fromFileName_whenNameIsNull_returnsNull() {
        assertNull(ThreeMFUnit.fromFileName(null));
    }
}
