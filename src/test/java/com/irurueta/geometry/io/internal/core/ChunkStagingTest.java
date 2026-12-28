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
import com.irurueta.geometry.io.internal.binary.BinaryV3Decoder;
import java.io.IOException;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link ChunkStaging}.
 */
class ChunkStagingTest {

    /**
     * Number of values written by the tests that need more than one block.
     */
    private static final int MANY_VALUES = 40_000;

    /**
     * Mask of an unsigned byte.
     */
    private static final int MASK = 0xFF;

    /**
     * Maximum value of an unsigned short.
     */
    private static final int SHORT_MAX = 0xFFFF;

    /**
     * Value used to fill arrays.
     */
    private static final float FLOAT_VALUE = 1.5f;

    /**
     * Checks that the block grows up to its maximum size, can be released while writing, and is released when the
     * writing ends.
     *
     * @throws Exception if something fails.
     */
    @Test
    void releaseBuffer_whenWriting_keepsTheValues() throws Exception {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            assertEquals(0, staging.bufferLength());
            staging.putInt(0);
            assertEquals(ChunkStaging.INITIAL_BUFFER_SIZE, staging.bufferLength());
            for (var i = 1; i < MANY_VALUES; i++) {
                staging.putInt(i);
            }
            assertEquals(BinaryV3Decoder.BUFFER_SIZE, staging.bufferLength());
            staging.releaseBuffer();
            staging.releaseBuffer();
            assertEquals(0, staging.bufferLength());
            staging.putInt(MANY_VALUES);
            staging.end();
            assertEquals(0, staging.bufferLength());
            staging.openFileAccess();

            final var values = staging.readInts(0, Integer.BYTES, MANY_VALUES + 1);
            for (var i = 0; i <= MANY_VALUES; i++) {
                assertEquals(i, values[i]);
            }
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that the file does not exist until writing starts.
     */
    @Test
    void getPath_whenNothingWritten_returnsNull() {
        final var staging = new ChunkStaging();

        assertNull(staging.getPath());
        staging.close();
        assertNull(staging.getPath());
    }

    /**
     * Checks that floats, integers of every size and bytes are read back, also across several blocks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void read_whenValuesWritten_returnsSameValues() throws Exception {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            final var floatsOffset = staging.position();
            for (var i = 0; i < MANY_VALUES; i++) {
                staging.putFloat(i + FLOAT_VALUE);
            }
            final var intsOffset = staging.position();
            for (var i = 0; i < MANY_VALUES; i++) {
                staging.putInt(i);
            }
            final var bytesOffset = staging.position();
            for (var i = 0; i < MANY_VALUES; i++) {
                staging.putByte(i);
            }
            final var shortsOffset = staging.position();
            staging.write(new byte[]{1, 0, (byte) MASK, (byte) MASK}, Integer.BYTES);
            final var singlesOffset = staging.position();
            staging.write(new byte[]{(byte) MASK, 2}, 2);
            assertEquals(shortsOffset + 6, staging.position());
            staging.end();
            staging.end();

            assertNotNull(staging.getPath());
            assertTrue(Files.exists(staging.getPath()));
            assertNotNull(staging.openFileAccess());

            final var floats = staging.readFloats(floatsOffset, MANY_VALUES);
            final var ints = staging.readInts(intsOffset, Integer.BYTES, MANY_VALUES);
            final var bytes = staging.readBytes(bytesOffset, MANY_VALUES);
            for (var i = 0; i < MANY_VALUES; i++) {
                assertEquals(i + FLOAT_VALUE, floats[i]);
                assertEquals(i, ints[i]);
                assertEquals(i & MASK, bytes[i]);
            }
            assertArrayEquals(new int[]{1, SHORT_MAX}, staging.readInts(shortsOffset, Short.BYTES, 2));
            assertArrayEquals(new int[]{MASK, 2}, staging.readInts(singlesOffset, Byte.BYTES, 2));
            assertArrayEquals(new int[0], staging.readInts(0, Integer.BYTES, 0));
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that reading past the end of the file is reported.
     *
     * @throws Exception if something fails.
     */
    @Test
    void readFloats_whenFileIsShorter_throwsGeometryDataException() throws Exception {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            staging.putFloat(FLOAT_VALUE);
            staging.end();
            staging.openFileAccess();

            assertThrows(GeometryDataException.class, () -> staging.readFloats(0, 2));
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that the file is reused by the next writing, which starts from the beginning.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void begin_whenCalledAgain_reusesFileAndStartsFromTheBeginning() throws IOException {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            staging.putInt(1);
            staging.putInt(2);
            staging.end();
            final var path = staging.getPath();
            staging.openFileAccess();

            staging.begin();
            assertEquals(0, staging.position());
            staging.putInt(1);
            staging.end();

            assertEquals(path, staging.getPath());
            assertEquals(Integer.BYTES, Files.size(path));
        } finally {
            staging.close();
        }
    }

    /**
     * Checks that closing deletes the file, can be repeated and does not prevent a new writing.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void close_whenWriting_deletesFileAndCanBeUsedAgain() throws IOException {
        final var staging = new ChunkStaging();
        staging.begin();
        staging.putByte(1);
        final var path = staging.getPath();
        assertTrue(Files.exists(path));

        staging.close();
        staging.close();
        assertFalse(Files.exists(path));
        assertNull(staging.getPath());

        staging.begin();
        staging.end();
        assertNotNull(staging.getPath());
        staging.closeFileAccess();
        staging.close();
    }

    /**
     * Checks that shorts of 2 bytes are read back as unsigned values, also across several blocks.
     *
     * @throws Exception if something fails.
     */
    @Test
    void putShort_whenManyValuesWritten_returnsSameUnsignedValues() throws Exception {
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            for (var i = 0; i < MANY_VALUES; i++) {
                staging.putShort(SHORT_MAX - i);
            }
            assertEquals((long) MANY_VALUES * Short.BYTES, staging.position());
            staging.end();
            staging.openFileAccess();

            final var values = staging.readInts(0, Short.BYTES, MANY_VALUES);
            for (var i = 0; i < MANY_VALUES; i++) {
                assertEquals(SHORT_MAX - i, values[i]);
            }
        } finally {
            staging.close();
        }
    }
}
