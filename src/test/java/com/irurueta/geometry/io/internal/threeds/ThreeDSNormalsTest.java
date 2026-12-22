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
package com.irurueta.geometry.io.internal.threeds;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.time.Duration;

/**
 * Tests for {@link ThreeDSNormals}.
 */
class ThreeDSNormalsTest {

    /**
     * Tolerance used to compare normals.
     */
    private static final float ABSOLUTE_ERROR = 1e-5f;

    /**
     * Inverse of the square root of 2.
     */
    private static final float INV_SQRT2 = (float) (1.0 / Math.sqrt(2.0));

    /**
     * Number of faces of the fan.
     */
    private static final int MANY_FACES = 20000;

    /**
     * Maximum time allowed to process the fan.
     */
    private static final Duration TIMEOUT = Duration.ofSeconds(20);

    /**
     * First corner of the second face.
     */
    private static final int SECOND_FACE_CORNER = 3;

    /**
     * Second corner of the second face.
     */
    private static final int SECOND_FACE_SECOND_CORNER = 4;

    /**
     * First corner of the third face.
     */
    private static final int THIRD_FACE_CORNER = 6;

    /**
     * First corner of the fourth face.
     */
    private static final int FOURTH_FACE_CORNER = 9;

    /**
     * Number of vertices that share x and, by pairs, y.
     */
    private static final int SAME_XY_VERTICES = 3000;

    /**
     * Inverse of the square root of 3.
     */
    private static final float INV_SQRT3 = (float) (1.0 / Math.sqrt(3.0));

    /**
     * Squared length of the sum of normals of the area weighting test.
     */
    private static final double TWENTY = 20.0;

    /**
     * Float constants of the area weighting test.
     */
    private static final float TWO_FLOAT = 2.0f;

    /**
     * Float constants of the area weighting test.
     */
    private static final float FOUR_FLOAT = 4.0f;

    /**
     * Number of floats of the normals of two faces.
     */
    private static final int TWO_FACES_FLOATS = 18;

    /**
     * Number of floats of the normals of one face.
     */
    private static final int ONE_FACE_FLOATS = 9;

    /**
     * Number of floats of the normals of three faces.
     */
    private static final int THREE_FACES_FLOATS = 27;

    /**
     * Number of floats of the normals of four faces.
     */
    private static final int FOUR_FACES_FLOATS = 36;

    /**
     * Number of vertices of {@link #CORNER_COORDS}.
     */
    private static final int CORNER_VERTICES = 4;

    /**
     * Number of vertices of two triangles with their own vertices.
     */
    private static final int SEAM_VERTICES = 6;

    /**
     * Number of vertices of two copies of {@link #CORNER_COORDS}.
     */
    private static final int DOUBLE_VERTICES = 8;

    /**
     * Number of corners of a triangle and of components of a vector.
     */
    private static final int THREE = 3;

    /**
     * Number of faces in tests with three faces.
     */
    private static final int THREE_FACES = 3;

    /**
     * Number of faces in tests with four faces.
     */
    private static final int FOUR_FACES = 4;

    /**
     * Number of floats of the normals of a face.
     */
    private static final int FACE_FLOATS = 9;

    /**
     * Tolerance used to check that a normal is a unit vector.
     */
    private static final float UNIT_ERROR = 1e-4f;

    /**
     * Two faces sharing vertex 0, with normals +z and +y.
     */
    private static final float[] CORNER_COORDS = {
            0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f
    };

    /**
     * Faces of {@link #CORNER_COORDS}.
     */
    private static final int[] CORNER_FACES = {0, 1, 2, 0, 3, 1};

    /**
     * Checks that a face without groups (null groups) gets its own normal in every corner.
     */
    @Test
    void compute_whenNullGroups_returnsFlatNormals() {
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(CORNER_COORDS, CORNER_VERTICES, CORNER_FACES, null, 2, result);

        for (var c = 0; c < THREE; c++) {
            assertNormal(result, c, 0.0f, 0.0f, 1.0f);
            assertNormal(result, THREE + c, 0.0f, 1.0f, 0.0f);
        }
    }

    /**
     * Checks that groups equal to zero are flat.
     */
    @Test
    void compute_whenZeroMasks_returnsFlatNormals() {
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(CORNER_COORDS, CORNER_VERTICES, CORNER_FACES, new int[]{0, 0}, 2, result);

        assertNormal(result, 0, 0.0f, 0.0f, 1.0f);
        assertNormal(result, SECOND_FACE_CORNER, 0.0f, 1.0f, 0.0f);
    }

    /**
     * Checks that faces in the same group are smoothed at the shared vertex only.
     */
    @Test
    void compute_whenSameGroup_smoothsSharedVertex() {
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(CORNER_COORDS, CORNER_VERTICES, CORNER_FACES, new int[]{1, 1}, 2, result);

        assertNormal(result, 0, 0.0f, INV_SQRT2, INV_SQRT2);
        assertNormal(result, SECOND_FACE_CORNER, 0.0f, INV_SQRT2, INV_SQRT2);
        assertNormal(result, 2, 0.0f, 0.0f, 1.0f);
        assertNormal(result, SECOND_FACE_SECOND_CORNER, 0.0f, 1.0f, 0.0f);
    }

    /**
     * Checks that faces in different groups stay flat.
     */
    @Test
    void compute_whenDifferentGroups_returnsFlatNormals() {
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(CORNER_COORDS, CORNER_VERTICES, CORNER_FACES, new int[]{1, 2}, 2, result);

        assertNormal(result, 0, 0.0f, 0.0f, 1.0f);
        assertNormal(result, SECOND_FACE_CORNER, 0.0f, 1.0f, 0.0f);
    }

    /**
     * Checks that masks overlapping in a single bit are smoothed.
     */
    @Test
    void compute_whenMasksOverlapInOneBit_smoothsSharedVertex() {
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(CORNER_COORDS, CORNER_VERTICES, CORNER_FACES, new int[]{0b011, 0b110}, 2, result);

        assertNormal(result, 0, 0.0f, INV_SQRT2, INV_SQRT2);
        assertNormal(result, SECOND_FACE_CORNER, 0.0f, INV_SQRT2, INV_SQRT2);
    }

    /**
     * Checks that smoothing is not transitive: A and C do not share a group even if B shares one with each.
     */
    @Test
    void compute_whenChainOfGroups_isNotTransitive() {
        // faces around vertex 0: A normal +z, B normal +y, C normal +x
        final var coords = new float[]{
                0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f
        };
        final var faces = new int[]{0, 1, 2, 0, 3, 1, 0, 2, 3};
        final var result = new float[THREE_FACES_FLOATS];
        new ThreeDSNormals().compute(coords, CORNER_VERTICES, faces, new int[]{0b01, 0b11, 0b10}, THREE_FACES, result);

        assertNormal(result, 0, 0.0f, INV_SQRT2, INV_SQRT2);
        assertNormal(result, SECOND_FACE_CORNER, INV_SQRT3, INV_SQRT3, INV_SQRT3);
        assertNormal(result, THIRD_FACE_CORNER, INV_SQRT2, INV_SQRT2, 0.0f);
    }

    /**
     * Checks that vertices at the same position with different indices (texture seam) are smoothed together.
     */
    @Test
    void compute_whenSeamVertices_smoothsThemTogether() {
        final var coords = new float[]{
                0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f
        };
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(coords, SEAM_VERTICES, new int[]{0, 1, 2, 3, 4, 5}, new int[]{1, 1}, 2, result);

        assertNormal(result, 0, 0.0f, INV_SQRT2, INV_SQRT2);
        assertNormal(result, SECOND_FACE_CORNER, 0.0f, INV_SQRT2, INV_SQRT2);
    }

    /**
     * Checks that -0.0f and 0.0f are the same position.
     */
    @Test
    void compute_whenNegativeZero_joinsPositions() {
        final var coords = new float[]{
                -0.0f, -0.0f, -0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f,
                0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 1.0f, 1.0f, 0.0f, 0.0f
        };
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(coords, SEAM_VERTICES, new int[]{0, 1, 2, 3, 4, 5}, new int[]{1, 1}, 2, result);

        assertNormal(result, 0, 0.0f, INV_SQRT2, INV_SQRT2);
    }

    /**
     * Checks that a degenerate face gets (0, 0, 1) and does not change its neighbours.
     */
    @Test
    void compute_whenDegenerateFace_getsDefaultNormalAndKeepsNeighbours() {
        final var coords = new float[]{
                0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 2.0f, 0.0f, 0.0f
        };
        // face 1 is collinear: 0, 1, 3
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(coords, CORNER_VERTICES, new int[]{0, 1, 2, 0, 1, 3}, new int[]{1, 1}, 2, result);

        assertNormal(result, 0, 0.0f, 0.0f, 1.0f);
        assertNormal(result, SECOND_FACE_CORNER, 0.0f, 0.0f, 1.0f);
        assertNormal(result, SECOND_FACE_SECOND_CORNER, 0.0f, 0.0f, 1.0f);
    }

    /**
     * Checks that vertices with equal x and some equal y but different z, which collide in the table, are kept apart.
     */
    @Test
    void compute_whenManyVerticesShareXAndSomeY_keepsThemApart() {
        final var coords = new float[SAME_XY_VERTICES * THREE];
        for (var i = 0; i < SAME_XY_VERTICES; i++) {
            coords[i * THREE + 1] = i % 2;
            coords[i * THREE + 2] = i / 2;
        }
        final var faces = new int[SAME_XY_VERTICES * THREE];
        for (var i = 0; i < faces.length; i++) {
            faces[i] = i % SAME_XY_VERTICES;
        }
        final var result = new float[SAME_XY_VERTICES * FACE_FLOATS];

        new ThreeDSNormals().compute(coords, SAME_XY_VERTICES, faces, null, SAME_XY_VERTICES, result);

        assertNormal(result, 0, 1.0f, 0.0f, 0.0f);
    }

    /**
     * Checks that a face whose normal overflows gets (0, 0, 1).
     */
    @Test
    void compute_whenNormalOverflows_getsDefaultNormal() {
        final var coords = new float[]{
                0.0f, 0.0f, 0.0f, 1e30f, 0.0f, 0.0f, 0.0f, 1e30f, 0.0f
        };
        final var result = new float[ONE_FACE_FLOATS];

        new ThreeDSNormals().compute(coords, THREE, new int[]{0, 1, 2}, null, 1, result);

        assertNormal(result, 0, 0.0f, 0.0f, 1.0f);
    }

    /**
     * Checks that a larger face has more weight.
     */
    @Test
    void compute_whenFacesHaveDifferentArea_weightsByArea() {
        // face 0 has normal +z with area 2 (cross length 4), face 1 normal +y with cross length 1
        final var coords = new float[]{
                0.0f, 0.0f, 0.0f, 2.0f, 0.0f, 0.0f, 0.0f, 2.0f, 0.0f, 0.0f, 0.0f, 1.0f
        };
        final var result = new float[TWO_FACES_FLOATS];
        new ThreeDSNormals().compute(coords, CORNER_VERTICES, new int[]{0, 1, 2, 0, 3, 1}, new int[]{1, 1}, 2, result);

        // sum = (0, 2, 4)
        final var length = (float) Math.sqrt(TWENTY);
        assertNormal(result, 0, 0.0f, TWO_FLOAT / length, FOUR_FLOAT / length);
    }

    /**
     * Checks that an instance can be reused with a smaller and a larger object.
     */
    @Test
    void compute_whenReused_returnsCorrectResults() {
        final var normals = new ThreeDSNormals();
        final var large = new float[TWO_FACES_FLOATS];
        normals.compute(CORNER_COORDS, CORNER_VERTICES, CORNER_FACES, new int[]{1, 1}, 2, large);

        final var small = new float[ONE_FACE_FLOATS];
        normals.compute(CORNER_COORDS, CORNER_VERTICES, new int[]{0, 1, 2}, new int[]{1}, 1, small);
        assertNormal(small, 0, 0.0f, 0.0f, 1.0f);

        final var coords = new float[CORNER_COORDS.length * 2];
        System.arraycopy(CORNER_COORDS, 0, coords, 0, CORNER_COORDS.length);
        System.arraycopy(CORNER_COORDS, 0, coords, CORNER_COORDS.length, CORNER_COORDS.length);
        final var faces = new int[]{0, 1, 2, 0, 3, 1, 4, 5, 6, 4, 7, 5};
        final var larger = new float[FOUR_FACES_FLOATS];
        normals.compute(coords, DOUBLE_VERTICES, faces, new int[]{1, 1, 0, 0}, FOUR_FACES, larger);
        assertNormal(larger, 0, 0.0f, INV_SQRT2, INV_SQRT2);
        assertNormal(larger, THIRD_FACE_CORNER, 0.0f, 0.0f, 1.0f);
        assertNormal(larger, FOURTH_FACE_CORNER, 0.0f, 1.0f, 0.0f);
    }

    /**
     * Checks that a fan of many faces around one vertex finishes quickly with unit normals.
     */
    @Test
    void compute_whenManyFacesShareVertex_finishesWithUnitNormals() {
        final var vertexCount = MANY_FACES + 2;
        final var coords = new float[vertexCount * THREE];
        for (var i = 1; i < vertexCount; i++) {
            final var angle = 2.0 * Math.PI * i / vertexCount;
            coords[i * 3] = (float) Math.cos(angle);
            coords[i * 3 + 1] = (float) Math.sin(angle);
            coords[i * 3 + 2] = 0.1f * (i % THREE);
        }
        final var faces = new int[MANY_FACES * THREE];
        final var groups = new int[MANY_FACES];
        for (var f = 0; f < MANY_FACES; f++) {
            faces[f * 3] = 0;
            faces[f * 3 + 1] = f + 1;
            faces[f * 3 + 2] = f + 2;
            groups[f] = 1 << (f % 2);
        }
        final var result = new float[MANY_FACES * FACE_FLOATS];

        assertTimeoutPreemptively(TIMEOUT, () -> new ThreeDSNormals().compute(coords, vertexCount, faces,
                groups, MANY_FACES, result));

        for (var c = 0; c < MANY_FACES * THREE; c++) {
            final var x = result[c * THREE];
            final var y = result[c * THREE + 1];
            final var z = result[c * THREE + 2];
            assertEquals(1.0f, (float) Math.sqrt(x * x + y * y + z * z), UNIT_ERROR);
        }
    }

    /**
     * Asserts the normal of a corner.
     *
     * @param result array of normals.
     * @param corner index of the corner.
     * @param x      expected x.
     * @param y      expected y.
     * @param z      expected z.
     */
    private static void assertNormal(final float[] result, final int corner, final float x, final float y,
                                     final float z) {
        assertEquals(x, result[corner * THREE], ABSOLUTE_ERROR);
        assertEquals(y, result[corner * THREE + 1], ABSOLUTE_ERROR);
        assertEquals(z, result[corner * THREE + 2], ABSOLUTE_ERROR);
    }
}
