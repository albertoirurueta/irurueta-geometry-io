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

import com.irurueta.geometry.io.internal.core.GeometryFormatDetector;
import java.io.File;
import java.io.IOException;
import java.nio.BufferUnderflowException;
import java.util.List;
import java.util.Set;

/**
 * Abstract class defining the interface for file loaders.
 * Specific implementations must be done for each file format to be supported.
 */
public abstract class GeometryReader extends AbstractFileReader {

    /**
     * Default limit of bytes to keep mapped in memory. By default, all files are
     * mapped.
     */
    public static final long DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY = DEFAULT_FILE_SIZE_LIMIT;

    /**
     * Maximum number of vertices in a chunk whose indices fit in 16 bits
     * (65535). Fits OpenGL ES 2.0 and WebGL 1 (without the 32 bit index
     * extension), Vertex Buffer Objects with {@code GL_UNSIGNED_SHORT}
     * indices, and any renderer limited to 16 bit indices.
     */
    public static final int MAX_VERTICES_16_BIT_INDICES = 0xffff;

    /**
     * Maximum number of vertices in a chunk whose indices fit in 24 bits
     * (16777215). Fits renderers or GPU formats that store indices in 3 bytes.
     */
    public static final int MAX_VERTICES_24_BIT_INDICES = 0xffffff;

    /**
     * Value of the maximum number of vertices in a chunk that places no limit
     * other than the one imposed by Java arrays (see
     * {@link #getEffectiveMaxVerticesInChunk()}). Each mesh (or material of a
     * mesh) is returned in a single chunk. Fits OpenGL ES 3.0, WebGL 2,
     * desktop OpenGL, Vulkan, Metal, DirectX and any renderer with 32 bit
     * indices.
     */
    public static final int UNLIMITED_VERTICES = Integer.MAX_VALUE;

    /**
     * Default maximum number of vertices to keep in a chunk. This is 65535,
     * which corresponds to the maximum value allowed by graphical layers such
     * as OpenGL when working with Vertex Buffer Objects and 16 bit indices.
     */
    public static final int DEFAULT_MAX_VERTICES_IN_CHUNK = MAX_VERTICES_16_BIT_INDICES;

    /**
     * Minimum allowed value for maximum number of vertices in chunk, which is
     * one.
     */
    public static final int MIN_MAX_VERTICES_IN_CHUNK = 1;

    /**
     * Maximum number of vertices that a chunk can hold using Java arrays, so
     * that {@code 4 * vertices} (the largest number of values per vertex)
     * never exceeds the maximum length of an array.
     */
    static final int MAX_VERTICES_IN_ARRAYS = (Integer.MAX_VALUE - 8) / 4;

    /**
     * Listener in charge of notifying when the decoding starts, ends or
     * progress events.
     */
    protected GeometryReaderListener listener;

    /**
     * Maximum number of vertices allowed in a chunk.
     */
    private int maxVerticesInChunk = DEFAULT_MAX_VERTICES_IN_CHUNK;

    /**
     * Default Constructor.
     */
    protected GeometryReader() {
        listener = null;
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    protected GeometryReader(final File f) throws IOException {
        super(f);
        listener = null;
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    protected GeometryReader(final GeometryReaderListener listener) {
        this.listener = listener;
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    protected GeometryReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f);
        this.listener = listener;
    }

    /**
     * Creates a loader for provided file, choosing its format from the file
     * content and, if the content is not recognised, from the file extension.
     * The caller must close the returned loader once it is no longer needed.
     *
     * @param file file to be loaded.
     * @return a loader ready to load provided file.
     * @throws IOException           if file does not exist or an I/O error occurs.
     * @throws GeometryDataException if the file format cannot be determined.
     */
    public static GeometryReader create(final File file) throws IOException, GeometryDataException {
        return create(file, null);
    }

    /**
     * Creates a loader for provided file, choosing its format from the file
     * content and, if the content is not recognised, from the file extension.
     * The caller must close the returned loader once it is no longer needed.
     *
     * @param file     file to be loaded.
     * @param listener listener to notify start, end and progress events.
     * @return a loader ready to load provided file.
     * @throws IOException           if file does not exist or an I/O error occurs.
     * @throws GeometryDataException if the file format cannot be determined.
     */
    public static GeometryReader create(final File file, final GeometryReaderListener listener)
            throws IOException, GeometryDataException {
        final var format = GeometryFormatDetector.detect(file);
        if (format == null) {
            throw new GeometryDataException("Unknown mesh format of file " + file.getName());
        }
        return switch (format) {
            case PLY -> new PLYReader(file, listener);
            case STL -> new STLReader(file, listener);
            case BINARY2, BINARY3 -> new BinaryReader(file, listener);
            case OBJ -> new OBJReader(file, listener);
            case JSON -> new JsonReader(file, listener);
            case GLTF -> new GLTFReader(file, listener);
            case THREE_MF -> new ThreeMFReader(file, listener);
            case USDZ -> new USDZReader(file, listener);
            case XYZ -> new XYZReader(file, listener);
            case PCD -> new PCDReader(file, listener);
            case E57 -> new E57Reader(file, listener);
            case LAS -> new LASReader(file, listener);
            case COLMAP -> new COLMAPReader(file, listener);
            case NVM -> new NVMReader(file, listener);
            case BUNDLER -> new BundlerReader(file, listener);
            case MESHROOM -> new MeshroomReader(file, listener);
            case THREE_DS -> new ThreeDSReader(file, listener);
            case OFF -> new OFFReader(file, listener);
            case VTK -> new VTKReader(file, listener);
            case COLLADA -> new COLLADAReader(file, listener);
            case DXF -> new DXFReader(file, listener);
            case X3D -> new X3DReader(file, listener);
            case SPLAT -> new SPLATReader(file, listener);
            case SPZ -> new SPZReader(file, listener);
        };
    }

    /**
     * Returns listener of this instance.
     * A listener notifies of start, end and progress change events.
     *
     * @return listener of this instance.
     */
    public GeometryReaderListener getListener() {
        return listener;
    }

    /**
     * Sets listener of this instance.
     * A listener notifies of start, end and progress change events.
     *
     * @param listener listener of this instance.
     * @throws LockedException Raised if this instance is already locked.
     */
    public void setListener(final GeometryReaderListener listener) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.listener = listener;
    }

    /**
     * Returns maximum number of vertices allowed in a chunk.
     * Once this value is exceeded when loading a file, a new chunk of data is
     * created. See {@link #MAX_VERTICES_16_BIT_INDICES},
     * {@link #MAX_VERTICES_24_BIT_INDICES} and {@link #UNLIMITED_VERTICES}.
     *
     * @return maximum number of vertices allowed in a chunk.
     */
    public int getMaxVerticesInChunk() {
        return maxVerticesInChunk;
    }

    /**
     * Sets maximum number of vertices allowed in a chunk.
     * Once this value is exceeded when loading a file, a new chunk of data is
     * created. See {@link #MAX_VERTICES_16_BIT_INDICES},
     * {@link #MAX_VERTICES_24_BIT_INDICES} and {@link #UNLIMITED_VERTICES}.
     *
     * @param maxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws LockedException          raised if this instance is already locked.
     * @throws IllegalArgumentException if provided value is lower than
     *                                  {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public void setMaxVerticesInChunk(final int maxVerticesInChunk) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Determines whether enough parameters have been set so that the loading
     * process can start.
     *
     * @return True if this instance is ready to start loading a file, false
     * otherwise.
     */
    public abstract boolean isReady();

    /**
     * Returns mesh format this instance is capable of loading.
     *
     * @return Mesh format.
     */
    public abstract GeometryFormat getGeometryFormat();

    /**
     * Determines if provided file is a valid file that can be read by this
     * loader.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    public abstract boolean isValidFile() throws LockedException, IOException;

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
    public abstract DataChunkIterator read()
            throws LockedException, NotReadyException, IOException, GeometryDataException;

    /**
     * Runs a step of the loading process (started while this loader is
     * locked) and releases the lock if the step fails, so that this loader
     * can be reused after a corrupted or unreadable file.
     * A premature end of data ({@link BufferUnderflowException}) is reported
     * as a {@link GeometryDataException}, since it means that file is corrupted.
     *
     * @param operation loading step to be executed.
     * @param <T>       type of result returned by the loading step.
     * @return result of the loading step.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    protected <T> T readReleasingLockOnFailure(
            final ReadOperation<T> operation)
            throws IOException, GeometryDataException {
        try {
            return operation.run();
        } catch (final BufferUnderflowException e) {
            setLocked(false);
            throw new GeometryDataException(e);
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
    }

    /**
     * Reads a chunk of data while iterating a file and releases the lock of
     * this loader if reading fails, so that this loader can be reused after a
     * corrupted or unreadable file.
     * A premature end of data ({@link BufferUnderflowException}) is reported
     * as a {@link GeometryDataException}, since it means that file is corrupted.
     *
     * @param operation reading step to be executed.
     * @return read chunk of data.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be
     *                               interpreted.
     * @throws NotAvailableException if no more data is available.
     */
    protected DataChunk readChunkReleasingLockOnFailure(
            final ReadChunkOperation operation)
            throws IOException, GeometryDataException, NotAvailableException {
        try {
            return operation.run();
        } catch (final BufferUnderflowException e) {
            setLocked(false);
            throw new GeometryDataException(e);
        } catch (final IOException | GeometryDataException
                       | NotAvailableException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
    }

    /**
     * Sets maximum number of vertices allowed in a chunk without checking
     * whether this instance is locked. Intended for constructors.
     *
     * @param newMaxVerticesInChunk maximum number of vertices allowed in a chunk.
     * @throws IllegalArgumentException if provided value is lower than
     *                                  {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    final void internalSetMaxVerticesInChunk(final int newMaxVerticesInChunk) {
        if (newMaxVerticesInChunk < MIN_MAX_VERTICES_IN_CHUNK) {
            throw new IllegalArgumentException();
        }
        maxVerticesInChunk = newMaxVerticesInChunk;
    }

    /**
     * Gets the maximum number of vertices allowed in a chunk that can actually
     * be used: the minimum of the configured value and
     * {@link #MAX_VERTICES_IN_ARRAYS}.
     *
     * @return effective maximum number of vertices in a chunk.
     */
    final int getEffectiveMaxVerticesInChunk() {
        return Math.min(maxVerticesInChunk, MAX_VERTICES_IN_ARRAYS);
    }

    /**
     * Gets the materials that declare a diffuse texture by file name in the source file, which no material loader
     * announces (PLY and 3DS files). Writers request the image of each one.
     *
     * @return materials of the last load that have a texture, empty by default.
     */
    List<Material> getTextureMaterials() {
        return List.of();
    }

    /**
     * Checks that a file has been set and that this loader is not locked, so
     * that the file can be validated.
     *
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if no file has been set.
     */
    void checkCanValidateFile() throws LockedException, IOException {
        if (!hasFile()) {
            throw new IOException();
        }
        if (isLocked()) {
            throw new LockedException();
        }
    }

    /**
     * Prepares the loading process: checks that this loader is neither locked
     * nor not ready, locks it and notifies the listener.
     *
     * @throws LockedException   raised if this instance is already locked.
     * @throws NotReadyException raised if this instance is not yet ready.
     */
    void prepareReading() throws LockedException, NotReadyException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }

        setLocked(true);
        if (listener != null) {
            listener.onReadStart(this);
        }
    }

    /**
     * Gets the features whose invalid data was replaced by valid values while loading, which a writer reports as lost.
     * By default, loaders do not repair data.
     *
     * @return features repaired by the loading in progress or by the last one.
     */
    Set<GeometryFeature> getRepairedFeatures() {
        return Set.of();
    }

    /**
     * Indicates whether a file is read by this loader besides the main file, such as the external buffers of a glTF
     * file. A writer must not write over it. By default, a loader reads only its main file.
     *
     * @param output file to be checked, which exists.
     * @return true if the loader reads the file.
     * @throws IOException if files cannot be compared.
     */
    boolean readsFile(final File output) throws IOException {
        return false;
    }

    /**
     * Abandons the loading process, if any, so that this loader can be
     * configured and the file can be loaded again from its start, although
     * there are chunks left to read.
     */
    void abandonReading() {
        try {
            fileAccess.seek(0);
        } catch (final Exception ignored) {
            // this is the best effort operation, if it fails it is ignored
        }
        setLocked(false);
    }

    /**
     * Creates a listener that restarts the stream and unlocks this loader
     * once an iterator finishes.
     *
     * @return listener to be set to the iterator.
     */
    DataChunkIteratorListener createRestartingIteratorListener() {
        return new RestartingIteratorListener();
    }

    /**
     * Step of the loading process executed while this loader is locked.
     *
     * @param <T> type of result returned by the loading step.
     */
    @FunctionalInterface
    protected interface ReadOperation<T> {

        /**
         * Executes loading step.
         *
         * @return result of the loading step.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file is corrupted or cannot be
         *                               interpreted.
         */
        T run() throws IOException, GeometryDataException;
    }

    /**
     * Reads a chunk of data while iterating a file.
     */
    @FunctionalInterface
    protected interface ReadChunkOperation {

        /**
         * Reads a chunk of data.
         *
         * @return read chunk of data.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if file is corrupted or cannot be
         *                               interpreted.
         * @throws NotAvailableException if no more data is available.
         */
        DataChunk run()
                throws IOException, GeometryDataException, NotAvailableException;
    }

    /**
     * Internal listener to be notified when loading process finishes.
     * This listener is used to free resources when loading process finishes.
     */
    private class RestartingIteratorListener implements DataChunkIteratorListener {

        /**
         * Method to be notified when the loading process finishes.
         *
         * @param iterator iterator loading the file in chunks.
         */
        @Override
        public void onIteratorFinished(final DataChunkIterator iterator) {
            // because iterator is finished, we should allow subsequent calls to
            // load method
            try {
                // attempt restart stream to initial position
                fileAccess.seek(0);
            } catch (final Exception ignored) {
                // this is the best effort operation, if it fails it is ignored
            }

            // on subsequent calls
            if (listener != null) {
                listener.onReadEnd(GeometryReader.this);
            }
            setLocked(false);
        }
    }
}
