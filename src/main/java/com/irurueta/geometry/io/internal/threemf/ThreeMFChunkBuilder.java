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
package com.irurueta.geometry.io.internal.threemf;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.TextureWrapMode;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StagedGather;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.MeshData;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.BaseMaterials;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.ColorGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.MultiProperties;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TextureGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TriangleGroup;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

/**
 * Builds the chunks of a mesh from the data staged by {@link ThreeMFModelReader}.
 * <p>
 * Each chunk has the triangles of one material (a {@link TriangleGroup}) and no more vertices than a limit. Properties
 * belong to the corners of the triangles in 3MF, so a vertex of a chunk is the pair of a position and a property
 * (colors or texture coordinates), kept in a map of primitive arrays: one position can become several vertices.
 * Triangles are taken in order, while their new vertices fit. Memory is bounded by the limit and not by the size of the
 * mesh: triangles are read in small blocks and, for each chunk, positions and properties are read sorted by index,
 * through windows that cover the runs of close elements, so there is one read per window and not one per value, and
 * random order is not quadratic (as in {@link ChunkSplitter}).
 * <p>
 * Mapping: the base material gives the diffuse color and the transparency, a color group gives the colors of the
 * vertices (4 components only if any is not opaque), and a group of texture coordinates gives the coordinates and the
 * diffuse map, with the wrap modes of its texture ({@code none} is read as {@code clamp}). Multiproperties give the
 * three of them. Chunks carry no transform and their bounding box is set. The materials and textures are kept in
 * {@link Resources}, so chunks that share a material share the same instance.
 * <p>
 * A local implementation is needed because {@link ChunkSplitter} has a single index for all the arrays and a single
 * material. It shares with it the constants and the growth of buffers ({@link ChunkArrays}), but its map has keys of 64
 * bits (position and property), and its windows read from a {@link ChunkStaging} instead of a file.
 */
public final class ThreeMFChunkBuilder {

    /**
     * Start of the message of an index that is out of range.
     */
    private static final String INDEX = "Index ";

    /**
     * End of the message of an index that is out of range.
     */
    private static final String OUT_OF_RANGE = " out of range";

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ_COMPONENTS = 3;

    /**
     * Number of components of the texture coordinates of a vertex.
     */
    private static final int UV_COMPONENTS = 2;

    /**
     * Number of components of a color without alpha.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Maximum value of a color component.
     */
    private static final short OPAQUE = 255;

    /**
     * Maximum value of the transparency of a material.
     */
    private static final float MAX_TRANSPARENCY = 100.0f;

    /**
     * Value of an empty slot of the map of vertices.
     */
    private static final long EMPTY = -1L;

    /**
     * Multiplier used to spread the keys of the map of vertices.
     */
    private static final long HASH_MULTIPLIER = 0x9E3779B97F4A7C15L;

    /**
     * Number of bits of a long.
     */
    private static final int LONG_BITS = Long.SIZE;

    /**
     * Minimum number of bits of the capacity of the map of vertices.
     */
    private static final int MIN_MAP_BITS = 4;

    /**
     * Maximum number of bits of the capacity of the map of vertices.
     */
    private static final int MAX_MAP_BITS = 30;

    /**
     * Mask to obtain the lower 32 bits of a long.
     */
    private static final long LOW_MASK = 0xffffffffL;

    /**
     * Number of slots of the map for each vertex of the chunk.
     */
    private static final int MAP_SLOTS_PER_VERTEX = 2;

    /**
     * Number of triangles read at once from the staging.
     */
    private static final int TRIANGLES_PER_READ = 1024;

    /**
     * Index of the first property of a staged triangle.
     */
    private static final int FIRST_PROPERTY = 3;

    /**
     * Index of the texture coordinates in an entry of multiproperties.
     */
    private static final int MULTI_TEXTURE = 1;

    /**
     * Index of the colors in an entry of multiproperties.
     */
    private static final int MULTI_COLOR = 2;

    /**
     * Model with the staged data.
     */
    private final ThreeMFStagedModel model;

    /**
     * Mesh whose chunks are built.
     */
    private final MeshData mesh;

    /**
     * Groups of triangles of the mesh, one for each material.
     */
    private final List<TriangleGroup> groups;

    /**
     * Maximum number of vertices of a chunk.
     */
    private final int maxVertices;

    /**
     * Materials and textures that are shared by the chunks.
     */
    private final Resources resources;

    /**
     * Triangles read from the staging and not yet taken.
     */
    private int[] triangleBuffer = new int[0];

    /**
     * Number of triangles in the buffer.
     */
    private int bufferCount;

    /**
     * Position in the buffer of the next triangle.
     */
    private int bufferPosition;

    /**
     * Index of the current group.
     */
    private int groupIndex;

    /**
     * Index of the current block of the current group.
     */
    private int block;

    /**
     * Number of triangles of the current block that have been read.
     */
    private int readInBlock;

    /**
     * Description of the current group, or {@code null} until it is needed.
     */
    private Layout layout;

    /**
     * Position index of each vertex of the chunk being built, in order of first use.
     */
    private int[] storedPositions;

    /**
     * Property index of each vertex of the chunk being built, or {@link ThreeMFModel#NO_PROPERTY}.
     */
    private int[] storedProperties;

    /**
     * Indices of the chunk being built.
     */
    private int[] newIndices;

    /**
     * Number of vertices of the chunk being built.
     */
    private int vertexCount;

    /**
     * Number of indices of the chunk being built.
     */
    private int indexCount;

    /**
     * Keys (position and property) of the map from stored to new vertices.
     */
    private long[] mapKeys;

    /**
     * Values (new vertices) of the map from stored to new vertices.
     */
    private int[] mapValues;

    /**
     * Shift used to obtain the slot of a key of the map.
     */
    private int mapShift;

    /**
     * Constructor.
     *
     * @param model       model with the staged data. Its stagings must be finished.
     * @param key         key of the object of the mesh.
     * @param mesh        mesh whose chunks are built.
     * @param maxVertices maximum number of vertices of a chunk.
     * @param resources   materials and textures, shared with the chunks of other meshes.
     * @throws GeometryDataException if the limit cannot hold a triangle.
     */
    public ThreeMFChunkBuilder(final ThreeMFStagedModel model, final ObjectKey key, final MeshData mesh,
                        final int maxVertices, final Resources resources) throws GeometryDataException {
        if (maxVertices < ChunkSplitter.TRIANGLE_SIZE) {
            throw new GeometryDataException("The limit of vertices cannot hold a triangle");
        }
        this.model = model;
        this.mesh = mesh;
        this.groups = model.getTriangleGroups(key);
        this.maxVertices = maxVertices;
        this.resources = resources;

        final var capacity = ChunkArrays.initialCapacity(maxVertices);
        storedPositions = new int[capacity];
        storedProperties = new int[capacity];
        newIndices = new int[capacity];
        resetMap(1 << MIN_MAP_BITS);
    }

    /**
     * Indicates if there are more chunks.
     *
     * @return true if there are more chunks, false otherwise.
     */
    public boolean hasNext() {
        while (groupIndex < groups.size() && groups.get(groupIndex).getTriangleCount() == 0) {
            nextGroup();
        }
        return groupIndex < groups.size();
    }

    /**
     * Builds the next chunk.
     *
     * @return next chunk.
     * @throws IOException            if an I/O error occurs.
     * @throws GeometryDataException  if the staged data is corrupted.
     * @throws NoSuchElementException if there are no more chunks.
     */
    public DataChunk next() throws IOException, GeometryDataException {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        final var current = layoutOf(groups.get(groupIndex));
        model.getTriangles().openFileAccess();
        model.getVertices().openFileAccess();

        vertexCount = 0;
        indexCount = 0;
        resetMap(1 << MIN_MAP_BITS);
        final var triangle = new int[ThreeMFStagedModel.TRIANGLE_INTS];
        while (peekTriangle(triangle) && addTriangle(triangle, current)) {
            bufferPosition++;
        }
        final var chunk = buildChunk(current);
        if (!hasMoreTriangles()) {
            nextGroup();
        }
        return chunk;
    }

    /**
     * Moves to the next group of triangles.
     */
    private void nextGroup() {
        groupIndex++;
        layout = null;
        block = 0;
        readInBlock = 0;
        bufferCount = 0;
        bufferPosition = 0;
    }

    /**
     * Indicates if the current group has triangles that have not been taken.
     *
     * @return true if there are more triangles.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging is truncated.
     */
    private boolean hasMoreTriangles() throws IOException, GeometryDataException {
        if (bufferPosition < bufferCount) {
            return true;
        }
        final var group = groups.get(groupIndex);
        while (block < group.getBlockCount() && readInBlock >= group.getBlockTriangles(block)) {
            block++;
            readInBlock = 0;
        }
        if (block >= group.getBlockCount()) {
            return false;
        }
        final var count = Math.min(TRIANGLES_PER_READ, group.getBlockTriangles(block) - readInBlock);
        final var offset = group.getBlockPosition(block) + (long) readInBlock * ThreeMFStagedModel.TRIANGLE_BYTES;
        triangleBuffer = model.getTriangles().readInts(offset, Integer.BYTES, count * ThreeMFStagedModel.TRIANGLE_INTS);
        bufferCount = count;
        bufferPosition = 0;
        readInBlock += count;
        return true;
    }

    /**
     * Copies the next triangle of the current group, without taking it.
     *
     * @param triangle array where the 6 values of the triangle are copied.
     * @return true if there was a triangle, false if the group has no more.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging is truncated.
     */
    private boolean peekTriangle(final int[] triangle) throws IOException, GeometryDataException {
        if (!hasMoreTriangles()) {
            return false;
        }
        System.arraycopy(triangleBuffer, bufferPosition * ThreeMFStagedModel.TRIANGLE_INTS, triangle, 0,
                ThreeMFStagedModel.TRIANGLE_INTS);
        return true;
    }

    /**
     * Adds a triangle to the chunk being built, if its new vertices fit.
     *
     * @param triangle staged triangle: 3 vertices and 3 properties.
     * @param current  description of the group.
     * @return true if the triangle has been added, false if it does not fit.
     * @throws GeometryDataException if an index is out of range.
     */
    private boolean addTriangle(final int[] triangle, final Layout current) throws GeometryDataException {
        final var keys = new long[ChunkSplitter.TRIANGLE_SIZE];
        var needed = 0;
        for (var k = 0; k < keys.length; k++) {
            final var vertex = triangle[k];
            if (vertex < 0 || vertex >= mesh.vertexCount()) {
                throw new GeometryDataException(INDEX + vertex + OUT_OF_RANGE);
            }
            final var property = current.perCorner() ? triangle[FIRST_PROPERTY + k] : ThreeMFModel.NO_PROPERTY;
            if (current.perCorner() && property < 0) {
                throw new GeometryDataException("Corner without property in a mesh with properties");
            }
            keys[k] = keyOf(vertex, property);
            if (lookup(keys[k]) == (int) EMPTY && !isRepeated(keys, k)) {
                needed++;
            }
        }
        if (vertexCount + needed > maxVertices
                || indexCount + keys.length > ChunkArrays.MAX_ARRAY_LENGTH) {
            return false;
        }

        ensureIndexCapacity(indexCount + keys.length);
        for (final var key : keys) {
            var newIndex = lookup(key);
            if (newIndex == (int) EMPTY) {
                newIndex = addVertex(key);
            }
            newIndices[indexCount++] = newIndex;
        }
        return true;
    }

    /**
     * Gets the key of a vertex of a chunk.
     *
     * @param position index of the position.
     * @param property index of the property, or {@link ThreeMFModel#NO_PROPERTY}.
     * @return key.
     */
    private static long keyOf(final int position, final int property) {
        return ((long) position << Integer.SIZE) | (property & LOW_MASK);
    }

    /**
     * Gets the index of the position of a key.
     *
     * @param key key of a vertex.
     * @return index of the position.
     */
    private static int positionOf(final long key) {
        return (int) (key >>> Integer.SIZE);
    }

    /**
     * Gets the index of the property of a key.
     *
     * @param key key of a vertex.
     * @return index of the property, or {@link ThreeMFModel#NO_PROPERTY}.
     */
    private static int propertyOf(final long key) {
        return (int) key;
    }

    /**
     * Indicates if a key is repeated in a previous position.
     *
     * @param keys keys of the corners of a triangle.
     * @param k    position of the key to be checked.
     * @return true if the key is repeated, false otherwise.
     */
    private static boolean isRepeated(final long[] keys, final int k) {
        for (var j = 0; j < k; j++) {
            if (keys[j] == keys[k]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds a vertex to the chunk being built.
     *
     * @param key key of the vertex.
     * @return new index of the vertex.
     * @throws GeometryDataException if the chunk is too large.
     */
    private int addVertex(final long key) throws GeometryDataException {
        if (vertexCount + 1 > storedPositions.length) {
            final var capacity = ChunkArrays.grow(storedPositions.length, vertexCount + 1L, maxVertices);
            storedPositions = Arrays.copyOf(storedPositions, capacity);
            storedProperties = Arrays.copyOf(storedProperties, capacity);
        }
        final var newVertex = vertexCount++;
        storedPositions[newVertex] = positionOf(key);
        storedProperties[newVertex] = propertyOf(key);
        if ((long) vertexCount * MAP_SLOTS_PER_VERTEX > mapKeys.length) {
            resetMap(mapKeys.length * MAP_SLOTS_PER_VERTEX);
            for (var i = 0; i < vertexCount; i++) {
                put(keyOf(storedPositions[i], storedProperties[i]), i);
            }
        } else {
            put(key, newVertex);
        }
        return newVertex;
    }

    /**
     * Makes room for indices.
     *
     * @param required number of indices required.
     * @throws GeometryDataException if the chunk is too large.
     */
    private void ensureIndexCapacity(final int required) throws GeometryDataException {
        if (required > newIndices.length) {
            final var capacity = ChunkArrays.grow(newIndices.length, required, ChunkArrays.MAX_ARRAY_LENGTH);
            newIndices = Arrays.copyOf(newIndices, capacity);
        }
    }

    /**
     * Creates an empty map able to hold at least the given number of slots.
     *
     * @param minCapacity minimum number of slots.
     */
    private void resetMap(final int minCapacity) {
        final var bits = Math.min(MAX_MAP_BITS,
                Math.max(MIN_MAP_BITS, Integer.SIZE - Integer.numberOfLeadingZeros(minCapacity - 1)));
        mapKeys = new long[1 << bits];
        mapValues = new int[1 << bits];
        mapShift = LONG_BITS - bits;
        Arrays.fill(mapKeys, EMPTY);
    }

    /**
     * Gets the slot where a key is or should be placed.
     *
     * @param key key of the map.
     * @return slot of the key.
     */
    private int slot(final long key) {
        var s = (int) ((key * HASH_MULTIPLIER) >>> mapShift);
        while (mapKeys[s] != EMPTY && mapKeys[s] != key) {
            s = (s + 1) & (mapKeys.length - 1);
        }
        return s;
    }

    /**
     * Gets the new index of a vertex.
     *
     * @param key key of the vertex.
     * @return new index or {@code (int) EMPTY} if the vertex is not in the chunk.
     */
    private int lookup(final long key) {
        final var s = slot(key);
        return mapKeys[s] == EMPTY ? (int) EMPTY : mapValues[s];
    }

    /**
     * Stores the new index of a vertex.
     *
     * @param key   key of the vertex.
     * @param value new index.
     */
    private void put(final long key, final int value) {
        final var s = slot(key);
        mapKeys[s] = key;
        mapValues[s] = value;
    }

    /**
     * Reads the arrays of the chunk being built.
     *
     * @param current description of the group.
     * @return built chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data is corrupted.
     */
    private DataChunk buildChunk(final Layout current) throws IOException, GeometryDataException {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setMaterial(current.material());
        if (mesh.name() != null) {
            chunk.setName(mesh.name());
        }
        readPositions(chunk);
        chunk.setIndicesData(Arrays.copyOf(newIndices, indexCount));
        if (current.perCorner()) {
            readProperties(chunk, current);
        }
        return chunk;
    }

    /**
     * Reads the positions of the chunk being built and computes its bounding box.
     *
     * @param chunk chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging is truncated.
     */
    private void readPositions(final DataChunk chunk) throws IOException, GeometryDataException {
        final var staging = model.getVertices();
        final var result = new float[vertexCount * XYZ_COMPONENTS];
        StagedGather.gather(mesh.vertexPosition(), storedPositions, vertexCount, ThreeMFStagedModel.VERTEX_BYTES,
                XYZ_COMPONENTS, staging::readFloats, result);
        StagedGather.setBounds(chunk, result);
    }

    /**
     * Reads the colors and the texture coordinates of the chunk being built, when its group has them.
     *
     * @param chunk   chunk to be updated.
     * @param current description of the group.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging is truncated or an index is out of range.
     */
    private void readProperties(final DataChunk chunk, final Layout current) throws IOException, GeometryDataException {
        var colorIndices = Arrays.copyOf(storedProperties, vertexCount);
        var textureIndices = colorIndices;
        if (current.multi() != null) {
            final var staging = current.multi().staging();
            staging.openFileAccess();
            final var entries = new int[vertexCount * ThreeMFStagedModel.MULTI_INTS];
            Arrays.fill(entries, ThreeMFModel.NO_PROPERTY);
            StagedGather.gather(0L, storedProperties, vertexCount, ThreeMFStagedModel.MULTI_BYTES,
                    ThreeMFStagedModel.MULTI_INTS,
                    (offset, count) -> staging.readInts(offset, Integer.BYTES, count), entries);
            colorIndices = new int[vertexCount];
            textureIndices = new int[vertexCount];
            for (var i = 0; i < vertexCount; i++) {
                colorIndices[i] = entries[i * ThreeMFStagedModel.MULTI_INTS + MULTI_COLOR];
                textureIndices[i] = entries[i * ThreeMFStagedModel.MULTI_INTS + MULTI_TEXTURE];
            }
        }
        if (current.colors() != null) {
            readColors(chunk, current.colors(), colorIndices);
        }
        if (current.textures() != null) {
            readTextureCoordinates(chunk, current.textures(), textureIndices);
        }
    }

    /**
     * Reads the colors of the chunk being built. Vertices without a color are opaque white.
     *
     * @param chunk   chunk to be updated.
     * @param group   group of colors.
     * @param indices index of the color of each vertex, or {@link ThreeMFModel#NO_PROPERTY}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging is truncated or an index is out of range.
     */
    private void readColors(final DataChunk chunk, final ColorGroup group, final int[] indices)
            throws IOException, GeometryDataException {
        checkRange(indices, group.count());
        final var staging = model.getColors();
        staging.openFileAccess();
        final var rgba = new short[vertexCount * RGBA_COMPONENTS];
        Arrays.fill(rgba, OPAQUE);
        StagedGather.gather(group.position(), indices, vertexCount, ThreeMFStagedModel.COLOR_BYTES, RGBA_COMPONENTS,
                staging::readBytes, rgba);

        var withAlpha = false;
        for (var i = RGB_COMPONENTS; i < rgba.length && !withAlpha; i += RGBA_COMPONENTS) {
            withAlpha = rgba[i] != OPAQUE;
        }
        if (withAlpha) {
            chunk.setColorData(rgba);
            chunk.setColorComponents(RGBA_COMPONENTS);
        } else {
            final var rgb = new short[vertexCount * RGB_COMPONENTS];
            for (var i = 0; i < vertexCount; i++) {
                System.arraycopy(rgba, i * RGBA_COMPONENTS, rgb, i * RGB_COMPONENTS, RGB_COMPONENTS);
            }
            chunk.setColorData(rgb);
            chunk.setColorComponents(RGB_COMPONENTS);
        }
    }

    /**
     * Reads the texture coordinates of the chunk being built. Vertices without them get (0, 0).
     *
     * @param chunk   chunk to be updated.
     * @param group   group of texture coordinates.
     * @param indices index of the coordinates of each vertex, or {@link ThreeMFModel#NO_PROPERTY}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staging is truncated or an index is out of range.
     */
    private void readTextureCoordinates(final DataChunk chunk, final TextureGroup group, final int[] indices)
            throws IOException, GeometryDataException {
        checkRange(indices, group.count());
        final var staging = model.getTextureCoordinates();
        staging.openFileAccess();
        final var result = new float[vertexCount * UV_COMPONENTS];
        StagedGather.gather(group.position(), indices, vertexCount, ThreeMFStagedModel.TEXTURE_COORDINATE_BYTES,
                UV_COMPONENTS,
                staging::readFloats, result);
        chunk.setTextureCoordinatesData(result);
    }

    /**
     * Checks that indices are inside a group.
     *
     * @param indices indices, where negative ones mean none.
     * @param count   number of elements of the group.
     * @throws GeometryDataException if an index is out of range.
     */
    private void checkRange(final int[] indices, final long count) throws GeometryDataException {
        for (var i = 0; i < vertexCount; i++) {
            if (indices[i] >= count) {
                throw new GeometryDataException("Property " + indices[i] + OUT_OF_RANGE);
            }
        }
    }


    /**
     * Gets the description of a group, creating it the first time.
     *
     * @param group current group.
     * @return description.
     * @throws GeometryDataException if the group refers to a missing resource.
     */
    private Layout layoutOf(final TriangleGroup group) throws GeometryDataException {
        if (layout == null) {
            layout = createLayout(group);
        }
        return layout;
    }

    /**
     * Describes a group: its material and where its properties are.
     *
     * @param group group.
     * @return description.
     * @throws GeometryDataException if the group refers to a missing resource.
     */
    private Layout createLayout(final TriangleGroup group) throws GeometryDataException {
        final var properties = model.getProperties();
        final var key = group.getProperty();
        final var property = key == null ? null : properties.get(key);
        ObjectKey baseKey = null;
        ObjectKey textureKey = null;
        ColorGroup colors = null;
        TextureGroup textures = null;
        MultiProperties multi = null;
        switch (property) {
            case null -> {
                // no property
            }
            case BaseMaterials ignored -> baseKey = key;
            case ColorGroup colorGroup -> colors = colorGroup;
            case TextureGroup textureGroup -> {
                textures = textureGroup;
                textureKey = key;
            }
            case MultiProperties m -> {
                multi = m;
                baseKey = m.baseMaterials();
                textureKey = m.textureGroup();
                textures = textureKey != null && properties.get(textureKey) instanceof TextureGroup t ? t : null;
                colors = m.colorGroup() != null && properties.get(m.colorGroup()) instanceof ColorGroup c ? c : null;
            }
            default -> throw new GeometryDataException("Triangles refer to a resource that has no properties");
        }
        final var base = baseKey == null ? null : properties.get(baseKey);
        return new Layout(materialOf(base, group.getBaseIndex(), baseKey, textureKey, textures),
                colors, textures, multi);
    }

    /**
     * Gets the material of a group, shared by all its chunks.
     *
     * @param base       base materials, or {@code null}.
     * @param baseIndex  index of the base material.
     * @param baseKey    key of the base materials, or {@code null}.
     * @param textureKey key of the group of texture coordinates, or {@code null}.
     * @param textures   group of texture coordinates, or {@code null}.
     * @return material, or {@code null} if the group has no base material or texture.
     * @throws GeometryDataException if a resource is missing or an index is out of range.
     */
    private Material materialOf(final ThreeMFStagedModel.Property base, final int baseIndex, final ObjectKey baseKey,
                                final ObjectKey textureKey, final TextureGroup textures) throws GeometryDataException {
        final var usesBase = base instanceof BaseMaterials && baseIndex >= 0;
        if (!usesBase && textures == null) {
            return null;
        }
        final var materialKey = new MaterialKey(usesBase ? baseKey : null,
                usesBase ? baseIndex : ThreeMFModel.NO_PROPERTY, textures == null ? null : textureKey);
        var material = resources.materials.get(materialKey);
        if (material == null) {
            material = new Material();
            if (usesBase) {
                applyBase(material, (BaseMaterials) base, baseIndex);
            }
            if (textures != null) {
                material.setDiffuseTextureMap(textureOf(textures));
            }
            resources.materials.put(materialKey, material);
        }
        return material;
    }

    /**
     * Sets the diffuse color and the transparency of a material.
     *
     * @param material material to be updated.
     * @param base     base materials.
     * @param index    index of the base material.
     * @throws GeometryDataException if the index is out of range.
     */
    private static void applyBase(final Material material, final BaseMaterials base, final int index)
            throws GeometryDataException {
        if (index >= base.materials().size()) {
            throw new GeometryDataException("Base material " + index + OUT_OF_RANGE);
        }
        final var color = base.materials().get(index);
        material.setDiffuseColor((short) color.red(), (short) color.green(), (short) color.blue());
        if (color.alpha() < OPAQUE) {
            material.setTransparency((short) Math.round((OPAQUE - color.alpha()) * MAX_TRANSPARENCY / OPAQUE));
        }
    }

    /**
     * Gets the texture of a group of texture coordinates, shared by all the materials that use it.
     *
     * @param textures group of texture coordinates.
     * @return texture, named as the part of its image and with the identifier given to the listener with the image.
     * @throws GeometryDataException if the texture resource is missing.
     */
    private Texture textureOf(final TextureGroup textures) throws GeometryDataException {
        final var key = textures.texture();
        var texture = resources.textures.get(key);
        if (texture == null) {
            if (!(model.getProperties().get(textures.texture()) instanceof ThreeMFStagedModel.Texture resource)) {
                throw new GeometryDataException("Missing texture resource " + textures.texture().id());
            }
            final var path = resource.resource().path();
            texture = new Texture(path, model.getImageIds().get(path));
            texture.setWrapModeU(wrapModeOf(resource.resource().tileStyleU()));
            texture.setWrapModeV(wrapModeOf(resource.resource().tileStyleV()));
            resources.textures.put(key, texture);
        }
        return texture;
    }

    /**
     * Gets the wrap mode of a tile style.
     *
     * @param tileStyle tile style: {@code wrap}, {@code mirror}, {@code clamp} or {@code none}.
     * @return wrap mode. Any other value, and {@code none}, is clamp.
     */
    private static TextureWrapMode wrapModeOf(final String tileStyle) {
        return switch (tileStyle) {
            case ThreeMFFormat.TILE_WRAP -> TextureWrapMode.REPEAT;
            case ThreeMFFormat.TILE_MIRROR -> TextureWrapMode.MIRRORED_REPEAT;
            default -> TextureWrapMode.CLAMP_TO_EDGE;
        };
    }

    /**
     * Materials and textures created for the chunks, so that chunks (also of different meshes) that use the same one
     * share the same instance.
     */
    public static final class Resources {

        /**
         * Materials by their key.
         */
        private final Map<MaterialKey, Material> materials = new HashMap<>();

        /**
         * Textures by the key of their resource.
         */
        private final Map<ObjectKey, Texture> textures = new HashMap<>();
    }

    /**
     * Description of a group of triangles.
     *
     * @param material material of the chunks, or {@code null}.
     * @param colors   group of colors, or {@code null}.
     * @param textures group of texture coordinates, or {@code null}.
     * @param multi    multiproperties that combine them, or {@code null}.
     */
    private record Layout(Material material, ColorGroup colors, TextureGroup textures, MultiProperties multi) {

        /**
         * Indicates if the property of each corner makes vertices different.
         *
         * @return true if there are colors or texture coordinates.
         */
        boolean perCorner() {
            return colors != null || textures != null;
        }
    }

    /**
     * Key of a material: its base material and its texture.
     *
     * @param baseKey    key of the base materials, or {@code null}.
     * @param baseIndex  index of the base material, or {@link ThreeMFModel#NO_PROPERTY}.
     * @param textureKey key of the group of texture coordinates, or {@code null}.
     */
    private record MaterialKey(ObjectKey baseKey, int baseIndex, ObjectKey textureKey) {
    }
}
