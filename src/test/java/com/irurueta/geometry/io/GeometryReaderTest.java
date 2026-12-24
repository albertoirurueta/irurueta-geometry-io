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

import com.irurueta.geometry.io.internal.binary.BinaryV3TestFileBuilder;
import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Tests the shared behaviour of {@link GeometryReader} using {@link OBJReader} as the concrete implementation.
 */
class GeometryReaderTest {

    /**
     * Size in bytes of large files.
     */
    private static final long LARGE_FILE_SIZE = 50000000L;

    /**
     * Content written into small temporary files.
     */
    private static final String CONTENT = "# empty\n";

    /**
     * Content of a minimal OBJ file.
     */
    private static final String OBJ_CONTENT = "v 0 0 0\nv 1 0 0\nv 0 1 0\nf 1 2 3\n";

    /**
     * Size in bytes of a binary STL file without facets (80-byte header and facet count).
     */
    private static final int EMPTY_BINARY_STL_SIZE = 84;

    /**
     * Version byte of the binary format.
     */
    private static final byte BINARY_VERSION = 2;

    /**
     * Expected value of the limit of vertices with 16 bit indices.
     */
    private static final int LIMIT_16_BIT = 65535;

    /**
     * Expected value of the limit of vertices with 24 bit indices.
     */
    private static final int LIMIT_24_BIT = 16777215;

    /**
     * Expected maximum number of vertices that fit in Java arrays.
     */
    private static final int LIMIT_IN_ARRAYS = (Integer.MAX_VALUE - 8) / 4;

    /**
     * A custom limit of vertices in a chunk.
     */
    private static final int CUSTOM_LIMIT = 1234;

    /**
     * A value below the minimum limit of vertices in a chunk.
     */
    private static final int BELOW_MINIMUM_LIMIT = 0;

    /**
     * Size in bytes of a LAS 1.2 header.
     */
    private static final int LAS_HEADER_SIZE = 227;

    /**
     * Offset of the major version in a LAS header.
     */
    private static final int LAS_VERSION_MAJOR_OFFSET = 24;

    /**
     * Offset of the minor version in a LAS header.
     */
    private static final int LAS_VERSION_MINOR_OFFSET = 25;

    /**
     * Offset of the header size in a LAS header.
     */
    private static final int LAS_HEADER_SIZE_OFFSET = 94;

    /**
     * Offset of the offset to point data in a LAS header.
     */
    private static final int LAS_POINT_DATA_OFFSET = 96;

    /**
     * Offset of the point record format in a LAS header.
     */
    private static final int LAS_RECORD_FORMAT_OFFSET = 104;

    /**
     * Offset of the point record length in a LAS header.
     */
    private static final int LAS_RECORD_LENGTH_OFFSET = 105;

    /**
     * Offset of the scale factors in a LAS header.
     */
    private static final int LAS_SCALE_OFFSET = 131;

    /**
     * Point record format 0 with the compression bit of LAZ set.
     */
    private static final int LAZ_RECORD_FORMAT = 0x80;

    /**
     * Length in bytes of the records of point format 0.
     */
    private static final int LAS_RECORD_LENGTH = 20;

    /**
     * Length of the LAS magic word.
     */
    private static final int LAS_MAGIC_LENGTH = 4;

    /**
     * Number of axes with a scale factor in a LAS header.
     */
    private static final int LAS_AXES = 3;

    /**
     * Scale factor written in the LAS header.
     */
    private static final double LAS_SCALE = 0.01;

    /**
     * Temporary folder where generated files are stored.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that a file smaller than the limit is read through a memory mapped file access.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenSmallFile_usesMappedReader() throws IOException {
        final var f = createSmallFile("small.txt");

        try (final var reader = new OBJReader(f)) {
            assertTrue(reader.hasFile());
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
        }
    }

    /**
     * Checks that a large file is read through a memory mapped file access by default.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLargeFile_usesMappedReader() throws IOException {
        final var f = createLargeFile("large.txt");

        try (final var reader = new OBJReader(f)) {
            assertTrue(reader.hasFile());
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
        }
    }

    /**
     * Checks that a file and listener constructor uses a memory mapped file access for large files.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLargeFileAndNullListener_usesMappedReader() throws IOException {
        final var f = createLargeFile("large.txt");

        try (final var reader = new OBJReader(f, (GeometryReaderListener) null)) {
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
            assertNull(reader.getListener());
        }
    }

    /**
     * Checks that a file and listener constructor uses a memory mapped file access for small files.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenSmallFileAndNullListener_usesMappedReader() throws IOException {
        final var small = createSmallFile("small.txt");

        try (final var reader = new OBJReader(small, (GeometryReaderListener) null)) {
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);
        }
    }

    /**
     * Checks that changing the file size limit while unlocked is stored.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFileSizeLimitToKeepInMemory_whenUnlocked_storesValue() throws IOException, LockedException {
        try (final var reader = new OBJReader()) {
            assertEquals(GeometryReader.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    reader.getFileSizeLimitToKeepInMemory());

            reader.setFileSizeLimitToKeepInMemory(1L);

            assertEquals(1L, reader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that changing the file size limit while locked is rejected.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFileSizeLimitToKeepInMemory_whenLocked_throwsLockedException() throws IOException, LockedException {
        try (final var reader = new OBJReader()) {
            reader.setFileSizeLimitToKeepInMemory(1L);
            reader.setLocked(true);
            assertTrue(reader.isLocked());

            assertThrows(LockedException.class, () -> reader.setFileSizeLimitToKeepInMemory(2L));
            assertEquals(1L, reader.getFileSizeLimitToKeepInMemory());
        }
    }

    /**
     * Checks that setting a file replaces and closes any previous file access, and that the limit selects the file
     * access type.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setFile_whenPreviousFileAndLimitChanges_replacesReader() throws IOException, LockedException {
        final var f = createSmallFile("small.txt");

        try (final var reader = new OBJReader()) {
            assertFalse(reader.hasFile());

            reader.setFile(f);
            assertTrue(reader.hasFile());
            assertInstanceOf(MappedFileAccess.class, reader.fileAccess);

            // a limit of zero forces regular file access
            reader.setFileSizeLimitToKeepInMemory(0L);
            reader.setFile(f);
            assertInstanceOf(FileAccess.class, reader.fileAccess);
        }
    }

    /**
     * Checks that setting a file while locked throws.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setFile_whenLocked_throwsLockedException() throws IOException {
        final var f = createSmallFile("small.txt");

        try (final var reader = new OBJReader()) {
            reader.setLocked(true);

            assertThrows(LockedException.class, () -> reader.setFile(f));
            assertFalse(reader.hasFile());
        }
    }

    /**
     * Checks that setting a listener while locked throws.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setListener_whenLocked_throwsLockedException() throws IOException {
        try (final var reader = new OBJReader()) {
            reader.setLocked(true);

            assertThrows(LockedException.class, () -> reader.setListener(null));
        }
    }

    /**
     * Checks that closing releases the file access and that closing twice is harmless.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void close_whenCalledTwice_releasesReaderOnce() throws IOException {
        final var f = createSmallFile("small.txt");

        final var reader = new OBJReader(f);
        assertTrue(reader.hasFile());

        reader.close();
        assertFalse(reader.hasFile());

        // closing again does nothing
        reader.close();
        assertFalse(reader.hasFile());
    }

    /**
     * Checks that a PLY file is loaded by a PLY loader, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined or the file cannot be read.
     * @throws LockedException       if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenPlyContent_returnsPlyReaderThatReadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("ply/pilarAscii.ply", "mesh.dat");

        try (final var reader = GeometryReader.create(f)) {
            assertInstanceOf(PLYReader.class, reader);
            assertEquals(GeometryFormat.PLY, reader.getGeometryFormat());
            assertTrue(reader.isReady());
            assertTrue(reader.read().hasNext());
        }
    }

    /**
     * Checks that each SfM format gets its loader.
     *
     * @param name   file name.
     * @param text   file content.
     * @param type   expected loader type.
     * @param format expected format.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @ParameterizedTest
    @MethodSource("sfmFiles")
    void create_whenSfmContent_returnsMatchingReader(final String name, final String text,
                                                     final Class<?> type, final GeometryFormat format)
            throws IOException, GeometryDataException {
        final var f = tempDir.resolve(name);
        Files.writeString(f, text, StandardCharsets.US_ASCII);

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(type, reader);
            assertEquals(format, reader.getGeometryFormat());
        }
    }

    /**
     * Checks that a directory with a COLMAP model gets a COLMAP loader.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenColmapDirectory_returnsColmapReader() throws IOException, GeometryDataException {
        Files.writeString(tempDir.resolve("cameras.txt"), "# cameras\n", StandardCharsets.US_ASCII);

        try (final var reader = GeometryReader.create(tempDir.toFile())) {
            assertInstanceOf(COLMAPReader.class, reader);
        }
    }

    /**
     * Checks that an ASCII STL file is loaded by an STL loader, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined or the file cannot be read.
     * @throws LockedException       if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenAsciiStlContent_returnsStlReaderThatReadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("stl/pitcher-ascii.stl", "mesh.obj");

        try (final var reader = GeometryReader.create(f)) {
            assertInstanceOf(STLReader.class, reader);
            assertEquals(GeometryFormat.STL, reader.getGeometryFormat());
            assertTrue(reader.read().hasNext());
        }
    }

    /**
     * Checks that a 3DS file is loaded by a 3DS loader, whatever its extension.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined or the file cannot be read.
     * @throws LockedException       if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenThreeDSContent_returnsThreeDSReader()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("3ds/assimp-RotatingCube.3DS", "mesh.dat");

        try (final var reader = GeometryReader.create(f)) {
            assertInstanceOf(ThreeDSReader.class, reader);
            assertEquals(GeometryFormat.THREE_DS, reader.getGeometryFormat());
            assertTrue(reader.read().hasNext());
        }
    }

    /**
     * Checks that each new format is loaded by its loader, whatever its extension.
     *
     * @param fixture fixture file.
     * @param format  expected format.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined or the file cannot be read.
     * @throws LockedException       if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @ParameterizedTest
    @CsvSource({"off/assimp-Cube.off,OFF", "vtk/vtk-sphere-binary.vtk,VTK", "vtk/vtk-sphere-ascii.vtp,VTK",
            "collada/assimp-cube_triangulate.dae,COLLADA", "dxf/assimp-PinkEggFromLW.dxf,DXF",
            "x3d/authored-cube.wrl,X3D",
            "x3d/authored-cube.x3d,X3D", "splat/spz-hornedlizard-150.spz,SPZ",
            "splat/spz-hornedlizard-150.splat,SPLAT"})
    void create_whenScientificContent_returnsReaderOfFormat(final String fixture, final GeometryFormat format)
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture(fixture, fixture.endsWith(".splat") ? "mesh.splat" : "mesh.dat");

        try (final var reader = GeometryReader.create(f)) {
            assertEquals(format, reader.getGeometryFormat());
            assertTrue(reader.read().hasNext());
        }
    }

    /**
     * Checks that a binary STL file is loaded by an STL loader, even without extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined or the file cannot be read.
     * @throws LockedException       if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenBinaryStlContentWithoutExtension_returnsStlReaderThatReadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("stl/pitcher-bin.stl", "mesh");

        try (final var reader = GeometryReader.create(f)) {
            assertInstanceOf(STLReader.class, reader);
            assertTrue(reader.read().hasNext());
        }
    }

    /**
     * Checks that a binary STL file with a {@code solid} header is loaded by an STL loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenBinaryStlWithSolidHeader_returnsStlReader() throws IOException, GeometryDataException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE];
        final var header = "solid tool".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, content, 0, header.length);
        final var f = tempDir.resolve("solid.bin");
        Files.write(f, content);

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(STLReader.class, reader);
        }
    }

    /**
     * Checks that an OBJ file is loaded by an OBJ loader, whatever its extension.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined or the file cannot be read.
     * @throws LockedException       if the loader is locked.
     * @throws NotReadyException if the loader is not ready.
     */
    @Test
    void create_whenObjContent_returnsObjReaderThatReadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = tempDir.resolve("mesh.ply");
        Files.writeString(f, OBJ_CONTENT);

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(OBJReader.class, reader);
            assertEquals(GeometryFormat.OBJ, reader.getGeometryFormat());
            assertTrue(reader.read().hasNext());
        }
    }

    /**
     * Checks that a binary file is read by a binary loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     * @throws LockedException       if the loader is locked.
     */
    @Test
    void create_whenBinaryContent_returnsBinaryReader() throws IOException, GeometryDataException, LockedException {
        final var f = tempDir.resolve("mesh.stl");
        Files.write(f, new byte[]{BINARY_VERSION, 1, 2, 3});

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(BinaryReader.class, reader);
            assertEquals(GeometryFormat.BINARY2, reader.getGeometryFormat());
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a binary v3 file is read by a binary loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenBinaryV3Content_returnsBinaryReader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.stl");
        Files.write(f, new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build());

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(BinaryReader.class, reader);
        }
    }

    /**
     * Checks that a JSON v2 file is read by a JSON loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenJsonContent_returnsJsonReader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.txt");
        Files.writeString(f, "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunks\":[]}");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(JsonReader.class, reader);
            assertEquals(GeometryFormat.JSON, reader.getGeometryFormat());
        }
    }

    /**
     * Checks that a glTF file is read by a glTF loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenGltfContent_returnsGltfReader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.txt");
        Files.writeString(f, "{\"asset\":{\"version\":\"2.0\"}}");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(GLTFReader.class, reader);
            assertEquals(GeometryFormat.GLTF, reader.getGeometryFormat());
        }
    }

    /**
     * Checks that a 3MF package is read by a 3MF loader.
     *
     * @throws Exception if the package cannot be written or the format cannot be determined.
     */
    @Test
    void create_whenThreeMFContent_returnsThreeMFReader() throws Exception {
        final var f = tempDir.resolve("mesh.dat").toFile();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var source = mock(GeometryReader.class);
        final var iterator = mock(DataChunkIterator.class);
        doReturn(true, false).when(iterator).hasNext();
        doReturn(chunk).when(iterator).next();
        doReturn(iterator).when(source).read();
        new ThreeMFWriter(source, f).write();

        try (final var reader = GeometryReader.create(f)) {
            assertInstanceOf(ThreeMFReader.class, reader);
            assertEquals(GeometryFormat.THREE_MF, reader.getGeometryFormat());
        }
    }

    /**
     * Checks that a USDA layer is read by a USDZ loader, and that the listener is kept.
     *
     * @throws Exception if the format cannot be determined.
     */
    @Test
    void create_whenUsdaContent_returnsUSDZReader() throws Exception {
        final var f = tempDir.resolve("mesh.dat").toFile();
        Files.writeString(f.toPath(), "#usda 1.0\n");
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = GeometryReader.create(f, listener)) {
            assertInstanceOf(USDZReader.class, reader);
            assertEquals(GeometryFormat.USDZ, reader.getGeometryFormat());
            assertSame(listener, reader.getListener());
        }
    }

    /**
     * Checks that a text point cloud is loaded by an {@link XYZReader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenNumericTable_returnsXyzReader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "1 2 3\n4 5 6\n7 8 9\n");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(XYZReader.class, reader);
        }
    }

    /**
     * Checks that a PCD file is loaded by a {@link PCDReader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenPcdContent_returnsPcdReader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "# .PCD v0.7 - Point Cloud Data file format\nVERSION 0.7\n");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(PCDReader.class, reader);
        }
    }

    /**
     * Checks that an E57 file is loaded by an {@link E57Reader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenE57Content_returnsE57Reader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "ASTM-E57 content");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(E57Reader.class, reader);
        }
    }

    /**
     * Checks that a LAS file is loaded by a {@link LASReader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenLasContent_returnsLasReader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "LASF content");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(LASReader.class, reader);
        }
    }

    /**
     * Checks that a LAZ file is detected as LAS and that loading it gives a clear error.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenLazFile_readFailsWithClearError() throws IOException, GeometryDataException {
        final var header = new byte[LAS_HEADER_SIZE];
        System.arraycopy("LASF".getBytes(StandardCharsets.US_ASCII), 0, header, 0, LAS_MAGIC_LENGTH);
        header[LAS_VERSION_MAJOR_OFFSET] = 1;
        header[LAS_VERSION_MINOR_OFFSET] = 2;
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putShort(LAS_HEADER_SIZE_OFFSET, (short) LAS_HEADER_SIZE);
        buffer.putInt(LAS_POINT_DATA_OFFSET, LAS_HEADER_SIZE);
        header[LAS_RECORD_FORMAT_OFFSET] = (byte) LAZ_RECORD_FORMAT;
        buffer.putShort(LAS_RECORD_LENGTH_OFFSET, (short) LAS_RECORD_LENGTH);
        for (var i = 0; i < LAS_AXES; i++) {
            buffer.putDouble(LAS_SCALE_OFFSET + i * Double.BYTES, LAS_SCALE);
        }
        final var f = tempDir.resolve("cloud.laz");
        Files.write(f, header);

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(LASReader.class, reader);
            final var e = assertThrows(GeometryDataException.class, reader::read);
            assertEquals(LASReader.LAZ_NOT_SUPPORTED, e.getMessage());
        }
    }

    /**
     * Checks that the extension is used, ignoring case, when content is not recognised.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenUnrecognisedContentAndMixedCaseExtension_usesExtension() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.PlY");
        Files.writeString(f, "not a mesh\n");

        try (final var reader = GeometryReader.create(f.toFile())) {
            assertInstanceOf(PLYReader.class, reader);
        }
    }

    /**
     * Checks that the provided listener is set on the created loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenListener_setsListener() throws IOException, GeometryDataException {
        final var f = createSmallFile("mesh.obj");
        final var listener = mock(GeometryReaderListener.class);

        try (final var reader = GeometryReader.create(f, listener)) {
            assertSame(listener, reader.getListener());
        }
    }

    /**
     * Checks that no listener is set when none is provided.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenNoListener_leavesListenerUnset() throws IOException, GeometryDataException {
        final var f = createSmallFile("mesh.obj");

        try (final var reader = GeometryReader.create(f)) {
            assertNull(reader.getListener());
        }
    }

    /**
     * Checks that a file of unknown format raises a loader exception.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void create_whenUnknownFormat_throwsGeometryDataException() throws IOException {
        final var f = createSmallFile("mesh.txt");

        assertThrows(GeometryDataException.class, () -> GeometryReader.create(f));
    }

    /**
     * Checks that a missing file raises an I/O exception.
     */
    @Test
    void create_whenMissingFile_throwsIOException() {
        final var f = tempDir.resolve("missing.obj").toFile();

        assertThrows(IOException.class, () -> GeometryReader.create(f));
    }

    /**
     * Checks the values of the named limits.
     */
    @Test
    void constants_whenRead_returnExpectedValues() {
        assertEquals(LIMIT_16_BIT, GeometryReader.MAX_VERTICES_16_BIT_INDICES);
        assertEquals(LIMIT_24_BIT, GeometryReader.MAX_VERTICES_24_BIT_INDICES);
        assertEquals(Integer.MAX_VALUE, GeometryReader.UNLIMITED_VERTICES);
        assertEquals(LIMIT_16_BIT, GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK);
        assertEquals(1, GeometryReader.MIN_MAX_VERTICES_IN_CHUNK);
        assertEquals(LIMIT_IN_ARRAYS, GeometryReader.MAX_VERTICES_IN_ARRAYS);
    }

    /**
     * Checks that OBJ, PLY and STL loaders use the default limit and that the binary loader is unlimited.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void getMaxVerticesInChunk_whenDefaultConstructor_returnsDefaultOfEachReader() throws IOException {
        try (final var obj = new OBJReader();
             final var ply = new PLYReader();
             final var stl = new STLReader();
             final var binary = new BinaryReader()) {
            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, obj.getMaxVerticesInChunk());
            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, ply.getMaxVerticesInChunk());
            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, stl.getMaxVerticesInChunk());
            assertEquals(GeometryReader.UNLIMITED_VERTICES, binary.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that constructors of the loaders with a limit keep it.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLimitProvided_keepsLimit() throws IOException {
        try (final var obj = new OBJReader(CUSTOM_LIMIT);
             final var ply = new PLYReader(CUSTOM_LIMIT);
             final var stl = new STLReader(CUSTOM_LIMIT)) {
            assertEquals(CUSTOM_LIMIT, obj.getMaxVerticesInChunk());
            assertEquals(CUSTOM_LIMIT, ply.getMaxVerticesInChunk());
            assertEquals(CUSTOM_LIMIT, stl.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that the constructors of the loaders reject a limit below the minimum.
     */
    @Test
    void constructor_whenLimitBelowMinimum_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new OBJReader(BELOW_MINIMUM_LIMIT));
        assertThrows(IllegalArgumentException.class, () -> new PLYReader(BELOW_MINIMUM_LIMIT));
        assertThrows(IllegalArgumentException.class, () -> new STLReader(BELOW_MINIMUM_LIMIT));
    }

    /**
     * Checks that the limit can be changed while unlocked.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setMaxVerticesInChunk_whenUnlocked_storesValue() throws IOException, LockedException {
        try (final var reader = new OBJReader()) {
            reader.setMaxVerticesInChunk(CUSTOM_LIMIT);

            assertEquals(CUSTOM_LIMIT, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a limit below the minimum is rejected and the previous value is kept.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenBelowMinimum_throwsIllegalArgumentException() throws IOException {
        try (final var reader = new OBJReader()) {
            assertThrows(IllegalArgumentException.class, () -> reader.setMaxVerticesInChunk(BELOW_MINIMUM_LIMIT));

            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that the limit cannot be changed while locked.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenLocked_throwsLockedException() throws IOException {
        try (final var reader = new OBJReader()) {
            reader.setLocked(true);

            assertThrows(LockedException.class, () -> reader.setMaxVerticesInChunk(CUSTOM_LIMIT));
            assertEquals(GeometryReader.DEFAULT_MAX_VERTICES_IN_CHUNK, reader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that the effective limit is the configured one when it fits in Java arrays.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void getEffectiveMaxVerticesInChunk_whenLimitFitsInArrays_returnsLimit() throws IOException, LockedException {
        try (final var reader = new OBJReader()) {
            reader.setMaxVerticesInChunk(CUSTOM_LIMIT);

            assertEquals(CUSTOM_LIMIT, reader.getEffectiveMaxVerticesInChunk());
        }
    }

    /**
     * Checks that the effective limit is capped by what Java arrays allow.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void getEffectiveMaxVerticesInChunk_whenUnlimited_returnsLimitOfArrays() throws IOException, LockedException {
        try (final var reader = new OBJReader()) {
            reader.setMaxVerticesInChunk(GeometryReader.UNLIMITED_VERTICES);

            assertEquals(LIMIT_IN_ARRAYS, reader.getEffectiveMaxVerticesInChunk());
        }
    }

    /**
     * Provides SfM file names, contents, loader types and formats.
     *
     * @return arguments of the tests.
     */
    private static Stream<Arguments> sfmFiles() {
        return Stream.of(
                Arguments.of("points3D.txt", "# points\n", COLMAPReader.class, GeometryFormat.COLMAP),
                Arguments.of("cameras.txt", "# cameras\n", COLMAPReader.class, GeometryFormat.COLMAP),
                Arguments.of("model.nvm", "NVM_V3\n0\n", NVMReader.class, GeometryFormat.NVM),
                Arguments.of("bundle.out", "# Bundle file v0.3\n0 0\n", BundlerReader.class,
                        GeometryFormat.BUNDLER),
                Arguments.of("sfm.dat", "{\"views\":[]}", MeshroomReader.class, GeometryFormat.MESHROOM),
                Arguments.of("cloud.txt", "1.0 2.0 3.0\n4.0 5.0 6.0\n", XYZReader.class, GeometryFormat.XYZ));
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
     * Creates a small file in the temporary folder.
     *
     * @param name name of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File createSmallFile(final String name) throws IOException {
        final var f = tempDir.resolve(name);
        Files.writeString(f, CONTENT);
        return f.toFile();
    }

    /**
     * Creates a (sparse) file whose size reaches the limit to keep files in memory.
     *
     * @param name name of the file.
     * @return created file.
     * @throws IOException if an I/O error occurs.
     */
    private File createLargeFile(final String name) throws IOException {
        final var f = tempDir.resolve(name).toFile();
        try (final var raf = new RandomAccessFile(f, "rw")) {
            raf.setLength(LARGE_FILE_SIZE);
        }
        return f;
    }
}
