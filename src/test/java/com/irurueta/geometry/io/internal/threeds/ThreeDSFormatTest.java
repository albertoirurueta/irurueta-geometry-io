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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.ThreeDSChunk;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ThreeDSFormat}.
 */
class ThreeDSFormatTest {

    /**
     * Size of a chunk header.
     */
    private static final int HEADER = 6;

    /**
     * Checks the detection of the head of a 3DS file.
     */
    @Test
    void isThreeDSHead_whenHeads_detectsOnlyThreeDS() {
        final var valid = new ThreeDSTestFileBuilder().build();
        final var onlyHeader = ThreeDSTestFileBuilder.chunk(ThreeDSChunk.M3DMAGIC, new byte[0]);

        assertTrue(ThreeDSFormat.isThreeDSHead(valid, valid.length, valid.length));
        assertTrue(ThreeDSFormat.isThreeDSHead(onlyHeader, onlyHeader.length, onlyHeader.length));
        assertFalse(ThreeDSFormat.isThreeDSHead(valid, HEADER - 1, valid.length));
        assertFalse(ThreeDSFormat.isThreeDSHead(valid, HEADER, valid.length));
        assertFalse(ThreeDSFormat.isThreeDSHead(valid, valid.length, valid.length - 1));
    }
}
