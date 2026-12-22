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
package com.irurueta.geometry.io.internal.collada;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link COLLADAFormat}.
 */
class COLLADAFormatTest {

    /**
     * Checks that a document whose root element is COLLADA is detected.
     */
    @Test
    void isColladaHead_whenColladaRoot_returnsTrue() {
        final var bytes = "<?xml version=\"1.0\"?>\n<COLLADA version=\"1.4.1\">".getBytes(StandardCharsets.US_ASCII);

        assertTrue(COLLADAFormat.isColladaHead(bytes, bytes.length));
    }

    /**
     * Checks that other documents are not detected.
     */
    @Test
    void isColladaHead_whenOtherRoot_returnsFalse() {
        final var bytes = "<?xml version=\"1.0\"?>\n<X3D>".getBytes(StandardCharsets.US_ASCII);

        assertFalse(COLLADAFormat.isColladaHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isColladaHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = "<COLLADA>".getBytes(StandardCharsets.US_ASCII);

        assertFalse(COLLADAFormat.isColladaHead(bytes, 2));
        assertFalse(COLLADAFormat.isColladaHead(bytes, 0));
    }
}
