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
import com.irurueta.geometry.io.internal.sfm.COLMAPCameraModel;
import com.irurueta.statistics.UniformRandomizer;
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
import java.util.Random;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;


import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
 * Tests for {@link COLMAPLoader}. The models are written by the tests themselves, in text and binary form.
 */
class COLMAPLoaderTest {

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Number of parameters of a camera model with a single focal length that precede the distortion.
     */
    private static final int SINGLE_FOCAL_PARAMETERS = 3;

    /**
     * Number of parameters of a camera model with two focal lengths that precede the distortion.
     */
    private static final int TWO_FOCAL_PARAMETERS = 4;

    /**
     * Minimum value of the first parameters of the cameras.
     */
    private static final double MIN_LARGE = 300.0;

    /**
     * Maximum value of the first parameters of the cameras.
     */
    private static final double MAX_LARGE = 600.0;

    /**
     * Minimum value of the distortion parameters.
     */
    private static final double MIN_SMALL = 0.001;

    /**
     * Maximum value of the distortion parameters.
     */
    private static final double MAX_SMALL = 0.01;

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Minimum error of the points.
     */
    private static final double MIN_ERROR = 0.1;

    /**
     * Maximum error of the points.
     */
    private static final double MAX_ERROR = 2.0;

    /**
     * Size of the buffer of the cameras file.
     */
    private static final int CAMERAS_BUFFER_SIZE = 65536;

    /**
     * Size of the buffer of the images file.
     */
    private static final int IMAGES_BUFFER_SIZE = 1048576;

    /**
     * Size of the buffer of the points file.
     */
    private static final int POINTS_BUFFER_SIZE = 4194304;

    /**
     * Horizontal focal length of the pinhole camera.
     */
    private static final double PINHOLE_FX = 500.0;

    /**
     * Identifier that no camera has.
     */
    private static final long MISSING_CAMERA_ID = -5L;

    /**
     * Height of the unknown camera.
     */
    private static final int UNKNOWN_HEIGHT = 200;

    /**
     * Identifier of a camera model that does not exist.
     */
    private static final int UNKNOWN_MODEL_ID = 99;

    /**
     * Identifier of a camera above the range of a signed 32 bit integer.
     */
    private static final long LARGE_CAMERA_ID = 3_000_000_000L;

    /**
     * Bytes removed from a binary file to cut a count.
     */
    private static final int CUT_COUNT = 8;

    /**
     * Bytes removed from a binary cameras file to cut some records.
     */
    private static final int CUT_RECORD = 40;

    /**
     * Bytes removed from a binary points file to cut a point and more.
     */
    private static final int CUT_POINT = 60;

    /**
     * Bytes removed from a binary images file to cut the name of the last image.
     */
    private static final int CUT_NAME = 12;

    /**
     * Bytes removed from a binary images file to cut the last image.
     */
    private static final int CUT_IMAGE = 30;

    /**
     * Number of chunks of the points split by the size of a chunk.
     */
    private static final int EXPECTED_CHUNKS = 3;

    /**
     * X coordinate of the fixed origin.
     */
    private static final double ORIGIN_X = 1.0;

    /**
     * Y coordinate of the fixed origin.
     */
    private static final double ORIGIN_Y = 2.0;

    /**
     * Z coordinate of the fixed origin.
     */
    private static final double ORIGIN_Z = 3.0;

    /**
     * Number of values of a pose.
     */
    private static final int POSE_VALUES = 7;

    /**
     * Count that a file cannot hold.
     */
    private static final long HUGE_COUNT = 5_000_000L;

    /**
     * Seed of the randomizers.
     */
    private static final long SEED = 55L;

    /**
     * Number of cameras of the generated models, one per camera model of COLMAP.
     */
    private static final int CAMERA_COUNT = 12;

    /**
     * Identifier of the pinhole camera, used by the images.
     */
    private static final long PINHOLE_CAMERA_ID = 2L;

    /**
     * Number of images of the generated models.
     */
    private static final int IMAGE_COUNT = 4;

    /**
     * Index of the generated image that has no observation.
     */
    private static final int EMPTY_IMAGE = 3;

    /**
     * Number of points of the generated models.
     */
    private static final int POINT_COUNT = 25;

    /**
     * Number of points of the models that need the arrays of a chunk to grow.
     */
    private static final int GROWING_POINTS = 9000;

    /**
     * Number of points of the models that report progress.
     */
    private static final int MANY_POINTS = 1000;

    /**
     * Maximum number of points in the chunks of the tests of chunks.
     */
    private static final int CHUNK_SIZE = 10;

    /**
     * Maximum number of points in the chunks of the tests of progress.
     */
    private static final int PROGRESS_CHUNK_SIZE = 50;

    /**
     * Width of the generated cameras.
     */
    private static final int WIDTH = 640;

    /**
     * Height of the generated cameras.
     */
    private static final int HEIGHT = 480;

    /**
     * Shift added to the coordinates of the points to test the origin.
     */
    private static final double FAR = 1_000_000.5;

    /**
     * Tolerance of the reprojection in pixels.
     */
    private static final double PIXEL_TOLERANCE = 1e-6;

    /**
     * Tolerance of the coordinates stored as float.
     */
    private static final float FLOAT_TOLERANCE = 1e-5f;

    /**
     * Tolerance of the poses.
     */
    private static final double POSE_TOLERANCE = 1e-9;

    /**
     * Name of the image with spaces.
     */
    private static final String NAME_WITH_SPACES = "my image 1.jpg";

    /**
     * Identifier of the first image of the generated models.
     */
    private static final long FIRST_IMAGE_ID = 7L;

    /**
     * Identifier of the first point of the generated models.
     */
    private static final long FIRST_POINT_ID = 100L;

    /**
     * Header of a valid text cameras file with one camera.
     */
    private static final String CAMERA_LINE = "1 PINHOLE 640 480 500 500 320 240\n";

    /**
     * Valid text images file with one image without observations.
     */
    private static final String IMAGE_LINES = "1 1 0 0 0 0 0 0 1 a.jpg\n\n";

    /**
     * Valid text points file with one point without track.
     */
    private static final String POINT_LINE = "1 1 2 3 10 20 30 0.5\n";

    /**
     * Checks that the constructor without arguments leaves the loader without file.
     */
    @Test
    void constructor_whenNoArguments_hasNoFile() {
        final var loader = new COLMAPLoader();

        assertFalse(loader.isReady());
        assertNull(loader.getStorageMode());
        assertNull(loader.getModelDirectory());
        assertEquals(GeometryLoader.DEFAULT_MAX_VERTICES_IN_CHUNK, loader.getMaxVerticesInChunk());
        assertNull(loader.getListener());
    }

    /**
     * Checks the constructor with the maximum number of vertices.
     */
    @Test
    void constructor_whenMaxVertices_setsIt() {
        assertEquals(CHUNK_SIZE, new COLMAPLoader(CHUNK_SIZE).getMaxVerticesInChunk());
    }

    /**
     * Checks that an invalid maximum number of vertices is rejected.
     */
    @Test
    void constructor_whenInvalidMaxVertices_throwsIllegalArgumentException() {
        assertThrows(IllegalArgumentException.class, () -> new COLMAPLoader(0));
    }

    /**
     * Checks the constructor with a listener.
     */
    @Test
    void constructor_whenListener_setsIt() {
        final var listener = mock(GeometryLoaderListener.class);

        assertSame(listener, new COLMAPLoader(listener).getListener());
        final var loader = new COLMAPLoader(listener, CHUNK_SIZE);
        assertSame(listener, loader.getListener());
        assertEquals(CHUNK_SIZE, loader.getMaxVerticesInChunk());
    }

    /**
     * Checks the constructors with a directory.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void constructor_whenDirectory_isReady(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));
        final var listener = mock(GeometryLoaderListener.class);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertTrue(loader.isReady());
            assertEquals(directory.toFile(), loader.getModelDirectory());
        }
        try (var loader = new COLMAPLoader(directory.toFile(), CHUNK_SIZE)) {
            assertEquals(CHUNK_SIZE, loader.getMaxVerticesInChunk());
        }
        try (var loader = new COLMAPLoader(directory.toFile(), listener)) {
            assertSame(listener, loader.getListener());
        }
        try (var loader = new COLMAPLoader(directory.toFile(), listener, CHUNK_SIZE)) {
            assertSame(listener, loader.getListener());
            assertEquals(CHUNK_SIZE, loader.getMaxVerticesInChunk());
        }
    }

    /**
     * Checks that a missing directory is rejected.
     *
     * @param directory temporary directory.
     */
    @Test
    void constructor_whenMissingFile_throwsIOException(@TempDir final Path directory) {
        final var missing = directory.resolve("missing").toFile();

        assertThrows(IOException.class, () -> new COLMAPLoader(missing));
    }

    /**
     * Checks that a directory without COLMAP files is rejected.
     *
     * @param directory temporary directory.
     */
    @Test
    void setFile_whenDirectoryWithoutModel_throwsIOException(@TempDir final Path directory) {
        final var loader = new COLMAPLoader();
        final var file = directory.toFile();

        assertThrows(IOException.class, () -> loader.setFile(file));
        assertFalse(loader.isReady());
    }

    /**
     * Checks the format reported by the loader.
     */
    @Test
    void getGeometryFormat_whenCalled_returnsColmap() {
        final var loader = new COLMAPLoader();

        assertEquals(GeometryFormat.COLMAP, loader.getGeometryFormat());
        assertTrue(loader.hasImageObservations());
        assertTrue(loader.hasTracks());
    }

    /**
     * Checks that the three files of the model read are files that a writer must not write over, and that the files
     * of the other storage mode and other files are not.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void readsFile_whenModelFile_returnsTrueOnlyForFilesRead(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));
        final var other = directory.resolve("other.txt");
        Files.writeString(other, "x");
        final var binary = directory.resolve("cameras.bin");
        Files.writeString(binary, "x");

        try (var loader = new COLMAPLoader()) {
            assertFalse(loader.readsFile(other.toFile()));

            loader.setFile(directory.toFile());
            loader.setStorageMode(COLMAPStorageMode.TEXT);

            assertTrue(loader.readsFile(directory.resolve("cameras.txt").toFile()));
            assertTrue(loader.readsFile(directory.resolve("images.txt").toFile()));
            assertTrue(loader.readsFile(directory.resolve("points3D.txt").toFile()));
            assertFalse(loader.readsFile(other.toFile()));
            assertFalse(loader.readsFile(binary.toFile()));
        }
    }

    /**
     * Checks that a text model is detected.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenOnlyTextFiles_returnsText(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(COLMAPStorageMode.TEXT, loader.getStorageMode());
        }
    }

    /**
     * Checks that a binary model is detected.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenOnlyBinaryFiles_returnsBinary(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(COLMAPStorageMode.BINARY, loader.getStorageMode());
        }
    }

    /**
     * Checks that binary is preferred when both forms exist.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenBothForms_returnsBinary(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(COLMAPStorageMode.BINARY, loader.getStorageMode());
        }
    }

    /**
     * Checks that a text file selects the text mode even when both forms exist, and that its directory is used.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenTextFileGiven_returnsText(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.resolve("images.txt").toFile())) {
            assertEquals(COLMAPStorageMode.TEXT, loader.getStorageMode());
            assertEquals(directory.toFile(), loader.getModelDirectory());
            assertEquals(POINT_COUNT, loader.getPointCount());
        }
    }

    /**
     * Checks that a binary file selects the binary mode.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenBinaryFileGiven_returnsBinary(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.resolve("cameras.bin").toFile())) {
            assertEquals(COLMAPStorageMode.BINARY, loader.getStorageMode());
        }
    }

    /**
     * Checks that an incomplete binary model with a complete text model is read as text, and that an incomplete
     * binary model alone is binary.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenIncompleteBinary_prefersCompleteText(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);
        Files.write(directory.resolve("cameras.bin"), new byte[0]);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(COLMAPStorageMode.TEXT, loader.getStorageMode());
            Files.delete(directory.resolve("images.txt"));
            assertEquals(COLMAPStorageMode.BINARY, loader.getStorageMode());
        }
    }

    /**
     * Checks that the storage mode can be forced, and detected again with null.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void setStorageMode_whenForced_usesThatMode(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            loader.getCameras();
            loader.setStorageMode(COLMAPStorageMode.TEXT);
            assertEquals(COLMAPStorageMode.TEXT, loader.getStorageMode());
            assertEquals(CAMERA_COUNT, loader.getCameras().size());
            loader.setStorageMode(COLMAPStorageMode.TEXT);
            loader.setStorageMode(null);
            assertEquals(COLMAPStorageMode.BINARY, loader.getStorageMode());
        }
    }

    /**
     * Checks that forcing a mode before the file is set keeps it.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void setStorageMode_whenNoFile_isKeptForNextFile(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);
        writeBinary(directory, model);
        final var loader = new COLMAPLoader();

        loader.setStorageMode(COLMAPStorageMode.TEXT);
        loader.setFile(directory.toFile());

        assertEquals(COLMAPStorageMode.TEXT, loader.getStorageMode());
        loader.close();
    }

    /**
     * Checks that a forced mode without its files fails when reading.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenForcedModeHasNoFiles_throwsIOException(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            loader.setStorageMode(COLMAPStorageMode.BINARY);

            assertThrows(IOException.class, loader::getCameras);
        }
    }

    /**
     * Checks the validation of a text model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void isValidFile_whenTextModel_returnsTrue(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks the validation of a binary model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void isValidFile_whenBinaryModel_returnsTrue(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that a missing file of the model makes it invalid.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void isValidFile_whenFileMissing_returnsFalse(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            Files.delete(directory.resolve("points3D.txt"));

            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that a malformed first record makes the model invalid.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void isValidFile_whenFirstPointMalformed_returnsFalse(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, CAMERA_LINE, IMAGE_LINES, "1 x 2 3 10 20 30 0.5\n");

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertFalse(loader.isValidFile());
        }
    }

    /**
     * Checks that a model without images and points is valid.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void isValidFile_whenEmptyRecords_returnsTrue(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, "# none\n", "", "");

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertTrue(loader.isValidFile());
        }
    }

    /**
     * Checks that validating without a file fails.
     */
    @Test
    void isValidFile_whenNoFile_throwsIOException() {
        final var loader = new COLMAPLoader();

        assertThrows(IOException.class, loader::isValidFile);
    }

    /**
     * Checks that validating while loading fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void isValidFile_whenLocked_throwsLockedException(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile(), CHUNK_SIZE)) {
            loader.load();

            assertThrows(LockedException.class, loader::isValidFile);
        }
    }

    /**
     * Checks that cameras of every model are read from a text model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenTextModel_returnsEveryCameraModel(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertCameras(model, loader.getCameras());
        }
    }

    /**
     * Checks that cameras of every model are read from a binary model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenBinaryModel_returnsEveryCameraModel(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertCameras(model, loader.getCameras());
        }
    }

    /**
     * Checks that a camera can be found by identifier.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCamera_whenKnownAndUnknownId_returnsCameraOrNull(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertNotNull(loader.getCamera(PINHOLE_CAMERA_ID));
            assertNull(loader.getCamera(MISSING_CAMERA_ID));
        }
    }

    /**
     * Checks that an unknown model of a text file is kept raw when it is named with the unknown prefix.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenTextUnknownModelNamed_keepsRawParameters(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, "5 UNKNOWN_99 100 " + UNKNOWN_HEIGHT + " 1.5 2.5\n", IMAGE_LINES, POINT_LINE);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var camera = loader.getCameras().get(0);

            assertEquals("UNKNOWN_99", camera.getModelName());
            assertFalse(camera.isRepresentable());
            assertArrayEquals(new double[]{1.5, 2.5}, camera.getRawParameters());
            assertEquals(UNKNOWN_HEIGHT, camera.getHeight());
        }
    }

    /**
     * Checks that the identifier of a binary camera is read as an unsigned 32 bit integer, as the camera identifier
     * of the images is.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenBinaryIdIsAboveSignedRange_readsItUnsigned(@TempDir final Path directory)
            throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES + 2 * Integer.BYTES + 2 * Long.BYTES + 3 * Double.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(1).putInt((int) LARGE_CAMERA_ID).putInt(0).putLong(WIDTH).putLong(HEIGHT)
                .putDouble(1.0).putDouble(1.0).putDouble(1.0);
        save(directory.resolve("cameras.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(LARGE_CAMERA_ID, loader.getCameras().getFirst().getId());
            assertNotNull(loader.getCamera(LARGE_CAMERA_ID));
        }
    }

    /**
     * Checks that an unknown model id of a binary file is a loader exception.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenBinaryUnknownModelId_throwsGeometryDataException(@TempDir final Path directory)
            throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES + 2 * Integer.BYTES + 2 * Long.BYTES + Double.BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(1).putInt(1).putInt(UNKNOWN_MODEL_ID).putLong(WIDTH).putLong(HEIGHT).putDouble(1.0);
        save(directory.resolve("cameras.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, loader::getCameras);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that malformed camera lines are loader exceptions.
     *
     * @param line   line of the cameras file.
     * @param folder temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "1 PINHOLE 640 480 500 500 320\n",
            "1 PINHOLE 640 480 500 500 320 240 1\n",
            "1 PINHOLE x 480 500 500 320 240\n",
            "1 NOT_A_MODEL 640 480 500\n",
            "1 PINHOLE 640\n",
            "1 UNKNOWN_x 640 480 1\n"
    })
    void getCameras_whenMalformedTextLine_throwsGeometryDataException(final String line, @TempDir final Path folder)
            throws Exception {
        writeTextFiles(folder, line, IMAGE_LINES, POINT_LINE);

        try (var loader = new COLMAPLoader(folder.toFile())) {
            assertThrows(GeometryDataException.class, loader::getCameras);
        }
    }

    /**
     * Checks that a truncated binary cameras file is a loader exception.
     *
     * @param cut    number of bytes removed from the end.
     * @param folder temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, CUT_COUNT, CUT_RECORD})
    void getCameras_whenTruncatedBinary_throwsGeometryDataException(final int cut, @TempDir final Path folder)
            throws Exception {
        writeBinary(folder, newModel(POINT_COUNT));
        truncate(folder.resolve("cameras.bin"), cut);

        try (var loader = new COLMAPLoader(folder.toFile())) {
            assertThrows(GeometryDataException.class, loader::getCameras);
        }
    }

    /**
     * Checks that a count that the file cannot hold is a loader exception.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getCameras_whenCountTooLarge_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(Long.MAX_VALUE);
        save(directory.resolve("cameras.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, loader::getCameras);
        }
    }

    /**
     * Checks that the counts of a text model skip comments and blank lines.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getImageCount_whenTextModel_countsImagesAndPoints(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(POINT_COUNT, loader.getPointCount());
            assertEquals(POINT_COUNT, loader.getPointCount());
        }
    }

    /**
     * Checks the counts of a binary model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getImageCount_whenBinaryModel_countsImagesAndPoints(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            assertEquals(POINT_COUNT, loader.getPointCount());
        }
    }

    /**
     * Checks that the counts are discarded when another file is set.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getPointCount_whenFileChanged_countsAgain(@TempDir final Path directory) throws Exception {
        final var first = Files.createDirectories(directory.resolve("first"));
        final var second = Files.createDirectories(directory.resolve("second"));
        writeText(first, newModel(POINT_COUNT));
        writeText(second, newModel(CHUNK_SIZE));

        try (var loader = new COLMAPLoader(first.toFile())) {
            assertEquals(POINT_COUNT, loader.getPointCount());
            assertEquals(IMAGE_COUNT, loader.getImageCount());
            loader.setFile(second.toFile());
            assertEquals(CHUNK_SIZE, loader.getPointCount());
        }
    }

    /**
     * Checks that counting without a file fails.
     */
    @Test
    void getImageCount_whenNoFile_throwsNotReadyException() {
        final var loader = new COLMAPLoader();

        assertThrows(NotReadyException.class, loader::getImageCount);
        assertThrows(NotReadyException.class, loader::getPointCount);
        assertThrows(NotReadyException.class, loader::load);
        assertThrows(NotReadyException.class, loader::images);
        assertThrows(NotReadyException.class, loader::tracks);
        assertThrows(NotReadyException.class, loader::getCameras);
    }

    /**
     * Checks that counting while loading fails, and works after the load finishes.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getImageCount_whenLoading_throwsLockedException(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile(), CHUNK_SIZE)) {
            final var iterator = loader.load();

            assertThrows(LockedException.class, loader::getImageCount);
            assertThrows(LockedException.class, loader::getPointCount);
            assertThrows(LockedException.class, loader::images);
            assertThrows(LockedException.class, loader::tracks);
            assertThrows(LockedException.class, loader::load);
            assertThrows(LockedException.class, () -> loader.setStorageMode(COLMAPStorageMode.BINARY));
            while (iterator.hasNext()) {
                iterator.next();
            }
            assertEquals(IMAGE_COUNT, loader.getImageCount());
        }
    }

    /**
     * Checks the points loaded from a text model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenTextModel_returnsPointsWithColorErrorAndTrackLength(@TempDir final Path directory)
            throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertPoints(model, readChunks(loader));
        }
    }

    /**
     * Checks the points loaded from a binary model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenBinaryModel_returnsPointsWithColorErrorAndTrackLength(@TempDir final Path directory)
            throws Exception {
        final var model = newModel(POINT_COUNT);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertPoints(model, readChunks(loader));
        }
    }

    /**
     * Checks that points are split in chunks of the maximum size.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenMaxVerticesInChunk_splitsPoints(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile(), CHUNK_SIZE)) {
            final var chunks = readChunks(loader);

            assertEquals(EXPECTED_CHUNKS, chunks.size());
            assertEquals(CHUNK_SIZE, chunks.get(0).getVerticesCoordinatesData().length / 3);
            assertEquals(CHUNK_SIZE, chunks.get(1).getVerticesCoordinatesData().length / 3);
            assertEquals(POINT_COUNT - 2 * CHUNK_SIZE, chunks.get(2).getVerticesCoordinatesData().length / 3);
            assertPoints(model, chunks);
        }
    }

    /**
     * Checks the bounds of a chunk.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenCalled_setsChunkBounds(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var chunk = readChunks(loader).get(0);
            final var minX = (float) Arrays.stream(model.points).mapToDouble(p -> p[0]).min().orElseThrow();
            final var maxZ = (float) Arrays.stream(model.points).mapToDouble(p -> p[2]).max().orElseThrow();

            assertEquals(minX, chunk.getMinX(), FLOAT_TOLERANCE);
            assertEquals(maxZ, chunk.getMaxZ(), FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that a far origin is subtracted from the coordinates.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenFarPoints_subtractsOrigin(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        for (final var point : model.points) {
            point[0] += FAR;
        }
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var chunks = readChunks(loader);
            final var origin = loader.getOrigin();

            assertEquals(Math.floor(model.points[0][0]), origin[0]);
            assertEquals(0.0, origin[1]);
            assertEquals(model.points[3][0] - origin[0], chunks.get(0).getVerticesCoordinatesData()[9],
                    FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that the origin is not subtracted when it is disabled.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenOriginNotSubtracted_keepsCoordinates(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        for (final var point : model.points) {
            point[0] += FAR;
        }
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            loader.setOriginSubtracted(false);
            final var chunks = readChunks(loader);

            assertArrayEquals(new double[]{0.0, 0.0, 0.0}, loader.getOrigin());
            assertEquals((float) model.points[0][0], chunks.get(0).getVerticesCoordinatesData()[0]);
        }
    }

    /**
     * Checks that a fixed origin is used.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenOriginFixed_usesIt(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            loader.setOrigin(ORIGIN_X, ORIGIN_Y, ORIGIN_Z);
            final var chunks = readChunks(loader);

            assertArrayEquals(new double[]{ORIGIN_X, ORIGIN_Y, ORIGIN_Z}, loader.getOrigin());
            assertEquals(model.points[0][1] - ORIGIN_Y, chunks.get(0).getVerticesCoordinatesData()[1], FLOAT_TOLERANCE);
        }
    }

    /**
     * Checks that images and tracks keep the original coordinates in double precision, without origin.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void tracks_whenFarPoints_keepTheOriginalCoordinates(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        for (final var point : model.points) {
            point[0] += FAR;
        }
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            readChunks(loader);
            final var tracks = readTracks(loader);

            assertTrue(tracks.get(0).hasCoordinates());
            assertEquals(model.points[0][0], tracks.get(0).getX(), 0.0);
            assertEquals(model.points[0][1], tracks.get(0).getY(), 0.0);
            assertEquals(model.points[0][2], tracks.get(0).getZ(), 0.0);
        }
    }

    /**
     * Checks that a model without points loads no chunk and finishes the load.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenNoPoints_returnsEmptyIteratorAndUnlocks(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, CAMERA_LINE, IMAGE_LINES, "# no points\n");
        final var listener = mock(GeometryLoaderListener.class);

        try (var loader = new COLMAPLoader(directory.toFile(), listener)) {
            final var iterator = loader.load();

            assertFalse(iterator.hasNext());
            assertFalse(loader.isLocked());
            assertThrows(NotAvailableException.class, iterator::next);
            verify(listener).onLoadEnd(loader);
        }
    }

    /**
     * Checks that an empty binary points file loads no chunk.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenBinaryWithoutPoints_returnsEmptyIterator(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(0));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertFalse(loader.load().hasNext());
            assertEquals(0, loader.getPointCount());
        }
    }

    /**
     * Checks that next after the last chunk is not available.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void next_whenNoMoreChunks_throwsNotAvailableException(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var iterator = loader.load();
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(NotAvailableException.class, iterator::next);
        }
    }

    /**
     * Checks that the listener is notified of the start, the progress and the end.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenListener_notifiesStartProgressAndEnd(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(MANY_POINTS));
        final var listener = mock(GeometryLoaderListener.class);

        try (var loader = new COLMAPLoader(directory.toFile(), listener, PROGRESS_CHUNK_SIZE)) {
            final var chunks = readChunks(loader);

            assertEquals(MANY_POINTS / PROGRESS_CHUNK_SIZE, chunks.size());
            verify(listener, times(1)).onLoadStart(loader);
            verify(listener, atLeastOnce()).onLoadProgressChange(eq(loader), anyFloat());
            verify(listener, times(1)).onLoadEnd(loader);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that the arrays of a chunk grow when there are many points in it.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenManyPointsInOneChunk_growsArrays(@TempDir final Path directory) throws Exception {
        final var model = newModel(GROWING_POINTS);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var chunks = readChunks(loader);

            assertEquals(1, chunks.size());
            assertPoints(model, chunks);
        }
    }

    /**
     * Checks that a loader can load again after finishing.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenCalledTwice_returnsSamePoints(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            readChunks(loader);

            assertPoints(model, readChunks(loader));
        }
    }

    /**
     * Checks that a truncated binary points file fails while loading, and unlocks the loader.
     *
     * @param cut    number of bytes removed from the end.
     * @param folder temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, CUT_COUNT + 1, CUT_POINT})
    void load_whenTruncatedBinary_throwsGeometryDataException(final int cut, @TempDir final Path folder)
            throws Exception {
        writeBinary(folder, newModel(POINT_COUNT));
        truncate(folder.resolve("points3D.bin"), cut);

        try (var loader = new COLMAPLoader(folder.toFile())) {
            assertThrows(GeometryDataException.class, () -> readChunks(loader));
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a binary points file that is only a partial header fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenBinaryHeaderTruncated_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        Files.write(directory.resolve("points3D.bin"), new byte[]{1, 0, 0, 0});

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a track length that the file cannot hold fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenBinaryTrackTooLong_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES + 51).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(1).putLong(1).putDouble(0).putDouble(0).putDouble(0).put((byte) 1).put((byte) 2)
                .put((byte) AXES).putDouble(0).putLong(HUGE_COUNT);
        save(directory.resolve("points3D.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, loader::load);
        }
    }

    /**
     * Checks that malformed text points are loader exceptions, when loading and when reading tracks.
     *
     * @param line   line of the points file.
     * @param folder temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "1 1 2 3 10 20 30 0.5 4\n",
            "1 1 2 3 10 20 30\n",
            "1 1 2 x 10 20 30 0.5\n"
    })
    void load_whenMalformedTextPoint_throwsGeometryDataException(final String line, @TempDir final Path folder)
            throws Exception {
        writeTextFiles(folder, CAMERA_LINE, IMAGE_LINES, line);

        try (var loader = new COLMAPLoader(folder.toFile())) {
            assertThrows(GeometryDataException.class, loader::load);
            assertFalse(loader.isLocked());
            assertThrows(GeometryDataException.class, () -> readTracks(loader));
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a track with a malformed element fails when tracks are read, while loading skips tracks.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void tracks_whenMalformedTrackElement_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, CAMERA_LINE, IMAGE_LINES, "1 1 2 3 10 20 30 0.5 4 y\n");

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, () -> readTracks(loader));
            assertEquals(1, readChunks(loader).size());
        }
    }

    /**
     * Checks that a malformed second point fails while iterating, not while opening.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void next_whenSecondPointMalformed_throwsGeometryDataExceptionAndUnlocks(@TempDir final Path directory)
            throws Exception {
        writeTextFiles(directory, CAMERA_LINE, IMAGE_LINES, POINT_LINE + "2 1 2 3 10 20 30 0.5 4\n");

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var iterator = loader.load();

            assertTrue(iterator.hasNext());
            assertThrows(GeometryDataException.class, iterator::next);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks the images of a text model and the exact reprojection of every observation.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenTextModel_returnsImagesAndReprojectsObservations(@TempDir final Path directory)
            throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertImages(model, readImages(loader));
            assertReprojection(loader, model);
        }
    }

    /**
     * Checks the images of a binary model and the exact reprojection of every observation.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenBinaryModel_returnsImagesAndReprojectsObservations(@TempDir final Path directory)
            throws Exception {
        final var model = newModel(POINT_COUNT);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertImages(model, readImages(loader));
            assertReprojection(loader, model);
        }
    }

    /**
     * Checks that images keep the ids of keypoints without 3D point and that an image can have none.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenKeypointsWithoutPoint_keepsMinusOne(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var images = readImages(loader);
            final var ids = images.get(0).getObservationPointIds();

            assertEquals(-1L, ids[ids.length - 1]);
            assertEquals(0, images.get(EMPTY_IMAGE).getObservationCount());
        }
    }

    /**
     * Checks that the loader is locked while the images are iterated and released when closed.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenOpen_locksLoaderUntilClosed(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var iterator = loader.images();

            assertTrue(loader.isLocked());
            assertThrows(LockedException.class, loader::load);
            iterator.close();
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that iterating past the last image fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void next_whenNoMoreImages_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, CAMERA_LINE, IMAGE_LINES, POINT_LINE);

        try (var loader = new COLMAPLoader(directory.toFile());
             var iterator = loader.images()) {
            iterator.next();

            assertFalse(iterator.hasNext());
            assertThrows(GeometryDataException.class, iterator::next);
        }
    }

    /**
     * Checks that images without a second line at the end of the file have no observations.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenSecondLineMissingAtEnd_hasNoObservations(@TempDir final Path directory) throws Exception {
        writeTextFiles(directory, CAMERA_LINE, "1 1 0 0 0 0 0 0 1 a.jpg", POINT_LINE);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertEquals(0, readImages(loader).get(0).getObservationCount());
        }
    }

    /**
     * Checks that malformed text images are loader exceptions, found when iterating.
     *
     * @param content content of the images file.
     * @param folder  temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @ParameterizedTest
    @ValueSource(strings = {
            "1 1 0 0 0 0 0 0 1\n\n",
            "1 0 0 0 0 0 0 0 1 a.jpg\n\n",
            "1 1 0 0 0 0 0 0 1 a.jpg\n1 2\n",
            "1 1 0 0 0 0 0 0 1 a.jpg\n1 2 x\n",
            "1 1 0 0 0 0 0 0 a a.jpg\n\n",
            "1 1 0 0 0 0 0 0\n\n"
    })
    void images_whenMalformedTextImage_throwsGeometryDataException(final String content, @TempDir final Path folder)
            throws Exception {
        writeTextFiles(folder, CAMERA_LINE, content, POINT_LINE);

        try (var loader = new COLMAPLoader(folder.toFile())) {
            try (var iterator = loader.images()) {
                assertTrue(iterator.hasNext());
                assertThrows(GeometryDataException.class, iterator::next);
                assertFalse(iterator.hasNext());
            }
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a truncated binary images file fails while iterating.
     *
     * @param cut    number of bytes removed from the end.
     * @param folder temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @ParameterizedTest
    @ValueSource(ints = {1, CUT_NAME, CUT_IMAGE})
    void images_whenTruncatedBinary_throwsGeometryDataException(final int cut, @TempDir final Path folder)
            throws Exception {
        writeBinary(folder, newModel(POINT_COUNT));
        truncate(folder.resolve("images.bin"), cut);

        try (var loader = new COLMAPLoader(folder.toFile())) {
            assertThrows(GeometryDataException.class, () -> readImages(loader));
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a name without terminator in a binary images file fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenBinaryNameNotTerminated_throwsGeometryDataException(@TempDir final Path directory)
            throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES + 64 + 3).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(1).putInt(1).putDouble(1).putDouble(0).putDouble(0).putDouble(0).putDouble(0).putDouble(0)
                .putDouble(0).putInt(1).put(new byte[]{'a', 'b', 'c'});
        save(directory.resolve("images.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, () -> readImages(loader));
        }
    }

    /**
     * Checks that a binary image with a zero quaternion fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenBinaryZeroQuaternion_throwsGeometryDataException(@TempDir final Path directory) throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES + 64 + 1 + Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(1).putInt(1);
        for (var i = 0; i < POSE_VALUES; i++) {
            buffer.putDouble(0.0);
        }
        buffer.putInt(1).put((byte) 0).putLong(0);
        save(directory.resolve("images.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, () -> readImages(loader));
        }
    }

    /**
     * Checks that a binary image whose observation count the file cannot hold fails.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenBinaryObservationsTooMany_throwsGeometryDataException(@TempDir final Path directory)
            throws Exception {
        writeBinary(directory, newModel(POINT_COUNT));
        final var buffer = ByteBuffer.allocate(Long.BYTES + 64 + 1 + Long.BYTES).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(1).putInt(1).putDouble(1.0);
        for (var i = 0; i < POSE_VALUES - 1; i++) {
            buffer.putDouble(0.0);
        }
        buffer.putInt(1).put((byte) 0).putLong(HUGE_COUNT);
        save(directory.resolve("images.bin"), buffer);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertThrows(GeometryDataException.class, () -> readImages(loader));
        }
    }

    /**
     * Checks the tracks of a text model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void tracks_whenTextModel_returnsTracksWithoutCoordinates(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeText(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertTracks(model, readTracks(loader));
        }
    }

    /**
     * Checks the tracks of a binary model.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void tracks_whenBinaryModel_returnsTracksWithoutCoordinates(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeBinary(directory, model);

        try (var loader = new COLMAPLoader(directory.toFile())) {
            assertTracks(model, readTracks(loader));
        }
    }

    /**
     * Checks that the loader is locked while the tracks are iterated and released when closed.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void tracks_whenOpen_locksLoaderUntilClosed(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            final var iterator = loader.tracks();

            assertTrue(loader.isLocked());
            iterator.close();
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a missing file of the model fails when opening the iterators.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void images_whenFileMissing_throwsIOExceptionAndUnlocks(@TempDir final Path directory) throws Exception {
        writeText(directory, newModel(POINT_COUNT));

        try (var loader = new COLMAPLoader(directory.toFile())) {
            Files.delete(directory.resolve("images.txt"));
            Files.delete(directory.resolve("points3D.txt"));

            assertThrows(IOException.class, loader::images);
            assertThrows(IOException.class, loader::tracks);
            assertThrows(IOException.class, loader::load);
            assertFalse(loader.isLocked());
        }
    }

    /**
     * Checks that a model can be given by any of its files, with the same result.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void load_whenAnyModelFileGiven_returnsSamePoints(@TempDir final Path directory) throws Exception {
        final var model = newModel(POINT_COUNT);
        writeBinary(directory, model);

        for (final var name : new String[]{"cameras.bin", "images.bin", "points3D.bin"}) {
            try (var loader = new COLMAPLoader(directory.resolve(name).toFile())) {
                assertPoints(model, readChunks(loader));
            }
        }
    }

    /**
     * Checks that a text file with other extension is read in the mode detected in its directory.
     *
     * @param directory temporary directory.
     * @throws Exception if the model cannot be written.
     */
    @Test
    void getStorageMode_whenUnrelatedFileGiven_detectsFromDirectory(@TempDir final Path directory)
            throws Exception {
        writeText(directory, newModel(POINT_COUNT));
        final var other = Files.writeString(directory.resolve("project.ini"), "x");

        try (var loader = new COLMAPLoader(other.toFile())) {
            assertEquals(COLMAPStorageMode.TEXT, loader.getStorageMode());
            assertEquals(POINT_COUNT, loader.getPointCount());
        }
    }

    /**
     * Generates a random model with one camera per COLMAP camera model, images with and without observations, and
     * points with tracks of different length, one of them empty.
     *
     * @param pointCount number of points.
     * @return model.
     */
    private static Model newModel(final int pointCount) {
        final var randomizer = new UniformRandomizer(new Random(SEED));
        final var model = new Model();
        model.cameraParams = new double[CAMERA_COUNT][];
        for (var c = 0; c < CAMERA_COUNT; c++) {
            final var parameterCount = COLMAPCameraModel.fromId(c).getParameterCount();
            final var params = new double[parameterCount];
            final var cameraModel = COLMAPCameraModel.fromId(c);
            final var single = cameraModel == COLMAPCameraModel.SIMPLE_PINHOLE
                    || cameraModel == COLMAPCameraModel.SIMPLE_RADIAL || cameraModel == COLMAPCameraModel.RADIAL
                    || cameraModel == COLMAPCameraModel.SIMPLE_RADIAL_FISHEYE
                    || cameraModel == COLMAPCameraModel.RADIAL_FISHEYE;
            final var focals = single ? SINGLE_FOCAL_PARAMETERS : TWO_FOCAL_PARAMETERS;
            for (var i = 0; i < parameterCount; i++) {
                params[i] = i < focals ? randomizer.nextDouble(MIN_LARGE, MAX_LARGE)
                    : randomizer.nextDouble(MIN_SMALL, MAX_SMALL);
            }
            model.cameraParams[c] = params;
        }
        // the pinhole camera has known parameters so that reprojections can be checked
        model.cameraParams[(int) PINHOLE_CAMERA_ID - 1] = new double[]{500.0, 510.0, 320.0, 240.0};

        model.points = new double[pointCount][AXES];
        model.colors = new int[pointCount][AXES];
        model.errors = new double[pointCount];
        final var trackImages = new List[pointCount];
        final var trackIndices = new List[pointCount];
        final var observationsX = new List[IMAGE_COUNT];
        final var observationsY = new List[IMAGE_COUNT];
        final var observationPoints = new List[IMAGE_COUNT];
        for (var i = 0; i < IMAGE_COUNT; i++) {
            observationsX[i] = new ArrayList<Double>();
            observationsY[i] = new ArrayList<Double>();
            observationPoints[i] = new ArrayList<Long>();
        }
        model.quaternions = new double[IMAGE_COUNT][];
        model.translations = new double[IMAGE_COUNT][];
        for (var i = 0; i < IMAGE_COUNT; i++) {
            final var q = new double[]{randomizer.nextDouble(0.1, 1.0), randomizer.nextDouble(-1.0, 1.0),
                    randomizer.nextDouble(-1.0, 1.0), randomizer.nextDouble(-1.0, 1.0)};
            final var norm = Math.sqrt(q[0] * q[0] + q[1] * q[1] + q[2] * q[2] + q[3] * q[3]);
            for (var k = 0; k < q.length; k++) {
                q[k] /= norm;
            }
            model.quaternions[i] = q;
            model.translations[i] = new double[]{randomizer.nextDouble(-0.5, 0.5), randomizer.nextDouble(-0.5, 0.5),
                    randomizer.nextDouble(5.0, 6.0)};
        }
        for (var p = 0; p < pointCount; p++) {
            for (var k = 0; k < AXES; k++) {
                model.points[p][k] = randomizer.nextDouble(-1.0, 1.0);
                model.colors[p][k] = randomizer.nextInt(0, MAX_COLOR);
            }
            model.errors[p] = randomizer.nextDouble(MIN_ERROR, MAX_ERROR);
            trackImages[p] = new ArrayList<Long>();
            trackIndices[p] = new ArrayList<Integer>();
            // point 0 has no track, the other ones are seen by the images that are not empty, at least one
            for (var i = 0; i < IMAGE_COUNT && p > 0; i++) {
                if (i != EMPTY_IMAGE && (i == p % EMPTY_IMAGE || (p + i) % 2 == 0)) {
                    final var pixel = project(model, i, model.points[p]);
                    trackImages[p].add(FIRST_IMAGE_ID + i);
                    trackIndices[p].add(observationPoints[i].size());
                    observationsX[i].add(pixel[0]);
                    observationsY[i].add(pixel[1]);
                    observationPoints[i].add(FIRST_POINT_ID + p);
                }
            }
        }
        model.imageObservationX = new double[IMAGE_COUNT][];
        model.imageObservationY = new double[IMAGE_COUNT][];
        model.imageObservationPoints = new long[IMAGE_COUNT][];
        for (var i = 0; i < IMAGE_COUNT; i++) {
            if (i != EMPTY_IMAGE) {
                // a keypoint without 3D point
                observationsX[i].add(randomizer.nextDouble(0.0, WIDTH));
                observationsY[i].add(randomizer.nextDouble(0.0, HEIGHT));
                observationPoints[i].add(-1L);
            }
            final var n = observationPoints[i].size();
            model.imageObservationX[i] = new double[n];
            model.imageObservationY[i] = new double[n];
            model.imageObservationPoints[i] = new long[n];
            for (var k = 0; k < n; k++) {
                model.imageObservationX[i][k] = (Double) observationsX[i].get(k);
                model.imageObservationY[i][k] = (Double) observationsY[i].get(k);
                model.imageObservationPoints[i][k] = (Long) observationPoints[i].get(k);
            }
        }
        model.trackImageIds = new long[pointCount][];
        model.trackIndices = new int[pointCount][];
        for (var p = 0; p < pointCount; p++) {
            final var n = trackImages[p].size();
            model.trackImageIds[p] = new long[n];
            model.trackIndices[p] = new int[n];
            for (var k = 0; k < n; k++) {
                model.trackImageIds[p][k] = (Long) trackImages[p].get(k);
                model.trackIndices[p][k] = (Integer) trackIndices[p].get(k);
            }
        }
        return model;
    }

    /**
     * Projects a point with the pinhole camera and the pose of an image of the model, as COLMAP does.
     *
     * @param model model.
     * @param image index of the image.
     * @param point world point.
     * @return pixel coordinates.
     */
    private static double[] project(final Model model, final int image, final double[] point) {
        final var r = rotation(model.quaternions[image]);
        final var t = model.translations[image];
        final var cam = new double[AXES];
        for (var row = 0; row < AXES; row++) {
            cam[row] = r[row][0] * point[0] + r[row][1] * point[1] + r[row][2] * point[2] + t[row];
        }
        final var params = model.cameraParams[(int) PINHOLE_CAMERA_ID - 1];
        return new double[]{params[0] * cam[0] / cam[2] + params[2], params[1] * cam[1] / cam[2] + params[3]};
    }

    /**
     * Gets the rotation matrix of a unit quaternion (w, x, y, z).
     *
     * @param q quaternion.
     * @return matrix.
     */
    private static double[][] rotation(final double[] q) {
        final var w = q[0];
        final var x = q[1];
        final var y = q[2];
        final var z = q[3];
        return new double[][]{
                {1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)},
                {2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)},
                {2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)}
        };
    }

    /**
     * Name of the image of the model.
     *
     * @param image index.
     * @return name.
     */
    private static String nameOf(final int image) {
        return image == 1 ? NAME_WITH_SPACES : "img" + image + ".jpg";
    }

    /**
     * Writes a text model with comments and blank lines.
     *
     * @param directory directory.
     * @param model     model.
     * @throws IOException if the files cannot be written.
     */
    private static void writeText(final Path directory, final Model model) throws IOException {
        final var cameras = new StringBuilder("# Camera list with one line of data per camera:\n\n");
        for (var c = 0; c < CAMERA_COUNT; c++) {
            cameras.append(c + 1).append(' ').append(COLMAPCameraModel.fromId(c).name()).append(' ').append(WIDTH)
                    .append(' ').append(HEIGHT);
            for (final var value : model.cameraParams[c]) {
                cameras.append(' ').append(value);
            }
            cameras.append('\n');
        }
        Files.writeString(directory.resolve("cameras.txt"), cameras);

        final var images = new StringBuilder("# Image list\n# second comment\n\n");
        for (var i = 0; i < IMAGE_COUNT; i++) {
            images.append(FIRST_IMAGE_ID + i);
            for (final var value : model.quaternions[i]) {
                images.append(' ').append(value);
            }
            for (final var value : model.translations[i]) {
                images.append(' ').append(value);
            }
            images.append(' ').append(PINHOLE_CAMERA_ID).append(' ').append(nameOf(i)).append('\n');
            final var x = model.imageObservationX[i];
            for (var k = 0; k < x.length; k++) {
                images.append(k > 0 ? " " : "").append(x[k]).append(' ').append(model.imageObservationY[i][k])
                        .append(' ').append(model.imageObservationPoints[i][k]);
            }
            images.append('\n');
            if (i == 0) {
                images.append("\n# comment between images\n");
            }
        }
        Files.writeString(directory.resolve("images.txt"), images, StandardCharsets.UTF_8);

        final var points = new StringBuilder("# 3D point list\n\n");
        for (var p = 0; p < model.points.length; p++) {
            points.append(FIRST_POINT_ID + p);
            for (final var value : model.points[p]) {
                points.append(' ').append(value);
            }
            for (final var value : model.colors[p]) {
                points.append(' ').append(value);
            }
            points.append(' ').append(model.errors[p]);
            for (var k = 0; k < model.trackImageIds[p].length; k++) {
                points.append(' ').append(model.trackImageIds[p][k]).append(' ').append(model.trackIndices[p][k]);
            }
            points.append('\n');
        }
        Files.writeString(directory.resolve("points3D.txt"), points);
    }

    /**
     * Writes a binary model.
     *
     * @param directory directory.
     * @param model     model.
     * @throws IOException if the files cannot be written.
     */
    private static void writeBinary(final Path directory, final Model model) throws IOException {
        var buffer = ByteBuffer.allocate(CAMERAS_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(CAMERA_COUNT);
        for (var c = 0; c < CAMERA_COUNT; c++) {
            buffer.putInt(c + 1).putInt(c).putLong(WIDTH).putLong(HEIGHT);
            for (final var value : model.cameraParams[c]) {
                buffer.putDouble(value);
            }
        }
        save(directory.resolve("cameras.bin"), buffer);

        buffer = ByteBuffer.allocate(IMAGES_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(IMAGE_COUNT);
        for (var i = 0; i < IMAGE_COUNT; i++) {
            buffer.putInt((int) (FIRST_IMAGE_ID + i));
            for (final var value : model.quaternions[i]) {
                buffer.putDouble(value);
            }
            for (final var value : model.translations[i]) {
                buffer.putDouble(value);
            }
            buffer.putInt((int) PINHOLE_CAMERA_ID).put(nameOf(i).getBytes(StandardCharsets.UTF_8)).put((byte) 0);
            final var x = model.imageObservationX[i];
            buffer.putLong(x.length);
            for (var k = 0; k < x.length; k++) {
                buffer.putDouble(x[k]).putDouble(model.imageObservationY[i][k])
                        .putLong(model.imageObservationPoints[i][k]);
            }
        }
        save(directory.resolve("images.bin"), buffer);

        buffer = ByteBuffer.allocate(POINTS_BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);
        buffer.putLong(model.points.length);
        for (var p = 0; p < model.points.length; p++) {
            buffer.putLong(FIRST_POINT_ID + p);
            for (final var value : model.points[p]) {
                buffer.putDouble(value);
            }
            for (final var value : model.colors[p]) {
                buffer.put((byte) value);
            }
            buffer.putDouble(model.errors[p]).putLong(model.trackImageIds[p].length);
            for (var k = 0; k < model.trackImageIds[p].length; k++) {
                buffer.putInt((int) model.trackImageIds[p][k]).putInt(model.trackIndices[p][k]);
            }
        }
        save(directory.resolve("points3D.bin"), buffer);
    }

    /**
     * Saves the content of a buffer.
     *
     * @param file   file.
     * @param buffer buffer with the data written.
     * @throws IOException if the file cannot be written.
     */
    private static void save(final Path file, final ByteBuffer buffer) throws IOException {
        Files.write(file, Arrays.copyOf(buffer.array(), buffer.position()));
    }

    /**
     * Writes the three text files of a model from literal contents.
     *
     * @param directory directory.
     * @param cameras   content of cameras.txt.
     * @param images    content of images.txt.
     * @param points    content of points3D.txt.
     * @throws IOException if the files cannot be written.
     */
    private static void writeTextFiles(final Path directory, final String cameras, final String images,
                                       final String points) throws IOException {
        Files.writeString(directory.resolve("cameras.txt"), cameras);
        Files.writeString(directory.resolve("images.txt"), images);
        Files.writeString(directory.resolve("points3D.txt"), points);
    }

    /**
     * Reads all the chunks of a loader.
     *
     * @param loader loader.
     * @return chunks.
     * @throws Exception if loading fails.
     */
    private static List<DataChunk> readChunks(final COLMAPLoader loader) throws Exception {
        final var chunks = new ArrayList<DataChunk>();
        final var iterator = loader.load();
        while (iterator.hasNext()) {
            chunks.add(iterator.next());
        }
        return chunks;
    }

    /**
     * Reads all the images of a loader.
     *
     * @param loader loader.
     * @return images.
     * @throws Exception if reading fails.
     */
    private static List<SfMImage> readImages(final COLMAPLoader loader) throws Exception {
        final var images = new ArrayList<SfMImage>();
        try (var iterator = loader.images()) {
            while (iterator.hasNext()) {
                images.add(iterator.next());
            }
        }
        return images;
    }

    /**
     * Reads all the tracks of a loader.
     *
     * @param loader loader.
     * @return tracks.
     * @throws Exception if reading fails.
     */
    private static List<SfMTrack> readTracks(final COLMAPLoader loader) throws Exception {
        final var tracks = new ArrayList<SfMTrack>();
        try (var iterator = loader.tracks()) {
            while (iterator.hasNext()) {
                tracks.add(iterator.next());
            }
        }
        return tracks;
    }

    /**
     * Creates a directory with a text model.
     *
     * @param parent parent directory.
     * @param model  model.
     * @return directory.
     * @throws IOException if the files cannot be written.
     */
    private static Path textDirectory(final Path parent, final Model model) throws IOException {
        final var directory = Files.createDirectories(parent.resolve("text"));
        writeText(directory, model);
        return directory;
    }

    /**
     * Creates a directory with a binary model.
     *
     * @param parent parent directory.
     * @param model  model.
     * @return directory.
     * @throws IOException if the files cannot be written.
     */
    private static Path binaryDirectory(final Path parent, final Model model) throws IOException {
        final var directory = Files.createDirectories(parent.resolve("binary"));
        writeBinary(directory, model);
        return directory;
    }

    /**
     * Checks the images read against the model.
     *
     * @param model  model.
     * @param images images read.
     */
    private static void assertImages(final Model model, final List<SfMImage> images) {
        assertEquals(IMAGE_COUNT, images.size());
        for (var i = 0; i < IMAGE_COUNT; i++) {
            final var image = images.get(i);
            assertEquals(FIRST_IMAGE_ID + i, image.getId());
            assertEquals(nameOf(i), image.getName());
            assertEquals(PINHOLE_CAMERA_ID, image.getCameraId());
            assertArrayEquals(model.imageObservationX[i], image.getObservationX());
            assertArrayEquals(model.imageObservationY[i], image.getObservationY());
            assertArrayEquals(model.imageObservationPoints[i], image.getObservationPointIds());

            // R C + t = 0
            final var r = rotation(model.quaternions[i]);
            final var center = image.getCenter();
            final var c = new double[]{center.getInhomX(), center.getInhomY(), center.getInhomZ()};
            for (var row = 0; row < AXES; row++) {
                assertEquals(-model.translations[i][row],
                        r[row][0] * c[0] + r[row][1] * c[1] + r[row][2] * c[2], POSE_TOLERANCE);
            }
        }
    }

    /**
     * Checks that every observation of the images reprojects exactly its 3D point.
     *
     * @param loader loader of the model.
     * @param model  model.
     * @throws Exception if reading fails.
     */
    private static void assertReprojection(final COLMAPLoader loader, final Model model) throws Exception {
        final var camera = loader.getCamera(PINHOLE_CAMERA_ID);
        var checked = 0;
        for (final var image : readImages(loader)) {
            final var pinhole = image.toPinholeCamera(camera);
            for (var k = 0; k < image.getObservationCount(); k++) {
                final var pointId = image.getObservationPointIds()[k];
                if (pointId < 0) {
                    continue;
                }
                final var p = model.points[(int) (pointId - FIRST_POINT_ID)];
                final var projected = new InhomogeneousPoint2D();
                pinhole.project(new InhomogeneousPoint3D(p[0], p[1], p[2]), projected);
                assertEquals(image.getObservationX()[k], projected.getInhomX(), PIXEL_TOLERANCE);
                assertEquals(image.getObservationY()[k], projected.getInhomY(), PIXEL_TOLERANCE);
                checked++;
            }
        }
        assertTrue(checked > POINT_COUNT);
    }

    /**
     * Checks the cameras read against the model.
     *
     * @param model   model.
     * @param cameras cameras read.
     */
    private static void assertCameras(final Model model, final List<SfMCamera> cameras) {
        assertEquals(CAMERA_COUNT, cameras.size());
        for (var c = 0; c < CAMERA_COUNT; c++) {
            final var camera = cameras.get(c);
            assertEquals(c + 1, camera.getId());
            assertEquals(COLMAPCameraModel.fromId(c).name(), camera.getModelName());
            assertEquals(WIDTH, camera.getWidth());
            assertEquals(HEIGHT, camera.getHeight());
            assertArrayEquals(model.cameraParams[c], camera.getRawParameters());
            assertEquals(c != COLMAPCameraModel.RAD_TAN_THIN_PRISM_FISHEYE.getId(), camera.isRepresentable());
        }
        assertEquals(PINHOLE_FX, cameras.get(1).getIntrinsics().getHorizontalFocalLength());
    }

    /**
     * Removes bytes from the end of a file.
     *
     * @param file file.
     * @param cut  number of bytes to remove.
     * @throws IOException if the file cannot be rewritten.
     */
    private static void truncate(final Path file, final int cut) throws IOException {
        final var bytes = Files.readAllBytes(file);
        Files.write(file, Arrays.copyOf(bytes, bytes.length - cut));
    }

    /**
     * Checks the points of the chunks against the model.
     *
     * @param model  model.
     * @param chunks chunks loaded.
     */
    private static void assertPoints(final Model model, final List<DataChunk> chunks) {
        var index = 0;
        for (final var chunk : chunks) {
            assertEquals(PrimitiveType.POINTS, chunk.getPrimitiveType());
            final var coordinates = chunk.getVerticesCoordinatesData();
            final var colors = chunk.getColorData();
            final var count = coordinates.length / 3;
            assertEquals(AXES, chunk.getColorComponents());
            assertEquals(2, chunk.getVertexAttributes().size());
            final var errors = chunk.getVertexAttributes().get(0);
            final var lengths = chunk.getVertexAttributes().get(1);
            assertEquals(SfMLoader.ERROR_ATTRIBUTE, errors.getName());
            assertEquals(SfMLoader.TRACK_LENGTH_ATTRIBUTE, lengths.getName());
            for (var i = 0; i < count; i++, index++) {
                for (var k = 0; k < AXES; k++) {
                    assertEquals(model.points[index][k], coordinates[3 * i + k], FLOAT_TOLERANCE);
                    assertEquals(model.colors[index][k], colors[3 * i + k]);
                }
                assertEquals(model.errors[index], errors.getValues()[i], FLOAT_TOLERANCE);
                assertEquals(model.trackImageIds[index].length, lengths.getValues()[i]);
            }
        }
        assertEquals(model.points.length, index);
    }

    /**
     * Checks the tracks read against the model.
     *
     * @param model  model.
     * @param tracks tracks read.
     */
    private static void assertTracks(final Model model, final List<SfMTrack> tracks) {
        assertEquals(model.points.length, tracks.size());
        for (var p = 0; p < tracks.size(); p++) {
            final var track = tracks.get(p);
            assertEquals(FIRST_POINT_ID + p, track.getPointId());
            assertTrue(track.hasCoordinates());
            assertEquals(model.points[p][0], track.getX(), 0.0);
            assertEquals(model.points[p][1], track.getY(), 0.0);
            assertEquals(model.points[p][2], track.getZ(), 0.0);
            assertEquals(model.colors[p][0], track.getRed());
            assertEquals(model.colors[p][1], track.getGreen());
            assertEquals(model.colors[p][2], track.getBlue());
            assertEquals(model.errors[p], track.getError());
            assertEquals(model.trackImageIds[p].length, track.getLength());
            assertArrayEquals(model.trackImageIds[p], track.getImageIds());
            assertArrayEquals(model.trackIndices[p], track.getPoint2DIndices());
        }
        assertEquals(0, tracks.get(0).getLength());
    }

    /**
     * Test model of a reconstruction, written in text and binary form.
     */
    private static final class Model {

        /**
         * Parameters of each camera.
         */
        private double[][] cameraParams;

        /**
         * Quaternions (w, x, y, z) of the images.
         */
        private double[][] quaternions;

        /**
         * Translations of the images.
         */
        private double[][] translations;

        /**
         * Horizontal coordinates of the observations of each image.
         */
        private double[][] imageObservationX;

        /**
         * Vertical coordinates of the observations of each image.
         */
        private double[][] imageObservationY;

        /**
         * Identifiers of the points of the observations of each image.
         */
        private long[][] imageObservationPoints;

        /**
         * Coordinates of the points.
         */
        private double[][] points;

        /**
         * Colours of the points.
         */
        private int[][] colors;

        /**
         * Errors of the points.
         */
        private double[] errors;

        /**
         * Identifiers of the images of the track of each point.
         */
        private long[][] trackImageIds;

        /**
         * Indices of the keypoints of the track of each point.
         */
        private int[][] trackIndices;
    }
}
