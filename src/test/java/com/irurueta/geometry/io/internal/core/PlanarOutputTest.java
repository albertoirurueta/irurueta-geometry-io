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

import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests {@link PlanarOutput}.
 */
class PlanarOutputTest {

    /**
     * Byte written to the second array.
     */
    private static final int NINE = 9;

    /**
     * Name of the first array.
     */
    private static final String FIRST = "positions";

    /**
     * Name of the second array.
     */
    private static final String SECOND = "colors";

    /**
     * Number of bytes of the large array, more than one block.
     */
    private static final int LARGE = 150_000;

    /**
     * Checks that arrays written interleaved are copied separately.
     *
     * @throws IOException if anything fails.
     */
    @Test
    void copyTo_whenArraysInterleaved_copiesEachArray() throws IOException {
        try (var output = new PlanarOutput()) {
            output.stream(FIRST).write(1);
            output.stream(SECOND).write(NINE);
            output.stream(FIRST).write(2);

            final var a = new ByteArrayOutputStream();
            final var b = new ByteArrayOutputStream();
            output.copyTo(SECOND, b);
            output.copyTo(FIRST, a);

            assertArrayEquals(new byte[]{1, 2}, a.toByteArray());
            assertArrayEquals(new byte[]{9}, b.toByteArray());
        }
    }

    /**
     * Checks the length and the copy of a large array.
     *
     * @throws IOException if anything fails.
     */
    @Test
    void length_whenLargeArray_returnsBytesWritten() throws IOException {
        try (var output = new PlanarOutput()) {
            output.stream(FIRST).write(new byte[LARGE]);

            assertEquals(LARGE, output.length(FIRST));
            final var copy = new ByteArrayOutputStream();
            output.copyTo(FIRST, copy);
            assertEquals(LARGE, copy.size());
        }
    }

    /**
     * Checks that an array never written is empty.
     *
     * @throws IOException if anything fails.
     */
    @Test
    void length_whenNeverWritten_returnsZero() throws IOException {
        try (var output = new PlanarOutput()) {
            final var copy = new ByteArrayOutputStream();
            output.copyTo(FIRST, copy);

            assertEquals(0L, output.length(FIRST));
            assertEquals(0, copy.size());
        }
    }

    /**
     * Checks that an array cannot be written after being read.
     *
     * @throws IOException if anything fails.
     */
    @Test
    void stream_whenAlreadyFinished_throwsIOException() throws IOException {
        try (var output = new PlanarOutput()) {
            output.stream(FIRST).write(1);
            output.length(FIRST);

            assertThrows(IOException.class, () -> output.stream(FIRST));
        }
    }

    /**
     * Checks that closing deletes the temporary files.
     *
     * @throws IOException if anything fails.
     */
    @Test
    void close_whenCalled_deletesFiles() throws IOException {
        final var output = new PlanarOutput();
        output.stream(FIRST).write(1);
        output.stream(SECOND).write(1);
        output.length(SECOND);
        final var before = output.length(FIRST);
        output.close();

        assertEquals(1L, before);
        assertEquals(0L, output.length(FIRST));
    }
}
