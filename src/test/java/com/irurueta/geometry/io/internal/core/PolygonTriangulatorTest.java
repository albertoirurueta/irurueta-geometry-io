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

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link PolygonTriangulator}.
 */
class PolygonTriangulatorTest {

    /**
     * Seed of the randomised tests.
     */
    private static final long SEED = 20260101L;

    /**
     * Maximum allowed error when comparing areas.
     */
    private static final double ABSOLUTE_ERROR = 1e-4;

    /**
     * Number of random convex polygons.
     */
    private static final int RANDOM_POLYGONS = 200;

    /**
     * Minimum number of corners of random polygons.
     */
    private static final int MIN_RANDOM_CORNERS = 4;

    /**
     * Maximum number of corners of random polygons.
     */
    private static final int MAX_RANDOM_CORNERS = 40;

    /**
     * Number of corners of a quad.
     */
    private static final int QUAD = 4;

    /**
     * Number of corners of the L-shaped polygon.
     */
    private static final int L_SHAPE_CORNERS = 6;

    /**
     * Area of the L-shaped polygon.
     */
    private static final double L_SHAPE_AREA = 3.0;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Number of corners of a pentagon.
     */
    private static final int PENTAGON = 5;

    /**
     * Number of triangles of a pentagon.
     */
    private static final int PENTAGON_TRIANGLES = 3;

    /**
     * Number of indices of two triangles.
     */
    private static final int SIX_INDICES = 6;

    /**
     * Number of indices of three triangles (also number of coordinates of a triangle).
     */
    private static final int NINE_INDICES = 9;

    /**
     * Number of coordinates of a quad.
     */
    private static final int TWELVE_COORDS = 12;

    /**
     * Area factor of the L shape in the rotated plane.
     */
    private static final double ROTATED_AREA_FACTOR = Math.sqrt(3.0);

    /**
     * Number of corners of a polygon far above the limit of concave triangulation.
     */
    private static final int HUGE_CORNERS = 100000;

    /**
     * Radius of the outer corners of a star.
     */
    private static final double STAR_OUTER_RADIUS = 10.0;

    /**
     * Radius of the inner corners of a star.
     */
    private static final double STAR_INNER_RADIUS = 5.0;

    /**
     * Maximum time to triangulate a huge polygon.
     */
    private static final Duration TIMEOUT = Duration.ofSeconds(10);

    /**
     * Planar L shape (counter-clockwise on the xy plane), as x, y pairs.
     */
    private static final double[][] L_SHAPE = {{0, 0}, {2, 0}, {2, 1}, {1, 1}, {1, 2}, {0, 2}};

    /**
     * Checks that a triangle is returned as it is.
     */
    @Test
    void triangulate_whenTriangle_returnsSameTriangle() {
        final var coords = new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0};
        final var result = new int[TRIANGLE_CORNERS];

        assertEquals(1, new PolygonTriangulator().triangulate(coords, TRIANGLE_CORNERS, result));
        assertArrayEquals(new int[]{0, 1, 2}, result);
    }

    /**
     * Checks that a convex quad becomes a fan.
     */
    @Test
    void triangulate_whenConvexQuad_returnsFan() {
        final var coords = new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};
        final var result = new int[SIX_INDICES];

        assertEquals(2, new PolygonTriangulator().triangulate(coords, QUAD, result));
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, result);
    }

    /**
     * Checks that a concave quad is split into two triangles that cover it with its winding.
     */
    @Test
    void triangulate_whenConcaveQuad_returnsTrianglesCoveringPolygon() {
        // arrowhead, area = 1
        final var coords = new float[]{0, 0, 0, 2, 1, 0, 0, 2, 0, 1, 1, 0};
        final var result = new int[SIX_INDICES];

        assertEquals(2, new PolygonTriangulator().triangulate(coords, QUAD, result));
        assertCovers(coords, result, 2, 1.0);
    }

    /**
     * Checks the L shape in the xy, xz, yz and a rotated plane, with both windings.
     */
    @Test
    void triangulate_whenLShapeInSeveralPlanes_returnsTrianglesCoveringPolygon() {
        for (var plane = 0; plane < QUAD; plane++) {
            for (final var reversed : new boolean[]{false, true}) {
                final var coords = lShape(plane, reversed);
                final var result = new int[(L_SHAPE_CORNERS - 2) * 3];

                assertEquals(L_SHAPE_CORNERS - 2,
                        new PolygonTriangulator().triangulate(coords, L_SHAPE_CORNERS, result));
                final var area = plane == QUAD - 1 ? L_SHAPE_AREA * ROTATED_AREA_FACTOR : L_SHAPE_AREA;
                assertCovers(coords, result, L_SHAPE_CORNERS - 2, area);
            }
        }
    }

    /**
     * Checks that collinear corners still give a fan of n - 2 triangles.
     */
    @Test
    void triangulate_whenCollinearCorners_returnsFan() {
        final var coords = new float[]{0, 0, 0, 1, 0, 0, 2, 0, 0, 2, 2, 0, 0, 2, 0};
        final var result = new int[NINE_INDICES];

        assertEquals(PENTAGON_TRIANGLES, new PolygonTriangulator().triangulate(coords, PENTAGON, result));
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3, 0, 3, 4}, result);
    }

    /**
     * Checks that repeated corners do not break the triangulation.
     */
    @Test
    void triangulate_whenRepeatedCorners_returnsExpectedNumberOfTriangles() {
        final var coords = new float[]{0, 0, 0, 1, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};
        final var result = new int[NINE_INDICES];

        assertEquals(PENTAGON_TRIANGLES, new PolygonTriangulator().triangulate(coords, PENTAGON, result));
        for (final var index : result) {
            assertTrue(index >= 0 && index < PENTAGON);
        }
    }

    /**
     * Checks that a polygon of zero area gives a fan.
     */
    @Test
    void triangulate_whenZeroArea_returnsFan() {
        final var coords = new float[]{0, 0, 0, 1, 1, 1, 2, 2, 2, 3, 3, 3};
        final var result = new int[SIX_INDICES];

        assertEquals(2, new PolygonTriangulator().triangulate(coords, QUAD, result));
        assertArrayEquals(new int[]{0, 1, 2, 0, 2, 3}, result);
    }

    /**
     * Checks that a clockwise convex polygon keeps its winding.
     */
    @Test
    void triangulate_whenClockwiseConvexPolygon_keepsWinding() {
        final var coords = new float[]{0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0, 0};
        final var result = new int[SIX_INDICES];

        assertEquals(2, new PolygonTriangulator().triangulate(coords, QUAD, result));
        assertCovers(coords, result, 2, 1.0);
    }

    /**
     * Checks random convex polygons on random planes.
     */
    @Test
    void triangulate_whenRandomConvexPolygons_returnsFanCoveringPolygon() {
        final var random = new Random(SEED);
        final var triangulator = new PolygonTriangulator();
        for (var k = 0; k < RANDOM_POLYGONS; k++) {
            final var corners = MIN_RANDOM_CORNERS + random.nextInt(MAX_RANDOM_CORNERS - MIN_RANDOM_CORNERS);
            final var radius = 1.0 + random.nextDouble() * 10.0;
            final var ox = random.nextDouble() * 10.0;
            final var oy = random.nextDouble() * 10.0;
            final var oz = random.nextDouble() * 10.0;
            // random orthonormal-ish frame from a rotation about two axes
            final var a = random.nextDouble() * Math.PI;
            final var b = random.nextDouble() * Math.PI;
            final var coords = new float[corners * 3];
            final var step = 2.0 * Math.PI / corners;
            for (var i = 0; i < corners; i++) {
                final var angle = i * step;
                final var x = radius * Math.cos(angle);
                final var y = radius * Math.sin(angle);
                // rotate about x by a then about y by b
                final var y1 = y * Math.cos(a);
                final var z1 = y * Math.sin(a);
                final var x2 = x * Math.cos(b) + z1 * Math.sin(b);
                final var z2 = -x * Math.sin(b) + z1 * Math.cos(b);
                coords[3 * i] = (float) (ox + x2);
                coords[3 * i + 1] = (float) (oy + y1);
                coords[3 * i + 2] = (float) (oz + z2);
            }
            final var area = 0.5 * corners * radius * radius * Math.sin(step);
            final var result = new int[(corners - 2) * 3];

            assertEquals(corners - 2, triangulator.triangulate(coords, corners, result));
            assertEquals(corners - 2, fanCount(result));
            assertEquals(area, sumArea(coords, result, corners - 2), area * 1e-3);
        }
    }

    /**
     * Checks that a huge concave polygon becomes a fan without reaching the ear clipping.
     */
    @Test
    void triangulate_whenConcavePolygonAboveLimit_returnsFanQuickly() {
        final var coords = star(HUGE_CORNERS);
        final var result = new int[(HUGE_CORNERS - 2) * TRIANGLE_CORNERS];

        final int triangles = assertTimeoutPreemptively(TIMEOUT,
                () -> new PolygonTriangulator().triangulate(coords, HUGE_CORNERS, result));

        assertEquals(HUGE_CORNERS - 2, triangles);
        assertEquals(HUGE_CORNERS - 2, fanCount(result));
    }

    /**
     * Checks that a concave polygon at the limit is still triangulated as a concave one.
     */
    @Test
    void triangulate_whenConcavePolygonAtLimit_returnsTrianglesCoveringPolygon() {
        final var corners = PolygonTriangulator.MAX_CONCAVE_CORNERS;
        final var coords = star(corners);
        final var result = new int[(corners - 2) * TRIANGLE_CORNERS];

        assertEquals(corners - 2, new PolygonTriangulator().triangulate(coords, corners, result));

        assertTrue(fanCount(result) < corners - 2);
        assertCovers(coords, result, corners - 2, starArea(corners));
    }

    /**
     * Checks that fewer than 3 corners are rejected.
     */
    @Test
    void triangulate_whenFewCorners_throwsIllegalArgumentException() {
        final var triangulator = new PolygonTriangulator();
        final var coords = new float[SIX_INDICES];
        final var result = new int[TRIANGLE_CORNERS];

        assertThrows(IllegalArgumentException.class, () -> triangulator.triangulate(coords, 2, result));
    }

    /**
     * Checks that arrays that are too short are rejected.
     */
    @Test
    void triangulate_whenArraysTooShort_throwsIllegalArgumentException() {
        final var triangulator = new PolygonTriangulator();
        final var coords = new float[TWELVE_COORDS];
        final var shortResult = new int[TRIANGLE_CORNERS];
        final var result = new int[SIX_INDICES];

        assertThrows(IllegalArgumentException.class, () -> triangulator.triangulate(coords, QUAD, shortResult));
        final var shortCoords = new float[NINE_INDICES];
        assertThrows(IllegalArgumentException.class, () -> triangulator.triangulate(shortCoords, QUAD, result));
    }

    /**
     * Builds the L shape in a plane.
     *
     * @param plane    0 xy, 1 xz, 2 yz, 3 tilted.
     * @param reversed true to reverse the corner order.
     * @return coordinates.
     */
    private static float[] lShape(final int plane, final boolean reversed) {
        final var coords = new float[L_SHAPE_CORNERS * 3];
        for (var i = 0; i < L_SHAPE_CORNERS; i++) {
            final var src = L_SHAPE[reversed ? L_SHAPE_CORNERS - 1 - i : i];
            final var u = (float) src[0];
            final var v = (float) src[1];
            switch (plane) {
                case 0 -> set(coords, i, u, v, 0.0f);
                case 1 -> set(coords, i, u, 0.0f, v);
                case 2 -> set(coords, i, 0.0f, u, v);
                default -> set(coords, i, u, v, u + v);
            }
        }
        return coords;
    }

    /**
     * Builds a star shaped (concave) polygon on the xy plane, alternating outer and inner corners.
     *
     * @param corners even number of corners.
     * @return coordinates.
     */
    private static float[] star(final int corners) {
        final var coords = new float[corners * 3];
        for (var i = 0; i < corners; i++) {
            final var angle = 2.0 * Math.PI * i / corners;
            final var radius = i % 2 == 0 ? STAR_OUTER_RADIUS : STAR_INNER_RADIUS;
            set(coords, i, (float) (radius * Math.cos(angle)), (float) (radius * Math.sin(angle)), 0.0f);
        }
        return coords;
    }

    /**
     * Area of a star shaped polygon.
     *
     * @param corners even number of corners.
     * @return area.
     */
    private static double starArea(final int corners) {
        return 0.5 * corners * STAR_OUTER_RADIUS * STAR_INNER_RADIUS * Math.sin(2.0 * Math.PI / corners);
    }

    /**
     * Sets a corner.
     *
     * @param coords array.
     * @param i      corner.
     * @param x      x.
     * @param y      y.
     * @param z      z.
     */
    private static void set(final float[] coords, final int i, final float x, final float y, final float z) {
        coords[3 * i] = x;
        coords[3 * i + 1] = y;
        coords[3 * i + 2] = z;
    }

    /**
     * Asserts that the triangles have the expected total area, all with the same orientation as the polygon.
     * The area is the unsigned one of the polygon; a total of areas equal to it with every triangle on the side of
     * the polygon means that triangles do not overlap or fall outside.
     *
     * @param coords    corners.
     * @param result    triangle indices.
     * @param triangles number of triangles.
     * @param area      expected area.
     */
    private static void assertCovers(final float[] coords, final int[] result, final int triangles,
                                     final double area) {
        // signed area vector of the whole polygon from its corners (Newell), used as the reference side
        final var corners = coords.length / 3;
        var nx = 0.0;
        var ny = 0.0;
        var nz = 0.0;
        for (var i = 0; i < corners; i++) {
            final var a = 3 * i;
            final var b = 3 * ((i + 1) % corners);
            nx += ((double) coords[a + 1] - coords[b + 1]) * ((double) coords[a + 2] + coords[b + 2]);
            ny += ((double) coords[a + 2] - coords[b + 2]) * ((double) coords[a] + coords[b]);
            nz += ((double) coords[a] - coords[b]) * ((double) coords[a + 1] + coords[b + 1]);
        }
        var total = 0.0;
        for (var t = 0; t < triangles; t++) {
            final var v = triangleVector(coords, result, t);
            final var dot = v[0] * nx + v[1] * ny + v[2] * nz;
            assertTrue(dot > 0.0, "triangle " + t + " has the wrong winding");
            total += 0.5 * Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        }
        assertEquals(area, total, ABSOLUTE_ERROR);
        assertEquals(area, 0.5 * Math.sqrt(nx * nx + ny * ny + nz * nz), ABSOLUTE_ERROR);
    }

    /**
     * Sum of the areas of the triangles.
     *
     * @param coords    corners.
     * @param result    triangle indices.
     * @param triangles number of triangles.
     * @return total area.
     */
    private static double sumArea(final float[] coords, final int[] result, final int triangles) {
        var total = 0.0;
        for (var t = 0; t < triangles; t++) {
            final var v = triangleVector(coords, result, t);
            total += 0.5 * Math.sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        }
        return total;
    }

    /**
     * Number of triangles that follow the fan pattern around corner 0.
     *
     * @param result triangle indices.
     * @return number of fan triangles.
     */
    private static int fanCount(final int[] result) {
        var count = 0;
        for (var t = 0; t < result.length / 3; t++) {
            if (result[3 * t] == 0 && result[3 * t + 1] == t + 1 && result[3 * t + 2] == t + 2) {
                count++;
            }
        }
        return count;
    }

    /**
     * Cross product of the edges of a triangle.
     *
     * @param coords corners.
     * @param result triangle indices.
     * @param t      triangle.
     * @return vector whose length is twice the area.
     */
    private static double[] triangleVector(final float[] coords, final int[] result, final int t) {
        final var a = 3 * result[3 * t];
        final var b = 3 * result[3 * t + 1];
        final var c = 3 * result[3 * t + 2];
        final var e1x = (double) coords[b] - coords[a];
        final var e1y = (double) coords[b + 1] - coords[a + 1];
        final var e1z = (double) coords[b + 2] - coords[a + 2];
        final var e2x = (double) coords[c] - coords[a];
        final var e2y = (double) coords[c + 1] - coords[a + 1];
        final var e2z = (double) coords[c + 2] - coords[a + 2];
        return new double[]{e1y * e2z - e1z * e2y, e1z * e2x - e1x * e2z, e1x * e2y - e1y * e2x};
    }
}
