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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.statistics.UniformRandomizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Random;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Tests of {@link USDASamples}.
 */
class USDASamplesTest {

    /**
     * Seed of the random order.
     */
    private static final long SEED = 123456L;

    /**
     * Number of samples of the tests with many samples.
     */
    private static final int MANY = 1000;

    /**
     * Name of the attribute.
     */
    private static final String NAME = "xformOp:translate";

    /**
     * Value given last for the second time.
     */
    private static final double LAST_AT_SECOND_TIME = 3.0;

    /**
     * Value given last for the first time.
     */
    private static final double LAST_AT_FIRST_TIME = 4.0;

    /**
     * Time that equals zero.
     */
    private static final double NEGATIVE_ZERO = -0.0;

    /**
     * A new instance has no samples.
     */
    @Test
    void constructor_whenNoSamples_isEmpty() {
        final var samples = create();

        assertEquals(NAME, samples.name());
        assertTrue(samples.isEmpty());
        assertEquals(0, samples.size());
        assertEquals(0, samples.width());
    }

    /**
     * Samples given in random order are read sorted by time.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void size_whenRandomOrder_sortsByTime() throws GeometryDataException {
        final var times = new ArrayList<>(IntStream.range(0, MANY).boxed().toList());
        Collections.shuffle(times, new Random(SEED));
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var samples = create();
        final var expected = new double[MANY];
        for (final var time : times) {
            expected[time] = randomizer.nextDouble(-1.0, 1.0);
            add(samples, time, expected[time], time);
        }

        assertEquals(MANY, samples.size());
        assertEquals(2, samples.width());
        for (var i = 0; i < MANY; i++) {
            assertEquals(i, samples.timeAt(i));
            assertEquals(expected[i], samples.valueAt(i, 0));
            assertArrayEquals(new double[]{expected[i], i}, samples.valuesAt(i));
            assertFalse(samples.isBlocked(i));
            assertNull(samples.tokenAt(i));
        }
    }

    /**
     * The last sample given of a repeated time wins.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void valueAt_whenRepeatedTimes_returnsLastGiven() throws GeometryDataException {
        final var samples = create();
        add(samples, 2.0, 1.0);
        add(samples, 0.0, 2.0);
        add(samples, 2.0, LAST_AT_SECOND_TIME);
        add(samples, NEGATIVE_ZERO, LAST_AT_FIRST_TIME);

        assertEquals(2, samples.size());
        assertEquals(LAST_AT_FIRST_TIME, samples.valueAt(0, 0));
        assertEquals(LAST_AT_SECOND_TIME, samples.valueAt(1, 0));
    }

    /**
     * Samples added after reading are sorted too.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void timeAt_whenAddedAfterReading_sortsAgain() throws GeometryDataException {
        final var samples = create();
        add(samples, 2.0, 1.0);
        assertEquals(2.0, samples.timeAt(0));

        add(samples, 1.0, 2.0);

        assertEquals(1.0, samples.timeAt(0));
        assertEquals(2, samples.size());
    }

    /**
     * Tokens and blocked samples are kept.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void tokenAt_whenTokens_returnsTokensAndBlocked() throws GeometryDataException {
        final var samples = create();
        addToken(samples, 1.0, "invisible");
        addToken(samples, 0.0, null);

        assertTrue(samples.isBlocked(0));
        assertNull(samples.tokenAt(0));
        assertNull(samples.valuesAt(0));
        assertFalse(samples.isBlocked(1));
        assertEquals("invisible", samples.tokenAt(1));
        assertEquals(0, samples.width());
    }

    /**
     * A blocked sample does not have to have the number of values of the others.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void isBlocked_whenNumericAndBlocked_marksBlocked() throws GeometryDataException {
        final var samples = create();
        addToken(samples, 0.0, null);
        add(samples, 1.0, 1.0, 2.0);
        addToken(samples, 2.0, null);

        assertTrue(samples.isBlocked(0));
        assertFalse(samples.isBlocked(1));
        assertTrue(samples.isBlocked(2));
        assertEquals(2, samples.width());
    }

    /**
     * Reading a value that a sample does not have fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void valueAt_whenNoSuchValue_throwsIndexOutOfBoundsException() throws GeometryDataException {
        final var samples = create();
        add(samples, 0.0, 1.0);

        assertThrows(IndexOutOfBoundsException.class, () -> samples.valueAt(0, 1));
        assertThrows(IndexOutOfBoundsException.class, () -> samples.valueAt(1, 0));
    }

    /**
     * A time that is not finite fails.
     *
     * @param time time.
     */
    @ParameterizedTest
    @ValueSource(doubles = {Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY})
    void begin_whenTimeNotFinite_throwsGeometryDataException(final double time) {
        final var samples = create();

        final var e = assertThrows(GeometryDataException.class, () -> samples.begin(time));
        assertTrue(e.getMessage().contains(NAME));
    }

    /**
     * A value that is not finite fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void add_whenValueNotFinite_throwsGeometryDataException() throws GeometryDataException {
        final var samples = create();
        samples.begin(0.0);

        assertThrows(GeometryDataException.class, () -> samples.add(Double.NaN));
    }

    /**
     * Samples with different numbers of values fail.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void end_whenDifferentNumberOfValues_throwsGeometryDataException() throws GeometryDataException {
        final var samples = create();
        add(samples, 0.0, 1.0, 2.0);
        samples.begin(1.0);
        samples.add(1.0);

        final var e = assertThrows(GeometryDataException.class, samples::end);
        assertTrue(e.getMessage().contains(NAME));
    }

    /**
     * Numbers after tokens fail.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void end_whenNumbersAfterTokens_throwsGeometryDataException() throws GeometryDataException {
        final var samples = create();
        addToken(samples, 0.0, "a");
        samples.begin(1.0);
        samples.add(1.0);

        assertThrows(GeometryDataException.class, samples::end);
    }

    /**
     * Tokens after numbers fail.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void end_whenTokensAfterNumbers_throwsGeometryDataException() throws GeometryDataException {
        final var samples = create();
        add(samples, 0.0, 1.0);
        samples.begin(1.0);
        samples.addToken("a");

        assertThrows(GeometryDataException.class, samples::end);
    }

    /**
     * A sample with both numbers and a token fails.
     *
     * @throws GeometryDataException if reading the samples fails.
     */
    @Test
    void end_whenNumberAndTokenInSample_throwsGeometryDataException() throws GeometryDataException {
        final var samples = create();
        samples.begin(0.0);
        samples.add(1.0);
        samples.addToken("a");

        assertThrows(GeometryDataException.class, samples::end);
    }

    /**
     * Creates the samples of the tests.
     *
     * @return the samples.
     */
    private static USDASamples create() {
        return new USDASamples(NAME, GeometryDataException::new);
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
}
