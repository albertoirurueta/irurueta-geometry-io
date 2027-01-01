/*
 * Copyright (C) 2027 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.core;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/**
 * Tests for {@link HeapVertexFrames}.
 */
class HeapVertexFramesTest {

    /**
     * Number of values of each element.
     */
    private static final int COMPONENTS = 3;

    /**
     * Values of two frames of two elements.
     */
    private static final float[][] FRAMES = {{1, 2, 3, 4, 5, 6}, {7, 8, 9, 10, 11, 12}};

    /**
     * Number of frames of {@link #FRAMES}.
     */
    private static final int FRAME_COUNT = 2;

    /**
     * Number of elements of each frame of {@link #FRAMES}.
     */
    private static final long ELEMENT_COUNT = 2L;

    /**
     * Length of a result with room for three elements.
     */
    private static final int RESULT_LENGTH = 9;

    /**
     * The getters describe the frames, which are in memory.
     */
    @Test
    void constructor_whenFramesAreValid_describesThem() {
        final var frames = new HeapVertexFrames(FRAMES);

        assertEquals(FRAME_COUNT, frames.getFrameCount());
        assertEquals(ELEMENT_COUNT, frames.getElementCount());
        assertTrue(frames.isInMemory());
    }

    /**
     * Missing, uneven or incomplete frames are rejected.
     */
    @Test
    void constructor_whenFramesAreWrong_throwsIllegalArgumentException() {
        final var uneven = new float[][] {new float[COMPONENTS], new float[2 * COMPONENTS]};
        final var incomplete = new float[][] {new float[4]};
        final var withNull = new float[][] {new float[COMPONENTS], null};

        assertThrows(IllegalArgumentException.class, () -> new HeapVertexFrames(null));
        assertThrows(IllegalArgumentException.class, () -> new HeapVertexFrames(new float[0][]));
        assertThrows(IllegalArgumentException.class, () -> new HeapVertexFrames(uneven));
        assertThrows(IllegalArgumentException.class, () -> new HeapVertexFrames(incomplete));
        assertThrows(IllegalArgumentException.class, () -> new HeapVertexFrames(withNull));
    }

    /**
     * Elements are copied in the order of the array, repeated ones too.
     */
    @Test
    void read_whenElementsAreRepeated_copiesEachOne() {
        final var frames = new HeapVertexFrames(FRAMES);
        final var result = new float[RESULT_LENGTH];

        frames.read(1, new int[] {1, 0, 1}, null, result);

        assertArrayEquals(new float[] {10, 11, 12, 7, 8, 9, 10, 11, 12}, result);
    }

    /**
     * Wrong frames, elements and results are rejected.
     */
    @Test
    void read_whenArgumentsAreWrong_throwsIllegalArgumentException() {
        final var frames = new HeapVertexFrames(FRAMES);
        final var elements = new int[] {0};
        final var result = new float[COMPONENTS];

        assertThrows(IllegalArgumentException.class, () -> frames.read(-1, elements, null, result));
        assertThrows(IllegalArgumentException.class, () -> frames.read(FRAME_COUNT, elements, null, result));
        assertThrows(IllegalArgumentException.class, () -> frames.read(0, null, null, result));
        assertThrows(IllegalArgumentException.class, () -> frames.read(0, elements, null, null));
        assertThrows(IllegalArgumentException.class, () -> frames.read(0, elements, null, new float[2]));
        assertThrows(IllegalArgumentException.class, () -> frames.read(0, new int[] {-1}, null, result));
        assertThrows(IllegalArgumentException.class, () -> frames.read(0, new int[] {2}, null, result));
    }

    /**
     * Reading after closing, also twice, fails.
     */
    @Test
    void read_whenClosed_throwsIllegalStateException() {
        final var frames = new HeapVertexFrames(FRAMES);
        frames.close();
        frames.close();

        assertThrows(IllegalStateException.class, () -> frames.read(0, new int[] {0}, null, new float[COMPONENTS]));
        assertEquals(FRAME_COUNT, frames.getFrameCount());
    }
}
