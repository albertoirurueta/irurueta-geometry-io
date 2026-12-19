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

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

/**
 * Loads a JSON file written by {@link JsonWriter}, in the format version 2 (see {@link JsonV2Format}) or in the
 * version 1 that it writes with {@link JsonWriter#VERSION_1}. The version is detected from the start of the file.
 * <p>
 * The structure of the document is read when {@link #load()} is called: textures are delivered to the listener (when
 * it is a {@link JsonLoaderListener}) and materials are read, so that chunks share their material instances (in
 * version 1 each chunk has its own material). Each
 * call to {@link GeometryLoaderIterator#next()} reads a chunk, so memory does not depend on the size of the file. Progress
 * is notified with the position reached in the file, and the end of the document (number of chunks and position of
 * the materials in version 2, and the members that follow the chunks in version 1) is checked when the last chunk has
 * been read.
 * <p>
 * When {@link #getMaxVerticesInChunk()} is not {@link #UNLIMITED_VERTICES}, a chunk with more vertices than the limit
 * is returned in several chunks, as {@link BinaryLoader} does: its arrays are copied by blocks from the document to a
 * temporary file (so a chunk is never held in the heap, whatever its size), and a {@link ChunkSplitter} reads the
 * pieces from it. The same file is reused by every chunk, and it is deleted when the loading ends, when it fails, and
 * when {@link #close()} is called or the loading is abandoned. A chunk of a document that does not tell its number of
 * vertices before its first array (version 1) is copied before it is compared with the limit. Using a limit lower
 * than the vertices of a primitive fails with a {@link LoaderException}.
 * <p>
 * The loader is unlocked when the last chunk has been read or when any step fails, so {@link #load()} can be called
 * again afterwards.
 */
public class JsonLoader extends GeometryLoader {

    /**
     * Number of leading bytes of a file that are inspected to detect a JSON mesh.
     */
    static final int HEAD_SIZE = 64 * 1024;

    /**
     * Key of the format, whose value identifies the files of version 2.
     */
    private static final String FORMAT_KEY = JsonV2Format.KEY_FORMAT;

    /**
     * Key of the textures, which is the first key of the files of version 1.
     */
    private static final String TEXTURES_KEY = JsonV2Format.KEY_TEXTURES;

    /**
     * Key of the chunks.
     */
    private static final String CHUNKS_KEY = JsonV2Format.KEY_CHUNKS;

    /**
     * Key of the identifier of a texture.
     */
    private static final String ID_KEY = JsonV2Format.KEY_ID;

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int BOM_0 = 0xEF;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int BOM_1 = 0xBB;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int BOM_2 = 0xBF;

    /**
     * Mask to get an unsigned byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Length of the UTF-8 byte order mark.
     */
    private static final int BOM_LENGTH = 3;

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
    private JsonStaging staging;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     */
    public JsonLoader() {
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
    public JsonLoader(final File f) throws IOException {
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
    public JsonLoader(final GeometryLoaderListener listener) {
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
    public JsonLoader(final File f, final GeometryLoaderListener listener) throws IOException {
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
     * starts with {@code "id"} (version 1). Only the first {@value #HEAD_SIZE} bytes are inspected, so the rest of the
     * document is not validated until {@link #load()}.
     * Reading starts at the beginning of the file, so this method can be followed by {@link #load()}.
     *
     * @return true if file looks like a JSON mesh, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();

        final var head = readHead();
        return jsonVersion(head, head.length) != 0;
    }

    /**
     * Starts the loading process of provided file.
     * This method returns a GeometryLoaderIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException   raised if this instance is already locked.
     * @throws NotReadyException raised if this instance is not yet ready.
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if file is corrupted or cannot be interpreted.
     */
    @Override
    public GeometryLoaderIterator load() throws LockedException, NotReadyException, IOException, LoaderException {
        prepareLoading();
        lastProgress = 0.0f;

        // do not leave this loader locked if file cannot be loaded
        final var iterator = loadReleasingLockOnFailure(this::startLoading);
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
     * Indicates whether the leading bytes of a file are the start of a JSON mesh. See {@link #isValidFile()}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return true if the bytes look like the start of a JSON mesh, false otherwise.
     */
    static boolean isJsonHead(final byte[] head, final int length) {
        return jsonVersion(head, length) != 0;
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
    void abandonLoading() {
        releaseStaging();
        super.abandonLoading();
    }

    /**
     * Gets the version of the JSON mesh that starts with some bytes. See {@link #isValidFile()}.
     *
     * @param head   leading bytes of a file.
     * @param length number of valid bytes of {@code head}.
     * @return 2 if the bytes start a document of version 2, 1 if they start a document of version 1, or 0 if they
     * are not the start of a JSON mesh.
     */
    static int jsonVersion(final byte[] head, final int length) {
        var pos = hasBom(head, length) ? BOM_LENGTH : 0;
        pos = skipWhiteSpace(head, pos, length);
        if (pos >= length || head[pos] != '{') {
            return 0;
        }
        pos++;

        // version 1 is only a candidate: a later format member means that the document has version 2
        var version = 0;
        var first = true;
        while (true) {
            pos = skipWhiteSpace(head, pos, length);
            if (pos >= length || head[pos] != '"') {
                return version;
            }
            final var keyEnd = skipString(head, pos, length);
            if (keyEnd < 0) {
                return version;
            }
            final var key = new String(head, pos + 1, keyEnd - pos - 2, StandardCharsets.UTF_8);
            pos = skipWhiteSpace(head, keyEnd, length);
            if (pos >= length || head[pos] != ':') {
                return version;
            }
            pos = skipWhiteSpace(head, pos + 1, length);
            if (pos >= length) {
                return version;
            }

            if (FORMAT_KEY.equals(key)) {
                return isFormatName(head, pos, length) ? 2 : version;
            }
            if (first && TEXTURES_KEY.equals(key)) {
                version = isVersion1Textures(head, pos, length) ? 1 : 0;
            }
            first = false;

            final var valueEnd = skipValue(head, pos, length);
            if (valueEnd < 0) {
                return version;
            }
            pos = skipWhiteSpace(head, valueEnd, length);
            if (pos >= length || head[pos] != ',') {
                return version;
            }
            pos++;
        }
    }

    /**
     * Reads the leading bytes of the file, so that its version can be detected. The reader is left at the start of
     * the file.
     *
     * @return the first {@value #HEAD_SIZE} bytes of the file, or all of them if it is shorter.
     * @throws IOException if an I/O error occurs.
     */
    private byte[] readHead() throws IOException {
        final var head = new byte[(int) Math.min(HEAD_SIZE, file.length())];
        reader.seek(0);
        var length = 0;
        while (length < head.length) {
            final var n = reader.read(head, length, head.length - length);
            if (n <= 0) {
                break;
            }
            length += n;
        }
        reader.seek(0);
        return length == head.length ? head : Arrays.copyOf(head, length);
    }

    /**
     * Reads the structure and the textures and the materials, and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if file is corrupted or cannot be interpreted.
     */
    private JsonLoaderIterator startLoading() throws IOException, LoaderException {
        final var meshReader = openMeshReader();
        meshReader.readTextures(this::processTexture);
        meshReader.readMaterials();
        releaseStaging();
        staging = new JsonStaging();
        return new JsonLoaderIterator(meshReader, createRestartingIteratorListener());
    }

    /**
     * Creates the reader for the version of the document, and reads its structure. The start of a document of version
     * 2 whose first member is the textures looks like version 1, so the reader of version 1 checks it.
     *
     * @return reader with the structure already read.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if file is corrupted or cannot be interpreted.
     */
    private JsonGeometryReader openMeshReader() throws IOException, LoaderException {
        final var head = readHead();
        if (jsonVersion(head, head.length) == 1) {
            final var version1Reader = new JsonV1Reader(reader, 0, file.length());
            version1Reader.readStructure();
            if (!version1Reader.isVersion2()) {
                return version1Reader;
            }
        }
        final var version2Reader = new JsonV2Reader(reader, 0, file.length());
        version2Reader.readStructure();
        return version2Reader;
    }

    /**
     * Delivers a texture to the listener, which must be a {@link JsonLoaderListener} to receive it. If there is no
     * suitable listener the texture is skipped. The image is only decoded when the listener provides a file.
     *
     * @param id        id of the texture.
     * @param width     width of the texture, or -1 if it is not known.
     * @param height    height of the texture, or -1 if it is not known.
     * @param remoteUrl remote URL of the texture, or null.
     * @param remoteId  remote id of the texture, or null.
     * @param image     source of the embedded image, or null if the image is not embedded.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the image cannot be decoded or the listener rejects it.
     */
    private void processTexture(final int id, final int width, final int height, final String remoteUrl,
                                final String remoteId, final JsonGeometryReader.ImageSource image)
            throws IOException, LoaderException {
        if (!(listener instanceof final JsonLoaderListener jsonListener)) {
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
                    throw new LoaderException();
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
            listener.onLoadProgressChange(this, lastProgress);
        }
    }

    /**
     * Indicates whether the bytes start with the UTF-8 byte order mark.
     *
     * @param head   bytes to be checked.
     * @param length number of valid bytes.
     * @return true if there is a byte order mark.
     */
    private static boolean hasBom(final byte[] head, final int length) {
        return length >= BOM_LENGTH && (head[0] & BYTE_MASK) == BOM_0 && (head[1] & BYTE_MASK) == BOM_1
                && (head[2] & BYTE_MASK) == BOM_2;
    }

    /**
     * Skips the white space of JSON.
     *
     * @param head   bytes to be checked.
     * @param from   first position to be checked.
     * @param length number of valid bytes.
     * @return position of the first byte that is not white space, or {@code length}.
     */
    private static int skipWhiteSpace(final byte[] head, final int from, final int length) {
        var pos = from;
        while (pos < length && isWhiteSpace(head[pos])) {
            pos++;
        }
        return pos;
    }

    /**
     * Indicates whether a byte is white space of JSON.
     *
     * @param value byte to be checked.
     * @return true if it is a space, tab, line feed or carriage return.
     */
    private static boolean isWhiteSpace(final byte value) {
        return value == ' ' || value == '\t' || value == '\n' || value == '\r';
    }

    /**
     * Skips a string.
     *
     * @param head   bytes to be checked.
     * @param from   position of the opening quote.
     * @param length number of valid bytes.
     * @return position after the closing quote, or -1 if the string is not closed in the bytes.
     */
    private static int skipString(final byte[] head, final int from, final int length) {
        var pos = from + 1;
        while (pos < length) {
            final var value = head[pos];
            if (value == '\\') {
                pos += 2;
            } else if (value == '"') {
                return pos + 1;
            } else {
                pos++;
            }
        }
        return -1;
    }

    /**
     * Skips a value of any type.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte of the value.
     * @param length number of valid bytes.
     * @return position after the value, or -1 if the value is not complete in the bytes.
     */
    private static int skipValue(final byte[] head, final int from, final int length) {
        final var first = head[from];
        if (first == '"') {
            return skipString(head, from, length);
        }

        var pos = from;
        if (first == '{' || first == '[') {
            var depth = 0;
            while (pos < length) {
                final var value = head[pos];
                if (value == '"') {
                    pos = skipString(head, pos, length);
                    if (pos < 0) {
                        return -1;
                    }
                    continue;
                }
                if (value == '{' || value == '[') {
                    depth++;
                } else if (value == '}' || value == ']') {
                    depth--;
                    if (depth == 0) {
                        return pos + 1;
                    }
                }
                pos++;
            }
            return -1;
        }

        // number, true, false or null: it cannot be empty, and it must be followed by something
        while (pos < length && head[pos] != ',' && head[pos] != '}' && head[pos] != ']'
                && !isWhiteSpace(head[pos])) {
            pos++;
        }
        return pos > from && pos < length ? pos : -1;
    }

    /**
     * Indicates whether the value that starts at a position is the name of the format of version 2.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte of the value.
     * @param length number of valid bytes.
     * @return true if the value is the name of the format.
     */
    private static boolean isFormatName(final byte[] head, final int from, final int length) {
        return startsWith(head, from, length, '"' + JsonV2Format.FORMAT_NAME + '"');
    }

    /**
     * Indicates whether the value that starts at a position is the array of textures of a version 1 file: it is
     * empty and followed by the chunks, or its first element starts with the id.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte of the value.
     * @param length number of valid bytes.
     * @return true if the value is the array of textures of a version 1 file.
     */
    private static boolean isVersion1Textures(final byte[] head, final int from, final int length) {
        if (head[from] != '[') {
            return false;
        }
        var pos = skipWhiteSpace(head, from + 1, length);
        if (pos >= length) {
            return false;
        }
        if (head[pos] == ']') {
            pos = skipWhiteSpace(head, pos + 1, length);
            if (pos >= length || head[pos] != ',') {
                return false;
            }
            pos = skipWhiteSpace(head, pos + 1, length);
            return startsWith(head, pos, length, '"' + CHUNKS_KEY + '"');
        }
        if (head[pos] != '{') {
            return false;
        }
        pos = skipWhiteSpace(head, pos + 1, length);
        return startsWith(head, pos, length, '"' + ID_KEY + '"');
    }

    /**
     * Indicates whether the bytes at a position are some text.
     *
     * @param head   bytes to be checked.
     * @param from   position of the first byte to be compared.
     * @param length number of valid bytes.
     * @param text   ASCII text to be found.
     * @return true if the text is found.
     */
    private static boolean startsWith(final byte[] head, final int from, final int length, final String text) {
        if (from + text.length() > length) {
            return false;
        }
        for (var i = 0; i < text.length(); i++) {
            if (head[from + i] != text.charAt(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Loader iterator in charge of loading the chunks of a document, one by one and in order.
     */
    private class JsonLoaderIterator implements GeometryLoaderIterator {

        /**
         * Reader of the document.
         */
        private final JsonGeometryReader meshReader;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final GeometryLoaderIteratorListener iteratorListener;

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
         * @param meshReader       reader of the document, whose textures and materials have been read.
         * @param iteratorListener listener to be notified when all chunks have been read.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if the chunks are not valid.
         */
        JsonLoaderIterator(final JsonGeometryReader meshReader, final GeometryLoaderIteratorListener iteratorListener)
                throws IOException, LoaderException {
            this.meshReader = meshReader;
            this.iteratorListener = iteratorListener;
            more = meshReader.hasNextChunk();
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
         * @throws LoaderException       if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        @Override
        public DataChunk next() throws NotAvailableException, LoaderException, IOException {
            if (!hasNext()) {
                throw new NotAvailableException();
            }

            // do not leave loader locked if file cannot be read
            final var chunk = readReleasingLockOnFailure(this::readNextChunk);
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
         * @throws LoaderException if file data is corrupt or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws LoaderException, IOException {
            try {
                return splitter != null ? nextPiece() : readFromDocument();
            } catch (final IOException | LoaderException | RuntimeException e) {
                splitter = null;
                releaseStaging();
                throw e;
            }
        }

        /**
         * Reads a chunk from the document, and looks up the following one.
         *
         * @return the chunk, or the first piece of it if it has more vertices than the limit.
         * @throws LoaderException if file data is corrupt or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private DataChunk readFromDocument() throws LoaderException, IOException {
            // the user does not want chunks to be divided when the limit is not set
            final var limited = getMaxVerticesInChunk() != UNLIMITED_VERTICES;
            splitStart = meshReader.getPosition();
            final var result = meshReader.readChunk(getEffectiveMaxVerticesInChunk(), limited ? staging : null);
            more = meshReader.hasNextChunk();
            splitEnd = meshReader.getPosition();
            if (result.stored() == null) {
                notifyProgress((float) ((double) splitEnd / file.length()));
                return result.chunk();
            }

            splitter = new ChunkSplitter(staging.openReader(), result.stored(), getEffectiveMaxVerticesInChunk());
            return nextPiece();
        }

        /**
         * Reads the next piece of the staged chunk that is being divided.
         *
         * @return next piece.
         * @throws LoaderException if file data is corrupt or cannot be understood.
         * @throws IOException     if an I/O error occurs.
         */
        private DataChunk nextPiece() throws LoaderException, IOException {
            final var piece = splitter.next();
            final var done = splitStart + (splitEnd - splitStart) * splitter.getProgress();
            notifyProgress((float) (done / file.length()));
            if (!splitter.hasNext()) {
                splitter = null;
                staging.closeReader();
            }
            return piece;
        }
    }
}
