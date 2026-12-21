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
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link PointCloudLoader}.
 */
class PointCloudLoaderTest {

    /**
     * Expected threshold above which the origin is subtracted.
     */
    private static final double THRESHOLD = 10000.0;

    /**
     * Tolerance of double comparisons.
     */
    private static final double ABSOLUTE_ERROR = 0.0;

    /**
     * Coordinate below the threshold.
     */
    private static final double BELOW = 9999.99;

    /**
     * Coordinate above the threshold.
     */
    private static final double ABOVE = 4500000.75;

    /**
     * Expected origin for {@link #ABOVE}.
     */
    private static final double ABOVE_ORIGIN = 4500000.0;

    /**
     * Negative coordinate with a large magnitude.
     */
    private static final double NEGATIVE = -20000.25;

    /**
     * Expected origin for {@link #NEGATIVE}.
     */
    private static final double NEGATIVE_ORIGIN = -20001.0;

    /**
     * Value used for the fixed origin.
     */
    private static final double FIXED_X = 1.5;

    /**
     * Value used for the fixed origin.
     */
    private static final double FIXED_Y = -2.5;

    /**
     * Value used for the fixed origin.
     */
    private static final double FIXED_Z = 3.5;

    /**
     * Checks the default values.
     */
    @Test
    void constructor_whenDefault_hasDefaultValues() {
        final var loader = createLoader();

        assertEquals(PointCloudLoader.DEFAULT_ORIGIN_SUBTRACTED, loader.isOriginSubtracted());
        assertTrue(loader.isOriginSubtracted());
        assertFalse(loader.isOriginFixed());
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, loader.getOrigin(), ABSOLUTE_ERROR);
        assertEquals("intensity", PointCloudLoader.ATTRIBUTE_INTENSITY);
        assertEquals(THRESHOLD, PointCloudLoader.ORIGIN_THRESHOLD, ABSOLUTE_ERROR);
    }

    /**
     * Checks the constructor with a file.
     *
     * @param dir temporary directory.
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenFile_hasDefaultOrigin(@TempDir final Path dir) throws Exception {
        final var file = Files.createFile(dir.resolve("cloud.xyz")).toFile();
        final var loader = mock(PointCloudLoader.class,
                withSettings().useConstructor(file).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(loader.isOriginSubtracted());
        assertFalse(loader.isOriginFixed());
    }

    /**
     * Checks the constructor with a listener.
     */
    @Test
    void constructor_whenListener_hasDefaultOrigin() {
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = mock(PointCloudLoader.class,
                withSettings().useConstructor(listener).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(loader.isOriginSubtracted());
        assertFalse(loader.isOriginFixed());
    }

    /**
     * Checks the constructor with a file and a listener.
     *
     * @param dir temporary directory.
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenFileAndListener_hasDefaultOrigin(@TempDir final Path dir) throws Exception {
        final var file = Files.createFile(dir.resolve("cloud.xyz")).toFile();
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = mock(PointCloudLoader.class,
                withSettings().useConstructor(file, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(loader.isOriginSubtracted());
        assertFalse(loader.isOriginFixed());
    }

    /**
     * Checks that subtraction can be disabled.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void setOriginSubtracted_whenUnlocked_updatesValue() throws LockedException {
        final var loader = createLoader();

        loader.setOriginSubtracted(false);

        assertFalse(loader.isOriginSubtracted());
    }

    /**
     * Checks that subtraction cannot be changed while locked.
     */
    @Test
    void setOriginSubtracted_whenLocked_throwsLockedException() {
        final var loader = createLoader();
        loader.locked = true;

        assertThrows(LockedException.class, () -> loader.setOriginSubtracted(false));
        assertTrue(loader.isOriginSubtracted());
    }

    /**
     * Checks that an origin can be fixed.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void setOrigin_whenUnlocked_fixesOrigin() throws LockedException {
        final var loader = createLoader();

        loader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);
        loader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        assertTrue(loader.isOriginFixed());
        assertArrayEquals(new double[]{FIXED_X, FIXED_Y, FIXED_Z}, loader.getOrigin(), ABSOLUTE_ERROR);
        assertEquals(FIXED_X, loader.originX(), ABSOLUTE_ERROR);
        assertEquals(FIXED_Y, loader.originY(), ABSOLUTE_ERROR);
        assertEquals(FIXED_Z, loader.originZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that non finite values are rejected.
     */
    @Test
    void setOrigin_whenNotFinite_throwsIllegalArgumentException() {
        final var loader = createLoader();

        assertThrows(IllegalArgumentException.class, () -> loader.setOrigin(Double.NaN, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> loader.setOrigin(0.0, Double.POSITIVE_INFINITY, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> loader.setOrigin(0.0, 0.0, Double.NEGATIVE_INFINITY));
        assertFalse(loader.isOriginFixed());
    }

    /**
     * Checks that the origin cannot be fixed while locked.
     */
    @Test
    void setOrigin_whenLocked_throwsLockedException() {
        final var loader = createLoader();
        loader.locked = true;

        assertThrows(LockedException.class, () -> loader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z));
        assertFalse(loader.isOriginFixed());
    }

    /**
     * Checks that clearing the origin goes back to automatic.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void clearOrigin_whenFixed_goesBackToAutomatic() throws LockedException {
        final var loader = createLoader();
        loader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);

        loader.clearOrigin();
        loader.resolveOrigin(ABOVE, BELOW, NEGATIVE);

        assertFalse(loader.isOriginFixed());
        assertArrayEquals(new double[]{ABOVE_ORIGIN, 0.0, NEGATIVE_ORIGIN}, loader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that the origin cannot be cleared while locked.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void clearOrigin_whenLocked_throwsLockedException() throws LockedException {
        final var loader = createLoader();
        loader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);
        loader.locked = true;

        assertThrows(LockedException.class, loader::clearOrigin);
        assertTrue(loader.isOriginFixed());
    }

    /**
     * Checks that a coordinate below the threshold gives a zero origin.
     */
    @Test
    void resolveOrigin_whenBelowThreshold_originIsZero() {
        final var loader = createLoader();

        loader.resolveOrigin(BELOW, -BELOW, 0.0);

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, loader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a coordinate equal to the threshold is shifted.
     */
    @Test
    void resolveOrigin_whenEqualToThreshold_originIsCoordinate() {
        final var loader = createLoader();

        loader.resolveOrigin(PointCloudLoader.ORIGIN_THRESHOLD, 0.0, -PointCloudLoader.ORIGIN_THRESHOLD);

        assertArrayEquals(new double[]{PointCloudLoader.ORIGIN_THRESHOLD, 0.0, -PointCloudLoader.ORIGIN_THRESHOLD},
                loader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that each axis is resolved independently, rounding down.
     */
    @Test
    void resolveOrigin_whenAboveThresholdByAxis_roundsDownEachAxis() {
        final var loader = createLoader();

        loader.resolveOrigin(ABOVE, BELOW, NEGATIVE);

        assertEquals(ABOVE_ORIGIN, loader.originX(), ABSOLUTE_ERROR);
        assertEquals(0.0, loader.originY(), ABSOLUTE_ERROR);
        assertEquals(NEGATIVE_ORIGIN, loader.originZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that resolving twice with the same data gives the same origin.
     */
    @Test
    void resolveOrigin_whenRepeated_givesSameOrigin() {
        final var loader = createLoader();

        loader.resolveOrigin(ABOVE, ABOVE, ABOVE);
        final var first = loader.getOrigin();
        loader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        assertArrayEquals(first, loader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that no origin is used when subtraction is disabled, even if one is fixed.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void resolveOrigin_whenNotSubtracted_originIsZero() throws LockedException {
        final var loader = createLoader();
        loader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);
        loader.setOriginSubtracted(false);

        loader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, loader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that modifying the returned array does not change the origin.
     */
    @Test
    void getOrigin_whenArrayModified_originIsNotChanged() {
        final var loader = createLoader();
        loader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        final var origin = loader.getOrigin();
        origin[0] = -1.0;

        assertEquals(ABOVE_ORIGIN, loader.getOrigin()[0], ABSOLUTE_ERROR);
        assertEquals(ABOVE_ORIGIN, loader.originX(), ABSOLUTE_ERROR);
    }

    /**
     * Creates a mock that executes the concrete methods of the abstract class.
     *
     * @return mocked loader.
     */
    private static PointCloudLoader createLoader() {
        return mock(PointCloudLoader.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
    }
}
