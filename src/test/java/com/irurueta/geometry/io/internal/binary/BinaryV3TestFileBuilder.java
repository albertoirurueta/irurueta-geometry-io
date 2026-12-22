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

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Test helper that writes binary v3 files from the specification, in either byte order, with or without CRC32, with
 * unknown sections, attributes and properties, larger headers and entries, and with corrupted fields.
 * <p>
 * It deliberately uses literal values taken from the specification instead of the constants of
 * {@code BinaryV3Format}, so that tests check those constants. The file is laid out as follows: the header (padded to
 * a multiple of 8), the chunks, the materials, the textures and the unknown sections (each one starting at a multiple
 * of 8), and finally the table of contents. Section CRC32 is computed over the bytes of the section (its size, without
 * the padding), and the CRC32 of the table of contents over all its entries.
 * <p>
 * Fields are corrupted through the {@code set...Field} methods, which overwrite a field after the section has been
 * generated and before its CRC32 is computed (so the CRC32 stays valid), and through {@link #corruptSectionCrc} and
 * {@link #corruptTocCrc()}. Header patches are applied last. After {@link #build()}, the layout can be queried with
 * {@link #getSectionOffset(int, int)}, {@link #getSectionSize(int, int)} and {@link #getTocOffset()}.
 */
public final class BinaryV3TestFileBuilder {

    /**
     * Primitive type of points.
     */
    public static final int PRIMITIVE_POINTS = 0;

    /**
     * Primitive type of lines.
     */
    public static final int PRIMITIVE_LINES = 1;

    /**
     * Semantic of the name of the chunk (UTF-8 bytes).
     */
    public static final int SEMANTIC_NAME = 6;

    /**
     * Semantic of the second texture coordinates.
     */
    public static final int SEMANTIC_SECOND_TEXTURE_COORDINATES = 7;

    /**
     * Semantic of a named extra attribute.
     */
    public static final int SEMANTIC_EXTRA = 10;

    /**
     * Tag of the base colour (4 floats).
     */
    public static final int TAG_BASE_COLOR = 7;

    /**
     * Tag of the metallic factor (float).
     */
    public static final int TAG_METALLIC = 8;

    /**
     * Tag of the roughness factor (float).
     */
    public static final int TAG_ROUGHNESS = 9;

    /**
     * Tag of the emissive colour (3 floats).
     */
    public static final int TAG_EMISSIVE_COLOR = 10;

    /**
     * Tag of the alpha mode (int).
     */
    public static final int TAG_ALPHA_MODE = 11;

    /**
     * Tag of the alpha cutoff (float).
     */
    public static final int TAG_ALPHA_CUTOFF = 12;

    /**
     * Tag of the ambient texture.
     */
    public static final int TAG_AMBIENT_TEXTURE = 16;

    /**
     * Tag of the diffuse texture.
     */
    public static final int TAG_DIFFUSE_TEXTURE = 17;

    /**
     * Tag of the specular texture.
     */
    public static final int TAG_SPECULAR_TEXTURE = 18;

    /**
     * Tag of the alpha texture.
     */
    public static final int TAG_ALPHA_TEXTURE = 19;

    /**
     * Tag of the bump texture.
     */
    public static final int TAG_BUMP_TEXTURE = 20;

    /**
     * Tag of the base colour texture.
     */
    public static final int TAG_BASE_COLOR_TEXTURE = 21;

    /**
     * Tag of the metallic texture.
     */
    public static final int TAG_METALLIC_TEXTURE = 22;

    /**
     * Tag of the roughness texture.
     */
    public static final int TAG_ROUGHNESS_TEXTURE = 23;

    /**
     * Tag of the emissive texture.
     */
    public static final int TAG_EMISSIVE_TEXTURE = 24;

    /**
     * Tag of the normal texture.
     */
    public static final int TAG_NORMAL_TEXTURE = 25;

    /**
     * Tag of the occlusion texture.
     */
    public static final int TAG_OCCLUSION_TEXTURE = 26;

    /**
     * Value added to the tag of a texture to get the tag of its scale and offset (4 floats).
     */
    public static final int SCALE_OFFSET_DELTA = 32;

    /**
     * Value added to the tag of a texture to get the tag of its wrap modes and texture coordinates set (3 ints).
     */
    public static final int WRAP_DELTA = 64;

    /**
     * Type of a chunk entry of the table of contents.
     */
    static final int TYPE_CHUNK = 1;

    /**
     * Type of a material entry of the table of contents.
     */
    static final int TYPE_MATERIAL = 2;

    /**
     * Type of a texture entry of the table of contents.
     */
    static final int TYPE_TEXTURE = 3;

    /**
     * Type of an unknown entry of the table of contents (default of {@link #addUnknownSection(int, byte[])}).
     */
    static final int TYPE_UNKNOWN = 99;

    /**
     * Primitive type of triangles.
     */
    static final int PRIMITIVE_TRIANGLES = 4;

    /**
     * Semantic of positions.
     */
    static final int SEMANTIC_POSITIONS = 1;

    /**
     * Semantic of normals.
     */
    static final int SEMANTIC_NORMALS = 2;

    /**
     * Semantic of texture coordinates.
     */
    static final int SEMANTIC_TEXTURE_COORDINATES = 3;

    /**
     * Semantic of colours.
     */
    static final int SEMANTIC_COLORS = 4;

    /**
     * Semantic of indices.
     */
    static final int SEMANTIC_INDICES = 5;

    /**
     * Semantic of the float colours.
     */
    static final int SEMANTIC_FLOAT_COLORS = 8;

    /**
     * Semantic of the transform (16 doubles, column-major).
     */
    static final int SEMANTIC_TRANSFORM = 9;

    /**
     * Semantic that readers do not know.
     */
    static final int SEMANTIC_UNKNOWN = 99;

    /**
     * Component type of unsigned bytes.
     */
    static final int COMPONENT_UNSIGNED_BYTE = 5121;

    /**
     * Component type of unsigned shorts.
     */
    static final int COMPONENT_UNSIGNED_SHORT = 5123;

    /**
     * Component type of signed integers.
     */
    static final int COMPONENT_INT = 5124;

    /**
     * Component type of unsigned integers.
     */
    static final int COMPONENT_UNSIGNED_INT = 5125;

    /**
     * Component type of floats.
     */
    static final int COMPONENT_FLOAT = 5126;

    /**
     * Component type of 64-bit floating point values.
     */
    static final int COMPONENT_DOUBLE = 5130;

    /**
     * Tag of the ambient colour.
     */
    static final int TAG_AMBIENT_COLOR = 1;

    /**
     * Tag of the diffuse colour.
     */
    static final int TAG_DIFFUSE_COLOR = 2;

    /**
     * Tag of the specular colour.
     */
    static final int TAG_SPECULAR_COLOR = 3;

    /**
     * Tag of the specular coefficient.
     */
    static final int TAG_SPECULAR_COEFFICIENT = 4;

    /**
     * Tag of the transparency.
     */
    static final int TAG_TRANSPARENCY = 5;

    /**
     * Tag of the illumination.
     */
    static final int TAG_ILLUMINATION = 6;

    /**
     * Tag of the double-sided flag (unsigned byte).
     */
    static final int TAG_DOUBLE_SIDED = 13;

    /**
     * Tag that readers do not know.
     */
    static final int TAG_UNKNOWN = 99;

    /**
     * Size in bytes of the header.
     */
    static final int HEADER_SIZE = 80;

    /**
     * Size in bytes of a table of contents entry.
     */
    static final int ENTRY_SIZE = 24;

    /**
     * Size in bytes of the fixed part of a chunk section.
     */
    static final int CHUNK_HEADER_SIZE = 48;

    /**
     * Size in bytes of an attribute descriptor.
     */
    static final int DESCRIPTOR_SIZE = 32;

    /**
     * Size in bytes of a descriptor when the chunk has named attributes (adds the name offset and length).
     */
    static final int DESCRIPTOR_SIZE_WITH_NAME = 40;

    /**
     * Size in bytes of the header of a texture section.
     */
    static final int TEXTURE_HEADER_SIZE = 24;

    /**
     * Version of the format.
     */
    static final int VERSION = 3;

    /**
     * Flag bit meaning that sections have a CRC32.
     */
    static final int FLAG_CRC = 1;

    /**
     * Value of the byte order field for little-endian files.
     */
    static final int ORDER_LITTLE = 0;

    /**
     * Value of the byte order field for big-endian files.
     */
    static final int ORDER_BIG = 1;

    /**
     * Magic bytes of the format.
     */
    private static final byte[] MAGIC = {(byte) 0x89, 0x49, 0x47, 0x4D, 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * Alignment in bytes of sections and arrays.
     */
    private static final int ALIGNMENT = 8;

    /**
     * Value used to fill the extra bytes of larger headers, entries and descriptors, so that they are not mistaken
     * for zeros.
     */
    private static final byte JUNK = (byte) 0xAB;

    /**
     * Size in bytes of a float.
     */
    private static final int FLOAT_SIZE = 4;

    /**
     * Size in bytes of an unsigned short.
     */
    private static final int SHORT_SIZE = 2;

    /**
     * Size in bytes of an integer.
     */
    private static final int INT_SIZE = 4;

    /**
     * Size in bytes of a long.
     */
    private static final int LONG_SIZE = 8;

    /**
     * Size in bytes of a double.
     */
    private static final int DOUBLE_SIZE = 8;

    /**
     * Number of values of a 4x4 matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of components of a position, normal or triangle.
     */
    private static final int XYZ = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int UV = 2;

    /**
     * Number of floats of a bounding box.
     */
    private static final int BOX_FLOATS = 6;

    /**
     * Number of vertices of a triangle.
     */
    private static final int TRIANGLE_VERTICES = 3;

    /**
     * Number of bits of the short indices.
     */
    private static final int BITS_16 = 16;

    /**
     * Mask of an unsigned short.
     */
    private static final int SHORT_MASK = 0xffff;

    /**
     * Mask of an unsigned integer.
     */
    private static final long INT_MASK = 0xffffffffL;

    /**
     * Mask of an unsigned byte.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Offset of the CRC32 within a table of contents entry.
     */
    private static final int ENTRY_CRC_OFFSET = 4;

    /**
     * Offset of the section offset within a table of contents entry.
     */
    private static final int ENTRY_OFFSET_OFFSET = 8;

    /**
     * Offset of the section size within a table of contents entry.
     */
    private static final int ENTRY_SIZE_OFFSET = 16;

    /**
     * Offset of the version within the header.
     */
    private static final int HEADER_VERSION_OFFSET = 8;

    /**
     * Offset of the byte order within the header.
     */
    private static final int HEADER_ORDER_OFFSET = 9;

    /**
     * Offset of the flags within the header.
     */
    private static final int HEADER_FLAGS_OFFSET = 10;

    /**
     * Offset of the header size within the header.
     */
    private static final int HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the table of contents offset within the header.
     */
    private static final int HEADER_TOC_OFFSET_OFFSET = 16;

    /**
     * Offset of the file length within the header.
     */
    private static final int HEADER_FILE_LENGTH_OFFSET = 24;

    /**
     * Offset of the number of entries within the header.
     */
    private static final int HEADER_ENTRY_COUNT_OFFSET = 32;

    /**
     * Offset of the size of an entry within the header.
     */
    private static final int HEADER_ENTRY_SIZE_OFFSET = 36;

    /**
     * Offset of the number of chunks within the header.
     */
    private static final int HEADER_CHUNK_COUNT_OFFSET = 40;

    /**
     * Offset of the number of materials within the header.
     */
    private static final int HEADER_MATERIAL_COUNT_OFFSET = 44;

    /**
     * Offset of the number of textures within the header.
     */
    private static final int HEADER_TEXTURE_COUNT_OFFSET = 48;

    /**
     * Offset of the CRC32 of the table of contents within the header.
     */
    private static final int HEADER_TOC_CRC_OFFSET = 52;

    /**
     * Offset of the global bounding box within the header.
     */
    private static final int HEADER_BOX_OFFSET = 56;

    /**
     * Chunks in order.
     */
    private final List<Chunk> chunks = new ArrayList<>();

    /**
     * Materials in order.
     */
    private final List<Material> materials = new ArrayList<>();

    /**
     * Textures in order.
     */
    private final List<Texture> textures = new ArrayList<>();

    /**
     * Unknown sections in order.
     */
    private final List<UnknownSection> unknownSections = new ArrayList<>();

    /**
     * Header overwrites, applied last.
     */
    private final Map<HeaderField, Long> headerPatches = new LinkedHashMap<>();

    /**
     * Entry overwrites by entry index, applied before the CRC32 of the table of contents.
     */
    private final Map<Integer, List<Patch>> entryPatches = new LinkedHashMap<>();

    /**
     * Section CRC32 values to corrupt, by entry index.
     */
    private final List<Integer> corruptedCrcEntries = new ArrayList<>();

    /**
     * Byte order of the file.
     */
    private ByteOrder order = ByteOrder.LITTLE_ENDIAN;

    /**
     * True to write CRC32 values.
     */
    private boolean crc;

    /**
     * Flag bits other than the CRC bit.
     */
    private int extraFlags;

    /**
     * Extra bytes of the header.
     */
    private int headerExtra;

    /**
     * Extra bytes of each table of contents entry.
     */
    private int entryExtra;

    /**
     * True to corrupt the CRC32 of the table of contents.
     */
    private boolean tocCrcCorrupted;

    /**
     * Global bounding box, or null to compute it from the chunks.
     */
    private float[] globalBox;

    /**
     * Length to which the file is truncated, or -1.
     */
    private long truncatedLength = -1;

    /**
     * Offsets of the sections by entry index, valid after {@link #build()}.
     */
    private long[] sectionOffsets = new long[0];

    /**
     * Sizes of the sections by entry index, valid after {@link #build()}.
     */
    private long[] sectionSizes = new long[0];

    /**
     * Offset of the table of contents, valid after {@link #build()}.
     */
    private long tocOffset;

    /**
     * Sets the byte order. Little-endian is the default.
     *
     * @param byteOrder byte order of the file.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder byteOrder(final ByteOrder byteOrder) {
        order = byteOrder;
        return this;
    }

    /**
     * Enables or disables the CRC32 of sections and table of contents (header flag bit 0).
     *
     * @param enabled true to write CRC32 values.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder crc(final boolean enabled) {
        crc = enabled;
        return this;
    }

    /**
     * Sets flag bits other than bit 0, which readers must ignore.
     *
     * @param flags bits to set (bit 0 is ignored).
     * @return this instance.
     */
    public BinaryV3TestFileBuilder extraFlags(final int flags) {
        extraFlags = flags & ~FLAG_CRC;
        return this;
    }

    /**
     * Makes the header larger than 80 bytes. The header size field is updated, and the extra bytes are junk.
     *
     * @param extra number of extra bytes.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder headerExtra(final int extra) {
        headerExtra = extra;
        return this;
    }

    /**
     * Makes table of contents entries larger than 24 bytes. The entry size field is updated, and the extra bytes are
     * junk.
     *
     * @param extra number of extra bytes of each entry.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder entryExtra(final int extra) {
        entryExtra = extra;
        return this;
    }

    /**
     * Adds a chunk.
     *
     * @param chunk chunk to add.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder addChunk(final Chunk chunk) {
        chunks.add(chunk);
        return this;
    }

    /**
     * Adds a material.
     *
     * @param material material to add.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder addMaterial(final Material material) {
        materials.add(material);
        return this;
    }

    /**
     * Adds a texture.
     *
     * @param texture texture to add.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder addTexture(final Texture texture) {
        textures.add(texture);
        return this;
    }

    /**
     * Adds a section of a type that readers do not know. Its entry goes after those of chunks, materials and
     * textures.
     *
     * @param type    section type (not 1, 2 or 3).
     * @param payload content of the section.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder addUnknownSection(final int type, final byte[] payload) {
        unknownSections.add(new UnknownSection(type, payload));
        return this;
    }

    /**
     * Overwrites a header field after everything else has been generated.
     *
     * @param field field.
     * @param value value to write.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder setHeaderField(final HeaderField field, final long value) {
        headerPatches.put(field, value);
        return this;
    }

    /**
     * Overwrites a field of a table of contents entry before the CRC32 of the table is computed.
     *
     * @param entry entry index (chunks, then materials, then textures, then unknown sections).
     * @param field field.
     * @param value value to write.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder setEntryField(final int entry, final EntryField field, final long value) {
        entryPatches.computeIfAbsent(entry, k -> new ArrayList<>())
                .add(new Patch(-1, field.offset, field.size, value));
        return this;
    }

    /**
     * Makes the CRC32 of a section wrong (it is XORed with 1 after being computed). Requires CRC32 enabled.
     *
     * @param type  section type (1, 2, 3 or the type of an unknown section).
     * @param index position of the section among those of its type.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder corruptSectionCrc(final int type, final int index) {
        corruptedCrcEntries.add(entryIndex(type, index));
        return this;
    }

    /**
     * Makes the CRC32 of the table of contents wrong (it is XORed with 1 after being computed). Requires CRC32
     * enabled.
     *
     * @return this instance.
     */
    public BinaryV3TestFileBuilder corruptTocCrc() {
        tocCrcCorrupted = true;
        return this;
    }

    /**
     * Cuts the file to a shorter length after it has been generated, keeping the declared length.
     *
     * @param length new length in bytes.
     * @return this instance.
     */
    public BinaryV3TestFileBuilder truncate(final long length) {
        truncatedLength = length;
        return this;
    }

    /**
     * Gets the size of a section. Valid after {@link #build()}.
     *
     * @param type  section type (1, 2, 3 or the type of an unknown section).
     * @param index position of the section among those of its type.
     * @return size of the section in bytes.
     */
    public long getSectionSize(final int type, final int index) {
        return sectionSizes[entryIndex(type, index)];
    }

    /**
     * Generates the file.
     *
     * @return content of the file.
     */
    public byte[] build() {
        final var sections = new ArrayList<byte[]>();
        final var types = new ArrayList<Integer>();
        for (final var chunk : chunks) {
            sections.add(encodeChunk(chunk));
            types.add(TYPE_CHUNK);
        }
        for (final var material : materials) {
            sections.add(encodeMaterial(material));
            types.add(TYPE_MATERIAL);
        }
        for (final var texture : textures) {
            sections.add(encodeTexture(texture));
            types.add(TYPE_TEXTURE);
        }
        for (final var unknown : unknownSections) {
            sections.add(unknown.payload);
            types.add(unknown.type);
        }

        final var headerSize = HEADER_SIZE + headerExtra;
        final var entrySize = ENTRY_SIZE + entryExtra;
        final var count = sections.size();
        sectionOffsets = new long[count];
        sectionSizes = new long[count];
        var position = align(headerSize);
        for (var i = 0; i < count; i++) {
            sectionOffsets[i] = position;
            sectionSizes[i] = sections.get(i).length;
            position = align(position + sectionSizes[i]);
        }
        tocOffset = position;
        final var fileLength = tocOffset + (long) count * entrySize;

        final var file = new byte[(int) fileLength];
        final var buffer = ByteBuffer.wrap(file).order(order);
        for (var i = 0; i < count; i++) {
            System.arraycopy(sections.get(i), 0, file, (int) sectionOffsets[i], sections.get(i).length);
        }

        final var tocBytes = new byte[count * entrySize];
        final var toc = ByteBuffer.wrap(tocBytes).order(order);
        for (var i = 0; i < count; i++) {
            final var base = i * entrySize;
            toc.putInt(base, types.get(i));
            if (crc) {
                var value = crc32(sections.get(i), 0, sections.get(i).length);
                if (corruptedCrcEntries.contains(i)) {
                    value ^= 1;
                }
                toc.putInt(base + ENTRY_CRC_OFFSET, (int) value);
            }
            toc.putLong(base + ENTRY_OFFSET_OFFSET, sectionOffsets[i]);
            toc.putLong(base + ENTRY_SIZE_OFFSET, sectionSizes[i]);
            Arrays.fill(tocBytes, base + ENTRY_SIZE, base + entrySize, JUNK);
            for (final var patch : entryPatches.getOrDefault(i, List.of())) {
                apply(toc, base, patch);
            }
        }
        var tocCrc = crc32(tocBytes, 0, tocBytes.length);
        if (tocCrcCorrupted) {
            tocCrc ^= 1;
        }
        System.arraycopy(tocBytes, 0, file, (int) tocOffset, tocBytes.length);

        System.arraycopy(MAGIC, 0, file, 0, MAGIC.length);
        buffer.put(HEADER_VERSION_OFFSET, (byte) VERSION);
        buffer.put(HEADER_ORDER_OFFSET, (byte) (order == ByteOrder.LITTLE_ENDIAN ? ORDER_LITTLE : ORDER_BIG));
        buffer.putShort(HEADER_FLAGS_OFFSET, (short) ((crc ? FLAG_CRC : 0) | extraFlags));
        buffer.putInt(HEADER_SIZE_OFFSET, headerSize);
        buffer.putLong(HEADER_TOC_OFFSET_OFFSET, tocOffset);
        buffer.putLong(HEADER_FILE_LENGTH_OFFSET, fileLength);
        buffer.putInt(HEADER_ENTRY_COUNT_OFFSET, count);
        buffer.putInt(HEADER_ENTRY_SIZE_OFFSET, entrySize);
        buffer.putInt(HEADER_CHUNK_COUNT_OFFSET, chunks.size());
        buffer.putInt(HEADER_MATERIAL_COUNT_OFFSET, materials.size());
        buffer.putInt(HEADER_TEXTURE_COUNT_OFFSET, textures.size());
        buffer.putInt(HEADER_TOC_CRC_OFFSET, crc ? (int) tocCrc : 0);
        final var box = globalBox != null ? globalBox : computeGlobalBox();
        for (var i = 0; i < BOX_FLOATS; i++) {
            buffer.putFloat(HEADER_BOX_OFFSET + i * FLOAT_SIZE, box[i]);
        }
        Arrays.fill(file, HEADER_SIZE, headerSize, JUNK);
        for (final var entry : headerPatches.entrySet()) {
            apply(buffer, 0, new Patch(-1, entry.getKey().offset, entry.getKey().size, entry.getValue()));
        }

        if (truncatedLength >= 0) {
            return Arrays.copyOf(file, (int) Math.min(truncatedLength, file.length));
        }
        return file;
    }

    /**
     * Generates the file and writes it.
     *
     * @param file file to write.
     * @return the same file.
     * @throws IOException if the file cannot be written.
     */
    public File write(final File file) throws IOException {
        Files.write(file.toPath(), build());
        return file;
    }

    /**
     * Gets the byte order of the file.
     *
     * @return byte order.
     */
    ByteOrder getByteOrder() {
        return order;
    }

    /**
     * Sets the global bounding box instead of computing it from the chunks.
     *
     * @param box min x, y, z and max x, y, z.
     * @return this instance.
     */
    BinaryV3TestFileBuilder globalBoundingBox(final float... box) {
        globalBox = box;
        return this;
    }

    /**
     * Gets the offset of a section. Valid after {@link #build()}.
     *
     * @param type  section type (1, 2, 3 or the type of an unknown section).
     * @param index position of the section among those of its type.
     * @return offset of the section from the start of the file.
     */
    long getSectionOffset(final int type, final int index) {
        return sectionOffsets[entryIndex(type, index)];
    }

    /**
     * Gets the offset of the table of contents. Valid after {@link #build()}.
     *
     * @return offset from the start of the file.
     */
    long getTocOffset() {
        return tocOffset;
    }

    /**
     * Gets the index of an entry of the table of contents.
     *
     * @param type  section type.
     * @param index position among the sections of that type.
     * @return entry index.
     */
    private int entryIndex(final int type, final int index) {
        return switch (type) {
            case TYPE_CHUNK -> index;
            case TYPE_MATERIAL -> chunks.size() + index;
            case TYPE_TEXTURE -> chunks.size() + materials.size() + index;
            default -> {
                var position = chunks.size() + materials.size() + textures.size();
                var found = -1;
                var seen = 0;
                for (var i = 0; i < unknownSections.size(); i++) {
                    if (unknownSections.get(i).type == type) {
                        if (seen == index) {
                            found = i;
                        }
                        seen++;
                    }
                }
                yield position + found;
            }
        };
    }

    /**
     * Computes the bounding box of all chunks.
     *
     * @return min x, y, z and max x, y, z, or zeros if there are no vertices.
     */
    private float[] computeGlobalBox() {
        final var box = new float[BOX_FLOATS];
        var first = true;
        for (final var chunk : chunks) {
            if (chunk.getVertexCount() == 0) {
                continue;
            }
            final var b = chunk.getBoundingBox();
            for (var i = 0; i < XYZ; i++) {
                box[i] = first ? b[i] : Math.min(box[i], b[i]);
                box[i + XYZ] = first ? b[i + XYZ] : Math.max(box[i + XYZ], b[i + XYZ]);
            }
            first = false;
        }
        return box;
    }

    /**
     * Encodes a chunk section.
     *
     * @param chunk chunk to encode.
     * @return bytes of the section, without padding.
     */
    private byte[] encodeChunk(final Chunk chunk) {
        final var attributes = new ArrayList<Attribute>();
        if (chunk.positions != null) {
            attributes.add(new Attribute(SEMANTIC_POSITIONS, COMPONENT_FLOAT, XYZ, chunk.positions.length / XYZ,
                    floats(chunk.positions)));
        }
        if (chunk.normals != null) {
            attributes.add(new Attribute(SEMANTIC_NORMALS, COMPONENT_FLOAT, XYZ, chunk.normals.length / XYZ,
                    floats(chunk.normals)));
        }
        if (chunk.textureCoordinates != null) {
            attributes.add(new Attribute(SEMANTIC_TEXTURE_COORDINATES, COMPONENT_FLOAT, UV,
                    chunk.textureCoordinates.length / UV, floats(chunk.textureCoordinates)));
        }
        if (chunk.colors != null) {
            attributes.add(new Attribute(SEMANTIC_COLORS, COMPONENT_UNSIGNED_BYTE, chunk.colorComponents,
                    chunk.colors.length / chunk.colorComponents, chunk.colors));
        }
        if (chunk.indices != null) {
            attributes.add(encodeIndices(chunk));
        }
        if (chunk.name != null) {
            final var nameBytes = chunk.name.getBytes(StandardCharsets.UTF_8);
            attributes.add(new Attribute(SEMANTIC_NAME, COMPONENT_UNSIGNED_BYTE, 1, nameBytes.length, nameBytes));
        }
        if (chunk.secondTextureCoordinates != null) {
            attributes.add(new Attribute(SEMANTIC_SECOND_TEXTURE_COORDINATES, COMPONENT_FLOAT, UV,
                    chunk.secondTextureCoordinates.length / UV, floats(chunk.secondTextureCoordinates)));
        }
        if (chunk.floatColors != null) {
            attributes.add(new Attribute(SEMANTIC_FLOAT_COLORS, COMPONENT_FLOAT, chunk.colorComponents,
                    chunk.floatColors.length / chunk.colorComponents, floats(chunk.floatColors)));
        }
        if (chunk.transform != null) {
            final var data = new byte[chunk.transform.length * DOUBLE_SIZE];
            ByteBuffer.wrap(data).order(order).asDoubleBuffer().put(chunk.transform);
            attributes.add(new Attribute(SEMANTIC_TRANSFORM, COMPONENT_DOUBLE, chunk.transform.length, 1, data));
        }
        for (final var extra : chunk.namedAttributes) {
            attributes.add(new Attribute(SEMANTIC_EXTRA, COMPONENT_FLOAT, extra.components,
                    extra.values.length / extra.components, floats(extra.values), extra.name));
        }
        attributes.addAll(chunk.extraAttributes);

        final var named = attributes.stream().anyMatch(attribute -> attribute.name != null);
        final var fixedSize = named ? DESCRIPTOR_SIZE_WITH_NAME : DESCRIPTOR_SIZE;
        final var descriptorSize = fixedSize + chunk.descriptorExtra;
        final var offsets = new long[attributes.size()];
        var position = (long) CHUNK_HEADER_SIZE + (long) attributes.size() * descriptorSize;
        final var nameOffsets = new long[attributes.size()];
        for (var i = 0; i < offsets.length; i++) {
            final var attributeName = attributes.get(i).name;
            if (attributeName != null) {
                nameOffsets[i] = position;
                position += attributeName.getBytes(StandardCharsets.UTF_8).length;
            }
        }
        for (var i = 0; i < offsets.length; i++) {
            position = align(position);
            offsets[i] = position;
            position += attributes.get(i).data.length;
        }
        final var bytes = new byte[(int) position];
        final var b = ByteBuffer.wrap(bytes).order(order);

        final int primitive = chunk.primitiveType >= 0 ? chunk.primitiveType
                : chunk.indices != null ? PRIMITIVE_TRIANGLES : PRIMITIVE_POINTS;
        b.putInt(0, chunk.getVertexCount());
        b.putInt(INT_SIZE, chunk.indices != null ? chunk.indices.length : 0);
        b.putInt(2 * INT_SIZE, primitive);
        b.putInt(XYZ * INT_SIZE, chunk.materialIndex);
        final var box = chunk.getBoundingBox();
        for (var i = 0; i < BOX_FLOATS; i++) {
            b.putFloat(INT_SIZE * 4 + i * FLOAT_SIZE, box[i]);
        }
        b.putInt(ChunkField.ATTRIBUTE_COUNT.offset, attributes.size());
        b.putInt(ChunkField.DESCRIPTOR_SIZE.offset, descriptorSize);
        for (var i = 0; i < offsets.length; i++) {
            final var attribute = attributes.get(i);
            final var base = CHUNK_HEADER_SIZE + i * descriptorSize;
            b.putInt(base, attribute.semantic);
            b.putInt(base + INT_SIZE, attribute.componentType);
            b.putInt(base + 2 * INT_SIZE, attribute.components);
            b.putInt(base + XYZ * INT_SIZE, attribute.count);
            b.putLong(base + 4 * INT_SIZE, offsets[i]);
            b.putLong(base + 4 * INT_SIZE + LONG_SIZE, attribute.data.length);
            Arrays.fill(bytes, base + fixedSize, base + descriptorSize, JUNK);
            if (named) {
                final var nameBytes = attribute.name != null ? attribute.name.getBytes(StandardCharsets.UTF_8)
                        : new byte[0];
                b.putInt(base + DESCRIPTOR_SIZE, attribute.name != null ? (int) nameOffsets[i] : 0);
                b.putInt(base + DESCRIPTOR_SIZE + INT_SIZE, nameBytes.length);
                System.arraycopy(nameBytes, 0, bytes, (int) nameOffsets[i], nameBytes.length);
            }
            System.arraycopy(attribute.data, 0, bytes, (int) offsets[i], attribute.data.length);
        }
        for (final var patch : chunk.patches) {
            final var base = patch.item < 0 ? 0 : CHUNK_HEADER_SIZE + patch.item * descriptorSize;
            apply(b, base, patch);
        }
        return bytes;
    }

    /**
     * Encodes the indices of a chunk.
     *
     * @param chunk chunk with indices.
     * @return the attribute.
     */
    private Attribute encodeIndices(final Chunk chunk) {
        final var type = chunk.indexComponentType >= 0 ? chunk.indexComponentType
                : chunk.indexBits == BITS_16 ? COMPONENT_UNSIGNED_SHORT : COMPONENT_UNSIGNED_INT;
        final var size = switch (type) {
            case COMPONENT_UNSIGNED_BYTE -> 1;
            case COMPONENT_UNSIGNED_SHORT -> SHORT_SIZE;
            default -> INT_SIZE;
        };
        final var data = new byte[chunk.indices.length * size];
        final var b = ByteBuffer.wrap(data).order(order);
        for (var i = 0; i < chunk.indices.length; i++) {
            switch (size) {
                case 1 -> b.put(i, (byte) (chunk.indices[i] & BYTE_MASK));
                case SHORT_SIZE -> b.putShort(i * SHORT_SIZE, (short) (chunk.indices[i] & SHORT_MASK));
                default -> b.putInt(i * INT_SIZE, chunk.indices[i]);
            }
        }
        return new Attribute(SEMANTIC_INDICES, type, 1, chunk.indices.length, data);
    }

    /**
     * Encodes a material section.
     *
     * @param material material to encode.
     * @return bytes of the section, without trailing padding.
     */
    private byte[] encodeMaterial(final Material material) {
        final var starts = new int[material.properties.size()];
        var position = 2 * INT_SIZE;
        for (var i = 0; i < starts.length; i++) {
            starts[i] = position;
            position += 4 * INT_SIZE + (int) align(material.properties.get(i).data.length);
        }
        final var bytes = new byte[position];
        final var b = ByteBuffer.wrap(bytes).order(order);
        b.putInt(0, material.id);
        b.putInt(INT_SIZE, material.properties.size());
        for (var i = 0; i < starts.length; i++) {
            final var property = material.properties.get(i);
            b.putInt(starts[i], property.tag);
            b.putInt(starts[i] + INT_SIZE, property.componentType);
            b.putInt(starts[i] + 2 * INT_SIZE, property.componentCount);
            b.putInt(starts[i] + XYZ * INT_SIZE, 0);
            System.arraycopy(property.data, 0, bytes, starts[i] + 4 * INT_SIZE, property.data.length);
        }
        for (final var patch : material.patches) {
            apply(b, patch.item < 0 ? 0 : starts[patch.item], patch);
        }
        return bytes;
    }

    /**
     * Encodes a texture section.
     *
     * @param texture texture to encode.
     * @return bytes of the section.
     */
    private byte[] encodeTexture(final Texture texture) {
        final var headerSize = TEXTURE_HEADER_SIZE + texture.headerExtra;
        final var bytes = new byte[headerSize + texture.image.length];
        final var b = ByteBuffer.wrap(bytes).order(order);
        b.putInt(0, texture.id);
        b.putInt(INT_SIZE, texture.width);
        b.putInt(2 * INT_SIZE, texture.height);
        b.putInt(XYZ * INT_SIZE, headerSize);
        b.putLong(4 * INT_SIZE, texture.image.length);
        Arrays.fill(bytes, TEXTURE_HEADER_SIZE, headerSize, JUNK);
        System.arraycopy(texture.image, 0, bytes, headerSize, texture.image.length);
        for (final var patch : texture.patches) {
            apply(b, 0, patch);
        }
        return bytes;
    }

    /**
     * Converts floats to bytes using the byte order of the file.
     *
     * @param values values to convert.
     * @return bytes.
     */
    private byte[] floats(final float[] values) {
        final var bytes = new byte[values.length * FLOAT_SIZE];
        ByteBuffer.wrap(bytes).order(order).asFloatBuffer().put(values);
        return bytes;
    }

    /**
     * Applies an overwrite.
     *
     * @param buffer buffer with the byte order of the file.
     * @param base   position of the item that contains the field.
     * @param patch  overwrite to apply.
     */
    private static void apply(final ByteBuffer buffer, final int base, final Patch patch) {
        final var position = base + patch.offset;
        switch (patch.size) {
            case 1 -> buffer.put(position, (byte) patch.value);
            case SHORT_SIZE -> buffer.putShort(position, (short) patch.value);
            case INT_SIZE -> buffer.putInt(position, (int) patch.value);
            default -> buffer.putLong(position, patch.value);
        }
    }

    /**
     * Computes a CRC32.
     *
     * @param data   data.
     * @param offset first byte.
     * @param length number of bytes.
     * @return CRC32 as an unsigned value in a long.
     */
    private static long crc32(final byte[] data, final int offset, final int length) {
        final var crc32 = new CRC32();
        crc32.update(data, offset, length);
        return crc32.getValue() & INT_MASK;
    }

    /**
     * Rounds a position up to a multiple of 8.
     *
     * @param position position.
     * @return aligned position.
     */
    private static long align(final long position) {
        return (position + ALIGNMENT - 1) / ALIGNMENT * ALIGNMENT;
    }

    /**
     * Fields of the header that can be overwritten.
     */
    public enum HeaderField {
        /**
         * Magic bytes (first byte only).
         */
        MAGIC_FIRST_BYTE(0, 1),

        /**
         * Version (u8).
         */
        VERSION(HEADER_VERSION_OFFSET, 1),

        /**
         * Byte order (u8).
         */
        BYTE_ORDER(HEADER_ORDER_OFFSET, 1),

        /**
         * Flags (u16).
         */
        FLAGS(HEADER_FLAGS_OFFSET, SHORT_SIZE),

        /**
         * Header size (u32).
         */
        HEADER_SIZE(HEADER_SIZE_OFFSET, INT_SIZE),

        /**
         * Offset of the table of contents (u64).
         */
        TOC_OFFSET(HEADER_TOC_OFFSET_OFFSET, LONG_SIZE),

        /**
         * Length of the file (u64).
         */
        FILE_LENGTH(HEADER_FILE_LENGTH_OFFSET, LONG_SIZE),

        /**
         * Number of entries of the table of contents (u32).
         */
        ENTRY_COUNT(HEADER_ENTRY_COUNT_OFFSET, INT_SIZE),

        /**
         * Size of an entry (u32).
         */
        ENTRY_SIZE(HEADER_ENTRY_SIZE_OFFSET, INT_SIZE),

        /**
         * Number of chunks (u32).
         */
        CHUNK_COUNT(HEADER_CHUNK_COUNT_OFFSET, INT_SIZE),

        /**
         * Number of materials (u32).
         */
        MATERIAL_COUNT(HEADER_MATERIAL_COUNT_OFFSET, INT_SIZE),

        /**
         * Number of textures (u32).
         */
        TEXTURE_COUNT(HEADER_TEXTURE_COUNT_OFFSET, INT_SIZE),

        /**
         * CRC32 of the table of contents (u32).
         */
        TOC_CRC(HEADER_TOC_CRC_OFFSET, INT_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        HeaderField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Fields of a table of contents entry that can be overwritten.
     */
    public enum EntryField {
        /**
         * Section type (u32).
         */
        TYPE(0, INT_SIZE),

        /**
         * CRC32 (u32).
         */
        CRC(ENTRY_CRC_OFFSET, INT_SIZE),

        /**
         * Offset of the section (u64).
         */
        OFFSET(ENTRY_OFFSET_OFFSET, LONG_SIZE),

        /**
         * Size of the section (u64).
         */
        SIZE(ENTRY_SIZE_OFFSET, LONG_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        EntryField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Fields of a chunk section that can be overwritten.
     */
    public enum ChunkField {
        /**
         * Number of vertices (u32).
         */
        VERTEX_COUNT(0, INT_SIZE),

        /**
         * Number of indices (u32).
         */
        INDEX_COUNT(INT_SIZE, INT_SIZE),

        /**
         * Primitive type (u32).
         */
        PRIMITIVE_TYPE(2 * INT_SIZE, INT_SIZE),

        /**
         * Material index (i32).
         */
        MATERIAL_INDEX(XYZ * INT_SIZE, INT_SIZE),

        /**
         * Number of attributes (u32).
         */
        ATTRIBUTE_COUNT(40, INT_SIZE),

        /**
         * Size of a descriptor (u32).
         */
        DESCRIPTOR_SIZE(44, INT_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        ChunkField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Fields of an attribute descriptor that can be overwritten.
     */
    public enum DescriptorField {
        /**
         * Semantic (u32).
         */
        SEMANTIC(0, INT_SIZE),

        /**
         * Component type (u32).
         */
        COMPONENT_TYPE(INT_SIZE, INT_SIZE),

        /**
         * Components per element (u32).
         */
        COMPONENTS(2 * INT_SIZE, INT_SIZE),

        /**
         * Number of elements (u32).
         */
        ELEMENT_COUNT(XYZ * INT_SIZE, INT_SIZE),

        /**
         * Offset of the array from the start of the section (u64).
         */
        OFFSET(4 * INT_SIZE, LONG_SIZE),

        /**
         * Size of the array in bytes (u64).
         */
        SIZE(4 * INT_SIZE + LONG_SIZE, LONG_SIZE),

        /**
         * Offset of the name from the start of the section (u32), only in descriptors of 40 bytes or more.
         */
        NAME_OFFSET(4 * INT_SIZE + 2 * LONG_SIZE, INT_SIZE),

        /**
         * Length of the name in bytes (u32), only in descriptors of 40 bytes or more.
         */
        NAME_LENGTH(5 * INT_SIZE + 2 * LONG_SIZE, INT_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        DescriptorField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Fields of a material section that can be overwritten.
     */
    public enum MaterialField {
        /**
         * Material id (i32).
         */
        ID(0, INT_SIZE),

        /**
         * Number of properties (u32).
         */
        PROPERTY_COUNT(INT_SIZE, INT_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        MaterialField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Fields of a material property that can be overwritten.
     */
    public enum PropertyField {
        /**
         * Tag (u32).
         */
        TAG(0, INT_SIZE),

        /**
         * Component type (u32).
         */
        COMPONENT_TYPE(INT_SIZE, INT_SIZE),

        /**
         * Component count (u32).
         */
        COMPONENT_COUNT(2 * INT_SIZE, INT_SIZE),

        /**
         * Reserved (u32).
         */
        RESERVED(XYZ * INT_SIZE, INT_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        PropertyField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Fields of a texture section that can be overwritten.
     */
    public enum TextureField {
        /**
         * Texture id (i32).
         */
        ID(0, INT_SIZE),

        /**
         * Width (i32).
         */
        WIDTH(INT_SIZE, INT_SIZE),

        /**
         * Height (i32).
         */
        HEIGHT(2 * INT_SIZE, INT_SIZE),

        /**
         * Size of the header of the section (u32).
         */
        HEADER_SIZE(XYZ * INT_SIZE, INT_SIZE),

        /**
         * Length of the image (u64).
         */
        IMAGE_LENGTH(4 * INT_SIZE, LONG_SIZE);

        /**
         * Offset of the field.
         */
        private final int offset;

        /**
         * Size of the field in bytes.
         */
        private final int size;

        /**
         * Constructor.
         *
         * @param offset offset of the field.
         * @param size   size of the field in bytes.
         */
        TextureField(final int offset, final int size) {
            this.offset = offset;
            this.size = size;
        }
    }

    /**
     * Attribute (array) of a chunk, with its descriptor values.
     */
    public static final class Attribute {

        /**
         * Semantic.
         */
        private final int semantic;

        /**
         * Component type.
         */
        private final int componentType;

        /**
         * Components per element.
         */
        private final int components;

        /**
         * Number of elements.
         */
        private final int count;

        /**
         * Array data.
         */
        private final byte[] data;

        /**
         * Name stored after the descriptors, or null if the attribute has none.
         */
        private final String name;

        /**
         * Constructor of an attribute without name.
         *
         * @param semantic      semantic.
         * @param componentType component type.
         * @param components    components per element.
         * @param count         number of elements.
         * @param data          array data.
         */
        public Attribute(final int semantic, final int componentType, final int components, final int count,
                  final byte[] data) {
            this(semantic, componentType, components, count, data, null);
        }

        /**
         * Constructor of an attribute with a name, which makes descriptors 40 bytes long.
         *
         * @param semantic      semantic.
         * @param componentType component type.
         * @param components    components per element.
         * @param count         number of elements.
         * @param data          array data.
         * @param name          name, or null.
         */
        Attribute(final int semantic, final int componentType, final int components, final int count,
                  final byte[] data, final String name) {
            this.semantic = semantic;
            this.componentType = componentType;
            this.components = components;
            this.count = count;
            this.data = data;
            this.name = name;
        }
    }

    /**
     * Chunk to be written.
     */
    public static final class Chunk {

        /**
         * Positions (x, y, z per vertex), or null.
         */
        private float[] positions;

        /**
         * Normals (x, y, z per vertex), or null.
         */
        private float[] normals;

        /**
         * Texture coordinates (u, v per vertex), or null.
         */
        private float[] textureCoordinates;

        /**
         * Colours as unsigned bytes, or null.
         */
        private byte[] colors;

        /**
         * Components per colour (3 or 4).
         */
        private int colorComponents = XYZ;

        /**
         * Indices, or null for a point cloud.
         */
        private int[] indices;

        /**
         * Width in bits of the stored indices (16 or 32).
         */
        private int indexBits = BITS_16;

        /**
         * Component type of the stored indices, or -1 to derive it from the width.
         */
        private int indexComponentType = -1;

        /**
         * Primitive type, or -1 to derive it from the indices.
         */
        private int primitiveType = -1;

        /**
         * Material index.
         */
        private int materialIndex = -1;

        /**
         * Bounding box, or null to compute it from the positions.
         */
        private float[] boundingBox;

        /**
         * Name of the chunk, or null.
         */
        private String name;

        /**
         * Second texture coordinates (u, v per vertex), or null.
         */
        private float[] secondTextureCoordinates;

        /**
         * Float colours, or null.
         */
        private float[] floatColors;

        /**
         * Values of the transform (column-major), or null.
         */
        private double[] transform;

        /**
         * Named attributes, written as semantic 10.
         */
        private final List<NamedAttribute> namedAttributes = new ArrayList<>();

        /**
         * Unknown attributes appended after the known ones.
         */
        private final List<Attribute> extraAttributes = new ArrayList<>();

        /**
         * Extra bytes appended to every descriptor (larger descriptors).
         */
        private int descriptorExtra;

        /**
         * Field overwrites.
         */
        private final List<Patch> patches = new ArrayList<>();

        /**
         * Creates a chunk made of one triangle with 16-bit indices and without material.
         *
         * @return the chunk.
         */
        public static Chunk triangle() {
            return new Chunk()
                    .positions(new float[]{0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f})
                    .indices(0, 1, 2);
        }

        /**
         * Creates a chunk made of a grid of triangles, with positions, normals and texture coordinates. Triangle
         * {@code t} uses vertices {@code 3t}, {@code 3t + 1} and {@code 3t + 2}.
         *
         * @param triangles number of triangles.
         * @return the chunk.
         */
        public static Chunk triangles(final int triangles) {
            final var vertices = triangles * TRIANGLE_VERTICES;
            final var p = new float[vertices * XYZ];
            final var n = new float[vertices * XYZ];
            final var t = new float[vertices * UV];
            final var idx = new int[vertices];
            for (var i = 0; i < vertices; i++) {
                p[i * XYZ] = i;
                p[i * XYZ + 1] = i % TRIANGLE_VERTICES;
                p[i * XYZ + 2] = -i;
                n[i * XYZ + 2] = 1.0f;
                t[i * UV] = 1.0f / (i + 1);
                t[i * UV + 1] = i;
                idx[i] = i;
            }
            return new Chunk().positions(p).normals(n).textureCoordinates(t).indices(idx);
        }

        /**
         * Creates a point cloud (no indices) from positions.
         *
         * @param positions x, y, z of each point.
         * @return the chunk.
         */
        public static Chunk pointCloud(final float... positions) {
            return new Chunk().positions(positions);
        }

        /**
         * Sets the positions.
         *
         * @param values x, y, z of each vertex, or null to omit the array.
         * @return this instance.
         */
        public Chunk positions(final float... values) {
            positions = values;
            return this;
        }

        /**
         * Sets the normals.
         *
         * @param values x, y, z of each vertex, or null to omit the array.
         * @return this instance.
         */
        public Chunk normals(final float... values) {
            normals = values;
            return this;
        }

        /**
         * Sets the texture coordinates.
         *
         * @param values u, v of each vertex, or null to omit the array.
         * @return this instance.
         */
        public Chunk textureCoordinates(final float... values) {
            textureCoordinates = values;
            return this;
        }

        /**
         * Sets the colours.
         *
         * @param components number of components per colour (3 or 4).
         * @param values     unsigned byte values (0-255).
         * @return this instance.
         */
        public Chunk colors(final int components, final int... values) {
            colorComponents = components;
            colors = new byte[values.length];
            for (var i = 0; i < values.length; i++) {
                colors[i] = (byte) values[i];
            }
            return this;
        }

        /**
         * Sets the name of the chunk, written as UTF-8 bytes.
         *
         * @param value name, or null to omit the array.
         * @return this instance.
         */
        public Chunk name(final String value) {
            name = value;
            return this;
        }

        /**
         * Sets the second texture coordinates.
         *
         * @param values u, v of each vertex, or null to omit the array.
         * @return this instance.
         */
        public Chunk secondTextureCoordinates(final float... values) {
            secondTextureCoordinates = values;
            return this;
        }

        /**
         * Sets the float colours, which use the number of components of the colours.
         *
         * @param components number of components per colour (3 or 4).
         * @param values     float values.
         * @return this instance.
         */
        public Chunk floatColors(final int components, final float... values) {
            colorComponents = components;
            floatColors = values;
            return this;
        }

        /**
         * Sets the transform.
         *
         * @param values values of the 4x4 matrix in column-major order (any length can be given to build corrupted
         *               files), or null to omit the array.
         * @return this instance.
         */
        public Chunk transform(final double... values) {
            transform = values;
            return this;
        }

        /**
         * Adds a named attribute of floats (semantic 10), which makes descriptors 40 bytes long.
         *
         * @param attributeName name of the attribute.
         * @param components    components per vertex.
         * @param values        values.
         * @return this instance.
         */
        public Chunk namedAttribute(final String attributeName, final int components, final float... values) {
            namedAttributes.add(new NamedAttribute(attributeName, components, values));
            return this;
        }

        /**
         * Sets the indices (triangles unless the primitive type is changed).
         *
         * @param values indices, or null for a point cloud.
         * @return this instance.
         */
        public Chunk indices(final int... values) {
            indices = values;
            return this;
        }

        /**
         * Sets the width of the stored indices. The component type is unsigned short or unsigned int.
         *
         * @param bits 16 or 32.
         * @return this instance.
         */
        public Chunk indexBits(final int bits) {
            indexBits = bits;
            return this;
        }

        /**
         * Sets the component type of the stored indices, and so the width (5123 is 16 bit, 5121 is 8 bit, 5124
         * and 5125 are 32 bit).
         *
         * @param componentType component type.
         * @return this instance.
         */
        public Chunk indexComponentType(final int componentType) {
            indexComponentType = componentType;
            return this;
        }

        /**
         * Sets the primitive type.
         *
         * @param type primitive type.
         * @return this instance.
         */
        public Chunk primitiveType(final int type) {
            primitiveType = type;
            return this;
        }

        /**
         * Sets the position of the material of the chunk among the materials of the file.
         *
         * @param index material index, or -1.
         * @return this instance.
         */
        public Chunk materialIndex(final int index) {
            materialIndex = index;
            return this;
        }

        /**
         * Sets the bounding box instead of computing it from the positions.
         *
         * @param box min x, y, z and max x, y, z.
         * @return this instance.
         */
        public Chunk boundingBox(final float... box) {
            boundingBox = box;
            return this;
        }

        /**
         * Appends an attribute, which readers may not know.
         *
         * @param attribute attribute to append.
         * @return this instance.
         */
        public Chunk addAttribute(final Attribute attribute) {
            extraAttributes.add(attribute);
            return this;
        }

        /**
         * Appends bytes to every descriptor, so that the descriptor size is larger than 32.
         *
         * @param extra number of extra bytes.
         * @return this instance.
         */
        public Chunk descriptorExtra(final int extra) {
            descriptorExtra = extra;
            return this;
        }

        /**
         * Overwrites a field of the section.
         *
         * @param field field.
         * @param value value to write.
         * @return this instance.
         */
        public Chunk setField(final ChunkField field, final long value) {
            patches.add(new Patch(-1, field.offset, field.size, value));
            return this;
        }

        /**
         * Overwrites a field of an attribute descriptor.
         *
         * @param attribute position of the descriptor among the attributes (known attributes are written in the
         *                  order positions, normals, texture coordinates, colours, indices, name, second texture
         *                  coordinates, float colours, transform, named attributes, then unknown ones).
         * @param field     field.
         * @param value     value to write.
         * @return this instance.
         */
        public Chunk setDescriptorField(final int attribute, final DescriptorField field, final long value) {
            patches.add(new Patch(attribute, field.offset, field.size, value));
            return this;
        }

        /**
         * Gets the number of vertices.
         *
         * @return number of vertices.
         */
        public int getVertexCount() {
            return positions != null ? positions.length / XYZ : 0;
        }

        /**
         * Gets the bounding box that is written for this chunk.
         *
         * @return min x, y, z and max x, y, z.
         */
        float[] getBoundingBox() {
            if (boundingBox != null) {
                return boundingBox;
            }
            final var box = new float[BOX_FLOATS];
            if (positions == null || positions.length == 0) {
                return box;
            }
            for (var i = 0; i < XYZ; i++) {
                box[i] = Float.POSITIVE_INFINITY;
                box[i + XYZ] = Float.NEGATIVE_INFINITY;
            }
            for (var i = 0; i < positions.length; i++) {
                final var axis = i % XYZ;
                box[axis] = Math.min(box[axis], positions[i]);
                box[axis + XYZ] = Math.max(box[axis + XYZ], positions[i]);
            }
            return box;
        }
    }

    /**
     * Material property to be written.
     */
    public static final class Property {

        /**
         * Tag.
         */
        private final int tag;

        /**
         * Component type.
         */
        private final int componentType;

        /**
         * Component count.
         */
        private final int componentCount;

        /**
         * Data, before padding.
         */
        private final byte[] data;

        /**
         * Constructor.
         *
         * @param tag            tag.
         * @param componentType  component type.
         * @param componentCount component count.
         * @param data           data, which is padded to 8 bytes when written.
         */
        public Property(final int tag, final int componentType, final int componentCount, final byte[] data) {
            this.tag = tag;
            this.componentType = componentType;
            this.componentCount = componentCount;
            this.data = data;
        }
    }

    /**
     * Material to be written.
     */
    public static final class Material {

        /**
         * Material id.
         */
        private final int id;

        /**
         * Properties in order.
         */
        private final List<Property> properties = new ArrayList<>();

        /**
         * Field overwrites.
         */
        private final List<Patch> patches = new ArrayList<>();

        /**
         * Constructor.
         *
         * @param id material id.
         */
        public Material(final int id) {
            this.id = id;
        }

        /**
         * Adds the ambient colour.
         *
         * @param r red (0-255).
         * @param g green (0-255).
         * @param b blue (0-255).
         * @return this instance.
         */
        public Material ambient(final int r, final int g, final int b) {
            return add(color(TAG_AMBIENT_COLOR, r, g, b));
        }

        /**
         * Adds the diffuse colour.
         *
         * @param r red (0-255).
         * @param g green (0-255).
         * @param b blue (0-255).
         * @return this instance.
         */
        public Material diffuse(final int r, final int g, final int b) {
            return add(color(TAG_DIFFUSE_COLOR, r, g, b));
        }

        /**
         * Adds the specular colour.
         *
         * @param r red (0-255).
         * @param g green (0-255).
         * @param b blue (0-255).
         * @return this instance.
         */
        public Material specular(final int r, final int g, final int b) {
            return add(color(TAG_SPECULAR_COLOR, r, g, b));
        }

        /**
         * Adds the specular coefficient.
         *
         * @param value specular coefficient.
         * @param order byte order of the file.
         * @return this instance.
         */
        public Material specularCoefficient(final float value, final ByteOrder order) {
            final var data = ByteBuffer.allocate(FLOAT_SIZE).order(order).putFloat(value).array();
            return add(new Property(TAG_SPECULAR_COEFFICIENT, COMPONENT_FLOAT, 1, data));
        }

        /**
         * Adds the transparency.
         *
         * @param value transparency (0-255).
         * @return this instance.
         */
        public Material transparency(final int value) {
            return add(new Property(TAG_TRANSPARENCY, COMPONENT_UNSIGNED_BYTE, 1, new byte[]{(byte) value}));
        }

        /**
         * Adds the illumination.
         *
         * @param value illumination.
         * @param order byte order of the file.
         * @return this instance.
         */
        public Material illumination(final int value, final ByteOrder order) {
            final var data = ByteBuffer.allocate(INT_SIZE).order(order).putInt(value).array();
            return add(new Property(TAG_ILLUMINATION, COMPONENT_INT, 1, data));
        }

        /**
         * Adds a texture property (ambient, diffuse, specular, alpha or bump).
         *
         * @param tag       tag of the property (16 to 20).
         * @param textureId texture id.
         * @param width     width.
         * @param height    height.
         * @param order     byte order of the file.
         * @return this instance.
         */
        public Material texture(final int tag, final int textureId, final int width, final int height,
                         final ByteOrder order) {
            final var data = ByteBuffer.allocate(XYZ * INT_SIZE).order(order).putInt(textureId).putInt(width)
                    .putInt(height).array();
            return add(new Property(tag, COMPONENT_INT, XYZ, data));
        }

        /**
         * Adds a property of floats.
         *
         * @param tag    tag of the property.
         * @param order  byte order of the file.
         * @param values values of the property.
         * @return this instance.
         */
        public Material floats(final int tag, final ByteOrder order, final float... values) {
            final var data = new byte[values.length * FLOAT_SIZE];
            ByteBuffer.wrap(data).order(order).asFloatBuffer().put(values);
            return add(new Property(tag, COMPONENT_FLOAT, values.length, data));
        }

        /**
         * Adds a property of integers.
         *
         * @param tag    tag of the property.
         * @param order  byte order of the file.
         * @param values values of the property.
         * @return this instance.
         */
        public Material ints(final int tag, final ByteOrder order, final int... values) {
            final var data = new byte[values.length * INT_SIZE];
            ByteBuffer.wrap(data).order(order).asIntBuffer().put(values);
            return add(new Property(tag, COMPONENT_INT, values.length, data));
        }

        /**
         * Adds the double-sided flag.
         *
         * @param value true or false.
         * @return this instance.
         */
        public Material doubleSided(final boolean value) {
            return add(new Property(TAG_DOUBLE_SIDED, COMPONENT_UNSIGNED_BYTE, 1, new byte[]{(byte) (value ? 1 : 0)}));
        }

        /**
         * Adds the scale and offset of a texture, written after the texture.
         *
         * @param textureTag tag of the texture (16 to 26).
         * @param order      byte order of the file.
         * @param scaleU     scale u.
         * @param scaleV     scale v.
         * @param offsetU    offset u.
         * @param offsetV    offset v.
         * @return this instance.
         */
        public Material scaleAndOffset(final int textureTag, final ByteOrder order, final float scaleU,
                final float scaleV,
                                final float offsetU, final float offsetV) {
            return floats(textureTag + SCALE_OFFSET_DELTA, order, scaleU, scaleV, offsetU, offsetV);
        }

        /**
         * Adds the wrap modes and texture coordinates set of a texture, written after the texture.
         *
         * @param textureTag tag of the texture (16 to 26).
         * @param order      byte order of the file.
         * @param wrapU      wrap mode u (0 repeat, 1 clamp, 2 mirror).
         * @param wrapV      wrap mode v.
         * @param set        texture coordinates set.
         * @return this instance.
         */
        public Material wrap(final int textureTag, final ByteOrder order, final int wrapU, final int wrapV,
                final int set) {
            return ints(textureTag + WRAP_DELTA, order, wrapU, wrapV, set);
        }

        /**
         * Adds any property, including unknown ones.
         *
         * @param property property to add.
         * @return this instance.
         */
        public Material add(final Property property) {
            properties.add(property);
            return this;
        }

        /**
         * Overwrites a field of the section.
         *
         * @param field field.
         * @param value value to write.
         * @return this instance.
         */
        public Material setField(final MaterialField field, final long value) {
            patches.add(new Patch(-1, field.offset, field.size, value));
            return this;
        }

        /**
         * Overwrites a field of a property.
         *
         * @param property position of the property.
         * @param field    field.
         * @param value    value to write.
         * @return this instance.
         */
        public Material setPropertyField(final int property, final PropertyField field, final long value) {
            patches.add(new Patch(property, field.offset, field.size, value));
            return this;
        }

        /**
         * Creates a colour property.
         *
         * @param tag tag.
         * @param r   red.
         * @param g   green.
         * @param b   blue.
         * @return the property.
         */
        private static Property color(final int tag, final int r, final int g, final int b) {
            return new Property(tag, COMPONENT_UNSIGNED_BYTE, XYZ, new byte[]{(byte) r, (byte) g, (byte) b});
        }
    }

    /**
     * Texture to be written.
     */
    public static final class Texture {

        /**
         * Texture id.
         */
        private final int id;

        /**
         * Width.
         */
        private final int width;

        /**
         * Height.
         */
        private final int height;

        /**
         * Image bytes.
         */
        private final byte[] image;

        /**
         * Extra bytes between the header of the section and the image (larger header).
         */
        private int headerExtra;

        /**
         * Field overwrites.
         */
        private final List<Patch> patches = new ArrayList<>();

        /**
         * Constructor.
         *
         * @param id     texture id.
         * @param width  width.
         * @param height height.
         * @param image  image bytes.
         */
        public Texture(final int id, final int width, final int height, final byte[] image) {
            this.id = id;
            this.width = width;
            this.height = height;
            this.image = image;
        }

        /**
         * Makes the header of the section larger than 24 bytes.
         *
         * @param extra number of extra bytes.
         * @return this instance.
         */
        public Texture headerExtra(final int extra) {
            headerExtra = extra;
            return this;
        }

        /**
         * Overwrites a field of the section.
         *
         * @param field field.
         * @param value value to write.
         * @return this instance.
         */
        public Texture setField(final TextureField field, final long value) {
            patches.add(new Patch(-1, field.offset, field.size, value));
            return this;
        }
    }

    /**
     * Overwrites a field of a section. The item is -1 for a field of the section itself, or the index of the
     * descriptor or property that contains the field.
     *
     * @param item   item index, or -1.
     * @param offset offset of the field from the start of the item.
     * @param size   size of the field in bytes (1, 2, 4 or 8).
     * @param value  value to write.
     */
    private record Patch(int item, int offset, int size, long value) {
    }

    /**
     * Named attribute of floats of a chunk.
     *
     * @param name       name.
     * @param components components per vertex.
     * @param values     values.
     */
    private record NamedAttribute(String name, int components, float[] values) {
    }

    /**
     * Section that readers do not know.
     */
    private record UnknownSection(int type, byte[] payload) {
    }
}
