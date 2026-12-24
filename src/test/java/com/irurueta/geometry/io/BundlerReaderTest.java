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
import com.irurueta.geometry.distortion.RadialDistortion;
import com.irurueta.statistics.UniformRandomizer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileNotFoundException;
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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyFloat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * Tests for {@link BundlerReader}. The files are written by the tests themselves from scenes with a known geometry,
 * using the definition of Bundler (camera looking along -z, y up, {@code p = -P / P.z}), so that the observations
 * can be reprojected.
 */
class BundlerReaderTest {

    /**
     * Seed of the random generators.
     */
    private static final long SEED = 55L;

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Number of cameras of the main scene.
     */
    private static final int CAMERA_COUNT = 4;

    /**
     * Number of points of the main scene.
     */
    private static final int POINT_COUNT = 9;

    /**
     * Number of points of a scene that does not fit in a chunk.
     */
    private static final int MANY_POINTS = 20000;

    /**
     * Maximum number of points in a chunk of the tests that split them.
     */
    private static final int CHUNK_SIZE = 4;

    /**
     * Maximum number of points in a chunk of the progress test.
     */
    private static final int PROGRESS_CHUNK_SIZE = 5000;

    /**
     * Width of the first image.
     */
    private static final int WIDTH = 64;

    /**
     * Height of the first image.
     */
    private static final int HEIGHT = 48;

    /**
     * Absolute value of the focal length of the camera with a negative focal length.
     */
    private static final double CAMERA_FOCAL = 500.0;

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
     * Name of the file of the model.
     */
    private static final String MODEL_NAME = "bundle.out";

    /**
     * First line of a file.
     */
    private static final String HEADER = "# Bundle file v0.3\n";

    /**
     * Lines of a registered camera, with the identity as rotation.
     */
    private static final String CAMERA = "500 0 0\n1 0 0\n0 1 0\n0 0 1\n0 0 -5\n";

    /**
     * Lines of a camera that was not registered.
     */
    private static final String UNREGISTERED = "0 0 0\n0 0 0\n0 0 0\n0 0 0\n0 0 0\n";

    /**
     * Lines of a point seen by the camera 0.
     */
    private static final String POINT = "1 2 3\n10 20 30\n1 0 7 1.5 2.5\n";

    /**
     * Number of registered cameras of the scene with unregistered ones.
     */
    private static final int REGISTERED_COUNT = 3;

    /**
     * Index of the last camera of the scene with unregistered ones.
     */
    private static final int LAST_CAMERA = 4;

    /**
     * Period of the cameras that do not see a point.
     */
    private static final int BLIND_PERIOD = 3;

    /**
     * Identifier that no camera has.
     */
    private static final long MISSING_ID = 99L;

    /**
     * Checks that the constructor without arguments leaves the loader without file.
     */
    @Test
    void constructor_whenNoArguments_hasNoFile() {
        final var reader = new BundlerReader();

        assertFalse(reader.isReady());
        assertFalse(reader.hasFile());
        assertTrue(reader.isImageSizeRead());
        assertNull(reader.getImageListFile());
    }

    /**
     * Checks that the constructor with the maximum number of points keeps it.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() {
        final var reader = new BundlerReader(CHUNK_SIZE);

        assertEquals(CHUNK_SIZE, reader.getMaxVerticesInChunk());
    }

    /**
     * Checks that an invalid maximum number of points is rejected.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new BundlerReader(0));
        assertThrows(IllegalArgumentException.class,
                () -> new BundlerReader(mock(GeometryReaderListener.class), 0));
    }

    /**
     * Checks that the constructor with a listener keeps it.
     */
    @Test
    void constructor_whenListener_setsIt() {
        final var listener = mock(GeometryReaderListener.class);

        final var reader = new BundlerReader(listener);
        final var withChunk = new BundlerReader(listener, CHUNK_SIZE);

        assertSame(listener, reader.getListener());
        assertSame(listener, withChunk.getListener());
        assertEquals(CHUNK_SIZE, withChunk.getMaxVerticesInChunk());
    }

    /**
     * Checks that constructors with a file make the loader ready.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void constructor_whenFile_isReady(@TempDir final Path directory) throws Exception {
        final var file = write(directory, newScene());
        final var listener = mock(GeometryReaderListener.class);

        try (var plain = new BundlerReader(file);
             var chunked = new BundlerReader(file, CHUNK_SIZE);
             var listened = new BundlerReader(file, listener);
             var both = new BundlerReader(file, listener, CHUNK_SIZE)) {
            assertTrue(plain.isReady());
            assertEquals(CHUNK_SIZE, chunked.getMaxVerticesInChunk());
            assertSame(listener, listened.getListener());
            assertEquals(CHUNK_SIZE, both.getMaxVerticesInChunk());
            assertSame(listener, both.getListener());
        }
    }

    /**
     * Checks that a file that does not exist is rejected.
     *
     * @param directory temporary directory.
     */
    @Test
    void constructor_whenMissingFile_throwsIOException(@TempDir final Path directory) {
        final var missing = directory.resolve("missing.out").toFile();

        assertThrows(IOException.class, () -> new BundlerReader(missing));
    }

    /**
     * Checks the format and the capabilities of the loader.
     */
    @Test
    void getGeometryFormat_whenCalled_returnsBundler() {
        final var reader = new BundlerReader();

        assertEquals(GeometryFormat.BUNDLER, reader.getGeometryFormat());
        assertFalse(reader.hasImageObservations());
        assertTrue(reader.hasTracks());
    }

    /**
     * Checks that a valid file is accepted.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenValidFile_returnsTrue(@TempDir final Path directory) throws Exception {
        try (var reader = new BundlerReader(write(directory, newScene()))) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that a file with only the header and no records is accepted.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenNoCamerasNorPoints_returnsTrue(@TempDir final Path directory) throws Exception {
        try (var reader = new BundlerReader(writeText(directory, text(0, 0, "")))) {
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Checks that files that are not Bundler files are rejected.
     *
     * @param text   text of the file.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"", "\n\n", "# Bundle file v0.2\n0 0\n", "NVM_V3\n0 0\n", "# Bundle file v0.3\n",
            "# Bundle file v0.3\n1\n", "# Bundle file v0.3\n1 2 3\n", "# Bundle file v0.3\nx 1\n",
            "# Bundle file v0.3\n-1 0\n", "# Bundle file v0.3\n0 -1\n", "# Bundle file v0.3\n100 0\n",
            "# Bundle file v0.3\n0 100\n", "# Bundle file v0.3\n3 3\n"})
    void isValidFile_whenNotBundler_returnsFalse(final String text, @TempDir final Path folder) throws Exception {
        try (var reader = new BundlerReader(writeText(folder, text))) {
            assertFalse(reader.isValidFile());
        }
    }

    /**
     * Checks that a loader without file cannot validate.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var reader = new BundlerReader();

        assertThrows(IOException.class, reader::isValidFile);
    }

    /**
     * Checks that a loader that is loading cannot validate.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void isValidFile_whenLocked_throwsLockedException(@TempDir final Path directory) throws Exception {
        try (var reader = new BundlerReader(write(directory, newScene()), CHUNK_SIZE)) {
            reader.read();

            assertThrows(LockedException.class, reader::isValidFile);
        }
    }

    /**
     * Checks the cameras of a model whose images are found: size, principal point, focal length and distortion, and
     * that observations and images reproject exactly.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenImagesAreFound_haveSizeAndReprojectExactly(@TempDir final Path directory) throws Exception {
        final var scene = newScene();
        writeImages(directory, scene);

        try (var reader = new BundlerReader(write(directory, scene))) {
            final var cameras = reader.getCameras();

            assertEquals(CAMERA_COUNT, cameras.size());
            for (var i = 0; i < CAMERA_COUNT; i++) {
                final var camera = cameras.get(i);
                assertEquals(i, camera.getId());
                assertEquals(BundlerReader.MODEL_NAME, camera.getModelName());
                assertEquals(scene.widths[i], camera.getWidth());
                assertEquals(scene.heights[i], camera.getHeight());
                assertEquals(scene.focals[i], camera.getIntrinsics().getHorizontalFocalLength(), 0.0);
                assertEquals(scene.focals[i], camera.getIntrinsics().getVerticalFocalLength(), 0.0);
                assertEquals(scene.widths[i] / 2.0, camera.getIntrinsics().getHorizontalPrincipalPoint(), 0.0);
                assertEquals(scene.heights[i] / 2.0, camera.getIntrinsics().getVerticalPrincipalPoint(), 0.0);
                assertArrayEquals(new double[]{scene.focals[i], scene.k1[i], scene.k2[i]},
                        camera.getRawParameters());
                assertTrue(camera.isRepresentable());
                if (i == 0) {
                    assertNull(camera.getDistortion());
                } else {
                    assertInstanceOf(RadialDistortion.class, camera.getDistortion());
                    final var parameters = ((RadialDistortion) camera.getDistortion()).getKParams();
                    assertEquals(scene.k1[i], parameters[0], 0.0);
                    assertEquals(scene.k2[i], parameters[1], 0.0);
                }
            }
            assertSame(cameras.get(1), reader.getCamera(1));
            assertNull(reader.getCamera(MISSING_ID));
            assertReprojection(reader, scene, true);
        }
    }

    /**
     * Checks that a model without images next to it has cameras with no size and centred observations, and that
     * images are named by the index without a list.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenNoImagesNorList_haveNoSizeAndImagesAreNamedByIndex(@TempDir final Path directory)
            throws Exception {
        final var scene = newScene();

        try (var reader = new BundlerReader(write(directory, scene))) {
            for (final var camera : reader.getCameras()) {
                assertEquals(0, camera.getWidth());
                assertEquals(0, camera.getHeight());
                assertEquals(0.0, camera.getIntrinsics().getHorizontalPrincipalPoint(), 0.0);
                assertEquals(0.0, camera.getIntrinsics().getVerticalPrincipalPoint(), 0.0);
            }
            final var images = readImages(reader);
            for (var i = 0; i < CAMERA_COUNT; i++) {
                assertEquals("image_" + i, images.get(i).getName());
            }
            assertReprojection(reader, scene, false);
        }
    }

    /**
     * Checks that the list found next to the model names the images, whatever fields it has after the name.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void images_whenListIsNextToTheModel_areNamedByIt(@TempDir final Path directory) throws Exception {
        final var scene = newScene();
        writeImages(directory, scene);

        try (var reader = new BundlerReader(write(directory, scene))) {
            final var images = readImages(reader);

            assertEquals(CAMERA_COUNT, images.size());
            for (var i = 0; i < CAMERA_COUNT; i++) {
                final var image = images.get(i);
                assertEquals("./" + scene.names[i], image.getName());
                assertEquals(i, image.getId());
                assertEquals(i, image.getCameraId());
                assertEquals(0, image.getObservationCount());
                for (var axis = 0; axis < AXES; axis++) {
                    assertEquals(scene.centers[i][axis], new double[]{image.getCenter().getInhomX(),
                            image.getCenter().getInhomY(), image.getCenter().getInhomZ()}[axis], TOLERANCE);
                }
            }
        }
    }

    /**
     * Checks that a list with fewer lines than cameras names the other images by their index.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void images_whenListIsShorter_namesTheRestByIndex(@TempDir final Path directory) throws Exception {
        final var scene = newScene();
        Files.writeString(directory.resolve(BundlerReader.IMAGE_LIST_NAME), "\nfirst.jpg 0 1\n\nsecond.jpg\n");

        try (var reader = new BundlerReader(write(directory, scene))) {
            final var images = readImages(reader);

            assertEquals("first.jpg", images.get(0).getName());
            assertEquals("second.jpg", images.get(1).getName());
            assertEquals("image_2", images.get(2).getName());
            assertEquals("image_3", images.get(CAMERA_COUNT - 1).getName());
        }
    }

    /**
     * Checks that the image list file set overrides the list next to the model, and that null restores it.
     *
     * @param directory temporary directory.
     * @param other     another temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void setImageListFile_whenSet_overridesTheListNextToTheModel(@TempDir final Path directory,
                                                                  @TempDir final Path other) throws Exception {
        final var scene = newScene();
        writeImages(directory, scene);
        final var list = other.resolve("names.txt");
        Files.writeString(list, "x.jpg\ny.jpg\nz.jpg\nw.jpg\n");

        try (var reader = new BundlerReader(write(directory, scene))) {
            reader.getCameras();
            reader.setImageListFile(list.toFile());

            assertEquals(list.toFile(), reader.getImageListFile());
            assertEquals("x.jpg", readImages(reader).getFirst().getName());
            // the images are not next to the list, so sizes are not known
            assertEquals(0, reader.getCameras().getFirst().getWidth());

            reader.setImageListFile(null);

            assertNull(reader.getImageListFile());
            assertEquals("./" + scene.names[0], readImages(reader).getFirst().getName());
            assertEquals(scene.widths[0], reader.getCameras().getFirst().getWidth());
        }
    }

    /**
     * Checks that an image list file that does not exist is rejected.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void setImageListFile_whenMissing_throwsFileNotFoundException(@TempDir final Path directory) throws Exception {
        try (var reader = new BundlerReader(write(directory, newScene()))) {
            final var missing = directory.resolve("missing.txt").toFile();

            assertThrows(FileNotFoundException.class, () -> reader.setImageListFile(missing));
            assertNull(reader.getImageListFile());
        }
    }

    /**
     * Checks that the image list file cannot be set while loading, and that it can be set without a file.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void setImageListFile_whenLocked_throwsLockedException(@TempDir final Path directory) throws Exception {
        final var list = Files.writeString(directory.resolve("names.txt"), "a.jpg\n").toFile();

        new BundlerReader().setImageListFile(list);
        try (var reader = new BundlerReader(write(directory, newScene()), CHUNK_SIZE)) {
            reader.read();

            assertThrows(LockedException.class, () -> reader.setImageListFile(list));
        }
    }

    /**
     * Checks that a list is kept when another model is set.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void setFile_whenAnotherFile_keepsTheListAndReadsAgain(@TempDir final Path directory) throws Exception {
        final var list = Files.writeString(directory.resolve("names.txt"), "a.jpg\nb.jpg\n").toFile();
        final var first = directory.resolve("first");
        final var second = directory.resolve("second");
        Files.createDirectories(first);
        Files.createDirectories(second);
        final var firstFile = write(first, newScene(POINT_COUNT, 0.0, true, true));
        final var secondFile = write(second, newScene(1, 0.0, true));

        try (var reader = new BundlerReader(firstFile)) {
            reader.setImageListFile(list);

            assertEquals(2, reader.getImageCount());
            assertEquals(POINT_COUNT, reader.getPointCount());
            reader.setFile(secondFile);
            assertEquals(1, reader.getImageCount());
            assertEquals(1, reader.getPointCount());
            assertEquals(1, reader.getCameras().size());
            assertEquals("a.jpg", readImages(reader).getFirst().getName());
        }
    }

    /**
     * Checks that the image list next to the model, and the one set explicitly, are files read by the loader that a
     * writer must not write over, and that other files are not.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void readsFile_whenImageList_returnsTrueOnlyForThatFile(@TempDir final Path directory) throws Exception {
        final var list = directory.resolve(BundlerReader.IMAGE_LIST_NAME);
        Files.writeString(list, "a.jpg\n");
        final var other = directory.resolve("other.txt");
        Files.writeString(other, "x");
        final var reader = new BundlerReader();
        assertFalse(reader.readsFile(list.toFile()));

        reader.setFile(writeText(directory, text(1, 1, CAMERA + POINT)));

        assertTrue(reader.readsFile(list.toFile()));
        assertFalse(reader.readsFile(other.toFile()));

        reader.setImageListFile(other.toFile());

        assertTrue(reader.readsFile(other.toFile()));
        assertFalse(reader.readsFile(list.toFile()));
    }

    /**
     * Checks that an image that cannot be decoded gives a camera without size.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenImageIsNotAnImage_hasNoSize(@TempDir final Path directory) throws Exception {
        Files.writeString(directory.resolve("a.jpg"), "not an image");
        Files.writeString(directory.resolve(BundlerReader.IMAGE_LIST_NAME), "a.jpg\n");

        try (var reader = new BundlerReader(writeText(directory, text(1, 1, CAMERA + POINT)))) {
            assertEquals(0, reader.getCameras().getFirst().getWidth());
        }
    }

    /**
     * Checks that the size of the images is not read when it is disabled, and that the option cannot change while
     * loading.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void setImageSizeRead_whenDisabled_camerasHaveNoSizeAndObservationsAreCentred(@TempDir final Path directory)
            throws Exception {
        final var scene = newScene();
        writeImages(directory, scene);

        try (var reader = new BundlerReader(write(directory, scene))) {
            assertEquals(scene.widths[0], reader.getCameras().getFirst().getWidth());

            reader.setImageSizeRead(true);
            reader.setImageSizeRead(false);

            assertFalse(reader.isImageSizeRead());
            assertEquals(0, reader.getCameras().getFirst().getWidth());
            assertReprojection(reader, scene, false);
            reader.read();
            assertThrows(LockedException.class, () -> reader.setImageSizeRead(true));
        }
    }

    /**
     * Checks that the option can be set without a file.
     *
     * @throws Exception if the option cannot be set.
     */
    @Test
    void setImageSizeRead_whenNoFile_setsIt() throws Exception {
        final var reader = new BundlerReader();

        reader.setImageSizeRead(false);

        assertFalse(reader.isImageSizeRead());
    }

    /**
     * Checks that cameras that were not registered are left out of cameras and images, that identifiers keep the
     * index of the file and that the observations reproject exactly.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void getCameras_whenCamerasAreNotRegistered_leavesThemOut(@TempDir final Path directory) throws Exception {
        final var scene = newScene(POINT_COUNT, 0.0, false, true, false, true, true);
        writeImages(directory, scene);

        try (var reader = new BundlerReader(write(directory, scene))) {
            assertEquals(REGISTERED_COUNT, reader.getImageCount());
            assertEquals(POINT_COUNT, reader.getPointCount());
            final var cameras = reader.getCameras();
            assertEquals(REGISTERED_COUNT, cameras.size());
            assertEquals(1, cameras.get(0).getId());
            assertEquals(REGISTERED_COUNT, cameras.get(1).getId());
            assertEquals(LAST_CAMERA, cameras.get(2).getId());
            assertNull(reader.getCamera(0));
            final var images = readImages(reader);
            assertEquals(REGISTERED_COUNT, images.size());
            assertEquals(1, images.get(0).getId());
            assertEquals(REGISTERED_COUNT, images.get(1).getCameraId());
            assertEquals("./" + scene.names[LAST_CAMERA], images.get(2).getName());
            assertReprojection(reader, scene, true);
        }
    }

    /**
     * Checks that a point that sees a camera that was not registered is malformed.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenViewOfUnregisteredCamera_throwsGeometryDataException(@TempDir final Path directory)
            throws Exception {
        final var body = UNREGISTERED + CAMERA + POINT;
        final var text = text(2, 1, body);

        try (var reader = new BundlerReader(writeText(directory, text))) {
            final var iterator = reader.tracks();

            assertThrows(GeometryDataException.class, iterator::next);
            iterator.close();
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a camera with a negative focal length, which mirrors the image, is read as a positive focal length
     * and a camera turned around its optical axis that reprojects the points exactly.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenFocalLengthIsNegative_reprojectsExactly(@TempDir final Path directory) throws Exception {
        final var body = "-500 0 0\n1 0 0\n0 1 0\n0 0 1\n0 0 -5\n1 2 3\n10 20 30\n1 0 7 -250 -500\n";

        try (var reader = new BundlerReader(writeText(directory, text(1, 1, body)))) {
            final var camera = reader.getCameras().getFirst();
            final var image = readImages(reader).getFirst();
            final var track = readTracks(reader).getFirst();
            final var projected = new InhomogeneousPoint2D();
            image.toPinholeCamera(camera).project(new InhomogeneousPoint3D(1.0, 2.0, 3.0), projected);

            assertEquals(CAMERA_FOCAL, camera.getIntrinsics().getHorizontalFocalLength(), TOLERANCE);
            assertEquals(track.getObservationX()[0], projected.getInhomX(), PIXEL_TOLERANCE);
            assertEquals(track.getObservationY()[0], projected.getInhomY(), PIXEL_TOLERANCE);
        }
    }

    /**
     * Checks that a loader without file is not ready.
     */
    @Test
    void getCameras_whenNoFile_throwsNotReadyException() {
        final var reader = new BundlerReader();

        assertThrows(NotReadyException.class, reader::getCameras);
        assertThrows(NotReadyException.class, reader::getImageCount);
        assertThrows(NotReadyException.class, reader::getPointCount);
        assertThrows(NotReadyException.class, reader::images);
        assertThrows(NotReadyException.class, reader::tracks);
    }

    /**
     * Checks the counts of the file and that they cannot be read while loading.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getImageCount_whenCalled_returnsCountsAndLocksWhileReading(@TempDir final Path directory)
            throws Exception {
        try (var reader = new BundlerReader(write(directory, newScene()), CHUNK_SIZE)) {
            assertEquals(CAMERA_COUNT, reader.getImageCount());
            assertEquals(POINT_COUNT, reader.getPointCount());

            reader.read();

            assertThrows(LockedException.class, reader::getImageCount);
            assertThrows(LockedException.class, reader::getPointCount);
        }
    }

    /**
     * Checks the poses of the images against the scene and that there is nothing after the last image.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void images_whenNoMoreImages_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var reader = new BundlerReader(write(directory, newScene(1, 0.0, true)))) {
            try (var iterator = reader.images()) {
                assertTrue(reader.isLocked());
                assertTrue(iterator.hasNext());
                assertNotNull(iterator.next());
                assertFalse(iterator.hasNext());
                assertThrows(GeometryDataException.class, iterator::next);
            }
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that malformed cameras make the images fail and unlock the loader.
     *
     * @param camera lines of the camera.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"500 0\n1 0 0\n0 1 0\n0 0 1\n0 0 -5\n", "x 0 0\n1 0 0\n0 1 0\n0 0 1\n0 0 -5\n",
            "500 0 0\n1 0 0\n0 1 0\n0 0 1\n0 0\n",
            "500 0 0\n1 0 0\n0 1 0\n0 0 x\n0 0 -5\n", "500 0 0\n1 0 0\n0 1 0\n0 0 1\n0 NaN -5\n",
            "500 0 0\n1 1 1\n0 1 0\n0 0 1\n0 0 -5\n", "500 0 0\n1 0 0\n0 1 0\n"})
    void images_whenMalformedCamera_throwsGeometryDataException(final String camera, @TempDir final Path folder)
            throws Exception {
        try (var reader = new BundlerReader(writeText(folder, text(1, 0, camera + "\n\n\n\n\n\n")))) {
            assertThrows(GeometryDataException.class, () -> readImages(reader));
            assertFalse(reader.isLocked());
            assertThrows(GeometryDataException.class, reader::getCameras);
        }
    }

    /**
     * Checks that cameras fewer than the count make the file fail.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenCamerasTruncated_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = text(2, 0, CAMERA + "500 0 0\n1 0 0\n0 1 0\n0 0 1\n");

        try (var reader = new BundlerReader(writeText(directory, text))) {
            assertThrows(GeometryDataException.class, reader::getCameras);
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks the points, colours and observations of the tracks.
     *
     * @param directory temporary directory.
     * @throws Exception if the files cannot be written.
     */
    @Test
    void tracks_whenCalled_returnsCoordinatesColorsAndObservations(@TempDir final Path directory)
            throws Exception {
        final var scene = newScene();
        writeImages(directory, scene);

        try (var reader = new BundlerReader(write(directory, scene))) {
            final var tracks = readTracks(reader);

            for (var p = 0; p < POINT_COUNT; p++) {
                final var track = tracks.get(p);
                assertEquals(scene.points[p][0], track.getX(), TOLERANCE);
                assertEquals(scene.points[p][1], track.getY(), TOLERANCE);
                assertEquals(scene.points[p][2], track.getZ(), TOLERANCE);
                assertEquals(scene.colors[p][0], track.getRed());
                assertEquals(scene.colors[p][1], track.getGreen());
                assertEquals(scene.colors[p][2], track.getBlue());
            }
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a point without views gives an empty track and that there is nothing after the last track.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void tracks_whenPointHasNoViews_returnsEmptyTrackAndThenFails(@TempDir final Path directory) throws Exception {
        final var text = text(1, 1, CAMERA + "1 2 3\n10 20 30\n0\n");

        try (var reader = new BundlerReader(writeText(directory, text));
             var iterator = reader.tracks()) {
            assertTrue(iterator.hasNext());
            assertEquals(0, iterator.next().getLength());
            assertFalse(iterator.hasNext());
            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that malformed points make the tracks fail.
     *
     * @param point  lines of the point.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1 2 3\n10 20 30\n", "1 2\n10 20 30\n0\n", "1 2 x\n10 20 30\n0\n",
            "1 2 3\n10 20\n0\n", "1 2 3\n10 20 300\n0\n", "1 2 3\n10 20 -1\n0\n", "1 2 3\n10 20 x\n0\n",
            "1 2 3\n10 20 30\n\n", "1 2 3\n10 20 30\nx\n", "1 2 3\n10 20 30\n-1\n", "1 2 3\n10 20 30\n1 0 7 1.5\n",
            "1 2 3\n10 20 30\n1 0 7 1.5 2.5 3\n", "1 2 3\n10 20 30\n1 1 7 1.5 2.5\n",
            "1 2 3\n10 20 30\n1 -1 7 1.5 2.5\n", "1 2 3\n10 20 30\n1 0 -7 1.5 2.5\n",
            "1 2 3\n10 20 30\n1 0 7 x 2.5\n", "1 2 3\n10 20 30\n1 0 7 1.5 Infinity\n"})
    void tracks_whenMalformedPoint_throwsGeometryDataException(final String point, @TempDir final Path folder)
            throws Exception {
        try (var reader = new BundlerReader(writeText(folder, text(1, 1, CAMERA + point + "\n\n\n\n")));
             var iterator = reader.tracks()) {
            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks the points loaded, with colours and the track length.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenCalled_returnsPointsWithColorAndTrackLength(@TempDir final Path directory) throws Exception {
        final var scene = newScene();

        try (var reader = new BundlerReader(write(directory, scene))) {
            final var chunks = readChunks(reader);

            assertEquals(1, chunks.size());
            assertPoints(scene, chunks, new double[AXES]);
            assertFalse(reader.isLocked());
            assertArrayEquals(new double[AXES], reader.getOrigin());
        }
    }

    /**
     * Checks that points are split in chunks of the maximum size and that the bounds are set.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenMaxVerticesInChunk_splitsPointsAndSetsBounds(@TempDir final Path directory) throws Exception {
        final var scene = newScene();

        try (var reader = new BundlerReader(write(directory, scene), CHUNK_SIZE)) {
            final var chunks = readChunks(reader);

            assertEquals((POINT_COUNT + CHUNK_SIZE - 1) / CHUNK_SIZE, chunks.size());
            assertPoints(scene, chunks, new double[AXES]);
            for (final var chunk : chunks) {
                final var coordinates = chunk.getVerticesCoordinatesData();
                var minX = Float.MAX_VALUE;
                var maxZ = -Float.MAX_VALUE;
                for (var i = 0; i < coordinates.length; i += AXES) {
                    minX = Math.min(minX, coordinates[i]);
                    maxZ = Math.max(maxZ, coordinates[i + 2]);
                }
                assertEquals(minX, chunk.getMinX(), 0.0f);
                assertEquals(maxZ, chunk.getMaxZ(), 0.0f);
            }
        }
    }

    /**
     * Checks that a far origin is subtracted from the points loaded but the tracks keep the coordinates.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenFarPoints_subtractsOriginButTracksKeepCoordinates(@TempDir final Path directory)
            throws Exception {
        final var scene = newScene(POINT_COUNT, FAR_OFFSET, true, true, true, true);

        try (var reader = new BundlerReader(write(directory, scene))) {
            final var chunks = readChunks(reader);
            final var origin = reader.getOrigin();

            assertEquals(Math.floor(scene.points[0][0]), origin[0], 0.0);
            assertPoints(scene, chunks, origin);
            assertEquals(scene.points[0][0], readTracks(reader).getFirst().getX(), TOLERANCE);
        }
    }

    /**
     * Checks that no origin is subtracted when it is disabled.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenOriginNotSubtracted_keepsCoordinates(@TempDir final Path directory) throws Exception {
        final var scene = newScene(POINT_COUNT, FAR_OFFSET, true, true, true, true);

        try (var reader = new BundlerReader(write(directory, scene))) {
            reader.setOriginSubtracted(false);

            assertPoints(scene, readChunks(reader), new double[AXES]);
        }
    }

    /**
     * Checks that a file without points gives an empty iterator and unlocks the loader.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenNoPoints_returnsEmptyIteratorAndUnlocks(@TempDir final Path directory) throws Exception {
        final var listener = mock(GeometryReaderListener.class);

        try (var reader = new BundlerReader(writeText(directory, text(1, 0, CAMERA)), listener)) {
            final var iterator = reader.read();

            assertFalse(iterator.hasNext());
            assertFalse(reader.isLocked());
            verify(listener, times(1)).onReadEnd(reader);
            assertThrows(NotAvailableException.class, iterator::next);
            assertEquals(0, readChunks(reader).size());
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
        try (var reader = new BundlerReader(write(directory, newScene()))) {
            final var iterator = reader.read();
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
    void read_whenListener_notifiesStartProgressAndEnd(@TempDir final Path directory) throws Exception {
        final var listener = mock(GeometryReaderListener.class);
        final var scene = newScene(MANY_POINTS, 0.0, true, true);

        try (var reader = new BundlerReader(write(directory, scene), listener, PROGRESS_CHUNK_SIZE)) {
            final var chunks = readChunks(reader);

            assertEquals(MANY_POINTS / PROGRESS_CHUNK_SIZE, chunks.size());
            verify(listener, times(1)).onReadStart(reader);
            verify(listener, atLeastOnce()).onReadProgressChange(eq(reader), anyFloat());
            verify(listener, times(1)).onReadEnd(reader);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that a file can be loaded twice.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenCalledTwice_returnsSamePoints(@TempDir final Path directory) throws Exception {
        final var scene = newScene();

        try (var reader = new BundlerReader(write(directory, scene))) {
            assertPoints(scene, readChunks(reader), new double[AXES]);
            assertPoints(scene, readChunks(reader), new double[AXES]);
        }
    }

    /**
     * Checks that loading fails when the file ends before the last point, and that the loader is unlocked.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenTruncated_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = text(1, 2, CAMERA + POINT + "1 2 3\n10 20 30\n");

        try (var reader = new BundlerReader(writeText(directory, text), 1)) {
            final var iterator = reader.read();

            assertTrue(iterator.hasNext());
            iterator.next();
            assertTrue(iterator.hasNext());
            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(iterator.hasNext());
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that loading fails when the number of points cannot fit in the file.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenCountTooLarge_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        final var text = text(1, 1000000, CAMERA + POINT);

        try (var reader = new BundlerReader(writeText(directory, text))) {
            assertThrows(GeometryDataException.class, reader::read);
            assertFalse(reader.isLocked());
            assertThrows(GeometryDataException.class, reader::getPointCount);
        }
    }

    /**
     * Checks that a file that is not a Bundler file cannot be loaded.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void read_whenNotBundler_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        try (var reader = new BundlerReader(writeText(directory, "NVM_V3\n0\n"))) {
            assertThrows(GeometryDataException.class, reader::read);
            assertThrows(GeometryDataException.class, reader::images);
            assertThrows(GeometryDataException.class, reader::tracks);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that malformed points make the loading fail.
     *
     * @param point  lines of the point.
     * @param folder temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {"1 2 x\n10 20 30\n0\n", "1 2 3\n10 20 300\n0\n", "1 2 3\n10 20 30\nx\n",
            "1 2 3\n10 20 30\n2 0 7 1.5 2.5\n"})
    void read_whenMalformedPoint_throwsGeometryDataException(final String point, @TempDir final Path folder)
            throws Exception {
        try (var reader = new BundlerReader(writeText(folder, text(1, 1, CAMERA + point + "\n\n\n\n")))) {
            final var iterator = reader.read();

            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(reader.isLocked());
        }
    }

    /**
     * Checks that line breaks of Windows and blank lines are accepted.
     *
     * @param directory temporary directory.
     * @throws Exception if the file cannot be written.
     */
    @Test
    void getCameras_whenWindowsLineBreaksAndBlankLines_readsThem(@TempDir final Path directory) throws Exception {
        final var text = (HEADER + "\n1 1\n\n" + CAMERA + "\n" + POINT).replace("\n", "\r\n");

        try (var reader = new BundlerReader(writeText(directory, text))) {
            assertEquals(1, reader.getCameras().size());
            assertEquals(1, reader.getPointCount());
            assertEquals(1, readTracks(reader).size());
            assertTrue(reader.isValidFile());
        }
    }

    /**
     * Creates a scene with random geometry.
     *
     * @param pointCount number of points.
     * @param offset     offset added to the X coordinates of points and cameras.
     * @param registered which cameras are registered.
     * @return scene.
     */
    private static Scene newScene(final int pointCount, final double offset, final boolean... registered) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var count = registered.length;
        final var scene = new Scene();
        scene.registered = registered;
        scene.names = new String[count];
        scene.focals = new double[count];
        scene.k1 = new double[count];
        scene.k2 = new double[count];
        scene.rotations = new double[count][][];
        scene.centers = new double[count][];
        scene.widths = new int[count];
        scene.heights = new int[count];
        for (var i = 0; i < count; i++) {
            scene.names[i] = "img" + i + ".png";
            scene.focals[i] = randomizer.nextDouble(MIN_FOCAL, MAX_FOCAL);
            // the first camera has no distortion
            scene.k1[i] = i == 0 ? 0.0 : randomizer.nextDouble(-MAX_RADIAL, MAX_RADIAL);
            scene.k2[i] = i == 0 ? 0.0 : randomizer.nextDouble(-MAX_RADIAL, MAX_RADIAL);
            final var x = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var y = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            final var z = randomizer.nextDouble(-MAX_ROTATION, MAX_ROTATION);
            scene.rotations[i] = rotation(x, y, z);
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
     * Creates the main scene, with every camera registered.
     *
     * @return scene.
     */
    private static Scene newScene() {
        return newScene(POINT_COUNT, 0.0, true, true, true, true);
    }

    /**
     * Builds the rotation matrix of the unit quaternion {@code (1, x, y, z)} normalised.
     *
     * @param x x component of the vector part.
     * @param y y component of the vector part.
     * @param z z component of the vector part.
     * @return rotation matrix.
     */
    private static double[][] rotation(final double x, final double y, final double z) {
        final var norm = Math.sqrt(1.0 + x * x + y * y + z * z);
        final var w = 1.0 / norm;
        final var qx = x / norm;
        final var qy = y / norm;
        final var qz = z / norm;
        return new double[][]{
                {1 - 2 * (qy * qy + qz * qz), 2 * (qx * qy - qz * w), 2 * (qx * qz + qy * w)},
                {2 * (qx * qy + qz * w), 1 - 2 * (qx * qx + qz * qz), 2 * (qy * qz - qx * w)},
                {2 * (qx * qz - qy * w), 2 * (qy * qz + qx * w), 1 - 2 * (qx * qx + qy * qy)}};
    }

    /**
     * Writes a PNG image for each image of a scene, each one with a different size, and a list of them.
     *
     * @param directory directory of the images.
     * @param scene     scene.
     * @throws IOException if an image cannot be written.
     */
    private static void writeImages(final Path directory, final Scene scene) throws IOException {
        final var list = new StringBuilder();
        for (var i = 0; i < scene.names.length; i++) {
            scene.widths[i] = WIDTH + 2 * i;
            scene.heights[i] = HEIGHT + 4 * i;
            final var image = new BufferedImage(scene.widths[i], scene.heights[i], BufferedImage.TYPE_INT_RGB);
            assertTrue(ImageIO.write(image, "png", directory.resolve(scene.names[i]).toFile()));
            // the list has fields after the name
            list.append("./").append(scene.names[i]).append(" 0 ").append(scene.focals[i]).append('\n');
        }
        Files.writeString(directory.resolve(BundlerReader.IMAGE_LIST_NAME), list.toString());
    }

    /**
     * Writes a model file.
     *
     * @param directory directory of the model.
     * @param scene     scene.
     * @return the file.
     * @throws IOException if the file cannot be written.
     */
    private static File write(final Path directory, final Scene scene) throws IOException {
        return writeText(directory, scene.text());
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
     * Builds the text of a file with some cameras and points.
     *
     * @param cameras number of cameras.
     * @param points  number of points.
     * @param body    lines of the cameras and the points.
     * @return text of the file.
     */
    private static String text(final int cameras, final int points, final String body) {
        return HEADER + cameras + " " + points + "\n" + body;
    }

    /**
     * Reads every chunk of a loader.
     *
     * @param reader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> readChunks(final BundlerReader reader) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        final var iterator = reader.read();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }

    /**
     * Reads every image of a loader.
     *
     * @param reader loader.
     * @return images.
     * @throws Exception if reading fails.
     */
    private static List<SfMImage> readImages(final BundlerReader reader) throws Exception {
        final var images = new ArrayList<SfMImage>();
        try (var iterator = reader.images()) {
            while (iterator.hasNext()) {
                images.add(iterator.next());
            }
        }
        return images;
    }

    /**
     * Reads every track of a loader.
     *
     * @param reader loader.
     * @return tracks.
     * @throws Exception if reading fails.
     */
    private static List<SfMTrack> readTracks(final BundlerReader reader) throws Exception {
        final var tracks = new ArrayList<SfMTrack>();
        try (var iterator = reader.tracks()) {
            while (iterator.hasNext()) {
                tracks.add(iterator.next());
            }
        }
        return tracks;
    }

    /**
     * Checks that every observation of the tracks reprojects its point, through the camera and its distortion and
     * through the pinhole camera of each image, and that the images and cameras are the ones of the scene.
     *
     * @param reader loader of the scene.
     * @param scene  scene.
     * @param sized  true when the sizes of the images are known, so that the pixels have their origin at the corner.
     * @throws Exception if reading fails.
     */
    private static void assertReprojection(final BundlerReader reader, final Scene scene, final boolean sized)
            throws Exception {
        final var images = readImages(reader);
        final var tracks = readTracks(reader);
        assertEquals(scene.points.length, tracks.size());
        for (var p = 0; p < tracks.size(); p++) {
            final var track = tracks.get(p);
            assertEquals(p, track.getPointId());
            assertEquals(scene.views(p).size(), track.getLength());
            for (var k = 0; k < track.getLength(); k++) {
                final var camera = (int) track.getImageIds()[k];
                assertEquals(scene.views(p).get(k), camera);
                assertEquals(p * 10L + camera, track.getPoint2DIndices()[k]);
                final var sfmCamera = reader.getCamera(camera);
                final var expected = scene.measure(camera, p);
                final var expectedX = expected[0] + (sized ? scene.widths[camera] / 2.0 : 0.0);
                final var expectedY = (sized ? scene.heights[camera] / 2.0 : 0.0) - expected[1];
                assertEquals(expectedX, track.getObservationX()[k], PIXEL_TOLERANCE);
                assertEquals(expectedY, track.getObservationY()[k], PIXEL_TOLERANCE);
                assertReprojects(scene, sfmCamera, camera, p, track.getObservationX()[k],
                        track.getObservationY()[k]);
                final var image = images.stream().filter(i -> i.getId() == camera).findFirst().orElseThrow();
                final var pinhole = image.toPinholeCamera(sfmCamera);
                final var projected = new InhomogeneousPoint2D();
                pinhole.project(new InhomogeneousPoint3D(scene.points[p][0], scene.points[p][1],
                        scene.points[p][2]), projected);
                final var inCamera = scene.inCamera(camera, p);
                final var intrinsics = sfmCamera.getIntrinsics();
                assertEquals(intrinsics.getHorizontalPrincipalPoint()
                                + intrinsics.getHorizontalFocalLength() * inCamera[0] / inCamera[2],
                        projected.getInhomX(), PIXEL_TOLERANCE);
                assertEquals(intrinsics.getVerticalPrincipalPoint()
                                + intrinsics.getVerticalFocalLength() * inCamera[1] / inCamera[2],
                        projected.getInhomY(), PIXEL_TOLERANCE);
            }
        }
    }

    /**
     * Checks that the distortion of a camera maps the ideal normalised point to the observed one.
     *
     * @param scene  scene.
     * @param camera camera read from the file.
     * @param index  index of the camera in the scene.
     * @param point  index of the point.
     * @param x      observed horizontal pixel.
     * @param y      observed vertical pixel.
     * @throws Exception if the distortion cannot be applied.
     */
    private static void assertReprojects(final Scene scene, final SfMCamera camera, final int index, final int point,
                                         final double x, final double y) throws Exception {
        final var intrinsics = camera.getIntrinsics();
        final var inCamera = scene.inCamera(index, point);
        final var ideal = new InhomogeneousPoint2D(inCamera[0] / inCamera[2], inCamera[1] / inCamera[2]);
        final var distorted = new InhomogeneousPoint2D();
        if (camera.getDistortion() != null) {
            camera.getDistortion().distort(ideal, distorted);
        } else {
            distorted.setInhomogeneousCoordinates(ideal.getInhomX(), ideal.getInhomY());
        }
        assertEquals(x, intrinsics.getHorizontalPrincipalPoint()
                + intrinsics.getHorizontalFocalLength() * distorted.getInhomX(), PIXEL_TOLERANCE);
        assertEquals(y, intrinsics.getVerticalPrincipalPoint()
                + intrinsics.getVerticalFocalLength() * distorted.getInhomY(), PIXEL_TOLERANCE);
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
            final var lengths = chunk.getVertexAttribute(SfMReader.TRACK_LENGTH_ATTRIBUTE);
            assertNotNull(lengths);
            assertNull(chunk.getVertexAttribute(SfMReader.ERROR_ATTRIBUTE));
            for (var i = 0; i < coordinates.length / AXES; i++, index++) {
                for (var k = 0; k < AXES; k++) {
                    assertEquals(scene.points[index][k] - origin[k], coordinates[AXES * i + k], FLOAT_TOLERANCE);
                    assertEquals(scene.colors[index][k], colors[AXES * i + k]);
                }
                assertEquals(scene.views(index).size(), lengths.getValues()[i]);
            }
        }
        assertEquals(scene.points.length, index);
    }

    /**
     * Geometry of a model: cameras, points and the observations of each point.
     */
    private static final class Scene {

        /**
         * Whether each camera is registered.
         */
        private boolean[] registered;

        /**
         * Names of the images.
         */
        private String[] names;

        /**
         * Focal lengths.
         */
        private double[] focals;

        /**
         * Second order radial distortions.
         */
        private double[] k1;

        /**
         * Fourth order radial distortions.
         */
        private double[] k2;

        /**
         * World-to-camera rotations, with the camera looking along +z and y down.
         */
        private double[][][] rotations;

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
         * Width of each image, 0 when its image is not written.
         */
        private int[] widths;

        /**
         * Height of each image, 0 when its image is not written.
         */
        private int[] heights;

        /**
         * Gets the cameras that see a point: all the registered cameras except one of every three.
         *
         * @param point index of the point.
         * @return indices of the cameras, in file order.
         */
        private List<Integer> views(final int point) {
            final var result = new ArrayList<Integer>();
            for (var c = 0; c < registered.length; c++) {
                if (registered[c] && (point + c) % BLIND_PERIOD != 0) {
                    result.add(c);
                }
            }
            return result;
        }

        /**
         * Gets a point in the frame of a camera that looks along +z with y down.
         *
         * @param camera index of the camera.
         * @param point  index of the point.
         * @return coordinates in the frame of the camera.
         */
        private double[] inCamera(final int camera, final int point) {
            final var result = new double[AXES];
            for (var i = 0; i < AXES; i++) {
                for (var j = 0; j < AXES; j++) {
                    result[i] += rotations[camera][i][j] * (points[point][j] - centers[camera][j]);
                }
            }
            return result;
        }

        /**
         * Gets the point in the frame of Bundler: {@code R_b X + t_b}, with {@code R_b = diag(1, -1, -1) R} and
         * {@code t_b = -R_b C}.
         *
         * @param camera index of the camera.
         * @param point  index of the point.
         * @return coordinates in the frame of the camera of Bundler.
         */
        private double[] inBundlerCamera(final int camera, final int point) {
            final var p = inCamera(camera, point);
            return new double[]{p[0], -p[1], -p[2]};
        }

        /**
         * Measures a point as Bundler does: {@code p = -P / P.z}, scaled by {@code f (1 + k1 |p|^2 + k2 |p|^4)},
         * relative to the center of the image with y up.
         *
         * @param camera index of the camera.
         * @param point  index of the point.
         * @return x and y of the view.
         */
        private double[] measure(final int camera, final int point) {
            final var p = inBundlerCamera(camera, point);
            final var px = -p[0] / p[2];
            final var py = -p[1] / p[2];
            final var s2 = px * px + py * py;
            final var r = 1.0 + k1[camera] * s2 + k2[camera] * s2 * s2;
            return new double[]{focals[camera] * r * px, focals[camera] * r * py};
        }

        /**
         * Writes the model.
         *
         * @return text of the file.
         */
        private String text() {
            final var builder = new StringBuilder(HEADER);
            builder.append(registered.length).append(' ').append(points.length).append('\n');
            for (var c = 0; c < registered.length; c++) {
                if (!registered[c]) {
                    builder.append(UNREGISTERED);
                    continue;
                }
                builder.append(focals[c]).append(' ').append(k1[c]).append(' ').append(k2[c]).append('\n');
                for (var i = 0; i < AXES; i++) {
                    final var sign = i == 0 ? 1.0 : -1.0;
                    builder.append(sign * rotations[c][i][0]).append(' ').append(sign * rotations[c][i][1])
                            .append(' ').append(sign * rotations[c][i][2]).append('\n');
                }
                final var translation = new double[AXES];
                for (var i = 0; i < AXES; i++) {
                    final var sign = i == 0 ? 1.0 : -1.0;
                    for (var j = 0; j < AXES; j++) {
                        translation[i] -= sign * rotations[c][i][j] * centers[c][j];
                    }
                }
                builder.append(translation[0]).append(' ').append(translation[1]).append(' ')
                        .append(translation[2]).append('\n');
            }
            for (var p = 0; p < points.length; p++) {
                builder.append(points[p][0]).append(' ').append(points[p][1]).append(' ').append(points[p][2])
                        .append('\n');
                builder.append(colors[p][0]).append(' ').append(colors[p][1]).append(' ').append(colors[p][2])
                        .append('\n');
                final var views = views(p);
                builder.append(views.size());
                for (final var c : views) {
                    final var m = measure(c, p);
                    builder.append(' ').append(c).append(' ').append(p * 10 + c).append(' ').append(m[0])
                            .append(' ').append(m[1]);
                }
                builder.append('\n');
            }
            return builder.toString();
        }
    }
}
