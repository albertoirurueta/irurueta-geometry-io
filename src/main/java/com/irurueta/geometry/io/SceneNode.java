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

import java.util.List;

/**
 * Node of the hierarchy of a {@link Scene}.
 * <p>
 * Instances are created by {@link Scene.Builder#build()} and are immutable, hence they can be shared by several
 * threads.
 */
public final class SceneNode {

    /**
     * Index of this node in its scene.
     */
    private final int index;

    /**
     * Name of this node, or null if it has none.
     */
    private final String name;

    /**
     * Parent of this node, or null if it is a root.
     */
    private final SceneNode parent;

    /**
     * Unmodifiable view of the children of this node.
     */
    private final List<SceneNode> children;

    /**
     * Local transform of this node, relative to its parent.
     */
    private final NodeTransform localTransform;

    /**
     * Index of the camera of this node, or {@link Scene#NO_CAMERA}.
     */
    private final int cameraIndex;

    /**
     * Camera of this node, or null if it has none.
     */
    private final SceneCamera camera;

    /**
     * Visibility of this node in the rest pose.
     */
    private final boolean visible;

    /**
     * Morph weights of this node in the rest pose, empty if it has no morph targets.
     */
    private final double[] morphWeights;

    /**
     * Constructor.
     *
     * @param index    index of the node in its scene.
     * @param parent   parent of the node, or null for a root.
     * @param children unmodifiable view of the children. The scene completes it before it is published.
     * @param data     name, local transform, camera index, visibility and morph weights of the node.
     * @param camera   camera of the node, or null.
     */
    SceneNode(final int index, final SceneNode parent, final List<SceneNode> children, final Scene.NodeData data,
              final SceneCamera camera) {
        this.index = index;
        this.parent = parent;
        this.children = children;
        name = data.name();
        localTransform = data.localTransform();
        cameraIndex = data.camera();
        visible = data.visible();
        morphWeights = data.morphWeights();
        this.camera = camera;
    }

    /**
     * Gets the index of this node in its scene.
     *
     * @return index of this node, which is greater than that of its parent.
     */
    public int getIndex() {
        return index;
    }

    /**
     * Gets the name of this node.
     *
     * @return name of this node, or null if it has none.
     */
    public String getName() {
        return name;
    }

    /**
     * Gets the parent of this node.
     *
     * @return parent of this node, or null if it is a root.
     */
    public SceneNode getParent() {
        return parent;
    }

    /**
     * Gets the children of this node.
     *
     * @return unmodifiable list of children sorted by index, empty if there are none.
     */
    public List<SceneNode> getChildren() {
        return children;
    }

    /**
     * Gets the local transform of this node, relative to its parent.
     *
     * @return local transform of this node.
     */
    public NodeTransform getLocalTransform() {
        return localTransform;
    }

    /**
     * Gets the index of the camera of this node.
     *
     * @return index of the camera in {@link Scene#getCameras()}, or {@link Scene#NO_CAMERA} if it has none.
     */
    public int getCameraIndex() {
        return cameraIndex;
    }

    /**
     * Gets the camera of this node.
     *
     * @return camera of this node, or null if it has none.
     */
    public SceneCamera getCamera() {
        return camera;
    }

    /**
     * Indicates whether this node is visible in the rest pose, without taking its ancestors into account.
     *
     * @return false if this node is hidden, true otherwise, which is the default.
     */
    public boolean isVisible() {
        return visible;
    }

    /**
     * Gets the number of morph targets of this node.
     *
     * @return number of morph targets, 0 if it has none.
     */
    public int getMorphTargetCount() {
        return morphWeights.length;
    }

    /**
     * Gets the weights of the morph targets of this node in the rest pose.
     *
     * @return copy of the weights, one per morph target, empty if there are none.
     */
    public double[] getMorphWeights() {
        return morphWeights.clone();
    }
}
