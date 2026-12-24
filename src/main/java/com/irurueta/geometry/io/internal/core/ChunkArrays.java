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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;

/**
 * Computes the capacity of the buffers used to build chunks, so that they start
 * small and grow as needed. This way a very high limit of vertices per chunk
 * costs nothing when loading a small mesh.
 */
public final class ChunkArrays {

    /**
     * Maximum length of a Java array (some VMs reserve some header words).
     */
    public static final int MAX_ARRAY_LENGTH = Integer.MAX_VALUE - 8;

    /**
     * Initial capacity used when the limit is higher.
     */
    private static final int INITIAL_CAPACITY = GeometryReader.MAX_VERTICES_16_BIT_INDICES;

    /**
     * Growth factor numerator (1.5 times the capacity).
     */
    private static final long GROWTH_NUMERATOR = 3;

    /**
     * Growth factor denominator.
     */
    private static final long GROWTH_DENOMINATOR = 2;

    /**
     * Constructor.
     */
    private ChunkArrays() {
    }

    /**
     * Gets the initial capacity (in elements) of a buffer.
     *
     * @param maxVertices maximum number of elements allowed.
     * @return the minimum of provided limit and 65535.
     */
    public static int initialCapacity(final int maxVertices) {
        return Math.min(maxVertices, INITIAL_CAPACITY);
    }

    /**
     * Computes the new capacity of a buffer that must hold at least a number
     * of elements.
     *
     * @param capacity current capacity.
     * @param required required number of elements.
     * @param max      maximum capacity allowed.
     * @return new capacity: at least {@code required}, otherwise 1.5 times
     * {@code capacity}, never over {@code max}.
     * @throws GeometryDataException if {@code required} is over {@code max}.
     */
    public static int grow(final int capacity, final long required, final int max) throws GeometryDataException {
        if (required > max) {
            throw new GeometryDataException("Required capacity " + required + " exceeds maximum " + max);
        }
        final var grown = capacity * GROWTH_NUMERATOR / GROWTH_DENOMINATOR;
        return (int) Math.min(Math.max(required, grown), max);
    }
}
