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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.ThreeDSMaterial;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeDSChunkBuilder}.
 */
class ThreeDSChunkBuilderTest {

    /**
     * Tolerance used to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-5f;

    /**
     * Default maximum number of vertices in a chunk.
     */
    private static final int MAX_VERTICES = 65535;

    /**
     * Number of faces of the large object.
     */
    private static final int LARGE_FACES = 65535;

    /**
     * Number of vertices of the large object.
     */
    private static final int LARGE_VERTICES = LARGE_FACES * 3;

    /**
     * Number of corners of a face.
     */
    private static final int CORNERS = 3;

    /**
     * Number of vertices of a cube corner.
     */
    private static final int CORNER_VERTICES = 4;

    /**
     * Name of the object.
     */
    private static final String NAME = "Box01";

    /**
     * Maximum number of vertices that fits exactly one face.
     */
    private static final int ONE_FACE = 3;

    /**
     * Maximum number of vertices that does not fit two faces.
     */
    private static final int ALMOST_TWO_FACES = 4;

    /**
     * Number of faces of the splitting tests.
     */
    private static final int SPLIT_FACES = 4;

    /**
     * Number of chunks of the large object.
     */
    private static final int LARGE_CHUNKS = 3;

    /**
     * Value of an arbitrary coordinate.
     */
    private static final float FIVE = 5.0f;

    /**
     * Value of an arbitrary coordinate.
     */
    private static final float SEVEN = 7.0f;

    /**
     * Value of an arbitrary coordinate.
     */
    private static final float NEG_TWO = -2.0f;

    /**
     * Value of an arbitrary coordinate.
     */
    private static final float HALF = 0.5f;

    /**
     * Value of an arbitrary coordinate.
     */
    private static final float QUARTER = 0.25f;

    /**
     * Value of an arbitrary coordinate.
     */
    private static final float EIGHTH = 0.125f;

    /**
     * Number of materials of the multiple material tests.
     */
    private static final int MATERIALS = 2;

    /**
     * Checks that constructor when not positive maximum throws illegal argument exception.
     */
    @Test
    void constructor_whenNotPositiveMaximum_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new ThreeDSChunkBuilder(0));
    }

    /**
     * Checks that hasNext when not started returns false.
     */
    @Test
    void hasNext_whenNotStarted_returnsFalse() {
        assertFalse(new ThreeDSChunkBuilder(MAX_VERTICES).hasNext());
    }

    /**
     * Checks that next when one material returns one chunk with everything.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenOneMaterial_returnsOneChunkWithEverything() throws GeometryDataException {
        final var material = new ThreeDSMaterial("mat");
        final var mesh = cornerMesh(new int[]{0, 0}, new int[]{1, 1});
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of(material));

        assertTrue(builder.hasNext());
        final var chunk = builder.next();
        assertFalse(builder.hasNext());

        assertSame(material, chunk.getMaterial());
        assertEquals(NAME, chunk.getName());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertEquals(CORNERS * 2, chunk.getIndicesData().length);
        assertTrue(chunk.isNormalsDataAvailable());
        assertEquals(chunk.getVerticesCoordinatesData().length, chunk.getNormalsData().length);
        assertFalse(chunk.isTextureCoordinatesDataAvailable());
    }

    /**
     * Checks that next when several materials and none returns chunks in order of first appearance.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenSeveralMaterialsAndNone_returnsChunksInOrderOfFirstAppearance() throws GeometryDataException {
        final var first = new ThreeDSMaterial("a");
        final var second = new ThreeDSMaterial("b");
        final var mesh = new ThreeDSMesh();
        fillTriangles(mesh, CORNERS);
        mesh.getMaterials()[0] = 1;
        mesh.getMaterials()[1] = -1;
        mesh.getMaterials()[2] = 0;
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of(first, second));

        final var chunks = new ArrayList<DataChunk>();
        while (builder.hasNext()) {
            chunks.add(builder.next());
        }

        assertEquals(CORNERS, chunks.size());
        assertSame(second, chunks.get(0).getMaterial());
        assertNull(chunks.get(1).getMaterial());
        assertSame(first, chunks.get(2).getMaterial());
        for (final var chunk : chunks) {
            assertEquals(CORNERS, chunk.getIndicesData().length);
        }
    }

    /**
     * Checks that next when material index out of range returns chunk without material.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenMaterialIndexOutOfRange_returnsChunkWithoutMaterial() throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        fillTriangles(mesh, 1);
        mesh.getMaterials()[0] = MATERIALS;
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of());

        assertNull(builder.next().getMaterial());
    }

    /**
     * Checks that next when smoothed corner faces shares vertices.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenSmoothedCornerFaces_sharesVertices() throws GeometryDataException {
        final var mesh = cornerMesh(new int[]{0, 0}, new int[]{1, 1});
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of(new ThreeDSMaterial()));

        final var chunk = builder.next();

        assertEquals(CORNER_VERTICES * CORNERS, chunk.getVerticesCoordinatesData().length);
        final var indices = chunk.getIndicesData();
        assertEquals(indices[0], indices[3]);
    }

    /**
     * Checks that next when flat corner faces does not share vertices.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenFlatCornerFaces_doesNotShareVertices() throws GeometryDataException {
        final var mesh = cornerMesh(new int[]{0, 0}, new int[]{1, 2});
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of(new ThreeDSMaterial()));

        final var chunk = builder.next();

        assertEquals((CORNER_VERTICES + 2) * CORNERS, chunk.getVerticesCoordinatesData().length);
    }

    /**
     * Checks that next when vertex is unused does not write it.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenVertexIsUnused_doesNotWriteIt() throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        mesh.setVertexCount(CORNER_VERTICES);
        mesh.ensureCoordsCapacity(CORNER_VERTICES);
        System.arraycopy(new float[]{0, 0, 0, 1, 0, 0, FIVE, FIVE, FIVE, 0, 1, 0}, 0, mesh.getCoords(), 0,
                CORNER_VERTICES * CORNERS);
        mesh.setFaceCount(1);
        mesh.ensureFaceCapacity(1);
        System.arraycopy(new int[]{0, 1, 3}, 0, mesh.getFaces(), 0, CORNERS);
        mesh.getMaterials()[0] = -1;
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of());

        final var chunk = builder.next();

        assertEquals(CORNERS * CORNERS, chunk.getVerticesCoordinatesData().length);
        assertEquals(1.0f, chunk.getMaxX(), 0.0f);
        assertEquals(1.0f, chunk.getMaxY(), 0.0f);
        assertEquals(0.0f, chunk.getMaxZ(), 0.0f);
    }

    /**
     * Checks that next when texture coordinates follow their vertex.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenTextureCoordinates_followTheirVertex() throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        fillTriangles(mesh, 1);
        mesh.setHasTexCoords(true);
        mesh.ensureTexCoordsCapacity(CORNERS);
        System.arraycopy(new float[]{HALF, QUARTER, EIGHTH, 1.0f, 0.0f, FIVE}, 0, mesh.getTexCoords(), 0, CORNERS * 2);
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of());

        final var chunk = builder.next();

        final var tex = chunk.getTextureCoordinatesData();
        final var coords = chunk.getVerticesCoordinatesData();
        assertEquals(CORNERS * 2, tex.length);
        for (var i = 0; i < CORNERS; i++) {
            // vertex i of the mesh has x equal to its index (see fillTriangles)
            final var original = (int) coords[i * CORNERS];
            assertEquals(mesh.getTexCoords()[original * 2], tex[i * 2], 0.0f);
            assertEquals(mesh.getTexCoords()[original * 2 + 1], tex[i * 2 + 1], 0.0f);
        }
    }

    /**
     * Checks that next when several vertices sets bounds.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenSeveralVertices_setsBounds() throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        mesh.setName(NAME);
        mesh.setVertexCount(CORNERS);
        mesh.ensureCoordsCapacity(CORNERS);
        System.arraycopy(new float[]{NEG_TWO, 1, SEVEN, FIVE, NEG_TWO, 0, 0, SEVEN, NEG_TWO}, 0, mesh.getCoords(),
                0, CORNERS * CORNERS);
        mesh.setFaceCount(1);
        mesh.ensureFaceCapacity(1);
        System.arraycopy(new int[]{0, 1, 2}, 0, mesh.getFaces(), 0, CORNERS);
        mesh.getMaterials()[0] = -1;
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of());

        final var chunk = builder.next();

        assertEquals(NEG_TWO, chunk.getMinX(), ABSOLUTE_ERROR);
        assertEquals(NEG_TWO, chunk.getMinY(), ABSOLUTE_ERROR);
        assertEquals(NEG_TWO, chunk.getMinZ(), ABSOLUTE_ERROR);
        assertEquals(FIVE, chunk.getMaxX(), ABSOLUTE_ERROR);
        assertEquals(SEVEN, chunk.getMaxY(), ABSOLUTE_ERROR);
        assertEquals(SEVEN, chunk.getMaxZ(), ABSOLUTE_ERROR);
        assertEquals(NAME, chunk.getName());
    }

    /**
     * Checks that next when maximum is one face splits every triangle.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenMaximumIsOneFace_splitsEveryTriangle() throws GeometryDataException {
        assertSplit(ONE_FACE, SPLIT_FACES);
    }

    /**
     * Checks that next when maximum does not fit two faces splits every triangle.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenMaximumDoesNotFitTwoFaces_splitsEveryTriangle() throws GeometryDataException {
        assertSplit(ALMOST_TWO_FACES, SPLIT_FACES);
    }

    /**
     * Checks that next when maximum is large returns one chunk.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenMaximumIsLarge_returnsOneChunk() throws GeometryDataException {
        assertSplit(MAX_VERTICES, 1);
    }

    /**
     * Checks that next when maximum is below one face still returns every triangle.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenMaximumIsBelowOneFace_stillReturnsEveryTriangle() throws GeometryDataException {
        assertSplit(1, SPLIT_FACES);
    }

    /**
     * Checks that next when builder is reused builds second mesh.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenBuilderIsReused_buildsSecondMesh() throws GeometryDataException {
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        final var large = new ThreeDSMesh();
        fillTriangles(large, SPLIT_FACES);
        builder.start(large, List.of());
        assertEquals(SPLIT_FACES * CORNERS, builder.next().getIndicesData().length);
        assertFalse(builder.hasNext());

        final var small = new ThreeDSMesh();
        fillTriangles(small, 1);
        small.setName(NAME);
        builder.start(small, List.of());
        final var chunk = builder.next();

        assertFalse(builder.hasNext());
        assertEquals(CORNERS, chunk.getIndicesData().length);
        assertEquals(NAME, chunk.getName());
    }

    /**
     * Checks that next when object of maximum faces splits in chunks of at most maximum vertices.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenObjectOfMaximumFaces_splitsInChunksOfAtMostMaximumVertices() throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        fillTriangles(mesh, LARGE_FACES);
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of());

        var chunks = 0;
        var vertices = 0;
        while (builder.hasNext()) {
            final var chunk = builder.next();
            final var count = chunk.getVerticesCoordinatesData().length / CORNERS;
            assertTrue(count <= MAX_VERTICES);
            vertices += count;
            chunks++;
        }

        assertEquals(LARGE_CHUNKS, chunks);
        assertEquals(LARGE_VERTICES, vertices);
    }

    /**
     * Checks that next when maximum is above initial capacity grows arrays.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenMaximumIsAboveInitialCapacity_growsArrays() throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        fillTriangles(mesh, LARGE_FACES);
        mesh.setHasTexCoords(true);
        mesh.ensureTexCoordsCapacity(1);
        mesh.ensureTexCoordsCapacity(LARGE_VERTICES);
        final var builder = new ThreeDSChunkBuilder(Integer.MAX_VALUE);
        builder.start(mesh, List.of());

        final var chunk = builder.next();

        assertFalse(builder.hasNext());
        assertEquals(LARGE_VERTICES, chunk.getVerticesCoordinatesData().length / CORNERS);
        assertEquals(LARGE_VERTICES * 2, chunk.getTextureCoordinatesData().length);
        assertEquals(LARGE_VERTICES, chunk.getIndicesData().length);
    }

    /**
     * Checks that an object with texture coordinates is converted after an object without them made the arrays grow
     * over their initial capacity.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenTexturedAfterArraysGrewWithoutTextureCoordinates_returnsTextureCoordinates()
            throws GeometryDataException {
        final var builder = new ThreeDSChunkBuilder(Integer.MAX_VALUE);
        final var plain = new ThreeDSMesh();
        fillTriangles(plain, LARGE_FACES);
        builder.start(plain, List.of());
        assertFalse(builder.next().isTextureCoordinatesDataAvailable());

        final var textured = new ThreeDSMesh();
        fillTriangles(textured, LARGE_FACES);
        textured.setHasTexCoords(true);
        textured.ensureTexCoordsCapacity(LARGE_VERTICES);
        builder.start(textured, List.of());

        final var chunk = builder.next();

        assertFalse(builder.hasNext());
        assertEquals(LARGE_VERTICES * 2, chunk.getTextureCoordinatesData().length);
    }

    /**
     * Checks that next when normals differ only in z does not share vertices.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenNormalsDifferOnlyInZ_doesNotShareVertices() throws GeometryDataException {
        final var mesh = cornerMesh(new int[]{0, 0}, new int[]{1, 2});
        // second face has the opposite winding of the first one, so the normals differ only in z
        System.arraycopy(new int[]{0, 2, 1, 0, 1, 2}, 0, mesh.getFaces(), 0, 2 * CORNERS);
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        builder.start(mesh, List.of());

        final var chunk = builder.next();

        assertEquals(2 * CORNERS * CORNERS, chunk.getVerticesCoordinatesData().length);
    }

    /**
     * Checks that next when no texture coordinates after textured omits them.
     *
     * @throws GeometryDataException if conversion fails.
     */
    @Test
    void next_whenNoTextureCoordinatesAfterTextured_omitsThem() throws GeometryDataException {
        final var builder = new ThreeDSChunkBuilder(MAX_VERTICES);
        final var textured = new ThreeDSMesh();
        fillTriangles(textured, 1);
        textured.setHasTexCoords(true);
        textured.ensureTexCoordsCapacity(CORNERS);
        builder.start(textured, List.of());
        assertTrue(builder.next().isTextureCoordinatesDataAvailable());

        final var plain = new ThreeDSMesh();
        fillTriangles(plain, 1);
        builder.start(plain, List.of());

        assertFalse(builder.next().isTextureCoordinatesDataAvailable());
    }

    /**
     * Builds an object of independent triangles (no shared vertices) with the given maximum number of vertices in a
     * chunk and checks that no triangle is lost.
     *
     * @param max            maximum number of vertices in a chunk.
     * @param expectedChunks expected number of chunks.
     * @throws GeometryDataException if conversion fails.
     */
    private static void assertSplit(final int max, final int expectedChunks) throws GeometryDataException {
        final var mesh = new ThreeDSMesh();
        fillTriangles(mesh, SPLIT_FACES);
        final var builder = new ThreeDSChunkBuilder(max);
        builder.start(mesh, List.of());

        var chunks = 0;
        var indices = 0;
        while (builder.hasNext()) {
            final var chunk = builder.next();
            assertTrue(chunk.getVerticesCoordinatesData().length / CORNERS <= Math.max(max, CORNERS));
            indices += chunk.getIndicesData().length;
            chunks++;
        }

        assertEquals(expectedChunks, chunks);
        assertEquals(SPLIT_FACES * CORNERS, indices);
    }

    /**
     * Fills a mesh with independent triangles. Vertex {@code i} has x equal to {@code i}, and y and z are chosen so
     * that every triangle is valid. Every face has no material and no smoothing group.
     *
     * @param mesh  mesh to fill.
     * @param faces number of triangles.
     */
    private static void fillTriangles(final ThreeDSMesh mesh, final int faces) {
        final var vertices = faces * CORNERS;
        mesh.setVertexCount(vertices);
        mesh.ensureCoordsCapacity(vertices);
        final var coords = mesh.getCoords();
        for (var i = 0; i < vertices; i++) {
            coords[i * CORNERS] = i;
            coords[i * CORNERS + 1] = i % CORNERS == 1 ? 1.0f : 0.0f;
            coords[i * CORNERS + 2] = i % CORNERS == 2 ? 1.0f : 0.0f;
        }
        mesh.setFaceCount(faces);
        mesh.ensureFaceCapacity(faces);
        for (var f = 0; f < faces; f++) {
            for (var c = 0; c < CORNERS; c++) {
                mesh.getFaces()[f * CORNERS + c] = f * CORNERS + c;
            }
            mesh.getMaterials()[f] = -1;
        }
    }

    /**
     * Builds two faces of a cube corner that share two vertices.
     *
     * @param materials material index of each face.
     * @param groups    smoothing group of each face.
     * @return mesh.
     */
    private static ThreeDSMesh cornerMesh(final int[] materials, final int[] groups) {
        final var mesh = new ThreeDSMesh();
        mesh.setName(NAME);
        mesh.setVertexCount(CORNER_VERTICES);
        mesh.ensureCoordsCapacity(CORNER_VERTICES);
        System.arraycopy(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1}, 0, mesh.getCoords(), 0,
                CORNER_VERTICES * CORNERS);
        mesh.setFaceCount(2);
        mesh.ensureFaceCapacity(2);
        System.arraycopy(new int[]{0, 2, 1, 0, 1, 3}, 0, mesh.getFaces(), 0, 2 * CORNERS);
        System.arraycopy(materials, 0, mesh.getMaterials(), 0, 2);
        mesh.setHasGroups(true);
        System.arraycopy(groups, 0, mesh.getGroups(), 0, 2);
        return mesh;
    }
}
