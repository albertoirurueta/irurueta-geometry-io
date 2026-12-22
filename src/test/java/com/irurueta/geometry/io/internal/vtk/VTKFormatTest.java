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
package com.irurueta.geometry.io.internal.vtk;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link VTKFormat}.
 */
class VTKFormatTest {

    /**
     * Start of a legacy file.
     */
    private static final String LEGACY_HEAD = "# vtk DataFile Version 3.0\ntriangle\nASCII\n";

    /**
     * Checks that the head of legacy files is detected.
     */
    @Test
    void isLegacyHead_whenLegacyHead_returnsTrue() {
        final var bytes = LEGACY_HEAD.getBytes(StandardCharsets.US_ASCII);

        assertTrue(VTKFormat.isLegacyHead(bytes, bytes.length));
    }

    /**
     * Checks that other heads are not detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "# vtk", "# VTK DataFile", " # vtk DataFile", "<VTKFile>", "OFF\n"})
    void isLegacyHead_whenOtherHead_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.US_ASCII);

        assertFalse(VTKFormat.isLegacyHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isLegacyHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = LEGACY_HEAD.getBytes(StandardCharsets.US_ASCII);

        assertFalse(VTKFormat.isLegacyHead(bytes, "# vtk DataFile".length() - 1));
    }
}
