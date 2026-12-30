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
import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.Animation;
import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationSampler;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.ScenePose;
import com.irurueta.geometry.io.TransformOperation;
import java.util.Arrays;
import java.util.List;
import java.util.Set;

/**
 * Converts the channels of the operations of the transform of a node, which glTF does not have, into linear keyframes of
 * translation, rotation and scale that share their times.
 * <p>
 * The local matrix of the node is evaluated by {@link AnimationSampler} and decomposed with {@link GLTFTransforms}, and
 * keyframes are added by {@link GLTFTrackSampler} until the matrix composed from the interpolated translation, rotation
 * and scale is close to it: translations differ by at most 1e-4 of their range, and the rest of the matrix by at most
 * 1e-4 of its norm. Matrices with shear are compared with their closest decomposition, which is what can be written.
 * Breakpoints are the keyframes of all the channels, and each interval between them is divided so that rotations turn
 * at most 45 degrees between keyframes, up to 1024 parts, so that whole turns are not missed.
 * <p>
 * Instances reuse a pose of the scene, hence they are not safe for several threads.
 */
final class GLTFNodeTrackConverter {

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION_LENGTH = 4;

    /**
     * Rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Largest angle that a rotation turns between two keyframes.
     */
    private static final double MAX_ANGLE_STEP = Math.PI / 4.0;

    /**
     * Number of parts of each interval between breakpoints where angles and ranges are measured.
     */
    private static final int SEGMENT_SAMPLES = 16;

    /**
     * Fraction of the largest value below which differences are due to the precision of {@code float} values.
     */
    private static final double FLOAT_TOLERANCE = 1e-6;

    /**
     * Scene of the nodes.
     */
    private final Scene scene;

    /**
     * Pose where nodes are evaluated.
     */
    private final ScenePose pose;

    /**
     * Constructor.
     *
     * @param scene scene of the nodes.
     * @throws IllegalArgumentException if the scene is null.
     */
    GLTFNodeTrackConverter(final Scene scene) {
        if (scene == null) {
            throw new IllegalArgumentException("scene must not be null");
        }
        this.scene = scene;
        pose = new ScenePose(scene);
    }

    /**
     * Converts the operation channels of a node, cut to the times from 0 to a duration.
     *
     * @param animation animation of the scene.
     * @param node      index of the node.
     * @param duration  duration of the animation in seconds, finite and not negative.
     * @param lost      set where {@link GeometryFeature#ANIMATIONS} is added if the result is not exact: the matrix has
     *                  shear at some time, or a rotation turns too much to be followed.
     * @return the tracks, where those that always have the value of {@link GLTFTransforms#rest} are null.
     * @throws IllegalArgumentException if an argument is null, the node has no channels of operations, the duration is
     *                                  not valid, or a value does not fit in a {@code float}.
     */
    Tracks convert(final Animation animation, final int node, final double duration,
                   final Set<GeometryFeature> lost) {
        if (animation == null || lost == null) {
            throw new IllegalArgumentException("animation and lost must not be null");
        }
        final var channels = animation.getChannels().stream()
                .filter(channel -> channel.getProperty() == AnimationChannel.Property.OPERATION
                        && channel.getTargetIndex() == node)
                .toList();
        if (channels.isEmpty()) {
            throw new IllegalArgumentException("node " + node + " has no channels of operations");
        }
        return new Conversion(channels, node, duration).run(lost);
    }

    /**
     * Gets the angle between two rotations given by quaternions that are interpolated, without taking the shortest
     * path, since the values of operations are not.
     *
     * @param first  a quaternion.
     * @param second another one.
     * @return the angle in radians, or 0 if a quaternion is zero.
     */
    private static double angle(final double[] first, final double[] second) {
        var dot = 0.0;
        var firstNorm = 0.0;
        var secondNorm = 0.0;
        for (var i = 0; i < QUATERNION_LENGTH; i++) {
            dot += first[i] * second[i];
            firstNorm += first[i] * first[i];
            secondNorm += second[i] * second[i];
        }
        final var norm = Math.sqrt(firstNorm * secondNorm);
        return norm > 0.0 ? 2.0 * Math.acos(Math.clamp(dot / norm, -1.0, 1.0)) : 0.0;
    }

    /**
     * Indicates whether all the keyframes have a value.
     *
     * @param values    values of the keyframes.
     * @param rest      the value.
     * @param rotation  whether they are quaternions, which are equal to their opposite.
     * @return true if they do.
     */
    private static boolean isConstant(final double[] values, final double[] rest, final boolean rotation) {
        var magnitude = 1.0;
        for (final var value : rest) {
            magnitude = Math.max(magnitude, Math.abs(value));
        }
        for (var offset = 0; offset < values.length; offset += rest.length) {
            var sign = 1.0;
            if (rotation) {
                var dot = 0.0;
                for (var i = 0; i < rest.length; i++) {
                    dot += values[offset + i] * rest[i];
                }
                sign = dot < 0.0 ? -1.0 : 1.0;
            }
            for (var i = 0; i < rest.length; i++) {
                if (Math.abs(sign * values[offset + i] - rest[i]) > FLOAT_TOLERANCE * magnitude) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Tracks of the translation, rotation and scale of a node, which have the same times.
     *
     * @param translation track of the translation, or null if the rest value does not change.
     * @param rotation    track of the rotation (x, y, z, w), or null if the rest value does not change.
     * @param scale       track of the scale, or null if the rest value does not change.
     */
    record Tracks(GLTFTrack translation, GLTFTrack rotation, GLTFTrack scale) {
    }

    /**
     * Conversion of the channels of one node.
     */
    private final class Conversion implements GLTFTrackSampler.Criterion {

        /**
         * Channels of the node.
         */
        private final List<AnimationChannel> channels;

        /**
         * Index of the node.
         */
        private final int node;

        /**
         * Duration of the animation.
         */
        private final double duration;

        /**
         * Sampler of the channels of the node.
         */
        private final AnimationSampler sampler;

        /**
         * Local matrix of the node as the pose gives it.
         */
        private final float[] matrix = new float[Transform4x4.MATRIX_LENGTH];

        /**
         * Largest difference of translations that is accepted.
         */
        private double translationTolerance;

        /**
         * Largest norm of the linear part of the matrices, for the precision of {@code float} values.
         */
        private double largestNorm;

        /**
         * Whether something cannot be written exactly.
         */
        private boolean inexact;

        /**
         * Constructor.
         *
         * @param channels channels of the node.
         * @param node     index of the node.
         * @param duration duration of the animation.
         */
        private Conversion(final List<AnimationChannel> channels, final int node, final double duration) {
            this.channels = channels;
            this.node = node;
            this.duration = duration;
            sampler = new AnimationSampler(scene, new Animation(null, channels));
        }

        @Override
        public int minimumDepth(final double from, final double to) {
            var total = 0.0;
            for (var i = 0; i < channels.size(); i++) {
                total += sweptAngle(i, from, to);
            }
            // rounding errors must not add a level
            final var parts = Math.ceil(total / MAX_ANGLE_STEP - FLOAT_TOLERANCE);
            var depth = GLTFTrackSampler.MIN_DEPTH;
            while (depth < GLTFTrackSampler.MAX_DEPTH && (1 << depth) < parts) {
                depth++;
            }
            inexact |= (1 << depth) < parts;
            return depth;
        }

        @Override
        public boolean isLinear(final double[] from, final double[] to, final double fraction,
                                final double[] actual) {
            // a matrix with a scale of 0 takes the axes that it does not give from the other end
            var start = GLTFTransforms.decompose(from, null);
            var end = GLTFTransforms.decompose(to, start);
            if (start.isDegenerate() && !end.isDegenerate()) {
                end = GLTFTransforms.decompose(to, null);
                start = GLTFTransforms.decompose(from, end);
            }

            final var rotation = new double[QUATERNION_LENGTH];
            final var first = start.getRotation();
            final var second = end.getRotation();
            Quaternion.slerp(first, 0, second, 0, fraction, rotation, 0);
            final var interpolated = new double[Transform4x4.MATRIX_LENGTH];
            Transform4x4.compose(lerp(start.getTranslation(), end.getTranslation(), fraction), 0, rotation, 0,
                    lerp(start.getScale(), end.getScale(), fraction), 0, interpolated, 0);

            final var exact = GLTFTransforms.decompose(actual, null);
            inexact |= !exact.isExact();
            final var expected = new double[Transform4x4.MATRIX_LENGTH];
            exact.getMatrix(expected);

            var difference = 0.0;
            var norm = 0.0;
            for (var column = 0; column < VECTOR_LENGTH; column++) {
                for (var row = 0; row < VECTOR_LENGTH; row++) {
                    final var i = column * MATRIX_SIZE + row;
                    difference += (interpolated[i] - expected[i]) * (interpolated[i] - expected[i]);
                    norm += expected[i] * expected[i];
                }
            }
            for (var i = MATRIX_SIZE * VECTOR_LENGTH; i < Transform4x4.MATRIX_LENGTH - 1; i++) {
                if (Math.abs(interpolated[i] - expected[i]) > translationTolerance) {
                    return false;
                }
            }
            return Math.sqrt(difference) <= GLTFTrackSampler.RELATIVE_TOLERANCE * Math.sqrt(norm)
                    + FLOAT_TOLERANCE * largestNorm;
        }

        /**
         * Creates the tracks.
         *
         * @param lost set where losses are added.
         * @return the tracks.
         */
        private Tracks run(final Set<GeometryFeature> lost) {
            final var breakpoints = channels.stream().flatMapToDouble(channel -> Arrays.stream(channel.getTimes()))
                    .sorted().distinct().toArray();
            final var jumps = GLTFTrackConverter.stepJumps(channels, breakpoints);
            measure(breakpoints);
            final var keyframes = GLTFTrackSampler.keyframes(this::evaluate, Transform4x4.MATRIX_LENGTH, breakpoints,
                    jumps, duration, this);

            final var rest = GLTFTransforms.rest(scene.getNode(node).getLocalTransform());
            final var transforms = decompose(keyframes.values(), rest);
            final var count = transforms.length;
            final var times = new double[count];
            final var translations = new double[count * VECTOR_LENGTH];
            final var rotations = new double[count * QUATERNION_LENGTH];
            final var scales = new double[count * VECTOR_LENGTH];
            for (var k = 0; k < count; k++) {
                times[k] = keyframes.times()[k];
                inexact |= !transforms[k].isExact();
                System.arraycopy(transforms[k].getTranslation(), 0, translations, k * VECTOR_LENGTH, VECTOR_LENGTH);
                System.arraycopy(transforms[k].getRotation(), 0, rotations, k * QUATERNION_LENGTH,
                        QUATERNION_LENGTH);
                System.arraycopy(transforms[k].getScale(), 0, scales, k * VECTOR_LENGTH, VECTOR_LENGTH);
            }
            if (inexact) {
                lost.add(GeometryFeature.ANIMATIONS);
            }
            return new Tracks(track(times, translations, rest.getTranslation(), false),
                    track(times, rotations, rest.getRotation(), true),
                    track(times, scales, rest.getScale(), false));
        }

        /**
         * Decomposes the matrices of the keyframes. Each one is close to the previous one, except those with a scale of
         * 0, which are close to the next one if it does not have any.
         *
         * @param matrices matrices of the keyframes.
         * @param rest     rest transform, which the first keyframe is close to.
         * @return the transforms.
         */
        private GLTFTransforms[] decompose(final List<double[]> matrices, final GLTFTransforms rest) {
            final var count = matrices.size();
            final var result = new GLTFTransforms[count];
            var reference = rest;
            for (var k = 0; k < count; k++) {
                var transform = GLTFTransforms.decompose(matrices.get(k), reference);
                if (transform.isDegenerate() && k + 1 < count) {
                    final var next = GLTFTransforms.decompose(matrices.get(k + 1), reference);
                    if (!next.isDegenerate()) {
                        transform = GLTFTransforms.decompose(matrices.get(k), next);
                    }
                }
                result[k] = transform;
                reference = transform;
            }
            return result;
        }

        /**
         * Creates a linear track, unless it always has the rest value.
         *
         * @param times    times of the keyframes.
         * @param values   values of the keyframes.
         * @param rest     rest value.
         * @param rotation whether they are quaternions (a, b, c, d).
         * @return the track, or null.
         */
        private GLTFTrack track(final double[] times, final double[] values, final double[] rest,
                                final boolean rotation) {
            return isConstant(values, rest, rotation) ? null
                    : GLTFTrack.of(GLTFTrack.Interpolation.LINEAR, rest.length, rotation, times, values, null, null);
        }

        /**
         * Sets the tolerances from the values of the matrices between the breakpoints that are written.
         *
         * @param breakpoints times of all the keyframes.
         */
        private void measure(final double[] breakpoints) {
            final var minimum = new double[]{Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE};
            final var maximum = new double[]{-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
            final var values = new double[Transform4x4.MATRIX_LENGTH];
            var magnitude = 0.0;
            for (var k = 0; k < breakpoints.length; k++) {
                final var from = breakpoints[k];
                final var to = breakpoints[Math.min(k + 1, breakpoints.length - 1)];
                for (var j = 0; j < SEGMENT_SAMPLES; j++) {
                    evaluate(Math.clamp(from + (to - from) * j / SEGMENT_SAMPLES, 0.0, Math.max(duration, 0.0)),
                            values);
                    var norm = 0.0;
                    for (var i = 0; i < MATRIX_SIZE * VECTOR_LENGTH; i++) {
                        norm += values[i] * values[i];
                    }
                    largestNorm = Math.max(largestNorm, Math.sqrt(norm));
                    for (var i = 0; i < VECTOR_LENGTH; i++) {
                        final var value = values[MATRIX_SIZE * VECTOR_LENGTH + i];
                        minimum[i] = Math.min(minimum[i], value);
                        maximum[i] = Math.max(maximum[i], value);
                        magnitude = Math.max(magnitude, Math.abs(value));
                    }
                }
            }
            var range = 0.0;
            for (var i = 0; i < VECTOR_LENGTH; i++) {
                range = Math.max(range, maximum[i] - minimum[i]);
            }
            translationTolerance = Math.max(range * GLTFTrackSampler.RELATIVE_TOLERANCE, magnitude * FLOAT_TOLERANCE);
        }

        /**
         * Gets the local matrix of the node.
         *
         * @param time   time in seconds.
         * @param result array where the 16 values are written.
         * @throws IllegalArgumentException if a value does not fit in a {@code float}.
         */
        private void evaluate(final double time, final double[] result) {
            sampler.sample(time, pose);
            pose.getLocalMatrix(node, matrix, 0);
            for (var i = 0; i < matrix.length; i++) {
                if (!Float.isFinite(matrix[i])) {
                    throw new IllegalArgumentException("the matrix of node " + node + " does not fit in float values");
                }
                result[i] = matrix[i];
            }
        }

        /**
         * Gets the angle that a channel turns in an interval. Channels that do not animate a rotation do not turn.
         *
         * @param index index of the channel.
         * @param from  start of the interval.
         * @param to    end of the interval.
         * @return angle in radians.
         */
        private double sweptAngle(final int index, final double from, final double to) {
            final var channel = channels.get(index);
            final var target = channel.getTarget();
            final var operation = scene.getNode(node).getLocalTransform().getOperations().get(target.getOperation());
            final var type = operation.getType();
            final var first = target.getFirstComponent();
            final var axisAngle = type == TransformOperation.Type.AXIS_ROTATION
                    // the angle follows the three values of the axis
                    && first + channel.getComponentCount() > VECTOR_LENGTH;
            if (!axisAngle && type != TransformOperation.Type.QUATERNION_ROTATION) {
                return 0.0;
            }
            final var previous = operation.getValues();
            final var current = previous.clone();
            sampler.sampleChannel(index, from, previous, first);
            var result = 0.0;
            for (var j = 1; j <= SEGMENT_SAMPLES; j++) {
                // the value of the end is that before a jump
                final var time = j == SEGMENT_SAMPLES ? Math.nextDown(to) : from + (to - from) * j / SEGMENT_SAMPLES;
                sampler.sampleChannel(index, time, current, first);
                result += axisAngle ? Math.abs(current[VECTOR_LENGTH] - previous[VECTOR_LENGTH])
                        : angle(previous, current);
                System.arraycopy(current, 0, previous, 0, current.length);
            }
            return result;
        }

        /**
         * Interpolates two vectors.
         *
         * @param from     first vector.
         * @param to       second vector.
         * @param fraction position between them.
         * @return a new vector.
         */
        private double[] lerp(final double[] from, final double[] to, final double fraction) {
            final var result = new double[from.length];
            for (var i = 0; i < from.length; i++) {
                result[i] = from[i] + (to[i] - from[i]) * fraction;
            }
            return result;
        }
    }
}
