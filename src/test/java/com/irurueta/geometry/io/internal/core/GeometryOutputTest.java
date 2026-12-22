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
package com.irurueta.geometry.io.internal.core;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * Tests {@link GeometryOutput}.
 */
class GeometryOutputTest {

    /**
     * Name of the test file.
     */
    private static final String FILE_NAME = "mesh.obj";

    /**
     * Bytes written by the tests.
     */
    private static final byte[] DATA = {1, 2, 3, 4, 5};

    /**
     * Verifies that a null file is rejected.
     */
    @Test
    void constructor_whenFileIsNull_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> new GeometryOutput((File) null));
    }

    /**
     * Verifies that a null stream is rejected.
     */
    @Test
    void constructor_whenStreamIsNull_throwsNullPointerException() {
        assertThrows(NullPointerException.class, () -> new GeometryOutput((OutputStream) null));
    }

    /**
     * Verifies the properties of a file output.
     *
     * @param dir temporary folder.
     */
    @Test
    void getFolder_whenFile_returnsFolderOfFile(@TempDir final File dir) {
        final var file = new File(dir, FILE_NAME);
        final var output = new GeometryOutput(file);

        assertTrue(output.isFile());
        assertEquals(file, output.getFile());
        assertEquals(dir.getAbsoluteFile(), output.getFolder());
    }

    /**
     * Verifies the properties of a stream output.
     */
    @Test
    void getFolder_whenStream_returnsNull() {
        final var output = new GeometryOutput(new ByteArrayOutputStream());

        assertFalse(output.isFile());
        assertNull(output.getFile());
        assertNull(output.getFolder());
    }

    /**
     * Verifies that a file is written and closed.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void open_whenFile_writesDataOnClose(@TempDir final File dir) throws IOException {
        final var file = new File(dir, FILE_NAME);

        try (var out = new GeometryOutput(file).open()) {
            out.write(DATA);
        }

        assertArrayEquals(DATA, Files.readAllBytes(file.toPath()));
    }

    /**
     * Verifies that closing the stream of the caller flushes it without closing it.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void open_whenStream_flushesButDoesNotCloseOnClose() throws IOException {
        final var stream = spy(new ByteArrayOutputStream());
        final var out = new GeometryOutput(stream).open();

        out.write(DATA);
        assertEquals(0, stream.size());
        out.close();

        assertArrayEquals(DATA, stream.toByteArray());
        verify(stream).flush();
        verify(stream, never()).close();
    }
}
