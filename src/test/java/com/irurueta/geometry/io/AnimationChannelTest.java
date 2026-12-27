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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.irurueta.geometry.io.AnimationChannel.Interpolation;
import com.irurueta.geometry.io.AnimationChannel.Property;
import com.irurueta.geometry.io.AnimationChannel.TargetType;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests of {@link AnimationChannel}.
 */
class AnimationChannelTest {

    /**
     * Tolerance of the evaluated values.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Index of the animated node.
     */
    private static final int NODE = 2;

    /**
     * Times of two keyframes.
     */
    private static final double[] TIMES = {1.0, 3.0};

    /**
     * Values of two translations.
     */
    private static final double[] VALUES = {0.0, 0.0, 0.0, 2.0, 4.0, 6.0};

    /**
     * Value of the first translation.
     */
    private static final double[] FIRST = {0.0, 0.0, 0.0};

    /**
     * Value of the last translation.
     */
    private static final double[] LAST = {2.0, 4.0, 6.0};

    /**
     * Time between the two keyframes of {@link #TIMES}.
     */
    private static final double MIDDLE_TIME = 2.0;

    /**
     * Incoming tangents per second of {@link #VALUES}.
     */
    private static final double[] IN_TANGENTS = {0.0, 0.0, 0.0, 0.0, 4.0, 0.0};

    /**
     * Outgoing tangents per second of {@link #VALUES}.
     */
    private static final double[] OUT_TANGENTS = {1.0, 0.0, 0.0, 0.0, 0.0, 0.0};

    /**
     * Value of the cubic spline of {@link #VALUES} at {@link #MIDDLE_TIME}, computed by hand.
     */
    private static final double[] CUBIC_MIDDLE = {1.25, 1.0, 3.0};

    /**
     * Times of the keyframes of the B&eacute;zier curve.
     */
    private static final double[] BEZIER_TIMES = {0.0, 3.0};

    /**
     * Values of the keyframes of the B&eacute;zier curve.
     */
    private static final double[] BEZIER_VALUES = {0.0, 0.0, 0.0, 3.0, 3.0, 3.0};

    /**
     * Control time of the first control point, a third of the segment.
     */
    private static final double[] START_CONTROL_TIMES = {1.0};

    /**
     * Control time of the second control point, two thirds of the segment.
     */
    private static final double[] END_CONTROL_TIMES = {2.0};

    /**
     * Values of the first control point.
     */
    private static final double[] START_CONTROL_VALUES = {0.0, 3.0, 1.0};

    /**
     * Values of the second control point.
     */
    private static final double[] END_CONTROL_VALUES = {0.0, 3.0, 2.0};

    /**
     * Value of the B&eacute;zier curve at the middle of its segment, computed by hand.
     */
    private static final double[] BEZIER_MIDDLE = {0.375, 2.625, 1.5};

    /**
     * Time at the middle of the B&eacute;zier segment.
     */
    private static final double BEZIER_MIDDLE_TIME = 1.5;

    /**
     * Identity quaternion.
     */
    private static final double[] IDENTITY = {1.0, 0.0, 0.0, 0.0};

    /**
     * Quaternion of a rotation of 90 degrees around the z axis.
     */
    private static final double[] QUARTER_TURN = {Math.cos(Math.PI / 4.0), 0.0, 0.0, Math.sin(Math.PI / 4.0)};

    /**
     * Quaternion of a rotation of 45 degrees around the z axis.
     */
    private static final double[] EIGHTH_TURN = {Math.cos(Math.PI / 8.0), 0.0, 0.0, Math.sin(Math.PI / 8.0)};

    /**
     * Length of an array with room around the values.
     */
    private static final int PADDED_LENGTH = 7;

    /**
     * Offset in the padded array.
     */
    private static final int OFFSET = 2;

    /**
     * Value that fills the padded array.
     */
    private static final double PADDING = -7.0;

    /**
     * The getters return the definition of a linear channel, without tangents or control points.
     */
    @Test
    void getters_whenChannelIsLinear_returnItsDefinition() {
        final var channel = AnimationChannel.linear(NODE, Property.TRANSLATION, TIMES, VALUES);

        assertEquals(TargetType.NODE, channel.getTargetType());
        assertEquals(NODE, channel.getTargetIndex());
        assertEquals(Property.TRANSLATION, channel.getProperty());
        assertEquals(Interpolation.LINEAR, channel.getInterpolation());
        assertEquals(TIMES.length, channel.getKeyframeCount());
        assertEquals(TIMES[0], channel.getFirstTime());
        assertEquals(TIMES[1], channel.getLastTime());
        assertArrayEquals(TIMES, channel.getTimes());
        assertArrayEquals(VALUES, channel.getValues());
        assertNull(channel.getInTangents());
        assertNull(channel.getOutTangents());
        assertNull(channel.getStartControlTimes());
        assertNull(channel.getStartControlValues());
        assertNull(channel.getEndControlTimes());
        assertNull(channel.getEndControlValues());
    }

    /**
     * Rotations have 4 values and the other properties 3.
     *
     * @param property property.
     */
    @ParameterizedTest
    @EnumSource(Property.class)
    void getComponentCount_whenPropertyIsAny_returnsItsNumberOfValues(final Property property) {
        final var expected = property == Property.ROTATION ? IDENTITY.length : FIRST.length;

        assertEquals(expected, property.getComponentCount());
    }

    /**
     * Changing the given or returned arrays does not change the keyframes and tangents.
     */
    @Test
    void getTimes_whenInputAndOutputArraysAreChanged_keepsTheKeyframes() {
        final var times = TIMES.clone();
        final var values = VALUES.clone();
        final var in = IN_TANGENTS.clone();
        final var out = OUT_TANGENTS.clone();
        final var channel = AnimationChannel.hermite(NODE, Property.SCALE, times, values, in, out);

        times[0] = PADDING;
        values[0] = PADDING;
        in[0] = PADDING;
        out[0] = PADDING;
        channel.getTimes()[0] = PADDING;
        channel.getValues()[0] = PADDING;
        channel.getInTangents()[0] = PADDING;
        channel.getOutTangents()[0] = PADDING;

        assertArrayEquals(TIMES, channel.getTimes());
        assertArrayEquals(VALUES, channel.getValues());
        assertArrayEquals(IN_TANGENTS, channel.getInTangents());
        assertArrayEquals(OUT_TANGENTS, channel.getOutTangents());
        assertEquals(TIMES[0], channel.getFirstTime());
    }

    /**
     * Changing the given or returned arrays does not change the control points.
     */
    @Test
    void getStartControlTimes_whenInputAndOutputArraysAreChanged_keepsTheControlPoints() {
        final var startTimes = START_CONTROL_TIMES.clone();
        final var startValues = START_CONTROL_VALUES.clone();
        final var endTimes = END_CONTROL_TIMES.clone();
        final var endValues = END_CONTROL_VALUES.clone();
        final var channel = AnimationChannel.bezier(NODE, Property.TRANSLATION, BEZIER_TIMES, BEZIER_VALUES,
                startTimes, startValues, endTimes, endValues);

        startTimes[0] = PADDING;
        startValues[0] = PADDING;
        endTimes[0] = PADDING;
        endValues[0] = PADDING;
        channel.getStartControlTimes()[0] = PADDING;
        channel.getStartControlValues()[0] = PADDING;
        channel.getEndControlTimes()[0] = PADDING;
        channel.getEndControlValues()[0] = PADDING;

        assertArrayEquals(START_CONTROL_TIMES, channel.getStartControlTimes());
        assertArrayEquals(START_CONTROL_VALUES, channel.getStartControlValues());
        assertArrayEquals(END_CONTROL_TIMES, channel.getEndControlTimes());
        assertArrayEquals(END_CONTROL_VALUES, channel.getEndControlValues());
    }

    /**
     * A step channel holds each value until the next keyframe.
     */
    @Test
    void evaluate_whenInterpolationIsStep_holdsEachValue() {
        final var channel = AnimationChannel.step(NODE, Property.TRANSLATION, TIMES, VALUES);

        assertHeldEnds(channel, TIMES, FIRST, LAST);
        assertValue(FIRST, channel, MIDDLE_TIME);
    }

    /**
     * A linear channel gives the middle value between two keyframes.
     */
    @Test
    void evaluate_whenInterpolationIsLinear_interpolatesLinearly() {
        final var channel = AnimationChannel.linear(NODE, Property.TRANSLATION, TIMES, VALUES);

        assertHeldEnds(channel, TIMES, FIRST, LAST);
        assertValue(new double[]{1.0, 2.0, 3.0}, channel, MIDDLE_TIME);
    }

    /**
     * A cubic spline uses its tangents per second.
     */
    @Test
    void evaluate_whenInterpolationIsCubicSpline_followsTheTangentsPerSecond() {
        final var channel = AnimationChannel.cubicSpline(NODE, Property.TRANSLATION, TIMES, VALUES, IN_TANGENTS,
                OUT_TANGENTS);

        assertEquals(Interpolation.CUBICSPLINE, channel.getInterpolation());
        assertHeldEnds(channel, TIMES, FIRST, LAST);
        assertValue(CUBIC_MIDDLE, channel, MIDDLE_TIME);
    }

    /**
     * A Hermite channel uses its tangents per segment.
     */
    @Test
    void evaluate_whenInterpolationIsHermite_followsTheTangentsPerSegment() {
        // the segment lasts 2 seconds, hence tangents per segment are twice the tangents per second
        final var channel = AnimationChannel.hermite(NODE, Property.TRANSLATION, TIMES, VALUES,
                new double[]{0.0, 0.0, 0.0, 0.0, 8.0, 0.0}, new double[]{2.0, 0.0, 0.0, 0.0, 0.0, 0.0});

        assertEquals(Interpolation.HERMITE, channel.getInterpolation());
        assertHeldEnds(channel, TIMES, FIRST, LAST);
        assertValue(CUBIC_MIDDLE, channel, MIDDLE_TIME);
    }

    /**
     * Equivalent Hermite and cubic spline tangents agree with segments of different lengths.
     */
    @Test
    void evaluate_whenHermiteAndCubicSplineTangentsAreEquivalent_givesTheSameValues() {
        final var times = new double[]{0.0, 2.0, 7.0};
        final var values = new double[]{0.0, 1.0, 2.0, 3.0, -1.0, 0.0, 5.0, 2.0, 1.0};
        final var inPerSecond = new double[]{1.0, 2.0, 3.0, -1.0, 0.5, 2.0, 0.25, -2.0, 1.0};
        final var outPerSecond = new double[]{-2.0, 1.0, 0.0, 3.0, 1.0, -1.0, 4.0, 1.0, 2.0};
        final var inPerSegment = new double[]{9.0, 9.0, 9.0, -2.0, 1.0, 4.0, 1.25, -10.0, 5.0};
        final var outPerSegment = new double[]{-4.0, 2.0, 0.0, 15.0, 5.0, -5.0, 9.0, 9.0, 9.0};
        final var expected = AnimationChannel.cubicSpline(NODE, Property.TRANSLATION, times, values, inPerSecond,
                outPerSecond).createEvaluator();
        final var actual = AnimationChannel.hermite(NODE, Property.TRANSLATION, times, values, inPerSegment,
                outPerSegment).createEvaluator();
        final var expectedValue = new double[FIRST.length];
        final var actualValue = new double[FIRST.length];

        for (final var time : new double[]{0.0, 0.3, 1.0, 1.9, 2.0, 3.5, 6.0, 7.0}) {
            expected.evaluate(time, expectedValue, 0);
            actual.evaluate(time, actualValue, 0);

            assertArrayEquals(expectedValue, actualValue, TOLERANCE);
        }
    }

    /**
     * A B&eacute;zier channel with shared control times follows its curve.
     */
    @Test
    void evaluate_whenInterpolationIsBezierWithSharedTimes_followsTheCurve() {
        final var channel = AnimationChannel.bezier(NODE, Property.TRANSLATION, BEZIER_TIMES, BEZIER_VALUES,
                START_CONTROL_TIMES, START_CONTROL_VALUES, END_CONTROL_TIMES, END_CONTROL_VALUES);

        assertEquals(Interpolation.BEZIER, channel.getInterpolation());
        assertHeldEnds(channel, BEZIER_TIMES, FIRST, new double[]{3.0, 3.0, 3.0});
        assertValue(BEZIER_MIDDLE, channel, BEZIER_MIDDLE_TIME);
    }

    /**
     * A B&eacute;zier channel with control times per component follows its curve.
     */
    @Test
    void evaluate_whenBezierHasTimesPerComponent_followsTheCurve() {
        final var channel = AnimationChannel.bezier(NODE, Property.TRANSLATION, BEZIER_TIMES, BEZIER_VALUES,
                new double[]{1.0, 1.0, 1.0}, START_CONTROL_VALUES, new double[]{2.0, 2.0, 2.0},
                END_CONTROL_VALUES);

        assertValue(BEZIER_MIDDLE, channel, BEZIER_MIDDLE_TIME);
    }

    /**
     * A channel with one keyframe is constant.
     *
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void evaluate_whenThereIsOneKeyframe_returnsItsValue(final Interpolation interpolation) {
        final var times = new double[]{1.0};
        final var none = new double[0];
        final var channel = switch (interpolation) {
            case STEP -> AnimationChannel.step(NODE, Property.TRANSLATION, times, LAST);
            case LINEAR -> AnimationChannel.linear(NODE, Property.TRANSLATION, times, LAST);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(NODE, Property.TRANSLATION, times, LAST, LAST, LAST);
            case HERMITE -> AnimationChannel.hermite(NODE, Property.TRANSLATION, times, LAST, LAST, LAST);
            case BEZIER -> AnimationChannel.bezier(NODE, Property.TRANSLATION, times, LAST, none, none, none, none);
        };

        assertHeldEnds(channel, times, LAST, LAST);
    }

    /**
     * Rotations are interpolated spherically and their ends are held.
     */
    @Test
    void evaluate_whenRotationIsLinear_interpolatesSpherically() {
        final var values = new double[]{1.0, 0.0, 0.0, 0.0,
                QUARTER_TURN[0], QUARTER_TURN[1], QUARTER_TURN[2], QUARTER_TURN[3]};
        final var channel = AnimationChannel.linear(NODE, Property.ROTATION, TIMES, values);

        assertValue(IDENTITY, channel, TIMES[0]);
        assertValue(EIGHTH_TURN, channel, MIDDLE_TIME);
        assertValue(QUARTER_TURN, channel, TIMES[1]);
        assertValue(IDENTITY, channel, Double.NEGATIVE_INFINITY);
        assertValue(QUARTER_TURN, channel, Double.POSITIVE_INFINITY);
    }

    /**
     * A rotation going from q to -q does not turn, and its values are kept as given.
     *
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void evaluate_whenRotationGoesToItsOpposite_doesNotTurn(final Interpolation interpolation) {
        final var values = new double[]{QUARTER_TURN[0], 0.0, 0.0, QUARTER_TURN[3],
                -QUARTER_TURN[0], 0.0, 0.0, -QUARTER_TURN[3]};
        final var tangents = new double[values.length];
        final var startControl = new double[]{QUARTER_TURN[0], 0.0, 0.0, QUARTER_TURN[3]};
        final var endControl = new double[]{-QUARTER_TURN[0], 0.0, 0.0, -QUARTER_TURN[3]};
        final var channel = switch (interpolation) {
            case STEP -> AnimationChannel.step(NODE, Property.ROTATION, BEZIER_TIMES, values);
            case LINEAR -> AnimationChannel.linear(NODE, Property.ROTATION, BEZIER_TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(NODE, Property.ROTATION, BEZIER_TIMES, values,
                    tangents, tangents);
            case HERMITE -> AnimationChannel.hermite(NODE, Property.ROTATION, BEZIER_TIMES, values, tangents,
                    tangents);
            case BEZIER -> AnimationChannel.bezier(NODE, Property.ROTATION, BEZIER_TIMES, values,
                    START_CONTROL_TIMES, startControl, END_CONTROL_TIMES, endControl);
        };

        for (final var time : new double[]{0.0, 1.0, BEZIER_MIDDLE_TIME, 2.0, 3.0}) {
            assertValue(QUARTER_TURN, channel, time);
        }
        assertArrayEquals(values, channel.getValues());
    }

    /**
     * A translation is written at the offset, leaving the rest of the array.
     */
    @Test
    void evaluate_whenOffsetIsGiven_writesOnlyTheTranslation() {
        final var channel = AnimationChannel.linear(NODE, Property.TRANSLATION, TIMES, VALUES);
        final var result = paddedArray();

        channel.createEvaluator().evaluate(MIDDLE_TIME, result, OFFSET);

        assertArrayEquals(new double[]{PADDING, PADDING, 1.0, 2.0, 3.0, PADDING, PADDING}, result, TOLERANCE);
    }

    /**
     * A rotation is written at the offset, leaving the rest of the array.
     */
    @Test
    void evaluate_whenOffsetIsGiven_writesOnlyTheRotation() {
        final var channel = AnimationChannel.step(NODE, Property.ROTATION, new double[]{0.0}, IDENTITY);
        final var result = paddedArray();

        channel.createEvaluator().evaluate(0.0, result, OFFSET);

        assertArrayEquals(new double[]{PADDING, PADDING, 1.0, 0.0, 0.0, 0.0, PADDING}, result, TOLERANCE);
    }

    /**
     * Nothing is written when a rotation does not fit.
     */
    @Test
    void evaluate_whenRotationDoesNotFit_throwsIndexOutOfBoundsException() {
        final var channel = AnimationChannel.step(NODE, Property.ROTATION, new double[]{0.0}, IDENTITY);
        final var evaluator = channel.createEvaluator();
        final var result = paddedArray();
        final var offset = PADDED_LENGTH - 1;

        assertThrows(IndexOutOfBoundsException.class, () -> evaluator.evaluate(0.0, result, offset));
        assertArrayEquals(paddedArray(), result);
    }

    /**
     * A time that is NaN is rejected.
     */
    @Test
    void evaluate_whenTimeIsNaN_throwsIllegalArgumentException() {
        final var evaluator = AnimationChannel.linear(NODE, Property.TRANSLATION, TIMES, VALUES).createEvaluator();
        final var result = new double[FIRST.length];

        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(Double.NaN, result, 0));
    }

    /**
     * Every invalid argument of the factories is rejected.
     *
     * @param factory call with an invalid argument.
     */
    @ParameterizedTest
    @MethodSource("invalidArguments")
    void factory_whenArgumentIsInvalid_throwsIllegalArgumentException(final Executable factory) {
        assertThrows(IllegalArgumentException.class, factory);
    }

    /**
     * Calls of the factories with an invalid argument.
     *
     * @return the calls.
     */
    private static Stream<Arguments> invalidArguments() {
        final var p = Property.TRANSLATION;
        final var zero = new double[VALUES.length];
        final var shortArray = new double[FIRST.length];
        final var nan = new double[]{0.0, 0.0, 0.0, 0.0, 0.0, Double.NaN};
        final var infiniteTime = new double[]{Double.POSITIVE_INFINITY};
        final var decreasing = new double[]{3.0, 1.0};
        final var repeated = new double[]{1.0, 1.0};
        final var none = new double[0];
        final var huge = new double[]{1e300, 0.0, 0.0, 0.0, 0.0, 0.0};
        final var tiny = new double[]{0.0, 1e-300};
        final var st = START_CONTROL_TIMES;
        final var sv = START_CONTROL_VALUES;
        final var et = END_CONTROL_TIMES;
        final var ev = END_CONTROL_VALUES;
        return Stream.<Executable>of(
                () -> AnimationChannel.step(-1, p, TIMES, VALUES),
                () -> AnimationChannel.step(NODE, null, TIMES, VALUES),
                () -> AnimationChannel.step(NODE, p, null, VALUES),
                () -> AnimationChannel.step(NODE, p, TIMES, null),
                () -> AnimationChannel.step(NODE, p, none, none),
                () -> AnimationChannel.step(NODE, p, decreasing, VALUES),
                () -> AnimationChannel.linear(NODE, p, repeated, VALUES),
                () -> AnimationChannel.linear(NODE, p, infiniteTime, FIRST),
                () -> AnimationChannel.linear(NODE, p, TIMES, shortArray),
                () -> AnimationChannel.linear(NODE, p, TIMES, nan),
                () -> AnimationChannel.linear(NODE, Property.ROTATION, new double[]{0.0},
                        new double[IDENTITY.length]),
                () -> AnimationChannel.cubicSpline(NODE, p, TIMES, VALUES, null, zero),
                () -> AnimationChannel.cubicSpline(NODE, p, TIMES, VALUES, zero, null),
                () -> AnimationChannel.cubicSpline(NODE, p, TIMES, VALUES, nan, zero),
                () -> AnimationChannel.cubicSpline(NODE, p, TIMES, VALUES, zero, nan),
                () -> AnimationChannel.cubicSpline(NODE, p, TIMES, VALUES, shortArray, zero),
                () -> AnimationChannel.cubicSpline(NODE, p, TIMES, VALUES, zero, shortArray),
                () -> AnimationChannel.hermite(NODE, p, TIMES, VALUES, null, zero),
                () -> AnimationChannel.hermite(NODE, p, TIMES, VALUES, zero, null),
                () -> AnimationChannel.hermite(NODE, p, TIMES, VALUES, nan, zero),
                () -> AnimationChannel.hermite(NODE, p, TIMES, VALUES, zero, nan),
                () -> AnimationChannel.hermite(NODE, p, TIMES, VALUES, shortArray, zero),
                () -> AnimationChannel.hermite(NODE, p, TIMES, VALUES, zero, shortArray),
                () -> AnimationChannel.hermite(NODE, p, repeated, VALUES, zero, zero),
                () -> AnimationChannel.hermite(NODE, p, tiny, VALUES, zero, huge),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, null, sv, et, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, null, et, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, sv, null, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, sv, et, null),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, infiniteTime, sv, et, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st,
                        new double[]{0.0, Double.NaN, 0.0}, et, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, sv, infiniteTime, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, sv, et,
                        new double[]{0.0, Double.NaN, 0.0}),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, sv, none, ev),
                () -> AnimationChannel.bezier(NODE, p, BEZIER_TIMES, BEZIER_VALUES, st, none, et, ev)
        ).map(Arguments::of);
    }

    /**
     * Creates an array filled with {@link #PADDING}.
     *
     * @return the array.
     */
    private static double[] paddedArray() {
        return new double[]{PADDING, PADDING, PADDING, PADDING, PADDING, PADDING, PADDING};
    }

    /**
     * Checks the values at the keyframes and out of their range.
     *
     * @param channel channel to evaluate.
     * @param times   times of its keyframes.
     * @param first   value of its first keyframe.
     * @param last    value of its last keyframe.
     */
    private static void assertHeldEnds(final AnimationChannel channel, final double[] times, final double[] first,
                                       final double[] last) {
        final var start = times[0];
        final var end = times[times.length - 1];
        assertValue(first, channel, start);
        assertValue(first, channel, start - 1.0);
        assertValue(first, channel, Double.NEGATIVE_INFINITY);
        assertValue(last, channel, end);
        assertValue(last, channel, end + 1.0);
        assertValue(last, channel, Double.POSITIVE_INFINITY);
    }

    /**
     * Checks the value of a channel at a time, using a new evaluator.
     *
     * @param expected expected value.
     * @param channel  channel to evaluate.
     * @param time     time in seconds.
     */
    private static void assertValue(final double[] expected, final AnimationChannel channel, final double time) {
        final var result = new double[expected.length];
        channel.createEvaluator().evaluate(time, result, 0);
        assertArrayEquals(expected, result, TOLERANCE);
    }
}
