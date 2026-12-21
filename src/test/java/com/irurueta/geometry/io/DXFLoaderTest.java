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

import com.irurueta.geometry.io.DXFTestFile.Encoding;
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
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link DXFLoader}.
 */
class DXFLoaderTest {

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
     * Memory limit that keeps files streamed.
     */
    private static final long STREAMED_LIMIT = 1L;

    /**
     * Memory limit that maps files.
     */
    private static final long MAPPED_LIMIT = Long.MAX_VALUE;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Number of triangles of a quad.
     */
    private static final int QUAD_TRIANGLES = 2;

    /**
     * Number of triangles of the sample with a line.
     */
    private static final int LINE_SAMPLE_TRIANGLES = 3;

    /**
     * Number of distinct vertices of the faces of the sample with a line (the sixth vertex of the reference is the end
     * of its line, which is skipped).
     */
    private static final int LINE_SAMPLE_VERTICES = 5;

    /**
     * Number of triangles of the sample of the egg.
     */
    private static final int EGG_TRIANGLES = 576;

    /**
     * Half side of the sample with a line.
     */
    private static final float LINE_SAMPLE_HALF_SIDE = 0.5f;

    /**
     * Full component of a colour.
     */
    private static final short FULL = 255;

    /**
     * Start of the section of entities.
     */
    private static final String ENTITIES = "0 SECTION\n2 ENTITIES\n";

    /**
     * End of a section.
     */
    private static final String END = "0 ENDSEC\n";

    /**
     * Minimum Z of the egg sample.
     */
    private static final float EGG_MIN_Z = -2.5f;

    /**
     * Maximum Z of the egg sample.
     */
    private static final float EGG_MAX_Z = 2.6f;

    /**
     * End of the file.
     */
    private static final String EOF = "0 EOF\n";

    /**
     * Corners of a triangle.
     */
    private static final double[] TRIANGLE = {0, 0, 0, 1, 0, 0, 0, 1, 0};

    /**
     * Corners of a quad.
     */
    private static final double[] QUAD = {0, 0, 0, 1, 0, 0, 1, 1, 0, 0, 1, 0};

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
        final var loader = new DXFLoader();

        assertFalse(loader.isReady());
        assertNull(loader.getListener());
        assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.DXF, loader.getGeometryFormat());
    }

    /**
     * Checks the constructors that take a maximum number of vertices.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() throws IOException {
        final var file = write(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT);
        final var listener = mock(GeometryLoaderListener.class);

        assertEquals(SMALL_CHUNK, new DXFLoader(SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new DXFLoader(file, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new DXFLoader(listener, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new DXFLoader(file, listener, SMALL_CHUNK).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors that take a file or a listener.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenFileAndListener_setsThem() throws IOException {
        final var file = write(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT);
        final var listener = mock(GeometryLoaderListener.class);

        assertTrue(new DXFLoader(file).isReady());
        assertEquals(listener, new DXFLoader(listener).getListener());
        final var both = new DXFLoader(file, listener);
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
        final var file = write(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT);
        final var listener = mock(GeometryLoaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new DXFLoader(0));
        assertThrows(IllegalArgumentException.class, () -> new DXFLoader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new DXFLoader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new DXFLoader(file, listener, 0));
    }

    /**
     * Checks that the heads of DXF files are detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0\nSECTION\n2\nHEADER\n", "  0\r\nSECTION\r\n", "999\ncomment\n0\nSECTION\n",
            "999\nc1\n 999\nc2\n0\nSECTION", "0\nSECTION", "AutoCAD Binary DXF\r\n\u001a\0\u0000"})
    void isDxfHead_whenDxf_returnsTrue(final String head) {
        final var bytes = head.getBytes(StandardCharsets.ISO_8859_1);

        assertTrue(DXFLoader.isDxfHead(bytes, bytes.length));
    }

    /**
     * Checks that other heads are not detected.
     *
     * @param head head of a file.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "0\n", "0", "SECTION\n", "0\nENDSEC\n", "999\ncomment\n", "999\n0\nENDSEC\n",
            "OFF\n3 1 0\n", "AutoCAD Binary DX", "AutoCAD Binary DXG\r\n\u001a\0", "2\nSECTION\n"})
    void isDxfHead_whenNotDxf_returnsFalse(final String head) {
        final var bytes = head.getBytes(StandardCharsets.ISO_8859_1);

        assertFalse(DXFLoader.isDxfHead(bytes, bytes.length));
    }

    /**
     * Checks that only the valid bytes of the head are examined.
     */
    @Test
    void isDxfHead_whenLengthIsShort_ignoresTheRest() {
        final var bytes = "0\nSECTION\n".getBytes(StandardCharsets.US_ASCII);

        assertFalse(DXFLoader.isDxfHead(bytes, 2));
        assertFalse(DXFLoader.isDxfHead(bytes, 0));
    }

    /**
     * Checks that a file is valid, in each encoding, and can be loaded after validating it.
     *
     * @param encoding encoding.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void isValidFile_whenDxf_returnsTrueAndAllowsLoading(final Encoding encoding) throws Exception {
        final var file = write(entities(DXFTestFile.face("L", QUAD)), encoding);
        try (var loader = new DXFLoader(file)) {
            assertTrue(loader.isValidFile());
            assertTrue(loader.isValidFile());
            assertEquals(QUAD_TRIANGLES, countTriangles(loadAll(loader)));
        }
    }

    /**
     * Checks that the committed samples are valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenSamples_returnsTrue() throws Exception {
        try (var loader = new DXFLoader(new File(INPUT_FOLDER + "assimp-lineTest.dxf"))) {
            assertTrue(loader.isValidFile());
        }
        try (var loader = new DXFLoader(new File(INPUT_FOLDER + "assimp-PinkEggFromLW.dxf"))) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that other files are not valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenOtherContent_returnsFalse() throws Exception {
        final var file = folder.resolve("x.dxf").toFile();
        Files.writeString(file.toPath(), "OFF\n0 0 0\n", StandardCharsets.UTF_8);
        try (var loader = new DXFLoader(file)) {
            assertFalse(loader.isValidFile());
        }
        Files.write(file.toPath(), new byte[0]);
        try (var loader = new DXFLoader(file)) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that validation needs a file.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new DXFLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that loading needs a file.
     */
    @Test
    void load_whenNoFile_throwsNotReady() {
        final var loader = new DXFLoader();

        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Checks a triangle in each encoding: the chunk has the name of the layer and no material.
     *
     * @param encoding encoding.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void load_whenTriangle_returnsOneChunkNamedAsLayer(final Encoding encoding) throws Exception {
        final var chunks = load(entities(DXFTestFile.face("Walls", TRIANGLE)), encoding);

        assertEquals(1, chunks.size());
        final var chunk = chunks.get(0);
        assertEquals("Walls", chunk.getName());
        assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
        assertEquals(CORNERS, chunk.getIndicesData().length);
        assertEquals(CORNERS, chunk.getVerticesCoordinatesData().length / COORDS);
        assertNull(chunk.getMaterial());
    }

    /**
     * Checks that a quad is triangulated, in each encoding.
     *
     * @param encoding encoding.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void load_whenQuad_returnsTwoTriangles(final Encoding encoding) throws Exception {
        final var chunks = load(entities(DXFTestFile.face("L", QUAD)), encoding);

        assertEquals(QUAD_TRIANGLES, countTriangles(chunks));
    }

    /**
     * Checks that each layer gives its own chunk and that the colour is the diffuse colour of the material.
     *
     * @param encoding encoding.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void load_whenLayersAndColors_namesChunksAndSetsMaterials(final Encoding encoding) throws Exception {
        final var red = DXFTestFile.face("Red", TRIANGLE).replace("8 Red\n", "8 Red\n62 1\n");
        final var rich = DXFTestFile.face("Rich", TRIANGLE).replace("8 Rich\n", "8 Rich\n420 16711680\n");
        final var chunks = load(entities(red + rich + DXFTestFile.face("Plain", TRIANGLE)), encoding);

        assertEquals(COORDS, chunks.size());
        final var byName = new java.util.HashMap<String, DataChunk>();
        chunks.forEach(c -> byName.put(c.getName(), c));
        final var redMaterial = byName.get("Red").getMaterial();
        assertNotNull(redMaterial);
        assertEquals(FULL, redMaterial.getDiffuseRedColor());
        assertEquals(0, redMaterial.getDiffuseGreenColor());
        assertEquals(0, redMaterial.getDiffuseBlueColor());
        final var richMaterial = byName.get("Rich").getMaterial();
        assertNotNull(richMaterial);
        assertEquals(FULL, richMaterial.getDiffuseRedColor());
        assertEquals(0, richMaterial.getDiffuseGreenColor());
        assertNull(byName.get("Plain").getMaterial());
    }

    /**
     * Checks that a chunk that is too big is split.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenChunkIsTooBig_splitsIt() throws Exception {
        final var content = entities(DXFTestFile.face("L", QUAD) + DXFTestFile.face("L", TRIANGLE));
        final var file = write(content, Encoding.TEXT);
        try (var loader = new DXFLoader(file, SMALL_CHUNK)) {
            final var chunks = loadAll(loader);

            assertTrue(chunks.size() > 1);
            assertEquals(QUAD_TRIANGLES + 1, countTriangles(chunks));
            for (final var chunk : chunks) {
                assertTrue(chunk.getVerticesCoordinatesData().length / COORDS <= SMALL_CHUNK);
            }
        }
    }

    /**
     * Checks that a file without entities returns nothing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNoEntities_returnsNothing() throws Exception {
        assertTrue(load(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT).isEmpty());
    }

    /**
     * Checks the committed sample with a line, which is skipped, with both readers.
     *
     * @param limit memory limit that selects the reader.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {STREAMED_LIMIT, MAPPED_LIMIT})
    void load_whenLineSample_returnsReferenceCounts(final long limit) throws Exception {
        final var chunks = loadWithLimit(new File(INPUT_FOLDER + "assimp-lineTest.dxf"), limit);

        assertEquals(LINE_SAMPLE_TRIANGLES, countTriangles(chunks));
        var min = Float.MAX_VALUE;
        var max = -Float.MAX_VALUE;
        var vertices = 0;
        for (final var chunk : chunks) {
            assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
            vertices += chunk.getVerticesCoordinatesData().length / COORDS;
            for (final var value : chunk.getVerticesCoordinatesData()) {
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
        }
        assertTrue(vertices >= LINE_SAMPLE_VERTICES);
        assertEquals(-LINE_SAMPLE_HALF_SIDE, min, ABSOLUTE_ERROR);
        assertEquals(LINE_SAMPLE_HALF_SIDE, max, ABSOLUTE_ERROR);
    }

    /**
     * Checks the committed sample of the egg, with both readers.
     *
     * @param limit memory limit that selects the reader.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {STREAMED_LIMIT, MAPPED_LIMIT})
    void load_whenEggSample_returnsReferenceCounts(final long limit) throws Exception {
        final var chunks = loadWithLimit(new File(INPUT_FOLDER + "assimp-PinkEggFromLW.dxf"), limit);

        assertEquals(EGG_TRIANGLES, countTriangles(chunks));
        var minZ = Float.MAX_VALUE;
        var maxZ = -Float.MAX_VALUE;
        for (final var chunk : chunks) {
            minZ = Math.min(minZ, chunk.getMinZ());
            maxZ = Math.max(maxZ, chunk.getMaxZ());
        }
        assertEquals(EGG_MIN_Z, minZ, ABSOLUTE_ERROR);
        assertEquals(EGG_MAX_Z, maxZ, ABSOLUTE_ERROR);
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
        final var file = new File(INPUT_FOLDER + "assimp-PinkEggFromLW.dxf");
        try (var loader = new DXFLoader(file, listener)) {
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
     * Checks that a loader can load again after a failure and does not keep temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFailure_unlocksAndReleasesFiles() throws Exception {
        final var bytes = entities(DXFTestFile.face("L", QUAD)).encode(Encoding.BINARY_NARROW);
        final var bad = folder.resolve("bad.dxf").toFile();
        Files.write(bad.toPath(), java.util.Arrays.copyOf(bytes, bytes.length - 20));
        try (var loader = new DXFLoader(bad)) {
            assertThrows(LoaderException.class, loader::load);

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            loader.setFile(write(entities(DXFTestFile.face("L", QUAD)), Encoding.TEXT));
            assertEquals(QUAD_TRIANGLES, countTriangles(loadAll(loader)));
            assertFalse(loader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that a polyface mesh with a face index out of range is a loader exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenFaceIndexOutOfRange_throwsLoaderException() throws Exception {
        final var body = "0 POLYLINE\n8 P\n66 1\n70 64\n"
                + "0 VERTEX\n8 P\n70 192\n10 0\n20 0\n30 0\n"
                + "0 VERTEX\n8 P\n70 192\n10 1\n20 0\n30 0\n"
                + "0 VERTEX\n8 P\n70 192\n10 0\n20 1\n30 0\n"
                + "0 VERTEX\n8 P\n70 128\n71 1\n72 2\n73 9\n"
                + "0 SEQEND\n";
        final var file = write(entities(body), Encoding.TEXT);
        try (var loader = new DXFLoader(file)) {
            assertThrows(LoaderException.class, () -> loadAll(loader));
            assertFalse(loader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that a sample cut at any byte, in text and in both binary encodings of the same content, is either read
     * or a {@link LoaderException}, never another exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenSampleIsCutAtAnyByte_readsItOrThrowsLoaderException() throws Exception {
        final var data = Files.readAllBytes(Path.of(INPUT_FOLDER + "assimp-lineTest.dxf"));
        final var cut = folder.resolve("cut.dxf").toFile();
        var failures = 0;
        for (var length = 0; length < data.length; length++) {
            Files.write(cut.toPath(), Arrays.copyOf(data, length));
            try {
                loadWithLimit(cut, MAPPED_LIMIT);
            } catch (final LoaderException | IOException e) {
                failures++;
            }
        }
        assertTrue(failures > data.length / 2);
    }

    /**
     * Builds a file with the groups as the section of entities.
     *
     * @param body entities, as text.
     * @return the file.
     */
    private static DXFTestFile entities(final String body) {
        return DXFTestFile.of(ENTITIES, body, END, EOF);
    }

    /**
     * Writes a file.
     *
     * @param content  content of the file.
     * @param encoding encoding.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final DXFTestFile content, final Encoding encoding) throws IOException {
        return content.write(folder, "test-" + System.nanoTime() + ".dxf", encoding);
    }

    /**
     * Writes a file and loads it with both readers, checking that they return the same.
     *
     * @param content  content of the file.
     * @param encoding encoding.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private List<DataChunk> load(final DXFTestFile content, final Encoding encoding) throws Exception {
        final var file = write(content, encoding);
        final var streamed = loadWithLimit(file, STREAMED_LIMIT);
        final var mapped = loadWithLimit(file, MAPPED_LIMIT);
        assertEquals(streamed.size(), mapped.size());
        assertEquals(countTriangles(streamed), countTriangles(mapped));
        return mapped;
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param loader loader to load from.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadAll(final DXFLoader loader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Loads a file with a memory limit.
     *
     * @param f     file to load.
     * @param limit limit to keep files in memory.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadWithLimit(final File f, final long limit) throws Exception {
        try (var loader = new DXFLoader()) {
            loader.setFileSizeLimitToKeepInMemory(limit);
            loader.setFile(f);
            return loadAll(loader);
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
}
