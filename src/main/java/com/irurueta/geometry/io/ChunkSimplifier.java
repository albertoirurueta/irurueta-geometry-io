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
package com.irurueta.geometry.io;

import com.irurueta.geometry.estimators.LockedException;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.ChunkMesh;
import com.irurueta.geometry.io.internal.core.ChunkTransformer;
import com.irurueta.geometry.mesh.MeshSimplifierCancelledException;
import com.irurueta.geometry.mesh.QuadricEdgeCollapseMeshSimplifier;
import com.irurueta.geometry.mesh.TriangleMesh3D;
import java.util.ArrayList;
import java.util.List;

/**
 * Reduces the number of triangles of a list of {@link DataChunk}, collapsing edges in the order given by the quadric
 * error metric.
 * <p>
 * All the chunks containing triangles are joined into a single surface in scene coordinates (after the transformation
 * of each chunk), which is simplified and split again. Borders between chunks are collapsed on both sides at once, so
 * no gap appears between them. Every chunk keeps its material, name, transformation and the attributes it had. Colours,
 * texture coordinates, normals and {@link VertexAttribute} values are interpolated, also the ones holding discrete
 * values, such as a {@code classification}, whose results can be values that no vertex had.
 * <p>
 * <b>Skinned chunks.</b> Chunks keep their skin, joint palette, number of influences per vertex, joint indices and
 * joint weights. Joint indices of a chunk with a palette refer to it, and the joints that it uses are never more than
 * before. The weight of each joint is interpolated like any other value, and then the largest weights of each vertex
 * are kept and divided by their sum, so influences can come back in a different order, without repeated joints, and a
 * vertex without positive weights gets joint 0 (position 0 of the palette, if there is one) with weight 1. Skins are
 * not applied: the surface is simplified, and its error is measured, in the pose in which the chunks are (the bind
 * shape), so the error in other poses can be larger. The transformation of a chunk that has a skin is ignored, and kept
 * in the result: joint matrices place its vertices, not the transformation of its node, so skinned chunks of different
 * nodes that touch in the bind shape have no gap.
 * <p>
 * <b>Morph targets.</b> Chunks keep their morph targets, with the same names, default weights and order, and with
 * position and normal deltas for the same targets as before. Deltas are interpolated linearly along each collapsed
 * edge, like any other value of a vertex (interpolated normal deltas are not normalised), and stay in the space of the
 * mesh of their chunk. Morph targets are not applied: the surface is simplified, and its error is measured, in the base
 * shape, so the error of a morphed shape can be larger, and details that only a target gives to a flat area of the base
 * shape can be lost.
 * <p>
 * <b>Vertex animations.</b> Simplified chunks lose their vertex animation, because their vertices are not points of the
 * animated mesh any more. The surface is the one of the coordinates of the chunks. Chunks that are not simplified, such
 * as those of points or lines, are returned as they are and keep it.
 * <p>
 * <b>Stop conditions.</b> At least one of the target ratio, the target number of triangles, the maximum error or the
 * maximum relative error must be set. When both targets are set, the one resulting in the larger number of triangles
 * applies. When both maximum errors are set, the smaller distance applies. When targets and errors are set, the
 * simplification stops at whichever is reached first. Targets apply to the triangles of the whole list, not to each
 * chunk, and they may not be reached: the maximum error, the shape of the surface, small parts, and seams between
 * different attributes can prevent further collapses. Errors are distances in scene coordinates.
 * <p>
 * <b>Limit of different transformations.</b> Vertices of different chunks are considered to be at the same position
 * only when they are exactly equal once transformed. This holds for chunks without transformation, or with the same
 * one. Chunks with different transformations which touch usually differ by the rounding of their coordinates, so they
 * are simplified as separate surfaces and a gap can appear between them.
 * <p>
 * <b>Memory.</b> The algorithm needs the whole surface: all the triangles to be simplified are held in the heap, along
 * with working data which takes several hundred bytes per triangle. Memory grows with the size of the mesh. Skinned
 * chunks also hold one value per vertex and joint, so the heap grows with the number of vertices times the number of
 * joints used by one chunk. Morphed chunks also hold 3 or 6 values per vertex and target (positions, normals or
 * both), so the heap grows with the number of vertices times the number of targets of one chunk.
 * <p>
 * <b>Faces in random order.</b> When the faces of a file are in random order, chunks with a limit of vertices are each
 * spread over the whole surface and almost nothing is removed. Read such a source with
 * {@link GeometryReader#UNLIMITED_VERTICES} as the maximum number of vertices in a chunk.
 * <p>
 * Instances are not thread-safe while they are being configured. Once configured, {@link #simplify(List)} does not
 * modify them.
 */
public class ChunkSimplifier {

    /**
     * Default crease angle, in radians (30 degrees).
     */
    public static final double DEFAULT_CREASE_ANGLE = Math.PI / 6.0;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Target ratio of the original number of triangles, or null if not set.
     */
    private Double targetRatio;

    /**
     * Target number of triangles, or null if not set.
     */
    private Integer targetTriangles;

    /**
     * Maximum error as a distance in scene coordinates, or null if not set.
     */
    private Double maximumError;

    /**
     * Maximum error relative to the size of the surface, or null if not set.
     */
    private Double maximumRelativeError;

    /**
     * Largest angle in radians between normals at one position to be averaged, or null to compare them exactly.
     */
    private Double creaseAngle = DEFAULT_CREASE_ANGLE;

    /**
     * Creates a simplifier with the default crease angle and no stop condition, which must be set before
     * simplifying.
     */
    public ChunkSimplifier() {
    }

    /**
     * Gets the target ratio of the original number of triangles.
     *
     * @return target ratio, or null if not set.
     */
    public Double getTargetRatio() {
        return targetRatio;
    }

    /**
     * Sets the target ratio of the original number of triangles.
     *
     * @param targetRatio target ratio between 0 and 1, or null to unset it.
     * @throws IllegalArgumentException if the value is not between 0 and 1.
     */
    public void setTargetRatio(final Double targetRatio) {
        if (targetRatio != null && !(targetRatio >= 0.0 && targetRatio <= 1.0)) {
            throw new IllegalArgumentException("Target ratio must be between 0 and 1");
        }
        this.targetRatio = targetRatio;
    }

    /**
     * Gets the target number of triangles.
     *
     * @return target number of triangles, or null if not set.
     */
    public Integer getTargetTriangles() {
        return targetTriangles;
    }

    /**
     * Sets the target number of triangles of the whole list of chunks.
     *
     * @param targetTriangles target number of triangles, or null to unset it.
     * @throws IllegalArgumentException if the value is negative.
     */
    public void setTargetTriangles(final Integer targetTriangles) {
        if (targetTriangles != null && targetTriangles < 0) {
            throw new IllegalArgumentException("Target number of triangles must not be negative");
        }
        this.targetTriangles = targetTriangles;
    }

    /**
     * Gets the maximum error.
     *
     * @return maximum error as a distance in scene coordinates, or null if not set.
     */
    public Double getMaximumError() {
        return maximumError;
    }

    /**
     * Sets the maximum error, which is the largest distance from any original vertex to the simplified surface.
     *
     * @param maximumError maximum error as a distance in scene coordinates, or null to unset it.
     * @throws IllegalArgumentException if the value is negative or NaN.
     */
    public void setMaximumError(final Double maximumError) {
        if (maximumError != null && !(maximumError >= 0.0)) {
            throw new IllegalArgumentException("Maximum error must not be negative or NaN");
        }
        this.maximumError = maximumError;
    }

    /**
     * Gets the maximum relative error.
     *
     * @return maximum error as a fraction of the diagonal of the bounding box of the surface, or null if not set.
     */
    public Double getMaximumRelativeError() {
        return maximumRelativeError;
    }

    /**
     * Sets the maximum error as a fraction of the diagonal of the bounding box, in scene coordinates, of all the
     * triangles to be simplified.
     *
     * @param value maximum relative error, or null to unset it.
     * @throws IllegalArgumentException if the value is negative or NaN.
     */
    public void setMaximumRelativeError(final Double value) {
        if (value != null && !(value >= 0.0)) {
            throw new IllegalArgumentException("Maximum relative error must not be negative or NaN");
        }
        maximumRelativeError = value;
    }

    /**
     * Gets the crease angle.
     *
     * @return crease angle in radians, or null if normals are compared exactly. By default it is
     * {@link #DEFAULT_CREASE_ANGLE}.
     */
    public Double getCreaseAngle() {
        return creaseAngle;
    }

    /**
     * Sets the largest angle between normals at one position for them to be averaged into one before simplifying.
     * Without it, a mesh with one normal per face (such as the ones of STL files) cannot be simplified.
     *
     * @param creaseAngle crease angle in radians between 0 and PI, or null to compare normals exactly.
     * @throws IllegalArgumentException if the value is not between 0 and PI.
     */
    public void setCreaseAngle(final Double creaseAngle) {
        if (creaseAngle != null && !(creaseAngle >= 0.0 && creaseAngle <= Math.PI)) {
            throw new IllegalArgumentException("Crease angle must be between 0 and PI");
        }
        this.creaseAngle = creaseAngle;
    }

    /**
     * Indicates if any stop condition is set, which is required to simplify.
     *
     * @return true if a target ratio, a target number of triangles, a maximum error or a maximum relative error is set.
     */
    public boolean isStopConditionSet() {
        return targetRatio != null || targetTriangles != null || maximumError != null || maximumRelativeError != null;
    }

    /**
     * Simplifies the triangles of a list of chunks.
     * <p>
     * The result has the size and order of the provided list. Chunks of points or lines, chunks without triangles and
     * chunks without skin whose transformation is degenerate are returned as the same instance. Every other chunk is replaced by a
     * new one, whose bounding box is the one of its new coordinates, and which has empty arrays if it lost all its
     * triangles. The provided list and its chunks are not modified.
     *
     * @param chunks chunks to be simplified.
     * @return a new list containing the resulting chunks.
     * @throws IllegalArgumentException if no stop condition is set.
     * @throws GeometryDataException    if the arrays of a chunk are not consistent, a coordinate of a triangle to be
     *                                  simplified is not finite, or the triangles are too many to be joined.
     */
    public List<DataChunk> simplify(final List<DataChunk> chunks) throws GeometryDataException {
        if (!isStopConditionSet()) {
            throw new IllegalArgumentException("At least one stop condition must be set");
        }

        final var simplifiable = new ArrayList<DataChunk>();
        final var positions = new ArrayList<Integer>();
        for (var i = 0; i < chunks.size(); i++) {
            final var chunk = chunks.get(i);
            ChunkChecks.check(chunk);
            if (ChunkMesh.isSimplifiable(chunk)) {
                checkFinite(chunk);
                simplifiable.add(chunk);
                positions.add(i);
            }
        }

        final var result = new ArrayList<>(chunks);
        if (simplifiable.isEmpty()) {
            return result;
        }

        final var simplified = ChunkMesh.split(simplifyMesh(ChunkMesh.join(simplifiable)), simplifiable);
        for (var i = 0; i < simplified.size(); i++) {
            result.set(positions.get(i), simplified.get(i));
        }
        return result;
    }

    /**
     * Checks that the vertices used by the triangles of a chunk have finite coordinates in the scene.
     *
     * @param chunk chunk which has already been checked and can be simplified.
     * @throws GeometryDataException if a coordinate is not finite.
     */
    private static void checkFinite(final DataChunk chunk) throws GeometryDataException {
        final var coords = chunk.getVerticesCoordinatesData();
        final var indices = chunk.getIndicesData();
        final var transformer = ChunkMesh.isPlacedByTransform(chunk)
                ? new ChunkTransformer(chunk.getTransform()) : null;
        final var count = indices == null ? coords.length / XYZ : indices.length;
        final var vertex = new double[XYZ];
        for (var i = 0; i < count; i++) {
            final var offset = (indices == null ? i : indices[i]) * XYZ;
            for (var k = 0; k < XYZ; k++) {
                vertex[k] = coords[offset + k];
            }
            if (transformer != null) {
                transformer.transformCoordinates(vertex, 0, XYZ);
            }
            for (final var value : vertex) {
                if (!Double.isFinite(value)) {
                    throw new GeometryDataException("Coordinates to be simplified must be finite");
                }
            }
        }
    }

    /**
     * Simplifies a mesh with the current settings. A new simplifier is used on every call, so that this instance has no
     * state which could be locked.
     *
     * @param mesh mesh to be simplified.
     * @return simplified mesh.
     */
    private TriangleMesh3D simplifyMesh(final TriangleMesh3D mesh) {
        final var simplifier = new QuadricEdgeCollapseMeshSimplifier();
        try {
            simplifier.setTargetRatio(targetRatio);
            simplifier.setTargetTriangles(targetTriangles);
            simplifier.setMaximumError(maximumError);
            simplifier.setMaximumRelativeError(maximumRelativeError);
            simplifier.setCreaseAngle(creaseAngle);
            return simplifier.simplify(mesh).mesh();
        } catch (final LockedException | MeshSimplifierCancelledException e) {
            // a new simplifier without listener is neither locked nor cancelled
            throw new IllegalStateException(e);
        }
    }
}
