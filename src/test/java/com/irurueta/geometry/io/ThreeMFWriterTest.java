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

import com.irurueta.geometry.io.internal.core.WriterHooks;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import com.irurueta.geometry.io.internal.threemf.ThreeMFFormat;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;
import javax.xml.stream.XMLStreamConstants;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.stubbing.Answer;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.withSettings;

/**
 * Unit tests for {@link ThreeMFWriter}.
 */
class ThreeMFWriterTest {

    /**
     * Name of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_OBJ = "M1112.obj";

    /**
     * Name of the material library of the OBJ file with materials and textures.
     */
    private static final String TEXTURED_MTL = "M1112.mtl";

    /**
     * Name of the JPEG image used by the OBJ file with materials and textures.
     */
    private static final String JPEG_IMAGE = "hierronegro.jpg";

    /**
     * Name of a BMP image.
     */
    private static final String BMP_IMAGE = "Svalbard.bmp";

    /**
     * Name of a binary STL file.
     */
    private static final String STL_FILE = "stl/booksBinary.stl";

    /**
     * Name of an ASCII PLY file.
     */
    private static final String PLY_FILE = "ply/booksAscii.ply";

    /**
     * Name of an OBJ file without materials.
     */
    private static final String PLAIN_OBJ = "obj/books.obj";

    /**
     * Side in pixels of generated images.
     */
    private static final int IMAGE_SIZE = 4;

    /**
     * Name of the model entry.
     */
    private static final String MODEL = "3D/3dmodel.model";

    /**
     * Name of the entry of the content types.
     */
    private static final String CONTENT_TYPES = "[Content_Types].xml";

    /**
     * Name of the entry of the root relationships.
     */
    private static final String ROOT_RELS = "_rels/.rels";

    /**
     * Name of the entry of the relationships of the model.
     */
    private static final String MODEL_RELS = "3D/_rels/3dmodel.model.rels";

    /**
     * Name of the object element.
     */
    private static final String OBJECT = "object";

    /**
     * Name of the image used by the second object of the package with two textures.
     */
    private static final String IMAGE_A = "a.png";

    /**
     * Name of the image used by the first object of the package with two textures.
     */
    private static final String IMAGE_B = "b.png";

    /**
     * Side in pixels of {@link #IMAGE_A}.
     */
    private static final int SMALL_IMAGE = 2;

    /**
     * Side in pixels of {@link #IMAGE_B}.
     */
    private static final int LARGE_IMAGE = 8;

    /**
     * Side in pixels of an image that is not in the package.
     */
    private static final int OTHER_IMAGE = 16;

    /**
     * Name of the first image of a package.
     */
    private static final String FIRST_PNG = "3D/Textures/image_0.png";

    /**
     * Number of entries of a package without images.
     */
    private static final int ENTRIES_WITHOUT_IMAGES = 3;

    /**
     * Size of the buffer used to read entries.
     */
    private static final int BUFFER = 8192;

    /**
     * Seed of the random generator that makes the mesh of the compression test.
     */
    private static final long SEED = 6543L;

    /**
     * Number of triangles of the mesh of the compression test, enough for the levels to give different sizes.
     */
    private static final int COMPRESSION_TRIANGLES = 2000;

    /**
     * Number of different values of a coordinate of the mesh of the compression test.
     */
    private static final int COORDINATE_STEPS = 1000;

    /**
     * Temporary folder of the test.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks the state of a new writer.
     *
     * @throws Exception never happens.
     */
    @Test
    void constructor_whenFileOrStream_hasDefaultState() throws Exception {
        final var reader = createReader(triangle(0.0f));
        final var listener = mock(GeometryWriterListener.class);
        final var file = tempDir.resolve("a.3mf").toFile();
        final var stream = new ByteArrayOutputStream();

        final var fileWriter = new ThreeMFWriter(reader, file);
        final var listenedFileWriter = new ThreeMFWriter(reader, file, listener);
        final var streamWriter = new ThreeMFWriter(reader, stream);
        final var listenedStreamWriter = new ThreeMFWriter(reader, stream, listener);

        assertEquals(file, fileWriter.getFile());
        assertEquals(ThreeMFUnit.MILLIMETER, ThreeMFWriter.DEFAULT_UNIT);
        assertEquals(ThreeMFWriter.DEFAULT_UNIT, fileWriter.getUnit());
        assertSame(listener, listenedFileWriter.getListener());
        assertSame(listener, listenedStreamWriter.getListener());
        assertNull(streamWriter.getFile());
        assertSame(stream, streamWriter.getStream());
        assertTrue(fileWriter.isReady());
        assertTrue(streamWriter.isReady());
        assertFalse(new ThreeMFWriter(reader, (File) null).isReady());
        assertFalse(new ThreeMFWriter(null, stream).isReady());
    }

    /**
     * Checks that the unit can be set.
     *
     * @throws Exception never happens.
     */
    @Test
    void setUnit_whenNotLocked_changesUnit() throws Exception {
        final var writer = new ThreeMFWriter(createReader(), new ByteArrayOutputStream());

        writer.setUnit(ThreeMFUnit.INCH);

        assertEquals(ThreeMFUnit.INCH, writer.getUnit());
    }

    /**
     * Checks that a null unit is rejected.
     */
    @Test
    void setUnit_whenNull_throwsIllegalArgumentException() {
        final var writer = new ThreeMFWriter(createReader(), new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.setUnit(null));
        assertEquals(ThreeMFWriter.DEFAULT_UNIT, writer.getUnit());
    }

    /**
     * Checks that the setter and write fail while writing.
     *
     * @throws Exception never happens.
     */
    @Test
    void setUnit_whenLocked_throwsLockedException() throws Exception {
        final var failures = new ArrayList<AssertionError>();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> {
            final var writer = (ThreeMFWriter) invocation.<GeometryWriter>getArgument(0);
            try {
                assertThrows(LockedException.class, () -> writer.setUnit(ThreeMFUnit.METER));
                assertThrows(LockedException.class, writer::write);
            } catch (final AssertionError e) {
                failures.add(e);
            }
            return null;
        }).when(listener).onChunkAvailable(any(), any());

        new ThreeMFWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream(), listener).write();

        verify(listener).onChunkAvailable(any(), any());
        assertTrue(failures.isEmpty(), failures::toString);
    }

    /**
     * Checks that a writer that is not ready cannot write.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() {
        assertThrows(NotReadyException.class, new ThreeMFWriter(createReader(), (File) null)::write);
    }

    /**
     * Checks the entries of a package, which are written in order with the model after the images.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTwoChunks_writesPackageWithAssembly() throws Exception {
        final var out = new ByteArrayOutputStream();

        new ThreeMFWriter(createReader(triangle(0.0f), triangle(1.0f)), out).write();
        final var entries = unzip(out.toByteArray());
        final var model = text(entries, MODEL);

        assertEquals(Arrays.asList(MODEL, ROOT_RELS, CONTENT_TYPES), new ArrayList<>(entries.keySet()));
        assertEquals(ENTRIES_WITHOUT_IMAGES, count(model, OBJECT));
        assertEquals(2, count(model, "component"));
        assertEquals(1, count(model, "item"));
        assertTrue(model.contains("unit=\"millimeter\""), model);
        assertTrue(text(entries, ROOT_RELS).contains(ThreeMFFormat.REL_TYPE_MODEL));
        assertTrue(text(entries, ROOT_RELS).contains("Target=\"/3D/3dmodel.model\""));
        assertTrue(text(entries, CONTENT_TYPES).contains(ThreeMFFormat.CONTENT_TYPE_MODEL));
        assertFalse(text(entries, CONTENT_TYPES).contains("image/"));
    }

    /**
     * Checks that the declared unit is written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenUnitIsSet_declaresUnit() throws Exception {
        for (final var unit : ThreeMFUnit.values()) {
            final var out = new ByteArrayOutputStream();
            final var writer = new ThreeMFWriter(createReader(triangle(0.0f)), out);
            writer.setUnit(unit);

            writer.write();

            assertTrue(text(unzip(out.toByteArray()), MODEL).contains("unit=\"" + unit.getFileName() + "\""),
                    unit.toString());
        }
    }

    /**
     * Checks that a mesh without chunks gives a valid package without objects.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMeshIsEmpty_writesModelWithoutObjects() throws Exception {
        final var out = new ByteArrayOutputStream();

        new ThreeMFWriter(createReader(), out).write();
        final var entries = unzip(out.toByteArray());

        assertEquals(0, count(text(entries, MODEL), OBJECT));
        assertEquals(ENTRIES_WITHOUT_IMAGES, entries.size());
    }

    /**
     * Checks that every source format is written as a package with objects, to a file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourcesAreOfEveryFormat_writesObjects() throws Exception {
        final var sources = new LinkedHashMap<String, File>();
        sources.put("ply", TestFiles.get(PLY_FILE));
        sources.put("obj", TestFiles.get(PLAIN_OBJ));
        sources.put("stl", TestFiles.get(STL_FILE));
        sources.put("binary", convertTextured(true));
        sources.put("json", convertTextured(false));
        sources.put("glb", texturedGlb());

        for (final var entry : sources.entrySet()) {
            final var file = tempDir.resolve(entry.getKey() + ".3mf").toFile();
            try (var reader = GeometryReader.create(entry.getValue())) {
                new ThreeMFWriter(reader, file).write();
            }

            final var entries = unzip(Files.readAllBytes(file.toPath()));
            assertTrue(count(text(entries, MODEL), OBJECT) > 0, entry.getKey());
            assertTrue(entries.containsKey(ROOT_RELS), entry.getKey());
        }
    }

    /**
     * Checks that a 3MF source with an image is written to every other format.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceIsThreeMF_writesEveryFormat() throws Exception {
        final var source = tempDir.resolve("source.3mf").toFile();
        try (var reader = GeometryReader.create(texturedGlb())) {
            new ThreeMFWriter(reader, source).write();
        }
        final var image = Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath());
        final var folder = Files.createDirectories(tempDir.resolve("targets"));

        final var ply = folder.resolve("t.ply").toFile();
        final var obj = folder.resolve("t.obj").toFile();
        final var stl = folder.resolve("t.stl").toFile();
        final var binary = folder.resolve("t.bin3").toFile();
        final var json = folder.resolve("t.json").toFile();
        final var gltf = folder.resolve("t.glb").toFile();
        try (var reader = new ThreeMFReader(source)) {
            new PLYWriter(reader, ply).write();
        }
        final var texture = folder.resolve("texture.jpeg").toFile();
        final var objListener = mock(GeometryWriterListener.class);
        doReturn(texture).when(objListener).onTextureReceived(any(), anyInt(), anyInt());
        try (var reader = new ThreeMFReader(source)) {
            new OBJWriter(reader, obj, objListener).write();
        }
        try (var reader = new ThreeMFReader(source)) {
            new STLWriter(reader, stl).write();
        }
        try (var reader = new ThreeMFReader(source)) {
            new BinaryWriter(reader, binary).write();
        }
        try (var reader = new ThreeMFReader(source);
             OutputStream out = Files.newOutputStream(json.toPath())) {
            new JsonWriter(reader, out).write();
        }
        try (var reader = new ThreeMFReader(source)) {
            new GLTFWriter(reader, gltf).write();
        }

        for (final var file : new File[]{ply, obj, stl, binary, json, gltf}) {
            assertTrue(file.length() > 0, file.getName());
            try (var reader = GeometryReader.create(file)) {
                assertTrue(reader.read().hasNext(), file.getName());
            }
        }
        assertArrayEquals(image, Files.readAllBytes(texture.toPath()));
        assertTrue(Files.readString(folder.resolve("t.mtl")).contains("map_Kd"));
        assertTrue(Files.readAllBytes(gltf.toPath()).length > image.length);
    }

    /**
     * Checks that the images of a 3MF source are copied next to an OBJ or PLY file without a listener, and that nothing
     * is reported as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenThreeMFToObjOrPlyWithoutListener_copiesImages() throws Exception {
        final var source = twoTexturesPackage();
        final var folder = Files.createDirectories(tempDir.resolve("copied"));
        final var obj = folder.resolve("t.obj").toFile();
        final var ply = folder.resolve("t.ply").toFile();

        try (var reader = new ThreeMFReader(source)) {
            final var writer = new OBJWriter(reader, obj);
            writer.write();
            assertTrue(writer.getLostFeatures().isEmpty(), writer.getLostFeatures()::toString);
        }
        final var library = Files.readString(folder.resolve("t.mtl"));
        assertTrue(library.contains("map_Kd a.png"), library);
        assertTrue(library.contains("map_Kd b.png"), library);
        assertArrayEquals(png(SMALL_IMAGE), Files.readAllBytes(folder.resolve(IMAGE_A)));
        assertArrayEquals(png(LARGE_IMAGE), Files.readAllBytes(folder.resolve(IMAGE_B)));
        Files.delete(folder.resolve(IMAGE_A));

        try (var reader = new ThreeMFReader(source)) {
            final var writer = new PLYWriter(reader, ply);
            writer.write();
            assertFalse(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
        assertArrayEquals(png(SMALL_IMAGE), Files.readAllBytes(folder.resolve(IMAGE_A)));
    }

    /**
     * Checks that the images of a 3MF source that cannot be stored are reported as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenThreeMFImagesHaveNowhereToGo_reportsTextures() throws Exception {
        final var source = twoTexturesPackage();

        for (final var copy : new boolean[]{true, false}) {
            try (var reader = new ThreeMFReader(source)) {
                final var writer = copy ? new OBJWriter(reader, new ByteArrayOutputStream())
                        : new OBJWriter(reader, tempDir.resolve("nocopy.obj").toFile());
                writer.setTextureCopyEnabled(copy);
                writer.write();
                assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
            }
        }
        try (var reader = new ThreeMFReader(source)) {
            final var writer = new BinaryWriter(reader, tempDir.resolve("t.bin3").toFile());
            writer.write();
            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
    }

    /**
     * Checks that the image inside a 3MF package is used, even if there is a file with the name of its part.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenFileOnDiskHasNameOfPart_usesImageOfPackage() throws Exception {
        final var source = twoTexturesPackage();
        final var folder = Files.createDirectories(tempDir.resolve("3D/Textures"));
        Files.write(folder.resolve(IMAGE_A), png(OTHER_IMAGE));
        final var out = new ByteArrayOutputStream();

        try (var reader = new ThreeMFReader(source)) {
            new ThreeMFWriter(reader, out).write();
        }

        assertArrayEquals(png(SMALL_IMAGE), unzip(out.toByteArray()).get(FIRST_PNG));
    }

    /**
     * Checks that each object keeps its own image when a 3MF source is written to the formats that match images by
     * identifier, although the objects use the images in reverse order of name.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenThreeMFToBinaryOrJson_keepsImageOfEachObject() throws Exception {
        final var source = twoTexturesPackage();
        final var binary = tempDir.resolve("ids.bin3").toFile();
        final var json = tempDir.resolve("ids.json").toFile();
        try (var reader = new ThreeMFReader(source)) {
            new BinaryWriter(reader, binary, storingListener()).write();
        }
        try (var reader = new ThreeMFReader(source); OutputStream out = Files.newOutputStream(json.toPath())) {
            new JsonWriter(reader, out, storingListener()).write();
        }

        final var expected = Map.of("usesB", LARGE_IMAGE, "usesA", SMALL_IMAGE);
        assertEquals(expected, imageWidths(source));
        assertEquals(expected, imageWidths(binary));
        assertEquals(expected, imageWidths(json));
    }

    /**
     * Checks that a 3MF source is written again to 3MF with equal data, with and without images.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceIsThreeMF_writesEqualPackage() throws Exception {
        final var inputs = new LinkedHashMap<String, File>();
        inputs.put("plain", TestFiles.get(PLY_FILE));
        inputs.put("textured", texturedGlb());

        for (final var entry : inputs.entrySet()) {
            final var first = tempDir.resolve(entry.getKey() + "-1.3mf").toFile();
            final var second = tempDir.resolve(entry.getKey() + "-2.3mf").toFile();
            try (var reader = GeometryReader.create(entry.getValue())) {
                new ThreeMFWriter(reader, first).write();
            }
            try (var reader = new ThreeMFReader(first)) {
                new ThreeMFWriter(reader, second).write();
            }

            final var expected = unzip(Files.readAllBytes(first.toPath()));
            final var actual = unzip(Files.readAllBytes(second.toPath()));
            assertEquals(expected.keySet(), actual.keySet(), entry.getKey());
            for (final var name : expected.keySet()) {
                assertArrayEquals(expected.get(name), actual.get(name), entry.getKey() + ":" + name);
            }
        }
    }

    /**
     * Checks that the images of binary, JSON and glTF sources are stored.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceEmbedsImages_storesImage() throws Exception {
        final var image = Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath());
        final var sources = new LinkedHashMap<String, File>();
        sources.put("binary", convertTextured(true));
        sources.put("json", convertTextured(false));
        sources.put("glb", texturedGlb());

        for (final var entry : sources.entrySet()) {
            final var out = new ByteArrayOutputStream();
            try (var reader = GeometryReader.create(entry.getValue())) {
                new ThreeMFWriter(reader, out).write();
            }

            final var entries = unzip(out.toByteArray());
            assertArrayEquals(image, entries.get("3D/Textures/image_0.jpeg"), entry.getKey());
        }
    }

    /**
     * Checks that an OBJ with a texture stores its JPEG before the model, with its relationship and content type.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenObjHasTextures_storesImageBeforeModel() throws Exception {
        final var obj = copyTexturedObj();
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            final var writer = new ThreeMFWriter(reader, out);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.MATERIALS));
        }
        final var entries = unzip(out.toByteArray());
        final var names = new ArrayList<>(entries.keySet());

        assertEquals("3D/Textures/image_0.jpeg", names.get(0));
        assertEquals(Arrays.asList(MODEL, MODEL_RELS, ROOT_RELS, CONTENT_TYPES), names.subList(1, names.size()));
        assertArrayEquals(Files.readAllBytes(TestFiles.get("obj/" + JPEG_IMAGE).toPath()),
                entries.get("3D/Textures/image_0.jpeg"));
        assertTrue(text(entries, MODEL).contains("texture2d"));
        assertTrue(text(entries, MODEL).contains("/3D/Textures/image_0.jpeg"));
        assertTrue(text(entries, MODEL_RELS).contains(ThreeMFFormat.REL_TYPE_TEXTURE));
        assertTrue(text(entries, MODEL_RELS).contains("Target=\"/3D/Textures/image_0.jpeg\""));
        assertTrue(text(entries, CONTENT_TYPES).contains("Extension=\"jpeg\""));
        assertFalse(text(entries, CONTENT_TYPES).contains("Extension=\"png\""));
    }

    /**
     * Checks that a PNG image is stored, and that an image used twice is stored once.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsPngAndUsedTwice_storesItOnce() throws Exception {
        final var obj = tempDir.resolve("png.obj");
        Files.writeString(tempDir.resolve("png.mtl"), "newmtl a\nKd 1 1 1\nmap_Kd tex.png\n"
                + "newmtl b\nKd 1 0 0\nmap_Kd tex.png\n");
        Files.writeString(obj, "mtllib png.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\n"
                + "usemtl a\nf 1/1 2/2 3/3\nusemtl b\nf 1/1 2/2 3/3\n");
        assertTrue(ImageIO.write(new BufferedImage(IMAGE_SIZE, IMAGE_SIZE, BufferedImage.TYPE_INT_ARGB), "png",
                tempDir.resolve("tex.png").toFile()));
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj.toFile())) {
            new ThreeMFWriter(reader, out).write();
        }
        final var entries = unzip(out.toByteArray());

        assertArrayEquals(Files.readAllBytes(tempDir.resolve("tex.png")), entries.get(FIRST_PNG));
        assertFalse(entries.containsKey("3D/Textures/image_1.png"));
        assertTrue(text(entries, CONTENT_TYPES).contains("Extension=\"png\""));
    }

    /**
     * Checks that an image that is neither PNG nor JPEG is reported as lost and not stored.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsBmp_losesTextures() throws Exception {
        final var obj = writeObj("bmp", BMP_IMAGE);
        Files.copy(TestFiles.get("obj/" + BMP_IMAGE).toPath(), tempDir.resolve(BMP_IMAGE));
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            final var writer = new ThreeMFWriter(reader, out);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
        final var entries = unzip(out.toByteArray());

        assertEquals(Arrays.asList(MODEL, ROOT_RELS, CONTENT_TYPES), new ArrayList<>(entries.keySet()));
    }

    /**
     * Checks that an image that does not exist is reported as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsMissing_losesTextures() throws Exception {
        final var obj = writeObj("missing", "none.png");
        final var out = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            final var writer = new ThreeMFWriter(reader, out);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }

        assertEquals(ENTRIES_WITHOUT_IMAGES, unzip(out.toByteArray()).size());
    }

    /**
     * Checks that strict mode fails when features are lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStrictAndFeaturesAreLost_throwsLostDataException() throws Exception {
        final var obj = copyTexturedObj();

        try (var reader = new OBJReader(obj)) {
            final var writer = new ThreeMFWriter(reader, new ByteArrayOutputStream());
            writer.setStrict(true);

            assertThrows(LostDataException.class, writer::write);
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks that a stream of the caller is flushed but not closed, and that it receives the same bytes as a file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStream_doesNotCloseStreamAndWritesSameAsFile() throws Exception {
        final var out = spy(new ByteArrayOutputStream());
        final var file = tempDir.resolve("same.3mf").toFile();
        final var reader = createReader(triangle(0.0f));

        new ThreeMFWriter(reader, out).write();
        new ThreeMFWriter(createReader(triangle(0.0f)), file).write();

        verify(out, never()).close();
        assertArrayEquals(Files.readAllBytes(file.toPath()), out.toByteArray());
    }

    /**
     * Checks that two writings of the same mesh give equal bytes.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenWrittenTwice_givesEqualBytes() throws Exception {
        final var obj = copyTexturedObj();
        final var first = new ByteArrayOutputStream();
        final var second = new ByteArrayOutputStream();

        try (var reader = new OBJReader(obj)) {
            new ThreeMFWriter(reader, first).write();
            new ThreeMFWriter(reader, second).write();
        }

        assertArrayEquals(first.toByteArray(), second.toByteArray());
    }

    /**
     * Checks that the model entry is compressed with the fastest level ({@link Deflater#BEST_SPEED}): its compressed
     * size is the one of the same bytes deflated with that level, and not the one of the default level.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenDefaultLevel_compressesModelWithBestSpeed() throws Exception {
        final var random = new Random(SEED);
        final var coordinates = new float[COMPRESSION_TRIANGLES * 9];
        final var indices = new int[COMPRESSION_TRIANGLES * 3];
        for (var i = 0; i < coordinates.length; i++) {
            coordinates[i] = random.nextInt(COORDINATE_STEPS) / 10.0f;
        }
        for (var i = 0; i < indices.length; i++) {
            indices[i] = i;
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coordinates);
        chunk.setIndicesData(indices);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var output = tempDir.resolve("level.3mf").toFile();

        new ThreeMFWriter(createReader(chunk), output).write();

        try (var zip = new ZipFile(output)) {
            final var entry = zip.getEntry(MODEL);
            final byte[] model;
            try (var input = zip.getInputStream(entry)) {
                model = input.readAllBytes();
            }
            final var bestSpeed = deflatedSize(model, Deflater.BEST_SPEED);
            final var defaultLevel = deflatedSize(model, Deflater.DEFAULT_COMPRESSION);

            assertNotEquals(bestSpeed, defaultLevel);
            assertEquals(bestSpeed, entry.getCompressedSize());
        }
    }

    /**
     * Checks that a failure unlocks the writer, deletes the output file and does not close the stream of the caller.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenReadingFails_unlocksDeletesFileAndKeepsStreamOpen() throws Exception {
        final var reader = mock(GeometryReader.class);
        doThrow(new GeometryDataException()).when(reader).read();
        final var file = tempDir.resolve("failed.3mf").toFile();
        final var fileWriter = new ThreeMFWriter(reader, file);
        final var out = spy(new ByteArrayOutputStream());
        final var streamWriter = new ThreeMFWriter(reader, out);

        assertThrows(GeometryDataException.class, fileWriter::write);
        assertThrows(GeometryDataException.class, streamWriter::write);

        assertFalse(fileWriter.isLocked());
        assertFalse(streamWriter.isLocked());
        assertFalse(file.exists());
        verify(out, never()).close();
    }

    /**
     * Checks that a failure while writing a chunk deletes the output file.
     *
     * @throws Exception never happens.
     */
    @Test
    void write_whenChunkIsInvalid_deletesFile() throws Exception {
        final var invalid = triangle(Float.NaN);
        final var file = tempDir.resolve("nan.3mf").toFile();
        final var writer = new ThreeMFWriter(createReader(triangle(0.0f), invalid), file);

        assertThrows(GeometryDataException.class, writer::write);

        assertFalse(file.exists());
        assertFalse(writer.isLocked());
    }

    /**
     * Checks that the writer never writes over the file read by the reader.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOutputIsTheSource_failsWithoutChangingIt() throws Exception {
        final var original = Files.readAllBytes(TestFiles.get(STL_FILE).toPath());
        final var source = tempDir.resolve("source.stl");
        Files.write(source, original);

        try (var reader = new STLReader(source.toFile())) {
            assertThrows(IOException.class, new ThreeMFWriter(reader, source.toFile())::write);
        }

        assertArrayEquals(original, Files.readAllBytes(source));
    }

    /**
     * Checks that the hook for embedded images creates a temporary file, which the writer deletes after writing.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void defaultReceivedTextureFile_whenWriting_isDeletedByWriter() throws Exception {
        final var writer = new ThreeMFWriter(createReader(), new ByteArrayOutputStream());

        final var file = writer.defaultReceivedTextureFile();
        assertTrue(file.exists());
        writer.write();

        assertFalse(file.exists());
    }

    /**
     * Checks that a texture file that does not exist, or that arrives when no package is open, is ignored.
     */
    @Test
    void processTextureFile_whenFileDoesNotExistOrNotWriting_isIgnored() {
        final var writer = new ThreeMFWriter(createReader(), new ByteArrayOutputStream());

        assertDoesNotThrow(() -> writer.processTextureFile(new Texture(1), tempDir.resolve("none.png").toFile()));
        assertDoesNotThrow(() -> writer.processTextureFile(new Texture(1), tempDir.toFile()));
    }

    /**
     * Checks that the hook of the material reader gives no reader when the library does not exist.
     *
     * @throws Exception never happens.
     */
    @Test
    void defaultMaterialReader_whenLibraryDoesNotExist_returnsNull() throws Exception {
        final var writer = new ThreeMFWriter(createReader(), new ByteArrayOutputStream());
        final var source = mock(OBJReader.class);
        final var path = tempDir.resolve("none.mtl").toAbsolutePath().toString();

        assertNull(writer.defaultMaterialReader(source, path));
    }

    /**
     * Checks that the hook of the textures finds nothing for a mock reader.
     */
    @Test
    void defaultTextureFile_whenReaderHasNoFile_returnsNull() {
        final var writer = new ThreeMFWriter(createReader(), new ByteArrayOutputStream());

        assertNull(writer.defaultTextureFile(new Texture(1)));
    }

    /**
     * Checks that a hook of temporary files returns null when the folder does not exist.
     */
    @Test
    void temporaryTexture_whenFolderDoesNotExist_returnsNull() {
        final var registry = new ArrayList<File>();

        assertNull(WriterHooks.temporaryTexture("tmp-", ".tmp", tempDir.resolve("none").toFile(), registry));
        assertTrue(registry.isEmpty());
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerTriangles() throws Exception {
        final var file = tempDir.resolve("simplified.3mf").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new ThreeMFWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new ThreeMFReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Reads the entries of a ZIP package, in order.
     *
     * @param data bytes of the package.
     * @return contents of the entries by name.
     * @throws IOException if the package cannot be read.
     */
    private static Map<String, byte[]> unzip(final byte[] data) throws IOException {
        final var result = new LinkedHashMap<String, byte[]>();
        try (var input = new ZipInputStream(new ByteArrayInputStream(data))) {
            var entry = input.getNextEntry();
            while (entry != null) {
                final var content = new ByteArrayOutputStream();
                final var block = new byte[BUFFER];
                int read;
                while ((read = input.read(block)) > 0) {
                    content.write(block, 0, read);
                }
                result.put(entry.getName(), content.toByteArray());
                entry = input.getNextEntry();
            }
        }
        return result;
    }

    /**
     * Gets the size of some bytes deflated as a ZIP entry (raw deflate) with a level.
     *
     * @param data  bytes to be compressed.
     * @param level compression level.
     * @return compressed size in bytes.
     */
    private static long deflatedSize(final byte[] data, final int level) {
        final var deflater = new Deflater(level, true);
        try {
            deflater.setInput(data);
            deflater.finish();
            final var block = new byte[BUFFER];
            var size = 0L;
            while (!deflater.finished()) {
                size += deflater.deflate(block);
            }
            return size;
        } finally {
            deflater.end();
        }
    }

    /**
     * Gets an entry as text.
     *
     * @param entries entries of a package.
     * @param name    name of the entry.
     * @return text of the entry.
     */
    private static String text(final Map<String, byte[]> entries, final String name) {
        return new String(entries.get(name), StandardCharsets.UTF_8);
    }

    /**
     * Counts the elements with a name in an XML document, which is parsed to prove that it is well formed.
     *
     * @param xml  document.
     * @param name local name of the element.
     * @return number of elements.
     * @throws Exception if the document is malformed.
     */
    private static int count(final String xml, final String name) throws Exception {
        final var reader = XmlReaders.newReader(new ByteArrayInputStream(
                xml.getBytes(StandardCharsets.UTF_8)));
        var result = 0;
        try {
            while (reader.hasNext()) {
                if (reader.next() == XMLStreamConstants.START_ELEMENT && name.equals(reader.getLocalName())) {
                    result++;
                }
            }
        } finally {
            reader.close();
        }
        return result;
    }

    /**
     * Writes an OBJ with a material that has a texture.
     *
     * @param name  name of the files.
     * @param image name of the image of the material.
     * @return OBJ file.
     * @throws IOException if the files cannot be written.
     */
    private File writeObj(final String name, final String image) throws IOException {
        Files.writeString(tempDir.resolve(name + ".mtl"), "newmtl m\nKd 1 1 1\nmap_Kd " + image + "\n");
        final var obj = tempDir.resolve(name + ".obj");
        Files.writeString(obj, "mtllib " + name + ".mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3\n");
        return obj.toFile();
    }

    /**
     * Copies the OBJ with materials and its library and image to a folder.
     *
     * @return copied OBJ file.
     * @throws IOException if the files cannot be copied.
     */
    private File copyTexturedObj() throws IOException {
        final var folder = Files.createDirectories(tempDir.resolve("textured"));
        Files.copy(TestFiles.get("obj/" + TEXTURED_MTL).toPath(), folder.resolve(TEXTURED_MTL),
                StandardCopyOption.REPLACE_EXISTING);
        Files.copy(TestFiles.get("obj/" + JPEG_IMAGE).toPath(), folder.resolve(JPEG_IMAGE),
                StandardCopyOption.REPLACE_EXISTING);
        return Files.copy(TestFiles.get("obj/" + TEXTURED_OBJ).toPath(), folder.resolve(TEXTURED_OBJ),
                StandardCopyOption.REPLACE_EXISTING).toFile();
    }

    /**
     * Creates a GLB from the OBJ with materials and textures.
     *
     * @return GLB file.
     * @throws Exception if writing fails.
     */
    private File texturedGlb() throws Exception {
        final var obj = copyTexturedObj();
        final var target = tempDir.resolve("textured.glb").toFile();
        try (var reader = new OBJReader(obj)) {
            new GLTFWriter(reader, target).write();
        }
        return target;
    }

    /**
     * Creates a 3MF package with two objects: the first one uses {@link #IMAGE_B} and the second one {@link #IMAGE_A}.
     *
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File twoTexturesPackage() throws IOException {
        final var file = tempDir.resolve("two.3mf").toFile();
        final var model = "<model xmlns=\"" + ThreeMFFormat.NS_CORE + "\" xmlns:m=\"" + ThreeMFFormat.NS_MATERIALS
                + "\"><resources>" + texture(1, IMAGE_B) + texture(3, IMAGE_A) + texturedObject(5, "usesB", 2)
                + texturedObject(6, "usesA", 4) + "</resources><build><item objectid=\"5\"/><item objectid=\"6\"/>"
                + "</build></model>";
        final var rels = "<Relationships xmlns=\"" + ThreeMFFormat.NS_RELATIONSHIPS + "\"><Relationship Target=\"/"
                + MODEL + "\" Id=\"rel0\" Type=\"" + ThreeMFFormat.REL_TYPE_MODEL + "\"/></Relationships>";
        try (var zip = new ZipOutputStream(Files.newOutputStream(file.toPath()))) {
            putEntry(zip, ROOT_RELS, rels.getBytes(StandardCharsets.UTF_8));
            putEntry(zip, MODEL, model.getBytes(StandardCharsets.UTF_8));
            putEntry(zip, ThreeMFFormat.TEXTURES_FOLDER + IMAGE_A, png(SMALL_IMAGE));
            putEntry(zip, ThreeMFFormat.TEXTURES_FOLDER + IMAGE_B, png(LARGE_IMAGE));
        }
        return file;
    }

    /**
     * Gets a texture and its group of coordinates, whose identifier is the next one.
     *
     * @param id   identifier of the texture.
     * @param name name of the image.
     * @return XML of the resources.
     */
    private static String texture(final int id, final String name) {
        return "<m:texture2d id=\"" + id + "\" path=\"/3D/Textures/" + name + "\" contenttype=\"image/png\"/>"
                + "<m:texture2dgroup id=\"" + (id + 1) + "\" texid=\"" + id + "\"><m:tex2coord u=\"0\" v=\"0\"/>"
                + "<m:tex2coord u=\"1\" v=\"0\"/><m:tex2coord u=\"0\" v=\"1\"/></m:texture2dgroup>";
    }

    /**
     * Gets an object with a textured triangle.
     *
     * @param id   identifier.
     * @param name name.
     * @param pid  identifier of the group of texture coordinates.
     * @return XML of the object.
     */
    private static String texturedObject(final int id, final String name, final int pid) {
        return "<object id=\"" + id + "\" name=\"" + name + "\" pid=\"" + pid + "\" pindex=\"0\"><mesh><vertices>"
                + "<vertex x=\"0\" y=\"0\" z=\"0\"/><vertex x=\"1\" y=\"0\" z=\"0\"/><vertex x=\"0\" y=\"1\" z=\"0\"/>"
                + "</vertices><triangles><triangle v1=\"0\" v2=\"1\" v3=\"2\" pid=\"" + pid
                + "\" p1=\"0\" p2=\"1\" p3=\"2\"/></triangles></mesh></object>";
    }

    /**
     * Writes an entry of a package.
     *
     * @param zip  package.
     * @param name name of the entry.
     * @param data bytes of the entry.
     * @throws IOException if the entry cannot be written.
     */
    private static void putEntry(final ZipOutputStream zip, final String name, final byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(data);
        zip.closeEntry();
    }

    /**
     * Encodes a black PNG image.
     *
     * @param side side in pixels.
     * @return bytes of the image.
     * @throws IOException if the image cannot be encoded.
     */
    private static byte[] png(final int side) throws IOException {
        final var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    /**
     * Creates a listener that stores each embedded image in a new file.
     *
     * @return listener.
     */
    private GeometryWriterListener storingListener() {
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> Files.createTempFile(tempDir, "image", ".png").toFile()).when(listener)
                .onTextureReceived(any(), anyInt(), anyInt());
        doAnswer(invocation -> invocation.getArgument(1)).when(listener)
                .onTextureDataAvailable(any(), any(), anyInt(), anyInt());
        return listener;
    }

    /**
     * Reads a file and matches the images that it delivers with the textures of its chunks by identifier.
     *
     * @param file 3MF, binary or JSON file.
     * @return width in pixels of the image of each chunk, by the name of the chunk.
     * @throws Exception if the file cannot be read.
     */
    private static Map<String, Integer> imageWidths(final File file) throws Exception {
        final var widths = new HashMap<Integer, Integer>();
        final var listener = mock(GeometryReaderListener.class, withSettings().extraInterfaces(
                ThreeMFReaderListener.class, BinaryReaderListener.class, JsonReaderListener.class));
        final Answer<File> store = invocation -> {
            widths.put(invocation.getArgument(1), invocation.getArgument(2));
            return null;
        };
        doAnswer(store).when((ThreeMFReaderListener) listener).onTextureReceived(any(ThreeMFReader.class), anyInt(),
                anyInt(), anyInt());
        doAnswer(store).when((BinaryReaderListener) listener).onTextureReceived(any(BinaryReader.class), anyInt(),
                anyInt(), anyInt());
        doAnswer(store).when((JsonReaderListener) listener).onTextureReceived(any(JsonReader.class), anyInt(),
                anyInt(), anyInt());

        final var result = new HashMap<String, Integer>();
        try (var reader = GeometryReader.create(file, listener)) {
            final var iterator = reader.read();
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                result.put(chunk.getName(), widths.get(chunk.getMaterial().getDiffuseTextureMap().getId()));
            }
        }
        return result;
    }

    /**
     * Converts the OBJ with materials to a binary or JSON file with embedded images.
     *
     * @param binary true to convert to binary, false to convert to JSON.
     * @return converted file.
     * @throws Exception if the conversion fails.
     */
    private File convertTextured(final boolean binary) throws Exception {
        final var obj = copyTexturedObj();
        final var target = tempDir.resolve("converted-" + binary + (binary ? ".bin3" : ".json")).toFile();
        final var listener = mock(GeometryWriterListener.class);
        doReturn(new File(obj.getParentFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), any());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return new File(obj.getParentFile(), JPEG_IMAGE);
        }).when(listener).onValidateTexture(any(), any());
        try (var reader = new OBJReader(obj)) {
            if (binary) {
                new BinaryWriter(reader, target, listener).write();
            } else {
                try (OutputStream out = Files.newOutputStream(target.toPath())) {
                    new JsonWriter(reader, out, listener).write();
                }
            }
        }
        return target;
    }

    /**
     * Creates a reader that returns chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     */
    private static GeometryReader createReader(final DataChunk... chunks) {
        final var reader = mock(GeometryReader.class);
        final var iterator = Arrays.asList(chunks).iterator();
        try {
            doReturn(new DataChunkIterator() {
                @Override
                public boolean hasNext() {
                    return iterator.hasNext();
                }

                @Override
                public DataChunk next() {
                    return iterator.next();
                }
            }).when(reader).read();
        } catch (final Exception e) {
            throw new IllegalStateException(e);
        }
        return reader;
    }

    /**
     * Creates a triangle chunk.
     *
     * @param dx displacement along X.
     * @return chunk with one triangle.
     */
    private static DataChunk triangle(final float dx) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(new float[]{dx, 0, 0, dx + 1, 0, 0, dx, 1, 0});
        chunk.setIndicesData(new int[]{0, 1, 2});
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        return chunk;
    }
}
