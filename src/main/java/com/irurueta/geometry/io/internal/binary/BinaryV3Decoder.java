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

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.zip.CRC32;

/**
 * Reads the sections of a binary v3 file.
 * <p>
 * The table of contents is never kept in memory: the entry of a chunk, material or texture is read when it is needed.
 * Every offset, size and count of the file is validated with {@code long} arithmetic before memory is allocated, and
 * any violation is reported as a {@link GeometryDataException}. Arrays are read through a single reusable buffer of
 * {@link #BUFFER_SIZE} bytes and its typed views, so each array exists in the heap only once, and arrays larger than
 * 2 GB of file data can be read.
 * <p>
 * This class is not thread safe, and uses the file access of its reader, so its methods must not be interleaved with
 * other uses of that file access.
 */
public final class BinaryV3Decoder {

    /**
     * Size of the reusable buffer, in bytes.
     */
    public static final int BUFFER_SIZE = 64 * 1024;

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
     * Number of components of the transform of a chunk (a 4x4 matrix).
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of rows and columns of the transform of a chunk.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of components of a base colour property (red, green, blue and alpha).
     */
    private static final int BASE_COLOR_COMPONENTS = 4;

    /**
     * Number of components of the scale and offset of a texture.
     */
    private static final int SCALE_OFFSET_COMPONENTS = 4;

    /**
     * Index of the alpha component of a base colour property, and of the second offset of a sampling property.
     */
    private static final int FOURTH = 3;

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
     * Number of bytes of the component types that have a size of eight bytes.
     */
    private static final int EIGHT_BYTES = 8;

    /**
     * File access to the file.
     */
    private final AbstractFileAccess fileAccess;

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
     * Number of entries of the table of contents.
     */
    private long entryCount;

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
     * Indicates whether the animation data of chunks is read.
     */
    private boolean animationEnabled;

    /**
     * Collector of the animation descriptors of the chunk being described, or null if they are skipped.
     */
    private BinaryV3ChunkAnimationDecoder animationDescriptors;

    /**
     * Animation data of the last chunk described, or null.
     */
    private StoredAnimation storedAnimation;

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
     * @param fileAccess      file access to the file, which is used as it is.
     * @param fileLength      length of the file, in bytes.
     * @param progressHandler handler notified of the progress of the reading.
     */
    public BinaryV3Decoder(final AbstractFileAccess fileAccess, final long fileLength,
                           final ProgressHandler progressHandler) {
        this.fileAccess = fileAccess;
        this.fileLength = fileLength;
        this.progressHandler = progressHandler;
        setOrder(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Gets the number of chunks of the file. It is only available after {@link #readHeader()}.
     *
     * @return number of chunks.
     */
    public long getChunkCount() {
        return chunkCount;
    }

    /**
     * Sets whether the animation data of chunks (node, skin, joint palette, influences and morph targets) is read. It
     * is disabled by default, and then that data is skipped without being validated.
     *
     * @param enabled true to read the animation data.
     */
    public void setAnimationEnabled(final boolean enabled) {
        animationEnabled = enabled;
    }

    /**
     * Gets the description of the animation data of the last chunk described with {@link #readStoredChunk(long)}.
     *
     * @return animation data of the chunk, or null if the chunk has none or animation is not enabled.
     */
    public StoredAnimation readStoredAnimation() {
        return storedAnimation;
    }

    /**
     * Reads the influences, joint palette and morph targets of a chunk whose arrays fit in memory, and sets them into
     * it. The node and the skin are not set, because they are only known by their index.
     *
     * @param animation description of the animation data of the chunk, or null, in which case nothing changes.
     * @param chunk     chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    public void readAnimation(final StoredAnimation animation, final DataChunk chunk)
            throws IOException, GeometryDataException {
        if (animation == null) {
            return;
        }
        chunk.setJointPalette(animation.palette());
        final var joints = animation.joints();
        if (joints != null) {
            chunk.setInfluencesPerVertex(joints.components());
            chunk.setJointIndicesData(readShorts(joints));
            notifyProgress();
            chunk.setJointWeightsData(readFloats(animation.weights()));
            notifyProgress();
        }
        final var targets = new ArrayList<MorphTarget>(animation.morphTargets().size());
        for (final var target : animation.morphTargets()) {
            final var positions = target.positions() != null ? readFloats(target.positions()) : null;
            final var normals = target.normals() != null ? readFloats(target.normals()) : null;
            targets.add(new MorphTarget(target.name(), target.defaultWeight(), positions, normals));
            notifyProgress();
        }
        chunk.setMorphTargets(targets);
    }

    /**
     * Gets the position of the last section whose entry has been read.
     *
     * @return offset of the section in the file.
     */
    public long getSectionOffset() {
        return entryOffset;
    }

    /**
     * Gets the size of the last section whose entry has been read.
     *
     * @return size in bytes.
     */
    public long getSectionSize() {
        return entryDataSize;
    }

    /**
     * Reads and validates the header. The table of contents is checked to be within the file, and its CRC32 is
     * verified when the file has one.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is not valid.
     */
    public void readHeader() throws IOException, GeometryDataException {
        if (fileLength < BinaryV3Format.HEADER_SIZE) {
            throw new GeometryDataException("File is too short to contain a header");
        }

        fileAccess.seek(0);
        readFully(BinaryV3Format.HEADER_SIZE);

        if (!Arrays.equals(buffer, 0, BinaryV3Format.MAGIC_LENGTH, BinaryV3Format.MAGIC, 0,
                BinaryV3Format.MAGIC_LENGTH)) {
            throw new GeometryDataException("Invalid magic bytes");
        }
        if (buffer[BinaryV3Format.HEADER_VERSION_OFFSET] != BinaryV3Format.VERSION) {
            throw new GeometryDataException("Unsupported version " + buffer[BinaryV3Format.HEADER_VERSION_OFFSET]);
        }
        final var order = switch (buffer[BinaryV3Format.HEADER_BYTE_ORDER_OFFSET]) {
            case BinaryV3Format.LITTLE_ENDIAN -> ByteOrder.LITTLE_ENDIAN;
            case BinaryV3Format.BIG_ENDIAN -> ByteOrder.BIG_ENDIAN;
            default -> throw new GeometryDataException("Invalid byte order");
        };
        setOrder(order);

        crcEnabled = (byteBuffer.getShort(BinaryV3Format.HEADER_FLAGS_OFFSET) & BinaryV3Format.FLAG_CRC) != 0;
        headerSize = unsigned(BinaryV3Format.HEADER_SIZE_OFFSET);
        if (headerSize < BinaryV3Format.HEADER_SIZE || headerSize > fileLength) {
            throw new GeometryDataException("Invalid header size " + headerSize);
        }
        tocOffset = byteBuffer.getLong(BinaryV3Format.HEADER_TOC_OFFSET_OFFSET);
        if (tocOffset < headerSize || tocOffset > fileLength) {
            throw new GeometryDataException(TOC_OUT_OF_FILE);
        }
        if (byteBuffer.getLong(BinaryV3Format.HEADER_FILE_LENGTH_OFFSET) != fileLength) {
            throw new GeometryDataException("The file is truncated or its length is not the declared one");
        }
        entryCount = unsigned(BinaryV3Format.HEADER_ENTRY_COUNT_OFFSET);
        entrySize = unsigned(BinaryV3Format.HEADER_ENTRY_SIZE_OFFSET);
        if (entrySize < BinaryV3Format.ENTRY_SIZE) {
            throw new GeometryDataException("Invalid entry size " + entrySize);
        }
        if (entryCount > (fileLength - tocOffset) / entrySize) {
            throw new GeometryDataException(TOC_OUT_OF_FILE);
        }
        chunkCount = unsigned(BinaryV3Format.HEADER_CHUNK_COUNT_OFFSET);
        materialCount = unsigned(BinaryV3Format.HEADER_MATERIAL_COUNT_OFFSET);
        textureCount = unsigned(BinaryV3Format.HEADER_TEXTURE_COUNT_OFFSET);
        if (chunkCount + materialCount + textureCount > entryCount) {
            throw new GeometryDataException("The table of contents has less entries than sections");
        }
        if (materialCount > ChunkArrays.MAX_ARRAY_LENGTH) {
            throw new GeometryDataException("Too many materials " + materialCount);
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a material is not valid.
     */
    public void readMaterials() throws IOException, GeometryDataException {
        final var result = new Material[(int) materialCount];
        for (var i = 0; i < result.length; i++) {
            readEntry(chunkCount + i, BinaryV3Format.SECTION_MATERIAL);
            verifyEntryCrc("material " + i);
            result[i] = readMaterial();
        }
        materials = result;
    }

    /**
     * Reads the scene of the file and its animations, which are the sections of those types found after the
     * textures. Sections of unknown types are skipped. It must be called after {@link #readHeader()} and
     * {@link #readMaterials()}. The materials of the scene are the same instances that chunks refer to.
     *
     * @return the scene, or null if the file has none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene is not valid.
     */
    public Scene readScene() throws IOException, GeometryDataException {
        final var first = chunkCount + materialCount + textureCount;
        var sceneIndex = -1L;
        var hasAnimations = false;
        for (var i = first; i < entryCount; i++) {
            final var type = readEntryType(i);
            if (type == BinaryV3Format.SECTION_SCENE) {
                if (sceneIndex >= 0) {
                    throw new GeometryDataException("The file has more than one scene");
                }
                sceneIndex = i;
            } else if (type == BinaryV3Format.SECTION_ANIMATION) {
                hasAnimations = true;
            }
        }
        if (sceneIndex < 0) {
            if (hasAnimations) {
                throw new GeometryDataException("The file has animations but no scene");
            }
            return null;
        }

        final var sceneDecoder = new BinaryV3SceneDecoder(fileAccess, byteBuffer.order());
        readEntry(sceneIndex, BinaryV3Format.SECTION_SCENE);
        verifyEntryCrc("scene");
        sceneDecoder.readScene(entryOffset, entryDataSize, materials);
        for (var i = first; i < entryCount; i++) {
            if (readEntryType(i) == BinaryV3Format.SECTION_ANIMATION) {
                readEntry(i, BinaryV3Format.SECTION_ANIMATION);
                verifyEntryCrc("animation in entry " + i);
                sceneDecoder.readAnimation(entryOffset, entryDataSize);
            }
        }
        return sceneDecoder.build();
    }

    /**
     * Reads every texture, passing it to a handler that finds the file access positioned at the first byte of the
     * image. It must be called after {@link #readHeader()}.
     *
     * @param handler handler of the textures.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a texture is not valid, or the handler fails.
     */
    public void readTextures(final TextureHandler handler) throws IOException, GeometryDataException {
        for (var i = 0L; i < textureCount; i++) {
            readEntry(chunkCount + materialCount + i, BinaryV3Format.SECTION_TEXTURE);
            verifyEntryCrc("texture " + i);
            if (entryDataSize < BinaryV3Format.TEXTURE_HEADER_SIZE) {
                throw new GeometryDataException("Texture section is too small");
            }
            final var sectionOffset = entryOffset;
            final var sectionSize = entryDataSize;
            fileAccess.seek(sectionOffset);
            readFully(BinaryV3Format.TEXTURE_HEADER_SIZE);
            final var id = byteBuffer.getInt(TEXTURE_ID_OFFSET);
            final var width = byteBuffer.getInt(TEXTURE_WIDTH_OFFSET);
            final var height = byteBuffer.getInt(TEXTURE_HEIGHT_OFFSET);
            final var textureHeaderSize = unsigned(TEXTURE_HEADER_SIZE_OFFSET);
            final var imageLength = byteBuffer.getLong(TEXTURE_IMAGE_LENGTH_OFFSET);
            if (textureHeaderSize < BinaryV3Format.TEXTURE_HEADER_SIZE || textureHeaderSize > sectionSize
                    || imageLength < 0 || imageLength > sectionSize - textureHeaderSize) {
                throw new GeometryDataException("Invalid texture header");
            }
            fileAccess.seek(sectionOffset + textureHeaderSize);
            handler.onTexture(id, width, height, imageLength);
        }
    }

    /**
     * Reads the description of a chunk, without reading its arrays. It must be called after
     * {@link #readHeader()} and {@link #readMaterials()}.
     * <p>
     * If animation is enabled, the description of the animation data of the chunk is then given by
     * {@link #readStoredAnimation()}.
     *
     * @param index position of the chunk, from zero.
     * @return description of the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    public ChunkSplitter.StoredChunk readStoredChunk(final long index) throws IOException, GeometryDataException {
        storedAnimation = null;
        readEntry(index, BinaryV3Format.SECTION_CHUNK);
        verifyEntryCrc("chunk " + index);
        final var sectionOffset = entryOffset;
        final var sectionSize = entryDataSize;
        if (sectionSize < BinaryV3Format.CHUNK_HEADER_SIZE) {
            throw new GeometryDataException("Chunk section is too small");
        }

        fileAccess.seek(sectionOffset);
        readFully(BinaryV3Format.CHUNK_HEADER_SIZE);
        final var vertexCount = unsigned(CHUNK_VERTEX_COUNT_OFFSET);
        final var indexCount = unsigned(CHUNK_INDEX_COUNT_OFFSET);
        final var primitive = unsigned(CHUNK_PRIMITIVE_OFFSET);
        final var materialIndex = byteBuffer.getInt(CHUNK_MATERIAL_OFFSET);
        final var attributeCount = unsigned(CHUNK_ATTRIBUTE_COUNT_OFFSET);
        final var descriptorSize = unsigned(CHUNK_DESCRIPTOR_SIZE_OFFSET);
        final var primitiveType = PrimitiveType.forValue((int) primitive);
        if (primitiveType == null) {
            throw new GeometryDataException("Unsupported primitive type " + primitive);
        }
        if (materialIndex < BinaryV3Format.NO_MATERIAL || materialIndex >= materials.length) {
            throw new GeometryDataException("Invalid material index " + materialIndex);
        }
        if (descriptorSize < BinaryV3Format.DESCRIPTOR_SIZE
                || attributeCount > (sectionSize - BinaryV3Format.CHUNK_HEADER_SIZE) / descriptorSize) {
            throw new GeometryDataException("Invalid attribute descriptors");
        }

        final var box = new float[BOX_FLOATS];
        for (var i = 0; i < BOX_FLOATS; i++) {
            box[i] = byteBuffer.getFloat(CHUNK_BOX_OFFSET + i * Float.BYTES);
        }
        final var material = materialIndex != BinaryV3Format.NO_MATERIAL ? materials[materialIndex] : null;

        final var extras = new ArrayList<ChunkSplitter.StoredAttribute>();
        animationDescriptors = animationEnabled ? new BinaryV3ChunkAnimationDecoder(sectionOffset, sectionSize,
                BinaryV3Format.CHUNK_HEADER_SIZE + attributeCount * descriptorSize, vertexCount) : null;
        final var descriptors = readDescriptors(sectionOffset, sectionSize, vertexCount, indexCount, attributeCount,
                descriptorSize, extras);
        final var name = readName(descriptors[BinaryV3Format.SEMANTIC_NAME]);
        final var transform = readTransform(descriptors[BinaryV3Format.SEMANTIC_TRANSFORM]);
        if (animationDescriptors != null) {
            storedAnimation = animationDescriptors.build(this, byteBuffer.order());
        }
        return new ChunkSplitter.StoredChunk(material, box, primitiveType, vertexCount, indexCount,
                byteBuffer.order(), descriptors[BinaryV3Format.SEMANTIC_POSITIONS],
                descriptors[BinaryV3Format.SEMANTIC_COLORS], descriptors[BinaryV3Format.SEMANTIC_INDICES],
                descriptors[BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES], descriptors[BinaryV3Format.SEMANTIC_NORMALS],
                name, transform, descriptors[BinaryV3Format.SEMANTIC_SECOND_TEXTURE_COORDINATES],
                descriptors[BinaryV3Format.SEMANTIC_FLOAT_COLORS], extras);
    }

    /**
     * Reads the arrays of a chunk whose description has been read with {@link #readStoredChunk(long)}.
     *
     * @param stored description of the chunk.
     * @return the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    public DataChunk readChunk(final ChunkSplitter.StoredChunk stored) throws IOException, GeometryDataException {
        final var chunk = new DataChunk();
        final var box = stored.box();
        chunk.setMinX(box[0]);
        chunk.setMinY(box[1]);
        chunk.setMinZ(box[2]);
        chunk.setMaxX(box[XYZ_COMPONENTS]);
        chunk.setMaxY(box[XYZ_COMPONENTS + 1]);
        chunk.setMaxZ(box[XYZ_COMPONENTS + 2]);
        chunk.setMaterial(stored.material());
        chunk.setPrimitiveType(stored.primitiveType());
        if (stored.name() != null) {
            chunk.setName(stored.name());
        }
        chunk.setTransform(stored.transform());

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
        readAdditionalArrays(stored, chunk);

        return chunk;
    }

    /**
     * Reads a chunk. It must be called after {@link #readHeader()} and {@link #readMaterials()}.
     *
     * @param index position of the chunk, from zero.
     * @return the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    DataChunk readChunk(final long index) throws IOException, GeometryDataException {
        return readChunk(readStoredChunk(index));
    }

    /**
     * Reads bytes of the file through the buffer.
     *
     * @param offset position of the first byte.
     * @param length number of bytes, which must be inside the file.
     * @return the bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    byte[] readBytes(final long offset, final int length) throws IOException, GeometryDataException {
        final var result = new byte[length];
        fileAccess.seek(offset);
        var done = 0;
        while (done < length) {
            final var n = Math.min(length - done, BUFFER_SIZE);
            readFully(n);
            System.arraycopy(buffer, 0, result, done, n);
            done += n;
        }
        return result;
    }

    /**
     * Reads the second texture coordinates, the float colours and the extra attributes of a chunk.
     *
     * @param stored description of the chunk.
     * @param chunk  chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private void readAdditionalArrays(final ChunkSplitter.StoredChunk stored, final DataChunk chunk)
            throws IOException, GeometryDataException {
        var descriptor = stored.secondTexCoords();
        if (descriptor != null) {
            chunk.setSecondTextureCoordinatesData(readFloats(descriptor));
            notifyProgress();
        }
        descriptor = stored.floatColors();
        if (descriptor != null) {
            chunk.setFloatColorData(readFloats(descriptor));
            chunk.setColorComponents(descriptor.components());
            notifyProgress();
        }
        for (final var extra : stored.extras()) {
            final var array = extra.array();
            chunk.addVertexAttribute(new VertexAttribute(extra.name(), array.components(), readFloats(array)));
            notifyProgress();
        }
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
        progressHandler.onProgress((float) fileAccess.getPosition() / (float) fileLength);
    }

    /**
     * Fills the first bytes of the buffer from the file access.
     *
     * @param length number of bytes to read, which cannot exceed the size of the buffer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private void readFully(final int length) throws IOException, GeometryDataException {
        var read = 0;
        while (read < length) {
            final var n = fileAccess.read(buffer, read, length - read);
            if (n <= 0) {
                throw new GeometryDataException("Unexpected end of file");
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the CRC32 does not match.
     */
    private void verifyCrc(final long expected, final long offset, final long size, final String name)
            throws IOException, GeometryDataException {
        final var crc = new CRC32();
        fileAccess.seek(offset);
        var remaining = size;
        while (remaining > 0) {
            final var length = (int) Math.min(remaining, BUFFER_SIZE);
            readFully(length);
            crc.update(buffer, 0, length);
            remaining -= length;
        }
        if (crc.getValue() != expected) {
            throw new GeometryDataException("Wrong CRC32 of " + name);
        }
    }

    /**
     * Verifies the CRC32 of the last entry read, when the file has CRC32.
     *
     * @param name name of the section, for the message of the exception.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the CRC32 does not match.
     */
    private void verifyEntryCrc(final String name) throws IOException, GeometryDataException {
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the entry is not valid.
     */
    private void readEntry(final long index, final int expectedType) throws IOException, GeometryDataException {
        fileAccess.seek(tocOffset + index * entrySize);
        readFully(BinaryV3Format.ENTRY_SIZE);
        if (unsigned(0) != expectedType) {
            throw new GeometryDataException("Unexpected type of section " + unsigned(0) + " in entry " + index);
        }
        entryCrc = unsigned(BinaryV3Format.ENTRY_CRC_OFFSET);
        entryOffset = byteBuffer.getLong(BinaryV3Format.ENTRY_OFFSET_OFFSET);
        entryDataSize = byteBuffer.getLong(BinaryV3Format.ENTRY_SIZE_OFFSET);
        if (entryOffset < headerSize || entryOffset > fileLength || entryDataSize < 0
                || entryDataSize > fileLength - entryOffset) {
            throw new GeometryDataException("Section of entry " + index + " is out of the file");
        }
    }

    /**
     * Reads the type of an entry of the table of contents.
     *
     * @param index position of the entry.
     * @return type of the section.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private long readEntryType(final long index) throws IOException, GeometryDataException {
        fileAccess.seek(tocOffset + index * entrySize);
        readFully(BinaryV3Format.ENTRY_SIZE);
        return unsigned(0);
    }

    /**
     * Reads the material at the last entry read.
     *
     * @return the material.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the material is not valid.
     */
    private Material readMaterial() throws IOException, GeometryDataException {
        final var start = entryOffset;
        final var end = entryOffset + entryDataSize;
        if (entryDataSize < BinaryV3Format.MATERIAL_HEADER_SIZE) {
            throw new GeometryDataException("Material section is too small");
        }
        fileAccess.seek(start);
        readFully(BinaryV3Format.MATERIAL_HEADER_SIZE);
        final var material = new Material();
        material.setId(byteBuffer.getInt(MATERIAL_ID_OFFSET));
        final var propertyCount = unsigned(MATERIAL_PROPERTY_COUNT_OFFSET);

        var position = start + BinaryV3Format.MATERIAL_HEADER_SIZE;
        for (var i = 0L; i < propertyCount; i++) {
            if (end - position < BinaryV3Format.PROPERTY_HEADER_SIZE) {
                throw new GeometryDataException(PROPERTY_OUT_OF_SECTION);
            }
            fileAccess.seek(position);
            readFully(BinaryV3Format.PROPERTY_HEADER_SIZE);
            final var tag = (int) unsigned(0);
            final var type = (int) unsigned(PROPERTY_TYPE_OFFSET);
            final var count = unsigned(PROPERTY_COUNT_OFFSET);
            final var size = componentSize(type);
            if (size == 0) {
                throw new GeometryDataException("Unsupported component type " + type + " of a material property");
            }
            final var dataSize = count * size;
            position += BinaryV3Format.PROPERTY_HEADER_SIZE;
            final var paddedSize = BinaryV3Format.align(dataSize);
            if (paddedSize > end - position) {
                throw new GeometryDataException(PROPERTY_OUT_OF_SECTION);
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the property is not valid.
     */
    private void readProperty(final Material material, final int tag, final int type, final long count)
            throws IOException, GeometryDataException {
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
                    throw new GeometryDataException("Invalid illumination");
                }
                material.setIllumination(illumination);
            }
            case BinaryV3Format.PROPERTY_AMBIENT_TEXTURE ->
                    material.setAmbientTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_DIFFUSE_TEXTURE ->
                    material.setDiffuseTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_SPECULAR_TEXTURE ->
                    material.setSpecularTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_ALPHA_TEXTURE ->
                    material.setAlphaTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_BUMP_TEXTURE ->
                    material.setBumpTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_BASE_COLOR_TEXTURE ->
                    material.setBaseColorTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_METALLIC_TEXTURE ->
                    material.setMetallicTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_ROUGHNESS_TEXTURE ->
                    material.setRoughnessTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_EMISSIVE_TEXTURE ->
                    material.setEmissiveTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_NORMAL_TEXTURE ->
                    material.setNormalTextureMap(readTextureProperty(type, count));
            case BinaryV3Format.PROPERTY_OCCLUSION_TEXTURE ->
                    material.setOcclusionTextureMap(readTextureProperty(type, count));
            default -> readPbrOrSamplingProperty(material, tag, type, count);
        }
    }

    /**
     * Reads the data of a PBR property or of a texture sampling property, and sets it into the material. Unknown tags
     * are skipped.
     *
     * @param material material to be updated.
     * @param tag      tag of the property.
     * @param type     component type of the property.
     * @param count    number of components of the property.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the property is not valid.
     */
    private void readPbrOrSamplingProperty(final Material material, final int tag, final int type, final long count)
            throws IOException, GeometryDataException {
        switch (tag) {
            case BinaryV3Format.PROPERTY_BASE_COLOR -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, BASE_COLOR_COMPONENTS);
                material.setBaseColor(floatAt(0), floatAt(1), floatAt(2), floatAt(FOURTH));
            }
            case BinaryV3Format.PROPERTY_METALLIC -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, 1);
                material.setMetallicFactor(floatAt(0));
            }
            case BinaryV3Format.PROPERTY_ROUGHNESS -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, 1);
                material.setRoughnessFactor(floatAt(0));
            }
            case BinaryV3Format.PROPERTY_EMISSIVE_COLOR -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, COLOR_PROPERTY_COMPONENTS);
                material.setEmissiveColor(floatAt(0), floatAt(1), floatAt(2));
            }
            case BinaryV3Format.PROPERTY_ALPHA_MODE -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_INT, 1);
                final var alphaMode = AlphaMode.forValue(byteBuffer.getInt(0));
                if (alphaMode == null) {
                    throw new GeometryDataException("Invalid alpha mode");
                }
                material.setAlphaMode(alphaMode);
            }
            case BinaryV3Format.PROPERTY_ALPHA_CUTOFF -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, 1);
                material.setAlphaCutoff(floatAt(0));
            }
            case BinaryV3Format.PROPERTY_DOUBLE_SIDED -> {
                readPropertyData(type, count, BinaryV3Format.TYPE_UNSIGNED_BYTE, 1);
                material.setDoubleSided(unsignedByte(0) != 0);
            }
            default -> readSamplingProperty(material, tag, type, count);
        }
    }

    /**
     * Reads the data of a texture sampling property, and sets it into the texture of the material that it refers to.
     * Unknown tags are skipped.
     *
     * @param material material to be updated.
     * @param tag      tag of the property.
     * @param type     component type of the property.
     * @param count    number of components of the property.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the property is not valid, or the material has not the texture that it refers
     *                               to.
     */
    private void readSamplingProperty(final Material material, final int tag, final int type, final long count)
            throws IOException, GeometryDataException {
        if (isInTextureRange(tag - BinaryV3Format.PROPERTY_SCALE_OFFSET_DELTA)) {
            final var texture = textureOf(material, tag - BinaryV3Format.PROPERTY_SCALE_OFFSET_DELTA);
            readPropertyData(type, count, BinaryV3Format.TYPE_FLOAT, SCALE_OFFSET_COMPONENTS);
            texture.setScaleU(floatAt(0));
            texture.setScaleV(floatAt(1));
            texture.setOffsetU(floatAt(2));
            texture.setOffsetV(floatAt(FOURTH));
        } else if (isInTextureRange(tag - BinaryV3Format.PROPERTY_WRAP_DELTA)) {
            final var texture = textureOf(material, tag - BinaryV3Format.PROPERTY_WRAP_DELTA);
            readPropertyData(type, count, BinaryV3Format.TYPE_INT, TEXTURE_PROPERTY_COMPONENTS);
            final var wrapU = TextureWrapMode.forValue(byteBuffer.getInt(0));
            final var wrapV = TextureWrapMode.forValue(byteBuffer.getInt(FOUR_BYTES));
            final var set = byteBuffer.getInt(EIGHT_BYTES);
            if (wrapU == null || wrapV == null) {
                throw new GeometryDataException("Invalid texture wrap mode");
            }
            if (set != 0 && set != 1) {
                throw new GeometryDataException("Invalid texture coordinates set " + set);
            }
            texture.setWrapModeU(wrapU);
            texture.setWrapModeV(wrapV);
            texture.setTextureCoordinatesSet(set);
        }
    }

    /**
     * Indicates if a tag is the one of a texture property.
     *
     * @param tag tag to be checked.
     * @return true if it is the tag of a texture property.
     */
    private static boolean isInTextureRange(final int tag) {
        return tag >= BinaryV3Format.PROPERTY_AMBIENT_TEXTURE && tag <= BinaryV3Format.PROPERTY_OCCLUSION_TEXTURE;
    }

    /**
     * Gets the texture of a material that a sampling property refers to.
     *
     * @param material material to be read.
     * @param tag      tag of the texture property.
     * @return texture of the material.
     * @throws GeometryDataException if the material has no texture for the tag.
     */
    private static Texture textureOf(final Material material, final int tag) throws GeometryDataException {
        final var texture = switch (tag) {
            case BinaryV3Format.PROPERTY_AMBIENT_TEXTURE -> material.getAmbientTextureMap();
            case BinaryV3Format.PROPERTY_DIFFUSE_TEXTURE -> material.getDiffuseTextureMap();
            case BinaryV3Format.PROPERTY_SPECULAR_TEXTURE -> material.getSpecularTextureMap();
            case BinaryV3Format.PROPERTY_ALPHA_TEXTURE -> material.getAlphaTextureMap();
            case BinaryV3Format.PROPERTY_BUMP_TEXTURE -> material.getBumpTextureMap();
            case BinaryV3Format.PROPERTY_BASE_COLOR_TEXTURE -> material.getBaseColorTextureMap();
            case BinaryV3Format.PROPERTY_METALLIC_TEXTURE -> material.getMetallicTextureMap();
            case BinaryV3Format.PROPERTY_ROUGHNESS_TEXTURE -> material.getRoughnessTextureMap();
            case BinaryV3Format.PROPERTY_EMISSIVE_TEXTURE -> material.getEmissiveTextureMap();
            case BinaryV3Format.PROPERTY_NORMAL_TEXTURE -> material.getNormalTextureMap();
            default -> material.getOcclusionTextureMap();
        };
        if (texture == null) {
            throw new GeometryDataException("Texture sampling without its texture");
        }
        return texture;
    }

    /**
     * Gets a float of the property data held in the buffer.
     *
     * @param index position of the float.
     * @return value.
     */
    private float floatAt(final int index) {
        return byteBuffer.getFloat(index * Float.BYTES);
    }

    /**
     * Reads the data of a texture property.
     *
     * @param type  component type of the property.
     * @param count number of components of the property.
     * @return texture referred by the property.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the property is not valid.
     */
    private Texture readTextureProperty(final int type, final long count) throws IOException, GeometryDataException {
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the type or the count are not the expected ones.
     */
    private void readPropertyData(final int type, final long count, final int expectedType, final int expectedCount)
            throws IOException, GeometryDataException {
        if (type != expectedType || count != expectedCount) {
            throw new GeometryDataException("Invalid type or number of components of a material property");
        }
        readFully((int) count * componentSize(type));
    }

    /**
     * Reads the descriptors of the arrays of a chunk, validating them. Descriptors of unknown semantics are skipped.
     * The extra attributes, which can be repeated, are added to a list with their names, and the descriptors of the
     * animation data are given to {@link #animationDescriptors}, if it is not null.
     *
     * @param sectionOffset  offset of the chunk section.
     * @param sectionSize    size of the chunk section.
     * @param vertexCount    number of vertices of the chunk.
     * @param indexCount     number of indices of the chunk.
     * @param attributeCount number of descriptors.
     * @param descriptorSize size of each descriptor.
     * @param extras         list where the extra attributes are added.
     * @return descriptors indexed by semantic (except the extra attributes), with null for the missing ones.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a descriptor is not valid.
     */
    private ChunkSplitter.StoredArray[] readDescriptors(
            final long sectionOffset, final long sectionSize, final long vertexCount, final long indexCount,
            final long attributeCount, final long descriptorSize, final List<ChunkSplitter.StoredAttribute> extras)
            throws IOException, GeometryDataException {
        final var result = new ChunkSplitter.StoredArray[BinaryV3Format.SEMANTIC_EXTRA + 1];
        final var names = new HashSet<String>();
        final var tableEnd = BinaryV3Format.CHUNK_HEADER_SIZE + attributeCount * descriptorSize;
        final var readSize = descriptorSize >= BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME
                ? BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME : BinaryV3Format.DESCRIPTOR_SIZE;
        for (var i = 0L; i < attributeCount; i++) {
            fileAccess.seek(sectionOffset + BinaryV3Format.CHUNK_HEADER_SIZE + i * descriptorSize);
            readFully((int) readSize);
            final var semantic = unsigned(DESCRIPTOR_SEMANTIC_OFFSET);
            if (animationDescriptors != null && BinaryV3ChunkAnimationDecoder.isAnimationSemantic(semantic)) {
                animationDescriptors.add((int) semantic, (int) unsigned(DESCRIPTOR_TYPE_OFFSET),
                        unsigned(DESCRIPTOR_COMPONENTS_OFFSET), unsigned(DESCRIPTOR_COUNT_OFFSET),
                        byteBuffer.getLong(DESCRIPTOR_OFFSET_OFFSET), byteBuffer.getLong(DESCRIPTOR_SIZE_OFFSET));
                continue;
            }
            if (semantic < BinaryV3Format.SEMANTIC_POSITIONS || semantic > BinaryV3Format.SEMANTIC_EXTRA) {
                continue;
            }
            final var s = (int) semantic;
            final var isExtra = s == BinaryV3Format.SEMANTIC_EXTRA;
            if (!isExtra && result[s] != null) {
                throw new GeometryDataException("Duplicated attribute " + s);
            }

            final var type = (int) unsigned(DESCRIPTOR_TYPE_OFFSET);
            final var components = unsigned(DESCRIPTOR_COMPONENTS_OFFSET);
            final var count = unsigned(DESCRIPTOR_COUNT_OFFSET);
            final var offset = byteBuffer.getLong(DESCRIPTOR_OFFSET_OFFSET);
            final var size = byteBuffer.getLong(DESCRIPTOR_SIZE_OFFSET);
            final var nameOffset = readSize == BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME
                    ? unsigned(BinaryV3Format.DESCRIPTOR_NAME_OFFSET_OFFSET) : 0;
            final var nameLength = readSize == BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME
                    ? unsigned(BinaryV3Format.DESCRIPTOR_NAME_LENGTH_OFFSET) : 0;

            if (!isValidCount(s, count, vertexCount, indexCount) || !isValidComponents(s, components)
                    || !isValidType(s, type)) {
                throw new GeometryDataException("Invalid attribute " + s);
            }
            final var elementSize = componentSize(type);
            final var elements = count * components;
            if (elements > ChunkArrays.MAX_ARRAY_LENGTH || size != elements * elementSize) {
                throw new GeometryDataException("Invalid size of attribute " + s);
            }
            if (offset < tableEnd || offset % elementSize != 0 || offset > sectionSize
                    || size > sectionSize - offset) {
                throw new GeometryDataException("Attribute " + s + " is out of the chunk");
            }

            final var array = new ChunkSplitter.StoredArray(sectionOffset + offset, (int) elementSize,
                    (int) components, (int) elements);
            if (isExtra) {
                if (readSize != BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME) {
                    throw new GeometryDataException("Extra attribute without name");
                }
                final var name = readAttributeName(sectionOffset, sectionSize, tableEnd, nameOffset, nameLength);
                if (!names.add(name)) {
                    throw new GeometryDataException("Duplicated attribute name " + name);
                }
                extras.add(new ChunkSplitter.StoredAttribute(name, array));
            } else {
                result[s] = array;
            }
        }
        final var colors = result[BinaryV3Format.SEMANTIC_COLORS];
        final var floatColors = result[BinaryV3Format.SEMANTIC_FLOAT_COLORS];
        if (colors != null && floatColors != null && colors.components() != floatColors.components()) {
            throw new GeometryDataException("Colors and float colors have different components");
        }
        return result;
    }

    /**
     * Reads the name of an extra attribute, which must be inside the chunk section and after the descriptors.
     *
     * @param sectionOffset offset of the chunk section.
     * @param sectionSize   size of the chunk section.
     * @param tableEnd      end of the table of descriptors, from the start of the section.
     * @param nameOffset    offset of the name, from the start of the section.
     * @param nameLength    length of the name, in bytes.
     * @return the name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is not valid.
     */
    private String readAttributeName(
            final long sectionOffset, final long sectionSize, final long tableEnd, final long nameOffset,
            final long nameLength) throws IOException, GeometryDataException {
        if (nameLength < 1 || nameLength > BinaryV3Format.MAX_NAME_LENGTH || nameOffset < tableEnd
                || nameOffset > sectionSize || nameLength > sectionSize - nameOffset) {
            throw new GeometryDataException("Invalid name of an attribute");
        }
        fileAccess.seek(sectionOffset + nameOffset);
        return readString((int) nameLength);
    }

    /**
     * Reads the name of a chunk.
     *
     * @param array location of the bytes of the name, or null.
     * @return the name, or null if the chunk has no name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private String readName(final ChunkSplitter.StoredArray array) throws IOException, GeometryDataException {
        if (array == null) {
            return null;
        }
        fileAccess.seek(array.offset());
        return readString(array.length());
    }

    /**
     * Reads a UTF-8 string from the current position of the file access.
     *
     * @param length number of bytes, which cannot exceed the size of the buffer.
     * @return the string.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private String readString(final int length) throws IOException, GeometryDataException {
        readFully(length);
        return new String(buffer, 0, length, StandardCharsets.UTF_8);
    }

    /**
     * Reads the transform of a chunk, checking that its values are finite.
     *
     * @param array location of the 16 values, in column-major order, or null.
     * @return the transformation, or null if the chunk has none.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before, or a value is not finite.
     */
    private ProjectiveTransformation3D readTransform(final ChunkSplitter.StoredArray array)
            throws IOException, GeometryDataException {
        if (array == null) {
            return null;
        }
        fileAccess.seek(array.offset());
        readFully(MATRIX_VALUES * Double.BYTES);
        try {
            final var matrix = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            for (var i = 0; i < MATRIX_VALUES; i++) {
                final var value = byteBuffer.getDouble(i * Double.BYTES);
                if (!Double.isFinite(value)) {
                    throw new GeometryDataException("Transform with values that are not finite");
                }
                matrix.setElementAt(i % MATRIX_SIZE, i / MATRIX_SIZE, value);
            }
            return new ProjectiveTransformation3D(matrix);
        } catch (final WrongSizeException e) {
            throw new GeometryDataException(e);
        }
    }

    /**
     * Reads an array of floats.
     *
     * @param descriptor descriptor of the array.
     * @return array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private float[] readFloats(final ChunkSplitter.StoredArray descriptor) throws IOException, GeometryDataException {
        final var result = new float[descriptor.length()];
        fileAccess.seek(descriptor.offset());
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private short[] readColors(final ChunkSplitter.StoredArray descriptor) throws IOException, GeometryDataException {
        final var result = new short[descriptor.length()];
        fileAccess.seek(descriptor.offset());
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
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is not lower than the number of vertices, or the file ends before.
     */
    private int[] readIndices(final ChunkSplitter.StoredArray descriptor, final long vertexCount)
            throws IOException, GeometryDataException {
        final var result = new int[descriptor.length()];
        final var size = descriptor.componentSize();
        fileAccess.seek(descriptor.offset());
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
                    throw new GeometryDataException("Index " + result[i] + " out of range");
                }
            }
            done += n;
        }
        return result;
    }

    /**
     * Reads an array of unsigned shorts.
     *
     * @param descriptor descriptor of the array.
     * @return array.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file ends before.
     */
    private short[] readShorts(final ChunkSplitter.StoredArray descriptor) throws IOException, GeometryDataException {
        final var result = new short[descriptor.length()];
        fileAccess.seek(descriptor.offset());
        final var step = BUFFER_SIZE / Short.BYTES;
        var done = 0;
        while (done < result.length) {
            final var n = Math.min(result.length - done, step);
            readFully(n * Short.BYTES);
            shortView.clear();
            shortView.get(result, done, n);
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
            case BinaryV3Format.TYPE_DOUBLE -> EIGHT_BYTES;
            default -> 0;
        };
    }

    /**
     * Checks that the number of elements is valid for a known semantic.
     *
     * @param semantic    semantic of the array.
     * @param count       number of elements.
     * @param vertexCount number of vertices of the chunk.
     * @param indexCount  number of indices of the chunk.
     * @return true if valid.
     */
    private static boolean isValidCount(
            final int semantic, final long count, final long vertexCount, final long indexCount) {
        return switch (semantic) {
            case BinaryV3Format.SEMANTIC_INDICES -> count == indexCount;
            case BinaryV3Format.SEMANTIC_NAME -> count >= 1 && count <= BinaryV3Format.MAX_NAME_LENGTH;
            case BinaryV3Format.SEMANTIC_TRANSFORM -> count == 1;
            default -> count == vertexCount;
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
            case BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES, BinaryV3Format.SEMANTIC_SECOND_TEXTURE_COORDINATES ->
                    components == UV_COMPONENTS;
            case BinaryV3Format.SEMANTIC_COLORS, BinaryV3Format.SEMANTIC_FLOAT_COLORS ->
                    components >= DataChunk.MIN_COLOR_COMPONENTS && components <= MAX_COLOR_COMPONENTS;
            case BinaryV3Format.SEMANTIC_TRANSFORM -> components == MATRIX_VALUES;
            case BinaryV3Format.SEMANTIC_EXTRA -> components >= 1 && components <= ChunkArrays.MAX_ARRAY_LENGTH;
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
            case BinaryV3Format.SEMANTIC_COLORS, BinaryV3Format.SEMANTIC_NAME ->
                    type == BinaryV3Format.TYPE_UNSIGNED_BYTE;
            case BinaryV3Format.SEMANTIC_TRANSFORM -> type == BinaryV3Format.TYPE_DOUBLE;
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
    public interface TextureHandler {

        /**
         * Called for each texture, with the file access positioned at the first byte of the image.
         *
         * @param id          id of the texture.
         * @param width       width of the texture.
         * @param height      height of the texture.
         * @param imageLength length of the image, in bytes.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the texture cannot be processed.
         */
        void onTexture(int id, int width, int height, long imageLength) throws IOException, GeometryDataException;
    }

    /**
     * Handler of the progress of the reading.
     */
    @FunctionalInterface
    public interface ProgressHandler {

        /**
         * Called after each array is read.
         *
         * @param progress progress of the reading, between 0.0 and 1.0.
         */
        void onProgress(float progress);
    }
}
