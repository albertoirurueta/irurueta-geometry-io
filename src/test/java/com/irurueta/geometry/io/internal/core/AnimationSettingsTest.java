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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.irurueta.geometry.io.AnimatableReader;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GLTFReader;
import com.irurueta.geometry.io.LockedException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * Tests of {@link AnimationSettings}.
 */
class AnimationSettingsTest {

    /**
     * Default number of influences of each vertex.
     */
    private static final int DEFAULT_INFLUENCES = 4;

    /**
     * Number of influences set by the tests.
     */
    private static final int INFLUENCES = 8;

    /**
     * Smallest limit of joints that holds a triangle with the default influences.
     */
    private static final int SMALLEST_JOINT_LIMIT = 12;

    /**
     * Largest limit of joints that does not hold a triangle with the default influences.
     */
    private static final int TOO_SMALL_JOINT_LIMIT = 11;

    /**
     * Smallest number of influences that does not fit in {@link #SMALLEST_JOINT_LIMIT}.
     */
    private static final int TOO_MANY_INFLUENCES = 5;

    /**
     * Invalid number of influences.
     */
    private static final int NO_INFLUENCES = 0;

    /**
     * A new instance has the defaults of {@link AnimatableReader}.
     */
    @Test
    void constructor_whenCreated_hasDefaults() {
        final var settings = new AnimationSettings();

        assertFalse(settings.isEnabled());
        assertEquals(DEFAULT_INFLUENCES, settings.getInfluencesPerVertex());
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, settings.getMaxJointsInChunk());
    }

    /**
     * Animated reading can be enabled and disabled.
     */
    @Test
    void setEnabled_whenChanged_returnsNewValue() {
        final var settings = new AnimationSettings();

        settings.setEnabled(true);
        assertTrue(settings.isEnabled());

        settings.setEnabled(false);
        assertFalse(settings.isEnabled());
    }

    /**
     * The smallest number of influences and a larger one are accepted without a limit of joints.
     */
    @Test
    void setInfluencesPerVertex_whenUnlimitedJoints_setsValue() {
        final var settings = new AnimationSettings();

        settings.setInfluencesPerVertex(DataChunk.MIN_INFLUENCES_PER_VERTEX);
        assertEquals(DataChunk.MIN_INFLUENCES_PER_VERTEX, settings.getInfluencesPerVertex());

        settings.setInfluencesPerVertex(INFLUENCES);
        assertEquals(INFLUENCES, settings.getInfluencesPerVertex());
    }

    /**
     * No influences are rejected with the message of {@link GLTFReader}, keeping the previous value.
     */
    @Test
    void setInfluencesPerVertex_whenLessThanOne_throwsSameErrorAsGltfReader() {
        final var settings = new AnimationSettings();
        final var reader = new GLTFReader();

        assertSameError(() -> reader.setInfluencesPerVertex(NO_INFLUENCES),
                () -> settings.setInfluencesPerVertex(NO_INFLUENCES));
        assertEquals(DEFAULT_INFLUENCES, settings.getInfluencesPerVertex());
    }

    /**
     * Influences whose triangle does not fit in the limit of joints are rejected with the message of
     * {@link GLTFReader}, keeping the previous value.
     *
     * @throws LockedException never.
     */
    @Test
    void setInfluencesPerVertex_whenTriangleDoesNotFit_throwsSameErrorAsGltfReader() throws LockedException {
        final var settings = new AnimationSettings();
        settings.setMaxJointsInChunk(SMALLEST_JOINT_LIMIT);
        final var reader = new GLTFReader();
        reader.setMaxJointsInChunk(SMALLEST_JOINT_LIMIT);

        assertSameError(() -> reader.setInfluencesPerVertex(TOO_MANY_INFLUENCES),
                () -> settings.setInfluencesPerVertex(TOO_MANY_INFLUENCES));
        assertEquals(DEFAULT_INFLUENCES, settings.getInfluencesPerVertex());
    }

    /**
     * A limit that holds a triangle is accepted and can be removed.
     */
    @Test
    void setMaxJointsInChunk_whenTriangleFits_setsValue() {
        final var settings = new AnimationSettings();

        settings.setMaxJointsInChunk(SMALLEST_JOINT_LIMIT);
        assertEquals(SMALLEST_JOINT_LIMIT, settings.getMaxJointsInChunk());

        settings.setMaxJointsInChunk(AnimatableReader.UNLIMITED_JOINTS);
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, settings.getMaxJointsInChunk());
    }

    /**
     * A limit that does not hold a triangle is rejected with the message of {@link GLTFReader}, keeping the previous
     * value.
     */
    @Test
    void setMaxJointsInChunk_whenTriangleDoesNotFit_throwsSameErrorAsGltfReader() {
        final var settings = new AnimationSettings();
        final var reader = new GLTFReader();

        assertSameError(() -> reader.setMaxJointsInChunk(TOO_SMALL_JOINT_LIMIT),
                () -> settings.setMaxJointsInChunk(TOO_SMALL_JOINT_LIMIT));
        assertEquals(AnimatableReader.UNLIMITED_JOINTS, settings.getMaxJointsInChunk());
    }

    /**
     * Unlimited joints are accepted even if 3 times the number of influences overflows an int.
     */
    @Test
    void setInfluencesPerVertex_whenLargestValueAndUnlimitedJoints_setsValue() {
        final var settings = new AnimationSettings();

        settings.setInfluencesPerVertex(Integer.MAX_VALUE);

        assertEquals(Integer.MAX_VALUE, settings.getInfluencesPerVertex());
    }

    /**
     * Asserts that two calls throw an {@link IllegalArgumentException} with the same message.
     *
     * @param expected call that gives the expected message.
     * @param actual   call under test.
     */
    private static void assertSameError(final Executable expected, final Executable actual) {
        final var expectedError = assertThrows(IllegalArgumentException.class, expected);
        final var actualError = assertThrows(IllegalArgumentException.class, actual);

        assertEquals(expectedError.getMessage(), actualError.getMessage());
    }
}
