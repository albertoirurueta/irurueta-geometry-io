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
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * Tests for {@link X3DLoader}.
 */
class X3DLoaderTest {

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
     * Number of indices of a segment.
     */
    private static final int SEGMENT_INDICES = 2;

    /**
     * Maximum number of vertices of a chunk used to split chunks.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Number of vertices of the authored cubes (two instances of 8 vertices).
     */
    private static final int CUBE_VERTICES = 16;

    /**
     * Number of triangles of the authored cubes (two instances of 12 triangles).
     */
    private static final int CUBE_TRIANGLES = 24;

    /**
     * Largest coordinate of the authored cubes along the first axis.
     */
    private static final float CUBE_MAX_X = 5.0f;

    /**
     * Number of vertices of the line set of Assimp.
     */
    private static final int LINE_VERTICES = 4;

    /**
     * Number of segments of the line set of Assimp.
     */
    private static final int LINE_SEGMENTS = 4;

    /**
     * Number of images of the file that has the structure that COLMAP exports.
     */
    private static final int IMAGES = 2;

    /**
     * Number of points of the file that has the structure that COLMAP exports.
     */
    private static final int POINTS = 3;

    /**
     * Number of triangles of the face set of each image (a quad).
     */
    private static final int IMAGE_TRIANGLES = 2;

    /**
     * Number of segments of the line set of each image (a polyline of 6 segments and a loop of 4).
     */
    private static final int IMAGE_SEGMENTS = 10;

    /**
     * Header of the classic encoding.
     */
    private static final String VRML = "#VRML V2.0 utf8\n";

    /**
     * A triangle in the classic encoding.
     */
    private static final String TRIANGLE = "Shape { geometry IndexedFaceSet { coord Coordinate "
            + "{ point [ 0 0 0, 1 0 0, 0 1 0 ] } coordIndex [ 0 1 2 -1 ] } }\n";

    /**
     * A triangle in the XML encoding.
     */
    private static final String XML_TRIANGLE = "<?xml version=\"1.0\"?>\n<X3D version='3.3'><Scene><Shape>"
            + "<IndexedFaceSet coordIndex='0 1 2 -1'><Coordinate point='0 0 0 1 0 0 0 1 0'/></IndexedFaceSet>"
            + "</Shape></Scene></X3D>";

    /**
     * Folder for the files written by the tests.
     */
    @TempDir
    Path folder;

    /**
     * Checks that the default constructor creates a loader without file.
     */
    @Test
    void constructor_whenNoArguments_createsNotReadyLoader() {
        final var loader = new X3DLoader();

        assertFalse(loader.isReady());
        assertNull(loader.getListener());
        assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        assertEquals(GeometryFormat.X3D, loader.getGeometryFormat());
    }

    /**
     * Checks the constructors that take a maximum number of vertices.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() throws IOException {
        final var file = write(VRML + TRIANGLE, "a.wrl");
        final var listener = mock(GeometryLoaderListener.class);

        assertEquals(SMALL_CHUNK, new X3DLoader(SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new X3DLoader(file, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new X3DLoader(listener, SMALL_CHUNK).getMaxVerticesInChunk());
        assertEquals(SMALL_CHUNK, new X3DLoader(file, listener, SMALL_CHUNK).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors that take a file or a listener.
     *
     * @throws IOException if something fails.
     */
    @Test
    void constructor_whenFileAndListener_setsThem() throws IOException {
        final var file = write(VRML + TRIANGLE, "a.wrl");
        final var listener = mock(GeometryLoaderListener.class);

        assertTrue(new X3DLoader(file).isReady());
        assertEquals(listener, new X3DLoader(listener).getListener());
        final var both = new X3DLoader(file, listener);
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
        final var file = write(VRML + TRIANGLE, "a.wrl");
        final var listener = mock(GeometryLoaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new X3DLoader(0));
        assertThrows(IllegalArgumentException.class, () -> new X3DLoader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new X3DLoader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new X3DLoader(file, listener, 0));
    }

    /**
     * Checks that the three encodings are valid, also gzipped, and that the reader is left at the start.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenSupportedEncodings_returnsTrueAndAllowsLoading() throws Exception {
        final var files = List.of(
                write(VRML + TRIANGLE, "a.wrl"),
                write("#X3D V3.3 utf8\nPROFILE Interchange\n" + TRIANGLE, "a.x3dv"),
                write("\uFEFF" + VRML + TRIANGLE, "bom.wrl"),
                write(XML_TRIANGLE, "a.x3d"),
                gzip(VRML + TRIANGLE, "a.wrz"),
                gzip(XML_TRIANGLE, "b.x3d"));

        for (final var f : files) {
            try (var loader = new X3DLoader(f)) {
                assertTrue(loader.isValidFile(), f.getName());
                assertTrue(loader.isValidFile(), f.getName());
                assertEquals(1, loadAll(loader).size(), f.getName());
            }
        }
    }

    /**
     * Checks that VRML 1.0 and the binary encoding are recognised, so that loading them explains the problem.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isValidFile_whenUnsupportedEncodings_returnsTrue() throws Exception {
        try (var vrml1 = new X3DLoader(write("#VRML V1.0 ascii\nSeparator { }\n", "v1.wrl"));
             var exi = new X3DLoader(write("$EXI\u0000\u0001", "a.bin"));
             var binary = new X3DLoader(write("\u0001\u0002", "a.x3db"))) {
            assertTrue(vrml1.isValidFile());
            assertTrue(exi.isValidFile());
            assertTrue(binary.isValidFile());
        }
    }

    /**
     * Checks that other files are not valid.
     *
     * @param content content of a file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "OFF\n0 0 0\n", "#VRML V3.0 utf8\n", "<COLLADA/>", "<?xml version='1.0'?>\n<x3d/>",
            "no header"})
    void isValidFile_whenOtherContent_returnsFalse(final String content) throws Exception {
        try (var loader = new X3DLoader(write(content, "x.wrl"))) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that validation needs a file.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new X3DLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that loading needs a file.
     */
    @Test
    void load_whenNoFile_throwsNotReady() {
        final var loader = new X3DLoader();

        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Checks the three encodings of a triangle, gzipped or not.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenEveryEncoding_returnsTheTriangle() throws Exception {
        final var files = List.of(
                write(VRML + TRIANGLE, "a.wrl"),
                write("#X3D V3.3 utf8\n" + TRIANGLE, "a.x3dv"),
                write(XML_TRIANGLE, "a.x3d"),
                gzip(VRML + TRIANGLE, "a.wrz"),
                gzip(XML_TRIANGLE, "b.x3d"));

        for (final var f : files) {
            final var chunks = load(f);

            assertEquals(1, chunks.size(), f.getName());
            assertEquals(PrimitiveType.TRIANGLES, chunks.get(0).getPrimitiveType(), f.getName());
            assertEquals(CORNERS, chunks.get(0).getIndicesData().length, f.getName());
            assertEquals(CORNERS, chunks.get(0).getVerticesCoordinatesData().length / COORDS, f.getName());
        }
    }

    /**
     * Checks the authored cube in the classic and the XML encodings, plain and gzipped.
     *
     * @param name name of the fixture file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"authored-cube.wrl", "authored-cube.x3d"})
    void load_whenAuthoredCube_returnsReferenceCounts(final String name) throws Exception {
        final var plain = load(new File(INPUT_FOLDER + name));
        final var gzipped = load(gzip(Files.readString(Path.of(INPUT_FOLDER + name)), "copy-" + name + ".gz"));

        for (final var chunks : List.of(plain, gzipped)) {
            assertEquals(CUBE_TRIANGLES, countIndices(chunks) / CORNERS);
            assertEquals(CUBE_VERTICES, countVertices(chunks));
            assertEquals(-1.0f, minimum(chunks, 0), ABSOLUTE_ERROR);
            assertEquals(-1.0f, minimum(chunks, 1), ABSOLUTE_ERROR);
            assertEquals(-1.0f, minimum(chunks, 2), ABSOLUTE_ERROR);
            assertEquals(CUBE_MAX_X, maximum(chunks, 0), ABSOLUTE_ERROR);
            assertEquals(1.0f, maximum(chunks, 1), ABSOLUTE_ERROR);
            assertEquals(1.0f, maximum(chunks, 2), ABSOLUTE_ERROR);
            assertTrue(chunks.stream().allMatch(DataChunk::isColorDataAvailable));
        }
    }

    /**
     * Checks the sample of Assimp, which has a DOCTYPE and an {@code IndexedLineSet}.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenAssimpLineSet_returnsSegments() throws Exception {
        final var chunks = load(new File(INPUT_FOLDER + "assimp-IndexedLineSet.x3d"));

        assertEquals(1, chunks.size());
        assertEquals(PrimitiveType.LINES, chunks.get(0).getPrimitiveType());
        assertEquals(LINE_VERTICES, countVertices(chunks));
        assertEquals(LINE_SEGMENTS, countIndices(chunks) / SEGMENT_INDICES);
        assertEquals(0.0f, minimum(chunks, 0), ABSOLUTE_ERROR);
        assertEquals(1.0f, maximum(chunks, 0), ABSOLUTE_ERROR);
        assertEquals(1.0f, maximum(chunks, 1), ABSOLUTE_ERROR);
        assertEquals(0.0f, maximum(chunks, 2), ABSOLUTE_ERROR);
    }

    /**
     * Checks that chunks are split when they have too many vertices.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenChunkIsTooBig_splitsIt() throws Exception {
        try (var loader = new X3DLoader(new File(INPUT_FOLDER + "authored-cube.wrl"), SMALL_CHUNK)) {
            final var chunks = loadAll(loader);

            assertTrue(chunks.size() > 2);
            assertTrue(chunks.stream().allMatch(c -> c.getVerticesCoordinatesData().length / COORDS <= SMALL_CHUNK));
            assertEquals(CUBE_TRIANGLES, countIndices(chunks) / CORNERS);
        }
    }

    /**
     * Checks that a texture declared by file name is reported by the loader.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenTextureByName_reportsTheTextureMaterial() throws Exception {
        final var text = VRML + "Shape { appearance Appearance { texture ImageTexture { url \"textures/a b.png\" } } "
                + "geometry IndexedFaceSet { coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0 ] } "
                + "texCoord TextureCoordinate { point [ 0 0, 1 0, 0 1 ] } coordIndex [ 0 1 2 -1 ] } }\n";
        try (var loader = new X3DLoader(write(text, "t.wrl"))) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            assertTrue(chunks.get(0).isTextureCoordinatesDataAvailable());
            assertEquals(1, loader.getTextureMaterials().size());
            assertEquals("textures/a b.png",
                    loader.getTextureMaterials().get(0).getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks a file with the structure that COLMAP exports: a {@code PointSet} with colours, and an
     * {@code IndexedFaceSet} and an {@code IndexedLineSet} for each image.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenColmapStructure_returnsPointsFacesAndLines() throws Exception {
        final var text = new StringBuilder(VRML);
        text.append("Shape { geometry PointSet { coord Coordinate { point [ 0 0 0, 1 0 0, 0 1 0 ] } "
                + "color Color { color [ 1 0 0, 0 1 0, 0 0 1 ] } } }\n");
        for (var i = 0; i < IMAGES; i++) {
            text.append("Transform { translation ").append(i).append(" 0 5 children [\n"
                    + "  Shape { geometry IndexedFaceSet { coord DEF C").append(i).append(" Coordinate { point [ "
                    + "-1 -1 0, 1 -1 0, 1 1 0, -1 1 0, 0 0 -1 ] } coordIndex [ 0 1 2 3 -1 ] } }\n"
                    + "  Shape { geometry IndexedLineSet { coord USE C").append(i)
                    .append(" coordIndex [ 4 0 1 4 2 3 4 -1 0 1 2 3 0 -1 ] } }\n] }\n");
        }
        final var chunks = load(write(text.toString(), "colmap.wrl"));

        final var points = chunks.stream().filter(c -> c.getPrimitiveType() == PrimitiveType.POINTS).toList();
        final var triangles = chunks.stream().filter(c -> c.getPrimitiveType() == PrimitiveType.TRIANGLES).toList();
        final var lines = chunks.stream().filter(c -> c.getPrimitiveType() == PrimitiveType.LINES).toList();
        assertEquals(POINTS, countVertices(points));
        assertTrue(points.get(0).isColorDataAvailable());
        assertEquals(POINTS * points.get(0).getColorComponents(), points.get(0).getColorData().length);
        assertEquals(IMAGES * IMAGE_TRIANGLES, countIndices(triangles) / CORNERS);
        assertEquals(IMAGES * IMAGE_SEGMENTS, countIndices(lines) / SEGMENT_INDICES);
        // the second image is translated one unit along the first axis
        assertEquals(2.0f, maximum(triangles, 0), ABSOLUTE_ERROR);
        // both images are 5 units away from the origin along the third axis
        assertEquals(CUBE_MAX_X, minimum(triangles, 2), ABSOLUTE_ERROR);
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
        try (var loader = new X3DLoader(new File(INPUT_FOLDER + "authored-cube.x3d"), listener)) {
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
        final var bad = write(VRML + "Shape { geometry IndexedFaceSet { coord Coordinate { point [ 0 0", "bad.wrl");
        try (var loader = new X3DLoader(bad)) {
            assertThrows(LoaderException.class, loader::load);

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            loader.setFile(write(VRML + TRIANGLE, "good.wrl"));
            assertEquals(1, loadAll(loader).size());
            assertFalse(loader.hasTemporaryFiles());
        }
    }

    /**
     * Checks that VRML 1.0 explains that it is not supported, plain and gzipped.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenVrml1_explainsWhy() throws Exception {
        final var text = "#VRML V1.0 ascii\nSeparator { Cube { } }\n";
        final var plain = assertThrows(LoaderException.class, () -> load(write(text, "v1.wrl")));
        final var gzipped = assertThrows(LoaderException.class, () -> load(gzip(text, "v1.wrz")));

        assertTrue(plain.getMessage().contains("VRML 1.0"));
        assertTrue(gzipped.getMessage().contains("VRML 1.0"));
    }

    /**
     * Checks that the binary encoding explains that it is not supported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenBinaryEncoding_explainsWhy() throws Exception {
        final var byExtension = assertThrows(LoaderException.class, () -> load(write("\u0001\u0002", "a.x3db")));
        final var byCookie = assertThrows(LoaderException.class, () -> load(write("$EXI\u0000", "a.bin")));

        assertTrue(byExtension.getMessage().contains(".x3db"));
        assertTrue(byCookie.getMessage().contains(".x3db"));
    }

    /**
     * Checks that files that are not VRML or X3D, and gzip files that are corrupted, are a loader exception.
     *
     * @throws Exception if something fails.
     */
    @Test
    void load_whenNotX3dOrCorrupted_throwsLoaderException() throws Exception {
        final var corrupted = write("\u001f\u008b broken", "c.wrz");
        final var bytes = Files.readAllBytes(gzip(VRML + TRIANGLE, "t.wrz").toPath());
        Files.write(folder.resolve("truncated.wrz"), Arrays.copyOf(bytes, bytes.length / 2));

        assertThrows(LoaderException.class, () -> load(write("hello", "x.wrl")));
        assertThrows(LoaderException.class, () -> load(write(XML_TRIANGLE.replace("</Scene>", ""), "x.x3d")));
        assertThrows(LoaderException.class, () -> load(corrupted));
        assertThrows(LoaderException.class, () -> load(folder.resolve("truncated.wrz").toFile()));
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
     * Writes a gzip file.
     *
     * @param content content of the file, before compression.
     * @param name    name of the file.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File gzip(final String content, final String name) throws IOException {
        final var file = folder.resolve(name).toFile();
        try (var out = new GZIPOutputStream(new FileOutputStream(file))) {
            out.write(content.getBytes(StandardCharsets.UTF_8));
        }
        return file;
    }

    /**
     * Loads every chunk of a file.
     *
     * @param f file to load.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> load(final File f) throws Exception {
        try (var loader = new X3DLoader(f)) {
            return loadAll(loader);
        }
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param loader loader to load from.
     * @return loaded chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> loadAll(final X3DLoader loader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Counts the vertices of some chunks.
     *
     * @param chunks chunks to count.
     * @return number of vertices.
     */
    private static int countVertices(final List<DataChunk> chunks) {
        return chunks.stream().mapToInt(c -> c.getVerticesCoordinatesData().length / COORDS).sum();
    }

    /**
     * Counts the indices of some chunks.
     *
     * @param chunks chunks to count.
     * @return number of indices.
     */
    private static int countIndices(final List<DataChunk> chunks) {
        return chunks.stream().mapToInt(c -> c.getIndicesData().length).sum();
    }

    /**
     * Gets the minimum coordinate of some chunks.
     *
     * @param chunks chunks.
     * @param axis   0 for x, 1 for y and 2 for z.
     * @return minimum.
     */
    private static float minimum(final List<DataChunk> chunks, final int axis) {
        return (float) chunks.stream().mapToDouble(c -> switch (axis) {
            case 0 -> c.getMinX();
            case 1 -> c.getMinY();
            default -> c.getMinZ();
        }).min().orElseThrow();
    }

    /**
     * Gets the maximum coordinate of some chunks.
     *
     * @param chunks chunks.
     * @param axis   0 for x, 1 for y and 2 for z.
     * @return maximum.
     */
    private static float maximum(final List<DataChunk> chunks, final int axis) {
        return (float) chunks.stream().mapToDouble(c -> switch (axis) {
            case 0 -> c.getMaxX();
            case 1 -> c.getMaxY();
            default -> c.getMaxZ();
        }).max().orElseThrow();
    }
}
