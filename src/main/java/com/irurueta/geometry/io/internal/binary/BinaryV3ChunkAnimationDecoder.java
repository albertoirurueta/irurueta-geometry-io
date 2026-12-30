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

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * Collects and validates the descriptors of the animation data of a chunk of a binary v3 file, and builds its
 * {@link StoredAnimation}. One instance is used for each chunk.
 */
final class BinaryV3ChunkAnimationDecoder {

    /**
     * Number of coordinates of a delta of a morph target.
     */
    private static final int XYZ = 3;

    /**
     * Number of references of a chunk: node and skin.
     */
    private static final int REFERENCES = 2;

    /**
     * Index returned for a chunk without node or skin.
     */
    private static final int NONE = -1;

    /**
     * Mask to read a value as an unsigned short.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * Offset of the section of the chunk in the file.
     */
    private final long sectionOffset;

    /**
     * Size of the section of the chunk.
     */
    private final long sectionSize;

    /**
     * End of the table of descriptors, from the start of the section.
     */
    private final long tableEnd;

    /**
     * Number of vertices of the chunk.
     */
    private final long vertexCount;

    /**
     * Arrays that cannot be repeated, indexed by semantic from {@link BinaryV3Format#SEMANTIC_SCENE_REFERENCES}.
     */
    private final ChunkSplitter.StoredArray[] arrays = new ChunkSplitter.StoredArray[
            BinaryV3Format.SEMANTIC_MORPH_TARGETS - BinaryV3Format.SEMANTIC_SCENE_REFERENCES + 1];

    /**
     * Arrays of position deltas, in order.
     */
    private final List<ChunkSplitter.StoredArray> morphPositions = new ArrayList<>();

    /**
     * Arrays of normal deltas, in order.
     */
    private final List<ChunkSplitter.StoredArray> morphNormals = new ArrayList<>();

    /**
     * Indicates whether any descriptor has been added.
     */
    private boolean available;

    /**
     * Constructor.
     *
     * @param sectionOffset offset of the section of the chunk in the file.
     * @param sectionSize   size of the section of the chunk.
     * @param tableEnd      end of the table of descriptors, from the start of the section.
     * @param vertexCount   number of vertices of the chunk.
     */
    BinaryV3ChunkAnimationDecoder(
            final long sectionOffset, final long sectionSize, final long tableEnd, final long vertexCount) {
        this.sectionOffset = sectionOffset;
        this.sectionSize = sectionSize;
        this.tableEnd = tableEnd;
        this.vertexCount = vertexCount;
    }

    /**
     * Indicates if a semantic is one of the animation data.
     *
     * @param semantic semantic of a descriptor.
     * @return true if it is between the semantics of the scene references and of the normal deltas.
     */
    static boolean isAnimationSemantic(final long semantic) {
        return semantic >= BinaryV3Format.SEMANTIC_SCENE_REFERENCES
                && semantic <= BinaryV3Format.SEMANTIC_MORPH_NORMALS;
    }

    /**
     * Validates a descriptor and keeps the location of its array.
     *
     * @param semantic   semantic, which must be one of the animation data.
     * @param type       component type.
     * @param components components per element.
     * @param count      number of elements.
     * @param offset     offset of the array from the start of the section.
     * @param size       size of the array in bytes.
     * @throws GeometryDataException if the descriptor is not valid.
     */
    void add(final int semantic, final int type, final long components, final long count, final long offset,
             final long size) throws GeometryDataException {
        if (type != expectedType(semantic) || !isValidComponents(semantic, components)
                || !isValidCount(semantic, count)) {
            throw new GeometryDataException("Invalid attribute " + semantic);
        }
        final var elementSize = switch (type) {
            case BinaryV3Format.TYPE_UNSIGNED_BYTE -> Byte.BYTES;
            case BinaryV3Format.TYPE_UNSIGNED_SHORT -> Short.BYTES;
            default -> Integer.BYTES;
        };
        // both factors are unsigned 32-bit values and components are limited, so the product does not overflow
        final var elements = count * components;
        if (elements > ChunkArrays.MAX_ARRAY_LENGTH || size != elements * elementSize) {
            throw new GeometryDataException("Invalid size of attribute " + semantic);
        }
        if (offset < tableEnd || offset % elementSize != 0 || offset > sectionSize || size > sectionSize - offset) {
            throw new GeometryDataException("Attribute " + semantic + " is out of the chunk");
        }

        final var array = new ChunkSplitter.StoredArray(sectionOffset + offset, elementSize, (int) components,
                (int) elements);
        if (semantic == BinaryV3Format.SEMANTIC_MORPH_POSITIONS) {
            morphPositions.add(array);
        } else if (semantic == BinaryV3Format.SEMANTIC_MORPH_NORMALS) {
            morphNormals.add(array);
        } else {
            if (array(semantic) != null) {
                throw new GeometryDataException("Duplicated attribute " + semantic);
            }
            arrays[semantic - BinaryV3Format.SEMANTIC_SCENE_REFERENCES] = array;
        }
        available = true;
    }

    /**
     * Builds the description of the animation data, reading the references, the palette and the description of the
     * morph targets.
     *
     * @param decoder decoder that reads the file.
     * @param order   byte order of the file.
     * @return the description, or null if no descriptor has been added.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data is not consistent.
     */
    StoredAnimation build(final BinaryV3Decoder decoder, final ByteOrder order)
            throws IOException, GeometryDataException {
        if (!available) {
            return null;
        }
        var node = NONE;
        var skin = NONE;
        final var references = array(BinaryV3Format.SEMANTIC_SCENE_REFERENCES);
        if (references != null) {
            final var buffer = read(decoder, order, references);
            node = buffer.getInt();
            skin = buffer.getInt();
            if (node < NONE || skin < NONE) {
                throw new GeometryDataException("Invalid node or skin of a chunk");
            }
        }
        final var joints = array(BinaryV3Format.SEMANTIC_JOINT_INDICES);
        final var weights = array(BinaryV3Format.SEMANTIC_JOINT_WEIGHTS);
        if ((joints == null) != (weights == null)
                || joints != null && joints.components() != weights.components()) {
            throw new GeometryDataException("Joint indices and joint weights do not match");
        }
        return new StoredAnimation(node, skin, readPalette(decoder, order), joints, weights,
                readMorphTargets(decoder, order));
    }

    /**
     * Reads the joint palette.
     *
     * @param decoder decoder that reads the file.
     * @param order   byte order of the file.
     * @return the palette, or null if there is none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private int[] readPalette(final BinaryV3Decoder decoder, final ByteOrder order)
            throws IOException, GeometryDataException {
        final var array = array(BinaryV3Format.SEMANTIC_JOINT_PALETTE);
        if (array == null) {
            return null;
        }
        final var buffer = read(decoder, order, array);
        final var result = new int[array.length()];
        for (var i = 0; i < result.length; i++) {
            result[i] = buffer.getShort() & UNSIGNED_SHORT_MASK;
        }
        return result;
    }

    /**
     * Reads the description of the morph targets and assigns to each one its arrays of deltas.
     *
     * @param decoder decoder that reads the file.
     * @param order   byte order of the file.
     * @return morph targets, which is empty if there are none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the description is not valid, or does not match the arrays of deltas.
     */
    private List<ChunkSplitter.StoredMorphTarget> readMorphTargets(
            final BinaryV3Decoder decoder, final ByteOrder order) throws IOException, GeometryDataException {
        final var result = new ArrayList<ChunkSplitter.StoredMorphTarget>();
        final var array = array(BinaryV3Format.SEMANTIC_MORPH_TARGETS);
        var positions = 0;
        var normals = 0;
        if (array != null) {
            if (array.length() < BinaryV3Format.MORPH_DESCRIPTION_HEADER_SIZE) {
                throw new GeometryDataException("Description of morph targets is too small");
            }
            final var buffer = read(decoder, order, array);
            final var count = buffer.getInt();
            buffer.position(BinaryV3Format.MORPH_DESCRIPTION_HEADER_SIZE);
            if (count < 0 || count > buffer.remaining() / BinaryV3Format.MORPH_TARGET_HEADER_SIZE) {
                throw new GeometryDataException("Invalid number of morph targets");
            }
            for (var i = 0; i < count; i++) {
                if (buffer.remaining() < BinaryV3Format.MORPH_TARGET_HEADER_SIZE) {
                    throw new GeometryDataException("Description of morph targets is truncated");
                }
                final var weight = buffer.getDouble();
                final var flags = buffer.getInt();
                if (!Double.isFinite(weight) || (flags & ~(BinaryV3Format.MORPH_FLAG_POSITIONS
                        | BinaryV3Format.MORPH_FLAG_NORMALS)) != 0) {
                    throw new GeometryDataException("Invalid weight or flags of a morph target");
                }
                final var name = readName(buffer);
                ChunkSplitter.StoredArray positionDeltas = null;
                if ((flags & BinaryV3Format.MORPH_FLAG_POSITIONS) != 0) {
                    positionDeltas = deltas(morphPositions, positions++);
                }
                ChunkSplitter.StoredArray normalDeltas = null;
                if ((flags & BinaryV3Format.MORPH_FLAG_NORMALS) != 0) {
                    normalDeltas = deltas(morphNormals, normals++);
                }
                result.add(new ChunkSplitter.StoredMorphTarget(name, weight, positionDeltas, normalDeltas));
            }
        }
        if (positions != morphPositions.size() || normals != morphNormals.size()) {
            throw new GeometryDataException("There are deltas that do not belong to any morph target");
        }
        return result;
    }

    /**
     * Gets an array that cannot be repeated.
     *
     * @param semantic semantic of the array.
     * @return the array, or null if it has not been added.
     */
    private ChunkSplitter.StoredArray array(final int semantic) {
        return arrays[semantic - BinaryV3Format.SEMANTIC_SCENE_REFERENCES];
    }

    /**
     * Checks that the number of components is valid for a semantic.
     *
     * @param semantic   semantic of the array.
     * @param components components per element.
     * @return true if valid.
     */
    private boolean isValidComponents(final int semantic, final long components) {
        return switch (semantic) {
            case BinaryV3Format.SEMANTIC_SCENE_REFERENCES -> components == REFERENCES;
            case BinaryV3Format.SEMANTIC_JOINT_INDICES, BinaryV3Format.SEMANTIC_JOINT_WEIGHTS ->
                    components >= 1 && components <= Math.min(sectionSize, ChunkArrays.MAX_ARRAY_LENGTH);
            case BinaryV3Format.SEMANTIC_MORPH_POSITIONS, BinaryV3Format.SEMANTIC_MORPH_NORMALS -> components == XYZ;
            default -> components == 1;
        };
    }

    /**
     * Checks that the number of elements is valid for a semantic.
     *
     * @param semantic semantic of the array.
     * @param count    number of elements.
     * @return true if valid.
     */
    private boolean isValidCount(final int semantic, final long count) {
        return switch (semantic) {
            case BinaryV3Format.SEMANTIC_SCENE_REFERENCES -> count == 1;
            case BinaryV3Format.SEMANTIC_JOINT_PALETTE, BinaryV3Format.SEMANTIC_MORPH_TARGETS -> true;
            default -> count == vertexCount;
        };
    }

    /**
     * Gets the component type of a semantic.
     *
     * @param semantic semantic of the array.
     * @return component type.
     */
    private static int expectedType(final int semantic) {
        return switch (semantic) {
            case BinaryV3Format.SEMANTIC_SCENE_REFERENCES -> BinaryV3Format.TYPE_INT;
            case BinaryV3Format.SEMANTIC_JOINT_PALETTE, BinaryV3Format.SEMANTIC_JOINT_INDICES ->
                    BinaryV3Format.TYPE_UNSIGNED_SHORT;
            case BinaryV3Format.SEMANTIC_MORPH_TARGETS -> BinaryV3Format.TYPE_UNSIGNED_BYTE;
            default -> BinaryV3Format.TYPE_FLOAT;
        };
    }

    /**
     * Reads the bytes of an array.
     *
     * @param decoder decoder that reads the file.
     * @param order   byte order of the file.
     * @param array   array to be read.
     * @return buffer with the bytes, in the byte order of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private static ByteBuffer read(
            final BinaryV3Decoder decoder, final ByteOrder order, final ChunkSplitter.StoredArray array)
            throws IOException, GeometryDataException {
        final var bytes = decoder.readBytes(array.offset(), array.length() * array.componentSize());
        return ByteBuffer.wrap(bytes).order(order);
    }

    /**
     * Reads the name of a morph target and its padding.
     *
     * @param buffer description of the morph targets, positioned at the length of the name.
     * @return the name, which can be null.
     * @throws GeometryDataException if the name does not fit in the description.
     */
    private static String readName(final ByteBuffer buffer) throws GeometryDataException {
        final var length = buffer.getInt();
        if (length == BinaryV3Format.NULL_STRING_LENGTH) {
            return null;
        }
        if (length < 0 || length > buffer.remaining()) {
            throw new GeometryDataException("Invalid name of a morph target");
        }
        final var name = new String(buffer.array(), buffer.position(), length, StandardCharsets.UTF_8);
        buffer.position((int) Math.min(buffer.limit(), BinaryV3Format.align((long) buffer.position() + length)));
        return name;
    }

    /**
     * Gets the array of deltas of a morph target.
     *
     * @param list  arrays of deltas, in order.
     * @param index position of the array of the target.
     * @return the array.
     * @throws GeometryDataException if there are not enough arrays.
     */
    private static ChunkSplitter.StoredArray deltas(final List<ChunkSplitter.StoredArray> list, final int index)
            throws GeometryDataException {
        if (index >= list.size()) {
            throw new GeometryDataException("Missing deltas of a morph target");
        }
        return list.get(index);
    }
}
