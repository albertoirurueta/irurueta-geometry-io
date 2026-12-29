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

import com.irurueta.geometry.Transform4x4;

/**
 * Deforms on the CPU the vertices of a skinned {@link DataChunk} as they are in a {@link ScenePose}, using linear
 * blend skinning, which is what a vertex shader does with the joint indices, the joint weights and the joint matrices.
 * <p>
 * The matrix of a vertex is the sum of the joint matrices
 * ({@link ScenePose#getChunkJointMatrices(DataChunk, float[], int)}) of its joints multiplied by their weights. The
 * joint indices of a chunk with a joint palette ({@link DataChunk#getJointPalette()}) are positions in the palette,
 * and those of a chunk without one are positions in the joints of its skin. Weights are used as they are, they are not
 * normalised. A position is transformed by that matrix, and a normal by its inverse transpose
 * ({@code Transform4x4.normalMatrix}), after which it is normalised. The results are in the space of the scene: the
 * matrix of the node of the chunk must not be applied to them.
 * <p>
 * A chunk with morph targets ({@link DataChunk#getMorphTargets()}) is first morphed with the weights that its node has
 * in the pose, as {@link ChunkMorpher} does, and then skinned. A chunk without targets does not need a node.
 * <p>
 * The weighted sum of matrices is computed here because {@code com.irurueta.geometry.Transform4x4} of
 * irurueta-geometry has no weighted sum of matrices and no operation that uses a different matrix for each point.
 * <p>
 * The only memory that {@link #skin} allocates, except to report an error, is kept by the instance in arrays that only
 * grow: that of the joint matrices, when a chunk has more joints ({@link DataChunk#getJointCount()}) than any chunk
 * before, and those of the weights of morph targets, when a chunk has more targets than any chunk before.
 * <p>
 * Instances are not safe for several threads: use one instance, and one pose, for each thread. The chunk and the scene
 * can be shared by all of them.
 */
public final class ChunkSkinner {

    /**
     * Number of values of a position or a normal.
     */
    private static final int VECTOR_LENGTH = Transform4x4.VECTOR_LENGTH;

    /**
     * Number of values of a column of a 4 x 4 matrix.
     */
    private static final int COLUMN_LENGTH = 4;

    /**
     * Morphs each vertex before it is skinned.
     */
    private final ChunkMorpher morpher = new ChunkMorpher();

    /**
     * Scratch array with the morphed position or normal of a vertex, in the space of the mesh.
     */
    private final double[] vector = new double[VECTOR_LENGTH];

    /**
     * Scratch array with the weighted sum of the joint matrices of a vertex, in column-major order. It goes from the
     * space of the mesh to the space of the scene.
     */
    private final double[] blendedMatrix = new double[Transform4x4.MATRIX_LENGTH];

    /**
     * Scratch array with the normal matrix of a vertex, in column-major order. It takes a normal from the space of the
     * mesh to the space of the scene.
     */
    private final double[] normalMatrix = new double[Transform4x4.NORMAL_MATRIX_LENGTH];

    /**
     * Joint matrices of the last chunk, in the order of its joint palette if it has one, 16 values per joint in
     * column-major order, going from the space of the mesh to the space of the scene. It can be longer than needed.
     */
    private float[] jointMatrices = new float[0];

    /**
     * Creates a skinner.
     */
    public ChunkSkinner() {
    }

    /**
     * Computes the positions, and optionally the normals, that the vertices of a skinned chunk have in a pose. Results
     * are in the space of the scene, while the positions and normals of the chunk are those of the bind shape, in the
     * space of the mesh.
     * <p>
     * A chunk with morph targets is morphed with the weights of its node before being skinned.
     * <p>
     * A vertex whose weighted matrix has no inverse transpose (for example, because a scale is 0) keeps the normal of
     * the chunk, morphed if it has targets, which is copied as it is. A normal of length 0 is not normalised. A joint
     * with a weight of 0 is ignored.
     * <p>
     * The chunk is not changed, unless its own arrays are given as destination, which is only advisable if the caller
     * accepts losing the bind shape: the chunk cannot be skinned again afterwards. In that case the offset must be 0.
     * Otherwise destinations must not overlap the arrays of the chunk, nor each other.
     *
     * @param chunk           chunk with positions, joint indices, joint weights and a skin of the scene of the pose, and
     *                        a node of that scene if it has morph targets.
     * @param pose            pose that deforms the chunk.
     * @param positions       array where the (x, y, z) positions of all the vertices are stored consecutively.
     * @param positionsOffset position of the first value in the array of positions.
     * @param normals         array where the (x, y, z) normals of all the vertices are stored consecutively, or null to
     *                        not compute them.
     * @param normalsOffset   position of the first value in the array of normals. Ignored if normals is null.
     * @throws IllegalArgumentException if the chunk or the pose is null; the chunk has no positions, joint indices,
     *                                  joint weights or skin; normals are requested and the chunk has none; an array of
     *                                  the chunk is too short for its vertices; the skin is not one of the scene of the
     *                                  pose; a joint index with a weight other than 0 is not a joint of the chunk, that
     *                                  is, it is not lower than {@link DataChunk#getJointCount()}; a value of the joint
     *                                  palette is not a joint of the skin; the chunk has morph targets and its node is
     *                                  null, is not one of the scene of the pose or does not have as many weights as
     *                                  the chunk has targets; an array of deltas of a target is too short; or a
     *                                  destination array is null (positions) or too short. Nothing is written in that
     *                                  case.
     */
    public void skin(final DataChunk chunk, final ScenePose pose, final float[] positions, final int positionsOffset,
                     final float[] normals, final int normalsOffset) {
        if (chunk == null || pose == null) {
            throw new IllegalArgumentException("chunk and pose must not be null");
        }
        checkChunk(chunk, normals != null);

        final var coords = chunk.getVerticesCoordinatesData();
        final var vertices = coords.length / VECTOR_LENGTH;
        final var length = vertices * VECTOR_LENGTH;
        ScenePose.checkResult(positions, positionsOffset, length);
        if (normals != null) {
            ScenePose.checkResult(normals, normalsOffset, length);
        }
        morpher.load(chunk, pose, normals != null);
        loadJointMatrices(chunk, pose);

        for (var vertex = 0; vertex < vertices; vertex++) {
            blend(chunk, vertex);
            final var position = vertex * VECTOR_LENGTH;
            morpher.readPosition(chunk, position, vector);
            transformPosition(positions, positionsOffset + position);
            if (normals != null) {
                morpher.readNormal(chunk, position, vector);
                transformNormal(normals, normalsOffset + position);
            }
        }
    }

    /**
     * Fills {@link #jointMatrices} with those of a chunk, after checking that the chunk only uses its joints: those of
     * its joint palette, or those of its skin if it has none. The array grows if it is too short.
     *
     * @param chunk chunk which has passed {@link #checkChunk(DataChunk, boolean)}.
     * @param pose  pose of the joints.
     * @throws IllegalArgumentException if a joint index with a weight other than 0 is not a joint of the chunk, the
     *                                  skin is not one of the scene of the pose, or a value of the joint palette is not
     *                                  a joint of the skin.
     */
    private void loadJointMatrices(final DataChunk chunk, final ScenePose pose) {
        final var jointCount = chunk.getJointCount();
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var count = chunk.getVerticesCoordinatesData().length / VECTOR_LENGTH * chunk.getInfluencesPerVertex();
        for (var i = 0; i < count; i++) {
            if (weights[i] != 0.0f && Short.toUnsignedInt(joints[i]) >= jointCount) {
                throw new IllegalArgumentException("joint index " + Short.toUnsignedInt(joints[i])
                        + " is not a joint of the chunk, which has " + jointCount);
            }
        }
        final var length = jointCount * Transform4x4.MATRIX_LENGTH;
        if (jointMatrices.length < length) {
            jointMatrices = new float[length];
        }
        pose.getChunkJointMatrices(chunk, jointMatrices, 0);
    }

    /**
     * Computes into {@link #blendedMatrix} the weighted sum of the joint matrices of a vertex.
     *
     * @param chunk  chunk of the vertex.
     * @param vertex index of the vertex.
     */
    private void blend(final DataChunk chunk, final int vertex) {
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var influences = chunk.getInfluencesPerVertex();
        final var first = vertex * influences;
        for (var i = 0; i < Transform4x4.MATRIX_LENGTH; i++) {
            blendedMatrix[i] = 0.0;
        }
        for (var influence = first; influence < first + influences; influence++) {
            final double weight = weights[influence];
            if (weight != 0.0) {
                final var matrix = Short.toUnsignedInt(joints[influence]) * Transform4x4.MATRIX_LENGTH;
                for (var i = 0; i < Transform4x4.MATRIX_LENGTH; i++) {
                    blendedMatrix[i] += weight * jointMatrices[matrix + i];
                }
            }
        }
    }

    /**
     * Applies {@link #blendedMatrix} to the position in {@link #vector}, taking it from the space of the mesh to the
     * space of the scene.
     *
     * @param result       array where the position is stored.
     * @param resultOffset position of the first value to write.
     */
    private void transformPosition(final float[] result, final int resultOffset) {
        final var x = vector[0];
        final var y = vector[1];
        final var z = vector[2];
        for (var row = 0; row < VECTOR_LENGTH; row++) {
            result[resultOffset + row] = (float) (blendedMatrix[row] * x
                    + blendedMatrix[COLUMN_LENGTH + row] * y
                    + blendedMatrix[2 * COLUMN_LENGTH + row] * z
                    + blendedMatrix[VECTOR_LENGTH * COLUMN_LENGTH + row]);
        }
    }

    /**
     * Applies the inverse transpose of {@link #blendedMatrix} to the normal in {@link #vector} and normalises it,
     * taking it from the space of the mesh to the space of the scene. The normal is copied if that matrix does not
     * exist.
     *
     * @param result       array where the normal is stored.
     * @param resultOffset position of the first value to write.
     */
    private void transformNormal(final float[] result, final int resultOffset) {
        if (!Transform4x4.normalMatrix(blendedMatrix, 0, normalMatrix, 0)) {
            for (var i = 0; i < VECTOR_LENGTH; i++) {
                result[resultOffset + i] = (float) vector[i];
            }
            return;
        }
        final var x = vector[0];
        final var y = vector[1];
        final var z = vector[2];
        final var resultX = normalMatrix[0] * x + normalMatrix[VECTOR_LENGTH] * y
                + normalMatrix[2 * VECTOR_LENGTH] * z;
        final var resultY = normalMatrix[1] * x + normalMatrix[VECTOR_LENGTH + 1] * y
                + normalMatrix[2 * VECTOR_LENGTH + 1] * z;
        final var resultZ = normalMatrix[2] * x + normalMatrix[VECTOR_LENGTH + 2] * y
                + normalMatrix[2 * VECTOR_LENGTH + 2] * z;
        final var norm = Math.sqrt(resultX * resultX + resultY * resultY + resultZ * resultZ);
        final var scale = norm > 0.0 ? 1.0 / norm : 1.0;
        result[resultOffset] = (float) (resultX * scale);
        result[resultOffset + 1] = (float) (resultY * scale);
        result[resultOffset + 2] = (float) (resultZ * scale);
    }

    /**
     * Checks that a chunk has everything needed to skin it.
     *
     * @param chunk   chunk to check.
     * @param normals true if normals are needed.
     * @throws IllegalArgumentException if the chunk has no positions, joint indices, joint weights, skin or needed
     *                                  normals, or an array is too short for its vertices.
     */
    private static void checkChunk(final DataChunk chunk, final boolean normals) {
        final var coords = chunk.getVerticesCoordinatesData();
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        if (coords == null || joints == null || weights == null || chunk.getSkin() == null) {
            throw new IllegalArgumentException("chunk must have positions, joint indices, joint weights and a skin");
        }
        final var count = (long) (coords.length / VECTOR_LENGTH) * chunk.getInfluencesPerVertex();
        if (joints.length < count || weights.length < count) {
            throw new IllegalArgumentException("joint indices and weights must have " + count + " values");
        }
        if (normals) {
            final var chunkNormals = chunk.getNormalsData();
            if (chunkNormals == null || chunkNormals.length < coords.length / VECTOR_LENGTH * VECTOR_LENGTH) {
                throw new IllegalArgumentException("chunk must have a normal for each vertex");
            }
        }
    }
}
