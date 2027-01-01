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
package com.irurueta.geometry.io;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link VertexAnimationBinding}.
 */
class VertexAnimationBindingTest {

    /**
     * Number of points of the animation.
     */
    private static final int POINTS = 4;

    /**
     * Number of normals of the animation.
     */
    private static final int NORMALS = 2;

    /**
     * Elements of the positions of the vertices.
     */
    private static final int[] POSITION_ELEMENTS = {3, 0, 2, 0, 1};

    /**
     * Positions of {@link #POSITION_ELEMENTS} sorted by element, keeping the order of equal ones.
     */
    private static final int[] POSITION_ORDER = {1, 3, 4, 2, 0};

    /**
     * Elements of the normals of the vertices.
     */
    private static final int[] NORMAL_ELEMENTS = {1, 0, 1, 0, 0};

    /**
     * Positions of {@link #NORMAL_ELEMENTS} sorted by element, keeping the order of equal ones.
     */
    private static final int[] NORMAL_ORDER = {1, 3, 4, 0, 2};

    /**
     * The animation and the arrays are kept by reference, and no order is needed in memory.
     */
    @Test
    void constructor_whenInMemory_keepsReferencesWithoutOrders() {
        final var animation = animation(true, true, true);

        final var binding = new VertexAnimationBinding(animation, POSITION_ELEMENTS, NORMAL_ELEMENTS);

        assertSame(animation, binding.getAnimation());
        assertSame(POSITION_ELEMENTS, binding.getPositionElements());
        assertSame(NORMAL_ELEMENTS, binding.getNormalElements());
        assertNull(binding.getPositionOrder());
        assertNull(binding.getNormalOrder());
    }

    /**
     * If the animation is not in memory, the sorted orders are computed.
     */
    @Test
    void constructor_whenNotInMemory_computesSortedOrders() {
        final var binding = new VertexAnimationBinding(animation(true, true, false), POSITION_ELEMENTS,
                NORMAL_ELEMENTS);

        assertArrayEquals(POSITION_ORDER, binding.getPositionOrder());
        assertArrayEquals(NORMAL_ORDER, binding.getNormalOrder());
    }

    /**
     * An animation of positions only needs no elements of normals.
     */
    @Test
    void constructor_whenOnlyPositions_hasNoNormals() {
        final var binding = new VertexAnimationBinding(animation(true, false, false), POSITION_ELEMENTS, null);

        assertNull(binding.getNormalElements());
        assertNull(binding.getNormalOrder());
        assertArrayEquals(POSITION_ORDER, binding.getPositionOrder());
    }

    /**
     * An animation of normals only needs no elements of positions.
     */
    @Test
    void constructor_whenOnlyNormals_hasNoPositions() {
        final var binding = new VertexAnimationBinding(animation(false, true, false), null, NORMAL_ELEMENTS);

        assertNull(binding.getPositionElements());
        assertNull(binding.getPositionOrder());
        assertArrayEquals(NORMAL_ORDER, binding.getNormalOrder());
    }

    /**
     * A null animation is rejected.
     */
    @Test
    void constructor_whenAnimationIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimationBinding(null, POSITION_ELEMENTS, null));
    }

    /**
     * Elements of what is animated are required.
     */
    @Test
    void constructor_whenElementsAreMissing_throwsIllegalArgumentException() {
        final var animation = animation(true, true, true);

        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimationBinding(animation, null, NORMAL_ELEMENTS));
        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimationBinding(animation, POSITION_ELEMENTS, null));
    }

    /**
     * Elements of what is not animated are rejected.
     */
    @Test
    void constructor_whenElementsAreNotExpected_throwsIllegalArgumentException() {
        final var positions = animation(true, false, true);
        final var normals = animation(false, true, true);

        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimationBinding(positions, POSITION_ELEMENTS, NORMAL_ELEMENTS));
        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimationBinding(normals, POSITION_ELEMENTS, NORMAL_ELEMENTS));
    }

    /**
     * Positions and normals must have one element per vertex.
     */
    @Test
    void constructor_whenLengthsDiffer_throwsIllegalArgumentException() {
        final var animation = animation(true, true, true);
        final var normalElements = new int[POSITION_ELEMENTS.length + 1];

        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimationBinding(animation, POSITION_ELEMENTS, normalElements));
    }

    /**
     * Elements of positions must be points of the animation.
     *
     * @param element wrong element.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, POINTS, Integer.MIN_VALUE, Integer.MAX_VALUE})
    void constructor_whenPositionElementIsOutOfRange_throwsIllegalArgumentException(final int element) {
        final var animation = animation(true, false, true);
        final var elements = new int[]{0, element};

        assertThrows(IllegalArgumentException.class, () -> new VertexAnimationBinding(animation, elements, null));
    }

    /**
     * Elements of normals must be normals of the animation.
     *
     * @param element wrong element.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, NORMALS})
    void constructor_whenNormalElementIsOutOfRange_throwsIllegalArgumentException(final int element) {
        final var animation = animation(false, true, true);
        final var elements = new int[]{element};

        assertThrows(IllegalArgumentException.class, () -> new VertexAnimationBinding(animation, null, elements));
    }

    /**
     * Creates an animation of one frame with mocked frames.
     *
     * @param positions whether positions are animated.
     * @param normals   whether normals are animated.
     * @param inMemory  whether the frames are in memory.
     * @return the animation.
     */
    private static VertexAnimation animation(final boolean positions, final boolean normals, final boolean inMemory) {
        final var times = new double[]{0.0};
        return new VertexAnimation(null,
                positions ? times : null, positions ? frames(POINTS, inMemory) : null,
                normals ? times : null, normals ? frames(NORMALS, inMemory) : null);
    }

    /**
     * Creates mocked frames of one frame.
     *
     * @param elementCount number of elements.
     * @param inMemory     whether they are in memory.
     * @return the frames.
     */
    private static VertexFrames frames(final int elementCount, final boolean inMemory) {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(1);
        when(frames.getElementCount()).thenReturn((long) elementCount);
        when(frames.isInMemory()).thenReturn(inMemory);
        return frames;
    }
}
