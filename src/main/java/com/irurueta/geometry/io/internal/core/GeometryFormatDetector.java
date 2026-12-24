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

import com.irurueta.geometry.io.GeometryFormat;
import com.irurueta.geometry.io.GeometryReader;
import com.irurueta.geometry.io.LockedException;
import com.irurueta.geometry.io.OBJReader;
import com.irurueta.geometry.io.SPLATReader;
import com.irurueta.geometry.io.STLReader;
import com.irurueta.geometry.io.XYZReader;
import com.irurueta.geometry.io.internal.binary.BinaryV3Format;
import com.irurueta.geometry.io.internal.collada.COLLADAFormat;
import com.irurueta.geometry.io.internal.dxf.DXFFormat;
import com.irurueta.geometry.io.internal.gltf.GLTFFormat;
import com.irurueta.geometry.io.internal.json.JsonHeadScanner;
import com.irurueta.geometry.io.internal.off.OFFFormat;
import com.irurueta.geometry.io.internal.sfm.SfMFormat;
import com.irurueta.geometry.io.internal.splat.SPZFormat;
import com.irurueta.geometry.io.internal.stl.STLFormat;
import com.irurueta.geometry.io.internal.threeds.ThreeDSFormat;
import com.irurueta.geometry.io.internal.threemf.ThreeMFPackage;
import com.irurueta.geometry.io.internal.usd.USDFormat;
import com.irurueta.geometry.io.internal.usd.USDZPackage;
import com.irurueta.geometry.io.internal.vtk.VTKFormat;
import com.irurueta.geometry.io.internal.x3d.X3DFormat;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Locale;

/**
 * Detects the format of a mesh file from its content, falling back to its file
 * extension when the content is not recognised.
 * <p>
 * This class is kept apart from {@link GeometryReader} so that the detection rules can
 * be tested on their own.
 */
public final class GeometryFormatDetector {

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
     * Extension of 3DS files, in lower case and including the dot.
     */
    private static final String THREE_DS_EXTENSION = ".3ds";

    /**
     * Extension of OFF files, in lower case and including the dot.
     */
    private static final String OFF_EXTENSION = ".off";

    /**
     * Extension of legacy VTK files, in lower case and including the dot.
     */
    private static final String VTK_EXTENSION = ".vtk";

    /**
     * Extension of XML VTK PolyData files, in lower case and including the dot.
     */
    private static final String VTP_EXTENSION = ".vtp";

    /**
     * Extension of COLLADA files, in lower case and including the dot.
     */
    private static final String COLLADA_EXTENSION = ".dae";

    /**
     * Extension of DXF files, in lower case and including the dot.
     */
    private static final String DXF_EXTENSION = ".dxf";

    /**
     * Extensions of VRML and X3D files, in lower case and including the dot. {@code .x3db} is the binary encoding,
     * which is recognised so that loading it gives a clear error.
     */
    private static final String[] X3D_EXTENSIONS = {".wrl", ".wrz", ".x3d", ".x3dv", ".x3db"};

    /**
     * Extension of {@code .splat} files, in lower case and including the dot.
     */
    private static final String SPLAT_EXTENSION = ".splat";

    /**
     * Extension of SPZ files, in lower case and including the dot.
     */
    private static final String SPZ_EXTENSION = ".spz";

    /**
     * Root element of XML VTK files.
     */
    private static final String VTK_ROOT = "VTKFile";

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
     * Extension of Meshroom files, in lower case and including the dot.
     */
    private static final String SFM_EXTENSION = ".sfm";

    /**
     * Base names of the files of a COLMAP sparse model.
     */
    private static final String[] COLMAP_BASE_NAMES = {"cameras", "images", "points3D"};

    /**
     * Extensions of the files of a COLMAP sparse model, in lower case and including the dot.
     */
    private static final String[] COLMAP_EXTENSIONS = {".txt", ".bin"};

    /**
     * Number of leading bytes inspected to find the first line of an NVM or Bundler file.
     */
    private static final int SFM_TEXT_PROBE_SIZE = 4096;

    /**
     * Character that starts a comment in a COLMAP text file.
     */
    private static final char COLMAP_COMMENT = '#';

    /**
     * Minimum number of words of a camera of a COLMAP text file: identifier, model, width, height and a parameter.
     */
    private static final int COLMAP_CAMERA_WORDS = 5;

    /**
     * Minimum number of words of an image of a COLMAP text file: identifier, pose, identifier of the camera and name.
     */
    private static final int COLMAP_IMAGE_WORDS = 10;

    /**
     * Minimum number of words of a point of a COLMAP text file: identifier, position, colour and error.
     */
    private static final int COLMAP_POINT_WORDS = 8;

    /**
     * Position of the red component among the words of a point of a COLMAP text file.
     */
    private static final int COLMAP_POINT_RED = 4;

    /**
     * Number of leading bytes inspected to detect a Meshroom file.
     */
    private static final int MESHROOM_HEAD_SIZE = 1024 * 1024;

    /**
     * Keys of Meshroom files whose value is an array. Any of them identifies the format.
     */
    private static final String[] MESHROOM_KEYS = {
        SfMFormat.KEY_VIEWS, SfMFormat.KEY_INTRINSICS, SfMFormat.KEY_POSES,
        SfMFormat.KEY_STRUCTURE};

    /**
     * Regular expression of the white space that separates the words of a line.
     */
    private static final String WHITE_SPACE = "\\s+";

    /**
     * Regular expression of the line separators of a text file.
     */
    private static final String LINE_SEPARATOR = "\\r\\n|\\r|\\n";

    /**
     * Constructor. Prevents instantiation of this utility class.
     */
    private GeometryFormatDetector() {
    }

    /**
     * Detects the format of provided file.
     * A directory that contains a COLMAP model, or a file named {@code cameras}, {@code images} or
     * {@code points3D} with extension {@code .txt} or {@code .bin}, is COLMAP. Otherwise, content is checked first,
     * in this order: PLY (first line is {@code ply}), PCD (see
     * {@link #startsWithPcdHeader(File)}), E57 ({@code ASTM-E57}), LAS ({@code LASF}, also used by LAZ),
     * binary v3 (the magic bytes), binary v2 (first byte is the supported version, unless the length is exactly
     * the one declared by a binary STL header, which can start with any byte),
     * GLB (the magic bytes), 3MF (see {@link ThreeMFPackage#isThreeMF(File)}), USD ({@code #usda} or
     * {@code PXR-USDC} at the start, or a ZIP file whose first entry is a USD layer), 3DS (see
     * {@link ThreeDSFormat#isThreeDSHead(byte[], int, long)}, tested right before binary v2), JSON (see
     * {@link JsonHeadScanner#isJsonHead(byte[], int)}), glTF (see {@link GLTFFormat#isGltfHead(byte[], int)}), STL, OBJ
     * and text point clouds (see {@link XYZReader#isValidFile()}). A {@code .splat} file (extension and a length
     * multiple of 32) is detected right after PLY; SPZ (gzip with {@code NGSP}, or {@code NGSP}), OFF, VTK, COLLADA,
     * VRML / X3D (also gzipped) and DXF, right before binary v2. NVM ({@code NVM_V3}) and Bundler
     * ({@code # Bundle file v0.3}) are detected by their first line before PCD and text point clouds, and Meshroom by a
     * top-level JSON object with an array member {@code views}, {@code intrinsics}, {@code poses} or {@code structure}
     * before JSON. If the content is not recognised, the file extension is used, ignoring case.
     *
     * @param file file to be inspected.
     * @return detected format, or null if the format is unknown.
     * @throws IOException if file does not exist or an I/O error occurs.
     */
    public static GeometryFormat detect(final File file) throws IOException {
        if (file.isDirectory()) {
            return containsColmapModel(file) ? GeometryFormat.COLMAP : null;
        }
        if (isColmapFileName(file.getName()) && isColmapContent(file)) {
            return GeometryFormat.COLMAP;
        }
        final var head = readHead(file);

        if (startsWithPlyMagic(head)) {
            return GeometryFormat.PLY;
        }
        if (isSplatFile(file)) {
            return GeometryFormat.SPLAT;
        }
        final var sfmFormat = detectSfmText(file);
        if (sfmFormat != null) {
            return sfmFormat;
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
        if (GLTFFormat.isGlbHead(head, head.length)) {
            return GeometryFormat.GLTF;
        }
        if (ThreeMFPackage.isThreeMF(file)) {
            return GeometryFormat.THREE_MF;
        }
        if (startsWithUsdMagic(head) || USDZPackage.isPackage(file)) {
            return GeometryFormat.USDZ;
        }
        if (ThreeDSFormat.isThreeDSHead(head, head.length, file.length())) {
            return GeometryFormat.THREE_DS;
        }
        final var scientific = detectScientific(file);
        if (scientific != null) {
            return scientific;
        }
        if (head.length > 0 && head[0] == BINARY_VERSION && !hasExactBinaryStlLength(file)) {
            return GeometryFormat.BINARY2;
        }
        final var jsonHead = readJsonHead(file);
        if (isMeshroomHead(file, jsonHead)) {
            return GeometryFormat.MESHROOM;
        }
        if (JsonHeadScanner.isJsonHead(jsonHead, jsonHead.length)) {
            return GeometryFormat.JSON;
        }
        if (GLTFFormat.isGltfHead(jsonHead, jsonHead.length)) {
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
     * Indicates whether a file is a {@code .splat} file: it has no magic number, so its extension and a length that
     * is a non-zero multiple of the size of a record are required.
     *
     * @param file file to be inspected.
     * @return true if the file can be a {@code .splat} file.
     */
    private static boolean isSplatFile(final File file) {
        final var length = file.length();
        return file.getName().toLowerCase(Locale.ROOT).endsWith(SPLAT_EXTENSION) && length > 0
                && length % SPLATReader.RECORD_BYTES == 0;
    }

    /**
     * Detects SPZ, OFF, VTK, COLLADA, VRML / X3D and DXF files by content. Gzip files are decompressed to inspect
     * their leading bytes, because SPZ and gzipped VRML / X3D are gzip files. A file with extension {@code .off}
     * is OFF even if it has no keyword, because the keyword is optional.
     *
     * @param file file to be inspected.
     * @return detected format, or null if the file is none of them.
     * @throws IOException if an I/O error occurs.
     */
    private static GeometryFormat detectScientific(final File file) throws IOException {
        final byte[] head;
        try (InputStream in = Files.newInputStream(file.toPath())) {
            head = in.readNBytes(X3DFormat.HEAD_SIZE);
        }
        final var name = file.getName();
        if (GzipFiles.isGzip(head)) {
            final var inner = GzipFiles.readHead(file, X3DFormat.HEAD_SIZE);
            if (SPZFormat.isSpzMagic(inner)) {
                return GeometryFormat.SPZ;
            }
            return X3DFormat.isX3DHead(inner, name) ? GeometryFormat.X3D : null;
        }
        if (SPZFormat.isSpzMagic(head)) {
            return GeometryFormat.SPZ;
        }
        if (OFFFormat.isOffHead(head, head.length)) {
            return GeometryFormat.OFF;
        }
        if (VTKFormat.isLegacyHead(head, head.length) || VTK_ROOT.equals(XmlHeads.rootName(head))) {
            return GeometryFormat.VTK;
        }
        if (COLLADAFormat.isColladaHead(head, head.length)) {
            return GeometryFormat.COLLADA;
        }
        if (X3DFormat.isX3DHead(head, name)) {
            return GeometryFormat.X3D;
        }
        if (DXFFormat.isDxfHead(head, head.length)) {
            return GeometryFormat.DXF;
        }
        return name.toLowerCase(Locale.ROOT).endsWith(OFF_EXTENSION) ? GeometryFormat.OFF : null;
    }

    /**
     * Indicates whether a directory contains a file of a COLMAP sparse model.
     *
     * @param directory directory to be checked.
     * @return true if it contains a file named like one of the COLMAP model, false otherwise.
     */
    private static boolean containsColmapModel(final File directory) {
        final var names = directory.list();
        if (names == null) {
            return false;
        }
        for (final var name : names) {
            if (isColmapFileName(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Indicates whether a file name is one of the six files of a COLMAP sparse model:
     * {@code cameras}, {@code images} or {@code points3D}, with extension {@code .txt} or {@code .bin}.
     *
     * @param name file name.
     * @return true if the name is one of the six names, ignoring case, false otherwise.
     */
    private static boolean isColmapFileName(final String name) {
        for (final var base : COLMAP_BASE_NAMES) {
            for (final var extension : COLMAP_EXTENSIONS) {
                if (name.equalsIgnoreCase(base + extension)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Indicates whether a file with the name of a COLMAP file can be one. Binary files can start with any byte, so
     * only their name counts. The first line of data of a text file (comments and blank lines are skipped) must have
     * the fields of its kind, so that a table of another format that happens to have one of these names (e.g. a point
     * cloud called {@code points3D.txt}) is left to the other detectors. A text file without data is an empty model.
     *
     * @param file file with the name of a COLMAP file.
     * @return true if the file can be a COLMAP file.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean isColmapContent(final File file) throws IOException {
        final var name = file.getName().toLowerCase(Locale.ROOT);
        if (!name.endsWith(COLMAP_EXTENSIONS[0])) {
            return true;
        }
        final byte[] bytes;
        try (InputStream in = Files.newInputStream(file.toPath())) {
            bytes = in.readNBytes(SFM_TEXT_PROBE_SIZE);
        }
        final var lines = new String(bytes, StandardCharsets.ISO_8859_1).split(LINE_SEPARATOR);
        final var first = Arrays.stream(lines).map(String::strip)
                .filter(line -> !line.isEmpty() && line.charAt(0) != COLMAP_COMMENT).findFirst();
        if (first.isEmpty()) {
            return true;
        }
        final var words = first.get().split(WHITE_SPACE);
        if (!isInteger(words[0])) {
            return false;
        }
        if (name.startsWith(COLMAP_BASE_NAMES[0])) {
            // CAMERA_ID MODEL WIDTH HEIGHT PARAMS[]
            return words.length >= COLMAP_CAMERA_WORDS && !isNumber(words[1]) && isInteger(words[2])
                    && isInteger(words[COLMAP_CAMERA_WORDS - 2]);
        }
        if (name.startsWith(COLMAP_BASE_NAMES[1])) {
            // IMAGE_ID QW QX QY QZ TX TY TZ CAMERA_ID NAME
            return words.length >= COLMAP_IMAGE_WORDS && isInteger(words[COLMAP_IMAGE_WORDS - 2]);
        }
        // POINT3D_ID X Y Z R G B ERROR TRACK[]
        return words.length >= COLMAP_POINT_WORDS && isInteger(words[COLMAP_POINT_RED])
                && isInteger(words[COLMAP_POINT_RED + 1]) && isInteger(words[COLMAP_POINT_RED + 2]);
    }

    /**
     * Indicates whether a word is an integer.
     *
     * @param word word to be checked.
     * @return true if the word is an integer.
     */
    private static boolean isInteger(final String word) {
        try {
            Long.parseLong(word);
            return true;
        } catch (final NumberFormatException e) {
            return false;
        }
    }

    /**
     * Indicates whether a word is a number.
     *
     * @param word word to be checked.
     * @return true if the word is a number.
     */
    private static boolean isNumber(final String word) {
        try {
            Double.parseDouble(word);
            return true;
        } catch (final NumberFormatException e) {
            return false;
        }
    }

    /**
     * Detects NVM ({@code NVM_V3}) and Bundler ({@code # Bundle file v0.3}) files from their first line that is not
     * blank.
     *
     * @param file file to be inspected.
     * @return {@link GeometryFormat#NVM}, {@link GeometryFormat#BUNDLER}, or null if neither is found.
     * @throws IOException if an I/O error occurs.
     */
    private static GeometryFormat detectSfmText(final File file) throws IOException {
        final byte[] bytes;
        try (InputStream in = Files.newInputStream(file.toPath())) {
            bytes = in.readNBytes(SFM_TEXT_PROBE_SIZE);
        }
        final var lines = new String(bytes, StandardCharsets.ISO_8859_1).split(LINE_SEPARATOR);
        final var first = Arrays.stream(lines).map(String::strip).filter(line -> !line.isEmpty()).findFirst();
        if (first.isEmpty()) {
            return null;
        }
        final var trimmed = first.get();
        if (trimmed.equals(SfMFormat.BUNDLER_MAGIC)) {
            return GeometryFormat.BUNDLER;
        }
        final var words = trimmed.split(WHITE_SPACE);
        return SfMFormat.NVM_MAGIC.equals(words[0]) ? GeometryFormat.NVM : null;
    }

    /**
     * Indicates whether a file is a Meshroom JSON file: after white space and an optional byte order mark, it has a
     * top-level object with an array member {@code views}, {@code intrinsics}, {@code poses} or {@code structure}
     * within its first MiB.
     *
     * @param file     file to be inspected.
     * @param jsonHead leading bytes of the file already read to detect JSON documents.
     * @return true if the file looks like a Meshroom file, false otherwise.
     * @throws IOException if an I/O error occurs.
     */
    private static boolean isMeshroomHead(final File file, final byte[] jsonHead) throws IOException {
        final var start = skipBomAndWhiteSpace(jsonHead, jsonHead.length);
        if (start >= jsonHead.length || jsonHead[start] != '{') {
            return false;
        }
        final byte[] head;
        if (jsonHead.length < JsonHeadScanner.HEAD_SIZE) {
            head = jsonHead;
        } else {
            try (InputStream in = Files.newInputStream(file.toPath())) {
                head = in.readNBytes(MESHROOM_HEAD_SIZE);
            }
        }
        for (final var key : MESHROOM_KEYS) {
            final var value = JsonHeadScanner.findMember(head, start, head.length, key);
            if (value >= 0 && head[value] == '[') {
                return true;
            }
        }
        return false;
    }

    /**
     * Skips an optional byte order mark and white space.
     *
     * @param head   bytes to be checked.
     * @param length number of valid bytes.
     * @return position of the first byte that is not white space.
     */
    private static int skipBomAndWhiteSpace(final byte[] head, final int length) {
        final var from = JsonHeadScanner.hasBom(head, length) ? JsonHeadScanner.BOM_LENGTH : 0;
        return JsonHeadScanner.skipWhiteSpace(head, from, length);
    }

    /**
     * Indicates whether provided leading bytes start with the magic bytes of the binary v3 format.
     *
     * @param head leading bytes of a file.
     * @return true if the magic bytes are found, false otherwise.
     */
    private static boolean startsWithBinaryV3Magic(final byte[] head) {
        return head.length >= BinaryV3Format.MAGIC_LENGTH
                && Arrays.equals(head, 0, BinaryV3Format.MAGIC_LENGTH, BinaryV3Format.magic(), 0,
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
        final var headerLength = STLFormat.BINARY_HEADER_SIZE + STLFormat.BINARY_COUNT_SIZE;
        final byte[] header;
        try (InputStream in = Files.newInputStream(file.toPath())) {
            header = in.readNBytes(headerLength);
        }
        if (header.length < headerLength) {
            return false;
        }
        final var triangles = Integer.toUnsignedLong(ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
                .getInt(STLFormat.BINARY_HEADER_SIZE));
        return file.length() == STLFormat.declaredBinaryLength(triangles);
    }

    /**
     * Reads the leading bytes of a file that are inspected to detect JSON documents (see
     * {@link JsonHeadScanner#HEAD_SIZE}).
     *
     * @param file file to be read.
     * @return read bytes.
     * @throws IOException if an I/O error occurs.
     */
    private static byte[] readJsonHead(final File file) throws IOException {
        try (InputStream in = Files.newInputStream(file.toPath())) {
            return in.readNBytes(JsonHeadScanner.HEAD_SIZE);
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
        try (var reader = new STLReader(file)) {
            return reader.isValidFile();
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
        try (var reader = new OBJReader(file)) {
            return reader.isValidFile();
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
        try (var reader = new XYZReader(file)) {
            return reader.isValidFile();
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
        final var lines = new String(bytes, StandardCharsets.ISO_8859_1).split(LINE_SEPARATOR);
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
     * Detects OFF, VTK, COLLADA, DXF, VRML / X3D, {@code .splat} and SPZ from a lower case file name.
     *
     * @param lower file name in lower case.
     * @return detected format, or null if the extension is none of them.
     */
    private static GeometryFormat detectScientificByExtension(final String lower) {
        if (lower.endsWith(OFF_EXTENSION)) {
            return GeometryFormat.OFF;
        }
        if (lower.endsWith(VTK_EXTENSION) || lower.endsWith(VTP_EXTENSION)) {
            return GeometryFormat.VTK;
        }
        if (lower.endsWith(COLLADA_EXTENSION)) {
            return GeometryFormat.COLLADA;
        }
        if (lower.endsWith(DXF_EXTENSION)) {
            return GeometryFormat.DXF;
        }
        for (final var extension : X3D_EXTENSIONS) {
            if (lower.endsWith(extension)) {
                return GeometryFormat.X3D;
            }
        }
        if (lower.endsWith(SPLAT_EXTENSION)) {
            return GeometryFormat.SPLAT;
        }
        return lower.endsWith(SPZ_EXTENSION) ? GeometryFormat.SPZ : null;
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
        if (lower.endsWith(THREE_DS_EXTENSION)) {
            return GeometryFormat.THREE_DS;
        }
        if (lower.endsWith(OBJ_EXTENSION)) {
            return GeometryFormat.OBJ;
        }
        final var scientific = detectScientificByExtension(lower);
        if (scientific != null) {
            return scientific;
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
        if (lower.endsWith(SFM_EXTENSION)) {
            return GeometryFormat.MESHROOM;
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
