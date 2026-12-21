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

import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.distortion.RadialDistortion;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link SfMCamera}.
 */
class SfMCameraTest {

    /**
     * Identifier of the camera.
     */
    private static final long ID = 7L;

    /**
     * Name of the model.
     */
    private static final String MODEL = "PINHOLE";

    /**
     * Width in pixels.
     */
    private static final int WIDTH = 640;

    /**
     * Height in pixels.
     */
    private static final int HEIGHT = 480;

    /**
     * Focal length in pixels.
     */
    private static final double FOCAL = 500.0;

    /**
     * Raw parameters.
     */
    private static final double[] RAW = {FOCAL, FOCAL, 320.0, 240.0};

    /**
     * Verifies that the constructor keeps its values.
     */
    @Test
    void constructor_whenValid_keepsValues() {
        final var intrinsics = new PinholeCameraIntrinsicParameters(FOCAL, FOCAL, 320.0, 240.0, 0.0);
        final var distortion = new RadialDistortion(0.1, 0.0);

        final var camera = new SfMCamera(ID, MODEL, WIDTH, HEIGHT, intrinsics, distortion, RAW);

        assertEquals(ID, camera.getId());
        assertEquals(MODEL, camera.getModelName());
        assertEquals(WIDTH, camera.getWidth());
        assertEquals(HEIGHT, camera.getHeight());
        assertSame(intrinsics, camera.getIntrinsics());
        assertSame(distortion, camera.getDistortion());
        assertSame(RAW, camera.getRawParameters());
        assertTrue(camera.isRepresentable());
    }

    /**
     * Verifies that a camera without intrinsics is not representable.
     */
    @Test
    void isRepresentable_whenNoIntrinsics_returnsFalse() {
        final var camera = new SfMCamera(ID, MODEL, 0, 0, null, null, RAW);

        assertFalse(camera.isRepresentable());
        assertNull(camera.getIntrinsics());
        assertNull(camera.getDistortion());
        assertEquals(0, camera.getWidth());
        assertEquals(0, camera.getHeight());
    }

    /**
     * Verifies that a null model name is rejected.
     */
    @Test
    void constructor_whenNullModelName_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new SfMCamera(ID, null, WIDTH, HEIGHT, null, null, RAW));
    }

    /**
     * Verifies that null raw parameters are rejected.
     */
    @Test
    void constructor_whenNullRawParameters_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class,
                () -> new SfMCamera(ID, MODEL, WIDTH, HEIGHT, null, null, null));
    }

    /**
     * Verifies that a negative width is rejected.
     */
    @Test
    void constructor_whenNegativeWidth_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new SfMCamera(ID, MODEL, -1, HEIGHT, null, null, RAW));
    }

    /**
     * Verifies that a negative height is rejected.
     */
    @Test
    void constructor_whenNegativeHeight_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new SfMCamera(ID, MODEL, WIDTH, -1, null, null, RAW));
    }
}
