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

import com.irurueta.geometry.io.internal.xyz.XYZLayout;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link XYZReader}.
 */
class XYZReaderTest {

    /**
     * Error tolerance when comparing floating point values.
     */
    private static final double ERROR = 1e-5;

    /**
     * Error tolerance when comparing values with an origin added back.
     */
    private static final double ORIGIN_ERROR = 1e-3;

    /**
     * Number of points of the file with several chunks.
     */
    private static final int MANY_POINTS = 25;

    /**
     * Maximum number of points of a chunk when testing several chunks.
     */
    private static final int SMALL_CHUNK = 10;

    /**
     * Number of lines of the file used to check the progress.
     */
    private static final int PROGRESS_POINTS = 5000;

    /**
     * Number of triplets of a line that is longer than the lines accepted when a file is probed.
     */
    private static final int LONG_LINE_TRIPLETS = 1000;

    /**
     * Number of coordinates of a point.
     */
    private static final int COORDS = 3;

    /**
     * Expected minimum Z of the sample cloud.
     */
    private static final float MIN_Z = 3.0f;

    /**
     * Expected maximum X of the sample cloud.
     */
    private static final float MAX_X = 4.0f;

    /**
     * Expected maximum Y of the sample cloud.
     */
    private static final float MAX_Y = 5.0f;

    /**
     * Expected maximum Z of the sample cloud.
     */
    private static final float MAX_Z = 6.0f;

    /**
     * Expected X of the automatic origin (integer part of the first point).
     */
    private static final double ORIGIN_X = 500123.0;

    /**
     * Expected Y of the automatic origin (integer part of the first point).
     */
    private static final double ORIGIN_Y = 4500234.0;

    /**
     * X of an explicitly set origin.
     */
    private static final double FIXED_ORIGIN_X = 10;

    /**
     * Y of an explicitly set origin.
     */
    private static final double FIXED_ORIGIN_Y = 20;

    /**
     * Z of an explicitly set origin.
     */
    private static final double FIXED_ORIGIN_Z = 30;

    /**
     * X of the first valid point of a far-away cloud.
     */
    private static final double FAR_X = 600000.0;

    /**
     * Expected number of chunks when splitting the many-points cloud.
     */
    private static final int EXPECTED_CHUNKS = 3;

    /**
     * Number of the column of the corrupt values, as reported in messages.
     */
    private static final String CORRUPT_VALUE_MESSAGE = "Line 2, column 2 is not a number";

    /**
     * Temporary folder of the tests.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that the format is XYZ.
     */
    @Test
    void getGeometryFormat_whenCalled_returnsXyz() {
        assertEquals(GeometryFormat.XYZ, new XYZReader().getGeometryFormat());
    }

    /**
     * Checks the defaults.
     */
    @Test
    void constructor_whenDefault_hasDefaultSettings() {
        final var reader = new XYZReader();

        assertNull(reader.getColumns());
        assertNull(reader.getSeparators());
        assertFalse(reader.isUnitColors());
        assertTrue(reader.isExtraAttributesEnabled());
        assertFalse(reader.isReady());
    }

    /**
     * Checks the constructors with a chunk size, a file and a listener.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenAllArguments_setsThem() throws IOException {
        final var file = write("a.xyz", "1 2 3\n");
        final var listener = mock(GeometryReaderListener.class);

        final var l1 = new XYZReader(SMALL_CHUNK);
        final var l2 = new XYZReader(file);
        final var l3 = new XYZReader(file, SMALL_CHUNK);
        final var l4 = new XYZReader(listener);
        final var l5 = new XYZReader(listener, SMALL_CHUNK);
        final var l6 = new XYZReader(file, listener);
        final var l7 = new XYZReader(file, listener, SMALL_CHUNK);

        assertEquals(SMALL_CHUNK, l1.getMaxVerticesInChunk());
        assertTrue(l2.isReady());
        assertEquals(SMALL_CHUNK, l3.getMaxVerticesInChunk());
        assertSame(listener, l4.getListener());
        assertEquals(SMALL_CHUNK, l5.getMaxVerticesInChunk());
        assertSame(listener, l6.getListener());
        assertEquals(SMALL_CHUNK, l7.getMaxVerticesInChunk());
        assertTrue(l7.isReady());
        for (final var l : List.of(l2, l3, l6, l7)) {
            l.close();
        }
    }

    /**
     * Checks the constructors reject an invalid chunk size.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenInvalidChunkSize_throwsIllegalArgumentException() throws IOException {
        final var file = write("a.xyz", "1 2 3\n");
        final var listener = mock(GeometryReaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new XYZReader(0));
        assertThrows(IllegalArgumentException.class, () -> new XYZReader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new XYZReader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new XYZReader(file, listener, 0));
    }

    /**
     * Checks the getters and setters of the settings.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void setters_whenValid_storeValues() throws LockedException {
        final var reader = new XYZReader();

        reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.SKIP);
        reader.setSeparators(";");
        reader.setUnitColors(true);
        reader.setExtraAttributesEnabled(false);

        assertArrayEquals(new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.SKIP},
                reader.getColumns());
        assertEquals(";", reader.getSeparators());
        assertTrue(reader.isUnitColors());
        assertFalse(reader.isExtraAttributesEnabled());

        reader.setColumns((XYZColumn[]) null);
        reader.setSeparators(null);
        assertNull(reader.getColumns());
        assertNull(reader.getSeparators());
    }

    /**
     * Checks that the columns are copied.
     *
     * @throws LockedException if the reader is locked.
     */
    @Test
    void getColumns_whenModifiedReturnedArray_returnsCopy() throws LockedException {
        final var reader = new XYZReader();
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z};
        reader.setColumns(columns);
        columns[0] = XYZColumn.Y;
        reader.getColumns()[1] = XYZColumn.X;

        assertEquals(XYZColumn.X, reader.getColumns()[0]);
        assertEquals(XYZColumn.Y, reader.getColumns()[1]);
    }

    /**
     * Checks that invalid settings are rejected.
     */
    @Test
    void setters_whenInvalid_throwIllegalArgumentException() {
        final var reader = new XYZReader();

        assertThrows(IllegalArgumentException.class, () -> reader.setColumns(XYZColumn.X, XYZColumn.Y));
        assertThrows(IllegalArgumentException.class, () -> reader.setSeparators(""));
        assertThrows(IllegalArgumentException.class, () -> reader.setSeparators("\u00e9"));
    }

    /**
     * Checks that the settings cannot change while reading.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var file = write("a.xyz", "1 2 3\n4 5 6\n");
        try (var reader = new XYZReader(file, 1)) {
            final var iterator = reader.read();

            assertThrows(LockedException.class, () -> reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z));
            assertThrows(LockedException.class, () -> reader.setSeparators(" "));
            assertThrows(LockedException.class, () -> reader.setUnitColors(true));
            assertThrows(LockedException.class, () -> reader.setExtraAttributesEnabled(false));
            assertThrows(LockedException.class, reader::isValidFile);
            assertThrows(LockedException.class, reader::read);
            assertTrue(iterator.hasNext());
        }
    }

    /**
     * Checks that reading without a file fails.
     */
    @Test
    void read_whenNoFile_throwsNotReadyException() {
        assertThrows(NotReadyException.class, () -> new XYZReader().read());
        assertThrows(IOException.class, () -> new XYZReader().isValidFile());
    }

    /**
     * Checks the layout of three columns.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenThreeColumns_readsCoordinates(final boolean mapped) throws Exception {
        final var chunks = read(write("a.xyz", "1 2 3\n4 5 6\n"), mapped, null);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertNull(chunk.getIndicesData());
        assertNull(chunk.getNormalsData());
        assertNull(chunk.getColorData());
        assertTrue(chunk.getVertexAttributes().isEmpty());
        assertEquals(1.0f, chunk.getMinX());
        assertEquals(2.0f, chunk.getMinY());
        assertEquals(MIN_Z, chunk.getMinZ());
        assertEquals(MAX_X, chunk.getMaxX());
        assertEquals(MAX_Y, chunk.getMaxY());
        assertEquals(MAX_Z, chunk.getMaxZ());
    }

    /**
     * Checks the layout with intensity.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenFourColumns_readsIntensity() throws Exception {
        final var chunk = read(write("a.xyz", "1 2 3 0.5\n4 5 6 0.25\n"), true, null).getFirst();

        final var intensity = chunk.getVertexAttribute("intensity");
        assertArrayEquals(new float[]{0.5f, 0.25f}, intensity.getValues());
        assertEquals(1, intensity.getComponents());
    }

    /**
     * Checks the layout with colours.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSixWholeColumns_readsColors() throws Exception {
        final var chunk = read(write("a.xyz", "1 2 3 255 0 128\n4 5 6 1 2 3\n"), true, null).getFirst();

        assertArrayEquals(new short[]{255, 0, 128, 1, 2, 3}, chunk.getColorData());
        assertEquals(COORDS, chunk.getColorComponents());
        assertNull(chunk.getNormalsData());
    }

    /**
     * Checks the layout with normals.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenSixDecimalColumns_readsNormals() throws Exception {
        final var chunk = read(write("a.xyz", "1 2 3 0.0 0.0 1.0\n4 5 6 1.0 0.0 0.0\n"), true, null).getFirst();

        assertArrayEquals(new float[]{0, 0, 1, 1, 0, 0}, chunk.getNormalsData());
        assertNull(chunk.getColorData());
    }

    /**
     * Checks the PTS layout with intensity and colours.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPtsWithCount_readsIntensityAndColors() throws Exception {
        final var chunk = read(write("a.pts", "2\n1 2 3 -500 10 20 30\n4 5 6 100 40 50 60\n"), true, null)
                .getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{-500, 100}, chunk.getVertexAttribute("intensity").getValues());
        assertArrayEquals(new short[]{10, 20, 30, 40, 50, 60}, chunk.getColorData());
    }

    /**
     * Checks the layout with colours and normals, in both orders.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNineColumns_readsColorsAndNormals() throws Exception {
        final var whole = read(write("a.xyz", "1 2 3 10 20 30 0.5 0.5 0.5\n"), true, null).getFirst();
        final var normalsFirst = read(write("b.xyz", "1 2 3 0.5 0.5 0.5 10 20 30\n"), true, null).getFirst();

        assertArrayEquals(new short[]{10, 20, 30}, whole.getColorData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f}, whole.getNormalsData());
        assertArrayEquals(new short[]{10, 20, 30}, normalsFirst.getColorData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f}, normalsFirst.getNormalsData());
    }

    /**
     * Checks the layout with ten columns.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenTenColumns_readsEverything() throws Exception {
        final var chunk = read(write("a.xyz", "1 2 3 7 10 20 30 0.0 1.0 0.0\n"), true, null).getFirst();

        assertArrayEquals(new float[]{7}, chunk.getVertexAttribute("intensity").getValues());
        assertArrayEquals(new short[]{10, 20, 30}, chunk.getColorData());
        assertArrayEquals(new float[]{0, 1, 0}, chunk.getNormalsData());
    }

    /**
     * Checks that other columns are scalar attributes.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenOtherColumns_readsScalarAttributes() throws Exception {
        final var chunk = read(write("a.xyz", "1 2 3 4 5\n6 7 8 9 10\n"), true, null).getFirst();

        assertArrayEquals(new float[]{4, 9}, chunk.getVertexAttribute("scalar_0").getValues());
        assertArrayEquals(new float[]{5, 10}, chunk.getVertexAttribute("scalar_1").getValues());
    }

    /**
     * Checks that extra attributes can be disabled.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenExtraAttributesDisabled_readsNoAttributes() throws Exception {
        final var reader = new XYZReader();
        reader.setExtraAttributesEnabled(false);
        final var chunk = read(reader, write("a.xyz", "1 2 3 4 5\n"), true).getFirst();

        assertTrue(chunk.getVertexAttributes().isEmpty());
        assertArrayEquals(new float[]{1, 2, 3}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks explicit columns with skipped columns.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenExplicitColumnsWithSkip_usesThem() throws Exception {
        final var reader = new XYZReader();
        reader.setColumns(XYZColumn.SKIP, XYZColumn.Z, XYZColumn.Y, XYZColumn.X, XYZColumn.SKIP,
                XYZColumn.INTENSITY);
        final var chunk = read(reader, write("a.xyz", "id 3 2 1 text 9\nid 6 5 4 text 8\n"), true).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{9, 8}, chunk.getVertexAttribute("intensity").getValues());
    }

    /**
     * Checks that extra columns of a line are ignored with explicit columns.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenLineHasMoreColumnsThanExplicit_ignoresExtra() throws Exception {
        final var reader = new XYZReader();
        reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
        final var chunk = read(reader, write("a.xyz", "1 2 3 4 5\n"), true).getFirst();

        assertArrayEquals(new float[]{1, 2, 3}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks each separator.
     *
     * @param separator separator of the file.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {" ", "\t", ",", ";", "  ", " , "})
    void read_whenSeparator_readsPoints(final String separator) throws Exception {
        final var text = "1.5" + separator + "2" + separator + "3\n4" + separator + "5" + separator + "6\n";
        final var chunk = read(write("a.xyz", text), true, null).getFirst();

        assertArrayEquals(new float[]{1.5f, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks custom separators.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenCustomSeparators_readsPoints() throws Exception {
        final var reader = new XYZReader();
        reader.setSeparators("|");
        final var chunk = read(reader, write("a.xyz", "1|2|3\n4||5|6|\n"), true).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks a line of names with attributes.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNamesLine_usesNames() throws Exception {
        final var chunk = read(write("a.csv", "X,Y,Z,Temperature,R,G,B\n1,2,3,20.5,10,20,30\n4,5,6,21.5,1,2,3\n"),
                true, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{20.5f, 21.5f}, chunk.getVertexAttribute("Temperature").getValues());
        assertArrayEquals(new short[]{10, 20, 30, 1, 2, 3}, chunk.getColorData());
    }

    /**
     * Checks that a line of names that starts with a hash is read as names and its points are read.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNamesLineStartsWithHash_readsPoints() throws Exception {
        final var chunk = read(new XYZReader(), write("hash.xyz", "# z y x\n1 2 3\n"), true).getFirst();

        assertArrayEquals(new float[]{3, 2, 1}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that a file with control characters is not a valid file, without reading its lines.
     *
     * @throws Exception if the check fails.
     */
    @Test
    void isValidFile_whenBinaryContent_returnsFalse() throws Exception {
        assertFalse(valid("1 2 3\u0000\n4 5 6\n"));
    }

    /**
     * Checks that a file whose first line is very long is not a valid file.
     *
     * @throws Exception if the check fails.
     */
    @Test
    void isValidFile_whenLineIsTooLong_returnsFalse() throws Exception {
        assertFalse(valid("1 2 3 ".repeat(LONG_LINE_TRIPLETS) + "\n1 2 3\n"));
    }

    /**
     * Checks that a line of names is skipped with explicit columns.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenNamesLineAndExplicitColumns_skipsNames() throws Exception {
        final var reader = new XYZReader();
        reader.setColumns(XYZColumn.Z, XYZColumn.Y, XYZColumn.X);
        final var chunk = read(reader, write("a.csv", "// X Y Z\n1 2 3\n"), true).getFirst();

        assertArrayEquals(new float[]{3, 2, 1}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks comments and empty lines.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenCommentsAndEmptyLines_skipsThem() throws Exception {
        final var text = "# header\n// another\n\n  \n1 2 3\n  # indented\n\n4 5 6\n// end\n";
        final var chunk = read(write("a.xyz", text), true, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks CRLF and CR line endings.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenCrlfAndCr_readsPoints() throws Exception {
        final var crlf = read(write("a.xyz", "1 2 3\r\n4 5 6\r\n"), true, null).getFirst();
        final var cr = read(write("b.xyz", "1 2 3\r4 5 6\r"), false, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, crlf.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, cr.getVerticesCoordinatesData());
    }

    /**
     * Checks exponents and the leading plus.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenExponentsAndPlus_parsesThem() throws Exception {
        final var chunk = read(write("a.xyz", "+1.5e1 -2E-1 +.5\n"), true, null).getFirst();

        assertArrayEquals(new float[]{15, -0.2f, 0.5f}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks colours from 0 to 1, and that they are limited to 0 to 255.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenUnitColors_scalesColors() throws Exception {
        final var reader = new XYZReader();
        reader.setUnitColors(true);
        reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED, XYZColumn.GREEN, XYZColumn.BLUE);
        final var chunk = read(reader, write("a.xyz", "1 2 3 1.0 0.5 0.0\n4 5 6 2.0 -1.0 0.2\n"), true).getFirst();

        assertArrayEquals(new short[]{255, 128, 0, 255, 0, 51}, chunk.getColorData());
    }

    /**
     * Checks that UTM coordinates are read with the automatic origin.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenUtmCoordinates_subtractsAutomaticOrigin() throws Exception {
        final var x = 500123.456;
        final var y = 4500234.567;
        final var z = 12.25;
        final var file = write("a.xyz", x + " " + y + " " + z + "\n" + (x + 1.25) + " " + (y + 2.5) + " " + (z + 1)
                + "\n");
        final var reader = new XYZReader(file);
        final var chunk = read(reader, file, true).getFirst();

        final var origin = reader.getOrigin();
        assertEquals(ORIGIN_X, origin[0]);
        assertEquals(ORIGIN_Y, origin[1]);
        assertEquals(0.0, origin[2]);
        final var coords = chunk.getVerticesCoordinatesData();
        assertEquals(x, (double) coords[0] + origin[0], ORIGIN_ERROR);
        assertEquals(y, (double) coords[1] + origin[1], ORIGIN_ERROR);
        assertEquals(z, (double) coords[2] + origin[2], ORIGIN_ERROR);
        assertEquals(x + 1.25, (double) coords[3] + origin[0], ORIGIN_ERROR);
        assertEquals(y + 2.5, (double) coords[4] + origin[1], ORIGIN_ERROR);
    }

    /**
     * Checks a fixed origin.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenFixedOrigin_subtractsIt() throws Exception {
        final var file = write("a.xyz", "1000 2000 3000\n");
        final var reader = new XYZReader();
        reader.setOrigin(FIXED_ORIGIN_X, FIXED_ORIGIN_Y, FIXED_ORIGIN_Z);
        final var chunk = read(reader, file, true).getFirst();

        assertArrayEquals(new double[]{10, 20, 30}, reader.getOrigin());
        assertArrayEquals(new float[]{990, 1980, 2970}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that the origin can be turned off.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenOriginOff_keepsCoordinates() throws Exception {
        final var file = write("a.xyz", "500000 4500000 1\n");
        final var reader = new XYZReader();
        reader.setOriginSubtracted(false);
        final var chunk = read(reader, file, true).getFirst();

        assertArrayEquals(new double[]{0, 0, 0}, reader.getOrigin());
        assertArrayEquals(new float[]{500000, 4500000, 1}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that points that are not finite are skipped.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenPointsNotFinite_skipsThem() throws Exception {
        final var chunks = read(write("a.xyz", "NaN 2 3\n1 2 3\nInfinity 2 3\n1 -Infinity 3\n4 5 6\n1 2 NaN\n"),
                true, null);

        assertEquals(1, chunks.size());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunks.getFirst().getVerticesCoordinatesData());
    }

    /**
     * Checks that a file where only the first point is not finite uses the first finite point for the origin.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenFirstPointNotFinite_usesFirstFiniteForOrigin() throws Exception {
        final var file = write("a.xyz", "NaN 2 3\n600000 5 6\n");
        final var reader = new XYZReader(file);
        read(reader, file, true);

        assertEquals(FAR_X, reader.getOrigin()[0]);
    }

    /**
     * Checks that a big file is split in chunks.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenManyPoints_splitsInChunks(final boolean mapped) throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < MANY_POINTS; i++) {
            text.append(i).append(' ').append(i + 1).append(' ').append(i + 2).append(" 255 0 0\n");
        }
        final var reader = new XYZReader(SMALL_CHUNK);
        final var chunks = read(reader, write("a.xyz", text.toString()), mapped);

        assertEquals(EXPECTED_CHUNKS, chunks.size());
        assertEquals(SMALL_CHUNK * COORDS, chunks.get(0).getVerticesCoordinatesData().length);
        assertEquals(SMALL_CHUNK * COORDS, chunks.get(1).getVerticesCoordinatesData().length);
        assertEquals((MANY_POINTS - 2 * SMALL_CHUNK) * COORDS, chunks.get(2).getVerticesCoordinatesData().length);
        assertEquals((float) SMALL_CHUNK, chunks.get(1).getMinX());
        assertEquals((float) (MANY_POINTS - 1), chunks.get(2).getMaxX());
        assertEquals(5 * COORDS, chunks.get(2).getColorData().length);
    }

    /**
     * Checks that a file with an exact multiple of the chunk size does not return an empty chunk.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenExactMultipleOfChunk_hasNoEmptyChunk() throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < 2 * SMALL_CHUNK; i++) {
            text.append(i).append(" 0 0\n");
        }
        final var chunks = read(new XYZReader(SMALL_CHUNK), write("a.xyz", text.toString()), true);

        assertEquals(2, chunks.size());
    }

    /**
     * Checks that the reader can be read twice.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenReadTwice_returnsSameData(final boolean mapped) throws Exception {
        final var file = write("a.xyz", "1 2 3\n4 5 6\n7 8 9\n");
        final var reader = new XYZReader(2);
        reader.setFileSizeLimitToKeepInMemory(mapped ? Long.MAX_VALUE : 0);
        reader.setFile(file);

        final var first = drain(reader);
        if (!mapped) {
            // like in the other readers, the stream file access is closed once the file is fully read
            reader.setFile(file);
        }
        final var second = drain(reader);
        reader.close();

        assertEquals(2, first.size());
        assertEquals(2, second.size());
        assertArrayEquals(first.get(1).getVerticesCoordinatesData(), second.get(1).getVerticesCoordinatesData());
        assertFalse(reader.isLocked());
    }

    /**
     * Checks that the listener is notified.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < PROGRESS_POINTS; i++) {
            text.append(i).append(" 1 2\n");
        }
        final var listener = mock(GeometryReaderListener.class);
        final var reader = new XYZReader(listener);
        read(reader, write("a.xyz", text.toString()), true);

        verify(listener, times(1)).onReadStart(reader);
        verify(listener, times(1)).onReadEnd(reader);
        verify(listener, org.mockito.Mockito.atLeastOnce()).onReadProgressChange(
                org.mockito.ArgumentMatchers.eq(reader), org.mockito.ArgumentMatchers.anyFloat());
    }

    /**
     * Checks that asking for another chunk when there are none fails.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var file = write("a.xyz", "1 2 3\n");
        try (var reader = new XYZReader(file)) {
            final var iterator = reader.read();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that a file without points is rejected and the reader is released.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void read_whenNoPoints_throwsGeometryDataException() throws Exception {
        final var empty = write("a.xyz", "# only a comment\n\n");
        final var notFinite = write("b.xyz", "NaN 1 2\n");
        try (var reader = new XYZReader(empty)) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
            reader.setFile(notFinite);
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a line with fewer columns reports its line number.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void next_whenLineHasFewerColumns_throwsGeometryDataExceptionWithLine() throws Exception {
        final var file = write("a.xyz", "1 2 3\n4 5 6\n# c\n7 8\n");
        try (var reader = new XYZReader(file)) {
            reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            final var ex = assertThrows(GeometryDataException.class, () -> drain(reader));

            assertTrue(ex.getMessage().contains("Line 4"), ex.getMessage());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a value that is not a number reports its line number, also when it is the first line.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void next_whenValueNotNumber_throwsGeometryDataExceptionWithLine() throws Exception {
        final var late = write("a.xyz", "1 2 3\n4 abc 6\n");
        final var first = write("b.xyz", "1 x 3\n");
        try (var reader = new XYZReader(late)) {
            reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            final var ex = assertThrows(GeometryDataException.class, () -> drain(reader));

            assertTrue(ex.getMessage().contains("Line 2"), ex.getMessage());
            assertFalse(reader.isLocked());

            reader.setFile(first);
            final var ex2 = assertThrows(GeometryDataException.class, reader::read);
            assertTrue(ex2.getMessage().contains("Line 1"), ex2.getMessage());
        }
    }

    /**
     * Checks that a file with too few columns to detect a layout is rejected.
     *
     * @throws Exception if reading fails.
     */
    @Test
    void read_whenTwoColumns_throwsGeometryDataException() throws Exception {
        try (var reader = new XYZReader(write("a.xyz", "1 2\n3 4\n"))) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks the validation of files.
     *
     * @throws Exception if validation fails.
     */
    @Test
    void isValidFile_whenNumericTable_returnsTrue() throws Exception {
        assertTrue(valid("1 2 3\n4 5 6\n"));
        assertTrue(valid("# c\n\n3\n1 2 3 4\n5 6 7 8\n"));
        assertTrue(valid("X Y Z I\n1 2 3 4\n"));
        assertTrue(valid("1,2,3\r\n4,5,6\r\n"));
        assertTrue(valid("1 2 3 4 5 6 7 8 9 10 11\n"));
    }

    /**
     * Checks that files that are not numeric tables are not valid.
     *
     * @throws Exception if validation fails.
     */
    @Test
    void isValidFile_whenNotNumericTable_returnsFalse() throws Exception {
        assertFalse(valid(""));
        assertFalse(valid("# only comments\n"));
        assertFalse(valid("1 2\n3 4\n"));
        assertFalse(valid("1 2 3\n4 5\n"));
        assertFalse(valid("1 2 3\n4 5 x\n"));
        assertFalse(valid("solid name\nfacet normal 0 0 1\n"));
        assertFalse(valid("v 1 2 3\n"));
        assertFalse(valid("42\n"));
    }

    /**
     * Checks that only the first lines are examined, that the file access is left at the start and that the file can be
     * read afterwards.
     *
     * @throws Exception if validation fails.
     */
    @Test
    void isValidFile_whenLongFile_examinesFirstLinesAndKeepsReaderAtStart() throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < XYZLayout.MAX_SAMPLE_LINES; i++) {
            text.append("1 2 3\n");
        }
        text.append("bad line\n");
        try (var reader = new XYZReader(write("a.xyz", text.toString()))) {
            assertTrue(reader.isValidFile());
            assertTrue(reader.isValidFile());
            assertThrows(GeometryDataException.class, () -> drain(reader));
        }
    }

    /**
     * Checks that the lines that follow the first point are split by every default separator and line terminator.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenSeparatorsAfterFirstPoint_readsPoints(final boolean mapped) throws Exception {
        final var file = write("a.xyz", "1 2 3\n 4 5 6 \r\n\t7\t8\t9\r,10,,11,12,\n;13;14;;15;\n \f16 , 17 ;\t18");

        final var chunk = read(file, mapped, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18},
                chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that comments and blank lines between points are skipped.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenCommentsBetweenPoints_skipsThem(final boolean mapped) throws Exception {
        final var file = write("a.xyz", "1 2 3\n# 7 8 9\n  \t// x y z\n\n \u000b\f\u001c \n#\n//\nx y z\n4 5 6\n");

        try (var reader = new XYZReader()) {
            reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            final var ex = assertThrows(GeometryDataException.class, () -> read(reader, file, mapped));

            // a line of names is only skipped before the first point
            assertEquals("Line 8, column 1 is not a number", ex.getMessage());
        }
        final var valid = write("b.xyz", "1 2 3\n# 7 8 9\n  \t// x y z\n\n \u000b\f\u001c \n#\n//\n4 5 6\n");
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6},
                read(valid, mapped, null).getFirst().getVerticesCoordinatesData());
    }

    /**
     * Checks that the lines with a single whole number are skipped as point counts, also between points.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenPointCountsBetweenPoints_skipsThem(final boolean mapped) throws Exception {
        final var file = write("a.pts", "2\n1 2 3\n1\n  42 \n,7;\n4 5 6\n");

        final var chunk = read(file, mapped, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that a line after the first point with a single token that is not a whole number is rejected.
     *
     * @param line line with a single token.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1.0", "+1", "-2"})
    void read_whenSingleNumberIsNotWhole_throwsGeometryDataException(final String line) throws Exception {
        try (var reader = new XYZReader(write("a.xyz", "1 2 3\n" + line + "\n"))) {
            final var ex = assertThrows(GeometryDataException.class, () -> drain(reader));

            assertEquals("Line 2 has 1 columns, but 3 are required", ex.getMessage());
        }
    }

    /**
     * Checks that lines with UTF-8 text in ignored columns, or with white space that is not ASCII, are read.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void read_whenUtf8InIgnoredColumns_readsPoints(final boolean mapped) throws Exception {
        final var file = write("a.xyz", "1 2 3 a\n4 5 6 caf\u00e9\n\u2003# \u00f1\n\u20037 8 9 b \u00fc\n10 11 12 c\n");

        try (var reader = new XYZReader()) {
            reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.SKIP);
            final var chunk = read(reader, file, mapped).getFirst();

            assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12},
                    chunk.getVerticesCoordinatesData());
        }
    }

    /**
     * Checks that the values of the lines that follow the first point are the ones of the JDK.
     *
     * @param value text of a coordinate.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"0.1", "-0.0", "+.5", "5.", "1E-3", "123456789012345678901", "1.0000000596046448",
            "4.9e-324", "1e-40", "3.4e38", "1d", "2F", "0x1.8p1", "\u00015"})
    void read_whenValueAfterFirstPoint_parsesAsJdk(final String value) throws Exception {
        final var file = write("a.xyz", "0 0 0\n" + value + " 1 2\n");

        try (var reader = new XYZReader()) {
            reader.setOriginSubtracted(false);
            final var chunk = read(reader, file, true).getFirst();

            assertEquals(Float.floatToIntBits((float) Double.parseDouble(value)),
                    Float.floatToIntBits(chunk.getVerticesCoordinatesData()[COORDS]));
        }
    }

    /**
     * Checks that points that are not finite after the first point are skipped.
     *
     * @param value text of a coordinate that is not finite.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"NaN", "-Infinity", "1e400"})
    void read_whenLaterPointNotFinite_skipsIt(final String value) throws Exception {
        final var file = write("a.xyz", "1 2 3\n" + value + " 1 2\n4 5 6\n");

        final var chunk = read(file, true, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that a corrupt value after the first point reports its line and column, keeping the error of the JDK as
     * the cause.
     *
     * @param value corrupt value.
     * @throws Exception if reading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {"abc", "1..2", "--1", "1e", "0x10", ".", "+", "1_000", "nan", "\u00e9", "1\u00a0"})
    void next_whenCorruptValueAfterFirstPoint_throwsGeometryDataException(final String value) throws Exception {
        final var expected = assertThrows(NumberFormatException.class, () -> Double.parseDouble(value));

        try (var reader = new XYZReader(write("a.xyz", "1 2 3\n4 " + value + " 6\n"))) {
            reader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            final var ex = assertThrows(GeometryDataException.class, () -> drain(reader));

            assertEquals(CORRUPT_VALUE_MESSAGE, ex.getMessage());
            assertEquals(expected.getMessage(), ex.getCause().getMessage());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Writes a file in the temporary folder.
     *
     * @param name name of the file.
     * @param text content of the file.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final String name, final String text) throws IOException {
        final var path = tempDir.resolve(name);
        Files.write(path, text.getBytes(StandardCharsets.UTF_8));
        return path.toFile();
    }

    /**
     * Checks whether a text is a valid file.
     *
     * @param text content of the file.
     * @return true if valid.
     * @throws Exception if validation fails.
     */
    private boolean valid(final String text) throws Exception {
        try (var reader = new XYZReader(write("valid.xyz", text))) {
            return reader.isValidFile();
        }
    }

    /**
     * Reads a file with a new reader.
     *
     * @param file     file to be read.
     * @param mapped   true to use the mapped file access.
     * @param listener unused, always null.
     * @return chunks of the file.
     * @throws Exception if reading fails.
     */
    private List<DataChunk> read(final File file, final boolean mapped, final GeometryReaderListener listener)
            throws Exception {
        return read(listener != null ? new XYZReader(listener) : new XYZReader(), file, mapped);
    }

    /**
     * Reads a file with a reader.
     *
     * @param reader reader to be used.
     * @param file   file to be read.
     * @param mapped true to use the mapped file access.
     * @return chunks of the file.
     * @throws Exception if reading fails.
     */
    private List<DataChunk> read(final XYZReader reader, final File file, final boolean mapped) throws Exception {
        reader.setFileSizeLimitToKeepInMemory(mapped ? Long.MAX_VALUE : 0);
        reader.setFile(file);
        final var chunks = drain(reader);
        reader.close();
        return chunks;
    }

    /**
     * Reads all the chunks of the file of a reader.
     *
     * @param reader reader with a file.
     * @return chunks of the file.
     * @throws Exception if reading fails.
     */
    private static List<DataChunk> drain(final XYZReader reader) throws Exception {
        final var iterator = reader.read();
        final var chunks = new ArrayList<DataChunk>();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }
}
