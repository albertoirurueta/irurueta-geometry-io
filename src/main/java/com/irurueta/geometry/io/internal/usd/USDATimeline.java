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
import java.util.function.Function;

/**
 * Times of an animated layer: the rate of time codes, the range of the animation and the conversion of time codes to
 * seconds, which are {@code (timeCode - start) / rate}.
 * <p>
 * The rate is {@code timeCodesPerSecond}, else {@code framesPerSecond}, else 24. The start is {@code startTimeCode}, or
 * the earliest sample if it is not declared, and the end is {@code endTimeCode}, or the latest sample. Samples out of
 * the range are converted as any other.
 */
final class USDATimeline {

    /**
     * Time codes per second of a layer that does not declare them.
     */
    private static final double DEFAULT_RATE = 24.0;

    /**
     * Time codes per second.
     */
    private final double rate;

    /**
     * Time code of the start.
     */
    private final double start;

    /**
     * Time code of the end.
     */
    private final double end;

    /**
     * Constructor.
     *
     * @param rate  time codes per second.
     * @param start time code of the start.
     * @param end   time code of the end.
     */
    private USDATimeline(final double rate, final double start, final double end) {
        this.rate = rate;
        this.start = start;
        this.end = end;
    }

    /**
     * Creates the times of a layer.
     * <p>
     * A layer without samples gives the earliest sample as positive infinity and the latest one as negative infinity.
     * Then a start that is not declared is 0, and an end that is not declared is the start. When only one of them is
     * declared and all the samples are beyond it, the other one is the declared one, so the animation has no duration.
     *
     * @param timeCodesPerSecond declared {@code timeCodesPerSecond}, or null.
     * @param framesPerSecond    declared {@code framesPerSecond}, or null.
     * @param startTimeCode      declared {@code startTimeCode}, or null.
     * @param endTimeCode        declared {@code endTimeCode}, or null.
     * @param earliest           time code of the earliest sample of the layer.
     * @param latest             time code of the latest sample of the layer.
     * @param errors             creates the exception of an error from its message.
     * @return the times.
     * @throws GeometryDataException if the rate is not positive and finite, the start or the end is not finite, the
     *                               end is lower than the start or the duration is not finite.
     */
    static USDATimeline of(final Double timeCodesPerSecond, final Double framesPerSecond, final Double startTimeCode,
                           final Double endTimeCode, final double earliest, final double latest,
                           final Function<String, GeometryDataException> errors) throws GeometryDataException {
        var rate = DEFAULT_RATE;
        if (timeCodesPerSecond != null) {
            rate = timeCodesPerSecond;
        } else if (framesPerSecond != null) {
            rate = framesPerSecond;
        }
        if (!(rate > 0.0 && Double.isFinite(rate))) {
            throw errors.apply("The time codes per second must be positive and finite: " + rate);
        }
        final var sampled = earliest <= latest;
        var start = sampled ? earliest : 0.0;
        if (startTimeCode != null) {
            start = startTimeCode;
        }
        var end = sampled ? latest : start;
        if (endTimeCode != null) {
            end = endTimeCode;
            if (startTimeCode == null) {
                // the samples are all after the declared end
                start = Math.min(start, end);
            }
        } else {
            // the samples are all before the declared start
            end = Math.max(end, start);
        }
        if (!Double.isFinite(start) || !Double.isFinite(end)) {
            throw errors.apply("The start and end time codes must be finite: " + start + " and " + end);
        }
        if (end < start) {
            throw errors.apply("The end time code " + end + " is lower than the start time code " + start);
        }
        if (!Double.isFinite((end - start) / rate)) {
            throw errors.apply("The duration of the animation is not finite");
        }
        return new USDATimeline(rate, start, end);
    }

    /**
     * Gets the number of time codes per second.
     *
     * @return the rate.
     */
    double rate() {
        return rate;
    }

    /**
     * Gets the time code of the start of the animation, which is at zero seconds.
     *
     * @return the start.
     */
    double start() {
        return start;
    }

    /**
     * Gets the time code of the end of the animation.
     *
     * @return the end.
     */
    double end() {
        return end;
    }

    /**
     * Gets the duration of the animation.
     *
     * @return duration in seconds, zero or more.
     */
    double duration() {
        return seconds(end);
    }

    /**
     * Converts a time code into seconds.
     *
     * @param timeCode time code.
     * @return seconds from the start of the animation, negative before it.
     */
    double seconds(final double timeCode) {
        return (timeCode - start) / rate;
    }
}
