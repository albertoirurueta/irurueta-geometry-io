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
package com.irurueta.geometry.io.internal.binary;

import com.irurueta.geometry.io.AbstractFileReaderAndWriter;
import com.irurueta.geometry.io.BinaryLoader;
import com.irurueta.geometry.io.BinaryLoaderTest;
import com.irurueta.geometry.io.LoaderException;
import com.irurueta.geometry.io.MappedFileReaderAndWriter;
import com.irurueta.geometry.io.PrimitiveType;
import java.io.File;
import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link BinaryV3Decoder}. The behaviour with real files is also checked through
 * {@link BinaryLoaderTest}, so these tests cover the cases that {@link BinaryLoader} filters before using the
 * decoder.
 */
class BinaryV3DecoderTest {

    /**
     * Length declared to a decoder over a mocked file.
     */
    private static final long MOCKED_FILE_LENGTH = 1000L;

    /**
     * Positions of the vertices of the chunks of the tests.
     */
    private static final float[] POSITIONS = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f};

    /**
     * Second texture coordinates of the chunks of the tests.
     */
    private static final float[] SECOND_UVS = {0.0f, 0.5f, 1.0f, 0.5f, 0.25f, 0.75f};

    /**
     * Float colours of the chunks of the tests.
     */
    private static final float[] FLOAT_COLORS = {1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f};

    /**
     * Values of the extra attribute of the chunks of the tests.
     */
    private static final float[] CONFIDENCE_VALUES = {0.5f, 0.25f, 0.125f};

    /**
     * Transform of the chunks of the tests, in column-major order.
     */
    private static final double[] TRANSFORM = {1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0, 0.0,
            0.0, 0.0, 1.0};

    /**
     * Name of the chunks of the tests.
     */
    private static final String NAME = "chunk";

    /**
     * Name of the extra attribute of the chunks of the tests.
     */
    private static final String ATTRIBUTE_NAME = "confidence";

    /**
     * Number of vertices of the chunks of the tests.
     */
    private static final int VERTEX_COUNT = 3;

    /**
     * Number of values of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of values of a position.
     */
    private static final int XYZ = 3;

    /**
     * Value of a primitive type that does not exist.
     */
    private static final int UNKNOWN_PRIMITIVE = 2;

    /**
     * Component type of the floats.
     */
    private static final int TYPE_F32 = 5126;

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
            final var decoder = new BinaryV3Decoder(fileReader, file.length(), progress -> { });

            assertThrows(LoaderException.class, decoder::readHeader);
        }
    }

    /**
     * Checks that a decoder that cannot provide more bytes makes the reading fail.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void readHeader_whenReaderProvidesNoBytes_throwsLoaderException() throws IOException {
        final var fileReader = mock(AbstractFileReaderAndWriter.class);
        final var decoder = new BinaryV3Decoder(fileReader, MOCKED_FILE_LENGTH, progress -> { });

        assertThrows(LoaderException.class, decoder::readHeader);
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
            final var decoder = new BinaryV3Decoder(fileReader, file.length(), progress -> { });
            decoder.readHeader();

            assertEquals(2, decoder.getChunkCount());
        }
    }

    /**
     * Checks that the description of a chunk of lines has its type, name, transform, second texture coordinates,
     * float colours and extra attributes, in either byte order.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readStoredChunk_whenChunkHasNewFields_returnsDescriptionWithThem(final boolean bigEndian) throws Exception {
        final var file = writeFile(newFieldsChunk(), bigEndian);

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileReader, file);

            final var stored = decoder.readStoredChunk(0);

            assertEquals(PrimitiveType.LINES, stored.primitiveType());
            assertEquals(NAME, stored.name());
            assertNotNull(stored.transform());
            assertEquals(UV, stored.secondTexCoords().components());
            assertEquals(VERTEX_COUNT * UV, stored.secondTexCoords().length());
            assertEquals(XYZ, stored.floatColors().components());
            assertEquals(1, stored.extras().size());
            assertEquals(ATTRIBUTE_NAME, stored.extras().getFirst().name());
            assertEquals(VERTEX_COUNT, stored.extras().getFirst().array().length());
        }
    }

    /**
     * Checks that a chunk of lines is read with its type, name, transform and new arrays, in either byte order.
     *
     * @param bigEndian true to write the file in big-endian order.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void readChunk_whenChunkHasNewFields_returnsChunkWithThem(final boolean bigEndian) throws Exception {
        final var file = writeFile(newFieldsChunk(), bigEndian);

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileReader, file);

            final var chunk = decoder.readChunk(0);

            assertEquals(PrimitiveType.LINES, chunk.getPrimitiveType());
            assertEquals(NAME, chunk.getName());
            assertNotNull(chunk.getTransform());
            assertArrayEquals(SECOND_UVS, chunk.getSecondTextureCoordinatesData());
            assertArrayEquals(FLOAT_COLORS, chunk.getFloatColorData());
            assertEquals(XYZ, chunk.getColorComponents());
            assertArrayEquals(CONFIDENCE_VALUES, chunk.getVertexAttribute(ATTRIBUTE_NAME).getValues());
        }
    }

    /**
     * Checks that the description of a chunk without new fields has no name, transform or extra attributes.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readStoredChunk_whenChunkHasNoNewFields_returnsDescriptionWithoutThem() throws Exception {
        final var file = writeFile(BinaryV3TestFileBuilder.Chunk.triangle(), false);

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileReader, file);

            final var stored = decoder.readStoredChunk(0);

            assertEquals(PrimitiveType.TRIANGLES, stored.primitiveType());
            assertNull(stored.name());
            assertNull(stored.transform());
            assertNull(stored.secondTexCoords());
            assertNull(stored.floatColors());
            assertEquals(0, stored.extras().size());
        }
    }

    /**
     * Checks that an extra attribute in a table of descriptors of 32 bytes, which cannot hold its name, is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readStoredChunk_whenExtraAttributeHasNoNameField_throwsLoaderException() throws Exception {
        final var attribute = new BinaryV3TestFileBuilder.Attribute(BinaryV3TestFileBuilder.SEMANTIC_EXTRA,
                TYPE_F32, 1, VERTEX_COUNT, new byte[VERTEX_COUNT * Float.BYTES]);
        final var file = writeFile(BinaryV3TestFileBuilder.Chunk.pointCloud(POSITIONS).addAttribute(attribute),
                false);

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileReader, file);

            assertThrows(LoaderException.class, () -> decoder.readStoredChunk(0));
        }
    }

    /**
     * Checks that a primitive type that does not exist is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readStoredChunk_whenPrimitiveTypeDoesNotExist_throwsLoaderException() throws Exception {
        final var file = writeFile(BinaryV3TestFileBuilder.Chunk.triangle().setField(
                BinaryV3TestFileBuilder.ChunkField.PRIMITIVE_TYPE, UNKNOWN_PRIMITIVE), false);

        try (final var fileReader = new MappedFileReaderAndWriter(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileReader, file);

            assertThrows(LoaderException.class, () -> decoder.readStoredChunk(0));
        }
    }

    /**
     * Creates a chunk of lines with every new field.
     *
     * @return chunk.
     */
    private static BinaryV3TestFileBuilder.Chunk newFieldsChunk() {
        return BinaryV3TestFileBuilder.Chunk.pointCloud(POSITIONS).indices(0, 1, 1, 2)
                .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_LINES).name(NAME)
                .secondTextureCoordinates(SECOND_UVS).floatColors(XYZ, FLOAT_COLORS).transform(TRANSFORM)
                .namedAttribute(ATTRIBUTE_NAME, 1, CONFIDENCE_VALUES);
    }

    /**
     * Writes a file with a chunk.
     *
     * @param chunk     chunk to be written.
     * @param bigEndian true to write the file in big-endian order.
     * @return written file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile(final BinaryV3TestFileBuilder.Chunk chunk, final boolean bigEndian) throws IOException {
        final var content = new BinaryV3TestFileBuilder()
                .byteOrder(bigEndian ? ByteOrder.BIG_ENDIAN : ByteOrder.LITTLE_ENDIAN).addChunk(chunk).build();
        return Files.write(tempDir.resolve("chunk.bin"), content).toFile();
    }

    /**
     * Creates a decoder whose header and materials have been read.
     *
     * @param fileReader reader of the file.
     * @param file       file to be read.
     * @return decoder.
     * @throws Exception if any unexpected error occurs.
     */
    private static BinaryV3Decoder openedDecoder(final AbstractFileReaderAndWriter fileReader, final File file)
            throws Exception {
        final var decoder = new BinaryV3Decoder(fileReader, file.length(), progress -> { });
        decoder.readHeader();
        decoder.readMaterials();
        return decoder;
    }
}
