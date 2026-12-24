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
import com.irurueta.geometry.distortion.InverseDistortion;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link NVMLoader}. The files are written by the tests themselves from scenes with a known geometry, so
 * that the observations can be reprojected.
 */
class NVMLoaderTest {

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
     * Number of images of the second model.
     */
    private static final int SECOND_IMAGE_COUNT = 2;

    /**
     * Number of points of the second model.
     */
    private static final int SECOND_POINT_COUNT = 4;

    /**
     * Number of points of a scene that does not fit in a chunk.
     */
    private static final int MANY_POINTS = 20000;

    /**
     * Maximum number of points in a chunk of the tests that split them.
     */
    private static final int CHUNK_SIZE = 3;

    /**
     * Maximum number of points in a chunk of the progress test.
     */
    private static final int PROGRESS_CHUNK_SIZE = 5000;

    /**
     * Number of distinct X coordinates of the points of the files whose measurements are absolute pixels.
     */
    private static final int POINT_COLUMNS = 5;

    /**
     * Number of distinct Y coordinates of the points of the files whose measurements are absolute pixels.
     */
    private static final int POINT_ROWS = 3;

    /**
     * Number of points of the files whose measurements are absolute pixels.
     */
    private static final int ABSOLUTE_POINT_COUNT = 120;

    /**
     * Focal length of the files whose measurements are absolute pixels.
     */
    private static final double ABSOLUTE_FOCAL = 500.0;

    /**
     * Number of points of a small file whose measurements are absolute pixels: fewer than the measurements inspected.
     */
    private static final int SMALL_POINT_COUNT = 11;

    /**
     * Width of the first image.
     */
    private static final int WIDTH = 64;

    /**
     * Height of the first image.
     */
    private static final int HEIGHT = 48;

    /**
     * Minimum focal length.
     */
    private static final double MIN_FOCAL = 300.0;

    /**
     * Maximum focal length.
     */
    private static final double MAX_FOCAL = 600.0;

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
     * Maximum radial distortion.
     */
    private static final double MAX_RADIAL = 0.05;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Number of iterations that invert the distortion.
     */
    private static final int INVERSION_ITERATIONS = 100;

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
     * Tolerance of the reprojection of the distortion, in normalised coordinates.
     */
    private static final double NORMALISED_TOLERANCE = 1e-9;

    /**
     * Name of the file of the model.
     */
    private static final String MODEL_NAME = "model.nvm";

    /**
     * A camera line of a file without distortion.
     */
    private static final String CAMERA_LINE = "a.jpg 500 1 0 0 0 0 0 -5 0 0";

    /**
     * Identifier that no camera has.
     */
    private static final long MISSING_ID = 99L;

    /**
     * Fixed focal length and principal point of the scene with FixedK, as fx, fy, cx and cy.
     */
    private static final double[] FIXED_K = {450.0, 460.0, WIDTH / 2.0, HEIGHT / 2.0};

    /**
     * Checks that the constructor without arguments leaves the loader without file.
     */
    @Test
    void constructor_whenNoArguments_hasNoFile() {
        final var loader = new NVMLoader();

        assertFalse(loader.isReady());
        assertFalse(loader.hasFile());
        assertTrue(loader.isImageSizeRead());
        assertEquals(0, loader.getModelIndex());
        assertEquals(NVMLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
    }

    /**
     * Checks that the constructor sets the maximum number of vertices in a chunk.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() {
        assertEquals(CHUNK_SIZE, new NVMLoader(CHUNK_SIZE).getMaxVerticesInChunk());
    }

    /**
     * Checks that the constructor rejects an invalid maximum number of vertices.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new NVMLoader(0));
    }

    /**
     * Checks that the constructor with a listener rejects an invalid maximum number of vertices.
     */
    @Test
    void constructor_whenListenerAndInvalidMaxVertices_throwsIllegalArgumentException() {
        final var listener = mock(GeometryLoaderListener.class);

        assertThrows(IllegalArgumentException.class, () -> new NVMLoader(listener, 0));
    }

    /**
     * Checks the constructors with a listener.
     */
    @Test
    void constructor_whenListener_setsIt() {
        final var listener = mock(GeometryLoaderListener.class);

        assertFalse(new NVMLoader(listener).isReady());
        assertEquals(CHUNK_SIZE, new NVMLoader(listener, CHUNK_SIZE).getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors with a file.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void constructor_whenFile_isReady(@TempDir final Path directory) throws Exception {
        final var file = write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0));
        final var listener = mock(GeometryLoaderListener.class);

        try (var plain = new NVMLoader(file);
             var chunked = new NVMLoader(file, CHUNK_SIZE);
             var listened = new NVMLoader(file, listener);
             var both = new NVMLoader(file, listener, CHUNK_SIZE)) {
            assertTrue(plain.isReady());
            assertEquals(CHUNK_SIZE, chunked.getMaxVerticesInChunk());
            assertTrue(listened.isReady());
            assertEquals(CHUNK_SIZE, both.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a missing file is rejected.
     *
     * @param directory temporary directory.
     */
    @Test
    void constructor_whenMissingFile_throwsIOException(@TempDir final Path directory) {
        final var missing = directory.resolve("missing.nvm").toFile();

        assertThrows(IOException.class, () -> new NVMLoader(missing));
    }

    /**
     * Checks the format of the loader.
     */
    @Test
    void getGeometryFormat_whenCalled_returnsNvm() {
        final var loader = new NVMLoader();

        assertEquals(GeometryFormat.NVM, loader.getGeometryFormat());
        assertFalse(loader.hasImageObservations());
        assertTrue(loader.hasTracks());
    }

    /**
     * Checks that a valid file is accepted.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenValidFile_returnsTrue(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that a file with only the header is accepted.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenOnlyHeader_returnsTrue(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(writeText(directory, "NVM_V3\n"))) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that files that are not NVM are rejected.
     *
     * @param text   text of the file.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "\n\n", "NVM_V2\n3\n", "NVM_V3 Other 1 2 3 4\n", "NVM_V3 FixedK 1 2 3\n",
            "NVM_V3 FixedK 1 2 3 x\n", "NVM_V3\nabc\n", "NVM_V3\n-1\n", "NVM_V3\n3 4\n", "NVM_V3\n+3\n",
            "NVM_V3\n100\n"})
    void isValidFile_whenNotNvm_returnsFalse(final String text, @TempDir final Path folder) throws Exception {
        try (var loader = new NVMLoader(writeText(folder, text))) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that a loader without file cannot validate.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new NVMLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that a loader that is loading cannot validate.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenLocked_throwsLockedException(@TempDir final Path directory) throws Exception {
        final var file = write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0));

        try (var loader = new NVMLoader(file, CHUNK_SIZE)) {
            loader.load();

            assertThrows(LockedException.class, loader::isValidFile);
        }
    }

    /**
     * Checks the cameras of a model whose images are not found.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenImagesAreMissing_haveNoSizeAndCenteredPrincipalPoint(@TempDir final Path directory)
            throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);

        try (var loader = new NVMLoader(write(directory, scene))) {
            final var cameras = loader.getCameras();

            assertEquals(IMAGE_COUNT, cameras.size());
            for (var i = 0; i < IMAGE_COUNT; i++) {
                final var camera = cameras.get(i);
                assertEquals(i, camera.getId());
                assertEquals(NVMLoader.MODEL_NAME, camera.getModelName());
                assertEquals(0, camera.getWidth());
                assertEquals(0, camera.getHeight());
                assertTrue(camera.isRepresentable());
                assertEquals(scene.focals[i], camera.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
                assertEquals(scene.focals[i], camera.getIntrinsics().getVerticalFocalLength(), TOLERANCE);
                assertEquals(0.0, camera.getIntrinsics().getHorizontalPrincipalPoint(), TOLERANCE);
                assertEquals(0.0, camera.getIntrinsics().getVerticalPrincipalPoint(), TOLERANCE);
                assertArrayEquals(new double[]{scene.focals[i], scene.radials[i]}, camera.getRawParameters());
            }
            assertNull(cameras.getFirst().getDistortion());
            assertInstanceOf(InverseDistortion.class, cameras.get(1).getDistortion());
            assertSameCamera(cameras.get(1), loader.getCamera(1));
            assertNull(loader.getCamera(MISSING_ID));
            assertReprojection(loader, scene, false);
        }
    }

    /**
     * Checks the cameras of a model whose images are found next to it, and the exact reprojection.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenImagesAreFound_haveSizeAndReprojectExactly(@TempDir final Path directory) throws Exception {
        final var scene = newSceneWithImages(directory);

        try (var loader = new NVMLoader(write(directory, scene))) {
            final var cameras = loader.getCameras();

            for (var i = 0; i < IMAGE_COUNT; i++) {
                assertEquals(scene.widths[i], cameras.get(i).getWidth());
                assertEquals(scene.heights[i], cameras.get(i).getHeight());
                assertEquals(scene.widths[i] / 2.0, cameras.get(i).getIntrinsics().getHorizontalPrincipalPoint(),
                        TOLERANCE);
                assertEquals(scene.heights[i] / 2.0, cameras.get(i).getIntrinsics().getVerticalPrincipalPoint(),
                        TOLERANCE);
            }
            assertReprojection(loader, scene, true);
        }
    }

    /**
     * Checks that the measurements of a file exported by COLMAP, which are absolute pixels, are not shifted.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void tracks_whenMeasurementsAreAbsolutePixels_keepsThem(@TempDir final Path directory) throws Exception {
        final var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, "png", directory.resolve("a.png").toFile()));
        final var builder = new StringBuilder("NVM_V3\n\n1\na.png " + ABSOLUTE_FOCAL + " 1 0 0 0 0 0 0 0 0\n\n"
                + ABSOLUTE_POINT_COUNT + "\n");
        for (var i = 0; i < ABSOLUTE_POINT_COUNT; i++) {
            builder.append(i % POINT_COLUMNS - 2).append(' ').append(i % POINT_ROWS - 1)
                    .append(" 10 1 2 3 1 0 ").append(i).append(' ')
                    .append(i % WIDTH).append(' ').append(i % HEIGHT).append('\n');
        }
        try (var loader = new NVMLoader(writeText(directory, builder.toString()))) {
            final var tracks = readTracks(loader);

            assertEquals(ABSOLUTE_POINT_COUNT, tracks.size());
            for (var i = 0; i < ABSOLUTE_POINT_COUNT; i++) {
                assertEquals(i % WIDTH, tracks.get(i).getObservationX()[0], TOLERANCE);
                assertEquals(i % HEIGHT, tracks.get(i).getObservationY()[0], TOLERANCE);
            }
        }
    }

    /**
     * Checks that a small file exported by COLMAP, with fewer measurements than the ones inspected, is taken as
     * absolute pixels when all of them are non-negative.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void tracks_whenSmallFileHasOnlyNonNegativeMeasurements_keepsThem(@TempDir final Path directory)
            throws Exception {
        final var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, "png", directory.resolve("a.png").toFile()));
        final var builder = new StringBuilder("NVM_V3\n\n1\na.png " + ABSOLUTE_FOCAL + " 1 0 0 0 0 0 0 0 0\n\n"
                + SMALL_POINT_COUNT + "\n");
        for (var i = 0; i < SMALL_POINT_COUNT; i++) {
            builder.append("0 0 10 1 2 3 1 0 ").append(i).append(' ').append(i).append(' ').append(i).append('\n');
        }
        try (var loader = new NVMLoader(writeText(directory, builder.toString()))) {
            final var tracks = readTracks(loader);

            assertEquals(SMALL_POINT_COUNT, tracks.size());
            for (var i = 0; i < SMALL_POINT_COUNT; i++) {
                assertEquals(i, tracks.get(i).getObservationX()[0], TOLERANCE);
                assertEquals(i, tracks.get(i).getObservationY()[0], TOLERANCE);
            }
        }
    }

    /**
     * Checks that a single measurement beyond half the size of its image, which cannot be relative to the center, is
     * enough to take the measurements as absolute pixels.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void tracks_whenAMeasurementIsBeyondTheCenter_keepsThem(@TempDir final Path directory) throws Exception {
        final var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, "png", directory.resolve("a.png").toFile()));
        final var text = "NVM_V3\n\n1\na.png " + ABSOLUTE_FOCAL + " 1 0 0 0 0 0 0 0 0\n\n1\n"
                + "0 0 10 1 2 3 1 0 0 " + (WIDTH - 1) + " " + SMALL_POINT_COUNT + "\n";
        try (var loader = new NVMLoader(writeText(directory, text))) {
            final var tracks = readTracks(loader);

            assertEquals(1, tracks.size());
            assertEquals(WIDTH - 1.0, tracks.getFirst().getObservationX()[0], TOLERANCE);
            assertEquals(SMALL_POINT_COUNT, tracks.getFirst().getObservationY()[0], TOLERANCE);
        }
    }

    /**
     * Checks that a few non-negative measurements are not taken as absolute pixels.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void tracks_whenFewMeasurementsAreNonNegative_stayCentred(@TempDir final Path directory) throws Exception {
        final var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        assertTrue(ImageIO.write(image, "png", directory.resolve("a.png").toFile()));
        final var text = "NVM_V3\n\n1\na.png " + ABSOLUTE_FOCAL + " 1 0 0 0 0 0 0 0 0\n\n1\n"
                + "0 0 10 1 2 3 1 0 0 3 4\n";
        try (var loader = new NVMLoader(writeText(directory, text))) {
            final var tracks = readTracks(loader);

            assertEquals(1, tracks.size());
            assertEquals(3.0 + WIDTH / 2.0, tracks.getFirst().getObservationX()[0], TOLERANCE);
            assertEquals(4.0 + HEIGHT / 2.0, tracks.getFirst().getObservationY()[0], TOLERANCE);
        }
    }

    /**
     * Checks that images are found by the last segment of their name.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenNameHasAnotherDirectory_findsImageByFileName(@TempDir final Path directory)
            throws Exception {
        final var scene = newSceneWithImages(directory);
        for (var i = 0; i < IMAGE_COUNT; i++) {
            scene.names[i] = "/some/other/place/" + scene.names[i];
        }

        try (var loader = new NVMLoader(write(directory, scene))) {
            assertEquals(scene.widths[0], loader.getCameras().getFirst().getWidth());
            assertEquals("/some/other/place/img0.png", readImages(loader).getFirst().getName());
        }
    }

    /**
     * Checks that images with spaces in their names are read.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenNameHasSpaces_keepsTheName(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\n\n1\nmy image  1.jpg 500 1 0 0 0 0 0 -5 0 0\n\n0\n\n0\n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            assertEquals("my image  1.jpg".replaceAll("\\s+", " "), readImages(loader).getFirst().getName());
            assertEquals(1, loader.getImageCount());
            assertEquals(0, loader.getPointCount());
        }
    }

    /**
     * Checks that the size is not read when it is disabled.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void setImageSizeRead_whenDisabled_camerasHaveNoSize(@TempDir final Path directory) throws Exception {
        final var scene = newSceneWithImages(directory);

        try (var loader = new NVMLoader(write(directory, scene))) {
            assertEquals(scene.widths[0], loader.getCameras().getFirst().getWidth());

            loader.setImageSizeRead(false);
            loader.setImageSizeRead(false);

            assertFalse(loader.isImageSizeRead());
            assertEquals(0, loader.getCameras().getFirst().getWidth());
            assertReprojection(loader, scene, false);

            loader.setImageSizeRead(true);

            assertEquals(scene.widths[0], loader.getCameras().getFirst().getWidth());
        }
    }

    /**
     * Checks that the size cannot be changed while loading.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void setImageSizeRead_whenLocked_throwsLockedException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)), CHUNK_SIZE)) {
            loader.load();

            assertThrows(LockedException.class, () -> loader.setImageSizeRead(false));
        }
    }

    /**
     * Checks that the size can be set without a file.
     *
     * @throws Exception if it fails.
     */
    @Test
    void setImageSizeRead_whenNoFile_setsIt() throws Exception {
        final var loader = new NVMLoader();

        loader.setImageSizeRead(false);

        assertFalse(loader.isImageSizeRead());
    }

    /**
     * Checks that images that are not images give cameras without size.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenImageIsNotAnImage_hasNoSize(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);
        Files.writeString(directory.resolve(scene.names[0]), "not an image");
        Files.createDirectory(directory.resolve(scene.names[1]));

        try (var loader = new NVMLoader(write(directory, scene))) {
            for (final var camera : loader.getCameras()) {
                assertEquals(0, camera.getWidth());
            }
        }
    }

    /**
     * Checks the cameras of a file with fixed intrinsic parameters.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenFixedK_usesTheFixedParameters(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);
        scene.fixed = FIXED_K;
        for (var i = 0; i < IMAGE_COUNT; i++) {
            scene.widths[i] = WIDTH;
            scene.heights[i] = HEIGHT;
            final var image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
            assertTrue(ImageIO.write(image, "png", directory.resolve(scene.names[i]).toFile()));
        }

        try (var loader = new NVMLoader(write(directory, scene))) {
            assertArrayEquals(FIXED_K, loader.getFixedIntrinsics(), TOLERANCE);
            for (final var camera : loader.getCameras()) {
                assertEquals(FIXED_K[0], camera.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
                assertEquals(FIXED_K[1], camera.getIntrinsics().getVerticalFocalLength(), TOLERANCE);
                assertEquals(FIXED_K[2], camera.getIntrinsics().getHorizontalPrincipalPoint(), TOLERANCE);
                assertEquals(FIXED_K[AXES], camera.getIntrinsics().getVerticalPrincipalPoint(), TOLERANCE);
            }
            assertReprojection(loader, scene, true);
        }
    }

    /**
     * Checks that the observations of a file with fixed parameters and unknown image sizes stay centred.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenFixedKAndNoImages_keepObservationsCentred(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);
        scene.fixed = FIXED_K;

        try (var loader = new NVMLoader(write(directory, scene))) {
            assertReprojection(loader, scene, false);
        }
    }

    /**
     * Checks that a file without fixed parameters reports none.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getFixedIntrinsics_whenNoFixedK_returnsNull(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            assertNull(loader.getFixedIntrinsics());
        }
    }

    /**
     * Checks that the fixed parameters need a file.
     */
    @Test
    void getFixedIntrinsics_whenNoFile_throwsNotReadyException() {
        assertThrows(NotReadyException.class, () -> new NVMLoader().getFixedIntrinsics());
    }

    /**
     * Checks that the cameras need a file.
     */
    @Test
    void getCameras_whenNoFile_throwsNotReadyException() {
        assertThrows(NotReadyException.class, () -> new NVMLoader().getCameras());
    }

    /**
     * Checks the counts of the model.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getImageCount_whenCalled_returnsCountsOfTheModel(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(POINT_COUNT, loader.getPointCount());
            assertEquals(POINT_COUNT, loader.getPointCount());
        }
    }

    /**
     * Checks that the counts need a file.
     */
    @Test
    void getImageCount_whenNoFile_throwsNotReadyException() {
        final var loader = new NVMLoader();

        assertThrows(NotReadyException.class, loader::getImageCount);
        assertThrows(NotReadyException.class, loader::getPointCount);
        assertThrows(NotReadyException.class, loader::getModelCount);
    }

    /**
     * Checks that the counts cannot be read while loading.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getImageCount_whenLoading_throwsLockedException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)), CHUNK_SIZE)) {
            loader.load();

            assertThrows(LockedException.class, loader::getImageCount);
            assertThrows(LockedException.class, loader::getPointCount);
            assertThrows(LockedException.class, loader::getModelCount);
            assertThrows(LockedException.class, loader::getFixedIntrinsics);
            assertThrows(LockedException.class, () -> loader.setModelIndex(1));
            assertThrows(LockedException.class, loader::images);
        }
    }

    /**
     * Checks that a new file resets the counts.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void setFile_whenAnotherFile_countsAgain(@TempDir final Path directory) throws Exception {
        final var first = write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0));
        final var other = Files.createDirectory(directory.resolve("other"));
        final var second = write(other, newScene(SECOND_IMAGE_COUNT, SECOND_POINT_COUNT, 0.0));

        try (var loader = new NVMLoader(first)) {
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(IMAGE_COUNT, loader.getCameras().size());

            loader.setFile(second);

            assertEquals(SECOND_IMAGE_COUNT, loader.getImageCount());
            assertEquals(SECOND_POINT_COUNT, loader.getPointCount());
            assertEquals(SECOND_IMAGE_COUNT, loader.getCameras().size());
        }
    }

    /**
     * Checks that files with several models are read one at a time.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void setModelIndex_whenSeveralModels_readsTheSelectedOne(@TempDir final Path directory) throws Exception {
        final var first = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);
        final var second = newScene(SECOND_IMAGE_COUNT, SECOND_POINT_COUNT, FAR_OFFSET);
        for (var i = 0; i < SECOND_IMAGE_COUNT; i++) {
            second.names[i] = "second" + i + ".png";
        }

        try (var loader = new NVMLoader(write(directory, first, second))) {
            assertEquals(2, loader.getModelCount());
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(IMAGE_COUNT, loader.getCameras().size());
            assertReprojection(loader, first, false);

            loader.setModelIndex(1);

            assertEquals(1, loader.getModelIndex());
            assertEquals(SECOND_IMAGE_COUNT, loader.getImageCount());
            assertEquals(SECOND_POINT_COUNT, loader.getPointCount());
            assertEquals(SECOND_IMAGE_COUNT, loader.getCameras().size());
            assertEquals("second0.png", readImages(loader).getFirst().getName());
            assertReprojection(loader, second, false);
            assertEquals(SECOND_POINT_COUNT, readChunks(loader).getFirst().getVerticesCoordinatesData().length / AXES);

            loader.setModelIndex(1);
            loader.setModelIndex(0);

            assertEquals(IMAGE_COUNT, loader.getCameras().size());
        }
    }

    /**
     * Checks that the second model can be selected before knowing how many there are.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenSecondModelSelectedFirst_readsIt(@TempDir final Path directory) throws Exception {
        final var file = write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0),
                newScene(SECOND_IMAGE_COUNT, SECOND_POINT_COUNT, 0.0));

        try (var loader = new NVMLoader(file)) {
            loader.setModelIndex(1);

            assertEquals(SECOND_IMAGE_COUNT, loader.getCameras().size());
            assertEquals(2, loader.getModelCount());
        }
    }

    /**
     * Checks that a negative index is rejected.
     */
    @Test
    void setModelIndex_whenNegative_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new NVMLoader().setModelIndex(-1));
    }

    /**
     * Checks that a model that does not exist is a malformed file.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenModelDoesNotExist_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            loader.setModelIndex(1);

            assertThrows(GeometryDataException.class, loader::getCameras);
            assertThrows(GeometryDataException.class, loader::getImageCount);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a file without models is a malformed file, but a valid one.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenFileHasNoModel_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(writeText(directory, "NVM_V3\n\n0\n\n0\n"))) {
            assertEquals(0, loader.getModelCount());
            assertThrows(GeometryDataException.class, loader::getCameras);
        }
    }

    /**
     * Checks the images of a model.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void images_whenCalled_returnsPosesWithoutObservations(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);

        try (var loader = new NVMLoader(write(directory, scene))) {
            final var images = readImages(loader);

            assertEquals(IMAGE_COUNT, images.size());
            for (var i = 0; i < IMAGE_COUNT; i++) {
                final var image = images.get(i);
                assertEquals(i, image.getId());
                assertEquals(i, image.getCameraId());
                assertEquals(scene.names[i], image.getName());
                assertEquals(0, image.getObservationCount());
                assertEquals(scene.quaternions[i][0], image.getRotation().getA(), TOLERANCE);
                assertEquals(scene.quaternions[i][1], image.getRotation().getB(), TOLERANCE);
                assertEquals(scene.quaternions[i][2], image.getRotation().getC(), TOLERANCE);
                assertEquals(scene.quaternions[i][AXES], image.getRotation().getD(), TOLERANCE);
                assertEquals(scene.centers[i][0], image.getCenter().getInhomX(), TOLERANCE);
                assertEquals(scene.centers[i][1], image.getCenter().getInhomY(), TOLERANCE);
                assertEquals(scene.centers[i][2], image.getCenter().getInhomZ(), TOLERANCE);
            }
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that images cannot be read after the last one, and that closing the iterator unlocks the loader.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void images_whenNoMoreImages_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            final var iterator = loader.images();
            while (iterator.hasNext()) {
                iterator.next();
            }

            assertTrue(loader.isLocked());
            assertThrows(GeometryDataException.class, iterator::next);

            iterator.close();

            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the images need a file.
     */
    @Test
    void images_whenNoFile_throwsNotReadyException() {
        assertThrows(NotReadyException.class, () -> new NVMLoader().images());
        assertThrows(NotReadyException.class, () -> new NVMLoader().tracks());
    }

    /**
     * Checks that a malformed camera makes the images fail without leaving the loader locked.
     *
     * @param line   line of the camera.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"a.jpg 500 1 0 0 0 0 0 -5 0", "500 1 0 0 0 0 0 -5 0 0 0", "a.jpg x 1 0 0 0 0 0 -5 0 0",
            "a.jpg 500 0 0 0 0 0 0 -5 0 0", "a.jpg 500 1 0 0 0 0 0 -5 nan 0", "a.jpg nan 1 0 0 0 0 0 -5 0 0",
            "a.jpg 500 1 0 0 0 0 0 -5 0 0 0 0"})
    void images_whenMalformedCamera_throwsGeometryDataException(final String line, @TempDir final Path folder)
            throws Exception {
        final var text = "NVM_V3\n\n1\n" + line + "\n\n0\n\n0\n";

        try (var loader = new NVMLoader(writeText(folder, text))) {
            assertThrows(GeometryDataException.class, () -> readImages(loader));
            assertFalse(loader.isLocked());
            assertThrows(GeometryDataException.class, loader::getCameras);
        }
    }

    /**
     * Checks the tracks of a model: coordinates, colours, observations, no error.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void tracks_whenCalled_returnsCoordinatesColorsAndObservations(@TempDir final Path directory)
            throws Exception {
        final var scene = newSceneWithImages(directory);

        try (var loader = new NVMLoader(write(directory, scene))) {
            final var tracks = readTracks(loader);

            assertEquals(POINT_COUNT, tracks.size());
            for (var p = 0; p < POINT_COUNT; p++) {
                final var track = tracks.get(p);
                assertEquals(p, track.getPointId());
                assertTrue(track.hasCoordinates());
                assertEquals(scene.points[p][0], track.getX(), TOLERANCE);
                assertEquals(scene.points[p][1], track.getY(), TOLERANCE);
                assertEquals(scene.points[p][2], track.getZ(), TOLERANCE);
                assertEquals(scene.colors[p][0], track.getRed());
                assertEquals(scene.colors[p][1], track.getGreen());
                assertEquals(scene.colors[p][2], track.getBlue());
                assertTrue(Double.isNaN(track.getError()));
                for (var k = 0; k < track.getLength(); k++) {
                    assertEquals(k, track.getImageIds()[k]);
                    assertEquals(10 * p + k, track.getPoint2DIndices()[k]);
                }
            }
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that tracks cannot be read after the last one.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenNoMoreTracks_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            final var iterator = loader.tracks();
            while (iterator.hasNext()) {
                iterator.next();
            }

            assertThrows(GeometryDataException.class, iterator::next);

            iterator.close();
        }
    }

    /**
     * Checks that malformed points make the tracks fail.
     *
     * @param point  line of the point.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1 2 3 4 5 6 1 0 0 1", "1 2 3 4 5 6 1 5 0 1 1", "1 2 3 4 5 6 1 -1 0 1 1",
            "1 2 3 4 5 6 1 0 -1 1 1", "1 2 3 4 5 6 1 0 99999999999 1 1", "1 2 3 4 5 6 1 0 0 1 1 7",
            "1 2 3 4 5 6 1000000 0 0 1 1", "1 2 3 4 5 6 -1", "1 2 3 4 5 6 x", "1 2 3 4 5 300 0", "1 2 3 4 5 -1 0",
            "1 2 3 4 5 6 0 0 0 1 1", "1 2 3"})
    void tracks_whenMalformedPoint_throwsGeometryDataException(final String point, @TempDir final Path folder)
            throws Exception {
        final var text = "NVM_V3\n\n1\n" + CAMERA_LINE + "\n\n1\n" + point + "\n\n0\n\n0\n";

        try (var loader = new NVMLoader(writeText(folder, text))) {
            assertThrows(GeometryDataException.class, () -> readTracks(loader));
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a point without measurements is a track of length 0.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenPointHasNoMeasurements_returnsEmptyTrack(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\n\n1\n" + CAMERA_LINE + "\n\n1\n1 2 3 4 5 6 0\n\n0\n\n0\n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            final var tracks = readTracks(loader);

            assertEquals(1, tracks.size());
            assertEquals(0, tracks.getFirst().getLength());
        }
    }

    /**
     * Checks that the tracks fail when the cameras cannot be read.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenCamerasMalformed_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\n\n1\nbroken\n\n1\n1 2 3 4 5 6 0\n\n0\n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            assertThrows(GeometryDataException.class, loader::tracks);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks the points loaded from a model: coordinates, colours and only the track length attribute.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenCalled_returnsPointsWithColorAndTrackLength(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);

        try (var loader = new NVMLoader(write(directory, scene))) {
            final var chunks = readChunks(loader);

            assertEquals(1, chunks.size());
            assertPoints(scene, chunks, new double[AXES]);
            assertFalse(loader.isLocked());
            assertArrayEquals(new double[AXES], loader.getOrigin());
        }
    }

    /**
     * Checks that points are split in chunks of the maximum size and that the bounds are set.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenMaxVerticesInChunk_splitsPointsAndSetsBounds(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);

        try (var loader = new NVMLoader(write(directory, scene), CHUNK_SIZE)) {
            final var chunks = readChunks(loader);

            assertEquals((POINT_COUNT + CHUNK_SIZE - 1) / CHUNK_SIZE, chunks.size());
            assertPoints(scene, chunks, new double[AXES]);
            final var first = chunks.getFirst();
            var minX = Float.MAX_VALUE;
            var maxZ = -Float.MAX_VALUE;
            for (var i = 0; i < CHUNK_SIZE; i++) {
                minX = Math.min(minX, first.getVerticesCoordinatesData()[AXES * i]);
                maxZ = Math.max(maxZ, first.getVerticesCoordinatesData()[AXES * i + 2]);
            }
            assertEquals(minX, first.getMinX());
            assertEquals(maxZ, first.getMaxZ());
        }
    }

    /**
     * Checks that a far origin is subtracted from the points of a load, but not from the tracks.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenFarPoints_subtractsOriginButTracksKeepCoordinates(@TempDir final Path directory)
            throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, FAR_OFFSET);

        try (var loader = new NVMLoader(write(directory, scene))) {
            final var chunks = readChunks(loader);
            final var origin = loader.getOrigin();

            assertEquals(Math.floor(scene.points[0][0]), origin[0], 0.0);
            assertPoints(scene, chunks, origin);
            assertEquals(scene.points[0][0], readTracks(loader).getFirst().getX(), TOLERANCE);
        }
    }

    /**
     * Checks that no origin is subtracted when it is disabled.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenOriginNotSubtracted_keepsCoordinates(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, FAR_OFFSET);

        try (var loader = new NVMLoader(write(directory, scene))) {
            loader.setOriginSubtracted(false);

            assertPoints(scene, readChunks(loader), new double[AXES]);
        }
    }

    /**
     * Checks that a model without points gives an empty iterator and unlocks the loader.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenNoPoints_returnsEmptyIteratorAndUnlocks(@TempDir final Path directory) throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var text = "NVM_V3\n\n1\n" + CAMERA_LINE + "\n\n0\n\n0\n";

        try (var loader = new NVMLoader(writeText(directory, text), listener)) {
            final var iterator = loader.load();

            assertFalse(iterator.hasNext());
            assertFalse(loader.isLocked());
            verify(listener, times(1)).onLoadEnd(loader);
            assertThrows(NotAvailableException.class, iterator::next);
            assertEquals(0, readChunks(loader).size());
        }
    }

    /**
     * Checks that there is nothing to read after the last chunk.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException(@TempDir final Path directory) throws Exception {
        try (var loader = new NVMLoader(write(directory, newScene(IMAGE_COUNT, POINT_COUNT, 0.0)))) {
            final var iterator = loader.load();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks the events notified to the listener.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenListener_notifiesStartProgressAndEnd(@TempDir final Path directory) throws Exception {
        final var listener = mock(GeometryLoaderListener.class);
        final var scene = newScene(IMAGE_COUNT, MANY_POINTS, 0.0);

        try (var loader = new NVMLoader(write(directory, scene), listener, PROGRESS_CHUNK_SIZE)) {
            final var chunks = readChunks(loader);

            assertEquals(MANY_POINTS / PROGRESS_CHUNK_SIZE, chunks.size());
            verify(listener, times(1)).onLoadStart(loader);
            verify(listener, atLeastOnce()).onLoadProgressChange(eq(loader), anyFloat());
            verify(listener, times(1)).onLoadEnd(loader);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a model can be loaded twice.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenCalledTwice_returnsSamePoints(@TempDir final Path directory) throws Exception {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);

        try (var loader = new NVMLoader(write(directory, scene))) {
            assertPoints(scene, readChunks(loader), new double[AXES]);
            assertPoints(scene, readChunks(loader), new double[AXES]);
        }
    }

    /**
     * Checks that loading fails when the file ends before the last point, and that the loader is unlocked.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenTruncated_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\n\n1\n" + CAMERA_LINE + "\n\n2\n1.5 2.5 3.5 10 20 30 0      \n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            final var iterator = loader.load();

            assertTrue(iterator.hasNext());
            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(iterator.hasNext());
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that loading fails when the number of points cannot fit in the file.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenCountTooLarge_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\n\n1\n" + CAMERA_LINE + "\n\n1000000\n1 2 3 4 5 6 0\n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that malformed points make the loading fail.
     *
     * @param point  line of the point.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1 2 3 4 5 6", "1 2 x 4 5 6 0", "1 2 3 4 5 300 0", "1 2 3 4 5 6 -1", "1 2 3 4 5 6 q"})
    void load_whenMalformedPoint_throwsGeometryDataException(final String point, @TempDir final Path folder)
            throws Exception {
        final var text = "NVM_V3\n\n1\n" + CAMERA_LINE + "\n\n1\n" + point + "\n\n0\n\n0\n";

        try (var loader = new NVMLoader(writeText(folder, text))) {
            final var iterator = loader.load();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that cameras fewer than the count make the load fail.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void load_whenCamerasTruncated_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\n\n2\n" + CAMERA_LINE + "\n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
            assertThrows(GeometryDataException.class, loader::getPointCount);
        }
    }

    /**
     * Checks that a header with a line break style other than LF and blank lines is accepted.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenWindowsLineBreaksAndBlankLines_readsThem(@TempDir final Path directory) throws Exception {
        final var text = "NVM_V3\r\n\r\n\r\n1\r\n\r\n" + CAMERA_LINE + "\r\n\r\n1\r\n1 2 3 4 5 6 0\r\n\r\n0\r\n";

        try (var loader = new NVMLoader(writeText(directory, text))) {
            assertEquals(1, loader.getCameras().size());
            assertEquals(1, loader.getPointCount());
            assertEquals(1, loader.getModelCount());
        }
    }

    /**
     * Creates a scene with random geometry.
     *
     * @param imageCount number of images.
     * @param pointCount number of points.
     * @param offset     offset added to the X coordinates of points and cameras.
     * @return scene, without images.
     */
    private static Scene newScene(final int imageCount, final int pointCount, final double offset) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var scene = new Scene();
        scene.names = new String[imageCount];
        scene.focals = new double[imageCount];
        scene.radials = new double[imageCount];
        scene.quaternions = new double[imageCount][];
        scene.centers = new double[imageCount][];
        scene.widths = new int[imageCount];
        scene.heights = new int[imageCount];
        for (var i = 0; i < imageCount; i++) {
            scene.names[i] = "img" + i + ".png";
            scene.focals[i] = randomizer.nextDouble(MIN_FOCAL, MAX_FOCAL);
            // the first camera has no distortion
            scene.radials[i] = i == 0 ? 0.0 : randomizer.nextDouble(-MAX_RADIAL, MAX_RADIAL);
            final var x = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var y = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var z = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var norm = Math.sqrt(1.0 + x * x + y * y + z * z);
            scene.quaternions[i] = new double[]{1.0 / norm, x / norm, y / norm, z / norm};
            scene.centers[i] = new double[]{offset + randomizer.nextDouble(-MAX_SHIFT, MAX_SHIFT),
                    randomizer.nextDouble(-MAX_SHIFT, MAX_SHIFT), -DEPTH + randomizer.nextDouble(-MAX_SHIFT, 0.0)};
        }
        scene.points = new double[pointCount][];
        scene.colors = new int[pointCount][];
        for (var p = 0; p < pointCount; p++) {
            scene.points[p] = new double[]{offset + randomizer.nextDouble(-MAX_POINT, MAX_POINT),
                    randomizer.nextDouble(-MAX_POINT, MAX_POINT), randomizer.nextDouble(-MAX_POINT, MAX_POINT)};
            scene.colors[p] = new int[]{randomizer.nextInt(0, MAX_COLOR + 1), randomizer.nextInt(0, MAX_COLOR + 1),
                    randomizer.nextInt(0, MAX_COLOR + 1)};
        }
        return scene;
    }

    /**
     * Creates a scene whose images are written next to the model.
     *
     * @param directory directory of the model.
     * @return scene with image sizes.
     * @throws IOException if an image cannot be written.
     */
    private static Scene newSceneWithImages(final Path directory) throws IOException {
        final var scene = newScene(IMAGE_COUNT, POINT_COUNT, 0.0);
        writeImages(directory, scene);
        return scene;
    }

    /**
     * Writes a PNG image for each image of a scene, each one with a different size.
     *
     * @param directory directory of the images.
     * @param scene     scene.
     * @throws IOException if an image cannot be written.
     */
    private static void writeImages(final Path directory, final Scene scene) throws IOException {
        for (var i = 0; i < scene.names.length; i++) {
            scene.widths[i] = WIDTH + 2 * i;
            scene.heights[i] = HEIGHT + 4 * i;
            final var image = new BufferedImage(scene.widths[i], scene.heights[i], BufferedImage.TYPE_INT_RGB);
            assertTrue(ImageIO.write(image, "png", directory.resolve(scene.names[i]).toFile()));
        }
    }

    /**
     * Writes a model file.
     *
     * @param directory directory of the model.
     * @param scenes    models of the file.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private static File write(final Path directory, final Scene... scenes) throws IOException {
        final var builder = new StringBuilder(scenes[0].header());
        for (final var scene : scenes) {
            builder.append(scene.body()).append('\n');
        }
        builder.append("0\n\n0\n\n#the last part of the file\n0\n");
        return writeText(directory, builder.toString());
    }

    /**
     * Writes the text of a model file.
     *
     * @param directory directory of the model.
     * @param text      text of the file.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private static File writeText(final Path directory, final String text) throws IOException {
        final var file = directory.resolve(MODEL_NAME);
        Files.writeString(file, text, StandardCharsets.UTF_8);
        return file.toFile();
    }

    /**
     * Reads every chunk of a loader.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> readChunks(final NVMLoader loader) throws Exception {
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
    private static List<SfMImage> readImages(final NVMLoader loader) throws Exception {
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
    private static List<SfMTrack> readTracks(final NVMLoader loader) throws Exception {
        final var tracks = new ArrayList<SfMTrack>();
        try (var iterator = loader.tracks()) {
            while (iterator.hasNext()) {
                tracks.add(iterator.next());
            }
        }
        return tracks;
    }

    /**
     * Checks that every observation of the tracks reprojects its point and that the images and cameras are the ones
     * of the scene.
     *
     * @param loader loader of the scene.
     * @param scene  scene.
     * @param sized  true when the sizes of the images are known, so that the pixels have their origin at the corner.
     * @throws Exception if reading fails.
     */
    private static void assertReprojection(final NVMLoader loader, final Scene scene, final boolean sized)
            throws Exception {
        final var images = readImages(loader);
        final var tracks = readTracks(loader);
        assertEquals(scene.points.length, tracks.size());
        var checked = 0;
        for (var p = 0; p < tracks.size(); p++) {
            final var track = tracks.get(p);
            assertEquals(scene.trackLength(p), track.getLength());
            for (var k = 0; k < track.getLength(); k++) {
                final var image = (int) track.getImageIds()[k];
                final var camera = loader.getCamera(image);
                final var cx = camera.getIntrinsics().getHorizontalPrincipalPoint();
                final var cy = camera.getIntrinsics().getVerticalPrincipalPoint();
                final var fx = camera.getIntrinsics().getHorizontalFocalLength();
                final var fy = camera.getIntrinsics().getVerticalFocalLength();
                final var expectedX = scene.measure(image, p)[0] + (sized ? scene.size(image)[0] / 2.0 : 0.0);
                final var expectedY = scene.measure(image, p)[1] + (sized ? scene.size(image)[1] / 2.0 : 0.0);
                assertEquals(expectedX, track.getObservationX()[k], PIXEL_TOLERANCE);
                assertEquals(expectedY, track.getObservationY()[k], PIXEL_TOLERANCE);
                if (sized || scene.fixed == null) {
                    final var normalised = new InhomogeneousPoint2D((track.getObservationX()[k] - cx) / fx,
                            (track.getObservationY()[k] - cy) / fy);
                    final var undistorted = new InhomogeneousPoint2D();
                    if (camera.getDistortion() != null) {
                        camera.getDistortion().undistort(normalised, undistorted);
                    } else {
                        undistorted.setInhomogeneousCoordinates(normalised.getInhomX(), normalised.getInhomY());
                    }
                    final var inCamera = scene.inCamera(image, p);
                    assertEquals(inCamera[0] / inCamera[2], undistorted.getInhomX(), NORMALISED_TOLERANCE);
                    assertEquals(inCamera[1] / inCamera[2], undistorted.getInhomY(), NORMALISED_TOLERANCE);
                    checked++;
                }
                if (camera.getDistortion() == null) {
                    final var pinhole = images.get(image).toPinholeCamera(camera);
                    final var projected = new InhomogeneousPoint2D();
                    pinhole.project(new InhomogeneousPoint3D(scene.points[p][0], scene.points[p][1],
                            scene.points[p][2]), projected);
                    if (sized || scene.fixed == null) {
                        assertEquals(track.getObservationX()[k], projected.getInhomX(), PIXEL_TOLERANCE);
                        assertEquals(track.getObservationY()[k], projected.getInhomY(), PIXEL_TOLERANCE);
                    }
                }
            }
        }
        assertTrue(checked > 0 || !sized && scene.fixed != null);
    }

    /**
     * Checks that two instances of a camera are the same one.
     *
     * @param expected expected camera.
     * @param actual   actual camera.
     */
    private static void assertSameCamera(final SfMCamera expected, final SfMCamera actual) {
        assertEquals(expected.getId(), actual.getId());
        assertNotNull(actual);
    }

    /**
     * Checks the points of the chunks against the scene.
     *
     * @param scene  scene.
     * @param chunks chunks loaded.
     * @param origin origin subtracted from the coordinates.
     */
    private static void assertPoints(final Scene scene, final List<DataChunk> chunks, final double[] origin) {
        var index = 0;
        for (final var chunk : chunks) {
            assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
            final var coordinates = chunk.getVerticesCoordinatesData();
            final var colors = chunk.getColorData();
            assertEquals(AXES, chunk.getColorComponents());
            assertEquals(1, chunk.getVertexAttributes().size());
            final var lengths = chunk.getVertexAttribute(SfMLoader.TRACK_LENGTH_ATTRIBUTE);
            assertNotNull(lengths);
            assertNull(chunk.getVertexAttribute(SfMLoader.ERROR_ATTRIBUTE));
            for (var i = 0; i < coordinates.length / AXES; i++, index++) {
                for (var k = 0; k < AXES; k++) {
                    assertEquals(scene.points[index][k] - origin[k], coordinates[AXES * i + k], FLOAT_TOLERANCE);
                    assertEquals(scene.colors[index][k], colors[AXES * i + k]);
                }
                assertEquals(scene.trackLength(index), lengths.getValues()[i]);
            }
        }
        assertEquals(scene.points.length, index);
    }

    /**
     * Geometry of a model: cameras, points and the observations of each point.
     */
    private static final class Scene {

        /**
         * Names of the images.
         */
        private String[] names;

        /**
         * Focal lengths.
         */
        private double[] focals;

        /**
         * Radial distortions.
         */
        private double[] radials;

        /**
         * Rotations (w, x, y, z).
         */
        private double[][] quaternions;

        /**
         * Camera centers.
         */
        private double[][] centers;

        /**
         * Points.
         */
        private double[][] points;

        /**
         * Colours of the points.
         */
        private int[][] colors;

        /**
         * Fixed intrinsic parameters (fx, fy, cx and cy), null when there are none.
         */
        private double[] fixed;

        /**
         * Width of each image, 0 when its image is not written.
         */
        private int[] widths;

        /**
         * Height of each image, 0 when its image is not written.
         */
        private int[] heights;

        /**
         * Gets the images that observe a point.
         *
         * @param point index of the point.
         * @return number of observations, the images being the first ones.
         */
        private int trackLength(final int point) {
            return 1 + point % names.length;
        }

        /**
         * Gets the focal lengths of an image.
         *
         * @param image index of the image.
         * @return horizontal and vertical focal lengths.
         */
        private double[] focalsOf(final int image) {
            return fixed != null ? new double[]{fixed[0], fixed[1]} : new double[]{focals[image], focals[image]};
        }

        /**
         * Gets the point in camera coordinates.
         *
         * @param image index of the image.
         * @param point index of the point.
         * @return coordinates of the point in the camera.
         */
        private double[] inCamera(final int image, final int point) {
            final var q = quaternions[image];
            final var p = points[point];
            final var c = centers[image];
            final var v = new double[]{p[0] - c[0], p[1] - c[1], p[2] - c[2]};
            final var w = q[0];
            final var x = q[1];
            final var y = q[2];
            final var z = q[AXES];
            return new double[]{
                    (1 - 2 * (y * y + z * z)) * v[0] + 2 * (x * y - z * w) * v[1] + 2 * (x * z + y * w) * v[2],
                    2 * (x * y + z * w) * v[0] + (1 - 2 * (x * x + z * z)) * v[1] + 2 * (y * z - x * w) * v[2],
                    2 * (x * z - y * w) * v[0] + 2 * (y * z + x * w) * v[1] + (1 - 2 * (x * x + y * y)) * v[2]};
        }

        /**
         * Gets the measurement of a point in an image, relative to the center of the image.
         *
         * @param image index of the image.
         * @param point index of the point.
         * @return x and y of the measurement.
         */
        private double[] measure(final int image, final int point) {
            final var c = inCamera(image, point);
            final var nx = c[0] / c[2];
            final var ny = c[1] / c[2];
            final var r = radials[image];
            var dx = nx;
            var dy = ny;
            for (var i = 0; i < INVERSION_ITERATIONS; i++) {
                final var factor = 1.0 + r * (dx * dx + dy * dy);
                dx = nx / factor;
                dy = ny / factor;
            }
            final var f = focalsOf(image);
            return new double[]{f[0] * dx, f[1] * dy};
        }

        /**
         * Gets the text of the camera lines and the points of the model.
         *
         * @return text of the model.
         */
        private String body() {
            final var builder = new StringBuilder();
            builder.append(names.length).append('\n');
            for (var i = 0; i < names.length; i++) {
                final var q = quaternions[i];
                final var c = centers[i];
                builder.append(names[i]).append(' ').append(focalsOf(i)[0]);
                for (final var value : q) {
                    builder.append(' ').append(value);
                }
                for (final var value : c) {
                    builder.append(' ').append(value);
                }
                builder.append(' ').append(radials[i]).append(" 0\n");
            }
            builder.append('\n').append(points.length).append('\n');
            for (var p = 0; p < points.length; p++) {
                for (final var value : points[p]) {
                    builder.append(value).append(' ');
                }
                for (final var value : colors[p]) {
                    builder.append(value).append(' ');
                }
                builder.append(trackLength(p));
                for (var i = 0; i < trackLength(p); i++) {
                    final var m = measure(i, p);
                    builder.append(' ').append(i).append(' ').append(10 * p + i).append(' ').append(m[0])
                            .append(' ').append(m[1]);
                }
                builder.append('\n');
            }
            return builder.toString();
        }

        /**
         * Gets the header of the file.
         *
         * @return first line of the file.
         */
        private String header() {
            return fixed == null ? "NVM_V3\n\n" : "NVM_V3 FixedK " + fixed[0] + " " + fixed[2] + " " + fixed[1]
                    + " " + fixed[AXES] + "\n\n";
        }

        /**
         * Gets the image size that the loader must find for an image.
         *
         * @param image index of the image.
         * @return width and height, zeros when unknown.
         */
        private int[] size(final int image) {
            return new int[]{widths[image], heights[image]};
        }
    }
}
