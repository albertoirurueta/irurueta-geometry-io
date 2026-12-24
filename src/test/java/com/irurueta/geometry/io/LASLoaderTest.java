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
import com.irurueta.geometry.io.internal.las.LASHeader;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link LASLoader}.
 */
class LASLoaderTest {

    /**
     * Number of points of generated files.
     */
    private static final int POINTS = 5;

    /**
     * Number of points of the files that are split in chunks.
     */
    private static final int MANY_POINTS = 25;

    /**
     * Maximum number of vertices in a chunk of the tests of chunks.
     */
    private static final int CHUNK_SIZE = 10;

    /**
     * Scale of the generated files.
     */
    private static final double[] SCALE = {0.01, 0.01, 0.01};

    /**
     * Offset of the generated files.
     */
    private static final double[] OFFSET = {100.0, 200.0, 300.0};

    /**
     * Scale of the UTM files.
     */
    private static final double[] UTM_SCALE = {0.001, 0.001, 0.001};

    /**
     * Offset of the UTM files.
     */
    private static final double[] UTM_OFFSET = {500000.0, 4500000.0, 100.0};

    /**
     * Raw x coordinate of the UTM point.
     */
    private static final int UTM_X = 123456;

    /**
     * Raw y coordinate of the UTM point.
     */
    private static final int UTM_Y = 7890;

    /**
     * Raw z coordinate of the UTM point.
     */
    private static final int UTM_Z = 25;

    /**
     * Number of extra bytes of each record.
     */
    private static final int EXTRA_BYTES = 4;

    /**
     * Number of bytes of an extra bytes marker value.
     */
    private static final byte EXTRA_VALUE = 0x7F;

    /**
     * Tolerance for the coordinates and attributes.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Tolerance for the UTM coordinates.
     */
    private static final float UTM_DELTA = 1e-3f;

    /**
     * Tolerance of the scan angle of the extended formats.
     */
    private static final float ANGLE_DELTA = 1e-4f;

    /**
     * Offset of the minor version in the header.
     */
    private static final int MINOR_FIELD = 25;

    /**
     * Offset of the header size in the header.
     */
    private static final int HEADER_SIZE_FIELD = 94;

    /**
     * Offset of the offset to the points in the header.
     */
    private static final int POINTS_FIELD = 96;

    /**
     * Offset of the record format in the header.
     */
    private static final int FORMAT_FIELD = 104;

    /**
     * Offset of the record length in the header.
     */
    private static final int LENGTH_FIELD = 105;

    /**
     * Size of the header of LAS 1.3.
     */
    private static final int HEADER_1_3 = 235;

    /**
     * Bit that marks LAZ in the record format byte.
     */
    private static final int LAZ_BIT = 0x80;

    /**
     * First extended record format.
     */
    private static final int FIRST_EXTENDED = 6;

    /**
     * Minor version 4.
     */
    private static final int MINOR_4 = 4;

    /**
     * Bytes of a truncated header.
     */
    private static final int TRUNCATED_HEADER = 50;

    /**
     * Bits of the classification flags that must be ignored in legacy records.
     */
    private static final int LEGACY_FLAGS = 0xE0;

    /**
     * Fixed origin used in tests.
     */
    private static final double[] FIXED_ORIGIN = {500000.0, 4500000.0, 0.0};

    /**
     * Shift that converts 16-bit colours to 8 bits.
     */
    private static final int COLOR_SHIFT = 8;

    /**
     * Number of colour components.
     */
    private static final int COLOR_COMPONENTS = 3;

    /**
     * Number of chunks of the file with many points.
     */
    private static final int EXPECTED_CHUNKS = 3;

    /**
     * Remainder of the x UTM coordinate after subtracting the automatic origin.
     */
    private static final float UTM_REMAINDER_X = 0.456f;

    /**
     * Remainder of the y UTM coordinate after subtracting the automatic origin.
     */
    private static final float UTM_REMAINDER_Y = 0.89f;

    /**
     * Remainder of the z UTM coordinate after subtracting the automatic origin.
     */
    private static final float UTM_REMAINDER_Z = 100.025f;

    /**
     * The x UTM coordinate after subtracting the fixed origin.
     */
    private static final float UTM_FIXED_X = 123.456f;

    /**
     * The y UTM coordinate after subtracting the fixed origin.
     */
    private static final float UTM_FIXED_Y = 7.89f;

    /**
     * Offset of the 32-bit count in the header.
     */
    private static final int COUNT_FIELD = 107;

    /**
     * Minor version 3.
     */
    private static final int MINOR_3 = 3;

    /**
     * Colours stored with 16 bits.
     */
    private static final int[] COLORS_16 = {0x0100, 0x0200, 0x0300, 0xFFFF, 0, 0x8000};

    /**
     * Colours stored with 8 bits.
     */
    private static final int[] COLORS_8 = {1, 2, 3, 255, 0, 128};

    /**
     * Offset of y in a record.
     */
    private static final int Y_OFFSET = 4;

    /**
     * Offset of z in a record.
     */
    private static final int Z_OFFSET = 8;

    /**
     * Offset of the intensity in a record.
     */
    private static final int INTENSITY_OFFSET = 12;

    /**
     * Offset of the first flags byte in a record.
     */
    private static final int FLAGS_OFFSET = 14;

    /**
     * Offset of the second flags byte in a record.
     */
    private static final int FLAGS_2_OFFSET = 15;

    /**
     * Offset of the classification (extended) or the scan angle rank (legacy) in a record.
     */
    private static final int CLASSIFICATION_OFFSET = 16;

    /**
     * Offset of the user data in a record.
     */
    private static final int USER_DATA_OFFSET = 17;

    /**
     * Offset of the scan angle (extended) or the point source id (legacy) in a record.
     */
    private static final int SCAN_ANGLE_OFFSET = 18;

    /**
     * Offset of the point source id in an extended record.
     */
    private static final int POINT_SOURCE_EXTENDED_OFFSET = 20;

    /**
     * Shift of the number of returns in legacy records.
     */
    private static final int LEGACY_SHIFT = 3;

    /**
     * Shift of the number of returns and the scanner channel in extended records.
     */
    private static final int EXTENDED_SHIFT = 4;

    /**
     * Scan direction bit.
     */
    private static final int SCAN_DIRECTION_FLAG = 0x40;

    /**
     * Edge of flight line bit.
     */
    private static final int EDGE_FLAG = 0x80;

    /**
     * Temporary folder.
     */
    @TempDir
    private Path tempDir;

    /**
     * Checks the defaults of a new loader.
     */
    @Test
    void constructor_whenDefault_hasDefaults() {
        final var loader = new LASLoader();

        assertEquals(GeometryFormat.LAS, loader.getGeometryFormat());
        assertEquals(LASColorDepth.AUTO, loader.getColorDepth());
        assertEquals(LASLoader.DEFAULT_ATTRIBUTES, loader.getAttributes());
        assertFalse(loader.getAttributes().contains(LASAttribute.EDGE_OF_FLIGHT_LINE));
        assertTrue(loader.getAttributes().contains(LASAttribute.GPS_TIME));
        assertFalse(loader.isReady());
    }

    /**
     * Checks the constructors with a file, a listener and a chunk size.
     *
     * @throws IOException if a file cannot be written.
     */
    @Test
    void constructor_whenFileListenerAndChunkSize_isReady() throws IOException {
        final var file = writeFile("a.las", 2, 1, samples(1, false), 0);
        final var listener = mock(GeometryLoaderListener.class);

        assertTrue(new LASLoader(file).isReady());
        assertTrue(new LASLoader(file, CHUNK_SIZE).isReady());
        assertTrue(new LASLoader(file, listener).isReady());
        assertTrue(new LASLoader(file, listener, CHUNK_SIZE).isReady());
        assertFalse(new LASLoader(listener).isReady());
        assertFalse(new LASLoader(listener, CHUNK_SIZE).isReady());
        assertFalse(new LASLoader(CHUNK_SIZE).isReady());
        assertThrows(IllegalArgumentException.class, () -> new LASLoader(0));
    }

    /**
     * Checks that the setters store their values and reject null.
     *
     * @throws LockedException if the loader is locked.
     */
    @Test
    void setters_whenValid_storeValues() throws LockedException {
        final var loader = new LASLoader();

        loader.setColorDepth(LASColorDepth.BITS_16);
        loader.setAttributes(EnumSet.of(LASAttribute.NIR));

        assertEquals(LASColorDepth.BITS_16, loader.getColorDepth());
        assertEquals(EnumSet.of(LASAttribute.NIR), loader.getAttributes());
        loader.setAttributes(Set.of());
        assertTrue(loader.getAttributes().isEmpty());
        assertThrows(IllegalArgumentException.class, () -> loader.setAttributes(null));
        assertThrows(IllegalArgumentException.class, () -> loader.setColorDepth(null));
    }

    /**
     * Checks that the setters fail while the loader is locked.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var loader = new LASLoader(writeFile("a.las", 2, 1, samples(1, false), 0));
        loader.load();

        assertThrows(LockedException.class, () -> loader.setColorDepth(LASColorDepth.BITS_8));
        assertThrows(LockedException.class, () -> loader.setAttributes(Set.of()));
        assertThrows(LockedException.class, loader::isValidFile);
        assertThrows(LockedException.class, loader::load);
    }

    /**
     * Checks every record format with every attribute: coordinates, colours, bit fields and scan angles.
     *
     * @param format record format.
     * @throws Exception if loading fails.
     */
    @ParameterizedTest
    @MethodSource("formats")
    void load_whenEveryAttributeIsRequested_returnsAvailableAttributes(final int format) throws Exception {
        final var extended = format >= FIRST_EXTENDED;
        final var records = samples(POINTS, extended);
        final var loader = new LASLoader(writeFile("f.las", format >= FIRST_EXTENDED ? MINOR_4 : 2, format,
                records, 0));
        loader.setAttributes(EnumSet.allOf(LASAttribute.class));

        final var chunks = loadAll(loader);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertFalse(chunk.isIndicesDataAvailable());
        assertEquals(LASFormat.hasColor(format), chunk.isColorDataAvailable());
        final var coords = chunk.getVerticesCoordinatesData();
        assertEquals(3 * POINTS, coords.length);
        for (var i = 0; i < POINTS; i++) {
            final var r = records.get(i);
            assertEquals((float) (r.x * SCALE[0] + OFFSET[0]), coords[3 * i], DELTA);
            assertEquals((float) (r.y * SCALE[1] + OFFSET[1]), coords[3 * i + 1], DELTA);
            assertEquals((float) (r.z * SCALE[2] + OFFSET[2]), coords[3 * i + 2], DELTA);
            if (LASFormat.hasColor(format)) {
                final var colors = chunk.getColorData();
                assertEquals(r.r >> COLOR_SHIFT, colors[3 * i]);
                assertEquals(r.g >> COLOR_SHIFT, colors[3 * i + 1]);
                assertEquals(r.b >> COLOR_SHIFT, colors[3 * i + 2]);
            }
        }
        if (LASFormat.hasColor(format)) {
            assertEquals(COLOR_COMPONENTS, chunk.getColorComponents());
        }

        for (final var attribute : LASAttribute.values()) {
            final var vertexAttribute = chunk.getVertexAttribute(attribute.getAttributeName());
            if (!isAvailable(attribute, format)) {
                assertNull(vertexAttribute, attribute.name());
                continue;
            }
            assertNotNull(vertexAttribute, attribute.name());
            assertEquals(1, vertexAttribute.getComponents());
            for (var i = 0; i < POINTS; i++) {
                assertEquals(expected(attribute, records.get(i), extended), vertexAttribute.getValues()[i],
                        ANGLE_DELTA, attribute.name() + " " + i);
            }
        }
    }

    /**
     * Checks the bounding box of a chunk.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenFileHasPoints_setsBoundingBox() throws Exception {
        final var records = samples(POINTS, false);
        final var chunk = loadAll(new LASLoader(writeFile("a.las", 2, 0, records, 0))).getFirst();

        final var first = records.getFirst();
        final var last = records.getLast();
        assertEquals((float) (first.x * SCALE[0] + OFFSET[0]), chunk.getMinX(), DELTA);
        assertEquals((float) (last.x * SCALE[0] + OFFSET[0]), chunk.getMaxX(), DELTA);
        assertEquals((float) (first.y * SCALE[1] + OFFSET[1]), chunk.getMinY(), DELTA);
        assertEquals((float) (last.y * SCALE[1] + OFFSET[1]), chunk.getMaxY(), DELTA);
        assertEquals((float) (first.z * SCALE[2] + OFFSET[2]), chunk.getMinZ(), DELTA);
        assertEquals((float) (last.z * SCALE[2] + OFFSET[2]), chunk.getMaxZ(), DELTA);
    }

    /**
     * Checks that the origin is subtracted automatically from UTM coordinates.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenUtmCoordinatesAndAutomaticOrigin_subtractsOrigin() throws Exception {
        final var loader = new LASLoader(writeUtm());

        final var chunk = loadAll(loader).getFirst();

        assertArrayEquals(new double[]{500123.0, 4500007.0, 0.0}, loader.getOrigin());
        final var coords = chunk.getVerticesCoordinatesData();
        assertEquals(UTM_REMAINDER_X, coords[0], UTM_DELTA);
        assertEquals(UTM_REMAINDER_Y, coords[1], UTM_DELTA);
        assertEquals(UTM_REMAINDER_Z, coords[2], UTM_DELTA);
    }

    /**
     * Checks that a fixed origin is subtracted.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenOriginIsFixed_subtractsFixedOrigin() throws Exception {
        final var loader = new LASLoader(writeUtm());
        loader.setOrigin(FIXED_ORIGIN[0], FIXED_ORIGIN[1], FIXED_ORIGIN[2]);

        final var coords = loadAll(loader).getFirst().getVerticesCoordinatesData();

        assertArrayEquals(FIXED_ORIGIN, loader.getOrigin());
        assertEquals(UTM_FIXED_X, coords[0], UTM_DELTA);
        assertEquals(UTM_FIXED_Y, coords[1], UTM_DELTA);
    }

    /**
     * Checks that no origin is subtracted when it is turned off.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenOriginIsNotSubtracted_keepsCoordinates() throws Exception {
        final var loader = new LASLoader(writeUtm());
        loader.setOriginSubtracted(false);

        final var coords = loadAll(loader).getFirst().getVerticesCoordinatesData();

        assertArrayEquals(new double[]{0.0, 0.0, 0.0}, loader.getOrigin());
        assertEquals((float) (UTM_X * UTM_SCALE[0] + UTM_OFFSET[0]), coords[0]);
        assertEquals((float) (UTM_Y * UTM_SCALE[1] + UTM_OFFSET[1]), coords[1]);
    }

    /**
     * Checks that AUTO takes 16-bit colours when a value exceeds 255.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenColorDepthIsAutoAndValuesAre16Bit_convertsTo8Bit() throws Exception {
        final var loader = new LASLoader(writeFile("c.las", 2, 2, colored(), 0));

        final var colors = loadAll(loader).getFirst().getColorData();

        assertArrayEquals(new short[]{1, 2, 3, 255, 0, 128}, colors);
    }

    /**
     * Checks that AUTO does not take a file as 8-bit because its first points have no colour.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenColorDepthIsAutoAndFirstPointHasNoColor_convertsFrom16Bit() throws Exception {
        final var records = new ArrayList<Rec>();
        records.add(colorRecord(0, 0, 0));
        records.addAll(colored());
        final var loader = new LASLoader(writeFile("c.las", 2, 2, records, 0));

        final var colors = loadAll(loader).getFirst().getColorData();

        assertArrayEquals(new short[]{0, 0, 0, 1, 2, 3, 255, 0, 128}, colors);
    }

    /**
     * Checks that AUTO takes the values as 8-bit ones when none exceeds 255.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenColorDepthIsAutoAndValuesAre8Bit_keepsValues() throws Exception {
        final var loader = new LASLoader(writeFile("c.las", 2, 2, colored8(), 0));

        final var colors = loadAll(loader).getFirst().getColorData();

        assertArrayEquals(new short[]{1, 2, 3, 255, 0, 128}, colors);
    }

    /**
     * Checks that BITS_8 keeps the values and clamps those above 255.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenColorDepthIs8Bit_clampsValues() throws Exception {
        final var loader = new LASLoader(writeFile("c.las", 2, 2, colored(), 0));
        loader.setColorDepth(LASColorDepth.BITS_8);

        final var colors = loadAll(loader).getFirst().getColorData();

        assertArrayEquals(new short[]{255, 255, 255, 255, 0, 255}, colors);
    }

    /**
     * Checks that BITS_16 shifts the values even when they are small.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenColorDepthIs16Bit_shiftsValues() throws Exception {
        final var loader = new LASLoader(writeFile("c.las", 2, 2, colored8(), 0));
        loader.setColorDepth(LASColorDepth.BITS_16);

        final var colors = loadAll(loader).getFirst().getColorData();

        assertArrayEquals(new short[]{0, 0, 0, 0, 0, 0}, colors);
    }

    /**
     * Checks that extra bytes of the records are skipped.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenRecordsHaveExtraBytes_skipsThem() throws Exception {
        final var records = samples(POINTS, false);
        final var loader = new LASLoader(writeFile("e.las", 2, 3, records, EXTRA_BYTES));
        loader.setAttributes(EnumSet.of(LASAttribute.USER_DATA));

        final var chunk = loadAll(loader).getFirst();

        assertEquals(3 * POINTS, chunk.getVerticesCoordinatesData().length);
        for (var i = 0; i < POINTS; i++) {
            assertEquals(records.get(i).userData, chunk.getVertexAttribute("user_data").getValues()[i]);
            assertEquals((float) (records.get(i).z * SCALE[2] + OFFSET[2]),
                    chunk.getVerticesCoordinatesData()[3 * i + 2], DELTA);
        }
    }

    /**
     * Checks versions 1.0 to 1.4.
     *
     * @param minor minor version.
     * @throws Exception if loading fails.
     */
    @ParameterizedTest
    @MethodSource("minors")
    void load_whenVersionIs1x_loadsPoints(final int minor) throws Exception {
        final var records = samples(POINTS, false);
        final var loader = new LASLoader(writeFile("v.las", minor, 1, records, 0));

        final var chunk = loadAll(loader).getFirst();

        assertEquals(3 * POINTS, chunk.getVerticesCoordinatesData().length);
        assertEquals(records.get(2).gps, chunk.getVertexAttribute("gps_time").getValues()[2], DELTA);
    }

    /**
     * Checks a LAS 1.4 file that holds its point count in the 64-bit field.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenCountIs64Bit_readsAllPoints() throws Exception {
        final var file = writeFile("x.las", MINOR_4, FIRST_EXTENDED, samples(POINTS, true), 0);
        final var bytes = Files.readAllBytes(file.toPath());
        // the 32-bit count is 0 in extended formats
        assertEquals(0, ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(COUNT_FIELD));

        assertEquals(3 * POINTS, loadAll(new LASLoader(file)).getFirst().getVerticesCoordinatesData().length);
    }

    /**
     * Checks a selection of attributes.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenAttributesAreSelected_returnsOnlySelected() throws Exception {
        final var loader = new LASLoader(writeFile("s.las", 2, 3, samples(POINTS, false), 0));
        loader.setAttributes(EnumSet.of(LASAttribute.INTENSITY, LASAttribute.GPS_TIME, LASAttribute.NIR));

        final var chunk = loadAll(loader).getFirst();

        assertEquals(2, chunk.getVertexAttributes().size());
        assertNotNull(chunk.getVertexAttribute("intensity"));
        assertNotNull(chunk.getVertexAttribute("gps_time"));
        assertNull(chunk.getVertexAttribute("nir"));
        assertNull(chunk.getVertexAttribute("classification"));
    }

    /**
     * Checks that an empty set of attributes reads none.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenAttributesAreEmpty_returnsNoAttributes() throws Exception {
        final var loader = new LASLoader(writeFile("s.las", 2, 3, samples(POINTS, false), 0));
        loader.setAttributes(Set.of());

        assertFalse(loadAll(loader).getFirst().areVertexAttributesAvailable());
    }

    /**
     * Checks that points are split in chunks and the listener is notified.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenManyPoints_returnsSeveralChunks() throws Exception {
        final var records = samples(MANY_POINTS, false);
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new LASLoader(writeFile("m.las", 2, 1, records, 0), listener, CHUNK_SIZE);

        final var chunks = loadAll(loader);

        assertEquals(EXPECTED_CHUNKS, chunks.size());
        assertEquals(CHUNK_SIZE, chunks.get(0).getVerticesCoordinatesData().length / 3);
        assertEquals(CHUNK_SIZE, chunks.get(1).getVerticesCoordinatesData().length / 3);
        assertEquals(MANY_POINTS - 2 * CHUNK_SIZE, chunks.get(2).getVerticesCoordinatesData().length / 3);
        assertEquals((float) (records.getLast().x * SCALE[0] + OFFSET[0]),
                chunks.get(2).getVerticesCoordinatesData()[3 * (MANY_POINTS - 2 * CHUNK_SIZE - 1)], DELTA);
        verify(listener, times(1)).onLoadStart(loader);
        verify(listener, times(1)).onLoadEnd(loader);
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a loader can load its file twice.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenLoadedTwice_returnsSameData() throws Exception {
        final var loader = new LASLoader(writeFile("t.las", 2, 3, samples(POINTS, false), 0), CHUNK_SIZE);

        final var first = loadAll(loader).getFirst().getVerticesCoordinatesData();
        final var second = loadAll(loader).getFirst().getVerticesCoordinatesData();

        assertArrayEquals(first, second);
    }

    /**
     * Checks that both file accesses give the same data.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenFileIsNotKeptInMemory_returnsSameData() throws Exception {
        final var file = writeFile("r.las", 2, 3, samples(MANY_POINTS, false), 0);
        final var mapped = new LASLoader(file, CHUNK_SIZE);
        final var direct = new LASLoader();
        direct.setFileSizeLimitToKeepInMemory(0);
        direct.setFile(file);
        direct.setMaxVerticesInChunk(CHUNK_SIZE);

        final var a = loadAll(mapped);
        final var b = loadAll(direct);

        assertEquals(a.size(), b.size());
        for (var i = 0; i < a.size(); i++) {
            assertArrayEquals(a.get(i).getVerticesCoordinatesData(), b.get(i).getVerticesCoordinatesData());
            assertArrayEquals(a.get(i).getColorData(), b.get(i).getColorData());
            assertArrayEquals(a.get(i).getVertexAttribute("gps_time").getValues(),
                    b.get(i).getVertexAttribute("gps_time").getValues());
        }
    }

    /**
     * Checks that a file without points has no chunks and unlocks the loader.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void load_whenFileHasNoPoints_returnsNoChunksAndUnlocks() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new LASLoader(writeFile("z.las", 2, 0, List.of(), 0), listener);

        final var iterator = loader.load();

        assertFalse(iterator.hasNext());
        assertThrows(NotAvailableException.class, iterator::next);
        assertFalse(loader.isLocked());
        verify(listener, times(1)).onLoadEnd(loader);
    }

    /**
     * Checks that a LAZ file is rejected with a clear message and the loader can be reused.
     *
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenFileIsLaz_throwsGeometryDataException() throws Exception {
        final var file = writeFile("l.las", 2, 0, samples(POINTS, false), 0, true);
        final var loader = new LASLoader(file);

        final var e = assertThrows(GeometryDataException.class, loader::load);

        assertTrue(e.getMessage().contains("LAZ"));
        assertEquals(LASLoader.LAZ_NOT_SUPPORTED, e.getMessage());
        assertFalse(loader.isLocked());
        assertFalse(loader.isValidFile());
    }

    /**
     * Checks that the extension .laz is rejected.
     *
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenExtensionIsLaz_throwsGeometryDataException() throws Exception {
        final var loader = new LASLoader(writeFile("l.LAZ", 2, 0, samples(POINTS, false), 0));

        assertThrows(GeometryDataException.class, loader::load);
        assertFalse(loader.isValidFile());
    }

    /**
     * Checks that a truncated file is rejected.
     *
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenFileIsTruncated_throwsGeometryDataException() throws Exception {
        final var file = writeFile("t.las", 2, 0, samples(POINTS, false), 0);
        final var bytes = Files.readAllBytes(file.toPath());
        final var truncated = tempDir.resolve("short.las");
        Files.write(truncated, java.util.Arrays.copyOf(bytes, bytes.length - 1));
        final var header = tempDir.resolve("header.las");
        Files.write(header, java.util.Arrays.copyOf(bytes, TRUNCATED_HEADER));

        final var points = new LASLoader(truncated.toFile());
        final var cut = new LASLoader(header.toFile());

        assertThrows(GeometryDataException.class, points::load);
        assertFalse(points.isLocked());
        assertFalse(points.isValidFile());
        assertThrows(GeometryDataException.class, cut::load);
        assertFalse(cut.isValidFile());
    }

    /**
     * Checks that a file that is not LAS is rejected.
     *
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenNotLas_returnsFalse() throws Exception {
        final var file = tempDir.resolve("n.las");
        Files.write(file, new byte[LASFormat.HEADER_SIZE_1_2]);

        assertFalse(new LASLoader(file.toFile()).isValidFile());
    }

    /**
     * Checks that a readable header that is not LAZ is valid, and that the loader can load afterwards.
     *
     * @throws Exception if loading fails.
     */
    @Test
    void isValidFile_whenLas_returnsTrue() throws Exception {
        final var loader = new LASLoader(writeFile("v.las", 2, 3, samples(POINTS, false), 0));

        assertTrue(loader.isValidFile());
        assertEquals(1, loadAll(loader).size());
    }

    /**
     * Checks that validating without a file fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new LASLoader();

        assertThrows(IOException.class, loader::isValidFile);
        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Gets the record formats.
     *
     * @return formats 0 to 10.
     */
    private static IntStream formats() {
        return IntStream.rangeClosed(0, LASFormat.MAX_RECORD_FORMAT);
    }

    /**
     * Gets the minor versions.
     *
     * @return minor versions 0 to 4.
     */
    private static IntStream minors() {
        return IntStream.rangeClosed(0, MINOR_4);
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param loader loader to be used.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> loadAll(final LASLoader loader) throws Exception {
        final var iterator = loader.load();
        final var chunks = new ArrayList<DataChunk>();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }

    /**
     * Indicates whether an attribute is read for a record format.
     *
     * @param attribute attribute.
     * @param format    record format.
     * @return true if the format has it.
     */
    private static boolean isAvailable(final LASAttribute attribute, final int format) {
        return switch (attribute) {
            case GPS_TIME -> LASFormat.hasGpsTime(format);
            case NIR -> LASFormat.hasNir(format);
            case CLASSIFICATION_FLAGS, SCANNER_CHANNEL -> format >= FIRST_EXTENDED;
            default -> true;
        };
    }

    /**
     * Gets the expected value of an attribute.
     *
     * @param attribute attribute.
     * @param r         record.
     * @param extended  true for extended formats.
     * @return expected value.
     */
    private static float expected(final LASAttribute attribute, final Rec r, final boolean extended) {
        return switch (attribute) {
            case INTENSITY -> r.intensity;
            case RETURN_NUMBER -> r.returnNumber;
            case NUMBER_OF_RETURNS -> r.numberOfReturns;
            case CLASSIFICATION -> r.classification;
            case SCAN_ANGLE -> extended ? r.scanAngle * LASFormat.SCAN_ANGLE_FACTOR : r.scanAngle;
            case USER_DATA -> r.userData;
            case POINT_SOURCE_ID -> r.pointSource;
            case GPS_TIME -> (float) r.gps;
            case NIR -> r.nir;
            case CLASSIFICATION_FLAGS -> r.classFlags;
            case SCANNER_CHANNEL -> r.channel;
            case SCAN_DIRECTION -> r.scanDirection ? 1.0f : 0.0f;
            case EDGE_OF_FLIGHT_LINE -> r.edge ? 1.0f : 0.0f;
        };
    }

    /**
     * Generates records whose values are valid for a family of formats.
     *
     * @param count    number of records.
     * @param extended true for formats 6 to 10.
     * @return records.
     */
    private static List<Rec> samples(final int count, final boolean extended) {
        final var records = new ArrayList<Rec>();
        for (var i = 0; i < count; i++) {
            records.add(new Rec(1000 + 10 * i, 2000 + 20 * i, 300 + i, 1000 + i,
                    extended ? i % 15 + 1 : i % 5 + 1, extended ? i % 15 + 1 : i % 6 + 1,
                    extended ? 100 + i : i % 31, extended ? i % 16 : 0, extended ? i % 4 : 0,
                    i % 2 == 0, i % 3 == 0, extended ? -1500 + 10 * i : -7 - i, 40 + i, 500 + i,
                    150000.0 + 0.25 * i, 300 + 1000 * i, 400 + 1000 * i, 500 + 1000 * i, 2000 + i));
        }
        return records;
    }

    /**
     * Generates two records with 16-bit colours.
     *
     * @return records.
     */
    private static List<Rec> colored() {
        return colored(COLORS_16);
    }

    /**
     * Generates two records with the colours of an array.
     *
     * @param c six colour components.
     * @return records.
     */
    private static List<Rec> colored(final int[] c) {
        return List.of(colorRecord(c[0], c[1], c[2]), colorRecord(c[3], c[4], c[5]));
    }

    /**
     * Generates two records with 8-bit colours stored in 16-bit fields.
     *
     * @return records.
     */
    private static List<Rec> colored8() {
        return colored(COLORS_8);
    }

    /**
     * Creates a record with a colour.
     *
     * @param r red.
     * @param g green.
     * @param b blue.
     * @return record.
     */
    private static Rec colorRecord(final int r, final int g, final int b) {
        return new Rec(1, 2, 3, 0, 1, 1, 0, 0, 0, false, false, 0, 0, 0, 0.0, r, g, b, 0);
    }

    /**
     * Writes a file with a point whose coordinates are UTM ones.
     *
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File writeUtm() throws IOException {
        final var records = List.of(colorRecord(0, 0, 0).withCoordinates(UTM_X, UTM_Y, UTM_Z));
        return write("utm.las", 2, 0, records, 0, false, UTM_SCALE, UTM_OFFSET);
    }

    /**
     * Writes a file with the default scale and offset.
     *
     * @param name    name of the file.
     * @param minor   minor version.
     * @param format  record format.
     * @param records records.
     * @param extra   number of extra bytes of each record.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile(final String name, final int minor, final int format, final List<Rec> records,
                           final int extra) throws IOException {
        return writeFile(name, minor, format, records, extra, false);
    }

    /**
     * Writes a file with the default scale and offset.
     *
     * @param name    name of the file.
     * @param minor   minor version.
     * @param format  record format.
     * @param records records.
     * @param extra   number of extra bytes of each record.
     * @param laz     true to set the compression bit.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File writeFile(final String name, final int minor, final int format, final List<Rec> records,
                           final int extra, final boolean laz) throws IOException {
        return write(name, minor, format, records, extra, laz, SCALE, OFFSET);
    }

    /**
     * Writes a LAS file: a header generated by {@link LASHeader} (patched for versions 1.0, 1.1 and 1.3) followed
     * by the records.
     *
     * @param name    name of the file.
     * @param minor   minor version (0 to 4).
     * @param format  record format.
     * @param records records.
     * @param extra   number of extra bytes of each record.
     * @param laz     true to set the compression bit.
     * @param scale   scale of the axes.
     * @param offset  offset of the axes.
     * @return file.
     * @throws IOException if the file cannot be written.
     */
    private File write(final String name, final int minor, final int format, final List<Rec> records,
                       final int extra, final boolean laz, final double[] scale, final double[] offset)
            throws IOException {
        final var version = minor == MINOR_4 ? LASVersion.V1_4 : LASVersion.V1_2;
        final var header = new LASHeader(version, format, records.size(), scale, offset, new double[3],
                new double[3]);
        final var headerBuffer = ByteBuffer.allocate(LASFormat.HEADER_SIZE_1_4).order(ByteOrder.LITTLE_ENDIAN);
        header.write(headerBuffer);
        var headerSize = header.getHeaderSize();
        if (minor == MINOR_3) {
            headerSize = HEADER_1_3;
        }
        final var recordLength = LASFormat.recordLength(format) + extra;
        final var out = ByteBuffer.allocate(headerSize + records.size() * recordLength)
                .order(ByteOrder.LITTLE_ENDIAN);
        out.put(headerBuffer.array(), 0, header.getHeaderSize());
        out.position(headerSize);
        out.put(MINOR_FIELD, (byte) minor);
        out.putShort(HEADER_SIZE_FIELD, (short) headerSize);
        out.putInt(POINTS_FIELD, headerSize);
        out.putShort(LENGTH_FIELD, (short) recordLength);
        out.put(FORMAT_FIELD, (byte) (format | (laz ? LAZ_BIT : 0)));
        for (final var record : records) {
            out.put(encode(format, record, extra));
        }
        final var file = tempDir.resolve(name);
        Files.write(file, out.array());
        return file.toFile();
    }

    /**
     * Encodes a record.
     *
     * @param format record format.
     * @param r      values.
     * @param extra  number of extra bytes.
     * @return bytes of the record.
     */
    private static byte[] encode(final int format, final Rec r, final int extra) {
        final var b = ByteBuffer.allocate(LASFormat.recordLength(format) + extra).order(ByteOrder.LITTLE_ENDIAN);
        b.putInt(0, r.x);
        b.putInt(Y_OFFSET, r.y);
        b.putInt(Z_OFFSET, r.z);
        b.putShort(INTENSITY_OFFSET, (short) r.intensity);
        final var flags = (r.scanDirection ? SCAN_DIRECTION_FLAG : 0) | (r.edge ? EDGE_FLAG : 0);
        if (format >= FIRST_EXTENDED) {
            b.put(FLAGS_OFFSET, (byte) (r.returnNumber | r.numberOfReturns << EXTENDED_SHIFT));
            b.put(FLAGS_2_OFFSET, (byte) (r.classFlags | r.channel << EXTENDED_SHIFT | flags));
            b.put(CLASSIFICATION_OFFSET, (byte) r.classification);
            b.put(USER_DATA_OFFSET, (byte) r.userData);
            b.putShort(SCAN_ANGLE_OFFSET, (short) r.scanAngle);
            b.putShort(POINT_SOURCE_EXTENDED_OFFSET, (short) r.pointSource);
        } else {
            b.put(FLAGS_OFFSET, (byte) (r.returnNumber | r.numberOfReturns << LEGACY_SHIFT | flags));
            b.put(FLAGS_2_OFFSET, (byte) (r.classification | LEGACY_FLAGS));
            b.put(CLASSIFICATION_OFFSET, (byte) r.scanAngle);
            b.put(USER_DATA_OFFSET, (byte) r.userData);
            b.putShort(SCAN_ANGLE_OFFSET, (short) r.pointSource);
        }
        if (LASFormat.hasGpsTime(format)) {
            b.putDouble(LASFormat.gpsTimeOffset(format), r.gps);
        }
        if (LASFormat.hasColor(format)) {
            final var at = LASFormat.colorOffset(format);
            b.putShort(at, (short) r.r);
            b.putShort(at + 2, (short) r.g);
            b.putShort(at + 4, (short) r.b);
        }
        if (LASFormat.hasNir(format)) {
            b.putShort(LASFormat.nirOffset(format), (short) r.nir);
        }
        for (var i = 0; i < extra; i++) {
            b.put(LASFormat.recordLength(format) + i, EXTRA_VALUE);
        }
        return b.array();
    }

    /**
     * Values of a record used to generate files.
     *
     * @param x              raw x.
     * @param y              raw y.
     * @param z              raw z.
     * @param intensity      intensity.
     * @param returnNumber   return number.
     * @param numberOfReturns number of returns.
     * @param classification classification.
     * @param classFlags     classification flags (extended formats).
     * @param channel        scanner channel (extended formats).
     * @param scanDirection  scan direction flag.
     * @param edge           edge of flight line flag.
     * @param scanAngle      scan angle rank (legacy) or raw scan angle (extended).
     * @param userData       user data.
     * @param pointSource    point source id.
     * @param gps            GPS time.
     * @param r              red (16 bits).
     * @param g              green (16 bits).
     * @param b              blue (16 bits).
     * @param nir            near infrared.
     */
    private record Rec(int x, int y, int z, int intensity, int returnNumber, int numberOfReturns,
                       int classification, int classFlags, int channel, boolean scanDirection, boolean edge,
                       int scanAngle, int userData, int pointSource, double gps, int r, int g, int b, int nir) {

        /**
         * Gets a copy of this record with other raw coordinates.
         *
         * @param newX raw x.
         * @param newY raw y.
         * @param newZ raw z.
         * @return new record.
         */
        Rec withCoordinates(final int newX, final int newY, final int newZ) {
            return new Rec(newX, newY, newZ, intensity, returnNumber, numberOfReturns, classification, classFlags,
                    channel, scanDirection, edge, scanAngle, userData, pointSource, gps, r, g, b, nir);
        }
    }
}
