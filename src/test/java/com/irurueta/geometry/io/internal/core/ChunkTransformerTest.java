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
import com.irurueta.geometry.ProjectiveTransformation3D;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ChunkTransformer}.
 */
class ChunkTransformerTest {

    /**
     * Tolerance used when comparing transformed values.
     */
    private static final float ERROR = 1e-5f;

    /**
     * Large offset, over 4,000,000, used to check precision.
     */
    private static final double LARGE_OFFSET = 4_500_000.0;

    /**
     * Value of the matrix size.
     */
    private static final int SIZE = 4;

    /**
     * Square root of one half.
     */
    private static final float HALF_SQRT_2 = (float) Math.sqrt(0.5);

    /**
     * Tolerance used when comparing values computed in double precision.
     */
    private static final double DOUBLE_ERROR = 1e-12;

    /**
     * Projective matrix with rotation, translation and perspective.
     */
    private static final double[] PROJECTIVE = {0, -1, 0, 10,
            1, 0, 0, -20,
            0, 0, 1, 30,
            0, 0, 0.5, 2};

    /**
     * Rotation of 90 degrees around the Z axis with a large offset.
     */
    private static final double[] ROTATION_AND_LARGE_OFFSET = {0, -1, 0, LARGE_OFFSET,
            1, 0, 0, LARGE_OFFSET,
            0, 0, 1, LARGE_OFFSET,
            0, 0, 0, 1};

    /**
     * Matrix whose inverse has a negative last element.
     */
    private static final double[] NEGATIVE_INVERSE_SCALE = {1, 0, 0, 0,
            0, 1, 0, 0,
            0, 0, 1, 2,
            0, 0, 1, 1};

    /**
     * Index of the first value of the second vertex.
     */
    private static final int SECOND_VERTEX = 3;

    /**
     * Index after the last value of the second vertex.
     */
    private static final int THIRD_VERTEX = 6;

    /**
     * Verifies that a translation moves the coordinates.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenTranslation_movesCoordinates() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0, 10,
                0, 1, 0, -20,
                0, 0, 1, 30,
                0, 0, 0, 1}));
        final var coords = new float[]{1.0f, 2.0f, 3.0f, -1.0f, -2.0f, -3.0f};

        transformer.transformCoordinates(coords);

        assertArrayEquals(new float[]{11.0f, -18.0f, 33.0f, 9.0f, -22.0f, 27.0f}, coords, ERROR);
        assertFalse(transformer.isDegenerate());
        assertFalse(transformer.isReflection());
    }

    /**
     * Verifies that a rotation of 90 degrees around the Z axis rotates the coordinates.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenRotation_rotatesCoordinates() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());
        final var coords = new float[]{1.0f, 0.0f, 5.0f, 0.0f, 2.0f, 6.0f};

        transformer.transformCoordinates(coords);

        assertArrayEquals(new float[]{0.0f, 1.0f, 5.0f, -2.0f, 0.0f, 6.0f}, coords, ERROR);
    }

    /**
     * Verifies that a non uniform scale scales each axis.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenNonUniformScale_scalesEachAxis() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.scale());
        final var coords = new float[]{1.0f, 1.0f, 1.0f};

        transformer.transformCoordinates(coords);

        assertArrayEquals(new float[]{2.0f, 3.0f, 0.5f}, coords, ERROR);
    }

    /**
     * Verifies that the homogeneous coordinate is used to divide.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenProjective_dividesByHomogeneousCoordinate() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 1, 1}));
        final var coords = new float[]{2.0f, 4.0f, 1.0f};

        transformer.transformCoordinates(coords);

        assertArrayEquals(new float[]{1.0f, 2.0f, 0.5f}, coords, ERROR);
    }

    /**
     * Verifies that precision is kept with large offsets.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenLargeOffset_keepsPrecision() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0,
                LARGE_OFFSET,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));
        final var coords = new float[]{0.5f, 0.0f, 0.0f};

        transformer.transformCoordinates(coords);

        assertEquals((float) (LARGE_OFFSET + 0.5), coords[0], 0.0f);
    }

    /**
     * Verifies that a reflection is detected.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void isReflection_whenNegativeDeterminant_returnsTrue() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{-1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));

        assertTrue(transformer.isReflection());
        assertFalse(transformer.isDegenerate());
    }

    /**
     * Verifies that a negated identity matrix, which is the identity transformation, is not a reflection.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void isReflection_whenNegatedIdentity_returnsFalse() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{-1, 0, 0, 0,
                0, -1, 0, 0,
                0, 0, -1, 0,
                0, 0, 0, -1}));

        assertFalse(transformer.isReflection());
        assertFalse(transformer.isDegenerate());
    }

    /**
     * Verifies that a point reflection written with a negative homogeneous scale is a reflection.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void isReflection_whenNegativeHomogeneousScale_returnsTrue() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, -1}));

        assertTrue(transformer.isReflection());
    }

    /**
     * Verifies that a negated identity matrix keeps the sense of normals.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenNegatedIdentity_keepsNormals() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{-1, 0, 0, 0,
                0, -1, 0, 0,
                0, 0, -1, 0,
                0, 0, 0, -1}));
        final var normals = new float[]{0.0f, 0.0f, 1.0f};
        final var coords = new float[]{1.0f, 2.0f, 3.0f};

        transformer.transformNormals(normals, coords);

        assertArrayEquals(new float[]{0.0f, 0.0f, 1.0f}, normals, ERROR);
    }

    /**
     * Verifies that zero normals stay zero instead of becoming NaN.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenZeroNormal_keepsZeroNormal() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());
        final var normals = new float[]{0.0f, 0.0f, 0.0f};
        final var coords = new float[]{1.0f, 2.0f, 3.0f};

        transformer.transformNormals(normals, coords);

        assertArrayEquals(new float[]{0.0f, 0.0f, 0.0f}, normals, 0.0f);
    }

    /**
     * Verifies that a transformation that cannot be inverted is degenerate.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void isDegenerate_whenSingularMatrix_returnsTrue() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 1}));

        assertTrue(transformer.isDegenerate());
        assertFalse(transformer.isReflection());
    }

    /**
     * Verifies that a non uniform scale transforms normals with the inverse transpose.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenNonUniformScale_usesInverseTranspose() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{2, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 0, 1}));
        final var normals = new float[]{HALF_SQRT_2, HALF_SQRT_2, 0.0f};
        final var coords = new float[]{0.0f, 0.0f, 0.0f};

        transformer.transformNormals(normals, coords);

        // scaling x by 2 leans the normal towards y: (0.5, 1, 0) normalized
        final var length = (float) Math.sqrt(1.25);
        assertArrayEquals(new float[]{0.5f / length, 1.0f / length, 0.0f}, normals, ERROR);
    }

    /**
     * Verifies that a rotation rotates normals, also when no coordinates are provided.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenRotationAndNoCoordinates_rotatesNormals() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());
        final var normals = new float[]{1.0f, 0.0f, 0.0f};

        transformer.transformNormals(normals, null);

        assertArrayEquals(new float[]{0.0f, 1.0f, 0.0f}, normals, ERROR);
    }

    /**
     * Verifies that normals are unit length after a projective transformation using the positions.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenProjective_returnsUnitNormals() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 1, 0,
                0, 0, 1, 2}));
        final var normals = new float[]{0.0f, 0.0f, 1.0f};
        final var coords = new float[]{1.0f, 1.0f, 1.0f};

        transformer.transformNormals(normals, coords);

        final var length = Math.sqrt(normals[0] * normals[0] + normals[1] * normals[1] + normals[2] * normals[2]);
        assertEquals(1.0, length, ERROR);
    }

    /**
     * Verifies that the box of the transformed corners contains the rotated box.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformBox_whenRotation_returnsBoxOfRotatedCorners() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());

        final var box = transformer.transformBox(1.0f, 2.0f, 3.0f, 4.0f, 6.0f, 9.0f);

        assertArrayEquals(new float[]{-6.0f, 1.0f, 3.0f, -2.0f, 4.0f, 9.0f}, box, ERROR);
    }

    /**
     * Verifies that the given transformation is not modified, even with a projective matrix that
     * would be normalized by irurueta-geometry.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void constructor_whenUsed_doesNotModifyTransformation() throws AlgebraException {
        final var transformation = TestTransformations.transformation(new double[]{2, 0, 0, 4,
                0, 2, 0, 0,
                0, 0, 2, 0,
                0, 0, 0, 2});
        final var before = transformation.asMatrix();

        final var transformer = new ChunkTransformer(transformation);
        transformer.transformCoordinates(new float[]{1.0f, 1.0f, 1.0f});
        transformer.transformBox(0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 1.0f);

        final var after = transformation.asMatrix();
        for (var r = 0; r < SIZE; r++) {
            for (var c = 0; c < SIZE; c++) {
                assertEquals(before.getElementAt(r, c), after.getElementAt(r, c), 0.0);
            }
        }
    }

    /**
     * Verifies that double coordinates get the same results as float coordinates.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenDoubleArray_agreesWithFloatArray() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(PROJECTIVE));
        final var floats = new float[]{1.0f, 2.0f, 3.0f, -4.0f, 5.0f, -6.0f};
        final var doubles = new double[]{1.0, 2.0, 3.0, -4.0, 5.0, -6.0};

        transformer.transformCoordinates(floats);
        transformer.transformCoordinates(doubles, 0, doubles.length);

        for (var i = 0; i < floats.length; i++) {
            assertEquals(floats[i], (float) doubles[i], 0.0f);
        }
    }

    /**
     * Verifies that only the coordinates within the range are transformed.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformCoordinates_whenRange_changesOnlyRange() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());
        final var coords = new double[]{1.0, 0.0, 5.0, 1.0, 0.0, 5.0, 1.0, 0.0, 5.0};

        transformer.transformCoordinates(coords, SECOND_VERTEX, THIRD_VERTEX);

        assertArrayEquals(new double[]{1.0, 0.0, 5.0, 0.0, 1.0, 5.0, 1.0, 0.0, 5.0}, coords, DOUBLE_ERROR);
    }

    /**
     * Verifies that double normals get the same results as float normals.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenDoubleArray_agreesWithFloatArray() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(PROJECTIVE));
        final var floats = new float[]{0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f};
        final var doubles = new double[]{0.0, 0.0, 1.0, 1.0, 0.0, 0.0};
        final var floatCoords = new float[]{1.0f, 2.0f, 3.0f, -4.0f, 5.0f, -6.0f};
        final var doubleCoords = new double[]{1.0, 2.0, 3.0, -4.0, 5.0, -6.0};

        transformer.transformNormals(floats, floatCoords);
        transformer.transformNormals(doubles, doubleCoords, 0, doubles.length);

        for (var i = 0; i < floats.length; i++) {
            assertEquals(floats[i], (float) doubles[i], 0.0f);
        }
    }

    /**
     * Verifies that only the normals within the range are transformed, also without coordinates.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenRangeAndNoCoordinates_changesOnlyRange() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());
        final var normals = new double[]{1.0, 0.0, 0.0, 1.0, 0.0, 0.0, 1.0, 0.0, 0.0};

        transformer.transformNormals(normals, null, SECOND_VERTEX, THIRD_VERTEX);

        assertArrayEquals(new double[]{1.0, 0.0, 0.0, 0.0, 1.0, 0.0, 1.0, 0.0, 0.0}, normals, DOUBLE_ERROR);
    }

    /**
     * Verifies that zero double normals stay zero instead of becoming NaN.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void transformNormals_whenZeroDoubleNormal_keepsZeroNormal() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.rotationZ());
        final var normals = new double[]{0.0, 0.0, 0.0};
        final var coords = new double[]{1.0, 2.0, 3.0};

        transformer.transformNormals(normals, coords, 0, normals.length);

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, normals, 0.0);
    }

    /**
     * Verifies that transforming with the transformation and then with its inverse gives back
     * the same float values, even with a large offset.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void inverse_whenRotationAndLargeOffset_givesBackOriginalValues() throws AlgebraException {
        final var transformer = new ChunkTransformer(
                TestTransformations.transformation(ROTATION_AND_LARGE_OFFSET));
        final var original = new float[]{0.5f, -2.3f, 4.7f, 123.456f, -7.25f, 1000.001f};
        final var coords = new double[original.length];
        for (var i = 0; i < original.length; i++) {
            coords[i] = original[i];
        }

        transformer.transformCoordinates(coords, 0, coords.length);
        transformer.inverse().transformCoordinates(coords, 0, coords.length);

        for (var i = 0; i < original.length; i++) {
            assertEquals(original[i], (float) coords[i], 0.0f);
        }
    }

    /**
     * Verifies that the inverse also works when its homogeneous scale is negative.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void inverse_whenNegativeHomogeneousScale_givesBackOriginalValues() throws AlgebraException {
        final var transformer = new ChunkTransformer(
                TestTransformations.transformation(NEGATIVE_INVERSE_SCALE));
        final var coords = new double[]{1.0, 2.0, 3.0};

        final var inverse = transformer.inverse();
        transformer.transformCoordinates(coords, 0, coords.length);
        inverse.transformCoordinates(coords, 0, coords.length);

        assertArrayEquals(new double[]{1.0, 2.0, 3.0}, coords, DOUBLE_ERROR);
        assertFalse(inverse.isDegenerate());
    }

    /**
     * Verifies that a degenerate transformation has no inverse.
     *
     * @throws AlgebraException never happens.
     */
    @Test
    void inverse_whenDegenerate_returnsNull() throws AlgebraException {
        final var transformer = new ChunkTransformer(TestTransformations.transformation(new double[]{1, 0, 0, 0,
                0, 1, 0, 0,
                0, 0, 0, 0,
                0, 0, 0, 1}));

        assertNull(transformer.inverse());
    }
}
