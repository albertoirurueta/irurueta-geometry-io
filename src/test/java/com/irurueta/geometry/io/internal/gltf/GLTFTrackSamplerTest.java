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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.Quaternion;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFTrackSampler}.
 */
class GLTFTrackSamplerTest {

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * End of the sampled interval.
     */
    private static final double DURATION = 4.0;

    /**
     * Number of times where the error is measured.
     */
    private static final int SAMPLES = 2000;

    /**
     * Margin over the tolerance, because the error is only controlled at some points.
     */
    private static final double MARGIN = 1.5;

    /**
     * Smallest number of parts of an interval.
     */
    private static final int MIN_PARTS = 1 << GLTFTrackSampler.MIN_DEPTH;

    /**
     * Largest number of parts of an interval.
     */
    private static final int MAX_PARTS = 1 << GLTFTrackSampler.MAX_DEPTH;

    /**
     * Rounding error of floats.
     */
    private static final float FLOAT_ERROR = 1e-6f;

    /**
     * A linear function only gets the smallest number of subdivisions.
     */
    @Test
    void sample_whenFunctionIsLinear_usesTheMinimumSubdivisions() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = 2.0 * time,
                new double[]{0.0, DURATION}, new boolean[2], GLTFTrackSampler.Kind.values(1), DURATION);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertEquals(MIN_PARTS + 1, track.getKeyframeCount());
    }

    /**
     * A curve is approximated within the tolerance.
     */
    @Test
    void sample_whenFunctionIsCurved_errorIsWithinTolerance() {
        final GLTFTrackSampler.Function function = (time, result) -> result[0] = time * time * time;

        final var track = GLTFTrackSampler.sample(function, new double[]{0.0, DURATION}, new boolean[2],
                GLTFTrackSampler.Kind.values(1), DURATION);

        final var range = DURATION * DURATION * DURATION;
        final var times = track.getTimes();
        final var values = track.getValues();
        var segment = 0;
        for (var i = 0; i <= SAMPLES; i++) {
            final var time = DURATION * i / SAMPLES;
            while (times[segment + 1] < time) {
                segment++;
            }
            final var fraction = (time - times[segment]) / (times[segment + 1] - times[segment]);
            final var value = values[segment] + (values[segment + 1] - values[segment]) * fraction;
            assertEquals(time * time * time, value, MARGIN * GLTFTrackSampler.RELATIVE_TOLERANCE * range);
        }
        assertTrue(track.getKeyframeCount() < MAX_PARTS);
    }

    /**
     * Rotations are approximated within an angle.
     */
    @Test
    void sample_whenRotationAccelerates_errorIsWithinTolerance() {
        final GLTFTrackSampler.Function function = (time, result) -> {
            final var angle = time * time / DURATION / DURATION;
            result[0] = Math.cos(angle);
            result[1] = Math.sin(angle);
            result[2] = 0.0;
            result[3] = 0.0;
        };

        final var track = GLTFTrackSampler.sample(function, new double[]{0.0, DURATION}, new boolean[2],
                GLTFTrackSampler.Kind.ROTATION, DURATION);

        assertTrue(track.isRotation());
        final var times = track.getTimes();
        final var values = track.getValues();
        final var expected = new double[QUATERNION];
        final var actual = new double[QUATERNION];
        final var first = new double[QUATERNION];
        final var second = new double[QUATERNION];
        var segment = 0;
        for (var i = 0; i <= SAMPLES; i++) {
            final var time = DURATION * i / SAMPLES;
            while (times[segment + 1] < time) {
                segment++;
            }
            for (var j = 0; j < QUATERNION; j++) {
                // the scalar part of the track is the last one
                first[(j + 1) % QUATERNION] = values[segment * QUATERNION + j];
                second[(j + 1) % QUATERNION] = values[(segment + 1) * QUATERNION + j];
            }
            final var fraction = (time - times[segment]) / (times[segment + 1] - times[segment]);
            Quaternion.slerp(first, 0, second, 0, fraction, actual, 0);
            function.evaluate(time, expected);
            var dot = 0.0;
            for (var j = 0; j < QUATERNION; j++) {
                dot += expected[j] * actual[j];
            }
            // twice the angle between the quaternions
            assertTrue(2.0 * Math.acos(Math.min(1.0, Math.abs(dot)))
                    <= MARGIN * GLTFTrackSampler.ROTATION_TOLERANCE + FLOAT_ERROR * QUATERNION * QUATERNION);
        }
    }

    /**
     * A function that cannot be approximated gets the largest number of subdivisions.
     */
    @Test
    void sample_whenFunctionCannotBeApproximated_limitsTheSubdivisions() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = Math.sqrt(Math.abs(
                        Math.sin(time * MAX_PARTS * DURATION))), new double[]{0.0, DURATION}, new boolean[2],
                GLTFTrackSampler.Kind.values(1), DURATION);

        assertTrue(track.getKeyframeCount() > MIN_PARTS + 1);
        assertTrue(track.getKeyframeCount() <= MAX_PARTS + 1);
    }

    /**
     * A jump gives a keyframe with the left value at the previous float time.
     */
    @Test
    void sample_whenFunctionJumps_addsTheKeyframeOfTheLeftSide() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time < 1.0 ? 0.0 : 1.0,
                new double[]{0.0, 1.0, 2.0}, new boolean[]{false, true, false},
                GLTFTrackSampler.Kind.values(1), DURATION);

        final var times = track.getTimes();
        final var values = track.getValues();
        assertEquals(Math.nextDown(1.0f), times[MIN_PARTS]);
        assertEquals(0.0f, values[MIN_PARTS]);
        assertEquals(1.0f, times[MIN_PARTS + 1]);
        assertEquals(1.0f, values[MIN_PARTS + 1]);
        assertEquals(2 * MIN_PARTS + 2, track.getKeyframeCount());
    }

    /**
     * Jumps at the start and at the end of the interval are kept.
     */
    @Test
    void sample_whenFunctionJumpsAtTheLimits_addsTheirKeyframes() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time < 1.0 || time >= 2.0 ? 0.0 : 1.0,
                new double[]{1.0, 2.0}, new boolean[]{true, true}, GLTFTrackSampler.Kind.values(1), DURATION);

        final var times = track.getTimes();
        final var values = track.getValues();
        final var last = times.length - 1;
        assertEquals(Math.nextDown(1.0f), times[0]);
        assertEquals(0.0f, values[0]);
        assertEquals(1.0f, values[1]);
        assertEquals(Math.nextDown(2.0f), times[last - 1]);
        assertEquals(1.0f, values[last - 1]);
        assertEquals(2.0f, times[last]);
        assertEquals(0.0f, values[last]);
    }

    /**
     * Only the interval from 0 to the duration is sampled.
     */
    @Test
    void sample_whenBreakpointsExceedTheInterval_cutsThem() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time,
                new double[]{-1.0, DURATION + 1.0}, new boolean[2], GLTFTrackSampler.Kind.values(1), DURATION);

        final var times = track.getTimes();
        assertEquals(0.0f, times[0]);
        assertEquals((float) DURATION, times[times.length - 1]);
    }

    /**
     * Breakpoints before 0 give a single keyframe.
     */
    @Test
    void sample_whenAllBreakpointsAreNegative_givesOneKeyframe() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = DURATION,
                new double[]{-2.0, -1.0}, new boolean[2], GLTFTrackSampler.Kind.values(1), DURATION);

        assertArrayEquals(new float[]{0.0f}, track.getTimes());
        assertArrayEquals(new float[]{(float) DURATION}, track.getValues());
    }

    /**
     * Breakpoints that are the same time as float are joined, keeping the last value.
     */
    @Test
    void sample_whenBreakpointsAreTheSameAsFloat_keepsTheLastValue() {
        final var repeated = Math.nextUp(1.0);
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time < repeated ? time : DURATION,
                new double[]{1.0, repeated}, new boolean[2], GLTFTrackSampler.Kind.values(1), DURATION);

        assertArrayEquals(new float[]{1.0f}, track.getTimes());
        assertArrayEquals(new float[]{(float) DURATION}, track.getValues());
    }

    /**
     * Arguments are validated.
     */
    @Test
    void sample_whenArgumentsAreWrong_throwsIllegalArgumentException() {
        final GLTFTrackSampler.Function function = (time, result) -> result[0] = time;
        final var breakpoints = new double[]{0.0};
        final var jumps = new boolean[1];
        final var kind = GLTFTrackSampler.Kind.values(1);

        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(null, breakpoints, jumps, kind, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, new double[0], new boolean[0], kind, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, breakpoints, new boolean[2], kind, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, breakpoints, jumps, kind, -1.0));
    }

    /**
     * Breakpoints, jumps, kind and a finite duration are required.
     */
    @Test
    void sample_whenAnArgumentIsMissingOrDurationIsInfinite_throwsIllegalArgumentException() {
        final GLTFTrackSampler.Function function = (time, result) -> result[0] = time;
        final var breakpoints = new double[]{0.0};
        final var jumps = new boolean[1];
        final var kind = GLTFTrackSampler.Kind.values(1);

        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, null, jumps, kind, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, breakpoints, null, kind, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, breakpoints, jumps, null, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.sample(function, breakpoints, jumps, kind, Double.POSITIVE_INFINITY));
    }

    /**
     * Breakpoints after the duration give a single keyframe with the value at 0.
     */
    @Test
    void sample_whenAllBreakpointsAreAfterTheDuration_givesOneKeyframe() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = DURATION,
                new double[]{DURATION + 1.0, DURATION + 2.0}, new boolean[2], GLTFTrackSampler.Kind.values(1),
                DURATION);

        assertArrayEquals(new float[]{0.0f}, track.getTimes());
    }

    /**
     * A single breakpoint inside the interval gives a single keyframe.
     */
    @Test
    void sample_whenThereIsOneBreakpoint_givesOneKeyframe() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time, new double[]{1.0},
                new boolean[1], GLTFTrackSampler.Kind.values(1), DURATION);

        assertArrayEquals(new float[]{1.0f}, track.getTimes());
        assertArrayEquals(new float[]{1.0f}, track.getValues());
    }

    /**
     * A jump at time 0 has no previous keyframe, because times cannot be negative.
     */
    @Test
    void sample_whenFunctionJumpsAtZero_doesNotAddAPreviousKeyframe() {
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = 1.0, new double[]{0.0, 1.0},
                new boolean[]{true, false}, GLTFTrackSampler.Kind.values(1), DURATION);

        assertEquals(0.0f, track.getTimes()[0]);
        assertEquals(MIN_PARTS + 1, track.getKeyframeCount());
    }

    /**
     * A jump between two times that are the same as float keeps the value of the right side.
     */
    @Test
    void sample_whenJumpIsAtTheSameFloatTime_keepsTheRightValue() {
        final var repeated = Math.nextUp(1.0);
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time < repeated ? 0.0 : 1.0,
                new double[]{1.0, repeated}, new boolean[]{false, true}, GLTFTrackSampler.Kind.values(1), DURATION);

        assertArrayEquals(new float[]{1.0f}, track.getTimes());
        assertArrayEquals(new float[]{1.0f}, track.getValues());
    }

    /**
     * An interval between consecutive float times cannot be halved.
     */
    @Test
    void sample_whenBreakpointsAreConsecutiveFloats_addsNoKeyframesBetweenThem() {
        final double next = Math.nextUp(1.0f);
        final var track = GLTFTrackSampler.sample((time, result) -> result[0] = time, new double[]{1.0, next},
                new boolean[2], GLTFTrackSampler.Kind.values(1), DURATION);

        assertArrayEquals(new float[]{1.0f, Math.nextUp(1.0f)}, track.getTimes());
    }

    /**
     * A quaternion and its negation are the same rotation, so a change of sign needs no more keyframes.
     */
    @Test
    void sample_whenQuaternionChangesSign_addsNoKeyframes() {
        final var track = GLTFTrackSampler.sample((time, result) -> {
            result[0] = time < 1.0 ? 1.0 : -1.0;
            result[1] = 0.0;
            result[2] = 0.0;
            result[3] = 0.0;
        }, new double[]{0.0, DURATION}, new boolean[2], GLTFTrackSampler.Kind.ROTATION, DURATION);

        assertEquals(MIN_PARTS + 1, track.getKeyframeCount());
    }

    /**
     * A criterion and at least one component are needed to get keyframes.
     */
    @Test
    void keyframes_whenArgumentsAreWrong_throwsIllegalArgumentException() {
        final var criterion = mock(GLTFTrackSampler.Criterion.class);
        final GLTFTrackSampler.Function function = (time, result) -> result[0] = time;
        final var breakpoints = new double[]{0.0, DURATION};
        final var jumps = new boolean[2];

        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.keyframes(function, 1, breakpoints, jumps, DURATION, null));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.keyframes(function, 0, breakpoints, jumps, DURATION, criterion));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackSampler.keyframes(null, 1, breakpoints, jumps, DURATION, criterion));
    }

    /**
     * The criterion says how many times intervals are halved.
     */
    @Test
    void keyframes_whenCriterionAcceptsEverything_halvesTheMinimumTimes() {
        final var criterion = mock(GLTFTrackSampler.Criterion.class);
        when(criterion.minimumDepth(0.0, DURATION)).thenReturn(1);
        when(criterion.isLinear(any(), any(), anyDouble(), any())).thenReturn(true);

        final var keyframes = GLTFTrackSampler.keyframes((time, result) -> result[0] = time, 1,
                new double[]{0.0, DURATION}, new boolean[2], DURATION, criterion);

        assertArrayEquals(new float[]{0.0f, (float) DURATION / 2.0f, (float) DURATION}, keyframes.times());
        assertEquals(keyframes.times().length, keyframes.values().size());
    }
}
