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

import com.irurueta.geometry.HomogeneousPoint2D;
import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.io.internal.e57.E57Document;
import com.irurueta.geometry.io.internal.e57.E57Field;
import com.irurueta.geometry.io.internal.e57.E57Format;
import com.irurueta.geometry.io.internal.e57.E57PagedOutput;
import com.irurueta.geometry.io.internal.e57.E57Scan;
import com.irurueta.geometry.io.internal.e57.E57VectorEncoder;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Random;
import java.util.regex.Matcher;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Unit tests for {@link E57Loader}.
 */
class E57LoaderTest {

    /**
     * Seed of the randomisers.
     */
    private static final long SEED = 2026;

    /**
     * Page size of the generated files.
     */
    private static final int PAGE_SIZE = 1024;

    /**
     * Small page size of the generated files.
     */
    private static final int SMALL_PAGE_SIZE = 64;

    /**
     * Length of the header of the E57 file.
     */
    private static final int FILE_HEADER = 48;

    /**
     * Offset of the physical offset of the XML in the header.
     */
    private static final int XML_OFFSET_FIELD = 24;

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Number of scans of the file of several poses.
     */
    private static final int SCAN_COUNT = 4;

    /**
     * Number of chunks of the files of two scans split in two chunks.
     */
    private static final int CHUNK_COUNT = 4;

    /**
     * Index of the last of four chunks.
     */
    private static final int LAST = 3;

    /**
     * Maximum number of vertices in a chunk of the test of trailing invalid points.
     */
    private static final int SMALL_CHUNK = 3;

    /**
     * Number of attributes of the scan with intensity and extra fields.
     */
    private static final int ATTRIBUTE_COUNT = 3;

    /**
     * X coordinate of the UTM point.
     */
    private static final float UTM_X = 500123.46f;

    /**
     * X coordinate of the UTM point as a {@code double}.
     */
    private static final double UTM_VALUE = 500123.46;

    /**
     * X coordinate of the fixed origin.
     */
    private static final double UTM_ORIGIN_X = 500000.0;

    /**
     * Y coordinate of the fixed origin.
     */
    private static final double UTM_ORIGIN_Y = 4500000.0;

    /**
     * Z coordinate of the fixed origin.
     */
    private static final double UTM_ORIGIN_Z = 100.0;

    /**
     * Tolerance of a UTM coordinate stored as a {@code float} without origin.
     */
    private static final float RAW_DELTA = 0.5f;

    /**
     * Tolerance of the spherical coordinates.
     */
    private static final float SPHERICAL_DELTA = 1e-4f;

    /**
     * Number of points of the files that span many pages.
     */
    private static final int MANY_POINTS = 400;

    /**
     * Number of points of the files that are split in chunks.
     */
    private static final int CHUNK_POINTS = 12;

    /**
     * Number of points of the files whose binary section has several packets.
     */
    private static final int LARGE_POINTS = 6000;

    /**
     * Maximum number of vertices in a chunk of the files with several packets.
     */
    private static final int LARGE_CHUNK = 1000;

    /**
     * Index of a page that belongs to the second packet of the files with several packets.
     */
    private static final int LATE_PAGE = 130;

    /**
     * Maximum number of vertices in a chunk of the tests of chunks.
     */
    private static final int CHUNK_SIZE = 10;

    /**
     * Number of records declared above the written ones.
     */
    private static final int MISSING_RECORDS = 10;

    /**
     * Tolerance for the coordinates.
     */
    private static final float DELTA = 1e-5f;

    /**
     * Tolerance for the coordinates computed from scaled integers.
     */
    private static final float SCALED_DELTA = 2e-3f;

    /**
     * Cosine and sine of 45 degrees, which give a quaternion of 90 degrees around Z.
     */
    private static final double HALF_SQRT_2 = Math.sqrt(0.5);

    /**
     * Largest raw value of a 16-bit colour.
     */
    private static final int MAX_16_BITS = 65535;

    /**
     * Pixel size of the generated pinhole images, in metres.
     */
    private static final double PIXEL_SIZE = 1e-5;

    /**
     * Focal length of the generated pinhole images, in metres.
     */
    private static final double FOCAL_LENGTH = 0.01;

    /**
     * Expected focal length in pixels of the generated pinhole images.
     */
    private static final double FOCAL_PIXELS = 1000.0;

    /**
     * Width of the generated images.
     */
    private static final int IMAGE_WIDTH = 640;

    /**
     * Height of the generated images.
     */
    private static final int IMAGE_HEIGHT = 480;

    /**
     * Horizontal principal point of the generated images.
     */
    private static final double PRINCIPAL_X = 320.5;

    /**
     * Vertical principal point of the generated images.
     */
    private static final double PRINCIPAL_Y = 240.5;

    /**
     * Tolerance of the projected pixels.
     */
    private static final double PIXEL_TOLERANCE = 1e-6;

    /**
     * Width of the generated spherical image.
     */
    private static final int SPHERICAL_WIDTH = 100;

    /**
     * Height of the generated spherical image.
     */
    private static final int SPHERICAL_HEIGHT = 50;

    /**
     * Radius of the generated cylindrical image.
     */
    private static final double RADIUS = 4.5;

    /**
     * Number of images written by the tests that mix representations.
     */
    private static final int MIXED_IMAGES = 4;

    /**
     * Number of points of the scans written by the tests that count points.
     */
    private static final int SCAN_POINTS = 3;

    /**
     * Position of the point of the projection tests, in the frame of the camera (x right, y up, looking along -z).
     */
    private static final double[] CAMERA_POINT = {0.5, 0.25, -2.0};

    /**
     * Pose rotation of the projection tests: 90 degrees around z.
     */
    private static final double[] ROTATION_Z_90 = {HALF_SQRT_2, 0.0, 0.0, HALF_SQRT_2};

    /**
     * Pose translation of the projection tests.
     */
    private static final double[] CENTER = {1.0, 2.0, 3.0};

    /**
     * Pinhole representation used by the tests.
     */
    private static final String PINHOLE = "<pinholeRepresentation type=\"Structure\">"
            + "<imageWidth type=\"Integer\">640</imageWidth><imageHeight type=\"Integer\">480</imageHeight>"
            + "<focalLength type=\"Float\">0.01</focalLength><pixelWidth type=\"Float\">1e-5</pixelWidth>"
            + "<pixelHeight type=\"Float\">1e-5</pixelHeight>"
            + "<principalPointX type=\"Float\">320.5</principalPointX>"
            + "<principalPointY type=\"Float\">240.5</principalPointY></pinholeRepresentation>";

    /**
     * Name of the folder file.
     */
    private static final String FILE_NAME = "scan.e57";

    /**
     * Folder for the generated files.
     */
    @TempDir
    private File folder;

    /**
     * Checks the defaults and the format.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenDefault_hasDefaults() throws Exception {
        final var loader = new E57Loader();

        assertEquals(GeometryFormat.E57, loader.getGeometryFormat());
        assertTrue(loader.isExtraAttributesEnabled());
        assertTrue(loader.isPoseApplied());
        assertFalse(loader.isReady());
        assertTrue(new E57Loader(cartesian(1)).isReady());
    }

    /**
     * Checks all the constructors.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenArguments_setsThem() throws Exception {
        final var file = cartesian(1);
        final var listener = mock(GeometryLoaderListener.class);

        assertEquals(CHUNK_SIZE, new E57Loader(CHUNK_SIZE).getMaxVerticesInChunk());
        assertEquals(CHUNK_SIZE, new E57Loader(file, CHUNK_SIZE).getMaxVerticesInChunk());
        assertEquals(CHUNK_SIZE, new E57Loader(listener, CHUNK_SIZE).getMaxVerticesInChunk());
        assertEquals(CHUNK_SIZE, new E57Loader(file, listener, CHUNK_SIZE).getMaxVerticesInChunk());
        assertTrue(new E57Loader(listener).getListener() == listener);
        assertTrue(new E57Loader(file, listener).isReady());
        assertThrows(IllegalArgumentException.class, () -> new E57Loader(0));
    }

    /**
     * Checks a scan with Cartesian coordinates.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenCartesianScan_returnsPoints() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("room", fields(dbl("cartesianX"),
                dbl("cartesianY"), dbl("cartesianZ")), cols(new double[]{1, 2, 3, -4}, new double[]{0.5, 1.5, 2.5, 3.5},
                new double[]{-1, 0, 1, 2})));
        final var loader = new E57Loader(file);

        final var chunks = loadAll(loader);

        assertEquals(1, chunks.size());
        final var chunk = chunks.getFirst();
        assertEquals("room", chunk.getName());
        assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
        assertArrayEquals(new float[]{1, 0.5f, -1, 2, 1.5f, 0, 3, 2.5f, 1, -4, 3.5f, 2},
                chunk.getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{-4, 0.5f, -1},
                new float[]{chunk.getMinX(), chunk.getMinY(), chunk.getMinZ()}, DELTA);
        assertArrayEquals(new float[]{3, 3.5f, 2},
                new float[]{chunk.getMaxX(), chunk.getMaxY(), chunk.getMaxZ()}, DELTA);
        assertNull(chunk.getColorData());
        assertNull(chunk.getNormalsData());
        assertFalse(chunk.areVertexAttributesAvailable());
        assertArrayEquals(new double[]{0, 0, 0}, loader.getOrigin());
        assertFalse(loader.isLocked());
    }

    /**
     * Checks a scan with spherical coordinates and single precision floats.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenSphericalScan_convertsToCartesian() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("sph", fields(sgl("sphericalRange"),
                sgl("sphericalAzimuth"), sgl("sphericalElevation")), cols(new double[]{2, 2, 3},
                new double[]{0, Math.PI / 2, 0}, new double[]{0, 0, Math.PI / 2})));

        final var chunk = loadAll(new E57Loader(file)).getFirst();

        assertArrayEquals(new float[]{2, 0, 0, 0, 2, 0, 0, 0, 3}, chunk.getVerticesCoordinatesData(), SPHERICAL_DELTA);
    }

    /**
     * Checks that Cartesian coordinates win over spherical ones and that the spherical invalid state is used.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenSphericalHasInvalidState_skipsInvalid() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("sph", fields(dbl("sphericalRange"),
                dbl("sphericalAzimuth"), dbl("sphericalElevation"), integer("sphericalInvalidState", 0, 255)),
                cols(new double[]{1, 5}, new double[]{0, 0}, new double[]{0, 0}, new double[]{0, 1})));

        final var chunk = loadAll(new E57Loader(file)).getFirst();

        assertArrayEquals(new float[]{1, 0, 0}, chunk.getVerticesCoordinatesData(), DELTA);
    }

    /**
     * Checks several scans with different poses, in order.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenSeveralScans_appliesEachPose() throws Exception {
        final var xyz = fields(dbl("cartesianX"), dbl("cartesianY"), dbl("cartesianZ"));
        final var first = new ScanData("A", xyz, cols(new double[]{1}, new double[]{0}, new double[]{0}))
                .pose(new double[]{HALF_SQRT_2, 0, 0, HALF_SQRT_2}, new double[]{10, 0, 5});
        final var second = new ScanData("B", xyz, cols(new double[]{1}, new double[]{2}, new double[]{3}));
        final var third = new ScanData("C", xyz, cols(new double[]{1}, new double[]{0}, new double[]{0}))
                .pose(null, new double[]{0, 0, 1});
        final var fourth = new ScanData("D", xyz, cols(new double[]{1}, new double[]{0}, new double[]{0}))
                .pose(new double[]{0, 0, 0, 0}, null);
        final var file = write(FILE_NAME, PAGE_SIZE, first, second, third, fourth);

        final var chunks = loadAll(new E57Loader(file));

        assertEquals(SCAN_COUNT, chunks.size());
        assertEquals("A", chunks.get(0).getName());
        assertEquals("B", chunks.get(1).getName());
        assertEquals("C", chunks.get(2).getName());
        assertEquals("D", chunks.get(LAST).getName());
        assertArrayEquals(new float[]{10, 1, 5}, chunks.get(0).getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{1, 2, 3}, chunks.get(1).getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{1, 0, 1}, chunks.get(2).getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{1, 0, 0}, chunks.get(LAST).getVerticesCoordinatesData(), DELTA);
    }

    /**
     * Checks that the pose can be ignored.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenPoseIsNotApplied_keepsScanCoordinates() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), dbl("nor:normalX"), dbl("nor:normalY"), dbl("nor:normalZ")),
                cols(new double[]{1}, new double[]{0}, new double[]{0}, new double[]{1}, new double[]{0},
                        new double[]{0})).pose(new double[]{HALF_SQRT_2, 0, 0, HALF_SQRT_2}, new double[]{10, 0, 5}));
        final var loader = new E57Loader(file);
        loader.setPoseApplied(false);

        final var chunk = loadAll(loader).getFirst();

        assertFalse(loader.isPoseApplied());
        assertArrayEquals(new float[]{1, 0, 0}, chunk.getVerticesCoordinatesData(), DELTA);
        assertArrayEquals(new float[]{1, 0, 0}, chunk.getNormalsData(), DELTA);
    }

    /**
     * Checks that normals are rotated by the pose.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenScanHasNormals_rotatesThem() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), sgl("nor:normalX"), sgl("nor:normalY"), sgl("nor:normalZ")),
                cols(new double[]{1, 2}, new double[]{0, 0}, new double[]{0, 0}, new double[]{1, 0},
                        new double[]{0, 0}, new double[]{0, 1}))
                .pose(new double[]{HALF_SQRT_2, 0, 0, HALF_SQRT_2}, new double[]{0, 0, 0}));

        final var chunk = loadAll(new E57Loader(file)).getFirst();

        assertArrayEquals(new float[]{0, 1, 0, 0, 0, 1}, chunk.getNormalsData(), DELTA);
        assertFalse(chunk.areVertexAttributesAvailable());
    }

    /**
     * Checks that invalid points are skipped, including non finite ones.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenPointsAreInvalid_skipsThem() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), integer("cartesianInvalidState", 0, 255)), cols(
                new double[]{1, 2, 3, Double.NaN, 5}, new double[]{0, 0, 0, 0, 0}, new double[]{0, 0, 0, 0, 0},
                new double[]{0, 1, 0, 0, 2})));

        final var chunk = loadAll(new E57Loader(file)).getFirst();

        assertArrayEquals(new float[]{1, 0, 0, 3, 0, 0}, chunk.getVerticesCoordinatesData(), DELTA);
        assertFalse(chunk.areVertexAttributesAvailable());
    }

    /**
     * Checks that trailing invalid points do not produce an empty chunk and that the iterator finishes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenLastPointsAreInvalid_returnsNoEmptyChunk() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), integer("cartesianInvalidState", 0, 255)), cols(
                new double[]{1, 2, 3, 4, 5}, new double[]{0, 0, 0, 0, 0}, new double[]{0, 0, 0, 0, 0},
                new double[]{0, 0, 0, 1, 2})));
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new E57Loader(file, listener, SMALL_CHUNK);

        final var chunks = loadAll(loader);

        assertEquals(1, chunks.size());
        assertEquals(SMALL_CHUNK, chunks.getFirst().getVerticesCoordinatesData().length / AXES);
        verify(listener, times(1)).onLoadEnd(loader);
        assertFalse(loader.isLocked());
    }

    /**
     * Checks coordinates stored as scaled integers.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenCoordinatesAreScaledIntegers_returnsScaledValues() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(
                scaled("cartesianX", 0, 65535, 0.001, 5.0), scaled("cartesianY", -32768, 32767, 0.01, 0.0),
                integer("cartesianZ", -128, 127)), cols(new double[]{6.234, 5.0}, new double[]{-3.21, 4.56},
                new double[]{-7, 8})));

        final var chunk = loadAll(new E57Loader(file)).getFirst();

        assertArrayEquals(new float[]{6.234f, -3.21f, -7, 5.0f, 4.56f, 8}, chunk.getVerticesCoordinatesData(),
                SCALED_DELTA);
    }

    /**
     * Checks colours scaled with limits other than 0 to 255.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenColorLimitsAreGiven_scalesColors() throws Exception {
        final var limits = new double[]{0, MAX_16_BITS, 0, MAX_16_BITS, 0, 100};
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), integer("colorRed", 0, MAX_16_BITS), integer("colorGreen", 0, MAX_16_BITS),
                integer("colorBlue", 0, MAX_16_BITS)), cols(new double[]{0, 0, 0}, new double[]{0, 0, 0},
                new double[]{0, 0, 0}, new double[]{0, MAX_16_BITS, 32768}, new double[]{MAX_16_BITS, 0, 0},
                new double[]{40, 150, 0})).colors(limits));
        final var loader = new E57Loader(file);

        final var chunk = loadAll(loader).getFirst();

        assertArrayEquals(new short[]{0, 255, 102, 255, 0, 255, 128, 0, 0}, chunk.getColorData());
        assertEquals(AXES, chunk.getColorComponents());
    }

    /**
     * Checks colours without limits: the range of the field is used, 0 to 1 for floats and a flat range gives 0.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenColorLimitsAreMissing_usesFieldRanges() throws Exception {
        final var xyz = new E57Field[]{dbl("cartesianX"), dbl("cartesianY"), dbl("cartesianZ")};
        final var zeros = new double[]{0, 0};
        final var ints = write("a.e57", PAGE_SIZE, new ScanData("A", fields(xyz[0], xyz[1], xyz[2],
                integer("colorRed", 0, 255), integer("colorGreen", 0, 255), integer("colorBlue", 0, 255)),
                cols(zeros, zeros, zeros, new double[]{0, 255}, new double[]{10, 20}, new double[]{5, 5})));
        final var flat = write("d.e57", PAGE_SIZE, new ScanData("A", fields(xyz[0], xyz[1], xyz[2],
                integer("colorRed", 0, 255), integer("colorGreen", 0, 255), integer("colorBlue", 0, 255)),
                cols(zeros, zeros, zeros, new double[]{0, 255}, new double[]{10, 20}, new double[]{5, 5}))
                .colors(new double[]{0, 255, 0, 255, 5, 5}));
        final var floats = write("b.e57", PAGE_SIZE, new ScanData("A", fields(xyz[0], xyz[1], xyz[2],
                sgl("colorRed"), sgl("colorGreen"), sgl("colorBlue")),
                cols(zeros, zeros, zeros, new double[]{0, 1}, new double[]{0.5, 0}, new double[]{0, 0})));
        final var scaledFile = write("c.e57", PAGE_SIZE, new ScanData("A", fields(xyz[0], xyz[1], xyz[2],
                scaled("colorRed", 0, 255, 0.5, 0.0), scaled("colorGreen", 0, 255, 0.5, 0.0),
                scaled("colorBlue", 0, 255, 0.5, 0.0)),
                cols(zeros, zeros, zeros, new double[]{0, 127.5}, new double[]{63.75, 0}, new double[]{0, 0})));

        assertArrayEquals(new short[]{0, 10, 5, 255, 20, 5}, loadAll(new E57Loader(ints)).getFirst().getColorData());
        assertArrayEquals(new short[]{0, 10, 0, 255, 20, 0}, loadAll(new E57Loader(flat)).getFirst().getColorData());
        assertArrayEquals(new short[]{0, 128, 0, 255, 0, 0}, loadAll(new E57Loader(floats)).getFirst()
                .getColorData());
        assertArrayEquals(new short[]{0, 128, 0, 255, 0, 0}, loadAll(new E57Loader(scaledFile)).getFirst()
                .getColorData());
    }

    /**
     * Checks that float colours without limits are taken as 0 to 255 when a value is above 1, and that points
     * without colour decide nothing.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenFloatColorsWithoutLimitsAreAboveOne_takesThemAs0To255() throws Exception {
        final var zeros = new double[]{0, 0};
        final var wide = write("w.e57", PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), sgl("colorRed"), sgl("colorGreen"), sgl("colorBlue")),
                cols(zeros, zeros, zeros, new double[]{0, 128}, new double[]{255, 0}, new double[]{0, 64})));
        final var black = write("k.e57", PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), sgl("colorRed"), sgl("colorGreen"), sgl("colorBlue")),
                cols(zeros, zeros, zeros, zeros, zeros, zeros)));

        assertArrayEquals(new short[]{0, 255, 0, 128, 0, 64}, loadAll(new E57Loader(wide)).getFirst().getColorData());
        assertArrayEquals(new short[]{0, 0, 0, 0, 0, 0}, loadAll(new E57Loader(black)).getFirst().getColorData());
    }

    /**
     * Checks that a scan with only some colour fields has no colours.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenColorIsIncomplete_returnsNoColors() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), integer("colorRed", 0, 255)), cols(new double[]{0}, new double[]{0},
                new double[]{0}, new double[]{7})));

        final var chunk = loadAll(new E57Loader(file)).getFirst();

        assertNull(chunk.getColorData());
        assertFalse(chunk.areVertexAttributesAvailable());
    }

    /**
     * Checks the intensity and the extra fields, and that they can be disabled.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenScanHasIntensityAndExtraFields_returnsAttributes() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(dbl("cartesianX"), dbl("cartesianY"),
                dbl("cartesianZ"), sgl("intensity"), integer("rowIndex", 0, 255), dbl("isIntensityInvalid"),
                sgl("timeStamp")), cols(new double[]{0, 1}, new double[]{0, 1}, new double[]{0, 1},
                new double[]{0.25, 0.5}, new double[]{3, 4}, new double[]{0, 0}, new double[]{1.5, 2.5})));
        final var loader = new E57Loader(file);

        final var chunk = loadAll(loader).getFirst();

        assertEquals(ATTRIBUTE_COUNT, chunk.getVertexAttributes().size());
        assertArrayEquals(new float[]{0.25f, 0.5f}, chunk.getVertexAttribute("intensity").getValues(), DELTA);
        assertArrayEquals(new float[]{3, 4}, chunk.getVertexAttribute("rowIndex").getValues(), DELTA);
        assertArrayEquals(new float[]{1.5f, 2.5f}, chunk.getVertexAttribute("timeStamp").getValues(), DELTA);
        assertEquals(1, chunk.getVertexAttribute("intensity").getComponents());

        loader.setExtraAttributesEnabled(false);
        assertFalse(loader.isExtraAttributesEnabled());
        assertFalse(loadAll(loader).getFirst().areVertexAttributesAvailable());
    }

    /**
     * Checks that a scan without points or without coordinates is skipped.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenScanHasNoPointsOrCoordinates_skipsIt() throws Exception {
        final var xyz = fields(dbl("cartesianX"), dbl("cartesianY"), dbl("cartesianZ"));
        final var empty = new ScanData("empty", xyz, cols(new double[0], new double[0], new double[0]));
        final var noCoordinates = new ScanData("none", fields(sgl("intensity")), cols(new double[]{1}));
        final var partial = new ScanData("partial", fields(dbl("cartesianX"), dbl("cartesianY")),
                cols(new double[]{1}, new double[]{1}));
        final var good = new ScanData("good", xyz, cols(new double[]{1}, new double[]{2}, new double[]{3}));
        final var file = write(FILE_NAME, PAGE_SIZE, empty, noCoordinates, partial, good);

        final var chunks = loadAll(new E57Loader(file));

        assertEquals(1, chunks.size());
        assertEquals("good", chunks.getFirst().getName());
    }

    /**
     * Checks a file without scans.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenFileHasNoScans_returnsNoChunks() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var loader = new E57Loader(write(FILE_NAME, PAGE_SIZE), listener);

        final var iterator = loader.load();

        assertFalse(iterator.hasNext());
        assertThrows(NotAvailableException.class, iterator::next);
        verify(listener, times(1)).onLoadEnd(loader);
        assertFalse(loader.isLocked());
    }

    /**
     * Checks the origin of UTM coordinates.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenCoordinatesAreUtm_subtractsOrigin() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, new ScanData("A", fields(
                scaled("cartesianX", 0, 65535, 0.01, 500000.0),
                scaled("cartesianY", 0, 65535, 0.01, 4500000.0), scaled("cartesianZ", 0, 65535, 0.01, 0.0)),
                cols(new double[]{500123.46, 500124.5},
                new double[]{4500007.89, 4500008.0}, new double[]{100.25, 101.5})));
        final var loader = new E57Loader(file);

        final var chunk = loadAll(loader).getFirst();

        assertArrayEquals(new double[]{500123, 4500007, 0}, loader.getOrigin());
        assertArrayEquals(new float[]{0.46f, 0.89f, 100.25f, 1.5f, 1.0f, 101.5f}, chunk.getVerticesCoordinatesData(),
                SCALED_DELTA);

        final var raw = new E57Loader(file);
        raw.setOriginSubtracted(false);
        assertEquals(UTM_X, loadAll(raw).getFirst().getVerticesCoordinatesData()[0], RAW_DELTA);
        assertArrayEquals(new double[]{0, 0, 0}, raw.getOrigin());

        final var fixed = new E57Loader(file);
        fixed.setOrigin(UTM_ORIGIN_X, UTM_ORIGIN_Y, UTM_ORIGIN_Z);
        assertEquals((float) (UTM_VALUE - UTM_ORIGIN_X), loadAll(fixed).getFirst().getVerticesCoordinatesData()[0],
                SCALED_DELTA);
    }

    /**
     * Checks that scans share the origin of the first scan.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenSeveralScansAreUtm_sharesOrigin() throws Exception {
        final var xyz = fields(dbl("cartesianX"), dbl("cartesianY"), dbl("cartesianZ"));
        final var file = write(FILE_NAME, PAGE_SIZE,
                new ScanData("A", xyz, cols(new double[]{500000.5}, new double[]{4500000.5}, new double[]{1})),
                new ScanData("B", xyz, cols(new double[]{500001.5}, new double[]{4500002.5}, new double[]{2})));
        final var loader = new E57Loader(file);

        final var chunks = loadAll(loader);

        assertArrayEquals(new double[]{500000, 4500000, 0}, loader.getOrigin());
        assertArrayEquals(new float[]{1.5f, 2.5f, 2}, chunks.get(1).getVerticesCoordinatesData(), DELTA);
    }

    /**
     * Checks that points are split in several chunks per scan, named after it.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenManyPoints_returnsSeveralChunksPerScan() throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var first = random("A", CHUNK_POINTS, 1);
        final var second = random("B", CHUNK_POINTS, 2);
        final var loader = new E57Loader(write(FILE_NAME, SMALL_PAGE_SIZE, first, second), listener, CHUNK_SIZE);

        final var chunks = loadAll(loader);

        assertEquals(CHUNK_COUNT, chunks.size());
        assertEquals("A", chunks.get(0).getName());
        assertEquals("A", chunks.get(1).getName());
        assertEquals("B", chunks.get(2).getName());
        assertEquals("B", chunks.get(LAST).getName());
        assertEquals(CHUNK_SIZE, chunks.get(0).getVerticesCoordinatesData().length / 3);
        assertEquals(CHUNK_POINTS - CHUNK_SIZE, chunks.get(1).getVerticesCoordinatesData().length / 3);
        assertEquals((float) first.values[0][CHUNK_POINTS - 1], chunks.get(1).getVerticesCoordinatesData()[3], DELTA);
        assertEquals((float) second.values[2][CHUNK_SIZE], chunks.get(LAST).getVerticesCoordinatesData()[2], DELTA);
        verify(listener, times(1)).onLoadStart(loader);
        verify(listener, times(1)).onLoadEnd(loader);
        verify(listener, atLeastOnce()).onLoadProgressChange(org.mockito.ArgumentMatchers.eq(loader), anyFloat());
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a loader can load its file twice.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenLoadedTwice_returnsSameData() throws Exception {
        final var loader = new E57Loader(write(FILE_NAME, PAGE_SIZE, random("A", MANY_POINTS, 3)));

        final var first = loadAll(loader).getFirst().getVerticesCoordinatesData();
        final var second = loadAll(loader).getFirst().getVerticesCoordinatesData();

        assertEquals(3 * MANY_POINTS, first.length);
        assertArrayEquals(first, second);
    }

    /**
     * Checks that both file accesses give the same data.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenFileIsNotKeptInMemory_returnsSameData() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, random("A", MANY_POINTS, 4), random("B", CHUNK_POINTS, 5));
        final var mapped = new E57Loader(file, CHUNK_SIZE * CHUNK_SIZE);
        final var direct = new E57Loader();
        direct.setFileSizeLimitToKeepInMemory(0);
        direct.setFile(file);
        direct.setMaxVerticesInChunk(CHUNK_SIZE * CHUNK_SIZE);

        final var a = loadAll(mapped);
        final var b = loadAll(direct);

        assertEquals(a.size(), b.size());
        for (var i = 0; i < a.size(); i++) {
            assertArrayEquals(a.get(i).getVerticesCoordinatesData(), b.get(i).getVerticesCoordinatesData());
        }
    }

    /**
     * Checks that a corrupted data page is reported and the loader can be reused.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenDataPageIsCorrupted_throwsGeometryDataException() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, random("A", MANY_POINTS, 6));
        final var loader = new E57Loader(file);
        flipByte(file, 2 * FILE_HEADER);

        assertThrows(GeometryDataException.class, loader::load);

        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a corrupted page found while reading a later chunk is reported.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenLaterPageIsCorrupted_throwsGeometryDataException() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, random("A", LARGE_POINTS, 7));
        final var loader = new E57Loader(file, LARGE_CHUNK);
        flipByte(file, LATE_PAGE * PAGE_SIZE + FILE_HEADER);

        final var iterator = loader.load();

        assertThrows(GeometryDataException.class, () -> {
            while (iterator.hasNext()) {
                iterator.next();
            }
        });
        assertFalse(loader.isLocked());
    }

    /**
     * Checks a corrupted XML page.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenXmlPageIsCorrupted_throwsGeometryDataException() throws Exception {
        final var file = write(FILE_NAME, SMALL_PAGE_SIZE, random("A", CHUNK_POINTS, 8));
        final var bytes = Files.readAllBytes(file.toPath());
        final var xmlOffset = (int) ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong(XML_OFFSET_FIELD);
        flipByte(file, xmlOffset + 1);
        final var loader = new E57Loader(file);

        assertFalse(loader.isValidFile());
        assertThrows(GeometryDataException.class, loader::load);
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a scan that declares more records than the section holds is reported.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenSectionHasFewerRecords_throwsGeometryDataException() throws Exception {
        final var scan = random("A", CHUNK_POINTS, 0).declared(CHUNK_POINTS + MISSING_RECORDS);
        final var loader = new E57Loader(write(FILE_NAME, PAGE_SIZE, scan));

        assertThrows(GeometryDataException.class, loader::load);

        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a file with malformed XML is not valid.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void isValidFile_whenXmlIsMalformed_returnsFalse() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, "<e57Root><data3D".getBytes(StandardCharsets.UTF_8));
        final var loader = new E57Loader(file);

        assertFalse(loader.isValidFile());
        assertThrows(GeometryDataException.class, loader::load);
    }

    /**
     * Checks the validation of valid and invalid files.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void isValidFile_whenFileIsValidOrNot_returnsExpected() throws Exception {
        final var text = new File(folder, "text.e57");
        Files.writeString(text.toPath(), "x".repeat(2 * PAGE_SIZE));
        final var tiny = new File(folder, "tiny.e57");
        Files.writeString(tiny.toPath(), "ASTM");

        assertTrue(new E57Loader(cartesian(1)).isValidFile());
        assertFalse(new E57Loader(text).isValidFile());
        assertFalse(new E57Loader(tiny).isValidFile());
        assertThrows(GeometryDataException.class, () -> new E57Loader(text).load());
    }

    /**
     * Checks that validating or loading without a file fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new E57Loader();

        assertThrows(IOException.class, loader::isValidFile);
        assertThrows(NotReadyException.class, loader::load);
    }

    /**
     * Checks that a locked loader refuses changes.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void setters_whenLocked_throwLockedException() throws Exception {
        final var loader = new E57Loader(cartesian(2), 1);
        loader.load();

        assertThrows(LockedException.class, () -> loader.setPoseApplied(false));
        assertThrows(LockedException.class, () -> loader.setExtraAttributesEnabled(false));
        assertThrows(LockedException.class, loader::isValidFile);
        assertThrows(LockedException.class, loader::load);
    }

    /**
     * Checks that reading after closing the loader fails.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenLoaderIsClosed_throwsIOException() throws Exception {
        final var loader = new E57Loader(cartesian(2));
        final var iterator = loader.load();
        loader.close();

        assertThrows(IOException.class, iterator::next);
    }

    /**
     * Checks that asking for a chunk after the last one fails.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException() throws Exception {
        final var iterator = new E57Loader(cartesian(2)).load();
        iterator.next();

        assertFalse(iterator.hasNext());
        assertThrows(NotAvailableException.class, iterator::next);
    }

    /**
     * Checks that the loader declares neither tracks nor observations, and that the tracks are empty.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void tracks_whenE57File_isEmpty() throws Exception {
        final var loader = new E57Loader(cartesian(1));

        assertFalse(loader.hasTracks());
        assertFalse(loader.hasImageObservations());
        try (var tracks = loader.tracks()) {
            assertTrue(loader.isLocked());
            assertFalse(tracks.hasNext());
            assertThrows(NoSuchElementException.class, tracks::next);
        }
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that a file without images has no cameras and no images.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenNoImages_returnsEmpty() throws Exception {
        final var loader = new E57Loader(cartesian(2));

        assertEquals(0, loader.getImageCount());
        assertTrue(loader.getCameras().isEmpty());
        try (var images = loader.images()) {
            assertFalse(images.hasNext());
        }
    }

    /**
     * Checks the counts of images and points.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void getImageCount_whenImagesAndScans_countsThem() throws Exception {
        final var file = writeWithImages(image("a", null, PINHOLE) + image("b", null, PINHOLE),
                random("A", SCAN_POINTS, SEED),
                new ScanData("intensity", fields(dbl("intensity")), cols(new double[]{1, 2})),
                random("B", 2, SEED + 1));
        final var loader = new E57Loader(file);

        assertEquals(2, loader.getImageCount());
        assertEquals(SCAN_POINTS + 2, loader.getPointCount());
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that the counts need a file and an unlocked loader.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void getImageCount_whenNotReadyOrLocked_throws() throws Exception {
        final var empty = new E57Loader();
        assertThrows(NotReadyException.class, empty::getImageCount);
        assertThrows(NotReadyException.class, empty::getPointCount);

        final var loader = new E57Loader(cartesian(1));
        try (var images = loader.images()) {
            assertThrows(LockedException.class, loader::getImageCount);
            assertThrows(LockedException.class, loader::getPointCount);
            assertThrows(LockedException.class, loader::images);
            assertThrows(LockedException.class, loader::tracks);
            assertThrows(LockedException.class, loader::load);
        }
        assertEquals(1, loadAll(loader).size());
    }

    /**
     * Checks that a corrupted XML section is reported by the image methods and releases the lock.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void getImageCount_whenXmlIsCorrupted_throwsGeometryDataException() throws Exception {
        final var file = write(FILE_NAME, PAGE_SIZE, "<broken".getBytes(StandardCharsets.US_ASCII));
        final var loader = new E57Loader(file);

        assertThrows(GeometryDataException.class, loader::getImageCount);
        assertThrows(GeometryDataException.class, loader::getCameras);
        assertThrows(GeometryDataException.class, loader::images);
        assertFalse(loader.isLocked());
    }

    /**
     * Checks the camera of a pinhole image.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenPinholeImage_returnsIntrinsics() throws Exception {
        final var file = writeWithImages(image("a", null, PINHOLE), random("A", 1, SEED));

        final var cameras = new E57Loader(file).getCameras();

        assertEquals(1, cameras.size());
        final var camera = cameras.getFirst();
        assertEquals(0, camera.getId());
        assertEquals("PINHOLE", camera.getModelName());
        assertEquals(IMAGE_WIDTH, camera.getWidth());
        assertEquals(IMAGE_HEIGHT, camera.getHeight());
        assertTrue(camera.isRepresentable());
        assertNull(camera.getDistortion());
        final var intrinsics = camera.getIntrinsics();
        assertEquals(FOCAL_PIXELS, intrinsics.getHorizontalFocalLength(), PIXEL_TOLERANCE);
        assertEquals(FOCAL_PIXELS, intrinsics.getVerticalFocalLength(), PIXEL_TOLERANCE);
        assertEquals(PRINCIPAL_X, intrinsics.getHorizontalPrincipalPoint(), PIXEL_TOLERANCE);
        assertEquals(PRINCIPAL_Y, intrinsics.getVerticalPrincipalPoint(), PIXEL_TOLERANCE);
        assertEquals(0.0, intrinsics.getSkewness(), PIXEL_TOLERANCE);
        assertArrayEquals(new double[]{FOCAL_LENGTH, PIXEL_SIZE, PIXEL_SIZE, PRINCIPAL_X, PRINCIPAL_Y},
                camera.getRawParameters(), PIXEL_TOLERANCE);
    }

    /**
     * Checks the cameras of spherical, cylindrical and unknown images, and of a pinhole image with a
     * pixel of no size.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenOtherRepresentations_keepRawValues() throws Exception {
        final var spherical = "<sphericalRepresentation type=\"Structure\">"
                + "<imageWidth type=\"Integer\">100</imageWidth><imageHeight type=\"Integer\">50</imageHeight>"
                + "<pixelWidth type=\"Float\">0.01</pixelWidth><pixelHeight type=\"Float\">0.02</pixelHeight>"
                + "</sphericalRepresentation>";
        final var cylindrical = "<cylindricalRepresentation type=\"Structure\">"
                + "<imageWidth type=\"Integer\">200</imageWidth><imageHeight type=\"Integer\">60</imageHeight>"
                + "<pixelWidth type=\"Float\">0.03</pixelWidth><pixelHeight type=\"Float\">0.04</pixelHeight>"
                + "<radius type=\"Float\">4.5</radius><principalPointY type=\"Float\">30</principalPointY>"
                + "</cylindricalRepresentation>";
        final var degenerate = "<pinholeRepresentation type=\"Structure\">"
                + "<imageWidth type=\"Integer\">-5</imageWidth><focalLength type=\"Float\">0.01</focalLength>"
                + "</pinholeRepresentation>";
        final var file = writeWithImages(image("s", null, spherical) + image("c", null, cylindrical)
                + image("u", null, "") + image("d", null, degenerate), random("A", 1, SEED));

        final var cameras = new E57Loader(file).getCameras();

        assertEquals(MIXED_IMAGES, cameras.size());
        assertEquals("SPHERICAL", cameras.get(0).getModelName());
        assertEquals(1, cameras.get(1).getId());
        assertFalse(cameras.get(0).isRepresentable());
        assertEquals(SPHERICAL_WIDTH, cameras.get(0).getWidth());
        assertEquals(SPHERICAL_HEIGHT, cameras.get(0).getHeight());
        assertArrayEquals(new double[]{0.01, 0.02}, cameras.get(0).getRawParameters(), PIXEL_TOLERANCE);
        assertEquals("CYLINDRICAL", cameras.get(1).getModelName());
        assertFalse(cameras.get(1).isRepresentable());
        assertArrayEquals(new double[]{0.03, 0.04, 30.0, RADIUS}, cameras.get(1).getRawParameters(),
                PIXEL_TOLERANCE);
        assertEquals("UNKNOWN", cameras.get(2).getModelName());
        assertFalse(cameras.get(2).isRepresentable());
        assertEquals(0, cameras.get(2).getRawParameters().length);
        assertEquals("PINHOLE", cameras.get(MIXED_IMAGES - 1).getModelName());
        assertFalse(cameras.get(MIXED_IMAGES - 1).isRepresentable());
        assertEquals(0, cameras.get(MIXED_IMAGES - 1).getWidth());
    }

    /**
     * Checks that the pose of an image without rotation is converted to the SfM convention, so that a known point
     * is projected to the expected pixel.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenIdentityRotation_projectsKnownPointToExpectedPixel() throws Exception {
        final var file = writeWithImages(image("a", pose(new double[]{1, 0, 0, 0}, CENTER), PINHOLE),
                random("A", 1, SEED));
        final var loader = new E57Loader(file);

        final var image = firstImage(loader);

        assertEquals("a", image.getName());
        assertEquals(0, image.getId());
        assertEquals(0, image.getCameraId());
        assertEquals(0, image.getObservationCount());
        assertArrayEquals(CENTER, new double[]{image.getCenter().getInhomX(), image.getCenter().getInhomY(),
                image.getCenter().getInhomZ()}, PIXEL_TOLERANCE);
        assertProjects(loader, image, new double[]{CENTER[0] + CAMERA_POINT[0], CENTER[1] + CAMERA_POINT[1],
                CENTER[2] + CAMERA_POINT[2]});
    }

    /**
     * Checks the conversion of a pose with a rotation, whose camera frame is turned around z.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenRotatedPose_projectsKnownPointToExpectedPixel() throws Exception {
        final var file = writeWithImages(image("a", pose(ROTATION_Z_90, CENTER), PINHOLE), random("A", 1, SEED));
        final var loader = new E57Loader(file);

        final var image = firstImage(loader);

        // camera x axis is the world y axis and camera y axis is the world -x axis
        assertProjects(loader, image, new double[]{CENTER[0] - CAMERA_POINT[1], CENTER[1] + CAMERA_POINT[0],
                CENTER[2] + CAMERA_POINT[2]});
    }

    /**
     * Checks that a quaternion that is not normalised is normalised and that an image without name nor pose gets a
     * default name and the identity pose.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenNoNameNoPoseOrUnnormalisedRotation_usesDefaults() throws Exception {
        final var scaled = new double[]{2 * ROTATION_Z_90[0], 0.0, 0.0, 2 * ROTATION_Z_90[3]};
        final var zero = new double[]{0, 0, 0, 0};
        final var file = writeWithImages(image(null, null, PINHOLE) + image("b", pose(scaled, CENTER), PINHOLE)
                + image("c", pose(zero, null), PINHOLE), random("A", 1, SEED));
        final var loader = new E57Loader(file);

        try (var images = loader.images()) {
            final var first = images.next();
            assertEquals("image_0", first.getName());
            assertEquals(0.0, first.getCenter().getInhomX(), PIXEL_TOLERANCE);
            assertEquals(0.0, first.getRotation().getA(), PIXEL_TOLERANCE);
            assertEquals(1.0, first.getRotation().getB(), PIXEL_TOLERANCE);
            final var second = images.next();
            assertEquals(1, second.getId());
            assertEquals(HALF_SQRT_2, second.getRotation().getB(), PIXEL_TOLERANCE);
            assertEquals(HALF_SQRT_2, second.getRotation().getC(), PIXEL_TOLERANCE);
            final var third = images.next();
            assertEquals(2, third.getCameraId());
            assertEquals(1.0, third.getRotation().getB(), PIXEL_TOLERANCE);
            assertFalse(images.hasNext());
            assertThrows(NoSuchElementException.class, images::next);
        }
        assertFalse(loader.isLocked());
    }

    /**
     * Checks that the points are loaded as before after reading cameras and images.
     *
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenImagesWereRead_returnsPoints() throws Exception {
        final var file = writeWithImages(image("a", null, PINHOLE), random("A", SCAN_POINTS, SEED));
        final var loader = new E57Loader(file);
        loader.getCameras();
        firstImage(loader);

        final var chunks = loadAll(loader);

        assertEquals(1, chunks.size());
        assertEquals(SCAN_POINTS, chunks.getFirst().getVerticesCoordinatesData().length / AXES);
    }

    /**
     * Gets the first image of a loader and closes the iterator.
     *
     * @param loader loader.
     * @return first image.
     * @throws Exception if reading fails.
     */
    private static SfMImage firstImage(final E57Loader loader) throws Exception {
        try (var images = loader.images()) {
            return images.next();
        }
    }

    /**
     * Checks that a world point is projected to the pixel of the pinhole image.
     *
     * @param loader loader with the camera.
     * @param image  image.
     * @param world  world point.
     * @throws Exception if the camera cannot be read.
     */
    private static void assertProjects(final E57Loader loader, final SfMImage image, final double[] world)
            throws Exception {
        final var camera = image.toPinholeCamera(loader.getCamera(image.getCameraId()));
        final var pixel = new HomogeneousPoint2D();
        camera.project(new InhomogeneousPoint3D(world[0], world[1], world[2]), pixel);

        // u = cx + f x / -z, v = cy - f y / -z
        final var expectedU = PRINCIPAL_X + FOCAL_PIXELS * CAMERA_POINT[0] / -CAMERA_POINT[2];
        final var expectedV = PRINCIPAL_Y - FOCAL_PIXELS * CAMERA_POINT[1] / -CAMERA_POINT[2];
        assertEquals(expectedU, pixel.getInhomX(), PIXEL_TOLERANCE);
        assertEquals(expectedV, pixel.getInhomY(), PIXEL_TOLERANCE);
    }

    /**
     * Creates the XML of the pose of an image.
     *
     * @param rotation    quaternion w, x, y, z, or null.
     * @param translation translation, or null.
     * @return XML.
     */
    private static String pose(final double[] rotation, final double[] translation) {
        final var xml = new StringBuilder("<pose type=\"Structure\">");
        if (rotation != null) {
            xml.append("<rotation type=\"Structure\"><w type=\"Float\">").append(rotation[0])
                    .append("</w><x type=\"Float\">").append(rotation[1])
                    .append("</x><y type=\"Float\">").append(rotation[2])
                    .append("</y><z type=\"Float\">").append(rotation[AXES]).append("</z></rotation>");
        }
        if (translation != null) {
            xml.append("<translation type=\"Structure\"><x type=\"Float\">").append(translation[0])
                    .append("</x><y type=\"Float\">").append(translation[1])
                    .append("</y><z type=\"Float\">").append(translation[2]).append("</z></translation>");
        }
        return xml.append("</pose>").toString();
    }

    /**
     * Creates the XML of an image.
     *
     * @param name           name of the image, or null.
     * @param poseXml        XML of the pose, or null.
     * @param representation XML of the representation.
     * @return XML.
     */
    private static String image(final String name, final String poseXml, final String representation) {
        return "<vectorChild type=\"Structure\">"
                + (name != null ? "<name type=\"String\">" + name + "</name>" : "")
                + (poseXml != null ? poseXml : "") + representation + "</vectorChild>";
    }

    /**
     * Writes a file with scans and the given images.
     *
     * @param images XML of the children of {@code images2D}.
     * @param scans  scans.
     * @return file.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if the XML cannot be generated.
     */
    private File writeWithImages(final String images, final ScanData... scans)
            throws IOException, GeometryDataException {
        return write(FILE_NAME, PAGE_SIZE, null, images, scans);
    }

    /**
     * Writes a file with one Cartesian scan of random points.
     *
     * @param points number of points.
     * @return file.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if the XML cannot be generated.
     */
    private File cartesian(final int points) throws IOException, GeometryDataException {
        return write(FILE_NAME, PAGE_SIZE, random("A", points, SEED));
    }

    /**
     * Creates a scan of random Cartesian points.
     *
     * @param name   name of the scan.
     * @param points number of points.
     * @param seed   seed of the randomiser.
     * @return scan.
     */
    private static ScanData random(final String name, final int points, final long seed) {
        final var random = new Random(seed ^ SEED);
        final var columns = new double[AXES][points];
        for (var c = 0; c < AXES; c++) {
            for (var i = 0; i < points; i++) {
                columns[c][i] = random.nextDouble() * 100.0 - 50.0;
            }
        }
        return new ScanData(name, fields(dbl("cartesianX"), dbl("cartesianY"), dbl("cartesianZ")), columns);
    }

    /**
     * Loads every chunk of a loader.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> loadAll(final E57Loader loader) throws Exception {
        final var iterator = loader.load();
        final var chunks = new ArrayList<DataChunk>();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }

    /**
     * Inverts the bits of a byte of a file.
     *
     * @param file     file.
     * @param position position of the byte.
     * @throws IOException if the file cannot be modified.
     */
    private static void flipByte(final File file, final int position) throws IOException {
        final var bytes = Files.readAllBytes(file.toPath());
        bytes[position] = (byte) ~bytes[position];
        Files.write(file.toPath(), bytes);
    }

    /**
     * Creates a floating point field of double precision.
     *
     * @param name name of the field.
     * @return field.
     */
    private static E57Field dbl(final String name) {
        return new E57Field(name, E57Field.Kind.FLOAT, true, 0L, 0L, 1.0, 0.0);
    }

    /**
     * Creates a floating point field of single precision.
     *
     * @param name name of the field.
     * @return field.
     */
    private static E57Field sgl(final String name) {
        return new E57Field(name, E57Field.Kind.FLOAT, false, 0L, 0L, 1.0, 0.0);
    }

    /**
     * Creates an integer field.
     *
     * @param name    name of the field.
     * @param minimum minimum value.
     * @param maximum maximum value.
     * @return field.
     */
    private static E57Field integer(final String name, final long minimum, final long maximum) {
        return new E57Field(name, E57Field.Kind.INTEGER, false, minimum, maximum, 1.0, 0.0);
    }

    /**
     * Creates a scaled integer field.
     *
     * @param name    name of the field.
     * @param minimum minimum raw value.
     * @param maximum maximum raw value.
     * @param scale   scale.
     * @param offset  offset.
     * @return field.
     */
    private static E57Field scaled(final String name, final long minimum, final long maximum, final double scale,
                                   final double offset) {
        return new E57Field(name, E57Field.Kind.SCALED_INTEGER, false, minimum, maximum, scale, offset);
    }

    /**
     * Creates a list of fields.
     *
     * @param fields fields.
     * @return list.
     */
    private static List<E57Field> fields(final E57Field... fields) {
        return List.of(fields);
    }

    /**
     * Groups the values of each field.
     *
     * @param columns values of each field.
     * @return the same columns.
     */
    private static double[][] cols(final double[]... columns) {
        return columns;
    }

    /**
     * Writes an E57 file made of scans.
     *
     * @param name     name of the file.
     * @param pageSize page size.
     * @param scans    scans.
     * @return file.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if the XML cannot be generated.
     */
    private File write(final String name, final int pageSize, final ScanData... scans)
            throws IOException, GeometryDataException {
        return write(name, pageSize, null, scans);
    }

    /**
     * Writes an E57 file with a given XML section and no scans.
     *
     * @param name     name of the file.
     * @param pageSize page size.
     * @param xml      bytes of the XML section.
     * @return file.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if the XML cannot be generated.
     */
    private File write(final String name, final int pageSize, final byte[] xml)
            throws IOException, GeometryDataException {
        return write(name, pageSize, xml, new ScanData[0]);
    }

    /**
     * Writes an E57 file: header, the binary section of each scan and the XML section.
     *
     * @param name     name of the file.
     * @param pageSize page size.
     * @param xmlBytes XML section, or null to generate it from the scans.
     * @param scans    scans.
     * @return file.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if the XML cannot be generated.
     */
    private File write(final String name, final int pageSize, final byte[] xmlBytes, final ScanData[] scans)
            throws IOException, GeometryDataException {
        return write(name, pageSize, xmlBytes, null, scans);
    }

    /**
     * Writes an E57 file: header, the binary section of each scan and the XML section.
     *
     * @param name      name of the file.
     * @param pageSize  page size.
     * @param xmlBytes  XML section, or null to generate it from the scans.
     * @param imagesXml XML of the children of the generated {@code images2D}, or null to leave it empty.
     * @param scans     scans.
     * @return file.
     * @throws IOException           if the file cannot be written.
     * @throws GeometryDataException if the XML cannot be generated.
     */
    private File write(final String name, final int pageSize, final byte[] xmlBytes, final String imagesXml,
                       final ScanData[] scans) throws IOException, GeometryDataException {
        final var payload = pageSize - E57Format.CRC_LENGTH;
        final var specs = new ArrayList<E57Scan>();
        var logical = (long) FILE_HEADER;
        for (final var scan : scans) {
            final var physical = logical / payload * pageSize + logical % payload;
            specs.add(new E57Scan(scan.name, null, scan.rotation, scan.translation, null, scan.colorLimits, null,
                    physical, scan.declared >= 0 ? scan.declared : scan.count(), scan.fields));
            logical += E57VectorEncoder.sectionLength(scan.fields, scan.count());
        }
        final byte[] xml;
        if (xmlBytes != null) {
            xml = xmlBytes;
        } else {
            final var stream = new ByteArrayOutputStream();
            new E57Document(specs).write(stream);
            if (imagesXml == null) {
                xml = stream.toByteArray();
            } else {
                final var generated = stream.toString(StandardCharsets.UTF_8);
                xml = generated.replaceFirst("<images2D([^>]*?)(/>|></images2D>)",
                        Matcher.quoteReplacement("<images2D type=\"Vector\" allowHeterogeneousChildren=\"1\">"
                                + imagesXml + "</images2D>")).getBytes(StandardCharsets.UTF_8);
            }
        }
        final var header = new byte[FILE_HEADER];
        final var buffer = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put(E57Format.SIGNATURE.getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(E57Format.MAJOR_VERSION);
        buffer.putInt(E57Format.MINOR_VERSION);
        buffer.putLong(E57PagedOutput.physicalLength(logical + xml.length, pageSize));
        buffer.putLong(logical / payload * pageSize + logical % payload);
        buffer.putLong(xml.length);
        buffer.putLong(pageSize);

        final var file = new File(folder, name);
        try (OutputStream stream = Files.newOutputStream(file.toPath())) {
            final var out = new E57PagedOutput(stream, pageSize);
            out.write(header);
            for (final var scan : scans) {
                final var encoder = new E57VectorEncoder(out, pageSize, scan.fields, scan.count());
                encoder.write(scan.values, scan.count());
                encoder.finish();
            }
            out.write(xml);
            out.finish();
        }
        return file;
    }

    /**
     * Data of a scan to be written.
     */
    private static final class ScanData {

        /**
         * Name of the scan.
         */
        private final String name;

        /**
         * Fields of the points.
         */
        private final List<E57Field> fields;

        /**
         * Values of each field.
         */
        private final double[][] values;

        /**
         * Rotation of the pose, or null.
         */
        private double[] rotation;

        /**
         * Translation of the pose, or null.
         */
        private double[] translation;

        /**
         * Limits of the colours, or null.
         */
        private double[] colorLimits;

        /**
         * Number of records declared in the XML, or -1 for the written ones.
         */
        private int declared = -1;

        /**
         * Constructor.
         *
         * @param name   name of the scan.
         * @param fields fields of the points.
         * @param values values of each field.
         */
        ScanData(final String name, final List<E57Field> fields, final double[][] values) {
            this.name = name;
            this.fields = fields;
            this.values = values;
        }

        /**
         * Sets the pose.
         *
         * @param rotation    quaternion w, x, y, z, or null.
         * @param translation translation, or null.
         * @return this instance.
         */
        ScanData pose(final double[] rotation, final double[] translation) {
            this.rotation = rotation;
            this.translation = translation;
            return this;
        }

        /**
         * Sets the limits of the colours.
         *
         * @param limits limits of the colours.
         * @return this instance.
         */
        ScanData colors(final double[] limits) {
            colorLimits = limits;
            return this;
        }

        /**
         * Sets the number of records declared in the XML.
         *
         * @param records number of records.
         * @return this instance.
         */
        ScanData declared(final int records) {
            declared = records;
            return this;
        }

        /**
         * Gets the number of points written.
         *
         * @return number of points.
         */
        int count() {
            return values[0].length;
        }
    }
}
