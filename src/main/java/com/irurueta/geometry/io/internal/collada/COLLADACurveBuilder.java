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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import java.util.Arrays;
import java.util.Objects;

/**
 * Converts the sampler of a COLLADA animation into a curve that can give channels of any target.
 * <p>
 * Each keyframe has its own interpolation, which applies to the segment starting at it, hence that of the last
 * keyframe is ignored. The segment from keyframe {@code i} to {@code i + 1} uses the output and {@code OUT_TANGENT}
 * of {@code i} and the {@code IN_TANGENT} of {@code i + 1}. For {@code BEZIER} those tangents are the first and second
 * control points, in absolute terms. For {@code HERMITE} they are derivatives over the segment.
 * <p>
 * Tangents can be given in three layouts for {@code n} output values: a time followed by {@code n} values, a time and
 * a value for each output value, or only {@code n} values, in which case control times are at one and two thirds of
 * the segment.
 */
final class COLLADACurveBuilder {

    /**
     * Number of control points per segment that divide it into equal parts of time, plus one.
     */
    private static final int THIRDS = 3;

    /**
     * Start of the messages about wrong numbers of values.
     */
    private static final String EXPECTED = "there must be ";

    /**
     * Text of the messages between the number of keyframes and that of values.
     */
    private static final String KEYFRAMES_NOT = " keyframes, not ";

    /**
     * End of the messages about wrong numbers of values.
     */
    private static final String VALUES_SUFFIX = " values";

    /**
     * Start of the messages that identify the animation.
     */
    private static final String ANIMATION_PREFIX = "animation ";

    /**
     * Separator between the animation and the message.
     */
    private static final String MESSAGE_SEPARATOR = ": ";

    /**
     * Constructor.
     */
    private COLLADACurveBuilder() {
    }

    /**
     * Creates a curve from the keyframes of a sampler. Arrays are not modified nor kept.
     *
     * @param animationId    id of the animation, for error messages.
     * @param times          times of the keyframes in seconds ({@code INPUT}).
     * @param outputs        values of the keyframes ({@code OUTPUT}), {@code stride} for each one.
     * @param stride         number of values of each keyframe.
     * @param interpolations name of the interpolation of each keyframe, or null (all of them or a single one) for
     *                       {@code LINEAR}.
     * @param inTangents     incoming tangents, or null if there are none.
     * @param outTangents    outgoing tangents, or null if there are none.
     * @return the curve.
     * @throws GeometryDataException if there are no keyframes, the times are not finite or do not increase, a number
     *                               of values is wrong, a value or a used tangent is not finite, an interpolation is
     *                               not supported, or a {@code BEZIER} or {@code HERMITE} segment has no tangents.
     */
    static Curve build(final String animationId, final double[] times, final double[] outputs, final int stride,
                       final String[] interpolations, final Tangents inTangents, final Tangents outTangents)
            throws GeometryDataException {
        checkKeyframes(animationId, times, outputs, stride);
        final var count = times.length;
        if (interpolations != null && interpolations.length != count) {
            throw error(animationId, EXPECTED + count + " interpolations, not " + interpolations.length);
        }

        final var segments = count - 1;
        final var types = new Segment[segments];
        var curved = false;
        for (var k = 0; k < segments; k++) {
            types[k] = parse(animationId, interpolations == null ? null : interpolations[k]);
            curved |= types[k] == Segment.BEZIER || types[k] == Segment.HERMITE;
        }
        if (!curved) {
            return new Curve(animationId, stride, times.clone(), outputs.clone(), types, null);
        }

        if (inTangents == null || outTangents == null) {
            throw error(animationId, "BEZIER and HERMITE interpolations require IN_TANGENT and OUT_TANGENT");
        }
        checkTangents(animationId, inTangents, count, stride);
        checkTangents(animationId, outTangents, count, stride);

        final var controls = new Controls(segments * stride);
        for (var k = 0; k < segments; k++) {
            if (types[k] != Segment.BEZIER && types[k] != Segment.HERMITE) {
                continue;
            }
            for (var j = 0; j < stride; j++) {
                final var index = k * stride + j;
                controls.startTimes[index] = outTangents.time(k, j, stride);
                controls.startValues[index] = outTangents.value(k, j, stride);
                controls.endTimes[index] = inTangents.time(k + 1, j, stride);
                controls.endValues[index] = inTangents.value(k + 1, j, stride);
                checkFiniteTangent(animationId, outTangents, controls.startTimes[index], controls.startValues[index],
                        stride);
                checkFiniteTangent(animationId, inTangents, controls.endTimes[index], controls.endValues[index],
                        stride);
            }
            if (types[k] == Segment.HERMITE && (outTangents.stride != stride || inTangents.stride != stride)) {
                // tangents with times make a curve that only Bezier can represent
                toBezier(times, outputs, stride, k, controls);
                types[k] = Segment.BEZIER;
            }
        }
        return new Curve(animationId, stride, times.clone(), outputs.clone(), types, controls);
    }

    /**
     * Checks the times and values of the keyframes.
     *
     * @param animationId id of the animation.
     * @param times       times.
     * @param outputs     values.
     * @param stride      number of values of each keyframe.
     * @throws GeometryDataException if they are wrong.
     */
    private static void checkKeyframes(final String animationId, final double[] times, final double[] outputs,
                                       final int stride) throws GeometryDataException {
        if (times.length == 0) {
            throw error(animationId, "there are no keyframes");
        }
        if (stride < 1 || outputs.length != (long) times.length * stride) {
            throw error(animationId, EXPECTED + stride + " output values for each of the " + times.length
                    + KEYFRAMES_NOT + outputs.length + VALUES_SUFFIX);
        }
        for (var k = 0; k < times.length; k++) {
            if (!Double.isFinite(times[k]) || (k > 0 && times[k] <= times[k - 1])) {
                throw error(animationId, "times must be finite and increasing");
            }
        }
        for (final var output : outputs) {
            if (!Double.isFinite(output)) {
                throw error(animationId, "output values must be finite");
            }
        }
    }

    /**
     * Checks the layout and the number of values of tangents.
     *
     * @param animationId id of the animation.
     * @param tangents    tangents.
     * @param count       number of keyframes.
     * @param stride      number of output values of each keyframe.
     * @throws GeometryDataException if they are wrong.
     */
    private static void checkTangents(final String animationId, final Tangents tangents, final int count,
                                      final int stride) throws GeometryDataException {
        final var tangentStride = tangents.stride;
        if (tangentStride != stride && tangentStride != stride + 1 && tangentStride != 2L * stride) {
            throw error(animationId, "tangents of " + tangentStride + " values do not fit outputs of " + stride
                    + VALUES_SUFFIX);
        }
        if (tangents.values.length != (long) count * tangentStride) {
            throw error(animationId, EXPECTED + tangentStride + " tangent values for each of the " + count
                    + KEYFRAMES_NOT + tangents.values.length + VALUES_SUFFIX);
        }
    }

    /**
     * Checks a tangent that is used.
     *
     * @param animationId id of the animation.
     * @param tangents    tangents it belongs to.
     * @param time        time of the tangent, which is NaN if the layout has no times.
     * @param value       value of the tangent.
     * @param stride      number of output values of each keyframe.
     * @throws GeometryDataException if it is not finite.
     */
    private static void checkFiniteTangent(final String animationId, final Tangents tangents, final double time,
                                           final double value, final int stride) throws GeometryDataException {
        if (!Double.isFinite(value) || (tangents.stride != stride && !Double.isFinite(time))) {
            throw error(animationId, "tangents must be finite");
        }
    }

    /**
     * Gets the interpolation of a segment.
     *
     * @param animationId id of the animation.
     * @param name        name of the interpolation, or null.
     * @return the interpolation.
     * @throws GeometryDataException if it is not supported.
     */
    private static Segment parse(final String animationId, final String name) throws GeometryDataException {
        if (name == null) {
            return Segment.LINEAR;
        }
        return switch (name) {
            case "STEP" -> Segment.STEP;
            case "LINEAR" -> Segment.LINEAR;
            case "BEZIER" -> Segment.BEZIER;
            case "HERMITE" -> Segment.HERMITE;
            default -> throw error(animationId, "unsupported interpolation " + name
                    + ". Supported ones are LINEAR, BEZIER, HERMITE and STEP");
        };
    }

    /**
     * Converts the tangents of a Hermite segment, which have times or not, into Bezier control points.
     *
     * @param times    times of the keyframes.
     * @param values   values of the keyframes.
     * @param stride   number of values of each keyframe.
     * @param segment  segment to convert.
     * @param controls tangents of all segments, which become control points for this one.
     */
    private static void toBezier(final double[] times, final double[] values, final int stride, final int segment,
                                 final Controls controls) {
        for (var j = 0; j < stride; j++) {
            final var index = segment * stride + j;
            controls.startValues[index] = values[index] + controls.startValues[index] / THIRDS;
            controls.endValues[index] = values[index + stride] - controls.endValues[index] / THIRDS;
            // a missing time stays NaN, which stands for a third of the segment
            controls.startTimes[index] = times[segment] + controls.startTimes[index] / THIRDS;
            controls.endTimes[index] = times[segment + 1] - controls.endTimes[index] / THIRDS;
        }
    }

    /**
     * Creates the exception of a wrong animation.
     *
     * @param animationId id of the animation.
     * @param message     what is wrong.
     * @return the exception.
     */
    private static GeometryDataException error(final String animationId, final String message) {
        return new GeometryDataException(ANIMATION_PREFIX + animationId + MESSAGE_SEPARATOR + message);
    }

    /**
     * Tangents of the keyframes of a sampler, as they are in the file. The array is not copied.
     *
     * @param values values of all keyframes.
     * @param stride number of values of each keyframe.
     */
    record Tangents(double[] values, int stride) {

        /**
         * Gets the time of a tangent.
         *
         * @param keyframe   keyframe.
         * @param component  output value the tangent is of.
         * @param components number of output values of each keyframe.
         * @return the time, or NaN if the layout has no times.
         */
        private double time(final int keyframe, final int component, final int components) {
            if (stride == components) {
                return Double.NaN;
            }
            final var start = keyframe * stride;
            return values[stride == components + 1 ? start : start + 2 * component];
        }

        /**
         * Gets the value of a tangent.
         *
         * @param keyframe   keyframe.
         * @param component  output value the tangent is of.
         * @param components number of output values of each keyframe.
         * @return the value.
         */
        private double value(final int keyframe, final int component, final int components) {
            final var start = keyframe * stride;
            if (stride == components) {
                return values[start + component];
            }
            return values[stride == components + 1 ? start + 1 + component : start + 2 * component + 1];
        }
    }

    /**
     * An immutable curve, independent of what it animates. Its transformations give new curves.
     */
    static final class Curve {

        /**
         * Id of the animation, for error messages.
         */
        private final String animationId;

        /**
         * Number of values of each keyframe.
         */
        private final int componentCount;

        /**
         * Times of the keyframes.
         */
        private final double[] times;

        /**
         * Values of the keyframes.
         */
        private final double[] values;

        /**
         * Interpolation of each segment.
         */
        private final Segment[] types;

        /**
         * Control points or tangents of the segments, or null if no segment needs them.
         */
        private final Controls controls;

        /**
         * Constructor. Arrays are kept and must not be modified.
         *
         * @param animationId    id of the animation.
         * @param componentCount number of values of each keyframe.
         * @param times          times of the keyframes.
         * @param values         values of the keyframes.
         * @param types          interpolation of each segment.
         * @param controls       control points or tangents, or null.
         */
        private Curve(final String animationId, final int componentCount, final double[] times,
                      final double[] values, final Segment[] types, final Controls controls) {
            this.animationId = animationId;
            this.componentCount = componentCount;
            this.times = times;
            this.values = values;
            this.types = types;
            this.controls = controls;
        }

        /**
         * Gets the number of values of each keyframe.
         *
         * @return number of values.
         */
        int getComponentCount() {
            return componentCount;
        }

        /**
         * Gets the time of the last keyframe.
         *
         * @return time in seconds.
         */
        double getLastTime() {
            return times[times.length - 1];
        }

        /**
         * Multiplies each value by a factor, as to convert degrees to radians.
         *
         * @param factors one factor for each value.
         * @return the curve.
         * @throws IllegalArgumentException if the number of factors is wrong.
         */
        Curve scale(final double[] factors) {
            return map(factors, new double[componentCount]);
        }

        /**
         * Replaces each value {@code v} by {@code factor * v + offset}.
         *
         * @param factors one factor for each value.
         * @param offsets one offset for each value.
         * @return the curve.
         * @throws IllegalArgumentException if the number of factors or offsets is wrong.
         */
        Curve map(final double[] factors, final double[] offsets) {
            if (factors.length != componentCount || offsets.length != componentCount) {
                throw new IllegalArgumentException(EXPECTED + componentCount + " factors and offsets");
            }
            final var newValues = new double[values.length];
            for (var i = 0; i < values.length; i++) {
                final var j = i % componentCount;
                newValues[i] = factors[j] * values[i] + offsets[j];
            }
            if (controls == null) {
                return new Curve(animationId, componentCount, times, newValues, types, null);
            }

            final var length = controls.startValues.length;
            final var startValues = new double[length];
            final var endValues = new double[length];
            for (var i = 0; i < length; i++) {
                final var j = i % componentCount;
                // Hermite tangents are differences, which have no offset
                final var offset = types[i / componentCount] == Segment.HERMITE ? 0.0 : offsets[j];
                startValues[i] = factors[j] * controls.startValues[i] + offset;
                endValues[i] = factors[j] * controls.endValues[i] + offset;
            }
            return new Curve(animationId, componentCount, times, newValues, types,
                    new Controls(controls.startTimes, startValues, controls.endTimes, endValues));
        }

        /**
         * Chooses the values of each keyframe: value {@code i} of the result is value {@code order[i]} of this curve.
         * It can reorder them, as matrices given by rows, or keep only some of them.
         *
         * @param order positions of the values of this curve, at least one.
         * @return the curve.
         * @throws IllegalArgumentException if no value is chosen.
         * @throws IndexOutOfBoundsException if a position is out of range.
         */
        Curve reorder(final int[] order) {
            if (order.length == 0) {
                throw new IllegalArgumentException("at least one value must be chosen");
            }
            final var newControls = controls == null ? null : new Controls(
                    select(controls.startTimes, order), select(controls.startValues, order),
                    select(controls.endTimes, order), select(controls.endValues, order));
            return new Curve(animationId, order.length, times, select(values, order), types, newControls);
        }

        /**
         * Keeps the keyframes that affect a range of time, and shifts times so that the range starts at 0. Segments
         * are not cut, so the curve can start before 0 and end after the end of the range.
         *
         * @param start start of the range.
         * @param end   end of the range, not lower than the start.
         * @return the curve.
         * @throws IllegalArgumentException if the end is lower than the start or a bound is NaN.
         */
        Curve clip(final double start, final double end) {
            if (!(end >= start)) {
                throw new IllegalArgumentException("the range " + start + " to " + end + " is not valid");
            }
            // binary searches, because many clips can use a long curve
            final var startPosition = Arrays.binarySearch(times, start);
            // the last keyframe that is not after the start, or the first one
            final var first = startPosition >= 0 ? startPosition : Math.max(0, -startPosition - 2);
            final var endPosition = Arrays.binarySearch(times, end);
            // the first keyframe from there that is not before the end, or the last one
            final var lastKept = Math.max(first,
                    Math.min(times.length - 1, endPosition >= 0 ? endPosition : -endPosition - 1));

            final var newTimes = shift(Arrays.copyOfRange(times, first, lastKept + 1), start);
            final var from = first * componentCount;
            final var to = lastKept * componentCount;
            final var newControls = controls == null ? null : new Controls(
                    shift(Arrays.copyOfRange(controls.startTimes, from, to), start),
                    Arrays.copyOfRange(controls.startValues, from, to),
                    shift(Arrays.copyOfRange(controls.endTimes, from, to), start),
                    Arrays.copyOfRange(controls.endValues, from, to));
            return new Curve(animationId, componentCount, newTimes,
                    Arrays.copyOfRange(values, from, to + componentCount), Arrays.copyOfRange(types, first, lastKept),
                    newControls);
        }

        /**
         * Creates the channel of this curve for a target. A curve whose segments have the same interpolation gives a
         * channel of that interpolation, and otherwise a Bezier one. Copies for other targets can share the keyframes
         * with {@link AnimationChannel#withTarget(AnimationTarget)}.
         *
         * @param target what the channel animates, with as many values as this curve.
         * @return the channel.
         * @throws IllegalArgumentException if the target has another number of values.
         * @throws GeometryDataException    if the keyframes cannot make a channel, because values or times are not
         *                                  valid after the transformations.
         */
        AnimationChannel toChannel(final AnimationTarget target) throws GeometryDataException {
            if (target.getComponentCount() != componentCount) {
                throw new IllegalArgumentException("the target must have " + componentCount + " values: "
                        + target.getComponentCount());
            }
            try {
                if (all(Segment.LINEAR)) {
                    return AnimationChannel.linear(target, times, values);
                }
                if (all(Segment.STEP)) {
                    return AnimationChannel.step(target, times, values);
                }
                return all(Segment.HERMITE) ? toHermite(target) : toBezierChannel(target);
            } catch (final IllegalArgumentException e) {
                throw new GeometryDataException(ANIMATION_PREFIX + animationId + MESSAGE_SEPARATOR + e.getMessage(), e);
            }
        }

        /**
         * Indicates whether all segments have an interpolation. It is true if there are no segments.
         *
         * @param type interpolation.
         * @return true if they do.
         */
        private boolean all(final Segment type) {
            return Arrays.stream(types).allMatch(type::equals);
        }

        /**
         * Creates a Hermite channel, when all segments are Hermite.
         *
         * @param target what the channel animates.
         * @return the channel.
         */
        private AnimationChannel toHermite(final AnimationTarget target) {
            final var inTangents = new double[values.length];
            final var outTangents = new double[values.length];
            System.arraycopy(controls.startValues, 0, outTangents, 0, controls.startValues.length);
            System.arraycopy(controls.endValues, 0, inTangents, componentCount, controls.endValues.length);
            return AnimationChannel.hermite(target, times, values, inTangents, outTangents);
        }

        /**
         * Creates a Bezier channel that represents segments of any interpolation.
         *
         * @param target what the channel animates.
         * @return the channel.
         */
        private AnimationChannel toBezierChannel(final AnimationTarget target) {
            // a step is held until the double before its end, where an extra keyframe is added
            var extra = 0;
            for (var k = 0; k < types.length; k++) {
                if (isHeld(k)) {
                    extra++;
                }
            }
            final var segments = types.length + extra;
            final var newTimes = new double[segments + 1];
            final var newValues = new double[Math.multiplyExact(segments + 1, componentCount)];
            final var result = new Controls(segments * componentCount);
            var segment = 0;
            for (var k = 0; k < types.length; k++) {
                newTimes[segment] = times[k];
                copyKeyframe(k, newValues, segment);
                if (isHeld(k)) {
                    final var holdEnd = Math.nextDown(times[k + 1]);
                    fill(result, segment, k, times[k], holdEnd, Segment.STEP);
                    segment++;
                    newTimes[segment] = holdEnd;
                    copyKeyframe(k, newValues, segment);
                    // nothing can be evaluated between these two keyframes
                    fill(result, segment, k, holdEnd, times[k + 1], Segment.LINEAR);
                } else {
                    fill(result, segment, k, times[k], times[k + 1], types[k]);
                }
                segment++;
            }
            newTimes[segment] = times[types.length];
            copyKeyframe(types.length, newValues, segment);

            var startTimes = result.startTimes;
            var endTimes = result.endTimes;
            if (isShared(startTimes) && isShared(endTimes)) {
                startTimes = firstComponents(startTimes);
                endTimes = firstComponents(endTimes);
            }
            return AnimationChannel.bezier(target, newTimes, newValues, startTimes, result.startValues, endTimes,
                    result.endValues);
        }

        /**
         * Indicates whether a segment is a step that needs an extra keyframe.
         *
         * @param k segment.
         * @return true if it is.
         */
        private boolean isHeld(final int k) {
            return types[k] == Segment.STEP && Math.nextDown(times[k + 1]) > times[k];
        }

        /**
         * Copies the values of a keyframe.
         *
         * @param k        keyframe of this curve.
         * @param result   destination.
         * @param keyframe keyframe of the destination.
         */
        private void copyKeyframe(final int k, final double[] result, final int keyframe) {
            System.arraycopy(values, k * componentCount, result, keyframe * componentCount, componentCount);
        }

        /**
         * Sets the control points of a Bezier segment.
         *
         * @param result  control points.
         * @param segment segment of the result.
         * @param k       segment of this curve.
         * @param start   time where the segment starts.
         * @param end     time where the segment ends.
         * @param type    interpolation of the segment. A step holds the value of keyframe {@code k}, and the linear
         *                segment after a held one goes from it to that of the next keyframe.
         */
        private void fill(final Controls result, final int segment, final int k, final double start,
                          final double end, final Segment type) {
            final var third = (end - start) / THIRDS;
            for (var j = 0; j < componentCount; j++) {
                final var from = k * componentCount + j;
                final var index = segment * componentCount + j;
                final var p0 = values[from];
                final var p1 = values[from + componentCount];
                var startTime = start + third;
                var endTime = end - third;
                final double startValue;
                final double endValue;
                switch (type) {
                    case STEP -> {
                        startValue = p0;
                        endValue = p0;
                    }
                    case LINEAR -> {
                        startValue = p0 + (p1 - p0) / THIRDS;
                        endValue = p1 - (p1 - p0) / THIRDS;
                    }
                    case HERMITE -> {
                        startValue = p0 + controls.startValues[from] / THIRDS;
                        endValue = p1 - controls.endValues[from] / THIRDS;
                    }
                    default -> {
                        startValue = controls.startValues[from];
                        endValue = controls.endValues[from];
                        if (!Double.isNaN(controls.startTimes[from])) {
                            startTime = controls.startTimes[from];
                        }
                        if (!Double.isNaN(controls.endTimes[from])) {
                            endTime = controls.endTimes[from];
                        }
                    }
                }
                result.startTimes[index] = startTime;
                result.startValues[index] = startValue;
                result.endTimes[index] = endTime;
                result.endValues[index] = endValue;
            }
        }

        /**
         * Indicates whether every segment has the same control time for all its values.
         *
         * @param controlTimes control times, one for each segment and value.
         * @return true if it does.
         */
        private boolean isShared(final double[] controlTimes) {
            for (var i = 0; i < controlTimes.length; i++) {
                if (controlTimes[i] != controlTimes[i - i % componentCount]) {
                    return false;
                }
            }
            return true;
        }

        /**
         * Gets the control time of the first value of each segment.
         *
         * @param controlTimes control times, one for each segment and value.
         * @return one control time for each segment.
         */
        private double[] firstComponents(final double[] controlTimes) {
            final var result = new double[controlTimes.length / componentCount];
            for (var i = 0; i < result.length; i++) {
                result[i] = controlTimes[i * componentCount];
            }
            return result;
        }

        /**
         * Chooses values of each group of as many values as a keyframe has.
         *
         * @param array values of keyframes or segments.
         * @param order positions of the chosen values.
         * @return the chosen values.
         */
        private double[] select(final double[] array, final int[] order) {
            final var groups = array.length / componentCount;
            final var result = new double[Math.multiplyExact(groups, order.length)];
            for (var k = 0; k < groups; k++) {
                for (var i = 0; i < order.length; i++) {
                    result[k * order.length + i] = array[k * componentCount
                            + Objects.checkIndex(order[i], componentCount)];
                }
            }
            return result;
        }

        /**
         * Subtracts a time from others, in place. NaN values are kept.
         *
         * @param array times.
         * @param start time to subtract.
         * @return the same array.
         */
        private static double[] shift(final double[] array, final double start) {
            for (var i = 0; i < array.length; i++) {
                array[i] -= start;
            }
            return array;
        }
    }

    /**
     * Interpolation of a segment.
     */
    private enum Segment {
        /**
         * The value is held.
         */
        STEP,

        /**
         * Linear interpolation.
         */
        LINEAR,

        /**
         * Bezier curve.
         */
        BEZIER,

        /**
         * Hermite spline.
         */
        HERMITE
    }

    /**
     * Control points of Bezier segments, or tangents of Hermite ones, for each segment and value. Arrays are kept by
     * reference.
     *
     * @param startTimes  times of the first control points, NaN for a third of the segment.
     * @param startValues values of the first control points, or outgoing tangents.
     * @param endTimes    times of the second control points, NaN for two thirds of the segment.
     * @param endValues   values of the second control points, or incoming tangents.
     */
    private record Controls(double[] startTimes, double[] startValues, double[] endTimes, double[] endValues) {

        /**
         * Constructor of control points to be filled.
         *
         * @param length number of segments by number of values.
         */
        private Controls(final int length) {
            this(new double[length], new double[length], new double[length], new double[length]);
        }
    }
}
