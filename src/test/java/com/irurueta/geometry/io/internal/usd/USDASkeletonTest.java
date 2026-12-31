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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link USDASkeleton}.
 */
class USDASkeletonTest {

    /**
     * Path of the skeleton.
     */
    private static final String PATH = "/root/skeleton";

    /**
     * Number of joints of the unsorted skeleton.
     */
    private static final int JOINTS = 5;

    /**
     * Position of the joint of the foot.
     */
    private static final int FOOT = 3;

    /**
     * Position of the joint without relatives.
     */
    private static final int OTHER = 4;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Position of the translation in X of a matrix in column-major order.
     */
    private static final int TRANSLATION_X = 12;

    /**
     * Translation of the bind transform of the root joint.
     */
    private static final double ROOT_X = 1.0;

    /**
     * Translation of the bind transform of the child joint.
     */
    private static final double CHILD_X = 4.0;

    /**
     * Distance between the diagonal values of a matrix.
     */
    private static final int DIAGONAL_STEP = 5;

    /**
     * Maximum difference between doubles.
     */
    private static final double TOLERANCE = 1e-12;

    /**
     * Joints keep their order, take their parent from their path even when it comes later, and are named after the last
     * segment of their path.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void of_whenParentsComeAfterTheirChildren_sortsThemByDepth() throws GeometryDataException {
        final var skeleton = skeleton(List.of("Hips/Spine/Head", "Hips", "Hips/Spine", "Hips/Leg/Foot", "Other"),
                translations(JOINTS));

        assertEquals(JOINTS, skeleton.size());
        assertEquals(2, skeleton.parent(0));
        assertEquals(USDASkeleton.NO_JOINT, skeleton.parent(1));
        assertEquals(1, skeleton.parent(2));
        // the nearest ancestor that is a joint
        assertEquals(1, skeleton.parent(FOOT));
        assertEquals(USDASkeleton.NO_JOINT, skeleton.parent(OTHER));
        assertArrayEquals(new int[]{1, 2, 0, FOOT, OTHER}, skeleton.parentsFirst());
        assertEquals("Head", skeleton.name(0));
        assertEquals("Hips", skeleton.name(1));
        assertEquals(2, skeleton.indexOf("Hips/Spine"));
        assertEquals(USDASkeleton.NO_JOINT, skeleton.indexOf("Spine"));
    }

    /**
     * Without rest transforms, the local transforms are those that the bind transforms give.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void of_whenNoRestTransforms_takesThemFromTheBindTransforms() throws GeometryDataException {
        final var skeleton = skeleton(List.of("a/b", "a"), translations(CHILD_X, ROOT_X));

        assertEquals(CHILD_X - ROOT_X, skeleton.restTransform(0)[TRANSLATION_X], TOLERANCE);
        assertEquals(ROOT_X, skeleton.restTransform(1)[TRANSLATION_X], TOLERANCE);
        final var inverse = new double[MATRIX_VALUES];
        skeleton.copyInverseBindTransform(0, inverse, 0);
        assertEquals(-CHILD_X, inverse[TRANSLATION_X], TOLERANCE);
    }

    /**
     * Rest transforms are used when they are declared.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void of_whenRestTransforms_usesThem() throws GeometryDataException {
        final var prim = prim();
        prim.put("joints", List.of("a"));
        prim.put("bindTransforms", translations(ROOT_X));
        prim.put("restTransforms", translations(CHILD_X));

        assertEquals(CHILD_X, USDASkeleton.of(prim).restTransform(0)[TRANSLATION_X], TOLERANCE);
    }

    /**
     * A skeleton without joints is empty.
     *
     * @throws GeometryDataException never happens.
     */
    @Test
    void of_whenNoJoints_givesEmptySkeleton() throws GeometryDataException {
        final var skeleton = USDASkeleton.of(prim());

        assertEquals(0, skeleton.size());
        assertEquals(0, skeleton.parentsFirst().length);
    }

    /**
     * Wrong counts, repeated joints and bind transforms without inverse fail.
     */
    @Test
    void of_whenWrongData_throwsGeometryDataException() {
        final var noInverse = new double[MATRIX_VALUES];

        assertTrue(failure(List.of("a"), null, null).contains("Missing bindTransforms"));
        assertTrue(failure(List.of("a"), translations(2), null).contains("bindTransforms must have"));
        assertTrue(failure(List.of("a"), translations(1), translations(2)).contains("restTransforms must have"));
        assertTrue(failure(List.of("a", "a"), translations(2), null).contains("Repeated joint: a"));
        assertTrue(failure(List.of("a"), noInverse, null).contains("has no inverse"));
    }

    /**
     * Reads a skeleton without rest transforms.
     *
     * @param joints paths of the joints.
     * @param bind   bind transforms.
     * @return the skeleton.
     * @throws GeometryDataException if it is wrong.
     */
    private static USDASkeleton skeleton(final List<String> joints, final double[] bind)
            throws GeometryDataException {
        final var prim = prim();
        prim.put("joints", joints);
        prim.put("bindTransforms", bind);
        return USDASkeleton.of(prim);
    }

    /**
     * Reads a wrong skeleton.
     *
     * @param joints paths of the joints.
     * @param bind   bind transforms, or null.
     * @param rest   rest transforms, or null.
     * @return message of the failure.
     */
    private static String failure(final List<String> joints, final double[] bind, final double[] rest) {
        final var prim = prim();
        prim.put("joints", joints);
        if (bind != null) {
            prim.put("bindTransforms", bind);
        }
        if (rest != null) {
            prim.put("restTransforms", rest);
        }
        return assertThrows(GeometryDataException.class, () -> USDASkeleton.of(prim)).getMessage();
    }

    /**
     * Creates a skeleton prim.
     *
     * @return the prim.
     */
    private static USDAPrim prim() {
        return new USDAPrim(USDAPrim.Type.SKELETON, PATH, "skeleton", null,
                new USDATransform(GeometryDataException::new),
                message -> new GeometryDataException(PATH + ": " + message));
    }

    /**
     * Gets identity matrices.
     *
     * @param count number of matrices.
     * @return the values.
     */
    private static double[] translations(final int count) {
        return translations(new double[count]);
    }

    /**
     * Gets translation matrices in X.
     *
     * @param x translation of each matrix.
     * @return the values.
     */
    private static double[] translations(final double... x) {
        final var result = new double[x.length * MATRIX_VALUES];
        for (var i = 0; i < x.length; i++) {
            final var offset = i * MATRIX_VALUES;
            for (var j = 0; j < MATRIX_VALUES; j += DIAGONAL_STEP) {
                result[offset + j] = 1.0;
            }
            result[offset + TRANSLATION_X] = x[i];
        }
        return result;
    }
}
