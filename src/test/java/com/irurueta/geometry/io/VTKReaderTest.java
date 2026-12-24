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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link VTKReader}.
 */
class VTKReaderTest {

    /**
     * Tolerance used to compare floats.
     */
    private static final float ABSOLUTE_ERROR = 1e-4f;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS = 3;

    /**
     * Number of indices of a triangle.
     */
    private static final int CORNERS = 3;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Number of vertices of the sphere samples.
     */
    private static final int SPHERE_VERTICES = 34;

    /**
     * Number of triangles of the sphere samples.
     */
    private static final int SPHERE_TRIANGLES = 64;

    /**
     * Half height of the sphere samples.
     */
    private static final float SPHERE_HALF_HEIGHT = 0.5f;

    /**
     * Number of vertices of the square.
     */
    private static final int SQUARE_VERTICES = 4;

    /**
     * Number of triangles of the square.
     */
    private static final int SQUARE_TRIANGLES = 2;

    /**
     * Coordinates of a square.
     */
    private static final float[] SQUARE = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

    /**
     * Indices of the triangles of the square.
     */
    private static final int[] SQUARE_INDICES = {0, 1, 2, 0, 2, 3};

    /**
     * Legacy file of a triangle.
     */
    private static final String LEGACY_TRIANGLE = "# vtk DataFile Version 3.0\nt\nASCII\nDATASET POLYDATA\n"
            + "POINTS 3 float\n0 0 0 1 0 0 0 1 0\nPOLYGONS 1 4\n3 0 1 2\n";

    /**
     * Folder for the generated files.
     */
    @TempDir
    Path folder;

    /**
     * Checks that the default constructor creates a reader without file.
     */
    @Test
    void constructor_whenNoArguments_createsNotReadyReader() {
        final var reader = new VTKReader();

        assertFalse(reader.isReady());
        assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.VTK, reader.getGeometryFormat());
    }

    /**
     * Checks the constructors that take a maximum number of vertices.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() throws IOException {
        final var file = write(LEGACY_TRIANGLE, "a.vtk");
        final var listener = mock(GeometryReaderListener.class);

        assertEquals(SMALL_CHUNK, new VTKReader(SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new VTKReader(file, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new VTKReader(listener, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new VTKReader(file, listener, SMALL_CHUNK).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors that take a file or a listener.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenFileAndListener_setsThem() throws IOException {
        final var file = write(LEGACY_TRIANGLE, "a.vtk");
        final var listener = mock(GeometryReaderListener.class);

        assertTrue(new VTKReader(file).isReady());
        assertEquals(listener, new VTKReader(listener).getListener());
        final var both = new VTKReader(file, listener);
        assertTrue(both.isReady());
        assertEquals(listener, both.getListener());
    }

    /**
     * Checks that a maximum number of vertices lower than 1 is rejected.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgument() throws IOException {
        final var file = write(LEGACY_TRIANGLE, "a.vtk");
        final var listener = mock(GeometryReaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new VTKReader(0));
        assertThrows(IllegalArgumentException.class, () -> new VTKReader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new VTKReader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new VTKReader(file, listener, 0));
    }

    /**
     * Checks that legacy and XML files are valid, and can be read after validating them.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenVtkFiles_returnsTrueAndAllowsReading() throws Exception {
        for (final var name : List.of("vtk/vtk-sphere-ascii.vtk", "vtk/vtk-sphere-ascii.vtp")) {
            try (var reader = new VTKReader(TestFiles.get(name))) {
                assertTrue(reader.isValidFile());
                assertTrue(reader.isValidFile());
                assertEquals(SPHERE_TRIANGLES, countTriangles(readAll(reader)));
            }
        }
    }

    /**
     * Checks that other files are not valid.
     *
     * @param content content of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "OFF\n", "<other/>", "# vtk", "<?xml version=\"1.0\"?>\n<VTKFil/>"})
    void isValidFile_whenOtherContent_returnsFalse(final String content) throws Exception {
        try (var reader = new VTKReader(write(content, "x.vtk"))) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that validation needs a file.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var reader = new VTKReader();

        assertThrows(IOException.class, reader::isValidFile);
    }

    /**
     * Checks that reading needs a file.
     */
    @Test
    void read_whenNoFile_throwsNotReady() {
        final var reader = new VTKReader();

        assertThrows(NotReadyException.class, reader::read);
    }

    /**
     * Checks that a small legacy file is read.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenLegacyTriangle_returnsOneChunk() throws Exception {
        final var chunks = readAll(new VTKReader(write(LEGACY_TRIANGLE, "t.vtk")));

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.TRIANGLES, chunks.get(0).getPrimitiveType());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunks.get(0).getVerticesCoordinatesData(),
                ABSOLUTE_ERROR);
        assertEquals(CORNERS, chunks.get(0).getIndicesData().length);
    }

    /**
     * Checks that the file access is chosen by the content and not by the extension.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenExtensionDoesNotMatch_choosesByContent() throws Exception {
        final var legacy = Files.copy(TestFiles.get("vtk/vtk-sphere-ascii.vtk").toPath(), folder.resolve("a.vtp"));
        final var xml = Files.copy(TestFiles.get("vtk/vtk-sphere-ascii.vtp").toPath(), folder.resolve("b.vtk"));

        assertEquals(SPHERE_TRIANGLES, countTriangles(readAll(new VTKReader(legacy.toFile()))));
        assertEquals(SPHERE_TRIANGLES, countTriangles(readAll(new VTKReader(xml.toFile()))));
    }

    /**
     * Checks the committed samples, generated by VTK, in every encoding.
     *
     * @param name name of the sample.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"vtk/vtk-sphere-ascii.vtk", "vtk/vtk-sphere-binary.vtk", "vtk/vtk-sphere-ascii.vtp",
            "vtk/vtk-sphere-appended-raw.vtp", "vtk/vtk-sphere-base64-zlib.vtp", "vtk/vtk-sphere-raw-uncompressed.vtp"})
    void read_whenSphereSample_returnsReferenceCounts(final String name) throws Exception {
        final var chunks = readAll(new VTKReader(TestFiles.get(name)));

        assertEquals(SPHERE_TRIANGLES, countTriangles(chunks));
        var vertices = 0;
        for (final var chunk : chunks) {
            vertices += chunk.getVerticesCoordinatesData().length / COORDS;
            final var coords = chunk.getVerticesCoordinatesData();
            for (var i = 2; i < coords.length; i += COORDS) {
                assertTrue(Math.abs(coords[i]) <= SPHERE_HALF_HEIGHT + ABSOLUTE_ERROR);
            }
        }
        assertEquals(SPHERE_VERTICES, vertices);
    }

    /**
     * Checks that a file is split in chunks when it has too many vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenChunkIsTooBig_splitsIt() throws Exception {
        final var chunks = readAll(new VTKReader(TestFiles.get("vtk/vtk-sphere-ascii.vtk"), SMALL_CHUNK));

        assertTrue(chunks.size() > 1);
        assertEquals(SPHERE_TRIANGLES, countTriangles(chunks));
        for (final var chunk : chunks) {
            assertTrue(chunk.getVerticesCoordinatesData().length / COORDS <= SMALL_CHUNK);
        }
    }

    /**
     * Checks the round trip of the writer in every storage mode.
     *
     * @param mode storage mode.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(VTKStorageMode.class)
    void read_whenWrittenByWriter_returnsTheSameMesh(final VTKStorageMode mode) throws Exception {
        final var name = mode.name().startsWith("LEGACY") ? "round.vtk" : "round.vtp";
        final var file = folder.resolve(name).toFile();
        final var source = new DataChunk();
        source.setVerticesCoordinatesData(SQUARE.clone());
        source.setPrimitiveType(PrimitiveType.TRIANGLES);
        source.setIndicesData(SQUARE_INDICES.clone());
        final var writer = new VTKWriter(createReader(source), file);
        writer.setStorageMode(mode);
        writer.write();

        final var chunks = readAll(new VTKReader(file));

        assertEquals(1, chunks.size());
        assertEquals(SQUARE_VERTICES, chunks.get(0).getVerticesCoordinatesData().length / COORDS);
        assertEquals(SQUARE_TRIANGLES, countTriangles(chunks));
        assertArrayEquals(SQUARE, chunks.get(0).getVerticesCoordinatesData(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that progress is notified, never decreases and ends at 1.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var progress = new ArrayList<Float>();
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1, Float.class));
            return null;
        }).when(listener).onReadProgressChange(any(), anyFloat());
        try (var reader = new VTKReader(TestFiles.get("vtk/vtk-sphere-binary.vtk"), listener)) {
            readAll(reader);
        }

        verify(listener, times(1)).onReadStart(any());
        verify(listener, times(1)).onReadEnd(any());
        verify(listener, atLeastOnce()).onReadProgressChange(any(), anyFloat());
        assertEquals(1.0f, progress.get(progress.size() - 1), ABSOLUTE_ERROR);
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
    }

    /**
     * Checks that the reader is locked while reading and can read again afterwards.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenReading_isLockedUntilTheEndAndCanReread() throws Exception {
        try (var reader = new VTKReader(TestFiles.get("vtk/vtk-sphere-ascii.vtk"))) {
            final var iterator = reader.read();

            assertTrue(reader.isLocked());
            assertThrows(LockedException.class, reader::read);
            assertThrows(LockedException.class, reader::isValidFile);
            while (iterator.hasNext()) {
                iterator.next();
            }

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            assertEquals(SPHERE_TRIANGLES, countTriangles(readAll(reader)));
        }
    }

    /**
     * Checks that a reader can read again after a failure and does not keep temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenFailure_unlocksAndReleasesFiles() throws Exception {
        final var bad = write("# vtk DataFile Version 3.0\nt\nASCII\nDATASET POLYDATA\nPOINTS 3 float\n0 0 0\n",
                "bad.vtk");
        try (var reader = new VTKReader(bad)) {
            assertThrows(GeometryDataException.class, reader::read);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            reader.setFile(write(LEGACY_TRIANGLE, "good.vtk"));
            assertEquals(1, countTriangles(readAll(reader)));
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that a file that is neither legacy nor XML VTK is a geometry data exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenNotVtk_throwsGeometryDataException() throws Exception {
        try (var reader = new VTKReader(write("OFF\n", "x.vtk"))) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a truncated XML file is a geometry data exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenTruncatedXml_throwsGeometryDataException() throws Exception {
        final var content = Files.readString(TestFiles.get("vtk/vtk-sphere-ascii.vtp").toPath(),
                StandardCharsets.UTF_8);
        try (var reader = new VTKReader(write(content.substring(0, content.length() / 2), "cut.vtp"))) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Writes a file.
     *
     * @param content content of the file.
     * @param name    name of the file.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final String content, final String name) throws IOException {
        final var file = folder.resolve(name).toFile();
        Files.writeString(file.toPath(), content, StandardCharsets.UTF_8);
        return file;
    }

    /**
     * Reads every chunk of a reader and closes it.
     *
     * @param reader reader to read from.
     * @return chunks read.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final VTKReader reader) throws Exception {
        try (reader) {
            final var result = new ArrayList<DataChunk>();
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                result.add(iterator.next());
            }
            return result;
        }
    }

    /**
     * Counts the triangles of some chunks.
     *
     * @param chunks chunks to count.
     * @return number of triangles.
     */
    private static int countTriangles(final List<DataChunk> chunks) {
        return chunks.stream().mapToInt(c -> c.getIndicesData().length / CORNERS).sum();
    }

    /**
     * Creates a reader that returns the given chunk.
     *
     * @param chunk chunk to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader createReader(final DataChunk chunk) throws Exception {
        final var reader = mock(GeometryReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        final var iterator = mock(DataChunkIterator.class);
        final var served = new boolean[1];
        when(iterator.hasNext()).thenAnswer(invocation -> !served[0]);
        when(iterator.next()).thenAnswer(invocation -> {
            served[0] = true;
            return chunk;
        });
        doReturn(iterator).when(reader).read();
        return reader;
    }
}
