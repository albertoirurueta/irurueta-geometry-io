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

import com.irurueta.geometry.InhomogeneousPoint2D;
import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.distortion.BrownConradyDistortion;
import com.irurueta.geometry.distortion.KannalaBrandtDistortion;
import com.irurueta.geometry.distortion.RadialDistortion;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link MeshroomLoader}. The files are written by the tests themselves from scenes with a known geometry,
 * so that the observations can be reprojected.
 */
class MeshroomLoaderTest {

    /**
     * Seed of the random generators.
     */
    private static final long SEED = 55L;

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Number of images of the main scene.
     */
    private static final int IMAGE_COUNT = 3;

    /**
     * Number of points of the main scene.
     */
    private static final int POINT_COUNT = 7;

    /**
     * Number of points of a scene that does not fit in a chunk.
     */
    private static final int MANY_POINTS = 20000;

    /**
     * Maximum number of points in a chunk of the tests that split them.
     */
    private static final int CHUNK_SIZE = 3;

    /**
     * Width of the images.
     */
    private static final int WIDTH = 640;

    /**
     * Height of the images.
     */
    private static final int HEIGHT = 480;

    /**
     * Width of the sensor in millimetres.
     */
    private static final double SENSOR_WIDTH = 36.0;

    /**
     * Horizontal offset of the principal point from the center of the image.
     */
    private static final double OFFSET_X = 3.5;

    /**
     * Vertical offset of the principal point from the center of the image.
     */
    private static final double OFFSET_Y = -2.25;

    /**
     * Minimum focal length in pixels.
     */
    private static final double MIN_FOCAL = 400.0;

    /**
     * Maximum focal length in pixels.
     */
    private static final double MAX_FOCAL = 800.0;

    /**
     * Maximum magnitude of the components of the vector part of a quaternion.
     */
    private static final double MAX_ROTATION = 0.1;

    /**
     * Maximum magnitude of the coordinates of a point.
     */
    private static final double MAX_POINT = 1.0;

    /**
     * Distance of the cameras to the points.
     */
    private static final double DEPTH = 5.0;

    /**
     * Maximum lateral shift of the camera centers.
     */
    private static final double MAX_SHIFT = 0.5;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Offset of the scene with far coordinates.
     */
    private static final double FAR_OFFSET = 20000.0;

    /**
     * Tolerance of the values of the file.
     */
    private static final double TOLERANCE = 1e-9;

    /**
     * Tolerance of the coordinates of a chunk, which are floats.
     */
    private static final double FLOAT_TOLERANCE = 1e-3;

    /**
     * Tolerance of the reprojection in pixels.
     */
    private static final double PIXEL_TOLERANCE = 1e-6;

    /**
     * Identifier of the intrinsic of the scene.
     */
    private static final long INTRINSIC_ID = 4_000_000_001L;

    /**
     * Identifier of the first view.
     */
    private static final long VIEW_ID = 1000L;

    /**
     * Identifier of the first pose.
     */
    private static final long POSE_ID = 2000L;

    /**
     * Identifier of a view whose pose does not exist.
     */
    private static final long LONELY_VIEW_ID = 77L;

    /**
     * Identifier of a camera that does not exist.
     */
    private static final long MISSING_ID = 99L;

    /**
     * Length of a string that is longer than the part of the file inspected to validate it.
     */
    private static final int BIG_STRING_LENGTH = 2 * 1024 * 1024;

    /**
     * Principal point of the tests of versions: horizontal value.
     */
    private static final double PP_X = 10.0;

    /**
     * Horizontal principal point of the camera whose offset is too large.
     */
    private static final double LARGE_PP_X = 319.5;

    /**
     * Vertical principal point of the camera whose offset is too large.
     */
    private static final double LARGE_PP_Y = 240.5;

    /**
     * Principal point of the tests of versions: vertical value.
     */
    private static final double PP_Y = 20.0;

    /**
     * Horizontal focal length of the tests of focal lengths in pixels.
     */
    private static final double FOCAL_X = 500.0;

    /**
     * Vertical focal length of the tests of focal lengths in pixels.
     */
    private static final double FOCAL_Y = 520.0;

    /**
     * Identifier of the first view of the small documents.
     */
    private static final long FIRST_ID = 5L;

    /**
     * Z coordinate of the center of the second pose of the small document.
     */
    private static final double CENTER_Z = 6.0;

    /**
     * Number of chunks of the main scene when chunks have {@link #CHUNK_SIZE} points.
     */
    private static final int EXPECTED_CHUNKS = 3;

    /**
     * Feature identifier of the observation of the small document.
     */
    private static final int FEATURE_ID = 9;

    /**
     * Horizontal pixel of the observation of the small document.
     */
    private static final double PIXEL_X = 1.5;

    /**
     * Vertical pixel of the observation of the small document.
     */
    private static final double PIXEL_Y = 2.5;

    /**
     * Colour component 127.6 after rounding.
     */
    private static final int ROUNDED_COLOR = 128;

    /**
     * Name of the file.
     */
    private static final String FILE_NAME = "cameras.sfm";

    /**
     * Random float of the coordinates of a normalised point used to check distortions.
     */
    private static final double NORMALISED_X = 0.3;

    /**
     * Vertical coordinate of the normalised point used to check distortions.
     */
    private static final double NORMALISED_Y = -0.2;

    /**
     * Checks that the constructor without arguments leaves the loader without file.
     */
    @Test
    void constructor_whenNoArguments_hasNoFile() {
        final var loader = new MeshroomLoader();

        assertFalse(loader.isReady());
        assertEquals(GeometryFormat.MESHROOM, loader.getGeometryFormat());
        assertFalse(loader.hasImageObservations());
        assertTrue(loader.hasTracks());
    }

    /**
     * Checks that every constructor sets the file, the listener and the size of the chunks.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void constructor_whenArguments_setsThem(@TempDir final Path directory) throws Exception {
        final var file = write(directory, newScene(POINT_COUNT, 0.0), new Style());
        final var listener = mock(GeometryLoaderListener.class);

        assertEquals(CHUNK_SIZE, new MeshroomLoader(CHUNK_SIZE).getMaxVerticesInChunk());
        assertTrue(new MeshroomLoader(file).isReady());
        assertEquals(CHUNK_SIZE, new MeshroomLoader(file, CHUNK_SIZE).getMaxVerticesInChunk());
        assertEquals(listener, new MeshroomLoader(listener).getListener());
        assertEquals(CHUNK_SIZE, new MeshroomLoader(listener, CHUNK_SIZE).getMaxVerticesInChunk());
        assertEquals(listener, new MeshroomLoader(file, listener).getListener());
        final var all = new MeshroomLoader(file, listener, CHUNK_SIZE);
        assertEquals(listener, all.getListener());
        assertEquals(CHUNK_SIZE, all.getMaxVerticesInChunk());
        assertTrue(all.isReady());
    }

    /**
     * Checks that the constructors reject a size of chunk that is too small.
     */
    @Test
    void constructor_whenChunkSizeIsTooSmall_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new MeshroomLoader(0));
    }

    /**
     * Checks that a generated document is valid and that other documents are not.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void isValidFile_whenDocumentIsOrIsNotMeshroom_returnsExpected(@TempDir final Path directory) throws Exception {
        try (var loader = new MeshroomLoader(write(directory, newScene(POINT_COUNT, 0.0), new Style()))) {
            assertTrue(loader.isValidFile());
        }
        final var reversed = new Style();
        reversed.reversed = true;
        try (var loader = new MeshroomLoader(write(directory, newScene(POINT_COUNT, 0.0), reversed))) {
            assertTrue(loader.isValidFile());
        }
        try (var loader = new MeshroomLoader(writeText(directory, "{\"version\":[\"1\"],\"other\":{\"a\":[1]}}"))) {
            assertFalse(loader.isValidFile());
        }
        try (var loader = new MeshroomLoader(writeText(directory, "{\"views\":5}"))) {
            assertFalse(loader.isValidFile());
        }
        try (var loader = new MeshroomLoader(writeText(directory, "[1,2]"))) {
            assertFalse(loader.isValidFile());
        }
        try (var loader = new MeshroomLoader(writeText(directory, "{\"views\":"))) {
            assertFalse(loader.isValidFile());
        }
        try (var loader = new MeshroomLoader(writeText(directory, ""))) {
            assertFalse(loader.isValidFile());
        }
        final var text = "{\"big\":\"" + "x".repeat(BIG_STRING_LENGTH) + "\",\"views\":[]}";
        try (var loader = new MeshroomLoader(writeText(directory, text))) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that validating without a file fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new MeshroomLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that validating while locked fails.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void isValidFile_whenLocked_throwsLockedException(@TempDir final Path directory) throws Exception {
        try (var loader = new MeshroomLoader(write(directory, newScene(POINT_COUNT, 0.0), new Style()))) {
            final var iterator = loader.load();

            assertTrue(iterator.hasNext());
            assertThrows(LockedException.class, loader::isValidFile);
        }
    }

    /**
     * Checks the images, the cameras and the points of a document with known geometry, whose observations reproject
     * exactly.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenDocumentHasKnownGeometry_readsEverything(@TempDir final Path directory) throws Exception {
        final var scene = newScene(POINT_COUNT, 0.0);
        try (var loader = new MeshroomLoader(write(directory, scene, new Style()))) {
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(POINT_COUNT, loader.getPointCount());
            final var cameras = loader.getCameras();
            assertEquals(1, cameras.size());
            final var camera = cameras.get(0);
            assertEquals(INTRINSIC_ID, camera.getId());
            assertEquals("pinhole", camera.getModelName());
            assertEquals(WIDTH, camera.getWidth());
            assertEquals(HEIGHT, camera.getHeight());
            assertNull(camera.getDistortion());
            assertEquals(scene.focal, camera.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
            assertEquals(scene.focal, camera.getIntrinsics().getVerticalFocalLength(), TOLERANCE);
            assertEquals(WIDTH / 2.0 + OFFSET_X, camera.getIntrinsics().getHorizontalPrincipalPoint(), TOLERANCE);
            assertEquals(HEIGHT / 2.0 + OFFSET_Y, camera.getIntrinsics().getVerticalPrincipalPoint(), TOLERANCE);
            assertSame(camera, loader.getCamera(INTRINSIC_ID));
            assertNull(loader.getCamera(MISSING_ID));

            final var images = readImages(loader);
            assertEquals(IMAGE_COUNT, images.size());
            for (var i = 0; i < IMAGE_COUNT; i++) {
                final var image = images.get(i);
                assertEquals(VIEW_ID + i, image.getId());
                assertEquals("/photos/img" + i + ".jpg", image.getName());
                assertEquals(INTRINSIC_ID, image.getCameraId());
                assertEquals(0, image.getObservationCount());
                assertArrayEquals(scene.centers[i], new double[]{image.getCenter().getInhomX(),
                        image.getCenter().getInhomY(), image.getCenter().getInhomZ()}, TOLERANCE);
            }
            assertReprojection(loader, scene);
            final var tracks = readTracks(loader);
            for (var p = 0; p < POINT_COUNT; p++) {
                final var track = tracks.get(p);
                assertEquals(p + 1L, track.getPointId());
                assertTrue(track.hasCoordinates());
                assertEquals(scene.points.get(p)[0], track.getX(), TOLERANCE);
                assertEquals(scene.points.get(p)[1], track.getY(), TOLERANCE);
                assertEquals(scene.points.get(p)[2], track.getZ(), TOLERANCE);
                assertEquals(scene.colors.get(p)[0], track.getRed());
                assertEquals(scene.colors.get(p)[1], track.getGreen());
                assertEquals(scene.colors.get(p)[2], track.getBlue());
                assertTrue(Double.isNaN(track.getError()));
            }
        }
    }

    /**
     * Checks that the order of the keys and the form of the numbers do not change what is read.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenKeysAreReversedOrNumbersAreStrings_readsTheSame(@TempDir final Path directory) throws Exception {
        final var scene = newScene(POINT_COUNT, 0.0);
        final var reversed = new Style();
        reversed.reversed = true;
        final var numbers = new Style();
        numbers.numbersAsStrings = true;
        final var both = new Style();
        both.reversed = true;
        both.numbersAsStrings = true;
        for (final var style : List.of(reversed, numbers, both)) {
            try (var loader = new MeshroomLoader(write(directory, scene, style))) {
                assertEquals(IMAGE_COUNT, loader.getImageCount());
                assertEquals(POINT_COUNT, loader.getPointCount());
                assertReprojection(loader, scene);
                final var chunks = readChunks(loader);
                assertEquals(1, chunks.size());
                assertEquals(AXES * POINT_COUNT, chunks.get(0).getVerticesCoordinatesData().length);
            }
        }
    }

    /**
     * Checks that the principal point is an offset from the center for version 1.2 and later and absolute before it.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenVersionVaries_appliesThePrincipalPointRule(@TempDir final Path directory) throws Exception {
        final var pp = "\"principalPoint\":[\"10\",\"20\"]";
        final var base = new String[]{"\"type\":\"pinhole\"", "\"width\":\"640\"", "\"height\":\"480\"",
                "\"pxFocalLength\":\"500\"", pp};
        final var offset = new String[]{"[\"1\",\"2\",\"0\"]", "[\"1\",\"3\",\"0\"]", "[2,0,0]", null, "\"1.2.0\"",
                // an unknown version is read as the latest one
                "\"abc\"", "[]", "{\"a\":1}"};
        final var absolute = new String[]{"[\"1\",\"1\",\"0\"]", "[\"1\",\"0\",\"0\"]", "\"1.0\"", "\"1\"", "[1]"};

        for (final var version : offset) {
            assertPrincipalPoint(readCamera(directory, version, base), WIDTH / 2.0 + PP_X, HEIGHT / 2.0 + PP_Y);
        }
        for (final var version : absolute) {
            assertPrincipalPoint(readCamera(directory, version, base), PP_X, PP_Y);
        }
    }

    /**
     * Checks the focal length computed from millimetres and the pixel ratio, and the centered principal point.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenFocalLengthIsInMillimetres_convertsItToPixels(@TempDir final Path directory)
            throws Exception {
        final var camera = readCamera(directory, "[\"1\",\"2\",\"0\"]", "\"type\":\"pinhole\"", "\"width\":\"640\"",
                "\"height\":\"480\"", "\"sensorWidth\":\"36\"", "\"focalLength\":\"28.8\"", "\"pixelRatio\":\"2\"");

        final var fx = 28.8 * WIDTH / SENSOR_WIDTH;
        assertEquals(fx, camera.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
        assertEquals(fx / 2.0, camera.getIntrinsics().getVerticalFocalLength(), TOLERANCE);
        assertPrincipalPoint(camera, WIDTH / 2.0, HEIGHT / 2.0);
        assertTrue(camera.isRepresentable());
        assertEquals(0, camera.getRawParameters().length);

        final var pair = readCamera(directory, null, "\"type\":\"pinhole\"", "\"width\":640", "\"height\":480",
                "\"sensorWidth\":36", "\"focalLength\":[28.8,14.4]");
        assertEquals(fx, pair.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
        assertEquals(fx / 2.0, pair.getIntrinsics().getVerticalFocalLength(), TOLERANCE);

        final var pixels = readCamera(directory, null, "\"type\":\"pinhole\"", "\"pxFocalLength\":[500,520]");
        assertEquals(FOCAL_X, pixels.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
        assertEquals(FOCAL_Y, pixels.getIntrinsics().getVerticalFocalLength(), TOLERANCE);
        assertEquals(0, pixels.getWidth());
    }

    /**
     * Checks that a principal point that cannot be an offset (more than a quarter of the image) is taken as an
     * absolute position even in a file of a version that stores offsets.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenOffsetIsTooLarge_isTakenAsAbsolutePosition(@TempDir final Path directory) throws Exception {
        final var camera = readCamera(directory, "[\"1\",\"2\",\"12\"]", "\"type\":\"pinhole\"",
                "\"width\":\"640\"", "\"height\":\"480\"", "\"pxFocalLength\":\"500\"",
                "\"principalPoint\":[\"319.5\",\"240.5\"]");

        assertPrincipalPoint(camera, LARGE_PP_X, LARGE_PP_Y);
    }

    /**
     * Checks that the 9 values of a pose are the world-to-camera rotation in column-major order, so that the third
     * row of the values is the viewing direction.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenRotationIsStoredColumnMajor_readsWorldToCameraRotation(@TempDir final Path directory)
            throws Exception {
        // world-to-camera rotation of 90 degrees around z is [[0, -1, 0], [1, 0, 0], [0, 0, 1]]: column-major it is
        // [0, 1, 0, -1, 0, 0, 0, 0, 1]
        final var text = "{\"views\":[{\"viewId\":\"1\",\"poseId\":\"1\",\"intrinsicId\":\"1\"}],"
                + "\"poses\":[{\"poseId\":\"1\",\"pose\":{\"transform\":{\"rotation\":[0,1,0,-1,0,0,0,0,1],"
                + "\"center\":[0,0,0]}}}]}";
        try (var loader = new MeshroomLoader(writeText(directory, text))) {
            final var image = readImages(loader).getFirst();
            final var rotated = new InhomogeneousPoint3D();

            image.getRotation().rotate(new InhomogeneousPoint3D(1.0, 0.0, 0.0), rotated);

            assertEquals(0.0, rotated.getInhomX(), TOLERANCE);
            assertEquals(1.0, rotated.getInhomY(), TOLERANCE);
            assertEquals(0.0, rotated.getInhomZ(), TOLERANCE);
        }
    }

    /**
     * Checks that AliceVision, which writes an empty string where there are no distortion parameters, is read as a
     * camera without distortion.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenDistortionParamsIsAnEmptyString_hasNoDistortion(@TempDir final Path directory)
            throws Exception {
        final var camera = readCamera(directory, null, "\"type\":\"pinhole\"", "\"pxFocalLength\":500",
                "\"distortionParams\":\"\"");

        assertTrue(camera.isRepresentable());
        assertNull(camera.getDistortion());
        assertEquals(0, camera.getRawParameters().length);
    }

    /**
     * Checks that a camera without a usable focal length keeps its type but is not representable.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenFocalLengthIsMissing_isNotRepresentable(@TempDir final Path directory) throws Exception {
        final var noFocal = readCamera(directory, null, "\"type\":\"radial1\"", "\"distortionParams\":[0.1]");
        assertFalse(noFocal.isRepresentable());
        assertNotNull(noFocal.getDistortion());
        assertArrayEquals(new double[]{0.1}, noFocal.getRawParameters(), TOLERANCE);

        final var noSensor = readCamera(directory, null, "\"type\":\"pinhole\"", "\"width\":640",
                "\"focalLength\":28");
        assertFalse(noSensor.isRepresentable());

        final var negative = readCamera(directory, null, "\"type\":\"pinhole\"", "\"pxFocalLength\":-5");
        assertFalse(negative.isRepresentable());
    }

    /**
     * Checks the distortion of each supported type against its definition.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenTypeIsSupported_buildsItsDistortion(@TempDir final Path directory) throws Exception {
        final var x = NORMALISED_X;
        final var y = NORMALISED_Y;
        final var r2 = x * x + y * y;

        final var radial1 = readCamera(directory, null, "\"type\":\"radial1\"", "\"pxFocalLength\":500",
                "\"distortionParams\":[\"0.1\"]");
        assertInstanceOf(RadialDistortion.class, radial1.getDistortion());
        final var d1 = radial1.getDistortion().distort(new InhomogeneousPoint2D(x, y));
        assertEquals(x * (1.0 + 0.1 * r2), d1.getInhomX(), TOLERANCE);
        assertEquals(y * (1.0 + 0.1 * r2), d1.getInhomY(), TOLERANCE);

        final var radial3 = readCamera(directory, null, "\"type\":\"radial3\"", "\"pxFocalLength\":500",
                "\"distortionParams\":[0.1,-0.05,0.02]");
        assertInstanceOf(BrownConradyDistortion.class, radial3.getDistortion());
        final var d3 = radial3.getDistortion().distort(new InhomogeneousPoint2D(x, y));
        final var factor3 = 1.0 + 0.1 * r2 - 0.05 * r2 * r2 + 0.02 * r2 * r2 * r2;
        assertEquals(x * factor3, d3.getInhomX(), TOLERANCE);
        assertEquals(y * factor3, d3.getInhomY(), TOLERANCE);

        // AliceVision: k1, k2, k3, t1, t2; OpenCV: x_d = x f + 2 p1 x y + p2 (r2 + 2 x2)
        final var brown = readCamera(directory, null, "\"type\":\"brown\"", "\"pxFocalLength\":500",
                "\"distortionParams\":[0.1,-0.05,0.02,0.003,-0.004]");
        final var db = brown.getDistortion().distort(new InhomogeneousPoint2D(x, y));
        final var factorB = 1.0 + 0.1 * r2 - 0.05 * r2 * r2 + 0.02 * r2 * r2 * r2;
        assertEquals(x * factorB + 2.0 * 0.003 * x * y + -0.004 * (r2 + 2.0 * x * x), db.getInhomX(), TOLERANCE);
        assertEquals(y * factorB + 0.003 * (r2 + 2.0 * y * y) + 2.0 * -0.004 * x * y, db.getInhomY(), TOLERANCE);

        // fisheye4: theta_d = theta (1 + k1 theta2 + k2 theta4 + k3 theta6 + k4 theta8)
        final var fisheye = readCamera(directory, null, "\"type\":\"fisheye4\"", "\"pxFocalLength\":500",
                "\"distortionParams\":[0.01,-0.002,0.0003,-0.00004]");
        assertInstanceOf(KannalaBrandtDistortion.class, fisheye.getDistortion());
        final var df = fisheye.getDistortion().distort(new InhomogeneousPoint2D(x, y));
        final var theta = Math.atan(Math.sqrt(r2));
        final var t2 = theta * theta;
        final var thetaD = theta * (1.0 + 0.01 * t2 - 0.002 * t2 * t2 + 0.0003 * t2 * t2 * t2
                - 0.00004 * t2 * t2 * t2 * t2);
        assertEquals(x * thetaD / Math.sqrt(r2), df.getInhomX(), TOLERANCE);
        assertEquals(y * thetaD / Math.sqrt(r2), df.getInhomY(), TOLERANCE);

        // missing terms are zero
        final var short1 = readCamera(directory, null, "\"type\":\"brown\"", "\"pxFocalLength\":500",
                "\"distortionParams\":[0.1]");
        assertInstanceOf(BrownConradyDistortion.class, short1.getDistortion());
    }

    /**
     * Checks that unknown types keep their name and raw parameters and are not representable.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenTypeIsUnknown_keepsRawParameters(@TempDir final Path directory) throws Exception {
        for (final var type : List.of("equidistant", "equidistant_r3", "3deanamorphic4")) {
            final var camera = readCamera(directory, null, "\"type\":\"" + type + "\"", "\"pxFocalLength\":500",
                    "\"width\":640", "\"height\":480", "\"distortionParams\":[\"0.5\",\"0.25\"]");

            assertEquals(type, camera.getModelName());
            assertFalse(camera.isRepresentable());
            assertNull(camera.getIntrinsics());
            assertNull(camera.getDistortion());
            assertArrayEquals(new double[]{0.5, 0.25}, camera.getRawParameters(), TOLERANCE);
            assertEquals(WIDTH, camera.getWidth());
        }
        final var untyped = readCamera(directory, null, "\"type\":5", "\"pxFocalLength\":500");
        assertEquals("unknown", untyped.getModelName());
        assertFalse(untyped.isRepresentable());
        final var missing = readCamera(directory, null, "\"pxFocalLength\":500");
        assertEquals("unknown", missing.getModelName());
    }

    /**
     * Checks that views without a pose are left out, that the pose id defaults to the view id and that unknown
     * members are ignored.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenViewsHaveNoPose_leavesThemOut(@TempDir final Path directory) throws Exception {
        final var text = "{\"views\":["
                + "{\"viewId\":\"5\",\"intrinsicId\":\"1\",\"path\":\"a.jpg\",\"metadata\":{\"k\":[1,2]}},"
                + "{\"viewId\":\"6\",\"poseId\":\"60\",\"intrinsicId\":\"1\",\"path\":null},"
                + "{\"viewId\":\"7\",\"poseId\":\"70\",\"intrinsicId\":\"1\"},"
                + "{\"viewId\":8,\"poseId\":80,\"intrinsicId\":1,\"path\":\"d.jpg\"}],"
                + "\"poses\":[{\"poseId\":\"5\",\"pose\":{\"transform\":{\"rotation\":[1,0,0,0,1,0,0,0,1],"
                + "\"center\":[1,2,3]},\"locked\":\"1\"}},"
                + "{\"poseId\":\"60\",\"pose\":{\"transform\":{\"rotation\":[1,0,0,0,1,0,0,0,1],"
                + "\"center\":[4,5,6]},\"other\":1}},"
                + "{\"poseId\":\"80\",\"pose\":{\"transform\":{\"rotation\":[1,0,0,0,1,0,0,0,1]},\"x\":1}},"
                + "{\"poseId\":\"90\",\"pose\":{\"other\":{\"a\":1},\"transform\":{\"center\":[1,2,3],"
                + "\"extra\":true}}},"
                + "{\"poseId\":\"91\",\"pose\":null},"
                + "{\"poseId\":\"92\"}]}";
        try (var loader = new MeshroomLoader(writeText(directory, text))) {
            assertEquals(2, loader.getImageCount());
            final var images = readImages(loader);

            assertEquals(2, images.size());
            assertEquals(FIRST_ID, images.get(0).getId());
            assertEquals("a.jpg", images.get(0).getName());
            assertEquals(1L, images.get(0).getCameraId());
            assertEquals(1.0, images.get(0).getCenter().getInhomX(), TOLERANCE);
            assertEquals(1.0, images.get(0).getRotation().getA(), TOLERANCE);
            assertEquals(FIRST_ID + 1, images.get(1).getId());
            assertEquals("", images.get(1).getName());
            assertEquals(CENTER_Z, images.get(1).getCenter().getInhomZ(), TOLERANCE);
        }
    }

    /**
     * Checks that a document without structure, such as cameras.sfm, has cameras and images but no points.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenStructureIsMissing_hasNoPoints(@TempDir final Path directory) throws Exception {
        final var style = new Style();
        style.structure = false;
        final var listener = mock(GeometryLoaderListener.class);
        try (var loader = new MeshroomLoader(write(directory, newScene(POINT_COUNT, 0.0), style), listener)) {
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(0L, loader.getPointCount());
            assertEquals(1, loader.getCameras().size());
            assertEquals(IMAGE_COUNT, readImages(loader).size());
            assertTrue(readTracks(loader).isEmpty());

            final var iterator = loader.load();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
            assertFalse(loader.isLocked());
            verify(listener).onLoadStart(loader);
        }
    }

    /**
     * Checks that a document without views, poses and intrinsics is read as empty.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenDocumentIsEmpty_returnsNothing(@TempDir final Path directory) throws Exception {
        try (var loader = new MeshroomLoader(writeText(directory, "{\"version\":null,\"views\":null,\"x\":1}"))) {
            assertTrue(loader.getCameras().isEmpty());
            assertEquals(0L, loader.getImageCount());
            assertEquals(0L, loader.getPointCount());
            assertTrue(readImages(loader).isEmpty());
            assertTrue(readTracks(loader).isEmpty());
        }
    }

    /**
     * Checks that points are split in chunks of the requested size, with colours and track lengths.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenChunksAreSmall_splitsThePoints(@TempDir final Path directory) throws Exception {
        final var scene = newScene(POINT_COUNT, 0.0);
        try (var loader = new MeshroomLoader(write(directory, scene, new Style()), CHUNK_SIZE)) {
            final var chunks = readChunks(loader);

            assertEquals(EXPECTED_CHUNKS, chunks.size());
            var index = 0;
            for (final var chunk : chunks) {
                assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
                final var count = chunk.getVerticesCoordinatesData().length / AXES;
                assertEquals(count, chunk.getColorData().length / AXES);
                final var attribute = chunk.getVertexAttributes().get(0);
                assertEquals(SfMLoader.TRACK_LENGTH_ATTRIBUTE, attribute.getName());
                for (var i = 0; i < count; i++, index++) {
                    for (var axis = 0; axis < AXES; axis++) {
                        assertEquals(scene.points.get(index)[axis] - loader.getOrigin()[axis],
                                chunk.getVerticesCoordinatesData()[AXES * i + axis], FLOAT_TOLERANCE);
                        assertEquals(scene.colors.get(index)[axis], chunk.getColorData()[AXES * i + axis]);
                    }
                    assertEquals(IMAGE_COUNT, attribute.getValues()[i], 0.0f);
                }
            }
            assertEquals(POINT_COUNT, index);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a scene with far coordinates has an origin subtracted.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenCoordinatesAreFar_subtractsTheOrigin(@TempDir final Path directory) throws Exception {
        final var scene = newScene(POINT_COUNT, FAR_OFFSET);
        try (var loader = new MeshroomLoader(write(directory, scene, new Style()))) {
            final var chunks = readChunks(loader);

            assertEquals(1, chunks.size());
            assertTrue(Math.abs(loader.getOrigin()[0]) > 1.0);
            assertEquals(scene.points.get(0)[0] - loader.getOrigin()[0], chunks.get(0).getVerticesCoordinatesData()[0],
                    FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that many points are read in several chunks and that progress is notified.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenManyPoints_notifiesProgress(@TempDir final Path directory) throws Exception {
        final var scene = newScene(MANY_POINTS, 0.0);
        final var listener = mock(GeometryLoaderListener.class);
        try (var loader = new MeshroomLoader(write(directory, scene, new Style()), listener, MANY_POINTS)) {
            final var chunks = readChunks(loader);

            assertEquals(1, chunks.size());
            assertEquals(AXES * MANY_POINTS, chunks.get(0).getVerticesCoordinatesData().length);
            verify(listener, atLeastOnce()).onLoadProgressChange(eq(loader), anyFloat());
            assertEquals(MANY_POINTS, loader.getPointCount());
        }
    }

    /**
     * Checks that the loader can be used again after loading and that setting another file discards what was read.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void setFile_whenAnotherFile_discardsWhatWasRead(@TempDir final Path directory) throws Exception {
        final var first = write(directory, newScene(POINT_COUNT, 0.0), new Style());
        final var secondStyle = new Style();
        secondStyle.structure = false;
        final var second = Files.writeString(directory.resolve("other.sfm"),
                newScene(1, 0.0).toJson(secondStyle)).toFile();
        try (var loader = new MeshroomLoader(first)) {
            assertEquals(POINT_COUNT, loader.getPointCount());
            assertEquals(1, loader.getCameras().size());
            assertEquals(POINT_COUNT, readChunks(loader).get(0).getVerticesCoordinatesData().length / AXES);

            loader.setFile(second);

            assertEquals(0L, loader.getPointCount());
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertTrue(readTracks(loader).isEmpty());
        }
    }

    /**
     * Checks that images and tracks need a file and are locked while another iteration is in progress.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenNotReadyOrLocked_throws(@TempDir final Path directory) throws Exception {
        final var empty = new MeshroomLoader();
        assertThrows(NotReadyException.class, empty::images);
        assertThrows(NotReadyException.class, empty::tracks);
        assertThrows(NotReadyException.class, empty::getCameras);
        assertThrows(NotReadyException.class, empty::getImageCount);
        assertThrows(NotReadyException.class, empty::getPointCount);
        assertThrows(NotReadyException.class, empty::load);

        try (var loader = new MeshroomLoader(write(directory, newScene(POINT_COUNT, 0.0), new Style()))) {
            try (var images = loader.images()) {
                assertTrue(images.hasNext());
                assertThrows(LockedException.class, loader::tracks);
                assertThrows(LockedException.class, loader::load);
                assertThrows(LockedException.class, loader::getImageCount);
                assertThrows(LockedException.class, loader::getPointCount);
            }
            assertFalse(loader.isLocked());
            final var tracks = loader.tracks();
            tracks.close();
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that an exhausted iterator reports an error.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void next_whenIteratorIsExhausted_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var loader = new MeshroomLoader(write(directory, newScene(1, 0.0), new Style()))) {
            try (var images = loader.images()) {
                for (var i = 0; i < IMAGE_COUNT; i++) {
                    images.next();
                }
                assertFalse(images.hasNext());
                assertThrows(GeometryDataException.class, images::next);
            }
            try (var tracks = loader.tracks()) {
                tracks.next();
                assertFalse(tracks.hasNext());
                assertThrows(GeometryDataException.class, tracks::next);
            }
        }
    }

    /**
     * Checks that a malformed document is a GeometryDataException with the position of the error and releases the
     * loader.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void load_whenJsonIsMalformed_throwsGeometryDataExceptionWithPosition(@TempDir final Path directory)
            throws Exception {
        final var valid = newScene(POINT_COUNT, 0.0).toJson(new Style());
        final var broken = List.of(valid.substring(0, valid.length() / 2), valid + "x", "[1]", "",
                valid.replace("\"structure\":[", "\"structure\":[,"), "{\"views\":[],}");
        for (final var text : broken) {
            try (var loader = new MeshroomLoader(writeText(directory, text))) {
                final var load = assertThrows(GeometryDataException.class, loader::load);
                assertTrue(load.getMessage().contains("position"), load.getMessage());
                assertFalse(loader.isLocked());
                assertThrows(GeometryDataException.class, loader::getCameras);
                assertThrows(GeometryDataException.class, loader::images);
                assertThrows(GeometryDataException.class, loader::tracks);
                assertThrows(GeometryDataException.class, loader::getImageCount);
                assertThrows(GeometryDataException.class, loader::getPointCount);
                assertFalse(loader.isLocked());
            }
        }
    }

    /**
     * Checks that a value of the wrong type is a GeometryDataException with a position.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void getCameras_whenValuesAreInvalid_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var many = "0,".repeat(5000) + "0";
        final var invalid = List.of(
                "{\"intrinsics\":[{\"width\":5}]}",
                "{\"intrinsics\":[{\"intrinsicId\":\"x\"}]}",
                "{\"intrinsics\":[{\"intrinsicId\":true}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"width\":\"abc\"}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"width\":true}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"width\":-3}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"width\":3000000000}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"sensorWidth\":\"NaN\"}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"principalPoint\":[1,2,3]}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"distortionParams\":[" + many + "]}]}",
                "{\"intrinsics\":[{\"intrinsicId\":1,\"distortionParams\":[[1]]}]}",
                "{\"intrinsics\":{}}",
                "{\"intrinsics\":5}");
        for (final var text : invalid) {
            try (var loader = new MeshroomLoader(writeText(directory, text))) {
                final var error = assertThrows(GeometryDataException.class, loader::getCameras, text);
                assertTrue(error.getMessage().contains("position"), error.getMessage());
                assertFalse(loader.isLocked());
            }
        }
    }

    /**
     * Checks that invalid poses, views and landmarks are reported.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void images_whenValuesAreInvalid_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var rotation = "\"rotation\":[1,0,0,0,1,0,0,0,1],\"center\":[0,0,0]";
        final var view = "\"views\":[{\"viewId\":1,\"intrinsicId\":1}],";
        final var invalid = List.of(
                "{\"views\":[{\"intrinsicId\":1}]}",
                "{\"views\":[{\"viewId\":1}]}",
                "{\"views\":[{\"viewId\":1,\"intrinsicId\":1.5}]}",
                "{" + view + "\"poses\":[{\"pose\":{\"transform\":{" + rotation + "}}}]}",
                "{" + view + "\"poses\":[{\"poseId\":1,\"pose\":{\"transform\":{\"rotation\":[1,2],"
                        + "\"center\":[0,0,0]}}}]}",
                "{" + view + "\"poses\":[{\"poseId\":1,\"pose\":{\"transform\":{\"rotation\":[1,1,1,1,1,1,1,1,1],"
                        + "\"center\":[0,0,0]}}}]}");
        for (final var text : invalid) {
            try (var loader = new MeshroomLoader(writeText(directory, text))) {
                final var error = assertThrows(GeometryDataException.class, () -> readImages(loader), text);
                assertTrue(error.getMessage().contains("position"), error.getMessage());
                assertFalse(loader.isLocked());
            }
        }
    }

    /**
     * Checks that a landmark without position is reported and that a failure after the first element is reported
     * when that element is requested.
     *
     * @param directory directory of the files.
     * @throws Exception if the test fails.
     */
    @Test
    void tracks_whenLandmarkHasNoPosition_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var good = "{\"landmarkId\":\"1\",\"color\":[\"1\",\"2\",\"3\"],\"X\":[0,1,2],"
                + "\"observations\":[{\"observationId\":\"5\",\"featureId\":\"9\",\"x\":[1.5,2.5]}]}";
        final var bad = "{\"landmarkId\":\"2\"}";
        try (var loader = new MeshroomLoader(writeText(directory, "{\"structure\":[" + good + "," + bad + "]}"))) {
            try (var tracks = loader.tracks()) {
                assertTrue(tracks.hasNext());
                final var first = tracks.next();
                assertEquals(1L, first.getPointId());
                assertEquals(FIRST_ID, first.getImageIds()[0]);
                assertEquals(FEATURE_ID, first.getPoint2DIndices()[0]);
                assertEquals(PIXEL_X, first.getObservationX()[0], TOLERANCE);
                assertEquals(PIXEL_Y, first.getObservationY()[0], TOLERANCE);
                assertTrue(tracks.hasNext());
                assertThrows(GeometryDataException.class, tracks::next);
                assertFalse(tracks.hasNext());
            }
            assertFalse(loader.isLocked());
            assertThrows(GeometryDataException.class, () -> readChunks(loader));
            assertFalse(loader.isLocked());
        }
        try (var loader = new MeshroomLoader(writeText(directory, "{\"structure\":[" + bad + "]}"))) {
            assertThrows(GeometryDataException.class, loader::tracks);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks the defaults of a landmark, the clamping of colours and observations without a position.
     *
     * @param directory directory of the file.
     * @throws Exception if the test fails.
     */
    @Test
    void tracks_whenLandmarkIsMinimal_usesDefaults(@TempDir final Path directory) throws Exception {
        final var text = "{\"structure\":[{\"X\":[1,2,3],\"color\":[300,-4,127.6],"
                + "\"observations\":[{\"observationId\":1},{\"observationId\":2,\"scale\":3,\"x\":[1,2]}]}]}";
        try (var loader = new MeshroomLoader(writeText(directory, text))) {
            final var tracks = readTracks(loader);

            assertEquals(1, tracks.size());
            final var track = tracks.get(0);
            assertEquals(0L, track.getPointId());
            assertEquals(MAX_COLOR, track.getRed());
            assertEquals(0, track.getGreen());
            assertEquals(ROUNDED_COLOR, track.getBlue());
            assertEquals(2, track.getLength());
            assertEquals(-1, track.getPoint2DIndices()[0]);
            assertTrue(Double.isNaN(track.getObservationX()[0]));
            assertEquals(2.0, track.getObservationY()[1], TOLERANCE);
            final var chunks = readChunks(loader);
            assertEquals(2.0f, chunks.get(0).getVertexAttributes().get(0).getValues()[0], 0.0f);
        }
    }

    /**
     * Creates a scene with random geometry.
     *
     * @param pointCount number of points.
     * @param offset     offset added to the X coordinates of points and cameras.
     * @return scene.
     */
    private static Scene newScene(final int pointCount, final double offset) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = new Scene();
        scene.focal = randomizer.nextDouble(MIN_FOCAL, MAX_FOCAL);
        for (var i = 0; i < IMAGE_COUNT; i++) {
            final var x = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var y = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var z = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var norm = Math.sqrt(1.0 + x * x + y * y + z * z);
            final var q = new Quaternion(1.0 / norm, x / norm, y / norm, z / norm);
            final var matrix = q.asInhomogeneousMatrix();
            scene.rotations[i] = new double[AXES * AXES];
            for (var r = 0; r < AXES; r++) {
                for (var c = 0; c < AXES; c++) {
                    scene.rotations[i][AXES * r + c] = matrix.getElementAt(r, c);
                }
            }
            scene.centers[i] = new double[]{offset + randomizer.nextDouble(-MAX_SHIFT, MAX_SHIFT),
                    randomizer.nextDouble(-MAX_SHIFT, MAX_SHIFT), -DEPTH + randomizer.nextDouble(-MAX_SHIFT, 0.0)};
        }
        for (var p = 0; p < pointCount; p++) {
            scene.points.add(new double[]{offset + randomizer.nextDouble(-MAX_POINT, MAX_POINT),
                    randomizer.nextDouble(-MAX_POINT, MAX_POINT), randomizer.nextDouble(-MAX_POINT, MAX_POINT)});
            scene.colors.add(new int[]{randomizer.nextInt(0, MAX_COLOR + 1), randomizer.nextInt(0, MAX_COLOR + 1),
                    randomizer.nextInt(0, MAX_COLOR + 1)});
        }
        return scene;
    }

    /**
     * Writes the text of a file.
     *
     * @param directory directory of the file.
     * @param text      text of the file.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeText(final Path directory, final String text) throws IOException {
        final var file = directory.resolve(FILE_NAME);
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file.toFile();
    }

    /**
     * Writes a scene.
     *
     * @param directory directory of the file.
     * @param scene     scene.
     * @param style     style of the document.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private static File write(final Path directory, final Scene scene, final Style style) throws IOException {
        return writeText(directory, scene.toJson(style));
    }

    /**
     * Reads every chunk of a loader.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> readChunks(final MeshroomLoader loader) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }

    /**
     * Reads every image of a loader.
     *
     * @param loader loader.
     * @return images.
     * @throws Exception if reading fails.
     */
    private static List<SfMImage> readImages(final MeshroomLoader loader) throws Exception {
        final var images = new ArrayList<SfMImage>();
        try (var iterator = loader.images()) {
            while (iterator.hasNext()) {
                images.add(iterator.next());
            }
        }
        return images;
    }

    /**
     * Reads every track of a loader.
     *
     * @param loader loader.
     * @return tracks.
     * @throws Exception if reading fails.
     */
    private static List<SfMTrack> readTracks(final MeshroomLoader loader) throws Exception {
        final var tracks = new ArrayList<SfMTrack>();
        try (var iterator = loader.tracks()) {
            while (iterator.hasNext()) {
                tracks.add(iterator.next());
            }
        }
        return tracks;
    }

    /**
     * Writes a document with a single intrinsic and no views, and reads its camera.
     *
     * @param directory directory of the file.
     * @param version   JSON of the version, or null for none.
     * @param intrinsic members of the intrinsic.
     * @return the camera.
     * @throws Exception if reading fails.
     */
    private static SfMCamera readCamera(final Path directory, final String version, final String... intrinsic)
            throws Exception {
        final var members = new ArrayList<String>();
        if (version != null) {
            members.add("\"version\":" + version);
        }
        members.add("\"intrinsics\":[{\"intrinsicId\":\"5\"," + String.join(",", intrinsic) + "}]");
        final var file = writeText(directory, "{" + String.join(",", members) + "}");
        try (var loader = new MeshroomLoader(file)) {
            final var cameras = loader.getCameras();
            assertEquals(1, cameras.size());
            return cameras.get(0);
        }
    }

    /**
     * Checks that every observation of the tracks reprojects its point through the images and cameras read.
     *
     * @param loader loader of the scene.
     * @param scene  scene.
     * @throws Exception if reading fails.
     */
    private static void assertReprojection(final MeshroomLoader loader, final Scene scene) throws Exception {
        final var images = readImages(loader);
        final var tracks = readTracks(loader);
        assertEquals(scene.points.size(), tracks.size());
        for (var p = 0; p < tracks.size(); p++) {
            final var track = tracks.get(p);
            assertEquals(IMAGE_COUNT, track.getLength());
            for (var k = 0; k < track.getLength(); k++) {
                final var imageIndex = (int) (track.getImageIds()[k] - VIEW_ID);
                final var image = images.get(imageIndex);
                assertEquals(track.getImageIds()[k], image.getId());
                final var camera = loader.getCamera(image.getCameraId());
                final var pinhole = image.toPinholeCamera(camera);
                final var projected = new InhomogeneousPoint2D();
                pinhole.project(new InhomogeneousPoint3D(scene.points.get(p)[0], scene.points.get(p)[1],
                        scene.points.get(p)[2]), projected);
                assertEquals(track.getObservationX()[k], projected.getInhomX(), PIXEL_TOLERANCE);
                assertEquals(track.getObservationY()[k], projected.getInhomY(), PIXEL_TOLERANCE);
                assertEquals(p * IMAGE_COUNT + imageIndex, track.getPoint2DIndices()[k]);
            }
        }
    }

    /**
     * Checks the principal point of a camera.
     *
     * @param camera camera.
     * @param x      expected horizontal principal point.
     * @param y      expected vertical principal point.
     */
    private static void assertPrincipalPoint(final SfMCamera camera, final double x, final double y) {
        assertEquals(x, camera.getIntrinsics().getHorizontalPrincipalPoint(), TOLERANCE);
        assertEquals(y, camera.getIntrinsics().getVerticalPrincipalPoint(), TOLERANCE);
    }

    /**
     * Gets the transpose of a 3 x 3 matrix.
     *
     * @param matrix row-major matrix.
     * @return row-major transpose.
     */
    private static double[] transposed(final double[] matrix) {
        final var result = new double[AXES * AXES];
        for (var r = 0; r < AXES; r++) {
            for (var c = 0; c < AXES; c++) {
                result[AXES * c + r] = matrix[AXES * r + c];
            }
        }
        return result;
    }

    /**
     * Writing styles of a document.
     */
    private static final class Style {

        /**
         * Whether the members of every object are written in reverse order.
         */
        private boolean reversed;

        /**
         * Whether numbers are written as strings, as AliceVision does.
         */
        private boolean numbersAsStrings;

        /**
         * Whether the structure is written.
         */
        private boolean structure = true;

        /**
         * Version of the document, as JSON.
         */
        private String version = "[\"1\",\"2\",\"0\"]";
    }

    /**
     * Scene with known geometry that can be written as a Meshroom document.
     */
    private static final class Scene {

        /**
         * Focal length in pixels.
         */
        private double focal;

        /**
         * World-to-camera rotations, row-major (written to the file column-major, as AliceVision does).
         */
        private final double[][] rotations = new double[IMAGE_COUNT][];

        /**
         * Camera centers.
         */
        private final double[][] centers = new double[IMAGE_COUNT][];

        /**
         * Points.
         */
        private final List<double[]> points = new ArrayList<>();

        /**
         * Colours of the points.
         */
        private final List<int[]> colors = new ArrayList<>();

        /**
         * Joins the members of an object, in reverse order if requested.
         *
         * @param style   style.
         * @param members members as {@code "key":value}.
         * @return object.
         */
        private static String object(final Style style, final String... members) {
            final var list = new ArrayList<>(List.of(members));
            if (style.reversed) {
                Collections.reverse(list);
            }
            return "{" + String.join(",", list) + "}";
        }

        /**
         * Writes a number.
         *
         * @param style style.
         * @param value value.
         * @return number as JSON.
         */
        private static String number(final Style style, final double value) {
            return style.numbersAsStrings ? "\"" + value + "\"" : Double.toString(value);
        }

        /**
         * Writes an integer.
         *
         * @param style style.
         * @param value value.
         * @return integer as JSON.
         */
        private static String integer(final Style style, final long value) {
            return style.numbersAsStrings ? "\"" + value + "\"" : Long.toString(value);
        }

        /**
         * Writes an array of numbers.
         *
         * @param style  style.
         * @param values values.
         * @return array as JSON.
         */
        private static String numbers(final Style style, final double... values) {
            final var list = new ArrayList<String>();
            for (final var value : values) {
                list.add(number(style, value));
            }
            return "[" + String.join(",", list) + "]";
        }

        /**
         * Computes the coordinates of a point in a camera.
         *
         * @param image image index.
         * @param point point index.
         * @return coordinates in the camera.
         */
        private double[] inCamera(final int image, final int point) {
            final var r = rotations[image];
            final var diff = new double[AXES];
            for (var a = 0; a < AXES; a++) {
                diff[a] = points.get(point)[a] - centers[image][a];
            }
            final var result = new double[AXES];
            for (var row = 0; row < AXES; row++) {
                for (var col = 0; col < AXES; col++) {
                    result[row] += r[AXES * row + col] * diff[col];
                }
            }
            return result;
        }

        /**
         * Writes the scene.
         *
         * @param style style.
         * @return the document.
         */
        private String toJson(final Style style) {
            final var views = new ArrayList<String>();
            final var poses = new ArrayList<String>();
            for (var i = 0; i < IMAGE_COUNT; i++) {
                views.add(object(style, "\"viewId\":" + integer(style, VIEW_ID + i),
                        "\"poseId\":" + integer(style, POSE_ID + i),
                        "\"intrinsicId\":" + integer(style, INTRINSIC_ID),
                        "\"path\":\"/photos/img" + i + ".jpg\"", "\"width\":" + integer(style, WIDTH),
                        "\"height\":" + integer(style, HEIGHT)));
                final var transform = object(style, "\"rotation\":" + numbers(style, transposed(rotations[i])),
                        "\"center\":" + numbers(style, centers[i]));
                poses.add(object(style, "\"poseId\":" + integer(style, POSE_ID + i),
                        "\"pose\":" + object(style, "\"transform\":" + transform, "\"locked\":\"1\"")));
            }
            views.add(object(style, "\"viewId\":" + integer(style, LONELY_VIEW_ID),
                    "\"poseId\":" + integer(style, LONELY_VIEW_ID + 1),
                    "\"intrinsicId\":" + integer(style, INTRINSIC_ID), "\"path\":\"/photos/lonely.jpg\""));
            final var intrinsic = object(style, "\"intrinsicId\":" + integer(style, INTRINSIC_ID),
                    "\"width\":" + integer(style, WIDTH), "\"height\":" + integer(style, HEIGHT),
                    "\"sensorWidth\":" + number(style, SENSOR_WIDTH), "\"type\":\"pinhole\"",
                    "\"pxFocalLength\":" + number(style, focal),
                    "\"principalPoint\":" + numbers(style, OFFSET_X, OFFSET_Y),
                    "\"distortionParams\":[]");
            final var members = new ArrayList<String>();
            members.add("\"version\":" + style.version);
            members.add("\"featuresFolders\":[\"/features\"]");
            members.add("\"views\":[" + String.join(",", views) + "]");
            members.add("\"intrinsics\":[" + intrinsic + "]");
            members.add("\"poses\":[" + String.join(",", poses) + "]");
            if (style.structure) {
                final var landmarks = new ArrayList<String>();
                for (var p = 0; p < points.size(); p++) {
                    landmarks.add(landmark(style, p));
                }
                members.add("\"structure\":[" + String.join(",", landmarks) + "]");
            }
            if (style.reversed) {
                Collections.reverse(members);
            }
            return "{" + String.join(",", members) + "}";
        }

        /**
         * Writes a landmark observed by every image.
         *
         * @param style style.
         * @param p     point index.
         * @return landmark as JSON.
         */
        private String landmark(final Style style, final int p) {
            final var observations = new ArrayList<String>();
            for (var i = 0; i < IMAGE_COUNT; i++) {
                final var c = inCamera(i, p);
                final var x = focal * c[0] / c[2] + WIDTH / 2.0 + OFFSET_X;
                final var y = focal * c[1] / c[2] + HEIGHT / 2.0 + OFFSET_Y;
                observations.add(object(style, "\"observationId\":" + integer(style, VIEW_ID + i),
                        "\"featureId\":" + integer(style, (long) p * IMAGE_COUNT + i),
                        "\"x\":" + numbers(style, x, y), "\"scale\":\"1.5\""));
            }
            return object(style, "\"landmarkId\":" + integer(style, p + 1L), "\"descType\":\"sift\"",
                    "\"color\":" + numbers(style, colors.get(p)[0], colors.get(p)[1], colors.get(p)[2]),
                    "\"X\":" + numbers(style, points.get(p)),
                    "\"observations\":[" + String.join(",", observations) + "]");
        }
    }
}
