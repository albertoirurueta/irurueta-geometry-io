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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.VertexAttribute;
import java.io.IOException;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

/**
 * Writes the arrays of a chunk held in the heap to a {@link ChunkStaging}, so that a {@link ChunkSplitter} can divide
 * it. It is needed for a chunk that fits in the limit of vertices but uses more joints than the limit, when the
 * document it comes from cannot be read again cheaply.
 */
public final class ChunkRestager {

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private ChunkRestager() {
    }

    /**
     * Writes a chunk to the staging file, replacing its contents, and describes it. The chunk is not modified. Its
     * bounding box is not stored, so that it is computed from the vertices of each piece. The arrays of the result
     * are in little-endian and can be read once a file access of the staging is opened.
     *
     * @param chunk   chunk to be written, whose arrays must be consistent with each other.
     * @param node    index of the node of the chunk.
     * @param skin    index of the skin of the chunk.
     * @param staging staging file.
     * @return description of the staged chunk and of its animation data.
     * @throws IOException if an I/O error occurs.
     */
    public static Restaged restage(final DataChunk chunk, final int node, final int skin,
                                   final ChunkStaging staging) throws IOException {
        staging.begin();
        final var positions = chunk.getVerticesCoordinatesData();
        final var indices = chunk.getIndicesData();
        final var colorComponents = chunk.getColorComponents();
        final var stored = new ChunkSplitter.StoredChunk(chunk.getMaterial(), null, chunk.getPrimitiveType(),
                positions == null ? 0 : positions.length / XYZ, indices == null ? 0 : indices.length,
                ByteOrder.LITTLE_ENDIAN, floats(staging, positions, XYZ),
                bytes(staging, chunk.getColorData(), colorComponents), ints(staging, indices),
                floats(staging, chunk.getTextureCoordinatesData(), UV),
                floats(staging, chunk.getNormalsData(), XYZ), chunk.getName(), chunk.getTransform(),
                floats(staging, chunk.getSecondTextureCoordinatesData(), UV),
                floats(staging, chunk.getFloatColorData(), colorComponents),
                attributes(staging, chunk.getVertexAttributes()));

        final var influences = chunk.getInfluencesPerVertex();
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        final var skinned = joints != null && weights != null;
        final var animation = new StoredAnimation(node, skin, chunk.getJointPalette(),
                skinned ? shorts(staging, joints, influences) : null,
                skinned ? floats(staging, weights, influences) : null,
                morphTargets(staging, chunk.getMorphTargets()));
        staging.end();
        return new Restaged(stored, animation);
    }

    /**
     * Writes an array of floats.
     *
     * @param staging    staging file.
     * @param values     values, or null.
     * @param components values of each element.
     * @return location of the array, or null if there are no values.
     * @throws IOException if an I/O error occurs.
     */
    private static ChunkSplitter.StoredArray floats(final ChunkStaging staging, final float[] values,
                                                    final int components) throws IOException {
        if (values == null) {
            return null;
        }
        final var offset = staging.position();
        for (final var value : values) {
            staging.putFloat(value);
        }
        return new ChunkSplitter.StoredArray(offset, Float.BYTES, components, values.length);
    }

    /**
     * Writes the indices.
     *
     * @param staging staging file.
     * @param values  indices, or null.
     * @return location of the array, or null if there are no indices.
     * @throws IOException if an I/O error occurs.
     */
    private static ChunkSplitter.StoredArray ints(final ChunkStaging staging, final int[] values)
            throws IOException {
        if (values == null) {
            return null;
        }
        final var offset = staging.position();
        for (final var value : values) {
            staging.putInt(value);
        }
        return new ChunkSplitter.StoredArray(offset, Integer.BYTES, 1, values.length);
    }

    /**
     * Writes an array of unsigned shorts.
     *
     * @param staging    staging file.
     * @param values     values.
     * @param components values of each element.
     * @return location of the array.
     * @throws IOException if an I/O error occurs.
     */
    private static ChunkSplitter.StoredArray shorts(final ChunkStaging staging, final short[] values,
                                                    final int components) throws IOException {
        final var offset = staging.position();
        for (final var value : values) {
            staging.putShort(value);
        }
        return new ChunkSplitter.StoredArray(offset, Short.BYTES, components, values.length);
    }

    /**
     * Writes an array of unsigned bytes.
     *
     * @param staging    staging file.
     * @param values     values from 0 to 255, or null.
     * @param components values of each element.
     * @return location of the array, or null if there are no values.
     * @throws IOException if an I/O error occurs.
     */
    private static ChunkSplitter.StoredArray bytes(final ChunkStaging staging, final short[] values,
                                                   final int components) throws IOException {
        if (values == null) {
            return null;
        }
        final var offset = staging.position();
        for (final var value : values) {
            staging.putByte(value);
        }
        return new ChunkSplitter.StoredArray(offset, Byte.BYTES, components, values.length);
    }

    /**
     * Writes the extra attributes.
     *
     * @param staging    staging file.
     * @param attributes attributes of the chunk.
     * @return locations of the attributes, in the same order.
     * @throws IOException if an I/O error occurs.
     */
    private static List<ChunkSplitter.StoredAttribute> attributes(
            final ChunkStaging staging, final List<VertexAttribute> attributes) throws IOException {
        final var result = new ArrayList<ChunkSplitter.StoredAttribute>(attributes.size());
        for (final var attribute : attributes) {
            result.add(new ChunkSplitter.StoredAttribute(attribute.getName(),
                    floats(staging, attribute.getValues(), attribute.getComponents())));
        }
        return result;
    }

    /**
     * Writes the morph targets.
     *
     * @param staging staging file.
     * @param targets morph targets of the chunk.
     * @return locations of the morph targets, in the same order.
     * @throws IOException if an I/O error occurs.
     */
    private static List<ChunkSplitter.StoredMorphTarget> morphTargets(
            final ChunkStaging staging, final List<MorphTarget> targets) throws IOException {
        final var result = new ArrayList<ChunkSplitter.StoredMorphTarget>(targets.size());
        for (final var target : targets) {
            result.add(new ChunkSplitter.StoredMorphTarget(target.getName(), target.getDefaultWeight(),
                    floats(staging, target.getPositionDeltas(), XYZ),
                    floats(staging, target.getNormalDeltas(), XYZ)));
        }
        return result;
    }

    /**
     * Description of a chunk written to a staging file.
     *
     * @param chunk     description of the chunk.
     * @param animation description of its animation data.
     */
    public record Restaged(ChunkSplitter.StoredChunk chunk, StoredAnimation animation) {
    }
}
