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
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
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
 * Tests for {@link PCDWriter}: files are read back with {@link PCDLoader}.
 */
class PCDWriterTest {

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
     * Opaque colors (RGB) of the points of most tests.
     */
    private static final short[] RGB = {255, 0, 0, 0, 255, 0, 1, 2, 3};

    /**
     * Colors (RGBA) with a transparent point.
     */
    private static final short[] RGBA = {255, 0, 0, 255, 0, 255, 0, 128, 1, 2, 3, 0};

    /**
     * Values of a scalar attribute.
     */
    private static final float[] SCALARS = {0.5f, 1.5f, 2.5f};

    /**
     * Values of an attribute of two components.
     */
    private static final float[] PAIRS = {1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f};

    /**
     * Name of a scalar attribute.
     */
    private static final String INTENSITY = "intensity";

    /**
     * Number of points of the large cloud.
     */
    private static final int LARGE_COUNT = 10000;

    /**
     * Number of components of an RGB colour.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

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
     * Number of points of the mesh and of the clouds of most tests.
     */
    private static final int POINT_COUNT = 3;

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
        final var output = tempDir.resolve("out.pcd").toFile();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new PCDWriter(loader, output, listener);

        assertSame(output, writer.getFile());
        assertNull(writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertEquals(PCDStorageMode.BINARY, writer.getStorageMode());
        assertEquals(PCDStorageMode.BINARY, PCDWriter.DEFAULT_STORAGE_MODE);
        assertNull(new PCDWriter(loader, output).getListener());
    }

    /**
     * Checks the properties of a writer to a stream.
     */
    @Test
    void constructor_whenStream_hasDefaults() {
        final var loader = mock(GeometryLoader.class);
        final var out = new ByteArrayOutputStream();
        final var listener = mock(GeometryWriterListener.class);

        final var writer = new PCDWriter(loader, out, listener);

        assertNull(writer.getFile());
        assertSame(out, writer.getStream());
        assertSame(listener, writer.getListener());
        assertTrue(writer.isReady());
        assertNull(new PCDWriter(loader, out).getListener());
    }

    /**
     * Checks that the storage mode can be changed but not set to null.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setStorageMode_whenValid_changesMode() throws Exception {
        final var writer = new PCDWriter(mock(GeometryLoader.class), new ByteArrayOutputStream());

        writer.setStorageMode(PCDStorageMode.ASCII);

        assertEquals(PCDStorageMode.ASCII, writer.getStorageMode());
        assertThrows(IllegalArgumentException.class, () -> writer.setStorageMode(null));
    }

    /**
     * Checks that every combination of normals, colors, alpha and attributes is read back with equal data.
     *
     * @param mode        storage mode.
     * @param normals     true to write normals.
     * @param colors      colors to write, or null.
     * @param components  number of components of the colors.
     * @param attributes  true to write attributes.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("combinations")
    void write_whenAnyCombination_isReadBackEqual(final PCDStorageMode mode, final boolean normals,
            final short[] colors, final int components, final boolean attributes) throws Exception {
        final var chunk = cloud(COORDINATES);
        if (normals) {
            chunk.setNormalsData(NORMALS.clone());
        }
        if (colors != null) {
            chunk.setColorComponents(components);
            chunk.setColorData(colors.clone());
        }
        if (attributes) {
            chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, SCALARS.clone()));
            chunk.addVertexAttribute(new VertexAttribute("pair", 2, PAIRS.clone()));
        }
        final var file = tempDir.resolve("out.pcd").toFile();
        final var writer = new PCDWriter(createLoader(chunk), file);
        writer.setStorageMode(mode);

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
            assertEquals(components, read.getColorComponents());
            assertArrayEquals(colors, read.getColorData());
        }
        if (attributes) {
            assertArrayEquals(SCALARS, read.getVertexAttribute(INTENSITY).getValues(), ABSOLUTE_ERROR);
            assertEquals(2, read.getVertexAttribute("pair").getComponents());
            assertArrayEquals(PAIRS, read.getVertexAttribute("pair").getValues(), ABSOLUTE_ERROR);
        } else {
            assertTrue(read.getVertexAttributes().isEmpty());
        }
    }

    /**
     * Checks the header of a file with 4-byte coordinates, normals, an opaque color and an attribute.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAscii_writesVersion07HeaderAndWholeColor() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.setNormalsData(NORMALS.clone());
        chunk.setColorComponents(RGB_COMPONENTS);
        chunk.setColorData(RGB.clone());
        chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, SCALARS.clone()));
        final var out = new ByteArrayOutputStream();
        final var writer = new PCDWriter(createLoader(chunk), out);
        writer.setStorageMode(PCDStorageMode.ASCII);

        writer.write();

        final var lines = out.toString(StandardCharsets.US_ASCII).split("\n");
        assertTrue(lines[0].startsWith("#"));
        assertTrue(List.of(lines).contains("VERSION 0.7"));
        assertTrue(List.of(lines).contains("FIELDS x y z normal_x normal_y normal_z rgb intensity"));
        assertTrue(List.of(lines).contains("SIZE 4 4 4 4 4 4 4 4"));
        assertTrue(List.of(lines).contains("TYPE F F F F F F F F"));
        assertTrue(List.of(lines).contains("COUNT 1 1 1 1 1 1 1 1"));
        assertTrue(List.of(lines).contains("WIDTH 3"));
        assertTrue(List.of(lines).contains("HEIGHT 1"));
        assertTrue(List.of(lines).contains("VIEWPOINT 0 0 0 1 0 0 0"));
        assertTrue(List.of(lines).contains("POINTS 3"));
        assertTrue(List.of(lines).contains("DATA ascii"));
        assertEquals("1.0 2.0 3.0 0.0 0.0 1.0 16711680 0.5", lines[lines.length - POINT_COUNT]);
    }

    /**
     * Checks that alpha is written as an unsigned {@code rgba} field.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSomeAlphaIsNotOpaque_writesRgbaUnsigned() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.setColorComponents(RGBA_COMPONENTS);
        chunk.setColorData(RGBA.clone());
        final var out = new ByteArrayOutputStream();

        new PCDWriter(createLoader(chunk), out).write();

        final var text = new String(out.toByteArray(), StandardCharsets.ISO_8859_1);
        assertTrue(text.contains("FIELDS x y z rgba\n"));
        assertTrue(text.contains("TYPE F F F U\n"));
        assertTrue(text.contains("DATA binary\n"));
    }

    /**
     * Checks that opaque RGBA colors are written as {@code rgb}.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAlphaIsOpaque_writesRgb() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.setColorComponents(RGBA_COMPONENTS);
        chunk.setColorData(new short[]{1, 2, 3, 255, 4, 5, 6, 255, 7, 8, 9, 255});
        final var out = new ByteArrayOutputStream();

        new PCDWriter(createLoader(chunk), out).write();

        assertTrue(new String(out.toByteArray(), StandardCharsets.ISO_8859_1).contains("FIELDS x y z rgb\n"));
    }

    /**
     * Checks that a non-zero origin writes 8-byte coordinates that keep the large values.
     *
     * @param mode storage mode.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(PCDStorageMode.class)
    void write_whenOriginIsNotZero_writesEightByteCoordinates(final PCDStorageMode mode) throws Exception {
        final var file = tempDir.resolve("origin.pcd").toFile();
        final var writer = new PCDWriter(createLoader(cloud(COORDINATES)), file);
        writer.setStorageMode(mode);
        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);

        writer.write();

        final var text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.ISO_8859_1);
        assertTrue(text.contains("SIZE 8 8 8\n"));
        assertTrue(text.contains("TYPE F F F\n"));
        final var loader = new PCDLoader(file);
        loader.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);
        final var chunks = readAll(loader);
        assertArrayEquals(COORDINATES, chunks.getFirst().getVerticesCoordinatesData(), ABSOLUTE_ERROR);
        final var unshifted = new PCDLoader(file);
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
        final var iterator = mock(DataChunkIterator.class);
        when(iterator.hasNext()).thenReturn(true, false);
        when(iterator.next()).thenReturn(cloud(COORDINATES));
        when(source.load()).thenAnswer(invocation -> {
            source.resolveOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);
            return iterator;
        });
        final var out = new ByteArrayOutputStream();

        new PCDWriter(source, out).write();

        assertTrue(new String(out.toByteArray(), StandardCharsets.ISO_8859_1).contains("SIZE 8 8 8\n"));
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
        final var file = tempDir.resolve("mesh.pcd").toFile();
        final var writer = new PCDWriter(createLoader(chunk), file);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TRIANGLES), writer.getLostFeatures());
        final var read = read(file).getFirst();
        assertEquals(PrimitiveType.POINTS, read.getPrimitiveType());
        assertArrayEquals(COORDINATES, read.getVerticesCoordinatesData(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that the features that PCD cannot hold are reported and that strict mode throws.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFeaturesAreLost_reportsThemAndStrictThrows() throws Exception {
        final var lines = cloud(COORDINATES);
        lines.setPrimitiveType(PrimitiveType.LINES);
        lines.setIndicesData(new int[]{0, 1});
        final var writer = new PCDWriter(createLoader(lines), tempDir.resolve("lines.pcd").toFile());

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.LINES), writer.getLostFeatures());

        final var strict = new PCDWriter(createLoader(lines), tempDir.resolve("strict.pcd").toFile());
        strict.setStrict(true);
        assertThrows(LostDataException.class, strict::write);
    }

    /**
     * Checks that white space of an attribute name becomes an underscore.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNameHasWhiteSpace_replacesItWithUnderscore() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.addVertexAttribute(new VertexAttribute("scan angle\trank", 1, SCALARS.clone()));
        final var file = tempDir.resolve("names.pcd").toFile();

        new PCDWriter(createLoader(chunk), file).write();

        final var read = read(file).getFirst();
        assertNotNull(read.getVertexAttribute("scan_angle_rank"));
        assertArrayEquals(SCALARS, read.getVertexAttribute("scan_angle_rank").getValues(), ABSOLUTE_ERROR);
    }

    /**
     * Checks that a name that repeats after replacing white space is rejected and the file is not left behind.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNamesRepeatAfterReplacement_throwsGeometryDataException() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.addVertexAttribute(new VertexAttribute("a b", 1, SCALARS.clone()));
        chunk.addVertexAttribute(new VertexAttribute("a_b", 1, SCALARS.clone()));
        final var file = tempDir.resolve("repeated.pcd").toFile();
        final var writer = new PCDWriter(createLoader(chunk), file);

        assertThrows(GeometryDataException.class, writer::write);
        assertFalse(file.exists());
    }

    /**
     * Checks that an attribute named like a coordinate is rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenAttributeIsNamedX_throwsGeometryDataException() throws Exception {
        final var chunk = cloud(COORDINATES);
        chunk.addVertexAttribute(new VertexAttribute("x", 1, SCALARS.clone()));
        final var writer = new PCDWriter(createLoader(chunk), new ByteArrayOutputStream());

        assertThrows(GeometryDataException.class, writer::write);
    }

    /**
     * Checks that chunks with different data are completed, that values that are not numbers survive and that
     * progress is notified.
     *
     * @param mode storage mode.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(PCDStorageMode.class)
    void write_whenChunksDiffer_completesMissingDataAndNotifiesProgress(final PCDStorageMode mode)
            throws Exception {
        final var first = cloud(COORDINATES);
        final var second = cloud(new float[]{10.0f, 11.0f, 12.0f});
        second.setNormalsData(new float[]{0.0f, 1.0f, 0.0f});
        second.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{Float.NaN}));
        final var file = tempDir.resolve("chunks.pcd").toFile();
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new PCDWriter(createLoader(first, second), file, listener);
        writer.setStorageMode(mode);

        writer.write();

        verify(listener, atLeastOnce()).onWriteProgressChange(any(), anyFloat());
        final var chunks = read(file);
        final var all = new ArrayList<Float>();
        final var intensities = new ArrayList<Float>();
        for (final var chunk : chunks) {
            for (final var value : chunk.getVerticesCoordinatesData()) {
                all.add(value);
            }
            for (final var value : chunk.getVertexAttribute(INTENSITY).getValues()) {
                intensities.add(value);
            }
        }
        assertEquals(POINT_COUNT + 1, all.size() / POINT_COUNT);
        assertEquals(0.0f, intensities.getFirst());
        assertEquals(POINT_COUNT + 1, intensities.size());
        assertTrue(Float.isNaN(intensities.getLast()));
    }

    /**
     * Checks that more points than a block are written and read back in both modes.
     *
     * @param mode storage mode.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @EnumSource(PCDStorageMode.class)
    void write_whenManyPoints_writesAllOfThem(final PCDStorageMode mode) throws Exception {
        final var coordinates = new float[3 * LARGE_COUNT];
        for (var i = 0; i < coordinates.length; i++) {
            coordinates[i] = i * 0.25f;
        }
        final var file = tempDir.resolve("large.pcd").toFile();
        final var writer = new PCDWriter(createLoader(cloud(coordinates)), file);
        writer.setStorageMode(mode);

        writer.write();

        var count = 0;
        for (final var chunk : read(file)) {
            count += chunk.getVerticesCoordinatesData().length / POINT_COUNT;
        }
        assertEquals(LARGE_COUNT, count);
    }

    /**
     * Gets the arguments of the round trip of every combination.
     *
     * @return arguments.
     */
    private static Stream<Arguments> combinations() {
        final var result = new ArrayList<Arguments>();
        for (final var mode : PCDStorageMode.values()) {
            for (final var normals : new boolean[]{false, true}) {
                for (final var attributes : new boolean[]{false, true}) {
                    result.add(Arguments.of(mode, normals, null, 0, attributes));
                    result.add(Arguments.of(mode, normals, RGB, RGB_COMPONENTS, attributes));
                    result.add(Arguments.of(mode, normals, RGBA, RGBA_COMPONENTS, attributes));
                }
            }
        }
        return result.stream();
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
        final var iterator = mock(DataChunkIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        doReturn(iterator).when(loader).load();
        return loader;
    }

    /**
     * Reads a PCD file with a loader that keeps the coordinates of the file.
     *
     * @param file file to read.
     * @return chunks.
     * @throws Exception if something fails.
     */
    private static List<DataChunk> read(final File file) throws Exception {
        final var loader = new PCDLoader(file);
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
    private static List<DataChunk> readAll(final PCDLoader loader) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        loader.close();
        return chunks;
    }
}
