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

import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import java.util.function.Function;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link StagedScene}.
 */
class StagedSceneTest {

    /**
     * Memory limit of the staging blocks.
     */
    private static final long LIMIT = 1024L * 1024L;

    /**
     * Number of corners of a triangle.
     */
    private static final int TRIANGLE_CORNERS = 3;

    /**
     * Index of the node of an instance.
     */
    private static final int NODE = 4;

    /**
     * Node index of an instance without node.
     */
    private static final int NO_NODE = -1;

    /**
     * Name of the mesh of tests.
     */
    private static final String MESH_NAME = "mesh";

    /**
     * Checks that an instance added without a node has none.
     *
     * @throws Exception if something fails.
     */
    @Test
    void add_whenNoNode_instanceHasNoNode() throws Exception {
        try (var scene = new StagedScene()) {
            scene.add(triangle(), null, MESH_NAME, null);

            final var instance = scene.getInstances().getFirst();

            assertEquals(NO_NODE, instance.node());
            assertNull(instance.transform());
            assertEquals(MESH_NAME, instance.name());
        }
    }

    /**
     * Checks that an instance keeps the values with which it has been added, node included.
     *
     * @throws Exception if something fails.
     */
    @Test
    void add_whenNode_instanceKeepsIt() throws Exception {
        try (var scene = new StagedScene()) {
            final var mesh = triangle();
            final var transform = new double[0];
            final Function<String, Material> materials = key -> null;

            scene.add(mesh, transform, MESH_NAME, materials, NODE);

            final var instance = scene.getInstances().getFirst();
            assertSame(mesh, instance.mesh());
            assertSame(transform, instance.transform());
            assertSame(materials, instance.materials());
            assertEquals(NODE, instance.node());
        }
    }

    /**
     * Checks that the instances cannot be modified from outside.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getInstances_whenModified_throwsUnsupportedOperationException() throws Exception {
        try (var scene = new StagedScene()) {
            scene.add(triangle(), null, null, null);
            final var instances = scene.getInstances();

            assertThrows(UnsupportedOperationException.class, instances::clear);
        }
    }

    /**
     * Checks that a new scene has no hierarchy.
     */
    @Test
    void getScene_whenNotSet_returnsNull() {
        try (var scene = new StagedScene()) {
            assertNull(scene.getScene());
        }
    }

    /**
     * Checks that the hierarchy that is set is returned.
     */
    @Test
    void setScene_whenScene_returnsIt() {
        final var nodes = new Scene.Builder().build();
        try (var scene = new StagedScene()) {
            scene.setScene(nodes);

            assertSame(nodes, scene.getScene());
        }
    }

    /**
     * Creates a mesh with one triangle.
     *
     * @return staged mesh.
     * @throws Exception if something fails.
     */
    private static StagedMesh<String> triangle() throws Exception {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(MESH_NAME, 1);
            stager.addPosition(0, 0, 0);
            stager.addPosition(1, 0, 0);
            stager.addPosition(0, 1, 0);
            stager.addPolygon("k", new int[]{0, 1, 2}, TRIANGLE_CORNERS);
            return stager.endMesh();
        }
    }
}
