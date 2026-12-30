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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.BinaryReader;
import com.irurueta.geometry.io.BinaryReaderTest;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.MappedFileAccess;
import com.irurueta.geometry.io.PrimitiveType;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

/**
 * Unit tests for {@link BinaryV3Decoder}. The behaviour with real files is also checked through
 * {@link BinaryReaderTest}, so these tests cover the cases that {@link BinaryReader} filters before using the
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
     * Semantic of the scene references.
     */
    private static final int REFERENCES = 11;

    /**
     * Semantic of the joint palette.
     */
    private static final int PALETTE = 12;

    /**
     * Semantic of the joint indices.
     */
    private static final int JOINTS = 13;

    /**
     * Semantic of the joint weights.
     */
    private static final int WEIGHTS = 14;

    /**
     * Semantic of the description of the morph targets.
     */
    private static final int TARGETS = 15;

    /**
     * Semantic of the position deltas.
     */
    private static final int POSITION_DELTAS = 16;

    /**
     * Semantic of the normal deltas.
     */
    private static final int NORMAL_DELTAS = 17;

    /**
     * Component type of the unsigned bytes.
     */
    private static final int TYPE_U8 = 5121;

    /**
     * Component type of the unsigned shorts.
     */
    private static final int TYPE_U16 = 5123;

    /**
     * Component type of the integers.
     */
    private static final int TYPE_I32 = 5124;

    /**
     * Index of the first descriptor added to a triangle, after its positions and indices.
     */
    private static final int FIRST_ADDED = 2;

    /**
     * Flag of a morph target with position deltas.
     */
    private static final int HAS_POSITIONS = 1;

    /**
     * Flag of a morph target with normal deltas.
     */
    private static final int HAS_NORMALS = 2;

    /**
     * Flag of a morph target that does not exist.
     */
    private static final int UNKNOWN_FLAG = 4;

    /**
     * Length of a null name.
     */
    private static final int NULL_LENGTH = -1;

    /**
     * Size of the header of the description of morph targets.
     */
    private static final int DESCRIPTION_HEADER = 8;

    /**
     * Size of the description of a morph target without name.
     */
    private static final int TARGET_SIZE = 16;

    /**
     * Number of influences of the chunks of the tests.
     */
    private static final int INFLUENCES = 2;

    /**
     * Value of a node or a skin that is not valid.
     */
    private static final int INVALID_REFERENCE = -2;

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
    void readHeader_whenMagicIsWrong_throwsGeometryDataException() throws Exception {
        final var content = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();
        content[0] = 0;
        final var file = Files.write(tempDir.resolve("magic.bin"), content).toFile();

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new BinaryV3Decoder(fileAccess, file.length(), progress -> { });

            assertThrows(GeometryDataException.class, decoder::readHeader);
        }
    }

    /**
     * Checks that a decoder that cannot provide more bytes makes the reading fail.
     *
     * @throws IOException if any unexpected I/O error occurs.
     */
    @Test
    void readHeader_whenReaderProvidesNoBytes_throwsGeometryDataException() throws IOException {
        final var fileAccess = mock(AbstractFileAccess.class);
        final var decoder = new BinaryV3Decoder(fileAccess, MOCKED_FILE_LENGTH, progress -> { });

        assertThrows(GeometryDataException.class, decoder::readHeader);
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

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = new BinaryV3Decoder(fileAccess, file.length(), progress -> { });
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

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);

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

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);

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

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);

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
    void readStoredChunk_whenExtraAttributeHasNoNameField_throwsGeometryDataException() throws Exception {
        final var attribute = new BinaryV3TestFileBuilder.Attribute(BinaryV3TestFileBuilder.SEMANTIC_EXTRA,
                TYPE_F32, 1, VERTEX_COUNT, new byte[VERTEX_COUNT * Float.BYTES]);
        final var file = writeFile(BinaryV3TestFileBuilder.Chunk.pointCloud(POSITIONS).addAttribute(attribute),
                false);

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);

            assertThrows(GeometryDataException.class, () -> decoder.readStoredChunk(0));
        }
    }

    /**
     * Checks that a primitive type that does not exist is rejected.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readStoredChunk_whenPrimitiveTypeDoesNotExist_throwsGeometryDataException() throws Exception {
        final var file = writeFile(BinaryV3TestFileBuilder.Chunk.triangle().setField(
                BinaryV3TestFileBuilder.ChunkField.PRIMITIVE_TYPE, UNKNOWN_PRIMITIVE), false);

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);

            assertThrows(GeometryDataException.class, () -> decoder.readStoredChunk(0));
        }
    }

    /**
     * Checks that a descriptor of animation data that is not valid is rejected when animation is enabled.
     *
     * @param description description of the case.
     * @param chunk       chunk with the wrong descriptors.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("wrongAnimationChunks")
    void readStoredChunk_whenAnimationDataIsWrong_throwsGeometryDataException(
            final String description, final BinaryV3TestFileBuilder.Chunk chunk) throws Exception {
        final var file = writeFile(chunk, false);

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);
            decoder.setAnimationEnabled(true);

            assertThrows(GeometryDataException.class, () -> decoder.readStoredChunk(0), description);
        }
    }

    /**
     * Checks that wrong animation data is skipped when animation is disabled.
     *
     * @param description description of the case.
     * @param chunk       chunk with the wrong descriptors.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest(name = "{0}")
    @MethodSource("wrongAnimationChunks")
    void readStoredChunk_whenAnimationIsDisabled_skipsAnimationData(
            final String description, final BinaryV3TestFileBuilder.Chunk chunk) throws Exception {
        final var file = writeFile(chunk, false);

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);

            assertNotNull(decoder.readStoredChunk(0), description);
            assertNull(decoder.readStoredAnimation(), description);
        }
    }

    /**
     * Checks that a chunk without animation data has no stored animation, even after one that has it, and that
     * reading a null one does not change a chunk.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readStoredAnimation_whenChunkHasNoAnimationData_returnsNull() throws Exception {
        final var content = new BinaryV3TestFileBuilder()
                .addChunk(triangleWith(references(1, -1)))
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();
        final var file = Files.write(tempDir.resolve("two.bin"), content).toFile();

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);
            decoder.setAnimationEnabled(true);

            decoder.readStoredChunk(0);
            final var first = decoder.readStoredAnimation();
            final var chunk = decoder.readChunk(decoder.readStoredChunk(1));
            final var second = decoder.readStoredAnimation();
            decoder.readAnimation(second, chunk);

            assertEquals(1, first.node());
            assertEquals(-1, first.skin());
            assertNull(first.palette());
            assertNull(first.joints());
            assertNull(first.weights());
            assertEquals(List.of(), first.morphTargets());
            assertNull(second);
            assertNull(chunk.getJointPalette());
            assertEquals(List.of(), chunk.getMorphTargets());
        }
    }

    /**
     * Checks that a palette without influences, and a description without targets, are read.
     *
     * @throws Exception if any unexpected error occurs.
     */
    @Test
    void readStoredAnimation_whenThereIsOnlyAPalette_readsIt() throws Exception {
        final var file = writeFile(triangleWith(palette(1, 0),
                description(description(0, 0))), false);

        try (final var fileAccess = new MappedFileAccess(file, FileChannel.MapMode.READ_ONLY)) {
            final var decoder = openedDecoder(fileAccess, file);
            decoder.setAnimationEnabled(true);
            decoder.readStoredChunk(0);
            final var animation = decoder.readStoredAnimation();

            assertArrayEquals(new int[]{1, 0}, animation.palette());
            assertEquals(List.of(), animation.morphTargets());
        }
    }

    /**
     * Provides chunks with each kind of wrong animation data.
     *
     * @return arguments of the cases.
     */
    private static Stream<Arguments> wrongAnimationChunks() {
        final var floats = VERTEX_COUNT * XYZ * Float.BYTES;
        final var jointBytes = VERTEX_COUNT * INFLUENCES * Short.BYTES;
        final var weightBytes = VERTEX_COUNT * INFLUENCES * Float.BYTES;
        final var targets = description(description(1, HAS_POSITIONS));
        final var positions = attribute(POSITION_DELTAS, TYPE_F32, XYZ, VERTEX_COUNT, floats);
        final var normals = attribute(NORMAL_DELTAS, TYPE_F32, XYZ, VERTEX_COUNT, floats);
        return Stream.of(
                wrong("references type", attribute(REFERENCES, TYPE_F32, 2, 1, 2 * Float.BYTES)),
                wrong("references components", attribute(REFERENCES, TYPE_I32, 1, 1, Integer.BYTES)),
                wrong("references count", attribute(REFERENCES, TYPE_I32, 2, 2, 4 * Integer.BYTES)),
                wrong("references size", attribute(REFERENCES, TYPE_I32, 2, 1, Integer.BYTES)),
                wrong("repeated references", references(0, 0), references(0, 0)),
                wrong("node under -1", references(INVALID_REFERENCE, 0)),
                wrong("skin under -1", references(0, INVALID_REFERENCE)),
                wrong("palette type", attribute(PALETTE, TYPE_I32, 1, 1, Integer.BYTES)),
                wrong("palette components", attribute(PALETTE, TYPE_U16, 2, 1, 2 * Short.BYTES)),
                wrong("repeated palette", palette(0), palette(0)),
                wrong("joints type", attribute(JOINTS, TYPE_F32, INFLUENCES, VERTEX_COUNT, weightBytes),
                        weights(INFLUENCES)),
                wrong("joints without components", attribute(JOINTS, TYPE_U16, 0, VERTEX_COUNT, 0), weights(0)),
                wrong("influences over the size of the section",
                        attribute(JOINTS, TYPE_U16, Integer.MAX_VALUE, VERTEX_COUNT, jointBytes),
                        weights(INFLUENCES)),
                wrong("joints count", attribute(JOINTS, TYPE_U16, INFLUENCES, 1, INFLUENCES * Short.BYTES),
                        weights(INFLUENCES)),
                wrong("weights type", joints(), attribute(WEIGHTS, TYPE_U16, INFLUENCES, VERTEX_COUNT, jointBytes)),
                wrong("joints without weights", joints()),
                wrong("weights without joints", weights(INFLUENCES)),
                wrong("different influences", joints(), weights(1)),
                wrong("repeated joints", joints(), joints(), weights(INFLUENCES)),
                wrong("repeated weights", joints(), weights(INFLUENCES), weights(INFLUENCES)),
                wrong("description type", attribute(TARGETS, TYPE_U16, 1, DESCRIPTION_HEADER,
                        DESCRIPTION_HEADER * Short.BYTES)),
                wrong("description components", attribute(TARGETS, TYPE_U8, 2, DESCRIPTION_HEADER / 2,
                        DESCRIPTION_HEADER)),
                wrong("repeated description", targets, targets, positions),
                wrong("deltas type", targets,
                        attribute(POSITION_DELTAS, TYPE_U16, XYZ, VERTEX_COUNT, floats / 2)),
                wrong("deltas components", targets,
                        attribute(POSITION_DELTAS, TYPE_F32, 1, VERTEX_COUNT, VERTEX_COUNT * Float.BYTES)),
                wrong("deltas count", targets,
                        attribute(POSITION_DELTAS, TYPE_F32, XYZ, 1, XYZ * Float.BYTES)),
                wrong("missing position deltas", targets),
                wrong("missing normal deltas", description(description(1, HAS_NORMALS))),
                wrong("unused position deltas", positions),
                wrong("unused normal deltas", targets, positions, normals),
                wrong("description too small", description(new byte[Integer.BYTES])),
                wrong("negative number of targets", description(description(NULL_LENGTH, 0))),
                wrong("huge number of targets", description(header(Integer.MAX_VALUE, DESCRIPTION_HEADER))),
                wrong("truncated second target", description(truncatedDescription())),
                wrong("weight not finite", description(target(Double.NaN, 0, NULL_LENGTH))),
                wrong("unknown flag", description(target(0.0, UNKNOWN_FLAG, NULL_LENGTH))),
                wrong("name too long", description(target(0.0, 0, 1))),
                wrong("negative length of name", description(target(0.0, 0, NULL_LENGTH - 1))),
                Arguments.of("unsigned count of elements", triangleWith(palette(0)).setDescriptorField(FIRST_ADDED,
                        BinaryV3TestFileBuilder.DescriptorField.ELEMENT_COUNT, NULL_LENGTH)),
                Arguments.of("array inside the descriptors", triangleWith(palette(0)).setDescriptorField(FIRST_ADDED,
                        BinaryV3TestFileBuilder.DescriptorField.OFFSET, 0)),
                Arguments.of("misaligned array", triangleWith(references(0, 0)).setDescriptorField(FIRST_ADDED,
                        BinaryV3TestFileBuilder.DescriptorField.OFFSET, Short.MAX_VALUE)),
                Arguments.of("array after the section", triangleWith(palette(0)).setDescriptorField(FIRST_ADDED,
                        BinaryV3TestFileBuilder.DescriptorField.OFFSET, Integer.MAX_VALUE - 1)),
                Arguments.of("array longer than the section", triangleWith(palette(0))
                        .setDescriptorField(FIRST_ADDED, BinaryV3TestFileBuilder.DescriptorField.ELEMENT_COUNT,
                                Short.MAX_VALUE)
                        .setDescriptorField(FIRST_ADDED, BinaryV3TestFileBuilder.DescriptorField.SIZE,
                                Short.MAX_VALUE * (long) Short.BYTES)));
    }

    /**
     * Creates the arguments of a wrong case.
     *
     * @param description description of the case.
     * @param attributes  attributes added to a triangle.
     * @return arguments.
     */
    private static Arguments wrong(final String description,
                                   final BinaryV3TestFileBuilder.Attribute... attributes) {
        return Arguments.of(description, triangleWith(attributes));
    }

    /**
     * Creates a triangle with more attributes.
     *
     * @param attributes attributes to be added.
     * @return chunk.
     */
    private static BinaryV3TestFileBuilder.Chunk triangleWith(
            final BinaryV3TestFileBuilder.Attribute... attributes) {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle();
        for (final var attribute : attributes) {
            chunk.addAttribute(attribute);
        }
        return chunk;
    }

    /**
     * Creates an attribute filled with zeros.
     *
     * @param semantic   semantic.
     * @param type       component type.
     * @param components components per element.
     * @param count      number of elements.
     * @param size       size in bytes.
     * @return attribute.
     */
    private static BinaryV3TestFileBuilder.Attribute attribute(
            final int semantic, final int type, final int components, final int count, final int size) {
        return new BinaryV3TestFileBuilder.Attribute(semantic, type, components, count, new byte[size]);
    }

    /**
     * Creates the references of a chunk, in little-endian.
     *
     * @param node node.
     * @param skin skin.
     * @return attribute.
     */
    private static BinaryV3TestFileBuilder.Attribute references(final int node, final int skin) {
        final var data = ByteBuffer.allocate(2 * Integer.BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt(node)
                .putInt(skin).array();
        return new BinaryV3TestFileBuilder.Attribute(REFERENCES, TYPE_I32, 2, 1, data);
    }

    /**
     * Creates a joint palette, in little-endian.
     *
     * @param joints joints.
     * @return attribute.
     */
    private static BinaryV3TestFileBuilder.Attribute palette(final int... joints) {
        final var data = ByteBuffer.allocate(joints.length * Short.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var joint : joints) {
            data.putShort((short) joint);
        }
        return new BinaryV3TestFileBuilder.Attribute(PALETTE, TYPE_U16, 1, joints.length, data.array());
    }

    /**
     * Creates the joint indices of a triangle.
     *
     * @return attribute.
     */
    private static BinaryV3TestFileBuilder.Attribute joints() {
        return attribute(JOINTS, TYPE_U16, INFLUENCES, VERTEX_COUNT, VERTEX_COUNT * INFLUENCES * Short.BYTES);
    }

    /**
     * Creates the joint weights of a triangle.
     *
     * @param influences influences per vertex.
     * @return attribute.
     */
    private static BinaryV3TestFileBuilder.Attribute weights(final int influences) {
        return attribute(WEIGHTS, TYPE_F32, influences, VERTEX_COUNT, VERTEX_COUNT * influences * Float.BYTES);
    }

    /**
     * Creates the attribute of the description of morph targets.
     *
     * @param data bytes of the description.
     * @return attribute.
     */
    private static BinaryV3TestFileBuilder.Attribute description(final byte[] data) {
        return new BinaryV3TestFileBuilder.Attribute(TARGETS, TYPE_U8, 1, data.length, data);
    }

    /**
     * Creates a description of morph targets without names.
     *
     * @param count number of targets declared.
     * @param flags flags of the target, which is only written if the count is positive.
     * @return bytes of the description.
     */
    private static byte[] description(final int count, final int flags) {
        if (count <= 0) {
            return header(count, DESCRIPTION_HEADER);
        }
        return target(0.0, flags, NULL_LENGTH);
    }

    /**
     * Creates the header of a description of morph targets in an array of a given size.
     *
     * @param count number of targets declared.
     * @param size  size of the description.
     * @return bytes of the description.
     */
    private static byte[] header(final int count, final int size) {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).putInt(count).array();
    }

    /**
     * Creates a description of one morph target.
     *
     * @param weight     default weight.
     * @param flags      flags.
     * @param nameLength declared length of the name, whose bytes are not written.
     * @return bytes of the description.
     */
    private static byte[] target(final double weight, final int flags, final int nameLength) {
        return ByteBuffer.allocate(DESCRIPTION_HEADER + TARGET_SIZE).order(ByteOrder.LITTLE_ENDIAN).putInt(1)
                .putInt(0).putDouble(weight).putInt(flags).putInt(nameLength).array();
    }

    /**
     * Creates a description of two targets where the first one has a name that leaves no room for the second one.
     *
     * @return bytes of the description.
     */
    private static byte[] truncatedDescription() {
        final var nameLength = TARGET_SIZE;
        return ByteBuffer.allocate(DESCRIPTION_HEADER + 2 * TARGET_SIZE).order(ByteOrder.LITTLE_ENDIAN).putInt(2)
                .putInt(0).putDouble(0.0).putInt(0).putInt(nameLength).array();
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
     * @param fileAccess file access to the file.
     * @param file       file to be read.
     * @return decoder.
     * @throws Exception if any unexpected error occurs.
     */
    private static BinaryV3Decoder openedDecoder(final AbstractFileAccess fileAccess, final File file)
            throws Exception {
        final var decoder = new BinaryV3Decoder(fileAccess, file.length(), progress -> { });
        decoder.readHeader();
        decoder.readMaterials();
        return decoder;
    }
}
