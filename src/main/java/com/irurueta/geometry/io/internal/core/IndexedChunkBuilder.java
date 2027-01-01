/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.AnimatableReader;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.VertexAnimationBinding;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.core.StagedMesh.PrimitiveGroup;
import com.irurueta.geometry.io.internal.core.StagedMesh.StagedArray;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Function;

/**
 * Builds the chunks of a {@link StagedMesh}, one group of primitives after another, each one with at most a maximum
 * number of vertices.
 * <p>
 * The corners of a primitive have several indices (the position, and those of the arrays that are indexed apart, such
 * as the normals or the texture coordinates of an OBJ file). A vertex of a chunk is a distinct tuple of those indices,
 * so a corner that is shared by several primitives with the same data gives one vertex, and one that has different
 * normals or colors gives several. Tuples are found in a map of primitive arrays that is reused between chunks, and
 * the elements of each array that the vertices of a chunk need are read in ascending order through windows
 * ({@link StagedGather}), so memory depends on the size of a chunk and not on the size of the mesh, and no
 * quadratic time is needed whatever the order of the vertices. Points are not shared: each one is a vertex, and its
 * chunks have no indices. An array with the slot {@link StagedMesh#CONSTANT} is not part of the tuples: every vertex
 * gets its element 0.
 * <p>
 * A {@link StagedDeformation} adds joint influences and morph targets to the vertices. They depend only on the position
 * of a vertex, whose index is already the first integer of its tuple, so they are not part of the tuple: they cannot
 * split vertices, and they follow them when they are shared, repeated or divided between chunks. The normal deltas of a
 * target are only read when the mesh has normals. With a limit of
 * joints, a chunk also ends when the joints of the next primitive do not fit in its {@link JointPalette}.
 * <p>
 * With a vertex animation, each chunk has a {@link VertexAnimationBinding} with the position of each of its vertices
 * and, if normals are animated, the element of the normals of each one. Like influences, they do not split vertices.
 *
 * @param <K> type of the key of the groups of the mesh.
 */
public final class IndexedChunkBuilder<K> {

    /**
     * Number of components of a position or a normal.
     */
    private static final int XYZ_COMPONENTS = 3;

    /**
     * Number of components of a texture coordinate.
     */
    private static final int UV_COMPONENTS = 2;

    /**
     * Number of components of a color with opacity.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Value of the table of tuples for a free slot.
     */
    private static final int EMPTY = -1;

    /**
     * Multiplier of the hash of tuples.
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B1;

    /**
     * Minimum number of slots of the table of tuples.
     */
    private static final int MIN_TABLE_LENGTH = 16;

    /**
     * Maximum number of primitives read at once from the staging of primitives.
     */
    private static final int PRIMITIVES_PER_READ = 1024;

    /**
     * Mesh whose chunks are built.
     */
    private final StagedMesh<K> mesh;

    /**
     * Gives the material of the key of a group.
     */
    private final Function<K, Material> materials;

    /**
     * Maximum number of vertices of a chunk.
     */
    private final int maxVertices;

    /**
     * Groups of primitives.
     */
    private final List<PrimitiveGroup<K>> groups;

    /**
     * Integers of a corner that make a vertex different: always the position, and the slots of the other arrays.
     */
    private final int[] slots;

    /**
     * Positions of the integers of a stored tuple.
     */
    private final int[] identity;

    /**
     * Number of primitives of all the groups.
     */
    private final long totalPrimitives;

    /**
     * Number of primitives returned so far.
     */
    private long returnedPrimitives;

    /**
     * Indicates whether the file accesses to the stagings have been opened.
     */
    private boolean opened;

    /**
     * Index of the group being returned.
     */
    private int groupIndex;

    /**
     * Index of the block of the group being returned.
     */
    private int block;

    /**
     * Primitives of the current block that have been read from the staging.
     */
    private int readInBlock;

    /**
     * Integers of the primitives read and not yet consumed.
     */
    private int[] buffer = new int[0];

    /**
     * Number of primitives of the buffer.
     */
    private int bufferCount;

    /**
     * Position of the next primitive of the buffer.
     */
    private int bufferPosition;

    /**
     * Tuples of the vertices of the chunk, {@code slots.length} integers each.
     */
    private int[] tuples;

    /**
     * Indices of the chunk.
     */
    private int[] indices;

    /**
     * Number of vertices of the chunk.
     */
    private int vertexCount;

    /**
     * Number of indices of the chunk.
     */
    private int indexCount;

    /**
     * Table of the vertices by tuple: the vertex or {@link #EMPTY}.
     */
    private int[] table;

    /**
     * What deforms the mesh, or null.
     */
    private final StagedDeformation deformation;

    /**
     * Joints of the chunk, or null if the number of joints is not limited.
     */
    private final JointPalette palette;

    /**
     * Influences read while the chunk is collected, or null if the number of joints is not limited.
     */
    private final InfluenceCache influenceCache;

    /**
     * Joints of the new vertices of a primitive, or null if the number of joints is not limited.
     */
    private final short[] primitiveJoints;

    /**
     * Weights of the new vertices of a primitive, or null if the number of joints is not limited.
     */
    private final float[] primitiveWeights;

    /**
     * Constructor.
     *
     * @param mesh        mesh to be read, whose arrays and primitives must stay available.
     * @param materials   gives the material of the key of a group, which can be {@code null}.
     * @param maxVertices maximum number of vertices of a chunk.
     * @throws GeometryDataException if the limit cannot hold a primitive of the mesh.
     */
    public IndexedChunkBuilder(final StagedMesh<K> mesh, final Function<K, Material> materials, final int maxVertices)
            throws GeometryDataException {
        this(mesh, materials, maxVertices, null, AnimatableReader.UNLIMITED_JOINTS);
    }

    /**
     * Constructor of the builder of a mesh that can be deformed.
     *
     * @param mesh        mesh to be read, whose arrays and primitives must stay available.
     * @param materials   gives the material of the key of a group, which can be {@code null}.
     * @param maxVertices maximum number of vertices of a chunk.
     * @param deformation what deforms the mesh, whose files must stay available, or {@code null}.
     * @param maxJoints   maximum number of joints of a chunk of a skinned mesh, or
     *                    {@link AnimatableReader#UNLIMITED_JOINTS}. With a limit, chunks have a joint palette.
     * @throws GeometryDataException    if the limit of vertices cannot hold a primitive of the mesh.
     * @throws IllegalArgumentException if the vertex animation animates normals and the mesh has none.
     */
    public IndexedChunkBuilder(final StagedMesh<K> mesh, final Function<K, Material> materials, final int maxVertices,
                               final StagedDeformation deformation, final int maxJoints)
            throws GeometryDataException {
        if (deformation != null && deformation.animation() != null
                && deformation.animation().getNormalFrameCount() > 0 && mesh.getNormals() == null) {
            throw new IllegalArgumentException("animated normals need a mesh with normals");
        }
        this.mesh = mesh;
        this.deformation = deformation;
        if (deformation != null && deformation.skin() != null && maxJoints != AnimatableReader.UNLIMITED_JOINTS) {
            final var influences = deformation.influences();
            palette = new JointPalette(maxJoints);
            influenceCache = new InfluenceCache(influences, mesh.getPositions().count());
            final var length = StagedMesh.PrimitiveType.TRIANGLE.getCorners() * influences.influencesPerVertex();
            primitiveJoints = new short[length];
            primitiveWeights = new float[length];
        } else {
            palette = null;
            influenceCache = null;
            primitiveJoints = null;
            primitiveWeights = null;
        }
        this.materials = materials;
        this.maxVertices = maxVertices;
        groups = mesh.getGroups();
        slots = slotsOf(mesh);
        identity = new int[slots.length];
        Arrays.setAll(identity, i -> i);

        var total = 0L;
        for (final var group : groups) {
            if (maxVertices < group.type().getCorners()) {
                throw new GeometryDataException("The limit of vertices cannot hold a primitive");
            }
            for (final var count : group.counts()) {
                total += count;
            }
        }
        totalPrimitives = total;
        final var capacity = ChunkArrays.initialCapacity(maxVertices);
        tuples = new int[capacity * slots.length];
        indices = new int[capacity];
        table = new int[MIN_TABLE_LENGTH];
    }

    /**
     * Indicates whether there are more chunks.
     *
     * @return true if there are more chunks.
     */
    public boolean hasNext() {
        while (groupIndex < groups.size() && groupIsEmpty(groups.get(groupIndex))) {
            nextGroup();
        }
        return groupIndex < groups.size();
    }

    /**
     * Gets the number of primitives of the mesh.
     *
     * @return number of primitives.
     */
    public long getTotalPrimitives() {
        return totalPrimitives;
    }

    /**
     * Gets the number of primitives that are in the chunks that have been returned.
     *
     * @return number of primitives.
     */
    public long getReturnedPrimitives() {
        return returnedPrimitives;
    }

    /**
     * Builds the next chunk.
     *
     * @return chunk, with its type, name, material, positions, indices (but for points), normals, texture
     * coordinates, second texture coordinates, colors (bytes, or floats, which have 4 components if there are
     * opacities), attributes and bounds, and those of the deformation: skin, joints, weights, joint palette, morph
     * targets and vertex animation.
     * @throws NoSuchElementException if there are no more chunks.
     * @throws IOException            if an I/O error occurs.
     * @throws GeometryDataException  if the staged data cannot be read, or the limit of joints cannot hold a
     *                                primitive.
     */
    public DataChunk next() throws IOException, GeometryDataException {
        if (!hasNext()) {
            throw new NoSuchElementException();
        }
        open();
        final var group = groups.get(groupIndex);
        final var corners = group.type().getCorners();
        final var points = group.type() == StagedMesh.PrimitiveType.POINT;

        vertexCount = 0;
        indexCount = 0;
        Arrays.fill(table, EMPTY);
        if (palette != null) {
            palette.clear();
        }
        final var primitive = new int[corners * mesh.getCornerInts()];
        var added = 0;
        while (peek(primitive) && add(primitive, corners, points)) {
            bufferPosition++;
            added++;
        }
        if (added == 0) {
            throw new GeometryDataException("The limit of joints cannot hold a primitive");
        }
        returnedPrimitives += added;
        final var chunk = buildChunk(group, points);
        if (!hasMore()) {
            nextGroup();
        }
        return chunk;
    }

    /**
     * Gets the integers of a corner that make vertices different.
     *
     * @param mesh mesh.
     * @return offsets inside a corner, in ascending order, the first one being 0.
     */
    private static int[] slotsOf(final StagedMesh<?> mesh) {
        final var used = new boolean[mesh.getCornerInts()];
        used[StagedMesh.BY_VERTEX] = true;
        for (final var array : allArrays(mesh)) {
            if (array.slot() != StagedMesh.CONSTANT) {
                used[array.slot()] = true;
            }
        }
        var count = 0;
        for (final var slot : used) {
            if (slot) {
                count++;
            }
        }
        final var result = new int[count];
        var next = 0;
        for (var i = 0; i < used.length; i++) {
            if (used[i]) {
                result[next++] = i;
            }
        }
        return result;
    }

    /**
     * Gets all the arrays of a mesh.
     *
     * @param mesh mesh.
     * @return arrays.
     */
    private static List<StagedArray> allArrays(final StagedMesh<?> mesh) {
        final var result = new ArrayList<StagedArray>();
        for (final var array : new StagedArray[]{mesh.getNormals(), mesh.getTextureCoordinates(),
                mesh.getColors(), mesh.getFloatColors(), mesh.getOpacities(), mesh.getSecondTextureCoordinates()}) {
            if (array != null) {
                result.add(array);
            }
        }
        result.addAll(mesh.getAttributes());
        return result;
    }

    /**
     * Indicates whether a group has no primitives.
     *
     * @param group group.
     * @return true if it is empty.
     */
    private static boolean groupIsEmpty(final PrimitiveGroup<?> group) {
        for (final var count : group.counts()) {
            if (count > 0) {
                return false;
            }
        }
        return true;
    }

    /**
     * Opens the file accesses to the stagings, once.
     *
     * @throws IOException if a file cannot be opened.
     */
    private void open() throws IOException {
        if (opened) {
            return;
        }
        mesh.getPrimitives().openFileAccess();
        mesh.getPositions().staging().openFileAccess();
        for (final var array : allArrays(mesh)) {
            array.staging().openFileAccess();
        }
        if (deformation != null) {
            openDeformation();
        }
        opened = true;
    }

    /**
     * Opens the file accesses to the stagings of the deformation.
     *
     * @throws IOException if a file cannot be opened.
     */
    private void openDeformation() throws IOException {
        final var influences = deformation.influences();
        if (influences != null) {
            influences.joints().openFileAccess();
            influences.weights().openFileAccess();
        }
        for (final var target : deformation.targets()) {
            target.positions().staging().openFileAccess();
            if (mesh.getNormals() != null && target.normals() != null) {
                target.normals().staging().openFileAccess();
            }
        }
    }

    /**
     * Moves to the next group.
     */
    private void nextGroup() {
        groupIndex++;
        block = 0;
        readInBlock = 0;
        bufferCount = 0;
        bufferPosition = 0;
    }

    /**
     * Reads more primitives if the buffer is exhausted.
     *
     * @return true if there is a primitive in the buffer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private boolean hasMore() throws IOException, GeometryDataException {
        if (bufferPosition < bufferCount) {
            return true;
        }
        final var group = groups.get(groupIndex);
        while (block < group.counts().length && readInBlock >= group.counts()[block]) {
            block++;
            readInBlock = 0;
        }
        if (block >= group.counts().length) {
            return false;
        }
        final var primitiveInts = group.type().getCorners() * mesh.getCornerInts();
        final var count = Math.min(PRIMITIVES_PER_READ, group.counts()[block] - readInBlock);
        final var offset = group.positions()[block] + (long) readInBlock * primitiveInts * Integer.BYTES;
        buffer = mesh.getPrimitives().readInts(offset, Integer.BYTES, count * primitiveInts);
        bufferCount = count;
        bufferPosition = 0;
        readInBlock += count;
        return true;
    }

    /**
     * Copies the next primitive without consuming it.
     *
     * @param primitive destination.
     * @return false if there are no more primitives in the group.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private boolean peek(final int[] primitive) throws IOException, GeometryDataException {
        if (!hasMore()) {
            return false;
        }
        System.arraycopy(buffer, bufferPosition * primitive.length, primitive, 0, primitive.length);
        return true;
    }

    /**
     * Adds a primitive to the chunk.
     *
     * @param primitive integers of the corners.
     * @param corners   number of corners.
     * @param points    true if corners are never shared.
     * @return false if the chunk is full.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk cannot grow or the influences cannot be read.
     */
    private boolean add(final int[] primitive, final int corners, final boolean points)
            throws IOException, GeometryDataException {
        final var cornerInts = mesh.getCornerInts();
        var needed = 0;
        if (points) {
            needed = 1;
        } else {
            for (var c = 0; c < corners; c++) {
                if (find(primitive, c * cornerInts) < 0 && !repeated(primitive, c)) {
                    needed++;
                }
            }
        }
        if (vertexCount + needed > maxVertices || indexCount + corners > ChunkArrays.MAX_ARRAY_LENGTH) {
            return false;
        }
        // joints are checked last: a palette only undoes an addition that does not fit
        if (palette != null && !addJoints(primitive, corners, points)) {
            return false;
        }
        ensureCapacity(corners);
        for (var c = 0; c < corners; c++) {
            final var vertex = points ? addVertex(primitive, c * cornerInts) : vertexOf(primitive, c * cornerInts);
            if (!points) {
                indices[indexCount++] = vertex;
            }
        }
        return true;
    }

    /**
     * Adds to the palette the joints of the vertices that a primitive adds to the chunk.
     *
     * @param primitive integers of the corners.
     * @param corners   number of corners.
     * @param points    true if corners are never shared.
     * @return false if they do not fit, in which case the palette does not change.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the influences cannot be read.
     */
    private boolean addJoints(final int[] primitive, final int corners, final boolean points)
            throws IOException, GeometryDataException {
        final var cornerInts = mesh.getCornerInts();
        final var influences = deformation.influences().influencesPerVertex();
        var count = 0;
        for (var c = 0; c < corners; c++) {
            if (points || find(primitive, c * cornerInts) < 0 && !repeated(primitive, c)) {
                influenceCache.copy(primitive[c * cornerInts + StagedMesh.BY_VERTEX], primitiveJoints,
                        primitiveWeights, count);
                count += influences;
            }
        }
        return palette.add(primitiveJoints, primitiveWeights, 0, count);
    }

    /**
     * Gets the vertex of a corner, adding it if it is new.
     *
     * @param primitive integers of the corners.
     * @param offset    position of the corner.
     * @return vertex.
     * @throws GeometryDataException if the chunk cannot grow.
     */
    private int vertexOf(final int[] primitive, final int offset) throws GeometryDataException {
        final var found = find(primitive, offset);
        return found >= 0 ? found : addVertex(primitive, offset);
    }

    /**
     * Indicates whether a corner repeats the tuple of a previous corner of the same primitive.
     *
     * @param primitive integers of the corners.
     * @param corner    number of the corner.
     * @return true if repeated.
     */
    private boolean repeated(final int[] primitive, final int corner) {
        final var cornerInts = mesh.getCornerInts();
        for (var previous = 0; previous < corner; previous++) {
            var equal = true;
            for (var s = 0; s < slots.length && equal; s++) {
                equal = primitive[previous * cornerInts + slots[s]] == primitive[corner * cornerInts + slots[s]];
            }
            if (equal) {
                return true;
            }
        }
        return false;
    }

    /**
     * Finds the vertex of the tuple of a corner.
     *
     * @param primitive integers of the corners.
     * @param offset    position of the corner.
     * @return vertex, or {@link #EMPTY}.
     */
    private int find(final int[] primitive, final int offset) {
        var slot = hash(primitive, offset, slots) & (table.length - 1);
        while (table[slot] != EMPTY) {
            if (matches(table[slot], primitive, offset)) {
                return table[slot];
            }
            slot = (slot + 1) & (table.length - 1);
        }
        return EMPTY;
    }

    /**
     * Indicates whether the tuple of a vertex is the one of a corner.
     *
     * @param vertex    vertex.
     * @param primitive integers of the corners.
     * @param offset    position of the corner.
     * @return true if equal.
     */
    private boolean matches(final int vertex, final int[] primitive, final int offset) {
        for (var s = 0; s < slots.length; s++) {
            if (tuples[vertex * slots.length + s] != primitive[offset + slots[s]]) {
                return false;
            }
        }
        return true;
    }

    /**
     * Computes the hash of a tuple.
     *
     * @param data   array that holds the tuple.
     * @param offset position of the tuple.
     * @param map    position of each integer of the tuple relative to the offset.
     * @return hash.
     */
    private static int hash(final int[] data, final int offset, final int[] map) {
        var result = 0;
        for (final var position : map) {
            result = (result + data[offset + position]) * HASH_MULTIPLIER;
            result ^= result >>> (Integer.SIZE / 2);
        }
        return result;
    }

    /**
     * Adds a vertex.
     *
     * @param primitive integers of the corners.
     * @param offset    position of the corner.
     * @return new vertex.
     * @throws GeometryDataException if the chunk cannot grow.
     */
    private int addVertex(final int[] primitive, final int offset) throws GeometryDataException {
        if ((vertexCount + 1L) * slots.length > tuples.length) {
            final var capacity = ChunkArrays.grow(tuples.length / slots.length, vertexCount + 1L, maxVertices);
            tuples = Arrays.copyOf(tuples, capacity * slots.length);
        }
        final var vertex = vertexCount++;
        for (var s = 0; s < slots.length; s++) {
            tuples[vertex * slots.length + s] = primitive[offset + slots[s]];
        }
        if ((long) vertexCount * 2 > table.length) {
            rebuildTable();
        } else {
            insert(vertex);
        }
        return vertex;
    }

    /**
     * Doubles the table and inserts all the vertices.
     */
    private void rebuildTable() {
        table = new int[table.length * 2];
        Arrays.fill(table, EMPTY);
        for (var v = 0; v < vertexCount; v++) {
            insert(v);
        }
    }

    /**
     * Inserts a vertex in the table.
     *
     * @param vertex vertex.
     */
    private void insert(final int vertex) {
        var slot = hash(tuples, vertex * slots.length, identity) & (table.length - 1);
        while (table[slot] != EMPTY) {
            slot = (slot + 1) & (table.length - 1);
        }
        table[slot] = vertex;
    }

    /**
     * Makes room for the indices of a primitive.
     *
     * @param extra number of indices to add.
     * @throws GeometryDataException if the array cannot grow.
     */
    private void ensureCapacity(final int extra) throws GeometryDataException {
        if (indexCount + extra > indices.length) {
            final var capacity = ChunkArrays.grow(indices.length, indexCount + (long) extra,
                    ChunkArrays.MAX_ARRAY_LENGTH);
            indices = Arrays.copyOf(indices, capacity);
        }
    }

    /**
     * Gets the index, among the integers of a vertex, of the one that an array uses.
     *
     * @param array array.
     * @return position among the slots.
     */
    private int slotIndexOf(final StagedArray array) {
        return Arrays.binarySearch(slots, array.slot());
    }

    /**
     * Gets the element of an array that each vertex of the chunk uses.
     *
     * @param array array.
     * @return element for each vertex.
     */
    private int[] elementsOf(final StagedArray array) {
        final var result = new int[vertexCount];
        if (array.slot() == StagedMesh.CONSTANT) {
            return result;
        }
        final var index = slotIndexOf(array);
        for (var v = 0; v < vertexCount; v++) {
            result[v] = tuples[v * slots.length + index];
        }
        return result;
    }

    /**
     * Builds a chunk with the vertices and indices that have been collected.
     *
     * @param group  group of the chunk.
     * @param points true if the chunk is made of points.
     * @return chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the staged data cannot be read.
     */
    private DataChunk buildChunk(final PrimitiveGroup<K> group, final boolean points)
            throws IOException, GeometryDataException {
        final var chunk = new DataChunk();
        final var type = switch (group.type()) {
            case POINT -> PrimitiveType.POINTS;
            case LINE -> PrimitiveType.LINES;
            case TRIANGLE -> PrimitiveType.TRIANGLES;
        };
        chunk.setPrimitiveType(type);
        final var material = materials != null ? materials.apply(group.key()) : null;
        if (material != null) {
            chunk.setMaterial(material);
        }
        if (mesh.getName() != null) {
            chunk.setName(mesh.getName());
        }
        readPositions(chunk);
        if (!points) {
            chunk.setIndicesData(Arrays.copyOf(indices, indexCount));
        }
        final var normals = mesh.getNormals();
        if (normals != null) {
            chunk.setNormalsData(readFloats(normals, XYZ_COMPONENTS));
        }
        final var textureCoordinates = mesh.getTextureCoordinates();
        if (textureCoordinates != null) {
            chunk.setTextureCoordinatesData(readFloats(textureCoordinates, UV_COMPONENTS));
        }
        final var colors = mesh.getColors();
        if (colors != null) {
            final var result = new short[vertexCount * colors.components()];
            StagedGather.gather(colors.offset(), elementsOf(colors), vertexCount, colors.components(),
                    colors.components(), colors.staging()::readBytes, result);
            chunk.setColorComponents(colors.components());
            chunk.setColorData(result);
        }
        final var secondTextureCoordinates = mesh.getSecondTextureCoordinates();
        if (secondTextureCoordinates != null) {
            chunk.setSecondTextureCoordinatesData(readFloats(secondTextureCoordinates, UV_COMPONENTS));
        }
        readFloatColors(chunk);
        for (final var attribute : mesh.getAttributes()) {
            chunk.addVertexAttribute(new VertexAttribute(attribute.name(), attribute.components(),
                    readFloats(attribute, attribute.components())));
        }
        if (deformation != null) {
            readDeformation(chunk);
            bindVertexAnimation(chunk);
        }
        return chunk;
    }

    /**
     * Sets the float colors of a chunk: the stored colors, with 3 components, or, if there are opacities, 4
     * components with the stored colors (white if there are none) and the opacity.
     *
     * @param chunk chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private void readFloatColors(final DataChunk chunk) throws IOException, GeometryDataException {
        final var floatColors = mesh.getFloatColors();
        final var opacities = mesh.getOpacities();
        if (floatColors == null && opacities == null) {
            return;
        }
        final var colors = floatColors != null ? readFloats(floatColors, XYZ_COMPONENTS) : null;
        if (opacities == null) {
            chunk.setColorComponents(XYZ_COMPONENTS);
            chunk.setFloatColorData(colors);
            return;
        }
        final var alphas = readFloats(opacities, 1);
        final var result = new float[vertexCount * RGBA_COMPONENTS];
        Arrays.fill(result, 1.0f);
        for (var v = 0; v < vertexCount; v++) {
            if (colors != null) {
                System.arraycopy(colors, v * XYZ_COMPONENTS, result, v * RGBA_COMPONENTS, XYZ_COMPONENTS);
            }
            result[v * RGBA_COMPONENTS + XYZ_COMPONENTS] = alphas[v];
        }
        chunk.setColorComponents(RGBA_COMPONENTS);
        chunk.setFloatColorData(result);
    }

    /**
     * Sets the joint influences and the morph targets of the vertices of a chunk.
     *
     * @param chunk chunk that already has its positions.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private void readDeformation(final DataChunk chunk) throws IOException, GeometryDataException {
        final var elements = elementsOf(mesh.getPositions());
        if (deformation.skin() != null) {
            readInfluences(chunk, elements);
        }
        final var targets = deformation.targets();
        if (targets.isEmpty()) {
            return;
        }
        final var base = chunk.getVerticesCoordinatesData();
        final var result = new ArrayList<MorphTarget>(targets.size());
        for (final var target : targets) {
            final var deltas = readFloats(target.positions(), elements, XYZ_COMPONENTS);
            if (!target.relative()) {
                for (var i = 0; i < deltas.length; i++) {
                    deltas[i] -= base[i];
                }
            }
            final var normalDeltas = mesh.getNormals() != null && target.normals() != null
                    ? readFloats(target.normals(), elements, XYZ_COMPONENTS) : null;
            result.add(new MorphTarget(target.name(), target.defaultWeight(), deltas, normalDeltas));
        }
        chunk.setMorphTargets(result);
    }

    /**
     * Links the vertices of a chunk to the vertex animation, if there is one.
     *
     * @param chunk chunk.
     */
    private void bindVertexAnimation(final DataChunk chunk) {
        final var animation = deformation.animation();
        if (animation == null) {
            return;
        }
        final var positionElements = animation.getPositionFrameCount() > 0
                ? elementsOf(mesh.getPositions()) : null;
        final var normalElements = animation.getNormalFrameCount() > 0 ? elementsOf(mesh.getNormals()) : null;
        chunk.setVertexAnimation(new VertexAnimationBinding(animation, positionElements, normalElements));
    }

    /**
     * Sets the skin, joints, weights and, with a limit of joints, the joint palette of a chunk.
     *
     * @param chunk    chunk.
     * @param elements position of each vertex.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private void readInfluences(final DataChunk chunk, final int[] elements)
            throws IOException, GeometryDataException {
        final var influences = deformation.influences();
        final var perVertex = influences.influencesPerVertex();
        final var joints = new short[vertexCount * perVertex];
        final var jointStaging = influences.joints();
        StagedGather.gather(0L, elements, vertexCount, perVertex * Short.BYTES, perVertex,
                (offset, count) -> StagedGather.readShorts(jointStaging, offset, count), joints);
        final var weights = new float[vertexCount * perVertex];
        StagedGather.gather(0L, elements, vertexCount, perVertex * Float.BYTES, perVertex,
                influences.weights()::readFloats, weights);
        if (palette != null) {
            palette.remap(joints, weights);
            chunk.setJointPalette(palette.toArray());
        }
        chunk.setSkin(deformation.skin());
        chunk.setInfluencesPerVertex(perVertex);
        chunk.setJointIndicesData(joints);
        chunk.setJointWeightsData(weights);
    }

    /**
     * Reads the floats of the elements of an array that the vertices of the chunk use.
     *
     * @param array      array.
     * @param components number of floats of each element.
     * @return values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private float[] readFloats(final StagedArray array, final int components)
            throws IOException, GeometryDataException {
        return readFloats(array, elementsOf(array), components);
    }

    /**
     * Reads the floats of some elements of an array, one element for each vertex of the chunk.
     *
     * @param array      array.
     * @param elements   element of each vertex.
     * @param components number of floats of each element.
     * @return values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private float[] readFloats(final StagedArray array, final int[] elements, final int components)
            throws IOException, GeometryDataException {
        final var result = new float[vertexCount * components];
        StagedGather.gather(array.offset(), elements, vertexCount, components * Float.BYTES, components,
                array.staging()::readFloats, result);
        return result;
    }

    /**
     * Reads the positions of the vertices and sets them with their bounds.
     *
     * @param chunk chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data cannot be read.
     */
    private void readPositions(final DataChunk chunk) throws IOException, GeometryDataException {
        final var positions = mesh.getPositions();
        final var elements = new int[vertexCount];
        for (var v = 0; v < vertexCount; v++) {
            elements[v] = tuples[v * slots.length];
        }
        final var result = new float[vertexCount * XYZ_COMPONENTS];
        StagedGather.gather(positions.offset(), elements, vertexCount, XYZ_COMPONENTS * Float.BYTES, XYZ_COMPONENTS,
                positions.staging()::readFloats, result);
        StagedGather.setBounds(chunk, result);
    }
}
