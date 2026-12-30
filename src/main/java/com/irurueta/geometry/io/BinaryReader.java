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

import com.irurueta.geometry.io.internal.binary.BinaryV3Decoder;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.core.AnimationSettings;
import com.irurueta.geometry.io.internal.core.ChunkSplitter;
import com.irurueta.geometry.io.internal.core.SceneChunks;
import com.irurueta.geometry.io.internal.core.StoredAnimation;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;

/**
 * Reads a custom binary file implemented for this library.
 * The binary format has been created to keep 3D data in a more compact way than
 * other formats.
 * <p>
 * Version 3 files written with a scene (see {@link GeometryWriter#setScene(Scene)}) can be read keeping their hierarchy
 * when animated reading is enabled with {@link #setAnimationEnabled(boolean)}, as described in
 * {@link AnimatableReader}: {@link #getScene()} gives the scene, with its nodes, skins, cameras, materials and
 * animations, and each chunk has its node, skin, influences and morph targets. Version 2 files and version 3 files
 * without a scene give no scene. In a static reading of a file with a scene, which is the default, the scene is not
 * read and chunks are returned without node, skin, joints nor morph targets, with the arrays and transform that are
 * stored. The scene and its keyframes are held in the heap, so their memory grows with the number of keyframes.
 * <p>
 * The joint palettes of the file are not handed over: joint indices are first resolved to joints of the skin. Then the
 * influences of each vertex are selected or padded if the file has a number other than
 * {@link #getInfluencesPerVertex()}, and palettes are computed when the joints are limited.
 */
public class BinaryReader extends GeometryReader implements AnimatableReader {

    /**
     * Buffer size to read input file.
     */
    public static final int BUFFER_SIZE = 1024;

    /**
     * Version number of the binary format supported by this class.
     */
    private static final byte SUPPORTED_VERSION = 2;

    /**
     * Version number of the binary format that has a magic sequence of bytes.
     */
    private static final int VERSION_3 = BinaryV3Format.VERSION;

    /**
     * Value of the detected version when it is not recognised.
     */
    private static final int UNKNOWN_VERSION = 0;

    /**
     * Number of bytes required to determine the bounding box of a chunk or
     * the whole 3D object (which are 2 3D points = 2x3 coordinates =
     * 6 floats * 4 bytes per float).
     */
    private static final int BOUNDING_BYTES_SIZE = 6 * Float.BYTES;

    /**
     * Number of coordinates of each vertex.
     */
    private static final int XYZ_COMPONENTS = 3;

    /**
     * Number of texture coordinates of each vertex.
     */
    private static final int UV_COMPONENTS = 2;

    /**
     * Iterator to read binary data in small chunks.
     * Usually data is divided in chunks that can be directly loaded by
     * graphic layers such as OpenGL.
     */
    private BinaryReaderIterator readerIterator;

    /**
     * Version of the format detected in the file, or {@link #UNKNOWN_VERSION}
     * if there is no file or it is not recognised.
     */
    private int version;

    /**
     * Last progress notified while reading a version 3 file or splitting a chunk. The arrays of a chunk are not read
     * in the order they are stored, so it is kept to never notify a lower value.
     */
    private float lastProgress;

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
    public BinaryReader() {
        readerIterator = null;
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
        version = UNKNOWN_VERSION;
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param f file to be read.
     * @throws IOException if an I/O error occurs.
     */
    public BinaryReader(final File f) throws IOException {
        super(f);
        readerIterator = null;
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
        version = UNKNOWN_VERSION;
        detectVersion();
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #UNLIMITED_VERTICES},
     * so chunks are returned as stored in the file.
     *
     * @param listener listener to be notified of reading progress.
     */
    public BinaryReader(final GeometryReaderListener listener) {
        super(listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
        version = UNKNOWN_VERSION;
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
    public BinaryReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
        readerIterator = null;
        internalSetMaxVerticesInChunk(UNLIMITED_VERTICES);
        version = UNKNOWN_VERSION;
        detectVersion();
    }

    /**
     * Sets the file to be read and detects its version, which is returned
     * by {@link #getGeometryFormat()}.
     *
     * @param f file to be read.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public void setFile(final File f) throws LockedException, IOException {
        super.setFile(f);
        detectVersion();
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
     * Returns the mesh format of the file of this reader, which is
     * {@link GeometryFormat#BINARY3} if the file has the magic bytes of the binary
     * version 3 or if there is no file yet, and {@link GeometryFormat#BINARY2} otherwise.
     *
     * @return mesh format of the file of this reader.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return !hasFile() || version == VERSION_3
                ? GeometryFormat.BINARY3 : GeometryFormat.BINARY2;
    }

    /**
     * Determines if provided file is a valid file that can be read by this
     * reader.
     * For version 3 files the magic bytes, version, byte order, sizes, the
     * table of contents and the length of the file are checked. For version 2
     * files only the version is checked.
     * Reading starts at the beginning of the file, so this method can be
     * followed by {@link #read()}.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();

        detectVersion();
        if (version == VERSION_3) {
            try {
                createV3Decoder().readHeader();
                return true;
            } catch (final GeometryDataException e) {
                return false;
            }
        }
        return version == SUPPORTED_VERSION;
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
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }

        // the scene of a previous reading is discarded, also if this reading fails
        scene = null;
        detectVersion();
        if (version == VERSION_3) {
            return readV3();
        }

        // check file validity by reading its version
        if (!isValidFile()) {
            throw new GeometryDataException();
        }

        // skip version byte
        fileAccess.seek(Byte.BYTES);

        setLocked(true);
        lastProgress = 0.0f;
        if (listener != null) {
            listener.onReadStart(this);
        }

        // do not leave this reader locked if file cannot be read
        readReleasingLockOnFailure(() -> {
            readTextures();
            return null;
        });

        readerIterator = new BinaryReaderIterator(this);
        readerIterator.setListener(new DataChunkIteratorListenerImpl(this));
        return readerIterator;
    }

    /**
     * Starts the reading process of a version 3 file.
     *
     * @return a reader iterator to read the file in a step-by-step process.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private DataChunkIterator readV3() throws IOException, GeometryDataException {
        final var v3Decoder = createV3Decoder();
        v3Decoder.setAnimationEnabled(animationSettings.isEnabled());
        v3Decoder.readHeader();

        setLocked(true);
        lastProgress = 0.0f;
        if (listener != null) {
            listener.onReadStart(this);
        }

        // do not leave this reader locked if file cannot be read
        final var fileScene = readReleasingLockOnFailure(() -> {
            v3Decoder.readMaterials();
            final var result = animationSettings.isEnabled() ? v3Decoder.readScene() : null;
            v3Decoder.readTextures(this::processTexture);
            return result;
        });
        scene = fileScene;

        final var iterator = new BinaryV3ReaderIterator(v3Decoder, new DataChunkIteratorListenerImpl(this));
        if (!iterator.hasNext()) {
            // a file without chunks ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Creates the decoder of version 3 files for the current file.
     *
     * @return decoder of version 3 files.
     */
    private BinaryV3Decoder createV3Decoder() {
        return new BinaryV3Decoder(fileAccess, file.length(), this::notifyProgress);
    }

    /**
     * Detects the version of the format of the current file, by looking at its
     * first bytes, and leaves the file access at the start of the file.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void detectVersion() throws IOException {
        version = UNKNOWN_VERSION;

        final var head = new byte[BinaryV3Format.MAGIC_LENGTH];
        fileAccess.seek(0);
        final var n = fileAccess.read(head, 0, head.length);
        if (n == head.length && Arrays.equals(head, BinaryV3Format.magic())) {
            version = VERSION_3;
        } else if (n >= 1 && head[0] == SUPPORTED_VERSION) {
            version = SUPPORTED_VERSION;
        }
        fileAccess.seek(0);
    }

    /**
     * Notifies the listener of the progress of the reading, which never goes
     * back.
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
     * Notifies the listener of the progress of the reading while a stored chunk
     * is returned in several chunks.
     *
     * @param offset   position of the stored chunk in the file.
     * @param size     size of the stored chunk in bytes.
     * @param fraction part of the stored chunk already returned, between 0 and 1.
     */
    private void notifySplitProgress(final long offset, final long size, final double fraction) {
        notifyProgress((float) ((offset + size * fraction) / file.length()));
    }

    /**
     * Reads textures until no more textures are available.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private void readTextures() throws IOException, GeometryDataException {
        // read textures until no more textures are available
        while (fileAccess.readBoolean()) {
            // texture data follows
            final var texId = fileAccess.readInt();
            final var texWidth = fileAccess.readInt();
            final var texHeight = fileAccess.readInt();
            final var texLength = fileAccess.readLong();
            final var textureFileStartPos = fileAccess.getPosition();

            // check that at least texLength bytes remain otherwise file is
            // incomplete or corrupted
            if (texLength < 0
                    || texLength > file.length() - textureFileStartPos) {
                throw new GeometryDataException();
            }

            processTexture(texId, texWidth, texHeight, texLength);
        }
    }

    /**
     * Delivers the image of a texture to the listener, which must be a
     * {@link BinaryReaderListener} to receive it. The file access must be at the
     * first byte of the image. If there is no suitable listener, or it does
     * not provide a file, the image is skipped.
     *
     * @param texId     id of the texture.
     * @param texWidth  width of the texture.
     * @param texHeight height of the texture.
     * @param texLength length of the image, in bytes.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener
     *                               rejects it.
     */
    private void processTexture(final int texId, final int texWidth, final int texHeight, final long texLength)
            throws IOException, GeometryDataException {
        // notify that texture data is available
        if (listener instanceof final BinaryReaderListener readerListener) {

            // request file where texture will be stored
            final var texFile = readerListener.onTextureReceived(this, texId, texWidth, texHeight);

            if (texFile != null) {
                // write texture data at provided file
                final var buffer = new byte[BUFFER_SIZE];

                var counter = 0L;
                try (var outStream = Files.newOutputStream(texFile.toPath())) {
                    while (counter < texLength) {
                        final var len = (int) Math.min(BUFFER_SIZE, texLength - counter);
                        final var n = fileAccess.read(buffer, 0, len);
                        if (n <= 0) {
                            break;
                        }
                        outStream.write(buffer, 0, n);
                        counter += n;
                    }

                    outStream.flush();
                }

                if (counter != texLength) {
                    throw new GeometryDataException();
                }

                // notify that texture data has been written to provided file
                final var valid = readerListener.onTextureDataAvailable(this, texFile, texId, texWidth,
                        texHeight);
                // texture processing couldn't be correctly done
                if (!valid) {
                    throw new GeometryDataException();
                }
            } else {
                // skip to end of texture file in case that listener
                // didn't provide a file to write texture data
                fileAccess.skip(texLength);
            }
        } else {
            // skip to end of texture file in case that there is no listener
            fileAccess.skip(texLength);
        }
    }

    /**
     * Internal listener to be notified when reading process finishes.
     * This listener is used to free resources when reading process finishes.
     */
    private class DataChunkIteratorListenerImpl implements DataChunkIteratorListener {

        /**
         * Reference to GeometryReader reading binary file.
         */
        private final BinaryReader reader;

        /**
         * Constructor.
         *
         * @param reader reference to GeometryReader.
         */
        DataChunkIteratorListenerImpl(final BinaryReader reader) {
            this.reader = reader;
        }

        /**
         * Method to be notified when the reading process finishes.
         *
         * @param iterator iterator reading the file in chunks.
         */
        @Override
        public void onIteratorFinished(final DataChunkIterator iterator) {
            // because iterator is finished, we should allow subsequent calls to
            // read method

            // on subsequent calls
            if (listener != null) {
                listener.onReadEnd(reader);
            }
            setLocked(false);
        }
    }

    /**
     * Reader iterator in charge of reading file data in small chunks.
     * Usually data is divided in chunks small enough that can be directly
     * loaded by graphical layers such as OpenGL (which has a limit of 65535
     * indices when using Vertex Buffer Objects, which increase graphical
     * performance).
     */
    private class BinaryReaderIterator implements DataChunkIterator {

        /**
         * Reference to reader reading binary file.
         */
        private final BinaryReader reader;

        /**
         * Reference to the listener of this reader iterator. This listener will
         * be notified when the reading process finishes so that resources can
         * be freed.
         */
        private DataChunkIteratorListener listener;

        /**
         * Splitter of the stored chunk being returned in several chunks, or
         * null if the next chunk is read from the file as it is stored.
         */
        private ChunkSplitter splitter;

        /**
         * Position of the file after the chunk being split.
         */
        private long resumePosition;

        /**
         * Position of the arrays of the stored chunk being split.
         */
        private long splitOffset;

        /**
         * Constructor.
         *
         * @param reader reference to reader reading binary file.
         */
        BinaryReaderIterator(final BinaryReader reader) {
            this.reader = reader;
            listener = null;
            splitter = null;
        }

        /**
         * Method to set listener of this reader iterator.
         * This listener will be notified when the reading process finishes.
         *
         * @param listener listener of this reader iterator.
         */
        public void setListener(final DataChunkIteratorListener listener) {
            this.listener = listener;
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            if (splitter != null) {
                return true;
            }
            try {
                return !fileAccess.isEndOfStream();
            } catch (final IOException e) {
                return false;
            }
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
            return readChunkReleasingLockOnFailure(splitter != null ? this::readNextPiece : this::readNextChunk);
        }

        /**
         * Reads next chunk of data.
         *
         * @return next chunk of data.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            // read chunk size
            final var chunkSize = fileAccess.readInt();

            // ensure that chunk size is positive, otherwise file is corrupted
            if (chunkSize < 0) {
                throw new GeometryDataException();
            }

            // get position of start of chunk
            final var chunkStartPos = fileAccess.getPosition();

            // position of end of chunk
            final var chunkEndPos = chunkStartPos + chunkSize;

            // check that at least chunkSize bytes remain otherwise file is
            // incomplete or corrupted
            final var fileLength = file.length();
            if (chunkEndPos > fileLength) {
                throw new GeometryDataException();
            }

            final var chunk = new DataChunk();

            // ----- MATERIAL ------
            if (fileAccess.readBoolean()) {
                // material is available
                final var materialId = fileAccess.readInt();

                final var material = new Material();
                chunk.setMaterial(material);
                material.setId(materialId);

                if (fileAccess.readBoolean()) {
                    // ambient color is available
                    byte b;
                    // red
                    b = fileAccess.readByte();
                    material.setAmbientRedColor((short) Byte.toUnsignedInt(b));
                    // green
                    b = fileAccess.readByte();
                    material.setAmbientGreenColor((short) Byte.toUnsignedInt(b));
                    // blue
                    b = fileAccess.readByte();
                    material.setAmbientBlueColor((short) Byte.toUnsignedInt(b));
                }

                if (fileAccess.readBoolean()) {
                    // diffuse color is available
                    // red
                    var b = fileAccess.readByte();
                    material.setDiffuseRedColor((short) Byte.toUnsignedInt(b));
                    // green
                    b = fileAccess.readByte();
                    material.setDiffuseGreenColor((short) Byte.toUnsignedInt(b));
                    // blue
                    b = fileAccess.readByte();
                    material.setDiffuseBlueColor((short) Byte.toUnsignedInt(b));
                }

                if (fileAccess.readBoolean()) {
                    // specular color is available
                    // red
                    var b = fileAccess.readByte();
                    material.setSpecularRedColor((short) Byte.toUnsignedInt(b));
                    // green
                    b = fileAccess.readByte();
                    material.setSpecularGreenColor((short) Byte.toUnsignedInt(b));
                    // blue
                    b = fileAccess.readByte();
                    material.setSpecularBlueColor((short) Byte.toUnsignedInt(b));
                }

                if (fileAccess.readBoolean()) {
                    // specular coefficient is available
                    material.setSpecularCoefficient(fileAccess.readFloat());
                }

                if (fileAccess.readBoolean()) {
                    // ambient texture map is available
                    final var textureId = fileAccess.readInt();
                    final var tex = new Texture(textureId);
                    material.setAmbientTextureMap(tex);

                    tex.setWidth(fileAccess.readInt());
                    tex.setHeight(fileAccess.readInt());
                }

                if (fileAccess.readBoolean()) {
                    // diffuse texture map is available
                    final var textureId = fileAccess.readInt();
                    final var tex = new Texture(textureId);
                    material.setDiffuseTextureMap(tex);

                    tex.setWidth(fileAccess.readInt());
                    tex.setHeight(fileAccess.readInt());
                }

                if (fileAccess.readBoolean()) {
                    // specular texture map is available
                    final var textureId = fileAccess.readInt();
                    final var tex = new Texture(textureId);
                    material.setSpecularTextureMap(tex);

                    tex.setWidth(fileAccess.readInt());
                    tex.setHeight(fileAccess.readInt());
                }

                if (fileAccess.readBoolean()) {
                    // alpha texture map is available
                    final var textureId = fileAccess.readInt();
                    final var tex = new Texture(textureId);
                    material.setAlphaTextureMap(tex);

                    tex.setWidth(fileAccess.readInt());
                    tex.setHeight(fileAccess.readInt());
                }

                if (fileAccess.readBoolean()) {
                    // bump texture map is available
                    final var textureId = fileAccess.readInt();
                    final var tex = new Texture(textureId);
                    material.setBumpTextureMap(tex);

                    tex.setWidth(fileAccess.readInt());
                    tex.setHeight(fileAccess.readInt());
                }

                if (fileAccess.readBoolean()) {
                    // transparency is available
                    final var b = fileAccess.readByte();
                    material.setTransparency((short) Byte.toUnsignedInt(b));
                }

                if (fileAccess.readBoolean()) {
                    // illumination is available
                    final var value = fileAccess.readInt();
                    material.setIllumination(Illumination.forValue(value));
                }
            }

            // ---- COORDS -------

            // read coords size
            final var coordsSizeInBytes = fileAccess.readInt();

            // ensure that coords size is positive, otherwise file is corrupted
            if (coordsSizeInBytes < 0) {
                throw new GeometryDataException();
            }
            // if size in bytes is not multiple of float size (4 bytes), then
            // file is corrupted
            if (coordsSizeInBytes % Float.BYTES != 0) {
                throw new GeometryDataException();
            }

            // a stored chunk with more vertices than the limit is returned in several chunks
            if (coordsSizeInBytes / (XYZ_COMPONENTS * Float.BYTES) > getEffectiveMaxVerticesInChunk()) {
                return startSplitting(chunk.getMaterial(), chunkEndPos, coordsSizeInBytes);
            }

            // if coords are available
            if (coordsSizeInBytes > 0) {
                // ensure that coords fit within chunk, otherwise file is
                // corrupted
                if (fileAccess.getPosition() + coordsSizeInBytes > chunkEndPos) {
                    throw new GeometryDataException();
                }

                // get number of floats in coords
                final var coordsLength = coordsSizeInBytes / Float.BYTES;

                // read coordsSize bytes into array of floats
                final var coords = new float[coordsLength];
                final var bytes = new byte[coordsSizeInBytes];
                fileAccess.read(bytes);
                final var bytesBuffer = ByteBuffer.wrap(bytes);
                final var floatBuffer = bytesBuffer.asFloatBuffer();
                floatBuffer.get(coords);

                chunk.setVerticesCoordinatesData(coords);

                // compute progress
                if (reader.listener != null) {
                    reader.listener.onReadProgressChange(reader,
                            (float) fileAccess.getPosition() / (float) file.length());
                }
            }

            // ----- COLORS ------

            // read colors size
            final var colorsSizeInBytes = fileAccess.readInt();

            // ensure that colors size is positive, otherwise file is corrupted
            if (colorsSizeInBytes < 0) {
                throw new GeometryDataException();
            }

            // each color data is stored in a byte, so there is no need to check size multiplicity

            // if colors are available
            if (colorsSizeInBytes > 0) {
                // ensure that colors fit within chunk, otherwise file is corrupted
                if (fileAccess.getPosition() + colorsSizeInBytes > chunkEndPos) {
                    throw new GeometryDataException();
                }

                // read colorSizeInBytes into array of shorts (conversion
                // must be done from unsigned bytes to shorts, as java does not
                // support unsigned bytes values
                final var colors = new short[colorsSizeInBytes];
                final var bytes = new byte[colorsSizeInBytes];
                fileAccess.read(bytes);
                for (var i = 0; i < colorsSizeInBytes; i++) {
                    // convert signed bytes into unsigned bytes stored in shorts
                    colors[i] = (short) Byte.toUnsignedInt(bytes[i]);
                }
                chunk.setColorData(colors);

                // read color components
                chunk.setColorComponents(fileAccess.readInt());

                // compute progress
                if (reader.listener != null) {
                    reader.listener.onReadProgressChange(reader,
                            (float) fileAccess.getPosition() / (float) file.length());
                }
            }

            // ------ INDICES ------

            // read indices size
            final var indicesSizeInBytes = fileAccess.readInt();

            // ensure that indices size is positive, otherwise file is corrupted
            if (indicesSizeInBytes < 0) {
                throw new GeometryDataException();
            }
            // if size in bytes is not multiple of float size (4 bytes), then file is corrupted
            if (indicesSizeInBytes % Short.BYTES != 0) {
                throw new GeometryDataException();
            }

            // if indices are available
            if (indicesSizeInBytes > 0) {
                // ensure that indices fit within chunk, otherwise file is corrupted
                if (fileAccess.getPosition() + indicesSizeInBytes > chunkEndPos) {
                    throw new GeometryDataException();
                }

                // get number of shorts in indices
                final var indicesLength = indicesSizeInBytes / Short.BYTES;

                // read coordsSize bytes into array of floats
                final var indices = new int[indicesLength];
                final var bytes = new byte[indicesSizeInBytes];
                fileAccess.read(bytes);
                int firstByte;
                int secondByte;
                var counter = 0;
                for (var i = 0; i < indicesLength; i++) {
                    firstByte = Byte.toUnsignedInt(bytes[counter]);
                    counter++;
                    secondByte = Byte.toUnsignedInt(bytes[counter]);
                    counter++;
                    indices[i] = firstByte << Byte.SIZE | secondByte;
                }
                chunk.setIndicesData(indices);

                // compute progress
                if (reader.listener != null) {
                    reader.listener.onReadProgressChange(reader,
                            (float) fileAccess.getPosition() / (float) file.length());
                }
            }

            // -------- TEXTURE COORDS --------

            // read texture coords size
            final var texCoordsSizeInBytes = fileAccess.readInt();

            // ensure that texture coords size is positive, otherwise file is corrupted
            if (texCoordsSizeInBytes < 0) {
                throw new GeometryDataException();
            }
            // if size in bytes is not multiple of float size (4 bytes), then
            // file is corrupted
            if (texCoordsSizeInBytes % Float.BYTES != 0) {
                throw new GeometryDataException();
            }

            // if texture coords are available
            if (texCoordsSizeInBytes > 0) {
                // ensure that texture coords fit within chunk, otherwise file is
                // corrupted
                if (fileAccess.getPosition() + texCoordsSizeInBytes > chunkEndPos) {
                    throw new GeometryDataException();
                }

                // get number of floats in coords
                final var texCoordsLength = texCoordsSizeInBytes / Float.BYTES;

                // read coordsSize bytes into array of floats
                final var texCoords = new float[texCoordsLength];
                final var bytes = new byte[texCoordsSizeInBytes];
                fileAccess.read(bytes);
                final var bytesBuffer = ByteBuffer.wrap(bytes);
                final var floatBuffer = bytesBuffer.asFloatBuffer();
                floatBuffer.get(texCoords);
                chunk.setTextureCoordinatesData(texCoords);

                // compute progress
                if (reader.listener != null) {
                    reader.listener.onReadProgressChange(reader,
                            (float) fileAccess.getPosition() / (float) file.length());
                }
            }

            // -------- NORMALS --------

            // read normals size
            final var normalsSizeInBytes = fileAccess.readInt();

            // ensure that normals size is positive, otherwise file is
            // corrupted
            if (normalsSizeInBytes < 0) {
                throw new GeometryDataException();
            }
            // if size in bytes is not multiple of float size (4 bytes), then
            // file is corrupted
            if (normalsSizeInBytes % Float.BYTES != 0) {
                throw new GeometryDataException();
            }

            // if texture coords are available
            if (normalsSizeInBytes > 0) {
                // ensure that normals fit within chunk, otherwise file is
                // corrupted
                if (fileAccess.getPosition() + normalsSizeInBytes > chunkEndPos) {
                    throw new GeometryDataException();
                }

                // get number of floats in coords
                final var normalsLength = normalsSizeInBytes / Float.BYTES;

                // read coordsSize bytes into array of floats
                final var normals = new float[normalsLength];
                final var bytes = new byte[normalsSizeInBytes];
                fileAccess.read(bytes);
                final var bytesBuffer = ByteBuffer.wrap(bytes);
                final var floatBuffer = bytesBuffer.asFloatBuffer();
                floatBuffer.get(normals);
                chunk.setNormalsData(normals);

                // compute progress
                if (reader.listener != null) {
                    reader.listener.onReadProgressChange(reader,
                            (float) fileAccess.getPosition() / (float) file.length());
                }
            }

            // read bounding box for chunk (min/max x, y, z)

            // we need to read 6 floats, so position + 6 * Float.BYTES bytes must fit within chunk
            if (fileAccess.getPosition() + BOUNDING_BYTES_SIZE > chunkEndPos) {
                throw new GeometryDataException();
            }

            final var bytes = new byte[BOUNDING_BYTES_SIZE];
            fileAccess.read(bytes);
            final var bytesBuffer = ByteBuffer.wrap(bytes);
            final var floatBuffer = bytesBuffer.asFloatBuffer();
            chunk.setMinX(floatBuffer.get());
            chunk.setMinY(floatBuffer.get());
            chunk.setMinZ(floatBuffer.get());

            chunk.setMaxX(floatBuffer.get());
            chunk.setMaxY(floatBuffer.get());
            chunk.setMaxZ(floatBuffer.get());

            // compute progress
            if (reader.listener != null) {
                reader.listener.onReadProgressChange(reader,
                        (float) fileAccess.getPosition() / (float) file.length());
            }

            if (!hasNext() && listener != null) {
                // notify iterator finished
                listener.onIteratorFinished(this);
            }

            return chunk;
        }

        /**
         * Starts returning a stored chunk in several chunks. The file access must be
         * placed after the size of the coordinates of the chunk.
         *
         * @param material               material of the stored chunk, or null.
         * @param chunkEndPos            position of the end of the stored chunk.
         * @param coordsSizeInBytes size of the coordinates in bytes.
         * @return first chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk startSplitting(final Material material, final long chunkEndPos,
                                         final int coordsSizeInBytes) throws GeometryDataException, IOException {
            splitOffset = fileAccess.getPosition();
            final var stored = readStoredLayout(material, chunkEndPos, coordsSizeInBytes);
            resumePosition = fileAccess.getPosition();
            splitter = new ChunkSplitter(fileAccess, stored, getEffectiveMaxVerticesInChunk());
            return readNextPiece();
        }

        /**
         * Reads the next chunk of the stored chunk being split.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextPiece() throws GeometryDataException, IOException {
            final var piece = splitter.next();
            final var fraction = splitter.getProgress();
            if (!splitter.hasNext()) {
                splitter = null;
                fileAccess.seek(resumePosition);
            }
            notifySplitProgress(splitOffset, resumePosition - splitOffset, fraction);

            if (!hasNext() && listener != null) {
                // notify iterator finished
                listener.onIteratorFinished(this);
            }
            return piece;
        }

        /**
         * Reads the location of the arrays of the stored chunk, without reading
         * them. The file access must be placed after the size of the coordinates and
         * is left after the bounding box of the stored chunk.
         *
         * @param material          material of the stored chunk, or null.
         * @param chunkEndPos       position of the end of the stored chunk.
         * @param coordsSizeInBytes size of the coordinates in bytes.
         * @return location of the arrays of the stored chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private ChunkSplitter.StoredChunk readStoredLayout(
                final Material material, final long chunkEndPos, final int coordsSizeInBytes)
                throws GeometryDataException, IOException {
            if (coordsSizeInBytes % (XYZ_COMPONENTS * Float.BYTES) != 0) {
                throw new GeometryDataException();
            }
            final long vertexCount = coordsSizeInBytes / (XYZ_COMPONENTS * Float.BYTES);
            final var positions = skipArray(coordsSizeInBytes, Float.BYTES, XYZ_COMPONENTS, chunkEndPos);

            ChunkSplitter.StoredArray colors = null;
            final var colorsSizeInBytes = fileAccess.readInt();
            if (colorsSizeInBytes < 0) {
                throw new GeometryDataException();
            }
            if (colorsSizeInBytes > 0) {
                final var colorsStart = fileAccess.getPosition();
                skipArray(colorsSizeInBytes, Byte.BYTES, 1, chunkEndPos);
                final var colorComponents = fileAccess.readInt();
                if (colorComponents < DataChunk.MIN_COLOR_COMPONENTS
                        || colorsSizeInBytes != vertexCount * colorComponents) {
                    throw new GeometryDataException();
                }
                colors = new ChunkSplitter.StoredArray(colorsStart, Byte.BYTES, colorComponents, colorsSizeInBytes);
            }

            ChunkSplitter.StoredArray indices = null;
            final var indicesSizeInBytes = fileAccess.readInt();
            if (indicesSizeInBytes < 0 || indicesSizeInBytes % Short.BYTES != 0) {
                throw new GeometryDataException();
            }
            if (indicesSizeInBytes > 0) {
                indices = skipArray(indicesSizeInBytes, Short.BYTES, 1, chunkEndPos);
            }

            final var texCoords = skipAttribute(vertexCount, UV_COMPONENTS, chunkEndPos);
            final var normals = skipAttribute(vertexCount, XYZ_COMPONENTS, chunkEndPos);

            if (fileAccess.getPosition() + BOUNDING_BYTES_SIZE > chunkEndPos) {
                throw new GeometryDataException();
            }
            fileAccess.skip(BOUNDING_BYTES_SIZE);

            // version 2 has no primitive type: a chunk without indices is made of points
            return new ChunkSplitter.StoredChunk(material, null,
                    indices != null ? PrimitiveType.TRIANGLES : PrimitiveType.POINTS, vertexCount,
                    indices != null ? indices.length() : 0, ByteOrder.BIG_ENDIAN, positions, colors, indices,
                    texCoords, normals, null, null, null, null, List.of());
        }

        /**
         * Reads the size of an array of floats having a value per vertex, and
         * skips the array.
         *
         * @param vertexCount number of vertices of the stored chunk.
         * @param components  number of floats per vertex.
         * @param chunkEndPos position of the end of the stored chunk.
         * @return location of the array, or null if it is not available.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private ChunkSplitter.StoredArray skipAttribute(
                final long vertexCount, final int components, final long chunkEndPos)
                throws GeometryDataException, IOException {
            final var sizeInBytes = fileAccess.readInt();
            if (sizeInBytes < 0 || (sizeInBytes > 0 && sizeInBytes != vertexCount * components * Float.BYTES)) {
                throw new GeometryDataException();
            }
            return sizeInBytes > 0 ? skipArray(sizeInBytes, Float.BYTES, components, chunkEndPos) : null;
        }

        /**
         * Skips an array of the stored chunk.
         *
         * @param sizeInBytes   size of the array in bytes.
         * @param componentSize size of each component in bytes.
         * @param components    number of components of each element.
         * @param chunkEndPos   position of the end of the stored chunk.
         * @return location of the array.
         * @throws GeometryDataException if the array does not fit within the chunk.
         * @throws IOException           if an I/O error occurs.
         */
        private ChunkSplitter.StoredArray skipArray(
                final int sizeInBytes, final int componentSize, final int components, final long chunkEndPos)
                throws GeometryDataException, IOException {
            final var start = fileAccess.getPosition();
            if (start + sizeInBytes > chunkEndPos) {
                throw new GeometryDataException();
            }
            fileAccess.seek(start + sizeInBytes);
            return new ChunkSplitter.StoredArray(start, componentSize, components, sizeInBytes / componentSize);
        }
    }

    /**
     * Reader iterator in charge of reading the chunks of a version 3 file,
     * one by one and in order.
     */
    private class BinaryV3ReaderIterator implements DataChunkIterator {

        /**
         * Decoder of the sections of the file.
         */
        private final BinaryV3Decoder v3Decoder;

        /**
         * Position of the next chunk to be read.
         */
        private long nextIndex;

        /**
         * Splitter of the stored chunk being returned in several chunks, or
         * null if the next chunk is read from the file as it is stored.
         */
        private ChunkSplitter splitter;

        /**
         * Node of the stored chunk being split, or null.
         */
        private SceneNode splitNode;

        /**
         * Skin of the stored chunk being split, or null.
         */
        private SceneSkin splitSkin;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Constructor.
         *
         * @param v3Decoder        decoder of the sections of the file.
         * @param iteratorListener listener to be notified when all chunks have been read.
         */
        BinaryV3ReaderIterator(final BinaryV3Decoder v3Decoder, final DataChunkIteratorListener iteratorListener) {
            this.v3Decoder = v3Decoder;
            nextIndex = 0;
            splitter = null;
            this.iteratorListener = iteratorListener;
        }

        /**
         * Indicates if there is another chunk of data to be read.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return splitter != null || nextIndex < v3Decoder.getChunkCount();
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
         * Notifies that the iterator has finished. Materials and the table of contents are stored after the chunks
         * and have already been read, so progress is completed here.
         */
        void finish() {
            notifyProgress(1.0f);
            iteratorListener.onIteratorFinished(this);
        }

        /**
         * Reads next chunk, which is a part of a stored chunk when this one has more vertices or uses more joints than
         * the limits.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be
         *                               understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            if (splitter == null) {
                final var stored = v3Decoder.readStoredChunk(nextIndex);
                // null in a static reading and for chunks without animation data
                final var animation = v3Decoder.readStoredAnimation();
                final var node = SceneChunks.nodeOf(scene, animation);
                final var skin = SceneChunks.skinOf(scene, animation);
                final var limit = getEffectiveMaxVerticesInChunk();
                if (stored.vertexCount() <= limit) {
                    final var chunk = v3Decoder.readChunk(stored);
                    if (animation != null) {
                        v3Decoder.readAnimation(animation, chunk);
                    }
                    // a chunk that uses too many joints is dropped, to be divided from the file
                    if (animation == null || SceneChunks.adapt(chunk, skin, animationSettings)) {
                        SceneChunks.place(chunk, node, skin);
                        nextIndex++;
                        return chunk;
                    }
                }
                splitter = createSplitter(stored, animation, limit);
                splitNode = node;
                splitSkin = skin;
            }

            final var piece = splitter.next();
            SceneChunks.checkJoints(piece, splitSkin);
            SceneChunks.place(piece, splitNode, splitSkin);
            notifySplitProgress(v3Decoder.getSectionOffset(), v3Decoder.getSectionSize(), splitter.getProgress());
            if (!splitter.hasNext()) {
                splitter = null;
                nextIndex++;
            }
            return piece;
        }

        /**
         * Creates the splitter that returns a stored chunk in several chunks.
         *
         * @param stored    description of the chunk.
         * @param animation description of the animation data of the chunk, or null.
         * @param limit     maximum number of vertices of a chunk.
         * @return the splitter.
         * @throws GeometryDataException if the chunk cannot be split.
         * @throws IOException           if an I/O error occurs.
         */
        private ChunkSplitter createSplitter(final ChunkSplitter.StoredChunk stored, final StoredAnimation animation,
                                             final int limit) throws GeometryDataException, IOException {
            final var result = new ChunkSplitter(fileAccess, stored, limit);
            if (animation != null) {
                SceneChunks.configure(result, animation, animationSettings);
            }
            return result;
        }
    }
}
