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

import com.irurueta.geometry.InhomogeneousPoint3D;
import com.irurueta.geometry.PinholeCameraIntrinsicParameters;
import com.irurueta.geometry.Quaternion;
import com.irurueta.geometry.distortion.BrownConradyDistortion;
import com.irurueta.geometry.distortion.InverseDistortion;
import com.irurueta.geometry.io.internal.core.ImageSize;
import com.irurueta.geometry.io.internal.core.TextLines;
import com.irurueta.geometry.io.internal.sfm.SfMFormat;
import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Loads the VisualSfM {@code .nvm} files (version {@code NVM_V3}, text).
 * <p>
 * Layout of the file: the line {@code NVM_V3}, optionally followed by {@code FixedK fx cx fy cy}; then one or more
 * models, each with its number of cameras, one line per camera ({@code name f qw qx qy qz cx cy cz r 0}: file name,
 * focal length, world-to-camera quaternion, camera center and radial distortion), its number of points and one line
 * per point ({@code x y z r g b m} followed by {@code m} measurements {@code image_index feature_index x y}). A
 * model with 0 cameras and anything after it end the models. By default the first model is read; use
 * {@link #getModelCount()} and {@link #setModelIndex(int)} to read another one. A file without any model is a
 * {@link GeometryDataException}.
 * <p>
 * NVM has no image identifiers: each camera is also the image of the same index, so the camera identifier, the
 * image identifier and the index of the image in the file are the same number, starting at 0. Points are numbered
 * from 0 in file order. The camera is the {@code irurueta-geometry} model {@code NVM}: focal length, a principal
 * point and, when {@code r} is not 0, an {@link InverseDistortion} of a {@link BrownConradyDistortion} with
 * {@code k1 = r}, because NVM stores the radial term that corrects the measurements (undistorted = distorted
 * {@code * (1 + r * |distorted|^2)}, on normalised coordinates). With {@code FixedK} every camera has the focal
 * lengths and the principal point of that line.
 * <p>
 * Measurements are relative to the center of the image, with y pointing down. When the file of the image is found
 * next to the model (the name as stored, or its last segment, in the directory of the {@code .nvm} file) and
 * {@link #isImageSizeRead()} is true, the size is read from the header of the image with {@code javax.imageio}:
 * cameras get that size and a principal point at the center of the image (unless {@code FixedK}), and the
 * observations of the tracks are converted to pixels with the origin at the top-left corner. When the size is not
 * known the width and height of the camera are 0, the principal point is (0, 0) (or the one of {@code FixedK},
 * which is not shifted) and the observations stay centred.
 * <p>
 * NVM files exported by COLMAP (checked with {@code pycolmap}) store absolute pixels instead of values relative to the
 * center. They are detected from the first 100 measurements of the points, when none is negative and either one is
 * beyond half the size of its image or there are at least 8 of them (a centred file has negative values), and then
 * the measurements are returned as they are.
 * <p>
 * {@link #read()} returns the sparse points as points chunks with colours and the attribute
 * {@link #TRACK_LENGTH_ATTRIBUTE} (NVM has no reprojection error, so {@link #ERROR_ATTRIBUTE} is not set). Only the
 * first seven values of each point are parsed by {@link #read()}; their measurements are parsed by
 * {@link #tracks()}, which returns tracks with coordinates, in file order. NVM stores observations per point only,
 * so {@link #images()} returns images with a pose and without observations ({@link #hasImageObservations()} is
 * false). Like for other point clouds, a far origin is subtracted from the coordinates of {@link #read()}.
 * <p>
 * This class is needed because neither {@code irurueta-geometry} nor the JDK read NVM files. Memory does not depend
 * on the number of points or measurements, only on the number of cameras, which are kept in a list.
 */
public class NVMReader extends SfMReader {

    /**
     * Default value of whether the size of the images is read.
     */
    public static final boolean DEFAULT_IMAGE_SIZE_READ = true;

    /**
     * Fraction of the file read between two notifications of progress.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Name of the camera model of the cameras of this format.
     */
    public static final String MODEL_NAME = "NVM";

    /**
     * Second word of the header of a file with fixed intrinsic parameters.
     */
    private static final String FIXED_K = "FixedK";

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Number of words that follow the name of a camera.
     */
    private static final int CAMERA_VALUES = 10;

    /**
     * Separator of the words of a line.
     */
    private static final String SEPARATOR = " ";

    /**
     * Maximum value of a colour component.
     */
    private static final int MAX_COLOR = 255;

    /**
     * Number of parameters of the Brown-Conrady distortion.
     */
    private static final int BROWN_CONRADY_PARAMETERS = 5;

    /**
     * Number of words of the header of a file with fixed intrinsic parameters.
     */
    private static final int FIXED_K_WORDS = 6;

    /**
     * Number of measurements inspected to tell centred measurements from absolute pixels.
     */
    private static final int DETECTION_MEASUREMENTS = 100;

    /**
     * Minimum number of non-negative measurements needed to take them as absolute pixels when none is beyond half the
     * size of its image.
     */
    private static final int MIN_DETECTION_MEASUREMENTS = 8;

    /**
     * Minimum number of characters of a measurement, with its separator.
     */
    private static final int MEASUREMENT_MIN_CHARS = 7;

    /**
     * Minimum number of bytes of the line of a camera.
     */
    private static final long CAMERA_MIN_BYTES = 21L;

    /**
     * Minimum number of bytes of the line of a point.
     */
    private static final long POINT_MIN_BYTES = 13L;

    /**
     * Number of points read between two checks of the progress.
     */
    private static final int PROGRESS_CHECK_POINTS = 8192;

    /**
     * Indicates whether the size of the images is read.
     */
    private boolean imageSizeRead = DEFAULT_IMAGE_SIZE_READ;

    /**
     * Index of the model to read.
     */
    private int modelIndex;

    /**
     * Fixed intrinsic parameters (fx, fy, cx, cy) of the header, null when there are none.
     */
    private double[] fixedK;

    /**
     * True once the header has been read.
     */
    private boolean headerRead;

    /**
     * Position of the end of the header.
     */
    private long headerEnd;

    /**
     * Positions where each model known so far starts.
     */
    private final List<Long> modelStarts = new ArrayList<>();

    /**
     * True when the start of every model is known.
     */
    private boolean modelsComplete;

    /**
     * Cameras of the selected model, null until read.
     */
    private List<SfMCamera> modelCameras;

    /**
     * Number of cameras of the selected model, negative until counted.
     */
    private long imageCount = -1;

    /**
     * Number of points of the selected model, negative until counted.
     */
    private long pointCount = -1;

    /**
     * Default constructor.
     */
    public NVMReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public NVMReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f file to be read.
     * @throws IOException raised if the file does not exist or an I/O exception occurs.
     */
    public NVMReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IOException              raised if the file does not exist or an I/O exception occurs.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public NVMReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    public NVMReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public NVMReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        file to be read.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if the file does not exist or an I/O exception occurs.
     */
    public NVMReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  file to be read.
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IOException              raised if the file does not exist or an I/O exception occurs.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public NVMReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Sets the file to be read and discards what was read from the previous one. The selected model index is kept.
     *
     * @param f file to be read.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if the file does not exist or an I/O exception occurs.
     */
    @Override
    public synchronized void setFile(final File f) throws LockedException, IOException {
        super.setFile(f);
        resetStructure();
    }

    /**
     * Indicates whether the size of the images is read from the image files found next to the model.
     *
     * @return true if the size is read (default).
     */
    public synchronized boolean isImageSizeRead() {
        return imageSizeRead;
    }

    /**
     * Sets whether the size of the images is read from the image files found next to the model. When it is not,
     * cameras have no size and observations stay centred.
     *
     * @param read true to read the size of the images.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     if an I/O error occurs.
     */
    public synchronized void setImageSizeRead(final boolean read) throws LockedException, IOException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (read == imageSizeRead) {
            return;
        }
        imageSizeRead = read;
        discardCameras();
    }

    /**
     * Gets the index of the model that is read.
     *
     * @return index of the model, 0 by default.
     */
    public synchronized int getModelIndex() {
        return modelIndex;
    }

    /**
     * Selects the model to read, for files with several of them. The index is checked when the file is read, and a
     * {@link GeometryDataException} is raised if the file has no such model.
     *
     * @param index index of the model, starting at 0.
     * @throws LockedException          raised if this instance is locked.
     * @throws IOException              if an I/O error occurs.
     * @throws IllegalArgumentException if the index is negative.
     */
    public synchronized void setModelIndex(final int index) throws LockedException, IOException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (index < 0) {
            throw new IllegalArgumentException("index must not be negative");
        }
        if (index == modelIndex) {
            return;
        }
        modelIndex = index;
        discardCameras();
    }

    /**
     * Gets the number of models of the file. The file is read once to find them.
     *
     * @return number of models.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    public synchronized int getModelCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        checkIdle();
        scanModels(Integer.MAX_VALUE);
        return modelStarts.size();
    }

    /**
     * Gets the fixed intrinsic parameters of the header ({@code FixedK fx cx fy cy}).
     *
     * @return array with fx, fy, cx and cy, or null if the header has none.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is malformed.
     */
    public synchronized double[] getFixedIntrinsics()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        checkIdle();
        readHeader();
        return fixedK != null ? fixedK.clone() : null;
    }

    /**
     * Indicates whether this instance has a file to read.
     *
     * @return true if a file has been set.
     */
    @Override
    public boolean isReady() {
        return hasFile();
    }

    /**
     * Gets the format of the files read by this loader.
     *
     * @return {@link GeometryFormat#NVM}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.NVM;
    }

    /**
     * Checks that the file starts with {@code NVM_V3} (and a valid {@code FixedK} when present) and that its first
     * model has a number of cameras.
     *
     * @return true if the file is valid.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try (var lines = openLines()) {
            parseHeader(lines.requireLine());
            final var line = lines.nextLine();
            if (line != null) {
                lines.parseCount(line, CAMERA_MIN_BYTES);
            }
            return true;
        } catch (final IOException | GeometryDataException e) {
            return false;
        }
    }

    /**
     * Gets the number of images (cameras) of the selected model.
     *
     * @return number of images.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public synchronized long getImageCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        checkIdle();
        if (imageCount < 0) {
            try (var lines = openModel()) {
                imageCount = lines.readCount(CAMERA_MIN_BYTES);
            }
        }
        return imageCount;
    }

    /**
     * Gets the number of sparse points of the selected model.
     *
     * @return number of points.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public synchronized long getPointCount()
            throws LockedException, NotReadyException, IOException, GeometryDataException {
        checkIdle();
        if (pointCount < 0) {
            try (var lines = openModel()) {
                lines.skip(lines.readCount(CAMERA_MIN_BYTES));
                pointCount = lines.readCount(POINT_MIN_BYTES);
            }
        }
        return pointCount;
    }

    /**
     * Indicates that images have no observations, because NVM stores them per point.
     *
     * @return false.
     */
    @Override
    public boolean hasImageObservations() {
        return false;
    }

    /**
     * Indicates that points have tracks.
     *
     * @return true.
     */
    @Override
    public boolean hasTracks() {
        return true;
    }

    /**
     * Starts loading the sparse points of the selected model.
     *
     * @return iterator over chunks of points, with colours and the attribute {@link #TRACK_LENGTH_ATTRIBUTE}.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        final var iterator = readReleasingLockOnFailure(NVMReaderIterator::new);
        final var restarting = createRestartingIteratorListener();
        iterator.setListener(restarting);
        if (!iterator.hasNext()) {
            // a model without points never calls next
            iterator.release();
            restarting.onIteratorFinished(iterator);
        }
        return iterator;
    }

    /**
     * Reads the cameras of the selected model.
     *
     * @return cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected List<SfMCamera> readCameras() throws IOException, GeometryDataException {
        return cameras();
    }

    /**
     * Opens an iterator over the images of the selected model.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMImageIterator openImages() throws IOException, GeometryDataException {
        final var lines = openModel();
        try {
            return new ImageIterator(lines, lines.readCount(CAMERA_MIN_BYTES));
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            lines.close();
            throw e;
        }
    }

    /**
     * Opens an iterator over the tracks of the selected model.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMTrackIterator openTracks() throws IOException, GeometryDataException {
        final var sizes = cameras();
        final var lines = openModel();
        try {
            lines.skip(lines.readCount(CAMERA_MIN_BYTES));
            final var count = lines.readCount(POINT_MIN_BYTES);
            return new TrackIterator(lines, count, sizes, measurementsAreAbsolute(sizes));
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            lines.close();
            throw e;
        }
    }

    /**
     * Detects whether the measurements of the points are pixels with the origin at the top-left corner of the image
     * instead of being relative to its center. VisualSfM stores them relative to the center, but the NVM files
     * exported by COLMAP (verified with {@code pycolmap}) store the pixels as they are. Up to
     * {@link #DETECTION_MEASUREMENTS} measurements are inspected:
     * <ul>
     *     <li>a negative value can only be relative to the center, so the file is centred if there is one;</li>
     *     <li>otherwise, a value beyond half the size of its image can only be an absolute pixel;</li>
     *     <li>otherwise, centred measurements are negative half of the time on each axis, so a file with at least
     *     {@link #MIN_DETECTION_MEASUREMENTS} measurements that are all non-negative is taken as absolute (small
     *     files exported by COLMAP are detected this way).</li>
     * </ul>
     * Nothing is detected when the size of the images is unknown: the principal point is then unknown too, and the
     * measurements are returned as they are stored.
     *
     * @param sizes cameras of the model.
     * @return true if the measurements are absolute pixels.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private boolean measurementsAreAbsolute(final List<SfMCamera> sizes) throws IOException, GeometryDataException {
        if (sizes.isEmpty() || sizes.get(0).getWidth() <= 0) {
            return false;
        }
        try (var probe = openModel()) {
            probe.skip(probe.readCount(CAMERA_MIN_BYTES));
            var points = probe.readCount(POINT_MIN_BYTES);
            var scanned = 0;
            var beyond = false;
            final var row = new Row();
            while (points-- > 0 && scanned < DETECTION_MEASUREMENTS) {
                final var cursor = new Cursor(probe.requireLine());
                row.parse(cursor);
                final var count = (int) Math.min(row.length, DETECTION_MEASUREMENTS);
                for (var i = 0; i < count; i++) {
                    final var image = cursor.nextLong();
                    cursor.nextLong();
                    final var x = cursor.nextDouble();
                    final var y = cursor.nextDouble();
                    if (x < 0.0 || y < 0.0) {
                        return false;
                    }
                    if (image >= 0 && image < sizes.size() && isBeyondCenter(sizes.get((int) image), x, y)) {
                        beyond = true;
                    }
                    scanned++;
                }
            }
            return beyond || scanned >= MIN_DETECTION_MEASUREMENTS;
        }
    }

    /**
     * Indicates whether a measurement is beyond half the size of its image, which a measurement relative to the
     * center of the image cannot be.
     *
     * @param camera camera of the image, with its size.
     * @param x      horizontal measurement.
     * @param y      vertical measurement.
     * @return true if the measurement can only be an absolute pixel.
     */
    private static boolean isBeyondCenter(final SfMCamera camera, final double x, final double y) {
        return camera.getWidth() > 0 && camera.getHeight() > 0
                && (x > camera.getWidth() / 2.0 || y > camera.getHeight() / 2.0);
    }

    /**
     * Discards what was read from the file, so that it is read again.
     */
    private void resetStructure() {
        fixedK = null;
        headerRead = false;
        headerEnd = 0L;
        modelStarts.clear();
        modelsComplete = false;
        modelCameras = null;
        imageCount = -1;
        pointCount = -1;
    }

    /**
     * Discards the cameras and counts of the selected model, which includes those kept by {@link SfMReader}.
     *
     * @throws IOException if an I/O error occurs.
     */
    private void discardCameras() throws IOException {
        modelCameras = null;
        imageCount = -1;
        pointCount = -1;
        if (hasFile()) {
            try {
                super.setFile(file);
            } catch (final LockedException e) {
                // cannot happen: this instance was checked to be unlocked
                throw new IllegalStateException(e);
            }
        }
    }

    /**
     * Checks that this instance has a file and is not locked.
     *
     * @throws LockedException   if this instance is locked.
     * @throws NotReadyException if no file has been set.
     */
    private void checkIdle() throws LockedException, NotReadyException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (!isReady()) {
            throw new NotReadyException();
        }
    }

    /**
     * Opens the file with its own file access.
     *
     * @return lines of the file.
     * @throws IOException if the file cannot be opened.
     */
    private ModelLines openLines() throws IOException {
        return new ModelLines(createFileAccess(file), file.length());
    }

    /**
     * Opens the file positioned at the line with the number of cameras of the selected model.
     *
     * @return lines of the file.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or has no such model.
     */
    private ModelLines openModel() throws IOException, GeometryDataException {
        final var start = modelStart(modelIndex);
        final var lines = openLines();
        try {
            lines.seek(start);
            return lines;
        } catch (final IOException | RuntimeException e) {
            lines.close();
            throw e;
        }
    }

    /**
     * Reads the header, once.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the header is malformed.
     */
    private void readHeader() throws IOException, GeometryDataException {
        if (headerRead) {
            return;
        }
        try (var lines = openLines()) {
            fixedK = parseHeader(lines.requireLine());
            headerEnd = lines.position();
        }
        headerRead = true;
    }

    /**
     * Parses the first line of the file.
     *
     * @param line line.
     * @return fixed intrinsic parameters fx, fy, cx and cy, or null if there are none.
     * @throws GeometryDataException if the line is not a valid header.
     */
    private static double[] parseHeader(final String line) throws GeometryDataException {
        final var words = TextLines.split(line);
        if (words.length == 0 || !SfMFormat.NVM_MAGIC.equals(words[0])) {
            throw new GeometryDataException("Not an NVM_V3 file");
        }
        if (words.length == 1) {
            return null;
        }
        if (words.length != FIXED_K_WORDS || !FIXED_K.equals(words[1])) {
            throw new GeometryDataException("Malformed NVM header");
        }
        final var values = new Cursor(line);
        values.next();
        values.next();
        final var fx = values.nextDouble();
        final var cx = values.nextDouble();
        final var fy = values.nextDouble();
        final var cy = values.nextDouble();
        return new double[]{fx, fy, cx, cy};
    }

    /**
     * Gets the position of the line with the number of cameras of a model.
     *
     * @param index index of the model.
     * @return position.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed or has no such model.
     */
    private long modelStart(final int index) throws IOException, GeometryDataException {
        scanModels(index);
        if (index >= modelStarts.size()) {
            throw new GeometryDataException("NVM file has no model " + index + " (it has " + modelStarts.size() + ")");
        }
        return modelStarts.get(index);
    }

    /**
     * Finds the start of the models until the given one is known. A model is only skipped to find the start of the
     * next one, so the first model is found without reading the file.
     *
     * @param index index of the last model to find.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private synchronized void scanModels(final int index) throws IOException, GeometryDataException {
        readHeader();
        if (modelStarts.size() > index || modelsComplete) {
            return;
        }
        try (var lines = openLines()) {
            while (modelStarts.size() <= index && !modelsComplete) {
                var candidate = headerEnd;
                if (!modelStarts.isEmpty()) {
                    lines.seek(modelStarts.getLast());
                    lines.skip(lines.readCount(CAMERA_MIN_BYTES));
                    lines.skip(lines.readCount(POINT_MIN_BYTES));
                    candidate = lines.position();
                }
                lines.seek(candidate);
                final var line = lines.nextLine();
                final var cameras = line != null ? lines.parseCount(line, CAMERA_MIN_BYTES) : 0L;
                if (cameras == 0L) {
                    modelsComplete = true;
                } else {
                    modelStarts.add(candidate);
                }
            }
        }
    }

    /**
     * Gets the cameras of the selected model, reading them once. It does not lock this loader.
     *
     * @return cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    private synchronized List<SfMCamera> cameras() throws IOException, GeometryDataException {
        if (modelCameras != null) {
            return modelCameras;
        }
        readHeader();
        final var result = new ArrayList<SfMCamera>();
        try (var lines = openModel()) {
            final var count = lines.readCount(CAMERA_MIN_BYTES);
            for (var i = 0L; i < count; i++) {
                final var pose = Pose.parse(lines.requireLine());
                final var size = imageSizeRead ? readImageSize(pose.name()) : new int[]{0, 0};
                result.add(createCamera(i, pose, size[0], size[1]));
            }
        }
        modelCameras = List.copyOf(result);
        return modelCameras;
    }

    /**
     * Creates the camera of an image.
     *
     * @param id     identifier of the camera.
     * @param pose   values of the line of the camera.
     * @param width  width of the image, 0 when unknown.
     * @param height height of the image, 0 when unknown.
     * @return camera.
     */
    private SfMCamera createCamera(final long id, final Pose pose, final int width, final int height) {
        final PinholeCameraIntrinsicParameters intrinsics;
        if (fixedK != null) {
            intrinsics = new PinholeCameraIntrinsicParameters(fixedK[0], fixedK[1], fixedK[2], fixedK[AXES], 0.0);
        } else {
            intrinsics = new PinholeCameraIntrinsicParameters(pose.focal(), pose.focal(), width / 2.0,
                    height / 2.0, 0.0);
        }
        final var kParams = Arrays.copyOf(new double[]{pose.radial()}, BROWN_CONRADY_PARAMETERS);
        final var distortion = pose.radial() != 0.0 ? new InverseDistortion(new BrownConradyDistortion(kParams))
                : null;
        return new SfMCamera(id, MODEL_NAME, width, height, intrinsics, distortion,
                new double[]{pose.focal(), pose.radial()});
    }

    /**
     * Reads the size of an image found next to the model.
     *
     * @param name name of the image as stored in the file.
     * @return width and height, or zeros when the image is not found or its size cannot be read.
     */
    private int[] readImageSize(final String name) {
        return ImageSize.readNextTo(file, name);
    }

    /**
     * Values of the line of a camera.
     *
     * @param name   name of the image.
     * @param focal  focal length in pixels.
     * @param radial radial distortion.
     * @param q      world-to-camera rotation.
     * @param center camera center.
     */
    private record Pose(String name, double focal, double radial, Quaternion q, InhomogeneousPoint3D center) {

        /**
         * Parses the line of a camera: the name, which can hold spaces, followed by ten values.
         *
         * @param line line.
         * @return values.
         * @throws GeometryDataException if the line is malformed.
         */
        private static Pose parse(final String line) throws GeometryDataException {
            final var words = TextLines.split(line);
            final var nameLength = words.length - CAMERA_VALUES;
            if (nameLength < 1) {
                throw new GeometryDataException("Malformed NVM camera");
            }
            final var values = new Cursor(String.join(SEPARATOR, Arrays.copyOfRange(words, nameLength, words.length)));
            final var focal = values.nextDouble();
            final var w = values.nextDouble();
            final var x = values.nextDouble();
            final var y = values.nextDouble();
            final var z = values.nextDouble();
            final var norm = Math.sqrt(w * w + x * x + y * y + z * z);
            if (!(norm > 0.0) || !Double.isFinite(norm)) {
                throw new GeometryDataException("Invalid quaternion of an NVM camera");
            }
            final var cx = values.nextDouble();
            final var cy = values.nextDouble();
            final var cz = values.nextDouble();
            final var radial = values.nextDouble();
            if (!Double.isFinite(focal) || !Double.isFinite(radial)) {
                throw new GeometryDataException("Invalid focal length or distortion of an NVM camera");
            }
            return new Pose(String.join(SEPARATOR, Arrays.copyOf(words, nameLength)), focal, radial,
                    new Quaternion(w / norm, x / norm, y / norm, z / norm), new InhomogeneousPoint3D(cx, cy, cz));
        }
    }

    /**
     * Splits a line in words and parses them.
     */
    private static final class Cursor {

        /**
         * Text to split.
         */
        private final String text;

        /**
         * Position of the next character to examine.
         */
        private int position;

        /**
         * Constructor.
         *
         * @param text text to split.
         */
        private Cursor(final String text) {
            this.text = text;
        }

        /**
         * Gets the next word.
         *
         * @return word.
         * @throws GeometryDataException if there are no more words.
         */
        private String next() throws GeometryDataException {
            while (position < text.length() && Character.isWhitespace(text.charAt(position))) {
                position++;
            }
            if (position >= text.length()) {
                throw new GeometryDataException("Unexpected end of line in NVM file");
            }
            final var start = position;
            while (position < text.length() && !Character.isWhitespace(text.charAt(position))) {
                position++;
            }
            return text.substring(start, position);
        }

        /**
         * Parses the next word as a real number.
         *
         * @return value.
         * @throws GeometryDataException if the word is missing or is not a number.
         */
        private double nextDouble() throws GeometryDataException {
            final var word = next();
            try {
                return Double.parseDouble(word);
            } catch (final NumberFormatException e) {
                throw new GeometryDataException("Invalid number in NVM file: " + word, e);
            }
        }

        /**
         * Parses the next word as an integer.
         *
         * @return value.
         * @throws GeometryDataException if the word is missing or is not an integer.
         */
        private long nextLong() throws GeometryDataException {
            final var word = next();
            try {
                return Long.parseLong(word);
            } catch (final NumberFormatException e) {
                throw new GeometryDataException("Invalid integer in NVM file: " + word, e);
            }
        }
    }

    /**
     * Non-blank lines of the file, read with its own file access.
     */
    private static final class ModelLines implements Closeable {

        /**
         * File access to the file.
         */
        private final AbstractFileAccess fileAccess;

        /**
         * Length of the file in bytes.
         */
        private final long length;

        /**
         * Constructor.
         *
         * @param fileAccess file access to the file.
         * @param length length of the file in bytes.
         */
        private ModelLines(final AbstractFileAccess fileAccess, final long length) {
            this.fileAccess = fileAccess;
            this.length = length;
        }

        /**
         * Closes the file.
         *
         * @throws IOException if an I/O error occurs.
         */
        @Override
        public void close() throws IOException {
            fileAccess.close();
        }

        /**
         * Gets the position in the file.
         *
         * @return position in bytes.
         * @throws IOException if an I/O error occurs.
         */
        private long position() throws IOException {
            return fileAccess.getPosition();
        }

        /**
         * Moves to a position of the file.
         *
         * @param position position in bytes.
         * @throws IOException if an I/O error occurs.
         */
        private void seek(final long position) throws IOException {
            fileAccess.seek(position);
        }

        /**
         * Reads the next line that is not blank.
         *
         * @return line, or null at the end of the file.
         * @throws IOException if an I/O error occurs.
         */
        private String nextLine() throws IOException {
            var line = fileAccess.readLine();
            while (line != null && line.isBlank()) {
                line = fileAccess.readLine();
            }
            return line;
        }

        /**
         * Reads the next line that is not blank.
         *
         * @return line.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends.
         */
        private String requireLine() throws IOException, GeometryDataException {
            final var line = nextLine();
            if (line == null) {
                throw new GeometryDataException("Truncated NVM file");
            }
            return line;
        }

        /**
         * Skips lines.
         *
         * @param count number of lines.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends.
         */
        private void skip(final long count) throws IOException, GeometryDataException {
            for (var i = 0L; i < count; i++) {
                requireLine();
            }
        }

        /**
         * Reads a line with the number of records that follow.
         *
         * @param minBytes minimum size in bytes of a record.
         * @return number of records.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file ends or the count is not possible.
         */
        private long readCount(final long minBytes) throws IOException, GeometryDataException {
            return parseCount(requireLine(), minBytes);
        }

        /**
         * Parses the line with the number of records that follow, which is just read.
         *
         * @param line     line.
         * @param minBytes minimum size in bytes of a record.
         * @return number of records.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the line is not a count or the file cannot hold the records.
         */
        private long parseCount(final String line, final long minBytes) throws IOException, GeometryDataException {
            final var cursor = new Cursor(line);
            final var count = cursor.nextLong();
            if (count < 0 || count > (length - fileAccess.getPosition()) / minBytes) {
                throw new GeometryDataException("Truncated NVM file: it cannot hold " + count + " records");
            }
            if (!line.strip().equals(Long.toString(count))) {
                throw new GeometryDataException("Malformed NVM count: " + line);
            }
            return count;
        }
    }

    /**
     * Values of the first seven words of a point.
     */
    private static final class Row {

        /**
         * Coordinates.
         */
        private final double[] xyz = new double[AXES];

        /**
         * Colour components.
         */
        private final int[] rgb = new int[AXES];

        /**
         * Number of measurements.
         */
        private long length;

        /**
         * Parses the first seven words of a line and leaves the cursor after them.
         *
         * @param cursor cursor over the line.
         * @throws GeometryDataException if the line is malformed.
         */
        private void parse(final Cursor cursor) throws GeometryDataException {
            for (var i = 0; i < AXES; i++) {
                xyz[i] = cursor.nextDouble();
            }
            for (var i = 0; i < AXES; i++) {
                final var component = cursor.nextLong();
                if (component < 0 || component > MAX_COLOR) {
                    throw new GeometryDataException("Invalid NVM colour: " + component);
                }
                rgb[i] = (int) component;
            }
            length = cursor.nextLong();
            if (length < 0 || length > Integer.MAX_VALUE) {
                throw new GeometryDataException("Invalid number of NVM measurements: " + length);
            }
        }
    }

    /**
     * Iterator over the chunks of points.
     */
    private final class NVMReaderIterator implements DataChunkIterator {

        /**
         * Lines of the model, null once released.
         */
        private ModelLines lines;

        /**
         * Length of the file.
         */
        private final long fileLength;

        /**
         * Origin subtracted from coordinates.
         */
        private final double[] origin = new double[AXES];

        /**
         * Values of the point being read.
         */
        private final Row row = new Row();

        /**
         * Number of points not yet read.
         */
        private long remaining;

        /**
         * True once the origin has been resolved with the first point.
         */
        private boolean originResolved;

        /**
         * Last notified progress.
         */
        private float lastProgress;

        /**
         * Listener notified when the iterator finishes.
         */
        private DataChunkIteratorListener iteratorListener;

        /**
         * Constructor. It positions the file access at the first point.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is malformed.
         */
        private NVMReaderIterator() throws IOException, GeometryDataException {
            fileLength = file.length();
            lines = openModel();
            try {
                lines.skip(lines.readCount(CAMERA_MIN_BYTES));
                remaining = lines.readCount(POINT_MIN_BYTES);
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                release();
                throw e;
            }
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return remaining > 0;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (remaining <= 0) {
                throw new NotAvailableException();
            }
            return readChunkReleasingLockOnFailure(this::readNextChunk);
        }

        /**
         * Sets the listener notified when the iterator finishes.
         *
         * @param newListener listener.
         */
        private void setListener(final DataChunkIteratorListener newListener) {
            this.iteratorListener = newListener;
        }

        /**
         * Closes the file.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void release() throws IOException {
            if (lines != null) {
                final var closing = lines;
                lines = null;
                closing.close();
            }
        }

        /**
         * Reads a chunk.
         *
         * @return chunk.
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is malformed.
         */
        private DataChunk readNextChunk() throws IOException, GeometryDataException {
            try {
                final var count = (int) Math.min(getEffectiveMaxVerticesInChunk(), remaining);
                final var coordinates = new float[AXES * count];
                final var colors = new short[AXES * count];
                final var trackLengths = new float[count];
                for (var i = 0; i < count; i++) {
                    row.parse(new Cursor(lines.requireLine()));
                    if (!originResolved) {
                        resolveOrigin(row.xyz[0], row.xyz[1], row.xyz[2]);
                        origin[0] = originX();
                        origin[1] = originY();
                        origin[2] = originZ();
                        originResolved = true;
                    }
                    for (var axis = 0; axis < AXES; axis++) {
                        coordinates[AXES * i + axis] = (float) (row.xyz[axis] - origin[axis]);
                        colors[AXES * i + axis] = (short) row.rgb[axis];
                    }
                    trackLengths[i] = row.length;
                    if (i % PROGRESS_CHECK_POINTS == PROGRESS_CHECK_POINTS - 1) {
                        notifyProgress();
                    }
                }
                remaining -= count;
                notifyProgress();
                final var chunk = toPointsChunk(coordinates, colors, trackLengths);
                if (remaining == 0) {
                    release();
                    if (iteratorListener != null) {
                        iteratorListener.onIteratorFinished(this);
                    }
                }
                return chunk;
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                remaining = 0;
                release();
                throw e;
            }
        }

        /**
         * Notifies the progress when it has advanced enough.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void notifyProgress() throws IOException {
            if (listener == null || fileLength <= 0 || lines == null) {
                return;
            }
            final var progress = (float) lines.position() / fileLength;
            if (progress - lastProgress >= PROGRESS_DELTA) {
                lastProgress = progress;
                listener.onReadProgressChange(NVMReader.this, progress);
            }
        }
    }

    /**
     * Iterator over the images of the model.
     */
    private static final class ImageIterator implements SfMImageIterator {

        /**
         * Lines of the model, positioned at the first camera.
         */
        private final ModelLines lines;

        /**
         * Number of images not yet returned.
         */
        private long remaining;

        /**
         * Index of the next image.
         */
        private long index;

        /**
         * Constructor.
         *
         * @param lines     lines of the model.
         * @param remaining number of images.
         */
        private ImageIterator(final ModelLines lines, final long remaining) {
            this.lines = lines;
            this.remaining = remaining;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return remaining > 0;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMImage next() throws GeometryDataException, IOException {
            if (remaining <= 0) {
                throw new GeometryDataException("No more images");
            }
            final var pose = Pose.parse(lines.requireLine());
            remaining--;
            return new SfMImage.Builder()
                    .id(index)
                    .name(pose.name())
                    .cameraId(index++)
                    .pose(pose.q(), pose.center())
                    .build();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            lines.close();
        }
    }

    /**
     * Iterator over the tracks of the model.
     */
    private static final class TrackIterator implements SfMTrackIterator {

        /**
         * Lines of the model, positioned at the first point.
         */
        private final ModelLines lines;

        /**
         * Cameras of the model, with the size of the images.
         */
        private final List<SfMCamera> cameras;

        /**
         * True when the measurements are pixels from the top-left corner instead of relative to the center.
         */
        private final boolean absolute;

        /**
         * Number of tracks not yet returned.
         */
        private long remaining;

        /**
         * Index of the next point.
         */
        private long index;

        /**
         * Constructor.
         *
         * @param lines     lines of the model.
         * @param remaining number of points.
         * @param cameras   cameras of the model.
         * @param absolute  true when measurements are pixels from the top-left corner.
         */
        private TrackIterator(final ModelLines lines, final long remaining, final List<SfMCamera> cameras,
                              final boolean absolute) {
            this.lines = lines;
            this.remaining = remaining;
            this.cameras = cameras;
            this.absolute = absolute;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            return remaining > 0;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMTrack next() throws GeometryDataException, IOException {
            if (remaining <= 0) {
                throw new GeometryDataException("No more tracks");
            }
            final var line = lines.requireLine();
            final var cursor = new Cursor(line);
            final var row = new Row();
            row.parse(cursor);
            final var count = (int) row.length;
            if (count > line.length() / MEASUREMENT_MIN_CHARS) {
                throw new GeometryDataException("Malformed NVM point " + index);
            }
            final var imageIds = new long[count];
            final var features = new int[count];
            final var x = new double[count];
            final var y = new double[count];
            for (var i = 0; i < count; i++) {
                final var image = cursor.nextLong();
                if (image < 0 || image >= cameras.size()) {
                    throw new GeometryDataException("Invalid image index in NVM point " + index);
                }
                final var feature = cursor.nextLong();
                if (feature < 0 || feature > Integer.MAX_VALUE) {
                    throw new GeometryDataException("Invalid feature index in NVM point " + index);
                }
                final var camera = cameras.get((int) image);
                imageIds[i] = image;
                features[i] = (int) feature;
                x[i] = cursor.nextDouble() + (absolute ? 0.0 : camera.getWidth() / 2.0);
                y[i] = cursor.nextDouble() + (absolute ? 0.0 : camera.getHeight() / 2.0);
            }
            if (cursor.position < line.stripTrailing().length()) {
                throw new GeometryDataException("Unexpected values in NVM point " + index);
            }
            remaining--;
            return new SfMTrack.Builder()
                    .pointId(index++)
                    .coordinates(row.xyz[0], row.xyz[1], row.xyz[2])
                    .color(row.rgb[0], row.rgb[1], row.rgb[2])
                    .observations(imageIds, features, x, y)
                    .build();
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            lines.close();
        }
    }
}
