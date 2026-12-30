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

import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.Scene;
import com.irurueta.geometry.io.internal.core.Base64Sink;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
import java.io.IOException;

/**
 * Parser of a JSON mesh document, whatever its version: {@link JsonV1Parser} reads version 1 and
 * {@link JsonV2Parser} reads version 2 (see {@link JsonV2Format}).
 * <p>
 * The document is read in the order that a reader needs: {@link #readStructure()} checks the document and finds where
 * the textures and the chunks are, {@link #readTextures(TextureHandler)} and {@link #readMaterials()} read them, and
 * {@link #hasNextChunk()} and {@link #readChunk()} read one chunk each time. Every violation of the format is
 * reported as a {@link GeometryDataException}. Instances are not thread safe, and the textures and materials must not
 * be read while chunks are being iterated.
 */
public interface JsonGeometryParser {

    /**
     * Gets the position of the next byte to be read by the parser, which can be used to notify the progress.
     *
     * @return position in the file access.
     */
    long getPosition();

    /**
     * Gets the number of chunks declared by the document.
     *
     * @return declared number of chunks, or -1 if it is not declared.
     */
    long getChunkCount();

    /**
     * Gets the number of materials declared by the document.
     *
     * @return declared number of materials, or -1 if it is not declared.
     */
    long getMaterialCount();

    /**
     * Gets the number of textures declared by the document.
     *
     * @return declared number of textures, or -1 if it is not declared.
     */
    long getTextureCount();

    /**
     * Gets the declared minimum corner of the global bounding box. In version 1 it is only known when the end of the
     * chunks has been reached.
     *
     * @return array with 3 values, or null if it is not declared.
     */
    float[] getMinCorner();

    /**
     * Gets the declared maximum corner of the global bounding box. In version 1 it is only known when the end of the
     * chunks has been reached.
     *
     * @return array with 3 values, or null if it is not declared.
     */
    float[] getMaxCorner();

    /**
     * Indicates if the footer was used by {@link #readStructure()}, so that the chunks were not scanned.
     *
     * @return true if the chunks were skipped by jumping to the materials. It is always false in version 1, which
     * does not have a footer.
     */
    boolean isFooterUsed();

    /**
     * Checks the document and finds the textures and the chunks, keeping their positions. The chunks are not read.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document is not valid.
     */
    void readStructure() throws IOException, GeometryDataException;

    /**
     * Reads the textures, passing each one to the handler.
     *
     * @param handler handler of the textures.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a texture is not valid, the number of textures is not the declared one, or the
     *                               handler fails.
     * @throws IllegalStateException if the structure has not been read or chunks are being iterated.
     */
    void readTextures(TextureHandler handler) throws IOException, GeometryDataException;

    /**
     * Reads the materials that are stored apart from the chunks (version 2). It must be called before
     * {@link #hasNextChunk()}. In version 1 there are none, because each chunk has its own material.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if a material is not valid or the number of materials is not the declared one.
     * @throws IllegalStateException if the structure has not been read or chunks are being iterated.
     */
    void readMaterials() throws IOException, GeometryDataException;

    /**
     * Indicates if there is another chunk. The first call starts the iteration, and the call that returns false
     * checks the end of the document.
     *
     * @return true if {@link #readChunk()} can be called.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunks or the end of the document are not valid.
     * @throws IllegalStateException if the structure or the materials have not been read.
     */
    boolean hasNextChunk() throws IOException, GeometryDataException;

    /**
     * Enables or disables the reading of the animation data of chunks (node, skin, joint palette, influences and morph
     * targets), which is disabled by default, so that those members are skipped. It must be set before reading the
     * chunks. Version 1 does not have animation data.
     *
     * @param animationEnabled true to read the animation data of chunks.
     */
    void setAnimationEnabled(boolean animationEnabled);

    /**
     * Reads the next chunk. {@link #hasNextChunk()} must have returned true.
     *
     * @return the chunk, which is consistent: array lengths, indices and colours have been checked.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    DataChunk readChunk() throws IOException, GeometryDataException;

    /**
     * Reads the next chunk, which is not returned whole when it has more vertices than a limit: its arrays are copied
     * by blocks to the staging file (so they are never held in the heap) and the description of the stored chunk is
     * returned, to be divided by a {@link ChunkSplitter} over {@link ChunkStaging#openFileAccess()}.
     * {@link #hasNextChunk()} must have returned true. A chunk whose number of vertices is not known before its first
     * array (version 1, or a document written by hand) is staged and then compared with the limit.
     *
     * @param maxVertices maximum number of vertices of a chunk that is returned whole.
     * @param staging     staging file, or null to return every chunk whole.
     * @return the chunk, or the description of the staged chunk. Exactly one of the two is not null.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the chunk is not valid.
     */
    ChunkResult readChunk(int maxVertices, ChunkStaging staging) throws IOException, GeometryDataException;

    /**
     * Reads the scene of the document. {@link #readMaterials()} must have been called. Only version 2 stores scenes.
     *
     * @return the scene, or null if the document does not have one.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the scene is not valid.
     * @throws IllegalStateException if the structure or the materials have not been read, or chunks are being
     *                               iterated.
     */
    default Scene readScene() throws IOException, GeometryDataException {
        return null;
    }

    /**
     * Result of reading a chunk with a limit of vertices.
     *
     * @param chunk  chunk that fits in the limit, or null if it has been staged.
     * @param stored description of the staged chunk, whose arrays are in the staging file, or null if the chunk
     *               has been returned whole.
     * @param animation animation data of the chunk, or null if animated reading is disabled or the chunk has none. For
     *                  a chunk held in the heap only its node and skin are meaningful, because the rest is in the
     *                  chunk. For a staged chunk it also has its palette and the locations of its arrays.
     */
    record ChunkResult(DataChunk chunk, ChunkSplitter.StoredChunk stored, StoredAnimation animation) {

        /**
         * Constructor of a chunk without animation data.
         *
         * @param chunk  chunk held in the heap, or null if it has been staged.
         * @param stored description of the staged chunk, or null.
         */
        ChunkResult(final DataChunk chunk, final ChunkSplitter.StoredChunk stored) {
            this(chunk, stored, null);
        }
    }

    /**
     * Handler of the textures stored in a document.
     */
    @FunctionalInterface
    interface TextureHandler {

        /**
         * Called for each texture.
         *
         * @param id        id of the texture.
         * @param width     width of the texture, or -1 if it is not known.
         * @param height    height of the texture, or -1 if it is not known.
         * @param remoteUrl remote URL of the texture, or null.
         * @param remoteId  remote id of the texture, or null.
         * @param image     source of the embedded image, which can be copied by blocks while this method runs, or
         *                  null if the image is not embedded.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the texture cannot be processed.
         */
        void onTexture(int id, int width, int height, String remoteUrl, String remoteId, ImageSource image)
                throws IOException, GeometryDataException;
    }

    /**
     * Source of the bytes of an embedded image.
     */
    @FunctionalInterface
    interface ImageSource {

        /**
         * Decodes the image, giving its bytes to the sink by blocks.
         *
         * @param sink receives the bytes of the image.
         * @return number of bytes of the image.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the image is not valid base64, or the sink fails.
         */
        long copyTo(Base64Sink sink) throws IOException, GeometryDataException;
    }
}
