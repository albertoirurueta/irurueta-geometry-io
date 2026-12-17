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

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for {@link BufferedRandomAccessFile}.
 */
class BufferedRandomAccessFileTest {

    /**
     * Seed of the random contents and positions.
     */
    private static final long SEED = 1234L;

    /**
     * Length of the file, which has more pages than the ones kept in memory and an incomplete last page.
     */
    private static final int LENGTH = (BufferedRandomAccessFile.PAGE_COUNT + 2) * BufferedRandomAccessFile.PAGE_SIZE
            + 123;

    /**
     * Number of random positions to be read.
     */
    private static final int READS = 2000;

    /**
     * Maximum number of bytes of each read, which can span several pages.
     */
    private static final int MAX_READ = 3 * BufferedRandomAccessFile.PAGE_SIZE;

    /**
     * Mask to convert a byte to its unsigned value.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Contents of the file.
     */
    private byte[] contents;

    /**
     * File to be read.
     */
    private File file;

    /**
     * Creates a file with random contents.
     *
     * @throws IOException if an I/O error occurs.
     */
    @BeforeEach
    void setUp() throws IOException {
        contents = new byte[LENGTH];
        new Random(SEED).nextBytes(contents);
        file = Files.write(tempDir.resolve("data.bin"), contents).toFile();
    }

    /**
     * Checks that reading byte by byte returns the whole file and then the end of the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenByteByByte_returnsContentsAndEnd() throws IOException {
        try (var reader = new BufferedRandomAccessFile(file)) {
            for (var i = 0; i < LENGTH; i++) {
                assertEquals(i, reader.getFilePointer());
                assertEquals(contents[i] & BYTE_MASK, reader.read());
            }
            assertEquals(-1, reader.read());
            assertEquals(LENGTH, reader.getFilePointer());
        }
    }

    /**
     * Checks that arrays read at random positions have the expected contents, also when they span several pages or
     * reach the end of the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenRandomPositions_returnsContents() throws IOException {
        final var random = new Random(SEED);
        try (var reader = new BufferedRandomAccessFile(file)) {
            for (var i = 0; i < READS; i++) {
                final var position = random.nextInt(LENGTH);
                final var result = new byte[1 + random.nextInt(MAX_READ)];
                final var expected = Math.min(result.length, LENGTH - position);

                reader.seek(position);

                assertEquals(expected, reader.read(result));
                assertEquals((long) position + expected, reader.getFilePointer());
                assertArrayEquals(Arrays.copyOfRange(contents, position, position + expected),
                        Arrays.copyOf(result, expected));
            }
        }
    }

    /**
     * Checks that reading beyond the end of the file returns the end of the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenBeyondEnd_returnsEnd() throws IOException {
        try (var reader = new BufferedRandomAccessFile(file)) {
            reader.seek(2L * LENGTH);

            assertEquals(-1, reader.read());
            assertEquals(-1, reader.read(new byte[1]));
        }
    }

    /**
     * Checks that data appended after reaching the end of the file can be read.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void read_whenFileGrows_returnsNewData() throws IOException {
        try (var reader = new BufferedRandomAccessFile(file)) {
            reader.seek(LENGTH);
            assertEquals(-1, reader.read());
            assertEquals(LENGTH, reader.length());

            Files.write(file.toPath(), new byte[]{1}, StandardOpenOption.APPEND);

            assertEquals(LENGTH + 1L, reader.length());
            assertEquals(1, reader.read());
        }
    }

    /**
     * Checks that a negative position is rejected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void seek_whenNegative_throwsIOException() throws IOException {
        try (var reader = new BufferedRandomAccessFile(file)) {
            assertThrows(IOException.class, () -> reader.seek(-1L));
        }
    }
}
