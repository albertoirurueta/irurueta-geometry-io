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
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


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
}
