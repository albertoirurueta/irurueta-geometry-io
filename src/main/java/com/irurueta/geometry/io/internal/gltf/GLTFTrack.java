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

import java.util.Arrays;

/**
 * Keyframes of one property as glTF stores them: float times, float values and one of the interpolations of glTF.
 * <p>
 * Values are packed keyframe after keyframe, with {@link #getComponentCount()} values each. Quaternions are
 * (x, y, z, w), with the scalar part last, as in the file. Tangents of {@link Interpolation#CUBICSPLINE} are
 * derivatives per second.
 * <p>
 * The constructor checks what the reader requires, so that an instance can always be written: times are finite, not
 * negative and strictly increasing, values and tangents are finite, quaternions are not zero, and only cubic splines
 * have tangents, which need at least two keyframes.
 * <p>
 * Instances are immutable.
 */
final class GLTFTrack {

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_COMPONENTS = 4;

    /**
     * Factor between the length of a segment and the time from a keyframe to its B&eacute;zier control point.
     */
    private static final double CONTROL_POINTS = 3.0;

    /**
     * Rounding error accepted in the control points of a cubic spline.
     */
    private static final double LIMIT_TOLERANCE = 1e-6;

    /**
     * Interpolation between keyframes.
     */
    private final Interpolation interpolation;

    /**
     * Number of values of each keyframe.
     */
    private final int componentCount;

    /**
     * Whether the values are quaternions.
     */
    private final boolean rotation;

    /**
     * Times of the keyframes in seconds.
     */
    private final float[] times;

    /**
     * Values of the keyframes.
     */
    private final float[] values;

    /**
     * Incoming tangents, or null if the interpolation is not cubic.
     */
    private final float[] inTangents;

    /**
     * Outgoing tangents, or null if the interpolation is not cubic.
     */
    private final float[] outTangents;

    /**
     * Constructor. Arrays are copied.
     *
     * @param interpolation  interpolation between keyframes.
     * @param componentCount number of values of each keyframe, at least one, and 4 for rotations.
     * @param rotation       whether the values are quaternions (x, y, z, w).
     * @param times          times of the keyframes in seconds, at least one.
     * @param values         values of the keyframes.
     * @param inTangents     incoming tangents, as many as values, for cubic splines, and null otherwise.
     * @param outTangents    outgoing tangents, as many as values, for cubic splines, and null otherwise.
     * @throws IllegalArgumentException if the arguments break any of the rules of the class.
     */
    GLTFTrack(final Interpolation interpolation, final int componentCount, final boolean rotation,
              final float[] times, final float[] values, final float[] inTangents, final float[] outTangents) {
        if (interpolation == null || times == null || values == null) {
            throw new IllegalArgumentException("interpolation, times and values must not be null");
        }
        if (componentCount < 1 || (rotation && componentCount != QUATERNION_COMPONENTS)) {
            throw new IllegalArgumentException("wrong number of components: " + componentCount);
        }
        checkTimes(times);
        final var length = (long) times.length * componentCount;
        checkValues(values, length);
        final var cubic = interpolation == Interpolation.CUBICSPLINE;
        if (cubic) {
            if (times.length < 2) {
                throw new IllegalArgumentException("cubic splines need at least two keyframes");
            }
            checkValues(inTangents, length);
            checkValues(outTangents, length);
        } else if (inTangents != null || outTangents != null) {
            throw new IllegalArgumentException("only cubic splines have tangents");
        }
        if (rotation) {
            checkQuaternions(values);
        }
        this.interpolation = interpolation;
        this.componentCount = componentCount;
        this.rotation = rotation;
        this.times = times.clone();
        this.values = values.clone();
        this.inTangents = cubic ? inTangents.clone() : null;
        this.outTangents = cubic ? outTangents.clone() : null;
    }

    /**
     * Gets the interpolation between keyframes.
     *
     * @return interpolation.
     */
    Interpolation getInterpolation() {
        return interpolation;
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
     * Indicates whether the values are quaternions.
     *
     * @return true if they are.
     */
    boolean isRotation() {
        return rotation;
    }

    /**
     * Gets the number of keyframes.
     *
     * @return number of keyframes, at least one.
     */
    int getKeyframeCount() {
        return times.length;
    }

    /**
     * Gets the times of the keyframes.
     *
     * @return copy of the times in seconds.
     */
    float[] getTimes() {
        return times.clone();
    }

    /**
     * Gets the values of the keyframes.
     *
     * @return copy of the values.
     */
    float[] getValues() {
        return values.clone();
    }

    /**
     * Gets the incoming tangents.
     *
     * @return copy of the incoming tangents, or null if the interpolation is not cubic.
     */
    float[] getInTangents() {
        return inTangents == null ? null : inTangents.clone();
    }

    /**
     * Gets the outgoing tangents.
     *
     * @return copy of the outgoing tangents, or null if the interpolation is not cubic.
     */
    float[] getOutTangents() {
        return outTangents == null ? null : outTangents.clone();
    }

    /**
     * Indicates whether the track stays within some limits. For cubic splines, the control points of the B&eacute;zier
     * curve of each segment are checked, so a curve whose control points are within the limits stays within them.
     *
     * @param minimum smallest value.
     * @param maximum largest value.
     * @return true if it does.
     */
    boolean isWithin(final double minimum, final double maximum) {
        for (var i = 0; i < values.length; i++) {
            if (values[i] < minimum || values[i] > maximum) {
                return false;
            }
        }
        if (interpolation == Interpolation.CUBICSPLINE) {
            for (var k = 1; k < times.length; k++) {
                final var third = (times[k] - (double) times[k - 1]) / CONTROL_POINTS;
                for (var i = 0; i < componentCount; i++) {
                    final var end = k * componentCount + i;
                    final var start = end - componentCount;
                    final var first = values[start] + third * outTangents[start];
                    final var second = values[end] - third * inTangents[end];
                    if (Math.min(first, second) < minimum - LIMIT_TOLERANCE
                            || Math.max(first, second) > maximum + LIMIT_TOLERANCE) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /**
     * Creates a track from keyframes in double precision, as the model of the library has them: quaternions are
     * (a, b, c, d), scalar first. Quaternions are reordered and the signs of consecutive ones are aligned, together with
     * those of their tangents, because glTF viewers do not align the signs of cubic ones. Times that are the same as
     * {@code float} are joined, keeping the last keyframe, so cubic splines must not have any.
     *
     * @param interpolation  interpolation between keyframes.
     * @param componentCount number of values of each keyframe.
     * @param rotation       whether the values are quaternions.
     * @param times          times of the keyframes in seconds, not decreasing.
     * @param values         values of the keyframes.
     * @param inTangents     incoming tangents for cubic splines, or null.
     * @param outTangents    outgoing tangents for cubic splines, or null.
     * @return the track.
     * @throws IllegalArgumentException if the result breaks any of the rules of the class, for example because a value
     *                                  does not fit in a {@code float}.
     */
    static GLTFTrack of(final Interpolation interpolation, final int componentCount, final boolean rotation,
                        final double[] times, final double[] values, final double[] inTangents,
                        final double[] outTangents) {
        final var cubic = interpolation == Interpolation.CUBICSPLINE;
        final var floatTimes = new float[times.length];
        final var floatValues = new float[values.length];
        final var in = cubic ? new float[values.length] : null;
        final var out = cubic ? new float[values.length] : null;

        var count = 0;
        var sign = 1.0;
        for (var k = 0; k < times.length; k++) {
            final var time = (float) times[k];
            if (count > 0 && time == floatTimes[count - 1]) {
                // the last keyframe of those with the same time is kept
                count--;
            }
            final var source = k * componentCount;
            final var destination = count * componentCount;
            floatTimes[count] = time;
            if (rotation && count > 0) {
                var dot = 0.0;
                for (var i = 0; i < QUATERNION_COMPONENTS; i++) {
                    // the scalar part is moved to the last position
                    dot += values[source + (i + 1) % QUATERNION_COMPONENTS] * floatValues[destination
                            - componentCount + i];
                }
                sign = dot < 0.0 ? -1.0 : 1.0;
            } else {
                sign = 1.0;
            }
            for (var i = 0; i < componentCount; i++) {
                final var j = source + (rotation ? (i + 1) % QUATERNION_COMPONENTS : i);
                floatValues[destination + i] = (float) (sign * values[j]);
                if (cubic) {
                    in[destination + i] = (float) (sign * inTangents[j]);
                    out[destination + i] = (float) (sign * outTangents[j]);
                }
            }
            count++;
        }

        final var length = count * componentCount;
        return new GLTFTrack(interpolation, componentCount, rotation, Arrays.copyOf(floatTimes, count),
                Arrays.copyOf(floatValues, length), cubic ? Arrays.copyOf(in, length) : null,
                cubic ? Arrays.copyOf(out, length) : null);
    }

    /**
     * Checks the times of the keyframes.
     *
     * @param times the times.
     * @throws IllegalArgumentException if there are none, or they are not finite, not negative and strictly
     *                                  increasing.
     */
    private static void checkTimes(final float[] times) {
        if (times.length == 0) {
            throw new IllegalArgumentException("at least one keyframe is required");
        }
        var previous = -1.0f;
        for (final var time : times) {
            if (!(time >= 0.0f && time > previous && time < Float.POSITIVE_INFINITY)) {
                throw new IllegalArgumentException("times must be finite, not negative and strictly increasing");
            }
            previous = time;
        }
    }

    /**
     * Checks values or tangents.
     *
     * @param array    the array.
     * @param expected expected length.
     * @throws IllegalArgumentException if the array is null, has another length or a value that is not finite.
     */
    private static void checkValues(final float[] array, final long expected) {
        if (array == null || array.length != expected) {
            throw new IllegalArgumentException("values and tangents must have length " + expected);
        }
        for (final var value : array) {
            if (!Float.isFinite(value)) {
                throw new IllegalArgumentException("values and tangents must be finite");
            }
        }
    }

    /**
     * Checks that no quaternion is zero.
     *
     * @param quaternions the quaternions.
     * @throws IllegalArgumentException if one is zero.
     */
    private static void checkQuaternions(final float[] quaternions) {
        for (var offset = 0; offset < quaternions.length; offset += QUATERNION_COMPONENTS) {
            if (quaternions[offset] == 0.0f && quaternions[offset + 1] == 0.0f && quaternions[offset + 2] == 0.0f
                    && quaternions[offset + QUATERNION_COMPONENTS - 1] == 0.0f) {
                throw new IllegalArgumentException("quaternions must not be zero");
            }
        }
    }

    /**
     * Interpolation of a sampler of glTF.
     */
    enum Interpolation {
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
        CUBICSPLINE
    }
}
