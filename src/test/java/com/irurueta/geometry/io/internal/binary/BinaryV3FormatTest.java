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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Modifier;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for {@link BinaryV3Format}. Constants are compared with the literal values of the specification, and with the
 * ones written by {@link BinaryV3TestFileBuilder}, which does not use them.
 */
class BinaryV3FormatTest {

    /**
     * Expected magic bytes.
     */
    private static final byte[] EXPECTED_MAGIC = {(byte) 0x89, 'I', 'G', 'M', '\r', '\n', 0x1a, '\n'};

    /**
     * Value over 2^32 that is not aligned.
     */
    private static final long BIG_UNALIGNED = 5_000_000_001L;

    /**
     * Expected alignment of {@link #BIG_UNALIGNED}.
     */
    private static final long BIG_ALIGNED = 5_000_000_008L;

    /**
     * Checks that a constant has the value of the specification.
     *
     * @param name     name of the constant.
     * @param expected literal value of the specification.
     * @throws ReflectiveOperationException if the constant cannot be read.
     */
    @ParameterizedTest
    @CsvSource({"MAGIC_LENGTH,8", "VERSION,3", "LITTLE_ENDIAN,0", "BIG_ENDIAN,1", "FLAG_CRC,1", "ALIGNMENT,8",
            "HEADER_SIZE,80", "HEADER_VERSION_OFFSET,8", "HEADER_BYTE_ORDER_OFFSET,9", "HEADER_FLAGS_OFFSET,10",
            "HEADER_SIZE_OFFSET,12", "HEADER_TOC_OFFSET_OFFSET,16", "HEADER_FILE_LENGTH_OFFSET,24",
            "HEADER_ENTRY_COUNT_OFFSET,32", "HEADER_ENTRY_SIZE_OFFSET,36", "HEADER_CHUNK_COUNT_OFFSET,40",
            "HEADER_MATERIAL_COUNT_OFFSET,44", "HEADER_TEXTURE_COUNT_OFFSET,48", "HEADER_TOC_CRC_OFFSET,52",
            "HEADER_BOUNDING_BOX_OFFSET,56", "ENTRY_SIZE,24", "ENTRY_CRC_OFFSET,4", "ENTRY_OFFSET_OFFSET,8",
            "ENTRY_SIZE_OFFSET,16", "SECTION_CHUNK,1", "SECTION_MATERIAL,2", "SECTION_TEXTURE,3",
            "PRIMITIVE_POINTS,0", "PRIMITIVE_TRIANGLES,4", "NO_MATERIAL,-1", "CHUNK_HEADER_SIZE,48",
            "DESCRIPTOR_SIZE,32", "SEMANTIC_POSITIONS,1", "SEMANTIC_NORMALS,2", "SEMANTIC_TEXTURE_COORDINATES,3",
            "SEMANTIC_COLORS,4", "SEMANTIC_INDICES,5", "TYPE_UNSIGNED_BYTE,5121", "TYPE_UNSIGNED_SHORT,5123",
            "TYPE_INT,5124", "TYPE_UNSIGNED_INT,5125", "TYPE_FLOAT,5126", "MATERIAL_HEADER_SIZE,8",
            "PROPERTY_HEADER_SIZE,16", "PROPERTY_AMBIENT_COLOR,1", "PROPERTY_DIFFUSE_COLOR,2",
            "PROPERTY_SPECULAR_COLOR,3", "PROPERTY_SPECULAR_COEFFICIENT,4", "PROPERTY_TRANSPARENCY,5",
            "PROPERTY_ILLUMINATION,6", "PROPERTY_AMBIENT_TEXTURE,16", "PROPERTY_DIFFUSE_TEXTURE,17",
            "PROPERTY_SPECULAR_TEXTURE,18", "PROPERTY_ALPHA_TEXTURE,19", "PROPERTY_BUMP_TEXTURE,20",
            "TEXTURE_HEADER_SIZE,24", "PRIMITIVE_LINES,1", "DESCRIPTOR_SIZE_WITH_NAME,40",
            "DESCRIPTOR_NAME_OFFSET_OFFSET,32", "DESCRIPTOR_NAME_LENGTH_OFFSET,36", "SEMANTIC_NAME,6",
            "SEMANTIC_SECOND_TEXTURE_COORDINATES,7", "SEMANTIC_FLOAT_COLORS,8", "SEMANTIC_TRANSFORM,9",
            "SEMANTIC_EXTRA,10", "TYPE_DOUBLE,5130", "PROPERTY_BASE_COLOR,7", "PROPERTY_METALLIC,8",
            "PROPERTY_ROUGHNESS,9", "PROPERTY_EMISSIVE_COLOR,10", "PROPERTY_ALPHA_MODE,11",
            "PROPERTY_ALPHA_CUTOFF,12", "PROPERTY_DOUBLE_SIDED,13", "PROPERTY_BASE_COLOR_TEXTURE,21",
            "PROPERTY_METALLIC_TEXTURE,22", "PROPERTY_ROUGHNESS_TEXTURE,23", "PROPERTY_EMISSIVE_TEXTURE,24",
            "PROPERTY_NORMAL_TEXTURE,25", "PROPERTY_OCCLUSION_TEXTURE,26", "PROPERTY_SCALE_OFFSET_DELTA,32",
            "PROPERTY_WRAP_DELTA,64"})
    void constants_whenRead_matchSpecificationValue(final String name, final int expected)
            throws ReflectiveOperationException {
        final var field = BinaryV3Format.class.getDeclaredField(name);

        assertEquals(expected, ((Number) field.get(null)).intValue());
    }

    /**
     * Checks the magic bytes.
     */
    @Test
    void magic_whenRead_matchesSpecification() {
        assertArrayEquals(EXPECTED_MAGIC, BinaryV3Format.MAGIC);
        assertEquals(EXPECTED_MAGIC.length, BinaryV3Format.MAGIC_LENGTH);
    }

    /**
     * Checks that the accessor gives a copy of the magic bytes, which can be changed without changing them.
     */
    @Test
    void magic_whenResultModified_keepsTheMagicBytes() {
        final var magic = BinaryV3Format.magic();
        magic[0] = 0;

        assertArrayEquals(EXPECTED_MAGIC, BinaryV3Format.magic());
    }

    /**
     * Checks that the header sizes and the values used by the test builder agree.
     */
    @Test
    void constants_whenComparedWithTestBuilder_areEqual() {
        assertEquals(BinaryV3TestFileBuilder.VERSION, BinaryV3Format.VERSION);
        assertEquals(BinaryV3TestFileBuilder.ORDER_LITTLE, BinaryV3Format.LITTLE_ENDIAN);
        assertEquals(BinaryV3TestFileBuilder.ORDER_BIG, BinaryV3Format.BIG_ENDIAN);
        assertEquals(BinaryV3TestFileBuilder.FLAG_CRC, BinaryV3Format.FLAG_CRC);
        assertEquals(BinaryV3TestFileBuilder.HEADER_SIZE, BinaryV3Format.HEADER_SIZE);
        assertEquals(BinaryV3TestFileBuilder.ENTRY_SIZE, BinaryV3Format.ENTRY_SIZE);
        assertEquals(BinaryV3TestFileBuilder.CHUNK_HEADER_SIZE, BinaryV3Format.CHUNK_HEADER_SIZE);
        assertEquals(BinaryV3TestFileBuilder.DESCRIPTOR_SIZE, BinaryV3Format.DESCRIPTOR_SIZE);
        assertEquals(BinaryV3TestFileBuilder.TEXTURE_HEADER_SIZE, BinaryV3Format.TEXTURE_HEADER_SIZE);
    }

    /**
     * Checks section types, primitive types, semantics and component types.
     */
    @Test
    void constants_whenComparedWithTestBuilder_matchSectionAttributeAndTypeValues() {
        assertEquals(BinaryV3TestFileBuilder.TYPE_CHUNK, BinaryV3Format.SECTION_CHUNK);
        assertEquals(BinaryV3TestFileBuilder.TYPE_MATERIAL, BinaryV3Format.SECTION_MATERIAL);
        assertEquals(BinaryV3TestFileBuilder.TYPE_TEXTURE, BinaryV3Format.SECTION_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.PRIMITIVE_POINTS, BinaryV3Format.PRIMITIVE_POINTS);
        assertEquals(BinaryV3TestFileBuilder.PRIMITIVE_TRIANGLES, BinaryV3Format.PRIMITIVE_TRIANGLES);
        assertEquals(BinaryV3TestFileBuilder.PRIMITIVE_LINES, BinaryV3Format.PRIMITIVE_LINES);
        assertEquals(BinaryV3TestFileBuilder.DESCRIPTOR_SIZE_WITH_NAME, BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_NAME, BinaryV3Format.SEMANTIC_NAME);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_SECOND_TEXTURE_COORDINATES,
                BinaryV3Format.SEMANTIC_SECOND_TEXTURE_COORDINATES);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_FLOAT_COLORS, BinaryV3Format.SEMANTIC_FLOAT_COLORS);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_TRANSFORM, BinaryV3Format.SEMANTIC_TRANSFORM);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_EXTRA, BinaryV3Format.SEMANTIC_EXTRA);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_DOUBLE, BinaryV3Format.TYPE_DOUBLE);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_POSITIONS, BinaryV3Format.SEMANTIC_POSITIONS);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_NORMALS, BinaryV3Format.SEMANTIC_NORMALS);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_TEXTURE_COORDINATES,
                BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_COLORS, BinaryV3Format.SEMANTIC_COLORS);
        assertEquals(BinaryV3TestFileBuilder.SEMANTIC_INDICES, BinaryV3Format.SEMANTIC_INDICES);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_BYTE, BinaryV3Format.TYPE_UNSIGNED_BYTE);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_SHORT, BinaryV3Format.TYPE_UNSIGNED_SHORT);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_INT, BinaryV3Format.TYPE_INT);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_UNSIGNED_INT, BinaryV3Format.TYPE_UNSIGNED_INT);
        assertEquals(BinaryV3TestFileBuilder.COMPONENT_FLOAT, BinaryV3Format.TYPE_FLOAT);
    }

    /**
     * Checks the material property tags.
     */
    @Test
    void constants_whenComparedWithTestBuilder_matchMaterialPropertyTags() {
        assertEquals(BinaryV3TestFileBuilder.TAG_AMBIENT_COLOR, BinaryV3Format.PROPERTY_AMBIENT_COLOR);
        assertEquals(BinaryV3TestFileBuilder.TAG_DIFFUSE_COLOR, BinaryV3Format.PROPERTY_DIFFUSE_COLOR);
        assertEquals(BinaryV3TestFileBuilder.TAG_SPECULAR_COLOR, BinaryV3Format.PROPERTY_SPECULAR_COLOR);
        assertEquals(BinaryV3TestFileBuilder.TAG_SPECULAR_COEFFICIENT, BinaryV3Format.PROPERTY_SPECULAR_COEFFICIENT);
        assertEquals(BinaryV3TestFileBuilder.TAG_TRANSPARENCY, BinaryV3Format.PROPERTY_TRANSPARENCY);
        assertEquals(BinaryV3TestFileBuilder.TAG_ILLUMINATION, BinaryV3Format.PROPERTY_ILLUMINATION);
        assertEquals(BinaryV3TestFileBuilder.TAG_AMBIENT_TEXTURE, BinaryV3Format.PROPERTY_AMBIENT_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_DIFFUSE_TEXTURE, BinaryV3Format.PROPERTY_DIFFUSE_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_SPECULAR_TEXTURE, BinaryV3Format.PROPERTY_SPECULAR_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_ALPHA_TEXTURE, BinaryV3Format.PROPERTY_ALPHA_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_BUMP_TEXTURE, BinaryV3Format.PROPERTY_BUMP_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_BASE_COLOR, BinaryV3Format.PROPERTY_BASE_COLOR);
        assertEquals(BinaryV3TestFileBuilder.TAG_METALLIC, BinaryV3Format.PROPERTY_METALLIC);
        assertEquals(BinaryV3TestFileBuilder.TAG_ROUGHNESS, BinaryV3Format.PROPERTY_ROUGHNESS);
        assertEquals(BinaryV3TestFileBuilder.TAG_EMISSIVE_COLOR, BinaryV3Format.PROPERTY_EMISSIVE_COLOR);
        assertEquals(BinaryV3TestFileBuilder.TAG_ALPHA_MODE, BinaryV3Format.PROPERTY_ALPHA_MODE);
        assertEquals(BinaryV3TestFileBuilder.TAG_ALPHA_CUTOFF, BinaryV3Format.PROPERTY_ALPHA_CUTOFF);
        assertEquals(BinaryV3TestFileBuilder.TAG_DOUBLE_SIDED, BinaryV3Format.PROPERTY_DOUBLE_SIDED);
        assertEquals(BinaryV3TestFileBuilder.TAG_BASE_COLOR_TEXTURE, BinaryV3Format.PROPERTY_BASE_COLOR_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_METALLIC_TEXTURE, BinaryV3Format.PROPERTY_METALLIC_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_ROUGHNESS_TEXTURE, BinaryV3Format.PROPERTY_ROUGHNESS_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_EMISSIVE_TEXTURE, BinaryV3Format.PROPERTY_EMISSIVE_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_NORMAL_TEXTURE, BinaryV3Format.PROPERTY_NORMAL_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.TAG_OCCLUSION_TEXTURE, BinaryV3Format.PROPERTY_OCCLUSION_TEXTURE);
        assertEquals(BinaryV3TestFileBuilder.SCALE_OFFSET_DELTA, BinaryV3Format.PROPERTY_SCALE_OFFSET_DELTA);
        assertEquals(BinaryV3TestFileBuilder.WRAP_DELTA, BinaryV3Format.PROPERTY_WRAP_DELTA);
    }

    /**
     * Checks that positions are rounded up to a multiple of 8.
     *
     * @param position position to align.
     * @param expected expected aligned position.
     */
    @ParameterizedTest
    @CsvSource({"0,0", "1,8", "7,8", "8,8", "9,16", "16,16", "17,24"})
    void align_whenPosition_returnsNextMultipleOfEight(final long position, final long expected) {
        assertEquals(expected, BinaryV3Format.align(position));
    }

    /**
     * Checks that values over 32 bits are aligned without overflow.
     */
    @Test
    void align_whenPositionOverFourGigabytes_returnsNextMultipleOfEight() {
        assertEquals(BIG_ALIGNED, BinaryV3Format.align(BIG_UNALIGNED));
    }

    /**
     * Checks that the class cannot be instantiated nor extended.
     *
     * @throws NoSuchMethodException if the constructor is not found.
     */
    @Test
    void constructor_whenInspected_isPrivateAndClassIsFinal() throws NoSuchMethodException {
        assertTrue(Modifier.isFinal(BinaryV3Format.class.getModifiers()));
        assertTrue(Modifier.isPrivate(BinaryV3Format.class.getDeclaredConstructor().getModifiers()));
    }
}
