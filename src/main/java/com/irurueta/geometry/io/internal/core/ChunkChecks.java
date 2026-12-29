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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import java.util.List;

/**
 * Checks that the arrays of a {@link DataChunk} are consistent, so that writers can trust their lengths and indices.
 * Shared by the writers of the library.
 */
public final class ChunkChecks {

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Start of the messages of the errors of joints.
     */
    private static final String JOINT_PREFIX = "Joint ";

    /**
     * Constructor.
     */
    private ChunkChecks() {
    }

    /**
     * Runs every check on a chunk.
     *
     * @param chunk chunk to check.
     * @return number of vertices of the chunk.
     * @throws GeometryDataException if the length of any array does not match the number of vertices, the indices
     *                               are not valid for the primitive type, only one of the joint indices and weights is
     *                               present, a value of the joint palette is not a joint of the skin, or a joint index
     *                               is not lower than the length of the joint palette or, without a palette, than the
     *                               number of joints of the skin, or an array of deltas of a morph target does not
     *                               have 3 values per vertex.
     */
    public static int check(final DataChunk chunk) throws GeometryDataException {
        final var indices = chunk.getIndicesData();
        final var colorComponents = chunk.getColorComponents();
        final var primitiveType = chunk.isPrimitiveTypeAvailable() ? chunk.getPrimitiveType()
                : indices != null ? PrimitiveType.TRIANGLES : PrimitiveType.POINTS;

        final var vertexCount = checkVertexCount(chunk.getVerticesCoordinatesData());
        checkLength(chunk.getNormalsData(), vertexCount, XYZ, "normals");
        checkLength(chunk.getTextureCoordinatesData(), vertexCount, UV, "texture coordinates");
        checkLength(chunk.getColorData(), vertexCount, colorComponents, "colors");
        checkLength(chunk.getSecondTextureCoordinatesData(), vertexCount, UV, "second texture coordinates");
        checkLength(chunk.getFloatColorData(), vertexCount, colorComponents, "float colors");
        for (final var extra : chunk.getVertexAttributes()) {
            requireLength(extra.getValues().length, vertexCount, extra.getComponents(),
                    "vertex attribute " + extra.getName());
        }
        checkInfluences(chunk, vertexCount);
        checkMorphTargets(chunk.getMorphTargets(), vertexCount);
        checkIndices(indices, vertexCount, primitiveType.verticesPerPrimitive());
        return vertexCount;
    }

    /**
     * Checks the coordinates and gets the number of vertices.
     *
     * @param coords coordinates, which can be null.
     * @return number of vertices.
     * @throws GeometryDataException if the length is not a multiple of 3.
     */
    public static int checkVertexCount(final float[] coords) throws GeometryDataException {
        if (coords == null) {
            return 0;
        }
        if (coords.length % XYZ != 0) {
            throw new GeometryDataException("The length of the coordinates is not a multiple of 3");
        }
        return coords.length / XYZ;
    }

    /**
     * Checks that the length of an array is a number of values per vertex.
     *
     * @param length      length of the array.
     * @param vertexCount number of vertices.
     * @param components  components per vertex.
     * @param name        name of the array for the message.
     * @throws GeometryDataException if the length of the array does not match the vertices.
     */
    public static void requireLength(final int length, final int vertexCount, final int components,
                                      final String name) throws GeometryDataException {
        if (length != (long) vertexCount * components) {
            throw new GeometryDataException("The length of the " + name + " is not " + components
                    + " times the number of vertices");
        }
    }

    /**
     * Checks that an array has a number of values per vertex.
     *
     * @param array       float array or null.
     * @param vertexCount number of vertices.
     * @param components  components per vertex.
     * @param name        name of the array for the message.
     * @throws GeometryDataException if the length of the array does not match the vertices.
     */
    static void checkLength(final float[] array, final int vertexCount, final int components,
                                    final String name) throws GeometryDataException {
        if (array != null) {
            requireLength(array.length, vertexCount, components, name);
        }
    }

    /**
     * Checks that an array has a number of values per vertex.
     *
     * @param array       colours or null.
     * @param vertexCount number of vertices.
     * @param components  components per vertex.
     * @param name        name of the array for the message.
     * @throws GeometryDataException if the length of the array does not match the vertices.
     */
    static void checkLength(final short[] array, final int vertexCount, final int components,
                                    final String name) throws GeometryDataException {
        if (array != null) {
            requireLength(array.length, vertexCount, components, name);
        }
    }

    /**
     * Checks the indices.
     *
     * @param indices              indices or null.
     * @param vertexCount          number of vertices.
     * @param verticesPerPrimitive number of vertices of each primitive (1, 2 or 3).
     * @throws GeometryDataException if the number of indices (or the number of vertices when there are no indices) is
     *                               not a
     *                         multiple of the vertices of a primitive, or an index is not lower than the number of
     *                         vertices.
     */
    static void checkIndices(final int[] indices, final int vertexCount, final int verticesPerPrimitive)
            throws GeometryDataException {
        if (indices == null) {
            if (vertexCount % verticesPerPrimitive != 0) {
                throw new GeometryDataException("The number of vertices is not a multiple of " + verticesPerPrimitive);
            }
            return;
        }
        if (indices.length % verticesPerPrimitive != 0) {
            throw new GeometryDataException("The number of indices is not a multiple of " + verticesPerPrimitive);
        }
        for (final var index : indices) {
            if (index < 0 || index >= vertexCount) {
                throw new GeometryDataException("Index " + index + " is not lower than the number of vertices "
                        + vertexCount);
            }
        }
    }

    /**
     * Checks the joint palette and the joint indices and weights. Nothing is done for chunks without them.
     *
     * @param chunk       chunk to check.
     * @param vertexCount number of vertices.
     * @throws GeometryDataException if a value of the joint palette is not a joint of the skin, only one of both arrays
     *                               is present, their length does not match the vertices, or a joint index is not lower
     *                               than the length of the joint palette or, without a palette, than the number of
     *                               joints of the skin.
     */
    private static void checkInfluences(final DataChunk chunk, final int vertexCount) throws GeometryDataException {
        final var palette = chunk.getJointPalette();
        final var skin = chunk.getSkin();
        if (palette != null && skin != null) {
            checkPalette(palette, skin.getJointCount());
        }
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        if (joints == null && weights == null) {
            return;
        }
        if (joints == null || weights == null) {
            throw new GeometryDataException("Joint indices and joint weights must be both present or both absent");
        }
        final var influences = chunk.getInfluencesPerVertex();
        requireLength(joints.length, vertexCount, influences, "joint indices");
        requireLength(weights.length, vertexCount, influences, "joint weights");
        if (palette != null) {
            checkJoints(joints, palette.length, "length of the joint palette");
        } else if (skin != null) {
            checkJoints(joints, skin.getJointCount(), "number of joints");
        }
    }

    /**
     * Checks that every array of deltas of the morph targets has 3 values per vertex.
     *
     * @param targets     morph targets of the chunk.
     * @param vertexCount number of vertices.
     * @throws GeometryDataException if the length of an array of deltas does not match the vertices.
     */
    private static void checkMorphTargets(final List<MorphTarget> targets, final int vertexCount)
            throws GeometryDataException {
        for (var i = 0; i < targets.size(); i++) {
            final var target = targets.get(i);
            final var targetName = "morph target " + i
                    + (target.getName() != null ? " (" + target.getName() + ")" : "");
            checkLength(target.getPositionDeltas(), vertexCount, XYZ, "position deltas of " + targetName);
            checkLength(target.getNormalDeltas(), vertexCount, XYZ, "normal deltas of " + targetName);
        }
    }

    /**
     * Checks that every value of a joint palette is a joint of the skin.
     *
     * @param palette    joint palette of the chunk.
     * @param jointCount number of joints of the skin.
     * @throws GeometryDataException if a value is negative or not lower than the number of joints of the skin.
     */
    private static void checkPalette(final int[] palette, final int jointCount) throws GeometryDataException {
        for (final var joint : palette) {
            if (joint < 0 || joint >= jointCount) {
                throw new GeometryDataException(JOINT_PREFIX + joint + " of the joint palette is not a joint of "
                        + "the skin, which has " + jointCount + " joints");
            }
        }
    }

    /**
     * Checks that every joint index is lower than a limit.
     *
     * @param joints    unsigned joint indices.
     * @param limit     length of the joint palette, or number of joints of the skin without a palette.
     * @param limitName name of the limit for the message.
     * @throws GeometryDataException if a joint index is not lower than the limit.
     */
    private static void checkJoints(final short[] joints, final int limit, final String limitName)
            throws GeometryDataException {
        for (final var value : joints) {
            final var joint = Short.toUnsignedInt(value);
            if (joint >= limit) {
                throw new GeometryDataException(JOINT_PREFIX + joint + " is not lower than the " + limitName + " "
                        + limit);
            }
        }
    }
}
