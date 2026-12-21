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
package com.irurueta.geometry.io;

/**
 * Data of one triangle mesh object of a 3D Studio (3DS) file. The arrays are reused between objects: they only grow,
 * up to the limits of the format (65535 vertices and 65535 faces), so only the first {@link #getVertexCount()}
 * vertices and the first {@link #getFaceCount()} faces are meaningful.
 */
final class ThreeDSMesh {

    /**
     * Number of coordinates of a vertex.
     */
    private static final int COORDS_PER_VERTEX = 3;

    /**
     * Number of texture coordinates of a vertex.
     */
    private static final int TEX_COORDS_PER_VERTEX = 2;

    /**
     * Number of vertex indices of a face.
     */
    private static final int INDICES_PER_FACE = 3;

    /**
     * Name of the object.
     */
    private String name;

    /**
     * Number of vertices.
     */
    private int vertexCount;

    /**
     * Positions, three floats per vertex.
     */
    private float[] coords = new float[0];

    /**
     * True when texture coordinates are available for every vertex.
     */
    private boolean hasTexCoords;

    /**
     * Texture coordinates, two floats per vertex.
     */
    private float[] texCoords = new float[0];

    /**
     * Number of faces.
     */
    private int faceCount;

    /**
     * Vertex indices, three per face.
     */
    private int[] faces = new int[0];

    /**
     * True when smoothing groups are available.
     */
    private boolean hasGroups;

    /**
     * Smoothing group masks, one per face.
     */
    private int[] groups = new int[0];

    /**
     * Index of the material of each face, or -1 for none.
     */
    private int[] materials = new int[0];

    /**
     * True when the mesh matrix mirrors the object and the winding of the faces has been reversed.
     */
    private boolean mirrored;

    /**
     * Gets the name of the object.
     *
     * @return name of the object.
     */
    String getName() {
        return name;
    }

    /**
     * Sets the name of the object.
     *
     * @param name name of the object.
     */
    void setName(final String name) {
        this.name = name;
    }

    /**
     * Gets the number of vertices.
     *
     * @return number of vertices.
     */
    int getVertexCount() {
        return vertexCount;
    }

    /**
     * Sets the number of vertices.
     *
     * @param vertexCount number of vertices.
     */
    void setVertexCount(final int vertexCount) {
        this.vertexCount = vertexCount;
    }

    /**
     * Gets the positions, three floats per vertex.
     *
     * @return positions array, possibly longer than needed.
     */
    float[] getCoords() {
        return coords;
    }

    /**
     * Indicates whether there are texture coordinates for every vertex.
     *
     * @return true if texture coordinates are available.
     */
    boolean hasTexCoords() {
        return hasTexCoords;
    }

    /**
     * Sets whether there are texture coordinates for every vertex.
     *
     * @param hasTexCoords true if texture coordinates are available.
     */
    void setHasTexCoords(final boolean hasTexCoords) {
        this.hasTexCoords = hasTexCoords;
    }

    /**
     * Gets the texture coordinates, two floats per vertex.
     *
     * @return texture coordinates array, possibly longer than needed.
     */
    float[] getTexCoords() {
        return texCoords;
    }

    /**
     * Gets the number of faces.
     *
     * @return number of faces.
     */
    int getFaceCount() {
        return faceCount;
    }

    /**
     * Sets the number of faces.
     *
     * @param faceCount number of faces.
     */
    void setFaceCount(final int faceCount) {
        this.faceCount = faceCount;
    }

    /**
     * Gets the vertex indices, three per face.
     *
     * @return indices array, possibly longer than needed.
     */
    int[] getFaces() {
        return faces;
    }

    /**
     * Indicates whether smoothing groups are available.
     *
     * @return true if smoothing groups are available.
     */
    boolean hasGroups() {
        return hasGroups;
    }

    /**
     * Sets whether smoothing groups are available.
     *
     * @param hasGroups true if smoothing groups are available.
     */
    void setHasGroups(final boolean hasGroups) {
        this.hasGroups = hasGroups;
    }

    /**
     * Gets the smoothing group masks, one per face.
     *
     * @return masks array, possibly longer than needed.
     */
    int[] getGroups() {
        return groups;
    }

    /**
     * Gets the index of the material of each face, or -1 for none.
     *
     * @return materials array, possibly longer than needed.
     */
    int[] getMaterials() {
        return materials;
    }

    /**
     * Indicates whether the winding of the faces was reversed because of a mirroring mesh matrix.
     *
     * @return true if the object is mirrored.
     */
    boolean isMirrored() {
        return mirrored;
    }

    /**
     * Sets whether the winding of the faces was reversed because of a mirroring mesh matrix.
     *
     * @param mirrored true if the object is mirrored.
     */
    void setMirrored(final boolean mirrored) {
        this.mirrored = mirrored;
    }

    /**
     * Clears the content of the mesh keeping the arrays for reuse.
     */
    void reset() {
        name = null;
        vertexCount = 0;
        hasTexCoords = false;
        faceCount = 0;
        hasGroups = false;
        mirrored = false;
    }

    /**
     * Makes sure the positions array can hold the given number of vertices. Previous contents are not kept when the
     * array grows.
     *
     * @param count number of vertices.
     */
    void ensureCoordsCapacity(final int count) {
        if (coords.length < count * COORDS_PER_VERTEX) {
            coords = new float[count * COORDS_PER_VERTEX];
        }
    }

    /**
     * Makes sure the texture coordinates array can hold the given number of vertices. Previous contents are not kept
     * when the array grows.
     *
     * @param count number of vertices.
     */
    void ensureTexCoordsCapacity(final int count) {
        if (texCoords.length < count * TEX_COORDS_PER_VERTEX) {
            texCoords = new float[count * TEX_COORDS_PER_VERTEX];
        }
    }

    /**
     * Makes sure the face arrays (indices, smoothing groups and materials) can hold the given number of faces.
     * Previous contents are not kept when the arrays grow.
     *
     * @param count number of faces.
     */
    void ensureFaceCapacity(final int count) {
        if (faces.length < count * INDICES_PER_FACE) {
            faces = new int[count * INDICES_PER_FACE];
        }
        if (groups.length < count) {
            groups = new int[count];
            materials = new int[count];
        }
    }
}
