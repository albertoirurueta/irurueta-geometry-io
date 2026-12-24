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
 * Tests the shared behaviour of {@link GeometryLoader} using {@link OBJLoader} as the concrete implementation.
 */
class GeometryLoaderTest {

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

        try (final var loader = new OBJLoader(f)) {
            assertTrue(loader.hasFile());
            assertInstanceOf(MappedFileAccess.class, loader.fileAccess);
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

        try (final var loader = new OBJLoader(f)) {
            assertTrue(loader.hasFile());
            assertInstanceOf(MappedFileAccess.class, loader.fileAccess);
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

        try (final var loader = new OBJLoader(f, (GeometryLoaderListener) null)) {
            assertInstanceOf(MappedFileAccess.class, loader.fileAccess);
            assertNull(loader.getListener());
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

        try (final var loader = new OBJLoader(small, (GeometryLoaderListener) null)) {
            assertInstanceOf(MappedFileAccess.class, loader.fileAccess);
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
        try (final var loader = new OBJLoader()) {
            assertEquals(GeometryLoader.DEFAULT_FILE_SIZE_LIMIT_TO_KEEP_IN_MEMORY,
                    loader.getFileSizeLimitToKeepInMemory());

            loader.setFileSizeLimitToKeepInMemory(1L);

            assertEquals(1L, loader.getFileSizeLimitToKeepInMemory());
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
        try (final var loader = new OBJLoader()) {
            loader.setFileSizeLimitToKeepInMemory(1L);
            loader.setLocked(true);
            assertTrue(loader.isLocked());

            assertThrows(LockedException.class, () -> loader.setFileSizeLimitToKeepInMemory(2L));
            assertEquals(1L, loader.getFileSizeLimitToKeepInMemory());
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

        try (final var loader = new OBJLoader()) {
            assertFalse(loader.hasFile());

            loader.setFile(f);
            assertTrue(loader.hasFile());
            assertInstanceOf(MappedFileAccess.class, loader.fileAccess);

            // a limit of zero forces regular file access
            loader.setFileSizeLimitToKeepInMemory(0L);
            loader.setFile(f);
            assertInstanceOf(FileAccess.class, loader.fileAccess);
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

        try (final var loader = new OBJLoader()) {
            loader.setLocked(true);

            assertThrows(LockedException.class, () -> loader.setFile(f));
            assertFalse(loader.hasFile());
        }
    }

    /**
     * Checks that setting a listener while locked throws.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setListener_whenLocked_throwsLockedException() throws IOException {
        try (final var loader = new OBJLoader()) {
            loader.setLocked(true);

            assertThrows(LockedException.class, () -> loader.setListener(null));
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

        final var loader = new OBJLoader(f);
        assertTrue(loader.hasFile());

        loader.close();
        assertFalse(loader.hasFile());

        // closing again does nothing
        loader.close();
        assertFalse(loader.hasFile());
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
    void create_whenPlyContent_returnsPlyLoaderThatLoadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("ply/pilarAscii.ply", "mesh.dat");

        try (final var loader = GeometryLoader.create(f)) {
            assertInstanceOf(PLYLoader.class, loader);
            assertEquals(GeometryFormat.PLY, loader.getGeometryFormat());
            assertTrue(loader.isReady());
            assertTrue(loader.load().hasNext());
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
    void create_whenSfmContent_returnsMatchingLoader(final String name, final String text,
                                                     final Class<?> type, final GeometryFormat format)
            throws IOException, GeometryDataException {
        final var f = tempDir.resolve(name);
        Files.writeString(f, text, StandardCharsets.US_ASCII);

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(type, loader);
            assertEquals(format, loader.getGeometryFormat());
        }
    }

    /**
     * Checks that a directory with a COLMAP model gets a COLMAP loader.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenColmapDirectory_returnsColmapLoader() throws IOException, GeometryDataException {
        Files.writeString(tempDir.resolve("cameras.txt"), "# cameras\n", StandardCharsets.US_ASCII);

        try (final var loader = GeometryLoader.create(tempDir.toFile())) {
            assertInstanceOf(COLMAPLoader.class, loader);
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
    void create_whenAsciiStlContent_returnsStlLoaderThatLoadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("stl/pitcher-ascii.stl", "mesh.obj");

        try (final var loader = GeometryLoader.create(f)) {
            assertInstanceOf(STLLoader.class, loader);
            assertEquals(GeometryFormat.STL, loader.getGeometryFormat());
            assertTrue(loader.load().hasNext());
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
    void create_whenThreeDSContent_returnsThreeDSLoader()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("3ds/assimp-RotatingCube.3DS", "mesh.dat");

        try (final var loader = GeometryLoader.create(f)) {
            assertInstanceOf(ThreeDSLoader.class, loader);
            assertEquals(GeometryFormat.THREE_DS, loader.getGeometryFormat());
            assertTrue(loader.load().hasNext());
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
    void create_whenScientificContent_returnsLoaderOfFormat(final String fixture, final GeometryFormat format)
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture(fixture, fixture.endsWith(".splat") ? "mesh.splat" : "mesh.dat");

        try (final var loader = GeometryLoader.create(f)) {
            assertEquals(format, loader.getGeometryFormat());
            assertTrue(loader.load().hasNext());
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
    void create_whenBinaryStlContentWithoutExtension_returnsStlLoaderThatLoadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = copyFixture("stl/pitcher-bin.stl", "mesh");

        try (final var loader = GeometryLoader.create(f)) {
            assertInstanceOf(STLLoader.class, loader);
            assertTrue(loader.load().hasNext());
        }
    }

    /**
     * Checks that a binary STL file with a {@code solid} header is loaded by an STL loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenBinaryStlWithSolidHeader_returnsStlLoader() throws IOException, GeometryDataException {
        final var content = new byte[EMPTY_BINARY_STL_SIZE];
        final var header = "solid tool".getBytes(StandardCharsets.US_ASCII);
        System.arraycopy(header, 0, content, 0, header.length);
        final var f = tempDir.resolve("solid.bin");
        Files.write(f, content);

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(STLLoader.class, loader);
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
    void create_whenObjContent_returnsObjLoaderThatLoadsFile()
            throws IOException, GeometryDataException, LockedException, NotReadyException {
        final var f = tempDir.resolve("mesh.ply");
        Files.writeString(f, OBJ_CONTENT);

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(OBJLoader.class, loader);
            assertEquals(GeometryFormat.OBJ, loader.getGeometryFormat());
            assertTrue(loader.load().hasNext());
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
    void create_whenBinaryContent_returnsBinaryLoader() throws IOException, GeometryDataException, LockedException {
        final var f = tempDir.resolve("mesh.stl");
        Files.write(f, new byte[]{BINARY_VERSION, 1, 2, 3});

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(BinaryLoader.class, loader);
            assertEquals(GeometryFormat.BINARY2, loader.getGeometryFormat());
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that a binary v3 file is read by a binary loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenBinaryV3Content_returnsBinaryLoader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.stl");
        Files.write(f, new BinaryV3TestFileBuilder().addChunk(BinaryV3TestFileBuilder.Chunk.triangle()).build());

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(BinaryLoader.class, loader);
        }
    }

    /**
     * Checks that a JSON v2 file is read by a JSON loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenJsonContent_returnsJsonLoader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.txt");
        Files.writeString(f, "{\"format\":\"irurueta-geometry-io\",\"version\":2,\"chunks\":[]}");

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(JsonLoader.class, loader);
            assertEquals(GeometryFormat.JSON, loader.getGeometryFormat());
        }
    }

    /**
     * Checks that a glTF file is read by a glTF loader.
     *
     * @throws IOException if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenGltfContent_returnsGltfLoader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("mesh.txt");
        Files.writeString(f, "{\"asset\":{\"version\":\"2.0\"}}");

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(GLTFLoader.class, loader);
            assertEquals(GeometryFormat.GLTF, loader.getGeometryFormat());
        }
    }

    /**
     * Checks that a 3MF package is read by a 3MF loader.
     *
     * @throws Exception if the package cannot be written or the format cannot be determined.
     */
    @Test
    void create_whenThreeMFContent_returnsThreeMFLoader() throws Exception {
        final var f = tempDir.resolve("mesh.dat").toFile();
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 0, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var source = mock(GeometryLoader.class);
        final var iterator = mock(DataChunkIterator.class);
        doReturn(true, false).when(iterator).hasNext();
        doReturn(chunk).when(iterator).next();
        doReturn(iterator).when(source).load();
        new ThreeMFWriter(source, f).write();

        try (final var loader = GeometryLoader.create(f)) {
            assertInstanceOf(ThreeMFLoader.class, loader);
            assertEquals(GeometryFormat.THREE_MF, loader.getGeometryFormat());
        }
    }

    /**
     * Checks that a USDA layer is read by a USDZ loader, and that the listener is kept.
     *
     * @throws Exception if the format cannot be determined.
     */
    @Test
    void create_whenUsdaContent_returnsUSDZLoader() throws Exception {
        final var f = tempDir.resolve("mesh.dat").toFile();
        Files.writeString(f.toPath(), "#usda 1.0\n");
        final var listener = mock(GeometryLoaderListener.class);

        try (final var loader = GeometryLoader.create(f, listener)) {
            assertInstanceOf(USDZLoader.class, loader);
            assertEquals(GeometryFormat.USDZ, loader.getGeometryFormat());
            assertSame(listener, loader.getListener());
        }
    }

    /**
     * Checks that a text point cloud is loaded by an {@link XYZLoader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenNumericTable_returnsXyzLoader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "1 2 3\n4 5 6\n7 8 9\n");

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(XYZLoader.class, loader);
        }
    }

    /**
     * Checks that a PCD file is loaded by a {@link PCDLoader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenPcdContent_returnsPcdLoader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "# .PCD v0.7 - Point Cloud Data file format\nVERSION 0.7\n");

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(PCDLoader.class, loader);
        }
    }

    /**
     * Checks that an E57 file is loaded by an {@link E57Loader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenE57Content_returnsE57Loader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "ASTM-E57 content");

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(E57Loader.class, loader);
        }
    }

    /**
     * Checks that a LAS file is loaded by a {@link LASLoader}.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenLasContent_returnsLasLoader() throws IOException, GeometryDataException {
        final var f = tempDir.resolve("cloud.dat");
        Files.writeString(f, "LASF content");

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(LASLoader.class, loader);
        }
    }

    /**
     * Checks that a LAZ file is detected as LAS and that loading it gives a clear error.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the format cannot be determined.
     */
    @Test
    void create_whenLazFile_loadFailsWithClearError() throws IOException, GeometryDataException {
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

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(LASLoader.class, loader);
            final var e = assertThrows(GeometryDataException.class, loader::load);
            assertEquals(LASLoader.LAZ_NOT_SUPPORTED, e.getMessage());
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

        try (final var loader = GeometryLoader.create(f.toFile())) {
            assertInstanceOf(PLYLoader.class, loader);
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
        final var listener = mock(GeometryLoaderListener.class);

        try (final var loader = GeometryLoader.create(f, listener)) {
            assertSame(listener, loader.getListener());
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

        try (final var loader = GeometryLoader.create(f)) {
            assertNull(loader.getListener());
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

        assertThrows(GeometryDataException.class, () -> GeometryLoader.create(f));
    }

    /**
     * Checks that a missing file raises an I/O exception.
     */
    @Test
    void create_whenMissingFile_throwsIOException() {
        final var f = tempDir.resolve("missing.obj").toFile();

        assertThrows(IOException.class, () -> GeometryLoader.create(f));
    }

    /**
     * Checks the values of the named limits.
     */
    @Test
    void constants_whenRead_returnExpectedValues() {
        assertEquals(LIMIT_16_BIT, GeometryLoader.MAX_VERTICES_16_BIT_INDICES);
        assertEquals(LIMIT_24_BIT, GeometryLoader.MAX_VERTICES_24_BIT_INDICES);
        assertEquals(Integer.MAX_VALUE, GeometryLoader.UNLIMITED_VERTICES);
        assertEquals(LIMIT_16_BIT, GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK);
        assertEquals(1, GeometryLoader.MIN_MAX_VERTICES_IN_CHUNK);
        assertEquals(LIMIT_IN_ARRAYS, GeometryLoader.MAX_VERTICES_IN_ARRAYS);
    }

    /**
     * Checks that OBJ, PLY and STL loaders use the default limit and that the binary loader is unlimited.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void getMaxVerticesInChunk_whenDefaultConstructor_returnsDefaultOfEachLoader() throws IOException {
        try (final var obj = new OBJLoader();
             final var ply = new PLYLoader();
             final var stl = new STLLoader();
             final var binary = new BinaryLoader()) {
            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, obj.getMaxVerticesInChunk());
            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, ply.getMaxVerticesInChunk());
            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, stl.getMaxVerticesInChunk());
            assertEquals(GeometryLoader.UNLIMITED_VERTICES, binary.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that constructors of the loaders with a limit keep it.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenLimitProvided_keepsLimit() throws IOException {
        try (final var obj = new OBJLoader(CUSTOM_LIMIT);
             final var ply = new PLYLoader(CUSTOM_LIMIT);
             final var stl = new STLLoader(CUSTOM_LIMIT)) {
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
        assertThrows(IllegalArgumentException.class, () -> new OBJLoader(BELOW_MINIMUM_LIMIT));
        assertThrows(IllegalArgumentException.class, () -> new PLYLoader(BELOW_MINIMUM_LIMIT));
        assertThrows(IllegalArgumentException.class, () -> new STLLoader(BELOW_MINIMUM_LIMIT));
    }

    /**
     * Checks that the limit can be changed while unlocked.
     *
     * @throws IOException     if an I/O error occurs.
     * @throws LockedException if the loader is unexpectedly locked.
     */
    @Test
    void setMaxVerticesInChunk_whenUnlocked_storesValue() throws IOException, LockedException {
        try (final var loader = new OBJLoader()) {
            loader.setMaxVerticesInChunk(CUSTOM_LIMIT);

            assertEquals(CUSTOM_LIMIT, loader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a limit below the minimum is rejected and the previous value is kept.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenBelowMinimum_throwsIllegalArgumentException() throws IOException {
        try (final var loader = new OBJLoader()) {
            assertThrows(IllegalArgumentException.class, () -> loader.setMaxVerticesInChunk(BELOW_MINIMUM_LIMIT));

            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that the limit cannot be changed while locked.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void setMaxVerticesInChunk_whenLocked_throwsLockedException() throws IOException {
        try (final var loader = new OBJLoader()) {
            loader.setLocked(true);

            assertThrows(LockedException.class, () -> loader.setMaxVerticesInChunk(CUSTOM_LIMIT));
            assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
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
        try (final var loader = new OBJLoader()) {
            loader.setMaxVerticesInChunk(CUSTOM_LIMIT);

            assertEquals(CUSTOM_LIMIT, loader.getEffectiveMaxVerticesInChunk());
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
        try (final var loader = new OBJLoader()) {
            loader.setMaxVerticesInChunk(GeometryLoader.UNLIMITED_VERTICES);

            assertEquals(LIMIT_IN_ARRAYS, loader.getEffectiveMaxVerticesInChunk());
        }
    }

    /**
     * Provides SfM file names, contents, loader types and formats.
     *
     * @return arguments of the tests.
     */
    private static Stream<Arguments> sfmFiles() {
        return Stream.of(
                Arguments.of("points3D.txt", "# points\n", COLMAPLoader.class, GeometryFormat.COLMAP),
                Arguments.of("cameras.txt", "# cameras\n", COLMAPLoader.class, GeometryFormat.COLMAP),
                Arguments.of("model.nvm", "NVM_V3\n0\n", NVMLoader.class, GeometryFormat.NVM),
                Arguments.of("bundle.out", "# Bundle file v0.3\n0 0\n", BundlerLoader.class,
                        GeometryFormat.BUNDLER),
                Arguments.of("sfm.dat", "{\"views\":[]}", MeshroomLoader.class, GeometryFormat.MESHROOM),
                Arguments.of("cloud.txt", "1.0 2.0 3.0\n4.0 5.0 6.0\n", XYZLoader.class, GeometryFormat.XYZ));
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
