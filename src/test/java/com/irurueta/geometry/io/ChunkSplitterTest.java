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

import com.irurueta.geometry.io.ChunkSplitter.StoredArray;
import com.irurueta.geometry.io.ChunkSplitter.StoredChunk;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Tests {@link ChunkSplitter}.
 */
class ChunkSplitterTest {

    /**
     * Number of vertices of the stored chunks.
     */
    private static final int VERTEX_COUNT = 4;

    /**
     * Number of values of a position.
     */
    private static final int XYZ = 3;

    /**
     * Number of indices of the stored chunks of triangles.
     */
    private static final int INDEX_COUNT = 6;

    /**
     * Limit of vertices that can hold a triangle.
     */
    private static final int TRIANGLE_LIMIT = 3;

    /**
     * Limit of vertices that cannot hold a triangle.
     */
    private static final int BELOW_TRIANGLE_LIMIT = 2;

    /**
     * Number of indices that is not a multiple of three.
     */
    private static final int ODD_INDEX_COUNT = 4;

    /**
     * X coordinate of the first vertex of the second chunk, which is the third stored vertex.
     */
    private static final float SECOND_FIRST_X = 6.0f;

    /**
     * Number of vertices of the stored chunk whose triangle has distant vertices.
     */
    private static final int DISTANT_VERTEX_COUNT = 10001;

    /**
     * Stored indices of the triangle with distant vertices.
     */
    private static final int[] DISTANT_INDICES = {10000, 0, 5000};

    /**
     * Folder where files are created.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks that a stored chunk without positions cannot be split.
     */
    @Test
    void constructor_whenNoPositions_throwsLoaderException() {
        final var reader = mock(AbstractFileReaderAndWriter.class);
        final var stored = storedChunk(null, null, 0);

        assertThrows(LoaderException.class, () -> new ChunkSplitter(reader, stored, TRIANGLE_LIMIT));
    }

    /**
     * Checks that a stored chunk whose number of indices is not a multiple of three cannot be split.
     */
    @Test
    void constructor_whenIndexCountIsNotMultipleOfThree_throwsLoaderException() {
        final var reader = mock(AbstractFileReaderAndWriter.class);
        final var stored = storedChunk(positions(), indices(1, Byte.BYTES), ODD_INDEX_COUNT);

        assertThrows(LoaderException.class, () -> new ChunkSplitter(reader, stored, TRIANGLE_LIMIT));
    }

    /**
     * Checks that a limit that cannot hold a triangle is rejected.
     */
    @Test
    void constructor_whenLimitCannotHoldTriangle_throwsLoaderException() {
        final var reader = mock(AbstractFileReaderAndWriter.class);
        final var stored = storedChunk(positions(), indices(1, Byte.BYTES), INDEX_COUNT);

        assertThrows(LoaderException.class, () -> new ChunkSplitter(reader, stored, BELOW_TRIANGLE_LIMIT));
    }

    /**
     * Checks that the end of the file while reading is reported as a corrupted file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileEndsEarly_throwsLoaderException() throws Exception {
        final var reader = mock(AbstractFileReaderAndWriter.class);
        doReturn(-1).when(reader).read(any(byte[].class), anyInt(), anyInt());
        final var splitter = new ChunkSplitter(reader, storedChunk(positions(), null, 0), TRIANGLE_LIMIT);

        assertTrue(splitter.hasNext());
        assertThrows(LoaderException.class, splitter::next);
    }

    /**
     * Checks that the end of the file while reading indices is reported as a corrupted file.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenFileEndsWhileReadingIndices_throwsLoaderException() throws Exception {
        final var reader = mock(AbstractFileReaderAndWriter.class);
        doReturn(-1).when(reader).read(any(byte[].class), anyInt(), anyInt());
        final var splitter = new ChunkSplitter(reader, storedChunk(positions(), indices(1, Byte.BYTES), INDEX_COUNT),
                TRIANGLE_LIMIT);

        assertThrows(LoaderException.class, splitter::next);
    }

    /**
     * Checks that 8-bit indices are split.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenIndicesAre8Bit_returnsChunksWithTriangles() throws Exception {
        final var file = writeFile();
        try (final var reader = new FileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var splitter = new ChunkSplitter(reader, storedChunk(positions(), indices(1, Byte.BYTES),
                    INDEX_COUNT), TRIANGLE_LIMIT);

            final var first = splitter.next();
            assertTrue(splitter.hasNext());
            final var second = splitter.next();

            assertFalse(splitter.hasNext());
            assertArrayEquals(new int[]{0, 1, 2}, first.getIndicesData());
            assertArrayEquals(new int[]{0, 1, 2}, second.getIndicesData());
            assertEquals(XYZ * XYZ, first.getVerticesCoordinatesData().length);
            assertEquals(XYZ * XYZ, second.getVerticesCoordinatesData().length);
            assertEquals(SECOND_FIRST_X, second.getVerticesCoordinatesData()[0]);
        }
    }

    /**
     * Checks that only the needed vertices are read when they are far from each other, so that the time to split a
     * chunk whose triangles are in any order does not depend on the size of the stored chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void next_whenVerticesAreDistant_readsOnlyNeededBytes() throws Exception {
        final var positionsSize = DISTANT_VERTEX_COUNT * XYZ * Float.BYTES;
        final var indicesSize = DISTANT_INDICES.length * Integer.BYTES;
        final var buffer = ByteBuffer.allocate(positionsSize + indicesSize).order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < DISTANT_VERTEX_COUNT * XYZ; i++) {
            buffer.putFloat(i);
        }
        final var expected = new float[DISTANT_INDICES.length * XYZ];
        for (var i = 0; i < DISTANT_INDICES.length; i++) {
            buffer.putInt(DISTANT_INDICES[i]);
            for (var c = 0; c < XYZ; c++) {
                expected[i * XYZ + c] = (float) DISTANT_INDICES[i] * XYZ + c;
            }
        }
        final var file = tempDir.resolve("distant.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        final var stored = new StoredChunk(null, null, DISTANT_VERTEX_COUNT, DISTANT_INDICES.length,
                ChunkSplitter.TRIANGLE_SIZE, ByteOrder.LITTLE_ENDIAN,
                new StoredArray(0, Float.BYTES, XYZ, DISTANT_VERTEX_COUNT * XYZ), null,
                new StoredArray(positionsSize, Integer.BYTES, 1, DISTANT_INDICES.length), null, null);

        try (final var reader = spy(new FileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY))) {
            final var chunk = new ChunkSplitter(reader, stored, TRIANGLE_LIMIT).next();

            assertArrayEquals(expected, chunk.getVerticesCoordinatesData());
            final var lengths = ArgumentCaptor.forClass(Integer.class);
            verify(reader, atLeastOnce()).read(any(byte[].class), anyInt(), lengths.capture());
            assertEquals(indicesSize + expected.length * Float.BYTES,
                    lengths.getAllValues().stream().mapToInt(Integer::intValue).sum());
        }
    }

    /**
     * Creates the file with the data of the stored chunks: four vertices and then six 8-bit indices.
     *
     * @return created file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile() throws IOException {
        final var buffer = ByteBuffer.allocate(VERTEX_COUNT * XYZ * Float.BYTES + INDEX_COUNT)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (var i = 0; i < VERTEX_COUNT * XYZ; i++) {
            buffer.putFloat(i);
        }
        for (final var index : new byte[]{0, 1, 2, 2, 3, 0}) {
            buffer.put(index);
        }
        final var file = tempDir.resolve("data.bin").toFile();
        Files.write(file.toPath(), buffer.array());
        return file;
    }

    /**
     * Creates the description of the positions of the stored chunks.
     *
     * @return description of the positions.
     */
    private static StoredArray positions() {
        return new StoredArray(0, Float.BYTES, XYZ, VERTEX_COUNT * XYZ);
    }

    /**
     * Creates the description of the indices of the stored chunks.
     *
     * @param components    number of components of an index.
     * @param componentSize size of an index in bytes.
     * @return description of the indices.
     */
    private static StoredArray indices(final int components, final int componentSize) {
        return new StoredArray((long) VERTEX_COUNT * XYZ * Float.BYTES, componentSize, components, INDEX_COUNT);
    }

    /**
     * Creates the description of a stored chunk.
     *
     * @param positions  positions, or null.
     * @param indices    indices, or null.
     * @param indexCount number of indices.
     * @return description of the stored chunk.
     */
    private static StoredChunk storedChunk(
            final StoredArray positions, final StoredArray indices, final long indexCount) {
        return new StoredChunk(null, null, VERTEX_COUNT, indexCount, ChunkSplitter.TRIANGLE_SIZE,
                ByteOrder.LITTLE_ENDIAN, positions, null, indices, null, null);
    }
}
