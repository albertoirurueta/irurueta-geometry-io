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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests {@link GzipFiles}.
 */
class GzipFilesTest {

    /**
     * Mask that damages a byte of the CRC-32 of the trailer.
     */
    private static final int CRC_DAMAGE = 0x55;

    /**
     * Seed of the random data.
     */
    private static final long SEED = 12345L;

    /**
     * Size of the test data, larger than one block.
     */
    private static final int SIZE = 200_000;

    /**
     * Size of the head read in tests.
     */
    private static final int HEAD = 16;

    /**
     * Temporary folder.
     */
    @TempDir
    File dir;

    /**
     * Checks that the gzip signature is detected.
     */
    @Test
    void isGzip_whenSignature_returnsTrue() {
        assertTrue(GzipFiles.isGzip(new byte[]{0x1F, (byte) 0x8B, 8}));
    }

    /**
     * Checks that other data is not detected as gzip.
     */
    @Test
    void isGzip_whenOtherData_returnsFalse() {
        assertFalse(GzipFiles.isGzip(new byte[]{'p', 'l', 'y'}));
        assertFalse(GzipFiles.isGzip(new byte[]{0x1F}));
        assertFalse(GzipFiles.isGzip(null));
    }

    /**
     * Checks that the head of the decompressed content is returned.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void readHead_whenValid_returnsFirstBytes() throws IOException {
        final var data = data();
        final var file = write("a.gz", gzip(data));

        assertArrayEquals(Arrays.copyOf(data, HEAD), GzipFiles.readHead(file, HEAD));
    }

    /**
     * Checks that a short content gives fewer bytes.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void readHead_whenContentShorter_returnsAllContent() throws IOException {
        final var file = write("a.gz", gzip(new byte[]{1, 2, 3}));

        assertArrayEquals(new byte[]{1, 2, 3}, GzipFiles.readHead(file, HEAD));
    }

    /**
     * Checks that a file that is not gzip gives an empty head.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void readHead_whenNotGzip_returnsEmpty() throws IOException {
        final var file = write("a.txt", data());

        assertEquals(0, GzipFiles.readHead(file, HEAD).length);
    }

    /**
     * Checks that a missing file gives an empty head.
     */
    @Test
    void readHead_whenMissingFile_returnsEmpty() {
        assertEquals(0, GzipFiles.readHead(new File(dir, "missing.gz"), HEAD).length);
    }

    /**
     * Checks the round trip of a large file.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void decompress_whenValid_returnsOriginalContent() throws Exception {
        final var data = data();
        final var file = write("a.gz", gzip(data));

        final var result = GzipFiles.decompress(file, Long.MAX_VALUE);
        try {
            assertArrayEquals(data, Files.readAllBytes(result.toPath()));
        } finally {
            Files.deleteIfExists(result.toPath());
        }
    }

    /**
     * Checks that several concatenated members are decompressed.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void decompress_whenSeveralMembers_returnsConcatenation() throws Exception {
        final var first = new byte[]{1, 2, 3};
        final var second = new byte[]{4, 5};
        final var bytes = new ByteArrayOutputStream();
        bytes.write(gzip(first));
        bytes.write(gzip(second));
        final var file = write("a.gz", bytes.toByteArray());

        final var result = GzipFiles.decompress(file, Long.MAX_VALUE);
        try {
            assertArrayEquals(new byte[]{1, 2, 3, 4, 5}, Files.readAllBytes(result.toPath()));
        } finally {
            Files.deleteIfExists(result.toPath());
        }
    }

    /**
     * Checks that a truncated file is rejected.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void decompress_whenTruncated_throwsGeometryDataException() throws IOException {
        final var gz = gzip(data());
        final var file = write("a.gz", Arrays.copyOf(gz, gz.length / 2));

        assertThrows(GeometryDataException.class, () -> GzipFiles.decompress(file, Long.MAX_VALUE));
    }

    /**
     * Checks that a corrupted file is rejected.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void decompress_whenCorrupted_throwsGeometryDataException() throws IOException {
        final var gz = gzip(data());
        // damages the CRC-32 stored in the trailer
        gz[gz.length - 8] ^= CRC_DAMAGE;
        final var file = write("a.gz", gz);

        assertThrows(GeometryDataException.class, () -> GzipFiles.decompress(file, Long.MAX_VALUE));
    }

    /**
     * Checks that a file that is not gzip is rejected.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void decompress_whenNotGzip_throwsGeometryDataException() throws IOException {
        final var file = write("a.txt", data());

        assertThrows(GeometryDataException.class, () -> GzipFiles.decompress(file, Long.MAX_VALUE));
    }

    /**
     * Checks that a content larger than the limit is rejected.
     *
     * @throws IOException if the file cannot be written.
     */
    @Test
    void decompress_whenOverLimit_throwsGeometryDataException() throws IOException {
        final var file = write("a.gz", gzip(data()));

        assertThrows(GeometryDataException.class, () -> GzipFiles.decompress(file, SIZE - 1L));
    }

    /**
     * Checks that a content exactly at the limit is accepted.
     *
     * @throws Exception if anything fails.
     */
    @Test
    void decompress_whenAtLimit_returnsContent() throws Exception {
        final var file = write("a.gz", gzip(data()));

        final var result = GzipFiles.decompress(file, SIZE);
        try {
            assertEquals(SIZE, result.length());
        } finally {
            Files.deleteIfExists(result.toPath());
        }
    }

    /**
     * Generates deterministic test data.
     *
     * @return random bytes.
     */
    private static byte[] data() {
        final var data = new byte[SIZE];
        new Random(SEED).nextBytes(data);
        return data;
    }

    /**
     * Compresses data as a single gzip member.
     *
     * @param data data to compress.
     * @return gzip bytes.
     * @throws IOException if compression fails.
     */
    private static byte[] gzip(final byte[] data) throws IOException {
        final var bytes = new ByteArrayOutputStream();
        try (var out = new GZIPOutputStream(bytes)) {
            out.write(data);
        }
        return bytes.toByteArray();
    }

    /**
     * Writes bytes to a file in the temporary folder.
     *
     * @param name  file name.
     * @param bytes content.
     * @return the file.
     * @throws IOException if it cannot be written.
     */
    private File write(final String name, final byte[] bytes) throws IOException {
        final var file = new File(dir, name);
        Files.write(file.toPath(), bytes);
        return file;
    }
}
