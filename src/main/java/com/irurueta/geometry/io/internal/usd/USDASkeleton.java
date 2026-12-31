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

import com.irurueta.geometry.Transform4x4;
import com.irurueta.geometry.io.GeometryDataException;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Joints of a {@code Skeleton} prim: their hierarchy, which comes from their paths ({@code Hips/Spine}), their rest
 * transforms and the inverses of their bind transforms. All matrices have column vectors in column-major order, which
 * is the order of the numbers of the file.
 */
final class USDASkeleton {

    /**
     * Parent of a root joint.
     */
    static final int NO_JOINT = -1;

    /**
     * Separator of the segments of the path of a joint.
     */
    private static final String SEPARATOR = "/";

    /**
     * Paths of the joints, in the order of the skeleton.
     */
    private final List<String> joints;

    /**
     * Position of each joint by its path.
     */
    private final Map<String, Integer> indices = new HashMap<>();

    /**
     * Position of the parent of each joint.
     */
    private final int[] parents;

    /**
     * Local rest transforms, 16 values per joint.
     */
    private final double[] restTransforms;

    /**
     * Inverses of the bind transforms, 16 values per joint.
     */
    private final double[] inverseBindTransforms;

    /**
     * Constructor.
     *
     * @param prim   {@code Skeleton} prim.
     * @param joints paths of its joints.
     * @throws GeometryDataException if the joints or their transforms are wrong.
     */
    private USDASkeleton(final USDAPrim prim, final List<String> joints) throws GeometryDataException {
        this.joints = joints;
        final var size = joints.size();
        parents = readParents(prim);

        final var bind = matrices(prim, USDFormat.ATTR_BIND_TRANSFORMS);
        final var rest = matrices(prim, USDFormat.ATTR_REST_TRANSFORMS);
        if (bind == null && size > 0) {
            throw prim.error("Missing " + USDFormat.ATTR_BIND_TRANSFORMS);
        }
        inverseBindTransforms = new double[size * Transform4x4.MATRIX_LENGTH];
        for (var joint = 0; joint < size; joint++) {
            final var offset = joint * Transform4x4.MATRIX_LENGTH;
            if (!Transform4x4.invert(bind, offset, inverseBindTransforms, offset)) {
                throw prim.error("The bind transform of the joint " + joints.get(joint) + " has no inverse");
            }
        }
        restTransforms = rest != null ? rest : restFromBind(bind);
    }

    /**
     * Reads the joints of a skeleton.
     *
     * @param prim {@code Skeleton} prim.
     * @return the joints.
     * @throws GeometryDataException if a joint is repeated, the number of matrices does not match that of joints or a
     *                               bind transform has no inverse.
     */
    static USDASkeleton of(final USDAPrim prim) throws GeometryDataException {
        final var tokens = prim.tokens(USDFormat.ATTR_JOINTS);
        return new USDASkeleton(prim, tokens != null ? tokens : List.of());
    }

    /**
     * Gets the number of joints.
     *
     * @return number of joints.
     */
    int size() {
        return joints.size();
    }

    /**
     * Gets the name of a joint, which is the last segment of its path.
     *
     * @param joint position of the joint.
     * @return name.
     */
    String name(final int joint) {
        final var path = joints.get(joint);
        return path.substring(path.lastIndexOf(SEPARATOR) + 1);
    }

    /**
     * Gets the position of a joint.
     *
     * @param path path of the joint.
     * @return position, or {@link #NO_JOINT} if there is none with that path.
     */
    int indexOf(final String path) {
        return indices.getOrDefault(path, NO_JOINT);
    }

    /**
     * Gets the parent of a joint, which is its nearest ancestor that is a joint.
     *
     * @param joint position of the joint.
     * @return position of the parent, which can be after that of the joint, or {@link #NO_JOINT}.
     */
    int parent(final int joint) {
        return parents[joint];
    }

    /**
     * Gets the positions of the joints sorted so that parents come before their children.
     *
     * @return positions of the joints.
     */
    int[] parentsFirst() {
        final var result = new int[size()];
        final var added = new boolean[size()];
        final var pending = new ArrayDeque<Integer>();
        var count = 0;
        for (var joint = 0; joint < size(); joint++) {
            for (var current = joint; current != NO_JOINT && !added[current]; current = parents[current]) {
                pending.push(current);
                added[current] = true;
            }
            while (!pending.isEmpty()) {
                result[count++] = pending.pop();
            }
        }
        return result;
    }

    /**
     * Gets the local rest transform of a joint.
     *
     * @param joint position of the joint.
     * @return matrix of 16 values.
     */
    double[] restTransform(final int joint) {
        return Arrays.copyOfRange(restTransforms, joint * Transform4x4.MATRIX_LENGTH,
                (joint + 1) * Transform4x4.MATRIX_LENGTH);
    }

    /**
     * Copies the inverse bind transform of a joint.
     *
     * @param joint  position of the joint.
     * @param result array where the 16 values are copied.
     * @param offset position of the first value.
     */
    void copyInverseBindTransform(final int joint, final double[] result, final int offset) {
        System.arraycopy(inverseBindTransforms, joint * Transform4x4.MATRIX_LENGTH, result, offset,
                Transform4x4.MATRIX_LENGTH);
    }

    /**
     * Finds the parent of each joint and keeps the position of each path.
     *
     * @param prim {@code Skeleton} prim.
     * @return position of the parent of each joint.
     * @throws GeometryDataException if a joint is repeated.
     */
    private int[] readParents(final USDAPrim prim) throws GeometryDataException {
        // a tree of the segments of the paths, so that the time is linear in the length of the paths
        final var root = new Segment();
        for (var joint = 0; joint < joints.size(); joint++) {
            final var path = joints.get(joint);
            if (indices.putIfAbsent(path, joint) != null) {
                throw prim.error("Repeated joint: " + path);
            }
            var segment = root;
            for (final var name : path.split(SEPARATOR)) {
                segment = segment.children.computeIfAbsent(name, key -> new Segment());
            }
            segment.joint = joint;
        }

        final var result = new int[joints.size()];
        for (var joint = 0; joint < joints.size(); joint++) {
            var segment = root;
            var parent = NO_JOINT;
            for (final var name : joints.get(joint).split(SEPARATOR)) {
                if (segment.joint != NO_JOINT && segment.joint != joint) {
                    parent = segment.joint;
                }
                segment = segment.children.get(name);
            }
            result[joint] = parent;
        }
        return result;
    }

    /**
     * Reads the matrices of the joints.
     *
     * @param prim      {@code Skeleton} prim.
     * @param attribute name of the attribute.
     * @return 16 values per joint, or null if the attribute has no value.
     * @throws GeometryDataException if there is not one matrix for each joint.
     */
    private double[] matrices(final USDAPrim prim, final String attribute) throws GeometryDataException {
        final var result = prim.numbers(attribute);
        if (result != null && result.length != (long) joints.size() * Transform4x4.MATRIX_LENGTH) {
            throw prim.error(attribute + " must have a matrix for each of the " + joints.size() + " joints");
        }
        return result;
    }

    /**
     * Gets the local rest transforms that the bind transforms give.
     *
     * @param bind bind transforms in the space of the skeleton, or null if there are no joints.
     * @return local transforms.
     */
    private double[] restFromBind(final double[] bind) {
        final var result = new double[size() * Transform4x4.MATRIX_LENGTH];
        for (var joint = 0; joint < size(); joint++) {
            final var offset = joint * Transform4x4.MATRIX_LENGTH;
            final var parent = parents[joint];
            if (parent == NO_JOINT) {
                System.arraycopy(bind, offset, result, offset, Transform4x4.MATRIX_LENGTH);
            } else {
                Transform4x4.multiply(inverseBindTransforms, parent * Transform4x4.MATRIX_LENGTH, bind, offset,
                        result, offset);
            }
        }
        return result;
    }

    /**
     * Segment of the paths of the joints.
     */
    private static final class Segment {

        /**
         * Segments that follow this one, by name.
         */
        private final Map<String, Segment> children = new HashMap<>();

        /**
         * Position of the joint whose path ends here, or {@link #NO_JOINT}.
         */
        private int joint = NO_JOINT;
    }
}
