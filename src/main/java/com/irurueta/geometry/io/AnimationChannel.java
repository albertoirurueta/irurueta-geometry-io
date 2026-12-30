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
 * Keyframes of one property of a node, a material or a camera of a scene, and the way values are interpolated between
 * them. The type of the target follows from the property: see {@link Property#getTargetType()}.
 * <p>
 * Times are in seconds and must be finite and strictly increasing. Values are packed keyframe after keyframe, with
 * {@link #getComponentCount()} values each, in the units described by each {@link Property}. For example,
 * translations and scales are (x, y, z), and rotations are quaternions (a, b, c, d), scalar first, whose norm must be
 * finite and not zero. Angles are in radians. Only rotations are treated as quaternions.
 * <p>
 * The number of values of a keyframe follows from the {@link AnimationTarget} of the channel, which can be a whole
 * property or only some of its values, except for all the weights of the morph targets of a node
 * ({@link Property#MORPH_WEIGHTS}), where it is the number of values divided by the number of keyframes: one weight
 * for each morph target, in the order of the targets. That division must be exact and give at least one weight. A
 * channel can also animate only some consecutive weights
 * ({@link AnimationTarget#ofMorphWeights(int, int, int)}), and then the target gives their number.
 * <p>
 * The visibility of a node is 0 or 1 and can only be held until the next keyframe ({@link Interpolation#STEP}).
 * Cubic and B&eacute;zier interpolations of colours and of camera values can go out of the range of the keyframes:
 * values are not clamped.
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
     * Number of values of a property whose number of values depends on the channel.
     */
    private static final int CHANNEL_DEPENDENT_COMPONENTS = 0;

    /**
     * Number of values of a visibility or of a value of a camera.
     */
    private static final int SCALAR_COMPONENTS = 1;

    /**
     * Number of values of a translation, a scale or a colour without opacity.
     */
    private static final int VECTOR_COMPONENTS = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_COMPONENTS = 4;

    /**
     * Number of values of a colour with opacity.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * What this channel animates.
     */
    private final AnimationTarget target;

    /**
     * Number of values of each keyframe.
     */
    private final int componentCount;

    /**
     * Interpolation between keyframes.
     */
    private final Interpolation interpolation;

    /**
     * Keyframes as they were given.
     */
    private final Keyframes keyframes;

    /**
     * Track of a property other than a rotation, or null for a rotation.
     */
    private final KeyframeTrack<double[]> vectorTrack;

    /**
     * Track of a rotation, or null otherwise.
     */
    private final KeyframeTrack<Quaternion> rotationTrack;

    /**
     * Constructor.
     *
     * @param target        what the channel animates.
     * @param components    number of values of each keyframe.
     * @param interpolation interpolation between keyframes.
     * @param keyframes     keyframes owned by this instance.
     * @param trackData     keyframes given to the track, whose tangents are per second.
     * @throws IllegalArgumentException if the track rejects the keyframes, or the property is a visibility and the
     *                                  interpolation is not {@link Interpolation#STEP} or a value is not 0 or 1.
     */
    private AnimationChannel(final AnimationTarget target, final int components, final Interpolation interpolation,
                             final Keyframes keyframes, final Keyframes trackData) {
        final var property = target.getProperty();
        if (property == Property.VISIBILITY) {
            checkVisibility(interpolation, keyframes.values());
        }
        this.target = target;
        componentCount = components;
        this.interpolation = interpolation;
        this.keyframes = keyframes;
        if (property == Property.ROTATION) {
            vectorTrack = null;
            rotationTrack = createTrack(KeyframeType.QUATERNION, interpolation, trackData);
        } else {
            vectorTrack = createTrack(KeyframeType.vector(components), interpolation, trackData);
            rotationTrack = null;
        }
    }

    /**
     * Constructor of a copy of a channel with another target, which shares its keyframes and track.
     *
     * @param source channel to copy.
     * @param target what the new channel animates, compatible with that of the source.
     */
    private AnimationChannel(final AnimationChannel source, final AnimationTarget target) {
        this.target = target;
        componentCount = source.componentCount;
        interpolation = source.interpolation;
        keyframes = source.keyframes;
        vectorTrack = source.vectorTrack;
        rotationTrack = source.rotationTrack;
    }

    /**
     * Creates a channel that holds each value until the next keyframe.
     *
     * @param target   index of the node, material or camera in the scene, according to the property, not
     *                 negative.
     * @param property animated property.
     * @param times    times of the keyframes in seconds. It is copied.
     * @param values   values of the keyframes. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the target is negative, the property is null or
     *                                  {@link Property#OPERATION}, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values is wrong
     *                                  (for morph weights, not a positive multiple of the number of keyframes),
     *                                  a value is not finite, a quaternion is zero, or a
     *                                  visibility is not 0 or 1 or is not held with {@link Interpolation#STEP}.
     */
    public static AnimationChannel step(final int target, final Property property, final double[] times,
                                        final double[] values) {
        return step(AnimationTarget.of(property, target), times, values);
    }

    /**
     * Creates a channel that holds each value until the next keyframe.
     *
     * @param target   what the channel animates.
     * @param times    times of the keyframes in seconds. It is copied.
     * @param values   values of the keyframes. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values is wrong
     *                                  (for morph weights, not a positive multiple of the number of keyframes),
     *                                  a value is not finite, a quaternion is zero, or a
     *                                  visibility is not 0 or 1 or is not held with {@link Interpolation#STEP}.
     */
    public static AnimationChannel step(final AnimationTarget target, final double[] times, final double[] values) {
        final var components = checkCommon(target, times, values);
        final var keyframes = new Keyframes(times.clone(), values.clone(), null, null, null, null, null, null);
        return new AnimationChannel(target, components, Interpolation.STEP, keyframes, keyframes);
    }

    /**
     * Creates a channel that interpolates rotations spherically (slerp) through the shortest path, and any other
     * property linearly, each value on its own.
     *
     * @param target   index of the node, material or camera in the scene, according to the property, not
     *                 negative.
     * @param property animated property.
     * @param times    times of the keyframes in seconds. It is copied.
     * @param values   values of the keyframes. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the target is negative, the property is null or
     *                                  {@link Property#OPERATION}, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values is wrong
     *                                  (for morph weights, not a positive multiple of the number of keyframes),
     *                                  a value is not finite, a quaternion is zero, or a
     *                                  visibility is not 0 or 1 or is not held with {@link Interpolation#STEP}.
     */
    public static AnimationChannel linear(final int target, final Property property, final double[] times,
                                          final double[] values) {
        return linear(AnimationTarget.of(property, target), times, values);
    }

    /**
     * Creates a channel that interpolates rotations spherically (slerp) through the shortest path, and any other
     * property linearly, each value on its own.
     *
     * @param target   what the channel animates.
     * @param times    times of the keyframes in seconds. It is copied.
     * @param values   values of the keyframes. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values is wrong
     *                                  (for morph weights, not a positive multiple of the number of keyframes),
     *                                  a value is not finite, a quaternion is zero, or a
     *                                  visibility is not 0 or 1 or is not held with {@link Interpolation#STEP}.
     */
    public static AnimationChannel linear(final AnimationTarget target, final double[] times, final double[] values) {
        final var components = checkCommon(target, times, values);
        final var keyframes = new Keyframes(times.clone(), values.clone(), null, null, null, null, null, null);
        return new AnimationChannel(target, components, Interpolation.LINEAR, keyframes, keyframes);
    }

    /**
     * Creates a channel that follows a cubic Hermite spline whose tangents are derivatives per second, as the
     * {@code CUBICSPLINE} interpolation of glTF.
     *
     * @param target      index of the node, material or camera in the scene, according to the property, not
     *                    negative.
     * @param property    animated property.
     * @param times       times of the keyframes in seconds. It is copied.
     * @param values      values of the keyframes. It is copied.
     * @param inTangents  incoming tangents per second, as many as values. It is copied. The first one is not used.
     * @param outTangents outgoing tangents per second, as many as values. It is copied. The last one is not used.
     * @return the channel.
     * @throws IllegalArgumentException if the target is negative, the property is null or
     *                                  {@link Property#OPERATION}, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  tangents is wrong (for morph weights, the number of values is not a positive
     *                                  multiple of the number of keyframes), a value or a tangent is not finite, a
     *                                  quaternion is zero or the property is a visibility.
     */
    public static AnimationChannel cubicSpline(final int target, final Property property, final double[] times,
                                               final double[] values, final double[] inTangents,
                                               final double[] outTangents) {
        return cubicSpline(AnimationTarget.of(property, target), times, values, inTangents, outTangents);
    }

    /**
     * Creates a channel that follows a cubic Hermite spline whose tangents are derivatives per second, as the
     * {@code CUBICSPLINE} interpolation of glTF.
     *
     * @param target      what the channel animates.
     * @param times       times of the keyframes in seconds. It is copied.
     * @param values      values of the keyframes. It is copied.
     * @param inTangents  incoming tangents per second, as many as values. It is copied. The first one is not used.
     * @param outTangents outgoing tangents per second, as many as values. It is copied. The last one is not used.
     * @return the channel.
     * @throws IllegalArgumentException if an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  tangents is wrong (for morph weights, the number of values is not a positive
     *                                  multiple of the number of keyframes), a value or a tangent is not finite, a
     *                                  quaternion is zero or the property is a visibility.
     */
    public static AnimationChannel cubicSpline(final AnimationTarget target, final double[] times,
                                               final double[] values, final double[] inTangents,
                                               final double[] outTangents) {
        final var components = checkCommon(target, times, values);
        checkFinite(inTangents, IN_TANGENTS);
        checkFinite(outTangents, OUT_TANGENTS);
        final var keyframes = new Keyframes(times.clone(), values.clone(), inTangents.clone(), outTangents.clone(),
                null, null, null, null);
        return new AnimationChannel(target, components, Interpolation.CUBICSPLINE, keyframes, keyframes);
    }

    /**
     * Creates a channel that follows a cubic Hermite spline whose tangents are given per segment, that is, they are
     * derivatives with respect to the fraction, from 0 to 1, of the segment between two keyframes, as in COLLADA.
     *
     * @param target      index of the node, material or camera in the scene, according to the property, not
     *                    negative.
     * @param property    animated property.
     * @param times       times of the keyframes in seconds. It is copied.
     * @param values      values of the keyframes. It is copied.
     * @param inTangents  incoming tangents, as many as values. The one of each keyframe refers to the segment ending
     *                    at it, hence the first one is not used. It is copied.
     * @param outTangents outgoing tangents, as many as values. The one of each keyframe refers to the segment
     *                    starting at it, hence the last one is not used. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the target is negative, the property is null or
     *                                  {@link Property#OPERATION}, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  tangents is wrong (for morph weights, the number of values is not a positive
     *                                  multiple of the number of keyframes), a value or a tangent is not finite, a
     *                                  tangent divided by the length of its segment is not finite, a quaternion is
     *                                  zero or the property is a visibility.
     */
    public static AnimationChannel hermite(final int target, final Property property, final double[] times,
                                           final double[] values, final double[] inTangents,
                                           final double[] outTangents) {
        return hermite(AnimationTarget.of(property, target), times, values, inTangents, outTangents);
    }

    /**
     * Creates a channel that follows a cubic Hermite spline whose tangents are given per segment, that is, they are
     * derivatives with respect to the fraction, from 0 to 1, of the segment between two keyframes, as in COLLADA.
     *
     * @param target      what the channel animates.
     * @param times       times of the keyframes in seconds. It is copied.
     * @param values      values of the keyframes. It is copied.
     * @param inTangents  incoming tangents, as many as values. The one of each keyframe refers to the segment ending
     *                    at it, hence the first one is not used. It is copied.
     * @param outTangents outgoing tangents, as many as values. The one of each keyframe refers to the segment
     *                    starting at it, hence the last one is not used. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  tangents is wrong (for morph weights, the number of values is not a positive
     *                                  multiple of the number of keyframes), a value or a tangent is not finite, a
     *                                  tangent divided by the length of its segment is not finite, a quaternion is
     *                                  zero or the property is a visibility.
     */
    public static AnimationChannel hermite(final AnimationTarget target, final double[] times, final double[] values,
                                           final double[] inTangents, final double[] outTangents) {
        final var components = checkCommon(target, times, values);
        checkFinite(inTangents, IN_TANGENTS);
        checkFinite(outTangents, OUT_TANGENTS);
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
        final var result = new AnimationChannel(target, components, Interpolation.HERMITE, keyframes,
                trackData);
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
     * @param target             index of the node, material or camera in the scene, according to the property, not
     *                           negative.
     * @param property           animated property.
     * @param times              times of the keyframes in seconds. It is copied.
     * @param values             values of the keyframes. It is copied.
     * @param startControlTimes  times in seconds of the first control point of each segment. It is copied.
     * @param startControlValues values of the first control point of each segment, one per component. It is copied.
     * @param endControlTimes    times in seconds of the second control point of each segment, as many as start
     *                           control times. It is copied.
     * @param endControlValues   values of the second control point of each segment, one per component. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if the target is negative, the property is null or
     *                                  {@link Property#OPERATION}, an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  control points is wrong (for morph weights, the number of values is not a
     *                                  positive multiple of the number of keyframes), a value or control point is
     *                                  not finite, a quaternion is zero or the property is a visibility.
     */
    // eight parameters, as KeyframeTrack.bezier: a segment needs the time and the value of its two control points
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static AnimationChannel bezier(final int target, final Property property, final double[] times,
                                          final double[] values, final double[] startControlTimes,
                                          final double[] startControlValues, final double[] endControlTimes,
                                          final double[] endControlValues) {
        return bezier(AnimationTarget.of(property, target), times, values, startControlTimes, startControlValues,
                endControlTimes, endControlValues);
    }

    /**
     * Creates a channel that follows cubic B&eacute;zier curves, with two control points per segment between two
     * keyframes. Each control point has a time and a value. Control times are either one per segment, shared by all
     * components, or one per segment and component, and they are clamped to the segment.
     *
     * @param target             what the channel animates.
     * @param times              times of the keyframes in seconds. It is copied.
     * @param values             values of the keyframes. It is copied.
     * @param startControlTimes  times in seconds of the first control point of each segment. It is copied.
     * @param startControlValues values of the first control point of each segment, one per component. It is copied.
     * @param endControlTimes    times in seconds of the second control point of each segment, as many as start
     *                           control times. It is copied.
     * @param endControlValues   values of the second control point of each segment, one per component. It is copied.
     * @return the channel.
     * @throws IllegalArgumentException if an argument is null, there are no keyframes, the
     *                                  times are not finite and strictly increasing, the number of values or
     *                                  control points is wrong (for morph weights, the number of values is not a
     *                                  positive multiple of the number of keyframes), a value or control point is
     *                                  not finite, a quaternion is zero or the property is a visibility.
     */
    // eight parameters, as KeyframeTrack.bezier: a segment needs the time and the value of its two control points
    @SuppressWarnings("checkstyle:ParameterNumber")
    public static AnimationChannel bezier(final AnimationTarget target, final double[] times, final double[] values,
                                          final double[] startControlTimes, final double[] startControlValues,
                                          final double[] endControlTimes, final double[] endControlValues) {
        final var components = checkCommon(target, times, values);
        checkFinite(startControlTimes, "startControlTimes");
        checkFinite(startControlValues, "startControlValues");
        checkFinite(endControlTimes, "endControlTimes");
        checkFinite(endControlValues, "endControlValues");
        final var keyframes = new Keyframes(times.clone(), values.clone(), null, null, startControlTimes.clone(),
                startControlValues.clone(), endControlTimes.clone(), endControlValues.clone());
        return new AnimationChannel(target, components, Interpolation.BEZIER, keyframes, keyframes);
    }

    /**
     * Gets the type of the target of this channel.
     *
     * @return type of the target.
     */
    public TargetType getTargetType() {
        return target.getProperty().getTargetType();
    }

    /**
     * Gets what this channel animates.
     *
     * @return target of this channel.
     */
    public AnimationTarget getTarget() {
        return target;
    }

    /**
     * Gets the index of the target of this channel.
     *
     * @return index of the node, material or camera in the scene, among those of its type.
     */
    public int getTargetIndex() {
        return target.getIndex();
    }

    /**
     * Gets the animated property.
     *
     * @return animated property.
     */
    public Property getProperty() {
        return target.getProperty();
    }

    /**
     * Gets the number of values of each keyframe: that of the target or, for all the morph weights of a node, the
     * number of values divided by the number of keyframes.
     *
     * @return number of values of each keyframe, at least one.
     */
    public int getComponentCount() {
        return componentCount;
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
     * Creates a channel with the keyframes of this one and another target. Keyframes are shared, not copied.
     *
     * @param newTarget what the new channel animates. It must have as many values as this channel (all the morph
     *               weights of a node take any number of them), both targets or none must be rotations, and a
     *               visibility can only be replaced by a visibility and vice versa.
     * @return the channel.
     * @throws IllegalArgumentException if the target is null or is not compatible with this channel.
     */
    public AnimationChannel withTarget(final AnimationTarget newTarget) {
        checkNotNull(newTarget, "newTarget");
        final var property = newTarget.getProperty();
        final var current = getProperty();
        final var components = isAllWeights(newTarget) ? componentCount : newTarget.getComponentCount();
        if (components != componentCount
                || (property == Property.ROTATION) != (current == Property.ROTATION)
                || (property == Property.VISIBILITY) != (current == Property.VISIBILITY)) {
            throw new IllegalArgumentException("a channel of %d values of %s cannot animate %d values of %s"
                    .formatted(componentCount, current, components, property));
        }
        return new AnimationChannel(this, newTarget);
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
     * @param target what the channel animates.
     * @param times  times of the keyframes.
     * @param values values of the keyframes.
     * @return number of values of each keyframe.
     * @throws IllegalArgumentException if an argument is null, a value is not finite, or the property is morph weights
     *                                  and the number of values is not a positive multiple of the number of
     *                                  keyframes.
     */
    private static int checkCommon(final AnimationTarget target, final double[] times, final double[] values) {
        checkNotNull(target, "target");
        checkNotNull(times, "times");
        // the track does not reject values that are not finite
        checkFinite(values, "values");
        return isAllWeights(target) ? countWeights(times, values) : target.getComponentCount();
    }

    /**
     * Indicates whether a target is all the morph weights of a node, whose number is given by the channel.
     *
     * @param target the target.
     * @return true if it is.
     */
    private static boolean isAllWeights(final AnimationTarget target) {
        return target.getProperty() == Property.MORPH_WEIGHTS && target.getComponentCount() == 0;
    }

    /**
     * Gets the number of morph weights of each keyframe.
     *
     * @param times  times of the keyframes.
     * @param values weights of the keyframes.
     * @return number of weights of each keyframe.
     * @throws IllegalArgumentException if there are no keyframes or no values, or the number of values is not a
     *                                  multiple of the number of keyframes.
     */
    private static int countWeights(final double[] times, final double[] values) {
        if (times.length == 0 || values.length == 0 || values.length % times.length != 0) {
            throw new IllegalArgumentException("the number of values of morph weights (" + values.length
                    + ") must be a positive multiple of the number of keyframes (" + times.length + ")");
        }
        return values.length / times.length;
    }

    /**
     * Checks the keyframes of a visibility.
     *
     * @param interpolation interpolation between keyframes.
     * @param values        values of the keyframes.
     * @throws IllegalArgumentException if the interpolation is not {@link Interpolation#STEP} or a value is not 0 or 1.
     */
    private static void checkVisibility(final Interpolation interpolation, final double[] values) {
        if (interpolation != Interpolation.STEP) {
            throw new IllegalArgumentException("visibility can only use STEP interpolation: " + interpolation);
        }
        for (final var value : values) {
            if (value != 0.0 && value != 1.0) {
                throw new IllegalArgumentException("visibility must be 0 or 1: " + value);
            }
        }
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
        NODE,

        /**
         * A material of the scene.
         */
        MATERIAL,

        /**
         * A camera of the scene.
         */
        CAMERA
    }

    /**
     * Property animated by a channel.
     * <p>
     * New values can be added in the future, so a {@code switch} over this type needs a {@code default}.
     */
    public enum Property {
        /**
         * Translation (x, y, z) of a node, in the units of the scene.
         */
        TRANSLATION(TargetType.NODE, VECTOR_COMPONENTS),

        /**
         * Rotation quaternion (a, b, c, d), scalar first, of a node.
         */
        ROTATION(TargetType.NODE, QUATERNION_COMPONENTS),

        /**
         * Scale factors (x, y, z) of a node, without unit.
         */
        SCALE(TargetType.NODE, VECTOR_COMPONENTS),

        /**
         * Visibility of a node: 1 if it is visible and 0 if it is hidden.
         */
        VISIBILITY(TargetType.NODE, SCALAR_COMPONENTS),

        /**
         * Base colour of a material: linear red, green and blue, and opacity, nominally from 0 to 1. Values are not
         * clamped.
         */
        BASE_COLOR(TargetType.MATERIAL, RGBA_COMPONENTS),

        /**
         * Emissive colour of a material: linear red, green and blue. Values are not clamped.
         */
        EMISSIVE_COLOR(TargetType.MATERIAL, VECTOR_COMPONENTS),

        /**
         * Ambient colour of a material: sRGB red, green and blue, as values from 0 to 255 divided by 255. Values are
         * not clamped.
         */
        AMBIENT_COLOR(TargetType.MATERIAL, VECTOR_COMPONENTS),

        /**
         * Diffuse colour of a material: sRGB red, green and blue, as values from 0 to 255 divided by 255. Values are
         * not clamped.
         */
        DIFFUSE_COLOR(TargetType.MATERIAL, VECTOR_COMPONENTS),

        /**
         * Specular colour of a material: sRGB red, green and blue, as values from 0 to 255 divided by 255. Values
         * are not clamped.
         */
        SPECULAR_COLOR(TargetType.MATERIAL, VECTOR_COMPONENTS),

        /**
         * Vertical field of view of a perspective camera, in radians.
         */
        VERTICAL_FIELD_OF_VIEW(TargetType.CAMERA, SCALAR_COMPONENTS),

        /**
         * Aspect ratio of a perspective camera: width divided by height, without unit.
         */
        ASPECT_RATIO(TargetType.CAMERA, SCALAR_COMPONENTS),

        /**
         * Half of the width of the view of an orthographic camera, in the units of the scene.
         */
        HALF_WIDTH(TargetType.CAMERA, SCALAR_COMPONENTS),

        /**
         * Half of the height of the view of an orthographic camera, in the units of the scene.
         */
        HALF_HEIGHT(TargetType.CAMERA, SCALAR_COMPONENTS),

        /**
         * Distance to the near clipping plane of a camera, in the units of the scene.
         */
        NEAR(TargetType.CAMERA, SCALAR_COMPONENTS),

        /**
         * Distance to the far clipping plane of a camera, in the units of the scene.
         */
        FAR(TargetType.CAMERA, SCALAR_COMPONENTS),

        /**
         * Weights of the morph targets of a node, one for each target, without unit. Values are not clamped. Their
         * number depends on the channel: see {@link AnimationChannel#getComponentCount()}.
         */
        MORPH_WEIGHTS(TargetType.NODE, CHANNEL_DEPENDENT_COMPONENTS),

        /**
         * Values of one operation of the local transform of a node, in the units of its type: see
         * {@link TransformOperation}. The operation and the values are given by the {@link AnimationTarget}, so their
         * number depends on the channel.
         */
        OPERATION(TargetType.NODE, CHANNEL_DEPENDENT_COMPONENTS),

        /**
         * Opacity of a material, from 0 (transparent) to 1 (opaque). Values are not clamped.
         */
        OPACITY(TargetType.MATERIAL, SCALAR_COMPONENTS),

        /**
         * Horizontal field of view of a perspective camera, in radians.
         */
        HORIZONTAL_FIELD_OF_VIEW(TargetType.CAMERA, SCALAR_COMPONENTS);

        /**
         * Type of the target that has the property.
         */
        private final TargetType targetType;

        /**
         * Number of values of the property, or 0 if it depends on the channel.
         */
        private final int componentCount;

        /**
         * Constructor.
         *
         * @param targetType     type of the target that has the property.
         * @param componentCount number of values of the property, or 0 if it depends on the channel.
         */
        Property(final TargetType targetType, final int componentCount) {
            this.targetType = targetType;
            this.componentCount = componentCount;
        }

        /**
         * Gets the type of the target that has the property.
         *
         * @return type of the target.
         */
        public TargetType getTargetType() {
            return targetType;
        }

        /**
         * Gets the number of values of the property.
         *
         * @return number of values: 4 for rotations and base colours, 3 for translations, scales and the other
         * colours, 1 for visibilities, opacities and values of cameras, and 0 for morph weights and operations, whose
         * number depends on the channel (see {@link AnimationChannel#getComponentCount()}).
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
         * Evaluator of a property other than a rotation, or null for a rotation.
         */
        private final KeyframeTrack.Evaluator<double[]> vectorEvaluator;

        /**
         * Evaluator of a rotation, or null otherwise.
         */
        private final KeyframeTrack.Evaluator<Quaternion> rotationEvaluator;

        /**
         * Last value of a property other than a rotation, or null for a rotation.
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
                vector = new double[channel.componentCount];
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
         * @param result array where the {@link AnimationChannel#getComponentCount()} values of the channel are
         *               written, which are (a, b, c, d), scalar first, for a rotation.
         * @param offset position of the array where the first value is written.
         * @throws IllegalArgumentException  if the time is NaN.
         * @throws IndexOutOfBoundsException if the values do not fit in the array at the offset.
         */
        void evaluate(final double time, final double[] result, final int offset) {
            if (rotationEvaluator == null) {
                vectorEvaluator.evaluate(time, vector);
                System.arraycopy(vector, 0, result, offset, vector.length);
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
