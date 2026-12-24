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
import com.irurueta.geometry.io.JsonWriter;
import com.irurueta.geometry.io.Material;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Reads a JSON v1 document, which is the format that {@link JsonWriter} writes with {@link JsonWriter#VERSION_1},
 * through a {@link JsonParser}.
 * <p>
 * A document has the members {@code textures} (id, size, remote URL and id, and base64 image of each one), {@code
 * chunks} and, after them, the {@code minCorner} and {@code maxCorner} of the global bounding box. There is no
 * version, format name, count, footer or base64 array, and every chunk has its own copy of its material: version 1
 * has no shared materials. The keys of a chunk are {@code vertexPositions}, {@code vertexNormals}, {@code
 * vertexTextureCoords}, {@code vertexTextureCoords2}, {@code vertexColors}, {@code vertexFloatColors}, {@code
 * indices}, {@code material} and the ones shared with version 2 ({@code name}, {@code primitiveType}, {@code
 * colorComponents}, {@code minCorner}, {@code maxCorner}, {@code attributes} and {@code transform}). A material refers
 * to its textures with {@code <map>TextureId} and, when the sampling is not the default one, {@code
 * <map>TextureSampling}, where {@code <map>} is one of the names of {@link JsonV2Format}. As the references do not
 * have a size, it is taken from the {@code textures} array when the texture is there.
 * <p>
 * Version 1 does not need a footer: the textures come before the chunks, so the structure stops at the start of the
 * chunks without scanning them, and the members that follow them are read when the last chunk has been read. In a
 * document where the chunks go first they are skipped. The rest of the rules (any order of keys, unknown keys
 * ignored, repeated keys rejected, validation of the chunks) are those of {@link AbstractJsonGeometryParser}.
 */
public final class JsonV1Parser extends AbstractJsonGeometryParser {

    /**
     * Suffix of the key of the id of the texture of a map.
     */
    private static final String ID_SUFFIX = "TextureId";

    /**
     * Suffix of the key of the sampling of the texture of a map.
     */
    private static final String SAMPLING_SUFFIX = "TextureSampling";

    /**
     * Keys of the top object that cannot be repeated.
     */
    private static final Set<String> TOP_KEYS = Set.of(JsonV2Format.KEY_TEXTURES, JsonV2Format.KEY_CHUNKS,
            JsonV2Format.KEY_MIN_CORNER, JsonV2Format.KEY_MAX_CORNER);

    /**
     * Keys of the sampling of a texture that cannot be repeated.
     */
    private static final Set<String> SAMPLING_KEYS = Set.of(JsonV2Format.KEY_SCALE, JsonV2Format.KEY_OFFSET,
            JsonV2Format.KEY_WRAP, JsonV2Format.KEY_TEXTURE_COORDINATES_SET);

    /**
     * Keys of a material that cannot be repeated.
     */
    private static final Set<String> MATERIAL_KEYS = Stream.concat(COMMON_MATERIAL_KEYS.stream(),
            MAP_KEYS.stream().flatMap(map -> Stream.of(map + ID_SUFFIX, map + SAMPLING_SUFFIX)))
            .collect(Collectors.toUnmodifiableSet());

    /**
     * Keys of a chunk, associated to the keys of version 2 that have the same meaning.
     */
    private static final Map<String, String> CHUNK_KEYS_V1 = Map.ofEntries(
            Map.entry("material", JsonV2Format.KEY_MATERIAL_INDEX),
            Map.entry(JsonV2Format.KEY_INDICES, JsonV2Format.KEY_INDICES),
            Map.entry("vertexNormals", JsonV2Format.KEY_NORMALS),
            Map.entry("vertexPositions", JsonV2Format.KEY_POSITIONS),
            Map.entry("vertexTextureCoords", JsonV2Format.KEY_TEXTURE_COORDS),
            Map.entry("vertexTextureCoords2", JsonV2Format.KEY_TEXTURE_COORDS_2),
            Map.entry("vertexColors", JsonV2Format.KEY_COLORS),
            Map.entry("vertexFloatColors", JsonV2Format.KEY_FLOAT_COLORS),
            Map.entry(JsonV2Format.KEY_COLOR_COMPONENTS, JsonV2Format.KEY_COLOR_COMPONENTS),
            Map.entry(JsonV2Format.KEY_MIN_CORNER, JsonV2Format.KEY_MIN_CORNER),
            Map.entry(JsonV2Format.KEY_MAX_CORNER, JsonV2Format.KEY_MAX_CORNER),
            Map.entry(JsonV2Format.KEY_NAME, JsonV2Format.KEY_NAME),
            Map.entry(JsonV2Format.KEY_PRIMITIVE_TYPE, JsonV2Format.KEY_PRIMITIVE_TYPE),
            Map.entry(JsonV2Format.KEY_ATTRIBUTES, JsonV2Format.KEY_ATTRIBUTES),
            Map.entry(JsonV2Format.KEY_TRANSFORM, JsonV2Format.KEY_TRANSFORM));

    /**
     * Sizes of the textures (width and height) by id, found in the textures array.
     */
    private final Map<Integer, int[]> textureSizes = new HashMap<>();

    /**
     * References of the material being read to its textures, by map. They are completed when the material ends,
     * because the id and the sampling can go in any order.
     */
    private final Map<String, TextureReference> references = new LinkedHashMap<>();

    /**
     * Keys of the top object found so far.
     */
    private Set<String> seenTop = new HashSet<>();

    /**
     * Indicates that the whole top object has been read.
     */
    private boolean documentRead;

    /**
     * Indicates if the document has version 2, although it starts like version 1.
     */
    private boolean version2;

    /**
     * Constructor.
     *
     * @param fileAccess file access to the bytes of the document. It is moved by this parser but not closed.
     * @param start      position of the first byte of the document.
     * @param end        position after the last byte of the document.
     * @throws IllegalArgumentException if the file access is null or the range is not valid.
     */
    public JsonV1Parser(final AbstractFileAccess fileAccess, final long start, final long end) {
        super(fileAccess, start, end);
    }

    /**
     * Indicates if the document has version 2, although it starts like version 1. In that case it cannot be read with
     * this parser. It is known after reading the structure.
     *
     * @return true if the document has version 2.
     */
    public boolean isVersion2() {
        return version2;
    }

    /**
     * Finds the textures and the chunks, keeping their positions. When the textures are found before the chunks, the
     * chunks are not skipped: the members that follow them are read at the end of the chunks.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid or it has no chunks.
     */
    @Override
    void readDocumentStructure() throws IOException, GeometryDataException {
        texturesPosition = -1;
        chunksPosition = -1;
        minCorner = null;
        maxCorner = null;
        documentRead = false;
        version2 = false;
        seenTop = new HashSet<>();
        textureSizes.clear();
        references.clear();
        parser.seek(start, 0);

        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(TOP_KEYS, seenTop, name);
            if (JsonV2Format.KEY_CHUNKS.equals(name) && texturesPosition >= 0) {
                // the textures are known, so the chunks are read later, without scanning them
                chunksPosition = parser.getPosition();
                version2 = version2 || looksLikeVersion2();
                parser.seek(chunksPosition, TOP_DEPTH);
                return;
            }
            readTopMember(name);
        }
        endDocument();
        if (chunksPosition < 0) {
            throw new GeometryDataException("The chunks are missing");
        }
    }

    /**
     * Reads the members that follow the chunks (the global bounding box) and the end of the document.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the document is not valid.
     */
    @Override
    void finishDocument() throws IOException, GeometryDataException {
        if (documentRead) {
            return;
        }
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(TOP_KEYS, seenTop, name);
            readTopMember(name);
        }
        endDocument();
    }

    /**
     * Gets the keys of a material that cannot be repeated.
     *
     * @return known keys of a material, including the references to textures and their sampling.
     */
    @Override
    Set<String> materialKeys() {
        return MATERIAL_KEYS;
    }

    /**
     * Reads the reference to a texture of a map and its sampling, and skips unknown members.
     *
     * @param name     name of the member, already consumed.
     * @param material material to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    @Override
    void readMaterialExtra(final String name, final Material material) throws IOException, GeometryDataException {
        final var idMap = mapOf(name, ID_SUFFIX);
        if (idMap != null) {
            reference(idMap).setId(parser.nextInt());
            return;
        }
        final var samplingMap = mapOf(name, SAMPLING_SUFFIX);
        if (samplingMap != null) {
            readSampling(reference(samplingMap));
            return;
        }
        parser.skipValue();
    }

    /**
     * Creates the textures of the maps of a material, with the sizes found in the textures array.
     *
     * @param material material that has been read.
     * @throws GeometryDataException if a sampling has no texture id.
     */
    @Override
    void completeMaterial(final Material material) throws GeometryDataException {
        try {
            for (final var entry : references.entrySet()) {
                final var reference = entry.getValue();
                if (!reference.hasId()) {
                    throw new GeometryDataException("Texture sampling without id of the map " + entry.getKey());
                }
                final var size = textureSizes.get(reference.getId());
                if (size != null) {
                    reference.setSize(size[0], size[1]);
                }
                setTextureMap(entry.getKey(), material, reference.toTexture());
            }
        } finally {
            references.clear();
        }
    }

    /**
     * Keeps the size of a texture, which is used by the references of the materials.
     *
     * @param id     id of the texture.
     * @param width  width of the texture, or -1 if it is not known.
     * @param height height of the texture, or -1 if it is not known.
     */
    @Override
    void textureRead(final int id, final int width, final int height) {
        textureSizes.put(id, new int[]{width, height});
    }

    /**
     * Gets the key of version 2 that has the same meaning as a member of a chunk.
     *
     * @param name name of the member of the chunk, as it is in the document.
     * @return key of version 2, or null if the member is unknown.
     */
    @Override
    String chunkKey(final String name) {
        return CHUNK_KEYS_V1.get(name);
    }

    /**
     * Reads the material of a chunk, which is stored in the chunk.
     *
     * @return the material, which is not shared with other chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the material is not valid.
     */
    @Override
    Material readChunkMaterial() throws IOException, GeometryDataException {
        return readMaterial();
    }

    /**
     * Indicates that arrays can only be written as numbers in this version.
     *
     * @return false.
     */
    @Override
    boolean isBase64Allowed() {
        return false;
    }

    /**
     * Reads the width or the height of a texture of the array of textures. Version 1 writes -1 when the size is not
     * known, so any negative value is read as unknown.
     *
     * @param name name of the member, for messages.
     * @return the size, or -1 if it is not known.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not an integer.
     */
    @Override
    int readTextureSize(final String name) throws IOException, GeometryDataException {
        return Math.max(parser.nextInt(), -1);
    }

    /**
     * Reads a colour of a material. Values out of 0 to 255 are limited to that range, because previous releases wrote
     * them for the OBJ materials that have colours over 1.
     *
     * @return red, green and blue between 0 and 255.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the colour does not have 3 integers.
     */
    @Override
    short[] readColor() throws IOException, GeometryDataException {
        final var values = parser.nextInts(RGB);
        final var result = new short[RGB];
        for (var i = 0; i < RGB; i++) {
            result[i] = (short) Math.clamp(values[i], 0, JsonText.MAX_UNSIGNED_BYTE);
        }
        return result;
    }

    /**
     * Reads the value of a member of the top object.
     *
     * @param name name of the member, already consumed.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private void readTopMember(final String name) throws IOException, GeometryDataException {
        switch (name) {
            case JsonV2Format.KEY_TEXTURES -> {
                texturesPosition = parser.getPosition();
                parser.skipValue();
            }
            case JsonV2Format.KEY_CHUNKS -> {
                chunksPosition = parser.getPosition();
                parser.skipValue();
            }
            case JsonV2Format.KEY_MIN_CORNER -> minCorner = parser.nextFloats(XYZ);
            case JsonV2Format.KEY_MAX_CORNER -> maxCorner = parser.nextFloats(XYZ);
            case JsonV2Format.KEY_FORMAT -> version2 = readFormat() || version2;
            default -> parser.skipValue();
        }
    }

    /**
     * Reads the format, which only documents of version 2 have.
     *
     * @return true if it is the name of the format of version 2.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value is not valid.
     */
    private boolean readFormat() throws IOException, GeometryDataException {
        if (parser.peek() != JsonParser.Token.STRING) {
            parser.skipValue();
            return false;
        }
        return JsonV2Format.FORMAT_NAME.equals(parser.nextString());
    }

    /**
     * Checks whether the document has version 2, starting at the value of the chunks. It stops at the first key of a
     * chunk that only one of the versions has, so normally only the start of the first chunk is read. If there is
     * none, it looks for the format in the members that follow the chunks. An invalid document is not reported here,
     * but when it is read afterwards.
     *
     * @return true if the document has version 2.
     * @throws IOException if an I/O error occurs.
     */
    private boolean looksLikeVersion2() throws IOException {
        try {
            parser.beginArray();
            while (parser.hasNext()) {
                parser.beginObject();
                while (parser.hasNext()) {
                    final var name = parser.nextName();
                    final var inVersion1 = CHUNK_KEYS_V1.containsKey(name);
                    final var inVersion2 = CHUNK_KEYS.contains(name);
                    if (inVersion1 != inVersion2) {
                        return inVersion2;
                    }
                    parser.skipValue();
                }
                parser.endObject();
            }
            parser.endArray();
            while (parser.hasNext()) {
                if (JsonV2Format.KEY_FORMAT.equals(parser.nextName())) {
                    return readFormat();
                }
                parser.skipValue();
            }
        } catch (final GeometryDataException ignored) {
            // reported when the document is read
        }
        return false;
    }

    /**
     * Ends the top object and the document.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if there is anything else in the document.
     */
    private void endDocument() throws IOException, GeometryDataException {
        parser.endObject();
        parser.endDocument();
        documentRead = true;
    }

    /**
     * Gets the reference to the texture of a map, creating it if needed.
     *
     * @param map name of the map.
     * @return the reference.
     */
    private TextureReference reference(final String map) {
        return references.computeIfAbsent(map, key -> new TextureReference());
    }

    /**
     * Reads the sampling of the texture of a map.
     *
     * @param reference reference to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the sampling is not valid.
     */
    private void readSampling(final TextureReference reference) throws IOException, GeometryDataException {
        final var seen = new HashSet<String>();
        parser.beginObject();
        while (parser.hasNext()) {
            final var name = parser.nextName();
            checkRepeated(SAMPLING_KEYS, seen, name);
            if (!SAMPLING_KEYS.contains(name) || !readReferenceMember(name, reference)) {
                parser.skipValue();
            }
        }
        parser.endObject();
    }

    /**
     * Gets the map of a key of a material of the form {@code <map><suffix>}.
     *
     * @param name   key of the member.
     * @param suffix suffix to be found.
     * @return name of the map, or null if the key does not have the suffix or the map is unknown.
     */
    private static String mapOf(final String name, final String suffix) {
        if (!name.endsWith(suffix)) {
            return null;
        }
        final var map = name.substring(0, name.length() - suffix.length());
        return MAP_KEYS.contains(map) ? map : null;
    }
}
