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

import com.irurueta.geometry.io.internal.core.TextureOutput;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Abstract class that defines the interface for writers. A GeometryWriter will be
 * able to transcode a given 3D file into another format.
 */
public abstract class GeometryWriter {

    /**
     * Default value of the strict option: lost features are reported but writing goes on.
     */
    public static final boolean DEFAULT_STRICT = false;

    /**
     * Reader to read a file to be trans-coded.
     */
    protected final GeometryReader reader;

    /**
     * Stream where trans-coded data will be written to.
     */
    protected final OutputStream stream;

    /**
     * Listener to be notified when transcoding process starts, stops or when
     * progress changes.
     */
    protected GeometryWriterListener listener;

    /**
     * Indicates if mesh writer is locked because a file is being processed.
     */
    protected boolean locked;

    /**
     * Indicates if texture validation will be ignored or not. If not ignored,
     * it will be ensured that textures are valid image files.
     */
    protected boolean ignoreTextureValidation;

    /**
     * Internal class implementing specific listeners for some specific reader
     * implementations.
     */
    private final Listeners internalListeners;

    /**
     * Features that the output could not hold during the last call to {@link #write()}.
     */
    private final EnumSet<GeometryFeature> lostFeatures = EnumSet.noneOf(GeometryFeature.class);

    /**
     * Indicates if writing must fail when a feature is lost.
     */
    private boolean strict = DEFAULT_STRICT;

    /**
     * Simplifier of the triangles read from the source, or null to write them as they are.
     */
    private ChunkSimplifier simplifier;

    /**
     * Scene of the source that is stored with the chunks, or null to store none.
     */
    private Scene scene;

    /**
     * Failure found by a reader callback (which cannot throw) that must be thrown as soon as possible.
     */
    private LostDataException pendingLoss;

    /**
     * I/O error found by a reader callback (which cannot throw) that must be thrown as soon as possible.
     */
    private IOException pendingFailure;

    /**
     * Remote URL that a JSON source gives to the texture whose image is being processed, or null.
     */
    private String sourceRemoteUrl;

    /**
     * Remote identifier that a JSON source gives to the texture whose image is being processed, or null.
     */
    private String sourceRemoteId;

    /**
     * Constructor.
     *
     * @param reader reader to read a 3D file.
     * @param stream stream where trans-coded data will be written to.
     */
    protected GeometryWriter(final GeometryReader reader, final OutputStream stream) {
        this.reader = reader;
        this.stream = stream;
        listener = null;
        locked = false;

        internalListeners = new Listeners(this);
    }

    /**
     * Constructor.
     *
     * @param reader   reader to read a 3D file.
     * @param stream   stream where trans-coded data will be written to.
     * @param listener listener to be notified of progress changes or when
     *                 transcoding process starts or finishes.
     */
    protected GeometryWriter(final GeometryReader reader, final OutputStream stream,
            final GeometryWriterListener listener) {
        this.reader = reader;
        this.stream = stream;
        this.listener = listener;
        locked = false;

        internalListeners = new Listeners(this);
    }

    /**
     * Boolean indicating whether this mesh writer is locked because a file is
     * being processed.
     *
     * @return true if this instance is locked, false otherwise.
     */
    public boolean isLocked() {
        return locked;
    }

    /**
     * Returns stream where trans-coded data will be written to.
     *
     * @return stream where trans-coded data will be written to.
     */
    public OutputStream getStream() {
        return stream;
    }

    /**
     * Returns listener to be notified when transcoding process starts, stops or
     * when progress changes.
     *
     * @return listener of this mesh writer.
     */
    public GeometryWriterListener getListener() {
        return listener;
    }

    /**
     * Sets listener to be notified when transcoding process starts, stops or
     * when progress changes.
     *
     * @param listener listener to be set.
     * @throws LockedException if this instance is locked because this mesh
     *                         writer is already processing a file.
     */
    public void setListener(final GeometryWriterListener listener) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.listener = listener;
    }

    /**
     * Indicates if writing fails with a {@link LostDataException} as soon as a feature that the output cannot hold is
     * found, instead of dropping it and reporting it. Output can be incomplete after such failure.
     *
     * @return true if strict, false (default) otherwise.
     */
    public boolean isStrict() {
        return strict;
    }

    /**
     * Sets whether writing fails with a {@link LostDataException} when a feature that the output cannot hold is found.
     *
     * @param strict true to fail, false to drop the feature and report it.
     * @throws LockedException if this instance is locked because this mesh writer is already processing a file.
     */
    public void setStrict(final boolean strict) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.strict = strict;
    }

    /**
     * Gets the simplifier of the triangles of the source.
     *
     * @return simplifier, or null (default) if triangles are written as they are read.
     */
    public ChunkSimplifier getSimplifier() {
        return simplifier;
    }

    /**
     * Sets a simplifier to reduce the number of triangles of the source while it is written.
     * <p>
     * With a simplifier all the chunks of the source are read before the first one is written, and they are kept in
     * the heap, so memory grows with the size of the mesh (see {@link ChunkSimplifier}). The listener is notified of
     * the chunks of the result. Points and lines are not affected, so writers which only write the points of the
     * source, such as {@link COLMAPWriter}, ignore the simplifier.
     * <p>
     * The simplifier is used by reference: it must not be modified while writing.
     *
     * @param simplifier simplifier with at least one stop condition, or null to remove it.
     * @throws LockedException          if this instance is locked because this mesh writer is already processing a file.
     * @throws IllegalArgumentException if the simplifier has no stop condition.
     */
    public void setSimplifier(final ChunkSimplifier simplifier) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (simplifier != null && !simplifier.isStopConditionSet()) {
            throw new IllegalArgumentException("At least one stop condition of the simplifier must be set");
        }
        this.simplifier = simplifier;
    }

    /**
     * Gets the scene of the source that is stored with the chunks.
     *
     * @return scene, or null (default) if no scene is stored.
     */
    public Scene getScene() {
        return scene;
    }

    /**
     * Sets the scene of the source, to be stored in the output together with the chunks.
     * <p>
     * {@link GLTFWriter}, {@link BinaryWriter} in version 3 of its format and {@link JsonWriter} in version 2 of its
     * format store the scene ({@link GLTFWriter} converts what glTF does not have and reports what it cannot hold, see
     * its documentation). Other writers, including those two in their older versions (binary version 2 and JSON version 1),
     * report what the scene has as lost ({@link GeometryFeature#SCENE_HIERARCHY},
     * {@link GeometryFeature#ANIMATIONS}, {@link GeometryFeature#SKINNING}, {@link GeometryFeature#MORPH_TARGETS} and
     * {@link GeometryFeature#SCENE_CAMERAS}) before writing anything, and write the rest pose: each chunk with a node
     * gets the global matrix that its node has at rest in the scene that is set here as its transform, without node,
     * skin, joints or morph targets. Joint matrices and morph weights are not applied to the vertices, and hidden nodes
     * are written. A chunk that has skinning or morph data that the scene did not declare reports it too.
     * <p>
     * {@link #write()} reads the source itself, so the scene must be obtained before with another reading of the same
     * source. That reading of {@link #write()} makes the reader build another scene, which this writer closes when
     * writing ends, so that its vertex animations do not keep their frames: afterwards the scene that
     * {@link AnimatableReader#getScene()} gives cannot play vertex animations, while the scene that is set here is
     * never closed by this writer. The reader of this writer must have animated reading enabled for its chunks to be linked to the nodes of
     * the scene, otherwise chunks are written without node next to the scene.
     * <p>
     * The node and the skin of each chunk are looked up by identity in the scene that is set here. When they are not
     * found there, they are matched by index using the current scene of the reader, provided that both scenes have the
     * same structure: nodes with the same parents, skins with the same joints and the same number of materials. A
     * reference that cannot be resolved makes writing fail with a {@link GeometryDataException}.
     * <p>
     * The materials of the scene that is set here are stored first, so a material that was replaced or edited in it
     * is the one written. When chunks are matched by index, a texture map of such a material is only stored if the
     * material of the reader at the same index also has it, because a texture that could not be written is removed
     * from the materials of the reader and is not in the output.
     * <p>
     * The scene is used by reference.
     *
     * @param scene scene of the source, or null to remove it.
     * @throws LockedException if this instance is locked because this mesh writer is already processing a file.
     */
    public void setScene(final Scene scene) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.scene = scene;
    }

    /**
     * Gets the features that the output could not hold during the last call to {@link #write()}, which are kept after
     * a failure and cleared by the next call.
     *
     * @return unmodifiable copy of the lost features.
     */
    public Set<GeometryFeature> getLostFeatures() {
        return Collections.unmodifiableSet(lostFeatures.clone());
    }

    /**
     * Indicates if this mesh writer is ready because a file and a reader have
     * been provided.
     *
     * @return true if mesh writer is ready, false otherwise.
     */
    public boolean isReady() {
        return (stream != null) && (reader != null);
    }

    /**
     * Abstract method to process input file and write it into output stream.
     *
     * @throws GeometryDataException if 3D file reading fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if mesh writer is not ready because either a
     *                               reader has not been provided or an output stream has not been provided.
     * @throws LockedException       if this mesh writer is locked processing a file.
     */
    public abstract void write() throws GeometryDataException, IOException, NotReadyException, LockedException;

    /**
     * Abstract method to processes texture file. Usually this will imply
     * validating that image file is not corrupt and has proper size (power of
     * 2). If not image will be resized.
     *
     * @param texture     reference to texture.
     * @param textureFile file where texture is temporarily copied.
     * @throws IOException if an I/O error occurs.
     */
    protected abstract void processTextureFile(Texture texture, File textureFile) throws IOException;

    /**
     * Indicates whether the output format can hold the cameras, image poses and observations of a
     * structure-from-motion source ({@link SfMReader}). By default it cannot, so a source with cameras reports
     * {@link GeometryFeature#CAMERAS} as lost once for each writing. Writers of structure-from-motion formats
     * override it.
     *
     * @return true if the output keeps the cameras, false (default) if they are lost.
     */
    protected boolean holdsCameras() {
        return false;
    }

    /**
     * Indicates whether the output format can hold the scene given with {@link #setScene(Scene)}. By default it
     * cannot, so what the scene has is reported as lost and the rest pose is written. Writers that store scenes
     * override it.
     *
     * @return true if the output keeps the scene, false (default) if it is lost.
     */
    boolean holdsScene() {
        return false;
    }

    /**
     * Gets internal listeners to be attached to readers.
     *
     * @return internal listeners.
     */
    GeometryReaderListener getInternalListeners() {
        return internalListeners;
    }

    /**
     * Processes a texture that a JSON source does not embed but references by a remote URL, a remote identifier or
     * both. By default, the output cannot refer to remote textures, so the texture is lost.
     *
     * @param texture reference to the texture, which has its id and size (-1 if not known).
     * @param url     remote URL of the texture, or null if it has none.
     * @param id      remote identifier of the texture, or null if it has none.
     * @return true if the output keeps the reference to the remote texture, false if it is lost (which is recorded
     * as {@link GeometryFeature#TEXTURES}).
     * @throws IOException if an I/O error occurs.
     */
    boolean processRemoteTexture(final Texture texture, final String url, final String id) throws IOException {
        return false;
    }

    /**
     * Gets the remote URL that a JSON source gives to the texture whose image is being processed.
     *
     * @return remote URL, or null if there is none.
     */
    final String getSourceRemoteUrl() {
        return sourceRemoteUrl;
    }

    /**
     * Gets the remote identifier that a JSON source gives to the texture whose image is being processed.
     *
     * @return remote identifier, or null if there is none.
     */
    final String getSourceRemoteId() {
        return sourceRemoteId;
    }

    /**
     * Reports that a feature is lost. The listener is notified once for each feature and writing.
     *
     * @param feature feature that the output cannot hold.
     * @throws LostDataException if this writer is strict.
     */
    void reportLost(final GeometryFeature feature) throws LostDataException {
        if (lostFeatures.add(feature)) {
            if (listener != null) {
                listener.onFeatureLost(this, feature);
            }
            if (strict) {
                throw new LostDataException(feature);
            }
        }
    }

    /**
     * Reports that the vertex animation of a chunk is lost, if there is a scene and the chunk has one, which the scene
     * may not have declared. No output format holds them.
     *
     * @param chunk chunk about to be written.
     * @throws LostDataException if this writer is strict.
     */
    final void reportLostVertexAnimation(final DataChunk chunk) throws LostDataException {
        if (scene != null && chunk.isVertexAnimationAvailable()) {
            reportLost(GeometryFeature.VERTEX_ANIMATIONS);
        }
    }

    /**
     * Reports that a feature is lost from a callback that cannot throw. If this writer is strict, the failure is kept
     * pending until {@link #throwPendingLoss()} is called.
     *
     * @param feature feature that the output cannot hold.
     */
    void recordLost(final GeometryFeature feature) {
        if (lostFeatures.add(feature)) {
            if (listener != null) {
                listener.onFeatureLost(this, feature);
            }
            if (strict && pendingLoss == null) {
                pendingLoss = new LostDataException(feature);
            }
        }
    }

    /**
     * Throws the failure kept by a callback that cannot throw, if any: an I/O error writing a remote texture, or the
     * one of {@link #recordLost(GeometryFeature)}. It must be called after reading and before writing each chunk.
     *
     * @throws LostDataException if a feature was lost while this writer was strict.
     * @throws IOException       if a remote texture could not be written.
     */
    void throwPendingLoss() throws LostDataException, IOException {
        if (pendingFailure != null) {
            final var failure = pendingFailure;
            pendingFailure = null;
            throw failure;
        }
        if (pendingLoss != null) {
            final var failure = pendingLoss;
            pendingLoss = null;
            throw failure;
        }
    }

    /**
     * Starts reading the source, simplifying its triangles if a simplifier is set. Writers that write the triangles of
     * the source must get its chunks with this method.
     *
     * @return the iterator of the reader, giving the rest pose of the chunks if there is a scene that the output cannot
     * hold, and simplifying them if there is a simplifier.
     * @throws LockedException       if the reader is locked.
     * @throws NotReadyException     if the reader is not ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if 3D file reading fails.
     */
    final DataChunkIterator readChunks()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        final var iter = restPose(reader.read());
        return simplifier == null ? iter : new SimplifyingChunkIterator(this, iter, simplifier);
    }

    /**
     * Gives the rest pose of the chunks of the source when there is a scene that the output cannot hold. Writers that
     * do not use {@link #readChunks()} must wrap the iterator of the reader with this method.
     *
     * @param iterator iterator of the reader.
     * @return the same iterator if there is no scene or the output holds it, otherwise an iterator of the rest pose.
     */
    final DataChunkIterator restPose(final DataChunkIterator iterator) {
        return scene == null || holdsScene() ? iterator : new RestPoseChunkIterator(this, iterator, scene);
    }

    /**
     * Runs the life cycle shared by writers: checks, notification of start, attachment of the internal listeners to
     * the reader, the operation, and notification of end. Unexpected exceptions are wrapped in a
     * {@link GeometryDataException}. The reader is abandoned if it was used and the writer is unlocked at the end.
     *
     * @param operation operation that reads and writes the mesh.
     * @throws GeometryDataException if 3D file reading or writing fails, including {@link LostDataException}.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if this writer is not ready.
     * @throws LockedException       if this writer is locked processing a file.
     */
    final void runWriting(final WritingOperation operation)
            throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();

        locked = true;
        var readerUsed = false;
        final var previousSourceScene = sourceScene();
        try {
            lostFeatures.clear();
            pendingLoss = null;
            pendingFailure = null;
            internalListeners.resetTextures();
            ignoreTextureValidation = false;
            if (listener != null) {
                listener.onWriteStart(this);
            }

            // fails if the reader is being used elsewhere
            reader.setListener(getInternalListeners());
            readerUsed = true;

            if (!holdsCameras() && sourceHasCameras()) {
                reportLost(GeometryFeature.CAMERAS);
            }
            if (scene != null) {
                if (!holdsScene()) {
                    reportLostScene();
                }
                // no output format holds them, not even those that hold scenes
                if (!scene.getVertexAnimations().isEmpty()) {
                    reportLost(GeometryFeature.VERTEX_ANIMATIONS);
                }
            }

            operation.run();
            for (final var feature : reader.getRepairedFeatures()) {
                recordLost(feature);
            }
            throwPendingLoss();

            if (listener != null) {
                listener.onWriteEnd(this);
            }
        } catch (final GeometryDataException | IOException e) {
            throw e;
        } catch (final Exception e) {
            throw new GeometryDataException(e);
        } finally {
            if (readerUsed) {
                // a failure leaves the iterator unfinished, which would keep the reader locked
                reader.abandonReading();
            }
            closeSceneBuiltByWriting(previousSourceScene);
            locked = false;
        }
    }

    /**
     * Checks that this writer can start writing. Writers that release their own state when writing ends must call it
     * before anything else, so that a call made while writing does not release the state of the writing in progress.
     *
     * @throws NotReadyException if this writer is not ready.
     * @throws LockedException   if this writer is locked processing a file.
     */
    final void checkCanWrite() throws NotReadyException, LockedException {
        if (!isReady()) {
            throw new NotReadyException();
        }
        if (isLocked()) {
            throw new LockedException();
        }
    }

    /**
     * Indicates whether a file is the one read by the reader.
     *
     * @param output file to be checked.
     * @return true if both are the same file.
     * @throws IOException if files cannot be compared.
     */
    boolean isReaderFile(final File output) throws IOException {
        final var source = reader.file;
        if (source == null || !output.exists()) {
            return false;
        }
        return source.exists() && Files.isSameFile(source.toPath(), output.toPath()) || reader.readsFile(output);
    }

    /**
     * Gets the material reader to be used when there is no listener to provide the material file.
     * By default, there is none and materials are lost.
     *
     * @param sourceReader OBJ reader requesting the material library.
     * @param path         path of the material library as found in the OBJ file.
     * @return material reader, or null to ignore materials.
     */
    OBJMaterialReader defaultMaterialReader(final OBJReader sourceReader, final String path) {
        return null;
    }

    /**
     * Called when the material library of the source mesh is provided by the listener. By default, it does nothing.
     * Writers that must not overwrite the material libraries of the source override it.
     *
     * @param materialFile material library of the source mesh.
     */
    void onSourceMaterialFile(final File materialFile) {
        // no action by default
    }

    /**
     * Gets the file where a reader writes an image embedded in the source (binary or JSON) when there is no listener.
     * It is only used by writers that keep these images, which are responsible for deleting the file.
     *
     * @return file where the image is written, or null (default) to discard embedded images.
     */
    File defaultReceivedTextureFile() {
        return null;
    }

    /**
     * Gets the image of a texture when there is no listener to provide it. By default, there is none.
     *
     * @param texture texture to be found.
     * @return file containing the image, or null if it is not available.
     */
    File defaultTextureFile(final Texture texture) {
        return null;
    }

    /**
     * Finds the image of a texture in the folder of the source file of the reader of this writer.
     *
     * @param texture texture to be found.
     * @return image file, or null if not found or outside the folder of the source file.
     */
    File findSourceImage(final Texture texture) {
        return TextureOutput.findImage(reader, reader != null ? reader.file : null, texture);
    }

    /**
     * Indicates if the output refers to textures by name even when their image is not available, so they are kept in
     * the material of a PLY file instead of being removed.
     *
     * @return true to keep texture names, false (default) to remove textures without image.
     */
    boolean keepsTextureNames() {
        return false;
    }

    /**
     * Writes the textures declared by the source file (the header of a PLY file or the materials of a 3DS file). Unlike
     * OBJ files, they are not announced by a material reader, so they are requested here to the listener once the file
     * has started reading. Textures that are not provided or are not valid are removed from their material, so the
     * output never refers to a texture that it does not contain, unless {@link #keepsTextureNames()} is true and the
     * listener did not reject the texture. Removed textures are recorded as lost.
     *
     * @throws IOException if an I/O error occurs.
     */
    void writeDeclaredTextures() throws IOException {
        if (reader != null) {
            for (final var material : reader.getTextureMaterials()) {
                final var result = writeDeclaredTexture(material.getDiffuseTextureMap());
                if (result == DeclaredTextureResult.WRITTEN) {
                    continue;
                }
                if (result == DeclaredTextureResult.MISSING && keepsTextureNames()) {
                    continue;
                }
                material.setDiffuseTextureMap(null);
                recordLost(GeometryFeature.TEXTURES);
            }
        }
    }

    /**
     * Indicates whether the reader is a structure-from-motion source with cameras. Cameras that cannot be read (their
     * file is missing or malformed, as in a COLMAP model that only has its points) are taken as absent, so that the
     * geometry can still be written by a writer that does not hold cameras.
     *
     * @return true if the reader has cameras.
     * @throws NotReadyException if the reader is not ready.
     * @throws LockedException   if the reader is locked.
     */
    private boolean sourceHasCameras() throws NotReadyException, LockedException {
        if (!(reader instanceof SfMReader sfmReader)) {
            return false;
        }
        try {
            return !sfmReader.getCameras().isEmpty();
        } catch (final IOException | GeometryDataException e) {
            return false;
        }
    }

    /**
     * Gets the scene that the reader has built, if it is an animatable reader.
     *
     * @return current scene of the reader, or null.
     */
    private Scene sourceScene() {
        return reader instanceof final AnimatableReader animatable ? animatable.getScene() : null;
    }

    /**
     * Closes the scene that the reader has built while writing, when a scene was set: writing reads the source again,
     * which builds another scene that nobody else has, whose vertex animations would keep their frames in the heap or
     * in a temporary file. Without a scene set nothing is closed, as the scene of the reader is then the only one that
     * the application can get.
     *
     * @param previousSourceScene scene that the reader had before writing, which belongs to the application, or null.
     */
    private void closeSceneBuiltByWriting(final Scene previousSourceScene) {
        final var built = sourceScene();
        if (scene == null || built == null || built == scene || built == previousSourceScene) {
            return;
        }
        try {
            built.close();
        } catch (final RuntimeException ignored) {
            // best effort: the result of writing is what has to be reported
        }
    }

    /**
     * Reports as lost each kind of element that the scene has.
     *
     * @throws LostDataException if this writer is strict.
     */
    private void reportLostScene() throws LostDataException {
        if (scene.getNodeCount() > 0) {
            reportLost(GeometryFeature.SCENE_HIERARCHY);
        }
        if (!scene.getAnimations().isEmpty()) {
            reportLost(GeometryFeature.ANIMATIONS);
        }
        if (!scene.getSkins().isEmpty()) {
            reportLost(GeometryFeature.SKINNING);
        }
        if (scene.getNodes().stream().anyMatch(node -> node.getMorphTargetCount() > 0)) {
            reportLost(GeometryFeature.MORPH_TARGETS);
        }
        if (!scene.getCameras().isEmpty()) {
            reportLost(GeometryFeature.SCENE_CAMERAS);
        }
    }

    /**
     * Requests the image of a texture to the listener (or finds it by default without a listener) and writes it.
     *
     * @param texture texture to be written.
     * @return result of the operation.
     * @throws IOException if an I/O error occurs.
     */
    private DeclaredTextureResult writeDeclaredTexture(final Texture texture) throws IOException {
        if (ignoreTextureValidation) {
            return DeclaredTextureResult.MISSING;
        }

        final var textureFile = listener != null ? listener.onValidateTexture(this, texture)
                : defaultTextureFile(texture);
        if (textureFile == null) {
            return DeclaredTextureResult.MISSING;
        }
        // only a listener can reject a texture: without one, the image found by default is accepted
        if (listener != null && !texture.isValid()) {
            return DeclaredTextureResult.REJECTED;
        }

        final var exists = textureFile.exists();
        if (exists) {
            processTextureFile(texture, textureFile);
        }
        // notify in case that texture file needs to be removed
        if (listener != null) {
            listener.onDidValidateTexture(this, textureFile);
        }
        return exists ? DeclaredTextureResult.WRITTEN : DeclaredTextureResult.MISSING;
    }

    /**
     * Operation executed by {@link #runWriting(WritingOperation)}.
     */
    @FunctionalInterface
    interface WritingOperation {

        /**
         * Reads the mesh and writes it.
         *
         * @throws GeometryIOException if reading or writing fails.
         * @throws IOException         if an I/O error occurs.
         * @throws NotReadyException   if the reader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        void run() throws GeometryIOException, IOException, NotReadyException, NotAvailableException;
    }

    /**
     * Internal class implementing listeners for different specific readers.
     */
    private class Listeners implements GeometryReaderListener, OBJReaderListener, BinaryReaderListener,
            JsonReaderListener, GLTFReaderListener, ThreeMFReaderListener, USDZReaderListener,
            MaterialReaderListener {

        /**
         * Reference to mesh writer.
         */
        private final GeometryWriter writer;

        /**
         * Id of the last embedded texture that has been written, or null if there is none. A JSON source notifies
         * the remote reference of an embedded texture after its image, which must not be written twice.
         */
        private Integer lastEmbeddedTextureId;

        /**
         * Constructor.
         *
         * @param writer reference to mesh writer.
         */
        Listeners(final GeometryWriter writer) {
            this.writer = writer;
        }

        //Reader listener

        /**
         * Method called when the reader starts processing a file.
         *
         * @param sourceReader reference to reader.
         */
        @Override
        public void onReadStart(final GeometryReader sourceReader) {
            //no action needed
        }

        /**
         * Called when material reader starts processing materials.
         *
         * @param sourceReader reference to reader.
         */
        @Override
        public void onReadStart(final MaterialReader sourceReader) {
            // no action required
        }

        /**
         * Method called when the reader ends processing a file.
         *
         * @param sourceReader reference to reader.
         */
        @Override
        public void onReadEnd(final GeometryReader sourceReader) {
            //no action needed
        }

        /**
         * Called when material reader finishes processing materials.
         *
         * @param sourceReader reference to reader.
         */
        @Override
        public void onReadEnd(final MaterialReader sourceReader) {
            // no action required
        }

        /**
         * Method called when reading progress changes enough to be notified.
         *
         * @param sourceReader   reference to reader.
         * @param progress progress amount as a value between 0.0 and 1.0.
         */
        @Override
        public void onReadProgressChange(final GeometryReader sourceReader, final float progress) {
            if (listener != null) {
                listener.onWriteProgressChange(writer, progress);
            }
        }

        // OBJ reader listener (requesting a material reader for a given path)

        /**
         * Called when an OBJ reader requires a material reader to read the
         * associated material (MTL) file.
         *
         * @param sourceReader reference to reader.
         * @param path   path where MTL file should be found. It's up to the
         *               final implementation to determine where the file will be finally
         *               found.
         * @return an instance of a material reader.
         */
        @Override
        public OBJMaterialReader onMaterialReaderRequested(final OBJReader sourceReader, final String path) {
            OBJMaterialReader result = null;
            if (listener != null) {
                final var materialFile = listener.onMaterialFileRequested(writer, path);

                if (materialFile != null) {
                    onSourceMaterialFile(materialFile);
                    try {
                        // when instantiating material reader it checks if file
                        // exists, if not we return null
                        result = new OBJMaterialReader(materialFile, this);
                    } catch (final IOException ex) {
                        result = null;
                    }
                }
            } else {
                result = defaultMaterialReader(sourceReader, path);
            }

            if (result == null) {
                recordLost(GeometryFeature.MATERIALS);
            }
            return result;
        }

        /**
         * Called when a texture has been found.
         *
         * @param sourceReader       reference to reader.
         * @param textureId          id assigned to the texture that has been found.
         * @param textureImageWidth  width of texture image that has been found.
         * @param textureImageHeight height of texture image that has been found.
         * @return File where texture data will be copied to.
         */
        @Override
        public File onTextureReceived(final BinaryReader sourceReader, final int textureId, final int textureImageWidth,
                                      final int textureImageHeight) {
            return textureReceived(textureImageWidth, textureImageHeight);
        }

        /**
         * Called when a JSON reader has found an embedded texture.
         *
         * @param sourceReader       reference to reader.
         * @param textureId          id assigned to the texture that has been found.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return File where texture data will be copied to.
         */
        @Override
        public File onTextureReceived(final JsonReader sourceReader, final int textureId,
                                      final int textureImageWidth, final int textureImageHeight) {
            return textureReceived(textureImageWidth, textureImageHeight);
        }

        /**
         * Called when a glTF reader has found an image used by a material. Without a listener, an image that is an
         * external file is processed where it is, as the images of the other formats that refer to files.
         *
         * @param sourceReader       reference to reader.
         * @param textureId          id assigned to the texture that has been found.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return File where texture data will be copied to.
         */
        @Override
        public File onTextureReceived(final GLTFReader sourceReader, final int textureId,
                                      final int textureImageWidth, final int textureImageHeight) {
            return namedTextureReceived(sourceReader.getTextureFileName(), textureId, textureImageWidth,
                    textureImageHeight);
        }

        /**
         * Called when a 3MF reader has found an image used by a material. Images are always inside the 3MF package, so
         * files on disk with the same name as their part are never used. Without a listener, an image that the writer
         * has nowhere to store is recorded as lost.
         *
         * @param sourceReader       reference to reader.
         * @param textureId          id assigned to the texture that has been found.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return File where texture data will be copied to.
         */
        @Override
        public File onTextureReceived(final ThreeMFReader sourceReader, final int textureId,
                                      final int textureImageWidth, final int textureImageHeight) {
            return packagedTextureReceived(textureImageWidth, textureImageHeight);
        }

        /**
         * Called when a USDZ reader has found an image used by a material. Images of a package are always inside it,
         * so files on disk with the same name are never used, as in 3MF. Images of a plain layer are files next to it
         * and are processed where they are when there is no listener, as in glTF.
         *
         * @param sourceReader       reference to reader.
         * @param textureId          id assigned to the texture that has been found.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return File where texture data will be copied to.
         */
        @Override
        public File onTextureReceived(final USDZReader sourceReader, final int textureId,
                                      final int textureImageWidth, final int textureImageHeight) {
            if (sourceReader.isPackaged()) {
                return packagedTextureReceived(textureImageWidth, textureImageHeight);
            }
            return namedTextureReceived(sourceReader.getTextureFileName(), textureId, textureImageWidth,
                    textureImageHeight);
        }

        /**
         * Called when texture data is available to be retrieved.
         *
         * @param sourceReader       reference to reader.
         * @param textureFile        reference to a File where texture data has been
         *                           temporarily copied.
         * @param textureId          id assigned to the texture.
         * @param textureImageWidth  width of texture image.
         * @param textureImageHeight height of texture image.
         * @return false if the texture cannot be processed.
         */
        @Override
        public boolean onTextureDataAvailable(final BinaryReader sourceReader, final File textureFile,
                                              final int textureId, final int textureImageWidth,
                                              final int textureImageHeight) {
            return textureDataAvailable(textureFile, textureId, null, textureImageWidth, textureImageHeight);
        }

        /**
         * Called when texture data of a JSON reader is available to be retrieved.
         *
         * @param sourceReader       reference to reader.
         * @param textureFile        reference to a File where texture data has been
         *                           temporarily copied.
         * @param textureId          id assigned to the texture.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return false if the texture cannot be processed.
         */
        @Override
        public boolean onTextureDataAvailable(final JsonReader sourceReader, final File textureFile,
                                              final int textureId, final int textureImageWidth,
                                              final int textureImageHeight) {
            sourceRemoteUrl = sourceReader.getTextureRemoteUrl();
            sourceRemoteId = sourceReader.getTextureRemoteId();
            try {
                return textureDataAvailable(textureFile, textureId, null, textureImageWidth, textureImageHeight);
            } finally {
                sourceRemoteUrl = null;
                sourceRemoteId = null;
            }
        }

        /**
         * Called when the data of an image of a glTF reader is available to be retrieved.
         *
         * @param sourceReader       reference to reader.
         * @param textureFile        reference to a File where texture data has been
         *                           temporarily copied.
         * @param textureId          id assigned to the texture.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return false if the texture cannot be processed.
         */
        @Override
        public boolean onTextureDataAvailable(final GLTFReader sourceReader, final File textureFile,
                                              final int textureId, final int textureImageWidth,
                                              final int textureImageHeight) {
            return textureDataAvailable(textureFile, textureId, sourceReader.getTextureFileName(), textureImageWidth,
                    textureImageHeight);
        }

        /**
         * Called when the data of an image of a 3MF reader is available to be retrieved.
         *
         * @param sourceReader       reference to reader.
         * @param textureFile        reference to a File where texture data has been
         *                           temporarily copied.
         * @param textureId          id assigned to the texture.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return false if the texture cannot be processed.
         */
        @Override
        public boolean onTextureDataAvailable(final ThreeMFReader sourceReader, final File textureFile,
                                              final int textureId, final int textureImageWidth,
                                              final int textureImageHeight) {
            return textureDataAvailable(textureFile, textureId, sourceReader.getTextureFileName(), textureImageWidth,
                    textureImageHeight);
        }

        /**
         * Called when the data of an image of a USDZ reader is available to be retrieved.
         *
         * @param sourceReader       reference to reader.
         * @param textureFile        reference to a File where texture data has been
         *                           temporarily copied.
         * @param textureId          id assigned to the texture.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return false if the texture cannot be processed.
         */
        @Override
        public boolean onTextureDataAvailable(final USDZReader sourceReader, final File textureFile,
                                              final int textureId, final int textureImageWidth,
                                              final int textureImageHeight) {
            return textureDataAvailable(textureFile, textureId, sourceReader.getTextureFileName(), textureImageWidth,
                    textureImageHeight);
        }

        /**
         * Called when a JSON reader finds a texture that has a remote URL or identifier. When its image was
         * embedded too, it has already been written (with the remote reference if the output can hold it) and
         * nothing is done.
         *
         * @param sourceReader       reference to reader.
         * @param textureId          id assigned to the texture.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @param remoteUrl          remote URL of the texture, or null.
         * @param remoteId           remote identifier of the texture, or null.
         */
        @Override
        public void onRemoteTexture(final JsonReader sourceReader, final int textureId, final int textureImageWidth,
                                    final int textureImageHeight, final String remoteUrl, final String remoteId) {
            if (pendingFailure != null) {
                // the output is already incomplete
                return;
            }
            if (lastEmbeddedTextureId != null && lastEmbeddedTextureId == textureId) {
                lastEmbeddedTextureId = null;
                return;
            }

            final var tex = createTexture(textureId, null, textureImageWidth, textureImageHeight);

            try {
                if (!processRemoteTexture(tex, remoteUrl, remoteId)) {
                    recordLost(GeometryFeature.TEXTURES);
                }
            } catch (final IOException ex) {
                // this callback cannot throw: the failure is thrown after reading
                pendingFailure = ex;
            }
        }

        // Material reader listener

        /**
         * Called when a texture assigned to a material must be validated to
         * ensure that texture is valid.
         *
         * @param sourceReader  reference to reader.
         * @param texture texture reference to be validated.
         * @return true if texture is valid, false otherwise.
         */
        @Override
        public boolean onValidateTexture(final MaterialReader sourceReader, final Texture texture) {
            var valid = true;
            File textureFile = null;
            if (listener == null) {
                textureFile = defaultTextureFile(texture);
            } else if (!ignoreTextureValidation) {
                textureFile = listener.onValidateTexture(writer, texture);
                valid = texture.isValid();
            }

            if (valid && textureFile != null) {
                try {
                    processTextureFile(texture, textureFile);
                } catch (final IOException ex) {
                    valid = false;
                }

                // notify that texture was validated in case that texture
                // file needs to be removed
                if (listener != null) {
                    listener.onDidValidateTexture(writer, textureFile);
                }
            }

            if (!valid || (textureFile == null && !keepsTextureNames())) {
                recordLost(GeometryFeature.TEXTURES);
            }
            return valid;
        }

        /**
         * Forgets the textures of a previous writing.
         */
        void resetTextures() {
            lastEmbeddedTextureId = null;
        }

        /**
         * Creates the texture of an image that has been found by a reader.
         *
         * @param textureId          id assigned to the texture.
         * @param fileName           file name of the texture, or null if it has none.
         * @param textureImageWidth  width of texture image.
         * @param textureImageHeight height of texture image.
         * @return a new valid texture.
         */
        private static Texture createTexture(final int textureId, final String fileName, final int textureImageWidth,
                                             final int textureImageHeight) {
            final var result = fileName == null ? new Texture(textureId) : new Texture(fileName, textureId);
            result.setWidth(textureImageWidth);
            result.setHeight(textureImageHeight);
            result.setValid(true);
            return result;
        }

        /**
         * Requests the file where an image that may be an external file is stored. Without a listener, an image
         * that is an external file is processed where it is.
         *
         * @param fileName           file name of the textures that use the image, or null if they have none.
         * @param textureId          id assigned to the texture that has been found.
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return File where texture data will be copied to.
         */
        private File namedTextureReceived(final String fileName, final int textureId, final int textureImageWidth,
                                          final int textureImageHeight) {
            if (listener == null && fileName != null) {
                final var texture = createTexture(textureId, fileName, textureImageWidth, textureImageHeight);
                final var textureFile = defaultTextureFile(texture);
                if (textureFile != null) {
                    try {
                        processTextureFile(texture, textureFile);
                    } catch (final IOException ex) {
                        // this callback cannot throw: the failure is thrown after reading
                        pendingFailure = ex;
                    }
                    return null;
                }
            }
            return textureReceived(textureImageWidth, textureImageHeight);
        }

        /**
         * Requests the file where an image inside a package is stored. Without a listener, an image that the writer
         * has nowhere to store is recorded as lost.
         *
         * @param textureImageWidth  width of texture image, or -1 if it is not known.
         * @param textureImageHeight height of texture image, or -1 if it is not known.
         * @return File where texture data will be copied to.
         */
        private File packagedTextureReceived(final int textureImageWidth, final int textureImageHeight) {
            final var result = textureReceived(textureImageWidth, textureImageHeight);
            if (result == null && listener == null) {
                recordLost(GeometryFeature.TEXTURES);
            }
            return result;
        }

        /**
         * Requests the file where an embedded texture is stored.
         *
         * @param textureImageWidth  width of texture image.
         * @param textureImageHeight height of texture image.
         * @return File where texture data will be copied to, or null.
         */
        private File textureReceived(final int textureImageWidth, final int textureImageHeight) {
            if (listener != null) {
                return listener.onTextureReceived(writer, textureImageWidth, textureImageHeight);
            }

            return defaultReceivedTextureFile();
        }

        /**
         * Processes the data of an embedded texture.
         *
         * @param textureFile        file where texture data has been temporarily copied.
         * @param textureId          id assigned to the texture.
         * @param fileName           file name of the textures that use the image, or null if they have none.
         * @param textureImageWidth  width of texture image.
         * @param textureImageHeight height of texture image.
         * @return false if the texture cannot be processed.
         */
        private boolean textureDataAvailable(final File textureFile, final int textureId, final String fileName,
                                             final int textureImageWidth, final int textureImageHeight) {
            var valid = true;
            var convertedFile = textureFile;
            if (textureFile != null) {
                if (listener != null) {
                    // notify that texture data has been copied into texture file
                    // in case it needs to be handled elsewhere (to transform it
                    // into another format)
                    convertedFile = listener.onTextureDataAvailable(writer, textureFile, textureImageWidth,
                            textureImageHeight);
                }

                if (convertedFile != null) {
                    final var tex = createTexture(textureId, fileName, textureImageWidth, textureImageHeight);

                    try {
                        processTextureFile(tex, convertedFile);
                        lastEmbeddedTextureId = textureId;
                    } catch (final IOException ex) {
                        valid = false;
                    }

                    if (listener != null) {
                        listener.onTextureDataProcessed(writer, textureFile, textureImageWidth,
                                textureImageHeight);
                    }
                }
            }
            return valid;
        }
    }

    /**
     * Result of writing the image of a texture declared by the source file.
     */
    private enum DeclaredTextureResult {
        /**
         * Image has been written.
         */
        WRITTEN,

        /**
         * No image has been provided.
         */
        MISSING,

        /**
         * The listener provided an image but rejected the texture.
         */
        REJECTED
    }
}
