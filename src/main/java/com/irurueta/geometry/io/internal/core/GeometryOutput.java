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
package com.irurueta.geometry.io.internal.core;

import com.irurueta.geometry.io.JsonWriter;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.Objects;

/**
 * Destination of the main data of a writer: either a file, or a stream owned by the caller.
 * The stream returned by {@link #open()} is buffered. Closing it closes a file, but only flushes a stream given by the
 * caller, so the caller keeps its ownership, as {@link JsonWriter} does.
 */
public final class GeometryOutput {

    /**
     * Size in bytes of the buffer of the opened stream.
     */
    public static final int BUFFER_SIZE = 64 * 1024;

    /**
     * File to write to, or null when writing to a stream.
     */
    private final File file;

    /**
     * Stream to write to, or null when writing to a file.
     */
    private final OutputStream stream;

    /**
     * Creates an output that writes to a file.
     *
     * @param file file to write to.
     * @throws NullPointerException if file is null.
     */
    public GeometryOutput(final File file) {
        this.file = Objects.requireNonNull(file, "file");
        this.stream = null;
    }

    /**
     * Creates an output that writes to a stream owned by the caller.
     *
     * @param stream stream to write to.
     * @throws NullPointerException if stream is null.
     */
    public GeometryOutput(final OutputStream stream) {
        this.file = null;
        this.stream = Objects.requireNonNull(stream, "stream");
    }

    /**
     * Opens a buffered stream to the output. Closing it closes the file, but only flushes a stream given by the caller.
     *
     * @return buffered stream.
     * @throws IOException if the file cannot be opened.
     */
    public OutputStream open() throws IOException {
        if (file != null) {
            return new BufferedOutputStream(new FileOutputStream(file), BUFFER_SIZE);
        }
        return new FlushOnCloseStream(stream);
    }

    /**
     * Indicates whether this output is a file.
     *
     * @return true if it is a file, false if it is a stream.
     */
    boolean isFile() {
        return file != null;
    }

    /**
     * Gets the file of this output.
     *
     * @return file, or null if this output is a stream.
     */
    File getFile() {
        return file;
    }

    /**
     * Gets the folder that contains the file, where companion files (materials, textures) are written.
     *
     * @return absolute folder of the file, or null if this output is a stream.
     */
    File getFolder() {
        return file != null ? file.getAbsoluteFile().getParentFile() : null;
    }

    /**
     * Buffered stream that flushes, instead of closing, the stream of the caller.
     */
    private static final class FlushOnCloseStream extends BufferedOutputStream {

        /**
         * Creates the stream.
         *
         * @param out stream owned by the caller.
         */
        FlushOnCloseStream(final OutputStream out) {
            super(out, BUFFER_SIZE);
        }

        /**
         * Flushes the buffer and the wrapped stream without closing it.
         *
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void close() throws IOException {
            flush();
        }
    }
}
