/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.SceneSkin;
import com.irurueta.geometry.io.VertexAnimation;
import com.irurueta.geometry.io.internal.core.StagedMesh.StagedArray;
import java.util.List;

/**
 * What deforms an instance of a mesh of a {@link StagedScene}: a skin, morph targets or both, or a vertex animation.
 * The data of skins and morph targets is in temporary files and it is indexed by position, so it applies to every vertex
 * that uses a position, whatever the other data of the vertex is. The files are not owned by this description: they are
 * owned by the {@link StagedScene}. The frames of a vertex animation are indexed by position and, for normals, by
 * element of the normals of the mesh; the animation is not owned by this description either.
 *
 * @param skin       skin of the instance, or {@code null} if it is not skinned.
 * @param influences joints and weights of each position, or {@code null} if it is not skinned. It is present exactly
 *                   when there is a skin.
 * @param targets    morph targets, in the order of the weights of the node. {@code null} means none. It is copied.
 * @param animation  vertex animation of the mesh, or {@code null} if it has none. The elements of its positions are the
 *                   positions of the mesh and those of its normals are the normals of the mesh, which must have normals
 *                   if they are animated.
 */
public record StagedDeformation(SceneSkin skin, Influences influences, List<Target> targets,
                                VertexAnimation animation) {

    /**
     * Constructor.
     *
     * @throws IllegalArgumentException if there is a skin without influences, or influences without a skin.
     * @throws NullPointerException     if a target is {@code null}.
     */
    public StagedDeformation {
        if ((skin == null) != (influences == null)) {
            throw new IllegalArgumentException("a skin and its influences go together");
        }
        targets = targets != null ? List.copyOf(targets) : List.of();
    }

    /**
     * Constructor of a deformation without vertex animation.
     *
     * @param skin       skin of the instance, or {@code null} if it is not skinned.
     * @param influences joints and weights of each position, or {@code null} if it is not skinned.
     * @param targets    morph targets, or {@code null} for none.
     * @throws IllegalArgumentException if there is a skin without influences, or influences without a skin.
     * @throws NullPointerException     if a target is {@code null}.
     */
    public StagedDeformation(final SceneSkin skin, final Influences influences, final List<Target> targets) {
        this(skin, influences, targets, null);
    }

    /**
     * Joints and weights of each position, both from the start of their files, {@code influencesPerVertex} values for
     * each position.
     *
     * @param joints              unsigned shorts with positions in the joints of the skin.
     * @param weights             floats with the weight of each joint.
     * @param influencesPerVertex number of influences of each position.
     */
    public record Influences(ChunkStaging joints, ChunkStaging weights, int influencesPerVertex) {
    }

    /**
     * Morph target of the positions, and optionally of the normals, of a mesh.
     *
     * @param name          name of the target, or {@code null}.
     * @param defaultWeight weight of the target by default.
     * @param positions     3 floats for each position of the mesh.
     * @param relative      true if the position values are deltas, false if they are the positions of the target, whose
     *                      delta is the target minus the base.
     * @param normals       3 floats for each position of the mesh with the delta of the normal of its vertices, or
     *                      {@code null}. They are always deltas, whatever {@code relative} is.
     */
    public record Target(String name, double defaultWeight, StagedArray positions, boolean relative,
                         StagedArray normals) {

        /**
         * Constructor of a target that does not change normals.
         *
         * @param name          name of the target, or {@code null}.
         * @param defaultWeight weight of the target by default.
         * @param positions     3 floats for each position of the mesh.
         * @param relative      true if the values are deltas, false if they are the positions of the target.
         */
        public Target(final String name, final double defaultWeight, final StagedArray positions,
                      final boolean relative) {
            this(name, defaultWeight, positions, relative, null);
        }
    }
}
