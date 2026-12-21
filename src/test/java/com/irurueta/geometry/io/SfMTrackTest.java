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

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link SfMTrack}.
 */
class SfMTrackTest {

    /**
     * Identifier of the point.
     */
    private static final long POINT_ID = 42L;

    /**
     * Coordinates of the point.
     */
    private static final double X = 1.5;

    /**
     * Coordinates of the point.
     */
    private static final double Y = -2.5;

    /**
     * Coordinates of the point.
     */
    private static final double Z = 3.5;

    /**
     * Red component.
     */
    private static final int RED = 10;

    /**
     * Green component.
     */
    private static final int GREEN = 20;

    /**
     * Blue component.
     */
    private static final int BLUE = 30;

    /**
     * Error of the point.
     */
    private static final double ERROR = 0.25;

    /**
     * Identifiers of the images.
     */
    private static final long[] IMAGES = {1L, 5L};

    /**
     * Indices of the keypoints.
     */
    private static final int[] INDICES = {3, 9};

    /**
     * Horizontal coordinates of the observations.
     */
    private static final double[] OBS_X = {10.0, 20.0};

    /**
     * Vertical coordinates of the observations.
     */
    private static final double[] OBS_Y = {30.0, 40.0};

    /**
     * Tolerance of comparisons.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Verifies that the constructor keeps its values.
     */
    @Test
    void build_whenAllValues_keepsValues() {
        final var track = full().build();

        assertEquals(POINT_ID, track.getPointId());
        assertTrue(track.hasCoordinates());
        assertEquals(X, track.getX(), TOLERANCE);
        assertEquals(Y, track.getY(), TOLERANCE);
        assertEquals(Z, track.getZ(), TOLERANCE);
        assertEquals(RED, track.getRed());
        assertEquals(GREEN, track.getGreen());
        assertEquals(BLUE, track.getBlue());
        assertEquals(ERROR, track.getError(), TOLERANCE);
        assertEquals(2, track.getLength());
        assertArrayEquals(IMAGES, track.getImageIds());
        assertArrayEquals(INDICES, track.getPoint2DIndices());
        assertArrayEquals(OBS_X, track.getObservationX(), TOLERANCE);
        assertArrayEquals(OBS_Y, track.getObservationY(), TOLERANCE);
    }

    /**
     * Verifies that missing optional arrays are filled with -1 and NaN.
     */
    @Test
    void build_whenNoOptionalArrays_fillsUnknownValues() {
        final var track = new SfMTrack.Builder().pointId(POINT_ID).observations(IMAGES, null, null, null).build();

        assertFalse(track.hasCoordinates());
        assertEquals(0, track.getRed());
        assertTrue(Double.isNaN(track.getError()));
        assertArrayEquals(new int[]{-1, -1}, track.getPoint2DIndices());
        assertTrue(Double.isNaN(track.getObservationX()[1]));
        assertTrue(Double.isNaN(track.getObservationY()[0]));
    }

    /**
     * Verifies that null image ids are rejected.
     */
    @Test
    void build_whenNullImageIds_throwsIllegalArgumentException() {
        final var builder = new SfMTrack.Builder().observations(null, null, null, null);

        assertThrows(IllegalArgumentException.class, builder::build);
    }

    /**
     * Verifies that arrays of another length are rejected.
     */
    @Test
    void build_whenArrayLengthDiffers_throwsIllegalArgumentException() {
        final var shortArray = new double[1];
        final var shortIndices = new int[1];

        final var builder = full();

        assertThrows(IllegalArgumentException.class,
                () -> builder.observations(IMAGES, shortIndices, OBS_X, OBS_Y).build());
        assertThrows(IllegalArgumentException.class,
                () -> builder.observations(IMAGES, INDICES, shortArray, OBS_Y).build());
        assertThrows(IllegalArgumentException.class,
                () -> builder.observations(IMAGES, INDICES, OBS_X, shortArray).build());
    }

    /**
     * Creates a builder with every value.
     *
     * @return builder.
     */
    private static SfMTrack.Builder full() {
        return new SfMTrack.Builder().pointId(POINT_ID).coordinates(X, Y, Z).color(RED, GREEN, BLUE).error(ERROR)
                .observations(IMAGES, INDICES, OBS_X, OBS_Y);
    }
}
