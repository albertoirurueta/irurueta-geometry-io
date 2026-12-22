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
package com.irurueta.geometry.io.internal.stl;

/**
 * Layout of binary STL files: a header, the number of triangles and the triangles.
 */
public final class STLFormat {

    /**
     * Size in bytes of the header of a binary file.
     */
    public static final int BINARY_HEADER_SIZE = 80;

    /**
     * Size in bytes of the number of triangles of a binary file.
     */
    public static final int BINARY_COUNT_SIZE = 4;

    /**
     * Size in bytes of each triangle (normal, 3 vertices and attribute).
     */
    static final int BINARY_TRIANGLE_SIZE = 50;

    /**
     * Prevents instantiation.
     */
    private STLFormat() {
    }

    /**
     * Computes the length that a binary file with a number of triangles must have (84 + 50 * n bytes).
     *
     * @param triangles number of triangles, which is an unsigned 32-bit number in the file.
     * @return length in bytes.
     */
    public static long declaredBinaryLength(final long triangles) {
        return BINARY_HEADER_SIZE + BINARY_COUNT_SIZE + triangles * BINARY_TRIANGLE_SIZE;
    }
}
