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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.ThreeDSChunk;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeDSMeshReader}, with both the memory mapped and the random access file accesses.
 */
class ThreeDSMeshReaderTest {

    /**
     * Number of bytes cut from the end of a file to truncate it.
     */
    private static final int TRUNCATED_BYTES = 8;

    /**
     * Name of the objects.
     */
    private static final String OBJECT_NAME = "obj";

    /**
     * Name of a known material.
     */
    private static final String RED = "red";

    /**
     * Name of another known material.
     */
    private static final String BLUE = "blue";

    /**
     * Name of a material that does not exist.
     */
    private static final String UNKNOWN = "unknown";

    /**
     * Index of the red material.
     */
    private static final int RED_INDEX = 0;

    /**
     * Index of the blue material.
     */
    private static final int BLUE_INDEX = 1;

    /**
     * Delta to compare floats.
     */
    private static final float DELTA = 0.0f;

    /**
     * Identifier of an unknown chunk.
     */
    private static final int UNKNOWN_CHUNK = 0x7777;

    /**
     * Number of vertices of a large object.
     */
    private static final int LARGE_VERTICES = 2000;

    /**
     * Number of faces of a large object.
     */
    private static final int LARGE_FACES = 1700;

    /**
     * Number of vertices of a quad.
     */
    private static final int QUAD_VERTEX_COUNT = 4;

    /**
     * Number of coordinates of a quad.
     */
    private static final int QUAD_COORDS_LENGTH = 12;

    /**
     * Number of face indices of a quad.
     */
    private static final int QUAD_FACES_LENGTH = 6;

    /**
     * Number of texture coordinates of a quad.
     */
    private static final int QUAD_UV_LENGTH = 8;

    /**
     * Positions of a quad: four points.
     */
    private static final float[] QUAD = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Two triangles of the quad.
     */
    private static final int[] QUAD_FACES = {0, 1, 2, 0, 2, 3};

    /**
     * Texture coordinates of the quad.
     */
    private static final float[] QUAD_UV = {0, 0, 1, 0, 1, 1, 0, 1};

    /**
     * Identity matrix.
     */
    private static final float[] IDENTITY = {1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0};

    /**
     * Matrix that mirrors the X axis.
     */
    private static final float[] MIRROR = {-1, 0, 0, 0, 1, 0, 0, 0, 1, 0, 0, 0};

    /**
     * Positions of the quad reflected through the plane x = 0.
     */
    private static final float[] QUAD_MIRRORED = {0, 0, 0, -1, 0, 0, -1, 1, 0, 0, 1, 0};

    /**
     * Matrix with a negative determinant whose local X axis is the world Y axis and whose origin is (1, 2, 3).
     */
    private static final float[] ROTATED_MIRROR = {0, 1, 0, 1, 0, 0, 0, 0, 1, 1, 2, 3};

    /**
     * Positions that MeshLab (lib3ds) returns for the quad with {@link #ROTATED_MIRROR}.
     */
    private static final float[] QUAD_ROTATED_MIRRORED = {0, 4, 0, 1, 4, 0, 1, 3, 0, 0, 3, 0};

    /**
     * Mirroring matrix whose origin makes the reflected coordinates overflow.
     */
    private static final float[] OVERFLOWING_MIRROR = {-1, 0, 0, 0, 1, 0, 0, 0, 1, 3e38f, 0, 0};

    /**
     * Materials by name.
     */
    private static final Map<String, Integer> MATERIALS = Map.of(RED, RED_INDEX, BLUE, BLUE_INDEX);

    /**
     * Folder for the files of each test.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a plain object is read and the file access is left at the end of the chunk.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenPlainObject_returnsMesh(final boolean mapped) throws IOException, GeometryDataException {
        final var file = write(new ThreeDSTestFileBuilder()
                .object(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)).build());
        final var mesh = new ThreeDSMesh();

        try (final var fileAccess = open(file, mapped)) {
            final var tri = locate(fileAccess);
            assertTrue(new ThreeDSMeshReader().read(fileAccess, tri, OBJECT_NAME, MATERIALS, mesh));

            assertEquals(OBJECT_NAME, mesh.getName());
            assertEquals(QUAD_VERTEX_COUNT, mesh.getVertexCount());
            assertEquals(2, mesh.getFaceCount());
            assertArrayEquals(QUAD, Arrays.copyOf(mesh.getCoords(), QUAD_COORDS_LENGTH), DELTA);
            assertArrayEquals(QUAD_FACES, Arrays.copyOf(mesh.getFaces(), QUAD_FACES_LENGTH));
            assertEquals(-1, mesh.getMaterials()[0]);
            assertEquals(-1, mesh.getMaterials()[1]);
            assertFalse(mesh.hasTexCoords());
            assertFalse(mesh.hasGroups());
            assertFalse(mesh.isMirrored());
            assertEquals(tri.getEndStreamPosition(), fileAccess.getPosition());
        }
    }

    /**
     * Checks that texture coordinates are kept when there is one for each point.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenTextureCoordinatesMatch_keepsThem(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .texCoords(QUAD_UV), mapped);

        assertTrue(mesh.hasTexCoords());
        assertArrayEquals(QUAD_UV, Arrays.copyOf(mesh.getTexCoords(), QUAD_UV_LENGTH), DELTA);
    }

    /**
     * Checks that texture coordinates are ignored when their count differs from the number of points.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenTextureCoordinatesCountDiffers_ignoresThem(final boolean mapped)
            throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .texCoords(0, 0, 1, 1), mapped);

        assertFalse(mesh.hasTexCoords());
    }

    /**
     * Checks that smoothing groups are read.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenSmoothingGroups_readsThem(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .smoothGroups(1L, 0xFFFFFFFFL), mapped);

        assertTrue(mesh.hasGroups());
        assertEquals(1, mesh.getGroups()[0]);
        assertEquals(-1, mesh.getGroups()[1]);
    }

    /**
     * Checks that several material groups assign materials, that the last group wins for a face in two groups and
     * that an unknown material name gives -1.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenMaterialGroups_assignsMaterials(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .materialGroup(RED, 0, 1).materialGroup(BLUE, 1), mapped);

        assertEquals(RED_INDEX, mesh.getMaterials()[0]);
        assertEquals(BLUE_INDEX, mesh.getMaterials()[1]);

        final var other = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .materialGroup(UNKNOWN, 0), mapped);

        assertEquals(-1, other.getMaterials()[0]);
        assertEquals(-1, other.getMaterials()[1]);
    }

    /**
     * Checks that a mirroring matrix reflects the points through the plane of the local Y and Z axes and keeps the
     * order of the faces.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenMirroredMatrix_reflectsPointsAndKeepsFaces(final boolean mapped)
            throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .matrix(MIRROR), mapped);

        assertTrue(mesh.isMirrored());
        assertArrayEquals(QUAD_MIRRORED, Arrays.copyOf(mesh.getCoords(), QUAD_COORDS_LENGTH), DELTA);
        assertArrayEquals(QUAD_FACES, Arrays.copyOf(mesh.getFaces(), QUAD_FACES_LENGTH));
    }

    /**
     * Checks that a mirroring matrix with rotated axes and an origin gives the positions that MeshLab returns.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenMirroredMatrixWithRotationAndOrigin_reflectsPointsAsMeshLab(final boolean mapped)
            throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .matrix(ROTATED_MIRROR), mapped);

        assertTrue(mesh.isMirrored());
        assertArrayEquals(QUAD_ROTATED_MIRRORED, Arrays.copyOf(mesh.getCoords(), QUAD_COORDS_LENGTH), DELTA);
        assertArrayEquals(QUAD_FACES, Arrays.copyOf(mesh.getFaces(), QUAD_FACES_LENGTH));
    }

    /**
     * Checks that a mirrored object whose reflected coordinates are not finite is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk cannot be located.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenReflectedCoordinateIsNotFinite_throwsGeometryDataException(final boolean mapped)
            throws IOException, GeometryDataException {
        final var file = write(new ThreeDSTestFileBuilder()
                .object(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                        .matrix(OVERFLOWING_MIRROR)).build());
        final var mesh = new ThreeDSMesh();

        try (final var fileAccess = open(file, mapped)) {
            final var tri = locate(fileAccess);
            assertThrows(GeometryDataException.class,
                    () -> new ThreeDSMeshReader().read(fileAccess, tri, OBJECT_NAME, MATERIALS, mesh));
        }
    }

    /**
     * Checks that a regular matrix keeps the points and the faces.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenRegularMatrix_keepsPointsAndFaces(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = readObject(new ThreeDSTestFileBuilder.ObjectSpec(OBJECT_NAME, QUAD, QUAD_FACES)
                .matrix(IDENTITY), mapped);

        assertFalse(mesh.isMirrored());
        assertArrayEquals(QUAD, Arrays.copyOf(mesh.getCoords(), QUAD_COORDS_LENGTH), DELTA);
        assertArrayEquals(QUAD_FACES, Arrays.copyOf(mesh.getFaces(), QUAD_FACES_LENGTH));
    }

    /**
     * Checks that chunks can appear in any order, and that unknown children are skipped.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenFacesBeforePointsAndUnknownChunks_readsMesh(final boolean mapped)
            throws IOException, GeometryDataException {
        final var unknown = chunk(UNKNOWN_CHUNK, new byte[]{1, 2, 3});
        final var mesh = readTri(concat(unknown, facesChunk(QUAD_FACES, unknown), unknown, pointsChunk(QUAD),
                texChunk(QUAD_UV)), mapped);

        assertEquals(QUAD_VERTEX_COUNT, mesh.getVertexCount());
        assertEquals(2, mesh.getFaceCount());
        assertTrue(mesh.hasTexCoords());
        assertArrayEquals(QUAD_FACES, Arrays.copyOf(mesh.getFaces(), QUAD_FACES_LENGTH));
    }

    /**
     * Checks that a repeated point array replaces the previous one.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenRepeatedPointArray_usesLast(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = readTri(concat(pointsChunk(0, 0, 0), pointsChunk(QUAD), facesChunk(QUAD_FACES)), mapped);

        assertEquals(QUAD_VERTEX_COUNT, mesh.getVertexCount());
    }

    /**
     * Checks that an object without faces returns false.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenNoFaces_returnsFalse(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = new ThreeDSMesh();

        assertFalse(read(pointsChunk(QUAD), mapped, mesh));
        assertEquals(0, mesh.getFaceCount());
    }

    /**
     * Checks that an object without points returns false.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenNoPoints_returnsFalse(final boolean mapped) throws IOException, GeometryDataException {
        assertFalse(read(facesChunk(QUAD_FACES), mapped, new ThreeDSMesh()));
    }

    /**
     * Checks that a non finite coordinate is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenCoordinateIsNotFinite_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var tri = concat(pointsChunk(Float.NaN, 0, 0), facesChunk(0, 0, 0));

        assertThrows(GeometryDataException.class, () -> readTri(tri, mapped));
    }

    /**
     * Checks that a face index out of range is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenFaceIndexOutOfRange_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var tri = concat(pointsChunk(QUAD), facesChunk(0, 1, 4));

        assertThrows(GeometryDataException.class, () -> readTri(tri, mapped));
    }

    /**
     * Checks that a face index of a material group out of range is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenMaterialGroupFaceOutOfRange_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var group = chunk(ThreeDSChunk.MSH_MAT_GROUP,
                concat(ThreeDSTestFileBuilder.name(RED), ThreeDSTestFileBuilder.ushort(1),
                        ThreeDSTestFileBuilder.ushort(2)));
        final var tri = concat(pointsChunk(QUAD), facesChunk(QUAD_FACES, group));

        assertThrows(GeometryDataException.class, () -> readTri(tri, mapped));
    }

    /**
     * Checks that fewer smoothing groups than faces are rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenSmoothingGroupsAreFewerThanFaces_throwsGeometryDataException(final boolean mapped)
            throws IOException {
        final var smooth = chunk(ThreeDSChunk.SMOOTH_GROUP, ThreeDSTestFileBuilder.uint(1));
        final var tri = concat(pointsChunk(QUAD), facesChunk(QUAD_FACES, smooth));

        assertThrows(GeometryDataException.class, () -> readTri(tri, mapped));
    }

    /**
     * Checks that a count larger than the bytes of the chunk is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenCountExceedsChunk_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var points = chunk(ThreeDSChunk.POINT_ARRAY, ThreeDSTestFileBuilder.ushort(1000));
        final var tex = chunk(ThreeDSChunk.TEX_VERTS, ThreeDSTestFileBuilder.ushort(1000));
        final var faces = chunk(ThreeDSChunk.FACE_ARRAY, ThreeDSTestFileBuilder.ushort(1000));
        final var matrix = chunk(ThreeDSChunk.MESH_MATRIX, ThreeDSTestFileBuilder.floats(1, 0, 0));
        final var empty = chunk(ThreeDSChunk.POINT_ARRAY, new byte[0]);

        assertThrows(GeometryDataException.class, () -> readTri(points, mapped));
        assertThrows(GeometryDataException.class, () -> readTri(tex, mapped));
        assertThrows(GeometryDataException.class, () -> readTri(faces, mapped));
        assertThrows(GeometryDataException.class, () -> readTri(matrix, mapped));
        assertThrows(GeometryDataException.class, () -> readTri(empty, mapped));
    }

    /**
     * Checks that a file that ends before the data announced by its chunks is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file header is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenFileIsTruncated_throwsGeometryDataException(final boolean mapped)
            throws IOException, GeometryDataException {
        final var tri = chunk(ThreeDSChunk.N_TRI_OBJECT, pointsChunk(QUAD));
        final var full = new ThreeDSTestFileBuilder().rawDataChunk(ThreeDSChunk.NAMED_OBJECT,
                ThreeDSTestFileBuilder.COMPUTED_SIZE, concat(ThreeDSTestFileBuilder.name(OBJECT_NAME), tri)).build();
        final var file = write(Arrays.copyOf(full, full.length - TRUNCATED_BYTES));
        final var mesh = new ThreeDSMesh();

        try (final var fileAccess = open(file, mapped)) {
            final var triObject = locate(fileAccess);
            assertThrows(GeometryDataException.class,
                    () -> new ThreeDSMeshReader().read(fileAccess, triObject, OBJECT_NAME, MATERIALS, mesh));
        }
    }

    /**
     * Checks that a mesh reused with a smaller object after a larger one has only the data of the second one.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenMeshIsReused_hasOnlyTheLastObject(final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = new ThreeDSMesh();
        assertTrue(read(largeObject(), mapped, mesh));
        assertEquals(LARGE_VERTICES, mesh.getVertexCount());
        assertEquals(LARGE_FACES, mesh.getFaceCount());
        assertTrue(mesh.hasGroups());
        assertTrue(mesh.hasTexCoords());
        assertEquals(LARGE_FACES - 1, mesh.getFaces()[3 * (LARGE_FACES - 1)]);
        assertEquals(LARGE_FACES - 1, mesh.getGroups()[LARGE_FACES - 1]);
        assertEquals(RED_INDEX, mesh.getMaterials()[LARGE_FACES - 1]);

        assertTrue(read(concat(pointsChunk(QUAD), facesChunk(QUAD_FACES)), mapped, mesh));

        assertEquals(QUAD_VERTEX_COUNT, mesh.getVertexCount());
        assertEquals(2, mesh.getFaceCount());
        assertFalse(mesh.hasGroups());
        assertFalse(mesh.hasTexCoords());
        assertEquals(-1, mesh.getMaterials()[0]);
    }

    /**
     * Reads an object built with the test file builder.
     *
     * @param object object to write.
     * @param mapped true to use the memory mapped file access.
     * @return the mesh read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private ThreeDSMesh readObject(final ThreeDSTestFileBuilder.ObjectSpec object, final boolean mapped)
            throws IOException, GeometryDataException {
        final var file = write(new ThreeDSTestFileBuilder().object(object).build());
        final var mesh = new ThreeDSMesh();
        try (final var fileAccess = open(file, mapped)) {
            assertTrue(new ThreeDSMeshReader().read(fileAccess, locate(fileAccess), OBJECT_NAME, MATERIALS, mesh));
        }
        return mesh;
    }

    /**
     * Reads an object whose children are given.
     *
     * @param children bytes of the children of the {@code N_TRI_OBJECT} chunk.
     * @param mapped   true to use the memory mapped file access.
     * @return the mesh read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private ThreeDSMesh readTri(final byte[] children, final boolean mapped) throws IOException, GeometryDataException {
        final var mesh = new ThreeDSMesh();
        assertTrue(read(children, mapped, mesh));
        return mesh;
    }

    /**
     * Reads an object whose children are given into a mesh.
     *
     * @param children bytes of the children of the {@code N_TRI_OBJECT} chunk.
     * @param mapped   true to use the memory mapped file access.
     * @param mesh     mesh to fill.
     * @return result of the read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private boolean read(final byte[] children, final boolean mapped, final ThreeDSMesh mesh)
            throws IOException, GeometryDataException {
        final var tri = chunk(ThreeDSChunk.N_TRI_OBJECT, children);
        final var file = write(new ThreeDSTestFileBuilder().rawDataChunk(ThreeDSChunk.NAMED_OBJECT,
                ThreeDSTestFileBuilder.COMPUTED_SIZE, concat(ThreeDSTestFileBuilder.name(OBJECT_NAME), tri)).build());
        try (final var fileAccess = open(file, mapped)) {
            return new ThreeDSMeshReader().read(fileAccess, locate(fileAccess), OBJECT_NAME, MATERIALS, mesh);
        }
    }

    /**
     * Builds the children of a large object: many points, faces, texture coordinates, groups and a material.
     *
     * @return bytes of the children.
     */
    private static byte[] largeObject() {
        final var points = new float[LARGE_VERTICES * 3];
        final var uv = new float[LARGE_VERTICES * 2];
        for (var i = 0; i < LARGE_VERTICES; i++) {
            points[3 * i] = i;
            uv[2 * i] = i;
        }
        final var faces = new int[LARGE_FACES * 3];
        final var smooth = new ByteArrayOutputStream();
        final var indices = new ByteArrayOutputStream();
        for (var i = 0; i < LARGE_FACES; i++) {
            faces[3 * i] = i;
            faces[3 * i + 1] = i;
            faces[3 * i + 2] = i;
            smooth.writeBytes(ThreeDSTestFileBuilder.uint(i));
            indices.writeBytes(ThreeDSTestFileBuilder.ushort(i));
        }
        final var group = chunk(ThreeDSChunk.MSH_MAT_GROUP, concat(ThreeDSTestFileBuilder.name(RED),
                ThreeDSTestFileBuilder.ushort(LARGE_FACES), indices.toByteArray()));
        final var smoothChunk = chunk(ThreeDSChunk.SMOOTH_GROUP, smooth.toByteArray());
        return concat(pointsChunk(points), texChunk(uv), facesChunk(faces, group, smoothChunk));
    }

    /**
     * Builds a {@code POINT_ARRAY} chunk.
     *
     * @param values three floats per point.
     * @return bytes of the chunk.
     */
    private static byte[] pointsChunk(final float... values) {
        return chunk(ThreeDSChunk.POINT_ARRAY,
                concat(ThreeDSTestFileBuilder.ushort(values.length / 3), ThreeDSTestFileBuilder.floats(values)));
    }

    /**
     * Builds a {@code TEX_VERTS} chunk.
     *
     * @param values two floats per point.
     * @return bytes of the chunk.
     */
    private static byte[] texChunk(final float... values) {
        return chunk(ThreeDSChunk.TEX_VERTS,
                concat(ThreeDSTestFileBuilder.ushort(values.length / 2), ThreeDSTestFileBuilder.floats(values)));
    }

    /**
     * Builds a {@code FACE_ARRAY} chunk.
     *
     * @param indices  three vertex indices per face.
     * @param children chunks inside the face array.
     * @return bytes of the chunk.
     */
    private static byte[] facesChunk(final int[] indices, final byte[]... children) {
        final var out = new ByteArrayOutputStream();
        out.writeBytes(ThreeDSTestFileBuilder.ushort(indices.length / 3));
        for (var i = 0; i < indices.length / 3; i++) {
            out.writeBytes(ThreeDSTestFileBuilder.ushort(indices[3 * i]));
            out.writeBytes(ThreeDSTestFileBuilder.ushort(indices[3 * i + 1]));
            out.writeBytes(ThreeDSTestFileBuilder.ushort(indices[3 * i + 2]));
            out.writeBytes(ThreeDSTestFileBuilder.ushort(0));
        }
        for (final var child : children) {
            out.writeBytes(child);
        }
        return chunk(ThreeDSChunk.FACE_ARRAY, out.toByteArray());
    }

    /**
     * Builds a {@code FACE_ARRAY} chunk from vertex indices.
     *
     * @param indices three vertex indices per face.
     * @return bytes of the chunk.
     */
    private static byte[] facesChunk(final int... indices) {
        return facesChunk(indices, new byte[0][]);
    }

    /**
     * Builds a chunk.
     *
     * @param id      identifier.
     * @param content content bytes.
     * @return bytes of the chunk.
     */
    private static byte[] chunk(final int id, final byte[] content) {
        return ThreeDSTestFileBuilder.chunk(id, content);
    }

    /**
     * Concatenates arrays.
     *
     * @param arrays arrays to join.
     * @return the joined array.
     */
    private static byte[] concat(final byte[]... arrays) {
        return ThreeDSTestFileBuilder.concat(arrays);
    }

    /**
     * Moves the file access to the content of the first {@code N_TRI_OBJECT} chunk.
     *
     * @param fileAccess file access at the start of the file.
     * @return the {@code N_TRI_OBJECT} chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is invalid.
     */
    private static ThreeDSChunk locate(final AbstractFileAccess fileAccess) throws IOException, GeometryDataException {
        final var main = ThreeDSChunk.load(fileAccess);
        var child = ThreeDSChunkReader.readChild(fileAccess, main.getEndStreamPosition());
        while (child.getChunkId() != ThreeDSChunk.MDATA) {
            ThreeDSChunkReader.skip(fileAccess, child);
            child = ThreeDSChunkReader.readChild(fileAccess, main.getEndStreamPosition());
        }
        var inner = ThreeDSChunkReader.readChild(fileAccess, child.getEndStreamPosition());
        while (inner.getChunkId() != ThreeDSChunk.NAMED_OBJECT) {
            ThreeDSChunkReader.skip(fileAccess, inner);
            inner = ThreeDSChunkReader.readChild(fileAccess, child.getEndStreamPosition());
        }
        ThreeDSChunkReader.readName(fileAccess, inner.getEndStreamPosition());
        return ThreeDSChunkReader.readChild(fileAccess, inner.getEndStreamPosition());
    }

    /**
     * Writes a file.
     *
     * @param bytes content of the file.
     * @return the file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final byte[] bytes) throws IOException {
        final var path = Files.createTempFile(tempDir, "mesh", ".3ds");
        Files.write(path, bytes);
        return path.toFile();
    }

    /**
     * Opens a file access.
     *
     * @param file   file to read.
     * @param mapped true to use the memory mapped file access, false for the random access file one.
     * @return the file access.
     * @throws IOException if an I/O error occurs.
     */
    private static AbstractFileAccess open(final File file, final boolean mapped) throws IOException {
        if (mapped) {
            return new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        }
        return new FileAccess(file, FileChannel.MapMode.READ_ONLY);
    }
}
