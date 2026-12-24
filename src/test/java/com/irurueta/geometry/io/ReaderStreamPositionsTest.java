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
package com.irurueta.geometry.io;

import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Tests that ASCII files whose vertices do not fit in the cache of stream positions are loaded correctly, as happens
 * with large files obtained from 3D reconstructions.
 */
class ReaderStreamPositionsTest {

    /**
     * Seed to shuffle the faces.
     */
    private static final long SEED = 1234L;

    /**
     * Number of vertices on each side of the grid.
     */
    private static final int SIDE = 40;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that every face has the expected vertices when faces refer to vertices in any order. The x coordinate of
     * each vertex is its index in the file.
     *
     * @param ply          true for PLY, false for OBJ.
     * @param streamed     true to stream the file, false to map it into memory.
     * @param maxPositions maximum number of stream positions.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @CsvSource({"false,false,1", "false,true,1", "false,true,50", "true,false,1", "true,true,1", "true,true,50"})
    void next_whenShuffledFacesAndFewStreamPositions_returnsExpectedVertices(
            final boolean ply, final boolean streamed, final long maxPositions) throws Exception {
        final var faces = createShuffledFaces();
        final var file = ply ? writePly(faces) : writeObj(faces);

        try (var reader = createReader(ply, maxPositions)) {
            if (streamed) {
                reader.setFileSizeLimitToKeepInMemory(0);
            }
            reader.setFile(file);

            final var iterator = reader.read();
            var count = 0;
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                final var coordinates = chunk.getVerticesCoordinatesData();
                for (final var index : chunk.getIndicesData()) {
                    final var expected = faces.get(count / TRIANGLE_VERTICES)[count % TRIANGLE_VERTICES];
                    assertEquals(expected, coordinates[TRIANGLE_VERTICES * index]);
                    count++;
                }
            }
            assertEquals(faces.size() * TRIANGLE_VERTICES, count);
        }
    }

    /**
     * Creates a loader.
     *
     * @param ply          true for PLY, false for OBJ.
     * @param maxPositions maximum number of stream positions.
     * @return a new loader.
     * @throws LockedException never happens.
     */
    private static GeometryReader createReader(final boolean ply, final long maxPositions) throws LockedException {
        if (ply) {
            final var reader = new PLYReader();
            reader.setMaxStreamPositions(maxPositions);
            return reader;
        }
        final var reader = new OBJReader();
        reader.setMaxStreamPositions(maxPositions);
        return reader;
    }

    /**
     * Creates the triangles of a grid in random order.
     *
     * @return zero-based vertex indices of each triangle.
     */
    private static List<int[]> createShuffledFaces() {
        final var faces = new ArrayList<int[]>();
        for (var y = 0; y < SIDE - 1; y++) {
            for (var x = 0; x < SIDE - 1; x++) {
                final var i = y * SIDE + x;
                faces.add(new int[]{i, i + 1, i + SIDE});
                faces.add(new int[]{i + 1, i + SIDE + 1, i + SIDE});
            }
        }
        Collections.shuffle(faces, new Random(SEED));
        return faces;
    }

    /**
     * Writes an OBJ file.
     *
     * @param faces zero-based vertex indices of each triangle.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeObj(final List<int[]> faces) throws IOException {
        final var sb = new StringBuilder();
        appendVertices(sb, "v ");
        for (final var face : faces) {
            sb.append("f ").append(face[0] + 1).append(' ').append(face[1] + 1).append(' ').append(face[2] + 1)
                    .append('\n');
        }
        return Files.writeString(tempDir.resolve("mesh.obj"), sb).toFile();
    }

    /**
     * Writes an ASCII PLY file.
     *
     * @param faces zero-based vertex indices of each triangle.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writePly(final List<int[]> faces) throws IOException {
        final var sb = new StringBuilder("ply\nformat ascii 1.0\nelement vertex ").append(SIDE * SIDE)
                .append("\nproperty float x\nproperty float y\nproperty float z\nelement face ").append(faces.size())
                .append("\nproperty list uchar int vertex_indices\nend_header\n");
        appendVertices(sb, "");
        for (final var face : faces) {
            sb.append("3 ").append(face[0]).append(' ').append(face[1]).append(' ').append(face[2]).append('\n');
        }
        return Files.writeString(tempDir.resolve("mesh.ply"), sb).toFile();
    }

    /**
     * Appends the vertices of the grid.
     *
     * @param sb     builder to append to.
     * @param prefix prefix of each line.
     */
    private static void appendVertices(final StringBuilder sb, final String prefix) {
        for (var i = 0; i < SIDE * SIDE; i++) {
            sb.append(prefix).append(i).append(' ').append(i % SIDE).append(" 0\n");
        }
    }
}
