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

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link BinaryV3Reader}. The behaviour with real files is also checked through
 * {@link LoaderBinaryTest}, so these tests cover the cases that {@link LoaderBinary} filters before using the
 * reader.
 */
class BinaryV3ReaderTest {

    /**
     * Length declared to a reader over a mocked file.
     */
    private static final long MOCKED_FILE_LENGTH = 1000L;

    /**
     * Folder where generated files are stored.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a header without the magic bytes is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readHeader_whenMagicIsWrong_throwsLoaderException() throws Exception {
        final var content = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();
        content[0] = 0;
        final var file = Files.write(tempDir.resolve("magic.bin"), content).toFile();

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var reader = new BinaryV3Reader(fileReader, file.length(), progress -> { });

            assertThrows(LoaderException.class, reader::readHeader);
        }
    }

    /**
     * Checks that a reader that cannot provide more bytes makes the reading fail.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void readHeader_whenReaderProvidesNoBytes_throwsLoaderException() throws IOException {
        final var fileReader = mock(AbstractFileReaderAndWriter.class);
        final var reader = new BinaryV3Reader(fileReader, MOCKED_FILE_LENGTH, progress -> { });

        assertThrows(LoaderException.class, reader::readHeader);
    }

    /**
     * Checks that the number of chunks is available after reading the header.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void getChunkCount_whenHeaderIsRead_returnsNumberOfChunks() throws Exception {
        final var content = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();
        final var file = Files.write(tempDir.resolve("chunks.bin"), content).toFile();

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var reader = new BinaryV3Reader(fileReader, file.length(), progress -> { });
            reader.readHeader();

            assertEquals(2, reader.getChunkCount());
        }
    }
}
