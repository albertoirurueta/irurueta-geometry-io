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

import com.irurueta.geometry.InhomogeneousPoint2D;
import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.Quaternion;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link SfMImage}.
 */
class SfMImageTest {

    /**
     * Seed of the randomizers.
     */
    private static final long SEED = 2026L;

    /**
     * Identifier of the image.
     */
    private static final long ID = 3L;

    /**
     * Name of the image.
     */
    private static final String NAME = "a.jpg";

    /**
     * Identifier of the camera.
     */
    private static final long CAMERA_ID = 2L;

    /**
     * Number of random projections.
     */
    private static final int PROJECTIONS = 20;

    /**
     * Horizontal focal length.
     */
    private static final double FX = 800.0;

    /**
     * Vertical focal length.
     */
    private static final double FY = 810.0;

    /**
     * Horizontal principal point.
     */
    private static final double CX = 320.5;

    /**
     * Vertical principal point.
     */
    private static final double CY = 240.5;

    /**
     * Tolerance in pixels.
     */
    private static final double TOLERANCE = 1e-6;

    /**
     * Range of the coordinates of the random points.
     */
    private static final double RANGE = 5.0;

    /**
     * Minimum depth of the random points.
     */
    private static final double DEPTH = 10.0;

    /**
     * Second horizontal coordinate of the observations.
     */
    private static final double SECOND_X = 2.0;

    /**
     * Second vertical coordinate of the observations.
     */
    private static final double SECOND_Y = 4.0;

    /**
     * Verifies that the builder keeps its values and that observations are read.
     */
    @Test
    void build_whenValid_keepsValues() {
        final var rotation = new Quaternion();
        final var center = new InhomogeneousPoint3D(1.0, 2.0, 3.0);
        final var x = new double[]{1.0, SECOND_X};
        final var y = new double[]{3.0, SECOND_Y};
        final var ids = new long[]{5L, -1L};

        final var image = builder(rotation, center).observations(x, y, ids).build();

        assertEquals(ID, image.getId());
        assertEquals(NAME, image.getName());
        assertEquals(CAMERA_ID, image.getCameraId());
        assertSame(rotation, image.getRotation());
        assertSame(center, image.getCenter());
        assertEquals(2, image.getObservationCount());
        assertArrayEquals(x, image.getObservationX(), TOLERANCE);
        assertArrayEquals(y, image.getObservationY(), TOLERANCE);
        assertArrayEquals(ids, image.getObservationPointIds());
        final var observation = image.getObservation(1);
        assertEquals(SECOND_X, observation.getInhomX(), TOLERANCE);
        assertEquals(SECOND_Y, observation.getInhomY(), TOLERANCE);
    }

    /**
     * Verifies that a missing name is rejected.
     */
    @Test
    void build_whenNoName_throwsIllegalArgumentException() {
        final var builder = new SfMImage.Builder().pose(new Quaternion(), new InhomogeneousPoint3D());

        assertThrows(IllegalArgumentException.class, builder::build);
    }

    /**
     * Verifies that a missing pose is rejected.
     */
    @Test
    void build_whenNoPose_throwsIllegalArgumentException() {
        final var builder = new SfMImage.Builder().name(NAME);

        assertThrows(IllegalArgumentException.class, builder::build);
    }

    /**
     * Verifies that null observation arrays are rejected.
     */
    @Test
    void build_whenNullObservations_throwsIllegalArgumentException() {
        final var builder = builder(new Quaternion(), new InhomogeneousPoint3D());
        final var empty = new double[0];
        final var noIds = new long[0];

        assertThrows(IllegalArgumentException.class, () -> builder.observations(null, empty, noIds).build());
        assertThrows(IllegalArgumentException.class, () -> builder.observations(empty, null, noIds).build());
        assertThrows(IllegalArgumentException.class, () -> builder.observations(empty, empty, null).build());
    }

    /**
     * Verifies that arrays of different lengths are rejected.
     */
    @Test
    void build_whenLengthsDiffer_throwsIllegalArgumentException() {
        final var builder = builder(new Quaternion(), new InhomogeneousPoint3D());
        final var one = new double[1];
        final var two = new double[2];

        assertThrows(IllegalArgumentException.class, () -> builder.observations(one, two, new long[1]).build());
        assertThrows(IllegalArgumentException.class, () -> builder.observations(one, one, new long[2]).build());
    }

    /**
     * Verifies that an image without observations has none.
     */
    @Test
    void build_whenNoObservations_hasNone() {
        final var image = builder(new Quaternion(), new InhomogeneousPoint3D()).build();

        assertEquals(0, image.getObservationCount());
    }

    /**
     * Verifies that the camera built by the image projects points as COLMAP does: {@code R (X - C)} followed by
     * the intrinsics.
     */
    @Test
    void toPinholeCamera_whenKnownPose_projectsToExpectedPixel() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var intrinsics = new PinholeCameraIntrinsicParameters(FX, FY, CX, CY, 0.0);
        final var camera = new SfMCamera(CAMERA_ID, "PINHOLE", 640, 480, intrinsics, null,
                new double[]{FX, FY, CX, CY});
        for (var i = 0; i < PROJECTIONS; i++) {
            final var q = new double[]{randomizer.nextDouble(-1.0, 1.0), randomizer.nextDouble(-1.0, 1.0),
                    randomizer.nextDouble(-1.0, 1.0), randomizer.nextDouble(-1.0, 1.0)};
            final var norm = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
            final var rotation = new Quaternion(q[0] / norm, q[1] / norm, q[2] / norm, q[3] / norm);
            final var center = new InhomogeneousPoint3D(randomizer.nextDouble(-RANGE, RANGE),
                    randomizer.nextDouble(-RANGE, RANGE), randomizer.nextDouble(-RANGE, RANGE));
            final var image = builder(rotation, center).build();
            final var point = new InhomogeneousPoint3D(randomizer.nextDouble(-RANGE, RANGE),
                    randomizer.nextDouble(-RANGE, RANGE), randomizer.nextDouble(-RANGE, RANGE));

            final var d = new double[]{point.getInhomX() - center.getInhomX(),
                    point.getInhomY() - center.getInhomY(), point.getInhomZ() - center.getInhomZ()};
            final var w = q[0] / norm;
            final var a = q[1] / norm;
            final var b = q[2] / norm;
            final var c = q[3] / norm;
            final var cx = (1 - 2 * (b * b + c * c)) * d[0] + 2 * (a * b - w * c) * d[1] + 2 * (a * c + w * b) * d[2];
            final var cy = 2 * (a * b + w * c) * d[0] + (1 - 2 * (a * a + c * c)) * d[1] + 2 * (b * c - w * a) * d[2];
            final var cz = 2 * (a * c - w * b) * d[0] + 2 * (b * c + w * a) * d[1] + (1 - 2 * (a * a + b * b)) * d[2];

            final var projected = new InhomogeneousPoint2D();
            image.toPinholeCamera(camera).project(point, projected);

            assertEquals(FX * cx / cz + CX, projected.getInhomX(), TOLERANCE * Math.max(1.0, Math.abs(cx / cz)));
            assertEquals(FY * cy / cz + CY, projected.getInhomY(), TOLERANCE * Math.max(1.0, Math.abs(cy / cz)));
        }
    }

    /**
     * Verifies that a camera that is not representable is rejected.
     */
    @Test
    void toPinholeCamera_whenCameraNotRepresentable_throwsIllegalArgumentException() {
        final var image = builder(new Quaternion(), new InhomogeneousPoint3D()).build();
        final var camera = new SfMCamera(CAMERA_ID, "X", 0, 0, null, null, new double[0]);

        assertThrows(IllegalArgumentException.class, () -> image.toPinholeCamera(camera));
        assertThrows(IllegalArgumentException.class, () -> image.toPinholeCamera(null));
    }

    /**
     * Creates a builder with the identifiers and a pose.
     *
     * @param rotation rotation.
     * @param center   center.
     * @return builder.
     */
    private static SfMImage.Builder builder(final Quaternion rotation, final InhomogeneousPoint3D center) {
        return new SfMImage.Builder().id(ID).name(NAME).cameraId(CAMERA_ID).pose(rotation, center);
    }
}
