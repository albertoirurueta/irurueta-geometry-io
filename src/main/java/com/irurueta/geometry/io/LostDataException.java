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

/**
 * Raised by a strict writer when the output format cannot hold a feature of the mesh that is being written.
 */
public class LostDataException extends GeometryDataException {

    /**
     * Feature that cannot be held by the output.
     */
    private final GeometryFeature feature;

    /**
     * Constructor.
     *
     * @param feature feature that cannot be held by the output.
     */
    public LostDataException(final GeometryFeature feature) {
        super("The output format cannot hold the mesh feature " + feature);
        this.feature = feature;
    }

    /**
     * Gets the feature that cannot be held by the output.
     *
     * @return feature that would be lost.
     */
    public GeometryFeature getFeature() {
        return feature;
    }
}
