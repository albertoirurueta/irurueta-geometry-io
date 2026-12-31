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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.Quaternion;
import java.util.ArrayList;
import java.util.List;

/**
 * Converts any function of time into linear keyframes of glTF (spherical for rotations), adding keyframes where the
 * function is not linear. It is needed because glTF does not have B&eacute;zier curves, operations of transforms or
 * channels with different times for the values of one property, and {@code irurueta-geometry} has no resampling of
 * keyframe tracks.
 * <p>
 * The interval between two breakpoints of the function is halved until the linear interpolation differs from the
 * function at 1/4, 1/2 and 3/4 by at most the tolerance: 1e-4 rad for rotations, and otherwise 1e-4 of the range of the
 * values of the function (the largest range of its components). Each interval between breakpoints is divided in at least
 * 4 and at most 1024 parts, which bounds memory.
 * <p>
 * Keyframes can also be obtained with another {@link Criterion}, for values whose error is not measured one by one.
 */
final class GLTFTrackSampler {

    /**
     * Tolerance of the values, as a fraction of their range.
     */
    static final double RELATIVE_TOLERANCE = 1e-4;

    /**
     * Tolerance of rotations in radians.
     */
    static final double ROTATION_TOLERANCE = 1e-4;

    /**
     * Number of times that an interval between breakpoints is always halved.
     */
    static final int MIN_DEPTH = 2;

    /**
     * Maximum number of times that an interval between breakpoints is halved.
     */
    static final int MAX_DEPTH = 10;

    /**
     * Fraction of the largest absolute value below which differences are rounding errors.
     */
    private static final double ROUNDING_TOLERANCE = 1e-12;

    /**
     * Number of parts of each interval between breakpoints where the range of the values is measured.
     */
    private static final int RANGE_SAMPLES = 8;

    /**
     * Number of parts of an interval at whose limits its error is measured.
     */
    private static final int ERROR_PARTS = 4;

    /**
     * Factor between the arcsine of half the chord of two unit quaternions and the angle of the rotation between them.
     */
    private static final double CHORD_ANGLE_FACTOR = 4.0;

    /**
     * Function that is sampled.
     */
    private final Function function;

    /**
     * What the values of the function are, or null if there is a criterion.
     */
    private final Kind kind;

    /**
     * Number of values of the function.
     */
    private final int componentCount;

    /**
     * Criterion that replaces the one of the kind, or null.
     */
    private final Criterion criterion;

    /**
     * Times of the keyframes.
     */
    private final List<Float> times = new ArrayList<>();

    /**
     * Values of the keyframes.
     */
    private final List<double[]> keyframes = new ArrayList<>();

    /**
     * Largest error that is accepted.
     */
    private double tolerance;

    /**
     * Constructor.
     *
     * @param function       function that is sampled.
     * @param kind           what the values of the function are, or null.
     * @param componentCount number of values of the function.
     * @param criterion      criterion that replaces the one of the kind, or null.
     */
    private GLTFTrackSampler(final Function function, final Kind kind, final int componentCount,
                             final Criterion criterion) {
        this.function = function;
        this.kind = kind;
        this.componentCount = componentCount;
        this.criterion = criterion;
    }

    /**
     * Samples a function of time between its first and last breakpoints, cut to the interval from 0 to a duration. The
     * function must hold its value at the first breakpoint before it, and at the last one after it, so that the result
     * is a single keyframe at time 0 if all the breakpoints are out of the interval.
     *
     * @param function    the function, whose rotations are (a, b, c, d), scalar first.
     * @param breakpoints times where the function or its derivative can change abruptly, strictly increasing.
     * @param jumps       whether the function is discontinuous at each breakpoint, where it takes the value of the right
     *                    side. A jump gives two keyframes, the first one at the previous {@code float} time.
     * @param kind        what the values of the function are.
     * @param duration    end of the interval in seconds, finite and not negative.
     * @return a track with linear interpolation.
     * @throws IllegalArgumentException if an argument is null, there are no breakpoints, the arrays have different
     *                                  lengths, the duration is not valid, or a value does not fit in a {@code float}.
     */
    static GLTFTrack sample(final Function function, final double[] breakpoints, final boolean[] jumps,
                            final Kind kind, final double duration) {
        if (kind == null) {
            throw new IllegalArgumentException("kind must not be null");
        }
        checkArguments(function, breakpoints, jumps, duration);
        final var sampler = new GLTFTrackSampler(function, kind, kind.componentCount(), null);
        sampler.run(breakpoints, jumps, duration);
        return sampler.track();
    }

    /**
     * Samples a function as {@link #sample} does, with another criterion to add keyframes, and gets the keyframes
     * without creating a track.
     *
     * @param function       the function.
     * @param componentCount number of values of the function, at least one.
     * @param breakpoints    times where the function or its derivative can change abruptly, strictly increasing.
     * @param jumps          whether the function is discontinuous at each breakpoint.
     * @param duration       end of the interval in seconds, finite and not negative.
     * @param criterion      when keyframes are added.
     * @return the keyframes.
     * @throws IllegalArgumentException if an argument is null, there are no breakpoints or components, the arrays have
     *                                  different lengths or the duration is not valid.
     */
    static Keyframes keyframes(final Function function, final int componentCount, final double[] breakpoints,
                               final boolean[] jumps, final double duration, final Criterion criterion) {
        if (criterion == null || componentCount < 1) {
            throw new IllegalArgumentException("a criterion and at least one component are required");
        }
        checkArguments(function, breakpoints, jumps, duration);
        final var sampler = new GLTFTrackSampler(function, null, componentCount, criterion);
        sampler.run(breakpoints, jumps, duration);
        final var times = new float[sampler.times.size()];
        for (var i = 0; i < times.length; i++) {
            times[i] = sampler.times.get(i);
        }
        return new Keyframes(times, sampler.keyframes);
    }

    /**
     * Creates the keyframes.
     *
     * @param breakpoints times of the breakpoints.
     * @param jumps       whether there is a jump at each one.
     * @param duration    end of the interval.
     */
    private void run(final double[] breakpoints, final boolean[] jumps, final double duration) {
        final var first = breakpoints[0];
        final var last = breakpoints[breakpoints.length - 1];
        if (last < 0.0 || first > duration) {
            add(0.0f, evaluate(0.0));
            return;
        }

        final var start = Math.max(first, 0.0);
        final var end = Math.min(last, duration);
        final var points = new ArrayList<Double>();
        final var jumpPoints = new ArrayList<Boolean>();
        points.add(start);
        jumpPoints.add(false);
        for (var i = 0; i < breakpoints.length; i++) {
            final var time = breakpoints[i];
            if (time == start) {
                jumpPoints.set(0, jumps[i]);
            } else if (time > start && time < end) {
                points.add(time);
                jumpPoints.add(jumps[i]);
            }
        }
        if (end > start) {
            points.add(end);
            var jump = false;
            for (var i = 0; i < breakpoints.length; i++) {
                jump |= breakpoints[i] == end && jumps[i];
            }
            jumpPoints.add(jump);
        }

        if (criterion == null) {
            tolerance = kind.rotation() ? ROTATION_TOLERANCE : valueTolerance(points, jumpPoints);
        }

        addPoint(start, jumpPoints.getFirst());
        for (var i = 1; i < points.size(); i++) {
            final float from = times.getLast();
            final var time = points.get(i);
            final var jump = jumpPoints.get(i).booleanValue();
            final var to = jump ? Math.nextDown(time.floatValue()) : time.floatValue();
            if (to > from) {
                final var minimumDepth = criterion == null ? MIN_DEPTH
                        : criterion.minimumDepth(points.get(i - 1), time);
                subdivide(from, keyframes.getLast(), to, evaluate(jump ? Math.nextDown(time) : time), 0,
                        minimumDepth);
            } else if (!jump) {
                // the time is the same as the previous one as float, so the values of this one are kept
                add(to, evaluate(time));
            }
            if (jump) {
                add(time.floatValue(), evaluate(time));
            }
        }
    }

    /**
     * Adds the keyframes of the first breakpoint.
     *
     * @param time time of the breakpoint.
     * @param jump whether there is a jump at it.
     */
    private void addPoint(final double time, final boolean jump) {
        final var floatTime = (float) time;
        if (jump && floatTime > 0.0f) {
            add(Math.nextDown(floatTime), evaluate(Math.nextDown(time)));
        }
        add(floatTime, evaluate(time));
    }

    /**
     * Gets the tolerance of values that are not rotations from their range.
     *
     * @param points times of the breakpoints.
     * @param jumps  whether there is a jump at each one.
     * @return the tolerance.
     */
    private double valueTolerance(final List<Double> points, final List<Boolean> jumps) {
        final var minimum = evaluate(points.getFirst());
        final var maximum = minimum.clone();
        for (var i = 1; i < points.size(); i++) {
            final double from = points.get(i - 1);
            final double to = points.get(i);
            for (var j = 1; j <= RANGE_SAMPLES; j++) {
                var time = from + (to - from) * j / RANGE_SAMPLES;
                if (j == RANGE_SAMPLES) {
                    time = jumps.get(i) ? Math.nextDown(to) : to;
                }
                extend(minimum, maximum, evaluate(time));
            }
            extend(minimum, maximum, evaluate(to));
        }

        var range = 0.0;
        var magnitude = 0.0;
        for (var i = 0; i < minimum.length; i++) {
            range = Math.max(range, maximum[i] - minimum[i]);
            magnitude = Math.max(magnitude, Math.max(Math.abs(minimum[i]), Math.abs(maximum[i])));
        }
        return Math.max(range * RELATIVE_TOLERANCE, magnitude * ROUNDING_TOLERANCE);
    }

    /**
     * Adds the keyframes of an interval after its start, halving it while needed.
     *
     * @param from       time of the start, whose keyframe has been added.
     * @param fromValues values at the start.
     * @param to         time of the end.
     * @param toValues   values at the end.
     * @param depth        number of times that the interval has been halved.
     * @param minimumDepth number of times that it is always halved.
     */
    private void subdivide(final float from, final double[] fromValues, final float to, final double[] toValues,
                           final int depth, final int minimumDepth) {
        final var middle = (float) ((from + (double) to) / 2.0);
        if (depth < MAX_DEPTH && middle > from && middle < to
                && (depth < minimumDepth || !isLinear(from, fromValues, to, toValues))) {
            final var middleValues = evaluate(middle);
            subdivide(from, fromValues, middle, middleValues, depth + 1, minimumDepth);
            subdivide(middle, middleValues, to, toValues, depth + 1, minimumDepth);
        } else {
            add(to, toValues);
        }
    }

    /**
     * Indicates whether the interpolation of the values of the limits of an interval is close enough to the function.
     *
     * @param from       time of the start.
     * @param fromValues values at the start.
     * @param to         time of the end.
     * @param toValues   values at the end.
     * @return true if the error is within the tolerance.
     */
    private boolean isLinear(final float from, final double[] fromValues, final float to, final double[] toValues) {
        final var interpolated = new double[fromValues.length];
        for (var j = 1; j < ERROR_PARTS; j++) {
            final var fraction = (double) j / ERROR_PARTS;
            final var actual = evaluate(from + (to - (double) from) * fraction);
            if (criterion != null) {
                if (!criterion.isLinear(fromValues, toValues, fraction, actual)) {
                    return false;
                }
            } else if (kind.rotation()) {
                Quaternion.slerp(fromValues, 0, toValues, 0, fraction, interpolated, 0);
                if (angle(interpolated, actual) > tolerance) {
                    return false;
                }
            } else {
                for (var i = 0; i < actual.length; i++) {
                    final var value = fromValues[i] + (toValues[i] - fromValues[i]) * fraction;
                    if (Math.abs(value - actual[i]) > tolerance) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Evaluates the function.
     *
     * @param time time in seconds.
     * @return a new array with the values.
     */
    private double[] evaluate(final double time) {
        final var result = new double[componentCount];
        function.evaluate(time, result);
        return result;
    }

    /**
     * Adds a keyframe, or replaces the last one if the time is not after it.
     *
     * @param time   time of the keyframe.
     * @param values values of the keyframe.
     */
    private void add(final float time, final double[] values) {
        if (!times.isEmpty() && time <= times.getLast()) {
            keyframes.set(keyframes.size() - 1, values);
        } else {
            times.add(time);
            keyframes.add(values);
        }
    }

    /**
     * Creates the track of the keyframes that have been added.
     *
     * @return the track.
     */
    private GLTFTrack track() {
        final var components = kind.componentCount();
        final var allTimes = new double[times.size()];
        final var values = new double[allTimes.length * components];
        for (var i = 0; i < allTimes.length; i++) {
            allTimes[i] = times.get(i);
            System.arraycopy(keyframes.get(i), 0, values, i * components, components);
        }
        return GLTFTrack.of(GLTFTrack.Interpolation.LINEAR, components, kind.rotation(), allTimes, values, null,
                null);
    }

    /**
     * Checks the arguments that describe what is sampled.
     *
     * @param function    the function.
     * @param breakpoints times of the breakpoints.
     * @param jumps       whether there is a jump at each one.
     * @param duration    end of the interval.
     * @throws IllegalArgumentException if they are not valid.
     */
    private static void checkArguments(final Function function, final double[] breakpoints, final boolean[] jumps,
                                       final double duration) {
        if (function == null || breakpoints == null || jumps == null) {
            throw new IllegalArgumentException("arguments must not be null");
        }
        if (breakpoints.length == 0 || jumps.length != breakpoints.length) {
            throw new IllegalArgumentException("there must be breakpoints, with one jump flag each");
        }
        if (!(duration >= 0.0 && duration < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("duration must be finite and not negative: " + duration);
        }
    }

    /**
     * Extends the limits of some values.
     *
     * @param minimum smallest values.
     * @param maximum largest values.
     * @param values  new values.
     */
    private static void extend(final double[] minimum, final double[] maximum, final double[] values) {
        for (var i = 0; i < values.length; i++) {
            minimum[i] = Math.min(minimum[i], values[i]);
            maximum[i] = Math.max(maximum[i], values[i]);
        }
    }

    /**
     * Gets the angle of the rotation between two rotations.
     *
     * @param first  a unit quaternion.
     * @param second a quaternion, not zero.
     * @return angle in radians.
     */
    private static double angle(final double[] first, final double[] second) {
        var norm = 0.0;
        var dot = 0.0;
        for (var i = 0; i < first.length; i++) {
            norm += second[i] * second[i];
            dot += first[i] * second[i];
        }
        final var scale = (dot < 0.0 ? -1.0 : 1.0) / Math.sqrt(norm);
        var squared = 0.0;
        for (var i = 0; i < first.length; i++) {
            final var difference = first[i] - second[i] * scale;
            squared += difference * difference;
        }
        // the chord between unit quaternions is twice the sine of a quarter of the angle of the rotation
        return CHORD_ANGLE_FACTOR * Math.asin(Math.min(1.0, Math.sqrt(squared) / 2.0));
    }

    /**
     * A function of time.
     */
    interface Function {

        /**
         * Evaluates the function.
         *
         * @param time   time in seconds.
         * @param result array where the values are written.
         */
        void evaluate(double time, double[] result);
    }

    /**
     * When keyframes are added between two breakpoints.
     */
    interface Criterion {

        /**
         * Gets the number of times that the interval between two breakpoints is always halved. Values over
         * {@link #MAX_DEPTH} have no effect.
         *
         * @param from time of the first breakpoint.
         * @param to   time of the second one.
         * @return number of times.
         */
        int minimumDepth(double from, double to);

        /**
         * Indicates whether the interpolation of two keyframes is close enough to the function.
         *
         * @param from     values of the first keyframe.
         * @param to       values of the second one.
         * @param fraction position between them, from 0 to 1.
         * @param actual   values of the function at that position.
         * @return true if it is.
         */
        boolean isLinear(double[] from, double[] to, double fraction, double[] actual);
    }

    /**
     * Keyframes of a sampled function.
     *
     * @param times  times of the keyframes, strictly increasing.
     * @param values values of each keyframe.
     */
    record Keyframes(float[] times, List<double[]> values) {
    }

    /**
     * What the values of a function are.
     *
     * @param componentCount number of values, at least one.
     * @param rotation       whether they are a quaternion (a, b, c, d), which needs 4 values.
     */
    record Kind(int componentCount, boolean rotation) {

        /**
         * A rotation quaternion.
         */
        static final Kind ROTATION = new Kind(4, true);

        /**
         * Creates the kind of values that are interpolated each one on its own.
         *
         * @param componentCount number of values, at least one.
         * @return the kind.
         */
        static Kind values(final int componentCount) {
            return new Kind(componentCount, false);
        }
    }
}
