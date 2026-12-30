/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.json;

import com.irurueta.algebra.Matrix;
import com.irurueta.algebra.WrongSizeException;
import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.AlphaMode;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.Illumination;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.Base64Sink;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Common part of the parsers of the JSON mesh documents ({@link JsonV1Parser} and {@link JsonV2Parser}), which read a
 * document through a {@link JsonParser}.
 * <p>
 * The document is read in the order that a reader needs: {@link #readStructure()} checks the document and finds where
 * the textures and the chunks are, {@link #readTextures(TextureHandler)} and {@link #readMaterials()} read them, and
 * {@link #hasNextChunk()} and {@link #readChunk()} read one chunk each time. What differs between versions (the keys
 * of the chunks, where the materials are and how they refer to the textures) is provided by the subclasses, and the
 * rest is shared: scalars, numeric arrays, colours, attributes, transforms, the properties of the materials and the
 * checks of consistency.
 * <p>
 * The parser accepts any order and white space, ignores unknown keys and rejects repeated known keys. The scalars of
 * a chunk should go before its arrays so that each array is allocated once with its expected length; otherwise the
 * length is deduced and checked at the end of the chunk. Declared lengths are checked against the bytes left in the
 * document before any array is allocated, and every violation is reported as a {@link GeometryDataException}.
 * {@code null} is only valid as a value of a float array and of a float property, and is read as {@code NaN}.
 * Instances are not thread safe, and the textures, materials and chunks must not be read while chunks are being
 * iterated.
 */
public abstract class AbstractJsonGeometryParser implements JsonGeometryParser {

    /**
     * Nesting level of the members of the top object.
     */
    static final int TOP_DEPTH = 1;

    /**
     * Number of coordinates of a point.
     */
    static final int XYZ = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    static final int UV = 2;

    /**
     * Number of values of a colour.
     */
    static final int RGB = 3;

    /**
     * Message used when a value that should not be negative is.
     */
    static final String NEGATIVE_VALUE = "Negative value of ";

    /**
     * Message used when an array has not the required number of values.
     */
    static final String WRONG_LENGTH = "Wrong number of values of ";

    /**
     * Keys of a material, common to every version, that cannot be repeated.
     */
    static final Set<String> COMMON_MATERIAL_KEYS = Set.of(JsonV2Format.KEY_ID, JsonV2Format.KEY_AMBIENT_COLOR,
            JsonV2Format.KEY_DIFFUSE_COLOR, JsonV2Format.KEY_SPECULAR_COLOR, JsonV2Format.KEY_SPECULAR_COEFFICIENT,
            JsonV2Format.KEY_TRANSPARENCY, JsonV2Format.KEY_ILLUMINATION, JsonV2Format.KEY_BASE_COLOR,
            JsonV2Format.KEY_METALLIC, JsonV2Format.KEY_ROUGHNESS, JsonV2Format.KEY_EMISSIVE_COLOR,
            JsonV2Format.KEY_ALPHA_MODE, JsonV2Format.KEY_ALPHA_CUTOFF, JsonV2Format.KEY_DOUBLE_SIDED);

    /**
     * Keys of the texture references of a material that cannot be repeated.
     */
    static final Set<String> MAP_KEYS = Set.of(JsonV2Format.MAP_AMBIENT, JsonV2Format.MAP_DIFFUSE,
            JsonV2Format.MAP_SPECULAR, JsonV2Format.MAP_ALPHA, JsonV2Format.MAP_BUMP, JsonV2Format.MAP_BASE_COLOR,
            JsonV2Format.MAP_METALLIC, JsonV2Format.MAP_ROUGHNESS, JsonV2Format.MAP_EMISSIVE,
            JsonV2Format.MAP_NORMAL, JsonV2Format.MAP_OCCLUSION);

    /**
     * Keys of a texture reference that cannot be repeated.
     */
    static final Set<String> REFERENCE_KEYS = Set.of(JsonV2Format.KEY_ID, JsonV2Format.KEY_WIDTH,
            JsonV2Format.KEY_HEIGHT, JsonV2Format.KEY_SCALE, JsonV2Format.KEY_OFFSET, JsonV2Format.KEY_WRAP,
            JsonV2Format.KEY_TEXTURE_COORDINATES_SET);

    /**
     * Keys of a chunk that cannot be repeated.
     */
    static final Set<String> CHUNK_KEYS = Set.of(JsonV2Format.KEY_PRIMITIVE_TYPE, JsonV2Format.KEY_NAME,
            JsonV2Format.KEY_MATERIAL_INDEX, JsonV2Format.KEY_VERTEX_COUNT, JsonV2Format.KEY_INDEX_COUNT,
            JsonV2Format.KEY_MIN_CORNER, JsonV2Format.KEY_MAX_CORNER, JsonV2Format.KEY_TRANSFORM,
            JsonV2Format.KEY_INDEX_COMPONENT_TYPE, JsonV2Format.KEY_INDICES, JsonV2Format.KEY_POSITIONS,
            JsonV2Format.KEY_NORMALS, JsonV2Format.KEY_TEXTURE_COORDS, JsonV2Format.KEY_COLOR_COMPONENTS,
            JsonV2Format.KEY_COLORS, JsonV2Format.KEY_TEXTURE_COORDS_2, JsonV2Format.KEY_FLOAT_COLORS,
            JsonV2Format.KEY_ATTRIBUTES);

    /**
     * Keys of the animation data of a chunk, which are only read with animated reading enabled, and cannot be
     * repeated then.
     */
    static final Set<String> ANIMATION_KEYS = Set.of(JsonV2Format.KEY_NODE, JsonV2Format.KEY_SKIN,
            JsonV2Format.KEY_INFLUENCES_PER_VERTEX, JsonV2Format.KEY_JOINT_PALETTE, JsonV2Format.KEY_JOINT_INDICES,
            JsonV2Format.KEY_JOINT_WEIGHTS, JsonV2Format.KEY_MORPH_TARGETS);

    /**
     * Nesting level of the members of a texture of the array of textures.
     */
    private static final int TEXTURE_DEPTH = 3;

    /**
     * Number of values of the base colour.
     */
    private static final int RGBA = 4;

    /**
     * Side of the transform matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Number of values of the transform.
     */
    private static final int MATRIX_VALUES = MATRIX_SIZE * MATRIX_SIZE;

    /**
     * Number of values of the corners of a box.
     */
    private static final int BOX_VALUES = 2 * XYZ;

    /**
     * Maximum value of a colour component of a material.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Maximum number of components of the colours of a chunk.
     */
    private static final int MAX_COLOR_COMPONENTS = 4;

    /**
     * Initial capacity of the arrays whose length is not known.
     */
    private static final int INITIAL_CAPACITY = 1024;

    /**
     * Number of bytes that a group of base64 characters decodes to.
     */
    private static final int BASE64_GROUP_BYTES = 3;

    /**
     * Number of characters of a group of base64 characters.
     */
    private static final int BASE64_GROUP_CHARS = 4;

    /**
     * Number of bytes of a 16 bit value.
     */
    private static final int SHORT_BYTES = Short.BYTES;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Mask to get an unsigned short.
     */
    private static final int SHORT_MASK = 0xFFFF;

    /**
     * Description of the values of an extra attribute, for messages.
     */
    private static final String ATTRIBUTE_VALUES = " values";

    /**
     * Start of the message of a number of vertices that is not the declared one.
     */
    private static final String VERTICES_NOT = "The number of vertices is not ";

    /**
     * Start of the message of a number of indices that is not the declared one.
     */
    private static final String INDICES_NOT = "The number of indices is not ";

    /**
     * Keys of a texture that cannot be repeated.
     */
    private static final Set<String> TEXTURE_KEYS = Set.of(JsonV2Format.KEY_ID, JsonV2Format.KEY_WIDTH,
            JsonV2Format.KEY_HEIGHT, JsonV2Format.KEY_REMOTE_URL, JsonV2Format.KEY_REMOTE_ID, JsonV2Format.KEY_DATA);

    /**
     * Keys of an extra attribute that cannot be repeated.
     */
    private static final Set<String> ATTRIBUTE_KEYS = Set.of(JsonV2Format.KEY_NAME,
            JsonV2Format.KEY_COMPONENT_TYPE, JsonV2Format.KEY_COMPONENTS, JsonV2Format.KEY_VALUES);

    /**
     * File access to the bytes of the document.
     */
    protected final AbstractFileAccess fileAccess;

    /**
     * Position of the first byte of the document.
     */
    protected final long start;

    /**
     * Position after the last byte of the document.
     */
    protected final long end;

    /**
     * Parser of the document.
     */
    protected final JsonParser parser;

    /**
     * Position of the value of the textures, or -1 if there are none.
     */
    protected long texturesPosition = -1;

    /**
     * Position of the value of the chunks, or -1 if there are none.
     */
    protected long chunksPosition = -1;

    /**
     * Position of the value of the materials, or -1 if there are none.
     */
    protected long materialsPosition = -1;

    /**
     * Position of the key of the materials when the footer was used, or -1.
     */
    protected long footerPosition = -1;

    /**
     * Declared number of chunks, or -1.
     */
    protected long chunkCount = -1;

    /**
     * Declared number of materials, or -1.
     */
    protected long materialCount = -1;

    /**
     * Declared number of textures, or -1.
     */
    protected long textureCount = -1;

    /**
     * Declared minimum corner of the bounding box, or null.
     */
    protected float[] minCorner;

    /**
     * Declared maximum corner of the bounding box, or null.
     */
    protected float[] maxCorner;

    /**
     * Materials read by {@link #readMaterials()}, or null if they have not been read.
     */
    protected Material[] materials;

    /**
     * Indicates that the structure has been read.
     */
    protected boolean structureRead;

    /**
     * Indicates that the animation data of chunks is read.
     */
    private boolean animationEnabled;

    /**
     * Indicates that chunks are being iterated.
     */
    private boolean iterating;

    /**
     * Indicates that the end of the chunks has been reached.
     */
    private boolean finished;

    /**
     * Number of chunks read.
     */
    private long chunksRead;

    /**
     * Constructor.
     *
     * @param fileAccess file access to the bytes of the document. It is moved by this parser but not closed.
     * @param start      position of the first byte of the document.
     * @param end        position after the last byte of the document.
     * @throws IllegalArgumentException if the file access is null or the range is not valid.
     */
    AbstractJsonGeometryParser(final AbstractFileAccess fileAccess, final long start, final long end) {
        this.parser = new JsonParser(fileAccess, start, end);
        this.fileAccess = fileAccess;
        this.start = start;
        this.end = end;
    }

    /**
     * Gets the position of the next byte to be read by the parser, which can be used to notify the progress.
     *
     * @return position in the file access.
     */
    @Override
    public long getPosition() {
        return parser.getPosition();
    }

    /**
     * Gets the number of chunks declared by the document.
     *
     * @return declared number of chunks, or -1 if it is not declared.
     */
    @Override
    public long getChunkCount() {
        return chunkCount;
    }

    /**
     * Gets the number of materials declared by the document.
     *
     * @return declared number of materials, or -1 if it is not declared.
     */
    @Override
    public long getMaterialCount() {
        return materialCount;
    }

    /**
     * Gets the number of textures declared by the document.
     *
     * @return declared number of textures, or -1 if it is not declared.
     */
    @Override
    public long getTextureCount() {
        return textureCount;
    }

    /**
     * Gets the declared minimum corner of the global bounding box.
     *
     * @return array with 3 values, or null if it is not declared.
     */
    @Override
    public float[] getMinCorner() {
        return minCorner;
    }

    /**
     * Gets the declared maximum corner of the global bounding box.
     *
     * @return array with 3 values, or null if it is not declared.
     */
    @Override
    public float[] getMaxCorner() {
        return maxCorner;
    }

    /**
     * Indicates if the footer was used by {@link #readStructure()}, so that the chunks were not scanned.
     *
     * @return true if the chunks were skipped by jumping to the materials.
     */
    @Override
    public boolean isFooterUsed() {
        return footerPosition >= 0;
    }

    /**
     * Enables or disables the reading of the animation data of chunks.
     *
     * @param animationEnabled true to read the animation data of chunks.
     */
    @Override
    public final void setAnimationEnabled(final boolean animationEnabled) {
        this.animationEnabled = animationEnabled;
    }

    /**
     * Checks the document and finds the textures and the chunks, keeping their positions. The chunks are not read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    @Override
    public final void readStructure() throws IOException, GeometryDataException {
        readDocumentStructure();
        structureRead = true;
    }

    /**
     * Reads the textures, passing each one to the handler.
     *
     * @param handler handler of the textures.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a texture is not valid, the number of textures is not the declared one, or the
     *                               handler fails.
     * @throws IllegalStateException if the structure has not been read or chunks are being iterated.
     */
    @Override
    public void readTextures(final TextureHandler handler) throws IOException, GeometryDataException {
        requireIdle();
        var count = 0L;
        if (texturesPosition >= 0) {
            parser.seek(texturesPosition, TOP_DEPTH);
            parser.beginArray();
            while (parser.hasNext()) {
                readTexture(handler);
                count++;
            }
            parser.endArray();
        }
        if (textureCount >= 0 && textureCount != count) {
            throw new GeometryDataException("The number of textures is not " + textureCount);
        }
    }

    /**
     * Reads the materials. Each material is created once, so chunks share them. It must be called before
     * {@link #hasNextChunk()}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a material is not valid or the number of materials is not the declared one.
     * @throws IllegalStateException if the structure has not been read or chunks are being iterated.
     */
    @Override
    public void readMaterials() throws IOException, GeometryDataException {
        requireIdle();
        final var result = new ArrayList<Material>();
        if (materialsPosition >= 0) {
            parser.seek(materialsPosition, TOP_DEPTH);
            parser.beginArray();
            while (parser.hasNext()) {
                result.add(readMaterial());
            }
            parser.endArray();
        }
        if (materialCount >= 0 && materialCount != result.size()) {
            throw new GeometryDataException("The number of materials is not " + materialCount);
        }
        materials = result.toArray(new Material[0]);
    }

    /**
     * Indicates if there is another chunk. The first call starts the iteration, and the call that returns false
     * checks the number of chunks and, when the footer was used, that the materials follow the chunks.
     *
     * @return true if {@link #readChunk()} can be called.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunks are not valid, or there are more or less chunks than declared.
     * @throws IllegalStateException if the structure or the materials have not been read.
     */
    @Override
    public boolean hasNextChunk() throws IOException, GeometryDataException {
        if (finished) {
            return false;
        }
        if (!iterating) {
            requireIdle();
            if (materials == null) {
                throw new IllegalStateException("The materials have not been read");
            }
            if (chunksPosition < 0) {
                finishChunks();
                return false;
            }
            parser.seek(chunksPosition, TOP_DEPTH);
            parser.beginArray();
            iterating = true;
        }
        if (parser.hasNext()) {
            if (chunkCount >= 0 && chunksRead >= chunkCount) {
                throw new GeometryDataException("There are more chunks than " + chunkCount);
            }
            return true;
        }
        parser.endArray();
        finishChunks();
        return false;
    }

    /**
     * Reads the next chunk. {@link #hasNextChunk()} must have returned true.
     *
     * @return the chunk, which is consistent: array lengths, indices and colours have been checked.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    @Override
    public DataChunk readChunk() throws IOException, GeometryDataException {
        return readChunk(GeometryReader.UNLIMITED_VERTICES, null).chunk();
    }

    /**
     * Reads the next chunk, staging it in a file when it has more vertices than a limit. {@link #hasNextChunk()} must
     * have returned true.
     *
     * @param maxVertices maximum number of vertices of a chunk that is returned whole.
     * @param staging     staging file, or null to return every chunk whole.
     * @return the chunk, or the description of the staged chunk. Exactly one of the two is not null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    @Override
    public ChunkResult readChunk(final int maxVertices, final ChunkStaging staging)
            throws IOException, GeometryDataException {
        final var chunk = new DataChunk();
        final var state = new ChunkState();
        final var seen = new HashSet<String>();
        JsonChunkStager stager = null;
        parser.beginObject();
        while (parser.hasNext()) {
            final var key = chunkKey(parser.nextName());
            if (key == null) {
                parser.skipValue();
                continue;
            }
            checkRepeated(CHUNK_KEYS, seen, key);
            checkRepeated(ANIMATION_KEYS, seen, key);
            state.animated |= ANIMATION_KEYS.contains(key);
            if (staging != null && JsonChunkStager.isArray(key)) {
                if (stager == null && (state.vertexCount < 0 || state.vertexCount > maxVertices)) {
                    stager = new JsonChunkStager(parser, staging, isBase64Allowed(), end);
                }
                if (stager != null) {
                    stager.stage(key, state.vertexCount, state.indexCount, state.colorComponents,
                            state.indexComponentType, state.influences);
                    continue;
                }
            }
            readChunkMember(key, chunk, state);
        }
        parser.endObject();
        if (stager == null) {
            completeChunk(chunk, state);
            chunksRead++;
            return new ChunkResult(chunk, null, state.animation());
        }
        return finishStaged(chunk, state, stager, maxVertices);
    }

    /**
     * Gets an array length as an {@code int}.
     *
     * @param elements number of elements, or a negative value if it is not known.
     * @return the length, or -1 if it is not known.
     * @throws GeometryDataException if the length is too large for an array.
     */
    public static int arrayLength(final long elements) throws GeometryDataException {
        if (elements < 0) {
            return -1;
        }
        if (elements > ChunkArrays.MAX_ARRAY_LENGTH) {
            throw new GeometryDataException("Too many values: " + elements);
        }
        return (int) elements;
    }

    /**
     * Reads the members of the top object that this parser needs to know before the textures and the chunks are
     * read, and finds their positions. {@link #structureRead} is set by the caller.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    abstract void readDocumentStructure() throws IOException, GeometryDataException;

    /**
     * Checks what follows the last chunk. It is called once, when the array of chunks has been read and their number
     * has been checked, and the parser is in the top object.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the document is not valid.
     */
    abstract void finishDocument() throws IOException, GeometryDataException;

    /**
     * Gets the keys of a material that cannot be repeated.
     *
     * @return known keys of a material.
     */
    abstract Set<String> materialKeys();

    /**
     * Reads the value of a member of a material that is not common to every version (the references to textures).
     * Unknown members must be skipped.
     *
     * @param name     name of the member, already consumed.
     * @param material material to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    abstract void readMaterialExtra(String name, Material material) throws IOException, GeometryDataException;

    /**
     * Called when all the members of a material have been read.
     *
     * @param material material that has been read.
     * @throws GeometryDataException if the material is not valid.
     */
    abstract void completeMaterial(Material material) throws GeometryDataException;

    /**
     * Called for each texture of the textures array, once its size is known.
     *
     * @param id     id of the texture.
     * @param width  width of the texture, or -1 if it is not known.
     * @param height height of the texture, or -1 if it is not known.
     */
    abstract void textureRead(int id, int width, int height);

    /**
     * Gets the key of a chunk in the terms of version 2, which are the ones used by this class.
     *
     * @param name name of the member of the chunk, as it is in the document.
     * @return key of version 2 that has the same meaning, or null if the member is unknown, which is skipped.
     */
    abstract String chunkKey(String name);

    /**
     * Reads the material of a chunk. It is the value of the member that {@link #chunkKey(String)} maps to
     * {@link JsonV2Format#KEY_MATERIAL_INDEX}.
     *
     * @return the material.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    abstract Material readChunkMaterial() throws IOException, GeometryDataException;

    /**
     * Indicates whether the numeric arrays of a chunk can be written as base64.
     *
     * @return true if a string is accepted as the value of an array.
     */
    abstract boolean isBase64Allowed();

    /**
     * Reads a member of a texture reference or sampling, if it is one of the known ones.
     *
     * @param name      name of the member, already consumed.
     * @param reference reference to be updated.
     * @return true if the member has been read, false if it is not a member of a reference and has not been consumed.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    final boolean readReferenceMember(final String name, final TextureReference reference)
            throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_ID -> reference.setId(parser.nextInt());
            case JsonV2Format.KEY_WIDTH -> reference.width = readNonNegativeInt(name);
            case JsonV2Format.KEY_HEIGHT -> reference.height = readNonNegativeInt(name);
            case JsonV2Format.KEY_SCALE -> reference.scale = parser.nextFloats(UV);
            case JsonV2Format.KEY_OFFSET -> reference.offset = parser.nextFloats(UV);
            case JsonV2Format.KEY_WRAP -> reference.wrap = readWrapModes();
            case JsonV2Format.KEY_TEXTURE_COORDINATES_SET -> {
                final var set = parser.nextInt();
                if (set != 0 && set != 1) {
                    throw new GeometryDataException("Invalid texture coordinates set " + set);
                }
                reference.set = set;
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    /**
     * Sets the texture of a map of a material.
     *
     * @param map      name of the map, one of {@link #MAP_KEYS}.
     * @param material material to be updated.
     * @param texture  texture of the map.
     */
    static void setTextureMap(final String map, final Material material, final Texture texture) {
        switch (map) {
            case JsonV2Format.MAP_AMBIENT -> material.setAmbientTextureMap(texture);
            case JsonV2Format.MAP_DIFFUSE -> material.setDiffuseTextureMap(texture);
            case JsonV2Format.MAP_SPECULAR -> material.setSpecularTextureMap(texture);
            case JsonV2Format.MAP_ALPHA -> material.setAlphaTextureMap(texture);
            case JsonV2Format.MAP_BUMP -> material.setBumpTextureMap(texture);
            case JsonV2Format.MAP_BASE_COLOR -> material.setBaseColorTextureMap(texture);
            case JsonV2Format.MAP_METALLIC -> material.setMetallicTextureMap(texture);
            case JsonV2Format.MAP_ROUGHNESS -> material.setRoughnessTextureMap(texture);
            case JsonV2Format.MAP_EMISSIVE -> material.setEmissiveTextureMap(texture);
            case JsonV2Format.MAP_NORMAL -> material.setNormalTextureMap(texture);
            default -> material.setOcclusionTextureMap(texture);
        }
    }

    /**
     * Reads the width or the height of a texture of the array of textures.
     *
     * @param name name of the member, for messages.
     * @return the size, or -1 if it is not known.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not a valid size.
     */
    int readTextureSize(final String name) throws IOException, GeometryDataException {
        return readNonNegativeInt(name);
    }

    /**
     * Reads a colour of a material.
     *
     * @return red, green and blue between 0 and 255.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the colour is not valid.
     */
    short[] readColor() throws IOException, GeometryDataException {
        return parser.nextUnsignedBytes(RGB);
    }

    /**
     * Throws an exception if a known key is repeated.
     *
     * @param known keys that cannot be repeated.
     * @param seen  keys already found, which is updated.
     * @param name  key found now.
     * @throws GeometryDataException if the key is known and was already found.
     */
    static void checkRepeated(final Set<String> known, final Set<String> seen, final String name)
            throws GeometryDataException {
        if (known.contains(name) && !seen.add(name)) {
            throw new GeometryDataException("Repeated key " + name);
        }
    }

    /**
     * Gets the value of an enumeration from its name.
     *
     * @param type type of the enumeration.
     * @param name name of the value.
     * @param <E>  type of the enumeration.
     * @return the value.
     * @throws GeometryDataException if there is no such value.
     */
    static <E extends Enum<E>> E enumValue(final Class<E> type, final String name) throws GeometryDataException {
        try {
            return Enum.valueOf(type, name);
        } catch (final IllegalArgumentException e) {
            throw new GeometryDataException("Invalid " + type.getSimpleName() + " " + name, e);
        }
    }

    /**
     * Gets the number of values expected in an array with a number of values for each vertex.
     *
     * @param vertexCount number of vertices, or -1 if it is not known.
     * @param components  number of values of each vertex, or -1 if it is not known.
     * @return number of values, or -1 if it is not known.
     */
    static long expected(final long vertexCount, final long components) {
        return vertexCount < 0 || components < 0 ? -1 : vertexCount * components;
    }

    /**
     * Gets the size of the component type of the indices.
     *
     * @param type component type.
     * @return size in bytes, or zero if the type is not valid for indices.
     */
    static int indexSize(final int type) {
        return switch (type) {
            case JsonV2Format.COMPONENT_TYPE_UNSIGNED_BYTE -> 1;
            case JsonV2Format.COMPONENT_TYPE_UNSIGNED_SHORT -> SHORT_BYTES;
            case JsonV2Format.COMPONENT_TYPE_UNSIGNED_INT -> Integer.BYTES;
            default -> 0;
        };
    }

    /**
     * Checks that the structure has been read and that chunks are not being iterated.
     *
     * @throws IllegalStateException if the structure has not been read or chunks are being iterated.
     */
    final void requireIdle() {
        if (!structureRead) {
            throw new IllegalStateException("The structure has not been read");
        }
        if (iterating) {
            throw new IllegalStateException("Chunks are being iterated");
        }
    }

    /**
     * Indicates if the animation data of chunks is read.
     *
     * @return true if animated reading is enabled.
     */
    final boolean isAnimationEnabled() {
        return animationEnabled;
    }

    /**
     * Reads an integer that is not negative.
     *
     * @param name name of the member, for messages.
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not an integer or is negative.
     */
    final int readNonNegativeInt(final String name) throws IOException, GeometryDataException {
        final var value = parser.nextInt();
        if (value < 0) {
            throw new GeometryDataException(NEGATIVE_VALUE + name);
        }
        return value;
    }

    /**
     * Reads a float, where {@code null} is read as {@code NaN}.
     *
     * @return the value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the next value is neither a number nor null.
     */
    final float readFloat() throws IOException, GeometryDataException {
        if (parser.peek() == JsonParser.Token.NULL) {
            parser.nextNull();
            return Float.NaN;
        }
        return parser.nextFloat();
    }

    /**
     * Reads a material.
     *
     * @return the material.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the material is not valid.
     */
    final Material readMaterial() throws IOException, GeometryDataException {
        final var material = new Material();
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(materialKeys(), seen, name);
            readMaterialMember(name, material);
        }
        parser.endObject();
        completeMaterial(material);
        return material;
    }

    /**
     * Reads the two wrap modes of a texture reference.
     *
     * @return wrap modes along U and V.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if there are not two valid modes.
     */
    final TextureWrapMode[] readWrapModes() throws IOException, GeometryDataException {
        final var result = new TextureWrapMode[UV];
        parser.beginArray();
        for (var i = 0; i < UV; i++) {
            if (!parser.hasNext()) {
                throw new GeometryDataException(WRONG_LENGTH + JsonV2Format.KEY_WRAP);
            }
            result[i] = enumValue(TextureWrapMode.class, parser.nextString());
        }
        if (parser.hasNext()) {
            throw new GeometryDataException(WRONG_LENGTH + JsonV2Format.KEY_WRAP);
        }
        parser.endArray();
        return result;
    }

    /**
     * Computes the corners of the box of some coordinates, ignoring values that are not numbers.
     *
     * @param coords coordinates.
     * @return 3 minimum values and 3 maximum values.
     */
    private static float[] computeCorners(final float[] coords) {
        final var result = new float[BOX_VALUES];
        Arrays.fill(result, 0, XYZ, Float.POSITIVE_INFINITY);
        Arrays.fill(result, XYZ, BOX_VALUES, Float.NEGATIVE_INFINITY);
        for (var i = 0; i < coords.length; i += XYZ) {
            for (var k = 0; k < XYZ; k++) {
                final var value = coords[i + k];
                if (value < result[k]) {
                    result[k] = value;
                }
                if (value > result[XYZ + k]) {
                    result[XYZ + k] = value;
                }
            }
        }
        return result;
    }

    /**
     * Finishes a chunk whose arrays have been copied to the staging file: when it fits in the limit it is read back,
     * and otherwise it is described so that it can be divided.
     *
     * @param chunk       chunk with the scalars that have been read.
     * @param state       scalars of the chunk.
     * @param stager      stager that copied the arrays.
     * @param maxVertices maximum number of vertices of a chunk that is returned whole.
     * @return the chunk or its description.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not consistent.
     */
    private ChunkResult finishStaged(final DataChunk chunk, final ChunkState state, final JsonChunkStager stager,
                                     final int maxVertices) throws IOException, GeometryDataException {
        stager.end();
        final var vertexCount = stager.getVertexCount();
        if (state.vertexCount >= 0 && state.vertexCount != vertexCount) {
            throw new GeometryDataException(VERTICES_NOT + state.vertexCount);
        }
        if (state.indexCount >= 0 && state.indexCount != stager.getIndexCount()) {
            throw new GeometryDataException(INDICES_NOT + state.indexCount);
        }

        final ChunkResult result;
        if (vertexCount <= maxVertices) {
            stager.fill(chunk);
            completeChunk(chunk, state);
            result = new ChunkResult(chunk, null, state.animation());
        } else {
            final var stored = stager.describe(chunk, vertexCount, state.colorComponents);
            result = new ChunkResult(null, stored, state.animated
                    ? stager.describeAnimation(state.node, state.skin, chunk, state.influences, vertexCount) : null);
        }
        chunksRead++;
        return result;
    }

    /**
     * Checks the count of chunks at the end of the array, and then the end of the document.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the count is not the declared one or the end of the document is not valid.
     */
    private void finishChunks() throws IOException, GeometryDataException {
        finished = true;
        iterating = false;
        if (chunkCount >= 0 && chunkCount != chunksRead) {
            throw new GeometryDataException("The number of chunks is not " + chunkCount);
        }
        finishDocument();
    }

    /**
     * Reads a texture and passes it to the handler.
     *
     * @param handler handler of the textures.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the texture is not valid.
     */
    private void readTexture(final TextureHandler handler) throws IOException, GeometryDataException {
        var id = 0;
        var hasId = false;
        var width = -1;
        var height = -1;
        String remoteUrl = null;
        String remoteId = null;
        var dataPosition = -1L;
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(TEXTURE_KEYS, seen, name);
            switch (name) {
                case JsonV2Format.KEY_ID -> {
                    id = parser.nextInt();
                    hasId = true;
                }
                case JsonV2Format.KEY_WIDTH -> width = readTextureSize(name);
                case JsonV2Format.KEY_HEIGHT -> height = readTextureSize(name);
                case JsonV2Format.KEY_REMOTE_URL -> remoteUrl = parser.nextString();
                case JsonV2Format.KEY_REMOTE_ID -> remoteId = parser.nextString();
                case JsonV2Format.KEY_DATA -> {
                    if (parser.peek() != JsonParser.Token.STRING) {
                        throw new GeometryDataException("The data of a texture is not a string");
                    }
                    dataPosition = parser.getPosition();
                    parser.skipValue();
                }
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (!hasId) {
            throw new GeometryDataException("Texture without id");
        }
        final var position = dataPosition;
        textureRead(id, width, height);
        handler.onTexture(id, width, height, remoteUrl, remoteId,
                position < 0 ? null : sink -> copyImage(position, sink));
    }

    /**
     * Copies the image of a texture, using another parser so that the reading of the textures is not disturbed.
     *
     * @param position position of the string with the base64 image.
     * @param sink     receives the bytes of the image.
     * @return number of bytes of the image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image is not valid base64, or the sink fails.
     */
    private long copyImage(final long position, final Base64Sink sink) throws IOException, GeometryDataException {
        final var imageParser = new JsonParser(fileAccess, start, end);
        imageParser.seek(position, TEXTURE_DEPTH);
        return imageParser.nextBase64(sink);
    }

    /**
     * Reads the value of a member of a material.
     *
     * @param name     name of the member, already consumed.
     * @param material material to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private void readMaterialMember(final String name, final Material material)
            throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_ID -> material.setId(parser.nextInt());
            case JsonV2Format.KEY_AMBIENT_COLOR -> {
                final var color = readColor();
                material.setAmbientColor(color[0], color[1], color[2]);
            }
            case JsonV2Format.KEY_DIFFUSE_COLOR -> {
                final var color = readColor();
                material.setDiffuseColor(color[0], color[1], color[2]);
            }
            case JsonV2Format.KEY_SPECULAR_COLOR -> {
                final var color = readColor();
                material.setSpecularColor(color[0], color[1], color[2]);
            }
            case JsonV2Format.KEY_SPECULAR_COEFFICIENT -> material.setSpecularCoefficient(readFloat());
            case JsonV2Format.KEY_TRANSPARENCY -> {
                final var transparency = parser.nextInt();
                if (transparency < 0 || transparency > MAX_COLOR) {
                    throw new GeometryDataException("Invalid transparency " + transparency);
                }
                material.setTransparency((short) transparency);
            }
            case JsonV2Format.KEY_ILLUMINATION ->
                    material.setIllumination(enumValue(Illumination.class, parser.nextString()));
            default -> readPbrMember(name, material);
        }
    }

    /**
     * Reads the value of a PBR member of a material. Other members are left to {@link #readMaterialExtra}.
     *
     * @param name     name of the member, already consumed.
     * @param material material to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private void readPbrMember(final String name, final Material material) throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_BASE_COLOR -> {
                final var color = parser.nextFloats(RGBA);
                material.setBaseColor(color[0], color[1], color[2], color[RGB]);
            }
            case JsonV2Format.KEY_METALLIC -> material.setMetallicFactor(readFloat());
            case JsonV2Format.KEY_ROUGHNESS -> material.setRoughnessFactor(readFloat());
            case JsonV2Format.KEY_EMISSIVE_COLOR -> {
                final var color = parser.nextFloats(RGB);
                material.setEmissiveColor(color[0], color[1], color[2]);
            }
            case JsonV2Format.KEY_ALPHA_MODE ->
                    material.setAlphaMode(enumValue(AlphaMode.class, parser.nextString()));
            case JsonV2Format.KEY_ALPHA_CUTOFF -> material.setAlphaCutoff(readFloat());
            case JsonV2Format.KEY_DOUBLE_SIDED -> material.setDoubleSided(parser.nextBoolean());
            default -> readMaterialExtra(name, material);
        }
    }

    /**
     * Reads the value of a member of a chunk. Unknown members are skipped.
     *
     * @param name  name of the member, already consumed.
     * @param chunk chunk to be updated.
     * @param state scalars of the chunk that are needed to read its arrays.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private void readChunkMember(final String name, final DataChunk chunk, final ChunkState state)
            throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_PRIMITIVE_TYPE ->
                    chunk.setPrimitiveType(enumValue(PrimitiveType.class, parser.nextString()));
            case JsonV2Format.KEY_NAME -> chunk.setName(readName());
            case JsonV2Format.KEY_MATERIAL_INDEX -> chunk.setMaterial(readChunkMaterial());
            case JsonV2Format.KEY_VERTEX_COUNT -> state.vertexCount = readNonNegativeInt(name);
            case JsonV2Format.KEY_INDEX_COUNT -> state.indexCount = readNonNegativeInt(name);
            case JsonV2Format.KEY_MIN_CORNER -> state.minCorner = parser.nextFloats(XYZ);
            case JsonV2Format.KEY_MAX_CORNER -> state.maxCorner = parser.nextFloats(XYZ);
            case JsonV2Format.KEY_TRANSFORM -> chunk.setTransform(readTransform());
            case JsonV2Format.KEY_INDEX_COMPONENT_TYPE -> {
                state.indexComponentType = parser.nextInt();
                if (indexSize(state.indexComponentType) == 0) {
                    throw new GeometryDataException("Invalid index component type " + state.indexComponentType);
                }
            }
            case JsonV2Format.KEY_INDICES -> chunk.setIndicesData(readIndices(state));
            case JsonV2Format.KEY_POSITIONS ->
                    chunk.setVerticesCoordinatesData(readFloats(expected(state.vertexCount, XYZ)));
            case JsonV2Format.KEY_NORMALS -> chunk.setNormalsData(readFloats(expected(state.vertexCount, XYZ)));
            case JsonV2Format.KEY_TEXTURE_COORDS ->
                    chunk.setTextureCoordinatesData(readFloats(expected(state.vertexCount, UV)));
            case JsonV2Format.KEY_COLOR_COMPONENTS -> {
                state.colorComponents = parser.nextInt();
                if (state.colorComponents < DataChunk.MIN_COLOR_COMPONENTS
                        || state.colorComponents > MAX_COLOR_COMPONENTS) {
                    throw new GeometryDataException("Invalid number of colour components " + state.colorComponents);
                }
            }
            case JsonV2Format.KEY_COLORS ->
                    chunk.setColorData(readColors(expected(state.vertexCount, state.colorComponents)));
            case JsonV2Format.KEY_TEXTURE_COORDS_2 ->
                    chunk.setSecondTextureCoordinatesData(readFloats(expected(state.vertexCount, UV)));
            case JsonV2Format.KEY_FLOAT_COLORS ->
                    chunk.setFloatColorData(readFloats(expected(state.vertexCount, state.colorComponents)));
            case JsonV2Format.KEY_ATTRIBUTES -> readAttributes(chunk, state);
            default -> readAnimationMember(name, chunk, state);
        }
    }

    /**
     * Reads the value of a member of the animation data of a chunk, or skips an unknown member.
     *
     * @param name  name of the member, already consumed.
     * @param chunk chunk to be updated.
     * @param state values of the chunk that are not stored in it.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private void readAnimationMember(final String name, final DataChunk chunk, final ChunkState state)
            throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_NODE -> state.node = readNonNegativeInt(name);
            case JsonV2Format.KEY_SKIN -> state.skin = readNonNegativeInt(name);
            case JsonV2Format.KEY_INFLUENCES_PER_VERTEX -> {
                state.influences = parser.nextInt();
                if (state.influences < DataChunk.MIN_INFLUENCES_PER_VERTEX) {
                    throw new GeometryDataException("Invalid number of influences " + state.influences);
                }
            }
            case JsonV2Format.KEY_JOINT_PALETTE -> chunk.setJointPalette(readPalette());
            case JsonV2Format.KEY_JOINT_INDICES ->
                    chunk.setJointIndicesData(readShorts(expected(state.vertexCount, state.influences)));
            case JsonV2Format.KEY_JOINT_WEIGHTS ->
                    chunk.setJointWeightsData(readFloats(expected(state.vertexCount, state.influences)));
            case JsonV2Format.KEY_MORPH_TARGETS -> chunk.setMorphTargets(readMorphTargets(state.vertexCount));
            default -> parser.skipValue();
        }
    }

    /**
     * Reads a joint palette.
     *
     * @return joints of the palette.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the palette is not valid.
     */
    private int[] readPalette() throws IOException, GeometryDataException {
        final var values = readShorts(-1);
        final var result = new int[values.length];
        for (var i = 0; i < values.length; i++) {
            result[i] = Short.toUnsignedInt(values[i]);
        }
        return result;
    }

    /**
     * Reads unsigned shorts, written as numbers or as base64.
     *
     * @param elements expected number of values, or -1.
     * @return the values, whose bits are those of the unsigned shorts.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private short[] readShorts(final long elements) throws IOException, GeometryDataException {
        final var expected = arrayLength(elements);
        if (isBase64Allowed() && parser.peek() == JsonParser.Token.STRING) {
            checkBase64Capacity(expected, SHORT_BYTES);
            final var sink = new ShortSink(expected);
            parser.nextBase64(sink);
            return sink.result();
        }
        final var values = parser.nextInts(expected);
        final var result = new short[values.length];
        for (var i = 0; i < values.length; i++) {
            if (values[i] < 0 || values[i] > SHORT_MASK) {
                throw new GeometryDataException("Joint out of the range 0 to " + SHORT_MASK);
            }
            result[i] = (short) values[i];
        }
        return result;
    }

    /**
     * Reads the morph targets of a chunk held in the heap.
     *
     * @param vertexCount declared number of vertices, or -1.
     * @return the morph targets.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a morph target is not valid.
     */
    private List<MorphTarget> readMorphTargets(final int vertexCount) throws IOException, GeometryDataException {
        final var targets = JsonMorphTarget.parse(parser, () -> readDeltas(vertexCount));
        final var result = new ArrayList<MorphTarget>(targets.size());
        for (final var target : targets) {
            result.add(new MorphTarget(target.name(), target.defaultWeight(), target.positions(),
                    target.normals()));
        }
        return result;
    }

    /**
     * Reads an array of deltas of a morph target.
     *
     * @param vertexCount declared number of vertices, or -1.
     * @return the deltas.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private float[] readDeltas(final int vertexCount) throws IOException, GeometryDataException {
        final var result = readFloats(expected(vertexCount, XYZ));
        if (result.length % XYZ != 0) {
            throw new GeometryDataException("The length of the deltas is not a multiple of 3");
        }
        return result;
    }

    /**
     * Reads the name of a chunk.
     *
     * @return the name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name is too long.
     */
    private String readName() throws IOException, GeometryDataException {
        final var name = parser.nextString();
        if (name.length() > BinaryV3Format.MAX_NAME_LENGTH) {
            throw new GeometryDataException("The name is too long");
        }
        return name;
    }

    /**
     * Reads the transform of a chunk, which is stored column by column.
     *
     * @return the transform.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if there are not 16 numbers.
     */
    private ProjectiveTransformation3D readTransform() throws IOException, GeometryDataException {
        try {
            final var matrix = new Matrix(MATRIX_SIZE, MATRIX_SIZE);
            parser.beginArray();
            for (var i = 0; i < MATRIX_VALUES; i++) {
                if (!parser.hasNext()) {
                    throw new GeometryDataException(WRONG_LENGTH + JsonV2Format.KEY_TRANSFORM);
                }
                matrix.setElementAt(i % MATRIX_SIZE, i / MATRIX_SIZE, parser.nextDouble());
            }
            if (parser.hasNext()) {
                throw new GeometryDataException(WRONG_LENGTH + JsonV2Format.KEY_TRANSFORM);
            }
            parser.endArray();
            return new ProjectiveTransformation3D(matrix);
        } catch (final WrongSizeException e) {
            throw new GeometryDataException(e);
        }
    }

    /**
     * Reads the indices, as numbers or as base64.
     *
     * @param state scalars of the chunk.
     * @return the indices.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the indices are not valid.
     */
    private int[] readIndices(final ChunkState state) throws IOException, GeometryDataException {
        final var expected = arrayLength(state.indexCount);
        if (!isBase64Allowed() || parser.peek() != JsonParser.Token.STRING) {
            return parser.nextInts(expected);
        }
        final var size = indexSize(state.indexComponentType);
        if (size == 0) {
            throw new GeometryDataException("Base64 indices without a valid index component type");
        }
        checkBase64Capacity(expected, size);
        final var sink = new IntSink(size, expected);
        parser.nextBase64(sink);
        return sink.result();
    }

    /**
     * Reads an array of floats, as numbers or as base64.
     *
     * @param elements expected number of values, or -1 if it is not known.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private float[] readFloats(final long elements) throws IOException, GeometryDataException {
        final var expected = arrayLength(elements);
        if (!isBase64Allowed() || parser.peek() != JsonParser.Token.STRING) {
            return parser.nextFloats(expected);
        }
        checkBase64Capacity(expected, Float.BYTES);
        final var sink = new FloatSink(expected);
        parser.nextBase64(sink);
        return sink.result();
    }

    /**
     * Reads the colours as bytes, as numbers or as base64.
     *
     * @param elements expected number of values, or -1 if it is not known.
     * @return the values, between 0 and 255.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the array is not valid.
     */
    private short[] readColors(final long elements) throws IOException, GeometryDataException {
        final var expected = arrayLength(elements);
        if (!isBase64Allowed() || parser.peek() != JsonParser.Token.STRING) {
            return parser.nextUnsignedBytes(expected);
        }
        checkBase64Capacity(expected, 1);
        final var sink = new ByteSink(expected);
        parser.nextBase64(sink);
        return sink.result();
    }

    /**
     * Checks that a base64 string can hold the expected values, before allocating them.
     *
     * @param elements    expected number of values, or -1 if it is not known.
     * @param elementSize size of each value in bytes.
     * @throws GeometryDataException if the string cannot be so long, given the bytes left in the document.
     */
    private void checkBase64Capacity(final int elements, final int elementSize) throws GeometryDataException {
        if (elements < 0) {
            return;
        }
        final var bytes = (long) elements * elementSize;
        final var characters = (bytes + BASE64_GROUP_BYTES - 1) / BASE64_GROUP_BYTES * BASE64_GROUP_CHARS;
        if (characters > end - parser.getPosition()) {
            throw new GeometryDataException("The base64 data is shorter than the expected " + elements
                    + ATTRIBUTE_VALUES);
        }
    }

    /**
     * Reads the extra attributes of a chunk.
     *
     * @param chunk chunk to be updated.
     * @param state scalars of the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an attribute is not valid.
     */
    private void readAttributes(final DataChunk chunk, final ChunkState state)
            throws IOException, GeometryDataException {
        final var names = new HashSet<String>();
        parser.beginArray();
        while (parser.hasNext()) {
            final var attribute = readAttribute(state);
            if (!names.add(attribute.getName())) {
                throw new GeometryDataException("Duplicated attribute name " + attribute.getName());
            }
            chunk.addVertexAttribute(attribute);
        }
        parser.endArray();
    }

    /**
     * Reads an extra attribute.
     *
     * @param state scalars of the chunk.
     * @return the attribute.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the attribute is not valid.
     */
    private VertexAttribute readAttribute(final ChunkState state) throws IOException, GeometryDataException {
        String name = null;
        var components = -1;
        float[] values = null;
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var key = parser.nextName();
            checkRepeated(ATTRIBUTE_KEYS, seen, key);
            switch (key) {
                case JsonV2Format.KEY_NAME -> name = readName();
                case JsonV2Format.KEY_COMPONENT_TYPE -> {
                    final var type = parser.nextInt();
                    if (type != JsonV2Format.COMPONENT_TYPE_FLOAT) {
                        throw new GeometryDataException("Invalid component type " + type + " of an attribute");
                    }
                }
                case JsonV2Format.KEY_COMPONENTS -> {
                    components = parser.nextInt();
                    if (components < 1) {
                        throw new GeometryDataException("Invalid number of components of an attribute");
                    }
                }
                case JsonV2Format.KEY_VALUES -> values = readFloats(expected(state.vertexCount, components));
                default -> parser.skipValue();
            }
        }
        parser.endObject();
        if (name == null || name.isEmpty() || components < 1 || values == null
                || values.length % components != 0) {
            throw new GeometryDataException("Invalid attribute");
        }
        return new VertexAttribute(name, components, values);
    }

    /**
     * Sets what was found in the chunk apart from its arrays, and checks that the chunk is consistent.
     *
     * @param chunk chunk to be completed.
     * @param state scalars of the chunk.
     * @throws GeometryDataException if the counts, lengths, indices or colours are not consistent.
     */
    private void completeChunk(final DataChunk chunk, final ChunkState state) throws GeometryDataException {
        final var coords = chunk.getVerticesCoordinatesData();
        final var vertexCount = ChunkChecks.checkVertexCount(coords);
        if (state.vertexCount >= 0 && state.vertexCount != vertexCount) {
            throw new GeometryDataException(VERTICES_NOT + state.vertexCount);
        }
        final var indices = chunk.getIndicesData();
        if (state.indexCount >= 0 && (indices == null ? 0 : indices.length) != state.indexCount) {
            throw new GeometryDataException(INDICES_NOT + state.indexCount);
        }
        if (state.colorComponents >= 0) {
            chunk.setColorComponents(state.colorComponents);
        }
        if (state.influences >= 0) {
            chunk.setInfluencesPerVertex(state.influences);
        }
        if (!chunk.isPrimitiveTypeAvailable()) {
            chunk.setPrimitiveType(indices != null ? PrimitiveType.TRIANGLES : PrimitiveType.POINTS);
        }
        ChunkChecks.check(chunk);
        if (state.minCorner != null) {
            chunk.setMinX(state.minCorner[0]);
            chunk.setMinY(state.minCorner[1]);
            chunk.setMinZ(state.minCorner[2]);
        }
        if (state.maxCorner != null) {
            chunk.setMaxX(state.maxCorner[0]);
            chunk.setMaxY(state.maxCorner[1]);
            chunk.setMaxZ(state.maxCorner[2]);
        }
        if (vertexCount > 0 && (state.minCorner == null || state.maxCorner == null)) {
            final var corners = computeCorners(coords);
            if (state.minCorner == null) {
                chunk.setMinX(corners[0]);
                chunk.setMinY(corners[1]);
                chunk.setMinZ(corners[2]);
            }
            if (state.maxCorner == null) {
                chunk.setMaxX(corners[XYZ]);
                chunk.setMaxY(corners[XYZ + 1]);
                chunk.setMaxZ(corners[XYZ + 2]);
            }
        }
    }

    /**
     * Description of the reference of a material to a texture, with its sampling.
     */
    static final class TextureReference {

        /**
         * Id of the texture.
         */
        private int id;

        /**
         * Indicates that the id has been set.
         */
        private boolean hasId;

        /**
         * Width of the texture, or -1.
         */
        private int width = -1;

        /**
         * Height of the texture, or -1.
         */
        private int height = -1;

        /**
         * Scale along U and V, or null for the default.
         */
        private float[] scale;

        /**
         * Offset along U and V, or null for the default.
         */
        private float[] offset;

        /**
         * Wrap modes along U and V, or null for the default.
         */
        private TextureWrapMode[] wrap;

        /**
         * Set of texture coordinates.
         */
        private int set;

        /**
         * Sets the id of the texture.
         *
         * @param id id of the texture.
         */
        void setId(final int id) {
            this.id = id;
            hasId = true;
        }

        /**
         * Indicates whether the id has been set.
         *
         * @return true if the id has been set.
         */
        boolean hasId() {
            return hasId;
        }

        /**
         * Gets the id of the texture.
         *
         * @return id of the texture.
         */
        int getId() {
            return id;
        }

        /**
         * Sets the size of the texture, when it is not known by the reference.
         *
         * @param newWidth  width of the texture.
         * @param newHeight height of the texture.
         */
        void setSize(final int newWidth, final int newHeight) {
            width = newWidth;
            height = newHeight;
        }

        /**
         * Creates the texture described by this reference.
         *
         * @return the texture.
         */
        Texture toTexture() {
            final var texture = new Texture(id);
            texture.setWidth(width);
            texture.setHeight(height);
            if (scale != null) {
                texture.setScaleU(scale[0]);
                texture.setScaleV(scale[1]);
            }
            if (offset != null) {
                texture.setOffsetU(offset[0]);
                texture.setOffsetV(offset[1]);
            }
            if (wrap != null) {
                texture.setWrapModeU(wrap[0]);
                texture.setWrapModeV(wrap[1]);
            }
            texture.setTextureCoordinatesSet(set);
            return texture;
        }
    }

    /**
     * Scalars of a chunk that are needed to read its arrays and to check them.
     */
    private static final class ChunkState {

        /**
         * Declared number of vertices, or -1.
         */
        private int vertexCount = -1;

        /**
         * Declared number of indices, or -1.
         */
        private int indexCount = -1;

        /**
         * Declared number of colour components, or -1.
         */
        private int colorComponents = -1;

        /**
         * Declared component type of the base64 indices, or -1.
         */
        private int indexComponentType = -1;

        /**
         * Declared minimum corner, or null.
         */
        private float[] minCorner;

        /**
         * Declared maximum corner, or null.
         */
        private float[] maxCorner;

        /**
         * Indicates that the chunk has some member of animation data.
         */
        private boolean animated;

        /**
         * Index of the node, or -1.
         */
        private int node = -1;

        /**
         * Index of the skin, or -1.
         */
        private int skin = -1;

        /**
         * Declared number of influences of each vertex, or -1.
         */
        private int influences = -1;

        /**
         * Gets the animation data of a chunk held in the heap.
         *
         * @return node and skin of the chunk, or null if the chunk does not have animation data.
         */
        private StoredAnimation animation() {
            return animated ? new StoredAnimation(node, skin, null, null, null, List.of()) : null;
        }
    }

    /**
     * Receives the blocks of a base64 string as the elements of an array.
     */
    private abstract static class ArraySink implements Base64Sink {

        /**
         * Size of each element in bytes.
         */
        private final int elementSize;

        /**
         * Expected number of elements, or -1.
         */
        private final int expected;

        /**
         * Number of elements received.
         */
        private int count;

        /**
         * Constructor.
         *
         * @param elementSize size of each element in bytes.
         * @param expected    expected number of elements, or -1 if it is not known.
         */
        ArraySink(final int elementSize, final int expected) {
            this.elementSize = elementSize;
            this.expected = expected;
        }

        @Override
        public void accept(final byte[] block, final int length) throws GeometryDataException {
            if (length % elementSize != 0) {
                throw new GeometryDataException("The base64 data is not a multiple of " + elementSize + " bytes");
            }
            final var elements = length / elementSize;
            final var required = (long) count + elements;
            if (expected >= 0 && required > expected) {
                throw new GeometryDataException("The base64 data has more than the expected " + expected
                        + ATTRIBUTE_VALUES);
            }
            if (required > capacity()) {
                allocate(expected >= 0 ? expected
                        : ChunkArrays.grow(Math.max(capacity(), INITIAL_CAPACITY), required,
                        ChunkArrays.MAX_ARRAY_LENGTH));
            }
            copy(block, length, count);
            count += elements;
        }

        /**
         * Checks that the expected number of elements was received.
         *
         * @return number of elements received.
         * @throws GeometryDataException if the number of elements is not the expected one.
         */
        final int finish() throws GeometryDataException {
            if (expected >= 0 && count != expected) {
                throw new GeometryDataException("The base64 data has less than the expected " + expected
                        + ATTRIBUTE_VALUES);
            }
            return count;
        }

        /**
         * Allocates the array with a capacity, keeping its content. It is called when the first block arrives.
         *
         * @param capacity number of elements.
         */
        abstract void allocate(int capacity);

        /**
         * Gets the capacity of the array.
         *
         * @return number of elements.
         */
        abstract int capacity();

        /**
         * Copies the elements of a block.
         *
         * @param block  block of little-endian bytes.
         * @param length number of valid bytes of the block.
         * @param offset position of the array where the first element is stored.
         */
        abstract void copy(byte[] block, int length, int offset);
    }

    /**
     * Sink of floats.
     */
    private static final class FloatSink extends ArraySink {

        /**
         * Values received.
         */
        private float[] values;

        /**
         * Constructor.
         *
         * @param expected expected number of elements, or -1 if it is not known.
         */
        FloatSink(final int expected) {
            super(Float.BYTES, expected);
        }

        /**
         * Gets the values.
         *
         * @return array with exactly the values received.
         * @throws GeometryDataException if the number of values is not the expected one.
         */
        float[] result() throws GeometryDataException {
            final var count = finish();
            if (values == null) {
                return new float[0];
            }
            return count == values.length ? values : Arrays.copyOf(values, count);
        }

        @Override
        void allocate(final int capacity) {
            values = values == null ? new float[capacity] : Arrays.copyOf(values, capacity);
        }

        @Override
        int capacity() {
            return values == null ? 0 : values.length;
        }

        @Override
        void copy(final byte[] block, final int length, final int offset) {
            ByteBuffer.wrap(block, 0, length).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
                    .get(values, offset, length / Float.BYTES);
        }
    }

    /**
     * Sink whose values are kept in an array of shorts.
     */
    private abstract static class ShortArraySink extends ArraySink {

        /**
         * Values decoded so far.
         */
        private short[] values;

        /**
         * Constructor.
         *
         * @param elementSize size of each value in bytes.
         * @param expected    expected number of values, or -1.
         */
        ShortArraySink(final int elementSize, final int expected) {
            super(elementSize, expected);
        }

        /**
         * Gets the decoded values.
         *
         * @return the values.
         * @throws GeometryDataException if there are less values than expected.
         */
        final short[] result() throws GeometryDataException {
            final var count = finish();
            if (values == null) {
                return new short[0];
            }
            return count == values.length ? values : Arrays.copyOf(values, count);
        }

        /**
         * Gets the array where values are decoded.
         *
         * @return the array, which is null until the first block is accepted.
         */
        final short[] target() {
            return values;
        }

        @Override
        final void allocate(final int capacity) {
            values = values == null ? new short[capacity] : Arrays.copyOf(values, capacity);
        }

        @Override
        final int capacity() {
            return values == null ? 0 : values.length;
        }
    }

    /**
     * Sink of unsigned shorts in little-endian.
     */
    private static final class ShortSink extends ShortArraySink {

        /**
         * Constructor.
         *
         * @param expected expected number of values, or -1.
         */
        ShortSink(final int expected) {
            super(Short.BYTES, expected);
        }

        @Override
        void copy(final byte[] block, final int length, final int offset) {
            ByteBuffer.wrap(block, 0, length).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                    .get(target(), offset, length / Short.BYTES);
        }
    }

    /**
     * Sink of unsigned bytes.
     */
    private static final class ByteSink extends ShortArraySink {

        /**
         * Constructor.
         *
         * @param expected expected number of values, or -1.
         */
        ByteSink(final int expected) {
            super(1, expected);
        }

        @Override
        void copy(final byte[] block, final int length, final int offset) {
            for (var i = 0; i < length; i++) {
                target()[offset + i] = (short) (block[i] & BYTE_MASK);
            }
        }
    }

    /**
     * Sink of unsigned integers of 1, 2 or 4 bytes.
     */
    private static final class IntSink extends ArraySink {

        /**
         * Size of each value in bytes.
         */
        private final int size;

        /**
         * Values received.
         */
        private int[] values;

        /**
         * Constructor.
         *
         * @param size     size of each value in bytes.
         * @param expected expected number of elements, or -1 if it is not known.
         */
        IntSink(final int size, final int expected) {
            super(size, expected);
            this.size = size;
        }

        /**
         * Gets the values.
         *
         * @return array with exactly the values received.
         * @throws GeometryDataException if the number of values is not the expected one.
         */
        int[] result() throws GeometryDataException {
            final var count = finish();
            if (values == null) {
                return new int[0];
            }
            return count == values.length ? values : Arrays.copyOf(values, count);
        }

        @Override
        void allocate(final int capacity) {
            values = values == null ? new int[capacity] : Arrays.copyOf(values, capacity);
        }

        @Override
        int capacity() {
            return values == null ? 0 : values.length;
        }

        @Override
        void copy(final byte[] block, final int length, final int offset) {
            final var buffer = ByteBuffer.wrap(block, 0, length).order(ByteOrder.LITTLE_ENDIAN);
            final var elements = length / size;
            for (var i = 0; i < elements; i++) {
                values[offset + i] = switch (size) {
                    case 1 -> buffer.get() & BYTE_MASK;
                    case SHORT_BYTES -> buffer.getShort() & SHORT_MASK;
                    default -> buffer.getInt();
                };
            }
        }
    }
}
