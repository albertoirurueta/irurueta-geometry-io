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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.irurueta.geometry.io.AnimationChannel.Interpolation;
import com.irurueta.geometry.io.AnimationChannel.Property;
import com.irurueta.geometry.io.AnimationChannel.TargetType;
import java.util.Arrays;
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
     * Index of another node.
     */
    private static final int OTHER_NODE = 7;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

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
     * Number of values of a scalar property.
     */
    private static final int SCALAR_LENGTH = 1;

    /**
     * Number of values of a translation, a scale or a colour without opacity.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a rotation or a colour with opacity.
     */
    private static final int FOUR_LENGTH = 4;

    /**
     * First value of each component of the keyframes of the channels of any number of values.
     */
    private static final double START_VALUE = 0.25;

    /**
     * Last value of each component of the keyframes of the channels of any number of values.
     */
    private static final double END_VALUE = 2.25;

    /**
     * Value in the middle of a linear interpolation between {@link #START_VALUE} and {@link #END_VALUE}.
     */
    private static final double HALF_VALUE = 1.25;

    /**
     * Values of two keyframes of a visibility.
     */
    private static final double[] VISIBILITIES = {1.0, 0.0};

    /**
     * A visibility that is neither 0 nor 1.
     */
    private static final double HALF_VISIBLE = 0.5;

    /**
     * Numbers of morph targets of the tested channels of weights: one and several, more than a quaternion has.
     */
    private static final int SEVERAL_TARGETS = 7;

    /**
     * Number of values that is not a multiple of the number of keyframes of {@link #TIMES}.
     */
    private static final int ODD_LENGTH = 3;

    /**
     * Number of weights animated by a channel of some of them.
     */
    private static final int PARTIAL_WEIGHTS = 2;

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
     * Rotations have 4 values, and translations and scales 3.
     *
     * @param property property.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, names = {"TRANSLATION", "ROTATION", "SCALE"})
    void getComponentCount_whenPropertyIsAny_returnsItsNumberOfValues(final Property property) {
        final var expected = property == Property.ROTATION ? IDENTITY.length : FIRST.length;

        assertEquals(expected, property.getComponentCount());
    }

    /**
     * Every property has its number of values and its type of target.
     *
     * @param property   property.
     * @param targetType expected type of target.
     * @param count      expected number of values.
     */
    @ParameterizedTest
    @MethodSource("properties")
    void getTargetType_whenPropertyIsAny_returnsItsTargetAndNumberOfValues(
            final Property property, final TargetType targetType, final int count) {
        assertEquals(targetType, property.getTargetType());
        assertEquals(count, property.getComponentCount());
    }

    /**
     * The cases of {@link #getTargetType_whenPropertyIsAny_returnsItsTargetAndNumberOfValues} include every property.
     */
    @Test
    void getTargetType_whenCasesAreCounted_coverEveryProperty() {
        assertEquals(Property.values().length, properties().count());
    }

    /**
     * The type of the target of a channel is the one of its property.
     *
     * @param property property.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, mode = EnumSource.Mode.EXCLUDE, names = {"MORPH_WEIGHTS", "OPERATION"})
    void getTargetType_whenChannelAnimatesAProperty_returnsTheTargetOfTheProperty(final Property property) {
        // a zero quaternion is not valid
        final var values = property == Property.ROTATION ? IDENTITY : new double[property.getComponentCount()];

        final var channel = AnimationChannel.step(NODE, property, new double[]{0.0}, values);

        assertEquals(property.getTargetType(), channel.getTargetType());
    }

    /**
     * Channels of 1, 3 and 4 values interpolate each value on its own with every interpolation.
     *
     * @param property      property.
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @MethodSource("componentCountsAndInterpolations")
    void evaluate_whenPropertyHasAnyNumberOfValues_interpolatesEveryValue(
            final Property property, final Interpolation interpolation) {
        final var count = property.getComponentCount();
        final var values = twoKeyframes(count, START_VALUE, END_VALUE);
        // tangents and control points of a straight line
        final var perSecond = filled(2 * count, (END_VALUE - START_VALUE) / (TIMES[1] - TIMES[0]));
        final var perSegment = filled(2 * count, END_VALUE - START_VALUE);
        final var third = (END_VALUE - START_VALUE) / VECTOR_LENGTH;
        final var channel = switch (interpolation) {
            case STEP -> AnimationChannel.step(NODE, property, TIMES, values);
            case LINEAR -> AnimationChannel.linear(NODE, property, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(NODE, property, TIMES, values, perSecond, perSecond);
            case HERMITE -> AnimationChannel.hermite(NODE, property, TIMES, values, perSegment, perSegment);
            case BEZIER -> AnimationChannel.bezier(NODE, property, TIMES, values,
                    new double[]{TIMES[0] + (TIMES[1] - TIMES[0]) / VECTOR_LENGTH},
                    filled(count, START_VALUE + third),
                    new double[]{TIMES[1] - (TIMES[1] - TIMES[0]) / VECTOR_LENGTH},
                    filled(count, END_VALUE - third));
        };
        final var middle = interpolation == Interpolation.STEP ? START_VALUE : HALF_VALUE;

        assertHeldEnds(channel, TIMES, filled(count, START_VALUE), filled(count, END_VALUE));
        assertValue(filled(count, middle), channel, MIDDLE_TIME);
    }

    /**
     * A base colour is not treated as a quaternion, so it is neither normalised nor has its sign changed.
     */
    @Test
    void evaluate_whenPropertyIsABaseColor_doesNotNormalizeIt() {
        final var first = new double[]{2.0, 2.0, 2.0, 2.0};
        final var last = new double[]{-2.0, -2.0, -2.0, -2.0};
        final var channel = AnimationChannel.linear(NODE, Property.BASE_COLOR, TIMES,
                new double[]{2.0, 2.0, 2.0, 2.0, -2.0, -2.0, -2.0, -2.0});

        assertValue(first, channel, TIMES[0]);
        assertValue(new double[FOUR_LENGTH], channel, MIDDLE_TIME);
        assertValue(last, channel, TIMES[1]);
    }

    /**
     * A value of one component is written at the offset, leaving the rest of the array.
     */
    @Test
    void evaluate_whenOffsetIsGiven_writesOnlyTheScalar() {
        final var channel = AnimationChannel.step(NODE, Property.NEAR, new double[]{0.0},
                new double[]{END_VALUE});
        final var result = paddedArray();

        channel.createEvaluator().evaluate(0.0, result, OFFSET);

        assertArrayEquals(new double[]{PADDING, PADDING, END_VALUE, PADDING, PADDING, PADDING, PADDING}, result,
                TOLERANCE);
    }

    /**
     * A visibility is held until the next keyframe.
     */
    @Test
    void evaluate_whenPropertyIsAVisibility_holdsEachValue() {
        final var channel = AnimationChannel.step(NODE, Property.VISIBILITY, TIMES, VISIBILITIES);

        assertHeldEnds(channel, TIMES, new double[]{1.0}, new double[]{0.0});
        assertValue(new double[]{1.0}, channel, MIDDLE_TIME);
    }

    /**
     * A visibility that is not 0 or 1 is rejected.
     */
    @Test
    void step_whenVisibilityIsNotZeroNorOne_throwsIllegalArgumentException() {
        final var values = new double[]{1.0, HALF_VISIBLE};

        assertThrows(IllegalArgumentException.class,
                () -> AnimationChannel.step(NODE, Property.VISIBILITY, TIMES, values));
    }

    /**
     * A visibility cannot be interpolated.
     *
     * @param interpolation interpolation other than step.
     */
    @ParameterizedTest
    @EnumSource(value = Interpolation.class, mode = EnumSource.Mode.EXCLUDE, names = "STEP")
    void factory_whenVisibilityIsNotStep_throwsIllegalArgumentException(final Interpolation interpolation) {
        final var property = Property.VISIBILITY;
        final var zeros = new double[VISIBILITIES.length];
        final Executable factory = switch (interpolation) {
            case STEP -> throw new IllegalStateException("step is valid");
            case LINEAR -> () -> AnimationChannel.linear(NODE, property, TIMES, VISIBILITIES);
            case CUBICSPLINE -> () -> AnimationChannel.cubicSpline(NODE, property, TIMES, VISIBILITIES, zeros, zeros);
            case HERMITE -> () -> AnimationChannel.hermite(NODE, property, TIMES, VISIBILITIES, zeros, zeros);
            case BEZIER -> () -> AnimationChannel.bezier(NODE, property, TIMES, VISIBILITIES, START_CONTROL_TIMES,
                    new double[SCALAR_LENGTH], END_CONTROL_TIMES, new double[SCALAR_LENGTH]);
        };

        assertThrows(IllegalArgumentException.class, factory);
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
     * A channel of a property other than morph weights has the number of values of its property.
     *
     * @param property property.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, mode = EnumSource.Mode.EXCLUDE, names = {"MORPH_WEIGHTS", "OPERATION"})
    void getComponentCount_whenChannelIsNotOfMorphWeights_returnsThatOfTheProperty(final Property property) {
        final var values = property == Property.ROTATION ? IDENTITY : new double[property.getComponentCount()];

        final var channel = AnimationChannel.step(NODE, property, new double[]{0.0}, values);

        assertEquals(property.getComponentCount(), channel.getComponentCount());
    }

    /**
     * A channel of morph weights has one value per target, and every interpolation interpolates each one on its own.
     *
     * @param targets       number of morph targets.
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @MethodSource("targetCountsAndInterpolations")
    void evaluate_whenChannelIsOfMorphWeights_interpolatesEveryWeight(
            final int targets, final Interpolation interpolation) {
        final var values = twoKeyframes(targets, START_VALUE, END_VALUE);
        // tangents and control points of a straight line
        final var perSecond = filled(2 * targets, (END_VALUE - START_VALUE) / (TIMES[1] - TIMES[0]));
        final var perSegment = filled(2 * targets, END_VALUE - START_VALUE);
        final var third = (END_VALUE - START_VALUE) / VECTOR_LENGTH;
        final var property = Property.MORPH_WEIGHTS;
        final var channel = switch (interpolation) {
            case STEP -> AnimationChannel.step(NODE, property, TIMES, values);
            case LINEAR -> AnimationChannel.linear(NODE, property, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(NODE, property, TIMES, values, perSecond, perSecond);
            case HERMITE -> AnimationChannel.hermite(NODE, property, TIMES, values, perSegment, perSegment);
            case BEZIER -> AnimationChannel.bezier(NODE, property, TIMES, values,
                    new double[]{TIMES[0] + (TIMES[1] - TIMES[0]) / VECTOR_LENGTH},
                    filled(targets, START_VALUE + third),
                    new double[]{TIMES[1] - (TIMES[1] - TIMES[0]) / VECTOR_LENGTH},
                    filled(targets, END_VALUE - third));
        };
        final var middle = interpolation == Interpolation.STEP ? START_VALUE : HALF_VALUE;

        assertEquals(TargetType.NODE, channel.getTargetType());
        assertEquals(targets, channel.getComponentCount());
        assertArrayEquals(values, channel.getValues());
        assertHeldEnds(channel, TIMES, filled(targets, START_VALUE), filled(targets, END_VALUE));
        assertValue(filled(targets, middle), channel, MIDDLE_TIME);
    }

    /**
     * Weights out of the range from 0 to 1 are not clamped, and each one keeps its place.
     */
    @Test
    void evaluate_whenMorphWeightsAreOutOfRange_doesNotClampThem() {
        final var values = new double[]{-1.0, 2.0, 3.0, -4.0};

        final var channel = AnimationChannel.linear(NODE, Property.MORPH_WEIGHTS, TIMES, values);

        assertValue(new double[]{1.0, -1.0}, channel, MIDDLE_TIME);
    }

    /**
     * Calls of the factories of morph weights with a number of values that does not fit the keyframes.
     *
     * @param factory call with an invalid number of values.
     */
    @ParameterizedTest
    @MethodSource("invalidMorphWeights")
    void factory_whenNumberOfMorphWeightsIsWrong_throwsIllegalArgumentException(final Executable factory) {
        assertThrows(IllegalArgumentException.class, factory);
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
     * Part of a colour and part of an operation are interpolated with every interpolation.
     *
     * @param target        partial target.
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @MethodSource("partialTargetsAndInterpolations")
    void evaluate_whenTargetIsPartOfAValue_interpolatesEveryValue(
            final AnimationTarget target, final Interpolation interpolation) {
        final var count = target.getComponentCount();

        final var channel = straightLine(target, count, interpolation);

        final var middle = interpolation == Interpolation.STEP ? START_VALUE : HALF_VALUE;
        assertAll(
                () -> assertSame(target, channel.getTarget()),
                () -> assertEquals(target.getProperty(), channel.getProperty()),
                () -> assertEquals(target.getIndex(), channel.getTargetIndex()),
                () -> assertEquals(count, channel.getComponentCount()),
                () -> assertEquals(interpolation, channel.getInterpolation()));
        assertHeldEnds(channel, TIMES, filled(count, START_VALUE), filled(count, END_VALUE));
        assertValue(filled(count, middle), channel, MIDDLE_TIME);
    }

    /**
     * A channel of a whole property has its target.
     */
    @Test
    void getTarget_whenChannelIsOfAWholeProperty_returnsItsTarget() {
        final var channel = AnimationChannel.linear(NODE, Property.TRANSLATION, TIMES, VALUES);

        assertEquals(AnimationTarget.of(Property.TRANSLATION, NODE), channel.getTarget());
    }

    /**
     * Operations are only targeted with their own factory.
     */
    @Test
    void step_whenPropertyIsAnOperation_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> AnimationChannel.step(NODE, Property.OPERATION, TIMES, VALUES));
    }

    /**
     * Factories with a target reject a null target and a wrong number of values.
     *
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void factory_whenTargetOrNumberOfValuesIsWrong_throwsIllegalArgumentException(
            final Interpolation interpolation) {
        final var target = AnimationTarget.ofOperation(NODE, 0, 0, FOUR_LENGTH);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class,
                        () -> straightLine(null, FOUR_LENGTH, interpolation)),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> straightLine(target, VECTOR_LENGTH, interpolation)));
    }

    /**
     * A copy with another target has the same keyframes and values.
     *
     * @param interpolation interpolation.
     */
    @ParameterizedTest
    @EnumSource(Interpolation.class)
    void withTarget_whenTargetIsCompatible_keepsKeyframes(final Interpolation interpolation) {
        final var channel = straightLine(AnimationTarget.of(Property.TRANSLATION, NODE), VECTOR_LENGTH,
                interpolation);
        final var target = AnimationTarget.ofOperation(OTHER_NODE, 1, 0, VECTOR_LENGTH);

        final var copy = channel.withTarget(target);

        assertAll(
                () -> assertSame(target, copy.getTarget()),
                () -> assertEquals(interpolation, copy.getInterpolation()),
                () -> assertEquals(channel.getComponentCount(), copy.getComponentCount()),
                () -> assertArrayEquals(channel.getTimes(), copy.getTimes()),
                () -> assertArrayEquals(channel.getValues(), copy.getValues()),
                () -> assertArrayEquals(channel.getOutTangents(), copy.getOutTangents()),
                () -> assertArrayEquals(channel.getStartControlValues(), copy.getStartControlValues()));
        assertValue(filled(VECTOR_LENGTH, interpolation == Interpolation.STEP ? START_VALUE : HALF_VALUE), copy,
                MIDDLE_TIME);
        assertEquals(NODE, channel.getTargetIndex());
    }

    /**
     * Rotations, visibilities and morph weights can be copied to other targets of their kind.
     */
    @Test
    void withTarget_whenPropertiesAreOfTheSameKind_changesTheTarget() {
        final var rotation = AnimationChannel.step(NODE, Property.ROTATION, new double[]{0.0}, IDENTITY);
        final var visibility = AnimationChannel.step(NODE, Property.VISIBILITY, TIMES, VISIBILITIES);
        final var weights = AnimationChannel.step(NODE, Property.MORPH_WEIGHTS, new double[]{0.0}, FIRST);

        assertAll(
                () -> assertEquals(OTHER_NODE, rotation.withTarget(
                        AnimationTarget.of(Property.ROTATION, OTHER_NODE)).getTargetIndex()),
                () -> assertEquals(OTHER_NODE, visibility.withTarget(
                        AnimationTarget.of(Property.VISIBILITY, OTHER_NODE)).getTargetIndex()),
                () -> assertEquals(FIRST.length, weights.withTarget(
                        AnimationTarget.of(Property.MORPH_WEIGHTS, OTHER_NODE)).getComponentCount()));
    }

    /**
     * A target with another number of values, or that mixes rotations or visibilities with other properties, is
     * rejected.
     */
    @Test
    void withTarget_whenTargetIsNotCompatible_throwsIllegalArgumentException() {
        final var translation = AnimationChannel.linear(NODE, Property.TRANSLATION, TIMES, VALUES);
        final var rotation = AnimationChannel.step(NODE, Property.ROTATION, new double[]{0.0}, IDENTITY);
        final var visibility = AnimationChannel.step(NODE, Property.VISIBILITY, TIMES, VISIBILITIES);
        final var near = AnimationChannel.step(NODE, Property.NEAR, TIMES, VISIBILITIES);
        final var values = AnimationTarget.ofOperation(NODE, 0, 0, FOUR_LENGTH);

        assertAll(
                () -> assertThrows(IllegalArgumentException.class, () -> translation.withTarget(null)),
                () -> assertThrows(IllegalArgumentException.class, () -> translation.withTarget(values)),
                () -> assertThrows(IllegalArgumentException.class, () -> rotation.withTarget(values)),
                () -> assertThrows(IllegalArgumentException.class, () -> rotation.withTarget(
                        AnimationTarget.of(Property.BASE_COLOR, NODE))),
                () -> assertThrows(IllegalArgumentException.class, () -> translation.withTarget(
                        AnimationTarget.of(Property.ROTATION, NODE))),
                () -> assertThrows(IllegalArgumentException.class, () -> visibility.withTarget(
                        AnimationTarget.of(Property.NEAR, NODE))),
                () -> assertThrows(IllegalArgumentException.class, () -> near.withTarget(
                        AnimationTarget.of(Property.VISIBILITY, NODE))));
    }

    /**
     * A channel of some morph weights has as many values per keyframe as its target.
     */
    @Test
    void linear_whenTargetIsOfSomeWeights_takesTheNumberOfValuesOfTheTarget() {
        final var target = AnimationTarget.ofMorphWeights(NODE, 1, PARTIAL_WEIGHTS);
        final var values = new double[]{START_VALUE, START_VALUE, END_VALUE, END_VALUE};

        final var channel = AnimationChannel.linear(target, TIMES, values);

        assertEquals(PARTIAL_WEIGHTS, channel.getComponentCount());
        assertValue(filled(PARTIAL_WEIGHTS, HALF_VALUE), channel, MIDDLE_TIME);
    }

    /**
     * A channel of some morph weights with another number of values is rejected.
     */
    @Test
    void linear_whenValuesDoNotMatchTheWeightsOfTheTarget_throwsIllegalArgumentException() {
        final var target = AnimationTarget.ofMorphWeights(NODE, 0, PARTIAL_WEIGHTS);

        assertThrows(IllegalArgumentException.class, () -> AnimationChannel.linear(target, TIMES, VALUES));
    }

    /**
     * The target of a channel of weights can be replaced by one of as many weights, partial or whole.
     */
    @Test
    void withTarget_whenWeightsMatch_changesTheTarget() {
        final var partial = AnimationChannel.step(AnimationTarget.ofMorphWeights(NODE, 0, PARTIAL_WEIGHTS), TIMES,
                new double[TIMES.length * PARTIAL_WEIGHTS]);
        final var moved = AnimationTarget.ofMorphWeights(OTHER_NODE, PARTIAL_WEIGHTS, PARTIAL_WEIGHTS);

        final var copy = partial.withTarget(moved);
        final var whole = partial.withTarget(AnimationTarget.of(Property.MORPH_WEIGHTS, OTHER_NODE));

        assertAll(
                () -> assertSame(moved, copy.getTarget()),
                () -> assertEquals(PARTIAL_WEIGHTS, copy.getComponentCount()),
                () -> assertEquals(PARTIAL_WEIGHTS, whole.getComponentCount()));
    }

    /**
     * A target of another number of weights than the values of the channel is rejected.
     */
    @Test
    void withTarget_whenWeightsDoNotMatch_throwsIllegalArgumentException() {
        final var channel = AnimationChannel.step(NODE, Property.MORPH_WEIGHTS, new double[]{0.0}, FIRST);
        final var target = AnimationTarget.ofMorphWeights(NODE, 0, PARTIAL_WEIGHTS);

        assertThrows(IllegalArgumentException.class, () -> channel.withTarget(target));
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
     * Properties with their type of target and number of values.
     *
     * @return the cases.
     */
    private static Stream<Arguments> properties() {
        return Stream.of(
                Arguments.of(Property.TRANSLATION, TargetType.NODE, VECTOR_LENGTH),
                Arguments.of(Property.ROTATION, TargetType.NODE, FOUR_LENGTH),
                Arguments.of(Property.SCALE, TargetType.NODE, VECTOR_LENGTH),
                Arguments.of(Property.VISIBILITY, TargetType.NODE, SCALAR_LENGTH),
                Arguments.of(Property.BASE_COLOR, TargetType.MATERIAL, FOUR_LENGTH),
                Arguments.of(Property.EMISSIVE_COLOR, TargetType.MATERIAL, VECTOR_LENGTH),
                Arguments.of(Property.AMBIENT_COLOR, TargetType.MATERIAL, VECTOR_LENGTH),
                Arguments.of(Property.DIFFUSE_COLOR, TargetType.MATERIAL, VECTOR_LENGTH),
                Arguments.of(Property.SPECULAR_COLOR, TargetType.MATERIAL, VECTOR_LENGTH),
                Arguments.of(Property.VERTICAL_FIELD_OF_VIEW, TargetType.CAMERA, SCALAR_LENGTH),
                Arguments.of(Property.ASPECT_RATIO, TargetType.CAMERA, SCALAR_LENGTH),
                Arguments.of(Property.HALF_WIDTH, TargetType.CAMERA, SCALAR_LENGTH),
                Arguments.of(Property.HALF_HEIGHT, TargetType.CAMERA, SCALAR_LENGTH),
                Arguments.of(Property.NEAR, TargetType.CAMERA, SCALAR_LENGTH),
                Arguments.of(Property.FAR, TargetType.CAMERA, SCALAR_LENGTH),
                Arguments.of(Property.MORPH_WEIGHTS, TargetType.NODE, 0),
                Arguments.of(Property.OPERATION, TargetType.NODE, 0),
                Arguments.of(Property.OPACITY, TargetType.MATERIAL, SCALAR_LENGTH),
                Arguments.of(Property.HORIZONTAL_FIELD_OF_VIEW, TargetType.CAMERA, SCALAR_LENGTH));
    }

    /**
     * Calls of every factory with morph weights that are not a positive multiple of the number of keyframes, or
     * without keyframes.
     *
     * @return the calls.
     */
    private static Stream<Arguments> invalidMorphWeights() {
        final var p = Property.MORPH_WEIGHTS;
        final var none = new double[0];
        final var odd = new double[ODD_LENGTH];
        final var fewer = new double[TIMES.length - 1];
        return Stream.of(none, fewer, odd)
                .flatMap(values -> Stream.<Executable>of(
                        () -> AnimationChannel.step(NODE, p, TIMES, values),
                        () -> AnimationChannel.linear(NODE, p, TIMES, values),
                        () -> AnimationChannel.cubicSpline(NODE, p, TIMES, values, values, values),
                        () -> AnimationChannel.hermite(NODE, p, TIMES, values, values, values),
                        () -> AnimationChannel.bezier(NODE, p, TIMES, values, START_CONTROL_TIMES, values,
                                END_CONTROL_TIMES, values),
                        () -> AnimationChannel.step(NODE, p, none, values),
                        () -> AnimationChannel.hermite(NODE, p, none, values, values, values)))
                .map(Arguments::of);
    }

    /**
     * One and several morph targets with every interpolation.
     *
     * @return the cases.
     */
    private static Stream<Arguments> targetCountsAndInterpolations() {
        return Stream.of(SCALAR_LENGTH, SEVERAL_TARGETS)
                .flatMap(targets -> Stream.of(Interpolation.values())
                        .map(interpolation -> Arguments.of(targets, interpolation)));
    }

    /**
     * A property of 1, 3 and 4 values with every interpolation.
     *
     * @return the cases.
     */
    private static Stream<Arguments> componentCountsAndInterpolations() {
        return Stream.of(Property.FAR, Property.DIFFUSE_COLOR, Property.BASE_COLOR)
                .flatMap(property -> Stream.of(Interpolation.values())
                        .map(interpolation -> Arguments.of(property, interpolation)));
    }

    /**
     * Partial targets of a colour and of operations with every interpolation.
     *
     * @return the cases.
     */
    private static Stream<Arguments> partialTargetsAndInterpolations() {
        return Stream.of(
                        AnimationTarget.ofColor(Property.BASE_COLOR, NODE, 1, 2),
                        AnimationTarget.ofOperation(NODE, 1, VECTOR_LENGTH, 1),
                        AnimationTarget.ofOperation(NODE, 0, 0, MATRIX_LENGTH))
                .flatMap(target -> Stream.of(Interpolation.values())
                        .map(interpolation -> Arguments.of(target, interpolation)));
    }

    /**
     * Creates a channel that goes from {@link #START_VALUE} to {@link #END_VALUE} in a straight line, or holds the
     * first one with {@link Interpolation#STEP}.
     *
     * @param target        what the channel animates.
     * @param count         number of values of each keyframe.
     * @param interpolation interpolation.
     * @return the channel.
     */
    private static AnimationChannel straightLine(final AnimationTarget target, final int count,
                                                 final Interpolation interpolation) {
        final var values = twoKeyframes(count, START_VALUE, END_VALUE);
        final var perSecond = filled(2 * count, (END_VALUE - START_VALUE) / (TIMES[1] - TIMES[0]));
        final var perSegment = filled(2 * count, END_VALUE - START_VALUE);
        final var third = (END_VALUE - START_VALUE) / VECTOR_LENGTH;
        return switch (interpolation) {
            case STEP -> AnimationChannel.step(target, TIMES, values);
            case LINEAR -> AnimationChannel.linear(target, TIMES, values);
            case CUBICSPLINE -> AnimationChannel.cubicSpline(target, TIMES, values, perSecond, perSecond);
            case HERMITE -> AnimationChannel.hermite(target, TIMES, values, perSegment, perSegment);
            case BEZIER -> AnimationChannel.bezier(target, TIMES, values,
                    new double[]{TIMES[0] + (TIMES[1] - TIMES[0]) / VECTOR_LENGTH},
                    filled(count, START_VALUE + third),
                    new double[]{TIMES[1] - (TIMES[1] - TIMES[0]) / VECTOR_LENGTH},
                    filled(count, END_VALUE - third));
        };
    }

    /**
     * Creates the values of two keyframes, with all the values of each keyframe equal.
     *
     * @param count number of values of each keyframe.
     * @param first value of the first keyframe.
     * @param last  value of the last keyframe.
     * @return the values.
     */
    private static double[] twoKeyframes(final int count, final double first, final double last) {
        final var result = filled(2 * count, first);
        Arrays.fill(result, count, result.length, last);
        return result;
    }

    /**
     * Creates an array with all its values equal.
     *
     * @param length length of the array.
     * @param value  value.
     * @return the array.
     */
    private static double[] filled(final int length, final double value) {
        final var result = new double[length];
        Arrays.fill(result, value);
        return result;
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
