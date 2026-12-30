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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.ProjectiveTransformation3D;
import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Material;
import com.irurueta.geometry.io.MorphTarget;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.VertexAttribute;
import com.irurueta.geometry.io.internal.binary.BinaryV3Decoder;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Splits a chunk stored in a binary file (version 2 or 3) into several chunks
 * having no more vertices than a limit.
 * <p>
 * The stored chunk is described by the position of each of its arrays in the
 * file, so there is one implementation for both versions. Memory is bounded by
 * the limit and not by the size of the stored chunk: indices are read through
 * a reusable 64 KB buffer and, for each resulting chunk, only the attributes of
 * its vertices are read, through windows of the same buffer placed at
 * {@code array offset + index * element size}. Vertices are read in ascending
 * order of their stored index, so runs of close vertices cost one read per
 * window and not one per value. A window ends where the next vertex is far, so
 * the bytes read depend on the vertices of the resulting chunk and not on the
 * size of the stored one, even when triangles refer to vertices in any order.
 * <p>
 * Optionally, the joints that each resulting chunk uses can be limited too
 * ({@link #setMaxJoints(int)}): a chunk then ends before the first primitive
 * whose joints do not fit in its joint palette, and its joint indices are
 * positions in that palette. To know the joints of a primitive before taking
 * it, the influences of its vertices are read through a small cache of their
 * own, because the reusable buffer holds the indices at that moment. A palette
 * only holds the joints with a weight over 0, and its memory does not depend on
 * the number of vertices of the stored chunk.
 * <p>
 * A local implementation is needed because the geometry library has no
 * equivalent for splitting meshes stored in a file, and because this class
 * works with primitive data that is never held entirely in the heap.
 */
public final class ChunkSplitter {

    /**
     * Number of indices of a triangle.
     */
    public static final int TRIANGLE_SIZE = 3;

    /**
     * Number of coordinates of a vertex.
     */
    private static final int XYZ_COMPONENTS = 3;

    /**
     * Number of components of a color with opacity.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Value of an empty slot of the map of vertices.
     */
    private static final int EMPTY = -1;

    /**
     * Maximum number of unused bytes between two vertices that are read in the
     * same window. Reading them is cheaper than starting another window.
     */
    private static final int MAX_WINDOW_GAP = 1024;

    /**
     * Multiplier used to spread the keys of the map of vertices.
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B1;

    /**
     * Number of bits of an integer.
     */
    private static final int INT_BITS = Integer.SIZE;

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
     * Mask to obtain an unsigned byte.
     */
    private static final int UNSIGNED_BYTE_MASK = 0xff;

    /**
     * Mask to obtain an unsigned short.
     */
    private static final int UNSIGNED_SHORT_MASK = 0xffff;

    /**
     * Number of vertices of the average chunk that the initial capacity of the
     * map of vertices is able to hold, as a multiple of the vertices.
     */
    private static final int MAP_LOAD_FACTOR_INVERSE = 2;

    /**
     * Number of consecutive vertices whose influences are read together when the joints are limited. Only the last
     * block is kept: it is large enough for primitives that refer to close vertices not to cost a read for each
     * vertex, and small enough for primitives that refer to vertices in any order not to read much more than they
     * need (768 bytes for a block of 4 influences per vertex).
     */
    private static final int INFLUENCE_BLOCK = 32;

    /**
     * File access to the file.
     */
    private final AbstractFileAccess fileAccess;

    /**
     * Stored chunk to be split.
     */
    private final StoredChunk stored;

    /**
     * Maximum number of vertices of the resulting chunks.
     */
    private final int maxVertices;

    /**
     * Reusable buffer to read from the file.
     */
    private final byte[] buffer = new byte[BinaryV3Decoder.BUFFER_SIZE];

    /**
     * View of the buffer, in the byte order of the file.
     */
    private final ByteBuffer byteBuffer;

    /**
     * Number of vertices of each primitive of the stored chunk.
     */
    private final int primitiveSize;

    /**
     * Number of indices (or vertices without indices) of the stored chunk.
     */
    private final long total;

    /**
     * Indicates that the stored chunk has indices.
     */
    private final boolean indexed;

    /**
     * Position (in indices or vertices) of the next element to be taken.
     */
    private long nextPosition;

    /**
     * Opacities of the vertices, which are returned as the fourth component of the float colors, or null.
     */
    private StoredArray opacities;

    /**
     * Indices of the joints that influence the vertices, or null.
     */
    private StoredArray joints;

    /**
     * Weights of the joints that influence the vertices, or null if there are no joints.
     */
    private StoredArray weights;

    /**
     * Stored joint palette, whose values are joints of the skin, or null if the stored joint indices are joints of
     * the skin.
     */
    private int[] storedPalette;

    /**
     * Number of influences per vertex of the resulting chunks, or 0 to keep the stored one.
     */
    private int influencesPerVertex;

    /**
     * Morph targets of the vertices, never null.
     */
    private List<StoredMorphTarget> morphTargets = List.of();

    /**
     * Joint palette of the chunk being built, or null if the joints are not limited.
     */
    private JointPalette palette;

    /**
     * Cache of the influences read while taking primitives, or null if it has not been needed.
     */
    private InfluenceCache influenceCache;

    /**
     * Stored index of each vertex of the chunk being built.
     */
    private long[] sortedVertices;

    /**
     * Stored index of each vertex of the chunk being built, in the order of
     * their first use.
     */
    private int[] storedVertices;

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
     * Keys (stored vertices) of the map from stored to new vertices.
     */
    private int[] mapKeys;

    /**
     * Values (new vertices) of the map from stored to new vertices.
     */
    private int[] mapValues;

    /**
     * Shift used to obtain the slot of a key of the map.
     */
    private int mapShift;

    /**
     * File position of the start of the window of the buffer.
     */
    private long windowStart;

    /**
     * File position of the end of the window of the buffer.
     */
    private long windowEnd;

    /**
     * Constructor.
     *
     * @param fileAccess  file access to the file.
     * @param stored      stored chunk to be split.
     * @param maxVertices maximum number of vertices of the resulting chunks.
     * @throws GeometryDataException if the stored chunk has no positions, the number
     *                         of indices is not a multiple of the size of the
     *                         primitive, or a chunk of triangles cannot hold
     *                         a single triangle.
     */
    public ChunkSplitter(final AbstractFileAccess fileAccess, final StoredChunk stored, final int maxVertices)
            throws GeometryDataException {
        this.fileAccess = fileAccess;
        this.stored = stored;
        this.maxVertices = maxVertices;
        primitiveSize = stored.primitiveType().verticesPerPrimitive();
        byteBuffer = ByteBuffer.wrap(buffer).order(stored.order());
        indexed = stored.indices() != null && stored.indexCount() > 0;

        if (stored.positions() == null) {
            throw new GeometryDataException("Chunk without positions cannot be split");
        }
        if (indexed) {
            if (stored.indexCount() % primitiveSize != 0) {
                throw new GeometryDataException("Number of indices is not a multiple of the primitive size");
            }
            total = stored.indexCount();
        } else {
            total = stored.vertexCount();
        }
        if (maxVertices < primitiveSize) {
            throw new GeometryDataException("The limit of vertices cannot hold a primitive");
        }

        final var capacity = ChunkArrays.initialCapacity(maxVertices);
        storedVertices = new int[capacity];
        sortedVertices = new long[capacity];
        newIndices = new int[capacity];
        resetMap(capacity);
    }

    /**
     * Sets the opacities of the vertices, stored apart from the colors (as USD does). The chunks have float colors
     * with 4 components: the stored colors (white if there are none) and the opacity.
     *
     * @param newOpacities array of floats with one component.
     */
    public void setOpacities(final StoredArray newOpacities) {
        opacities = newOpacities;
    }

    /**
     * Sets the joints that influence the vertices and their weights. The chunks have as many influences per vertex as
     * the number of components of these arrays, which must be the same in both.
     *
     * @param newJoints  array of unsigned shorts with the indices of the joints.
     * @param newWeights array of floats with the weights of the joints.
     */
    public void setInfluences(final StoredArray newJoints, final StoredArray newWeights) {
        joints = newJoints;
        weights = newWeights;
        influenceCache = null;
    }

    /**
     * Sets the joint palette stored with the chunk, when the stored joint indices are positions in it instead of
     * joints of the skin. They are resolved to joints of the skin (a place whose weight is not over 0 gets joint 0)
     * before anything else, so the palette of a resulting chunk, if joints are limited, is computed again. It only has
     * an effect if the influences are set ({@link #setInfluences(StoredArray, StoredArray)}).
     *
     * @param newStoredPalette joints of the skin, kept by reference, or null if there is no stored palette.
     */
    public void setStoredPalette(final int[] newStoredPalette) {
        storedPalette = newStoredPalette;
        influenceCache = null;
    }

    /**
     * Sets the number of influences per vertex of the resulting chunks. If the stored chunk has a different number,
     * influences are selected or padded with {@link InfluenceSelector}, before the palettes of the resulting chunks
     * are computed; otherwise weights do not change. By default the stored number is kept. It only has an effect if
     * the influences are set ({@link #setInfluences(StoredArray, StoredArray)}).
     *
     * @param newInfluencesPerVertex number of influences per vertex.
     * @throws IllegalArgumentException if the number is less than 1.
     */
    public void setInfluencesPerVertex(final int newInfluencesPerVertex) {
        if (newInfluencesPerVertex < 1) {
            throw new IllegalArgumentException("influences per vertex must be at least 1");
        }
        influencesPerVertex = newInfluencesPerVertex;
        influenceCache = null;
    }

    /**
     * Sets the maximum number of joints of the resulting chunks. It only has an effect if the influences are set
     * ({@link #setInfluences(StoredArray, StoredArray)}): each chunk then has a joint palette no longer than the
     * limit, and its joint indices are positions in it.
     *
     * @param newMaxJoints maximum number of joints of a chunk.
     * @throws IllegalArgumentException if the maximum is less than 1.
     */
    public void setMaxJoints(final int newMaxJoints) {
        palette = new JointPalette(newMaxJoints);
    }

    /**
     * Sets the morph targets of the vertices, in the order of the weights of the node. Each chunk has the deltas of
     * its vertices for every target, so its size grows with its number of vertices times the number of targets.
     *
     * @param newMorphTargets morph targets, or null for none.
     * @throws NullPointerException if the list has a null element.
     */
    public void setMorphTargets(final List<StoredMorphTarget> newMorphTargets) {
        morphTargets = newMorphTargets == null ? List.of() : List.copyOf(newMorphTargets);
    }

    /**
     * Indicates if there are more chunks.
     *
     * @return true if there are more chunks, false otherwise.
     */
    public boolean hasNext() {
        return nextPosition < total;
    }

    /**
     * Gets the part of the stored chunk that has already been returned.
     *
     * @return value between 0 and 1.
     */
    public double getProgress() {
        return (double) nextPosition / total;
    }

    /**
     * Builds the next chunk.
     *
     * @return next chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is corrupted, a joint index is out of the stored palette or a
     *                               primitive needs more joints than the limit.
     */
    public DataChunk next() throws IOException, GeometryDataException {
        if (limitsJoints()) {
            if (influenceCache == null) {
                influenceCache = new InfluenceCache();
            }
            palette.clear();
        }
        if (indexed) {
            takeTriangles();
        } else {
            takeRange();
        }
        return buildChunk();
    }

    /**
     * Takes the next consecutive range of vertices of a chunk without indices,
     * made of whole primitives.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is too large or a primitive needs more joints than the limit.
     */
    private void takeRange() throws IOException, GeometryDataException {
        var count = (int) Math.min(maxVertices - maxVertices % primitiveSize,
                total - nextPosition);
        if (limitsJoints()) {
            count = verticesWithinPalette(count);
        }
        ensureVertexCapacity(count);
        for (var i = 0; i < count; i++) {
            storedVertices[i] = (int) (nextPosition + i);
        }
        vertexCount = count;
        indexCount = 0;
        nextPosition += count;
    }

    /**
     * Adds to the palette the joints of the next primitives of a chunk without indices, while they fit.
     *
     * @param limit maximum number of vertices to be taken.
     * @return number of vertices of the primitives whose joints fit.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the first primitive needs more joints than the limit.
     */
    private int verticesWithinPalette(final int limit) throws IOException, GeometryDataException {
        var accepted = 0;
        while (accepted < limit) {
            final var size = Math.min(primitiveSize, limit - accepted);
            influenceCache.startPrimitive();
            for (var k = 0; k < size; k++) {
                influenceCache.gather((int) (nextPosition + accepted + k));
            }
            if (!influenceCache.addToPalette()) {
                break;
            }
            accepted += size;
        }
        if (accepted == 0 && limit > 0) {
            throw tooManyJoints();
        }
        return accepted;
    }

    /**
     * Takes the next whole primitives in order, while their new vertices and joints fit.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range or a primitive needs more joints than the limit.
     */
    private void takeTriangles() throws IOException, GeometryDataException {
        final var indices = stored.indices();
        final var size = indices.componentSize();
        final var primitivesPerBlock = BinaryV3Decoder.BUFFER_SIZE / size / primitiveSize;
        final var group = new int[primitiveSize];

        vertexCount = 0;
        indexCount = 0;
        clearMap();
        var full = false;
        while (nextPosition < total && !full) {
            final var primitives = (int) Math.min(primitivesPerBlock, (total - nextPosition) / primitiveSize);
            final var elements = primitives * primitiveSize;
            fileAccess.seek(indices.offset() + nextPosition * size);
            readFully(buffer, elements * size);

            for (var p = 0; p < primitives && !full; p++) {
                for (var k = 0; k < primitiveSize; k++) {
                    group[k] = indexAt(p * primitiveSize + k, size);
                }
                full = !addPrimitive(group);
                if (!full) {
                    nextPosition += primitiveSize;
                }
            }
        }
        // a primitive always fits by its vertices in an empty chunk, so only its joints can leave the chunk empty
        if (full && indexCount == 0) {
            throw tooManyJoints();
        }
    }

    /**
     * Adds a primitive to the chunk being built, if it fits.
     *
     * @param group stored indices of the primitive.
     * @return true if the primitive has been added, false if it does not fit.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if an index is out of range.
     */
    private boolean addPrimitive(final int[] group) throws IOException, GeometryDataException {
        var needed = 0;
        for (var k = 0; k < group.length; k++) {
            if (group[k] < 0 || group[k] >= stored.vertexCount()) {
                throw new GeometryDataException("Index " + group[k] + " out of range");
            }
            if (lookup(group[k]) == EMPTY && !isRepeated(group, k)) {
                needed++;
            }
        }
        if (vertexCount + needed > maxVertices || indexCount + group.length > ChunkArrays.MAX_ARRAY_LENGTH) {
            return false;
        }
        if (limitsJoints() && !addJoints(group)) {
            return false;
        }

        ensureIndexCapacity(indexCount + group.length);
        for (final var index : group) {
            var newIndex = lookup(index);
            if (newIndex == EMPTY) {
                newIndex = addVertex(index);
            }
            newIndices[indexCount++] = newIndex;
        }
        return true;
    }

    /**
     * Adds to the palette the joints of the vertices of a primitive that are not in the chunk being built yet. It
     * must be called before adding those vertices.
     *
     * @param group stored indices of the primitive, which must be in range.
     * @return true if the joints have been added, false if they do not fit.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private boolean addJoints(final int[] group) throws IOException, GeometryDataException {
        influenceCache.startPrimitive();
        for (var k = 0; k < group.length; k++) {
            if (lookup(group[k]) == EMPTY && !isRepeated(group, k)) {
                influenceCache.gather(group[k]);
            }
        }
        return influenceCache.addToPalette();
    }

    /**
     * Indicates if the joints of the resulting chunks are limited.
     *
     * @return true if there are influences and a limit of joints.
     */
    private boolean limitsJoints() {
        return palette != null && joints != null;
    }

    /**
     * Gets the number of influences per vertex of the resulting chunks. The influences must be set.
     *
     * @return requested number of influences, or the stored one if none has been requested.
     */
    private int outputInfluences() {
        return influencesPerVertex != 0 ? influencesPerVertex : joints.components();
    }

    /**
     * Creates the error of a primitive that does not fit in an empty chunk because of its joints.
     *
     * @return exception to be thrown.
     */
    private static GeometryDataException tooManyJoints() {
        return new GeometryDataException("A primitive uses more joints than the limit of a chunk");
    }

    /**
     * Indicates if a value of a group is repeated in a previous position.
     *
     * @param group stored indices of the primitive.
     * @param k     position of the value to be checked.
     * @return true if the value is repeated, false otherwise.
     */
    private static boolean isRepeated(final int[] group, final int k) {
        for (var j = 0; j < k; j++) {
            if (group[j] == group[k]) {
                return true;
            }
        }
        return false;
    }

    /**
     * Adds a vertex to the chunk being built.
     *
     * @param storedVertex stored index of the vertex.
     * @return new index of the vertex.
     * @throws GeometryDataException if the chunk is too large.
     */
    private int addVertex(final int storedVertex) throws GeometryDataException {
        ensureVertexCapacity(vertexCount + 1);
        final var newVertex = vertexCount++;
        storedVertices[newVertex] = storedVertex;
        if ((long) vertexCount * MAP_LOAD_FACTOR_INVERSE > mapKeys.length) {
            resetMap(mapKeys.length * MAP_LOAD_FACTOR_INVERSE);
            for (var i = 0; i < vertexCount; i++) {
                put(storedVertices[i], i);
            }
        } else {
            put(storedVertex, newVertex);
        }
        return newVertex;
    }

    /**
     * Makes room for vertices.
     *
     * @param required number of vertices required.
     * @throws GeometryDataException if the chunk is too large.
     */
    private void ensureVertexCapacity(final int required) throws GeometryDataException {
        if (required > storedVertices.length) {
            final var capacity = ChunkArrays.grow(storedVertices.length, required, maxVertices);
            storedVertices = Arrays.copyOf(storedVertices, capacity);
        }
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
                Math.max(MIN_MAP_BITS, INT_BITS - Integer.numberOfLeadingZeros(minCapacity - 1)));
        mapKeys = new int[1 << bits];
        mapValues = new int[1 << bits];
        mapShift = INT_BITS - bits;
        Arrays.fill(mapKeys, EMPTY);
    }

    /**
     * Empties the map of vertices.
     */
    private void clearMap() {
        Arrays.fill(mapKeys, EMPTY);
    }

    /**
     * Gets the slot where a key is or should be placed.
     *
     * @param key key of the map.
     * @return slot of the key.
     */
    private int slot(final int key) {
        var s = (key * HASH_MULTIPLIER) >>> mapShift;
        while (mapKeys[s] != EMPTY && mapKeys[s] != key) {
            s = (s + 1) & (mapKeys.length - 1);
        }
        return s;
    }

    /**
     * Gets the new index of a stored vertex.
     *
     * @param key stored index.
     * @return new index or {@link #EMPTY} if the vertex is not in the chunk.
     */
    private int lookup(final int key) {
        final var s = slot(key);
        return mapKeys[s] == EMPTY ? EMPTY : mapValues[s];
    }

    /**
     * Stores the new index of a stored vertex.
     *
     * @param key   stored index.
     * @param value new index.
     */
    private void put(final int key, final int value) {
        final var s = slot(key);
        mapKeys[s] = key;
        mapValues[s] = value;
    }

    /**
     * Reads the index at a position of the buffer.
     *
     * @param i    position in elements.
     * @param size size of an index in bytes.
     * @return index.
     */
    private int indexAt(final int i, final int size) {
        return switch (size) {
            case Byte.BYTES -> buffer[i] & UNSIGNED_BYTE_MASK;
            case Short.BYTES -> byteBuffer.getShort(i * Short.BYTES) & UNSIGNED_SHORT_MASK;
            default -> byteBuffer.getInt(i * Integer.BYTES);
        };
    }

    /**
     * Reads bytes into a buffer.
     *
     * @param destination buffer where bytes are written, from its start.
     * @param length      number of bytes to be read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private void readFully(final byte[] destination, final int length) throws IOException, GeometryDataException {
        var read = 0;
        while (read < length) {
            final var n = fileAccess.read(destination, read, length - read);
            if (n <= 0) {
                throw new GeometryDataException("Unexpected end of file");
            }
            read += n;
        }
    }

    /**
     * Gets the position of the buffer where the element of an array for a
     * vertex of the chunk being built is, moving the window of the buffer when
     * the element is not inside it. Elements of each array must be requested in
     * ascending order.
     *
     * @param array array of the element.
     * @param k     position of the vertex in the sorted vertices.
     * @return position of the element in the buffer.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private int locate(final StoredArray array, final int k) throws IOException, GeometryDataException {
        final var elementSize = array.components() * array.componentSize();
        final var start = array.constant() ? array.offset()
                : array.offset() + (sortedVertices[k] >>> Integer.SIZE) * elementSize;
        if (start + elementSize > windowEnd) {
            // extend the window while the next vertices are close and fit in the buffer
            var end = start + elementSize;
            for (var next = k + 1; next < vertexCount && !array.constant(); next++) {
                final var nextStart = array.offset() + (sortedVertices[next] >>> Integer.SIZE) * elementSize;
                final var nextEnd = nextStart + elementSize;
                if (nextStart - end > MAX_WINDOW_GAP || nextEnd - start > buffer.length) {
                    break;
                }
                end = nextEnd;
            }
            fileAccess.seek(start);
            readFully(buffer, (int) (end - start));
            windowStart = start;
            windowEnd = end;
        }
        return (int) (start - windowStart);
    }

    /**
     * Forgets the window of the buffer.
     */
    private void resetWindow() {
        windowStart = 0;
        windowEnd = 0;
    }

    /**
     * Reads the arrays of the chunk being built.
     *
     * @return built chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private DataChunk buildChunk() throws IOException, GeometryDataException {
        if (sortedVertices.length < vertexCount) {
            sortedVertices = new long[storedVertices.length];
        }
        for (var i = 0; i < vertexCount; i++) {
            sortedVertices[i] = ((long) storedVertices[i] << Integer.SIZE) | i;
        }
        Arrays.sort(sortedVertices, 0, vertexCount);

        final var chunk = new DataChunk();
        chunk.setMaterial(stored.material());
        chunk.setPrimitiveType(stored.primitiveType());
        if (stored.name() != null) {
            chunk.setName(stored.name());
        }
        chunk.setTransform(stored.transform());
        readPositions(chunk);
        if (stored.colors() != null) {
            chunk.setColorData(readColors(stored.colors()));
            chunk.setColorComponents(stored.colors().components());
        }
        if (indexed) {
            chunk.setIndicesData(Arrays.copyOf(newIndices, indexCount));
        }
        if (stored.texCoords() != null) {
            chunk.setTextureCoordinatesData(readFloats(stored.texCoords()));
        }
        if (stored.normals() != null) {
            chunk.setNormalsData(readFloats(stored.normals()));
        }
        readAdditionalArrays(chunk);
        return chunk;
    }

    /**
     * Reads the second texture coordinates, the float colours, the joints and weights, the extra attributes and the
     * morph targets of the chunk being built, when the stored chunk has them.
     *
     * @param chunk chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private void readAdditionalArrays(final DataChunk chunk) throws IOException, GeometryDataException {
        if (stored.secondTexCoords() != null) {
            chunk.setSecondTextureCoordinatesData(readFloats(stored.secondTexCoords()));
        }
        if (opacities != null) {
            chunk.setFloatColorData(readColorsWithOpacities());
            chunk.setColorComponents(RGBA_COMPONENTS);
        } else if (stored.floatColors() != null) {
            chunk.setFloatColorData(readFloats(stored.floatColors()));
            chunk.setColorComponents(stored.floatColors().components());
        }
        if (joints != null) {
            readInfluences(chunk);
        }
        for (final var extra : stored.extras()) {
            final var array = extra.array();
            chunk.addVertexAttribute(new VertexAttribute(extra.name(), array.components(), readFloats(array)));
        }
        if (!morphTargets.isEmpty()) {
            chunk.setMorphTargets(readMorphTargets());
        }
    }

    /**
     * Reads the joints and weights of the chunk being built, resolving the stored palette and changing the number of
     * influences when needed, and computes its palette if joints are limited.
     *
     * @param chunk chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached or a joint is out of the stored palette.
     */
    private void readInfluences(final DataChunk chunk) throws IOException, GeometryDataException {
        var jointIndices = readShorts(joints);
        var jointWeights = readFloats(weights);
        ChunkInfluences.resolve(jointIndices, jointWeights, storedPalette);
        final var influences = outputInfluences();
        if (influences != joints.components()) {
            final var length = vertexCount * influences;
            final var target = new InfluenceSelector.Target(new short[length], new float[length], influences);
            ChunkInfluences.select(jointIndices, jointWeights, new int[jointIndices.length], joints.components(),
                    target, 0);
            jointIndices = target.joints();
            jointWeights = target.weights();
        }
        chunk.setInfluencesPerVertex(influences);
        if (palette != null) {
            palette.remap(jointIndices, jointWeights);
            chunk.setJointPalette(palette.toArray());
        }
        chunk.setJointIndicesData(jointIndices);
        chunk.setJointWeightsData(jointWeights);
    }

    /**
     * Reads the deltas of the morph targets for the vertices of the chunk being built.
     *
     * @return morph targets of the chunk, in the order in which they were set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private List<MorphTarget> readMorphTargets() throws IOException, GeometryDataException {
        final var result = new ArrayList<MorphTarget>(morphTargets.size());
        for (final var target : morphTargets) {
            final var positions = target.positions() != null ? readFloats(target.positions()) : null;
            final var normals = target.normals() != null ? readFloats(target.normals()) : null;
            result.add(new MorphTarget(target.name(), target.defaultWeight(), positions, normals));
        }
        return result;
    }

    /**
     * Reads the colors of the chunk being built, with the opacities as the fourth component. Vertices of a chunk
     * without colors are white.
     *
     * @return colors with 4 components for the vertices of the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private float[] readColorsWithOpacities() throws IOException, GeometryDataException {
        final var result = new float[vertexCount * RGBA_COMPONENTS];
        final var colors = stored.floatColors();
        if (colors != null) {
            resetWindow();
            for (var k = 0; k < vertexCount; k++) {
                final var position = locate(colors, k);
                final var target = (int) (sortedVertices[k] & LOW_MASK) * RGBA_COMPONENTS;
                for (var c = 0; c < XYZ_COMPONENTS; c++) {
                    result[target + c] = byteBuffer.getFloat(position + c * Float.BYTES);
                }
            }
        } else {
            for (var i = 0; i < vertexCount; i++) {
                for (var c = 0; c < XYZ_COMPONENTS; c++) {
                    result[i * RGBA_COMPONENTS + c] = 1.0f;
                }
            }
        }
        resetWindow();
        for (var k = 0; k < vertexCount; k++) {
            final var position = locate(opacities, k);
            result[(int) (sortedVertices[k] & LOW_MASK) * RGBA_COMPONENTS + XYZ_COMPONENTS] =
                    byteBuffer.getFloat(position);
        }
        return result;
    }

    /**
     * Reads the positions of the chunk being built and computes its bounding
     * box.
     *
     * @param chunk chunk to be updated.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private void readPositions(final DataChunk chunk) throws IOException, GeometryDataException {
        final var array = stored.positions();
        final var result = new float[vertexCount * XYZ_COMPONENTS];
        var minX = Float.POSITIVE_INFINITY;
        var minY = Float.POSITIVE_INFINITY;
        var minZ = Float.POSITIVE_INFINITY;
        var maxX = Float.NEGATIVE_INFINITY;
        var maxY = Float.NEGATIVE_INFINITY;
        var maxZ = Float.NEGATIVE_INFINITY;
        resetWindow();
        for (var k = 0; k < vertexCount; k++) {
            final var key = sortedVertices[k];
            final var position = locate(array, k);
            final var target = (int) (key & LOW_MASK) * XYZ_COMPONENTS;
            final var x = byteBuffer.getFloat(position);
            final var y = byteBuffer.getFloat(position + Float.BYTES);
            final var z = byteBuffer.getFloat(position + 2 * Float.BYTES);
            result[target] = x;
            result[target + 1] = y;
            result[target + 2] = z;
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }
        chunk.setVerticesCoordinatesData(result);
        chunk.setMinX(minX);
        chunk.setMinY(minY);
        chunk.setMinZ(minZ);
        chunk.setMaxX(maxX);
        chunk.setMaxY(maxY);
        chunk.setMaxZ(maxZ);
    }

    /**
     * Reads an array of floats for the vertices of the chunk being built.
     *
     * @param array array to be read.
     * @return values for the vertices of the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private float[] readFloats(final StoredArray array) throws IOException, GeometryDataException {
        final var components = array.components();
        final var result = new float[vertexCount * components];
        resetWindow();
        for (var k = 0; k < vertexCount; k++) {
            final var key = sortedVertices[k];
            final var position = locate(array, k);
            final var target = (int) (key & LOW_MASK) * components;
            for (var c = 0; c < components; c++) {
                result[target + c] = byteBuffer.getFloat(position + c * Float.BYTES);
            }
        }
        return result;
    }

    /**
     * Reads an array of shorts for the vertices of the chunk being built.
     *
     * @param array array to be read.
     * @return values for the vertices of the chunk, keeping their bits.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private short[] readShorts(final StoredArray array) throws IOException, GeometryDataException {
        final var components = array.components();
        final var result = new short[vertexCount * components];
        resetWindow();
        for (var k = 0; k < vertexCount; k++) {
            final var key = sortedVertices[k];
            final var position = locate(array, k);
            final var target = (int) (key & LOW_MASK) * components;
            for (var c = 0; c < components; c++) {
                result[target + c] = byteBuffer.getShort(position + c * Short.BYTES);
            }
        }
        return result;
    }

    /**
     * Reads the colors for the vertices of the chunk being built.
     *
     * @param array array of colors, stored as unsigned bytes.
     * @return colors for the vertices of the chunk.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the end of the file is reached.
     */
    private short[] readColors(final StoredArray array) throws IOException, GeometryDataException {
        final var components = array.components();
        final var result = new short[vertexCount * components];
        resetWindow();
        for (var k = 0; k < vertexCount; k++) {
            final var key = sortedVertices[k];
            final var position = locate(array, k);
            final var target = (int) (key & LOW_MASK) * components;
            for (var c = 0; c < components; c++) {
                result[target + c] = (short) (buffer[position + c] & UNSIGNED_BYTE_MASK);
            }
        }
        return result;
    }

    /**
     * Location of an array of a stored chunk.
     *
     * @param offset        position of the first byte of the array in the file.
     * @param componentSize size in bytes of each component.
     * @param components    number of components of each element.
     * @param length        total number of values of the array.
     * @param constant      true if the array has a single element that all the vertices share (it is never advanced).
     */
    public record StoredArray(long offset, int componentSize, int components, int length, boolean constant) {

        /**
         * Constructor of an array that has an element for each vertex.
         *
         * @param offset        position of the first byte of the array in the file.
         * @param componentSize size in bytes of each component.
         * @param components    number of components of each element.
         * @param length        total number of values of the array.
         */
        public StoredArray(final long offset, final int componentSize, final int components, final int length) {
            this(offset, componentSize, components, length, false);
        }
    }

    /**
     * Location of a named array of floats of a stored chunk, which is an extra attribute.
     *
     * @param name  name of the attribute.
     * @param array location of its values.
     */
    public record StoredAttribute(String name, StoredArray array) {
    }

    /**
     * Description of a chunk stored in a file, without its data.
     *
     * @param material        material of the chunk, or null.
     * @param box             stored bounding box (min x, y, z, max x, y, z), or null if unknown.
     * @param primitiveType   type of the primitives of the chunk.
     * @param vertexCount     number of vertices.
     * @param indexCount      number of indices.
     * @param order           byte order of the file.
     * @param positions       positions array.
     * @param colors          colors array, or null.
     * @param indices         indices array, or null.
     * @param texCoords       texture coordinates array, or null.
     * @param normals         normals array, or null.
     * @param name            name of the chunk, or null.
     * @param transform       node transformation of the chunk, or null.
     * @param secondTexCoords second texture coordinates array, or null.
     * @param floatColors     float colors array, or null.
     * @param extras          extra attributes, in the order of the file (never null).
     */
    public record StoredChunk(Material material, float[] box, PrimitiveType primitiveType, long vertexCount,
                       long indexCount, ByteOrder order, StoredArray positions, StoredArray colors,
                       StoredArray indices, StoredArray texCoords, StoredArray normals, String name,
                       ProjectiveTransformation3D transform, StoredArray secondTexCoords, StoredArray floatColors,
                       List<StoredAttribute> extras) {

        /**
         * Compact constructor that keeps an unmodifiable copy of the extra attributes.
         */
        public StoredChunk {
            extras = List.copyOf(extras);
        }
    }

    /**
     * Location of the arrays of deltas of a morph target of a stored chunk. Arrays have 3 floats for each vertex.
     *
     * @param name          name of the target, or null.
     * @param defaultWeight weight of the target in the rest pose, which must be finite.
     * @param positions     location of the deltas of the positions, or null.
     * @param normals       location of the deltas of the normals, or null.
     */
    public record StoredMorphTarget(String name, double defaultWeight, StoredArray positions, StoredArray normals) {
    }

    /**
     * Influences of the vertices of the primitive being taken, read in blocks of consecutive vertices of which the
     * last one is kept. The arrays of the influences must be set before creating it.
     */
    private final class InfluenceCache {

        /**
         * Number of influences of each vertex.
         */
        private final int components = joints.components();

        /**
         * Bytes of the joints of the kept block.
         */
        private final byte[] jointBytes = new byte[INFLUENCE_BLOCK * components * Short.BYTES];

        /**
         * Bytes of the weights of the kept block.
         */
        private final byte[] weightBytes = new byte[INFLUENCE_BLOCK * components * Float.BYTES];

        /**
         * View of the joints of the kept block, in the byte order of the file.
         */
        private final ByteBuffer jointView = ByteBuffer.wrap(jointBytes).order(stored.order());

        /**
         * View of the weights of the kept block, in the byte order of the file.
         */
        private final ByteBuffer weightView = ByteBuffer.wrap(weightBytes).order(stored.order());

        /**
         * Number of influences of each vertex of the resulting chunks.
         */
        private final int outputs = outputInfluences();

        /**
         * Indicates that the stored influences of a vertex have to be converted before gathering them.
         */
        private final boolean converted = storedPalette != null || outputs != components;

        /**
         * Joints of the vertices gathered for a primitive.
         */
        private final short[] primitiveJoints = new short[primitiveSize * outputs];

        /**
         * Weights of the vertices gathered for a primitive.
         */
        private final float[] primitiveWeights = new float[primitiveSize * outputs];

        /**
         * Stored joints of the vertex being converted.
         */
        private final short[] vertexJoints = new short[components];

        /**
         * Stored weights of the vertex being converted.
         */
        private final float[] vertexWeights = new float[components];

        /**
         * Work array to select the influences of a vertex.
         */
        private final int[] candidates = new int[components];

        /**
         * Gathered influences as the target of a selection.
         */
        private final InfluenceSelector.Target selectionTarget =
                new InfluenceSelector.Target(primitiveJoints, primitiveWeights, outputs);

        /**
         * First vertex of the kept block, or -1 if no block has been read.
         */
        private int blockStart = EMPTY;

        /**
         * Number of influences gathered for a primitive.
         */
        private int gathered;

        /**
         * Forgets the gathered influences.
         */
        private void startPrimitive() {
            gathered = 0;
        }

        /**
         * Gathers the influences of a vertex.
         *
         * @param vertex stored index of the vertex.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the end of the file is reached or a joint is out of the stored palette.
         */
        private void gather(final int vertex) throws IOException, GeometryDataException {
            final var start = vertex - vertex % INFLUENCE_BLOCK;
            if (start != blockStart) {
                final var vertices = (int) Math.min(INFLUENCE_BLOCK, stored.vertexCount() - start);
                readBlock(joints, start, vertices, jointBytes);
                readBlock(weights, start, vertices, weightBytes);
                blockStart = start;
            }
            final var first = (vertex - start) * components;
            if (converted) {
                gatherConverted(first);
                return;
            }
            for (var c = 0; c < components; c++) {
                primitiveJoints[gathered] = jointView.getShort((first + c) * Short.BYTES);
                primitiveWeights[gathered] = weightView.getFloat((first + c) * Float.BYTES);
                gathered++;
            }
        }

        /**
         * Gathers the influences of a vertex of the kept block, converted like those of the resulting chunks.
         *
         * @param first position of its first influence in the block.
         * @throws GeometryDataException if a joint is out of the stored palette.
         */
        private void gatherConverted(final int first) throws GeometryDataException {
            for (var c = 0; c < components; c++) {
                vertexJoints[c] = jointView.getShort((first + c) * Short.BYTES);
                vertexWeights[c] = weightView.getFloat((first + c) * Float.BYTES);
            }
            ChunkInfluences.resolve(vertexJoints, vertexWeights, storedPalette);
            if (outputs == components) {
                System.arraycopy(vertexJoints, 0, primitiveJoints, gathered, outputs);
                System.arraycopy(vertexWeights, 0, primitiveWeights, gathered, outputs);
            } else {
                ChunkInfluences.select(vertexJoints, vertexWeights, candidates, components,
                        selectionTarget,
                        gathered / outputs);
            }
            gathered += outputs;
        }

        /**
         * Adds the joints of the gathered influences to the palette, all of them or none.
         *
         * @return true if they have been added, false if they do not fit.
         */
        private boolean addToPalette() {
            return palette.add(primitiveJoints, primitiveWeights, 0, gathered);
        }

        /**
         * Reads the elements of an array for a block of vertices.
         *
         * @param array    array to be read.
         * @param start    first vertex of the block.
         * @param vertices number of vertices of the block.
         * @param target   buffer of the block.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the end of the file is reached.
         */
        private void readBlock(final StoredArray array, final int start, final int vertices, final byte[] target)
                throws IOException, GeometryDataException {
            final var elementSize = components * array.componentSize();
            if (array.constant()) {
                fileAccess.seek(array.offset());
                readFully(target, elementSize);
                for (var i = 1; i < vertices; i++) {
                    System.arraycopy(target, 0, target, i * elementSize, elementSize);
                }
            } else {
                fileAccess.seek(array.offset() + (long) start * elementSize);
                readFully(target, vertices * elementSize);
            }
        }
    }
}
