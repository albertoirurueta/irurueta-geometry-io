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
import java.nio.BufferUnderflowException;

/**
 * Abstract class defining the interface for file loaders.
 * Specific implementations must be done for each file format to be supported.
 */
public abstract class Loader extends AbstractFileLoader {

    /**
     * Default limit of bytes to keep mapped in memory. By default, all files are
     * mapped.
     */
    public static final long DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY = DEFAULT_FILE_SIZE_LIMIT;

    /**
     * Listener in charge of notifying when the decoding starts, ends or
     * progress events.
     */
    protected LoaderListener listener;

    /**
     * Default Constructor.
     */
    protected Loader() {
        listener = null;
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    protected Loader(final File f) throws IOException {
        super(f);
        listener = null;
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    protected Loader(final LoaderListener listener) {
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
    protected Loader(final File f, final LoaderListener listener) throws IOException {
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
     * @throws IOException     if file does not exist or an I/O error occurs.
     * @throws LoaderException if the file format cannot be determined.
     */
    public static Loader create(final File file) throws IOException, LoaderException {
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
     * @throws IOException     if file does not exist or an I/O error occurs.
     * @throws LoaderException if the file format cannot be determined.
     */
    public static Loader create(final File file, final LoaderListener listener) throws IOException, LoaderException {
        final var format = MeshFormatDetector.detect(file);
        if (format == null) {
            throw new LoaderException("Unknown mesh format of file " + file.getName());
        }
        return switch (format) {
            case MESH_FORMAT_PLY -> new LoaderPLY(file, listener);
            case MESH_FORMAT_STL -> new LoaderSTL(file, listener);
            case MESH_FORMAT_BINARY2 -> new LoaderBinary(file, listener);
            case MESH_FORMAT_OBJ -> new LoaderOBJ(file, listener);
        };
    }

    /**
     * Returns listener of this instance.
     * A listener notifies of start, end and progress change events.
     *
     * @return listener of this instance.
     */
    public LoaderListener getListener() {
        return listener;
    }

    /**
     * Sets listener of this instance.
     * A listener notifies of start, end and progress change events.
     *
     * @param listener listener of this instance.
     * @throws LockedException Raised if this instance is already locked.
     */
    public void setListener(final LoaderListener listener) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        this.listener = listener;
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
    public abstract MeshFormat getMeshFormat();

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
     * This method returns a LoaderIterator to start the iterative process to
     * load a file in small chunks of data.
     *
     * @return a loader iterator to read the file in a step-by-step process.
     * @throws LockedException   raised if this instance is already locked.
     * @throws NotReadyException raised if this instance is not yet ready.
     * @throws IOException       if an I/O error occurs.
     * @throws LoaderException   if file is corrupted or cannot be interpreted.
     */
    public abstract LoaderIterator load() throws LockedException, NotReadyException, IOException, LoaderException;

    /**
     * Runs a step of the loading process (started while this loader is
     * locked) and releases the lock if the step fails, so that this loader
     * can be reused after a corrupted or unreadable file.
     * A premature end of data ({@link BufferUnderflowException}) is reported
     * as a {@link LoaderException}, since it means that file is corrupted.
     *
     * @param operation loading step to be executed.
     * @param <T>       type of result returned by the loading step.
     * @return result of the loading step.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if file is corrupted or cannot be interpreted.
     */
    protected <T> T loadReleasingLockOnFailure(
            final LoadOperation<T> operation)
            throws IOException, LoaderException {
        try {
            return operation.run();
        } catch (final BufferUnderflowException e) {
            setLocked(false);
            throw new LoaderException(e);
        } catch (final IOException | LoaderException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
    }

    /**
     * Reads a chunk of data while iterating a file and releases the lock of
     * this loader if reading fails, so that this loader can be reused after a
     * corrupted or unreadable file.
     * A premature end of data ({@link BufferUnderflowException}) is reported
     * as a {@link LoaderException}, since it means that file is corrupted.
     *
     * @param operation reading step to be executed.
     * @return read chunk of data.
     * @throws IOException           if an I/O error occurs.
     * @throws LoaderException       if file is corrupted or cannot be
     *                               interpreted.
     * @throws NotAvailableException if no more data is available.
     */
    protected DataChunk readReleasingLockOnFailure(
            final ReadOperation operation)
            throws IOException, LoaderException, NotAvailableException {
        try {
            return operation.run();
        } catch (final BufferUnderflowException e) {
            setLocked(false);
            throw new LoaderException(e);
        } catch (final IOException | LoaderException
                       | NotAvailableException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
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
    void prepareLoading() throws LockedException, NotReadyException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }

        setLocked(true);
        if (listener != null) {
            listener.onLoadStart(this);
        }
    }

    /**
     * Creates a listener that restarts the stream and unlocks this loader
     * once an iterator finishes.
     *
     * @return listener to be set to the iterator.
     */
    LoaderIteratorListener createRestartingIteratorListener() {
        return new RestartingIteratorListener();
    }

    /**
     * Step of the loading process executed while this loader is locked.
     *
     * @param <T> type of result returned by the loading step.
     */
    @FunctionalInterface
    protected interface LoadOperation<T> {

        /**
         * Executes loading step.
         *
         * @return result of the loading step.
         * @throws IOException     if an I/O error occurs.
         * @throws LoaderException if file is corrupted or cannot be
         *                         interpreted.
         */
        T run() throws IOException, LoaderException;
    }

    /**
     * Reads a chunk of data while iterating a file.
     */
    @FunctionalInterface
    protected interface ReadOperation {

        /**
         * Reads a chunk of data.
         *
         * @return read chunk of data.
         * @throws IOException           if an I/O error occurs.
         * @throws LoaderException       if file is corrupted or cannot be
         *                               interpreted.
         * @throws NotAvailableException if no more data is available.
         */
        DataChunk run()
                throws IOException, LoaderException, NotAvailableException;
    }

    /**
     * Internal listener to be notified when loading process finishes.
     * This listener is used to free resources when loading process finishes.
     */
    private class RestartingIteratorListener implements LoaderIteratorListener {

        /**
         * Method to be notified when the loading process finishes.
         *
         * @param iterator iterator loading the file in chunks.
         */
        @Override
        public void onIteratorFinished(final LoaderIterator iterator) {
            // because iterator is finished, we should allow subsequent calls to
            // load method
            try {
                // attempt restart stream to initial position
                reader.seek(0);
            } catch (final Exception ignored) {
                // this is the best effort operation, if it fails it is ignored
            }

            // on subsequent calls
            if (listener != null) {
                listener.onLoadEnd(Loader.this);
            }
            setLocked(false);
        }
    }
}
