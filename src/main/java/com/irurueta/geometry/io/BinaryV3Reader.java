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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.Arrays;
import java.util.zip.CRC32;

/**
 * Reads the sections of a binary v3 file.
 * <p>
 * The table of contents is never kept in memory: the entry of a chunk, material or texture is read when it is needed.
 * Every offset, size and count of the file is validated with {@code long} arithmetic before memory is allocated, and
 * any violation is reported as a {@link LoaderException}. Arrays are read through a single reusable buffer of
 * {@link #BUFFER_SIZE} bytes and its typed views, so each array exists in the heap only once, and arrays larger than
 * 2 GB of file data can be read.
 * <p>
 * This class is not thread safe, and uses the reader of its loader, so its methods must not be interleaved with other
 * uses of that reader.
 */
final class BinaryV3Reader {

    /**
     * Size of the reusable buffer, in bytes.
     */
    static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Message of the exception when the table of contents is not inside the file.
     */
    private static final String TOC_OUT_OF_FILE = "Table of contents out of the file";

    /**
     * Message of the exception when a material property is not inside its section.
     */
    private static final String PROPERTY_OUT_OF_SECTION = "Material property out of the section";

    /**
     * Mask to convert a signed {@code int} into the {@code long} that holds the unsigned value.
     */
    private static final long UNSIGNED_INT_MASK = 0xffffffffL;

    /**
     * Mask to convert a signed {@code byte} into the {@code int} that holds the unsigned value.
     */
    private static final int UNSIGNED_BYTE_MASK = 0xff;

    /**
     * Mask to convert a signed {@code short} into the {@code int} that holds the unsigned value.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * Offset of the vertex count in a chunk section.
     */
    private static final int CHUNK_VERTEX_COUNT_OFFSET = 0;

    /**
     * Offset of the index count in a chunk section.
     */
    private static final int CHUNK_INDEX_COUNT_OFFSET = 4;

    /**
     * Offset of the primitive type in a chunk section.
     */
    private static final int CHUNK_PRIMITIVE_OFFSET = 8;

    /**
     * Offset of the material index in a chunk section.
     */
    private static final int CHUNK_MATERIAL_OFFSET = 12;

    /**
     * Offset of the bounding box in a chunk section.
     */
    private static final int CHUNK_BOX_OFFSET = 16;

    /**
     * Offset of the attribute count in a chunk section.
     */
    private static final int CHUNK_ATTRIBUTE_COUNT_OFFSET = 40;

    /**
     * Offset of the size of a descriptor in a chunk section.
     */
    private static final int CHUNK_DESCRIPTOR_SIZE_OFFSET = 44;

    /**
     * Offset of the semantic in a descriptor.
     */
    private static final int DESCRIPTOR_SEMANTIC_OFFSET = 0;

    /**
     * Offset of the component type in a descriptor.
     */
    private static final int DESCRIPTOR_TYPE_OFFSET = 4;

    /**
     * Offset of the number of components per element in a descriptor.
     */
    private static final int DESCRIPTOR_COMPONENTS_OFFSET = 8;

    /**
     * Offset of the element count in a descriptor.
     */
    private static final int DESCRIPTOR_COUNT_OFFSET = 12;

    /**
     * Offset of the array offset in a descriptor.
     */
    private static final int DESCRIPTOR_OFFSET_OFFSET = 16;

    /**
     * Offset of the array size in a descriptor.
     */
    private static final int DESCRIPTOR_SIZE_OFFSET = 24;

    /**
     * Offset of the material id in a material section.
     */
    private static final int MATERIAL_ID_OFFSET = 0;

    /**
     * Offset of the property count in a material section.
     */
    private static final int MATERIAL_PROPERTY_COUNT_OFFSET = 4;

    /**
     * Offset of the component type in a property header.
     */
    private static final int PROPERTY_TYPE_OFFSET = 4;

    /**
     * Offset of the component count in a property header.
     */
    private static final int PROPERTY_COUNT_OFFSET = 8;

    /**
     * Offset of the texture id in a texture section.
     */
    private static final int TEXTURE_ID_OFFSET = 0;

    /**
     * Offset of the width in a texture section.
     */
    private static final int TEXTURE_WIDTH_OFFSET = 4;

    /**
     * Offset of the height in a texture section.
     */
    private static final int TEXTURE_HEIGHT_OFFSET = 8;

    /**
     * Offset of the size of the header in a texture section.
     */
    private static final int TEXTURE_HEADER_SIZE_OFFSET = 12;

    /**
     * Offset of the image length in a texture section.
     */
    private static final int TEXTURE_IMAGE_LENGTH_OFFSET = 16;

    /**
     * Number of components of a position or a normal.
     */
    private static final int XYZ_COMPONENTS = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int UV_COMPONENTS = 2;

    /**
     * Maximum number of components of a colour.
     */
    private static final int MAX_COLOR_COMPONENTS = 4;

    /**
     * Number of floats of a bounding box.
     */
    private static final int BOX_FLOATS = 6;

    /**
     * Number of bytes of a colour property (red, green and blue).
     */
    private static final int COLOR_PROPERTY_COMPONENTS = 3;

    /**
     * Number of components of a texture property (id, width and height).
     */
    private static final int TEXTURE_PROPERTY_COMPONENTS = 3;

    /**
     * Index of the green component of a colour property.
     */
    private static final int GREEN = 1;

    /**
     * Index of the blue component of a colour property.
     */
    private static final int BLUE = 2;

    /**
     * Offset of the width in the data of a texture property.
     */
    private static final int PROPERTY_TEXTURE_WIDTH_OFFSET = 4;

    /**
     * Offset of the height in the data of a texture property.
     */
    private static final int PROPERTY_TEXTURE_HEIGHT_OFFSET = 8;

    /**
     * Number of bytes of the component types that have a size of one byte.
     */
    private static final int ONE_BYTE = 1;

    /**
     * Number of bytes of the component types that have a size of two bytes.
     */
    private static final int TWO_BYTES = 2;

    /**
     * Number of bytes of the component types that have a size of four bytes.
     */
    private static final int FOUR_BYTES = 4;

    /**
     * Reader of the file.
     */
    private final AbstractFileReaderAndWriter reader;

    /**
     * Length of the file, in bytes.
     */
    private final long fileLength;

    /**
     * Handler notified of the progress of the reading.
     */
    private final ProgressHandler progressHandler;

    /**
     * Reusable buffer.
     */
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /**
     * View of {@link #buffer}, in the byte order of the file.
     */
    private final ByteBuffer byteBuffer = ByteBuffer.wrap(buffer);

    /**
     * Float view of {@link #byteBuffer}.
     */
    private FloatBuffer floatView;

    /**
     * Short view of {@link #byteBuffer}.
     */
    private ShortBuffer shortView;

    /**
     * Int view of {@link #byteBuffer}.
     */
    private IntBuffer intView;

    /**
     * Indicates whether sections have a CRC32.
     */
    private boolean crcEnabled;

    /**
     * Size of the header of the file.
     */
    private long headerSize;

    /**
     * Offset of the table of contents.
     */
    private long tocOffset;

    /**
     * Size of an entry of the table of contents.
     */
    private long entrySize;

    /**
     * Number of chunks.
     */
    private long chunkCount;

    /**
     * Number of materials.
     */
    private long materialCount;

    /**
     * Number of textures.
     */
    private long textureCount;

    /**
     * Materials read by {@link #readMaterials()}, shared by the chunks that refer to them.
     */
    private Material[] materials = new Material[0];

    /**
     * Offset of the last entry read.
     */
    private long entryOffset;

    /**
     * Size of the last entry read.
     */
    private long entryDataSize;

    /**
     * CRC32 of the last entry read.
     */
    private long entryCrc;

    /**
     * Constructor.
     *
     * @param reader          reader of the file, which is used as it is.
     * @param fileLength      length of the file, in bytes.
     * @param progressHandler handler notified of the progress of the reading.
     */
    BinaryV3Reader(final AbstractFileReaderAndWriter reader, final long fileLength,
                   final ProgressHandler progressHandler) {
        this.reader = reader;
        this.fileLength = fileLength;
        this.progressHandler = progressHandler;
        setOrder(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Gets the number of chunks of the file. It is only available after {@link #readHeader()}.
     *
     * @return number of chunks.
     */
    long getChunkCount() {
        return chunkCount;
    }

    /**
     * Gets the position of the last section whose entry has been read.
     *
     * @return offset of the section in the file.
     */
    long getSectionOffset() {
        return entryOffset;
    }

    /**
     * Gets the size of the last section whose entry has been read.
     *
     * @return size in bytes.
     */
    long getSectionSize() {
        return entryDataSize;
    }

    /**
     * Reads and validates the header. The table of contents is checked to be within the file, and its CRC32 is
     * verified when the file has one.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the header is not valid.
     */
    void readHeader() throws IOException, LoaderException {
        if (fileLength < BinaryV3Format.HEADER_SIZE) {
            throw new LoaderException("File is too short to contain a header");
        }

        reader.seek(0);
        readFully(BinaryV3Format.HEADER_SIZE);

        if (!Arrays.equals(buffer, 0, BinaryV3Format.MAGIC_LENGTH, BinaryV3Format.MAGIC, 0,
                BinaryV3Format.MAGIC_LENGTH)) {
            throw new LoaderException("Invalid magic bytes");
        }
        if (buffer[BinaryV3Format.HEADER_VERSION_OFFSET] != BinaryV3Format.VERSION) {
            throw new LoaderException("Unsupported version " + buffer[BinaryV3Format.HEADER_VERSION_OFFSET]);
        }
        final var order = switch (buffer[BinaryV3Format.HEADER_BYTE_ORDER_OFFSET]) {
            case BinaryV3Format.LITTLE_ENDIAN -> ByteOrder.LITTLE_ENDIAN;
            case BinaryV3Format.BIG_ENDIAN -> ByteOrder.BIG_ENDIAN;
            default -> throw new LoaderException("Invalid byte order");
        };
        setOrder(order);

        crcEnabled = (byteBuffer.getShort(BinaryV3Format.HEADER_FLAGS_OFFSET) & BinaryV3Format.FLAG_CRC) != 0;
        headerSize = unsigned(BinaryV3Format.HEADER_SIZE_OFFSET);
        if (headerSize < BinaryV3Format.HEADER_SIZE || headerSize > fileLength) {
            throw new LoaderException("Invalid header size " + headerSize);
        }
        tocOffset = byteBuffer.getLong(BinaryV3Format.HEADER_TOC_OFFSET_OFFSET);
        if (tocOffset < headerSize || tocOffset > fileLength) {
            throw new LoaderException(TOC_OUT_OF_FILE);
        }
        if (byteBuffer.getLong(BinaryV3Format.HEADER_FILE_LENGTH_OFFSET) != fileLength) {
            throw new LoaderException("The file is truncated or its length is not the declared one");
        }
        final var entryCount = unsigned(BinaryV3Format.HEADER_ENTRY_COUNT_OFFSET);
        entrySize = unsigned(BinaryV3Format.HEADER_ENTRY_SIZE_OFFSET);
        if (entrySize < BinaryV3Format.ENTRY_SIZE) {
            throw new LoaderException("Invalid entry size " + entrySize);
        }
        if (entryCount > (fileLength - tocOffset) / entrySize) {
            throw new LoaderException(TOC_OUT_OF_FILE);
        }
        chunkCount = unsigned(BinaryV3Format.HEADER_CHUNK_COUNT_OFFSET);
        materialCount = unsigned(BinaryV3Format.HEADER_MATERIAL_COUNT_OFFSET);
        textureCount = unsigned(BinaryV3Format.HEADER_TEXTURE_COUNT_OFFSET);
        if (chunkCount + materialCount + textureCount > entryCount) {
            throw new LoaderException("The table of contents has less entries than sections");
        }
        if (materialCount > ChunkArrays.MAX_ARRAY_LENGTH) {
            throw new LoaderException("Too many materials " + materialCount);
        }
        final var tocCrc = unsigned(BinaryV3Format.HEADER_TOC_CRC_OFFSET);
        materials = new Material[0];

        if (crcEnabled) {
            verifyCrc(tocCrc, tocOffset, entryCount * entrySize, "table of contents");
        }
    }

    /**
     * Reads every material, so that chunks share them. It must be called after {@link #readHeader()}.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a material is not valid.
     */
    void readMaterials() throws IOException, LoaderException {
        final var result = new Material[(int) materialCount];
        for (var i = 0; i < result.length; i++) {
            readEntry(chunkCount + i, BinaryV3Format.SECTION_MATERIAL);
            verifyEntryCrc("material " + i);
            result[i] = readMaterial();
        }
        materials = result;
    }

    /**
     * Reads every texture, passing it to a handler that finds the reader positioned at the first byte of the image.
     * It must be called after {@link #readHeader()}.
     *
     * @param handler handler of the textures.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a texture is not valid, or the handler fails.
     */
    void readTextures(final TextureHandler handler) throws IOException, LoaderException {
        for (var i = 0L; i < textureCount; i++) {
            readEntry(chunkCount + materialCount + i, BinaryV3Format.SECTION_TEXTURE);
            verifyEntryCrc("texture " + i);
            if (entryDataSize < BinaryV3Format.TEXTURE_HEADER_SIZE) {
                throw new LoaderException("Texture section is too small");
            }
            final var sectionOffset = entryOffset;
            final var sectionSize = entryDataSize;
            reader.seek(sectionOffset);
            readFully(BinaryV3Format.TEXTURE_HEADER_SIZE);
            final var id = byteBuffer.getInt(TEXTURE_ID_OFFSET);
            final var width = byteBuffer.getInt(TEXTURE_WIDTH_OFFSET);
            final var height = byteBuffer.getInt(TEXTURE_HEIGHT_OFFSET);
            final var textureHeaderSize = unsigned(TEXTURE_HEADER_SIZE_OFFSET);
            final var imageLength = byteBuffer.getLong(TEXTURE_IMAGE_LENGTH_OFFSET);
            if (textureHeaderSize < BinaryV3Format.TEXTURE_HEADER_SIZE || textureHeaderSize > sectionSize
                    || imageLength < 0 || imageLength > sectionSize - textureHeaderSize) {
                throw new LoaderException("Invalid texture header");
            }
            reader.seek(sectionOffset + textureHeaderSize);
            handler.onTexture(id, width, height, imageLength);
        }
    }

    /**
     * Reads the description of a chunk, without reading its arrays. It must be called after
     * {@link #readHeader()} and {@link #readMaterials()}.
     *
     * @param index position of the chunk, from zero.
     * @return description of the chunk.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is not valid.
     */
    ChunkSplitter.StoredChunk readStoredChunk(final long index) throws IOException, LoaderException {
        readEntry(index, BinaryV3Format.SECTION_CHUNK);
        verifyEntryCrc("chunk " + index);
        final var sectionOffset = entryOffset;
        final var sectionSize = entryDataSize;
        if (sectionSize < BinaryV3Format.CHUNK_HEADER_SIZE) {
            throw new LoaderException("Chunk section is too small");
        }

        reader.seek(sectionOffset);
        readFully(BinaryV3Format.CHUNK_HEADER_SIZE);
        final var vertexCount = unsigned(CHUNK_VERTEX_COUNT_OFFSET);
        final var indexCount = unsigned(CHUNK_INDEX_COUNT_OFFSET);
        final var primitive = unsigned(CHUNK_PRIMITIVE_OFFSET);
        final var materialIndex = byteBuffer.getInt(CHUNK_MATERIAL_OFFSET);
        final var attributeCount = unsigned(CHUNK_ATTRIBUTE_COUNT_OFFSET);
        final var descriptorSize = unsigned(CHUNK_DESCRIPTOR_SIZE_OFFSET);
        if (primitive != BinaryV3Format.PRIMITIVE_POINTS && primitive != BinaryV3Format.PRIMITIVE_TRIANGLES) {
            throw new LoaderException("Unsupported primitive type " + primitive);
        }
        if (materialIndex < BinaryV3Format.NO_MATERIAL || materialIndex >= materials.length) {
            throw new LoaderException("Invalid material index " + materialIndex);
        }
        if (descriptorSize < BinaryV3Format.DESCRIPTOR_SIZE
                || attributeCount > (sectionSize - BinaryV3Format.CHUNK_HEADER_SIZE) / descriptorSize) {
            throw new LoaderException("Invalid attribute descriptors");
        }

        final var box = new float[BOX_FLOATS];
        for (var i = 0; i < BOX_FLOATS; i++) {
            box[i] = byteBuffer.getFloat(CHUNK_BOX_OFFSET + i * Float.BYTES);
        }
        final var material = materialIndex != BinaryV3Format.NO_MATERIAL ? materials[materialIndex] : null;
        final var primitiveSize = primitive == BinaryV3Format.PRIMITIVE_TRIANGLES ? ChunkSplitter.TRIANGLE_SIZE : 1;

        final var descriptors = readDescriptors(sectionOffset, sectionSize, vertexCount, indexCount, attributeCount,
                descriptorSize);
        return new ChunkSplitter.StoredChunk(material, box, vertexCount, indexCount, primitiveSize,
                byteBuffer.order(), descriptors[BinaryV3Format.SEMANTIC_POSITIONS],
                descriptors[BinaryV3Format.SEMANTIC_COLORS], descriptors[BinaryV3Format.SEMANTIC_INDICES],
                descriptors[BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES], descriptors[BinaryV3Format.SEMANTIC_NORMALS]);
    }

    /**
     * Reads a chunk. It must be called after {@link #readHeader()} and {@link #readMaterials()}.
     *
     * @param index position of the chunk, from zero.
     * @return the chunk.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is not valid.
     */
    DataChunk readChunk(final long index) throws IOException, LoaderException {
        return readChunk(readStoredChunk(index));
    }

    /**
     * Reads the arrays of a chunk whose description has been read with {@link #readStoredChunk(long)}.
     *
     * @param stored description of the chunk.
     * @return the chunk.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is not valid.
     */
    DataChunk readChunk(final ChunkSplitter.StoredChunk stored) throws IOException, LoaderException {
        final var chunk = new DataChunk();
        final var box = stored.box();
        chunk.setMinX(box[0]);
        chunk.setMinY(box[1]);
        chunk.setMinZ(box[2]);
        chunk.setMaxX(box[XYZ_COMPONENTS]);
        chunk.setMaxY(box[XYZ_COMPONENTS + 1]);
        chunk.setMaxZ(box[XYZ_COMPONENTS + 2]);
        chunk.setMaterial(stored.material());

        var descriptor = stored.positions();
        if (descriptor != null) {
            chunk.setVerticesCoordinatesData(readFloats(descriptor));
            notifyProgress();
        }
        descriptor = stored.colors();
        if (descriptor != null) {
            chunk.setColorData(readColors(descriptor));
            chunk.setColorComponents(descriptor.components());
            notifyProgress();
        }
        descriptor = stored.indices();
        if (descriptor != null) {
            chunk.setIndicesData(readIndices(descriptor, stored.vertexCount()));
            notifyProgress();
        }
        descriptor = stored.texCoords();
        if (descriptor != null) {
            chunk.setTextureCoordinatesData(readFloats(descriptor));
            notifyProgress();
        }
        descriptor = stored.normals();
        if (descriptor != null) {
            chunk.setNormalsData(readFloats(descriptor));
            notifyProgress();
        }

        return chunk;
    }

    /**
     * Sets the byte order of the file, and the views of the buffer.
     *
     * @param order byte order of the file.
     */
    private void setOrder(final ByteOrder order) {
        byteBuffer.order(order);
        floatView = byteBuffer.asFloatBuffer();
        shortView = byteBuffer.asShortBuffer();
        intView = byteBuffer.asIntBuffer();
    }

    /**
     * Gets an unsigned 32-bit value of the buffer.
     *
     * @param offset offset in the buffer.
     * @return value.
     */
    private long unsigned(final int offset) {
        return byteBuffer.getInt(offset) & UNSIGNED_INT_MASK;
    }

    /**
     * Gets an unsigned 8-bit value of the buffer.
     *
     * @param offset offset in the buffer.
     * @return value.
     */
    private short unsignedByte(final int offset) {
        return (short) (buffer[offset] & UNSIGNED_BYTE_MASK);
    }

    /**
     * Notifies the progress of the reading.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void notifyProgress() throws IOException {
        progressHandler.onProgress((float) reader.getPosition() / (float) fileLength);
    }

    /**
     * Fills the first bytes of the buffer from the reader.
     *
     * @param length number of bytes to read, which cannot exceed the size of the buffer.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file ends before.
     */
    private void readFully(final int length) throws IOException, LoaderException {
        var read = 0;
        while (read < length) {
            final var n = reader.read(buffer, read, length - read);
            if (n <= 0) {
                throw new LoaderException("Unexpected end of file");
            }
            read += n;
        }
    }

    /**
     * Verifies a CRC32 over a range of the file, reading it through the buffer.
     *
     * @param expected expected CRC32.
     * @param offset   offset of the range.
     * @param size     size of the range.
     * @param name     name of the range, for the message of the exception.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the CRC32 does not match.
     */
    private void verifyCrc(final long expected, final long offset, final long size, final String name)
            throws IOException, LoaderException {
        final var crc = new CRC32();
        reader.seek(offset);
        var remaining = size;
        while (remaining > 0) {
            final var length = (int) Math.min(remaining, BUFFER_SIZE);
            readFully(length);
            crc.update(buffer, 0, length);
            remaining -= length;
        }
        if (crc.getValue() != expected) {
            throw new LoaderException("Wrong CRC32 of " + name);
        }
    }

    /**
     * Verifies the CRC32 of the last entry read, when the file has CRC32.
     *
     * @param name name of the section, for the message of the exception.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the CRC32 does not match.
     */
    private void verifyEntryCrc(final String name) throws IOException, LoaderException {
        if (crcEnabled) {
            verifyCrc(entryCrc, entryOffset, entryDataSize, name);
        }
    }

    /**
     * Reads an entry of the table of contents, which is left in {@link #entryOffset}, {@link #entryDataSize} and
     * {@link #entryCrc} after validation.
     *
     * @param index        position of the entry.
     * @param expectedType expected type of the entry.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the entry is not valid.
     */
    private void readEntry(final long index, final int expectedType) throws IOException, LoaderException {
        reader.seek(tocOffset + index * entrySize);
        readFully(BinaryV3Format.ENTRY_SIZE);
        if (unsigned(0) != expectedType) {
            throw new LoaderException("Unexpected type of section " + unsigned(0) + " in entry " + index);
        }
        entryCrc = unsigned(BinaryV3Format.ENTRY_CRC_OFFSET);
        entryOffset = byteBuffer.getLong(BinaryV3Format.ENTRY_OFFSET_OFFSET);
        entryDataSize = byteBuffer.getLong(BinaryV3Format.ENTRY_SIZE_OFFSET);
        if (entryOffset < headerSize || entryOffset > fileLength || entryDataSize < 0
                || entryDataSize > fileLength - entryOffset) {
            throw new LoaderException("Section of entry " + index + " is out of the file");
        }
    }

    /**
     * Reads the material at the last entry read.
     *
     * @return the material.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the material is not valid.
     */
    private Material readMaterial() throws IOException, LoaderException {
        final var start = entryOffset;
        final var end = entryOffset + entryDataSize;
        if (entryDataSize < BinaryV3Format.MATERIAL_HEADER_SIZE) {
            throw new LoaderException("Material section is too small");
        }
        reader.seek(start);
        readFully(BinaryV3Format.MATERIAL_HEADER_SIZE);
        final var material = new Material();
        material.setId(byteBuffer.getInt(MATERIAL_ID_OFFSET));
        final var propertyCount = unsigned(MATERIAL_PROPERTY_COUNT_OFFSET);

        var position = start + BinaryV3Format.MATERIAL_HEADER_SIZE;
        for (var i = 0L; i < propertyCount; i++) {
            if (end - position < BinaryV3Format.PROPERTY_HEADER_SIZE) {
                throw new LoaderException(PROPERTY_OUT_OF_SECTION);
            }
            reader.seek(position);
            readFully(BinaryV3Format.PROPERTY_HEADER_SIZE);
            final var tag = (int) unsigned(0);
            final var type = (int) unsigned(PROPERTY_TYPE_OFFSET);
            final var count = unsigned(PROPERTY_COUNT_OFFSET);
            final var size = componentSize(type);
            if (size == 0) {
                throw new LoaderException("Unsupported component type " + type + " of a material property");
            }
            final var dataSize = count * size;
            position += BinaryV3Format.PROPERTY_HEADER_SIZE;
            final var paddedSize = BinaryV3Format.align(dataSize);
            if (paddedSize > end - position) {
                throw new LoaderException(PROPERTY_OUT_OF_SECTION);
            }
            readProperty(material, tag, type, count);
            position += paddedSize;
        }
        return material;
    }

    /**
     * Reads the data of a material property, which follows its header, and sets it into the material. Unknown tags
     * are skipped.
     *
     * @param material material to be updated.
     * @param tag      tag of the property.
     * @param type     component type of the property.
     * @param count    number of components of the property.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the property is not valid.
     */
    private void readProperty(final Material material, final int tag, final int type, final long count)
            throws IOException, LoaderException {
        switch (tag) {
            case BinaryV3Format.PROPERTY_AMBIENT_COLOR -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_UNSIGNED_BYTE, COLOR_PROPERTY_COMPONENTS);
                material.setAmbientColor(unsignedByte(0), unsignedByte(GREEN), unsignedByte(BLUE));
            }
            case BinaryV3Format.PROPERTY_DIFFUSE_COLOR -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_UNSIGNED_BYTE, COLOR_PROPERTY_COMPONENTS);
                material.setDiffuseColor(unsignedByte(0), unsignedByte(GREEN), unsignedByte(BLUE));
            }
            case BinaryV3Format.PROPERTY_SPECULAR_COLOR -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_UNSIGNED_BYTE, COLOR_PROPERTY_COMPONENTS);
                material.setSpecularColor(unsignedByte(0), unsignedByte(GREEN), unsignedByte(BLUE));
            }
            case BinaryV3Format.PROPERTY_SPECULAR_COEFFICIENT -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, 1);
                material.setSpecularCoefficient(byteBuffer.getFloat(0));
            }
            case BinaryV3Format.PROPERTY_TRANSPARENCY -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_UNSIGNED_BYTE, 1);
                material.setTransparency(unsignedByte(0));
            }
            case BinaryV3Format.PROPERTY_ILLUMINATION -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_INT, 1);
                final var illumination = Illumination.forValue(byteBuffer.getInt(0));
                if (illumination == null) {
                    throw new LoaderException("Invalid illumination");
                }
                material.setIllumination(illumination);
            }
            case BinaryV3Format.PROPERTY_AMBIENT_TEXTURE ->
                    material.setAmbientTextureMap(
                            readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_DIFFUSE_TEXTURE ->
                    material.setDiffuseTextureMap(
                            readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_SPECULAR_TEXTURE ->
                    material.setSpecularTextureMap(
                            readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_ALPHA_TEXTURE ->
                    material.setAlphaTextureMap(
                            readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_BUMP_TEXTURE ->
                    material.setBumpTextureMap(
                            readTextureProperty(type, count));
            default -> {
                // unknown properties are skipped
            }
        }
    }

    /**
     * Reads the data of a texture property.
     *
     * @param type  component type of the property.
     * @param count number of components of the property.
     * @return texture referred by the property.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the property is not valid.
     */
    private Texture readTextureProperty(final int type, final long count) throws IOException, LoaderException {
        readPropertyData(type, count, BinaryV3Format.TYPE_INT, TEXTURE_PROPERTY_COMPONENTS);
        final var texture = new Texture(byteBuffer.getInt(0));
        texture.setWidth(byteBuffer.getInt(PROPERTY_TEXTURE_WIDTH_OFFSET));
        texture.setHeight(byteBuffer.getInt(PROPERTY_TEXTURE_HEIGHT_OFFSET));
        return texture;
    }

    /**
     * Checks the type and number of components of a known property, and reads its data into the buffer.
     *
     * @param type          component type of the property.
     * @param count         number of components of the property.
     * @param expectedType  expected component type.
     * @param expectedCount expected number of components.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the type or the count are not the expected ones.
     */
    private void readPropertyData(final int type, final long count, final int expectedType, final int expectedCount)
            throws IOException, LoaderException {
        if (type != expectedType || count != expectedCount) {
            throw new LoaderException("Invalid type or number of components of a material property");
        }
        readFully((int) count * componentSize(type));
    }

    /**
     * Reads the descriptors of the arrays of a chunk, validating them. Descriptors of unknown semantics are skipped.
     *
     * @param sectionOffset  offset of the chunk section.
     * @param sectionSize    size of the chunk section.
     * @param vertexCount    number of vertices of the chunk.
     * @param indexCount     number of indices of the chunk.
     * @param attributeCount number of descriptors.
     * @param descriptorSize size of each descriptor.
     * @return descriptors indexed by semantic, with null for the missing ones.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a descriptor is not valid.
     */
    private ChunkSplitter.StoredArray[] readDescriptors(
            final long sectionOffset, final long sectionSize, final long vertexCount, final long indexCount,
            final long attributeCount, final long descriptorSize) throws IOException, LoaderException {
        final var result = new ChunkSplitter.StoredArray[BinaryV3Format.SEMANTIC_INDICES + 1];
        final var tableEnd = BinaryV3Format.CHUNK_HEADER_SIZE + attributeCount * descriptorSize;
        for (var i = 0L; i < attributeCount; i++) {
            reader.seek(sectionOffset + BinaryV3Format.CHUNK_HEADER_SIZE + i * descriptorSize);
            readFully(BinaryV3Format.DESCRIPTOR_SIZE);
            final var semantic = unsigned(DESCRIPTOR_SEMANTIC_OFFSET);
            if (semantic < BinaryV3Format.SEMANTIC_POSITIONS || semantic > BinaryV3Format.SEMANTIC_INDICES) {
                continue;
            }
            final var s = (int) semantic;
            if (result[s] != null) {
                throw new LoaderException("Duplicated attribute " + s);
            }

            final var type = (int) unsigned(DESCRIPTOR_TYPE_OFFSET);
            final var components = unsigned(DESCRIPTOR_COMPONENTS_OFFSET);
            final var count = unsigned(DESCRIPTOR_COUNT_OFFSET);
            final var offset = byteBuffer.getLong(DESCRIPTOR_OFFSET_OFFSET);
            final var size = byteBuffer.getLong(DESCRIPTOR_SIZE_OFFSET);

            final var expectedCount = s == BinaryV3Format.SEMANTIC_INDICES ? indexCount : vertexCount;
            if (count != expectedCount || !isValidComponents(s, components) || !isValidType(s, type)) {
                throw new LoaderException("Invalid attribute " + s);
            }
            final var elementSize = componentSize(type);
            final var elements = count * components;
            if (elements > ChunkArrays.MAX_ARRAY_LENGTH || size != elements * elementSize) {
                throw new LoaderException("Invalid size of attribute " + s);
            }
            if (offset < tableEnd || offset % elementSize != 0 || offset > sectionSize
                    || size > sectionSize - offset) {
                throw new LoaderException("Attribute " + s + " is out of the chunk");
            }

            result[s] = new ChunkSplitter.StoredArray(sectionOffset + offset, (int) elementSize,
                    (int) components, (int) elements);
        }
        return result;
    }

    /**
     * Reads an array of floats.
     *
     * @param descriptor descriptor of the array.
     * @return array.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file ends before.
     */
    private float[] readFloats(final ChunkSplitter.StoredArray descriptor) throws IOException, LoaderException {
        final var result = new float[descriptor.length()];
        reader.seek(descriptor.offset());
        final var step = BUFFER_SIZE / Float.BYTES;
        var done = 0;
        while (done < result.length) {
            final var n = Math.min(result.length - done, step);
            readFully(n * Float.BYTES);
            floatView.clear();
            floatView.get(result, done, n);
            done += n;
        }
        return result;
    }

    /**
     * Reads an array of colours, which are stored as unsigned bytes.
     *
     * @param descriptor descriptor of the array.
     * @return array.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file ends before.
     */
    private short[] readColors(final ChunkSplitter.StoredArray descriptor) throws IOException, LoaderException {
        final var result = new short[descriptor.length()];
        reader.seek(descriptor.offset());
        var done = 0;
        while (done < result.length) {
            final var n = Math.min(result.length - done, BUFFER_SIZE);
            readFully(n);
            for (var i = 0; i < n; i++) {
                result[done + i] = unsignedByte(i);
            }
            done += n;
        }
        return result;
    }

    /**
     * Reads an array of indices, checking that each one is lower than the number of vertices.
     *
     * @param descriptor  descriptor of the array.
     * @param vertexCount number of vertices of the chunk.
     * @return array.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if an index is not lower than the number of vertices, or the file ends before.
     */
    private int[] readIndices(final ChunkSplitter.StoredArray descriptor, final long vertexCount)
            throws IOException, LoaderException {
        final var result = new int[descriptor.length()];
        final var size = descriptor.componentSize();
        reader.seek(descriptor.offset());
        final var step = BUFFER_SIZE / size;
        var done = 0;
        while (done < result.length) {
            final var n = Math.min(result.length - done, step);
            readFully(n * size);
            switch (size) {
                case ONE_BYTE -> {
                    for (var i = 0; i < n; i++) {
                        result[done + i] = unsignedByte(i);
                    }
                }
                case TWO_BYTES -> {
                    for (var i = 0; i < n; i++) {
                        result[done + i] = shortView.get(i) & UNSIGNED_SHORT_MASK;
                    }
                }
                default -> {
                    intView.clear();
                    intView.get(result, done, n);
                }
            }
            for (var i = done; i < done + n; i++) {
                if (result[i] < 0 || result[i] >= vertexCount) {
                    throw new LoaderException("Index " + result[i] + " out of range");
                }
            }
            done += n;
        }
        return result;
    }

    /**
     * Gets the size of a component type.
     *
     * @param type component type.
     * @return size in bytes, or zero if the type is not known.
     */
    private static int componentSize(final int type) {
        return switch (type) {
            case BinaryV3Format.TYPE_UNSIGNED_BYTE -> ONE_BYTE;
            case BinaryV3Format.TYPE_UNSIGNED_SHORT -> TWO_BYTES;
            case BinaryV3Format.TYPE_INT, BinaryV3Format.TYPE_UNSIGNED_INT, BinaryV3Format.TYPE_FLOAT -> FOUR_BYTES;
            default -> 0;
        };
    }

    /**
     * Checks that the number of components is valid for a known semantic.
     *
     * @param semantic   semantic of the array.
     * @param components number of components per element.
     * @return true if valid.
     */
    private static boolean isValidComponents(final int semantic, final long components) {
        return switch (semantic) {
            case BinaryV3Format.SEMANTIC_POSITIONS, BinaryV3Format.SEMANTIC_NORMALS -> components == XYZ_COMPONENTS;
            case BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES -> components == UV_COMPONENTS;
            case BinaryV3Format.SEMANTIC_COLORS -> components >= DataChunk.MIN_COLOR_COMPONENTS
                    && components <= MAX_COLOR_COMPONENTS;
            default -> components == 1;
        };
    }

    /**
     * Checks that the component type is valid for a known semantic.
     *
     * @param semantic semantic of the array.
     * @param type     component type.
     * @return true if valid.
     */
    private static boolean isValidType(final int semantic, final int type) {
        return switch (semantic) {
            case BinaryV3Format.SEMANTIC_COLORS -> type == BinaryV3Format.TYPE_UNSIGNED_BYTE;
            case BinaryV3Format.SEMANTIC_INDICES -> type == BinaryV3Format.TYPE_UNSIGNED_BYTE
                    || type == BinaryV3Format.TYPE_UNSIGNED_SHORT || type == BinaryV3Format.TYPE_UNSIGNED_INT
                    || type == BinaryV3Format.TYPE_INT;
            default -> type == BinaryV3Format.TYPE_FLOAT;
        };
    }

    /**
     * Handler of the textures stored in a file.
     */
    @FunctionalInterface
    interface TextureHandler {

        /**
         * Called for each texture, with the reader positioned at the first byte of the image.
         *
         * @param id          id of the texture.
         * @param width       width of the texture.
         * @param height      height of the texture.
         * @param imageLength length of the image, in bytes.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the texture cannot be processed.
         */
        void onTexture(int id, int width, int height, long imageLength) throws IOException, LoaderException;
    }

    /**
     * Handler of the progress of the reading.
     */
    @FunctionalInterface
    interface ProgressHandler {

        /**
         * Called after each array is read.
         *
         * @param progress progress of the reading, between 0.0 and 1.0.
         */
        void onProgress(float progress);
    }
}
