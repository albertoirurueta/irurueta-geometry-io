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
 * Named per-vertex attribute of a {@link DataChunk}, made of consecutive
 * values of {@code components} floats per vertex (e.g. PLY confidence,
 * intensity or Gaussian splat values).
 * This is a local type because no irurueta dependency provides named
 * {@code float} arrays. Values are always {@code float}: integers above 2^24
 * and {@code double} values lose precision. The array is kept by reference.
 */
public final class VertexAttribute {

    /**
     * Name of the attribute.
     */
    private final String name;

    /**
     * Number of values per vertex.
     */
    private final int components;

    /**
     * Values stored consecutively, {@code components} per vertex.
     */
    private final float[] values;

    /**
     * Constructor.
     *
     * @param name       name of the attribute.
     * @param components number of values per vertex.
     * @param values     values, kept by reference.
     * @throws IllegalArgumentException if the name is null or empty, components
     *                                  is less than 1, values is null or its
     *                                  length is not a multiple of components.
     */
    public VertexAttribute(final String name, final int components, final float[] values) {
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("name is required");
        }
        if (components < 1) {
            throw new IllegalArgumentException("components must be at least 1");
        }
        if (values == null) {
            throw new IllegalArgumentException("values are required");
        }
        if (values.length % components != 0) {
            throw new IllegalArgumentException("values length must be a multiple of components");
        }
        this.name = name;
        this.components = components;
        this.values = values;
    }

    /**
     * Returns the name of the attribute.
     *
     * @return name of the attribute.
     */
    public String getName() {
        return name;
    }

    /**
     * Returns the number of values per vertex.
     *
     * @return number of values per vertex.
     */
    public int getComponents() {
        return components;
    }

    /**
     * Returns the values, stored consecutively, without copying them.
     *
     * @return values of the attribute.
     */
    public float[] getValues() {
        return values;
    }

    /**
     * Returns the number of vertices covered by the values.
     *
     * @return number of vertices.
     */
    public int getVertexCount() {
        return values.length / components;
    }
}
