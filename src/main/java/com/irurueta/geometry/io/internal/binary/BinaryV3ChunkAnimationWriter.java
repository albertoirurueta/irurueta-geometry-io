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
package com.irurueta.geometry.io.internal.binary;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MorphTarget;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds the arrays that store the animation data of a chunk in a binary v3 file: its node and skin, joint palette,
 * influences and morph targets. {@link BinaryV3Writer} lays them out and writes them with the other arrays of the
 * chunk.
 */
final class BinaryV3ChunkAnimationWriter {

    /**
     * Number of coordinates of a delta of a morph target.
     */
    private static final int XYZ = 3;

    /**
     * Number of references of a chunk: node and skin.
     */
    private static final int REFERENCES = 2;

    /**
     * Maximum value of an unsigned short.
     */
    private static final int MAX_UNSIGNED_SHORT = 0xffff;

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private BinaryV3ChunkAnimationWriter() {
    }

    /**
     * Gets the arrays of the animation data of a chunk, in the order of their semantics.
     *
     * @param writer      writer used by the content of the arrays.
     * @param chunk       chunk, whose arrays must be consistent with each other.
     * @param node        index of the node of the chunk, or -1.
     * @param skin        index of the skin of the chunk, or -1.
     * @param vertexCount number of vertices of the chunk.
     * @param order       byte order of the file.
     * @return arrays to write, which is empty for a chunk without animation data.
     * @throws GeometryDataException if a value of the joint palette does not fit in an unsigned short.
     */
    static List<Array> arraysOf(
            final BinaryV3Writer writer, final DataChunk chunk, final int node, final int skin,
            final int vertexCount, final ByteOrder order) throws GeometryDataException {
        final var result = new ArrayList<Array>();
        if (node >= 0 || skin >= 0) {
            result.add(new Array(BinaryV3Format.SEMANTIC_SCENE_REFERENCES, BinaryV3Format.TYPE_INT, REFERENCES, 1,
                    (long) REFERENCES * Integer.BYTES, () -> {
                        writer.putInt(node);
                        writer.putInt(skin);
                    }));
        }
        final var palette = chunk.getJointPalette();
        if (palette != null) {
            checkPalette(palette);
            result.add(new Array(BinaryV3Format.SEMANTIC_JOINT_PALETTE, BinaryV3Format.TYPE_UNSIGNED_SHORT, 1,
                    palette.length, (long) palette.length * Short.BYTES, () -> {
                        for (final var joint : palette) {
                            writer.putShort((short) joint);
                        }
                    }));
        }
        final var joints = chunk.getJointIndicesData();
        final var weights = chunk.getJointWeightsData();
        if (joints != null && weights != null) {
            final var influences = chunk.getInfluencesPerVertex();
            result.add(new Array(BinaryV3Format.SEMANTIC_JOINT_INDICES, BinaryV3Format.TYPE_UNSIGNED_SHORT,
                    influences, vertexCount, (long) joints.length * Short.BYTES, () -> {
                        for (final var joint : joints) {
                            writer.putShort(joint);
                        }
                    }));
            result.add(new Array(BinaryV3Format.SEMANTIC_JOINT_WEIGHTS, BinaryV3Format.TYPE_FLOAT, influences,
                    vertexCount, (long) weights.length * Float.BYTES, () -> writer.writeFloats(weights)));
        }
        addMorphTargets(result, writer, chunk.getMorphTargets(), vertexCount, order);
        return result;
    }

    /**
     * Adds the description of the morph targets, followed by the deltas of the positions of those that have them and
     * the deltas of the normals of those that have them.
     *
     * @param result      list where the arrays are added.
     * @param writer      writer used by the content of the arrays.
     * @param targets     morph targets.
     * @param vertexCount number of vertices of the chunk.
     * @param order       byte order of the file.
     */
    private static void addMorphTargets(
            final List<Array> result, final BinaryV3Writer writer, final List<MorphTarget> targets,
            final int vertexCount, final ByteOrder order) {
        if (targets.isEmpty()) {
            return;
        }
        final var description = describe(targets, order);
        result.add(new Array(BinaryV3Format.SEMANTIC_MORPH_TARGETS, BinaryV3Format.TYPE_UNSIGNED_BYTE, 1,
                description.length, description.length, () -> writer.writeBytes(description)));
        for (final var target : targets) {
            addDeltas(result, writer, BinaryV3Format.SEMANTIC_MORPH_POSITIONS, target.getPositionDeltas(),
                    vertexCount);
        }
        for (final var target : targets) {
            addDeltas(result, writer, BinaryV3Format.SEMANTIC_MORPH_NORMALS, target.getNormalDeltas(), vertexCount);
        }
    }

    /**
     * Adds an array of deltas of a morph target, if the target has it.
     *
     * @param result      list where the array is added.
     * @param writer      writer used by the content of the array.
     * @param semantic    semantic of the array.
     * @param deltas      deltas, or null.
     * @param vertexCount number of vertices of the chunk.
     */
    private static void addDeltas(
            final List<Array> result, final BinaryV3Writer writer, final int semantic, final float[] deltas,
            final int vertexCount) {
        if (deltas != null) {
            result.add(new Array(semantic, BinaryV3Format.TYPE_FLOAT, XYZ, vertexCount,
                    (long) deltas.length * Float.BYTES, () -> writer.writeFloats(deltas)));
        }
    }

    /**
     * Encodes the description of the morph targets: their number and a reserved 32-bit value, and then for each one
     * its default weight, its flags and its name, padded to the alignment of the format.
     *
     * @param targets morph targets.
     * @param order   byte order of the file.
     * @return bytes of the description.
     */
    private static byte[] describe(final List<MorphTarget> targets, final ByteOrder order) {
        final var names = new ArrayList<byte[]>(targets.size());
        var size = BinaryV3Format.MORPH_DESCRIPTION_HEADER_SIZE;
        for (final var target : targets) {
            final var name = target.getName() != null ? target.getName().getBytes(StandardCharsets.UTF_8) : null;
            names.add(name);
            size += (int) BinaryV3Format.align(BinaryV3Format.MORPH_TARGET_HEADER_SIZE
                    + (long) (name != null ? name.length : 0));
        }
        final var buffer = ByteBuffer.allocate(size).order(order);
        buffer.putInt(targets.size());
        buffer.putInt(0);
        for (var i = 0; i < targets.size(); i++) {
            final var target = targets.get(i);
            final var name = names.get(i);
            buffer.putDouble(target.getDefaultWeight());
            buffer.putInt((target.getPositionDeltas() != null ? BinaryV3Format.MORPH_FLAG_POSITIONS : 0)
                    | (target.getNormalDeltas() != null ? BinaryV3Format.MORPH_FLAG_NORMALS : 0));
            buffer.putInt(name != null ? name.length : BinaryV3Format.NULL_STRING_LENGTH);
            if (name != null) {
                buffer.put(name);
                buffer.position((int) BinaryV3Format.align(buffer.position()));
            }
        }
        return buffer.array();
    }

    /**
     * Checks that every value of a joint palette can be stored as an unsigned short.
     *
     * @param palette joint palette.
     * @throws GeometryDataException if a value is negative or greater than 65535.
     */
    private static void checkPalette(final int[] palette) throws GeometryDataException {
        for (final var joint : palette) {
            if (joint < 0 || joint > MAX_UNSIGNED_SHORT) {
                throw new GeometryDataException("The joint " + joint + " of a joint palette does not fit in an "
                        + "unsigned short");
            }
        }
    }

    /**
     * Writes the values of an array.
     */
    @FunctionalInterface
    interface Content {

        /**
         * Writes the values.
         *
         * @throws IOException if an I/O error occurs.
         */
        void write() throws IOException;
    }

    /**
     * Array of the animation data of a chunk.
     *
     * @param semantic   semantic of the array.
     * @param type       component type.
     * @param components components per element.
     * @param count      number of elements.
     * @param size       size of the array in bytes.
     * @param content    writer of the values.
     */
    record Array(int semantic, int type, int components, int count, long size, Content content) {
    }
}
