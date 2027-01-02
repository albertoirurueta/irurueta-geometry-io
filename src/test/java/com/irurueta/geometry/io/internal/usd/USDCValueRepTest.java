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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests for {@link USDCValueRep}.
 */
class USDCValueRepTest {

    /**
     * Largest payload.
     */
    private static final long PAYLOAD = 0x0000FFFFFFFFFFFFL;

    /**
     * Representation with the bit of an array, a type and the largest payload is split into its parts.
     */
    @Test
    void of_whenArrayWithLargestPayload_keepsItsParts() {
        final var rep = USDCValueRep.of(USDCValueRep.TYPE_DURATION, USDCValueRep.ARRAY_BIT, PAYLOAD);

        assertEquals(USDCValueRep.TYPE_DURATION, USDCValueRep.type(rep));
        assertEquals(PAYLOAD, USDCValueRep.payload(rep));
        assertTrue(USDCValueRep.isArray(rep));
        assertFalse(USDCValueRep.isInlined(rep));
        assertFalse(USDCValueRep.isCompressed(rep));
        assertFalse(USDCValueRep.isArrayEdit(rep));
    }

    /**
     * Each bit is told apart from the others.
     */
    @Test
    void isInlined_whenOnlyOtherBitsAreSet_returnsTheBitsThatAreSet() {
        final var rep = USDCValueRep.of(USDCValueRep.TYPE_INT, USDCValueRep.INLINED_BIT
                | USDCValueRep.COMPRESSED_BIT | USDCValueRep.ARRAY_EDIT_BIT, 0L);

        assertEquals(USDCValueRep.TYPE_INT, USDCValueRep.type(rep));
        assertEquals(0L, USDCValueRep.payload(rep));
        assertFalse(USDCValueRep.isArray(rep));
        assertTrue(USDCValueRep.isInlined(rep));
        assertTrue(USDCValueRep.isCompressed(rep));
        assertTrue(USDCValueRep.isArrayEdit(rep));
    }
}
