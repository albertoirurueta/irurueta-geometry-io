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

import com.irurueta.geometry.io.internal.core.ImageSize;
import com.irurueta.geometry.io.internal.gltf.GLTFScene;
import com.irurueta.geometry.io.internal.threemf.ThreeMFChunkBuilder;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModelReader;
import com.irurueta.geometry.io.internal.threemf.ThreeMFPackage;
import com.irurueta.geometry.io.internal.threemf.ThreeMFScene;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.Set;
import javax.imageio.stream.MemoryCacheImageInputStream;

/**
 * Loads a 3MF file: a ZIP package with an XML model of the core specification, with the Materials and Properties
 * extension (base materials, colors and textures) and the production extension (objects in other parts of the
 * package). Beam lattices, slices and other extensions that a file requires are rejected with a clear error.
 * <p>
 * The structure of the model is read when {@link #read()} is called, and the data that grows with the meshes
 * (positions, triangles, colors and texture coordinates) is staged in temporary files, because ZIP entries can only
 * be read in order and triangles can refer to any vertex. The images used by the textures are delivered to the
 * listener (when it is a {@link ThreeMFReaderListener}). Each call to {@link DataChunkIterator#next()} returns
 * a chunk of a mesh of a build item (or of an object that no other refers to if there are no items), in depth-first
 * order, with the transforms of the components and the item applied to its data, so chunks have no transform.
 * Memory does not depend on the size of the file.
 * <p>
 * Coordinates are returned as stored, whatever the unit of the file, which is available in {@link #getUnit()} once
 * the file has been loaded. Chunks have at most {@link #getMaxVerticesInChunk()} vertices, and there is a chunk for
 * each material of a mesh. Progress is notified with the bytes read (half of the progress) and the triangles
 * returned over the total (the other half), and never goes back.
 */
public class ThreeMFReader extends GeometryReader {

    /**
     * Progress that is reached when the file has been read and staged.
     */
    private static final float STAGING_PROGRESS = 0.5f;

    /**
     * Number of indices of a triangle.
     */
    private static final int INDICES_PER_TRIANGLE = 3;

    /**
     * Size of the blocks in which images are copied.
     */
    private static final int COPY_BLOCK_SIZE = 64 * 1024;

    /**
     * Last progress notified while loading. Progress never goes back.
     */
    private float lastProgress;

    /**
     * Package that is being loaded, or null if no loading has started.
     */
    private ThreeMFPackage threeMFPackage;

    /**
     * Staged model, or null if no loading has started.
     */
    private ThreeMFStagedModel model;

    /**
     * Unit of the last file that has been read, or null if none has been read.
     */
    private ThreeMFUnit unit;

    /**
     * Features whose invalid data has been repaired.
     */
    private final Set<GeometryFeature> repairedFeatures = EnumSet.noneOf(GeometryFeature.class);

    /**
     * Part name of the image that is being delivered to the listener, or null if it has none.
     */
    private String textureFileName;

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     */
    public ThreeMFReader() {
        super();
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public ThreeMFReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param listener listener to be notified of loading progress.
     */
    public ThreeMFReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     * The maximum number of vertices in a chunk is {@link #DEFAULT_MAX_VERTICES_IN_CHUNK}.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress.
     * @throws IOException if an I/O error occurs.
     */
    public ThreeMFReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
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
     * @return {@link GeometryFormat#THREE_MF}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.THREE_MF;
    }

    /**
     * Determines if the file is a 3MF package: a ZIP file whose root relationships refer to a 3D model that exists.
     * The model is not read until {@link #read()}.
     *
     * @return true if file looks like a 3MF file, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        return ThreeMFPackage.isThreeMF(file);
    }

    /**
     * Gets the unit declared by the file that has been loaded. Coordinates are never scaled by this loader.
     *
     * @return unit of the file, or null if no file has been loaded yet. It is kept after the loading ends.
     */
    public ThreeMFUnit getUnit() {
        return unit;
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
            // a file without geometry ends at once
            iterator.finish();
        }
        return iterator;
    }

    /**
     * Closes the file provided to this loader, and deletes the temporary files, if any.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        releaseResources();
        super.close();
    }

    /**
     * Gets the features whose data was found in the file but could not be represented and was ignored.
     *
     * @return features.
     */
    @Override
    Set<GeometryFeature> getRepairedFeatures() {
        return EnumSet.copyOf(repairedFeatures);
    }

    /**
     * Gets the name of the part of the image that is being delivered to the listener, which is the name of the
     * textures that use it, so that a writer can relate them.
     *
     * @return part name, or null if no image is being delivered.
     */
    String getTextureFileName() {
        return textureFileName;
    }

    /**
     * Indicates whether the temporary files of the loading in progress exist.
     *
     * @return true if there are temporary files, which is false after the loading ends, fails, is abandoned or the
     * loader is closed.
     */
    boolean hasTemporaryFiles() {
        return model != null;
    }

    /**
     * Abandons the loading process, if any, deleting the temporary files.
     */
    @Override
    void abandonReading() {
        releaseResources();
        super.abandonReading();
    }

    /**
     * Reads the structure, stages the data, delivers the images and creates the iterator.
     *
     * @return iterator over the chunks.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    private ThreeMFReaderIterator startReading() throws IOException, GeometryDataException {
        releaseResources();
        repairedFeatures.clear();
        unit = null;
        try {
            threeMFPackage = new ThreeMFPackage(file);
            model = ThreeMFModelReader.read(threeMFPackage);
            repairedFeatures.addAll(model.getRepairedFeatures());
            notifyProgress(STAGING_PROGRESS);
            deliverImages();
            final var iterator = new ThreeMFReaderIterator(createRestartingIteratorListener());
            unit = model.getUnit();
            return iterator;
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            releaseResources();
            throw e;
        }
    }

    /**
     * Delivers to the listener the images used by the textures, each one once and sorted by the name of their part.
     * An image that is not in the package is not delivered. If the listener is not a {@link ThreeMFReaderListener},
     * images are not delivered.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImages() throws IOException, GeometryDataException {
        if (!(listener instanceof final ThreeMFReaderListener threeMFListener)) {
            return;
        }
        try {
            for (final var image : model.getImageIds().entrySet()) {
                final var path = image.getKey();
                if (threeMFPackage.hasPart(path)) {
                    textureFileName = path;
                    deliverImage(threeMFListener, path, image.getValue());
                }
            }
        } finally {
            textureFileName = null;
        }
    }

    /**
     * Delivers an image.
     *
     * @param threeMFListener listener.
     * @param path            name of the part of the image.
     * @param textureId       identifier of the image.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the image cannot be read or the listener rejects it.
     */
    private void deliverImage(final ThreeMFReaderListener threeMFListener, final String path, final int textureId)
            throws IOException, GeometryDataException {
        final int[] size;
        try (var input = new MemoryCacheImageInputStream(threeMFPackage.open(path))) {
            size = ImageSize.read(input);
        }
        final var textureFile = threeMFListener.onTextureReceived(this, textureId, size[0], size[1]);
        if (textureFile == null) {
            return;
        }
        try (var in = threeMFPackage.open(path); var out = Files.newOutputStream(textureFile.toPath())) {
            final var block = new byte[COPY_BLOCK_SIZE];
            int read;
            while ((read = in.read(block)) > 0) {
                out.write(block, 0, read);
            }
        }
        if (!threeMFListener.onTextureDataAvailable(this, textureFile, textureId, size[0], size[1])) {
            throw new GeometryDataException();
        }
    }

    /**
     * Releases the temporary files and the package that this loader has created, but not the one of the file.
     */
    private void releaseResources() {
        if (model != null) {
            model.close();
            model = null;
        }
        if (threeMFPackage != null) {
            try {
                threeMFPackage.close();
            } catch (final IOException ignored) {
                // best effort: nothing else can be done with the package
            }
            threeMFPackage = null;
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
     * Loader iterator in charge of returning the chunks of the model, one by one and in order.
     */
    private class ThreeMFReaderIterator implements DataChunkIterator {

        /**
         * Instances of the meshes to be returned.
         */
        private final Iterator<ThreeMFScene.Instance> instances;

        /**
         * Listener to be notified when all chunks have been read.
         */
        private final DataChunkIteratorListener iteratorListener;

        /**
         * Materials and textures, shared by all the chunks.
         */
        private final ThreeMFChunkBuilder.Resources resources = new ThreeMFChunkBuilder.Resources();

        /**
         * Number of triangles of all the instances.
         */
        private final double totalTriangles;

        /**
         * Instance whose chunks are being returned, or null if there are no more chunks.
         */
        private ThreeMFScene.Instance current;

        /**
         * Builder of the chunks of the current instance, or null if there are no more chunks.
         */
        private ThreeMFChunkBuilder builder;

        /**
         * Number of triangles that have been returned.
         */
        private double returnedTriangles;

        /**
         * Constructor.
         *
         * @param iteratorListener       listener to be notified when all chunks have been read.
         * @throws GeometryDataException if the first mesh cannot be read.
         */
        ThreeMFReaderIterator(final DataChunkIteratorListener iteratorListener) throws GeometryDataException {
            this.iteratorListener = iteratorListener;
            instances = model.getScene().iterator();
            totalTriangles = model.getScene().getTotalTriangles();
            advance();
        }

        /**
         * Indicates if there is another chunk of data to be loaded.
         *
         * @return true if there is another chunk of data, false otherwise.
         */
        @Override
        public boolean hasNext() {
            return builder != null;
        }

        /**
         * Loads and returns next chunk of data, if available.
         *
         * @return next chunk of data.
         * @throws NotAvailableException thrown if no more data is available.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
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
         * Notifies that the iterator has finished, releasing the temporary files.
         */
        void finish() {
            releaseResources();
            notifyProgress(1.0f);
            iteratorListener.onIteratorFinished(this);
        }

        /**
         * Reads next chunk. The temporary files are deleted if reading fails.
         *
         * @return next chunk.
         * @throws GeometryDataException if file data is corrupt or cannot be understood.
         * @throws IOException           if an I/O error occurs.
         */
        private DataChunk readNextChunk() throws GeometryDataException, IOException {
            try {
                final var chunk = builder.next();
                if (!chunk.isNameAvailable() && current.name() != null) {
                    chunk.setName(current.name());
                }
                chunk.setTransform(GLTFScene.transformOf(current.transform()));
                chunk.applyTransform();
                returnedTriangles += chunk.isIndicesDataAvailable()
                        ? chunk.getIndicesData().length / (double) INDICES_PER_TRIANGLE : 0.0;
                if (totalTriangles > 0.0) {
                    notifyProgress((float) (STAGING_PROGRESS
                            + (1.0f - STAGING_PROGRESS) * Math.min(1.0, returnedTriangles / totalTriangles)));
                }
                advance();
                return chunk;
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                builder = null;
                releaseResources();
                throw e;
            }
        }

        /**
         * Moves to the next instance with chunks left, if the current one has none.
         *
         * @throws GeometryDataException if the limit of vertices cannot hold a triangle.
         */
        private void advance() throws GeometryDataException {
            while (builder == null || !builder.hasNext()) {
                if (!instances.hasNext()) {
                    builder = null;
                    current = null;
                    return;
                }
                current = instances.next();
                builder = new ThreeMFChunkBuilder(model, current.object(), current.mesh(),
                        getEffectiveMaxVerticesInChunk(), resources);
            }
        }
    }
}
