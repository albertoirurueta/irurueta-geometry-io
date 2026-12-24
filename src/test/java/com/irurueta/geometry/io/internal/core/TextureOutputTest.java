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

import com.irurueta.geometry.io.OBJReader;
import com.irurueta.geometry.io.Texture;
import com.irurueta.geometry.io.ThreeDSReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Locale;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Tests {@link TextureOutput}.
 */
class TextureOutputTest {

    /**
     * Texture id used by the tests.
     */
    private static final int ID = 7;

    /**
     * Another texture id.
     */
    private static final int OTHER_ID = 8;

    /**
     * Third texture id.
     */
    private static final int THIRD_ID = 5;

    /**
     * Fourth texture id.
     */
    private static final int FOURTH_ID = 9;

    /**
     * Number of files (two images and the source) when both case variants coexist.
     */
    private static final int FILES_WITH_TWO_CASES = 3;

    /**
     * Content of a fake image.
     */
    private static final byte[] CONTENT = {1, 2, 3};

    /**
     * Content of another fake image.
     */
    private static final byte[] OTHER_CONTENT = {4, 5, 6, 7};

    /**
     * Header of a PNG image.
     */
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 1};

    /**
     * Header of a JPEG image.
     */
    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 0};

    /**
     * Header of a GIF image.
     */
    private static final byte[] GIF = {'G', 'I', 'F', '8', '9'};

    /**
     * Header of a BMP image.
     */
    private static final byte[] BMP = {'B', 'M', 0, 0};

    /**
     * Number of textures written by a test.
     */
    private static final int THREE_TEXTURES = 3;

    /**
     * Name of a texture.
     */
    private static final String WOOD = "wood.png";

    /**
     * Verifies that only the last part of the name is used, with both separators.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenNameHasFolders_usesLastPart(@TempDir final File dir) throws IOException {
        final var image = write(new File(dir, "src"), "a.bin", CONTENT);
        final var out = new File(dir, "out");
        assertTrue(out.mkdir());
        final var output = new TextureOutput(out);

        assertEquals("secret.png", output.register(new Texture("../secret.png", 1), image));
        assertEquals("a.png", output.register(new Texture("C:\\textures\\a.png", 2), image));
        assertEquals("b.png", output.register(new Texture("x/y/b.png", ID), image));

        assertEquals(THREE_TEXTURES, out.list().length);
        assertFalse(new File(dir, "secret.png").exists());
    }

    /**
     * Verifies that names given to a supplier get the extension of the contents, in lower case, when it is requested.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenImageExtensionsAndSupplier_usesExtensionOfContents(@TempDir final File dir) throws IOException {
        final var png = write(dir, "a.bin", PNG);
        final var jpeg = write(dir, "b.bin", JPEG);
        final var unknown = write(dir, "c.bin", CONTENT);
        final var output = new TextureOutput(name -> new ByteArrayOutputStream());
        output.useImageExtensions();

        var id = 0;
        assertEquals("a.png", output.register(new Texture("a.PNG", id++), png));
        assertEquals("a_1.png", output.register(new Texture("a", id++), png));
        assertEquals("photo.tga.png", output.register(new Texture("photo.tga", id++), png));
        assertEquals("b.jpg", output.register(new Texture("b.png", id++), jpeg));
        assertEquals("c.jpeg", output.register(new Texture("c.JPEG", id++), jpeg));
        assertEquals("d.jpg", output.register(new Texture("d.jpg", id++), jpeg));
        assertEquals("e.dat", output.register(new Texture("e.dat", id++), unknown));
        assertEquals("texture_7.png", output.register(new Texture(id), png));
    }

    /**
     * Verifies that an image that is already in the folder is not renamed when only the case of its extension differs.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenImageExtensionsAndFolder_keepsCaseOfExtension(@TempDir final File dir) throws IOException {
        final var image = write(dir, "a.PNG", PNG);
        final var output = new TextureOutput(dir);
        output.useImageExtensions();

        assertEquals("a.PNG", output.register(new Texture("a.PNG", 1), image));
        assertEquals("b.png", output.register(new Texture("b", 2), image));
    }

    /**
     * Verifies that control characters are replaced.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenNameHasControlCharacters_replacesThem(@TempDir final File dir) throws IOException {
        final var image = write(dir, "a.bin", CONTENT);
        final var output = new TextureOutput(new File(dir, "o"));
        assertTrue(new File(dir, "o").mkdir());

        assertEquals("a_b.png", output.register(new Texture("a\nb.png", 1), image));
    }

    /**
     * Verifies the name of a texture without file name for each image type.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenNoFileName_usesIdAndDetectedExtension(@TempDir final File dir) throws IOException {
        final var out = new File(dir, "o");
        assertTrue(out.mkdir());
        final var output = new TextureOutput(out);
        final var bytes = new byte[][]{PNG, JPEG, GIF, BMP, CONTENT};
        final var extensions = new String[]{".png", ".jpg", ".gif", ".bmp", ""};

        for (var i = 0; i < bytes.length; i++) {
            final var image = write(dir, "i" + i, bytes[i]);
            assertEquals("texture_" + i + extensions[i], output.register(new Texture(i), image));
        }
        assertTrue(new File(out, "texture_0.png").isFile());
    }

    /**
     * Verifies that a dot name is treated as no name, and that a missing image file fails to be copied.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenNameIsDotsOrImageMissing_usesIdOrFails(@TempDir final File dir) throws IOException {
        final var image = write(dir, "a.png", PNG);
        final var out = new File(dir, "o");
        assertTrue(out.mkdir());
        final var output = new TextureOutput(out);

        assertEquals("texture_1.png", output.register(new Texture("..", 1), image));
        assertThrows(IOException.class, () -> output.register(new Texture(2), new File(dir, "missing")));
        assertNull(output.nameOf(new Texture(ID)));
    }

    /**
     * Verifies that equal original names share one output and different ones with the same last part get a suffix.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenEqualAndSimilarNames_sharesOrSuffixes(@TempDir final File dir) throws IOException {
        final var first = write(dir, "first.bin", CONTENT);
        final var second = write(dir, "second.bin", OTHER_CONTENT);
        final var out = new File(dir, "o");
        assertTrue(out.mkdir());
        final var output = new TextureOutput(out);

        assertEquals(WOOD, output.register(new Texture("a/wood.png", 1), first));
        assertEquals(WOOD, output.register(new Texture("a/wood.png", 2), second));
        assertEquals("wood_1.png", output.register(new Texture("b/wood.png", ID), second));
        assertEquals("wood_2.png", output.register(new Texture("c\\wood.png", OTHER_ID), second));

        assertArrayEquals(CONTENT, Files.readAllBytes(new File(out, WOOD).toPath()));
        assertArrayEquals(OTHER_CONTENT, Files.readAllBytes(new File(out, "wood_1.png").toPath()));
        assertEquals("wood_1.png", output.nameOf(new Texture("b/wood.png", FOURTH_ID)));
    }

    /**
     * Verifies that the image of the source mesh is not copied onto itself.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenSourceAndTargetAreTheSameFile_copiesNothing(@TempDir final File dir) throws IOException {
        final var image = write(dir, WOOD, CONTENT);
        final var output = new TextureOutput(dir);

        assertEquals(WOOD, output.register(new Texture(WOOD, 1), image));

        output.deleteUnused(Set.of());
        assertTrue(image.exists());
        assertArrayEquals(CONTENT, Files.readAllBytes(image.toPath()));
    }

    /**
     * Verifies that an existing file with other contents is not overwritten.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenTargetExistsWithOtherContents_addsSuffix(@TempDir final File dir) throws IOException {
        final var other = write(new File(dir, "elsewhere"), WOOD, OTHER_CONTENT);
        final var existing = write(dir, WOOD, CONTENT);
        final var output = new TextureOutput(dir);

        assertEquals("wood_1.png", output.register(new Texture("textures/wood.png", 1), other));

        assertArrayEquals(CONTENT, Files.readAllBytes(existing.toPath()));
        assertArrayEquals(OTHER_CONTENT, Files.readAllBytes(new File(dir, "wood_1.png").toPath()));
    }

    /**
     * Verifies that an existing file with the same contents is reused, and that it is not deleted when it is unused.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenTargetExistsWithSameContents_reusesAndNeverDeletesIt(@TempDir final File dir)
            throws IOException {
        final var image = write(new File(dir, "elsewhere"), WOOD, CONTENT);
        final var existing = write(new File(dir, "o"), WOOD, CONTENT);
        final var output = new TextureOutput(new File(dir, "o"));

        assertEquals(WOOD, output.register(new Texture(WOOD, 1), image));
        output.deleteUnused(Set.of());

        assertArrayEquals(CONTENT, Files.readAllBytes(existing.toPath()));
    }

    /**
     * Verifies that names that only differ in case get a suffix, because some file systems ignore case.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenNamesDifferOnlyInCase_addsSuffix(@TempDir final File dir) throws IOException {
        final var first = write(dir, "first.bin", CONTENT);
        final var second = write(dir, "second.bin", OTHER_CONTENT);
        final var out = new File(dir, "o");
        assertTrue(out.mkdir());
        final var output = new TextureOutput(out);

        assertEquals("Wood.png", output.register(new Texture("a/Wood.png", 1), first));
        assertEquals("wood_1.png", output.register(new Texture("b/wood.png", 2), second));

        assertArrayEquals(CONTENT, Files.readAllBytes(new File(out, "Wood.png").toPath()));
        assertArrayEquals(OTHER_CONTENT, Files.readAllBytes(new File(out, "wood_1.png").toPath()));
    }

    /**
     * Verifies that a failed copy leaves no incomplete file.
     *
     * @param dir temporary folder.
     */
    @Test
    void register_whenCopyFails_leavesNoFile(@TempDir final File dir) {
        final var output = new TextureOutput(dir);

        assertThrows(IOException.class, () -> output.register(new Texture(WOOD, 1), new File(dir, "missing")));

        assertFalse(new File(dir, WOOD).exists());
    }

    /**
     * Verifies that a texture without image keeps its original name as a reference.
     *
     * @throws IOException never happens.
     */
    @Test
    void register_whenNoImage_keepsOriginalName() throws IOException {
        final var output = new TextureOutput(new File("unused"));

        assertEquals("dir/wood.png", output.register(new Texture("dir/wood.png", 1), null));
        assertEquals("dir/wood.png", output.nameOf(new Texture("dir/wood.png", 1)));
        assertEquals("dir/a_b.png", output.nameOf(new Texture("dir/a\nb.png", 1)));
        assertNull(output.nameOf(new Texture("dir/", 1)));
        assertNull(output.register(new Texture(OTHER_ID), null));
        assertNull(output.nameOf(new Texture(OTHER_ID)));
    }

    /**
     * Verifies that unused images created by the output are deleted and the rest are kept.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void deleteUnused_whenSomeImagesUnused_deletesOnlyThose(@TempDir final File dir) throws IOException {
        final var image = write(dir, "i.bin", CONTENT);
        final var out = new File(dir, "o");
        assertTrue(out.mkdir());
        final var preexisting = write(out, "other.png", CONTENT);
        final var output = new TextureOutput(out);
        output.register(new Texture("a.png", 1), image);
        output.register(new Texture("b.png", 2), image);

        output.deleteUnused(Set.of("a.png"));

        assertTrue(new File(out, "a.png").exists());
        assertFalse(new File(out, "b.png").exists());
        assertTrue(preexisting.exists());
    }

    /**
     * Verifies that images are written to the streams of the supplier, which are flushed and not closed.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void register_whenStreamMode_writesToSuppliedStreams(@TempDir final File dir) throws IOException {
        final var image = write(dir, "i.bin", CONTENT);
        final var streams = new HashMap<String, ByteArrayOutputStream>();
        final var output = new TextureOutput(name -> name.equals("skip.png") ? null
                : streams.computeIfAbsent(name, k -> new ByteArrayOutputStream()));

        assertEquals(WOOD, output.register(new Texture("x/wood.png", 1), image));
        assertEquals("skip.png", output.register(new Texture("skip.png", 2), image));
        output.deleteUnused(Set.of());

        assertArrayEquals(CONTENT, streams.get(WOOD).toByteArray());
        assertFalse(streams.containsKey("skip.png"));
    }

    /**
     * Verifies that an image inside the folder of the source is found, with both separators.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenInsideFolder_returnsImage(@TempDir final File dir) throws IOException {
        final var image = write(new File(dir, "tex"), WOOD, CONTENT);
        final var source = write(dir, "mesh.obj", "v 0 0 0\n".getBytes());

        try (var reader = new OBJReader(source)) {
            assertEquals(image.getCanonicalFile(),
                    TextureOutput.findImage(reader, source, new Texture("tex/wood.png", 1)).getCanonicalFile());
            assertEquals(image.getCanonicalFile(),
                    TextureOutput.findImage(reader, source, new Texture("tex\\wood.png", 1)).getCanonicalFile());
        }
    }

    /**
     * Verifies that images outside the folder, missing images and unnamed textures are not found.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenOutsideMissingOrUnnamed_returnsNull(@TempDir final File dir) throws IOException {
        final var folder = new File(dir, "mesh");
        final var source = write(folder, "mesh.obj", "v 0 0 0\n".getBytes());
        final var secret = write(dir, "secret.png", CONTENT);
        write(folder, "dir.png", CONTENT);

        try (var reader = new OBJReader(source)) {
            assertNull(TextureOutput.findImage(reader, source, new Texture("../secret.png", 1)));
            assertNull(TextureOutput.findImage(reader, source, new Texture(secret.getAbsolutePath(), 2)));
            assertNull(TextureOutput.findImage(reader, source, new Texture("C:\\textures\\a.png", ID)));
            assertNull(TextureOutput.findImage(reader, source, new Texture("missing.png", OTHER_ID)));
            assertNull(TextureOutput.findImage(reader, source, new Texture(ID)));
            assertNull(TextureOutput.findImage(null, null, new Texture("dir.png", THIRD_ID)));
        }
    }

    /**
     * Verifies that a 3DS source accepts the only file whose name differs in case.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenThreeDSAndOneCaseInsensitiveMatch_returnsImage(@TempDir final File dir) throws IOException {
        final var image = write(dir, WOOD, CONTENT);
        final var source = write(dir, "mesh.3ds", new byte[0]);

        try (var reader = new ThreeDSReader(source)) {
            final var found = TextureOutput.findImage(reader, source, new Texture(WOOD.toUpperCase(Locale.ROOT), 1));

            assertNotNull(found);
            assertTrue(Files.isSameFile(image.toPath(), found.toPath()));
        }
    }

    /**
     * Verifies that a 3DS source finds nothing when no file matches ignoring case.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenThreeDSAndNoMatch_returnsNull(@TempDir final File dir) throws IOException {
        write(dir, WOOD, CONTENT);
        final var source = write(dir, "mesh.3ds", new byte[0]);

        try (var reader = new ThreeDSReader(source)) {
            assertNull(TextureOutput.findImage(reader, source, new Texture("OTHER.PNG", 1)));
            assertNull(TextureOutput.findImage(reader, source, new Texture("TEX/WOOD.PNG", 1)));
        }
    }

    /**
     * Verifies that a 3DS source finds nothing when two files match ignoring case.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenThreeDSAndTwoMatches_returnsNull(@TempDir final File dir) throws IOException {
        write(dir, "Wood.png", CONTENT);
        write(dir, "wOOD.png", CONTENT);
        final var source = write(dir, "mesh.3ds", new byte[0]);
        // case-insensitive file systems cannot hold two names that differ only in case
        final var names = dir.list();
        assumeTrue(names != null && names.length == FILES_WITH_TWO_CASES);

        try (var reader = new ThreeDSReader(source)) {
            assertNull(TextureOutput.findImage(reader, source, new Texture("WOOD.PNG", 1)));
        }
    }

    /**
     * Verifies that a source that is not 3DS does not accept a name that differs in case.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenNotThreeDSAndOtherCase_returnsNullUnlessFileSystemIgnoresCase(@TempDir final File dir)
            throws IOException {
        write(dir, WOOD, CONTENT);
        final var source = write(dir, "mesh.obj", "v 0 0 0\n".getBytes());
        // on a case-insensitive file system the exact lookup itself finds the file
        assumeFalse(new File(dir, WOOD.toUpperCase(Locale.ROOT)).exists());

        try (var reader = new OBJReader(source)) {
            assertNull(TextureOutput.findImage(reader, source, new Texture(WOOD.toUpperCase(Locale.ROOT), 1)));
        }
    }

    /**
     * Verifies that a file given as an absolute path inside the folder is found.
     *
     * @param dir temporary folder.
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void findImage_whenAbsolutePathInsideFolder_returnsImage(@TempDir final File dir) throws IOException {
        final var image = write(dir, WOOD, CONTENT);
        final var source = write(dir, "mesh.obj", "v 0 0 0\n".getBytes());

        try (var reader = new OBJReader(source)) {
            assertEquals(image.getCanonicalFile(), TextureOutput.findImage(reader, source,
                    new Texture(image.getCanonicalPath(), 1)).getCanonicalFile());
        }
    }

    /**
     * Writes a file, creating its folder.
     *
     * @param folder folder of the file.
     * @param name   name of the file.
     * @param bytes  content.
     * @return the file.
     * @throws IOException if an I/O error occurs.
     */
    private static File write(final File folder, final String name, final byte[] bytes) throws IOException {
        Files.createDirectories(folder.toPath());
        final var file = new File(folder, name);
        Files.write(file.toPath(), bytes);
        return file;
    }
}
