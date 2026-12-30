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

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.ChunkTransformer;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.CRC32;

/**
 * Writes a binary v3 file (see {@link BinaryV3Format} and the specification in the documentation).
 * <p>
 * The file is written through a single reusable buffer, so memory does not depend on the size of the mesh. The only
 * data that grows with the file are the entries of the table of contents (24 bytes per chunk). The header is written
 * last, and it is made of zeros until then, so a file whose writing failed is never taken as valid.
 * <p>
 * A scene set with {@link #setScene(Scene, SceneReferences)} is written by {@link #finish()} after the materials, and
 * chunks written after it also store their node, skin, joint palette, influences and morph targets.
 * <p>
 * Sections are written in the order they arrive. The materials are kept in memory (encoded and by content, so they
 * are stored once) until {@link #finish()} writes them, followed by the table of contents and the header.
 * <p>
 * This class is kept instead of a general purpose writer because the format needs positions, alignments and a header
 * completed at the end of the writing, which {@code DataOutputStream} cannot do.
 */
public final class BinaryV3Writer implements Closeable {

    /**
     * Size of the reusable buffer.
     */
    static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Initial capacity of the arrays holding the entries of the table of contents.
     */
    private static final int INITIAL_ENTRIES = 16;

    /**
     * Number of values of the bounding box (min and max of x, y and z).
     */
    private static final int BOX_VALUES = 6;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int UV = 2;

    /**
     * Number of components of a colour property of a material.
     */
    private static final int COLOR_PROPERTY_COMPONENTS = 3;

    /**
     * Number of components of a texture property of a material.
     */
    private static final int TEXTURE_PROPERTY_COMPONENTS = 3;

    /**
     * Mask to keep the lowest 8 bits of a value.
     */
    private static final int BYTE_MASK = 0xff;

    /**
     * Mask to keep the lowest 16 bits of a value.
     */
    private static final int SHORT_MASK = 0xffff;

    /**
     * Mask to keep the lowest 32 bits of a value.
     */
    private static final long INT_MASK = 0xffffffffL;

    /**
     * Number of values of a 4x4 matrix.
     */
    private static final int MATRIX_VALUES = 16;

    /**
     * Number of rows and columns of a matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Maximum number of vertices that use 16-bit indices.
     */
    private static final int MAX_VERTICES_16_BIT = GeometryReader.MAX_VERTICES_16_BIT_INDICES;

    /**
     * Channel of the output file.
     */
    private final FileChannel channel;

    /**
     * Reusable buffer, in the byte order of the file.
     */
    private final ByteBuffer buffer;

    /**
     * Indicates whether sections have a CRC32.
     */
    private final boolean crcEnabled;

    /**
     * Byte order of the file.
     */
    private final ByteOrder order;

    /**
     * Table of contents entries of the chunks.
     */
    private final Entries chunkEntries = new Entries();

    /**
     * Table of contents entries of the textures.
     */
    private final Entries textureEntries = new Entries();

    /**
     * Encoded materials, in order of arrival.
     */
    private final List<byte[]> materials = new ArrayList<>();

    /**
     * Index of each material, by content.
     */
    private final Map<ByteBuffer, Integer> materialIndices = new HashMap<>();

    /**
     * Index of each material of the scene, by instance. It is empty without a scene.
     */
    private final Map<Material, Integer> sceneMaterialIndices = new IdentityHashMap<>();

    /**
     * Scene to write, or null if there is none.
     */
    private Scene scene;

    /**
     * Resolution of the chunks to the scene, or null if there is no scene.
     */
    private SceneReferences sceneReferences;

    /**
     * Number of materials of the scene, which are the first ones of the file.
     */
    private int sceneMaterialCount;

    /**
     * CRC32 of the section being written.
     */
    private final CRC32 sectionCrc = new CRC32();

    /**
     * Global bounding box: min x, y, z, max x, y, z.
     */
    private final float[] globalBox = new float[BOX_VALUES];

    /**
     * Indicates whether the global bounding box has been initialised by a chunk with vertices.
     */
    private boolean globalBoxInitialized;

    /**
     * Position of the next byte to write, including the content of the buffer.
     */
    private long position;

    /**
     * Indicates whether bytes written are part of a section whose CRC32 is being computed.
     */
    private boolean inSection;

    /**
     * Indicates whether bytes could not be written, so the positions of the file are no longer valid.
     */
    private boolean failed;

    /**
     * Opens the file, truncating it if it exists, and reserves the header.
     *
     * @param file       file to write.
     * @param order      byte order of the file.
     * @param crcEnabled true to store a CRC32 for each section.
     * @throws IOException if the file cannot be opened or written.
     */
    public BinaryV3Writer(final File file, final ByteOrder order, final boolean crcEnabled) throws IOException {
        this(FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.WRITE,
                StandardOpenOption.TRUNCATE_EXISTING), order, crcEnabled);
    }

    /**
     * Uses an empty file that is already open, and reserves the header.
     *
     * @param channel    channel of the file to write, closed by {@link #close()}.
     * @param order      byte order of the file.
     * @param crcEnabled true to store a CRC32 for each section.
     * @throws IOException if the file cannot be written.
     */
    BinaryV3Writer(final FileChannel channel, final ByteOrder order, final boolean crcEnabled) throws IOException {
        this.channel = channel;
        this.order = order;
        this.crcEnabled = crcEnabled;
        buffer = ByteBuffer.allocate(BUFFER_SIZE).order(order);
        // the header fits in the buffer, so nothing is written to the file yet
        writeZeros(BinaryV3Format.HEADER_SIZE);
    }

    /**
     * Closes the file.
     *
     * @throws IOException if the file cannot be closed.
     */
    @Override
    public void close() throws IOException {
        channel.close();
    }

    /**
     * Sets the scene to write. Its materials become the first ones of the file, in order and without merging those
     * with the same content, so that the index of a material in the file is its index in the scene. Only the texture
     * maps that the material shared with the chunks also has are written. It must be called
     * once, before the first chunk is written. Chunks written afterwards store their node, skin, joint palette,
     * influences and morph targets.
     *
     * @param newScene   scene to write. Must not be null.
     * @param references resolution of the chunks to the scene, which gives the materials to store.
     * @throws IllegalStateException if a material or a chunk has been added already.
     */
    public void setScene(final Scene newScene, final SceneReferences references) {
        if (scene != null || chunkEntries.count > 0 || !materials.isEmpty()) {
            throw new IllegalStateException("The scene must be set once, before writing any chunk");
        }
        scene = newScene;
        sceneReferences = references;
        final var sceneMaterials = references.materials();
        for (var i = 0; i < sceneMaterials.size(); i++) {
            // chunks refer to the materials that the reader shares with them
            final var shared = references.sharedMaterial(i);
            sceneMaterialIndices.put(shared, i);
            materials.add(encodeMaterial(sceneMaterials.get(i), shared));
        }
        sceneMaterialCount = materials.size();
        // chunks can also refer to the materials of the scene that was set
        for (var i = 0; i < sceneMaterials.size(); i++) {
            sceneMaterialIndices.putIfAbsent(sceneMaterials.get(i), i);
        }
    }

    /**
     * Writes a chunk as a section.
     *
     * @param chunk chunk to write.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not consistent or, when there is a scene, if its node or skin are
     *                               not in the scene or its joint palette has a value that does not fit in an unsigned
     *                               short.
     */
    public void writeChunk(final DataChunk chunk) throws IOException, GeometryDataException {
        final var coords = chunk.getVerticesCoordinatesData();
        final var normals = chunk.getNormalsData();
        final var textureCoords = chunk.getTextureCoordinatesData();
        final var colors = chunk.getColorData();
        final var indices = chunk.getIndicesData();
        final var colorComponents = chunk.getColorComponents();
        final var secondTextureCoords = chunk.getSecondTextureCoordinatesData();
        final var floatColors = chunk.getFloatColorData();
        final var extraAttributes = chunk.getVertexAttributes();
        final var transform = chunk.getTransform();
        final var nameBytes = chunk.isNameAvailable() ? chunk.getName().getBytes(StandardCharsets.UTF_8)
                : new byte[0];
        final var primitiveType = chunk.isPrimitiveTypeAvailable() ? chunk.getPrimitiveType()
                : indices != null ? PrimitiveType.TRIANGLES : PrimitiveType.POINTS;

        final var vertexCount = ChunkChecks.check(chunk);
        checkNameLength(nameBytes.length, "chunk name");
        final var extraNames = new ArrayList<byte[]>(extraAttributes.size());
        for (final var extra : extraAttributes) {
            final var bytes = extra.getName().getBytes(StandardCharsets.UTF_8);
            checkNameLength(bytes.length, "name of vertex attribute");
            extraNames.add(bytes);
        }

        final var wide = vertexCount > MAX_VERTICES_16_BIT;
        final var indexSize = wide ? Integer.BYTES : Short.BYTES;
        final var attributes = new ArrayList<Attribute>();
        addAttribute(attributes, BinaryV3Format.SEMANTIC_POSITIONS, BinaryV3Format.TYPE_FLOAT, XYZ, vertexCount, coords,
                Float.BYTES);
        addAttribute(attributes, BinaryV3Format.SEMANTIC_NORMALS, BinaryV3Format.TYPE_FLOAT, XYZ, vertexCount, normals,
                Float.BYTES);
        addAttribute(attributes, BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES, BinaryV3Format.TYPE_FLOAT, UV,
                vertexCount, textureCoords, Float.BYTES);
        addAttribute(attributes, BinaryV3Format.SEMANTIC_COLORS, BinaryV3Format.TYPE_UNSIGNED_BYTE, colorComponents,
                vertexCount, colors, 1);
        if (indices != null) {
            attributes.add(new Attribute(BinaryV3Format.SEMANTIC_INDICES,
                    wide ? BinaryV3Format.TYPE_UNSIGNED_INT : BinaryV3Format.TYPE_UNSIGNED_SHORT, 1, indices.length,
                    (long) indices.length * indexSize));
        }
        if (nameBytes.length > 0) {
            final var attribute = new Attribute(BinaryV3Format.SEMANTIC_NAME, BinaryV3Format.TYPE_UNSIGNED_BYTE, 1,
                    nameBytes.length, nameBytes.length);
            attribute.bytes = nameBytes;
            attributes.add(attribute);
        }
        addAttribute(attributes, BinaryV3Format.SEMANTIC_SECOND_TEXTURE_COORDINATES, BinaryV3Format.TYPE_FLOAT, UV,
                vertexCount, secondTextureCoords, Float.BYTES);
        addAttribute(attributes, BinaryV3Format.SEMANTIC_FLOAT_COLORS, BinaryV3Format.TYPE_FLOAT, colorComponents,
                vertexCount, floatColors, Float.BYTES);
        if (transform != null) {
            attributes.add(new Attribute(BinaryV3Format.SEMANTIC_TRANSFORM, BinaryV3Format.TYPE_DOUBLE, MATRIX_VALUES,
                    1, (long) MATRIX_VALUES * Double.BYTES));
        }
        for (var i = 0; i < extraAttributes.size(); i++) {
            final var extra = extraAttributes.get(i);
            final var attribute = new Attribute(BinaryV3Format.SEMANTIC_EXTRA, BinaryV3Format.TYPE_FLOAT,
                    extra.getComponents(), vertexCount, (long) vertexCount * extra.getComponents() * Float.BYTES);
            attribute.values = extra.getValues();
            attribute.bytes = extraNames.get(i);
            attributes.add(attribute);
        }
        if (sceneReferences != null) {
            addAnimatedAttributes(attributes, chunk, vertexCount);
        }

        final var withNames = !extraAttributes.isEmpty();
        final var descriptorSize = withNames ? BinaryV3Format.DESCRIPTOR_SIZE_WITH_NAME
                : BinaryV3Format.DESCRIPTOR_SIZE;
        var attributePosition = BinaryV3Format.CHUNK_HEADER_SIZE + (long) attributes.size() * descriptorSize;
        if (withNames) {
            for (final var attribute : attributes) {
                if (attribute.semantic == BinaryV3Format.SEMANTIC_EXTRA) {
                    attribute.nameOffset = attributePosition;
                    attributePosition += attribute.bytes.length;
                }
            }
        }
        for (final var attribute : attributes) {
            attributePosition = BinaryV3Format.align(attributePosition);
            attribute.offset = attributePosition;
            attributePosition += attribute.size;
        }

        final var materialIndex = chunk.getMaterial() != null ? registerMaterial(chunk.getMaterial())
                : BinaryV3Format.NO_MATERIAL;

        final var start = beginSection();
        putInt(vertexCount);
        putInt(indices != null ? indices.length : 0);
        putInt(primitiveType.value());
        putInt(materialIndex);
        final var box = new float[]{chunk.getMinX(), chunk.getMinY(), chunk.getMinZ(), chunk.getMaxX(),
                chunk.getMaxY(), chunk.getMaxZ()};
        for (final var value : box) {
            putFloat(value);
        }
        putInt(attributes.size());
        putInt(descriptorSize);
        for (final var attribute : attributes) {
            putInt(attribute.semantic);
            putInt(attribute.type);
            putInt(attribute.components);
            putInt(attribute.count);
            putLong(attribute.offset);
            putLong(attribute.size);
            if (withNames) {
                final var named = attribute.semantic == BinaryV3Format.SEMANTIC_EXTRA;
                putInt((int) (named ? attribute.nameOffset : 0));
                putInt(named ? attribute.bytes.length : 0);
            }
        }
        for (final var attribute : attributes) {
            if (attribute.semantic == BinaryV3Format.SEMANTIC_EXTRA) {
                writeBytes(attribute.bytes);
            }
        }

        for (final var attribute : attributes) {
            writeZeros(start + attribute.offset - position);
            if (attribute.content != null) {
                attribute.content.write();
                continue;
            }
            switch (attribute.semantic) {
                case BinaryV3Format.SEMANTIC_POSITIONS -> writeFloats(coords);
                case BinaryV3Format.SEMANTIC_NORMALS -> writeFloats(normals);
                case BinaryV3Format.SEMANTIC_TEXTURE_COORDINATES -> writeFloats(textureCoords);
                case BinaryV3Format.SEMANTIC_COLORS -> writeColors(colors);
                case BinaryV3Format.SEMANTIC_NAME -> writeBytes(attribute.bytes);
                case BinaryV3Format.SEMANTIC_SECOND_TEXTURE_COORDINATES -> writeFloats(secondTextureCoords);
                case BinaryV3Format.SEMANTIC_FLOAT_COLORS -> writeFloats(floatColors);
                case BinaryV3Format.SEMANTIC_TRANSFORM -> writeMatrix(transform);
                case BinaryV3Format.SEMANTIC_EXTRA -> writeFloats(attribute.values);
                default -> writeIndices(indices, wide);
            }
        }
        endSection(chunkEntries, start);

        if (vertexCount > 0) {
            updateGlobalBox(transform != null
                    ? new ChunkTransformer(transform).transformBox(box[ChunkTransformer.MIN_X],
                    box[ChunkTransformer.MIN_Y], box[ChunkTransformer.MIN_Z], box[ChunkTransformer.MAX_X],
                    box[ChunkTransformer.MAX_Y], box[ChunkTransformer.MAX_Z])
                    : box);
        }
    }

    /**
     * Writes a texture as a section.
     *
     * @param id          id of the texture.
     * @param width       width of the image.
     * @param height      height of the image.
     * @param imageFile   file containing the image.
     * @throws IOException if an I/O error occurs, or the number of bytes copied differs from the length of the file.
     */
    public void writeTexture(final int id, final int width, final int height, final File imageFile) throws IOException {
        final var length = imageFile.length();
        final var start = beginSection();
        putInt(id);
        putInt(width);
        putInt(height);
        putInt(BinaryV3Format.TEXTURE_HEADER_SIZE);
        putLong(length);

        var copied = 0L;
        try (var input = Files.newInputStream(imageFile.toPath())) {
            copied = copy(input);
        }
        if (copied != length) {
            throw new IOException("The image copied has " + copied + " bytes, but the file has " + length);
        }
        endSection(textureEntries, start);
    }

    /**
     * Writes the materials, the scene and its animations if there is one, the table of contents and the header. The
     * file is complete after this method.
     *
     * @throws IOException if an I/O error occurs.
     */
    public void finish() throws IOException {
        final var materialEntries = new Entries();
        for (final var material : materials) {
            final var start = beginSection();
            writeBytes(material);
            endSection(materialEntries, start);
        }

        final var sceneEntries = new Entries();
        final var animationEntries = new Entries();
        if (scene != null) {
            writeScene(sceneEntries, animationEntries);
        }

        final var entryCount = chunkEntries.count + materialEntries.count + textureEntries.count
                + sceneEntries.count + animationEntries.count;
        final var tocOffset = beginSection();
        writeEntries(BinaryV3Format.SECTION_CHUNK, chunkEntries);
        writeEntries(BinaryV3Format.SECTION_MATERIAL, materialEntries);
        writeEntries(BinaryV3Format.SECTION_TEXTURE, textureEntries);
        writeEntries(BinaryV3Format.SECTION_SCENE, sceneEntries);
        writeEntries(BinaryV3Format.SECTION_ANIMATION, animationEntries);
        final var tocCrc = flushSection();
        flush();

        final var header = ByteBuffer.allocate(BinaryV3Format.HEADER_SIZE).order(order);
        header.put(BinaryV3Format.MAGIC);
        header.put(BinaryV3Format.HEADER_VERSION_OFFSET, BinaryV3Format.VERSION);
        header.put(BinaryV3Format.HEADER_BYTE_ORDER_OFFSET,
                order == ByteOrder.LITTLE_ENDIAN ? BinaryV3Format.LITTLE_ENDIAN : BinaryV3Format.BIG_ENDIAN);
        header.putShort(BinaryV3Format.HEADER_FLAGS_OFFSET, (short) (crcEnabled ? BinaryV3Format.FLAG_CRC : 0));
        header.putInt(BinaryV3Format.HEADER_SIZE_OFFSET, BinaryV3Format.HEADER_SIZE);
        header.putLong(BinaryV3Format.HEADER_TOC_OFFSET_OFFSET, tocOffset);
        header.putLong(BinaryV3Format.HEADER_FILE_LENGTH_OFFSET, position);
        header.putInt(BinaryV3Format.HEADER_ENTRY_COUNT_OFFSET, entryCount);
        header.putInt(BinaryV3Format.HEADER_ENTRY_SIZE_OFFSET, BinaryV3Format.ENTRY_SIZE);
        header.putInt(BinaryV3Format.HEADER_CHUNK_COUNT_OFFSET, chunkEntries.count);
        header.putInt(BinaryV3Format.HEADER_MATERIAL_COUNT_OFFSET, materialEntries.count);
        header.putInt(BinaryV3Format.HEADER_TEXTURE_COUNT_OFFSET, textureEntries.count);
        header.putInt(BinaryV3Format.HEADER_TOC_CRC_OFFSET, crcEnabled ? (int) tocCrc : 0);
        for (var i = 0; i < BOX_VALUES; i++) {
            header.putFloat(BinaryV3Format.HEADER_BOUNDING_BOX_OFFSET + i * Float.BYTES, globalBox[i]);
        }
        header.rewind();
        var written = 0L;
        while (header.hasRemaining()) {
            written += channel.write(header, written);
        }
    }

    /**
     * Writes zeros up to the next aligned position.
     *
     * @throws IOException if an I/O error occurs.
     */
    void writePadding() throws IOException {
        writeZeros(BinaryV3Format.align(position) - position);
    }

    /**
     * Writes a 32-bit integer.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    void putInt(final int value) throws IOException {
        ensure(Integer.BYTES);
        buffer.putInt(value);
        position += Integer.BYTES;
    }

    /**
     * Writes a 64-bit float.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    void putDouble(final double value) throws IOException {
        ensure(Double.BYTES);
        buffer.putDouble(value);
        position += Double.BYTES;
    }

    /**
     * Writes a 16-bit integer.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    void putShort(final short value) throws IOException {
        ensure(Short.BYTES);
        buffer.putShort(value);
        position += Short.BYTES;
    }

    /**
     * Writes floats, using a view of the buffer.
     *
     * @param values values to write.
     * @throws IOException if an I/O error occurs.
     */
    void writeFloats(final float[] values) throws IOException {
        var done = 0;
        while (done < values.length) {
            ensure(Float.BYTES);
            final var n = Math.min(values.length - done, buffer.remaining() / Float.BYTES);
            buffer.asFloatBuffer().put(values, done, n);
            buffer.position(buffer.position() + n * Float.BYTES);
            position += (long) n * Float.BYTES;
            done += n;
        }
    }

    /**
     * Writes zeros.
     *
     * @param count number of zeros.
     * @throws IOException if an I/O error occurs.
     */
    void writeZeros(final long count) throws IOException {
        var remaining = count;
        while (remaining > 0) {
            ensure(1);
            final var n = (int) Math.min(remaining, buffer.remaining());
            final var start = buffer.position();
            Arrays.fill(buffer.array(), start, start + n, (byte) 0);
            buffer.position(start + n);
            position += n;
            remaining -= n;
        }
    }

    /**
     * Writes bytes.
     *
     * @param bytes bytes to write.
     * @throws IOException if an I/O error occurs.
     */
    void writeBytes(final byte[] bytes) throws IOException {
        var done = 0;
        while (done < bytes.length) {
            ensure(1);
            final var n = Math.min(bytes.length - done, buffer.remaining());
            buffer.put(bytes, done, n);
            position += n;
            done += n;
        }
    }

    /**
     * Registers a material, which is stored once by content. Materials of the scene keep their own position.
     *
     * @param material material to register.
     * @return position of the material among the materials of the file.
     */
    private int registerMaterial(final Material material) {
        final var sceneIndex = sceneMaterialIndices.get(material);
        if (sceneIndex != null) {
            return sceneIndex;
        }
        final var bytes = encodeMaterial(material, material);
        final var key = ByteBuffer.wrap(bytes);
        final var existing = materialIndices.get(key);
        if (existing != null) {
            return existing;
        }
        final var index = materials.size();
        materials.add(bytes);
        materialIndices.put(key, index);
        return index;
    }

    /**
     * Adds the descriptors of the animation data of a chunk.
     *
     * @param attributes  list of descriptors.
     * @param chunk       chunk, already checked.
     * @param vertexCount number of vertices of the chunk.
     * @throws GeometryDataException if the node or the skin are not in the scene, or the joint palette is not valid.
     */
    private void addAnimatedAttributes(
            final List<Attribute> attributes, final DataChunk chunk, final int vertexCount)
            throws GeometryDataException {
        final var node = sceneReferences.nodeOf(chunk);
        final var skin = sceneReferences.skinOf(chunk);
        for (final var array : BinaryV3ChunkAnimationWriter.arraysOf(this, chunk, node, skin, vertexCount, order)) {
            final var attribute = new Attribute(array.semantic(), array.type(), array.components(), array.count(),
                    array.size());
            attribute.content = array.content();
            attributes.add(attribute);
        }
    }

    /**
     * Writes the section of the scene and one section for each of its animations.
     *
     * @param sceneEntries     entries where the section of the scene is added.
     * @param animationEntries entries where the sections of the animations are added.
     * @throws IOException if an I/O error occurs.
     */
    private void writeScene(final Entries sceneEntries, final Entries animationEntries) throws IOException {
        final var sceneWriter = new BinaryV3SceneWriter(this);
        final var start = beginSection();
        sceneWriter.writeScene(scene, sceneMaterialCount);
        endSection(sceneEntries, start);

        for (final var animation : scene.getAnimations()) {
            final var animationStart = beginSection();
            sceneWriter.writeAnimation(animation);
            endSection(animationEntries, animationStart);
        }
    }

    /**
     * Encodes a material section.
     *
     * @param material material to encode.
     * @param shared   material whose texture maps decide which ones are written, which is the same material unless
     *                 it is a material of the scene.
     * @return bytes of the section.
     */
    private byte[] encodeMaterial(final Material material, final Material shared) {
        final var properties = new ArrayList<byte[]>();
        if (material.isAmbientColorAvailable()) {
            properties.add(colorProperty(BinaryV3Format.PROPERTY_AMBIENT_COLOR, material.getAmbientRedColor(),
                    material.getAmbientGreenColor(), material.getAmbientBlueColor()));
        }
        if (material.isDiffuseColorAvailable()) {
            properties.add(colorProperty(BinaryV3Format.PROPERTY_DIFFUSE_COLOR, material.getDiffuseRedColor(),
                    material.getDiffuseGreenColor(), material.getDiffuseBlueColor()));
        }
        if (material.isSpecularColorAvailable()) {
            properties.add(colorProperty(BinaryV3Format.PROPERTY_SPECULAR_COLOR, material.getSpecularRedColor(),
                    material.getSpecularGreenColor(), material.getSpecularBlueColor()));
        }
        if (material.isSpecularCoefficientAvailable()) {
            final var data = new byte[Float.BYTES];
            ByteBuffer.wrap(data).order(order).putFloat(material.getSpecularCoefficient());
            properties.add(property(BinaryV3Format.PROPERTY_SPECULAR_COEFFICIENT, BinaryV3Format.TYPE_FLOAT, 1, data));
        }
        if (material.isTransparencyAvailable()) {
            properties.add(property(BinaryV3Format.PROPERTY_TRANSPARENCY, BinaryV3Format.TYPE_UNSIGNED_BYTE, 1,
                    new byte[]{(byte) (material.getTransparency() & BYTE_MASK)}));
        }
        if (material.isIlluminationAvailable()) {
            final var data = new byte[Integer.BYTES];
            ByteBuffer.wrap(data).order(order).putInt(material.getIllumination().value());
            properties.add(property(BinaryV3Format.PROPERTY_ILLUMINATION, BinaryV3Format.TYPE_INT, 1, data));
        }
        addPbrProperties(properties, material);
        addTextureProperties(properties, material, shared);

        var size = BinaryV3Format.MATERIAL_HEADER_SIZE;
        for (final var property : properties) {
            size += property.length;
        }
        final var result = ByteBuffer.allocate(size).order(order);
        result.putInt(material.getId());
        result.putInt(properties.size());
        for (final var property : properties) {
            result.put(property);
        }
        return result.array();
    }

    /**
     * Adds the properties of the PBR factors that are available. Nothing is added to materials without them, so their
     * bytes do not change.
     *
     * @param properties list of encoded properties.
     * @param material   material to encode.
     */
    private void addPbrProperties(final List<byte[]> properties, final Material material) {
        final var baseColor = MaterialColors.baseColorToWrite(material);
        if (baseColor != null) {
            properties.add(floatProperty(BinaryV3Format.PROPERTY_BASE_COLOR, baseColor));
        }
        if (material.isMetallicFactorAvailable()) {
            properties.add(floatProperty(BinaryV3Format.PROPERTY_METALLIC, material.getMetallicFactor()));
        }
        if (material.isRoughnessFactorAvailable()) {
            properties.add(floatProperty(BinaryV3Format.PROPERTY_ROUGHNESS, material.getRoughnessFactor()));
        }
        final var emissiveColor = MaterialColors.emissiveColorToWrite(material);
        if (emissiveColor != null) {
            properties.add(floatProperty(BinaryV3Format.PROPERTY_EMISSIVE_COLOR, emissiveColor));
        }
        if (material.isAlphaModeAvailable()) {
            properties.add(intProperty(BinaryV3Format.PROPERTY_ALPHA_MODE, material.getAlphaMode().value()));
        }
        if (material.isAlphaCutoffAvailable()) {
            properties.add(floatProperty(BinaryV3Format.PROPERTY_ALPHA_CUTOFF, material.getAlphaCutoff()));
        }
        if (material.isDoubleSided()) {
            properties.add(property(BinaryV3Format.PROPERTY_DOUBLE_SIDED, BinaryV3Format.TYPE_UNSIGNED_BYTE, 1,
                    new byte[]{1}));
        }
    }

    /**
     * Adds the properties of the texture maps that are available in both materials, each followed by its sampling
     * properties when they are not the default.
     *
     * @param properties list of encoded properties.
     * @param material   material to encode.
     * @param shared     material that must also have a texture map for it to be written.
     */
    private void addTextureProperties(final List<byte[]> properties, final Material material,
                                      final Material shared) {
        addTexture(properties, BinaryV3Format.PROPERTY_AMBIENT_TEXTURE,
                kept(material.getAmbientTextureMap(), shared.getAmbientTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_DIFFUSE_TEXTURE,
                kept(material.getDiffuseTextureMap(), shared.getDiffuseTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_SPECULAR_TEXTURE,
                kept(material.getSpecularTextureMap(), shared.getSpecularTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_ALPHA_TEXTURE,
                kept(material.getAlphaTextureMap(), shared.getAlphaTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_BUMP_TEXTURE,
                kept(material.getBumpTextureMap(), shared.getBumpTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_BASE_COLOR_TEXTURE,
                kept(material.getBaseColorTextureMap(), shared.getBaseColorTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_METALLIC_TEXTURE,
                kept(material.getMetallicTextureMap(), shared.getMetallicTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_ROUGHNESS_TEXTURE,
                kept(material.getRoughnessTextureMap(), shared.getRoughnessTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_EMISSIVE_TEXTURE,
                kept(material.getEmissiveTextureMap(), shared.getEmissiveTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_NORMAL_TEXTURE,
                kept(material.getNormalTextureMap(), shared.getNormalTextureMap()));
        addTexture(properties, BinaryV3Format.PROPERTY_OCCLUSION_TEXTURE,
                kept(material.getOcclusionTextureMap(), shared.getOcclusionTextureMap()));
    }

    /**
     * Returns a texture map of a material if the material shared with the chunks also has that map.
     *
     * @param texture texture map of the material to encode, or null.
     * @param shared  the same map of the shared material, or null if it does not have it.
     * @return the texture map to write, or null.
     */
    private static Texture kept(final Texture texture, final Texture shared) {
        return shared != null ? texture : null;
    }

    /**
     * Adds the property of a texture map and, if they are not the default, its scale and offset and its wrap modes
     * and texture coordinates set.
     *
     * @param properties list of encoded properties.
     * @param tag        tag of the texture property.
     * @param texture    texture map, or null if it is not available.
     */
    private void addTexture(final List<byte[]> properties, final int tag, final Texture texture) {
        if (texture == null) {
            return;
        }
        properties.add(textureProperty(tag, texture));
        if (texture.getScaleU() != 1.0f || texture.getScaleV() != 1.0f || texture.getOffsetU() != 0.0f
                || texture.getOffsetV() != 0.0f) {
            properties.add(floatProperty(tag + BinaryV3Format.PROPERTY_SCALE_OFFSET_DELTA, texture.getScaleU(),
                    texture.getScaleV(), texture.getOffsetU(), texture.getOffsetV()));
        }
        if (texture.getWrapModeU() != TextureWrapMode.REPEAT || texture.getWrapModeV() != TextureWrapMode.REPEAT
                || texture.getTextureCoordinatesSet() != 0) {
            final var data = new byte[TEXTURE_PROPERTY_COMPONENTS * Integer.BYTES];
            ByteBuffer.wrap(data).order(order).putInt(texture.getWrapModeU().value())
                    .putInt(texture.getWrapModeV().value()).putInt(texture.getTextureCoordinatesSet());
            properties.add(property(tag + BinaryV3Format.PROPERTY_WRAP_DELTA, BinaryV3Format.TYPE_INT,
                    TEXTURE_PROPERTY_COMPONENTS, data));
        }
    }

    /**
     * Encodes a property made of floats.
     *
     * @param tag    tag of the property.
     * @param values values of the property.
     * @return encoded property, padded.
     */
    private byte[] floatProperty(final int tag, final float... values) {
        final var data = new byte[values.length * Float.BYTES];
        ByteBuffer.wrap(data).order(order).asFloatBuffer().put(values);
        return property(tag, BinaryV3Format.TYPE_FLOAT, values.length, data);
    }

    /**
     * Encodes a property made of one integer.
     *
     * @param tag   tag of the property.
     * @param value value of the property.
     * @return encoded property, padded.
     */
    private byte[] intProperty(final int tag, final int value) {
        final var data = new byte[Integer.BYTES];
        ByteBuffer.wrap(data).order(order).putInt(value);
        return property(tag, BinaryV3Format.TYPE_INT, 1, data);
    }

    /**
     * Encodes a colour property.
     *
     * @param tag   tag of the property.
     * @param red   red component.
     * @param green green component.
     * @param blue  blue component.
     * @return encoded property, padded.
     */
    private byte[] colorProperty(final int tag, final short red, final short green, final short blue) {
        return property(tag, BinaryV3Format.TYPE_UNSIGNED_BYTE, COLOR_PROPERTY_COMPONENTS,
                new byte[]{(byte) (red & BYTE_MASK), (byte) (green & BYTE_MASK), (byte) (blue & BYTE_MASK)});
    }

    /**
     * Encodes a texture property.
     *
     * @param tag     tag of the property.
     * @param texture texture referred by the property.
     * @return encoded property, padded.
     */
    private byte[] textureProperty(final int tag, final Texture texture) {
        final var data = new byte[TEXTURE_PROPERTY_COMPONENTS * Integer.BYTES];
        ByteBuffer.wrap(data).order(order).putInt(texture.getId()).putInt(texture.getWidth())
                .putInt(texture.getHeight());
        return property(tag, BinaryV3Format.TYPE_INT, TEXTURE_PROPERTY_COMPONENTS, data);
    }

    /**
     * Encodes a property of a material: its header and its data padded to 8 bytes.
     *
     * @param tag        tag of the property.
     * @param type       component type.
     * @param components number of components.
     * @param data       data of the property.
     * @return encoded property.
     */
    private byte[] property(final int tag, final int type, final int components, final byte[] data) {
        final var result = ByteBuffer.allocate(BinaryV3Format.PROPERTY_HEADER_SIZE
                + (int) BinaryV3Format.align(data.length)).order(order);
        result.putInt(tag);
        result.putInt(type);
        result.putInt(components);
        result.putInt(0);
        result.put(data);
        return result.array();
    }

    /**
     * Adds the descriptor of an array if the array is available.
     *
     * @param attributes  list of descriptors.
     * @param semantic    semantic of the array.
     * @param type        component type.
     * @param components  components per vertex.
     * @param vertexCount number of vertices.
     * @param array       array (a float[] or a short[]), which can be null.
     * @param elementSize size in bytes of each element in the file.
     */
    private static void addAttribute(
            final List<Attribute> attributes, final int semantic, final int type, final int components,
            final int vertexCount, final Object array, final int elementSize) {
        if (array != null) {
            attributes.add(new Attribute(semantic, type, components, vertexCount,
                    (long) vertexCount * components * elementSize));
        }
    }

    /**
     * Checks that a name fits in the format, so that the file can be read
     * back.
     *
     * @param length length of the name in bytes of UTF-8.
     * @param what   description of the name, used in the message.
     * @throws GeometryDataException if the name is longer than
     *                         {@link BinaryV3Format#MAX_NAME_LENGTH} bytes.
     */
    private static void checkNameLength(final int length, final String what) throws GeometryDataException {
        if (length > BinaryV3Format.MAX_NAME_LENGTH) {
            throw new GeometryDataException("The " + what + " takes " + length + " bytes, more than "
                    + BinaryV3Format.MAX_NAME_LENGTH);
        }
    }

    /**
     * Updates the global bounding box.
     *
     * @param box bounding box of a chunk with vertices.
     */
    private void updateGlobalBox(final float[] box) {
        for (var i = 0; i < XYZ; i++) {
            if (!globalBoxInitialized || box[i] < globalBox[i]) {
                globalBox[i] = box[i];
            }
            if (!globalBoxInitialized || box[i + XYZ] > globalBox[i + XYZ]) {
                globalBox[i + XYZ] = box[i + XYZ];
            }
        }
        globalBoxInitialized = true;
    }

    /**
     * Starts a section, which begins at an aligned position.
     *
     * @return offset of the section.
     * @throws IOException if an I/O error occurs.
     */
    private long beginSection() throws IOException {
        writeZeros(BinaryV3Format.align(position) - position);
        flush();
        final var start = position;
        sectionCrc.reset();
        inSection = true;
        return start;
    }

    /**
     * Ends a section and registers its entry.
     *
     * @param entries entries of the type of the section.
     * @param start   offset of the section.
     * @throws IOException if an I/O error occurs.
     */
    private void endSection(final Entries entries, final long start) throws IOException {
        final var crc = flushSection();
        entries.add(start, position - start, crcEnabled ? crc : 0);
    }

    /**
     * Writes pending bytes and ends the CRC32 of the section.
     *
     * @return CRC32 of the section.
     * @throws IOException if an I/O error occurs.
     */
    private long flushSection() throws IOException {
        flush();
        inSection = false;
        return sectionCrc.getValue();
    }

    /**
     * Writes the entries of the table of contents of one type.
     *
     * @param type    type of the sections.
     * @param entries entries.
     * @throws IOException if an I/O error occurs.
     */
    private void writeEntries(final int type, final Entries entries) throws IOException {
        for (var i = 0; i < entries.count; i++) {
            putInt(type);
            putInt((int) entries.crcs[i]);
            putLong(entries.offsets[i]);
            putLong(entries.sizes[i]);
        }
    }

    /**
     * Makes sure that the buffer has room for a number of bytes.
     *
     * @param bytes number of bytes.
     * @throws IOException if an I/O error occurs.
     */
    private void ensure(final int bytes) throws IOException {
        if (buffer.remaining() < bytes) {
            flush();
        }
    }

    /**
     * Writes the content of the buffer to the file. Once a writing fails every later one fails too, because callers
     * can ignore the failure of a texture and the file must not be completed with wrong positions.
     *
     * @throws IOException if an I/O error occurs, or a previous writing failed.
     */
    private void flush() throws IOException {
        if (failed) {
            throw new IOException("The file is not valid because a previous writing failed");
        }
        buffer.flip();
        if (inSection && buffer.hasRemaining()) {
            sectionCrc.update(buffer.array(), 0, buffer.limit());
        }
        failed = true;
        while (buffer.hasRemaining()) {
            channel.write(buffer);
        }
        failed = false;
        buffer.clear();
    }

    /**
     * Writes a 64-bit integer.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    private void putLong(final long value) throws IOException {
        ensure(Long.BYTES);
        buffer.putLong(value);
        position += Long.BYTES;
    }

    /**
     * Writes a 32-bit float.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    private void putFloat(final float value) throws IOException {
        ensure(Float.BYTES);
        buffer.putFloat(value);
        position += Float.BYTES;
    }

    /**
     * Writes the matrix of a transformation as 16 doubles in column-major order.
     *
     * @param transform transformation to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeMatrix(final ProjectiveTransformation3D transform) throws IOException {
        final var matrix = transform.asMatrix();
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                putDouble(matrix.getElementAt(row, column));
            }
        }
    }

    /**
     * Writes colours as unsigned bytes.
     *
     * @param colors colours, with values from 0 to 255.
     * @throws IOException if an I/O error occurs.
     */
    private void writeColors(final short[] colors) throws IOException {
        for (final var color : colors) {
            ensure(1);
            buffer.put((byte) (color & BYTE_MASK));
            position++;
        }
    }

    /**
     * Writes indices.
     *
     * @param indices indices, already checked.
     * @param wide    true to use 32 bits, false to use 16 bits.
     * @throws IOException if an I/O error occurs.
     */
    private void writeIndices(final int[] indices, final boolean wide) throws IOException {
        if (wide) {
            var done = 0;
            while (done < indices.length) {
                ensure(Integer.BYTES);
                final var n = Math.min(indices.length - done, buffer.remaining() / Integer.BYTES);
                buffer.asIntBuffer().put(indices, done, n);
                buffer.position(buffer.position() + n * Integer.BYTES);
                position += (long) n * Integer.BYTES;
                done += n;
            }
        } else {
            for (final var index : indices) {
                ensure(Short.BYTES);
                buffer.putShort((short) (index & SHORT_MASK));
                position += Short.BYTES;
            }
        }
    }

    /**
     * Copies a stream through the buffer.
     *
     * @param input stream to copy.
     * @return number of bytes copied.
     * @throws IOException if an I/O error occurs.
     */
    private long copy(final InputStream input) throws IOException {
        var total = 0L;
        while (true) {
            ensure(1);
            final var n = input.read(buffer.array(), buffer.position(), buffer.remaining());
            if (n < 0) {
                return total;
            }
            buffer.position(buffer.position() + n);
            position += n;
            total += n;
        }
    }

    /**
     * Descriptor of an array of a chunk.
     */
    private static final class Attribute {

        /**
         * Semantic of the array.
         */
        private final int semantic;

        /**
         * Component type.
         */
        private final int type;

        /**
         * Components per element.
         */
        private final int components;

        /**
         * Number of elements.
         */
        private final int count;

        /**
         * Size of the array in bytes.
         */
        private final long size;

        /**
         * Offset of the array from the start of the section.
         */
        private long offset;

        /**
         * Bytes of the array of the name of the chunk (semantic name), or bytes of the name of an extra attribute.
         */
        private byte[] bytes;

        /**
         * Values of an extra attribute.
         */
        private float[] values;

        /**
         * Offset of the name of an extra attribute from the start of the section.
         */
        private long nameOffset;

        /**
         * Writer of the array, for the arrays of the animation data, or null.
         */
        private BinaryV3ChunkAnimationWriter.Content content;

        /**
         * Constructor.
         *
         * @param semantic   semantic of the array.
         * @param type       component type.
         * @param components components per element.
         * @param count      number of elements.
         * @param size       size of the array in bytes.
         */
        private Attribute(final int semantic, final int type, final int components, final int count,
                          final long size) {
            this.semantic = semantic;
            this.type = type;
            this.components = components;
            this.count = count;
            this.size = size;
        }
    }

    /**
     * Entries of the table of contents of one type of section, kept in growing arrays.
     */
    private static final class Entries {

        /**
         * Offsets of the sections.
         */
        private long[] offsets = new long[INITIAL_ENTRIES];

        /**
         * Sizes of the sections.
         */
        private long[] sizes = new long[INITIAL_ENTRIES];

        /**
         * CRC32 of the sections, or zero.
         */
        private long[] crcs = new long[INITIAL_ENTRIES];

        /**
         * Number of entries.
         */
        private int count;

        /**
         * Adds an entry.
         *
         * @param offset offset of the section.
         * @param size   size of the section.
         * @param crc    CRC32 of the section, or zero.
         */
        private void add(final long offset, final long size, final long crc) {
            if (count == offsets.length) {
                final var capacity = (int) Math.min((long) count + (count >> 1) + 1, ChunkArrays.MAX_ARRAY_LENGTH);
                offsets = Arrays.copyOf(offsets, capacity);
                sizes = Arrays.copyOf(sizes, capacity);
                crcs = Arrays.copyOf(crcs, capacity);
            }
            offsets[count] = offset;
            sizes[count] = size;
            crcs[count] = crc & INT_MASK;
            count++;
        }
    }
}
