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

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.MorphTarget;
import java.util.ArrayList;
import java.util.List;

/**
 * Applies the transform of a deformed chunk, keeping its skin, joints, weights, joint palette and morph targets, which
 * {@link DataChunk#applyTransform()} removes. The deltas of the targets are transformed with the data they modify.
 */
public final class DeformedChunkTransformer {

    /**
     * Number of values of a delta.
     */
    private static final int XYZ = 3;

    /**
     * Number of rows of a transformation matrix.
     */
    private static final int MATRIX_ROWS = 4;

    /**
     * Constructor.
     */
    private DeformedChunkTransformer() {
    }

    /**
     * Applies the transform of a chunk and sets again what deforms it. Position deltas are vectors, so only the linear
     * part of the matrix applies to them. Normal deltas are multiplied by the normal matrix and divided by the length
     * that the normal of their vertex has once multiplied by it, because normals are normalised again. Normal deltas
     * are removed if the chunk has no normals or the transform is degenerate, which removes the normals.
     *
     * @param chunk  chunk whose transform is set. It must have indices or not be made of triangles, because otherwise a
     *               reflection reorders vertices and the deformation would not follow them.
     * @param matrix the same transform, 16 values in column-major order.
     */
    public static void apply(final DataChunk chunk, final double[] matrix) {
        final var skin = chunk.getSkin();
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var palette = chunk.getJointPalette();
        // normal deltas depend on the normals and positions before they are transformed
        final var targets = transformNormalDeltas(chunk);
        chunk.applyTransform();
        chunk.setSkin(skin);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
        chunk.setJointPalette(palette);
        for (final var target : targets) {
            if (target.getPositionDeltas() != null) {
                transformVectors(target.getPositionDeltas(), matrix);
            }
        }
        chunk.setMorphTargets(targets);
    }

    /**
     * Transforms the normal deltas of the targets of a chunk whose data has not been transformed yet.
     *
     * @param chunk chunk whose transform is set.
     * @return targets of the chunk, without normal deltas if they cannot be transformed.
     */
    private static List<MorphTarget> transformNormalDeltas(final DataChunk chunk) {
        final var targets = chunk.getMorphTargets();
        if (targets.stream().allMatch(target -> target.getNormalDeltas() == null)) {
            return targets;
        }
        final var transformer = new ChunkTransformer(chunk.getTransform());
        final var normals = chunk.getNormalsData();
        final var removed = normals == null || transformer.isDegenerate();
        final var result = new ArrayList<MorphTarget>(targets.size());
        for (final var target : targets) {
            final var deltas = target.getNormalDeltas();
            if (deltas != null && removed) {
                result.add(new MorphTarget(target.getName(), target.getDefaultWeight(), target.getPositionDeltas(),
                        null));
                continue;
            }
            if (deltas != null) {
                transformer.transformNormalDeltas(deltas, normals, chunk.getVerticesCoordinatesData());
            }
            result.add(target);
        }
        return result;
    }

    /**
     * Multiplies vectors by the linear part of an affine matrix.
     *
     * @param vectors 3 values for each vector, which are replaced.
     * @param matrix  16 values in column-major order.
     */
    private static void transformVectors(final float[] vectors, final double[] matrix) {
        // homogeneous scale of the matrix, which is 1 for the usual affine ones
        final var w = matrix[Transform4x4.MATRIX_LENGTH - 1];
        final var source = new double[XYZ];
        for (var i = 0; i < vectors.length; i += XYZ) {
            for (var k = 0; k < XYZ; k++) {
                source[k] = vectors[i + k];
            }
            for (var row = 0; row < XYZ; row++) {
                var value = 0.0;
                for (var column = 0; column < XYZ; column++) {
                    value += matrix[column * MATRIX_ROWS + row] * source[column];
                }
                vectors[i + row] = (float) (value / w);
            }
        }
    }
}
