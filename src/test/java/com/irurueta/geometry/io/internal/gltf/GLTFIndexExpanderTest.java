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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import java.io.IOException;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link GLTFIndexExpander}.
 */
class GLTFIndexExpanderTest {

    /**
     * Number of vertices used by tests.
     */
    private static final int VERTICES = 5;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Number of indices of two lines.
     */
    private static final int TWO_LINES = 4;

    /**
     * Number of indices of two triangles.
     */
    private static final int TWO_TRIANGLES = 6;

    /**
     * Number of indices that five vertices make as a line strip.
     */
    private static final int STRIP_LINE_INDICES = 8;

    /**
     * Number of indices that five vertices make as a line loop.
     */
    private static final int LOOP_LINE_INDICES = 10;

    /**
     * Number of indices that five vertices make as a triangle strip or fan.
     */
    private static final int STRIP_TRIANGLE_INDICES = 9;

    /**
     * Number of indices that is not a multiple of the size of a triangle.
     */
    private static final int NOT_TRIANGLES = 4;

    /**
     * Mode that does not exist.
     */
    private static final int INVALID_MODE = 7;

    /**
     * Checks the type of every mode.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void typeOf_whenMode_returnsPrimitiveType() throws GeometryDataException {
        assertEquals(PrimitiveType.POINTS, GLTFIndexExpander.typeOf(GLTFFormat.MODE_POINTS));
        assertEquals(PrimitiveType.LINES, GLTFIndexExpander.typeOf(GLTFFormat.MODE_LINES));
        assertEquals(PrimitiveType.LINES, GLTFIndexExpander.typeOf(GLTFFormat.MODE_LINE_LOOP));
        assertEquals(PrimitiveType.LINES, GLTFIndexExpander.typeOf(GLTFFormat.MODE_LINE_STRIP));
        assertEquals(PrimitiveType.TRIANGLES, GLTFIndexExpander.typeOf(GLTFFormat.MODE_TRIANGLES));
        assertEquals(PrimitiveType.TRIANGLES, GLTFIndexExpander.typeOf(GLTFFormat.MODE_TRIANGLE_STRIP));
        assertEquals(PrimitiveType.TRIANGLES, GLTFIndexExpander.typeOf(GLTFFormat.MODE_TRIANGLE_FAN));
        assertThrows(GeometryDataException.class, () -> GLTFIndexExpander.typeOf(INVALID_MODE));
        assertThrows(GeometryDataException.class, () -> GLTFIndexExpander.typeOf(-1));
    }

    /**
     * Checks which modes keep their indices.
     */
    @Test
    void isPlain_whenMode_tellsIfIndicesAreKept() {
        assertTrue(GLTFIndexExpander.isPlain(GLTFFormat.MODE_POINTS));
        assertTrue(GLTFIndexExpander.isPlain(GLTFFormat.MODE_LINES));
        assertTrue(GLTFIndexExpander.isPlain(GLTFFormat.MODE_TRIANGLES));
        assertFalse(GLTFIndexExpander.isPlain(GLTFFormat.MODE_LINE_LOOP));
        assertFalse(GLTFIndexExpander.isPlain(GLTFFormat.MODE_LINE_STRIP));
        assertFalse(GLTFIndexExpander.isPlain(GLTFFormat.MODE_TRIANGLE_STRIP));
        assertFalse(GLTFIndexExpander.isPlain(GLTFFormat.MODE_TRIANGLE_FAN));
    }

    /**
     * Checks the number of indices after the conversion.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void expandedCount_whenValidNumber_returnsCount() throws GeometryDataException {
        assertEquals(VERTICES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_POINTS, VERTICES));
        assertEquals(TWO_LINES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_LINES, TWO_LINES));
        assertEquals(TWO_TRIANGLES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLES, TWO_TRIANGLES));
        assertEquals(STRIP_LINE_INDICES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_LINE_STRIP, VERTICES));
        assertEquals(LOOP_LINE_INDICES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_LINE_LOOP, VERTICES));
        assertEquals(STRIP_TRIANGLE_INDICES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLE_STRIP, VERTICES));
        assertEquals(STRIP_TRIANGLE_INDICES, GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLE_FAN, VERTICES));
    }

    /**
     * Checks the numbers that are not valid.
     */
    @Test
    void expandedCount_whenInvalidNumber_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () ->
                GLTFIndexExpander.expandedCount(GLTFFormat.MODE_LINES, TRIANGLE));
        assertThrows(GeometryDataException.class,
                () -> GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLES, NOT_TRIANGLES));
        assertThrows(GeometryDataException.class, () -> GLTFIndexExpander.expandedCount(GLTFFormat.MODE_LINE_STRIP, 1));
        assertThrows(GeometryDataException.class, () -> GLTFIndexExpander.expandedCount(GLTFFormat.MODE_LINE_LOOP, 1));
        assertThrows(GeometryDataException.class,
                () -> GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLE_STRIP, 2));
        assertThrows(GeometryDataException.class,
                () -> GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLE_FAN, 2));
        assertThrows(GeometryDataException.class, () -> GLTFIndexExpander.expandedCount(INVALID_MODE, 2));
        assertThrows(GeometryDataException.class,
                () -> GLTFIndexExpander.expandedCount(GLTFFormat.MODE_TRIANGLE_STRIP, Long.MAX_VALUE));
    }

    /**
     * Checks the conversion of a sequence of numbers, which is what primitives without indices use.
     *
     * @throws Exception never happens.
     */
    @Test
    void expand_whenNoAccessor_usesSequence() throws Exception {
        assertArrayEquals(new int[]{0, 1, 2, 3, 4}, expand(GLTFFormat.MODE_POINTS, VERTICES));
        assertArrayEquals(new int[]{0, 1, 1, 2, 2, 3, 3, 4}, expand(GLTFFormat.MODE_LINE_STRIP, VERTICES));
        assertArrayEquals(new int[]{0, 1, 1, 2, 2, 0}, expand(GLTFFormat.MODE_LINE_LOOP, TRIANGLE));
        assertArrayEquals(new int[]{0, 1, 2, 2, 1, 3, 2, 3, 4}, expand(GLTFFormat.MODE_TRIANGLE_STRIP, VERTICES));
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3, 0, 3, 4}, expand(GLTFFormat.MODE_TRIANGLE_FAN, VERTICES));
    }

    /**
     * Checks that the sequence fails when it is read past its end.
     */
    @Test
    void next_whenSequenceIsExhausted_throwsGeometryDataException() {
        final var source = GLTFIndexExpander.source(null, 1, 1);

        assertThrows(GeometryDataException.class, () -> {
            source.next();
            source.next();
        });
    }

    /**
     * Converts a sequence.
     *
     * @param mode mode.
     * @param n    number of vertices.
     * @return indices.
     * @throws IOException           never happens.
     * @throws GeometryDataException never happens.
     */
    private static int[] expand(final int mode, final int n) throws IOException, GeometryDataException {
        final var result = new ArrayList<Integer>();
        GLTFIndexExpander.expand(mode, n, GLTFIndexExpander.source(null, n, n), result::add);
        return result.stream().mapToInt(Integer::intValue).toArray();
    }
}
