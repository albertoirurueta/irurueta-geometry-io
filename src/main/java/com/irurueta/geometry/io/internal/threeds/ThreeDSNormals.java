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

import java.util.Arrays;

/**
 * Computes the normals of the corners of the triangles of a 3DS object from its smoothing groups.
 * <p>
 * The normal of a corner is the sum of the (not normalised, hence area weighted) normals of the faces that
 * share the exact position of the vertex of the corner and have at least one smoothing group in common with the
 * face of the corner. A face whose mask is 0 (or all faces when no groups are provided) is flat. Vertices are
 * joined by position and not by index because 3DS repeats the vertices of a texture seam. A corner whose sum is
 * zero or not finite (degenerate faces) gets the normal (0, 0, 1), so that no face is dropped and counts match.
 * <p>
 * This is a local implementation instead of using {@code Triangle3D.orientation} of {@code irurueta-geometry}
 * because that method needs {@code double} {@code Point3D} instances and throws
 * {@code CoincidentPointsException} for degenerate faces, while this is a hot path over {@code float} arrays
 * that must not allocate one object per vertex or face. The work arrays are kept and reused between objects.
 * <p>
 * Instances are not thread safe.
 */
final class ThreeDSNormals {

    /**
     * Value of the table of positions for an empty slot.
     */
    private static final int EMPTY = -1;

    /**
     * Number of floats per vertex and per face normal.
     */
    private static final int DIMS = 3;

    /**
     * Number of corners of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Mix constant used to hash positions.
     */
    private static final int HASH_MIX = 0x9E3779B1;

    /**
     * Minimum size of the table of positions.
     */
    private static final int MIN_TABLE_SIZE = 16;

    /**
     * Shift used to mix the bits of the hash of a position.
     */
    private static final int HASH_SHIFT = 15;

    /**
     * Shift used to fold the hash of a position into a slot.
     */
    private static final int SLOT_SHIFT = 16;

    /**
     * Not normalised normal of each face.
     */
    private float[] faceNormals = new float[0];

    /**
     * Open addressing table of vertex indices, joined by position.
     */
    private int[] table = new int[0];

    /**
     * Representative (first vertex with the same position) of each vertex.
     */
    private int[] representatives = new int[0];

    /**
     * Offsets of the corners of each representative in {@link #cornerList}.
     */
    private int[] offsets = new int[0];

    /**
     * Next write position of each representative while filling {@link #cornerList}.
     */
    private int[] cursors = new int[0];

    /**
     * Corners (face index times 3 plus corner) grouped by representative.
     */
    private int[] cornerList = new int[0];

    /**
     * Distinct masks found in the current representative.
     */
    private int[] cachedMasks = new int[0];

    /**
     * Sum of normals (3 floats) of each of {@link #cachedMasks}.
     */
    private float[] cachedSums = new float[0];

    /**
     * Computes the normals of every corner.
     *
     * @param coords      coordinates, 3 floats per vertex.
     * @param vertexCount number of vertices.
     * @param faces       vertex indices, 3 per face.
     * @param groups      smoothing group mask of each face, or null when all faces are flat.
     * @param faceCount   number of faces.
     * @param result      array where 9 floats per face (one unit normal per corner) are stored.
     */
    void compute(final float[] coords, final int vertexCount, final int[] faces, final int[] groups,
                 final int faceCount, final float[] result) {
        final var cornerCount = faceCount * CORNERS;
        ensureCapacity(vertexCount, faceCount);

        computeFaceNormals(coords, faces, faceCount);
        computeRepresentatives(coords, vertexCount);

        if (groups == null) {
            for (var c = 0; c < cornerCount; c++) {
                final var base = c / CORNERS * DIMS;
                normalize(faceNormals[base], faceNormals[base + 1], faceNormals[base + 2], result, c * DIMS);
            }
            return;
        }

        buildCornerLists(faces, vertexCount, cornerCount);
        for (var r = 0; r < vertexCount; r++) {
            if (offsets[r + 1] > offsets[r]) {
                computeRepresentative(r, groups, result);
            }
        }
    }

    /**
     * Makes sure that work arrays are large enough.
     *
     * @param vertexCount number of vertices.
     * @param faceCount   number of faces.
     */
    private void ensureCapacity(final int vertexCount, final int faceCount) {
        if (faceNormals.length < faceCount * DIMS) {
            faceNormals = new float[faceCount * DIMS];
        }
        if (representatives.length < vertexCount) {
            representatives = new int[vertexCount];
        }
        if (offsets.length < vertexCount + 1) {
            offsets = new int[vertexCount + 1];
            cursors = new int[vertexCount + 1];
        }
        if (cornerList.length < faceCount * CORNERS) {
            cornerList = new int[faceCount * CORNERS];
        }
        var size = MIN_TABLE_SIZE;
        while (size < 2 * vertexCount) {
            size <<= 1;
        }
        if (table.length < size) {
            table = new int[size];
        }
    }

    /**
     * Computes the not normalised normal of each face.
     *
     * @param coords    coordinates.
     * @param faces     vertex indices.
     * @param faceCount number of faces.
     */
    private void computeFaceNormals(final float[] coords, final int[] faces, final int faceCount) {
        for (var f = 0; f < faceCount; f++) {
            final var a = faces[f * CORNERS] * DIMS;
            final var b = faces[f * CORNERS + 1] * DIMS;
            final var c = faces[f * CORNERS + 2] * DIMS;
            final var e1x = coords[b] - coords[a];
            final var e1y = coords[b + 1] - coords[a + 1];
            final var e1z = coords[b + 2] - coords[a + 2];
            final var e2x = coords[c] - coords[a];
            final var e2y = coords[c + 1] - coords[a + 1];
            final var e2z = coords[c + 2] - coords[a + 2];
            faceNormals[f * DIMS] = e1y * e2z - e1z * e2y;
            faceNormals[f * DIMS + 1] = e1z * e2x - e1x * e2z;
            faceNormals[f * DIMS + 2] = e1x * e2y - e1y * e2x;
        }
    }

    /**
     * Finds the representative of each vertex, so that vertices in the same position share it.
     *
     * @param coords      coordinates.
     * @param vertexCount number of vertices.
     */
    private void computeRepresentatives(final float[] coords, final int vertexCount) {
        var size = MIN_TABLE_SIZE;
        while (size < 2 * vertexCount) {
            size <<= 1;
        }
        final var mask = size - 1;
        Arrays.fill(table, 0, size, EMPTY);
        for (var v = 0; v < vertexCount; v++) {
            final var x = Float.floatToIntBits(coords[v * DIMS] + 0.0f);
            final var y = Float.floatToIntBits(coords[v * DIMS + 1] + 0.0f);
            final var z = Float.floatToIntBits(coords[v * DIMS + 2] + 0.0f);
            var h = x * HASH_MIX;
            h = (h ^ (h >>> HASH_SHIFT)) + y;
            h *= HASH_MIX;
            h = (h ^ (h >>> HASH_SHIFT)) + z;
            h *= HASH_MIX;
            var slot = (h ^ (h >>> SLOT_SHIFT)) & mask;
            while (true) {
                final var other = table[slot];
                if (other == EMPTY) {
                    table[slot] = v;
                    representatives[v] = v;
                    break;
                }
                if (Float.floatToIntBits(coords[other * DIMS] + 0.0f) == x
                        && Float.floatToIntBits(coords[other * DIMS + 1] + 0.0f) == y
                        && Float.floatToIntBits(coords[other * DIMS + 2] + 0.0f) == z) {
                    representatives[v] = other;
                    break;
                }
                slot = (slot + 1) & mask;
            }
        }
    }

    /**
     * Groups the corners by the representative of their vertex.
     *
     * @param faces       vertex indices.
     * @param vertexCount number of vertices.
     * @param cornerCount number of corners.
     */
    private void buildCornerLists(final int[] faces, final int vertexCount, final int cornerCount) {
        Arrays.fill(offsets, 0, vertexCount + 1, 0);
        for (var c = 0; c < cornerCount; c++) {
            offsets[representatives[faces[c]] + 1]++;
        }
        for (var r = 0; r < vertexCount; r++) {
            offsets[r + 1] += offsets[r];
        }
        System.arraycopy(offsets, 0, cursors, 0, vertexCount + 1);
        for (var c = 0; c < cornerCount; c++) {
            cornerList[cursors[representatives[faces[c]]]++] = c;
        }
    }

    /**
     * Computes the normals of the corners of one representative, computing the sum once for each distinct mask.
     *
     * @param r      representative.
     * @param groups smoothing group masks.
     * @param result array where normals are stored.
     */
    private void computeRepresentative(final int r, final int[] groups, final float[] result) {
        final var start = offsets[r];
        final var end = offsets[r + 1];
        var distinct = 0;
        for (var i = start; i < end; i++) {
            final var corner = cornerList[i];
            final var face = corner / CORNERS;
            final var mask = groups[face];
            if (mask == 0) {
                normalize(faceNormals[face * DIMS], faceNormals[face * DIMS + 1], faceNormals[face * DIMS + 2],
                        result, corner * DIMS);
                continue;
            }

            var index = -1;
            for (var k = 0; k < distinct; k++) {
                if (cachedMasks[k] == mask) {
                    index = k;
                    break;
                }
            }
            if (index < 0) {
                if (cachedMasks.length <= distinct) {
                    final var newLength = Math.max(4, distinct * 2);
                    cachedMasks = Arrays.copyOf(cachedMasks, newLength);
                    cachedSums = Arrays.copyOf(cachedSums, newLength * DIMS);
                }
                index = distinct++;
                cachedMasks[index] = mask;
                var sx = 0.0f;
                var sy = 0.0f;
                var sz = 0.0f;
                for (var j = start; j < end; j++) {
                    final var other = cornerList[j] / CORNERS;
                    if ((groups[other] & mask) != 0) {
                        sx += faceNormals[other * DIMS];
                        sy += faceNormals[other * DIMS + 1];
                        sz += faceNormals[other * DIMS + 2];
                    }
                }
                cachedSums[index * DIMS] = sx;
                cachedSums[index * DIMS + 1] = sy;
                cachedSums[index * DIMS + 2] = sz;
            }
            normalize(cachedSums[index * DIMS], cachedSums[index * DIMS + 1], cachedSums[index * DIMS + 2],
                    result, corner * DIMS);
        }
    }

    /**
     * Stores a normalised vector, or (0, 0, 1) when its length is zero or not finite.
     *
     * @param x      x component.
     * @param y      y component.
     * @param z      z component.
     * @param result array where the vector is stored.
     * @param pos    position of the first component.
     */
    private static void normalize(final float x, final float y, final float z, final float[] result,
                                  final int pos) {
        final var length = (float) Math.sqrt((double) x * x + (double) y * y + (double) z * z);
        if (length > 0.0f && Float.isFinite(length)) {
            result[pos] = x / length;
            result[pos + 1] = y / length;
            result[pos + 2] = z / length;
        } else {
            result[pos] = 0.0f;
            result[pos + 1] = 0.0f;
            result[pos + 2] = 1.0f;
        }
    }
}
