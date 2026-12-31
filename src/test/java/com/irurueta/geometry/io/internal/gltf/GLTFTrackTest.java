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

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFTrack}.
 */
class GLTFTrackTest {

    /**
     * Half.
     */
    private static final double HALF = 0.5;

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Times of two keyframes.
     */
    private static final float[] TIMES = {0.0f, 1.0f};

    /**
     * Values of two keyframes of one value.
     */
    private static final float[] VALUES = {2.0f, 3.0f};

    /**
     * The given keyframes are returned as copies.
     */
    @Test
    void constructor_whenCubicSpline_keepsCopiesOfTheKeyframes() {
        final var times = TIMES.clone();
        final var values = VALUES.clone();
        final var in = new float[]{4.0f, 5.0f};
        final var out = new float[]{6.0f, 7.0f};

        final var track = new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, times, values, in, out);
        times[0] = VALUES[0];
        values[0] = 0.0f;
        track.getValues()[1] = 0.0f;

        assertEquals(GLTFTrack.Interpolation.CUBICSPLINE, track.getInterpolation());
        assertEquals(1, track.getComponentCount());
        assertFalse(track.isRotation());
        assertEquals(TIMES.length, track.getKeyframeCount());
        assertArrayEquals(TIMES, track.getTimes());
        assertArrayEquals(VALUES, track.getValues());
        assertArrayEquals(in, track.getInTangents());
        assertArrayEquals(out, track.getOutTangents());
    }

    /**
     * A linear track has no tangents.
     */
    @Test
    void constructor_whenLinear_hasNoTangents() {
        final var track = new GLTFTrack(GLTFTrack.Interpolation.LINEAR, 1, false, TIMES, VALUES, null, null);

        assertNull(track.getInTangents());
        assertNull(track.getOutTangents());
    }

    /**
     * Negative times are rejected.
     */
    @Test
    void constructor_whenTimeIsNegative_throwsIllegalArgumentException() {
        final var times = new float[]{-1.0f, 1.0f};

        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.STEP, 1, false, times, VALUES, null, null));
    }

    /**
     * Repeated times are rejected.
     */
    @Test
    void constructor_whenTimesAreRepeated_throwsIllegalArgumentException() {
        final var times = new float[]{1.0f, 1.0f};

        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.STEP, 1, false, times, VALUES, null, null));
    }

    /**
     * A track without keyframes, with a wrong number of values or with values that are not finite is rejected.
     */
    @Test
    void constructor_whenValuesAreWrong_throwsIllegalArgumentException() {
        final var infinite = new float[]{Float.POSITIVE_INFINITY, 0.0f};

        assertThrows(IllegalArgumentException.class, () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, 1, false,
                new float[0], new float[0], null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, VECTOR, false, TIMES, VALUES, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, 1, false, TIMES, infinite, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, 0, false, TIMES, VALUES, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(null, 1, false, TIMES, VALUES, null, null));
    }

    /**
     * Cubic splines need tangents and two keyframes, and the others cannot have tangents.
     */
    @Test
    void constructor_whenTangentsDoNotMatchTheInterpolation_throwsIllegalArgumentException() {
        final var time = new float[]{0.0f};
        final var value = new float[]{1.0f};

        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, TIMES, VALUES, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, time, value, value, value));
        assertThrows(IllegalArgumentException.class,
                () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, 1, false, TIMES, VALUES, VALUES, null));
    }

    /**
     * A zero quaternion, or a rotation without 4 values, is rejected.
     */
    @Test
    void constructor_whenRotationIsNotValid_throwsIllegalArgumentException() {
        final var time = new float[]{0.0f};

        assertThrows(IllegalArgumentException.class, () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, QUATERNION,
                true, time, new float[QUATERNION], null, null));
        assertThrows(IllegalArgumentException.class, () -> new GLTFTrack(GLTFTrack.Interpolation.LINEAR, VECTOR,
                true, time, new float[VECTOR], null, null));
    }

    /**
     * Quaternions are reordered and their signs and those of their tangents are aligned.
     */
    @Test
    void of_whenRotationSignsDiffer_reordersAndAlignsQuaternionsAndTangents() {
        final var values = new double[]{1.0, 0.0, 0.0, 0.0, -0.8, -0.6, 0.0, 0.0};
        final var in = new double[]{0.0, 0.0, 0.0, 0.0, 1.0, 2.0, 3.0, 4.0};
        final var out = new double[]{5.0, 6.0, 7.0, 8.0, 0.0, 0.0, 0.0, 0.0};

        final var track = GLTFTrack.of(GLTFTrack.Interpolation.CUBICSPLINE, QUATERNION, true,
                new double[]{0.0, 1.0}, values, in, out);

        assertTrue(track.isRotation());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.6f, -0.0f, -0.0f, 0.8f}, track.getValues());
        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f, 0.0f, -2.0f, -3.0f, -4.0f, -1.0f}, track.getInTangents());
        assertArrayEquals(new float[]{6.0f, 7.0f, 8.0f, 5.0f, -0.0f, -0.0f, -0.0f, -0.0f}, track.getOutTangents());
    }

    /**
     * Keyframes whose times are the same as float are joined, keeping the last one.
     */
    @Test
    void of_whenTimesAreTheSameAsFloat_keepsTheLastKeyframe() {
        final var times = new double[]{0.0, 1.0, Math.nextUp(1.0), 2.0};
        final var values = new double[]{1.0, 2.0, 3.0, 4.0};

        final var track = GLTFTrack.of(GLTFTrack.Interpolation.STEP, 1, false, times, values, null, null);

        assertArrayEquals(new float[]{0.0f, 1.0f, 2.0f}, track.getTimes());
        assertArrayEquals(new float[]{1.0f, 3.0f, 4.0f}, track.getValues());
    }

    /**
     * A value that does not fit in a float is rejected.
     */
    @Test
    void of_whenValueDoesNotFitInFloat_throwsIllegalArgumentException() {
        final var time = new double[]{0.0};
        final var value = new double[]{Double.MAX_VALUE};

        assertThrows(IllegalArgumentException.class,
                () -> GLTFTrack.of(GLTFTrack.Interpolation.LINEAR, 1, false, time, value, null, null));
    }

    /**
     * Linear keyframes are within limits only if all their values are.
     */
    @Test
    void isWithin_whenValueIsOutOfTheLimits_returnsFalse() {
        final var track = new GLTFTrack(GLTFTrack.Interpolation.LINEAR, 1, false, new float[]{0.0f, 1.0f},
                new float[]{0.0f, 1.0f}, null, null);

        assertTrue(track.isWithin(0.0, 1.0));
        assertFalse(track.isWithin(HALF, 1.0));
        assertFalse(track.isWithin(0.0, HALF));
    }

    /**
     * A cubic spline whose curve can leave the limits is not within them.
     */
    @Test
    void isWithin_whenControlPointIsOutOfTheLimits_returnsFalse() {
        final var times = new float[]{0.0f, 3.0f};
        final var values = new float[]{0.5f, 0.5f};
        final var flat = new float[2];

        assertTrue(new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, times, values, flat, flat)
                .isWithin(0.0, 1.0));
        assertFalse(new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, times, values, flat,
                new float[]{1.0f, 0.0f}).isWithin(0.0, 1.0));
        assertFalse(new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, times, values, flat,
                new float[]{-1.0f, 0.0f}).isWithin(0.0, 1.0));
        assertFalse(new GLTFTrack(GLTFTrack.Interpolation.CUBICSPLINE, 1, false, times, values,
                new float[]{0.0f, -1.0f}, flat).isWithin(0.0, 1.0));
    }
}
