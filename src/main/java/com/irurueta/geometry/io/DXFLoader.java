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
package com.irurueta.geometry.io;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Loads 3D meshes stored in DXF files (Drawing Exchange Format of AutoCAD), in their text and binary encodings. Data
 * is loaded in chunks containing a limited number of vertices.
 * <p>
 * The subset that is read (see {@link DXFEntityReader}): {@code 3DFACE}, {@code POLYLINE} polyface meshes,
 * {@code MESH} and {@code INSERT} of blocks, which are expanded with their transforms applied. Any other entity
 * (lines, curves, solids, text) is skipped. Each chunk is named as the layer it comes from, and its material has as
 * diffuse colour the colour of the entities (index of the AutoCAD palette or true colour); chunks without colour have
 * no material. Coordinates are returned as stored.
 * <p>
 * Truncated or malformed files, wrong indices of faces and cycles of inserts give a {@link LoaderException}. Vertices
 * are staged in temporary files, so memory does not depend on the size of the file.
 */
public class DXFLoader extends AbstractStagedLoader {

    /**
     * Number of bytes of the head of a file that are needed to detect the format.
     */
    static final int HEAD_SIZE = 4096;

    /**
     * Group code of a comment.
     */
    private static final String COMMENT_CODE = "999";

    /**
     * Group code of the start of an entity or a section.
     */
    private static final String START_CODE = "0";

    /**
     * Value of the group that starts a section.
     */
    private static final String SECTION = "SECTION";

    /**
     * Constructor.
     */
    public DXFLoader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public DXFLoader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public DXFLoader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public DXFLoader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public DXFLoader(final GeometryLoaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     */
    public DXFLoader(final GeometryLoaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be loaded.
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     * @throws IOException if an I/O error occurs.
     */
    public DXFLoader(final File f, final GeometryLoaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be loaded.
     * @param listener           listener to be notified of loading progress and when
     *                           loading process starts or finishes.
     * @param maxVerticesInChunk Maximum number of vertices allowed in a chunk.
     *                           Once this value is exceeded when loading a file, a new chunk of data is
     *                           created.
     * @throws IllegalArgumentException if maximum number of vertices allowed in
     *                                  a chunk is lower than 1.
     * @throws IOException              if an I/O error occurs.
     */
    public DXFLoader(final File f, final GeometryLoaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Returns mesh format supported by this class, which is {@link GeometryFormat#DXF}.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.DXF;
    }

    /**
     * Determines if provided file is a valid file that can be read by this loader.
     * A file is valid if it starts as a DXF file (see {@link #isDxfHead(byte[], int)}). The reader is left at the
     * start of the file, so the file can be validated several times and loaded afterwards.
     *
     * @return true if file is valid, false otherwise.
     * @throws LockedException raised if this instance is already locked.
     * @throws IOException     if an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try {
            final var head = new byte[HEAD_SIZE];
            reader.seek(0);
            final var length = Math.max(reader.read(head, 0, HEAD_SIZE), 0);
            return isDxfHead(head, length);
        } finally {
            reader.seek(0);
        }
    }

    /**
     * Indicates whether leading bytes of a file are those of a DXF file: the sentinel of the binary encoding, or the
     * group {@code 0} with the value {@code SECTION} (as pairs of lines), after optional comments (group 999).
     *
     * @param head   leading bytes of the file.
     * @param length number of valid bytes in {@code head}.
     * @return true if the bytes are those of a DXF file, false otherwise.
     */
    static boolean isDxfHead(final byte[] head, final int length) {
        final var sentinel = DXFGroupReader.SENTINEL;
        if (length >= sentinel.length) {
            var same = true;
            for (var i = 0; i < sentinel.length && same; i++) {
                same = head[i] == sentinel[i];
            }
            if (same) {
                return true;
            }
        }
        final var lines = new String(head, 0, length, StandardCharsets.ISO_8859_1).split("\\R", -1);
        var i = 0;
        // the last line may be cut by the end of the head
        while (i + 1 < lines.length) {
            final var code = lines[i].strip();
            if (COMMENT_CODE.equals(code)) {
                i += 2;
            } else {
                return START_CODE.equals(code) && SECTION.equals(lines[i + 1].strip());
            }
        }
        return false;
    }

    /**
     * Reads the file and stages its meshes.
     *
     * @param progress object to notify the progress of reading.
     * @return scene with the staged meshes.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file is corrupted or cannot be interpreted.
     */
    @Override
    StagedScene stage(final Progress progress) throws IOException, LoaderException {
        final var scene = new StagedScene();
        try {
            final var groups = new DXFGroupReader(reader);
            new DXFEntityReader(groups, file.length(), progress::report).read(scene);
            return scene;
        } catch (final IOException | LoaderException | RuntimeException e) {
            scene.close();
            throw e;
        }
    }
}
