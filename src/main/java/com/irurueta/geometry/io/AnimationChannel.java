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
package com.irurueta.geometry.io;

import com.irurueta.geometry.KeyframeTrack;
import com.irurueta.geometry.KeyframeType;
import com.irurueta.geometry.Quaternion;
import java.util.Objects;

/**
 * Keyframes of one property of a node of a scene, and the way values are interpolated between them.
 * <p>
 * Times are in seconds and must be finite and strictly increasing. Values are packed keyframe after keyframe, with
 * {@link Property#getComponentCount()} values each: translations and scales are (x, y, z), and rotations are
 * quaternions (a, b, c, d), scalar first, whose norm must be finite and not zero.
 * <p>
 * Before the first keyframe the first value is held, and after the last keyframe the last value is held. A channel
 * with a single keyframe is constant. Rotations are returned normalised. Consecutive rotations whose dot product
 * is negative have their signs aligned (also in the tangents and control points of cubic interpolations), so that
 * a rotation follows the shortest path and {@code q} to {@code -q} does not turn.
 * <p>
 * Instances are immutable, hence they can be shared by several threads. Keyframes are held in the heap.
 */
public final class AnimationChannel {

    /**
     * Name of the incoming tangents in messages.
     */
    private static final String IN_TANGENTS = "inTangents";

    /**
     * Name of the outgoing tangents in messages.
     */
    private static final String OUT_TANGENTS = "outTangents";

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_COMPONENTS = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_COMPONENTS = 4;

    /**
     * Index of the node in the scene.
     */
    private final int targetIndex;

    /**
     * Animated property.
     */
    private final Property property;

    /**
     * Interpolation between keyframes.
     */
    private final Interpolation interpolation;

    /**
     * Keyframes as they were given.
     */
    private final Keyframes keyframes;

    /**
     * Track of a translation or a scale, or null for a rotation.
     */
    private final KeyframeTrack<double[]> vectorTrack;

    /**
     * Track of a rotation, or null otherwise.
     */
    private final KeyframeTrack<Quaternion> rotationTrack;

    /**
     * Constructor.
     *
     * @param node          index of the node in the scene.
     * @param property      animated property.
     * @param interpolation interpolation between keyframes.
     * @param keyframes     keyframes owned by this instance.
     * @param trackData     keyframes given to the track, whose tangents are per second.
     * @throws IllegalArgumentException if the track rejects the keyframes.
     */
    private AnimationChannel(final int node, final Property property, final Interpolation interpolation,
                             final Keyframes keyframes, final Keyframes trackData) {
        targetIndex = node;
        this.property = property;
        this.interpolation = interpolation;
        this.keyframes = keyframes;
        if (property == Property.ROTATION) {
            vectorTrack = null;
            rotationTrack = createTrack(KeyframeType.QUATERNION, interpolation, trackData);
        } else {
            vectorTrack = createTrack(KeyframeType.vector(VECTOR_COMPONENTS), interpolation, trackData);
            rotationTrack = null;
        }
    }

    /**
     * Creates a channel that holds each value until the next keyframe.
     *
     * @param node     index of the node in the scene, not negative.
     * @param property animated property.
     * @param times    times of the keyframes in seconds. It is copied.
     * @param values   values of the keyframes. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the node is negative, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values is wrong,
     *                                  a value is not finite or a quaternion is zero.
     */
    public static AnimationChannel step(final int node, final Property property, final double[] times,
                                        final double[] values) {
        checkCommon(node, property, times, values);
        final var keyframes = new Keyframes(times.clone(), values.clone(), null, null, null, null, null, null);
        return new AnimationChannel(node, property, Interpolation.STEP, keyframes, keyframes);
    }

    /**
     * Creates a channel that interpolates translations and scales linearly and rotations spherically (slerp)
     * through the shortest path.
     *
     * @param node     index of the node in the scene, not negative.
     * @param property animated property.
     * @param times    times of the keyframes in seconds. It is copied.
     * @param values   values of the keyframes. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the node is negative, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values is wrong,
     *                                  a value is not finite or a quaternion is zero.
     */
    public static AnimationChannel linear(final int node, final Property property, final double[] times,
                                          final double[] values) {
        checkCommon(node, property, times, values);
        final var keyframes = new Keyframes(times.clone(), values.clone(), null, null, null, null, null, null);
        return new AnimationChannel(node, property, Interpolation.LINEAR, keyframes, keyframes);
    }

    /**
     * Creates a channel that follows a cubic Hermite spline whose tangents are derivatives per second, as the
     * {@code CUBICSPLINE} interpolation of glTF.
     *
     * @param node        index of the node in the scene, not negative.
     * @param property    animated property.
     * @param times       times of the keyframes in seconds. It is copied.
     * @param values      values of the keyframes. It is copied.
     * @param inTangents  incoming tangents per second, as many as values. It is copied. The first one is not used.
     * @param outTangents outgoing tangents per second, as many as values. It is copied. The last one is not used.
     * @return the channel.
     * @throws IllegalArgumentException if the node is negative, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  tangents is wrong, a value or a tangent is not finite or a quaternion is
     *                                  zero.
     */
    public static AnimationChannel cubicSpline(final int node, final Property property, final double[] times,
                                               final double[] values, final double[] inTangents,
                                               final double[] outTangents) {
        checkCommon(node, property, times, values);
        checkFinite(inTangents, IN_TANGENTS);
        checkFinite(outTangents, OUT_TANGENTS);
        final var keyframes = new Keyframes(times.clone(), values.clone(), inTangents.clone(), outTangents.clone(),
                null, null, null, null);
        return new AnimationChannel(node, property, Interpolation.CUBICSPLINE, keyframes, keyframes);
    }

    /**
     * Creates a channel that follows a cubic Hermite spline whose tangents are given per segment, that is, they are
     * derivatives with respect to the fraction, from 0 to 1, of the segment between two keyframes, as in COLLADA.
     *
     * @param node        index of the node in the scene, not negative.
     * @param property    animated property.
     * @param times       times of the keyframes in seconds. It is copied.
     * @param values      values of the keyframes. It is copied.
     * @param inTangents  incoming tangents, as many as values. The one of each keyframe refers to the segment ending
     *                    at it, hence the first one is not used. It is copied.
     * @param outTangents outgoing tangents, as many as values. The one of each keyframe refers to the segment
     *                    starting at it, hence the last one is not used. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the node is negative, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  tangents is wrong, a value or a tangent is not finite, a tangent divided by
     *                                  the length of its segment is not finite or a quaternion is zero.
     */
    public static AnimationChannel hermite(final int node, final Property property, final double[] times,
                                           final double[] values, final double[] inTangents,
                                           final double[] outTangents) {
        checkCommon(node, property, times, values);
        checkFinite(inTangents, IN_TANGENTS);
        checkFinite(outTangents, OUT_TANGENTS);
        final var components = property.getComponentCount();
        final var length = (long) times.length * components;
        checkLength(inTangents, length, IN_TANGENTS);
        checkLength(outTangents, length, OUT_TANGENTS);

        final var inPerSecond = new double[inTangents.length];
        final var outPerSecond = new double[outTangents.length];
        for (var k = 0; k < times.length - 1; k++) {
            final var segmentLength = times[k + 1] - times[k];
            final var start = k * components;
            for (var i = start; i < start + components; i++) {
                outPerSecond[i] = outTangents[i] / segmentLength;
                inPerSecond[i + components] = inTangents[i + components] / segmentLength;
            }
        }

        final var keyframes = new Keyframes(times.clone(), values.clone(), inTangents.clone(), outTangents.clone(),
                null, null, null, null);
        final var trackData = new Keyframes(times, values, inPerSecond, outPerSecond, null, null, null, null);
        final var result = new AnimationChannel(node, property, Interpolation.HERMITE, keyframes, trackData);
        // checked after the track has rejected wrong times, which also produce values that are not finite
        checkFinite(inPerSecond, "inTangents divided by the length of their segments");
        checkFinite(outPerSecond, "outTangents divided by the length of their segments");
        return result;
    }

    /**
     * Creates a channel that follows cubic B&eacute;zier curves, with two control points per segment between two
     * keyframes. Each control point has a time and a value. Control times are either one per segment, shared by all
     * components, or one per segment and component, and they are clamped to the segment.
     *
     * @param node               index of the node in the scene, not negative.
     * @param property           animated property.
     * @param times              times of the keyframes in seconds. It is copied.
     * @param values             values of the keyframes. It is copied.
     * @param startControlTimes  times in seconds of the first control point of each segment. It is copied.
     * @param startControlValues values of the first control point of each segment, one per component. It is copied.
     * @param endControlTimes    times in seconds of the second control point of each segment, as many as start
     *                           control times. It is copied.
     * @param endControlValues   values of the second control point of each segment, one per component. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the node is negative, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  control points is wrong, a value or control point is not finite or a
     *                                  quaternion is zero.
     */
    // eight parameters, as KeyframeTrack.bezier: a segment needs the time and the value of its two control points
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static AnimationChannel bezier(final int node, final Property property, final double[] times,
                                          final double[] values, final double[] startControlTimes,
                                          final double[] startControlValues, final double[] endControlTimes,
                                          final double[] endControlValues) {
        checkCommon(node, property, times, values);
        checkFinite(startControlTimes, "startControlTimes");
        checkFinite(startControlValues, "startControlValues");
        checkFinite(endControlTimes, "endControlTimes");
        checkFinite(endControlValues, "endControlValues");
        final var keyframes = new Keyframes(times.clone(), values.clone(), null, null, startControlTimes.clone(),
                startControlValues.clone(), endControlTimes.clone(), endControlValues.clone());
        return new AnimationChannel(node, property, Interpolation.BEZIER, keyframes, keyframes);
    }

    /**
     * Gets the type of the target of this channel.
     *
     * @return type of the target.
     */
    public TargetType getTargetType() {
        return TargetType.NODE;
    }

    /**
     * Gets the index of the target of this channel.
     *
     * @return index of the node in the scene.
     */
    public int getTargetIndex() {
        return targetIndex;
    }

    /**
     * Gets the animated property.
     *
     * @return animated property.
     */
    public Property getProperty() {
        return property;
    }

    /**
     * Gets the interpolation between keyframes.
     *
     * @return interpolation.
     */
    public Interpolation getInterpolation() {
        return interpolation;
    }

    /**
     * Gets the number of keyframes.
     *
     * @return number of keyframes, at least one.
     */
    public int getKeyframeCount() {
        return keyframes.times().length;
    }

    /**
     * Gets the time of the first keyframe.
     *
     * @return time in seconds.
     */
    public double getFirstTime() {
        return keyframes.times()[0];
    }

    /**
     * Gets the time of the last keyframe.
     *
     * @return time in seconds.
     */
    public double getLastTime() {
        final var times = keyframes.times();
        return times[times.length - 1];
    }

    /**
     * Gets the times of the keyframes.
     *
     * @return copy of the times in seconds.
     */
    public double[] getTimes() {
        return copy(keyframes.times());
    }

    /**
     * Gets the values of the keyframes, as they were given.
     *
     * @return copy of the values.
     */
    public double[] getValues() {
        return copy(keyframes.values());
    }

    /**
     * Gets the incoming tangents, as they were given: per second for {@link Interpolation#CUBICSPLINE} and per
     * segment for {@link Interpolation#HERMITE}.
     *
     * @return copy of the incoming tangents, or null for other interpolations.
     */
    public double[] getInTangents() {
        return copy(keyframes.inTangents());
    }

    /**
     * Gets the outgoing tangents, as they were given: per second for {@link Interpolation#CUBICSPLINE} and per
     * segment for {@link Interpolation#HERMITE}.
     *
     * @return copy of the outgoing tangents, or null for other interpolations.
     */
    public double[] getOutTangents() {
        return copy(keyframes.outTangents());
    }

    /**
     * Gets the times of the first control point of each segment.
     *
     * @return copy of the times in seconds, or null if the interpolation is not {@link Interpolation#BEZIER}.
     */
    public double[] getStartControlTimes() {
        return copy(keyframes.startControlTimes());
    }

    /**
     * Gets the values of the first control point of each segment.
     *
     * @return copy of the values, or null if the interpolation is not {@link Interpolation#BEZIER}.
     */
    public double[] getStartControlValues() {
        return copy(keyframes.startControlValues());
    }

    /**
     * Gets the times of the second control point of each segment.
     *
     * @return copy of the times in seconds, or null if the interpolation is not {@link Interpolation#BEZIER}.
     */
    public double[] getEndControlTimes() {
        return copy(keyframes.endControlTimes());
    }

    /**
     * Gets the values of the second control point of each segment.
     *
     * @return copy of the values, or null if the interpolation is not {@link Interpolation#BEZIER}.
     */
    public double[] getEndControlValues() {
        return copy(keyframes.endControlValues());
    }

    /**
     * Creates an evaluator of this channel, to be used by one thread.
     *
     * @return a new evaluator.
     */
    Evaluator createEvaluator() {
        return new Evaluator(this);
    }

    /**
     * Checks the arguments that all interpolations need before anything else is done with them.
     *
     * @param node     index of the node.
     * @param property animated property.
     * @param times    times of the keyframes.
     * @param values   values of the keyframes.
     * @throws IllegalArgumentException if the node is negative or an argument is null.
     */
    private static void checkCommon(final int node, final Property property, final double[] times,
                                    final double[] values) {
        if (node < 0) {
            throw new IllegalArgumentException("node must not be negative: " + node);
        }
        checkNotNull(property, "property");
        checkNotNull(times, "times");
        // the track does not reject values that are not finite
        checkFinite(values, "values");
    }

    /**
     * Checks that an argument is not null.
     *
     * @param argument argument to check.
     * @param name     name of the argument.
     * @throws IllegalArgumentException if the argument is null.
     */
    private static void checkNotNull(final Object argument, final String name) {
        if (argument == null) {
            throw new IllegalArgumentException(name + " must not be null");
        }
    }

    /**
     * Checks that an array is not null and has only finite values.
     *
     * @param array array to check.
     * @param name  name of the array.
     * @throws IllegalArgumentException if the array is null or has a value that is not finite.
     */
    private static void checkFinite(final double[] array, final String name) {
        checkNotNull(array, name);
        for (final var value : array) {
            if (!Double.isFinite(value)) {
                throw new IllegalArgumentException(name + " must be finite");
            }
        }
    }

    /**
     * Checks the length of an array.
     *
     * @param array    array to check.
     * @param expected expected length.
     * @param name     name of the array.
     * @throws IllegalArgumentException if the array has another length.
     */
    private static void checkLength(final double[] array, final long expected, final String name) {
        if (array.length != expected) {
            throw new IllegalArgumentException(name + " must have length " + expected);
        }
    }

    /**
     * Creates a track of keyframes.
     *
     * @param type          type of the values.
     * @param interpolation interpolation between keyframes.
     * @param data          keyframes, with tangents per second.
     * @param <T>           type of the values.
     * @return the track.
     * @throws IllegalArgumentException if the track rejects the keyframes.
     */
    private static <T> KeyframeTrack<T> createTrack(final KeyframeType<T> type, final Interpolation interpolation,
                                                    final Keyframes data) {
        return switch (interpolation) {
            case STEP -> KeyframeTrack.step(type, data.times(), data.values());
            case LINEAR -> KeyframeTrack.linear(type, data.times(), data.values());
            case CUBICSPLINE, HERMITE -> KeyframeTrack.hermite(type, data.times(), data.values(),
                    data.inTangents(), data.outTangents());
            case BEZIER -> KeyframeTrack.bezier(type, data.times(), data.values(), data.startControlTimes(),
                    data.startControlValues(), data.endControlTimes(), data.endControlValues());
        };
    }

    /**
     * Copies an array that may be null.
     *
     * @param array array to copy, or null.
     * @return the copy, or null.
     */
    private static double[] copy(final double[] array) {
        return Objects.isNull(array) ? null : array.clone();
    }

    /**
     * Type of the target of a channel.
     * <p>
     * New values can be added in the future, so a {@code switch} over this type needs a {@code default}.
     */
    public enum TargetType {
        /**
         * A node of the scene.
         */
        NODE
    }

    /**
     * Property animated by a channel.
     * <p>
     * New values can be added in the future, so a {@code switch} over this type needs a {@code default}.
     */
    public enum Property {
        /**
         * Translation (x, y, z).
         */
        TRANSLATION(VECTOR_COMPONENTS),

        /**
         * Rotation quaternion (a, b, c, d), scalar first.
         */
        ROTATION(QUATERNION_COMPONENTS),

        /**
         * Scale factors (x, y, z).
         */
        SCALE(VECTOR_COMPONENTS);

        /**
         * Number of values of the property.
         */
        private final int componentCount;

        /**
         * Constructor.
         *
         * @param componentCount number of values of the property.
         */
        Property(final int componentCount) {
            this.componentCount = componentCount;
        }

        /**
         * Gets the number of values of the property.
         *
         * @return number of values: 3 for translations and scales and 4 for rotations.
         */
        public int getComponentCount() {
            return componentCount;
        }
    }

    /**
     * Way values are interpolated between keyframes.
     */
    public enum Interpolation {
        /**
         * Each value is held until the next keyframe.
         */
        STEP,

        /**
         * Linear interpolation, spherical for rotations.
         */
        LINEAR,

        /**
         * Cubic Hermite spline with tangents per second.
         */
        CUBICSPLINE,

        /**
         * Cubic B&eacute;zier curves with two control points per segment.
         */
        BEZIER,

        /**
         * Cubic Hermite spline with tangents per segment.
         */
        HERMITE
    }

    /**
     * Evaluates a channel at any time. It remembers the last segment, so it must be used by one thread only. No
     * memory is allocated after it is created.
     */
    static final class Evaluator {

        /**
         * Evaluator of a translation or a scale, or null for a rotation.
         */
        private final KeyframeTrack.Evaluator<double[]> vectorEvaluator;

        /**
         * Evaluator of a rotation, or null otherwise.
         */
        private final KeyframeTrack.Evaluator<Quaternion> rotationEvaluator;

        /**
         * Last translation or scale, or null for a rotation.
         */
        private final double[] vector;

        /**
         * Last rotation, or null if the property is not a rotation.
         */
        private final Quaternion rotation;

        /**
         * Constructor.
         *
         * @param channel channel to evaluate.
         */
        private Evaluator(final AnimationChannel channel) {
            if (channel.rotationTrack == null) {
                vectorEvaluator = channel.vectorTrack.createEvaluator();
                vector = new double[VECTOR_COMPONENTS];
                rotationEvaluator = null;
                rotation = null;
            } else {
                vectorEvaluator = null;
                vector = null;
                rotationEvaluator = channel.rotationTrack.createEvaluator();
                rotation = new Quaternion();
            }
        }

        /**
         * Evaluates the channel.
         *
         * @param time   time in seconds. Infinite values are allowed.
         * @param result array where the 3 values of a translation or scale, or the 4 values (a, b, c, d), scalar
         *               first, of a rotation are written.
         * @param offset position of the array where the first value is written.
         * @throws IllegalArgumentException  if the time is NaN.
         * @throws IndexOutOfBoundsException if the values do not fit in the array at the offset.
         */
        void evaluate(final double time, final double[] result, final int offset) {
            if (rotationEvaluator == null) {
                vectorEvaluator.evaluate(time, vector);
                System.arraycopy(vector, 0, result, offset, VECTOR_COMPONENTS);
            } else {
                Objects.checkFromIndexSize(offset, QUATERNION_COMPONENTS, result.length);
                rotationEvaluator.evaluate(time, rotation);
                result[offset] = rotation.getA();
                result[offset + 1] = rotation.getB();
                result[offset + 2] = rotation.getC();
                result[offset + VECTOR_COMPONENTS] = rotation.getD();
            }
        }
    }

    /**
     * Keyframes of a channel. Arrays are kept by reference, and those that the interpolation does not use are null.
     *
     * @param times              times in seconds.
     * @param values             values.
     * @param inTangents         incoming tangents.
     * @param outTangents        outgoing tangents.
     * @param startControlTimes  times of the first control points.
     * @param startControlValues values of the first control points.
     * @param endControlTimes    times of the second control points.
     * @param endControlValues   values of the second control points.
     */
    private record Keyframes(double[] times, double[] values, double[] inTangents, double[] outTangents,
                             double[] startControlTimes, double[] startControlValues, double[] endControlTimes,
                             double[] endControlValues) {
    }
}
