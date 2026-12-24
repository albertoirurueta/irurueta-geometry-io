/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import java.io.IOException;

/**
 * Values of a field of X3D (the points of a {@code Coordinate}, the indices of an {@code IndexedFaceSet}) that are kept
 * in a temporary file, so that memory does not depend on their number. Values are written as they arrive and read back
 * in order, any number of times (a {@code DEF} node can be used by several meshes). The file is created by the first
 * value and deleted by {@link #close()}.
 * <p>
 * A store keeps floats or integers, never both: the first value written decides. Instances are not thread safe.
 */
final class X3DStore implements AutoCloseable {

    /**
     * Number of values that are read at once.
     */
    static final int WINDOW = 4096;

    /**
     * Staging file, created by the first value.
     */
    private ChunkStaging staging;

    /**
     * Number of values.
     */
    private long count;

    /**
     * Indicates whether the file has been created and is being written.
     */
    private boolean writing;

    /**
     * Indicates whether the file was finished and can be read.
     */
    private boolean readable;

    /**
     * Indicates whether the file access is open.
     */
    private boolean opened;

    /**
     * Deletes the file. The store can be used again afterwards.
     */
    @Override
    public void close() {
        if (staging != null) {
            staging.close();
            staging = null;
        }
        count = 0;
        writing = false;
        readable = false;
        opened = false;
    }

    /**
     * Adds a float.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    void addFloat(final float value) throws IOException {
        start();
        staging.putFloat(value);
        count++;
    }

    /**
     * Adds an integer.
     *
     * @param value value.
     * @throws IOException if an I/O error occurs.
     */
    void addInt(final int value) throws IOException {
        start();
        staging.putInt(value);
        count++;
    }

    /**
     * Gets the number of values.
     *
     * @return number of values.
     */
    long getCount() {
        return count;
    }

    /**
     * Finishes writing, so that the values can be read. It can be called any number of times.
     *
     * @throws IOException if an I/O error occurs.
     */
    void finish() throws IOException {
        if (writing) {
            writing = false;
            staging.end();
            readable = true;
        }
    }

    /**
     * Reads floats.
     *
     * @param offset index of the first value.
     * @param n      number of values, which must exist.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the values are not there.
     */
    float[] readFloats(final long offset, final int n) throws IOException, GeometryDataException {
        open();
        return staging.readFloats(offset * Float.BYTES, n);
    }

    /**
     * Reads integers.
     *
     * @param offset index of the first value.
     * @param n      number of values, which must exist.
     * @return the values.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the values are not there.
     */
    int[] readInts(final long offset, final int n) throws IOException, GeometryDataException {
        open();
        return staging.readInts(offset * Integer.BYTES, Integer.BYTES, n);
    }

    /**
     * Closes the file access, which is opened again by the next read.
     */
    void closeFileAccess() {
        if (staging != null) {
            staging.closeFileAccess();
        }
        opened = false;
    }

    /**
     * Creates the file if needed.
     *
     * @throws IOException if the file cannot be created.
     */
    private void start() throws IOException {
        if (readable) {
            throw new IllegalStateException("the store was finished");
        }
        if (!writing) {
            staging = new ChunkStaging();
            staging.begin();
            writing = true;
        }
    }

    /**
     * Opens the file access if needed.
     *
     * @throws IOException if the file cannot be opened.
     */
    private void open() throws IOException {
        finish();
        if (staging == null) {
            throw new IllegalStateException("the store has no values");
        }
        if (!opened) {
            staging.openFileAccess();
            opened = true;
        }
    }
}
