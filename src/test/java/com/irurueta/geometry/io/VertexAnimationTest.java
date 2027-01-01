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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link VertexAnimation}.
 */
class VertexAnimationTest {

    /**
     * Name of the animation.
     */
    private static final String NAME = "animation";

    /**
     * Number of frames of the positions.
     */
    private static final int POSITION_FRAMES = 2;

    /**
     * Number of frames of the normals.
     */
    private static final int NORMAL_FRAMES = 3;

    /**
     * Number of frames greater than the number of times of the positions.
     */
    private static final int TOO_MANY_FRAMES = 3;

    /**
     * Times of the frames of the positions.
     */
    private static final double[] POSITION_TIMES = {0.5, 1.5};

    /**
     * Times of the frames of the normals.
     */
    private static final double[] NORMAL_TIMES = {0.0, 1.0, 2.0};

    /**
     * Number of points, which does not fit in an {@code int}.
     */
    private static final long POINTS = 3_000_000_000L;

    /**
     * Number of normals.
     */
    private static final long NORMALS = 5L;

    /**
     * A time that is changed to check copies.
     */
    private static final double OTHER_TIME = -7.0;

    /**
     * Name, times, frame counts and element counts are those given to the constructor.
     */
    @Test
    void constructor_whenPositionsAndNormals_keepsValues() {
        final var positions = frames(POSITION_FRAMES, POINTS, true);
        final var normals = frames(NORMAL_FRAMES, NORMALS, true);

        final var animation = new VertexAnimation(NAME, POSITION_TIMES, positions, NORMAL_TIMES, normals);

        assertEquals(NAME, animation.getName());
        assertEquals(POSITION_FRAMES, animation.getPositionFrameCount());
        assertEquals(NORMAL_FRAMES, animation.getNormalFrameCount());
        assertEquals(POSITION_TIMES[1], animation.getPositionTime(1));
        assertEquals(NORMAL_TIMES[2], animation.getNormalTime(2));
        assertEquals(POINTS, animation.getPositionElementCount());
        assertEquals(NORMALS, animation.getNormalElementCount());
        assertSame(positions, animation.getPositionFrames());
        assertSame(normals, animation.getNormalFrames());
    }

    /**
     * Without normals they have no frames nor elements, and the name can be null.
     */
    @Test
    void constructor_whenOnlyPositions_hasNoNormals() {
        final var animation = new VertexAnimation(null, POSITION_TIMES,
                frames(POSITION_FRAMES, POINTS, true), null, null);

        assertNull(animation.getName());
        assertEquals(0, animation.getNormalFrameCount());
        assertEquals(0L, animation.getNormalElementCount());
        assertNull(animation.getNormalFrames());
        assertThrows(IllegalArgumentException.class, () -> animation.getNormalTime(0));
    }

    /**
     * Without positions they have no frames nor elements.
     */
    @Test
    void constructor_whenOnlyNormals_hasNoPositions() {
        final var animation = new VertexAnimation(NAME, null, null, NORMAL_TIMES,
                frames(NORMAL_FRAMES, NORMALS, true));

        assertEquals(0, animation.getPositionFrameCount());
        assertEquals(0L, animation.getPositionElementCount());
        assertNull(animation.getPositionFrames());
    }

    /**
     * Times are copied.
     */
    @Test
    void constructor_whenTimesAreChangedAfterwards_keepsPreviousTimes() {
        final var times = POSITION_TIMES.clone();
        final var animation = new VertexAnimation(NAME, times, frames(POSITION_FRAMES, POINTS, true), null, null);

        times[0] = OTHER_TIME;

        assertEquals(POSITION_TIMES[0], animation.getPositionTime(0));
    }

    /**
     * An animation without positions and normals is rejected.
     */
    @Test
    void constructor_whenNothingIsAnimated_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new VertexAnimation(NAME, null, null, null, null));
    }

    /**
     * Frames without times and times without frames are rejected.
     */
    @Test
    void constructor_whenTimesOrFramesAreMissing_throwsIllegalArgumentException() {
        final var frames = frames(POSITION_FRAMES, POINTS, true);

        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimation(NAME, null, frames, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimation(NAME, POSITION_TIMES, frames, POSITION_TIMES, null));
    }

    /**
     * The number of times must be the number of frames, which cannot be 0.
     *
     * @param frameCount number of frames of positions with two times.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1, TOO_MANY_FRAMES})
    void constructor_whenTimeCountDiffersFromFrameCount_throwsIllegalArgumentException(final int frameCount) {
        final var frames = frames(frameCount, POINTS, true);

        assertThrows(IllegalArgumentException.class,
                () -> new VertexAnimation(NAME, POSITION_TIMES, frames, null, null));
    }

    /**
     * Empty times are rejected even if there are no frames.
     */
    @Test
    void constructor_whenNoFrames_throwsIllegalArgumentException() {
        final var frames = frames(0, POINTS, true);
        final var times = new double[0];

        assertThrows(IllegalArgumentException.class, () -> new VertexAnimation(NAME, times, frames, null, null));
    }

    /**
     * Times must be finite and strictly ascending.
     *
     * @param first  first time.
     * @param second second time.
     */
    @ParameterizedTest
    @CsvSource({"1.0,1.0", "2.0,1.0", "NaN,1.0", "0.0,NaN", "-Infinity,0.0", "0.0,Infinity"})
    void constructor_whenTimesAreWrong_throwsIllegalArgumentException(final double first, final double second) {
        final var times = new double[]{first, second};
        final var frames = frames(POSITION_FRAMES, POINTS, true);

        assertThrows(IllegalArgumentException.class, () -> new VertexAnimation(NAME, times, frames, null, null));
    }

    /**
     * A frame that does not exist has no time.
     *
     * @param frame invalid index of a frame.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, POSITION_FRAMES})
    void getPositionTime_whenFrameDoesNotExist_throwsIllegalArgumentException(final int frame) {
        final var animation = new VertexAnimation(NAME, POSITION_TIMES,
                frames(POSITION_FRAMES, POINTS, true), null, null);

        assertThrows(IllegalArgumentException.class, () -> animation.getPositionTime(frame));
    }

    /**
     * The animation is in memory only if all its frames are.
     *
     * @param positionsInMemory whether the positions are in memory.
     * @param normalsInMemory   whether the normals are in memory.
     * @param expected          expected result.
     */
    @ParameterizedTest
    @CsvSource({"true,true,true", "true,false,false", "false,true,false", "false,false,false"})
    void isInMemory_whenSomeFramesAreNot_returnsFalse(
            final boolean positionsInMemory, final boolean normalsInMemory, final boolean expected) {
        final var animation = new VertexAnimation(NAME,
                POSITION_TIMES, frames(POSITION_FRAMES, POINTS, positionsInMemory),
                NORMAL_TIMES, frames(NORMAL_FRAMES, NORMALS, normalsInMemory));

        assertEquals(expected, animation.isInMemory());
    }

    /**
     * With only one kind of frames, the animation is where they are.
     */
    @Test
    void isInMemory_whenOnlyNormalsInMemory_returnsTrue() {
        final var normals = new VertexAnimation(NAME, null, null, NORMAL_TIMES,
                frames(NORMAL_FRAMES, NORMALS, true));
        final var positions = new VertexAnimation(NAME, POSITION_TIMES,
                frames(POSITION_FRAMES, POINTS, false), null, null);

        assertTrue(normals.isInMemory());
        assertFalse(positions.isInMemory());
    }

    /**
     * Closing closes the frames of positions and normals.
     */
    @Test
    void close_whenPositionsAndNormals_closesBoth() {
        final var positions = frames(POSITION_FRAMES, POINTS, true);
        final var normals = frames(NORMAL_FRAMES, NORMALS, true);
        final var animation = new VertexAnimation(NAME, POSITION_TIMES, positions, NORMAL_TIMES, normals);

        animation.close();

        verify(positions).close();
        verify(normals).close();
    }

    /**
     * Closing works with only one kind of frames.
     */
    @Test
    void close_whenOnlyOneKindOfFrames_closesThem() {
        final var normals = frames(NORMAL_FRAMES, NORMALS, true);
        final var animation = new VertexAnimation(NAME, null, null, NORMAL_TIMES, normals);
        final var positions = frames(POSITION_FRAMES, POINTS, true);
        final var other = new VertexAnimation(NAME, POSITION_TIMES, positions, null, null);

        assertDoesNotThrow(animation::close);
        assertDoesNotThrow(other::close);

        verify(normals).close();
        verify(positions).close();
    }

    /**
     * If closing the positions fails, the normals are closed anyway.
     */
    @Test
    void close_whenPositionsFail_closesNormals() {
        final var positions = frames(POSITION_FRAMES, POINTS, true);
        final var normals = frames(NORMAL_FRAMES, NORMALS, true);
        doThrow(IllegalStateException.class).when(positions).close();
        final var animation = new VertexAnimation(NAME, POSITION_TIMES, positions, NORMAL_TIMES, normals);

        assertThrows(IllegalStateException.class, animation::close);

        verify(normals).close();
    }

    /**
     * Creates mocked frames.
     *
     * @param frameCount   number of frames.
     * @param elementCount number of elements.
     * @param inMemory     whether they are in memory.
     * @return the frames.
     */
    private static VertexFrames frames(final int frameCount, final long elementCount, final boolean inMemory) {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(frameCount);
        when(frames.getElementCount()).thenReturn(elementCount);
        when(frames.isInMemory()).thenReturn(inMemory);
        return frames;
    }
}
