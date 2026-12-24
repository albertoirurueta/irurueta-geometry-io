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
import java.util.Set;

/**
 * Abstract class defining the interface for classes in charge of loading
 * materials.
 */
public abstract class MaterialLoader extends AbstractFileLoader {

    /**
     * Maximum allowed file size to keep cached in memory. Files exceeding this
     * size will just be streamed. By default, all files are mapped.
     */
    public static final long DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY = DEFAULT_FILE_SIZE_LIMIT;

    /**
     * Constant defining whether textures must be validated by default.
     */
    public static final boolean DEFAULT_TEXTURE_VALIDATION_ENABLED = true;

    /**
     * Listener in charge of notifying when the decoding starts, ends or
     * progress events.
     */
    protected MaterialLoaderListener listener;

    /**
     * Indicates if texture images must be validated to ensure that they are
     * valid image files.
     */
    protected volatile boolean textureValidationEnabled;

    /**
     * Default Constructor.
     */
    protected MaterialLoader() {
        listener = null;
        textureValidationEnabled = DEFAULT_TEXTURE_VALIDATION_ENABLED;
    }

    /**
     * Constructor.
     *
     * @param f material file to be read.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    protected MaterialLoader(final File f) throws IOException {
        super(f);
        listener = null;
        textureValidationEnabled = DEFAULT_TEXTURE_VALIDATION_ENABLED;
    }

    /**
     * Constructor.
     *
     * @param listener material listener to notify start, end and progress
     *                 events.
     */
    protected MaterialLoader(final MaterialLoaderListener listener) {
        this.listener = listener;
        textureValidationEnabled = DEFAULT_TEXTURE_VALIDATION_ENABLED;
    }

    /**
     * Constructor.
     *
     * @param f        material file to be read.
     * @param listener material listener to notify start, end and progress
     *                 events.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    protected MaterialLoader(final File f, final MaterialLoaderListener listener) throws IOException {
        super(f);
        this.listener = listener;
        textureValidationEnabled = DEFAULT_TEXTURE_VALIDATION_ENABLED;
    }

    /**
     * Indicates if textures must be validated to ensure that image files are
     * valid files.
     *
     * @return true if textures must be validated, false otherwise.
     */
    public boolean isTextureValidationEnabled() {
        return textureValidationEnabled;
    }

    /**
     * Specifies whether textures must be validated to ensure that image files
     * are valid files.
     *
     * @param textureValidationEnabled true if textures must be validated, false
     *                                 otherwise.
     */
    public void setTextureValidationEnabled(final boolean textureValidationEnabled) {
        this.textureValidationEnabled = textureValidationEnabled;
    }

    /**
     * Returns material listener of this instance.
     * A material listener notifies of start, end and progress change events.
     *
     * @return material listener of this instance.
     */
    public MaterialLoaderListener getListener() {
        return listener;
    }

    /**
     * Sets material listener of this instance.
     * A material listener notifies of start, end and progress change events.
     *
     * @param listener material listener of this instance.
     * @throws LockedException Raised if this instance is already locked.
     */
    public void setListener(final MaterialLoaderListener listener) throws LockedException {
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
     * Starts the loading process of provided file.
     * This method returns a set containing all the materials that have been
     * loaded.
     *
     * @return a set containing all the materials that have been loaded.
     * @throws LockedException       raised if this instance is already locked.
     * @throws NotReadyException     raised if this instance is not yet ready.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    public abstract Set<Material> load() throws LockedException, NotReadyException, IOException, GeometryDataException;

    /**
     * Runs a step of the loading process (started while this loader is
     * locked) and releases the lock if the step fails, so that this loader
     * can be reused after a corrupted or unreadable file.
     *
     * @param operation loading step to be executed.
     * @param <T>       type of result returned by the loading step.
     * @return result of the loading step.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if file is corrupted or cannot be interpreted.
     */
    protected <T> T loadReleasingLockOnFailure(
            final GeometryLoader.LoadOperation<T> operation)
            throws IOException, GeometryDataException {
        try {
            return operation.run();
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            setLocked(false);
            throw e;
        }
    }
}
