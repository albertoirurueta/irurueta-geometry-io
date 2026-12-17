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
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link BinaryV3Writer}. The files it writes are checked through {@link MeshWriterBinaryTest}, so these
 * tests cover failures that cannot be caused with real files.
 */
class BinaryV3WriterTest {

    /**
     * Size in pixels of the texture.
     */
    private static final int TEXTURE_SIZE = 1;

    /**
     * Folder where files are created.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a file is never completed after a failed writing, even if the failure is ignored and the file can be
     * written again.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void finish_whenPreviousWritingFailed_throwsIOExceptionAndDoesNotWriteHeader() throws IOException {
        final var channel = mock(FileChannel.class);
        doThrow(new IOException()).when(channel).write(any(ByteBuffer.class));
        final var image = Files.write(tempDir.resolve("image.jpg"), new byte[]{1}).toFile();
        final var writer = new BinaryV3Writer(channel, ByteOrder.LITTLE_ENDIAN, false);
        assertThrows(IOException.class, () -> writer.writeTexture(1, TEXTURE_SIZE, TEXTURE_SIZE, image));
        reset(channel);

        assertThrows(IOException.class, writer::finish);

        verify(channel, never()).write(any(ByteBuffer.class), anyLong());
    }
}
