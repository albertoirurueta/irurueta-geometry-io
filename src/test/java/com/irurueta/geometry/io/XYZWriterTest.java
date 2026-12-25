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

import com.irurueta.geometry.io.internal.xyz.XYZLayout;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link XYZWriter}. Files are read back with {@link XYZReader}.
 */
class XYZWriterTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 20260101L;

    /**
     * Name of the output file.
     */
    private static final String OUTPUT_NAME = "output.xyz";

    /**
     * Name of the intensity attribute.
     */
    private static final String INTENSITY = "intensity";

    /**
     * Name of another attribute.
     */
    private static final String SCALAR = "scalar_0";

    /**
     * Tolerance of float comparisons.
     */
    private static final float FLOAT_DELTA = 1e-6f;

    /**
     * Value whose text has an exponent.
     */
    private static final float HUGE_VALUE = 1.0e10f;

    /**
     * Value whose text has an exponent.
     */
    private static final float TINY_VALUE = 1.0e-5f;

    /**
     * Number of decimals below the minimum.
     */
    private static final int BELOW_MINIMUM = -2;

    /**
     * Tolerance of a second pass through float coordinates relative to the origin.
     */
    private static final double ROUND_TRIP_DELTA = 1e-4;

    /**
     * Tolerance of double comparisons.
     */
    private static final double DELTA = 1e-9;

    /**
     * Number of random points.
     */
    private static final int RANDOM_POINTS = 50;

    /**
     * Number of points of the chunks of tests.
     */
    private static final int POINT_COUNT = 3;

    /**
     * Number of components of a color without alpha.
     */
    private static final int RGB = 3;

    /**
     * Number of components of a color with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Number of points of the large chunk of tests.
     */
    private static final int MANY_POINTS = 20000;

    /**
     * Number of columns of the largest layout.
     */
    private static final int TEN_COLUMNS = 10;

    /**
     * Number of decimals of tests.
     */
    private static final int TWO_DECIMALS = 2;

    /**
     * Number of decimals of tests.
     */
    private static final int MAX_DECIMALS_TEST = 15;

    /**
     * UTM-like origin.
     */
    private static final double ORIGIN_X = 500000.0;

    /**
     * UTM-like origin.
     */
    private static final double ORIGIN_Y = 4500000.0;

    /**
     * UTM-like origin.
     */
    private static final double ORIGIN_Z = 25000.0;

    /**
     * Origin that is too large for whole arithmetic with many decimals.
     */
    private static final double HUGE_ORIGIN = 1.0e12;

    /**
     * Fraction added to the origin of the LAS-like source.
     */
    private static final double ORIGIN_FRACTION = 0.5;

    /**
     * Coordinates of three points.
     */
    private static final float[] THREE_POINTS = {0.0f, 1.0f, 2.0f, 3.0f, 4.0f, 5.0f, -1.0f, -2.0f, -3.0f};

    /**
     * Coordinates of the mesh of tests.
     */
    private static final float[] MESH = {0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f, 5.0f, 5.0f, 5.0f};

    /**
     * Normals of three points.
     */
    private static final float[] NORMALS = {0.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f, 0.0f};

    /**
     * Colors of three points.
     */
    private static final short[] COLORS = {10, 20, 30, 40, 50, 60, 70, 80, 90};

    /**
     * Intensities of three points.
     */
    private static final float[] INTENSITIES = {100.0f, 200.5f, 300.25f};

    /**
     * Folder for outputs.
     */
    @TempDir
    private File folder;

    /**
     * Stream where the writers created by {@link #createWriter(GeometryReader)} write.
     */
    private final ByteArrayOutputStream stream = new ByteArrayOutputStream();

    /**
     * Checks that every layout of the mapping is written by default and read back by the reader with equal data.
     *
     * @param intensity true to have intensity.
     * @param colors    true to have colors.
     * @param normals   true to have normals.
     * @param columns   expected columns of the file.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("defaultLayouts")
    void write_whenDefaultColumns_isReadBackWithEqualData(final boolean intensity, final boolean colors,
            final boolean normals, final XYZColumn[] columns) throws Exception {
        final var chunk = chunk(intensity, colors, normals);
        final var output = new File(folder, OUTPUT_NAME);
        final var writer = new XYZWriter(createReader(chunk), output);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var reader = new XYZReader(output);
        final var read = readAll(reader);
        assertArrayEquals(columns, usedColumns(output));
        assertArrayEquals(THREE_POINTS, read.getVerticesCoordinatesData(), FLOAT_DELTA);
        if (normals) {
            assertArrayEquals(NORMALS, read.getNormalsData(), FLOAT_DELTA);
        } else {
            assertFalse(read.isNormalsDataAvailable());
        }
        if (colors) {
            assertArrayEquals(COLORS, read.getColorData());
        } else {
            assertFalse(read.isColorDataAvailable());
        }
        if (intensity) {
            assertArrayEquals(INTENSITIES, read.getVertexAttribute(INTENSITY).getValues(), FLOAT_DELTA);
        } else {
            assertNull(read.getVertexAttribute(INTENSITY));
        }
    }

    /**
     * Checks that intensity and normals without colors are written with the layout of 10 columns, with white colors.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenIntensityAndNormalsWithoutColors_writesWhiteColors() throws Exception {
        final var text = run(createWriter(createReader(chunk(true, false, true))));

        assertEquals("0.0 1.0 2.0 100.0 255 255 255 0.0 0.0 1.0\n3.0 4.0 5.0 200.5 255 255 255 0.0 1.0 0.0\n"
                + "-1.0 -2.0 -3.0 300.25 255 255 255 1.0 0.0 0.0\n", text);
    }

    /**
     * Checks the text of the layout of x y z only.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOnlyCoordinates_writesThreeColumns() throws Exception {
        final var text = run(createWriter(createReader(chunk(false, false, false))));

        assertEquals("0.0 1.0 2.0\n3.0 4.0 5.0\n-1.0 -2.0 -3.0\n", text);
    }

    /**
     * Checks that explicit columns are written in their order and that missing data is written as 0 or 255.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenExplicitColumns_writesThemInOrderWithDefaultsForMissingData() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));
        writer.setColumns(XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.SKIP, XYZColumn.X, XYZColumn.RED,
                XYZColumn.GREEN, XYZColumn.BLUE, XYZColumn.Y, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y,
                XYZColumn.NORMAL_Z);

        final var text = run(writer);

        assertEquals("2.0 0.0 0.0 0.0 255 255 255 1.0 0.0 0.0 0.0\n5.0 0.0 0.0 3.0 255 255 255 4.0 0.0 0.0 0.0\n"
                + "-3.0 0.0 0.0 -1.0 255 255 255 -2.0 0.0 0.0 0.0\n", text);
        assertArrayEquals(new XYZColumn[]{XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.SKIP, XYZColumn.X,
                XYZColumn.RED, XYZColumn.GREEN, XYZColumn.BLUE, XYZColumn.Y, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y,
                XYZColumn.NORMAL_Z}, writer.getColumns());
    }

    /**
     * Checks that explicit columns can drop the data that the file does not need.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenExplicitColumnsAreFewerThanData_dropsTheRest() throws Exception {
        final var writer = createWriter(createReader(chunk(true, true, true)));
        writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);

        assertEquals("0.0 1.0 2.0\n3.0 4.0 5.0\n-1.0 -2.0 -3.0\n", run(writer));
    }

    /**
     * Checks that setting null columns restores the layout of the mapping.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setColumns_whenNull_restoresDetectedLayout() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));
        assertNull(writer.getColumns());
        writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
        assertNotNull(writer.getColumns());

        writer.setColumns((XYZColumn[]) null);

        assertNull(writer.getColumns());
    }

    /**
     * Checks that the columns returned are a copy.
     *
     * @throws Exception if something fails.
     */
    @Test
    void getColumns_whenModified_doesNotChangeWriter() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));
        writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);

        writer.getColumns()[0] = XYZColumn.Z;

        assertEquals(XYZColumn.X, writer.getColumns()[0]);
    }

    /**
     * Checks that columns that are not valid are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setColumns_whenNotValid_throwsIllegalArgumentException() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));

        assertThrows(IllegalArgumentException.class, () -> writer.setColumns(XYZColumn.X, XYZColumn.Y));
        assertThrows(IllegalArgumentException.class,
                () -> writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED));
        assertNull(writer.getColumns());
    }

    /**
     * Checks the supported separators, which are read back by the reader.
     *
     * @param separator separator.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("separators")
    void write_whenSeparator_usesItAndIsReadBack(final char separator) throws Exception {
        final var output = new File(folder, OUTPUT_NAME);
        final var writer = new XYZWriter(createReader(chunk(true, true, true)), output);
        writer.setSeparator(separator);

        writer.write();

        final var reader = new XYZReader(output);
        reader.setSeparators(String.valueOf(separator));
        final var read = readAll(reader);
        assertArrayEquals(THREE_POINTS, read.getVerticesCoordinatesData(), FLOAT_DELTA);
        assertArrayEquals(COLORS, read.getColorData());
        final var firstLine = Files.readAllLines(output.toPath()).getFirst();
        assertEquals(TEN_COLUMNS, firstLine.split(Pattern.quote(String.valueOf(separator))).length);
    }

    /**
     * Checks that separators that could be part of a number are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setSeparator_whenNotValid_throwsIllegalArgumentException() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));

        for (final var invalid : new char[]{'0', '9', '+', '-', '.', 'e', 'X', '\n', '\r', '\u00e9', '\0'}) {
            assertThrows(IllegalArgumentException.class, () -> writer.setSeparator(invalid), "char " + (int) invalid);
        }
        assertEquals(XYZWriter.DEFAULT_SEPARATOR, writer.getSeparator());
    }

    /**
     * Checks the PTS point count header, which the reader skips.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenPointCountHeader_writesCountFirstAndIsReadBack() throws Exception {
        final var output = new File(folder, OUTPUT_NAME);
        final var writer = new XYZWriter(createReader(chunk(true, true, false)), output);
        assertFalse(writer.isPointCountHeader());
        writer.setPointCountHeader(true);
        assertTrue(writer.isPointCountHeader());

        writer.write();

        assertEquals("3\n0.0 1.0 2.0 100.0 10 20 30\n3.0 4.0 5.0 200.5 40 50 60\n-1.0 -2.0 -3.0 300.25 70 80 90\n",
                Files.readString(output.toPath()));
        final var read = readAll(new XYZReader(output));
        assertEquals(POINT_COUNT, read.getVerticesCoordinatesData().length / POINT_COUNT);
        assertArrayEquals(COLORS, read.getColorData());
    }

    /**
     * Checks the number of decimals of coordinates, normals and intensity, with rounding of negative values.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenDecimals_writesFixedNumberOfDecimals() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{1.5f, -0.001f, 0.125f});
        chunk.setNormalsData(new float[]{0.5f, -1.0f, 0.0f});
        chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{7.0f}));
        final var writer = createWriter(createReader(chunk));
        writer.setDecimals(TWO_DECIMALS);
        assertEquals(TWO_DECIMALS, writer.getDecimals());

        final var text = run(writer);

        assertEquals("1.50 0.00 0.13 7.00 255 255 255 0.50 -1.00 0.00\n", text);
    }

    /**
     * Checks that zero decimals keep the decimal point of normals and intensity but not of coordinates.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenZeroDecimals_keepsDecimalPointOnlyInNormalsAndIntensity() throws Exception {
        final var chunk = chunk(true, false, true);
        final var writer = createWriter(createReader(chunk));
        writer.setDecimals(0);

        final var lines = run(writer).split("\n");

        assertEquals("0 1 2 100.0 255 255 255 0.0 0.0 1.0", lines[0]);
        assertEquals("3 4 5 201.0 255 255 255 0.0 1.0 0.0", lines[1]);
        assertEquals("-1 -2 -3 300.0 255 255 255 1.0 0.0 0.0", lines[2]);
    }

    /**
     * Checks that fixed decimals of huge values (beyond whole arithmetic) are still exact.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenDecimalsAndHugeCoordinates_usesExactText() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{0.0f, 0.0f, 0.0f});
        final var writer = createWriter(createReader(chunk));
        writer.setOrigin(HUGE_ORIGIN, -HUGE_ORIGIN, 0.0);
        writer.setDecimals(MAX_DECIMALS_TEST);

        assertEquals("1000000000000.000000000000000 -1000000000000.000000000000000 0.000000000000000\n", run(writer));

        stream.reset();
        final var whole = createWriter(createReader(chunk));
        whole.setOrigin(HUGE_ORIGIN, -HUGE_ORIGIN, 0.0);
        whole.setDecimals(0);

        assertEquals("1000000000000 -1000000000000 0\n", run(whole));
    }

    /**
     * Checks that huge and tiny values are written without exponent and still read back.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenShortestAndExtremeValues_hasNoExponent() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{HUGE_VALUE, TINY_VALUE, 0.0f});
        chunk.setNormalsData(new float[]{HUGE_VALUE, TINY_VALUE, 0.0f});
        final var writer = createWriter(createReader(chunk));

        final var text = run(writer);

        assertFalse(text.contains("E"));
        final var tokens = text.trim().split(" ");
        assertEquals(HUGE_VALUE, Double.parseDouble(tokens[0]), 1.0);
        assertEquals(TINY_VALUE, Double.parseDouble(tokens[1]), DELTA);
        assertEquals("10000000000.0", tokens[3]);
        assertEquals("0.000010", tokens[4]);
    }

    /**
     * Checks that invalid decimals are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setDecimals_whenNotValid_throwsIllegalArgumentException() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));

        assertThrows(IllegalArgumentException.class, () -> writer.setDecimals(BELOW_MINIMUM));
        assertThrows(IllegalArgumentException.class, () -> writer.setDecimals(XYZWriter.MAX_DECIMALS + 1));
        assertEquals(XYZWriter.DEFAULT_DECIMALS, writer.getDecimals());
    }

    /**
     * Checks a line separator of CRLF and that others are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setLineSeparator_whenCrLf_endsLinesWithIt() throws Exception {
        final var writer = createWriter(createReader(chunk(false, false, false)));
        assertEquals("\n", writer.getLineSeparator());
        writer.setLineSeparator("\r\n");

        assertEquals("0.0 1.0 2.0\r\n3.0 4.0 5.0\r\n-1.0 -2.0 -3.0\r\n", run(writer));
        assertEquals("\r\n", writer.getLineSeparator());
        assertThrows(IllegalArgumentException.class, () -> writer.setLineSeparator(null));
        assertThrows(IllegalArgumentException.class, () -> writer.setLineSeparator(""));
        assertThrows(IllegalArgumentException.class, () -> writer.setLineSeparator(" "));
        writer.setLineSeparator("\r");
        assertEquals("\r", writer.getLineSeparator());
    }

    /**
     * Checks that every setter fails while the writer is locked.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var reader = createReader(chunk(false, false, false));
        final var writer = createWriter(reader);
        doAnswer(invocation -> {
            assertThrows(LockedException.class, () -> writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z));
            assertThrows(LockedException.class, () -> writer.setSeparator(','));
            assertThrows(LockedException.class, () -> writer.setPointCountHeader(true));
            assertThrows(LockedException.class, () -> writer.setDecimals(1));
            assertThrows(LockedException.class, () -> writer.setLineSeparator("\r"));
            return iteratorOf(chunk(false, false, false));
        }).when(reader).read();

        writer.write();

        assertNull(writer.getColumns());
        assertEquals(' ', writer.getSeparator());
    }

    /**
     * Checks that coordinates of a LAS-like source (UTM) keep their precision through the origin of the source.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceHasOrigin_addsOriginBackInDouble() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{0.25f, 0.125f, -0.5f});
        final var reader = createPointCloudReader(chunk);
        final var output = new File(folder, OUTPUT_NAME);
        final var writer = new XYZWriter(reader, output);

        writer.write();

        assertEquals("500000.25 4500000.125 24999.5\n", Files.readString(output.toPath()));
        final var read = new XYZReader(output);
        final var readChunk = readAll(read);
        final var origin = read.getOrigin();
        final var coords = readChunk.getVerticesCoordinatesData();
        assertEquals(ORIGIN_X + 0.25, origin[0] + coords[0], DELTA);
        assertEquals(ORIGIN_Y + 0.125, origin[1] + coords[1], DELTA);
        assertEquals(ORIGIN_Z - 0.5, origin[2] + coords[2], DELTA);
    }

    /**
     * Checks that an origin that is set overrides the one of the source.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOriginIsSet_usesIt() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{0.25f, 0.5f, 0.75f});
        final var writer = createWriter(createPointCloudReader(chunk));
        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);

        assertEquals("500000.25 4500000.5 25000.75\n", run(writer));
    }

    /**
     * Checks that UTM coordinates survive a second pass through float coordinates relative to the origin.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenRandomUtmPoints_roundTripsGlobalCoordinates() throws Exception {
        final var random = new Random(SEED);
        final var coords = new float[RANDOM_POINTS * POINT_COUNT];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = (float) (random.nextDouble() * 100.0);
        }
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(coords);
        final var first = new File(folder, "first.xyz");
        final var writer = new XYZWriter(createReader(chunk), first);
        writer.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);
        writer.write();

        final var reader = new XYZReader(first);
        final var read = readAll(reader);
        final var second = new File(folder, "second.xyz");
        final var again = new XYZWriter(reader, second);
        again.write();

        final var firstLines = Files.readAllLines(first.toPath());
        final var secondLines = Files.readAllLines(second.toPath());
        assertEquals(RANDOM_POINTS, firstLines.size());
        for (var i = 0; i < RANDOM_POINTS; i++) {
            final var firstValues = firstLines.get(i).split(" ");
            final var secondValues = secondLines.get(i).split(" ");
            assertEquals(POINT_COUNT, secondValues.length);
            for (var c = 0; c < POINT_COUNT; c++) {
                assertEquals(Double.parseDouble(firstValues[c]), Double.parseDouble(secondValues[c]), ROUND_TRIP_DELTA);
            }
        }
        assertEquals(RANDOM_POINTS, read.getVerticesCoordinatesData().length / POINT_COUNT);
    }

    /**
     * Checks that a mesh is written as its vertices and that its triangles are reported as lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenMesh_writesVerticesAndReportsTriangles() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setVerticesCoordinatesData(MESH);
        chunk.setIndicesData(new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk));

        final var text = run(writer);

        assertEquals("0.0 0.0 0.0\n1.0 0.0 0.0\n0.0 1.0 0.0\n5.0 5.0 5.0\n", text);
        assertEquals(EnumSet.of(GeometryFeature.TRIANGLES), writer.getLostFeatures());
    }

    /**
     * Checks that the data left out by the columns set by the user is reported as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenColumnsOmitData_reportsLostFeatures() throws Exception {
        final var writer = createWriter(createReader(chunk(true, true, true)));
        writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);

        final var text = run(writer);

        assertEquals("0.0 1.0 2.0\n3.0 4.0 5.0\n-1.0 -2.0 -3.0\n", text);
        assertEquals(EnumSet.of(GeometryFeature.VERTEX_COLORS, GeometryFeature.NORMALS,
                GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
    }

    /**
     * Checks that the columns set by the user that hold all the data report nothing as lost.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenColumnsHoldAllData_reportsNothing() throws Exception {
        final var writer = createWriter(createReader(chunk(true, true, true)));
        writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.INTENSITY, XYZColumn.RED,
                XYZColumn.GREEN, XYZColumn.BLUE, XYZColumn.NORMAL_X, XYZColumn.NORMAL_Y, XYZColumn.NORMAL_Z);

        run(writer);

        assertTrue(writer.getLostFeatures().isEmpty());
    }

    /**
     * Checks that a strict writer fails when the columns set by the user leave data out.
     *
     * @throws Exception if the writer cannot be set up.
     */
    @Test
    void write_whenColumnsOmitDataAndStrict_throwsLostDataException() throws Exception {
        final var writer = createWriter(createReader(chunk(false, true, false)));
        writer.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);
    }

    /**
     * Checks that a coordinate that is not finite is written as text when the decimals are set.
     *
     * @throws Exception if writing fails.
     */
    @Test
    void write_whenCoordinateIsNotFiniteAndDecimals_writesItsName() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(new float[]{Float.POSITIVE_INFINITY, Float.NaN, 1.0f});
        final var writer = createWriter(createReader(chunk));
        writer.setDecimals(TWO_DECIMALS);

        assertEquals("Infinity NaN 1.00\n", run(writer));
    }

    /**
     * Checks that a mesh throws in strict mode.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenMeshAndStrict_throwsLostDataException() throws Exception {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setVerticesCoordinatesData(MESH);
        chunk.setIndicesData(new int[]{0, 1, 2});
        final var writer = createWriter(createReader(chunk));
        writer.setStrict(true);

        assertThrows(LostDataException.class, writer::write);
    }

    /**
     * Checks that attributes other than the intensity and the alpha of colors are lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenOtherAttributesAndAlpha_reportsThemAsLost() throws Exception {
        final var chunk = chunk(true, false, false);
        chunk.addVertexAttribute(new VertexAttribute(SCALAR, 1, new float[POINT_COUNT]));
        chunk.setColorComponents(RGBA);
        chunk.setColorData(new short[]{1, 2, 3, 0, 4, 5, 6, 0, 7, 8, 9, 0});
        final var writer = createWriter(createReader(chunk));

        final var text = run(writer);

        assertEquals("0.0 1.0 2.0 100.0 1 2 3\n3.0 4.0 5.0 200.5 4 5 6\n-1.0 -2.0 -3.0 300.25 7 8 9\n", text);
        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES, GeometryFeature.COLOR_ALPHA),
                writer.getLostFeatures());
    }

    /**
     * Checks that names and textures are lost, with points still written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNamedChunk_reportsNamesAsLost() throws Exception {
        final var chunk = chunk(false, false, false);
        chunk.setName("cloud");
        final var writer = createWriter(createReader(chunk));

        run(writer);

        assertEquals(EnumSet.of(GeometryFeature.NAMES), writer.getLostFeatures());
    }

    /**
     * Checks that chunks with different data are completed with 0 (255 for colors).
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunksHaveDifferentData_completesMissingData() throws Exception {
        final var first = new DataChunk();
        first.setPrimitiveType(PrimitiveType.POINTS);
        first.setVerticesCoordinatesData(new float[]{1.0f, 2.0f, 3.0f});
        final var second = new DataChunk();
        second.setPrimitiveType(PrimitiveType.POINTS);
        second.setVerticesCoordinatesData(new float[]{4.0f, 5.0f, 6.0f});
        second.setColorComponents(RGB);
        second.setColorData(new short[]{1, 2, 3});
        second.addVertexAttribute(new VertexAttribute(INTENSITY, 1, new float[]{9.0f}));
        final var writer = createWriter(createReader(first, second));

        assertEquals("1.0 2.0 3.0 0.0 255 255 255\n4.0 5.0 6.0 9.0 1 2 3\n", run(writer));
    }

    /**
     * Checks writing to a file and to a stream with listener notifications.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenFileStreamAndListener_writesAndNotifies() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var out = new ByteArrayOutputStream();
        final var streamWriter = new XYZWriter(createReader(chunk(false, false, false)), out, listener);
        assertTrue(streamWriter.isReady());

        streamWriter.write();

        assertEquals("0.0 1.0 2.0\n3.0 4.0 5.0\n-1.0 -2.0 -3.0\n", out.toString(StandardCharsets.US_ASCII));
        verify(listener, times(1)).onWriteStart(streamWriter);
        verify(listener, times(1)).onWriteEnd(streamWriter);
        verify(listener, times(1)).onWriteProgressChange(streamWriter, 1.0f);
        verify(listener, never()).onFeatureLost(any(), any());

        final var output = new File(folder, OUTPUT_NAME);
        final var fileListener = mock(GeometryWriterListener.class);
        final var fileWriter = new XYZWriter(createReader(chunk(false, false, false)), output, fileListener);
        assertEquals(output, fileWriter.getFile());

        fileWriter.write();

        assertEquals("0.0 1.0 2.0\n3.0 4.0 5.0\n-1.0 -2.0 -3.0\n",
                Files.readString(output.toPath()));
        verify(fileListener, times(1)).onWriteEnd(fileWriter);
    }

    /**
     * Checks that more points than the flush threshold are all written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenManyPoints_writesAllOfThem() throws Exception {
        final var count = MANY_POINTS;
        final var coords = new float[count * POINT_COUNT];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = i;
        }
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(coords);
        final var writer = createWriter(createReader(chunk));

        final var lines = run(writer).split("\n");

        assertEquals(count, lines.length);
        assertEquals("59997.0 59998.0 59999.0", lines[count - 1]);
    }

    /**
     * Checks that the writer is not ready without an output.
     *
     * @throws Exception if something fails.
     */
    @Test
    void isReady_whenNoOutput_returnsFalse() throws Exception {
        final var writer = new XYZWriter(createReader(chunk(false, false, false)), (File) null);

        assertFalse(writer.isReady());
    }

    /**
     * Checks that a triangle mesh simplified and written as points has fewer points.
     *
     * @throws Exception if writing or reading fails.
     */
    @Test
    void write_whenSimplifierIsSet_writesFewerPoints() throws Exception {
        final var file = new File(folder, "simplified.xyz");
        final var writer = new XYZWriter(SimplifierTestData.reader(SimplifierTestData.grid(0.0f)), file);
        writer.setSimplifier(SimplifierTestData.simplifier());

        writer.write();

        final var points = SimplifierTestData.readAll(new XYZReader(file)).stream()
                .mapToInt(chunk -> chunk.getVerticesCoordinatesData().length / 3).sum();
        assertTrue(points > 0 && points < SimplifierTestData.GRID_VERTICES, String.valueOf(points));
    }

    /**
     * Gets the default layouts.
     *
     * @return arguments: intensity, colors, normals and the expected columns.
     */
    private static Stream<Arguments> defaultLayouts() {
        final var x = XYZColumn.X;
        final var y = XYZColumn.Y;
        final var z = XYZColumn.Z;
        final var i = XYZColumn.INTENSITY;
        final var r = XYZColumn.RED;
        final var g = XYZColumn.GREEN;
        final var b = XYZColumn.BLUE;
        final var nx = XYZColumn.NORMAL_X;
        final var ny = XYZColumn.NORMAL_Y;
        final var nz = XYZColumn.NORMAL_Z;
        return Stream.of(
                Arguments.of(false, false, false, new XYZColumn[]{x, y, z}),
                Arguments.of(true, false, false, new XYZColumn[]{x, y, z, i}),
                Arguments.of(false, true, false, new XYZColumn[]{x, y, z, r, g, b}),
                Arguments.of(false, false, true, new XYZColumn[]{x, y, z, nx, ny, nz}),
                Arguments.of(true, true, false, new XYZColumn[]{x, y, z, i, r, g, b}),
                Arguments.of(false, true, true, new XYZColumn[]{x, y, z, r, g, b, nx, ny, nz}),
                Arguments.of(true, true, true, new XYZColumn[]{x, y, z, i, r, g, b, nx, ny, nz}));
    }

    /**
     * Gets the separators of tests.
     *
     * @return separators.
     */
    private static Stream<Character> separators() {
        return Stream.of(' ', ',', ';', '\t', '|');
    }

    /**
     * Creates a chunk of three points.
     *
     * @param intensity true to add the intensity.
     * @param colors    true to add colors.
     * @param normals   true to add normals.
     * @return chunk.
     */
    private static DataChunk chunk(final boolean intensity, final boolean colors, final boolean normals) {
        final var chunk = new DataChunk();
        chunk.setPrimitiveType(PrimitiveType.POINTS);
        chunk.setVerticesCoordinatesData(THREE_POINTS.clone());
        if (intensity) {
            chunk.addVertexAttribute(new VertexAttribute(INTENSITY, 1, INTENSITIES.clone()));
        }
        if (colors) {
            chunk.setColorComponents(RGB);
            chunk.setColorData(COLORS.clone());
        }
        if (normals) {
            chunk.setNormalsData(NORMALS.clone());
        }
        return chunk;
    }

    /**
     * Creates a reader that returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static GeometryReader createReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(GeometryReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        doReturn(iteratorOf(chunks)).when(reader).read();
        return reader;
    }

    /**
     * Creates a point cloud reader that resolves a LAS-like origin and returns the given chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked reader.
     * @throws Exception if something fails.
     */
    private static PointCloudReader createPointCloudReader(final DataChunk... chunks) throws Exception {
        final var reader = mock(PointCloudReader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(reader).isReady();
        doAnswer(invocation -> {
            reader.resolveOrigin(ORIGIN_X + ORIGIN_FRACTION, ORIGIN_Y + ORIGIN_FRACTION, ORIGIN_Z + ORIGIN_FRACTION);
            return iteratorOf(chunks);
        }).when(reader).read();
        return reader;
    }

    /**
     * Creates an iterator over chunks.
     *
     * @param chunks chunks to be returned.
     * @return mocked iterator.
     * @throws Exception if something fails.
     */
    private static DataChunkIterator iteratorOf(final DataChunk... chunks) throws Exception {
        final var iterator = mock(DataChunkIterator.class);
        final var index = new int[1];
        when(iterator.hasNext()).thenAnswer(invocation -> index[0] < chunks.length);
        when(iterator.next()).thenAnswer(invocation -> chunks[index[0]++]);
        return iterator;
    }

    /**
     * Creates a writer to {@link #stream}.
     *
     * @param reader reader of the source.
     * @return writer.
     */
    private XYZWriter createWriter(final GeometryReader reader) {
        return new XYZWriter(reader, stream);
    }

    /**
     * Runs a writer created with {@link #createWriter(GeometryReader)}.
     *
     * @param writer writer.
     * @return written text.
     * @throws Exception if something fails.
     */
    private String run(final XYZWriter writer) throws Exception {
        writer.write();
        return stream.toString(StandardCharsets.US_ASCII);
    }

    /**
     * Reads every chunk of a reader.
     *
     * @param reader reader.
     * @return first chunk, which holds all the points of small files.
     * @throws Exception if something fails.
     */
    private static DataChunk readAll(final XYZReader reader) throws Exception {
        final var iterator = reader.read();
        final var chunk = iterator.next();
        while (iterator.hasNext()) {
            iterator.next();
        }
        return chunk;
    }

    /**
     * Gets the columns that the layout detection finds in the first line of a file.
     *
     * @param output file.
     * @return columns.
     * @throws IOException if the file cannot be read.
     */
    private static XYZColumn[] usedColumns(final File output) throws IOException {
        final var lines = Files.readAllLines(output.toPath());
        final var layout = XYZLayout.detect(List.of(lines.getFirst()), null);
        final var result = new XYZColumn[layout.size()];
        for (var i = 0; i < result.length; i++) {
            result[i] = layout.column(i);
        }
        return result;
    }
}
