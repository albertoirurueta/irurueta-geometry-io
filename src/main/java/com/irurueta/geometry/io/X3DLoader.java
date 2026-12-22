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

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;

/**
 * Loads 3D meshes, lines and point sets stored in VRML 2.0 (VRML97) and X3D files, in their three encodings: the
 * classic text encoding ({@code #VRML V2.0 utf8}, {@code .wrl}, and {@code #X3D V3.3 utf8}, {@code .x3dv}) and the
 * XML encoding ({@code .x3d}). Files compressed with gzip ({@code .wrz}, or a gzipped {@code .wrl} or
 * {@code .x3d}) are decompressed to a temporary file, which is deleted afterwards, so memory does not depend on the
 * size of the file. Data is loaded in chunks containing a limited number of vertices.
 * <p>
 * The nodes that are read and how they are mapped are those of {@link X3DSceneReader}: shapes with
 * {@code IndexedFaceSet}, {@code IndexedLineSet}, {@code PointSet} and the like, with the transforms of the scene
 * applied, colours, normals, texture coordinates and the materials, including textures declared by file name.
 * <p>
 * VRML 1.0 ({@code #VRML V1.0 ascii}) and the binary encoding of X3D ({@code .x3db}) are recognised but not
 * supported: loading them throws a {@link LoaderException} that says so.
 */
public class X3DLoader extends AbstractStagedLoader {

    /**
     * Number of bytes that are examined to detect the encoding of a file.
     */
    static final int HEAD_SIZE = 16 * 1024;

    /**
     * Number of bits to shift to get the maximum number of integers kept in memory by the stager.
     */
    private static final int BUFFER_SHIFT = 22;

    /**
     * Maximum number of integers kept in memory by the stager.
     */
    private static final long MAX_BUFFERED_INTS = 1L << BUFFER_SHIFT;

    /**
     * Name of the root element of the XML encoding.
     */
    private static final String XML_ROOT = "X3D";

    /**
     * Start of the first line of the classic encoding of VRML 2.0.
     */
    private static final String VRML_2 = "#VRML V2";

    /**
     * Start of the first line of the classic encoding of X3D.
     */
    private static final String X3D_CLASSIC = "#X3D V";

    /**
     * Start of the first line of VRML 1.0.
     */
    private static final String VRML_1 = "#VRML V1";

    /**
     * Cookie that starts the binary encoding of X3D (EXI).
     */
    private static final String EXI_COOKIE = "$EXI";

    /**
     * Extension of the files of the binary encoding.
     */
    private static final String BINARY_EXTENSION = ".x3db";

    /**
     * Length of the UTF-8 byte order mark.
     */
    private static final int BOM_LENGTH = 3;

    /**
     * First byte of the UTF-8 byte order mark.
     */
    private static final int BOM_0 = 0xEF;

    /**
     * Second byte of the UTF-8 byte order mark.
     */
    private static final int BOM_1 = 0xBB;

    /**
     * Third byte of the UTF-8 byte order mark.
     */
    private static final int BOM_2 = 0xBF;

    /**
     * Mask to read a byte as unsigned.
     */
    private static final int BYTE_MASK = 0xFF;

    /**
     * Constructor.
     */
    public X3DLoader() {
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
    public X3DLoader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be loaded.
     * @throws IOException if an I/O error occurs.
     */
    public X3DLoader(final File f) throws IOException {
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
    public X3DLoader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to be notified of loading progress and when
     *                 loading process starts or finishes.
     */
    public X3DLoader(final GeometryLoaderListener listener) {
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
    public X3DLoader(final GeometryLoaderListener listener, final int maxVerticesInChunk) {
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
    public X3DLoader(final File f, final GeometryLoaderListener listener) throws IOException {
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
    public X3DLoader(final File f, final GeometryLoaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Returns mesh format supported by this class, which is {@link GeometryFormat#X3D}.
     *
     * @return mesh format supported by this class.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.X3D;
    }

    /**
     * Determines if provided file is a valid file that can be read by this loader.
     * A file is valid if, after being decompressed when it is gzip, it starts with the header of the classic
     * encoding ({@code #VRML V2.0 utf8} or {@code #X3D Vx.y utf8}) or its XML root element is {@code X3D}. VRML 1.0
     * and the binary encoding are recognised too, so that loading them gives a clear error. The reader is left at
     * the start of the file, so the file can be validated several times and loaded afterwards.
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
            var bytes = Arrays.copyOf(head, length);
            if (GzipFiles.isGzip(bytes)) {
                bytes = GzipFiles.readHead(file, HEAD_SIZE);
            }
            return kindOf(bytes, file.getName()) != Encoding.UNKNOWN;
        } finally {
            reader.seek(0);
        }
    }

    /**
     * Reads the file and stages its meshes.
     *
     * @param progress object to notify the progress of reading.
     * @return scene with the staged meshes.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file is corrupted, cannot be interpreted or has an encoding that is not
     *                         supported.
     */
    @Override
    StagedScene stage(final Progress progress) throws IOException, LoaderException {
        File decompressed = null;
        try {
            var source = file;
            var head = readHead(source);
            if (GzipFiles.isGzip(head)) {
                decompressed = GzipFiles.decompress(file, Long.MAX_VALUE);
                source = decompressed;
                head = readHead(source);
            }
            final var encoding = kindOf(head, file.getName());
            return switch (encoding) {
                case VRML_1 -> throw new LoaderException("VRML 1.0 is not supported, only VRML 2.0 and X3D");
                case BINARY -> throw new LoaderException("The binary encoding of X3D (.x3db) is not supported");
                case UNKNOWN -> throw new LoaderException("Not a VRML 2.0 or X3D file");
                default -> parse(source, encoding, progress);
            };
        } finally {
            if (decompressed != null) {
                Files.deleteIfExists(decompressed.toPath());
            }
        }
    }

    /**
     * Indicates whether the leading bytes of a file, decompressed when it is gzip, are those of a VRML 2.0 or X3D
     * file. VRML 1.0 and the binary encoding are recognised too, so that loading them gives a clear error.
     *
     * @param head leading bytes of the file, decompressed.
     * @param name name of the file.
     * @return true if the file is recognised, false otherwise.
     */
    static boolean isX3DHead(final byte[] head, final String name) {
        return kindOf(head, name) != Encoding.UNKNOWN;
    }

    /**
     * Parses a file of the classic or the XML encoding.
     *
     * @param source   file with the text.
     * @param encoding encoding of the file.
     * @param progress object to notify the progress of reading.
     * @return scene with the staged meshes.
     * @throws IOException     if an I/O error occurs.
     * @throws LoaderException if the file is corrupted or cannot be interpreted.
     */
    private static StagedScene parse(final File source, final Encoding encoding, final Progress progress)
            throws IOException, LoaderException {
        try (var stager = new MeshStager<Integer>(MAX_BUFFERED_INTS)) {
            final var sceneReader = new X3DSceneReader(stager);
            try (var in = progress.wrap(new BufferedInputStream(new FileInputStream(source)), source.length())) {
                if (encoding == Encoding.XML) {
                    new X3DXmlParser(in, sceneReader).parse();
                } else {
                    new X3DClassicParser(in, sceneReader).parse();
                }
                return sceneReader.getScene();
            } finally {
                // deletes everything if the document did not end, and keeps the scene otherwise
                sceneReader.close();
            }
        }
    }

    /**
     * Reads the first bytes of a file.
     *
     * @param f file to be read.
     * @return the first bytes, up to {@link #HEAD_SIZE}.
     * @throws IOException if an I/O error occurs.
     */
    private static byte[] readHead(final File f) throws IOException {
        try (var in = new FileInputStream(f)) {
            return in.readNBytes(HEAD_SIZE);
        }
    }

    /**
     * Finds the encoding of a file from its first bytes.
     *
     * @param head leading bytes of the file, decompressed.
     * @param name name of the file.
     * @return encoding, or {@link Encoding#UNKNOWN} if it is not a VRML or X3D file.
     */
    private static Encoding kindOf(final byte[] head, final String name) {
        final var bom = bomLength(head);
        final var text = new String(head, bom, head.length - bom, StandardCharsets.ISO_8859_1);
        if (text.startsWith(VRML_2) || text.startsWith(X3D_CLASSIC)) {
            return Encoding.CLASSIC;
        }
        if (text.startsWith(VRML_1)) {
            return Encoding.VRML_1;
        }
        if (text.startsWith(EXI_COOKIE)) {
            return Encoding.BINARY;
        }
        if (XML_ROOT.equals(XmlHeads.rootName(head))) {
            return Encoding.XML;
        }
        return name.toLowerCase(Locale.ROOT).endsWith(BINARY_EXTENSION) ? Encoding.BINARY : Encoding.UNKNOWN;
    }

    /**
     * Gets the length of the UTF-8 byte order mark at the start of some bytes.
     *
     * @param head leading bytes of a file.
     * @return 3 if there is a mark, 0 otherwise.
     */
    private static int bomLength(final byte[] head) {
        return head.length >= BOM_LENGTH && (head[0] & BYTE_MASK) == BOM_0 && (head[1] & BYTE_MASK) == BOM_1
                && (head[2] & BYTE_MASK) == BOM_2 ? BOM_LENGTH : 0;
    }

    /**
     * Encodings of the files that this loader recognises.
     */
    private enum Encoding {

        /**
         * Classic text encoding of VRML 2.0 and X3D.
         */
        CLASSIC,

        /**
         * XML encoding of X3D.
         */
        XML,

        /**
         * VRML 1.0, which is not supported.
         */
        VRML_1,

        /**
         * Binary encoding of X3D, which is not supported.
         */
        BINARY,

        /**
         * Not a VRML or X3D file.
         */
        UNKNOWN
    }
}
