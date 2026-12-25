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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link PLYWriter}.
 */
class PLYWriterTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 20260101L;

    /**
     * Image used as texture.
     */
    private static final String SOURCE_IMAGE = "obj/hierronegro.jpg";

    /**
     * Name of the texture image of tests.
     */
    private static final String TEXTURE_NAME = "texture.jpg";

    /**
     * Marker that ends the header of a PLY file.
     */
    private static final String END_HEADER = "end_header\n";

    /**
     * Tolerance to compare floats.
     */
    private static final float TOLERANCE = 1e-6f;

    /**
     * Number of triangles of the random mesh.
     */
    private static final int RANDOM_TRIANGLES = 500;

    /**
     * Number of color components with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE = 3;

    /**
     * Number of values of a position.
     */
    private static final int XYZ = 3;

    /**
     * Size of the matrices of transformations.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of subdivisions of the sphere to be simplified.
     */
    private static final int SPHERE_SUBDIVISIONS = 5;

    /**
     * Number of triangles of the sphere to be simplified.
     */
    private static final int SPHERE_TRIANGLES = 20480;

    /**
     * Maximum number of triangles of the simplified sphere.
     */
    private static final int MAX_SPHERE_TRIANGLES = 2048;

    /**
     * Translation along X.
     */
    private static final double TRANSLATION_X = 2.0;

    /**
     * Largest random coordinate.
     */
    private static final float MAX_COORDINATE = 100.0f;

    /**
     * Size of a position in bytes.
     */
    private static final int POSITION_BYTES = 12;

    /**
     * Size of a binary face of one triangle in bytes.
     */
    private static final int FACE_BYTES = 13;

    /**
     * Lines of an OBJ file with a material that has a texture.
     */
    private static final String[] OBJ_LINES = {"mtllib mesh.mtl", "v 0 0 0", "v 1 0 0", "v 0 1 0", "vt 0 0", "vt 1 0",
            "vt 0 1", "usemtl m1", "f 1/1 2/2 3/3"};

    /**
     * Lines of the material library of the OBJ file.
     */
    private static final String[] MTL_LINES = {"newmtl m1", "Kd 0.5 0.5 0.5", "map_Kd texture.jpg"};

    /**
     * Temporary folder of tests.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks the properties of a writer to a file.
     */
    @Test
    void constructor_whenFile_hasDefaults() {
        final var reader = mock(GeometryReader.class);
        final var output = tempDir.resolve("out.ply").toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new PLYWriter(reader, output, listener);

        assertSame(output, writer.getFile());
        assertNull(writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertFalse(writer.isLocked());
        assertEquals(PLYStorageMode.PLY_LITTLE_ENDIAN, writer.getStorageMode());
        assertEquals(PLYTextureCoordinateNames.U_V, writer.getTextureCoordinateNames());
        assertTrue(writer.isTextureCopyEnabled());
        assertNull(writer.getTemporaryFolder());
        assertEquals(PLYStorageMode.PLY_LITTLE_ENDIAN, PLYWriter.DEFAULT_STORAGE_MODE);
        assertEquals(PLYTextureCoordinateNames.U_V, PLYWriter.DEFAULT_TEXTURE_COORDINATE_NAMES);
        assertTrue(PLYWriter.DEFAULT_TEXTURE_COPY_ENABLED);
        assertNull(new PLYWriter(reader, output).getListener());
    }

    /**
     * Checks the properties of a writer to a stream.
     */
    @Test
    void constructor_whenStream_hasDefaults() {
        final var reader = mock(GeometryReader.class);
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new PLYWriter(reader, out, listener);

        assertNull(writer.getFile());
        assertSame(out, writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertNull(new PLYWriter(reader, out).getListener());
    }

    /**
     * Checks that a writer is not ready without a reader or an output.
     */
    @Test
    void isReady_whenReaderOrOutputMissing_returnsFalse() {
        final var reader = mock(GeometryReader.class);

        assertFalse(new PLYWriter(null, new ByteArrayOutputStream()).isReady());
        assertFalse(new PLYWriter(reader, (File) null).isReady());
        assertFalse(new PLYWriter(reader, (ByteArrayOutputStream) null).isReady());
    }

    /**
     * Checks that writing without an output fails.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() {
        final var writer = new PLYWriter(mock(GeometryReader.class), (File) null);

        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that the properties are stored.
     *
     * @throws LockedException never thrown.
     */
    @Test
    void setters_whenUnlocked_storeValues() throws LockedException {
        final var writer = new PLYWriter(mock(GeometryReader.class), new ByteArrayOutputStream());
        final var folder = tempDir.toFile();

        writer.setStorageMode(PLYStorageMode.PLY_ASCII);
        writer.setTextureCoordinateNames(PLYTextureCoordinateNames.S_T);
        writer.setTextureCopyEnabled(false);
        writer.setTemporaryFolder(folder);

        assertEquals(PLYStorageMode.PLY_ASCII, writer.getStorageMode());
        assertEquals(PLYTextureCoordinateNames.S_T, writer.getTextureCoordinateNames());
        assertFalse(writer.isTextureCopyEnabled());
        assertSame(folder, writer.getTemporaryFolder());
    }

    /**
     * Checks that null storage modes and names are rejected.
     */
    @Test
    void setters_whenNull_throwsIllegalArgumentException() {
        final var writer = new PLYWriter(mock(GeometryReader.class), new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.setStorageMode(null));
        assertThrows(IllegalArgumentException.class, () -> writer.setTextureCoordinateNames(null));
    }

    /**
     * Checks that properties cannot change while writing, and that the writer is unlocked afterwards.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var failures = new ArrayList<Throwable>();
        doAnswer(invocation -> {
            final PLYWriter writer = invocation.getArgument(0);
            try {
                assertTrue(writer.isLocked());
                assertThrows(LockedException.class, () -> writer.setStorageMode(PLYStorageMode.PLY_ASCII));
                assertThrows(LockedException.class,
                        () -> writer.setTextureCoordinateNames(PLYTextureCoordinateNames.S_T));
                assertThrows(LockedException.class, () -> writer.setTextureCopyEnabled(false));
                assertThrows(LockedException.class, () -> writer.setTemporaryFolder(null));
                assertThrows(LockedException.class, writer::write);
            } catch (final AssertionError e) {
                failures.add(e);
            }
            return null;
        }).when(listener).onWriteStart(any());
        final var writer = new PLYWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream(), listener);

        writer.write();

        assertTrue(failures.isEmpty());
        assertFalse(writer.isLocked());
        verify(listener, times(1)).onWriteStart(writer);
        verify(listener, times(1)).onWriteEnd(writer);
    }

    /**
     * Checks the exact text of an ASCII file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenAscii_writesExpectedText() throws Exception {
        final var bytes = writeToStream(PLYStorageMode.PLY_ASCII, triangle(0.0f));

        final var expected = "ply\nformat ascii 1.0\nelement vertex 3\nproperty float x\nproperty float y\n"
                + "property float z\nelement face 1\nproperty list uchar int vertex_indices\nend_header\n"
                + "0.0 0.0 0.0\n1.0 0.0 0.0\n0.0 1.0 0.0\n3 0 1 2\n";
        assertEquals(expected, new String(bytes, StandardCharsets.US_ASCII));
    }

    /**
     * Checks the size and byte order of binary files.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenBinary_usesByteOrderOfStorageMode() throws Exception {
        final var little = writeToStream(PLYStorageMode.PLY_LITTLE_ENDIAN, triangle(1.0f));
        final var big = writeToStream(PLYStorageMode.PLY_BIG_ENDIAN, triangle(1.0f));

        final var littleHeader = headerOf(little).length();
        final var bigHeader = headerOf(big).length();
        assertEquals(littleHeader + XYZ * POSITION_BYTES + FACE_BYTES, little.length);
        assertEquals(bigHeader + XYZ * POSITION_BYTES + FACE_BYTES, big.length);
        // first coordinate is 1.0f
        assertArrayEquals(new byte[]{0, 0, (byte) 0x80, 0x3f},
                Arrays.copyOfRange(little, littleHeader, littleHeader + Float.BYTES));
        assertArrayEquals(new byte[]{0x3f, (byte) 0x80, 0, 0},
                Arrays.copyOfRange(big, bigHeader, bigHeader + Float.BYTES));
        assertTrue(headerOf(little).contains("format binary_little_endian 1.0"));
        assertTrue(headerOf(big).contains("format binary_big_endian 1.0"));
    }

    /**
     * Checks that every property of triangles is read back by the PLY reader.
     *
     * @param mode storage mode.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYStorageMode.class)
    void write_whenTriangleHasEveryProperty_readsBackEveryProperty(final PLYStorageMode mode) throws Exception {
        final var chunk = triangle(0.0f);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{255, 0, 0, 128, 0, 255, 0, 255, 0, 0, 255, 7});
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        chunk.addVertexAttribute(new VertexAttribute("temp", 1, new float[]{1.5f, 2.5f, 3.5f}));
        chunk.addVertexAttribute(new VertexAttribute("pair", 2, new float[]{1, 2, 3, 4, 5, 6}));
        final var file = tempDir.resolve("out.ply").toFile();
        final var writer = new PLYWriter(createReader(chunk), file);
        writer.setStorageMode(mode);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var chunks = read(file);
        assertEquals(1, chunks.size());
        final var result = chunks.getFirst();
        assertArrayEquals(chunk.getVerticesCoordinatesData(), result.getVerticesCoordinatesData());
        assertArrayEquals(chunk.getNormalsData(), result.getNormalsData());
        assertArrayEquals(chunk.getColorData(), result.getColorData());
        assertEquals(RGBA, result.getColorComponents());
        assertArrayEquals(chunk.getTextureCoordinatesData(), result.getTextureCoordinatesData());
        assertArrayEquals(new int[]{0, 1, 2}, result.getIndicesData());
        assertArrayEquals(new float[]{1.5f, 2.5f, 3.5f}, result.getVertexAttribute("temp").getValues());
        assertArrayEquals(new float[]{1, 3, 5}, result.getVertexAttribute("pair_0").getValues());
        assertArrayEquals(new float[]{2, 4, 6}, result.getVertexAttribute("pair_1").getValues());
    }

    /**
     * Checks that a random mesh is read back with the same triangles, whatever the storage mode.
     *
     * @param mode storage mode.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYStorageMode.class)
    void write_whenRandomMesh_readsBackSameTriangles(final PLYStorageMode mode) throws Exception {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var coords = new float[RANDOM_TRIANGLES * XYZ * XYZ];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = randomizer.nextFloat(-MAX_COORDINATE, MAX_COORDINATE);
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var file = tempDir.resolve("random.ply").toFile();
        final var writer = new PLYWriter(createReader(chunk), file);
        writer.setStorageMode(mode);

        writer.write();

        final var read = new ArrayList<Float>();
        for (final var resultChunk : read(file)) {
            final var indices = resultChunk.getIndicesData();
            final var values = resultChunk.getVerticesCoordinatesData();
            for (final var index : indices) {
                for (var k = 0; k < XYZ; k++) {
                    read.add(values[index * XYZ + k]);
                }
            }
        }
        assertEquals(coords.length, read.size());
        for (var i = 0; i < coords.length; i++) {
            assertEquals(coords[i], read.get(i), TOLERANCE);
        }
    }

    /**
     * Checks that indices of several chunks are offset into the single list of vertices.
     *
     * @param mode storage mode.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYStorageMode.class)
    void write_whenSeveralChunks_offsetsIndices(final PLYStorageMode mode) throws Exception {
        final var bytes = writeToStream(mode, triangle(0.0f), triangle(10.0f));

        if (mode == PLYStorageMode.PLY_ASCII) {
            final var text = new String(bytes, StandardCharsets.US_ASCII);
            assertTrue(text.contains("element vertex 6\n"));
            assertTrue(text.contains("element face 2\n"));
            assertTrue(text.endsWith("3 0 1 2\n3 3 4 5\n"));
        } else {
            assertTrue(headerOf(bytes).contains("element vertex 6\n"));
            assertTrue(headerOf(bytes).contains("element face 2\n"));
        }
        final var file = tempDir.resolve("two.ply").toFile();
        Files.write(file.toPath(), bytes);
        final var chunks = read(file);
        var triangles = 0;
        for (final var chunk : chunks) {
            triangles += chunk.getIndicesData().length / XYZ;
        }
        assertEquals(2, triangles);
    }

    /**
     * Checks that triangles without indices are written with consecutive vertices.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTrianglesWithoutIndices_writesConsecutiveIndices() throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0, 2, 1, 0, 2, 2, 0});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);

        final var text = new String(writeToStream(PLYStorageMode.PLY_ASCII, chunk), StandardCharsets.US_ASCII);

        assertTrue(text.contains("element face 2\n"));
        assertTrue(text.endsWith("3 0 1 2\n3 3 4 5\n"));
    }

    /**
     * Checks that lines are written as edges and read back when the reader enables them.
     *
     * @param mode storage mode.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYStorageMode.class)
    void write_whenLines_writesEdges(final PLYStorageMode mode) throws Exception {
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0});
        lines.setIndicesData(new int[]{0, 1, 1, 2});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = tempDir.resolve("lines.ply").toFile();
        final var writer = new PLYWriter(createReader(triangle(5.0f), lines), file);
        writer.setStorageMode(mode);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var edges = read(file).stream().filter(c -> c.getPrimitiveType() == PrimitiveType.LINES).toList();
        assertEquals(1, edges.size());
        assertEquals(RGBA, edges.getFirst().getIndicesData().length);
    }

    /**
     * Checks that a point cloud is written without faces and read back.
     *
     * @param mode storage mode.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYStorageMode.class)
    void write_whenPointCloud_writesVerticesOnly(final PLYStorageMode mode) throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0});
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var file = tempDir.resolve("points.ply").toFile();
        final var writer = new PLYWriter(createReader(points), file);
        writer.setStorageMode(mode);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var chunks = read(file);
        assertEquals(1, chunks.size());
        assertEquals(XYZ * XYZ, chunks.getFirst().getVerticesCoordinatesData().length);
    }

    /**
     * Checks that points are reported as lost when the file also has faces.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPointsAndTriangles_reportsPoints() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0});
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var writer = new PLYWriter(createReader(triangle(0.0f), points), new ByteArrayOutputStream());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.POINTS), writer.getLostFeatures());
    }

    /**
     * Checks that transforms are applied and not reported as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkHasTransform_appliesTransformWithoutReportingIt() throws Exception {
        final var chunk = triangle(0.0f);
        final var matrix = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        final var writer = new PLYWriter(createReader(chunk), new ByteArrayOutputStream());
        final var out = new ByteArrayOutputStream();
        final var asciiWriter = new PLYWriter(createReader(chunk), out);
        asciiWriter.setStorageMode(PLYStorageMode.PLY_ASCII);

        writer.write();
        asciiWriter.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        assertTrue(out.toString(StandardCharsets.US_ASCII).contains("\n2.0 0.0 0.0\n3.0 0.0 0.0\n2.0 1.0 0.0\n"));
        assertTrue(chunk.isTransformAvailable());
        assertEquals(0.0f, chunk.getVerticesCoordinatesData()[0], 0.0f);
    }

    /**
     * Checks that chunks lacking properties that others have get default values.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunksHaveDifferentProperties_fillsMissingValues() throws Exception {
        final var first = triangle(0.0f);
        first.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        first.setColorData(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9});
        first.addVertexAttribute(new VertexAttribute("w", 1, new float[]{1, 2, 3}));
        final var second = triangle(1.0f);
        final var out = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(first, second), out);
        writer.setStorageMode(PLYStorageMode.PLY_ASCII);

        writer.write();

        final var lines = out.toString(StandardCharsets.US_ASCII).split("\n");
        final var data = Arrays.asList(lines).subList(lines.length - 8, lines.length - 2);
        assertEquals("0.0 0.0 0.0 0.0 0.0 1.0 1 2 3 1.0", data.get(0));
        assertEquals("1.0 0.0 0.0 0.0 0.0 1.0 4 5 6 2.0", data.get(1));
        assertEquals("1.0 0.0 0.0 0.0 0.0 0.0 255 255 255 0.0", data.get(TRIANGLE));
    }

    /**
     * Checks the names of the properties of texture coordinates.
     *
     * @param names names of the properties.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYTextureCoordinateNames.class)
    void write_whenTextureCoordinates_usesConfiguredNames(final PLYTextureCoordinateNames names) throws Exception {
        final var chunk = triangle(0.0f);
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        final var file = tempDir.resolve("uv.ply").toFile();
        final var writer = new PLYWriter(createReader(chunk), file);
        writer.setTextureCoordinateNames(names);

        writer.write();

        final var header = headerOf(Files.readAllBytes(file.toPath()));
        assertTrue(header.contains("property float " + names.getHorizontalName() + "\n"));
        assertTrue(header.contains("property float " + names.getVerticalName() + "\n"));
        assertArrayEquals(chunk.getTextureCoordinatesData(), read(file).getFirst().getTextureCoordinatesData());
    }

    /**
     * Checks that names of attributes are valid and not interpreted as something else.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenAttributeNamesAreReserved_prefixesAndSanitizesNames() throws Exception {
        final var chunk = triangle(0.0f);
        chunk.addVertexAttribute(new VertexAttribute("x", 1, new float[]{1, 2, 3}));
        chunk.addVertexAttribute(new VertexAttribute("a b", 1, new float[]{1, 2, 3}));
        chunk.addVertexAttribute(new VertexAttribute("a_b", 1, new float[]{1, 2, 3}));
        chunk.addVertexAttribute(new VertexAttribute("u", 1, new float[]{1, 2, 3}));

        final var header = headerOf(writeToStream(PLYStorageMode.PLY_ASCII, chunk));

        assertTrue(header.contains("property float attribute_x\n"));
        assertTrue(header.contains("property float a_b\n"));
        assertTrue(header.contains("property float a_b_1\n"));
        assertTrue(header.contains("property float attribute_u\n"));
    }

    /**
     * Checks that several textures are declared and selected by each face.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSeveralTextures_writesTexnumber() throws Exception {
        final var first = textured("a.png", 0.0f);
        final var second = textured("b.png", 5.0f);
        final var third = textured("a.png", 9.0f);
        final var out = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(first, second, third), out);
        writer.setStorageMode(PLYStorageMode.PLY_ASCII);

        writer.write();

        final var text = out.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("comment TextureFile a.png\ncomment TextureFile b.png\nelement vertex 9\n"));
        assertTrue(text.contains("property int texnumber\n"));
        assertTrue(text.endsWith("3 0 1 2 0\n3 3 4 5 1\n3 6 7 8 0\n"));
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that faces without texture do not get the only texture of the file when it is read back.
     *
     * @param mode storage mode.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @EnumSource(PLYStorageMode.class)
    void write_whenOneTextureAndFacesWithoutIt_readsBackBoth(final PLYStorageMode mode) throws Exception {
        final var bytes = writeToStream(mode, textured("a.png", 0.0f), triangle(1.0f), textured("a.png", 2.0f));
        final var file = Files.write(tempDir.resolve("mixed.ply"), bytes).toFile();

        final var chunks = read(file);

        assertTrue(headerOf(bytes).contains("property int texnumber\n"));
        assertEquals(List.of(true, false, true), chunks.stream().map(DataChunk::isMaterialAvailable).toList());
        assertEquals("a.png", chunks.getFirst().getMaterial().getDiffuseTextureMap().getFileName());
    }

    /**
     * Checks that a call to write while writing fails without breaking the writing in progress.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenCalledWhileWriting_doesNotBreakWriting() throws Exception {
        final var out = tempDir.resolve("out.ply").toFile();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> {
            assertThrows(LockedException.class, invocation.<GeometryWriter>getArgument(0)::write);
            return null;
        }).when(listener).onChunkAvailable(any(), any());

        new PLYWriter(createReader(textured("a.png", 0.0f)), out, listener).write();

        verify(listener).onChunkAvailable(any(), any());
        assertTrue(read(out).getFirst().isMaterialAvailable());
    }

    /**
     * Checks that the texture of lines, which edges cannot refer to, is reported as lost and is not declared, so that
     * faces without texture do not get it.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenLinesHaveTexture_reportsTexturesAndDoesNotDeclareIt() throws Exception {
        final var lines = textured("a.png", 0.0f);
        lines.setIndicesData(new int[]{0, 1, 1, 2});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var out = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(triangle(2.0f), lines), out);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
        assertFalse(headerOf(out.toByteArray()).contains("TextureFile"));
        final var chunks = read(Files.write(tempDir.resolve("lines.ply"), out.toByteArray()).toFile());
        assertTrue(chunks.stream().noneMatch(DataChunk::isMaterialAvailable));
    }

    /**
     * Checks that a point cloud whose points do not share one texture reports textures as lost and declares none,
     * because points cannot refer to a texture and readers would give the first one to all of them.
     *
     * @param otherTexture texture of the second chunk, or empty for none.
     * @throws Exception if writing or reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"b.png", ""})
    void write_whenPointsDoNotShareTexture_reportsTexturesAndDeclaresNone(final String otherTexture)
            throws Exception {
        final var first = points(textured("a.png", 0.0f));
        final var second = points(otherTexture.isEmpty() ? triangle(2.0f) : textured(otherTexture, 2.0f));
        final var out = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(first, second), out);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
        assertFalse(headerOf(out.toByteArray()).contains("TextureFile"));
        final var chunks = read(Files.write(tempDir.resolve("points.ply"), out.toByteArray()).toFile());
        assertTrue(chunks.stream().noneMatch(DataChunk::isMaterialAvailable));
    }

    /**
     * Checks that a point cloud with a single texture keeps it.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenPointsShareTexture_keepsIt() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(points(textured("a.png", 0.0f)),
                points(textured("a.png", 2.0f))), out);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var chunks = read(Files.write(tempDir.resolve("points.ply"), out.toByteArray()).toFile());
        assertTrue(chunks.stream().allMatch(DataChunk::isMaterialAvailable));
    }

    /**
     * Checks that one texture does not need texnumber.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOneTexture_doesNotWriteTexnumber() throws Exception {
        final var header = headerOf(writeToStream(PLYStorageMode.PLY_ASCII, textured("a.png", 0.0f)));

        assertTrue(header.contains("comment TextureFile a.png\n"));
        assertFalse(header.contains("texnumber"));
    }

    /**
     * Checks that features that PLY cannot hold are reported.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkHasFeaturesPlyCannotHold_reportsThem() throws Exception {
        final var chunk = textured("a.png", 0.0f);
        chunk.setName("group");
        chunk.setSecondTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 1});
        chunk.setFloatColorData(new float[]{0, 0, 0, 1, 1, 1, 0.5f, 0.5f, 0.5f});
        final var material = new OBJMaterial("m1");
        material.setDiffuseColor((short) 1, (short) 2, (short) TRIANGLE);
        material.setDiffuseTextureMap(new Texture("a.png", 0));
        material.setBumpTextureMap(new Texture("bump.png", 1));
        material.setDoubleSided(true);
        chunk.setMaterial(material);
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new PLYWriter(createReader(chunk), new ByteArrayOutputStream(), listener);

        writer.write();

        final var expected = EnumSet.of(GeometryFeature.SECOND_TEXTURE_COORDINATES, GeometryFeature.FLOAT_COLORS,
                GeometryFeature.NAMES, GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES,
                GeometryFeature.PBR_MATERIALS,
                GeometryFeature.TEXTURES);
        assertEquals(expected, writer.getLostFeatures());
        for (final var feature : expected) {
            verify(listener, times(1)).onFeatureLost(writer, feature);
        }
    }

    /**
     * Checks that a texture without file name is reported and not written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTextureHasNoFileName_reportsTextures() throws Exception {
        final var chunk = triangle(0.0f);
        final var material = new Material();
        material.setDiffuseTextureMap(new Texture(TRIANGLE));
        chunk.setMaterial(material);
        final var writer = new PLYWriter(createReader(chunk), new ByteArrayOutputStream());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TEXTURES), writer.getLostFeatures());
    }

    /**
     * Checks that strict writers fail on the first lost feature, leaving no temporary file and no lock.
     *
     * @throws Exception if writing fails unexpectedly.
     */
    @Test
    void write_whenStrictAndFeatureLost_throwsAndCleansUp() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("staging"));
        final var chunk = triangle(0.0f);
        chunk.setName("group");
        final var output = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(chunk), output);
        writer.setStrict(true);
        writer.setTemporaryFolder(folder.toFile());

        final var error = assertThrows(LostDataException.class, writer::write);

        assertEquals(GeometryFeature.NAMES, error.getFeature());
        assertFalse(writer.isLocked());
        assertEquals(0, output.size());
        try (var files = Files.list(folder)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that the temporary file is deleted after success.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSuccessful_deletesTemporaryFile() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("staging"));
        final var writer = new PLYWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream());
        writer.setTemporaryFolder(folder.toFile());

        writer.write();

        try (var files = Files.list(folder)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that the temporary file is deleted and the writer unlocked when the reader fails.
     *
     * @throws Exception if writing fails unexpectedly.
     */
    @Test
    void write_whenReaderFails_deletesTemporaryFileAndUnlocks() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("staging"));
        final var reader = mock(GeometryReader.class);
        doThrow(new GeometryDataException()).when(reader).read();
        final var writer = new PLYWriter(reader, new ByteArrayOutputStream());
        writer.setTemporaryFolder(folder.toFile());

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(writer.isLocked());
        try (var files = Files.list(folder)) {
            assertEquals(0, files.count());
        }
    }

    /**
     * Checks that the temporary file is created next to the output file by default.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenFileAndNoTemporaryFolder_usesFolderOfOutput() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("target"));
        final var seen = new AtomicReference<List<String>>();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> {
            try (var files = Files.list(folder)) {
                seen.set(files.map(p -> p.getFileName().toString()).toList());
            }
            return null;
        }).when(listener).onChunkAvailable(any(), any());
        final var writer = new PLYWriter(createReader(triangle(0.0f)), folder.resolve("out.ply").toFile(), listener);

        writer.write();

        assertEquals(1, seen.get().size());
        assertTrue(seen.get().getFirst().startsWith("ply-staging-"));
    }

    /**
     * Checks that an empty mesh produces a valid file without elements other than vertices.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNoChunks_writesEmptyVertexElement() throws Exception {
        final var bytes = writeToStream(PLYStorageMode.PLY_LITTLE_ENDIAN);

        assertEquals("ply\nformat binary_little_endian 1.0\nelement vertex 0\nproperty float x\nproperty float y\n"
                + "property float z\nend_header\n", new String(bytes, StandardCharsets.US_ASCII));
    }

    /**
     * Checks that a chunk without vertices is skipped.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkHasNoVertices_skipsIt() throws Exception {
        final var bytes = writeToStream(PLYStorageMode.PLY_ASCII, new DataChunk(), triangle(0.0f));

        assertTrue(headerOf(bytes).contains("element vertex 3\n"));
    }

    /**
     * Checks that an inconsistent chunk makes writing fail.
     */
    @Test
    void write_whenChunkIsNotConsistent_throwsGeometryDataException() {
        final var chunk = triangle(0.0f);
        chunk.setNormalsData(new float[]{0, 0, 1});
        final var writer = new PLYWriter(createReader(chunk), new ByteArrayOutputStream());

        assertThrows(GeometryDataException.class, writer::write);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that the output cannot be the file that is being read.
     *
     * @throws Exception if the source cannot be created.
     */
    @Test
    void write_whenOutputIsSourceFile_throwsIOException() throws Exception {
        final var source = TwoTrianglesTestFiles.create(tempDir, "ply");
        try (var reader = new PLYReader(source)) {
            final var writer = new PLYWriter(reader, source);

            assertThrows(IOException.class, writer::write);
        }
    }

    /**
     * Checks that the image of a PLY texture is found next to the source and copied next to the output.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPlySourceHasTexture_copiesImage() throws Exception {
        final var source = tempDir.resolve("source");
        final var target = tempDir.resolve("target");
        Files.createDirectories(source);
        Files.createDirectories(target);
        Files.copy(TestFiles.get(SOURCE_IMAGE).toPath(), source.resolve(TEXTURE_NAME));
        final var ply = new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).comment("TextureFile " + TEXTURE_NAME)
                .write(source, "textured.ply");
        final var output = target.resolve("out.ply").toFile();

        try (var reader = new PLYReader(ply)) {
            final var writer = new PLYWriter(reader, output);
            writer.write();

            assertTrue(writer.getLostFeatures().isEmpty());
        }

        assertTrue(headerOf(Files.readAllBytes(output.toPath())).contains("comment TextureFile texture.jpg\n"));
        assertArrayEquals(Files.readAllBytes(TestFiles.get(SOURCE_IMAGE).toPath()),
                Files.readAllBytes(target.resolve(TEXTURE_NAME)));
    }

    /**
     * Checks that images are only referenced when copying is disabled or the output is a stream.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenCopyDisabledOrStream_doesNotCopyImage() throws Exception {
        final var source = tempDir.resolve("source");
        final var target = tempDir.resolve("target");
        Files.createDirectories(source);
        Files.createDirectories(target);
        Files.copy(TestFiles.get(SOURCE_IMAGE).toPath(), source.resolve(TEXTURE_NAME));
        final var ply = new PLYTestFileBuilder(PLYTestFileBuilder.ASCII).comment("TextureFile " + TEXTURE_NAME)
                .write(source, "textured.ply");
        final var output = target.resolve("out.ply").toFile();
        final var out = new ByteArrayOutputStream();

        try (var reader = new PLYReader(ply)) {
            final var fileWriter = new PLYWriter(reader, output);
            fileWriter.setTextureCopyEnabled(false);
            fileWriter.write();
            final var streamWriter = new PLYWriter(reader, out);
            streamWriter.write();

            assertTrue(fileWriter.getLostFeatures().isEmpty());
            assertTrue(streamWriter.getLostFeatures().isEmpty());
        }

        assertFalse(Files.exists(target.resolve(TEXTURE_NAME)));
        assertTrue(headerOf(Files.readAllBytes(output.toPath())).contains("comment TextureFile texture.jpg\n"));
        assertTrue(headerOf(out.toByteArray()).contains("comment TextureFile texture.jpg\n"));
    }

    /**
     * Checks that an OBJ source finds its material library and texture without a listener.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenObjSourceHasMaterial_findsTextureAndReportsMaterials() throws Exception {
        final var source = tempDir.resolve("source");
        final var target = tempDir.resolve("target");
        Files.createDirectories(source);
        Files.createDirectories(target);
        Files.write(source.resolve("mesh.obj"), Arrays.asList(OBJ_LINES));
        Files.write(source.resolve("mesh.mtl"), Arrays.asList(MTL_LINES));
        Files.copy(TestFiles.get(SOURCE_IMAGE).toPath(), source.resolve(TEXTURE_NAME),
                StandardCopyOption.REPLACE_EXISTING);
        final var output = target.resolve("out.ply").toFile();

        try (var reader = new OBJReader(source.resolve("mesh.obj").toFile())) {
            final var writer = new PLYWriter(reader, output);
            writer.write();

            assertEquals(EnumSet.of(GeometryFeature.MATERIALS, GeometryFeature.MATERIAL_NAMES),
                    writer.getLostFeatures());
        }

        assertTrue(headerOf(Files.readAllBytes(output.toPath())).contains("comment TextureFile texture.jpg\n"));
        assertTrue(Files.exists(target.resolve(TEXTURE_NAME)));
    }

    /**
     * Checks that a missing material library is reported as lost materials.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenObjMaterialLibraryIsMissing_reportsMaterials() throws Exception {
        final var obj = tempDir.resolve("mesh.obj");
        Files.write(obj, Arrays.asList(OBJ_LINES));

        try (var reader = new OBJReader(obj.toFile())) {
            final var writer = new PLYWriter(reader, new ByteArrayOutputStream());
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.MATERIALS));
        }
    }

    /**
     * Checks that a simplifier reduces the triangles of a sphere read from OBJ.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void simplifiesWhileWriting() throws Exception {
        final var obj = SimplifierTestData.writeObj(tempDir.resolve("sphere.obj"),
                SimplifierTestData.icosphere(SPHERE_SUBDIVISIONS)).toFile();
        final var full = tempDir.resolve("full.ply").toFile();
        final var reduced = tempDir.resolve("reduced.ply").toFile();

        try (var reader = new OBJReader(obj)) {
            new PLYWriter(reader, full).write();
        }
        try (var reader = new OBJReader(obj)) {
            final var writer = new PLYWriter(reader, reduced);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        assertEquals(SPHERE_TRIANGLES, SimplifierTestData.triangles(new PLYReader(full)));
        final var triangles = SimplifierTestData.triangles(new PLYReader(reduced));
        assertTrue(triangles > 0 && triangles <= MAX_SPHERE_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Creates a reader that returns chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     */
    private static GeometryReader createReader(final DataChunk... chunks) {
        final var reader = mock(GeometryReader.class);
        final var iterator = Arrays.asList(chunks).iterator();
        try {
            doReturn(new DataChunkIterator() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public DataChunk next() {
                    return iterator.next();
                }
            }).when(reader).read();
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        return reader;
    }

    /**
     * Writes chunks into a byte array.
     *
     * @param mode   storage mode.
     * @param chunks chunks to be written.
     * @return written bytes.
     * @throws Exception if writing fails.
     */
    private static byte[] writeToStream(final PLYStorageMode mode, final DataChunk... chunks) throws Exception {
        final var out = new ByteArrayOutputStream();
        final var writer = new PLYWriter(createReader(chunks), out);
        writer.setStorageMode(mode);
        writer.write();
        return out.toByteArray();
    }

    /**
     * Gets the header of a PLY file.
     *
     * @param bytes content of the file.
     * @return header text, including the end of header line.
     */
    private static String headerOf(final byte[] bytes) {
        final var text = new String(bytes, StandardCharsets.ISO_8859_1);
        return text.substring(0, text.indexOf(END_HEADER) + END_HEADER.length());
    }

    /**
     * Reads a PLY file with edges and extra attributes enabled.
     *
     * @param file file to read.
     * @return chunks of the file.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> read(final File file) throws Exception {
        final var result = new ArrayList<DataChunk>();
        try (var reader = new PLYReader(file)) {
            reader.setEdgesEnabled(true);
            reader.setExtraAttributesEnabled(true);
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
        }
        return result;
    }

    /**
     * Creates a triangle chunk.
     *
     * @param dx displacement along X.
     * @return chunk with one triangle.
     */
    private static DataChunk triangle(final float dx) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{dx, 0, 0, dx + 1, 0, 0, dx, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setMinX(dx);
        chunk.setMinY(0);
        chunk.setMinZ(0);
        chunk.setMaxX(dx + 1);
        chunk.setMaxY(1);
        chunk.setMaxZ(0);
        return chunk;
    }

    /**
     * Creates a triangle chunk with a diffuse texture.
     *
     * @param textureFile file name of the texture.
     * @param dx          displacement along X.
     * @return chunk with one textured triangle.
     */
    private static DataChunk textured(final String textureFile, final float dx) {
        final var chunk = triangle(dx);
        final var material = new Material();
        material.setDiffuseTextureMap(new Texture(textureFile, 0));
        chunk.setMaterial(material);
        return chunk;
    }

    /**
     * Converts a chunk into points.
     *
     * @param chunk chunk to be converted.
     * @return the same chunk.
     */
    private static DataChunk points(final DataChunk chunk) {
        chunk.setIndicesData(null);
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        return chunk;
    }
}
