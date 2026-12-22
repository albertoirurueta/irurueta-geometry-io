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
package com.irurueta.geometry.io.internal.core;

import java.io.BufferedOutputStream;
import java.io.Closeable;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Holds one temporary file for each named array of a format that stores its arrays one after another (e.g. SPZ or
 * VTK), so arrays produced interleaved (vertex by vertex) can be written in planar order without keeping them in
 * memory. Closing it deletes the temporary files.
 */
public final class PlanarOutput implements Closeable {

    /**
     * Size of the blocks used to copy data.
     */
    private static final int BLOCK_SIZE = 64 * 1024;

    /**
     * Prefix of the temporary files.
     */
    private static final String PREFIX = "planar-";

    /**
     * Suffix of the temporary files.
     */
    private static final String SUFFIX = ".tmp";

    /**
     * Files of the arrays by name.
     */
    private final Map<String, File> files = new LinkedHashMap<>();

    /**
     * Open streams of the arrays by name.
     */
    private final Map<String, OutputStream> streams = new LinkedHashMap<>();

    /**
     * Closes all the streams and deletes all the temporary files.
     *
     * @throws IOException if a stream cannot be closed or a file cannot be deleted; all the files are tried anyway.
     */
    @Override
    public void close() throws IOException {
        IOException failure = null;
        for (final var out : streams.values()) {
            try {
                out.close();
            } catch (final IOException e) {
                failure = e;
            }
        }
        streams.clear();
        for (final var file : files.values()) {
            try {
                Files.deleteIfExists(file.toPath());
            } catch (final IOException e) {
                failure = e;
            }
        }
        files.clear();
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Gets the stream where the bytes of an array are written, creating its temporary file the first time.
     *
     * @param name name of the array.
     * @return stream of the array; it is closed by {@link #length(String)}, {@link #copyTo(String, OutputStream)}
     * and {@link #close()}.
     * @throws IOException if the temporary file cannot be created.
     */
    public OutputStream stream(final String name) throws IOException {
        var out = streams.get(name);
        if (out == null) {
            var file = files.get(name);
            if (file != null) {
                throw new IOException("Array " + name + " is already finished");
            }
            file = Files.createTempFile(PREFIX, SUFFIX).toFile();
            files.put(name, file);
            out = new BufferedOutputStream(Files.newOutputStream(file.toPath()), BLOCK_SIZE);
            streams.put(name, out);
        }
        return out;
    }

    /**
     * Gets the number of bytes written to an array. No more bytes can be written afterwards.
     *
     * @param name name of the array.
     * @return number of bytes (0 if the array was never written).
     * @throws IOException if the file cannot be flushed.
     */
    public long length(final String name) throws IOException {
        finish(name);
        final var file = files.get(name);
        return file != null ? file.length() : 0L;
    }

    /**
     * Copies the bytes of an array to a destination, in blocks. The destination is not closed.
     *
     * @param name        name of the array.
     * @param destination destination of the bytes.
     * @throws IOException if reading or writing fails.
     */
    public void copyTo(final String name, final OutputStream destination) throws IOException {
        finish(name);
        final var file = files.get(name);
        if (file == null) {
            return;
        }
        try (InputStream in = new FileInputStream(file)) {
            final var buffer = new byte[BLOCK_SIZE];
            int n;
            while ((n = in.read(buffer)) >= 0) {
                destination.write(buffer, 0, n);
            }
        }
    }

    /**
     * Closes the stream of an array, if open.
     *
     * @param name name of the array.
     * @throws IOException if it cannot be closed.
     */
    private void finish(final String name) throws IOException {
        final var out = streams.remove(name);
        if (out != null) {
            out.close();
        }
    }
}
