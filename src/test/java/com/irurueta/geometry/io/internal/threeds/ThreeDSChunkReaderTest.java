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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.FileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.ThreeDSChunk;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link ThreeDSChunkReader}, with both the memory mapped and the random access file accesses.
 */
class ThreeDSChunkReaderTest {

    /**
     * Identifier of the chunks written by the tests.
     */
    private static final int CHUNK_ID = 0x1234;

    /**
     * Number of content bytes of the chunks written by the tests.
     */
    private static final int CONTENT_LENGTH = 4;

    /**
     * Size of a chunk with {@link #CONTENT_LENGTH} bytes of content.
     */
    private static final int CHUNK_SIZE = ThreeDSChunkReader.HEADER_SIZE + CONTENT_LENGTH;

    /**
     * Size that is smaller than a header.
     */
    private static final int SMALL_SIZE = 5;

    /**
     * Size that goes beyond the parent.
     */
    private static final int HUGE_SIZE = 100;

    /**
     * Number of bytes of a header that is cut.
     */
    private static final int CUT_HEADER = 5;

    /**
     * Name used by the tests.
     */
    private static final String NAME = "cube";

    /**
     * Length of a name longer than the internal buffer.
     */
    private static final int LONG_NAME_LENGTH = 200;

    /**
     * Byte over 127 (e acute in ISO-8859-1).
     */
    private static final byte HIGH_BYTE = (byte) 0xE9;

    /**
     * Folder for the files of each test.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a valid child is read with its position and size, and the file access is left after the header.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readChild_whenValid_returnsChunk(final boolean mapped) throws IOException, GeometryDataException {
        final var file = write(ThreeDSTestFileBuilder.chunk(CHUNK_ID, new byte[CONTENT_LENGTH]));

        try (final var fileAccess = open(file, mapped)) {
            final var chunk = ThreeDSChunkReader.readChild(fileAccess, CHUNK_SIZE);

            assertEquals(CHUNK_ID, chunk.getChunkId());
            assertEquals(CHUNK_SIZE, chunk.getSize());
            assertEquals(0, chunk.getStartStreamPosition());
            assertEquals(CHUNK_SIZE, chunk.getEndStreamPosition());
            assertEquals(ThreeDSChunkReader.HEADER_SIZE, fileAccess.getPosition());
        }
    }

    /**
     * Checks that a size smaller than the header is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readChild_whenSizeIsUnderHeader_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var file = write(ThreeDSTestFileBuilder.chunk(CHUNK_ID, SMALL_SIZE, new byte[CONTENT_LENGTH]));

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readChild(fileAccess, CHUNK_SIZE));
        }
    }

    /**
     * Checks that a child that ends after its parent is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readChild_whenEndsAfterParent_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var file = write(ThreeDSTestFileBuilder.chunk(CHUNK_ID, HUGE_SIZE, new byte[CONTENT_LENGTH]));

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readChild(fileAccess, CHUNK_SIZE));
        }
    }

    /**
     * Checks that a header cut by the end of the parent is rejected, even if the file has more bytes.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readChild_whenHeaderIsCutByParent_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var file = write(ThreeDSTestFileBuilder.chunk(CHUNK_ID, new byte[CONTENT_LENGTH]));

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readChild(fileAccess, CUT_HEADER));
        }
    }

    /**
     * Checks that a zero-terminated name is read and the file access is left after the zero byte.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenZeroTerminated_returnsNameAndMovesAfterZero(final boolean mapped)
            throws IOException, GeometryDataException {
        final var bytes = ThreeDSTestFileBuilder.concat(ThreeDSTestFileBuilder.name(NAME), new byte[]{1});
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertEquals(NAME, ThreeDSChunkReader.readName(fileAccess, bytes.length));
            assertEquals(NAME.length() + 1, fileAccess.getPosition());
        }
    }

    /**
     * Checks that a name longer than the internal buffer is read completely.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenLongerThanBuffer_returnsWholeName(final boolean mapped)
            throws IOException, GeometryDataException {
        final var name = "a".repeat(LONG_NAME_LENGTH);
        final var bytes = ThreeDSTestFileBuilder.name(name);
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertEquals(name, ThreeDSChunkReader.readName(fileAccess, bytes.length));
            assertEquals(bytes.length, fileAccess.getPosition());
        }
    }

    /**
     * Checks that a name of the maximum length is read.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenMaximumLength_returnsWholeName(final boolean mapped) throws IOException, GeometryDataException {
        final var name = "a".repeat(ThreeDSChunkReader.MAX_NAME_LENGTH);
        final var bytes = ThreeDSTestFileBuilder.name(name);
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertEquals(name, ThreeDSChunkReader.readName(fileAccess, bytes.length));
        }
    }

    /**
     * Checks that a zero-terminated name much longer than the maximum is rejected before reading all of it.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenLongerThanMaximum_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var bytes = ThreeDSTestFileBuilder.name("a".repeat(2 * ThreeDSChunkReader.MAX_NAME_LENGTH));
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readName(fileAccess, bytes.length));
            assertTrue(fileAccess.getPosition() < bytes.length);
        }
    }

    /**
     * Checks that a name without zero byte is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenNoZeroByte_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var bytes = NAME.getBytes(StandardCharsets.ISO_8859_1);
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readName(fileAccess, bytes.length));
        }
    }

    /**
     * Checks that a zero byte after the end limit is not found.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenZeroIsAfterEnd_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var file = write(ThreeDSTestFileBuilder.name(NAME));

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readName(fileAccess, NAME.length()));
        }
    }

    /**
     * Checks that a name cut by the end of the file, with an end limit beyond it, is rejected.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenFileEndsBeforeEndLimit_throwsGeometryDataException(final boolean mapped) throws IOException {
        final var bytes = NAME.getBytes(StandardCharsets.ISO_8859_1);
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertThrows(GeometryDataException.class, () -> ThreeDSChunkReader.readName(fileAccess, HUGE_SIZE));
        }
    }

    /**
     * Checks that bytes over 127 are decoded as ISO-8859-1.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void readName_whenBytesOver127_decodesIso88591(final boolean mapped) throws IOException, GeometryDataException {
        final var bytes = new byte[]{'a', HIGH_BYTE, 0};
        final var file = write(bytes);

        try (final var fileAccess = open(file, mapped)) {
            assertEquals("a\u00e9", ThreeDSChunkReader.readName(fileAccess, bytes.length));
        }
    }

    /**
     * Checks that skip moves the file access to the end of the chunk.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void skip_whenCalled_movesToEndOfChunk(final boolean mapped) throws IOException {
        final var file = write(ThreeDSTestFileBuilder.chunk(CHUNK_ID, new byte[CONTENT_LENGTH]));

        try (final var fileAccess = open(file, mapped)) {
            final var chunk = ThreeDSChunk.load(fileAccess);

            ThreeDSChunkReader.skip(fileAccess, chunk);

            assertEquals(CHUNK_SIZE, fileAccess.getPosition());
        }
    }

    /**
     * Checks that require accepts exactly the bytes left in the chunk and rejects one more.
     *
     * @param mapped true to use the memory mapped file access.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is invalid.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void require_whenBytesLeftAreEnoughOrNot_acceptsOrThrows(final boolean mapped)
            throws IOException, GeometryDataException {
        final var file = write(ThreeDSTestFileBuilder.chunk(CHUNK_ID, new byte[CONTENT_LENGTH]));

        try (final var fileAccess = open(file, mapped)) {
            final var chunk = ThreeDSChunk.load(fileAccess);

            ThreeDSChunkReader.require(fileAccess, chunk, CONTENT_LENGTH);
            assertThrows(GeometryDataException.class,
                    () -> ThreeDSChunkReader.require(fileAccess, chunk, CONTENT_LENGTH + 1L));
        }
    }

    /**
     * Writes bytes into a new file of the temporary folder.
     *
     * @param bytes content of the file.
     * @return the file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final byte[] bytes) throws IOException {
        final var path = Files.createTempFile(tempDir, "chunk", ".3ds");
        Files.write(path, bytes);
        return path.toFile();
    }

    /**
     * Opens a file access.
     *
     * @param file   file to read.
     * @param mapped true to use the memory mapped file access, false for the random access file one.
     * @return the file access.
     * @throws IOException if an I/O error occurs.
     */
    private static AbstractFileAccess open(final File file, final boolean mapped)
            throws IOException {
        if (mapped) {
            return new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY);
        }
        return new FileAccess(file, FileChannel.MapMode.READ_ONLY);
    }
}
