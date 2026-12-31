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
package com.irurueta.geometry.io.internal.usd;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link USDACurve}.
 */
class USDACurveTest {

    /**
     * Name of the attribute.
     */
    private static final String NAME = "focalLength";

    /**
     * Tolerance of computed values.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Largest error of a resampled curve.
     */
    private static final double MAX_ERROR = 1e-6;

    /**
     * Number of times at which a resampled curve is compared with the exact one.
     */
    private static final int CHECKS = 20000;

    /**
     * Times of two keyframes.
     */
    private static final double[] TWO_TIMES = {1.0, 3.0};

    /**
     * Values of two keyframes of two components.
     */
    private static final double[] PAIRS = {1.0, 10.0, 3.0, 30.0};

    /**
     * Values of {@link #PAIRS} at {@link #MIDDLE_TIME}.
     */
    private static final double[] MIDDLE_PAIR = {1.5, 15.0};

    /**
     * Values of the last keyframe of {@link #PAIRS}.
     */
    private static final double[] LAST_PAIR = {3.0, 30.0};

    /**
     * Time between the first two keyframes of {@link #TWO_TIMES}.
     */
    private static final double MIDDLE_TIME = 1.5;

    /**
     * Time of the last keyframe of {@link #TWO_TIMES}.
     */
    private static final double LAST_TIME = 3.0;

    /**
     * Time after the last keyframe of {@link #TWO_TIMES}.
     */
    private static final double AFTER_TIME = 4.0;

    /**
     * Time just before the last keyframe of {@link #TWO_TIMES}.
     */
    private static final double BEFORE_LAST_TIME = 2.9;

    /**
     * Time code of the first sample.
     */
    private static final double FIRST_CODE = 34.0;

    /**
     * Time code of the second sample.
     */
    private static final double SECOND_CODE = 58.0;

    /**
     * Values of the first sample.
     */
    private static final double[] FIRST_SAMPLE = {1.0, 2.0};

    /**
     * Values of the second sample.
     */
    private static final double[] SECOND_SAMPLE = {3.0, 4.0};

    /**
     * Values of two keyframes of three components.
     */
    private static final double[] TRIPLES = {1.0, 2.0, 3.0, 4.0, 5.0, 6.0};

    /**
     * Limit of keyframes that is too low.
     */
    private static final int LOW_LIMIT = 10;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_VALUES = 4;

    /**
     * Last value of the curve that is over the limit.
     */
    private static final double LARGE_VALUE = 100.0;

    /**
     * Start time code of the times of the samples.
     */
    private static final double START_CODE = 10.0;

    /**
     * End time code of the times of the samples.
     */
    private static final double END_CODE = 100.0;

    /**
     * A linear curve interpolates and holds its ends.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void valuesAt_whenLinear_interpolatesAndHoldsEnds() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, PAIRS);

        assertEquals(2, curve.size());
        assertEquals(2, curve.componentCount());
        assertFalse(curve.isHeld());
        assertArrayEquals(TWO_TIMES, curve.times());
        assertArrayEquals(PAIRS, curve.values());
        assertArrayEquals(new double[]{1.0, 10.0}, curve.valuesAt(0.0));
        assertArrayEquals(new double[]{1.0, 10.0}, curve.valuesAt(1.0));
        assertArrayEquals(MIDDLE_PAIR, curve.valuesAt(MIDDLE_TIME), TOLERANCE);
        assertArrayEquals(LAST_PAIR, curve.valuesAt(LAST_TIME));
        assertArrayEquals(LAST_PAIR, curve.valuesAt(AFTER_TIME));
    }

    /**
     * A held curve keeps each value until the next keyframe.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void valuesAt_whenStep_holdsValues() throws GeometryDataException {
        final var curve = USDACurve.step(NAME, TWO_TIMES, new double[]{0.0, 1.0}, GeometryDataException::new);

        assertTrue(curve.isHeld());
        assertArrayEquals(new double[]{0.0}, curve.valuesAt(0.0));
        assertArrayEquals(new double[]{0.0}, curve.valuesAt(BEFORE_LAST_TIME));
        assertArrayEquals(new double[]{1.0}, curve.valuesAt(LAST_TIME));
    }

    /**
     * Wrong times or numbers of values fail.
     *
     * @param times  times separated by spaces.
     * @param values number of values.
     */
    @ParameterizedTest
    @CsvSource({"'', 0", "1 2, 0", "1 2, 3", "2 1, 2", "1 1, 2", "1 NaN, 2", "-Infinity 1, 2"})
    void linear_whenWrongKeyframes_throwsGeometryDataException(final String times, final int values) {
        final var parsed = Arrays.stream(times.split(" ")).filter(t -> !t.isEmpty())
                .mapToDouble(Double::parseDouble).toArray();

        final var e = assertThrows(GeometryDataException.class, () -> linear(parsed, new double[values]));
        assertTrue(e.getMessage().contains(NAME));
    }

    /**
     * Numeric samples give a linear curve with times in seconds.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenNumericSamples_convertsTimes() throws GeometryDataException {
        final var samples = samples();
        add(samples, SECOND_CODE, SECOND_SAMPLE);
        add(samples, FIRST_CODE, FIRST_SAMPLE);

        final var curve = USDACurve.of(samples, timeline(), GeometryDataException::new);

        assertArrayEquals(new double[]{1.0, 2.0}, curve.times(), TOLERANCE);
        assertArrayEquals(new double[]{1.0, 2.0, 3.0, 4.0}, curve.values());
        assertFalse(curve.isHeld());
    }

    /**
     * A blocked sample fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenBlockedSample_throwsGeometryDataException() throws GeometryDataException {
        final var samples = samples();
        add(samples, 0.0, 1.0);
        addToken(samples, 1.0, null);

        final var e = assertThrows(GeometryDataException.class,
                () -> USDACurve.of(samples, timeline(), GeometryDataException::new));
        assertTrue(e.getMessage().contains("blocked"));
    }

    /**
     * Token samples are not numeric.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenTokenSamples_throwsGeometryDataException() throws GeometryDataException {
        final var samples = samples();
        addToken(samples, 0.0, "a");

        assertThrows(GeometryDataException.class,
                () -> USDACurve.of(samples, timeline(), GeometryDataException::new));
    }

    /**
     * No samples and empty samples cannot make a curve.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenNoValues_throwsGeometryDataException() throws GeometryDataException {
        final var samples = samples();
        assertThrows(GeometryDataException.class,
                () -> USDACurve.of(samples, timeline(), GeometryDataException::new));

        add(samples, 0.0);

        assertThrows(GeometryDataException.class,
                () -> USDACurve.of(samples, timeline(), GeometryDataException::new));
    }

    /**
     * Token samples give a held curve, and blocked samples are given as null.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void ofTokens_whenTokens_givesHeldCurve() throws GeometryDataException {
        final var samples = samples();
        addToken(samples, FIRST_CODE, "invisible");
        addToken(samples, SECOND_CODE, null);

        final var curve = USDACurve.ofTokens(samples, timeline(), token -> "invisible".equals(token) ? 0.0 : 1.0,
                GeometryDataException::new);

        assertTrue(curve.isHeld());
        assertArrayEquals(new double[]{1.0, 2.0}, curve.times(), TOLERANCE);
        assertArrayEquals(new double[]{0.0, 1.0}, curve.values());
    }

    /**
     * Components are chosen, reordered and repeated.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void select_whenComponents_choosesThem() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, TRIPLES).select(2, 0);

        assertEquals(2, curve.componentCount());
        assertArrayEquals(new double[]{3.0, 1.0, 6.0, 4.0}, curve.values());
    }

    /**
     * Wrong components fail.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void select_whenWrongComponents_throwsException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 2.0);

        assertThrows(IllegalArgumentException.class, curve::select);
        assertThrows(IndexOutOfBoundsException.class, () -> curve.select(1));
    }

    /**
     * One factor scales all values and several ones scale each component, without changing the original curve.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void scale_whenFactors_multipliesValues() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 2.0, 3.0, 4.0);

        assertArrayEquals(new double[]{2.0, 4.0, 6.0, 8.0}, curve.scale(2.0).values());
        assertArrayEquals(new double[]{2.0, -2.0, 6.0, -4.0}, curve.scale(2.0, -1.0).values());
        assertArrayEquals(new double[]{-1.0, -2.0, -3.0, -4.0}, curve.negate().values());
        assertArrayEquals(new double[]{1.0, 2.0, 3.0, 4.0}, curve.values());
    }

    /**
     * Another number of factors fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void scale_whenWrongFactors_throwsIllegalArgumentException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 2.0);

        assertThrows(IllegalArgumentException.class, () -> curve.scale(1.0, 2.0));
    }

    /**
     * Merged curves have the times of both.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void merge_whenDifferentTimes_evaluatesBothAtUnion() throws GeometryDataException {
        final var first = linear(TWO_TIMES, 1.0, 3.0);
        final var second = linear(new double[]{2.0, 3.0, 4.0}, 10.0, 20.0, 30.0);

        final var merged = first.merge(second);

        assertArrayEquals(new double[]{1.0, 2.0, 3.0, 4.0}, merged.times());
        assertArrayEquals(new double[]{1.0, 10.0, 2.0, 10.0, 3.0, 20.0, 3.0, 30.0}, merged.values(), TOLERANCE);
    }

    /**
     * A held and a linear curve cannot be merged.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void merge_whenDifferentInterpolation_throwsIllegalArgumentException() throws GeometryDataException {
        final var first = linear(TWO_TIMES, 1.0, 3.0);
        final var second = USDACurve.step(NAME, TWO_TIMES, new double[]{1.0, 3.0}, GeometryDataException::new);

        assertThrows(IllegalArgumentException.class, () -> first.merge(second));
    }

    /**
     * A field of view of a linear focal length and aperture is resampled within the error.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenFieldOfView_keepsError() throws GeometryDataException {
        final var curve = linear(new double[]{0.0, 1.0, 2.0}, 5.0, 20.0, 200.0, 30.0, 35.0, 10.0);
        final USDACurve.Mapping fieldOfView = v -> new double[]{2.0 * Math.atan(v[1] / (2.0 * v[0]))};

        final var result = curve.resample(fieldOfView, USDACurve.MAX_KEYFRAMES);

        assertTrue(result.size() > curve.size());
        assertEquals(1, result.componentCount());
        var error = 0.0;
        for (var i = 0; i <= CHECKS; i++) {
            final var time = 2.0 * i / CHECKS;
            final var exact = fieldOfView.apply(curve.valuesAt(time))[0];
            error = Math.max(error, Math.abs(exact - result.valuesAt(time)[0]));
        }
        assertTrue(error <= MAX_ERROR, "error: " + error);
    }

    /**
     * A function that is linear needs no more keyframes.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenLinearFunction_keepsKeyframes() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 3.0);

        final var result = curve.resample(v -> new double[]{2.0 * v[0], v[0]}, USDACurve.MAX_KEYFRAMES);

        assertArrayEquals(TWO_TIMES, result.times());
        assertArrayEquals(new double[]{2.0, 1.0, 6.0, 3.0}, result.values(), TOLERANCE);
    }

    /**
     * A single keyframe only has its value converted.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenOneKeyframe_appliesFunction() throws GeometryDataException {
        final var curve = linear(new double[]{1.0}, 3.0);

        final var result = curve.resample(v -> new double[]{v[0] * v[0]}, USDACurve.MAX_KEYFRAMES);

        assertArrayEquals(new double[]{9.0}, result.values());
    }

    /**
     * A held curve only has its values converted.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenHeld_convertsValues() throws GeometryDataException {
        final var curve = USDACurve.step(NAME, TWO_TIMES, new double[]{2.0, 3.0}, GeometryDataException::new);

        final var result = curve.resample(v -> new double[]{v[0] * v[0]}, USDACurve.MAX_KEYFRAMES);

        assertTrue(result.isHeld());
        assertArrayEquals(TWO_TIMES, result.times());
        assertArrayEquals(new double[]{4.0, 9.0}, result.values());
    }

    /**
     * More keyframes than the limit fail.
     *
     * @param limit limit.
     * @throws GeometryDataException if reading the samples fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, 2, LOW_LIMIT})
    void resample_whenOverLimit_throwsGeometryDataException(final int limit) throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, LARGE_VALUE);

        final var e = assertThrows(GeometryDataException.class,
                () -> curve.resample(v -> new double[]{1.0 / v[0]}, limit));
        assertTrue(e.getMessage().contains(NAME));
    }

    /**
     * A function that jumps cannot be resampled.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenNotContinuous_throwsGeometryDataException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 0.0, 1.0);

        assertThrows(GeometryDataException.class,
                () -> curve.resample(v -> new double[]{v[0] < 0.3 ? 0.0 : 1.0}, USDACurve.MAX_KEYFRAMES));
    }

    /**
     * Keyframes that doubles cannot tell apart fail.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenKeyframesTooClose_throwsGeometryDataException() throws GeometryDataException {
        final var curve = linear(new double[]{1.0, Math.nextUp(1.0)}, 0.0, 10.0);

        assertThrows(GeometryDataException.class,
                () -> curve.resample(v -> new double[]{v[0] * v[0]}, USDACurve.MAX_KEYFRAMES));
    }

    /**
     * A function that gives a value that is not finite fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resample_whenNotFinite_throwsGeometryDataException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 0.0, 1.0);

        assertThrows(GeometryDataException.class,
                () -> curve.resample(v -> new double[]{1.0 / v[0]}, USDACurve.MAX_KEYFRAMES));
    }

    /**
     * Quaternions interpolated value by value differ from the spherical interpolation at most 1e-6 radians.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resampleRotation_whenLargeRotations_keepsError() throws GeometryDataException {
        // the second quaternion is in the other hemisphere and is not normalized
        final var first = new Quaternion(new double[]{0.0, 0.0, 1.0}, 0.1);
        final var second = new Quaternion(new double[]{0.6, 0.8, 0.0}, 3.0);
        final var third = new Quaternion(new double[]{1.0, 0.0, 0.0}, -2.0);
        final var values = new double[]{
                first.getA(), first.getB(), first.getC(), first.getD(),
                -2.0 * second.getA(), -2.0 * second.getB(), -2.0 * second.getC(), -2.0 * second.getD(),
                third.getA(), third.getB(), third.getC(), third.getD()};
        final var curve = linear(new double[]{0.0, 1.0, 2.0}, values);

        final var result = curve.resampleRotation(USDACurve.MAX_KEYFRAMES);

        assertEquals(QUATERNION_VALUES, result.componentCount());
        var error = 0.0;
        for (var i = 0; i <= CHECKS; i++) {
            final var time = 2.0 * i / CHECKS;
            final var segment = time < 1.0 ? 0 : 1;
            final var exact = new double[QUATERNION_VALUES];
            Quaternion.slerp(values, segment * QUATERNION_VALUES, values, (segment + 1) * QUATERNION_VALUES,
                    time - segment, exact, 0);
            error = Math.max(error, angle(result.valuesAt(time), exact));
        }
        assertTrue(error <= MAX_ERROR, "error: " + error);
    }

    /**
     * A held curve of quaternions is normalized and follows the shortest path.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resampleRotation_whenHeld_normalizesAndAligns() throws GeometryDataException {
        final var curve = USDACurve.step(NAME, TWO_TIMES,
                new double[]{2.0, 0.0, 0.0, 0.0, -3.0, 0.0, 0.0, 0.0}, GeometryDataException::new);

        final var result = curve.resampleRotation(USDACurve.MAX_KEYFRAMES);

        assertTrue(result.isHeld());
        assertArrayEquals(new double[]{1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0}, result.values(), TOLERANCE);
    }

    /**
     * A quaternion that is zero or too large fails.
     *
     * @param value value of all the components of the second quaternion.
     * @throws GeometryDataException if reading the samples fails.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, Double.MAX_VALUE})
    void resampleRotation_whenWrongNorm_throwsGeometryDataException(final double value)
            throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 0.0, 0.0, 0.0, value, value, value, value);

        assertThrows(GeometryDataException.class, () -> curve.resampleRotation(USDACurve.MAX_KEYFRAMES));
    }

    /**
     * Only curves of four values are quaternions.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void resampleRotation_whenNotFourValues_throwsIllegalStateException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 2.0);

        assertThrows(IllegalStateException.class, () -> curve.resampleRotation(USDACurve.MAX_KEYFRAMES));
    }

    /**
     * A linear curve gives a linear channel and a held one a step channel.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void toChannel_whenValidTarget_returnsChannel() throws GeometryDataException {
        final var target = AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0);
        final var values = new double[]{1.0, 2.0, 3.0, 4.0, 5.0, 6.0};

        final var linear = linear(TWO_TIMES, values).toChannel(target);
        final var step = USDACurve.step(NAME, TWO_TIMES, values, GeometryDataException::new).toChannel(target);

        assertEquals(AnimationChannel.Interpolation.LINEAR, linear.getInterpolation());
        assertEquals(AnimationChannel.Interpolation.STEP, step.getInterpolation());
        assertArrayEquals(TWO_TIMES, linear.getTimes());
        assertArrayEquals(values, linear.getValues());
    }

    /**
     * A curve can give all the morph weights of a node.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void toChannel_whenAllMorphWeights_returnsChannel() throws GeometryDataException {
        final var target = AnimationTarget.of(AnimationChannel.Property.MORPH_WEIGHTS, 0);

        final var channel = linear(TWO_TIMES, 0.0, 1.0, 1.0, 0.0).toChannel(target);

        assertEquals(2, channel.getComponentCount());
    }

    /**
     * A target with another number of values fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void toChannel_whenWrongComponents_throwsIllegalArgumentException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 2.0);
        final var target = AnimationTarget.of(AnimationChannel.Property.TRANSLATION, 0);

        assertThrows(IllegalArgumentException.class, () -> curve.toChannel(target));
    }

    /**
     * Values that cannot make a channel fail.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void toChannel_whenWrongValues_throwsGeometryDataException() throws GeometryDataException {
        final var curve = linear(TWO_TIMES, 1.0, 2.0);
        final var target = AnimationTarget.of(AnimationChannel.Property.VISIBILITY, 0);

        final var e = assertThrows(GeometryDataException.class, () -> curve.toChannel(target));
        assertTrue(e.getMessage().contains(NAME));
    }

    /**
     * Creates a linear curve.
     *
     * @param times  times.
     * @param values values.
     * @return the curve.
     * @throws GeometryDataException if it is not valid.
     */
    private static USDACurve linear(final double[] times, final double... values) throws GeometryDataException {
        return USDACurve.linear(NAME, times, values, GeometryDataException::new);
    }

    /**
     * Creates samples.
     *
     * @return the samples.
     */
    private static USDASamples samples() {
        return new USDASamples(NAME, GeometryDataException::new);
    }

    /**
     * Creates times of 24 time codes per second that start at 10.
     *
     * @return the times.
     * @throws GeometryDataException if they are not valid.
     */
    private static USDATimeline timeline() throws GeometryDataException {
        return USDATimeline.of(null, null, START_CODE, END_CODE, 0.0, 0.0, GeometryDataException::new);
    }

    /**
     * Adds a numeric sample.
     *
     * @param samples samples.
     * @param time    time.
     * @param values  values.
     * @throws GeometryDataException if it is not valid.
     */
    private static void add(final USDASamples samples, final double time, final double... values)
            throws GeometryDataException {
        samples.begin(time);
        for (final var value : values) {
            samples.add(value);
        }
        samples.end();
    }

    /**
     * Adds a token sample.
     *
     * @param samples samples.
     * @param time    time.
     * @param token   token.
     * @throws GeometryDataException if it is not valid.
     */
    private static void addToken(final USDASamples samples, final double time, final Object token)
            throws GeometryDataException {
        samples.begin(time);
        samples.addToken(token);
        samples.end();
    }

    /**
     * Gets the angle between two rotations.
     *
     * @param first  first quaternion.
     * @param second second quaternion.
     * @return angle in radians.
     */
    private static double angle(final double[] first, final double[] second) {
        final var a = new Quaternion(first[0], first[1], first[2], first[3]);
        final var b = new Quaternion(second[0], second[1], second[2], second[3]);
        a.normalize();
        b.normalize();
        final var difference = a.inverseAndReturnNew().multiplyAndReturnNew(b);
        final var vector = Math.sqrt(difference.getB() * difference.getB() + difference.getC() * difference.getC()
                + difference.getD() * difference.getD());
        return 2.0 * Math.atan2(vector, Math.abs(difference.getA()));
    }
}
