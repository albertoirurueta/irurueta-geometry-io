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
package com.irurueta.geometry.io.internal.stl;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link STLFormat}.
 */
class STLFormatTest {

    /**
     * Length of a file without triangles.
     */
    private static final long EMPTY_LENGTH = 84L;

    /**
     * Length of a triangle.
     */
    private static final long TRIANGLE_LENGTH = 50L;

    /**
     * Number of triangles of a file.
     */
    private static final long TRIANGLES = 3L;

    /**
     * Number of triangles over 2^31.
     */
    private static final long LARGE_COUNT = 3_000_000_000L;

    /**
     * Checks the length of a file without triangles and with some of them.
     */
    @Test
    void declaredBinaryLength_whenTriangles_returnsExactLength() {
        assertEquals(EMPTY_LENGTH, STLFormat.declaredBinaryLength(0));
        assertEquals(EMPTY_LENGTH + TRIANGLES * TRIANGLE_LENGTH, STLFormat.declaredBinaryLength(TRIANGLES));
    }

    /**
     * Checks that a count that does not fit in a signed 32-bit number does not overflow.
     */
    @Test
    void declaredBinaryLength_whenCountOverSignedInt_doesNotOverflow() {
        assertEquals(EMPTY_LENGTH + LARGE_COUNT * TRIANGLE_LENGTH, STLFormat.declaredBinaryLength(LARGE_COUNT));
    }
}
