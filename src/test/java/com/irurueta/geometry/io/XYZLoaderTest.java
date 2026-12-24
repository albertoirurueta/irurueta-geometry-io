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
 * Unit tests for {@link XYZLoader}.
 */
class XYZLoaderTest {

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
     * Temporary folder of the tests.
     */
    @TempDir
    Path tempDir;

    /**
     * Checks that the format is XYZ.
     */
    @Test
    void getGeometryFormat_whenCalled_returnsXyz() {
        assertEquals(GeometryFormat.XYZ, new XYZLoader().getGeometryFormat());
    }

    /**
     * Checks the defaults.
     */
    @Test
    void constructor_whenDefault_hasDefaultSettings() {
        final var loader = new XYZLoader();

        assertNull(loader.getColumns());
        assertNull(loader.getSeparators());
        assertFalse(loader.isUnitColors());
        assertTrue(loader.isExtraAttributesEnabled());
        assertFalse(loader.isReady());
    }

    /**
     * Checks the constructors with a chunk size, a file and a listener.
     *
     * @throws IOException if an I/O error occurs.
     */
    @Test
    void constructor_whenAllArguments_setsThem() throws IOException {
        final var file = write("a.xyz", "1 2 3\n");
        final var listener = mock(GeometryLoaderListener.class);

        final var l1 = new XYZLoader(SMALL_CHUNK);
        final var l2 = new XYZLoader(file);
        final var l3 = new XYZLoader(file, SMALL_CHUNK);
        final var l4 = new XYZLoader(listener);
        final var l5 = new XYZLoader(listener, SMALL_CHUNK);
        final var l6 = new XYZLoader(file, listener);
        final var l7 = new XYZLoader(file, listener, SMALL_CHUNK);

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
        final var listener = mock(GeometryLoaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new XYZLoader(0));
        assertThrows(IllegalArgumentException.class, () -> new XYZLoader(file, 0));
        assertThrows(IllegalArgumentException.class, () -> new XYZLoader(listener, 0));
        assertThrows(IllegalArgumentException.class, () -> new XYZLoader(file, listener, 0));
    }

    /**
     * Checks the getters and setters of the settings.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void setters_whenValid_storeValues() throws LockedException {
        final var loader = new XYZLoader();

        loader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.SKIP);
        loader.setSeparators(";");
        loader.setUnitColors(true);
        loader.setExtraAttributesEnabled(false);

        assertArrayEquals(new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.SKIP},
                loader.getColumns());
        assertEquals(";", loader.getSeparators());
        assertTrue(loader.isUnitColors());
        assertFalse(loader.isExtraAttributesEnabled());

        loader.setColumns((XYZColumn[]) null);
        loader.setSeparators(null);
        assertNull(loader.getColumns());
        assertNull(loader.getSeparators());
    }

    /**
     * Checks that the columns are copied.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void getColumns_whenModifiedReturnedArray_returnsCopy() throws LockedException {
        final var loader = new XYZLoader();
        final var columns = new XYZColumn[]{XYZColumn.X, XYZColumn.Y, XYZColumn.Z};
        loader.setColumns(columns);
        columns[0] = XYZColumn.Y;
        loader.getColumns()[1] = XYZColumn.X;

        assertEquals(XYZColumn.X, loader.getColumns()[0]);
        assertEquals(XYZColumn.Y, loader.getColumns()[1]);
    }

    /**
     * Checks that invalid settings are rejected.
     */
    @Test
    void setters_whenInvalid_throwIllegalArgumentException() {
        final var loader = new XYZLoader();

        assertThrows(IllegalArgumentException.class, () -> loader.setColumns(XYZColumn.X, XYZColumn.Y));
        assertThrows(IllegalArgumentException.class, () -> loader.setSeparators(""));
        assertThrows(IllegalArgumentException.class, () -> loader.setSeparators("\u00e9"));
    }

    /**
     * Checks that the settings cannot change while loading.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var file = write("a.xyz", "1 2 3\n4 5 6\n");
        try (var loader = new XYZLoader(file, 1)) {
            final var iterator = loader.load();

            assertThrows(LockedException.class, () -> loader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z));
            assertThrows(LockedException.class, () -> loader.setSeparators(" "));
            assertThrows(LockedException.class, () -> loader.setUnitColors(true));
            assertThrows(LockedException.class, () -> loader.setExtraAttributesEnabled(false));
            assertThrows(LockedException.class, loader::isValidFile);
            assertThrows(LockedException.class, loader::load);
            assertTrue(iterator.hasNext());
        }
    }

    /**
     * Checks that loading without a file fails.
     */
    @Test
    void load_whenNoFile_throwsNotReadyException() {
        assertThrows(NotReadyException.class, () -> new XYZLoader().load());
        assertThrows(IOException.class, () -> new XYZLoader().isValidFile());
    }

    /**
     * Checks the layout of three columns.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if loading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void load_whenThreeColumns_loadsCoordinates(final boolean mapped) throws Exception {
        final var chunks = load(write("a.xyz", "1 2 3\n4 5 6\n"), mapped, null);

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
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenFourColumns_loadsIntensity() throws Exception {
        final var chunk = load(write("a.xyz", "1 2 3 0.5\n4 5 6 0.25\n"), true, null).getFirst();

        final var intensity = chunk.getVertexAttribute("intensity");
        assertArrayEquals(new float[]{0.5f, 0.25f}, intensity.getValues());
        assertEquals(1, intensity.getComponents());
    }

    /**
     * Checks the layout with colours.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenSixWholeColumns_loadsColors() throws Exception {
        final var chunk = load(write("a.xyz", "1 2 3 255 0 128\n4 5 6 1 2 3\n"), true, null).getFirst();

        assertArrayEquals(new short[]{255, 0, 128, 1, 2, 3}, chunk.getColorData());
        assertEquals(COORDS, chunk.getColorComponents());
        assertNull(chunk.getNormalsData());
    }

    /**
     * Checks the layout with normals.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenSixDecimalColumns_loadsNormals() throws Exception {
        final var chunk = load(write("a.xyz", "1 2 3 0.0 0.0 1.0\n4 5 6 1.0 0.0 0.0\n"), true, null).getFirst();

        assertArrayEquals(new float[]{0, 0, 1, 1, 0, 0}, chunk.getNormalsData());
        assertNull(chunk.getColorData());
    }

    /**
     * Checks the PTS layout with intensity and colours.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenPtsWithCount_loadsIntensityAndColors() throws Exception {
        final var chunk = load(write("a.pts", "2\n1 2 3 -500 10 20 30\n4 5 6 100 40 50 60\n"), true, null)
                .getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{-500, 100}, chunk.getVertexAttribute("intensity").getValues());
        assertArrayEquals(new short[]{10, 20, 30, 40, 50, 60}, chunk.getColorData());
    }

    /**
     * Checks the layout with colours and normals, in both orders.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenNineColumns_loadsColorsAndNormals() throws Exception {
        final var whole = load(write("a.xyz", "1 2 3 10 20 30 0.5 0.5 0.5\n"), true, null).getFirst();
        final var normalsFirst = load(write("b.xyz", "1 2 3 0.5 0.5 0.5 10 20 30\n"), true, null).getFirst();

        assertArrayEquals(new short[]{10, 20, 30}, whole.getColorData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f}, whole.getNormalsData());
        assertArrayEquals(new short[]{10, 20, 30}, normalsFirst.getColorData());
        assertArrayEquals(new float[]{0.5f, 0.5f, 0.5f}, normalsFirst.getNormalsData());
    }

    /**
     * Checks the layout with ten columns.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenTenColumns_loadsEverything() throws Exception {
        final var chunk = load(write("a.xyz", "1 2 3 7 10 20 30 0.0 1.0 0.0\n"), true, null).getFirst();

        assertArrayEquals(new float[]{7}, chunk.getVertexAttribute("intensity").getValues());
        assertArrayEquals(new short[]{10, 20, 30}, chunk.getColorData());
        assertArrayEquals(new float[]{0, 1, 0}, chunk.getNormalsData());
    }

    /**
     * Checks that other columns are scalar attributes.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenOtherColumns_loadsScalarAttributes() throws Exception {
        final var chunk = load(write("a.xyz", "1 2 3 4 5\n6 7 8 9 10\n"), true, null).getFirst();

        assertArrayEquals(new float[]{4, 9}, chunk.getVertexAttribute("scalar_0").getValues());
        assertArrayEquals(new float[]{5, 10}, chunk.getVertexAttribute("scalar_1").getValues());
    }

    /**
     * Checks that extra attributes can be disabled.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenExtraAttributesDisabled_loadsNoAttributes() throws Exception {
        final var loader = new XYZLoader();
        loader.setExtraAttributesEnabled(false);
        final var chunk = load(loader, write("a.xyz", "1 2 3 4 5\n"), true).getFirst();

        assertTrue(chunk.getVertexAttributes().isEmpty());
        assertArrayEquals(new float[]{1, 2, 3}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks explicit columns with skipped columns.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenExplicitColumnsWithSkip_usesThem() throws Exception {
        final var loader = new XYZLoader();
        loader.setColumns(XYZColumn.SKIP, XYZColumn.Z, XYZColumn.Y, XYZColumn.X, XYZColumn.SKIP,
                XYZColumn.INTENSITY);
        final var chunk = load(loader, write("a.xyz", "id 3 2 1 text 9\nid 6 5 4 text 8\n"), true).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{9, 8}, chunk.getVertexAttribute("intensity").getValues());
    }

    /**
     * Checks that extra columns of a line are ignored with explicit columns.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenLineHasMoreColumnsThanExplicit_ignoresExtra() throws Exception {
        final var loader = new XYZLoader();
        loader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
        final var chunk = load(loader, write("a.xyz", "1 2 3 4 5\n"), true).getFirst();

        assertArrayEquals(new float[]{1, 2, 3}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks each separator.
     *
     * @param separator separator of the file.
     * @throws Exception if loading fails.
     */
    @ParameterizedTest
    @ValueSource(strings = {" ", "\t", ",", ";", "  ", " , "})
    void load_whenSeparator_loadsPoints(final String separator) throws Exception {
        final var text = "1.5" + separator + "2" + separator + "3\n4" + separator + "5" + separator + "6\n";
        final var chunk = load(write("a.xyz", text), true, null).getFirst();

        assertArrayEquals(new float[]{1.5f, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks custom separators.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenCustomSeparators_loadsPoints() throws Exception {
        final var loader = new XYZLoader();
        loader.setSeparators("|");
        final var chunk = load(loader, write("a.xyz", "1|2|3\n4||5|6|\n"), true).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks a line of names with attributes.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenNamesLine_usesNames() throws Exception {
        final var chunk = load(write("a.csv", "X,Y,Z,Temperature,R,G,B\n1,2,3,20.5,10,20,30\n4,5,6,21.5,1,2,3\n"),
                true, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{20.5f, 21.5f}, chunk.getVertexAttribute("Temperature").getValues());
        assertArrayEquals(new short[]{10, 20, 30, 1, 2, 3}, chunk.getColorData());
    }

    /**
     * Checks that a line of names that starts with a hash is read as names and its points are loaded.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenNamesLineStartsWithHash_loadsPoints() throws Exception {
        final var chunk = load(new XYZLoader(), write("hash.xyz", "# z y x\n1 2 3\n"), true).getFirst();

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
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenNamesLineAndExplicitColumns_skipsNames() throws Exception {
        final var loader = new XYZLoader();
        loader.setColumns(XYZColumn.Z, XYZColumn.Y, XYZColumn.X);
        final var chunk = load(loader, write("a.csv", "// X Y Z\n1 2 3\n"), true).getFirst();

        assertArrayEquals(new float[]{3, 2, 1}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks comments and empty lines.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenCommentsAndEmptyLines_skipsThem() throws Exception {
        final var text = "# header\n// another\n\n  \n1 2 3\n  # indented\n\n4 5 6\n// end\n";
        final var chunk = load(write("a.xyz", text), true, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks CRLF and CR line endings.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenCrlfAndCr_loadsPoints() throws Exception {
        final var crlf = load(write("a.xyz", "1 2 3\r\n4 5 6\r\n"), true, null).getFirst();
        final var cr = load(write("b.xyz", "1 2 3\r4 5 6\r"), false, null).getFirst();

        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, crlf.getVerticesCoordinatesData());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, cr.getVerticesCoordinatesData());
    }

    /**
     * Checks exponents and the leading plus.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenExponentsAndPlus_parsesThem() throws Exception {
        final var chunk = load(write("a.xyz", "+1.5e1 -2E-1 +.5\n"), true, null).getFirst();

        assertArrayEquals(new float[]{15, -0.2f, 0.5f}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks colours from 0 to 1, and that they are limited to 0 to 255.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenUnitColors_scalesColors() throws Exception {
        final var loader = new XYZLoader();
        loader.setUnitColors(true);
        loader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z, XYZColumn.RED, XYZColumn.GREEN, XYZColumn.BLUE);
        final var chunk = load(loader, write("a.xyz", "1 2 3 1.0 0.5 0.0\n4 5 6 2.0 -1.0 0.2\n"), true).getFirst();

        assertArrayEquals(new short[]{255, 128, 0, 255, 0, 51}, chunk.getColorData());
    }

    /**
     * Checks that UTM coordinates are loaded with the automatic origin.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenUtmCoordinates_subtractsAutomaticOrigin() throws Exception {
        final var x = 500123.456;
        final var y = 4500234.567;
        final var z = 12.25;
        final var file = write("a.xyz", x + " " + y + " " + z + "\n" + (x + 1.25) + " " + (y + 2.5) + " " + (z + 1)
                + "\n");
        final var loader = new XYZLoader(file);
        final var chunk = load(loader, file, true).getFirst();

        final var origin = loader.getOrigin();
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
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenFixedOrigin_subtractsIt() throws Exception {
        final var file = write("a.xyz", "1000 2000 3000\n");
        final var loader = new XYZLoader();
        loader.setOrigin(FIXED_ORIGIN_X, FIXED_ORIGIN_Y, FIXED_ORIGIN_Z);
        final var chunk = load(loader, file, true).getFirst();

        assertArrayEquals(new double[]{10, 20, 30}, loader.getOrigin());
        assertArrayEquals(new float[]{990, 1980, 2970}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that the origin can be turned off.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenOriginOff_keepsCoordinates() throws Exception {
        final var file = write("a.xyz", "500000 4500000 1\n");
        final var loader = new XYZLoader();
        loader.setOriginSubtracted(false);
        final var chunk = load(loader, file, true).getFirst();

        assertArrayEquals(new double[]{0, 0, 0}, loader.getOrigin());
        assertArrayEquals(new float[]{500000, 4500000, 1}, chunk.getVerticesCoordinatesData());
    }

    /**
     * Checks that points that are not finite are skipped.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenPointsNotFinite_skipsThem() throws Exception {
        final var chunks = load(write("a.xyz", "NaN 2 3\n1 2 3\nInfinity 2 3\n1 -Infinity 3\n4 5 6\n1 2 NaN\n"),
                true, null);

        assertEquals(1, chunks.size());
        assertArrayEquals(new float[]{1, 2, 3, 4, 5, 6}, chunks.getFirst().getVerticesCoordinatesData());
    }

    /**
     * Checks that a file where only the first point is not finite uses the first finite point for the origin.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenFirstPointNotFinite_usesFirstFiniteForOrigin() throws Exception {
        final var file = write("a.xyz", "NaN 2 3\n600000 5 6\n");
        final var loader = new XYZLoader(file);
        load(loader, file, true);

        assertEquals(FAR_X, loader.getOrigin()[0]);
    }

    /**
     * Checks that a big file is split in chunks.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if loading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void load_whenManyPoints_splitsInChunks(final boolean mapped) throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < MANY_POINTS; i++) {
            text.append(i).append(' ').append(i + 1).append(' ').append(i + 2).append(" 255 0 0\n");
        }
        final var loader = new XYZLoader(SMALL_CHUNK);
        final var chunks = load(loader, write("a.xyz", text.toString()), mapped);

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
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenExactMultipleOfChunk_hasNoEmptyChunk() throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < 2 * SMALL_CHUNK; i++) {
            text.append(i).append(" 0 0\n");
        }
        final var chunks = load(new XYZLoader(SMALL_CHUNK), write("a.xyz", text.toString()), true);

        assertEquals(2, chunks.size());
    }

    /**
     * Checks that the loader can be loaded twice.
     *
     * @param mapped true to use the mapped file access.
     * @throws Exception if loading fails.
     */
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void load_whenLoadedTwice_returnsSameData(final boolean mapped) throws Exception {
        final var file = write("a.xyz", "1 2 3\n4 5 6\n7 8 9\n");
        final var loader = new XYZLoader(2);
        loader.setFileSizeLimitToKeepInMemory(mapped ? Long.MAX_VALUE : 0);
        loader.setFile(file);

        final var first = drain(loader);
        if (!mapped) {
            // like in the other loaders, the stream file access is closed once the file is fully read
            loader.setFile(file);
        }
        final var second = drain(loader);
        loader.close();

        assertEquals(2, first.size());
        assertEquals(2, second.size());
        assertArrayEquals(first.get(1).getVerticesCoordinatesData(), second.get(1).getVerticesCoordinatesData());
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that the listener is notified.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenListener_notifiesStartProgressAndEnd() throws Exception {
        final var text = new StringBuilder();
        for (var i = 0; i < PROGRESS_POINTS; i++) {
            text.append(i).append(" 1 2\n");
        }
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new XYZLoader(listener);
        load(loader, write("a.xyz", text.toString()), true);

        verify(listener, times(1)).onLoadStart(loader);
        verify(listener, times(1)).onLoadEnd(loader);
        verify(listener, org.mockito.Mockito.atLeastOnce()).onLoadProgressChange(
                org.mockito.ArgumentMatchers.eq(loader), org.mockito.ArgumentMatchers.anyFloat());
    }

    /**
     * Checks that asking for another chunk when there are none fails.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var file = write("a.xyz", "1 2 3\n");
        try (var loader = new XYZLoader(file)) {
            final var iterator = loader.load();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that a file without points is rejected and the loader is released.
     *
     * @throws Exception if an error occurs.
     */
    @Test
    void load_whenNoPoints_throwsGeometryDataException() throws Exception {
        final var empty = write("a.xyz", "# only a comment\n\n");
        final var notFinite = write("b.xyz", "NaN 1 2\n");
        try (var loader = new XYZLoader(empty)) {
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
            loader.setFile(notFinite);
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a line with fewer columns reports its line number.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void next_whenLineHasFewerColumns_throwsGeometryDataExceptionWithLine() throws Exception {
        final var file = write("a.xyz", "1 2 3\n4 5 6\n# c\n7 8\n");
        try (var loader = new XYZLoader(file)) {
            loader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            final var ex = assertThrows(GeometryDataException.class, () -> drain(loader));

            assertTrue(ex.getMessage().contains("Line 4"), ex.getMessage());
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a value that is not a number reports its line number, also when it is the first line.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void next_whenValueNotNumber_throwsGeometryDataExceptionWithLine() throws Exception {
        final var late = write("a.xyz", "1 2 3\n4 abc 6\n");
        final var first = write("b.xyz", "1 x 3\n");
        try (var loader = new XYZLoader(late)) {
            loader.setColumns(XYZColumn.X, XYZColumn.Y, XYZColumn.Z);
            final var ex = assertThrows(GeometryDataException.class, () -> drain(loader));

            assertTrue(ex.getMessage().contains("Line 2"), ex.getMessage());
            assertFalse(loader.isLocked());

            loader.setFile(first);
            final var ex2 = assertThrows(GeometryDataException.class, loader::load);
            assertTrue(ex2.getMessage().contains("Line 1"), ex2.getMessage());
        }
    }

    /**
     * Checks that a file with too few columns to detect a layout is rejected.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenTwoColumns_throwsGeometryDataException() throws Exception {
        try (var loader = new XYZLoader(write("a.xyz", "1 2\n3 4\n"))) {
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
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
     * loaded afterwards.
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
        try (var loader = new XYZLoader(write("a.xyz", text.toString()))) {
            assertTrue(loader.isValidFile());
            assertTrue(loader.isValidFile());
            assertThrows(GeometryDataException.class, () -> drain(loader));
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
        try (var loader = new XYZLoader(write("valid.xyz", text))) {
            return loader.isValidFile();
        }
    }

    /**
     * Loads a file with a new loader.
     *
     * @param file     file to be loaded.
     * @param mapped   true to use the mapped file access.
     * @param listener unused, always null.
     * @return chunks of the file.
     * @throws Exception if loading fails.
     */
    private List<DataChunk> load(final File file, final boolean mapped, final GeometryLoaderListener listener)
            throws Exception {
        return load(listener != null ? new XYZLoader(listener) : new XYZLoader(), file, mapped);
    }

    /**
     * Loads a file with a loader.
     *
     * @param loader loader to be used.
     * @param file   file to be loaded.
     * @param mapped true to use the mapped file access.
     * @return chunks of the file.
     * @throws Exception if loading fails.
     */
    private List<DataChunk> load(final XYZLoader loader, final File file, final boolean mapped) throws Exception {
        loader.setFileSizeLimitToKeepInMemory(mapped ? Long.MAX_VALUE : 0);
        loader.setFile(file);
        final var chunks = drain(loader);
        loader.close();
        return chunks;
    }

    /**
     * Loads all the chunks of the file of a loader.
     *
     * @param loader loader with a file.
     * @return chunks of the file.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> drain(final XYZLoader loader) throws Exception {
        final var iterator = loader.load();
        final var chunks = new ArrayList<DataChunk>();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }
}
