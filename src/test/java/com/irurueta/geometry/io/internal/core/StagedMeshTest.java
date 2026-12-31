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

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link StagedMesh}.
 */
class StagedMeshTest {

    /**
     * Memory limit of the staging blocks.
     */
    private static final long LIMIT = 1024L;

    /**
     * Name of the mesh of the tests.
     */
    private static final String NAME = "mesh";

    /**
     * Number of components of a float color.
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Checks that a mesh without the optional arrays returns none of them.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void getters_whenNoOptionalArrays_returnNull() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            try (var mesh = stager.endMesh()) {
                assertNull(mesh.getFloatColors());
                assertNull(mesh.getOpacities());
                assertNull(mesh.getSecondTextureCoordinates());
                assertTrue(mesh.getAttributes().isEmpty());
            }
        }
    }

    /**
     * Checks that each new kind of array is returned by its getter and is not an attribute.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void getters_whenNewKindsDeclared_returnEachWithItsComponents() throws IOException, GeometryDataException {
        try (var stager = new MeshStager<String>(LIMIT)) {
            stager.beginMesh(NAME, 1);
            stager.useFloatColors(StagedMesh.BY_VERTEX);
            stager.useOpacities(StagedMesh.BY_VERTEX);
            stager.useSecondTextureCoordinates(StagedMesh.BY_VERTEX);
            try (var mesh = stager.endMesh()) {
                assertEquals(COLOR_COMPONENTS, mesh.getFloatColors().components());
                assertEquals(1, mesh.getOpacities().components());
                assertEquals(2, mesh.getSecondTextureCoordinates().components());
                assertNull(mesh.getColors());
                assertNull(mesh.getTextureCoordinates());
                assertTrue(mesh.getAttributes().isEmpty());
            }
        }
    }

    /**
     * Checks that closing deletes the files the mesh owns and keeps the borrowed ones.
     *
     * @throws IOException           if the test fails.
     * @throws GeometryDataException if the test fails.
     */
    @Test
    void close_whenOwnedAndBorrowedArrays_deletesOnlyTheOwnedFiles() throws IOException, GeometryDataException {
        try (var scene = new StagedScene(); var stager = new MeshStager<String>(LIMIT)) {
            final var staging = new ChunkStaging();
            scene.own(staging);
            staging.begin();
            staging.putFloat(1.0f);
            staging.end();
            stager.beginMesh(NAME, 1);
            stager.borrowOpacities(staging, 0, 1, StagedMesh.CONSTANT);
            final var mesh = stager.endMesh();
            final var positions = mesh.getPositions().staging().getPath();
            final var primitives = mesh.getPrimitives().getPath();
            mesh.close();
            mesh.close();
            assertFalse(Files.exists(positions));
            assertFalse(Files.exists(primitives));
            assertTrue(Files.exists(staging.getPath()));
        }
    }
}
