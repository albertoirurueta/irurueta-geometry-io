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

import com.irurueta.geometry.io.internal.las.LASFormat;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.withSettings;

/**
 * Tests for {@link LASWriter}. Files are read back with {@link LASLoader}.
 */
class LASWriterTest {

    /**
     * Name of the output file.
     */
    private static final String OUTPUT_NAME = "output.las";

    /**
     * Tolerance of coordinates, which have a scale of 0.001.
     */
    private static final float COORDINATE_DELTA = 1e-3f;

    /**
     * Tolerance of scan angles, which have a resolution of 0.006 degrees in LAS 1.4.
     */
    private static final float ANGLE_DELTA = 1e-2f;

    /**
     * Tolerance of double comparisons.
     */
    private static final double DELTA = 1e-9;

    /**
     * Number of points of the sample.
     */
    private static final int POINT_COUNT = 3;

    /**
     * Coordinates of the sample points.
     */
    private static final float[] POINTS = {1.5f, -2.25f, 3.125f, 4.0f, 5.0f, 6.0f, -7.5f, 8.5f, 9.75f};

    /**
     * Colors of the sample points.
     */
    private static final short[] COLORS = {0, 128, 255, 10, 20, 30, 255, 255, 255};

    /**
     * Values of each LAS attribute for the sample points, which fit in every record format.
     */
    private static final Map<LASAttribute, float[]> VALUES = Map.ofEntries(
            Map.entry(LASAttribute.INTENSITY, new float[]{0.0f, 255.0f, 65535.0f}),
            Map.entry(LASAttribute.RETURN_NUMBER, new float[]{1.0f, 2.0f, 3.0f}),
            Map.entry(LASAttribute.NUMBER_OF_RETURNS, new float[]{3.0f, 3.0f, 3.0f}),
            Map.entry(LASAttribute.CLASSIFICATION, new float[]{2.0f, 6.0f, 31.0f}),
            Map.entry(LASAttribute.SCAN_ANGLE, new float[]{-10.0f, 0.0f, 20.0f}),
            Map.entry(LASAttribute.USER_DATA, new float[]{0.0f, 7.0f, 255.0f}),
            Map.entry(LASAttribute.POINT_SOURCE_ID, new float[]{1.0f, 500.0f, 65535.0f}),
            Map.entry(LASAttribute.GPS_TIME, new float[]{1000.0f, 2000.5f, 3000.25f}),
            Map.entry(LASAttribute.NIR, new float[]{10.0f, 1000.0f, 65535.0f}),
            Map.entry(LASAttribute.CLASSIFICATION_FLAGS, new float[]{0.0f, 5.0f, 15.0f}),
            Map.entry(LASAttribute.SCANNER_CHANNEL, new float[]{0.0f, 1.0f, 3.0f}),
            Map.entry(LASAttribute.SCAN_DIRECTION, new float[]{0.0f, 1.0f, 0.0f}),
            Map.entry(LASAttribute.EDGE_OF_FLIGHT_LINE, new float[]{1.0f, 0.0f, 1.0f}));

    /**
     * Offset in the header of the generating software.
     */
    private static final int SOFTWARE_OFFSET = 58;

    /**
     * Length of the generating software field.
     */
    private static final int SOFTWARE_LENGTH = 32;

    /**
     * Offset in the header of the day of the year.
     */
    private static final int DAY_OFFSET = 90;

    /**
     * Offset in the header of the year.
     */
    private static final int YEAR_OFFSET = 92;

    /**
     * Offset in the header of the record format.
     */
    private static final int FORMAT_OFFSET = 104;

    /**
     * Offset in the header of the 32-bit number of points.
     */
    private static final int LEGACY_COUNT_OFFSET = 107;

    /**
     * Offset in the header of the five 32-bit counts by return.
     */
    private static final int LEGACY_RETURNS_OFFSET = 111;

    /**
     * Offset in the header of the scale.
     */
    private static final int SCALE_OFFSET = 131;

    /**
     * Offset in the header of the offset.
     */
    private static final int OFFSET_OFFSET = 155;

    /**
     * Offset in the header of the bounds (max x, min x, max y, min y, max z, min z).
     */
    private static final int BOUNDS_OFFSET = 179;

    /**
     * Offset in the header of the 64-bit number of points of LAS 1.4.
     */
    private static final int EXTENDED_COUNT_OFFSET = 247;

    /**
     * Offset in the header of the fifteen 64-bit counts by return of LAS 1.4.
     */
    private static final int EXTENDED_RETURNS_OFFSET = 255;

    /**
     * Header size of LAS 1.2.
     */
    private static final int HEADER_1_2 = 227;

    /**
     * Header size of LAS 1.4.
     */
    private static final int HEADER_1_4 = 375;

    /**
     * Year of the fixed clock.
     */
    private static final int CLOCK_YEAR = 2026;

    /**
     * Day of the year of the fixed clock (5 March).
     */
    private static final int CLOCK_DAY = 64;

    /**
     * Instant of the fixed clock.
     */
    private static final String CLOCK_INSTANT = "2026-03-05T10:00:00Z";

    /**
     * Origin of the UTM sample.
     */
    private static final double[] UTM_ORIGIN = {500000.0, 4500000.0, 100.0};

    /**
     * Coordinates of the UTM sample relative to its origin.
     */
    private static final float[] UTM_POINTS = {123.456f, 7.891f, 0.5f, 200.25f, 300.5f, 1.25f};

    /**
     * Tolerance of absolute UTM coordinates.
     */
    private static final double UTM_DELTA = 1e-3;

    /**
     * Scale of one half.
     */
    private static final double HALF_SCALE = 0.5;

    /**
     * Large scale that makes a large coordinate fit.
     */
    private static final double LARGE_SCALE = 0.01;

    /**
     * Coordinate that does not fit with the default scale.
     */
    private static final float LARGE_COORDINATE = 1.0e7f;

    /**
     * Exact tolerance of floats.
     */
    private static final float EXACT_DELTA = 1e-6f;

    /**
     * Tolerance of the coordinates of many points.
     */
    private static final float BLOCK_DELTA = 1e-2f;

    /**
     * Number of axes.
     */
    private static final int AXES = 3;

    /**
     * Number of color components with alpha.
     */
    private static final int RGBA = 4;

    /**
     * Mask of an unsigned 16-bit value.
     */
    private static final int UNSIGNED_SHORT = 0xFFFF;

    /**
     * Offset in the header of the minor version.
     */
    private static final int MINOR_OFFSET = 25;

    /**
     * Minor version of LAS 1.4.
     */
    private static final int MINOR_1_4 = 4;

    /**
     * Record format 3.
     */
    private static final int FORMAT_3 = 3;

    /**
     * Record format 6.
     */
    private static final int FORMAT_6 = 6;

    /**
     * Record format 7.
     */
    private static final int FORMAT_7 = 7;

    /**
     * Record format 8.
     */
    private static final int FORMAT_8 = 8;

    /**
     * Number of points of a sample that needs one block.
     */
    private static final int SMALL_COUNT = 5000;

    /**
     * Number of points of a sample that needs several blocks.
     */
    private static final int LARGE_COUNT = 9000;

    /**
     * Highest return number of LAS 1.2.
     */
    private static final float MAX_LEGACY_RETURN = 7.0f;

    /**
     * Highest return number of LAS 1.4.
     */
    private static final float MAX_EXTENDED_RETURN = 15.0f;

    /**
     * Highest scan angle rank of LAS 1.2.
     */
    private static final float MAX_RANK = 127.0f;

    /**
     * Lowest scan angle rank of LAS 1.2.
     */
    private static final float MIN_RANK = -128.0f;

    /**
     * Folder for the files.
     */
    @TempDir
    private File folder;

    /**
     * Output file.
     */
    private File output;

    /**
     * Creates the output file.
     */
    @BeforeEach
    void setUp() {
        output = new File(folder, OUTPUT_NAME);
    }

    /**
     * Checks the defaults of a new writer.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenFile_hasDefaults() throws Exception {
        final var writer = new LASWriter(createLoader(), output);

        assertEquals(LASVersion.V1_2, writer.getVersion());
        assertEquals(LASWriter.DEFAULT_SCALE, writer.getScale(), DELTA);
        assertEquals(output, writer.getFile());
        assertTrue(writer.isReady());
    }

    /**
     * Checks the constructors with a listener and with streams.
     *
     * @throws Exception if something fails.
     */
    @Test
    void constructor_whenListenerOrStream_isReady() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var out = new ByteArrayOutputStream();

        final var withFile = new LASWriter(createLoader(), output, listener);
        final var withStream = new LASWriter(createLoader(), out);
        final var withBoth = new LASWriter(createLoader(), out, listener);

        assertEquals(listener, withFile.getListener());
        assertEquals(output, withFile.getFile());
        assertEquals(out, withStream.getStream());
        assertEquals(listener, withBoth.getListener());
        assertEquals(out, withBoth.getStream());
    }

    /**
     * Checks the setters.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenValid_storeValues() throws Exception {
        final var writer = new LASWriter(createLoader(), output);

        writer.setVersion(LASVersion.V1_4);
        writer.setScale(HALF_SCALE);

        assertEquals(LASVersion.V1_4, writer.getVersion());
        assertEquals(HALF_SCALE, writer.getScale(), DELTA);
    }

    /**
     * Checks that invalid values are rejected.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenInvalid_throwIllegalArgumentException() throws Exception {
        final var writer = new LASWriter(createLoader(), output);

        assertThrows(IllegalArgumentException.class, () -> writer.setVersion(null));
        assertThrows(IllegalArgumentException.class, () -> writer.setScale(0.0));
        assertThrows(IllegalArgumentException.class, () -> writer.setScale(-1.0));
        assertThrows(IllegalArgumentException.class, () -> writer.setScale(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> writer.setScale(Double.POSITIVE_INFINITY));
        assertEquals(LASVersion.V1_2, writer.getVersion());
        assertEquals(LASWriter.DEFAULT_SCALE, writer.getScale(), DELTA);
    }

    /**
     * Checks that the setters fail while writing.
     *
     * @throws Exception if something fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var locked = new AtomicInteger();
        final var writer = new LASWriter(createLoader(points(POINTS)), output, listener);
        doAnswer(invocation -> {
            try {
                writer.setScale(1.0);
            } catch (final LockedException e) {
                locked.incrementAndGet();
            }
            try {
                writer.setVersion(LASVersion.V1_4);
            } catch (final LockedException e) {
                locked.incrementAndGet();
            }
            return null;
        }).when(listener).onWriteStart(writer);

        writer.write();

        assertEquals(2, locked.get());
        assertEquals(LASWriter.DEFAULT_SCALE, writer.getScale(), DELTA);
    }

    /**
     * Checks that each record format is chosen from the data and read back with equal data.
     *
     * @param version  version to write.
     * @param gps      true if the source has GPS time.
     * @param colors   true if the source has colors.
     * @param nir      true if the source has near infrared.
     * @param expected expected record format.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("recordFormats")
    void write_whenDataSelectsFormat_readsBackEqualData(final LASVersion version, final boolean gps,
                                                         final boolean colors, final boolean nir,
                                                         final int expected) throws Exception {
        final var chunk = points(POINTS);
        for (final var attribute : LASAttribute.values()) {
            final var held = switch (attribute) {
                case GPS_TIME -> gps;
                case NIR -> nir;
                case CLASSIFICATION_FLAGS, SCANNER_CHANNEL -> version == LASVersion.V1_4;
                default -> true;
            };
            if (held) {
                chunk.addVertexAttribute(new VertexAttribute(attribute.getAttributeName(), 1,
                        VALUES.get(attribute).clone()));
            }
        }
        if (colors) {
            chunk.setColorData(COLORS.clone());
            chunk.setColorComponents(POINT_COUNT);
        }
        final var writer = new LASWriter(createLoader(chunk), output);
        writer.setVersion(version);

        writer.write();

        assertTrue(writer.getLostFeatures().isEmpty());
        final var header = header(output);
        assertEquals(expected, header.get(FORMAT_OFFSET));
        final var loaded = load(output);
        assertArrayEquals(POINTS, loaded.getVerticesCoordinatesData(), COORDINATE_DELTA);
        if (colors) {
            assertArrayEquals(COLORS, loaded.getColorData());
        } else if (!LASFormat.hasColor(expected)) {
            assertFalse(loaded.isColorDataAvailable());
        }
        for (final var attribute : loaded.getVertexAttributes()) {
            final var source = chunk.getVertexAttribute(attribute.getName());
            final var expectedValues = source != null ? source.getValues() : new float[POINT_COUNT];
            assertArrayEquals(expectedValues, attribute.getValues(), ANGLE_DELTA, attribute.getName());
        }
        assertEquals(gps || version == LASVersion.V1_4, loaded.getVertexAttribute("gps_time") != null);
        assertEquals(nir, loaded.getVertexAttribute("nir") != null);
    }

    /**
     * Checks that values are rounded and clamped to the range of their field.
     *
     * @param version version to write.
     * @param maxReturn maximum return number of the format.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("versionsAndReturns")
    void write_whenValuesAreOutOfRange_roundsAndClamps(final LASVersion version, final float maxReturn)
            throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("intensity", 1, new float[]{70000.0f, -5.0f, 10.6f}));
        chunk.addVertexAttribute(new VertexAttribute("return_number", 1, new float[]{40.0f, -1.0f, 2.4f}));
        chunk.addVertexAttribute(new VertexAttribute("user_data", 1, new float[]{300.0f, Float.NaN, 1.5f}));
        chunk.addVertexAttribute(new VertexAttribute("point_source_id", 1, new float[]{70000.0f, 3.0f, 4.0f}));
        final var writer = new LASWriter(createLoader(chunk), output);
        writer.setVersion(version);

        writer.write();

        final var loaded = load(output);
        assertArrayEquals(new float[]{65535.0f, 0.0f, 11.0f},
                loaded.getVertexAttribute("intensity").getValues());
        assertArrayEquals(new float[]{maxReturn, 0.0f, 2.0f},
                loaded.getVertexAttribute("return_number").getValues());
        assertArrayEquals(new float[]{255.0f, 0.0f, 2.0f},
                loaded.getVertexAttribute("user_data").getValues());
        assertArrayEquals(new float[]{65535.0f, 3.0f, 4.0f},
                loaded.getVertexAttribute("point_source_id").getValues());
    }

    /**
     * Checks that a scan angle is clamped to the range of its field.
     *
     * @param version version to write.
     * @param limit    expected value for an angle of 1000 degrees.
     * @param lowLimit expected value for an angle of -1000 degrees.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @MethodSource("versionsAndAngleLimits")
    void write_whenScanAngleIsOutOfRange_clamps(final LASVersion version, final float limit, final float lowLimit)
            throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("scan_angle", 1, new float[]{1000.0f, -1000.0f, 0.0f}));
        final var writer = new LASWriter(createLoader(chunk), output);
        writer.setVersion(version);

        writer.write();

        assertArrayEquals(new float[]{limit, lowLimit, 0.0f},
                load(output).getVertexAttribute("scan_angle").getValues(), ANGLE_DELTA * 2);
    }

    /**
     * Checks that colors of 8 bits fill the 16-bit fields.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenColors_storesThemMultipliedBy257() throws Exception {
        final var chunk = points(POINTS);
        chunk.setColorData(COLORS.clone());
        chunk.setColorComponents(POINT_COUNT);
        final var writer = new LASWriter(createLoader(chunk), output);

        writer.write();

        final var bytes = ByteBuffer.wrap(Files.readAllBytes(output.toPath())).order(ByteOrder.LITTLE_ENDIAN);
        final var firstRecord = HEADER_1_2;
        final var colorOffset = firstRecord + 20;
        assertEquals(0, bytes.getShort(colorOffset) & UNSIGNED_SHORT);
        assertEquals(128 * 257, bytes.getShort(colorOffset + 2) & UNSIGNED_SHORT);
        assertEquals(255 * 257, bytes.getShort(colorOffset + 4) & UNSIGNED_SHORT);
    }

    /**
     * Checks that the scale is written and applied.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenScaleIsSet_storesItAndRoundsCoordinates() throws Exception {
        final var writer = new LASWriter(createLoader(points(POINTS)), output);
        writer.setScale(HALF_SCALE);

        writer.write();

        final var header = header(output);
        for (var axis = 0; axis < AXES; axis++) {
            assertEquals(HALF_SCALE, header.getDouble(SCALE_OFFSET + axis * Double.BYTES), DELTA);
        }
        final var coords = load(output).getVerticesCoordinatesData();
        assertArrayEquals(new float[]{1.5f, -2.0f, 3.0f, 4.0f, 5.0f, 6.0f, -7.5f, 8.5f, 10.0f}, coords, EXACT_DELTA);
    }

    /**
     * Checks that the origin is the offset of the header and keeps the precision of UTM coordinates.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenUtmCoordinates_usesOriginAsOffset() throws Exception {
        final var writer = new LASWriter(createLoader(points(UTM_POINTS)), output);
        writer.setOrigin(UTM_ORIGIN[0], UTM_ORIGIN[1], UTM_ORIGIN[2]);

        writer.write();

        final var header = header(output);
        for (var axis = 0; axis < AXES; axis++) {
            assertEquals(UTM_ORIGIN[axis], header.getDouble(OFFSET_OFFSET + axis * Double.BYTES), DELTA);
        }
        assertEquals(UTM_ORIGIN[0] + UTM_POINTS[3], header.getDouble(BOUNDS_OFFSET), UTM_DELTA);
        assertEquals(UTM_ORIGIN[0] + UTM_POINTS[0], header.getDouble(BOUNDS_OFFSET + Double.BYTES), UTM_DELTA);
        final var reader = new LASLoader(output);
        reader.setOrigin(UTM_ORIGIN[0], UTM_ORIGIN[1], UTM_ORIGIN[2]);
        final var coords = loadAll(reader).getVerticesCoordinatesData();
        assertArrayEquals(UTM_POINTS, coords, COORDINATE_DELTA);
        final var global = new LASLoader(output);
        global.setOriginSubtracted(false);
        assertEquals(UTM_ORIGIN[1] + UTM_POINTS[1], loadAll(global).getVerticesCoordinatesData()[1], HALF_SCALE);
    }

    /**
     * Checks that the origin of a point cloud source is used by default.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenSourceIsPointCloudLoader_usesItsOrigin() throws Exception {
        final var source = mock(PointCloudLoader.class,
                withSettings().useConstructor().defaultAnswer(CALLS_REAL_METHODS));
        doReturn(true).when(source).isReady();
        doAnswer(invocation -> {
            source.resolveOrigin(UTM_ORIGIN[0], UTM_ORIGIN[1], UTM_ORIGIN[2]);
            return iteratorOf(points(UTM_POINTS));
        }).when(source).load();
        final var writer = new LASWriter(source, output);

        writer.write();

        final var header = header(output);
        assertEquals(UTM_ORIGIN[0], header.getDouble(OFFSET_OFFSET), DELTA);
        assertEquals(UTM_ORIGIN[1], header.getDouble(OFFSET_OFFSET + Double.BYTES), DELTA);
    }

    /**
     * Checks the header of LAS 1.2: bounds, counts, counts by return, software and date.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVersion12_writesHeaderValues() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("return_number", 1, new float[]{1.0f, 2.0f, 1.0f}));
        final var writer = new LASWriter(createLoader(chunk), output);
        writer.setClock(Clock.fixed(Instant.parse(CLOCK_INSTANT), ZoneOffset.UTC));

        writer.write();

        final var header = header(output);
        assertEquals(2, header.get(MINOR_OFFSET));
        assertEquals(POINT_COUNT, header.getInt(LEGACY_COUNT_OFFSET));
        assertEquals(2, header.getInt(LEGACY_RETURNS_OFFSET));
        assertEquals(1, header.getInt(LEGACY_RETURNS_OFFSET + Integer.BYTES));
        assertEquals(0, header.getInt(LEGACY_RETURNS_OFFSET + 2 * Integer.BYTES));
        assertEquals(CLOCK_DAY, header.getShort(DAY_OFFSET));
        assertEquals(CLOCK_YEAR, header.getShort(YEAR_OFFSET));
        assertTrue(software(header).startsWith("irurueta-geometry-io"));
        final var maxima = new double[]{4.0, 8.5, 9.75};
        final var minima = new double[]{-7.5, -2.25, 3.125};
        for (var axis = 0; axis < AXES; axis++) {
            assertEquals(maxima[axis], header.getDouble(BOUNDS_OFFSET + 2 * axis * Double.BYTES), DELTA);
            assertEquals(minima[axis], header.getDouble(BOUNDS_OFFSET + (2 * axis + 1) * Double.BYTES), DELTA);
        }
        assertEquals(HEADER_1_2 + POINT_COUNT * 20L, output.length());
    }

    /**
     * Checks the header of LAS 1.4: counts by return and the 64-bit number of points.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVersion14_writesExtendedHeaderValues() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("return_number", 1, new float[]{1.0f, 15.0f, 15.0f}));
        final var writer = new LASWriter(createLoader(chunk), output);
        writer.setVersion(LASVersion.V1_4);
        writer.setClock(Clock.fixed(Instant.parse(CLOCK_INSTANT), ZoneOffset.UTC));

        writer.write();

        final var header = header(output);
        assertEquals(MINOR_1_4, header.get(MINOR_OFFSET));
        assertEquals(FORMAT_6, header.get(FORMAT_OFFSET));
        assertEquals(0, header.getInt(LEGACY_COUNT_OFFSET));
        assertEquals(POINT_COUNT, header.getLong(EXTENDED_COUNT_OFFSET));
        assertEquals(1, header.getLong(EXTENDED_RETURNS_OFFSET));
        assertEquals(2, header.getLong(EXTENDED_RETURNS_OFFSET + 14 * Long.BYTES));
        assertEquals(CLOCK_DAY, header.getShort(DAY_OFFSET));
        assertEquals(HEADER_1_4 + POINT_COUNT * 30L, output.length());
    }

    /**
     * Checks that an empty source writes only a header with zero bounds.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenNoPoints_writesOnlyHeader() throws Exception {
        final var writer = new LASWriter(createLoader(), output);

        writer.write();

        final var header = header(output);
        assertEquals(0, header.getInt(LEGACY_COUNT_OFFSET));
        assertEquals(0.0, header.getDouble(BOUNDS_OFFSET), DELTA);
        assertEquals(HEADER_1_2, output.length());
    }

    /**
     * Checks that attributes missing in a chunk are written as 0 and that several chunks are written.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenChunksHaveDifferentAttributes_completesWithZeros() throws Exception {
        final var first = points(POINTS);
        first.addVertexAttribute(new VertexAttribute("intensity", 1, new float[]{1.0f, 2.0f, 3.0f}));
        final var second = points(UTM_POINTS);
        final var writer = new LASWriter(createLoader(first, second), output);

        writer.write();

        final var loaded = load(output);
        assertArrayEquals(new float[]{1.0f, 2.0f, 3.0f, 0.0f, 0.0f}, loaded.getVertexAttribute("intensity")
                .getValues());
    }

    /**
     * Checks that a mesh is written as its vertices and its triangles are reported as lost.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenMesh_writesVerticesAndReportsTriangles() throws Exception {
        final var chunk = points(POINTS);
        chunk.setPrimitiveType(PrimitiveType.TRIANGLES);
        chunk.setIndicesData(new int[]{0, 1, 2});
        final var writer = new LASWriter(createLoader(chunk), output);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.TRIANGLES), writer.getLostFeatures());
        assertArrayEquals(POINTS, load(output).getVerticesCoordinatesData(), COORDINATE_DELTA);
    }

    /**
     * Checks that normals, alpha and unknown attributes are lost, and strict mode throws.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenDataIsNotHeld_reportsLostFeatures() throws Exception {
        final var chunk = points(POINTS);
        chunk.setNormalsData(new float[]{0, 0, 1, 0, 0, 1, 0, 0, 1});
        chunk.setColorData(new short[]{1, 2, 3, 100, 4, 5, 6, 100, 7, 8, 9, 100});
        chunk.setColorComponents(RGBA);
        chunk.addVertexAttribute(new VertexAttribute("other", 1, new float[]{1, 2, 3}));
        chunk.addVertexAttribute(new VertexAttribute("intensity", 1, new float[]{1, 2, 3}));
        final var writer = new LASWriter(createLoader(chunk), output);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.NORMALS, GeometryFeature.COLOR_ALPHA,
                GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
        final var loaded = load(output);
        assertFalse(loaded.isNormalsDataAvailable());
        assertNull(loaded.getVertexAttribute("other"));
        assertArrayEquals(new float[]{1, 2, 3}, loaded.getVertexAttribute("intensity").getValues());

        final var strict = new LASWriter(createLoader(chunk), new File(folder, "strict.las"));
        strict.setStrict(true);
        assertThrows(LostDataException.class, strict::write);
    }

    /**
     * Checks which attributes are held in each version.
     *
     * @throws Exception if something fails.
     */
    @Test
    void holdsAttribute_whenNameAndVersion_returnsExpected() throws Exception {
        final var writer = new LASWriter(createLoader(), output);

        assertTrue(writer.holdsAttribute("intensity"));
        assertTrue(writer.holdsAttribute("nir"));
        assertFalse(writer.holdsAttribute("classification_flags"));
        assertFalse(writer.holdsAttribute("scanner_channel"));
        assertFalse(writer.holdsAttribute("other"));
        writer.setVersion(LASVersion.V1_4);
        assertTrue(writer.holdsAttribute("classification_flags"));
        assertTrue(writer.holdsAttribute("scanner_channel"));
        assertFalse(writer.holdsAttribute("other"));
        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES), writer.getHeldFeatures());
    }

    /**
     * Checks that attributes that only exist in LAS 1.4 are lost in LAS 1.2.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVersion12AndExtendedOnlyAttribute_reportsLost() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("scanner_channel", 1, new float[]{1, 2, 3}));
        final var writer = new LASWriter(createLoader(chunk), output);

        writer.write();

        assertEquals(EnumSet.of(GeometryFeature.EXTRA_ATTRIBUTES), writer.getLostFeatures());
    }

    /**
     * Checks that near infrared needs LAS 1.4.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVersion12AndNir_throwsGeometryDataExceptionThatSaysV14() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("nir", 1, new float[]{1, 2, 3}));
        final var writer = new LASWriter(createLoader(chunk), output);

        final var e = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(e.getMessage().contains("V1_4"));
        assertFalse(output.exists());
        assertNoTemporaryFiles();
    }

    /**
     * Checks that a classification above 31 needs LAS 1.4.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVersion12AndClassificationAbove31_throwsGeometryDataExceptionThatSaysV14() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("classification", 1, new float[]{1, 32, 3}));
        final var writer = new LASWriter(createLoader(chunk), output);

        final var e = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(e.getMessage().contains("V1_4"));
        assertFalse(output.exists());
        assertNoTemporaryFiles();
    }

    /**
     * Checks that the same classification is written in LAS 1.4.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenVersion14AndClassificationAbove31_writesIt() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("classification", 1, new float[]{1, 32, 200}));
        final var writer = new LASWriter(createLoader(chunk), output);
        writer.setVersion(LASVersion.V1_4);

        writer.write();

        assertArrayEquals(new float[]{1, 32, 200}, load(output).getVertexAttribute("classification").getValues());
    }

    /**
     * Checks that more points than a 32-bit count holds need LAS 1.4.
     *
     * @throws Exception if something fails.
     */
    @Test
    void writeHeader_whenVersion12AndTooManyPoints_throwsGeometryDataExceptionThatSaysV14() throws Exception {
        final var summary = mock(PointCloudWriter.Summary.class);
        when(summary.getPointCount()).thenReturn(0xFFFFFFFFL + 1);
        when(summary.getAttributes()).thenReturn(new HashMap<>());
        final var writer = new LASWriter(createLoader(), output);

        final var e = assertThrows(GeometryDataException.class,
                () -> writer.writeHeader(new ByteArrayOutputStream(), summary));

        assertTrue(e.getMessage().contains("V1_4"));
    }

    /**
     * Checks that a coordinate that does not fit in 32 bits needs a larger scale, and nothing is left behind.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenCoordinateDoesNotFit_throwsGeometryDataExceptionThatSaysLargerScale() throws Exception {
        final var writer = new LASWriter(createLoader(points(new float[]{LARGE_COORDINATE, 0.0f, 0.0f})), output);

        final var e = assertThrows(GeometryDataException.class, writer::write);

        assertTrue(e.getMessage().contains("larger scale"));
        assertFalse(output.exists());
        assertNoTemporaryFiles();
    }

    /**
     * Checks that a larger scale makes the same coordinate fit.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenLargerScale_writesLargeCoordinate() throws Exception {
        final var writer = new LASWriter(createLoader(points(new float[]{LARGE_COORDINATE, 0.0f, 0.0f})), output);
        writer.setScale(LARGE_SCALE);

        writer.write();

        assertEquals(LARGE_COORDINATE, header(output).getDouble(BOUNDS_OFFSET), LARGE_SCALE);
        final var reader = new LASLoader(output);
        reader.setOriginSubtracted(false);
        assertEquals(LARGE_COORDINATE, loadAll(reader).getVerticesCoordinatesData()[0], 1.0f);
    }

    /**
     * Checks that a stream gets the same bytes as a file and is not closed.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenStream_writesSameBytesAsFileAndKeepsStreamOpen() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("gps_time", 1, new float[]{1, 2, 3}));
        final var clock = Clock.fixed(Instant.parse(CLOCK_INSTANT), ZoneOffset.UTC);
        final var fileWriter = new LASWriter(createLoader(chunk), output);
        fileWriter.setClock(clock);
        fileWriter.write();
        final var out = spy(new ByteArrayOutputStream());
        final var streamWriter = new LASWriter(createLoader(chunk), out);
        streamWriter.setClock(clock);

        streamWriter.write();

        assertArrayEquals(Files.readAllBytes(output.toPath()), out.toByteArray());
        verify(out, never()).close();
        assertNoTemporaryFiles();
    }

    /**
     * Checks that a writer can write twice and the counts by return are not accumulated.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenWrittenTwice_resetsCounts() throws Exception {
        final var chunk = points(POINTS);
        chunk.addVertexAttribute(new VertexAttribute("return_number", 1, new float[]{1.0f, 1.0f, 1.0f}));
        final var loader = createLoader(chunk);
        final var writer = new LASWriter(loader, output);

        writer.write();
        writer.write();

        assertEquals(POINT_COUNT, header(output).getInt(LEGACY_RETURNS_OFFSET));
    }

    /**
     * Checks that the listener is notified.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenListener_isNotified() throws Exception {
        final var listener = mock(GeometryWriterListener.class);
        final var writer = new LASWriter(createLoader(points(POINTS)), output, listener);

        writer.write();

        verify(listener).onWriteStart(writer);
        verify(listener).onWriteEnd(writer);
        verify(listener, atLeastOnce()).onWriteProgressChange(any(GeometryWriter.class), anyFloat());
        verify(listener).onChunkAvailable(any(GeometryWriter.class), any(DataChunk.class));
    }

    /**
     * Checks that the temporary folder is used for the temporary file of the points.
     *
     * @throws Exception if something fails.
     */
    @Test
    void write_whenTemporaryFolderIsSet_leavesNothingBehind() throws Exception {
        final var temporary = new File(folder, "tmp");
        assertTrue(temporary.mkdir());
        final var writer = new LASWriter(createLoader(points(POINTS)), output);
        writer.setTemporaryFolder(temporary);

        writer.write();

        assertEquals(0, temporary.list().length);
        assertEquals(POINT_COUNT, header(output).getInt(LEGACY_COUNT_OFFSET));
    }

    /**
     * Checks that more points than a block hold are written completely.
     *
     * @param count number of points.
     * @throws Exception if something fails.
     */
    @ParameterizedTest
    @ValueSource(ints = {SMALL_COUNT, LARGE_COUNT})
    void write_whenManyPoints_writesAllInBlocks(final int count) throws Exception {
        final var coords = new float[count * 3];
        for (var i = 0; i < coords.length; i++) {
            coords[i] = i * 0.01f;
        }
        final var writer = new LASWriter(createLoader(points(coords)), output);

        writer.write();

        assertEquals(count, header(output).getInt(LEGACY_COUNT_OFFSET));
        assertArrayEquals(coords, load(output).getVerticesCoordinatesData(), BLOCK_DELTA);
    }

    /**
     * Gets the combinations of version and data that select each record format.
     *
     * @return arguments of the tests.
     */
    private static Stream<Arguments> recordFormats() {
        return Stream.of(
                Arguments.of(LASVersion.V1_2, false, false, false, 0),
                Arguments.of(LASVersion.V1_2, true, false, false, 1),
                Arguments.of(LASVersion.V1_2, false, true, false, 2),
                Arguments.of(LASVersion.V1_2, true, true, false, FORMAT_3),
                Arguments.of(LASVersion.V1_4, false, false, false, FORMAT_6),
                Arguments.of(LASVersion.V1_4, true, false, false, FORMAT_6),
                Arguments.of(LASVersion.V1_4, false, true, false, FORMAT_7),
                Arguments.of(LASVersion.V1_4, true, true, false, FORMAT_7),
                Arguments.of(LASVersion.V1_4, true, true, true, FORMAT_8),
                Arguments.of(LASVersion.V1_4, false, false, true, FORMAT_8));
    }

    /**
     * Gets each version with the highest return number that it holds.
     *
     * @return arguments of the tests.
     */
    private static Stream<Arguments> versionsAndReturns() {
        return Stream.of(Arguments.of(LASVersion.V1_2, MAX_LEGACY_RETURN),
                Arguments.of(LASVersion.V1_4, MAX_EXTENDED_RETURN));
    }

    /**
     * Gets each version with the highest scan angle that it holds, in degrees.
     *
     * @return arguments of the tests.
     */
    private static Stream<Arguments> versionsAndAngleLimits() {
        return Stream.of(Arguments.of(LASVersion.V1_2, MAX_RANK, MIN_RANK),
                Arguments.of(LASVersion.V1_4, 32767 * 0.006f, -32768 * 0.006f));
    }

    /**
     * Reads the header of a file.
     *
     * @param file LAS file.
     * @return little endian buffer with the whole file.
     * @throws IOException if the file cannot be read.
     */
    private static ByteBuffer header(final File file) throws IOException {
        return ByteBuffer.wrap(Files.readAllBytes(file.toPath())).order(ByteOrder.LITTLE_ENDIAN);
    }

    /**
     * Gets the generating software of a header.
     *
     * @param header buffer with the file.
     * @return software text.
     */
    private static String software(final ByteBuffer header) {
        final var bytes = new byte[SOFTWARE_LENGTH];
        header.get(SOFTWARE_OFFSET, bytes);
        var length = 0;
        while (length < bytes.length && bytes[length] != 0) {
            length++;
        }
        return new String(bytes, 0, length, StandardCharsets.US_ASCII);
    }

    /**
     * Loads a file with every attribute and returns its first chunk.
     *
     * @param file LAS file.
     * @return chunk, with the coordinates relative to the automatic origin of the loader.
     * @throws Exception if loading fails.
     */
    private static DataChunk load(final File file) throws Exception {
        return loadAll(new LASLoader(file));
    }

    /**
     * Loads every chunk of a loader with every attribute and merges them in one chunk.
     *
     * @param loader loader.
     * @return merged chunk.
     * @throws Exception if loading fails.
     */
    private static DataChunk loadAll(final LASLoader loader) throws Exception {
        loader.setAttributes(EnumSet.allOf(LASAttribute.class));
        final var iterator = loader.load();
        final var chunks = new ArrayList<DataChunk>();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        final var merged = new DataChunk();
        var count = 0;
        for (final var chunk : chunks) {
            count += chunk.getVerticesCoordinatesData().length;
        }
        final var coords = new float[count];
        var at = 0;
        for (final var chunk : chunks) {
            final var data = chunk.getVerticesCoordinatesData();
            System.arraycopy(data, 0, coords, at, data.length);
            at += data.length;
        }
        merged.setVerticesCoordinatesData(coords);
        merged.setPrimitiveType(PrimitiveType.POINTS);
        if (chunks.getFirst().isColorDataAvailable()) {
            merged.setColorData(chunks.getFirst().getColorData());
            merged.setColorComponents(chunks.getFirst().getColorComponents());
        }
        for (final var attribute : chunks.getFirst().getVertexAttributes()) {
            final var values = new float[count / 3];
            var position = 0;
            for (final var chunk : chunks) {
                final var part = chunk.getVertexAttribute(attribute.getName()).getValues();
                System.arraycopy(part, 0, values, position, part.length);
                position += part.length;
            }
            merged.addVertexAttribute(new VertexAttribute(attribute.getName(), 1, values));
        }
        return merged;
    }

    /**
     * Checks that no temporary file of points is left in the folder.
     */
    private void assertNoTemporaryFiles() {
        for (final var name : folder.list()) {
            assertFalse(name.startsWith("las-points-") || name.startsWith("pointcloud-staging-"), name);
        }
    }

    /**
     * Creates a chunk of points.
     *
     * @param coordinates coordinates of the points.
     * @return chunk.
     */
    private static DataChunk points(final float[] coordinates) {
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
        doAnswer(invocation -> iteratorOf(chunks)).when(loader).load();
        return loader;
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
}
