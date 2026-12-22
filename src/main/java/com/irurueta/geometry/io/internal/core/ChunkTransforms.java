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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.DataChunk;

/**
 * Decides whether the transform of a {@link DataChunk} can be kept by a format that stores an affine matrix with a
 * positive determinant (3MF and USD), or has to be applied to the data of the chunk
 * ({@link DataChunk#withTransformApplied()}). Shared by the writers of those formats.
 */
public final class ChunkTransforms {

    /**
     * Tolerance of the last row of an affine matrix.
     */
    public static final double TOLERANCE = 1e-9;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Last row or column of a matrix.
     */
    private static final int LAST = 3;

    /**
     * Number of coordinates.
     */
    private static final int XYZ = 3;

    /**
     * Smallest determinant, relative to the product of the lengths of the columns of the 3x3 block of a matrix, that is
     * not considered degenerate.
     */
    private static final double MIN_RELATIVE_DETERMINANT = 1e-12;

    /**
     * Constructor.
     */
    private ChunkTransforms() {
    }

    /**
     * Gets the matrix of a transform of a chunk if it can be kept in a file.
     *
     * @param transformation transformation of the chunk.
     * @return the 4x4 matrix divided by its last element, with column vectors (translation in the last column) and
     * indexed by row and column, or null if the transformation is not affine, has a value that is not finite, or its
     * determinant is not positive (it is a reflection or is degenerate).
     */
    public static double[][] keptMatrix(final ProjectiveTransformation3D transformation) {
        final var matrix = transformation.asMatrix();
        final var scale = matrix.getElementAt(LAST, LAST);
        if (scale == 0.0 || !Double.isFinite(scale)) {
            return null;
        }
        final var m = new double[MATRIX_SIZE][MATRIX_SIZE];
        for (var r = 0; r < MATRIX_SIZE; r++) {
            for (var c = 0; c < MATRIX_SIZE; c++) {
                m[r][c] = matrix.getElementAt(r, c) / scale;
                if (!Double.isFinite(m[r][c])) {
                    return null;
                }
            }
        }
        for (var c = 0; c < XYZ; c++) {
            if (Math.abs(m[LAST][c]) > TOLERANCE) {
                return null;
            }
        }
        final var determinant = m[0][0] * (m[1][1] * m[2][2] - m[1][2] * m[2][1])
                - m[0][1] * (m[1][0] * m[2][2] - m[1][2] * m[2][0])
                + m[0][2] * (m[1][0] * m[2][1] - m[1][1] * m[2][0]);
        var lengths = 1.0;
        for (var c = 0; c < XYZ; c++) {
            lengths *= Math.sqrt(m[0][c] * m[0][c] + m[1][c] * m[1][c] + m[2][c] * m[2][c]);
        }
        if (!(determinant > MIN_RELATIVE_DETERMINANT * lengths)) {
            return null;
        }
        return m;
    }

    /**
     * Indicates if a matrix is the identity, within {@link #TOLERANCE}.
     *
     * @param m 4x4 matrix indexed by row and column.
     * @return true if it is the identity.
     */
    public static boolean isIdentity(final double[][] m) {
        for (var r = 0; r < MATRIX_SIZE; r++) {
            for (var c = 0; c < MATRIX_SIZE; c++) {
                if (Math.abs(m[r][c] - (r == c ? 1.0 : 0.0)) > TOLERANCE) {
                    return false;
                }
            }
        }
        return true;
    }
}
