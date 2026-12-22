/*
 * Copyright (C) 2025 Alberto Irurueta Carro (alberto@irurueta.com)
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

import com.irurueta.geometry.io.GeometryIOException;
import com.irurueta.geometry.io.NotAvailableException;
import com.irurueta.geometry.io.NotReadyException;
import com.irurueta.geometry.io.PointCloudWriter;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;

/**
 * Runs the two steps of the writers that stage their source in a temporary file ({@link PointCloudWriter} and
 * {@code AbstractStagedMeshWriter}): the source is read only once into the temporary file, which gives the totals
 * that headers need, and then the output is written from it. The temporary file is deleted when writing ends, also
 * after a failure, and so is an output file that has been partly written.
 */
public final class StagedWriting {

    /**
     * Suffix of the temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Constructor.
     */
    private StagedWriting() {
    }

    /**
     * Stages the source and writes the output from the temporary file.
     *
     * @param file            output file, or {@code null} to write to the stream.
     * @param stream          output stream, used when there is no file. It is flushed but not closed.
     * @param temporaryFolder folder of the temporary file, or {@code null} to use the folder of the output file or,
     *                        without a file, the one of the system.
     * @param prefix          prefix of the name of the temporary file.
     * @param stage           first step: reads the source into the temporary file.
     * @param output          second step: writes the output.
     * @param <S>             type of the summary that the first step gives to the second one.
     * @throws GeometryIOException   if loading or writing fails.
     * @throws IOException           if an I/O error occurs.
     * @throws NotReadyException     if the loader is not ready.
     * @throws NotAvailableException if a chunk is not available.
     */
    public static <S> void run(final File file, final OutputStream stream, final File temporaryFolder,
            final String prefix, final Stage<S> stage, final Output<S> output)
            throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
        final var staged = createTemporaryFile(file, temporaryFolder, prefix);
        var opened = false;
        var finished = false;
        try {
            final var summary = stage.stage(staged);
            final var destination = file != null ? new GeometryOutput(file) : new GeometryOutput(stream);
            try (var out = destination.open()) {
                opened = true;
                output.write(out, staged, summary);
            }
            finished = true;
        } finally {
            Files.deleteIfExists(staged.toPath());
            if (opened && !finished && file != null) {
                Files.deleteIfExists(file.toPath());
            }
        }
    }

    /**
     * Creates the temporary file.
     *
     * @param file            output file, or {@code null}.
     * @param temporaryFolder folder of the temporary file, or {@code null}.
     * @param prefix          prefix of the name.
     * @return created file.
     * @throws IOException if the file cannot be created.
     */
    private static File createTemporaryFile(final File file, final File temporaryFolder, final String prefix)
            throws IOException {
        final File folder;
        if (temporaryFolder != null) {
            folder = temporaryFolder;
        } else if (file != null) {
            folder = file.getAbsoluteFile().getParentFile();
        } else {
            folder = null;
        }
        return File.createTempFile(prefix, TEMPORARY_SUFFIX, folder);
    }

    /**
     * First step: reads the source into the temporary file.
     *
     * @param <S> type of the summary.
     */
    @FunctionalInterface
    public interface Stage<S> {

        /**
         * Reads the source into a file.
         *
         * @param staged temporary file.
         * @return summary of what was staged.
         * @throws GeometryIOException   if loading fails.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the loader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        S stage(File staged) throws GeometryIOException, IOException, NotReadyException, NotAvailableException;
    }

    /**
     * Second step: writes the output.
     *
     * @param <S> type of the summary.
     */
    @FunctionalInterface
    public interface Output<S> {

        /**
         * Writes the output from the temporary file.
         *
         * @param out     output.
         * @param staged  temporary file.
         * @param summary summary of what was staged.
         * @throws GeometryIOException   if reading the temporary file fails.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the loader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        void write(OutputStream out, File staged, S summary)
                throws GeometryIOException, IOException, NotReadyException, NotAvailableException;
    }
}
