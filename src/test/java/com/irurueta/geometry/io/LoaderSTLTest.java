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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link LoaderSTL}.
 */
class LoaderSTLTest {

    /**
     * Error tolerance when comparing floating point values.
     */
    private static final double ERROR = 1e-4;

    /**
     * Size in bytes of the header of a binary STL file.
     */
    private static final int BINARY_HEADER_SIZE = 80;

    /**
     * Size in bytes of a triangle in a binary STL file.
     */
    private static final int BINARY_TRIANGLE_SIZE = 50;

    /**
     * Number of coordinates of a vertex or normal.
     */
    private static final int COMPONENTS = 3;

    /**
     * Path of a binary STL file.
     */
    private static final String BINARY_STL_PATH = "./src/test/java/com/irurueta/geometry/io/pitcher-bin.stl";

    /**
     * Path of an ASCII STL file containing the same mesh as {@link #BINARY_STL_PATH}.
     */
    private static final String ASCII_STL_PATH = "./src/test/java/com/irurueta/geometry/io/pitcher-ascii.stl";

    /**
     * Path of an OBJ file.
     */
    private static final String OBJ_PATH = "./src/test/java/com/irurueta/geometry/io/books.obj";

    /**
     * Path of a file that does not exist.
     */
    private static final String NON_EXISTING_PATH = "./non-existing";

    /**
     * Arbitrary maximum number of vertices in a chunk used in constructors.
     */
    private static final int MAX_VERTICES_IN_CHUNK = 21423;

    /**
     * Arbitrary maximum number of vertices in a chunk used in setters.
     */
    private static final int NEW_MAX_VERTICES_IN_CHUNK = 521351;

    /**
     * Maximum number of vertices in a chunk used to iterate the pitcher meshes.
     */
    private static final int PITCHER_MAX_VERTICES_IN_CHUNK = 500;

    /**
     * Small maximum number of vertices in a chunk used to force several chunks.
     */
    private static final int SMALL_MAX_VERTICES_IN_CHUNK = 3;

    /**
     * Number of facets of the several chunks ASCII file.
     */
    private static final int N_FACETS = 5;

    /**
     * Number of triangles of the binary file with several triangles.
     */
    private static final int N_BINARY_TRIANGLES = 3;

    /**
     * Number of triangles of the binary file split in several chunks.
     */
    private static final int N_BINARY_CHUNK_TRIANGLES = 7;

    /**
     * Number of vertices of a triangle.
     */
    private static final int VERTICES_PER_TRIANGLE = 3;

    /**
     * Number of vertices of the binary file with several triangles.
     */
    private static final int N_BINARY_VERTICES = N_BINARY_TRIANGLES * VERTICES_PER_TRIANGLE;

    /**
     * Number of vertices of the ASCII file with several facets.
     */
    private static final int N_FACETS_VERTICES = N_FACETS * VERTICES_PER_TRIANGLE;

    /**
     * Number of vertices of the binary file split in several chunks.
     */
    private static final int N_BINARY_CHUNK_VERTICES = N_BINARY_CHUNK_TRIANGLES * VERTICES_PER_TRIANGLE;

    /**
     * Number of vertices of the single solid ASCII file (two facets).
     */
    private static final int N_SINGLE_SOLID_VERTICES = 6;

    /**
     * Number of normal coordinates of the single solid ASCII file (two facets).
     */
    private static final int N_SINGLE_SOLID_NORMAL_COORDINATES = 18;

    /**
     * Maximum coordinate of the single solid ASCII file.
     */
    private static final float SINGLE_SOLID_MAX = 2.0f;

    /**
     * Number of triangles declared in a binary file with more triangles than stored.
     */
    private static final int N_DECLARED_TRIANGLES = 5;

    /**
     * Number of triangles declared in a binary file that is too small for its triangles.
     */
    private static final int N_DECLARED_LARGE_TRIANGLES = 10;

    /**
     * Number of bytes removed from the end of a binary file to truncate a triangle.
     */
    private static final int TRUNCATED_BYTES = 20;

    /**
     * Size in bytes of the tiny body of crafted binary files.
     */
    private static final int TINY_BODY_SIZE = 10;

    /**
     * Size in bytes of the tiny body of a binary file declaring no triangles.
     */
    private static final int ZERO_TRIANGLES_BODY_SIZE = 3;

    /**
     * Number of bytes used to store the number of triangles in a binary file.
     */
    private static final int TRIANGLES_COUNT_SIZE = 4;

    /**
     * Largest signed 32 bit integer, as a number of declared triangles.
     */
    private static final long MAX_SIGNED_INT = 0x7FFFFFFFL;

    /**
     * Smallest signed 32 bit integer interpreted as unsigned, as a number of declared triangles.
     */
    private static final long MIN_SIGNED_INT_UNSIGNED = 0x80000000L;

    /**
     * Largest unsigned 32 bit integer minus one, as a number of declared triangles.
     */
    private static final long MAX_UNSIGNED_INT_MINUS_ONE = 0xFFFFFFFEL;

    /**
     * Largest unsigned 32 bit integer, as a number of declared triangles.
     */
    private static final long MAX_UNSIGNED_INT = 0xFFFFFFFFL;

    /**
     * Folder where temporary files are created.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that STL loader constants match the ones of the PLY loader.
     */
    @Test
    void constants_whenCompared_areEqualToLoaderPLYConstants() {
        assertEquals(LoaderSTL.DEFAULT_MAX_VERTICES_IN_CHUNK, LoaderPLY.DEFAULT_MAX_VERTICES_IN_CHUNK);
        assertEquals(LoaderSTL.MIN_MAX_VERTICES_IN_CHUNK, LoaderPLY.MIN_MAX_VERTICES_IN_CHUNK);
        assertEquals(LoaderSTL.PROGRESS_DELTA, LoaderPLY.PROGRESS_DELTA, 0.0);
    }

    /**
     * Checks the empty constructor.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenEmpty_setsDefaultValues() throws IOException {
        try (final var loader = new LoaderSTL()) {
            assertInitialState(loader, LoaderSTL.DEFAULT_MAX_VERTICES_IN_CHUNK, false, null);
            assertThrows(IOException.class, loader::isValidFile);
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks the constructor with maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenMaxVerticesInChunk_setsMaxVerticesInChunk() throws IOException {
        try (final var loader = new LoaderSTL(MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(loader, MAX_VERTICES_IN_CHUNK, false, null);
            assertThrows(IOException.class, loader::isValidFile);
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks that the constructor with maximum number of vertices in a chunk rejects invalid values.
     */
    @Test
    void constructor_whenInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new LoaderSTL(0));
    }

    /**
     * Checks the constructor with file.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFile_setsFile() throws IOException {
        final var f = new File(BINARY_STL_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        try (final var loader = new LoaderSTL(f)) {
            assertInitialState(loader, LoaderSTL.DEFAULT_MAX_VERTICES_IN_CHUNK, true, null);
        }
    }

    /**
     * Checks that the constructor with file fails when the file does not exist.
     */
    @Test
    void constructor_whenFileDoesNotExist_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);
        assertFalse(badF.exists());

        //noinspection resource
        assertThrows(IOException.class, () -> new LoaderSTL(badF));
    }

    /**
     * Checks the constructor with file and maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFileAndMaxVerticesInChunk_setsFileAndMaxVerticesInChunk() throws IOException {
        final var f = new File(BINARY_STL_PATH);

        try (final var loader = new LoaderSTL(f, MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(loader, MAX_VERTICES_IN_CHUNK, true, null);
        }
    }

    /**
     * Checks that the constructor with file and maximum number of vertices in a chunk fails when the file does not
     * exist.
     */
    @Test
    void constructor_whenFileDoesNotExistAndMaxVerticesInChunk_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);

        //noinspection resource
        assertThrows(IOException.class, () -> new LoaderSTL(badF, MAX_VERTICES_IN_CHUNK));
    }

    /**
     * Checks that the constructor with file and maximum number of vertices in a chunk rejects invalid values.
     */
    @Test
    void constructor_whenFileAndInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        final var f = new File(BINARY_STL_PATH);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new LoaderSTL(f, 0));
    }

    /**
     * Checks the constructor with listener.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenListener_setsListener() throws IOException {
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderSTL(listener)) {
            assertInitialState(loader, LoaderSTL.DEFAULT_MAX_VERTICES_IN_CHUNK, false, listener);
            assertThrows(IOException.class, loader::isValidFile);
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks the constructor with listener and maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenListenerAndMaxVerticesInChunk_setsListenerAndMaxVerticesInChunk() throws IOException {
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderSTL(listener, MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(loader, MAX_VERTICES_IN_CHUNK, false, listener);
            assertThrows(IOException.class, loader::isValidFile);
            assertThrows(NotReadyException.class, loader::load);
        }
    }

    /**
     * Checks that the constructor with listener and maximum number of vertices in a chunk rejects invalid values.
     */
    @Test
    void constructor_whenListenerAndInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        final var listener = mock(LoaderListener.class);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new LoaderSTL(listener, 0));
    }

    /**
     * Checks the constructor with file and listener.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFileAndListener_setsFileAndListener() throws IOException {
        final var f = new File(BINARY_STL_PATH);
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderSTL(f, listener)) {
            assertInitialState(loader, LoaderSTL.DEFAULT_MAX_VERTICES_IN_CHUNK, true, listener);
        }
    }

    /**
     * Checks that the constructor with file and listener fails when the file does not exist.
     */
    @Test
    void constructor_whenFileDoesNotExistAndListener_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);
        final var listener = mock(LoaderListener.class);

        //noinspection resource
        assertThrows(IOException.class, () -> new LoaderSTL(badF, listener));
    }

    /**
     * Checks the constructor with file, listener and maximum number of vertices in a chunk.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void constructor_whenFileListenerAndMaxVerticesInChunk_setsAllParameters() throws IOException {
        final var f = new File(BINARY_STL_PATH);
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderSTL(f, listener, MAX_VERTICES_IN_CHUNK)) {
            assertInitialState(loader, MAX_VERTICES_IN_CHUNK, true, listener);
        }
    }

    /**
     * Checks that the constructor with file, listener and maximum number of vertices in a chunk fails when the file
     * does not exist.
     */
    @Test
    void constructor_whenFileDoesNotExistListenerAndMaxVerticesInChunk_throwsIOException() {
        final var badF = new File(NON_EXISTING_PATH);
        final var listener = mock(LoaderListener.class);

        //noinspection resource
        assertThrows(IOException.class, () -> new LoaderSTL(badF, listener, MAX_VERTICES_IN_CHUNK));
    }

    /**
     * Checks that the constructor with file, listener and maximum number of vertices in a chunk rejects invalid
     * values.
     */
    @Test
    void constructor_whenFileListenerAndInvalidMaxVerticesInChunk_throwsIllegalArgumentException() {
        final var f = new File(BINARY_STL_PATH);
        final var listener = mock(LoaderListener.class);

        //noinspection resource
        assertThrows(IllegalArgumentException.class, () -> new LoaderSTL(f, listener, 0));
    }

    /**
     * Checks that setting a file makes the loader ready.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void setFile_whenFileProvided_makesLoaderReady() throws LockedException, IOException {
        final var f = new File(OBJ_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        try (final var loader = new LoaderSTL()) {
            assertFalse(loader.hasFile());
            assertFalse(loader.isReady());

            loader.setFile(f);

            assertTrue(loader.hasFile());
            assertTrue(loader.isReady());
        }
    }

    /**
     * Checks that a listener can be set.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void setListener_whenNotLocked_setsListener() throws LockedException, IOException {
        final var listener = mock(LoaderListener.class);

        try (final var loader = new LoaderSTL()) {
            assertNull(loader.getListener());

            loader.setListener(listener);

            assertSame(listener, loader.getListener());
        }
    }

    /**
     * Checks that the maximum number of vertices in a chunk can be set.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenValidValue_setsValue() throws LockedException, IOException {
        try (final var loader = new LoaderSTL()) {
            assertEquals(LoaderOBJ.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());

            loader.setMaxVerticesInChunk(NEW_MAX_VERTICES_IN_CHUNK);

            assertEquals(NEW_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that invalid maximum number of vertices in a chunk is rejected.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenInvalidValue_throwsIllegalArgumentException() throws IOException {
        try (final var loader = new LoaderSTL()) {
            assertThrows(IllegalArgumentException.class, () -> loader.setMaxVerticesInChunk(0));
        }
    }

    /**
     * Checks that a file is considered valid.
     *
     * @throws LockedException if the loader is unexpectedly locked.
     * @throws IOException     if any unexpected I/O error occurs.
     */
    @Test
    void isValidFile_whenFileProvided_returnsTrue() throws LockedException, IOException {
        final var f = new File(OBJ_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        try (final var loader = new LoaderSTL(f)) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that a binary file is loaded, and that the loader notifies its listener while locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenBinaryFile_returnsIteratorAndNotifiesListener() throws Exception {
        final var f = new File(BINARY_STL_PATH);
        assertTrue(f.exists());
        assertTrue(f.isFile());

        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var loader = new LoaderSTL(f, listener)) {
            assertNotNull(loader.load());

            assertNull(loader.getSolidName());
            assertNotNull(loader.getNumberOfVertices());
            verify(listener, times(1)).onLoadStart(loader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that a binary file exposes no solid name and a number of vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenBinaryFileAndChunkSize_hasNoSolidNameAndHasNumberOfVertices() throws Exception {
        final var file = new File(BINARY_STL_PATH);
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var loader = new LoaderSTL(file, PITCHER_MAX_VERTICES_IN_CHUNK)) {
            loader.setListener(listener);

            loader.load();

            assertNull(loader.getSolidName());
            assertNotNull(loader.getNumberOfVertices());
            verify(listener, times(1)).onLoadStart(loader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that an ASCII file exposes its solid name and no number of vertices.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiFileAndChunkSize_hasSolidNameAndZeroNumberOfVertices() throws Exception {
        final var file = new File(ASCII_STL_PATH);
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var loader = new LoaderSTL(file, PITCHER_MAX_VERTICES_IN_CHUNK)) {
            loader.setListener(listener);

            loader.load();

            assertNotNull(loader.getSolidName());
            assertNotNull(loader.getNumberOfVertices());
            assertEquals(0L, loader.getNumberOfVertices().longValue());
            verify(listener, times(1)).onLoadStart(loader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that binary and ASCII files containing the same mesh are iterated into equivalent chunks, and that
     * listeners are notified once while the loaders are locked.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryAndAsciiFilesOfSameMesh_returnsEquivalentChunks() throws Exception {
        final var fileStlBin = new File(BINARY_STL_PATH);
        final var fileStlAscii = new File(ASCII_STL_PATH);

        final var binFailures = new ArrayList<AssertionError>();
        final var binProgresses = new ArrayList<Float>();
        final var binListener = createCheckingListener(binFailures, binProgresses);
        final var asciiFailures = new ArrayList<AssertionError>();
        final var asciiProgresses = new ArrayList<Float>();
        final var asciiListener = createCheckingListener(asciiFailures, asciiProgresses);

        try (final var binLoader = new LoaderSTL(fileStlBin, PITCHER_MAX_VERTICES_IN_CHUNK);
             final var asciiLoader = new LoaderSTL(fileStlAscii, PITCHER_MAX_VERTICES_IN_CHUNK)) {
            binLoader.setListener(binListener);
            asciiLoader.setListener(asciiListener);

            final var binIt = binLoader.load();
            final var asciiIt = asciiLoader.load();

            // check correctness of chunks
            while (binIt.hasNext() && asciiIt.hasNext()) {
                assertChunksAreEquivalent(binIt.next(), asciiIt.next());
            }

            assertFalse(binIt.hasNext(), "Wrong number of chunks in binary STL");
            assertFalse(asciiIt.hasNext(), "Wrong number of chunks in ASCII STL");

            verify(binListener, times(1)).onLoadStart(binLoader);
            verify(binListener, times(1)).onLoadEnd(binLoader);
            verify(asciiListener, times(1)).onLoadStart(asciiLoader);
            verify(asciiListener, times(1)).onLoadEnd(asciiLoader);
            assertTrue(binFailures.isEmpty());
            assertTrue(asciiFailures.isEmpty());
            assertProgressValid(binProgresses);
            assertProgressValid(asciiProgresses);
        }
    }

    /**
     * Checks that an ASCII STL file containing a single solid with two facets is loaded into a single chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiSingleSolid_returnsSingleChunkWithAllVertices() throws Exception {
        final var f = writeSingleSolid();

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            assertTrue(it.hasNext());

            final var chunk = it.next();
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);

            assertEquals(N_SINGLE_SOLID_VERTICES, chunk.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals(N_SINGLE_SOLID_VERTICES, chunk.getIndicesData().length);
            assertEquals(N_SINGLE_SOLID_NORMAL_COORDINATES, chunk.getNormalsData().length);
            assertEquals(0.0f, chunk.getMinX());
            assertEquals(SINGLE_SOLID_MAX, chunk.getMaxX());
            assertEquals(0.0f, chunk.getMinZ());
            assertEquals(SINGLE_SOLID_MAX, chunk.getMaxZ());
            assertEquals(1.0f, chunk.getNormalsData()[2]);
        }
    }

    /**
     * Checks that an ASCII solid exposes its name and locks the loader until it has been fully iterated.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiSingleSolid_locksLoaderUntilIterationEnds() throws Exception {
        final var f = writeSingleSolid();

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();

            assertTrue(loader.isLocked());
            assertEquals("my solid", loader.getSolidName().trim());
            assertEquals(0L, loader.getNumberOfVertices());

            it.next();
            assertFalse(it.hasNext());
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the listener is notified once at the start and once at the end of loading an ASCII solid.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiSingleSolid_notifiesStartAndEndOnce() throws Exception {
        final var f = writeSingleSolid();
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var loader = new LoaderSTL(f)) {
            loader.setListener(listener);

            final var it = loader.load();
            it.next();
            assertFalse(it.hasNext());

            verify(listener, times(1)).onLoadStart(loader);
            verify(listener, times(1)).onLoadEnd(loader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that a small chunk size splits an ASCII solid into several chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiAndSmallChunkSize_returnsSeveralChunks() throws Exception {
        final var sb = new StringBuilder("solid s\n");
        for (var i = 0; i < N_FACETS; i++) {
            sb.append(facet(0, 0, 1, i, 0, 0, i, 1, 0, i, 0, 1));
        }
        sb.append("endsolid s\n");
        final var f = writeAscii("chunks.stl", sb.toString());

        try (final var loader = new LoaderSTL(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var it = loader.load();
            var count = 0;
            var vertices = 0;
            while (it.hasNext()) {
                final var chunk = it.next();
                if (chunk.getVerticesCoordinatesData() != null) {
                    vertices += chunk.getVerticesCoordinatesData().length / COMPONENTS;
                }
                count++;
            }
            assertTrue(count > 1);
            assertEquals(N_FACETS_VERTICES, vertices);
        }
    }

    /**
     * Checks that an ASCII solid without facets yields an empty chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiEmptySolid_returnsEmptyChunk() throws Exception {
        final var f = writeAscii("empty.stl", "solid empty\nendsolid empty\n");

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            final var chunk = it.next();
            assertNull(chunk.getVerticesCoordinatesData());
            assertNull(chunk.getIndicesData());
            assertNull(chunk.getNormalsData());
            assertFalse(it.hasNext());
        }
    }

    /**
     * Checks that after the first solid ends, a second solid in the same file is not loaded.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiMultipleSolids_loadsOnlyFirstSolid() throws Exception {
        final var f = writeAscii("multi.stl", "solid a\n" + facet(0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0)
                + "endsolid a\nsolid b\n" + facet(0, 0, 1, 5, 5, 5, 6, 5, 5, 5, 6, 5) + "endsolid b\n");

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            final var chunk = it.next();
            assertEquals(VERTICES_PER_TRIANGLE, chunk.getVerticesCoordinatesData().length / COMPONENTS);
            assertFalse(it.hasNext());
        }
    }

    /**
     * Checks that malformed ASCII files raise a loader exception when read.
     *
     * @param content malformed file content.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "solid a\nfoo\n",
            "solid a\nfacet foo 0 0 1\n",
            "solid a\nfacet\n",
            "solid a\nouter foo\n",
            "solid a\nouter\n",
            "solid a\nfacet normal 0 0\n",
            "solid a\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\n",
            "solid a\nfacet normal 0 0 1\nouter loop\n"
    })
    void next_whenAsciiMalformed_throwsLoaderException(final String content) throws Exception {
        final var f = writeAscii("bad.stl", content);

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that malformed numbers in ASCII files do not escape as unchecked exceptions.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenAsciiVertexNotANumber_throwsLoaderException() throws Exception {
        final var f = writeAscii("nan.stl", "solid a\nfacet normal 0 0 1\nouter loop\nvertex a b c\n");

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            assertThrows(LoaderException.class, it::next);
        }
    }

    /**
     * Checks that a file containing only the "solid" keyword is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenAsciiOnlyMagic_throwsLoaderException() throws Exception {
        final var f = writeAscii("magic.stl", "solid");

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a file shorter than the "solid" keyword is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenFileTooShort_throwsLoaderException() throws Exception {
        final var f = writeAscii("short.stl", "sol");

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a binary STL with several triangles is loaded in one chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenBinary_returnsAllTriangles() throws Exception {
        final var f = writeBinary("bin.stl", N_BINARY_TRIANGLES, N_BINARY_TRIANGLES);

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            final var chunk = it.next();
            assertFalse(it.hasNext());
            assertEquals(N_BINARY_VERTICES, chunk.getVerticesCoordinatesData().length / COMPONENTS);
            assertEquals(N_BINARY_VERTICES, chunk.getIndicesData().length);
            assertEquals(1.0f, chunk.getNormalsData()[1]);
            assertEquals(0.0f, chunk.getMinX());
            assertEquals(2.0f, chunk.getMaxX());
        }
    }

    /**
     * Checks that a binary STL exposes its number of vertices and no solid name, and notifies the end of loading.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenBinary_exposesNumberOfVerticesAndNotifiesEnd() throws Exception {
        final var f = writeBinary("bin.stl", N_BINARY_TRIANGLES, N_BINARY_TRIANGLES);
        final var failures = new ArrayList<AssertionError>();
        final var progresses = new ArrayList<Float>();
        final var listener = createCheckingListener(failures, progresses);

        try (final var loader = new LoaderSTL(f)) {
            loader.setListener(listener);

            final var it = loader.load();
            assertEquals((long) N_BINARY_VERTICES, loader.getNumberOfVertices());
            assertNull(loader.getSolidName());

            it.next();
            assertFalse(it.hasNext());
            verify(listener, times(1)).onLoadEnd(loader);
            assertTrue(failures.isEmpty());
            assertProgressValid(progresses);
        }
    }

    /**
     * Checks that a binary STL is split in several chunks when chunk size is small.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryAndSmallChunkSize_returnsSeveralChunks() throws Exception {
        final var f = writeBinary("binchunks.stl", N_BINARY_CHUNK_TRIANGLES, N_BINARY_CHUNK_TRIANGLES);

        try (final var loader = new LoaderSTL(f, SMALL_MAX_VERTICES_IN_CHUNK)) {
            final var it = loader.load();
            var count = 0;
            var vertices = 0;
            while (it.hasNext()) {
                vertices += it.next().getVerticesCoordinatesData().length / COMPONENTS;
                count++;
            }
            assertEquals(N_BINARY_CHUNK_TRIANGLES, count);
            assertEquals(N_BINARY_CHUNK_VERTICES, vertices);
        }
    }

    /**
     * Checks that a binary STL with zero triangles has no chunks.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void hasNext_whenBinaryWithoutTriangles_returnsFalse() throws Exception {
        final var f = writeBinary("binempty.stl", 0, 0);

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            assertEquals(0L, loader.getNumberOfVertices());
            assertFalse(it.hasNext());
            assertThrows(NotAvailableException.class, it::next);
        }
    }

    /**
     * Checks that a binary STL declaring more triangles than stored fails.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryTruncatedTriangles_throwsException() throws Exception {
        final var f = writeBinary("bintrunc.stl", N_DECLARED_TRIANGLES, 2);

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a binary STL truncated in the middle of a triangle fails.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryTruncatedMidTriangle_throwsException() throws Exception {
        final var f = writeBinary("bintrunc2.stl", 2, 2);
        final var bytes = Files.readAllBytes(f.toPath());
        Files.write(f.toPath(), Arrays.copyOf(bytes, bytes.length - TRUNCATED_BYTES));

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that a binary STL with a huge triangle count and no data fails with an exception.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenBinaryHugeTriangleCount_throwsException() throws Exception {
        final var buffer = ByteBuffer.allocate(BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(BINARY_HEADER_SIZE);
        buffer.putInt(-1);
        final var f = tempDir.resolve("binhuge.stl").toFile();
        Files.write(f.toPath(), buffer.array());

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that crafted binary STL files with a tiny body are rejected at load time.
     *
     * @param declared number of declared triangles (unsigned 32 bit).
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(longs = {1L, 2L, MAX_SIGNED_INT, MIN_SIGNED_INT_UNSIGNED, MAX_UNSIGNED_INT_MINUS_ONE,
            MAX_UNSIGNED_INT})
    void load_whenBinaryDeclaresMoreTrianglesThanFits_throwsLoaderException(final long declared) throws Exception {
        final var buffer = ByteBuffer.allocate(BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + TINY_BODY_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(BINARY_HEADER_SIZE);
        buffer.putInt((int) declared);
        final var f = tempDir.resolve("crafted" + declared + ".stl").toFile();
        Files.write(f.toPath(), buffer.array());

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a binary STL declaring zero triangles with a tiny body loads without triangles.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void load_whenBinaryDeclaresZeroTrianglesWithTinyBody_hasNoData() throws Exception {
        final var buffer = ByteBuffer.allocate(BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + ZERO_TRIANGLES_BODY_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        final var f = tempDir.resolve("zero.stl").toFile();
        Files.write(f.toPath(), buffer.array());

        try (final var loader = new LoaderSTL(f)) {
            final var it = loader.load();
            assertFalse(it.hasNext());
        }
    }

    /**
     * Checks that binary files shorter than the header plus triangle count are rejected with a checked exception.
     *
     * @param length file length in bytes.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(ints = {BINARY_HEADER_SIZE + 1, BINARY_HEADER_SIZE + 2, BINARY_HEADER_SIZE + 3})
    void load_whenBinaryShorterThanHeader_throwsLoaderException(final int length) throws Exception {
        final var bytes = new byte[length];
        final var f = tempDir.resolve("short" + length + ".stl").toFile();
        Files.write(f.toPath(), bytes);

        try (final var loader = new LoaderSTL(f)) {
            assertThrows(LoaderException.class, loader::load);
        }
    }

    /**
     * Checks that the loader is unlocked after a corrupted ASCII file fails while loading or iterating, so that it
     * can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void loadAndIterate_whenAsciiFileIsCorrupted_unlocksLoader() throws Exception {
        final var ascii = writeAscii("corrupted.stl", "solid broken\n facet normal 0 0 1\n  outer loop\n"
                + "   vertex 0 0 0\n   vertex 1 0 0\n   vertex a b c\n  endloop\n endfacet\nendsolid broken\n");

        try (final var loader = new LoaderSTL(ascii)) {
            assertThrows(LoaderException.class, () -> iterateAll(loader));
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the loader is unlocked after a corrupted binary file fails while loading or iterating, so that it
     * can be reused.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void loadAndIterate_whenBinaryFileIsCorrupted_unlocksLoader() throws Exception {
        final var binary = writeBinary("declared.stl", N_DECLARED_LARGE_TRIANGLES, 2);

        try (final var loader = new LoaderSTL(binary)) {
            assertThrows(LoaderException.class, () -> iterateAll(loader));
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Asserts the initial state of a loader.
     *
     * @param loader                  loader to be checked.
     * @param maxVerticesInChunk      expected maximum number of vertices in a chunk.
     * @param ready                   expected ready state.
     * @param listener                expected listener.
     */
    private static void assertInitialState(
            final LoaderSTL loader, final int maxVerticesInChunk, final boolean ready, final LoaderListener listener) {
        assertEquals(maxVerticesInChunk, loader.getMaxVerticesInChunk());
        assertEquals(ready, loader.isReady());
        assertEquals(MeshFormat.MESH_FORMAT_STL, loader.getMeshFormat());
        assertFalse(loader.isLocked());
        assertSame(listener, loader.getListener());
        assertNull(loader.getSolidName());
        assertNull(loader.getNumberOfVertices());
    }

    /**
     * Creates a mock listener that checks, on every notification, that the loader is locked and rejects changes.
     * Assertion errors are collected because loaders might not propagate them to the test.
     *
     * @param failures   list where failed checks are collected.
     * @param progresses list where received progress values are collected.
     * @return created listener.
     */
    private static LoaderListener createCheckingListener(
            final List<AssertionError> failures, final List<Float> progresses) {
        final var listener = mock(LoaderListener.class);
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0), failures);
            return null;
        }).when(listener).onLoadStart(any());
        doAnswer(invocation -> {
            checkLocked(invocation.getArgument(0), failures);
            return null;
        }).when(listener).onLoadEnd(any());
        doAnswer(invocation -> {
            progresses.add(invocation.getArgument(1));
            checkLocked(invocation.getArgument(0), failures);
            return null;
        }).when(listener).onLoadProgressChange(any(), anyFloat());
        return listener;
    }

    /**
     * Checks that a loader is locked and that it rejects any attempt to modify it or load it again.
     *
     * @param loader   loader to be checked.
     * @param failures list where failed checks are collected.
     */
    private static void checkLocked(final LoaderSTL loader, final List<AssertionError> failures) {
        try {
            assertTrue(loader.isLocked());
            assertThrows(LockedException.class, () -> loader.setListener(null));
            assertThrows(LockedException.class, loader::load);
            assertThrows(LockedException.class, () -> loader.setMaxVerticesInChunk(1));
        } catch (final AssertionError e) {
            failures.add(e);
        }
    }

    /**
     * Asserts that received progress values are within [0, 1] and never decrease.
     *
     * @param progresses received progress values.
     */
    private static void assertProgressValid(final List<Float> progresses) {
        var previous = 0.0f;
        for (final var progress : progresses) {
            assertTrue(progress >= 0.0f && progress <= 1.0f);
            assertTrue(progress >= previous);
            previous = progress;
        }
    }

    /**
     * Asserts that two chunks, obtained from a binary and an ASCII file of the same mesh, are equivalent.
     *
     * @param binChunk   chunk obtained from the binary file.
     * @param asciiChunk chunk obtained from the ASCII file.
     */
    private static void assertChunksAreEquivalent(final DataChunk binChunk, final DataChunk asciiChunk) {
        final var binVertices = binChunk.getVerticesCoordinatesData();
        final var binTexture = binChunk.getTextureCoordinatesData();
        final var binColors = binChunk.getColorData();
        final var binNormals = binChunk.getNormalsData();
        final var binIndices = binChunk.getIndicesData();

        final var asciiVertices = asciiChunk.getVerticesCoordinatesData();
        final var asciiTexture = asciiChunk.getTextureCoordinatesData();
        final var asciiColors = asciiChunk.getColorData();
        final var asciiNormals = asciiChunk.getNormalsData();
        final var asciiIndices = asciiChunk.getIndicesData();

        assertEquals(binVertices.length, binNormals.length);
        assertNull(binTexture);
        assertNull(binColors);
        assertEquals(asciiVertices.length, asciiNormals.length);
        assertNull(asciiTexture);
        assertNull(asciiColors);

        final var nVerticesInChunk = binVertices.length / COMPONENTS;

        assertEquals(nVerticesInChunk, binVertices.length / COMPONENTS);
        assertEquals(nVerticesInChunk, asciiVertices.length / COMPONENTS);

        for (var i = 0; i < nVerticesInChunk; i++) {
            // check x, y and z coordinates
            assertEquals(binVertices[3 * i], asciiVertices[3 * i], ERROR);
            assertEquals(binVertices[3 * i + 1], asciiVertices[3 * i + 1], ERROR);
            assertEquals(binVertices[3 * i + 2], asciiVertices[3 * i + 2], ERROR);

            // check x, y and z normals
            assertEquals(binNormals[3 * i], asciiNormals[3 * i], ERROR);
            assertEquals(binNormals[3 * i + 1], asciiNormals[3 * i + 1], ERROR);
            assertEquals(binNormals[3 * i + 2], asciiNormals[3 * i + 2], ERROR);
        }

        final var nIndicesInChunk = binIndices.length;
        assertEquals(nIndicesInChunk, asciiIndices.length);

        for (var i = 0; i < nIndicesInChunk; i++) {
            assertTrue(binIndices[i] < nVerticesInChunk);
            assertTrue(asciiIndices[i] < nVerticesInChunk);

            assertEquals(binIndices[i], asciiIndices[i]);
        }

        // check bounding box values
        assertEquals(binChunk.getMinX(), asciiChunk.getMinX(), ERROR);
        assertEquals(binChunk.getMinY(), asciiChunk.getMinY(), ERROR);
        assertEquals(binChunk.getMinZ(), asciiChunk.getMinZ(), ERROR);
        assertEquals(binChunk.getMaxX(), asciiChunk.getMaxX(), ERROR);
        assertEquals(binChunk.getMaxY(), asciiChunk.getMaxY(), ERROR);
        assertEquals(binChunk.getMaxZ(), asciiChunk.getMaxZ(), ERROR);

        assertTrue(binChunk.getMinX() <= binChunk.getMaxX());
        assertTrue(binChunk.getMinY() <= binChunk.getMaxY());
        assertTrue(binChunk.getMinZ() <= binChunk.getMaxZ());
        assertTrue(asciiChunk.getMinX() <= asciiChunk.getMaxX());
        assertTrue(asciiChunk.getMinY() <= asciiChunk.getMaxY());
        assertTrue(asciiChunk.getMinZ() <= asciiChunk.getMaxZ());
    }

    /**
     * Loads a file and iterates over all of its chunks.
     *
     * @param loader loader to be used.
     * @throws Exception if loading or iterating fails.
     */
    private static void iterateAll(final LoaderSTL loader) throws Exception {
        final var it = loader.load();
        while (it.hasNext()) {
            it.next();
        }
    }

    /**
     * Gets a single ASCII facet.
     *
     * @param values 3 normal values followed by 9 vertex coordinates.
     * @return facet text.
     */
    private static String facet(final float... values) {
        final var sb = new StringBuilder("facet normal ").append(values[0]).append(' ').append(values[1])
                .append(' ').append(values[2]).append("\nouter loop\n");
        for (var i = 0; i < VERTICES_PER_TRIANGLE; i++) {
            sb.append("vertex ").append(values[3 + 3 * i]).append(' ').append(values[4 + 3 * i]).append(' ')
                    .append(values[5 + 3 * i]).append('\n');
        }
        return sb.append("endloop\nendfacet\n").toString();
    }

    /**
     * Writes an ASCII STL file containing a single solid named "my solid" with two facets.
     *
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeSingleSolid() throws IOException {
        return writeAscii("single.stl", "solid my solid\n" + facet(0, 0, 1, 0, 0, 0, 1, 0, 0, 0, 1, 0)
                + facet(0, 1, 0, 1, 1, 1, 2, 1, 1, 2, 2, 2) + "endsolid my solid\n");
    }

    /**
     * Writes an ASCII STL file.
     *
     * @param name    file name.
     * @param content file content.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeAscii(final String name, final String content) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        Files.write(f.toPath(), content.getBytes(StandardCharsets.US_ASCII));
        return f;
    }

    /**
     * Writes a binary STL file.
     *
     * @param name      file name.
     * @param declared  number of triangles declared in the header.
     * @param available number of triangles actually written.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File writeBinary(final String name, final int declared, final int available) throws IOException {
        final var buffer = ByteBuffer.allocate(
                BINARY_HEADER_SIZE + TRIANGLES_COUNT_SIZE + available * BINARY_TRIANGLE_SIZE)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.position(BINARY_HEADER_SIZE);
        buffer.putInt(declared);
        for (var i = 0; i < available; i++) {
            // normal
            buffer.putFloat(0.0f).putFloat(1.0f).putFloat(0.0f);
            // vertices
            buffer.putFloat(i % VERTICES_PER_TRIANGLE).putFloat(0.0f).putFloat(0.0f);
            buffer.putFloat(0.0f).putFloat(i % VERTICES_PER_TRIANGLE).putFloat(0.0f);
            buffer.putFloat(0.0f).putFloat(0.0f).putFloat(i % VERTICES_PER_TRIANGLE);
            buffer.putShort((short) 0);
        }
        final var f = tempDir.resolve(name).toFile();
        Files.write(f.toPath(), buffer.array());
        return f;
    }
}
