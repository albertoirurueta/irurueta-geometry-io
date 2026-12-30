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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.AnimationChannel;
import com.irurueta.geometry.io.AnimationTarget;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.TransformOperation;

/**
 * Parts of a scene that the formats that store one (binary version 3 and JSON version 2) write and read in the same
 * way: the targets, keyframes and interpolation of animation channels and the operations of node transforms.
 * <p>
 * The values that are read from a file may not be valid for the scene model, which rejects them with an
 * {@link IllegalArgumentException}. The methods of this class translate it into a {@link GeometryDataException} that
 * has it as its cause, so callers do not have to.
 * <p>
 * The arrays of the keyframes of a channel are handled in a fixed order, which starts with the times and the values
 * and follows with those of its interpolation:
 * <ul>
 * <li>{@code STEP} and {@code LINEAR}: none.</li>
 * <li>{@code HERMITE} and {@code CUBICSPLINE}: in tangents and out tangents.</li>
 * <li>{@code BEZIER}: start control times, start control values, end control times and end control values.</li>
 * </ul>
 */
public final class SceneParts {

    /**
     * Number of arrays of a channel without tangents nor control points: times and values.
     */
    private static final int KEYFRAME_ARRAYS = 2;

    /**
     * Number of arrays of a channel with tangents.
     */
    private static final int TANGENT_ARRAYS = 4;

    /**
     * Number of arrays of a channel with control points.
     */
    private static final int CONTROL_POINT_ARRAYS = 6;

    /**
     * Position of the times in the arrays of a channel.
     */
    private static final int TIMES = 0;

    /**
     * Position of the values in the arrays of a channel.
     */
    private static final int VALUES = 1;

    /**
     * Position of the in tangents or of the start control times in the arrays of a channel.
     */
    private static final int FIRST_EXTRA = 2;

    /**
     * Position of the out tangents or of the start control values in the arrays of a channel.
     */
    private static final int SECOND_EXTRA = 3;

    /**
     * Position of the end control times in the arrays of a channel.
     */
    private static final int THIRD_EXTRA = 4;

    /**
     * Position of the end control values in the arrays of a channel.
     */
    private static final int FOURTH_EXTRA = 5;

    /**
     * Number of values of a translation or a scale.
     */
    private static final int VECTOR_LENGTH = 3;

    /**
     * Number of values of a rotation, either around an axis or as a quaternion.
     */
    private static final int ROTATION_LENGTH = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of values of a skew: the angle, the rotation axis and the translation axis.
     */
    private static final int SKEW_LENGTH = 7;

    /**
     * Number of values of a look at: the eye, the point of interest and the up direction.
     */
    private static final int LOOK_AT_LENGTH = 9;

    /**
     * Start of the messages about a channel of a property.
     */
    private static final String CHANNEL_OF = "a channel of ";

    /**
     * Constructor.
     */
    private SceneParts() {
    }

    /**
     * Gets the number of arrays of the keyframes of a channel, including its times and values.
     *
     * @param interpolation interpolation of the channel.
     * @return 2, 4 or 6.
     * @throws GeometryDataException if the interpolation is {@code null}.
     */
    public static int arrayCount(final AnimationChannel.Interpolation interpolation) throws GeometryDataException {
        if (interpolation == null) {
            throw new GeometryDataException("missing interpolation of an animation channel");
        }
        return switch (interpolation) {
            case STEP, LINEAR -> KEYFRAME_ARRAYS;
            case CUBICSPLINE, HERMITE -> TANGENT_ARRAYS;
            case BEZIER -> CONTROL_POINT_ARRAYS;
        };
    }

    /**
     * Gets the arrays of the keyframes of a channel in the order in which they are stored.
     *
     * @param channel channel.
     * @return copies of the arrays: times, values and those of its interpolation.
     */
    public static double[][] channelArrays(final AnimationChannel channel) {
        final var times = channel.getTimes();
        final var values = channel.getValues();
        return switch (channel.getInterpolation()) {
            case STEP, LINEAR -> new double[][]{times, values};
            case CUBICSPLINE, HERMITE -> new double[][]{
                times, values, channel.getInTangents(), channel.getOutTangents()};
            case BEZIER -> new double[][]{
                times, values, channel.getStartControlTimes(), channel.getStartControlValues(),
                channel.getEndControlTimes(), channel.getEndControlValues()};
        };
    }

    /**
     * Builds an animation channel.
     *
     * @param target        what the channel animates.
     * @param interpolation interpolation between keyframes.
     * @param arrays        arrays of the keyframes, in the order given by {@link #channelArrays(AnimationChannel)}.
     * @return the channel, which keeps copies of the arrays.
     * @throws GeometryDataException if the target or the interpolation are {@code null}, if the number of arrays is
     *                               not that of the interpolation or if the scene model rejects them, in which case
     *                               its exception is the cause.
     */
    public static AnimationChannel channel(final AnimationTarget target,
                                           final AnimationChannel.Interpolation interpolation,
                                           final double[][] arrays) throws GeometryDataException {
        final var count = arrayCount(interpolation);
        if (arrays == null || arrays.length != count) {
            throw new GeometryDataException("an animation channel with " + interpolation + " interpolation has "
                    + count + " arrays");
        }
        try {
            return switch (interpolation) {
                case STEP -> AnimationChannel.step(target, arrays[TIMES], arrays[VALUES]);
                case LINEAR -> AnimationChannel.linear(target, arrays[TIMES], arrays[VALUES]);
                case CUBICSPLINE -> AnimationChannel.cubicSpline(target, arrays[TIMES], arrays[VALUES],
                        arrays[FIRST_EXTRA], arrays[SECOND_EXTRA]);
                case HERMITE -> AnimationChannel.hermite(target, arrays[TIMES], arrays[VALUES], arrays[FIRST_EXTRA],
                        arrays[SECOND_EXTRA]);
                case BEZIER -> AnimationChannel.bezier(target, arrays[TIMES], arrays[VALUES], arrays[FIRST_EXTRA],
                        arrays[SECOND_EXTRA], arrays[THIRD_EXTRA], arrays[FOURTH_EXTRA]);
            };
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("wrong animation channel: " + e.getMessage(), e);
        }
    }

    /**
     * Builds the target of an animation channel from its five values, which are those given by the getters of
     * {@link AnimationTarget}.
     *
     * @param property       animated property.
     * @param index          index of the node, material or camera.
     * @param operation      index of the operation, or {@link AnimationTarget#NO_OPERATION} for a property other than
     *                       {@code OPERATION}.
     * @param firstComponent first animated component.
     * @param componentCount number of animated components, which is 0 for all the morph weights of a node.
     * @return the target.
     * @throws GeometryDataException if the property is {@code null} or the values are not valid for it. If the scene
     *                               model rejects them, its exception is the cause.
     */
    public static AnimationTarget target(final AnimationChannel.Property property, final int index,
                                         final int operation, final int firstComponent, final int componentCount)
            throws GeometryDataException {
        if (property == null) {
            throw new GeometryDataException("missing property of an animation channel");
        }
        final var isOperation = property == AnimationChannel.Property.OPERATION;
        if (!isOperation && operation != AnimationTarget.NO_OPERATION) {
            throw new GeometryDataException(CHANNEL_OF + property + " cannot have an operation");
        }
        try {
            if (isOperation) {
                return AnimationTarget.ofOperation(index, operation, firstComponent, componentCount);
            }
            if (property.getTargetType() == AnimationChannel.TargetType.MATERIAL) {
                return AnimationTarget.ofColor(property, index, firstComponent, componentCount);
            }
            if (property == AnimationChannel.Property.MORPH_WEIGHTS && componentCount != 0) {
                return AnimationTarget.ofMorphWeights(index, firstComponent, componentCount);
            }
            // the rest of the targets animate all the components of their property
            if (firstComponent != 0 || componentCount != property.getComponentCount()) {
                throw new GeometryDataException(CHANNEL_OF + property + " cannot animate " + componentCount
                        + " components from " + firstComponent);
            }
            return AnimationTarget.of(property, index);
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("wrong target of an animation channel: " + e.getMessage(), e);
        }
    }

    /**
     * Builds an operation of the transform of a node.
     *
     * @param type   type of the operation.
     * @param name   name of the operation, which can be {@code null}.
     * @param values values of the operation, in the order of {@link TransformOperation#getValues()}.
     * @return the operation.
     * @throws GeometryDataException if the type or the values are {@code null}, if the number of values is not that of
     *                               the type or if the scene model rejects them, in which case its exception is the
     *                               cause.
     */
    public static TransformOperation operation(final TransformOperation.Type type, final String name,
                                               final double[] values) throws GeometryDataException {
        if (type == null || values == null) {
            throw new GeometryDataException("missing type or values of a transform operation");
        }
        final var count = switch (type) {
            case TRANSLATION, SCALE -> VECTOR_LENGTH;
            case AXIS_ROTATION, QUATERNION_ROTATION -> ROTATION_LENGTH;
            case MATRIX -> MATRIX_LENGTH;
            case SKEW -> SKEW_LENGTH;
            case LOOK_AT -> LOOK_AT_LENGTH;
        };
        if (values.length != count) {
            throw new GeometryDataException("a transform operation of type " + type + " has " + count
                    + " values, not " + values.length);
        }
        try {
            return switch (type) {
                case TRANSLATION -> TransformOperation.translation(name, values[0], values[1], values[2]);
                case SCALE -> TransformOperation.scale(name, values[0], values[1], values[2]);
                case AXIS_ROTATION -> TransformOperation.axisRotation(name, values[0], values[1], values[2],
                        values[VECTOR_LENGTH]);
                case QUATERNION_ROTATION -> TransformOperation.quaternionRotation(name, values[0], values[1],
                        values[2], values[VECTOR_LENGTH]);
                case MATRIX -> TransformOperation.matrix(name, values);
                case SKEW -> TransformOperation.skew(name, values[0], vector(values, 1),
                        vector(values, 1 + VECTOR_LENGTH));
                case LOOK_AT -> TransformOperation.lookAt(name, vector(values, 0), vector(values, VECTOR_LENGTH),
                        vector(values, 2 * VECTOR_LENGTH));
            };
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("wrong transform operation: " + e.getMessage(), e);
        }
    }

    /**
     * Copies three consecutive values.
     *
     * @param values values.
     * @param offset position of the first one.
     * @return the three values.
     */
    private static double[] vector(final double[] values, final int offset) {
        return new double[]{values[offset], values[offset + 1], values[offset + 2]};
    }
}
