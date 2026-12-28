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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.InfluenceSelector;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Reads the joints and weights of the vertices of a skinned primitive by blocks, from all its pairs of attributes
 * {@code JOINTS_n} and {@code WEIGHTS_n}, and keeps the influences of each vertex with {@link InfluenceSelector}. The
 * memory that it uses is that of a block, whatever the number of vertices of the primitive.
 * <p>
 * Joints are {@code VEC4} of unsigned bytes or unsigned shorts that are not normalised, and weights {@code VEC4} of
 * floats or of normalised unsigned bytes or unsigned shorts.
 * <p>
 * Instances are not thread safe.
 */
final class GLTFInfluenceReader {

    /**
     * Maximum number of vertices of a block.
     */
    static final int BLOCK_ELEMENTS = 4096;

    /**
     * Number of influences of a vertex in each pair of attributes.
     */
    private static final int PAIR_INFLUENCES = 4;

    /**
     * Accessors of the joints, one for each pair.
     */
    private final List<GLTFAccessorReader> joints;

    /**
     * Accessors of the weights, one for each pair.
     */
    private final List<GLTFAccessorReader> weights;

    /**
     * Number of joints of the skin.
     */
    private final int jointCount;

    /**
     * Joints of a block of one pair.
     */
    private final int[] jointBlock = new int[BLOCK_ELEMENTS * PAIR_INFLUENCES];

    /**
     * Weights of a block of one pair.
     */
    private final float[] weightBlock = new float[BLOCK_ELEMENTS * PAIR_INFLUENCES];

    /**
     * Joints of a block of all the pairs, with those of each vertex together.
     */
    private final int[] candidateJoints;

    /**
     * Weights of a block of all the pairs, with those of each vertex together.
     */
    private final float[] candidateWeights;

    /**
     * Constructor.
     *
     * @param joints     accessors of the joints, one for each pair.
     * @param weights    accessors of the weights, one for each pair.
     * @param jointCount number of joints of the skin.
     */
    private GLTFInfluenceReader(final List<GLTFAccessorReader> joints, final List<GLTFAccessorReader> weights,
                                final int jointCount) {
        this.joints = joints;
        this.weights = weights;
        this.jointCount = jointCount;
        candidateJoints = new int[BLOCK_ELEMENTS * PAIR_INFLUENCES * joints.size()];
        candidateWeights = new float[candidateJoints.length];
    }

    /**
     * Opens every pair of attributes {@code JOINTS_n} and {@code WEIGHTS_n} of a primitive, from 0 until the first
     * number for which both are absent.
     *
     * @param document   document that describes the accessors.
     * @param accessors  opener of the accessors of the document.
     * @param attributes accessor of each attribute of the primitive.
     * @param count      number of vertices of the primitive.
     * @param jointCount number of joints of the skin.
     * @return reader of the influences, or null if the primitive has no pair 0.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a pair has only one of its attributes, or an accessor is not valid.
     */
    static GLTFInfluenceReader open(final GLTFDocument document, final GLTFAccessors accessors,
                                    final Map<String, Integer> attributes, final long count, final int jointCount)
            throws IOException, GeometryDataException {
        final var joints = new ArrayList<GLTFAccessorReader>();
        final var weights = new ArrayList<GLTFAccessorReader>();
        for (var set = 0; ; set++) {
            final var jointsName = GLTFFormat.ATTRIBUTE_JOINTS_PREFIX + set;
            final var weightsName = GLTFFormat.ATTRIBUTE_WEIGHTS_PREFIX + set;
            final var jointsIndex = attributes.get(jointsName);
            final var weightsIndex = attributes.get(weightsName);
            if (jointsIndex == null && weightsIndex == null) {
                break;
            }
            if (jointsIndex == null || weightsIndex == null) {
                throw new GeometryDataException("A primitive has " + (jointsIndex == null ? weightsName : jointsName)
                        + " without " + (jointsIndex == null ? jointsName : weightsName));
            }
            joints.add(openJoints(document, accessors, jointsName, jointsIndex, count));
            weights.add(openWeights(document, accessors, weightsName, weightsIndex, count));
        }
        return joints.isEmpty() ? null : new GLTFInfluenceReader(joints, weights, jointCount);
    }

    /**
     * Reads the influences of a block of vertices.
     * <p>
     * The influences of the vertex {@code start + i} of the primitive are written as those of the vertex {@code i} of
     * the target, so the target only needs room for {@code n} vertices and each block overwrites the previous one. A
     * joint that is not in the skin is ignored when its weight is not over 0.
     *
     * @param start  index of the first vertex of the block.
     * @param n      number of vertices of the block, at most {@link #BLOCK_ELEMENTS}.
     * @param target where the influences are written, from its first vertex.
     * @throws IOException               if an I/O error occurs.
     * @throws GeometryDataException     if the vertices are out of the accessors, the data is not valid, or a joint
     *                                   with a weight over 0 is not in the skin.
     * @throws IllegalArgumentException  if the block has more than {@link #BLOCK_ELEMENTS} vertices.
     * @throws IndexOutOfBoundsException if the target has no room for the vertices.
     */
    void readBlock(final long start, final int n, final InfluenceSelector.Target target)
            throws IOException, GeometryDataException {
        if (n > BLOCK_ELEMENTS) {
            throw new IllegalArgumentException("A block has at most " + BLOCK_ELEMENTS + " vertices: " + n);
        }
        final var pairs = joints.size();
        final var candidates = pairs * PAIR_INFLUENCES;
        for (var pair = 0; pair < pairs; pair++) {
            joints.get(pair).readInts(start, n, jointBlock, 0);
            weights.get(pair).readFloats(start, n, weightBlock, 0);
            checkJoints(pair, n * PAIR_INFLUENCES);
            for (var i = 0; i < n; i++) {
                final var source = i * PAIR_INFLUENCES;
                final var destination = i * candidates + pair * PAIR_INFLUENCES;
                System.arraycopy(jointBlock, source, candidateJoints, destination, PAIR_INFLUENCES);
                System.arraycopy(weightBlock, source, candidateWeights, destination, PAIR_INFLUENCES);
            }
        }
        for (var i = 0; i < n; i++) {
            InfluenceSelector.select(candidateJoints, candidateWeights, i * candidates, candidates, target, i);
        }
    }

    /**
     * Opens an accessor of joints.
     *
     * @param document  document that describes the accessors.
     * @param accessors opener of the accessors of the document.
     * @param name      name of the attribute.
     * @param index     index of the accessor.
     * @param count     number of vertices.
     * @return reader of the accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    private static GLTFAccessorReader openJoints(final GLTFDocument document, final GLTFAccessors accessors,
                                                 final String name, final int index, final long count)
            throws IOException, GeometryDataException {
        final var accessor = document.getAccessors().get(index);
        if (accessor.normalized() || !isUnsignedByteOrShort(accessor.componentType())) {
            throw new GeometryDataException(name + " must be unsigned bytes or shorts that are not normalised");
        }
        return accessors.open(index, GLTFFormat.TYPE_VEC4, count);
    }

    /**
     * Opens an accessor of weights.
     *
     * @param document  document that describes the accessors.
     * @param accessors opener of the accessors of the document.
     * @param name      name of the attribute.
     * @param index     index of the accessor.
     * @param count     number of vertices.
     * @return reader of the accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    private static GLTFAccessorReader openWeights(final GLTFDocument document, final GLTFAccessors accessors,
                                                  final String name, final int index, final long count)
            throws IOException, GeometryDataException {
        final var accessor = document.getAccessors().get(index);
        if (accessor.componentType() != GLTFFormat.COMPONENT_TYPE_FLOAT
                && (!accessor.normalized() || !isUnsignedByteOrShort(accessor.componentType()))) {
            throw new GeometryDataException(name + " must be float or normalised unsigned byte or short");
        }
        return accessors.open(index, GLTFFormat.TYPE_VEC4, count);
    }

    /**
     * Indicates whether a component type is that of unsigned bytes or unsigned shorts.
     *
     * @param componentType component type.
     * @return true if it is one of them.
     */
    private static boolean isUnsignedByteOrShort(final int componentType) {
        return componentType == GLTFFormat.COMPONENT_TYPE_UNSIGNED_BYTE
                || componentType == GLTFFormat.COMPONENT_TYPE_UNSIGNED_SHORT;
    }

    /**
     * Checks that the joints with a weight over 0 of the block of a pair are in the skin.
     *
     * @param pair   number of the pair.
     * @param length number of valid values of the block.
     * @throws GeometryDataException if a joint is not in the skin.
     */
    private void checkJoints(final int pair, final int length) throws GeometryDataException {
        for (var i = 0; i < length; i++) {
            if (jointBlock[i] >= jointCount && weightBlock[i] > 0.0f) {
                throw new GeometryDataException(GLTFFormat.ATTRIBUTE_JOINTS_PREFIX + pair + " has the joint "
                        + jointBlock[i] + " and the skin has " + jointCount + " joints");
            }
        }
    }
}
