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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.algebra.AlgebraException;
import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.Utils;
import com.irurueta.geometry.ProjectiveTransformation3D;
import java.util.Arrays;

/**
 * Applies a projective transformation to the primitive arrays of a data chunk.
 * <p>
 * The methods of irurueta-geometry are not used because they need a
 * {@code Point3D} instance per vertex, which is too costly for files with
 * millions of vertices, and because they normalize the matrix of the
 * transformation in place, which would modify the transformation given by the
 * user. Instead, the 16 values of the matrix are copied once through
 * {@link ProjectiveTransformation3D#asMatrix()} (which returns a copy) and
 * arrays of {@code float} are processed without allocating objects per
 * vertex. Computations are made in {@code double} and rounded once, so large
 * offsets do not lose precision.
 */
public final class ChunkTransformer {

    /**
     * Index of the minimum x coordinate in boxes.
     */
    public static final int MIN_X = 0;

    /**
     * Index of the minimum y coordinate in boxes.
     */
    public static final int MIN_Y = 1;

    /**
     * Index of the minimum z coordinate in boxes.
     */
    public static final int MIN_Z = 2;

    /**
     * Index of the maximum x coordinate in boxes.
     */
    public static final int MAX_X = 3;

    /**
     * Index of the maximum y coordinate in boxes.
     */
    public static final int MAX_Y = 4;

    /**
     * Index of the maximum z coordinate in boxes.
     */
    public static final int MAX_Z = 5;

    /**
     * Number of rows and columns of the matrix.
     */
    private static final int SIZE = 4;

    /**
     * Number of values of each vertex or normal.
     */
    private static final int VERTEX_SIZE = 3;

    /**
     * Row or column of the homogeneous coordinate.
     */
    private static final int W = 3;

    /**
     * Number of corners of a box.
     */
    private static final int CORNERS = 8;

    /**
     * Bit of the corner index that selects the maximum y.
     */
    private static final int Y_BIT = 2;

    /**
     * Bit of the corner index that selects the maximum z.
     */
    private static final int Z_BIT = 4;

    /**
     * Matrix values in row-major order.
     */
    private final double[] m;

    /**
     * Values of the inverse matrix in row-major order, or null if the
     * transformation is degenerate.
     */
    private final double[] inverse;

    /**
     * Determinant of the upper left 3x3 block of the matrix, once the matrix is
     * scaled so that its last element is not negative.
     */
    private final double determinant3;

    /**
     * Constructor.
     * <p>
     * A homogeneous matrix and the same matrix multiplied by a negative scale
     * represent the same transformation. The matrix is negated when its last
     * element is negative, so that the orientation of triangles and the sense
     * of normals do not depend on the sign of that scale.
     *
     * @param transformation transformation to be applied. It is not modified.
     */
    public ChunkTransformer(final ProjectiveTransformation3D transformation) {
        this(positiveScale(transformation.asMatrix()));
    }

    /**
     * Constructor.
     *
     * @param matrix matrix of the transformation, whose last element is not
     *               negative.
     */
    private ChunkTransformer(final Matrix matrix) {
        this(values(matrix), invert(matrix));
    }

    /**
     * Constructor.
     *
     * @param values        matrix values in row-major order, whose last element
     *                      is not negative.
     * @param inverseValues values of the inverse matrix in row-major order, or
     *                      null if the transformation is degenerate.
     */
    private ChunkTransformer(final double[] values, final double[] inverseValues) {
        m = values;
        inverse = inverseValues;
        determinant3 = at(m, 0, 0) * (at(m, 1, 1) * at(m, 2, 2) - at(m, 1, 2) * at(m, 2, 1))
                - at(m, 0, 1) * (at(m, 1, 0) * at(m, 2, 2) - at(m, 1, 2) * at(m, 2, 0))
                + at(m, 0, 2) * (at(m, 1, 0) * at(m, 2, 1) - at(m, 1, 1) * at(m, 2, 0));
    }

    /**
     * Indicates if the transformation cannot be inverted.
     *
     * @return true if degenerate.
     */
    public boolean isDegenerate() {
        return inverse == null;
    }

    /**
     * Indicates if the transformation inverts the orientation of triangles.
     *
     * @return true if the determinant of its linear part is negative.
     */
    public boolean isReflection() {
        return determinant3 < 0.0;
    }

    /**
     * Gets the transformer of the inverse transformation.
     *
     * @return transformer of the inverse matrix, or null if the transformation
     * is degenerate.
     */
    public ChunkTransformer inverse() {
        if (inverse == null) {
            return null;
        }
        // as in the public constructor, the last element must not be negative
        final var sign = at(inverse, W, W) < 0.0 ? -1.0 : 1.0;
        return new ChunkTransformer(scaled(inverse, sign), scaled(m, sign));
    }

    /**
     * Transforms in place consecutive x, y, z coordinates, dividing by the
     * homogeneous coordinate.
     *
     * @param coords coordinates to be transformed.
     */
    public void transformCoordinates(final float[] coords) {
        for (var i = 0; i + 2 < coords.length; i += VERTEX_SIZE) {
            final double x = coords[i];
            final double y = coords[i + 1];
            final double z = coords[i + 2];
            final var w = row(W, x, y, z);
            coords[i] = (float) (row(0, x, y, z) / w);
            coords[i + 1] = (float) (row(1, x, y, z) / w);
            coords[i + 2] = (float) (row(2, x, y, z) / w);
        }
    }

    /**
     * Transforms in place a range of consecutive x, y, z coordinates, dividing
     * by the homogeneous coordinate.
     *
     * @param coords coordinates to be transformed.
     * @param from   index of the first value to be transformed (inclusive).
     * @param to     index of the last value to be transformed (exclusive).
     */
    public void transformCoordinates(final double[] coords, final int from, final int to) {
        for (var i = from; i + 2 < to; i += VERTEX_SIZE) {
            final var x = coords[i];
            final var y = coords[i + 1];
            final var z = coords[i + 2];
            final var w = row(W, x, y, z);
            coords[i] = row(0, x, y, z) / w;
            coords[i + 1] = row(1, x, y, z) / w;
            coords[i + 2] = row(2, x, y, z) / w;
        }
    }

    /**
     * Transforms in place consecutive x, y, z normals. Each normal is
     * considered as the plane (n, -n·p) through its vertex, which is
     * multiplied by the inverse transpose of the matrix, and then normalized.
     * Normals of zero length (or whose transformed length is zero) are kept as
     * zero vectors. Positions must be the ones before they are transformed.
     *
     * @param normals normals to be transformed. The transformation must not be
     *                degenerate.
     * @param coords  coordinates of the vertices before being transformed, or
     *                null to consider that all vertices are at the origin.
     */
    public void transformNormals(final float[] normals, final float[] coords) {
        final var useCoords = coords != null && coords.length >= normals.length;
        final var result = new double[VERTEX_SIZE];
        for (var i = 0; i + 2 < normals.length; i += VERTEX_SIZE) {
            final double nx = normals[i];
            final double ny = normals[i + 1];
            final double nz = normals[i + 2];
            final var d = useCoords ? -(nx * coords[i] + ny * coords[i + 1] + nz * coords[i + 2]) : 0.0;
            transformNormal(nx, ny, nz, d, result);
            normals[i] = (float) result[0];
            normals[i + 1] = (float) result[1];
            normals[i + 2] = (float) result[2];
        }
    }

    /**
     * Transforms in place a range of consecutive x, y, z normals, in the same
     * way as {@link #transformNormals(float[], float[])}. Positions must be the
     * ones before they are transformed.
     *
     * @param normals normals to be transformed. The transformation must not be
     *                degenerate.
     * @param coords  coordinates of the vertices before being transformed,
     *                using the same indices as the normals, or null to consider
     *                that all vertices are at the origin.
     * @param from    index of the first value to be transformed (inclusive).
     * @param to      index of the last value to be transformed (exclusive).
     */
    public void transformNormals(final double[] normals, final double[] coords, final int from, final int to) {
        final var useCoords = coords != null && coords.length >= to;
        final var result = new double[VERTEX_SIZE];
        for (var i = from; i + 2 < to; i += VERTEX_SIZE) {
            final var nx = normals[i];
            final var ny = normals[i + 1];
            final var nz = normals[i + 2];
            final var d = useCoords ? -(nx * coords[i] + ny * coords[i + 1] + nz * coords[i + 2]) : 0.0;
            transformNormal(nx, ny, nz, d, result);
            System.arraycopy(result, 0, normals, i, VERTEX_SIZE);
        }
    }

    /**
     * Transforms in place the deltas that a morph target adds to unit normals,
     * so that the transformed delta added to the transformed (normalized)
     * normal has the direction of the transformed morphed normal. Each delta is
     * multiplied by the inverse transpose of the matrix, as the normal of its
     * vertex, and divided by the length of the transformed normal before it is
     * normalized. The delta of a vertex whose transformed normal has no
     * direction is set to zero. Normals and positions must be the ones before
     * they are transformed, and are not modified.
     *
     * @param deltas  x, y, z deltas of the normals to be transformed. The
     *                transformation must not be degenerate.
     * @param normals x, y, z normals of the vertices, with at least as many
     *                values as deltas.
     * @param coords  coordinates of the vertices before being transformed, or
     *                null to consider that all vertices are at the origin.
     */
    public void transformNormalDeltas(final float[] deltas, final float[] normals, final float[] coords) {
        final var useCoords = coords != null && coords.length >= deltas.length;
        for (var i = 0; i + 2 < deltas.length; i += VERTEX_SIZE) {
            final double x = useCoords ? coords[i] : 0.0;
            final double y = useCoords ? coords[i + 1] : 0.0;
            final double z = useCoords ? coords[i + 2] : 0.0;
            final double nx = normals[i];
            final double ny = normals[i + 1];
            final double nz = normals[i + 2];
            final var d = -(nx * x + ny * y + nz * z);
            final var tx = column(0, nx, ny, nz, d);
            final var ty = column(1, nx, ny, nz, d);
            final var tz = column(2, nx, ny, nz, d);
            final var length = Math.sqrt(tx * tx + ty * ty + tz * tz);
            final var valid = length > 0.0 && !Double.isInfinite(length);
            final double dx = deltas[i];
            final double dy = deltas[i + 1];
            final double dz = deltas[i + 2];
            final var deltaD = -(dx * x + dy * y + dz * z);
            for (var k = 0; k < VERTEX_SIZE; k++) {
                deltas[i + k] = valid ? (float) (column(k, dx, dy, dz, deltaD) / length) : 0.0f;
            }
        }
    }

    /**
     * Computes the axis aligned box containing the 8 transformed corners of a
     * box.
     *
     * @param minX minimum x coordinate of the box.
     * @param minY minimum y coordinate of the box.
     * @param minZ minimum z coordinate of the box.
     * @param maxX maximum x coordinate of the box.
     * @param maxY maximum y coordinate of the box.
     * @param maxZ maximum z coordinate of the box.
     * @return array containing minX, minY, minZ, maxX, maxY, maxZ of the
     * transformed box (see {@link #MIN_X} and following constants).
     */
    public float[] transformBox(final float minX, final float minY, final float minZ,
                         final float maxX, final float maxY, final float maxZ) {
        final var corner = new float[VERTEX_SIZE];
        final var result = new float[]{
            Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE,
            -Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE
        };
        for (var i = 0; i < CORNERS; i++) {
            corner[0] = (i & 1) == 0 ? minX : maxX;
            corner[1] = (i & Y_BIT) == 0 ? minY : maxY;
            corner[2] = (i & Z_BIT) == 0 ? minZ : maxZ;
            transformCoordinates(corner);
            for (var k = 0; k < VERTEX_SIZE; k++) {
                result[k] = Math.min(result[k], corner[k]);
                result[k + MAX_X] = Math.max(result[k + MAX_X], corner[k]);
            }
        }
        return result;
    }

    /**
     * Multiplies a row of the matrix by the homogeneous point (x, y, z, 1).
     *
     * @param r row index.
     * @param x x coordinate.
     * @param y y coordinate.
     * @param z z coordinate.
     * @return result of the product.
     */
    private double row(final int r, final double x, final double y, final double z) {
        return at(m, r, 0) * x + at(m, r, 1) * y + at(m, r, 2) * z + at(m, r, W);
    }

    /**
     * Transforms the normal of the plane (nx, ny, nz, d) and normalizes it.
     *
     * @param nx     x component of the normal.
     * @param ny     y component of the normal.
     * @param nz     z component of the normal.
     * @param d      fourth plane parameter.
     * @param result where the transformed unit normal is stored, or zeros if it
     *               has no direction.
     */
    private void transformNormal(final double nx, final double ny, final double nz, final double d,
                                 final double[] result) {
        final var tx = column(0, nx, ny, nz, d);
        final var ty = column(1, nx, ny, nz, d);
        final var tz = column(2, nx, ny, nz, d);
        final var length = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (!(length > 0.0) || Double.isInfinite(length)) {
            // a zero normal has no direction to transform
            result[0] = 0.0;
            result[1] = 0.0;
            result[2] = 0.0;
            return;
        }
        result[0] = tx / length;
        result[1] = ty / length;
        result[2] = tz / length;
    }

    /**
     * Multiplies a column of the inverse matrix by a plane (a, b, c, d), which
     * is the same as multiplying the inverse transpose by the plane.
     *
     * @param c column index of the inverse.
     * @param a first plane parameter.
     * @param b second plane parameter.
     * @param p third plane parameter.
     * @param d fourth plane parameter.
     * @return result of the product.
     */
    private double column(final int c, final double a, final double b, final double p, final double d) {
        return at(inverse, 0, c) * a + at(inverse, 1, c) * b + at(inverse, 2, c) * p + at(inverse, W, c) * d;
    }

    /**
     * Gets a value of a row-major 4x4 matrix.
     *
     * @param values matrix values.
     * @param r      row index.
     * @param c      column index.
     * @return value at provided row and column.
     */
    private static double at(final double[] values, final int r, final int c) {
        return values[r * SIZE + c];
    }

    /**
     * Negates a matrix whose last element is negative.
     *
     * @param matrix matrix, which is modified.
     * @return the provided matrix.
     */
    private static Matrix positiveScale(final Matrix matrix) {
        if (matrix.getElementAt(W, W) < 0.0) {
            matrix.multiplyByScalar(-1.0);
        }
        return matrix;
    }

    /**
     * Gets the values of a 4x4 matrix.
     *
     * @param matrix matrix.
     * @return values in row-major order.
     */
    private static double[] values(final Matrix matrix) {
        final var result = new double[SIZE * SIZE];
        for (var r = 0; r < SIZE; r++) {
            for (var c = 0; c < SIZE; c++) {
                result[r * SIZE + c] = matrix.getElementAt(r, c);
            }
        }
        return result;
    }

    /**
     * Multiplies values by a factor.
     *
     * @param values values to be multiplied. They are not modified.
     * @param factor factor.
     * @return new array containing the multiplied values.
     */
    private static double[] scaled(final double[] values, final double factor) {
        return Arrays.stream(values).map(value -> value * factor).toArray();
    }

    /**
     * Inverts a matrix.
     *
     * @param matrix matrix to be inverted.
     * @return values of the inverse in row-major order, or null if it cannot
     * be inverted.
     */
    private static double[] invert(final Matrix matrix) {
        try {
            final var inv = Utils.inverse(matrix);
            final var result = new double[SIZE * SIZE];
            for (var r = 0; r < SIZE; r++) {
                for (var c = 0; c < SIZE; c++) {
                    final var value = inv.getElementAt(r, c);
                    if (!Double.isFinite(value)) {
                        return null;
                    }
                    result[r * SIZE + c] = value;
                }
            }
            return result;
        } catch (final AlgebraException e) {
            return null;
        }
    }
}
