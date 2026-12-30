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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.Texture;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads a JSON v2 document (see {@link JsonV2Format}) through a {@link JsonParser}.
 * <p>
 * The document is read in the order that a reader needs: {@link #readStructure()} checks the format and the version
 * and finds where the textures, the chunks, the materials and the scene are, {@link #readTextures(TextureHandler)},
 * {@link #readMaterials()} and {@link #readScene()} read them, and {@link #hasNextChunk()} and {@link #readChunk()} read one chunk each time.
 * The materials, the counts and the global bounding box are written after the chunks, so the structure uses the
 * {@code footerOffset} member, which is the position of the key of the materials: the last bytes of the file are
 * read, the position is checked (the key must be exactly there and after the start of the chunks) and the document
 * continues from it, so the chunks are not scanned. When the member is missing or any check fails, for instance in a
 * document that has been formatted or written by hand, the chunks are skipped with the parser instead.
 * <p>
 * The parser accepts any order and white space, ignores unknown keys, rejects repeated known keys and accepts each
 * numeric array as a JSON array or as base64. The scalars of a chunk should go before its arrays so that each array
 * is allocated once with its expected length; otherwise the length is deduced and checked at the end of the chunk.
 * Declared lengths are checked against the bytes left in the document before any array is allocated, and every
 * violation is reported as a {@link GeometryDataException}. {@code null} is only valid as a value of a float array and
 * of a float property, and is read as {@code NaN}.
 * <p>
 * Members between the end of the chunks and the materials are not accepted when the footer is used, because they
 * would have been skipped. Instances are not thread safe, and the textures, materials and chunks must not be read
 * while chunks are being iterated.
 */
public final class JsonV2Parser extends AbstractJsonGeometryParser {

    /**
     * Number of bytes at the end of the document that are read to find {@code footerOffset}.
     */
    private static final int FOOTER_TAIL_SIZE = 64;

    /**
     * Maximum number of digits of {@code footerOffset}, so that it fits in a {@code long}.
     */
    private static final int MAX_FOOTER_DIGITS = 18;

    /**
     * End of a quoted key: the closing quote and the colon.
     */
    private static final String KEY_END = "\":";

    /**
     * Text that must be found at the footer position.
     */
    private static final byte[] MATERIALS_KEY = ('"' + JsonV2Format.KEY_MATERIALS + KEY_END)
            .getBytes(StandardCharsets.US_ASCII);

    /**
     * Text before the number of the footer.
     */
    private static final byte[] FOOTER_KEY = ('"' + JsonV2Format.KEY_FOOTER_OFFSET + KEY_END)
            .getBytes(StandardCharsets.US_ASCII);

    /**
     * Decimal base.
     */
    private static final long DECIMAL_BASE = 10;

    /**
     * Keys of the top object that cannot be repeated.
     */
    private static final Set<String> TOP_KEYS = Set.of(JsonV2Format.KEY_FORMAT, JsonV2Format.KEY_VERSION,
            JsonV2Format.KEY_TEXTURES, JsonV2Format.KEY_CHUNKS, JsonV2Format.KEY_MATERIALS,
            JsonV2Format.KEY_CHUNK_COUNT, JsonV2Format.KEY_MATERIAL_COUNT, JsonV2Format.KEY_TEXTURE_COUNT,
            JsonV2Format.KEY_MIN_CORNER, JsonV2Format.KEY_MAX_CORNER, JsonV2Format.KEY_FOOTER_OFFSET,
            JsonV2Format.KEY_SCENE);

    /**
     * Keys of a material that cannot be repeated.
     */
    private static final Set<String> MATERIAL_KEYS = Stream.concat(COMMON_MATERIAL_KEYS.stream(),
            Stream.of(JsonV2Format.KEY_MATERIAL_TEXTURES)).collect(Collectors.toUnmodifiableSet());

    /**
     * Position of the value of the scene, or -1 if there is none.
     */
    private long scenePosition = -1;

    /**
     * Constructor.
     *
     * @param fileAccess file access to the bytes of the document. It is moved by this parser but not closed.
     * @param start      position of the first byte of the document.
     * @param end        position after the last byte of the document.
     * @throws IllegalArgumentException if the file access is null or the range is not valid.
     */
    public JsonV2Parser(final AbstractFileAccess fileAccess, final long start, final long end) {
        super(fileAccess, start, end);
    }

    /**
     * Reads the scene of the document. {@link #readMaterials()} must have been called, because the materials of the
     * scene are the first ones of the document, which are the instances that chunks share.
     *
     * @return the scene, or null if the document does not have one.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene is not valid.
     * @throws IllegalStateException if the structure or the materials have not been read, or chunks are being
     *                               iterated.
     */
    @Override
    public Scene readScene() throws IOException, GeometryDataException {
        requireIdle();
        if (materials == null) {
            throw new IllegalStateException("The materials have not been read");
        }
        if (scenePosition < 0) {
            return null;
        }
        parser.seek(scenePosition, TOP_DEPTH);
        return new JsonV2SceneParser(parser, materials).parse();
    }

    /**
     * Checks the format and the version, and finds the textures, chunks and materials, keeping their positions.
     * Counts and bounding box are read when they are found. The chunks are not read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    @Override
    void readDocumentStructure() throws IOException, GeometryDataException {
        try {
            readMembers(true);
        } catch (final GeometryDataException e) {
            if (footerPosition < 0) {
                throw e;
            }
            readMembers(false);
        }
    }

    /**
     * Checks that the materials follow the chunks when the footer was used.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document does not match its footer.
     */
    @Override
    void finishDocument() throws IOException, GeometryDataException {
        if (footerPosition >= 0 && (parser.peek() != JsonParser.Token.NAME
                || parser.getPosition() != footerPosition)) {
            throw new GeometryDataException("The members after the chunks do not match footerOffset");
        }
    }

    /**
     * Gets the keys of a material that cannot be repeated.
     *
     * @return known keys of a material, including the references to textures.
     */
    @Override
    Set<String> materialKeys() {
        return MATERIAL_KEYS;
    }

    /**
     * Reads the references of a material to textures, and skips unknown members.
     *
     * @param name     name of the member, already consumed.
     * @param material material to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    @Override
    void readMaterialExtra(final String name, final Material material) throws IOException, GeometryDataException {
        if (JsonV2Format.KEY_MATERIAL_TEXTURES.equals(name)) {
            readMaterialTextures(material);
        } else {
            parser.skipValue();
        }
    }

    /**
     * Does nothing, because everything has been set while reading the members.
     *
     * @param material material that has been read.
     */
    @Override
    void completeMaterial(final Material material) {
        // everything has been set while reading the members
    }

    /**
     * Does nothing, because the sizes are stored in the references of the materials.
     *
     * @param id     id of the texture.
     * @param width  width of the texture, or -1 if it is not known.
     * @param height height of the texture, or -1 if it is not known.
     */
    @Override
    void textureRead(final int id, final int width, final int height) {
        // sizes are stored in the references of the materials
    }

    /**
     * Gets the key of a member of a chunk, which is the same as in this version.
     *
     * @param name name of the member of the chunk, as it is in the document.
     * @return the name, or null if it is not a known key, or it is animation data and animated reading is disabled.
     */
    @Override
    String chunkKey(final String name) {
        return CHUNK_KEYS.contains(name) || (isAnimationEnabled() && ANIMATION_KEYS.contains(name)) ? name : null;
    }

    /**
     * Reads the index of the material of a chunk.
     *
     * @return the material, which is shared by the chunks that have the same index.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the index is not valid.
     */
    @Override
    Material readChunkMaterial() throws IOException, GeometryDataException {
        final var index = parser.nextInt();
        if (index < 0 || index >= materials.length) {
            throw new GeometryDataException("Invalid material index " + index);
        }
        return materials[index];
    }

    /**
     * Indicates that arrays can be written as base64 in this version.
     *
     * @return true.
     */
    @Override
    boolean isBase64Allowed() {
        return true;
    }

    /**
     * Resets what has been found, and reads the members of the top object.
     *
     * @param allowFooter true to use the footer to avoid scanning the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private void readMembers(final boolean allowFooter) throws IOException, GeometryDataException {
        texturesPosition = -1;
        chunksPosition = -1;
        materialsPosition = -1;
        footerPosition = -1;
        scenePosition = -1;
        chunkCount = -1;
        materialCount = -1;
        textureCount = -1;
        minCorner = null;
        maxCorner = null;
        parser.seek(start, 0);

        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(TOP_KEYS, seen, name);
            readTopMember(name, allowFooter);
        }
        parser.endObject();
        parser.endDocument();
        if (!seen.contains(JsonV2Format.KEY_FORMAT) || !seen.contains(JsonV2Format.KEY_VERSION)) {
            throw new GeometryDataException("The format or the version are missing");
        }
    }

    /**
     * Reads the value of a member of the top object.
     *
     * @param name        name of the member, already consumed.
     * @param allowFooter true to use the footer to avoid scanning the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private void readTopMember(final String name, final boolean allowFooter) throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_FORMAT -> {
                if (!JsonV2Format.FORMAT_NAME.equals(parser.nextString())) {
                    throw new GeometryDataException("Unsupported format");
                }
            }
            case JsonV2Format.KEY_VERSION -> {
                final var version = parser.nextInt();
                if (version != JsonV2Format.VERSION) {
                    throw new GeometryDataException("Unsupported version " + version);
                }
            }
            case JsonV2Format.KEY_TEXTURES -> {
                texturesPosition = parser.getPosition();
                parser.skipValue();
            }
            case JsonV2Format.KEY_MATERIALS -> {
                materialsPosition = parser.getPosition();
                parser.skipValue();
            }
            case JsonV2Format.KEY_SCENE -> {
                scenePosition = parser.getPosition();
                parser.skipValue();
            }
            case JsonV2Format.KEY_CHUNKS -> skipChunks(allowFooter);
            case JsonV2Format.KEY_CHUNK_COUNT -> chunkCount = readCount(name);
            case JsonV2Format.KEY_MATERIAL_COUNT -> materialCount = readCount(name);
            case JsonV2Format.KEY_TEXTURE_COUNT -> textureCount = readCount(name);
            case JsonV2Format.KEY_MIN_CORNER -> minCorner = parser.nextFloats(XYZ);
            case JsonV2Format.KEY_MAX_CORNER -> maxCorner = parser.nextFloats(XYZ);
            default -> parser.skipValue();
        }
    }

    /**
     * Keeps the position of the chunks and moves the parser after them: to the materials when the footer is valid,
     * or skipping all the chunks.
     *
     * @param allowFooter true to use the footer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    private void skipChunks(final boolean allowFooter) throws IOException, GeometryDataException {
        chunksPosition = parser.getPosition();
        final var footer = allowFooter && materialsPosition < 0 ? findFooter() : -1L;
        if (footer < 0) {
            parser.skipValue();
            return;
        }
        footerPosition = footer;
        parser.seek(footer + MATERIALS_KEY.length, TOP_DEPTH);
        materialsPosition = parser.getPosition();
        parser.skipValue();
    }

    /**
     * Finds the position of the key of the materials using {@code footerOffset}, which is read from the last bytes
     * of the document.
     *
     * @return position of the key of the materials, or -1 if there is no valid footer.
     * @throws IOException if an I/O error occurs.
     */
    private long findFooter() throws IOException {
        final var tailSize = (int) Math.min(FOOTER_TAIL_SIZE, end - start);
        final var tail = new byte[tailSize];
        if (!readBytes(end - tailSize, tail)) {
            return -1;
        }
        var last = tailSize - 1;
        while (last >= 0 && isWhiteSpace(tail[last])) {
            last--;
        }
        if (last < 0 || tail[last] != '}') {
            return -1;
        }
        var digitsStart = last;
        while (digitsStart > 0 && tail[digitsStart - 1] >= '0' && tail[digitsStart - 1] <= '9') {
            digitsStart--;
        }
        final var digits = last - digitsStart;
        final var keyStart = digitsStart - FOOTER_KEY.length;
        if (digits < 1 || digits > MAX_FOOTER_DIGITS || keyStart < 0
                || !Arrays.equals(tail, keyStart, digitsStart, FOOTER_KEY, 0, FOOTER_KEY.length)) {
            return -1;
        }
        var offset = 0L;
        for (var i = digitsStart; i < last; i++) {
            offset = offset * DECIMAL_BASE + tail[i] - '0';
        }
        if (offset > end - start - MATERIALS_KEY.length) {
            return -1;
        }
        final var position = start + offset;
        if (position <= chunksPosition) {
            return -1;
        }
        final var key = new byte[MATERIALS_KEY.length];
        return readBytes(position, key) && Arrays.equals(key, MATERIALS_KEY) ? position : -1;
    }

    /**
     * Reads bytes from a position.
     *
     * @param position position of the first byte.
     * @param bytes    array to fill.
     * @return true if the array has been completely filled.
     * @throws IOException if an I/O error occurs.
     */
    private boolean readBytes(final long position, final byte[] bytes) throws IOException {
        fileAccess.seek(position);
        var done = 0;
        while (done < bytes.length) {
            final var n = fileAccess.read(bytes, done, bytes.length - done);
            if (n <= 0) {
                return false;
            }
            done += n;
        }
        return true;
    }

    /**
     * Checks whether a byte is white space of JSON.
     *
     * @param value byte to check.
     * @return true if it is white space.
     */
    private static boolean isWhiteSpace(final byte value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r';
    }

    /**
     * Reads a count.
     *
     * @param name name of the member, for messages.
     * @return the count, which is not negative.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not an integer or is negative.
     */
    private long readCount(final String name) throws IOException, GeometryDataException {
        final var value = parser.nextLong();
        if (value < 0) {
            throw new GeometryDataException(NEGATIVE_VALUE + name);
        }
        return value;
    }

    /**
     * Reads the texture references of a material.
     *
     * @param material material to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a reference is not valid.
     */
    private void readMaterialTextures(final Material material) throws IOException, GeometryDataException {
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var map = parser.nextName();
            checkRepeated(MAP_KEYS, seen, map);
            if (MAP_KEYS.contains(map)) {
                setTextureMap(map, material, readTextureReference());
            } else {
                parser.skipValue();
            }
        }
        parser.endObject();
    }

    /**
     * Reads the reference of a material to a texture, with its sampling.
     *
     * @return the texture.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the reference is not valid.
     */
    private Texture readTextureReference() throws IOException, GeometryDataException {
        final var reference = new TextureReference();
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(REFERENCE_KEYS, seen, name);
            if (!readReferenceMember(name, reference)) {
                parser.skipValue();
            }
        }
        parser.endObject();
        if (!reference.hasId()) {
            throw new GeometryDataException("Texture reference without id");
        }
        return reference.toTexture();
    }
}
