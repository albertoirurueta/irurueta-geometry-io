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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link LostDataException}.
 */
class LostDataExceptionTest {

    /**
     * Verifies that the feature is kept and named in the message.
     */
    @Test
    void constructor_whenFeature_keepsFeatureAndBuildsMessage() {
        final var exception = new LostDataException(GeometryFeature.NORMALS);

        assertEquals(GeometryFeature.NORMALS, exception.getFeature());
        assertTrue(exception.getMessage().contains(GeometryFeature.NORMALS.name()));
    }

    /**
     * Verifies that it is a geometry data exception, so that writers declare nothing new.
     */
    @Test
    void constructor_whenCreated_isGeometryDataException() {
        assertInstanceOf(GeometryDataException.class, new LostDataException(GeometryFeature.NAMES));
    }
}
