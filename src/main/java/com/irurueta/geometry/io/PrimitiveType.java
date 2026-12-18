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
 * Kind of primitive built from the indices of a {@link DataChunk}: points (1
 * index per primitive), lines (independent segments, 2 indices each) or
 * triangles (3 indices each). Values match the OpenGL and glTF primitive
 * modes.
 */
public enum PrimitiveType {
    /**
     * Isolated points.
     */
    POINTS(0, 1),

    /**
     * Independent line segments.
     */
    LINES(1, 2),

    /**
     * Independent triangles.
     */
    TRIANGLES(4, 3);

    /**
     * OpenGL and glTF value of the primitive mode.
     */
    private final int value;

    /**
     * Number of vertices (indices) needed by each primitive.
     */
    private final int verticesPerPrimitive;

    /**
     * Constructor.
     *
     * @param value                OpenGL and glTF value of the primitive mode.
     * @param verticesPerPrimitive number of vertices of each primitive.
     */
    PrimitiveType(final int value, final int verticesPerPrimitive) {
        this.value = value;
        this.verticesPerPrimitive = verticesPerPrimitive;
    }

    /**
     * Returns the OpenGL and glTF value of the primitive mode.
     *
     * @return value associated to this enum.
     */
    public int value() {
        return value;
    }

    /**
     * Returns the number of vertices (indices) of each primitive.
     *
     * @return number of vertices per primitive.
     */
    public int verticesPerPrimitive() {
        return verticesPerPrimitive;
    }

    /**
     * Factory method to get an instance of this enum from its associated
     * value.
     *
     * @param value value associated to the enum to be returned.
     * @return the primitive type, or null if the value is unknown.
     */
    public static PrimitiveType forValue(final int value) {
        for (final var type : values()) {
            if (type.value == value) {
                return type;
            }
        }
        return null;
    }
}
