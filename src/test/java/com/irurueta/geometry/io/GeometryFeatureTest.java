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

import java.util.Arrays;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Unit tests for {@link GeometryFeature}.
 */
class GeometryFeatureTest {

    /**
     * Number of features that writers can report.
     */
    private static final int FEATURE_COUNT = 25;

    /**
     * Number of features of scenes, which are the last ones.
     */
    private static final int SCENE_FEATURE_COUNT = 6;

    /**
     * Verifies the number of values.
     */
    @Test
    void values_whenCalled_returnsAllFeatures() {
        assertEquals(FEATURE_COUNT, GeometryFeature.values().length);
    }

    /**
     * Verifies that the camera related features are the last ones before those of scenes, in order.
     */
    @Test
    void values_whenCalled_endsWithCameraFeatures() {
        final var values = GeometryFeature.values();

        assertEquals(GeometryFeature.CAMERAS, values[FEATURE_COUNT - SCENE_FEATURE_COUNT - 2]);
        assertEquals(GeometryFeature.LENS_DISTORTION, values[FEATURE_COUNT - SCENE_FEATURE_COUNT - 1]);
    }

    /**
     * Verifies that the features of scenes are the last ones, in order.
     */
    @Test
    void values_whenCalled_endsWithSceneFeatures() {
        final var values = GeometryFeature.values();

        assertArrayEquals(new GeometryFeature[]{GeometryFeature.SCENE_HIERARCHY, GeometryFeature.ANIMATIONS,
            GeometryFeature.SKINNING, GeometryFeature.MORPH_TARGETS, GeometryFeature.SCENE_CAMERAS,
            GeometryFeature.VERTEX_ANIMATIONS},
                Arrays.copyOfRange(values, FEATURE_COUNT - SCENE_FEATURE_COUNT, values.length));
    }

    /**
     * Verifies that every value is found by its name.
     */
    @Test
    void valueOf_whenName_returnsFeature() {
        for (final var feature : GeometryFeature.values()) {
            assertEquals(feature, GeometryFeature.valueOf(feature.name()));
        }
    }
}
