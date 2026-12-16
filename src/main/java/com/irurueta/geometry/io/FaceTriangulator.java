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
package com.irurueta.geometry.io;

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
 * Triangulates the vertices of a face read by a loader.
 * <p>
 * This class exists to adapt the face vertices of a loader to
 * {@link Triangulator3D#triangulate(Polygon3D, List)}, so both loaders keep the face boundary and share one
 * implementation. It does not reimplement triangulation: all the work is delegated to the triangulator of the
 * geometry library.
 */
final class FaceTriangulator {

    /**
     * Triangulator kept for the whole load.
     */
    private final Triangulator3D triangulator;

    /**
     * Creates a triangulator using the given method.
     *
     * @param method method used to triangulate faces.
     * @throws IllegalArgumentException if the method is null.
     */
    FaceTriangulator(final TriangulatorMethod method) {
        if (method == null) {
            throw new IllegalArgumentException("method must not be null");
        }
        triangulator = Triangulator3D.create(method);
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
     * Triangulates a face preserving its boundary.
     *
     * @param vertices vertices of the face, in boundary order.
     * @return one array of 3 indices per triangle, in output order, indexing the provided vertices.
     * @throws TriangulatorException if the face is degenerate, has fewer than 3 vertices or contains null.
     */
    List<int[]> triangulate(final List<Point3D> vertices) throws TriangulatorException {
        if (vertices.stream().anyMatch(Objects::isNull)) {
            throw new TriangulatorException("face contains a null vertex");
        }

        final Polygon3D polygon;
        try {
            polygon = new Polygon3D(vertices);
        } catch (final NotEnoughVerticesException e) {
            throw new TriangulatorException(e);
        }

        final var indices = new ArrayList<int[]>();
        triangulator.triangulate(polygon, indices);

        // VAN_GOGH_TRIANGULATOR returns no triangles instead of failing when 3 vertices are colinear
        // (irurueta-geometry#111). Checking the result instead of the face area keeps the check independent of the
        // units of the model
        if (indices.isEmpty()) {
            throw new TriangulatorException("face is degenerate");
        }
        return indices;
    }
}
