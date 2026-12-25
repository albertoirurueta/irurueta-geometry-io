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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link OFFWriter}.
 */
class OFFWriterTest {

    /**
     * Name of the output file.
     */
    private static final String OUTPUT_NAME = "output.off";

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of components of colors without alpha.
     */
    private static final int RGB = 3;

    /**
     * Opaque 8-bit component.
     */
    private static final short OPAQUE = 255;

    /**
     * Coordinates of a square.
     */
    private static final float[] SQUARE = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Indices of the two triangles of the square.
     */
    private static final int[] SQUARE_TRIANGLES = {0, 1, 2, 0, 2, 3};

    /**
     * Number of vertices of the square.
     */
    private static final int SQUARE_VERTICES = 4;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Checks the constructors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFileOrStream_isReady() throws Exception {
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var reader = createReader();

        final var first = new OFFWriter(reader, file);
        final var second = new OFFWriter(reader, file, listener);
        final var third = new OFFWriter(reader, new ByteArrayOutputStream());
        final var fourth = new OFFWriter(reader, new ByteArrayOutputStream(), listener);

        assertTrue(first.isReady());
        assertEquals(file, first.getFile());
        assertEquals(listener, second.getListener());
        assertTrue(third.isReady());
        assertEquals(listener, fourth.getListener());
    }

    /**
     * Checks that a mesh without extras has the keyword {@code OFF}.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTriangles_writesOff() throws Exception {
        final var text = write(createReader(chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES)));

        assertEquals("OFF\n4 2 0\n0.0 0.0 0.0\n1.0 0.0 0.0\n1.0 1.0 0.0\n0.0 1.0 0.0\n3 0 1 2\n3 0 2 3\n", text);
    }

    /**
     * Checks that colors are written as whole numbers and the keyword is {@code COFF}.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColors_writesCoff() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255, 1, 2, 3});

        final var text = write(createReader(chunk));

        assertTrue(text.startsWith("COFF\n4 2 0\n0.0 0.0 0.0 255 0 0\n1.0 0.0 0.0 0 255 0\n"));
        assertTrue(text.contains("0.0 1.0 0.0 1 2 3\n"));
    }

    /**
     * Checks that alpha is written when some color is not opaque.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTransparentColors_writesFourValues() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{255, 0, 0, 128, 0, 255, 0, OPAQUE, 0, 0, 255, OPAQUE, 1, 2, 3, OPAQUE});

        final var text = write(createReader(chunk));

        assertTrue(text.startsWith("COFF\n4 2 0\n0.0 0.0 0.0 255 0 0 128\n1.0 0.0 0.0 0 255 0 255\n"));
    }

    /**
     * Checks that normals are written and the keyword is {@code NOFF}.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNormals_writesNoff() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});

        final var text = write(createReader(chunk));

        assertTrue(text.startsWith("NOFF\n4 2 0\n0.0 0.0 0.0 0.0 0.0 1.0\n"));
    }

    /**
     * Checks that normals then colors are written and the keyword is {@code CNOFF}.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNormalsAndColors_writesCnoff() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 2, 3});

        final var text = write(createReader(chunk));

        assertTrue(text.startsWith("CNOFF\n4 2 0\n0.0 0.0 0.0 0.0 0.0 1.0 1 2 3\n"));
    }

    /**
     * Checks that several chunks are written with indices shifted by the vertices before them, and that missing
     * normals are 0 and missing colors are white.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSeveralChunks_shiftsIndicesAndCompletesMissingData() throws Exception {
        final var first = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        first.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        first.setColorComponents(RGB);
        first.setColorData(new short[]{1, 2, 3, 1, 2, 3, 1, 2, 3, 1, 2, 3});
        final var second = chunk(PrimitiveType.TRIANGLES, new float[]{5, 5, 5, 6, 5, 5, 6, 6, 5}, null);

        final var lines = write(createReader(first, second)).split("\n");

        assertEquals("CNOFF", lines[0]);
        assertEquals("7 3 0", lines[1]);
        assertEquals("5.0 5.0 5.0 0.0 0.0 0.0 255 255 255", lines[2 + SQUARE_VERTICES]);
        assertEquals("3 4 5 6", lines[lines.length - 1]);
        assertEquals("3 0 2 3", lines[lines.length - 2]);
    }

    /**
     * Checks that lines are written as faces of 2 vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLines_writesFacesOfTwoVertices() throws Exception {
        final var chunk = chunk(PrimitiveType.LINES, SQUARE, new int[]{0, 1, 1, 2});

        final var lines = write(createReader(chunk)).split("\n");

        assertEquals("OFF", lines[0]);
        assertEquals("4 2 0", lines[1]);
        assertEquals("2 0 1", lines[lines.length - 2]);
        assertEquals("2 1 2", lines[lines.length - 1]);
    }

    /**
     * Checks that a point cloud is a file of vertices without faces.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointCloud_writesVerticesOnly() throws Exception {
        final var chunk = chunk(PrimitiveType.POINTS, SQUARE, null);

        final var output = new ByteArrayOutputStream();
        final var writer = new OFFWriter(createReader(chunk), output);
        writer.write();
        final var text = output.toString(StandardCharsets.UTF_8);

        assertEquals("OFF\n4 0 0\n0.0 0.0 0.0\n1.0 0.0 0.0\n1.0 1.0 0.0\n0.0 1.0 0.0\n", text);
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that the points of a mesh with faces are lost and not written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointsAndTriangles_losesPoints() throws Exception {
        final var mesh = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        final var points = chunk(PrimitiveType.POINTS, new float[]{7, 7, 7}, null);
        final var output = new ByteArrayOutputStream();
        final var writer = new OFFWriter(createReader(points, mesh), output);

        writer.write();

        final var text = output.toString(StandardCharsets.UTF_8);
        assertTrue(text.startsWith("OFF\n4 2 0\n"));
        assertFalse(text.contains("7.0"));
        assertTrue(text.contains("3 0 1 2\n"));
        assertTrue(writer.getLostFeatures().contains(GeometryFeature.POINTS));
    }

    /**
     * Checks that strict mode fails when points of a mesh would be lost, and that no output file remains.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndPointsAndTriangles_throwsLostDataException() throws Exception {
        final var mesh = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        final var points = chunk(PrimitiveType.POINTS, new float[]{7, 7, 7}, null);
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        final var writer = new OFFWriter(createReader(mesh, points), file);
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);

        assertFalse(file.exists());
    }

    /**
     * Checks that texture coordinates and extra attributes are lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTextureCoordinatesAndAttributes_reportsLostFeatures() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 1, 1, 0, 1});
        chunk.addVertexAttribute(new VertexAttribute("scalar", 1, new float[]{1, 2, 3, 4}));
        final var listener = mock(GeometryWriterListener.class);
        final var output = new ByteArrayOutputStream();
        final var writer = new OFFWriter(createReader(chunk), output, listener);

        writer.write();

        assertTrue(output.toString(StandardCharsets.UTF_8).startsWith("OFF\n4 2 0\n"));
        assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURE_COORDINATES));
        assertTrue(writer.getLostFeatures().contains(GeometryFeature.EXTRA_ATTRIBUTES));
        verify(listener).onFeatureLost(writer, GeometryFeature.TEXTURE_COORDINATES);
    }

    /**
     * Checks that strict mode fails with a lost feature.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndTextureCoordinates_throwsLostDataException() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 1, 1, 0, 1});
        final var writer = new OFFWriter(createReader(chunk), new ByteArrayOutputStream());
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);
    }

    /**
     * Checks that a file is written and that progress is notified.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFile_writesFileAndNotifiesProgress() throws Exception {
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new OFFWriter(createReader(chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES)),
                file, listener);

        writer.write();

        assertTrue(Files.readString(file.toPath()).startsWith("OFF\n4 2 0\n"));
        verify(listener).onWriteProgressChange(any(), eq(1.0f));
    }

    /**
     * Checks that a written file is read back with the same data.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenReadBackWithReader_givesSameMesh() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, SQUARE_TRIANGLES);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setColorComponents(RGB);
        chunk.setColorData(new short[]{255, 0, 0, 0, 255, 0, 0, 0, 255, 1, 2, 3});
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        new OFFWriter(createReader(chunk), file).write();

        try (var reader = new OFFReader(file)) {
            final var iterator = reader.read();
            assertTrue(iterator.hasNext());
            final var read = iterator.next();
            assertFalse(iterator.hasNext());

            assertArrayEquals(SQUARE, read.getVerticesCoordinatesData());
            assertArrayEquals(SQUARE_TRIANGLES, read.getIndicesData());
            assertArrayEquals(chunk.getNormalsData(), read.getNormalsData());
            assertArrayEquals(chunk.getColorData(), read.getColorData());
            assertEquals(RGB, read.getColorComponents());
        }
    }

    /**
     * Checks that a written point cloud is read back as points.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointCloudReadBackWithReader_givesPoints() throws Exception {
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        new OFFWriter(createReader(chunk(PrimitiveType.POINTS, SQUARE, null)), file).write();

        try (var reader = new OFFReader(file)) {
            final var read = reader.read().next();

            assertArrayEquals(SQUARE, read.getVerticesCoordinatesData());
            assertEquals(PrimitiveType.POINTS, read.getPrimitiveType());
        }
    }

    /**
     * Checks that the writer holds the expected features.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getHeldFeatures_whenCalled_containsLinesNormalsColorsAlphaAndPoints() throws Exception {
        final var held = new OFFWriter(createReader(), new ByteArrayOutputStream()).getHeldFeatures();

        assertTrue(held.contains(GeometryFeature.LINES));
        assertTrue(held.contains(GeometryFeature.NORMALS));
        assertTrue(held.contains(GeometryFeature.VERTEX_COLORS));
        assertTrue(held.contains(GeometryFeature.COLOR_ALPHA));
        assertTrue(held.contains(GeometryFeature.POINTS));
        assertFalse(held.contains(GeometryFeature.TEXTURE_COORDINATES));
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerTriangles() throws Exception {
        final var file = folder.resolve("simplified.off").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new OFFWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new OFFReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Writes a mesh to a stream.
     *
     * @param reader reader of the mesh.
     * @return written text.
     * @throws Exception if something fails.
     */
    private static String write(final GeometryReader reader) throws Exception {
        final var output = new ByteArrayOutputStream();
        new OFFWriter(reader, output).write();
        return output.toString(StandardCharsets.UTF_8);
    }

    /**
     * Creates a chunk.
     *
     * @param type    primitive type.
     * @param coords  coordinates.
     * @param indices indices, or null.
     * @return chunk.
     */
    private static DataChunk chunk(final PrimitiveType type, final float[] coords, final int[] indices) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coords.clone());
        chunk.setPrimitiveType(type);
        if (indices != null) {
            chunk.setIndicesData(indices.clone());
        }
        return chunk;
    }

    /**
     * Creates a reader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader createReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        final var iterator = mock(DataChunkIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        doReturn(iterator).when(reader).read();
        return reader;
    }
}
