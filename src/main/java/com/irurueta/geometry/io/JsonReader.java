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
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.json.JsonGeometryParser;
import com.irurueta.geometry.io.internal.json.JsonHeadScanner;
import com.irurueta.geometry.io.internal.json.JsonV1Parser;
import com.irurueta.geometry.io.internal.json.JsonV2Parser;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Loads a JSON file written by {@link JsonWriter}, in the format version 2 (see {@code JsonV2Format}) or in the
 * version 1 that it writes with {@link JsonWriter#VERSION_1}. The version is detected from the start of the file.
 * <p>
 * The structure of the document is read when {@link #read()} is called: textures are delivered to the listener (when
 * it is a {@link JsonReaderListener}) and materials are read, so that chunks share their material instances (in
 * version 1 each chunk has its own material). Each
 * call to {@link DataChunkIterator#next()} reads a chunk, so memory depends on the largest chunk and not on the size of
 * the file (by default chunks have no limit of vertices; set one with {@link #setMaxVerticesInChunk(int)} to bound the
 * memory of large chunks). Progress is notified with the position reached in the file, and the end of the document
 * (number of chunks and position of the materials in version 2, and the members that follow the chunks in version 1) is
 * checked when the last chunk has been read.
 * <p>
 * When {@link #getMaxVerticesInChunk()} is not {@link #UNLIMITED_VERTICES}, a chunk with more vertices than the limit
 * is returned in several chunks, as {@link BinaryReader} does: its arrays are copied by blocks from the document to a
 * temporary file (so a chunk is never held in the heap, whatever its size), and a {@link ChunkSplitter} reads the
 * pieces from it. The same file is reused by every chunk, and it is deleted when the loading ends, when it fails, and
 * when {@link #close()} is called or the loading is abandoned. A chunk of a document that does not tell its number of
 * vertices before its first array (version 1) is copied before it is compared with the limit. Using a limit lower
 * than the vertices of a primitive fails with a {@link GeometryDataException}.
 * <p>
 * The loader is unlocked when the last chunk has been read or when any step fails, so {@link #read()} can be called
 * again afterwards.
 */
public class JsonReader extends GeometryReader {

    /**
     * Last progress notified while loading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Remote URL of the last texture delivered to the listener, or null if it has none.
     */
    private String textureRemoteUrl;

    /**
     * Remote identifier of the last texture delivered to the listener, or null if it has none.
     */
    private String textureRemoteId;

    /**
     * Temporary file where the chunks that exceed the limit of vertices are copied, or null if no loading has
     * started.
     */
    private ChunkStaging staging;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     */
    public JsonReader() {
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public JsonReader(final File f) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param listener listener to be notified of loading progress.
     */
    public JsonReader(final GeometryReaderListener listener) {
        super(listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress.
     * @throws IOException if an I/O error occurs.
     */
    public JsonReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * If loader is ready to start loading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start loading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the mesh format of this loader.
     *
     * @return {@link GeometryFormat#JSON}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.JSON;
    }

    /**
     * Determines if the file looks like a JSON mesh written by this library: after white space and an optional byte
     * order mark, there is an object with the member {@code "format":"irurueta-geometry-io"} (version 2), or whose
     * first key is {@code "textures"} with an empty array followed by {@code "chunks"} or with a first element that
     * starts with {@code "id"} (version 1). Only the first {@value JsonHeadScanner#HEAD_SIZE} bytes are inspected, so
     * the rest of the document is not validated until {@link #read()}.
     * Reading starts at the beginning of the file, so this method can be followed by {@link #read()}.
     *
     * @return true if file looks like a JSON mesh, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();

        final var head = readHead();
        return JsonHeadScanner.jsonVersion(head, head.length) != 0;
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        lastProgress = 0.0f;

        // do not leave this loader locked if file cannot be loaded
        final var iterator = readReleasingLockOnFailure(this::startReading);
        if (!iterator.hasNext()) {
            // a file without chunks ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Closes the file provided to this loader, and deletes the temporary file used to divide chunks, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseStaging();
        super.close();
    }

    /**
     * Gets the remote URL of the texture that is being delivered to the listener, so that a writer knows it before the
     * image is written.
     *
     * @return remote URL, or null if the texture has none.
     */
    String getTextureRemoteUrl() {
        return textureRemoteUrl;
    }

    /**
     * Gets the remote identifier of the texture that is being delivered to the listener, so that a writer knows it
     * before the image is written.
     *
     * @return remote identifier, or null if the texture has none.
     */
    String getTextureRemoteId() {
        return textureRemoteId;
    }

    /**
     * Gets the temporary file used to divide chunks.
     *
     * @return path of the file, or null if it does not exist, which is the case when no chunk has been divided yet,
     * and after the loading ends, fails, is abandoned or the loader is closed.
     */
    Path getStagingPath() {
        return staging == null ? null : staging.getPath();
    }

    /**
     * Abandons the loading process, if any, deleting the temporary file used to divide chunks.
     */
    @Override
    void abandonReading() {
        releaseStaging();
        super.abandonReading();
    }

    /**
     * Reads the leading bytes of the file, so that its version can be detected. The file access is left at the start of
     * the file.
     *
     * @return the first {@value JsonHeadScanner#HEAD_SIZE} bytes of the file, or all of them if it is shorter.
     * @throws IOException if an I/O error occurs.
     */
    private byte[] readHead() throws IOException {
        final var head = new byte[(int) Math.min(JsonHeadScanner.HEAD_SIZE, file.length())];
        fileAccess.seek(0);
        var length = 0;
        while (length < head.length) {
            final var n = fileAccess.read(head, length, head.length - length);
            if (n <= 0) {
                break;
            }
            length += n;
        }
        fileAccess.seek(0);
        return length == head.length ? head : Arrays.copyOf(head, length);
    }

    /**
     * Reads the structure and the textures and the materials, and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private JsonReaderIterator startReading() throws IOException, GeometryDataException {
        final var meshParser = openMeshParser();
        meshParser.readTextures(this::processTexture);
        meshParser.readMaterials();
        releaseStaging();
        staging = new ChunkStaging();
        return new JsonReaderIterator(meshParser, createRestartingIteratorListener());
    }

    /**
     * Creates the parser for the version of the document, and reads its structure. The start of a document of version
     * 2 whose first member is the textures looks like version 1, so the parser of version 1 checks it.
     *
     * @return parser with the structure already read.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private JsonGeometryParser openMeshParser() throws IOException, GeometryDataException {
        final var head = readHead();
        if (JsonHeadScanner.jsonVersion(head, head.length) == 1) {
            final var version1Parser = new JsonV1Parser(fileAccess, 0, file.length());
            version1Parser.readStructure();
            if (!version1Parser.isVersion2()) {
                return version1Parser;
            }
        }
        final var version2Parser = new JsonV2Parser(fileAccess, 0, file.length());
        version2Parser.readStructure();
        return version2Parser;
    }

    /**
     * Delivers a texture to the listener, which must be a {@link JsonReaderListener} to receive it. If there is no
     * suitable listener the texture is skipped. The image is only decoded when the listener provides a file.
     *
     * @param id        id of the texture.
     * @param width     width of the texture, or -1 if it is not known.
     * @param height    height of the texture, or -1 if it is not known.
     * @param remoteUrl remote URL of the texture, or null.
     * @param remoteId  remote id of the texture, or null.
     * @param image     source of the embedded image, or null if the image is not embedded.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be decoded or the listener rejects it.
     */
    private void processTexture(final int id, final int width, final int height, final String remoteUrl,
                                final String remoteId, final JsonGeometryParser.ImageSource image)
            throws IOException, GeometryDataException {
        if (!(listener instanceof final JsonReaderListener jsonListener)) {
            return;
        }

        textureRemoteUrl = remoteUrl;
        textureRemoteId = remoteId;
        if (image != null) {
            // request file where texture will be stored
            final var texFile = jsonListener.onTextureReceived(this, id, width, height);
            if (texFile != null) {
                try (var outStream = Files.newOutputStream(texFile.toPath())) {
                    image.copyTo((block, length) -> outStream.write(block, 0, length));
                }

                // texture could not be processed
                if (!jsonListener.onTextureDataAvailable(this, texFile, id, width, height)) {
                    throw new GeometryDataException();
                }
            }
        }

        if (remoteUrl != null || remoteId != null) {
            jsonListener.onRemoteTexture(this, id, width, height, remoteUrl, remoteId);
        }
    }

    /**
     * Deletes the temporary file where chunks are copied, if it exists.
     */
    private void releaseStaging() {
        if (staging != null) {
            staging.close();
            staging = null;
        }
    }

    /**
     * Notifies the listener of the progress of the loading, which never goes back.
     *
     * @param progress progress, between 0 and 1.
     */
    private void notifyProgress(final float progress) {
        lastProgress = Math.max(lastProgress, progress);
        if (listener != null) {
            listener.onReadProgressChange(this, lastProgress);
        }
    }

    /**
     * Loader iterator in charge of loading the chunks of a document, one by one and in order.
     */
    private class JsonReaderIterator implements DataChunkIterator {

        /**
         * Parser of the document.
         */
        private final JsonGeometryParser meshParser;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Indicates if there is another chunk. It is looked up after each chunk, so the end of the document is
         * checked when the last chunk is returned.
         */
        private boolean more;

        /**
         * Splitter of the staged chunk that is being returned in several chunks, or null if the next chunk is read
         * from the document.
         */
        private ChunkSplitter splitter;

        /**
         * Position of the document where the chunk being split starts.
         */
        private long splitStart;

        /**
         * Position of the document where the chunk being split ends.
         */
        private long splitEnd;

        /**
         * Constructor.
         *
         * @param meshParser             parser of the document, whose textures and materials have been read.
         * @param iteratorListener       listener to be notified when all chunks have been read.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the chunks are not valid.
         */
        JsonReaderIterator(final JsonGeometryParser meshParser, final DataChunkIteratorListener iteratorListener)
                throws IOException, GeometryDataException {
            this.meshParser = meshParser;
            this.iteratorListener = iteratorListener;
            more = meshParser.hasNextChunk();
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return splitter != null || more;
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave loader locked if file cannot be read
            final var chunk = readChunkReleasingLockOnFailure(this::readNextChunk);
            if (!hasNext()) {
                finish();
            }
            return chunk;
        }

        /**
         * Notifies that the iterator has finished. Materials, counts and bounding box are stored after the chunks
         * and have already been read, so progress is completed here.
         */
        void finish() {
            releaseStaging();
            notifyProgress(1.0f);
            iteratorListener.onIteratorFinished(this);
        }

        /**
         * Reads next chunk, which is a piece of a stored chunk when this one has more vertices than the limit. The
         * temporary file is deleted if reading fails.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            try {
                return splitter != null ? nextPiece() : readFromDocument();
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                splitter = null;
                releaseStaging();
                throw e;
            }
        }

        /**
         * Reads a chunk from the document, and looks up the following one.
         *
         * @return the chunk, or the first piece of it if it has more vertices than the limit.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readFromDocument() throws GeometryDataException, IOException {
            // the user does not want chunks to be divided when the limit is not set
            final var limited = getMaxVerticesInChunk() != UNLIMITED_VERTICES;
            splitStart = meshParser.getPosition();
            final var result = meshParser.readChunk(getEffectiveMaxVerticesInChunk(), limited ? staging : null);
            more = meshParser.hasNextChunk();
            splitEnd = meshParser.getPosition();
            if (result.stored() == null) {
                notifyProgress((float) ((double) splitEnd / file.length()));
                return result.chunk();
            }

            splitter = new ChunkSplitter(staging.openFileAccess(), result.stored(), getEffectiveMaxVerticesInChunk());
            return nextPiece();
        }

        /**
         * Reads the next piece of the staged chunk that is being divided.
         *
         * @return next piece.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk nextPiece() throws GeometryDataException, IOException {
            final var piece = splitter.next();
            final var done = splitStart + (splitEnd - splitStart) * splitter.getProgress();
            notifyProgress((float) (done / file.length()));
            if (!splitter.hasNext()) {
                splitter = null;
                staging.closeFileAccess();
            }
            return piece;
        }
    }
}
