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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link USDATimeline}.
 */
class USDATimelineTest {

    /**
     * Declared time codes per second.
     */
    private static final double TIME_CODES_PER_SECOND = 10.0;

    /**
     * Declared frames per second.
     */
    private static final double FRAMES_PER_SECOND = 30.0;

    /**
     * Rate of a layer that declares none.
     */
    private static final double DEFAULT_RATE = 24.0;

    /**
     * Declared start time code.
     */
    private static final double START = 20.0;

    /**
     * Declared end time code.
     */
    private static final double END = 70.0;

    /**
     * Earliest sample.
     */
    private static final double EARLIEST = 5.0;

    /**
     * Latest sample.
     */
    private static final double LATEST = 101.0;

    /**
     * Time code after all the samples.
     */
    private static final double AFTER_SAMPLES = 200.0;

    /**
     * Time code before all the samples.
     */
    private static final double BEFORE_SAMPLES = 1.0;

    /**
     * Tolerance.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Seconds between the declared start and end.
     */
    private static final double DURATION = 5.0;

    /**
     * Seconds of the earliest sample.
     */
    private static final double EARLIEST_SECONDS = -1.5;

    /**
     * Seconds of the latest sample.
     */
    private static final double LATEST_SECONDS = 8.1;

    /**
     * Declared values are used before the samples and the frames per second.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenAllDeclared_usesDeclaredValues() throws GeometryDataException {
        final var timeline = of(TIME_CODES_PER_SECOND, FRAMES_PER_SECOND, START, END, EARLIEST, LATEST);

        assertEquals(TIME_CODES_PER_SECOND, timeline.rate());
        assertEquals(START, timeline.start());
        assertEquals(END, timeline.end());
        assertEquals(DURATION, timeline.duration(), TOLERANCE);
        assertEquals(EARLIEST_SECONDS, timeline.seconds(EARLIEST), TOLERANCE);
        assertEquals(LATEST_SECONDS, timeline.seconds(LATEST), TOLERANCE);
    }

    /**
     * Without time codes per second the frames per second are used.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenNoTimeCodesPerSecond_usesFramesPerSecond() throws GeometryDataException {
        final var timeline = of(null, FRAMES_PER_SECOND, null, null, EARLIEST, LATEST);

        assertEquals(FRAMES_PER_SECOND, timeline.rate());
        assertEquals(EARLIEST, timeline.start());
        assertEquals(LATEST, timeline.end());
        assertEquals((LATEST - EARLIEST) / FRAMES_PER_SECOND, timeline.duration(), TOLERANCE);
    }

    /**
     * Without a rate 24 is used.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenNoRate_usesDefault() throws GeometryDataException {
        final var timeline = of(null, null, START, null, EARLIEST, LATEST);

        assertEquals(DEFAULT_RATE, timeline.rate());
        assertEquals(START, timeline.start());
        assertEquals(LATEST, timeline.end());
    }

    /**
     * The end can be declared while the start comes from the samples.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenOnlyEndDeclared_takesStartFromSamples() throws GeometryDataException {
        final var timeline = of(null, null, null, END, EARLIEST, LATEST);

        assertEquals(EARLIEST, timeline.start());
        assertEquals(END, timeline.end());
    }

    /**
     * A declared start after all the samples is also the end, instead of failing.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenOnlyStartDeclaredAfterSamples_endsAtStart() throws GeometryDataException {
        final var timeline = of(null, null, AFTER_SAMPLES, null, EARLIEST, LATEST);

        assertEquals(AFTER_SAMPLES, timeline.start());
        assertEquals(AFTER_SAMPLES, timeline.end());
    }

    /**
     * A declared end before all the samples is also the start, instead of failing.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenOnlyEndDeclaredBeforeSamples_startsAtEnd() throws GeometryDataException {
        final var timeline = of(null, null, null, BEFORE_SAMPLES, EARLIEST, LATEST);

        assertEquals(BEFORE_SAMPLES, timeline.start());
        assertEquals(BEFORE_SAMPLES, timeline.end());
    }

    /**
     * Without samples nor declared times the range is empty at 0.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenNoSamples_returnsEmptyRangeAtZero() throws GeometryDataException {
        final var timeline = of(null, null, null, null, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);

        assertEquals(0.0, timeline.start());
        assertEquals(0.0, timeline.duration());
    }

    /**
     * Without samples the end is the declared start.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenNoSamplesAndStart_endsAtStart() throws GeometryDataException {
        final var timeline = of(null, null, START, null, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY);

        assertEquals(START, timeline.end());
        assertEquals(0.0, timeline.duration());
    }

    /**
     * An end equal to the start is an empty animation.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void of_whenEndEqualsStart_hasNoDuration() throws GeometryDataException {
        final var timeline = of(null, null, START, START, EARLIEST, LATEST);

        assertEquals(0.0, timeline.duration());
    }

    /**
     * An end lower than the start fails.
     */
    @Test
    void of_whenEndLowerThanStart_throwsGeometryDataException() {
        final var e = assertThrows(GeometryDataException.class,
                () -> of(null, null, END, START, EARLIEST, LATEST));
        assertTrue(e.getMessage().contains("lower"));
    }

    /**
     * A rate that is not positive and finite fails, whichever declares it.
     *
     * @param rate rate.
     */
    @ParameterizedTest
    @ValueSource(doubles = {0.0, -1.0, Double.NaN, Double.POSITIVE_INFINITY})
    void of_whenWrongRate_throwsGeometryDataException(final double rate) {
        assertThrows(GeometryDataException.class,
                () -> of(rate, FRAMES_PER_SECOND, null, null, EARLIEST, LATEST));
        assertThrows(GeometryDataException.class, () -> of(null, rate, null, null, EARLIEST, LATEST));
    }

    /**
     * A start or an end that is not finite fails.
     *
     * @param time time.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void of_whenStartOrEndNotFinite_throwsGeometryDataException(final double time) {
        assertThrows(GeometryDataException.class, () -> of(null, null, time, null, EARLIEST, LATEST));
        assertThrows(GeometryDataException.class, () -> of(null, null, null, time, EARLIEST, LATEST));
    }

    /**
     * A duration that is not finite fails.
     */
    @Test
    void of_whenDurationNotFinite_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> of(Double.MIN_VALUE, null, null, null, EARLIEST, LATEST));
    }

    /**
     * Creates the times of a layer.
     *
     * @param timeCodesPerSecond time codes per second.
     * @param framesPerSecond    frames per second.
     * @param start              start.
     * @param end                end.
     * @param earliest           earliest sample.
     * @param latest             latest sample.
     * @return the times.
     * @throws GeometryDataException if they are not valid.
     */
    private static USDATimeline of(final Double timeCodesPerSecond, final Double framesPerSecond, final Double start,
                                   final Double end, final double earliest, final double latest)
            throws GeometryDataException {
        return USDATimeline.of(timeCodesPerSecond, framesPerSecond, start, end, earliest, latest,
                GeometryDataException::new);
    }
}
