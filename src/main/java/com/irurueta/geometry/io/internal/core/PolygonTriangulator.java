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

import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.Point3D;
import com.irurueta.geometry.Triangulator3D;
import com.irurueta.geometry.TriangulatorException;
import java.util.ArrayList;

/**
 * Splits a planar polygon into {@code n - 2} triangles of the corners of the polygon.
 * <p>
 * Triangles are returned as they are and convex polygons become a fan. Only concave polygons are delegated to
 * {@link FaceTriangulator} (irurueta-geometry), and a fan is used when that fails or returns a number of triangles
 * other than {@code n - 2}. The winding of the polygon is kept in every case.
 * <p>
 * The convexity test is local and works on primitive {@code float} and {@code double} values: creating a
 * {@link Point3D} for each corner of each face is too slow when millions of faces are staged, so points are only
 * created for the (rare) concave faces. The irurueta-geometry classes do not offer a convexity test over primitives
 * (it would belong in {@code Polygon3D}).
 * <p>
 * The time of the ear clipping of irurueta-geometry grows with the cube of the number of corners (measured on star
 * shaped polygons: about 9 ms for 256 corners, 70 ms for 512, 0.5 s for 1024, 4 s for 2000 and 28 s for 4000), so
 * one huge concave polygon could make reading appear to hang. Concave polygons with more than
 * {@value #MAX_CONCAVE_CORNERS} corners are therefore not delegated: they become a fan around their first corner,
 * which keeps the winding and takes linear time, although triangles of the fan can then overlap or fall outside the
 * polygon. An {@code O(n log n)} triangulation over primitive coordinates is missing in irurueta-geometry.
 */
final class PolygonTriangulator {

    /**
     * Maximum number of corners of a concave polygon delegated to {@link FaceTriangulator}; larger ones become a fan.
     */
    static final int MAX_CONCAVE_CORNERS = 512;

    /**
     * Number of coordinates of each corner.
     */
    private static final int COMPONENTS = 3;

    /**
     * Corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Relative tolerance of the convexity test: a corner is reflex when its turn goes against the polygon
     * normal by more than this fraction of the product of the lengths involved.
     */
    private static final double RELATIVE_TOLERANCE = 1e-9;

    /**
     * Triangulator of concave polygons, created the first time it is needed.
     */
    private FaceTriangulator concaveTriangulator;

    /**
     * Creates a triangulator.
     */
    PolygonTriangulator() {
        // nothing to initialise: the concave triangulator is created on demand
    }

    /**
     * Triangulates a polygon. Concave polygons with more than {@value #MAX_CONCAVE_CORNERS} corners become a fan.
     *
     * @param coords  coordinates (x, y, z) of each corner, in boundary order.
     * @param corners number of corners of the polygon, at least 3.
     * @param result  array where the corner indices (0 to {@code corners - 1}) of the triangles are written, 3 for
     *                each triangle; it must have room for {@code 3 * (corners - 2)} values.
     * @return number of triangles, which is {@code corners - 2}.
     * @throws IllegalArgumentException if there are fewer than 3 corners or the arrays are too short.
     */
    int triangulate(final float[] coords, final int corners, final int[] result) {
        if (corners < TRIANGLE_CORNERS) {
            throw new IllegalArgumentException("a polygon needs at least 3 corners");
        }
        final var triangles = corners - 2;
        if (coords.length < corners * COMPONENTS || result.length < triangles * TRIANGLE_CORNERS) {
            throw new IllegalArgumentException("arrays are too short");
        }

        if (corners == TRIANGLE_CORNERS) {
            result[0] = 0;
            result[1] = 1;
            result[2] = 2;
            return 1;
        }
        if (corners > MAX_CONCAVE_CORNERS) {
            // too large for ear clipping: a fan is the result whether the polygon is convex or not
            fan(corners, result);
            return triangles;
        }

        // Newell's area vector of the polygon
        var nx = 0.0;
        var ny = 0.0;
        var nz = 0.0;
        for (var i = 0; i < corners; i++) {
            final var a = i * COMPONENTS;
            final var b = (i + 1 == corners ? 0 : i + 1) * COMPONENTS;
            final double ax = coords[a];
            final double ay = coords[a + 1];
            final double az = coords[a + 2];
            final double bx = coords[b];
            final double by = coords[b + 1];
            final double bz = coords[b + 2];
            nx += (ay - by) * (az + bz);
            ny += (az - bz) * (ax + bx);
            nz += (ax - bx) * (ay + by);
        }
        final var normalLength = Math.sqrt(nx * nx + ny * ny + nz * nz);

        if (normalLength == 0.0 || isConvex(coords, corners, nx, ny, nz, normalLength)) {
            fan(corners, result);
            return triangles;
        }

        if (!triangulateConcave(coords, corners, result, nx, ny, nz)) {
            fan(corners, result);
        }
        return triangles;
    }

    /**
     * Checks whether all the corners turn to the side of the area vector (collinear corners are accepted).
     *
     * @param coords       coordinates of the corners.
     * @param corners      number of corners.
     * @param nx           x of the area vector.
     * @param ny           y of the area vector.
     * @param nz           z of the area vector.
     * @param normalLength length of the area vector.
     * @return true if the polygon is convex.
     */
    private static boolean isConvex(final float[] coords, final int corners, final double nx, final double ny,
                                    final double nz, final double normalLength) {
        for (var i = 0; i < corners; i++) {
            final var p = (i == 0 ? corners - 1 : i - 1) * COMPONENTS;
            final var c = i * COMPONENTS;
            final var n = (i + 1 == corners ? 0 : i + 1) * COMPONENTS;
            final double e1x = coords[c] - coords[p];
            final double e1y = coords[c + 1] - coords[p + 1];
            final double e1z = coords[c + 2] - coords[p + 2];
            final double e2x = coords[n] - coords[c];
            final double e2y = coords[n + 1] - coords[c + 1];
            final double e2z = coords[n + 2] - coords[c + 2];
            final var cx = e1y * e2z - e1z * e2y;
            final var cy = e1z * e2x - e1x * e2z;
            final var cz = e1x * e2y - e1y * e2x;
            final var dot = cx * nx + cy * ny + cz * nz;
            final var scale = Math.sqrt(cx * cx + cy * cy + cz * cz) * normalLength;
            if (dot < -RELATIVE_TOLERANCE * scale) {
                return false;
            }
        }
        return true;
    }

    /**
     * Triangulates a concave polygon using the geometry library.
     *
     * @param coords  coordinates of the corners.
     * @param corners number of corners.
     * @param result  array where triangles are written.
     * @param nx      x of the area vector.
     * @param ny      y of the area vector.
     * @param nz      z of the area vector.
     * @return true if the polygon was triangulated into {@code corners - 2} triangles, false when a fan must be used.
     */
    private boolean triangulateConcave(final float[] coords, final int corners, final int[] result,
                                       final double nx, final double ny, final double nz) {
        try {
            if (concaveTriangulator == null) {
                concaveTriangulator = new FaceTriangulator(Triangulator3D.DEFAULT_TRIANGULATOR_METHOD);
            }
            final var points = new ArrayList<Point3D>(corners);
            for (var i = 0; i < corners; i++) {
                final var c = i * COMPONENTS;
                points.add(new InhomogeneousPoint3D(coords[c], coords[c + 1], coords[c + 2]));
            }
            final var indices = concaveTriangulator.triangulate(points);
            if (indices.size() != corners - 2) {
                return false;
            }

            var pos = 0;
            for (final var triangle : indices) {
                final var a = triangle[0];
                var b = triangle[1];
                var c = triangle[2];
                if (a < 0 || b < 0 || c < 0 || a >= corners || b >= corners || c >= corners) {
                    return false;
                }
                // keep the winding of the polygon
                final var ia = a * COMPONENTS;
                final var ib = b * COMPONENTS;
                final var ic = c * COMPONENTS;
                final double e1x = coords[ib] - coords[ia];
                final double e1y = coords[ib + 1] - coords[ia + 1];
                final double e1z = coords[ib + 2] - coords[ia + 2];
                final double e2x = coords[ic] - coords[ia];
                final double e2y = coords[ic + 1] - coords[ia + 1];
                final double e2z = coords[ic + 2] - coords[ia + 2];
                final var dot = (e1y * e2z - e1z * e2y) * nx + (e1z * e2x - e1x * e2z) * ny
                        + (e1x * e2y - e1y * e2x) * nz;
                if (dot < 0.0) {
                    final var tmp = b;
                    b = c;
                    c = tmp;
                }
                result[pos++] = a;
                result[pos++] = b;
                result[pos++] = c;
            }
            return true;
        } catch (final TriangulatorException | RuntimeException e) {
            return false;
        }
    }

    /**
     * Writes a fan around corner 0.
     *
     * @param corners number of corners.
     * @param result  array where triangles are written.
     */
    private static void fan(final int corners, final int[] result) {
        var pos = 0;
        for (var i = 1; i < corners - 1; i++) {
            result[pos++] = 0;
            result[pos++] = i;
            result[pos++] = i + 1;
        }
    }
}
