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
 * Tests for {@link VTKLoader}.
 */
class VTKLoaderTest {

    /**
     * Folder containing the fixture files.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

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
     * Checks that the default constructor creates a loader without file.
     */
    @Test
    void constructor_whenNoArguments_createsNotReadyLoader() {
        final var loader = new VTKLoader();

        assertFalse(loader.isReady());
        assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.VTK, loader.getGeometryFormat());
    }

    /**
     * Checks the constructors that take a maximum number of vertices.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() throws IOException {
        final var file = write(LEGACY_TRIANGLE, "a.vtk");
        final var listener = mock(GeometryLoaderListener.class);

        assertEquals(SMALL_CHUNK, new VTKLoader(SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new VTKLoader(file, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new VTKLoader(listener, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new VTKLoader(file, listener, SMALL_CHUNK).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors that take a file or a listener.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenFileAndListener_setsThem() throws IOException {
        final var file = write(LEGACY_TRIANGLE, "a.vtk");
        final var listener = mock(GeometryLoaderListener.class);

        assertTrue(new VTKLoader(file).isReady());
        assertEquals(listener, new VTKLoader(listener).getListener());
        final var both = new VTKLoader(file, listener);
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
        final var listener = mock(GeometryLoaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new VTKLoader(0));
        assertThrows(IllegalArgumentException.class, () -> new VTKLoader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new VTKLoader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new VTKLoader(file, listener, 0));
    }

    /**
     * Checks that the head of legacy files is detected.
     */
    @Test
    void isLegacyHead_whenLegacyHead_returnsTrue() {
        final var bytes = LEGACY_TRIANGLE.getBytes(StandardCharsets.US_ASCII);

        assertTrue(VTKLoader.isLegacyHead(bytes, bytes.length));
    }

    /**
     * Checks that other heads are not detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "# vtk", "# VTK DataFile", " # vtk DataFile", "<VTKFile>", "OFF\n"})
    void isLegacyHead_whenOtherHead_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.US_ASCII);

        assertFalse(VTKLoader.isLegacyHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isLegacyHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = LEGACY_TRIANGLE.getBytes(StandardCharsets.US_ASCII);

        assertFalse(VTKLoader.isLegacyHead(bytes, "# vtk DataFile".length() - 1));
    }

    /**
     * Checks that legacy and XML files are valid, and can be loaded after validating them.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenVtkFiles_returnsTrueAndAllowsLoading() throws Exception {
        for (final var name : List.of("vtk-sphere-ascii.vtk", "vtk-sphere-ascii.vtp")) {
            try (var loader = new VTKLoader(new File(INPUT_FOLDER + name))) {
                assertTrue(loader.isValidFile());
                assertTrue(loader.isValidFile());
                assertEquals(SPHERE_TRIANGLES, countTriangles(loadAll(loader)));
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
        try (var loader = new VTKLoader(write(content, "x.vtk"))) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that validation needs a file.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new VTKLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that loading needs a file.
     */
    @Test
    void load_whenNoFile_throwsNotReady() {
        final var loader = new VTKLoader();

        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Checks that a small legacy file is loaded.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenLegacyTriangle_returnsOneChunk() throws Exception {
        final var chunks = loadAll(new VTKLoader(write(LEGACY_TRIANGLE, "t.vtk")));

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.TRIANGLES, chunks.get(0).getPrimitiveType());
        assertArrayEquals(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0}, chunks.get(0).getVerticesCoordinatesData(),
                ABSOLUTE_ERROR);
        assertEquals(CORNERS, chunks.get(0).getIndicesData().length);
    }

    /**
     * Checks that the reader is chosen by the content and not by the extension.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenExtensionDoesNotMatch_choosesByContent() throws Exception {
        final var legacy = Files.copy(Path.of(INPUT_FOLDER + "vtk-sphere-ascii.vtk"), folder.resolve("a.vtp"));
        final var xml = Files.copy(Path.of(INPUT_FOLDER + "vtk-sphere-ascii.vtp"), folder.resolve("b.vtk"));

        assertEquals(SPHERE_TRIANGLES, countTriangles(loadAll(new VTKLoader(legacy.toFile()))));
        assertEquals(SPHERE_TRIANGLES, countTriangles(loadAll(new VTKLoader(xml.toFile()))));
    }

    /**
     * Checks the committed samples, generated by VTK, in every encoding.
     *
     * @param name name of the sample.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"vtk-sphere-ascii.vtk", "vtk-sphere-binary.vtk", "vtk-sphere-ascii.vtp",
            "vtk-sphere-appended-raw.vtp", "vtk-sphere-base64-zlib.vtp", "vtk-sphere-raw-uncompressed.vtp"})
    void load_whenSphereSample_returnsReferenceCounts(final String name) throws Exception {
        final var chunks = loadAll(new VTKLoader(new File(INPUT_FOLDER + name)));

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
    void load_whenChunkIsTooBig_splitsIt() throws Exception {
        final var chunks = loadAll(new VTKLoader(new File(INPUT_FOLDER + "vtk-sphere-ascii.vtk"), SMALL_CHUNK));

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
    void load_whenWrittenByWriter_returnsTheSameMesh(final VTKStorageMode mode) throws Exception {
        final var name = mode.name().startsWith("LEGACY") ? "round.vtk" : "round.vtp";
        final var file = folder.resolve(name).toFile();
        final var source = new DataChunk();
        source.setVerticesCoordinatesData(SQUARE.clone());
        source.setPrimitiveType(PrimitiveType.TRIANGLES);
        source.setIndicesData(SQUARE_INDICES.clone());
        final var writer = new VTKWriter(createLoader(source), file);
        writer.setStorageMode(mode);
        writer.write();

        final var chunks = loadAll(new VTKLoader(file));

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
    void load_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var progress = new ArrayList<Float>();
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1, Float.class));
            return null;
        }).when(listener).onLoadProgressChange(any(), anyFloat());
        try (var loader = new VTKLoader(new File(INPUT_FOLDER + "vtk-sphere-binary.vtk"), listener)) {
            loadAll(loader);
        }

        verify(listener, times(1)).onLoadStart(any());
        verify(listener, times(1)).onLoadEnd(any());
        verify(listener, atLeastOnce()).onLoadProgressChange(any(), anyFloat());
        assertEquals(1.0f, progress.get(progress.size() - 1), ABSOLUTE_ERROR);
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
    }

    /**
     * Checks that the loader is locked while loading and can load again afterwards.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenLoading_isLockedUntilTheEndAndCanReload() throws Exception {
        try (var loader = new VTKLoader(new File(INPUT_FOLDER + "vtk-sphere-ascii.vtk"))) {
            final var iterator = loader.load();

            assertTrue(loader.isLocked());
            assertThrows(LockedException.class, loader::load);
            assertThrows(LockedException.class, loader::isValidFile);
            while (iterator.hasNext()) {
                iterator.next();
            }

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            assertEquals(SPHERE_TRIANGLES, countTriangles(loadAll(loader)));
        }
    }

    /**
     * Checks that a loader can load again after a failure and does not keep temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFailure_unlocksAndReleasesFiles() throws Exception {
        final var bad = write("# vtk DataFile Version 3.0\nt\nASCII\nDATASET POLYDATA\nPOINTS 3 float\n0 0 0\n",
                "bad.vtk");
        try (var loader = new VTKLoader(bad)) {
            assertThrows(LoaderException.class, loader::load);

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            loader.setFile(write(LEGACY_TRIANGLE, "good.vtk"));
            assertEquals(1, countTriangles(loadAll(loader)));
            assertFalse(loader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that a file that is neither legacy nor XML VTK is a loader exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNotVtk_throwsLoaderException() throws Exception {
        try (var loader = new VTKLoader(write("OFF\n", "x.vtk"))) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a truncated XML file is a loader exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenTruncatedXml_throwsLoaderException() throws Exception {
        final var content = Files.readString(Path.of(INPUT_FOLDER + "vtk-sphere-ascii.vtp"), StandardCharsets.UTF_8);
        try (var loader = new VTKLoader(write(content.substring(0, content.length() / 2), "cut.vtp"))) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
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
     * Loads every chunk of a loader and closes it.
     *
     * @param loader loader to load from.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadAll(final VTKLoader loader) throws Exception {
        try (loader) {
            final var result = new ArrayList<DataChunk>();
            final var iterator = loader.load();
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
     * Creates a loader that returns the given chunk.
     *
     * @param chunk chunk to be returned.
     * @return mocked loader.
     * @throws Exception if something fails.
     */
    private static GeometryLoader createLoader(final DataChunk chunk) throws Exception {
        final var loader = mock(GeometryLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(loader).isReady();
        final var iterator = mock(GeometryLoaderIterator.class);
        final var served = new boolean[1];
        when(iterator.hasNext()).thenAnswer(invocation -> !served[0]);
        when(iterator.next()).thenAnswer(invocation -> {
            served[0] = true;
            return chunk;
        });
        doReturn(iterator).when(loader).load();
        return loader;
    }
}
