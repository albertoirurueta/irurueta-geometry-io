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
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;

/**
 * Detects the format of a mesh file from its content, falling back to its file
 * extension when the content is not recognised.
 * <p>
 * This class is kept apart from {@link Loader} so that the detection rules can
 * be tested on their own.
 */
final class MeshFormatDetector {

    /**
     * Number of leading bytes inspected to find the {@code ply} magic word.
     */
    private static final int PLY_PROBE_SIZE = 16;

    /**
     * Magic word that starts every PLY file.
     */
    private static final String PLY_MAGIC = "ply";

    /**
     * Version byte that starts every binary file.
     */
    private static final int BINARY_VERSION = 2;

    /**
     * Extension of PLY files, in lower case and including the dot.
     */
    private static final String PLY_EXTENSION = ".ply";

    /**
     * Extension of STL files, in lower case and including the dot.
     */
    private static final String STL_EXTENSION = ".stl";

    /**
     * Extension of JSON files, in lower case and including the dot.
     */
    private static final String JSON_EXTENSION = ".json";

    /**
     * Extension of OBJ files, in lower case and including the dot.
     */
    private static final String OBJ_EXTENSION = ".obj";

    /**
     * Constructor. Prevents instantiation of this utility class.
     */
    private MeshFormatDetector() {
    }

    /**
     * Detects the format of provided file.
     * Content is checked first, in this order: PLY (first line is {@code ply}),
     * binary v3 (the magic bytes), binary v2 (first byte is the supported version, unless the length is exactly
     * the one declared by a binary STL header, which can start with any byte),
     * JSON (see {@link LoaderJson#isJsonHead(byte[], int)}), STL and OBJ. If the content is not recognised, the file extension is used,
     * ignoring case.
     *
     * @param file file to be inspected.
     * @return detected format, or null if the format is unknown.
     * @throws IOException if file does not exist or an I/O error occurs.
     */
    static MeshFormat detect(final File file) throws IOException {
        final var head = readHead(file);

        if (startsWithPlyMagic(head)) {
            return MeshFormat.MESH_FORMAT_PLY;
        }
        if (startsWithBinaryV3Magic(head)) {
            return MeshFormat.MESH_FORMAT_BINARY3;
        }
        if (head.length > 0 && head[0] == BINARY_VERSION && !hasExactBinaryStlLength(file)) {
            return MeshFormat.MESH_FORMAT_BINARY2;
        }
        if (hasJsonHead(file)) {
            return MeshFormat.MESH_FORMAT_JSON;
        }
        if (isValidStl(file)) {
            return MeshFormat.MESH_FORMAT_STL;
        }
        if (isValidObj(file)) {
            return MeshFormat.MESH_FORMAT_OBJ;
        }
        return detectByExtension(file.getName());
    }

    /**
     * Indicates whether provided leading bytes start with the magic bytes of the binary v3 format.
     *
     * @param head leading bytes of a file.
     * @return true if the magic bytes are found, false otherwise.
     */
    private static boolean startsWithBinaryV3Magic(final byte[] head) {
        return head.length >= BinaryV3Format.MAGIC_LENGTH
                && Arrays.equals(head, 0, BinaryV3Format.MAGIC_LENGTH, BinaryV3Format.MAGIC, 0,
                BinaryV3Format.MAGIC_LENGTH);
    }

    /**
     * Reads the first bytes of provided file.
     *
     * @param file file to be read.
     * @return read bytes (empty if file is empty).
     * @throws IOException if file does not exist or an I/O error occurs.
     */
    private static byte[] readHead(final File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return in.readNBytes(PLY_PROBE_SIZE);
        }
    }

    /**
     * Indicates whether provided leading bytes make a first line equal to
     * {@code ply}.
     *
     * @param head leading bytes of a file.
     * @return true if first line is {@code ply}, false otherwise.
     */
    private static boolean startsWithPlyMagic(final byte[] head) {
        var end = 0;
        while (end < head.length && head[end] != '\n' && head[end] != '\r') {
            end++;
        }
        if (end == head.length && head.length == PLY_PROBE_SIZE) {
            // first line is too long to be the magic word
            return false;
        }
        return PLY_MAGIC.equals(new String(head, 0, end, StandardCharsets.US_ASCII).trim());
    }

    /**
     * Indicates whether file length is exactly the one declared by a binary STL
     * header.
     *
     * @param file file to be checked.
     * @return true if length matches exactly, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean hasExactBinaryStlLength(final File file) throws IOException {
        try (var loader = new LoaderSTL(file)) {
            return loader.hasExactBinaryLength();
        }
    }

    /**
     * Indicates whether the first bytes of the file are the start of a JSON document written by this library
     * (see {@link LoaderJson#isJsonHead(byte[], int)}).
     *
     * @param file file to be checked.
     * @return true if the head of the file looks like a JSON mesh, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean hasJsonHead(final File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            final var head = in.readNBytes(LoaderJson.HEAD_SIZE);
            return LoaderJson.isJsonHead(head, head.length);
        }
    }

    /**
     * Indicates whether file content is a valid STL file.
     *
     * @param file file to be checked.
     * @return true if content is valid STL, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean isValidStl(final File file) throws IOException {
        try (var loader = new LoaderSTL(file)) {
            return loader.isValidFile();
        } catch (final LockedException e) {
            // never happens because the loader has just been created
            return false;
        }
    }

    /**
     * Indicates whether file content is a valid OBJ file.
     *
     * @param file file to be checked.
     * @return true if content is valid OBJ, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean isValidObj(final File file) throws IOException {
        try (var loader = new LoaderOBJ(file)) {
            return loader.isValidFile();
        } catch (final LockedException e) {
            // never happens because the loader has just been created
            return false;
        }
    }

    /**
     * Detects a format from a file name extension, ignoring case.
     *
     * @param name file name.
     * @return detected format, or null if the extension is not known.
     */
    private static MeshFormat detectByExtension(final String name) {
        final var lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(PLY_EXTENSION)) {
            return MeshFormat.MESH_FORMAT_PLY;
        }
        if (lower.endsWith(STL_EXTENSION)) {
            return MeshFormat.MESH_FORMAT_STL;
        }
        if (lower.endsWith(OBJ_EXTENSION)) {
            return MeshFormat.MESH_FORMAT_OBJ;
        }
        if (lower.endsWith(JSON_EXTENSION)) {
            return MeshFormat.MESH_FORMAT_JSON;
        }
        return null;
    }
}
