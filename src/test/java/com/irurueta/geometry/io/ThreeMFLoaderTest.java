/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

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
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link ThreeMFLoader}.
 */
class ThreeMFLoaderTest {

    /**
     * Folder containing the input files used by tests.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Name of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_OBJ = "M1112.obj";

    /**
     * Name of the material library of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_MTL = "M1112.mtl";

    /**
     * Name of the JPEG image used by the OBJ file with materials and textures.
     */
    private static final String JPEG_IMAGE = "hierronegro.jpg";

    /**
     * Part of the image that the writer stores for the OBJ file with materials and textures.
     */
    private static final String JPEG_PART = "3D/Textures/image_0.jpeg";

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Tolerance to compare floats.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Number of triangles of the long mesh.
     */
    private static final int LONG_TRIANGLES = 50;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Displacement of the item of the hand-made model along X.
     */
    private static final float SHIFT = 10.0f;

    /**
     * Prefix of the names of the temporary files of the staged data.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-";

    /**
     * Header of a model of the core specification.
     */
    private static final String MODEL_START = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<model unit=\"inch\" "
            + "xmlns=\"" + ThreeMFFormat.NS_CORE + "\"><resources>";

    /**
     * Object with a triangle, whose identifier is 1.
     */
    private static final String TRIANGLE_OBJECT = "<object id=\"1\" type=\"model\" name=\"tri\"><mesh><vertices>"
            + "<vertex x=\"0\" y=\"0\" z=\"0\"/><vertex x=\"1\" y=\"0\" z=\"0\"/><vertex x=\"0\" y=\"1\" z=\"0\"/>"
            + "</vertices><triangles><triangle v1=\"0\" v2=\"1\" v3=\"2\"/></triangles></mesh></object>";

    /**
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the default state of the loader.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenCreated_hasDefaultState() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var file = handMade("a.3mf",
                TRIANGLE_OBJECT + "</resources><build><item objectid=\"1\"/></build></model>");

        try (var empty = new ThreeMFLoader();
             var withFile = new ThreeMFLoader(file);
             var withListener = new ThreeMFLoader(listener);
             var both = new ThreeMFLoader(file, listener)) {
            assertFalse(empty.isReady());
            assertFalse(withListener.isReady());
            assertTrue(withFile.isReady());
            assertTrue(both.isReady());
            assertSame(listener, both.getListener());
            assertNull(empty.getUnit());
            assertNull(withFile.getUnit());
            assertEquals(GeometryFormat.THREE_MF, empty.getGeometryFormat());
            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, empty.getMaxVerticesInChunk());
            assertFalse(withFile.hasTemporaryFiles());
            assertNull(withFile.getTextureFileName());
            assertTrue(withFile.getRepairedFeatures().isEmpty());
        }
    }

    /**
     * Checks that a 3MF package is valid and that other files are not, without locking the loader.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenThreeMFOrNot_returnsExpectedResult() throws Exception {
        final var plain = tempDir.resolve("plain.zip");
        try (var zip = new ZipOutputStream(Files.newOutputStream(plain))) {
            zip.putNextEntry(new ZipEntry("a.txt"));
            zip.write(1);
            zip.closeEntry();
        }
        final var text = Files.writeString(tempDir.resolve("a.3mf"), "not a package");

        try (var valid = new ThreeMFLoader(trianglePackage());
             var zip = new ThreeMFLoader(plain.toFile());
             var other = new ThreeMFLoader(text.toFile())) {
            assertTrue(valid.isValidFile());
            assertFalse(zip.isValidFile());
            assertFalse(other.isValidFile());
            assertFalse(valid.isLocked());
        }
    }

    /**
     * Checks that a file cannot be validated without a file or while locked.
     *
     * @throws Exception never happens.
     */
    @Test
    void isValidFile_whenNoFileOrLocked_throws() throws Exception {
        try (var empty = new ThreeMFLoader();
             var loader = new ThreeMFLoader(trianglePackage())) {
            assertThrows(IOException.class, empty::isValidFile);

            loader.load();

            assertThrows(LockedException.class, loader::isValidFile);
        }
    }

    /**
     * Checks that loading needs a file and cannot be started twice.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenNotReadyOrLocked_throws() throws Exception {
        try (var empty = new ThreeMFLoader();
             var loader = new ThreeMFLoader(trianglePackage())) {
            assertThrows(NotReadyException.class, empty::load);
            assertFalse(empty.isLocked());

            loader.load();

            assertTrue(loader.isLocked());
            assertThrows(LockedException.class, loader::load);
            assertThrows(LockedException.class, () -> loader.setMaxVerticesInChunk(TRIANGLE_VERTICES));
        }
    }

    /**
     * Checks that a file that is not valid throws, unlocks the loader and leaves no temporary files.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenInvalidFile_throwsLoaderExceptionAndUnlocks() throws Exception {
        final var broken = handMade("broken.3mf", "<object id=\"1\"><mesh><vertices/></mesh></object>"
                + "</resources><build><item objectid=\"9\"/></build></model>");
        final var text = Files.writeString(tempDir.resolve("text.3mf"), "not a package").toFile();
        final var before = temporaryFiles();

        try (var loader = new ThreeMFLoader(broken); var other = new ThreeMFLoader(text)) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            assertNull(loader.getUnit());
            assertThrows(LoaderException.class, other::load);
            assertFalse(other.isLocked());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a file without geometry ends at once and reports the unit.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenNoObjects_endsAtOnce() throws Exception {
        final var file = handMade("empty.3mf", "</resources><build/></model>");
        final var listener = mock(GeometryLoaderListener.class);

        try (var loader = new ThreeMFLoader(file, listener)) {
            final var iterator = loader.load();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
            assertEquals(ThreeMFUnit.INCH, loader.getUnit());
            verify(listener).onLoadStart(loader);
            verify(listener).onLoadEnd(loader);
        }
    }

    /**
     * Checks that the transform of the item is applied, that the name is read and that the unit is reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenItemHasTransform_appliesIt() throws Exception {
        final var file = handMade("shifted.3mf", TRIANGLE_OBJECT
                + "</resources><build><item objectid=\"1\" transform=\"1 0 0 0 1 0 0 0 1 10 0 0\"/></build></model>");

        try (var loader = new ThreeMFLoader(file)) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            final var chunk = chunks.getFirst();
            assertFalse(chunk.isTransformAvailable());
            assertEquals("tri", chunk.getName());
            assertEquals(PrimitiveType.TRIANGLES, chunk.getPrimitiveType());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT + 1, 0, 0, SHIFT, 1, 0},
                    chunk.getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 1, 2}, chunk.getIndicesData());
            assertEquals(SHIFT, chunk.getMinX(), DELTA);
            assertEquals(SHIFT + 1, chunk.getMaxX(), DELTA);
            assertEquals(ThreeMFUnit.INCH, loader.getUnit());
        }
    }

    /**
     * Checks that transforms of components and items are combined, that a reflection flips the winding and that the
     * name of the parent is inherited.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenAssemblyWithReflection_flipsWindingAndInheritsName() throws Exception {
        final var unnamed = TRIANGLE_OBJECT.replace(" name=\"tri\"", "");
        final var file = handMade("assembly.3mf", unnamed
                + "<object id=\"2\" name=\"asm\"><components><component objectid=\"1\" "
                + "transform=\"1 0 0 0 1 0 0 0 1 0 5 0\"/></components></object></resources>"
                + "<build><item objectid=\"2\" transform=\"-1 0 0 0 1 0 0 0 1 10 0 0\"/></build></model>");

        try (var loader = new ThreeMFLoader(file)) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            final var chunk = chunks.getFirst();
            assertEquals("asm", chunk.getName());
            assertArrayEquals(new float[]{SHIFT, 5, 0, SHIFT - 1, 5, 0, SHIFT, 6, 0},
                    chunk.getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(new int[]{0, 2, 1}, chunk.getIndicesData());
        }
    }

    /**
     * Checks that a mesh is returned in several chunks when it exceeds the limit of vertices, and that no temporary
     * file is left.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenOverLimit_returnsPiecesAndDeletesTemporaryFiles() throws Exception {
        final var source = tempDir.resolve("long.3mf").toFile();
        final var chunk = new DataChunk();
        final var coordinates = new float[LONG_TRIANGLES * TRIANGLE_VERTICES * 3];
        final var indices = new int[LONG_TRIANGLES * TRIANGLE_VERTICES];
        for (var i = 0; i < LONG_TRIANGLES; i++) {
            for (var j = 0; j < TRIANGLE_VERTICES; j++) {
                final var vertex = i * TRIANGLE_VERTICES + j;
                coordinates[vertex * 3] = i + (j == 1 ? 1 : 0);
                coordinates[vertex * 3 + 1] = j == 2 ? 1 : 0;
                coordinates[vertex * 3 + 2] = i;
                indices[vertex] = vertex;
            }
        }
        chunk.setVerticesCoordinatesData(coordinates);
        chunk.setIndicesData(indices);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        write(sourceOf(chunk), source);
        final var before = temporaryFiles();

        try (var loader = new ThreeMFLoader(source)) {
            loader.setMaxVerticesInChunk(TRIANGLE_VERTICES * TRIANGLE_VERTICES);
            final var chunks = loadAll(loader);

            var triangles = 0;
            for (final var piece : chunks) {
                assertTrue(piece.getVerticesCoordinatesData().length / 3 <= TRIANGLE_VERTICES * TRIANGLE_VERTICES);
                triangles += piece.getIndicesData().length / TRIANGLE_VERTICES;
            }
            assertTrue(chunks.size() > 1);
            assertEquals(LONG_TRIANGLES, triangles);
            assertFalse(loader.hasTemporaryFiles());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that what {@link ThreeMFWriter} writes is read back equal, with the names, colors and unit.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenByThreeMFWriter_returnsSameData() throws Exception {
        final var first = triangle(0.0f);
        first.setName("first");
        final var second = triangle(2.0f);
        second.setName("second");
        final var colored = triangle(4.0f);
        colored.setColorComponents(RGBA_COMPONENTS);
        colored.setColorData(new short[]{255, 0, 0, 255, 0, 255, 0, 255, 0, 0, 255, 128});
        final var file = tempDir.resolve("written.3mf").toFile();
        final var source = mock(GeometryLoader.class);
        final var iterator = mock(GeometryLoaderIterator.class);
        doReturn(true, true, true, false).when(iterator).hasNext();
        doReturn(first, second, colored).when(iterator).next();
        doReturn(iterator).when(source).load();
        final var writer = new ThreeMFWriter(source, file);
        writer.setUnit(ThreeMFUnit.CENTIMETER);
        writer.write();

        try (var loader = new ThreeMFLoader(file)) {
            final var chunks = loadAll(loader);

            assertEquals(ThreeMFUnit.CENTIMETER, loader.getUnit());
            assertEquals(TRIANGLE_VERTICES, chunks.size());
            final var read = chunks.stream().sorted((a, b) ->
                    Float.compare(a.getMinX(), b.getMinX())).toList();
            assertEquals("first", read.get(0).getName());
            assertEquals("second", read.get(1).getName());
            assertArrayEquals(first.getVerticesCoordinatesData(), read.get(0).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(second.getVerticesCoordinatesData(), read.get(1).getVerticesCoordinatesData(), DELTA);
            assertArrayEquals(first.getIndicesData(), read.get(0).getIndicesData());
            assertTrue(read.get(2).isColorDataAvailable());
            assertEquals(RGBA_COMPONENTS, read.get(2).getColorComponents());
            assertArrayEquals(colored.getColorData(), read.get(2).getColorData());
            for (final var chunk : read) {
                assertFalse(chunk.isTransformAvailable());
            }
        }
    }

    /**
     * Checks that a chunk with a transform written by {@link ThreeMFWriter} is read with the transform applied.
     *
     * @throws Exception never happens.
     */
    @Test
    void next_whenWrittenWithTransform_returnsTransformedData() throws Exception {
        final var chunk = triangle(0.0f);
        final var matrix = new Matrix(4, 4);
        matrix.fromArray(new double[]{1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, SHIFT, 0, 0, 1}, true);
        chunk.setTransform(new ProjectiveTransformation3D(matrix));
        final var file = tempDir.resolve("transformed.3mf").toFile();
        write(sourceOf(chunk), file);

        try (var loader = new ThreeMFLoader(file)) {
            final var chunks = loadAll(loader);

            assertEquals(1, chunks.size());
            assertFalse(chunks.getFirst().isTransformAvailable());
            assertArrayEquals(new float[]{SHIFT, 0, 0, SHIFT + 1, 0, 0, SHIFT, 1, 0},
                    chunks.getFirst().getVerticesCoordinatesData(), DELTA);
        }
    }

    /**
     * Checks that every image used is delivered once with the name of its part, and that the textures of the chunks
     * have that name.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenTexturesWithListener_deliversEachImageOnce() throws Exception {
        final var file = texturedPackage();
        final var delivered = tempDir.resolve("delivered.jpg").toFile();
        final var listener = mock(ThreeMFLoaderListener.class);
        doReturn(delivered).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (var loader = new ThreeMFLoader(file, listener)) {
            final var chunks = loadAll(loader);

            assertFalse(chunks.isEmpty());
            verify(listener, times(1)).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
            verify(listener, times(1)).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());
            verify(listener).onTextureReceived(eq(loader), eq(0), anyInt(), anyInt());
        }
    }

    /**
     * Checks that the image is delivered with its part name, size and bytes.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenTexturesWithListener_deliversBytesAndName() throws Exception {
        final var file = texturedPackage();
        final var delivered = tempDir.resolve("delivered.jpg").toFile();
        final var names = new ArrayList<String>();
        final var listener = mock(ThreeMFLoaderListener.class);
        doAnswer(invocation -> {
            names.add(invocation.<ThreeMFLoader>getArgument(0).getTextureFileName());
            return delivered;
        }).when(listener).onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(true).when(listener).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (var loader = new ThreeMFLoader(file, listener)) {
            final var chunks = loadAll(loader);

            assertEquals(List.of(JPEG_PART), names);
            assertNull(loader.getTextureFileName());
            assertArrayEquals(Files.readAllBytes(Path.of(INPUT_FOLDER, JPEG_IMAGE)),
                    Files.readAllBytes(delivered.toPath()));
            final var material = chunks.stream().map(DataChunk::getMaterial).filter(m -> m != null
                    && m.isDiffuseTextureMapAvailable()).findFirst().orElseThrow();
            assertEquals(JPEG_PART, material.getDiffuseTextureMap().getFileName());
        }
    }

    /**
     * Checks that images are not delivered when there is no suitable listener, when the listener skips them, and that
     * a listener that rejects an image makes loading fail.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenNoImageListenerSkipsOrRejects_behavesAsExpected() throws Exception {
        final var file = texturedPackage();
        final var plain = mock(GeometryLoaderListener.class);
        final var skipping = mock(ThreeMFLoaderListener.class);
        final var rejecting = mock(ThreeMFLoaderListener.class);
        doReturn(tempDir.resolve("rejected.jpg").toFile()).when(rejecting)
                .onTextureReceived(any(), anyInt(), anyInt(), anyInt());
        doReturn(false).when(rejecting).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

        try (var withoutImages = new ThreeMFLoader(file, plain);
             var skip = new ThreeMFLoader(file, skipping);
             var reject = new ThreeMFLoader(file, rejecting)) {
            assertFalse(loadAll(withoutImages).isEmpty());
            assertFalse(loadAll(skip).isEmpty());
            verify(skipping).onTextureReceived(eq(skip), eq(0), anyInt(), anyInt());
            verify(skipping, never()).onTextureDataAvailable(any(), any(), anyInt(), anyInt(), anyInt());

            assertThrows(LoaderException.class, reject::load);
            assertFalse(reject.isLocked());
            assertFalse(reject.hasTemporaryFiles());
            assertNull(reject.getTextureFileName());
        }
    }

    /**
     * Checks that progress never goes back and ends at 1.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenIterated_notifiesProgress() throws Exception {
        final var progress = new ArrayList<Float>();
        final var listener = mock(GeometryLoaderListener.class);
        doAnswer(invocation -> {
            progress.add(invocation.getArgument(1));
            return null;
        }).when(listener).onLoadProgressChange(any(), any(Float.class));
        try (var loader = new ThreeMFLoader(trianglesPackage(), listener)) {
            loader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
            loadAll(loader);
        }

        assertFalse(progress.isEmpty());
        for (var i = 1; i < progress.size(); i++) {
            assertTrue(progress.get(i) >= progress.get(i - 1));
        }
        assertEquals(1.0f, progress.getLast(), 0.0f);
        assertTrue(progress.size() > TRIANGLE_VERTICES);
        verify(listener).onLoadStart(any());
        verify(listener).onLoadEnd(any());
    }

    /**
     * Checks that abandoning or closing a loading in progress releases the temporary files, and that the loader
     * can load again.
     *
     * @throws Exception never happens.
     */
    @Test
    void abandonLoading_whenLoadingInProgress_releasesTemporaryFilesAndLoadsAgain() throws Exception {
        final var file = trianglesPackage();
        final var before = temporaryFiles();
        final var loader = new ThreeMFLoader(file);
        loader.setMaxVerticesInChunk(TRIANGLE_VERTICES);
        final var iterator = loader.load();
        iterator.next();
        assertTrue(loader.hasTemporaryFiles());
        assertTrue(temporaryFiles().size() > before.size());

        loader.abandonLoading();

        assertFalse(loader.hasTemporaryFiles());
        assertFalse(loader.isLocked());
        assertEquals(before, temporaryFiles());
        final var again = loader.load();
        assertTrue(again.hasNext());
        again.next();
        assertTrue(loader.hasTemporaryFiles());

        loader.close();

        assertFalse(loader.hasTemporaryFiles());
        assertEquals(before, temporaryFiles());
        assertFalse(loader.hasFile());
    }

    /**
     * Checks that the loader can be used again after a loading ends, and that nothing is left behind.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenLoadedTwice_returnsSameChunksAndLeavesNoTemporaryFiles() throws Exception {
        final var before = temporaryFiles();

        try (var loader = new ThreeMFLoader(trianglesPackage())) {
            final var first = loadAll(loader);
            assertFalse(loader.hasTemporaryFiles());
            final var second = loadAll(loader);

            assertEquals(first.size(), second.size());
            for (var i = 0; i < first.size(); i++) {
                assertArrayEquals(first.get(i).getVerticesCoordinatesData(), second.get(i).getVerticesCoordinatesData(),
                        DELTA);
            }
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that a limit of vertices that cannot hold a triangle fails and releases everything.
     *
     * @throws Exception never happens.
     */
    @Test
    void load_whenLimitCannotHoldTriangle_throwsAndReleasesFiles() throws Exception {
        final var before = temporaryFiles();

        try (var loader = new ThreeMFLoader(trianglePackage())) {
            loader.setMaxVerticesInChunk(1);

            assertThrows(LoaderException.class, loader::load);

            assertFalse(loader.isLocked());
            assertFalse(loader.hasTemporaryFiles());
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Checks that the features whose data had to be ignored are reported.
     *
     * @throws Exception never happens.
     */
    @Test
    void getRepairedFeatures_whenLoaded_isNotNullAndACopy() throws Exception {
        try (var loader = new ThreeMFLoader(trianglePackage())) {
            loadAll(loader);

            final var features = loader.getRepairedFeatures();

            assertNotNull(features);
            assertEquals(EnumSet.noneOf(GeometryFeature.class), features);
        }
    }

    /**
     * Gets the temporary files of the staged data that exist.
     *
     * @return names of the files.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<String> temporaryFiles() throws IOException {
        try (Stream<Path> files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(TEMPORARY_PREFIX)).sorted().toList();
        }
    }

    /**
     * Loads all the chunks.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> loadAll(final GeometryLoader loader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }

    /**
     * Writes a source to a 3MF file.
     *
     * @param source source.
     * @param target file to be written.
     * @throws Exception if writing fails.
     */
    private static void write(final GeometryLoader source, final File target) throws Exception {
        new ThreeMFWriter(source, target).write();
    }

    /**
     * Creates a loader that returns a chunk, to be written.
     *
     * @param chunks chunks to be returned.
     * @return loader.
     * @throws Exception never happens.
     */
    private static GeometryLoader sourceOf(final DataChunk... chunks) throws Exception {
        final var source = mock(GeometryLoader.class);
        final var iterator = mock(GeometryLoaderIterator.class);
        final var remaining = Arrays.asList(chunks).iterator();
        doAnswer(invocation -> remaining.hasNext()).when(iterator).hasNext();
        doAnswer(invocation -> remaining.next()).when(iterator).next();
        doReturn(iterator).when(source).load();
        return source;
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
        return chunk;
    }

    /**
     * Creates a 3MF package with a triangle.
     *
     * @return file.
     * @throws Exception if writing fails.
     */
    private File trianglePackage() throws Exception {
        final var file = tempDir.resolve("triangle.3mf").toFile();
        write(sourceOf(triangle(0.0f)), file);
        return file;
    }

    /**
     * Creates a 3MF package with several triangles, which is returned in several chunks with a small limit.
     *
     * @return file.
     * @throws Exception if writing fails.
     */
    private File trianglesPackage() throws Exception {
        final var file = tempDir.resolve("triangles.3mf").toFile();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0, 1, 1, 0, 2, 0, 0, 2, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2, 1, 3, 2, 1, 4, 3, 4, 5, 3});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        write(sourceOf(chunk), file);
        return file;
    }

    /**
     * Creates a 3MF package from the OBJ file with materials and textures.
     *
     * @return file.
     * @throws Exception if writing fails.
     */
    private File texturedPackage() throws Exception {
        final var folder = Files.createDirectories(tempDir.resolve("textured"));
        Files.copy(Path.of(INPUT_FOLDER, TEXTURED_MTL), folder.resolve(TEXTURED_MTL),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(Path.of(INPUT_FOLDER, JPEG_IMAGE), folder.resolve(JPEG_IMAGE), StandardCopyOption.REPLACE_EXISTING);
        final var obj = Files.copy(Path.of(INPUT_FOLDER, TEXTURED_OBJ), folder.resolve(TEXTURED_OBJ),
                StandardCopyOption.REPLACE_EXISTING).toFile();
        final var target = tempDir.resolve("textured.3mf").toFile();
        try (var loader = new OBJLoader(obj)) {
            new ThreeMFWriter(loader, target).write();
        }
        return target;
    }

    /**
     * Creates a package with a model written by hand.
     *
     * @param name name of the file.
     * @param body resources and build, after the start of the model.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File handMade(final String name, final String body) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        try (var zip = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            zip.putNextEntry(new ZipEntry(ThreeMFFormat.ENTRY_CONTENT_TYPES));
            zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Types xmlns=\"" + ThreeMFFormat.NS_CONTENT_TYPES
                    + "\"><Default Extension=\"rels\" ContentType=\"" + ThreeMFFormat.CONTENT_TYPE_RELATIONSHIPS
                    + "\"/><Default Extension=\"model\" ContentType=\"" + ThreeMFFormat.CONTENT_TYPE_MODEL
                    + "\"/></Types>").getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(ThreeMFFormat.ENTRY_ROOT_RELS));
            zip.write(("<?xml version=\"1.0\" encoding=\"UTF-8\"?><Relationships xmlns=\""
                    + ThreeMFFormat.NS_RELATIONSHIPS + "\"><Relationship Target=\"/" + ThreeMFFormat.ENTRY_MODEL
                    + "\" Id=\"rel0\" Type=\"" + ThreeMFFormat.REL_TYPE_MODEL + "\"/></Relationships>")
                    .getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry(ThreeMFFormat.ENTRY_MODEL));
            zip.write((MODEL_START + body).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        return file;
    }
}
