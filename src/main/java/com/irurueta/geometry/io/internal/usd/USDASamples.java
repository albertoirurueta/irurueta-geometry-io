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

import com.irurueta.geometry.io.GeometryDataException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.IntStream;

/**
 * Time samples of one attribute: the times, in time codes, and the numbers or the token of each sample.
 * <p>
 * A sample is given with {@link #begin(double)}, its values with {@link #add(double)} (numbers, flattened) or
 * {@link #addToken(Object)} (tokens, strings and {@code None}), and {@link #end()}. Samples can be given in any order:
 * they are read back sorted by time, and the last one given wins if a time is repeated. A sample that is
 * {@code None} is blocked. All samples that are not blocked must have the same number of values, and either all of
 * them are numbers or all are tokens.
 * <p>
 * Values are held in the heap, in primitive arrays.
 */
final class USDASamples {

    /**
     * End of the error message of samples that have both numbers and tokens.
     */
    private static final String MIXED_SAMPLES = " mixes numbers and tokens in its samples";

    /**
     * Largest length of an array.
     */
    private static final int MAX_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Initial length of the arrays.
     */
    private static final int INITIAL_LENGTH = 16;

    /**
     * Number of numbers of a sample that is a token or is blocked.
     */
    private static final int NOT_NUMERIC = -1;

    /**
     * Name of the attribute.
     */
    private final String name;

    /**
     * Creates the exception of an error from its message.
     */
    private final Function<String, GeometryDataException> errors;

    /**
     * Times of the samples, in the order in which they were given.
     */
    private double[] times = new double[INITIAL_LENGTH];

    /**
     * Position in the values of the first number of each sample.
     */
    private int[] starts = new int[INITIAL_LENGTH];

    /**
     * Number of numbers of each sample, or {@link #NOT_NUMERIC}.
     */
    private int[] lengths = new int[INITIAL_LENGTH];

    /**
     * Numbers of all samples.
     */
    private double[] values = new double[INITIAL_LENGTH];

    /**
     * Token of each sample, null if it has numbers or is blocked.
     */
    private final List<Object> tokens = new ArrayList<>();

    /**
     * Number of samples given.
     */
    private int count;

    /**
     * Number of numbers of all samples.
     */
    private int valueCount;

    /**
     * Number of numbers of each numeric sample, or {@link #NOT_NUMERIC} while there is none.
     */
    private int width = NOT_NUMERIC;

    /**
     * Whether some sample is a token.
     */
    private boolean hasTokens;

    /**
     * Whether the sample being given has a token or is blocked.
     */
    private boolean tokenSample;

    /**
     * Token of the sample being given.
     */
    private Object token;

    /**
     * Samples sorted by time without repeated times, or null if they have to be sorted.
     */
    private int[] order;

    /**
     * Creates the samples of an attribute.
     *
     * @param name   name of the attribute, used in messages.
     * @param errors creates the exception of an error from its message; it is expected to add the path of the prim.
     */
    USDASamples(final String name, final Function<String, GeometryDataException> errors) {
        this.name = name;
        this.errors = errors;
    }

    /**
     * Gets the name of the attribute.
     *
     * @return name of the attribute.
     */
    String name() {
        return name;
    }

    /**
     * Starts a sample.
     *
     * @param time time of the sample in time codes.
     * @throws GeometryDataException if the time is not finite or there are too many samples.
     */
    void begin(final double time) throws GeometryDataException {
        if (!Double.isFinite(time)) {
            throw errors.apply(name + " has a time that is not finite");
        }
        if (count == times.length) {
            final var length = newLength(count, count + 1L);
            times = Arrays.copyOf(times, length);
            starts = Arrays.copyOf(starts, length);
            lengths = Arrays.copyOf(lengths, length);
        }
        // adding zero turns -0.0 into 0.0, so that both are the same time
        times[count] = time + 0.0;
        starts[count] = valueCount;
        tokenSample = false;
        token = null;
    }

    /**
     * Adds a number to the sample that was started.
     *
     * @param value number.
     * @throws GeometryDataException if the number is not finite or there are too many numbers.
     */
    void add(final double value) throws GeometryDataException {
        if (!Double.isFinite(value)) {
            throw errors.apply(name + " has a value that is not finite");
        }
        if (valueCount == values.length) {
            values = Arrays.copyOf(values, newLength(valueCount, valueCount + 1L));
        }
        values[valueCount++] = value;
    }

    /**
     * Sets the value of the sample that was started when it is not made of numbers.
     *
     * @param value token, string or list of them, or null if the sample is blocked ({@code None}).
     */
    void addToken(final Object value) {
        tokenSample = true;
        token = value;
    }

    /**
     * Ends the sample that was started.
     *
     * @throws GeometryDataException if the sample has another number of values than the previous ones, or mixes
     *                               numbers and tokens with them.
     */
    void end() throws GeometryDataException {
        final var length = valueCount - starts[count];
        if (tokenSample) {
            hasTokens |= token != null;
            if (length != 0 || (token != null && width != NOT_NUMERIC)) {
                throw errors.apply(name + MIXED_SAMPLES);
            }
            lengths[count] = NOT_NUMERIC;
        } else {
            if (hasTokens) {
                throw errors.apply(name + MIXED_SAMPLES);
            }
            if (width != NOT_NUMERIC && length != width) {
                throw errors.apply(name + " has samples with different numbers of values: " + width + " and "
                        + length);
            }
            width = length;
            lengths[count] = length;
        }
        tokens.add(token);
        token = null;
        count++;
        order = null;
    }

    /**
     * Indicates whether there are no samples.
     *
     * @return true if there are none.
     */
    boolean isEmpty() {
        return count == 0;
    }

    /**
     * Gets the number of samples with different times.
     *
     * @return number of samples.
     */
    int size() {
        return order().length;
    }

    /**
     * Gets the number of numbers of each numeric sample.
     *
     * @return number of values, or zero if there is no numeric sample.
     */
    int width() {
        return Math.max(width, 0);
    }

    /**
     * Gets the time of a sample.
     *
     * @param index position of the sample by time.
     * @return time in time codes.
     * @throws IndexOutOfBoundsException if there is no such sample.
     */
    double timeAt(final int index) {
        return times[order()[index]];
    }

    /**
     * Indicates whether a sample is blocked, that is, it is {@code None}.
     *
     * @param index position of the sample by time.
     * @return true if it is blocked.
     * @throws IndexOutOfBoundsException if there is no such sample.
     */
    boolean isBlocked(final int index) {
        final var sample = order()[index];
        return lengths[sample] == NOT_NUMERIC && tokens.get(sample) == null;
    }

    /**
     * Gets the token of a sample.
     *
     * @param index position of the sample by time.
     * @return the token, or null if the sample is numeric or blocked.
     * @throws IndexOutOfBoundsException if there is no such sample.
     */
    Object tokenAt(final int index) {
        return tokens.get(order()[index]);
    }

    /**
     * Gets a number of a sample.
     *
     * @param index     position of the sample by time.
     * @param component position of the number in the sample.
     * @return the number.
     * @throws IndexOutOfBoundsException if there is no such sample or it has no such number.
     */
    double valueAt(final int index, final int component) {
        final var sample = order()[index];
        return values[starts[sample] + Objects.checkIndex(component, lengths[sample])];
    }

    /**
     * Gets the numbers of a sample.
     *
     * @param index position of the sample by time.
     * @return a copy of the numbers, or null if the sample is a token or is blocked.
     * @throws IndexOutOfBoundsException if there is no such sample.
     */
    double[] valuesAt(final int index) {
        final var sample = order()[index];
        final var length = lengths[sample];
        return length == NOT_NUMERIC ? null : Arrays.copyOfRange(values, starts[sample], starts[sample] + length);
    }

    /**
     * Gets the samples sorted by time, keeping the last one given of each time.
     *
     * @return positions of the samples.
     */
    private int[] order() {
        if (order == null) {
            var sorted = IntStream.range(0, count);
            if (!IntStream.range(1, count).allMatch(i -> times[i - 1] < times[i])) {
                // the sort is stable, hence samples of the same time keep the order in which they were given
                final var all = sorted.boxed().sorted(Comparator.comparingDouble((Integer i) -> times[i]))
                        .mapToInt(Integer::intValue).toArray();
                sorted = IntStream.range(0, count)
                        .filter(i -> i == count - 1 || times[all[i]] != times[all[i + 1]])
                        .map(i -> all[i]);
            }
            order = sorted.toArray();
        }
        return order;
    }

    /**
     * Gets the new length of a full array.
     *
     * @param length current length.
     * @param needed length that is needed.
     * @return the new length.
     * @throws GeometryDataException if an array cannot be that long.
     */
    private int newLength(final int length, final long needed) throws GeometryDataException {
        if (needed > MAX_LENGTH) {
            throw errors.apply(name + " has too many samples");
        }
        return (int) Math.min(MAX_LENGTH, Math.max(needed, 2L * length));
    }
}
