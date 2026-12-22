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

import com.irurueta.algebra.AlgebraException;
import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;

/**
 * Transformations shared by the tests.
 */
public final class TestTransformations {

    /**
     * Value of the matrix size.
     */
    private static final int SIZE = 4;

    /**
     * Constructor.
     */
    private TestTransformations() {
    }

    /**
     * Creates a transformation from values in row-major order.
     *
     * @param values 16 values in row-major order.
     * @return a new transformation.
     * @throws AlgebraException never happens.
     */
    public static ProjectiveTransformation3D transformation(final double[] values) throws AlgebraException {
        final var matrix = new Matrix(SIZE, SIZE);
        for (var i = 0; i < values.length; i++) {
            matrix.setElementAt(i / SIZE, i % SIZE, values[i]);
        }
        return new ProjectiveTransformation3D(matrix);
    }

    /**
     * Creates a rotation of 90 degrees around the Z axis.
     *
     * @return a new transformation.
     * @throws AlgebraException never happens.
     */
    public static ProjectiveTransformation3D rotationZ() throws AlgebraException {
        return transformation(new double[]{0, -1, 0, 0,
                1, 0, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1});
    }

    /**
     * Creates a non uniform scale.
     *
     * @return a new transformation.
     * @throws AlgebraException never happens.
     */
    public static ProjectiveTransformation3D scale() throws AlgebraException {
        return transformation(new double[]{2, 0, 0, 0,
                0, 3, 0, 0,
                0, 0, 0.5, 0,
                0, 0, 0, 1});
    }
}
