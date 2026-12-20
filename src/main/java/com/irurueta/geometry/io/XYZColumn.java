/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
 * Meaning of one column of an XYZ / PTS / ASC / TXT text file.
 */
public enum XYZColumn {
    /**
     * X coordinate.
     */
    X,

    /**
     * Y coordinate.
     */
    Y,

    /**
     * Z coordinate.
     */
    Z,

    /**
     * X component of the normal.
     */
    NORMAL_X,

    /**
     * Y component of the normal.
     */
    NORMAL_Y,

    /**
     * Z component of the normal.
     */
    NORMAL_Z,

    /**
     * Red component of the colour (0 to 255).
     */
    RED,

    /**
     * Green component of the colour (0 to 255).
     */
    GREEN,

    /**
     * Blue component of the colour (0 to 255).
     */
    BLUE,

    /**
     * Intensity of the point, kept as the {@code intensity} attribute.
     */
    INTENSITY,

    /**
     * Column that is ignored.
     */
    SKIP
}
