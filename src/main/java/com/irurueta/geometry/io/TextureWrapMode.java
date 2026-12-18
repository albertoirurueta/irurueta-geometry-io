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
 * Wrap mode of a texture along one coordinate, with the values defined by glTF samplers: 0 repeat, 1 clamp to edge and 2 mirrored repeat.
 */
public enum TextureWrapMode {
    /**
     * Texture repeats when the coordinate is outside the 0 to 1 range.
     */
    REPEAT(0),

    /**
     * Coordinate is clamped to the 0 to 1 range, repeating the edge texels.
     */
    CLAMP_TO_EDGE(1),

    /**
     * Texture repeats mirrored every other time.
     */
    MIRRORED_REPEAT(2);

    /**
     * Internal value to be stored as part of this enum.
     */
    private final int value;

    /**
     * Constructor.
     *
     * @param value value associated to this enum.
     */
    TextureWrapMode(final int value) {
        this.value = value;
    }

    /**
     * Returns value associated to this enum.
     *
     * @return value associated to this enum.
     */
    public int value() {
        return value;
    }

    /**
     * Factory method to create an instance of this enum from its associated
     * value.
     *
     * @param value value associated to enum to be created.
     * @return an instance of this enum, or null if the value is unknown.
     */
    public static TextureWrapMode forValue(final int value) {
        for (final var candidate : values()) {
            if (candidate.value == value) {
                return candidate;
            }
        }
        return null;
    }
}
