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

import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import java.util.Arrays;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.ToDoubleBiFunction;
import java.util.function.ToDoubleFunction;
import java.util.stream.DoubleStream;

/**
 * Keyframes of a numeric attribute: times in seconds and the same number of values for each one, linearly interpolated
 * or held. The values at the ends are held outside the times.
 * <p>
 * Instances are immutable: operations give new curves. A curve gives an {@link AnimationChannel} with
 * {@link #toChannel(AnimationTarget)}; channels of other targets with the same keyframes share them with
 * {@link AnimationChannel#withTarget(AnimationTarget)}.
 * <p>
 * What a linear channel cannot represent is resampled with {@link #resample(Mapping, int)} and
 * {@link #resampleRotation(int)}, which add keyframes until the error is at most 1e-6.
 */
final class USDACurve {

    /**
     * Limit of keyframes of a resampled curve.
     */
    static final int MAX_KEYFRAMES = 1048576;

    /**
     * Largest error of a resampled curve.
     */
    private static final double MAX_ERROR = 1e-6;

    /**
     * Largest error at the checked points, lower than {@link #MAX_ERROR} because the error between them can be
     * slightly larger.
     */
    private static final double CHECKED_ERROR = 0.9 * MAX_ERROR;

    /**
     * Number of parts into which a segment is divided to check its error.
     */
    private static final int CHECKED_PARTS = 8;

    /**
     * Largest number of times that a segment is divided in halves.
     */
    private static final int MAX_DEPTH = 32;

    /**
     * Text before a wrong number of values in an error message.
     */
    private static final String VALUES_SEPARATOR = " values: ";

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_VALUES = 4;

    /**
     * Factor of the angle of a rotation from the arc sine of half the chord between two unit quaternions.
     */
    private static final double CHORD_ANGLE_FACTOR = 4.0;

    /**
     * Name of the animated attribute.
     */
    private final String name;

    /**
     * Times in seconds, strictly increasing.
     */
    private final double[] times;

    /**
     * Values of all keyframes.
     */
    private final double[] values;

    /**
     * Number of values of each keyframe.
     */
    private final int componentCount;

    /**
     * Whether values are held instead of linearly interpolated.
     */
    private final boolean held;

    /**
     * Creates the exception of an error from its message.
     */
    private final Function<String, GeometryDataException> errors;

    /**
     * Constructor of a curve that owns its arrays.
     *
     * @param name   name of the animated attribute.
     * @param times  times in seconds.
     * @param values values of all keyframes.
     * @param held   whether values are held.
     * @param errors creates the exception of an error from its message.
     */
    private USDACurve(final String name, final double[] times, final double[] values, final boolean held,
                      final Function<String, GeometryDataException> errors) {
        this.name = name;
        this.times = times;
        this.values = values;
        componentCount = values.length / times.length;
        this.held = held;
        this.errors = errors;
    }

    /**
     * Creates a linear curve. Arrays are copied.
     *
     * @param name   name of the animated attribute, used in messages.
     * @param times  times in seconds.
     * @param values values of all keyframes, the same number for each one.
     * @param errors creates the exception of an error from its message; it is expected to add the path of the prim.
     * @return the curve.
     * @throws GeometryDataException if there are no keyframes or values, the times are not finite and strictly
     *                               increasing, or the number of values is not a multiple of that of times.
     */
    static USDACurve linear(final String name, final double[] times, final double[] values,
                            final Function<String, GeometryDataException> errors) throws GeometryDataException {
        return create(name, times.clone(), values.clone(), false, errors);
    }

    /**
     * Creates a curve that holds each value until the next keyframe. Arrays are copied.
     *
     * @param name   name of the animated attribute, used in messages.
     * @param times  times in seconds.
     * @param values values of all keyframes, the same number for each one.
     * @param errors creates the exception of an error from its message; it is expected to add the path of the prim.
     * @return the curve.
     * @throws GeometryDataException if there are no keyframes or values, the times are not finite and strictly
     *                               increasing, or the number of values is not a multiple of that of times.
     */
    static USDACurve step(final String name, final double[] times, final double[] values,
                          final Function<String, GeometryDataException> errors) throws GeometryDataException {
        return create(name, times.clone(), values.clone(), true, errors);
    }

    /**
     * Creates the linear curve of the numeric samples of an attribute.
     *
     * @param samples  samples.
     * @param timeline times of the layer.
     * @param errors   creates the exception of an error from its message; it is expected to add the path of the prim.
     * @return the curve.
     * @throws GeometryDataException if there are no samples, some is blocked, is not numeric or is empty, or their
     *                               times in seconds are not distinct.
     */
    static USDACurve of(final USDASamples samples, final USDATimeline timeline,
                        final Function<String, GeometryDataException> errors) throws GeometryDataException {
        final var size = samples.size();
        final var width = samples.width();
        final var total = (long) size * width;
        if (total > Integer.MAX_VALUE) {
            throw errors.apply(samples.name() + " has too many values");
        }
        final var times = new double[size];
        final var values = new double[(int) total];
        for (var i = 0; i < size; i++) {
            if (samples.isBlocked(i)) {
                throw errors.apply(samples.name() + " has a blocked sample at time " + samples.timeAt(i));
            }
            final var sample = samples.valuesAt(i);
            if (sample == null) {
                throw errors.apply(samples.name() + " must be numeric");
            }
            times[i] = timeline.seconds(samples.timeAt(i));
            System.arraycopy(sample, 0, values, i * width, width);
        }
        return create(samples.name(), times, values, false, errors);
    }

    /**
     * Creates the held curve of one value of the token samples of an attribute.
     *
     * @param samples  samples.
     * @param timeline times of the layer.
     * @param valueOf  gives the value of a token, which is null for a blocked sample.
     * @param errors   creates the exception of an error from its message; it is expected to add the path of the prim.
     * @return the curve.
     * @throws GeometryDataException if there are no samples or their times in seconds are not distinct.
     */
    static USDACurve ofTokens(final USDASamples samples, final USDATimeline timeline,
                              final ToDoubleFunction<Object> valueOf,
                              final Function<String, GeometryDataException> errors) throws GeometryDataException {
        final var size = samples.size();
        final var times = new double[size];
        final var values = new double[size];
        for (var i = 0; i < size; i++) {
            times[i] = timeline.seconds(samples.timeAt(i));
            values[i] = valueOf.applyAsDouble(samples.tokenAt(i));
        }
        return create(samples.name(), times, values, true, errors);
    }

    /**
     * Gets the number of keyframes.
     *
     * @return number of keyframes, at least one.
     */
    int size() {
        return times.length;
    }

    /**
     * Gets the number of values of each keyframe.
     *
     * @return number of values, at least one.
     */
    int componentCount() {
        return componentCount;
    }

    /**
     * Indicates whether values are held instead of linearly interpolated.
     *
     * @return true if they are held.
     */
    boolean isHeld() {
        return held;
    }

    /**
     * Gets the times of the keyframes.
     *
     * @return a copy of the times in seconds.
     */
    double[] times() {
        return times.clone();
    }

    /**
     * Gets the values of all keyframes.
     *
     * @return a copy of the values.
     */
    double[] values() {
        return values.clone();
    }

    /**
     * Gets the values at a time: interpolated or held between keyframes, and held outside them.
     *
     * @param time time in seconds.
     * @return a new array with the values.
     */
    double[] valuesAt(final double time) {
        final var position = Arrays.binarySearch(times, time);
        final var last = times.length - 1;
        if (position >= 0) {
            return keyframe(position);
        }
        final var next = -position - 1;
        if (next == 0 || next > last || held) {
            return keyframe(Math.max(0, next - 1));
        }
        return lerp(keyframe(next - 1), keyframe(next), (time - times[next - 1]) / (times[next] - times[next - 1]));
    }

    /**
     * Chooses the values of each keyframe: value {@code i} of the result is value {@code components[i]} of this curve.
     *
     * @param components positions of the values of this curve, at least one.
     * @return the curve.
     * @throws IllegalArgumentException  if no value is chosen.
     * @throws IndexOutOfBoundsException if a position is out of range.
     */
    USDACurve select(final int... components) {
        if (components.length == 0) {
            throw new IllegalArgumentException("at least one value must be chosen");
        }
        final var result = new double[Math.multiplyExact(times.length, components.length)];
        var index = 0;
        for (var k = 0; k < times.length; k++) {
            for (final var component : components) {
                result[index++] = values[k * componentCount + Objects.checkIndex(component, componentCount)];
            }
        }
        return new USDACurve(name, times, result, held, errors);
    }

    /**
     * Multiplies the values of each keyframe.
     *
     * @param factors one factor for all values, or one for each value of a keyframe.
     * @return the curve.
     * @throws IllegalArgumentException if there is another number of factors.
     */
    USDACurve scale(final double... factors) {
        if (factors.length != 1 && factors.length != componentCount) {
            throw new IllegalArgumentException("there must be 1 or " + componentCount + " factors: " + factors.length);
        }
        final var result = new double[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = values[i] * factors[factors.length == 1 ? 0 : i % componentCount];
        }
        return new USDACurve(name, times, result, held, errors);
    }

    /**
     * Negates all values.
     *
     * @return the curve.
     */
    USDACurve negate() {
        return scale(-1.0);
    }

    /**
     * Joins the values of this curve and those of another one, at the times of both. Both are evaluated at the times
     * that they do not have, hence they keep their shape.
     *
     * @param other curve with the same interpolation.
     * @return a curve whose values are those of this one followed by those of the other one.
     * @throws IllegalArgumentException if one curve is held and the other one is not.
     */
    USDACurve merge(final USDACurve other) {
        if (held != other.held) {
            throw new IllegalArgumentException("both curves must have the same interpolation");
        }
        final var union = DoubleStream.concat(Arrays.stream(times), Arrays.stream(other.times)).sorted().distinct()
                .toArray();
        final var components = componentCount + other.componentCount;
        final var result = new double[Math.multiplyExact(union.length, components)];
        for (var k = 0; k < union.length; k++) {
            System.arraycopy(valuesAt(union[k]), 0, result, k * components, componentCount);
            System.arraycopy(other.valuesAt(union[k]), 0, result, k * components + componentCount,
                    other.componentCount);
        }
        return new USDACurve(name, union, result, held, errors);
    }

    /**
     * Gets a curve of a function of the values of this one, such that its interpolation differs from the function of
     * the interpolated values at most 1e-6 in each value. A segment is divided in halves until it does, which is
     * checked at several points. A held curve only has its values converted.
     *
     * @param function function of the values of a keyframe. It must give the same number of values for any keyframe.
     * @param limit    limit of keyframes, such as {@link #MAX_KEYFRAMES}.
     * @return the curve.
     * @throws GeometryDataException if the function fails or gives a value that is not finite, or the curve needs more
     *                               keyframes than the limit or than doubles can tell apart.
     */
    USDACurve resample(final Mapping function, final int limit) throws GeometryDataException {
        return new Resampler((segment, fraction) -> {
            final var result = function.apply(fraction == 0.0
                    ? keyframe(segment) : lerp(keyframe(segment), keyframe(segment + 1), fraction));
            if (!Arrays.stream(result).allMatch(Double::isFinite)) {
                throw errors.apply(name + " gives a value that is not finite");
            }
            return result;
        }, USDACurve::maximumDifference, false, limit).run();
    }

    /**
     * Gets a curve of quaternions (a, b, c, d) whose values can be interpolated one by one, as the quaternion of an
     * operation of a transform is, instead of spherically: after normalizing them, the rotation differs at most 1e-6
     * radians from the spherical interpolation of this curve. Quaternions are normalized, and their signs are aligned
     * so that the shortest path is followed. A held curve only has its quaternions normalized and aligned.
     *
     * @param limit limit of keyframes, such as {@link #MAX_KEYFRAMES}.
     * @return the curve.
     * @throws GeometryDataException if a quaternion is zero or has a norm that is not finite, or the curve needs more
     *                               keyframes than the limit or than doubles can tell apart.
     * @throws IllegalStateException if the curve does not have four values for each keyframe.
     */
    USDACurve resampleRotation(final int limit) throws GeometryDataException {
        if (componentCount != QUATERNION_VALUES) {
            throw new IllegalStateException("a quaternion has " + QUATERNION_VALUES + VALUES_SEPARATOR
                    + componentCount);
        }
        for (var k = 0; k < times.length; k++) {
            final var norm = norm(keyframe(k));
            if (!(norm > 0.0 && Double.isFinite(norm))) {
                throw errors.apply(name + " must be a quaternion that is not zero and has a finite norm");
            }
        }
        return new Resampler((segment, fraction) -> {
            final var start = keyframe(segment);
            final var result = new double[QUATERNION_VALUES];
            Quaternion.slerp(start, 0, fraction == 0.0 ? start : keyframe(segment + 1), 0, fraction, result, 0);
            return result;
        }, USDACurve::rotationAngle, true, limit).run();
    }

    /**
     * Creates the channel of this curve: a step one if it is held, and a linear one otherwise.
     *
     * @param target what the channel animates, with as many values as this curve, or all the morph weights of a node.
     * @return the channel.
     * @throws IllegalArgumentException if the target has another number of values.
     * @throws GeometryDataException    if the values cannot make a channel of the target.
     */
    AnimationChannel toChannel(final AnimationTarget target) throws GeometryDataException {
        final var expected = target.getComponentCount();
        final var allWeights = expected == 0
                && target.getProperty() == AnimationChannel.Property.MORPH_WEIGHTS;
        if (!allWeights && expected != componentCount) {
            throw new IllegalArgumentException("the target must have " + componentCount + VALUES_SEPARATOR + expected);
        }
        try {
            return held ? AnimationChannel.step(target, times, values) : AnimationChannel.linear(target, times, values);
        } catch (final IllegalArgumentException e) {
            throw errors.apply(name + ": " + e.getMessage());
        }
    }

    /**
     * Creates a curve that owns its arrays, checking them.
     *
     * @param name   name of the animated attribute.
     * @param times  times.
     * @param values values.
     * @param held   whether values are held.
     * @param errors creates the exception of an error from its message.
     * @return the curve.
     * @throws GeometryDataException if they are not valid.
     */
    private static USDACurve create(final String name, final double[] times, final double[] values,
                                    final boolean held, final Function<String, GeometryDataException> errors)
            throws GeometryDataException {
        if (times.length == 0 || values.length == 0 || values.length % times.length != 0) {
            throw errors.apply(name + " must have the same number of values, at least one, at each time");
        }
        for (var k = 0; k < times.length; k++) {
            if (!Double.isFinite(times[k]) || (k > 0 && times[k] <= times[k - 1])) {
                throw errors.apply(name + " has times that are not finite and increasing in seconds");
            }
        }
        return new USDACurve(name, times, values, held, errors);
    }

    /**
     * Interpolates linearly two arrays.
     *
     * @param start    values at 0.
     * @param end      values at 1.
     * @param fraction fraction between both.
     * @return a new array.
     */
    private static double[] lerp(final double[] start, final double[] end, final double fraction) {
        final var result = new double[start.length];
        for (var i = 0; i < start.length; i++) {
            result[i] = (1.0 - fraction) * start[i] + fraction * end[i];
        }
        return result;
    }

    /**
     * Gets the largest difference between the values of two arrays.
     *
     * @param first  first array.
     * @param second second array, of the same length.
     * @return the difference.
     */
    private static double maximumDifference(final double[] first, final double[] second) {
        var result = 0.0;
        for (var i = 0; i < first.length; i++) {
            result = Math.max(result, Math.abs(first[i] - second[i]));
        }
        return result;
    }

    /**
     * Gets the angle between the rotations of two quaternions of the same hemisphere.
     *
     * @param first  first quaternion, which does not need to be normalized.
     * @param second unit quaternion.
     * @return angle in radians.
     */
    private static double rotationAngle(final double[] first, final double[] second) {
        final var norm = norm(first);
        var sum = 0.0;
        for (var i = 0; i < QUATERNION_VALUES; i++) {
            final var difference = first[i] / norm - second[i];
            sum += difference * difference;
        }
        // the arc sine of the chord is accurate for small angles, unlike the arc cosine of the dot product
        return CHORD_ANGLE_FACTOR * Math.asin(Math.min(1.0, Math.sqrt(sum) / 2.0));
    }

    /**
     * Gets the norm of an array.
     *
     * @param array array.
     * @return the norm.
     */
    private static double norm(final double[] array) {
        return Math.sqrt(Arrays.stream(array).map(v -> v * v).sum());
    }

    /**
     * Gets the values of a keyframe.
     *
     * @param index position of the keyframe.
     * @return a new array.
     */
    private double[] keyframe(final int index) {
        return Arrays.copyOfRange(values, index * componentCount, (index + 1) * componentCount);
    }

    /**
     * Function of the values of a keyframe.
     */
    @FunctionalInterface
    interface Mapping {

        /**
         * Computes the function.
         *
         * @param values values of a keyframe, which can be modified.
         * @return the result.
         * @throws GeometryDataException if the values are not valid.
         */
        double[] apply(double[] values) throws GeometryDataException;
    }

    /**
     * Exact values of a resampled curve.
     */
    @FunctionalInterface
    private interface Exact {

        /**
         * Computes the values at a point of a segment.
         *
         * @param segment  segment, or the only keyframe.
         * @param fraction fraction of the segment, from 0 to 1.
         * @return a new array with the values.
         * @throws GeometryDataException if they cannot be computed.
         */
        double[] at(int segment, double fraction) throws GeometryDataException;
    }

    /**
     * Adds keyframes to a curve until its interpolation is close to the exact values.
     */
    private final class Resampler {

        /**
         * Exact values.
         */
        private final Exact exact;

        /**
         * Error between interpolated and exact values.
         */
        private final ToDoubleBiFunction<double[], double[]> error;

        /**
         * Whether values are quaternions, whose signs have to be aligned.
         */
        private final boolean rotation;

        /**
         * Limit of keyframes.
         */
        private final int limit;

        /**
         * Times of the result.
         */
        private double[] newTimes = new double[times.length];

        /**
         * Values of each keyframe of the result.
         */
        private double[][] newValues = new double[times.length][];

        /**
         * Number of keyframes of the result.
         */
        private int count;

        /**
         * Constructor.
         *
         * @param exact    exact values.
         * @param error    error between interpolated and exact values.
         * @param rotation whether values are quaternions.
         * @param limit    limit of keyframes.
         */
        private Resampler(final Exact exact, final ToDoubleBiFunction<double[], double[]> error,
                          final boolean rotation, final int limit) {
            this.exact = exact;
            this.error = error;
            this.rotation = rotation;
            this.limit = limit;
        }

        /**
         * Computes the resampled curve.
         *
         * @return the curve.
         * @throws GeometryDataException if it cannot be computed.
         */
        private USDACurve run() throws GeometryDataException {
            add(times[0], exact.at(0, 0.0));
            for (var k = 0; k < times.length - 1; k++) {
                if (held) {
                    add(times[k + 1], exact.at(k + 1, 0.0));
                } else {
                    divide(k, 0.0, newValues[count - 1], 1.0, aligned(exact.at(k, 1.0), newValues[count - 1]), 0);
                }
            }
            if (held && rotation) {
                for (var k = 1; k < count; k++) {
                    newValues[k] = aligned(newValues[k], newValues[k - 1]);
                }
            }
            final var width = newValues[0].length;
            final var result = new double[Math.multiplyExact(count, width)];
            for (var k = 0; k < count; k++) {
                System.arraycopy(newValues[k], 0, result, k * width, width);
            }
            return new USDACurve(name, Arrays.copyOf(newTimes, count), result, held, errors);
        }

        /**
         * Adds the keyframes of a part of a segment after its start, which has been added.
         *
         * @param segment       segment.
         * @param startFraction fraction where the part starts.
         * @param start         values at the start.
         * @param endFraction   fraction where the part ends.
         * @param end           values at the end.
         * @param depth         number of times that the segment has been divided.
         * @throws GeometryDataException if the keyframes cannot be computed.
         */
        private void divide(final int segment, final double startFraction, final double[] start,
                            final double endFraction, final double[] end, final int depth)
                throws GeometryDataException {
            if (isClose(segment, startFraction, start, endFraction, end)) {
                add(times[segment] + (times[segment + 1] - times[segment]) * endFraction, end);
                return;
            }
            if (depth == MAX_DEPTH) {
                throw errors.apply(name + " cannot be resampled: it is not continuous");
            }
            final var middleFraction = (startFraction + endFraction) / 2.0;
            final var middle = aligned(exact.at(segment, middleFraction), start);
            divide(segment, startFraction, start, middleFraction, middle, depth + 1);
            divide(segment, middleFraction, middle, endFraction, end, depth + 1);
        }

        /**
         * Indicates whether the linear interpolation of a part of a segment is close to the exact values.
         *
         * @param segment       segment.
         * @param startFraction fraction where the part starts.
         * @param start         values at the start.
         * @param endFraction   fraction where the part ends.
         * @param end           values at the end.
         * @return true if it is close at all checked points.
         * @throws GeometryDataException if the exact values cannot be computed.
         */
        private boolean isClose(final int segment, final double startFraction, final double[] start,
                                final double endFraction, final double[] end) throws GeometryDataException {
            for (var i = 1; i < CHECKED_PARTS; i++) {
                final var part = (double) i / CHECKED_PARTS;
                final var value = aligned(exact.at(segment, startFraction + (endFraction - startFraction) * part),
                        start);
                if (error.applyAsDouble(lerp(start, end, part), value) > CHECKED_ERROR) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Changes the sign of a quaternion of a rotation if it is not in the hemisphere of a reference. Other values
         * are not modified.
         *
         * @param value     values.
         * @param reference reference.
         * @return the values.
         */
        private double[] aligned(final double[] value, final double[] reference) {
            if (rotation) {
                var dot = 0.0;
                for (var i = 0; i < QUATERNION_VALUES; i++) {
                    dot += value[i] * reference[i];
                }
                if (dot < 0.0) {
                    return Arrays.stream(value).map(v -> -v).toArray();
                }
            }
            return value;
        }

        /**
         * Adds a keyframe to the result.
         *
         * @param time  time.
         * @param value values.
         * @throws GeometryDataException if there are too many keyframes or the time is not after the previous one.
         */
        private void add(final double time, final double[] value) throws GeometryDataException {
            if (count >= limit) {
                throw errors.apply(name + " needs more than " + limit + " keyframes");
            }
            if (count > 0 && time <= newTimes[count - 1]) {
                throw errors.apply(name + " cannot be resampled: its keyframes are too close");
            }
            if (count == newTimes.length) {
                final var length = (int) Math.min(limit, 2L * count);
                newTimes = Arrays.copyOf(newTimes, length);
                newValues = Arrays.copyOf(newValues, length);
            }
            newTimes[count] = time;
            newValues[count++] = value;
        }
    }
}
