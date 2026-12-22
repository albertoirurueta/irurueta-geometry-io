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
package com.irurueta.geometry.io.internal.e57;

import java.io.IOException;
import java.io.OutputStream;
import java.util.Arrays;
import java.util.zip.CRC32C;

/**
 * Writes logical bytes as E57 pages: after each {@code pageSize - 4} bytes the CRC-32C of the page is added (big
 * endian), and {@link #finish()} pads the last page with zeros. The stream is not closed by this class.
 */
public final class E57PagedOutput {

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Bits in a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Destination.
     */
    private final OutputStream out;

    /**
     * Page size in bytes, CRC included.
     */
    private final int pageSize;

    /**
     * Buffer of the page being written.
     */
    private final byte[] page;

    /**
     * Number of bytes of the page buffer already used.
     */
    private int used;

    /**
     * Number of logical bytes written.
     */
    private long logicalPosition;

    /**
     * Number of pages completed.
     */
    private long pages;

    /**
     * Constructor.
     *
     * @param out      destination.
     * @param pageSize page size in bytes, CRC included.
     * @throws IllegalArgumentException if the page size is not a power of two of at least 8.
     */
    public E57PagedOutput(final OutputStream out, final int pageSize) {
        if (pageSize < E57Format.MIN_PAGE_SIZE || Integer.bitCount(pageSize) != 1) {
            throw new IllegalArgumentException("Invalid E57 page size " + pageSize);
        }
        this.out = out;
        this.pageSize = pageSize;
        page = new byte[pageSize];
    }

    /**
     * Gets the physical length of the file needed to hold some logical bytes.
     *
     * @param logicalLength number of logical bytes.
     * @param pageSize      page size in bytes, CRC included.
     * @return physical length, a multiple of the page size.
     */
    public static long physicalLength(final long logicalLength, final int pageSize) {
        final long payload = pageSize - E57Format.CRC_LENGTH;
        return (logicalLength + payload - 1) / payload * pageSize;
    }

    /**
     * Writes logical bytes.
     *
     * @param b source.
     * @throws IOException if an I/O error occurs.
     */
    public void write(final byte[] b) throws IOException {
        writeRange(b, 0, b.length);
    }

    /**
     * Pads the current page with zeros and writes it, if it has data.
     *
     * @throws IOException if an I/O error occurs.
     */
    public void finish() throws IOException {
        if (used == 0) {
            return;
        }
        final var payload = pageSize - E57Format.CRC_LENGTH;
        Arrays.fill(page, used, payload, (byte) 0);
        used = payload;
        flushPage();
    }

    /**
     * Gets the number of logical bytes written.
     *
     * @return logical position.
     */
    long getLogicalPosition() {
        return logicalPosition;
    }

    /**
     * Gets the physical position of the next byte, which is where it will be in the file.
     *
     * @return physical position.
     */
    long getPhysicalPosition() {
        return pages * pageSize + used;
    }

    /**
     * Writes logical bytes.
     *
     * @param b   source.
     * @param off offset in the source.
     * @param len number of bytes.
     * @throws IOException if an I/O error occurs.
     */
    void writeRange(final byte[] b, final int off, final int len) throws IOException {
        final var payload = pageSize - E57Format.CRC_LENGTH;
        var offset = off;
        var remaining = len;
        while (remaining > 0) {
            final var count = Math.min(remaining, payload - used);
            System.arraycopy(b, offset, page, used, count);
            used += count;
            offset += count;
            remaining -= count;
            logicalPosition += count;
            if (used == payload) {
                flushPage();
            }
        }
    }

    /**
     * Adds the CRC to the page buffer and writes it.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void flushPage() throws IOException {
        final var payload = pageSize - E57Format.CRC_LENGTH;
        final var crc = new CRC32C();
        crc.update(page, 0, payload);
        final var value = crc.getValue();
        for (var i = 0; i < E57Format.CRC_LENGTH; i++) {
            page[payload + i] = (byte) ((value >>> (BYTE_BITS * (E57Format.CRC_LENGTH - 1 - i))) & BYTE_MASK);
        }
        out.write(page, 0, pageSize);
        pages++;
        used = 0;
    }
}
