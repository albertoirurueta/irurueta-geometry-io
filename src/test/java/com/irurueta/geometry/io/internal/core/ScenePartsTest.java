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
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.SceneSamples;
import com.irurueta.geometry.io.TransformOperation;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link SceneParts}.
 */
class ScenePartsTest {

    /**
     * Times of two keyframes.
     */
    private static final double[] TIMES = {0.0, 1.0};

    /**
     * Times that are not increasing.
     */
    private static final double[] WRONG_TIMES = {1.0, 0.0};

    /**
     * Values of two keyframes of a translation.
     */
    private static final double[] VALUES = {0.0, 1.0, 2.0, 3.0, 4.0, 5.0};

    /**
     * Index of the targets used in tests.
     */
    private static final int INDEX = 2;

    /**
     * Number of values of a quaternion.
     */
    private static final int ROTATION_LENGTH = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_LENGTH = 16;

    /**
     * Number of arrays of a linear channel.
     */
    private static final int LINEAR_ARRAYS = 2;

    /**
     * Number of arrays of a channel with tangents.
     */
    private static final int TANGENT_ARRAYS = 4;

    /**
     * Number of arrays of a channel with control points.
     */
    private static final int BEZIER_ARRAYS = 6;

    /**
     * Target of a translation used in tests.
     */
    private static final AnimationTarget TARGET = AnimationTarget.of(AnimationChannel.Property.TRANSLATION, INDEX);

    /**
     * Every interpolation has the number of arrays of its tangents or control points.
     *
     * @param interpolation interpolation.
     * @param expected      expected number of arrays.
     * @throws GeometryDataException if the interpolation is rejected.
     */
    @ParameterizedTest
    @CsvSource({"STEP, 2", "LINEAR, 2", "CUBICSPLINE, 4", "HERMITE, 4", "BEZIER, 6"})
    void arrayCount_whenInterpolationIsGiven_returnsNumberOfArrays(
            final AnimationChannel.Interpolation interpolation, final int expected) throws GeometryDataException {
        assertEquals(expected, SceneParts.arrayCount(interpolation));
    }

    /**
     * A missing interpolation is rejected.
     */
    @Test
    void arrayCount_whenInterpolationIsNull_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> SceneParts.arrayCount(null));
    }

    /**
     * Every channel of the sample scene is built again from its target and arrays.
     *
     * @throws GeometryDataException if a channel is rejected.
     */
    @Test
    void channel_whenArraysComeFromSampleChannels_returnsEqualChannels() throws GeometryDataException {
        final var interpolations = new ArrayList<AnimationChannel.Interpolation>();
        for (final var animation : SceneSamples.scene().getAnimations()) {
            for (final var channel : animation.getChannels()) {
                final var target = channel.getTarget();
                final var copy = SceneParts.target(target.getProperty(), target.getIndex(), target.getOperation(),
                        target.getFirstComponent(), target.getComponentCount());
                final var arrays = SceneParts.channelArrays(channel);

                final var result = SceneParts.channel(copy, channel.getInterpolation(), arrays);

                assertEquals(target, result.getTarget());
                assertEquals(channel.getInterpolation(), result.getInterpolation());
                assertEquals(channel.getComponentCount(), result.getComponentCount());
                assertArrayEquals(channel.getTimes(), result.getTimes());
                assertArrayEquals(channel.getValues(), result.getValues());
                assertArrayEquals(channel.getInTangents(), result.getInTangents());
                assertArrayEquals(channel.getOutTangents(), result.getOutTangents());
                assertArrayEquals(channel.getStartControlTimes(), result.getStartControlTimes());
                assertArrayEquals(channel.getStartControlValues(), result.getStartControlValues());
                assertArrayEquals(channel.getEndControlTimes(), result.getEndControlTimes());
                assertArrayEquals(channel.getEndControlValues(), result.getEndControlValues());
                interpolations.add(channel.getInterpolation());
            }
        }
        for (final var interpolation : AnimationChannel.Interpolation.values()) {
            assertTrue(interpolations.contains(interpolation));
        }
    }

    /**
     * A linear channel only has times and values.
     */
    @Test
    void channelArrays_whenChannelIsLinear_returnsTimesAndValues() {
        final var channel = AnimationChannel.linear(TARGET, TIMES, VALUES);

        final var result = SceneParts.channelArrays(channel);

        assertEquals(LINEAR_ARRAYS, result.length);
        assertArrayEquals(TIMES, result[0]);
        assertArrayEquals(VALUES, result[1]);
        assertNull(channel.getInTangents());
    }

    /**
     * A channel with tangents has the in ones before the out ones.
     */
    @Test
    void channelArrays_whenChannelHasTangents_returnsInThenOutTangents() {
        final var channel = AnimationChannel.cubicSpline(TARGET, TIMES, VALUES, VALUES,
                new double[VALUES.length]);

        final var result = SceneParts.channelArrays(channel);

        assertEquals(TANGENT_ARRAYS, result.length);
        assertArrayEquals(VALUES, result[2]);
        assertArrayEquals(new double[VALUES.length], result[3]);
    }

    /**
     * A channel with control points has the start ones before the end ones, each with its times first.
     */
    @Test
    void channelArrays_whenChannelIsBezier_returnsStartThenEndControlPoints() {
        final var startTimes = new double[]{0.25};
        final var startValues = new double[]{1.0, 2.0, 3.0};
        final var endTimes = new double[]{0.75};
        final var endValues = new double[]{4.0, 5.0, 6.0};
        final var channel = AnimationChannel.bezier(TARGET, TIMES, VALUES, startTimes, startValues, endTimes,
                endValues);

        final var result = SceneParts.channelArrays(channel);

        assertEquals(BEZIER_ARRAYS, result.length);
        assertArrayEquals(startTimes, result[2]);
        assertArrayEquals(startValues, result[3]);
        assertArrayEquals(endTimes, result[4]);
        assertArrayEquals(endValues, result[5]);
    }

    /**
     * A number of arrays that is not that of the interpolation is rejected.
     */
    @Test
    void channel_whenNumberOfArraysIsWrong_throwsGeometryDataException() {
        final var arrays = new double[][]{TIMES, VALUES};

        assertThrows(GeometryDataException.class,
                () -> SceneParts.channel(TARGET, AnimationChannel.Interpolation.HERMITE, arrays));
    }

    /**
     * Missing arrays are rejected.
     */
    @Test
    void channel_whenArraysAreNull_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> SceneParts.channel(TARGET, AnimationChannel.Interpolation.LINEAR, null));
    }

    /**
     * Arrays that the scene model rejects give an exception with that of the model as its cause.
     *
     * @param interpolation interpolation of the channel.
     */
    @ParameterizedTest
    @EnumSource(AnimationChannel.Interpolation.class)
    void channel_whenTimesAreNotIncreasing_throwsGeometryDataExceptionWithCause(
            final AnimationChannel.Interpolation interpolation) {
        final var arrays = new double[][]{WRONG_TIMES, VALUES, VALUES, VALUES, VALUES, VALUES};
        final var count = switch (interpolation) {
            case STEP, LINEAR -> LINEAR_ARRAYS;
            case CUBICSPLINE, HERMITE -> TANGENT_ARRAYS;
            case BEZIER -> BEZIER_ARRAYS;
        };
        final var used = Arrays.copyOf(arrays, count);

        final var e = assertThrows(GeometryDataException.class,
                () -> SceneParts.channel(TARGET, interpolation, used));

        assertInstanceOf(IllegalArgumentException.class, e.getCause());
    }

    /**
     * A missing target is rejected.
     */
    @Test
    void channel_whenTargetIsNull_throwsGeometryDataException() {
        final var arrays = new double[][]{TIMES, VALUES};

        assertThrows(GeometryDataException.class,
                () -> SceneParts.channel(null, AnimationChannel.Interpolation.LINEAR, arrays));
    }

    /**
     * The target of every property is built again from its five values.
     *
     * @param property property.
     * @throws GeometryDataException if the target is rejected.
     */
    @ParameterizedTest
    @EnumSource(AnimationChannel.Property.class)
    void target_whenValuesComeFromTarget_returnsEqualTarget(final AnimationChannel.Property property)
            throws GeometryDataException {
        final var expected = property == AnimationChannel.Property.OPERATION
                ? AnimationTarget.ofOperation(INDEX, 1, 1, 2) : AnimationTarget.of(property, INDEX);

        final var result = SceneParts.target(expected.getProperty(), expected.getIndex(), expected.getOperation(),
                expected.getFirstComponent(), expected.getComponentCount());

        assertEquals(expected, result);
    }

    /**
     * Targets of parts of colours and of morph weights are built again.
     *
     * @throws GeometryDataException if a target is rejected.
     */
    @Test
    void target_whenTargetIsPartial_returnsEqualTarget() throws GeometryDataException {
        final var color = AnimationTarget.ofColor(AnimationChannel.Property.BASE_COLOR, INDEX, 1, 2);
        final var weights = AnimationTarget.ofMorphWeights(INDEX, 1, 2);

        assertEquals(color, SceneParts.target(color.getProperty(), INDEX, AnimationTarget.NO_OPERATION, 1, 2));
        assertEquals(weights, SceneParts.target(weights.getProperty(), INDEX, AnimationTarget.NO_OPERATION, 1, 2));
    }

    /**
     * A missing property is rejected.
     */
    @Test
    void target_whenPropertyIsNull_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class,
                () -> SceneParts.target(null, INDEX, AnimationTarget.NO_OPERATION, 0, 1));
    }

    /**
     * Values that are not valid for the property are rejected.
     *
     * @param property       property.
     * @param index          index of the target.
     * @param operation      operation.
     * @param firstComponent first component.
     * @param componentCount number of components.
     */
    @ParameterizedTest
    @CsvSource({
        "TRANSLATION, 0, 0, 0, 3",
        "TRANSLATION, 0, -1, 1, 2",
        "TRANSLATION, 0, -1, 0, 2",
        "TRANSLATION, -1, -1, 0, 3",
        "BASE_COLOR, 0, -1, 2, 3",
        "OPERATION, 0, -1, 0, 3",
        "OPERATION, 0, 0, 0, 0",
        "MORPH_WEIGHTS, 0, -1, 1, 0",
        "MORPH_WEIGHTS, 0, -1, -1, 2"
    })
    void target_whenValuesAreWrong_throwsGeometryDataException(
            final AnimationChannel.Property property, final int index, final int operation,
            final int firstComponent, final int componentCount) {
        assertThrows(GeometryDataException.class,
                () -> SceneParts.target(property, index, operation, firstComponent, componentCount));
    }

    /**
     * Every operation of the sample scene is built again from its type, name and values.
     *
     * @throws GeometryDataException if an operation is rejected.
     */
    @Test
    void operation_whenValuesComeFromSampleOperations_returnsEqualOperations() throws GeometryDataException {
        final var transform = SceneSamples.scene().getNode(SceneSamples.OPERATIONS_NODE).getLocalTransform();
        assertEquals(TransformOperation.Type.values().length, transform.getOperations().size());
        final var operations = new ArrayList<TransformOperation>();
        for (final var operation : transform.getOperations()) {
            final var result = SceneParts.operation(operation.getType(), operation.getName(), operation.getValues());

            assertEquals(operation.getType(), result.getType());
            assertEquals(operation.getName(), result.getName());
            assertArrayEquals(operation.getValues(), result.getValues());
            operations.add(result);
        }

        final var expected = new double[MATRIX_LENGTH];
        final var actual = new double[MATRIX_LENGTH];
        transform.getMatrix(expected, 0);
        NodeTransform.ofOperations(operations).getMatrix(actual, 0);
        assertArrayEquals(expected, actual);
    }

    /**
     * A wrong number of values is rejected for every operation.
     *
     * @param type type of operation.
     */
    @ParameterizedTest
    @EnumSource(TransformOperation.Type.class)
    void operation_whenNumberOfValuesIsWrong_throwsGeometryDataException(final TransformOperation.Type type) {
        assertThrows(GeometryDataException.class, () -> SceneParts.operation(type, null, new double[1]));
    }

    /**
     * A missing type or array of values is rejected.
     */
    @Test
    void operation_whenTypeOrValuesAreNull_throwsGeometryDataException() {
        assertThrows(GeometryDataException.class, () -> SceneParts.operation(null, null, VALUES));
        assertThrows(GeometryDataException.class,
                () -> SceneParts.operation(TransformOperation.Type.SCALE, null, null));
    }

    /**
     * Values that the scene model rejects give an exception with that of the model as its cause.
     */
    @Test
    void operation_whenQuaternionIsZero_throwsGeometryDataExceptionWithCause() {
        final var e = assertThrows(GeometryDataException.class, () -> SceneParts.operation(
                TransformOperation.Type.QUATERNION_ROTATION, null, new double[ROTATION_LENGTH]));

        assertInstanceOf(IllegalArgumentException.class, e.getCause());
    }
}
