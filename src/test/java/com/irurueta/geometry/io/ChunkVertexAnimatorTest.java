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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.irurueta.geometry.io.AnimationChannel.Interpolation;
import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link ChunkVertexAnimator}.
 */
class ChunkVertexAnimatorTest {

    /**
     * Number of values of the results of a chunk.
     */
    private static final int LENGTH = 12;

    /**
     * Largest accepted error.
     */
    private static final float ERROR = 1e-6f;

    /**
     * Value of the parts of the results that must not change.
     */
    private static final float UNTOUCHED = -100.0f;

    /**
     * Offset of the positions in the results.
     */
    private static final int POSITIONS_OFFSET = 2;

    /**
     * Offset of the normals in the results.
     */
    private static final int NORMALS_OFFSET = 5;

    /**
     * Calls made before measuring allocations.
     */
    private static final int WARM_UP = 10_000;

    /**
     * Calls whose allocations are measured.
     */
    private static final int MEASURED = 10_000;

    /**
     * Bytes that measuring itself can allocate.
     */
    private static final long ALLOCATION_TOLERANCE = 1_000L;

    /**
     * A time before the first frames.
     */
    private static final double EARLY_TIME = -3.0;

    /**
     * Time of the last frame of all.
     */
    private static final double LAST_TIME = 10.0;

    /**
     * A time after the last frames.
     */
    private static final double LATE_TIME = 11.0;

    /**
     * Time halfway between the first two frames of the positions.
     */
    private static final double FIRST_HALF_TIME = 1.5;

    /**
     * A time between the last two frames of the positions, halfway.
     */
    private static final double SECOND_HALF_TIME = 3.0;

    /**
     * Time halfway between the frames of the normals.
     */
    private static final double NORMALS_HALF_TIME = 5.0;

    /**
     * A time near the end of the second segment of the positions.
     */
    private static final double HELD_TIME = 3.9;

    /**
     * Values of a position or a normal.
     */
    private static final int COMPONENTS = 3;

    /**
     * Position of the result in the arguments of a read of frames.
     */
    private static final int RESULT_ARGUMENT = 3;

    /**
     * Times of the frames of the positions.
     */
    private static final double[] POSITION_TIMES = {1.0, 2.0, 4.0};

    /**
     * Times of the frames of the normals.
     */
    private static final double[] NORMAL_TIMES = {0.0, 10.0};

    /**
     * Points of the vertices.
     */
    private static final int[] POSITION_ELEMENTS = {2, 0, 1, 0};

    /**
     * Normals of the vertices.
     */
    private static final int[] NORMAL_ELEMENTS = {0, 1, 0, 1};

    /**
     * Positions of the 3 points at each frame.
     */
    private static final float[][] POSITION_FRAMES = {
            {0, 0, 0, 1, 2, 3, 4, 5, 6},
            {2, 4, 6, 3, 4, 5, 8, 9, 10},
            {6, 8, 10, 7, 8, 9, 0, 1, 2}
    };

    /**
     * The 2 normals at each frame.
     */
    private static final float[][] NORMAL_FRAMES = {
            {1, 0, 0, 0, 0, 2},
            {0, 1, 0, 0, 0, -2}
    };

    /**
     * Positions of the chunk without animation.
     */
    private static final float[] BASE_POSITIONS = {20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31};

    /**
     * Normals of the chunk without animation.
     */
    private static final float[] BASE_NORMALS = {0, 0, 3, 0, 3, 0, 3, 0, 0, 0, 0, -3};

    /**
     * Positions of the vertices at the first frame.
     */
    private static final float[] FIRST_POSITIONS = {4, 5, 6, 0, 0, 0, 1, 2, 3, 0, 0, 0};

    /**
     * Positions of the vertices at the second frame.
     */
    private static final float[] SECOND_POSITIONS = {8, 9, 10, 2, 4, 6, 3, 4, 5, 2, 4, 6};

    /**
     * Positions of the vertices at the last frame.
     */
    private static final float[] LAST_POSITIONS = {0, 1, 2, 6, 8, 10, 7, 8, 9, 6, 8, 10};

    /**
     * Positions of the vertices halfway between the first two frames.
     */
    private static final float[] FIRST_HALF_POSITIONS = {6, 7, 8, 1, 2, 3, 2, 3, 4, 1, 2, 3};

    /**
     * Positions of the vertices halfway between the last two frames.
     */
    private static final float[] SECOND_HALF_POSITIONS = {4, 5, 6, 4, 6, 8, 5, 6, 7, 4, 6, 8};

    /**
     * Normals of the vertices at the first frame, as they are.
     */
    private static final float[] FIRST_NORMALS = {1, 0, 0, 0, 0, 2, 1, 0, 0, 0, 0, 2};

    /**
     * Normals of the vertices at the last frame, as they are.
     */
    private static final float[] LAST_NORMALS = {0, 1, 0, 0, 0, -2, 0, 1, 0, 0, 0, -2};

    /**
     * Component of a unit vector at 45 degrees of two axes.
     */
    private static final float HALF = (float) Math.sqrt(0.5);

    /**
     * Normalised normals halfway between the frames. The second one has length 0.
     */
    private static final float[] HALF_NORMALS = {HALF, HALF, 0, 0, 0, 0, HALF, HALF, 0, 0, 0, 0};

    /**
     * A time at or before the first frame gives the first frame.
     *
     * @param time time at which the chunk is animated.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NEGATIVE_INFINITY, EARLY_TIME, 0.0})
    void animate_whenTimeIsBeforeTheFirstFrame_givesTheFirstFrame(final double time) {
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk(), time, positions, 0, normals, 0);

        assertArrayEquals(FIRST_POSITIONS, positions);
        assertArrayEquals(FIRST_NORMALS, normals);
    }

    /**
     * A time at or after the last frame gives the last frame.
     *
     * @param time time at which the chunk is animated.
     */
    @ParameterizedTest
    @ValueSource(doubles = {LAST_TIME, LATE_TIME, Double.POSITIVE_INFINITY})
    void animate_whenTimeIsAfterTheLastFrame_givesTheLastFrame(final double time) {
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk(), time, positions, 0, normals, 0);

        assertArrayEquals(LAST_POSITIONS, positions);
        assertArrayEquals(LAST_NORMALS, normals);
    }

    /**
     * The time of a frame gives that frame, which is the only one read.
     */
    @Test
    void animate_whenTimeIsThatOfAFrame_readsOnlyThatFrame() {
        final var frames = frames(POSITION_FRAMES);
        final var chunk = chunk(animation(POSITION_TIMES, frames, null, null), POSITION_ELEMENTS, null);
        final var positions = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk, POSITION_TIMES[1], positions, 0, null, 0);

        assertArrayEquals(SECOND_POSITIONS, positions);
        verify(frames, times(1)).read(anyInt(), any(), any(), any());
        verify(frames).read(eq(1), eq(POSITION_ELEMENTS), isNull(), any());
    }

    /**
     * Between two frames, values are interpolated linearly by default.
     */
    @Test
    void animate_whenTimeIsBetweenFrames_interpolatesLinearly() {
        final var animator = new ChunkVertexAnimator();
        final var chunk = chunk();
        final var first = new float[LENGTH];
        final var second = new float[LENGTH];

        animator.animate(chunk, FIRST_HALF_TIME, first, 0, null, 0);
        animator.animate(chunk, SECOND_HALF_TIME, second, 0, null, 0);

        assertArrayEquals(FIRST_HALF_POSITIONS, first);
        assertArrayEquals(SECOND_HALF_POSITIONS, second);
    }

    /**
     * Interpolated normals are normalised, unless their length is 0.
     */
    @Test
    void animate_whenNormalsAreInterpolated_normalisesThem() {
        final var normals = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk(), NORMALS_HALF_TIME, new float[LENGTH], 0, normals, 0);

        assertArrayEquals(HALF_NORMALS, normals, ERROR);
    }

    /**
     * With step interpolation the first frame of a segment is held.
     */
    @Test
    void animate_whenInterpolationIsStep_holdsThePreviousFrame() {
        final var animator = new ChunkVertexAnimator();
        animator.setInterpolation(Interpolation.STEP);
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        animator.animate(chunk(), HELD_TIME, positions, 0, normals, 0);

        assertArrayEquals(SECOND_POSITIONS, positions);
        assertArrayEquals(FIRST_NORMALS, normals);
    }

    /**
     * Linear interpolation can be set again after step.
     */
    @Test
    void setInterpolation_whenSetBackToLinear_interpolates() {
        final var animator = new ChunkVertexAnimator();
        animator.setInterpolation(Interpolation.STEP);
        animator.setInterpolation(Interpolation.LINEAR);
        final var positions = new float[LENGTH];

        animator.animate(chunk(), FIRST_HALF_TIME, positions, 0, null, 0);

        assertArrayEquals(FIRST_HALF_POSITIONS, positions);
    }

    /**
     * Only linear and step interpolations are accepted.
     *
     * @param interpolation unsupported interpolation.
     */
    @ParameterizedTest
    @NullSource
    @EnumSource(value = Interpolation.class, names = {"CUBICSPLINE", "BEZIER", "HERMITE"})
    void setInterpolation_whenNotSupported_throwsIllegalArgumentException(final Interpolation interpolation) {
        final var animator = new ChunkVertexAnimator();

        assertThrows(IllegalArgumentException.class, () -> animator.setInterpolation(interpolation));
    }

    /**
     * An animation of one frame gives it at any time.
     *
     * @param time time at which the chunk is animated.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, 1.0, 2.0})
    void animate_whenThereIsOneFrame_givesIt(final double time) {
        final var animation = animation(new double[]{1.0}, frames(new float[][]{POSITION_FRAMES[1]}), null,
                null);
        final var positions = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk(animation, POSITION_ELEMENTS, null), time, positions, 0, null, 0);

        assertArrayEquals(SECOND_POSITIONS, positions);
    }

    /**
     * Results are written at their offsets, and nothing else is changed.
     */
    @Test
    void animate_whenOffsetsAreGiven_writesOnlyItsRange() {
        final var positions = filled(POSITIONS_OFFSET + LENGTH + 1);
        final var normals = filled(NORMALS_OFFSET + LENGTH + 1);
        final var expectedPositions = filled(positions.length);
        final var expectedNormals = filled(normals.length);
        System.arraycopy(FIRST_HALF_POSITIONS, 0, expectedPositions, POSITIONS_OFFSET, LENGTH);
        System.arraycopy(FIRST_NORMALS, 0, expectedNormals, NORMALS_OFFSET, LENGTH);
        final var animator = new ChunkVertexAnimator();
        animator.setInterpolation(Interpolation.LINEAR);

        animator.animate(chunk(animation(POSITION_TIMES, frames(POSITION_FRAMES), new double[]{2.0},
                        frames(new float[][]{NORMAL_FRAMES[0]})), POSITION_ELEMENTS, NORMAL_ELEMENTS), FIRST_HALF_TIME,
                positions, POSITIONS_OFFSET, normals, NORMALS_OFFSET);

        assertArrayEquals(expectedPositions, positions);
        assertArrayEquals(expectedNormals, normals);
    }

    /**
     * Normals that are not animated are copied from the chunk.
     */
    @Test
    void animate_whenOnlyPositionsAreAnimated_copiesNormals() {
        final var chunk = chunk(animation(POSITION_TIMES, frames(POSITION_FRAMES), null, null),
                POSITION_ELEMENTS, null);
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk, FIRST_HALF_TIME, positions, 0, normals, 0);

        assertArrayEquals(FIRST_HALF_POSITIONS, positions);
        assertArrayEquals(BASE_NORMALS, normals);
    }

    /**
     * Positions that are not animated are copied from the chunk.
     */
    @Test
    void animate_whenOnlyNormalsAreAnimated_copiesPositions() {
        final var chunk = chunk(animation(null, null, NORMAL_TIMES, frames(NORMAL_FRAMES)), null,
                NORMAL_ELEMENTS);
        chunk.setNormalsData(null);
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk, NORMALS_HALF_TIME, positions, 0, normals, 0);

        assertArrayEquals(BASE_POSITIONS, positions);
        assertArrayEquals(HALF_NORMALS, normals, ERROR);
    }

    /**
     * A chunk without vertex animation gives a copy of its data.
     */
    @Test
    void animate_whenChunkHasNoAnimation_copiesItsData() {
        final var chunk = chunk();
        chunk.setVertexAnimation(null);
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];

        new ChunkVertexAnimator().animate(chunk, NORMALS_HALF_TIME, positions, 0, normals, 0);

        assertArrayEquals(BASE_POSITIONS, positions);
        assertArrayEquals(BASE_NORMALS, normals);
    }

    /**
     * Normals are not read if they are not requested.
     */
    @Test
    void animate_whenNormalsAreNotRequested_doesNotReadThem() {
        final var frames = frames(NORMAL_FRAMES);
        final var chunk = chunk(animation(POSITION_TIMES, frames(POSITION_FRAMES), NORMAL_TIMES, frames),
                POSITION_ELEMENTS, NORMAL_ELEMENTS);

        new ChunkVertexAnimator().animate(chunk, FIRST_HALF_TIME, new float[LENGTH], 0, null, 0);

        verify(frames, never()).read(anyInt(), any(), any(), any());
    }

    /**
     * The same instance can be used for a larger chunk afterwards.
     */
    @Test
    void animate_whenNextChunkIsLarger_givesItsValues() {
        final var animator = new ChunkVertexAnimator();
        final var animation = animation(POSITION_TIMES, frames(POSITION_FRAMES), null, null);
        final var small = new DataChunk();
        small.setVerticesCoordinatesData(new float[COMPONENTS]);
        small.setVertexAnimation(new VertexAnimationBinding(animation, new int[]{1}, null));
        final var first = new float[COMPONENTS];
        final var second = new float[LENGTH];

        animator.animate(small, 1.0, first, 0, null, 0);
        animator.animate(chunk(animation, POSITION_ELEMENTS, null), FIRST_HALF_TIME, second, 0, null, 0);

        assertArrayEquals(new float[]{1, 2, 3}, first);
        assertArrayEquals(FIRST_HALF_POSITIONS, second);
    }

    /**
     * A null chunk is rejected.
     */
    @Test
    void animate_whenChunkIsNull_throwsIllegalArgumentException() {
        final var animator = new ChunkVertexAnimator();
        final var positions = new float[LENGTH];

        assertThrows(IllegalArgumentException.class,
                () -> animator.animate(null, 0.0, positions, 0, null, 0));
    }

    /**
     * A chunk without positions is rejected.
     */
    @Test
    void animate_whenChunkHasNoPositions_throwsIllegalArgumentException() {
        final var chunk = chunk();
        chunk.setVerticesCoordinatesData(null);

        assertRejected(chunk, 0.0, new float[LENGTH], 0, null, 0);
    }

    /**
     * A time that is not a number is rejected.
     */
    @Test
    void animate_whenTimeIsNaN_throwsIllegalArgumentException() {
        assertRejected(chunk(), Double.NaN, new float[LENGTH], 0, null, 0);
    }

    /**
     * The binding must have one position element for each vertex.
     */
    @Test
    void animate_whenPositionElementsDoNotMatchVertices_throwsIllegalArgumentException() {
        final var chunk = chunk(animation(POSITION_TIMES, frames(POSITION_FRAMES), null, null), new int[]{0}, null);

        assertRejected(chunk, 0.0, new float[LENGTH], 0, null, 0);
    }

    /**
     * The binding must have one normal element for each vertex.
     */
    @Test
    void animate_whenNormalElementsDoNotMatchVertices_throwsIllegalArgumentException() {
        final var chunk = chunk(animation(null, null, NORMAL_TIMES, frames(NORMAL_FRAMES)), null, new int[]{0});

        assertRejected(chunk, 0.0, new float[LENGTH], 0, new float[LENGTH], 0);
    }

    /**
     * Normals that are not animated must be in the chunk.
     *
     * @param length length of the normals of the chunk, or a negative value for none.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, COMPONENTS})
    void animate_whenChunkLacksRequestedNormals_throwsIllegalArgumentException(final int length) {
        final var chunk = chunk(animation(POSITION_TIMES, frames(POSITION_FRAMES), null, null),
                POSITION_ELEMENTS, null);
        chunk.setNormalsData(length < 0 ? null : new float[length]);

        assertRejected(chunk, 0.0, new float[LENGTH], 0, new float[LENGTH], 0);
    }

    /**
     * The array of positions is needed.
     */
    @Test
    void animate_whenPositionsIsNull_throwsIllegalArgumentException() {
        final var animator = new ChunkVertexAnimator();
        final var chunk = chunk();

        assertThrows(IllegalArgumentException.class, () -> animator.animate(chunk, 0.0, null, 0, null, 0));
    }

    /**
     * Positions must fit at a valid offset, and nothing is written otherwise.
     *
     * @param offset invalid offset of the positions.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void animate_whenPositionsDoNotFit_throwsIllegalArgumentException(final int offset) {
        assertRejected(chunk(), 0.0, new float[LENGTH], offset, new float[LENGTH], 0);
    }

    /**
     * Normals must fit at a valid offset, and nothing is written otherwise.
     *
     * @param offset invalid offset of the normals.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void animate_whenNormalsDoNotFit_throwsIllegalArgumentException(final int offset) {
        assertRejected(chunk(), 0.0, new float[LENGTH], 0, new float[LENGTH], offset);
    }

    /**
     * A closed animation fails before anything is written, also if only normals are animated.
     */
    @Test
    void animate_whenFramesAreClosed_writesNothing() {
        final var frames = frames(NORMAL_FRAMES);
        doThrow(IllegalStateException.class).when(frames).read(anyInt(), any(), any(), any());
        final var chunk = chunk(animation(null, null, NORMAL_TIMES, frames), null, NORMAL_ELEMENTS);
        final var animator = new ChunkVertexAnimator();
        final var positions = filled(LENGTH);
        final var normals = filled(LENGTH);

        assertThrows(IllegalStateException.class,
                () -> animator.animate(chunk, 0.0, positions, 0, normals, 0));

        assertArrayEquals(filled(LENGTH), positions);
        assertArrayEquals(filled(LENGTH), normals);
    }

    /**
     * No memory is allocated after the first call.
     */
    @Test
    void animate_whenCalledRepeatedly_allocatesNoMemory() {
        final var bean = ManagementFactory.getThreadMXBean();
        assumeTrue(bean instanceof ThreadMXBean);
        final var threads = (ThreadMXBean) bean;
        assumeTrue(threads.isThreadAllocatedMemorySupported() && threads.isThreadAllocatedMemoryEnabled());
        // mocks allocate memory on each call
        final var chunk = chunk(animation(POSITION_TIMES, new ArrayFrames(POSITION_FRAMES), NORMAL_TIMES,
                new ArrayFrames(NORMAL_FRAMES)), POSITION_ELEMENTS, NORMAL_ELEMENTS);
        final var animator = new ChunkVertexAnimator();
        final var positions = new float[LENGTH];
        final var normals = new float[LENGTH];
        final var threadId = Thread.currentThread().threadId();
        animateRepeatedly(animator, chunk, WARM_UP, positions, normals);

        final var before = threads.getThreadAllocatedBytes(threadId);
        animateRepeatedly(animator, chunk, MEASURED, positions, normals);
        final var allocated = threads.getThreadAllocatedBytes(threadId) - before;

        assertTrue(allocated < ALLOCATION_TOLERANCE, () -> "allocated " + allocated);
    }

    /**
     * Animates a chunk many times at different times.
     *
     * @param animator  animator.
     * @param chunk     chunk.
     * @param count     number of calls.
     * @param positions array of positions.
     * @param normals   array of normals.
     */
    private static void animateRepeatedly(final ChunkVertexAnimator animator, final DataChunk chunk, final int count,
                                          final float[] positions, final float[] normals) {
        for (var i = 0; i < count; i++) {
            animator.animate(chunk, i % LENGTH * 0.5, positions, 0, normals, 0);
        }
    }

    /**
     * Checks that arguments are rejected without writing anything.
     *
     * @param chunk           chunk.
     * @param time            time.
     * @param positions       array of positions.
     * @param positionsOffset offset of the positions.
     * @param normals         array of normals, or null.
     * @param normalsOffset   offset of the normals.
     */
    private static void assertRejected(final DataChunk chunk, final double time, final float[] positions,
                                       final int positionsOffset, final float[] normals, final int normalsOffset) {
        final var animator = new ChunkVertexAnimator();

        assertThrows(IllegalArgumentException.class, () -> animator.animate(chunk, time, positions,
                positionsOffset, normals, normalsOffset));

        assertArrayEquals(new float[positions.length], positions);
        if (normals != null) {
            assertArrayEquals(new float[normals.length], normals);
        }
    }

    /**
     * Creates a chunk whose positions and normals are animated.
     *
     * @return a new chunk.
     */
    private static DataChunk chunk() {
        return chunk(animation(POSITION_TIMES, frames(POSITION_FRAMES), NORMAL_TIMES, frames(NORMAL_FRAMES)),
                POSITION_ELEMENTS, NORMAL_ELEMENTS);
    }

    /**
     * Creates a chunk of 4 vertices with a vertex animation.
     *
     * @param animation        animation.
     * @param positionElements points of the vertices, or null.
     * @param normalElements   normals of the vertices, or null.
     * @return a new chunk.
     */
    private static DataChunk chunk(final VertexAnimation animation, final int[] positionElements,
                                   final int[] normalElements) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(BASE_POSITIONS.clone());
        chunk.setNormalsData(BASE_NORMALS.clone());
        chunk.setVertexAnimation(new VertexAnimationBinding(animation, positionElements, normalElements));
        return chunk;
    }

    /**
     * Creates a vertex animation.
     *
     * @param positionTimes  times of the positions, or null.
     * @param positionFrames frames of the positions, or null.
     * @param normalTimes    times of the normals, or null.
     * @param normalFrames   frames of the normals, or null.
     * @return a new animation.
     */
    private static VertexAnimation animation(final double[] positionTimes, final VertexFrames positionFrames,
                                             final double[] normalTimes, final VertexFrames normalFrames) {
        return new VertexAnimation("animation", positionTimes, positionFrames, normalTimes, normalFrames);
    }

    /**
     * Creates a mock of frames held in the heap.
     *
     * @param values values of all the elements at each frame.
     * @return a new mock.
     */
    private static VertexFrames frames(final float[][] values) {
        final var frames = mock(VertexFrames.class);
        when(frames.getFrameCount()).thenReturn(values.length);
        when(frames.getElementCount()).thenReturn((long) values[0].length / COMPONENTS);
        when(frames.isInMemory()).thenReturn(true);
        final var delegate = new ArrayFrames(values);
        doAnswer(invocation -> {
            delegate.read(invocation.getArgument(0), invocation.getArgument(1), invocation.getArgument(2),
                    invocation.getArgument(RESULT_ARGUMENT));
            return null;
        }).when(frames).read(anyInt(), any(), any(), any());
        return frames;
    }

    /**
     * Creates an array filled with {@link #UNTOUCHED}.
     *
     * @param length length of the array.
     * @return a new array.
     */
    private static float[] filled(final int length) {
        final var result = new float[length];
        Arrays.fill(result, UNTOUCHED);
        return result;
    }

    /**
     * Frames held in arrays, which do not allocate memory when they are read.
     */
    private static final class ArrayFrames implements VertexFrames {

        /**
         * Values of all the elements at each frame.
         */
        private final float[][] values;

        /**
         * Creates the frames.
         *
         * @param values values of all the elements at each frame.
         */
        private ArrayFrames(final float[][] values) {
            this.values = values;
        }

        @Override
        public int getFrameCount() {
            return values.length;
        }

        @Override
        public long getElementCount() {
            return values[0].length / COMPONENTS;
        }

        @Override
        public boolean isInMemory() {
            return true;
        }

        @Override
        public void read(final int frame, final int[] elements, final int[] order, final float[] result) {
            for (var i = 0; i < elements.length; i++) {
                System.arraycopy(values[frame], COMPONENTS * elements[i], result, COMPONENTS * i, COMPONENTS);
            }
        }

        @Override
        public void close() {
            // nothing to release
        }
    }
}
