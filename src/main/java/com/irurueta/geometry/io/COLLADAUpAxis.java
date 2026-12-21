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
 * Up axis declared by a COLLADA document in the {@code up_axis} element of its {@code asset}.
 * Coordinates are returned as stored, so this value tells which axis points up in them.
 */
public enum COLLADAUpAxis {

    /**
     * X axis is up.
     */
    X,

    /**
     * Y axis is up. It is the default of COLLADA.
     */
    Y,

    /**
     * Z axis is up.
     */
    Z;

    /**
     * Gets the up axis of a letter.
     *
     * @param axis {@code 'X'}, {@code 'Y'} or {@code 'Z'}.
     * @return the axis, {@link #Y} for any other letter.
     */
    static COLLADAUpAxis of(final char axis) {
        return switch (axis) {
            case 'X' -> X;
            case 'Z' -> Z;
            default -> Y;
        };
    }
}
