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

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

/**
 * Tests the shared behaviour of {@link Loader} using {@link LoaderOBJ} as the concrete implementation.
 */
class LoaderTest {

    /**
     * Size in bytes of files that must not be kept in memory.
     */
    private static final long LARGE_FILE_SIZE = Loader.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY;

    /**
     * Content written into small temporary files.
     */
    private static final String CONTENT = "# empty\n";

    /**
     * Folder containing the fixture files.
     */
    private static final String INPUT_FOLDER = "./src/test/java/com/irurueta/geometry/io/";

    /**
     * Content of a minimal OBJ file.
     */
    private static final String OBJ_CONTENT = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n";

    /**
     * Size in bytes of a binary STL file without facets (80-byte header and facet count).
     */
    private static final int EMPTY_BINARY_STL_SIZE = 84;

    /**
     * Version byte of the binary format.
     */
    private static final byte BINARY_VERSION = 2;

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a file smaller than the limit is read through a memory mapped reader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenSmallFile_usesMappedReader() throws IOException {
        final var f = createSmallFile("small.txt");

        try (final var loader = new LoaderOBJ(f)) {
            assertTrue(loader.hasFile());
            assertInstanceOf(MappedFileReaderAndWriter.class, loader.reader);
        }
    }

    /**
     * Checks that a file reaching the limit is read through a regular file reader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLargeFile_usesFileReader() throws IOException {
        final var f = createLargeFile("large.txt");

        try (final var loader = new LoaderOBJ(f)) {
            assertTrue(loader.hasFile());
            assertInstanceOf(FileReaderAndWriter.class, loader.reader);
        }
    }

    /**
     * Checks that a file and listener constructor uses a regular file reader for large files.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLargeFileAndNullListener_usesFileReader() throws IOException {
        final var f = createLargeFile("large.txt");

        try (final var loader = new LoaderOBJ(f, (LoaderListener) null)) {
            assertInstanceOf(FileReaderAndWriter.class, loader.reader);
            assertNull(loader.getListener());
        }
    }

    /**
     * Checks that a file and listener constructor uses a memory mapped reader for small files.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenSmallFileAndNullListener_usesMappedReader() throws IOException {
        final var small = createSmallFile("small.txt");

        try (final var loader = new LoaderOBJ(small, (LoaderListener) null)) {
            assertInstanceOf(MappedFileReaderAndWriter.class, loader.reader);
        }
    }

    /**
     * Checks that changing the file size limit while unlocked is stored.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFileSizeLimitToKeepInMemory_whenUnlocked_storesValue() throws IOException, LockedException {
        try (final var loader = new LoaderOBJ()) {
            assertEquals(LARGE_FILE_SIZE, loader.getFileSizeLimitToKeepInMemory());

            loader.setFileSizeLimitToKeepInMemory(1L);

            assertEquals(1L, loader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that changing the file size limit while locked is rejected.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFileSizeLimitToKeepInMemory_whenLocked_throwsLockedException() throws IOException, LockedException {
        try (final var loader = new LoaderOBJ()) {
            loader.setFileSizeLimitToKeepInMemory(1L);
            loader.setLocked(true);
            assertTrue(loader.isLocked());

            assertThrows(LockedException.class, () -> loader.setFileSizeLimitToKeepInMemory(2L));
            assertEquals(1L, loader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that setting a file replaces and closes any previous reader, and that the limit selects the reader type.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFile_whenPreviousFileAndLimitChanges_replacesReader() throws IOException, LockedException {
        final var f = createSmallFile("small.txt");

        try (final var loader = new LoaderOBJ()) {
            assertFalse(loader.hasFile());

            loader.setFile(f);
            assertTrue(loader.hasFile());
            assertInstanceOf(MappedFileReaderAndWriter.class, loader.reader);

            // a limit of zero forces regular file reader
            loader.setFileSizeLimitToKeepInMemory(0L);
            loader.setFile(f);
            assertInstanceOf(FileReaderAndWriter.class, loader.reader);
        }
    }

    /**
     * Checks that setting a file while locked throws.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setFile_whenLocked_throwsLockedException() throws IOException {
        final var f = createSmallFile("small.txt");

        try (final var loader = new LoaderOBJ()) {
            loader.setLocked(true);

            assertThrows(LockedException.class, () -> loader.setFile(f));
            assertFalse(loader.hasFile());
        }
    }

    /**
     * Checks that setting a listener while locked throws.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setListener_whenLocked_throwsLockedException() throws IOException {
        try (final var loader = new LoaderOBJ()) {
            loader.setLocked(true);

            assertThrows(LockedException.class, () -> loader.setListener(null));
        }
    }

    /**
     * Checks that closing releases the reader and that closing twice is harmless.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void close_whenCalledTwice_releasesReaderOnce() throws IOException {
        final var f = createSmallFile("small.txt");

        final var loader = new LoaderOBJ(f);
        assertTrue(loader.hasFile());

        loader.close();
        assertFalse(loader.hasFile());

        // closing again does nothing
        loader.close();
        assertFalse(loader.hasFile());
    }

    /**
     * Checks that a PLY file is loaded by a PLY loader, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined or the file cannot be read.
     * @throws LockedException if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenPlyContent_returnsPlyLoaderThatLoadsFile()
            throws IOException, LoaderException, LockedException, NotReadyException {
        final var f = copyFixture("pilarAscii.ply", "mesh.dat");

        try (final var loader = Loader.create(f)) {
            assertInstanceOf(LoaderPLY.class, loader);
            assertEquals(MeshFormat.MESH_FORMAT_PLY, loader.getMeshFormat());
            assertTrue(loader.isReady());
            assertTrue(loader.load().hasNext());
        }
    }

    /**
     * Checks that an ASCII STL file is loaded by an STL loader, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined or the file cannot be read.
     * @throws LockedException if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenAsciiStlContent_returnsStlLoaderThatLoadsFile()
            throws IOException, LoaderException, LockedException, NotReadyException {
        final var f = copyFixture("pitcher-ascii.stl", "mesh.obj");

        try (final var loader = Loader.create(f)) {
            assertInstanceOf(LoaderSTL.class, loader);
            assertEquals(MeshFormat.MESH_FORMAT_STL, loader.getMeshFormat());
            assertTrue(loader.load().hasNext());
        }
    }

    /**
     * Checks that a binary STL file is loaded by an STL loader, even without extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined or the file cannot be read.
     * @throws LockedException if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenBinaryStlContentWithoutExtension_returnsStlLoaderThatLoadsFile()
            throws IOException, LoaderException, LockedException, NotReadyException {
        final var f = copyFixture("pitcher-bin.stl", "mesh");

        try (final var loader = Loader.create(f)) {
            assertInstanceOf(LoaderSTL.class, loader);
            assertTrue(loader.load().hasNext());
        }
    }

    /**
     * Checks that a binary STL file with a {@code solid} header is loaded by an STL loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined.
     */
    @Test
    void create_whenBinaryStlWithSolidHeader_returnsStlLoader() throws IOException, LoaderException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE];
        final var header = "solid tool".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, content, 0, header.length);
        final var f = tempDir.resolve("solid.bin");
        Files.write(f, content);

        try (final var loader = Loader.create(f.toFile())) {
            assertInstanceOf(LoaderSTL.class, loader);
        }
    }

    /**
     * Checks that an OBJ file is loaded by an OBJ loader, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined or the file cannot be read.
     * @throws LockedException if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenObjContent_returnsObjLoaderThatLoadsFile()
            throws IOException, LoaderException, LockedException, NotReadyException {
        final var f = tempDir.resolve("mesh.ply");
        Files.writeString(f, OBJ_CONTENT);

        try (final var loader = Loader.create(f.toFile())) {
            assertInstanceOf(LoaderOBJ.class, loader);
            assertEquals(MeshFormat.MESH_FORMAT_OBJ, loader.getMeshFormat());
            assertTrue(loader.load().hasNext());
        }
    }

    /**
     * Checks that a binary file is read by a binary loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined.
     * @throws LockedException if the loader is locked.
     */
    @Test
    void create_whenBinaryContent_returnsBinaryLoader() throws IOException, LoaderException, LockedException {
        final var f = tempDir.resolve("mesh.stl");
        Files.write(f, new byte[]{BINARY_VERSION, 1, 2, 3});

        try (final var loader = Loader.create(f.toFile())) {
            assertInstanceOf(LoaderBinary.class, loader);
            assertEquals(MeshFormat.MESH_FORMAT_BINARY2, loader.getMeshFormat());
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that the extension is used, ignoring case, when content is not recognised.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined.
     */
    @Test
    void create_whenUnrecognisedContentAndMixedCaseExtension_usesExtension() throws IOException, LoaderException {
        final var f = tempDir.resolve("mesh.PlY");
        Files.writeString(f, "not a mesh\n");

        try (final var loader = Loader.create(f.toFile())) {
            assertInstanceOf(LoaderPLY.class, loader);
        }
    }

    /**
     * Checks that the provided listener is set on the created loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined.
     */
    @Test
    void create_whenListener_setsListener() throws IOException, LoaderException {
        final var f = createSmallFile("mesh.obj");
        final var listener = mock(LoaderListener.class);

        try (final var loader = Loader.create(f, listener)) {
            assertSame(listener, loader.getListener());
        }
    }

    /**
     * Checks that no listener is set when none is provided.
     *
     * @throws IOException if an I/O error occurs.
     * @throws LoaderException if the format cannot be determined.
     */
    @Test
    void create_whenNoListener_leavesListenerUnset() throws IOException, LoaderException {
        final var f = createSmallFile("mesh.obj");

        try (final var loader = Loader.create(f)) {
            assertNull(loader.getListener());
        }
    }

    /**
     * Checks that a file of unknown format raises a loader exception.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void create_whenUnknownFormat_throwsLoaderException() throws IOException {
        final var f = createSmallFile("mesh.txt");

        assertThrows(LoaderException.class, () -> Loader.create(f));
    }

    /**
     * Checks that a missing file raises an I/O exception.
     */
    @Test
    void create_whenMissingFile_throwsIOException() {
        final var f = tempDir.resolve("missing.obj").toFile();

        assertThrows(IOException.class, () -> Loader.create(f));
    }

    /**
     * Copies a fixture file into the temporary folder.
     *
     * @param fixture name of the fixture.
     * @param name    name of the copy.
     * @return copied file.
     * @throws IOException if an I/O error occurs.
     */
    private File copyFixture(final String fixture, final String name) throws IOException {
        final var target = tempDir.resolve(name);
        Files.copy(new File(INPUT_FOLDER + fixture).toPath(), target);
        return target.toFile();
    }

    /**
     * Creates a small file in the temporary folder.
     *
     * @param name name of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File createSmallFile(final String name) throws IOException {
        final var f = tempDir.resolve(name);
        Files.writeString(f, CONTENT);
        return f.toFile();
    }

    /**
     * Creates a (sparse) file whose size reaches the limit to keep files in memory.
     *
     * @param name name of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File createLargeFile(final String name) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        try (final var raf = new RandomAccessFile(f, "rw")) {
            raf.setLength(LARGE_FILE_SIZE);
        }
        return f;
    }
}
