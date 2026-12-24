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

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;

/**
 * Base class sharing the file handling code of {@link GeometryReader} and
 * {@link MaterialReader}: file access selection (memory mapped or streamed), file
 * management and locking.
 */
abstract class AbstractFileReader implements Closeable {

    /**
     * Default limit of bytes to keep mapped in memory. By default, all files are
     * mapped, since it is much faster than streaming them and mapped data does
     * not use the Java heap.
     */
    static final long DEFAULT_FILE_SIZE_LIMIT = Long.MAX_VALUE;

    /**
     * Instance in charge of reading data from file.
     */
    protected AbstractFileAccess fileAccess;

    /**
     * Boolean indicating that this instance is locked because decoding is being
     * done.
     */
    protected boolean locked;

    /**
     * File to be read.
     */
    protected File file;

    /**
     * Limit of bytes to keep mapped in memory. If provided file exceeds this
     * value, then it is not mapped into memory.
     */
    private volatile long fileSizeLimitToKeepInMemory;

    /**
     * Default Constructor.
     */
    protected AbstractFileReader() {
        fileSizeLimitToKeepInMemory = DEFAULT_FILE_SIZE_LIMIT;
        fileAccess = null;
        locked = false;
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    protected AbstractFileReader(final File f) throws IOException {
        this();
        file = f;
        fileAccess = createFileAccess(f);
    }

    /**
     * Get maximum size (in bytes) to determine whether a file is completely
     * cached in memory (if lower than maximum size), or if it is just streamed
     * (if greater than maximum size).
     *
     * @return Maximum size to determine whether file is cached in memory or not.
     */
    public long getFileSizeLimitToKeepInMemory() {
        return fileSizeLimitToKeepInMemory;
    }

    /**
     * Sets maximum size (in bytes) to determine whether a file is completely
     * cached in memory (if lower than maximum size), or if it is just streamed
     * (if greater than maximum size).
     *
     * @param fileSizeLimitToKeepInMemory maximum size to determine whether file
     *                                    is cached in memory or not.
     * @throws LockedException if loader is locked because it is currently
     *                         processing a file.
     */
    public void setFileSizeLimitToKeepInMemory(final long fileSizeLimitToKeepInMemory) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }

        this.fileSizeLimitToKeepInMemory = fileSizeLimitToKeepInMemory;
    }

    /**
     * Indicates whether a file to be loaded has already been set.
     *
     * @return True if file has already been provided, false otherwise.
     */
    public boolean hasFile() {
        return fileAccess != null;
    }

    /**
     * Sets file to be loaded.
     *
     * @param f file to be loaded.
     * @throws LockedException raised if this instance is loaded because a file
     *                         is already being loaded.
     * @throws IOException     raised if provided file does not exist or if an I/O
     *                         exception occurs.
     */
    public void setFile(final File f) throws LockedException, IOException {
        if (isLocked()) {
            throw new LockedException();
        }
        file = f;

        if (fileAccess != null) {
            // close previous file
            fileAccess.close();
        }

        fileAccess = createFileAccess(f);
    }

    /**
     * Closes file provided to this loader.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Override
    public void close() throws IOException {
        if (fileAccess != null) {
            fileAccess.close();
            fileAccess = null;
        }
    }

    /**
     * Determines whether this instance is locked.
     * A loader remains locked while decoding of a file is being done.
     * This instance will remain locked once the loading process starts until
     * it finishes either successfully or not.
     * While this instance remains locked no parameters can be changed,
     * otherwise a LockedException will be raised.
     *
     * @return True if instance is locked, false otherwise.
     */
    public synchronized boolean isLocked() {
        return locked;
    }

    /**
     * Sets the lock value of this instance so that no parameters cannot be
     * changed until this instance is unlocked.
     *
     * @param locked value that determines whether this instance is locked or
     *               not.
     */
    protected synchronized void setLocked(final boolean locked) {
        this.locked = locked;
    }

    /**
     * Creates a file access for provided file. Files smaller than the limit to keep
     * in memory are memory mapped, otherwise they are streamed.
     *
     * @param f file to be read.
     * @return a file access for provided file.
     * @throws IOException raised if provided file does not exist or an I/O
     *                     exception occurs.
     */
    AbstractFileAccess createFileAccess(final File f) throws IOException {
        if (f.length() < fileSizeLimitToKeepInMemory) {
            return new MappedFileAccess(f, FileChannel.MapMode.READ_ONLY);
        } else {
            return new FileAccess(f, FileChannel.MapMode.READ_ONLY);
        }
    }
}
