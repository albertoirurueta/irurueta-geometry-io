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

import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.Scene;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFTrackConverter}.
 */
class GLTFTrackConverterTest {

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Number of morph targets of the node.
     */
    private static final int WEIGHTS = 3;

    /**
     * Duration of the animations.
     */
    private static final double DURATION = 2.0;

    /**
     * Number of times where tracks are compared with their source.
     */
    private static final int SAMPLES = 400;

    /**
     * Error of exact conversions, due to floats.
     */
    private static final double EXACT = 1e-5;

    /**
     * Error of resampled conversions of values whose range is about 6.
     */
    private static final double RESAMPLED = 9e-4;

    /**
     * Error of resampled rotations in the values of the quaternions.
     */
    private static final double RESAMPLED_ROTATION = 2e-4;

    /**
     * Times of three keyframes.
     */
    private static final double[] TIMES = {0.0, 0.5, 2.0};

    /**
     * Values of three keyframes of a vector.
     */
    private static final double[] VALUES = {1.0, 2.0, 3.0, 4.0, -1.0, 0.0, 2.0, 5.0, 1.0};

    /**
     * Incoming tangents of three keyframes of a vector.
     */
    private static final double[] IN = {0.0, 0.0, 0.0, 2.0, 1.0, -1.0, 0.5, 3.0, 2.0};

    /**
     * Outgoing tangents of three keyframes of a vector.
     */
    private static final double[] OUT = {1.0, -2.0, 0.5, 3.0, 0.0, 1.0, 0.0, 0.0, 0.0};

    /**
     * Rotations whose signs are not aligned.
     */
    private static final double[] ROTATIONS = {1.0, 0.0, 0.0, 0.0, -0.8, -0.6, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0};

    /**
     * Tangents of three rotations.
     */
    private static final double[] ROTATION_TANGENTS = {
            0.1, 0.2, 0.0, 0.0, -0.3, 0.1, 0.2, 0.0, 0.0, 0.1, -0.2, 0.3};

    /**
     * Rest translation.
     */
    private static final double[] REST = {0.0, 0.0, 0.0};

    /**
     * Rest rotation.
     */
    private static final double[] REST_ROTATION = {1.0, 0.0, 0.0, 0.0};

    /**
     * A step channel keeps its keyframes.
     */
    @Test
    void convert_whenStep_keepsTheKeyframes() {
        final var sampler = sampler(AnimationChannel.step(0, AnimationChannel.Property.TRANSLATION, TIMES, VALUES));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.STEP, TIMES.length);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * A linear channel keeps its keyframes.
     */
    @Test
    void convert_whenLinear_keepsTheKeyframes() {
        final var sampler = sampler(AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION, TIMES,
                VALUES));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.LINEAR, TIMES.length);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * A cubic spline keeps its keyframes and tangents.
     */
    @Test
    void convert_whenCubicSpline_keepsTheKeyframes() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION, TIMES,
                VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, TIMES.length);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * The tangents of a Hermite channel are divided by the length of their segments.
     */
    @Test
    void convert_whenHermite_givesACubicSpline() {
        final var sampler = sampler(AnimationChannel.hermite(0, AnimationChannel.Property.TRANSLATION, TIMES,
                VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, TIMES.length);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * A B&eacute;zier channel with control times at thirds is a cubic spline.
     */
    @Test
    void convert_whenBezierWithUniformControlTimes_givesACubicSpline() {
        final var sampler = sampler(bezier(1.0 / VECTOR));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, TIMES.length);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * Any other B&eacute;zier channel is resampled within the tolerance.
     */
    @Test
    void convert_whenBezierWithOtherControlTimes_resamples() {
        final var sampler = sampler(bezier(0.1));

        final var track = convert(sampler, REST, 1);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertTrue(track.getKeyframeCount() > TIMES.length);
        assertMatches(sampler, track, REST, RESAMPLED);
    }

    /**
     * Cubic rotations are written with aligned signs.
     */
    @Test
    void convert_whenCubicRotationSignsDiffer_alignsThem() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.ROTATION, TIMES,
                ROTATIONS, ROTATION_TANGENTS, ROTATION_TANGENTS));

        final var track = convert(sampler, REST_ROTATION, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, TIMES.length);
        final var values = track.getValues();
        for (var k = 1; k < TIMES.length; k++) {
            var dot = 0.0;
            for (var i = 0; i < QUATERNION; i++) {
                dot += values[k * QUATERNION + i] * values[(k - 1) * QUATERNION + i];
            }
            assertTrue(dot >= 0.0);
        }
        assertMatches(sampler, track, REST_ROTATION, EXACT);
    }

    /**
     * Quaternions that share a norm are divided by it, together with their tangents.
     */
    @Test
    void convert_whenCubicRotationsShareANorm_dividesByIt() {
        final var values = scaled(ROTATIONS, 2.0);
        final var tangents = scaled(ROTATION_TANGENTS, 2.0);
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.ROTATION, TIMES,
                values, tangents, tangents));

        final var track = convert(sampler, REST_ROTATION, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, TIMES.length);
        assertEquals(1.0f, track.getValues()[QUATERNION - 1]);
        assertMatches(sampler, track, REST_ROTATION, EXACT);
    }

    /**
     * Quaternions of different norms are resampled.
     */
    @Test
    void convert_whenCubicRotationNormsDiffer_resamples() {
        final var values = ROTATIONS.clone();
        values[0] = 2.0;
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.ROTATION, TIMES,
                values, ROTATION_TANGENTS, ROTATION_TANGENTS));

        final var track = convert(sampler, REST_ROTATION, 1);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertMatches(sampler, track, REST_ROTATION, RESAMPLED_ROTATION);
    }

    /**
     * Partial channels with the same times are joined, and missing values keep their rest value.
     */
    @Test
    void convert_whenPartialChannelsShareTimes_joinsThem() {
        final var times = new double[]{0.0, 1.0};
        final var rest = new double[]{7.0, 8.0, 9.0};
        final var first = AnimationChannel.hermite(AnimationTarget.ofMorphWeights(0, 0, 1), times,
                new double[]{1.0, 2.0}, new double[]{0.0, 1.0}, new double[]{2.0, 0.0});
        final var last = AnimationChannel.hermite(AnimationTarget.ofMorphWeights(0, 2, 1), times,
                new double[]{3.0, 5.0}, new double[]{0.0, -1.0}, new double[]{4.0, 0.0});
        final var sampler = sampler(first, last);

        final var track = convert(sampler, rest, 2);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, times.length);
        assertArrayEquals(new float[]{1.0f, 8.0f, 3.0f, 2.0f, 8.0f, 5.0f}, track.getValues());
        assertMatches(sampler, track, rest, EXACT);
    }

    /**
     * Partial channels with different times are resampled, keeping the jumps of step channels.
     */
    @Test
    void convert_whenPartialChannelsHaveDifferentTimes_resamples() {
        final var rest = new double[]{7.0, 8.0, 9.0};
        final var first = AnimationChannel.step(AnimationTarget.ofMorphWeights(0, 0, 1), new double[]{0.0, 1.0},
                new double[]{1.0, 2.0});
        final var last = AnimationChannel.linear(AnimationTarget.ofMorphWeights(0, 2, 1), new double[]{0.0, 1.5},
                new double[]{3.0, 5.0});
        final var sampler = sampler(first, last);

        final var track = convert(sampler, rest, 2);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertMatches(sampler, track, rest, RESAMPLED);
    }

    /**
     * A linear channel gets an evaluated keyframe at each limit of the interval.
     */
    @Test
    void convert_whenLinearExceedsTheInterval_cutsIt() {
        final var sampler = sampler(AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION,
                new double[]{-1.0, 1.0, 3.0}, VALUES));

        final var track = convert(sampler, REST, 1);

        assertArrayEquals(new float[]{0.0f, 1.0f, 2.0f}, track.getTimes());
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * A cubic spline cut inside its segments is resampled.
     */
    @Test
    void convert_whenCubicSplineIsCutInsideASegment_resamples() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION,
                new double[]{-1.0, 1.0, 3.0}, VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertMatches(sampler, track, REST, RESAMPLED);
    }

    /**
     * A cubic spline cut at keyframes only loses the others.
     */
    @Test
    void convert_whenCubicSplineIsCutAtKeyframes_keepsTheTangents() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION,
                new double[]{-1.0, 0.0, 2.0}, VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, 2);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * Channels whose keyframes are all before 0 hold their last value in one keyframe.
     */
    @Test
    void convert_whenAllTimesAreNegative_givesOneKeyframe() {
        final var times = new double[]{-3.0, -2.0, -1.0};

        for (final var channel : List.of(
                AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION, times, VALUES),
                AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION, times, VALUES, IN, OUT))) {
            final var track = convert(sampler(channel), REST, 1);

            assertArrayEquals(new float[]{0.0f}, track.getTimes());
            assertArrayEquals(new float[]{2.0f, 5.0f, 1.0f}, track.getValues());
        }
    }

    /**
     * Channels whose keyframes are all after the duration hold their first value in one keyframe.
     */
    @Test
    void convert_whenAllTimesAreAfterTheDuration_givesOneKeyframe() {
        final var sampler = sampler(AnimationChannel.step(0, AnimationChannel.Property.TRANSLATION,
                new double[]{3.0, 4.0, 5.0}, VALUES));

        final var track = convert(sampler, REST, 1);

        assertEquals(GLTFTrack.Interpolation.STEP, track.getInterpolation());
        assertArrayEquals(new float[]{0.0f}, track.getTimes());
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, track.getValues());
    }

    /**
     * A cubic spline with a single keyframe is written as linear.
     */
    @Test
    void convert_whenCubicSplineHasOneKeyframe_givesLinear() {
        final var value = new double[]{1.0, 2.0, 3.0};
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION,
                new double[]{1.0}, value, value, value));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.LINEAR, 1);
    }

    /**
     * Keyframes whose times are the same as float are joined, and cubic splines that have them are resampled.
     */
    @Test
    void convert_whenTimesAreTheSameAsFloat_joinsThem() {
        final var times = new double[]{0.0, 1.0, Math.nextUp(1.0)};
        final var linear = sampler(AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION, times,
                VALUES));
        final var cubic = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION, times,
                VALUES, IN, OUT));

        final var linearTrack = convert(linear, REST, 1);
        final var cubicTrack = convert(cubic, REST, 1);

        assertArrayEquals(new float[]{0.0f, 1.0f}, linearTrack.getTimes());
        assertEquals(2.0f, linearTrack.getValues()[VECTOR]);
        assertEquals(GLTFTrack.Interpolation.LINEAR, cubicTrack.getInterpolation());
        assertEquals(1.0f, cubicTrack.getTimes()[cubicTrack.getKeyframeCount() - 1]);
    }

    /**
     * Arguments are validated.
     */
    @Test
    void convert_whenArgumentsAreWrong_throwsIllegalArgumentException() {
        final var sampler = sampler(AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION, TIMES,
                VALUES));
        final var indices = new int[]{0};

        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(null, indices, REST, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, new int[0], REST, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, indices, new double[1], DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, indices, REST, Double.NaN));
    }

    /**
     * All the arguments are required and the duration must be finite and not negative.
     */
    @Test
    void convert_whenAnArgumentIsMissingOrDurationIsOutOfRange_throwsIllegalArgumentException() {
        final var sampler = sampler(AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION, TIMES,
                VALUES));
        final var indices = new int[]{0};

        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, null, REST, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, indices, null, DURATION));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, indices, REST, -1.0));
        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrackConverter.convert(sampler, indices, REST, Double.POSITIVE_INFINITY));
    }

    /**
     * Partial channels with different interpolations are resampled.
     */
    @Test
    void convert_whenPartialChannelsHaveDifferentInterpolations_resamples() {
        final var times = new double[]{0.0, 1.0};
        final var rest = new double[]{7.0, 8.0, 9.0};
        final var sampler = sampler(
                AnimationChannel.step(AnimationTarget.ofMorphWeights(0, 0, 1), times, new double[]{1.0, 1.0}),
                AnimationChannel.linear(AnimationTarget.ofMorphWeights(0, 2, 1), times, new double[]{3.0, 5.0}));

        final var track = convert(sampler, rest, 2);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertMatches(sampler, track, rest, RESAMPLED);
    }

    /**
     * A keyframe at 0 takes the place of the one added by the cut, and one at the duration is not added again.
     */
    @Test
    void convert_whenLinearHasKeyframesAtTheLimits_doesNotRepeatThem() {
        final var sampler = sampler(AnimationChannel.linear(0, AnimationChannel.Property.TRANSLATION,
                new double[]{-1.0, 0.0, DURATION, DURATION + 1.0},
                new double[]{1.0, 2.0, 3.0, 4.0, -1.0, 0.0, 2.0, 5.0, 1.0, 0.0, 0.0, 0.0}));

        final var track = convert(sampler, REST, 1);

        assertArrayEquals(new float[]{0.0f, (float) DURATION}, track.getTimes());
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * A cubic spline that has a keyframe at the duration keeps the keyframes up to it.
     */
    @Test
    void convert_whenCubicSplineHasAKeyframeAtTheDuration_dropsTheLaterOnes() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION,
                new double[]{0.0, DURATION, DURATION + 1.0}, VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertExact(track, GLTFTrack.Interpolation.CUBICSPLINE, 2);
        assertMatches(sampler, track, REST, EXACT);
    }

    /**
     * A cubic spline that ends at 0 keeps only its last keyframe.
     */
    @Test
    void convert_whenCubicSplineEndsAtZero_givesOneKeyframe() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION,
                new double[]{-2.0, -1.0, 0.0}, VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertArrayEquals(new float[]{0.0f}, track.getTimes());
        assertArrayEquals(new float[]{2.0f, 5.0f, 1.0f}, track.getValues());
    }

    /**
     * A cubic spline that is all after the duration holds its first value.
     */
    @Test
    void convert_whenCubicSplineIsAfterTheDuration_givesOneKeyframe() {
        final var sampler = sampler(AnimationChannel.cubicSpline(0, AnimationChannel.Property.TRANSLATION,
                new double[]{3.0, 4.0, 5.0}, VALUES, IN, OUT));

        final var track = convert(sampler, REST, 1);

        assertArrayEquals(new float[]{0.0f}, track.getTimes());
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f}, track.getValues());
    }

    /**
     * A step channel that repeats a value has no jump there.
     */
    @Test
    void convert_whenStepRepeatsAValueAndIsResampled_addsNoJump() {
        final var rest = new double[]{7.0, 8.0, 9.0};
        final var sampler = sampler(
                AnimationChannel.step(AnimationTarget.ofMorphWeights(0, 0, 1), new double[]{0.0, 1.0},
                        new double[]{2.0, 2.0}),
                AnimationChannel.linear(AnimationTarget.ofMorphWeights(0, 2, 1), new double[]{0.0, DURATION},
                        new double[]{3.0, 5.0}));

        final var track = convert(sampler, rest, 2);

        for (final var time : track.getTimes()) {
            assertTrue(time != Math.nextDown(1.0f));
        }
        assertMatches(sampler, track, rest, RESAMPLED);
    }

    /**
     * A B&eacute;zier channel whose end control times are not at two thirds is resampled.
     */
    @Test
    void convert_whenOnlyEndControlTimesAreNotUniform_resamples() {
        final var times = new double[]{0.0, DURATION};
        final var sampler = sampler(AnimationChannel.bezier(0, AnimationChannel.Property.TRANSLATION, times,
                new double[]{1.0, 2.0, 3.0, 4.0, -1.0, 0.0}, new double[]{DURATION / VECTOR},
                new double[]{2.0, 2.0, 2.0}, new double[]{DURATION - 0.1}, new double[]{3.0, 0.0, 1.0}));

        final var track = convert(sampler, REST, 1);

        assertEquals(GLTFTrack.Interpolation.LINEAR, track.getInterpolation());
        assertMatches(sampler, track, REST, RESAMPLED);
    }

    /**
     * Creates a sampler of some channels of a scene with a node, which has morph targets, and a material.
     *
     * @param channels channels of the animation.
     * @return the sampler.
     */
    private static AnimationSampler sampler(final AnimationChannel... channels) {
        final var builder = new Scene.Builder();
        final var node = builder.addNode("node", Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.setNodeMorphWeights(node, new double[WEIGHTS]);
        builder.addMaterial(new Material());
        final var animation = new Animation(null, List.of(channels), DURATION);
        builder.addAnimation(animation);
        return new AnimationSampler(builder.build(), animation);
    }

    /**
     * Creates a B&eacute;zier channel of a translation.
     *
     * @param fraction fraction of each segment between its limits and the times of its control points.
     * @return the channel.
     */
    private static AnimationChannel bezier(final double fraction) {
        final var segments = TIMES.length - 1;
        final var startTimes = new double[segments];
        final var endTimes = new double[segments];
        for (var k = 0; k < segments; k++) {
            final var length = TIMES[k + 1] - TIMES[k];
            startTimes[k] = TIMES[k] + length * fraction;
            endTimes[k] = TIMES[k + 1] - length * fraction;
        }
        final var startValues = new double[]{2.0, 2.0, 2.0, 0.0, 1.0, -1.0};
        final var endValues = new double[]{3.0, 0.0, 1.0, 1.0, 2.0, 3.0};
        return AnimationChannel.bezier(0, AnimationChannel.Property.TRANSLATION, TIMES, VALUES, startTimes,
                startValues, endTimes, endValues);
    }

    /**
     * Converts the first channels of a sampler.
     *
     * @param sampler sampler.
     * @param rest    rest value of the property.
     * @param count   number of channels.
     * @return the track.
     */
    private static GLTFTrack convert(final AnimationSampler sampler, final double[] rest, final int count) {
        return GLTFTrackConverter.convert(sampler, IntStream.range(0, count).toArray(), rest, DURATION);
    }

    /**
     * Multiplies some values.
     *
     * @param values the values.
     * @param factor the factor.
     * @return a new array.
     */
    private static double[] scaled(final double[] values, final double factor) {
        final var result = values.clone();
        for (var i = 0; i < result.length; i++) {
            result[i] *= factor;
        }
        return result;
    }

    /**
     * Checks the interpolation and the number of keyframes of a track.
     *
     * @param track         the track.
     * @param interpolation expected interpolation.
     * @param keyframes     expected number of keyframes.
     */
    private static void assertExact(final GLTFTrack track, final GLTFTrack.Interpolation interpolation,
                                    final int keyframes) {
        assertEquals(interpolation, track.getInterpolation());
        assertEquals(keyframes, track.getKeyframeCount());
    }

    /**
     * Reads a track as the reader does and compares it with its source at many times of the interval.
     *
     * @param sampler sampler of the source channels.
     * @param track   the track.
     * @param rest    rest value of the property.
     * @param error   largest accepted difference.
     */
    private static void assertMatches(final AnimationSampler sampler, final GLTFTrack track, final double[] rest,
                                      final double error) {
        final var channels = sampler.getAnimation().getChannels();
        final var property = channels.getFirst().getProperty();
        final var actual = sampler(read(track, property));
        final var expectedValues = new double[rest.length];
        final var actualValues = new double[rest.length];
        for (var i = 0; i <= SAMPLES; i++) {
            final var time = DURATION * i / SAMPLES;
            System.arraycopy(rest, 0, expectedValues, 0, rest.length);
            for (var c = 0; c < channels.size(); c++) {
                sampler.sampleChannel(c, time, expectedValues, channels.get(c).getTarget().getFirstComponent());
            }
            actual.sampleChannel(0, time, actualValues, 0);
            if (property == AnimationChannel.Property.ROTATION && expectedValues[0] * actualValues[0]
                    + expectedValues[1] * actualValues[1] + expectedValues[2] * actualValues[2]
                    + expectedValues[VECTOR] * actualValues[VECTOR] < 0.0) {
                for (var j = 0; j < QUATERNION; j++) {
                    actualValues[j] = -actualValues[j];
                }
            }
            assertArrayEquals(expectedValues, actualValues, error, "time " + time);
        }
    }

    /**
     * Creates the channel that the reader creates from a track.
     *
     * @param track    the track.
     * @param property animated property.
     * @return the channel.
     */
    private static AnimationChannel read(final GLTFTrack track, final AnimationChannel.Property property) {
        final var floatTimes = track.getTimes();
        final var times = IntStream.range(0, floatTimes.length).mapToDouble(i -> floatTimes[i]).toArray();
        final var values = read(track.getValues(), track.isRotation());
        return switch (track.getInterpolation()) {
            case STEP -> AnimationChannel.step(0, property, times, values);
            case LINEAR -> AnimationChannel.linear(0, property, times, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(0, property, times, values,
                    read(track.getInTangents(), track.isRotation()),
                    read(track.getOutTangents(), track.isRotation()));
        };
    }

    /**
     * Converts values of a track into those of the model.
     *
     * @param values   values of the track.
     * @param rotation whether they are quaternions, whose scalar part goes first in the model.
     * @return values of the model.
     */
    private static double[] read(final float[] values, final boolean rotation) {
        final var result = new double[values.length];
        for (var i = 0; i < values.length; i++) {
            final var position = rotation ? i - i % QUATERNION + (i % QUATERNION + 1) % QUATERNION : i;
            result[position] = values[i];
        }
        return result;
    }
}
