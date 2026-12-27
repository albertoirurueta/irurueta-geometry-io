/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link PlaybackMode}.
 */
class PlaybackModeTest {

    /**
     * Duration of the sample animation, in seconds.
     */
    private static final double DURATION = 2.0;

    /**
     * Duration larger than half of the largest double, whose period of ping-pong overflows.
     */
    private static final double HUGE_DURATION = 0.75 * Double.MAX_VALUE;

    /**
     * Seed of the random values.
     */
    private static final long SEED = 1234L;

    /**
     * Number of random values tested.
     */
    private static final int ITERATIONS = 10000;

    /**
     * Range of the random elapsed times, in seconds.
     */
    private static final double RANGE = 100.0;

    /**
     * Negative zero.
     */
    private static final double NEGATIVE_ZERO = -0.0;

    /**
     * Once keeps the time inside the animation and clamps it outside.
     *
     * @param elapsed elapsed time in seconds.
     * @param expected expected animation time in seconds.
     */
    @ParameterizedTest
    @CsvSource({
            "0.0, 0.0", "0.5, 0.5", "2.0, 2.0", "2.5, 2.0", "11.0, 2.0", "-0.5, 0.0", "-11.0, 0.0",
            "1e15, 2.0", "-1e15, 0.0", "Infinity, 2.0", "-Infinity, 0.0"
    })
    void toAnimationTime_whenModeIsOnce_clampsTime(final double elapsed, final double expected) {
        assertEquals(expected, PlaybackMode.ONCE.toAnimationTime(elapsed, DURATION));
    }

    /**
     * Loop gives the positive remainder of the division by the duration.
     *
     * @param elapsed elapsed time in seconds.
     * @param expected expected animation time in seconds.
     */
    @ParameterizedTest
    @CsvSource({
            "0.0, 0.0", "0.5, 0.5", "1.75, 1.75", "2.0, 0.0", "2.5, 0.5", "10.0, 0.0", "11.25, 1.25",
            "-0.25, 1.75", "-2.0, 0.0", "-4.5, 1.5", "1e15, 0.0"
    })
    void toAnimationTime_whenModeIsLoop_returnsPositiveRemainder(final double elapsed, final double expected) {
        assertEquals(expected, PlaybackMode.LOOP.toAnimationTime(elapsed, DURATION));
    }

    /**
     * A tiny negative time, whose remainder is rounded up to the duration, gives 0.
     */
    @Test
    void toAnimationTime_whenLoopRemainderRoundsUpToDuration_returnsZero() {
        assertEquals(0.0, PlaybackMode.LOOP.toAnimationTime(-Double.MIN_VALUE, DURATION));
    }

    /**
     * Ping-pong goes forwards and backwards, also for negative times.
     *
     * @param elapsed elapsed time in seconds.
     * @param expected expected animation time in seconds.
     */
    @ParameterizedTest
    @CsvSource({
            "0.0, 0.0", "0.5, 0.5", "2.0, 2.0", "2.5, 1.5", "4.0, 0.0", "4.5, 0.5", "10.0, 2.0", "11.25, 0.75",
            "-0.25, 0.25", "-2.0, 2.0", "-2.5, 1.5", "-4.0, 0.0", "1e15, 0.0"
    })
    void toAnimationTime_whenModeIsPingPong_goesForwardsAndBackwards(final double elapsed, final double expected) {
        assertEquals(expected, PlaybackMode.PING_PONG.toAnimationTime(elapsed, DURATION));
    }

    /**
     * The largest finite times give a time of the animation.
     *
     * @param mode playback mode to test.
     */
    @ParameterizedTest
    @EnumSource(PlaybackMode.class)
    void toAnimationTime_whenElapsedIsVeryLarge_returnsTimeInRange(final PlaybackMode mode) {
        for (final var elapsed : new double[]{1e15, -1e15, Double.MAX_VALUE, -Double.MAX_VALUE}) {
            for (final var duration : new double[]{Double.MIN_VALUE, 0.3, DURATION, Double.MAX_VALUE}) {
                final var time = mode.toAnimationTime(elapsed, duration);

                assertTrue(time >= 0.0 && time <= duration);
            }
        }
    }

    /**
     * Random times and durations always give a time of the animation.
     *
     * @param mode playback mode to test.
     */
    @ParameterizedTest
    @EnumSource(PlaybackMode.class)
    void toAnimationTime_whenValuesAreRandom_returnsTimeInRange(final PlaybackMode mode) {
        final var randomizer = new UniformRandomizer(new Random(SEED));

        for (var i = 0; i < ITERATIONS; i++) {
            final var elapsed = randomizer.nextDouble(-RANGE, RANGE);
            final var duration = randomizer.nextDouble(0.0, DURATION);

            final var time = mode.toAnimationTime(elapsed, duration);

            assertTrue(time >= 0.0 && time <= duration);
        }
    }

    /**
     * A duration of 0, positive or negative, always gives 0.
     *
     * @param mode playback mode to test.
     */
    @ParameterizedTest
    @EnumSource(PlaybackMode.class)
    void toAnimationTime_whenDurationIsZero_returnsZero(final PlaybackMode mode) {
        for (final var elapsed : new double[]{0.0, -0.0, 1.5, -1.5, Double.MAX_VALUE}) {
            assertEquals(0.0, mode.toAnimationTime(elapsed, 0.0));
            assertEquals(0.0, mode.toAnimationTime(elapsed, NEGATIVE_ZERO));
        }
    }

    /**
     * -0.0 is never returned.
     *
     * @param mode playback mode to test.
     */
    @ParameterizedTest
    @EnumSource(PlaybackMode.class)
    void toAnimationTime_whenResultIsZero_returnsPositiveZero(final PlaybackMode mode) {
        // assertEquals tells 0.0 and -0.0 apart
        assertEquals(0.0, mode.toAnimationTime(NEGATIVE_ZERO, DURATION));
        assertEquals(0.0, mode.toAnimationTime(0.0, DURATION));
    }

    /**
     * A negative multiple of the duration gives a positive 0.
     */
    @Test
    void toAnimationTime_whenLoopTimeIsNegativeMultipleOfDuration_returnsPositiveZero() {
        assertEquals(0.0, PlaybackMode.LOOP.toAnimationTime(-DURATION, DURATION));
    }

    /**
     * Once clamps with a huge duration.
     */
    @Test
    void toAnimationTime_whenOnceAndDurationIsHuge_clampsTime() {
        assertEquals(HUGE_DURATION, PlaybackMode.ONCE.toAnimationTime(Double.MAX_VALUE, HUGE_DURATION));
        assertEquals(DURATION, PlaybackMode.ONCE.toAnimationTime(DURATION, HUGE_DURATION));
    }

    /**
     * Loop takes the remainder with a huge duration.
     */
    @Test
    void toAnimationTime_whenLoopAndDurationIsHuge_returnsPositiveRemainder() {
        assertEquals(Double.MAX_VALUE - HUGE_DURATION,
                PlaybackMode.LOOP.toAnimationTime(Double.MAX_VALUE, HUGE_DURATION));
        assertEquals(HUGE_DURATION - DURATION * 1e300,
                PlaybackMode.LOOP.toAnimationTime(-DURATION * 1e300, HUGE_DURATION));
    }

    /**
     * Ping-pong goes backwards with a duration whose period overflows.
     */
    @Test
    void toAnimationTime_whenPingPongPeriodOverflows_goesBackwards() {
        final var expected = HUGE_DURATION - (Double.MAX_VALUE - HUGE_DURATION);

        assertEquals(expected, PlaybackMode.PING_PONG.toAnimationTime(Double.MAX_VALUE, HUGE_DURATION));
        assertEquals(expected, PlaybackMode.PING_PONG.toAnimationTime(-Double.MAX_VALUE, HUGE_DURATION));
        assertEquals(DURATION, PlaybackMode.PING_PONG.toAnimationTime(-DURATION, HUGE_DURATION));
    }

    /**
     * A time that is not a number is rejected.
     *
     * @param mode playback mode to test.
     */
    @ParameterizedTest
    @EnumSource(PlaybackMode.class)
    void toAnimationTime_whenElapsedIsNaN_throwsIllegalArgumentException(final PlaybackMode mode) {
        assertThrows(IllegalArgumentException.class, () -> mode.toAnimationTime(Double.NaN, DURATION));
        assertThrows(IllegalArgumentException.class, () -> mode.toAnimationTime(Double.NaN, 0.0));
    }

    /**
     * Loop and ping-pong reject infinite times.
     *
     * @param mode playback mode to test.
     */
    @ParameterizedTest
    @EnumSource(value = PlaybackMode.class, names = {"LOOP", "PING_PONG"})
    void toAnimationTime_whenElapsedIsInfiniteAndModeRepeats_throwsIllegalArgumentException(
            final PlaybackMode mode) {
        assertThrows(IllegalArgumentException.class,
                () -> mode.toAnimationTime(Double.POSITIVE_INFINITY, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> mode.toAnimationTime(Double.NEGATIVE_INFINITY, 0.0));
    }

    /**
     * A duration that is negative or not finite is rejected in every mode.
     *
     * @param duration invalid duration in seconds.
     */
    @ParameterizedTest
    @ValueSource(doubles = {-1.0, -Double.MIN_VALUE, Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void toAnimationTime_whenDurationIsInvalid_throwsIllegalArgumentException(final double duration) {
        for (final var mode : PlaybackMode.values()) {
            assertThrows(IllegalArgumentException.class, () -> mode.toAnimationTime(DURATION, duration));
        }
    }
}
