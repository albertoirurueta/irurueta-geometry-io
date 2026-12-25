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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * Meshes and sources shared by the tests of simplification.
 */
final class SimplifierTestData {

    /**
     * Radius of the icospheres.
     */
    static final double RADIUS = 2.0;

    /**
     * Number of cells of each side of a grid.
     */
    static final int CELLS = 10;

    /**
     * Number of triangles of a grid.
     */
    static final int GRID_TRIANGLES = 2 * CELLS * CELLS;

    /**
     * Number of vertices of a grid.
     */
    static final int GRID_VERTICES = (CELLS + 1) * (CELLS + 1);

    /**
     * Target ratio used to simplify.
     */
    static final double RATIO = 0.1;

    /**
     * Name of the texture of textured meshes.
     */
    static final String TEXTURE_NAME = "hierronegro.jpg";

    /**
     * Number of values of a coordinate.
     */
    private static final int XYZ = 3;

    /**
     * Constructor.
     */
    private SimplifierTestData() {
    }

    /**
     * Creates a simplifier keeping a tenth of the triangles.
     *
     * @return a new simplifier.
     */
    static ChunkSimplifier simplifier() {
        final var result = new ChunkSimplifier();
        result.setTargetRatio(RATIO);
        return result;
    }

    /**
     * Creates a flat indexed square grid of side 1.
     *
     * @param x x coordinate of its left side.
     * @return a new chunk.
     */
    static DataChunk grid(final float x) {
        final var coords = new float[GRID_VERTICES * XYZ];
        var n = 0;
        for (var j = 0; j <= CELLS; j++) {
            for (var i = 0; i <= CELLS; i++) {
                coords[n++] = x + (float) i / CELLS;
                coords[n++] = (float) j / CELLS;
                coords[n++] = 0.0f;
            }
        }
        final var indices = new int[GRID_TRIANGLES * XYZ];
        var k = 0;
        for (var j = 0; j < CELLS; j++) {
            for (var i = 0; i < CELLS; i++) {
                final var first = j * (CELLS + 1) + i;
                final var above = first + CELLS + 1;
                for (final var index : new int[]{first, first + 1, above + 1, first, above + 1, above}) {
                    indices[k++] = index;
                }
            }
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setIndicesData(indices);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setMinX(x);
        chunk.setMinY(0.0f);
        chunk.setMinZ(0.0f);
        chunk.setMaxX(x + 1.0f);
        chunk.setMaxY(1.0f);
        chunk.setMaxZ(0.0f);
        return chunk;
    }

    /**
     * Creates a sphere centred at the origin by subdividing an icosahedron.
     *
     * @param subdivisions number of times each triangle is divided into four.
     * @return a new indexed chunk.
     */
    static DataChunk icosphere(final int subdivisions) {
        final var t = (1.0 + Math.sqrt(5.0)) / 2.0;
        final var vertices = new ArrayList<double[]>();
        for (final var v : new double[][]{{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0},
                {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t},
                {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}}) {
            vertices.add(onSphere(v[0], v[1], v[2]));
        }
        var faces = new int[]{0, 11, 5, 0, 5, 1, 0, 1, 7, 0, 7, 10, 0, 10, 11,
                1, 5, 9, 5, 11, 4, 11, 10, 2, 10, 7, 6, 7, 1, 8,
                3, 9, 4, 3, 4, 2, 3, 2, 6, 3, 6, 8, 3, 8, 9,
                4, 9, 5, 2, 4, 11, 6, 2, 10, 8, 6, 7, 9, 8, 1};
        for (var level = 0; level < subdivisions; level++) {
            final var middles = new HashMap<Long, Integer>();
            final var next = new int[faces.length * 4];
            var n = 0;
            for (var f = 0; f < faces.length; f += XYZ) {
                final var a = faces[f];
                final var b = faces[f + 1];
                final var c = faces[f + 2];
                final var ab = middle(a, b, vertices, middles);
                final var bc = middle(b, c, vertices, middles);
                final var ca = middle(c, a, vertices, middles);
                for (final var index : new int[]{a, ab, ca, b, bc, ab, c, ca, bc, ab, bc, ca}) {
                    next[n++] = index;
                }
            }
            faces = next;
        }
        final var coords = new float[vertices.size() * XYZ];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = (float) vertices.get(i / XYZ)[i % XYZ];
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setIndicesData(faces);
        return chunk;
    }

    /**
     * Creates a mocked reader of the provided chunks.
     *
     * @param chunks chunks of the source.
     * @return mocked reader.
     * @throws Exception never happens.
     */
    static GeometryReader reader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class);
        doAnswer(invocation -> iterator(chunks)).when(reader).read();
        return reader;
    }

    /**
     * Creates a mocked iterator of the provided chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked iterator.
     * @throws Exception never happens.
     */
    static DataChunkIterator iterator(final DataChunk... chunks) throws Exception {
        final Iterator<DataChunk> source = List.of(chunks).iterator();
        final var result = mock(DataChunkIterator.class);
        doAnswer(invocation -> source.hasNext()).when(result).hasNext();
        doAnswer(invocation -> source.next()).when(result).next();
        return result;
    }

    /**
     * Reads all the chunks of a file and closes its reader.
     *
     * @param reader reader of the file.
     * @return chunks of the file.
     * @throws Exception if reading fails.
     */
    static List<DataChunk> readAll(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (reader) {
            final var iter = reader.read();
            while (iter.hasNext()) {
                result.add(iter.next());
            }
        }
        return result;
    }

    /**
     * Reads a file and counts its triangles, closing its reader.
     *
     * @param reader reader of the file.
     * @return number of triangles.
     * @throws Exception if reading fails.
     */
    static int triangles(final GeometryReader reader) throws Exception {
        return readAll(reader).stream().mapToInt(chunk -> chunk.getIndicesData() == null
                ? chunk.getVerticesCoordinatesData().length / (XYZ * XYZ)
                : chunk.getIndicesData().length / XYZ).sum();
    }

    /**
     * Writes an indexed chunk as an OBJ file without materials.
     *
     * @param file  file to be written.
     * @param chunk indexed chunk.
     * @return the written file.
     * @throws IOException if the file cannot be written.
     */
    static Path writeObj(final Path file, final DataChunk chunk) throws IOException {
        final var text = new StringBuilder();
        appendVertices(text, chunk);
        final var indices = chunk.getIndicesData();
        for (var i = 0; i < indices.length; i += XYZ) {
            text.append("f ").append(indices[i] + 1).append(' ').append(indices[i + 1] + 1).append(' ')
                    .append(indices[i + 2] + 1).append('\n');
        }
        return Files.writeString(file, text);
    }

    /**
     * Writes a grid as an OBJ file with a textured material, its library and its image.
     *
     * @param folder folder where files are written.
     * @param image  image to be copied as texture.
     * @return the OBJ file.
     * @throws IOException if the files cannot be written.
     */
    static Path writeTexturedObj(final Path folder, final Path image) throws IOException {
        final var chunk = grid(0.0f);
        final var text = new StringBuilder("mtllib grid.mtl\n");
        appendVertices(text, chunk);
        final var coords = chunk.getVerticesCoordinatesData();
        for (var i = 0; i < coords.length; i += XYZ) {
            text.append(String.format(Locale.ROOT, "vt %f %f\n", coords[i], coords[i + 1]));
        }
        text.append("usemtl m\n");
        final var indices = chunk.getIndicesData();
        for (var i = 0; i < indices.length; i += XYZ) {
            text.append('f');
            for (var k = 0; k < XYZ; k++) {
                final var index = indices[i + k] + 1;
                text.append(' ').append(index).append('/').append(index);
            }
            text.append('\n');
        }
        Files.writeString(folder.resolve("grid.mtl"), "newmtl m\nKd 1 1 1\nmap_Kd " + TEXTURE_NAME + "\n");
        Files.copy(image, folder.resolve(TEXTURE_NAME), StandardCopyOption.REPLACE_EXISTING);
        return Files.writeString(folder.resolve("grid.obj"), text);
    }

    /**
     * Appends the vertices of a chunk in OBJ format.
     *
     * @param text  text of the file.
     * @param chunk chunk with the vertices.
     */
    private static void appendVertices(final StringBuilder text, final DataChunk chunk) {
        final var coords = chunk.getVerticesCoordinatesData();
        for (var i = 0; i < coords.length; i += XYZ) {
            text.append("v ").append(coords[i]).append(' ').append(coords[i + 1]).append(' ')
                    .append(coords[i + 2]).append('\n');
        }
    }
    /**
     * Gets the vertex at the middle of an edge of a sphere, creating it if needed.
     *
     * @param a        first vertex of the edge.
     * @param b        second vertex of the edge.
     * @param vertices vertices of the sphere.
     * @param middles  vertices already created for each edge.
     * @return index of the vertex.
     */
    private static int middle(final int a, final int b, final List<double[]> vertices,
                              final HashMap<Long, Integer> middles) {
        final var key = (long) Math.min(a, b) << Integer.SIZE | Math.max(a, b);
        return middles.computeIfAbsent(key, k -> {
            final var first = vertices.get(a);
            final var second = vertices.get(b);
            vertices.add(onSphere(first[0] + second[0], first[1] + second[1], first[2] + second[2]));
            return vertices.size() - 1;
        });
    }

    /**
     * Projects a point onto the sphere of the tests.
     *
     * @param x x coordinate.
     * @param y y coordinate.
     * @param z z coordinate.
     * @return projected point.
     */
    private static double[] onSphere(final double x, final double y, final double z) {
        final var scale = RADIUS / Math.sqrt(x * x + y * y + z * z);
        return new double[]{x * scale, y * scale, z * scale};
    }

}
