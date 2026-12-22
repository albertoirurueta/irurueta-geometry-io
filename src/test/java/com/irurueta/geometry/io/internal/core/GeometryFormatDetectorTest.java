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

import com.irurueta.geometry.io.BinaryWriter;
import com.irurueta.geometry.io.DataChunk;
import com.irurueta.geometry.io.GeometryFormat;
import com.irurueta.geometry.io.GeometryLoader;
import com.irurueta.geometry.io.GeometryLoaderIterator;
import com.irurueta.geometry.io.OBJLoader;
import com.irurueta.geometry.io.PrimitiveType;
import com.irurueta.geometry.io.TestFiles;
import com.irurueta.geometry.io.ThreeMFWriter;
import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder;
import com.irurueta.geometry.io.internal.json.JsonHeadScanner;
import com.irurueta.geometry.io.internal.threeds.ThreeDSTestFileBuilder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.stream.IntStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Tests {@link GeometryFormatDetector}.
 */
class GeometryFormatDetectorTest {

    /**
     * Size in bytes of a binary STL header.
     */
    private static final int STL_HEADER_SIZE = 80;

    /**
     * Size in bytes of a binary STL file without facets (header and facet count).
     */
    private static final int EMPTY_BINARY_STL_SIZE = STL_HEADER_SIZE + 4;

    /**
     * Size in bytes of a triangle of a binary STL file.
     */
    private static final int STL_TRIANGLE_SIZE = 50;

    /**
     * Size in bytes of a record of a {@code .splat} file.
     */
    private static final int SPLAT_RECORD = 32;

    /**
     * Size in bytes of a file full of zeros.
     */
    private static final int ZEROS_SIZE = 500;

    /**
     * Maximum number of triangles of the flat meshes used in tests.
     */
    private static final int MAX_FLAT_TRIANGLES = 6;

    /**
     * Version byte of the binary format.
     */
    private static final byte BINARY_VERSION = 2;

    /**
     * Magic bytes of the binary v3 format.
     */
    private static final byte[] BINARY3_MAGIC = {(byte) 0x89, 0x49, 0x47, 0x4D, 0x0D, 0x0A, 0x1A, 0x0A};

    /**
     * Content of a minimal OBJ file.
     */
    private static final String OBJ_CONTENT = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n";

    /**
     * Start of a JSON v2 document.
     */
    private static final String V2_HEAD = "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"textures\":[],";

    /**
     * Start of a JSON v1 document without textures.
     */
    private static final String V1_EMPTY_TEXTURES = "{\"textures\":[],\"chunks\":[]}";

    /**
     * Start of a JSON v1 document with a texture.
     */
    private static final String V1_TEXTURE = "{\"textures\":[{\"id\":0,\"width\":1,\"height\":1}],\"chunks\":[]}";

    /**
     * Content of a glTF file.
     */
    private static final String GLTF = "{\"asset\":{\"version\":\"2.0\"},\"scenes\":[{\"nodes\":[0]}],"
            + "\"meshes\":[{\"primitives\":[]}]}";

    /**
     * Content of a Meshroom file.
     */
    private static final String MESHROOM = "{\"header\":{\"releaseVersion\":\"2024.1\",\"fileVersion\":\"1.1\"},"
            + "\"graph\":{\"CameraInit_1\":{}}}";

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a PLY file is detected by content, whatever its extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.obj", "mesh.dat", "mesh"})
    void detect_whenPlyContent_returnsPly(final String name) throws IOException {
        final var f = copyFixture("ply/pilarAscii.ply", name);

        assertEquals(GeometryFormat.PLY, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a PLY header ending in CRLF is detected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenPlyHeaderEndsInCrLf_returnsPly() throws IOException {
        final var f = write("crlf.dat", "ply\r\nformat ascii 1.0\r\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.PLY, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a 3DS file is detected by content, whatever its name.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenThreeDSContent_returnsThreeDS() throws IOException {
        final var f = write("mesh.dat", new ThreeDSTestFileBuilder().build());

        assertEquals(GeometryFormat.THREE_DS, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a 3DS file is detected as such, not as binary v2 or STL, with a name of another format.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenThreeDSContentWithStlName_returnsThreeDS() throws IOException {
        final var f = write("mesh.stl", new ThreeDSTestFileBuilder().build());

        assertEquals(GeometryFormat.THREE_DS, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file that starts with the 3DS magic but is not 3DS is not detected as 3DS.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenStartsWithMagicButNotThreeDS_returnsNull() throws IOException {
        final var f = write("mesh.dat", new byte[]{'M', 'M', 'n', 'o', 't', ' ', 'a', ' ', '3', 'd', 's'});

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an ASCII STL file is detected by content, whatever its extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.obj", "mesh.dat", "mesh"})
    void detect_whenAsciiStlContent_returnsStl(final String name) throws IOException {
        final var f = copyFixture("stl/pitcher-ascii.stl", name);

        assertEquals(GeometryFormat.STL, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a binary STL file is detected by content, whatever its extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.obj", "mesh.dat", "mesh"})
    void detect_whenBinaryStlContent_returnsStl(final String name) throws IOException {
        final var f = copyFixture("stl/pitcher-bin.stl", name);

        assertEquals(GeometryFormat.STL, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a binary STL file whose header starts with {@code solid} is detected as STL.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBinaryStlWithSolidHeader_returnsStl() throws IOException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE];
        final var header = "solid exported by a tool".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, content, 0, header.length);
        final var f = write("solid.dat", content);

        assertEquals(GeometryFormat.STL, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a binary STL file whose header starts with the binary version byte is still STL.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBinaryStlHeaderStartsWithBinaryVersion_returnsStl() throws IOException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE];
        content[0] = BINARY_VERSION;
        final var f = write("version.dat", content);

        assertEquals(GeometryFormat.STL, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file starting with the binary version byte is detected as binary.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBinaryContent_returnsBinary() throws IOException {
        final var f = write("mesh.ply", new byte[]{BINARY_VERSION, 1, 2, 3});

        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file starting with the magic bytes of binary v3 is detected as binary v3, whatever its
     * extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.ply", "mesh.obj", "mesh.stl", "mesh"})
    void detect_whenBinaryV3Magic_returnsBinary3(final String name) throws IOException {
        final var f = write(name, new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle())
                .build());

        assertEquals(GeometryFormat.BINARY3, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a big-endian binary v3 file is detected as binary v3.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBigEndianBinaryV3_returnsBinary3() throws IOException {
        final var f = write("mesh.dat", new BinaryV3TestFileBuilder().byteOrder(ByteOrder.BIG_ENDIAN)
                .addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build());

        assertEquals(GeometryFormat.BINARY3, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that only the magic bytes are needed to detect binary v3.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOnlyBinaryV3Magic_returnsBinary3() throws IOException {
        final var f = write("mesh.dat", BINARY3_MAGIC);

        assertEquals(GeometryFormat.BINARY3, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an incomplete magic is not taken as binary v3.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBinaryV3MagicIsTruncated_returnsNull() throws IOException {
        final var f = write("mesh.dat", Arrays.copyOf(BINARY3_MAGIC, BINARY3_MAGIC.length - 1));

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a magic with a wrong byte is not taken as binary v3.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBinaryV3MagicHasWrongByte_returnsNull() throws IOException {
        final var content = BINARY3_MAGIC.clone();
        content[content.length - 1] = 0;
        final var f = write("mesh.dat", content);

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a flat mesh saved by the binary writer is detected as binary. Its zeros can be where a binary STL
     * file has the facet count.
     *
     * @param faces number of triangles of the mesh.
     * @throws Exception if any unexpected error occurs.
     */
    @ParameterizedTest
    @MethodSource("flatMeshSizes")
    void detect_whenFlatMeshWrittenAsBinary_returnsBinary(final int faces) throws Exception {
        final var obj = new StringBuilder();
        for (var i = 0; i < faces; i++) {
            obj.append("v ").append(i).append(" 0 0\nv ").append(i + 1).append(" 0 0\nv ").append(i)
                    .append(" 1 0\nf -3 -2 -1\n");
        }
        final var source = write("flat.obj", obj.toString().getBytes(StandardCharsets.US_ASCII));
        final var f = new File(tempDir.toFile(), "flat.dat");
        try (var loader = new OBJLoader(source)) {
            final var writer = new BinaryWriter(loader, f);
            writer.setVersion(BinaryWriter.VERSION_2);
            writer.write();
        }

        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file full of zeros is not taken as a binary STL file without facets.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOnlyZeros_returnsNull() throws IOException {
        final var f = write("zeros.dat", new byte[ZEROS_SIZE]);

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an OBJ file is detected by content, whatever its extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.ply", "mesh.dat", "mesh"})
    void detect_whenObjContent_returnsObj(final String name) throws IOException {
        final var f = write(name, OBJ_CONTENT.getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.OBJ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the extension is used, ignoring case, when content is not recognised.
     *
     * @param name   file name.
     * @param format expected format.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"a.PLY,PLY", "a.Ply,PLY", "a.STL,STL", "a.sTl,STL",
            "a.OBJ,OBJ", "a.Obj,OBJ", "a.JSON,JSON", "a.Json,JSON", "a.3ds,THREE_DS", "a.3DS,THREE_DS"})
    void detect_whenUnrecognisedContent_usesExtensionIgnoringCase(final String name, final GeometryFormat format)
            throws IOException {
        final var f = write(name, "not a mesh\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(format, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an empty file is resolved by its extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenEmptyFileWithExtension_usesExtension() throws IOException {
        final var f = write("empty.obj", new byte[0]);

        assertEquals(GeometryFormat.OBJ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file with unknown content and extension has no format.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenUnknownContentAndExtension_returnsNull() throws IOException {
        final var f = write("unknown.txt", "not a mesh\n".getBytes(StandardCharsets.US_ASCII));

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a long first line is not taken as the PLY magic word.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenLongFirstLine_returnsNull() throws IOException {
        final var content = new byte[STL_HEADER_SIZE];
        Arrays.fill(content, (byte) 'p');
        final var f = write("long.txt", content);

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a missing file raises an I/O exception.
     */
    @Test
    void detect_whenMissingFile_throwsIOException() {
        final var f = tempDir.resolve("missing.obj").toFile();

        assertThrows(IOException.class, () -> GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a JSON v2 document is detected by content, whatever its extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.stl", "mesh.obj", "mesh.dat", "mesh"})
    void detect_whenJsonV2Content_returnsJson(final String name) throws IOException {
        final var f = write(name, (V2_HEAD + "\"chunks\":[]}").getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.JSON, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that JSON v1 documents are detected by content, even when the extension is another one.
     *
     * @param content content of the file.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {V1_EMPTY_TEXTURES, V1_TEXTURE})
    void detect_whenJsonV1Content_returnsJson(final String content) throws IOException {
        final var f = write("mesh.obj", content.getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.JSON, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a glTF file is detected by content, whatever its extension, and is not taken for a JSON mesh.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.dat", "mesh.json", "mesh.obj", "mesh"})
    void detect_whenGltfContent_returnsGltf(final String name) throws IOException {
        final var f = write(name, GLTF.getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.GLTF, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a GLB is detected by its magic, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenGlbMagic_returnsGltf() throws IOException {
        final var f = write("mesh.dat", new byte[]{'g', 'l', 'T', 'F', 2, 0, 0, 0, 12, 0, 0, 0});

        assertEquals(GeometryFormat.GLTF, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a 3MF package is detected by content, whatever its extension, and that another ZIP file is not.
     *
     * @param name file name.
     * @throws Exception if the package cannot be written.
     */
    @ParameterizedTest
    @CsvSource({"mesh.dat", "mesh.3mf", "mesh.stl", "mesh"})
    void detect_whenThreeMFContent_returnsThreeMF(final String name) throws Exception {
        final var f = tempDir.resolve(name).toFile();
        writeThreeMF(f);

        assertEquals(GeometryFormat.THREE_MF, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a ZIP file that is not a 3MF package is not detected by content.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenPlainZip_isNotThreeMF() throws IOException {
        final var f = tempDir.resolve("plain.dat");
        try (var zip = new ZipOutputStream(Files.newOutputStream(f))) {
            zip.putNextEntry(new ZipEntry("a.txt"));
            zip.write(1);
            zip.closeEntry();
        }

        assertNull(GeometryFormatDetector.detect(f.toFile()));
    }

    /**
     * Checks that the extension of 3MF is used, ignoring case, when the content is not recognised.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"a.3mf", "a.3MF", "a.3Mf"})
    void detect_whenUnknownContentWithThreeMFExtension_usesExtension(final String name) throws IOException {
        final var f = write(name, "unknown".getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.THREE_MF, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a USD layer in text is detected by its first bytes, whatever its extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"mesh.dat", "mesh.obj", "mesh.stl", "mesh"})
    void detect_whenUsdaContent_returnsUSDZ(final String name) throws IOException {
        final var f = write(name, "#usda 1.0\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a USD layer in binary is detected by its magic, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenUsdcContent_returnsUSDZ() throws IOException {
        final var f = write("mesh.dat", "PXR-USDC\u0000\u0000".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a package whose first entry is a USD layer is detected by content, and that other ZIP files are not.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenZipWithLayerFirst_returnsUSDZ() throws IOException {
        final var f = tempDir.resolve("mesh.dat");
        try (var zip = new ZipOutputStream(Files.newOutputStream(f))) {
            zip.putNextEntry(new ZipEntry("scene.usdc"));
            zip.write("PXR-USDC".getBytes(StandardCharsets.US_ASCII));
            zip.closeEntry();
        }
        final var notFirst = tempDir.resolve("other.dat");
        try (var zip = new ZipOutputStream(Files.newOutputStream(notFirst))) {
            zip.putNextEntry(new ZipEntry("a.txt"));
            zip.write(1);
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("scene.usda"));
            zip.write(1);
            zip.closeEntry();
        }

        assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(f.toFile()));
        assertNull(GeometryFormatDetector.detect(notFirst.toFile()));
    }

    /**
     * Checks that the extensions of USD are used, ignoring case, when the content is not recognised.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"a.usdz", "a.USDA", "a.usdc", "a.UsD"})
    void detect_whenUnknownContentWithUsdExtension_usesExtension(final String name) throws IOException {
        final var f = write(name, "unknown".getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.USDZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the extensions of glTF are used, ignoring case, when the content is not recognised.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"a.gltf", "a.GLTF", "a.glb", "a.GlB"})
    void detect_whenUnknownContentWithGltfExtension_usesExtension(final String name) throws IOException {
        final var f = write(name, "unknown".getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.GLTF, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that other JSON files are not detected by content.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOtherJsonContent_returnsNull() throws IOException {
        final var f = write("other.dat", MESHROOM.getBytes(StandardCharsets.UTF_8));

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file with the extension of JSON and unknown content is resolved by its extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOtherJsonContentWithJsonExtension_usesExtension() throws IOException {
        final var f = write("scene.json", MESHROOM.getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.JSON, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a PCD header is detected by its first line, whatever the extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenPcdMagicLine_returnsPcd() throws IOException {
        final var f = write("cloud.dat", "# .PCD v0.7 - Point Cloud Data file format\nVERSION 0.7\n"
                .getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.PCD, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a PCD header is detected when the first line that is not a comment is a header keyword.
     *
     * @param keyword header keyword.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"VERSION 0.7", "FIELDS x y z", "COLUMNS x y z"})
    void detect_whenPcdKeywordAfterComments_returnsPcd(final String keyword) throws IOException {
        final var f = write("cloud.dat", ("# comment\n\n" + keyword + "\n").getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.PCD, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an E57 file is detected by its magic word, whatever the extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenE57Magic_returnsE57() throws IOException {
        final var f = write("cloud.dat", "ASTM-E57\u0001\u0000\u0000\u0000".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.E57, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a LAS or LAZ file is detected by its magic word, whatever the extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"cloud.dat", "cloud.las", "cloud.laz", "cloud"})
    void detect_whenLasMagic_returnsLas(final String name) throws IOException {
        final var f = write(name, "LASF\u0000\u0000\u0000\u0000".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.LAS, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a text file with a numeric table is detected as a text point cloud, whatever the extension.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"cloud.asc", "cloud.txt", "cloud.csv", "cloud.dat", "cloud"})
    void detect_whenNumericTable_returnsXyz(final String name) throws IOException {
        final var f = write(name, "1.0 2.0 3.0\n4.0 5.0 6.0\n7.0 8.0 9.0\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.XYZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the extensions of point cloud files are used when the content is not recognised.
     *
     * @param name   file name.
     * @param format expected format.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"a.pcd,PCD", "a.PCD,PCD", "a.e57,E57", "a.E57,E57", "a.las,LAS", "a.laz,LAS", "a.LAZ,LAS",
            "a.xyz,XYZ", "a.pts,XYZ", "a.xyzrgb,XYZ", "a.xyzn,XYZ", "a.XYZ,XYZ"})
    void detect_whenUnknownContentWithPointCloudExtension_usesExtension(final String name, final GeometryFormat format)
            throws IOException {
        final var f = write(name, "unknown".getBytes(StandardCharsets.UTF_8));

        assertEquals(format, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the binary file names of a COLMAP model are detected by their name, even when their content starts
     * with the version byte of the binary format.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"cameras.bin", "images.bin", "points3D.bin", "POINTS3D.BIN"})
    void detect_whenColmapBinaryFileName_returnsColmap(final String name) throws IOException {
        final var f = write(name, new byte[]{BINARY_VERSION, 0, 0, 0, 0, 0, 0, 0});

        assertEquals(GeometryFormat.COLMAP, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the text file names of a COLMAP model are detected when the file has no data, which is an empty
     * model.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"cameras.txt", "images.txt", "points3D.txt", "POINTS3D.TXT"})
    void detect_whenColmapTextFileWithoutData_returnsColmap(final String name) throws IOException {
        final var f = write(name, "# a comment\n\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.COLMAP, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the text files of a COLMAP model are detected when their first line of data has the fields of its
     * kind.
     *
     * @param name file name.
     * @param line first line of data.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({
            "cameras.txt, 1 PINHOLE 640 480 500 500 320 240",
            "images.txt, 1 1 0 0 0 0 0 0 1 a.jpg",
            "points3D.txt, 1 1.0 2.0 3.0 10 20 30 0.5"})
    void detect_whenColmapTextFileWithItsFields_returnsColmap(final String name, final String line)
            throws IOException {
        final var f = write(name, ("# header\n" + line + "\n").getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.COLMAP, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a text file with the name of a COLMAP file and the content of another format is not taken as COLMAP.
     *
     * @param name file name.
     * @param line first line of data.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({
            "cameras.txt, 1 2 640 480 500",
            "cameras.txt, 1 PINHOLE 640",
            "images.txt, 1 1 0 0 0 0 0 0 a.jpg",
            "images.txt, 1 1 0 0 0 0 0 0 x a.jpg",
            "points3D.txt, 1.5 2.0 3.0 10 20 30 0.5 1",
            "points3D.txt, 1 1.0 2.0 3.0 0.1 0.2 0.3 0.5",
            "points3D.txt, 1 2 3 255 0 0"})
    void detect_whenColmapFileNameWithOtherContent_doesNotReturnColmap(final String name, final String line)
            throws IOException {
        final var f = write(name, (line + "\n").getBytes(StandardCharsets.US_ASCII));

        assertNotEquals(GeometryFormat.COLMAP, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a point cloud that happens to be named as the points of a COLMAP model is detected as a point cloud.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenPoints3DTextHoldsAPointCloud_returnsXyz() throws IOException {
        final var f = write("points3D.txt", "0.5 1.5 2.5 255 0 0\n1.5 2.5 3.5 0 255 0\n"
                .getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.XYZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a points3D text file with a numeric table is detected as COLMAP and not as a point cloud.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenPoints3DTextWithNumbers_returnsColmap() throws IOException {
        final var f = write("points3D.txt", "1 1.0 2.0 3.0 10 20 30 0.5 1 2\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.COLMAP, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a directory with a COLMAP model is detected as COLMAP.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenDirectoryWithColmapModel_returnsColmap() throws IOException {
        write("cameras.txt", "# cameras\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.COLMAP, GeometryFormatDetector.detect(tempDir.toFile()));
    }

    /**
     * Checks that a directory without a COLMAP model is not recognised.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenDirectoryWithoutColmapModel_returnsNull() throws IOException {
        write("other.txt", "x".getBytes(StandardCharsets.US_ASCII));

        assertNull(GeometryFormatDetector.detect(tempDir.toFile()));
    }

    /**
     * Checks that an NVM file is detected by its magic, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenNvmMagic_returnsNvm() throws IOException {
        final var f = write("model.dat", "\nNVM_V3 FixedK 1 2 3\n0\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.NVM, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a Bundler file is detected by its first line, which would be a comment of a text point cloud.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBundlerMagic_returnsBundler() throws IOException {
        final var f = write("bundle.out", "# Bundle file v0.3\n0 0\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.BUNDLER, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a first line that is another comment is not Bundler.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOtherCommentFirst_isNotBundler() throws IOException {
        final var f = write("bundle.out", "# Bundle file v0.2\n1.0 2.0 3.0\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.XYZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a Meshroom JSON file is detected by content, whatever its extension, and not as JSON.
     *
     * @param key key with an array value.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"views", "intrinsics", "poses", "structure"})
    void detect_whenMeshroomHead_returnsMeshroom(final String key) throws IOException {
        final var f = write("scene.dat", ("  {\"version\":[\"1\",\"2\"],\"" + key + "\":[]}")
                .getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.MESHROOM, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a Meshroom file longer than the JSON probe is still detected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenLargeMeshroomHead_returnsMeshroom() throws IOException {
        final var padding = "x".repeat(JsonHeadScanner.HEAD_SIZE);
        final var f = write("scene.dat", ("{\"padding\":\"" + padding + "\",\"views\":[]}")
                .getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.MESHROOM, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a JSON object whose members named like Meshroom ones are not arrays is not Meshroom.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenJsonObjectWithoutMeshroomArrays_isNotMeshroom() throws IOException {
        final var f = write("data.json", "{\"views\":1}".getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.JSON, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a JSON v2 mesh is still detected as JSON.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenJsonV2_returnsJson() throws IOException {
        final var f = write("mesh.dat", "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunks\":[]}"
                .getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.JSON, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the extension {@code .sfm} is Meshroom when the content is not recognised.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenSfmExtensionAndUnknownContent_returnsMeshroom() throws IOException {
        final var f = write("scene.SFM", "unknown".getBytes(StandardCharsets.UTF_8));

        assertEquals(GeometryFormat.MESHROOM, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the extensions {@code .asc}, {@code .txt} and {@code .csv} are not used to detect a format.
     *
     * @param name file name.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @ValueSource(strings = {"a.asc", "a.txt", "a.csv"})
    void detect_whenUnknownContentWithTextExtension_returnsNull(final String name) throws IOException {
        final var f = write(name, "unknown".getBytes(StandardCharsets.UTF_8));

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an ESRI ASCII grid is not detected as a point cloud.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenEsriAsciiGrid_returnsNull() throws IOException {
        final var content = "ncols 3\nnrows 2\nxllcorner 0.0\nyllcorner 0.0\ncellsize 1.0\nNODATA_value -9999\n"
                + "1 2 3\n4 5 6\n";
        final var f = write("grid.asc", content.getBytes(StandardCharsets.US_ASCII));

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a text file made of words is not detected.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenTextOfWords_returnsNull() throws IOException {
        final var f = write("words.dat", "hello world\nthis is not a cloud\n".getBytes(StandardCharsets.US_ASCII));

        assertNull(GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that an OBJ file, whose lines also look like a table, is still detected as OBJ.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenObjContentLooksLikeTable_returnsObj() throws IOException {
        final var f = write("mesh.dat", "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.OBJ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the new scientific and legacy formats are detected by content, whatever the file name.
     *
     * @param fixture fixture file.
     * @param format  expected format.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"off/assimp-Cube.off,OFF", "off/authored-cube.off,OFF", "vtk/vtk-sphere-ascii.vtk,VTK",
            "vtk/vtk-sphere-binary.vtk,VTK", "vtk/vtk-sphere-ascii.vtp,VTK", "vtk/vtk-sphere-base64-zlib.vtp,VTK",
            "collada/assimp-cube_triangulate.dae,COLLADA", "dxf/assimp-PinkEggFromLW.dxf,DXF",
            "x3d/authored-cube.wrl,X3D",
            "x3d/authored-cube.x3d,X3D", "x3d/assimp-IndexedLineSet.x3d,X3D", "splat/spz-hornedlizard-150.spz,SPZ",
            "splat/spz-racoonfamily-150.spz,SPZ"})
    void detect_whenScientificContent_returnsFormat(final String fixture, final GeometryFormat format)
            throws IOException {
        final var f = copyFixture(fixture, "mesh.dat");

        assertEquals(format, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a gzipped VRML file is detected as X3D, and that other gzip content is not.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenGzippedVrml_returnsX3d() throws IOException {
        final var wrl = Files.readAllBytes(TestFiles.get("x3d/authored-cube.wrl").toPath());
        final var f = write("mesh.dat", gzip(wrl));
        final var other = write("other.dat", gzip("hello".getBytes(StandardCharsets.US_ASCII)));

        assertEquals(GeometryFormat.X3D, GeometryFormatDetector.detect(f));
        assertNull(GeometryFormatDetector.detect(other));
    }

    /**
     * Checks that a SPZ file that is not compressed is detected, so that the loader reports version 4 clearly.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenUncompressedSpzMagic_returnsSpz() throws IOException {
        final var f = write("mesh.dat", new byte[]{'N', 'G', 'S', 'P', 4, 0, 0, 0});

        assertEquals(GeometryFormat.SPZ, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file with extension {@code .splat} and a length multiple of 32 is a splat file even if its first
     * byte is the version byte of the binary format; with another length, content wins and it is binary v2.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenSplatThatStartsWithByteTwo_returnsSplat() throws IOException {
        final var bytes = new byte[SPLAT_RECORD];
        bytes[0] = BINARY_VERSION;
        final var f = write("a.splat", bytes);
        final var truncated = write("b.splat", Arrays.copyOf(bytes, SPLAT_RECORD - 1));
        final var binary = write("c.dat", Arrays.copyOf(bytes, SPLAT_RECORD));

        assertEquals(GeometryFormat.SPLAT, GeometryFormatDetector.detect(f));
        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(truncated));
        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(binary));
    }

    /**
     * Checks that an OFF file without keyword is detected by its extension, before text point clouds.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOffWithoutKeyword_returnsOffByExtension() throws IOException {
        final var f = write("a.off", "3 1 0\n0 0 0\n1 0 0\n0 1 0\n3 0 1 2\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.OFF, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that the extensions of the new formats are used, ignoring case, when content is not recognised.
     *
     * @param name   file name.
     * @param format expected format.
     * @throws IOException if an I/O error occurs.
     */
    @ParameterizedTest
    @CsvSource({"a.off,OFF", "a.OFF,OFF", "a.vtk,VTK", "a.vtp,VTK", "a.dae,COLLADA", "a.DAE,COLLADA", "a.dxf,DXF",
            "a.wrl,X3D", "a.wrz,X3D", "a.x3d,X3D", "a.x3dv,X3D", "a.x3db,X3D", "a.splat,SPLAT", "a.spz,SPZ",
            "a.SPZ,SPZ"})
    void detect_whenUnrecognisedContentAndNewExtension_usesExtension(final String name, final GeometryFormat format)
            throws IOException {
        final var f = write(name, "not a mesh\n".getBytes(StandardCharsets.US_ASCII));

        assertEquals(format, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that text point clouds, OBJ and ASCII STL are not taken by the new detectors.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenNeighbourTextFormats_areUnchanged() throws IOException {
        final var xyz = write("a.dat", "0 0 0\n1 0 0\n0 1 0\n".getBytes(StandardCharsets.US_ASCII));
        final var obj = write("b.dat", OBJ_CONTENT.getBytes(StandardCharsets.US_ASCII));
        final var stl = write("c.dat", ("solid x\nfacet normal 0 0 1\nouter loop\nvertex 0 0 0\nvertex 1 0 0\n"
                + "vertex 0 1 0\nendloop\nendfacet\nendsolid x\n").getBytes(StandardCharsets.US_ASCII));
        final var json = write("d.dat", V1_EMPTY_TEXTURES.getBytes(StandardCharsets.US_ASCII));

        assertEquals(GeometryFormat.XYZ, GeometryFormatDetector.detect(xyz));
        assertEquals(GeometryFormat.OBJ, GeometryFormatDetector.detect(obj));
        assertEquals(GeometryFormat.STL, GeometryFormatDetector.detect(stl));
        assertEquals(GeometryFormat.JSON, GeometryFormatDetector.detect(json));
    }

    /**
     * Checks that a file of exactly the length of a binary STL header that starts with the version byte is STL.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenExactBinaryStlLength_returnsStl() throws IOException {
        final var f = write("mesh.bin", binaryStlStartingWithVersion(0));

        assertEquals(GeometryFormat.STL, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that one byte more than a binary STL file makes it a binary v2 file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOneByteMoreThanBinaryStl_returnsBinary2() throws IOException {
        final var f = write("mesh.bin", binaryStlStartingWithVersion(1));

        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that one byte less than a binary STL file makes it a binary v2 file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenOneByteLessThanBinaryStl_returnsBinary2() throws IOException {
        final var f = write("mesh.bin", binaryStlStartingWithVersion(-1));

        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a file shorter than a binary STL header is never taken as STL.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenShorterThanBinaryStlHeader_returnsBinary2() throws IOException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE - 1];
        content[0] = BINARY_VERSION;
        final var f = write("mesh.bin", content);

        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(f));
    }

    /**
     * Checks that a triangle count over 2^31 is read as unsigned and does not match a short file.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void detect_whenBinaryStlCountOverSignedInt_returnsBinary2() throws IOException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE];
        content[0] = BINARY_VERSION;
        Arrays.fill(content, STL_HEADER_SIZE, EMPTY_BINARY_STL_SIZE, (byte) -1);
        final var f = write("mesh.bin", content);

        assertEquals(GeometryFormat.BINARY2, GeometryFormatDetector.detect(f));
    }

    /**
     * Provides the number of triangles of each flat mesh.
     *
     * @return numbers of triangles.
     */
    private static IntStream flatMeshSizes() {
        return IntStream.rangeClosed(1, MAX_FLAT_TRIANGLES);
    }

    /**
     * Copies a fixture file into the temporary folder.
     *
     * @param fixture name of the fixture.
     * @param name    name of the copy.
     * @return copied file.
     * @throws IOException if an I/O error occurs.
     */
    private File copyFixture(final String fixture, final String name) throws IOException {
        final var target = tempDir.resolve(name);
        Files.copy(TestFiles.get(fixture).toPath(), target);
        return target.toFile();
    }

    /**
     * Compresses some bytes with gzip.
     *
     * @param content bytes to be compressed.
     * @return gzip data.
     * @throws IOException if an I/O error occurs.
     */
    private static byte[] gzip(final byte[] content) throws IOException {
        final var out = new ByteArrayOutputStream();
        try (var gzip = new GZIPOutputStream(out)) {
            gzip.write(content);
        }
        return out.toByteArray();
    }

    /**
     * Writes a file into the temporary folder.
     *
     * @param name    file name.
     * @param content file content.
     * @return written file.
     * @throws IOException if an I/O error occurs.
     */
    private File write(final String name, final byte[] content) throws IOException {
        final var target = tempDir.resolve(name);
        Files.write(target, content);
        return target.toFile();
    }

    /**
     * Writes a 3MF package with one triangle.
     *
     * @param target file to be written.
     * @throws Exception if writing fails.
     */
    private static void writeThreeMF(final File target) throws Exception {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var source = mock(GeometryLoader.class);
        final var iterator = mock(GeometryLoaderIterator.class);
        doReturn(true, false).when(iterator).hasNext();
        doReturn(chunk).when(iterator).next();
        doReturn(iterator).when(source).load();

        new ThreeMFWriter(source, target).write();
    }

    /**
     * Builds a binary STL file of one triangle whose header starts with the version byte of binary v2.
     *
     * @param extra bytes to add to, or remove from, the exact length.
     * @return content of the file.
     */
    private static byte[] binaryStlStartingWithVersion(final int extra) {
        final var content = new byte[EMPTY_BINARY_STL_SIZE + STL_TRIANGLE_SIZE + extra];
        content[0] = BINARY_VERSION;
        content[STL_HEADER_SIZE] = 1;
        return content;
    }
}
