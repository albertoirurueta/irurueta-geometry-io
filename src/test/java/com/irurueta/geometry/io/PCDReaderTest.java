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

import com.irurueta.geometry.io.internal.pcd.PCDDataKind;
import com.irurueta.geometry.io.internal.pcd.PCDField;
import com.irurueta.geometry.io.internal.pcd.PCDHeader;
import com.irurueta.geometry.io.internal.pcd.PCDLzf;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link PCDReader}.
 */
class PCDReaderTest {

    /**
     * Error tolerance when comparing floating point values.
     */
    private static final float ERROR = 1e-5f;

    /**
     * Error tolerance of coordinates recovered with the origin.
     */
    private static final double ORIGIN_ERROR = 1e-3;

    /**
     * Number of points of the generated clouds.
     */
    private static final int POINTS = 5;

    /**
     * Maximum number of points of a chunk in the tests of chunks.
     */
    private static final int MAX_IN_CHUNK = 2;

    /**
     * Value of a coordinate that needs an origin.
     */
    private static final double UTM_X = 500123.456;

    /**
     * Value of a coordinate that needs an origin.
     */
    private static final double UTM_Y = 4500987.654;

    /**
     * Value of a coordinate that needs an origin.
     */
    private static final double UTM_Z = 1234.5;

    /**
     * Colour used in the tests of colours.
     */
    private static final int COLOR = 0x00FF8040;

    /**
     * Name of the intensity attribute.
     */
    private static final String INTENSITY = "intensity";

    /**
     * Name of the tests files.
     */
    private static final String FILE_NAME = "cloud.pcd";

    /**
     * Number of components of an RGB colour.
     */
    private static final int RGB_COMPONENTS = 3;

    /**
     * Number of components of an RGBA colour.
     */
    private static final int RGBA_COMPONENTS = 4;

    /**
     * Maximum value of a colour channel.
     */
    private static final int MAX_CHANNEL = 0xFF;

    /**
     * Expected minimum X of the basic cloud.
     */
    private static final float MIN_X = 0.5f;

    /**
     * Expected maximum X of the basic cloud.
     */
    private static final float MAX_X = 4.5f;

    /**
     * Expected maximum Y of the basic cloud.
     */
    private static final float MAX_Y = 8.0f;

    /**
     * Expected minimum Z of the basic cloud.
     */
    private static final float MIN_Z = -4.0f;

    /**
     * Expected number of chunks when the points are split.
     */
    private static final int CHUNKS = 3;

    /**
     * End index (exclusive) of the second colour in an array of colours.
     */
    private static final int SECOND_COLOR_END = 6;

    /**
     * Start index of the fourth colour in an array of colours.
     */
    private static final int FOURTH_COLOR_START = 9;

    /**
     * End index (exclusive) of the fourth colour in an array of colours.
     */
    private static final int FOURTH_COLOR_END = 12;

    /**
     * End index (exclusive) of the fifth colour in an array of colours.
     */
    private static final int FIFTH_COLOR_END = 15;

    /**
     * Expected intensity of the second point of the second chunk.
     */
    private static final float SECOND_INTENSITY = 1.5f;

    /**
     * Lead byte of a three bytes UTF-8 sequence.
     */
    private static final int OVERLONG_LEAD = 0xE0;

    /**
     * Size in bytes of a double.
     */
    private static final int DOUBLE_SIZE = 8;

    /**
     * Size in bytes of a float.
     */
    private static final int FLOAT_SIZE = 4;

    /**
     * Bit shift of the red channel in a packed colour.
     */
    private static final int RED_SHIFT = 16;

    /**
     * Bit shift of the green channel in a packed colour.
     */
    private static final int GREEN_SHIFT = 8;

    /**
     * X component of the normals of the basic cloud.
     */
    private static final float NORMAL_X = 0.5f;

    /**
     * Y component of the normals of the basic cloud.
     */
    private static final float NORMAL_Y = 0.25f;

    /**
     * Maximum magnitude written as an integer in text.
     */
    private static final double MAX_INTEGRAL = 1e15;

    /**
     * Temporary folder of the tests.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that the constructors set the file, the listener and the maximum number of vertices.
     *
     * @throws IOException if the test files cannot be written.
     */
    @Test
    void constructor_whenArgumentsGiven_setsThem() throws IOException {
        final var file = writeFile(basicBytes(PCDDataKind.ASCII));
        final var listener = mock(GeometryReaderListener.class);

        assertFalse(new PCDReader().isReady());
        assertFalse(new PCDReader(MAX_IN_CHUNK).isReady());
        assertTrue(new PCDReader(file).isReady());
        assertTrue(new PCDReader(file, MAX_IN_CHUNK).isReady());
        assertFalse(new PCDReader(listener).isReady());
        assertFalse(new PCDReader(listener, MAX_IN_CHUNK).isReady());
        assertTrue(new PCDReader(file, listener).isReady());
        assertTrue(new PCDReader(file, listener, MAX_IN_CHUNK).isReady());
        assertThrows(IllegalArgumentException.class, () -> new PCDReader(0));
    }

    /**
     * Checks the format and the defaults.
     */
    @Test
    void getGeometryFormat_whenCalled_returnsPcd() {
        final var reader = new PCDReader();
        assertEquals(GeometryFormat.PCD, reader.getGeometryFormat());
        assertTrue(reader.isExtraAttributesEnabled());
        assertNull(reader.getTemporaryFolder());
    }

    /**
     * Checks that the setters store their values and that a file is needed to read.
     *
     * @throws Exception if a test file cannot be written.
     */
    @Test
    void setters_whenCalled_storeValues() throws Exception {
        final var reader = new PCDReader();
        reader.setExtraAttributesEnabled(false);
        reader.setTemporaryFolder(tempDir.toFile());

        assertFalse(reader.isExtraAttributesEnabled());
        assertEquals(tempDir.toFile(), reader.getTemporaryFolder());
        assertThrows(NotReadyException.class, reader::read);
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that the setters are rejected while reading.
     *
     * @throws Exception if a test file cannot be written.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.ASCII)));
        reader.read();

        assertThrows(LockedException.class, () -> reader.setExtraAttributesEnabled(false));
        assertThrows(LockedException.class, () -> reader.setTemporaryFolder(tempDir.toFile()));
        assertThrows(LockedException.class, reader::isValidFile);
        assertThrows(LockedException.class, reader::read);
    }

    /**
     * Checks that the three kinds of data give the same chunk.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenAnyKindOfData_returnsTheSameContent(final PCDDataKind kind) throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(kind)));

        final var chunks = readAll(reader);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertFalse(chunk.isIndicesDataAvailable());
        assertArrayEquals(basicCoordinates(), chunk.getVerticesCoordinatesData(), ERROR);
        assertArrayEquals(basicNormals(), chunk.getNormalsData(), ERROR);
        assertEquals(RGB_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(basicColors(), chunk.getColorData());
        final var intensity = chunk.getVertexAttribute(INTENSITY);
        assertEquals(1, intensity.getComponents());
        assertArrayEquals(basicIntensity(), intensity.getValues(), ERROR);
        assertEquals(MIN_X, chunk.getMinX(), ERROR);
        assertEquals(MAX_X, chunk.getMaxX(), ERROR);
        assertEquals(0.0f, chunk.getMinY(), ERROR);
        assertEquals(MAX_Y, chunk.getMaxY(), ERROR);
        assertEquals(MIN_Z, chunk.getMinZ(), ERROR);
        assertEquals(0.0f, chunk.getMaxZ(), ERROR);
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, reader.getOrigin());
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that the three kinds of data give the same chunk with the file access that does not map the file.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenFileIsNotMapped_returnsTheSameContent(final PCDDataKind kind) throws Exception {
        final var reader = new PCDReader();
        reader.setFileSizeLimitToKeepInMemory(0);
        reader.setFile(writeFile(basicBytes(kind)));

        final var chunks = readAll(reader);

        assertEquals(1, chunks.size());
        assertArrayEquals(basicCoordinates(), chunks.getFirst().getVerticesCoordinatesData(), ERROR);
        assertArrayEquals(basicColors(), chunks.getFirst().getColorData());
    }

    /**
     * Checks every type and size of coordinates in binary data.
     *
     * @param type type and size of the coordinates, such as {@code F4}.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"I1", "I2", "I4", "I8", "U1", "U2", "U4", "U8", "F4", "F8"})
    void read_whenCoordinatesHaveAnyTypeAndSize_convertsThem(final String type) throws Exception {
        final var signed = type.charAt(0) == 'I';
        final var size = Integer.parseInt(type.substring(1));
        final var fields = List.of(field("x", size, type.charAt(0), 1), field("y", size, type.charAt(0), 1),
                field("z", size, type.charAt(0), 1), field("w", size, type.charAt(0), 1));
        final var rows = new double[][]{{1, signed ? -2 : 2, 3, 4}, {100, 101, 102, 103}};

        for (final var kind : PCDDataKind.values()) {
            final var reader = new PCDReader(writeFile(build(fields, rows, 2, 1, rows.length, kind)));
            final var chunk = readAll(reader).getFirst();

            assertArrayEquals(new float[]{1, signed ? -2 : 2, 3, 100, 101, 102}, chunk.getVerticesCoordinatesData(),
                    ERROR);
            assertArrayEquals(new float[]{4, 103}, chunk.getVertexAttribute("w").getValues(), ERROR);
        }
    }

    /**
     * Checks that a field with several components is one attribute and that padding is ignored.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenFieldHasSeveralComponentsAndPaddingExists_returnsOneAttribute(final PCDDataKind kind)
            throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("_", 4, 'U', 1), field("y", 4, 'F', 1),
                field("z", 4, 'F', 1), field("hist", 2, 'U', 3));
        final var rows = new double[][]{{1, 0, 2, 3, 7, 8, 9}, {4, 0, 5, 6, 10, 11, 12}};
        final var reader = new PCDReader(writeFile(build(fields, rows, 2, 1, rows.length, kind)));

        final var chunk = readAll(reader).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData(), ERROR);
        assertEquals(1, chunk.getVertexAttributes().size());
        final var hist = chunk.getVertexAttribute("hist");
        assertEquals(RGB_COMPONENTS, hist.getComponents());
        assertArrayEquals(new float[]{7, 8, 9, 10, 11, 12}, hist.getValues(), ERROR);
        assertFalse(chunk.isNormalsDataAvailable());
        assertFalse(chunk.isColorDataAvailable());
    }

    /**
     * Checks that attributes are not returned when they are disabled.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenExtraAttributesAreDisabled_returnsNoAttributes() throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.BINARY)));
        reader.setExtraAttributesEnabled(false);

        final var chunk = readAll(reader).getFirst();

        assertFalse(chunk.areVertexAttributesAvailable());
        assertTrue(chunk.isNormalsDataAvailable());
        assertTrue(chunk.isColorDataAvailable());
    }

    /**
     * Checks that incomplete normals are attributes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenOnlySomeNormalsExist_returnsThemAsAttributes() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1),
                field("normal_x", 4, 'F', 1));
        final var rows = new double[][]{{1, 2, 3, 0.5}};
        final var reader = new PCDReader(writeFile(build(fields, rows, 1, 1, 1, PCDDataKind.BINARY)));

        final var chunk = readAll(reader).getFirst();

        assertFalse(chunk.isNormalsDataAvailable());
        assertArrayEquals(new float[]{0.5f}, chunk.getVertexAttribute("normal_x").getValues(), ERROR);
    }

    /**
     * Checks the colour stored as {@code F} and as {@code U} in the three kinds of data.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenRgbIsFloatOrUnsigned_returnsTheColor(final PCDDataKind kind) throws Exception {
        for (final var type : new char[]{'F', 'U'}) {
            final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1),
                    field("rgb", 4, type, 1));
            final var value = type == 'F' ? Float.intBitsToFloat(COLOR) : COLOR;
            final var rows = new double[][]{{1, 2, 3, value}};
            final var reader = new PCDReader(writeFile(build(fields, rows, 1, 1, 1, kind)));

            final var chunk = readAll(reader).getFirst();

            assertEquals(RGB_COMPONENTS, chunk.getColorComponents());
            assertArrayEquals(new short[]{0xFF, 0x80, 0x40}, chunk.getColorData());
            assertFalse(chunk.areVertexAttributesAvailable());
        }
    }

    /**
     * Checks that {@code rgba} gives four components.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenRgbaExists_returnsFourComponents(final PCDDataKind kind) throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1),
                field("rgba", 4, 'U', 1));
        final var rows = new double[][]{{1, 2, 3, 0x80FF8040L}, {4, 5, 6, 0x00010203L}};
        final var reader = new PCDReader(writeFile(build(fields, rows, 2, 1, 2, kind)));

        final var chunk = readAll(reader).getFirst();

        assertEquals(RGBA_COMPONENTS, chunk.getColorComponents());
        assertArrayEquals(new short[]{0xFF, 0x80, 0x40, 0x80, 1, 2, 3, 0}, chunk.getColorData());
    }

    /**
     * Checks the three forms of {@code rgb} in ASCII files.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenAsciiRgbHasEachForm_returnsTheColor() throws Exception {
        final var bits = Float.toString(Float.intBitsToFloat(COLOR));
        final var lines = new String[]{
                "1 2 3 " + COLOR,
                "1 2 3 " + (double) COLOR,
                "1 2 3 " + String.format(java.util.Locale.ROOT, "%.4e", (double) COLOR),
                "1 2 3 " + bits,
                "1 2 3 0"};
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1),
                field("rgb", 4, 'F', 1));
        final var reader = new PCDReader(writeFile(asciiFile(fields, lines.length, 1, lines.length, lines)));

        final var chunk = readAll(reader).getFirst();

        // the third form has only five digits and loses the low bits
        final var colors = chunk.getColorData();
        assertArrayEquals(new short[]{0xFF, 0x80, 0x40}, Arrays.copyOfRange(colors, 0, RGB_COMPONENTS));
        assertArrayEquals(new short[]{0xFF, 0x80, 0x40}, Arrays.copyOfRange(colors, RGB_COMPONENTS, SECOND_COLOR_END));
        assertEquals(MAX_CHANNEL, colors[SECOND_COLOR_END]);
        assertArrayEquals(new short[]{0xFF, 0x80, 0x40},
                Arrays.copyOfRange(colors, FOURTH_COLOR_START, FOURTH_COLOR_END));
        assertArrayEquals(new short[]{0, 0, 0}, Arrays.copyOfRange(colors, FOURTH_COLOR_END, FIFTH_COLOR_END));
    }

    /**
     * Checks that 8-byte coordinates with a large origin keep their precision.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenCoordinatesAreLarge_subtractsTheOrigin(final PCDDataKind kind) throws Exception {
        final var file = writeFile(build(utmFields(), utmRows(), 2, 1, 2, kind));
        final var reader = new PCDReader(file);

        final var chunk = readAll(reader).getFirst();

        final var origin = reader.getOrigin();
        assertEquals(Math.floor(UTM_X), origin[0]);
        assertEquals(Math.floor(UTM_Y), origin[1]);
        assertEquals(0.0, origin[2]);
        final var coords = chunk.getVerticesCoordinatesData();
        assertEquals(UTM_X, (double) coords[0] + origin[0], ORIGIN_ERROR);
        assertEquals(UTM_Y, (double) coords[1] + origin[1], ORIGIN_ERROR);
        assertEquals(UTM_Z, (double) coords[2] + origin[2], ORIGIN_ERROR);
        assertEquals(UTM_X + 1.0, (double) coords[3] + origin[0], ORIGIN_ERROR);
    }

    /**
     * Checks a fixed origin and no origin.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenOriginIsFixedOrDisabled_usesIt() throws Exception {
        final var file = writeFile(build(utmFields(), utmRows(), 2, 1, 2, PCDDataKind.BINARY));
        final var reader = new PCDReader(file);

        reader.setOrigin(UTM_X, UTM_Y, 0.0);
        var chunk = readAll(reader).getFirst();
        assertArrayEquals(new double[]{UTM_X, UTM_Y, 0.0}, reader.getOrigin());
        assertEquals(0.0f, chunk.getVerticesCoordinatesData()[0], ERROR);
        assertEquals(0.0f, chunk.getVerticesCoordinatesData()[1], ERROR);

        reader.clearOrigin();
        reader.setOriginSubtracted(false);
        chunk = readAll(reader).getFirst();
        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, reader.getOrigin());
        assertEquals((float) UTM_X, chunk.getVerticesCoordinatesData()[0]);
    }

    /**
     * Checks that points that are not finite are skipped.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenPointsAreNotFinite_skipsThem(final PCDDataKind kind) throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var nan = Double.NaN;
        final var rows = new double[][]{{nan, nan, nan}, {1, 2, 3}, {Double.POSITIVE_INFINITY, 0, 0}, {4, 5, 6},
                {nan, nan, nan}};
        final var reader = new PCDReader(writeFile(build(fields, rows, rows.length, 1, rows.length, kind)));

        final var chunks = readAll(reader);

        assertEquals(1, chunks.size());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunks.getFirst().getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Checks that a cloud without valid points gives an empty chunk and finishes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenNoPointIsValidOrThereAreNoPoints_returnsOneEmptyChunk() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var nan = Double.NaN;
        for (final var kind : PCDDataKind.values()) {
            final var allNan = new PCDReader(writeFile(build(fields, new double[][]{{nan, nan, nan}}, 1, 1, 1, kind)));
            final var empty = new PCDReader(writeFile(build(fields, new double[0][], 0, 1, 0, kind)));

            for (final var reader : List.of(allNan, empty)) {
                final var chunks = readAll(reader);
                assertEquals(1, chunks.size());
                assertEquals(0, chunks.getFirst().getVerticesCoordinatesData().length);
                assertFalse(reader.isLocked());
            }
        }
    }

    /**
     * Checks that organised clouds are read as a list of points.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCloudIsOrganised_readsAllPoints() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var rows = new double[][]{{0, 0, 0}, {1, 0, 0}, {2, 0, 0}, {0, 1, 0}, {1, 1, 0}, {2, 1, 0}};
        final var reader = new PCDReader(writeFile(build(fields, rows, 3, 2, rows.length, PCDDataKind.BINARY)));

        final var chunk = readAll(reader).getFirst();

        assertEquals(rows.length * 3, chunk.getVerticesCoordinatesData().length);
        assertEquals(2.0f, chunk.getMaxX(), ERROR);
        assertEquals(1.0f, chunk.getMaxY(), ERROR);
    }

    /**
     * Checks that points are split in chunks, with progress and end notifications.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenThereAreMoreThanTheMaximumInAChunk_returnsSeveralChunks(final PCDDataKind kind)
            throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var reader = new PCDReader(writeFile(basicBytes(kind)), listener, MAX_IN_CHUNK);

        final var chunks = readAll(reader);

        assertEquals(CHUNKS, chunks.size());
        assertEquals(MAX_IN_CHUNK * 3, chunks.get(0).getVerticesCoordinatesData().length);
        assertEquals(MAX_IN_CHUNK * 3, chunks.get(1).getVerticesCoordinatesData().length);
        assertEquals(RGB_COMPONENTS, chunks.get(2).getVerticesCoordinatesData().length);
        assertEquals(MAX_X, chunks.get(2).getMinX(), ERROR);
        assertEquals(SECOND_INTENSITY, chunks.get(1).getVertexAttribute(INTENSITY).getValues()[1], ERROR);
        verify(listener).onReadStart(reader);
        verify(listener).onReadEnd(reader);
        verify(listener, atLeastOnce()).onReadProgressChange(eq(reader), anyFloat());
        verify(listener).onReadProgressChange(reader, 1.0f);
    }

    /**
     * Checks that a reader can read again after finishing and after an abandoned reading.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void read_whenCalledTwice_returnsTheSameContent(final PCDDataKind kind) throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(kind)), MAX_IN_CHUNK);

        final var first = readAll(reader);
        final var second = readAll(reader);

        assertEquals(first.size(), second.size());
        for (var i = 0; i < first.size(); i++) {
            assertArrayEquals(first.get(i).getVerticesCoordinatesData(), second.get(i).getVerticesCoordinatesData());
        }
    }

    /**
     * Checks that the iterator cannot be used after its last chunk.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.ASCII)));
        final var iterator = reader.read();
        iterator.next();

        assertFalse(iterator.hasNext());
        assertThrows(NotAvailableException.class, iterator::next);
    }

    /**
     * Checks that the iterator fails once the reader is closed.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenReaderIsClosed_throwsIOException() throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.ASCII)));
        final var iterator = reader.read();
        reader.close();

        assertThrows(IOException.class, iterator::next);
    }

    /**
     * Checks that the temporary file is deleted when reading finishes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCompressedDataFinishes_deletesTheTemporaryFile() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("tmp"));
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.BINARY_COMPRESSED)), MAX_IN_CHUNK);
        reader.setTemporaryFolder(folder.toFile());

        final var iterator = reader.read();
        assertEquals(1, countFiles(folder));
        iterator.next();
        assertEquals(1, countFiles(folder));
        iterator.next();
        iterator.next();

        assertEquals(0, countFiles(folder));
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that the temporary file is deleted when the reader is closed or reading is abandoned.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCompressedReadIsAbandonedOrClosed_deletesTheTemporaryFile() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("tmp"));
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.BINARY_COMPRESSED)), MAX_IN_CHUNK);
        reader.setTemporaryFolder(folder.toFile());

        reader.read().next();
        assertEquals(1, countFiles(folder));
        reader.abandonReading();
        assertEquals(0, countFiles(folder));
        assertFalse(reader.isLocked());

        reader.read();
        assertEquals(1, countFiles(folder));
        reader.close();
        assertEquals(0, countFiles(folder));
    }

    /**
     * Checks that the default temporary folder is used when none is set.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenNoTemporaryFolderIsSet_usesTheDefaultOne() throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(PCDDataKind.BINARY_COMPRESSED)));

        assertEquals(1, readAll(reader).size());
    }

    /**
     * Checks that a corrupted compressed block deletes the temporary file and unlocks the reader.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCompressedBlockIsCorrupted_throwsGeometryDataExceptionAndDeletesTheFile() throws Exception {
        final var folder = Files.createDirectory(tempDir.resolve("tmp"));
        final var bytes = basicBytes(PCDDataKind.BINARY_COMPRESSED);
        // a back reference before the start of the output
        final var offset = indexOfData(bytes) + 8;
        bytes[offset] = (byte) OVERLONG_LEAD;
        final var reader = new PCDReader(writeFile(bytes));
        reader.setTemporaryFolder(folder.toFile());

        assertThrows(GeometryDataException.class, reader::read);
        assertEquals(0, countFiles(folder));
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that truncated files are rejected.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(value = PCDDataKind.class, names = {"BINARY", "BINARY_COMPRESSED"})
    void read_whenBinaryDataIsTruncated_throwsGeometryDataException(final PCDDataKind kind) throws Exception {
        final var bytes = basicBytes(kind);
        final var truncated = Arrays.copyOf(bytes, bytes.length - 3);
        final var reader = new PCDReader(writeFile(truncated));

        assertThrows(GeometryDataException.class, reader::read);
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that a file whose data is cut after the compressed sizes is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCompressedDataLacksSizes_throwsGeometryDataException() throws Exception {
        final var bytes = basicBytes(PCDDataKind.BINARY_COMPRESSED);
        final var reader = new PCDReader(writeFile(Arrays.copyOf(bytes, indexOfData(bytes) + 4)));

        assertThrows(GeometryDataException.class, reader::read);
    }

    /**
     * Checks that a compressed block with another uncompressed size is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenUncompressedSizeDoesNotMatch_throwsGeometryDataException() throws Exception {
        final var bytes = basicBytes(PCDDataKind.BINARY_COMPRESSED);
        bytes[indexOfData(bytes) + 4]++;
        final var reader = new PCDReader(writeFile(bytes));

        assertThrows(GeometryDataException.class, reader::read);
    }

    /**
     * Checks that a block that declares more bytes than the file has is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenCompressedSizeExceedsTheFile_throwsGeometryDataException() throws Exception {
        final var bytes = basicBytes(PCDDataKind.BINARY_COMPRESSED);
        bytes[indexOfData(bytes) + 3] = 1;
        final var reader = new PCDReader(writeFile(bytes));

        assertThrows(GeometryDataException.class, reader::read);
    }

    /**
     * Checks that an ASCII file with fewer points than declared is rejected when it is read.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenAsciiHasFewerPointsThanDeclared_throwsGeometryDataException() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var reader = new PCDReader(writeFile(asciiFile(fields, 3, 1, 3, "1 2 3", "", "4 5 6")));
        final var iterator = reader.read();

        assertThrows(GeometryDataException.class, iterator::next);
        assertFalse(reader.isLocked());
    }

    /**
     * Checks the errors of the values of an ASCII file.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenAsciiValuesAreInvalid_throwsGeometryDataException() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));

        for (final var line : new String[]{"1 2", "1 2 abc", "1 2 -n", "1 2 nanx"}) {
            final var reader = new PCDReader(writeFile(asciiFile(fields, 1, 1, 1, line)));
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that special values and extra columns of an ASCII file are accepted.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenAsciiHasSpecialValuesAndExtraColumns_readsThem() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var file = writeFile(asciiFile(fields, 4, 1, 4, "nan 0 0", "-INF 0 0", "+inf 0 0", "1 2 3 4 5"));
        final var reader = new PCDReader(file);

        final var chunk = readAll(reader).getFirst();

        assertArrayEquals(new float[]{1, 2, 3}, chunk.getVerticesCoordinatesData(), ERROR);
    }

    /**
     * Checks the errors of the header.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenHeaderIsInvalid_throwsGeometryDataException() throws Exception {
        final var noZ = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("w", 4, 'F', 1));
        final var severalX = List.of(field("x", 4, 'F', 2), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var noData = "VERSION .7\nFIELDS x y z\nSIZE 4 4 4\nTYPE F F F\nWIDTH 1\nHEIGHT 1\n";

        final var files = new byte[][]{
                build(noZ, new double[][]{{1, 2, 3}}, 1, 1, 1, PCDDataKind.ASCII),
                build(severalX, new double[][]{{1, 2, 3, 4}}, 1, 1, 1, PCDDataKind.BINARY),
                noData.getBytes(StandardCharsets.US_ASCII),
                new byte[0]};
        for (final var bytes : files) {
            final var reader = new PCDReader(writeFile(bytes));

            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a size that does not fit in the file is rejected.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void read_whenPointsAreTooMany_throwsGeometryDataException() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("z", 4, 'F', 1));
        final var hugeBinary = build(fields, new double[][]{{1, 2, 3}}, 1, 1, Long.MAX_VALUE / 4,
                PCDDataKind.BINARY);
        final var hugeCompressed = build(fields, new double[][]{{1, 2, 3}}, 1, 1, Long.MAX_VALUE / 4,
                PCDDataKind.BINARY_COMPRESSED);

        assertThrows(GeometryDataException.class, () -> new PCDReader(writeFile(hugeBinary)).read());
        assertThrows(GeometryDataException.class, () -> new PCDReader(writeFile(hugeCompressed)).read());
    }

    /**
     * Checks that valid files of the three kinds are detected and can be read afterwards.
     *
     * @param kind kind of data.
     * @throws Exception if the test fails.
     */
    @ParameterizedTest
    @EnumSource(PCDDataKind.class)
    void isValidFile_whenFileIsPcd_returnsTrue(final PCDDataKind kind) throws Exception {
        final var reader = new PCDReader(writeFile(basicBytes(kind)));

        assertTrue(reader.isValidFile());
        assertTrue(reader.isValidFile());
        assertEquals(1, readAll(reader).size());
    }

    /**
     * Checks that other files are not valid.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void isValidFile_whenFileIsNotPcd_returnsFalse() throws Exception {
        final var fields = List.of(field("x", 4, 'F', 1), field("y", 4, 'F', 1), field("w", 4, 'F', 1));
        final var invalid = new byte[][]{
                new byte[0],
                new byte[]{0, 1, 2, 3, 4},
                new byte[]{'a', 127, 'b'},
                "1 2 3\n4 5 6\n".getBytes(StandardCharsets.US_ASCII),
                "# only comments\n\n".getBytes(StandardCharsets.US_ASCII),
                "VERSION 0.7\nFIELDS x y z\n".getBytes(StandardCharsets.US_ASCII),
                build(fields, new double[][]{{1, 2, 3}}, 1, 1, 1, PCDDataKind.ASCII)};

        for (final var bytes : invalid) {
            final var reader = new PCDReader(writeFile(bytes));
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a file is needed to validate.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var reader = new PCDReader();

        assertThrows(IOException.class, reader::isValidFile);
    }

    /**
     * Checks that a header whose first line is a keyword and short files are valid.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void isValidFile_whenHeaderStartsWithKeywordOrIsShort_returnsTrue() throws Exception {
        final var text = "FIELDS x y z\nSIZE 4 4 4\nTYPE F F F\nWIDTH 1\nDATA ascii\n1 2 3\n";

        assertTrue(new PCDReader(writeFile(text.getBytes(StandardCharsets.US_ASCII))).isValidFile());
        assertTrue(new PCDReader(writeFile(text.replace("FIELDS", "COLUMNS")
                .getBytes(StandardCharsets.US_ASCII))).isValidFile());
    }

    /**
     * Creates a field.
     *
     * @param name  name of the field.
     * @param size  size in bytes of a value.
     * @param type  type of the field.
     * @param count number of values.
     * @return the field.
     */
    private static PCDField field(final String name, final int size, final char type, final int count) {
        return new PCDField(name, size, type, count, 0);
    }

    /**
     * Gets the fields of the clouds with large coordinates.
     *
     * @return the fields.
     */
    private static List<PCDField> utmFields() {
        return List.of(field("x", DOUBLE_SIZE, 'F', 1), field("y", DOUBLE_SIZE, 'F', 1),
                field("z", DOUBLE_SIZE, 'F', 1));
    }

    /**
     * Gets the points of the clouds with large coordinates.
     *
     * @return the points.
     */
    private static double[][] utmRows() {
        return new double[][]{{UTM_X, UTM_Y, UTM_Z}, {UTM_X + 1.0, UTM_Y + 1.0, UTM_Z + 1.0}};
    }

    /**
     * Gets the fields of the basic cloud.
     *
     * @return the fields.
     */
    private static List<PCDField> basicFields() {
        return List.of(field("x", FLOAT_SIZE, 'F', 1), field("y", FLOAT_SIZE, 'F', 1), field("z", FLOAT_SIZE, 'F', 1),
                field("normal_x", FLOAT_SIZE, 'F', 1), field("normal_y", FLOAT_SIZE, 'F', 1),
                field("normal_z", FLOAT_SIZE, 'F', 1),
                field("rgb", FLOAT_SIZE, 'F', 1), field(INTENSITY, FLOAT_SIZE, 'F', 1));
    }

    /**
     * Gets the file of the basic cloud.
     *
     * @param kind kind of data.
     * @return the bytes of the file.
     * @throws IOException if the file cannot be built.
     */
    private static byte[] basicBytes(final PCDDataKind kind) throws IOException {
        final var rows = new double[POINTS][];
        for (var i = 0; i < POINTS; i++) {
            final var color = ((i * 10) << RED_SHIFT) | ((i * 20) << GREEN_SHIFT) | (255 - i);
            rows[i] = new double[]{i + 0.5, 2.0 * i, -i, 0.5, 0.25, i, Float.intBitsToFloat(color), i * 0.5};
        }
        return build(basicFields(), rows, POINTS, 1, POINTS, kind);
    }

    /**
     * Gets the coordinates of the basic cloud.
     *
     * @return the coordinates.
     */
    private static float[] basicCoordinates() {
        final var result = new float[POINTS * 3];
        for (var i = 0; i < POINTS; i++) {
            result[3 * i] = i + 0.5f;
            result[3 * i + 1] = 2.0f * i;
            result[3 * i + 2] = -i;
        }
        return result;
    }

    /**
     * Gets the normals of the basic cloud.
     *
     * @return the normals.
     */
    private static float[] basicNormals() {
        final var result = new float[POINTS * 3];
        for (var i = 0; i < POINTS; i++) {
            result[3 * i] = NORMAL_X;
            result[3 * i + 1] = NORMAL_Y;
            result[3 * i + 2] = i;
        }
        return result;
    }

    /**
     * Gets the colours of the basic cloud.
     *
     * @return the colours.
     */
    private static short[] basicColors() {
        final var result = new short[POINTS * 3];
        for (var i = 0; i < POINTS; i++) {
            result[3 * i] = (short) (i * 10);
            result[3 * i + 1] = (short) (i * 20);
            result[3 * i + 2] = (short) (255 - i);
        }
        return result;
    }

    /**
     * Gets the intensities of the basic cloud.
     *
     * @return the intensities.
     */
    private static float[] basicIntensity() {
        final var result = new float[POINTS];
        for (var i = 0; i < POINTS; i++) {
            result[i] = i * 0.5f;
        }
        return result;
    }

    /**
     * Builds a PCD file.
     *
     * @param fields fields of the file.
     * @param rows   values of each point, with all the components of every field.
     * @param width  width of the cloud.
     * @param height height of the cloud.
     * @param points number of points declared in the header.
     * @param kind   kind of data.
     * @return the bytes of the file.
     * @throws IOException if the file cannot be built.
     */
    private static byte[] build(final List<PCDField> fields, final double[][] rows, final long width,
                                final long height, final long points, final PCDDataKind kind) throws IOException {
        final var header = header(fields, width, height, points, kind);
        final var out = new ByteArrayOutputStream();
        out.write(header);
        switch (kind) {
            case ASCII -> {
                for (final var row : rows) {
                    final var line = new StringBuilder();
                    for (var i = 0; i < row.length; i++) {
                        line.append(i > 0 ? " " : "").append(asciiValue(row[i]));
                    }
                    out.write(line.append('\n').toString().getBytes(StandardCharsets.US_ASCII));
                }
            }
            case BINARY -> {
                for (final var row : rows) {
                    out.write(record(fields, row));
                }
            }
            default -> {
                final var data = columnMajor(fields, rows);
                final var compressed = PCDLzf.encode(data);
                final var sizes = ByteBuffer.allocate(DOUBLE_SIZE).order(ByteOrder.LITTLE_ENDIAN);
                sizes.putInt(compressed.length).putInt(data.length);
                out.write(sizes.array());
                out.write(compressed);
            }
        }
        return out.toByteArray();
    }

    /**
     * Builds an ASCII file with the given lines.
     *
     * @param fields fields of the file.
     * @param width  width of the cloud.
     * @param height height of the cloud.
     * @param points number of points declared in the header.
     * @param lines  lines of data.
     * @return the bytes of the file.
     * @throws IOException if the file cannot be built.
     */
    private static byte[] asciiFile(final List<PCDField> fields, final long width, final long height,
                                    final long points, final String... lines) throws IOException {
        final var out = new ByteArrayOutputStream();
        out.write(header(fields, width, height, points, PCDDataKind.ASCII));
        out.write((String.join("\n", lines) + "\n").getBytes(StandardCharsets.US_ASCII));
        return out.toByteArray();
    }

    /**
     * Builds a header.
     *
     * @param fields fields of the file.
     * @param width  width of the cloud.
     * @param height height of the cloud.
     * @param points number of points declared in the header.
     * @param kind   kind of data.
     * @return the bytes of the header.
     * @throws IOException if the header cannot be built.
     */
    private static byte[] header(final List<PCDField> fields, final long width, final long height, final long points,
                                 final PCDDataKind kind) throws IOException {
        try {
            final var out = new ByteArrayOutputStream();
            new PCDHeader(fields, width, height, points, kind).write(out);
            return out.toByteArray();
        } catch (final GeometryDataException e) {
            throw new IOException(e);
        }
    }

    /**
     * Formats a value of an ASCII file.
     *
     * @param value value to be formatted.
     * @return the text.
     */
    private static String asciiValue(final double value) {
        if (Double.isNaN(value)) {
            return "nan";
        }
        if (value == Math.rint(value) && Math.abs(value) < MAX_INTEGRAL) {
            return Long.toString((long) value);
        }
        return Double.toString(value);
    }

    /**
     * Builds a binary record.
     *
     * @param fields fields of the file.
     * @param row    values of the record.
     * @return the bytes of the record.
     */
    private static byte[] record(final List<PCDField> fields, final double[] row) {
        final var size = fields.stream().mapToInt(PCDField::bytes).sum();
        final var buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        var column = 0;
        for (final var field : fields) {
            for (var c = 0; c < field.count(); c++) {
                put(buffer, field, row[column++]);
            }
        }
        return buffer.array();
    }

    /**
     * Builds the data of a {@code binary_compressed} file: all the values of the first field, then those of the
     * second, and so on.
     *
     * @param fields fields of the file.
     * @param rows   values of each point.
     * @return the bytes of the data.
     */
    private static byte[] columnMajor(final List<PCDField> fields, final double[][] rows) {
        final var size = fields.stream().mapToInt(PCDField::bytes).sum() * rows.length;
        final var buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN);
        var column = 0;
        for (final var field : fields) {
            for (final var row : rows) {
                for (var c = 0; c < field.count(); c++) {
                    put(buffer, field, row[column + c]);
                }
            }
            column += field.count();
        }
        return buffer.array();
    }

    /**
     * Writes a value.
     *
     * @param buffer buffer to write to.
     * @param field  field of the value.
     * @param value  value to be written.
     */
    private static void put(final ByteBuffer buffer, final PCDField field, final double value) {
        switch (field.size()) {
            case 1 -> buffer.put((byte) (long) value);
            case 2 -> buffer.putShort((short) (long) value);
            case FLOAT_SIZE -> {
                if (field.type() == 'F') {
                    buffer.putFloat((float) value);
                } else {
                    buffer.putInt((int) (long) value);
                }
            }
            default -> {
                if (field.type() == 'F') {
                    buffer.putDouble(value);
                } else {
                    buffer.putLong((long) value);
                }
            }
        }
    }

    /**
     * Finds the position of the data of a file whose header ends with a {@code DATA} line.
     *
     * @param bytes bytes of the file.
     * @return position of the first byte after the {@code DATA} line.
     */
    private static int indexOfData(final byte[] bytes) {
        final var text = new String(bytes, StandardCharsets.ISO_8859_1);
        final var start = text.indexOf("DATA ");
        return text.indexOf('\n', start) + 1;
    }

    /**
     * Writes a file.
     *
     * @param bytes content of the file.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile(final byte[] bytes) throws IOException {
        final var path = Files.createTempFile(tempDir, "test", FILE_NAME);
        Files.write(path, bytes);
        return path.toFile();
    }

    /**
     * Counts the files of a folder.
     *
     * @param folder folder to be listed.
     * @return number of files.
     * @throws IOException if the folder cannot be listed.
     */
    private static long countFiles(final Path folder) throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.count();
        }
    }

    /**
     * Reads all the chunks of a reader.
     *
     * @param reader reader to be used.
     * @return the chunks.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> readAll(final PCDReader reader) throws Exception {
        final var result = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            result.add(iterator.next());
        }
        return result;
    }
}
