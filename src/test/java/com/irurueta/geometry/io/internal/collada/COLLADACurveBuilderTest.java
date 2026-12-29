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
package com.irurueta.geometry.io.internal.collada;

import com.irurueta.geometry.KeyframeTrack;
import com.irurueta.geometry.KeyframeType;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationChannel.Interpolation;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.collada.COLLADACurveBuilder.Curve;
import com.irurueta.geometry.io.internal.collada.COLLADACurveBuilder.Tangents;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link COLLADACurveBuilder}.
 */
class COLLADACurveBuilderTest {

    /**
     * Id of the animation of the tests.
     */
    private static final String ID = "anim";

    /**
     * Index of the animated node.
     */
    private static final int NODE = 2;

    /**
     * Tolerance of comparisons.
     */
    private static final double TOLERANCE = 1e-9;

    /**
     * Number of values of the two value curves.
     */
    private static final int PAIR = 2;

    /**
     * Times of three keyframes.
     */
    private static final double[] TIMES = {0.0, 1.0, 3.0};

    /**
     * Two values for each of three keyframes.
     */
    private static final double[] VALUES = {0.0, 10.0, 6.0, -2.0, 2.0, 4.0};

    /**
     * Incoming tangents with values only.
     */
    private static final double[] IN = {0.0, 0.0, 3.0, -6.0, 1.5, 9.0};

    /**
     * Outgoing tangents with values only.
     */
    private static final double[] OUT = {9.0, 3.0, -3.0, 12.0, 0.0, 0.0};

    /**
     * Incoming tangents with one time followed by the values.
     */
    private static final double[] IN_SHARED_TIME = {0.0, 0.0, 0.0, 0.6, 3.0, -6.0, 2.5, 1.5, 9.0};

    /**
     * Outgoing tangents with one time followed by the values.
     */
    private static final double[] OUT_SHARED_TIME = {0.3, 9.0, 3.0, 1.5, -3.0, 12.0, 0.0, 0.0, 0.0};

    /**
     * Incoming tangents with a time and a value for each value.
     */
    private static final double[] IN_PAIRS = {0.0, 0.0, 0.0, 0.0, 0.6, 3.0, 0.8, -6.0, 2.5, 1.5, 2.0, 9.0};

    /**
     * Outgoing tangents with a time and a value for each value.
     */
    private static final double[] OUT_PAIRS = {0.3, 9.0, 0.5, 3.0, 1.5, -3.0, 2.0, 12.0, 0.0, 0.0, 0.0, 0.0};

    /**
     * Fractions of a segment that are compared.
     */
    private static final double[] FRACTIONS = {0.0, 0.1, 0.25, 0.5, 0.75, 0.9, 0.999};

    /**
     * Factor from degrees to radians.
     */
    private static final double TO_RADIANS = Math.PI / 180.0;

    /**
     * Start of the range of a clip.
     */
    private static final double CLIP_START = 1.5;

    /**
     * End of the range of a clip.
     */
    private static final double CLIP_END = 2.5;

    /**
     * Without interpolations a curve is linear.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenThereAreNoInterpolations_givesALinearChannel() throws GeometryDataException {
        final var channel = channel(build(null, null, null));

        assertEquals(Interpolation.LINEAR, channel.getInterpolation());
        assertArrayEquals(TIMES, channel.getTimes(), 0.0);
        assertArrayEquals(VALUES, channel.getValues(), 0.0);
        assertEquals(target(PAIR), channel.getTarget());
    }

    /**
     * A null interpolation of a keyframe is linear.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenInterpolationOfAKeyframeIsNull_isLinear() throws GeometryDataException {
        final var channel = channel(build(new String[]{null, "LINEAR", null}, null, null));

        assertEquals(Interpolation.LINEAR, channel.getInterpolation());
    }

    /**
     * A sampler of linear and step keyframes keeps its type and ignores the last interpolation.
     *
     * @param name     name of the interpolation.
     * @param expected expected interpolation.
     * @throws GeometryDataException if the curve cannot be built.
     */
    @ParameterizedTest
    @CsvSource({"LINEAR,LINEAR", "STEP,STEP"})
    void build_whenInterpolationIsUniform_keepsItAndIgnoresTheLastOne(final String name,
                                                                      final Interpolation expected)
            throws GeometryDataException {
        final var channel = channel(build(new String[]{name, name, "BSPLINE"}, null, null));

        assertEquals(expected, channel.getInterpolation());
        assertArrayEquals(TIMES, channel.getTimes(), 0.0);
    }

    /**
     * Uniform Hermite tangents with values only are those of a Hermite channel.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenHermiteHasValuesOnly_givesAHermiteChannel() throws GeometryDataException {
        final var channel = channel(build(names("HERMITE"), tangents(IN, PAIR), tangents(OUT, PAIR)));

        assertEquals(Interpolation.HERMITE, channel.getInterpolation());
        assertSameCurve(AnimationChannel.hermite(target(PAIR), TIMES, VALUES, IN, OUT), channel);
    }

    /**
     * Hermite tangents with times become the control points of a third of each tangent.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenHermiteHasTimes_givesTheEquivalentBezier() throws GeometryDataException {
        final var channel = channel(build(names("HERMITE"), tangents(IN_SHARED_TIME, PAIR + 1),
                tangents(OUT_SHARED_TIME, PAIR + 1)));

        assertEquals(Interpolation.BEZIER, channel.getInterpolation());
        assertArrayEquals(new double[]{0.1, 1.5}, channel.getStartControlTimes(), TOLERANCE);
        assertArrayEquals(new double[]{1.0 - 0.2, 3.0 - 2.5 / 3.0}, channel.getEndControlTimes(), TOLERANCE);
        assertArrayEquals(new double[]{3.0, 11.0, 5.0, 2.0}, channel.getStartControlValues(), TOLERANCE);
        assertArrayEquals(new double[]{5.0, 0.0, 1.5, 1.0}, channel.getEndControlValues(), TOLERANCE);
    }

    /**
     * When only one side of Hermite tangents has times, the other uses thirds of the segment.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenOnlyOutgoingHermiteTangentsHaveTimes_usesThirdsForTheIncomingOnes()
            throws GeometryDataException {
        final var channel = channel(build(names("HERMITE"), tangents(IN, PAIR),
                tangents(OUT_SHARED_TIME, PAIR + 1)));

        assertEquals(Interpolation.BEZIER, channel.getInterpolation());
        assertArrayEquals(new double[]{1.0 - 1.0 / 3.0, 3.0 - 2.0 / 3.0}, channel.getEndControlTimes(), TOLERANCE);
    }

    /**
     * Bezier tangents with one time are absolute control points that share their time.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenBezierHasOneTime_usesItForEveryValue() throws GeometryDataException {
        final var channel = channel(build(names("BEZIER"), tangents(IN_SHARED_TIME, PAIR + 1),
                tangents(OUT_SHARED_TIME, PAIR + 1)));

        assertEquals(Interpolation.BEZIER, channel.getInterpolation());
        assertArrayEquals(new double[]{0.3, 1.5}, channel.getStartControlTimes(), 0.0);
        assertArrayEquals(new double[]{0.6, 2.5}, channel.getEndControlTimes(), 0.0);
        assertArrayEquals(new double[]{9.0, 3.0, -3.0, 12.0}, channel.getStartControlValues(), 0.0);
        assertArrayEquals(new double[]{3.0, -6.0, 1.5, 9.0}, channel.getEndControlValues(), 0.0);
    }

    /**
     * Bezier tangents with a time for each value keep them.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenBezierHasATimeForEachValue_keepsThem() throws GeometryDataException {
        final var channel = channel(build(names("BEZIER"), tangents(IN_PAIRS, 2 * PAIR),
                tangents(OUT_PAIRS, 2 * PAIR)));

        assertArrayEquals(new double[]{0.3, 0.5, 1.5, 2.0}, channel.getStartControlTimes(), 0.0);
        assertArrayEquals(new double[]{0.6, 0.8, 2.5, 2.0}, channel.getEndControlTimes(), 0.0);
        assertArrayEquals(new double[]{9.0, 3.0, -3.0, 12.0}, channel.getStartControlValues(), 0.0);
        assertArrayEquals(new double[]{3.0, -6.0, 1.5, 9.0}, channel.getEndControlValues(), 0.0);
    }

    /**
     * Bezier tangents with values only use control times at one and two thirds.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenBezierHasValuesOnly_usesThirdsOfTheSegment() throws GeometryDataException {
        final var channel = channel(build(names("BEZIER"), tangents(IN, PAIR), tangents(OUT, PAIR)));

        assertArrayEquals(new double[]{1.0 / 3.0, 1.0 + 2.0 / 3.0}, channel.getStartControlTimes(), TOLERANCE);
        assertArrayEquals(new double[]{2.0 / 3.0, 3.0 - 2.0 / 3.0}, channel.getEndControlTimes(), TOLERANCE);
        assertArrayEquals(new double[]{9.0, 3.0, -3.0, 12.0}, channel.getStartControlValues(), 0.0);
        assertArrayEquals(new double[]{3.0, -6.0, 1.5, 9.0}, channel.getEndControlValues(), 0.0);
    }

    /**
     * A time and a value are the same layout for a single value.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenThereIsOneValue_readsTimeAndValue() throws GeometryDataException {
        final var curve = COLLADACurveBuilder.build(ID, new double[]{0.0, 1.0}, new double[]{1.0, 2.0}, 1,
                new String[]{"BEZIER", "BEZIER"}, tangents(new double[]{0.0, 0.0, 0.7, 4.0}, PAIR),
                tangents(new double[]{0.2, 3.0, 0.0, 0.0}, PAIR));
        final var channel = curve.toChannel(target(1));

        assertArrayEquals(new double[]{0.2}, channel.getStartControlTimes(), 0.0);
        assertArrayEquals(new double[]{3.0}, channel.getStartControlValues(), 0.0);
        assertArrayEquals(new double[]{0.7}, channel.getEndControlTimes(), 0.0);
        assertArrayEquals(new double[]{4.0}, channel.getEndControlValues(), 0.0);
    }

    /**
     * Each pair of interpolations gives the curve of each segment evaluated on its own.
     *
     * @param first  interpolation of the first segment.
     * @param second interpolation of the second segment.
     * @throws GeometryDataException if the curve cannot be built.
     */
    @ParameterizedTest
    @MethodSource("mixtures")
    void toChannel_whenInterpolationsAreMixed_evaluatesAsEachSegmentAlone(final String first, final String second)
            throws GeometryDataException {
        final var channel = channel(build(new String[]{first, second, "LINEAR"}, tangents(IN, PAIR),
                tangents(OUT, PAIR)));

        final var names = List.of(first, second);
        for (var k = 0; k < names.size(); k++) {
            final var alone = segment(names.get(k), k);
            for (final var fraction : FRACTIONS) {
                final var time = TIMES[k] + fraction * (TIMES[k + 1] - TIMES[k]);
                assertArrayEquals(evaluate(alone, time), evaluate(channel, time), TOLERANCE,
                        names.get(k) + " at " + time);
            }
        }
        assertArrayEquals(new double[]{2.0, 4.0}, evaluate(channel, TIMES[2]), TOLERANCE);
    }

    /**
     * A mixture of Bezier and linear segments keeps the control times of the file.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void toChannel_whenBezierWithTimesIsMixed_keepsItsControlTimes() throws GeometryDataException {
        final var channel = channel(build(new String[]{"LINEAR", "BEZIER", "LINEAR"},
                tangents(IN_PAIRS, 2 * PAIR), tangents(OUT_PAIRS, 2 * PAIR)));

        assertArrayEquals(new double[]{1.0 / 3.0, 1.0 / 3.0, 1.5, 2.0}, channel.getStartControlTimes(), TOLERANCE);
        assertArrayEquals(new double[]{2.0 / 3.0, 2.0 / 3.0, 2.5, 2.0}, channel.getEndControlTimes(), TOLERANCE);
    }

    /**
     * A step next to another segment is held until just before its end.
     *
     * @param next interpolation of the next segment.
     * @throws GeometryDataException if the curve cannot be built.
     */
    @ParameterizedTest
    @ValueSource(strings = {"LINEAR", "HERMITE", "BEZIER"})
    void toChannel_whenStepIsNextToAnotherSegment_holdsItUntilItsEnd(final String next)
            throws GeometryDataException {
        final var channel = channel(build(new String[]{"STEP", next, next}, tangents(IN, PAIR),
                tangents(OUT, PAIR)));

        assertEquals(Interpolation.BEZIER, channel.getInterpolation());
        assertArrayEquals(new double[]{0.0, Math.nextDown(1.0), 1.0, 3.0}, channel.getTimes(), 0.0);
        assertArrayEquals(new double[]{0.0, 10.0}, evaluate(channel, Math.nextDown(1.0)), TOLERANCE);
        assertArrayEquals(new double[]{6.0, -2.0}, evaluate(channel, 1.0), TOLERANCE);
    }

    /**
     * A step over two consecutive numbers needs no extra keyframe.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void toChannel_whenStepHasNoTimeInside_addsNoKeyframe() throws GeometryDataException {
        final var times = new double[]{1.0, Math.nextUp(1.0), 2.0};
        final var curve = COLLADACurveBuilder.build(ID, times, new double[]{1.0, 2.0, 3.0}, 1,
                new String[]{"STEP", "LINEAR", "LINEAR"}, null, null);
        final var channel = curve.toChannel(target(1));

        assertArrayEquals(times, channel.getTimes(), 0.0);
    }

    /**
     * A single keyframe gives a constant linear channel.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void toChannel_whenThereIsOneKeyframe_givesAConstantChannel() throws GeometryDataException {
        final var curve = COLLADACurveBuilder.build(ID, new double[]{2.0}, new double[]{5.0}, 1,
                new String[]{"BEZIER"}, null, null);
        final var channel = curve.toChannel(target(1));

        assertEquals(Interpolation.LINEAR, channel.getInterpolation());
        assertEquals(1, channel.getKeyframeCount());
        assertEquals(1, curve.getComponentCount());
        assertEquals(2.0, curve.getLastTime(), 0.0);
    }

    /**
     * A factor for each value scales values and control points but not times.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void scale_whenCurveIsBezier_scalesValuesAndControlPoints() throws GeometryDataException {
        final var curve = build(names("BEZIER"), tangents(IN_SHARED_TIME, PAIR + 1),
                tangents(OUT_SHARED_TIME, PAIR + 1));

        final var channel = channel(curve.scale(new double[]{TO_RADIANS, 2.0}));

        assertArrayEquals(new double[]{0.0, 20.0, 6.0 * TO_RADIANS, -4.0, 2.0 * TO_RADIANS, 8.0},
                channel.getValues(), TOLERANCE);
        assertArrayEquals(new double[]{9.0 * TO_RADIANS, 6.0, -3.0 * TO_RADIANS, 24.0},
                channel.getStartControlValues(), TOLERANCE);
        assertArrayEquals(new double[]{3.0 * TO_RADIANS, -12.0, 1.5 * TO_RADIANS, 18.0},
                channel.getEndControlValues(), TOLERANCE);
        assertArrayEquals(new double[]{0.3, 1.5}, channel.getStartControlTimes(), 0.0);
        assertArrayEquals(VALUES, channel(curve).getValues(), 0.0);
    }

    /**
     * An affine map moves values and control points, but Hermite tangents are only multiplied.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void map_whenCurveIsMixed_appliesOffsetsOnlyToPoints() throws GeometryDataException {
        final var curve = build(new String[]{"HERMITE", "BEZIER", "LINEAR"}, tangents(IN, PAIR),
                tangents(OUT, PAIR));
        final var factors = new double[]{2.0, -1.0};
        final var offsets = new double[]{1.0, 5.0};

        final var mapped = channel(curve.map(factors, offsets));
        final var original = channel(curve);

        for (var k = 0; k < TIMES.length - 1; k++) {
            for (final var fraction : FRACTIONS) {
                final var time = TIMES[k] + fraction * (TIMES[k + 1] - TIMES[k]);
                final var expected = evaluate(original, time);
                for (var j = 0; j < PAIR; j++) {
                    expected[j] = factors[j] * expected[j] + offsets[j];
                }
                assertArrayEquals(expected, evaluate(mapped, time), TOLERANCE);
            }
        }
    }

    /**
     * An affine map of a curve without tangents moves its values.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void map_whenCurveIsLinear_movesItsValues() throws GeometryDataException {
        final var channel = channel(build(null, null, null).map(new double[]{-1.0, 1.0}, new double[]{1.0, 0.0}));

        assertArrayEquals(new double[]{1.0, 10.0, -5.0, -2.0, -1.0, 4.0}, channel.getValues(), 0.0);
    }

    /**
     * A wrong number of factors is rejected.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void map_whenNumberOfFactorsIsWrong_throwsIllegalArgumentException() throws GeometryDataException {
        final var curve = build(null, null, null);
        final var one = new double[1];
        final var two = new double[PAIR];

        assertThrows(IllegalArgumentException.class, () -> curve.map(one, two));
        assertThrows(IllegalArgumentException.class, () -> curve.map(two, one));
        assertThrows(IllegalArgumentException.class, () -> curve.scale(one));
    }

    /**
     * Values can be reordered, in points, tangents and control times.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void reorder_whenValuesAreSwapped_swapsEverything() throws GeometryDataException {
        final var curve = build(names("BEZIER"), tangents(IN_PAIRS, 2 * PAIR), tangents(OUT_PAIRS, 2 * PAIR));

        final var channel = channel(curve.reorder(new int[]{1, 0}));

        assertArrayEquals(new double[]{10.0, 0.0, -2.0, 6.0, 4.0, 2.0}, channel.getValues(), 0.0);
        assertArrayEquals(new double[]{0.5, 0.3, 2.0, 1.5}, channel.getStartControlTimes(), 0.0);
        assertArrayEquals(new double[]{-6.0, 3.0, 9.0, 1.5}, channel.getEndControlValues(), 0.0);
    }

    /**
     * Some values can be kept alone.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void reorder_whenOneValueIsChosen_givesASingleValueCurve() throws GeometryDataException {
        final var curve = build(null, null, null).reorder(new int[]{1});

        assertEquals(1, curve.getComponentCount());
        assertArrayEquals(new double[]{10.0, -2.0, 4.0}, curve.toChannel(target(1)).getValues(), 0.0);
    }

    /**
     * No values or unknown values are rejected.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void reorder_whenOrderIsWrong_throwsAnException() throws GeometryDataException {
        final var curve = build(null, null, null);
        final var empty = new int[0];
        final var unknown = new int[]{PAIR};

        assertThrows(IllegalArgumentException.class, () -> curve.reorder(empty));
        assertThrows(IndexOutOfBoundsException.class, () -> curve.reorder(unknown));
    }

    /**
     * A range keeps the keyframes around it and shifts them to start at 0.
     *
     * @param start start of the range.
     * @param end   end of the range.
     * @param from  first kept keyframe.
     * @param to    last kept keyframe.
     * @throws GeometryDataException if the curve cannot be built.
     */
    @ParameterizedTest
    @CsvSource({
            "0.5,0.75,0,1", "1.5,2.5,1,2", "0.5,2.0,0,2", "1.0,3.0,1,2", "1.0,1.0,1,1", "-2.0,-1.0,0,0",
            "-1.0,0.5,0,1", "4.0,5.0,2,2", "2.0,9.0,1,2"
    })
    void clip_whenRangeIsGiven_keepsTheKeyframesThatAffectIt(final double start, final double end,
                                                             final int from, final int to)
            throws GeometryDataException {
        final var channel = channel(build(null, null, null).clip(start, end));

        final var times = Arrays.stream(TIMES, from, to + 1).map(t -> t - start).toArray();
        assertArrayEquals(times, channel.getTimes(), TOLERANCE);
        assertArrayEquals(Arrays.copyOfRange(VALUES, from * PAIR, (to + 1) * PAIR), channel.getValues(), 0.0);
    }

    /**
     * A clipped curve with tangents evaluates as the original one, shifted.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void clip_whenCurveHasTangents_evaluatesAsTheOriginal() throws GeometryDataException {
        final var curve = build(new String[]{"BEZIER", "HERMITE", "LINEAR"}, tangents(IN_PAIRS, 2 * PAIR),
                tangents(OUT_PAIRS, 2 * PAIR));
        final var clipped = channel(curve.clip(CLIP_START, CLIP_END));
        final var original = channel(curve);

        assertEquals(TIMES[TIMES.length - 1] - CLIP_START, curve.clip(CLIP_START, CLIP_END).getLastTime(), TOLERANCE);
        for (final var time : new double[]{CLIP_START, 2.0, CLIP_END}) {
            assertArrayEquals(evaluate(original, time), evaluate(clipped, time - CLIP_START), TOLERANCE);
        }
    }

    /**
     * A range that ends before it starts is rejected.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void clip_whenRangeIsWrong_throwsIllegalArgumentException() throws GeometryDataException {
        final var curve = build(null, null, null);

        assertThrows(IllegalArgumentException.class, () -> curve.clip(1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> curve.clip(Double.NaN, 1.0));
    }

    /**
     * A target with another number of values is rejected.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void toChannel_whenTargetHasAnotherNumberOfValues_throwsIllegalArgumentException()
            throws GeometryDataException {
        final var curve = build(null, null, null);
        final var target = target(1);

        assertThrows(IllegalArgumentException.class, () -> curve.toChannel(target));
    }

    /**
     * Values that overflow after a transformation are a data error.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void toChannel_whenValuesOverflow_throwsGeometryDataException() throws GeometryDataException {
        final var curve = build(null, null, null).scale(new double[]{Double.MAX_VALUE, 1.0});
        final var target = target(PAIR);

        final var exception = assertThrows(GeometryDataException.class, () -> curve.toChannel(target));
        assertTrue(exception.getMessage().contains(ID));
    }

    /**
     * An interpolation that is not supported is rejected with its name and the supported ones.
     *
     * @param name name of the interpolation.
     */
    @ParameterizedTest
    @ValueSource(strings = {"BSPLINE", "CARDINAL", "linear"})
    void build_whenInterpolationIsNotSupported_throwsGeometryDataException(final String name) {
        final var exception = assertThrows(GeometryDataException.class,
                () -> build(new String[]{name, "LINEAR", "LINEAR"}, null, null));

        assertTrue(exception.getMessage().contains(ID));
        assertTrue(exception.getMessage().contains(name));
        assertTrue(exception.getMessage().contains("LINEAR, BEZIER, HERMITE and STEP"));
    }

    /**
     * Wrong keyframes are rejected with the id of the animation.
     *
     * @param times   times.
     * @param outputs values.
     * @param stride  values of each keyframe.
     */
    @ParameterizedTest
    @MethodSource("wrongKeyframes")
    void build_whenKeyframesAreWrong_throwsGeometryDataException(final double[] times, final double[] outputs,
                                                                 final int stride) {
        final var exception = assertThrows(GeometryDataException.class,
                () -> COLLADACurveBuilder.build(ID, times, outputs, stride, null, null, null));

        assertTrue(exception.getMessage().contains(ID));
    }

    /**
     * There must be an interpolation for each keyframe.
     */
    @Test
    void build_whenNumberOfInterpolationsIsWrong_throwsGeometryDataException() {
        final var names = new String[]{"LINEAR"};

        assertThrows(GeometryDataException.class, () -> build(names, null, null));
    }

    /**
     * Bezier and Hermite need both tangents.
     *
     * @param name name of the interpolation.
     */
    @ParameterizedTest
    @ValueSource(strings = {"BEZIER", "HERMITE"})
    void build_whenTangentsAreMissing_throwsGeometryDataException(final String name) {
        final var names = names(name);
        final var tangents = tangents(IN, PAIR);

        assertThrows(GeometryDataException.class, () -> build(names, null, tangents));
        assertThrows(GeometryDataException.class, () -> build(names, tangents, null));
    }

    /**
     * Tangents with a wrong number of values are rejected.
     *
     * @param values number of values of the array.
     * @param stride values of each keyframe.
     */
    @ParameterizedTest
    @CsvSource({"5,2", "6,1", "15,5", "8,3"})
    void build_whenTangentsHaveAWrongNumberOfValues_throwsGeometryDataException(final int values,
                                                                                final int stride) {
        final var names = names("BEZIER");
        final var wrong = tangents(new double[values], stride);
        final var right = tangents(IN, PAIR);

        assertThrows(GeometryDataException.class, () -> build(names, wrong, right));
        assertThrows(GeometryDataException.class, () -> build(names, right, wrong));
    }

    /**
     * A used tangent must be finite, both its value and its time.
     *
     * @param position position of the wrong number.
     */
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    void build_whenAUsedTangentIsNotFinite_throwsGeometryDataException(final int position) {
        final var names = names("BEZIER");
        final var out = OUT_SHARED_TIME.clone();
        out[position] = Double.POSITIVE_INFINITY;
        final var in = IN_SHARED_TIME.clone();
        in[PAIR + 1 + position] = Double.NaN;
        final var wrongOut = tangents(out, PAIR + 1);
        final var wrongIn = tangents(in, PAIR + 1);
        final var rightOut = tangents(OUT, PAIR);
        final var rightIn = tangents(IN, PAIR);

        assertThrows(GeometryDataException.class, () -> build(names, rightIn, wrongOut));
        assertThrows(GeometryDataException.class, () -> build(names, wrongIn, rightOut));
    }

    /**
     * Tangents that no segment uses are not checked.
     *
     * @throws GeometryDataException if the curve cannot be built.
     */
    @Test
    void build_whenAnUnusedTangentIsNotFinite_ignoresIt() throws GeometryDataException {
        final var in = IN.clone();
        in[0] = Double.NaN;
        final var out = OUT.clone();
        out[out.length - 1] = Double.NaN;

        final var channel = channel(build(names("BEZIER"), tangents(in, PAIR), tangents(out, PAIR)));

        assertEquals(Interpolation.BEZIER, channel.getInterpolation());
        assertNull(channel.getInTangents());
    }

    /**
     * Gets every pair of different or equal interpolations.
     *
     * @return the pairs.
     */
    private static Stream<Arguments> mixtures() {
        final var names = List.of("STEP", "LINEAR", "BEZIER", "HERMITE");
        return names.stream().flatMap(first -> names.stream().map(second -> Arguments.of(first, second)));
    }

    /**
     * Gets wrong keyframes.
     *
     * @return times, values and number of values of each keyframe.
     */
    private static Stream<Arguments> wrongKeyframes() {
        final var two = new double[]{0.0, 1.0};
        final var values = new double[]{0.0, 1.0};
        return Stream.of(
                Arguments.of(new double[0], new double[0], 1),
                Arguments.of(two, values, 0),
                Arguments.of(two, values, 2),
                Arguments.of(new double[]{0.0, 0.0}, values, 1),
                Arguments.of(new double[]{1.0, 0.0}, values, 1),
                Arguments.of(new double[]{Double.NaN, 1.0}, values, 1),
                Arguments.of(new double[]{0.0, Double.POSITIVE_INFINITY}, values, 1),
                Arguments.of(two, new double[]{0.0, Double.NaN}, 1));
    }

    /**
     * Builds a curve of the three keyframes of two values.
     *
     * @param names interpolations.
     * @param in    incoming tangents.
     * @param out   outgoing tangents.
     * @return the curve.
     * @throws GeometryDataException if it is wrong.
     */
    private static Curve build(final String[] names, final Tangents in, final Tangents out)
            throws GeometryDataException {
        return COLLADACurveBuilder.build(ID, TIMES, VALUES, PAIR, names, in, out);
    }

    /**
     * Gets the same interpolation for the three keyframes.
     *
     * @param name name of the interpolation.
     * @return the interpolations.
     */
    private static String[] names(final String name) {
        return new String[]{name, name, name};
    }

    /**
     * Creates tangents.
     *
     * @param values values.
     * @param stride values of each keyframe.
     * @return the tangents.
     */
    private static Tangents tangents(final double[] values, final int stride) {
        return new Tangents(values, stride);
    }

    /**
     * Gets a target of some values of an operation.
     *
     * @param count number of values.
     * @return the target.
     */
    private static AnimationTarget target(final int count) {
        return AnimationTarget.ofOperation(NODE, 0, 0, count);
    }

    /**
     * Creates the channel of a curve of two values.
     *
     * @param curve curve.
     * @return the channel.
     * @throws GeometryDataException if it is wrong.
     */
    private static AnimationChannel channel(final Curve curve) throws GeometryDataException {
        return curve.toChannel(target(PAIR));
    }

    /**
     * Creates the channel of one segment of the keyframes of the tests, with values only tangents.
     *
     * @param name name of the interpolation.
     * @param k    segment.
     * @return the channel.
     */
    private static AnimationChannel segment(final String name, final int k) {
        final var times = Arrays.copyOfRange(TIMES, k, k + PAIR);
        final var values = Arrays.copyOfRange(VALUES, k * PAIR, (k + PAIR) * PAIR);
        final var out = Arrays.copyOfRange(OUT, k * PAIR, (k + 1) * PAIR);
        final var in = Arrays.copyOfRange(IN, (k + 1) * PAIR, (k + PAIR) * PAIR);
        final var target = target(PAIR);
        final var third = (times[1] - times[0]) / 3.0;
        return switch (name) {
            case "STEP" -> AnimationChannel.step(target, times, values);
            case "LINEAR" -> AnimationChannel.linear(target, times, values);
            case "BEZIER" -> AnimationChannel.bezier(target, times, values, new double[]{times[0] + third}, out,
                    new double[]{times[1] - third}, in);
            default -> AnimationChannel.hermite(target, times, values, new double[]{0.0, 0.0, in[0], in[1]},
                    new double[]{out[0], out[1], 0.0, 0.0});
        };
    }

    /**
     * Checks that two channels evaluate to the same values.
     *
     * @param expected expected channel.
     * @param actual   actual channel.
     */
    private static void assertSameCurve(final AnimationChannel expected, final AnimationChannel actual) {
        for (var k = 0; k < TIMES.length - 1; k++) {
            for (final var fraction : FRACTIONS) {
                final var time = TIMES[k] + fraction * (TIMES[k + 1] - TIMES[k]);
                assertArrayEquals(evaluate(expected, time), evaluate(actual, time), TOLERANCE);
            }
        }
    }

    /**
     * Evaluates a channel with the track of its keyframes.
     *
     * @param channel channel.
     * @param time    time.
     * @return the values.
     */
    private static double[] evaluate(final AnimationChannel channel, final double time) {
        final var type = KeyframeType.vector(channel.getComponentCount());
        final var times = channel.getTimes();
        final var values = channel.getValues();
        final var track = switch (channel.getInterpolation()) {
            case STEP -> KeyframeTrack.step(type, times, values);
            case LINEAR -> KeyframeTrack.linear(type, times, values);
            case BEZIER -> KeyframeTrack.bezier(type, times, values, channel.getStartControlTimes(),
                    channel.getStartControlValues(), channel.getEndControlTimes(), channel.getEndControlValues());
            default -> {
                // Hermite tangents of a channel are per segment, and those of a track per second
                final var in = channel.getInTangents();
                final var out = channel.getOutTangents();
                final var count = channel.getComponentCount();
                for (var i = 0; i < (times.length - 1) * count; i++) {
                    final var length = times[i / count + 1] - times[i / count];
                    out[i] /= length;
                    in[i + count] /= length;
                }
                yield KeyframeTrack.hermite(type, times, values, in, out);
            }
        };
        final var result = new double[channel.getComponentCount()];
        track.createEvaluator().evaluate(time, result);
        return result;
    }
}
