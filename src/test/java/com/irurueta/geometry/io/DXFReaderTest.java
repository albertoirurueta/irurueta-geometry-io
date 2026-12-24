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

import com.irurueta.geometry.io.internal.dxf.DXFTestFile;
import com.irurueta.geometry.io.internal.dxf.DXFTestFile.Encoding;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;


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
 * Tests for {@link DXFReader}.
 */
class DXFReaderTest {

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
    void constructor_whenNoArguments_createsNotReadyReader() {
        final var reader = new DXFReader();

        assertFalse(reader.isReady());
        assertNull(reader.getListener());
        assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.DXF, reader.getGeometryFormat());
    }

    /**
     * Checks the constructors that take a maximum number of vertices.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() throws IOException {
        final var file = write(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT);
        final var listener = mock(GeometryReaderListener.class);

        assertEquals(SMALL_CHUNK, new DXFReader(SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new DXFReader(file, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new DXFReader(listener, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new DXFReader(file, listener, SMALL_CHUNK).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors that take a file or a listener.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenFileAndListener_setsThem() throws IOException {
        final var file = write(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT);
        final var listener = mock(GeometryReaderListener.class);

        assertTrue(new DXFReader(file).isReady());
        assertEquals(listener, new DXFReader(listener).getListener());
        final var both = new DXFReader(file, listener);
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
        final var listener = mock(GeometryReaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new DXFReader(0));
        assertThrows(IllegalArgumentException.class, () -> new DXFReader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new DXFReader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new DXFReader(file, listener, 0));
    }

    /**
     * Checks that a file is valid, in each encoding, and can be loaded after validating it.
     *
     * @param encoding encoding.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void isValidFile_whenDxf_returnsTrueAndAllowsReading(final Encoding encoding) throws Exception {
        final var file = write(entities(DXFTestFile.face("L", QUAD)), encoding);
        try (var reader = new DXFReader(file)) {
            assertTrue(reader.isValidFile());
            assertTrue(reader.isValidFile());
            assertEquals(QUAD_TRIANGLES, countTriangles(readAll(reader)));
        }
    }

    /**
     * Checks that the committed samples are valid.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenSamples_returnsTrue() throws Exception {
        try (var reader = new DXFReader(TestFiles.get("dxf/assimp-lineTest.dxf"))) {
            assertTrue(reader.isValidFile());
        }
        try (var reader = new DXFReader(TestFiles.get("dxf/assimp-PinkEggFromLW.dxf"))) {
            assertTrue(reader.isValidFile());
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
        try (var reader = new DXFReader(file)) {
            assertFalse(reader.isValidFile());
        }
        Files.write(file.toPath(), new byte[0]);
        try (var reader = new DXFReader(file)) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that validation needs a file.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var reader = new DXFReader();

        assertThrows(IOException.class, reader::isValidFile);
    }

    /**
     * Checks that loading needs a file.
     */
    @Test
    void read_whenNoFile_throwsNotReady() {
        final var reader = new DXFReader();

        assertThrows(NotReadyException.class, reader::read);
    }

    /**
     * Checks a triangle in each encoding: the chunk has the name of the layer and no material.
     *
     * @param encoding encoding.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(Encoding.class)
    void read_whenTriangle_returnsOneChunkNamedAsLayer(final Encoding encoding) throws Exception {
        final var chunks = read(entities(DXFTestFile.face("Walls", TRIANGLE)), encoding);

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
    void read_whenQuad_returnsTwoTriangles(final Encoding encoding) throws Exception {
        final var chunks = read(entities(DXFTestFile.face("L", QUAD)), encoding);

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
    void read_whenLayersAndColors_namesChunksAndSetsMaterials(final Encoding encoding) throws Exception {
        final var red = DXFTestFile.face("Red", TRIANGLE).replace("8 Red\n", "8 Red\n62 1\n");
        final var rich = DXFTestFile.face("Rich", TRIANGLE).replace("8 Rich\n", "8 Rich\n420 16711680\n");
        final var chunks = read(entities(red + rich + DXFTestFile.face("Plain", TRIANGLE)), encoding);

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
    void read_whenChunkIsTooBig_splitsIt() throws Exception {
        final var content = entities(DXFTestFile.face("L", QUAD) + DXFTestFile.face("L", TRIANGLE));
        final var file = write(content, Encoding.TEXT);
        try (var reader = new DXFReader(file, SMALL_CHUNK)) {
            final var chunks = readAll(reader);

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
    void read_whenNoEntities_returnsNothing() throws Exception {
        assertTrue(read(DXFTestFile.of(ENTITIES, END, EOF), Encoding.TEXT).isEmpty());
    }

    /**
     * Checks the committed sample with a line, which is skipped, with both file accesses.
     *
     * @param limit memory limit that selects the file access.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {STREAMED_LIMIT, MAPPED_LIMIT})
    void read_whenLineSample_returnsReferenceCounts(final long limit) throws Exception {
        final var chunks = readWithLimit(TestFiles.get("dxf/assimp-lineTest.dxf"), limit);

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
     * Checks the committed sample of the egg, with both file accesses.
     *
     * @param limit memory limit that selects the file access.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(longs = {STREAMED_LIMIT, MAPPED_LIMIT})
    void read_whenEggSample_returnsReferenceCounts(final long limit) throws Exception {
        final var chunks = readWithLimit(TestFiles.get("dxf/assimp-PinkEggFromLW.dxf"), limit);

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
    void read_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var progress = new ArrayList<Float>();
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1, Float.class));
            return null;
        }).when(listener).onReadProgressChange(any(), anyFloat());
        final var file = TestFiles.get("dxf/assimp-PinkEggFromLW.dxf");
        try (var reader = new DXFReader(file, listener)) {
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
     * Checks that a loader can load again after a failure and does not keep temporary files.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenFailure_unlocksAndReleasesFiles() throws Exception {
        final var bytes = entities(DXFTestFile.face("L", QUAD)).encode(Encoding.BINARY_NARROW);
        final var bad = folder.resolve("bad.dxf").toFile();
        Files.write(bad.toPath(), Arrays.copyOf(bytes, bytes.length - 20));
        try (var reader = new DXFReader(bad)) {
            assertThrows(GeometryDataException.class, reader::read);

            assertFalse(reader.isLocked());
            assertFalse(reader.hasTemporaryFiles());
            reader.setFile(write(entities(DXFTestFile.face("L", QUAD)), Encoding.TEXT));
            assertEquals(QUAD_TRIANGLES, countTriangles(readAll(reader)));
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that a polyface mesh with a face index out of range is a loader exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenFaceIndexOutOfRange_throwsGeometryDataException() throws Exception {
        final var body = "0 POLYLINE\n8 P\n66 1\n70 64\n"
                + "0 VERTEX\n8 P\n70 192\n10 0\n20 0\n30 0\n"
                + "0 VERTEX\n8 P\n70 192\n10 1\n20 0\n30 0\n"
                + "0 VERTEX\n8 P\n70 192\n10 0\n20 1\n30 0\n"
                + "0 VERTEX\n8 P\n70 128\n71 1\n72 2\n73 9\n"
                + "0 SEQEND\n";
        final var file = write(entities(body), Encoding.TEXT);
        try (var reader = new DXFReader(file)) {
            assertThrows(GeometryDataException.class, () -> readAll(reader));
            assertFalse(reader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that a sample cut at any byte, in text and in both binary encodings of the same content, is either read
     * or a {@link GeometryDataException}, never another exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenSampleIsCutAtAnyByte_readsItOrThrowsGeometryDataException() throws Exception {
        final var data = Files.readAllBytes(TestFiles.get("dxf/assimp-lineTest.dxf").toPath());
        final var cut = folder.resolve("cut.dxf").toFile();
        var failures = 0;
        for (var length = 0; length < data.length; length++) {
            Files.write(cut.toPath(), Arrays.copyOf(data, length));
            try {
                readWithLimit(cut, MAPPED_LIMIT);
            } catch (final GeometryDataException | IOException e) {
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
     * Writes a file and loads it with both file accesses, checking that they return the same.
     *
     * @param content  content of the file.
     * @param encoding encoding.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private List<DataChunk> read(final DXFTestFile content, final Encoding encoding) throws Exception {
        final var file = write(content, encoding);
        final var streamed = readWithLimit(file, STREAMED_LIMIT);
        final var mapped = readWithLimit(file, MAPPED_LIMIT);
        assertEquals(streamed.size(), mapped.size());
        assertEquals(countTriangles(streamed), countTriangles(mapped));
        return mapped;
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param reader loader to load from.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final DXFReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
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
    private static List<DataChunk> readWithLimit(final File f, final long limit) throws Exception {
        try (var reader = new DXFReader()) {
            reader.setFileSizeLimitToKeepInMemory(limit);
            reader.setFile(f);
            return readAll(reader);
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
