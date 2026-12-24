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
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests the shared behaviour of {@link MaterialReader} using {@link OBJMaterialReader} as the concrete implementation.
 */
class MaterialReaderTest {

    /**
     * Size in bytes of large files.
     */
    private static final long LARGE_FILE_SIZE = 50000000L;

    /**
     * Content written into small temporary files.
     */
    private static final String CONTENT = "# empty\n";

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a file smaller than the limit is read through a memory mapped file access.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenSmallFile_usesMappedReader() throws IOException {
        final var f = createSmallFile("small.txt");

        try (final var reader = new OBJMaterialReader(f)) {
            assertTrue(reader.hasFile());
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
        }
    }

    /**
     * Checks that a large file is read through a memory mapped file access by default.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLargeFile_usesMappedReader() throws IOException {
        final var f = createLargeFile("large.txt");

        try (final var reader = new OBJMaterialReader(f)) {
            assertTrue(reader.hasFile());
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
        }
    }

    /**
     * Checks that a file and listener constructor uses a memory mapped file access for large files.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLargeFileAndNullListener_usesMappedReader() throws IOException {
        final var f = createLargeFile("large.txt");

        try (final var reader = new OBJMaterialReader(f, (MaterialReaderListener) null)) {
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
            assertNull(reader.getListener());
        }
    }

    /**
     * Checks that a file and listener constructor uses a memory mapped file access for small files.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenSmallFileAndNullListener_usesMappedReader() throws IOException {
        final var small = createSmallFile("small.txt");

        try (final var reader = new OBJMaterialReader(small, (MaterialReaderListener) null)) {
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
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
        try (final var reader = new OBJMaterialReader()) {
            assertEquals(MaterialReader.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    reader.getFileSizeLimitToKeepInMemory());

            reader.setFileSizeLimitToKeepInMemory(1L);

            assertEquals(1L, reader.getFileSizeLimitToKeepInMemory());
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
        try (final var reader = new OBJMaterialReader()) {
            reader.setFileSizeLimitToKeepInMemory(1L);
            reader.setLocked(true);
            assertTrue(reader.isLocked());

            assertThrows(LockedException.class, () -> reader.setFileSizeLimitToKeepInMemory(2L));
            assertEquals(1L, reader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that setting a file replaces and closes any previous file access, and that the limit selects the file
     * access type.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFile_whenPreviousFileAndLimitChanges_replacesReader() throws IOException, LockedException {
        final var f = createSmallFile("small.txt");

        try (final var reader = new OBJMaterialReader()) {
            assertFalse(reader.hasFile());

            reader.setFile(f);
            assertTrue(reader.hasFile());
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);

            // a limit of zero forces regular file access
            reader.setFileSizeLimitToKeepInMemory(0L);
            reader.setFile(f);
            assertInstanceOf(FileAccess.class, reader.fileAccess);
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

        try (final var reader = new OBJMaterialReader()) {
            reader.setLocked(true);

            assertThrows(LockedException.class, () -> reader.setFile(f));
            assertFalse(reader.hasFile());
        }
    }

    /**
     * Checks that setting a listener while locked throws.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setListener_whenLocked_throwsLockedException() throws IOException {
        try (final var reader = new OBJMaterialReader()) {
            reader.setLocked(true);

            assertThrows(LockedException.class, () -> reader.setListener(null));
        }
    }

    /**
     * Checks that closing releases the file access and that closing twice is harmless.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void close_whenCalledTwice_releasesReaderOnce() throws IOException {
        final var f = createSmallFile("small.txt");

        final var reader = new OBJMaterialReader(f);
        assertTrue(reader.hasFile());

        reader.close();
        assertFalse(reader.hasFile());

        // closing again does nothing
        reader.close();
        assertFalse(reader.hasFile());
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
