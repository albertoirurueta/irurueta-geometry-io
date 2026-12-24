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

import com.irurueta.geometry.NotEnoughVerticesException;
import com.irurueta.geometry.Point3D;
import com.irurueta.geometry.Polygon3D;
import com.irurueta.geometry.Triangulator3D;
import com.irurueta.geometry.TriangulatorException;
import com.irurueta.geometry.TriangulatorMethod;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Triangulates the vertices of a face read by a reader.
 * <p>
 * This class exists to adapt the face vertices of a reader to
 * {@link Triangulator3D#triangulate(Polygon3D, List)}, so both readers keep the face boundary and share one
 * implementation. It does not reimplement triangulation: the work is delegated to the triangulators of the
 * geometry library, except for huge faces.
 * <p>
 * The number of vertices of a face is bounded so that a single face cannot make reading appear to hang:
 * <ul>
 *     <li>{@link TriangulatorMethod#VAN_GOGH_TRIANGULATOR} takes a time that grows with the cube of the number of
 *     vertices (about 50 ms for 512 vertices, 3 s for 2048 and more than 20 s for 4096). Faces with more than
 *     {@value #MAX_EAR_CLIPPING_VERTICES} vertices use {@link TriangulatorMethod#CONSTRAINED_DELAUNAY_TRIANGULATOR}
 *     instead, which also keeps the boundary of the face and only grows with the square.</li>
 *     <li>Faces with more than {@value #MAX_TRIANGULATED_VERTICES} vertices become a fan around their first vertex,
 *     whatever the method. It takes linear time and keeps the winding, but the triangles of a concave face can then
 *     overlap or fall outside the face. This is local because irurueta-geometry has no triangulation of polygons in
 *     {@code O(n log n)}.</li>
 * </ul>
 */
public final class FaceTriangulator {

    /**
     * Maximum number of vertices of a face that is triangulated by ear clipping
     * ({@link TriangulatorMethod#VAN_GOGH_TRIANGULATOR}).
     */
    static final int MAX_EAR_CLIPPING_VERTICES = 512;

    /**
     * Maximum number of vertices of a face that is triangulated by the geometry library. Larger ones become a fan.
     */
    static final int MAX_TRIANGULATED_VERTICES = 8192;

    /**
     * Message of the error of a face without area.
     */
    private static final String DEGENERATE_FACE = "face is degenerate";

    /**
     * Triangulator kept for the whole reading.
     */
    private final Triangulator3D triangulator;

    /**
     * Triangulator of the faces that are too large for ear clipping, created the first time it is needed.
     */
    private Triangulator3D largeFaceTriangulator;

    /**
     * Creates a triangulator using the given method.
     *
     * @param method method used to triangulate faces.
     * @throws IllegalArgumentException if the method is null.
     */
    public FaceTriangulator(final TriangulatorMethod method) {
        if (method == null) {
            throw new IllegalArgumentException("method must not be null");
        }
        triangulator = Triangulator3D.create(method);
    }

    /**
     * Triangulates a face preserving its boundary, unless it has more than {@value #MAX_TRIANGULATED_VERTICES}
     * vertices, in which case it becomes a fan.
     *
     * @param vertices vertices of the face, in boundary order.
     * @return one array of 3 indices per triangle, in output order, indexing the provided vertices.
     * @throws TriangulatorException if the face is degenerate, has fewer than 3 vertices or contains null, or if
     *                               it becomes a fan and contains values that are not finite.
     */
    public List<int[]> triangulate(final List<Point3D> vertices) throws TriangulatorException {
        if (vertices.stream().anyMatch(Objects::isNull)) {
            throw new TriangulatorException("face contains a null vertex");
        }
        if (vertices.size() > MAX_TRIANGULATED_VERTICES) {
            return fan(vertices);
        }

        final Polygon3D polygon;
        try {
            polygon = new Polygon3D(vertices);
        } catch (final NotEnoughVerticesException e) {
            throw new TriangulatorException(e);
        }

        final var indices = new ArrayList<int[]>();
        triangulatorFor(vertices.size()).triangulate(polygon, indices);

        // VAN_GOGH_TRIANGULATOR returns no triangles instead of failing when 3 vertices are colinear
        // (irurueta-geometry#111). Checking the result instead of the face area keeps the check independent of the
        // units of the model
        if (indices.isEmpty()) {
            throw new TriangulatorException(DEGENERATE_FACE);
        }
        return indices;
    }

    /**
     * Gets the method used to triangulate faces.
     *
     * @return triangulation method.
     */
    TriangulatorMethod getMethod() {
        return triangulator.getMethod();
    }

    /**
     * Gets the triangulator of a face.
     *
     * @param vertexCount number of vertices of the face.
     * @return triangulator of the chosen method, or a faster one if that method is too slow for the face.
     */
    private Triangulator3D triangulatorFor(final int vertexCount) {
        if (vertexCount <= MAX_EAR_CLIPPING_VERTICES || getMethod() != TriangulatorMethod.VAN_GOGH_TRIANGULATOR) {
            return triangulator;
        }
        if (largeFaceTriangulator == null) {
            largeFaceTriangulator = Triangulator3D.create(TriangulatorMethod.CONSTRAINED_DELAUNAY_TRIANGULATOR);
        }
        return largeFaceTriangulator;
    }

    /**
     * Divides a face in a fan around its first vertex.
     *
     * @param vertices vertices of the face, in boundary order.
     * @return one array of 3 indices per triangle.
     * @throws TriangulatorException if the area of the face is zero or is not finite.
     */
    private static List<int[]> fan(final List<Point3D> vertices) throws TriangulatorException {
        final var count = vertices.size();
        final var origin = vertices.getFirst();
        final var x0 = origin.getInhomX();
        final var y0 = origin.getInhomY();
        final var z0 = origin.getInhomZ();
        // area vector of the face
        var nx = 0.0;
        var ny = 0.0;
        var nz = 0.0;
        var ax = 0.0;
        var ay = 0.0;
        var az = 0.0;
        final var indices = new ArrayList<int[]>(count - 2);
        for (var i = 1; i < count; i++) {
            final var vertex = vertices.get(i);
            final var bx = vertex.getInhomX() - x0;
            final var by = vertex.getInhomY() - y0;
            final var bz = vertex.getInhomZ() - z0;
            nx += ay * bz - az * by;
            ny += az * bx - ax * bz;
            nz += ax * by - ay * bx;
            ax = bx;
            ay = by;
            az = bz;
            if (i > 1) {
                indices.add(new int[]{0, i - 1, i});
            }
        }
        final var area = Math.abs(nx) + Math.abs(ny) + Math.abs(nz);
        if (area == 0.0 || !Double.isFinite(area)) {
            throw new TriangulatorException(DEGENERATE_FACE);
        }
        return indices;
    }
}
