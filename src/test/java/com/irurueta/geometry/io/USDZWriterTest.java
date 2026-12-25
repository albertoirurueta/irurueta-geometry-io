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

import com.irurueta.geometry.io.internal.usd.USDCTestReader;
import com.irurueta.geometry.io.internal.usd.USDZPackageWriter;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipFile;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link USDZWriter}.
 */
class USDZWriterTest {

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Tolerance to compare floats of a layer that has been copied.
     */
    private static final float COPY_DELTA = 1e-6f;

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
     * Header of a USDA layer.
     */
    private static final String USDA_HEADER = "#usda 1.0";

    /**
     * Magic of a USDC layer.
     */
    private static final String USDC_MAGIC = "PXR-USDC";

    /**
     * Prim of a mesh.
     */
    private static final String MESH_PRIM = "def Mesh";

    /**
     * Prim of the root.
     */
    private static final String ROOT_PRIM = "def Xform \"Root\"";

    /**
     * Alignment of the data of the files of a package.
     */
    private static final int ALIGNMENT = 64;

    /**
     * Size of the header of a local entry of a package.
     */
    private static final int LOCAL_HEADER_SIZE = 30;

    /**
     * Signature of a local entry of a package.
     */
    private static final int LOCAL_SIGNATURE = 0x04034b50;

    /**
     * Side in pixels of generated images.
     */
    private static final int IMAGE_SIZE = 4;

    /**
     * Value of meters per unit that is not the default.
     */
    private static final double MILLIMETERS = 0.001;

    /**
     * Width of points and lines that is not the default.
     */
    private static final float WIDE = 0.5f;

    /**
     * Number of files accepted by a package in the tests of the size limit.
     */
    private static final int MANY_FILES = 10;

    /**
     * Golden file of a triangle with normals, written as a plain USDC layer.
     */
    private static final String GOLDEN_TRIANGLE = "usd/usdz-triangle.usdc";

    /**
     * Golden file of a triangle with a textured material, written as a USDZ package with a USDC layer.
     */
    private static final String GOLDEN_MATERIAL = "usdz-material.usdz";

    /**
     * Golden file of points and lines, written as a plain USDC layer.
     */
    private static final String GOLDEN_POINTS_LINES = "usd/usdz-points-lines.usdc";

    /**
     * Image of 1x1 pixels used by the golden package, in Base64.
     */
    private static final String PNG_BASE64 = "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR42mM4"
            + "k2YMAANnAWb2f/FSAAAAAElFTkSuQmCC";

    /**
     * Alpha of the material and of the translucent colors.
     */
    private static final float HALF = 0.5f;

    /**
     * Temporary folder of the test, where the output files are written.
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
        final var file = tempDir.resolve("a.usdz").toFile();
        final var stream = new ByteArrayOutputStream();

        final var fileWriter = new USDZWriter(reader, file);
        final var listenedFileWriter = new USDZWriter(reader, file, listener);
        final var streamWriter = new USDZWriter(reader, stream);
        final var listenedStreamWriter = new USDZWriter(reader, stream, listener);

        assertEquals(file, fileWriter.getFile());
        assertSame(listener, listenedFileWriter.getListener());
        assertSame(listener, listenedStreamWriter.getListener());
        assertNull(streamWriter.getFile());
        assertSame(stream, streamWriter.getStream());
        assertTrue(fileWriter.isReady());
        assertTrue(streamWriter.isReady());
        assertFalse(new USDZWriter(reader, (File) null).isReady());
        assertFalse(new USDZWriter(null, stream).isReady());
        assertEquals(1.0, fileWriter.getMetersPerUnit());
        assertEquals(USDZWriter.DEFAULT_METERS_PER_UNIT, fileWriter.getMetersPerUnit());
        assertEquals(USDUpAxis.Y, fileWriter.getUpAxis());
        assertEquals(USDZWriter.DEFAULT_WIDTH, fileWriter.getWidth());
        assertNull(fileWriter.getTemporaryFolder());
    }

    /**
     * Checks the default encoding of every kind of output.
     *
     * @throws Exception never happens.
     */
    @Test
    void getLayerEncoding_whenNotSet_dependsOnFileName() throws Exception {
        final var reader = createReader();

        assertEquals(USDLayerEncoding.USDC, encodingOf(reader, "a.usdz"));
        assertEquals(USDLayerEncoding.USDA, encodingOf(reader, "a.usda"));
        assertEquals(USDLayerEncoding.USDA, encodingOf(reader, "A.USDA"));
        assertEquals(USDLayerEncoding.USDC, encodingOf(reader, "a.usdc"));
        assertEquals(USDLayerEncoding.USDC, encodingOf(reader, "a.usd"));
        assertEquals(USDLayerEncoding.USDC, encodingOf(reader, "a.bin"));
        assertEquals(USDLayerEncoding.USDC, new USDZWriter(reader, new ByteArrayOutputStream()).getLayerEncoding());
    }

    /**
     * Checks the default packaging of every kind of output.
     */
    @Test
    void isPackaged_whenNotSet_dependsOnFileName() {
        final var reader = createReader();

        assertTrue(packagedOf(reader, "a.usdz"));
        assertTrue(packagedOf(reader, "A.USDZ"));
        assertFalse(packagedOf(reader, "a.usda"));
        assertFalse(packagedOf(reader, "a.usdc"));
        assertFalse(packagedOf(reader, "a.usd"));
        assertTrue(packagedOf(reader, "a.bin"));
        assertTrue(new USDZWriter(reader, new ByteArrayOutputStream()).isPackaged());
    }

    /**
     * Checks that the encoding and the packaging can be set, and that the encoding can be reset.
     *
     * @throws Exception never happens.
     */
    @Test
    void setLayerEncoding_whenSetAndReset_changesEncoding() throws Exception {
        final var writer = new USDZWriter(createReader(), tempDir.resolve("a.usdz").toFile());

        writer.setLayerEncoding(USDLayerEncoding.USDA);
        writer.setPackaged(false);

        assertEquals(USDLayerEncoding.USDA, writer.getLayerEncoding());
        assertFalse(writer.isPackaged());

        writer.setLayerEncoding(null);

        assertEquals(USDLayerEncoding.USDC, writer.getLayerEncoding());
    }

    /**
     * Checks the setters of the metadata and the width.
     *
     * @throws Exception never happens.
     */
    @Test
    void setMetersPerUnit_whenValid_changesValue() throws Exception {
        final var writer = new USDZWriter(createReader(), new ByteArrayOutputStream());

        writer.setMetersPerUnit(MILLIMETERS);
        writer.setUpAxis(USDUpAxis.Z);
        writer.setWidth(WIDE);
        writer.setTemporaryFolder(tempDir.toFile());

        assertEquals(MILLIMETERS, writer.getMetersPerUnit());
        assertEquals(USDUpAxis.Z, writer.getUpAxis());
        assertEquals(WIDE, writer.getWidth());
        assertEquals(tempDir.toFile(), writer.getTemporaryFolder());
    }

    /**
     * Checks that invalid meters per unit are rejected.
     */
    @Test
    void setMetersPerUnit_whenNotPositiveAndFinite_throwsIllegalArgumentException() {
        final var writer = new USDZWriter(createReader(), new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.setMetersPerUnit(0.0));
        assertThrows(IllegalArgumentException.class, () -> writer.setMetersPerUnit(-1.0));
        assertThrows(IllegalArgumentException.class, () -> writer.setMetersPerUnit(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> writer.setMetersPerUnit(Double.POSITIVE_INFINITY));
        assertEquals(USDZWriter.DEFAULT_METERS_PER_UNIT, writer.getMetersPerUnit());
    }

    /**
     * Checks that an invalid width is rejected.
     */
    @Test
    void setWidth_whenNotPositiveAndFinite_throwsIllegalArgumentException() {
        final var writer = new USDZWriter(createReader(), new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(0.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(-1.0f));
        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(Float.NaN));
        assertThrows(IllegalArgumentException.class, () -> writer.setWidth(Float.POSITIVE_INFINITY));
        assertEquals(USDZWriter.DEFAULT_WIDTH, writer.getWidth());
    }

    /**
     * Checks that a null up axis is rejected.
     */
    @Test
    void setUpAxis_whenNull_throwsIllegalArgumentException() {
        final var writer = new USDZWriter(createReader(), new ByteArrayOutputStream());

        assertThrows(IllegalArgumentException.class, () -> writer.setUpAxis(null));
        assertEquals(USDUpAxis.Y, writer.getUpAxis());
    }

    /**
     * Checks that every setter and write fail while writing.
     *
     * @throws Exception never happens.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var failures = new ArrayList<AssertionError>();
        final var listener = mock(GeometryWriterListener.class);
        doAnswer(invocation -> {
            final var writer = (USDZWriter) invocation.<GeometryWriter>getArgument(0);
            try {
                assertThrows(LockedException.class, () -> writer.setLayerEncoding(USDLayerEncoding.USDA));
                assertThrows(LockedException.class, () -> writer.setPackaged(true));
                assertThrows(LockedException.class, () -> writer.setMetersPerUnit(1.0));
                assertThrows(LockedException.class, () -> writer.setUpAxis(USDUpAxis.Z));
                assertThrows(LockedException.class, () -> writer.setWidth(1.0f));
                assertThrows(LockedException.class, () -> writer.setTemporaryFolder(null));
                assertThrows(LockedException.class, writer::write);
            } catch (final AssertionError e) {
                failures.add(e);
            }
            return null;
        }).when(listener).onChunkAvailable(any(), any());

        new USDZWriter(createReader(triangle(0.0f)), new ByteArrayOutputStream(), listener).write();

        verify(listener).onChunkAvailable(any(), any());
        assertTrue(failures.isEmpty(), failures::toString);
    }

    /**
     * Checks that a writer that is not ready cannot write.
     */
    @Test
    void write_whenNotReady_throwsNotReadyException() {
        assertThrows(NotReadyException.class, new USDZWriter(createReader(), (File) null)::write);
    }

    /**
     * Checks that a PLY source is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPlySource_writesPackage() throws Exception {
        assertPackageOfSource(TestFiles.get(PLY_FILE));
    }

    /**
     * Checks that an OBJ source with textures is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenObjSourceWithTextures_writesPackageWithImage() throws Exception {
        final var obj = copyTexturedObj();
        final var file = output("textured.usdz");

        try (var reader = GeometryReader.create(obj)) {
            new USDZWriter(reader, file).write();
        }

        final var entries = unzip(file);
        assertEquals(Arrays.asList("textured.usdc", "textures/" + JPEG_IMAGE), new ArrayList<>(entries.keySet()));
        assertArrayEquals(Files.readAllBytes(obj.toPath().resolveSibling(JPEG_IMAGE)),
                entries.get("textures/" + JPEG_IMAGE));
        assertEquals(USDC_MAGIC, new String(entries.get("textured.usdc"), 0, USDC_MAGIC.length(),
                StandardCharsets.US_ASCII));
    }

    /**
     * Checks that an STL source is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStlSource_writesPackage() throws Exception {
        assertPackageOfSource(TestFiles.get(STL_FILE));
    }

    /**
     * Checks that a binary source is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenBinarySource_writesPackage() throws Exception {
        final var source = tempDir.resolve("source.bin3").toFile();
        try (var reader = GeometryReader.create(TestFiles.get(PLY_FILE))) {
            new BinaryWriter(reader, source).write();
        }

        assertPackageOfSource(source);
    }

    /**
     * Checks that a JSON source is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenJsonSource_writesPackage() throws Exception {
        final var source = tempDir.resolve("source.json").toFile();
        try (var reader = GeometryReader.create(TestFiles.get(PLY_FILE));
             OutputStream out = Files.newOutputStream(source.toPath())) {
            new JsonWriter(reader, out).write();
        }

        assertPackageOfSource(source);
    }

    /**
     * Checks that a glTF source is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenGltfSource_writesPackage() throws Exception {
        final var source = tempDir.resolve("source.glb").toFile();
        try (var reader = GeometryReader.create(TestFiles.get(PLY_FILE))) {
            new GLTFWriter(reader, source).write();
        }

        assertPackageOfSource(source);
    }

    /**
     * Checks that a 3MF source is written as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenThreeMfSource_writesPackage() throws Exception {
        final var source = tempDir.resolve("source.3mf").toFile();
        try (var reader = GeometryReader.create(TestFiles.get(PLY_FILE))) {
            new ThreeMFWriter(reader, source).write();
        }

        assertPackageOfSource(source);
    }

    /**
     * Checks that a USDA source is written to every other format with its geometry.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenUsdaSource_writesEveryFormatWithSameTriangles() throws Exception {
        final var source = output("source.usda");
        final var original = createReader(triangle(0.0f), triangle(2.0f));
        final var writer = new USDZWriter(original, source);
        writer.setLayerEncoding(USDLayerEncoding.USDA);
        writer.setPackaged(false);
        writer.write();

        for (final var extension : List.of("ply", "obj", "stl", "bin3", "json", "glb", "3mf")) {
            final var target = output("converted." + extension);
            try (var reader = new USDZReader(source)) {
                switch (extension) {
                    case "ply" -> new PLYWriter(reader, target).write();
                    case "obj" -> new OBJWriter(reader, target).write();
                    case "stl" -> new STLWriter(reader, target).write();
                    case "bin3" -> new BinaryWriter(reader, target).write();
                    case "json" -> {
                        try (OutputStream out = Files.newOutputStream(target.toPath())) {
                            new JsonWriter(reader, out).write();
                        }
                    }
                    case "glb" -> new GLTFWriter(reader, target).write();
                    default -> new ThreeMFWriter(reader, target).write();
                }
            }

            var triangles = 0;
            try (var reader = GeometryReader.create(target)) {
                final var iterator = reader.read();
                while (iterator.hasNext()) {
                    final var chunk = iterator.next();
                    triangles += chunk.isIndicesDataAvailable() ? chunk.getIndicesData().length / 3
                            : chunk.getVerticesCoordinatesData().length / 9;
                }
            }
            assertEquals(2, triangles, extension);
        }
    }

    /**
     * Checks that a USDA source is written as USDA with equal data, as a plain layer and as a package.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenUsdaSourceToUsda_writesEqualData() throws Exception {
        final var first = triangle(0.0f);
        first.setName("first");
        first.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        first.setTextureCoordinatesData(new float[]{0, 0, 1, 0, 0, 0.25f});
        final var second = triangle(2.0f);
        second.setColorComponents(RGBA_COMPONENTS);
        second.setFloatColorData(new float[]{1, 0, 0, 1, 0, 1, 0, 0.5f, 0, 0, 1, 0.25f});
        final var source = output("source.usda");
        final var original = new USDZWriter(createReader(first, second), source);
        original.setLayerEncoding(USDLayerEncoding.USDA);
        original.setPackaged(false);
        original.write();

        for (final var packaged : List.of(false, true)) {
            final var target = output(packaged ? "copy.usdz" : "copy.usda");
            try (var reader = new USDZReader(source)) {
                final var writer = new USDZWriter(reader, target);
                writer.setLayerEncoding(USDLayerEncoding.USDA);
                writer.setPackaged(packaged);
                writer.write();
            }

            try (var one = new USDZReader(source); var two = new USDZReader(target)) {
                final var expected = chunksOf(one);
                final var actual = chunksOf(two);

                assertEquals(expected.size(), actual.size());
                for (var i = 0; i < expected.size(); i++) {
                    assertArrayEquals(expected.get(i).getVerticesCoordinatesData(),
                            actual.get(i).getVerticesCoordinatesData(), COPY_DELTA);
                    assertArrayEquals(expected.get(i).getIndicesData(), actual.get(i).getIndicesData());
                    assertEquals(expected.get(i).isNameAvailable(), actual.get(i).isNameAvailable());
                    assertEquals(expected.get(i).isNormalsDataAvailable(), actual.get(i).isNormalsDataAvailable());
                    assertEquals(expected.get(i).isFloatColorDataAvailable(),
                            actual.get(i).isFloatColorDataAvailable());
                }
                assertArrayEquals(expected.get(0).getNormalsData(), actual.get(0).getNormalsData(), COPY_DELTA);
                assertArrayEquals(expected.get(0).getTextureCoordinatesData(),
                        actual.get(0).getTextureCoordinatesData(), COPY_DELTA);
                assertArrayEquals(expected.get(1).getFloatColorData(), actual.get(1).getFloatColorData(), COPY_DELTA);
                assertEquals("first", actual.get(0).getName());
            }
        }
    }

    /**
     * Checks that images embedded in a glTF source are written to the package, and that no temporary file stays.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSourceHasEmbeddedImages_writesImagesAndDeletesTemporaryFiles() throws Exception {
        final var obj = copyTexturedObj();
        final var glb = tempDir.resolve("textured.glb").toFile();
        try (var reader = GeometryReader.create(obj)) {
            new GLTFWriter(reader, glb).write();
        }
        final var file = output("embedded.usdz");
        final var temporary = temporaryFolder();

        try (var reader = GeometryReader.create(glb)) {
            final var writer = new USDZWriter(reader, file);
            writer.setTemporaryFolder(temporary);
            writer.write();
        }

        final var entries = unzip(file);
        assertEquals(2, entries.size());
        assertTrue(entries.keySet().stream().anyMatch(name -> name.startsWith("textures/")),
                entries.keySet()::toString);
        assertEquals(0, count(temporary));
    }

    /**
     * Checks the four combinations of encoding and packaging.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenEveryCombination_writesTheSamePrims() throws Exception {
        final var source = TestFiles.get(PLY_FILE);
        final var packagedUsdc = write(source, "pc.usdz", USDLayerEncoding.USDC, true);
        final var packagedUsda = write(source, "pa.usdz", USDLayerEncoding.USDA, true);
        final var plainUsdc = write(source, "c.usdc", USDLayerEncoding.USDC, false);
        final var plainUsda = write(source, "a.usda", USDLayerEncoding.USDA, false);

        final var usdcInPackage = unzip(packagedUsdc).get("pc.usdc");
        final var usdaInPackage = unzip(packagedUsda).get("pa.usda");

        assertArrayEquals(Files.readAllBytes(plainUsdc.toPath()), usdcInPackage);
        assertArrayEquals(Files.readAllBytes(plainUsda.toPath()), usdaInPackage);
        assertTrue(new String(usdaInPackage, StandardCharsets.UTF_8).startsWith(USDA_HEADER));
        final var specs = new USDCTestReader(usdcInPackage).getSpecs();
        final var prims = specs.stream().filter(spec -> spec.type() == USDCTestReader.SPEC_PRIM).count();
        assertEquals(count(new String(usdaInPackage, StandardCharsets.UTF_8), "def "), prims);
    }

    /**
     * Checks the encoding and packaging chosen by the extension of the file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNoOptionsAreSet_usesDefaultsOfFileName() throws Exception {
        final var usdz = output("d.usdz");
        final var usda = output("d.usda");
        final var usdc = output("d.usdc");
        final var usd = output("d.usd");

        for (final var file : new File[]{usdz, usda, usdc, usd}) {
            new USDZWriter(createReader(triangle(0.0f)), file).write();
        }

        assertEquals(Arrays.asList("d.usdc"), new ArrayList<>(unzip(usdz).keySet()));
        assertTrue(Files.readString(usda.toPath()).startsWith(USDA_HEADER));
        assertEquals(USDC_MAGIC, header(usdc));
        assertEquals(USDC_MAGIC, header(usd));
    }

    /**
     * Checks that a package can hold a USDA layer and a plain file a crate.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenEncodingIsSetAgainstTheExtension_followsOptions() throws Exception {
        final var packagedText = output("t.usdz");
        final var plainCrate = output("c.usda");

        final var first = new USDZWriter(createReader(triangle(0.0f)), packagedText);
        first.setLayerEncoding(USDLayerEncoding.USDA);
        first.write();
        final var second = new USDZWriter(createReader(triangle(0.0f)), plainCrate);
        second.setLayerEncoding(USDLayerEncoding.USDC);
        second.write();

        assertEquals(Arrays.asList("t.usda"), new ArrayList<>(unzip(packagedText).keySet()));
        assertEquals(USDC_MAGIC, header(plainCrate));
    }

    /**
     * Checks the metadata of the layer.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMetadataIsSet_declaresIt() throws Exception {
        final var file = output("meta.usda");
        final var writer = new USDZWriter(createReader(triangle(0.0f)), file);
        writer.setMetersPerUnit(MILLIMETERS);
        writer.setUpAxis(USDUpAxis.Z);

        writer.write();
        final var text = Files.readString(file.toPath());

        assertTrue(text.contains("metersPerUnit = 0.001"), text);
        assertTrue(text.contains("upAxis = \"Z\""), text);
        assertTrue(text.contains("defaultPrim = \"Root\""), text);
        assertTrue(text.contains(ROOT_PRIM), text);
        assertTrue(text.contains(MESH_PRIM), text);
    }

    /**
     * Checks the default metadata of the layer.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenMetadataIsNotSet_declaresDefaults() throws Exception {
        final var file = output("default.usda");

        new USDZWriter(createReader(triangle(0.0f)), file).write();
        final var text = Files.readString(file.toPath());

        assertTrue(text.contains("metersPerUnit = 1"), text);
        assertTrue(text.contains("upAxis = \"Y\""), text);
    }

    /**
     * Checks that points and lines are written with the width of the writer.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPointsAndLines_writesPointsAndCurvesWithWidth() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        lines.setIndicesData(new int[]{0, 1});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = output("pl.usda");
        final var writer = new USDZWriter(createReader(points, lines), file);
        writer.setWidth(WIDE);

        writer.write();
        final var text = Files.readString(file.toPath());

        assertTrue(text.contains("def Points"), text);
        assertTrue(text.contains("def BasisCurves"), text);
        assertEquals(2, count(text, "widths = [0.5]"));
    }

    /**
     * Checks that the plain USDC layer of a triangle with normals is the golden file, verified with {@code usdcat},
     * {@code usdchecker --arkit} and {@code usd-core}.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTriangleWithNormals_matchesGoldenUsdc() throws Exception {
        final var chunk = triangle(0.0f);
        chunk.setName("triangle");
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        final var file = output("golden.usdc");

        new USDZWriter(createReader(chunk), file).write();

        assertArrayEquals(Files.readAllBytes(TestFiles.get(GOLDEN_TRIANGLE).toPath()),
                Files.readAllBytes(file.toPath()));
    }

    /**
     * Checks that the package of a triangle with a textured material is the golden file, verified with
     * {@code usdcat}, {@code usdchecker --arkit}, {@code usd-core} and Blender.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenTexturedMaterial_matchesGoldenPackage() throws Exception {
        final var folder = Files.createDirectories(tempDir.resolve("golden-obj"));
        Files.write(folder.resolve("image.png"), Base64.getDecoder().decode(PNG_BASE64));
        Files.writeString(folder.resolve("golden.mtl"), "newmtl steel\nKd 0.8 0.4 0.2\nPm 0.5\nPr 0.25\n"
                + "map_Kd image.png\n");
        Files.writeString(folder.resolve("golden.obj"), "mtllib golden.mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\n"
                + "vt 0 0\nvt 1 0\nvt 0 1\nvn 0 0 1\nusemtl steel\nf 1/1/1 2/2/1 3/3/1\n");
        final var file = output(GOLDEN_MATERIAL);

        try (var reader = GeometryReader.create(folder.resolve("golden.obj").toFile())) {
            new USDZWriter(reader, file).write();
        }

        assertArrayEquals(Files.readAllBytes(TestFiles.get("usd/" + GOLDEN_MATERIAL).toPath()),
                Files.readAllBytes(file.toPath()));
    }

    /**
     * Checks that the plain USDC layer of points and lines is the golden file, verified with {@code usdcat},
     * {@code usdchecker --arkit} and {@code usd-core}.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPointsAndLines_matchesGoldenUsdc() throws Exception {
        final var points = new DataChunk();
        points.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0});
        points.setPrimitiveType(PrimitiveType.POINTS);
        final var lines = new DataChunk();
        lines.setVerticesCoordinatesData(new float[]{0, 0, 0, 1, 0, 0, 1, 1, 0});
        lines.setIndicesData(new int[]{0, 1, 1, 2});
        lines.setPrimitiveType(PrimitiveType.LINES);
        final var file = output("golden-pl.usdc");
        final var writer = new USDZWriter(createReader(points, lines), file);
        writer.setWidth(WIDE);

        writer.write();

        assertArrayEquals(Files.readAllBytes(TestFiles.get(GOLDEN_POINTS_LINES).toPath()),
                Files.readAllBytes(file.toPath()));
    }

    /**
     * Checks that the indices of a chunk are written compressed in a USDC layer, and that they decode to the same
     * values.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenUsdcAndManyIndices_compressesFaceVertexIndices() throws Exception {
        final var count = 48;
        final var coordinates = new float[(count + 2) * 3];
        for (var i = 0; i < count + 2; i++) {
            coordinates[3 * i] = i;
            coordinates[3 * i + 1] = i % 2;
        }
        final var indices = new int[count * 3];
        for (var i = 0; i < count; i++) {
            indices[3 * i] = i;
            indices[3 * i + 1] = i + 1;
            indices[3 * i + 2] = i + 2;
        }
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coordinates);
        chunk.setIndicesData(indices);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var file = output("indices.usdc");

        new USDZWriter(createReader(chunk), file).write();

        final var reader = new USDCTestReader(Files.readAllBytes(file.toPath()));
        final var spec = reader.find("/Root/Mesh.faceVertexIndices");
        assertTrue(USDCTestReader.isCompressed(spec.reps().get("default")));
        assertArrayEquals(indices, (int[]) spec.get("default"));
    }

    /**
     * Checks that an empty mesh gives a valid layer with only the root.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenNoChunks_writesOnlyRoot() throws Exception {
        final var plain = output("empty.usda");
        final var packaged = output("empty.usdz");

        new USDZWriter(createReader(), plain).write();
        new USDZWriter(createReader(), packaged).write();
        final var text = Files.readString(plain.toPath());

        assertTrue(text.contains(ROOT_PRIM), text);
        assertFalse(text.contains(MESH_PRIM), text);
        assertEquals(Arrays.asList("empty.usdc"), new ArrayList<>(unzip(packaged).keySet()));
        final var specs = new USDCTestReader(unzip(packaged).get("empty.usdc")).getSpecs();
        assertEquals(1, specs.stream().filter(spec -> spec.type() == USDCTestReader.SPEC_PRIM).count());
    }

    /**
     * Checks that a stream receives the same bytes as a file, and that it is flushed but not closed.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStreamPackage_writesSameAsFileAndDoesNotCloseStream() throws Exception {
        final var out = spy(new ByteArrayOutputStream());
        final var file = Files.createDirectories(tempDir.resolve("named")).resolve("model.usdz").toFile();

        new USDZWriter(createReader(triangle(0.0f)), out).write();
        new USDZWriter(createReader(triangle(0.0f)), file).write();

        verify(out, never()).close();
        assertArrayEquals(Files.readAllBytes(file.toPath()), out.toByteArray());
        assertEquals(Arrays.asList("model.usdc"), new ArrayList<>(unzip(file).keySet()));
    }

    /**
     * Checks that a stream receives plain layers equal to those of a file.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStreamPlainLayer_writesSameAsFile() throws Exception {
        for (final var encoding : USDLayerEncoding.values()) {
            final var out = spy(new ByteArrayOutputStream());
            final var file = output("plain-" + encoding + ".usd");
            final var streamWriter = new USDZWriter(createReader(triangle(0.0f)), out);
            streamWriter.setPackaged(false);
            streamWriter.setLayerEncoding(encoding);
            final var fileWriter = new USDZWriter(createReader(triangle(0.0f)), file);
            fileWriter.setLayerEncoding(encoding);

            streamWriter.write();
            fileWriter.write();

            verify(out, never()).close();
            assertArrayEquals(Files.readAllBytes(file.toPath()), out.toByteArray(), encoding.toString());
        }
    }

    /**
     * Checks that two writings of the same mesh give the same bytes.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenWrittenTwice_givesEqualBytes() throws Exception {
        for (final var packaged : new boolean[]{true, false}) {
            for (final var encoding : USDLayerEncoding.values()) {
                final var name = "twice-" + packaged + encoding + ".usd";
                final var first = Files.createDirectories(tempDir.resolve("first")).resolve(name).toFile();
                final var second = Files.createDirectories(tempDir.resolve("second")).resolve(name).toFile();
                for (final var file : new File[]{first, second}) {
                    final var writer = new USDZWriter(createReader(triangle(0.0f), triangle(1.0f)), file);
                    writer.setPackaged(packaged);
                    writer.setLayerEncoding(encoding);
                    writer.write();
                }

                assertArrayEquals(Files.readAllBytes(first.toPath()), Files.readAllBytes(second.toPath()));
            }
        }
    }

    /**
     * Checks that every file of a package starts at a multiple of 64 bytes and that the layer is the first one.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPackage_alignsEveryFileTo64Bytes() throws Exception {
        final var obj = copyTexturedObj();
        final var file = output("aligned.usdz");

        try (var reader = GeometryReader.create(obj)) {
            new USDZWriter(reader, file).write();
        }
        final var data = ByteBuffer.wrap(Files.readAllBytes(file.toPath())).order(ByteOrder.LITTLE_ENDIAN);

        var position = 0;
        var entries = 0;
        while (position + LOCAL_HEADER_SIZE < data.limit() && data.getInt(position) == LOCAL_SIGNATURE) {
            final var size = data.getInt(position + 18);
            final var nameLength = data.getShort(position + 26);
            final var extraLength = data.getShort(position + 28);
            final var start = position + LOCAL_HEADER_SIZE + nameLength + extraLength;
            assertEquals(0, start % ALIGNMENT, "entry " + entries);
            position = start + size;
            entries++;
        }
        assertEquals(2, entries);
    }

    /**
     * Checks that a package over its limit fails before the output is written, and leaves nothing.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPackageExceedsSize_failsBeforeWritingAndDeletesTemporaryFiles() throws Exception {
        final var file = output("big.usdz");
        final var out = new ByteArrayOutputStream();
        final var temporary = temporaryFolder();
        final var fileWriter = new USDZWriter(createReader(triangle(0.0f)), file);
        fileWriter.setTemporaryFolder(temporary);
        fileWriter.setPackageLimits(1L, MANY_FILES);
        final var streamWriter = new USDZWriter(createReader(triangle(0.0f)), out);
        streamWriter.setTemporaryFolder(temporary);
        streamWriter.setPackageLimits(1L, MANY_FILES);

        assertThrows(IOException.class, fileWriter::write);
        assertThrows(IOException.class, streamWriter::write);

        assertFalse(file.exists());
        assertEquals(0, out.size());
        assertEquals(0, count(temporary));
        assertFalse(fileWriter.isLocked());
    }

    /**
     * Checks that a package over its number of files fails before the output is written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPackageExceedsFiles_failsBeforeWriting() throws Exception {
        final var file = output("many.usdz");
        final var writer = new USDZWriter(createReader(triangle(0.0f)), file);
        writer.setPackageLimits(USDZPackageWriter.MAX_UINT32, 0);

        assertThrows(IOException.class, writer::write);

        assertFalse(file.exists());
    }

    /**
     * Checks that a failure unlocks the writer and deletes the output file and the temporary files.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenChunkFails_unlocksAndDeletesOutputAndTemporaryFiles() throws Exception {
        final var invalid = new DataChunk();
        invalid.setVerticesCoordinatesData(new float[]{Float.NaN, 0, 0, 1, 0, 0, 0, 1, 0});
        invalid.setIndicesData(new int[]{0, 1, 2});
        invalid.setPrimitiveType(PrimitiveType.TRIANGLES);
        final var temporary = temporaryFolder();

        for (final var name : new String[]{"fail.usda", "fail.usdc", "fail.usdz"}) {
            final var file = output(name);
            final var writer = new USDZWriter(createReader(triangle(0.0f), invalid), file);
            writer.setTemporaryFolder(temporary);
            if (name.endsWith("usda")) {
                writer.setPackaged(false);
            }

            assertThrows(GeometryDataException.class, writer::write, name);

            assertFalse(writer.isLocked(), name);
            assertFalse(file.exists(), name);
            assertEquals(0, count(temporary), name);
        }
    }

    /**
     * Checks that no temporary file stays after a successful writing of every combination.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenSuccessful_leavesNoTemporaryFiles() throws Exception {
        final var obj = copyTexturedObj();
        final var temporary = temporaryFolder();

        for (final var packaged : new boolean[]{true, false}) {
            for (final var encoding : USDLayerEncoding.values()) {
                try (var reader = GeometryReader.create(obj)) {
                    final var writer = new USDZWriter(reader, output("ok-" + packaged + encoding + ".usdz"));
                    writer.setPackaged(packaged);
                    writer.setLayerEncoding(encoding);
                    writer.setTemporaryFolder(temporary);
                    writer.write();
                }
            }
        }

        assertEquals(0, count(temporary));
    }

    /**
     * Checks that strict mode fails when features are lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenStrictAndFeaturesAreLost_throwsLostDataException() throws Exception {
        final var obj = copyTexturedObj();

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, new ByteArrayOutputStream());
            writer.setStrict(true);

            assertThrows(LostDataException.class, writer::write);
            assertFalse(writer.isLocked());
        }
    }

    /**
     * Checks that Phong materials are reported as lost when not strict.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPhongMaterials_reportsMaterialsAsLost() throws Exception {
        final var obj = copyTexturedObj();

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, new ByteArrayOutputStream());

            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.MATERIALS));
        }
    }

    /**
     * Checks that the output is never the file of the reader.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenOutputIsSourceFile_throwsIOExceptionAndKeepsFile() throws Exception {
        final var source = Files.copy(TestFiles.get(PLY_FILE).toPath(), tempDir.resolve("source.ply"),
                StandardCopyOption.REPLACE_EXISTING).toFile();
        final var original = Files.readAllBytes(source.toPath());

        try (var reader = GeometryReader.create(source)) {
            final var writer = new USDZWriter(reader, source);

            assertThrows(IOException.class, writer::write);
        }

        assertArrayEquals(original, Files.readAllBytes(source.toPath()));
    }

    /**
     * Checks that images of a plain layer written to a file go next to it.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPlayLayerToFile_copiesImagesNextToIt() throws Exception {
        final var obj = copyTexturedObj();
        final var file = output("plain.usda");

        try (var reader = GeometryReader.create(obj)) {
            new USDZWriter(reader, file).write();
        }

        assertArrayEquals(Files.readAllBytes(obj.toPath().resolveSibling(JPEG_IMAGE)),
                Files.readAllBytes(file.toPath().resolveSibling(JPEG_IMAGE)));
        assertTrue(Files.readString(file.toPath()).contains("@" + JPEG_IMAGE + "@"));
    }

    /**
     * Checks that images of a package are referenced inside the {@code textures} folder.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPackagedUsda_referencesImagesInTexturesFolder() throws Exception {
        final var obj = copyTexturedObj();
        final var file = output("text.usdz");

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, file);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.write();
        }

        final var layer = new String(unzip(file).get("text.usda"), StandardCharsets.UTF_8);
        assertTrue(layer.contains("@textures/" + JPEG_IMAGE + "@"), layer);
    }

    /**
     * Checks that images of a plain layer written to a stream are given to the listener, which gets them closed.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPlainLayerToStreamWithListener_givesImagesToListener() throws Exception {
        final var obj = copyTexturedObj();
        final var image = spy(new ByteArrayOutputStream());
        final var layer = new ByteArrayOutputStream();
        final var listener = texturedListener(obj, image);

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, layer, listener);
            writer.setPackaged(false);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.write();
        }

        verify(listener).onTextureRequested(any(), any(), eq(JPEG_IMAGE));
        verify(image).close();
        assertArrayEquals(Files.readAllBytes(obj.toPath().resolveSibling(JPEG_IMAGE)), image.toByteArray());
        assertTrue(layer.toString(StandardCharsets.UTF_8).contains("@" + JPEG_IMAGE + "@"));
    }

    /**
     * Checks that a listener can skip an image, which is then lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenListenerSkipsImage_reportsTexturesAsLost() throws Exception {
        final var obj = copyTexturedObj();
        final var listener = texturedListener(obj, null);

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, new ByteArrayOutputStream(), listener);
            writer.setPackaged(false);
            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
        verify(listener).onTextureRequested(any(), any(), any());
    }

    /**
     * Checks that images of a plain layer written to a stream without a suitable listener are lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPlainLayerToStreamWithoutImageListener_reportsTexturesAsLost() throws Exception {
        final var obj = copyTexturedObj();

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, new ByteArrayOutputStream());
            writer.setPackaged(false);

            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
    }

    /**
     * Checks that an image that is neither PNG nor JPEG is lost and not written.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenImageIsBmp_reportsTexturesAsLost() throws Exception {
        final var obj = writeObj("bmp", BMP_IMAGE);
        Files.copy(TestFiles.get("obj/" + BMP_IMAGE).toPath(), obj.toPath().resolveSibling(BMP_IMAGE));
        final var file = output("bmp.usdz");

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, file);

            writer.write();

            assertTrue(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }
        assertEquals(1, unzip(file).size());
    }

    /**
     * Checks that a PNG image shared by several chunks is written once.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenPngUsedByTwoMaterials_writesImageOnce() throws Exception {
        final var obj = writeObj("png", "image.png");
        Files.write(obj.toPath().resolveSibling("image.png"), png());
        final var file = output("png.usdz");

        try (var reader = GeometryReader.create(obj)) {
            new USDZWriter(reader, file).write();
        }

        assertEquals(Arrays.asList("png.usdc", "textures/image.png"), new ArrayList<>(unzip(file).keySet()));
    }

    /**
     * Checks that an image of a package gets the extension that the USD tools need, whatever its original name.
     *
     * @param name     name of the image in the source.
     * @param expected name of the image in the package.
     * @throws Exception if writing fails.
     */
    @ParameterizedTest
    @CsvSource({"wood.PNG,wood.png", "wood,wood.png", "photo.tga,photo.tga.png", "photo.jpg,photo.png"})
    void write_whenImageNameHasOtherExtension_usesTheOneOfItsContents(final String name, final String expected)
            throws Exception {
        final var obj = writeObj("names", name);
        Files.write(obj.toPath().resolveSibling(name), png());
        final var file = output("names.usdz");

        try (var reader = GeometryReader.create(obj)) {
            final var writer = new USDZWriter(reader, file);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.write();
            assertFalse(writer.getLostFeatures().contains(GeometryFeature.TEXTURES));
        }

        final var entries = unzip(file);
        assertEquals(Arrays.asList("names.usda", "textures/" + expected), new ArrayList<>(entries.keySet()));
        assertTrue(new String(entries.get("names.usda"), StandardCharsets.UTF_8)
                .contains("@textures/" + expected + "@"));
    }

    /**
     * Checks that the base color of the material multiplies the translucent colors of a chunk, and that nothing is
     * lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenColorsAndBaseColor_multipliesThem() throws Exception {
        final var material = new Material();
        material.setBaseColor(1.0f, 0.0f, 0.0f, HALF);
        material.setAlphaMode(AlphaMode.BLEND);
        final var chunk = triangle(0);
        chunk.setMaterial(material);
        chunk.setColorComponents(RGBA_COMPONENTS);
        chunk.setFloatColorData(new float[]{1, 1, 1, 0.5f, 1, 1, 1, 0.5f, 1, 1, 1, 0.5f});
        final var stream = new ByteArrayOutputStream();
        final var writer = new USDZWriter(createReader(chunk), stream);
        writer.setPackaged(false);
        writer.setLayerEncoding(USDLayerEncoding.USDA);
        writer.setStrict(true);

        writer.write();

        final var text = stream.toString(StandardCharsets.UTF_8);
        assertTrue(text.contains("primvars:displayColor = [(1, 0, 0), (1, 0, 0), (1, 0, 0)]"), text);
        assertTrue(text.contains("primvars:displayOpacity = [0.25, 0.25, 0.25]"), text);
        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a simplifier reduces the triangles written.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSetForTextLayer_writesFewerTriangles() throws Exception {
        final var file = tempDir.resolve("simplified.usda").toFile();
        try (var output = Files.newOutputStream(file.toPath())) {
            final var writer = new USDZWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), output);
            writer.setPackaged(false);
            writer.setLayerEncoding(USDLayerEncoding.USDA);
            writer.setSimplifier(SimplifierTestData.simplifier());
            writer.write();
        }

        final var triangles = SimplifierTestData.triangles(new USDZReader(file));
        assertTrue(triangles > 0 && triangles < SimplifierTestData.GRID_TRIANGLES, String.valueOf(triangles));
    }

    /**
     * Writes a source in a package and checks it.
     *
     * @param source source file.
     * @throws Exception if writing fails.
     */
    private void assertPackageOfSource(final File source) throws Exception {
        final var file = output("source.usdz");

        try (var reader = GeometryReader.create(source)) {
            new USDZWriter(reader, file).write();
        }

        final var entries = unzip(file);
        assertEquals(Arrays.asList("source.usdc"), new ArrayList<>(entries.keySet()));
        final var specs = new USDCTestReader(entries.get("source.usdc")).getSpecs();
        assertTrue(specs.stream().anyMatch(spec -> spec.path().equals("/Root")));
        assertTrue(specs.stream().filter(spec -> spec.type() == USDCTestReader.SPEC_PRIM).count() > 1);
    }

    /**
     * Writes a source with the given options.
     *
     * @param source   source file.
     * @param name     name of the output file.
     * @param encoding encoding of the layer.
     * @param packaged true to write a package.
     * @return output file.
     * @throws Exception if writing fails.
     */
    private File write(final File source, final String name, final USDLayerEncoding encoding,
                       final boolean packaged) throws Exception {
        final var file = output(name);
        try (var reader = GeometryReader.create(source)) {
            final var writer = new USDZWriter(reader, file);
            writer.setLayerEncoding(encoding);
            writer.setPackaged(packaged);
            writer.write();
        }
        return file;
    }

    /**
     * Gets the default encoding of a file name.
     *
     * @param reader reader of the writer.
     * @param name   name of the file.
     * @return encoding.
     */
    private USDLayerEncoding encodingOf(final GeometryReader reader, final String name) {
        return new USDZWriter(reader, tempDir.resolve(name).toFile()).getLayerEncoding();
    }

    /**
     * Gets the default packaging of a file name.
     *
     * @param reader reader of the writer.
     * @param name   name of the file.
     * @return true if it is packaged.
     */
    private boolean packagedOf(final GeometryReader reader, final String name) {
        return new USDZWriter(reader, tempDir.resolve(name).toFile()).isPackaged();
    }

    /**
     * Gets a file in the folder of the outputs.
     *
     * @param name name of the file.
     * @return file, whose folder exists.
     * @throws IOException if the folder cannot be created.
     */
    private File output(final String name) throws IOException {
        return Files.createDirectories(tempDir.resolve("out")).resolve(name).toFile();
    }

    /**
     * Creates the folder of the temporary files.
     *
     * @return folder.
     * @throws IOException if it cannot be created.
     */
    private File temporaryFolder() throws IOException {
        return Files.createDirectories(tempDir.resolve("tmp")).toFile();
    }

    /**
     * Counts the files of a folder.
     *
     * @param folder folder.
     * @return number of files.
     * @throws IOException if the folder cannot be listed.
     */
    private static long count(final File folder) throws IOException {
        try (var files = Files.list(folder.toPath())) {
            return files.count();
        }
    }

    /**
     * Counts the occurrences of a text.
     *
     * @param text    text to search in.
     * @param pattern text to be counted.
     * @return number of occurrences, which do not overlap.
     */
    private static int count(final String text, final String pattern) {
        var result = 0;
        var index = text.indexOf(pattern);
        while (index >= 0) {
            result++;
            index = text.indexOf(pattern, index + pattern.length());
        }
        return result;
    }

    /**
     * Reads the first bytes of a file as text.
     *
     * @param file file to read.
     * @return the first characters, as many as a USDC magic.
     * @throws IOException if the file cannot be read.
     */
    private static String header(final File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), 0, USDC_MAGIC.length(), StandardCharsets.US_ASCII);
    }

    /**
     * Reads the entries of a package.
     *
     * @param file package.
     * @return contents by name, in order.
     * @throws IOException if the package cannot be read.
     */
    private static Map<String, byte[]> unzip(final File file) throws IOException {
        final var result = new LinkedHashMap<String, byte[]>();
        try (var zip = new ZipFile(file)) {
            final var names = zip.entries();
            while (names.hasMoreElements()) {
                final var entry = names.nextElement();
                try (var input = zip.getInputStream(entry)) {
                    result.put(entry.getName(), input.readAllBytes());
                }
            }
        }
        return result;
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
     * Writes an OBJ file with a material that has a texture.
     *
     * @param name  name of the files.
     * @param image name of the image of the material.
     * @return OBJ file.
     * @throws IOException if the files cannot be written.
     */
    private File writeObj(final String name, final String image) throws IOException {
        final var folder = Files.createDirectories(tempDir.resolve("obj-" + name));
        Files.writeString(folder.resolve(name + ".mtl"), "newmtl m\nKd 1 1 1\nmap_Kd " + image + "\n");
        final var obj = folder.resolve(name + ".obj");
        Files.writeString(obj, "mtllib " + name + ".mtl\nv 0 0 0\nv 1 0 0\nv 0 1 0\nvt 0 0\nvt 1 0\nvt 0 1\n"
                + "usemtl m\nf 1/1 2/2 3/3\n");
        return obj.toFile();
    }

    /**
     * Creates a PNG image.
     *
     * @return bytes of the image.
     * @throws IOException if the image cannot be encoded.
     */
    private static byte[] png() throws IOException {
        final var out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(IMAGE_SIZE, IMAGE_SIZE, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    /**
     * Creates a listener that finds the library and the image of the textured OBJ, and gives a stream for the image.
     *
     * @param obj   textured OBJ file.
     * @param image stream given for the image, or null to skip it.
     * @return mocked listener.
     */
    private static USDZWriterListener texturedListener(final File obj, final OutputStream image) {
        final var listener = mock(USDZWriterListener.class);
        doReturn(new File(obj.getParentFile(), TEXTURED_MTL)).when(listener).onMaterialFileRequested(any(), any());
        doAnswer(invocation -> {
            invocation.<Texture>getArgument(1).setValid(true);
            return new File(obj.getParentFile(), JPEG_IMAGE);
        }).when(listener).onValidateTexture(any(), any());
        doReturn(image).when(listener).onTextureRequested(any(), any(), any());
        return listener;
    }

    /**
     * Reads all the chunks of a reader.
     *
     * @param reader reader.
     * @return chunks.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> chunksOf(final GeometryReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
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
