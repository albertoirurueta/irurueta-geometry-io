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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Hierarchy of the nodes of a 3D file.
 * <p>
 * Nodes are numbered from 0 to {@link #getNodeCount()} - 1, and a parent always has a lower index than its children,
 * so that all the nodes can be processed after their parents in a single pass over their indices. The depth of the
 * hierarchy has no limit.
 * <p>
 * A scene is held in the heap, so its memory grows with the number of nodes and with the number of keyframes of its
 * animations, but not with the number of vertices or faces of the file, which are still read in chunks.
 * <p>
 * Instances are created with a {@link Builder} and are immutable, hence they can be shared by several threads.
 * Skins, cameras and materials will be added as new members of this class and of its builder.
 */
public final class Scene {

    /**
     * Parent index of a root node.
     */
    public static final int NO_PARENT = -1;

    /**
     * Nodes sorted by index.
     */
    private final List<SceneNode> nodes;

    /**
     * Nodes without a parent, sorted by index.
     */
    private final List<SceneNode> rootNodes;

    /**
     * Unmodifiable list of animations, in order of addition.
     */
    private final List<Animation> animations;

    /**
     * Constructor.
     *
     * @param data          data of the nodes sorted by index, where each parent precedes its children.
     * @param newAnimations animations in order of addition, whose channels refer to the nodes. The list is copied.
     */
    private Scene(final List<NodeData> data, final List<Animation> newAnimations) {
        final var count = data.size();
        final var allNodes = new ArrayList<SceneNode>(count);
        final var roots = new ArrayList<SceneNode>();
        final var childrenLists = new ArrayList<List<SceneNode>>(count);
        for (var i = 0; i < count; i++) {
            final var nodeData = data.get(i);
            final var parent = nodeData.parent() == NO_PARENT ? null : allNodes.get(nodeData.parent());
            final var children = new ArrayList<SceneNode>();
            final var node = new SceneNode(i, nodeData.name(), parent, Collections.unmodifiableList(children),
                    nodeData.localTransform());
            allNodes.add(node);
            childrenLists.add(children);
            if (parent == null) {
                roots.add(node);
            } else {
                childrenLists.get(nodeData.parent()).add(node);
            }
        }
        nodes = Collections.unmodifiableList(allNodes);
        rootNodes = Collections.unmodifiableList(roots);
        animations = List.copyOf(newAnimations);
    }

    /**
     * Gets the number of nodes.
     *
     * @return number of nodes.
     */
    public int getNodeCount() {
        return nodes.size();
    }

    /**
     * Gets a node.
     *
     * @param index index of the node.
     * @return the node.
     * @throws IllegalArgumentException if there is no node with the given index.
     */
    public SceneNode getNode(final int index) {
        if (index < 0 || index >= nodes.size()) {
            throw new IllegalArgumentException("there is no node with index " + index);
        }
        return nodes.get(index);
    }

    /**
     * Gets all the nodes.
     *
     * @return unmodifiable list of nodes sorted by index.
     */
    public List<SceneNode> getNodes() {
        return nodes;
    }

    /**
     * Gets the nodes without a parent.
     *
     * @return unmodifiable list of root nodes sorted by index.
     */
    public List<SceneNode> getRootNodes() {
        return rootNodes;
    }

    /**
     * Gets the animations.
     *
     * @return unmodifiable list of animations in order of addition.
     */
    public List<Animation> getAnimations() {
        return animations;
    }

    /**
     * Builds a {@link Scene} by adding its nodes, each one after its parent, and its animations, each one after the
     * nodes that it animates.
     * <p>
     * A builder is not safe for several threads. It can still be used after {@link #build()}, which does not change
     * the scenes already built.
     */
    public static final class Builder {

        /**
         * Data of the nodes added so far, sorted by index.
         */
        private final List<NodeData> data = new ArrayList<>();

        /**
         * Animations added so far, in order of addition.
         */
        private final List<Animation> animations = new ArrayList<>();

        /**
         * Adds a node.
         *
         * @param name           name of the node, or null if it has none.
         * @param parent         index of the parent, which must have been added already, or {@link Scene#NO_PARENT}
         *                       for a root.
         * @param localTransform local transform of the node, relative to its parent.
         * @return index of the new node.
         * @throws IllegalArgumentException if the parent has not been added or the local transform is null.
         */
        public int addNode(final String name, final int parent, final NodeTransform localTransform) {
            final var index = data.size();
            if (parent != NO_PARENT && (parent < 0 || parent >= index)) {
                throw new IllegalArgumentException("parent " + parent + " has not been added");
            }
            if (localTransform == null) {
                throw new IllegalArgumentException("localTransform must not be null");
            }
            data.add(new NodeData(name, parent, localTransform));
            return index;
        }

        /**
         * Adds an animation.
         *
         * @param animation animation, whose channels must refer to nodes that have been added already.
         * @return index of the new animation.
         * @throws IllegalArgumentException if the animation is null or one of its channels animates a node that has
         *                                  not been added.
         */
        public int addAnimation(final Animation animation) {
            if (animation == null) {
                throw new IllegalArgumentException("animation must not be null");
            }
            // nodes are the only type of target, and channels do not allow negative indices
            for (final var channel : animation.getChannels()) {
                if (channel.getTargetIndex() >= data.size()) {
                    throw new IllegalArgumentException("the animation uses node " + channel.getTargetIndex()
                            + ", which the builder does not have yet");
                }
            }
            final var index = animations.size();
            animations.add(animation);
            return index;
        }

        /**
         * Builds a scene with the nodes and animations added so far.
         *
         * @return a new scene.
         */
        public Scene build() {
            return new Scene(data, animations);
        }
    }

    /**
     * Data of a node that has not been built yet.
     *
     * @param name           name of the node, or null.
     * @param parent         index of the parent, or {@link Scene#NO_PARENT}.
     * @param localTransform local transform of the node.
     */
    private record NodeData(String name, int parent, NodeTransform localTransform) {
    }
}
