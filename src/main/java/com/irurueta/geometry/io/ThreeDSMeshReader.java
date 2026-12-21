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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Map;

/**
 * Reads the triangle mesh of an {@code N_TRI_OBJECT} chunk of a 3D Studio (3DS) file into a {@link ThreeDSMesh}.
 * Large arrays are read in blocks through a reused buffer, and every count is checked against the bytes left in its
 * chunk before reading, so a malformed file cannot request huge allocations. Coordinates are kept as stored (they are
 * already in world space); the mesh matrix is only used to reverse the winding of mirrored objects.
 */
final class ThreeDSMeshReader {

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
     * Reused buffer of bytes.
     */
    private final byte[] block = new byte[BLOCK_SIZE];

    /**
     * Little endian view of {@link #block}.
     */
    private final ByteBuffer buffer = ByteBuffer.wrap(block).order(ByteOrder.LITTLE_ENDIAN);

    /**
     * Reads the children of a triangle mesh chunk. The reader must be right after the header of the chunk, and is left
     * at the end of the chunk.
     *
     * @param reader          reader to read from.
     * @param triObject       the {@code N_TRI_OBJECT} chunk.
     * @param name            name of the object.
     * @param materialIndices index of each material by name.
     * @param mesh            mesh where data is stored; it is reset first and its arrays are reused.
     * @return true if the object has points and faces, false otherwise.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if a chunk is malformed, a coordinate is not finite, a face refers to a point that does
     *                         not exist, a material group refers to a face that does not exist or the smoothing
     *                         groups are fewer than the faces.
     */
    boolean read(final AbstractFileReaderAndWriter reader, final ThreeDSChunk triObject, final String name,
                 final Map<String, Integer> materialIndices, final ThreeDSMesh mesh)
            throws IOException, LoaderException {
        mesh.reset();
        mesh.setName(name);

        final var end = triObject.getEndStreamPosition();
        var texCount = -1;
        while (reader.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(reader, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.POINT_ARRAY -> readPoints(reader, child, mesh);
                case ThreeDSChunk.TEX_VERTS -> texCount = readTexCoords(reader, child, mesh);
                case ThreeDSChunk.MESH_MATRIX -> readMatrix(reader, child, mesh);
                case ThreeDSChunk.FACE_ARRAY -> readFaces(reader, child, materialIndices, mesh);
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(reader, child);
        }
        ThreeDSChunkReader.skip(reader, triObject);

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
                throw new LoaderException("Face index " + faces[i] + " out of range of " + vertexCount + " points");
            }
        }
        if (mesh.isMirrored()) {
            for (var i = 0; i < length; i += CORNERS) {
                final var tmp = faces[i + 1];
                faces[i + 1] = faces[i + 2];
                faces[i + 2] = tmp;
            }
        }
        return true;
    }

    /**
     * Reads a {@code POINT_ARRAY} chunk.
     *
     * @param reader reader to read from.
     * @param chunk  chunk being read.
     * @param mesh   mesh to store the points in.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is too short or a coordinate is not finite.
     */
    private void readPoints(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk, final ThreeDSMesh mesh)
            throws IOException, LoaderException {
        ThreeDSChunkReader.require(reader, chunk, COUNT_BYTES);
        final var count = reader.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(reader, chunk, (long) count * POSITION_BYTES);

        mesh.ensureCoordsCapacity(count);
        final var coords = mesh.getCoords();
        readFloats(reader, coords, count * CORNERS);
        for (var i = 0; i < count * CORNERS; i++) {
            if (!Float.isFinite(coords[i])) {
                throw new LoaderException("Non finite coordinate in chunk at position "
                        + chunk.getStartStreamPosition());
            }
        }
        mesh.setVertexCount(count);
    }

    /**
     * Reads a {@code TEX_VERTS} chunk.
     *
     * @param reader reader to read from.
     * @param chunk  chunk being read.
     * @param mesh   mesh to store the texture coordinates in.
     * @return number of texture coordinates read.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is too short.
     */
    private int readTexCoords(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk,
                              final ThreeDSMesh mesh) throws IOException, LoaderException {
        ThreeDSChunkReader.require(reader, chunk, COUNT_BYTES);
        final var count = reader.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(reader, chunk, (long) count * TEX_COORD_BYTES);

        mesh.ensureTexCoordsCapacity(count);
        readFloats(reader, mesh.getTexCoords(), count * TEX_COORD_FLOATS);
        return count;
    }

    /**
     * Reads a {@code MESH_MATRIX} chunk and tells whether it mirrors the object.
     *
     * @param reader reader to read from.
     * @param chunk  chunk being read.
     * @param mesh   mesh whose mirrored flag is set.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is too short.
     */
    private void readMatrix(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk,
                            final ThreeDSMesh mesh) throws IOException, LoaderException {
        ThreeDSChunkReader.require(reader, chunk, MATRIX_BYTES);
        readBlock(reader, MATRIX_BYTES);
        final var m = new float[MATRIX_ROW * MATRIX_ROW];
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
        mesh.setMirrored(det < 0.0);
    }

    /**
     * Reads a {@code FACE_ARRAY} chunk with its material and smoothing group children.
     *
     * @param reader          reader to read from.
     * @param chunk           chunk being read.
     * @param materialIndices index of each material by name.
     * @param mesh            mesh to store the faces in.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk or one of its children is malformed.
     */
    private void readFaces(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk,
                           final Map<String, Integer> materialIndices, final ThreeDSMesh mesh)
            throws IOException, LoaderException {
        ThreeDSChunkReader.require(reader, chunk, COUNT_BYTES);
        final var count = reader.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(reader, chunk, (long) count * FACE_BYTES);

        mesh.ensureFaceCapacity(count);
        final var faces = mesh.getFaces();
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_SIZE / FACE_BYTES);
            readBlock(reader, n * FACE_BYTES);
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
        while (reader.getPosition() < end) {
            final var child = ThreeDSChunkReader.readChild(reader, end);
            switch (child.getChunkId()) {
                case ThreeDSChunk.MSH_MAT_GROUP -> readMaterialGroup(reader, child, materialIndices, mesh);
                case ThreeDSChunk.SMOOTH_GROUP -> readSmoothGroups(reader, child, mesh);
                default -> {
                    // unknown chunks are skipped below
                }
            }
            ThreeDSChunkReader.skip(reader, child);
        }
    }

    /**
     * Reads a {@code MSH_MAT_GROUP} chunk.
     *
     * @param reader          reader to read from.
     * @param chunk           chunk being read.
     * @param materialIndices index of each material by name.
     * @param mesh            mesh whose face materials are set.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk is malformed or a face index is out of range.
     */
    private void readMaterialGroup(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk,
                                   final Map<String, Integer> materialIndices, final ThreeDSMesh mesh)
            throws IOException, LoaderException {
        final var materialName = ThreeDSChunkReader.readName(reader, chunk.getEndStreamPosition());
        final int material = materialIndices.getOrDefault(materialName, -1);
        ThreeDSChunkReader.require(reader, chunk, COUNT_BYTES);
        final var count = reader.readUnsignedShort(EndianType.LITTLE_ENDIAN_TYPE);
        ThreeDSChunkReader.require(reader, chunk, (long) count * INDEX_BYTES);

        final var faceCount = mesh.getFaceCount();
        final var materials = mesh.getMaterials();
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_SIZE / INDEX_BYTES);
            readBlock(reader, n * INDEX_BYTES);
            for (var i = 0; i < n; i++) {
                final var face = Short.toUnsignedInt(buffer.getShort(i * INDEX_BYTES));
                if (face >= faceCount) {
                    throw new LoaderException("Material group refers to face " + face + " of " + faceCount);
                }
                materials[face] = material;
            }
            done += n;
        }
    }

    /**
     * Reads a {@code SMOOTH_GROUP} chunk.
     *
     * @param reader reader to read from.
     * @param chunk  chunk being read.
     * @param mesh   mesh whose smoothing groups are set.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the chunk has fewer masks than faces.
     */
    private void readSmoothGroups(final AbstractFileReaderAndWriter reader, final ThreeDSChunk chunk,
                                  final ThreeDSMesh mesh) throws IOException, LoaderException {
        final var faceCount = mesh.getFaceCount();
        ThreeDSChunkReader.require(reader, chunk, (long) faceCount * MASK_BYTES);

        final var groups = mesh.getGroups();
        var done = 0;
        while (done < faceCount) {
            final var n = Math.min(faceCount - done, BLOCK_SIZE / MASK_BYTES);
            readBlock(reader, n * MASK_BYTES);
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
     * @param reader reader to read from.
     * @param target array where floats are stored from index 0.
     * @param count  number of floats to read.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the data ends prematurely.
     */
    private void readFloats(final AbstractFileReaderAndWriter reader, final float[] target, final int count)
            throws IOException, LoaderException {
        var done = 0;
        while (done < count) {
            final var n = Math.min(count - done, BLOCK_SIZE / Float.BYTES);
            readBlock(reader, n * Float.BYTES);
            buffer.position(0);
            buffer.asFloatBuffer().get(target, done, n);
            done += n;
        }
    }

    /**
     * Fills the first bytes of the block buffer from the reader.
     *
     * @param reader reader to read from.
     * @param length number of bytes to read, at most {@link #BLOCK_SIZE}.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the data ends prematurely.
     */
    private void readBlock(final AbstractFileReaderAndWriter reader, final int length)
            throws IOException, LoaderException {
        var done = 0;
        while (done < length) {
            final var read = reader.read(block, done, length - done);
            if (read <= 0) {
                throw new LoaderException("Unexpected end of file");
            }
            done += read;
        }
    }
}
