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

import com.irurueta.geometry.io.AbstractFileAccess;
import com.irurueta.geometry.io.EndianType;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.ThreeDSChunk;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;

/**
 * Reads the triangle mesh of an {@code N_TRI_OBJECT} chunk of a 3D Studio (3DS) file into a {@link ThreeDSMesh}.
 * Large arrays are read in blocks through a reused buffer, and every count is checked against the bytes left in its
 * chunk before reading, so a malformed file cannot request huge allocations. Coordinates are kept as stored (they are
 * already in world space), except those of a mirrored object: when the determinant of the mesh matrix is negative, the
 * vertices are reflected through the plane of the local Y and Z axes of the object, as lib3ds (and so MeshLab) and
 * Assimp do, and the order of the faces is kept.
 * <p>
 * The reflection is three products of 3-vectors computed here over {@code double} values, instead of building
 * {@code Matrix} instances of {@code irurueta-algebra} and inverting them, because it is applied to every vertex of a
 * {@code float} array in place.
 */
public final class ThreeDSMeshReader {

    /**
     * Size in bytes of the block buffer. It is a multiple of the sizes of every element read (2, 4, 8 and 12 bytes).
     */
    private static final int BLOCK_SIZE = 12288;

    /**
     * Bytes of a position.
     */
    private static final int POSITION_BYTES = 12;

    /**
     * Bytes of a texture coordinate pair.
     */
    private static final int TEX_COORD_BYTES = 8;

    /**
     * Number of floats of a texture coordinate pair.
     */
    private static final int TEX_COORD_FLOATS = 2;

    /**
     * Bytes of a face (three indices and flags).
     */
    private static final int FACE_BYTES = 8;

    /**
     * Bytes of a smoothing group mask.
     */
    private static final int MASK_BYTES = 4;

    /**
     * Bytes of a face index of a material group.
     */
    private static final int INDEX_BYTES = 2;

    /**
     * Bytes of the count of an array.
     */
    private static final int COUNT_BYTES = 2;

    /**
     * Bytes of the mesh matrix (twelve floats).
     */
    private static final int MATRIX_BYTES = 48;

    /**
     * Number of vertices of a face.
     */
    private static final int CORNERS = 3;

    /**
     * Number of floats of the rotation part of the matrix.
     */
    private static final int MATRIX_ROW = 3;

    /**
     * Number of floats of the mesh matrix.
     */
    private static final int MATRIX_FLOATS = 12;

    /**
     * Factor of a reflection.
     */
    private static final double REFLECTION = 2.0;

    /**
     * Reused buffer of bytes.
     */
    private final byte[] block = new byte[BLOCK_SIZE];

    /**
     * Little endian view of {@link #block}.
     */
    private final ByteBuffer buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);

    /**
     * Local X axis (in world space) of the mirrored object being read.
     */
    private final double[] mirrorAxis = new double[MATRIX_ROW];

    /**
     * Normal of the mirror plane of the object being read, scaled so that its product by a point relative to
     * {@link #mirrorOrigin} is the local X coordinate of the point.
     */
    private final double[] mirrorNormal = new double[MATRIX_ROW];

    /**
     * Origin (in world space) of the mirrored object being read.
     */
    private final double[] mirrorOrigin = new double[MATRIX_ROW];

    /**
     * Reads the children of a triangle mesh chunk. The file access must be right after the header of the chunk, and is
     * left at the end of the chunk.
     *
     * @param fileAccess      file access to read from.
     * @param triObject       the {@code N_TRI_OBJECT} chunk.
     * @param name            name of the object.
     * @param materialIndices index of each material by name.
     * @param mesh            mesh where data is stored; it is reset first and its arrays are reused.
     * @return true if the object has points and faces, false otherwise.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a chunk is malformed, a coordinate is not finite (also after reflecting a
     *                               mirrored object), a face refers to a point that does not exist, a material group
     *                               refers to a face that does not exist or the smoothing groups are fewer than the
     *                               faces.
     */
    public boolean read(final AbstractFileAccess fileAccess, final ThreeDSChunk triObject, final String name,
                 final Map<String, Integer> materialIndices, final ThreeDSMesh mesh)
            throws IOException, GeometryDataException {
        mesh.reset();
        mesh.setName(name);

        final var end = triObject.getEndStreamPosition();
        var texCount = -1;
        while (fileAccess.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(fileAccess, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.POINT_ARRAY -> readPoints(fileAccess, child, mesh);
                case ThreeDSChunk.TEX_VERTS -> texCount = readTexCoords(fileAccess, child, mesh);
                case ThreeDSChunk.MESH_MATRIX -> readMatrix(fileAccess, child, mesh);
                case ThreeDSChunk.FACE_ARRAY -> readFaces(fileAccess, child, materialIndices, mesh);
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(fileAccess, child);
        }
        ThreeDSChunkReader.skip(fileAccess, triObject);

        final var vertexCount = mesh.getVertexCount();
        final var faceCount = mesh.getFaceCount();
        if (vertexCount == 0 || faceCount == 0) {
            mesh.setVertexCount(0);
            mesh.setFaceCount(0);
            return false;
        }

        mesh.setHasTexCoords(texCount == vertexCount);
        final var faces = mesh.getFaces();
        final var length = faceCount * CORNERS;
        for (var i = 0; i < length; i++) {
            if (faces[i] >= vertexCount) {
                throw new GeometryDataException("Face index " + faces[i] + " out of range of " + vertexCount
                        + " points");
            }
        }
        if (mesh.isMirrored()) {
            reflect(mesh.getCoords(), vertexCount);
        }
        return true;
    }

    /**
     * Reads a {@code POINT_ARRAY} chunk.
     *
     * @param fileAccess file access to read from.
     * @param chunk      chunk being read.
     * @param mesh       mesh to store the points in.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is too short or a coordinate is not finite.
     */
    private void readPoints(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk, final ThreeDSMesh mesh)
            throws IOException, GeometryDataException {
        ThreeDSChunkReader.require(fileAccess, chunk, COUNT_BYTES);
        final var count = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(fileAccess, chunk, (long) count * POSITION_BYTES);

        mesh.ensureCoordsCapacity(count);
        final var coords = mesh.getCoords();
        readFloats(fileAccess, coords, count * CORNERS);
        for (var i = 0; i < count * CORNERS; i++) {
            if (!Float.isFinite(coords[i])) {
                throw new GeometryDataException("Non finite coordinate in chunk at position "
                        + chunk.getStartStreamPosition());
            }
        }
        mesh.setVertexCount(count);
    }

    /**
     * Reads a {@code TEX_VERTS} chunk.
     *
     * @param fileAccess file access to read from.
     * @param chunk      chunk being read.
     * @param mesh       mesh to store the texture coordinates in.
     * @return number of texture coordinates read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is too short.
     */
    private int readTexCoords(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk,
                              final ThreeDSMesh mesh) throws IOException, GeometryDataException {
        ThreeDSChunkReader.require(fileAccess, chunk, COUNT_BYTES);
        final var count = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(fileAccess, chunk, (long) count * TEX_COORD_BYTES);

        mesh.ensureTexCoordsCapacity(count);
        readFloats(fileAccess, mesh.getTexCoords(), count * TEX_COORD_FLOATS);
        return count;
    }

    /**
     * Reads a {@code MESH_MATRIX} chunk and tells whether it mirrors the object, keeping the reflection to apply. The
     * matrix has the local X, Y and Z axes of the object and then its origin, all in world space.
     *
     * @param fileAccess file access to read from.
     * @param chunk      chunk being read.
     * @param mesh       mesh whose mirrored flag is set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is too short.
     */
    private void readMatrix(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk,
                            final ThreeDSMesh mesh) throws IOException, GeometryDataException {
        ThreeDSChunkReader.require(fileAccess, chunk, MATRIX_BYTES);
        readBlock(fileAccess, MATRIX_BYTES);
        final var m = new float[MATRIX_FLOATS];
        for (var i = 0; i < m.length; i++) {
            m[i] = buffer.getFloat(i * Float.BYTES);
        }
        final var a = (double) m[0];
        final var b = (double) m[1];
        final var c = (double) m[2];
        final var d = (double) m[MATRIX_ROW];
        final var e = (double) m[MATRIX_ROW + 1];
        final var f = (double) m[MATRIX_ROW + 2];
        final var g = (double) m[2 * MATRIX_ROW];
        final var h = (double) m[2 * MATRIX_ROW + 1];
        final var i = (double) m[2 * MATRIX_ROW + 2];
        final var det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        // a matrix that is not finite gives a determinant that is not negative, or a reflection that is rejected later
        final var mirrored = det < 0.0;
        mesh.setMirrored(mirrored);
        if (mirrored) {
            // first row of the inverse of the matrix whose columns are the axes: (Y x Z) / det
            mirrorAxis[0] = a;
            mirrorAxis[1] = b;
            mirrorAxis[2] = c;
            mirrorNormal[0] = (e * i - f * h) / det;
            mirrorNormal[1] = (f * g - d * i) / det;
            mirrorNormal[2] = (d * h - e * g) / det;
            for (var k = 0; k < MATRIX_ROW; k++) {
                mirrorOrigin[k] = m[MATRIX_ROW * MATRIX_ROW + k];
            }
        }
    }

    /**
     * Reflects the points of a mirrored object through the plane of its local Y and Z axes: the local X coordinate
     * of each point changes its sign.
     *
     * @param coords      coordinates, three floats per point, modified in place.
     * @param vertexCount number of points.
     * @throws GeometryDataException if a reflected coordinate is not finite.
     */
    private void reflect(final float[] coords, final int vertexCount) throws GeometryDataException {
        for (var v = 0; v < vertexCount; v++) {
            final var pos = v * CORNERS;
            var local = 0.0;
            for (var k = 0; k < MATRIX_ROW; k++) {
                local += mirrorNormal[k] * (coords[pos + k] - mirrorOrigin[k]);
            }
            for (var k = 0; k < MATRIX_ROW; k++) {
                final var value = (float) (coords[pos + k] - REFLECTION * local * mirrorAxis[k]);
                if (!Float.isFinite(value)) {
                    throw new GeometryDataException("Non finite coordinate after reflecting a mirrored object");
                }
                coords[pos + k] = value;
            }
        }
    }

    /**
     * Reads a {@code FACE_ARRAY} chunk with its material and smoothing group children.
     *
     * @param fileAccess      file access to read from.
     * @param chunk           chunk being read.
     * @param materialIndices index of each material by name.
     * @param mesh            mesh to store the faces in.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk or one of its children is malformed.
     */
    private void readFaces(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk,
                           final Map<String, Integer> materialIndices, final ThreeDSMesh mesh)
            throws IOException, GeometryDataException {
        ThreeDSChunkReader.require(fileAccess, chunk, COUNT_BYTES);
        final var count = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(fileAccess, chunk, (long) count * FACE_BYTES);

        mesh.ensureFaceCapacity(count);
        final var faces = mesh.getFaces();
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_SIZE / FACE_BYTES);
            readBlock(fileAccess, n * FACE_BYTES);
            for (var i = 0; i < n; i++) {
                final var offset = i * FACE_BYTES;
                final var target = (done + i) * CORNERS;
                faces[target] = Short.toUnsignedInt(buffer.getShort(offset));
                faces[target + 1] = Short.toUnsignedInt(buffer.getShort(offset + Short.BYTES));
                faces[target + 2] = Short.toUnsignedInt(buffer.getShort(offset + 2 * Short.BYTES));
            }
            done += n;
        }
        mesh.setFaceCount(count);
        mesh.setHasGroups(false);
        Arrays.fill(mesh.getMaterials(), 0, count, -1);

        final var end = chunk.getEndStreamPosition();
        while (fileAccess.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(fileAccess, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.MSH_MAT_GROUP -> readMaterialGroup(fileAccess, child, materialIndices, mesh);
                case ThreeDSChunk.SMOOTH_GROUP -> readSmoothGroups(fileAccess, child, mesh);
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(fileAccess, child);
        }
    }

    /**
     * Reads a {@code MSH_MAT_GROUP} chunk.
     *
     * @param fileAccess      file access to read from.
     * @param chunk           chunk being read.
     * @param materialIndices index of each material by name.
     * @param mesh            mesh whose face materials are set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is malformed or a face index is out of range.
     */
    private void readMaterialGroup(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk,
                                   final Map<String, Integer> materialIndices, final ThreeDSMesh mesh)
            throws IOException, GeometryDataException {
        final var materialName = ThreeDSChunkReader.readName(fileAccess, chunk.getEndStreamPosition());
        final int material = materialIndices.getOrDefault(materialName, -1);
        ThreeDSChunkReader.require(fileAccess, chunk, COUNT_BYTES);
        final var count = fileAccess.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(fileAccess, chunk, (long) count * INDEX_BYTES);

        final var faceCount = mesh.getFaceCount();
        final var materials = mesh.getMaterials();
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_SIZE / INDEX_BYTES);
            readBlock(fileAccess, n * INDEX_BYTES);
            for (var i = 0; i < n; i++) {
                final var face = Short.toUnsignedInt(buffer.getShort(i * INDEX_BYTES));
                if (face >= faceCount) {
                    throw new GeometryDataException("Material group refers to face " + face + " of " + faceCount);
                }
                materials[face] = material;
            }
            done += n;
        }
    }

    /**
     * Reads a {@code SMOOTH_GROUP} chunk.
     *
     * @param fileAccess file access to read from.
     * @param chunk      chunk being read.
     * @param mesh       mesh whose smoothing groups are set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk has fewer masks than faces.
     */
    private void readSmoothGroups(final AbstractFileAccess fileAccess, final ThreeDSChunk chunk,
                                  final ThreeDSMesh mesh) throws IOException, GeometryDataException {
        final var faceCount = mesh.getFaceCount();
        ThreeDSChunkReader.require(fileAccess, chunk, (long) faceCount * MASK_BYTES);

        final var groups = mesh.getGroups();
        var done = 0;
        while (done < faceCount) {
            final var n = Math.min(faceCount - done, BLOCK_SIZE / MASK_BYTES);
            readBlock(fileAccess, n * MASK_BYTES);
            for (var i = 0; i < n; i++) {
                groups[done + i] = buffer.getInt(i * MASK_BYTES);
            }
            done += n;
        }
        mesh.setHasGroups(true);
    }

    /**
     * Reads little endian floats in blocks.
     *
     * @param fileAccess file access to read from.
     * @param target     array where floats are stored from index 0.
     * @param count      number of floats to read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data ends prematurely.
     */
    private void readFloats(final AbstractFileAccess fileAccess, final float[] target, final int count)
            throws IOException, GeometryDataException {
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_SIZE / Float.BYTES);
            readBlock(fileAccess, n * Float.BYTES);
            buffer.position(0);
            buffer.asFloatBuffer().get(target, done, n);
            done += n;
        }
    }

    /**
     * Fills the first bytes of the block buffer from the file access.
     *
     * @param fileAccess file access to read from.
     * @param length number of bytes to read, at most {@link #BLOCK_SIZE}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the data ends prematurely.
     */
    private void readBlock(final AbstractFileAccess fileAccess, final int length)
            throws IOException, GeometryDataException {
        var done = 0;
        while (done < length) {
            final var read = fileAccess.read(block, done, length - done);
            if (read <= 0) {
                throw new GeometryDataException("Unexpected end of file");
            }
            done += read;
        }
    }
}
