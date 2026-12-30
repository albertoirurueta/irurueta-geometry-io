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
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.BoundingBox;
import com.irurueta.geometry.io.internal.core.ChunkChecks;
import com.irurueta.geometry.io.internal.core.MaterialColors;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntUnaryOperator;

/**
 * Writes a JSON v2 document to a stream, in the order of the specification: format and version, textures, chunks,
 * and then the materials, the counts, the global bounding box and the position of the materials, which are only known
 * after the last chunk. Nothing is kept in memory in proportion to the size of the mesh: bytes go through one buffer
 * and each array and image is encoded by blocks, so no temporary file is needed.
 * The document is always UTF-8. The stream is flushed but never closed.
 */
public final class JsonV2Writer {

    /**
     * Size of the output buffer in bytes.
     */
    private static final int BUFFER_SIZE = 64 * 1024;

    /**
     * Number of source bytes encoded as base64 each time. It is a multiple of 3, so that only the last block has
     * padding, and of 4 and 2, so that no value is split.
     */
    private static final int BASE64_BLOCK = 3 * 4096;

    /**
     * First character that is not ASCII.
     */
    private static final char ASCII_LIMIT = 0x80;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Maximum value of a joint of a palette.
     */
    private static final int MAX_JOINT = 0xFFFF;

    /**
     * Size of the side of a transform matrix.
     */
    private static final int MATRIX_SIZE = 4;

    /**
     * Initial state: nothing has been written.
     */
    private static final int STATE_NEW = 0;

    /**
     * State in which textures can be written.
     */
    private static final int STATE_TEXTURES = 1;

    /**
     * State in which chunks can be written.
     */
    private static final int STATE_CHUNKS = 2;

    /**
     * State after {@link #finish()}.
     */
    private static final int STATE_FINISHED = 3;

    /**
     * Comma separator.
     */
    private static final char COMMA = ',';

    /**
     * Stream where bytes are written.
     */
    private final OutputStream stream;

    /**
     * Indicates if numeric arrays are written as base64 text.
     */
    private final boolean base64Arrays;

    /**
     * Output buffer.
     */
    private final byte[] buffer = new byte[BUFFER_SIZE];

    /**
     * Reusable block of bytes to encode.
     */
    private final byte[] block = new byte[BASE64_BLOCK];

    /**
     * Encoded text of the materials found so far, in order.
     */
    private final List<String> materials = new ArrayList<>();

    /**
     * Position of each encoded material in {@link #materials}.
     */
    private final HashMap<String, Integer> materialIndices = new HashMap<>();

    /**
     * Index of each material of the scene, by instance. They are not merged by content.
     */
    private final Map<Material, Integer> sceneMaterialIndices = new IdentityHashMap<>();

    /**
     * Bounding box of all chunks.
     */
    private final BoundingBox boundingBox = new BoundingBox();

    /**
     * Number of valid bytes in the buffer.
     */
    private int bufferLength;

    /**
     * Number of bytes written to the document so far, buffered or not.
     */
    private long position;

    /**
     * Current state.
     */
    private int state = STATE_NEW;

    /**
     * Number of textures written.
     */
    private int textureCount;

    /**
     * Number of chunks written.
     */
    private int chunkCount;

    /**
     * Indicates that some chunk had vertices.
     */
    private boolean hasVertices;

    /**
     * Scene that is written, or null.
     */
    private Scene scene;

    /**
     * Resolves the references of chunks to the scene, or null if there is no scene.
     */
    private SceneReferences sceneReferences;

    /**
     * Number of materials of the scene, which are the first ones of the document.
     */
    private int sceneMaterialCount;

    /**
     * Constructor.
     *
     * @param stream       stream where the document is written. It is not closed.
     * @param base64Arrays true to write numeric arrays as base64 of little-endian values, false to write them as JSON
     *                     numbers.
     */
    public JsonV2Writer(final OutputStream stream, final boolean base64Arrays) {
        this.stream = stream;
        this.base64Arrays = base64Arrays;
    }

    /**
     * Sets the scene to be written by {@link #finish()}. Its materials are registered first, in the order of the scene
     * and without merging those that are equal, so the index of a material in the document is its index in the scene.
     * Only the texture maps that the material shared with the chunks also has are written.
     * It must be called once, before {@link #beginChunks()}.
     *
     * @param newScene   scene to be written.
     * @param references resolves the references of chunks to the scene, and gives its materials.
     * @throws GeometryDataException if a name of the scene is too long or a transform has a value that is not finite.
     * @throws IllegalStateException if a scene has been set already, or chunks have been started or written.
     */
    public void setScene(final Scene newScene, final SceneReferences references) throws GeometryDataException {
        if (state > STATE_TEXTURES || scene != null) {
            throw new IllegalStateException("The scene must be set once and before the chunks");
        }
        JsonV2SceneWriter.check(newScene);
        final var sceneMaterials = references.materials();
        for (var i = 0; i < sceneMaterials.size(); i++) {
            // chunks refer to the materials that the reader shares with them
            final var shared = references.sharedMaterial(i);
            materials.add(encodeMaterial(sceneMaterials.get(i), shared));
            sceneMaterialIndices.put(shared, i);
        }
        // chunks can also refer to the materials of the scene that was set
        for (var i = 0; i < sceneMaterials.size(); i++) {
            sceneMaterialIndices.putIfAbsent(sceneMaterials.get(i), i);
        }
        sceneMaterialCount = sceneMaterials.size();
        scene = newScene;
        sceneReferences = references;
    }

    /**
     * Writes the format, the version and opens the array of textures.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws IllegalStateException if anything was already written.
     */
    public void beginTextures() throws IOException {
        requireState(STATE_NEW);
        writeText('{' + firstKey(JsonV2Format.KEY_FORMAT) + JsonText.quote(JsonV2Format.FORMAT_NAME)
                + nextKey(JsonV2Format.KEY_VERSION) + JsonV2Format.VERSION
                + nextKey(JsonV2Format.KEY_TEXTURES) + '[');
        state = STATE_TEXTURES;
    }

    /**
     * Writes a texture.
     *
     * @param texture   texture to write.
     * @param remoteUrl remote URL of the texture, or null.
     * @param remoteId  remote id of the texture, or null.
     * @param image     file with the image to embed as base64, or null if it is not embedded.
     * @throws IOException           if an I/O error occurs, or the image does not have the length of its file.
     * @throws IllegalStateException if textures cannot be written now.
     */
    public void writeTexture(final Texture texture, final String remoteUrl, final String remoteId, final File image)
            throws IOException {
        requireState(STATE_TEXTURES);
        if (textureCount > 0) {
            writeByte(COMMA);
        }
        writeText('{' + firstKey(JsonV2Format.KEY_ID) + texture.getId() + size(texture));
        if (remoteUrl != null) {
            writeText(nextKey(JsonV2Format.KEY_REMOTE_URL) + JsonText.quote(remoteUrl));
        }
        if (remoteId != null) {
            writeText(nextKey(JsonV2Format.KEY_REMOTE_ID) + JsonText.quote(remoteId));
        }
        if (image != null) {
            writeText(nextKey(JsonV2Format.KEY_DATA) + '"');
            writeImage(image);
            writeByte('"');
        }
        writeByte('}');
        textureCount++;
    }

    /**
     * Closes the array of textures and opens the array of chunks.
     *
     * @throws IOException if an I/O error occurs.
     */
    public void beginChunks() throws IOException {
        if (state == STATE_NEW) {
            beginTextures();
        }
        requireState(STATE_TEXTURES);
        writeText(']' + nextKey(JsonV2Format.KEY_CHUNKS) + '[');
        state = STATE_CHUNKS;
    }

    /**
     * Writes a chunk. Nothing is written when the chunk is not consistent.
     *
     * @param chunk chunk to write.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not consistent, has colours out of 0 to 255, a name that is too
     *                               long or a transform with non-finite values, or, with a scene, a reference that
     *                               cannot be resolved or a joint of the palette over 65535.
     * @throws IllegalStateException if chunks cannot be written now.
     */
    public void writeChunk(final DataChunk chunk) throws IOException, GeometryDataException {
        requireState(STATE_CHUNKS);
        final var vertexCount = ChunkChecks.check(chunk);
        final var colors = chunk.getColorData();
        checkColors(colors);
        checkNames(chunk);
        final var matrix = chunk.isTransformAvailable() ? chunk.getTransform().asMatrix() : null;
        if (matrix != null) {
            checkTransform(matrix);
        }
        final var indices = chunk.getIndicesData();
        final var primitiveType = chunk.isPrimitiveTypeAvailable() ? chunk.getPrimitiveType()
                : indices != null ? PrimitiveType.TRIANGLES : PrimitiveType.POINTS;
        var nodeIndex = -1;
        var skinIndex = -1;
        if (scene != null) {
            nodeIndex = sceneReferences.nodeOf(chunk);
            skinIndex = sceneReferences.skinOf(chunk);
            checkAnimation(chunk);
        }
        final var material = chunk.getMaterial();
        final var materialIndex = material != null ? registerMaterial(material) : -1;

        if (chunkCount > 0) {
            writeByte(COMMA);
        }
        writeText('{' + firstKey(JsonV2Format.KEY_PRIMITIVE_TYPE) + '"' + primitiveType.name() + '"');
        if (chunk.isNameAvailable()) {
            writeText(nextKey(JsonV2Format.KEY_NAME) + JsonText.quote(chunk.getName()));
        }
        if (materialIndex >= 0) {
            writeText(nextKey(JsonV2Format.KEY_MATERIAL_INDEX) + materialIndex);
        }
        writeText(nextKey(JsonV2Format.KEY_VERTEX_COUNT) + vertexCount);
        if (indices != null) {
            writeText(nextKey(JsonV2Format.KEY_INDEX_COUNT) + indices.length);
        }
        final var coords = chunk.getVerticesCoordinatesData();
        if (vertexCount > 0) {
            writeText(nextKey(JsonV2Format.KEY_MIN_CORNER) + '['
                    + formatFloats(chunk.getMinX(), chunk.getMinY(), chunk.getMinZ()) + ']'
                    + nextKey(JsonV2Format.KEY_MAX_CORNER) + '['
                    + formatFloats(chunk.getMaxX(), chunk.getMaxY(), chunk.getMaxZ()) + ']');
            boundingBox.add(chunk);
            hasVertices = true;
        }
        if (matrix != null) {
            writeTransform(matrix);
        }
        if (indices != null) {
            writeIndices(indices, vertexCount);
        }
        writeFloatArray(JsonV2Format.KEY_POSITIONS, coords);
        writeFloatArray(JsonV2Format.KEY_NORMALS, chunk.getNormalsData());
        writeFloatArray(JsonV2Format.KEY_TEXTURE_COORDS, chunk.getTextureCoordinatesData());
        final var floatColors = chunk.getFloatColorData();
        if (colors != null || floatColors != null) {
            writeText(nextKey(JsonV2Format.KEY_COLOR_COMPONENTS) + chunk.getColorComponents());
        }
        if (colors != null) {
            writeColors(colors);
        }
        writeFloatArray(JsonV2Format.KEY_TEXTURE_COORDS_2, chunk.getSecondTextureCoordinatesData());
        writeFloatArray(JsonV2Format.KEY_FLOAT_COLORS, floatColors);
        if (chunk.areVertexAttributesAvailable()) {
            writeAttributes(chunk.getVertexAttributes());
        }
        if (scene != null) {
            writeAnimation(chunk, nodeIndex, skinIndex);
        }
        writeByte('}');
        chunkCount++;
    }

    /**
     * Closes the array of chunks and writes the materials, the scene if there is one, the counts, the global bounding box and the position of
     * the materials. The stream is flushed but not closed.
     *
     * @throws IOException if an I/O error occurs.
     */
    public void finish() throws IOException {
        if (state == STATE_NEW) {
            beginTextures();
        }
        if (state == STATE_TEXTURES) {
            beginChunks();
        }
        requireState(STATE_CHUNKS);
        writeText("],");
        final var footerOffset = position;
        writeText(firstKey(JsonV2Format.KEY_MATERIALS) + '[');
        for (var i = 0; i < materials.size(); i++) {
            if (i > 0) {
                writeByte(COMMA);
            }
            writeText(materials.get(i));
        }
        writeByte(']');
        if (scene != null) {
            writeText(nextKey(JsonV2Format.KEY_SCENE));
            new JsonV2SceneWriter(this::writeText).write(scene, sceneMaterialCount);
        }
        writeText(nextKey(JsonV2Format.KEY_CHUNK_COUNT) + chunkCount
                + nextKey(JsonV2Format.KEY_MATERIAL_COUNT) + materials.size()
                + nextKey(JsonV2Format.KEY_TEXTURE_COUNT) + textureCount);
        if (hasVertices) {
            writeText(nextKey(JsonV2Format.KEY_MIN_CORNER) + '['
                    + formatFloats(boundingBox.getMinX(), boundingBox.getMinY(), boundingBox.getMinZ()) + ']'
                    + nextKey(JsonV2Format.KEY_MAX_CORNER) + '['
                    + formatFloats(boundingBox.getMaxX(), boundingBox.getMaxY(), boundingBox.getMaxZ()) + ']');
        }
        writeText(nextKey(JsonV2Format.KEY_FOOTER_OFFSET) + footerOffset + '}');
        flushBuffer();
        stream.flush();
        state = STATE_FINISHED;
    }

    /**
     * Returns the start of a key that follows another member.
     *
     * @param key name of the key.
     * @return comma, quoted key and colon.
     */
    static String nextKey(final String key) {
        return COMMA + firstKey(key);
    }

    /**
     * Returns a key with its colon.
     *
     * @param key name of the key.
     * @return quoted key and colon.
     */
    static String firstKey(final String key) {
        return '"' + key + "\":";
    }

    /**
     * Checks that the writer is in the expected state.
     *
     * @param expected expected state.
     * @throws IllegalStateException if the state is another one.
     */
    private void requireState(final int expected) {
        if (state != expected) {
            throw new IllegalStateException("The document is not in the state needed to write this part");
        }
    }

    /**
     * Checks that colours are between 0 and 255.
     *
     * @param colors colours to check, or null.
     * @throws GeometryDataException if a colour is out of range.
     */
    private static void checkColors(final short[] colors) throws GeometryDataException {
        if (colors == null) {
            return;
        }
        for (final var color : colors) {
            if (color < 0 || color > MAX_COLOR) {
                throw new GeometryDataException("Colour " + color + " is not between 0 and " + MAX_COLOR);
            }
        }
    }

    /**
     * Checks that the names of a chunk and of its extra attributes are not longer than what the reader accepts.
     *
     * @param chunk chunk to check.
     * @throws GeometryDataException if a name is too long.
     */
    private static void checkNames(final DataChunk chunk) throws GeometryDataException {
        if (chunk.isNameAvailable()) {
            checkNameLength(chunk.getName(), "name of the chunk");
        }
        if (chunk.areVertexAttributesAvailable()) {
            for (final var attribute : chunk.getVertexAttributes()) {
                checkNameLength(attribute.getName(), "name of an attribute");
            }
        }
    }

    /**
     * Checks that a name is not longer than what the reader accepts.
     *
     * @param name name to check.
     * @param what description of the name, used in the message.
     * @throws GeometryDataException if the name is too long.
     */
    private static void checkNameLength(final String name, final String what) throws GeometryDataException {
        if (name.length() > BinaryV3Format.MAX_NAME_LENGTH) {
            throw new GeometryDataException("The " + what + " has " + name.length() + " characters, more than "
                    + BinaryV3Format.MAX_NAME_LENGTH);
        }
    }

    /**
     * Checks what the animation data of a chunk can have that the reader does not accept.
     *
     * @param chunk chunk to check.
     * @throws GeometryDataException if a name of a morph target is too long or a joint of the palette is over 65535.
     */
    private static void checkAnimation(final DataChunk chunk) throws GeometryDataException {
        for (final var target : chunk.getMorphTargets()) {
            if (target.getName() != null) {
                checkNameLength(target.getName(), "name of a morph target");
            }
        }
        final var palette = chunk.getJointPalette();
        if (palette != null) {
            for (final var joint : palette) {
                if (joint < 0 || joint > MAX_JOINT) {
                    throw new GeometryDataException("The joint " + joint + " of a palette is over " + MAX_JOINT);
                }
            }
        }
    }

    /**
     * Checks that all values of a transform are finite.
     *
     * @param matrix matrix of the transform.
     * @throws GeometryDataException if a value is NaN or infinite.
     */
    private static void checkTransform(final Matrix matrix) throws GeometryDataException {
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                if (!Double.isFinite(matrix.getElementAt(row, column))) {
                    throw new GeometryDataException("The transform has a value that is not finite");
                }
            }
        }
    }

    /**
     * Registers a material, which is stored once by content (its encoded text). Materials of the scene keep their
     * own position.
     *
     * @param material material to register.
     * @return position of the material among the materials of the document.
     */
    private int registerMaterial(final Material material) {
        final var sceneIndex = sceneMaterialIndices.get(material);
        if (sceneIndex != null) {
            return sceneIndex;
        }
        final var text = encodeMaterial(material, material);
        final var existing = materialIndices.get(text);
        if (existing != null) {
            return existing;
        }
        final var index = materials.size();
        materials.add(text);
        materialIndices.put(text, index);
        return index;
    }

    /**
     * Encodes a material.
     *
     * @param material material to encode.
     * @param shared   material whose texture maps decide which ones are written, which is the same material unless
     *                 it is a material of the scene.
     * @return JSON object of the material.
     */
    private static String encodeMaterial(final Material material, final Material shared) {
        final var builder = new StringBuilder();
        builder.append('{').append(firstKey(JsonV2Format.KEY_ID)).append(material.getId());
        if (material.isAmbientColorAvailable()) {
            appendColor(builder, JsonV2Format.KEY_AMBIENT_COLOR, material.getAmbientRedColor(),
                    material.getAmbientGreenColor(), material.getAmbientBlueColor());
        }
        if (material.isDiffuseColorAvailable()) {
            appendColor(builder, JsonV2Format.KEY_DIFFUSE_COLOR, material.getDiffuseRedColor(),
                    material.getDiffuseGreenColor(), material.getDiffuseBlueColor());
        }
        if (material.isSpecularColorAvailable()) {
            appendColor(builder, JsonV2Format.KEY_SPECULAR_COLOR, material.getSpecularRedColor(),
                    material.getSpecularGreenColor(), material.getSpecularBlueColor());
        }
        if (material.isSpecularCoefficientAvailable()) {
            appendFloat(builder, JsonV2Format.KEY_SPECULAR_COEFFICIENT, material.getSpecularCoefficient());
        }
        if (material.isTransparencyAvailable()) {
            builder.append(nextKey(JsonV2Format.KEY_TRANSPARENCY))
                    .append(JsonText.unsignedByte(material.getTransparency()));
        }
        if (material.isIlluminationAvailable()) {
            builder.append(nextKey(JsonV2Format.KEY_ILLUMINATION))
                    .append(JsonText.quote(material.getIllumination().name()));
        }
        appendPbr(builder, material);
        appendTextures(builder, material, shared);
        return builder.append('}').toString();
    }

    /**
     * Appends the PBR properties of a material that are available.
     *
     * @param builder  destination.
     * @param material material to encode.
     */
    private static void appendPbr(final StringBuilder builder, final Material material) {
        final var baseColor = MaterialColors.baseColorToWrite(material);
        if (baseColor != null) {
            builder.append(nextKey(JsonV2Format.KEY_BASE_COLOR)).append('[')
                    .append(formatFloats(baseColor)).append(']');
        }
        if (material.isMetallicFactorAvailable()) {
            appendFloat(builder, JsonV2Format.KEY_METALLIC, material.getMetallicFactor());
        }
        if (material.isRoughnessFactorAvailable()) {
            appendFloat(builder, JsonV2Format.KEY_ROUGHNESS, material.getRoughnessFactor());
        }
        final var emissiveColor = MaterialColors.emissiveColorToWrite(material);
        if (emissiveColor != null) {
            builder.append(nextKey(JsonV2Format.KEY_EMISSIVE_COLOR)).append('[')
                    .append(formatFloats(emissiveColor)).append(']');
        }
        if (material.isAlphaModeAvailable()) {
            builder.append(nextKey(JsonV2Format.KEY_ALPHA_MODE))
                    .append(JsonText.quote(material.getAlphaMode().name()));
        }
        if (material.isAlphaCutoffAvailable()) {
            appendFloat(builder, JsonV2Format.KEY_ALPHA_CUTOFF, material.getAlphaCutoff());
        }
        if (material.isDoubleSided()) {
            builder.append(nextKey(JsonV2Format.KEY_DOUBLE_SIDED)).append("true");
        }
    }

    /**
     * Appends the references to the textures that are available in both materials.
     *
     * @param builder  destination.
     * @param material material to encode.
     * @param shared   material that must also have a texture map for it to be written.
     */
    private static void appendTextures(final StringBuilder builder, final Material material,
                                       final Material shared) {
        final var start = builder.length();
        builder.append(nextKey(JsonV2Format.KEY_MATERIAL_TEXTURES)).append('{');
        final var first = builder.length();
        appendTexture(builder, first, JsonV2Format.MAP_AMBIENT,
                kept(material.getAmbientTextureMap(), shared.getAmbientTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_DIFFUSE,
                kept(material.getDiffuseTextureMap(), shared.getDiffuseTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_SPECULAR,
                kept(material.getSpecularTextureMap(), shared.getSpecularTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_ALPHA,
                kept(material.getAlphaTextureMap(), shared.getAlphaTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_BUMP,
                kept(material.getBumpTextureMap(), shared.getBumpTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_BASE_COLOR,
                kept(material.getBaseColorTextureMap(), shared.getBaseColorTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_METALLIC,
                kept(material.getMetallicTextureMap(), shared.getMetallicTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_ROUGHNESS,
                kept(material.getRoughnessTextureMap(), shared.getRoughnessTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_EMISSIVE,
                kept(material.getEmissiveTextureMap(), shared.getEmissiveTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_NORMAL,
                kept(material.getNormalTextureMap(), shared.getNormalTextureMap()));
        appendTexture(builder, first, JsonV2Format.MAP_OCCLUSION,
                kept(material.getOcclusionTextureMap(), shared.getOcclusionTextureMap()));
        if (builder.length() == first) {
            builder.setLength(start);
        } else {
            builder.append('}');
        }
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
     * Gets the members with the size of a texture. The size is omitted when it is not known (it is negative),
     * because the reader only accepts sizes that are not negative.
     *
     * @param texture texture.
     * @return text with the members of the width and the height, each one preceded by a comma.
     */
    private static String size(final Texture texture) {
        final var result = new StringBuilder();
        if (texture.getWidth() >= 0) {
            result.append(nextKey(JsonV2Format.KEY_WIDTH)).append(texture.getWidth());
        }
        if (texture.getHeight() >= 0) {
            result.append(nextKey(JsonV2Format.KEY_HEIGHT)).append(texture.getHeight());
        }
        return result.toString();
    }

    /**
     * Appends the reference to a texture of a material. Sampling keys are written only when they are not the
     * default: scale and offset together, and wrap modes and coordinates set together.
     *
     * @param builder destination.
     * @param first   length of the builder when no texture reference had been appended.
     * @param map     key of the texture map.
     * @param texture texture, or null.
     */
    private static void appendTexture(final StringBuilder builder, final int first, final String map,
                                      final Texture texture) {
        if (texture == null) {
            return;
        }
        if (builder.length() > first) {
            builder.append(COMMA);
        }
        builder.append(firstKey(map)).append('{').append(firstKey(JsonV2Format.KEY_ID))
                .append(texture.getId()).append(size(texture));
        if (texture.getScaleU() != 1.0f || texture.getScaleV() != 1.0f || texture.getOffsetU() != 0.0f
                || texture.getOffsetV() != 0.0f) {
            builder.append(nextKey(JsonV2Format.KEY_SCALE)).append('[')
                    .append(formatFloats(texture.getScaleU(), texture.getScaleV())).append(']')
                    .append(nextKey(JsonV2Format.KEY_OFFSET)).append('[')
                    .append(formatFloats(texture.getOffsetU(), texture.getOffsetV())).append(']');
        }
        if (texture.getWrapModeU() != TextureWrapMode.REPEAT || texture.getWrapModeV() != TextureWrapMode.REPEAT
                || texture.getTextureCoordinatesSet() != 0) {
            builder.append(nextKey(JsonV2Format.KEY_WRAP)).append('[')
                    .append(JsonText.quote(texture.getWrapModeU().name())).append(COMMA)
                    .append(JsonText.quote(texture.getWrapModeV().name())).append(']')
                    .append(nextKey(JsonV2Format.KEY_TEXTURE_COORDINATES_SET))
                    .append(texture.getTextureCoordinatesSet());
        }
        builder.append('}');
    }

    /**
     * Appends a colour, limited to 0 to 255.
     *
     * @param builder destination.
     * @param key     key of the colour.
     * @param red     red component.
     * @param green   green component.
     * @param blue    blue component.
     */
    private static void appendColor(final StringBuilder builder, final String key, final short red,
                                    final short green, final short blue) {
        builder.append(nextKey(key)).append('[').append(JsonText.unsignedByte(red)).append(COMMA)
                .append(JsonText.unsignedByte(green)).append(COMMA).append(JsonText.unsignedByte(blue)).append(']');
    }

    /**
     * Appends a float property.
     *
     * @param builder destination.
     * @param key     key of the property.
     * @param value   value, written as null when it is not finite.
     */
    private static void appendFloat(final StringBuilder builder, final String key, final float value) {
        builder.append(nextKey(key)).append(formatFloat(value));
    }

    /**
     * Formats a float as a JSON value.
     *
     * @param value value to format.
     * @return text of the value, or null literal when it is not finite.
     */
    private static String formatFloat(final float value) {
        return Float.isFinite(value) ? Float.toString(value) : "null";
    }

    /**
     * Formats floats separated by commas.
     *
     * @param values values to format.
     * @return formatted text.
     */
    private static String formatFloats(final float... values) {
        final var builder = new StringBuilder();
        for (var i = 0; i < values.length; i++) {
            if (i > 0) {
                builder.append(COMMA);
            }
            builder.append(formatFloat(values[i]));
        }
        return builder.toString();
    }

    /**
     * Writes the transform, column-major.
     *
     * @param matrix matrix of the transform.
     * @throws IOException if an I/O error occurs.
     */
    private void writeTransform(final Matrix matrix) throws IOException {
        writeText(nextKey(JsonV2Format.KEY_TRANSFORM) + '[');
        for (var column = 0; column < MATRIX_SIZE; column++) {
            for (var row = 0; row < MATRIX_SIZE; row++) {
                if (column > 0 || row > 0) {
                    writeByte(COMMA);
                }
                writeText(Double.toString(matrix.getElementAt(row, column)));
            }
        }
        writeByte(']');
    }

    /**
     * Writes the indices.
     *
     * @param indices     indices to write.
     * @param vertexCount number of vertices of the chunk.
     * @throws IOException if an I/O error occurs.
     */
    private void writeIndices(final int[] indices, final int vertexCount) throws IOException {
        if (base64Arrays) {
            final var wide = vertexCount > GeometryReader.MAX_VERTICES_16_BIT_INDICES;
            writeText(nextKey(JsonV2Format.KEY_INDEX_COMPONENT_TYPE)
                    + (wide ? JsonV2Format.COMPONENT_TYPE_UNSIGNED_INT : JsonV2Format.COMPONENT_TYPE_UNSIGNED_SHORT));
            writeText(nextKey(JsonV2Format.KEY_INDICES) + '"');
            final var size = wide ? Integer.BYTES : Short.BYTES;
            final var bytes = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
            final var perBlock = BASE64_BLOCK / size;
            for (var start = 0; start < indices.length; start += perBlock) {
                final var end = Math.min(indices.length, start + perBlock);
                bytes.clear();
                for (var i = start; i < end; i++) {
                    if (wide) {
                        bytes.putInt(indices[i]);
                    } else {
                        bytes.putShort((short) indices[i]);
                    }
                }
                writeBase64(bytes.position());
            }
            writeByte('"');
        } else {
            writeText(nextKey(JsonV2Format.KEY_INDICES) + '[');
            for (var i = 0; i < indices.length; i++) {
                if (i > 0) {
                    writeByte(COMMA);
                }
                writeText(Integer.toString(indices[i]));
            }
            writeByte(']');
        }
    }

    /**
     * Writes the colours as bytes.
     *
     * @param colors colours to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeColors(final short[] colors) throws IOException {
        if (base64Arrays) {
            writeText(nextKey(JsonV2Format.KEY_COLORS) + '"');
            for (var start = 0; start < colors.length; start += BASE64_BLOCK) {
                final var end = Math.min(colors.length, start + BASE64_BLOCK);
                for (var i = start; i < end; i++) {
                    block[i - start] = (byte) colors[i];
                }
                writeBase64(end - start);
            }
            writeByte('"');
        } else {
            writeText(nextKey(JsonV2Format.KEY_COLORS) + '[');
            for (var i = 0; i < colors.length; i++) {
                if (i > 0) {
                    writeByte(COMMA);
                }
                writeText(Short.toString(colors[i]));
            }
            writeByte(']');
        }
    }

    /**
     * Writes an array of floats, if available.
     *
     * @param key    key of the array.
     * @param values values to write, or null.
     * @throws IOException if an I/O error occurs.
     */
    private void writeFloatArray(final String key, final float[] values) throws IOException {
        if (values == null) {
            return;
        }
        writeText(nextKey(key));
        writeFloats(values);
    }

    /**
     * Writes floats as a JSON array or as a base64 string.
     *
     * @param values values to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeFloats(final float[] values) throws IOException {
        if (base64Arrays) {
            writeByte('"');
            final var bytes = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
            final var perBlock = BASE64_BLOCK / Float.BYTES;
            for (var start = 0; start < values.length; start += perBlock) {
                final var end = Math.min(values.length, start + perBlock);
                bytes.clear();
                for (var i = start; i < end; i++) {
                    bytes.putFloat(values[i]);
                }
                writeBase64(bytes.position());
            }
            writeByte('"');
        } else {
            writeByte('[');
            for (var i = 0; i < values.length; i++) {
                if (i > 0) {
                    writeByte(COMMA);
                }
                writeText(formatFloat(values[i]));
            }
            writeByte(']');
        }
    }

    /**
     * Writes the extra vertex attributes.
     *
     * @param attributes attributes to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeAttributes(final List<VertexAttribute> attributes) throws IOException {
        writeText(nextKey(JsonV2Format.KEY_ATTRIBUTES) + '[');
        var first = true;
        for (final var attribute : attributes) {
            if (!first) {
                writeByte(COMMA);
            }
            first = false;
            writeText('{' + firstKey(JsonV2Format.KEY_NAME) + JsonText.quote(attribute.getName())
                    + nextKey(JsonV2Format.KEY_COMPONENT_TYPE) + JsonV2Format.COMPONENT_TYPE_FLOAT
                    + nextKey(JsonV2Format.KEY_COMPONENTS) + attribute.getComponents()
                    + nextKey(JsonV2Format.KEY_VALUES));
            writeFloats(attribute.getValues());
            writeByte('}');
        }
        writeByte(']');
    }

    /**
     * Writes the animation data of a chunk: its node and skin, its influences and its morph targets.
     *
     * @param chunk     chunk being written.
     * @param nodeIndex index of its node, or -1.
     * @param skinIndex index of its skin, or -1.
     * @throws IOException if an I/O error occurs.
     */
    private void writeAnimation(final DataChunk chunk, final int nodeIndex, final int skinIndex)
            throws IOException {
        if (nodeIndex >= 0) {
            writeText(nextKey(JsonV2Format.KEY_NODE) + nodeIndex);
        }
        if (skinIndex >= 0) {
            writeText(nextKey(JsonV2Format.KEY_SKIN) + skinIndex);
        }
        final var joints = chunk.getJointIndicesData();
        if (joints != null) {
            writeText(nextKey(JsonV2Format.KEY_INFLUENCES_PER_VERTEX) + chunk.getInfluencesPerVertex());
        }
        final var palette = chunk.getJointPalette();
        if (palette != null) {
            writeText(nextKey(JsonV2Format.KEY_JOINT_PALETTE));
            writeShorts(palette.length, i -> palette[i]);
        }
        if (joints != null) {
            writeText(nextKey(JsonV2Format.KEY_JOINT_INDICES));
            writeShorts(joints.length, i -> Short.toUnsignedInt(joints[i]));
        }
        writeFloatArray(JsonV2Format.KEY_JOINT_WEIGHTS, chunk.getJointWeightsData());
        final var targets = chunk.getMorphTargets();
        if (!targets.isEmpty()) {
            writeMorphTargets(targets);
        }
    }

    /**
     * Writes unsigned shorts as a JSON array or as a base64 string.
     *
     * @param length number of values.
     * @param values value at each position, from 0 to 65535.
     * @throws IOException if an I/O error occurs.
     */
    private void writeShorts(final int length, final IntUnaryOperator values) throws IOException {
        if (base64Arrays) {
            writeByte('"');
            final var bytes = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);
            final var perBlock = BASE64_BLOCK / Short.BYTES;
            for (var start = 0; start < length; start += perBlock) {
                final var end = Math.min(length, start + perBlock);
                bytes.clear();
                for (var i = start; i < end; i++) {
                    bytes.putShort((short) values.applyAsInt(i));
                }
                writeBase64(bytes.position());
            }
            writeByte('"');
        } else {
            writeByte('[');
            for (var i = 0; i < length; i++) {
                if (i > 0) {
                    writeByte(COMMA);
                }
                writeText(Integer.toString(values.applyAsInt(i)));
            }
            writeByte(']');
        }
    }

    /**
     * Writes the morph targets.
     *
     * @param targets morph targets to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeMorphTargets(final List<MorphTarget> targets) throws IOException {
        writeText(nextKey(JsonV2Format.KEY_MORPH_TARGETS) + '[');
        var first = true;
        for (final var target : targets) {
            if (!first) {
                writeByte(COMMA);
            }
            first = false;
            writeByte('{');
            if (target.getName() != null) {
                writeText(firstKey(JsonV2Format.KEY_NAME) + JsonText.quote(target.getName()) + COMMA);
            }
            writeText(firstKey(JsonV2Format.KEY_DEFAULT_WEIGHT) + target.getDefaultWeight());
            writeFloatArray(JsonV2Format.KEY_POSITIONS, target.getPositionDeltas());
            writeFloatArray(JsonV2Format.KEY_NORMALS, target.getNormalDeltas());
            writeByte('}');
        }
        writeByte(']');
    }

    /**
     * Writes the base64 of the first bytes of the block.
     *
     * @param length number of bytes of the block to encode. It is a multiple of 3 except for the last block.
     * @throws IOException if an I/O error occurs.
     */
    private void writeBase64(final int length) throws IOException {
        final var source = length == block.length ? block : Arrays.copyOf(block, length);
        final var encoded = Base64.getEncoder().encode(source);
        write(encoded, encoded.length);
    }

    /**
     * Writes the image file as base64, by blocks.
     *
     * @param image image file.
     * @throws IOException if an I/O error occurs, or the number of bytes read is not the length of the file.
     */
    private void writeImage(final File image) throws IOException {
        final var length = image.length();
        var copied = 0L;
        try (InputStream input = Files.newInputStream(image.toPath())) {
            while (true) {
                final var read = input.readNBytes(block, 0, block.length);
                if (read == 0) {
                    break;
                }
                copied += read;
                writeBase64(read);
                if (read < block.length) {
                    break;
                }
            }
        }
        if (copied != length) {
            throw new IOException("The image has " + copied + " bytes but its length is " + length);
        }
    }

    /**
     * Writes text as UTF-8.
     *
     * @param text text to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeText(final String text) throws IOException {
        final var length = text.length();
        for (var i = 0; i < length; i++) {
            if (text.charAt(i) >= ASCII_LIMIT) {
                final var bytes = text.getBytes(StandardCharsets.UTF_8);
                write(bytes, bytes.length);
                return;
            }
        }
        for (var i = 0; i < length; i++) {
            writeByte(text.charAt(i));
        }
    }

    /**
     * Writes one ASCII character.
     *
     * @param c character to write.
     * @throws IOException if an I/O error occurs.
     */
    private void writeByte(final char c) throws IOException {
        if (bufferLength == buffer.length) {
            flushBuffer();
        }
        buffer[bufferLength++] = (byte) c;
        position++;
    }

    /**
     * Writes bytes.
     *
     * @param bytes  bytes to write.
     * @param length number of bytes to write.
     * @throws IOException if an I/O error occurs.
     */
    private void write(final byte[] bytes, final int length) throws IOException {
        var offset = 0;
        while (offset < length) {
            if (bufferLength == buffer.length) {
                flushBuffer();
            }
            final var count = Math.min(length - offset, buffer.length - bufferLength);
            System.arraycopy(bytes, offset, buffer, bufferLength, count);
            bufferLength += count;
            offset += count;
        }
        position += length;
    }

    /**
     * Sends the buffered bytes to the stream.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void flushBuffer() throws IOException {
        stream.write(buffer, 0, bufferLength);
        bufferLength = 0;
    }
}
