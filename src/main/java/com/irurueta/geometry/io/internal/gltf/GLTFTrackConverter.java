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

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

/**
 * Converts the channel of one property of a node, material or camera, or the channels of some of its values, into the
 * keyframes of glTF, cut to the times from 0 to the duration of the animation, since glTF has no negative times.
 * <p>
 * Keyframes are kept when glTF can express the interpolation exactly: {@code STEP}, {@code LINEAR} and
 * {@code CUBICSPLINE} are the same; {@code HERMITE} is a cubic spline whose tangents are divided by the length of their
 * segments; and {@code BEZIER} with control times at 1/3 and 2/3 of each segment (within a relative tolerance of 1e-9)
 * is also a cubic spline. Channels of different values of a property must have the same times and interpolation, and the
 * values without a channel keep their rest value. Cubic rotations must also have keyframes of equal norm. Everything
 * else, and cubic splines that are cut inside a segment or have times that are the same as {@code float}, is resampled
 * with {@link GLTFTrackSampler}. Values are evaluated by {@link AnimationSampler}.
 */
final class GLTFTrackConverter {

    /**
     * Relative tolerance of the control times of B&eacute;zier curves that are cubic splines.
     */
    private static final double CONTROL_TIME_TOLERANCE = 1e-9;

    /**
     * Relative difference of the norms of the quaternions of a cubic spline that are considered equal.
     */
    private static final double NORM_TOLERANCE = 1e-6;

    /**
     * Factor between the tangent of a B&eacute;zier curve and the distance to its control point.
     */
    private static final double BEZIER_TANGENT = 3.0;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_COMPONENTS = 4;

    /**
     * Sampler that evaluates the channels.
     */
    private final AnimationSampler sampler;

    /**
     * Indices of the channels of the property in the animation.
     */
    private final int[] indices;

    /**
     * Channels of the property.
     */
    private final List<AnimationChannel> channels;

    /**
     * Rest values of the property.
     */
    private final double[] rest;

    /**
     * Duration of the animation.
     */
    private final double duration;

    /**
     * Whether the property is a rotation.
     */
    private final boolean rotation;

    /**
     * Constructor.
     *
     * @param sampler  sampler that evaluates the channels.
     * @param indices  indices of the channels.
     * @param rest     rest values of the property.
     * @param duration duration of the animation.
     */
    private GLTFTrackConverter(final AnimationSampler sampler, final int[] indices, final double[] rest,
                               final double duration) {
        this.sampler = sampler;
        this.indices = indices;
        this.rest = rest;
        this.duration = duration;
        final var all = sampler.getAnimation().getChannels();
        channels = Arrays.stream(indices).mapToObj(all::get).toList();
        rotation = channels.getFirst().getProperty() == AnimationChannel.Property.ROTATION;
    }

    /**
     * Converts the channels of one property. Operations of transforms are not converted by this class.
     *
     * @param sampler  sampler of the animation.
     * @param indices  indices in the animation of all the channels of the property of one target, at least one.
     * @param rest     value of the whole property without animation, which gives its number of values. Rotations are
     *                 (a, b, c, d), scalar first.
     * @param duration duration of the animation in seconds, finite and not negative.
     * @return the track.
     * @throws IllegalArgumentException if an argument is null, there are no channels, their values do not fit in the
     *                                  rest value, the duration is not valid, or a value does not fit in a
     *                                  {@code float}.
     */
    static GLTFTrack convert(final AnimationSampler sampler, final int[] indices, final double[] rest,
                             final double duration) {
        if (sampler == null || indices == null || indices.length == 0 || rest == null) {
            throw new IllegalArgumentException("sampler, channels and rest value are required");
        }
        if (!(duration >= 0.0 && duration < Double.POSITIVE_INFINITY)) {
            throw new IllegalArgumentException("duration must be finite and not negative: " + duration);
        }
        final var converter = new GLTFTrackConverter(sampler, indices, rest, duration);
        for (final var channel : converter.channels) {
            if (channel.getTarget().getFirstComponent() + channel.getComponentCount() > rest.length) {
                throw new IllegalArgumentException("the values of a channel do not fit in the rest value");
            }
        }
        final var exact = converter.convertExactly();
        return exact != null ? exact : converter.resampleProperty();
    }

    /**
     * Resamples a function of the values of some channels with linear keyframes. Breakpoints are the times of the
     * keyframes of all the channels, with a jump where a {@code STEP} channel changes its value.
     *
     * @param channels channels that the function evaluates, at least one.
     * @param function function that is sampled. It must hold its value before the first keyframe and after the last
     *                 one, as channels do.
     * @param kind     what the values of the function are.
     * @param duration duration of the animation in seconds, finite and not negative.
     * @return the track.
     * @throws IllegalArgumentException if an argument is not valid or a value does not fit in a {@code float}.
     */
    static GLTFTrack resample(final List<AnimationChannel> channels, final GLTFTrackSampler.Function function,
                              final GLTFTrackSampler.Kind kind, final double duration) {
        final var breakpoints = channels.stream().flatMapToDouble(channel -> Arrays.stream(channel.getTimes()))
                .sorted().distinct().toArray();
        final var jumps = stepJumps(channels, breakpoints);
        return GLTFTrackSampler.sample(function, breakpoints, jumps, kind, duration);
    }

    /**
     * Gets whether the values of a step channel change at each breakpoint.
     *
     * @param channels    channels.
     * @param breakpoints times of all the keyframes of the channels, strictly increasing.
     * @return true where a function of the channels is discontinuous.
     */
    static boolean[] stepJumps(final List<AnimationChannel> channels, final double[] breakpoints) {
        final var result = new boolean[breakpoints.length];
        for (final var channel : channels) {
            if (channel.getInterpolation() == AnimationChannel.Interpolation.STEP) {
                final var times = channel.getTimes();
                final var values = channel.getValues();
                final var components = channel.getComponentCount();
                for (var k = 1; k < times.length; k++) {
                    final var start = k * components;
                    if (!Arrays.equals(values, start - components, start, values, start, start + components)) {
                        result[Arrays.binarySearch(breakpoints, times[k])] = true;
                    }
                }
            }
        }
        return result;
    }

    /**
     * Converts the channels keeping their keyframes.
     *
     * @return the track, or null if it is not possible.
     */
    private GLTFTrack convertExactly() {
        final var first = channels.getFirst();
        final var interpolation = first.getInterpolation();
        final var times = first.getTimes();
        for (final var channel : channels) {
            if (channel.getInterpolation() != interpolation || !Arrays.equals(channel.getTimes(), times)
                    || interpolation == AnimationChannel.Interpolation.BEZIER && !hasUniformControlTimes(channel)) {
                return null;
            }
        }
        return switch (interpolation) {
            case STEP -> cut(GLTFTrack.Interpolation.STEP, times);
            case LINEAR -> cut(GLTFTrack.Interpolation.LINEAR, times);
            case CUBICSPLINE, HERMITE, BEZIER -> cubic(times);
        };
    }

    /**
     * Cuts keyframes that are held or interpolated linearly, adding the keyframes of the limits of the interval.
     *
     * @param interpolation interpolation of the result.
     * @param times         times of the channels.
     * @return the track.
     */
    private GLTFTrack cut(final GLTFTrack.Interpolation interpolation, final double[] times) {
        final var first = times[0];
        final var last = times[times.length - 1];
        final var result = new double[times.length + 2];
        var count = 0;
        if (last < 0.0 || first > duration) {
            result[count++] = 0.0;
        } else {
            if (first < 0.0) {
                result[count++] = 0.0;
            }
            for (final var time : times) {
                // a keyframe at 0 replaces the one of the cut
                if (time >= 0.0 && time <= duration) {
                    if (count > 0 && result[count - 1] == time) {
                        count--;
                    }
                    result[count++] = time;
                }
            }
            if (last > duration && result[count - 1] < duration) {
                result[count++] = duration;
            }
        }

        final var values = new double[count * rest.length];
        final var value = new double[rest.length];
        for (var k = 0; k < count; k++) {
            evaluate(result[k], value);
            System.arraycopy(value, 0, values, k * rest.length, rest.length);
        }
        return GLTFTrack.of(interpolation, rest.length, rotation, Arrays.copyOf(result, count), values, null, null);
    }

    /**
     * Converts cubic channels, all with the same interpolation and times.
     *
     * @param times times of the channels.
     * @return the track, or null if the channels need to be resampled.
     */
    private GLTFTrack cubic(final double[] times) {
        final var first = times[0];
        final var last = times[times.length - 1];
        if (last < 0.0 || first > duration
                || first < 0.0 && last > 0.0 && Arrays.binarySearch(times, 0.0) < 0
                || last > duration && first < duration && Arrays.binarySearch(times, duration) < 0) {
            return null;
        }

        final var from = (int) Arrays.stream(times).filter(time -> time < 0.0).count();
        final var to = (int) Arrays.stream(times).filter(time -> time <= duration).count();
        if (IntStream.range(from + 1, to).anyMatch(k -> (float) times[k] == (float) times[k - 1])) {
            return null;
        }

        final var components = rest.length;
        final var values = new double[times.length * components];
        final var in = new double[values.length];
        final var out = new double[values.length];
        for (var k = 0; k < times.length; k++) {
            System.arraycopy(rest, 0, values, k * components, components);
        }
        for (final var channel : channels) {
            fill(channel, times, values, in, out);
        }
        if (rotation && !normalize(values, in, out)) {
            return null;
        }

        final var start = from * components;
        final var end = to * components;
        final var cutTimes = Arrays.copyOfRange(times, from, to);
        final var cutValues = Arrays.copyOfRange(values, start, end);
        if (to - from == 1) {
            return GLTFTrack.of(GLTFTrack.Interpolation.LINEAR, components, rotation, cutTimes, cutValues, null,
                    null);
        }
        return GLTFTrack.of(GLTFTrack.Interpolation.CUBICSPLINE, components, rotation, cutTimes, cutValues,
                Arrays.copyOfRange(in, start, end), Arrays.copyOfRange(out, start, end));
    }

    /**
     * Writes the values and the tangents per second of a cubic channel among those of the property. Values are taken
     * as they are, without normalising quaternions or aligning their signs.
     *
     * @param channel the channel.
     * @param times   times of the channel.
     * @param values  values of the property.
     * @param in      incoming tangents of the property.
     * @param out     outgoing tangents of the property.
     */
    private void fill(final AnimationChannel channel, final double[] times, final double[] values, final double[] in,
                      final double[] out) {
        final var components = channel.getComponentCount();
        final var offset = channel.getTarget().getFirstComponent();
        final var source = channel.getValues();
        final var bezier = channel.getInterpolation() == AnimationChannel.Interpolation.BEZIER;
        final var inTangents = bezier ? channel.getEndControlValues() : channel.getInTangents();
        final var outTangents = bezier ? channel.getStartControlValues() : channel.getOutTangents();
        for (var k = 0; k < times.length; k++) {
            for (var i = 0; i < components; i++) {
                final var position = k * rest.length + offset + i;
                final var index = k * components + i;
                values[position] = source[index];
                switch (channel.getInterpolation()) {
                    case HERMITE -> {
                        // the first incoming and the last outgoing tangents do not belong to any segment
                        if (k > 0) {
                            in[position] = inTangents[index] / (times[k] - times[k - 1]);
                        }
                        if (k < times.length - 1) {
                            out[position] = outTangents[index] / (times[k + 1] - times[k]);
                        }
                    }
                    case BEZIER -> {
                        // control values are given by segment
                        if (k > 0) {
                            in[position] = BEZIER_TANGENT * (source[index] - inTangents[index - components])
                                    / (times[k] - times[k - 1]);
                        }
                        if (k < times.length - 1) {
                            out[position] = BEZIER_TANGENT * (outTangents[index] - source[index])
                                    / (times[k + 1] - times[k]);
                        }
                    }
                    default -> {
                        in[position] = inTangents[index];
                        out[position] = outTangents[index];
                    }
                }
            }
        }
    }

    /**
     * Resamples the channels of the property.
     *
     * @return the track.
     */
    private GLTFTrack resampleProperty() {
        final var kind = rotation ? GLTFTrackSampler.Kind.ROTATION : GLTFTrackSampler.Kind.values(rest.length);
        return resample(channels, this::evaluate, kind, duration);
    }

    /**
     * Evaluates the property.
     *
     * @param time   time in seconds.
     * @param result array where the values of the whole property are written.
     */
    private void evaluate(final double time, final double[] result) {
        System.arraycopy(rest, 0, result, 0, rest.length);
        for (var i = 0; i < indices.length; i++) {
            sampler.sampleChannel(indices[i], time, result, channels.get(i).getTarget().getFirstComponent());
        }
    }

    /**
     * Indicates whether the control points of all the segments of a B&eacute;zier channel are at 1/3 and 2/3 of them,
     * so that time is linear in the parameter of the curve.
     *
     * @param channel the channel.
     * @return true if they are.
     */
    private static boolean hasUniformControlTimes(final AnimationChannel channel) {
        final var times = channel.getTimes();
        final var start = channel.getStartControlTimes();
        final var end = channel.getEndControlTimes();
        final var segments = times.length - 1;
        // control times are shared by all values or given for each one
        final var perSegment = segments == 0 ? 1 : start.length / segments;
        for (var i = 0; i < start.length; i++) {
            final var segment = i / perSegment;
            final var length = times[segment + 1] - times[segment];
            final var tolerance = CONTROL_TIME_TOLERANCE * length;
            if (Math.abs(start[i] - (times[segment] + length / BEZIER_TANGENT)) > tolerance
                    || Math.abs(end[i] - (times[segment + 1] - length / BEZIER_TANGENT)) > tolerance) {
                return false;
            }
        }
        return true;
    }

    /**
     * Makes the quaternions of a cubic spline unit, dividing values and tangents by the norm that all of them share,
     * which does not change the rotations.
     *
     * @param values values.
     * @param in     incoming tangents.
     * @param out    outgoing tangents.
     * @return false if the norms are different, and then nothing is changed.
     */
    private static boolean normalize(final double[] values, final double[] in, final double[] out) {
        final var norms = IntStream.range(0, values.length / QUATERNION_COMPONENTS).mapToDouble(k -> {
            var sum = 0.0;
            for (var i = k * QUATERNION_COMPONENTS; i < (k + 1) * QUATERNION_COMPONENTS; i++) {
                sum += values[i] * values[i];
            }
            return Math.sqrt(sum);
        }).toArray();
        final var norm = norms[0];
        if (Arrays.stream(norms).anyMatch(other -> Math.abs(other - norm) > NORM_TOLERANCE * norm)) {
            return false;
        }
        for (var i = 0; i < values.length; i++) {
            values[i] /= norm;
            in[i] /= norm;
            out[i] /= norm;
        }
        return true;
    }
}
