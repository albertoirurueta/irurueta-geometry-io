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
package com.irurueta.geometry.io.internal.splat;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link SPZFormat}.
 */
class SPZFormatTest {

    /**
     * Checks that the magic number is detected.
     */
    @Test
    void isSpzMagic_whenMagic_returnsTrue() {
        final var bytes = "NGSP rest".getBytes(StandardCharsets.US_ASCII);

        assertTrue(SPZFormat.isSpzMagic(bytes));
    }

    /**
     * Checks that other, short or missing bytes are not detected.
     */
    @Test
    void isSpzMagic_whenNotMagic_returnsFalse() {
        final var bytes = "NGSQ".getBytes(StandardCharsets.US_ASCII);

        assertFalse(SPZFormat.isSpzMagic(bytes));
        assertFalse(SPZFormat.isSpzMagic(new byte[]{'N', 'G', 'S'}));
        assertFalse(SPZFormat.isSpzMagic(null));
    }
}
