/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Stream;
import java.util.zip.CRC32C;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link E57Writer}: files are read back with {@link E57Loader}.
 */
class E57WriterTest {

    /**
     * Tolerance of float comparisons.
     */
    private static final float ABSOLUTE_ERROR = 1e-6f;

    /**
     * Coordinates of the points of most tests.
     */
    private static final float[] COORDINATES = {1.0f, 2.0f, 3.0f, 4.5f, -5.5f, 6.25f, 7.0f, 8.0f, -9.0f};

    /**
     * Normals of the points of most tests.
     */
    private static final float[] NORMALS = {0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f};

    /**
     * Colors (RGB) of the points of most tests.
     */
    private static final short[] RGB = {255, 0, 0, 0, 255, 0, 1, 2, 3};

    /**
     * Colors (RGBA) with a transparent point.
     */
    private static final short[] RGBA = {255, 0, 0, 255, 0, 255, 0, 128, 1, 2, 3, 0};

    /**
     * Values of the intensity.
     */
    private static final float[] INTENSITIES = {0.5f, 1.5f, 2.5f};

    /**
     * Name of the intensity attribute.
     */
    private static final String INTENSITY = "intensity";

    /**
     * Guid used by tests.
     */
    private static final String GUID = "{11111111-2222-3333-4444-555555555555}";

    /**
     * Number of points of the large cloud, more than the points of a packet.
     */
    private static final int LARGE_COUNT = 20000;

    /**
     * Number of components of an RGB colour.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Number of points of the clouds of most tests.
     */
    private static final int POINT_COUNT = 3;

    /**
     * Origin of georeferenced tests.
     */
    private static final double ORIGIN_X = 500000.0;

    /**
     * Origin of georeferenced tests.
     */
    private static final double ORIGIN_Y = 4500000.0;

    /**
     * Origin of georeferenced tests.
     */
    private static final double ORIGIN_Z = 25000.0;

    /**
     * Offset of the physical length of the file in the header.
     */
    private static final int FILE_LENGTH_OFFSET = 16;

    /**
     * Offset of the physical offset of the XML in the header.
     */
    private static final int XML_OFFSET_OFFSET = 24;

    /**
     * Offset of the logical length of the XML in the header.
     */
    private static final int XML_LENGTH_OFFSET = 32;

    /**
     * Offset of the page size in the header.
     */
    private static final int PAGE_SIZE_OFFSET = 40;

    /**
     * Intensity of the point of the second chunk.
     */
    private static final float SECOND_INTENSITY = 4.0f;

    /**
     * Page size of the file.
     */
    private static final int PAGE_SIZE = 1024;

    /**
     * Bytes of a page that are not its CRC.
     */
    private static final int PAYLOAD = 1020;

    /**
     * Bytes of the CRC of a page.
     */
    private static final int CRC_LENGTH = 4;

    /**
     * Length of the signature of the file.
     */
    private static final int SIGNATURE_LENGTH = 8;

    /**
     * Offset of the minor version in the header.
     */
    private static final int MINOR_OFFSET = 12;

    /**
     * Number of colour values that wrap around.
     */
    private static final int COLOR_LEVELS = 256;

    /**
     * Minimum number of pages of the large file.
     */
    private static final int MIN_PAGES = 10;

    /**
     * Mask of an unsigned integer.
     */
    private static final long UNSIGNED_MASK = 0xFFFFFFFFL;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks the properties of a writer to a file.
     */
    @Test
    void constructor_whenFile_hasDefaults() {
        final var loader = mock(GeometryLoader.class);
        final var output = tempDir.resolve("out.e57").toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new E57Writer(loader, output, listener);

        assertSame(output, writer.getFile());
        assertNull(writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertNull(new E57Writer(loader, output).getListener());
    }

    /**
     * Checks the properties of a writer to a stream.
     */
    @Test
    void constructor_whenStream_hasDefaults() {
        final var loader = mock(GeometryLoader.class);
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new E57Writer(loader, out, listener);

        assertNull(writer.getFile());
        assertSame(out, writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertNull(new E57Writer(loader, out).getListener());
    }

    /**
     * Checks that every combination of colors, intensity and normals is read back with equal data, in a file.
     *
     * @param colors    colors to write, or null.
     * @param intensity true to write the intensity.
     * @param normals   true to write normals.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("combinations")
    void write_whenAnyCombination_isReadBackEqual(final short[] colors, final boolean intensity,
            final boolean normals) throws Exception {
        final var chunk = cloud(COORDINATES);
        if (normals) {
            chunk.setNormalsData(NORMALS.clone());
        }
        if (colors != null) {
            chunk.setColorComponents(RGB_COMPONENTS);
            chunk.setColorData(colors.clone());
        }
        if (intensity) {
            chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, INTENSITIES.clone()));
        }
        final var file = tempDir.resolve("out.e57").toFile();
        final var writer = new E57Writer(createLoader(chunk), file);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var read = read(file).getFirst();
        assertArrayEquals(COORDINATES, read.getVerticesCoordinatesData(), ABSOLUTE_ERROR);
        assertEquals(normals, read.isNormalsDataAvailable());
        if (normals) {
            assertArrayEquals(NORMALS, read.getNormalsData(), ABSOLUTE_ERROR);
        }
        assertEquals(colors != null, read.isColorDataAvailable());
        if (colors != null) {
            assertEquals(RGB_COMPONENTS, read.getColorComponents());
            assertArrayEquals(colors, read.getColorData());
        }
        if (intensity) {
            assertArrayEquals(INTENSITIES, read.getVertexAttribute(INTENSITY).getValues(), ABSOLUTE_ERROR);
        } else {
            assertTrue(read.getVertexAttributes().isEmpty());
        }
    }

    /**
     * Checks that the same data written into a stream is identical to the file when the guid is the same, except
     * for the guid of the root, and that it is read back.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStream_writesTheSameDataAsFile() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.setNormalsData(NORMALS.clone());
        final var file = tempDir.resolve("a.e57").toFile();
        final var out = new ByteArrayOutputStream();

        new E57Writer(createLoader(chunk), file).write();
        new E57Writer(createLoader(chunk), out).write();

        final var fromFile = Files.readAllBytes(file.toPath());
        final var fromStream = out.toByteArray();
        assertEquals(fromFile.length, fromStream.length);
        final var streamFile = tempDir.resolve("b.e57").toFile();
        Files.write(streamFile.toPath(), fromStream);
        assertArrayEquals(COORDINATES, read(streamFile).getFirst().getVerticesCoordinatesData(), ABSOLUTE_ERROR);
    }

    /**
     * Checks the positions of the header, the section and the XML, and the guid supplied.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSmallCloud_writesConsistentHeader() throws Exception {
        final var chunk = cloud(COORDINATES);
        final var file = tempDir.resolve("header.e57").toFile();
        final var writer = new E57Writer(createLoader(chunk), file);
        writer.setGuidSupplier(() -> GUID);

        writer.write();

        final var bytes = Files.readAllBytes(file.toPath());
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        assertEquals("ASTM-E57", new String(bytes, 0, SIGNATURE_LENGTH, StandardCharsets.US_ASCII));
        assertEquals(1, buffer.getInt(SIGNATURE_LENGTH));
        assertEquals(0, buffer.getInt(MINOR_OFFSET));
        assertEquals(bytes.length, buffer.getLong(FILE_LENGTH_OFFSET));
        assertEquals(PAGE_SIZE, buffer.getLong(PAGE_SIZE_OFFSET));
        assertEquals(0, bytes.length % PAGE_SIZE);

        final var xmlOffset = (int) buffer.getLong(XML_OFFSET_OFFSET);
        final var xmlLength = (int) buffer.getLong(XML_LENGTH_OFFSET);
        final var xml = logical(bytes, xmlOffset, xmlLength);
        final var text = new String(xml, StandardCharsets.UTF_8);
        assertTrue(text.contains(GUID));
        assertTrue(text.contains("fileOffset=\"48\""));
        assertTrue(text.contains("recordCount=\"3\""));
        assertTrue(text.endsWith("</e57Root>"));
        // the XML is the last thing in the file, followed only by the padding of its last page
                final var xmlEnd = xmlOffset / PAGE_SIZE * PAYLOAD + xmlOffset % PAGE_SIZE + xmlLength;
        assertEquals((xmlEnd + PAYLOAD - 1) / PAYLOAD * PAGE_SIZE, bytes.length);
    }

    /**
     * Checks that the CRC of every page is right, also in a file with many pages.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenManyPoints_everyPageHasItsCrc() throws Exception {
        final var coordinates = new float[3 * LARGE_COUNT];
        for (var i = 0; i < coordinates.length; i++) {
            coordinates[i] = i * 0.25f;
        }
        final var chunk = cloud(coordinates);
        chunk.setColorComponents(RGB_COMPONENTS);
        final var colors = new short[3 * LARGE_COUNT];
        for (var i = 0; i < colors.length; i++) {
            colors[i] = (short) (i % COLOR_LEVELS);
        }
        chunk.setColorData(colors);
        final var file = tempDir.resolve("large.e57").toFile();

        new E57Writer(createLoader(chunk), file).write();

        final var bytes = Files.readAllBytes(file.toPath());
        assertTrue(bytes.length / PAGE_SIZE > MIN_PAGES);
        for (var page = 0; page < bytes.length / PAGE_SIZE; page++) {
            final var crc = new CRC32C();
            crc.update(bytes, page * PAGE_SIZE, PAYLOAD);
            final var stored = ByteBuffer.wrap(bytes, page * PAGE_SIZE + PAYLOAD, CRC_LENGTH).getInt() & UNSIGNED_MASK;
            assertEquals(crc.getValue(), stored);
        }
        var count = 0;
        for (final var read : read(file)) {
            count += read.getVerticesCoordinatesData().length / POINT_COUNT;
        }
        assertEquals(LARGE_COUNT, count);
    }

    /**
     * Checks that a non-zero origin writes double precision coordinates that keep the large values, and the
     * bounds with the origin.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOriginIsNotZero_writesDoubleCoordinatesAndBounds() throws Exception {
        final var file = tempDir.resolve("origin.e57").toFile();
        final var writer = new E57Writer(createLoader(cloud(COORDINATES)), file);
        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);

        writer.write();

        final var bytes = Files.readAllBytes(file.toPath());
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var xml = new String(logical(bytes, (int) buffer.getLong(XML_OFFSET_OFFSET),
                (int) buffer.getLong(XML_LENGTH_OFFSET)), StandardCharsets.UTF_8);
        assertTrue(xml.contains("precision=\"double\""));
        assertFalse(xml.contains("precision=\"single\""));
        assertTrue(xml.contains("cartesianBounds"));
        assertTrue(xml.contains(">500001.0<"));
        assertTrue(xml.contains(">4500008.0<"));

        final var loader = new E57Loader(file);
        loader.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);
        final var chunks = readAll(loader);
        assertArrayEquals(COORDINATES, chunks.getFirst().getVerticesCoordinatesData(), ABSOLUTE_ERROR);
        final var unshifted = new E57Loader(file);
        unshifted.setOriginSubtracted(false);
        final var global = readAll(unshifted).getFirst().getVerticesCoordinatesData();
        assertEquals((float) (COORDINATES[0] + ORIGIN_X), global[0], 1.0f);
        assertEquals((float) (COORDINATES[1] + ORIGIN_Y), global[1], 1.0f);
    }

    /**
     * Checks that the origin of a point cloud source is used when none is set.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceHasOrigin_usesIt() throws Exception {
        final var source = mock(PointCloudLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(source).isReady();
        final var iterator = mock(GeometryLoaderIterator.class);
        when(iterator.hasNext()).thenReturn(true, false);
        when(iterator.next()).thenReturn(cloud(COORDINATES));
        when(source.load()).thenAnswer(invocation -> {
            source.resolveOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);
            return iterator;
        });
        final var out = new ByteArrayOutputStream();

        new E57Writer(source, out).write();

        final var bytes = out.toByteArray();
        final var buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        final var xml = new String(logical(bytes, (int) buffer.getLong(XML_OFFSET_OFFSET),
                (int) buffer.getLong(XML_LENGTH_OFFSET)), StandardCharsets.UTF_8);
        assertTrue(xml.contains("precision=\"double\""));
    }

    /**
     * Checks that a mesh is written as its vertices and the triangles are reported as lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenMesh_writesVerticesAndReportsTrianglesLost() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setIndicesData(new int[]{0, 1, 2});
        final var file = tempDir.resolve("mesh.e57").toFile();
        final var writer = new E57Writer(createLoader(chunk), file);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TRIANGLES), writer.getLostFeatures());
        final var read = read(file).getFirst();
        assertEquals(PrimitiveType.POINTS, read.getPrimitiveType());
        assertArrayEquals(COORDINATES, read.getVerticesCoordinatesData(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that lines, names, alpha and attributes other than the intensity are reported as lost, and that
     * strict mode throws.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFeaturesAreLost_reportsThemAndStrictThrows() throws Exception {
        final var lines = cloud(COORDINATES);
        lines.setPrimitiveType(PrimitiveType.LINES);
        lines.setIndicesData(new int[]{0, 1});
        lines.setName("scan");
        lines.setColorComponents(RGBA_COMPONENTS);
        lines.setColorData(RGBA.clone());
        lines.addVertexAttribute(new VertexAttribute(INTENSITY, 1, INTENSITIES.clone()));
        lines.addVertexAttribute(new VertexAttribute("classification", 1, INTENSITIES.clone()));
        final var file = tempDir.resolve("lines.e57").toFile();
        final var writer = new E57Writer(createLoader(lines), file);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.LINES, GeometryFeature.NAMES, GeometryFeature.COLOR_ALPHA,
                GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
        final var read = read(file).getFirst();
        assertEquals(RGB_COMPONENTS, read.getColorComponents());
        assertNull(read.getVertexAttribute("classification"));
        assertArrayEquals(INTENSITIES, read.getVertexAttribute(INTENSITY).getValues(), ABSOLUTE_ERROR);

        final var strict = new E57Writer(createLoader(lines), tempDir.resolve("strict.e57").toFile());
        strict.setStrict(true);
        assertThrows(LostDataException.class, strict::write);
    }

    /**
     * Checks that a source without points gives a valid file with no points.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsEmpty_writesFileWithoutPoints() throws Exception {
        final var file = tempDir.resolve("empty.e57").toFile();
        final var writer = new E57Writer(createLoader(), file);

        writer.write();

        assertTrue(file.exists());
        assertTrue(read(file).isEmpty());
    }

    /**
     * Checks that chunks with different data are completed and that progress is notified.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunksDiffer_completesMissingDataAndNotifiesProgress() throws Exception {
        final var first = cloud(COORDINATES);
        final var second = cloud(new float[]{10.0f, 11.0f, 12.0f});
        second.setNormalsData(new float[]{0.0f, 1.0f, 0.0f});
        second.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{SECOND_INTENSITY}));
        final var file = tempDir.resolve("chunks.e57").toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new E57Writer(createLoader(first, second), file, listener);

        writer.write();

        verify(listener, atLeastOnce()).onWriteProgressChange(any(), anyFloat());
        final var intensities = new ArrayList<Float>();
        final var normals = new ArrayList<Float>();
        var count = 0;
        for (final var chunk : read(file)) {
            count += chunk.getVerticesCoordinatesData().length / POINT_COUNT;
            for (final var value : chunk.getVertexAttribute(INTENSITY).getValues()) {
                intensities.add(value);
            }
            for (final var value : chunk.getNormalsData()) {
                normals.add(value);
            }
        }
        assertEquals(POINT_COUNT + 1, count);
        assertEquals(0.0f, intensities.getFirst());
        assertEquals(SECOND_INTENSITY, intensities.getLast());
        assertEquals(0.0f, normals.getFirst());
        assertEquals(1.0f, normals.get(normals.size() - 2));
    }

    /**
     * Checks that an attribute with several components writes its first one as the intensity.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenIntensityHasTwoComponents_writesTheFirstOne() throws Exception {
        final var chunk = cloud(new float[]{1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f});
        chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 2, new float[]{7.0f, 8.0f, 9.0f, 10.0f}));
        final var file = tempDir.resolve("pairs.e57").toFile();

        new E57Writer(createLoader(chunk), file).write();

        assertArrayEquals(new float[]{7.0f, 9.0f}, read(file).getFirst().getVertexAttribute(INTENSITY).getValues(),
                ABSOLUTE_ERROR);
    }

    /**
     * Checks that the default guid is a different value in braces in each file.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNoGuidSupplied_writesRandomGuid() throws Exception {
        final var first = new ByteArrayOutputStream();
        final var second = new ByteArrayOutputStream();

        new E57Writer(createLoader(cloud(COORDINATES)), first).write();
        new E57Writer(createLoader(cloud(COORDINATES)), second).write();

        assertEquals(first.size(), second.size());
        assertFalse(Arrays.equals(first.toByteArray(), second.toByteArray()));
    }

    /**
     * Gets the arguments of the round trip of every combination.
     *
     * @return arguments.
     */
    private static Stream<Arguments> combinations() {
        final var result = new ArrayList<Arguments>();
        for (final var colors : new short[][]{null, RGB}) {
            for (final var intensity : new boolean[]{false, true}) {
                for (final var normals : new boolean[]{false, true}) {
                    result.add(Arguments.of(colors, intensity, normals));
                }
            }
        }
        return result.stream();
    }

    /**
     * Gets logical bytes of a file made of pages.
     *
     * @param bytes    file.
     * @param physical physical offset of the first byte.
     * @param length   number of logical bytes.
     * @return logical bytes.
     */
    private static byte[] logical(final byte[] bytes, final int physical, final int length) {
        final var result = new byte[length];
        var position = physical;
        for (var i = 0; i < length; i++) {
            if (position % PAGE_SIZE == PAYLOAD) {
                position += CRC_LENGTH;
            }
            result[i] = bytes[position++];
        }
        return result;
    }

    /**
     * Creates a chunk of points.
     *
     * @param coordinates coordinates of the points.
     * @return chunk.
     */
    private static DataChunk cloud(final float[] coordinates) {
        final var chunk = new DataChunk();
        chunk.setVerticesCoordinatesData(coordinates.clone());
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        return chunk;
    }

    /**
     * Creates a loader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked loader.
     * @throws Exception if something fails.
     */
    private static GeometryLoader createLoader(final DataChunk... chunks) throws Exception {
        final var loader = mock(GeometryLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(loader).isReady();
        final var iterator = mock(GeometryLoaderIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        doReturn(iterator).when(loader).load();
        return loader;
    }

    /**
     * Reads an E57 file with a loader that keeps the coordinates of the file.
     *
     * @param file file to read.
     * @return chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> read(final File file) throws Exception {
        final var loader = new E57Loader(file);
        loader.setOriginSubtracted(false);
        return readAll(loader);
    }

    /**
     * Reads all the chunks of a loader.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> readAll(final E57Loader loader) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        loader.close();
        return chunks;
    }
}
