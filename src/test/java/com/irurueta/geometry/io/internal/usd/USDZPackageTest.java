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
package com.irurueta.geometry.io.internal.usd;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link USDZPackage}.
 */
class USDZPackageTest {

    /**
     * Text of a layer.
     */
    private static final String LAYER = "#usda 1.0\n";

    /**
     * Name of the root layer of the packages of the tests of the range of the layer.
     */
    private static final String ROOT = "scene.usdc";

    /**
     * Content of that layer.
     */
    private static final byte[] ROOT_BYTES = "PXR-USDC and the rest of a layer".getBytes(StandardCharsets.US_ASCII);

    /**
     * Prefix of the names of the temporary copies of the layer.
     */
    private static final String TEMPORARY_PREFIX = "irurueta-json-usd-root-";

    /**
     * Position of the flags in a local header.
     */
    private static final int LOCAL_FLAGS = 6;

    /**
     * Position of the method in a local header.
     */
    private static final int LOCAL_METHOD = 8;

    /**
     * Position of the compressed size in a local header.
     */
    private static final int LOCAL_COMPRESSED_SIZE = 18;

    /**
     * Position of the size in a local header.
     */
    private static final int LOCAL_SIZE = 22;

    /**
     * Position of the name in a local header.
     */
    private static final int LOCAL_NAME = 30;

    /**
     * Signature of an entry of the central directory.
     */
    private static final byte[] CENTRAL_SIGNATURE = {'P', 'K', 1, 2};

    /**
     * Position of the size in an entry of the central directory.
     */
    private static final int CENTRAL_SIZE = 24;

    /**
     * Bit of the data descriptor in the flags, and code of the deflate method.
     */
    private static final int DEFLATE_CODE = 8;

    /**
     * First byte of a deflate block of a type that does not exist.
     */
    private static final byte INVALID_BLOCK = 7;

    /**
     * Folder for the files that tests create.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that packages are recognised by the signature and the name of their first entry.
     *
     * @throws Exception never happens.
     */
    @Test
    void isPackage_whenFirstEntryIsLayerOrNot_returnsExpectedResult() throws Exception {
        assertTrue(USDZPackage.isPackage(zip("a.usdz", "scene.usda", "textures/a.png")));
        assertTrue(USDZPackage.isPackage(zip("b.usdz", "scene.USDC")));
        assertTrue(USDZPackage.isPackage(zip("c.usdz", "scene.usd")));
        assertFalse(USDZPackage.isPackage(zip("d.usdz", "a.png", "scene.usda")));
        assertFalse(USDZPackage.isPackage(zip("e.usdz")));
        assertFalse(USDZPackage.isPackage(null));
        assertFalse(USDZPackage.isPackage(tempDir.resolve("missing.usdz").toFile()));
        final var text = tempDir.resolve("text.usdz");
        Files.writeString(text, LAYER);
        assertFalse(USDZPackage.isPackage(text.toFile()));
        assertFalse(USDZPackage.isZip(text.toFile()));
    }

    /**
     * Checks that a package that cannot be opened is rejected with a geometry data exception.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenNotAValidPackage_throwsGeometryDataException() throws Exception {
        final var damaged = tempDir.resolve("damaged.usdz");
        Files.write(damaged, new byte[]{'P', 'K', 3, 4, 0, 0, 0, 0});

        assertThrows(GeometryDataException.class, () -> new USDZPackage(zip("e.usdz")));
        assertThrows(GeometryDataException.class, () -> new USDZPackage(zip("d.usdz", "a.png")));
        assertThrows(GeometryDataException.class, () -> new USDZPackage(damaged.toFile()));
    }

    /**
     * Checks that the root layer and the files of the package are read.
     *
     * @throws Exception never happens.
     */
    @Test
    void open_whenEntriesExist_readsThem() throws Exception {
        try (var pkg = new USDZPackage(zip("a.usdz", "scene.usda", "textures/a.png"))) {
            assertEquals("scene.usda", pkg.getRootName());
            assertEquals(LAYER.length(), pkg.getRootSize());
            try (var root = pkg.openRoot()) {
                assertArrayEquals(LAYER.getBytes(StandardCharsets.UTF_8), root.readAllBytes());
            }
            assertTrue(pkg.has("textures/a.png"));
            assertTrue(pkg.has("./textures\\a.png"));
            assertFalse(pkg.has("textures/b.png"));
            assertFalse(pkg.has("textures"));
            try (var image = pkg.open("./textures/a.png")) {
                assertArrayEquals(LAYER.getBytes(StandardCharsets.UTF_8), image.readAllBytes());
            }
            assertThrows(IOException.class, () -> pkg.open("missing.png"));
        }
    }

    /**
     * Checks that asset paths are normalized.
     */
    @Test
    void normalize_whenPathHasCurrentFolderOrBackslashes_returnsCleanPath() {
        assertEquals("textures/a.png", USDZPackage.normalize("./textures//a.png"));
        assertEquals("a/b/c.png", USDZPackage.normalize("a\\b\\.\\c.png"));
        assertEquals("", USDZPackage.normalize("./"));
    }

    /**
     * The layer of a stored entry is a range of the package, which closing does not delete.
     *
     * @throws Exception never happens.
     */
    @Test
    void rootLayer_whenStored_isARangeOfThePackage() throws Exception {
        final var file = stored("a.usdz");

        try (var pkg = new USDZPackage(file)) {
            final var layer = pkg.rootLayer();
            try (layer) {
                assertFalse(layer.temporary());
                assertEquals(file.toPath(), layer.file());
                assertArrayEquals(ROOT_BYTES, bytesOf(layer));
            }
        }
        assertTrue(file.exists());
    }

    /**
     * The layer of a deflated entry is a temporary copy, which closing deletes.
     *
     * @throws Exception never happens.
     */
    @Test
    void rootLayer_whenDeflated_isACopyDeletedOnClose() throws Exception {
        final var file = deflated("a.usdz");

        try (var pkg = new USDZPackage(file)) {
            final Path copy;
            try (var layer = pkg.rootLayer()) {
                copy = layer.file();
                assertTrue(layer.temporary());
                assertArrayEquals(ROOT_BYTES, bytesOf(layer));
            }
            assertFalse(Files.exists(copy));
        }
    }

    /**
     * The layer of a stored entry whose local header does not agree with the directory is copied.
     *
     * @param position position of the local header that is changed.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(ints = {LOCAL_FLAGS, LOCAL_METHOD, LOCAL_COMPRESSED_SIZE, LOCAL_SIZE, LOCAL_NAME})
    void rootLayer_whenLocalHeaderDisagrees_isACopy(final int position) throws Exception {
        final var file = stored("a.usdz");
        final var bytes = Files.readAllBytes(file.toPath());
        bytes[position] ^= position == LOCAL_FLAGS || position == LOCAL_METHOD ? DEFLATE_CODE : 1;
        Files.write(file.toPath(), bytes);

        try (var pkg = new USDZPackage(file); var layer = pkg.rootLayer()) {
            assertTrue(layer.temporary());
            assertArrayEquals(ROOT_BYTES, bytesOf(layer));
        }
    }

    /**
     * A deflated entry whose data is corrupt fails and leaves no temporary file.
     *
     * @throws Exception never happens.
     */
    @Test
    void rootLayer_whenCorruptData_throwsAndDeletesTheCopy() throws Exception {
        final var file = deflated("a.usdz");
        final var bytes = Files.readAllBytes(file.toPath());
        // the first byte of the data is the header of the first deflate block, and type 3 does not exist
        bytes[LOCAL_NAME + ROOT.length()] = INVALID_BLOCK;
        Files.write(file.toPath(), bytes);
        final var before = temporaryFiles();

        try (var pkg = new USDZPackage(file)) {
            assertThrows(GeometryDataException.class, pkg::rootLayer);
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * An entry whose data does not have the declared size fails and leaves no temporary file.
     *
     * @param difference what is added to the declared size.
     * @throws Exception never happens.
     */
    @ParameterizedTest
    @ValueSource(ints = {-1, 1})
    void rootLayer_whenWrongDeclaredSize_throwsAndDeletesTheCopy(final int difference) throws Exception {
        final var file = deflated("a.usdz");
        final var bytes = Files.readAllBytes(file.toPath());
        var central = 0;
        while (!Arrays.equals(bytes, central, central + CENTRAL_SIGNATURE.length, CENTRAL_SIGNATURE, 0,
                CENTRAL_SIGNATURE.length)) {
            central++;
        }
        bytes[central + CENTRAL_SIZE] += (byte) difference;
        Files.write(file.toPath(), bytes);
        final var before = temporaryFiles();

        try (var pkg = new USDZPackage(file)) {
            assertThrows(GeometryDataException.class, pkg::rootLayer);
        }
        assertEquals(before, temporaryFiles());
    }

    /**
     * Writes a ZIP file whose entries have the text of a layer.
     *
     * @param name    name of the file.
     * @param entries names of the entries, in order. Directories end in a slash.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File zip(final String name, final String... entries) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            if (entries.length == 0) {
                out.setComment("empty");
            }
            for (final var entry : entries) {
                out.putNextEntry(new ZipEntry(entry));
                out.write(LAYER.getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return file;
    }

    /**
     * Writes a package with a stored root layer.
     *
     * @param name name of the file.
     * @return the file.
     * @throws IOException if it cannot be written.
     */
    private File stored(final String name) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        final var crc = new CRC32();
        crc.update(ROOT_BYTES);
        final var entry = new ZipEntry(ROOT);
        entry.setMethod(ZipEntry.STORED);
        entry.setSize(ROOT_BYTES.length);
        entry.setCrc(crc.getValue());
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            out.putNextEntry(entry);
            out.write(ROOT_BYTES);
            out.closeEntry();
        }
        return file;
    }

    /**
     * Writes a package with a deflated root layer.
     *
     * @param name name of the file.
     * @return the file.
     * @throws IOException if it cannot be written.
     */
    private File deflated(final String name) throws IOException {
        final var file = tempDir.resolve(name).toFile();
        try (var out = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            out.putNextEntry(new ZipEntry(ROOT));
            out.write(ROOT_BYTES);
            out.closeEntry();
        }
        return file;
    }

    /**
     * Reads the bytes of a range.
     *
     * @param layer range.
     * @return its bytes.
     * @throws IOException if the file cannot be read.
     */
    private static byte[] bytesOf(final USDZPackage.Layer layer) throws IOException {
        final var all = Files.readAllBytes(layer.file());
        return Arrays.copyOfRange(all, (int) layer.offset(), (int) (layer.offset() + layer.length()));
    }

    /**
     * Lists the temporary copies of layers.
     *
     * @return their names, sorted.
     * @throws IOException if the folder cannot be listed.
     */
    private static List<String> temporaryFiles() throws IOException {
        try (var files = Files.list(Path.of(System.getProperty("java.io.tmpdir")))) {
            return files.map(path -> path.getFileName().toString())
                    .filter(name -> name.startsWith(TEMPORARY_PREFIX)).sorted().toList();
        }
    }
}
