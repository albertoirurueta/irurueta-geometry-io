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

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.zip.CRC32C;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link E57PagedOutput}.
 */
class E57PagedOutputTest {

    /**
     * Page size used by most tests.
     */
    private static final int PAGE_SIZE = 16;

    /**
     * Bytes of a page that are not CRC.
     */
    private static final int PAYLOAD = 12;

    /**
     * Size of the CRC.
     */
    private static final int CRC_SIZE = 4;

    /**
     * Number of bytes written across several pages.
     */
    private static final int LONG_LENGTH = 30;

    /**
     * Pages needed for the long write.
     */
    private static final int PAGES = 3;

    /**
     * Length of a slice written.
     */
    private static final int SLICE = 3;

    /**
     * Big page size.
     */
    private static final int BIG_PAGE = 1024;

    /**
     * Invalid page size, not a power of two.
     */
    private static final int BAD_PAGE_SIZE = 12;

    /**
     * Page size under the minimum.
     */
    private static final int SMALL_PAGE_SIZE = 4;

    /**
     * Bits of a byte.
     */
    private static final int BYTE_BITS = 8;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Checks that the constructor rejects a page size that is not a power of two.
     */
    @Test
    void constructor_whenPageSizeIsNotPowerOfTwo_throwsIllegalArgumentException() {
        final var out = new ByteArrayOutputStream();
        assertThrows(IllegalArgumentException.class, () -> new E57PagedOutput(out, BAD_PAGE_SIZE));
    }

    /**
     * Checks that the constructor rejects a page size under 8.
     */
    @Test
    void constructor_whenPageSizeIsTooSmall_throwsIllegalArgumentException() {
        final var out = new ByteArrayOutputStream();
        assertThrows(IllegalArgumentException.class, () -> new E57PagedOutput(out, SMALL_PAGE_SIZE));
    }

    /**
     * Checks that the CRC of each page is appended big endian and that the last page is padded with zeros.
     *
     * @throws IOException never.
     */
    @Test
    void write_whenSeveralPages_appendsCrcAndPadsLastPage() throws IOException {
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, PAGE_SIZE);
        final var data = new byte[LONG_LENGTH];
        for (var i = 0; i < data.length; i++) {
            data[i] = (byte) (i + 1);
        }

        paged.write(data);
        paged.finish();

        final var bytes = out.toByteArray();
        assertEquals(E57PagedOutput.physicalLength(LONG_LENGTH, PAGE_SIZE), bytes.length);
        assertEquals(PAGES * PAGE_SIZE, bytes.length);
        for (var page = 0; page < PAGES; page++) {
            final var crc = new CRC32C();
            crc.update(bytes, page * PAGE_SIZE, PAYLOAD);
            var stored = 0L;
            for (var i = 0; i < CRC_SIZE; i++) {
                stored = (stored << BYTE_BITS) | (bytes[page * PAGE_SIZE + PAYLOAD + i] & BYTE_MASK);
            }
            assertEquals(crc.getValue(), stored);
        }
        for (var i = LONG_LENGTH - 2 * PAYLOAD; i < PAYLOAD; i++) {
            assertEquals(0, bytes[2 * PAGE_SIZE + i]);
        }
        assertEquals(data[PAYLOAD], bytes[PAGE_SIZE]);
    }

    /**
     * Checks that a write with an offset only uses the requested bytes.
     *
     * @throws IOException never.
     */
    @Test
    void write_whenOffsetIsGiven_writesOnlyRequestedBytes() throws IOException {
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, PAGE_SIZE);

        paged.writeRange(new byte[]{9, 1, 2, 3, 9}, 1, SLICE);
        paged.finish();

        final var bytes = out.toByteArray();
        assertArrayEquals(new byte[]{1, 2, 3, 0}, Arrays.copyOf(bytes, SLICE + 1));
        assertEquals(SLICE, paged.getLogicalPosition());
    }

    /**
     * Checks the logical and physical positions at page limits.
     *
     * @throws IOException never.
     */
    @Test
    void getPhysicalPosition_whenPageIsCompleted_includesCrc() throws IOException {
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, PAGE_SIZE);

        paged.write(new byte[PAYLOAD - 1]);
        assertEquals(PAYLOAD - 1, paged.getLogicalPosition());
        assertEquals(PAYLOAD - 1, paged.getPhysicalPosition());

        paged.write(new byte[1]);
        assertEquals(PAYLOAD, paged.getLogicalPosition());
        assertEquals(PAGE_SIZE, paged.getPhysicalPosition());

        paged.write(new byte[1]);
        assertEquals(PAYLOAD + 1, paged.getLogicalPosition());
        assertEquals(PAGE_SIZE + 1, paged.getPhysicalPosition());
    }

    /**
     * Checks that finishing an exact multiple of the payload does not add a page.
     *
     * @throws IOException never.
     */
    @Test
    void finish_whenPageIsFull_addsNoPage() throws IOException {
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, PAGE_SIZE);

        paged.write(new byte[PAYLOAD]);
        paged.finish();

        assertEquals(PAGE_SIZE, out.size());
    }

    /**
     * Checks that finishing without data writes nothing.
     *
     * @throws IOException never.
     */
    @Test
    void finish_whenNothingWritten_writesNothing() throws IOException {
        final var out = new ByteArrayOutputStream();
        final var paged = new E57PagedOutput(out, PAGE_SIZE);

        paged.finish();

        assertEquals(0, out.size());
    }

    /**
     * Checks the physical length of several logical lengths.
     */
    @Test
    void physicalLength_whenLengthsAtPageLimits_returnsWholePages() {
        assertEquals(0, E57PagedOutput.physicalLength(0, PAGE_SIZE));
        assertEquals(PAGE_SIZE, E57PagedOutput.physicalLength(1, PAGE_SIZE));
        assertEquals(PAGE_SIZE, E57PagedOutput.physicalLength(PAYLOAD, PAGE_SIZE));
        assertEquals(2L * PAGE_SIZE, E57PagedOutput.physicalLength(PAYLOAD + 1, PAGE_SIZE));
    }

    /**
     * Checks the physical length of a logical length over 2 GB.
     */
    @Test
    void physicalLength_whenLengthIsOver2Gb_returnsLongValue() {
        final var logical = 3L * 1024 * 1024 * 1024 - 1;
        final var physical = E57PagedOutput.physicalLength(logical, BIG_PAGE);

        assertEquals(0, physical % BIG_PAGE);
        assertTrue(physical > logical);
        assertTrue(physical > Integer.MAX_VALUE);
    }
}
