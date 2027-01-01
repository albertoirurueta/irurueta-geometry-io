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

import com.irurueta.geometry.io.internal.core.GeometryOutput;
import com.irurueta.geometry.io.internal.core.SceneReferences;
import com.irurueta.geometry.io.internal.core.TextureOutput;
import com.irurueta.geometry.io.internal.core.WriterHooks;
import com.irurueta.geometry.io.internal.gltf.GLTFAnimationWriter;
import com.irurueta.geometry.io.internal.gltf.GLTFBufferOutput;
import com.irurueta.geometry.io.internal.gltf.GLTFFormat;
import com.irurueta.geometry.io.internal.gltf.GLTFMaterialWriter;
import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FilterOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Writes a mesh as a glTF 2.0 file, either to a file or to a stream. The mesh is read once from the reader, one
 * chunk at a time, so memory does not depend on the number of vertices or faces: without a scene, every
 * {@link DataChunk} becomes a node with a mesh with a single primitive.
 * <p>
 * The scene given with {@link #setScene(Scene)} is written too: node hierarchy, skins, morph targets, cameras,
 * animations and the colours of its materials. The nodes, cameras, skins and first materials of the file are those of
 * the scene, in order. What glTF does not have is converted: lists of operations and matrices become translation,
 * rotation and scale, Hermite and B&eacute;zier interpolations become cubic splines, and what has no exact equivalent
 * is resampled with linear keyframes whose error is at most 1e-4 of the range of the values (1e-4 radians for
 * rotations). Colours, visibilities and cameras are animated with {@code KHR_animation_pointer}, and visibility is
 * stored with {@code KHR_node_visibility}; both are listed in {@code extensionsUsed} only. What cannot be written is
 * reported as lost: shear ({@link GeometryFeature#SCENE_HIERARCHY} at rest, {@link GeometryFeature#ANIMATIONS} when
 * animated), ambient and specular colours, and properties that glTF does not have
 * ({@link GeometryFeature#ANIMATIONS}), the animated opacity of a material whose alpha mode is explicitly
 * {@code OPAQUE} ({@link GeometryFeature#ANIMATIONS}, since it keeps its mode), animations without any channel left,
 * cameras that are changed ({@link GeometryFeature#SCENE_CAMERAS}) and morph weights of nodes without morphed meshes
 * ({@link GeometryFeature#MORPH_TARGETS}). Vertices are not kept in the heap beyond one chunk, but the scene, its
 * keyframes and the JSON of nodes and accessors are.
 * <p>
 * There are three storage modes (see {@link GLTFStorageMode}):
 * <ul>
 * <li>{@link GLTFStorageMode#GLB} (default): a single binary file. The JSON goes before the data, so the data is
 * staged in a temporary file that needs about the size of the mesh, and is deleted when writing ends (also after a
 * failure). A {@code .glb} cannot exceed 4 GiB (32-bit lengths): writing fails with a {@link GeometryDataException} as
 * soon as the data exceeds it, and the {@code SEPARATE} mode is recommended instead;</li>
 * <li>{@link GLTFStorageMode#SEPARATE}: a {@code .gltf} file with the data in {@code <name>.bin},
 * {@code <name>_1.bin}... (another one is started before a buffer would exceed 1 GiB, because viewers cannot read
 * larger buffers) and the images next to it. The JSON is written last. When writing to a stream, the listener must be a
 * {@link GLTFWriterListener}, which gives the streams of the buffers and the images;</li>
 * <li>{@link GLTFStorageMode#EMBEDDED}: a {@code .gltf} file whose single buffer, which contains the images, is a
 *     base64
 * data URI. The JSON has to be written after the data, so the base64 text is staged in a temporary file.</li>
 * </ul>
 * A {@link File} that ends in {@code .gltf} uses {@code SEPARATE} by default, and anything else (also a stream) uses
 * {@code GLB}.
 * <p>
 * Images must be PNG or JPEG (found by their signature); other images are reported as lost. In {@code GLB} and
 * {@code EMBEDDED} modes they are copied to the buffer when they arrive, because a listener can delete them afterwards.
 * Images embedded in binary or JSON sources are kept in temporary files that are deleted once copied. Without a
 * listener, the material library and the images of an OBJ source are found next to it, as {@link OBJWriter} does.
 * <p>
 * Features that glTF cannot hold are reported through {@link #getLostFeatures()} (see {@link GeometryWriter}). The
 * output is never written over the file read by the reader.
 */
public class GLTFWriter extends GeometryWriter {

    /**
     * Base name of the {@code .bin} files when writing to a stream.
     */
    public static final String DEFAULT_STREAM_NAME = "model";

    /**
     * Extension of the glTF files with a JSON document.
     */
    private static final String GLTF_EXTENSION = ".gltf";

    /**
     * Extension of the files with the binary data.
     */
    private static final String BIN_EXTENSION = ".bin";

    /**
     * Prefix of the temporary file that stages the data.
     */
    private static final String TEMPORARY_PREFIX = "gltf-staging-";

    /**
     * Prefix of the temporary files that keep the images embedded in the source.
     */
    private static final String TEXTURE_PREFIX = "gltf-texture-";

    /**
     * Suffix of the temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Start of the data URI of an embedded buffer.
     */
    private static final String DATA_URI_START = GLTFFormat.DATA_URI_PREFIX + GLTFFormat.MIME_BIN + ";base64,";

    /**
     * Message of the failure when a buffer file would overwrite the file read by the reader.
     */
    private static final String BUFFER_IS_SOURCE = "The buffer file would overwrite the file read by the reader";

    /**
     * Number of hexadecimal digits of a percent-encoded byte.
     */
    private static final int HEX_RADIX = 16;

    /**
     * Number of bits of a hexadecimal digit.
     */
    private static final int HEX_BITS = 4;

    /**
     * Mask of a byte.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * File where the glTF is written, or null when writing to a stream.
     */
    private final File file;

    /**
     * Storage mode set by the user, or null to use the default one.
     */
    private GLTFStorageMode storageMode;

    /**
     * Folder of the temporary files, or null to use the default one.
     */
    private File temporaryFolder;

    /**
     * Maximum length in bytes of a {@code .glb} file.
     */
    private long maxGlbLength = GLTFFormat.GLB_MAX_LENGTH;

    /**
     * Maximum size in bytes of a {@code .bin} file.
     */
    private long maxBufferBytes = GLTFFormat.MAX_BUFFER_BYTES;

    /**
     * Mode of the writing in progress.
     */
    private GLTFStorageMode mode;

    /**
     * Destination of the binary data of the writing in progress.
     */
    private GLTFBufferOutput output;

    /**
     * Stream of the staging file of the writing in progress.
     */
    private OutputStream stagingStream;

    /**
     * Stream that limits the size of a {@code .glb}, or null.
     */
    private LimitedOutputStream limited;

    /**
     * Staging file of the writing in progress, or null.
     */
    private File staged;

    /**
     * Writer of the chunks of the writing in progress.
     */
    private GLTFChunkWriter chunkWriter;

    /**
     * Writer of the materials of the writing in progress.
     */
    private GLTFMaterialWriter materials;

    /**
     * Copier of the images in {@code SEPARATE} mode.
     */
    private TextureOutput textureOutput;

    /**
     * Texture whose image is being copied in {@code SEPARATE} mode.
     */
    private Texture currentTexture;

    /**
     * Stream of the image being copied in {@code SEPARATE} mode when writing to a stream.
     */
    private OutputStream textureStream;

    /**
     * Indicates that the listener refused the image being copied.
     */
    private boolean textureSkipped;

    /**
     * Keys of the images that have been written.
     */
    private final Set<String> imageKeys = new HashSet<>();

    /**
     * Names of the buffers that have been requested, in order.
     */
    private final List<String> bufferNames = new ArrayList<>();

    /**
     * {@code .bin} files created by the writing in progress.
     */
    private final List<File> createdBuffers = new ArrayList<>();

    /**
     * Temporary files holding images embedded in the source that have not been processed yet.
     */
    private final List<File> temporaryTextures = new ArrayList<>();

    /**
     * Indicates that the writing in progress has finished successfully.
     */
    private boolean completed;

    /**
     * Constructor.
     *
     * @param reader reader of the mesh to be written.
     * @param file   file where the glTF is written.
     */
    public GLTFWriter(final GeometryReader reader, final File file) {
        super(reader, null);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader   reader of the mesh to be written.
     * @param file     file where the glTF is written.
     * @param listener listener to be notified of events (it can be a {@link GLTFWriterListener}).
     */
    public GLTFWriter(final GeometryReader reader, final File file, final GeometryWriterListener listener) {
        super(reader, null, listener);
        this.file = file;
    }

    /**
     * Constructor.
     *
     * @param reader reader of the mesh to be written.
     * @param stream stream where the glTF is written. It is not closed.
     */
    public GLTFWriter(final GeometryReader reader, final OutputStream stream) {
        super(reader, stream);
        this.file = null;
    }

    /**
     * Constructor.
     *
     * @param reader   reader of the mesh to be written.
     * @param stream   stream where the glTF is written. It is not closed.
     * @param listener listener to be notified of events (it must be a {@link GLTFWriterListener} to write to a stream
     *                 in {@link GLTFStorageMode#SEPARATE} mode).
     */
    public GLTFWriter(final GeometryReader reader, final OutputStream stream, final GeometryWriterListener listener) {
        super(reader, stream, listener);
        this.file = null;
    }

    /**
     * Gets the file where the glTF is written.
     *
     * @return file, or null when writing to a stream.
     */
    public File getFile() {
        return file;
    }

    /**
     * Indicates if this writer is ready to write.
     *
     * @return true if there is a reader and either a file or a stream.
     */
    @Override
    public boolean isReady() {
        return reader != null && (file != null || stream != null);
    }

    /**
     * Gets the storage mode.
     *
     * @return the mode set by {@link #setStorageMode(GLTFStorageMode)} or, by default, {@code SEPARATE} for a file that
     * ends in {@code .gltf} and {@code GLB} otherwise.
     */
    public GLTFStorageMode getStorageMode() {
        if (storageMode != null) {
            return storageMode;
        }
        return file != null && file.getName().toLowerCase(Locale.ROOT).endsWith(GLTF_EXTENSION)
                ? GLTFStorageMode.SEPARATE : GLTFStorageMode.GLB;
    }

    /**
     * Sets the storage mode.
     *
     * @param storageMode storage mode, or null to use the default one (see {@link #getStorageMode()}).
     * @throws LockedException if this writer is locked.
     */
    public void setStorageMode(final GLTFStorageMode storageMode) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.storageMode = storageMode;
    }

    /**
     * Gets the folder of the temporary files.
     *
     * @return temporary folder, or null (default) to use the folder of the output file or, when writing to a stream,
     * the temporary folder of the system.
     */
    public File getTemporaryFolder() {
        return temporaryFolder;
    }

    /**
     * Sets the folder of the temporary files, which are needed in {@code GLB} and {@code EMBEDDED} modes to stage the
     * data (about the size of the mesh) and to keep the images embedded in binary or JSON sources.
     *
     * @param temporaryFolder temporary folder, or null to use the folder of the output file or, when writing to a
     *                        stream, the temporary folder of the system.
     * @throws LockedException if this writer is locked.
     */
    public void setTemporaryFolder(final File temporaryFolder) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.temporaryFolder = temporaryFolder;
    }

    /**
     * Writes the mesh read by the reader.
     *
     * @throws GeometryDataException if reading fails, a {@code .glb} exceeds 4 GiB, writing to a stream in
     *                               {@code SEPARATE} mode without a {@link GLTFWriterListener}, or the scene cannot be
     *                               written (for example, an animated value does not fit in a {@code float}).
     * @throws IOException           if an I/O error occurs, or the output would overwrite the file read by the reader.
     * @throws NotReadyException     if this writer is not ready.
     * @throws LockedException       if this writer is locked.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        checkTargets();

        try {
            runWriting(this::writeGltf);
        } finally {
            release();
        }
    }

    /**
     * Copies the image of a texture to the output.
     *
     * @param texture     texture whose image is copied.
     * @param textureFile file containing the image.
     * @throws IOException if the image cannot be copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) throws IOException {
        try {
            if (chunkWriter != null && textureFile.exists()) {
                addImage(texture, textureFile);
            }
        } finally {
            deleteTemporaryTexture(textureFile);
            closeTextureStream();
        }
    }

    /**
     * Indicates that glTF holds scenes.
     *
     * @return true.
     */
    @Override
    boolean holdsScene() {
        return true;
    }

    /**
     * Gets the material library of an OBJ source, found next to it.
     *
     * @param sourceReader reader of the OBJ file.
     * @param path         path of the library, as written by the source.
     * @return reader of the library, or null if it cannot be read.
     */
    @Override
    OBJMaterialReader defaultMaterialReader(final OBJReader sourceReader, final String path) {
        return WriterHooks.materialReader(sourceReader.file, path, (MaterialReaderListener) getInternalListeners());
    }

    /**
     * Gets the image of a texture, found next to the source.
     *
     * @param texture texture to be found.
     * @return file containing the image, or null if it is not available.
     */
    @Override
    File defaultTextureFile(final Texture texture) {
        return findSourceImage(texture);
    }

    /**
     * Creates a temporary file where the reader writes an image embedded in the source.
     *
     * @return temporary file, or null if it cannot be created.
     */
    @Override
    File defaultReceivedTextureFile() {
        return WriterHooks.temporaryTexture(TEXTURE_PREFIX, TEMPORARY_SUFFIX, temporaryFolderOrDefault(),
                temporaryTextures);
    }

    /**
     * Sets the maximum length of a {@code .glb}, so that the limit can be tested.
     *
     * @param maxGlbLength maximum length in bytes.
     */
    void setMaxGlbLength(final long maxGlbLength) {
        this.maxGlbLength = maxGlbLength;
    }

    /**
     * Sets the maximum size of a {@code .bin} file, so that the limit can be tested.
     *
     * @param maxBufferBytes maximum size in bytes.
     */
    void setMaxBufferBytes(final long maxBufferBytes) {
        this.maxBufferBytes = maxBufferBytes;
    }

    /**
     * Percent-encodes a file name so that it is a valid relative URI.
     *
     * @param name name of a file.
     * @return encoded name.
     */
    static String encodeUri(final String name) {
        final var builder = new StringBuilder(name.length());
        for (final var value : name.getBytes(StandardCharsets.UTF_8)) {
            final var c = value & BYTE_MASK;
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '-' || c == '.'
                    || c == '_' || c == '~') {
                builder.append((char) c);
            } else {
                builder.append('%').append(Character.toUpperCase(Character.forDigit(c >> HEX_BITS, HEX_RADIX)))
                        .append(Character.toUpperCase(Character.forDigit(c & (HEX_RADIX - 1), HEX_RADIX)));
            }
        }
        return builder.toString();
    }

    /**
     * Checks that nothing will be written over the source and that the listener can provide the streams that are
     * needed, before anything is written.
     *
     * @throws GeometryDataException if a stream cannot be provided.
     * @throws IOException           if an output file is the file read by the reader.
     */
    private void checkTargets() throws GeometryDataException, IOException {
        final var separate = getStorageMode() == GLTFStorageMode.SEPARATE;
        if (file == null) {
            if (separate && !(listener instanceof GLTFWriterListener)) {
                throw new GeometryDataException("A GLTFWriterListener is needed to write to a stream in SEPARATE mode");
            }
            return;
        }
        if (isReaderFile(file)) {
            throw new IOException("The output file is the file read by the reader");
        }
        if (separate) {
            final var first = bufferName(0);
            if (first.equalsIgnoreCase(file.getName())) {
                throw new IOException("The buffer file would overwrite the output file");
            }
            if (isReaderFile(new File(folder(), first))) {
                throw new IOException(BUFFER_IS_SOURCE);
            }
        }
    }

    /**
     * Reads the mesh and writes the glTF.
     *
     * @throws GeometryIOException   if reading or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the reader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeGltf() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        completed = false;
        mode = getStorageMode();
        try {
            open();
            final var iter = readChunks();
            writeDeclaredTextures();
            setSceneOfWriters();
            writeChunks(iter);
            writeSceneData();
            output.align();
            chunkWriter.alignBufferLengths();
            final var dataLength = output.getPosition();
            closeOutput();
            writeDocument(dataLength);
        } catch (final IOException ex) {
            if (limited != null && limited.exceeded) {
                throw limitError(ex);
            }
            throw ex;
        }
        completed = true;
    }

    /**
     * Creates the destination of the binary data.
     *
     * @throws IOException if a file cannot be created.
     */
    private void open() throws IOException {
        materials = new GLTFMaterialWriter();
        imageKeys.clear();
        bufferNames.clear();
        if (mode == GLTFStorageMode.GLB) {
            staged = createTemporaryFile();
            limited = new LimitedOutputStream(new BufferedOutputStream(new FileOutputStream(staged),
                    GeometryOutput.BUFFER_SIZE),
                    maxGlbLength - GLTFFormat.GLB_HEADER_SIZE - 2L * GLTFFormat.GLB_CHUNK_HEADER_SIZE);
            output = new GLTFBufferOutput.FileOutput(limited);
        } else if (mode == GLTFStorageMode.EMBEDDED) {
            staged = createTemporaryFile();
            stagingStream = new BufferedOutputStream(new FileOutputStream(staged), GeometryOutput.BUFFER_SIZE);
            output = new GLTFBufferOutput.EmbeddedOutput(stagingStream);
        } else {
            textureOutput = file != null ? new TextureOutput(folder()) : new TextureOutput(this::openTexture);
            output = new GLTFBufferOutput.SeparateOutput(this::openBuffer, maxBufferBytes);
        }
        chunkWriter = new GLTFChunkWriter(output, materials);
    }

    /**
     * Gives the scene, if there is one, to the writers of chunks and materials. It must be called after reading has
     * started, because the reader gives its scene then.
     *
     * @throws GeometryIOException if a feature is lost in strict mode.
     */
    private void setSceneOfWriters() throws GeometryIOException {
        final var scene = getScene();
        if (scene == null) {
            return;
        }
        final var sourceScene = reader instanceof final AnimatableReader animatable ? animatable.getScene() : null;
        final var references = new SceneReferences(scene, sourceScene);
        report(chunkWriter.setScene(scene, references));
        GLTFAnimationWriter.setSceneMaterials(materials, references, scene);
    }

    /**
     * Writes what goes after the chunks: the materials of the scene that no chunk used, the skins and the animations.
     *
     * @throws GeometryIOException if a feature is lost in strict mode or a {@code .glb} is too large.
     * @throws IOException         if the data cannot be written.
     */
    private void writeSceneData() throws GeometryIOException, IOException {
        if (getScene() == null) {
            return;
        }
        report(chunkWriter.writeSkins());
        report(materials.finishSceneMaterials());
        report(chunkWriter.writeAnimations());
        checkLimit();
    }

    /**
     * Reports features as lost.
     *
     * @param features features.
     * @throws LostDataException if this writer is strict.
     */
    private void report(final Set<GeometryFeature> features) throws LostDataException {
        for (final var feature : features) {
            reportLost(feature);
        }
    }

    /**
     * Writes the chunks of the mesh to the destination of the data.
     *
     * @param iter iterator of the chunks.
     * @throws GeometryIOException   if a chunk is not valid or a feature is lost in strict mode.
     * @throws IOException           if the data cannot be written.
     * @throws NotAvailableException if a chunk is not available.
     */
    private void writeChunks(final DataChunkIterator iter)
            throws GeometryIOException, IOException, NotAvailableException {
        while (iter.hasNext()) {
            final var chunk = iter.next();
            if (listener != null) {
                listener.onChunkAvailable(this, chunk);
            }
            reportLostVertexAnimation(chunk);

            // so that no more textures are written
            ignoreTextureValidation = true;

            throwPendingLoss();
            report(chunkWriter.writeChunk(chunk));
            checkLimit();
        }
    }

    /**
     * Closes the destination of the data.
     *
     * @throws IOException if it cannot be closed.
     */
    private void closeOutput() throws IOException {
        final var closing = output;
        final var stream = stagingStream;
        output = null;
        stagingStream = null;
        if (closing != null) {
            closing.close();
        }
        if (stream != null) {
            stream.close();
        }
    }

    /**
     * Writes the JSON document and, in {@code GLB} mode, the data.
     *
     * @param dataLength length in bytes of the data, padding included.
     * @throws GeometryIOException if a {@code .glb} is too large.
     * @throws IOException         if the document cannot be written.
     */
    private void writeDocument(final long dataLength) throws GeometryIOException, IOException {
        if (mode == GLTFStorageMode.GLB) {
            writeGlb(dataLength);
            return;
        }
        if (mode == GLTFStorageMode.SEPARATE && dataLength == 0 && file != null && !createdBuffers.isEmpty()) {
            // the buffer was created but nothing was written to it
            Files.deleteIfExists(createdBuffers.removeFirst().toPath());
            bufferNames.clear();
        }

        final var uris = mode == GLTFStorageMode.SEPARATE ? new SeparateUris() : new EmbeddedUris();
        final var target = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
        try (var out = target.open()) {
            chunkWriter.writeDocument(out, uris);
        }
    }

    /**
     * Writes a {@code .glb}: header, JSON padded with spaces and data padded with zeros.
     *
     * @param dataLength length in bytes of the data, padding included.
     * @throws GeometryIOException if the file would exceed the maximum length.
     * @throws IOException         if the file cannot be written.
     */
    private void writeGlb(final long dataLength) throws GeometryIOException, IOException {
        final var counter = new CountingOutputStream();
        chunkWriter.writeDocument(counter);
        final var jsonLength = padded(counter.count);
        final var binLength = padded(dataLength);
        var total = GLTFFormat.GLB_HEADER_SIZE + GLTFFormat.GLB_CHUNK_HEADER_SIZE + jsonLength;
        if (dataLength > 0) {
            total += GLTFFormat.GLB_CHUNK_HEADER_SIZE + binLength;
        }
        if (total > maxGlbLength) {
            throw limitError(null);
        }

        final var target = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
        try (var out = target.open()) {
            final var header = ByteBuffer.allocate(GLTFFormat.GLB_HEADER_SIZE + GLTFFormat.GLB_CHUNK_HEADER_SIZE)
                    .order(ByteOrder.LITTLE_ENDIAN);
            header.putInt(GLTFFormat.GLB_MAGIC).putInt(GLTFFormat.GLB_VERSION).putInt((int) total)
                    .putInt((int) jsonLength).putInt(GLTFFormat.GLB_CHUNK_TYPE_JSON);
            out.write(header.array());
            chunkWriter.writeDocument(out);
            writePadding(out, jsonLength - counter.count, GLTFFormat.JSON_PADDING);

            if (dataLength > 0) {
                final var binHeader = ByteBuffer.allocate(GLTFFormat.GLB_CHUNK_HEADER_SIZE)
                        .order(ByteOrder.LITTLE_ENDIAN);
                binHeader.putInt((int) binLength).putInt(GLTFFormat.GLB_CHUNK_TYPE_BIN);
                out.write(binHeader.array());
                Files.copy(staged.toPath(), out);
                writePadding(out, binLength - dataLength, (byte) 0);
            }
        }
    }

    /**
     * Finds out if the limit of the size of a {@code .glb} has been exceeded.
     *
     * @throws GeometryDataException if it has.
     */
    private void checkLimit() throws GeometryDataException {
        if (limited != null && limited.exceeded) {
            throw limitError(null);
        }
    }

    /**
     * Creates the error for a {@code .glb} that is too large.
     *
     * @param cause cause, or null.
     * @return error.
     */
    private static GeometryDataException limitError(final IOException cause) {
        final var message = "A GLB file cannot exceed 4 GiB: use GLTFStorageMode.SEPARATE for this mesh";
        return cause != null ? new GeometryDataException(message, cause) : new GeometryDataException(message);
    }

    /**
     * Adds the image of a texture to the output, if it is a PNG or a JPEG.
     *
     * @param texture texture whose image is added.
     * @param image   file containing the image.
     * @throws IOException if the image cannot be copied.
     */
    private void addImage(final Texture texture, final File image) throws IOException {
        final var key = GLTFMaterialWriter.imageKeyOf(texture);
        if (imageKeys.contains(key)) {
            return;
        }
        final var mime = mimeOf(TextureOutput.extensionOf(image));
        if (mime == null) {
            recordLost(GeometryFeature.TEXTURES);
            return;
        }

        if (mode == GLTFStorageMode.SEPARATE) {
            currentTexture = texture;
            textureSkipped = false;
            final var name = textureOutput.register(texture, image);
            if (textureSkipped) {
                recordLost(GeometryFeature.TEXTURES);
                return;
            }
            materials.registerImage(key, encodeUri(name), -1, mime);
        } else {
            final var view = chunkWriter.registerBufferView(copyToBuffer(image));
            materials.registerImage(key, null, view, mime);
        }
        imageKeys.add(key);
    }

    /**
     * Copies a file to the buffer by blocks.
     *
     * @param image file to copy.
     * @return location of the data.
     * @throws IOException if the file cannot be copied.
     */
    private GLTFBufferOutput.Location copyToBuffer(final File image) throws IOException {
        final var start = output.beginArray(image.length());
        var written = 0L;
        try (var input = new FileInputStream(image)) {
            final var block = new byte[GLTFBufferOutput.BLOCK_SIZE];
            int read;
            while ((read = input.read(block)) > 0) {
                output.appendBytes(block, 0, read);
                written += read;
            }
        }
        return output.endArray(start, written);
    }

    /**
     * Gets the media type of an image.
     *
     * @param extension extension found by the signature of the image.
     * @return media type, or null if it is not PNG or JPEG.
     */
    private static String mimeOf(final String extension) {
        return switch (extension) {
            case ".png" -> GLTFFormat.MIME_PNG;
            case ".jpg" -> GLTFFormat.MIME_JPEG;
            default -> null;
        };
    }

    /**
     * Opens the stream of a {@code .bin} file.
     *
     * @param index index of the buffer.
     * @return stream where the buffer is written.
     * @throws IOException if the stream cannot be opened.
     */
    private OutputStream openBuffer(final int index) throws IOException {
        final var name = bufferName(index);
        bufferNames.add(name);
        if (file != null) {
            final var target = new File(folder(), name);
            if (isReaderFile(target)) {
                throw new IOException(BUFFER_IS_SOURCE);
            }
            final var result = new BufferedOutputStream(new FileOutputStream(target), GeometryOutput.BUFFER_SIZE);
            createdBuffers.add(target);
            return result;
        }
        // a listener of this type is required before writing to a stream in SEPARATE mode (see checkTargets)
        final var result = ((GLTFWriterListener) listener).onBufferRequested(this, name);
        if (result == null) {
            throw new IOException("No stream was provided for the buffer " + name);
        }
        return result;
    }

    /**
     * Opens the stream of an image when writing to a stream.
     *
     * @param name name of the image.
     * @return stream where the image is written, or null if it is skipped.
     */
    private OutputStream openTexture(final String name) {
        // a listener of this type is required before writing to a stream in SEPARATE mode (see checkTargets)
        textureStream = ((GLTFWriterListener) listener).onTextureRequested(this, currentTexture, name);
        textureSkipped = textureStream == null;
        return textureStream;
    }

    /**
     * Closes the stream of the image that has been copied.
     *
     * @throws IOException if it cannot be closed.
     */
    private void closeTextureStream() throws IOException {
        final var opened = textureStream;
        textureStream = null;
        if (opened != null) {
            opened.close();
        }
    }

    /**
     * Gets the name of a {@code .bin} file.
     *
     * @param index index of the buffer.
     * @return name, without a folder.
     */
    private String bufferName(final int index) {
        var base = DEFAULT_STREAM_NAME;
        if (file != null) {
            final var name = file.getName();
            final var dot = name.toLowerCase(Locale.ROOT).endsWith(GLTF_EXTENSION)
                    ? name.length() - GLTF_EXTENSION.length() : name.lastIndexOf('.');
            final var stem = cleanName(dot > 0 ? name.substring(0, dot) : dot == 0 ? "" : name);
            base = stem.isBlank() ? DEFAULT_STREAM_NAME : stem;
        }
        return base + (index > 0 ? "_" + index : "") + BIN_EXTENSION;
    }

    /**
     * Gets the folder of the output file.
     *
     * @return folder.
     */
    private File folder() {
        return file.getAbsoluteFile().getParentFile();
    }

    /**
     * Gets the folder of the temporary files.
     *
     * @return folder, or null to use the one of the system.
     */
    private File temporaryFolderOrDefault() {
        if (temporaryFolder != null) {
            return temporaryFolder;
        }
        return file != null ? folder() : null;
    }

    /**
     * Creates the temporary file that stages the data.
     *
     * @return created file.
     * @throws IOException if the file cannot be created.
     */
    private File createTemporaryFile() throws IOException {
        return File.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, temporaryFolderOrDefault());
    }

    /**
     * Deletes a temporary file that kept an image embedded in the source.
     *
     * @param textureFile file that has been processed, which is deleted only if it is temporary.
     */
    private void deleteTemporaryTexture(final File textureFile) {
        if (temporaryTextures.remove(textureFile)) {
            deleteQuietly(textureFile);
        }
    }

    /**
     * Releases everything used by the last writing, which also happens after a failure.
     */
    private void release() {
        closeQuietly(output);
        closeQuietly(stagingStream);
        closeQuietly(textureStream);
        deleteQuietly(staged);
        for (final var temporary : temporaryTextures) {
            deleteQuietly(temporary);
        }
        if (!completed) {
            for (final var created : createdBuffers) {
                deleteQuietly(created);
            }
            if (textureOutput != null) {
                textureOutput.deleteUnused(Set.of());
            }
        }

        output = null;
        stagingStream = null;
        limited = null;
        staged = null;
        chunkWriter = null;
        materials = null;
        textureOutput = null;
        currentTexture = null;
        textureStream = null;
        temporaryTextures.clear();
        createdBuffers.clear();
        imageKeys.clear();
        bufferNames.clear();
        completed = false;
    }

    /**
     * Closes a resource ignoring failures.
     *
     * @param closeable resource, which can be null.
     */
    private static void closeQuietly(final Closeable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (final IOException ignored) {
                // best effort: the writing has already failed or finished
            }
        }
    }

    /**
     * Deletes a file ignoring failures.
     *
     * @param target file, which can be null.
     */
    private static void deleteQuietly(final File target) {
        if (target != null) {
            try {
                Files.deleteIfExists(target.toPath());
            } catch (final IOException ignored) {
                // best effort: a file that cannot be deleted stays as a leftover
            }
        }
    }

    /**
     * Rounds a length up to a multiple of 4.
     *
     * @param length length in bytes.
     * @return padded length.
     */
    private static long padded(final long length) {
        return (length + GLTFFormat.GLB_ALIGNMENT - 1) / GLTFFormat.GLB_ALIGNMENT * GLTFFormat.GLB_ALIGNMENT;
    }

    /**
     * Writes padding.
     *
     * @param out   destination.
     * @param count number of bytes.
     * @param value value of every byte.
     * @throws IOException if it cannot be written.
     */
    private static void writePadding(final OutputStream out, final long count, final byte value)
            throws IOException {
        for (var i = 0L; i < count; i++) {
            out.write(value);
        }
    }

    /**
     * Replaces control characters of a name.
     *
     * @param name name to clean.
     * @return clean name.
     */
    private static String cleanName(final String name) {
        final var builder = new StringBuilder(name.length());
        for (var i = 0; i < name.length(); i++) {
            final var c = name.charAt(i);
            builder.append(Character.isISOControl(c) ? '_' : c);
        }
        return builder.toString();
    }

    /**
     * URIs of the {@code .bin} files of the {@code SEPARATE} mode.
     */
    private final class SeparateUris implements GLTFChunkWriter.BufferUris {

        /**
         * Indicates that every buffer has a URI.
         *
         * @param bufferIndex index of the buffer.
         * @return always true.
         */
        @Override
        public boolean hasUri(final int bufferIndex) {
            return true;
        }

        /**
         * Writes the percent-encoded name of a buffer.
         *
         * @param bufferIndex index of the buffer.
         * @param out         destination.
         * @throws IOException if it cannot be written.
         */
        @Override
        public void writeUri(final int bufferIndex, final OutputStream out) throws IOException {
            out.write(encodeUri(bufferNames.get(bufferIndex)).getBytes(StandardCharsets.US_ASCII));
        }
    }

    /**
     * URI of the buffer of the {@code EMBEDDED} mode, which is streamed from the staging file.
     */
    private final class EmbeddedUris implements GLTFChunkWriter.BufferUris {

        /**
         * Indicates that the buffer has a URI.
         *
         * @param bufferIndex index of the buffer.
         * @return always true.
         */
        @Override
        public boolean hasUri(final int bufferIndex) {
            return true;
        }

        /**
         * Writes the data URI.
         *
         * @param bufferIndex index of the buffer.
         * @param out         destination.
         * @throws IOException if it cannot be written.
         */
        @Override
        public void writeUri(final int bufferIndex, final OutputStream out) throws IOException {
            out.write(DATA_URI_START.getBytes(StandardCharsets.US_ASCII));
            Files.copy(staged.toPath(), out);
        }
    }

    /**
     * Stream that fails when more than a number of bytes are written.
     */
    private static final class LimitedOutputStream extends FilterOutputStream {

        /**
         * Maximum number of bytes.
         */
        private final long limit;

        /**
         * Number of bytes written.
         */
        private long count;

        /**
         * Indicates that the limit has been exceeded.
         */
        private boolean exceeded;

        /**
         * Constructor.
         *
         * @param out   destination, which is closed with this stream.
         * @param limit maximum number of bytes.
         */
        LimitedOutputStream(final OutputStream out, final long limit) {
            super(out);
            this.limit = limit;
        }

        /**
         * Writes bytes.
         *
         * @param bytes  array containing the bytes.
         * @param offset index of the first byte.
         * @param length number of bytes.
         * @throws IOException if the limit is exceeded or they cannot be written.
         */
        @Override
        public void write(final byte[] bytes, final int offset, final int length) throws IOException {
            check(length);
            out.write(bytes, offset, length);
        }

        /**
         * Counts bytes and fails if they exceed the limit.
         *
         * @param length number of bytes about to be written.
         * @throws IOException if the limit is exceeded.
         */
        private void check(final long length) throws IOException {
            count += length;
            if (count > limit) {
                exceeded = true;
                throw new IOException("The size limit of the file has been exceeded");
            }
        }
    }

    /**
     * Stream that only counts the bytes written to it.
     */
    private static final class CountingOutputStream extends OutputStream {

        /**
         * Number of bytes written.
         */
        private long count;

        /**
         * Counts a byte.
         *
         * @param value byte written.
         */
        @Override
        public void write(final int value) {
            count++;
        }

        /**
         * Counts bytes.
         *
         * @param bytes  array containing the bytes.
         * @param offset index of the first byte.
         * @param length number of bytes.
         */
        @Override
        public void write(final byte[] bytes, final int offset, final int length) {
            count += length;
        }
    }
}
