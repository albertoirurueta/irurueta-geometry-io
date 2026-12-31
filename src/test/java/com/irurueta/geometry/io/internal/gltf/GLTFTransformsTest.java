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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.NodeTransform;
import com.irurueta.geometry.io.TransformOperation;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests of {@link GLTFTransforms}.
 */
class GLTFTransformsTest {

    /**
     * Number of values of a vector.
     */
    private static final int VECTOR = 3;

    /**
     * Error of values computed in double precision.
     */
    private static final double ERROR = 1e-9;

    /**
     * Number of values of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Seed of random values.
     */
    private static final long SEED = 7L;

    /**
     * Number of random transforms.
     */
    private static final int TRIALS = 500;

    /**
     * Largest random value.
     */
    private static final double LIMIT = 3.0;

    /**
     * Translation of the test transforms.
     */
    private static final double[] TRANSLATION = {1.0, -2.0, 3.0};

    /**
     * Rotation of the test transforms.
     */
    private static final double[] ROTATION = {0.5, 0.5, -0.5, 0.5};

    /**
     * Identity rotation.
     */
    private static final double[] IDENTITY_ROTATION = {1.0, 0.0, 0.0, 0.0};

    /**
     * A transform given as translation, rotation and scale is not changed, negative scales included.
     */
    @Test
    void rest_whenTranslationRotationScale_keepsValues() {
        final var scale = new double[]{1.0, -2.0, -3.0};
        final var result = GLTFTransforms.rest(NodeTransform.ofTranslationRotationScale(TRANSLATION, ROTATION, scale));

        assertArrayEquals(TRANSLATION, result.getTranslation());
        assertArrayEquals(ROTATION, result.getRotation(), ERROR);
        assertArrayEquals(scale, result.getScale());
        assertTrue(result.isExact());
        assertFalse(result.isDegenerate());
    }

    /**
     * A matrix without shear is decomposed into values that give it again.
     */
    @Test
    void rest_whenMatrixWithoutShear_isExact() {
        final var matrix = compose(TRANSLATION, ROTATION, new double[]{2.0, 3.0, 4.0});

        final var result = GLTFTransforms.rest(NodeTransform.ofMatrix(matrix));

        assertTrue(result.isExact());
        assertArrayEquals(matrix, matrixOf(result), ERROR);
    }

    /**
     * A list of every type of operation without shear is exact.
     */
    @Test
    void rest_whenOperationsWithoutShear_isExact() {
        final var transform = NodeTransform.ofOperations(List.of(
                TransformOperation.translation(null, 1.0, 2.0, 3.0),
                TransformOperation.axisRotation(null, 0.0, 1.0, 0.0, 0.7),
                TransformOperation.quaternionRotation(null, 0.6, 0.8, 0.0, 0.0),
                TransformOperation.scale(null, 2.0, 2.0, 2.0),
                TransformOperation.lookAt(null, new double[]{1.0, 1.0, 1.0}, new double[VECTOR],
                        new double[]{0.0, 1.0, 0.0}),
                TransformOperation.matrix(null, compose(TRANSLATION, ROTATION, new double[]{1.0, 1.0, 1.0}))));
        final var matrix = new double[Transform4x4.MATRIX_LENGTH];
        transform.getMatrix(matrix, 0);

        final var result = GLTFTransforms.rest(transform);

        assertTrue(result.isExact());
        assertArrayEquals(matrix, matrixOf(result), ERROR);
    }

    /**
     * A skew is removed and reported.
     */
    @Test
    void rest_whenSkew_isNotExactAndReportsHierarchy() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);
        final var transform = NodeTransform.ofOperations(List.of(TransformOperation.skew(null, 0.5,
                new double[]{0.0, 1.0, 0.0}, new double[]{1.0, 0.0, 0.0})));

        final var result = GLTFTransforms.rest(transform, lost);

        assertFalse(result.isExact());
        assertEquals(Set.of(GeometryFeature.SCENE_HIERARCHY), lost);
        // the shear is taken from the second column
        assertArrayEquals(new double[]{1.0, 1.0, 1.0}, result.getScale(), ERROR);
        assertArrayEquals(IDENTITY_ROTATION, result.getRotation(), ERROR);
    }

    /**
     * Nothing is reported for an exact transform.
     */
    @Test
    void rest_whenExact_reportsNothing() {
        final var lost = EnumSet.noneOf(GeometryFeature.class);

        GLTFTransforms.rest(NodeTransform.IDENTITY, lost);

        assertTrue(lost.isEmpty());
    }

    /**
     * Arguments are required.
     */
    @Test
    void rest_whenArgumentIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> GLTFTransforms.rest(null));
        assertThrows(IllegalArgumentException.class, () -> GLTFTransforms.rest(NodeTransform.IDENTITY, null));
    }

    /**
     * One scale of 0 is exact and keeps the rotation of the other axes.
     */
    @Test
    void decompose_whenOneScaleIsZero_isExact() {
        for (var axis = 0; axis < VECTOR; axis++) {
            final var scale = new double[]{2.0, 3.0, 4.0};
            scale[axis] = 0.0;
            final var matrix = compose(TRANSLATION, ROTATION, scale);

            final var result = GLTFTransforms.decompose(matrix, null);

            assertTrue(result.isExact());
            assertTrue(result.isDegenerate());
            assertArrayEquals(scale, result.getScale(), ERROR);
            assertArrayEquals(matrix, matrixOf(result), ERROR);
            assertSameRotation(ROTATION, result.getRotation());
        }
    }

    /**
     * With two scales of 0 the other axes are taken from the reference.
     */
    @Test
    void decompose_whenTwoScalesAreZero_followsReference() {
        for (var axis = 0; axis < VECTOR; axis++) {
            final var scale = new double[VECTOR];
            scale[axis] = 2.0;
            final var matrix = compose(TRANSLATION, ROTATION, scale);

            final var result = GLTFTransforms.decompose(matrix, reference(ROTATION));
            final var free = GLTFTransforms.decompose(matrix, null);

            assertTrue(result.isExact());
            assertSameRotation(ROTATION, result.getRotation());
            assertArrayEquals(scale, result.getScale(), ERROR);
            assertArrayEquals(matrix, matrixOf(free), ERROR);
        }
    }

    /**
     * A reference axis along the only known one is not used.
     */
    @Test
    void decompose_whenReferenceAxisIsAlongKnownAxis_usesAnother() {
        // half a right angle around z turns x into y, which is the next axis of the reference
        final var quarter = new double[]{Math.sqrt(0.5), 0.0, 0.0, Math.sqrt(0.5)};
        final var matrix = compose(TRANSLATION, quarter, new double[]{2.0, 0.0, 0.0});

        final var result = GLTFTransforms.decompose(matrix, reference(IDENTITY_ROTATION));

        assertTrue(result.isExact());
        assertArrayEquals(matrix, matrixOf(result), ERROR);
    }

    /**
     * A matrix of zeros takes the rotation of the reference, or the identity.
     */
    @Test
    void decompose_whenAllScalesAreZero_takesReferenceRotation() {
        final var matrix = compose(TRANSLATION, IDENTITY_ROTATION, new double[VECTOR]);

        final var result = GLTFTransforms.decompose(matrix, reference(ROTATION));
        final var free = GLTFTransforms.decompose(matrix, null);

        assertTrue(result.isExact());
        assertSameRotation(ROTATION, result.getRotation());
        assertSameRotation(IDENTITY_ROTATION, free.getRotation());
        assertArrayEquals(new double[VECTOR], free.getScale());
    }

    /**
     * A mirrored matrix has a negative X scale without a reference, and the signs of the reference with one.
     */
    @Test
    void decompose_whenMirrored_choosesSignsClosestToReference() {
        final var matrix = compose(TRANSLATION, IDENTITY_ROTATION, new double[]{1.0, -1.0, 1.0});

        final var free = GLTFTransforms.decompose(matrix, null);
        final var result = GLTFTransforms.decompose(matrix, reference(IDENTITY_ROTATION));

        assertEquals(-1.0, free.getScale()[0], ERROR);
        assertArrayEquals(new double[]{1.0, -1.0, 1.0}, result.getScale(), ERROR);
        assertSameRotation(IDENTITY_ROTATION, result.getRotation());
        assertArrayEquals(matrix, matrixOf(free), ERROR);
    }

    /**
     * A mirrored matrix with a scale of 0 is exact.
     */
    @Test
    void decompose_whenMirroredWithZeroScale_isExact() {
        final var matrix = compose(TRANSLATION, IDENTITY_ROTATION, new double[]{-1.0, 1.0, 0.0});

        final var result = GLTFTransforms.decompose(matrix, null);

        assertTrue(result.isExact());
        assertArrayEquals(matrix, matrixOf(result), ERROR);
    }

    /**
     * Columns that are parallel cannot be written.
     */
    @Test
    void decompose_whenColumnsAreParallel_isNotExact() {
        final var matrix = compose(TRANSLATION, IDENTITY_ROTATION, new double[]{1.0, 1.0, 1.0});
        matrix[4] = 1.0;
        matrix[5] = 0.0;

        final var result = GLTFTransforms.decompose(matrix, null);

        assertFalse(result.isExact());
        assertEquals(0.0, result.getScale()[1]);
    }

    /**
     * A matrix that is not affine is not exact.
     */
    @Test
    void decompose_whenLastRowIsNotAffine_isNotExact() {
        final var matrix = compose(TRANSLATION, ROTATION, new double[]{1.0, 1.0, 1.0});
        matrix[3] = 1.0;

        assertFalse(GLTFTransforms.decompose(matrix, null).isExact());
    }

    /**
     * Values that are not finite are replaced by 0.
     */
    @Test
    void decompose_whenValuesAreNotFinite_givesFiniteValues() {
        final var matrix = compose(TRANSLATION, ROTATION, new double[]{1.0, 1.0, 1.0});
        matrix[0] = Double.NaN;
        matrix[12] = Double.POSITIVE_INFINITY;

        final var result = GLTFTransforms.decompose(matrix, null);

        assertFalse(result.isExact());
        for (final var value : matrixOf(result)) {
            assertTrue(Double.isFinite(value));
        }
        assertEquals(0.0, result.getTranslation()[0]);
    }

    /**
     * Random transforms are decomposed close to any reference into values that give the same matrix.
     */
    @Test
    void decompose_whenReferenceIsRandom_givesSameMatrix() {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        for (var trial = 0; trial < TRIALS; trial++) {
            final var rotation = random(randomizer, QUATERNION);
            final var matrix = compose(random(randomizer, VECTOR), rotation, random(randomizer, VECTOR));

            final var result = GLTFTransforms.decompose(matrix, reference(random(randomizer, QUATERNION)));
            final var close = GLTFTransforms.decompose(matrix, reference(rotation));

            assertTrue(result.isExact());
            assertArrayEquals(matrix, matrixOf(result), ERROR);
            assertSameRotation(normalized(rotation), close.getRotation());
        }
    }

    /**
     * A matrix is required.
     */
    @Test
    void decompose_whenMatrixIsNotValid_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> GLTFTransforms.decompose(null, null));
        assertThrows(IllegalArgumentException.class, () -> GLTFTransforms.decompose(new double[VECTOR], null));
    }

    /**
     * Getters give copies.
     */
    @Test
    void getTranslation_whenModified_doesNotChangeTransform() {
        final var result = GLTFTransforms.rest(NodeTransform.IDENTITY);

        result.getTranslation()[0] = 1.0;
        result.getRotation()[0] = 0.0;
        result.getScale()[0] = 0.0;

        assertArrayEquals(new double[VECTOR], result.getTranslation());
        assertArrayEquals(IDENTITY_ROTATION, result.getRotation());
        assertArrayEquals(new double[]{1.0, 1.0, 1.0}, result.getScale());
    }

    /**
     * A turn of half a circle stays a rotation, while scales that go through 0 change their sign.
     */
    @Test
    void decompose_whenHalfTurn_keepsRotationUnlessScalesAreSmall() {
        final var turned = new double[]{0.0, 0.0, 0.0, 1.0};
        final var large = compose(new double[VECTOR], turned, new double[]{1.0, 1.0, 1.0});
        final var small = compose(new double[VECTOR], turned, new double[]{0.1, 0.1, 1.0});

        final var rotated = GLTFTransforms.decompose(large, reference(IDENTITY_ROTATION));
        final var mirrored = GLTFTransforms.decompose(small, GLTFTransforms.rest(NodeTransform
                .ofTranslationRotationScale(null, null, new double[]{0.1, 0.1, 1.0})));

        assertSameRotation(turned, rotated.getRotation());
        assertSameRotation(IDENTITY_ROTATION, mirrored.getRotation());
        assertArrayEquals(new double[]{-0.1, -0.1, 1.0}, mirrored.getScale(), ERROR);
    }

    /**
     * Creates a reference transform with a rotation and unit scale.
     *
     * @param rotation the rotation.
     * @return the transform.
     */
    private static GLTFTransforms reference(final double[] rotation) {
        return GLTFTransforms.rest(NodeTransform.ofTranslationRotationScale(null, rotation, null));
    }

    /**
     * Composes a matrix.
     *
     * @param translation translation.
     * @param rotation    rotation.
     * @param scale       scale.
     * @return the matrix.
     */
    private static double[] compose(final double[] translation, final double[] rotation, final double[] scale) {
        final var result = new double[Transform4x4.MATRIX_LENGTH];
        Transform4x4.compose(translation, 0, rotation, 0, scale, 0, result, 0);
        return result;
    }

    /**
     * Gets the matrix of a transform.
     *
     * @param transform the transform.
     * @return the matrix.
     */
    private static double[] matrixOf(final GLTFTransforms transform) {
        final var result = new double[Transform4x4.MATRIX_LENGTH];
        transform.getMatrix(result);
        return result;
    }

    /**
     * Creates random values.
     *
     * @param randomizer generator of values.
     * @param length     number of values.
     * @return the values.
     */
    private static double[] random(final UniformRandomizer randomizer, final int length) {
        final var result = new double[length];
        for (var i = 0; i < length; i++) {
            result[i] = randomizer.nextDouble(-LIMIT, LIMIT);
        }
        return result;
    }

    /**
     * Normalizes a quaternion.
     *
     * @param quaternion the quaternion.
     * @return a unit quaternion.
     */
    private static double[] normalized(final double[] quaternion) {
        var sum = 0.0;
        for (final var value : quaternion) {
            sum += value * value;
        }
        final var result = quaternion.clone();
        for (var i = 0; i < result.length; i++) {
            result[i] /= Math.sqrt(sum);
        }
        return result;
    }

    /**
     * Checks that two unit quaternions are the same rotation.
     *
     * @param expected expected rotation.
     * @param actual   actual rotation.
     */
    private static void assertSameRotation(final double[] expected, final double[] actual) {
        var dot = 0.0;
        for (var i = 0; i < expected.length; i++) {
            dot += expected[i] * actual[i];
        }
        assertEquals(1.0, Math.abs(dot), ERROR);
    }
}
