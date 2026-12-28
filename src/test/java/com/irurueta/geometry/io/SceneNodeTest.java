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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Tests of {@link SceneNode}.
 */
class SceneNodeTest {

    /**
     * Name of the root.
     */
    private static final String ROOT_NAME = "root";

    /**
     * Index of the root.
     */
    private static final int ROOT = 0;

    /**
     * Index of the first child of the root.
     */
    private static final int FIRST_CHILD = 1;

    /**
     * Index of the child of the first child.
     */
    private static final int GRAND_CHILD = 2;

    /**
     * Index of the second child of the root.
     */
    private static final int SECOND_CHILD = 3;

    /**
     * Vertical field of view of the sample camera in radians.
     */
    private static final double FIELD_OF_VIEW = 1.0;

    /**
     * Near plane of the sample camera.
     */
    private static final double NEAR = 0.1;

    /**
     * Far plane of the sample camera.
     */
    private static final double FAR = 10.0;

    /**
     * A node has the index it was added with.
     */
    @Test
    void getIndex_whenRead_returnsPositionInScene() {
        final var scene = createScene();

        assertEquals(SECOND_CHILD, scene.getNode(SECOND_CHILD).getIndex());
    }

    /**
     * The name is the one given.
     */
    @Test
    void getName_whenNodeHasName_returnsIt() {
        assertEquals(ROOT_NAME, createScene().getNode(ROOT).getName());
    }

    /**
     * The name can be absent.
     */
    @Test
    void getName_whenNodeHasNoName_returnsNull() {
        assertNull(createScene().getNode(FIRST_CHILD).getName());
    }

    /**
     * A root has no parent.
     */
    @Test
    void getParent_whenRoot_returnsNull() {
        assertNull(createScene().getNode(ROOT).getParent());
    }

    /**
     * A child refers to its parent.
     */
    @Test
    void getParent_whenChild_returnsParent() {
        final var scene = createScene();

        assertSame(scene.getNode(FIRST_CHILD), scene.getNode(GRAND_CHILD).getParent());
        assertSame(scene.getNode(ROOT), scene.getNode(SECOND_CHILD).getParent());
    }

    /**
     * Children are the direct ones, in order.
     */
    @Test
    void getChildren_whenNodeHasChildren_returnsThemSortedByIndex() {
        final var scene = createScene();

        assertEquals(List.of(scene.getNode(FIRST_CHILD), scene.getNode(SECOND_CHILD)),
                scene.getNode(ROOT).getChildren());
    }

    /**
     * A leaf has no children.
     */
    @Test
    void getChildren_whenLeaf_returnsEmptyList() {
        assertEquals(List.of(), createScene().getNode(GRAND_CHILD).getChildren());
    }

    /**
     * The list of children cannot be changed.
     */
    @Test
    void getChildren_whenListIsChanged_throwsUnsupportedOperationException() {
        final var children = createScene().getNode(ROOT).getChildren();

        assertThrows(UnsupportedOperationException.class, children::removeFirst);
    }

    /**
     * The local transform is the one given.
     */
    @Test
    void getLocalTransform_whenRead_returnsGivenTransform() {
        final var transform = NodeTransform.ofTranslationRotationScale(new double[]{1.0, 2.0, 3.0}, null, null);
        final var builder = new Scene.Builder();
        final var index = builder.addNode(null, Scene.NO_PARENT, transform);

        final var node = builder.build().getNode(index);

        assertSame(transform, node.getLocalTransform());
    }

    /**
     * A node has no camera unless one is set.
     */
    @Test
    void getCameraIndex_whenNoCameraIsSet_returnsNoCamera() {
        assertEquals(Scene.NO_CAMERA, createScene().getNode(ROOT).getCameraIndex());
    }

    /**
     * A node without a camera returns null.
     */
    @Test
    void getCamera_whenNoCameraIsSet_returnsNull() {
        assertNull(createScene().getNode(ROOT).getCamera());
    }

    /**
     * The camera of a node is the one set.
     */
    @Test
    void getCamera_whenCameraIsSet_returnsItAndItsIndex() {
        final var builder = new Scene.Builder();
        final var index = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        builder.addCamera(SceneCamera.perspective(null, FIELD_OF_VIEW, NEAR, FAR));
        final var camera = SceneCamera.perspective(ROOT_NAME, FIELD_OF_VIEW, NEAR, FAR);
        builder.setNodeCamera(index, builder.addCamera(camera));

        final var node = builder.build().getNode(index);

        assertEquals(1, node.getCameraIndex());
        assertSame(camera, node.getCamera());
    }

    /**
     * Nodes are visible by default.
     */
    @Test
    void isVisible_whenNotSet_returnsTrue() {
        assertTrue(createScene().getNode(ROOT).isVisible());
    }

    /**
     * The visibility of a node does not depend on its ancestors.
     */
    @Test
    void isVisible_whenParentIsHidden_returnsOwnVisibility() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(null, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var child = builder.addNode(null, root, NodeTransform.IDENTITY);
        builder.setNodeVisible(root, false);

        final var scene = builder.build();

        assertFalse(scene.getNode(root).isVisible());
        assertTrue(scene.getNode(child).isVisible());
    }

    /**
     * Creates a scene with a root, two children and a child of the first one.
     *
     * @return the scene.
     */
    private static Scene createScene() {
        final var builder = new Scene.Builder();
        final var root = builder.addNode(ROOT_NAME, Scene.NO_PARENT, NodeTransform.IDENTITY);
        final var child = builder.addNode(null, root, NodeTransform.IDENTITY);
        builder.addNode(null, child, NodeTransform.IDENTITY);
        builder.addNode(null, root, NodeTransform.IDENTITY);
        return builder.build();
    }
}
