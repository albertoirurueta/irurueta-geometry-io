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
import java.util.List;

/**
 * Deforms on the CPU the vertices of a {@link DataChunk} with morph targets ({@link MorphTarget}), which is what a
 * vertex shader does with the deltas of the targets and their weights.
 * <p>
 * A morphed position is the position of the chunk plus the sum of the position deltas of the targets multiplied by
 * their weights. A morphed normal is computed in the same way with the normal deltas, and is normalised afterwards. A
 * normal of length 0 is not normalised. Weights are used as they are: they are not clamped, and they can be negative.
 * Targets with a weight of 0 are skipped. If no target with a weight other than 0 has normal deltas, normals are
 * copied as they are, without normalising them. A chunk without targets gives a copy of its data. The results are in
 * the space of the mesh, as the data of the chunk, and the bounding box of the chunk is that of its base shape.
 * <p>
 * Morphing is applied before skinning. {@link ChunkSkinner} already morphs the chunks that it skins, so that this
 * class must not be used for them as well.
 * <p>
 * Morphing is implemented here because irurueta-geometry has no class for it.
 * <p>
 * The only memory that {@link #morph} allocates, except to report an error, is kept by the instance in arrays that
 * only grow, when a chunk has more targets than any chunk before.
 * <p>
 * Instances are not safe for several threads: use one instance, and one pose, for each thread. The chunk and the scene
 * can be shared by all of them.
 */
public final class ChunkMorpher {

    /**
     * Number of values of a position or a normal.
     */
    private static final int VECTOR_LENGTH = Transform4x4.VECTOR_LENGTH;

    /**
     * Scratch array with the position or the normal of a vertex.
     */
    private final double[] vector = new double[VECTOR_LENGTH];

    /**
     * Weights of the node of the last chunk whose weights were taken from a pose. It can be longer than needed.
     */
    private float[] poseWeights = new float[0];

    /**
     * Positions, in the list of targets of the last chunk, of the targets whose weight is not 0. It can be longer
     * than needed.
     */
    private int[] activeTargets = new int[0];

    /**
     * Weights of the targets in {@link #activeTargets}, in the same order. It can be longer than needed.
     */
    private double[] activeWeights = new double[0];

    /**
     * Number of targets of the last chunk whose weight is not 0.
     */
    private int activeCount;

    /**
     * True if normals were requested for the last chunk and one of its active targets changes them.
     */
    private boolean morphsNormals;

    /**
     * Creates a morpher.
     */
    public ChunkMorpher() {
    }

    /**
     * Computes the positions, and optionally the normals, that the vertices of a chunk have with the weights that its
     * node has in a pose.
     * <p>
     * The chunk is not changed, unless its own arrays are given as destination, which is only advisable if the caller
     * accepts losing the base shape: the chunk cannot be morphed again afterwards. In that case the offset must be 0.
     * Otherwise destinations must not overlap the arrays of the chunk and its targets, nor each other.
     * <p>
     * A chunk without targets does not need a node.
     *
     * @param chunk           chunk with positions and, if it has targets, a node of the scene of the pose.
     * @param pose            pose that has the weights.
     * @param positions       array where the (x, y, z) positions of all the vertices are stored consecutively.
     * @param positionsOffset position of the first value in the array of positions.
     * @param normals         array where the (x, y, z) normals of all the vertices are stored consecutively, or null to
     *                        not compute them.
     * @param normalsOffset   position of the first value in the array of normals. Ignored if normals is null.
     * @throws IllegalArgumentException if the chunk or the pose is null; the chunk has no positions; normals are
     *                                  requested and the chunk has none; an array of the chunk or of one of its targets
     *                                  is too short for its vertices; the chunk has targets and its node is null, is
     *                                  not one of the scene of the pose (compared by identity) or does not have as many
     *                                  weights as the chunk has targets; or a destination array is null (positions) or
     *                                  too short. Nothing is written in that case.
     */
    public void morph(final DataChunk chunk, final ScenePose pose, final float[] positions, final int positionsOffset,
                      final float[] normals, final int normalsOffset) {
        if (chunk == null || pose == null) {
            throw new IllegalArgumentException("chunk and pose must not be null");
        }
        checkArrays(chunk, positions, positionsOffset, normals, normalsOffset);
        load(chunk, pose, normals != null);
        write(chunk, positions, positionsOffset, normals, normalsOffset);
    }

    /**
     * Computes the positions, and optionally the normals, that the vertices of a chunk have with the given weights.
     * The node of the chunk is not used.
     * <p>
     * Destinations have the same rules as in {@link #morph(DataChunk, ScenePose, float[], int, float[], int)}.
     *
     * @param chunk           chunk with positions.
     * @param weights         one weight for each target of the chunk, in the order of its targets.
     * @param positions       array where the (x, y, z) positions of all the vertices are stored consecutively.
     * @param positionsOffset position of the first value in the array of positions.
     * @param normals         array where the (x, y, z) normals of all the vertices are stored consecutively, or null to
     *                        not compute them.
     * @param normalsOffset   position of the first value in the array of normals. Ignored if normals is null.
     * @throws IllegalArgumentException if the chunk or the weights are null; the number of weights is not the number
     *                                  of targets of the chunk; the chunk has no positions; normals are requested and
     *                                  the chunk has none; an array of the chunk or of one of its targets is too short
     *                                  for its vertices; or a destination array is null (positions) or too short.
     *                                  Nothing is written in that case.
     */
    public void morph(final DataChunk chunk, final float[] weights, final float[] positions,
                      final int positionsOffset, final float[] normals, final int normalsOffset) {
        if (chunk == null || weights == null) {
            throw new IllegalArgumentException("chunk and weights must not be null");
        }
        final var count = chunk.getMorphTargets().size();
        if (weights.length != count) {
            throw new IllegalArgumentException("there must be one weight for each of the " + count + " targets");
        }
        checkArrays(chunk, positions, positionsOffset, normals, normalsOffset);
        select(chunk, weights, normals != null);
        write(chunk, positions, positionsOffset, normals, normalsOffset);
    }

    /**
     * Prepares this instance to read the vertices of a chunk morphed with the weights that its node has in a pose. A
     * chunk without targets does not need a node.
     *
     * @param chunk   chunk whose positions, and normals if needed, have been checked.
     * @param pose    pose that has the weights.
     * @param normals true if normals are going to be read.
     * @throws IllegalArgumentException if the chunk has targets and its node is null, is not one of the scene of the
     *                                  pose or does not have as many weights as the chunk has targets, or an array of
     *                                  deltas is too short.
     */
    void load(final DataChunk chunk, final ScenePose pose, final boolean normals) {
        final var count = chunk.getMorphTargets().size();
        if (count > 0) {
            final var node = chunk.getNode();
            final var scene = pose.getScene();
            if (node == null || node.getIndex() >= scene.getNodeCount() || scene.getNode(node.getIndex()) != node) {
                throw new IllegalArgumentException("the node of the chunk must be a node of the scene");
            }
            if (node.getMorphTargetCount() != count) {
                throw new IllegalArgumentException("the node of the chunk must have " + count + " weights");
            }
            if (poseWeights.length < count) {
                poseWeights = new float[count];
            }
            pose.getMorphWeights(node.getIndex(), poseWeights, 0);
        }
        select(chunk, poseWeights, normals);
    }

    /**
     * Reads the morphed position of a vertex of the chunk given to the last call to {@link #load}.
     *
     * @param chunk  chunk.
     * @param offset position of the first value of the vertex in the positions of the chunk.
     * @param result array where the 3 values are stored.
     */
    void readPosition(final DataChunk chunk, final int offset, final double[] result) {
        final var coords = chunk.getVerticesCoordinatesData();
        double x = coords[offset];
        double y = coords[offset + 1];
        double z = coords[offset + 2];
        final var targets = chunk.getMorphTargets();
        for (var i = 0; i < activeCount; i++) {
            final var deltas = targets.get(activeTargets[i]).getPositionDeltas();
            if (deltas != null) {
                final var weight = activeWeights[i];
                x += weight * deltas[offset];
                y += weight * deltas[offset + 1];
                z += weight * deltas[offset + 2];
            }
        }
        result[0] = x;
        result[1] = y;
        result[2] = z;
    }

    /**
     * Reads the morphed normal of a vertex of the chunk given to the last call to {@link #load}, which must have asked
     * for normals. It is normalised if a target changes the normals of the chunk, and is that of the chunk otherwise.
     *
     * @param chunk  chunk.
     * @param offset position of the first value of the vertex in the normals of the chunk.
     * @param result array where the 3 values are stored.
     */
    void readNormal(final DataChunk chunk, final int offset, final double[] result) {
        final var normals = chunk.getNormalsData();
        double x = normals[offset];
        double y = normals[offset + 1];
        double z = normals[offset + 2];
        if (morphsNormals) {
            final var targets = chunk.getMorphTargets();
            for (var i = 0; i < activeCount; i++) {
                final var deltas = targets.get(activeTargets[i]).getNormalDeltas();
                if (deltas != null) {
                    final var weight = activeWeights[i];
                    x += weight * deltas[offset];
                    y += weight * deltas[offset + 1];
                    z += weight * deltas[offset + 2];
                }
            }
            final var norm = Math.sqrt(x * x + y * y + z * z);
            if (norm > 0.0) {
                x /= norm;
                y /= norm;
                z /= norm;
            }
        }
        result[0] = x;
        result[1] = y;
        result[2] = z;
    }

    /**
     * Keeps the targets of a chunk whose weight is not 0, after checking the deltas of all of them.
     *
     * @param chunk   chunk whose positions have been checked.
     * @param weights weights of the targets. Only as many values as targets are read.
     * @param normals true if normals are needed.
     * @throws IllegalArgumentException if an array of deltas is too short for the vertices of the chunk.
     */
    private void select(final DataChunk chunk, final float[] weights, final boolean normals) {
        final var targets = chunk.getMorphTargets();
        checkDeltas(targets, chunk.getVerticesCoordinatesData().length / VECTOR_LENGTH * VECTOR_LENGTH, normals);
        final var count = targets.size();
        if (activeTargets.length < count) {
            activeTargets = new int[count];
            activeWeights = new double[count];
        }
        activeCount = 0;
        morphsNormals = false;
        for (var i = 0; i < count; i++) {
            if (weights[i] != 0.0f) {
                activeTargets[activeCount] = i;
                activeWeights[activeCount] = weights[i];
                activeCount++;
                morphsNormals |= normals && targets.get(i).getNormalDeltas() != null;
            }
        }
    }

    /**
     * Writes the morphed vertices of a chunk, once everything has been checked and the targets selected.
     *
     * @param chunk           chunk.
     * @param positions       array of positions.
     * @param positionsOffset position of the first value in the array of positions.
     * @param normals         array of normals, or null.
     * @param normalsOffset   position of the first value in the array of normals.
     */
    private void write(final DataChunk chunk, final float[] positions, final int positionsOffset,
                       final float[] normals, final int normalsOffset) {
        final var length = chunk.getVerticesCoordinatesData().length / VECTOR_LENGTH * VECTOR_LENGTH;
        for (var position = 0; position < length; position += VECTOR_LENGTH) {
            readPosition(chunk, position, vector);
            store(positions, positionsOffset + position);
        }
        if (normals == null) {
            return;
        }
        if (!morphsNormals) {
            System.arraycopy(chunk.getNormalsData(), 0, normals, normalsOffset, length);
            return;
        }
        for (var position = 0; position < length; position += VECTOR_LENGTH) {
            readNormal(chunk, position, vector);
            store(normals, normalsOffset + position);
        }
    }

    /**
     * Stores {@link #vector} into an array of results.
     *
     * @param result array of results.
     * @param offset position of the first value to write.
     */
    private void store(final float[] result, final int offset) {
        for (var i = 0; i < VECTOR_LENGTH; i++) {
            result[offset + i] = (float) vector[i];
        }
    }

    /**
     * Checks that a chunk has the data to morph and that destinations have room for it.
     *
     * @param chunk           chunk.
     * @param positions       array of positions.
     * @param positionsOffset position of the first value in the array of positions.
     * @param normals         array of normals, or null.
     * @param normalsOffset   position of the first value in the array of normals.
     * @throws IllegalArgumentException if the chunk has no positions or needed normals, or a destination is null
     *                                  (positions) or too short.
     */
    private static void checkArrays(final DataChunk chunk, final float[] positions, final int positionsOffset,
                                    final float[] normals, final int normalsOffset) {
        final var coords = chunk.getVerticesCoordinatesData();
        if (coords == null) {
            throw new IllegalArgumentException("chunk must have positions");
        }
        final var length = coords.length / VECTOR_LENGTH * VECTOR_LENGTH;
        ScenePose.checkResult(positions, positionsOffset, length);
        if (normals != null) {
            final var chunkNormals = chunk.getNormalsData();
            if (chunkNormals == null || chunkNormals.length < length) {
                throw new IllegalArgumentException("chunk must have a normal for each vertex");
            }
            ScenePose.checkResult(normals, normalsOffset, length);
        }
    }

    /**
     * Checks that the deltas of every target have a value for each vertex.
     *
     * @param targets targets of a chunk.
     * @param length  number of values of the positions of the chunk.
     * @param normals true if normal deltas are needed.
     * @throws IllegalArgumentException if an array of deltas is too short.
     */
    private static void checkDeltas(final List<MorphTarget> targets, final int length, final boolean normals) {
        for (var i = 0; i < targets.size(); i++) {
            final var target = targets.get(i);
            final var positionDeltas = target.getPositionDeltas();
            final var normalDeltas = normals ? target.getNormalDeltas() : null;
            if (positionDeltas != null && positionDeltas.length < length
                    || normalDeltas != null && normalDeltas.length < length) {
                throw new IllegalArgumentException("morph targets must have a delta for each vertex");
            }
        }
    }
}
