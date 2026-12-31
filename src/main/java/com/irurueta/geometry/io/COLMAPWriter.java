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

import com.irurueta.geometry.io.internal.core.GeometryFeatures;
import com.irurueta.geometry.io.internal.core.SRGBColors;
import com.irurueta.geometry.io.internal.sfm.COLMAPCameraModel;
import java.io.BufferedInputStream;
import java.io.BufferedWriter;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Writes the structure-from-motion data of any {@link SfMReader} (COLMAP, NVM, Bundler, Meshroom or E57) as a COLMAP
 * sparse model: the files {@code cameras}, {@code images} and {@code points3D}, in text or binary form
 * ({@link COLMAPStorageMode}), inside a directory.
 * <p>
 * Ids are kept when they fit the types of COLMAP (camera ids are positive 32-bit integers, image ids are positive
 * unsigned 32-bit values and point ids are non-negative) and are renumbered otherwise: cameras and images from 1 in
 * the order of the source and points from 1 in the order of their tracks.
 * <p>
 * COLMAP stores the observations of each image, while NVM, Bundler and Meshroom store them for each point. When the
 * source has no per-image observations ({@link SfMReader#hasImageObservations()} is false) the observations are
 * sorted on disk with a counting sort: a first pass over the tracks counts the observations of each image, a second
 * one writes the points and puts each observation in its slot of a temporary file, and a third one writes the images
 * reading the slots in order. The time is linear and the memory is proportional to the number of images only.
 * <p>
 * A source without tracks (e.g. E57) writes its points with empty tracks, with the origin of the reader added back.
 * A source whose tracks do not hold the coordinates of the points (e.g. {@link COLMAPReader}) gets them from the
 * points chunks of the reader, which keep the precision of a {@code float} relative to the origin of the reader.
 * <p>
 * Camera models of the source that COLMAP cannot hold are converted to the closest COLMAP model, and
 * {@link GeometryFeature#LENS_DISTORTION} is reported as lost. Cameras whose size is unknown in the source (0) get
 * the size set with {@link #setDefaultImageSize(int, int)}; without it, writing fails with a
 * {@link GeometryDataException}. The features that COLMAP cannot hold (normals, triangles, names, extra attributes
 * other than {@code error} and {@code track_length}, alpha, ...) of the points chunks of a source without tracks are
 * reported as lost. Rigs and frames are not written.
 * <p>
 * Numbers of text files are written with {@link Double#toString(double)}, so they are read back exactly. Colours are
 * written in the range 0 to 255. A point without known error ({@code NaN}) gets the error -1 of COLMAP.
 * <p>
 * Only the points of the source are written, so the simplifier set with {@link #setSimplifier(ChunkSimplifier)} has no
 * effect.
 */
public class COLMAPWriter extends GeometryWriter {

    /**
     * Default storage mode.
     */
    public static final COLMAPStorageMode DEFAULT_STORAGE_MODE = COLMAPStorageMode.BINARY;

    /**
     * Text used in error messages to introduce a camera model.
     */
    private static final String OF_MODEL = " of model ";

    /**
     * Base name of the file of cameras.
     */
    private static final String CAMERAS = "cameras";

    /**
     * Base name of the file of images.
     */
    private static final String IMAGES = "images";

    /**
     * Base name of the file of points.
     */
    private static final String POINTS = "points3D";

    /**
     * Prefix of the temporary files.
     */
    private static final String TEMPORARY_PREFIX = "colmap-writer-";

    /**
     * Suffix of the temporary files.
     */
    private static final String TEMPORARY_SUFFIX = ".tmp";

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Beginning of the messages about a camera.
     */
    private static final String CAMERA = "Camera ";

    /**
     * End of the messages about a camera that cannot be written.
     */
    private static final String CANNOT_BE_WRITTEN = " cannot be written as a COLMAP camera";

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Error of a point whose error is unknown, as COLMAP stores it.
     */
    private static final double UNKNOWN_ERROR = -1.0;

    /**
     * Size in bytes of an observation in the temporary file: x, y and point id.
     */
    private static final int OBSERVATION_BYTES = 24;

    /**
     * Size in bytes of the buffers of the binary files.
     */
    private static final int BUFFER_SIZE = 65536;

    /**
     * Maximum id of a camera.
     */
    private static final long MAX_CAMERA_ID = Integer.MAX_VALUE;

    /**
     * Maximum id of an image (the maximum unsigned 32-bit value is reserved by COLMAP as invalid).
     */
    private static final long MAX_IMAGE_ID = 0xFFFFFFFEL;

    /**
     * Minimum change of progress that is notified.
     */
    private static final float PROGRESS_DELTA = 0.01f;

    /**
     * Initial capacity of the array of image ids.
     */
    private static final int INITIAL_CAPACITY = 16;

    /**
     * Reader of the source to be written.
     */
    private final SfMReader source;

    /**
     * Directory where the model is written.
     */
    private final File directory;

    /**
     * Storage mode.
     */
    private COLMAPStorageMode storageMode = DEFAULT_STORAGE_MODE;

    /**
     * Width given to the cameras whose size is unknown.
     */
    private int defaultImageWidth;

    /**
     * Height given to the cameras whose size is unknown.
     */
    private int defaultImageHeight;

    /**
     * Constructor.
     *
     * @param source    reader of the source to be written.
     * @param directory directory where the model is written. It is created if it does not exist.
     */
    public COLMAPWriter(final SfMReader source, final File directory) {
        super(source, null);
        this.source = source;
        this.directory = directory;
    }

    /**
     * Constructor.
     *
     * @param source    reader of the source to be written.
     * @param directory directory where the model is written. It is created if it does not exist.
     * @param listener  listener to be notified of progress changes and lost features.
     */
    public COLMAPWriter(final SfMReader source, final File directory, final GeometryWriterListener listener) {
        super(source, null, listener);
        this.source = source;
        this.directory = directory;
    }

    /**
     * Gets the directory where the model is written.
     *
     * @return directory.
     */
    public File getDirectory() {
        return directory;
    }

    /**
     * Gets the storage mode.
     *
     * @return storage mode ({@link #DEFAULT_STORAGE_MODE} by default).
     */
    public COLMAPStorageMode getStorageMode() {
        return storageMode;
    }

    /**
     * Sets the storage mode.
     *
     * @param storageMode storage mode.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if the mode is null.
     */
    public void setStorageMode(final COLMAPStorageMode storageMode) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (storageMode == null) {
            throw new IllegalArgumentException("storageMode must not be null");
        }
        this.storageMode = storageMode;
    }

    /**
     * Gets the width given to the cameras whose size is unknown.
     *
     * @return width in pixels, 0 (default) if there is none.
     */
    public int getDefaultImageWidth() {
        return defaultImageWidth;
    }

    /**
     * Gets the height given to the cameras whose size is unknown.
     *
     * @return height in pixels, 0 (default) if there is none.
     */
    public int getDefaultImageHeight() {
        return defaultImageHeight;
    }

    /**
     * Sets the size given to the cameras whose size is unknown, which COLMAP needs.
     *
     * @param width  width in pixels, 0 for none.
     * @param height height in pixels, 0 for none.
     * @throws LockedException          if this writer is locked.
     * @throws IllegalArgumentException if a size is negative.
     */
    public void setDefaultImageSize(final int width, final int height) throws LockedException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (width < 0 || height < 0) {
            throw new IllegalArgumentException("width and height must not be negative");
        }
        defaultImageWidth = width;
        defaultImageHeight = height;
    }

    /**
     * Indicates if this writer is ready because a reader and a directory have been provided.
     *
     * @return true if ready.
     */
    @Override
    public boolean isReady() {
        return source != null && directory != null;
    }

    /**
     * Writes the model of the source in the directory.
     *
     * @throws GeometryDataException if the source cannot be read or written, a camera has no size, or a feature is
     *                               lost and this writer is strict ({@link LostDataException}).
     * @throws IOException           if an I/O error occurs, or an output file is the file read by the reader.
     * @throws NotReadyException     if this writer is not ready.
     * @throws LockedException       if this writer is locked.
     */
    @Override
    public void write() throws GeometryDataException, IOException, NotReadyException, LockedException {
        checkCanWrite();
        runWriting(() -> new Job().run());
    }

    /**
     * Cameras are always written, so this writer holds them.
     *
     * @return true.
     */
    @Override
    protected boolean holdsCameras() {
        return true;
    }

    /**
     * Textures are not part of the model, so there is nothing to process.
     *
     * @param texture     reference to texture.
     * @param textureFile file where texture is temporarily copied.
     */
    @Override
    protected void processTextureFile(final Texture texture, final File textureFile) {
        // no action: textures are lost
    }

    /**
     * Gets the file of the model for the current storage mode.
     *
     * @param baseName base name of the file.
     * @return file.
     */
    private File modelFile(final String baseName) {
        return new File(directory, baseName + storageMode.getExtension());
    }

    /**
     * Computes the pose of an image as COLMAP stores it.
     *
     * @param image image.
     * @return quaternion (w, x, y, z) of the rotation and translation, with {@code X_cam = R X + t}.
     */
    private static double[] poseOf(final SfMImage image) {
        final var q = image.getRotation();
        final var norm = Math.sqrt(q.getA() * q.getA() + q.getB() * q.getB() + q.getC() * q.getC()
                + q.getD() * q.getD());
        final var w = q.getA() / norm;
        final var x = q.getB() / norm;
        final var y = q.getC() / norm;
        final var z = q.getD() / norm;
        final var cx = image.getCenter().getInhomX();
        final var cy = image.getCenter().getInhomY();
        final var cz = image.getCenter().getInhomZ();
        final var r00 = 1.0 - 2.0 * (y * y + z * z);
        final var r01 = 2.0 * (x * y - z * w);
        final var r02 = 2.0 * (x * z + y * w);
        final var r10 = 2.0 * (x * y + z * w);
        final var r11 = 1.0 - 2.0 * (x * x + z * z);
        final var r12 = 2.0 * (y * z - x * w);
        final var r20 = 2.0 * (x * z - y * w);
        final var r21 = 2.0 * (y * z + x * w);
        final var r22 = 1.0 - 2.0 * (x * x + y * y);
        final var tx = -(r00 * cx + r01 * cy + r02 * cz);
        final var ty = -(r10 * cx + r11 * cy + r12 * cz);
        final var tz = -(r20 * cx + r21 * cy + r22 * cz);
        return new double[]{w, x, y, z, tx, ty, tz};
    }

    /**
     * Camera as it is written.
     *
     * @param id         id written.
     * @param modelName  model name of text files.
     * @param modelId    model id of binary files.
     * @param width      width in pixels.
     * @param height     height in pixels.
     * @param parameters parameters of the model.
     */
    private record CameraEntry(long id, String modelName, int modelId, int width, int height, double[] parameters) {
    }

    /**
     * State of one writing.
     */
    private final class Job {

        /**
         * Indicates if the files are binary.
         */
        private final boolean binary = storageMode == COLMAPStorageMode.BINARY;

        /**
         * Ids of the cameras of the source mapped to the ids written.
         */
        private final Map<Long, Long> cameraIds = new HashMap<>();

        /**
         * Cameras to be written.
         */
        private final List<CameraEntry> cameraEntries = new ArrayList<>();

        /**
         * Index of the images in the order of the source, by id.
         */
        private final Map<Long, Integer> imageIndex = new HashMap<>();

        /**
         * Files created, deleted when writing fails.
         */
        private final List<File> outputs = new ArrayList<>();

        /**
         * Ids of the images of the source in order.
         */
        private long[] imageIds = new long[INITIAL_CAPACITY];

        /**
         * Number of images.
         */
        private int imageCount;

        /**
         * True to write the ids of the images as they are.
         */
        private boolean keepImageIds;

        /**
         * True when the observations are sorted on disk.
         */
        private boolean sorting;

        /**
         * True when the ids of the points are replaced by a sequence.
         */
        private boolean renumberPoints;

        /**
         * Number of observations of each image (sorting only).
         */
        private int[] counts;

        /**
         * Position of the first observation of each image in the temporary file (sorting only).
         */
        private long[] starts;

        /**
         * Number of observations stored for each image (sorting only).
         */
        private int[] cursors;

        /**
         * Temporary file of the observations (sorting only).
         */
        private File observationFile;

        /**
         * Temporary file with the coordinates of the points, when the tracks do not hold them.
         */
        private File coordinatesFile;

        /**
         * Units of work done.
         */
        private long done;

        /**
         * Units of work in total.
         */
        private long total;

        /**
         * Last progress notified.
         */
        private float lastProgress;

        /**
         * Writes the model.
         *
         * @throws GeometryIOException   if reading or writing fails.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the reader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        void run() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
            for (final var name : new String[]{CAMERAS, IMAGES, POINTS}) {
                if (isReaderFile(modelFile(name))) {
                    throw new IOException("The output file is the file read by the reader");
                }
            }
            Files.createDirectories(directory.toPath());

            var finished = false;
            try {
                prepareCameras();
                scanImages();
                sorting = source.hasTracks() && !source.hasImageObservations();
                final var pointCount = source.getPointCount();
                total = imageCount + pointCount * (sorting ? 2 : 1);
                if (source.hasTracks() && tracksNeedCoordinates()) {
                    stageCoordinates();
                }

                writeCameras();
                if (sorting) {
                    countObservations();
                    writePoints();
                    writeImages();
                } else {
                    writeImages();
                    writePoints();
                }
                finished = true;
            } finally {
                deleteTemporary(observationFile);
                deleteTemporary(coordinatesFile);
                if (!finished) {
                    for (final var output : outputs) {
                        Files.deleteIfExists(output.toPath());
                    }
                }
            }
        }

        /**
         * Converts the cameras of the source to the ones to be written.
         *
         * @throws GeometryIOException   if a camera cannot be written.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the reader is not ready.
         */
        private void prepareCameras() throws GeometryIOException, IOException, NotReadyException {
            final var cameras = source.getCameras();
            var keep = true;
            for (final var camera : cameras) {
                if (camera.getId() < 1 || camera.getId() > MAX_CAMERA_ID) {
                    keep = false;
                }
            }
            var next = 1L;
            for (final var camera : cameras) {
                final var id = keep ? camera.getId() : next++;
                cameraIds.put(camera.getId(), id);
                cameraEntries.add(toEntry(camera, id));
            }
        }

        /**
         * Converts a camera to the model that COLMAP holds.
         *
         * @param camera camera of the source.
         * @param id     id to be written.
         * @return camera to be written.
         * @throws GeometryDataException if the camera has no size, or cannot be held by COLMAP.
         */
        private CameraEntry toEntry(final SfMCamera camera, final long id) throws GeometryDataException {
            final var width = camera.getWidth() > 0 ? camera.getWidth() : defaultImageWidth;
            final var height = camera.getHeight() > 0 ? camera.getHeight() : defaultImageHeight;
            if (width <= 0 || height <= 0) {
                throw new GeometryDataException(CAMERA + camera.getId()
                        + " has no image size: set a default one with setDefaultImageSize");
            }
            if (!camera.isRepresentable()) {
                return rawEntry(camera, id, width, height);
            }

            final var sized = new SfMCamera(camera.getId(), camera.getModelName(), width, height,
                    camera.getIntrinsics(), camera.getDistortion(), camera.getRawParameters());
            try {
                final var model = COLMAPCameraModel.closestTo(sized);
                if (COLMAPCameraModel.isApproximated(sized)) {
                    reportLost(GeometryFeature.LENS_DISTORTION);
                }
                return new CameraEntry(id, model.name(), model.getId(), width, height, model.toParameters(sized));
            } catch (final IllegalArgumentException e) {
                throw new GeometryDataException(CAMERA + camera.getId() + CANNOT_BE_WRITTEN, e);
            }
        }

        /**
         * Gets the entry of a camera that is not representable, whose raw parameters are kept.
         *
         * @param camera camera of the source.
         * @param id     id to be written.
         * @param width  width to be written.
         * @param height height to be written.
         * @return camera to be written.
         * @throws GeometryDataException if the camera is not of a model of COLMAP.
         */
        private CameraEntry rawEntry(final SfMCamera camera, final long id, final int width, final int height)
                throws GeometryDataException {
            final var raw = camera.getRawParameters().clone();
            final var name = camera.getModelName();
            final var model = COLMAPCameraModel.fromName(name);
            if (model != null && raw.length == model.getParameterCount()) {
                return new CameraEntry(id, name, model.getId(), width, height, raw);
            }
            try {
                if (name.startsWith(COLMAPCameraModel.UNKNOWN_PREFIX)) {
                    final var modelId = Integer.parseInt(name.substring(COLMAPCameraModel.UNKNOWN_PREFIX.length()));
                    return new CameraEntry(id, name, modelId, width, height, raw);
                }
            } catch (final NumberFormatException e) {
                throw new GeometryDataException(CAMERA + camera.getId() + OF_MODEL + name + CANNOT_BE_WRITTEN, e);
            }
            throw new GeometryDataException(CAMERA + camera.getId() + OF_MODEL + name + CANNOT_BE_WRITTEN);
        }

        /**
         * Reads the ids of the images of the source.
         *
         * @throws GeometryIOException if the images cannot be read.
         * @throws IOException         if an I/O error occurs.
         * @throws NotReadyException   if the reader is not ready.
         */
        private void scanImages() throws GeometryIOException, IOException, NotReadyException {
            try (var images = source.images()) {
                while (images.hasNext()) {
                    final var id = images.next().getId();
                    if (imageCount == imageIds.length) {
                        imageIds = Arrays.copyOf(imageIds, imageCount * 2);
                    }
                    imageIds[imageCount] = id;
                    imageIndex.put(id, imageCount);
                    imageCount++;
                }
            }
            keepImageIds = true;
            for (var i = 0; i < imageCount; i++) {
                if (imageIds[i] < 1 || imageIds[i] > MAX_IMAGE_ID) {
                    keepImageIds = false;
                }
            }
        }

        /**
         * Finds the index of an image.
         *
         * @param id id of the image in the source.
         * @return index in the order of the source.
         * @throws GeometryDataException if there is no such image.
         */
        private int indexOf(final long id) throws GeometryDataException {
            final var index = imageIndex.get(id);
            if (index == null) {
                throw new GeometryDataException("A track refers to the unknown image " + id);
            }
            return index;
        }

        /**
         * Gets the id to be written of an image.
         *
         * @param index index in the order of the source.
         * @return id.
         */
        private long imageId(final int index) {
            return keepImageIds ? imageIds[index] : index + 1L;
        }

        /**
         * Indicates whether the tracks of the source lack the coordinates of their points.
         *
         * @return true if the coordinates must be taken from the points chunks.
         * @throws GeometryIOException if the tracks cannot be read.
         * @throws IOException         if an I/O error occurs.
         * @throws NotReadyException   if the reader is not ready.
         */
        private boolean tracksNeedCoordinates() throws GeometryIOException, IOException, NotReadyException {
            try (var tracks = source.tracks()) {
                return tracks.hasNext() && !tracks.next().hasCoordinates();
            }
        }

        /**
         * Stores the coordinates of the points from the chunks of the reader, with the origin added back.
         *
         * @throws GeometryIOException   if the points cannot be read.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the reader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        private void stageCoordinates() throws GeometryIOException, IOException, NotReadyException,
                NotAvailableException {
            coordinatesFile = File.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, directory);
            try (var out = new BinaryOutput(coordinatesFile)) {
                final var iterator = source.read();
                while (iterator.hasNext()) {
                    final var chunk = iterator.next();
                    final var origin = source.getOrigin();
                    final var coordinates = chunk.getVerticesCoordinatesData();
                    for (var i = 0; i + AXES <= coordinates.length; i += AXES) {
                        out.putDouble(coordinates[i] + origin[0]);
                        out.putDouble(coordinates[i + 1] + origin[1]);
                        out.putDouble(coordinates[i + 2] + origin[2]);
                    }
                }
            }
        }

        /**
         * Counts the observations of each image and prepares the slots of the temporary file.
         *
         * @throws GeometryIOException if the tracks cannot be read.
         * @throws IOException         if an I/O error occurs.
         * @throws NotReadyException   if the reader is not ready.
         */
        private void countObservations() throws GeometryIOException, IOException, NotReadyException {
            counts = new int[imageCount];
            try (var tracks = source.tracks()) {
                while (tracks.hasNext()) {
                    final var track = tracks.next();
                    if (track.getPointId() < 0) {
                        renumberPoints = true;
                    }
                    for (final var imageId : track.getImageIds()) {
                        counts[indexOf(imageId)]++;
                    }
                    advance(1);
                }
            }
            starts = new long[imageCount];
            var position = 0L;
            for (var i = 0; i < imageCount; i++) {
                starts[i] = position;
                position += counts[i];
            }
            cursors = new int[imageCount];
        }

        /**
         * Writes the file of cameras.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void writeCameras() throws IOException {
            final var file = modelFile(CAMERAS);
            outputs.add(file);
            if (binary) {
                try (var out = new BinaryOutput(file)) {
                    out.putLong(cameraEntries.size());
                    for (final var camera : cameraEntries) {
                        out.putInt((int) camera.id());
                        out.putInt(camera.modelId());
                        out.putLong(camera.width());
                        out.putLong(camera.height());
                        for (final var parameter : camera.parameters()) {
                            out.putDouble(parameter);
                        }
                    }
                }
                return;
            }
            try (var out = newTextWriter(file)) {
                out.write("# Camera list with one line of data per camera:\n");
                out.write("#   CAMERA_ID, MODEL, WIDTH, HEIGHT, PARAMS[]\n");
                out.write("# Number of cameras: " + cameraEntries.size() + "\n");
                for (final var camera : cameraEntries) {
                    final var line = new StringBuilder();
                    line.append(camera.id()).append(' ').append(camera.modelName()).append(' ')
                            .append(camera.width()).append(' ').append(camera.height());
                    for (final var parameter : camera.parameters()) {
                        line.append(' ').append(parameter);
                    }
                    out.write(line.append('\n').toString());
                }
            }
        }

        /**
         * Writes the file of images.
         *
         * @throws GeometryIOException if the images cannot be read.
         * @throws IOException         if an I/O error occurs.
         * @throws NotReadyException   if the reader is not ready.
         */
        private void writeImages() throws GeometryIOException, IOException, NotReadyException {
            final var file = modelFile(IMAGES);
            outputs.add(file);
            try (var images = source.images();
                 var observations = sorting ? new ObservationInput(observationFile) : null;
                 var out = new ImageOutput(file)) {
                var index = 0;
                while (images.hasNext()) {
                    final var image = images.next();
                    if (index >= imageCount || image.getId() != imageIds[index]) {
                        throw new GeometryDataException("The images of the source changed while writing");
                    }
                    final var cameraId = cameraIds.get(image.getCameraId());
                    if (cameraId == null) {
                        throw new GeometryDataException("Image " + image.getId() + " refers to the unknown camera "
                                + image.getCameraId());
                    }
                    final var count = sorting ? counts[index] : image.getObservationCount();
                    out.begin(imageId(index), image, cameraId, count);
                    for (var i = 0; i < count; i++) {
                        if (sorting) {
                            out.observation(observations.readDouble(), observations.readDouble(),
                                    observations.readLong());
                        } else {
                            out.observation(image.getObservationX()[i], image.getObservationY()[i],
                                    image.getObservationPointIds()[i]);
                        }
                    }
                    out.end();
                    index++;
                    advance(1);
                }
                out.finish(imageCount);
            }
        }

        /**
         * Writes the file of points.
         *
         * @throws GeometryIOException   if the points cannot be read.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the reader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        private void writePoints() throws GeometryIOException, IOException, NotReadyException, NotAvailableException {
            final var file = modelFile(POINTS);
            outputs.add(file);
            if (sorting) {
                observationFile = File.createTempFile(TEMPORARY_PREFIX, TEMPORARY_SUFFIX, directory);
            }
            try (var out = new PointOutput(file);
                 var channel = sorting ? FileChannel.open(observationFile.toPath(), StandardOpenOption.WRITE) : null;
                 var staged = coordinatesFile != null ? new ObservationInput(coordinatesFile) : null) {
                if (source.hasTracks()) {
                    writeTracks(out, channel, staged);
                } else {
                    writeChunks(out);
                }
                out.finish();
            }
        }

        /**
         * Writes the points of the tracks.
         *
         * @param out     output.
         * @param channel channel of the temporary file of observations, null if they are not sorted.
         * @param staged  coordinates stored apart, null if the tracks hold them.
         * @throws GeometryIOException if the tracks cannot be read.
         * @throws IOException         if an I/O error occurs.
         * @throws NotReadyException   if the reader is not ready.
         */
        private void writeTracks(final PointOutput out, final FileChannel channel, final ObservationInput staged)
                throws GeometryIOException, IOException, NotReadyException {
            final var slot = ByteBuffer.allocate(OBSERVATION_BYTES).order(ByteOrder.LITTLE_ENDIAN);
            var sequence = 0L;
            try (var tracks = source.tracks()) {
                while (tracks.hasNext()) {
                    final var track = tracks.next();
                    sequence++;
                    final var pointId = renumberPoints ? sequence : track.getPointId();
                    final var length = track.getLength();
                    final var rgb = new int[]{track.getRed(), track.getGreen(), track.getBlue()};
                    if (track.hasCoordinates()) {
                        out.begin(pointId, track.getX(), track.getY(), track.getZ(), rgb, track.getError(), length);
                    } else {
                        out.begin(pointId, staged.readDouble(), staged.readDouble(), staged.readDouble(), rgb,
                                track.getError(), length);
                    }
                    final var trackImages = track.getImageIds();
                    for (var k = 0; k < length; k++) {
                        final var index = indexOf(trackImages[k]);
                        if (sorting) {
                            final var local = cursors[index]++;
                            slot.clear();
                            slot.putDouble(track.getObservationX()[k]).putDouble(track.getObservationY()[k])
                                    .putLong(pointId).flip();
                            channel.write(slot, (starts[index] + local) * OBSERVATION_BYTES);
                            out.entry(imageId(index), local);
                        } else {
                            out.entry(imageId(index), track.getPoint2DIndices()[k]);
                        }
                    }
                    out.end();
                    advance(1);
                }
            }
        }

        /**
         * Writes the points of the chunks of a source without tracks, with empty tracks.
         *
         * @param out output.
         * @throws GeometryIOException   if the points cannot be read.
         * @throws IOException           if an I/O error occurs.
         * @throws NotReadyException     if the reader is not ready.
         * @throws NotAvailableException if a chunk is not available.
         */
        private void writeChunks(final PointOutput out) throws GeometryIOException, IOException, NotReadyException,
                NotAvailableException {
            final var iterator = restPose(source.read());
            var sequence = 0L;
            while (iterator.hasNext()) {
                final var chunk = iterator.next();
                if (listener != null) {
                    listener.onChunkAvailable(COLMAPWriter.this, chunk);
                }
                throwPendingLoss();
                reportLostFeatures(chunk);
                if (!chunk.isVerticesCoordinatesDataAvailable()) {
                    continue;
                }
                final var applied = chunk.withTransformApplied();
                final var origin = source.getOrigin();
                final var coordinates = applied.getVerticesCoordinatesData();
                final var colors = colorsOf(applied);
                final var errors = errorsOf(applied);
                final var count = coordinates.length / AXES;
                for (var i = 0; i < count; i++) {
                    sequence++;
                    final var base = i * AXES;
                    out.begin(sequence, coordinates[base] + origin[0], coordinates[base + 1] + origin[1],
                            coordinates[base + 2] + origin[2], colorAt(colors, i),
                            errors != null ? errors[i] : Double.NaN, 0);
                    out.end();
                    advance(1);
                }
            }
        }

        /**
         * Reports the features of a chunk that COLMAP cannot hold.
         *
         * @param chunk chunk.
         * @throws LostDataException if a feature is lost and this writer is strict.
         */
        private void reportLostFeatures(final DataChunk chunk) throws LostDataException {
            for (final var feature : GeometryFeatures.of(chunk)) {
                switch (feature) {
                    case POINTS, VERTEX_COLORS, FLOAT_COLORS, TRANSFORMS -> {
                        // held
                    }
                    case EXTRA_ATTRIBUTES -> {
                        for (final var attribute : chunk.getVertexAttributes()) {
                            if (!SfMReader.ERROR_ATTRIBUTE.equals(attribute.getName())
                                    && !SfMReader.TRACK_LENGTH_ATTRIBUTE.equals(attribute.getName())) {
                                reportLost(feature);
                            }
                        }
                    }
                    default -> reportLost(feature);
                }
            }
        }

        /**
         * Gets the colours of a chunk as levels from 0 to 255 with three components.
         *
         * @param chunk chunk.
         * @return colours, or null if the chunk has none.
         */
        private short[] colorsOf(final DataChunk chunk) {
            final var components = chunk.getColorComponents();
            final short[] levels;
            if (chunk.isColorDataAvailable()) {
                levels = chunk.getColorData();
            } else if (chunk.isFloatColorDataAvailable()) {
                final var floats = chunk.getFloatColorData();
                levels = new short[floats.length];
                for (var i = 0; i < floats.length; i++) {
                    levels[i] = SRGBColors.toSrgb(floats[i]);
                }
            } else {
                return null;
            }
            if (components == AXES) {
                return levels;
            }
            final var count = levels.length / components;
            final var result = new short[count * AXES];
            for (var i = 0; i < count; i++) {
                for (var c = 0; c < AXES; c++) {
                    result[i * AXES + c] = levels[i * components + (components >= AXES ? c : 0)];
                }
            }
            return result;
        }

        /**
         * Gets the colour of a point.
         *
         * @param colors colours with three components, null if there are none.
         * @param index  index of the point.
         * @return colour, black if there are no colours.
         */
        private int[] colorAt(final short[] colors, final int index) {
            final var rgb = new int[AXES];
            if (colors != null) {
                for (var c = 0; c < AXES; c++) {
                    rgb[c] = colors[index * AXES + c];
                }
            }
            return rgb;
        }

        /**
         * Gets the errors of the points of a chunk.
         *
         * @param chunk chunk.
         * @return errors, or null if the chunk has none.
         */
        private double[] errorsOf(final DataChunk chunk) {
            if (!chunk.areVertexAttributesAvailable()) {
                return null;
            }
            for (final var attribute : chunk.getVertexAttributes()) {
                if (SfMReader.ERROR_ATTRIBUTE.equals(attribute.getName()) && attribute.getComponents() == 1) {
                    final var values = attribute.getValues();
                    final var result = new double[values.length];
                    for (var i = 0; i < values.length; i++) {
                        result[i] = values[i];
                    }
                    return result;
                }
            }
            return null;
        }

        /**
         * Notifies the progress.
         *
         * @param units units of work done since the last call.
         */
        private void advance(final long units) {
            done += units;
            if (listener != null && total > 0) {
                final var progress = Math.min(1.0f, (float) done / total);
                if (progress - lastProgress >= PROGRESS_DELTA) {
                    lastProgress = progress;
                    listener.onWriteProgressChange(COLMAPWriter.this, progress);
                }
            }
        }

        /**
         * Deletes a temporary file.
         *
         * @param file file, which may be null.
         * @throws IOException if the file cannot be deleted.
         */
        private void deleteTemporary(final File file) throws IOException {
            if (file != null) {
                Files.deleteIfExists(file.toPath());
            }
        }

        /**
         * Opens a text file.
         *
         * @param file file.
         * @return writer.
         * @throws IOException if an I/O error occurs.
         */
        private BufferedWriter newTextWriter(final File file) throws IOException {
            return Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8);
        }

        /**
         * Output of the images.
         */
        private final class ImageOutput implements Closeable {

            /**
             * Binary output, null for text.
             */
            private final BinaryOutput bin;

            /**
             * Text output, null for binary.
             */
            private final BufferedWriter text;

            /**
             * File written.
             */
            private final File file;

            /**
             * Line of observations of the image being written (text).
             */
            private final StringBuilder observations = new StringBuilder();

            /**
             * Constructor.
             *
             * @param file file to be written.
             * @throws IOException if the file cannot be opened.
             */
            ImageOutput(final File file) throws IOException {
                this.file = file;
                if (binary) {
                    bin = new BinaryOutput(file);
                    text = null;
                    bin.putLong(0L);
                } else {
                    bin = null;
                    text = newTextWriter(file);
                    text.write("# Image list with two lines of data per image:\n");
                    text.write("#   IMAGE_ID, QW, QX, QY, QZ, TX, TY, TZ, CAMERA_ID, NAME\n");
                    text.write("#   POINTS2D[] as (X, Y, POINT3D_ID)\n");
                }
            }

            /**
             * Closes the file.
             *
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void close() throws IOException {
                if (bin != null) {
                    bin.close();
                } else {
                    text.close();
                }
            }

            /**
             * Starts an image.
             *
             * @param id       id to be written.
             * @param image    image.
             * @param cameraId id of the camera to be written.
             * @param count    number of observations.
             * @throws IOException if an I/O error occurs.
             */
            void begin(final long id, final SfMImage image, final long cameraId, final int count)
                    throws IOException {
                final var pose = poseOf(image);
                if (bin != null) {
                    bin.putInt((int) id);
                    for (final var value : pose) {
                        bin.putDouble(value);
                    }
                    bin.putInt((int) cameraId);
                    bin.putName(image.getName());
                    bin.putLong(count);
                } else {
                    final var line = new StringBuilder();
                    line.append(id);
                    for (final var value : pose) {
                        line.append(' ').append(value);
                    }
                    line.append(' ').append(cameraId).append(' ').append(image.getName()).append('\n');
                    text.write(line.toString());
                    observations.setLength(0);
                }
            }

            /**
             * Writes an observation.
             *
             * @param x       horizontal pixel coordinate.
             * @param y       vertical pixel coordinate.
             * @param pointId id of the point, -1 if none.
             * @throws IOException if an I/O error occurs.
             */
            void observation(final double x, final double y, final long pointId) throws IOException {
                if (bin != null) {
                    bin.putDouble(x);
                    bin.putDouble(y);
                    bin.putLong(pointId);
                } else {
                    if (observations.length() > 0) {
                        observations.append(' ');
                    }
                    observations.append(x).append(' ').append(y).append(' ').append(pointId);
                }
            }

            /**
             * Ends an image.
             *
             * @throws IOException if an I/O error occurs.
             */
            void end() throws IOException {
                if (text != null) {
                    text.write(observations.append('\n').toString());
                }
            }

            /**
             * Completes the file.
             *
             * @param count number of images written.
             * @throws IOException if an I/O error occurs.
             */
            void finish(final long count) throws IOException {
                if (bin != null) {
                    bin.close();
                    BinaryOutput.patchCount(file, count);
                }
            }
        }

        /**
         * Output of the points.
         */
        private final class PointOutput implements Closeable {

            /**
             * Binary output, null for text.
             */
            private final BinaryOutput bin;

            /**
             * Text output, null for binary.
             */
            private final BufferedWriter text;

            /**
             * File written.
             */
            private final File file;

            /**
             * Line being written (text).
             */
            private final StringBuilder line = new StringBuilder();

            /**
             * Number of points written.
             */
            private long count;

            /**
             * Constructor.
             *
             * @param file file to be written.
             * @throws IOException if the file cannot be opened.
             */
            PointOutput(final File file) throws IOException {
                this.file = file;
                if (binary) {
                    bin = new BinaryOutput(file);
                    text = null;
                    bin.putLong(0L);
                } else {
                    bin = null;
                    text = newTextWriter(file);
                    text.write("# 3D point list with one line of data per point:\n");
                    text.write("#   POINT3D_ID, X, Y, Z, R, G, B, ERROR, TRACK[] as (IMAGE_ID, POINT2D_IDX)\n");
                }
            }

            /**
             * Closes the file.
             *
             * @throws IOException if an I/O error occurs.
             */
            @Override
            public void close() throws IOException {
                if (bin != null) {
                    bin.close();
                } else {
                    text.close();
                }
            }

            /**
             * Starts a point.
             *
             * @param id     id to be written.
             * @param x      X coordinate.
             * @param y      Y coordinate.
             * @param z      Z coordinate.
             * @param rgb    colour with components from 0 to 255 (they are limited to the range).
             * @param error  error of the point, NaN if unknown.
             * @param length number of entries of the track.
             * @throws IOException if an I/O error occurs.
             */
            void begin(final long id, final double x, final double y, final double z, final int[] rgb,
                       final double error, final int length) throws IOException {
                final var red = clamp(rgb[0]);
                final var green = clamp(rgb[1]);
                final var blue = clamp(rgb[2]);
                final var value = Double.isNaN(error) ? UNKNOWN_ERROR : error;
                if (bin != null) {
                    bin.putLong(id);
                    bin.putDouble(x);
                    bin.putDouble(y);
                    bin.putDouble(z);
                    bin.putByte(red);
                    bin.putByte(green);
                    bin.putByte(blue);
                    bin.putDouble(value);
                    bin.putLong(length);
                } else {
                    line.setLength(0);
                    line.append(id).append(' ').append(x).append(' ').append(y).append(' ').append(z).append(' ')
                            .append(red).append(' ').append(green).append(' ').append(blue).append(' ')
                            .append(value);
                }
            }

            /**
             * Writes an entry of the track of the current point.
             *
             * @param imageId id of the image to be written.
             * @param index   index of the observation in the image.
             * @throws IOException if an I/O error occurs.
             */
            void entry(final long imageId, final int index) throws IOException {
                if (bin != null) {
                    bin.putInt((int) imageId);
                    bin.putInt(index);
                } else {
                    line.append(' ').append(imageId).append(' ').append(index);
                }
            }

            /**
             * Ends the current point.
             *
             * @throws IOException if an I/O error occurs.
             */
            void end() throws IOException {
                if (text != null) {
                    text.write(line.append('\n').toString());
                }
                count++;
            }

            /**
             * Completes the file.
             *
             * @throws IOException if an I/O error occurs.
             */
            void finish() throws IOException {
                if (bin != null) {
                    bin.close();
                    BinaryOutput.patchCount(file, count);
                }
            }

            /**
             * Limits a colour component to the range 0 to 255.
             *
             * @param component component.
             * @return limited component.
             */
            private int clamp(final int component) {
                return Math.min(Math.max(component, 0), MAX_COLOR);
            }
        }
    }

    /**
     * Buffered little endian output of a binary file.
     */
    private static final class BinaryOutput implements Closeable {

        /**
         * Channel of the file.
         */
        private final FileChannel channel;

        /**
         * Buffer.
         */
        private final ByteBuffer buffer = ByteBuffer.allocate(BUFFER_SIZE).order(ByteOrder.LITTLE_ENDIAN);

        /**
         * Indicates if the file has been closed.
         */
        private boolean closed;

        /**
         * Constructor.
         *
         * @param file file to be created or truncated.
         * @throws IOException if the file cannot be opened.
         */
        BinaryOutput(final File file) throws IOException {
            channel = FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING,
                    StandardOpenOption.WRITE);
        }

        /**
         * Writes the buffer and closes the file.
         *
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void close() throws IOException {
            if (closed) {
                return;
            }
            closed = true;
            try {
                flush();
            } finally {
                channel.close();
            }
        }

        /**
         * Replaces the first 8 bytes of a file, which hold a count.
         *
         * @param file  file.
         * @param count count.
         * @throws IOException if an I/O error occurs.
         */
        static void patchCount(final File file, final long count) throws IOException {
            try (var patch = FileChannel.open(file.toPath(), StandardOpenOption.WRITE)) {
                patch.write(ByteBuffer.allocate(Long.BYTES).order(ByteOrder.LITTLE_ENDIAN).putLong(count).flip(), 0L);
            }
        }

        /**
         * Writes a byte.
         *
         * @param value value from 0 to 255.
         * @throws IOException if an I/O error occurs.
         */
        void putByte(final int value) throws IOException {
            ensure(1);
            buffer.put((byte) value);
        }

        /**
         * Writes a 32-bit integer.
         *
         * @param value value.
         * @throws IOException if an I/O error occurs.
         */
        void putInt(final int value) throws IOException {
            ensure(Integer.BYTES);
            buffer.putInt(value);
        }

        /**
         * Writes a 64-bit integer.
         *
         * @param value value.
         * @throws IOException if an I/O error occurs.
         */
        void putLong(final long value) throws IOException {
            ensure(Long.BYTES);
            buffer.putLong(value);
        }

        /**
         * Writes a double.
         *
         * @param value value.
         * @throws IOException if an I/O error occurs.
         */
        void putDouble(final double value) throws IOException {
            ensure(Double.BYTES);
            buffer.putDouble(value);
        }

        /**
         * Writes a NUL-terminated UTF-8 string.
         *
         * @param value string.
         * @throws IOException if an I/O error occurs.
         */
        void putName(final String value) throws IOException {
            final var bytes = value.getBytes(StandardCharsets.UTF_8);
            if (bytes.length >= BUFFER_SIZE) {
                flush();
                final var wrapped = ByteBuffer.wrap(bytes);
                while (wrapped.hasRemaining()) {
                    channel.write(wrapped);
                }
            } else {
                ensure(bytes.length);
                buffer.put(bytes);
            }
            putByte(0);
        }

        /**
         * Makes room in the buffer.
         *
         * @param bytes bytes needed.
         * @throws IOException if an I/O error occurs.
         */
        private void ensure(final int bytes) throws IOException {
            if (buffer.remaining() < bytes) {
                flush();
            }
        }

        /**
         * Writes the content of the buffer.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void flush() throws IOException {
            buffer.flip();
            while (buffer.hasRemaining()) {
                channel.write(buffer);
            }
            buffer.clear();
        }
    }

    /**
     * Sequential little endian input of a temporary file.
     */
    private static final class ObservationInput implements Closeable {

        /**
         * Stream of the file.
         */
        private final InputStream stream;

        /**
         * Bytes of a value.
         */
        private final byte[] bytes = new byte[Long.BYTES];

        /**
         * Constructor.
         *
         * @param file file to be read.
         * @throws IOException if the file cannot be opened.
         */
        ObservationInput(final File file) throws IOException {
            stream = new BufferedInputStream(Files.newInputStream(file.toPath()), BUFFER_SIZE);
        }

        /**
         * Closes the file.
         *
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void close() throws IOException {
            stream.close();
        }

        /**
         * Reads a double.
         *
         * @return value.
         * @throws IOException if the file ends or an I/O error occurs.
         */
        double readDouble() throws IOException {
            return Double.longBitsToDouble(readLong());
        }

        /**
         * Reads a 64-bit integer.
         *
         * @return value.
         * @throws IOException if the file ends or an I/O error occurs.
         */
        long readLong() throws IOException {
            if (stream.readNBytes(bytes, 0, Long.BYTES) != Long.BYTES) {
                throw new IOException("Unexpected end of the temporary file");
            }
            return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getLong();
        }
    }
}
