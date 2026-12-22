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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.zip.CRC32;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link BinaryV3TestFileBuilder}. Files are read back with the offsets of the specification, so that the
 * helper that other tests rely on is itself verified.
 */
class BinaryV3TestFileBuilderTest {

    /**
     * Magic bytes of the specification.
     */
    private static final byte[] MAGIC = {(byte) 0x89, 0x49, 0x47, 0x4D, 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * Offset of the byte order in the header.
     */
    private static final int ORDER_OFFSET = 9;

    /**
     * Offset of the flags in the header.
     */
    private static final int FLAGS_OFFSET = 10;

    /**
     * Offset of the header size in the header.
     */
    private static final int HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the table of contents offset in the header.
     */
    private static final int TOC_OFFSET_OFFSET = 16;

    /**
     * Offset of the file length in the header.
     */
    private static final int FILE_LENGTH_OFFSET = 24;

    /**
     * Offset of the number of entries in the header.
     */
    private static final int ENTRY_COUNT_OFFSET = 32;

    /**
     * Offset of the entry size in the header.
     */
    private static final int ENTRY_SIZE_OFFSET = 36;

    /**
     * Offset of the number of chunks in the header.
     */
    private static final int CHUNK_COUNT_OFFSET = 40;

    /**
     * Offset of the number of materials in the header.
     */
    private static final int MATERIAL_COUNT_OFFSET = 44;

    /**
     * Offset of the number of textures in the header.
     */
    private static final int TEXTURE_COUNT_OFFSET = 48;

    /**
     * Offset of the CRC32 of the table of contents in the header.
     */
    private static final int TOC_CRC_OFFSET = 52;

    /**
     * Offset of the global bounding box in the header.
     */
    private static final int BOX_OFFSET = 56;

    /**
     * Offset of the CRC32 in an entry.
     */
    private static final int ENTRY_CRC_OFFSET = 4;

    /**
     * Offset of the section offset in an entry.
     */
    private static final int ENTRY_OFFSET_OFFSET = 8;

    /**
     * Offset of the section size in an entry.
     */
    private static final int ENTRY_SECTION_SIZE_OFFSET = 16;

    /**
     * Offset of the attribute count in a chunk section.
     */
    private static final int ATTRIBUTE_COUNT_OFFSET = 40;

    /**
     * Offset of the first descriptor in a chunk section.
     */
    private static final int FIRST_DESCRIPTOR_OFFSET = 48;

    /**
     * Extra bytes of larger headers.
     */
    private static final int HEADER_EXTRA = 13;

    /**
     * Extra bytes of larger entries.
     */
    private static final int ENTRY_EXTRA = 5;

    /**
     * Extra bytes of larger descriptors.
     */
    private static final int DESCRIPTOR_EXTRA = 8;

    /**
     * Extra flag bit that readers ignore.
     */
    private static final int EXTRA_FLAG = 0x8000;

    /**
     * Unknown section type.
     */
    private static final int UNKNOWN_TYPE = 77;

    /**
     * Number of triangles of the larger chunk.
     */
    private static final int TRIANGLES = 4;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Material id.
     */
    private static final int MATERIAL_ID = 7;

    /**
     * Texture id.
     */
    private static final int TEXTURE_ID = 9;

    /**
     * Texture width.
     */
    private static final int TEXTURE_WIDTH = 4;

    /**
     * Texture height.
     */
    private static final int TEXTURE_HEIGHT = 2;

    /**
     * Illumination value.
     */
    private static final int ILLUMINATION = 2;

    /**
     * Specular coefficient.
     */
    private static final float SPECULAR_COEFFICIENT = 0.5f;

    /**
     * Value written in overwritten fields.
     */
    private static final int OVERWRITTEN = 1234;

    /**
     * Number of properties of the full material.
     */
    private static final int ALL_PROPERTIES = 11;

    /**
     * Size of the material with every property: 8 bytes, 3 colours, 3 scalars (24 bytes each) and 5 textures
     * (32 bytes each).
     */
    private static final int MATERIAL_SIZE = 312;

    /**
     * Alignment of sections and arrays.
     */
    private static final int ALIGNMENT = 8;

    /**
     * Number of attributes of a chunk with every known attribute.
     */
    private static final int FULL_ATTRIBUTES = 5;

    /**
     * Mask of an unsigned short.
     */
    private static final int SHORT_MASK = 0xffff;

    /**
     * Red value.
     */
    private static final int RED = 10;

    /**
     * Green value.
     */
    private static final int GREEN = 20;

    /**
     * Blue value.
     */
    private static final int BLUE = 30;

    /**
     * Global bounding box.
     */
    private static final float[] GLOBAL_BOX = {7, 8, 9, 10, 11, 12};

    /**
     * Bounding box of a chunk.
     */
    private static final float[] CHUNK_BOX = {-1, -2, -3, 4, 5, 6};

    /**
     * Image bytes of the texture.
     */
    private static final byte[] IMAGE = {1, 2, 3, 4, 5};

    /**
     * Name of the chunk.
     */
    private static final String CHUNK_NAME = "mesh";

    /**
     * Name of the extra attribute.
     */
    private static final String ATTRIBUTE_NAME = "conf";

    /**
     * Size in bytes of the descriptors of a chunk with named attributes.
     */
    private static final int NAMED_DESCRIPTOR_SIZE = 40;

    /**
     * Number of attributes of the chunk with the new attributes: positions, indices, name, second texture
     * coordinates, float colours, transform and extra attribute.
     */
    private static final int NEW_ATTRIBUTES = 7;

    /**
     * Number of values of a matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of components of the base colour.
     */
    private static final int BASE_COLOR_COMPONENTS = 4;

    /**
     * Number of properties of the material with PBR properties.
     */
    private static final int PBR_PROPERTIES = 10;

    /**
     * Size of the material with PBR properties: 8 bytes, then properties of 32, 24, 24, 32, 24, 24, 24, 32, 32 and 32
     * bytes.
     */
    private static final int PBR_MATERIAL_SIZE = 288;

    /**
     * Sizes of the properties of the material with PBR properties.
     */
    private static final int[] PBR_PROPERTY_SIZES = {32, 24, 24, 32, 24, 24, 24, 32, 32, 32};

    /**
     * Tags of the properties of the material with PBR properties.
     */
    private static final int[] PBR_PROPERTY_TAGS = {7, 8, 9, 10, 11, 12, 13, 21, 53, 85};

    /**
     * Size of the header of a material section (identifier and number of properties).
     */
    private static final int MATERIAL_HEADER_SIZE = 8;

    /**
     * Offset of the number of properties in a material section.
     */
    private static final int PROPERTY_COUNT_IN_MATERIAL_OFFSET = 4;

    /**
     * Offset of the component type in a property.
     */
    private static final int PROPERTY_TYPE_OFFSET = 4;

    /**
     * Offset of the number of components in a property.
     */
    private static final int PROPERTY_COMPONENTS_OFFSET = 8;

    /**
     * Offset of the data in a property.
     */
    private static final int PROPERTY_DATA_OFFSET = 16;

    /**
     * Position of the double sided property in the PBR test material.
     */
    private static final int DOUBLE_SIDED_INDEX = 6;

    /**
     * Position of the scale and offset property in the PBR test material.
     */
    private static final int SCALE_OFFSET_INDEX = 8;

    /**
     * Position of the wrap property in the PBR test material.
     */
    private static final int WRAP_INDEX = 9;

    /**
     * Value of the blend alpha mode.
     */
    private static final int ALPHA_MODE_BLEND = 2;

    /**
     * Wrap mode value of clamp to edge.
     */
    private static final int WRAP_CLAMP_TO_EDGE = 1;

    /**
     * Wrap mode value of mirrored repeat.
     */
    private static final int WRAP_MIRRORED_REPEAT = 2;

    /**
     * Second set of texture coordinates.
     */
    private static final int SECOND_COORDINATES_SET = 1;

    /**
     * Offset of the first array of the chunk with the new attributes (descriptors, then the name, aligned).
     */
    private static final int FIRST_ARRAY_OFFSET = 336;

    /**
     * Offset of the transform of the chunk with the new attributes.
     */
    private static final int TRANSFORM_OFFSET = 456;

    /**
     * Offset of the name of the extra attribute (right after the descriptors).
     */
    private static final int NAME_OFFSET = 328;

    /**
     * Size of the matrix of the transform in bytes.
     */
    private static final int TRANSFORM_SIZE = 128;

    /**
     * Second texture coordinates.
     */
    private static final float[] SECOND_UV = {1, 2, 3, 4, 5, 6};

    /**
     * Float colours.
     */
    private static final float[] FLOAT_COLORS = {1, 2, 3, 4, 5, 6, 7, 8, 9};

    /**
     * Values of the extra attribute.
     */
    private static final float[] CONFIDENCE = {1, 2, 3};

    /**
     * Number of attributes of a chunk with name and transform (positions, indices, name and transform).
     */
    private static final int NAME_TRANSFORM_ATTRIBUTES = 4;

    /**
     * Value that fills the bytes added to descriptors.
     */
    private static final byte JUNK_BYTE = (byte) 0xAB;

    /**
     * Base colour of the material.
     */
    private static final float[] BASE_COLOR = {0.1f, 0.2f, 0.3f, 0.4f};

    /**
     * Metallic factor of the material.
     */
    private static final float METALLIC = 0.5f;

    /**
     * Roughness factor of the material.
     */
    private static final float ROUGHNESS = 0.6f;

    /**
     * Emissive colour of the material.
     */
    private static final float[] EMISSIVE = {1.5f, 2.5f, 3.5f};

    /**
     * Alpha cutoff of the material.
     */
    private static final float ALPHA_CUTOFF = 0.7f;

    /**
     * Scale u, scale v, offset u and offset v of a texture.
     */
    private static final float[] SCALE_OFFSET = {2.0f, 3.0f, 0.25f, 0.5f};

    /**
     * Index of the fourth value of the base colour and of the scale and offset.
     */
    private static final int FOURTH_VALUE = 3;

    /**
     * Temporary folder.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the header of a file with a triangle, in each byte order.
     *
     * @param order byte order (as an enum of the two possibilities).
     */
    @ParameterizedTest
    @EnumSource(Endian.class)
    void build_whenOneChunk_writesHeaderWithLiteralOffsets(final Endian order) {
        final var builder = new BinaryV3TestFileBuilder().byteOrder(order.order)
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle());
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(order.order);

        assertArrayEquals(MAGIC, Arrays.copyOf(bytes, MAGIC.length));
        assertEquals(BinaryV3TestFileBuilder.VERSION, bytes[MAGIC.length]);
        assertEquals(order.value, bytes[ORDER_OFFSET]);
        assertEquals(0, b.getShort(FLAGS_OFFSET));
        assertEquals(BinaryV3TestFileBuilder.HEADER_SIZE, b.getInt(HEADER_SIZE_OFFSET));
        assertEquals(builder.getTocOffset(), b.getLong(TOC_OFFSET_OFFSET));
        assertEquals(bytes.length, b.getLong(FILE_LENGTH_OFFSET));
        assertEquals(1, b.getInt(ENTRY_COUNT_OFFSET));
        assertEquals(BinaryV3TestFileBuilder.ENTRY_SIZE, b.getInt(ENTRY_SIZE_OFFSET));
        assertEquals(1, b.getInt(CHUNK_COUNT_OFFSET));
        assertEquals(0, b.getInt(MATERIAL_COUNT_OFFSET));
        assertEquals(0, b.getInt(TEXTURE_COUNT_OFFSET));
        assertEquals(0, b.getInt(TOC_CRC_OFFSET));
        assertEquals(0.0f, b.getFloat(BOX_OFFSET));
        assertEquals(1.0f, b.getFloat(BOX_OFFSET + 3 * Float.BYTES));
        assertEquals(1.0f, b.getFloat(BOX_OFFSET + 4 * Float.BYTES));
    }

    /**
     * Checks the table of contents entry and the chunk section of a triangle.
     */
    @Test
    void build_whenOneChunk_writesEntryAndSectionWithLiteralOffsets() {
        final var builder = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle());
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var toc = (int) builder.getTocOffset();
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);

        assertEquals(BinaryV3TestFileBuilder.TYPE_CHUNK, b.getInt(toc));
        assertEquals(0, b.getInt(toc + ENTRY_CRC_OFFSET));
        assertEquals(section, b.getLong(toc + ENTRY_OFFSET_OFFSET));
        assertEquals(builder.getSectionSize(BinaryV3TestFileBuilder.TYPE_CHUNK, 0),
                b.getLong(toc + ENTRY_SECTION_SIZE_OFFSET));
        assertEquals(0, section % ALIGNMENT);
        assertEquals(TRIANGLE_VERTICES, b.getInt(section));
        assertEquals(TRIANGLE_VERTICES, b.getInt(section + 4));
        assertEquals(BinaryV3TestFileBuilder.PRIMITIVE_TRIANGLES, b.getInt(section + 8));
        assertEquals(-1, b.getInt(section + 12));
        assertEquals(2, b.getInt(section + ATTRIBUTE_COUNT_OFFSET));
        assertEquals(BinaryV3TestFileBuilder.DESCRIPTOR_SIZE, b.getInt(section + ATTRIBUTE_COUNT_OFFSET + 4));
        final var positions = section + FIRST_DESCRIPTOR_OFFSET;
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_POSITIONS, b.getInt(positions));
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_FLOAT, b.getInt(positions + 4));
        assertEquals(TRIANGLE_VERTICES, b.getInt(positions + 8));
        assertEquals(TRIANGLE_VERTICES, b.getInt(positions + 12));
        final var positionsOffset = b.getLong(positions + 16);
        assertEquals(0, positionsOffset % ALIGNMENT);
        assertEquals(TRIANGLE_VERTICES * TRIANGLE_VERTICES * Float.BYTES, b.getLong(positions + 24));
        assertEquals(1.0f, b.getFloat(section + (int) positionsOffset + 3 * Float.BYTES));
        final var indices = positions + BinaryV3TestFileBuilder.DESCRIPTOR_SIZE;
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_INDICES, b.getInt(indices));
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_SHORT, b.getInt(indices + 4));
        assertEquals(1, b.getInt(indices + 8));
        final var indicesOffset = section + (int) b.getLong(indices + 16);
        assertEquals(2, b.getShort(indicesOffset + 4));
    }

    /**
     * Checks that each byte order is used by the whole file.
     */
    @Test
    void build_whenBigEndian_differsFromLittleEndianOnlyInMultiByteValues() {
        final var little = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();
        final var big = new BinaryV3TestFileBuilder().byteOrder(ByteOrder.BIG_ENDIAN)
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();

        assertEquals(little.length, big.length);
        assertNotEquals(ByteBuffer.wrap(little).order(ByteOrder.LITTLE_ENDIAN).getInt(HEADER_SIZE_OFFSET),
                ByteBuffer.wrap(big).order(ByteOrder.LITTLE_ENDIAN).getInt(HEADER_SIZE_OFFSET));
        assertEquals(BinaryV3TestFileBuilder.HEADER_SIZE,
                ByteBuffer.wrap(big).order(ByteOrder.BIG_ENDIAN).getInt(HEADER_SIZE_OFFSET));
    }

    /**
     * Checks that indices are written with 32 bits when requested.
     */
    @Test
    void build_whenIndicesHave32Bits_writesUnsignedIntIndices() {
        final var builder = new BinaryV3TestFileBuilder()
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle().indexBits(32));
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var indices = section + FIRST_DESCRIPTOR_OFFSET + BinaryV3TestFileBuilder.DESCRIPTOR_SIZE;

        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_INT, b.getInt(indices + 4));
        assertEquals(TRIANGLE_VERTICES * Integer.BYTES, b.getLong(indices + 24));
    }

    /**
     * Checks a chunk with every attribute and a point cloud.
     */
    @Test
    void build_whenChunkHasEveryAttribute_writesFiveDescriptorsAndPointCloudHasNoIndices() {
        final var full = BinaryV3TestFileBuilder.Chunk.triangles(TRIANGLES)
                .colors(4, new int[TRIANGLES * TRIANGLE_VERTICES * 4]);
        final var cloud = BinaryV3TestFileBuilder.Chunk.pointCloud(0, 1, 2, 3, 4, 5);
        final var builder = new BinaryV3TestFileBuilder().addChunk(full).addChunk(cloud);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var first = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var second = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 1);

        assertEquals(TRIANGLES * TRIANGLE_VERTICES, b.getInt(first));
        assertEquals(FULL_ATTRIBUTES, b.getInt(first + ATTRIBUTE_COUNT_OFFSET));
        final var semantics = new int[FULL_ATTRIBUTES];
        for (var i = 0; i < semantics.length; i++) {
            semantics[i] = b.getInt(first + FIRST_DESCRIPTOR_OFFSET + i * BinaryV3TestFileBuilder.DESCRIPTOR_SIZE);
        }
        assertArrayEquals(new int[]{1, 2, 3, 4, 5}, semantics);
        assertEquals(BinaryV3TestFileBuilder.PRIMITIVE_POINTS, b.getInt(second + 8));
        assertEquals(0, b.getInt(second + 4));
        assertEquals(1, b.getInt(second + ATTRIBUTE_COUNT_OFFSET));
    }

    /**
     * Checks that an unknown attribute and larger descriptors are written.
     */
    @Test
    void build_whenUnknownAttributeAndLargerDescriptors_writesThem() {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle().descriptorExtra(DESCRIPTOR_EXTRA)
                .addAttribute(new BinaryV3TestFileBuilder.Attribute(BinaryV3TestFileBuilder.SEMANTIC_UNKNOWN,
                        BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_BYTE, 1, IMAGE.length, IMAGE));
        final var builder = new BinaryV3TestFileBuilder().addChunk(chunk);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var size = BinaryV3TestFileBuilder.DESCRIPTOR_SIZE + DESCRIPTOR_EXTRA;
        final var unknown = section + FIRST_DESCRIPTOR_OFFSET + 2 * size;

        assertEquals(TRIANGLE_VERTICES, b.getInt(section + ATTRIBUTE_COUNT_OFFSET));
        assertEquals(size, b.getInt(section + ATTRIBUTE_COUNT_OFFSET + 4));
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_UNKNOWN, b.getInt(unknown));
        assertEquals(IMAGE.length, b.getLong(unknown + 24));
    }

    /**
     * Checks that the material section has every property and the data is padded to 8 bytes.
     */
    @Test
    void build_whenMaterialWithEveryProperty_writesPropertiesPaddedToEightBytes() {
        final var order = ByteOrder.LITTLE_ENDIAN;
        final var material = new BinaryV3TestFileBuilder.Material(MATERIAL_ID)
                .ambient(RED, GREEN, BLUE).diffuse(GREEN, BLUE, RED).specular(BLUE, RED, GREEN)
                .specularCoefficient(SPECULAR_COEFFICIENT, order).transparency(1)
                .illumination(ILLUMINATION, order)
                .texture(BinaryV3TestFileBuilder.TAG_AMBIENT_TEXTURE, 1, 2, TRIANGLE_VERTICES, order)
                .texture(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, 1, 2, TRIANGLE_VERTICES, order)
                .texture(BinaryV3TestFileBuilder.TAG_SPECULAR_TEXTURE, 1, 2, TRIANGLE_VERTICES, order)
                .texture(BinaryV3TestFileBuilder.TAG_ALPHA_TEXTURE, 1, 2, TRIANGLE_VERTICES, order)
                .texture(BinaryV3TestFileBuilder.TAG_BUMP_TEXTURE, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, order);
        final var builder = new BinaryV3TestFileBuilder().addMaterial(material);
        final var b = ByteBuffer.wrap(builder.build()).order(order);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_MATERIAL, 0);

        assertEquals(MATERIAL_ID, b.getInt(section));
        assertEquals(ALL_PROPERTIES, b.getInt(section + 4));
        // ambient: tag 1, unsigned byte, 3 components, reserved 0, then 3 bytes padded to 8
        assertEquals(1, b.getInt(section + 8));
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_BYTE, b.getInt(section + 12));
        assertEquals(TRIANGLE_VERTICES, b.getInt(section + 16));
        assertEquals(0, b.getInt(section + 20));
        assertEquals(RED, b.get(section + 24));
        assertEquals(BLUE, b.get(section + 26));
        // diffuse starts after 16 + 8 bytes
        assertEquals(BinaryV3TestFileBuilder.TAG_DIFFUSE_COLOR, b.getInt(section + 8 + 24));
        assertEquals(MATERIAL_SIZE, builder.getSectionSize(BinaryV3TestFileBuilder.TYPE_MATERIAL, 0));
    }

    /**
     * Checks that a chunk with names, second texture coordinates, float colours, a transform and an extra attribute
     * has 40-byte descriptors, the name of the extra attribute right after them and the arrays aligned after it.
     *
     * @param order byte order.
     */
    @ParameterizedTest
    @EnumSource(Endian.class)
    void build_whenChunkHasNewAttributes_writesNamedDescriptorsAndNamesBeforeArrays(final Endian order) {
        final var matrix = new double[MATRIX_VALUES];
        for (var i = 0; i < matrix.length; i++) {
            matrix[i] = i + 1;
        }
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle().name(CHUNK_NAME)
                .secondTextureCoordinates(SECOND_UV)
                .floatColors(TRIANGLE_VERTICES, FLOAT_COLORS).transform(matrix)
                .namedAttribute(ATTRIBUTE_NAME, 1, CONFIDENCE);
        final var builder = new BinaryV3TestFileBuilder().byteOrder(order.order).addChunk(chunk);
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(order.order);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var first = section + FIRST_DESCRIPTOR_OFFSET;
        final var semantics = new int[NEW_ATTRIBUTES];
        for (var i = 0; i < semantics.length; i++) {
            semantics[i] = b.getInt(first + i * NAMED_DESCRIPTOR_SIZE);
        }

        assertEquals(NEW_ATTRIBUTES, b.getInt(section + ATTRIBUTE_COUNT_OFFSET));
        assertEquals(NAMED_DESCRIPTOR_SIZE, b.getInt(section + ATTRIBUTE_COUNT_OFFSET + 4));
        assertArrayEquals(new int[]{1, 5, 6, 7, 8, 9, 10}, semantics);
        // positions start after the descriptors and the name
        assertEquals(FIRST_ARRAY_OFFSET, b.getLong(first + 16));
        // name of the chunk is an array of bytes, without name in the descriptor
        final var nameDescriptor = first + 2 * NAMED_DESCRIPTOR_SIZE;
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_BYTE, b.getInt(nameDescriptor + 4));
        assertEquals(CHUNK_NAME.length(), b.getInt(nameDescriptor + 12));
        assertEquals(0, b.getInt(nameDescriptor + 32));
        assertEquals(0, b.getInt(nameDescriptor + 36));
        assertEquals(CHUNK_NAME, new String(bytes, section + (int) b.getLong(nameDescriptor + 16),
                CHUNK_NAME.length(), StandardCharsets.UTF_8));
        // transform
        final var transformDescriptor = first + 5 * NAMED_DESCRIPTOR_SIZE;
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_DOUBLE, b.getInt(transformDescriptor + 4));
        assertEquals(MATRIX_VALUES, b.getInt(transformDescriptor + 8));
        assertEquals(1, b.getInt(transformDescriptor + 12));
        assertEquals(TRANSFORM_OFFSET, b.getLong(transformDescriptor + 16));
        assertEquals(TRANSFORM_SIZE, b.getLong(transformDescriptor + 24));
        assertEquals(MATRIX_VALUES, b.getDouble(section + TRANSFORM_OFFSET + (MATRIX_VALUES - 1) * Double.BYTES));
        // extra attribute with its name
        final var extraDescriptor = first + 6 * NAMED_DESCRIPTOR_SIZE;
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_FLOAT, b.getInt(extraDescriptor + 4));
        assertEquals(NAME_OFFSET, b.getInt(extraDescriptor + 32));
        assertEquals(ATTRIBUTE_NAME.length(), b.getInt(extraDescriptor + 36));
        assertEquals(ATTRIBUTE_NAME, new String(bytes, section + NAME_OFFSET, ATTRIBUTE_NAME.length(),
                StandardCharsets.UTF_8));
        assertEquals(CONFIDENCE[2], b.getFloat(section + (int) b.getLong(extraDescriptor + 16) + 2 * Float.BYTES));
        // second texture coordinates and float colours
        final var secondDescriptor = first + 3 * NAMED_DESCRIPTOR_SIZE;
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_SECOND_TEXTURE_COORDINATES, b.getInt(secondDescriptor));
        assertEquals(2, b.getInt(secondDescriptor + 8));
        assertEquals(SECOND_UV[5], b.getFloat(section + (int) b.getLong(secondDescriptor + 16) + 5 * Float.BYTES));
        final var colorsDescriptor = first + 4 * NAMED_DESCRIPTOR_SIZE;
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_FLOAT, b.getInt(colorsDescriptor + 4));
        assertEquals(TRIANGLE_VERTICES, b.getInt(colorsDescriptor + 8));
        assertEquals(FLOAT_COLORS[8], b.getFloat(section + (int) b.getLong(colorsDescriptor + 16) + 8 * Float.BYTES));
    }

    /**
     * Checks that descriptors keep 32 bytes when no attribute has a name, even with a chunk name and a transform.
     */
    @Test
    void build_whenChunkHasNameAndTransformButNoNamedAttribute_keepsDescriptorsOf32Bytes() {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle().name(CHUNK_NAME)
                .transform(new double[MATRIX_VALUES]);
        final var builder = new BinaryV3TestFileBuilder().addChunk(chunk);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);

        assertEquals(NAME_TRANSFORM_ATTRIBUTES, b.getInt(section + ATTRIBUTE_COUNT_OFFSET));
        assertEquals(BinaryV3TestFileBuilder.DESCRIPTOR_SIZE, b.getInt(section + ATTRIBUTE_COUNT_OFFSET + 4));
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_TRANSFORM,
                b.getInt(section + FIRST_DESCRIPTOR_OFFSET + 3 * BinaryV3TestFileBuilder.DESCRIPTOR_SIZE));
    }

    /**
     * Checks that the name offset and length of a descriptor can be corrupted, and that larger descriptors keep junk
     * after the name fields.
     */
    @Test
    void build_whenNameFieldsOverwrittenAndDescriptorsLarger_writesOverwrittenValues() {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle().namedAttribute(ATTRIBUTE_NAME, 1, CONFIDENCE)
                .descriptorExtra(DESCRIPTOR_EXTRA)
                .setDescriptorField(2, BinaryV3TestFileBuilder.DescriptorField.NAME_OFFSET, OVERWRITTEN)
                .setDescriptorField(2, BinaryV3TestFileBuilder.DescriptorField.NAME_LENGTH, OVERWRITTEN + 1);
        final var builder = new BinaryV3TestFileBuilder().addChunk(chunk);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var size = NAMED_DESCRIPTOR_SIZE + DESCRIPTOR_EXTRA;
        final var extraDescriptor = section + FIRST_DESCRIPTOR_OFFSET + 2 * size;

        assertEquals(size, b.getInt(section + ATTRIBUTE_COUNT_OFFSET + 4));
        assertEquals(OVERWRITTEN, b.getInt(extraDescriptor + 32));
        assertEquals(OVERWRITTEN + 1, b.getInt(extraDescriptor + 36));
        assertEquals(JUNK_BYTE, b.get(extraDescriptor + NAMED_DESCRIPTOR_SIZE));
    }

    /**
     * Checks that lines can be written as the primitive type.
     */
    @Test
    void build_whenPrimitiveTypeIsLines_writesLinesValue() {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle()
                .primitiveType(BinaryV3TestFileBuilder.PRIMITIVE_LINES);
        final var builder = new BinaryV3TestFileBuilder().addChunk(chunk);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);

        assertEquals(1, b.getInt(section + 8));
    }

    /**
     * Checks the PBR properties and the sampling properties of a texture, written after it.
     *
     * @param order byte order.
     */
    @ParameterizedTest
    @EnumSource(Endian.class)
    void build_whenMaterialHasPbrAndSamplingProperties_writesThemInOrderPadded(final Endian order) {
        final var o = order.order;
        final var material = new BinaryV3TestFileBuilder.Material(MATERIAL_ID)
                .floats(BinaryV3TestFileBuilder.TAG_BASE_COLOR, o, BASE_COLOR)
                .floats(BinaryV3TestFileBuilder.TAG_METALLIC, o, METALLIC)
                .floats(BinaryV3TestFileBuilder.TAG_ROUGHNESS, o, ROUGHNESS)
                .floats(BinaryV3TestFileBuilder.TAG_EMISSIVE_COLOR, o, EMISSIVE)
                .ints(BinaryV3TestFileBuilder.TAG_ALPHA_MODE, o, ALPHA_MODE_BLEND)
                .floats(BinaryV3TestFileBuilder.TAG_ALPHA_CUTOFF, o, ALPHA_CUTOFF)
                .doubleSided(true)
                .texture(BinaryV3TestFileBuilder.TAG_BASE_COLOR_TEXTURE, TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, o)
                .scaleAndOffset(BinaryV3TestFileBuilder.TAG_BASE_COLOR_TEXTURE, o, SCALE_OFFSET[0], SCALE_OFFSET[1],
                        SCALE_OFFSET[2], SCALE_OFFSET[FOURTH_VALUE])
                .wrap(BinaryV3TestFileBuilder.TAG_BASE_COLOR_TEXTURE, o, WRAP_CLAMP_TO_EDGE, WRAP_MIRRORED_REPEAT,
                        SECOND_COORDINATES_SET);
        final var builder = new BinaryV3TestFileBuilder().byteOrder(o).addMaterial(material);
        final var b = ByteBuffer.wrap(builder.build()).order(o);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_MATERIAL, 0);

        assertEquals(PBR_PROPERTIES, PBR_PROPERTY_SIZES.length);
        assertEquals(PBR_PROPERTIES, b.getInt(section + PROPERTY_COUNT_IN_MATERIAL_OFFSET));
        assertEquals(PBR_MATERIAL_SIZE, builder.getSectionSize(BinaryV3TestFileBuilder.TYPE_MATERIAL, 0));
        var position = section + MATERIAL_HEADER_SIZE;
        for (var i = 0; i < PBR_PROPERTY_SIZES.length; i++) {
            assertEquals(PBR_PROPERTY_TAGS[i], b.getInt(position));
            position += PBR_PROPERTY_SIZES[i];
        }
        // base colour
        final var baseColor = propertyOffset(section, 0);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_FLOAT, b.getInt(baseColor + PROPERTY_TYPE_OFFSET));
        assertEquals(BASE_COLOR_COMPONENTS, b.getInt(baseColor + PROPERTY_COMPONENTS_OFFSET));
        assertEquals(BASE_COLOR[FOURTH_VALUE], b.getFloat(baseColor + PROPERTY_DATA_OFFSET
                + FOURTH_VALUE * Float.BYTES));
        // double sided is an unsigned byte padded to 8
        final var doubleSided = propertyOffset(section, DOUBLE_SIDED_INDEX);
        assertEquals(BinaryV3TestFileBuilder.TAG_DOUBLE_SIDED, b.getInt(doubleSided));
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_BYTE, b.getInt(doubleSided + PROPERTY_TYPE_OFFSET));
        assertEquals(1, b.get(doubleSided + PROPERTY_DATA_OFFSET));
        // scale and offset, then wrap modes and set
        final var scale = propertyOffset(section, SCALE_OFFSET_INDEX);
        assertEquals(SCALE_OFFSET[FOURTH_VALUE], b.getFloat(scale + PROPERTY_DATA_OFFSET
                + FOURTH_VALUE * Float.BYTES));
        final var wrap = propertyOffset(section, WRAP_INDEX);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_INT, b.getInt(wrap + PROPERTY_TYPE_OFFSET));
        assertEquals(WRAP_MIRRORED_REPEAT, b.getInt(wrap + PROPERTY_DATA_OFFSET + Integer.BYTES));
    }

    /**
     * Checks the texture section with a larger header.
     */
    @Test
    void build_whenTextureWithLargerHeader_writesImageAfterHeader() {
        final var texture = new BinaryV3TestFileBuilder.Texture(TEXTURE_ID, TEXTURE_WIDTH, TEXTURE_HEIGHT, IMAGE)
                .headerExtra(DESCRIPTOR_EXTRA);
        final var builder = new BinaryV3TestFileBuilder().addTexture(texture);
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_TEXTURE, 0);
        final var headerSize = BinaryV3TestFileBuilder.TEXTURE_HEADER_SIZE + DESCRIPTOR_EXTRA;

        assertEquals(TEXTURE_ID, b.getInt(section));
        assertEquals(TEXTURE_WIDTH, b.getInt(section + 4));
        assertEquals(TEXTURE_HEIGHT, b.getInt(section + 8));
        assertEquals(headerSize, b.getInt(section + 12));
        assertEquals(IMAGE.length, b.getLong(section + 16));
        assertArrayEquals(IMAGE, Arrays.copyOfRange(bytes, section + headerSize, section + headerSize + IMAGE.length));
        assertEquals(headerSize + IMAGE.length, builder.getSectionSize(BinaryV3TestFileBuilder.TYPE_TEXTURE, 0));
    }

    /**
     * Checks that CRC32 values are written for every section and the table of contents, and the flag is set.
     */
    @Test
    void build_whenCrcEnabled_writesValidCrcValues() {
        final var builder = new BinaryV3TestFileBuilder().crc(true)
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .addMaterial(new BinaryV3TestFileBuilder.Material(MATERIAL_ID).ambient(RED, GREEN, BLUE))
                .addTexture(new BinaryV3TestFileBuilder.Texture(TEXTURE_ID, 1, 1, IMAGE));
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var toc = (int) builder.getTocOffset();
        final var entries = 3;

        assertEquals(BinaryV3TestFileBuilder.FLAG_CRC, b.getShort(FLAGS_OFFSET));
        for (var i = 0; i < entries; i++) {
            final var entry = toc + i * BinaryV3TestFileBuilder.ENTRY_SIZE;
            final var offset = (int) b.getLong(entry + ENTRY_OFFSET_OFFSET);
            final var size = (int) b.getLong(entry + ENTRY_SECTION_SIZE_OFFSET);
            assertEquals(crc(bytes, offset, size), b.getInt(entry + ENTRY_CRC_OFFSET));
        }
        assertEquals(crc(bytes, toc, entries * BinaryV3TestFileBuilder.ENTRY_SIZE), b.getInt(TOC_CRC_OFFSET));
    }

    /**
     * Checks that corrupted CRC32 values differ from the valid ones by one bit.
     */
    @Test
    void build_whenCrcCorrupted_writesWrongCrcValues() {
        final var valid = new BinaryV3TestFileBuilder().crc(true).addChunk(BinaryV3TestFileBuilder.Chunk.triangle());
        final var wrongSection = new BinaryV3TestFileBuilder().crc(true)
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .corruptSectionCrc(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var wrongToc = new BinaryV3TestFileBuilder().crc(true)
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).corruptTocCrc();
        final var good = ByteBuffer.wrap(valid.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var sectionBytes = ByteBuffer.wrap(wrongSection.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var tocBytes = ByteBuffer.wrap(wrongToc.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var entryCrc = (int) valid.getTocOffset() + ENTRY_CRC_OFFSET;

        assertEquals(good.getInt(entryCrc) ^ 1, sectionBytes.getInt(entryCrc));
        assertEquals(good.getInt(TOC_CRC_OFFSET) ^ 1, tocBytes.getInt(TOC_CRC_OFFSET));
    }

    /**
     * Checks larger headers and entries, extra flags and unknown sections.
     */
    @Test
    void build_whenLargerHeaderEntriesFlagsAndUnknownSection_writesThem() {
        final var builder = new BinaryV3TestFileBuilder().headerExtra(HEADER_EXTRA).entryExtra(ENTRY_EXTRA)
                .extraFlags(EXTRA_FLAG | 1).addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .addUnknownSection(UNKNOWN_TYPE, IMAGE);
        final var bytes = builder.build();
        final var b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var entrySize = BinaryV3TestFileBuilder.ENTRY_SIZE + ENTRY_EXTRA;
        final var toc = (int) builder.getTocOffset();

        assertEquals(BinaryV3TestFileBuilder.HEADER_SIZE + HEADER_EXTRA, b.getInt(HEADER_SIZE_OFFSET));
        assertEquals(EXTRA_FLAG, b.getShort(FLAGS_OFFSET) & SHORT_MASK);
        assertEquals(entrySize, b.getInt(ENTRY_SIZE_OFFSET));
        assertEquals(2, b.getInt(ENTRY_COUNT_OFFSET));
        assertEquals(UNKNOWN_TYPE, b.getInt(toc + entrySize));
        assertEquals(IMAGE.length, builder.getSectionSize(UNKNOWN_TYPE, 0));
        assertEquals(builder.getSectionOffset(UNKNOWN_TYPE, 0), b.getLong(toc + entrySize + ENTRY_OFFSET_OFFSET));
        assertEquals(0, builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0) % ALIGNMENT);
        assertEquals(bytes.length, toc + 2 * entrySize);
    }

    /**
     * Checks that fields can be overwritten in the header, entries, chunks, descriptors, materials and textures.
     */
    @Test
    void build_whenFieldsOverwritten_writesOverwrittenValues() {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle()
                .setField(BinaryV3TestFileBuilder.ChunkField.VERTEX_COUNT, OVERWRITTEN)
                .setDescriptorField(1, BinaryV3TestFileBuilder.DescriptorField.ELEMENT_COUNT, OVERWRITTEN);
        final var material = new BinaryV3TestFileBuilder.Material(MATERIAL_ID).ambient(RED, GREEN, BLUE)
                .setField(BinaryV3TestFileBuilder.MaterialField.PROPERTY_COUNT, OVERWRITTEN)
                .setPropertyField(0, BinaryV3TestFileBuilder.PropertyField.TAG, OVERWRITTEN);
        final var texture = new BinaryV3TestFileBuilder.Texture(TEXTURE_ID, 1, 1, IMAGE)
                .setField(BinaryV3TestFileBuilder.TextureField.IMAGE_LENGTH, OVERWRITTEN);
        final var builder = new BinaryV3TestFileBuilder().addChunk(chunk).addMaterial(material).addTexture(texture)
                .setEntryField(0, BinaryV3TestFileBuilder.EntryField.SIZE, OVERWRITTEN)
                .setHeaderField(BinaryV3TestFileBuilder.HeaderField.CHUNK_COUNT, OVERWRITTEN);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var chunkOffset = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);
        final var materialOffset = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_MATERIAL, 0);
        final var textureOffset = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_TEXTURE, 0);

        assertEquals(OVERWRITTEN, b.getInt(CHUNK_COUNT_OFFSET));
        assertEquals(OVERWRITTEN, b.getLong((int) builder.getTocOffset() + ENTRY_SECTION_SIZE_OFFSET));
        assertEquals(OVERWRITTEN, b.getInt(chunkOffset));
        assertEquals(OVERWRITTEN, b.getInt(chunkOffset + FIRST_DESCRIPTOR_OFFSET
                + BinaryV3TestFileBuilder.DESCRIPTOR_SIZE + 12));
        assertEquals(OVERWRITTEN, b.getInt(materialOffset + 4));
        assertEquals(OVERWRITTEN, b.getInt(materialOffset + 8));
        assertEquals(OVERWRITTEN, b.getLong(textureOffset + 16));
    }

    /**
     * Checks that an explicit bounding box and a global bounding box are written instead of computed ones.
     */
    @Test
    void build_whenBoundingBoxesGiven_writesThem() {
        final var chunk = BinaryV3TestFileBuilder.Chunk.triangle().boundingBox(CHUNK_BOX);
        final var builder = new BinaryV3TestFileBuilder().globalBoundingBox(GLOBAL_BOX).addChunk(chunk);
        final var b = ByteBuffer.wrap(builder.build()).order(ByteOrder.LITTLE_ENDIAN);
        final var section = (int) builder.getSectionOffset(BinaryV3TestFileBuilder.TYPE_CHUNK, 0);

        assertEquals(GLOBAL_BOX[0], b.getFloat(BOX_OFFSET));
        assertEquals(GLOBAL_BOX[GLOBAL_BOX.length - 1], b.getFloat(BOX_OFFSET + 5 * Float.BYTES));
        assertEquals(CHUNK_BOX[0], b.getFloat(section + 16));
        assertEquals(CHUNK_BOX[CHUNK_BOX.length - 1], b.getFloat(section + 16 + 5 * Float.BYTES));
    }

    /**
     * Checks that a file can be truncated while it keeps the declared length.
     */
    @Test
    void build_whenTruncated_keepsDeclaredLengthAndCutsContent() {
        final var full = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build();
        final var cut = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .truncate(full.length - 1).build();

        assertEquals(full.length - 1, cut.length);
        assertEquals(full.length, ByteBuffer.wrap(cut).order(ByteOrder.LITTLE_ENDIAN).getLong(FILE_LENGTH_OFFSET));
    }

    /**
     * Checks that a file without sections is made of the header and an empty table of contents.
     */
    @Test
    void build_whenEmpty_writesOnlyHeader() {
        final var builder = new BinaryV3TestFileBuilder();
        final var bytes = builder.build();

        assertEquals(BinaryV3TestFileBuilder.HEADER_SIZE, bytes.length);
        assertEquals(BinaryV3TestFileBuilder.HEADER_SIZE, builder.getTocOffset());
    }

    /**
     * Checks that the file is written to disk with the generated content.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void write_whenFileGiven_writesBuiltContent() throws IOException {
        final var builder = new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle());
        final var file = builder.write(tempDir.resolve("mesh.bin").toFile());

        assertTrue(file.exists());
        assertArrayEquals(builder.build(), Files.readAllBytes(file.toPath()));
        assertEquals(ByteOrder.LITTLE_ENDIAN, builder.getByteOrder());
    }

    /**
     * Computes the offset of a property of the PBR test material from the sizes of the properties before it.
     *
     * @param section offset of the material section.
     * @param index   position of the property.
     * @return offset of the property.
     */
    private static int propertyOffset(final int section, final int index) {
        var offset = section + MATERIAL_HEADER_SIZE;
        for (var i = 0; i < index; i++) {
            offset += PBR_PROPERTY_SIZES[i];
        }
        return offset;
    }

    /**
     * Computes a CRC32.
     *
     * @param data   data.
     * @param offset first byte.
     * @param length number of bytes.
     * @return CRC32 as an int.
     */
    private static int crc(final byte[] data, final int offset, final int length) {
        final var crc32 = new CRC32();
        crc32.update(data, offset, length);
        return (int) crc32.getValue();
    }

    /**
     * Byte orders with the value of the byte order field.
     */
    enum Endian {
        /**
         * Little-endian.
         */
        LITTLE(ByteOrder.LITTLE_ENDIAN, 0),

        /**
         * Big-endian.
         */
        BIG(ByteOrder.BIG_ENDIAN, 1);

        /**
         * Byte order.
         */
        private final ByteOrder order;

        /**
         * Value of the byte order field.
         */
        private final int value;

        /**
         * Constructor.
         *
         * @param order byte order.
         * @param value value of the byte order field.
         */
        Endian(final ByteOrder order, final int value) {
            this.order = order;
            this.value = value;
        }
    }
}
