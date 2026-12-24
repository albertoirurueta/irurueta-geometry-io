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

import com.irurueta.geometry.io.ThreeDSChunk;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Fluent builder of small 3D Studio (3DS) files for tests. Everything is written little endian into memory and chunk
 * sizes are computed automatically, unless a raw chunk forces its size to build malformed files.
 */
public final class ThreeDSTestFileBuilder {

    /**
     * Value used as the size of a raw chunk to indicate that the size must be computed.
     */
    public static final long COMPUTED_SIZE = -1L;

    /**
     * Version written in the version chunks.
     */
    private static final int VERSION = 3;

    /**
     * Number of floats of a mesh matrix.
     */
    private static final int MATRIX_LENGTH = 12;

    /**
     * Bytes written for each float or unsigned 32-bit value.
     */
    private static final int FOUR_BYTES = 4;

    /**
     * Chunks written inside the mesh data chunk (materials, objects and raw chunks).
     */
    private final List<byte[]> dataChunks = new ArrayList<>();

    /**
     * Chunks written after the mesh data chunk (keyframer and raw chunks).
     */
    private final List<byte[]> trailingChunks = new ArrayList<>();

    /**
     * Adds a material.
     *
     * @param material material to add.
     * @return this instance.
     */
    public ThreeDSTestFileBuilder material(final MaterialSpec material) {
        dataChunks.add(material.build());
        return this;
    }

    /**
     * Adds an object with a triangle mesh.
     *
     * @param object object to add.
     * @return this instance.
     */
    public ThreeDSTestFileBuilder object(final ObjectSpec object) {
        dataChunks.add(object.build());
        return this;
    }

    /**
     * Adds a camera object, which readers must skip.
     *
     * @param name name of the camera.
     * @return this instance.
     */
    public ThreeDSTestFileBuilder camera(final String name) {
        final var camera = chunk(ThreeDSChunk.N_CAMERA, new byte[MATRIX_LENGTH * FOUR_BYTES]);
        dataChunks.add(chunk(ThreeDSChunk.NAMED_OBJECT, concat(name(name), camera)));
        return this;
    }

    /**
     * Adds a keyframer chunk with some content, which readers must skip.
     *
     * @return this instance.
     */
    public ThreeDSTestFileBuilder keyframer() {
        final var inner = chunk(ThreeDSChunk.NULL_CHUNK, new byte[]{1, 2, 3, 4});
        trailingChunks.add(chunk(ThreeDSChunk.KFDATA, inner));
        return this;
    }

    /**
     * Adds a raw chunk after the mesh data chunk, directly under the main chunk.
     *
     * @param id      identifier of the chunk.
     * @param size    size to write, or {@link #COMPUTED_SIZE} to write the real one.
     * @param content bytes after the header.
     * @return this instance.
     */
    public ThreeDSTestFileBuilder rawChunk(final int id, final long size, final byte[] content) {
        trailingChunks.add(chunk(id, size, content));
        return this;
    }

    /**
     * Adds a raw chunk inside the mesh data chunk.
     *
     * @param id      identifier of the chunk.
     * @param size    size to write, or {@link #COMPUTED_SIZE} to write the real one.
     * @param content bytes after the header.
     * @return this instance.
     */
    public ThreeDSTestFileBuilder rawDataChunk(final int id, final long size, final byte[] content) {
        dataChunks.add(chunk(id, size, content));
        return this;
    }

    /**
     * Builds the content of the file.
     *
     * @return bytes of the file.
     */
    public byte[] build() {
        final var version = chunk(ThreeDSChunk.M3D_VERSION, uint(VERSION));
        final var meshVersion = chunk(ThreeDSChunk.MESH_VERSION, uint(VERSION));
        final var data = chunk(ThreeDSChunk.MDATA, concat(meshVersion, concat(dataChunks)));
        return chunk(ThreeDSChunk.M3DMAGIC, concat(version, data, concat(trailingChunks)));
    }

    /**
     * Writes the file.
     *
     * @param path path of the file to write.
     * @throws IOException if an I/O error occurs.
     */
    public void write(final Path path) throws IOException {
        Files.write(path, build());
    }

    /**
     * Builds a chunk whose size is computed.
     *
     * @param id      identifier of the chunk.
     * @param content bytes after the header.
     * @return bytes of the chunk.
     */
    public static byte[] chunk(final int id, final byte[] content) {
        return chunk(id, COMPUTED_SIZE, content);
    }

    /**
     * Builds a chunk.
     *
     * @param id      identifier of the chunk.
     * @param size    size to write, or {@link #COMPUTED_SIZE} to write the real one.
     * @param content bytes after the header.
     * @return bytes of the chunk.
     */
    public static byte[] chunk(final int id, final long size, final byte[] content) {
        final var realSize = size == COMPUTED_SIZE ? ThreeDSChunkReader.HEADER_SIZE + content.length : size;
        final var buffer = ByteBuffer.allocate(ThreeDSChunkReader.HEADER_SIZE + content.length)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort((short) id);
        buffer.putInt((int) realSize);
        buffer.put(content);
        return buffer.array();
    }

    /**
     * Encodes a zero-terminated name as ISO-8859-1.
     *
     * @param name name to encode.
     * @return bytes of the name, including the zero byte.
     */
    static byte[] name(final String name) {
        final var bytes = name.getBytes(StandardCharsets.ISO_8859_1);
        final var result = new byte[bytes.length + 1];
        System.arraycopy(bytes, 0, result, 0, bytes.length);
        return result;
    }

    /**
     * Encodes an unsigned 16-bit value.
     *
     * @param value value to encode.
     * @return two little endian bytes.
     */
    static byte[] ushort(final int value) {
        return ByteBuffer.allocate(2).order(ByteOrder.LITTLE_ENDIAN).putShort((short) value).array();
    }

    /**
     * Encodes an unsigned 32-bit value.
     *
     * @param value value to encode.
     * @return four little endian bytes.
     */
    static byte[] uint(final long value) {
        return ByteBuffer.allocate(FOUR_BYTES).order(ByteOrder.LITTLE_ENDIAN).putInt((int) value).array();
    }

    /**
     * Encodes floats.
     *
     * @param values values to encode.
     * @return little endian bytes.
     */
    static byte[] floats(final float... values) {
        final var buffer = ByteBuffer.allocate(values.length * FOUR_BYTES).order(ByteOrder.LITTLE_ENDIAN);
        for (final var value : values) {
            buffer.putFloat(value);
        }
        return buffer.array();
    }

    /**
     * Concatenates arrays of bytes.
     *
     * @param arrays arrays to concatenate.
     * @return concatenated bytes.
     */
    static byte[] concat(final byte[]... arrays) {
        return concat(List.of(arrays));
    }

    /**
     * Concatenates arrays of bytes.
     *
     * @param arrays arrays to concatenate.
     * @return concatenated bytes.
     */
    static byte[] concat(final List<byte[]> arrays) {
        final var out = new ByteArrayOutputStream();
        for (final var array : arrays) {
            out.writeBytes(array);
        }
        return out.toByteArray();
    }

    /**
     * Description of a material.
     */
    public static final class MaterialSpec {

        /**
         * Chunks inside the material entry.
         */
        private final List<byte[]> chunks = new ArrayList<>();

        /**
         * Creates a material.
         *
         * @param name name of the material.
         */
        public MaterialSpec(final String name) {
            chunks.add(chunk(ThreeDSChunk.MAT_NAME, name(name)));
        }

        /**
         * Sets a colour stored as three bytes.
         *
         * @param materialChunkId chunk that holds the colour (e.g. {@link ThreeDSChunk#MAT_DIFFUSE}).
         * @param colorChunkId    colour chunk ({@link ThreeDSChunk#COLOR_24} or {@link ThreeDSChunk#LIN_COLOR_24}).
         * @param r               red, 0 to 255.
         * @param g               green, 0 to 255.
         * @param b               blue, 0 to 255.
         * @return this instance.
         */
        public MaterialSpec color24(final int materialChunkId, final int colorChunkId, final int r, final int g,
                             final int b) {
            final var color = chunk(colorChunkId, new byte[]{(byte) r, (byte) g, (byte) b});
            chunks.add(chunk(materialChunkId, color));
            return this;
        }

        /**
         * Sets the file name of the texture map.
         *
         * @param fileName file name of the image.
         * @return this instance.
         */
        public MaterialSpec textureMap(final String fileName) {
            final var mapName = chunk(ThreeDSChunk.MAT_MAPNAME, name(fileName));
            chunks.add(chunk(ThreeDSChunk.MAT_TEXMAP, mapName));
            return this;
        }

        /**
         * Sets a colour stored as three floats.
         *
         * @param materialChunkId chunk that holds the colour (e.g. {@link ThreeDSChunk#MAT_DIFFUSE}).
         * @param colorChunkId    colour chunk ({@link ThreeDSChunk#COLOR_F} or {@link ThreeDSChunk#LIN_COLOR_F}).
         * @param r               red, 0 to 1.
         * @param g               green, 0 to 1.
         * @param b               blue, 0 to 1.
         * @return this instance.
         */
        MaterialSpec colorF(final int materialChunkId, final int colorChunkId, final float r, final float g,
                            final float b) {
            chunks.add(chunk(materialChunkId, chunk(colorChunkId, floats(r, g, b))));
            return this;
        }

        /**
         * Sets a percentage stored as an unsigned 16-bit integer.
         *
         * @param materialChunkId chunk that holds the percentage ({@link ThreeDSChunk#MAT_SHININESS} or
         *                        {@link ThreeDSChunk#MAT_TRANSPARENCY}).
         * @param percentage      value from 0 to 100.
         * @return this instance.
         */
        MaterialSpec percentage(final int materialChunkId, final int percentage) {
            chunks.add(chunk(materialChunkId, chunk(ThreeDSChunk.INT_PERCENTAGE, ushort(percentage))));
            return this;
        }

        /**
         * Sets a percentage stored as a float.
         *
         * @param materialChunkId chunk that holds the percentage ({@link ThreeDSChunk#MAT_SHININESS} or
         *                        {@link ThreeDSChunk#MAT_TRANSPARENCY}).
         * @param percentage      value from 0 to 1.
         * @return this instance.
         */
        MaterialSpec percentageF(final int materialChunkId, final float percentage) {
            chunks.add(chunk(materialChunkId, chunk(ThreeDSChunk.FLOAT_PERCENTAGE, floats(percentage))));
            return this;
        }

        /**
         * Marks the material as two-sided.
         *
         * @return this instance.
         */
        MaterialSpec twoSided() {
            chunks.add(chunk(ThreeDSChunk.MAT_TWO_SIDE, new byte[0]));
            return this;
        }

        /**
         * Builds the material entry chunk.
         *
         * @return bytes of the chunk.
         */
        private byte[] build() {
            return chunk(ThreeDSChunk.MAT_ENTRY, concat(chunks));
        }
    }

    /**
     * Description of a named object with a triangle mesh.
     */
    public static final class ObjectSpec {

        /**
         * Name of the object.
         */
        private final String objectName;

        /**
         * Positions, three floats per vertex.
         */
        private final float[] points;

        /**
         * Vertex indices, three per face.
         */
        private final int[] faces;

        /**
         * Texture coordinates, two floats per vertex, or null.
         */
        private float[] texCoords;

        /**
         * Matrix, twelve floats, or null.
         */
        private float[] matrix;

        /**
         * Smoothing groups, one per face, or null.
         */
        private long[] smoothGroups;

        /**
         * Material groups.
         */
        private final List<byte[]> materialGroups = new ArrayList<>();

        /**
         * Creates an object.
         *
         * @param name   name of the object.
         * @param points positions, three floats per vertex.
         * @param faces  vertex indices, three per face.
         */
        public ObjectSpec(final String name, final float[] points, final int[] faces) {
            this.objectName = name;
            this.points = points;
            this.faces = faces;
        }

        /**
         * Sets the texture coordinates.
         *
         * @param values two floats per vertex.
         * @return this instance.
         */
        public ObjectSpec texCoords(final float... values) {
            texCoords = values;
            return this;
        }

        /**
         * Sets the smoothing groups.
         *
         * @param values one mask per face.
         * @return this instance.
         */
        public ObjectSpec smoothGroups(final long... values) {
            smoothGroups = values;
            return this;
        }

        /**
         * Adds a group of faces that use a material.
         *
         * @param materialName name of the material.
         * @param faceIndices  indices of the faces.
         * @return this instance.
         */
        public ObjectSpec materialGroup(final String materialName, final int... faceIndices) {
            final var out = new ByteArrayOutputStream();
            out.writeBytes(name(materialName));
            out.writeBytes(ushort(faceIndices.length));
            for (final var index : faceIndices) {
                out.writeBytes(ushort(index));
            }
            materialGroups.add(chunk(ThreeDSChunk.MSH_MAT_GROUP, out.toByteArray()));
            return this;
        }

        /**
         * Sets the mesh matrix.
         *
         * @param values twelve floats: 3x3 rows and then the translation.
         * @return this instance.
         */
        ObjectSpec matrix(final float... values) {
            matrix = values;
            return this;
        }

        /**
         * Builds the named object chunk.
         *
         * @return bytes of the chunk.
         */
        private byte[] build() {
            final var mesh = new ArrayList<byte[]>();
            mesh.add(chunk(ThreeDSChunk.POINT_ARRAY, concat(ushort(points.length / 3), floats(points))));
            if (texCoords != null) {
                mesh.add(chunk(ThreeDSChunk.TEX_VERTS, concat(ushort(texCoords.length / 2), floats(texCoords))));
            }
            if (matrix != null) {
                mesh.add(chunk(ThreeDSChunk.MESH_MATRIX, floats(matrix)));
            }

            final var faceCount = faces.length / 3;
            final var faceData = new ByteArrayOutputStream();
            faceData.writeBytes(ushort(faceCount));
            for (var i = 0; i < faceCount; i++) {
                faceData.writeBytes(ushort(faces[3 * i]));
                faceData.writeBytes(ushort(faces[3 * i + 1]));
                faceData.writeBytes(ushort(faces[3 * i + 2]));
                faceData.writeBytes(ushort(0));
            }
            for (final var group : materialGroups) {
                faceData.writeBytes(group);
            }
            if (smoothGroups != null) {
                final var smooth = new ByteArrayOutputStream();
                for (final var mask : smoothGroups) {
                    smooth.writeBytes(uint(mask));
                }
                faceData.writeBytes(chunk(ThreeDSChunk.SMOOTH_GROUP, smooth.toByteArray()));
            }
            mesh.add(chunk(ThreeDSChunk.FACE_ARRAY, faceData.toByteArray()));

            final var triObject = chunk(ThreeDSChunk.N_TRI_OBJECT, concat(mesh));
            return chunk(ThreeDSChunk.NAMED_OBJECT, concat(name(objectName), triObject));
        }
    }
}
