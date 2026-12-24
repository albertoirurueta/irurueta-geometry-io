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

import com.irurueta.geometry.io.internal.sfm.COLMAPParser;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Reads the sparse model of COLMAP: the files {@code cameras}, {@code images} and {@code points3D}, in text
 * ({@code .txt}) or binary ({@code .bin}, little endian) form.
 * <p>
 * The file to read can be the directory of the model or any file inside it (for example {@code images.bin}); the
 * other two files are always looked for in the same directory, with the same extension when the given file is one
 * of the model, or with the extension of the {@link #getStorageMode() storage mode} otherwise. The storage mode is
 * detected from the files (binary is preferred when both forms exist) unless it is set with
 * {@link #setStorageMode(COLMAPStorageMode)}.
 * <p>
 * Sparse points are returned by {@link #read()} as points chunks with colours and the extra attributes
 * {@link #ERROR_ATTRIBUTE} and {@link #TRACK_LENGTH_ATTRIBUTE}; their tracks are skipped. Cameras are returned by
 * {@link #getCameras()}. Images with their keypoints are streamed by {@link #images()} and the tracks of the points
 * (coordinates and observations, in {@code double} precision) by {@link #tracks()}, so memory does not depend on the
 * size of the model. Rigs and frames of recent COLMAP versions are ignored.
 * <p>
 * Poses are converted to the convention of {@link SfMImage}: the quaternion of COLMAP is the world-to-camera
 * rotation and the center is {@code -R^T t}. Like for other point clouds, a far origin is subtracted from the
 * coordinates of the points (see {@link PointCloudReader}), and images and tracks keep the original coordinates of
 * the file.
 * <p>
 * Camera models that {@code irurueta-geometry} cannot represent keep their raw parameters. In binary files an
 * unknown model id cannot be skipped, because its number of parameters is not known: it is a
 * {@link GeometryDataException}. In text files an unknown model named {@code UNKNOWN_n} is kept raw.
 */
public class COLMAPReader extends SfMReader {

    /**
     * Fraction of the file read between two notifications of progress.
     */
    public static final float PROGRESS_DELTA = 0.01f;

    /**
     * Base name of the cameras file.
     */
    private static final String CAMERAS = "cameras";

    /**
     * Base name of the images file.
     */
    private static final String IMAGES = "images";

    /**
     * Base name of the points file.
     */
    private static final String POINTS = "points3D";

    /**
     * Number of coordinates and colour components of a point.
     */
    private static final int AXES = 3;

    /**
     * Initial number of points of the arrays of a chunk, which grow when needed.
     */
    private static final int INITIAL_CAPACITY = 4096;

    /**
     * Number of points read between two checks of the progress.
     */
    private static final int PROGRESS_CHECK_POINTS = 8192;

    /**
     * Storage mode set by the user, null to detect it.
     */
    private COLMAPStorageMode forcedMode;

    /**
     * Number of images, negative until counted.
     */
    private long imageCount = -1;

    /**
     * Number of points, negative until counted.
     */
    private long pointCount = -1;

    /**
     * Default constructor.
     */
    public COLMAPReader() {
        super();
    }

    /**
     * Constructor.
     *
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public COLMAPReader(final int maxVerticesInChunk) {
        super();
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f directory of the model, or one of its files.
     * @throws IOException raised if the file does not exist, a directory has no COLMAP file, or an I/O exception
     *                     occurs.
     */
    public COLMAPReader(final File f) throws IOException {
        super(f);
    }

    /**
     * Constructor.
     *
     * @param f                  directory of the model, or one of its files.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IOException              raised if the file does not exist, a directory has no COLMAP file, or an
     *                                  I/O exception occurs.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public COLMAPReader(final File f, final int maxVerticesInChunk) throws IOException {
        super(f);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param listener listener to notify start, end and progress events.
     */
    public COLMAPReader(final GeometryReaderListener listener) {
        super(listener);
    }

    /**
     * Constructor.
     *
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public COLMAPReader(final GeometryReaderListener listener, final int maxVerticesInChunk) {
        super(listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Constructor.
     *
     * @param f        directory of the model, or one of its files.
     * @param listener listener to notify start, end and progress events.
     * @throws IOException raised if the file does not exist, a directory has no COLMAP file, or an I/O exception
     *                     occurs.
     */
    public COLMAPReader(final File f, final GeometryReaderListener listener) throws IOException {
        super(f, listener);
    }

    /**
     * Constructor.
     *
     * @param f                  directory of the model, or one of its files.
     * @param listener           listener to notify start, end and progress events.
     * @param maxVerticesInChunk maximum number of points in each chunk.
     * @throws IOException              raised if the file does not exist, a directory has no COLMAP file, or an
     *                                  I/O exception occurs.
     * @throws IllegalArgumentException if the value is less than {@link #MIN_MAX_VERTICES_IN_CHUNK}.
     */
    public COLMAPReader(final File f, final GeometryReaderListener listener, final int maxVerticesInChunk)
            throws IOException {
        super(f, listener);
        internalSetMaxVerticesInChunk(maxVerticesInChunk);
    }

    /**
     * Sets the directory of the model or one of its files, and discards what was read from the previous one.
     *
     * @param f directory of the model, or one of its files.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if the file does not exist, a directory has no COLMAP file, or an I/O
     *                         exception occurs.
     */
    @Override
    public synchronized void setFile(final File f) throws LockedException, IOException {
        super.setFile(f);
        imageCount = -1;
        pointCount = -1;
    }

    /**
     * Gets the storage mode of the model: the one set with {@link #setStorageMode(COLMAPStorageMode)} or, when none
     * was set, the one detected from the files. A file given with the extension {@code .bin} or {@code .txt}
     * selects its mode. Otherwise the binary files are used when the three exist, then the text files when the
     * three exist, and else the binary mode when any binary file exists.
     *
     * @return storage mode, or null if no file has been set.
     */
    public synchronized COLMAPStorageMode getStorageMode() {
        if (forcedMode != null) {
            return forcedMode;
        }
        return hasFile() ? detectMode() : null;
    }

    /**
     * Forces the storage mode, instead of detecting it from the files. The files of the other mode are then
     * ignored.
     *
     * @param mode storage mode, or null to detect it again.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     if an I/O error occurs.
     */
    public synchronized void setStorageMode(final COLMAPStorageMode mode) throws LockedException, IOException {
        if (isLocked()) {
            throw new LockedException();
        }
        if (mode == forcedMode) {
            return;
        }
        forcedMode = mode;
        if (hasFile()) {
            // cameras and counts of the previous mode are discarded
            setFile(file);
        }
    }

    /**
     * Gets the directory of the model.
     *
     * @return directory, or null if no file has been set.
     */
    public File getModelDirectory() {
        return file != null ? directoryOf(file) : null;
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
     * Gets the format of the files read by this reader.
     *
     * @return {@link GeometryFormat#COLMAP}.
     */
    @Override
    public GeometryFormat getGeometryFormat() {
        return GeometryFormat.COLMAP;
    }

    /**
     * Checks that the three files of the model exist and that their first records can be parsed.
     *
     * @return true if the model is valid.
     * @throws LockedException raised if this instance is locked.
     * @throws IOException     raised if no file has been set or an I/O error occurs.
     */
    @Override
    public boolean isValidFile() throws LockedException, IOException {
        checkCanValidateFile();
        try (var cameras = open(CAMERAS); var images = open(IMAGES); var points = open(POINTS)) {
            cameras.readCameras();
            images.nextImage();
            points.nextPoint(false);
            return true;
        } catch (final IOException | GeometryDataException e) {
            return false;
        }
    }

    /**
     * Gets the number of images. In text files it is counted once by reading the file.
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
            try (var images = open(IMAGES)) {
                imageCount = images.countImages();
            }
        }
        return imageCount;
    }

    /**
     * Gets the number of sparse points. In text files it is counted once by reading the file.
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
            try (var points = open(POINTS)) {
                pointCount = points.countPoints();
            }
        }
        return pointCount;
    }

    /**
     * Indicates that images have their observations.
     *
     * @return true.
     */
    @Override
    public boolean hasImageObservations() {
        return true;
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
     * Starts reading the sparse points.
     *
     * @return iterator over chunks of points, with colours and the attributes {@link #ERROR_ATTRIBUTE} and
     * {@link #TRACK_LENGTH_ATTRIBUTE}.
     * @throws LockedException       raised if this instance is locked.
     * @throws NotReadyException     raised if no file has been set.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    public DataChunkIterator read() throws LockedException, NotReadyException, IOException, GeometryDataException {
        prepareReading();

        final var iterator = readReleasingLockOnFailure(COLMAPReaderIterator::new);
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
     * Reads the cameras file.
     *
     * @return cameras.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected List<SfMCamera> readCameras() throws IOException, GeometryDataException {
        try (var cameras = open(CAMERAS)) {
            return cameras.readCameras();
        }
    }

    /**
     * Opens an iterator over the images.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMImageIterator openImages() throws IOException, GeometryDataException {
        return new ImageIterator(open(IMAGES));
    }

    /**
     * Opens an iterator over the tracks.
     *
     * @return iterator.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the file is malformed.
     */
    @Override
    protected SfMTrackIterator openTracks() throws IOException, GeometryDataException {
        return new TrackIterator(open(POINTS));
    }

    /**
     * Gets the file of the model with the given base name for the current storage mode.
     *
     * @param baseName {@code cameras}, {@code images} or {@code points3D}.
     * @return file, which can be missing.
     */
    File modelFile(final String baseName) {
        return new File(getModelDirectory(), baseName + getStorageMode().getExtension());
    }

    /**
     * Indicates whether a file is one of the three files of the model read by this reader (for its current storage
     * mode), which a writer must not write over.
     *
     * @param output file to be checked, which exists.
     * @return true if the reader reads the file.
     * @throws IOException if files cannot be compared.
     */
    @Override
    boolean readsFile(final File output) throws IOException {
        if (!hasFile()) {
            return false;
        }
        for (final var name : new String[]{CAMERAS, IMAGES, POINTS}) {
            final var candidate = modelFile(name);
            if (candidate.exists() && Files.isSameFile(candidate.toPath(), output.toPath())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Creates the file access kept by this reader, which is never used to read the model: it reads the file given or,
     * for a directory, one of its files.
     *
     * @param f directory of the model, or one of its files.
     * @return file access.
     * @throws IOException if the file does not exist, or a directory has no COLMAP file.
     */
    @Override
    AbstractFileAccess createFileAccess(final File f) throws IOException {
        if (f.isDirectory()) {
            for (final var mode : new COLMAPStorageMode[]{COLMAPStorageMode.BINARY, COLMAPStorageMode.TEXT}) {
                for (final var name : new String[]{POINTS, CAMERAS, IMAGES}) {
                    final var candidate = new File(f, name + mode.getExtension());
                    if (candidate.isFile()) {
                        return super.createFileAccess(candidate);
                    }
                }
            }
            throw new FileNotFoundException("No COLMAP file in " + f);
        }
        return super.createFileAccess(f);
    }

    /**
     * Gets the directory of a model.
     *
     * @param f directory or file of the model.
     * @return directory.
     */
    private static File directoryOf(final File f) {
        return f.isDirectory() ? f : f.getAbsoluteFile().getParentFile();
    }

    /**
     * Detects the storage mode from the files.
     *
     * @return storage mode.
     */
    private COLMAPStorageMode detectMode() {
        final var name = file.getName().toLowerCase(Locale.ROOT);
        if (file.isFile()) {
            for (final var mode : COLMAPStorageMode.values()) {
                if (name.endsWith(mode.getExtension())) {
                    return mode;
                }
            }
        }
        final var directory = directoryOf(file);
        if (isComplete(directory, COLMAPStorageMode.BINARY)) {
            return COLMAPStorageMode.BINARY;
        }
        if (isComplete(directory, COLMAPStorageMode.TEXT)) {
            return COLMAPStorageMode.TEXT;
        }
        final var anyBinary = new File(directory, CAMERAS + COLMAPStorageMode.BINARY.getExtension()).isFile()
                || new File(directory, IMAGES + COLMAPStorageMode.BINARY.getExtension()).isFile()
                || new File(directory, POINTS + COLMAPStorageMode.BINARY.getExtension()).isFile();
        return anyBinary ? COLMAPStorageMode.BINARY : COLMAPStorageMode.TEXT;
    }

    /**
     * Checks that the three files of a mode exist.
     *
     * @param directory directory of the model.
     * @param mode      storage mode.
     * @return true if the three files exist.
     */
    private static boolean isComplete(final File directory, final COLMAPStorageMode mode) {
        return new File(directory, CAMERAS + mode.getExtension()).isFile()
                && new File(directory, IMAGES + mode.getExtension()).isFile()
                && new File(directory, POINTS + mode.getExtension()).isFile();
    }

    /**
     * Opens a file of the model with its own parser.
     *
     * @param baseName {@code cameras}, {@code images} or {@code points3D}.
     * @return parser of the file.
     * @throws IOException if the file does not exist or an I/O error occurs.
     */
    private COLMAPParser open(final String baseName) throws IOException {
        final var modelFile = modelFile(baseName);
        if (!modelFile.isFile()) {
            throw new FileNotFoundException(modelFile.getPath());
        }
        return new COLMAPParser(super.createFileAccess(modelFile), getStorageMode() == COLMAPStorageMode.BINARY,
                modelFile.length());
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
     * Rethrows an error stored by an iterator.
     *
     * @param error IOException or GeometryDataException.
     * @return the error as an IOException, when it is one.
     * @throws GeometryDataException if the error is a GeometryDataException.
     */
    private static IOException rethrow(final Exception error) throws GeometryDataException {
        if (error instanceof GeometryDataException geometryDataException) {
            throw geometryDataException;
        }
        return (IOException) error;
    }

    /**
     * Growing arrays of the points of a chunk.
     */
    private static final class PointBuffer {

        /**
         * Maximum number of points.
         */
        private final int maxPoints;

        /**
         * Coordinates, relative to the origin.
         */
        private float[] coordinates;

        /**
         * Colours.
         */
        private short[] colors;

        /**
         * Reprojection errors.
         */
        private float[] errors;

        /**
         * Number of observations of each point.
         */
        private float[] trackLengths;

        /**
         * Number of points.
         */
        private int size;

        /**
         * Constructor.
         *
         * @param maxPoints maximum number of points.
         */
        private PointBuffer(final int maxPoints) {
            this.maxPoints = maxPoints;
            final var capacity = Math.min(maxPoints, INITIAL_CAPACITY);
            coordinates = new float[AXES * capacity];
            colors = new short[AXES * capacity];
            errors = new float[capacity];
            trackLengths = new float[capacity];
        }

        /**
         * Indicates whether no more points fit.
         *
         * @return true if the buffer has the maximum number of points.
         */
        private boolean isFull() {
            return size >= maxPoints;
        }

        /**
         * Adds a point.
         *
         * @param point       point.
         * @param trackLength number of observations.
         * @param origin      origin subtracted from coordinates.
         */
        private void add(final SfMTrack point, final int trackLength, final double[] origin) {
            if (size == errors.length) {
                final var capacity = (int) Math.min(maxPoints, 2L * size);
                coordinates = Arrays.copyOf(coordinates, AXES * capacity);
                colors = Arrays.copyOf(colors, AXES * capacity);
                errors = Arrays.copyOf(errors, capacity);
                trackLengths = Arrays.copyOf(trackLengths, capacity);
            }
            final var base = AXES * size;
            coordinates[base] = (float) (point.getX() - origin[0]);
            coordinates[base + 1] = (float) (point.getY() - origin[1]);
            coordinates[base + 2] = (float) (point.getZ() - origin[2]);
            colors[base] = (short) point.getRed();
            colors[base + 1] = (short) point.getGreen();
            colors[base + 2] = (short) point.getBlue();
            errors[size] = (float) point.getError();
            trackLengths[size] = trackLength;
            size++;
        }

        /**
         * Builds the chunk with the points added.
         *
         * @return chunk.
         */
        private DataChunk toChunk() {
            final var coords = Arrays.copyOf(coordinates, AXES * size);
            final var min = new float[AXES];
            final var max = new float[AXES];
            Arrays.fill(min, Float.MAX_VALUE);
            Arrays.fill(max, -Float.MAX_VALUE);
            for (var i = 0; i < size; i++) {
                for (var axis = 0; axis < AXES; axis++) {
                    final var value = coords[AXES * i + axis];
                    min[axis] = Math.min(min[axis], value);
                    max[axis] = Math.max(max[axis], value);
                }
            }
            final var chunk = new DataChunk();
            chunk.setPrimitiveType(PrimitiveType.POINTS);
            chunk.setVerticesCoordinatesData(coords);
            chunk.setMinX(min[0]);
            chunk.setMinY(min[1]);
            chunk.setMinZ(min[2]);
            chunk.setMaxX(max[0]);
            chunk.setMaxY(max[1]);
            chunk.setMaxZ(max[2]);
            chunk.setColorData(Arrays.copyOf(colors, AXES * size));
            chunk.setColorComponents(AXES);
            chunk.addVertexAttribute(new VertexAttribute(ERROR_ATTRIBUTE, 1, Arrays.copyOf(errors, size)));
            chunk.addVertexAttribute(new VertexAttribute(TRACK_LENGTH_ATTRIBUTE, 1,
                    Arrays.copyOf(trackLengths, size)));
            return chunk;
        }
    }

    /**
     * Iterator over the chunks of points.
     */
    private final class COLMAPReaderIterator implements DataChunkIterator {

        /**
         * Parser of the points file, null once released.
         */
        private COLMAPParser points;

        /**
         * Length of the points file.
         */
        private final long fileLength;

        /**
         * Origin subtracted from coordinates.
         */
        private final double[] origin = new double[AXES];

        /**
         * Next point, null when there are no more.
         */
        private SfMTrack pending;

        /**
         * Length of the track of the next point.
         */
        private int pendingTrackLength;

        /**
         * Last notified progress.
         */
        private float lastProgress;

        /**
         * Listener notified when the iterator finishes.
         */
        private DataChunkIteratorListener iteratorListener;

        /**
         * Constructor. It reads the first point to resolve the origin.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is malformed.
         */
        private COLMAPReaderIterator() throws IOException, GeometryDataException {
            fileLength = modelFile(POINTS).length();
            points = open(POINTS);
            try {
                advance();
                if (pending != null) {
                    resolveOrigin(pending.getX(), pending.getY(), pending.getZ());
                } else {
                    resolveOrigin(0.0, 0.0, 0.0);
                }
                origin[0] = originX();
                origin[1] = originY();
                origin[2] = originZ();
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
            return pending != null;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public DataChunk next() throws NotAvailableException, GeometryDataException, IOException {
            if (points == null && pending == null) {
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
         * Closes the points file.
         *
         * @throws IOException if an I/O error occurs.
         */
        private void release() throws IOException {
            if (points != null) {
                final var closing = points;
                points = null;
                closing.close();
            }
        }

        /**
         * Reads the next point into the lookahead.
         *
         * @throws IOException           if an I/O error occurs.
         * @throws GeometryDataException if the file is malformed.
         */
        private void advance() throws IOException, GeometryDataException {
            pending = points.nextPoint(false);
            pendingTrackLength = points.getLastTrackLength();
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
                final var buffer = new PointBuffer(getEffectiveMaxVerticesInChunk());
                var sinceCheck = 0;
                while (pending != null && !buffer.isFull()) {
                    buffer.add(pending, pendingTrackLength, origin);
                    advance();
                    sinceCheck++;
                    if (sinceCheck >= PROGRESS_CHECK_POINTS) {
                        sinceCheck = 0;
                        notifyProgress();
                    }
                }
                notifyProgress();
                final var chunk = buffer.toChunk();
                if (pending == null) {
                    release();
                    if (iteratorListener != null) {
                        iteratorListener.onIteratorFinished(this);
                    }
                }
                return chunk;
            } catch (final IOException | GeometryDataException | RuntimeException e) {
                pending = null;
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
            if (listener == null || fileLength <= 0 || points == null) {
                return;
            }
            final var progress = (float) points.getPosition() / fileLength;
            if (progress - lastProgress >= PROGRESS_DELTA) {
                lastProgress = progress;
                listener.onReadProgressChange(COLMAPReader.this, progress);
            }
        }
    }

    // CPD-OFF: the two iterators differ only in their element type.

    /**
     * Iterator over the images of the model.
     */
    private static final class ImageIterator implements SfMImageIterator {

        /**
         * Parser of the images file.
         */
        private final COLMAPParser images;

        /**
         * Next image, null when there are none or it has not been read.
         */
        private SfMImage pending;

        /**
         * True when the next image has been read.
         */
        private boolean fetched;

        /**
         * Error found while looking for the next image.
         */
        private Exception failure;

        /**
         * Constructor.
         *
         * @param images parser of the images file.
         */
        private ImageIterator(final COLMAPParser images) {
            this.images = images;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            fetch();
            return failure != null || pending != null;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMImage next() throws GeometryDataException, IOException {
            fetch();
            if (failure != null) {
                final var error = failure;
                failure = null;
                throw rethrow(error);
            }
            if (pending == null) {
                throw new GeometryDataException("No more images");
            }
            final var image = pending;
            pending = null;
            fetched = false;
            return image;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            images.close();
        }

        /**
         * Reads the next image unless it was already read.
         */
        private void fetch() {
            if (fetched) {
                return;
            }
            fetched = true;
            try {
                pending = images.nextImage();
            } catch (final IOException | GeometryDataException e) {
                failure = e;
            }
        }
    }

    /**
     * Iterator over the tracks of the model.
     */
    private static final class TrackIterator implements SfMTrackIterator {

        /**
         * Parser of the points file.
         */
        private final COLMAPParser points;

        /**
         * Next track, null when there are none or it has not been read.
         */
        private SfMTrack pending;

        /**
         * True when the next track has been read.
         */
        private boolean fetched;

        /**
         * Error found while looking for the next track.
         */
        private Exception failure;

        /**
         * Constructor.
         *
         * @param points parser of the points file.
         */
        private TrackIterator(final COLMAPParser points) {
            this.points = points;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public boolean hasNext() {
            fetch();
            return failure != null || pending != null;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public SfMTrack next() throws GeometryDataException, IOException {
            fetch();
            if (failure != null) {
                final var error = failure;
                failure = null;
                throw rethrow(error);
            }
            if (pending == null) {
                throw new GeometryDataException("No more tracks");
            }
            final var track = pending;
            pending = null;
            fetched = false;
            return track;
        }

        /**
         * {@inheritDoc}
         */
        @Override
        public void close() throws IOException {
            points.close();
        }

        /**
         * Reads the next track unless it was already read.
         */
        private void fetch() {
            if (fetched) {
                return;
            }
            fetched = true;
            try {
                pending = points.nextPoint(true);
            } catch (final IOException | GeometryDataException e) {
                failure = e;
            }
        }
    }

    // CPD-ON
}
