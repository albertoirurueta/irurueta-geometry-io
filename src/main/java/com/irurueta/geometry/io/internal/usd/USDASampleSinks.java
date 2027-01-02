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
import java.util.Arrays;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * Receivers of the parser that hold small numeric data in the heap: the time samples of an attribute, only its earliest
 * sample, or a numeric array.
 */
final class USDASampleSinks {

    /**
     * Numbers kept of the earliest sample. It is one more than those of a matrix, the largest value that is read, so
     * that a larger one still has a wrong count.
     */
    private static final int MAX_EARLIEST_NUMBERS = 17;

    /**
     * Prevents instantiation.
     */
    private USDASampleSinks() {
    }

    /**
     * Creates the sink that keeps all the samples of an attribute.
     *
     * @param samples empty samples of the attribute, which are filled.
     * @param times   receives the time of each sample.
     * @param target  receives the samples when all of them have been read, even if there is none.
     * @return the sink.
     */
    static USDAParser.TimeSampleSink all(final USDASamples samples, final DoubleConsumer times,
                                         final Consumer<USDASamples> target) {
        return new All(samples, times, target);
    }

    /**
     * Creates the sink that only keeps the earliest sample of an attribute, which is all that a reading uses of an
     * attribute that is not animated. If its time is repeated, the last one wins.
     *
     * @param samples empty samples of the attribute, where the earliest one is added.
     * @param target  receives the samples when all of them have been read, even if there is none.
     * @return the sink.
     */
    static USDAParser.TimeSampleSink earliest(final USDASamples samples, final Consumer<USDASamples> target) {
        return new Earliest(samples, target);
    }

    /**
     * Creates the sink of a numeric array that is held in the heap.
     *
     * @param samples empty samples of the attribute, used to check and hold the values.
     * @param target  receives the numbers, flattened.
     * @return the sink.
     * @throws GeometryDataException if the samples cannot be started.
     */
    static USDAParser.ArraySink array(final USDASamples samples, final Consumer<double[]> target)
            throws GeometryDataException {
        samples.begin(0.0);
        return new Numbers(samples, target);
    }

    /**
     * Sink of all the samples.
     *
     * @param samples samples that are filled.
     * @param times   receives the time of each sample.
     * @param target  receives the samples.
     */
    private record All(USDASamples samples, DoubleConsumer times, Consumer<USDASamples> target)
            implements USDAParser.TimeSampleSink {

        @Override
        public void begin(final double time) throws GeometryDataException {
            samples.begin(time);
            times.accept(time);
        }

        @Override
        public void integer(final long value) throws GeometryDataException {
            samples.add(value);
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            samples.add(value);
        }

        @Override
        public void value(final Object value) {
            samples.addToken(value);
        }

        @Override
        public void endSample() throws GeometryDataException {
            samples.end();
        }

        @Override
        public void end(final Map<String, Object> metadata) {
            target.accept(samples);
        }

        @Override
        public boolean isInHeap() {
            return true;
        }
    }

    /**
     * Sink of the earliest sample.
     */
    private static final class Earliest implements USDAParser.TimeSampleSink {

        /**
         * Samples where the earliest one is added.
         */
        private final USDASamples samples;

        /**
         * Receives the samples.
         */
        private final Consumer<USDASamples> target;

        /**
         * Numbers of the sample that is being read.
         */
        private final double[] numbers = new double[MAX_EARLIEST_NUMBERS];

        /**
         * Time of the sample that is being read.
         */
        private double time;

        /**
         * Number of numbers of the sample that is being read.
         */
        private int count;

        /**
         * Value of the sample that is being read, if it is not made of numbers.
         */
        private Object token;

        /**
         * True if the sample that is being read is not made of numbers.
         */
        private boolean tokenSample;

        /**
         * Time of the earliest sample.
         */
        private double earliestTime = Double.POSITIVE_INFINITY;

        /**
         * Numbers of the earliest sample, or null if it is not made of numbers.
         */
        private double[] earliestNumbers;

        /**
         * Value of the earliest sample, if it is not made of numbers.
         */
        private Object earliestToken;

        /**
         * True if there is some sample.
         */
        private boolean found;

        /**
         * Constructor.
         *
         * @param samples samples where the earliest one is added.
         * @param target  receives the samples.
         */
        Earliest(final USDASamples samples, final Consumer<USDASamples> target) {
            this.samples = samples;
            this.target = target;
        }

        @Override
        public void begin(final double newTime) {
            time = newTime;
            count = 0;
            token = null;
            tokenSample = false;
        }

        @Override
        public void integer(final long value) {
            number((double) value);
        }

        @Override
        public void number(final double value) {
            if (count < numbers.length) {
                numbers[count++] = value;
            }
        }

        @Override
        public void value(final Object value) {
            tokenSample = true;
            token = value;
        }

        @Override
        public void endSample() {
            if (time <= earliestTime) {
                earliestTime = time;
                earliestNumbers = tokenSample ? null : Arrays.copyOf(numbers, count);
                earliestToken = token;
                found = true;
            }
        }

        @Override
        public void end(final Map<String, Object> metadata) throws GeometryDataException {
            if (found) {
                samples.begin(earliestTime);
                if (earliestNumbers == null) {
                    samples.addToken(earliestToken);
                } else {
                    for (final var number : earliestNumbers) {
                        samples.add(number);
                    }
                }
                samples.end();
            }
            target.accept(samples);
        }
    }

    /**
     * Sink of a numeric array.
     *
     * @param samples samples with a sample that has been started.
     * @param target  receives the numbers.
     */
    private record Numbers(USDASamples samples, Consumer<double[]> target) implements USDAParser.ArraySink {

        @Override
        public void integer(final long value) throws GeometryDataException {
            samples.add(value);
        }

        @Override
        public void number(final double value) throws GeometryDataException {
            samples.add(value);
        }

        @Override
        public void end(final Map<String, Object> metadata) throws GeometryDataException {
            samples.end();
            target.accept(samples.valuesAt(0));
        }

        @Override
        public boolean isInHeap() {
            return true;
        }
    }
}
