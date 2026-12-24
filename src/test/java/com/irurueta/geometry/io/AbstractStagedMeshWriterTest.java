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

import com.irurueta.algebra.Matrix;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.internal.binary.BinaryV3Writer;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link AbstractStagedMeshWriter}, through a mock whose abstract methods record what the base class gives
 * them.
 */
class AbstractStagedMeshWriterTest {

    /**
     * Name of the output file.
     */
    private static final String OUTPUT_NAME = "output.mesh";

    /**
     * Name of the source file.
     */
    private static final String SOURCE_NAME = "source.bin";

    /**
     * Prefix of the temporary files.
     */
    private static final String STAGING_PREFIX = "mesh-staging-";

    /**
     * Tolerance of float comparisons.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Number of vertices of the square.
     */
    private static final int SQUARE_VERTICES = 4;

    /**
     * Number of components of colors with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of components of colors without alpha.
     */
    private static final int RGB = 3;

    /**
     * Translation applied by the transform of tests.
     */
    private static final double TRANSLATION_X = 10.0;

    /**
     * Size of a transformation matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of bytes of an existing output file.
     */
    private static final int EXISTING_BYTES = 3;

    /**
     * Name of the attribute of tests.
     */
    private static final String SCALAR = "scalar";

    /**
     * Number of chunks of the test with every primitive.
     */
    private static final int CHUNKS = 3;

    /**
     * Number of values of the normals of the square.
     */
    private static final int NORMAL_VALUES = 12;

    /**
     * Number of values of the texture coordinates of the square.
     */
    private static final int UV_VALUES = 8;

    /**
     * Linear component of a half.
     */
    private static final float HALF = 0.5f;

    /**
     * X of the first vertex after the translation.
     */
    private static final float MOVED_X = 10.0f;

    /**
     * Coordinates of the square.
     */
    private static final float[] SQUARE = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Opaque 8-bit component.
     */
    private static final short OPAQUE = 255;

    /**
     * Summary recorded by the mocked second step.
     */
    private final AtomicReference<AbstractStagedMeshWriter.MeshSummary> summaryReference = new AtomicReference<>();

    /**
     * Chunks read from the temporary file by the mocked second step.
     */
    private final List<DataChunk> written = new ArrayList<>();

    /**
     * Temporary folder.
     */
    @TempDir
    private Path folder;

    /**
     * Clears the recorded data.
     */
    @BeforeEach
    void setUp() {
        summaryReference.set(null);
        written.clear();
    }

    /**
     * Checks the constructors with a file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFile_isReadyAndHasFile() throws Exception {
        final var file = folder.resolve(OUTPUT_NAME).toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var first = mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(createReader(), file).defaultAnswer(CALLS_REAL_METHODS));
        final var second = mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(createReader(), file, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertEquals(file, first.getFile());
        assertTrue(first.isReady());
        assertNull(first.getListener());
        assertEquals(listener, second.getListener());
        assertTrue(second.isReady());
    }

    /**
     * Checks the constructors with a stream.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenStream_isReadyAndHasNoFile() throws Exception {
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);

        final var first = mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(createReader(), out).defaultAnswer(CALLS_REAL_METHODS));
        final var second = mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(createReader(), out, listener).defaultAnswer(CALLS_REAL_METHODS));

        assertNull(first.getFile());
        assertEquals(out, first.getStream());
        assertTrue(first.isReady());
        assertEquals(listener, second.getListener());
    }

    /**
     * Checks that a writer without a reader is not ready and cannot write.
     */
    @Test
    void write_whenNoReader_isNotReadyAndThrowsNotReadyException() {
        final var writer = createWriter(null, new ByteArrayOutputStream(), null, none());

        assertFalse(writer.isReady());
        assertThrows(NotReadyException.class, writer::write);
    }

    /**
     * Checks that writing while locked fails.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLocked_throwsLockedException() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, none());
        writer.locked = true;

        assertThrows(LockedException.class, writer::write);
    }

    /**
     * Checks that the temporary folder can be changed, except while writing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setTemporaryFolder_whenLocked_throwsLockedException() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, none());
        assertNull(writer.getTemporaryFolder());

        writer.setTemporaryFolder(folder.toFile());
        assertEquals(folder.toFile(), writer.getTemporaryFolder());

        writer.locked = true;
        assertThrows(LockedException.class, () -> writer.setTemporaryFolder(null));
    }

    /**
     * Checks the summary of chunks of triangles, lines and points.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTrianglesLinesAndPoints_summarizesThem() throws Exception {
        final var triangles = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2, 0, 2, 3});
        final var lines = chunk(PrimitiveType.LINES, SQUARE, new int[]{0, 1, 2, 3});
        final var points = chunk(PrimitiveType.POINTS, SQUARE, null);
        final var writer = createWriter(createReader(triangles, lines, points), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.POINTS, GeometryFeature.LINES));

        writer.write();

        final var summary = summaryReference.get();
        assertEquals(3L * SQUARE_VERTICES, summary.getVertexCount());
        assertEquals(2L, summary.getTriangleCount());
        assertEquals(2L, summary.getLineCount());
        assertEquals((long) SQUARE_VERTICES, summary.getPointCount());
        assertFalse(summary.hasNormals());
        assertFalse(summary.hasColors());
        assertFalse(summary.hasAlpha());
        assertFalse(summary.hasTextureCoordinates());
        assertTrue(summary.getAttributes().isEmpty());
        assertEquals(CHUNKS, written.size());
        assertNull(written.get(2).getIndicesData());
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a triangle chunk without indices counts its vertices as consecutive triangles.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTrianglesWithoutIndices_countsConsecutiveTriangles() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, null);
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, none());

        writer.write();

        assertEquals(1L, summaryReference.get().getTriangleCount());
        assertArrayEquals(new int[]{0, 1, 2}, AbstractStagedMeshWriter.indicesOf(written.get(0)));
    }

    /**
     * Checks the data that the format holds and the chunks that lack it, which get zeros and white.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFormatHoldsEverything_keepsDataAndCompletesChunks() throws Exception {
        final var first = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2, 0, 2, 3});
        first.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1, 0, 0, 1});
        first.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 1, 1, 0, 1});
        first.setColorComponents(RGBA);
        first.setColorData(new short[]{1, 2, 3, 100, 1, 2, 3, 255, 1, 2, 3, 255, 1, 2, 3, 255});
        first.addVertexAttribute(new VertexAttribute(SCALAR, 1, new float[]{1, 2, 3, 4}));
        final var second = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        final var writer = createWriter(createReader(first, second), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                        GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA,
                        GeometryFeature.EXTRA_ATTRIBUTES));

        writer.write();

        final var summary = summaryReference.get();
        assertTrue(summary.hasNormals());
        assertTrue(summary.hasColors());
        assertTrue(summary.hasAlpha());
        assertTrue(summary.hasTextureCoordinates());
        assertEquals(1, summary.getAttributes().get(SCALAR));
        assertTrue(writer.getLostFeatures().isEmpty());

        final var completed = AbstractStagedMeshWriter.complete(written.get(1), summary);
        assertArrayEquals(new float[NORMAL_VALUES], completed.getNormalsData(), DELTA);
        assertArrayEquals(new float[UV_VALUES], completed.getTextureCoordinatesData(), DELTA);
        assertEquals(RGBA, completed.getColorComponents());
        assertEquals(RGBA * SQUARE_VERTICES, completed.getColorData().length);
        assertEquals(OPAQUE, completed.getColorData()[0]);
        assertArrayEquals(new float[SQUARE_VERTICES], completed.getVertexAttribute(SCALAR).getValues(), DELTA);
        assertArrayEquals(new int[]{0, 1, 2}, completed.getIndicesData());

        final var same = AbstractStagedMeshWriter.complete(written.get(0), summary);
        assertArrayEquals(new short[]{1, 2, 3, 100, 1, 2, 3, 255, 1, 2, 3, 255, 1, 2, 3, 255},
                same.getColorData());
    }

    /**
     * Checks that colors are reduced to RGB and attributes widened when the summary says so.
     *
     * @throws Exception if something fails.
     */
    @Test
    void complete_whenChunkHasNoIndicesAndNarrowerColors_adaptsThemToTheSummary() throws Exception {
        final var first = chunk(PrimitiveType.POINTS, SQUARE, null);
        first.setColorComponents(RGB);
        first.setColorData(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});
        first.addVertexAttribute(new VertexAttribute(SCALAR, 2, new float[]{1, 2, 3, 4, 5, 6, 7, 8}));
        final var second = chunk(PrimitiveType.POINTS, SQUARE, null);
        second.setColorComponents(RGB);
        second.setColorData(new short[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12});
        second.addVertexAttribute(new VertexAttribute(SCALAR, 1, new float[]{1, 2, 3, 4}));
        final var writer = createWriter(createReader(first, second), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.POINTS, GeometryFeature.VERTEX_COLORS, GeometryFeature.EXTRA_ATTRIBUTES));
        writer.write();

        final var completed = AbstractStagedMeshWriter.complete(written.get(1), summaryReference.get());

        assertEquals(RGB, completed.getColorComponents());
        assertArrayEquals(new float[]{1, 0, 2, 0, 3, 0, 4, 0}, completed.getVertexAttribute(SCALAR).getValues(),
                DELTA);
        assertNull(completed.getIndicesData());
    }

    /**
     * Checks that the data that the format does not hold is dropped and reported as lost, once for each feature.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFormatHoldsNothing_dropsDataAndReportsLostFeatures() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        chunk.setNormalsData(new float[NORMAL_VALUES]);
        chunk.setTextureCoordinatesData(new float[UV_VALUES]);
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{1, 2, 3, 100, 1, 2, 3, 255, 1, 2, 3, 255, 1, 2, 3, 255});
        chunk.addVertexAttribute(new VertexAttribute(SCALAR, 1, new float[SQUARE_VERTICES]));
        chunk.setName("name");
        final var listener = mock(GeometryWriterListener.class);
        final var writer = createWriter(createReader(chunk, chunk), new ByteArrayOutputStream(), listener, none());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.TEXTURE_COORDINATES,
                GeometryFeature.VERTEX_COLORS, GeometryFeature.COLOR_ALPHA, GeometryFeature.EXTRA_ATTRIBUTES,
                GeometryFeature.NAMES), writer.getLostFeatures());
        verify(listener).onFeatureLost(writer, GeometryFeature.NORMALS);
        final var read = written.get(0);
        assertFalse(read.isNormalsDataAvailable());
        assertFalse(read.isTextureCoordinatesDataAvailable());
        assertFalse(read.isColorDataAvailable());
        assertFalse(read.areVertexAttributesAvailable());
        assertFalse(summaryReference.get().hasColors());
    }

    /**
     * Checks that alpha is dropped, and reported, when colors are held but alpha is not.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAlphaIsNotHeld_writesRgbAndReportsAlpha() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{1, 2, 3, 100, 1, 2, 3, 255, 1, 2, 3, 255, 1, 2, 3, 255});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.VERTEX_COLORS));

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.COLOR_ALPHA), writer.getLostFeatures());
        assertEquals(RGB, written.get(0).getColorComponents());
        assertFalse(summaryReference.get().hasAlpha());
    }

    /**
     * Checks that float colors are written as sRGB colors and reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFloatColors_writesSrgbColors() throws Exception {
        final var chunk = chunk(PrimitiveType.POINTS, SQUARE, null);
        chunk.setColorComponents(RGB);
        chunk.setFloatColorData(new float[]{0, HALF, 1, 0, HALF, 1, 0, HALF, 1, 0, HALF, 1});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null,
                EnumSet.of(GeometryFeature.POINTS, GeometryFeature.VERTEX_COLORS,
                        GeometryFeature.FLOAT_COLORS));

        writer.write();

        assertEquals(RGB, written.get(0).getColorComponents());
        assertEquals(0, written.get(0).getColorData()[0]);
        assertEquals(SRGBColors.toSrgb(HALF), written.get(0).getColorData()[1]);
        assertEquals(OPAQUE, written.get(0).getColorData()[2]);
    }

    /**
     * Checks that a strict writer fails with the first lost feature.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStrictAndFeatureIsLost_throwsLostDataException() throws Exception {
        final var chunk = chunk(PrimitiveType.POINTS, SQUARE, null);
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, none());
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a transform is applied without being reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkHasTransform_appliesIt() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        final var matrix = Matrix.identity(MATRIX_SIZE, MATRIX_SIZE);
        matrix.setElementAt(0, MATRIX_SIZE - 1, TRANSLATION_X);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, none());

        writer.write();

        assertEquals(MOVED_X, written.get(0).getVerticesCoordinatesData()[0], DELTA);
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that chunks without vertices are skipped and an empty source gives an empty summary.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsEmpty_givesEmptySummary() throws Exception {
        final var empty = new DataChunk();
        empty.setPrimitiveType(PrimitiveType.TRIANGLES);
        empty.setVerticesCoordinatesData(new float[0]);
        final var writer = createWriter(createReader(empty), new ByteArrayOutputStream(), null, none());

        writer.write();

        assertEquals(0L, summaryReference.get().getVertexCount());
        assertTrue(written.isEmpty());
    }

    /**
     * Checks that a corrupted chunk fails writing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunkIsNotValid_throwsGeometryDataException() throws Exception {
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 9});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), null, none());

        assertThrows(GeometryDataException.class, writer::write);
        assertFalse(writer.isLocked());
    }

    /**
     * Checks the notifications of the listener and the progress helper.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenListener_notifiesStartChunksAndEnd() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk), new ByteArrayOutputStream(), listener, none());
        doAnswer(invocation -> {
            writer.notifyWritten(1L, 2L);
            writer.notifyWritten(1L, 0L);
            return null;
        }).when(writer).writeFile(any(), any(), any());

        writer.write();

        verify(listener).onWriteStart(writer);
        verify(listener).onChunkAvailable(writer, chunk);
        verify(listener).onWriteProgressChange(writer, HALF);
        verify(listener, atLeastOnce()).onWriteEnd(writer);
    }

    /**
     * Checks that notifying progress without a listener does nothing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void notifyWritten_whenNoListener_doesNothing() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, none());

        writer.notifyWritten(1L, 2L);

        assertNull(writer.getListener());
    }

    /**
     * Checks that the output file is written and the temporary file is deleted.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFile_writesToFileAndDeletesTemporaryFile() throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk), output, null, none());
        doAnswer(invocation -> {
            invocation.<OutputStream>getArgument(0).write(1);
            return null;
        }).when(writer).writeFile(any(), any(), any());

        writer.write();

        assertEquals(1, Files.readAllBytes(output.toPath()).length);
        assertEquals(1, countFiles(folder.toFile()));
    }

    /**
     * Checks that the temporary folder is used and a stream is not closed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTemporaryFolderAndStream_usesFolderAndDoesNotCloseStream() throws Exception {
        final var temporary = Files.createDirectory(folder.resolve("temporary"));
        final var out = mock(OutputStream.class);
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk), out, null, none());
        writer.setTemporaryFolder(temporary.toFile());
        final var inFolder = new int[1];
        doAnswer(invocation -> {
            try (var files = Files.list(temporary)) {
                inFolder[0] = (int) files.count();
            }
            return null;
        }).when(writer).writeFile(any(), any(), any());

        writer.write();

        assertEquals(1, inFolder[0]);
        verify(out, never()).close();
        verify(out, atLeastOnce()).flush();
        try (var files = Files.list(temporary)) {
            assertEquals(0L, files.count());
        }
    }

    /**
     * Checks that a failure writing deletes the temporary file and the partly written output file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenWritingFails_deletesTemporaryAndOutputFiles() throws Exception {
        final var output = folder.resolve(OUTPUT_NAME).toFile();
        final var chunk = chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk), output, null, none());
        doThrow(new IOException("failure")).when(writer).writeFile(any(), any(), any());

        assertThrows(IOException.class, writer::write);

        assertFalse(output.exists());
        assertEquals(0, countFiles(folder.toFile()));
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that a failure reading keeps an existing output file and deletes the temporary file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenReadingFails_keepsExistingOutputAndDeletesTemporaryFile() throws Exception {
        final var output = Files.write(folder.resolve(OUTPUT_NAME), new byte[]{1, 2, 3}).toFile();
        final var reader = createReader();
        doThrow(new GeometryDataException("failure")).when(reader).read();
        final var writer = createWriter(reader, output, null, none());

        assertThrows(GeometryDataException.class, writer::write);

        assertEquals(EXISTING_BYTES, Files.readAllBytes(output.toPath()).length);
        assertEquals(1, countFiles(folder.toFile()));
    }

    /**
     * Checks that the output cannot be the file read by the reader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOutputIsReaderFile_throwsIOException() throws Exception {
        final var source = folder.resolve(SOURCE_NAME).toFile();
        try (var writer = new BinaryV3Writer(source, ByteOrder.LITTLE_ENDIAN, false)) {
            writer.writeChunk(chunk(PrimitiveType.TRIANGLES, SQUARE, new int[]{0, 1, 2}));
            writer.finish();
        }
        final var length = source.length();

        try (var reader = new BinaryReader(source)) {
            final var writer = createWriter(reader, source, null, none());

            assertThrows(IOException.class, writer::write);
        }
        assertEquals(length, source.length());
    }

    /**
     * Checks that processing a texture does nothing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void processTextureFile_whenCalled_doesNothing() throws Exception {
        final var writer = createWriter(createReader(), new ByteArrayOutputStream(), null, none());
        final var textureFile = Files.createFile(folder.resolve("texture.png")).toFile();

        writer.processTextureFile(new Texture(1), textureFile);

        assertTrue(textureFile.exists());
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Gets an empty set of features.
     *
     * @return empty set.
     */
    private static Set<GeometryFeature> none() {
        return EnumSet.noneOf(GeometryFeature.class);
    }

    /**
     * Counts the files of a folder.
     *
     * @param directory folder.
     * @return number of files that are not directories.
     * @throws IOException if the folder cannot be listed.
     */
    private static long countFiles(final File directory) throws IOException {
        try (var files = Files.list(directory.toPath())) {
            return files.filter(path -> !Files.isDirectory(path)).count();
        }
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

    /**
     * Creates a mocked writer to a stream.
     *
     * @param reader   reader of the source.
     * @param out      output stream.
     * @param listener listener, or null.
     * @param held     features that the format holds.
     * @return mocked writer.
     */
    private AbstractStagedMeshWriter createWriter(final GeometryReader reader, final OutputStream out,
                                                  final GeometryWriterListener listener,
                                                  final Set<GeometryFeature> held) {
        final var writer = listener != null
                ? mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(reader, out, listener).defaultAnswer(CALLS_REAL_METHODS))
                : mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(reader, out).defaultAnswer(CALLS_REAL_METHODS));
        return record(writer, held);
    }

    /**
     * Creates a mocked writer to a file.
     *
     * @param reader   reader of the source.
     * @param output   output file.
     * @param listener listener, or null.
     * @param held     features that the format holds.
     * @return mocked writer.
     */
    private AbstractStagedMeshWriter createWriter(final GeometryReader reader, final File output,
                                                  final GeometryWriterListener listener,
                                                  final Set<GeometryFeature> held) {
        final var writer = listener != null
                ? mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(reader, output, listener).defaultAnswer(CALLS_REAL_METHODS))
                : mock(AbstractStagedMeshWriter.class,
                withSettings().useConstructor(reader, output).defaultAnswer(CALLS_REAL_METHODS));
        return record(writer, held);
    }

    /**
     * Stubs the abstract methods of a writer so that they record what the base class gives them.
     *
     * @param writer mocked writer.
     * @param held   features that the format holds.
     * @return the same writer.
     */
    private AbstractStagedMeshWriter record(final AbstractStagedMeshWriter writer, final Set<GeometryFeature> held) {
        try {
            doReturn(held).when(writer).getHeldFeatures();
            doAnswer(invocation -> {
                summaryReference.set(invocation.getArgument(2));
                try (var reader = AbstractStagedMeshWriter.openStaged(invocation.getArgument(1))) {
                    final var iterator = reader.read();
                    while (iterator.hasNext()) {
                        written.add(iterator.next());
                    }
                }
                return null;
            }).when(writer).writeFile(any(), any(), any());
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        return writer;
    }
}
