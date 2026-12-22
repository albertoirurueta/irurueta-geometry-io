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

import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.NotEnoughVerticesException;
import com.irurueta.geometry.Point3D;
import com.irurueta.geometry.Polygon3D;
import com.irurueta.geometry.Triangle3D;
import com.irurueta.geometry.TriangulatorException;
import com.irurueta.geometry.TriangulatorMethod;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link FaceTriangulator}.
 */
class FaceTriangulatorTest {

    /**
     * Maximum allowed error when comparing areas and angles.
     */
    private static final double ABSOLUTE_ERROR = 1e-6;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of triangles of a triangulated quad.
     */
    private static final int QUAD_TRIANGLES = 2;

    /**
     * Number of vertices of an L-shaped hexagon, a convex hexagon and a concave hexagon.
     */
    private static final int HEXAGON_VERTICES = 6;

    /**
     * Number of vertices of the star-shaped decagon.
     */
    private static final int DECAGON_VERTICES = 10;

    /**
     * Index of the reflex vertex of {@link #CONCAVE_QUAD}.
     */
    private static final int REFLEX_VERTEX = 2;

    /**
     * Number of vertices of a face that is too large for ear clipping.
     */
    private static final int LARGE_VERTICES = FaceTriangulator.MAX_EAR_CLIPPING_VERTICES + 2;

    /**
     * Number of vertices of a face that is too large for any method of the geometry library.
     */
    private static final int HUGE_VERTICES = 100_000;

    /**
     * Maximum time in seconds to triangulate a face with {@link #HUGE_VERTICES} vertices. Ear clipping would need
     * days.
     */
    private static final int MAX_SECONDS = 10;

    /**
     * Outer radius of the star-shaped faces.
     */
    private static final double OUTER_RADIUS = 10.0;

    /**
     * Inner radius of the star-shaped faces.
     */
    private static final double INNER_RADIUS = 5.0;

    /**
     * Maximum relative error of the area of large faces.
     */
    private static final double RELATIVE_ERROR = 1e-9;

    /**
     * Area of {@link #L_HEXAGON}.
     */
    private static final double L_HEXAGON_AREA = 3.0;

    /**
     * Area of {@link #SQUARE}.
     */
    private static final double SQUARE_AREA = 4.0;

    /**
     * Area of {@link #CONCAVE_QUAD}.
     */
    private static final double CONCAVE_QUAD_AREA = 4.0;

    /**
     * Area of {@link #CONVEX_HEXAGON}.
     */
    private static final double CONVEX_HEXAGON_AREA = 10.2;

    /**
     * Area of {@link #CONCAVE_HEXAGON}.
     */
    private static final double CONCAVE_HEXAGON_AREA = 5.0;

    /**
     * Vertices of a triangle.
     */
    private static final double[][] TRIANGLE = {{0.0, 0.0}, {1.0, 0.0}, {0.0, 1.0}};

    /**
     * Vertices of a square.
     */
    private static final double[][] SQUARE = {{0.0, 0.0}, {2.0, 0.0}, {2.0, 2.0}, {0.0, 2.0}};

    /**
     * Vertices of a convex quad whose diagonals give different smallest angles.
     */
    private static final double[][] CONVEX_QUAD = {{0.0, 0.0}, {4.0, 0.0}, {5.0, 1.0}, {0.0, 1.0}};

    /**
     * Vertices of a concave quad, being the third vertex the reflex one.
     */
    private static final double[][] CONCAVE_QUAD = {{0.0, 0.0}, {4.0, 0.0}, {1.0, 1.0}, {0.0, 4.0}};

    /**
     * Vertices of a convex hexagon.
     */
    private static final double[][] CONVEX_HEXAGON = {
            {2.0, 0.0}, {1.0, 1.7}, {-1.0, 1.7}, {-2.0, 0.0}, {-1.0, -1.7}, {1.0, -1.7}};

    /**
     * Vertices of a concave hexagon having two reflex vertices.
     */
    private static final double[][] CONCAVE_HEXAGON = {
            {0.0, 0.0}, {3.0, 0.0}, {3.0, 3.0}, {2.0, 1.0}, {1.0, 1.0}, {0.0, 3.0}};

    /**
     * Vertices of an L-shaped hexagon.
     */
    private static final double[][] L_HEXAGON = {
            {0.0, 0.0}, {2.0, 0.0}, {2.0, 1.0}, {1.0, 1.0}, {1.0, 2.0}, {0.0, 2.0}};

    /**
     * Vertices of a star-shaped decagon.
     */
    private static final double[][] STAR_DECAGON = {
            {2.0, 0.0}, {0.809017, 0.587785}, {0.618034, 1.902113}, {-0.309017, 0.951057},
            {-1.618034, 1.175571}, {-1.0, 0.0}, {-1.618034, -1.175571}, {-0.309017, -0.951057},
            {0.618034, -1.902113}, {0.809017, -0.587785}};

    /**
     * Vertices of a long and thin convex hexagon.
     */
    private static final double[][] THIN_POLYGON = {
            {0.0, 0.0}, {5.0, -0.2}, {10.0, 0.0}, {10.0, 0.2}, {5.0, 0.4}, {0.0, 0.2}};

    /**
     * Colinear vertices.
     */
    private static final double[][] COLINEAR = {{0.0, 0.0}, {1.0, 0.0}, {2.0, 0.0}};

    /**
     * Square with a side of 2 micro-units, whose area (4e-12) is below any absolute degeneracy threshold.
     */
    private static final double[][] TINY_SQUARE = {{0.0, 0.0}, {2e-6, 0.0}, {2e-6, 2e-6}, {0.0, 2e-6}};

    /**
     * Only two vertices.
     */
    private static final double[][] TWO_VERTICES = {{0.0, 0.0}, {1.0, 0.0}};

    /**
     * Checks that the constructor rejects a null method.
     */
    @Test
    void constructor_whenMethodIsNull_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new FaceTriangulator(null));
    }

    /**
     * Checks that the method given to the constructor is returned.
     *
     * @param method triangulation method.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void getMethod_whenCreatedWithMethod_returnsThatMethod(final TriangulatorMethod method) {
        final var triangulator = new FaceTriangulator(method);

        assertEquals(method, triangulator.getMethod());
    }

    /**
     * Checks that an L-shaped concave hexagon gives n - 2 triangles covering its area.
     *
     * @param method triangulation method.
     * @throws TriangulatorException if triangulation fails.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenLShapedHexagon_returnsTrianglesCoveringPolygon(final TriangulatorMethod method)
            throws TriangulatorException {
        assertCoversPolygon(method, L_HEXAGON, HEXAGON_VERTICES - 2, L_HEXAGON_AREA);
    }

    /**
     * Checks that a star-shaped concave decagon gives n - 2 triangles covering its area.
     *
     * @param method triangulation method.
     * @throws TriangulatorException     if triangulation fails.
     * @throws NotEnoughVerticesException if the polygon cannot be created.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenStarShapedDecagon_returnsTrianglesCoveringPolygon(final TriangulatorMethod method)
            throws TriangulatorException, NotEnoughVerticesException {
        final var expectedArea = new Polygon3D(toPoints(STAR_DECAGON)).getArea();

        assertCoversPolygon(method, STAR_DECAGON, DECAGON_VERTICES - 2, expectedArea);
    }

    /**
     * Checks that every edge of a concave face appears in some triangle and every index is in range.
     *
     * @param method triangulation method.
     * @throws TriangulatorException if triangulation fails.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenConcaveFace_preservesBoundary(final TriangulatorMethod method)
            throws TriangulatorException {
        for (final var data : List.of(L_HEXAGON, STAR_DECAGON)) {
            final var triangles = new FaceTriangulator(method).triangulate(toPoints(data));

            for (final var triangle : triangles) {
                for (final var index : triangle) {
                    assertTrue(index >= 0 && index < data.length);
                }
            }
            for (var i = 0; i < data.length; i++) {
                assertTrue(containsEdge(triangles, i, (i + 1) % data.length));
            }
        }
    }

    /**
     * Checks that the automatic method returns the only triangle of a triangular face.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenAutomaticAndTriangle_returnsSingleTriangle() throws TriangulatorException {
        final var triangles = new FaceTriangulator(TriangulatorMethod.AUTOMATIC_TRIANGULATOR)
                .triangulate(toPoints(TRIANGLE));

        assertEquals(1, triangles.size());
        assertEquals(TRIANGLE_VERTICES, triangles.getFirst().length);
        assertEquals(0, triangles.getFirst()[0]);
        assertEquals(1, triangles.getFirst()[1]);
        assertEquals(2, triangles.getFirst()[2]);
    }

    /**
     * Checks that the automatic method splits a convex quad with the diagonal maximising the smallest angle.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenAutomaticAndConvexQuad_usesDiagonalMaximisingSmallestAngle() throws TriangulatorException {
        final var points = toPoints(CONVEX_QUAD);
        final var triangles = new FaceTriangulator(TriangulatorMethod.AUTOMATIC_TRIANGULATOR).triangulate(points);

        assertEquals(QUAD_TRIANGLES, triangles.size());
        final var result = smallestAngle(points, triangles);
        final var diagonal02 = smallestAngle(points, List.of(new int[]{0, 1, 2}, new int[]{0, 2, 3}));
        final var diagonal13 = smallestAngle(points, List.of(new int[]{0, 1, 3}, new int[]{1, 2, 3}));
        assertTrue(result >= diagonal02 - ABSOLUTE_ERROR);
        assertTrue(result >= diagonal13 - ABSOLUTE_ERROR);
    }

    /**
     * Checks that the automatic method covers a square with two triangles.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenAutomaticAndSquare_returnsTwoTrianglesCoveringPolygon() throws TriangulatorException {
        assertCoversPolygon(TriangulatorMethod.AUTOMATIC_TRIANGULATOR, SQUARE, QUAD_TRIANGLES, SQUARE_AREA);
    }

    /**
     * Checks that the automatic method splits a concave quad through its reflex vertex.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenAutomaticAndConcaveQuad_diagonalGoesThroughReflexVertex() throws TriangulatorException {
        final var triangles = assertCoversPolygon(TriangulatorMethod.AUTOMATIC_TRIANGULATOR, CONCAVE_QUAD,
                QUAD_TRIANGLES, CONCAVE_QUAD_AREA);

        for (final var triangle : triangles) {
            assertTrue(contains(triangle, REFLEX_VERTEX));
        }
    }

    /**
     * Checks that the automatic method covers a convex hexagon.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenAutomaticAndConvexHexagon_returnsTrianglesCoveringPolygon() throws TriangulatorException {
        assertCoversPolygon(TriangulatorMethod.AUTOMATIC_TRIANGULATOR, CONVEX_HEXAGON, HEXAGON_VERTICES - 2,
                CONVEX_HEXAGON_AREA);
    }

    /**
     * Checks that the automatic method covers a concave hexagon.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenAutomaticAndConcaveHexagon_returnsTrianglesCoveringPolygon() throws TriangulatorException {
        assertCoversPolygon(TriangulatorMethod.AUTOMATIC_TRIANGULATOR, CONCAVE_HEXAGON, HEXAGON_VERTICES - 2,
                CONCAVE_HEXAGON_AREA);
    }

    /**
     * Checks that Delaunay and automatic results on a long thin convex polygon are not worse than Van Gogh.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenThinConvexPolygon_delaunayIsNotWorseThanVanGogh() throws TriangulatorException {
        final var points = toPoints(THIN_POLYGON);
        final var vanGogh = smallestAngle(points,
                new FaceTriangulator(TriangulatorMethod.VAN_GOGH_TRIANGULATOR).triangulate(points));
        final var delaunay = smallestAngle(points,
                new FaceTriangulator(TriangulatorMethod.DELAUNAY_TRIANGULATOR).triangulate(points));
        final var automatic = smallestAngle(points,
                new FaceTriangulator(TriangulatorMethod.AUTOMATIC_TRIANGULATOR).triangulate(points));

        assertTrue(delaunay >= vanGogh - ABSOLUTE_ERROR);
        assertTrue(automatic >= vanGogh - ABSOLUTE_ERROR);
    }

    /**
     * Checks that colinear vertices cannot be triangulated.
     *
     * @param method triangulation method.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenColinearVertices_throwsTriangulatorException(final TriangulatorMethod method) {
        final var triangulator = new FaceTriangulator(method);
        final var points = toPoints(COLINEAR);

        assertThrows(TriangulatorException.class, () -> triangulator.triangulate(points));
    }

    /**
     * Checks that this class adds no scale-dependent check of its own, so tiny valid faces are triangulated.
     * Only the methods whose geometry implementation is scale-independent are checked: the ear clipping based ones
     * still use an absolute tolerance in irurueta-geometry and reject this face (irurueta-geometry#111).
     *
     * @param method triangulation method.
     * @throws TriangulatorException if triangulation fails.
     */
    @ParameterizedTest
    @EnumSource(value = TriangulatorMethod.class, names = {"DELAUNAY_TRIANGULATOR", "AUTOMATIC_TRIANGULATOR"})
    void triangulate_whenTinyValidFace_returnsTriangles(final TriangulatorMethod method)
            throws TriangulatorException {
        final var triangles = new FaceTriangulator(method).triangulate(toPoints(TINY_SQUARE));

        assertEquals(QUAD_TRIANGLES, triangles.size());
    }

    /**
     * Checks that a null vertex cannot be triangulated.
     *
     * @param method triangulation method.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenVertexIsNull_throwsTriangulatorException(final TriangulatorMethod method) {
        final var triangulator = new FaceTriangulator(method);
        final var points = toPoints(TRIANGLE);
        points.set(1, null);

        assertThrows(TriangulatorException.class, () -> triangulator.triangulate(points));
    }

    /**
     * Checks that fewer than 3 vertices cannot be triangulated.
     *
     * @param method triangulation method.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenFewerThanThreeVertices_throwsTriangulatorException(final TriangulatorMethod method) {
        final var triangulator = new FaceTriangulator(method);
        final var points = toPoints(TWO_VERTICES);

        assertThrows(TriangulatorException.class, () -> triangulator.triangulate(points));
    }

    /**
     * Checks that a concave face with one star tip more than the limit of ear clipping is still covered exactly.
     *
     * @param method triangulation method.
     * @throws TriangulatorException if triangulation fails.
     */
    @ParameterizedTest
    @EnumSource(value = TriangulatorMethod.class, names = {"VAN_GOGH_TRIANGULATOR",
            "CONSTRAINED_DELAUNAY_TRIANGULATOR", "AUTOMATIC_TRIANGULATOR"})
    void triangulate_whenConcaveFaceAboveEarClippingLimit_returnsTrianglesCoveringPolygon(
            final TriangulatorMethod method) throws TriangulatorException {
        final var data = star(LARGE_VERTICES);
        final var expectedArea = LARGE_VERTICES * OUTER_RADIUS * INNER_RADIUS
                * Math.sin(2.0 * Math.PI / LARGE_VERTICES) / 2.0;

        final var triangles = new FaceTriangulator(method).triangulate(toPoints(data));

        assertEquals(LARGE_VERTICES - 2, triangles.size());
        assertEquals(expectedArea, area(data, triangles), expectedArea * RELATIVE_ERROR);
    }

    /**
     * Checks that the triangulator of large faces can be used again, and that the method does not change.
     *
     * @throws TriangulatorException if triangulation fails.
     */
    @Test
    void triangulate_whenSeveralFacesAboveEarClippingLimit_returnsSameTriangles() throws TriangulatorException {
        final var triangulator = new FaceTriangulator(TriangulatorMethod.VAN_GOGH_TRIANGULATOR);
        final var points = toPoints(star(LARGE_VERTICES));

        final var first = triangulator.triangulate(points);
        final var second = triangulator.triangulate(points);

        assertArrayEquals(first.toArray(), second.toArray());
        assertEquals(TriangulatorMethod.VAN_GOGH_TRIANGULATOR, triangulator.getMethod());
    }

    /**
     * Checks that a huge concave face becomes a fan in a short time with every method.
     *
     * @param method triangulation method.
     */
    @ParameterizedTest
    @EnumSource(TriangulatorMethod.class)
    void triangulate_whenHugeConcaveFace_returnsFanQuickly(final TriangulatorMethod method) {
        final var points = toPoints(star(HUGE_VERTICES));

        final var triangles = assertTimeoutPreemptively(Duration.ofSeconds(MAX_SECONDS),
                () -> new FaceTriangulator(method).triangulate(points));

        assertEquals(HUGE_VERTICES - 2, triangles.size());
        for (var i = 0; i < triangles.size(); i++) {
            assertArrayEquals(new int[]{0, i + 1, i + 2}, triangles.get(i));
        }
    }

    /**
     * Checks that a huge face without area cannot be triangulated.
     */
    @Test
    void triangulate_whenHugeColinearFace_throwsTriangulatorException() {
        final var data = new double[HUGE_VERTICES][];
        for (var i = 0; i < HUGE_VERTICES; i++) {
            data[i] = new double[]{i, 0.0};
        }
        final var triangulator = new FaceTriangulator(TriangulatorMethod.VAN_GOGH_TRIANGULATOR);
        final var points = toPoints(data);

        assertThrows(TriangulatorException.class, () -> triangulator.triangulate(points));
    }

    /**
     * Checks that a huge face with a coordinate that is not finite cannot be triangulated.
     */
    @Test
    void triangulate_whenHugeFaceWithNaN_throwsTriangulatorException() {
        final var data = star(HUGE_VERTICES);
        data[1][0] = Double.NaN;
        final var triangulator = new FaceTriangulator(TriangulatorMethod.VAN_GOGH_TRIANGULATOR);
        final var points = toPoints(data);

        assertThrows(TriangulatorException.class, () -> triangulator.triangulate(points));
    }

    /**
     * Triangulates a polygon and checks the number of triangles and the covered area.
     *
     * @param method        triangulation method.
     * @param data          polygon vertices.
     * @param expectedCount expected number of triangles.
     * @param expectedArea  expected polygon area.
     * @return indices of the resulting triangles.
     * @throws TriangulatorException if triangulation fails.
     */
    private static List<int[]> assertCoversPolygon(final TriangulatorMethod method, final double[][] data,
                                                   final int expectedCount, final double expectedArea)
            throws TriangulatorException {
        final var points = toPoints(data);
        final var triangles = new FaceTriangulator(method).triangulate(points);

        assertEquals(expectedCount, triangles.size());
        var area = 0.0;
        for (final var triangle : triangles) {
            area += Triangle3D.area(points.get(triangle[0]), points.get(triangle[1]), points.get(triangle[2]));
        }
        assertEquals(expectedArea, area, ABSOLUTE_ERROR);
        return triangles;
    }

    /**
     * Gets the smallest angle among the given triangles.
     *
     * @param points    vertices.
     * @param triangles triangle indices.
     * @return smallest angle.
     */
    private static double smallestAngle(final List<Point3D> points, final List<int[]> triangles) {
        var result = Double.MAX_VALUE;
        for (final var triangle : triangles) {
            final var angle = Triangle3D.smallestAngle(points.get(triangle[0]), points.get(triangle[1]),
                    points.get(triangle[2]));
            result = Math.min(result, angle);
        }
        return result;
    }

    /**
     * Checks whether any triangle contains the edge between two vertices.
     *
     * @param triangles triangle indices.
     * @param a         first vertex index.
     * @param b         second vertex index.
     * @return true if some triangle contains both indices.
     */
    private static boolean containsEdge(final List<int[]> triangles, final int a, final int b) {
        return triangles.stream().anyMatch(triangle -> contains(triangle, a) && contains(triangle, b));
    }

    /**
     * Checks whether a triangle uses a vertex.
     *
     * @param triangle triangle indices.
     * @param index    vertex index.
     * @return true if the triangle uses the vertex.
     */
    private static boolean contains(final int[] triangle, final int index) {
        return triangle[0] == index || triangle[1] == index || triangle[2] == index;
    }

    /**
     * Converts planar coordinates into 3D points laying on plane z = 0.
     *
     * @param data x and y coordinates.
     * @return modifiable list of points.
     */
    private static List<Point3D> toPoints(final double[][] data) {
        final var result = new ArrayList<Point3D>();
        for (final var coordinates : data) {
            result.add(new InhomogeneousPoint3D(coordinates[0], coordinates[1], 0.0));
        }
        return result;
    }

    /**
     * Creates a star-shaped concave polygon.
     *
     * @param count number of vertices, which must be even.
     * @return coordinates of the vertices.
     */
    private static double[][] star(final int count) {
        final var result = new double[count][];
        for (var i = 0; i < count; i++) {
            final var angle = 2.0 * Math.PI * i / count;
            final var radius = i % 2 == 0 ? OUTER_RADIUS : INNER_RADIUS;
            result[i] = new double[]{radius * Math.cos(angle), radius * Math.sin(angle)};
        }
        return result;
    }

    /**
     * Computes the sum of the areas of some triangles.
     *
     * @param data      coordinates of the vertices.
     * @param triangles indices of the triangles.
     * @return sum of the areas.
     */
    private static double area(final double[][] data, final List<int[]> triangles) {
        var result = 0.0;
        for (final var triangle : triangles) {
            final var a = data[triangle[0]];
            final var b = data[triangle[1]];
            final var c = data[triangle[2]];
            result += Math.abs((b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0])) / 2.0;
        }
        return result;
    }
}
