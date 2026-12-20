/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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
 * Enumerator containing the up axis that can be declared in the metadata of a USD layer. Coordinates are never
 * rotated: the axis is only declared.
 */
public enum USDUpAxis {
    /**
     * Y axis is up (the default, expected by AR Quick Look).
     */
    Y("Y"),

    /**
     * Z axis is up.
     */
    Z("Z");

    /**
     * Token written in the {@code upAxis} metadata of the layer.
     */
    private final String token;

    /**
     * Constructor.
     *
     * @param token token written in the file.
     */
    USDUpAxis(final String token) {
        this.token = token;
    }

    /**
     * Gets the token used in the {@code upAxis} metadata of a layer.
     *
     * @return token used in the file.
     */
    public String getToken() {
        return token;
    }
}
