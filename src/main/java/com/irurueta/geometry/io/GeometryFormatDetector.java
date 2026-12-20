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
 * This class is kept apart from {@link GeometryLoader} so that the detection rules can
 * be tested on their own.
 */
final class GeometryFormatDetector {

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
     * Extension of glTF files, in lower case and including the dot.
     */
    private static final String GLTF_EXTENSION = ".gltf";

    /**
     * Extension of GLB files, in lower case and including the dot.
     */
    private static final String GLB_EXTENSION = ".glb";

    /**
     * Extension of 3MF files, in lower case and including the dot.
     */
    private static final String THREE_MF_EXTENSION = ".3mf";

    /**
     * Extension of USDZ packages, in lower case and including the dot.
     */
    private static final String USDZ_EXTENSION = ".usdz";

    /**
     * Extension of USD layers in text, in lower case and including the dot.
     */
    private static final String USDA_EXTENSION = ".usda";

    /**
     * Extension of USD layers in binary, in lower case and including the dot.
     */
    private static final String USDC_EXTENSION = ".usdc";

    /**
     * Extension of USD layers of any encoding, in lower case and including the dot.
     */
    private static final String USD_EXTENSION = ".usd";

    /**
     * Magic word that starts every E57 file.
     */
    private static final String E57_MAGIC = "ASTM-E57";

    /**
     * Magic word that starts every LAS and LAZ file.
     */
    private static final String LAS_MAGIC = "LASF";

    /**
     * Prefix of the first line of PCD files.
     */
    private static final String PCD_MAGIC = "# .PCD";

    /**
     * Keywords that start the first line that is not a comment of a PCD header.
     */
    private static final String[] PCD_KEYWORDS = {"VERSION", "FIELDS", "COLUMNS"};

    /**
     * Number of leading bytes inspected to detect a PCD header.
     */
    private static final int PCD_PROBE_SIZE = 4096;

    /**
     * Extension of PCD files, in lower case and including the dot.
     */
    private static final String PCD_EXTENSION = ".pcd";

    /**
     * Extension of E57 files, in lower case and including the dot.
     */
    private static final String E57_EXTENSION = ".e57";

    /**
     * Extension of LAS files, in lower case and including the dot.
     */
    private static final String LAS_EXTENSION = ".las";

    /**
     * Extension of LAZ files, in lower case and including the dot.
     */
    private static final String LAZ_EXTENSION = ".laz";

    /**
     * Extensions of text point cloud files, in lower case and including the dot.
     */
    private static final String[] XYZ_EXTENSIONS = {".xyz", ".pts", ".xyzrgb", ".xyzn"};

    /**
     * Constructor. Prevents instantiation of this utility class.
     */
    private GeometryFormatDetector() {
    }

    /**
     * Detects the format of provided file.
     * Content is checked first, in this order: PLY (first line is {@code ply}), PCD (see
     * {@link #startsWithPcdHeader(File)}), E57 ({@code ASTM-E57}), LAS ({@code LASF}, also used by LAZ),
     * binary v3 (the magic bytes), binary v2 (first byte is the supported version, unless the length is exactly
     * the one declared by a binary STL header, which can start with any byte),
     * GLB (the magic bytes), 3MF (see {@link ThreeMFPackage#isThreeMF(File)}), USD ({@code #usda} or
     * {@code PXR-USDC} at the start, or a ZIP file whose first entry is a USD layer), JSON (see {@link JsonLoader#isJsonHead(byte[], int)}), glTF (see
     * {@link GLTFLoader#isGltfHead(byte[], int)}), STL, OBJ and text point clouds (see
     * {@link XYZLoader#isValidFile()}). If the content is not recognised, the file extension is used,
     * ignoring case.
     *
     * @param file file to be inspected.
     * @return detected format, or null if the format is unknown.
     * @throws IOException if file does not exist or an I/O error occurs.
     */
    static GeometryFormat detect(final File file) throws IOException {
        final var head = readHead(file);

        if (startsWithPlyMagic(head)) {
            return GeometryFormat.PLY;
        }
        if (startsWithPcdHeader(file)) {
            return GeometryFormat.PCD;
        }
        if (startsWith(head, E57_MAGIC)) {
            return GeometryFormat.E57;
        }
        if (startsWith(head, LAS_MAGIC)) {
            return GeometryFormat.LAS;
        }
        if (startsWithBinaryV3Magic(head)) {
            return GeometryFormat.BINARY3;
        }
        if (GLTFLoader.isGlbHead(head, head.length)) {
            return GeometryFormat.GLTF;
        }
        if (ThreeMFPackage.isThreeMF(file)) {
            return GeometryFormat.THREE_MF;
        }
        if (startsWithUsdMagic(head) || USDZPackage.isPackage(file)) {
            return GeometryFormat.USDZ;
        }
        if (head.length > 0 && head[0] == BINARY_VERSION && !hasExactBinaryStlLength(file)) {
            return GeometryFormat.BINARY2;
        }
        final var jsonHead = readJsonHead(file);
        if (JsonLoader.isJsonHead(jsonHead, jsonHead.length)) {
            return GeometryFormat.JSON;
        }
        if (GLTFLoader.isGltfHead(jsonHead, jsonHead.length)) {
            return GeometryFormat.GLTF;
        }
        if (isValidStl(file)) {
            return GeometryFormat.STL;
        }
        if (isValidObj(file)) {
            return GeometryFormat.OBJ;
        }
        if (isValidXyz(file)) {
            return GeometryFormat.XYZ;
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
     * Indicates whether provided leading bytes start with the magic of a USD layer in text ({@code #usda}) or in
     * binary ({@code PXR-USDC}) encoding.
     *
     * @param head leading bytes of a file.
     * @return true if one of the magic words is found, false otherwise.
     */
    private static boolean startsWithUsdMagic(final byte[] head) {
        return startsWith(head, USDFormat.USDA_MAGIC) || startsWith(head, USDFormat.USDC_MAGIC);
    }

    /**
     * Indicates whether provided leading bytes start with an ASCII word.
     *
     * @param head leading bytes of a file.
     * @param word word to be found.
     * @return true if the bytes start with the word.
     */
    private static boolean startsWith(final byte[] head, final String word) {
        final var bytes = word.getBytes(StandardCharsets.US_ASCII);
        return head.length >= bytes.length && Arrays.equals(head, 0, bytes.length, bytes, 0, bytes.length);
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
        try (var loader = new STLLoader(file)) {
            return loader.hasExactBinaryLength();
        }
    }

    /**
     * Reads the leading bytes of a file that are inspected to detect JSON documents (see
     * {@link JsonLoader#HEAD_SIZE}).
     *
     * @param file file to be read.
     * @return read bytes.
     * @throws IOException if an I/O error occurs.
     */
    private static byte[] readJsonHead(final File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return in.readNBytes(JsonLoader.HEAD_SIZE);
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
        try (var loader = new STLLoader(file)) {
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
        try (var loader = new OBJLoader(file)) {
            return loader.isValidFile();
        } catch (final LockedException e) {
            // never happens because the loader has just been created
            return false;
        }
    }

    /**
     * Indicates whether file content is a valid text point cloud file.
     *
     * @param file file to be checked.
     * @return true if content is valid, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean isValidXyz(final File file) throws IOException {
        try (var loader = new XYZLoader(file)) {
            return loader.isValidFile();
        } catch (final LockedException e) {
            // never happens because the loader has just been created
            return false;
        }
    }

    /**
     * Indicates whether a file starts with a PCD header: its first line starts with {@code # .PCD}, or the first line
     * that is not a comment starts with {@code VERSION}, {@code FIELDS} or {@code COLUMNS}.
     *
     * @param file file to be inspected.
     * @return true if a PCD header is found, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean startsWithPcdHeader(final File file) throws IOException {
        final byte[] bytes;
        try (InputStream in = Files.newInputStream(file.toPath())) {
            bytes = in.readNBytes(PCD_PROBE_SIZE);
        }
        final var lines = new String(bytes, StandardCharsets.ISO_8859_1).split("\\r\\n|\\r|\\n");
        if (lines.length > 0 && lines[0].startsWith(PCD_MAGIC)) {
            return true;
        }
        for (final var line : lines) {
            final var trimmed = line.strip();
            if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                return startsWithPcdKeyword(trimmed);
            }
        }
        return false;
    }

    /**
     * Indicates whether a line starts with a PCD header keyword.
     *
     * @param line stripped line.
     * @return true if it starts with a keyword, false otherwise.
     */
    private static boolean startsWithPcdKeyword(final String line) {
        for (final var keyword : PCD_KEYWORDS) {
            if (line.startsWith(keyword)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Detects a format from a file name extension, ignoring case.
     *
     * @param name file name.
     * @return detected format, or null if the extension is not known.
     */
    private static GeometryFormat detectByExtension(final String name) {
        final var lower = name.toLowerCase(Locale.ROOT);
        if (lower.endsWith(PLY_EXTENSION)) {
            return GeometryFormat.PLY;
        }
        if (lower.endsWith(STL_EXTENSION)) {
            return GeometryFormat.STL;
        }
        if (lower.endsWith(OBJ_EXTENSION)) {
            return GeometryFormat.OBJ;
        }
        if (lower.endsWith(JSON_EXTENSION)) {
            return GeometryFormat.JSON;
        }
        if (lower.endsWith(GLTF_EXTENSION) || lower.endsWith(GLB_EXTENSION)) {
            return GeometryFormat.GLTF;
        }
        if (lower.endsWith(THREE_MF_EXTENSION)) {
            return GeometryFormat.THREE_MF;
        }
        if (lower.endsWith(USDZ_EXTENSION) || lower.endsWith(USDA_EXTENSION) || lower.endsWith(USDC_EXTENSION)
                || lower.endsWith(USD_EXTENSION)) {
            return GeometryFormat.USDZ;
        }
        if (lower.endsWith(PCD_EXTENSION)) {
            return GeometryFormat.PCD;
        }
        if (lower.endsWith(E57_EXTENSION)) {
            return GeometryFormat.E57;
        }
        if (lower.endsWith(LAS_EXTENSION) || lower.endsWith(LAZ_EXTENSION)) {
            return GeometryFormat.LAS;
        }
        for (final var extension : XYZ_EXTENSIONS) {
            if (lower.endsWith(extension)) {
                return GeometryFormat.XYZ;
            }
        }
        return null;
    }
}
