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

/**
 * Constants of the binary v3 format, and helpers to lay out its sections.
 * <p>
 * Offsets and sizes are in bytes. Every multi-byte value uses the byte order of the header, and every section and
 * array starts at a multiple of {@link #ALIGNMENT}. The layout is documented in {@code format-binary.adoc}.
 */
final class BinaryV3Format {

    /**
     * Magic bytes that start every file: {@code \x89IGM\r\n\x1a\n}. The first byte is not ASCII, so the file cannot be mistaken for a text file or for a binary v2 file.
     */
    static final byte[] MAGIC = {(byte) 0x89, 0x49, 0x47, 0x4D, 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * Length of the magic bytes.
     */
    static final int MAGIC_LENGTH = 8;

    /**
     * Version stored in the header.
     */
    static final byte VERSION = 3;

    /**
     * Value of the byte order field for little-endian files.
     */
    static final byte LITTLE_ENDIAN = 0;

    /**
     * Value of the byte order field for big-endian files.
     */
    static final byte BIG_ENDIAN = 1;

    /**
     * Flag (bit 0) of the header indicating that sections have a CRC32.
     */
    static final int FLAG_CRC = 1;

    /**
     * Alignment in bytes of every section and every array.
     */
    static final int ALIGNMENT = 8;

    /**
     * Size in bytes of the header.
     */
    static final int HEADER_SIZE = 80;

    /**
     * Offset of the version.
     */
    static final int HEADER_VERSION_OFFSET = 8;

    /**
     * Offset of the byte order.
     */
    static final int HEADER_BYTE_ORDER_OFFSET = 9;

    /**
     * Offset of the flags.
     */
    static final int HEADER_FLAGS_OFFSET = 10;

    /**
     * Offset of the header size.
     */
    static final int HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the offset of the table of contents.
     */
    static final int HEADER_TOC_OFFSET_OFFSET = 16;

    /**
     * Offset of the file length.
     */
    static final int HEADER_FILE_LENGTH_OFFSET = 24;

    /**
     * Offset of the number of entries of the table of contents.
     */
    static final int HEADER_ENTRY_COUNT_OFFSET = 32;

    /**
     * Offset of the size of an entry.
     */
    static final int HEADER_ENTRY_SIZE_OFFSET = 36;

    /**
     * Offset of the number of chunks.
     */
    static final int HEADER_CHUNK_COUNT_OFFSET = 40;

    /**
     * Offset of the number of materials.
     */
    static final int HEADER_MATERIAL_COUNT_OFFSET = 44;

    /**
     * Offset of the number of textures.
     */
    static final int HEADER_TEXTURE_COUNT_OFFSET = 48;

    /**
     * Offset of the CRC32 of the table of contents.
     */
    static final int HEADER_TOC_CRC_OFFSET = 52;

    /**
     * Offset of the global bounding box (6 floats).
     */
    static final int HEADER_BOUNDING_BOX_OFFSET = 56;

    /**
     * Size in bytes of an entry of the table of contents.
     */
    static final int ENTRY_SIZE = 24;

    /**
     * Offset of the CRC32 within an entry.
     */
    static final int ENTRY_CRC_OFFSET = 4;

    /**
     * Offset of the section offset within an entry.
     */
    static final int ENTRY_OFFSET_OFFSET = 8;

    /**
     * Offset of the section size within an entry.
     */
    static final int ENTRY_SIZE_OFFSET = 16;

    /**
     * Type of a chunk section.
     */
    static final int SECTION_CHUNK = 1;

    /**
     * Type of a material section.
     */
    static final int SECTION_MATERIAL = 2;

    /**
     * Type of a texture section.
     */
    static final int SECTION_TEXTURE = 3;

    /**
     * Primitive type of a point cloud (value of OpenGL and glTF).
     */
    static final int PRIMITIVE_POINTS = 0;

    /**
     * Primitive type of triangles (value of OpenGL and glTF).
     */
    static final int PRIMITIVE_TRIANGLES = 4;

    /**
     * Material index of a chunk without material.
     */
    static final int NO_MATERIAL = -1;

    /**
     * Size in bytes of the fixed part of a chunk section, before the descriptors.
     */
    static final int CHUNK_HEADER_SIZE = 48;

    /**
     * Size in bytes of an attribute descriptor.
     */
    static final int DESCRIPTOR_SIZE = 32;

    /**
     * Semantic of the positions (vertex coordinates).
     */
    static final int SEMANTIC_POSITIONS = 1;

    /**
     * Semantic of the normals.
     */
    static final int SEMANTIC_NORMALS = 2;

    /**
     * Semantic of the texture coordinates.
     */
    static final int SEMANTIC_TEXTURE_COORDINATES = 3;

    /**
     * Semantic of the colours.
     */
    static final int SEMANTIC_COLORS = 4;

    /**
     * Semantic of the indices.
     */
    static final int SEMANTIC_INDICES = 5;

    /**
     * Component type of unsigned 8-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_UNSIGNED_BYTE = 5121;

    /**
     * Component type of unsigned 16-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_UNSIGNED_SHORT = 5123;

    /**
     * Component type of signed 32-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_INT = 5124;

    /**
     * Component type of unsigned 32-bit values (value of OpenGL and glTF).
     */
    static final int TYPE_UNSIGNED_INT = 5125;

    /**
     * Component type of 32-bit floating point values (value of OpenGL and glTF).
     */
    static final int TYPE_FLOAT = 5126;

    /**
     * Size in bytes of the fixed part of a material section.
     */
    static final int MATERIAL_HEADER_SIZE = 8;

    /**
     * Size in bytes of the fixed part of a material property.
     */
    static final int PROPERTY_HEADER_SIZE = 16;

    /**
     * Tag of the ambient colour (3 unsigned bytes).
     */
    static final int PROPERTY_AMBIENT_COLOR = 1;

    /**
     * Tag of the diffuse colour (3 unsigned bytes).
     */
    static final int PROPERTY_DIFFUSE_COLOR = 2;

    /**
     * Tag of the specular colour (3 unsigned bytes).
     */
    static final int PROPERTY_SPECULAR_COLOR = 3;

    /**
     * Tag of the specular coefficient (float).
     */
    static final int PROPERTY_SPECULAR_COEFFICIENT = 4;

    /**
     * Tag of the transparency (unsigned byte).
     */
    static final int PROPERTY_TRANSPARENCY = 5;

    /**
     * Tag of the illumination (int).
     */
    static final int PROPERTY_ILLUMINATION = 6;

    /**
     * Tag of the ambient texture (texture id, width and height).
     */
    static final int PROPERTY_AMBIENT_TEXTURE = 16;

    /**
     * Tag of the diffuse texture (texture id, width and height).
     */
    static final int PROPERTY_DIFFUSE_TEXTURE = 17;

    /**
     * Tag of the specular texture (texture id, width and height).
     */
    static final int PROPERTY_SPECULAR_TEXTURE = 18;

    /**
     * Tag of the alpha texture (texture id, width and height).
     */
    static final int PROPERTY_ALPHA_TEXTURE = 19;

    /**
     * Tag of the bump texture (texture id, width and height).
     */
    static final int PROPERTY_BUMP_TEXTURE = 20;

    /**
     * Size in bytes of the header of a texture section.
     */
    static final int TEXTURE_HEADER_SIZE = 24;

    /**
     * Constructor. Prevents instantiation of this utility class.
     */
    private BinaryV3Format() {
    }

    /**
     * Rounds a position up to the next multiple of {@link #ALIGNMENT}.
     *
     * @param position position in bytes. Must not be negative.
     * @return the position itself if it is already aligned, or the next aligned one.
     */
    static long align(final long position) {
        return (position + ALIGNMENT - 1) & -ALIGNMENT;
    }
}
