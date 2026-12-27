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

/**
 * Way of turning the time elapsed since an animation started into a time of the animation, which goes from 0 to its
 * duration. All times are in seconds.
 */
public enum PlaybackMode {
    /**
     * The animation is played once: before it starts it stays at 0, and after it ends it stays at its duration.
     */
    ONCE,

    /**
     * The animation starts again from 0 each time it ends.
     */
    LOOP,

    /**
     * The animation is played forwards and then backwards, over and over, with a period of twice its duration.
     */
    PING_PONG;

    /**
     * Turns an elapsed time into a time of an animation.
     *
     * <p>{@link #ONCE} clamps the elapsed time to [0, duration]. {@link #LOOP} takes the positive remainder of the
     * division by the duration, so any multiple of the duration gives 0. {@link #PING_PONG} goes from 0 to the
     * duration and back to 0 in twice the duration. Negative times continue the same pattern backwards: with a
     * duration of 1, {@link #LOOP} turns -0.25 into 0.75, and {@link #PING_PONG} turns it into 0.25. A duration of 0
     * always gives 0, and -0.0 is never returned.
     *
     * @param elapsed  time elapsed since the animation started, in seconds. It can be negative. It can only be
     *                 infinite with {@link #ONCE}.
     * @param duration duration of the animation in seconds. It must be finite and not negative.
     * @return time of the animation in seconds, always in [0, duration].
     * @throws IllegalArgumentException if {@code elapsed} is {@code NaN}, if it is infinite and this mode is not
     *                                  {@link #ONCE}, or if {@code duration} is negative or not finite.
     */
    public double toAnimationTime(final double elapsed, final double duration) {
        if (Double.isNaN(elapsed) || (this != ONCE && Double.isInfinite(elapsed))) {
            throw new IllegalArgumentException("Invalid elapsed time: " + elapsed);
        }
        if (!Double.isFinite(duration) || duration < 0.0) {
            throw new IllegalArgumentException("Invalid duration: " + duration);
        }
        if (duration == 0.0) {
            return 0.0;
        }

        return switch (this) {
            case ONCE -> clamp(elapsed, duration);
            case LOOP -> loop(elapsed, duration);
            case PING_PONG -> pingPong(elapsed, duration);
        };
    }

    /**
     * Clamps an elapsed time to the duration of an animation.
     *
     * @param elapsed  elapsed time in seconds, not {@code NaN}.
     * @param duration duration in seconds, positive and finite.
     * @return time in [0, duration], never -0.0.
     */
    private static double clamp(final double elapsed, final double duration) {
        if (elapsed <= 0.0) {
            return 0.0;
        }
        return Math.min(elapsed, duration);
    }

    /**
     * Computes the positive remainder of an elapsed time divided by the duration of an animation.
     *
     * @param elapsed  elapsed time in seconds, finite.
     * @param duration duration in seconds, positive and finite.
     * @return time in [0, duration), never -0.0.
     */
    private static double loop(final double elapsed, final double duration) {
        // the remainder is exact for any pair of values, and has the sign of the elapsed time
        var remainder = elapsed % duration;
        if (remainder < 0.0) {
            remainder += duration;
        }
        // a tiny negative remainder can be rounded up to the duration. Adding 0.0 turns -0.0 into 0.0
        return remainder < duration ? remainder + 0.0 : 0.0;
    }

    /**
     * Computes the time of an animation that goes forwards and backwards.
     *
     * @param elapsed  elapsed time in seconds, finite.
     * @param duration duration in seconds, positive and finite.
     * @return time in [0, duration], never -0.0.
     */
    private static double pingPong(final double elapsed, final double duration) {
        // the pattern is symmetric around 0. If the period overflows to infinity, the remainder is the time itself,
        // which is then lower than the real period
        final var remainder = Math.abs(elapsed) % (2.0 * duration);
        // twice the duration is not used to go backwards because it can overflow
        return remainder <= duration ? remainder : duration - (remainder - duration);
    }
}
