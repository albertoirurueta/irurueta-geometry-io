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
 * Tests for {@link PointCloudReader}.
 */
class PointCloudReaderTest {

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
        final var reader = createReader();

        assertEquals(PointCloudReader.DEFAULT_ORIGIN_SUBTRACTED, reader.isOriginSubtracted());
        assertTrue(reader.isOriginSubtracted());
        assertFalse(reader.isOriginFixed());
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, reader.getOrigin(), ABSOLUTE_ERROR);
        assertEquals("intensity", PointCloudReader.ATTRIBUTE_INTENSITY);
        assertEquals(THRESHOLD, PointCloudReader.ORIGIN_THRESHOLD, ABSOLUTE_ERROR);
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
        final var reader = mock(PointCloudReader.class,
                withSettings().useConstructor(file).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(reader.isOriginSubtracted());
        assertFalse(reader.isOriginFixed());
    }

    /**
     * Checks the constructor with a listener.
     */
    @Test
    void constructor_whenListener_hasDefaultOrigin() {
        final var listener = mock(GeometryReaderListener.class);
        final var reader = mock(PointCloudReader.class,
                withSettings().useConstructor(listener).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(reader.isOriginSubtracted());
        assertFalse(reader.isOriginFixed());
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
        final var listener = mock(GeometryReaderListener.class);
        final var reader = mock(PointCloudReader.class,
                withSettings().useConstructor(file, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertTrue(reader.isOriginSubtracted());
        assertFalse(reader.isOriginFixed());
    }

    /**
     * Checks that subtraction can be disabled.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setOriginSubtracted_whenUnlocked_updatesValue() throws LockedException {
        final var reader = createReader();

        reader.setOriginSubtracted(false);

        assertFalse(reader.isOriginSubtracted());
    }

    /**
     * Checks that subtraction cannot be changed while locked.
     */
    @Test
    void setOriginSubtracted_whenLocked_throwsLockedException() {
        final var reader = createReader();
        reader.locked = true;

        assertThrows(LockedException.class, () -> reader.setOriginSubtracted(false));
        assertTrue(reader.isOriginSubtracted());
    }

    /**
     * Checks that an origin can be fixed.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setOrigin_whenUnlocked_fixesOrigin() throws LockedException {
        final var reader = createReader();

        reader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);
        reader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        assertTrue(reader.isOriginFixed());
        assertArrayEquals(new double[]{FIXED_X, FIXED_Y, FIXED_Z}, reader.getOrigin(), ABSOLUTE_ERROR);
        assertEquals(FIXED_X, reader.originX(), ABSOLUTE_ERROR);
        assertEquals(FIXED_Y, reader.originY(), ABSOLUTE_ERROR);
        assertEquals(FIXED_Z, reader.originZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that non finite values are rejected.
     */
    @Test
    void setOrigin_whenNotFinite_throwsIllegalArgumentException() {
        final var reader = createReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setOrigin(Double.NaN, 0.0, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> reader.setOrigin(0.0, Double.POSITIVE_INFINITY, 0.0));
        assertThrows(IllegalArgumentException.class,
                () -> reader.setOrigin(0.0, 0.0, Double.NEGATIVE_INFINITY));
        assertFalse(reader.isOriginFixed());
    }

    /**
     * Checks that the origin cannot be fixed while locked.
     */
    @Test
    void setOrigin_whenLocked_throwsLockedException() {
        final var reader = createReader();
        reader.locked = true;

        assertThrows(LockedException.class, () -> reader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z));
        assertFalse(reader.isOriginFixed());
    }

    /**
     * Checks that clearing the origin goes back to automatic.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void clearOrigin_whenFixed_goesBackToAutomatic() throws LockedException {
        final var reader = createReader();
        reader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);

        reader.clearOrigin();
        reader.resolveOrigin(ABOVE, BELOW, NEGATIVE);

        assertFalse(reader.isOriginFixed());
        assertArrayEquals(new double[]{ABOVE_ORIGIN, 0.0, NEGATIVE_ORIGIN}, reader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that the origin cannot be cleared while locked.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void clearOrigin_whenLocked_throwsLockedException() throws LockedException {
        final var reader = createReader();
        reader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);
        reader.locked = true;

        assertThrows(LockedException.class, reader::clearOrigin);
        assertTrue(reader.isOriginFixed());
    }

    /**
     * Checks that a coordinate below the threshold gives a zero origin.
     */
    @Test
    void resolveOrigin_whenBelowThreshold_originIsZero() {
        final var reader = createReader();

        reader.resolveOrigin(BELOW, -BELOW, 0.0);

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, reader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a coordinate equal to the threshold is shifted.
     */
    @Test
    void resolveOrigin_whenEqualToThreshold_originIsCoordinate() {
        final var reader = createReader();

        reader.resolveOrigin(PointCloudReader.ORIGIN_THRESHOLD, 0.0, -PointCloudReader.ORIGIN_THRESHOLD);

        assertArrayEquals(new double[]{PointCloudReader.ORIGIN_THRESHOLD, 0.0, -PointCloudReader.ORIGIN_THRESHOLD},
                reader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that each axis is resolved independently, rounding down.
     */
    @Test
    void resolveOrigin_whenAboveThresholdByAxis_roundsDownEachAxis() {
        final var reader = createReader();

        reader.resolveOrigin(ABOVE, BELOW, NEGATIVE);

        assertEquals(ABOVE_ORIGIN, reader.originX(), ABSOLUTE_ERROR);
        assertEquals(0.0, reader.originY(), ABSOLUTE_ERROR);
        assertEquals(NEGATIVE_ORIGIN, reader.originZ(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that resolving twice with the same data gives the same origin.
     */
    @Test
    void resolveOrigin_whenRepeated_givesSameOrigin() {
        final var reader = createReader();

        reader.resolveOrigin(ABOVE, ABOVE, ABOVE);
        final var first = reader.getOrigin();
        reader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        assertArrayEquals(first, reader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that no origin is used when subtraction is disabled, even if one is fixed.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void resolveOrigin_whenNotSubtracted_originIsZero() throws LockedException {
        final var reader = createReader();
        reader.setOrigin(FIXED_X, FIXED_Y, FIXED_Z);
        reader.setOriginSubtracted(false);

        reader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, reader.getOrigin(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that modifying the returned array does not change the origin.
     */
    @Test
    void getOrigin_whenArrayModified_originIsNotChanged() {
        final var reader = createReader();
        reader.resolveOrigin(ABOVE, ABOVE, ABOVE);

        final var origin = reader.getOrigin();
        origin[0] = -1.0;

        assertEquals(ABOVE_ORIGIN, reader.getOrigin()[0], ABSOLUTE_ERROR);
        assertEquals(ABOVE_ORIGIN, reader.originX(), ABSOLUTE_ERROR);
    }

    /**
     * Creates a mock that executes the concrete methods of the abstract class.
     *
     * @return mocked reader.
     */
    private static PointCloudReader createReader() {
        return mock(PointCloudReader.class, withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
    }
}
