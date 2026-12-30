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

import com.irurueta.geometry.io.internal.core.AnimationSettings;
import com.irurueta.geometry.io.internal.core.ChunkRestager;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.core.SceneChunks;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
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
 * Reads a JSON file written by {@link JsonWriter}, in the format version 2 (see {@code JsonV2Format}) or in the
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
 * pieces from it. The same file is reused by every chunk, and it is deleted when the reading ends, when it fails, and
 * when {@link #close()} is called or the reading is abandoned. A chunk of a document that does not tell its number of
 * vertices before its first array (version 1) is copied before it is compared with the limit. Using a limit lower
 * than the vertices of a primitive fails with a {@link GeometryDataException}.
 * <p>
 * The reader is unlocked when the last chunk has been read or when any step fails, so {@link #read()} can be called
 * again afterwards.
 * <p>
 * Version 2 documents written with a scene (see {@link GeometryWriter#setScene(Scene)}) can be read keeping their
 * hierarchy when animated reading is enabled with {@link #setAnimationEnabled(boolean)}, as described in
 * {@link AnimatableReader}: {@link #getScene()} gives the scene, with its nodes, skins, cameras, materials and
 * animations, and each chunk has its node, skin, influences and morph targets. Version 1 documents and version 2
 * documents without a scene give no scene. In a static reading of a document with a scene, which is the default, the
 * scene is not parsed and chunks are returned without node, skin, joints nor morph targets, with the arrays and transform
 * that are stored. The scene and its keyframes are held in the heap, so their memory grows with the number of keyframes.
 * <p>
 * The joint palettes of the document are not handed over: joint indices are first resolved to joints of the skin. Then
 * the influences of each vertex are selected or padded if the document has a number other than
 * {@link #getInfluencesPerVertex()}, and palettes are computed when the joints are limited. A chunk that fits in the
 * limit of vertices but uses more joints than the limit is copied to the temporary file to be divided.
 */
public class JsonReader extends GeometryReader implements AnimatableReader {

    /**
     * Last progress notified while reading. Progress never goes back.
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
     * Temporary file where the chunks that exceed the limit of vertices are copied, or null if no reading has
     * started.
     */
    private ChunkStaging staging;

    /**
     * Settings of animated reading.
     */
    private final AnimationSettings animationSettings = new AnimationSettings();

    /**
     * Scene of the last reading, or null if there is none.
     */
    private Scene scene;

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
     * @param f file to be read.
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
     * @param listener listener to be notified of reading progress.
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
     * @param f        file to be read.
     * @param listener listener to be notified of reading progress.
     * @throws IOException if an I/O error occurs.
     */
    public JsonReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
    }

    /**
     * If reader is ready to start reading a file.
     * This is true once a file has been provided.
     *
     * @return true if ready to start reading a file, false otherwise.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Returns the mesh format of this reader.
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

    // CPD-OFF: every animatable reader implements the settings of animated reading of AnimatableReader

    /**
     * Indicates whether animated reading is enabled. It is false by default.
     *
     * @return true if animated reading is enabled, false otherwise.
     * @see AnimatableReader#isAnimationEnabled()
     */
    @Override
    public boolean isAnimationEnabled() {
        return animationSettings.isEnabled();
    }

    /**
     * Enables or disables animated reading. Disabling it also discards the scene of the last reading.
     *
     * @param animationEnabled true to keep the hierarchy of the file, false to flatten it.
     * @throws LockedException if a reading is in progress.
     * @see AnimatableReader#setAnimationEnabled(boolean)
     */
    @Override
    public void setAnimationEnabled(final boolean animationEnabled) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        animationSettings.setEnabled(animationEnabled);
        if (!animationEnabled) {
            scene = null;
        }
    }

    /**
     * Gets the scene of the file, which is available when {@link #read()} returns.
     *
     * @return scene of the last file that has been read, or null if animated reading is not enabled, the file has no
     * scene or no file has been read.
     * @see AnimatableReader#getScene()
     */
    @Override
    public Scene getScene() {
        return scene;
    }

    /**
     * Gets the number of joint influences that each vertex of a skinned chunk has. It is 4 by default.
     *
     * @return number of influences of each vertex, at least 1.
     * @see AnimatableReader#getInfluencesPerVertex()
     */
    @Override
    public int getInfluencesPerVertex() {
        return animationSettings.getInfluencesPerVertex();
    }

    /**
     * Sets the number of joint influences that each vertex of a skinned chunk has, which is only used in animated
     * reading.
     *
     * @param influences number of influences of each vertex, at least 1.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the number is less than 1, or if there is a limit of joints and it is less
     *                                  than 3 times the number.
     * @see AnimatableReader#setInfluencesPerVertex(int)
     */
    @Override
    public void setInfluencesPerVertex(final int influences) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        animationSettings.setInfluencesPerVertex(influences);
    }

    /**
     * Gets the maximum number of joints that a skinned chunk uses.
     *
     * @return maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}, which is the default.
     * @see AnimatableReader#getMaxJointsInChunk()
     */
    @Override
    public int getMaxJointsInChunk() {
        return animationSettings.getMaxJointsInChunk();
    }

    /**
     * Sets the maximum number of joints that a skinned chunk uses, which is only used in animated reading.
     *
     * @param maxJoints maximum number of joints of a chunk, or {@link #UNLIMITED_JOINTS}.
     * @throws LockedException          if a reading is in progress.
     * @throws IllegalArgumentException if the limit is less than 3 times the number of influences of each vertex.
     * @see AnimatableReader#setMaxJointsInChunk(int)
     */
    @Override
    public void setMaxJointsInChunk(final int maxJoints) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        animationSettings.setMaxJointsInChunk(maxJoints);
    }

    // CPD-ON

    /**
     * Starts the reading process of provided file.
     * This method returns a DataChunkIterator to start the iterative process to
     * read a file in small chunks of data.
     *
     * @return a reader iterator to read the file in a step-by-step process.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();
        // the scene of a previous reading is discarded, also if this reading fails
        scene = null;
        lastProgress = 0.0f;

        // do not leave this reader locked if file cannot be read
        final var iterator = readReleasingLockOnFailure(this::startReading);
        scene = iterator.fileScene;
        if (!iterator.hasNext()) {
            // a file without chunks ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Closes the file provided to this reader, and deletes the temporary file used to divide chunks, if any.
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
     * and after the reading ends, fails, is abandoned or the reader is closed.
     */
    Path getStagingPath() {
        return staging == null ? null : staging.getPath();
    }

    /**
     * Abandons the reading process, if any, deleting the temporary file used to divide chunks.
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
     * Reads the structure, the textures, the materials and, in animated reading, the scene, and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private JsonReaderIterator startReading() throws IOException, GeometryDataException {
        final var meshParser = openMeshParser();
        meshParser.readTextures(this::processTexture);
        meshParser.readMaterials();
        meshParser.setAnimationEnabled(animationSettings.isEnabled());
        final var fileScene = animationSettings.isEnabled() ? meshParser.readScene() : null;
        releaseStaging();
        staging = new ChunkStaging();
        return new JsonReaderIterator(meshParser, fileScene, createRestartingIteratorListener());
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
     * Notifies the listener of the progress of the reading, which never goes back.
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
     * Reader iterator in charge of reading the chunks of a document, one by one and in order.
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
         * Node of the chunk being split, or null.
         */
        private SceneNode splitNode;

        /**
         * Skin of the chunk being split, or null.
         */
        private SceneSkin splitSkin;

        /**
         * Scene of the document, or null if it has none or it is not read.
         */
        private final Scene fileScene;

        /**
         * Constructor.
         *
         * @param meshParser             parser of the document, whose textures and materials have been read.
         * @param fileScene              scene of the document, or null.
         * @param iteratorListener       listener to be notified when all chunks have been read.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the chunks are not valid.
         */
        JsonReaderIterator(final JsonGeometryParser meshParser, final Scene fileScene,
                           final DataChunkIteratorListener iteratorListener)
                throws IOException, GeometryDataException {
            this.meshParser = meshParser;
            this.fileScene = fileScene;
            this.iteratorListener = iteratorListener;
            more = meshParser.hasNextChunk();
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return splitter != null || more;
        }

        /**
         * Reads and returns next chunk of data, if available.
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

            // do not leave reader locked if file cannot be read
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
         * Reads next chunk, which is a piece of a stored chunk when this one has more vertices or uses more joints than
         * the limits. The temporary file is deleted if reading fails.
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
         * @return the chunk, or the first piece of it if it has more vertices or uses more joints than the limits.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readFromDocument() throws GeometryDataException, IOException {
            // the user does not want chunks to be divided by vertices when the limit is not set
            final var limited = getMaxVerticesInChunk() != UNLIMITED_VERTICES;
            splitStart = meshParser.getPosition();
            final var result = meshParser.readChunk(getEffectiveMaxVerticesInChunk(), limited ? staging : null);
            more = meshParser.hasNextChunk();
            splitEnd = meshParser.getPosition();
            // null in a static reading and for chunks without animation data
            final var animation = result.animation();
            splitNode = SceneChunks.nodeOf(fileScene, animation);
            splitSkin = SceneChunks.skinOf(fileScene, animation);
            if (result.stored() != null) {
                return startSplitting(result.stored(), animation);
            }

            final var chunk = result.chunk();
            if (animation == null || SceneChunks.adapt(chunk, splitSkin, animationSettings)) {
                SceneChunks.place(chunk, splitNode, splitSkin);
                notifyProgress((float) ((double) splitEnd / file.length()));
                return chunk;
            }

            // the chunk uses too many joints, and the document cannot be read again cheaply to divide it
            final var restaged = ChunkRestager.restage(chunk, animation.node(), animation.skin(), staging);
            return startSplitting(restaged.chunk(), restaged.animation());
        }

        /**
         * Starts returning a chunk of the temporary file in several pieces.
         *
         * @param stored    description of the staged chunk.
         * @param animation description of its animation data, or null.
         * @return first piece.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk startSplitting(final ChunkSplitter.StoredChunk stored, final StoredAnimation animation)
                throws GeometryDataException, IOException {
            splitter = new ChunkSplitter(staging.openFileAccess(), stored, getEffectiveMaxVerticesInChunk());
            if (animation != null) {
                SceneChunks.configure(splitter, animation, animationSettings);
            }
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
            SceneChunks.checkJoints(piece, splitSkin);
            SceneChunks.place(piece, splitNode, splitSkin);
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
