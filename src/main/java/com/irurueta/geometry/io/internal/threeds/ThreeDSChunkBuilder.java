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
package com.irurueta.geometry.io.internal.threeds;

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.ThreeDSMaterial;
import com.irurueta.geometry.io.internal.core.ChunkArrays;
import java.util.Arrays;
import java.util.List;

/**
 * Turns a {@link ThreeDSMesh} into {@link DataChunk} instances.
 * <p>
 * Faces are taken material by material, in the order in which each material first appears in the object (faces
 * without material form a group with a {@code null} material). Inside a material, a corner is a new vertex unless the
 * same original vertex with exactly the same normal (compared by bits) is already in the chunk. A chunk is closed when
 * the next face could exceed the maximum number of vertices in a chunk, and the following chunk continues with the
 * same material. The tables that join vertices are made of primitive arrays that are reused between chunks and
 * objects, so there is no object per corner, and a chunk never needs more memory than an object of the format (at
 * most 65535 vertices and faces).
 */
public final class ThreeDSChunkBuilder {

    /**
     * Number of corners of a face.
     */
    private static final int CORNERS = 3;

    /**
     * Number of coordinates of a vertex or a normal.
     */
    private static final int COORDS = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int TEX_COORDS = 2;

    /**
     * Read factor denominator: the hash table has at least this many slots for each vertex.
     */
    private static final int TABLE_FACTOR = 2;

    /**
     * Multiplier used to mix hash values.
     */
    private static final int HASH_MULTIPLIER = 0x9E3779B1;

    /**
     * Shift used to fold the high bits of a hash into the low ones.
     */
    private static final int HASH_SHIFT = 15;

    /**
     * Initial number of slots of the hash table.
     */
    private static final int MIN_TABLE_SIZE = 16;

    /**
     * Maximum number of vertices of a chunk.
     */
    private final int maxVerticesInChunk;

    /**
     * Computes the normals of the corners.
     */
    private final ThreeDSNormals normals = new ThreeDSNormals();

    /**
     * Mesh being converted.
     */
    private ThreeDSMesh mesh;

    /**
     * Materials of the file.
     */
    private List<ThreeDSMaterial> materials;

    /**
     * Normals of every corner, three floats per corner.
     */
    private float[] cornerNormals = new float[0];

    /**
     * Slot (order of first appearance) of each material index plus one (index 0 is for faces without material).
     */
    private int[] slotOfMaterial = new int[0];

    /**
     * Material index of each slot, or -1 for none.
     */
    private int[] slotMaterial = new int[0];

    /**
     * End (exclusive) of the faces of each slot in {@link #sortedFaces}.
     */
    private int[] slotEnd = new int[0];

    /**
     * Faces sorted by slot.
     */
    private int[] sortedFaces = new int[0];

    /**
     * Number of slots in use.
     */
    private int slotCount;

    /**
     * Slot being consumed.
     */
    private int currentSlot;

    /**
     * Position of the next face to consume in {@link #sortedFaces}.
     */
    private int cursor;

    /**
     * Hash table of vertices of the chunk: index of the chunk vertex.
     */
    private int[] table = new int[0];

    /**
     * Stamp of the chunk that wrote each slot of the table, so the table needs no clearing.
     */
    private int[] tableStamp = new int[0];

    /**
     * Stamp of the current chunk.
     */
    private int stamp;

    /**
     * Original vertex of each vertex of the chunk.
     */
    private int[] originalVertex = new int[0];

    /**
     * Coordinates of the chunk being built.
     */
    private float[] chunkCoords = new float[0];

    /**
     * Normals of the chunk being built.
     */
    private float[] chunkNormals = new float[0];

    /**
     * Texture coordinates of the chunk being built.
     */
    private float[] chunkTexCoords = new float[0];

    /**
     * Indices of the chunk being built.
     */
    private int[] chunkIndices = new int[0];

    /**
     * Number of vertices of the chunk being built.
     */
    private int verticesInChunk;

    /**
     * Number of indices of the chunk being built.
     */
    private int indicesInChunk;

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of vertices of a chunk.
     * @throws IllegalArgumentException if the maximum is not positive.
     */
    public ThreeDSChunkBuilder(final int maxVerticesInChunk) {
        if (maxVerticesInChunk < 1) {
            throw new IllegalArgumentException("maxVerticesInChunk must be positive");
        }
        this.maxVerticesInChunk = maxVerticesInChunk;
    }

    /**
     * Starts the conversion of a mesh, computing its normals.
     *
     * @param newMesh      mesh to convert.
     * @param newMaterials materials of the file, referred to by the indices of the mesh.
     */
    public void start(final ThreeDSMesh newMesh, final List<ThreeDSMaterial> newMaterials) {
        mesh = newMesh;
        materials = newMaterials;
        final var faceCount = newMesh.getFaceCount();

        if (cornerNormals.length < faceCount * CORNERS * COORDS) {
            cornerNormals = new float[faceCount * CORNERS * COORDS];
        }
        normals.compute(newMesh.getCoords(), newMesh.getVertexCount(), newMesh.getFaces(),
                newMesh.hasGroups() ? newMesh.getGroups() : null, faceCount, cornerNormals);

        sortFacesByMaterial(faceCount);
        ensureTableSize(Math.max((int) Math.min((long) faceCount * CORNERS, maxVerticesInChunk), CORNERS));
        cursor = 0;
        currentSlot = 0;
    }

    /**
     * Indicates whether there are more chunks.
     *
     * @return true if {@link #next()} can be called.
     */
    public boolean hasNext() {
        return mesh != null && cursor < mesh.getFaceCount();
    }

    /**
     * Builds the next chunk.
     *
     * @return next chunk.
     * @throws GeometryDataException if the chunk is too large.
     */
    public DataChunk next() throws GeometryDataException {
        while (cursor >= slotEnd[currentSlot]) {
            currentSlot++;
        }
        final var end = slotEnd[currentSlot];
        final var materialIndex = slotMaterial[currentSlot];
        final var hasTex = mesh.hasTexCoords();
        final var faces = mesh.getFaces();
        final var limit = Math.max(maxVerticesInChunk, CORNERS);

        initChunkArrays(hasTex);
        var minX = Float.MAX_VALUE;
        var minY = Float.MAX_VALUE;
        var minZ = Float.MAX_VALUE;
        var maxX = -Float.MAX_VALUE;
        var maxY = -Float.MAX_VALUE;
        var maxZ = -Float.MAX_VALUE;

        while (cursor < end && verticesInChunk + CORNERS <= limit) {
            final var face = sortedFaces[cursor++];
            for (var c = 0; c < CORNERS; c++) {
                final var original = faces[face * CORNERS + c];
                final var normalPos = (face * CORNERS + c) * COORDS;
                final var vertex = findOrAdd(original, normalPos, hasTex, limit);
                chunkIndices = ensureIndices();
                chunkIndices[indicesInChunk++] = vertex;
                final var x = chunkCoords[vertex * COORDS];
                final var y = chunkCoords[vertex * COORDS + 1];
                final var z = chunkCoords[vertex * COORDS + 2];
                minX = Math.min(minX, x);
                minY = Math.min(minY, y);
                minZ = Math.min(minZ, z);
                maxX = Math.max(maxX, x);
                maxY = Math.max(maxY, y);
                maxZ = Math.max(maxZ, z);
            }
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(Arrays.copyOf(chunkCoords, verticesInChunk * COORDS));
        chunk.setNormalsData(Arrays.copyOf(chunkNormals, verticesInChunk * COORDS));
        if (hasTex) {
            chunk.setTextureCoordinatesData(Arrays.copyOf(chunkTexCoords, verticesInChunk * TEX_COORDS));
        }
        chunk.setIndicesData(Arrays.copyOf(chunkIndices, indicesInChunk));
        chunk.setMinX(minX);
        chunk.setMinY(minY);
        chunk.setMinZ(minZ);
        chunk.setMaxX(maxX);
        chunk.setMaxY(maxY);
        chunk.setMaxZ(maxZ);
        if (materialIndex >= 0) {
            chunk.setMaterial(materials.get(materialIndex));
        }
        chunk.setName(mesh.getName());
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return chunk;
    }

    /**
     * Sorts the faces by material, keeping the order of the faces inside a material and the order of first
     * appearance of the materials.
     *
     * @param faceCount number of faces.
     */
    private void sortFacesByMaterial(final int faceCount) {
        final var materialsArray = mesh.getMaterials();
        final var count = materials.size() + 1;
        if (slotOfMaterial.length < count) {
            slotOfMaterial = new int[count];
        }
        if (slotMaterial.length < count) {
            slotMaterial = new int[count];
            slotEnd = new int[count];
        }
        if (sortedFaces.length < faceCount) {
            sortedFaces = new int[faceCount];
        }
        Arrays.fill(slotOfMaterial, 0, count, -1);
        Arrays.fill(slotEnd, 0, count, 0);
        slotCount = 0;

        // first pass: assign slots in order of first appearance and count the faces of each one
        for (var f = 0; f < faceCount; f++) {
            final var key = materialKey(materialsArray[f]);
            var slot = slotOfMaterial[key];
            if (slot < 0) {
                slot = slotCount++;
                slotOfMaterial[key] = slot;
                slotMaterial[slot] = key - 1;
            }
            slotEnd[slot]++;
        }
        // prefix sums: slotEnd[s] becomes the start of slot s, then the fill advances it to its end
        var start = 0;
        for (var s = 0; s < slotCount; s++) {
            final var size = slotEnd[s];
            slotEnd[s] = start;
            start += size;
        }
        for (var f = 0; f < faceCount; f++) {
            sortedFaces[slotEnd[slotOfMaterial[materialKey(materialsArray[f])]]++] = f;
        }
    }

    /**
     * Gets the key of a material index: 0 for none or out of range, index plus one otherwise.
     *
     * @param materialIndex material index of a face.
     * @return key in the range from 0 to the number of materials.
     */
    private int materialKey(final int materialIndex) {
        return materialIndex >= 0 && materialIndex < materials.size() ? materialIndex + 1 : 0;
    }

    /**
     * Makes sure the hash table can hold the given number of vertices.
     *
     * @param vertices maximum number of vertices of a chunk.
     */
    private void ensureTableSize(final int vertices) {
        var size = MIN_TABLE_SIZE;
        while (size < vertices * TABLE_FACTOR) {
            size <<= 1;
        }
        if (table.length < size) {
            table = new int[size];
            tableStamp = new int[size];
            stamp = 0;
        }
    }

    /**
     * Resets the state of the chunk being built.
     *
     * @param hasTex true if there are texture coordinates.
     */
    private void initChunkArrays(final boolean hasTex) {
        final var capacity = ChunkArrays.initialCapacity(Math.max(maxVerticesInChunk, CORNERS));
        if (originalVertex.length < capacity) {
            originalVertex = new int[capacity];
            chunkCoords = new float[capacity * COORDS];
            chunkNormals = new float[capacity * COORDS];
        }
        // sized from the current capacity, which is kept (and may have grown) from objects without texture coordinates
        if (hasTex && chunkTexCoords.length < originalVertex.length * TEX_COORDS) {
            chunkTexCoords = new float[originalVertex.length * TEX_COORDS];
        }
        if (chunkIndices.length < CORNERS) {
            chunkIndices = new int[ChunkArrays.initialCapacity(Integer.MAX_VALUE)];
        }
        verticesInChunk = 0;
        indicesInChunk = 0;
        stamp++;
    }

    /**
     * Makes sure the indices array can hold one more index.
     *
     * @return indices array.
     * @throws GeometryDataException if the array is too large.
     */
    private int[] ensureIndices() throws GeometryDataException {
        if (indicesInChunk + 1 > chunkIndices.length) {
            final var newCapacity = ChunkArrays.grow(chunkIndices.length, (long) indicesInChunk + 1,
                    ChunkArrays.MAX_ARRAY_LENGTH);
            return Arrays.copyOf(chunkIndices, newCapacity);
        }
        return chunkIndices;
    }

    /**
     * Finds the vertex of the chunk with the same original vertex and normal, adding it if it does not exist.
     *
     * @param original  original vertex.
     * @param normalPos position of the normal of the corner in {@link #cornerNormals}.
     * @param hasTex    true if there are texture coordinates.
     * @param limit     maximum number of vertices of the chunk.
     * @return index of the vertex in the chunk.
     * @throws GeometryDataException if the chunk is too large.
     */
    private int findOrAdd(final int original, final int normalPos, final boolean hasTex, final int limit)
            throws GeometryDataException {
        final var nx = Float.floatToRawIntBits(cornerNormals[normalPos]);
        final var ny = Float.floatToRawIntBits(cornerNormals[normalPos + 1]);
        final var nz = Float.floatToRawIntBits(cornerNormals[normalPos + 2]);

        final var mask = table.length - 1;
        var hash = original * HASH_MULTIPLIER;
        hash = (hash ^ nx) * HASH_MULTIPLIER;
        hash = (hash ^ ny) * HASH_MULTIPLIER;
        hash = (hash ^ nz) * HASH_MULTIPLIER;
        var slot = (hash ^ (hash >>> HASH_SHIFT)) & mask;
        while (tableStamp[slot] == stamp) {
            final var v = table[slot];
            if (originalVertex[v] == original
                    && Float.floatToRawIntBits(chunkNormals[v * COORDS]) == nx
                    && Float.floatToRawIntBits(chunkNormals[v * COORDS + 1]) == ny
                    && Float.floatToRawIntBits(chunkNormals[v * COORDS + 2]) == nz) {
                return v;
            }
            slot = (slot + 1) & mask;
        }

        if (verticesInChunk >= originalVertex.length) {
            final var newCapacity = ChunkArrays.grow(originalVertex.length, (long) verticesInChunk + 1, limit);
            originalVertex = Arrays.copyOf(originalVertex, newCapacity);
            chunkCoords = Arrays.copyOf(chunkCoords, newCapacity * COORDS);
            chunkNormals = Arrays.copyOf(chunkNormals, newCapacity * COORDS);
            if (hasTex) {
                chunkTexCoords = Arrays.copyOf(chunkTexCoords, newCapacity * TEX_COORDS);
            }
        }
        final var v = verticesInChunk++;
        originalVertex[v] = original;
        System.arraycopy(mesh.getCoords(), original * COORDS, chunkCoords, v * COORDS, COORDS);
        System.arraycopy(cornerNormals, normalPos, chunkNormals, v * COORDS, COORDS);
        if (hasTex) {
            System.arraycopy(mesh.getTexCoords(), original * TEX_COORDS, chunkTexCoords, v * TEX_COORDS,
                    TEX_COORDS);
        }
        table[slot] = v;
        tableStamp[slot] = stamp;
        return v;
    }
}
