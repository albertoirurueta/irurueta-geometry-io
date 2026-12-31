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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.InfluenceSelector;
import com.irurueta.geometry.io.internal.core.StagedDeformation;
import java.io.IOException;

/**
 * Stages the joint influences of the points of a skinned mesh, from its {@code skel:jointIndices} and
 * {@code skel:jointWeights} primvars.
 * <p>
 * For each point, {@code influencesPerVertex} pairs of joint and weight are written, as {@link InfluenceSelector}
 * chooses them. A point without a positive weight follows one additional joint, placed after those of the skeleton,
 * with weight 1. The primvars are read and the pairs written by blocks, so memory does not depend on the number of
 * points.
 */
final class USDAInfluences {

    /**
     * Largest number of values that the primvars can have for each point.
     */
    static final int MAX_ELEMENT_SIZE = 65_536;

    /**
     * Largest number of points of a block.
     */
    private static final int BLOCK_POINTS = 4096;

    /**
     * Start of the messages that give a count.
     */
    private static final String THERE_ARE = "There are ";

    /**
     * Constructor.
     * Prevents instantiation.
     */
    private USDAInfluences() {
    }

    /**
     * Stages the influences of the points of a mesh.
     * <p>
     * The file access of the source staging is opened and closed by this method. No temporary file remains if it fails.
     *
     * @param path                path of the prim of the mesh, for the messages of the errors.
     * @param source              staging that holds the primvars, whose writing has ended.
     * @param primvars            primvars of the influences.
     * @param points              number of points of the mesh.
     * @param joints              number of joints of the skeleton. The additional joint has this number.
     * @param jointMap            position in the skeleton of each joint of the {@code skel:joints} of the mesh, each one
     *                            lower than {@code joints}, or null if the indices of the primvars are positions in the
     *                            skeleton. It is not modified.
     * @param influencesPerVertex number of influences to be kept for each point, at least 1.
     * @return the influences, which the caller must close.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the primvars are indexed, their interpolations differ or are neither
     *                               {@code vertex} nor {@code constant}, their lengths do not match the element size and
     *                               the points, a joint with a weight that is not 0 is out of range, or there are too
     *                               many joints.
     */
    static Result stage(final String path, final ChunkStaging source, final Primvars primvars, final long points,
                        final int joints, final int[] jointMap, final int influencesPerVertex)
            throws IOException, GeometryDataException {
        try {
            check(primvars, points, joints);
            final var constant = primvars.indices().constant();
            final var blockPoints = Math.max(1, Math.min(BLOCK_POINTS,
                    MAX_ELEMENT_SIZE / Math.max(primvars.elementSize(), influencesPerVertex)));
            final var jointStaging = new ChunkStaging();
            final var weightStaging = new ChunkStaging();
            var success = false;
            try {
                jointStaging.begin();
                weightStaging.begin();
                source.openFileAccess();
                final var block = new Block(source, primvars, joints, jointMap,
                        new InfluenceSelector.Target(new short[blockPoints * influencesPerVertex],
                                new float[blockPoints * influencesPerVertex], influencesPerVertex));
                if (constant && points > 0) {
                    block.select(0L, 1);
                }
                var done = 0L;
                while (done < points) {
                    final var n = (int) Math.min(blockPoints, points - done);
                    if (!constant) {
                        block.select(done, n);
                    }
                    for (var point = 0; point < n; point++) {
                        block.write(constant ? 0 : point, jointStaging, weightStaging);
                    }
                    done += n;
                }
                jointStaging.end();
                weightStaging.end();
                success = true;
                return new Result(new StagedDeformation.Influences(jointStaging, weightStaging, influencesPerVertex),
                        block.usesAdditionalJoint);
            } finally {
                source.closeFileAccess();
                if (!success) {
                    jointStaging.close();
                    weightStaging.close();
                }
            }
        } catch (final GeometryDataException e) {
            throw new GeometryDataException("Prim " + path + ": " + e.getMessage(), e);
        }
    }

    /**
     * Checks what can be checked of the primvars before they are read.
     *
     * @param primvars primvars.
     * @param points   number of points.
     * @param joints   number of joints of the skeleton.
     * @throws GeometryDataException if they cannot be used.
     */
    private static void check(final Primvars primvars, final long points, final int joints)
            throws GeometryDataException {
        final var indices = primvars.indices();
        final var weights = primvars.weights();
        if (joints > SceneSkin.MAX_JOINTS) {
            throw tooManyJoints();
        }
        if (indices.indices() != null || weights.indices() != null) {
            throw new GeometryDataException("Indexed joint influences are not supported");
        }
        final var interpolation = indices.interpolation();
        if (interpolation != weights.interpolation()) {
            throw new GeometryDataException("Joint indices and weights have different interpolations");
        }
        if (interpolation != USDAModel.Interpolation.VERTEX && interpolation != USDAModel.Interpolation.CONSTANT) {
            throw new GeometryDataException("Joint influences need vertex or constant interpolation");
        }
        final var elementSize = primvars.elementSize();
        if (elementSize < 1 || elementSize > MAX_ELEMENT_SIZE) {
            throw new GeometryDataException("Wrong element size of the joint influences: " + elementSize);
        }
        if (indices.count() != weights.count()) {
            throw new GeometryDataException(THERE_ARE + indices.count() + " joint indices and " + weights.count()
                    + " joint weights");
        }
        final var expected = indices.constant() ? 1L : points;
        if (indices.count() % elementSize != 0 || indices.count() / elementSize != expected) {
            throw new GeometryDataException(THERE_ARE + indices.count() + " joint influences instead of "
                    + elementSize + " for each of " + expected + " elements");
        }
    }

    /**
     * Creates the error of a skin with too many joints.
     *
     * @return the error.
     */
    private static GeometryDataException tooManyJoints() {
        return new GeometryDataException("A skin cannot have more than " + SceneSkin.MAX_JOINTS + " joints");
    }

    /**
     * Primvars with the influences of a mesh, as they are staged: integers for the indices and floats for the weights.
     *
     * @param indices     {@code primvars:skel:jointIndices}.
     * @param weights     {@code primvars:skel:jointWeights}.
     * @param elementSize number of influences of each element of both primvars.
     */
    record Primvars(USDAModel.StagedArray indices, USDAModel.StagedArray weights, int elementSize) {
    }

    /**
     * Staged influences of a mesh. Closing it deletes their temporary files.
     *
     * @param influences          influences of each point, as {@link StagedDeformation} takes them.
     * @param usesAdditionalJoint true if a point follows the joint placed after those of the skeleton.
     */
    record Result(StagedDeformation.Influences influences, boolean usesAdditionalJoint) implements AutoCloseable {

        @Override
        public void close() {
            influences.joints().close();
            influences.weights().close();
        }
    }

    /**
     * Selects the influences of blocks of points.
     */
    private static final class Block {

        /**
         * Staging that holds the primvars.
         */
        private final ChunkStaging source;

        /**
         * Primvars.
         */
        private final Primvars primvars;

        /**
         * Number of joints of the skeleton.
         */
        private final int joints;

        /**
         * Position in the skeleton of the joints of the mesh, or null.
         */
        private final int[] jointMap;

        /**
         * Influences kept for the points of the block.
         */
        private final InfluenceSelector.Target target;

        /**
         * True if a point that has been selected follows the additional joint.
         */
        private boolean usesAdditionalJoint;

        /**
         * Constructor.
         *
         * @param source   staging that holds the primvars, with its file access open.
         * @param primvars primvars.
         * @param joints   number of joints of the skeleton.
         * @param jointMap position in the skeleton of the joints of the mesh, or null.
         * @param target   where the influences of a block are kept.
         */
        private Block(final ChunkStaging source, final Primvars primvars, final int joints, final int[] jointMap,
                      final InfluenceSelector.Target target) {
            this.source = source;
            this.primvars = primvars;
            this.joints = joints;
            this.jointMap = jointMap;
            this.target = target;
        }

        /**
         * Reads the influences of consecutive points and selects the ones that are kept.
         *
         * @param first number of the first point.
         * @param count number of points.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the values cannot be read or a joint is wrong.
         */
        private void select(final long first, final int count) throws IOException, GeometryDataException {
            final var elementSize = primvars.elementSize();
            final var length = count * elementSize;
            final var start = first * elementSize;
            final var indices = source.readInts(primvars.indices().offset() + start * Integer.BYTES, Integer.BYTES,
                    length);
            final var weights = source.readFloats(primvars.weights().offset() + start * Float.BYTES, length);
            final var range = jointMap != null ? jointMap.length : joints;
            for (var i = 0; i < length; i++) {
                final var index = indices[i];
                if (index >= 0 && index < range) {
                    indices[i] = jointMap != null ? jointMap[index] : index;
                } else if (weights[i] != 0.0f) {
                    throw new GeometryDataException("Joint index out of range: " + index);
                } else {
                    indices[i] = 0;
                }
            }
            for (var point = 0; point < count; point++) {
                final var offset = point * elementSize;
                InfluenceSelector.select(indices, weights, offset, elementSize, target, point);
                if (!isWeighted(weights, offset, elementSize)) {
                    follow(point);
                }
            }
        }

        /**
         * Gives the additional joint to a point of the block, which already has weight 1 in its first place.
         *
         * @param point point of the block.
         * @throws GeometryDataException if the additional joint is one joint too many.
         */
        private void follow(final int point) throws GeometryDataException {
            if (joints >= SceneSkin.MAX_JOINTS) {
                throw tooManyJoints();
            }
            target.joints()[point * target.influences()] = (short) joints;
            usesAdditionalJoint = true;
        }

        /**
         * Writes the influences of a point of the block.
         *
         * @param point         point of the block.
         * @param jointStaging  receives the joints.
         * @param weightStaging receives the weights.
         * @throws IOException if an I/O error occurs.
         */
        private void write(final int point, final ChunkStaging jointStaging, final ChunkStaging weightStaging)
                throws IOException {
            final var start = point * target.influences();
            for (var i = start; i < start + target.influences(); i++) {
                jointStaging.putShort(target.joints()[i]);
                weightStaging.putFloat(target.weights()[i]);
            }
        }

        /**
         * Tells whether some influence of a point has a positive weight.
         *
         * @param weights weights of the block.
         * @param first   position of the first weight of the point.
         * @param count   number of weights of the point.
         * @return true if the point has a positive and finite weight.
         */
        private static boolean isWeighted(final float[] weights, final int first, final int count) {
            for (var i = first; i < first + count; i++) {
                if (weights[i] > 0.0f && Float.isFinite(weights[i])) {
                    return true;
                }
            }
            return false;
        }
    }
}
