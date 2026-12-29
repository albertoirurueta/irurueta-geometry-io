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

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import com.irurueta.geometry.io.AnimationChannel.Property;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Tests of {@link AnimationTarget}.
 */
class AnimationTargetTest {

    /**
     * Index of a node, material or camera.
     */
    private static final int INDEX = 3;

    /**
     * Another index.
     */
    private static final int OTHER_INDEX = 5;

    /**
     * Position of an operation.
     */
    private static final int OPERATION = 2;

    /**
     * First animated value.
     */
    private static final int FIRST_COMPONENT = 1;

    /**
     * Number of animated values.
     */
    private static final int COMPONENT_COUNT = 2;

    /**
     * Maximum number of values of an operation.
     */
    private static final int MAX_OPERATION_VALUES = 16;

    /**
     * The target of a whole property has all its values and no operation.
     *
     * @param property property other than an operation.
     */
    @ParameterizedTest
    @EnumSource(value = Property.class, mode = EnumSource.Mode.EXCLUDE, names = "OPERATION")
    void of_whenPropertyIsNotAnOperation_targetsTheWholeProperty(final Property property) {
        final var target = AnimationTarget.of(property, INDEX);

        assertAll(
                () -> assertEquals(property, target.getProperty()),
                () -> assertEquals(INDEX, target.getIndex()),
                () -> assertEquals(AnimationTarget.NO_OPERATION, target.getOperation()),
                () -> assertEquals(0, target.getFirstComponent()),
                () -> assertEquals(property.getComponentCount(), target.getComponentCount()));
    }

    /**
     * The target of an operation keeps its node, operation and range.
     */
    @Test
    void ofOperation_whenRangeFits_keepsIt() {
        final var target = AnimationTarget.ofOperation(INDEX, OPERATION, FIRST_COMPONENT, COMPONENT_COUNT);

        assertAll(
                () -> assertEquals(Property.OPERATION, target.getProperty()),
                () -> assertEquals(INDEX, target.getIndex()),
                () -> assertEquals(OPERATION, target.getOperation()),
                () -> assertEquals(FIRST_COMPONENT, target.getFirstComponent()),
                () -> assertEquals(COMPONENT_COUNT, target.getComponentCount()));
    }

    /**
     * All the values of a matrix can be targeted.
     */
    @Test
    void ofOperation_whenRangeIsAWholeMatrix_keepsIt() {
        final var target = AnimationTarget.ofOperation(INDEX, 0, 0, MAX_OPERATION_VALUES);

        assertEquals(MAX_OPERATION_VALUES, target.getComponentCount());
    }

    /**
     * The target of part of a colour keeps its material and range.
     */
    @Test
    void ofColor_whenRangeFits_keepsIt() {
        final var target = AnimationTarget.ofColor(Property.BASE_COLOR, INDEX, FIRST_COMPONENT, COMPONENT_COUNT);

        assertAll(
                () -> assertEquals(Property.BASE_COLOR, target.getProperty()),
                () -> assertEquals(INDEX, target.getIndex()),
                () -> assertEquals(AnimationTarget.NO_OPERATION, target.getOperation()),
                () -> assertEquals(FIRST_COMPONENT, target.getFirstComponent()),
                () -> assertEquals(COMPONENT_COUNT, target.getComponentCount()));
    }

    /**
     * Wrong arguments of the factories are rejected.
     *
     * @param factory call with a wrong argument.
     */
    @ParameterizedTest
    @MethodSource("invalidArguments")
    void factory_whenArgumentIsInvalid_throwsIllegalArgumentException(final Executable factory) {
        assertThrows(IllegalArgumentException.class, factory);
    }

    /**
     * Changing the index keeps everything else.
     */
    @Test
    void withIndex_whenIndexIsValid_changesOnlyTheIndex() {
        final var target = AnimationTarget.ofOperation(INDEX, OPERATION, FIRST_COMPONENT, COMPONENT_COUNT);

        final var result = target.withIndex(OTHER_INDEX);

        assertEquals(AnimationTarget.ofOperation(OTHER_INDEX, OPERATION, FIRST_COMPONENT, COMPONENT_COUNT), result);
        assertEquals(INDEX, target.getIndex());
    }

    /**
     * A negative index is rejected.
     */
    @Test
    void withIndex_whenIndexIsNegative_throwsIllegalArgumentException() {
        final var target = AnimationTarget.of(Property.SCALE, INDEX);

        assertThrows(IllegalArgumentException.class, () -> target.withIndex(-1));
    }

    /**
     * Targets of the same values are equal and have the same hash code.
     */
    @Test
    void equals_whenValuesAreTheSame_returnsTrue() {
        final var first = AnimationTarget.ofColor(Property.DIFFUSE_COLOR, INDEX, FIRST_COMPONENT, COMPONENT_COUNT);
        final var second = AnimationTarget.ofColor(Property.DIFFUSE_COLOR, INDEX, FIRST_COMPONENT, COMPONENT_COUNT);

        assertAll(
                () -> assertEquals(first, first),
                () -> assertEquals(first, second),
                () -> assertEquals(first.hashCode(), second.hashCode()));
    }

    /**
     * A target that differs in any value, or another object, is not equal.
     */
    @Test
    void equals_whenAnyValueDiffers_returnsFalse() {
        final var target = AnimationTarget.ofOperation(INDEX, OPERATION, FIRST_COMPONENT, COMPONENT_COUNT);

        assertAll(
                () -> assertNotEquals(target, AnimationTarget.of(Property.SCALE, INDEX)),
                () -> assertNotEquals(target,
                        AnimationTarget.ofOperation(OTHER_INDEX, OPERATION, FIRST_COMPONENT, COMPONENT_COUNT)),
                () -> assertNotEquals(target,
                        AnimationTarget.ofOperation(INDEX, 0, FIRST_COMPONENT, COMPONENT_COUNT)),
                () -> assertNotEquals(target,
                        AnimationTarget.ofOperation(INDEX, OPERATION, 0, COMPONENT_COUNT)),
                () -> assertNotEquals(target,
                        AnimationTarget.ofOperation(INDEX, OPERATION, FIRST_COMPONENT, 1)),
                () -> assertNotEquals(target, new Object()),
                () -> assertNotEquals(null, target));
    }

    /**
     * Calls of the factories with a wrong argument.
     *
     * @return the calls.
     */
    private static Stream<Arguments> invalidArguments() {
        final var color = Property.DIFFUSE_COLOR;
        final var count = color.getComponentCount();
        return Stream.<Executable>of(
                () -> AnimationTarget.of(Property.SCALE, -1),
                () -> AnimationTarget.of(null, INDEX),
                () -> AnimationTarget.of(Property.OPERATION, INDEX),
                () -> AnimationTarget.ofOperation(-1, 0, 0, 1),
                () -> AnimationTarget.ofOperation(INDEX, -1, 0, 1),
                () -> AnimationTarget.ofOperation(INDEX, 0, -1, 1),
                () -> AnimationTarget.ofOperation(INDEX, 0, 0, 0),
                () -> AnimationTarget.ofOperation(INDEX, 0, 0, MAX_OPERATION_VALUES + 1),
                () -> AnimationTarget.ofOperation(INDEX, 0, MAX_OPERATION_VALUES, 1),
                () -> AnimationTarget.ofOperation(INDEX, 0, 1, Integer.MAX_VALUE),
                () -> AnimationTarget.ofColor(color, -1, 0, 1),
                () -> AnimationTarget.ofColor(null, INDEX, 0, 1),
                () -> AnimationTarget.ofColor(Property.SCALE, INDEX, 0, 1),
                () -> AnimationTarget.ofColor(color, INDEX, -1, 1),
                () -> AnimationTarget.ofColor(color, INDEX, 0, 0),
                () -> AnimationTarget.ofColor(color, INDEX, 1, count),
                () -> AnimationTarget.ofColor(Property.OPACITY, INDEX, 1, 1)
        ).map(Arguments::of);
    }
}
