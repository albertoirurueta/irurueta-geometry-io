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
import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.zip.GZIPInputStream;

/**
 * Utilities to handle gzip compressed files (one or several concatenated members) without loading them in memory:
 * detection of the gzip signature, reading of the first decompressed bytes and decompression to a temporary file in
 * blocks.
 */
public final class GzipFiles {

    /**
     * Mask to read a byte as unsigned.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * First byte of the gzip signature.
     */
    private static final int MAGIC_1 = 0x1F;

    /**
     * Second byte of the gzip signature.
     */
    private static final int MAGIC_2 = 0x8B;

    /**
     * Size of the blocks used to copy data.
     */
    private static final int BLOCK_SIZE = 64 * 1024;

    /**
     * Prefix of the temporary files.
     */
    private static final String PREFIX = "gzip-";

    /**
     * Suffix of the temporary files.
     */
    private static final String SUFFIX = ".tmp";

    /**
     * Constructor to prevent instantiation.
     */
    private GzipFiles() {
    }

    /**
     * Indicates whether the given first bytes of a file start with the gzip signature.
     *
     * @param head first bytes of a file.
     * @return true if it is gzip data, false otherwise (also when there are fewer than 2 bytes).
     */
    public static boolean isGzip(final byte[] head) {
        return head != null && head.length >= 2
                && (head[0] & BYTE_MASK) == MAGIC_1 && (head[1] & BYTE_MASK) == MAGIC_2;
    }

    /**
     * Reads the first bytes of the decompressed content of a file.
     *
     * @param file      gzip file.
     * @param maxLength maximum number of bytes to read.
     * @return decompressed bytes (fewer than requested if the content is shorter), or an empty array when the file
     * cannot be read, is not gzip or is not valid.
     */
    public static byte[] readHead(final File file, final int maxLength) {
        try (var in = new GZIPInputStream(new FileInputStream(file), BLOCK_SIZE)) {
            final var buffer = new byte[Math.max(maxLength, 0)];
            var total = 0;
            while (total < buffer.length) {
                final var n = in.read(buffer, total, buffer.length - total);
                if (n < 0) {
                    break;
                }
                total += n;
            }
            return total == buffer.length ? buffer : Arrays.copyOf(buffer, total);
        } catch (final IOException e) {
            return new byte[0];
        }
    }

    /**
     * Decompresses a gzip file into a new temporary file, in blocks. The caller must delete the result.
     *
     * @param file     gzip file.
     * @param maxBytes maximum number of decompressed bytes allowed.
     * @return temporary file with the decompressed content.
     * @throws GeometryDataException if the file is not gzip, is truncated or corrupted, exceeds the limit or cannot be
     *                         read or written.
     */
    public static File decompress(final File file, final long maxBytes) throws GeometryDataException {
        File result = null;
        var success = false;
        try (InputStream in = new GZIPInputStream(new BufferedInputStream(new FileInputStream(file), BLOCK_SIZE),
                BLOCK_SIZE)) {
            result = Files.createTempFile(PREFIX, SUFFIX).toFile();
            try (OutputStream out = new FileOutputStream(result)) {
                final var buffer = new byte[BLOCK_SIZE];
                var total = 0L;
                int n;
                while ((n = in.read(buffer)) >= 0) {
                    total += n;
                    if (total > maxBytes) {
                        throw new GeometryDataException("Decompressed size exceeds the limit of " + maxBytes
                                + " bytes");
                    }
                    out.write(buffer, 0, n);
                }
            }
            success = true;
            return result;
        } catch (final IOException e) {
            throw new GeometryDataException("Invalid, truncated or corrupted gzip file", e);
        } finally {
            if (!success && result != null) {
                deleteQuietly(result);
            }
        }
    }

    /**
     * Deletes a file, ignoring any failure so that the original error is the one reported.
     *
     * @param file file to be deleted.
     * @return true if the file was deleted, false if it did not exist or could not be deleted.
     */
    private static boolean deleteQuietly(final File file) {
        try {
            return Files.deleteIfExists(file.toPath());
        } catch (final IOException e) {
            return false;
        }
    }
}
